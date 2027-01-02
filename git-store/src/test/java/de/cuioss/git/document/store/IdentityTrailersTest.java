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
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.Period;
import java.time.ZoneOffset;
import java.util.AbstractList;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;


import de.cuioss.git.document.core.JGitRepositoryOperations;
import de.cuioss.git.document.core.RemotePolicy;
import de.cuioss.git.document.store.DocumentCollection.Kind;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.storage.file.FileRepositoryBuilder;
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The identity trailers of GDR-STORE-13: the exact trailer block {@link IdentityTrailers} appends, {@code Actor}
 * followed by the trailers of the {@link Attestation} verbatim and in their order and, for a marked attestation only,
 * {@code Identity-Verification: performed} after them and, for a version commit, {@code Source-Commit} last; the
 * reading of an attestation once per call with its required keys; the reserved keys and the count bound tested before
 * the list is copied; the check of a caller's message for a line that starts with {@code ---}; and, against a
 * {@code git-testing} local remote, the trailers on save and version commits only, never on a draft commit, with no
 * address in a trailer or a commit header.
 * <p>
 * Pseudonyms, messages and values are generated; the trailer keys of the store, the layout and the details are the
 * specified vocabulary and kept as literals, and the attestation keys are neutral examples.
 */
@EnableGeneratorController
@DisplayName("Identity trailers (GDR-STORE-13)")
class IdentityTrailersTest {

    @TempDir
    Path temp;

    private static String word() {
        return Generators.strings("abcdefghijklmnopqrstuvwxyz", 8, 16).next();
    }

    private static String pseudonym() {
        return Generators.strings("abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789-", 8, 24).next();
    }

    private static Instant time() {
        return Instant.ofEpochSecond(Generators.integers(1_000_000_000, 2_000_000_000).next());
    }

    private static <V> V value(StoreResult<V> result) {
        assertTrue(result.isOk(), () -> "accepted: " + result.detail());
        return Objects.requireNonNull(result.value(), "a success carries its value");
    }

    private static List<Trailer> trailers() {
        return List.of(new Trailer("Example-Key", word()), new Trailer("Another-Key", word() + " " + word()),
                new Trailer("Third-Key", word()));
    }

    private static String append(String message, String pseudonym, List<Trailer> trailers, boolean verified) {
        return value(IdentityTrailers.append(message, pseudonym,
                new IdentityTrailers.Checked(trailers, verified, null)));
    }

    private static String append(String message, String pseudonym, List<Trailer> trailers, boolean verified,
            String sourceCommit) {
        return value(IdentityTrailers.append(message, pseudonym,
                new IdentityTrailers.Checked(trailers, verified, null), sourceCommit));
    }

    /** The trailer of an operation: one of the two reserved keys with a generated value. */
    private static Trailer operation() {
        return new Trailer(Generators.fixedValues(Attestation.TRANSITION, Attestation.STAGE).next(),
                word() + "." + word());
    }

    private static String objectId() {
        return Generators.strings("0123456789abcdef", 40, 40).next();
    }

    private static String block(List<Trailer> trailers) {
        var lines = new StringBuilder();
        trailers.forEach(trailer -> lines.append(trailer.key()).append(": ").append(trailer.value()).append('\n'));
        return lines.toString();
    }

    @Nested
    @DisplayName("Trailer block")
    class Block {

        @Test
        @DisplayName("GDR-STORE-13: Actor, then the attestation verbatim and in its order, after a blank line")
        void actorThenAttestation() {
            var message = word() + " " + word();
            var pseudonym = pseudonym();
            var trailers = trailers();

            assertEquals(message + "\n\nActor: " + pseudonym + "\n" + block(trailers),
                    append(message, pseudonym, trailers, false), "the exact trailer block");
        }

        @Test
        @DisplayName("GDR-STORE-13: an empty attestation gives the trailer Actor only")
        void emptyAttestation() {
            var message = word();
            var pseudonym = pseudonym();

            assertEquals(message + "\n\nActor: " + pseudonym + "\n", append(message, pseudonym, List.of(), false),
                    "Actor only");
        }

