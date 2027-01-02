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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;


import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.core.JGitRepositoryOperations;
import de.cuioss.git.document.core.RemotePolicy;
import de.cuioss.git.document.store.BranchHoldTest.Keys;
import de.cuioss.git.document.store.DocumentCollection.Kind;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A fetch, a save and a finalize from a thread that holds a lock of the clone, inside a save step, are refused as a
 * result before anything is read or written (GDR-STORE-6, finding STORE-C-1), through {@link StoreWriter} against a
 * {@code git-testing} local remote. A step runs under the transport lock of its save. A nested fetch would emit its
 * events there and wait for the lock of the indexes or of a subscription, whose holder, a contributor or a listener
 * that fetches, waits for the transport lock: both threads would wait for good. The two tests of two threads
 * reproduce that: without the refusal their assertion "both threads end within the deadline" fails. An open of the
 * clone from a step is refused for the same reason, and a step that closes a subscription does not wait for it.
 * <p>
 * Every test that runs another thread has one deadline from which every wait takes what is left; its threads are
 * daemons, and the writer is closed only when they ended. Names, ids and contents are generated; the details of the
 * refusals are the specified vocabulary and kept as literals.
 */
@EnableGeneratorController
@DisplayName("A nested call of the writer inside a save step is refused (GDR-STORE-6)")
class NestedWriterCallTest {

    /** The deadline of a test that runs several threads. */
    private static final long TIMEOUT_SECONDS = 60;

    private static final Attestation ATTESTATION = Attestation.empty();

    private static final StoreResult<?> FETCH_REFUSED = StoreResult.of(StoreOutcome.REFUSED,
            "fetch: refused inside a callback that holds a lock of the clone");

    private static final String WRITE_REFUSED = "write: refused inside a callback that holds a lock of the clone";

    @TempDir
    Path temp;

    private final TestPersonDirectory persons = new TestPersonDirectory();

    private static String word() {
        return Generators.strings("abcdefghijklmnopqrstuvwxyz", 12, 20).next();
    }

    private static <V> V value(StoreResult<V> result) {
        assertTrue(result.isOk(), () -> "accepted: " + result.detail());
        return Objects.requireNonNull(result.value(), "a success carries its value");
    }

    /** The one deadline of a test that runs several threads, from which every wait takes what is left. */
    private record Deadline(long nanos) {

        static Deadline in(long seconds) {
            return new Deadline(System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds));
        }

        long remainingNanos() {
            return Math.max(0, nanos - System.nanoTime());
        }

        /** Waits for a latch within the deadline; an interrupt ends the wait and is kept for the thread. */
        boolean await(CountDownLatch latch) {
            try {
                return latch.await(remainingNanos(), TimeUnit.NANOSECONDS);
            } catch (InterruptedException _) {
                Thread.currentThread().interrupt();
                return false;
            }
        }

