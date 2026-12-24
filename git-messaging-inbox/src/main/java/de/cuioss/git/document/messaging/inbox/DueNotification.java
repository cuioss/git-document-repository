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


import de.cuioss.git.document.forms.Deadline;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.TypedLink.DocumentLink;

/**
 * A deadline of a document that became due in the window of a {@link DueQuery} (GDR-INBOX-7).
 *
 * @param document  the typed link of the document
 * @param key       the key of the document or entry in its repository
 * @param state     its current state, which declares the deadline
 * @param deadline  the deadline
 * @param due       the instant the deadline is due at; for a {@code review-interval} its latest occurrence
 * @param becameDue the instant that puts it into the window: {@code due}, or the later commit of the save that gave the
 *                  document the deadline with a due instant already past
 * @since 0.1
 */
public record DueNotification(DocumentLink document, DocumentKey key, String state, Deadline deadline, Instant due,
Instant becameDue) {

    /**
     * Checks that every component is present.
     *
     * @param document  the link
     * @param key       the key
     * @param state     the state
     * @param deadline  the deadline
     * @param due       the due instant
     * @param becameDue the instant it became due
     * @throws NullPointerException if a component is {@code null}
     */
    public DueNotification {
        Objects.requireNonNull(document, "document");
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(state, "state");
        Objects.requireNonNull(deadline, "deadline");
        Objects.requireNonNull(due, "due");
        Objects.requireNonNull(becameDue, "becameDue");
    }

    /**
     * Renders the document, the state and the rule, never the due instant, which for a deadline of a field is a value
     * of the document.
     *
     * @return the rendering
     */
    @Override
    public String toString() {
        return "DueNotification[key=" + key.collection().name() + "/" + key.id() + ", state=" + state + ", rule="
                + deadline.rule().getClass().getSimpleName() + "]";
    }
}
