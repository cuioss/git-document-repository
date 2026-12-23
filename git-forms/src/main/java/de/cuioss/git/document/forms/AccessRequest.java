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
package de.cuioss.git.document.forms;

import java.util.Objects;


import de.cuioss.git.document.store.DocumentKey;

/**
 * What {@link AccessCheck#check} decides on: a right of a user on a document or entry (GDR-FORMS-5).
 * <p>
 * The right is the name the workflow file declares, on a transition, on the operation {@code complete} or
 * {@code reopen} of a stage, or on a state; {@code git-forms} passes it on as it is written and interprets none of
 * the components.
 *
 * @param pseudonym the pseudonym of the user behind the call
 * @param key       the document or entry of the call, the key the caller passed
 * @param right     the right the workflow declares, never blank
 * @since 0.1
 */
public record AccessRequest(String pseudonym, DocumentKey key, String right) {

    /**
     * Checks the components.
     *
     * @param pseudonym the pseudonym of the user
     * @param key       the document or entry
     * @param right     the right
     * @throws NullPointerException if a component is {@code null}
     */
    public AccessRequest {
        Objects.requireNonNull(pseudonym, "pseudonym");
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(right, "right");
    }
}
