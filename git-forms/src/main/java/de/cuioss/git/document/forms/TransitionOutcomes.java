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

import java.io.UncheckedIOException;
import java.util.List;
import java.util.Objects;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.forms.CloneReader.ReadFailure;
import de.cuioss.git.document.forms.DocumentTransitions.Result;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.SaveReceipt;
import de.cuioss.git.document.store.SaveResult;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.store.StoreResult;
import org.jspecify.annotations.Nullable;

/**
 * The results of {@link DocumentTransitions} that end a transition without performing it, and the name of an outcome
 * in the log. A detail names a path, a reference or the problem, never a data value or an attested value (GDR-NFR-3);
 * a detail passed on from the store can name a draft reference, which holds the pseudonym of the user.
 */
final class TransitionOutcomes {

    /** The detail of a {@code complete} or {@code reopen} of a stage the workflow does not have. */
    static final String STAGE_NOT_IN_WORKFLOW = "stage: not in the workflow";

    /**
     * The detail of a stage operation on a finalized document of a workflow with {@code reopen-on-save}
     * (GDR-FORMS-18): no save keeps such a document finalized, so it is reopened first.
     */
    static final String STAGE_AFTER_REOPENING = "stage: a finalized document is reopened by its first save";

    /** The detail of a {@code complete} of a stage whose {@code when} does not hold on the tip. */
    static final String STAGE_DOES_NOT_APPLY = "stage: does not apply";

    /** The detail of a {@code complete} of a stage that is completed on the tip. */
    static final String STAGE_ALREADY_COMPLETED = "stage: already completed";

    /** The detail of a {@code reopen} of a stage whose part holds no completion on the tip. */
    static final String STAGE_NOT_COMPLETED = "stage: not completed";

    /** The start of the detail of {@link FormsOutcome#STAGES_OPEN}, followed by the names of the open stages. */
    static final String STAGES_OPEN_DETAIL = "stages: open: ";

    private TransitionOutcomes() {
    }

    /**
     * The result of a {@code complete} or {@code reopen} of a stage the workflow does not have (GDR-FORMS-5).
     *
     * @return {@link FormsOutcome#TRANSITION_REFUSED} with {@value #STAGE_NOT_IN_WORKFLOW}
     */
    static Result stageNotInWorkflow() {
        return new Result.NotPerformed(FormsOutcome.TRANSITION_REFUSED, STAGE_NOT_IN_WORKFLOW);
    }

    /**
     * The result of a transition a {@code distinct-from} lists whose save wrote no commit (GDR-FORMS-20). The receipt
     * of the call then names no commit either.
     *
     * @param call    the call
     * @param receipt the receipt of the call
     * @return {@link FormsOutcome#NOTHING_RECORDED} with {@value TransitionGuards#NOT_RECORDED}
     */
    static Result nothingRecorded(TransitionCall call, SaveReceipt receipt) {
        receipt.clear();
        receipt.recordKey(call.key());
        return new Result.NotPerformed(FormsOutcome.NOTHING_RECORDED, TransitionGuards.NOT_RECORDED);
    }

    /**
     * The detail of {@link FormsOutcome#STAGES_OPEN}: the names of the open stages, configured names, never data
     * (GDR-NFR-3).
     *
     * @param open the names of the open stages, in the order of the workflow; never empty
     * @return {@code stages: open: <name>, <name>}
     */
    static String stagesOpen(List<String> open) {
        return STAGES_OPEN_DETAIL + String.join(", ", open);
    }

    /**
     * The result of an I/O failure while reading the clone: the passed-on {@link GitOutcome#FAILED}, its detail naming
     * the kind of failure only.
     *
     * @param failure the failure
     * @return the result
     */
    static Result readFailed(ReadFailure failure) {
        return readFailed(failure, null);
    }

    /**
     * The result of an I/O failure while reading the clone after a save, as {@link #readFailed(ReadFailure)}, with the
     * key of the running number that save allocated, so the caller performs the transition again under that key
     * (GDR-FORMS-9).
     *
     * @param failure      the failure
     * @param allocatedKey the key of the running number the save of this call allocated; {@code null} when it
     *                     allocated none
     * @return the result
     */
    static Result readFailed(ReadFailure failure, @Nullable DocumentKey allocatedKey) {
        return new Result.NotPerformed(new FormsResult.PassedOn(new StoreResult.PassedOn(GitOutcome.FAILED)),
                "read: " + failure.getCause().getClass().getSimpleName(), allocatedKey);
    }

    /**
     * The result of an {@link UncheckedIOException} thrown by the checks of a step that ran outside a save of the store,
     * the verification of an unchanged save or of the tip of a resumed finalize, for example by a
     * {@link CatalogResolver} for its own I/O failure, or the check of the earlier counter before the draft of a new
     * entry: the passed-on {@link GitOutcome#FAILED}, its detail naming the
     * target branch and the class of the exception by {@link Class#getName()} only, as the store names a step that
     * throws one; never its message.
     *
     * @param key       the document
     * @param exception the exception
     * @return the result
     */
    static Result stepFailed(DocumentKey key, UncheckedIOException exception) {
        return new Result.NotPerformed(new FormsResult.PassedOn(new StoreResult.PassedOn(GitOutcome.FAILED)),
                StoreReferences.target(key) + ": step: " + exception.getClass().getName());
    }

    /**
     * The result of a transition whose verifier returned {@link VerificationResult#NOT_VERIFIED} (GDR-FORMS-7).
     *
     * @return {@link FormsOutcome#IDENTITY_NOT_VERIFIED} with {@link DocumentTransitions#IDENTITY_NOT_VERIFIED_DETAIL}
     */
    static Result identityNotVerified() {
        return new Result.NotPerformed(FormsOutcome.IDENTITY_NOT_VERIFIED,
                DocumentTransitions.IDENTITY_NOT_VERIFIED_DETAIL);
    }

