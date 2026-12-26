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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitResult;
import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.store.DocumentCollection.Kind;
import de.cuioss.git.document.testing.HermeticGitConfiguration;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.MalformedObjects;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.RefUpdate;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider;
import org.eclipse.jgit.treewalk.TreeWalk;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * What a save applied is never applied again (GDR-STORE-3), whatever kept the save from settling its draft: a deletion
 * the draft once made does not remove a file another writer wrote later. The applied-draft reference is kept from being
 * written by the lock file another process would hold, a lost acknowledgment by a push that reaches the remote and
 * ends as {@code UNREACHABLE}.
 */
@HermeticGitConfiguration
@EnableGeneratorController
@DisplayName("Applied drafts: no change is applied twice (GDR-STORE-3)")
class AppliedDraftTest {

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

    /**
     * A writer with one document whose target branch holds two files, one its draft deletes and one it edits, and the
     * second writer, which is the remote repository itself.
     */
    private record Fixture(StoreWriter writer, ScriptedRepositoryOperations operations, Caller caller, DocumentKey key,
    String draft, Repository remote, String deleted, String kept) implements AutoCloseable {

        String target() {
            return StoreReferences.target(key);
        }

        String applied() {
            return StoreReferences.applied(draft);
        }

        void draft(GitTreeEdit edit) {
            value(writer.draft(caller, key, List.of(edit), word()));
        }

        void delete() {
            draft(new GitTreeEdit.Delete(deleted));
        }

        void edit(String content) {
            draft(put(kept, content));
        }

        SaveResult save() {
            return writer.save(caller, ATTESTATION, key, Map.of(), word());
        }

        ObjectId saved() {
            return ObjectId.fromString(assertInstanceOf(SaveResult.Saved.class, save()).commitId());
        }

        @Nullable
        ObjectId tip(String ref) throws IOException {
            Ref found = writer.repository().exactRef(ref);
            return found == null ? null : found.getObjectId();
        }

        /** The records of saves that did not settle the draft. */
        int records() throws IOException {
            return writer.repository().getRefDatabase().getRefsByPrefix(StoreReferences.applyingPrefix(draft)).size();
        }

        /** The lock file another process holds on a reference of the clone. */
        Path lock(String ref) {
            Path lock = writer.repository().getDirectory().toPath().resolve(ref + ".lock");
            try {
                Files.createDirectories(lock.getParent());
                return Files.createFile(lock);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }

        Map<String, String> published() throws IOException {
            Map<String, String> files = new TreeMap<>();
            try (RevWalk commits = new RevWalk(remote); TreeWalk walk = new TreeWalk(remote)) {
                walk.addTree(commits.parseCommit(remote.exactRef(target()).getObjectId()).getTree());
                walk.setRecursive(true);
                while (walk.next()) {
                    files.put(walk.getPathString(),
                            new String(remote.open(walk.getObjectId(0)).getBytes(), StandardCharsets.UTF_8));
                }
            }
            return files;
        }

        /** Another writer rewrites the target branch to a commit after an earlier one. */
        void rewrite(ObjectId after, Map<String, String> files) {
            try {
                BranchHoldTest.commit(remote, target(), null, files, after);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }

        /** Another writer puts a file onto the target branch. */
        void theirs(String path, String content) throws IOException {
            Map<String, String> files = published();
            files.put(path, content);
            BranchHoldTest.commit(remote, target(), null, files, remote.exactRef(target()).getObjectId());
        }

        @Override
        public void close() {
            writer.close();
        }
    }

    private static GitTreeEdit put(String path, String content) {
        return new GitTreeEdit.Put(path, content.getBytes(StandardCharsets.UTF_8));
    }

    private Fixture open(LocalRemote remote) throws IOException {
        var key = value(DocumentKey.of(value(DocumentCollection.of("c" + word(), Kind.PER_DOCUMENT)), Ulid.next()));
        var deleted = word();
        var kept = deleted + "k";
        BranchHoldTest.commit(remote.repository(), StoreReferences.target(key), null,
                Map.of(deleted, word(), kept, word()));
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
                value(StoreReferences.draft(pseudonym, key)), remote.repository(), deleted, kept);
    }

    @ParameterizedTest(name = "an older record exists: {0}")
    @ValueSource(booleans = {true, false})
    @DisplayName("GDR-STORE-3: a deletion a save applied is not applied again when the applied-draft reference could not be written")
    void deletionIsNotAppliedAgain(boolean recorded, @Remote LocalRemote remote) throws Exception {
        try (var fixture = open(remote)) {
            if (recorded) {
                fixture.edit(word());
                fixture.operations().beforeNextPush(fixture::delete);
                fixture.saved();
            } else {
                fixture.delete();
            }
            var before = fixture.tip(fixture.applied());
            var lock = fixture.lock(fixture.applied());
            var later = word();
            fixture.operations().beforeNextPush(() -> fixture.edit(later));
            fixture.saved();
            var after = fixture.tip(fixture.applied());
            var second = fixture.published();
            Files.delete(lock);
            var theirs = word();
            fixture.theirs(fixture.deleted(), theirs);

            fixture.saved();

            assertAll(
                    () -> assertEquals(recorded, before != null, "an older record exists as arranged"),
                    () -> assertEquals(before, after, "the reference was not written"),
                    () -> assertFalse(second.containsKey(fixture.deleted()), "the second save applied the deletion"),
                    () -> assertEquals(Map.of(fixture.deleted(), theirs, fixture.kept(), later), fixture.published(),
                            "the third leaves the later file of the other writer and applies the later edit"),
                    () -> assertNull(fixture.tip(fixture.draft()), "the draft is settled"),
                    () -> assertNull(fixture.tip(fixture.applied()), "with its applied-draft reference"),
                    () -> assertEquals(0, fixture.records(), "and the records of its saves"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-3: while the applied-draft reference cannot be brought up to date a save applies nothing and ends FAILED")
    void nothingAppliedWhileTheReferenceIsOutOfDate(@Remote LocalRemote remote) throws Exception {
        try (var fixture = open(remote)) {
            fixture.delete();
            fixture.lock(fixture.applied());
            fixture.operations().beforeNextPush(() -> fixture.edit(word()));
            fixture.saved();
            fixture.theirs(fixture.deleted(), word());
            var expected = fixture.published();
            var draft = fixture.tip(fixture.draft());

            var result = fixture.save();

            assertAll(
                    () -> assertEquals(new SaveResult.NotSaved(new StoreResult.PassedOn(GitOutcome.FAILED),
                            fixture.target() + SaveAttempt.NOT_RECORDED), result),
                    () -> assertEquals(expected, fixture.published(), "nothing is published"),
                    () -> assertNotNull(draft, "a draft is left"),
                    () -> assertEquals(draft, fixture.tip(fixture.draft()), "and kept"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-3: a save whose push was published without an acknowledgment is not applied again, and the step of the next save runs")
    void lostAcknowledgment(@Remote LocalRemote remote) throws Exception {
        try (var fixture = open(remote)) {
            fixture.delete();
            fixture.operations().loseNextAcknowledgment();
            var unseen = fixture.save();
            var theirs = word();
            fixture.theirs(fixture.deleted(), theirs);
            var before = fixture.published();
            var added = word() + "s";
            var content = word();
            var calls = new AtomicInteger();

            var saved = fixture.writer().save(fixture.caller(), ATTESTATION, fixture.key(), Map.of(), word(), _ -> {
                calls.incrementAndGet();
                return new SaveStep.Edits(List.of(put(added, content)));
            });

            var expected = new TreeMap<>(before);
            expected.put(added, content);
            assertAll(
                    () -> assertEquals(new StoreResult.PassedOn(GitOutcome.UNREACHABLE),
                            assertInstanceOf(SaveResult.NotSaved.class, unseen).outcome(), "the first save is unsure"),
                    () -> assertInstanceOf(SaveResult.Saved.class, saved),
                    () -> assertEquals(1, calls.get(), "the step of the next save ran"),
                    () -> assertEquals(expected, fixture.published(), "its edits are published, the deletion is not"),
                    () -> assertNull(fixture.tip(fixture.draft()), "the draft is settled"),
                    () -> assertEquals(0, fixture.records(), "with its records"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-3: a save that learned of a published one keeps it when the branch is rewritten before its push")
    void recoveredCommitCountsForTheNextAttempt(@Remote LocalRemote remote) throws Exception {
        try (var fixture = open(remote)) {
            var first = remote.repository().exactRef(fixture.target()).getObjectId();
            fixture.delete();
            fixture.operations().loseNextAcknowledgment();
            fixture.save();
            var content = word();
            fixture.edit(content);
            var theirs = word();
            var rewritten = Map.of(fixture.deleted(), theirs, fixture.kept(), word());
            fixture.operations().beforeNextPush(() -> fixture.rewrite(first, rewritten));

            fixture.saved();

            assertEquals(Map.of(fixture.deleted(), theirs, fixture.kept(), content), fixture.published(),
                    "the second attempt applies the later edit, not the deletion again");
        }
    }

    @ParameterizedTest(name = "the unacknowledged save was published: {0}")
    @ValueSource(booleans = {true, false})
    @DisplayName("GDR-STORE-3: taking back a draft commit of an unacknowledged save reverts nothing that was published")
    void takenBackCommit(boolean published, @Remote LocalRemote remote) throws Exception {
        try (var fixture = open(remote)) {
            var before = fixture.published();
            fixture.delete();
            var staged = Objects.requireNonNull(fixture.tip(fixture.draft())).name();
            if (published) {
                fixture.operations().loseNextAcknowledgment();
            } else {
                fixture.operations().failPush(GitOutcome.UNREACHABLE);
            }
            fixture.save();
            var clone = fixture.writer().repository();
            var unsettled = AppliedDrafts.isUnsettled(clone, fixture.draft(), staged);
            fixture.draft(put(fixture.deleted(), before.get(fixture.deleted())));
            AppliedDrafts.takeBack(clone, fixture.draft(), staged,
                    Objects.requireNonNull(fixture.tip(fixture.draft())).name());
            var content = word();
            fixture.edit(content);

            fixture.saved();

            var expected = new TreeMap<>(before);
            expected.put(fixture.kept(), content);
            if (published) {
                expected.remove(fixture.deleted());
            }
            assertAll(
                    () -> assertTrue(unsettled, "the save does not know whether it was published"),
                    () -> assertFalse(AppliedDrafts.isUnsettled(clone, fixture.draft(), staged)),
                    () -> assertEquals(expected, fixture.published(), "the later edit alone is applied"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-3: a restore onto the commit an unacknowledged save applied counts as applied in its place")
    void restoreOntoTheAppliedCommit(@Remote LocalRemote remote) throws Exception {
        try (var fixture = open(remote)) {
            var before = fixture.published();
            fixture.delete();
            var staged = Objects.requireNonNull(fixture.tip(fixture.draft())).name();
            fixture.operations().loseNextAcknowledgment();
            fixture.save();
            var clone = fixture.writer().repository();

            var restored = value(fixture.writer().restoreDraft(fixture.caller(), fixture.key(),
                    List.of(put(fixture.deleted(), before.get(fixture.deleted()))), staged, staged, word()));
            var recorded = AppliedDrafts.unsettled(clone, fixture.draft(), staged);
            var content = word();
            fixture.edit(content);
            fixture.saved();

            var expected = new TreeMap<>(before);
            expected.put(fixture.kept(), content);
            expected.remove(fixture.deleted());
            assertAll(
                    () -> assertEquals(List.of(restored), recorded,
                            "the record names the restoring commit, which carries the staged one"),
                    () -> assertEquals(expected, fixture.published(), "the published deletion is not taken back"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-3: a restore is refused when the draft moved or an unacknowledged save applied another commit")
    void restoreOntoAnotherCommitIsRefused(@Remote LocalRemote remote) throws Exception {
        try (var fixture = open(remote)) {
            var before = fixture.published();
            fixture.delete();
            var staged = Objects.requireNonNull(fixture.tip(fixture.draft())).name();
            fixture.operations().loseNextAcknowledgment();
            fixture.save();
            fixture.edit(word());
            var later = Objects.requireNonNull(fixture.tip(fixture.draft())).name();
            var back = List.of(put(fixture.deleted(), before.get(fixture.deleted())));
            var clone = fixture.writer().repository();

            var moved = fixture.writer().restoreDraft(fixture.caller(), fixture.key(), back, staged, staged, word());
            var elsewhere = fixture.writer().restoreDraft(fixture.caller(), fixture.key(), back, staged, later,
                    word());

            assertAll(
                    () -> assertEquals(StoreResult.passOn(GitResult.of(GitOutcome.CONFLICT,
                                    fixture.draft() + DraftReferences.WRITTEN_SINCE_READ)), moved,
                            "the tip is not the commit that was read"),
                    () -> assertEquals(StoreResult.passOn(GitResult.of(GitOutcome.CONFLICT,
                                    fixture.draft() + DraftReferences.APPLIED_ELSEWHERE)), elsewhere,
                            "the save applied the staged commit, not the later one"),
                    () -> assertEquals(later, Objects.requireNonNull(fixture.tip(fixture.draft())).name(),
                            "the draft is as it was"),
                    () -> assertEquals(List.of(staged), AppliedDrafts.unsettled(clone, fixture.draft(), staged),
                            "and so is the record"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-3: records moved to a commit that takes back are set back to the commit they named")
    void givenBackRecords(@Remote LocalRemote remote) throws Exception {
        try (var fixture = open(remote)) {
            fixture.delete();
            var staged = Objects.requireNonNull(fixture.tip(fixture.draft())).name();
            fixture.operations().loseNextAcknowledgment();
            fixture.save();
            fixture.edit(word());
            var clone = fixture.writer().repository();
            var takenBack = Objects.requireNonNull(fixture.tip(fixture.draft())).name();
            AppliedDrafts.takeBack(clone, fixture.draft(), staged, takenBack);
            var moved = AppliedDrafts.unsettled(clone, fixture.draft(), staged);

            AppliedDrafts.giveBack(clone, fixture.draft(), staged, takenBack);

            assertAll(
                    () -> assertEquals(List.of(takenBack), moved, "the record was moved"),
                    () -> assertEquals(List.of(staged), AppliedDrafts.unsettled(clone, fixture.draft(), staged),
                            "and names the staged commit again"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-3: a record a restore left on a commit the draft never took counts for the applied commit")
    void recordOfAnEndedRestore(@Remote LocalRemote remote) throws Exception {
        try (var fixture = open(remote)) {
            var before = fixture.published();
            fixture.delete();
            var staged = Objects.requireNonNull(fixture.tip(fixture.draft()));
            fixture.operations().loseNextAcknowledgment();
            fixture.save();
            var clone = fixture.writer().repository();
            // a restore that ended after its records and before its draft: the record names a child of the applied
            // commit, and the draft is where it was
            var left = MalformedObjects.commit(clone, MalformedObjects.emptyTree(clone), word(), staged);
            AppliedDrafts.takeBack(clone, fixture.draft(), staged.name(), left.name());

            var unsettled = AppliedDrafts.unsettled(clone, fixture.draft(), staged.name());
            var newest = AppliedDrafts.newest(clone, fixture.draft(), fixture.target());
            var restored = value(fixture.writer().restoreDraft(fixture.caller(), fixture.key(),
                    List.of(put(fixture.deleted(), before.get(fixture.deleted()))), staged.name(), staged.name(),
                    word()));
            var moved = AppliedDrafts.unsettled(clone, fixture.draft(), staged.name());
            var content = word();
            fixture.edit(content);
            fixture.saved();

            var expected = new TreeMap<>(before);
            expected.put(fixture.kept(), content);
            expected.remove(fixture.deleted());
            assertAll(
                    () -> assertEquals(List.of(staged.name()), unsettled, "the record counts for the applied commit"),
                    () -> assertEquals(Optional.of(staged.name()), newest, "from which the changes of the draft count"),
                    () -> assertEquals(List.of(restored), moved, "a later restore moves the record"),
                    () -> assertEquals(expected, fixture.published(), "and the published deletion is not taken back"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-3: after a restore that ended before its draft, the step of the next save still runs")
    void stepAfterAnEndedRestore(@Remote LocalRemote remote) throws Exception {
        try (var fixture = open(remote)) {
            fixture.delete();
            var staged = Objects.requireNonNull(fixture.tip(fixture.draft()));
            fixture.operations().loseNextAcknowledgment();
            fixture.save();
            var clone = fixture.writer().repository();
            var left = MalformedObjects.commit(clone, MalformedObjects.emptyTree(clone), word(), staged);
            AppliedDrafts.takeBack(clone, fixture.draft(), staged.name(), left.name());
            var before = fixture.published();
            var added = word() + "s";
            var content = word();
            var calls = new AtomicInteger();

            var saved = fixture.writer().save(fixture.caller(), ATTESTATION, fixture.key(), Map.of(), word(), _ -> {
                calls.incrementAndGet();
                return new SaveStep.Edits(List.of(put(added, content)));
            });

            var expected = new TreeMap<>(before);
            expected.put(added, content);
            assertAll(
                    () -> assertInstanceOf(SaveResult.Saved.class, saved),
                    () -> assertEquals(1, calls.get(), "the step ran"),
                    () -> assertEquals(expected, fixture.published(), "and its edits are published"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-3: the record of a draft that was deleted counts for nothing in a draft written anew")
    void recordOfADeletedDraft(@Remote LocalRemote remote) throws Exception {
        try (var fixture = open(remote)) {
            fixture.delete();
            fixture.operations().loseNextAcknowledgment();
            fixture.save();
            var clone = fixture.writer().repository();
            // a discard that ended after the draft and before its records
            RefUpdate delete = clone.updateRef(fixture.draft());
            delete.setForceUpdate(true);
            delete.delete();
            fixture.edit(word());

            var newest = AppliedDrafts.newest(clone, fixture.draft(), fixture.target());

            assertAll(
                    () -> assertEquals(1, fixture.records(), "the record of the former draft is left"),
                    () -> assertEquals(Optional.empty(), newest,
                            "its commit started at the target branch, which is no commit of the new draft"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-3: a record that cannot be moved to the commit that takes back is a failure")
    void takeBackOfALockedRecordFails(@Remote LocalRemote remote) throws Exception {
        try (var fixture = open(remote)) {
            fixture.delete();
            var staged = Objects.requireNonNull(fixture.tip(fixture.draft())).name();
            fixture.operations().loseNextAcknowledgment();
            fixture.save();
            fixture.edit(word());
            var clone = fixture.writer().repository();
            var takenBack = Objects.requireNonNull(fixture.tip(fixture.draft())).name();
            fixture.lock(clone.getRefDatabase().getRefsByPrefix(StoreReferences.applyingPrefix(fixture.draft()))
                    .getFirst().getName());

            assertThrows(IOException.class,
                    () -> AppliedDrafts.takeBack(clone, fixture.draft(), staged, takenBack));
            assertTrue(AppliedDrafts.isUnsettled(clone, fixture.draft(), staged), "the record is as it was");
        }
    }

    @ParameterizedTest(name = "the former save settled its record: {0}")
    @ValueSource(booleans = {true, false})
    @DisplayName("GDR-STORE-3: with the target branch deleted a save with a step never publishes the step without the content of the draft")
    void deletedBranchKeepsTheAppliedDraft(boolean settled, @Remote LocalRemote remote) throws Exception {
        try (var fixture = open(remote)) {
            var content = word();
            fixture.edit(content);
            if (settled) {
                var lock = new AtomicReference<@Nullable Path>();
                fixture.operations().beforeNextPush(() -> lock.set(fixture.lock(fixture.draft())));
                fixture.saved();
                Files.delete(Objects.requireNonNull(lock.get()));
            } else {
                fixture.operations().loseNextAcknowledgment();
                fixture.save();
            }
            var draft = fixture.tip(fixture.draft());
            var applied = fixture.tip(fixture.applied());
            RefUpdate gone = remote.repository().updateRef(fixture.target());
            gone.setForceUpdate(true);
            gone.delete();
            var added = word() + "s";

            var result = fixture.writer().save(fixture.caller(), ATTESTATION, fixture.key(), Map.of(), word(),
                    _ -> new SaveStep.Edits(List.of(put(added, word()))));

            assertNotNull(draft, "the former save kept the draft");
            if (settled) {
                assertAll(
                        () -> assertEquals(draft, applied, "the draft is recorded as applied"),
                        () -> assertEquals(new StoreResult.PassedOn(GitOutcome.NOT_FOUND),
                                assertInstanceOf(SaveResult.NotSaved.class, result).outcome(), "nothing is saved"),
                        () -> assertNull(remote.repository().exactRef(fixture.target()), "nothing is published"),
                        () -> assertEquals(draft, fixture.tip(fixture.draft()), "the draft is kept"));
            } else {
                assertInstanceOf(SaveResult.Saved.class, result);
                assertAll(
                        () -> assertEquals(content, fixture.published().get(fixture.kept()),
                                "the content of the draft is applied again"),
                        () -> assertTrue(fixture.published().containsKey(added), "with the edits of the step"));
            }
        }
    }

    @ParameterizedTest
    @EnumSource(value = GitOutcome.class, names = {"UNREACHABLE", "REJECTED"})
    @DisplayName("GDR-STORE-3: the changes of a save that published nothing are applied by the next one")
    void unpublishedSaveIsAppliedLater(GitOutcome outcome, @Remote LocalRemote remote) throws Exception {
        try (var fixture = open(remote)) {
            fixture.delete();
            fixture.operations().failPush(outcome);
            var failed = fixture.save();
            var records = fixture.records();

            fixture.saved();

            assertAll(
                    () -> assertInstanceOf(SaveResult.NotSaved.class, failed),
                    () -> assertEquals(outcome == GitOutcome.UNREACHABLE ? 1 : 0, records,
                            "a record stays only for a push that may have been published"),
                    () -> assertFalse(fixture.published().containsKey(fixture.deleted()), "the deletion is applied"),
                    () -> assertEquals(0, fixture.records(), "no record is left"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-3: a save that cannot record the draft it applies pushes nothing")
    void unrecordedSavePushesNothing(@Remote LocalRemote remote) throws Exception {
        try (var fixture = open(remote)) {
            fixture.delete();
            var expected = fixture.published();
            var references = fixture.writer().repository().getDirectory().toPath();
            // a file in the place of the directory of the records keeps every one of them from being written
            var blocked = Files.createFile(references.resolve(StoreReferences.APPLYING.substring(0,
                    StoreReferences.APPLYING.length() - 1)));

            var result = fixture.save();
            Files.delete(blocked);

            assertAll(
                    () -> assertEquals(new StoreResult.PassedOn(GitOutcome.FAILED),
                            assertInstanceOf(SaveResult.NotSaved.class, result).outcome()),
                    () -> assertEquals(List.of(), fixture.operations().pushes(), "nothing is pushed"),
                    () -> assertEquals(expected, fixture.published(), "the target branch stays"),
                    () -> assertNotNull(fixture.tip(fixture.draft()), "the draft is kept"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-3: a save without a commit whose applied draft cannot be recorded is not saved")
    void unchangedSaveIsNotSavedWithoutItsRecord(@Remote LocalRemote remote) throws Exception {
        try (var fixture = open(remote)) {
            fixture.edit(fixture.published().get(fixture.kept()) + "x");
            fixture.theirs(fixture.kept(), fixture.published().get(fixture.kept()) + "x");
            fixture.lock(fixture.applied());
            // the draft reference is locked as well, so the draft can be neither deleted nor recorded
            fixture.lock(fixture.draft());

            var result = fixture.save();

            assertAll(
                    () -> assertEquals(new SaveResult.NotSaved(new StoreResult.PassedOn(GitOutcome.FAILED),
                            fixture.target() + SaveAttempt.NOT_RECORDED), result),
                    () -> assertEquals(List.of(), fixture.operations().pushes(), "nothing is pushed"),
                    () -> assertNotNull(fixture.tip(fixture.draft()), "the draft is kept"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-2: a discarded draft takes the records of its saves with it")
    void discardDeletesTheRecords(@Remote LocalRemote remote) throws Exception {
        try (var fixture = open(remote)) {
            fixture.delete();
            fixture.operations().failPush(GitOutcome.UNREACHABLE);
            fixture.save();
            var before = fixture.records();

            var discarded = fixture.writer().discardDraft(fixture.caller(), fixture.key());

            assertAll(
                    () -> assertEquals(1, before, "the unsure save left its record"),
                    () -> assertTrue(discarded.isOk(), () -> "discarded: " + discarded.detail()),
                    () -> assertEquals(0, fixture.records(), "no record is left"));
        }
    }
}