        @Test
        @DisplayName("GDR-STORE-13: a marked attestation gives Identity-Verification: performed after its trailers")
        void verifiedAfterAttestation() {
            var message = word();
            var pseudonym = pseudonym();
            var trailers = trailers();

            assertEquals(message + "\n\nActor: " + pseudonym + "\n" + block(trailers)
                    + "Identity-Verification: performed\n", append(message, pseudonym, trailers, true),
                    "the evidence trailer last");
        }

        @Test
        @DisplayName("GDR-STORE-13: without the mark there is no Identity-Verification trailer")
        void noEvidenceWithoutMark() {
            var composed = append(word(), pseudonym(), trailers(), false);

            assertFalse(composed.contains("Identity-Verification"), () -> "no evidence trailer: " + composed);
        }

        @Test
        @DisplayName("GDR-STORE-13: the trailing line breaks of the message are stripped before the blank line")
        void trailingLineBreaksStripped() {
            var message = word() + "\n\n" + word();
            var pseudonym = pseudonym();

            var composed = append(message + "\r\n\n\n", pseudonym, List.of(), false);

            assertTrue(composed.startsWith(message + "\n\nActor: " + pseudonym + "\n"),
                    () -> "one blank line before the trailers: " + composed);
        }

        @Test
        @DisplayName("GDR-STORE-13: a pseudonym outside [A-Za-z0-9-]+ is MALFORMED without naming it")
        void invalidPseudonym() {
            var pseudonym = word() + "\n" + word();

            var result = IdentityTrailers.append(word(), pseudonym,
                    new IdentityTrailers.Checked(trailers(), false, null));

            assertEquals(StoreResult.of(StoreOutcome.MALFORMED, "pseudonym: invalid"), result, "malformed");
        }

        @Test
        @DisplayName("GDR-STORE-13: a version commit carries Source-Commit last, after Identity-Verification")
        void sourceCommitLast() {
            var message = word();
            var pseudonym = pseudonym();
            var trailers = trailers();
            var source = objectId();

            assertAll(
                    () -> assertEquals(message + "\n\nActor: " + pseudonym + "\n" + block(trailers)
                            + "Identity-Verification: performed\nSource-Commit: " + source + "\n",
                            append(message, pseudonym, trailers, true, source), "Source-Commit after the evidence"),
                    () -> assertEquals(message + "\n\nActor: " + pseudonym + "\n" + block(trailers) + "Source-Commit: "
                            + source + "\n", append(message, pseudonym, trailers, false, source),
                            "Source-Commit after the attestation"));
        }

        @Test
        @DisplayName("GDR-STORE-13: the trailer of an operation follows Actor, before the attestation")
        void operationAfterActor() {
            var message = word();
            var pseudonym = pseudonym();
            var trailers = trailers();
            var operation = operation();
            var source = objectId();

            var composed = value(IdentityTrailers.append(message, pseudonym,
                    new IdentityTrailers.Checked(trailers, true, operation), source));

            assertEquals(message + "\n\nActor: " + pseudonym + "\n" + operation.key() + ": " + operation.value() + "\n"
                    + block(trailers) + "Identity-Verification: performed\nSource-Commit: " + source + "\n", composed,
                    "Actor, the operation, the attestation, the evidence, the source commit");
        }

        @Test
        @DisplayName("GDR-STORE-13: a save commit, without a source commit, carries no Source-Commit")
        void noSourceCommitOnSave() {
            var message = word();
            var pseudonym = pseudonym();
            var trailers = trailers();

            var composed = value(IdentityTrailers.append(message, pseudonym,
                    new IdentityTrailers.Checked(trailers, true, null), null));

            assertAll(
                    () -> assertFalse(composed.contains("Source-Commit"), () -> "no Source-Commit: " + composed),
                    () -> assertEquals(append(message, pseudonym, trailers, true), composed,
                            "the same block as without the argument"));
        }
    }

    @Nested
    @DisplayName("Reserved keys and the count bound")
    class Checking {

