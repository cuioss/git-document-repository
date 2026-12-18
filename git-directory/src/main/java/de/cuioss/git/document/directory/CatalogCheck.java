/*
 * Copyright © 2026-present CUI-OpenSource-Software (info@cuioss.de)
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package de.cuioss.git.document.directory;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;


import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.store.SaveStep;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.tools.logging.CuiLogger;
import org.jspecify.annotations.Nullable;

/**
 * The validating catalog check (GDR-DIR-1): the {@link SaveStep} of a catalog save, built by
 * {@link Catalogs#saveStep()}, that refuses before the commit every change the read of {@link Catalogs} would refuse or
 * leave out, and the deletion of an entry.
 * <p>
 * On every attempt it reads the catalogs twice with the reader of {@link CatalogSnapshot}, so the rules live once: the
 * tip of the attempt ({@link SaveStep.Attempt#tipContent(String)}, {@link SaveStep.Attempt#tipBlobIds(String)}) and the
 * tree the draft's changes produce on it ({@link SaveStep.Attempt#content(String)},
 * {@link SaveStep.Attempt#blobIds(String)}). Each side holds the files the read of {@code main} takes, the regular and
 * executable files: a symbolic link, which {@link SaveStep.Attempt#tipModes(String)} and
 * {@link SaveStep.Attempt#modes(String)} name, is no file of a catalog on either side, so a draft that puts a catalog
 * file as a link removes that file as the read of {@code main} sees it, and a link on the tip serves no entry. The read
 * of the tip reuses the snapshot {@link Catalogs} published for every catalog whose files have the same blob ids at the
 * same paths, and the read of the produced tree reuses that of the tip for every such catalog that the tip holds
 * readable without an entry left out ({@link CatalogSnapshot.Reuse#WHOLE_CATALOGS}), so an attempt parses only the
 * catalogs the draft or a new tip changed and those that are not whole. It answers
 * {@code new Refusal(StoreOutcome.MALFORMED)} when the produced tree holds a catalog the reader makes unreadable, when
 * the reader leaves out an entry of it, or when an entry the tip serves, by catalog and id, is missing from it; an entry
 * is retired, never deleted. Otherwise it answers {@code new Edits(List.of())}: the check adds nothing to the save.
 * <p>
 * Every refusal is logged once, with the path and the rule only (GDR-NFR-3): the refusal's detail is the store's fixed
 * text naming the target, so the log is where an operator finds the file and the rule. The read of the produced tree
 * logs what the read of {@code main} logs, {@code GIT_DIRECTORY-100} for an entry left out and
 * {@code GIT_DIRECTORY-101} for a refused file, also for a catalog the draft leaves unchanged, since that is parsed
 * again; a catalog that lacks an entry of the tip is logged as {@code GIT_DIRECTORY-101} with its list file or its
 * directory and the rule {@value #ENTRY_DELETED}, never the id. The read of the tip is quiet, since what it would log is
 * the state of {@code main}, which {@link Catalogs} logs when it reads {@code main}.
 * <p>
 * The view gives no size of a file, so the content of a catalog file is read whole and then bounded at
 * {@value DirectoryYaml#MAX_FILE_BYTES} bytes as the read of {@code main} bounds it. An
 * {@link UncheckedIOException} of the view propagates, as the {@link SaveStep} contract says; every other exception of
 * the reader, for example of the schema validation of an application entry, propagates unchanged as well.
 * <p>
 * Limit: a catalog file above 16 MiB, the bound of the reads of {@code git-store}, reaches {@code main} through a
 * commit outside the libraries or through a save without this check, which copies a draft's files by blob id and
 * reads none of them. The view does not read such a file, so a save in which the check has to read it ends with the
 * passed-on {@code FAILED}, not {@code MALFORMED}, and is not logged by the check: a save whose draft leaves the file
 * unchanged, and, while the catalogs are unattached, every save, the repairing one included. Such a file is repaired
 * by a commit outside the libraries or by a save without this check.
 */
final class CatalogCheck implements SaveStep {

    /** The rule logged for a catalog of the produced tree that lacks an entry the tip serves; it names no id. */
    static final String ENTRY_DELETED = "an entry the tip serves is missing; an entry is retired, never deleted";

    private static final CuiLogger LOGGER = new CuiLogger(CatalogCheck.class);

    private final DirectoryConfiguration configuration;

    /** The snapshot {@link Catalogs} published, stale or not, or {@code null} for none; read once per attempt. */
    private final Supplier<@Nullable CatalogSnapshot> published;

    /**
     * Creates the check.
     *
     * @param configuration the configuration, with the application catalogs
     * @param published     the snapshot the catalogs published, or {@code null} for none
     */
    CatalogCheck(DirectoryConfiguration configuration, Supplier<@Nullable CatalogSnapshot> published) {
        this.configuration = Objects.requireNonNull(configuration, "configuration");
        this.published = Objects.requireNonNull(published, "published");
    }

