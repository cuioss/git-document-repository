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

import java.util.Objects;


import org.jspecify.annotations.Nullable;

/**
 * The query record of the task search (GDR-INBOX-6). A match satisfies every criterion the record sets; {@link #all()}
 * sets none.
 *
 * @param person the pseudonym of a holder of the role a match waits for, or {@code null} for the tasks of everyone
 * @param kind   the id of the kind of the document, or {@code null} for every kind of the search
 * @since 0.1
 */
public record TaskQuery(@Nullable String person, @Nullable String kind) {

    private static final TaskQuery ALL = new TaskQuery(null, null);

    /**
     * Returns the query of every task.
     *
     * @return the query
     */
    public static TaskQuery all() {
        return ALL;
    }

    /**
     * Returns the query of the tasks of one person.
     *
     * @param pseudonym the pseudonym
     * @return the query
     * @throws NullPointerException if {@code pseudonym} is {@code null}
     */
    public static TaskQuery person(String pseudonym) {
        return new TaskQuery(Objects.requireNonNull(pseudonym, "pseudonym"), null);
    }

    /**
     * Returns this query for the documents of one kind.
     *
     * @param id the id of the kind
     * @return the query
     * @throws NullPointerException if {@code id} is {@code null}
     */
    public TaskQuery withKind(String id) {
        return new TaskQuery(person, Objects.requireNonNull(id, "id"));
    }

    /**
     * Renders the type only, never a pseudonym (GDR-NFR-3).
     *
     * @return the rendering
     */
    @Override
    public String toString() {
        return "TaskQuery";
    }
}