        @ParameterizedTest(name = "key {0}")
        @ValueSource(strings = {"Actor", "identity-verification", "Source-Commit", "source-commit", "SOURCE-COMMIT",
                "Transition", "transition", "Stage", "STAGE"})
        @DisplayName("GDR-STORE-13: Actor, Transition, Stage, Identity-Verification and Source-Commit are reserved in any case")
        void reserved(String key) {
            var result = IdentityTrailers.check(List.of(new Trailer("Example-Key", word()), new Trailer(key, word())));

            assertAll(
                    () -> assertTrue(IdentityTrailers.isReserved(key), "reserved"),
                    () -> assertEquals(StoreResult.of(StoreOutcome.MALFORMED, "attestation: trailer 2: key reserved"),
                            result, "refused at its position"));
        }

        @Test
        @DisplayName("GDR-STORE-13: a list far above 32 trailers is MALFORMED before it is copied or read")
        void oversizedListNotCopied() {
            int[] reads = {0};
            List<Trailer> huge = new AbstractList<>() {

                @Override
                public Trailer get(int index) {
                    reads[0]++;
                    return new Trailer("Example-Key", word());
                }

                @Override
                public int size() {
                    return Integer.MAX_VALUE;
                }

                @Override
                public Object[] toArray() {
                    reads[0]++;
                    return new Object[0];
                }
            };

            var result = IdentityTrailers.check(huge);

            assertAll(
                    () -> assertEquals(StoreResult.of(StoreOutcome.MALFORMED, "attestation: more than 32 trailers"),
                            result, "the count bound"),
                    () -> assertEquals(0, reads[0], "no entry read and no copy made"));
        }

        @Test
        @DisplayName("GDR-STORE-13: a list that grows to 33 between the bound and the copy is MALFORMED")
        void listGrowsBeforeCopy() {
            var entries = new ArrayList<Trailer>();
            for (int index = 1; index <= 32; index++) {
                entries.add(new Trailer("Key-" + index, word()));
            }
            int[] sizes = {0};
            List<Trailer> growing = new AbstractList<>() {

                @Override
                public Trailer get(int index) {
                    return entries.get(index);
                }

                @Override
                public int size() {
                    return entries.size();
                }

                @Override
                public Object[] toArray() {
                    if (sizes[0]++ == 0) {
                        entries.add(new Trailer("Key-33", word()));
                    }
                    return entries.toArray();
                }
            };

            var result = IdentityTrailers.check(growing);

            assertEquals(StoreResult.of(StoreOutcome.MALFORMED, "attestation: more than 32 trailers"), result,
                    "the copy is bounded again");
        }
    }

    @Nested
    @DisplayName("Message check")
    class MessageCheck {

        @ParameterizedTest(name = "divider {0}")
        @ValueSource(strings = {"---", "--- ", "----", "---x"})
        @DisplayName("GDR-STORE-13: a message with a line that starts with --- is MALFORMED without naming it")
        void dividerRefused(String divider) {
            var first = word();
            var last = word();

            assertAll(
                    () -> assertEquals(StoreResult.of(StoreOutcome.MALFORMED, "message: a line starts with ---"),
                            IdentityTrailers.checkMessage(divider + last), "the first line"),
                    () -> assertEquals(StoreResult.of(StoreOutcome.MALFORMED, "message: a line starts with ---"),
                            IdentityTrailers.checkMessage(first + "\n" + divider + "\n" + last), "after a line feed"),
                    () -> assertEquals(StoreResult.of(StoreOutcome.MALFORMED, "message: a line starts with ---"),
                            IdentityTrailers.checkMessage(first + "\r\n\r\n" + divider), "after CR LF"),
                    () -> assertEquals(StoreResult.of(StoreOutcome.MALFORMED, "message: a line starts with ---"),
                            IdentityTrailers.checkMessage(first + "\r" + divider + last), "after a carriage return"));
        }

        @ParameterizedTest(name = "message {0}")
        @ValueSource(strings = {"", "--", " ---", "a --- b", "x\n -- -", "-- -\n"})
        @DisplayName("GDR-STORE-13: a message without a line that starts with --- is accepted unchanged")
        void otherMessagesAccepted(String message) {
            assertEquals(StoreResult.ok(message), IdentityTrailers.checkMessage(message), "accepted");
        }
    }

