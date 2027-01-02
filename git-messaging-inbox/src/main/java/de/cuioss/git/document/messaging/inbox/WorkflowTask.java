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

import java.util.List;
import java.util.Objects;


import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.Membership;
import de.cuioss.git.document.store.TypedLink.DocumentLink;

/**
 * A document that waits for the holders of a role (GDR-INBOX-6), computed from its state and never stored.
 *
 * @param document the typed link of the document
 * @param key      the key of the document or entry in its repository
 * @param state    its current state
 * @param role     the team and role the state names with {@code notify}
 * @param holders  the pseudonyms of the persons who hold the role and have logged in, in the order of the person
 *                 directory; empty when no such person holds it
 * @since 0.1
 */
public record WorkflowTask(DocumentLink document, DocumentKey key, String state, Membership role,
List<String> holders) {

    /**
     * Checks the components and copies the holders.
     *
     * @param document the link
     * @param key      the key
     * @param state    the state
     * @param role     the role
     * @param holders  the holders
     * @throws NullPointerException if a component or a holder is {@code null}
     */
    public WorkflowTask {
        Objects.requireNonNull(document, "document");
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(state, "state");
        Objects.requireNonNull(role, "role");
        holders = List.copyOf(Objects.requireNonNull(holders, "holders"));
    }

    /**
     * Renders the type only, never a pseudonym (GDR-NFR-3).
     *
     * @return the rendering
     */
    @Override
    public String toString() {
        return "WorkflowTask";
    }
}
