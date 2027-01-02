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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;


import de.cuioss.git.document.core.GitOutcome;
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
 * A draft write that would drop a file it does not delete (GDR-STORE-3): a put at a directory that keeps a file, and a
 * put below a file that stays. It is a conflict, the draft stays as it was, and its detail names no path.
 */
@HermeticGitConfiguration
@EnableGeneratorController
@DisplayName("A draft write drops no file it does not delete (GDR-STORE-3)")
class DroppedFileDraftTest {

    private static final StoreResult<String> REFUSED = new StoreResult<>(new StoreResult.PassedOn(GitOutcome.CONFLICT),
            null, "edits: a put replaces a file the write does not delete");

    @TempDir
    Path temp;

    private String directory;

    private static String word() {
        return InputFixture.word();
    }

    /** A document whose working branch holds two files below one directory of it. */
    private InputFixture open(LocalRemote remote) throws IOException {
        directory = word();
        var key = InputFixture.key(Kind.PER_DOCUMENT);
        BranchHoldTest.commit(remote.repository(), StoreReferences.target(key), null,
                Map.of(InputFixture.below(key, directory + "/1"), word(),
                        InputFixture.below(key, directory + "/2/3"), word()));
        return InputFixture.open(remote, temp, key);
    }

    private String below(InputFixture fixture, String name) {
        return InputFixture.below(fixture.key(), directory + name);
    }

    private GitTreeEdit delete(InputFixture fixture, String name) {
        return new GitTreeEdit.Delete(below(fixture, name));
    }

    private static StoreResult<String> write(InputFixture fixture, List<GitTreeEdit> edits) {
        return fixture.writer().draft(fixture.caller(), fixture.key(), edits, word());
    }

    /** The commits of the drafts of the caller. */
    private static List<String> drafts(InputFixture fixture) {
        return InputFixture.value(fixture.writer().draftFinder().find(DraftQuery.of(fixture.pseudonym()))).stream()
                .map(Draft::commitId).toList();
    }

    /** What a write puts at the path of the directory, and what it expects there. */
    enum Write {
        PUT, PUT_AND_ONE_DELETE, PUT_EXPECTING_NO_FILE, PUT_BLOB, PUT_BLOB_EXPECTING_NO_FILE;

        StoreResult<String> onto(InputFixture fixture, String directory) {
            var path = InputFixture.below(fixture.key(), directory);
            var binaries = fixture.writer().binaries();
            Map<String, String> absent = Map.of(path, ObjectId.zeroId().name());
            List<GitTreeEdit> put = List.of(InputFixture.put(path, word()));
            return switch (this) {
                case PUT -> write(fixture, put);
                case PUT_AND_ONE_DELETE -> write(fixture, List.of(put.getFirst(),
                        new GitTreeEdit.Delete(path + "/1")));
                case PUT_EXPECTING_NO_FILE -> binaries.draft(fixture.caller(), fixture.key(), put, Map.of(), absent,
                        word());
                case PUT_BLOB -> binaries.draft(fixture.caller(), fixture.key(), List.of(),
                        Map.of(path, fixture.upload(word())), word());
                case PUT_BLOB_EXPECTING_NO_FILE -> binaries.draft(fixture.caller(), fixture.key(), List.of(),
                        Map.of(path, fixture.upload(word())), absent, word());
            };
        }
    }

    @ParameterizedTest
    @EnumSource(Write.class)
    @DisplayName("GDR-STORE-3: a put at a directory that keeps a file is refused as the first commit of a draft: no draft")
    void firstCommit(Write write, @Remote LocalRemote remote) throws Exception {
        try (var fixture = open(remote)) {
            var result = write.onto(fixture, directory);

            assertAll(
                    () -> assertEquals(REFUSED, result, "a conflict that names no path"),
                    () -> assertEquals(List.of(), drafts(fixture), "no draft"));
        }
    }

