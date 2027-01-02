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

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;


import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.store.DocumentCollection.Kind;
import de.cuioss.git.document.testing.HermeticGitConfiguration;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.eclipse.jgit.lib.ObjectId;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * A file of a document that takes the place of a directory of it, saved and finalized (GDR-STORE-3, GDR-STORE-6): in
 * one draft and in two saves, for both kinds of collections with versions.
 */
@HermeticGitConfiguration
@EnableGeneratorController
@DisplayName("A file takes the place of a directory (GDR-STORE-3, GDR-STORE-6)")
class ReplacedDirectoryTest {

    @TempDir
    Path temp;

    private static String word() {
        return InputFixture.word();
    }

    /** A document whose working branch and {@code main} hold two files below one directory of it. */
    private InputFixture open(LocalRemote remote, Kind kind, String directory) throws IOException {
        var key = InputFixture.key(kind);
        var base = Map.of(InputFixture.below(key, directory + "/1"), word(),
                InputFixture.below(key, directory + "/2/3"), word());
        var main = BranchHoldTest.commit(remote.repository(), StoreReferences.MAIN, null, base);
        BranchHoldTest.commit(remote.repository(), StoreReferences.target(key), null, base, main);
        return InputFixture.open(remote, temp, key);
    }

    private static List<GitTreeEdit> deletes(InputFixture fixture, String directory) {
        return List.of(new GitTreeEdit.Delete(InputFixture.below(fixture.key(), directory + "/1")),
                new GitTreeEdit.Delete(InputFixture.below(fixture.key(), directory + "/2/3")));
    }

    @ParameterizedTest
    @EnumSource(value = Kind.class, names = {"PER_DOCUMENT", "NUMBERED"})
    @DisplayName("GDR-STORE-3: the deletes and the put of one draft are saved")
    void inOneDraft(Kind kind, @Remote LocalRemote remote) throws Exception {
        var directory = word();
        try (var fixture = open(remote, kind, directory)) {
            var content = word();
            fixture.draft(deletes(fixture, directory).getFirst(), deletes(fixture, directory).getLast());
            fixture.draft(InputFixture.put(InputFixture.below(fixture.key(), directory), content));

            var saved = fixture.save(Map.of(), word());

            assertAll(
                    () -> assertInstanceOf(SaveResult.Saved.class, saved),
                    () -> assertEquals(Map.of(InputFixture.below(fixture.key(), directory), content),
                            fixture.files(fixture.target()), "the file alone"));
        }
    }

    @ParameterizedTest
    @EnumSource(Replacement.class)
    @DisplayName("GDR-STORE-5: a caller that loaded the files of the directory and no file at its path replaces it")
    void withTheExpectationsOfTheCaller(Replacement replacement, @Remote LocalRemote remote) throws Exception {
        var directory = word();
        try (var fixture = open(remote, Kind.PER_DOCUMENT, directory)) {
            var file = InputFixture.below(fixture.key(), directory);
            Map<String, String> expected = new TreeMap<>();
            for (GitTreeEdit delete : deletes(fixture, directory)) {
                expected.put(delete.path(), fixture.loaded(fixture.target(), delete.path()));
            }
            expected.put(file, ObjectId.zeroId().name());
            var content = word();
            var beside = InputFixture.below(fixture.key(), "z" + word());

            var saved = switch (replacement) {
                case DRAFT -> {
                    fixture.draft(deletes(fixture, directory).getFirst(), deletes(fixture, directory).getLast(),
                            InputFixture.put(file, content), InputFixture.put(beside, content));
                    yield fixture.save(expected, word());
                }
                case STEP -> {
                    fixture.draft(InputFixture.put(beside, content));
                    yield fixture.save(expected, _ -> new SaveStep.Edits(List.of(
                            deletes(fixture, directory).getFirst(), deletes(fixture, directory).getLast(),
                            InputFixture.put(file, content))));
                }
            };

            assertAll(
                    () -> assertInstanceOf(SaveResult.Saved.class, saved, saved::toString),
                    () -> assertEquals(Map.of(file, content, beside, content), fixture.files(fixture.target()),
                            "the file in the place of the directory"));
        }
    }

    /** What replaces the directory: the draft of the caller, or the step of the save. */
    enum Replacement {
        DRAFT, STEP
    }

