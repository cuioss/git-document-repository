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

import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * What one run of {@link StoreWriter#expireDrafts} did (GDR-STORE-7): the drafts it deleted, the drafts it could not
 * read and kept, and the steps it did not complete. A run that deleted a draft answers with its report whatever came
 * after the delete, so the caller always learns the names; {@link #complete()} tells whether anything is left for a
 * later run.
 * <p>
 * The report names draft references, which hold the pseudonym of their user, and no other value: no path, no content
 * and no message of an exception.
 *
 * @param deleted    the full names of the deleted draft references, sorted, possibly none
 * @param unreadable the number of drafts whose commit could not be read; each is kept, and stays until its user
 *                   discards it ({@link StoreWriter#discardDraft}) or an operator removes its reference
 * @param undone     the steps the run did not complete, possibly none
 * @since 0.1
 */
public record ExpiryReport(List<String> deleted, int unreadable, Set<Undone> undone) {

    /**
     * A step of the expiry that a run did not complete. The steps run in the order of the constants; a step that
     * cannot read or delete its references ends the run, so every later step is undone with it.
     *
     * @since 0.1
     */
    public enum Undone {

        /**
         * The stale drafts: they could not be listed or a delete failed, so the drafts after it in name order were not
         * looked at, or a stale draft stayed locked and is kept.
         */
        DRAFTS,

        /**
         * The records of applied drafts whose draft is gone: they could not be listed or one could not be deleted, or
         * one stayed locked and is kept.
         */
        RECORDS,

        /** The stale uploads: they could not be listed or deleted, or one stayed locked by another process. */
        UPLOADS,

        /**
         * The garbage collection: it failed, or it did not run because another collection held {@code gc.pid} or an
         * earlier step ended the run. The objects of the deleted references stay until a later run collects them.
         */
        COLLECTION
    }

    /**
     * Copies the names and the steps.
     *
     * @throws NullPointerException     if {@code deleted}, one of its names or {@code undone} is {@code null}
     * @throws IllegalArgumentException if {@code unreadable} is negative
     */
    public ExpiryReport {
        deleted = List.copyOf(Objects.requireNonNull(deleted, "deleted"));
        Objects.requireNonNull(undone, "undone");
        if (unreadable < 0) {
            throw new IllegalArgumentException("unreadable: negative");
        }
        undone = undone.isEmpty() ? Set.of() : Collections.unmodifiableSet(EnumSet.copyOf(undone));
    }

    /**
     * Tells whether the run did everything: every draft was read and every step completed.
     *
     * @return {@code false} when a draft could not be read or a step is undone, so a later run has work left
     */
    public boolean complete() {
        return unreadable == 0 && undone.isEmpty();
    }
}
