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

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * A hand-written test double of {@link LeasePause}: it records the lost-attempt count of every call and never sleeps,
 * so a test that loses a lease on purpose does not wait for the backoff of {@link LeasePause#backoff()}. Optionally it
 * behaves like an interrupted pause at one lost-attempt count: it sets the interrupt flag of the calling thread and
 * answers {@code false}, as the default does when its sleep is interrupted, and optionally it runs an action inside
 * every pause ({@link #runDuring}). The double is safe for use by several threads.
 */
final class RecordingLeasePause implements LeasePause {

    private final List<Integer> calls = new CopyOnWriteArrayList<>();
    private final int interruptedAt;

    private RecordingLeasePause(int interruptedAt) {
        this.interruptedAt = interruptedAt;
    }

    /**
     * Returns a pause that records every call and lets every next attempt start.
     *
     * @return the pause
     */
    static RecordingLeasePause recording() {
        return new RecordingLeasePause(0);
    }

    /**
     * Returns a pause that records every call and is interrupted at one lost-attempt count.
     *
     * @param lostAttempts the lost-attempt count of the interrupted call, at least 1
     * @return the pause
     */
    static RecordingLeasePause interruptedAt(int lostAttempts) {
        return new RecordingLeasePause(lostAttempts);
    }

    /** What runs inside every pause, before it ends; nothing by default. */
    private volatile Runnable during = () -> {
    };

    /**
     * Sets what runs inside every later pause, on the pausing thread, before the pause ends: a test that closes the
     * writer while a save or finalize sleeps between two attempts.
     *
     * @param action the action
     */
    void runDuring(Runnable action) {
        during = action;
    }

    @Override
    public boolean pause(int lostAttempts) {
        calls.add(lostAttempts);
        during.run();
        if (lostAttempts == interruptedAt) {
            Thread.currentThread().interrupt();
            return false;
        }
        return true;
    }

    /** @return the lost-attempt count of every call, in order */
    List<Integer> calls() {
        return List.copyOf(calls);
    }
}
