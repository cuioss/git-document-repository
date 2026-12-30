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

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;


import de.cuioss.git.document.core.RepositoryOperations;
import de.cuioss.tools.logging.CuiLogger;
import org.jspecify.annotations.Nullable;

/**
 * The fetch and the schedules of one opened clone ({@link StoreClone}): the fetch with its mirror and the emission of
 * the moved references, the periodic fetch, the due check of the anchoring on demand and on the caller's schedule, and
 * the coalescing trigger that hands one due check to the registered schedule after a save, a finalize or a fetch. The
 * locks and their order are those {@link StoreWriter} documents; this class adds none.
 * <p>
 * The two scheduled runners, the periodic fetch and the scheduled due check of the anchoring, catch nothing: the fetch
 * and the due check report every expected failure as a result, which the runner logs and after which the schedule goes
 * on. An exception, one of a {@link CommitListener}, an {@link IndexContributor} or an {@link AnchorProvider} included,
 * propagates to the caller's executor, and a {@link ScheduledExecutorService} ends a schedule whose run threw, keeping
 * the exception in the schedule's future. So that the end is never unseen, each scheduled run executes its body in a
 * {@code try}/{@code finally} with a completion flag: a {@code finally} that sees the run not completed logs once
 * ({@code GIT_STORE-116}) that the fetch or the anchoring schedule of the alias ended, without the exception, which a
 * {@code finally} does not see; the caller reads it from {@link FetchSchedule#failure()} or
 * {@link AnchorSchedule#failure()}. A due check handed over after a save, a finalize or a fetch is no scheduled run: it
 * runs the plain due check, logs no end of a schedule and hands its exception to the executor that ran it. A
 * handed-over due check of a closed clone does not run, and every due check reads the closed flag of the clone under
 * the anchoring lock that {@link StoreClone#close()} takes ({@link AnchorEngine#dueCheck}).
 */
final class CloneSchedules {

    private static final CuiLogger LOGGER = new CuiLogger(CloneSchedules.class);

    /** The schedule of the periodic fetch, as {@code GIT_STORE-116} names it. */
    static final String FETCH_SCHEDULE = "fetch";

    /**
     * The detail of a fetch from a thread that holds a lock of the clone: a save step or an anchor provider call that
     * called {@link StoreWriter#fetch()} inside the operation that called it.
     */
    static final String FETCH_IN_CALLBACK = "fetch: refused inside a callback that holds a lock of the clone";

    /** The schedule of the periodic anchoring, as {@code GIT_STORE-116} names it. */
    static final String ANCHORING = "anchoring";

    private final ExplicitSave.Clone clone;
    private final Transport transport;
    private final StoreEvents events;
    private final AnchorEngine anchors;
    private final AtomicBoolean closed;
    private final BranchHold hold;

    /**
     * The registration of the schedule whose executor runs the due checks after a save, a finalize or a fetch;
     * {@code null} until a schedule is registered and after it was cancelled.
     */
    private final AtomicReference<@Nullable Registration> anchorRegistration = new AtomicReference<>();

    /**
     * What the clone fetches with.
     *
     * @param operations    the repository operations of {@code git-core}
     * @param user          the technical user, holder of the credentials of every fetch
     * @param fetchInterval the interval of the periodic fetch ({@code fetch.interval})
     * @param retryInterval the interval of the periodic due check of the anchoring ({@code anchor.retry-interval})
     */
    record Transport(RepositoryOperations operations, TechnicalUser user, Duration fetchInterval,
    Duration retryInterval) {

        /**
         * Checks the components.
         *
         * @param operations    the repository operations
         * @param user          the technical user
         * @param fetchInterval the interval of the periodic fetch
         * @param retryInterval the interval of the periodic due check
         * @throws NullPointerException if a component is {@code null}
         */
        Transport {
            Objects.requireNonNull(operations, "operations");
            Objects.requireNonNull(user, "user");
            Objects.requireNonNull(fetchInterval, "fetchInterval");
            Objects.requireNonNull(retryInterval, "retryInterval");
        }
    }

