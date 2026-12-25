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
package de.cuioss.git.document.store;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Period;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;


import de.cuioss.git.document.core.RemotePolicy;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.TypedGenerator;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The logical aliases of the registry (GDR-STORE-30): an entry maps an alias to a repository and a path, several
 * aliases share one repository with paths of which none lies in another, an alias rolls over to a further repository
 * from a day on, and every refusal names the position of the entry and never a value.
 * <p>
 * Aliases, remotes and confidentiality classes are generated; the paths, the days and the details are the specified
 * vocabulary and kept as literals.
 */
@EnableGeneratorController
@DisplayName("Logical aliases (GDR-STORE-30)")
class LogicalAliasTest {

    private static final String ORIGIN = "https://git.example";

    private static final RemotePolicy HTTPS = RemotePolicy.httpsOrigin(URI.create(ORIGIN));

    private static final String OVERLAP =
            "repositories[1]: a path that overlaps the path of an earlier entry of the same repository";

    private static final TypedGenerator<String> WORDS =
            Generators.uniqueValues(Generators.strings("abcdefghijklmnopqrstuvwxyz", 8, 16));

    private static String word() {
        return WORDS.next();
    }

    private static String remote() {
        return ORIGIN + "/" + word() + "/" + word() + ".git";
    }

    private static StoreRepository entry(String alias, String remote, String path) {
        return new StoreRepository(alias, remote, path, word(), null, null);
    }

    private static StoreRepository rolled(String alias, String remote, String path, String from) {
        return new StoreRepository(alias, remote, path, word(), null, LocalDate.parse(from));
    }

    private static RepositoryRegistry registry(StoreRepository... entries) {
        StoreResult<RepositoryRegistry> result = RepositoryRegistry.of(List.of(entries), HTTPS);
        assertTrue(result.isOk(), () -> "the registry is accepted: " + result.detail());
        return Objects.requireNonNull(result.value());
    }

    private static void assertRefused(String detail, List<String> values, StoreRepository... entries) {
        StoreResult<RepositoryRegistry> result = RepositoryRegistry.of(List.of(entries), HTTPS);

        assertAll("refused",
                () -> assertEquals(StoreResult.of(StoreOutcome.MALFORMED, detail), result, "the position and the rule"),
                () -> values.forEach(value -> assertFalse(Objects.requireNonNull(result.detail()).contains(value),
                        "the detail names no value")));
    }

    private static Instant at(String day) {
        return LocalDate.parse(day).atStartOfDay(ZoneOffset.UTC).toInstant();
    }

    @Nested
    @DisplayName("Several aliases of one repository")
    class Shared {

        @Test
        @DisplayName("GDR-STORE-30: two aliases share one repository with disjoint paths")
        void disjointPaths() {
            var remote = remote();
            var first = entry(word(), remote, "isms/assessments");
            var second = entry(word(), remote, "isms/register");
            var third = entry(word(), remote, "isms-archive");

            var registry = registry(first, second, third);

            assertAll("the aliases",
                    () -> assertEquals(List.of(first, second, third), registry.repositories(), "all are registered"),
                    () -> assertEquals(List.of(first), registry.repositories(first.alias()), "the first alias"),
                    () -> assertEquals(List.of(second), registry.repositories(second.alias()), "the second alias"),
                    () -> assertEquals(first.physical(), second.physical(), "one physical repository"));
        }

        @ParameterizedTest(name = "[{0}] and [{1}]")
        @CsvSource(value = {"isms,isms", "isms,isms/register", "isms/register,isms", "'',isms", "isms,''",
                "'',''", "a/b/c,a/b"})
        @DisplayName("GDR-STORE-30: two aliases of one repository whose paths overlap are MALFORMED, naming the position")
        void overlappingPaths(String firstPath, String secondPath) {
            var remote = remote();
            var first = entry(word(), remote, firstPath);
            var second = entry(word(), remote, secondPath);

            assertRefused(OVERLAP, List.of(first.alias(), second.alias(), remote, "isms"), first, second);
        }

