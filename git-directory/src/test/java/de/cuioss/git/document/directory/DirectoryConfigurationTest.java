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

import static de.cuioss.git.document.directory.DirectoryFixtures.value;
import static de.cuioss.git.document.directory.DirectoryFixtures.word;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.time.Period;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;


import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The section {@code directory} of the configuration ({@link DirectoryConfiguration}): every key with its default, and
 * every refusal as {@link StoreOutcome#MALFORMED} naming the key path and the rule, never a configured value
 * (GDR-NFR-3).
 */
@EnableGeneratorController
@DisplayName("DirectoryConfiguration: the section directory of the configuration")
class DirectoryConfigurationTest {

    /** A catalog item with the given keys. */
    private static Map<String, Object> catalog(Object... keysAndValues) {
        Map<String, Object> item = new LinkedHashMap<>();
        for (int index = 0; index < keysAndValues.length; index += 2) {
            item.put((String) keysAndValues[index], keysAndValues[index + 1]);
        }
        return item;
    }

    /** A configuration whose section {@code directory} holds the repository and the catalogs. */
    private static Map<String, Object> withCatalogs(String repository, Object catalogs) {
        Map<String, Object> section = new LinkedHashMap<>();
        section.put("repository", repository);
        section.put("catalogs", catalogs);
        return Map.of("directory", section);
    }

    @Test
    @DisplayName("the persons' repository defaults to the directory's repository, the catalogs to none")
    void shouldApplyDefaults() {
        var alias = word();

        var configuration = value(DirectoryConfiguration.from(Map.of("directory", Map.of("repository", alias,
                "persons", Map.of("provider", "git")))));

        assertAll(
                () -> assertEquals(alias, configuration.repository(), "directory.repository"),
                () -> assertEquals(alias, configuration.personsRepository(), "the default of the persons' repository"),
                () -> assertEquals(List.of(), configuration.catalogs(), "no application catalog"),
                () -> assertNull(configuration.confirmationInterval(),
                        "an absent directory.confirmation-interval disables the confirmation"));
    }

    @Test
    @DisplayName("GDR-DIR-5: directory.confirmation-interval is read as an ISO 8601 period")
    void shouldReadConfirmationInterval() {
        var configuration = value(DirectoryConfiguration.from(Map.of("directory", Map.of("repository", word(),
                "confirmation-interval", "P1Y"))));

        assertEquals(Period.ofYears(1), configuration.confirmationInterval(), "the interval");
    }

    @Test
    @DisplayName("GDR-DIR-5: the longest interval within the range of a date is read")
    void shouldReadLongestInterval() {
        var configuration = value(DirectoryConfiguration.from(Map.of("directory", Map.of("repository", word(),
                "confirmation-interval", "P1999999990Y"))));

        assertEquals(Period.ofYears(1_999_999_990), configuration.confirmationInterval(), "the interval");
    }

    @Test
    @DisplayName("directory.persons.repository names another alias, and every catalog is read in order")
    void shouldReadEveryKey() {
        var alias = word();
        var persons = word();
        var schema = word() + "/" + word() + ".json";
        var file = word() + ".yaml";
        var directory = word() + "/" + word();
        Map<String, Object> section = new LinkedHashMap<>();
        section.put("repository", alias);
        section.put("persons", Map.of("repository", persons));
        section.put("catalogs", List.of(catalog("name", "systems", "file", file, "schema", schema),
                catalog("name", "standards", "directory", directory, "schema", schema)));

        var configuration = value(DirectoryConfiguration.from(Map.of("directory", section)));

        assertAll(
                () -> assertEquals(persons, configuration.personsRepository(), "directory.persons.repository"),
                () -> assertEquals(List.of(new DirectoryConfiguration.Catalog("systems", file, null, schema),
                                new DirectoryConfiguration.Catalog("standards", null, directory, schema)),
                        configuration.catalogs(), "the catalogs in configuration order"));
    }

    /** The refused configurations: a description, the configuration, the expected detail and the planted value. */
    static Stream<Arguments> refusals() {
        var planted = word();
        String alias = word();
        String schema = planted + ".json";
        return Stream.of(
                Arguments.of("no section", Map.of(), "directory.repository: missing key", planted),
                Arguments.of("the section not a mapping", Map.of("directory", planted), "directory: not a mapping",
                        planted),
                Arguments.of("no repository", Map.of("directory", Map.of("catalogs", List.of())),
                        "directory.repository: missing key", planted),
                Arguments.of("an alias outside the form", Map.of("directory", Map.of("repository", "A_" + planted)),
                        "directory.repository: not an alias of the form [a-z0-9-]+", planted),
                Arguments.of("persons not a mapping", Map.of("directory", Map.of("repository", alias, "persons",
                        planted)), "directory.persons: not a mapping", planted),
                Arguments.of("a persons' repository outside the form", Map.of("directory", Map.of("repository", alias,
                                "persons", Map.of("repository", planted + "/"))),
                        "directory.persons.repository: not an alias of the form [a-z0-9-]+", planted),
                Arguments.of("catalogs not a list", withCatalogs(alias, planted), "directory.catalogs: not a list",
                        planted),
                Arguments.of("a catalog not a mapping", withCatalogs(alias, List.of(planted)),
                        "directory.catalogs[0]: not a mapping", planted),
                Arguments.of("an unknown key", withCatalogs(alias, List.of(catalog("name", "a", "file", "a.yaml",
                        "schema", schema, planted, planted))), "directory.catalogs[0]: unknown key", planted),
                Arguments.of("no name", withCatalogs(alias, List.of(catalog("file", "a.yaml", "schema", schema))),
                        "directory.catalogs[0].name: missing key", planted),
                Arguments.of("a name outside the form", withCatalogs(alias, List.of(catalog("name", "X" + planted,
                        "file", "a.yaml", "schema", schema))), "directory.catalogs[0].name: not of the form [a-z0-9-]+",
                        planted),
                Arguments.of("the name role", withCatalogs(alias, List.of(catalog("name", "role", "file", "a.yaml",
                        "schema", schema))), "directory.catalogs[0].name: a name of a built-in catalog", planted),
                Arguments.of("the name team", withCatalogs(alias, List.of(catalog("name", "team", "file", "a.yaml",
                        "schema", schema))), "directory.catalogs[0].name: a name of a built-in catalog", planted),
                Arguments.of("a duplicate name", withCatalogs(alias, List.of(
                        catalog("name", planted, "file", "a.yaml", "schema", schema),
                        catalog("name", planted, "file", "b.yaml", "schema", schema))),
                        "directory.catalogs[1].name: duplicate name", planted),
                Arguments.of("both file and directory", withCatalogs(alias, List.of(catalog("name", "a", "file",
                        "a.yaml", "directory", "a", "schema", schema))),
                        "directory.catalogs[0]: not exactly one of file and directory", planted),
                Arguments.of("neither file nor directory", withCatalogs(alias, List.of(catalog("name", "a", "schema",
                        schema))), "directory.catalogs[0]: not exactly one of file and directory", planted),
                Arguments.of("no schema", withCatalogs(alias, List.of(catalog("name", "a", "file", "a.yaml"))),
                        "directory.catalogs[0].schema: missing key", planted),
                Arguments.of("a leading slash", withCatalogs(alias, List.of(catalog("name", "a", "file", "/" + planted,
                        "schema", schema))), "directory.catalogs[0].file: not a relative path", planted),
                Arguments.of("a .. segment", withCatalogs(alias, List.of(catalog("name", "a", "directory", "../"
                        + planted, "schema", schema))), "directory.catalogs[0].directory: not a relative path", planted),
                Arguments.of("an empty segment", withCatalogs(alias, List.of(catalog("name", "a", "file", "a.yaml",
                        "schema", planted + "//s.json"))), "directory.catalogs[0].schema: not a relative path", planted),
                Arguments.of("a backslash", withCatalogs(alias, List.of(catalog("name", "a", "file", planted + "\\a",
                        "schema", schema))), "directory.catalogs[0].file: not a relative path", planted),
                Arguments.of("a control character", withCatalogs(alias, List.of(catalog("name", "a", "file", planted
                        + "\n", "schema", schema))), "directory.catalogs[0].file: not a relative path", planted),
                Arguments.of("a path not a string", withCatalogs(alias, List.of(catalog("name", "a", "file", 7L,
                        "schema", schema))), "directory.catalogs[0].file: not a non-blank string", planted),
                Arguments.of("a confirmation interval outside ISO 8601", Map.of("directory", Map.of("repository",
                                alias, "confirmation-interval", "P" + planted)),
                        "directory.confirmation-interval: not an ISO 8601 period", planted),
                Arguments.of("a zero confirmation interval", Map.of("directory", Map.of("repository", alias,
                                "confirmation-interval", "P0D")), "directory.confirmation-interval: not an ISO 8601 period",
                        planted),
                Arguments.of("a negative confirmation interval", Map.of("directory", Map.of("repository", alias,
                                "confirmation-interval", "P-1M")), "directory.confirmation-interval: not an ISO 8601 period",
                        planted),
                Arguments.of("a confirmation interval not a string", Map.of("directory", Map.of("repository", alias,
                                "confirmation-interval", 365L)), "directory.confirmation-interval: not an ISO 8601 period",
                        planted),
                Arguments.of("a confirmation interval longer than the range of a date", Map.of("directory",
                                Map.of("repository", alias, "confirmation-interval", "P2000000000Y")),
                        DirectoryConfiguration.CONFIRMATION_INTERVAL_OUT_OF_RANGE, planted));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("refusals")
    @DisplayName("a refusal is MALFORMED naming the key path and the rule, never the configured value")
    void shouldRefuseNamingKeyPathOnly(String description, Map<String, ?> configuration, String detail,
            String planted) {
        var result = DirectoryConfiguration.from(configuration);

        assertAll(
                () -> assertEquals(StoreOutcome.MALFORMED, result.outcome(), description),
                () -> assertNull(result.value(), "no value"),
                () -> assertEquals(detail, result.detail(), "the key path and the rule"),
                () -> assertFalse(String.valueOf(result.detail()).contains(planted),
                        "the detail never names the configured value"));
    }
}