    @ParameterizedTest
    @EnumSource(Write.class)
    @DisplayName("GDR-STORE-3: a put at a directory that keeps a file is refused as a later commit: the draft stays")
    void laterCommit(Write write, @Remote LocalRemote remote) throws Exception {
        try (var fixture = open(remote)) {
            var beside = InputFixture.below(fixture.key(), "z" + word());
            var content = word();
            var before = fixture.files(fixture.target());
            var held = InputFixture.value(write(fixture, List.of(InputFixture.put(beside, content))));

            var result = write.onto(fixture, directory);
            var after = drafts(fixture);
            assertInstanceOf(SaveResult.Saved.class, fixture.save(Map.of(), word()));

            assertAll(
                    () -> assertEquals(REFUSED, result, "a conflict that names no path"),
                    () -> assertEquals(List.of(held), after, "the draft stays at its commit"),
                    () -> assertEquals(BranchHoldTest.files(before, beside, content), fixture.files(fixture.target()),
                            "and is saved with every file it held"));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "/", "directory/"})
    @DisplayName("GDR-STORE-3: a put at an invalid path is refused as such, as the first and as a later commit")
    void invalidPath(String path, @Remote LocalRemote remote) throws Exception {
        try (var fixture = open(remote)) {
            var invalid = List.<GitTreeEdit>of(InputFixture.put(
                    "directory/".equals(path) ? below(fixture, "/") : path, word()));
            var expected = new StoreResult<String>(new StoreResult.PassedOn(GitOutcome.NOT_FOUND), null,
                    "edits: invalid path");

            var first = write(fixture, invalid);
            InputFixture.value(write(fixture, List.of(delete(fixture, "/1"))));
            var later = write(fixture, invalid);

            assertAll(
                    () -> assertEquals(expected, first, "the first commit of a draft"),
                    () -> assertEquals(expected, later, "a later commit"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-3: a put at a directory an earlier write of the draft emptied is taken, in part or whole")
    void emptiedByAnEarlierWrite(@Remote LocalRemote remote) throws Exception {
        try (var fixture = open(remote)) {
            var content = word();
            InputFixture.value(write(fixture, List.of(delete(fixture, "/1"))));
            var kept = write(fixture, List.of(InputFixture.put(below(fixture, ""), content)));
            InputFixture.value(write(fixture, List.of(delete(fixture, "/2/3"),
                    InputFixture.put(below(fixture, ""), content))));

            assertInstanceOf(SaveResult.Saved.class, fixture.save(Map.of(), word()));

            assertAll(
                    () -> assertEquals(REFUSED, kept, "the directory still holds the other file"),
                    () -> assertEquals(Map.of(below(fixture, ""), content), fixture.files(fixture.target()),
                            "the file alone"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-3: a restore that puts a file at a directory that keeps a file is refused: the draft stays")
    void restore(@Remote LocalRemote remote) throws Exception {
        try (var fixture = open(remote)) {
            var beside = InputFixture.put(InputFixture.below(fixture.key(), "z" + word()), word());
            var staged = InputFixture.value(write(fixture, List.of(beside)));
            List<GitTreeEdit> put = List.of(InputFixture.put(below(fixture, ""), word()));
            List<GitTreeEdit> emptied = new ArrayList<>(put);
            emptied.add(delete(fixture, "/1"));
            emptied.add(delete(fixture, "/2/3"));

            var refused = fixture.writer().restoreDraft(fixture.caller(), fixture.key(), put, staged, staged, word());
            var after = drafts(fixture);
            var restored = InputFixture.value(fixture.writer().restoreDraft(fixture.caller(), fixture.key(), emptied,
                    staged, staged, word()));

            assertAll(
                    () -> assertEquals(REFUSED, refused, "a conflict that names no path"),
                    () -> assertEquals(List.of(staged), after, "the draft stays at its commit"),
                    () -> assertEquals(List.of(restored), drafts(fixture), "with the deletes it is written"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-3: a put below a file the write does not delete is refused, with the delete it is taken")
    void belowAFile(@Remote LocalRemote remote) throws Exception {
        try (var fixture = open(remote)) {
            var content = word();
            var inPlace = InputFixture.put(below(fixture, "/1/4/5"), content);

            var first = write(fixture, List.of(inPlace));
            var none = drafts(fixture);
            InputFixture.value(write(fixture, List.of(delete(fixture, "/2/3"))));
            var later = write(fixture, List.of(inPlace));
            InputFixture.value(write(fixture, List.of(delete(fixture, "/1"), inPlace)));
            assertInstanceOf(SaveResult.Saved.class, fixture.save(Map.of(), word()));

            assertAll(
                    () -> assertEquals(REFUSED, first, "the first commit of a draft"),
                    () -> assertEquals(List.of(), none, "no draft"),
                    () -> assertEquals(REFUSED, later, "a later commit"),
                    () -> assertEquals(Map.of(below(fixture, "/1/4/5"), content), fixture.files(fixture.target()),
                            "the directory in the place of the file"));
        }
    }
}
