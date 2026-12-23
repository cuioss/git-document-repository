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


import de.cuioss.git.document.store.Attestation;
import de.cuioss.git.document.store.DocumentKey;
import org.jspecify.annotations.Nullable;

/**
 * What {@link IdentityVerifier#verifyIdentity} decides on: the transition a user asked for and what the caller attested
 * about that user (GDR-FORMS-7).
 * <p>
 * The attestation is the one the caller passed to {@link DocumentTransitions#perform},
 * {@link DocumentTransitions#complete} or {@link DocumentTransitions#reopen}, unchanged; an application that implements
 * {@link Attestation} with a type of its own reads its values back from it. For an operation on a stage the transition
 * is the self-loop of the current state on {@link Mechanism#SAVE} with the id {@code complete} or {@code reopen}, and
 * {@code stage} names the stage. {@code git-forms} interprets none of the components.
 *
 * @param attestation the attestation the caller passed for the transition
 * @param pseudonym   the pseudonym of the author of the transition
 * @param key         the document or entry of the transition, the key the caller passed
 * @param transition  the transition: its id, the state it leaves, the state it enters, its mechanism and its right
 * @param stage       the name of the stage of a {@code complete} or {@code reopen}; {@code null} for a transition
 * @since 0.1
 */
public record VerificationRequest(Attestation attestation, String pseudonym, DocumentKey key, Transition transition,
@Nullable String stage) {

    /**
     * Checks the components.
     *
     * @param attestation the attestation
     * @param pseudonym   the pseudonym of the author
     * @param key         the document or entry
     * @param transition  the transition
     * @param stage       the name of the stage, or {@code null} for a transition
     * @throws NullPointerException if a component other than {@code stage} is {@code null}
     */
    public VerificationRequest {
        Objects.requireNonNull(attestation, "attestation");
        Objects.requireNonNull(pseudonym, "pseudonym");
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(transition, "transition");
    }
}
