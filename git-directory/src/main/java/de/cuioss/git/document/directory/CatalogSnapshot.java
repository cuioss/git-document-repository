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
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import java.util.stream.Collectors;
import java.util.stream.Stream;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitResult;
import de.cuioss.git.document.forms.FormSchema;
import de.cuioss.git.document.forms.FormsResult;
import de.cuioss.git.document.forms.SchemaValidator;
import de.cuioss.git.document.forms.ValidationResult;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.tools.logging.CuiLogger;
import org.jspecify.annotations.Nullable;

/**
 * One read of the catalogs of the directory's repository at one commit (GDR-DIR-1): per catalog either its entries by
 * id or the fact that it is unreadable. The value is immutable, so {@link Catalogs} publishes it whole and a resolution
 * reads it without a lock.
 * <p>
 * The catalogs are {@code role} from {@value #ROLES}, {@code team} from {@value #TEAMS}, {@code communication-type} from
 * {@value #COMMUNICATION_TYPES} and every application catalog of the configuration, read from its list file or from its
 * directory of one file {@code <id>.yaml} per entry. A list file
 * holds a sequence of entries at its root, an entry file one entry, an entry a mapping with the common fields
 * {@code id} (required, {@code [A-Za-z0-9_-]+}, unique in the catalog), {@code name} (required, a non-blank string),
 * {@code description} (optional string) and {@code retired} (optional boolean, default {@code false}); a team may carry
 * {@code parent}, the reference {@code team:<id>} of another team of the catalog, and no chain of parents may return to
 * the team it started from. A communication type requires {@value #PATTERN_KEY}, a Java regular expression
 * ({@link Pattern}) that must compile and that a contact value must match whole; the library ships no communication
 * type, and {@code internal} is an id like any other. Roles, teams and communication types hold no other key; an
 * application entry may hold further fields, and every
 * application entry is validated against the schema of its catalog with {@link SchemaValidator} of {@code git-forms},
 * the keyword {@code required} included; the id of an entry file must be its file name. A missing file or directory is
 * an empty catalog; a directory holds at most {@value #MAX_ENTRY_FILES} entry files. A file that breaks a rule, a
 * duplicate id, a parent cycle or an entry that violates its schema included, makes its catalog unreadable and is logged
 * as {@code GIT_DIRECTORY-101} with the path and the rule, never a value of the entry; the file name of an entry file is
 * its id, so the path of a refused entry file whose name is an id holds that id. For an entry file whose name is no id
 * the path is replaced by the directory and {@value #NOT_AN_ID_FILE}, since such a name may be a person's name or e-mail
 * address. An entry whose {@code id} or {@code name} is a scalar other than a string, a number, a boolean or
 * {@code null}, is left out alone and logged as {@code GIT_DIRECTORY-100} with the path and its position; the rest of
 * its catalog stays served. A team whose {@code parent} names such a left-out entry, by its id as YAML reads it, is
 * left out in turn and logged the same way, and so is every team below it; the id as YAML reads it is not the text
 * written ({@code 007} is read as {@code 7}), so a parent that names no entry of the file at all, a team naming itself
 * and a cycle make the team catalog unreadable.
 * <p>
 * A read given the previous snapshot reuses the catalog of the previous snapshot, readable or not, whose files, the
 * schema of an application catalog included, have the same blob ids at the same paths, so a commit that touches no file
 * of a catalog parses nothing of it; a read with {@link Reuse#WHOLE_CATALOGS}, that of the produced tree of
 * {@link CatalogCheck}, parses such a catalog again when it was unreadable or left out an entry, so its log is written.
 * <p>
 * The reader reads a {@link Source}: the tip of {@code main} ({@link MainTip}) for {@link Catalogs}, and the tip or the
 * produced tree of a save attempt for {@link CatalogCheck}, so both apply the same rules. A snapshot also records
 * whether a readable catalog left out an entry, which the check refuses.
 */
final class CatalogSnapshot {

    /** The list file of the catalog {@code role}. */
    static final String ROLES = "catalog/roles.yaml";

    /** The list file of the catalog {@code team}. */
    static final String TEAMS = "catalog/teams.yaml";

    /** The list file of the catalog {@code communication-type}. */
    static final String COMMUNICATION_TYPES = "catalog/communication-types.yaml";

    /** The key of a communication type that holds the regular expression a contact value must match whole. */
    static final String PATTERN_KEY = "pattern";

    /** The detail of a resolution in an unreadable catalog. */
    static final String UNREADABLE = "catalog: unreadable";

    /** The detail of a reference that names no entry. */
    static final String NO_ENTRY = "reference: no entry";

    /** The detail of a reference outside {@code <catalog>:<id>}. */
    static final String NOT_A_REFERENCE = "reference: not of the form <catalog>:<id>";

    private static final CuiLogger LOGGER = new CuiLogger(CatalogSnapshot.class);

    /** The form of an entry id. */
    static final Pattern ID = Pattern.compile("[A-Za-z0-9_-]+");

    /** The form of a reference to an entry. */
    private static final Pattern REFERENCE = Pattern.compile("([a-z0-9-]+):([A-Za-z0-9_-]+)");

    /** The suffix of an entry file. */
    private static final String YAML = ".yaml";

    private static final String ID_KEY = "id";
    private static final String NAME = "name";
    private static final String DESCRIPTION = "description";
    private static final String RETIRED = "retired";
    private static final String PARENT = "parent";

