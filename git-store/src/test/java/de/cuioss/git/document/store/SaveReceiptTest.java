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
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.Period;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.core.RemotePolicy;
import de.cuioss.git.document.store.DocumentCollection.Kind;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.eclipse.jgit.dircache.DirCache;
import org.eclipse.jgit.dircache.DirCacheBuilder;
import org.eclipse.jgit.dircache.DirCacheEntry;
import org.eclipse.jgit.lib.CommitBuilder;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.RefUpdate;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The receipt of a save or a finalize (GDR-STORE-10) against a {@code git-testing} local remote: a save and a finalize
 * whose emission throws, through a listener or an index contributor, leave the commit id or the {@link Version} they
 * wrote in the caller's receipt, two concurrent saves of one key on two threads each hold their own commit, and the
 * receipt's own contract: empty at first, a full commit id only, a version recording its commit as well.
 * <p>
 * Names, ids, pseudonyms, paths and contents are generated; the reference layout is the specified vocabulary.
 */
@EnableGeneratorController
@DisplayName("SaveReceipt (GDR-STORE-10)")
class SaveReceiptTest {

    /** The fixed attestation of every save and finalize. */
    private static final Attestation ATTESTATION = Attestation.empty();

    /** The deadline of every wait for another thread. */
    private static final long WAIT_SECONDS = 30;

    @TempDir
    Path temp;

    /** The person directory of the writers, which knows the pseudonym of every caller the test creates. */
    private final TestPersonDirectory persons = new TestPersonDirectory();

    private static String word() {
        return Generators.strings("abcdefghijklmnopqrstuvwxyz", 12, 20).next();
    }

    private static String content() {
        return Generators.letterStrings(24, 40).next();
    }

    private static <V> V value(StoreResult<V> result) {
        assertTrue(result.isOk(), () -> "accepted: " + result.detail());
        return Objects.requireNonNull(result.value(), "a success carries its value");
    }

    private static StoreConfiguration configuration() {
        Map<String, Object> tree = new LinkedHashMap<>();
        tree.put("save", Map.of("max-attempts", 5));
        tree.put("drafts", Map.of("expiry", Period.ofDays(Generators.integers(1, 90).next()).toString()));
        tree.put("fetch", Map.of("interval", Duration.ofMinutes(Generators.integers(1, 60).next()).toString()));
        tree.put("signing", Map.of("key", word()));
        return value(StoreConfiguration.from(tree, RemotePolicy.localOnly()));
    }

