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

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.Period;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;


import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import org.jspecify.annotations.Nullable;

/**
 * The typed section {@code directory} of the configuration, read from the same already-parsed nested map an application
 * hands to {@code StoreConfiguration.from} of {@code git-store}.
 * <ul>
 * <li>{@value #KEY_REPOSITORY} is required: the alias of the directory's repository, which holds {@code catalog/}.</li>
 * <li>{@value #KEY_PERSONS_REPOSITORY} is optional: the alias of the repository that holds {@code persons/} and
 * {@code erasures.yaml}; it defaults to {@value #KEY_REPOSITORY}.</li>
 * <li>{@value #KEY_CATALOGS} is optional: the list of application catalogs, each with {@code name} (the prefix of its
 * references, {@code [a-z0-9-]+}, none of {@code role}, {@code team} and {@code communication-type}, unique), exactly
 * one of {@code file} (a list file) and {@code directory} (one file {@code <id>.yaml} per entry), and {@code schema}
 * (the JSON Schema of Draft 2020-12 every entry is validated against); every path is relative to the root of the
 * directory's repository.</li>
 * <li>{@value #KEY_CONFIRMATION_INTERVAL} is optional: the confirmation interval of the bound person entries
 * (GDR-DIR-5), an ISO 8601 period as {@link Period#parse(CharSequence)} reads it, positive and no longer than the range
 * of a date ({@link LocalDate#MAX} minus it is computable); absent disables the periodic confirmation.</li>
 * </ul>
 * {@code directory.persons.provider} is not read here: it belongs to {@code StoreConfiguration} of {@code git-store}.
 * Every refusal is {@link StoreOutcome#MALFORMED} with a detail naming the key path and the rule
 * ({@code directory.catalogs[1].file: not a relative path}, positions counted from 0), never a configured value
 * (GDR-NFR-3).
 *
 * @param repository        the alias of the directory's repository
 * @param personsRepository the alias of the persons' repository
 * @param catalogs             the application catalogs, in configuration order
 * @param confirmationInterval the confirmation interval, or {@code null} when the periodic confirmation is disabled
 */