    /** The keys of a role. */
    private static final Set<String> ROLE_KEYS = Set.of(ID_KEY, NAME, DESCRIPTION, RETIRED);

    /** The keys of a team: those of a role and {@code parent}, derived so that the two cannot drift. */
    private static final Set<String> TEAM_KEYS = Stream.concat(ROLE_KEYS.stream(), Stream.of(PARENT))
            .collect(Collectors.toUnmodifiableSet());

    /** The keys of a communication type: those of a role and {@code pattern}, derived so that the two cannot drift. */
    private static final Set<String> COMMUNICATION_TYPE_KEYS = Stream
            .concat(ROLE_KEYS.stream(), Stream.of(PATTERN_KEY)).collect(Collectors.toUnmodifiableSet());

    /** The text logged in place of the path of an entry file whose name is no id, since the name may be a value. */
    static final String NOT_AN_ID_FILE = "(file name is no id)";

    /** The most entry files a directory catalog may hold; above it the catalog is unreadable. */
    static final int MAX_ENTRY_FILES = 10_000;

    private static final SchemaValidator VALIDATOR = new SchemaValidator();

    /**
     * The validation of every application entry in production: {@link SchemaValidator#validate(FormSchema, Map)} and
     * {@link SchemaValidator#required(FormSchema, Map)} both valid.
     */
    static final EntryValidation SCHEMA_VALIDATION = (schema, entry) ->
            VALIDATOR.validate(schema, entry) instanceof ValidationResult.Valid
                    && VALIDATOR.required(schema, entry) instanceof ValidationResult.Valid;

    private final @Nullable String commitId;
    private final Map<String, Map<String, CatalogEntry>> readable;
    private final Set<String> unreadableCatalogs;

    /** The readable catalogs that left out at least one entry. */
    private final Set<String> leftOutCatalogs;

    /** The blob id of every file a catalog was read from, by path, per catalog; what a later read compares. */
    private final Map<String, Map<String, String>> sources;

    private CatalogSnapshot(@Nullable String commitId, Map<String, Map<String, CatalogEntry>> readable,
            Set<String> unreadableCatalogs, Set<String> leftOutCatalogs, Map<String, Map<String, String>> sources) {
        this.commitId = commitId;
        this.readable = Collections.unmodifiableMap(readable);
        this.unreadableCatalogs = Set.copyOf(unreadableCatalogs);
        this.leftOutCatalogs = Set.copyOf(leftOutCatalogs);
        this.sources = Map.copyOf(sources);
    }

    /**
     * Reads every catalog from a source, reusing every catalog of the previous snapshot whose files are unchanged, and
     * logs every file it refuses and every entry it leaves out.
     *
     * @param source        the files to read, for {@link Catalogs} the tip of {@code main} of the directory's repository
     * @param configuration the configuration, with the application catalogs
     * @param alias         the alias of the directory's repository, for the log
     * @param previous      the snapshot read before, or {@code null} for none
     * @return the snapshot
     * @throws IOException if a blob cannot be read
     */
    static CatalogSnapshot read(Source source, DirectoryConfiguration configuration, String alias,
            @Nullable CatalogSnapshot previous) throws IOException {
        return read(source, configuration, alias, previous, SCHEMA_VALIDATION);
    }

    /**
     * Reads every catalog from a source as {@link #read(Source, DirectoryConfiguration, String, CatalogSnapshot)}
     * does, with a given validation of the application entries; the seam of a test whose validation fails with an
     * unchecked exception, which no data the reader accepts provokes in the validator of {@code git-forms}.
     *
     * @param source        the files to read
     * @param configuration the configuration, with the application catalogs
     * @param alias         the alias of the directory's repository, for the log
     * @param previous      the snapshot read before, or {@code null} for none
     * @param validation    the validation of every application entry against the schema of its catalog
     * @return the snapshot
     * @throws IOException if a blob cannot be read
     */
    static CatalogSnapshot read(Source source, DirectoryConfiguration configuration, String alias,
            @Nullable CatalogSnapshot previous, EntryValidation validation) throws IOException {
        return read(source, configuration, alias, previous, validation, Log.LOGGED, Reuse.EVERY_CATALOG);
    }

    /**
     * Reads every catalog from a source as {@link #read(Source, DirectoryConfiguration, String, CatalogSnapshot)}
     * does, with a given validation, with or without the log, and with the catalogs of the previous snapshot it may
     * reuse: {@link Reuse#WHOLE_CATALOGS} parses again every unchanged catalog the previous snapshot holds unreadable or
     * with an entry left out, so that a logged read logs its refused file or left-out entry.
     *
     * @param source        the files to read
     * @param configuration the configuration, with the application catalogs
     * @param alias         the alias of the directory's repository, for the log
     * @param previous      the snapshot read before, or {@code null} for none
     * @param validation    the validation of every application entry against the schema of its catalog
     * @param log           whether {@code GIT_DIRECTORY-100} and {@code GIT_DIRECTORY-101} are logged
     * @param reuse         which unchanged catalogs of {@code previous} are reused
     * @return the snapshot
     * @throws IOException if a blob cannot be read
     */
    static CatalogSnapshot read(Source source, DirectoryConfiguration configuration, String alias,
            @Nullable CatalogSnapshot previous, EntryValidation validation, Log log, Reuse reuse) throws IOException {
        Objects.requireNonNull(validation, "validation");
        Objects.requireNonNull(log, "log");
        Objects.requireNonNull(reuse, "reuse");
        Map<String, Map<String, CatalogEntry>> readable = new LinkedHashMap<>();
        Set<String> unreadable = new HashSet<>();
        Set<String> leftOut = new HashSet<>();
        Map<String, Map<String, String>> sources = new HashMap<>();
        var reader = new Reader(source, alias, new Found(readable, unreadable, leftOut, sources), previous,
                validation, log, reuse);
        for (BuiltIn builtIn : BuiltIn.values()) {
            reader.listCatalog(builtIn.catalog, builtIn.listFile, builtIn.shape);
        }
        for (DirectoryConfiguration.Catalog catalog : configuration.catalogs()) {
            reader.application(catalog);
        }
        return new CatalogSnapshot(source.commitId(), readable, unreadable, leftOut, sources);
    }

