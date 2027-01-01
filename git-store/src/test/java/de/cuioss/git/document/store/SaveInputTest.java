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
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.store.DocumentCollection.Kind;
import de.cuioss.git.document.testing.HermeticGitConfiguration;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.eclipse.jgit.lib.ObjectId;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * What a save takes from its caller: a message that neither hides nor imitates a trailer of the store, as stock Git
 * reads the pushed commit (GDR-STORE-13), and expected blob ids that are compared or refused (GDR-STORE-5).
 */
@HermeticGitConfiguration
@EnableGeneratorController
@DisplayName("Save: the message and the expected blob ids")
class SaveInputTest {

    private static final String SCISSORS = "------------------------ >8 ------------------------";

    @TempDir
    Path temp;

    private static String word() {
        return InputFixture.word();
    }

    /** A document whose working branch holds one file of it. */
    private InputFixture open(LocalRemote remote, String file) throws IOException {
        var key = InputFixture.key(Kind.PER_DOCUMENT);
        BranchHoldTest.commit(remote.repository(), StoreReferences.target(key), null,
                Map.of(InputFixture.below(key, file), word()));
        return InputFixture.open(remote, temp, key);
    }

    @Nested
    @DisplayName("The message (GDR-STORE-13)")
    class Message {

        static Stream<Arguments> refused() {
            return Stream.of(
                    Arguments.of("the scissors line", "# " + SCISSORS, IdentityTrailers.MESSAGE_SCISSORS),
                    Arguments.of("the scissors line behind another comment text", "// " + SCISSORS,
                            IdentityTrailers.MESSAGE_SCISSORS),
                    Arguments.of("a NUL character", "a\0b", IdentityTrailers.MESSAGE_CONTROL),
                    Arguments.of("a forged Actor", "Actor: p-other", IdentityTrailers.MESSAGE_RESERVED),
                    Arguments.of("a forged evidence", "identity-verification : performed",
                            IdentityTrailers.MESSAGE_RESERVED));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("refused")
        @DisplayName("GDR-STORE-13: a message that hides or imitates a trailer is MALFORMED, nothing pushed, the draft kept")
        void refusedMessage(String name, String line, String detail, @Remote LocalRemote remote) throws Exception {
            var file = word();
            try (var fixture = open(remote, file)) {
                var content = word();
                fixture.draft(InputFixture.put(InputFixture.below(fixture.key(), file), content));
                var before = fixture.tip(fixture.target());
                var secret = word();

                var result = fixture.save(Map.of(), secret + "\n\n" + line + "\n" + secret);

                assertAll(name,
                        () -> assertEquals(new SaveResult.NotSaved(StoreOutcome.MALFORMED, detail), result,
                                "the detail names the rule only"),
                        fixture::assertNothingPushed,
                        () -> assertEquals(before, fixture.tip(fixture.target()), "the branch is unchanged"),
                        () -> assertInstanceOf(SaveResult.Saved.class, fixture.save(Map.of(), secret),
                                "the draft is kept and saved with another message"),
                        () -> assertEquals(Map.of(InputFixture.below(fixture.key(), file), content),
                                fixture.files(fixture.target()), "the content of the draft"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-13: stock Git reads the trailers of a message with a tab, a # line and a Name: value line")
        void stockGitReadsTheTrailers(@Remote LocalRemote remote) throws Exception {
            var file = word();
            try (var fixture = open(remote, file)) {
                fixture.draft(InputFixture.put(InputFixture.below(fixture.key(), file), word()));
                var message = word() + "\n\n\tindented " + word() + "\n# " + word() + "\n\nReviewed: " + word();

                var saved = assertInstanceOf(SaveResult.Saved.class, fixture.save(Map.of(), message));

                assertEquals("Actor: " + fixture.pseudonym(), stockTrailers(remote, saved.commitId()),
                        "stock Git reads the block of the store and nothing of the message");
            }
        }

        /** The trailers {@code git log} of stock Git reads from a commit of the remote. */
        private String stockTrailers(LocalRemote remote, String commit) throws IOException, InterruptedException {
            var git = ExternalTools.onPath("git");
            ExternalTools.assumeCrossCheck(git.isPresent(), "git is not on the path");
            var builder = new ProcessBuilder(git.orElseThrow().toString(), "--git-dir",
                    remote.repository().getDirectory().toString(), "log", "-1", "--format=%(trailers)", commit);
            var environment = builder.environment();
            environment.keySet().removeIf(variable -> variable.startsWith("GIT_"));
            environment.put("GIT_CONFIG_NOSYSTEM", "1");
            environment.put("GIT_CONFIG_GLOBAL", temp.resolve("no-config").toString());
            var finished = ExternalTools.run(builder, Files.createTempFile(temp, "git", ".out"), null);
            assertEquals(0, finished.code(), finished::output);
            return finished.output().strip();
        }
    }

    @Nested
    @DisplayName("The expected blob ids (GDR-STORE-5)")
    class Expected {

        @ParameterizedTest(name = "[{0}]")
        @ValueSource(strings = {"/", "//", "../", "./", "\0"})
        @DisplayName("GDR-STORE-5: an expected path that is no repository path is MALFORMED, nothing pushed")
        void noRepositoryPath(String prefix, @Remote LocalRemote remote) throws Exception {
            var file = word();
            try (var fixture = open(remote, file)) {
                var path = InputFixture.below(fixture.key(), file);
                var loaded = fixture.loaded(fixture.target(), path);
                fixture.draft(InputFixture.put(path, word()));
                var theirs = fixture.theirs(fixture.target(), path, word());

                var result = fixture.save(Map.of(prefix + path, loaded), word());

                assertAll(
                        () -> assertEquals(new SaveResult.NotSaved(StoreOutcome.MALFORMED,
                                Binaries.INVALID_EXPECTED_PATH), result, "refused, the path not named"),
                        fixture::assertNothingPushed,
                        () -> assertEquals(theirs, fixture.tip(fixture.target()), "their change stays"));
            }
        }

        /** The ways a step touches a file the draft did not change. */
        enum Touch {
            PUT, DELETE, MOVE_AWAY, MOVE_ONTO, BINARY
        }

        private SaveStep step(InputFixture fixture, Touch touch, String path, String other) {
            return _ -> switch (touch) {
                case PUT -> new SaveStep.Edits(List.of(InputFixture.put(path, word())));
                case DELETE -> new SaveStep.Edits(List.of(new GitTreeEdit.Delete(path)));
                case MOVE_AWAY -> new SaveStep.Edits(List.of(), Map.of(), Map.of(path, other + "moved"));
                case MOVE_ONTO -> new SaveStep.Edits(List.of(), Map.of(), Map.of(other, path));
                case BINARY -> new SaveStep.Edits(List.of(), Map.of(path, fixture.upload(word())), Map.of());
            };
        }

        /** A document with a file the draft changes, one the step touches and one the step moves. */
        private InputFixture three(LocalRemote remote, String drafted, String touched, String other)
                throws IOException {
            var key = InputFixture.key(Kind.PER_DOCUMENT);
            Map<String, String> files = new LinkedHashMap<>();
            for (String name : List.of(drafted, touched, other)) {
                files.put(InputFixture.below(key, name), word());
            }
            BranchHoldTest.commit(remote.repository(), StoreReferences.target(key), null, files);
            var fixture = InputFixture.open(remote, temp, key);
            fixture.draft(InputFixture.put(InputFixture.below(key, drafted), word()));
            return fixture;
        }

        @ParameterizedTest
        @EnumSource(Touch.class)
        @DisplayName("GDR-STORE-5: an expectation for a path only the step touches is a conflict when another user changed the file")
        void stepPathChangedByAnother(Touch touch, @Remote LocalRemote remote) throws Exception {
            var touched = "b" + word();
            var other = "c" + word();
            try (var fixture = three(remote, "a" + word(), touched, other)) {
                var path = InputFixture.below(fixture.key(), touched);
                var loaded = fixture.loaded(fixture.target(), path);
                var theirs = fixture.theirs(fixture.target(), path, word());

                var result = fixture.save(Map.of(path, loaded),
                        step(fixture, touch, path, InputFixture.below(fixture.key(), other)));

                assertAll(
                        () -> assertEquals(new SaveResult.Conflicting(List.of(path)), result, "their change"),
                        fixture::assertNothingPushed,
                        () -> assertEquals(theirs, fixture.tip(fixture.target()), "their change stays"));
            }
        }

        @ParameterizedTest
        @EnumSource(Touch.class)
        @DisplayName("GDR-STORE-5: an expectation for a path only the step touches is met by the file the caller loaded")
        void stepPathAsLoaded(Touch touch, @Remote LocalRemote remote) throws Exception {
            var touched = "b" + word();
            var other = "c" + word();
            try (var fixture = three(remote, "a" + word(), touched, other)) {
                var path = InputFixture.below(fixture.key(), touched);

                var result = fixture.save(Map.of(path, fixture.loaded(fixture.target(), path)),
                        step(fixture, touch, path, InputFixture.below(fixture.key(), other)));

                assertInstanceOf(SaveResult.Saved.class, result);
            }
        }

        @Test
        @DisplayName("GDR-STORE-5: an expectation for a path the step writes is compared on every attempt")
        void stepPathChangedBetweenTwoAttempts(@Remote LocalRemote remote) throws Exception {
            var touched = "b" + word();
            try (var fixture = three(remote, "a" + word(), touched, "c" + word())) {
                var path = InputFixture.below(fixture.key(), touched);
                var loaded = fixture.loaded(fixture.target(), path);
                var calls = new AtomicInteger();
                var theirs = word();

                var result = fixture.save(Map.of(path, loaded), _ -> {
                    if (calls.incrementAndGet() == 1) {
                        // moves the remote after the fetch of the first attempt, whose push then loses its lease
                        change(fixture, path, theirs);
                    }
                    return new SaveStep.Edits(List.of(InputFixture.put(path, word())));
                });

                assertAll(
                        () -> assertEquals(new SaveResult.Conflicting(List.of(path)), result),
                        () -> assertEquals(2, calls.get(), "the second attempt finds the change"),
                        () -> assertEquals(theirs, fixture.files(fixture.target()).get(path), "their change stays"));
            }
        }

        private void change(InputFixture fixture, String path, String content) {
            try {
                fixture.theirs(fixture.target(), path, content);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }

        @Test
        @DisplayName("GDR-STORE-5: what the step of a save without an answer wrote is no conflict of the repeat")
        void stepPathOfTheOwnFormerSave(@Remote LocalRemote remote) throws Exception {
            var touched = "b" + word();
            try (var fixture = three(remote, "a" + word(), touched, "c" + word())) {
                var path = InputFixture.below(fixture.key(), touched);
                var expected = Map.of(path, fixture.loaded(fixture.target(), path));
                var content = word();
                SaveStep step = _ -> new SaveStep.Edits(List.of(InputFixture.put(path, content)));
                fixture.operations().loseNextAcknowledgment();

                var unseen = fixture.save(expected, step);
                var repeat = fixture.save(expected, step);

                assertAll(
                        () -> assertEquals(new StoreResult.PassedOn(GitOutcome.UNREACHABLE),
                                assertInstanceOf(SaveResult.NotSaved.class, unseen).outcome()),
                        () -> assertInstanceOf(SaveResult.Saved.class, repeat, "the own former save is no conflict"),
                        () -> assertEquals(content, fixture.files(fixture.target()).get(path)));
            }
        }

        @Test
        @DisplayName("GDR-STORE-5: an expectation for a path nobody writes has no effect")
        void unwrittenPath(@Remote LocalRemote remote) throws Exception {
            var touched = "b" + word();
            try (var fixture = three(remote, "a" + word(), touched, "c" + word())) {
                var path = InputFixture.below(fixture.key(), touched);

                var result = fixture.save(Map.of(path, ObjectId.zeroId().name()),
                        _ -> new SaveStep.Edits(List.of()));

                assertAll(
                        () -> assertInstanceOf(SaveResult.Saved.class, result),
                        () -> assertNotNull(fixture.files(fixture.target()).get(path), "the file stays"));
            }
        }
    }
}