record DirectoryConfiguration(String repository, String personsRepository, List<Catalog> catalogs,
@Nullable Period confirmationInterval) {

    /** The section of the configuration. */
    static final String SECTION = "directory";

    /** The key of the directory's repository. */
    static final String KEY_REPOSITORY = "directory.repository";

    /** The key of the persons' repository. */
    static final String KEY_PERSONS_REPOSITORY = "directory.persons.repository";

    /** The key of the application catalogs. */
    static final String KEY_CATALOGS = "directory.catalogs";

    /** The key of the confirmation interval. */
    static final String KEY_CONFIRMATION_INTERVAL = "directory.confirmation-interval";

    /** The detail of a confirmation interval that is no positive ISO 8601 period; it never names the value. */
    static final String CONFIRMATION_INTERVAL_MALFORMED = KEY_CONFIRMATION_INTERVAL + ": not an ISO 8601 period";

    /**
     * The detail of a confirmation interval longer than the range of a date, so that no date can be computed from it;
     * it never names the value.
     */
    static final String CONFIRMATION_INTERVAL_OUT_OF_RANGE = KEY_CONFIRMATION_INTERVAL
            + ": longer than the range of a date";

    /** The name of the built-in catalog of roles. */
    static final String ROLE = "role";

    /** The name of the built-in catalog of teams. */
    static final String TEAM = "team";

    /** The name of the built-in catalog of communication types. */
    static final String COMMUNICATION_TYPE = "communication-type";

    /** The form of an alias and of a catalog name: lower-case letters, digits and hyphens. */
    static final Pattern NAME = Pattern.compile("[a-z0-9-]+");

    private static final String REPOSITORY_SEGMENT = "repository";
    private static final String PERSONS = "persons";
    private static final String CATALOGS_SEGMENT = "catalogs";
    private static final String NAME_KEY = "name";
    private static final String FILE = "file";
    private static final String DIRECTORY = "directory";
    private static final String SCHEMA = "schema";
    private static final String CONFIRMATION_INTERVAL_SEGMENT = "confirmation-interval";

    /** The keys of an application catalog. */
    private static final Set<String> CATALOG_KEYS = Set.of(NAME_KEY, FILE, DIRECTORY, SCHEMA);

    /**
     * An application catalog of the configuration.
     *
     * @param name      the name of the catalog, the prefix of its references
     * @param file      the path of its list file, or {@code null} when it is a directory catalog
     * @param directory the path of its directory of one file per entry, or {@code null} when it is a list file
     * @param schema    the path of its JSON Schema
     */
    record Catalog(String name, @Nullable String file, @Nullable String directory, String schema) {

        Catalog {
            Objects.requireNonNull(name, NAME_KEY);
            Objects.requireNonNull(schema, SCHEMA);
        }
    }

    DirectoryConfiguration {
        Objects.requireNonNull(repository, REPOSITORY_SEGMENT);
        Objects.requireNonNull(personsRepository, "personsRepository");
        catalogs = List.copyOf(catalogs);
    }

    /**
     * Reads the section {@value #SECTION} of a configuration.
     *
     * @param configuration the root of the configuration, nested maps keyed by segment
     * @return {@link StoreOutcome#OK} with the section, or {@link StoreOutcome#MALFORMED} naming the key path and the
     *         rule
     * @throws NullPointerException if {@code configuration} is {@code null}
     */
    static StoreResult<DirectoryConfiguration> from(Map<String, ?> configuration) {
        Objects.requireNonNull(configuration, "configuration");
        try {
            if (!configuration.containsKey(SECTION)) {
                throw new Malformed(KEY_REPOSITORY + ": missing key");
            }
            if (!(configuration.get(SECTION) instanceof Map<?, ?> section)) {
                throw new Malformed(SECTION + ": not a mapping");
            }
            String repository = alias(section.get(REPOSITORY_SEGMENT), KEY_REPOSITORY);
            String personsRepository = repository;
            if (section.get(PERSONS) instanceof Map<?, ?> persons) {
                if (persons.containsKey(REPOSITORY_SEGMENT)) {
                    personsRepository = alias(persons.get(REPOSITORY_SEGMENT), KEY_PERSONS_REPOSITORY);
                }
            } else if (section.containsKey(PERSONS)) {
                throw new Malformed(SECTION + "." + PERSONS + ": not a mapping");
            }
            List<Catalog> catalogs = section.containsKey(CATALOGS_SEGMENT) ? catalogs(section.get(CATALOGS_SEGMENT)) : List.of();
            @Nullable Period confirmationInterval = section.containsKey(CONFIRMATION_INTERVAL_SEGMENT)
                    ? confirmationInterval(section.get(CONFIRMATION_INTERVAL_SEGMENT)) : null;
            return StoreResult.ok(new DirectoryConfiguration(repository, personsRepository, catalogs,
                    confirmationInterval));
        } catch (Malformed e) {
            return StoreResult.of(StoreOutcome.MALFORMED, Objects.requireNonNull(e.getMessage()));
        }
    }

    /** Checks an alias. */
    private static String alias(@Nullable Object value, String key) {
        if (value == null) {
            throw new Malformed(key + ": missing key");
        }
        if (!(value instanceof String text) || !NAME.matcher(text).matches()) {
            throw new Malformed(key + ": not an alias of the form [a-z0-9-]+");
        }
        return text;
    }

    /**
     * Checks the confirmation interval: an ISO 8601 period that is neither zero nor negative in any unit and no longer
     * than the range of a date; the refusal never names the value.
     */
    private static Period confirmationInterval(@Nullable Object value) {
        if (!(value instanceof String text)) {
            throw new Malformed(CONFIRMATION_INTERVAL_MALFORMED);
        }
        Period period;
        try {
            period = Period.parse(text);
        } catch (DateTimeParseException e) {
            throw new Malformed(CONFIRMATION_INTERVAL_MALFORMED);
        }
        if (period.isZero() || period.getYears() < 0 || period.getMonths() < 0 || period.getDays() < 0) {
            throw new Malformed(CONFIRMATION_INTERVAL_MALFORMED);
        }
        // a period longer than the whole range of a date cannot be subtracted from any date: the subtraction throws
        if (!fitsRangeOfDates(period)) {
            throw new Malformed(CONFIRMATION_INTERVAL_OUT_OF_RANGE);
        }
        return period;
    }

    /** Tells whether a period can be subtracted from the latest date and stays within the range of a date. */
    private static boolean fitsRangeOfDates(Period period) {
        try {
            return !LocalDate.MAX.minus(period).isBefore(LocalDate.MIN);
        } catch (DateTimeException | ArithmeticException e) {
            return false;
        }
    }

    /** Checks the list of application catalogs. */
    private static List<Catalog> catalogs(@Nullable Object value) {
        if (!(value instanceof List<?> list)) {
            throw new Malformed(KEY_CATALOGS + ": not a list");
        }
        List<Catalog> catalogs = new ArrayList<>();
        Set<String> names = new HashSet<>();
        for (int index = 0; index < list.size(); index++) {
            String path = KEY_CATALOGS + "[" + index + "]";
            Catalog catalog = catalog(list.get(index), path);
            if (!names.add(catalog.name())) {
                throw new Malformed(path + "." + NAME_KEY + ": duplicate name");
            }
            catalogs.add(catalog);
        }
        return catalogs;
    }

    /** Checks one application catalog. */
    private static Catalog catalog(@Nullable Object value, String path) {
        if (!(value instanceof Map<?, ?> keys)) {
            throw new Malformed(path + ": not a mapping");
        }
        for (Object key : keys.keySet()) {
            if (!(key instanceof String text) || !CATALOG_KEYS.contains(text)) {
                throw new Malformed(path + ": unknown key");
            }
        }
        @Nullable Object nameValue = keys.get(NAME_KEY);
        if (nameValue == null) {
            throw new Malformed(path + "." + NAME_KEY + ": missing key");
        }
        if (!(nameValue instanceof String name) || !NAME.matcher(name).matches()) {
            throw new Malformed(path + "." + NAME_KEY + ": not of the form [a-z0-9-]+");
        }
        if (ROLE.equals(name) || TEAM.equals(name) || COMMUNICATION_TYPE.equals(name)) {
            throw new Malformed(path + "." + NAME_KEY + ": a name of a built-in catalog");
        }
        boolean hasFile = keys.containsKey(FILE);
        boolean hasDirectory = keys.containsKey(DIRECTORY);
        if (hasFile == hasDirectory) {
            throw new Malformed(path + ": not exactly one of file and directory");
        }
        @Nullable String file = hasFile ? relativePath(keys.get(FILE), path + "." + FILE) : null;
        @Nullable String directory = hasDirectory ? relativePath(keys.get(DIRECTORY), path + "." + DIRECTORY) : null;
        if (!keys.containsKey(SCHEMA)) {
            throw new Malformed(path + "." + SCHEMA + ": missing key");
        }
        String schema = relativePath(keys.get(SCHEMA), path + "." + SCHEMA);
        return new Catalog(name, file, directory, schema);
    }

    /**
     * Checks a relative path: a non-blank string, no leading {@code /}, no empty, {@code .} or {@code ..} segment, no
     * backslash and no control character.
     */
    static String relativePath(@Nullable Object value, String keyPath) {
        if (!(value instanceof String text) || text.isBlank()) {
            throw new Malformed(keyPath + ": not a non-blank string");
        }
        if (!isRelativePath(text)) {
            throw new Malformed(keyPath + ": not a relative path");
        }
        return text;
    }

    /**
     * Tells whether a text is a relative path as {@code KindConfiguration} of {@code git-forms} checks one.
     *
     * @param text the text
     * @return whether it has no leading {@code /}, no empty, {@code .} or {@code ..} segment, no backslash and no control
     *         character
     */
    static boolean isRelativePath(String text) {
        if (text.startsWith("/") || text.indexOf('\\') >= 0 || text.chars().anyMatch(Character::isISOControl)) {
            return false;
        }
        for (String segment : text.split("/", -1)) {
            if (segment.isEmpty() || ".".equals(segment) || "..".equals(segment)) {
                return false;
            }
        }
        return true;
    }

    /** A configuration the reader does not accept, carrying the detail: the key path and the rule. */
    private static final class Malformed extends RuntimeException {

        private static final long serialVersionUID = 1L;

        Malformed(String detail) {
            super(detail, null, false, false);
        }
    }
}