    /**
     * Returns what a read of the catalogs reads of a tip: the list file of every built-in catalog ({@link BuiltIn}),
     * {@value #ROLES}, {@value #TEAMS} and {@value #COMMUNICATION_TYPES}, the list
     * file or the directory of every application catalog of the configuration and the file of its schema. A directory
     * catalog reads only the entry files {@code <id>.yaml} directly in its directory, so its directory is bound by
     * {@value #MAX_ENTRY_FILES}; the tip holds at most one entry file beyond it, which is still read as above the bound.
     *
     * @param configuration the configuration, with the application catalogs
     * @return the scope, for {@link MainTip#read(org.eclipse.jgit.lib.Repository, MainTip.Scope)}
     */
    static MainTip.Scope scope(DirectoryConfiguration configuration) {
        Set<String> files = new HashSet<>();
        for (BuiltIn builtIn : BuiltIn.values()) {
            files.add(builtIn.listFile);
        }
        Map<String, Integer> directories = new HashMap<>();
        for (DirectoryConfiguration.Catalog catalog : configuration.catalogs()) {
            files.add(catalog.schema());
            String file = catalog.file();
            if (file != null) {
                files.add(file);
            } else {
                directories.put(Objects.requireNonNull(catalog.directory()), MAX_ENTRY_FILES);
            }
        }
        return new MainTip.Scope(directories, files);
    }

    /**
     * Tells whether every catalog is readable and none left out an entry: what a save of the catalogs must keep.
     *
     * @return whether the snapshot is whole
     */
    boolean whole() {
        return unreadableCatalogs.isEmpty() && leftOutCatalogs.isEmpty();
    }

    /**
     * Returns the catalogs that lack an entry an earlier snapshot served, by catalog and id, a retired one included; an
     * unreadable catalog of the earlier snapshot serves no entry, and so asks for none.
     *
     * @param earlier the snapshot read before
     * @return the names of the catalogs of {@code earlier} with an entry missing here, in the order of the read
     */
    List<String> catalogsLackingEntriesOf(CatalogSnapshot earlier) {
        List<String> lacking = new ArrayList<>();
        for (Map.Entry<String, Map<String, CatalogEntry>> catalog : earlier.readable.entrySet()) {
            Map<String, CatalogEntry> entries = readable.get(catalog.getKey());
            if (entries == null || !entries.keySet().containsAll(catalog.getValue().keySet())) {
                lacking.add(catalog.getKey());
            }
        }
        return lacking;
    }

    /**
     * Returns the entries of a readable catalog; a reused catalog returns the very map of the snapshot it was reused
     * from.
     *
     * @param catalog the name of the catalog
     * @return the entries by id, or {@code null} for an unknown or unreadable catalog
     */
    @Nullable
    Map<String, CatalogEntry> entries(String catalog) {
        return readable.get(catalog);
    }

    /**
     * Returns the commit the snapshot was read at.
     *
     * @return the full commit id, or {@code null} when the repository had no {@code main}
     */
    @Nullable
    String commitId() {
        return commitId;
    }

    /**
     * Returns the number of catalogs, readable or not.
     *
     * @return the number
     */
    int catalogCount() {
        return readable.size() + unreadableCatalogs.size();
    }

    /**
     * Tells whether a catalog holds an entry, a retired one included.
     *
     * @param catalog the name of the catalog
     * @param id      the id of the entry
     * @return {@link StoreOutcome#OK} with {@code true} or {@code false}, or {@link StoreOutcome#MALFORMED} with
     *         {@value #UNREADABLE} for an unreadable catalog; no detail names the id
     */
    StoreResult<Boolean> resolve(String catalog, String id) {
        if (unreadableCatalogs.contains(catalog)) {
            return StoreResult.of(StoreOutcome.MALFORMED, UNREADABLE);
        }
        Map<String, CatalogEntry> entries = readable.get(catalog);
        return StoreResult.ok(entries != null && entries.containsKey(id));
    }

    /**
     * Resolves a reference {@code <catalog>:<id>} to its entry, a retired one included.
     *
     * @param reference the reference
     * @return {@link DirectoryOutcome#OK} with the entry; the passed-on {@link StoreOutcome#MALFORMED} for a reference
     *         outside the form or an unreadable catalog; the passed-on {@link GitOutcome#NOT_FOUND} for an unknown
     *         catalog or entry; no detail names the reference
     */
    DirectoryResult<CatalogEntry> entry(String reference) {
        Matcher form = REFERENCE.matcher(reference);
        if (!form.matches()) {
            return DirectoryResult.passOn(StoreResult.of(StoreOutcome.MALFORMED, NOT_A_REFERENCE));
        }
        String catalog = form.group(1);
        if (unreadableCatalogs.contains(catalog)) {
            return DirectoryResult.passOn(StoreResult.of(StoreOutcome.MALFORMED, UNREADABLE));
        }
        Map<String, CatalogEntry> entries = readable.getOrDefault(catalog, Map.of());
        CatalogEntry entry = entries.get(form.group(2));
        if (entry == null) {
            return DirectoryResult.passOn(StoreResult.passOn(GitResult.of(GitOutcome.NOT_FOUND, NO_ENTRY)));
        }
        return DirectoryResult.ok(entry);
    }