    /** Writes a commit holding exactly the files onto a reference, forcing the reference. */
    private static ObjectId commit(Repository repository, String ref, Map<String, String> files,
            ObjectId... parents) {
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            DirCache index = DirCache.newInCore();
            DirCacheBuilder builder = index.builder();
            for (Map.Entry<String, String> file : files.entrySet()) {
                var entry = new DirCacheEntry(file.getKey());
                entry.setFileMode(FileMode.REGULAR_FILE);
                entry.setObjectId(
                        inserter.insert(Constants.OBJ_BLOB, file.getValue().getBytes(StandardCharsets.UTF_8)));
                builder.add(entry);
            }
            builder.finish();
            var commit = new CommitBuilder();
            var ident = new PersonIdent(word(), "");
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
            assertTrue(result == RefUpdate.Result.NEW || result == RefUpdate.Result.FORCED,
                    () -> "the fixture reference is written: " + result);
            return id;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static ObjectId tip(Repository repository, String ref) {
        try {
            return Objects.requireNonNull(repository.exactRef(ref), ref).getObjectId();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The remote of every test: {@code main} with one file, and a working branch of one document forked from it. */
    private record Layout(DocumentKey key, Map<String, String> workingTree) {

        String working() {
            return StoreReferences.target(key);
        }

        /** A file of the document, {@code <collection>/<id>.<suffix>}. */
        String file(String suffix) {
            return key.collection().name() + "/" + key.id() + "." + suffix;
        }
    }

    private static Layout layout(Repository remote) {
        var collection = value(DocumentCollection.of("c" + word(), Kind.PER_DOCUMENT));
        var key = value(DocumentKey.of(collection, Ulid.next()));
        Map<String, String> main = new TreeMap<>(Map.of(word() + ".txt", content()));
        var mainTip = commit(remote, StoreReferences.MAIN, main);
        Map<String, String> workingTree = new TreeMap<>(main);
        workingTree.put(collection.name() + "/" + key.id() + ".json", content());
        commit(remote, StoreReferences.target(key), workingTree, mainTip);
        return new Layout(key, workingTree);
    }

    private StoreWriter open(LocalRemote remote) {
        return open(remote, new ScriptedRepositoryOperations());
    }

    private StoreWriter open(LocalRemote remote, ScriptedRepositoryOperations operations) {
        var storeRepository = new StoreRepository(word(), remote.uri().toString(), word(), null);
        var user = new TechnicalUser(word(), null, new UsernamePasswordCredentialsProvider(word(), word()));
        var now = Instant.ofEpochSecond(Generators.integers(1_000_000_000, 2_000_000_000).next());
        return value(StoreWriter.open(storeRepository, temp.resolve(word() + ".git"), user, configuration(), List.of(),
                new StoreProviders(TestKeys.ed25519().source(), persons, null), operations,
                Clock.fixed(now, ZoneOffset.UTC)));
    }

    /** Writes a draft of one file of the document for a new caller and returns the caller. */
    private Caller draft(StoreWriter writer, DocumentKey key, String path) {
        var caller = persons.caller(word());
        value(writer.draft(caller, key, List.of(new GitTreeEdit.Put(path, content().getBytes(StandardCharsets.UTF_8))),
                word()));
        return caller;
    }

    @Test
    @DisplayName("GDR-STORE-10: a fresh receipt holds nothing; a commit id must be full; a version also records its commit")
    void contract() {
        var receipt = new SaveReceipt();
        var empty = receipt.toString();
        var collection = value(DocumentCollection.of("c" + word(), Kind.PER_DOCUMENT));
        var key = value(DocumentKey.of(collection, Ulid.next()));
        var commitId = ObjectId.fromRaw(new byte[]{1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19,
                20}).name();
        var version = new Version(StoreReferences.version(key, 1), commitId, 1, false);
        var abbreviated = commitId.substring(1);

        var before = List.of(receipt.key(), receipt.commitId(), receipt.version());
        receipt.recordKey(key);
        receipt.recordVersion(version);

        assertAll(
                () -> assertEquals(List.of(Optional.empty(), Optional.empty(), Optional.empty()), before,
                        "a fresh receipt holds nothing"),
                () -> assertEquals("SaveReceipt[key=none, commitId=none, version=none]", empty, "rendered empty"),
                () -> assertEquals(Optional.of(key), receipt.key(), "the key"),
                () -> assertEquals(Optional.of(version), receipt.version(), "the version"),
                () -> assertEquals(Optional.of(commitId), receipt.commitId(), "the commit of the version"),
                () -> assertThrows(IllegalArgumentException.class, () -> receipt.recordCommit(abbreviated),
                        "an abbreviated id is refused"),
                () -> assertThrows(NullPointerException.class, () -> receipt.recordKey(null), "no key"));
    }

    @Test
    @DisplayName("GDR-STORE-10: a save whose listener throws leaves the pushed commit in the receipt")
    void saveWithThrowingListener(@Remote LocalRemote remote) {
        var layout = layout(remote.repository());
        var thrown = new IllegalStateException(content());
        CommitListener throwing = (branch, commitId) -> {
            throw thrown;
        };

        try (var writer = open(remote); var subscription = writer.subscribe(layout.working(), throwing)) {
            var caller = draft(writer, layout.key(), layout.file("json"));
            var receipt = new SaveReceipt();
            var key = layout.key();
            Map<String, String> expected = Map.of();
            var message = word();

            var failure = assertThrows(IllegalStateException.class,
                    () -> writer.save(caller, ATTESTATION, key, expected, message, receipt),
                    "the exception of the listener replaces the result");

            assertAll(
                    () -> assertSame(thrown, failure, "the exception passes unchanged"),
                    () -> assertEquals(Optional.of(tip(remote.repository(), layout.working()).name()),
                            receipt.commitId(), "the receipt holds the pushed commit"),
                    () -> assertEquals(Optional.of(layout.key()), receipt.key(), "and the key of the save"),
                    () -> assertEquals(Optional.empty(), receipt.version(), "a save writes no version"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-10: a save whose index contributor throws leaves the pushed commit in the receipt")
    void saveWithThrowingContributor(@Remote LocalRemote remote) {
        var layout = layout(remote.repository());
        var thrown = new IllegalStateException(content());
        var failing = new AtomicBoolean();
        IndexContributor<String> contributor = document -> {
            if (failing.get()) {
                throw thrown;
            }
            return document.key().id();
        };

        try (var writer = open(remote);
             var index = value(StoreIndex.open(writer, Map.of(layout.key().collection(), contributor)))) {
            var caller = draft(writer, layout.key(), layout.file("json"));
            var receipt = new SaveReceipt();
            var key = layout.key();
            Map<String, String> expected = Map.of();
            var message = word();
            failing.set(true);

            var failure = assertThrows(IllegalStateException.class,
                    () -> writer.save(caller, ATTESTATION, key, expected, message, receipt),
                    "the exception of the contributor replaces the result");

            assertAll(
                    () -> assertSame(thrown, failure, "the exception passes unchanged"),
                    () -> assertEquals(Optional.of(tip(remote.repository(), layout.working()).name()),
                            receipt.commitId(), "the receipt holds the pushed commit"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-10: a finalize whose listener throws leaves the version in the receipt")
    void finalizeWithThrowingListener(@Remote LocalRemote remote) {
        var layout = layout(remote.repository());
        var thrown = new IllegalStateException(content());
        CommitListener throwing = (branch, commitId) -> {
            throw thrown;
        };

        try (var writer = open(remote)) {
            var caller = persons.caller(word());
            var key = layout.key();
            try (var subscription = writer.subscribe(StoreReferences.MAIN, throwing)) {
                var receipt = new SaveReceipt();

                var failure = assertThrows(IllegalStateException.class,
                        () -> writer.finalizeVersion(caller, ATTESTATION, key, receipt),
                        "the exception of the listener replaces the result");

                var version = receipt.version().orElseThrow();
                assertAll(
                        () -> assertSame(thrown, failure, "the exception passes unchanged"),
                        () -> assertEquals(1, version.number(), "the first version"),
                        () -> assertEquals(tip(remote.repository(), StoreReferences.MAIN).name(), version.commitId(),
                                "the version commit is the tip of main"),
                        () -> assertEquals(tip(remote.repository(), StoreReferences.version(key, 1)).name(),
                                version.commitId(), "the version reference was pushed on it"),
                        () -> assertEquals(Optional.of(version.commitId()), receipt.commitId(),
                                "the receipt holds the version commit"),
                        () -> assertEquals(Optional.of(key), receipt.key(), "and the key of the finalize"));
            }
        }
    }

    @Test
    @DisplayName("GDR-STORE-10: a finalize whose index contributor throws leaves the version in the receipt")
    void finalizeWithThrowingContributor(@Remote LocalRemote remote) {
        var layout = layout(remote.repository());
        var thrown = new IllegalStateException(content());
        var failing = new AtomicBoolean();
        IndexContributor<String> contributor = document -> {
            if (failing.get()) {
                throw thrown;
            }
            return document.key().id();
        };

        try (var writer = open(remote);
             var index = value(StoreIndex.open(writer, Map.of(layout.key().collection(), contributor)))) {
            var caller = persons.caller(word());
            var key = layout.key();
            var receipt = new SaveReceipt();
            failing.set(true);

            var failure = assertThrows(IllegalStateException.class,
                    () -> writer.finalizeVersion(caller, ATTESTATION, key, receipt),
                    "the exception of the contributor replaces the result");

            assertAll(
                    () -> assertSame(thrown, failure, "the exception passes unchanged"),
                    () -> assertEquals(tip(remote.repository(), StoreReferences.MAIN).name(),
                            receipt.version().orElseThrow().commitId(), "the receipt holds the version"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-10: a receipt shared by several calls holds only what the last of them recorded")
    void sharedReceiptHoldsOnlyTheLastCall(@Remote LocalRemote remote) {
        var layout = layout(remote.repository());

        try (var writer = open(remote)) {
            var key = layout.key();
            var file = layout.file("json");
            var receipt = new SaveReceipt();
            var saver = draft(writer, key, file);
            var saved = assertInstanceOf(SaveResult.Saved.class,
                    writer.save(saver, ATTESTATION, key, Map.of(), word(), receipt), "the save").commitId();
            var version = value(writer.finalizeVersion(saver, ATTESTATION, key, saved, receipt));
            var afterFinalize = List.of(receipt.commitId(), receipt.version());
            var conflicting = draft(writer, key, file);
            Map<String, String> expectAbsent = Map.of(file, ObjectId.zeroId().name());

            var result = writer.save(conflicting, ATTESTATION, key, expectAbsent, word(), receipt);
            var afterConflict = List.of(receipt.key(), receipt.commitId(), receipt.version());
            assertThrows(NullPointerException.class,
                    () -> writer.save(conflicting, ATTESTATION, key, expectAbsent, null, receipt), "no message");
            var afterThrow = List.of(receipt.key(), receipt.commitId(), receipt.version());

            assertAll(
                    () -> assertEquals(List.of(Optional.of(version.commitId()), Optional.of(version)), afterFinalize,
                            "the finalize replaced the commit of the save with its version"),
                    () -> assertInstanceOf(SaveResult.Conflicting.class, result, "the further save conflicts"),
                    () -> assertEquals(List.of(Optional.of(key), Optional.empty(), Optional.empty()), afterConflict,
                            "the conflicting save leaves only its key, no commit or version of the finalize"),
                    () -> assertEquals(List.of(Optional.empty(), Optional.empty(), Optional.empty()), afterThrow,
                            "a save that throws on its arguments leaves the receipt empty"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-10: an INCOMPLETE finalize and its repeat that only pushes the reference record the version commit")
    void incompleteFinalizeRecordsTheVersionCommit(@Remote LocalRemote remote) {
        var layout = layout(remote.repository());
        var key = layout.key();
        var reference = StoreReferences.version(key, 1);
        var operations = new ScriptedRepositoryOperations().failPushTo(reference, GitOutcome.UNREACHABLE,
                GitOutcome.UNREACHABLE);

        try (var writer = open(remote, operations)) {
            var caller = persons.caller(word());
            var first = new SaveReceipt();
            var repeat = new SaveReceipt();

            var incomplete = writer.finalizeVersion(caller, ATTESTATION, key, first);
            var mainTip = tip(remote.repository(), StoreReferences.MAIN).name();
            int pushes = operations.pushes().size();
            var repeated = writer.finalizeVersion(caller, ATTESTATION, key, repeat);

            assertAll(
                    () -> assertEquals(StoreOutcome.INCOMPLETE, incomplete.outcome(), "the reference was not pushed"),
                    () -> assertEquals(Optional.of(mainTip), first.commitId(), "the version commit on main"),
                    () -> assertEquals(Optional.empty(), first.version(), "no version"),
                    () -> assertEquals(StoreOutcome.INCOMPLETE, repeated.outcome(), "the repeat failed again"),
                    () -> assertEquals(pushes + 1, operations.pushes().size(), "the repeat pushed only once"),
                    () -> assertEquals(reference, operations.pushes().getLast().remoteRef(),
                            "the push of the version reference"),
                    () -> assertEquals(mainTip, tip(remote.repository(), StoreReferences.MAIN).name(),
                            "the repeat merged nothing"),
                    () -> assertEquals(Optional.of(mainTip), repeat.commitId(),
                            "the repeat recorded the version commit it pushed the reference for"),
                    () -> assertEquals(Optional.empty(), repeat.version(), "no version"),
                    () -> assertEquals(Optional.of(key), repeat.key(), "the key"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-10: a repeat that finds the version commit on main records it also when its reference is not created")
    void repeatRecordsTheVersionCommitBeforeCreatingTheReference(@Remote LocalRemote remote) throws IOException {
        var layout = layout(remote.repository());
        var key = layout.key();
        var reference = StoreReferences.version(key, 1);
        var operations = new ScriptedRepositoryOperations().failPushTo(reference, GitOutcome.UNREACHABLE);

        try (var writer = open(remote, operations)) {
            var caller = persons.caller(word());
            var incomplete = writer.finalizeVersion(caller, ATTESTATION, key, new SaveReceipt());
            var mainTip = tip(remote.repository(), StoreReferences.MAIN).name();
            // the clone holds no local version reference, and a lock file keeps the repeat from creating it
            Repository clone = writer.repository();
            RefUpdate delete = clone.updateRef(reference);
            delete.setForceUpdate(true);
            var deleted = delete.delete();
            Path lock = clone.getDirectory().toPath().resolve(reference + ".lock");
            Files.createDirectories(lock.getParent());
            Files.createFile(lock);
            var receipt = new SaveReceipt();

            var locked = writer.finalizeVersion(caller, ATTESTATION, key, receipt);
            var afterLocked = List.of(receipt.commitId(), receipt.version());
            Files.delete(lock);
            var completed = writer.finalizeVersion(caller, ATTESTATION, key, receipt);

            assertAll(
                    () -> assertEquals(StoreOutcome.INCOMPLETE, incomplete.outcome(), "the reference was not pushed"),
                    () -> assertEquals(RefUpdate.Result.FORCED, deleted, "the local version reference was deleted"),
                    () -> assertEquals(new StoreResult.PassedOn(GitOutcome.REJECTED), locked.outcome(),
                            "the locked reference was not created"),
                    () -> assertEquals(List.of(Optional.of(mainTip), Optional.empty()), afterLocked,
                            "the repeat recorded the version commit it found on main, and no version"),
                    () -> assertTrue(completed.isOk(), () -> "the clean repeat completes: " + completed.detail()),
                    () -> assertEquals(mainTip, receipt.version().orElseThrow().commitId(),
                            "the clean repeat recorded the version"),
                    () -> assertEquals(Optional.of(mainTip), receipt.commitId(), "and its commit"),
                    () -> assertEquals(mainTip, tip(remote.repository(), reference).name(),
                            "the version reference was pushed on the version commit"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-10: two concurrent saves of one key on two threads each hold their own commit")
    void concurrentSavesHoldTheirOwnCommits(@Remote LocalRemote remote) throws Exception {
        var layout = layout(remote.repository());
        CommitListener throwing = (branch, commitId) -> {
            throw new IllegalStateException(commitId);
        };

        try (var writer = open(remote); var subscription = writer.subscribe(layout.working(), throwing)) {
            var first = draft(writer, layout.key(), layout.file("a.json"));
            var second = draft(writer, layout.key(), layout.file("b.json"));
            var firstReceipt = new SaveReceipt();
            var secondReceipt = new SaveReceipt();
            var start = new CountDownLatch(1);
            var firstSave = saving(writer, first, layout.key(), firstReceipt, start);
            var secondSave = saving(writer, second, layout.key(), secondReceipt, start);
            firstSave.start();
            secondSave.start();

            start.countDown();
            firstSave.join(TimeUnit.SECONDS.toMillis(WAIT_SECONDS));
            secondSave.join(TimeUnit.SECONDS.toMillis(WAIT_SECONDS));

            var tip = tip(remote.repository(), layout.working());
            Set<String> lastTwo = Set.of(tip.name(), parent(remote.repository(), tip).name());
            assertAll(
                    () -> assertFalse(firstSave.isAlive() || secondSave.isAlive(), "both saves ended in time"),
                    () -> assertTrue(firstReceipt.commitId().isPresent() && secondReceipt.commitId().isPresent(),
                            "each receipt holds a commit"),
                    () -> assertNotEquals(firstReceipt.commitId(), secondReceipt.commitId(),
                            "each its own commit"),
                    () -> assertEquals(lastTwo, Set.of(firstReceipt.commitId().orElseThrow(),
                            secondReceipt.commitId().orElseThrow()), "the two newest commits of the branch"));
        }
    }

    /** A daemon thread that waits for the start and saves the caller's draft with its own receipt. */
    private static Thread saving(StoreWriter writer, Caller caller, DocumentKey key, SaveReceipt receipt,
            CountDownLatch start) {
        var thread = new Thread(() -> {
            try {
                if (!start.await(WAIT_SECONDS, TimeUnit.SECONDS)) {
                    return;
                }
                writer.save(caller, ATTESTATION, key, Map.of(), word(), receipt);
            } catch (IllegalStateException e) {
                // the listener throws on whichever commits this thread delivers; the receipt holds the commit
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        thread.setDaemon(true);
        return thread;
    }

    private static ObjectId parent(Repository repository, ObjectId commit) {
        try (RevWalk walk = new RevWalk(repository)) {
            RevCommit parsed = walk.parseCommit(commit);
            return parsed.getParent(0).getId();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