    /**
     * Creates the schedules of a clone.
     *
     * @param clone     the opened bare clone with its locks
     * @param transport what the clone fetches with
     * @param events    the notification seam of the clone
     * @param anchors   the anchoring engine of the clone
     * @param closed    the closed flag of the clone, set by {@link StoreClone#close()} under the anchoring lock
     * @param hold      the hold of the branches of the clone, through which every fetch runs (GDR-STORE-26)
     * @throws NullPointerException if an argument is {@code null}
     */
    CloneSchedules(ExplicitSave.Clone clone, Transport transport, StoreEvents events, AnchorEngine anchors,
            AtomicBoolean closed, BranchHold hold) {
        this.clone = Objects.requireNonNull(clone, "clone");
        this.transport = Objects.requireNonNull(transport, "transport");
        this.events = Objects.requireNonNull(events, "events");
        this.anchors = Objects.requireNonNull(anchors, "anchors");
        this.closed = Objects.requireNonNull(closed, "closed");
        this.hold = Objects.requireNonNull(hold, "hold");
    }

    /**
     * Fetches the remote under the shared side of the maintenance lock and the transport lock, then hands the moved
     * references to the events; see {@link StoreWriter#fetch}.
     */
    StoreResult<List<String>> fetch() {
        return fetch(null);
    }

    /**
     * Fetches as {@link #fetch()} does; see {@link StoreWriter#fetchFor(Predicate)}. A fetch from a thread that holds a
     * lock of the clone ({@link RepositoryGuard#insideCallback()}), inside a save step or an anchor provider call, is
     * refused before anything is fetched: its emission would wait for the lock of an index or a subscription under
     * the transport lock of the operation that called it, whose holder may wait for the transport lock.
     *
     * @param uses whether the caller uses a branch, by its full name; {@code null} for a caller that uses them all
     * @return the result of the fetch, or {@link StoreOutcome#REFUSED} with {@value #FETCH_IN_CALLBACK}
     */
    StoreResult<List<String>> fetch(@Nullable Predicate<String> uses) {
        List<StoreEvents.Update> updates = new ArrayList<>();
        RepositoryGuard guard = clone.guard();
        if (guard.insideCallback()) {
            return StoreResult.of(StoreOutcome.REFUSED, FETCH_IN_CALLBACK);
        }
        // read under the transport lock, with the fetch it tells of: a later fetch of another thread sets it anew
        var atBranches = new AtomicBoolean();
        StoreResult<List<String>> result;
        // emitted once the locks are released, also when the predicate of the caller throws: what the fetch moved
        // by then reaches the indexes and the listeners
        try (var _ = events.emission(updates)) {
            result = guard.shared(() -> guard.transport(() -> {
                StoreResult<List<String>> mirrored = mirror(updates, uses);
                atBranches.set(hold.endedAtBranches());
                return mirrored;
            }));
        }
        // a fetch that ended at the faults of branches alone fetched every other branch: the versions are still due
        if (result.isOk() || atBranches.get()) {
            triggerDueCheck();
        }
        return result;
    }

    /**
     * Fetches through the hold of the clone, which moves every branch to its checked tip (GDR-STORE-26).
     */
    private StoreResult<List<String>> mirror(List<StoreEvents.Update> updates, @Nullable Predicate<String> uses) {
        StoreResult<Boolean> fetched = uses == null ? hold.fetch(updates) : hold.fetchFor(updates, uses);
        if (!fetched.isOk()) {
            return new StoreResult<>(fetched.outcome(), null, fetched.detail());
        }
        return StoreResult.ok(updates.stream().map(StoreEvents.Update::ref).sorted().distinct().toList());
    }

    /** Schedules the fetch on the caller's executor; see {@link StoreSchedules#fetchPeriodically}. */
    FetchSchedule fetchPeriodically(ScheduledExecutorService executor) {
        long interval = nanos(transport.fetchInterval());
        return new FetchSchedule(
                executor.scheduleWithFixedDelay(this::periodicFetch, interval, interval, TimeUnit.NANOSECONDS));
    }

    /**
     * One run of the periodic fetch. A fetch that failed is a result, logged with its outcome, and the schedule goes
     * on; an exception, one of a {@link CommitListener} or an {@link IndexContributor} included, is not caught: the
     * {@code finally} logs that the schedule ended ({@code GIT_STORE-116}) and the exception propagates to the
     * executor, which ends the schedule and keeps it for {@link FetchSchedule#failure()}.
     */
    private void periodicFetch() {
        boolean completed = false;
        try {
            var fetched = fetch();
            if (!fetched.isOk()) {
                LOGGER.warn(GitStoreLogMessages.WARN.PERIODIC_FETCH_FAILED, clone.alias(),
                        StoreResult.name(fetched.outcome()));
            }
            completed = true;
        } finally {
            if (!completed) {
                LOGGER.warn(GitStoreLogMessages.WARN.SCHEDULE_ENDED, FETCH_SCHEDULE, clone.alias());
            }
        }
    }