    @Nested
    @DisplayName("Reading an attestation")
    class Reading {

        @ParameterizedTest(name = "U+{0}")
        @ValueSource(ints = {0x00, 0x08, 0x0B, 0x0C, 0x1B, 0x7F, 0x85, 0x9B})
        @DisplayName("GDR-STORE-13: a message with a control character is MALFORMED without naming it")
        void controlCharacter(int character) {
            assertEquals(StoreResult.of(StoreOutcome.MALFORMED, "message: a control character"),
                    IdentityTrailers.checkMessage(word() + Character.toString(character) + word()));
        }

        @ParameterizedTest(name = "[{0}]")
        @ValueSource(strings = {"# ", "; ", "// ", "#", " ", "text "})
        @DisplayName("GDR-STORE-13: a scissors line behind any comment text is MALFORMED")
        void scissorsLine(String comment) {
            var line = comment + "------------------------ >8 ------------------------";
            var refused = StoreResult.of(StoreOutcome.MALFORMED, "message: a scissors line");

            assertAll(
                    () -> assertEquals(refused, IdentityTrailers.checkMessage(line), "the only line"),
                    () -> assertEquals(refused, IdentityTrailers.checkMessage(word() + "\r\n" + line + "\r\n"),
                            "after CR LF"),
                    () -> assertEquals(refused, IdentityTrailers.checkMessage(line + word()), "with a text behind it"));
        }

        @ParameterizedTest(name = "[{0}]")
        @ValueSource(strings = {"Actor: x", "ACTOR:x", "actor :x", "Actor \t : x", "Actor:", "Identity-Verification: performed",
                "Transition: x", "stage: x", "Source-Commit: x"})
        @DisplayName("GDR-STORE-13: a line in the form of a reserved trailer is MALFORMED, as Git reads the form")
        void reservedTrailerLine(String line) {
            var refused = StoreResult.of(StoreOutcome.MALFORMED,
                    "message: a line has the form of a reserved trailer");

            assertAll(
                    () -> assertEquals(refused, IdentityTrailers.checkMessage(line), "the only line"),
                    () -> assertEquals(refused, IdentityTrailers.checkMessage(word() + "\r" + line), "after CR"),
                    () -> assertEquals(refused, IdentityTrailers.checkMessage(word() + "\n\n" + line + "\n" + word()),
                            "inside"),
                    () -> assertEquals(refused, IdentityTrailers.checkMessage(word() + "\u2028" + line),
                            "after a line separator"));
        }

        @ParameterizedTest(name = "[{0}]")
        @ValueSource(strings = {"Reviewed: x", "The Actor: x", "Actors: x", "Actor", "Actor x: y", " Actor: x",
                "# a comment", "a\ttab", "-- >8 --", ": Actor"})
        @DisplayName("GDR-STORE-13: an ordinary line is accepted")
        void ordinaryLine(String line) {
            var message = word() + "\n\n" + line + "\n";

            assertEquals(StoreResult.ok(message), IdentityTrailers.checkMessage(message));
        }

        @Test
        @DisplayName("GDR-STORE-13: the trailers are read once and kept as the snapshot every attempt writes")
        void readsOnce() {
            var trailers = trailers();
            int[] calls = {0};
            Attestation attestation = () -> {
                calls[0]++;
                return trailers;
            };

            var checked = value(IdentityTrailers.read(attestation, List.of()));

            assertAll(
                    () -> assertEquals(1, calls[0], "trailers() read once"),
                    () -> assertEquals(trailers, checked.trailers(), "the snapshot"),
                    () -> assertFalse(checked.verified(), "not marked"));
        }

        @Test
        @DisplayName("GDR-STORE-13: a marked attestation is read through its mark")
        void readsMarked() {
            var trailers = trailers();
            Attestation attestation = () -> trailers;

            var checked = value(IdentityTrailers.read(Attestation.verified(attestation), List.of()));

            assertAll(
                    () -> assertEquals(trailers, checked.trailers(), "the trailers of the marked attestation"),
                    () -> assertTrue(checked.verified(), "marked"));
        }

