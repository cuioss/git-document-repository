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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.store.DocumentCollection.Kind;
import de.cuioss.git.document.testing.HermeticGitConfiguration;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider;
import org.eclipse.jgit.treewalk.TreeWalk;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * A save repeated after its answer was lost (GDR-STORE-3, GDR-STORE-5): the first push reaches the remote and ends as
 * {@code UNREACHABLE} ({@link ScriptedRepositoryOperations#loseNextAcknowledgment}), and the caller saves again with
 * the blob ids it loaded before the first save. Its own unseen commit is no conflict; a change of somebody else in the
 * same file is one. The step of the repeat learns the save commit the remote took.
 */
@HermeticGitConfiguration
@EnableGeneratorController
@DisplayName("Save: the repeat after a lost answer (GDR-STORE-3, GDR-STORE-5)")
class LostAnswerSaveTest {

    private static final Attestation ATTESTATION = Attestation.empty();

    @TempDir
    Path temp;

    private static String word() {
        return Generators.strings("abcdefghijklmnopqrstuvwxyz", 8, 16).next();
    }

    private static <V> V value(StoreResult<V> result) {
        assertTrue(result.isOk(), () -> "accepted: " + result.detail());
        return Objects.requireNonNull(result.value(), "a success carries its value");
    }

    /** A writer with one document whose target branch holds two files, and the remote repository. */
    private record Fixture(StoreWriter writer, ScriptedRepositoryOperations operations, Caller caller, DocumentKey key,
    String draft, Repository remote, String file, String other) implements AutoCloseable {

        String target() {
            return StoreReferences.target(key);
        }

        void edit(String path, String content) {
            value(writer.draft(caller, key,
                    List.of(new GitTreeEdit.Put(path, content.getBytes(StandardCharsets.UTF_8))), word()));
        }

        SaveResult save(Map<String, String> expected) {
            return writer.save(caller, ATTESTATION, key, expected, word());
        }

        ObjectId tip() throws IOException {
            return Objects.requireNonNull(remote.exactRef(target()), "the target branch exists").getObjectId();
        }

        /** The blob ids of the target branch as a caller loads them, by path. */
        Map<String, String> loaded() throws IOException {
            Map<String, String> ids = new TreeMap<>();
            try (RevWalk commits = new RevWalk(remote); TreeWalk walk = new TreeWalk(remote)) {
                walk.addTree(commits.parseCommit(tip()).getTree());
                walk.setRecursive(true);
                while (walk.next()) {
                    ids.put(walk.getPathString(), walk.getObjectId(0).name());
                }
            }
            return ids;
        }

        Map<String, String> published() throws IOException {
            Map<String, String> files = new TreeMap<>();
            try (RevWalk commits = new RevWalk(remote); TreeWalk walk = new TreeWalk(remote)) {
                walk.addTree(commits.parseCommit(tip()).getTree());
                walk.setRecursive(true);
                while (walk.next()) {
                    files.put(walk.getPathString(),
                            new String(remote.open(walk.getObjectId(0)).getBytes(), StandardCharsets.UTF_8));
                }
            }
            return files;
        }

        /** Another writer puts a file onto the target branch. */
        ObjectId theirs(String path, String content) throws IOException {
            Map<String, String> files = published();
            files.put(path, content);
            return BranchHoldTest.commit(remote, target(), null, files, tip());
        }

        @Nullable
        ObjectId local(String ref) throws IOException {
            Ref found = writer.repository().exactRef(ref);
            return found == null ? null : found.getObjectId();
        }

        /** The first save: the push arrives, its answer does not. */
        ObjectId saveUnseen(Map<String, String> expected) throws IOException {
            operations.loseNextAcknowledgment();
            var unseen = save(expected);
            assertEquals(new StoreResult.PassedOn(GitOutcome.UNREACHABLE),
                    assertInstanceOf(SaveResult.NotSaved.class, unseen).outcome(), "the first save cannot tell");
            return tip();
        }

        @Override
        public void close() {
            writer.close();
        }
    }

    private Fixture open(LocalRemote remote) throws IOException {
        var key = value(DocumentKey.of(value(DocumentCollection.of("c" + word(), Kind.PER_DOCUMENT)), Ulid.next()));
        var file = word();
        var other = file + "o";
        BranchHoldTest.commit(remote.repository(), StoreReferences.target(key), null,
                Map.of(file, word(), other, word()));
        var persons = new TestPersonDirectory();
        var pseudonym = "p" + word();
        var operations = new ScriptedRepositoryOperations();
        var user = new TechnicalUser(word(), null, new UsernamePasswordCredentialsProvider(word(), word()));
        var writer = value(CloneOpening.writer(new CloneOpening.Arguments(
                        new StoreRepository(word(), remote.uri().toString(), word(), null), temp.resolve(word() + ".git"), user,
                        BranchHoldTest.configuration(null), List.of(), operations,
                        Clock.fixed(Instant.ofEpochSecond(1_700_000_000), ZoneOffset.UTC), RecordingLeasePause.recording()),
                new StoreProviders(TestKeys.ed25519().source(), persons, null)));
        return new Fixture(writer, operations, persons.caller(Author.of(pseudonym)), key,
                value(StoreReferences.draft(pseudonym, key)), remote.repository(), file, other);
    }

    @Test
    @DisplayName("GDR-STORE-5: a save with the blob ids the caller loaded, repeated after a lost answer, is Saved with its own commit")
    void repeatWithTheLoadedIdsIsSaved(@Remote LocalRemote remote) throws Exception {
        try (var fixture = open(remote)) {
            var loaded = fixture.loaded();
            var content = word();
            fixture.edit(fixture.file(), content);
            var unseen = fixture.saveUnseen(loaded);

            var repeat = fixture.save(loaded);

            assertAll(
                    () -> assertEquals(new SaveResult.Saved(unseen.name()), repeat, "the commit the remote took"),
                    () -> assertEquals(unseen, fixture.tip(), "no second commit"),
                    () -> assertEquals(content, fixture.published().get(fixture.file()), "the content of the draft"),
                    () -> assertNull(fixture.local(fixture.draft()), "the draft is settled"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-5: a repeat with the loaded ids after a further edit of the draft is Saved: the caller's own unseen commit is no conflict")
    void repeatAfterAFurtherEditIsSaved(@Remote LocalRemote remote) throws Exception {
        try (var fixture = open(remote)) {
            var loaded = fixture.loaded();
            fixture.edit(fixture.file(), word());
            var unseen = fixture.saveUnseen(loaded);
            var later = word();
            fixture.edit(fixture.file(), later);

            var repeat = fixture.save(loaded);

            var saved = assertInstanceOf(SaveResult.Saved.class, repeat, "no conflict with the caller's own commit");
            assertAll(
                    () -> assertEquals(fixture.tip().name(), saved.commitId(), "the commit of the later edit"),
                    () -> assertEquals(List.of(unseen), parents(fixture.remote(), fixture.tip()),
                            "on the commit the remote took"),
                    () -> assertEquals(later, fixture.published().get(fixture.file()), "the later edit"));
        }
    }

    @ParameterizedTest(name = "the draft was edited since: {0}")
    @ValueSource(booleans = {false, true})
    @DisplayName("GDR-STORE-5: a repeat with the loaded ids is Conflicting when somebody else changed the same file in between")
    void theirChangeOfTheSameFileConflicts(boolean edited, @Remote LocalRemote remote) throws Exception {
        try (var fixture = open(remote)) {
            var loaded = fixture.loaded();
            fixture.edit(fixture.file(), word());
            fixture.saveUnseen(loaded);
            var theirs = fixture.theirs(fixture.file(), word());
            if (edited) {
                fixture.edit(fixture.file(), word());
            }

            var repeat = fixture.save(loaded);

            assertAll(
                    () -> assertEquals(new SaveResult.Conflicting(List.of(fixture.file())), repeat,
                            "their change is a conflict"),
                    () -> assertEquals(theirs, fixture.tip(), "nothing pushed"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-5: a file somebody else put back to the blob the caller loaded is as expected")
    void theirRestoreOfTheLoadedBlobIsNoConflict(@Remote LocalRemote remote) throws Exception {
        try (var fixture = open(remote)) {
            var loaded = fixture.loaded();
            var original = Objects.requireNonNull(fixture.published().get(fixture.file()), "the file is published");
            fixture.edit(fixture.file(), word());
            fixture.saveUnseen(loaded);
            var theirs = fixture.theirs(fixture.file(), original);

            var repeat = fixture.save(loaded);

            assertAll(
                    () -> assertEquals(new SaveResult.Saved(theirs.name()), repeat,
                            "the tip holds the expected blob, so the repeat is saved and writes nothing"),
                    () -> assertEquals(original, fixture.published().get(fixture.file()), "their content stays"));
        }
    }

    @ParameterizedTest(name = "the draft was edited since: {0}")
    @ValueSource(booleans = {false, true})
    @DisplayName("GDR-STORE-5: a repeat with the loaded ids is Saved when somebody else changed another file in between")
    void theirChangeOfAnotherFileIsNoConflict(boolean edited, @Remote LocalRemote remote) throws Exception {
        try (var fixture = open(remote)) {
            var loaded = fixture.loaded();
            var content = word();
            fixture.edit(fixture.file(), content);
            fixture.saveUnseen(loaded);
            var theirContent = word();
            fixture.theirs(fixture.other(), theirContent);
            var later = edited ? word() : content;
            if (edited) {
                fixture.edit(fixture.file(), later);
            }

            var repeat = fixture.save(Map.of(fixture.file(), loaded.get(fixture.file())));

            assertAll(
                    () -> assertInstanceOf(SaveResult.Saved.class, repeat),
                    () -> assertEquals(Map.of(fixture.file(), later, fixture.other(), theirContent),
                            fixture.published(), "both changes"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-5: without a lost answer an expected blob id that differs on the tip stays a conflict")
    void withoutALostAnswerADifferingIdConflicts(@Remote LocalRemote remote) throws Exception {
        try (var fixture = open(remote)) {
            var loaded = fixture.loaded();
            fixture.edit(fixture.file(), word());
            assertInstanceOf(SaveResult.Saved.class, fixture.save(loaded));
            fixture.edit(fixture.file(), word());

            var second = fixture.save(loaded);

            assertEquals(new SaveResult.Conflicting(List.of(fixture.file())), second,
                    "a save that was answered leaves no commit of the caller's own to accept");
        }
    }

    @Test
    @DisplayName("GDR-STORE-3: the step of a repeat learns the save commit the remote took and the paths it wrote; the step of any other save learns none")
    void theStepLearnsTheFormerSave(@Remote LocalRemote remote) throws Exception {
        try (var fixture = open(remote)) {
            List<Optional<SaveStep.FormerSave>> seen = new ArrayList<>();
            SaveStep step = attempt -> {
                seen.add(attempt.formerSave());
                return new SaveStep.Edits(List.of());
            };
            fixture.edit(fixture.file(), word());
            fixture.operations().loseNextAcknowledgment();
            fixture.writer().save(fixture.caller(), ATTESTATION, fixture.key(), Map.of(), word(), step);
            var unseen = fixture.tip();

            var repeat = fixture.writer().save(fixture.caller(), ATTESTATION, fixture.key(), Map.of(), word(), step);
            fixture.edit(fixture.file(), word());
            fixture.writer().save(fixture.caller(), ATTESTATION, fixture.key(), Map.of(), word(), step);

            assertAll(
                    () -> assertEquals(new SaveResult.Saved(unseen.name()), repeat, "the repeat is saved"),
                    () -> assertEquals(List.of(Optional.empty(),
                                    Optional.of(new SaveStep.FormerSave(unseen.name(), List.of(fixture.file()))),
                                    Optional.empty()), seen,
                            "the first save and the save after the settled repeat learn none"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-3: the step of a repeat after a further edit learns the former save as well")
    void theStepOfAnEditedRepeatLearnsTheFormerSave(@Remote LocalRemote remote) throws Exception {
        try (var fixture = open(remote)) {
            List<Optional<SaveStep.FormerSave>> seen = new ArrayList<>();
            fixture.edit(fixture.file(), word());
            var unseen = fixture.saveUnseen(Map.of());
            fixture.edit(fixture.other(), word());

            var repeat = fixture.writer().save(fixture.caller(), ATTESTATION, fixture.key(), Map.of(), word(),
                    attempt -> {
                        seen.add(attempt.formerSave());
                        return new SaveStep.Edits(List.of());
                    });

            assertAll(
                    () -> assertInstanceOf(SaveResult.Saved.class, repeat),
                    () -> assertEquals(List.of(Optional.of(
                            new SaveStep.FormerSave(unseen.name(), List.of(fixture.file())))), seen));
        }
    }

    @Test
    @DisplayName("GDR-STORE-3: a commit of somebody else is never answered as the former save: after a push that did not arrive the step learns none")
    void aPushThatDidNotArriveLeavesNoFormerSave(@Remote LocalRemote remote) throws Exception {
        try (var fixture = open(remote)) {
            List<Optional<SaveStep.FormerSave>> seen = new ArrayList<>();
            fixture.edit(fixture.file(), word());
            fixture.operations().failPush(GitOutcome.UNREACHABLE);
            fixture.save(Map.of());
            fixture.theirs(fixture.other(), word());

            var repeat = fixture.writer().save(fixture.caller(), ATTESTATION, fixture.key(), Map.of(), word(),
                    attempt -> {
                        seen.add(attempt.formerSave());
                        return new SaveStep.Edits(List.of());
                    });

            assertAll(
                    () -> assertInstanceOf(SaveResult.Saved.class, repeat),
                    () -> assertEquals(List.of(Optional.empty()), seen, "their commit is not the caller's"));
        }
    }

    private static List<ObjectId> parents(Repository repository, ObjectId commit) throws IOException {
        try (RevWalk walk = new RevWalk(repository)) {
            return List.of(walk.parseCommit(commit).getParents()).stream().map(ObjectId::copy).toList();
        }
    }

    @Test
    @DisplayName("GDR-STORE-3: the step learns the paths the draft deletes, also where the tip holds no file")
    void theStepLearnsWhatTheDraftDeletes(@Remote LocalRemote remote) throws Exception {
        try (var fixture = open(remote)) {
            List<List<String>> seen = new ArrayList<>();
            fixture.edit(fixture.file(), word());
            fixture.edit(fixture.other(), word());
            fixture.saveUnseen(Map.of());
            value(fixture.writer().draft(fixture.caller(), fixture.key(),
                    List.of(new GitTreeEdit.Delete(fixture.other())), word()));

            var repeat = fixture.writer().save(fixture.caller(), ATTESTATION, fixture.key(), Map.of(), word(),
                    attempt -> {
                        seen.add(attempt.deleted(""));
                        seen.add(attempt.deleted(fixture.file()));
                        return new SaveStep.Edits(List.of());
                    });

            assertAll(
                    () -> assertInstanceOf(SaveResult.Saved.class, repeat, "the repeat is saved"),
                    () -> assertEquals(List.of(List.of(fixture.other()), List.of()), seen,
                            "the deleted path, and none below another directory"),
                    () -> assertNull(fixture.loaded().get(fixture.other()), "the remote holds the deletion"));
        }
    }

}
