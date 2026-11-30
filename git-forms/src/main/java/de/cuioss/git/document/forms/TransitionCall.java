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

import de.cuioss.git.document.forms.DocumentTransitions.Change;
import de.cuioss.git.document.store.Attestation;
import de.cuioss.git.document.store.Author;
import de.cuioss.git.document.store.DocumentKey;

/**
 * The input of one transition of {@link DocumentTransitions} that may run: a transition that requires no identity
 * verification, or one whose verifier returned {@link VerificationResult#VERIFIED}; handed to {@link TransitionSave}.
 *
 * @param author       the author
 * @param attestation  what the caller attests about the author, as the caller passed it
 * @param verified     whether the identity of the author was verified for this transition
 * @param key          the document or entry
 * @param transition   the transition
 * @param change       the caller's edits, expected blob ids and message
 * @param documentPath the path of the file of the document or entry
 */
record TransitionCall(Author author, Attestation attestation, boolean verified, DocumentKey key,
Transition transition, Change change, String documentPath) {

    /**
     * The attestation the store writes into a save or release commit of the transition: the caller's attestation,
     * marked through {@link Attestation#verified(Attestation)} when the identity was verified, so the commit carries
     * the trailer {@code Identity-Verification: performed} after it.
     *
     * @return the attestation of the commits
     */
    Attestation commitAttestation() {
        return verified ? Attestation.verified(attestation) : attestation;
    }
}
