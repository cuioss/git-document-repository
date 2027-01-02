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

import java.math.BigDecimal;
import java.math.BigInteger;
import java.net.URI;
import java.time.Duration;
import java.time.Period;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.logging.Level;
import java.util.stream.Stream;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.RemotePolicy;
import de.cuioss.git.document.store.StoreConfiguration.Anchor;
import de.cuioss.git.document.store.StoreConfiguration.Binaries;
import de.cuioss.git.document.store.StoreConfiguration.Commit;
import de.cuioss.git.document.store.StoreConfiguration.Directory;
import de.cuioss.git.document.store.StoreConfiguration.Drafts;
import de.cuioss.git.document.store.StoreConfiguration.Fetch;
import de.cuioss.git.document.store.StoreConfiguration.Save;
import de.cuioss.git.document.store.StoreConfiguration.Signing;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.TypedGenerator;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.TestLoggerFactory;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The typed configuration of the store (Configuration of {@code git-store}): a full tree, a minimal tree with every
 * documented default, every missing required key, every malformed typed key, unknown keys, the refusal of an anchor
 * key equal to the commit-signing key (GDR-STORE-18), the list {@code commit.required-trailers} with its malformed and
 * reserved entries ({@code Actor}, {@code Identity-Verification}, {@code Source-Commit}, in any case; GDR-STORE-13),
 * and GDR-NFR-3: no refused value appears in a result detail or a
 * log record, and every refusal is logged once as {@code GIT_STORE-100}.
 * <p>
 * Values are generated; the configuration keys, the ISO 8601 texts of the documented defaults and the HTTPS origin
 * {@value #ORIGIN} are the specified vocabulary and kept as literals.
 */
@EnableGeneratorController
@EnableTestLogger(rootLevel = TestLogLevel.DEBUG)
@DisplayName("StoreConfiguration (Configuration of git-store)")
class StoreConfigurationTest {

    /** The HTTPS origin the policy admits. */
    private static final String ORIGIN = "https://git.example";

    private static final RemotePolicy HTTPS = RemotePolicy.httpsOrigin(URI.create(ORIGIN));

    /**
     * The largest {@code drafts.expiry} in whole years that can be subtracted from the epoch in UTC: 1970 minus
     * 1000001969 years is the year -999999999, the first year of {@link java.time.OffsetDateTime}.
     */
    static final String LARGEST_EXPIRY = "P1000001969Y";

    private static final TypedGenerator<String> ALIASES =
            Generators.uniqueValues(Generators.strings("abcdefghijklmnopqrstuvwxyz", 4, 16));

    private static String word() {
        return Generators.letterStrings(8, 20).next();
    }

    private static String alias() {
        return ALIASES.next();
    }

    /**
     * A credential marker of a user or a password: a generated word between tildes. No key, alias, generated word,
     * host or fixed text of a detail or a log record contains a tilde, so the marker cannot occur in the output that
     * is allowed to survive.
     */
    private static String credential() {
        return "~" + word() + "~";
    }

    private static int count() {
        return Generators.integers(1, 10).next();
    }

    private static String httpsRemote() {
        return ORIGIN + "/" + word() + ".git";
    }

    /** A tree carrying exactly the three required keys. */
    private static Map<String, Object> minimal() {
        Map<String, Object> tree = new LinkedHashMap<>();
        put(tree, "save.max-attempts", count());
        put(tree, "drafts.expiry", Period.ofDays(count()).toString());
        put(tree, "fetch.interval", Duration.ofMinutes(count()).toString());
        return tree;
    }

    /** A repository section with every key. */
    private static Map<String, Object> repositorySection(String alias) {
        Map<String, Object> section = new LinkedHashMap<>();
        section.put("alias", alias);
        section.put("remote", httpsRemote());
        section.put("confidentiality", word());
        return section;
    }

    /** Puts a value under a dotted key, creating the maps on the way and replacing a non-map. */
    private static void put(Map<String, Object> tree, String key, Object value) {
        String[] segments = key.split("\\.");
        Map<String, Object> current = tree;
        for (int index = 0; index < segments.length - 1; index++) {
            current = child(current, segments[index]);
        }
        current.put(segments[segments.length - 1], value);
    }

    /** Removes a dotted key. */
    private static void remove(Map<String, Object> tree, String key) {
        String[] segments = key.split("\\.");
        Map<String, Object> current = tree;
        for (int index = 0; index < segments.length - 1; index++) {
            current = child(current, segments[index]);
        }
        current.remove(segments[segments.length - 1]);
    }

    /**
     * Replaces the value under a segment by a mutable copy of the map it holds, or by an empty map for a non-map, and
     * returns the copy; copying the entries avoids an unchecked cast of the nested map.
     */
    private static Map<String, Object> child(Map<String, Object> parent, String segment) {
        Map<String, Object> copy = new LinkedHashMap<>();
        if (parent.get(segment) instanceof Map<?, ?> existing) {
            existing.forEach((name, nested) -> copy.put(String.valueOf(name), nested));
        }
        parent.put(segment, copy);
        return copy;
    }

    private static StoreConfiguration configuration(StoreResult<StoreConfiguration> result) {
        assertTrue(result.isOk(), () -> "the configuration is accepted: " + result.detail());
        return Objects.requireNonNull(result.value(), "a success carries the configuration");
    }

    /** The messages of every log record written in this test. */
    private static List<String> logMessages() {
        List<String> messages = new ArrayList<>();
        for (var logRecord : TestLoggerFactory.getTestHandler().getRecords()) {
            messages.add(String.valueOf(logRecord.getMessage()));
        }
        return messages;
    }

    /**
     * Asserts that the refusal was logged exactly once as {@code GIT_STORE-100}, and that this one WARN record carries
     * the detail of the refusal.
     */
    private static void assertRefusalLogged(StoreResult<?> result) {
        var identifier = GitStoreLogMessages.WARN.START_REFUSED.resolveIdentifierString();
        var detail = Objects.requireNonNull(result.detail());
        var refusals = TestLoggerFactory.getTestHandler().getRecords().stream()
                .filter(logRecord -> Level.WARNING.equals(logRecord.getLevel()))
                .map(logRecord -> String.valueOf(logRecord.getMessage()))
                .filter(message -> message.contains(identifier))
                .toList();
        assertEquals(1, refusals.size(), () -> "exactly one WARN record " + identifier + ": " + refusals);
        assertTrue(refusals.getFirst().contains(detail), () -> "the record " + identifier + " carries the detail");
    }

    /** Asserts a logged {@link StoreOutcome#MALFORMED} refusal with exactly the given detail. */
    private static void assertMalformed(String detail, StoreResult<StoreConfiguration> result) {
        assertEquals(StoreResult.of(StoreOutcome.MALFORMED, detail), result, "the configuration is refused");
        assertRefusalLogged(result);
    }

    /** Asserts that neither the detail of the result nor any log record carries one of the values. */
    private static void assertNoneCarried(StoreResult<?> result, String... values) {
        var detail = Objects.requireNonNull(result.detail());
        var messages = logMessages();
        assertFalse(messages.isEmpty(), "the refusal is logged");
        assertAll(Stream.of(values).<Executable>map(value -> () -> assertAll(
                () -> assertFalse(detail.contains(value), "the detail carries no refused value"),
                () -> assertTrue(messages.stream().noneMatch(message -> message.contains(value)),
                        "no log record carries a refused value"))));
    }

    @Nested
    @DisplayName("Unknown keys of the sections of git-store")
    class UnknownKeys {

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"signing.allowed-signer", "commit.required-trailer", "anchor.providr",
                "store.binaries.maxsize", "save.max-attempt", "drafts.expires", "fetch.intervall",
                "anchor.signed.allowed-signer", "store.binary", "signing.Key"})
        @DisplayName("a misspelled key is malformed and named, never its value")
        void misspelledKey(String key) {
            var tree = minimal();
            var value = word();
            put(tree, key, value);

            var result = StoreConfiguration.from(tree, HTTPS);

            assertMalformed(key + " is unknown", result);
            assertNoneCarried(result, value);
        }

        @Test
        @DisplayName("a misspelled required key is named as unknown, not as missing")
        void misspelledRequiredKey() {
            var tree = minimal();
            remove(tree, "save.max-attempts");
            put(tree, "save.max-attemps", count());

            assertMalformed("save.max-attemps is unknown", StoreConfiguration.from(tree, HTTPS));
        }

        @Test
        @DisplayName("a misspelled key of a repository is named with the position of its entry")
        void misspelledRepositoryKey() {
            var tree = minimal();
            var section = repositorySection(alias());
            section.put("retension", "P1Y");
            put(tree, "repositories", List.of(repositorySection("a" + alias()), section));

            assertMalformed("repositories[1].retension is unknown", StoreConfiguration.from(tree, HTTPS));
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"signing.allowed-signers", "anchor.provider", "store.binaries.max-size"})
        @DisplayName("a key written in one piece at the root, which no section reads, is malformed")
        void dottedKeyAtTheRoot(String key) {
            var tree = minimal();
            tree.put(key, word());

            assertMalformed(key + " is unknown", StoreConfiguration.from(tree, HTTPS));
        }

        @Test
        @DisplayName("a key that is no text is malformed")
        void keyThatIsNoText() {
            var tree = minimal();
            tree.put("commit", Map.of(5, true));

            assertMalformed("commit.5 is unknown", StoreConfiguration.from(tree, HTTPS));
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"commit", "store.binaries", "anchor.signed"})
        @DisplayName("a section that is no map is malformed")
        void sectionThatIsNoMap(String section) {
            var tree = minimal();
            put(tree, section, word());

            var result = StoreConfiguration.from(tree, HTTPS);

            assertAll(
                    () -> assertEquals(StoreOutcome.MALFORMED, result.outcome()),
                    () -> assertTrue(Objects.requireNonNull(result.detail()).startsWith(section + "."),
                            () -> "a key of the section: " + result.detail()));
        }
    }

    @Nested
    @DisplayName("Accepted trees")
    class Accepted {

        @Test
        @DisplayName("a full tree is read into every section")
        void fullTree() {
            var tree = minimal();
            var alias = alias();
            var section = repositorySection(alias);
            var retention = Period.ofYears(count());
            section.put("retention", retention.toString());
            put(tree, "repositories", List.of(section));
            var attempts = count();
            var expiry = Period.ofDays(count());
            var interval = Duration.ofMinutes(count());
            put(tree, "save.max-attempts", attempts);
            put(tree, "drafts.expiry", expiry.toString());
            put(tree, "fetch.interval", interval.toString());
            var signing = new Signing(word(), word(), word());
            put(tree, "signing.key-source", signing.keySource());
            put(tree, "signing.key", Objects.requireNonNull(signing.key()));
            put(tree, "signing.allowed-signers", Objects.requireNonNull(signing.allowedSigners()));
            var signed = new Anchor.Signed(word(), word(), word(), Duration.ofSeconds(count()));
            var anchor = new Anchor(alias(), false, Duration.ofHours(count()), Duration.ofMinutes(count()), signed);
            put(tree, "anchor.provider", Objects.requireNonNull(anchor.provider()));
            put(tree, "anchor.versions", anchor.versions());
            put(tree, "anchor.checkpoint-interval", anchor.checkpointInterval().toString());
            put(tree, "anchor.retry-interval", anchor.retryInterval().toString());
            put(tree, "anchor.signed.key-source", Objects.requireNonNull(signed.keySource()));
            put(tree, "anchor.signed.key", Objects.requireNonNull(signed.key()));
            put(tree, "anchor.signed.allowed-signers", Objects.requireNonNull(signed.allowedSigners()));
            put(tree, "anchor.signed.max-clock-skew", signed.maxClockSkew().toString());
            var directory = new Directory(word());
            put(tree, "directory.persons.provider", directory.personsProvider());
            var commit = new Commit(true, List.of("Example-Key", "Example-Level"));
            put(tree, "commit.email", commit.email());
            put(tree, "commit.required-trailers", commit.requiredTrailers());

            var configuration = configuration(StoreConfiguration.from(tree, HTTPS));

            assertAll(
                    () -> assertEquals(List.of(new StoreRepository(alias, (String) section.get("remote"),
                                    (String) section.get("confidentiality"), retention)),
                            configuration.repositories().repositories(), "the registry"),
                    () -> assertEquals(new Save(attempts), configuration.save(), "save"),
                    () -> assertEquals(new Drafts(expiry), configuration.drafts(), "drafts"),
                    () -> assertEquals(new Fetch(interval), configuration.fetch(), "fetch"),
                    () -> assertEquals(signing, configuration.signing(), "signing"),
                    () -> assertEquals(anchor, configuration.anchor(), "anchor"),
                    () -> assertEquals(directory, configuration.directory(), "directory"),
                    () -> assertEquals(commit, configuration.commit(), "commit"));
        }

        @Test
        @DisplayName("a minimal tree takes every documented default")
        void minimalTree() {
            var configuration = configuration(StoreConfiguration.from(minimal(), HTTPS));

            assertAll(
                    () -> assertTrue(configuration.repositories().repositories().isEmpty(),
                            "repositories: an empty registry"),
                    () -> assertEquals(new Signing("file", null, null), configuration.signing(),
                            "signing: key source file, no key, no allowed signers"),
                    () -> assertNull(configuration.anchor().provider(), "anchor.provider: none"),
                    () -> assertTrue(configuration.anchor().versions(), "anchor.versions: true"),
                    () -> assertEquals(Duration.parse("P1D"), configuration.anchor().checkpointInterval(),
                            "anchor.checkpoint-interval: P1D"),
                    () -> assertEquals(Duration.parse("PT15M"), configuration.anchor().retryInterval(),
                            "anchor.retry-interval: PT15M"),
                    () -> assertEquals(new Anchor.Signed(null, null, null, Duration.parse("PT5M")),
                            configuration.anchor().signed(), "anchor.signed: no key, max-clock-skew PT5M"),
                    () -> assertEquals(new Directory("git"), configuration.directory(),
                            "directory.persons.provider: git"),
                    () -> assertFalse(configuration.commit().email(), "commit.email: false"),
                    () -> assertEquals(List.of(), configuration.commit().requiredTrailers(),
                            "commit.required-trailers: none"));
        }

        @Test
        @DisplayName("an accepted tree logs no refusal")
        void acceptedTreeLogsNothing() {
            configuration(StoreConfiguration.from(minimal(), HTTPS));

            var identifier = GitStoreLogMessages.WARN.START_REFUSED.resolveIdentifierString();
            assertTrue(logMessages().stream().noneMatch(message -> message.contains(identifier)),
                    "no GIT_STORE-100");
        }

        @Test
        @DisplayName("keys of the sections of other modules and of the application are ignored")
        void keysOfOtherSectionsIgnored() {
            var tree = minimal();
            var expected = configuration(StoreConfiguration.from(tree, HTTPS));
            put(tree, word(), word());
            put(tree, word() + "." + word(), count());
            put(tree, "timestamp.url", word());
            put(tree, "directory." + word(), word());
            put(tree, "directory.persons." + word(), List.of(word()));

            var configuration = configuration(StoreConfiguration.from(tree, HTTPS));

            assertAll(
                    () -> assertEquals(expected.save(), configuration.save(), "save unchanged"),
                    () -> assertEquals(expected.signing(), configuration.signing(), "signing unchanged"),
                    () -> assertEquals(expected.anchor(), configuration.anchor(), "anchor unchanged"),
                    () -> assertEquals(expected.directory(), configuration.directory(), "directory unchanged"),
                    () -> assertEquals(expected.commit(), configuration.commit(), "commit unchanged"));
        }

        @ParameterizedTest(name = "max-attempts as {0}")
        @MethodSource("de.cuioss.git.document.store.StoreConfigurationTest#integerForms")
        @DisplayName("save.max-attempts accepts every integral number type within int")
        void integerForms(Number value) {
            var tree = minimal();
            put(tree, "save.max-attempts", value);

            assertEquals(new Save(value.intValue()), configuration(StoreConfiguration.from(tree, HTTPS)).save(),
                    "the number is read");
        }

        @Test
        @DisplayName("save.max-attempts accepts an integral BigDecimal with trailing zeros, converted exactly")
        void integralBigDecimal() {
            var tree = minimal();
            put(tree, "save.max-attempts", new BigDecimal("3.00"));

            assertEquals(new Save(3), configuration(StoreConfiguration.from(tree, HTTPS)).save(),
                    "3.00 is read as 3");
        }

        @Test
        @DisplayName("save.max-attempts accepts exactly its upper bound")
        void maxAttemptsUpperBound() {
            var tree = minimal();
            put(tree, "save.max-attempts", Save.MAX_ATTEMPTS);

            assertEquals(new Save(100), configuration(StoreConfiguration.from(tree, HTTPS)).save(),
                    "the upper bound 100 is read");
        }

        @ParameterizedTest(name = "commit.email = {0}")
        @ValueSource(booleans = {true, false})
        @DisplayName("GDR-NFR-3: commit.email is read as given")
        void commitEmail(boolean email) {
            var tree = minimal();
            put(tree, "commit.email", email);

            assertEquals(new Commit(email, List.of()), configuration(StoreConfiguration.from(tree, HTTPS)).commit(),
                    "the boolean is read");
        }

        @Test
        @DisplayName("GDR-STORE-13: commit.required-trailers is read as a list of keys in its order")
        void requiredTrailersInOrder() {
            var tree = minimal();
            List<String> keys = List.of("Zeta-Key", "Alpha-Key", "example-level", "K9", "k".repeat(64));
            put(tree, "commit.required-trailers", keys);

            assertEquals(keys, configuration(StoreConfiguration.from(tree, HTTPS)).commit().requiredTrailers(),
                    "the keys in configuration order");
        }

        @Test
        @DisplayName("GDR-STORE-13: an empty commit.required-trailers requires no trailer")
        void requiredTrailersEmpty() {
            var tree = minimal();
            put(tree, "commit.required-trailers", List.of());

            assertEquals(List.of(), configuration(StoreConfiguration.from(tree, HTTPS)).commit().requiredTrailers(),
                    "no key");
        }

        @Test
        @DisplayName("GDR-STORE-13: the required keys of the record are an immutable copy")
        void requiredTrailersCopied() {
            List<String> keys = new ArrayList<>(List.of("Example-Key"));

            var commit = new Commit(false, keys);
            keys.add("Other-Key");
            var required = commit.requiredTrailers();

            assertAll(
                    () -> assertEquals(List.of("Example-Key"), required, "a copy"),
                    () -> assertThrows(UnsupportedOperationException.class,
                            () -> required.add("Other-Key"), "immutable"),
                    () -> assertThrows(NullPointerException.class, () -> new Commit(false, null), "no null list"));
        }

        @Test
        @DisplayName("GDR-NFR-3: an omitted commit.email takes the default false")
        void commitEmailDefault() {
            var configuration = configuration(StoreConfiguration.from(minimal(), HTTPS));

            assertAll(
                    () -> assertFalse(configuration.commit().email(), "no e-mail address by default"),
                    () -> assertFalse(Commit.DEFAULT_EMAIL, "the documented default is false"));
        }

        @Test
        @DisplayName("a period in weeks is read as days")
        void periodInWeeks() {
            var tree = minimal();
            put(tree, "drafts.expiry", "P1W");

            assertEquals(new Drafts(Period.ofDays(7)), configuration(StoreConfiguration.from(tree, HTTPS)).drafts(),
                    "P1W is seven days");
        }

        @ParameterizedTest(name = "anchor.provider = {0}")
        @ValueSource(strings = {"signed", "rfc3161"})
        @DisplayName("GDR-STORE-15: an anchor provider id of the alias alphabet is accepted")
        void anchorProviderId(String id) {
            var tree = minimal();
            put(tree, "anchor.provider", id);

            assertEquals(id, configuration(StoreConfiguration.from(tree, HTTPS)).anchor().provider(),
                    "the id is read");
        }

        @Test
        @DisplayName("GDR-NFR-3: the rendering of a configuration carries no key reference")
        void renderingHidesKeys() {
            var tree = minimal();
            var signingKey = word();
            var anchorKey = word();
            put(tree, "signing.key", signingKey);
            put(tree, "anchor.signed.key", anchorKey);

            var rendered = configuration(StoreConfiguration.from(tree, HTTPS)).toString();

            assertAll(
                    () -> assertFalse(rendered.contains(signingKey), "no commit-signing key reference"),
                    () -> assertFalse(rendered.contains(anchorKey), "no anchor key reference"),
                    () -> assertTrue(rendered.contains("key=present"), "only the presence of a key is rendered"));
        }
    }

    static Stream<Number> integerForms() {
        int value = Generators.integers(1, 100).next();
        return Stream.of(value, (long) value, (short) value, (byte) value, BigInteger.valueOf(value),
                BigDecimal.valueOf(value));
    }

    @Nested
    @DisplayName("Missing required keys")
    class Missing {

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"save.max-attempts", "drafts.expiry", "fetch.interval"})
        @DisplayName("a missing required key is refused, naming the key")
        void missingKey(String key) {
            var tree = minimal();
            remove(tree, key);

            assertMalformed(key + " is missing", StoreConfiguration.from(tree, HTTPS));
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"save", "drafts", "fetch"})
        @DisplayName("a missing required section is refused, naming its required key")
        void missingSection(String section) {
            var tree = minimal();
            var required = Map.of("save", "save.max-attempts", "drafts", "drafts.expiry", "fetch", "fetch.interval");
            tree.remove(section);

            assertMalformed(required.get(section) + " is missing", StoreConfiguration.from(tree, HTTPS));
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"alias", "remote", "confidentiality"})
        @DisplayName("GDR-STORE-1: a missing key of a repository is refused, naming its position")
        void missingRepositoryKey(String key) {
            var tree = minimal();
            var second = repositorySection(alias());
            second.remove(key);
            put(tree, "repositories", List.of(repositorySection(alias()), second));

            assertMalformed("repositories[1]." + key + " is missing", StoreConfiguration.from(tree, HTTPS));
        }
    }

    static Stream<Arguments> malformedValues() {
        return Stream.of(
                Arguments.of("save.max-attempts", "3", "save.max-attempts"),
                Arguments.of("save.max-attempts", 0, "save.max-attempts"),
                Arguments.of("save.max-attempts", -1, "save.max-attempts"),
                Arguments.of("save.max-attempts", 101, "save.max-attempts"),
                Arguments.of("save.max-attempts", Integer.MAX_VALUE, "save.max-attempts"),
                Arguments.of("save.max-attempts", 2.5, "save.max-attempts"),
                Arguments.of("save.max-attempts", Long.MAX_VALUE, "save.max-attempts"),
                Arguments.of("save.max-attempts", BigInteger.TWO.pow(40), "save.max-attempts"),
                Arguments.of("save.max-attempts", new BigDecimal("3.01"), "save.max-attempts"),
                Arguments.of("save.max-attempts", new BigDecimal("3000000000"), "save.max-attempts"),
                Arguments.of("save.max-attempts", 3.0f, "save.max-attempts"),
                Arguments.of("save.max-attempts", 3.0d, "save.max-attempts"),
                Arguments.of("save", "three", "save.max-attempts"),
                Arguments.of("drafts.expiry", "PT5M", "drafts.expiry"),
                Arguments.of("drafts.expiry", "P0D", "drafts.expiry"),
                Arguments.of("drafts.expiry", "P-1D", "drafts.expiry"),
                Arguments.of("drafts.expiry", "P1M-1D", "drafts.expiry"),
                Arguments.of("drafts.expiry", 30, "drafts.expiry"),
                Arguments.of("drafts.expiry", "P306783379W", "drafts.expiry"),
                Arguments.of("drafts.expiry", " ", "drafts.expiry"),
                Arguments.of("fetch.interval", "soon", "fetch.interval"),
                Arguments.of("fetch.interval", "PT0S", "fetch.interval"),
                Arguments.of("fetch.interval", "-PT5M", "fetch.interval"),
                Arguments.of("fetch.interval", 5, "fetch.interval"),
                Arguments.of("signing.key-source", 42, "signing.key-source"),
                Arguments.of("signing.key-source", "", "signing.key-source"),
                Arguments.of("signing.key", true, "signing.key"),
                Arguments.of("signing.allowed-signers", List.of(), "signing.allowed-signers"),
                Arguments.of("anchor.provider", 1, "anchor.provider"),
                Arguments.of("anchor.provider", "local signed", "anchor.provider"),
                Arguments.of("anchor.provider", "UPPER", "anchor.provider"),
                Arguments.of("anchor.provider", "a/b", "anchor.provider"),
                Arguments.of("anchor.provider", "a.b", "anchor.provider"),
                // refs/anchoring/checkpoints/ holds the kept checkpoints, whose repair deletes every other reference
                Arguments.of("anchor.provider", "checkpoints", "anchor.provider"),
                Arguments.of("anchor.versions", "true", "anchor.versions"),
                Arguments.of("anchor.checkpoint-interval", "P1Y", "anchor.checkpoint-interval"),
                Arguments.of("anchor.retry-interval", "PT-1M", "anchor.retry-interval"),
                Arguments.of("anchor.signed.key-source", 7, "anchor.signed.key-source"),
                Arguments.of("anchor.signed.key", Map.of(), "anchor.signed.key"),
                Arguments.of("anchor.signed.allowed-signers", 7, "anchor.signed.allowed-signers"),
                Arguments.of("anchor.signed.max-clock-skew", "PT0S", "anchor.signed.max-clock-skew"),
                Arguments.of("anchor.signed", "signed", "anchor.signed.key-source"),
                Arguments.of("directory.persons.provider", 5, "directory.persons.provider"),
                Arguments.of("directory.persons", "ldap", "directory.persons.provider"),
                Arguments.of("commit.email", "true", "commit.email"),
                Arguments.of("commit.email", 1, "commit.email"),
                Arguments.of("commit", "email", "commit.email"),
                Arguments.of("commit.required-trailers", "Example-Key", "commit.required-trailers"),
                Arguments.of("commit.required-trailers", List.of("Example-Key", "in valid"),
                        "commit.required-trailers[1]"),
                Arguments.of("commit.required-trailers", List.of("under_score"), "commit.required-trailers[0]"),
                Arguments.of("commit.required-trailers", List.of("co:lon"), "commit.required-trailers[0]"),
                Arguments.of("commit.required-trailers", List.of("k".repeat(65)), "commit.required-trailers[0]"),
                Arguments.of("commit.required-trailers", List.of("Actor"), "commit.required-trailers[0]"),
                Arguments.of("commit.required-trailers", List.of("Example-Key", "actor"),
                        "commit.required-trailers[1]"),
                Arguments.of("commit.required-trailers", List.of("Identity-Verification"),
                        "commit.required-trailers[0]"),
                Arguments.of("commit.required-trailers", List.of("Example-Key", "IDENTITY-VERIFICATION"),
                        "commit.required-trailers[1]"),
                Arguments.of("commit.required-trailers", List.of("Source-Commit"), "commit.required-trailers[0]"),
                Arguments.of("commit.required-trailers", List.of("Example-Key", "source-commit"),
                        "commit.required-trailers[1]"),
                Arguments.of("commit.required-trailers", List.of("Example-Key", "Other-Key", "SOURCE-COMMIT"),
                        "commit.required-trailers[2]"),
                Arguments.of("commit.required-trailers", List.of(7), "commit.required-trailers[0]"),
                Arguments.of("commit.required-trailers", List.of(" "), "commit.required-trailers[0]"),
                Arguments.of("commit.required-trailers", List.of(""), "commit.required-trailers[0]"),
                Arguments.of("repositories", "register", "repositories"),
                Arguments.of("repositories", List.of("register"), "repositories[0]"));
    }

    @Nested
    @DisplayName("Malformed values")
    class Malformed {

        @ParameterizedTest(name = "{0} = {1}")
        @MethodSource("de.cuioss.git.document.store.StoreConfigurationTest#malformedValues")
        @DisplayName("a malformed typed value is refused, naming the key and never the value")
        void malformedValue(String key, Object value, String namedKey) {
            var tree = minimal();
            put(tree, key, value);

            assertMalformed(namedKey + " is malformed", StoreConfiguration.from(tree, HTTPS));
        }

        @ParameterizedTest(name = "{0} = {1}")
        @CsvSource({
                "fetch.interval, P1000000000000D", "fetch.interval, P36526D",
                "anchor.checkpoint-interval, P1000000000000D", "anchor.checkpoint-interval, PT876625H",
                "anchor.retry-interval, P1000000000000D", "anchor.signed.max-clock-skew, P1000000000000D"})
        @DisplayName("GDR-STORE-18: a duration above 100 years is MALFORMED at configuration time, naming the key")
        void durationAboveBound(String key, String value) {
            var tree = minimal();
            put(tree, key, value);

            assertMalformed(key + " is malformed", StoreConfiguration.from(tree, HTTPS));
        }

        @ParameterizedTest(name = "{0} = 36525 days")
        @ValueSource(strings = {"fetch.interval", "anchor.checkpoint-interval", "anchor.retry-interval",
                "anchor.signed.max-clock-skew"})
        @DisplayName("GDR-STORE-18: a duration of exactly 100 years is accepted")
        void durationAtBound(String key) {
            var tree = minimal();
            put(tree, key, StoreConfiguration.MAX_DURATION.toString());

            assertTrue(StoreConfiguration.from(tree, HTTPS).isOk(), "the bound itself is accepted");
        }

        /**
         * A {@code drafts.expiry} that cannot be subtracted from the epoch in UTC: {@code P2147483647Y}, the largest
         * year count a period holds, and {@code P1000001970Y}, one year beyond {@link #LARGEST_EXPIRY}, both leave the
         * year range of {@link java.time.OffsetDateTime}.
         */
        @ParameterizedTest(name = "drafts.expiry = {0}")
        @ValueSource(strings = {"P2147483647Y", "P1000001970Y"})
        @DisplayName("a drafts.expiry beyond the range of a time is MALFORMED at configuration time, without its value")
        void draftsExpiryBeyondBound(String value) {
            var tree = minimal();
            put(tree, "drafts.expiry", value);

            var result = StoreConfiguration.from(tree, HTTPS);

            assertMalformed("drafts.expiry is malformed", result);
            assertNoneCarried(result, value, value.substring(1, value.length() - 1));
        }

        @ParameterizedTest(name = "drafts.expiry = {0}")
        @ValueSource(strings = {LARGEST_EXPIRY, "P5000Y", "P30D"})
        @DisplayName("a drafts.expiry at the bound, of several thousand years or of days is accepted as given")
        void draftsExpiryWithinBound(String value) {
            var tree = minimal();
            put(tree, "drafts.expiry", value);

            assertEquals(new Drafts(Period.parse(value)), configuration(StoreConfiguration.from(tree, HTTPS)).drafts(),
                    "the period is read");
        }

        @ParameterizedTest(name = "{0} = [{1}]")
        @MethodSource("de.cuioss.git.document.store.StoreConfigurationTest#malformedRepositoryValues")
        @DisplayName("GDR-STORE-1: a malformed value of a repository is refused, naming its position")
        void malformedRepositoryValue(String key, Object value) {
            var tree = minimal();
            var section = repositorySection(alias());
            section.put(key, value);
            put(tree, "repositories", List.of(section));

            assertMalformed("repositories[0]." + key + " is malformed", StoreConfiguration.from(tree, HTTPS));
        }

        @ParameterizedTest(name = "{0}: null")
        @ValueSource(strings = {"save.max-attempts", "signing.key", "anchor.versions", "anchor.signed.max-clock-skew",
                "directory.persons.provider", "commit.email", "repositories"})
        @DisplayName("a key supplied with a null leaf is malformed, not absent, naming the key")
        void nullLeaf(String key) {
            var tree = minimal();
            put(tree, key, nullValue());

            assertMalformed(key + " is malformed", StoreConfiguration.from(tree, HTTPS));
        }

        @ParameterizedTest(name = "{0}: null")
        @MethodSource("de.cuioss.git.document.store.StoreConfigurationTest#nullSections")
        @DisplayName("a section supplied as null is malformed, not absent, naming the first key read below it")
        void nullSection(String section, String namedKey) {
            var tree = minimal();
            put(tree, section, nullValue());

            assertMalformed(namedKey + " is malformed", StoreConfiguration.from(tree, HTTPS));
        }

        @ParameterizedTest(name = "{0}: null")
        @ValueSource(strings = {"alias", "remote", "confidentiality", "retention"})
        @DisplayName("GDR-STORE-1: a key of a repository supplied as null is malformed, naming its position")
        void nullRepositoryKey(String key) {
            var tree = minimal();
            var section = repositorySection(alias());
            section.put(key, nullValue());
            put(tree, "repositories", List.of(section));

            assertMalformed("repositories[0]." + key + " is malformed", StoreConfiguration.from(tree, HTTPS));
        }

        @Test
        @DisplayName("GDR-STORE-1: a duplicate alias of the registry is refused")
        void duplicateAlias() {
            var tree = minimal();
            var alias = alias();
            put(tree, "repositories", List.of(repositorySection(alias), repositorySection(alias)));

            assertMalformed("repositories[1]: duplicate alias", StoreConfiguration.from(tree, HTTPS));
        }

        @Test
        @DisplayName("GDR-STORE-1: a remote the policy refuses is the passed-on REFUSED_BY_POLICY")
        void refusedRemote() {
            var tree = minimal();
            var alias = alias();
            put(tree, "repositories", List.of(repositorySection(alias)));

            var result = StoreConfiguration.from(tree, RemotePolicy.localOnly());

            assertAll(
                    () -> assertEquals(new StoreResult.PassedOn(GitOutcome.REFUSED_BY_POLICY), result.outcome(),
                            "the refusal of the policy is passed on"),
                    () -> assertEquals("repository " + alias + ": remote not permitted by the remote policy",
                            result.detail(), "the detail names the alias"),
                    () -> assertRefusalLogged(result));
        }

        @Test
        @DisplayName("null arguments are refused")
        void refusesNull() {
            Map<String, Object> nullTree = nullValue();
            RemotePolicy nullPolicy = nullValue();
            var tree = minimal();

            assertAll(
                    () -> assertThrows(NullPointerException.class, () -> StoreConfiguration.from(nullTree, HTTPS),
                            "a null tree"),
                    () -> assertThrows(NullPointerException.class, () -> StoreConfiguration.from(tree, nullPolicy),
                            "a null policy"),
                    () -> assertThrows(IllegalArgumentException.class, () -> new Save(0),
                            "a section with no attempt"));
        }

        @Test
        @DisplayName("a section with more attempts than the upper bound is refused")
        void saveAboveUpperBound() {
            int aboveBound = Save.MAX_ATTEMPTS + 1;

            assertThrows(IllegalArgumentException.class, () -> new Save(aboveBound), "101 attempts");
        }
    }

    @Nested
    @DisplayName("Limit of commit.required-trailers (GDR-STORE-13)")
    class RequiredTrailerLimit {

        /** The detail of a list with more distinct keys than an attestation can carry trailers. */
        private static final String REFUSAL = "commit.required-trailers has more than 32 distinct keys";

        /** {@code count} distinct keys of the form of a trailer key. */
        private static List<String> distinctKeys(int count) {
            List<String> keys = new ArrayList<>();
            for (int index = 1; index <= count; index++) {
                keys.add("Key-" + index);
            }
            return keys;
        }

        @Test
        @DisplayName("GDR-STORE-13: exactly 32 distinct required keys are accepted")
        void thirtyTwoAccepted() {
            var tree = minimal();
            var keys = distinctKeys(IdentityTrailers.MAX_TRAILERS);
            put(tree, "commit.required-trailers", keys);

            assertEquals(keys, configuration(StoreConfiguration.from(tree, HTTPS)).commit().requiredTrailers(),
                    "32 keys are read");
        }

        @Test
        @DisplayName("GDR-STORE-13: 33 distinct required keys are MALFORMED, naming the count rule, never a key")
        void thirtyThreeRefused() {
            var tree = minimal();
            put(tree, "commit.required-trailers", distinctKeys(IdentityTrailers.MAX_TRAILERS + 1));

            assertMalformed(REFUSAL, StoreConfiguration.from(tree, HTTPS));
        }

        @Test
        @DisplayName("GDR-STORE-13: a 33rd entry repeating a key in another case leaves 32 distinct keys, accepted")
        void repeatedKeyCountedOnce() {
            var tree = minimal();
            var keys = distinctKeys(IdentityTrailers.MAX_TRAILERS);
            keys.add("KEY-1");
            put(tree, "commit.required-trailers", keys);

            assertEquals(keys, configuration(StoreConfiguration.from(tree, HTTPS)).commit().requiredTrailers(),
                    "33 entries with 32 distinct keys are read");
        }
    }

    static Stream<Arguments> nullSections() {
        return Stream.of(
                Arguments.of("save", "save.max-attempts"),
                Arguments.of("signing", "signing.key-source"),
                Arguments.of("anchor", "anchor.provider"),
                Arguments.of("anchor.signed", "anchor.signed.key-source"),
                Arguments.of("directory", "directory.persons.provider"),
                Arguments.of("directory.persons", "directory.persons.provider"),
                Arguments.of("commit", "commit.email"));
    }

    /**
     * Malformed values of {@code commit.email}: the text {@code true} and an integer, each wrapped in tildes or
     * generated so that no fixed text of a detail or a log record can contain it.
     */
    static Stream<Object> malformedEmails() {
        return Stream.of("~true~", Generators.integers(1_000_000, 9_999_999).next());
    }

    static Stream<Arguments> malformedRepositoryValues() {
        return Stream.of(
                Arguments.of("alias", " "),
                Arguments.of("alias", 7),
                Arguments.of("remote", ""),
                Arguments.of("confidentiality", " "),
                Arguments.of("retention", "P0D"),
                Arguments.of("retention", "PT1H"),
                Arguments.of("retention", "P306783379W"),
                Arguments.of("retention", 10));
    }

    /** Passes {@code null} where the signature forbids it, to exercise the null checks. */
    private static <T> T nullValue() {
        // the null literal converts to every reference type, so no unchecked cast is needed
        return null;
    }

    @Nested
    @DisplayName("Anchor key (GDR-STORE-18)")
    class AnchorKey {

        private static final String REFUSAL = "anchor.signed.key equals the commit-signing key";

        @Test
        @DisplayName("GDR-STORE-18: an anchor key equal to the commit-signing key under the default sources is refused")
        void equalKeyDefaultSources() {
            var tree = minimal();
            var key = word();
            put(tree, "signing.key", key);
            put(tree, "anchor.signed.key", key);

            assertMalformed(REFUSAL, StoreConfiguration.from(tree, HTTPS));
        }

        @Test
        @DisplayName("GDR-STORE-18: an equal key under the same explicit source is refused")
        void equalKeySameSource() {
            var tree = minimal();
            var key = word();
            var source = word();
            put(tree, "signing.key-source", source);
            put(tree, "signing.key", key);
            put(tree, "anchor.signed.key-source", source);
            put(tree, "anchor.signed.key", key);

            assertMalformed(REFUSAL, StoreConfiguration.from(tree, HTTPS));
        }

        @Test
        @DisplayName("GDR-STORE-18: an explicit source file equals the default source of the other key")
        void explicitDefaultSource() {
            var tree = minimal();
            var key = word();
            put(tree, "signing.key", key);
            put(tree, "anchor.signed.key-source", Signing.DEFAULT_KEY_SOURCE);
            put(tree, "anchor.signed.key", key);

            assertMalformed(REFUSAL, StoreConfiguration.from(tree, HTTPS));
        }

        @Test
        @DisplayName("GDR-STORE-18: the same key reference under another source is accepted")
        void equalKeyOtherSource() {
            var tree = minimal();
            var key = word();
            put(tree, "signing.key-source", word());
            put(tree, "signing.key", key);
            put(tree, "anchor.signed.key", key);

            assertEquals(key, configuration(StoreConfiguration.from(tree, HTTPS)).anchor().signed().key(),
                    "the anchor key is kept");
        }

        @Test
        @DisplayName("GDR-STORE-18: different keys and an absent anchor key are accepted")
        void differentKeys() {
            var different = minimal();
            put(different, "signing.key", word());
            put(different, "anchor.signed.key", word());
            var absent = minimal();
            put(absent, "signing.key", word());

            assertAll(
                    () -> configuration(StoreConfiguration.from(different, HTTPS)),
                    () -> assertNull(configuration(StoreConfiguration.from(absent, HTTPS)).anchor().signed().key(),
                            "no anchor key"));
        }
    }

    @Nested
    @DisplayName("No refused value in a detail or a log record (GDR-NFR-3)")
    class NoValue {

        @Test
        @DisplayName("GDR-NFR-3: the refused anchor key is neither in the detail nor logged")
        void anchorKey() {
            var tree = minimal();
            var key = word();
            put(tree, "signing.key", key);
            put(tree, "anchor.signed.key", key);

            var result = StoreConfiguration.from(tree, HTTPS);

            assertRefusalLogged(result);
            assertNoneCarried(result, key);
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"save.max-attempts", "drafts.expiry", "fetch.interval", "anchor.signed.max-clock-skew",
                "commit.email"})
        @DisplayName("GDR-NFR-3: a malformed value is neither in the detail nor logged")
        void malformedValue(String key) {
            var tree = minimal();
            var value = word();
            put(tree, key, value);

            var result = StoreConfiguration.from(tree, HTTPS);

            assertRefusalLogged(result);
            assertNoneCarried(result, value);
        }

        @ParameterizedTest(name = "save.max-attempts = {0}")
        @ValueSource(ints = {101, Integer.MAX_VALUE})
        @DisplayName("GDR-NFR-3: a save.max-attempts above the upper bound is neither in the detail nor logged")
        void maxAttemptsAboveBound(int attempts) {
            var tree = minimal();
            put(tree, "save.max-attempts", attempts);

            var result = StoreConfiguration.from(tree, HTTPS);

            assertMalformed("save.max-attempts is malformed", result);
            assertNoneCarried(result, String.valueOf(attempts));
        }

        @ParameterizedTest(name = "commit.email = {0}")
        @MethodSource("de.cuioss.git.document.store.StoreConfigurationTest#malformedEmails")
        @DisplayName("GDR-NFR-3: a malformed commit.email is neither in the detail nor logged")
        void malformedCommitEmail(Object email) {
            var tree = minimal();
            put(tree, "commit.email", email);

            var result = StoreConfiguration.from(tree, HTTPS);

            assertMalformed("commit.email is malformed", result);
            assertNoneCarried(result, String.valueOf(email));
        }

        @Test
        @DisplayName("GDR-NFR-3: a remote with user information is neither in the detail nor logged")
        void remoteWithUserInformation() {
            var tree = minimal();
            var user = credential();
            var password = credential();
            var path = word();
            var section = repositorySection(alias());
            section.put("remote", "https://" + user + ":" + password + "@git.example/" + path + ".git");
            put(tree, "repositories", List.of(section));

            var result = StoreConfiguration.from(tree, HTTPS);

            assertEquals(StoreOutcome.MALFORMED, result.outcome(), "the remote is refused");
            assertRefusalLogged(result);
            assertNoneCarried(result, user, password, path);
        }

        @Test
        @DisplayName("GDR-NFR-3: a remote the policy refuses is neither in the detail nor logged")
        void refusedRemote() {
            var tree = minimal();
            var host = Generators.strings("abcdefghijklmnopqrstuvwxyz", 8, 16).next() + ".example";
            var section = repositorySection(alias());
            section.put("remote", "https://" + host + "/" + word() + ".git");
            put(tree, "repositories", List.of(section));

            var result = StoreConfiguration.from(tree, HTTPS);

            assertEquals(new StoreResult.PassedOn(GitOutcome.REFUSED_BY_POLICY), result.outcome(),
                    "the remote is refused by the policy");
            assertRefusalLogged(result);
            assertNoneCarried(result, host);
        }
    }

    @Nested
    @DisplayName("The section store.binaries (GDR-STORE-27)")
    class BinariesSection {

        private static final String KEY = "store.binaries.max-size";

        @Test
        @DisplayName("an omitted store.binaries.max-size defaults to 16 MiB")
        void defaultMaxSize() {
            var configuration = configuration(StoreConfiguration.from(minimal(), HTTPS));

            assertAll(
                    () -> assertEquals(Binaries.DEFAULT_MAX_SIZE, 16L * 1024 * 1024, "the default is 16 MiB"),
                    () -> assertEquals(new Binaries(Binaries.DEFAULT_MAX_SIZE), configuration.binaries(),
                            "the default applies"));
        }

        @Test
        @DisplayName("a raised store.binaries.max-size is read, beyond the range of an int as well")
        void raisedMaxSize() {
            long raised = Binaries.DEFAULT_MAX_SIZE + Generators.longs(1, Integer.MAX_VALUE).next();
            long wide = Integer.MAX_VALUE + Generators.longs(1, Integer.MAX_VALUE).next();
            var tree = minimal();
            put(tree, KEY, raised);
            var wideTree = minimal();
            put(wideTree, KEY, BigInteger.valueOf(wide));

            assertAll(
                    () -> assertEquals(raised, configuration(StoreConfiguration.from(tree, HTTPS)).binaries()
                            .maxSize(), "the raised size"),
                    () -> assertEquals(wide, configuration(StoreConfiguration.from(wideTree, HTTPS)).binaries()
                            .maxSize(), "no upper bound of the configuration's own"));
        }

        @ParameterizedTest(name = "store.binaries.max-size = {0}")
        @MethodSource("de.cuioss.git.document.store.StoreConfigurationTest#malformedMaxSizes")
        @DisplayName("a malformed store.binaries.max-size is MALFORMED, its value neither in the detail nor logged")
        void malformedMaxSize(Object maxSize) {
            var tree = minimal();
            put(tree, KEY, maxSize);

            var result = StoreConfiguration.from(tree, HTTPS);

            assertMalformed(KEY + " is malformed", result);
            if (maxSize instanceof String text) {
                // a number may share digits with the identifier GIT_STORE-100; a generated word cannot
                assertNoneCarried(result, text);
            }
        }

        @Test
        @DisplayName("a store.binaries.max-size of null is MALFORMED")
        void nullMaxSize() {
            var tree = minimal();
            Map<String, Object> binaries = new LinkedHashMap<>();
            binaries.put("max-size", null);
            put(tree, "store.binaries", binaries);

            assertMalformed(KEY + " is malformed", StoreConfiguration.from(tree, HTTPS));
        }

        @Test
        @DisplayName("the section refuses a size below 1")
        void sectionRefusesNonPositiveSize() {
            long size = -Generators.longs(0, Long.MAX_VALUE - 1).next();

            assertThrows(IllegalArgumentException.class, () -> new Binaries(size), "a size below 1");
        }
    }

    /** Values of {@code store.binaries.max-size} that are no positive integer of the range of {@code long}. */
    static Stream<Object> malformedMaxSizes() {
        return Stream.of(0, -Generators.integers(1, Integer.MAX_VALUE).next(), word(),
                new BigDecimal(Generators.integers(1, 1000).next() + ".5"),
                BigInteger.valueOf(Long.MAX_VALUE).add(BigInteger.valueOf(Generators.integers(1, 1000).next())),
                (double) Generators.integers(1, 1000).next(), true);
    }
}
