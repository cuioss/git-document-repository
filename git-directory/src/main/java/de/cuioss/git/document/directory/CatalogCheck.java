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
 * of the tip reuses the snapshot {@link Catalogs} published, and the read of the produced tree reuses that of the tip,
 * each for every catalog whose files have the same blob ids at the same paths, so an attempt parses only the catalogs
 * the draft or a new tip changed. It answers
 * {@code new Refusal(StoreOutcome.MALFORMED)} when the produced tree holds a catalog the reader makes unreadable, when
 * the reader leaves out an entry of it, or when an entry the tip serves, by catalog and id, is missing from it; an entry
 * is retired, never deleted. Otherwise it answers {@code new Edits(List.of())}: the check adds nothing to the save.
 * <p>
 * The read of the produced tree logs what the read of {@code main} logs, {@code GIT_DIRECTORY-100} for an entry left
 * out and {@code GIT_DIRECTORY-101} for a refused file, with the path and the rule only (GDR-NFR-3): the refusal's
 * detail is the store's fixed text naming the target, so the log is where an operator finds the file and the rule. The
 * read of the tip is quiet, since what it would log is the state of {@code main}, which {@link Catalogs} logs when it
 * reads {@code main}. The check adds no message of its own.
 * <p>
 * The view gives no size of a file, so the content of a catalog file is read whole and then bounded at
 * {@value DirectoryYaml#MAX_FILE_BYTES} bytes as the read of {@code main} bounds it. An
 * {@link UncheckedIOException} of the view propagates, as the {@link SaveStep} contract says; every other exception of
 * the reader, for example of the schema validation of an application entry, propagates unchanged as well.
 */
final class CatalogCheck implements SaveStep {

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
                attempt::tipContent), published.get(), CatalogSnapshot.Log.QUIET);
        CatalogSnapshot produced = read(new AttemptSource(null, attempt::blobIds, attempt::modes, attempt::content),
                tip, CatalogSnapshot.Log.LOGGED);
        if (produced.whole() && produced.keepsEveryEntryOf(tip)) {
            return new Edits(List.of());
        }
        return new Refusal(StoreOutcome.MALFORMED);
    }

    /** Reads the catalogs of one side of the attempt with the reader of {@link Catalogs}. */
    private CatalogSnapshot read(AttemptSource source, @Nullable CatalogSnapshot previous, CatalogSnapshot.Log log) {
        try {
            return CatalogSnapshot.read(source, configuration, configuration.repository(), previous,
                    CatalogSnapshot.SCHEMA_VALIDATION, log);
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
