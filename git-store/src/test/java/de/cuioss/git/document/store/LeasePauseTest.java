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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.SplittableRandom;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The default pause between lost-lease attempts (GDR-STORE-3, GDR-STORE-6): its bound per lost attempt, the total
 * bound of the largest {@code save.max-attempts}, the jitter within the bound, all computed without sleeping, and the
 * interrupt flag of an interrupted pause.
 * <p>
 * The documented constants (20 ms, 1000 ms, 94.26 s for 100 attempts) are the contract of the specification and kept
 * as literals; the lost-attempt counts and the seeds of the jitter are generated.
 */
@EnableGeneratorController
@DisplayName("LeasePause (GDR-STORE-3, GDR-STORE-6)")
class LeasePauseTest {

    @Test
    @DisplayName("GDR-STORE-3: the bound starts at 20 ms and doubles per lost attempt up to 1000 ms")
    void boundDoublesUpToTheCap() {
        var lostAttempts = Generators.integers(7, 1_000).next();

        assertAll(
                () -> assertEquals(20, LeasePause.maximumDelayMillis(1), "first lost attempt"),
                () -> assertEquals(40, LeasePause.maximumDelayMillis(2), "doubled"),
                () -> assertEquals(640, LeasePause.maximumDelayMillis(6), "the last bound below the cap"),
                () -> assertEquals(1000, LeasePause.maximumDelayMillis(7), "capped"),
                () -> assertEquals(1000, LeasePause.maximumDelayMillis(lostAttempts), "capped for any later count"),
                () -> assertEquals(1000, LeasePause.maximumDelayMillis(Integer.MAX_VALUE), "no overflow"));
    }

    @Test
    @DisplayName("GDR-STORE-3: the 99 pauses of 100 attempts together last at most 94.26 s")
    void totalBoundOfTheLargestAttempts() {
        long sum = 0;
        for (int lost = 1; lost < 100; lost++) {
            sum += LeasePause.maximumDelayMillis(lost);
        }
        long total = sum;

        assertAll(
                () -> assertEquals(94_260, LeasePause.MAX_TOTAL_MILLIS, "the documented bound"),
                () -> assertEquals(LeasePause.MAX_TOTAL_MILLIS, LeasePause.maximumTotalMillis(100),
                        "the bound of 100 attempts"),
                () -> assertEquals(total, LeasePause.maximumTotalMillis(100), "the sum of the 99 bounds"),
                () -> assertEquals(0, LeasePause.maximumTotalMillis(1), "one attempt never pauses"));
    }

    @Test
    @DisplayName("GDR-STORE-3: every pause lies between half the bound and the bound")
    void jitterStaysWithinTheBound() {
        var random = new SplittableRandom(Generators.longs().next());

        for (int lost = 1; lost < 100; lost++) {
            long bound = LeasePause.maximumDelayMillis(lost);
            long delay = LeasePause.delayMillis(lost, random);
            int attempt = lost;
            assertTrue(delay >= bound / 2 && delay <= bound,
                    () -> "pause " + delay + " ms after lost attempt " + attempt + " within [" + bound / 2 + ", "
                            + bound + "]");
        }
    }

    @Test
    @DisplayName("GDR-STORE-3: a lost-attempt count or an attempt count below 1 is refused")
    void countBelowOneIsRefused() {
        var below = Generators.integers(Integer.MIN_VALUE, 0).next();

        assertAll(
                () -> assertThrows(IllegalArgumentException.class, () -> LeasePause.maximumDelayMillis(below)),
                () -> assertThrows(IllegalArgumentException.class, () -> LeasePause.maximumTotalMillis(below)));
    }

    @Test
    @DisplayName("GDR-STORE-3: an interrupted pause answers false and sets the interrupt flag again")
    void interruptedPauseRestoresTheFlag() {
        Thread.currentThread().interrupt();
        boolean resumed;
        boolean flagged;
        try {
            resumed = LeasePause.backoff().pause(Generators.integers(1, 100).next());
        } finally {
            flagged = Thread.interrupted();
        }

        boolean ran = resumed;
        boolean interrupted = flagged;
        assertAll(
                () -> assertFalse(ran, "the next attempt must not start"),
                () -> assertTrue(interrupted, "the interrupt flag is set again"));
    }
}
