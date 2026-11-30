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

import java.util.concurrent.ThreadLocalRandom;
import java.util.random.RandomGenerator;

/**
 * The pause between two attempts of a save or a release after the push lost its lease (GDR-STORE-3, GDR-STORE-6), so
 * a remote whose lease keeps being refused, for example by a stale {@code .lock} file {@code git-core} reports as a
 * lost lease, is not retried back to back. {@link ExplicitSave} and {@link DocumentRelease} call it after an attempt
 * lost its lease and before the next one, never after the last attempt, and outside the transport lock of the clone,
 * so a fetch or another operation's attempt runs meanwhile; the maintenance lock, and for a save the lock of its draft,
 * stay held.
 * <p>
 * The default, {@link #backoff()}, waits at most {@value #BASE_MILLIS} ms after the first lost attempt and doubles
 * that bound per further lost attempt up to {@value #CAP_MILLIS} ms, and waits a random time between half the bound
 * and the bound (jitter), so two writers that lost to each other do not retry in step. For the largest
 * {@code save.max-attempts}, 100, the 99 pauses of a save or release together last at most {@value #MAX_TOTAL_MILLIS}
 * ms ({@link #maximumTotalMillis(int)}).
 * <p>
 * The pause is a seam: the tests of the package pass one that records the calls and never sleeps.
 */
@FunctionalInterface
interface LeasePause {

    /** The bound of the pause after the first lost attempt, in milliseconds. */
    long BASE_MILLIS = 20;

    /** The largest bound of one pause, in milliseconds. */
    long CAP_MILLIS = 1000;

    /** The bound of all pauses of 100 attempts, the largest {@code save.max-attempts}, in milliseconds. */
    long MAX_TOTAL_MILLIS = 94_260;

    /**
     * Pauses after a lost lease, before the next attempt.
     *
     * @param lostAttempts the number of attempts that lost their lease so far, at least 1
     * @return {@code true} when the pause ran its time and the next attempt may start; {@code false} when the thread
     *         was interrupted, whose interrupt flag is then set again, so the caller ends its attempts
     */
    boolean pause(int lostAttempts);

    /**
     * Returns the default pause: the bounded backoff with jitter described on this type, sleeping on the calling
     * thread.
     *
     * @return the default pause
     */
    static LeasePause backoff() {
        return lostAttempts -> {
            try {
                Thread.sleep(delayMillis(lostAttempts, ThreadLocalRandom.current()));
                return true;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        };
    }

    /**
     * Returns the bound of the pause after a number of lost attempts: {@value #BASE_MILLIS} ms doubled per lost
     * attempt after the first, at most {@value #CAP_MILLIS} ms.
     *
     * @param lostAttempts the number of attempts that lost their lease so far, at least 1
     * @return the bound in milliseconds
     * @throws IllegalArgumentException if {@code lostAttempts} is less than 1
     */
    static long maximumDelayMillis(int lostAttempts) {
        if (lostAttempts < 1) {
            throw new IllegalArgumentException("lostAttempts must be at least 1, was " + lostAttempts);
        }
        // the doubling reaches the cap after six lost attempts; the shift is bounded so it never overflows
        int doublings = Math.min(lostAttempts - 1, 16);
        return Math.min(CAP_MILLIS, BASE_MILLIS << doublings);
    }

    /**
     * Returns the pause after a number of lost attempts: a random time between half the bound
     * ({@link #maximumDelayMillis(int)}) and the bound, both included.
     *
     * @param lostAttempts the number of attempts that lost their lease so far, at least 1
     * @param random       the source of the jitter
     * @return the pause in milliseconds
     * @throws IllegalArgumentException if {@code lostAttempts} is less than 1
     */
    static long delayMillis(int lostAttempts, RandomGenerator random) {
        long bound = maximumDelayMillis(lostAttempts);
        return random.nextLong(bound / 2, bound + 1);
    }

    /**
     * Returns the bound of all pauses of a save or release of a number of attempts: the sum of
     * {@link #maximumDelayMillis(int)} over the pauses between them, one fewer than the attempts.
     *
     * @param attempts the attempts of a save or release, at least 1
     * @return the bound in milliseconds
     * @throws IllegalArgumentException if {@code attempts} is less than 1
     */
    static long maximumTotalMillis(int attempts) {
        if (attempts < 1) {
            throw new IllegalArgumentException("attempts must be at least 1, was " + attempts);
        }
        long total = 0;
        for (int lost = 1; lost < attempts; lost++) {
            total += maximumDelayMillis(lost);
        }
        return total;
    }
}