    /** Runs one due check of the anchoring on the calling thread; see {@link StoreWriter#anchor()}. */
    StoreResult<StoreWriter.Anchoring> anchor() {
        return anchors.dueCheck(closed::get);
    }

    /**
     * Schedules the due check of the anchoring on the caller's executor at {@code anchor.retry-interval} and registers
     * the executor for the due checks after a save, a finalize or a fetch; see {@link StoreSchedules#anchorPeriodically}.
     * The executor is registered only once the schedule exists: when it refuses the schedule, the refusal propagates
     * and the schedule registered before stays in effect.
     */
    AnchorSchedule anchorPeriodically(ScheduledExecutorService executor) {
        var registration = new Registration(executor);
        long interval = nanos(transport.retryInterval());
        ScheduledFuture<?> future = executor.scheduleWithFixedDelay(this::scheduledAnchoring, interval, interval,
                TimeUnit.NANOSECONDS);
        anchorRegistration.set(registration);
        return new AnchorSchedule(future, () -> end(registration));
    }

    /**
     * Ends a registration: a due check it handed over and that has not started yet does not run, and the registration
     * is removed unless a later schedule replaced it already.
     */
    private void end(Registration registration) {
        registration.ended = true;
        anchorRegistration.compareAndSet(registration, null);
    }

    /**
     * Hands one due check to the executor of the registered schedule after the locks of a save, a finalize or a fetch
     * were released; a trigger while one is handed over through the same registration and not started yet coalesces
     * with it. Without a registration or a provider nothing happens, a handed-over due check whose registration ended
     * or whose clone was closed before it started does not run, and a refusal of the executor is ignored: the next
     * trigger or the schedule retries. A handed-over due check that its executor discards never clears the flag of its
     * registration, so it holds back only the triggers of that registration, never those of a later schedule.
     */
    void triggerDueCheck() {
        Registration registration = anchorRegistration.get();
        if (registration == null || !anchors.active() || !registration.queued.compareAndSet(false, true)) {
            return;
        }
        try {
            registration.executor.execute(() -> {
                registration.queued.set(false);
                if (!registration.ended && !closed.get()) {
                    anchors.dueCheck(closed::get);
                }
            });
        } catch (RejectedExecutionException e) {
            registration.queued.set(false);
            LOGGER.debug("The executor refused the due check of the anchoring");
        }
    }

    /**
     * The registration of one schedule of the due check: its identity is the token that only its own schedule
     * removes, whatever executor a later schedule uses.
     */
    private static final class Registration {

        private final Executor executor;

        /**
         * Whether a due check is handed to the executor through this registration and has not started yet, so further
         * triggers coalesce with it.
         */
        private final AtomicBoolean queued = new AtomicBoolean();

        /** Whether the schedule was cancelled; a due check it handed over and that has not started yet then ends. */
        private volatile boolean ended;

        Registration(Executor executor) {
            this.executor = executor;
        }
    }

    /**
     * One scheduled run of the anchoring, the command of {@link #anchorPeriodically}. An expected failure is a result of
     * the due check ({@link AnchorEngine} logs it); an exception, one of an {@link AnchorProvider} included, is not
     * caught: the {@code finally} logs that the schedule ended ({@code GIT_STORE-116}) and the exception propagates to
     * the executor, which ends the schedule and keeps it for {@link AnchorSchedule#failure()}.
     */
    private void scheduledAnchoring() {
        boolean completed = false;
        try {
            anchors.dueCheck(closed::get);
            completed = true;
        } finally {
            if (!completed) {
                LOGGER.warn(GitStoreLogMessages.WARN.SCHEDULE_ENDED, ANCHORING, clone.alias());
            }
        }
    }

    private static long nanos(Duration duration) {
        try {
            return duration.toNanos();
        } catch (ArithmeticException e) {
            return Long.MAX_VALUE;
        }
    }
}
