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

import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledFuture;

/**
 * The schedule of the periodic fetch of a {@link StoreWriter} on the caller's executor (GDR-STORE-9), returned by
 * {@link StoreSchedules#fetchPeriodically}.
 * <p>
 * It wraps the {@link ScheduledFuture} that {@code ScheduledExecutorService.scheduleWithFixedDelay} returns (Java SE 21
 * API), so the store exposes no wildcard type, and offers the operations a caller needs: ending the schedule, telling
 * whether it ended and reading why it ended. A run that throws, for example through an exception of a
 * {@link CommitListener} or an {@link IndexContributor}, ends the schedule; the store logs that once
 * ({@code GIT_STORE-116}) and {@link #failure()} returns the exception.
 *
 * @since 0.1
 */
public final class FetchSchedule {

    private final ScheduledFuture<?> future;

    /**
     * Wraps the future of a schedule.
     *
     * @param future the future of the schedule
     * @throws NullPointerException if {@code future} is {@code null}
     */
    FetchSchedule(ScheduledFuture<?> future) {
        this.future = Objects.requireNonNull(future, "future");
    }

    /**
     * Ends the schedule: no further fetch starts; a fetch that is running is not interrupted and completes.
     *
     * @return {@code false} when the schedule had ended already, {@code true} otherwise
     */
    public boolean cancel() {
        return future.cancel(false);
    }

    /**
     * Tells whether the schedule ended, by {@link #cancel()} or by its executor, which for example cancels it on
     * shutdown.
     *
     * @return whether no further fetch will start
     */
    public boolean isDone() {
        return future.isDone();
    }

    /**
     * Returns the exception that ended the schedule, without blocking.
     *
     * @return the exception a run threw, which ended the schedule; empty while the schedule runs, and when it was
     *         cancelled, by {@link #cancel()} or by its executor
     * @since 0.1
     */
    public Optional<Throwable> failure() {
        return failureOf(future);
    }

    /**
     * Reads the exception that ended a schedule from its future (Java SE 21 {@link Future}): empty while the future is
     * not done or when it was cancelled; otherwise the cause of the {@link ExecutionException} {@link Future#get()}
     * throws for a future whose task threw. A future of {@code scheduleWithFixedDelay} completes normally never, so a
     * done future that was not cancelled always threw. {@code get()} is called only on a done future, which it does not
     * wait for, so it never blocks on a running schedule and cannot be interrupted while waiting.
     *
     * @param future the future of a schedule
     * @return the exception that ended the schedule, or empty
     * @throws IllegalStateException never for a done future; it wraps an {@link InterruptedException}, which
     *                               {@code get()} declares only for a wait it does not do here
     */
    static Optional<Throwable> failureOf(Future<?> future) {
        if (!future.isDone() || future.isCancelled()) {
            return Optional.empty();
        }
        try {
            future.get();
            return Optional.empty();
        } catch (ExecutionException e) {
            return Optional.ofNullable(e.getCause());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("a done future was waited for", e);
        }
    }

    /**
     * Renders whether the schedule ended.
     *
     * @return the rendering
     */
    @Override
    public String toString() {
        return "FetchSchedule[done=" + isDone() + "]";
    }
}
