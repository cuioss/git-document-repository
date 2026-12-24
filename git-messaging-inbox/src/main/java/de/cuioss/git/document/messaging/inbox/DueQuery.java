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
package de.cuioss.git.document.messaging.inbox;

import java.time.Instant;
import java.util.Objects;


import org.jspecify.annotations.Nullable;

/**
 * The query record of the due notifications (GDR-INBOX-7): a window of time. A match became due after {@code since} and
 * at or before {@code until}, so a deadline falls into exactly one of two adjacent windows. That holds for the commits
 * the clone has received when the search runs: {@link DueNotifications} says which end of the window is safe.
 *
 * @param since the start of the window, itself excluded: the end of the window of the last run
 * @param until the end of the window, itself included; not before {@code since}
 * @param kind  the id of the kind of the document, or {@code null} for every kind of the search
 * @since 0.1
 */
public record DueQuery(Instant since, Instant until, @Nullable String kind) {

    /**
     * Checks that the window is present; the search refuses one that ends before it starts.
     *
     * @param since the start
     * @param until the end
     * @param kind  the kind, or {@code null}
     * @throws NullPointerException if {@code since} or {@code until} is {@code null}
     */
    public DueQuery {
        Objects.requireNonNull(since, "since");
        Objects.requireNonNull(until, "until");
    }

    /**
     * Returns the query of a window over every kind of the search.
     *
     * @param since the start, itself excluded
     * @param until the end, itself included
     * @return the query
     * @throws NullPointerException if an argument is {@code null}
     */
    public static DueQuery window(Instant since, Instant until) {
        return new DueQuery(since, until, null);
    }

    /**
     * Returns this query for the documents of one kind.
     *
     * @param id the id of the kind
     * @return the query
     * @throws NullPointerException if {@code id} is {@code null}
     */
    public DueQuery withKind(String id) {
        return new DueQuery(since, until, Objects.requireNonNull(id, "id"));
    }

    /** Whether an instant lies in the window. */
    boolean contains(Instant instant) {
        return instant.isAfter(since) && !instant.isAfter(until);
    }
}