    /**
     * Renders the commit and the number of catalogs, never an entry.
     *
     * @return the rendering
     */
    @Override
    public String toString() {
        return "CatalogSnapshot[commitId=" + commitId + ", catalogs=" + catalogCount() + "]";
    }

    /** The validation of an application entry against the schema of its catalog, {@code required} included. */
    @FunctionalInterface
    interface EntryValidation {

        /**
         * Tells whether an application entry matches the schema of its catalog.
         *
         * @param schema the schema of the catalog
         * @param entry  the entry, a value of the data model
         * @return whether the entry matches, {@code required} included
         */
        boolean valid(FormSchema schema, Map<String, @Nullable Object> entry);
    }

    /**
     * The files a snapshot is read from: the content and the blob id of a path, and the files below a directory. Every
     * path is repository-relative, its segments separated by {@code /}; a file is one the reader may parse, so a
     * directory and a gitlink are none.
     */
    interface Source {

        /**
         * Returns the commit the files belong to.
         *
         * @return the full commit id, or {@code null} for none, for example a tree no commit holds yet
         */
        @Nullable
        String commitId();

        /**
         * Returns the blob id of a file, which a later read compares to reuse what it parsed of an unchanged file.
         *
         * @param path the repository-relative path
         * @return the full lowercase hexadecimal blob id, or {@code null} when no file lies at {@code path}
         */
        @Nullable
        String blobId(String path);

        /**
         * Returns the blob id of every file below a directory, at any depth.
         *
         * @param directory the repository-relative directory
         * @return the full lowercase hexadecimal blob id by path, possibly none
         */
        Map<String, String> blobIds(String directory);

        /**
         * Reads the content of a file, bounded.
         *
         * @param path the repository-relative path of a file the source holds
         * @return the content, or empty when the file is larger than {@value DirectoryYaml#MAX_FILE_BYTES} bytes
         * @throws IOException if the blob cannot be read
         */
        Optional<byte[]> content(String path) throws IOException;
    }

    /** Whether a read logs the files it refuses and the entries it leaves out. */
    enum Log {

        /** {@code GIT_DIRECTORY-100} and {@code GIT_DIRECTORY-101} are logged. */
        LOGGED,

        /** Nothing is logged. */
        QUIET
    }

    /** Which unchanged catalogs of the previous snapshot a read reuses. */
    enum Reuse {

        /** Every catalog whose files are unchanged, readable or not. */
        EVERY_CATALOG,

        /**
         * Only a catalog whose files are unchanged and that is readable without an entry left out; any other is parsed
         * again.
         */
        WHOLE_CATALOGS
    }

    /** The shape of an entry: the keys it may hold. */
    private enum Shape {
        ROLE, TEAM, COMMUNICATION_TYPE, APPLICATION
    }

    /**
     * The built-in catalogs, each defined once with its name, its list file and the shape of its entries, in the order
     * they are read: the read registers them from this list, the scope takes their list files, the configuration
     * reserves their names and {@link CatalogCheck} names their list files, so no consumer can leave one out.
     */
    enum BuiltIn {

        /** The catalog {@code role}, read from {@value CatalogSnapshot#ROLES}. */
        ROLE(DirectoryConfiguration.ROLE, ROLES, Shape.ROLE),

        /** The catalog {@code team}, read from {@value CatalogSnapshot#TEAMS}. */
        TEAM(DirectoryConfiguration.TEAM, TEAMS, Shape.TEAM),

        /** The catalog {@code communication-type}, read from {@value CatalogSnapshot#COMMUNICATION_TYPES}. */
        COMMUNICATION_TYPE(DirectoryConfiguration.COMMUNICATION_TYPE, COMMUNICATION_TYPES, Shape.COMMUNICATION_TYPE);

        private final String catalog;
        private final String listFile;
        private final Shape shape;

        BuiltIn(String catalog, String listFile, Shape shape) {
            this.catalog = catalog;
            this.listFile = listFile;
            this.shape = shape;
        }

        /** The name of the catalog. */
        String catalog() {
            return catalog;
        }

        /** The repository-relative path of its list file. */
        String listFile() {
            return listFile;
        }

        /**
         * Returns the built-in catalog of a name.
         *
         * @param catalog the name of a catalog
         * @return the built-in catalog, or empty for the name of an application catalog or of none
         */
        static Optional<BuiltIn> named(String catalog) {
            for (BuiltIn builtIn : values()) {
                if (builtIn.catalog.equals(catalog)) {
                    return Optional.of(builtIn);
                }
            }
            return Optional.empty();
        }
    }

    /**
     * What one read has found so far: the readable catalogs, the unreadable ones, the readable ones that left out an
     * entry, and the files of every catalog by path with their blob ids.
     */
    private record Found(Map<String, Map<String, CatalogEntry>> readable, Set<String> unreadableCatalogs,
    Set<String> leftOutCatalogs, Map<String, Map<String, String>> sources) {
    }

    /** The reading of one snapshot: the catalogs found so far and the refusals. */
    private static final class Reader {

