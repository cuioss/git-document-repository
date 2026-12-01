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
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;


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
 * The catalogs are {@code role} from {@value #ROLES}, {@code team} from {@value #TEAMS} and every application catalog of
 * the configuration, read from its list file or from its directory of one file {@code <id>.yaml} per entry. A list file
 * holds a sequence of entries at its root, an entry file one entry, an entry a mapping with the common fields
 * {@code id} (required, {@code [A-Za-z0-9_-]+}, unique in the catalog), {@code name} (required, a non-blank string),
 * {@code description} (optional string) and {@code retired} (optional boolean, default {@code false}); a team may carry
 * {@code parent}, the reference {@code team:<id>} of another team of the catalog. Roles and teams hold no other key; an
 * application entry may hold further fields, and every application entry is validated against the schema of its catalog
 * with {@link SchemaValidator} of {@code git-forms}, the keyword {@code required} included; the id of an entry file must
 * be its file name. A missing file or directory is an empty catalog. A file that breaks a rule, a duplicate id or an
 * entry that violates its schema included, makes its catalog unreadable and is logged as {@code GIT_DIRECTORY-101} with
 * the path and the rule, never a value.
 */
final class CatalogSnapshot {

    /** The list file of the catalog {@code role}. */
    static final String ROLES = "catalog/roles.yaml";

    /** The list file of the catalog {@code team}. */
    static final String TEAMS = "catalog/teams.yaml";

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

    /** The keys of a team. */
    private static final Set<String> TEAM_KEYS = Set.of(ID_KEY, NAME, DESCRIPTION, RETIRED, PARENT);

    private static final SchemaValidator VALIDATOR = new SchemaValidator();

    private final @Nullable String commitId;
    private final Map<String, Map<String, CatalogEntry>> readable;
    private final Set<String> unreadable;

    private CatalogSnapshot(@Nullable String commitId, Map<String, Map<String, CatalogEntry>> readable,
            Set<String> unreadable) {
        this.commitId = commitId;
        this.readable = Collections.unmodifiableMap(readable);
        this.unreadable = Set.copyOf(unreadable);
    }

    /**
     * Reads every catalog from a tip.
     *
     * @param tip           the tip of {@code main} of the directory's repository
     * @param configuration the configuration, with the application catalogs
     * @param alias         the alias of the directory's repository, for the log
     * @return the snapshot
     * @throws IOException if a blob cannot be read
     */
    static CatalogSnapshot read(MainTip tip, DirectoryConfiguration configuration, String alias) throws IOException {
        Map<String, Map<String, CatalogEntry>> readable = new LinkedHashMap<>();
        Set<String> unreadable = new HashSet<>();
        var reader = new Reader(tip, alias, readable, unreadable);
        reader.listFile(DirectoryConfiguration.ROLE, ROLES, Shape.ROLE, null);
        reader.listFile(DirectoryConfiguration.TEAM, TEAMS, Shape.TEAM, null);
        for (DirectoryConfiguration.Catalog catalog : configuration.catalogs()) {
            reader.application(catalog);
        }
        return new CatalogSnapshot(tip.commitId(), readable, unreadable);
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
        return readable.size() + unreadable.size();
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
        if (unreadable.contains(catalog)) {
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
        if (unreadable.contains(catalog)) {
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

    /** The shape of an entry: the keys it may hold. */
    private enum Shape {
        ROLE, TEAM, APPLICATION
    }

    /** The reading of one snapshot: the catalogs found so far and the refusals. */
    private static final class Reader {

        private final MainTip tip;
        private final String alias;
        private final Map<String, Map<String, CatalogEntry>> readable;
        private final Set<String> unreadable;

        Reader(MainTip tip, String alias, Map<String, Map<String, CatalogEntry>> readable, Set<String> unreadable) {
            this.tip = tip;
            this.alias = alias;
            this.readable = readable;
            this.unreadable = unreadable;
        }

        /** Reads a catalog from a list file; a missing file is an empty catalog. */
        void listFile(String catalog, String path, Shape shape, @Nullable FormSchema schema) throws IOException {
            if (!tip.has(path)) {
                readable.put(catalog, Map.of());
                return;
            }
            try {
                if (!(yaml(path) instanceof List<?> items)) {
                    throw new Refused("the root: not a sequence");
                }
                Map<String, CatalogEntry> entries = new LinkedHashMap<>();
                for (int index = 0; index < items.size(); index++) {
                    String at = "[" + index + "]";
                    CatalogEntry entry = entry(items.get(index), catalog, shape, schema, at);
                    if (entries.putIfAbsent(entry.id(), entry) != null) {
                        throw new Refused(at + "." + ID_KEY + ": duplicate id");
                    }
                }
                if (shape == Shape.TEAM) {
                    checkParents(entries);
                }
                readable.put(catalog, Collections.unmodifiableMap(entries));
            } catch (Refused refused) {
                refuse(catalog, path, refused.getMessage());
            }
        }

        /** Reads an application catalog, its schema first. */
        void application(DirectoryConfiguration.Catalog catalog) throws IOException {
            FormSchema schema;
            try {
                schema = schema(catalog.schema());
            } catch (Refused refused) {
                refuse(catalog.name(), catalog.schema(), refused.getMessage());
                return;
            }
            String file = catalog.file();
            if (file != null) {
                listFile(catalog.name(), file, Shape.APPLICATION, schema);
            } else {
                directory(catalog.name(), Objects.requireNonNull(catalog.directory()), schema);
            }
        }

        /** Reads a catalog of one file {@code <id>.yaml} per entry, directly in a directory. */
        private void directory(String catalog, String directory, FormSchema schema) throws IOException {
            String prefix = directory + "/";
            Map<String, CatalogEntry> entries = new LinkedHashMap<>();
            for (String path : tip.files().keySet()) {
                if (!path.startsWith(prefix) || path.indexOf('/', prefix.length()) >= 0 || !path.endsWith(YAML)) {
                    continue;
                }
                String fileName = path.substring(prefix.length(), path.length() - YAML.length());
                try {
                    if (!ID.matcher(fileName).matches()) {
                        throw new Refused("the file name: not an id of the form " + ID.pattern());
                    }
                    CatalogEntry entry = entry(yaml(path), catalog, Shape.APPLICATION, schema, "the root");
                    if (!fileName.equals(entry.id())) {
                        throw new Refused("the root." + ID_KEY + ": not the file name");
                    }
                    entries.put(entry.id(), entry);
                } catch (Refused refused) {
                    refuse(catalog, path, refused.getMessage());
                    return;
                }
            }
            readable.put(catalog, Collections.unmodifiableMap(entries));
        }

        /** Reads and parses the schema of an application catalog. */
        private FormSchema schema(String path) throws IOException {
            if (!tip.has(path)) {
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
         * Checks that the parent of every team is another team of the catalog; the teams are in the order of the file,
         * one per item, so the position counts the items.
         */
        private static void checkParents(Map<String, CatalogEntry> teams) {
            int index = 0;
            for (CatalogEntry team : teams.values()) {
                String parent = team.parent();
                if (parent != null) {
                    String parentId = parent.substring(DirectoryConfiguration.TEAM.length() + 1);
                    if (parentId.equals(team.id())) {
                        throw new Refused("[" + index + "]." + PARENT + ": the team itself");
                    }
                    if (!teams.containsKey(parentId)) {
                        throw new Refused("[" + index + "]." + PARENT + ": no team of the catalog");
                    }
                }
                index++;
            }
        }

        /** Marks a catalog unreadable and logs the refused file. */
        private void refuse(String catalog, String path, @Nullable String rule) {
            readable.remove(catalog);
            unreadable.add(catalog);
            LOGGER.warn(GitDirectoryLogMessages.WARN.FILE_REFUSED, alias, path, rule);
        }
    }

    /** Checks one entry and builds it. */
    private static CatalogEntry entry(@Nullable Object value, String catalog, Shape shape,
            @Nullable FormSchema schema, String at) {
        if (!(value instanceof Map<?, ?> map)) {
            throw new Refused(at + ": not a mapping");
        }
        Map<String, @Nullable Object> keys = new LinkedHashMap<>();
        for (Map.Entry<?, ?> pair : map.entrySet()) {
            String key = (String) pair.getKey();
            if (shape == Shape.ROLE && !ROLE_KEYS.contains(key) || shape == Shape.TEAM && !TEAM_KEYS.contains(key)) {
                throw new Refused(at + ": unknown key");
            }
            keys.put(key, pair.getValue());
        }
        if (!(keys.get(ID_KEY) instanceof String id)) {
            throw new Refused(at + "." + ID_KEY + (keys.containsKey(ID_KEY) ? ": not a string" : ": missing key"));
        }
        if (!ID.matcher(id).matches()) {
            throw new Refused(at + "." + ID_KEY + ": not of the form " + ID.pattern());
        }
        if (!(keys.get(NAME) instanceof String name) || name.isBlank()) {
            throw new Refused(at + "." + NAME + ": not a non-blank string");
        }
        @Nullable Object description = keys.get(DESCRIPTION);
        if (keys.containsKey(DESCRIPTION) && !(description instanceof String)) {
            throw new Refused(at + "." + DESCRIPTION + ": not a string");
        }
        @Nullable Object retired = keys.get(RETIRED);
        if (keys.containsKey(RETIRED) && !(retired instanceof Boolean)) {
            throw new Refused(at + "." + RETIRED + ": not a boolean");
        }
        @Nullable String parent = null;
        if (shape == Shape.TEAM && keys.containsKey(PARENT)) {
            if (!(keys.get(PARENT) instanceof String reference)
                    || !reference.startsWith(DirectoryConfiguration.TEAM + ":")
                    || !ID.matcher(reference.substring(DirectoryConfiguration.TEAM.length() + 1)).matches()) {
                throw new Refused(at + "." + PARENT + ": not a reference team:<id>");
            }
            parent = reference;
        }
        Map<String, @Nullable Object> fields = new LinkedHashMap<>();
        if (shape == Shape.APPLICATION) {
            validate(Objects.requireNonNull(schema), keys, at);
            keys.forEach((key, field) -> {
                if (!ROLE_KEYS.contains(key)) {
                    fields.put(key, field);
                }
            });
        }
        return new CatalogEntry(catalog, id, name, (String) description, Boolean.TRUE.equals(retired), parent, fields);
    }

    /** Validates an application entry against the schema of its catalog, {@code required} included. */
    private static void validate(FormSchema schema, Map<String, @Nullable Object> entry, String at) {
        ValidationResult validation;
        ValidationResult required;
        try {
            validation = VALIDATOR.validate(schema, entry);
            required = VALIDATOR.required(schema, entry);
        } catch (IllegalArgumentException e) {
            throw new Refused(at + ": outside the data model of the schema validation");
        }
        if (!(validation instanceof ValidationResult.Valid) || !(required instanceof ValidationResult.Valid)) {
            throw new Refused(at + ": does not match the schema of the catalog");
        }
    }

    /** A file the reading refuses, carrying the rule, never a value. */
    private static final class Refused extends RuntimeException {

        private static final long serialVersionUID = 1L;

        Refused(String rule) {
            super(rule, null, false, false);
        }
    }
}