    /**
     * The result of a transition whose verifier returned {@link VerificationResult#UNAVAILABLE} (GDR-FORMS-7): a
     * verifier that could not decide is never read as not verified.
     *
     * @return the passed-on {@link StoreOutcome#UNAVAILABLE} with
     *         {@link DocumentTransitions#VERIFIER_UNAVAILABLE_DETAIL}
     */
    static Result verifierUnavailable() {
        return new Result.NotPerformed(new FormsResult.PassedOn(StoreOutcome.UNAVAILABLE),
                DocumentTransitions.VERIFIER_UNAVAILABLE_DETAIL);
    }

    /**
     * The result of a verifier that returned {@code null} instead of a decision (GDR-FORMS-7): the passed-on
     * {@link GitOutcome#FAILED}.
     *
     * @return the result with {@link DocumentTransitions#VERIFIER_NO_RESULT_DETAIL}
     */
    static Result verifierNoResult() {
        return new Result.NotPerformed(new FormsResult.PassedOn(new StoreResult.PassedOn(GitOutcome.FAILED)),
                DocumentTransitions.VERIFIER_NO_RESULT_DETAIL);
    }

    /**
     * The result of a finalize that completed only an earlier, incomplete finalize of another save: the store reports
     * that the branch moved on since ({@link de.cuioss.git.document.store.Version#newerSaveExists()}), or, for a
     * numbered entry, the completed version commit does not hold the saved state, although the files of the entry have
     * the same bytes ({@link TransitionContext#versionHolds}). The state the transition saved has no version
     * (GDR-FORMS-5).
     *
     * @param allocatedKey the key of the running number the save of this call allocated (GDR-FORMS-9), under which the
     *                     caller performs the transition again; {@code null} when the save allocated none
     * @return {@link FormsOutcome#SAVED_NOT_FINALIZED} with {@link DocumentTransitions#SAVED_NOT_FINALIZED_DETAIL}
     */
    static Result savedNotFinalized(@Nullable DocumentKey allocatedKey) {
        return new Result.NotPerformed(FormsOutcome.SAVED_NOT_FINALIZED,
                DocumentTransitions.SAVED_NOT_FINALIZED_DETAIL, allocatedKey);
    }

    /**
     * The result of a non-success of the forms.
     *
     * @param result the non-success
     * @return its outcome and detail
     */
    static Result notPerformed(FormsResult<?> result) {
        return notPerformed(result, null);
    }

    /**
     * The result of a non-success of the forms after a save, with the key of the running number that save allocated,
     * so the caller performs the transition again under that key (GDR-FORMS-9).
     *
     * @param result       the non-success
     * @param allocatedKey the key of the running number the save of this call allocated; {@code null} when it
     *                     allocated none
     * @return its outcome, its detail and the allocated key
     */
    static Result notPerformed(FormsResult<?> result, @Nullable DocumentKey allocatedKey) {
        return new Result.NotPerformed(result.outcome(), Objects.requireNonNull(result.detail()), allocatedKey);
    }

    /**
     * The result of a non-success of the store, passed on.
     *
     * @param result the non-success
     * @return its outcome, passed on, and its detail
     */
    static Result passOn(StoreResult<?> result) {
        return passOn(result, null);
    }

    /**
     * The result of a non-success of the store after a save, passed on with the key of the running number that save
     * allocated, so the caller performs the transition again under that key (GDR-FORMS-9).
     *
     * @param result       the non-success
     * @param allocatedKey the key of the running number the save of this call allocated; {@code null} when it
     *                     allocated none
     * @return its outcome, passed on, its detail and the allocated key
     */
    static Result passOn(StoreResult<?> result, @Nullable DocumentKey allocatedKey) {
        return new Result.NotPerformed(new FormsResult.PassedOn(result.outcome()),
                Objects.requireNonNull(result.detail()), allocatedKey);
    }

    /**
     * Maps a save that did not succeed: a refusal of the step to what the step captured, anything else passed on.
     *
     * @param step     the step of the save
     * @param notSaved the save that did not succeed
     * @return the result
     */
    static Result refused(TransitionStep step, SaveResult.NotSaved notSaved) {
        if (notSaved.outcome() != StoreOutcome.REFUSED || step.captured().isEmpty()) {
            return new Result.NotPerformed(new FormsResult.PassedOn(notSaved.outcome()), notSaved.reason());
        }
        return fromCapture(step);
    }

    /**
     * The result of a refusal the step captured: the findings of a validation, or its outcome and detail.
     *
     * @param step the step, which captured a refusal
     * @return the result
     */
    static Result fromCapture(TransitionStep step) {
        TransitionStep.Captured refusal = step.captured().orElseThrow();
        ValidationResult findings = refusal.findings();
        if (findings != null) {
            return new Result.Refused(findings);
        }
        return new Result.NotPerformed(refusal.outcome(), refusal.detail());
    }

    /**
     * The name of an outcome: the constant of {@link FormsOutcome}, of the store or of Git, so
     * {@link FormsOutcome#SAVED_NOT_FINALIZED} is logged as {@code SAVED_NOT_FINALIZED}.
     *
     * @param outcome the outcome
     * @return the name of its constant
     */
    static String name(FormsResult.Outcome outcome) {
        return switch (outcome) {
            case FormsOutcome forms -> forms.name();
            case FormsResult.PassedOn(StoreOutcome store) -> store.name();
            case FormsResult.PassedOn(StoreResult.PassedOn(GitOutcome git)) -> git.name();
        };
    }
}
