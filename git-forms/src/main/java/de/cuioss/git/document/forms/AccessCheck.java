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
 * The check of a right of a user on a document, decided by the application (GDR-FORMS-5, ADR-0016).
 * <p>
 * A workflow declares rights and {@code git-forms} never decides one: a right is an opaque name on a transition, on
 * the operation {@code complete} or {@code reopen} of a stage, or on a state. {@link DocumentTransitions} and
 * {@link Attachments} ask the check the application passed them, and only {@link AccessResult#GRANTED} lets the call
 * go on:
 * <ul>
 * <li>for the right of a transition or of a stage operation, on every {@link DocumentTransitions#perform},
 * {@link DocumentTransitions#complete} and {@link DocumentTransitions#reopen} of it, a resumed finalize included;</li>
 * <li>for the right of the transition {@code save} of the current state ({@link DocumentUnits#save}), on every
 * other such call that changes the content of the document in that state, and on every {@link Attachments#attach}
 * and {@link Attachments#detach}, which change it too. A call changes
 * the content when it carries edits of the caller, and when it carries none but would save changed content from the
 * draft of the caller, whoever wrote that draft: an autosave through
 * {@link de.cuioss.git.document.store.StoreWriter#draft} is asked for here, when it is saved. A call that saves no
 * changed content is not asked for that right, a resumed finalize included, and its save then refuses a
 * commit that would hold changed content after all, so content written into the draft after the answer is never
 * saved under it. A state that offers no transition {@code save} takes no changed content, and one whose transition
 * {@code save} declares no right stays open to every caller;</li>
 * <li>for the rights of the transitions of the current state, on {@link DocumentTransitions#possible}, which reports
 * what a user may do without doing it.</li>
 * </ul>
 * The application decides from its own rights model: its own login and the groups its identity provider or its
 * administrators assign. No right derives from a membership of the person directory {@code git} of
 * {@code git-directory}: a user enters and changes the memberships of that entry alone, and nobody confirms
 * them, so a check that grants by such a membership grants to everyone who enters it.
 * <p>
 * The check runs after the transition or the stage was looked up, before the {@link IdentityVerifier} and before
 * anything is written, outside every lock of the store, so it may ask a service. A call asks once per right it needs;
 * it is never called for a transition or an operation that declares no right.
 * <p>
 * A check that cannot decide returns {@link AccessResult#UNAVAILABLE}, which is never read as denied; a check reports
 * every expected failure, an unreachable service included, that way, never by an exception. {@code git-forms} catches
 * nothing around the call: an exception a check throws, of whatever type, propagates unchanged to the caller of the
 * operation, and nothing has been written, the draft, the working or collection branch and {@code main} staying
 * unchanged. A check that returns {@code null} against its contract ends the call with the passed-on
 * {@link de.cuioss.git.document.core.GitOutcome#FAILED}.
 *
 * @since 0.1
 */
@FunctionalInterface
public interface AccessCheck {

    /**
     * Decides whether a user holds a right on a document or entry.
     *
     * @param request the pseudonym of the user, the document or entry and the right the workflow declares
     * @return {@link AccessResult#GRANTED} to let the call go on, {@link AccessResult#DENIED} to refuse it, or
     *         {@link AccessResult#UNAVAILABLE} when the check cannot decide; never {@code null}
     */
    AccessResult check(AccessRequest request);
}