        private final Source tip;
        private final String alias;
        private final Map<String, Map<String, CatalogEntry>> readable;
        private final Set<String> unreadableCatalogs;
        private final Set<String> leftOutCatalogs;
        private final Map<String, Map<String, String>> sources;
        private final @Nullable CatalogSnapshot previous;
        private final EntryValidation validation;
        private final Log log;
        private final Reuse reuse;

        Reader(Source tip, String alias, Found found, @Nullable CatalogSnapshot previous, EntryValidation validation,
                Log log, Reuse reuse) {
            this.tip = tip;
            this.alias = alias;
            this.readable = found.readable();
            this.unreadableCatalogs = found.unreadableCatalogs();
            this.leftOutCatalogs = found.leftOutCatalogs();
            this.sources = found.sources();
            this.previous = previous;
            this.validation = validation;
            this.log = log;
            this.reuse = reuse;
        }

        /** Reads a catalog of a list file, or reuses it when the file is unchanged. */
        void listCatalog(String catalog, String path, Shape shape) throws IOException {
            Map<String, String> files = new LinkedHashMap<>();
            addFile(files, path);
            if (reused(catalog, files)) {
                return;
            }
            listFile(catalog, path, shape, null);
        }

        /**
         * Takes over a catalog of the previous snapshot whose files have the same blob ids at the same paths, readable or
         * unreadable as it was, unless {@link Reuse#WHOLE_CATALOGS} asks for a parse of a catalog that was not whole;
         * otherwise records the files of the catalog for the next read.
         */
        private boolean reused(String catalog, Map<String, String> files) {
            sources.put(catalog, Map.copyOf(files));
            CatalogSnapshot before = previous;
            if (before == null || !files.equals(before.sources.get(catalog))) {
                return false;
            }
            if (reuse == Reuse.WHOLE_CATALOGS && (before.unreadableCatalogs.contains(catalog)
                    || before.leftOutCatalogs.contains(catalog))) {
                return false;
            }
            if (before.unreadableCatalogs.contains(catalog)) {
                unreadableCatalogs.add(catalog);
            } else {
                readable.put(catalog, Objects.requireNonNull(before.readable.get(catalog)));
                if (before.leftOutCatalogs.contains(catalog)) {
                    leftOutCatalogs.add(catalog);
                }
            }
            return true;
        }

        /** Adds the blob id of a file of the source, when the source holds it. */
        private void addFile(Map<String, String> files, String path) {
            String blobId = tip.blobId(path);
            if (blobId != null) {
                files.put(path, blobId);
            }
        }

        /** Tells whether the source holds a file at a path. */
        private boolean has(String path) {
            return tip.blobId(path) != null;
        }

        /** Returns the entry files directly in a directory, by path, with their blob ids. */
        private Map<String, String> directoryFiles(String directory) {
            String prefix = directory + "/";
            Map<String, String> files = new LinkedHashMap<>();
            tip.blobIds(directory).forEach((path, blobId) -> {
                if (isEntryFile(prefix, path)) {
                    files.put(path, blobId);
                }
            });
            return files;
        }

        /** Logs an entry left out of a read, unless the read is quiet. */
        private void skipped(String path, @Nullable String rule) {
            if (log == Log.LOGGED) {
                LOGGER.warn(GitDirectoryLogMessages.WARN.ENTRY_SKIPPED, path, rule);
            }
        }

        /** Tells whether a path is a file {@code <name>.yaml} directly below a directory prefix ending in a slash. */
        private static boolean isEntryFile(String prefix, String path) {
            return path.startsWith(prefix) && path.indexOf('/', prefix.length()) < 0 && path.endsWith(YAML);
        }

        /** Reads a catalog from a list file; a missing file is an empty catalog. */
        private void listFile(String catalog, String path, Shape shape, @Nullable FormSchema schema)
                throws IOException {
            if (!has(path)) {
                readable.put(catalog, Map.of());
                return;
            }
            try {
                if (!(yaml(path) instanceof List<?> items)) {
                    throw new Refused("the root: not a sequence");
                }
                Map<String, CatalogEntry> entries = new LinkedHashMap<>();
                Map<String, Integer> positions = new HashMap<>();
                Set<String> leftOut = new HashSet<>();
                for (int index = 0; index < items.size(); index++) {
                    String at = "[" + index + "]";
                    CatalogEntry entry = listedEntry(path, items.get(index), catalog, shape, schema, at, leftOut);
                    if (entry == null) {
                        continue;
                    }
                    if (entries.putIfAbsent(entry.id(), entry) != null) {
                        throw new Refused(at + "." + ID_KEY + ": duplicate id");
                    }
                    positions.put(entry.id(), index);
                }
                if (shape == Shape.TEAM) {
                    checkParents(path, entries, positions, leftOut);
                }
                readable.put(catalog, Collections.unmodifiableMap(entries));
                if (!leftOut.isEmpty()) {
                    leftOutCatalogs.add(catalog);
                }
            } catch (Refused refused) {
                refuse(catalog, path, refused.getMessage());
            }
        }

        /**
         * Checks one item of a list file: the entry, or {@code null} for an entry left out alone, which is logged and
         * whose id joins the left-out ids; a refusal of the file propagates.
         */
        private @Nullable CatalogEntry listedEntry(String path, @Nullable Object item, String catalog, Shape shape,
                @Nullable FormSchema schema, String at, Set<String> leftOut) {
            try {
                return checkedEntry(item, catalog, shape, schema, at, validation);
            } catch (Skipped skipped) {
                skipped(path, skipped.getMessage());
                leftOut.add(skipped.id());
                return null;
            }
        }