        @Test
        @DisplayName("GDR-STORE-30: the overlap is decided by the physical repository, whatever the spelling of its remote")
        void overlapAcrossSpellings() {
            var name = word();
            var first = entry(word(), ORIGIN + "/" + name + ".git", "shared");
            var second = entry(word(), ORIGIN + ":443/" + name + "/", "shared/below");

            assertRefused(OVERLAP, List.of(name), first, second);
        }

        @Test
        @DisplayName("GDR-STORE-30: a run of separators in a local remote names the same repository, in a remote "
                + "with a host another one")
        void repeatedSeparators() {
            var name = word();
            var local = new StoreRepository(word(), "/repos/" + name, "", "internal", null, null);
            var doubled = new StoreRepository(word(), "/repos//" + name + "/", "", "internal", null, null);
            var fileUrl = new StoreRepository(word(), "file:///repos///" + name + ".git", "", "internal", null, null);
            var hosted = entry(word(), ORIGIN + "/group/" + name, "");
            var hostedDoubled = entry(word(), ORIGIN + "/group//" + name, "");

            assertAll(
                    () -> assertTrue(local.overlaps(doubled), "a doubled separator in a local path"),
                    () -> assertTrue(local.overlaps(fileUrl), "and in a file URL"),
                    () -> assertEquals(local.physical(), doubled.physical(), "one physical repository"),
                    () -> assertFalse(hosted.overlaps(hostedDoubled), "a server may read the two paths apart"));
        }

        @Test
        @DisplayName("GDR-STORE-30: equal paths in two repositories do not overlap")
        void equalPathsElsewhere() {
            var first = entry(word(), remote(), "isms");
            var second = entry(word(), remote(), "isms");

            assertEquals(List.of(first, second), registry(first, second).repositories(), "both are registered");
        }

        @ParameterizedTest(name = "path [{0}]")
        @ValueSource(strings = {"/isms", "isms/", "isms//register", "Isms", "isms/..", ".", "isms register", "a.b"})
        @DisplayName("GDR-STORE-30: a path that is no path of segments [a-z0-9-]+ is MALFORMED, naming the position")
        void invalidPath(String path) {
            var valid = entry(word(), remote(), "");
            var invalid = entry(word(), remote(), path);

            assertRefused("repositories[1]: invalid path", List.of(invalid.alias()), valid, invalid);
        }

        @Test
        @DisplayName("GDR-STORE-30: the alias catalogs is reserved for catalog links")
        void reservedAlias() {
            assertRefused("repositories[0]: reserved alias", List.of(), entry(TypedLink.CATALOGS, remote(), ""));
        }
    }

    @Nested
    @DisplayName("The rollover of an alias")
    class Rollover {

        @Test
        @DisplayName("GDR-STORE-31: an alias names a further repository from a day on, in the order of the days")
        void rollsOver() {
            var alias = word();
            var start = entry(alias, remote(), "isms");
            var third = rolled(alias, remote(), "", "2028-01-01");
            var second = rolled(alias, remote(), "isms", "2027-01-01");
            var other = entry(word(), remote(), "");

            var registry = registry(start, third, other, second);

            assertAll("the repositories of the alias",
                    () -> assertEquals(List.of(start, third, other, second), registry.repositories(),
                            "the registration order"),
                    () -> assertEquals(List.of(start, second, third), registry.repositories(alias), "by their day"),
                    () -> assertEquals(Optional.of(start), registry.current(alias, at("2026-12-31").plusSeconds(86_399)),
                            "before the first day"),
                    () -> assertEquals(Optional.of(second), registry.current(alias, at("2027-01-01")),
                            "from the first day on, in UTC"),
                    () -> assertEquals(Optional.of(second), registry.current(alias, at("2027-12-31")), "until the next"),
                    () -> assertEquals(Optional.of(third), registry.current(alias, at("2031-06-01")), "the last one"),
                    () -> assertEquals(Optional.of(other), registry.current(other.alias(), at("2031-06-01")),
                            "an alias without a rollover"),
                    () -> assertEquals(Optional.empty(), registry.current(word(), at("2027-01-01")),
                            "an unknown alias"));
        }

