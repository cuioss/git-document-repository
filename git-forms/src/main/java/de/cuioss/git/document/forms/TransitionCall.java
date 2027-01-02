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
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;


import de.cuioss.git.document.forms.DocumentTransitions.Change;
import de.cuioss.git.document.store.Attestation;
import de.cuioss.git.document.store.Caller;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.StoreWriter;
import de.cuioss.git.document.store.Trailer;
import de.cuioss.git.document.store.Ulid;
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
 * @param attestation    what the caller attests about themselves, frozen once through {@link #freeze}: an immutable
 *                       attestation of the trailers the caller's attestation returned, carrying no mark of
 *                       {@link Attestation#verified(Attestation)} the caller may have set
 * @param verified      whether the identity of the caller was verified for this transition
 * @param key            the document or entry
 * @param transition     the transition
 * @param change         the caller's edits, expected blob ids and message
 * @param documentPath   the path of the file of the document or entry
 * @param stageOperation the stage operation of a {@code complete} or {@code reopen}; {@code null} for a transition
 * @param at             the instant of the call, recorded as {@code completion.at} by a {@code complete}
 * @param contentUnchecked whether the call was found to save no changed content, because it carried no edits and its
 *                       draft held none, although its own right does not cover a change of the content: its save
 *                       then refuses an attempt that writes changed content after all (GDR-FORMS-5,
 *                       {@link TransitionGuards})
 * @param recordId      the ULID of the record of a verdict (GDR-FORMS-20), fixed for the call, so every attempt of its
 *                       save writes the same file
 */
record TransitionCall(Caller caller, String pseudonym, Attestation attestation, boolean verified, DocumentKey key,
Transition transition, Change change, String documentPath, @Nullable StageOperation stageOperation, Instant at,
boolean contentUnchecked, String recordId) {

    /** The key of the instant of a completion in {@code gdr.completion}. */
    static final String COMPLETION_AT = "at";

    /** The key of the pseudonym of a completion in {@code gdr.completion}. */
    static final String COMPLETION_BY = "by";

    /**
     * Creates the input of a transition, which is no stage operation, at the current instant.
     *
     * @param caller       the caller
     * @param pseudonym    the pseudonym of the caller, resolved once before the transition ran
     * @param attestation  what the caller attests about themselves, frozen through {@link #freeze}
     * @param verified     whether the identity of the caller was verified
     * @param key          the document or entry
     * @param transition   the transition
     * @param change       the caller's edits, expected blob ids and message
     * @param documentPath the path of the file of the document or entry
     */
    TransitionCall(Caller caller, String pseudonym, Attestation attestation, boolean verified, DocumentKey key,
            Transition transition, Change change, String documentPath) {
        this(caller, pseudonym, attestation, verified, key, transition, change, documentPath, null, Instant.now(),
                false, Ulid.next());
    }

    /**
     * The call with the mark that it was found to save no changed content.
     *
     * @param unchecked whether the call was found to save no changed content, so its save must write none
     * @return the call, marked
     */
    TransitionCall withContentUnchecked(boolean unchecked) {
        return new TransitionCall(caller, pseudonym, attestation, verified, key, transition, change, documentPath,
                stageOperation, at, unchecked, recordId);
    }

    /**
     * The value of {@code gdr.completion} a {@code complete} writes into the part of its stage: {@code at} the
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
     * Freezes the caller's attestation once: reads {@link Attestation#trailers()} a single time and builds an
     * immutable attestation of them through {@link Attestation#of(Trailer...)}, which checks their syntax as the store
     * checks it on every save and finalize. The frozen attestation carries no mark of
     * {@link Attestation#verified(Attestation)}: a caller that passes a marked attestation for a transition that
     * requires no verification gets no {@code Identity-Verification} trailer, since only {@link #commitAttestation()}
     * marks it, and only after the verifier confirmed the identity. Every save and finalize of the transition reads
     * the same trailers, however the caller's implementation answers a second call.
     * <p>
     * An exception of {@link Attestation#trailers()} is not caught: it propagates unchanged to the caller of the
     * transition, before anything is written.
     *
     * @param attestation the attestation the caller passed
     * @return {@link StoreOutcome#OK} with the frozen attestation; {@link StoreOutcome#MALFORMED} with the detail
     *         {@code attestation: no trailers} when {@code trailers()} returned {@code null},
     *         {@code attestation: trailer <n>: missing} for a {@code null} trailer, or the detail of
     *         {@link Attestation#of(Trailer...)} for a trailer that breaks a syntax rule; never a key or a value
     */
    static StoreResult<Attestation> freeze(Attestation attestation) {
        @Nullable List<@Nullable Trailer> trailers = attestation.trailers();
        if (trailers == null) { // NOSONAR java:S2583 - an application attestation may return null against its contract
            return StoreResult.of(StoreOutcome.MALFORMED, "attestation: no trailers");
        }
        // copied once, so the null check and the freeze see the same entries
        List<@Nullable Trailer> copied = new ArrayList<>(trailers);
        for (int index = 0; index < copied.size(); index++) {
            if (copied.get(index) == null) {
                return StoreResult.of(StoreOutcome.MALFORMED, "attestation: trailer " + (index + 1) + ": missing");
            }
        }
        return Attestation.of(copied.toArray(Trailer[]::new));
    }

    /**
     * The attestation the store writes into a save or version commit of the transition: the frozen attestation,
     * marked through {@link Attestation#verified(Attestation)} when the identity was verified, so the commit carries
     * the trailer {@code Identity-Verification: performed} after it, and unmarked otherwise; and naming the operation
     * through {@link Attestation#operation(Attestation, Trailer)}, so the commit carries {@link #operationTrailer()}
     * directly after {@code Actor} (GDR-FORMS-5).
     *
     * @return the attestation of the commits
     */
    Attestation commitAttestation() {
        return Attestation.operation(verified ? Attestation.verified(attestation) : attestation, operationTrailer());
    }

    /**
     * The trailer that names the operation in every save and version commit of the call (GDR-FORMS-5):
     * {@code Transition: <id>} for a transition, {@code Stage: <stage> complete} or {@code Stage: <stage> reopen} for a
     * stage operation. The id and the stage name are configured names of the workflow, which holds each to one line
     * without whitespace ({@link DocumentUnits}, {@link StageSet}), never data.
     *
     * @return the trailer of the operation
     */
    Trailer operationTrailer() {
        @Nullable StageOperation operated = stageOperation;
        return operated == null ? new Trailer(Attestation.TRANSITION, transition.id())
                : new Trailer(Attestation.STAGE, operated.stage().name() + " " + operated.operation().label());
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

        /** Writes {@code gdr.completion} into the part of the stage. */
        COMPLETE("complete"),

        /** Removes {@code gdr.completion} from the part of the stage. */
        REOPEN("reopen");

        private final String label;

        Operation(String label) {
            this.label = label;
        }

        /**
         * The name of the operation, the id of the self-loop transition it runs as.
         *
         * @return {@code complete} or {@code reopen}
         */
        String label() {
            return label;
        }

        /**
         * What the operation on a stage requires of its caller (GDR-FORMS-5, GDR-FORMS-7).
         *
         * @param stage the stage
         * @return the declarations {@code complete} or {@code reopen} of the stage
         */
        Stage.Requirements requirements(Stage stage) {
            return this == COMPLETE ? stage.complete() : stage.reopen();
        }
    }
}