        /** Reads an application catalog, its schema first, or reuses it when its files are unchanged. */
        void application(DirectoryConfiguration.Catalog catalog) throws IOException {
            Map<String, String> files = new LinkedHashMap<>();
            addFile(files, catalog.schema());
            String file = catalog.file();
            if (file != null) {
                addFile(files, file);
            } else {
                files.putAll(directoryFiles(Objects.requireNonNull(catalog.directory())));
            }
            if (reused(catalog.name(), files)) {
                return;
            }
            FormSchema schema;
            try {
                schema = schema(catalog.schema());
            } catch (Refused refused) {
                refuse(catalog.name(), catalog.schema(), refused.getMessage());
                return;
            }
            if (file != null) {
                listFile(catalog.name(), file, Shape.APPLICATION, schema);
            } else {
                directory(catalog.name(), Objects.requireNonNull(catalog.directory()), files.keySet(), schema);
            }
        }

        /**
         * Reads a catalog of one file {@code <id>.yaml} per entry, directly in a directory; the paths are those of the
         * catalog's files, its schema possibly among them.
         */
        private void directory(String catalog, String directory, Set<String> paths, FormSchema schema)
                throws IOException {
            String prefix = directory + "/";
            List<String> entryFiles = paths.stream().filter(path -> isEntryFile(prefix, path)).toList();
            if (entryFiles.size() > MAX_ENTRY_FILES) {
                refuse(catalog, directory, "more than " + MAX_ENTRY_FILES + " entry files");
                return;
            }
            Map<String, CatalogEntry> entries = new LinkedHashMap<>();
            boolean leftOut = false;
            for (String path : entryFiles) {
                String fileName = path.substring(prefix.length(), path.length() - YAML.length());
                if (!ID.matcher(fileName).matches()) {
                    // The name may be a person's name or an e-mail address, so the log names a fixed text instead.
                    refuse(catalog, prefix + NOT_AN_ID_FILE, "the file name: not an id of the form " + ID.pattern());
                    return;
                }
                try {
                    CatalogEntry entry = checkedEntry(yaml(path), catalog, Shape.APPLICATION, schema, "the root",
                            validation);
                    if (!fileName.equals(entry.id())) {
                        throw new Refused("the root." + ID_KEY + ": not the file name");
                    }
                    entries.put(entry.id(), entry);
                } catch (Skipped skipped) {
                    skipped(path, skipped.getMessage());
                    leftOut = true;
                } catch (Refused refused) {
                    refuse(catalog, path, refused.getMessage());
                    return;
                }
            }
            readable.put(catalog, Collections.unmodifiableMap(entries));
            if (leftOut) {
                leftOutCatalogs.add(catalog);
            }
        }

        /** Reads and parses the schema of an application catalog. */
        private FormSchema schema(String path) throws IOException {
            if (!has(path)) {
                throw new Refused("missing schema file");
            }
            Optional<byte[]> content = tip.content(path);
            if (content.isEmpty()) {
                throw new Refused("larger than " + DirectoryYaml.MAX_FILE_BYTES + " bytes");
            }
            FormsResult<FormSchema> parsed = FormSchema.parse(path, content.get());
            if (!parsed.isOk()) {
                throw new Refused("not a schema the validator accepts");
            }
            return Objects.requireNonNull(parsed.value());
        }

        /** Reads the YAML of a file of the tip. */
        private Object yaml(String path) throws IOException {
            Optional<byte[]> content = tip.content(path);
            if (content.isEmpty()) {
                throw new Refused("larger than " + DirectoryYaml.MAX_FILE_BYTES + " bytes");
            }
            StoreResult<Object> read = DirectoryYaml.read(content.get());
            if (!read.isOk()) {
                throw new Refused(Objects.requireNonNull(read.detail()));
            }
            return Objects.requireNonNull(read.value());
        }

        /**
         * Checks that the parent of every team is another team of the catalog and that no chain of parents returns to
         * the team it started from; the position of a team is that of its item in the file. A team whose parent is an
         * entry left out of the catalog is left out alone in turn, logged with the path and its position, and so are
         * its descendants; the rest of the catalog stays served.
         */
        private void checkParents(String path, Map<String, CatalogEntry> teams, Map<String, Integer> positions,
                Set<String> leftOut) {
            leaveOutUnderLeftOut(path, teams, positions, leftOut);
            for (CatalogEntry team : teams.values()) {
                String parentId = parentId(team);
                if (parentId != null) {
                    if (parentId.equals(team.id())) {
                        throw new Refused(parentRule(team, positions) + ": the team itself");
                    }
                    if (!teams.containsKey(parentId)) {
                        throw new Refused(parentRule(team, positions) + ": no team of the catalog");
                    }
                }
            }
            Set<String> inCycles = inCycles(teams);
            for (CatalogEntry team : teams.values()) {
                if (inCycles.contains(team.id())) {
                    throw new Refused(parentRule(team, positions) + ": a cycle of teams");
                }
            }
        }