        @Test
        @DisplayName("GDR-STORE-31: an alias may roll over inside one repository to another path")
        void rollsOverInsideOneRepository() {
            var alias = word();
            var remote = remote();
            var start = entry(alias, remote, "y2026");
            var next = rolled(alias, remote, "y2027", "2027-01-01");

            assertEquals(List.of(start, next), registry(start, next).repositories(alias), "both paths");
        }

        @Test
        @DisplayName("GDR-STORE-31: a second entry of an alias without a day, or with a day twice, is a duplicate alias")
        void duplicateAlias() {
            var alias = word();

            assertAll(
                    () -> assertRefused("repositories[1]: duplicate alias", List.of(alias),
                            entry(alias, remote(), ""), entry(alias, remote(), "")),
                    () -> assertRefused("repositories[2]: duplicate alias", List.of(alias, "2027"),
                            entry(alias, remote(), ""), rolled(alias, remote(), "", "2027-01-01"),
                            rolled(alias, remote(), "", "2027-01-01")));
        }

        @Test
        @DisplayName("GDR-STORE-31: a rollover without the repository the alias starts with is MALFORMED")
        void rolloverWithoutStart() {
            var alias = word();

            assertRefused("repositories[1]: a rollover of an alias without the repository it starts with",
                    List.of(alias), entry(word(), remote(), ""), rolled(alias, remote(), "", "2027-01-01"));
        }

        @Test
        @DisplayName("GDR-STORE-31: a rollover into the path the alias already has in that repository overlaps")
        void rolloverOntoItself() {
            var alias = word();
            var remote = remote();

            assertRefused(OVERLAP, List.of(alias), entry(alias, remote, "isms"),
                    rolled(alias, remote, "isms", "2027-01-01"));
        }
    }

    @Nested
    @DisplayName("The entry")
    class Entry {

        @Test
        @DisplayName("GDR-STORE-30: an entry created without a path lies at the root and starts its alias")
        void defaults() {
            var entry = new StoreRepository(word(), remote(), word(), Period.ofYears(3));

            assertAll(
                    () -> assertEquals("", entry.path(), "the root"),
                    () -> assertNull(entry.from(), "no day"),
                    () -> assertEquals(Period.ofYears(3), entry.retention(), "the retention period"));
        }

        @Test
        @DisplayName("GDR-STORE-30, GDR-NFR-3: an entry renders its path and its day, and its remote without a secret")
        void rendering() {
            var secret = "pw" + word();
            var entry = new StoreRepository("register", "https://user:" + secret + "@git.example/x.git", "isms",
                    "internal", null, LocalDate.parse("2027-01-01"));

            assertAll(
                    () -> assertEquals("StoreRepository[alias=register, remote=https://git.example/x.git, path=isms, "
                            + "confidentiality=internal, retention=null, from=2027-01-01]", entry.toString()),
                    () -> assertFalse(entry.toString().contains(secret), "no password"));
        }

        @Test
        @DisplayName("GDR-STORE-30: the record refuses a null path and tells a path from another text")
        void pathChecks() {
            String none = nothing();
            var remote = remote();

            assertAll(
                    () -> assertThrows(NullPointerException.class,
                            () -> new StoreRepository("register", remote, none, "internal", null, null)),
                    () -> assertTrue(StoreRepository.isPath(""), "the root"),
                    () -> assertTrue(StoreRepository.isPath("isms/register-2"), "segments"),
                    () -> assertFalse(StoreRepository.isPath("isms/"), "a trailing slash"),
                    () -> assertFalse(StoreRepository.isPath("Isms"), "an upper-case letter"));
        }

        @Test
        @DisplayName("GDR-STORE-30: two entries overlap only in one physical repository")
        void overlaps() {
            var remote = remote();
            var around = entry(word(), remote, "isms");
            var below = entry(word(), remote, "isms/register");
            var beside = entry(word(), remote, "isms-register");
            var elsewhere = entry(word(), remote(), "isms");
            StoreRepository none = nothing();

            assertAll(
                    () -> assertTrue(around.overlaps(below), "a path below"),
                    () -> assertTrue(below.overlaps(around), "a path around"),
                    () -> assertFalse(around.overlaps(beside), "a path that only begins alike"),
                    () -> assertFalse(around.overlaps(elsewhere), "another repository"),
                    () -> assertThrows(NullPointerException.class, () -> around.overlaps(none)));
        }
    }

