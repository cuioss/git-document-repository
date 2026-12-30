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
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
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
import java.util.ArrayList;
import java.util.Collections;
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
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.LogRecord;


import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.core.ReferenceListingException;
import de.cuioss.git.document.core.RemotePolicy;
import de.cuioss.git.document.store.DocumentCollection.Kind;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.MalformedObjects;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.TestLoggerFactory;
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
import org.eclipse.jgit.lib.RefUpdate;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Per-branch post-commit listeners against a {@code git-testing} local remote (GDR-STORE-10): the calls after a pushed
 * save and a finalize, an accepted save whose local branch cannot follow it, the oldest-first delivery of a fetch
 * that moved a branch by several commits, an unsubscribed branch, a throwing listener whose exception reaches the
 * caller of its trigger, delivers no commit twice and, thrown inside {@code subscribe}, leaves no subscription
 * registered, a listener that saves from within its call, a closed subscription, and no progress kept across writers.
 * With every log record captured down to trace, no path, content or pseudonym reaches a log record (GDR-NFR-3).
 * <p>
 * Names, ids, pseudonyms, paths and contents are generated, long enough to appear nowhere by chance; the reference
 * layout is the specified vocabulary and kept as literals.
 */
@EnableGeneratorController
@EnableTestLogger(rootLevel = TestLogLevel.TRACE)
@DisplayName("Post-commit listeners (GDR-STORE-10)")
class CommitListenerTest {

    /** The attempts of every save and finalize. */
    private static final int ATTEMPTS = 3;

    /** The deadline of every wait for another thread. */
    private static final long WAIT_SECONDS = 10;

    /**
     * The reference the dispatch tests write their later commits onto, outside {@code refs/heads/}, so a subscription
     * still starts at the branch tip the test set before; the dispatch reads the commits by the ids of its events. Its
     * held predicate is always false here, so it delivers whatever the branch reaches or not; a test that wants the
     * branch at those commits points it there ({@link #point}).
     */
    private static final String SCRATCH = "refs/scratch/commits";

    /** The fixed attestation of every save and finalize. */
    private static final Attestation ATTESTATION = Attestation.empty();

    @TempDir
    Path temp;

    /** The person directory of the writers, which knows the pseudonym of every caller the test creates. */
    private final TestPersonDirectory persons = new TestPersonDirectory();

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