        /** Waits for a thread to end within the deadline. */
        boolean ended(Thread thread) throws InterruptedException {
            thread.join(Math.max(1, TimeUnit.NANOSECONDS.toMillis(remainingNanos())));
            return !thread.isAlive();
        }
    }

    /** The document of a test: its key, the file it holds, {@code main} and its working branch on the remote. */
    private record Layout(DocumentKey key, String path, ObjectId main, ObjectId working) {

        String target() {
            return StoreReferences.target(key);
        }
    }

    private static Layout layout(Repository remote) throws IOException {
        var key = value(DocumentKey.of(value(DocumentCollection.of("c" + word(), Kind.PER_DOCUMENT)), Ulid.next()));
        var path = key.collection().name() + "/" + key.id() + "/" + word();
        var main = BranchHoldTest.commit(remote, StoreReferences.MAIN, null, Map.of(path, word()));
        var working = BranchHoldTest.commit(remote, StoreReferences.target(key), null, Map.of(path, word()), main);
        return new Layout(key, path, main, working);
    }

    private StoreWriter open(LocalRemote remote) {
        return value(opening(remote, temp.resolve(word() + ".git")));
    }

    private StoreResult<StoreWriter> opening(LocalRemote remote, Path gitDir) {
        var now = Instant.ofEpochSecond(Generators.integers(1_500_000_000, 1_900_000_000).next());
        return StoreWriter.open(new StoreRepository(word(), remote.uri().toString(), word(), null), gitDir,
                new TechnicalUser(word(), null, new UsernamePasswordCredentialsProvider(word(), word())),
                BranchHoldTest.configuration(null), List.of(),
                new StoreProviders(Keys.generate().writer(), persons, null),
                new JGitRepositoryOperations(RemotePolicy.localOnly()), Clock.fixed(now, ZoneOffset.UTC));
    }

    private Caller draft(StoreWriter writer, Layout layout) {
        var author = persons.caller(word());
        value(writer.draft(author, layout.key(),
                List.of(new GitTreeEdit.Put(layout.path(), word().getBytes(StandardCharsets.UTF_8))), word()));
        return author;
    }

    private static Map<String, ObjectId> references(Repository repository) {
        try {
            Map<String, ObjectId> references = new LinkedHashMap<>();
            for (Ref ref : repository.getRefDatabase().getRefs()) {
                references.put(ref.getName(), ref.getObjectId());
            }
            return references;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static Thread daemon(String name, Runnable body, List<Throwable> failures) {
        var thread = new Thread(body, name);
        thread.setDaemon(true);
        thread.setUncaughtExceptionHandler((_, failure) -> failures.add(failure));
        return thread;
    }

    @Test
    @DisplayName("GDR-STORE-6: a fetch from a save step is refused at once, for every branch and for named ones")
    void fetchFromAStepIsRefused(@Remote LocalRemote remote) throws Exception {
        var layout = layout(remote.repository());

        try (var writer = open(remote)) {
            var author = draft(writer, layout);
            AtomicReference<@Nullable StoreResult<List<String>>> nested = new AtomicReference<>();
            AtomicReference<@Nullable StoreResult<List<String>>> nestedNamed = new AtomicReference<>();

            var saved = writer.save(author, ATTESTATION, layout.key(), Map.of(), word(), attempt -> {
                nested.set(writer.fetch());
                nestedNamed.set(writer.fetchFor(layout.target()::equals));
                return new SaveStep.Edits(List.of());
            });
            var afterwards = writer.fetch();

            assertAll(
                    () -> assertEquals(FETCH_REFUSED, nested.get(), "the fetch of the step is refused"),
                    () -> assertEquals(FETCH_REFUSED, nestedNamed.get(), "and so is its fetch for a named branch"),
                    () -> assertInstanceOf(SaveResult.Saved.class, saved, () -> "the save completes: " + saved),
                    () -> assertTrue(afterwards.isOk(), () -> "a fetch after the save runs: " + afterwards.detail()));
        }
    }

    @Test
    @DisplayName("GDR-STORE-6: an open of the clone from a save step is refused")
    void openFromAStepIsRefused(@Remote LocalRemote remote) throws Exception {
        var layout = layout(remote.repository());
        var gitDir = temp.resolve(word() + ".git");

        try (var writer = value(opening(remote, gitDir))) {
            var author = draft(writer, layout);
            AtomicReference<@Nullable StoreResult<StoreWriter>> nested = new AtomicReference<>();

            var saved = writer.save(author, ATTESTATION, layout.key(), Map.of(), word(), attempt -> {
                nested.set(opening(remote, gitDir));
                return new SaveStep.Edits(List.of());
            });

            try (var afterwards = value(opening(remote, gitDir))) {
                assertAll(
                        () -> assertEquals(StoreResult.of(StoreOutcome.REFUSED,
                                        "open: refused inside a callback that holds a lock of the clone"), nested.get(),
                                "the open of the step is refused"),
                        () -> assertInstanceOf(SaveResult.Saved.class, saved, () -> "the save completes: " + saved),
                        () -> assertTrue(afterwards.takenOut().isEmpty(), "an open after the save succeeds"));
            }
        }
    }

    /**
     * The step subscribes to a branch whose next move the same save makes. Without the refusal the listener is
     * registered and called, and one that is handed a move while it subscribes runs under the transport lock.
     */
    @Test
    @DisplayName("GDR-STORE-10: a subscription from a save step is refused, and its listener is never called")
    void subscribeFromAStepIsRefused(@Remote LocalRemote remote) throws Exception {
        var layout = layout(remote.repository());

        try (var writer = open(remote)) {
            var author = draft(writer, layout);
            List<String> delivered = Collections.synchronizedList(new ArrayList<>());
            AtomicReference<@Nullable IllegalStateException> refused = new AtomicReference<>();
            var target = layout.target();

            var saved = writer.save(author, ATTESTATION, layout.key(), Map.of(), word(), attempt -> {
                refused.set(assertThrows(IllegalStateException.class,
                        () -> writer.subscribe(target, (branch, commitId) -> delivered.add(commitId))));
                return new SaveStep.Edits(List.of());
            });

            assertAll(
                    () -> assertEquals("subscribe: refused inside a callback that holds a lock of the clone",
                            Objects.requireNonNull(refused.get(), "the step was refused").getMessage(), "the detail"),
                    () -> assertInstanceOf(SaveResult.Saved.class, saved, () -> "the save completes: " + saved),
                    () -> assertEquals(List.of(), List.copyOf(delivered),
                            "the refused listener is not called with the commit of the save"));
        }
    }

    /**
     * A listener is inside its call and holds its subscription, and the step of another save closes that
     * subscription under the transport lock. A close that waited for the subscription there would wait for a
     * listener that may wait for the transport lock.
     */
    @Test
    @DisplayName("GDR-STORE-10: a close of a subscription from a save step does not wait for a call in progress")
    void closeFromAStepDoesNotWait(@Remote LocalRemote remote) throws Exception {
        var layout = layout(remote.repository());
        var deadline = Deadline.in(TIMEOUT_SECONDS);
        var inside = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        List<Throwable> failures = Collections.synchronizedList(new ArrayList<>());

        try (var writer = open(remote)) {
            var author = draft(writer, layout);
            var other = persons.caller(word());
            value(writer.draft(other, layout.key(), List.of(new GitTreeEdit.Put(
                    layout.key().collection().name() + "/" + layout.key().id() + "/" + word(),
                    word().getBytes(StandardCharsets.UTF_8))), word()));
            var subscription = writer.subscribe(layout.target(), (branch, commitId) -> {
                inside.countDown();
                deadline.await(release);
            });
            var closed = new AtomicBoolean();
            var first = daemon("save whose listener blocks",
                    () -> writer.save(author, ATTESTATION, layout.key(), Map.of(), word()), failures);
            AtomicReference<@Nullable SaveResult> second = new AtomicReference<>();
            var closing = daemon("save whose step closes",
                    () -> second.set(writer.save(other, ATTESTATION, layout.key(), Map.of(), word(), attempt -> {
                        subscription.close();
                        closed.set(true);
                        return new SaveStep.Edits(List.of());
                    })), failures);
            boolean entered;
            boolean closingEnded;
            boolean listenerStillInside;
            try {
                first.start();
                entered = deadline.await(inside);
                closing.start();
                closingEnded = deadline.ended(closing);
                listenerStillInside = first.isAlive();
            } finally {
                release.countDown();
            }
            boolean firstEnded = deadline.ended(first);

            assertAll(
                    () -> assertTrue(entered, "the listener is inside its call, its subscription held"),
                    () -> assertTrue(closed.get(), "the step closed the subscription"),
                    () -> assertTrue(closingEnded && listenerStillInside,
                            "and its save ended while the listener was still inside its call"),
                    () -> assertInstanceOf(SaveResult.Saved.class, second.get(), () -> "that save: " + second.get()),
                    () -> assertTrue(firstEnded, "the first save ends once its listener returned"),
                    () -> assertEquals(List.of(), List.copyOf(failures), "no thread failed"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-6: a save and a finalize from a save step are refused with nothing written")
    void writesFromAStepAreRefused(@Remote LocalRemote remote) throws Exception {
        var layout = layout(remote.repository());

        try (var writer = open(remote)) {
            var author = draft(writer, layout);
            AtomicReference<@Nullable SaveResult> nestedSave = new AtomicReference<>();
            AtomicReference<@Nullable SaveResult> nestedFromStep = new AtomicReference<>();
            AtomicReference<@Nullable StoreResult<Version>> nestedFinalize = new AtomicReference<>();
            AtomicReference<@Nullable Map<String, ObjectId>> cloneBefore = new AtomicReference<>();
            AtomicReference<@Nullable Map<String, ObjectId>> cloneAfter = new AtomicReference<>();
            AtomicReference<@Nullable Map<String, ObjectId>> remoteBefore = new AtomicReference<>();
            AtomicReference<@Nullable Map<String, ObjectId>> remoteAfter = new AtomicReference<>();
            var calledAgain = new AtomicBoolean();

            var saved = writer.save(author, ATTESTATION, layout.key(), Map.of(), word(), attempt -> {
                cloneBefore.set(references(writer.repository()));
                remoteBefore.set(references(remote.repository()));
                nestedSave.set(writer.save(author, ATTESTATION, layout.key(), Map.of(), word()));
                nestedFromStep.set(writer.saveFromStep(author, ATTESTATION, layout.key(), word(), again -> {
                    calledAgain.set(true);
                    return new SaveStep.Edits(List.of());
                }));
                nestedFinalize.set(writer.finalizeVersion(author, ATTESTATION, layout.key()));
                cloneAfter.set(references(writer.repository()));
                remoteAfter.set(references(remote.repository()));
                return new SaveStep.Edits(List.of());
            });

            assertAll(
                    () -> assertEquals(new SaveResult.NotSaved(StoreOutcome.REFUSED, WRITE_REFUSED), nestedSave.get(),
                            "the save of the step is refused"),
                    () -> assertEquals(new SaveResult.NotSaved(StoreOutcome.REFUSED, WRITE_REFUSED),
                            nestedFromStep.get(), "its save from a step is refused"),
                    () -> assertEquals(StoreResult.of(StoreOutcome.REFUSED, WRITE_REFUSED), nestedFinalize.get(),
                            "and its finalize is refused"),
                    () -> assertEquals(Boolean.FALSE, calledAgain.get(), "the step of the nested save is not called"),
                    () -> assertEquals(cloneBefore.get(), cloneAfter.get(), "no reference of the clone moved"),
                    () -> assertEquals(remoteBefore.get(), remoteAfter.get(), "and none of the remote"),
                    () -> assertInstanceOf(SaveResult.Saved.class, saved, () -> "the outer save completes: " + saved));
        }
    }

    /**
     * Finding STORE-C-1, the contributor: thread 1 builds a snapshot of an index, whose contributor, holding the lock
     * of the indexes, fetches once thread 2 is inside its save step; that step, holding the transport lock, fetches
     * too. Without the refusal the fetch of the step emitted under the transport lock and waited for the lock of the
     * indexes, while the contributor waited for the transport lock.
     */
    @Test
    @DisplayName("GDR-STORE-6: a contributor that fetches beside a save step that fetches ends; the step is refused")
    void fetchingContributorAndFetchingStepEnd(@Remote LocalRemote remote) throws Exception {
        var layout = layout(remote.repository());
        var deadline = Deadline.in(TIMEOUT_SECONDS);
        var armed = new AtomicBoolean();
        var contributorInside = new CountDownLatch(1);
        var stepInside = new CountDownLatch(1);
        AtomicReference<@Nullable StoreResult<List<String>>> fromContributor = new AtomicReference<>();
        AtomicReference<@Nullable StoreResult<List<String>>> fromStep = new AtomicReference<>();
        AtomicReference<@Nullable SaveResult> saved = new AtomicReference<>();
        List<Throwable> failures = Collections.synchronizedList(new ArrayList<>());
        var writer = open(remote);
        // a deadlocked thread holds a lock of the clone, so the writer is closed only when both threads ended
        var bothEnded = false;

        try {
            IndexContributor<String> fetching = document -> {
                if (armed.compareAndSet(true, false)) {
                    contributorInside.countDown();
                    deadline.await(stepInside);
                    fromContributor.set(writer.fetch());
                }
                return document.key().id();
            };
            var index = value(StoreIndex.open(writer, Map.of(layout.key().collection(), fetching)));
            var author = draft(writer, layout);
            var snapshotting = daemon("snapshot", () -> index.snapshot(layout.main().name()), failures);
            var saving = daemon("save", () -> saved.set(writer.save(author, ATTESTATION, layout.key(), Map.of(),
                    word(), attempt -> {
                        // the step holds the shared side and the transport lock of its save
                        stepInside.countDown();
                        deadline.await(contributorInside);
                        fromStep.set(writer.fetch());
                        return new SaveStep.Edits(List.of());
                    })), failures);
            armed.set(true);

            snapshotting.start();
            assertTrue(deadline.await(contributorInside), "the contributor is called");
            saving.start();
            var snapshotEnded = deadline.ended(snapshotting);
            var saveEnded = deadline.ended(saving);
            bothEnded = snapshotEnded && saveEnded;

            assertAll(
                    () -> assertTrue(snapshotEnded && saveEnded, "both threads end within the deadline"),
                    () -> assertEquals(List.of(), failures, "and none threw"),
                    () -> assertEquals(FETCH_REFUSED, fromStep.get(), "the fetch of the step is refused"),
                    () -> assertInstanceOf(SaveResult.Saved.class, saved.get(), "its save completes"),
                    () -> assertTrue(Objects.requireNonNull(fromContributor.get()).isOk(),
                            "and the fetch of the contributor runs"));
            index.close();
        } finally {
            if (bothEnded) {
                writer.close();
            }
        }
    }

    /**
     * Finding STORE-C-1, the listener: thread 1 fetches a new commit of {@code main} and delivers it to a listener,
     * which, holding the lock of its subscription, fetches once thread 2 is inside its save step; that step, holding
     * the transport lock, fetches a further commit of {@code main}. Without the refusal the fetch of the step emitted
     * under the transport lock and waited for the lock of the subscription, while the listener waited for the
     * transport lock.
     */
    @Test
    @DisplayName("GDR-STORE-6: a listener that fetches beside a save step that fetches ends; the step is refused")
    void fetchingListenerAndFetchingStepEnd(@Remote LocalRemote remote) throws Exception {
        var layout = layout(remote.repository());
        var deadline = Deadline.in(TIMEOUT_SECONDS);
        var armed = new AtomicBoolean();
        var listenerInside = new CountDownLatch(1);
        var stepInside = new CountDownLatch(1);
        AtomicReference<@Nullable StoreResult<List<String>>> fromListener = new AtomicReference<>();
        AtomicReference<@Nullable StoreResult<List<String>>> fromStep = new AtomicReference<>();
        AtomicReference<@Nullable SaveResult> saved = new AtomicReference<>();
        List<String> delivered = Collections.synchronizedList(new ArrayList<>());
        List<Throwable> failures = Collections.synchronizedList(new ArrayList<>());
        var writer = open(remote);
        var bothEnded = false;

        try {
            var subscription = writer.subscribe(StoreReferences.MAIN, (branch, commitId) -> {
                delivered.add(commitId);
                if (armed.compareAndSet(true, false)) {
                    listenerInside.countDown();
                    deadline.await(stepInside);
                    fromListener.set(writer.fetch());
                }
            });
            var author = draft(writer, layout);
            var second = BranchHoldTest.commit(remote.repository(), StoreReferences.MAIN, null,
                    Map.of(layout.path(), word()), layout.main());
            AtomicReference<@Nullable ObjectId> third = new AtomicReference<>();
            var fetching = daemon("fetch", writer::fetch, failures);
            var saving = daemon("save", () -> saved.set(writer.save(author, ATTESTATION, layout.key(), Map.of(),
                    word(), attempt -> {
                        // a further commit of main, which the fetch of the step would move the branch to
                        third.set(commitOnMain(remote.repository(), layout, second));
                        stepInside.countDown();
                        fromStep.set(writer.fetch());
                        return new SaveStep.Edits(List.of());
                    })), failures);
            armed.set(true);

            fetching.start();
            assertTrue(deadline.await(listenerInside), "the listener is called with the fetched commit");
            saving.start();
            var fetchEnded = deadline.ended(fetching);
            var saveEnded = deadline.ended(saving);
            bothEnded = fetchEnded && saveEnded;

            assertAll(
                    () -> assertTrue(fetchEnded && saveEnded, "both threads end within the deadline"),
                    () -> assertEquals(List.of(), failures, "and none threw"),
                    () -> assertEquals(FETCH_REFUSED, fromStep.get(), "the fetch of the step is refused"),
                    () -> assertInstanceOf(SaveResult.Saved.class, saved.get(), "its save completes"),
                    () -> assertTrue(Objects.requireNonNull(fromListener.get()).isOk(),
                            "and the fetch of the listener runs"),
                    () -> assertEquals(List.of(second.name(), Objects.requireNonNull(third.get()).name()), delivered,
                            "the listener is handed every commit of main once, in order"));
            subscription.close();
        } finally {
            if (bothEnded) {
                writer.close();
            }
        }
    }

    private static ObjectId commitOnMain(Repository remote, Layout layout, ObjectId parent) {
        try {
            return BranchHoldTest.commit(remote, StoreReferences.MAIN, null, Map.of(layout.path(), word()), parent);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