    @Nested
    @DisplayName("The configuration")
    class Configuration {

        private static Map<String, Object> tree(List<Map<String, Object>> repositories) {
            Map<String, Object> tree = new LinkedHashMap<>();
            tree.put("save", Map.of("max-attempts", 3));
            tree.put("drafts", Map.of("expiry", "P30D"));
            tree.put("fetch", Map.of("interval", "PT5M"));
            tree.put("repositories", repositories);
            return tree;
        }

        private static Map<String, Object> repository(String alias, String remote, Map<String, String> further) {
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("alias", alias);
            entry.put("remote", remote);
            entry.put("confidentiality", "internal");
            entry.putAll(further);
            return entry;
        }

        @Test
        @DisplayName("GDR-STORE-30: the keys path and from of an entry are read, both optional")
        void readsPathAndFrom() {
            var alias = word();
            var first = remote();
            var second = remote();
            var tree = tree(List.of(
                    repository(alias, first, Map.of("path", "isms")),
                    repository(alias, second, Map.of("from", "2027-01-01")),
                    repository("other", first, Map.of("path", "other"))));

            StoreResult<StoreConfiguration> read = StoreConfiguration.from(tree, HTTPS);

            StoreResult<StoreConfiguration> root = StoreConfiguration.from(
                    tree(List.of(repository(alias, first, Map.of("path", "")))), HTTPS);
            StoreResult<StoreConfiguration> blank = StoreConfiguration.from(
                    tree(List.of(repository(alias, first, Map.of("path", " ")))), HTTPS);

            assertTrue(read.isOk(), () -> "read: " + read.detail());
            assertTrue(root.isOk(), () -> "an empty path is the root: " + root.detail());
            assertEquals("", Objects.requireNonNull(root.value()).repositories().repositories(alias).getFirst().path(),
                    "the root");
            assertEquals(StoreResult.of(StoreOutcome.MALFORMED, "repositories[0].path is malformed"), blank,
                    "a path of white space only");
            var registry = Objects.requireNonNull(read.value()).repositories();
            assertEquals(List.of(new StoreRepository(alias, first, "isms", "internal", null, null),
                            new StoreRepository(alias, second, "", "internal", null, LocalDate.parse("2027-01-01"))),
                    registry.repositories(alias), "the repositories of the alias");
        }

        @ParameterizedTest(name = "from [{0}]")
        @ValueSource(strings = {"2027-13-01", "01.01.2027", "2027-01-01T00:00:00Z", ""})
        @DisplayName("GDR-STORE-30: a from that is no ISO day is MALFORMED, naming the key and never the value")
        void malformedFrom(String from) {
            var tree = tree(
                    List.of(repository(word(), remote(), Map.of()), repository(word(), remote(), Map.of("from", from))));

            StoreResult<StoreConfiguration> read = StoreConfiguration.from(tree, HTTPS);

            assertEquals(StoreResult.of(StoreOutcome.MALFORMED, "repositories[1].from is malformed"), read);
        }

        @Test
        @DisplayName("GDR-STORE-30: a path or a from that is no text is MALFORMED")
        void wrongTypes() {
            Map<String, Object> path = new LinkedHashMap<>(repository(word(), remote(), Map.of()));
            path.put("path", 7);
            Map<String, Object> from = new LinkedHashMap<>(repository(word(), remote(), Map.of()));
            from.put("from", 20270101);

            assertAll(
                    () -> assertEquals(StoreOutcome.MALFORMED,
                            StoreConfiguration.from(tree(List.of(path)), HTTPS).outcome(), "path"),
                    () -> assertEquals(StoreOutcome.MALFORMED,
                            StoreConfiguration.from(tree(List.of(from)), HTTPS).outcome(), "from"));
        }
    }

    /** A {@code null} typed as a non-null value, without a cast. */
    private static <T> T nothing() {
        return null;
    }
}