    @Test
    @DisplayName("GDR-STORE-6: a directory replaced in two saves is finalized, and main holds the file alone")
    void inTwoSavesAndFinalized(@Remote LocalRemote remote) throws Exception {
        var directory = word();
        try (var fixture = open(remote, Kind.PER_DOCUMENT, directory)) {
            var content = word();
            fixture.draft(deletes(fixture, directory).getFirst(), deletes(fixture, directory).getLast());
            assertInstanceOf(SaveResult.Saved.class, fixture.save(Map.of(), word()));
            fixture.draft(InputFixture.put(InputFixture.below(fixture.key(), directory), content));
            assertInstanceOf(SaveResult.Saved.class, fixture.save(Map.of(), word()));

            var version = fixture.finalizeVersion();

            assertAll(
                    () -> assertEquals(1, InputFixture.value(version).number()),
                    () -> assertEquals(Map.of(InputFixture.below(fixture.key(), directory), content),
                            fixture.files(StoreReferences.MAIN), "the file alone"));
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("GDR-STORE-6: a directory replaced in one or two writes of a draft is finalized, and main holds the file alone")
    void inOneDraftAndFinalized(boolean oneWrite, @Remote LocalRemote remote) throws Exception {
        var directory = word();
        try (var fixture = open(remote, Kind.PER_DOCUMENT, directory)) {
            var content = word();
            var put = InputFixture.put(InputFixture.below(fixture.key(), directory), content);
            if (oneWrite) {
                fixture.draft(deletes(fixture, directory).getFirst(), deletes(fixture, directory).getLast(), put);
            } else {
                fixture.draft(deletes(fixture, directory).getFirst(), deletes(fixture, directory).getLast());
                fixture.draft(put);
            }
            assertInstanceOf(SaveResult.Saved.class, fixture.save(Map.of(), word()));

            var version = fixture.finalizeVersion();

            assertAll(
                    () -> assertEquals(1, InputFixture.value(version).number()),
                    () -> assertEquals(Map.of(InputFixture.below(fixture.key(), directory), content),
                            fixture.files(StoreReferences.MAIN), "the file alone"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-6: the second version of a numbered entry replaces a directory of the first")
    void numberedEntryFinalized(@Remote LocalRemote remote) throws Exception {
        var directory = word();
        var key = InputFixture.key(Kind.NUMBERED);
        BranchHoldTest.commit(remote.repository(), StoreReferences.target(key), null,
                Map.of(InputFixture.below(key, directory + "/1"), word()));
        try (var fixture = InputFixture.open(remote, temp, key)) {
            InputFixture.value(fixture.finalizeVersion());
            var content = word();
            fixture.draft(new GitTreeEdit.Delete(InputFixture.below(key, directory + "/1")));
            assertInstanceOf(SaveResult.Saved.class, fixture.save(Map.of(), word()));
            fixture.draft(InputFixture.put(InputFixture.below(key, directory), content));
            assertInstanceOf(SaveResult.Saved.class, fixture.save(Map.of(), word()));

            var version = fixture.finalizeVersion();

            assertAll(
                    () -> assertEquals(2, InputFixture.value(version).number()),
                    () -> assertEquals(Map.of(InputFixture.below(key, directory), content),
                            fixture.files(StoreReferences.MAIN), "the file alone"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-4: a file another user put below the directory meanwhile is a conflict, nothing pushed")
    void theirFileBelowTheDirectory(@Remote LocalRemote remote) throws Exception {
        var directory = word();
        try (var fixture = open(remote, Kind.PER_DOCUMENT, directory)) {
            fixture.draft(deletes(fixture, directory).getFirst(), deletes(fixture, directory).getLast(),
                    InputFixture.put(InputFixture.below(fixture.key(), directory), word()));
            var theirs = fixture.theirs(fixture.target(), InputFixture.below(fixture.key(), directory + "/4"), word());

            var result = fixture.save(Map.of(), word());

            assertAll(
                    () -> assertEquals(new SaveResult.Conflicting(
                            List.of(InputFixture.below(fixture.key(), directory))), result, "a file nobody deleted"),
                    fixture::assertNothingPushed,
                    () -> assertEquals(theirs, fixture.tip(fixture.target()), "their file stays"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-3: a directory another user emptied meanwhile is replaced all the same")
    void directoryEmptiedByAnother(@Remote LocalRemote remote) throws Exception {
        var directory = word();
        var key = InputFixture.key(Kind.PER_DOCUMENT);
        var kept = InputFixture.below(key, "z" + word());
        var base = Map.of(InputFixture.below(key, directory + "/1"), word(), kept, word());
        var start = BranchHoldTest.commit(remote.repository(), StoreReferences.target(key), null, base);
        try (var fixture = InputFixture.open(remote, temp, key)) {
            var content = word();
            fixture.draft(new GitTreeEdit.Delete(InputFixture.below(key, directory + "/1")),
                    InputFixture.put(InputFixture.below(key, directory), content));
            BranchHoldTest.commit(remote.repository(), fixture.target(), null, Map.of(kept, base.get(kept)), start);

            var result = fixture.save(Map.of(), word());

            assertAll(
                    () -> assertInstanceOf(SaveResult.Saved.class, result),
                    () -> assertEquals(Map.of(InputFixture.below(key, directory), content, kept, base.get(kept)),
                            fixture.files(fixture.target())));
        }
    }
}