        @Test
        @DisplayName("GDR-STORE-13: an attestation that names an operation is read with it, marked as verified or not")
        void readsOperation() {
            var trailers = trailers();
            var operation = operation();
            Attestation attestation = () -> trailers;

            var outside = value(IdentityTrailers.read(
                    Attestation.operation(Attestation.verified(attestation), operation), List.of()));
            var inside = value(IdentityTrailers.read(
                    Attestation.verified(Attestation.operation(attestation, operation)), List.of()));
            var unmarked = value(IdentityTrailers.read(Attestation.operation(attestation, operation), List.of()));

            assertAll(
                    () -> assertEquals(new IdentityTrailers.Checked(trailers, true, operation), outside,
                            "the operation around the mark"),
                    () -> assertEquals(new IdentityTrailers.Checked(trailers, true, operation), inside,
                            "the mark around the operation"),
                    () -> assertEquals(new IdentityTrailers.Checked(trailers, false, operation), unmarked,
                            "an operation alone marks nothing as verified"),
                    () -> assertEquals(trailers, Attestation.operation(attestation, operation).trailers(),
                            "the trailers of the attestation itself stay without the operation"));
        }

        @Test
        @DisplayName("GDR-STORE-13: of two operations around one attestation the outer one is read")
        void outerOperationWins() {
            var trailers = trailers();
            var inner = operation();
            var outer = new Trailer(Attestation.STAGE, word() + " " + word());
            Attestation attestation = () -> trailers;

            var checked = value(IdentityTrailers.read(
                    Attestation.operation(Attestation.operation(attestation, inner), outer), List.of()));

            assertEquals(outer, checked.operation(), "the outer operation");
        }

        static Stream<Arguments> refusedOperations() {
            return Stream.of(
                    Arguments.of(new Trailer("Example-Key", word()), "key no operation key"),
                    Arguments.of(new Trailer("transition", word()), "key no operation key"),
                    Arguments.of(new Trailer(Attestation.TRANSITION, " "), "value blank"),
                    Arguments.of(new Trailer(Attestation.TRANSITION, word() + "\n" + word()), "value not on one line"),
                    Arguments.of(new Trailer(Attestation.STAGE, word() + "\u0007"), "value control character"),
                    Arguments.of(new Trailer(Attestation.STAGE, "x".repeat(IdentityTrailers.MAX_VALUE_LENGTH + 1)),
                            "value too long"));
        }

        @ParameterizedTest(name = "{1}")
        @MethodSource("refusedOperations")
        @DisplayName("GDR-STORE-13: the trailer of an operation outside its form is MALFORMED, naming the rule only")
        void operationRefused(Trailer operation, String rule) {
            int[] calls = {0};
            Attestation attestation = () -> {
                calls[0]++;
                return trailers();
            };

            var result = IdentityTrailers.read(Attestation.operation(attestation, operation), List.of());

            assertAll(
                    () -> assertEquals(StoreResult.of(StoreOutcome.MALFORMED, "attestation: operation: " + rule),
                            result, "refused with the rule"),
                    () -> assertEquals(0, calls[0], "refused before the attestation is read"));
        }

        @Test
        @DisplayName("GDR-STORE-13: an operation needs an attestation and a trailer")
        void operationArguments() {
            var operation = operation();
            var attestation = Attestation.empty();

            assertAll(
                    () -> assertThrows(NullPointerException.class, () -> Attestation.operation(null, operation)),
                    () -> assertThrows(NullPointerException.class, () -> Attestation.operation(attestation, null)));
        }

        @Test
        @DisplayName("GDR-STORE-13: a required key present in another case is accepted")
        void requiredKeyCaseInsensitive() {
            var trailers = trailers();

            var checked = IdentityTrailers.read(() -> trailers, List.of("example-key", "THIRD-KEY"));

            assertTrue(checked.isOk(), () -> "accepted: " + checked.detail());
        }

