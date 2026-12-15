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
import java.util.concurrent.ScheduledExecutorService;

/**
 * The periodic work of a {@link StoreWriter} on the caller's executor: the periodic fetch (GDR-STORE-9) and the
 * periodic due check of the anchoring (GDR-STORE-17), reached through {@link StoreWriter#schedules()}. The writer
 * starts no thread of its own: both run on the executor of the caller.
 *
 * @since 0.1
 */
public final class StoreSchedules {

    private final CloneSchedules schedules;

    /**
     * Wraps the schedules of an opened clone.
     *
     * @param schedules the schedules of the clone
     * @throws NullPointerException if {@code schedules} is {@code null}
     */
    StoreSchedules(CloneSchedules schedules) {
        this.schedules = Objects.requireNonNull(schedules, "schedules");
    }

    /**
     * Schedules {@link StoreWriter#fetch()} on the caller's executor at {@code fetch.interval} of the configuration,
     * the first run one interval from now and every next one an interval after the previous one ended (GDR-STORE-9).
     * The writer starts no thread of its own. A fetch that returns a non-success is logged ({@code GIT_STORE-107}) with
     * the alias and the outcome, and the schedule goes on. An exception of a run, one of an {@link IndexContributor} or
     * a {@link CommitListener} included, is not caught: it reaches the executor, and a
     * {@link ScheduledExecutorService} runs no further run of a schedule whose run threw, so the schedule ends. That
     * end is logged once ({@code GIT_STORE-116}) with the alias and without the exception, which
     * {@link FetchSchedule#failure()} returns. Otherwise the schedule ends when the caller cancels the returned
     * {@link FetchSchedule} or shuts the executor down, which the caller does before it closes the writer.
     *
     * @param executor the executor of the caller
     * @return the schedule, to cancel it and to read whether and why it ended
     * @throws NullPointerException                            if {@code executor} is {@code null}
     * @throws java.util.concurrent.RejectedExecutionException if the executor refuses the schedule
     */
    public FetchSchedule fetchPeriodically(ScheduledExecutorService executor) {
        Objects.requireNonNull(executor, "executor");
        return schedules.fetchPeriodically(executor);
    }

    /**
     * Schedules the due check of {@link StoreWriter#anchor()} on the caller's executor at
     * {@code anchor.retry-interval}, the first run one interval from now, and registers the executor for the due checks
     * that follow every save, finalize and fetch of the writer: those are handed to the executor once the operation
     * released every lock, coalesced while one is waiting, so a slow, refusing or throwing provider never delays or
     * fails the operation. The writer starts no thread of its own; a due check that returns a non-success is logged and
     * the schedule goes on. An exception of a due check, one of the {@link AnchorProvider} included, is not caught: it
     * reaches the executor, and a {@link ScheduledExecutorService} runs no further run of a schedule whose run threw,
     * so the schedule ends. That end is logged once ({@code GIT_STORE-116}) with the alias and without the exception,
     * which {@link AnchorSchedule#failure()} returns. A due check handed over after an operation is no run of the
     * schedule: it hands its exception to the executor that ran it, ends no schedule and logs no end. The caller
     * cancels the returned {@link AnchorSchedule} or shuts the executor down before it closes the writer.
     *
     * @param executor the executor of the caller
     * @return the schedule, to cancel it and to read whether and why it ended
     * @throws NullPointerException                            if {@code executor} is {@code null}
     * @throws java.util.concurrent.RejectedExecutionException if the executor refuses the schedule
     */
    public AnchorSchedule anchorPeriodically(ScheduledExecutorService executor) {
        Objects.requireNonNull(executor, "executor");
        return schedules.anchorPeriodically(executor);
    }
}