        /**
         * Leaves out every team whose parent is an entry left out of the catalog, and then every team below a team left
         * out so; each is logged with the path and its position, never a value. A team kept with an id wins over a
         * left-out entry with the same id, so its children stay. Every team is visited once, through an index of the
         * children by the id of their parent.
         */
        private void leaveOutUnderLeftOut(String path, Map<String, CatalogEntry> teams,
                Map<String, Integer> positions, Set<String> leftOut) {
            if (leftOut.isEmpty()) {
                return;
            }
            Map<String, List<CatalogEntry>> children = new HashMap<>();
            Deque<CatalogEntry> below = new ArrayDeque<>();
            for (CatalogEntry team : teams.values()) {
                String parentId = parentId(team);
                if (parentId == null) {
                    continue;
                }
                children.computeIfAbsent(parentId, key -> new ArrayList<>()).add(team);
                if (!teams.containsKey(parentId) && leftOut.contains(parentId)) {
                    below.add(team);
                }
            }
            while (!below.isEmpty()) {
                CatalogEntry team = below.poll();
                skipped(path, parentRule(team, positions) + ": a team left out of the catalog");
                teams.remove(team.id());
                leftOut.add(team.id());
                below.addAll(children.getOrDefault(team.id(), List.of()));
            }
        }

        /**
         * Returns the ids of the teams whose chain of parents returns to them; every parent is a team of the catalog.
         * Every team is walked once: a walk ends at a team without a parent, at a team an earlier walk finished, or at a
         * team of its own walk, which closes a cycle of the teams from there on.
         */
        private static Set<String> inCycles(Map<String, CatalogEntry> teams) {
            Set<String> inCycles = new HashSet<>();
            Set<String> finished = new HashSet<>();
            for (String start : teams.keySet()) {
                Map<String, Integer> walk = new LinkedHashMap<>();
                String current = start;
                while (current != null && !finished.contains(current) && !walk.containsKey(current)) {
                    walk.put(current, walk.size());
                    current = parentId(Objects.requireNonNull(teams.get(current)));
                }
                if (current != null && walk.containsKey(current)) {
                    int first = walk.get(current);
                    walk.forEach((id, step) -> {
                        if (step >= first) {
                            inCycles.add(id);
                        }
                    });
                }
                finished.addAll(walk.keySet());
            }
            return inCycles;
        }

        /** Returns the id of the parent team of a team, or {@code null} for a team without a parent. */
        private static @Nullable String parentId(CatalogEntry team) {
            String parent = team.parent();
            return parent == null ? null : parent.substring(DirectoryConfiguration.TEAM.length() + 1);
        }

        /** Returns the key path of the parent of a team, with the position of its item. */
        private static String parentRule(CatalogEntry team, Map<String, Integer> positions) {
            return "[" + positions.get(team.id()) + "]." + PARENT;
        }

        /** Marks a catalog unreadable and logs the refused file, unless the read is quiet. */
        private void refuse(String catalog, String path, @Nullable String rule) {
            readable.remove(catalog);
            unreadableCatalogs.add(catalog);
            if (log == Log.LOGGED) {
                LOGGER.warn(GitDirectoryLogMessages.WARN.FILE_REFUSED, alias, path, rule);
            }
        }

        /**
         * Checks one entry and builds it; the checks run in a fixed order, so the first failing one decides the rule
         * reported.
         */
        private static CatalogEntry checkedEntry(@Nullable Object value, String catalog, Shape shape,
                @Nullable FormSchema schema, String at, EntryValidation validation) {
            Map<String, @Nullable Object> keys = checkKeys(value, shape, at);
            String id = checkId(keys, at);
            String name = checkName(keys, at, id);
            @Nullable String description = checkDescription(keys, at);
            boolean retired = checkRetired(keys, at);
            @Nullable String parent = shape == Shape.TEAM ? checkParent(keys, at) : null;
            Map<String, @Nullable Object> fields = new LinkedHashMap<>();
            if (shape == Shape.COMMUNICATION_TYPE) {
                fields.put(PATTERN_KEY, checkPattern(keys, at));
            }
            if (shape == Shape.APPLICATION) {
                validate(validation, Objects.requireNonNull(schema), keys, at);
                fields.putAll(applicationFields(keys));
            }
            return new CatalogEntry(catalog, id, name, description, retired, parent, fields);
        }

        /** Checks that an entry is a mapping that holds only the keys of its shape, and copies its keys in order. */
        private static Map<String, @Nullable Object> checkKeys(@Nullable Object value, Shape shape, String at) {
            if (!(value instanceof Map<?, ?> map)) {
                throw new Refused(at + ": not a mapping");
            }
            Map<String, @Nullable Object> keys = new LinkedHashMap<>();
            for (Map.Entry<?, ?> pair : map.entrySet()) {
                String key = (String) pair.getKey();
                if (!allowed(shape, key)) {
                    throw new Refused(at + ": unknown key");
                }
                keys.put(key, pair.getValue());
            }
            return keys;
        }

        /** Tells whether an entry of a shape may hold a key; an application entry may hold any key. */
        private static boolean allowed(Shape shape, String key) {
            return switch (shape) {
                case ROLE -> ROLE_KEYS.contains(key);
                case TEAM -> TEAM_KEYS.contains(key);
                case COMMUNICATION_TYPE -> COMMUNICATION_TYPE_KEYS.contains(key);
                case APPLICATION -> true;
            };
        }

        /**
         * Checks the id of an entry; an id that is a scalar other than a string leaves out the entry alone, any other
         * violation refuses the file.
         */
        private static String checkId(Map<String, @Nullable Object> keys, String at) {
            if (!keys.containsKey(ID_KEY)) {
                throw new Refused(at + "." + ID_KEY + ": missing key");
            }
            @Nullable Object value = keys.get(ID_KEY);
            if (!(value instanceof String id)) {
                String rule = at + "." + ID_KEY + ": not a string";
                // the scalar as YAML reads it (007 is 7, 0x7B is 123), which a reference team:<id> to the entry names
                throw isOtherScalar(value) ? new Skipped(rule, String.valueOf(value)) : new Refused(rule);
            }
            if (!ID.matcher(id).matches()) {
                throw new Refused(at + "." + ID_KEY + ": not of the form " + ID.pattern());
            }
            return id;
        }