        @Test
        @DisplayName("GDR-STORE-13: a missing required key is MALFORMED naming its position in the list")
        void requiredKeyMissing() {
            var trailers = trailers();

            var result = IdentityTrailers.read(() -> trailers, List.of("Example-Key", "Missing-Key"));

            assertEquals(StoreResult.of(StoreOutcome.MALFORMED, "attestation: required trailer 2: missing"), result,
                    "the position, never the key");
        }

        @Test
        @DisplayName("GDR-STORE-13: trailers() returning null is MALFORMED")
        void nullTrailers() {
            Attestation attestation = () -> null;

            var result = IdentityTrailers.read(attestation, List.of());

            assertEquals(StoreResult.of(StoreOutcome.MALFORMED, "attestation: no trailers"), result, "malformed");
        }

        @Test
        @DisplayName("GDR-STORE-13: trailers() throwing propagates unchanged")
        void throwingTrailers() {
            var thrown = new IllegalStateException(word());
            Attestation attestation = () -> {
                throw thrown;
            };

            var failure = assertThrows(IllegalStateException.class, () -> IdentityTrailers.read(attestation, List.of()),
                    "the exception of the attestation is not caught");

            assertSame(thrown, failure, "the same exception");
        }

        @Test
        @DisplayName("GDR-STORE-13: a list that changes an entry after it was read yields only checked trailers")
        void listChangedAfterRead() {
            var checkedTrailer = new Trailer("Example-Key", word());
            var replacement = new Trailer("Example-Key", word() + "\n" + word());
            int[] reads = {0};
            List<Trailer> changing = new AbstractList<>() {

                @Override
                public Trailer get(int index) {
                    return reads[0]++ == 0 ? checkedTrailer : replacement;
                }

                @Override
                public int size() {
                    return 1;
                }
            };

            var result = IdentityTrailers.check(changing);

            if (result.isOk()) {
                var trailers = Objects.requireNonNull(result.value(), "a success carries its value");
                assertAll(
                        () -> assertEquals(List.of(checkedTrailer), trailers, "only the checked entry"),
                        () -> assertTrue(trailers.stream().noneMatch(trailer -> trailer.value().contains("\n")),
                                "no line feed reaches the result"));
            } else {
                assertEquals(StoreOutcome.MALFORMED, result.outcome(), "refused as malformed");
            }
        }
    }

    @Nested
    @DisplayName("Commits")
    class Commits {

        private static StoreConfiguration configuration() {
            Map<String, Object> tree = new LinkedHashMap<>();
            tree.put("save", Map.of("max-attempts", 3));
            tree.put("drafts", Map.of("expiry", Period.ofDays(Generators.integers(1, 90).next()).toString()));
            tree.put("fetch", Map.of("interval", Duration.ofMinutes(Generators.integers(1, 60).next()).toString()));
            tree.put("signing", Map.of("key", word()));
            return value(StoreConfiguration.from(tree, RemotePolicy.localOnly()));
        }

        private static RevCommit parse(Repository repository, String id) throws IOException {
            try (RevWalk walk = new RevWalk(repository)) {
                RevCommit commit = walk.parseCommit(ObjectId.fromString(id));
                walk.parseBody(commit);
                return commit;
            }
        }

