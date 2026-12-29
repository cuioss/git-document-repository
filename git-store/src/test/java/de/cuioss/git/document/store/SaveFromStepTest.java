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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.Period;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.core.RemotePolicy;
import de.cuioss.git.document.store.DocumentCollection.Kind;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.MalformedObjects.TreeCut;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import org.eclipse.jgit.dircache.DirCache;
import org.eclipse.jgit.dircache.DirCacheBuilder;
import org.eclipse.jgit.dircache.DirCacheEntry;
import org.eclipse.jgit.lib.CommitBuilder;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.RefUpdate;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.storage.file.FileRepositoryBuilder;
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider;
import org.eclipse.jgit.treewalk.TreeWalk;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * The save from the step alone against a {@code git-testing} local remote (GDR-STORE-3,
 * {@link StoreWriter#saveFromStep}): the edits of its commit come from the per-attempt step and from nothing else, it
 * needs no draft, and a draft of its caller, with the applied-draft reference and the records below
 * {@code refs/applying/}, is the same after the call as before it, whatever its end. Everything else is as for a save
 * of a draft: the lease and the attempts, the hold, the signature, the trailers, the refusal of a finalize subject, the
 * receipt and the readable key of a per-key collection.
 * <p>
 * "The same" is asserted over every reference of the clone below {@code refs/drafts/}, {@code refs/applied/} and
 * {@code refs/applying/} with the object it names: a draft is a commit, so an unchanged reference is an unchanged
 * draft, byte for byte.
 * <p>
 * Names, ids, pseudonyms, paths and contents are generated; the details are the specified vocabulary and kept as
 * literals.
 */
@EnableGeneratorController
@EnableTestLogger(rootLevel = TestLogLevel.TRACE)
@DisplayName("StoreWriter.saveFromStep (GDR-STORE-3)")
class SaveFromStepTest {

    /** The attempts of every test: enough for one lost lease. */
    private static final int ATTEMPTS = 3;

    private static final Attestation ATTESTATION = Attestation.empty();

    @TempDir
    Path temp;

    private static String word() {
        return Generators.strings("abcdefghijklmnopqrstuvwxyz", 12, 20).next();
    }

    private static String pseudonym() {
        return Generators.strings("abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789", 16, 24).next();
    }

    private static String content() {
        return Generators.letterStrings(24, 40).next();
    }

    private static <V> V value(StoreResult<V> result) {
        assertTrue(result.isOk(), () -> "accepted: " + result.detail());
        return Objects.requireNonNull(result.value(), "a success carries its value");
    }

    private static final String DRAFT_SAME = "the draft and its records are the same";
    private static final String REMOTE_UNCHANGED = "the remote is unchanged";
    private static final String STEP_NOT_CALLED = "the step is not called";
    private static final String NOTHING_PUSHED = "nothing is pushed";

    private static DocumentKey key() {
        var collection = value(DocumentCollection.of("c" + word(), Kind.PER_DOCUMENT));
        return value(DocumentKey.of(collection, Ulid.next()));
    }

    private static StoreConfiguration configuration() {
        Map<String, Object> tree = new LinkedHashMap<>();
        tree.put("save", Map.of("max-attempts", ATTEMPTS));
        tree.put("drafts", Map.of("expiry", Period.ofDays(Generators.integers(1, 90).next()).toString()));
        tree.put("fetch", Map.of("interval", Duration.ofMinutes(Generators.integers(1, 60).next()).toString()));
        tree.put("signing", Map.of("key", word()));
        return value(StoreConfiguration.from(tree, RemotePolicy.localOnly()));
    }

    private static byte[] bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    private static List<GitTreeEdit> puts(Map<String, String> files) {
        return files.entrySet().stream()
                .<GitTreeEdit>map(file -> new GitTreeEdit.Put(file.getKey(), bytes(file.getValue())))
                .toList();
    }

    private static SaveStep putting(String path, String content) {
        return _ -> new SaveStep.Edits(List.of(new GitTreeEdit.Put(path, bytes(content))));
    }

    /** A step that records the tip it is called with and puts a file of its own. */
    private static SaveStep recording(List<String> calls) {
        return attempt -> {
            calls.add(attempt.tip());
            return new SaveStep.Edits(List.of(new GitTreeEdit.Put(word(), bytes(content()))));
        };
    }

    /** Writes a commit holding exactly the files onto a reference, forcing the reference. */
    private static ObjectId commit(Repository repository, String ref, Map<String, String> files,
            ObjectId... parents) {
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            DirCache index = DirCache.newInCore();
            DirCacheBuilder builder = index.builder();
            for (Map.Entry<String, String> file : new TreeMap<>(files).entrySet()) {
                var entry = new DirCacheEntry(file.getKey());
                entry.setFileMode(FileMode.REGULAR_FILE);
                entry.setObjectId(inserter.insert(Constants.OBJ_BLOB, bytes(file.getValue())));
                builder.add(entry);
            }
            builder.finish();
            var commit = new CommitBuilder();
            var ident = new PersonIdent(pseudonym(), "");
            commit.setTreeId(index.writeTree(inserter));
            commit.setParentIds(parents);
            commit.setAuthor(ident);
            commit.setCommitter(ident);
            commit.setMessage(word());
            var id = inserter.insert(commit);
            inserter.flush();
            RefUpdate update = repository.updateRef(ref);
            update.setNewObjectId(id);
            update.setForceUpdate(true);
            var result = update.update();
            assertTrue(result == RefUpdate.Result.NEW || result == RefUpdate.Result.FORCED
                    || result == RefUpdate.Result.FAST_FORWARD, () -> "the fixture reference is written: " + result);
            return id;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static @Nullable ObjectId tip(Repository repository, String ref) throws IOException {
        Ref found = repository.exactRef(ref);
        return found == null ? null : found.getObjectId();
    }

    private static RevCommit parse(Repository repository, ObjectId id) throws IOException {
        try (RevWalk walk = new RevWalk(repository)) {
            RevCommit commit = walk.parseCommit(id);
            walk.parseBody(commit);
            return commit;
        }
    }

    /** The files of a commit, path to content. */
    private static Map<String, String> tree(Repository repository, ObjectId id) throws IOException {
        Map<String, String> files = new TreeMap<>();
        try (TreeWalk walk = new TreeWalk(repository)) {
            walk.addTree(parse(repository, id).getTree());
            walk.setRecursive(true);
            while (walk.next()) {
                files.put(walk.getPathString(), new String(repository.open(walk.getObjectId(0)).getBytes(),
                        StandardCharsets.UTF_8));
            }
        }
        return files;
    }

    /** The writer under test with its clone, its transport double and its person directory. */
    private record Fixture(StoreWriter writer, Path gitDir, ScriptedRepositoryOperations operations,
    TestPersonDirectory persons) implements AutoCloseable {

        Caller caller(Author author) {
            return persons.caller(author);
        }

        Repository openClone() throws IOException {
            return new FileRepositoryBuilder().setGitDir(gitDir.toFile()).setMustExist(true).build();
        }

        /**
         * Every reference of a draft and of its records in the clone, with the object it names: the drafts, the
         * applied-draft references and the records written before a push.
         */
        Map<String, ObjectId> draftState() throws IOException {
            Map<String, ObjectId> state = new TreeMap<>();
            try (Repository clone = openClone()) {
                for (String prefix : List.of(StoreReferences.DRAFTS, StoreReferences.APPLIED,
                        StoreReferences.APPLYING)) {
                    for (Ref ref : clone.getRefDatabase().getRefsByPrefix(prefix)) {
                        state.put(ref.getName(), ref.getObjectId());
                    }
                }
            }
            return state;
        }

        void write(String ref, ObjectId id) throws IOException {
            try (Repository clone = openClone()) {
                RefUpdate update = clone.updateRef(ref);
                update.setNewObjectId(id);
                update.setForceUpdate(true);
                update.disableRefLog();
                var result = update.update();
                assertTrue(result == RefUpdate.Result.NEW || result == RefUpdate.Result.FORCED,
                        () -> "the fixture reference is written: " + result);
            }
        }

        ObjectId draft(Author author, DocumentKey key, List<GitTreeEdit> edits) {
            return ObjectId.fromString(value(writer.draft(caller(author), key, edits, word())));
        }

        SaveResult saveFromStep(Author author, DocumentKey key, SaveStep step) {
            return writer.saveFromStep(caller(author), ATTESTATION, key, word(), step);
        }

        @Override
        public void close() {
            writer.close();
        }
    }

    private Fixture open(LocalRemote remote) {
        var storeRepository = new StoreRepository(word(), remote.uri().toString(), word(), null);
        var gitDir = temp.resolve(word() + ".git");
        var user = new TechnicalUser(word(), null, new UsernamePasswordCredentialsProvider(word(), word()));
        var operations = new ScriptedRepositoryOperations();
        var now = Instant.ofEpochSecond(Generators.integers(1_000_000_000, 2_000_000_000).next());
        var persons = new TestPersonDirectory();
        var writer = value(StoreWriter.open(storeRepository, gitDir, user, configuration(), List.of(),
                new StoreProviders(TestKeys.ed25519().source(), persons, null), operations,
                Clock.fixed(now, ZoneOffset.UTC)));
        return new Fixture(writer, gitDir, operations, persons);
    }

    @Test
    @DisplayName("GDR-STORE-3: without a draft the step's edits are the one signed commit on the tip")
    void savesWithoutADraft(@Remote LocalRemote remote) throws Exception {
        var key = key();
        var target = StoreReferences.target(key);
        var kept = word() + "a";
        var keptContent = content();
        var tipId = commit(remote.repository(), target, Map.of(kept, keptContent));
        var stepped = word() + "b/" + word();
        var steppedContent = content();
        var author = Author.of(pseudonym());
        List<String> tips = new ArrayList<>();
        var receipt = new SaveReceipt();

        try (var fixture = open(remote)) {
            var saved = assertInstanceOf(SaveResult.Saved.class, fixture.writer().saveFromStep(
                    fixture.caller(author), ATTESTATION, key, word(), attempt -> {
                        tips.add(attempt.tip());
                        return new SaveStep.Edits(List.of(new GitTreeEdit.Put(stepped, bytes(steppedContent))));
                    }, receipt));

            var commit = ObjectId.fromString(saved.commitId());
            var written = parse(remote.repository(), commit);
            assertAll(
                    () -> assertEquals(commit, tip(remote.repository(), target), "the remote target moved"),
                    () -> assertEquals(List.of(tipId), List.of(written.getParents()), "the only parent is the tip"),
                    () -> assertEquals(List.of(tipId.name()), tips, "the step saw the tip"),
                    () -> assertTrue(new String(Objects.requireNonNull(written.getRawGpgSignature(), "signed"),
                            StandardCharsets.US_ASCII).startsWith("-----BEGIN SSH SIGNATURE-----"),
                            "an SSH signature"),
                    () -> assertTrue(written.getFullMessage().contains("\n\nActor: " + author.pseudonym() + "\n"),
                            "the commit carries the identity trailers"),
                    () -> assertEquals(Map.of(kept, keptContent, stepped, steppedContent),
                            tree(remote.repository(), commit), "the tip's files and the step's edit"),
                    () -> assertEquals(saved.commitId(), receipt.commitId().orElse(null), "the receipt holds the commit"),
                    () -> assertEquals(key, receipt.key().orElse(null), "the receipt holds the key"),
                    () -> assertEquals(Map.of(), fixture.draftState(), "no draft and no record is written"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-3: a draft of the same user with changes is the same afterwards and is not saved")
    void leavesADraftWithChangesAsItIs(@Remote LocalRemote remote) throws Exception {
        var key = key();
        var target = StoreReferences.target(key);
        var kept = word() + "a";
        var keptContent = content();
        commit(remote.repository(), target, Map.of(kept, keptContent));
        var drafted = word() + "d";
        var stepped = word() + "s";
        var steppedContent = content();
        var author = Author.of(pseudonym());

        try (var fixture = open(remote)) {
            var draft = fixture.draft(author, key, puts(Map.of(drafted, content(), kept, content())));
            var before = fixture.draftState();

            var saved = assertInstanceOf(SaveResult.Saved.class,
                    fixture.saveFromStep(author, key, putting(stepped, steppedContent)));

            assertAll(
                    () -> assertEquals(Map.of(value(StoreReferences.draft(author.pseudonym(), key)), draft), before,
                            "the draft is the only reference of a draft"),
                    () -> assertEquals(before, fixture.draftState(), DRAFT_SAME),
                    () -> assertEquals(Map.of(kept, keptContent, stepped, steppedContent),
                            tree(remote.repository(), ObjectId.fromString(saved.commitId())),
                            "the commit holds nothing of the draft"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-3: a draft a former save applied is the same afterwards, with its records")
    void leavesAnAppliedDraftAsItIs(@Remote LocalRemote remote) throws Exception {
        var key = key();
        var target = StoreReferences.target(key);
        var tipId = commit(remote.repository(), target, Map.of(word() + "a", content()));
        var author = Author.of(pseudonym());
        var draftRef = value(StoreReferences.draft(author.pseudonym(), key));

        try (var fixture = open(remote)) {
            var draft = fixture.draft(author, key, puts(Map.of(word() + "d", content())));
            // as a former save left it: applied as a whole, the draft kept, its record not deleted
            fixture.write(StoreReferences.applied(draftRef), draft);
            fixture.write(StoreReferences.applyingPrefix(draftRef) + tipId.name(), draft);
            var before = fixture.draftState();

            var result = fixture.saveFromStep(author, key, putting(word() + "s", content()));

            assertAll(
                    () -> assertInstanceOf(SaveResult.Saved.class, result, "saved"),
                    () -> assertEquals(3, before.size(), "the draft, its applied reference and one record"),
                    () -> assertEquals(before, fixture.draftState(), DRAFT_SAME));
        }
    }

    @Test
    @DisplayName("GDR-STORE-3: after a lost lease the step runs again on the new tip, the draft untouched")
    void runsAgainAfterALostLease(@Remote LocalRemote remote) throws Exception {
        var key = key();
        var target = StoreReferences.target(key);
        var path = word() + "a";
        var start = commit(remote.repository(), target, Map.of(path, content()));
        var concurrent = content();
        var stepped = word() + "s";
        var steppedContent = content();
        var author = Author.of(pseudonym());
        List<String> tips = new ArrayList<>();

        try (var fixture = open(remote)) {
            fixture.draft(author, key, puts(Map.of(word() + "d", content())));
            var before = fixture.draftState();
            ObjectId[] moved = new ObjectId[1];
            fixture.operations().beforeNextPush(() -> moved[0] = commit(remote.repository(), target,
                    Map.of(path, concurrent), start));

            var saved = assertInstanceOf(SaveResult.Saved.class, fixture.saveFromStep(author, key, attempt -> {
                tips.add(attempt.tip());
                return new SaveStep.Edits(List.of(new GitTreeEdit.Put(stepped, bytes(steppedContent))));
            }));

            var commit = ObjectId.fromString(saved.commitId());
            assertAll(
                    () -> assertEquals(List.of(start.name(), moved[0].name()), tips,
                            "the step sees the tip of each attempt"),
                    () -> assertEquals(2, fixture.operations().pushes().size(), "two attempts"),
                    () -> assertEquals(List.of(moved[0]), List.of(parse(remote.repository(), commit).getParents()),
                            "the save commit is on the new tip"),
                    () -> assertEquals(Map.of(path, concurrent, stepped, steppedContent),
                            tree(remote.repository(), commit), "the new tip's file and the step's edit"),
                    () -> assertEquals(before, fixture.draftState(), DRAFT_SAME));
        }
    }

    @Test
    @DisplayName("GDR-STORE-3: a step that changes nothing writes no commit and leaves the draft as it was")
    void writesNoCommitForAStepThatChangesNothing(@Remote LocalRemote remote) throws Exception {
        var key = key();
        var target = StoreReferences.target(key);
        var path = word() + "a";
        var same = content();
        var tipId = commit(remote.repository(), target, Map.of(path, same));
        var author = Author.of(pseudonym());

        try (var fixture = open(remote)) {
            fixture.draft(author, key, puts(Map.of(word() + "d", content())));
            var before = fixture.draftState();

            var none = fixture.saveFromStep(author, key, _ -> new SaveStep.Edits(List.of()));
            var restoring = fixture.saveFromStep(author, key, putting(path, same));

            assertAll(
                    () -> assertEquals(new SaveResult.Saved(tipId.name()), none, "saved as the tip, without edits"),
                    () -> assertEquals(new SaveResult.Saved(tipId.name()), restoring,
                            "saved as the tip, with an edit that leaves the tree as it is"),
                    () -> assertEquals(List.of(), fixture.operations().pushes(), NOTHING_PUSHED),
                    () -> assertEquals(tipId, tip(remote.repository(), target), REMOTE_UNCHANGED),
                    () -> assertEquals(before, fixture.draftState(), DRAFT_SAME));
        }
    }

    @Test
    @DisplayName("GDR-STORE-3: a refusal, an exception and a failed push save nothing and leave the draft as it was")
    void endsWithoutTouchingTheDraft(@Remote LocalRemote remote) throws Exception {
        var key = key();
        var target = StoreReferences.target(key);
        var tipId = commit(remote.repository(), target, Map.of(word() + "a", content()));
        var author = Author.of(pseudonym());
        var draftRef = value(StoreReferences.draft(author.pseudonym(), key));
        var unchecked = new IllegalStateException(word());
        SaveStep put = putting(word() + "s", content());

        try (var fixture = open(remote)) {
            var draft = fixture.draft(author, key, puts(Map.of(word() + "d", content())));
            fixture.write(StoreReferences.applied(draftRef), draft);
            var before = fixture.draftState();

            var refused = fixture.saveFromStep(author, key, _ -> new SaveStep.Refusal(StoreOutcome.MALFORMED));
            var failed = fixture.saveFromStep(author, key, _ -> {
                throw new UncheckedIOException(new IOException(word()));
            });
            SaveStep throwing = _ -> {
                throw unchecked;
            };
            var thrown = assertThrows(IllegalStateException.class,
                    () -> fixture.saveFromStep(author, key, throwing));
            fixture.operations().failPush(GitOutcome.REJECTED);
            var rejected = fixture.saveFromStep(author, key, put);
            fixture.operations().failPush(GitOutcome.UNREACHABLE);
            var unreachable = fixture.saveFromStep(author, key, put);

            assertAll(
                    () -> assertEquals(new SaveResult.NotSaved(StoreOutcome.MALFORMED, target + ": step: refused"),
                            refused, "the refusal of the step with its outcome"),
                    () -> assertEquals(new SaveResult.NotSaved(new StoreResult.PassedOn(GitOutcome.FAILED),
                            target + ": step: java.io.UncheckedIOException"), failed, "the class of the exception"),
                    () -> assertEquals(unchecked, thrown, "every other exception propagates unchanged"),
                    () -> assertEquals(new StoreResult.PassedOn(GitOutcome.REJECTED),
                            assertInstanceOf(SaveResult.NotSaved.class, rejected).outcome(), "the rejected push"),
                    () -> assertEquals(new StoreResult.PassedOn(GitOutcome.UNREACHABLE),
                            assertInstanceOf(SaveResult.NotSaved.class, unreachable).outcome(), "the failed push"),
                    () -> assertEquals(tipId, tip(remote.repository(), target), REMOTE_UNCHANGED),
                    () -> assertEquals(before, fixture.draftState(),
                            "the draft and its records are the same, and no record of a push is left"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-3: without the target branch it is NOT_FOUND, calls no step and creates no branch")
    void createsNoBranch(@Remote LocalRemote remote) throws Exception {
        var key = key();
        var target = StoreReferences.target(key);
        commit(remote.repository(), "refs/heads/main", Map.of(word() + "m", content()));
        var author = Author.of(pseudonym());
        List<String> calls = new ArrayList<>();

        try (var fixture = open(remote)) {
            var result = fixture.saveFromStep(author, key, recording(calls));

            assertAll(
                    () -> assertEquals(new SaveResult.NotSaved(new StoreResult.PassedOn(GitOutcome.NOT_FOUND),
                            "step: no target branch"), result, "not found"),
                    () -> assertEquals(List.of(), calls, STEP_NOT_CALLED),
                    () -> assertEquals(List.of(), fixture.operations().pushes(), NOTHING_PUSHED),
                    () -> assertNull(tip(remote.repository(), target), "no branch is created"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-3: of two edits of the step on one path the later one counts")
    void laterEditOfAPathCounts(@Remote LocalRemote remote) throws Exception {
        var key = key();
        var target = StoreReferences.target(key);
        var kept = word() + "a";
        var keptContent = content();
        commit(remote.repository(), target, Map.of(kept, keptContent));
        var path = word() + "s";
        var later = content();
        var author = Author.of(pseudonym());

        try (var fixture = open(remote)) {
            var saved = assertInstanceOf(SaveResult.Saved.class, fixture.saveFromStep(author, key,
                    _ -> new SaveStep.Edits(List.of(new GitTreeEdit.Put(path, bytes(content())),
                            new GitTreeEdit.Put(path, bytes(later))))));

            assertEquals(Map.of(kept, keptContent, path, later),
                    tree(remote.repository(), ObjectId.fromString(saved.commitId())), "the later edit is saved");
        }
    }

    @Test
    @DisplayName("GDR-STORE-4: an edit below a file of the tip is a conflict naming the path, nothing pushed")
    void conflictsOnAFileBelowAFile(@Remote LocalRemote remote) throws Exception {
        var key = key();
        var target = StoreReferences.target(key);
        var file = word() + "a";
        var tipId = commit(remote.repository(), target, Map.of(file, content()));
        var author = Author.of(pseudonym());

        try (var fixture = open(remote)) {
            var result = fixture.saveFromStep(author, key, putting(file + "/" + word(), content()));

            assertAll(
                    () -> assertInstanceOf(SaveResult.Conflicting.class, result, "a conflict"),
                    () -> assertEquals(List.of(), fixture.operations().pushes(), NOTHING_PUSHED),
                    () -> assertEquals(tipId, tip(remote.repository(), target), REMOTE_UNCHANGED));
        }
    }

    @Test
    @DisplayName("GDR-STORE-3: a fetch that fails ends the save with its outcome, the step not called")
    void endsAtAFailedFetch(@Remote LocalRemote remote) throws Exception {
        var key = key();
        var target = StoreReferences.target(key);
        var tipId = commit(remote.repository(), target, Map.of(word() + "a", content()));
        var author = Author.of(pseudonym());
        List<String> calls = new ArrayList<>();

        try (var fixture = open(remote)) {
            fixture.operations().failFetch(GitOutcome.UNREACHABLE);

            var result = fixture.saveFromStep(author, key, recording(calls));

            assertAll(
                    () -> assertEquals(new StoreResult.PassedOn(GitOutcome.UNREACHABLE),
                            assertInstanceOf(SaveResult.NotSaved.class, result, "not saved").outcome(),
                            "the outcome of the fetch"),
                    () -> assertEquals(List.of(), calls, STEP_NOT_CALLED),
                    () -> assertEquals(List.of(), fixture.operations().pushes(), NOTHING_PUSHED),
                    () -> assertEquals(tipId, tip(remote.repository(), target), REMOTE_UNCHANGED));
        }
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(TreeCut.class)
    @DisplayName("GDR-STORE-26: onto a held branch it is REFUSED, the step not called")
    void refusesAHeldBranch(TreeCut shape, @Remote LocalRemote remote) throws Exception {
        var key = key();
        var target = StoreReferences.target(key);
        var start = commit(remote.repository(), target, Map.of(word() + "a", content()));
        var author = Author.of(pseudonym());
        List<String> calls = new ArrayList<>();

        try (var fixture = open(remote)) {
            ObjectId broken;
            try (Repository clone = fixture.openClone()) {
                broken = FixtureRefs.truncatedDirectoryCommit(clone, target, word(), word(), shape, start);
                FixtureRefs.writeFetchedTip(clone, target, broken);
            }
            fixture.operations().unchangedFetches(1);

            var result = fixture.saveFromStep(author, key, recording(calls));

            assertAll(
                    () -> assertEquals(new SaveResult.NotSaved(StoreOutcome.REFUSED,
                            target + ": held before " + broken.name()), result, "refused, naming the commit"),
                    () -> assertEquals(List.of(), calls, STEP_NOT_CALLED),
                    () -> assertEquals(List.of(), fixture.operations().pushes(), "no push"),
                    () -> assertEquals(start, tip(remote.repository(), target), REMOTE_UNCHANGED));
        }
    }

    @Test
    @DisplayName("GDR-STORE-6: a message that carries the finalize subject is MALFORMED before anything is read")
    void refusesAFinalizeSubject(@Remote LocalRemote remote) throws Exception {
        var key = key();
        var other = key();
        var target = StoreReferences.target(key);
        var tipId = commit(remote.repository(), target, Map.of(word() + "a", content()));
        var author = Author.of(pseudonym());
        List<String> calls = new ArrayList<>();
        SaveStep step = recording(calls);

        try (var fixture = open(remote)) {
            var own = fixture.writer().saveFromStep(fixture.caller(author), ATTESTATION, key,
                    "Finalize " + key.collection().name() + "/" + key.id() + " v1", step);
            var foreign = fixture.writer().saveFromStep(fixture.caller(author), ATTESTATION, key,
                    "Finalize " + other.collection().name() + "/" + other.id() + " v7\n\n" + word(), step);

            var expected = new SaveResult.NotSaved(StoreOutcome.MALFORMED, ExplicitSave.FINALIZE_SUBJECT);
            assertAll(
                    () -> assertEquals(expected, own, "the finalize subject of the document"),
                    () -> assertEquals(expected, foreign, "the finalize subject of another document"),
                    () -> assertEquals(List.of(), calls, STEP_NOT_CALLED),
                    () -> assertEquals(List.of(), fixture.operations().fetches(), "nothing is fetched"),
                    () -> assertEquals(tipId, tip(remote.repository(), target), REMOTE_UNCHANGED));
        }
    }

    @Test
    @DisplayName("GDR-STORE-29: an edit of a per-key collection outside its readable key is MALFORMED")
    void keepsToTheReadableKeyOfAPerKeyCollection(@Remote LocalRemote remote) throws Exception {
        var collection = value(DocumentCollection.of("c" + word(), Kind.PER_KEY));
        var readable = pseudonym();
        var key = value(DocumentKey.of(collection, readable + "/" + Ulid.next()));
        var target = StoreReferences.target(key);
        var own = collection.name() + "/" + readable + "/" + word() + ".yaml";
        var foreign = collection.name() + "/" + pseudonym() + "/" + word() + ".yaml";
        var tipId = commit(remote.repository(), target, Map.of(own, content()));
        var ownContent = content();
        var author = Author.of(pseudonym());

        try (var fixture = open(remote)) {
            var outside = fixture.saveFromStep(author, key, putting(foreign, content()));
            var afterRefusal = tip(remote.repository(), target);
            var inside = fixture.saveFromStep(author, key, putting(own, ownContent));

            assertAll(
                    () -> assertEquals(new SaveResult.NotSaved(StoreOutcome.MALFORMED, DocumentPaths.OUTSIDE_KEY),
                            outside, "an edit outside the readable key"),
                    () -> assertFalse(String.valueOf(outside).contains(foreign), "the detail names no path"),
                    () -> assertEquals(tipId, afterRefusal, "nothing is pushed for it"),
                    () -> assertEquals(Map.of(own, ownContent), tree(remote.repository(),
                            ObjectId.fromString(assertInstanceOf(SaveResult.Saved.class, inside).commitId())),
                            "an edit within the readable key is saved"));
        }
    }
}