        /**
         * Checks the name of an entry; a name that is a scalar other than a string leaves out the entry alone, any other
         * violation refuses the file.
         */
        private static String checkName(Map<String, @Nullable Object> keys, String at, String id) {
            @Nullable Object value = keys.get(NAME);
            if (keys.containsKey(NAME) && isOtherScalar(value)) {
                throw new Skipped(at + "." + NAME + ": not a string", id);
            }
            if (!(value instanceof String name) || name.isBlank()) {
                throw new Refused(at + "." + NAME + ": not a non-blank string");
            }
            return name;
        }

        /** Tells whether a value is a scalar other than a string: a number, a boolean or {@code null}. */
        private static boolean isOtherScalar(@Nullable Object value) {
            return value == null || value instanceof Number || value instanceof Boolean;
        }

        /** Checks the optional description of an entry. */
        private static @Nullable String checkDescription(Map<String, @Nullable Object> keys, String at) {
            @Nullable Object description = keys.get(DESCRIPTION);
            if (keys.containsKey(DESCRIPTION) && !(description instanceof String)) {
                throw new Refused(at + "." + DESCRIPTION + ": not a string");
            }
            return (String) description;
        }

        /** Checks the optional retired flag of an entry; an absent flag is {@code false}. */
        private static boolean checkRetired(Map<String, @Nullable Object> keys, String at) {
            @Nullable Object retired = keys.get(RETIRED);
            if (keys.containsKey(RETIRED) && !(retired instanceof Boolean)) {
                throw new Refused(at + "." + RETIRED + ": not a boolean");
            }
            return Boolean.TRUE.equals(retired);
        }

        /** Checks the optional parent reference {@code team:<id>} of a team. */
        private static @Nullable String checkParent(Map<String, @Nullable Object> keys, String at) {
            if (!keys.containsKey(PARENT)) {
                return null;
            }
            if (!(keys.get(PARENT) instanceof String reference)
                    || !reference.startsWith(DirectoryConfiguration.TEAM + ":")
                    || !ID.matcher(reference.substring(DirectoryConfiguration.TEAM.length() + 1)).matches()) {
                throw new Refused(at + "." + PARENT + ": not a reference team:<id>");
            }
            return reference;
        }

        /**
         * Checks the required pattern of a communication type: a string that compiles as a Java regular expression. The
         * refusal names the key path and the rule, never the pattern.
         */
        private static String checkPattern(Map<String, @Nullable Object> keys, String at) {
            if (!keys.containsKey(PATTERN_KEY)) {
                throw new Refused(at + "." + PATTERN_KEY + ": missing key");
            }
            if (!(keys.get(PATTERN_KEY) instanceof String pattern)) {
                throw new Refused(at + "." + PATTERN_KEY + ": not a string");
            }
            try {
                Pattern.compile(pattern);
            } catch (PatternSyntaxException e) {
                // the exception is not carried, because its text holds the pattern
                throw new Refused(at + "." + PATTERN_KEY + ": not a Java regular expression that compiles");
            }
            return pattern;
        }

        /** Returns the fields of an application entry beyond the common ones, in order. */
        private static Map<String, @Nullable Object> applicationFields(Map<String, @Nullable Object> keys) {
            Map<String, @Nullable Object> fields = new LinkedHashMap<>();
            keys.forEach((key, field) -> {
                if (!ROLE_KEYS.contains(key)) {
                    fields.put(key, field);
                }
            });
            return fields;
        }

        /**
         * Validates an application entry against the schema of its catalog, {@code required} included. The one
         * exception {@link SchemaValidator#validate(FormSchema, Map)} and {@link SchemaValidator#required(FormSchema,
         * Map)} declare, an {@link IllegalArgumentException} for data outside the JSON data model or nested deeper than
         * 128 levels, refuses only this catalog; {@link DirectoryYaml} already refuses such data, so it is kept as the
         * documented failure of the called code. Every other exception propagates.
         */
        private static void validate(EntryValidation validation, FormSchema schema,
                Map<String, @Nullable Object> entry, String at) {
            boolean valid;
            try {
                valid = validation.valid(schema, entry);
            } catch (IllegalArgumentException e) {
                // the exception is not carried, because its text could hold a value
                throw new Refused(at + ": outside the data model of the schema validation");
            }
            if (!valid) {
                throw new Refused(at + ": does not match the schema of the catalog");
            }
        }
    }

    /** A file the reading refuses, carrying the rule, never a value. */
    private static class Refused extends RuntimeException {

        private static final long serialVersionUID = 1L;

        Refused(String rule) {
            super(rule, null, false, false);
        }
    }

    /**
     * An entry the reading leaves out alone, carrying its position and the rule, never a value, in its message, and the
     * id a reference to it names, kept only to leave out the teams below it.
     */
    private static final class Skipped extends Refused {

        private static final long serialVersionUID = 1L;

        private final String id;

        Skipped(String rule, String id) {
            super(rule);
            this.id = id;
        }

        /** The id a reference to the left-out entry names. */
        String id() {
            return id;
        }
    }
}