        @Test
        @DisplayName("GDR-STORE-13: save and version commits carry the trailers, a draft commit none; no address")
        void trailersOnSaveAndFinalizeOnly(@Remote LocalRemote remote) throws Exception {
            var key = value(DocumentKey.of(value(DocumentCollection.of("c" + word(), Kind.PER_DOCUMENT)),
                    Ulid.next()));
            BranchHoldTest.commit(remote.repository(), StoreReferences.target(key), null,
                    Map.of(InputFixture.below(key, word()), word()));
            var author = new Author(pseudonym(), word() + "@" + word() + ".example");
            var trailers = trailers();
            var attestation = value(Attestation.of(trailers.toArray(Trailer[]::new)));
            var draftMessage = word();
            var saveMessage = word();
            var gitDir = temp.resolve(word() + ".git");
            var user = new TechnicalUser(word(), word() + "@" + word() + ".example",
                    new UsernamePasswordCredentialsProvider(word(), word()));
            var storeRepository = new StoreRepository(word(), remote.uri().toString(), word(), null);

            var persons = new TestPersonDirectory();
            var caller = persons.caller(author);

            try (var writer = value(StoreWriter.open(storeRepository, gitDir, user, configuration(), List.of(),
                         new StoreProviders(TestKeys.ed25519().source(), persons, null),
                         new JGitRepositoryOperations(RemotePolicy.localOnly()), Clock.fixed(time(), ZoneOffset.UTC)))) {
                var draftId = value(writer.draft(caller, key, List.of(InputFixture.put(InputFixture.below(key, word() + "x"), word())), draftMessage));
                var saved = assertInstanceOf(SaveResult.Saved.class,
                        writer.save(caller, attestation, key, Map.of(), saveMessage));
                var version = value(writer.finalizeVersion(caller, attestation, key));

                try (Repository clone = new FileRepositoryBuilder().setGitDir(gitDir.toFile()).setMustExist(true)
                             .build()) {
                    var draft = parse(clone, draftId);
                    var save = parse(remote.repository(), saved.commitId());
                    var finalized = parse(remote.repository(), version.commitId());
                    assertAll(
                            () -> assertEquals(draftMessage, draft.getFullMessage(), "a draft carries no trailer"),
                            () -> assertEquals(append(saveMessage, author.pseudonym(), trailers, false),
                                    save.getFullMessage(), "the save carries Actor and the attestation"),
                            () -> assertEquals(append("Finalize " + key.collection().name() + "/" + key.id() + " v1",
                                    author.pseudonym(), trailers, false, saved.commitId()),
                                    finalized.getFullMessage(),
                                    "the finalize carries Actor, the attestation and the saved commit it finalized"),
                            () -> {
                                for (RevCommit commit : List.of(draft, save, finalized)) {
                                    String raw = new String(commit.getRawBuffer(), StandardCharsets.UTF_8);
                                    assertFalse(raw.contains(Objects.requireNonNull(author.email())),
                                            "no author address in a header or a trailer");
                                    assertFalse(raw.contains(Objects.requireNonNull(user.email())),
                                            "no committer address in a header or a trailer");
                                }
                            });
                }
            }
        }

