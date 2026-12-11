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

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.Map;


import de.cuioss.git.document.forms.DocumentTransitions.Change;
import de.cuioss.git.document.store.Attestation;
import de.cuioss.git.document.store.Caller;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.StoreWriter;
import org.jspecify.annotations.Nullable;

/**
 * The input of one transition of {@link DocumentTransitions} that may run: a transition that requires no identity
 * verification, or one whose verifier returned {@link VerificationResult#VERIFIED}; handed to {@link TransitionSave}.
 * A stage operation ({@code complete} or {@code reopen}, GDR-FORMS-5) is the self-loop of the current state on
 * {@code save} named after the operation, carrying the operation and the stage.
 *
 * @param caller         the caller, passed to every draft, save and finalize of the store
 * @param pseudonym      the pseudonym of the caller, resolved once through {@link StoreWriter#pseudonym(Caller)}
 *                       before the transition ran: the owner of the draft and the {@code by} of a completion
 * @param attestation    what the caller attests about themselves, as the caller passed it
 * @param verified       whether the identity of the caller was verified for this transition
 * @param key            the document or entry
 * @param transition     the transition
 * @param change         the caller's edits, expected blob ids and message
 * @param documentPath   the path of the file of the document or entry
 * @param stageOperation the stage operation of a {@code complete} or {@code reopen}; {@code null} for a transition
 * @param at             the instant of the call, recorded as {@code completion.at} by a {@code complete}
 */
record TransitionCall(Caller caller, String pseudonym, Attestation attestation, boolean verified, DocumentKey key,
Transition transition, Change change, String documentPath, @Nullable StageOperation stageOperation, Instant at) {

    /** The key of the instant of a completion in {@value Stages#COMPLETION}. */
    static final String COMPLETION_AT = "at";

    /** The key of the pseudonym of a completion in {@value Stages#COMPLETION}. */
    static final String COMPLETION_BY = "by";

    /**
     * Creates the input of a transition, which is no stage operation, at the current instant.
     *
     * @param caller       the caller
     * @param pseudonym    the pseudonym of the caller, resolved once before the transition ran
     * @param attestation  what the caller attests about themselves
     * @param verified     whether the identity of the caller was verified
     * @param key          the document or entry
     * @param transition   the transition
     * @param change       the caller's edits, expected blob ids and message
     * @param documentPath the path of the file of the document or entry
     */
    TransitionCall(Caller caller, String pseudonym, Attestation attestation, boolean verified, DocumentKey key,
            Transition transition, Change change, String documentPath) {
        this(caller, pseudonym, attestation, verified, key, transition, change, documentPath, null, Instant.now());
    }

    /**
     * The value of {@value Stages#COMPLETION} a {@code complete} writes into the part of its stage: {@code at} the
     * instant of the call in UTC, ISO 8601 to the second, and {@code by} the pseudonym of the caller, never a name,
     * an authority or a subject (GDR-NFR-3).
     *
     * @return the completion, a new mutable map
     */
    Map<String, @Nullable Object> completion() {
        Map<String, @Nullable Object> completion = new LinkedHashMap<>();
        completion.put(COMPLETION_AT, at.truncatedTo(ChronoUnit.SECONDS).toString());
        completion.put(COMPLETION_BY, pseudonym);
        return completion;
    }

    /**
     * The attestation the store writes into a save or version commit of the transition: the caller's attestation,
     * marked through {@link Attestation#verified(Attestation)} when the identity was verified, so the commit carries
     * the trailer {@code Identity-Verification: performed} after it.
     *
     * @return the attestation of the commits
     */
    Attestation commitAttestation() {
        return verified ? Attestation.verified(attestation) : attestation;
    }

    /**
     * The operation on a stage of a document (GDR-FORMS-5).
     *
     * @param operation {@code complete} or {@code reopen}
     * @param stage     the stage of the workflow the operation acts on
     */
    record StageOperation(Operation operation, Stage stage) {
    }

    /** The two operations on a stage, each a save that keeps the state. */
    enum Operation {

        /** Writes {@value Stages#COMPLETION} into the part of the stage. */
        COMPLETE("complete"),

        /** Removes {@value Stages#COMPLETION} from the part of the stage. */
        REOPEN("reopen");

        private final String label;

        Operation(String label) {
            this.label = label;
        }

        /**
         * The name of the operation, the name of the self-loop transition it runs as.
         *
         * @return {@code complete} or {@code reopen}
         */
        String label() {
            return label;
        }

        /**
         * Whether the operation on a stage requires identity verification (GDR-FORMS-7).
         *
         * @param stage the stage
         * @return {@code complete.verify-identity} or {@code reopen.verify-identity} of the stage
         */
        boolean verifyIdentity(Stage stage) {
            return this == COMPLETE ? stage.completeVerifyIdentity() : stage.reopenVerifyIdentity();
        }
    }
}
