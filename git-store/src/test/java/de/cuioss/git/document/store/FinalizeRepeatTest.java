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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.store.DocumentCollection.Kind;
import de.cuioss.git.document.testing.HermeticGitConfiguration;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.eclipse.jgit.lib.CommitBuilder;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.RefUpdate;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider;
import org.eclipse.jgit.treewalk.TreeWalk;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * A finalize of a state that is the newest version of its document already writes no second version (GDR-STORE-6): the
 * repeat after an answer that was lost, the second call for one state, and the next version after a change, also after
 * one that was taken back. The lost answer comes from {@link ScriptedRepositoryOperations#loseNextAcknowledgment}: the
 * push of the version reference reaches the remote and ends as a transport failure.
 */
@HermeticGitConfiguration
@EnableGeneratorController
@DisplayName("Finalize: a state that is the newest version already (GDR-STORE-6)")
class FinalizeRepeatTest {

    private static final Attestation ATTESTATION = Attestation.empty();

    @TempDir
    Path temp;

    private static String word() {
        return Generators.strings("abcdefghijklmnopqrstuvwxyz", 12, 20).next();
    }

    private static <V> V value(StoreResult<V> result) {
        assertTrue(result.isOk(), () -> "accepted: " + result.detail());
        return Objects.requireNonNull(result.value(), "a success carries its value");
    }

    /**
     * A document or numbered entry whose working or collection branch holds its file beside the files of {@code main},
     * and the writer under test.
     */
    private record Scene(StoreWriter writer, ScriptedRepositoryOperations operations, Caller caller, DocumentKey key,
    Repository remote, String path) implements AutoCloseable {

        String target() {
            return StoreReferences.target(key);
        }

        String version(int number) {
            return StoreReferences.version(key, number);
        }

        StoreResult<Version> finalizeVersion() {
            return writer.finalizeVersion(caller, ATTESTATION, key);
        }

        StoreResult<Version> finalizeVersion(ObjectId pinned) {
            return writer.finalizeVersion(caller, ATTESTATION, key, pinned.name());
        }

        @Nullable
        ObjectId tip(String ref) throws IOException {
            Ref found = remote.exactRef(ref);
            return found == null ? null : found.getObjectId();
        }

        ObjectId source() throws IOException {
            return Objects.requireNonNull(tip(target()), "the source branch exists");
        }

        /** Another save writes a file of the branch. */
        ObjectId write(String file, String content) throws IOException {
            Map<String, String> files = new TreeMap<>(files(remote, source()));
            files.put(file, content);
            return BranchHoldTest.commit(remote, target(), null, files, source());
        }

        /** The next pushes: {@code main} arrives and is answered, the version reference arrives and its answer is lost. */
        void loseTheAnswerOfTheReference(GitOutcome as, boolean remoteAnswersAfterwards) {
            operations.beforePushTo(StoreReferences.MAIN, _ -> {
                operations.loseNextAcknowledgment(as);
                if (!remoteAnswersAfterwards) {
                    operations.failFetch(GitOutcome.UNREACHABLE);
                }
            });
        }

        /** The version commits of the document on the first-parent chain of {@code main}. */
        int versionCommits() throws IOException {
            String subject = "Finalize " + key.collection().name() + "/" + key.id() + " v";
            int count = 0;
            try (RevWalk walk = new RevWalk(remote)) {
                @Nullable ObjectId main = tip(StoreReferences.MAIN);
                @Nullable RevCommit commit = main == null ? null : walk.parseCommit(main);
                while (commit != null) {
                    if (commit.getShortMessage().startsWith(subject)) {
                        count++;
                    }
                    commit = commit.getParentCount() == 0 ? null : walk.parseCommit(commit.getParent(0));
                }
            }
            return count;
        }

        @Override
        public void close() {
            writer.close();
        }
    }

    private Scene open(LocalRemote remote, Kind kind) throws IOException {
        var collection = value(DocumentCollection.of("c" + word(), kind));
        var key = value(DocumentKey.of(collection, kind == Kind.NUMBERED ? "R-" + Generators.integers(1, 99_999).next()
                : Ulid.next()));
        var path = collection.name() + "/" + key.id() + ".json";
        Map<String, String> base = Map.of(word(), word());
        var start = BranchHoldTest.commit(remote.repository(), StoreReferences.MAIN, null, base);
        Map<String, String> files = new TreeMap<>(base);
        files.put(path, word());
        BranchHoldTest.commit(remote.repository(), StoreReferences.target(key), null, files, start);
        var persons = new TestPersonDirectory();
        var operations = new ScriptedRepositoryOperations();
        var user = new TechnicalUser(word(), null, new UsernamePasswordCredentialsProvider(word(), word()));
        var writer = value(CloneOpening.writer(new CloneOpening.Arguments(
                        new StoreRepository(word(), remote.uri().toString(), word(), null), temp.resolve(word() + ".git"), user,
                        BranchHoldTest.configuration(null), List.of(), operations,
                        Clock.fixed(Instant.ofEpochSecond(1_700_000_000), ZoneOffset.UTC), RecordingLeasePause.recording()),
                new StoreProviders(TestKeys.ed25519().source(), persons, null)));
        return new Scene(writer, operations, persons.caller(Author.of("p" + word())), key, remote.repository(), path);
    }

    @ParameterizedTest(name = "{0}, the push ends as {1}")
    @CsvSource({"PER_DOCUMENT,UNREACHABLE", "PER_DOCUMENT,FAILED", "NUMBERED,UNREACHABLE", "NUMBERED,FAILED"})
    @DisplayName("GDR-STORE-6: a version reference that arrived without its answer completes the finalize when the remote answers afterwards")
    void lostAnswerAndARemoteThatAnswers(Kind kind, GitOutcome as, @Remote LocalRemote remote) throws Exception {
        try (var scene = open(remote, kind)) {
            scene.loseTheAnswerOfTheReference(as, true);

            var first = scene.finalizeVersion();

            var main = scene.tip(StoreReferences.MAIN);
            assertAll(
                    () -> assertNotNull(main, "main exists"),
                    () -> assertEquals(StoreResult.ok(new Version(scene.version(1),
                            Objects.requireNonNull(main).name(), 1, false)), first, "the first call is complete"),
                    () -> assertEquals(main, scene.tip(scene.version(1)), "the remote holds v1 at the version commit"));
        }
    }

    @ParameterizedTest(name = "{0}, pinned: {1}")
    @CsvSource({"PER_DOCUMENT,false", "PER_DOCUMENT,true", "NUMBERED,false", "NUMBERED,true"})
    @DisplayName("GDR-STORE-6: after a lost answer and a remote that does not answer, the repeat is OK with the same v1 and main holds one version commit")
    void lostAnswerAndASilentRemote(Kind kind, boolean pinned, @Remote LocalRemote remote) throws Exception {
        try (var scene = open(remote, kind)) {
            var source = scene.source();
            scene.loseTheAnswerOfTheReference(GitOutcome.UNREACHABLE, false);
            var first = pinned ? scene.finalizeVersion(source) : scene.finalizeVersion();
            var main = Objects.requireNonNull(scene.tip(StoreReferences.MAIN), "main exists");
            int pushes = scene.operations().pushes().size();

            var repeat = pinned ? scene.finalizeVersion(source) : scene.finalizeVersion();

            assertAll(
                    () -> assertEquals(StoreResult.of(StoreOutcome.INCOMPLETE,
                            scene.version(1) + ": not pushed (UNREACHABLE)"), first, "the first call cannot tell"),
                    () -> assertEquals(StoreResult.ok(new Version(scene.version(1), main.name(), 1, false)), repeat,
                            "the repeat completes v1"),
                    () -> assertEquals(main, scene.tip(StoreReferences.MAIN), "main did not move again"),
                    () -> assertEquals(1, scene.versionCommits(), "main holds one version commit"),
                    () -> assertNull(scene.tip(scene.version(2)), "no v2"),
                    () -> assertEquals(pushes, scene.operations().pushes().size(), "the repeat pushes nothing"));
        }
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(value = Kind.class, names = {"PER_DOCUMENT", "NUMBERED"})
    @DisplayName("GDR-STORE-6: a second finalize of the state that is the newest version returns that version and writes none")
    void sameStateTwice(Kind kind, @Remote LocalRemote remote) throws Exception {
        try (var scene = open(remote, kind)) {
            var first = value(scene.finalizeVersion());
            int pushes = scene.operations().pushes().size();
            var receipt = new SaveReceipt();

            var second = scene.writer().finalizeVersion(scene.caller(), ATTESTATION, scene.key(), receipt);

            assertAll(
                    () -> assertEquals(StoreResult.ok(first), second, "the same version"),
                    () -> assertEquals(1, first.number(), "v1"),
                    () -> assertEquals(first.commitId(), receipt.commitId().orElse(null),
                            "the receipt names the version commit"),
                    () -> assertEquals(1, scene.versionCommits(), "one version commit"),
                    () -> assertEquals(pushes, scene.operations().pushes().size(), "nothing pushed"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-6: a pinned finalize of the commit the newest version holds returns that version although the branch moved on")
    void pinnedToTheFinalizedCommitAfterTheBranchMoved(@Remote LocalRemote remote) throws Exception {
        try (var scene = open(remote, Kind.PER_DOCUMENT)) {
            var source = scene.source();
            var first = value(scene.finalizeVersion(source));
            scene.write(scene.path(), word());

            var second = scene.finalizeVersion(source);

            assertAll(
                    () -> assertEquals(StoreResult.ok(first), second, "the version of the pinned commit"),
                    () -> assertEquals(1, scene.versionCommits(), "one version commit"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-6: a numbered entry is the newest version still after a save of another entry moved the collection branch")
    void numberedEntryUnchangedWhileTheBranchMoved(@Remote LocalRemote remote) throws Exception {
        try (var scene = open(remote, Kind.NUMBERED)) {
            var first = value(scene.finalizeVersion());
            scene.write(scene.key().collection().name() + "/" + scene.key().id() + "0.json", word());

            var second = scene.finalizeVersion();

            assertAll(
                    () -> assertEquals(StoreResult.ok(first), second, "the same version"),
                    () -> assertEquals(1, scene.versionCommits(), "one version commit"));
        }
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(value = Kind.class, names = {"PER_DOCUMENT", "NUMBERED"})
    @DisplayName("GDR-STORE-6: a finalize after a change writes the next version")
    void changeIsTheNextVersion(Kind kind, @Remote LocalRemote remote) throws Exception {
        try (var scene = open(remote, kind)) {
            var first = value(scene.finalizeVersion());
            var changed = scene.write(scene.path(), word());

            var second = value(scene.finalizeVersion());

            assertAll(
                    () -> assertEquals(1, first.number(), "v1"),
                    () -> assertEquals(new Version(scene.version(2), second.commitId(), 2, false), second, "v2"),
                    () -> assertEquals(files(scene.remote(), changed).get(scene.path()),
                            files(scene.remote(), ObjectId.fromString(second.commitId()))
                                    .get(scene.path()), "v2 holds the change"),
                    () -> assertEquals(2, scene.versionCommits(), "two version commits"));
        }
    }

    @ParameterizedTest(name = "{0}, pinned: {1}")
    @CsvSource({"PER_DOCUMENT,false", "PER_DOCUMENT,true", "NUMBERED,false", "NUMBERED,true"})
    @DisplayName("GDR-STORE-6: a finalize after a change that was taken back writes the next version")
    void changeTakenBackIsTheNextVersion(Kind kind, boolean pinned, @Remote LocalRemote remote) throws Exception {
        try (var scene = open(remote, kind)) {
            var content = files(scene.remote(), scene.source()).get(scene.path());
            var first = value(scene.finalizeVersion());
            scene.write(scene.path(), word());
            var back = scene.write(scene.path(), content);

            var second = value(pinned ? scene.finalizeVersion(back) : scene.finalizeVersion());

            assertAll(
                    () -> assertEquals(1, first.number(), "v1"),
                    () -> assertEquals(new Version(scene.version(2), second.commitId(), 2, false), second, "v2"),
                    () -> assertEquals(content,
                            files(scene.remote(), ObjectId.fromString(second.commitId()))
                                    .get(scene.path()), "v2 holds the content of v1 again"),
                    () -> assertEquals(2, scene.versionCommits(), "two version commits"));
        }
    }

    @ParameterizedTest(name = "the version commit names: {0}")
    @CsvSource({"nothing", "a commit the clone lacks", "a commit beside the branch"})
    @DisplayName("GDR-STORE-6: a numbered version whose commit names no source commit of the branch is no proof of the state; the finalize writes the next version")
    void numberedVersionWithoutAKnownSource(String named, @Remote LocalRemote remote) throws Exception {
        try (var scene = open(remote, Kind.NUMBERED)) {
            var repository = scene.remote();
            var main = Objects.requireNonNull(scene.tip(StoreReferences.MAIN), "main exists");
            Map<String, String> files = new TreeMap<>(files(repository, main));
            files.put(scene.path(), files(repository, scene.source()).get(scene.path()));
            var beside = BranchHoldTest.commit(repository, "refs/heads/" + word(), null, files, main);
            String trailer = switch (named) {
                case "nothing" -> "";
                case "a commit the clone lacks" -> "\n\nSource-Commit: " + "0123456789".repeat(4);
                default -> "\n\nSource-Commit: " + beside.name();
            };
            var version = commit(repository, "Finalize " + scene.key().collection().name() + "/" + scene.key().id()
                    + " v1" + trailer, beside, main);
            setRef(repository, StoreReferences.MAIN, version);
            setRef(repository, scene.version(1), version);

            var second = value(scene.finalizeVersion());

            assertEquals(new Version(scene.version(2), second.commitId(), 2, false), second, "v2");
        }
    }

    /** The files of a commit, path to content. */
    private static Map<String, String> files(Repository repository, ObjectId commit) throws IOException {
        Map<String, String> files = new TreeMap<>();
        try (RevWalk commits = new RevWalk(repository); TreeWalk walk = new TreeWalk(repository)) {
            walk.addTree(commits.parseCommit(commit).getTree());
            walk.setRecursive(true);
            while (walk.next()) {
                files.put(walk.getPathString(),
                        new String(repository.open(walk.getObjectId(0)).getBytes(), StandardCharsets.UTF_8));
            }
        }
        return files;
    }

    /** Writes a commit with the tree of another commit, a message and one parent. */
    private static ObjectId commit(Repository repository, String message, ObjectId treeOf, ObjectId parent)
            throws IOException {
        try (ObjectInserter inserter = repository.newObjectInserter(); RevWalk walk = new RevWalk(repository)) {
            var commit = new CommitBuilder();
            var ident = new PersonIdent(word(), "");
            commit.setTreeId(walk.parseCommit(treeOf).getTree());
            commit.setParentId(parent);
            commit.setAuthor(ident);
            commit.setCommitter(ident);
            commit.setMessage(message);
            var id = inserter.insert(commit);
            inserter.flush();
            return id;
        }
    }

    private static void setRef(Repository repository, String ref, ObjectId id) throws IOException {
        RefUpdate update = repository.updateRef(ref);
        update.setNewObjectId(id);
        update.setForceUpdate(true);
        var result = update.update();
        assertTrue(result == RefUpdate.Result.NEW || result == RefUpdate.Result.FORCED
                || result == RefUpdate.Result.FAST_FORWARD, () -> "the fixture reference is written: " + result);
    }
}