        @Test
        @DisplayName("GDR-STORE-13: an attestation that names an operation puts its trailer after Actor on save and finalize")
        void operationOnSaveAndFinalize(@Remote LocalRemote remote) throws Exception {
            var key = value(DocumentKey.of(value(DocumentCollection.of("c" + word(), Kind.PER_DOCUMENT)),
                    Ulid.next()));
            BranchHoldTest.commit(remote.repository(), StoreReferences.target(key), null,
                    Map.of(InputFixture.below(key, word()), word()));
            var author = new Author(pseudonym(), null);
            var trailers = trailers();
            var operation = operation();
            var attestation = Attestation.operation(value(Attestation.of(trailers.toArray(Trailer[]::new))), operation);
            var refused = Attestation.operation(attestation, new Trailer(Attestation.TRANSITION, " "));
            var saveMessage = word();
            var gitDir = temp.resolve(word() + ".git");
            var user = new TechnicalUser(word(), null, new UsernamePasswordCredentialsProvider(word(), word()));
            var storeRepository = new StoreRepository(word(), remote.uri().toString(), word(), null);
            var persons = new TestPersonDirectory();
            var caller = persons.caller(author);
            var identity = new IdentityTrailers.Checked(trailers, false, operation);

            try (var writer = value(StoreWriter.open(storeRepository, gitDir, user, configuration(), List.of(),
                         new StoreProviders(TestKeys.ed25519().source(), persons, null),
                         new JGitRepositoryOperations(RemotePolicy.localOnly()), Clock.fixed(time(), ZoneOffset.UTC)))) {
                value(writer.draft(caller, key, List.of(InputFixture.put(InputFixture.below(key, word() + "x"), word())), word()));
                var tipBefore = remote.repository().resolve(StoreReferences.target(key));
                var notSaved = writer.save(caller, refused, key, Map.of(), saveMessage);
                var tipAfterRefusal = remote.repository().resolve(StoreReferences.target(key));
                var saved = assertInstanceOf(SaveResult.Saved.class,
                        writer.save(caller, attestation, key, Map.of(), saveMessage));
                var notFinalized = writer.finalizeVersion(caller, refused, key);
                var version = value(writer.finalizeVersion(caller, attestation, key));

                var save = parse(remote.repository(), saved.commitId());
                var finalized = parse(remote.repository(), version.commitId());
                assertAll(
                        () -> assertEquals(SaveResult.NotSaved.of(StoreResult.of(StoreOutcome.MALFORMED,
                                "attestation: operation: value blank")), notSaved, "a blank operation ends the save"),
                        () -> assertEquals(tipBefore, tipAfterRefusal, "the refused save wrote nothing"),
                        () -> assertEquals(StoreResult.of(StoreOutcome.MALFORMED, "attestation: operation: value blank"),
                                notFinalized, "a blank operation ends the finalize"),
                        () -> assertEquals(value(IdentityTrailers.append(saveMessage, author.pseudonym(), identity)),
                                save.getFullMessage(), "the operation after Actor of the save"),
                        () -> assertEquals(value(IdentityTrailers.append(
                                "Finalize " + key.collection().name() + "/" + key.id() + " v1", author.pseudonym(),
                                identity, saved.commitId())), finalized.getFullMessage(),
                                "the operation after Actor of the version commit, Source-Commit last"),
                        () -> assertTrue(save.getFullMessage().contains("\nActor: " + author.pseudonym() + "\n"
                                + operation.key() + ": " + operation.value() + "\n"), "directly after Actor"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-13: a marked attestation puts Identity-Verification: performed on save and finalize")
        void evidenceOnSaveAndFinalize(@Remote LocalRemote remote) throws Exception {
            var key = value(DocumentKey.of(value(DocumentCollection.of("c" + word(), Kind.PER_DOCUMENT)),
                    Ulid.next()));
            BranchHoldTest.commit(remote.repository(), StoreReferences.target(key), null,
                    Map.of(InputFixture.below(key, word()), word()));
            var author = new Author(pseudonym(), null);
            var trailers = trailers();
            var attestation = Attestation.verified(value(Attestation.of(trailers.toArray(Trailer[]::new))));
            var saveMessage = word();
            var gitDir = temp.resolve(word() + ".git");
            var user = new TechnicalUser(word(), null, new UsernamePasswordCredentialsProvider(word(), word()));
            var storeRepository = new StoreRepository(word(), remote.uri().toString(), word(), null);

            var persons = new TestPersonDirectory();
            var caller = persons.caller(author);

            try (var writer = value(StoreWriter.open(storeRepository, gitDir, user, configuration(), List.of(),
                         new StoreProviders(TestKeys.ed25519().source(), persons, null),
                         new JGitRepositoryOperations(RemotePolicy.localOnly()), Clock.fixed(time(), ZoneOffset.UTC)))) {
                value(writer.draft(caller, key, List.of(InputFixture.put(InputFixture.below(key, word() + "x"), word())), word()));
                var saved = assertInstanceOf(SaveResult.Saved.class,
                        writer.save(caller, attestation, key, Map.of(), saveMessage));
                var version = value(writer.finalizeVersion(caller, attestation, key));

                var save = parse(remote.repository(), saved.commitId());
                var finalized = parse(remote.repository(), version.commitId());
                assertAll(
                        () -> assertEquals(append(saveMessage, author.pseudonym(), trailers, true),
                                save.getFullMessage(), "the evidence trailer after the attestation of the save"),
                        () -> assertEquals(append("Finalize " + key.collection().name() + "/" + key.id() + " v1",
                                author.pseudonym(), trailers, true, saved.commitId()), finalized.getFullMessage(),
                                "the evidence trailer after the attestation, Source-Commit last"));
            }
        }
    }
}
