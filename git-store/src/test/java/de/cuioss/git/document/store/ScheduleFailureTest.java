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
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.Period;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;


import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.core.RemotePolicy;
import de.cuioss.git.document.store.DocumentCollection.Kind;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import org.eclipse.jgit.lib.CommitBuilder;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.RefUpdate;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.lib.TreeFormatter;
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The end of a periodic schedule of {@link StoreWriter} (GDR-STORE-9, GDR-STORE-15): a scheduled run that throws,
 * through a {@link CommitListener} on the periodic fetch or through the {@link AnchorProvider} on the periodic
 * anchoring, ends its schedule; the end is logged once ({@code GIT_STORE-116}) and {@link FetchSchedule#failure()} or
 * {@link AnchorSchedule#failure()} returns the thrown exception. A schedule that runs answers {@code failure()} empty
 * without blocking, and a due check handed over after a save that throws ends no schedule and logs no end.
 * <p>
 * The executor is a {@link ScheduledThreadPoolExecutor} that keeps the futures it hands out, so the test waits for the
 * end of a run on its future instead of sleeping. Names, ids, pseudonyms and contents are generated; the configuration
 * keys and the log identifier are the specified vocabulary and kept as literals.
 */
@EnableGeneratorController
@EnableTestLogger(rootLevel = TestLogLevel.TRACE)
@DisplayName("Schedule failure (GDR-STORE-9, GDR-STORE-15)")
class ScheduleFailureTest {

    /** The identifier of the warning that a schedule ended. */
    private static final String SCHEDULE_ENDED = GitStoreLogMessages.WARN.SCHEDULE_ENDED.resolveIdentifierString();

    /** The interval of a schedule the test lets run: short, so the first run starts at once. */
    private static final Duration SHORT = Duration.ofMillis(20);

    /** The interval of a schedule the test does not let run: longer than any test runs. */
    private static final Duration NEVER = Duration.ofHours(12);

    /** The checkpoint interval of every test. */
    private static final Duration INTERVAL = Duration.ofHours(1);

    /** The deadline of a wait for a run on the executor. */
    private static final Duration WAIT = Duration.ofSeconds(30);

    @TempDir
    Path temp;

    private final TestPersonDirectory persons = new TestPersonDirectory();

    private final CapturingExecutor executor = new CapturingExecutor();

    @AfterEach
    void stopExecutor() throws InterruptedException {
        executor.shutdownNow();
        assertTrue(executor.awaitTermination(WAIT.toSeconds(), TimeUnit.SECONDS), "the executor ends");
    }

    private static String word() {
        return Generators.strings("abcdefghijklmnopqrstuvwxyz", 12, 20).next();
    }

    private static String pseudonym() {
        return Generators.strings("abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789", 16, 24).next();
    }

    private static <V> V value(StoreResult<V> result) {
        assertTrue(result.isOk(), () -> "accepted: " + result.detail());
        return Objects.requireNonNull(result.value(), "a success carries its value");
    }

    /**
     * A single-thread executor that keeps the future of the periodic schedule and of every one-shot task, such as a
     * due check handed over after a save.
     */
    private static final class CapturingExecutor extends ScheduledThreadPoolExecutor {

        private final AtomicReference<@Nullable ScheduledFuture<?>> periodic = new AtomicReference<>();
        private final List<ScheduledFuture<?>> oneShots = new CopyOnWriteArrayList<>();

        CapturingExecutor() {
            super(1);
        }

        @Override
        public ScheduledFuture<?> scheduleWithFixedDelay(Runnable command, long initialDelay, long delay,
                TimeUnit unit) {
            var future = super.scheduleWithFixedDelay(command, initialDelay, delay, unit);
            periodic.set(future);
            return future;
        }

        @Override
        public ScheduledFuture<?> schedule(Runnable command, long delay, TimeUnit unit) {
            var future = super.schedule(command, delay, unit);
            oneShots.add(future);
            return future;
        }

        /** Waits until the periodic schedule ended by an exception and returns its cause. */
        Throwable awaitPeriodicFailure() {
            var future = Objects.requireNonNull(periodic.get(), "a schedule was registered");
            return awaitFailure(future);
        }

        /** Waits until the first one-shot task ended by an exception and returns its cause. */
        Throwable awaitOneShotFailure() {
            assertFalse(oneShots.isEmpty(), "a task was handed to the executor");
            return awaitFailure(oneShots.getFirst());
        }

        private static Throwable awaitFailure(ScheduledFuture<?> future) {
            var thrown = assertThrows(ExecutionException.class,
                    () -> future.get(WAIT.toSeconds(), TimeUnit.SECONDS), "the run ends by an exception");
            return Objects.requireNonNull(thrown.getCause(), "the exception of the run");
        }
    }

    /** A clock that stands still until a test moves it. */
    private static final class MovableClock extends Clock {

        private volatile Instant now;

        MovableClock(Instant start) {
            now = start;
        }

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    /** The writer under test with its alias and clock. */
    private record Fixture(StoreWriter writer, String alias, MovableClock clock) implements AutoCloseable {

        @Override
        public void close() {
            writer.close();
        }
    }

    private Fixture open(LocalRemote remote, @Nullable AnchorProvider provider, Duration fetchInterval,
            Duration retryInterval) {
        var alias = word();
        var storeRepository = new StoreRepository(alias, remote.uri().toString(), word(), null);
        var user = new TechnicalUser(word(), null, new UsernamePasswordCredentialsProvider(word(), word()));
        var clock = new MovableClock(Instant.ofEpochSecond(Generators.integers(1_000_000_000, 2_000_000_000).next()));
        Map<String, Object> tree = new LinkedHashMap<>();
        tree.put("save", Map.of("max-attempts", 3));
        tree.put("drafts", Map.of("expiry", Period.ofDays(Generators.integers(1, 90).next()).toString()));
        tree.put("fetch", Map.of("interval", fetchInterval.toString()));
        tree.put("signing", Map.of("key", word()));
        Map<String, Object> anchor = new LinkedHashMap<>();
        if (provider != null) {
            anchor.put("provider", provider.id());
        }
        anchor.put("checkpoint-interval", INTERVAL.toString());
        anchor.put("retry-interval", retryInterval.toString());
        tree.put("anchor", anchor);
        var configuration = value(StoreConfiguration.from(tree, RemotePolicy.localOnly()));
        var providers = new StoreProviders(TestKeys.ed25519().source(), persons, provider);
        var writer = value(StoreWriter.open(storeRepository, temp.resolve(word() + ".git"), user, configuration,
                List.of(), providers, new ScriptedRepositoryOperations(), clock));
        return new Fixture(writer, alias, clock);
    }

    /** Writes a commit holding one generated file onto a reference of a repository, forcing the reference. */
    private static ObjectId commit(Repository repository, String ref, ObjectId... parents) throws IOException {
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            var tree = new TreeFormatter();
            tree.append(word(), FileMode.REGULAR_FILE,
                    inserter.insert(Constants.OBJ_BLOB, word().getBytes(StandardCharsets.UTF_8)));
            var commit = new CommitBuilder();
            var ident = new PersonIdent(pseudonym(), "");
            commit.setTreeId(inserter.insert(tree));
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
        }
    }

    /** A per-document repository whose working branch forked from {@code main}, ready to save. */
    private static DocumentKey forked(Repository remote) throws IOException {
        var collection = value(DocumentCollection.of("c" + word(), Kind.PER_DOCUMENT));
        var key = value(DocumentKey.of(collection, Ulid.next()));
        var main = commit(remote, StoreReferences.MAIN);
        commit(remote, StoreReferences.target(key), main);
        return key;
    }

    private void save(StoreWriter writer, DocumentKey key) {
        var author = persons.caller(pseudonym());
        value(writer.draft(author, key,
                List.of(new GitTreeEdit.Put(word(), word().getBytes(StandardCharsets.UTF_8))), word()));
        assertInstanceOf(SaveResult.Saved.class, writer.save(author, Attestation.empty(), key, Map.of(), word()),
                "the save is saved");
    }

    @Test
    @DisplayName("GDR-STORE-9: a listener that throws on a periodic fetch ends the schedule, logged once and readable")
    void throwingListenerEndsFetchSchedule(@Remote LocalRemote remote) throws Exception {
        var main = commit(remote.repository(), StoreReferences.MAIN);
        var planted = new IllegalStateException(word());
        try (var fixture = open(remote, null, SHORT, NEVER)) {
            var subscription = fixture.writer().subscribe(StoreReferences.MAIN, (branch, commitId) -> {
                throw planted;
            });
            commit(remote.repository(), StoreReferences.MAIN, main);

            var schedule = fixture.writer().schedules().fetchPeriodically(executor);
            var cause = executor.awaitPeriodicFailure();
            subscription.close();

            assertAll(
                    () -> assertSame(planted, cause, "the listener's exception ended the run"),
                    () -> assertTrue(schedule.isDone(), "the schedule ended"),
                    () -> assertEquals(Optional.of(planted), schedule.failure(), "the schedule returns the exception"),
                    () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN, SCHEDULE_ENDED),
                    () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                            SCHEDULE_ENDED + ": The fetch schedule of repository " + fixture.alias()
                                    + " ended without completing"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-15: a provider that throws on a periodic due check ends the schedule, logged once and readable")
    void throwingProviderEndsAnchorSchedule(@Remote LocalRemote remote) throws Exception {
        var key = forked(remote.repository());
        var provider = new ScriptedAnchorProvider("a" + word());
        try (var fixture = open(remote, provider, NEVER, SHORT)) {
            save(fixture.writer(), key);
            fixture.clock().advance(INTERVAL.plusMinutes(1));
            provider.throwNext();

            var schedule = fixture.writer().schedules().anchorPeriodically(executor);
            var cause = executor.awaitPeriodicFailure();
            var failure = schedule.failure();

            assertAll(
                    () -> assertInstanceOf(IllegalStateException.class, cause, "the provider's exception ended the run"),
                    () -> assertEquals(ScriptedAnchorProvider.SCRIPTED, cause.getMessage(), "the scripted exception"),
                    () -> assertTrue(schedule.isDone(), "the schedule ended"),
                    () -> assertSame(cause, failure.orElseThrow(), "the schedule returns the exception"),
                    () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN, SCHEDULE_ENDED),
                    () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                            SCHEDULE_ENDED + ": The anchoring schedule of repository " + fixture.alias()
                                    + " ended without completing"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-15: a handed-over due check that throws ends no schedule and logs no end")
    void throwingHandedOverDueCheckLogsNoEnd(@Remote LocalRemote remote) throws Exception {
        var key = forked(remote.repository());
        var provider = new ScriptedAnchorProvider("a" + word());
        try (var fixture = open(remote, provider, NEVER, NEVER)) {
            var schedule = fixture.writer().schedules().anchorPeriodically(executor);
            fixture.clock().advance(INTERVAL.plusMinutes(1));
            provider.throwNext();

            save(fixture.writer(), key);
            var cause = executor.awaitOneShotFailure();

            assertAll(
                    () -> assertInstanceOf(IllegalStateException.class, cause,
                            "the handed-over due check ran into the provider's exception"),
                    () -> assertFalse(schedule.isDone(), "the schedule goes on"),
                    () -> assertEquals(Optional.empty(), schedule.failure(),
                            "a running schedule answers empty without blocking"),
                    () -> LogAsserts.assertNoLogMessagePresent(TestLogLevel.WARN, SCHEDULE_ENDED));
        }
    }

    @Test
    @DisplayName("GDR-STORE-9: a running or cancelled fetch schedule answers failure() empty")
    void runningOrCancelledFetchScheduleHasNoFailure(@Remote LocalRemote remote) throws Exception {
        commit(remote.repository(), StoreReferences.MAIN);
        try (var fixture = open(remote, null, NEVER, NEVER)) {
            var schedule = fixture.writer().schedules().fetchPeriodically(executor);

            var running = schedule.failure();
            var cancelled = schedule.cancel();
            var afterCancel = schedule.failure();

            assertAll(
                    () -> assertEquals(Optional.empty(), running, "a running schedule answers empty"),
                    () -> assertTrue(cancelled, "the schedule is cancelled"),
                    () -> assertTrue(schedule.isDone(), "a cancelled schedule ended"),
                    () -> assertEquals(Optional.empty(), afterCancel, "a cancelled schedule answers empty"),
                    () -> LogAsserts.assertNoLogMessagePresent(TestLogLevel.WARN, SCHEDULE_ENDED));
        }
    }
}
