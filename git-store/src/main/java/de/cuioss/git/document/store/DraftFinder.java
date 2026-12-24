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
import java.util.Objects;

/**
 * The draft search of a writer (GDR-STORE-25): the {@link Finder} of the drafts of one user (GDR-STORE-2) over the
 * query record {@link DraftQuery}, obtained from {@link StoreWriter#draftFinder()}. It reads the draft references of
 * the clone on every call, under the shared side of the maintenance lock, and keeps nothing between two calls; it
 * answers for the repository of its writer only.
 *
 * @since 0.1
 */
public final class DraftFinder implements Finder<Draft, DraftQuery> {

    private final CloneWrites writes;

    DraftFinder(CloneWrites writes) {
        this.writes = Objects.requireNonNull(writes, "writes");
    }

    /**
     * Returns the drafts kept under the pseudonym of the query.
     *
     * @param query the query record; its pseudonym is never logged or named in a detail
     * @return {@link StoreOutcome#OK} with the drafts, possibly none, in key order: by the name of the collection,
     *         then by the id; a reference below the drafts of the user whose tip is no commit is no draft and is left
     *         out. {@link StoreOutcome#MALFORMED} with the detail {@code pseudonym: invalid} for a pseudonym outside
     *         {@code [A-Za-z0-9-]+}. {@link StoreOutcome#UNAVAILABLE} when the drafts cannot be answered: with the
     *         detail {@code drafts: the writer is closed} after {@link StoreWriter#close()}, and with
     *         {@code drafts: } and the class of the exception when a draft reference or a draft commit cannot be read
     * @throws NullPointerException if {@code query} is {@code null}
     */
    @Override
    public StoreResult<List<Draft>> find(DraftQuery query) {
        return writes.findDrafts(query);
    }

    /**
     * Returns a text form that names the type only.
     *
     * @return {@code DraftFinder}
     */
    @Override
    public String toString() {
        return "DraftFinder";
    }
}
