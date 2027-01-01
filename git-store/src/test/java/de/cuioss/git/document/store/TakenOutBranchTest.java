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
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.JGitRepositoryOperations;
import de.cuioss.git.document.core.RemotePolicy;
import de.cuioss.git.document.core.RepositoryOperations;
import de.cuioss.git.document.store.BranchHoldTest.Keys;
import de.cuioss.git.document.store.DocumentCollection.Kind;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.MalformedObjects;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A branch the clone lacks because no hold could check it is told, never read as a branch that does not exist
 * (GDR-STORE-26, GDR-STORE-22), through {@link StoreWriter} against a {@code git-testing} local remote: the branch an
 * open took out is listed by {@link StoreWriter#takenOut()} of every writer of the clone, an index that reads it is
 * stale, and the fetch that can check it again brings it back without a new open, to the index and to a listener that
 * subscribed while it was out. A branch whose fault a fetch found stays at its checked tip and is not listed, and a
 * repository without the branch on the remote answers as an empty one. The fetch for named branches
 * ({@link StoreWriter#fetchFor(java.util.function.Predicate)}) ends only at the fault of a branch its caller uses.
 * <p>
 * The fault of the tests is a fetched reference whose file is no reference, which an operator repairs by removing the
 * file, and a branch whose tip the fetch cannot parse ({@link UnparsableBranchRemote}). Names, ids, paths and contents
 * are generated; the reference layout, the outcomes and the details are the specified vocabulary and kept as literals.
 */
@EnableGeneratorController
@DisplayName("A branch the clone lacks unchecked is told, never read as empty")
class TakenOutBranchTest {

    private static final StoreResult.Outcome FAILED = new StoreResult.PassedOn(GitOutcome.FAILED);

    private static final String FETCHED_MAIN = StoreReferences.FETCHED_HEADS + "main";

    @TempDir
    Path temp;

    private final TestPersonDirectory persons = new TestPersonDirectory();

    private static String word() {
        return Generators.strings("abcdefghijklmnopqrstuvwxyz", 8, 16).next();
    }

    private static <V> V value(StoreResult<V> result) {
        assertTrue(result.isOk(), () -> "accepted: " + result.detail());
        return Objects.requireNonNull(result.value(), "a success carries its value");
    }

    private static DocumentKey documentKey() {
        return value(DocumentKey.of(value(DocumentCollection.of("c" + word(), Kind.PER_DOCUMENT)), Ulid.next()));
    }

    /** The file of a document of a key, so that {@code main} and its working branch hold one document of it. */
    private static Map<String, String> document(DocumentKey key) {
        return Map.of(key.collection().name() + "/" + key.id() + "/" + word(), word());
    }

    private static Map<DocumentCollection, IndexContributor<String>> contributors(DocumentKey key) {
        return Map.of(key.collection(), document -> document.key().id());
    }

    private StoreResult<StoreWriter> open(LocalRemote remote, Path gitDir, RepositoryOperations operations) {
        var now = Instant.ofEpochSecond(Generators.integers(1_500_000_000, 1_900_000_000).next());
        return StoreWriter.open(new StoreRepository(word(), remote.uri().toString(), word(), null), gitDir,
                new TechnicalUser(word(), null, new UsernamePasswordCredentialsProvider(word(), word())),
                BranchHoldTest.configuration(null), List.of(),
                new StoreProviders(Keys.generate().writer(), persons, null), operations,
                Clock.fixed(now, ZoneOffset.UTC));
    }

    private StoreResult<StoreWriter> open(LocalRemote remote, Path gitDir) {
        return open(remote, gitDir, new JGitRepositoryOperations(RemotePolicy.localOnly()));
    }

    /** Opens the clone once, so it holds the branches of the remote, and returns its git directory. */
    private Path cloned(LocalRemote remote) {
        var gitDir = temp.resolve(word() + ".git");
        try (var writer = value(open(remote, gitDir))) {
            assertEquals(List.of(), writer.takenOut(), "a healthy clone lacks no branch");
        }
        return gitDir;
    }

    private static Path file(Repository repository, String reference) {
        return repository.getDirectory().toPath().resolve(reference);
    }

    /** Makes the file of a reference of the clone one that is no reference. */
    private static void damage(Path gitDir, String reference) throws IOException {
        Files.writeString(gitDir.resolve(reference), "");
    }

    @Test
    @DisplayName("GDR-STORE-26: main an open took out is told, makes its index stale and returns with one fetch")
    void mainTakenOutIsToldAndReturnsWithAFetch(@Remote LocalRemote remote) throws Exception {
        var key = documentKey();
        var first = BranchHoldTest.commit(remote.repository(), StoreReferences.MAIN, null, document(key));
        var gitDir = cloned(remote);
        damage(gitDir, FETCHED_MAIN);
        List<String> delivered = new CopyOnWriteArrayList<>();

        try (var writer = value(open(remote, gitDir));
             var index = value(StoreIndex.open(writer, contributors(key)));
             var _ = writer.subscribe(StoreReferences.MAIN, (branch, commitId) -> delivered.add(commitId))) {
            var outAfterOpen = writer.takenOut();
            var staleAfterOpen = index.isStale();
            var mainAfterOpen = BranchHoldTest.tip(writer.repository(), StoreReferences.MAIN);
            var indexedAfterOpen = index.commitId(StoreReferences.MAIN);

            // the repair of an operator: the file that is no reference is removed, and the next fetch writes it anew
            Files.delete(file(writer.repository(), FETCHED_MAIN));
            var fetched = writer.fetch();

            assertAll(
                    () -> assertEquals(List.of(StoreReferences.MAIN), outAfterOpen, "the open tells the branch it took out"),
                    () -> assertNull(mainAfterOpen, "which the clone does not hold"),
                    () -> assertEquals(Optional.empty(), indexedAfterOpen, "the index reads no main"),
                    () -> assertTrue(staleAfterOpen, "and is stale, not current without documents"),
                    () -> assertTrue(fetched.isOk(), () -> "the fetch after the repair succeeds: " + fetched.detail()),
                    () -> assertEquals(List.of(), writer.takenOut(), "and the branch is no longer out"),
                    () -> assertEquals(Optional.of(first.name()), index.commitId(StoreReferences.MAIN),
                            "the index reads main without a new open"),
                    () -> assertFalse(index.isStale(), "and is current"),
                    () -> assertEquals(List.of(first.name()), delivered,
                            "a listener that subscribed while main was out is called with its tip, once"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-26: a branch the open of a second writer took out is told by the first writer too")
    void branchTakenOutByAnotherWriterIsToldByEveryWriter(@Remote LocalRemote remote) throws Exception {
        var key = documentKey();
        var first = BranchHoldTest.commit(remote.repository(), StoreReferences.MAIN, null, document(key));
        var gitDir = temp.resolve(word() + ".git");
        List<String> delivered = new CopyOnWriteArrayList<>();

        try (var writer = value(open(remote, gitDir));
             var index = value(StoreIndex.open(writer, contributors(key)));
             var _ = writer.subscribe(StoreReferences.MAIN, (branch, commitId) -> delivered.add(commitId))) {
            var indexedBefore = index.commitId(StoreReferences.MAIN);
            var timesBefore = writer.timesTakenOut(StoreReferences.MAIN);
            damage(gitDir, FETCHED_MAIN);

            try (var second = value(open(remote, gitDir))) {
                var outOfSecond = second.takenOut();
                var timesWhileOut = writer.timesTakenOut(StoreReferences.MAIN);
                var outOfFirst = writer.takenOut();
                var staleWhileOut = index.isStale();
                Files.delete(file(writer.repository(), FETCHED_MAIN));
                var fetched = second.fetch();

                assertAll(
                        () -> assertEquals(Optional.of(first.name()), indexedBefore, "the first writer read main"),
                        () -> assertEquals(List.of(StoreReferences.MAIN), outOfSecond, "the second open took it out"),
                        () -> assertEquals(outOfSecond, outOfFirst, "and the first writer tells the same"),
                        () -> assertEquals(0, timesBefore, "main was never out before"),
                        () -> assertEquals(1, timesWhileOut, "and was taken out once"),
                        () -> assertEquals(1, writer.timesTakenOut(StoreReferences.MAIN),
                                "which the first writer still tells once main returned"),
                        () -> assertTrue(staleWhileOut, "its index is stale while the branch is out"),
                        () -> assertTrue(fetched.isOk(), () -> "the fetch of the second writer: " + fetched.detail()),
                        () -> assertEquals(List.of(), writer.takenOut(), "which brings the branch back for both"),
                        () -> assertEquals(Optional.of(first.name()), index.commitId(StoreReferences.MAIN),
                                "the index of the first writer reads main again"),
                        () -> assertFalse(index.isStale(), "and is current"),
                        () -> assertEquals(List.of(first.name()), delivered,
                                "its listener is called with the tip it read before, once"));
            }
        }
    }

    @Test
    @DisplayName("GDR-STORE-26: a repository whose main was never pushed is an empty one, not one with a fault")
    void repositoryWithoutMainIsEmpty(@Remote LocalRemote remote) throws Exception {
        var key = documentKey();
        var branch = StoreReferences.target(key);
        var tip = BranchHoldTest.commit(remote.repository(), branch, null, document(key));

        try (var writer = value(open(remote, temp.resolve(word() + ".git")));
             var index = value(StoreIndex.open(writer, contributors(key)))) {
            assertAll(
                    () -> assertEquals(List.of(), writer.takenOut(), "no branch is out"),
                    () -> assertEquals(List.of(), writer.branchFaults(), "and none has a fault"),
                    () -> assertEquals(Optional.empty(), index.commitId(StoreReferences.MAIN), "there is no main"),
                    () -> assertEquals(Optional.of(tip.name()), index.commitId(branch), "the working branch is read"),
                    () -> assertFalse(index.isStale(), "and the index is current"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-26: a branch whose fault a fetch found stays at its checked tip and is not told as out")
    void faultFoundByAFetchKeepsTheCheckedTip(@Remote LocalRemote remote) throws Exception {
        var key = documentKey();
        var branch = StoreReferences.target(key);
        var fetchedBranch = StoreReferences.FETCHED_HEADS + branch.substring(StoreReferences.HEADS.length());
        var main = BranchHoldTest.commit(remote.repository(), StoreReferences.MAIN, null, document(key));
        var tip = BranchHoldTest.commit(remote.repository(), branch, null, document(key), main);
        var gitDir = temp.resolve(word() + ".git");

        try (var writer = value(open(remote, gitDir)); var index = value(StoreIndex.open(writer, contributors(key)))) {
            damage(gitDir, fetchedBranch);

            var fetched = writer.fetch();
            var forMain = writer.fetchFor(StoreReferences.MAIN::equals);
            var forBranch = writer.fetchFor(branch::equals);

            assertAll(
                    () -> assertEquals(FAILED, fetched.outcome(), "the fetch of every branch ends at the fault"),
                    () -> assertEquals(List.of(branch),
                            writer.branchFaults().stream().map(StoreWriter.BranchFault::branch).toList(),
                            "which is the fault of the one branch"),
                    () -> assertEquals(tip, BranchHoldTest.tip(writer.repository(), branch),
                            "the branch stays at the tip that was checked"),
                    () -> assertEquals(List.of(), writer.takenOut(), "so it is not out"),
                    () -> assertEquals(Optional.of(tip.name()), index.commitId(branch), "its readers go on with that tip"),
                    () -> assertFalse(index.isStale(), "and the index is current"),
                    () -> assertTrue(forMain.isOk(),
                            () -> "a caller that uses main alone fetches beside the fault: " + forMain.detail()),
                    () -> assertEquals(FAILED, forBranch.outcome(), "a caller that uses the branch ends at its fault"),
                    () -> assertTrue(String.valueOf(forBranch.detail()).startsWith(branch + ": "),
                            () -> "naming the branch: " + forBranch.detail()));
        }
    }

    @Test
    @DisplayName("GDR-STORE-26: a branch whose fetch failed before the clone ever held it is told as out")
    void branchNeverFetchedIsTold(@Remote LocalRemote remote) throws Exception {
        var repository = remote.repository();
        var key = documentKey();
        var branch = StoreReferences.target(key);
        var main = BranchHoldTest.commit(repository, StoreReferences.MAIN, null, document(key));
        ObjectId unparsable;
        try (RevWalk walk = new RevWalk(repository)) {
            unparsable = MalformedObjects.parentLikeLineCommit(repository, walk.parseCommit(main).getTree());
        }

        try (var writer = value(open(remote, temp.resolve(word() + ".git"),
                     new UnparsableBranchRemote(branch, unparsable)));
             var index = value(StoreIndex.open(writer, contributors(key)))) {
            var forMain = writer.fetchFor(StoreReferences.MAIN::equals);
            var forBranch = writer.fetchFor(branch::equals);

            assertAll(
                    () -> assertEquals(List.of(branch), writer.takenOut(), "the branch the remote holds is told"),
                    () -> assertNull(BranchHoldTest.tip(writer.repository(), branch), "the clone does not hold it"),
                    () -> assertEquals(Optional.of(main.name()), index.commitId(StoreReferences.MAIN), "main is read"),
                    () -> assertTrue(index.isStale(), "but the index is stale, since it reads the working branch too"),
                    () -> assertTrue(forMain.isOk(), () -> "a caller that uses main alone fetches: " + forMain.detail()),
                    () -> assertEquals(FAILED, forBranch.outcome(), "a caller that uses the branch ends at its fault"),
                    () -> assertTrue(String.valueOf(forBranch.detail()).startsWith(branch + ": fetch: "),
                            () -> "naming the branch and its fetch: " + forBranch.detail()));
        }
    }

    /**
     * The clone holds no reference of a branch whose first fetch failed, so an open that fetches nothing does not
     * visit it. Without keeping what an earlier hold told, the second open forgets the branch, and an index opened
     * then is current without it.
     */
    @Test
    @DisplayName("GDR-STORE-26: a branch that was never fetched stays told when another writer of the clone opens")
    void branchNeverFetchedStaysToldAfterAnotherOpen(@Remote LocalRemote remote) throws Exception {
        var repository = remote.repository();
        var key = documentKey();
        var branch = StoreReferences.target(key);
        var main = BranchHoldTest.commit(repository, StoreReferences.MAIN, null, document(key));
        ObjectId unparsable;
        try (RevWalk walk = new RevWalk(repository)) {
            unparsable = MalformedObjects.parentLikeLineCommit(repository, walk.parseCommit(main).getTree());
        }
        var gitDir = temp.resolve(word() + ".git");

        try (var first = value(open(remote, gitDir, new UnparsableBranchRemote(branch, unparsable)));
             var second = value(open(remote, gitDir, new UnparsableBranchRemote(branch, unparsable)));
             var index = value(StoreIndex.open(second, contributors(key)))) {
            assertAll(
                    () -> assertEquals(List.of(branch), first.takenOut(), "the first writer tells the branch"),
                    () -> assertEquals(List.of(branch), second.takenOut(), "and so does the one opened after it"),
                    () -> assertTrue(index.isStale(), "whose index is stale, since it reads the working branch too"));
        }
    }

    /**
     * A fetch for named branches asks its caller only at a fault, after it moved the other branches. Without the
     * emission that is closed however the fetch ends, a predicate that throws left those moves with no index and no
     * listener.
     */
    @Test
    @DisplayName("GDR-STORE-10: what a fetch moved reaches index and listener also when the predicate of its caller"
            + " throws")
    void movesOfAFetchAreEmittedWhenThePredicateThrows(@Remote LocalRemote remote) throws Exception {
        var key = documentKey();
        var branch = StoreReferences.target(key);
        var fetchedBranch = StoreReferences.FETCHED_HEADS + branch.substring(StoreReferences.HEADS.length());
        var main = BranchHoldTest.commit(remote.repository(), StoreReferences.MAIN, null, document(key));
        BranchHoldTest.commit(remote.repository(), branch, null, document(key), main);
        var gitDir = temp.resolve(word() + ".git");
        var failure = new IllegalStateException(word());
        List<String> delivered = new CopyOnWriteArrayList<>();

        try (var writer = value(open(remote, gitDir));
             var index = value(StoreIndex.open(writer, contributors(key)));
             var _ = writer.subscribe(StoreReferences.MAIN, (moved, commitId) -> delivered.add(commitId))) {
            damage(gitDir, fetchedBranch);
            var next = BranchHoldTest.commit(remote.repository(), StoreReferences.MAIN, null, document(key), main);

            var thrown = assertThrows(IllegalStateException.class, () -> writer.fetchFor(_ -> {
                throw failure;
            }));

            assertAll(
                    () -> assertSame(failure, thrown, "the exception of the predicate propagates"),
                    () -> assertEquals(Optional.of(next.name()), index.commitId(StoreReferences.MAIN),
                            "the index reads the commit the fetch moved main to"),
                    () -> assertFalse(index.isStale(), "and is current"),
                    () -> assertEquals(List.of(next.name()), List.copyOf(delivered), "and the listener is handed it"));
        }
    }
}