    /**
     * Checks the catalogs of one attempt.
     *
     * @param attempt the read-only view of the attempt
     * @return {@code new Edits(List.of())} for a tree whose catalogs are readable, leave out no entry and keep every
     *         entry of the tip; {@code new Refusal(StoreOutcome.MALFORMED)} otherwise
     * @throws UncheckedIOException if the view cannot read a tree or a blob of the attempt
     */
    @Override
    public Outcome apply(Attempt attempt) {
        Objects.requireNonNull(attempt, "attempt");
        CatalogSnapshot tip = read(new AttemptSource(attempt.tip(), attempt::tipBlobIds, attempt::tipModes,
                attempt::tipContent), published.get(), CatalogSnapshot.Log.QUIET, CatalogSnapshot.Reuse.EVERY_CATALOG);
        // a catalog of the tip that is not whole is parsed again, so that its refusal is logged also when the draft
        // leaves its files unchanged
        CatalogSnapshot produced = read(new AttemptSource(null, attempt::blobIds, attempt::modes, attempt::content),
                tip, CatalogSnapshot.Log.LOGGED, CatalogSnapshot.Reuse.WHOLE_CATALOGS);
        if (!produced.whole()) {
            return new Refusal(StoreOutcome.MALFORMED);
        }
        List<String> lacking = produced.catalogsLackingEntriesOf(tip);
        if (lacking.isEmpty()) {
            return new Edits(List.of());
        }
        for (String catalog : lacking) {
            LOGGER.warn(GitDirectoryLogMessages.WARN.FILE_REFUSED, configuration.repository(), location(catalog),
                    ENTRY_DELETED);
        }
        return new Refusal(StoreOutcome.MALFORMED);
    }

    /**
     * The path a catalog is read from: its list file, or the directory of an application catalog of one file per
     * entry.
     */
    private String location(String catalog) {
        if (DirectoryConfiguration.ROLE.equals(catalog)) {
            return CatalogSnapshot.ROLES;
        }
        if (DirectoryConfiguration.TEAM.equals(catalog)) {
            return CatalogSnapshot.TEAMS;
        }
        if (DirectoryConfiguration.COMMUNICATION_TYPE.equals(catalog)) {
            return CatalogSnapshot.COMMUNICATION_TYPES;
        }
        DirectoryConfiguration.Catalog application = configuration.catalogs().stream()
                .filter(candidate -> candidate.name().equals(catalog)).findFirst()
                .orElseThrow(() -> new IllegalStateException("no catalog of the configuration"));
        String file = application.file();
        return file != null ? file : Objects.requireNonNull(application.directory());
    }

    /** Reads the catalogs of one side of the attempt with the reader of {@link Catalogs}. */
    private CatalogSnapshot read(AttemptSource source, @Nullable CatalogSnapshot previous, CatalogSnapshot.Log log,
            CatalogSnapshot.Reuse reuse) {
        try {
            return CatalogSnapshot.read(source, configuration, configuration.repository(), previous,
                    CatalogSnapshot.SCHEMA_VALIDATION, log, reuse);
        } catch (IOException e) {
            // the view reports a read failure unchecked, so the source declares IOException only for the reader's sake
            throw new UncheckedIOException(e);
        }
    }

    /**
     * One side of an attempt as the source of the reader: the tip or the produced tree. Its files are those the read of
     * {@code main} takes, {@link MainTip}: the regular and executable files, never a symbolic link, whose content is
     * the target of the link and not a file of the catalogs. The blob ids and the modes are listed per directory and
     * kept for the attempt, so each directory is walked once for each.
     */
    private static final class AttemptSource implements CatalogSnapshot.Source {

        private final @Nullable String commitId;
        private final Function<String, Map<String, String>> listing;
        private final Function<String, Map<String, GitTreeEdit.Mode>> modes;
        private final Function<String, Optional<byte[]>> content;
        private final Map<String, Map<String, String>> listed = new HashMap<>();

        AttemptSource(@Nullable String commitId, Function<String, Map<String, String>> listing,
                Function<String, Map<String, GitTreeEdit.Mode>> modes, Function<String, Optional<byte[]>> content) {
            this.commitId = commitId;
            this.listing = listing;
            this.modes = modes;
            this.content = content;
        }

        @Override
        public @Nullable String commitId() {
            return commitId;
        }

        @Override
        public @Nullable String blobId(String path) {
            int slash = path.lastIndexOf('/');
            return blobIds(slash < 0 ? "" : path.substring(0, slash)).get(path);
        }

        @Override
        public Map<String, String> blobIds(String directory) {
            return listed.computeIfAbsent(directory, this::files);
        }

        /** The blob ids of the regular and executable files below a directory, by path in path order. */
        private Map<String, String> files(String directory) {
            Map<String, GitTreeEdit.Mode> held = modes.apply(directory);
            Map<String, String> files = new LinkedHashMap<>();
            listing.apply(directory).forEach((path, blobId) -> {
                GitTreeEdit.Mode mode = held.get(path);
                if (mode == GitTreeEdit.Mode.REGULAR_FILE || mode == GitTreeEdit.Mode.EXECUTABLE_FILE) {
                    files.put(path, blobId);
                }
            });
            return files;
        }

        /**
         * Reads a file of this side whole and bounds it as {@link MainTip#content(String)} does.
         *
         * @throws IllegalArgumentException if this side holds no file at {@code path}
         */
        @Override
        public Optional<byte[]> content(String path) {
            byte[] bytes = content.apply(path).orElseThrow(() -> new IllegalArgumentException("no file at the path"));
            return bytes.length > DirectoryYaml.MAX_FILE_BYTES ? Optional.empty() : Optional.of(bytes);
        }
    }
}
