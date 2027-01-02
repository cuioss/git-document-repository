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

/**
 * The closed list of outcomes of {@code git-forms} (GDR-GEN-3).
 * <p>
 * An operation of {@code git-forms} reports either one of these constants or a non-success outcome of the store it
 * passes on ({@link FormsResult.PassedOn}), always in a {@link FormsResult}; an expected non-success is never
 * signalled by an exception. Only {@link #OK} is a success. The list carries no domain term.
 *
 * @since 0.1
 */
public enum FormsOutcome implements FormsResult.Outcome {

    /** Success: the operation completed. */
    OK,

    /**
     * Invalid: raised by schema validation, by typed links (GDR-FORMS-8) and by a newly entered person field without a
     * known pseudonym of a current member (GDR-FORMS-13).
     */
    INVALID,

    /** Mandatory fields missing: raised by a transition that checks {@code required} (GDR-FORMS-2). */
    MANDATORY_FIELDS_MISSING,

    /**
     * Mismatch: raised by the check of the generated output against its data, and by a resumed finalize whose tip holds
     * another output than the library generated (GDR-FORMS-5); no version is made then.
     */
    MISMATCH,

    /**
     * Transition refused: raised by the workflow for a transition it does not allow, and for a change of the content
     * in a state that offers no transition {@code save} (GDR-FORMS-5).
     */
    TRANSITION_REFUSED,

    /**
     * Identity not verified: raised by a transition that requires identity verification when the verifier of the
     * application returned that the identity of the user is not verified (GDR-FORMS-7); nothing is written.
     */
    IDENTITY_NOT_VERIFIED,

    /**
     * Access denied: raised by a transition, a stage operation, or a change of the content of a document in a state,
     * whose right the access check of the application denied (GDR-FORMS-5); nothing is written.
     */
    ACCESS_DENIED,

    /**
     * Saved, not finalized: raised by a transition on {@code finalize} whose save succeeded and whose finalize
     * completed earlier, incomplete finalizes only, so no version holds the saved state. That state stays on the
     * working or collection branch, and performing the transition again finalizes it into a version (GDR-FORMS-5).
     */
    SAVED_NOT_FINALIZED,

    /**
     * Stages open: raised by the transition out of the initial state and by every finalize while an applicable stage of
     * the workflow is open (GDR-FORMS-2), and by the completion of a stage whose predecessor stage is open
     * (GDR-FORMS-5); the detail names the open stages by their configured names ({@code stages: open: <name>, <name>}),
     * never data, and nothing is written.
     */
    STAGES_OPEN,

    /**
     * Document frozen: raised by every transition, stage operation, draft save and change of the attached files of a
     * document or entry whose state on the tip is marked {@code frozen: true} (GDR-FORMS-17); checked on every attempt
     * of a save against the tip it commits on, and nothing is saved. Only the resumption of the finalize that entered
     * the state still runs.
     */
    DOCUMENT_FROZEN,

    /**
     * Changed since the review: raised by a transition that names the revision or the commit its actor saw
     * (GDR-FORMS-19) when the document is not at that revision or no longer holds the content of that commit, when the
     * commit is not in the history of the tip, or when the call would save content of its own. A later commit that
     * leaves the content as it is raises nothing. The detail names the rule, never data, and nothing is saved.
     */
    CHANGED_SINCE_REVIEW,

    /**
     * Same person: raised by a verdict of a review (GDR-FORMS-20) whose performer saved content of the document or
     * entry since its last version; the detail names no pseudonym, and nothing is saved.
     */
    SAME_PERSON,

    /**
     * Verdict given: raised by a verdict of a review (GDR-FORMS-20) whose performer has given one on this revision
     * already; nothing is saved.
     */
    VERDICT_GIVEN,

    /**
     * Approvals missing: raised by the finalize of a review (GDR-FORMS-20) when fewer persons than the workflow asks
     * approved the current revision, those who saved content since the last version not counted; and by any other
     * finalize of such a workflow that would save changed content, which nobody reviewed. Nothing is saved.
     */
    APPROVALS_MISSING,

    /**
     * Changes requested: raised by the finalize of a review (GDR-FORMS-20) while somebody asks for changes on the
     * current revision, and, by a finalize that would save changed content, while a request on any revision stands,
     * since that content may be the one it was made on. Nothing is saved.
     */
    CHANGES_REQUESTED
}