    private static StoreConfiguration configuration() {
        Map<String, Object> tree = new LinkedHashMap<>();
        tree.put("save", Map.of("max-attempts", ATTEMPTS));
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

    /**
     * Points a branch at a commit written onto {@link #SCRATCH}, after the subscription started, as the operation whose
     * event the test emits would have, so the branch reaches the commit the dispatch delivers.
     */
    private static void point(Repository repository, String branch, ObjectId commit) {
        try {
            RefUpdate update = repository.updateRef(branch);
            update.setNewObjectId(commit);
            update.setForceUpdate(true);
            var result = update.update();
            assertTrue(result == RefUpdate.Result.FORCED || result == RefUpdate.Result.FAST_FORWARD,
                    () -> "the fixture branch is moved: " + result);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Every text a captured log record carries: message, parameters and the chain of its throwable. */
    private static List<String> logTexts() {
        List<String> texts = new ArrayList<>();
        for (LogRecord logRecord : List.copyOf(TestLoggerFactory.getTestHandler().getRecords())) {
            texts.add(String.valueOf(logRecord.getMessage()));
            Object[] parameters = logRecord.getParameters();
            if (parameters != null) {
                for (Object parameter : parameters) {
                    texts.add(String.valueOf(parameter));
                }
            }
            for (Throwable thrown = logRecord.getThrown(); thrown != null; thrown = thrown.getCause()) {
                texts.add(String.valueOf(thrown));
            }
        }
        return texts;
    }

    private static void assertNothingLeaks(List<String> secrets) {
        List<String> texts = logTexts();
        for (String secret : secrets) {
            assertTrue(texts.stream().noneMatch(text -> text.contains(secret)),
                    () -> "a log record carries a path, a content or a pseudonym");
        }
    }

    /** A listener that records the commits it is called with, in order. */
    private static final class Recording implements CommitListener {

        private final List<String> commits = Collections.synchronizedList(new ArrayList<>());
        private final List<String> branches = Collections.synchronizedList(new ArrayList<>());

        private final List<String> missed = Collections.synchronizedList(new ArrayList<>());

        @Override
        public void committed(String branch, String commitId) {
            branches.add(branch);
            commits.add(commitId);
        }

        @Override
        public void missed(String branch) {
            missed.add(branch);
        }

        List<String> missed() {
            synchronized (missed) {
                return List.copyOf(missed);
            }
        }

        List<String> commits() {
            synchronized (commits) {
                return List.copyOf(commits);
            }
        }
    }

    /** A signing key source that signs with a test key until {@link #fail} is called, and then throws. */
    private static final class FailingOnDemand implements SigningKeySource {

        private final SigningKeySource delegate = TestKeys.ed25519().source();
        private final IllegalStateException failure;
        private volatile boolean failing;

        FailingOnDemand(IllegalStateException failure) {
            this.failure = failure;
        }

        void fail() {
            failing = true;
        }

        @Override
        public String id() {
            return delegate.id();
        }

        @Override
        public StoreResult<byte[]> sign(String keyReference, byte[] data) {
            if (failing) {
                throw failure;
            }
            return delegate.sign(keyReference, data);
        }

        @Override
        public StoreResult<String> publicKey(String keyReference) {
            return delegate.publicKey(keyReference);
        }
    }

    /**
     * A signing key source that signs with a test key and, once a lock file is set, creates it on the next signature:
     * a save signs after its fetch and before its push, so the lock keeps the local branch from following the push.
     */
    private static final class LockingOnSign implements SigningKeySource {

        private final SigningKeySource delegate = TestKeys.ed25519().source();
        private volatile @Nullable Path lock;

        void lockOnNextSign(Path lockFile) {
            lock = lockFile;
        }

        @Override
        public String id() {
            return delegate.id();
        }

        @Override
        public StoreResult<byte[]> sign(String keyReference, byte[] data) {
            @Nullable Path lockFile = lock;
            if (lockFile != null) {
                lock = null;
                try {
                    Files.createDirectories(lockFile.getParent());
                    Files.createFile(lockFile);
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            }
            return delegate.sign(keyReference, data);
        }

        @Override
        public StoreResult<String> publicKey(String keyReference) {
            return delegate.publicKey(keyReference);
        }
    }

    private static void deleteBranch(Repository repository, String branch) throws IOException {
        RefUpdate update = repository.updateRef(branch);
        update.setForceUpdate(true);
        assertEquals(RefUpdate.Result.FORCED, update.delete(), "the fixture branch is deleted");
    }

    /** The remote of every test: {@code main} with one file, and a working branch of one document forked from it. */
    private record Layout(DocumentKey key, ObjectId mainTip, ObjectId workingTip, Map<String, String> workingTree) {

        String working() {
            return StoreReferences.target(key);
        }

        String file() {
            return key.collection().name() + "/" + key.id() + ".json";
        }
    }

    private static Layout layout(Repository remote) {
        var collection = value(DocumentCollection.of("c" + word(), Kind.PER_DOCUMENT));
        var key = value(DocumentKey.of(collection, Ulid.next()));
        Map<String, String> main = new TreeMap<>(Map.of(word() + ".txt", content()));
        var mainTip = commit(remote, StoreReferences.MAIN, main);
        Map<String, String> workingTree = new TreeMap<>(main);
        workingTree.put(collection.name() + "/" + key.id() + ".json", content());
        var workingTip = commit(remote, StoreReferences.target(key), workingTree, mainTip);
        return new Layout(key, mainTip, workingTip, workingTree);
    }

    private StoreWriter open(LocalRemote remote, Path gitDir) {
        return open(remote, gitDir, TestKeys.ed25519().source());
    }

    private StoreWriter open(LocalRemote remote, Path gitDir, SigningKeySource source) {
        var storeRepository = new StoreRepository(word(), remote.uri().toString(), word(), null);
        var user = new TechnicalUser(word(), null, new UsernamePasswordCredentialsProvider(word(), word()));
        var now = Instant.ofEpochSecond(Generators.integers(1_000_000_000, 2_000_000_000).next());
        return value(StoreWriter.open(storeRepository, gitDir, user, configuration(), List.of(),
                new StoreProviders(source, persons, null), new ScriptedRepositoryOperations(), Clock.fixed(now, ZoneOffset.UTC)));
    }

    private StoreWriter open(LocalRemote remote) {
        return open(remote, temp.resolve(word() + ".git"));
    }

    /** Writes a draft of one file of the document and saves it. */
    private SaveResult save(StoreWriter writer, Author author, DocumentKey key, String path, String text) {
        var caller = persons.caller(author);
        value(writer.draft(caller, key, List.of(new GitTreeEdit.Put(path, text.getBytes(StandardCharsets.UTF_8))),
                word()));
        return writer.save(caller, ATTESTATION, key, Map.of(), word());
    }

    private static String saved(SaveResult result) {
        return assertInstanceOf(SaveResult.Saved.class, result, () -> "saved: " + result).commitId();
    }

    @Test
    @DisplayName("GDR-STORE-10: a listener is called after a pushed save and after a finalize, oldest first")
    void calledAfterSaveAndFinalize(@Remote LocalRemote remote) {
        var layout = layout(remote.repository());
        var author = Author.of(pseudonym());
        var onWorking = new Recording();
        var onMain = new Recording();
        var text = content();

        try (var writer = open(remote); var _ = writer.subscribe(layout.working(), onWorking);
             var _ = writer.subscribe("main", onMain)) {
            var commit = saved(save(writer, author, layout.key(), layout.file(), text));
            var version = value(writer.finalizeVersion(persons.caller(author), ATTESTATION, layout.key()));

            List<String> mainCommits = onMain.commits();
            assertAll(
                    () -> assertEquals(List.of(commit), onWorking.commits(), "the save commit of the working branch"),
                    () -> assertEquals(List.of(layout.working()), onWorking.branches, "with the full branch name"),
                    () -> assertEquals(version.commitId(), mainCommits.getLast(),
                            "the version commit is the newest commit of main"),
                    () -> assertTrue(mainCommits.indexOf(commit) >= 0
                            && mainCommits.indexOf(commit) < mainCommits.indexOf(version.commitId()),
                            "the merged save commit comes before the version commit"),
                    () -> assertFalse(mainCommits.contains(layout.mainTip().name()),
                            "nothing older than the subscription"),
                    () -> assertNothingLeaks(List.of(author.pseudonym(), text, layout.file())));
        }
    }

    @Test
    @DisplayName("GDR-STORE-10: a subscription to a branch that does not exist yet is refused while the branches cannot be listed")
    void subscriptionWithoutAStartIsRefused(@Remote LocalRemote remote) throws Exception {
        var layout = layout(remote.repository());
        var listener = new Recording();
        String branch = StoreReferences.HEADS + word();

        try (var writer = open(remote)) {
            Path file = writer.repository().getDirectory().toPath().resolve(StoreReferences.HEADS + word());
            // an empty reference file, as a crash or a full disk leaves it: JGit lists it as no reference
            Files.writeString(file, "");
            var thrown = assertThrows(UncheckedIOException.class, () -> writer.subscribe(branch, listener));
            Files.delete(file);

            try (var _ = writer.subscribe(branch, listener)) {
                var commit = commit(remote.repository(), branch, layout.workingTree(), layout.workingTip());
                value(writer.fetch());

                assertAll(
                        () -> assertInstanceOf(ReferenceListingException.class, thrown.getCause(),
                                "the listing that failed is the cause"),
                        () -> assertEquals(List.of(commit.name()), listener.commits(),
                                "the new commit alone, once: the refused subscription is not registered and the"
                                        + " commits the clone held are not delivered"));
            }
        }
    }

    @Test
    @DisplayName("GDR-STORE-10: a subscription to a branch whose reference file is no reference is refused")
    void subscriptionToADamagedBranchIsRefused(@Remote LocalRemote remote) throws Exception {
        var listener = new Recording();
        String branch = StoreReferences.HEADS + word();

        try (var writer = open(remote)) {
            Path file = writer.repository().getDirectory().toPath().resolve(branch);
            // 41 bytes that are no object id: JGit 8.0.0 throws for the name and leaves it out of a listing
            Files.writeString(file, "z".repeat(40) + "\n");

            var thrown = assertThrows(UncheckedIOException.class, () -> writer.subscribe(branch, listener));

            assertInstanceOf(ReferenceListingException.class, thrown.getCause(),
                    "the listing that tells the damaged file is the cause");
        }
    }

    @Test
    @DisplayName("GDR-STORE-10: a fetch that moves a branch by several commits delivers them oldest first")
    void fetchDeliversOldestFirst(@Remote LocalRemote remote) {
        var layout = layout(remote.repository());
        var listener = new Recording();

        try (var writer = open(remote); var _ = writer.subscribe(layout.working(), listener)) {
            List<String> outside = new ArrayList<>();
            ObjectId parent = layout.workingTip();
            for (int i = 0; i < 3; i++) {
                Map<String, String> tree = new TreeMap<>(layout.workingTree());
                tree.put(layout.file(), content());
                parent = commit(remote.repository(), layout.working(), tree, parent);
                outside.add(parent.name());
            }

            var moved = value(writer.fetch());

            assertAll(
                    () -> assertEquals(List.of(layout.working()), moved, "the fetch moved the working branch"),
                    () -> assertEquals(outside, listener.commits(), "each new commit, oldest first"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-10: an accepted save whose local branch cannot follow it is delivered at the push, once")
    void acceptedSaveTheLocalBranchLagsBehindIsDeliveredAtThePush(@Remote LocalRemote remote) throws Exception {
        var layout = layout(remote.repository());
        var author = Author.of(pseudonym());
        var listener = new Recording();
        var source = new LockingOnSign();

        try (var writer = open(remote, temp.resolve(word() + ".git"), source);
             var _ = writer.subscribe(layout.working(), listener)) {
            Path lock = writer.repository().getDirectory().toPath().resolve(layout.working() + ".lock");
            source.lockOnNextSign(lock);
            var commit = saved(save(writer, author, layout.key(), layout.file(), content()));
            var localWhileLocked = writer.repository().exactRef(layout.working()).getObjectId();
            var deliveredAtThePush = listener.commits();
            Files.delete(lock);
            value(writer.fetch());

            assertAll(
                    () -> assertEquals(layout.workingTip(), localWhileLocked, "the local branch lags behind the save"),
                    () -> assertEquals(List.of(commit), deliveredAtThePush, "the saved commit at the push"),
                    () -> assertEquals(ObjectId.fromString(commit),
                            writer.repository().exactRef(layout.working()).getObjectId(),
                            "the fetch moves the local branch to the saved commit"),
                    () -> assertEquals(List.of(commit), listener.commits(), "the fetch delivers it no second time"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-10: the later commits of a move whose listener threw are delivered by the next delivery, also after a forced move")
    void laterCommitsOfAThrowingMoveStayQueued(@Remote LocalRemote remote) {
        var layout = layout(remote.repository());
        var thrown = new IllegalStateException(content());
        List<String> calls = Collections.synchronizedList(new ArrayList<>());

        try (var writer = open(remote)) {
            Map<String, String> first = new TreeMap<>(layout.workingTree());
            first.put(layout.file(), content());
            var throwingOn = commit(remote.repository(), layout.working(), first, layout.workingTip());
            CommitListener listener = (branch, commitId) -> {
                calls.add(commitId);
                if (commitId.equals(throwingOn.name())) {
                    throw thrown;
                }
            };
            try (var _ = writer.subscribe(layout.working(), listener)) {
                Map<String, String> second = new TreeMap<>(first);
                second.put(layout.file(), content());
                var unhanded = commit(remote.repository(), layout.working(), second, throwingOn);
                var failure = assertThrows(IllegalStateException.class, writer::fetch,
                        "the exception of the listener reaches the caller of the fetch");
                List<String> afterFailure = List.copyOf(calls);
                Map<String, String> forced = new TreeMap<>(first);
                forced.put(word() + ".txt", content());
                var replacing = commit(remote.repository(), layout.working(), forced, throwingOn);

                var moved = value(writer.fetch());

                assertAll(
                        () -> assertSame(thrown, failure, "the exception passes unchanged"),
                        () -> assertEquals(List.of(throwingOn.name()), afterFailure,
                                "the commit after the one that threw was not handed with the failing move"),
                        () -> assertEquals(List.of(layout.working()), moved, "the second fetch forced the branch"),
                        () -> assertEquals(List.of(throwingOn.name(), unhanded.name(), replacing.name()),
                                List.copyOf(calls),
                                "the queued commit, no longer on the branch, then the new one; none handed twice"));
            }
        }
    }

    @Test
    @DisplayName("GDR-STORE-10: an unsubscribed branch and a closed subscription are not called")
    void unsubscribedAndClosedAreNotCalled(@Remote LocalRemote remote) {
        var layout = layout(remote.repository());
        var author = Author.of(pseudonym());
        var onMain = new Recording();
        var closed = new Recording();

        try (var writer = open(remote); var _ = writer.subscribe(StoreReferences.MAIN, onMain)) {
            writer.subscribe(layout.working(), closed).close();

            saved(save(writer, author, layout.key(), layout.file(), content()));

            assertAll(
                    () -> assertEquals(List.of(), onMain.commits(), "main did not move"),
                    () -> assertEquals(List.of(), closed.commits(), "the closed subscription is not called"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-10: a throwing listener's exception reaches the caller of the save; the commit stays pushed")
    void throwingListenerPropagatesToTheSave(@Remote LocalRemote remote) throws Exception {
        var layout = layout(remote.repository());
        var author = Author.of(pseudonym());
        var secret = content();
        var thrown = new IllegalStateException(secret);
        var after = new Recording();
        CommitListener throwing = (branch, commitId) -> {
            throw thrown;
        };

        try (var writer = open(remote)) {
            var first = writer.subscribe(layout.working(), throwing);
            try (var _ = writer.subscribe(layout.working(), after)) {
                var key = layout.key();
                var file = layout.file();
                var text = content();
                var failure = assertThrows(IllegalStateException.class,
                        () -> save(writer, author, key, file, text),
                        "the exception of the listener reaches the caller of the save");
                ObjectId pushed = Objects.requireNonNull(remote.repository().exactRef(layout.working()),
                        "the working branch").getObjectId();
                List<String> beforeNext = after.commits();
                first.close();
                var next = saved(save(writer, author, layout.key(), layout.file(), content()));

                assertAll(
                        () -> assertSame(thrown, failure, "the exception passes unchanged"),
                        () -> assertNotEquals(layout.workingTip(), pushed, "the save commit is on the remote"),
                        () -> assertEquals(List.of(), beforeNext, "the next listener of that commit was not called"),
                        () -> assertEquals(List.of(pushed.name(), next), after.commits(),
                                "a second save of the writer succeeds and delivers both commits, oldest first"),
                        () -> assertNothingLeaks(List.of(secret, author.pseudonym(), layout.file())));
            }
        }
    }

    @Test
    @DisplayName("GDR-STORE-10: a throwing listener's exception reaches the caller of the fetch and the finalize")
    void throwingListenerPropagatesToTheFetchAndTheFinalize(@Remote LocalRemote remote) {
        var layout = layout(remote.repository());
        var author = Author.of(pseudonym());
        var thrown = new IllegalStateException(content());
        CommitListener throwing = (branch, commitId) -> {
            throw thrown;
        };

        try (var writer = open(remote)) {
            var commit = saved(save(writer, author, layout.key(), layout.file(), content()));
            Map<String, String> tree = new TreeMap<>(layout.workingTree());
            tree.put(layout.file(), content());
            commit(remote.repository(), layout.working(), tree, ObjectId.fromString(commit));
            var onWorking = writer.subscribe(layout.working(), throwing);
            var fetchFailure = assertThrows(IllegalStateException.class, writer::fetch, "the fetch propagates");
            onWorking.close();
            var onMain = writer.subscribe(StoreReferences.MAIN, throwing);
            var key = layout.key();
            var caller = persons.caller(author);
            var finalizeFailure = assertThrows(IllegalStateException.class,
                    () -> writer.finalizeVersion(caller, ATTESTATION, key), "the finalize propagates");
            onMain.close();
            var nothingMoved = value(writer.fetch());

            assertAll(
                    () -> assertSame(thrown, fetchFailure, "the fetch passes the exception unchanged"),
                    () -> assertSame(thrown, finalizeFailure, "the finalize passes the exception unchanged"),
                    () -> assertEquals(List.of(), nothingMoved,
                            "the clone kept what the fetch and the finalize moved, and the locks were finalized"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-10: a save ended by an exception of its step still delivers what the fetch of its attempt moved")
    void throwingStepStillDeliversWhatItsFetchMoved(@Remote LocalRemote remote) {
        var layout = layout(remote.repository());
        var author = Author.of(pseudonym());
        var thrown = new IllegalStateException(content());
        var onWorking = new Recording();

        try (var writer = open(remote); var _ = writer.subscribe(layout.working(), onWorking)) {
            value(writer.draft(persons.caller(author), layout.key(),
                    List.of(new GitTreeEdit.Put(layout.file(), content().getBytes(StandardCharsets.UTF_8))), word()));
            Map<String, String> tree = new TreeMap<>(layout.workingTree());
            tree.put(word() + ".txt", content());
            var moved = commit(remote.repository(), layout.working(), tree, layout.workingTip());
            var key = layout.key();
            var caller = persons.caller(author);
            Map<String, String> expectedBlobIds = Map.of();
            var message = word();
            SaveStep step = attempt -> {
                throw thrown;
            };

            var failure = assertThrows(IllegalStateException.class,
                    () -> writer.save(caller, ATTESTATION, key, expectedBlobIds, message, step),
                    "the exception of the step reaches the caller");
            var nothingMoved = value(writer.fetch());

            assertAll(
                    () -> assertSame(thrown, failure, "the exception passes unchanged"),
                    () -> assertEquals(0, failure.getSuppressed().length, "no observer threw"),
                    () -> assertEquals(List.of(moved.name()), onWorking.commits(),
                            "the commit the fetch of the attempt moved reached the listener"),
                    () -> assertEquals(List.of(), nothingMoved, "the clone kept what that fetch moved"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-10: a listener throwing on the moves of a save whose step threw is suppressed into the step's exception")
    void throwingListenerOnThrowingStepIsSuppressed(@Remote LocalRemote remote) {
        var layout = layout(remote.repository());
        var author = Author.of(pseudonym());
        var thrown = new IllegalStateException(content());
        var listenerFailure = new IllegalStateException(content());
        CommitListener throwing = (branch, commitId) -> {
            throw listenerFailure;
        };

        try (var writer = open(remote); var _ = writer.subscribe(layout.working(), throwing)) {
            value(writer.draft(persons.caller(author), layout.key(),
                    List.of(new GitTreeEdit.Put(layout.file(), content().getBytes(StandardCharsets.UTF_8))), word()));
            Map<String, String> tree = new TreeMap<>(layout.workingTree());
            tree.put(word() + ".txt", content());
            commit(remote.repository(), layout.working(), tree, layout.workingTip());
            var key = layout.key();
            var caller = persons.caller(author);
            Map<String, String> expectedBlobIds = Map.of();
            var message = word();
            SaveStep step = attempt -> {
                throw thrown;
            };

            var failure = assertThrows(IllegalStateException.class,
                    () -> writer.save(caller, ATTESTATION, key, expectedBlobIds, message, step),
                    "an exception reaches the caller");

            assertAll(
                    () -> assertSame(thrown, failure, "the exception of the step is the one that propagates"),
                    () -> assertEquals(List.of(listenerFailure), List.of(failure.getSuppressed()),
                            "the exception of the listener is kept as suppressed"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-10: a finalize ended by an exception of the signing key source still delivers what its fetch moved")
    void throwingSourceOnFinalizeStillDeliversWhatItsFetchMoved(@Remote LocalRemote remote) {
        var layout = layout(remote.repository());
        var author = Author.of(pseudonym());
        var thrown = new IllegalStateException(content());
        var source = new FailingOnDemand(thrown);
        var onMain = new Recording();

        try (var writer = open(remote, temp.resolve(word() + ".git"), source)) {
            saved(save(writer, author, layout.key(), layout.file(), content()));
            Map<String, String> mainTree = new TreeMap<>(Map.of(word() + ".txt", content()));
            var moved = commit(remote.repository(), StoreReferences.MAIN, mainTree, layout.mainTip());
            source.fail();
            try (var _ = writer.subscribe(StoreReferences.MAIN, onMain)) {
                var key = layout.key();
                var caller = persons.caller(author);
                var failure = assertThrows(IllegalStateException.class,
                        () -> writer.finalizeVersion(caller, ATTESTATION, key),
                        "the exception of the signing key source reaches the caller");
                var nothingMoved = value(writer.fetch());

                assertAll(
                        () -> assertSame(thrown, failure, "the exception passes unchanged"),
                        () -> assertEquals(List.of(moved.name()), onMain.commits(),
                                "the commit of main the fetch of the finalize moved reached the listener"),
                        () -> assertEquals(List.of(), nothingMoved, "the clone kept what that fetch moved"));
            }
        }
    }

    @Test
    @DisplayName("GDR-STORE-10: a listener that saves from within its call gets its own commit after it returned")
    void listenerThatSaves(@Remote LocalRemote remote) {
        var layout = layout(remote.repository());
        var author = Author.of(pseudonym());
        List<String> calls = Collections.synchronizedList(new ArrayList<>());
        List<SaveResult> inner = Collections.synchronizedList(new ArrayList<>());

        try (var writer = open(remote)) {
            CommitListener saving = (branch, commitId) -> {
                calls.add("start " + commitId);
                if (inner.isEmpty()) {
                    inner.add(save(writer, author, layout.key(), layout.file(), content()));
                }
                calls.add("end " + commitId);
            };
            try (var _ = writer.subscribe(layout.working(), saving)) {
                var outer = saved(save(writer, author, layout.key(), layout.file(), content()));

                var innerCommit = saved(inner.getFirst());
                assertEquals(List.of("start " + outer, "end " + outer, "start " + innerCommit, "end " + innerCommit),
                        List.copyOf(calls), "the inner save is delivered after the call that made it returned");
            }
        }
    }

    /** The branch and the tree of a branch commit of the dispatch tests. */
    private static String branch() {
        return StoreReferences.MAIN.replace("main", "b" + word());
    }

    private static Map<String, String> files() {
        return Map.of(word(), content());
    }

    @Test
    @DisplayName("GDR-STORE-10: two moves of a new branch dispatched out of order deliver each commit once, oldest first")
    void outOfOrderMovesDeliverEveryCommitOnce(@Remote LocalRemote remote) {
        var repository = remote.repository();
        var mainTip = commit(repository, StoreReferences.MAIN, files());
        var branch = branch();
        var dispatch = new ListenerDispatch(word(), repository);
        var listener = new Recording();

        try (var _ = dispatch.subscribe(branch, listener)) {
            var first = commit(repository, branch, files(), mainTip);
            var second = commit(repository, branch, files(), first);

            dispatch.moved(List.of(new StoreEvents.Update(branch, first.name(), second.name())));
            dispatch.moved(List.of(new StoreEvents.Update(branch, null, first.name())));

            assertEquals(List.of(first.name(), second.name()), listener.commits(),
                    "both commits, oldest first, none twice, nothing of main");
        }
    }

    /**
     * A move onto a commit whose tree line is no object id: JGit 8.0.0 parses it with an unchecked exception, which
     * {@code RepositoryReader} converts into a {@code CorruptObjectException}, so the walk delivers nothing instead of
     * the exception reaching the caller of the operation.
     */
    @Test
    @DisplayName("GDR-STORE-10: a move onto a malformed commit delivers nothing and throws nothing")
    void malformedCommitDeliversNothing(@Remote LocalRemote remote) throws Exception {
        var repository = remote.repository();
        var mainTip = commit(repository, StoreReferences.MAIN, files());
        var branch = branch();
        var first = commit(repository, branch, files(), mainTip);
        var dispatch = new ListenerDispatch(word(), repository);
        var listener = new Recording();
        var malformed = MalformedObjects.invalidTreeIdCommit(repository);

        try (var _ = dispatch.subscribe(branch, listener)) {
            var updates = List.of(new StoreEvents.Update(branch, first.name(), malformed.name()));

            assertDoesNotThrow(() -> dispatch.moved(updates), "the walk throws nothing");

            assertEquals(List.of(), listener.commits(), "nothing is delivered");
        }
    }

    /** The file of a loose object of a repository. */
    private static Path objectFile(Repository repository, ObjectId id) {
        return repository.getDirectory().toPath().resolve("objects").resolve(id.name().substring(0, 2))
                .resolve(id.name().substring(2));
    }

    /**
     * Finding STORE-C-3: a walk that could not read the commits of a move, here while the object of the new commit is
     * missing from the clone, dropped the move, and the listener never saw the commit. Without the fix the assertions
     * "the listener is told once" and "the next operation delivers the commit" fail.
     */
    @Test
    @DisplayName("GDR-STORE-10: a move whose commits could not be read is told, logged and delivered by the next operation")
    void unreadMoveIsDeliveredByTheNextOperation(@Remote LocalRemote remote) throws Exception {
        var repository = remote.repository();
        var mainTip = commit(repository, StoreReferences.MAIN, files());
        var branch = branch();
        var first = commit(repository, branch, files(), mainTip);
        var alias = word();
        var dispatch = new ListenerDispatch(alias, repository);
        var listener = new Recording();
        var aside = temp.resolve(word());

        try (var _ = dispatch.subscribe(branch, listener)) {
            var second = commit(repository, branch, files(), first);
            var update = List.of(new StoreEvents.Update(branch, first.name(), second.name()));
            Files.move(objectFile(repository, second), aside);

            dispatch.moved(update);
            dispatch.moved(update);
            dispatch.unchanged();
            var whileUnread = listener.commits();
            var toldWhileUnread = listener.missed();
            Files.move(aside, objectFile(repository, second));
            dispatch.unchanged();
            dispatch.unchanged();

            assertAll(
                    () -> assertEquals(List.of(), whileUnread, "nothing is delivered while the commit cannot be read"),
                    () -> assertEquals(List.of(branch), toldWhileUnread, "the listener is told once that it may lag"),
                    () -> LogAsserts.assertSingleLogMessagePresent(TestLogLevel.WARN,
                            GitStoreLogMessages.WARN.LISTENER_COMMITS_UNREAD.format(alias)),
                    () -> assertEquals(List.of(second.name()), listener.commits(),
                            "the next operation delivers the commit, also one that moves nothing, once"),
                    () -> assertEquals(List.of(branch), listener.missed(), "and tells the listener nothing further"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-10: a move that stays unreadable holds back no later move of another line")
    void unreadMoveHoldsBackNoOtherLine(@Remote LocalRemote remote) throws Exception {
        var repository = remote.repository();
        var mainTip = commit(repository, StoreReferences.MAIN, files());
        var branch = branch();
        var first = commit(repository, branch, files(), mainTip);
        var dispatch = new ListenerDispatch(word(), repository);
        var listener = new Recording();

        try (var _ = dispatch.subscribe(branch, listener)) {
            var unreadable = commit(repository, SCRATCH, files(), first);
            Files.move(objectFile(repository, unreadable), temp.resolve(word()));
            var other = commit(repository, branch, files(), first);

            dispatch.moved(List.of(new StoreEvents.Update(branch, first.name(), unreadable.name())));
            dispatch.moved(List.of(new StoreEvents.Update(branch, unreadable.name(), other.name())));

            assertAll(
                    () -> assertEquals(List.of(other.name()), listener.commits(), "the readable line is delivered"),
                    () -> assertEquals(List.of(branch), listener.missed(), "and the listener was told once"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-10: the notice of an unread move precedes the commits of the moves behind it")
    void unreadMoveIsToldBeforeTheMovesBehindIt(@Remote LocalRemote remote) throws Exception {
        var repository = remote.repository();
        var mainTip = commit(repository, StoreReferences.MAIN, files());
        var branch = branch();
        var first = commit(repository, branch, files(), mainTip);
        var dispatch = new ListenerDispatch(word(), repository);
        List<String> calls = Collections.synchronizedList(new ArrayList<>());
        CommitListener listener = new CommitListener() {

            @Override
            public void committed(String moved, String commitId) {
                calls.add(commitId);
            }

            @Override
            public void missed(String moved) {
                calls.add("missed");
            }
        };

        try (var _ = dispatch.subscribe(branch, listener)) {
            var unreadable = commit(repository, SCRATCH, files(), first);
            Files.move(objectFile(repository, unreadable), temp.resolve(word()));
            var other = commit(repository, branch, files(), first);

            // one emission with both moves: one drain walks the unreadable one first
            dispatch.moved(List.of(new StoreEvents.Update(branch, first.name(), unreadable.name()),
                    new StoreEvents.Update(branch, unreadable.name(), other.name())));

            assertEquals(List.of("missed", other.name()), List.copyOf(calls),
                    "the listener is told first and then handed the commit of the readable move, so a state it"
                            + " derives ends current");
        }
    }

    @Test
    @DisplayName("GDR-STORE-10: an exception of the listener ends neither the notice nor the retry of an unread move")
    void listenerExceptionKeepsTheUnreadMoveForTheRetry(@Remote LocalRemote remote) throws Exception {
        var repository = remote.repository();
        var mainTip = commit(repository, StoreReferences.MAIN, files());
        var branch = branch();
        var first = commit(repository, branch, files(), mainTip);
        var dispatch = new ListenerDispatch(word(), repository);
        var failure = new IllegalStateException(word());
        var throwing = new AtomicBoolean(true);
        List<String> commits = Collections.synchronizedList(new ArrayList<>());
        List<String> missed = Collections.synchronizedList(new ArrayList<>());
        var aside = temp.resolve(word());
        CommitListener listener = new CommitListener() {

            @Override
            public void committed(String moved, String commitId) {
                if (throwing.get()) {
                    throw failure;
                }
                commits.add(commitId);
            }

            @Override
            public void missed(String moved) {
                missed.add(moved);
            }
        };

        try (var _ = dispatch.subscribe(branch, listener)) {
            var unreadable = commit(repository, SCRATCH, files(), first);
            Files.move(objectFile(repository, unreadable), aside);
            // a move of two commits: the exception at the first leaves the second queued, before the unread move
            var readable = commit(repository, branch, files(), commit(repository, branch, files(), first));
            var toReadable = List.of(new StoreEvents.Update(branch, unreadable.name(), readable.name()));
            dispatch.moved(List.of(new StoreEvents.Update(branch, first.name(), unreadable.name())));

            // the listener throws for each readable commit: the second drain ends before it reaches the unread move
            var thrownAtTheMove = assertThrows(IllegalStateException.class, () -> dispatch.moved(toReadable));
            var thrownAtTheRetry = assertThrows(IllegalStateException.class, dispatch::unchanged);
            throwing.set(false);
            Files.move(aside, objectFile(repository, unreadable));
            dispatch.unchanged();

            assertAll(
                    () -> assertSame(failure, thrownAtTheMove, "the exception of the listener propagates"),
                    () -> assertSame(failure, thrownAtTheRetry, "also from the operation that moves nothing"),
                    () -> assertEquals(List.of(unreadable.name()), List.copyOf(commits),
                            "an operation that moves nothing still retries the unread move"),
                    () -> assertEquals(List.of(branch), List.copyOf(missed), "and the listener was told once"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-10: a listener whose notice of an unread move threw is told again")
    void noticeThatThrewIsRepeated(@Remote LocalRemote remote) throws Exception {
        var repository = remote.repository();
        var mainTip = commit(repository, StoreReferences.MAIN, files());
        var branch = branch();
        var first = commit(repository, branch, files(), mainTip);
        var dispatch = new ListenerDispatch(word(), repository);
        var failure = new IllegalStateException(word());
        var told = new AtomicInteger();
        CommitListener listener = new CommitListener() {

            @Override
            public void committed(String moved, String commitId) {
                // no commit is read in this test
            }

            @Override
            public void missed(String moved) {
                if (told.incrementAndGet() == 1) {
                    throw failure;
                }
            }
        };

        try (var _ = dispatch.subscribe(branch, listener)) {
            var unreadable = commit(repository, SCRATCH, files(), first);
            Files.move(objectFile(repository, unreadable), temp.resolve(word()));
            var update = List.of(new StoreEvents.Update(branch, first.name(), unreadable.name()));

            var thrown = assertThrows(IllegalStateException.class, () -> dispatch.moved(update));
            dispatch.unchanged();
            var afterTheSecond = told.get();
            dispatch.unchanged();

            assertAll(
                    () -> assertSame(failure, thrown, "the exception of the notice propagates"),
                    () -> assertEquals(2, afterTheSecond, "the next operation tells the listener again"),
                    () -> assertEquals(2, told.get(), "and a notice it took is not repeated"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-10: a branch that returned calls the listener with its tip, also one it read before")
    void returnedBranchRecallsTheListener(@Remote LocalRemote remote) {
        var repository = remote.repository();
        var mainTip = commit(repository, StoreReferences.MAIN, files());
        var branch = branch();
        var tip = commit(repository, branch, files(), mainTip);
        var dispatch = new ListenerDispatch(word(), repository);
        var listener = new Recording();

        try (var _ = dispatch.subscribe(branch, listener)) {
            var returned = List.of(new StoreEvents.Update(branch, tip.name(), tip.name(), true));
            // as an emission does: queued once every index was called, then delivered
            dispatch.queue(returned);
            dispatch.moved(returned);
            dispatch.moved(List.of(new StoreEvents.Update(branch, tip.name(), tip.name())));

            assertEquals(List.of(tip.name()), listener.commits(),
                    "the tip the subscription started at is handed over once, for the branch that returned");
        }
    }

    /**
     * Between the queuing of an emission and its delivery, the dispatch of another operation may deliver the queued
     * move. Marked once more at the delivery, the returned branch called the listener a second time with its tip.
     */
    @Test
    @DisplayName("GDR-STORE-10: a branch that returned calls the listener once, also when another operation delivers"
            + " the queued move first")
    void returnedBranchIsRecalledOnceWhenAnotherOperationDelivers(@Remote LocalRemote remote) {
        var repository = remote.repository();
        var mainTip = commit(repository, StoreReferences.MAIN, files());
        var branch = branch();
        var tip = commit(repository, branch, files(), mainTip);
        var dispatch = new ListenerDispatch(word(), repository);
        var listener = new Recording();

        try (var _ = dispatch.subscribe(branch, listener)) {
            var returned = List.of(new StoreEvents.Update(branch, tip.name(), tip.name(), true));
            dispatch.queue(returned);
            // the dispatch of an operation that moved another reference delivers what is queued
            dispatch.moved(List.of(new StoreEvents.Update(StoreReferences.MAIN, mainTip.name(), mainTip.name())));
            var afterTheOther = listener.commits();
            dispatch.moved(returned);

            assertAll(
                    () -> assertEquals(List.of(tip.name()), afterTheOther, "the other operation delivers the tip"),
                    () -> assertEquals(List.of(tip.name()), listener.commits(),
                            "and the delivery of the emission itself calls the listener no second time"));
        }
    }

    /**
     * The call for a returned branch belongs to the move it returned with. Kept as one mark of the subscription, the
     * walk of a move queued before it took the call, with a commit the listener had already, and the walk of the
     * returned tip then called nobody.
     */
    @Test
    @DisplayName("GDR-STORE-10: the call for a branch that returned is made with its tip, not with a move queued"
            + " before it")
    void returnedBranchIsRecalledWithItsTipBehindAnotherQueuedMove(@Remote LocalRemote remote) {
        var repository = remote.repository();
        var mainTip = commit(repository, StoreReferences.MAIN, files());
        var branch = branch();
        var tip = commit(repository, branch, files(), mainTip);
        var dispatch = new ListenerDispatch(word(), repository);
        var listener = new Recording();

        try (var _ = dispatch.subscribe(branch, listener)) {
            // a move to a commit the subscription has already, queued and not yet walked
            var earlier = List.of(new StoreEvents.Update(branch, tip.name(), mainTip.name()));
            var returned = List.of(new StoreEvents.Update(branch, tip.name(), tip.name(), true));
            dispatch.queue(earlier);
            dispatch.queue(returned);
            dispatch.moved(returned);

            assertEquals(List.of(tip.name()), listener.commits(),
                    "the listener is called once, with the tip the branch returned at");
        }
    }

    @Test
    @DisplayName("GDR-STORE-10: a notice that threw is repeated before the moves behind it are handed over")
    void noticeThatThrewComesBeforeTheMovesBehindIt(@Remote LocalRemote remote) throws Exception {
        var repository = remote.repository();
        var mainTip = commit(repository, StoreReferences.MAIN, files());
        var branch = branch();
        var first = commit(repository, branch, files(), mainTip);
        var dispatch = new ListenerDispatch(word(), repository);
        var failure = new IllegalStateException(word());
        List<String> calls = Collections.synchronizedList(new ArrayList<>());
        CommitListener listener = new CommitListener() {

            @Override
            public void committed(String moved, String commitId) {
                calls.add(commitId);
            }

            @Override
            public void missed(String moved) {
                calls.add("missed");
                if (calls.size() == 1) {
                    throw failure;
                }
            }
        };

        try (var _ = dispatch.subscribe(branch, listener)) {
            var unreadable = commit(repository, SCRATCH, files(), first);
            Files.move(objectFile(repository, unreadable), temp.resolve(word()));
            var other = commit(repository, branch, files(), first);
            var updates = List.of(new StoreEvents.Update(branch, first.name(), unreadable.name()),
                    new StoreEvents.Update(branch, unreadable.name(), other.name()));

            var thrown = assertThrows(IllegalStateException.class, () -> dispatch.moved(updates));
            dispatch.unchanged();

            assertAll(
                    () -> assertSame(failure, thrown, "the exception of the notice propagates"),
                    () -> assertEquals(List.of("missed", "missed", other.name()), List.copyOf(calls),
                            "the next operation repeats the notice first and then hands over the readable move"));
        }
    }

    /**
     * The notice stands for the moves that could not be read. Once they are read it has ended, also when the drain
     * that read them ended by an exception of the listener: kept beyond that, the next unreadable move was told to
     * nobody.
     */
    @Test
    @DisplayName("GDR-STORE-10: an unreadable move is told again after the one before it was read, also when the"
            + " listener threw since")
    void unreadMoveAfterARepairedOneIsToldAlthoughTheListenerThrew(@Remote LocalRemote remote) throws Exception {
        var repository = remote.repository();
        var mainTip = commit(repository, StoreReferences.MAIN, files());
        var branch = branch();
        var first = commit(repository, branch, files(), mainTip);
        var dispatch = new ListenerDispatch(word(), repository);
        var failure = new IllegalStateException(word());
        var throwsAt = new AtomicReference<@Nullable String>();
        List<String> calls = Collections.synchronizedList(new ArrayList<>());
        CommitListener listener = new CommitListener() {

            @Override
            public void committed(String moved, String commitId) {
                calls.add(commitId);
                if (commitId.equals(throwsAt.get())) {
                    throw failure;
                }
            }

            @Override
            public void missed(String moved) {
                calls.add("missed");
            }
        };

        try (var _ = dispatch.subscribe(branch, listener)) {
            var repaired = commit(repository, SCRATCH, files(), first);
            var aside = temp.resolve(word());
            Files.move(objectFile(repository, repaired), aside);
            dispatch.moved(List.of(new StoreEvents.Update(branch, first.name(), repaired.name())));
            Files.move(aside, objectFile(repository, repaired));
            var next = commit(repository, branch, files(), repaired);
            throwsAt.set(next.name());
            var readable = List.of(new StoreEvents.Update(branch, repaired.name(), next.name()));
            var thrown = assertThrows(IllegalStateException.class, () -> dispatch.moved(readable));
            var again = commit(repository, SCRATCH, files(), next);
            Files.move(objectFile(repository, again), temp.resolve(word()));
            dispatch.moved(List.of(new StoreEvents.Update(branch, next.name(), again.name())));

            assertAll(
                    () -> assertSame(failure, thrown, "the exception of the listener propagates"),
                    () -> assertEquals(List.of("missed", repaired.name(), next.name(), "missed"), List.copyOf(calls),
                            "the second unreadable move is told, after the first was read and handed over"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-10: an unreadable move is told again after the one before it was read, also when the"
            + " listener threw at that one")
    void unreadMoveIsToldAfterTheListenerThrewAtTheRepairedOne(@Remote LocalRemote remote) throws Exception {
        var repository = remote.repository();
        var mainTip = commit(repository, StoreReferences.MAIN, files());
        var branch = branch();
        var first = commit(repository, branch, files(), mainTip);
        var dispatch = new ListenerDispatch(word(), repository);
        var failure = new IllegalStateException(word());
        var throwsAt = new AtomicReference<@Nullable String>();
        List<String> calls = Collections.synchronizedList(new ArrayList<>());
        CommitListener listener = new CommitListener() {

            @Override
            public void committed(String moved, String commitId) {
                calls.add(commitId);
                if (commitId.equals(throwsAt.get())) {
                    throw failure;
                }
            }

            @Override
            public void missed(String moved) {
                calls.add("missed");
            }
        };

        try (var _ = dispatch.subscribe(branch, listener)) {
            var repaired = commit(repository, branch, files(), first);
            var aside = temp.resolve(word());
            Files.move(objectFile(repository, repaired), aside);
            dispatch.moved(List.of(new StoreEvents.Update(branch, first.name(), repaired.name())));
            Files.move(aside, objectFile(repository, repaired));
            throwsAt.set(repaired.name());
            // the next operation reads the move and hands it over; the listener throws at its only commit
            var thrown = assertThrows(IllegalStateException.class, dispatch::unchanged);
            var again = commit(repository, SCRATCH, files(), repaired);
            Files.move(objectFile(repository, again), temp.resolve(word()));
            dispatch.moved(List.of(new StoreEvents.Update(branch, repaired.name(), again.name())));

            assertAll(
                    () -> assertSame(failure, thrown, "the exception of the listener propagates"),
                    () -> assertEquals(List.of("missed", repaired.name(), "missed"), List.copyOf(calls),
                            "the second unreadable move is told, although the listener threw at the first"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-10: an unreadable move behind a repaired one is told in the same dispatch")
    void unreadMoveBehindARepairedOneIsToldInTheSameDispatch(@Remote LocalRemote remote) throws Exception {
        var repository = remote.repository();
        var mainTip = commit(repository, StoreReferences.MAIN, files());
        var branch = branch();
        var first = commit(repository, branch, files(), mainTip);
        var dispatch = new ListenerDispatch(word(), repository);
        List<String> calls = Collections.synchronizedList(new ArrayList<>());
        CommitListener listener = new CommitListener() {

            @Override
            public void committed(String moved, String commitId) {
                calls.add(commitId);
            }

            @Override
            public void missed(String moved) {
                calls.add("missed");
            }
        };

        try (var _ = dispatch.subscribe(branch, listener)) {
            var repaired = commit(repository, branch, files(), first);
            var aside = temp.resolve(word());
            Files.move(objectFile(repository, repaired), aside);
            dispatch.moved(List.of(new StoreEvents.Update(branch, first.name(), repaired.name())));
            Files.move(aside, objectFile(repository, repaired));
            var again = commit(repository, SCRATCH, files(), repaired);
            Files.move(objectFile(repository, again), temp.resolve(word()));
            // one dispatch walks the repaired move, queued again, and then the new one it cannot read
            dispatch.moved(List.of(new StoreEvents.Update(branch, repaired.name(), again.name())));

            assertEquals(List.of("missed", repaired.name(), "missed"), List.copyOf(calls),
                    "the notice ended with the repaired move, so the move behind it is told");
        }
    }

    @Test
    @DisplayName("GDR-STORE-10: a subscription whose notice keeps throwing holds back no other subscription")
    void noticeThatKeepsThrowingHoldsBackNoOtherSubscription(@Remote LocalRemote remote) throws Exception {
        var repository = remote.repository();
        var mainTip = commit(repository, StoreReferences.MAIN, files());
        var faulty = branch();
        var healthy = branch();
        var faultyStart = commit(repository, faulty, files(), mainTip);
        var healthyStart = commit(repository, healthy, files(), mainTip);
        var dispatch = new ListenerDispatch(word(), repository);
        var failure = new IllegalStateException(word());
        var recording = new Recording();
        CommitListener throwing = new CommitListener() {

            @Override
            public void committed(String moved, String commitId) {
                // no commit of this branch is read in this test
            }

            @Override
            public void missed(String moved) {
                throw failure;
            }
        };

        try (var _ = dispatch.subscribe(faulty, throwing); var _ = dispatch.subscribe(healthy, recording)) {
            var unreadable = commit(repository, faulty, files(), faultyStart);
            Files.move(objectFile(repository, unreadable), temp.resolve(word()));
            var next = commit(repository, healthy, files(), healthyStart);
            var later = commit(repository, healthy, files(), next);

            var first = List.of(new StoreEvents.Update(faulty, faultyStart.name(), unreadable.name()),
                    new StoreEvents.Update(healthy, healthyStart.name(), next.name()));
            var second = List.of(new StoreEvents.Update(healthy, next.name(), later.name()));

            assertThrows(IllegalStateException.class, () -> dispatch.moved(first));
            var afterTheFirst = recording.commits();
            assertThrows(IllegalStateException.class, () -> dispatch.moved(second));

            assertAll(
                    () -> assertEquals(List.of(), afterTheFirst,
                            "the control: the first dispatch ends at the notice before it reaches the other"),
                    () -> assertEquals(List.of(next.name(), later.name()), recording.commits(),
                            "the next dispatch hands the other subscription its commits before the notice throws"
                                    + " again"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-10: a new branch merged into main before its event still delivers its commit")
    void newBranchMergedBeforeItsEventDelivers(@Remote LocalRemote remote) {
        var repository = remote.repository();
        var mainTip = commit(repository, StoreReferences.MAIN, files());
        var branch = branch();
        var dispatch = new ListenerDispatch(word(), repository);
        var listener = new Recording();

        try (var _ = dispatch.subscribe(branch, listener)) {
            var saved = commit(repository, branch, files(), mainTip);
            commit(repository, StoreReferences.MAIN, files(), mainTip, saved);

            dispatch.moved(List.of(new StoreEvents.Update(branch, null, saved.name())));

            assertEquals(List.of(saved.name()), listener.commits(), "the saved commit, though main now holds it");
        }
    }

    @Test
    @DisplayName("GDR-STORE-10: a commit moved while the listener subscribes, after its start was read, is delivered")
    void subscriptionWindowDeliversTheCommit(@Remote LocalRemote remote) throws Exception {
        var repository = remote.repository();
        var branch = branch();
        var tip = commit(repository, branch, files());
        var dispatch = new ListenerDispatch(word(), repository);
        var listener = new Recording();
        ObjectId[] moved = new ObjectId[1];
        Thread[] trigger = new Thread[1];
        Thread.State[] waiting = new Thread.State[1];

        try (var _ = dispatch.subscribe(branch, listener, () -> {
                 moved[0] = commit(repository, branch, files(), tip);
                 trigger[0] = new Thread(() -> dispatch.moved(List.of(new StoreEvents.Update(branch, tip.name(),
                         moved[0].name()))));
                 trigger[0].start();
                 try {
                     ThreadStates.awaitParkedOrEnded(trigger[0], WAIT_SECONDS);
                 } catch (InterruptedException _) {
                     Thread.currentThread().interrupt();
                 }
                 waiting[0] = trigger[0].getState();
             })) {
            trigger[0].join(TimeUnit.SECONDS.toMillis(WAIT_SECONDS));

            assertAll(
                    () -> assertEquals(Thread.State.WAITING, waiting[0],
                            "the event reached the registered subscription and waited for its start"),
                    () -> assertFalse(trigger[0].isAlive(), "the trigger ended"),
                    () -> assertEquals(List.of(moved[0].name()), listener.commits(),
                            "the commit of the window is delivered, once"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-10: a throwing listener ends the dispatch; its commit counts as delivered, the rest follow")
    void throwingListenerEndsTheDispatch(@Remote LocalRemote remote) {
        var repository = remote.repository();
        var branch = branch();
        var tip = commit(repository, branch, files());
        var dispatch = new ListenerDispatch(word(), repository);
        var calls = new Recording();
        var after = new Recording();
        var secret = content();
        var thrown = new IllegalStateException(secret);
        boolean[] threw = new boolean[1];
        CommitListener failingOnce = (name, commitId) -> {
            calls.committed(name, commitId);
            if (!threw[0]) {
                threw[0] = true;
                throw thrown;
            }
        };

        try (var _ = dispatch.subscribe(branch, failingOnce); var _ = dispatch.subscribe(branch, after)) {
            var one = commit(repository, branch, files(), tip);
            var two = commit(repository, branch, files(), one);
            var firstMove = List.of(new StoreEvents.Update(branch, tip.name(), two.name()));

            var failure = assertThrows(IllegalStateException.class, () -> dispatch.moved(firstMove),
                    "the exception of the listener leaves the dispatch");
            List<String> callsAfterFailure = calls.commits();
            List<String> afterAfterFailure = after.commits();
            var three = commit(repository, branch, files(), two);
            dispatch.moved(List.of(new StoreEvents.Update(branch, two.name(), three.name())));

            assertAll(
                    () -> assertSame(thrown, failure, "unchanged"),
                    () -> assertEquals(List.of(one.name()), callsAfterFailure, "the move ended at the throwing call"),
                    () -> assertEquals(List.of(), afterAfterFailure, "the next listener was not called"),
                    () -> assertEquals(List.of(one.name(), two.name(), three.name()), calls.commits(),
                            "the commit it threw on counts as delivered, the later ones follow with the next move"),
                    () -> assertEquals(List.of(one.name(), two.name(), three.name()), after.commits(),
                            "the next listener gets every commit with the next move"),
                    () -> assertNothingLeaks(List.of(secret)));
        }
    }

    /**
     * A listener throws on the first commit of a move of three, so the move is put back; then the hold of the writer
     * holds the branch before the put-back id, the branch of the clone no longer reaching it (GDR-STORE-26). The next
     * dispatch must not hand the listener the later commits; once the branch reaches them again they follow, once each,
     * oldest first.
     */
    @Test
    @DisplayName("GDR-STORE-26: a move put back after a listener exception is not delivered while the hold holds its branch")
    void putBackMoveIsNotDeliveredWhileItsBranchIsHeld(@Remote LocalRemote remote) {
        var repository = remote.repository();
        var branch = branch();
        var tip = commit(repository, branch, files());
        var held = new AtomicBoolean();
        var dispatch = new ListenerDispatch(word(), repository, name -> held.get());
        var calls = new Recording();
        var thrown = new IllegalStateException(content());
        boolean[] threw = new boolean[1];
        CommitListener failingOnce = (name, commitId) -> {
            calls.committed(name, commitId);
            if (!threw[0]) {
                threw[0] = true;
                throw thrown;
            }
        };

        try (var _ = dispatch.subscribe(branch, failingOnce)) {
            var one = commit(repository, branch, files(), tip);
            var two = commit(repository, branch, files(), one);
            var three = commit(repository, branch, files(), two);
            var move = List.of(new StoreEvents.Update(branch, tip.name(), three.name()));
            var failure = assertThrows(IllegalStateException.class, () -> dispatch.moved(move),
                    "the exception of the listener leaves the dispatch");
            List<String> callsAfterFailure = calls.commits();

            // the hold takes the branch back before the put-back id
            held.set(true);
            point(repository, branch, tip);
            // a dispatch that moves no subscribed branch drains the queue
            dispatch.moved(List.of());
            List<String> callsWhileHeld = calls.commits();

            // a restoring move makes the branch reach the commits again
            point(repository, branch, three);
            dispatch.moved(move);

            assertAll(
                    () -> assertSame(thrown, failure, "unchanged"),
                    () -> assertEquals(List.of(one.name()), callsAfterFailure, "the move ended at the throwing call"),
                    () -> assertEquals(List.of(one.name()), callsWhileHeld,
                            "no commit the hold holds the branch before reaches the listener"),
                    () -> assertEquals(List.of(one.name(), two.name(), three.name()), calls.commits(),
                            "once the branch reaches them again, the later commits follow once each, oldest first"));
        }
    }

    /** A second document of the collection of the layout, whose working branch the remote does not hold yet. */
    private static DocumentKey otherDocument(Layout layout) {
        return value(DocumentKey.of(layout.key().collection(), Ulid.next()));
    }

    private static String file(DocumentKey key) {
        return key.collection().name() + "/" + key.id() + ".json";
    }

    /**
     * A listener of a second document saves that document again from within its first call, while a subscription of
     * the first document was skipped by a throwing listener: the dispatch of the save made within the call catches the
     * skipped subscription up, so it receives its commit before the calling listener returns.
     */
    @Test
    @DisplayName("GDR-STORE-10: a save made within a listener call catches up a skipped subscription")
    void saveWithinAListenerCallCatchesUpASkippedSubscription(@Remote LocalRemote remote) throws Exception {
        var layout = layout(remote.repository());
        var author = Author.of(pseudonym());
        var thrown = new IllegalStateException(content());
        var other = otherDocument(layout);
        List<String> events = Collections.synchronizedList(new ArrayList<>());
        List<SaveResult> inner = Collections.synchronizedList(new ArrayList<>());
        CommitListener throwing = (branch, commitId) -> {
            throw thrown;
        };
        CommitListener skipped = (branch, commitId) -> events.add("skipped " + commitId);

        try (var writer = open(remote)) {
            CommitListener saving = (branch, commitId) -> {
                events.add("start " + commitId);
                if (inner.isEmpty()) {
                    inner.add(save(writer, author, other, file(other), content()));
                }
                events.add("end " + commitId);
            };
            try (var _ = writer.subscribe(StoreReferences.target(other), saving);
                 var _ = writer.subscribe(layout.working(), throwing);
                 var _ = writer.subscribe(layout.working(), skipped)) {
                var key = layout.key();
                var file = layout.file();
                var text = content();
                assertThrows(IllegalStateException.class, () -> save(writer, author, key, file, text),
                        "the throwing listener ends the dispatch of the first save");
                var pushed = Objects.requireNonNull(remote.repository().exactRef(layout.working()),
                        "the working branch").getObjectId().name();
                List<String> beforeNext = List.copyOf(events);

                var outer = saved(save(writer, author, other, file(other), content()));

                var innerCommit = saved(inner.getFirst());
                assertAll(
                        () -> assertEquals(List.of(), beforeNext, "the second listener was skipped"),
                        () -> assertEquals(List.of("start " + outer, "skipped " + pushed, "end " + outer,
                                        "start " + innerCommit, "end " + innerCommit), List.copyOf(events),
                                "the skipped listener received its commit with the save made within the call"));
            }
        }
    }

    /**
     * As {@link #saveWithinAListenerCallCatchesUpASkippedSubscription}, but the skipped listener throws when it is
     * caught up: its exception leaves the save made within the call and, unhandled there, the call of the calling
     * listener and the outer save. The commit the calling listener was handed counts as delivered; the commit of the
     * save made within the call reaches it with a later operation.
     */
    @Test
    @DisplayName("GDR-STORE-10: an exception of a listener caught up within another listener's call leaves that call")
    void listenerCaughtUpWithinAnotherCallThrowsOutOfThatCall(@Remote LocalRemote remote) throws Exception {
        var layout = layout(remote.repository());
        var author = Author.of(pseudonym());
        var thrown = new IllegalStateException(content());
        var caughtUpFailure = new IllegalStateException(content());
        var other = otherDocument(layout);
        List<String> events = Collections.synchronizedList(new ArrayList<>());
        boolean[] saved = new boolean[1];
        boolean[] threw = new boolean[1];
        CommitListener throwing = (branch, commitId) -> {
            throw thrown;
        };
        CommitListener throwingOnce = (branch, commitId) -> {
            events.add("skipped " + commitId);
            if (!threw[0]) {
                threw[0] = true;
                throw caughtUpFailure;
            }
        };

        try (var writer = open(remote)) {
            CommitListener saving = (branch, commitId) -> {
                events.add("start " + commitId);
                if (!saved[0]) {
                    saved[0] = true;
                    save(writer, author, other, file(other), content());
                }
                events.add("end " + commitId);
            };
            try (var _ = writer.subscribe(StoreReferences.target(other), saving)) {
                var first = writer.subscribe(layout.working(), throwing);
                try (var _ = writer.subscribe(layout.working(), throwingOnce)) {
                    var key = layout.key();
                    var file = layout.file();
                    var text = content();
                    assertThrows(IllegalStateException.class, () -> save(writer, author, key, file, text),
                            "the throwing listener ends the dispatch of the first save");
                    var pushed = Objects.requireNonNull(remote.repository().exactRef(layout.working()),
                            "the working branch").getObjectId().name();
                    first.close();
                    var otherFile = file(other);
                    var otherText = content();

                    var failure = assertThrows(IllegalStateException.class,
                            () -> save(writer, author, other, otherFile, otherText),
                            "the exception of the caught-up listener reaches the caller of the outer save");
                    var innerCommit = Objects.requireNonNull(
                            remote.repository().exactRef(StoreReferences.target(other)), "the other working branch")
                            .getObjectId().name();
                    List<String> afterFailure = List.copyOf(events);
                    var outer = afterFailure.getFirst().substring("start ".length());

                    var moved = moveMainAndFetch(remote, writer, layout);

                    assertAll(
                            () -> assertSame(caughtUpFailure, failure, "the exception passes unchanged"),
                            () -> assertEquals(List.of("start " + outer, "skipped " + pushed), afterFailure,
                                    "the exception left the call of the calling listener before its end"),
                            () -> assertEquals(List.of(StoreReferences.MAIN), moved, "the next dispatch moved main"),
                            () -> assertEquals(List.of("start " + outer, "skipped " + pushed, "start " + innerCommit,
                                            "end " + innerCommit), List.copyOf(events),
                                    "the commit the calling listener was handed is not handed again; the commit of"
                                            + " the save made within its call follows with the next dispatch"));
                }
            }
        }
    }

    @Test
    @DisplayName("GDR-STORE-10: a listener that throws on a move queued while it subscribes leaves no subscription")
    void throwingListenerInSubscribeLeavesNoSubscription(@Remote LocalRemote remote) {
        var repository = remote.repository();
        var branch = branch();
        var tip = commit(repository, branch, files());
        var dispatch = new ListenerDispatch(word(), repository);
        var calls = new Recording();
        var thrown = new IllegalStateException(content());
        CommitListener throwing = (name, commitId) -> {
            calls.committed(name, commitId);
            throw thrown;
        };
        ObjectId[] moved = new ObjectId[1];
        // the event is emitted on the subscribing thread, which holds the lock: the move is queued and subscribe
        // drains it once the start is fixed
        Runnable moveWhileSubscribing = () -> {
            moved[0] = commit(repository, branch, files(), tip);
            dispatch.moved(List.of(new StoreEvents.Update(branch, tip.name(), moved[0].name())));
        };

        var failure = assertThrows(IllegalStateException.class,
                () -> dispatch.subscribe(branch, throwing, moveWhileSubscribing),
                "the exception of the listener leaves subscribe");
        List<String> callsInSubscribe = calls.commits();
        var later = commit(repository, branch, files(), moved[0]);
        dispatch.moved(List.of(new StoreEvents.Update(branch, moved[0].name(), later.name())));

        assertAll(
                () -> assertSame(thrown, failure, "unchanged"),
                () -> assertEquals(List.of(moved[0].name()), callsInSubscribe,
                        "the queued move reached the listener inside subscribe"),
                () -> assertEquals(List.of(moved[0].name()), calls.commits(),
                        "no subscription stays registered: a later move calls the listener no more"));
    }

    @Test
    @DisplayName("GDR-STORE-10: a listener that throws mid-move gets no commit of that move again with the next move")
    void throwingListenerMidMoveDeliversNothingTwice(@Remote LocalRemote remote) {
        var repository = remote.repository();
        var branch = branch();
        var tip = commit(repository, branch, files());
        var left = commit(repository, SCRATCH, files(), tip);
        var right = commit(repository, SCRATCH, files(), tip);
        var merge = commit(repository, SCRATCH, files(), left, right);
        var dispatch = new ListenerDispatch(word(), repository);
        var calls = new Recording();
        var thrown = new IllegalStateException(content());
        CommitListener failingOnSecond = (name, commitId) -> {
            calls.committed(name, commitId);
            if (calls.commits().size() == 2) {
                throw thrown;
            }
        };

        try (var _ = dispatch.subscribe(branch, failingOnSecond)) {
            point(repository, branch, merge);
            var mergeMove = List.of(new StoreEvents.Update(branch, tip.name(), merge.name()));
            var failure = assertThrows(IllegalStateException.class, () -> dispatch.moved(mergeMove),
                    "the exception of the listener leaves the dispatch");
            List<String> callsAfterFailure = calls.commits();
            var next = commit(repository, branch, files(), merge);
            dispatch.moved(List.of(new StoreEvents.Update(branch, merge.name(), next.name())));
            List<String> all = calls.commits();

            assertAll(
                    () -> assertSame(thrown, failure, "unchanged"),
                    () -> assertEquals(Set.of(left.name(), right.name()), Set.copyOf(callsAfterFailure),
                            "the two parents of the merge, the second one threw"),
                    () -> assertEquals(4, all.size(), () -> "every commit once: " + all),
                    () -> assertEquals(List.of(merge.name(), next.name()), all.subList(2, all.size()),
                            "the next move delivers the merge and the new commit only, no parent again"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-10: a VirtualMachineError of a listener propagates")
    void virtualMachineErrorOfListenerPropagates(@Remote LocalRemote remote) {
        var repository = remote.repository();
        var branch = branch();
        var tip = commit(repository, branch, files());
        var dispatch = new ListenerDispatch(word(), repository);
        CommitListener exhausted = (name, commitId) -> {
            throw new StackOverflowError();
        };

        try (var _ = dispatch.subscribe(branch, exhausted)) {
            var next = commit(repository, branch, files(), tip);
            var updates = List.of(new StoreEvents.Update(branch, tip.name(), next.name()));

            assertThrows(StackOverflowError.class, () -> dispatch.moved(updates), "the JVM error is not isolated");
        }
    }

    @Test
    @DisplayName("GDR-STORE-10: listeners that save onto each other's branch on two threads do not deadlock")
    void crossSubscriptionDeliveryDoesNotDeadlock(@Remote LocalRemote remote) throws Exception {
        var repository = remote.repository();
        var xBranch = branch();
        var yBranch = branch();
        var x0 = commit(repository, xBranch, files());
        var y0 = commit(repository, yBranch, files());
        var x1 = commit(repository, SCRATCH, files(), x0);
        var x2 = commit(repository, SCRATCH, files(), x1);
        var y1 = commit(repository, SCRATCH, files(), y0);
        var y2 = commit(repository, SCRATCH, files(), y1);
        var dispatch = new ListenerDispatch(word(), repository);
        var bothInside = new CountDownLatch(2);
        var xInside = new CountDownLatch(1);
        var yInside = new CountDownLatch(1);
        var onX = new Recording();
        var onY = new Recording();

        try (var _ = dispatch.subscribe(xBranch, crossing(onX, xInside, bothInside, dispatch,
                     new StoreEvents.Update(yBranch, y1.name(), y2.name())));
             var _ = dispatch.subscribe(yBranch, crossing(onY, yInside, bothInside, dispatch,
                     new StoreEvents.Update(xBranch, x1.name(), x2.name())))) {
            point(repository, xBranch, x2);
            point(repository, yBranch, y2);
            var first = new Thread(() -> dispatch.moved(List.of(new StoreEvents.Update(xBranch, x0.name(),
                    x1.name()))));
            var second = new Thread(() -> dispatch.moved(List.of(new StoreEvents.Update(yBranch, y0.name(),
                    y1.name()))));
            first.start();
            // the second trigger starts once the first holds x inside its call: its catch-up of x, which takes a free
            // subscription by tryLock, could otherwise call the listener of x on the second thread before the first
            // thread took the lock, and both triggers would wait in x while y is never called
            assertTrue(xInside.await(WAIT_SECONDS, TimeUnit.SECONDS), "the first trigger is inside the call of x");
            second.start();
            first.join(TimeUnit.SECONDS.toMillis(WAIT_SECONDS));
            second.join(TimeUnit.SECONDS.toMillis(WAIT_SECONDS));

            assertAll(
                    () -> assertFalse(first.isAlive(), "the first trigger ended"),
                    () -> assertFalse(second.isAlive(), "the second trigger ended"),
                    () -> assertEquals(List.of(x1.name(), x2.name()), onX.commits(), "every commit of x once"),
                    () -> assertEquals(List.of(y1.name(), y2.name()), onY.commits(), "every commit of y once"));
        }
    }

    /**
     * A listener that records its commits and, on its first call, signals that it is inside, waits until the other
     * listener is inside its call too, then moves the other branch, as a save onto it from within the call would.
     */
    private static CommitListener crossing(Recording recording, CountDownLatch inside, CountDownLatch bothInside,
            ListenerDispatch dispatch, StoreEvents.Update other) {
        boolean[] crossed = new boolean[1];
        return (branch, commitId) -> {
            recording.committed(branch, commitId);
            if (!crossed[0]) {
                crossed[0] = true;
                inside.countDown();
                bothInside.countDown();
                try {
                    assertTrue(bothInside.await(WAIT_SECONDS, TimeUnit.SECONDS), "both listeners are inside");
                } catch (InterruptedException _) {
                    Thread.currentThread().interrupt();
                }
                dispatch.moved(List.of(other));
            }
        };
    }

    /**
     * Two operations on two threads that both take the order of their turns before the first listener throws: the
     * second waits for the lock of that listener while the first is inside its call. Without the check of the order
     * once the lock is held, the second would call the throwing listener again and skip the other one a second time.
     */
    @Test
    @DisplayName("GDR-STORE-10: of two overlapping operations, the second hands a skipped listener its commits")
    void overlappingOperationsDelayAHealthyListenerByOneOperation(@Remote LocalRemote remote) throws Exception {
        var repository = remote.repository();
        var branch = branch();
        var tip = commit(repository, branch, files());
        var c1 = commit(repository, SCRATCH, files(), tip);
        var c2 = commit(repository, SCRATCH, files(), c1);
        var c3 = commit(repository, SCRATCH, files(), c2);
        var dispatch = new ListenerDispatch(word(), repository);
        var thrown = new IllegalStateException(content());
        var inside = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var throwingCalls = new Recording();
        CommitListener throwing = (name, commitId) -> {
            throwingCalls.committed(name, commitId);
            if (throwingCalls.commits().size() == 1) {
                inside.countDown();
                try {
                    assertTrue(release.await(WAIT_SECONDS, TimeUnit.SECONDS), "released");
                } catch (InterruptedException _) {
                    Thread.currentThread().interrupt();
                }
            }
            throw thrown;
        };
        var healthy = new Recording();
        List<IllegalStateException> failures = Collections.synchronizedList(new ArrayList<>());

        try (var _ = dispatch.subscribe(branch, throwing); var _ = dispatch.subscribe(branch, healthy)) {
            point(repository, branch, c3);
            var one = new Thread(() -> moveCatching(dispatch, branch, tip, c1, failures));
            one.start();
            assertTrue(inside.await(WAIT_SECONDS, TimeUnit.SECONDS), "the first operation is inside the throwing call");
            var two = new Thread(() -> moveCatching(dispatch, branch, c1, c2, failures));
            two.start();
            // the second operation took its order and waits for the lock of the throwing listener
            ThreadStates.awaitParkedOrEnded(two, WAIT_SECONDS);
            release.countDown();
            one.join(TimeUnit.SECONDS.toMillis(WAIT_SECONDS));
            two.join(TimeUnit.SECONDS.toMillis(WAIT_SECONDS));
            List<String> healthyAfterTwo = healthy.commits();
            List<String> throwingAfterTwo = throwingCalls.commits();
            var third = List.of(new StoreEvents.Update(branch, c2.name(), c3.name()));
            var thirdFailure = assertThrows(IllegalStateException.class, () -> dispatch.moved(third),
                    "the third operation calls the throwing listener again");

            assertAll(
                    () -> assertFalse(one.isAlive(), "the first operation ended"),
                    () -> assertFalse(two.isAlive(), "the second operation ended"),
                    () -> assertEquals(List.of(thrown), failures, "only the first operation met the exception"),
                    () -> assertEquals(List.of(c1.name(), c2.name()), healthyAfterTwo,
                            "the second operation handed the healthy listener both commits"),
                    () -> assertEquals(List.of(c1.name()), throwingAfterTwo,
                            "the second operation did not call the listener that had just thrown"),
                    () -> assertSame(thrown, thirdFailure, "unchanged"),
                    () -> assertEquals(List.of(c1.name(), c2.name()), throwingCalls.commits(),
                            "the throwing listener is not lost: the next operation hands it the commit it left"),
                    () -> assertEquals(List.of(c1.name(), c2.name(), c3.name()), healthy.commits(),
                            "the healthy listener received the third commit before the throwing one was called"));
        }
    }

    /**
     * A listener throws on one thread while a second operation waits for its lock, so the second operation defers it
     * behind a listener with a queued move whose lock a third operation holds inside its call. Once that third
     * operation drains its listener and lets go, it resumes the deferred one: the commit of the second operation reaches
     * the listener that threw without any later operation, once, after the one before it.
     */
    @Test
    @DisplayName("GDR-STORE-10: a listener deferred behind a busy one receives its commit once that one is drained")
    void deferredListenerIsResumedOnceTheListenerBeforeItIsDrained(@Remote LocalRemote remote) throws Exception {
        var repository = remote.repository();
        var xBranch = branch();
        var yBranch = branch();
        var x0 = commit(repository, xBranch, files());
        var y0 = commit(repository, yBranch, files());
        var x1 = commit(repository, SCRATCH, files(), x0);
        var x2 = commit(repository, SCRATCH, files(), x1);
        var y1 = commit(repository, SCRATCH, files(), y0);
        var y2 = commit(repository, SCRATCH, files(), y1);
        var dispatch = new ListenerDispatch(word(), repository);
        var thrown = new IllegalStateException(content());
        var yInside = new CountDownLatch(1);
        var yRelease = new CountDownLatch(1);
        var onY = new Recording();
        CommitListener throwingOnce = (name, commitId) -> {
            onY.committed(name, commitId);
            if (onY.commits().size() == 1) {
                awaitInside(yInside, yRelease);
                throw thrown;
            }
        };
        var xInside = new CountDownLatch(1);
        var xRelease = new CountDownLatch(1);
        var onX = new Recording();
        List<IllegalStateException> failures = Collections.synchronizedList(new ArrayList<>());

        // y is subscribed first, so of equal numbers its turn comes before the one of x
        try (var _ = dispatch.subscribe(yBranch, throwingOnce);
             var _ = dispatch.subscribe(xBranch, blockingOnce(onX, xInside, xRelease))) {
            point(repository, xBranch, x2);
            point(repository, yBranch, y2);
            var busy = new Thread(() -> dispatch.moved(List.of(new StoreEvents.Update(xBranch, x0.name(),
                    x1.name()))));
            busy.start();
            assertTrue(xInside.await(WAIT_SECONDS, TimeUnit.SECONDS), "the busy operation is inside the call of x");
            // a move of x queued while x is busy, as an emission of another operation queues it
            dispatch.queue(List.of(new StoreEvents.Update(xBranch, x1.name(), x2.name())));
            var throwing = new Thread(() -> moveCatching(dispatch, yBranch, y0, y1, failures));
            throwing.start();
            assertTrue(yInside.await(WAIT_SECONDS, TimeUnit.SECONDS), "the throwing operation is inside the call of y");
            var waiting = new Thread(() -> moveCatching(dispatch, yBranch, y1, y2, failures));
            waiting.start();
            // the waiting operation took its order, y before x, and waits for the lock of y
            ThreadStates.awaitParkedOrEnded(waiting, WAIT_SECONDS);
            yRelease.countDown();
            throwing.join(TimeUnit.SECONDS.toMillis(WAIT_SECONDS));
            waiting.join(TimeUnit.SECONDS.toMillis(WAIT_SECONDS));
            List<String> yWhileXBusy = onY.commits();
            xRelease.countDown();
            busy.join(TimeUnit.SECONDS.toMillis(WAIT_SECONDS));

            assertAll(
                    () -> assertFalse(throwing.isAlive(), "the throwing operation ended"),
                    () -> assertFalse(waiting.isAlive(), "the waiting operation ended"),
                    () -> assertFalse(busy.isAlive(), "the busy operation ended"),
                    () -> assertEquals(List.of(thrown), failures, "only the throwing operation met the exception"),
                    () -> assertEquals(List.of(y1.name()), yWhileXBusy,
                            "the waiting operation deferred y behind x, which had a queued move"),
                    () -> assertEquals(List.of(x1.name(), x2.name()), onX.commits(), "every commit of x once"),
                    () -> assertEquals(List.of(y1.name(), y2.name()), onY.commits(),
                            "once x was drained, its operation resumed y: every commit of y once, in order"));
        }
    }

    /**
     * A listener that recovered from an earlier exception keeps its turn while another listener with a queued move is
     * busy inside its call on another thread: the busy listener's lock was found taken, and no exception left a call
     * of the recovered one since the operation took its order, so it does not yield to the busy one.
     */
    @Test
    @DisplayName("GDR-STORE-10: a listener that threw before is not delayed by a busy listener with a queued move")
    void recoveredListenerIsNotDelayedByABusyListener(@Remote LocalRemote remote) throws Exception {
        var repository = remote.repository();
        var xBranch = branch();
        var yBranch = branch();
        var x0 = commit(repository, xBranch, files());
        var y0 = commit(repository, yBranch, files());
        var x1 = commit(repository, SCRATCH, files(), x0);
        var x2 = commit(repository, SCRATCH, files(), x1);
        var y1 = commit(repository, SCRATCH, files(), y0);
        var y2 = commit(repository, SCRATCH, files(), y1);
        var y3 = commit(repository, SCRATCH, files(), y2);
        var dispatch = new ListenerDispatch(word(), repository);
        var thrown = new IllegalStateException(content());
        var onY = new Recording();
        CommitListener throwingOnce = (name, commitId) -> {
            onY.committed(name, commitId);
            if (onY.commits().size() == 1) {
                throw thrown;
            }
        };
        var xInside = new CountDownLatch(1);
        var xRelease = new CountDownLatch(1);
        var onX = new Recording();

        try (var _ = dispatch.subscribe(xBranch, blockingOnce(onX, xInside, xRelease));
             var _ = dispatch.subscribe(yBranch, throwingOnce)) {
            point(repository, xBranch, x2);
            point(repository, yBranch, y3);
            List<StoreEvents.Update> yFirstMove = List.of(new StoreEvents.Update(yBranch, y0.name(), y1.name()));
            var failure = assertThrows(IllegalStateException.class, () -> dispatch.moved(yFirstMove),
                    "the listener of y throws once");
            var busy = new Thread(() -> dispatch.moved(List.of(new StoreEvents.Update(xBranch, x0.name(),
                    x1.name()))));
            busy.start();
            assertTrue(xInside.await(WAIT_SECONDS, TimeUnit.SECONDS), "the busy operation is inside the call of x");
            dispatch.queue(List.of(new StoreEvents.Update(xBranch, x1.name(), x2.name())));
            dispatch.moved(List.of(new StoreEvents.Update(yBranch, y1.name(), y2.name())));
            dispatch.moved(List.of(new StoreEvents.Update(yBranch, y2.name(), y3.name())));
            List<String> yWhileXBusy = onY.commits();
            xRelease.countDown();
            busy.join(TimeUnit.SECONDS.toMillis(WAIT_SECONDS));

            assertAll(
                    () -> assertSame(thrown, failure, "unchanged"),
                    () -> assertFalse(busy.isAlive(), "the busy operation ended"),
                    () -> assertEquals(List.of(y1.name(), y2.name(), y3.name()), yWhileXBusy,
                            "both saves onto y reached its listener while x was busy"),
                    () -> assertEquals(List.of(x1.name(), x2.name()), onX.commits(), "every commit of x once"));
        }
    }

    /** A listener that records its commits and, on its first call, signals that it is inside and waits for release. */
    private static CommitListener blockingOnce(Recording recording, CountDownLatch inside, CountDownLatch release) {
        return (branch, commitId) -> {
            recording.committed(branch, commitId);
            if (recording.commits().size() == 1) {
                awaitInside(inside, release);
            }
        };
    }

    /** Signals that a listener is inside its call and waits until the test releases it. */
    private static void awaitInside(CountDownLatch inside, CountDownLatch release) {
        inside.countDown();
        try {
            assertTrue(release.await(WAIT_SECONDS, TimeUnit.SECONDS), "released");
        } catch (InterruptedException _) {
            Thread.currentThread().interrupt();
        }
    }

    /** Emits one move and records the exception of a listener it propagates, so the test thread can assert it. */
    private static void moveCatching(ListenerDispatch dispatch, String branch, ObjectId from, ObjectId to,
            List<IllegalStateException> failures) {
        try {
            dispatch.moved(List.of(new StoreEvents.Update(branch, from.name(), to.name())));
        } catch (IllegalStateException e) {
            failures.add(e);
        }
    }

    @Test
    @DisplayName("GDR-STORE-10: close waits for a delivery in progress; no call starts after it returned")
    void closeWaitsForTheDeliveryInProgress(@Remote LocalRemote remote) throws Exception {
        var repository = remote.repository();
        var branch = branch();
        var start = commit(repository, branch, files());
        var first = commit(repository, SCRATCH, files(), start);
        var second = commit(repository, SCRATCH, files(), first);
        var dispatch = new ListenerDispatch(word(), repository);
        var inside = new CountDownLatch(1);
        var version = new CountDownLatch(1);
        var listener = new Recording();
        var subscription = dispatch.subscribe(branch, (name, commitId) -> {
            listener.committed(name, commitId);
            inside.countDown();
            try {
                assertTrue(version.await(WAIT_SECONDS, TimeUnit.SECONDS), "finalized");
            } catch (InterruptedException _) {
                Thread.currentThread().interrupt();
            }
        });
        point(repository, branch, second);
        var delivery = new Thread(() -> dispatch.moved(List.of(new StoreEvents.Update(branch, start.name(),
                second.name()))));
        delivery.start();
        assertTrue(inside.await(WAIT_SECONDS, TimeUnit.SECONDS), "the delivery is inside the call");
        var closer = new Thread(subscription::close);
        closer.start();
        ThreadStates.awaitParkedOrEnded(closer, WAIT_SECONDS);
        boolean waited = closer.isAlive();

        version.countDown();
        closer.join(TimeUnit.SECONDS.toMillis(WAIT_SECONDS));
        delivery.join(TimeUnit.SECONDS.toMillis(WAIT_SECONDS));

        assertAll(
                () -> assertTrue(waited, "close waits while the listener is inside its call"),
                () -> assertFalse(closer.isAlive(), "close returned after the call"),
                () -> assertEquals(List.of(first.name()), listener.commits(),
                        "the second commit is not called after close"));
    }

    @Test
    @DisplayName("GDR-STORE-10: nothing is persisted; a new writer over the clone delivers nothing old")
    void noProgressKeptAcrossWriters(@Remote LocalRemote remote) {
        var layout = layout(remote.repository());
        var author = Author.of(pseudonym());
        var gitDir = temp.resolve(word() + ".git");
        try (var first = open(remote, gitDir)) {
            saved(save(first, author, layout.key(), layout.file(), content()));
        }
        var listener = new Recording();

        try (var second = open(remote, gitDir); var _ = second.subscribe(layout.working(), listener)) {
            var nothingMoved = value(second.fetch());
            var commit = saved(save(second, author, layout.key(), layout.file(), content()));

            assertAll(
                    () -> assertEquals(List.of(), nothingMoved, "the clone is current"),
                    () -> assertEquals(List.of(commit), listener.commits(),
                            "only the commit after the subscription is delivered"));
        }
    }

    /** Moves {@code main} on the remote by one commit and fetches it, a dispatch that moves no working branch. */
    private static List<String> moveMainAndFetch(LocalRemote remote, StoreWriter writer, Layout layout) {
        Map<String, String> tree = new TreeMap<>(Map.of(word() + ".txt", content()));
        commit(remote.repository(), StoreReferences.MAIN, tree, layout.mainTip());
        return value(writer.fetch());
    }

    @Test
    @DisplayName("GDR-STORE-10: a listener skipped by a throwing one receives the commit on the next dispatch, also of another branch")
    void skippedListenerCatchesUpOnTheNextDispatch(@Remote LocalRemote remote) throws Exception {
        var layout = layout(remote.repository());
        var author = Author.of(pseudonym());
        var thrown = new IllegalStateException(content());
        var skipped = new Recording();
        CommitListener throwing = (branch, commitId) -> {
            throw thrown;
        };

        try (var writer = open(remote); var _ = writer.subscribe(layout.working(), throwing);
             var _ = writer.subscribe(layout.working(), skipped)) {
            var key = layout.key();
            var file = layout.file();
            var text = content();
            var failure = assertThrows(IllegalStateException.class, () -> save(writer, author, key, file, text),
                    "the exception of the first listener reaches the caller of the save");
            var pushed = Objects.requireNonNull(remote.repository().exactRef(layout.working()), "the working branch")
                    .getObjectId().name();
            List<String> beforeNext = skipped.commits();

            var moved = moveMainAndFetch(remote, writer, layout);

            assertAll(
                    () -> assertSame(thrown, failure, "the exception passes unchanged"),
                    () -> assertEquals(List.of(), beforeNext, "the second listener was skipped"),
                    () -> assertEquals(List.of(StoreReferences.MAIN), moved, "the next dispatch moved main only"),
                    () -> assertEquals(List.of(pushed), skipped.commits(),
                            "the skipped listener received the commit with that dispatch"),
                    () -> assertEquals(List.of(layout.working()), skipped.branches, "of its own branch"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-10: a throwing index contributor keeps no subscription from its commits beyond the next dispatch")
    void throwingContributorKeepsNoSubscriptionBehind(@Remote LocalRemote remote) throws Exception {
        var layout = layout(remote.repository());
        var author = Author.of(pseudonym());
        var thrown = new IllegalStateException(content());
        var failing = new AtomicBoolean();
        var failingKey = layout.key();
        IndexContributor<String> contributor = document -> {
            if (failing.get() && document.key().equals(failingKey)) {
                throw thrown;
            }
            return document.key().id();
        };
        var listener = new Recording();

        try (var writer = open(remote);
             var _ = value(StoreIndex.open(writer, Map.of(layout.key().collection(), contributor)));
             var _ = writer.subscribe(layout.working(), listener)) {
            failing.set(true);
            var key = layout.key();
            var file = layout.file();
            var text = content();
            var failure = assertThrows(IllegalStateException.class, () -> save(writer, author, key, file, text),
                    "the exception of the contributor reaches the caller of the save");
            var pushed = Objects.requireNonNull(remote.repository().exactRef(layout.working()), "the working branch")
                    .getObjectId().name();
            List<String> beforeNext = listener.commits();

            var moved = moveMainAndFetch(remote, writer, layout);

            assertAll(
                    () -> assertSame(thrown, failure, "the exception passes unchanged"),
                    () -> assertEquals(List.of(), beforeNext, "the listener was not reached by the failing save"),
                    () -> assertEquals(List.of(StoreReferences.MAIN), moved,
                            "the next dispatch, which passes the recorded document no more, moved main only"),
                    () -> assertEquals(List.of(pushed), listener.commits(),
                            "the listener received the commit with that dispatch"));
        }
    }

    /**
     * A document whose contributor throws on every content it is saved with: every save is a new commit of its source,
     * so the contributor is called, and throws, with each of them. Only the first failure, the newly failing document,
     * keeps the listener from that operation; from the next operation on the document is a recorded one, and the
     * listener is called before its exception reaches the caller of the save.
     */
    @Test
    @DisplayName("GDR-STORE-10: a document whose contributor keeps throwing keeps no listener from the commits of its source")
    void documentThatKeepsFailingKeepsNoListenerBehind(@Remote LocalRemote remote) throws Exception {
        var layout = layout(remote.repository());
        var author = Author.of(pseudonym());
        var thrown = new IllegalStateException(content());
        var failingKey = layout.key();
        var file = layout.file();
        var failing = new AtomicBoolean();
        var calls = new AtomicInteger();
        IndexContributor<String> contributor = document -> {
            if (failing.get() && document.key().equals(failingKey)) {
                calls.incrementAndGet();
                throw thrown;
            }
            return document.key().id();
        };
        var listener = new Recording();

        try (var writer = open(remote);
             var _ = value(StoreIndex.open(writer, Map.of(failingKey.collection(), contributor)));
             var _ = writer.subscribe(layout.working(), listener)) {
            failing.set(true);
            List<IllegalStateException> failures = new ArrayList<>();
            List<String> pushed = new ArrayList<>();
            List<List<String>> received = new ArrayList<>();
            for (int operation = 0; operation < 4; operation++) {
                var text = content();
                failures.add(assertThrows(IllegalStateException.class, () -> save(writer, author, failingKey, file, text),
                        "the exception of the contributor reaches the caller of every save"));
                pushed.add(Objects.requireNonNull(remote.repository().exactRef(layout.working()), "the working branch")
                        .getObjectId().name());
                received.add(listener.commits());
            }

            assertAll(
                    () -> assertEquals(List.of(thrown, thrown, thrown, thrown), failures,
                            "the exception passes unchanged, every time"),
                    () -> assertEquals(4, calls.get(), "the contributor was called with every commit of the source"),
                    () -> assertEquals(List.of(), received.get(0),
                            "the newly failing document keeps the listener from that one operation"),
                    () -> assertEquals(pushed.subList(0, 2), received.get(1),
                            "the operation after the first failure hands on both commits"),
                    () -> assertEquals(pushed.subList(0, 3), received.get(2), "the third commit comes with its save"),
                    () -> assertEquals(pushed, received.get(3), "as the fourth"));
        }
    }

    /**
     * As {@link #documentThatKeepsFailingKeepsNoListenerBehind}, with the files of the document left as they were: a
     * recorded document on {@code main}, which other commits move. Each new commit of {@code main} retries the
     * document, and the retry throws again; the listener of {@code main} receives every commit all the same. The index
     * publishes nothing while every fetch moves {@code main}, and publishes it with the first fetch that does not.
     */
    @Test
    @DisplayName("GDR-STORE-10: a retry that throws again with every new commit of the source keeps no listener from those commits")
    void retryThatKeepsThrowingKeepsNoListenerBehind(@Remote LocalRemote remote) {
        var layout = layout(remote.repository());
        var collection = layout.key().collection();
        var failingKey = value(DocumentKey.of(collection, Ulid.next()));
        var thrown = new IllegalStateException(content());
        IndexContributor<String> contributor = document -> {
            if (document.key().equals(failingKey)) {
                throw thrown;
            }
            return document.key().id();
        };
        var listener = new Recording();

        try (var writer = open(remote);
             var index = value(StoreIndex.open(writer, Map.of(collection, contributor)));
             var _ = writer.subscribe(StoreReferences.MAIN, listener)) {
            Map<String, String> tree = new TreeMap<>();
            tree.put(collection.name() + "/" + failingKey.id() + ".json", content());
            List<IllegalStateException> failures = new ArrayList<>();
            List<String> moved = new ArrayList<>();
            List<List<String>> received = new ArrayList<>();
            var published = index.commitId(StoreReferences.MAIN);
            ObjectId parent = layout.mainTip();
            for (int operation = 0; operation < 4; operation++) {
                // a new commit of main that leaves the files of the document as they were
                tree.put(word() + ".txt", content());
                parent = commit(remote.repository(), StoreReferences.MAIN, tree, parent);
                failures.add(assertThrows(IllegalStateException.class, writer::fetch,
                        "the exception of the contributor reaches the caller of every fetch"));
                moved.add(parent.name());
                received.add(listener.commits());
            }
            var whileMoving = index.commitId(StoreReferences.MAIN);
            assertDoesNotThrow(writer::fetch, "a fetch that leaves main where it is skips the recorded document");
            var tip = Optional.of(parent.name());

            assertAll(
                    () -> assertEquals(published, whileMoving,
                            "while every operation moves the source, the index keeps what it published last"),
                    () -> assertEquals(tip, index.commitId(StoreReferences.MAIN),
                            "an operation that leaves the source where it is publishes it at its tip"),
                    () -> assertEquals(List.of(thrown, thrown, thrown, thrown), failures,
                            "the exception passes unchanged, every time"),
                    () -> assertEquals(List.of(), received.get(0),
                            "the newly failing document keeps the listener from that one operation"),
                    () -> assertEquals(moved.subList(0, 2), received.get(1),
                            "the operation after the first failure hands on both commits"),
                    () -> assertEquals(moved.subList(0, 3), received.get(2), "the third commit comes with its fetch"),
                    () -> assertEquals(moved, received.get(3), "as the fourth"));
        }
    }

    /**
     * Two failing documents on {@code main}, of which a commit changes the second: the refresh of that commit drops the
     * record of the changed document and ends at the retry of the first one, before it calls the changed one. The next
     * operation, a save that leaves {@code main} where it is, calls it, and it throws again: the document failed
     * before, so it is no newly failing one, and the listener receives the commit of that save with the save.
     */
    @Test
    @DisplayName("GDR-STORE-10: a failing document whose changed content is first read an operation later keeps no listener behind")
    void changedFailingDocumentReadLaterKeepsNoListenerBehind(@Remote LocalRemote remote) throws Exception {
        var layout = layout(remote.repository());
        var author = Author.of(pseudonym());
        var collection = layout.key().collection();
        // in path order, in which a refresh calls the changed documents of a source
        List<String> ids = new ArrayList<>(List.of(Ulid.next(), Ulid.next()));
        Collections.sort(ids);
        var first = value(DocumentKey.of(collection, ids.get(0)));
        var second = value(DocumentKey.of(collection, ids.get(1)));
        var thrown = new IllegalStateException(content());
        List<DocumentKey> calls = Collections.synchronizedList(new ArrayList<>());
        IndexContributor<String> contributor = document -> {
            if (document.key().equals(first) || document.key().equals(second)) {
                calls.add(document.key());
                throw thrown;
            }
            return document.key().id();
        };
        var listener = new Recording();

        try (var writer = open(remote);
             var _ = value(StoreIndex.open(writer, Map.of(collection, contributor)));
             var _ = writer.subscribe(layout.working(), listener)) {
            String secondPath = collection.name() + "/" + second.id() + ".json";
            Map<String, String> tree = new TreeMap<>();
            tree.put(collection.name() + "/" + first.id() + ".json", content());
            tree.put(secondPath, content());
            var added = commit(remote.repository(), StoreReferences.MAIN, tree, layout.mainTip());
            assertThrows(IllegalStateException.class, writer::fetch, "the first document fails newly");
            assertThrows(IllegalStateException.class, writer::fetch, "the second one with the next refresh");
            tree.put(secondPath, content());
            commit(remote.repository(), StoreReferences.MAIN, tree, added);
            assertThrows(IllegalStateException.class, writer::fetch,
                    "the retry of the first document ends the refresh of the commit that changed the second");
            List<DocumentKey> callsBeforeTheSave = List.copyOf(calls);
            var key = layout.key();
            var file = layout.file();
            var text = content();

            var failure = assertThrows(IllegalStateException.class, () -> save(writer, author, key, file, text),
                    "the second document is called with its changed content and throws");
            var pushed = Objects.requireNonNull(remote.repository().exactRef(layout.working()), "the working branch")
                    .getObjectId().name();

            assertAll(
                    () -> assertEquals(List.of(first, second, first), callsBeforeTheSave,
                            "the refresh that dropped the record of the second document did not call it"),
                    () -> assertEquals(List.of(first, second, first, second), List.copyOf(calls),
                            "the save skips the first document and calls the second"),
                    () -> assertSame(thrown, failure, "the exception passes unchanged"),
                    () -> assertEquals(List.of(pushed), listener.commits(),
                            "the document failed before: the listener receives the commit of the save with it"));
        }
    }

    /**
     * A failing document on a working branch that is deleted and created again: the refresh that sees the branch gone
     * ends at a newly failing document of {@code main} and publishes nothing, so the index still holds the branch.
     * When the branch is back and its document throws again, it is no newly failing one: the listener of {@code main}
     * receives the commit the earlier fetch brought with that operation.
     */
    @Test
    @DisplayName("GDR-STORE-10: a failing document of a branch deleted and created again before a refresh published keeps no listener behind")
    void failingDocumentOfABranchCreatedAgainKeepsNoListenerBehind(@Remote LocalRemote remote) throws Exception {
        var layout = layout(remote.repository());
        var author = Author.of(pseudonym());
        var key = layout.key();
        var file = layout.file();
        var other = value(DocumentKey.of(key.collection(), Ulid.next()));
        var thrown = new IllegalStateException(content());
        var failing = new AtomicBoolean();
        List<DocumentKey> calls = Collections.synchronizedList(new ArrayList<>());
        IndexContributor<String> contributor = document -> {
            if (failing.get() && (document.key().equals(key) || document.key().equals(other))) {
                calls.add(document.key());
                throw thrown;
            }
            return document.key().id();
        };
        var listener = new Recording();

        try (var writer = open(remote);
             var _ = value(StoreIndex.open(writer, Map.of(key.collection(), contributor)));
             var _ = writer.subscribe(StoreReferences.MAIN, listener)) {
            failing.set(true);
            var text = content();
            assertThrows(IllegalStateException.class, () -> save(writer, author, key, file, text),
                    "the document of the working branch fails newly");
            // the branch is gone, and main gets a document that fails newly: that refresh publishes nothing
            deleteBranch(remote.repository(), layout.working());
            Map<String, String> main = new TreeMap<>();
            main.put(key.collection().name() + "/" + other.id() + ".json", content());
            var moved = commit(remote.repository(), StoreReferences.MAIN, main, layout.mainTip());
            assertThrows(IllegalStateException.class, writer::fetch,
                    "the document of main fails newly in the fetch that sees the branch gone");
            List<String> beforeTheBranchIsBack = listener.commits();
            Map<String, String> tree = new TreeMap<>(layout.workingTree());
            tree.put(file, content());
            commit(remote.repository(), layout.working(), tree, layout.mainTip());

            var failure = assertThrows(IllegalStateException.class, writer::fetch,
                    "the document of the branch created again throws as before");

            assertAll(
                    () -> assertEquals(List.of(key, other, key), List.copyOf(calls),
                            "the last fetch skips the document of main and calls the one of the branch"),
                    () -> assertSame(thrown, failure, "the exception passes unchanged"),
                    () -> assertEquals(List.of(), beforeTheBranchIsBack,
                            "the newly failing document of main kept the listener from its fetch"),
                    () -> assertEquals(List.of(moved.name()), listener.commits(),
                            "the document of the branch failed before: the listener receives the commit of main"));
        }
    }

    /**
     * A listener that throws in an operation whose index threw for a recorded document: the exception of the
     * contributor is the one that propagates, and the exception of the listener is kept as suppressed, by the semantics
     * of try-with-resources.
     */
    @Test
    @DisplayName("GDR-STORE-10: a listener that throws after a recorded document threw is kept as suppressed")
    void listenerExceptionAfterARecordedDocumentIsSuppressed(@Remote LocalRemote remote) throws Exception {
        var layout = layout(remote.repository());
        var author = Author.of(pseudonym());
        var ofListener = new IllegalArgumentException(content());
        var failingKey = layout.key();
        var file = layout.file();
        var failing = new AtomicBoolean();
        // one instance per call, so the suppressed exceptions of the two saves are told apart
        List<IllegalStateException> ofContributor = Collections.synchronizedList(new ArrayList<>());
        IndexContributor<String> contributor = document -> {
            if (failing.get() && document.key().equals(failingKey)) {
                var thrown = new IllegalStateException(content());
                ofContributor.add(thrown);
                throw thrown;
            }
            return document.key().id();
        };
        List<String> handed = Collections.synchronizedList(new ArrayList<>());
        CommitListener throwing = (_, commitId) -> {
            handed.add(commitId);
            throw ofListener;
        };

        try (var writer = open(remote);
             var _ = value(StoreIndex.open(writer, Map.of(failingKey.collection(), contributor)));
             var _ = writer.subscribe(layout.working(), throwing)) {
            failing.set(true);
            var firstText = content();
            var first = assertThrows(IllegalStateException.class, () -> save(writer, author, failingKey, file, firstText),
                    "the newly failing document ends the first save");
            var firstCommit = Objects.requireNonNull(remote.repository().exactRef(layout.working()),
                    "the working branch").getObjectId().name();
            List<String> afterFirst = List.copyOf(handed);
            var secondText = content();

            var second = assertThrows(IllegalStateException.class, () -> save(writer, author, failingKey, file, secondText),
                    "the exception of the contributor is the one the second save propagates");

            assertAll(
                    () -> assertEquals(List.of(first, second), List.copyOf(ofContributor),
                            "the exception of the contributor passes unchanged, both times"),
                    () -> assertEquals(List.of(), List.of(first.getSuppressed()), "the first save called no listener"),
                    () -> assertEquals(List.of(), afterFirst, "none was handed a commit by it"),
                    () -> assertEquals(List.of(firstCommit), List.copyOf(handed),
                            "the second save called the listener, which threw on the first commit"),
                    () -> assertEquals(List.of(ofListener), List.of(second.getSuppressed()),
                            "the exception of the listener is kept as suppressed"));
        }
    }

    /**
     * {@code close} from within an index contributor, while a call of the subscription runs on another thread: the
     * contributor holds the lock of the indexes, which the listener that holds the subscription may wait for, so
     * {@code close} does not wait for that call. It returns while the listener is still inside, and the commit the
     * fetch brought is not handed on.
     */
    @Test
    @DisplayName("GDR-STORE-10: close from within an index contributor does not wait for a call in progress on another thread")
    void closeFromWithinAContributorDoesNotWait(@Remote LocalRemote remote) throws Exception {
        var layout = layout(remote.repository());
        var author = Author.of(pseudonym());
        var key = layout.key();
        var file = layout.file();
        var listenerInside = new CountDownLatch(1);
        var releaseListener = new CountDownLatch(1);
        var listener = new Recording();
        CommitListener blocking = (branch, commitId) -> {
            listener.committed(branch, commitId);
            listenerInside.countDown();
            await(releaseListener);
        };
        var toClose = new AtomicReference<CommitListener.@Nullable Subscription>();
        var closed = new CountDownLatch(1);
        IndexContributor<String> contributor = document -> {
            CommitListener.@Nullable Subscription subscription = toClose.getAndSet(null);
            if (subscription != null) {
                subscription.close();
                closed.countDown();
            }
            return document.key().id();
        };

        try (var writer = open(remote);
             var _ = value(StoreIndex.open(writer, Map.of(key.collection(), contributor)))) {
            var subscription = writer.subscribe(layout.working(), blocking);
            var text = content();
            var savedCommit = new AtomicReference<@Nullable String>();
            var saving = new Thread(() -> savedCommit.set(saved(save(writer, author, key, file, text))), "saving");
            saving.setDaemon(true);
            saving.start();
            var fetched = new AtomicReference<@Nullable StoreResult<List<String>>>();
            var fetching = new Thread(() -> fetched.set(writer.fetch()), "fetching");
            fetching.setDaemon(true);
            boolean listenerEntered;
            boolean closedWhileInside;
            boolean listenerStillInside;
            try {
                listenerEntered = listenerInside.await(WAIT_SECONDS, TimeUnit.SECONDS);
                // a commit of the working branch from outside: the fetch refreshes the index, whose contributor closes
                Map<String, String> tree = new TreeMap<>(layout.workingTree());
                tree.put(file, content());
                commit(remote.repository(), layout.working(), tree, Objects.requireNonNull(
                        remote.repository().exactRef(layout.working()), "the working branch").getObjectId());
                toClose.set(subscription);
                fetching.start();
                closedWhileInside = closed.await(WAIT_SECONDS, TimeUnit.SECONDS);
                fetching.join(TimeUnit.SECONDS.toMillis(WAIT_SECONDS));
                // the save returns only once its listener did
                listenerStillInside = saving.isAlive();
            } finally {
                releaseListener.countDown();
            }
            saving.join(TimeUnit.SECONDS.toMillis(WAIT_SECONDS));

            assertAll(
                    () -> assertTrue(listenerEntered, "the listener is inside its call, its subscription held"),
                    () -> assertTrue(closedWhileInside, "close returned from within the contributor"),
                    () -> assertEquals(List.of(layout.working()), value(Objects.requireNonNull(fetched.get(),
                            "the fetch whose contributor closed ended")), "and mirrored the commit of the branch"),
                    () -> assertTrue(listenerStillInside, "while the call of the listener was still in progress"),
                    () -> assertNotNull(savedCommit.get(), "the save ended with its commit once the listener returned"),
                    () -> assertEquals(Collections.singletonList(savedCommit.get()), listener.commits(),
                            "the fetched commit is not handed on: close stopped the calls not yet started"));
        }
    }

    /**
     * A contributor that, once {@code failing} is set, records its name and throws on the given document; every other
     * document gets its id.
     */
    private static IndexContributor<String> throwingOn(DocumentKey key, AtomicBoolean failing, String name,
            List<String> calls, IllegalStateException thrown) {
        return document -> {
            if (failing.get() && document.key().equals(key)) {
                calls.add(name);
                throw thrown;
            }
            return document.key().id();
        };
    }

    @Test
    @DisplayName("GDR-STORE-10: two indexes whose contributors throw on one document are both called; the listener follows with the next operation")
    void twoThrowingIndexesAreBothCalled(@Remote LocalRemote remote) throws Exception {
        var layout = layout(remote.repository());
        var author = Author.of(pseudonym());
        var key = layout.key();
        var failing = new AtomicBoolean();
        List<String> calls = Collections.synchronizedList(new ArrayList<>());
        var firstThrown = new IllegalStateException(content());
        var secondThrown = new IllegalStateException(content());
        var listener = new Recording();

        try (var writer = open(remote);
             var _ = value(StoreIndex.open(writer,
                     Map.of(key.collection(), throwingOn(key, failing, "first", calls, firstThrown))));
             var _ = value(StoreIndex.open(writer,
                     Map.of(key.collection(), throwingOn(key, failing, "second", calls, secondThrown))));
             var _ = writer.subscribe(layout.working(), listener)) {
            failing.set(true);
            var file = layout.file();
            var text = content();
            var failure = assertThrows(IllegalStateException.class, () -> save(writer, author, key, file, text),
                    "the exception of a contributor reaches the caller of the save");
            List<String> callsOfTheSave = List.copyOf(calls);
            var pushed = Objects.requireNonNull(remote.repository().exactRef(layout.working()), "the working branch")
                    .getObjectId().name();
            List<String> beforeNext = listener.commits();

            var moved = moveMainAndFetch(remote, writer, layout);

            assertAll(
                    () -> assertSame(firstThrown, failure, "the exception of the index opened first propagates unchanged"),
                    () -> assertEquals(List.of(secondThrown), List.of(failure.getSuppressed()),
                            "the exception of the second index is kept as suppressed"),
                    () -> assertEquals(List.of("first", "second"), callsOfTheSave,
                            "the save called the contributors of both indexes"),
                    () -> assertEquals(List.of(), beforeNext, "the listener was not reached by the failing save"),
                    () -> assertEquals(List.of(StoreReferences.MAIN), moved,
                            "the next operation, which passes both recorded documents, moved main only"),
                    () -> assertEquals(List.of("first", "second"), List.copyOf(calls),
                            "neither contributor was called again for the recorded document"),
                    () -> assertEquals(List.of(pushed), listener.commits(),
                            "the listener received the commit with that operation"));
        }
    }

    /**
     * Two indexes over one writer, of which the second holds a failing document and the first one then fails newly in
     * the same save: the exception of the newly failing document keeps the listener from that save, whatever the
     * index called after it says of its own. With the next save both documents failed before, and the listener
     * receives every commit.
     */
    @Test
    @DisplayName("GDR-STORE-10: a newly failing document of one index keeps the listener from the operation also when another index throws for a recorded one")
    void newlyFailingIndexWithholdsAlsoBesideARecordedOne(@Remote LocalRemote remote) throws Exception {
        var layout = layout(remote.repository());
        var author = Author.of(pseudonym());
        var key = layout.key();
        var file = layout.file();
        var firstFailing = new AtomicBoolean();
        var secondFailing = new AtomicBoolean();
        List<String> calls = Collections.synchronizedList(new ArrayList<>());
        var firstThrown = new IllegalStateException(content());
        var secondThrown = new IllegalStateException(content());
        var listener = new Recording();

        try (var writer = open(remote);
             var _ = value(StoreIndex.open(writer,
                     Map.of(key.collection(), throwingOn(key, firstFailing, "first", calls, firstThrown))));
             var _ = value(StoreIndex.open(writer,
                     Map.of(key.collection(), throwingOn(key, secondFailing, "second", calls, secondThrown))));
             var _ = writer.subscribe(layout.working(), listener)) {
            List<String> pushed = new ArrayList<>();
            List<List<String>> received = new ArrayList<>();
            List<IllegalStateException> failures = new ArrayList<>();
            List<List<Throwable>> suppressed = new ArrayList<>();
            for (int operation = 0; operation < 4; operation++) {
                // the second index fails from the first save on, the first index from the third
                secondFailing.set(true);
                firstFailing.set(operation >= 2);
                var text = content();
                var failure = assertThrows(IllegalStateException.class, () -> save(writer, author, key, file, text),
                        "the exception of a contributor reaches the caller of every save");
                failures.add(failure);
                suppressed.add(List.of(failure.getSuppressed()));
                pushed.add(Objects.requireNonNull(remote.repository().exactRef(layout.working()), "the working branch")
                        .getObjectId().name());
                received.add(listener.commits());
            }

            assertAll(
                    () -> assertEquals(List.of("second", "second", "first", "second", "first", "second"),
                            List.copyOf(calls), "every save called every index whose contributor throws"),
                    () -> assertEquals(List.of(secondThrown, secondThrown, firstThrown, firstThrown), failures,
                            "the exception of the index opened first propagates"),
                    () -> assertEquals(List.of(secondThrown), suppressed.get(2),
                            "with the exception of the second index as suppressed"),
                    () -> assertEquals(List.of(), received.get(0), "the second index fails newly: no listener"),
                    () -> assertEquals(pushed.subList(0, 2), received.get(1),
                            "its document failed before: the listener is called"),
                    () -> assertEquals(pushed.subList(0, 2), received.get(2),
                            "the first index fails newly: no listener, though the second one failed before"),
                    () -> assertEquals(pushed, received.get(3), "both failed before: the listener is called"));
        }
    }

    /**
     * As {@link #twoThrowingIndexesAreBothCalled}, but both contributors throw one and the same instance: the JDK lets no
     * exception suppress itself, so the try-with-resources that adds the second index's exception to the first one's
     * raises an {@link IllegalArgumentException} with that instance as its cause.
     */
    @Test
    @DisplayName("GDR-STORE-10: two indexes throwing one and the same instance propagate it as the cause of an IllegalArgumentException")
    void twoIndexesThrowingOneInstance(@Remote LocalRemote remote) {
        var layout = layout(remote.repository());
        var author = Author.of(pseudonym());
        var key = layout.key();
        var failing = new AtomicBoolean();
        List<String> calls = Collections.synchronizedList(new ArrayList<>());
        var thrown = new IllegalStateException(content());

        try (var writer = open(remote);
             var _ = value(StoreIndex.open(writer,
                     Map.of(key.collection(), throwingOn(key, failing, "first", calls, thrown))));
             var _ = value(StoreIndex.open(writer,
                     Map.of(key.collection(), throwingOn(key, failing, "second", calls, thrown))))) {
            failing.set(true);
            var file = layout.file();
            var text = content();

            var failure = assertThrows(IllegalArgumentException.class, () -> save(writer, author, key, file, text),
                    "the JDK refuses to add the instance to itself as suppressed");

            assertAll(
                    () -> assertSame(thrown, failure.getCause(), "the shared instance is the cause, not lost"),
                    () -> assertEquals(List.of("first", "second"), List.copyOf(calls),
                            "the save called the contributors of both indexes"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-10: a listener that throws on every commit keeps no other listener of its branch from its commits")
    void alwaysThrowingListenerStarvesNoOther(@Remote LocalRemote remote) throws Exception {
        var layout = layout(remote.repository());
        var author = Author.of(pseudonym());
        var thrown = new IllegalStateException(content());
        var later = new Recording();
        CommitListener throwing = (branch, commitId) -> {
            throw thrown;
        };

        try (var writer = open(remote); var _ = writer.subscribe(layout.working(), throwing);
             var _ = writer.subscribe(layout.working(), later)) {
            var key = layout.key();
            var file = layout.file();
            var firstContent = content();
            var firstFailure = assertThrows(IllegalStateException.class,
                    () -> save(writer, author, key, file, firstContent), "the first save reaches the throwing listener");
            var firstCommit = Objects.requireNonNull(remote.repository().exactRef(layout.working()),
                    "the working branch").getObjectId().name();
            List<String> afterFirst = later.commits();
            var secondContent = content();
            var secondFailure = assertThrows(IllegalStateException.class,
                    () -> save(writer, author, key, file, secondContent),
                    "the second save reaches the throwing listener again");
            var secondCommit = Objects.requireNonNull(remote.repository().exactRef(layout.working()),
                    "the working branch").getObjectId().name();

            assertAll(
                    () -> assertSame(thrown, firstFailure, "the exception passes unchanged"),
                    () -> assertSame(thrown, secondFailure, "the exception passes unchanged"),
                    () -> assertEquals(List.of(), afterFirst, "the first save ended at the throwing listener"),
                    () -> assertEquals(List.of(firstCommit, secondCommit), later.commits(),
                            "the second save calls the other listener first: it receives both commits"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-10: a listener never receives a commit before the index was refreshed with it, also not from a thread already draining its subscription")
    void listenerFindsTheIndexRefreshedAcrossThreads(@Remote LocalRemote remote) throws Exception {
        var layout = layout(remote.repository());
        var author = Author.of(pseudonym());
        var blocking = new AtomicBoolean();
        var contributorInside = new CountDownLatch(1);
        var releaseContributor = new CountDownLatch(1);
        IndexContributor<String> contributor = document -> {
            if (blocking.get()) {
                contributorInside.countDown();
                await(releaseContributor);
            }
            return document.key().id();
        };
        var listenerInside = new CountDownLatch(1);
        var releaseListener = new CountDownLatch(1);
        var listener = new Recording();
        CommitListener blockingOnFirst = (branch, commitId) -> {
            listener.committed(branch, commitId);
            if (listener.commits().size() == 1) {
                listenerInside.countDown();
                await(releaseListener);
            }
        };
        String[] commits = new String[2];

        try (var writer = open(remote);
             var _ = value(StoreIndex.open(writer, Map.of(layout.key().collection(), contributor)));
             var _ = writer.subscribe(layout.working(), blockingOnFirst)) {
            var key = layout.key();
            var file = layout.file();
            var firstText = content();
            var secondText = content();
            var first = new Thread(() -> commits[0] = saved(save(writer, author, key, file, firstText)));
            first.start();
            assertTrue(listenerInside.await(WAIT_SECONDS, TimeUnit.SECONDS), "the listener is inside the first call");
            blocking.set(true);
            var second = new Thread(() -> commits[1] = saved(save(writer, author, key, file, secondText)));
            second.start();
            assertTrue(contributorInside.await(WAIT_SECONDS, TimeUnit.SECONDS),
                    "the contributor is inside the refresh of the second commit");
            releaseListener.countDown();
            first.join(TimeUnit.SECONDS.toMillis(WAIT_SECONDS));
            boolean firstEnded = !first.isAlive();
            List<String> beforeRefresh = listener.commits();
            releaseContributor.countDown();
            second.join(TimeUnit.SECONDS.toMillis(WAIT_SECONDS));

            assertAll(
                    () -> assertTrue(firstEnded, "the first save ended"),
                    () -> assertFalse(second.isAlive(), "the second save ended"),
                    () -> assertEquals(List.of(commits[0]), beforeRefresh,
                            "the thread draining the subscription did not hand on the second commit before the index"
                                    + " was refreshed with it"),
                    () -> assertEquals(List.of(commits[0], commits[1]), listener.commits(),
                            "the second commit follows once the index was refreshed"));
        }
    }

    /** Waits for a latch of a test, failing the waiting thread when it is not released in time. */
    private static void await(CountDownLatch latch) {
        try {
            assertTrue(latch.await(WAIT_SECONDS, TimeUnit.SECONDS), "released in time");
        } catch (InterruptedException _) {
            Thread.currentThread().interrupt();
        }
    }
}
