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

import java.time.Clock;
import java.time.Period;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.store.Attestation;
import de.cuioss.git.document.store.Caller;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.PersonDirectory;
import de.cuioss.git.document.store.RepositoryRegistry;
import de.cuioss.git.document.store.SaveReceipt;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreRepository;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.StoreWriter;
import de.cuioss.git.document.store.Version;
import org.eclipse.jgit.lib.Repository;
import org.jspecify.annotations.Nullable;

/**
 * The transitions of the workflow of one kind of document over the mechanisms of the store (GDR-FORMS-4, GDR-FORMS-5,
 * GDR-FORMS-7, GDR-FORMS-8, GDR-FORMS-9, GDR-FORMS-13).
 * <p>
 * {@link #perform} looks the transition up in the current state of the document, the field {@code gdr.state}
 * of {@value DocumentLayout#DOCUMENT_FILE} of the document or entry on the local target branch (else {@code main});
 * a missing file or field is the initial state of the workflow. A transition the workflow does not have, or whose {@code from} is
 * not the current state, is {@link FormsOutcome#TRANSITION_REFUSED}, except the resumption of a finalize described
 * below. Then the rights the workflow declares are asked through the {@link AccessCheck} of the application
 * (GDR-FORMS-5, ADR-0016), before the identity verification and before anything is written: the {@code right} of the
 * transition, and the {@code right} of the current state when the call changes the content of the document in that
 * state: when it carries edits of the caller, and when it carries none but would save changed content from the draft
 * of the caller, whoever wrote that draft. Content is changed when a file of the directory of the document or entry
 * in the draft differs from the commit the draft started from, apart from what the library writes itself:
 * {@code gdr.kind}, {@code gdr.state}, the {@code gdr.completion} of a part and the generated output of a kind with
 * a template. A call that
 * saves no changed content asks only the right of its operation, and a resumed finalize, which saves nothing, only
 * the right of its transition. The answer holds for the content the call saves: a save that was not asked for the
 * right of the state refuses, on every attempt, a commit that would hold changed content after all, as a draft
 * written since the check would give it (the passed-on {@link GitOutcome#CONFLICT} with the detail
 * {@value TransitionGuards#DRAFT_CONTENT}, nothing saved), and the next call asks. A transition or a state without
 * a right stays open to every caller. Only
 * {@link AccessResult#GRANTED} lets the call go on; {@link AccessResult#DENIED} is
 * {@link FormsOutcome#ACCESS_DENIED}, {@link AccessResult#UNAVAILABLE} the passed-on
 * {@link de.cuioss.git.document.store.StoreOutcome#UNAVAILABLE} and a check that returns {@code null} the passed-on
 * {@link GitOutcome#FAILED}, nothing written; an exception of the check propagates unchanged. {@code git-forms} never
 * interprets a right. For a transition whose {@link Transition#stepUp()} is {@code true}, the {@link IdentityVerifier} of
 * the application is called once, with a {@link VerificationRequest}, after the lookup and before anything is written,
 * outside every lock of the store (GDR-FORMS-7, ADR-0009); {@code git-forms} never checks an identity itself. Only
 * {@link VerificationResult#VERIFIED} lets the transition run; {@link VerificationResult#NOT_VERIFIED} is
 * {@link FormsOutcome#IDENTITY_NOT_VERIFIED}, {@link VerificationResult#UNAVAILABLE} the passed-on
 * {@link de.cuioss.git.document.store.StoreOutcome#UNAVAILABLE}, and a verifier that returns {@code null} the
 * passed-on {@link GitOutcome#FAILED}, each leaving the draft, the working or collection branch and {@code main}
 * unchanged. An exception of the verifier is not caught: it propagates unchanged to the caller of the transition, and
 * nothing has been written. The verifier is never called for a transition that does not require verification. Every save and version
 * commit of a verified transition carries, after the caller's attestation, the trailer
 * {@code Identity-Verification: performed} ({@link Attestation#verified(Attestation)}). Every save and version commit
 * of a transition carries, directly after {@code Actor}, the trailer {@code Transition: <id>}, and every save commit
 * of a stage operation the trailer {@code Stage: <stage> complete} or {@code Stage: <stage> reopen}
 * ({@link Attestation#operation(Attestation, de.cuioss.git.document.store.Trailer)}), so what a commit did is read from
 * the repository and not from its message (GDR-FORMS-5); a draft commit carries none.
 * Then the mechanism runs:
 * <ul>
 * <li>{@code intermediate-save} writes the caller's edits as a draft through {@link StoreWriter#draft}; the state stays,
 * because such a transition never changes it.</li>
 * <li>{@code save} writes the caller's edits together with the file of the document or entry carrying the transition's
 * {@code to} as {@code gdr.state} as a draft, so the save always has a change, and saves that draft through
 * {@link StoreWriter#save(Caller, Attestation, DocumentKey, Map, String, de.cuioss.git.document.store.SaveStep)}
 * with a {@link TransitionStep}. On every attempt the step checks the state on the remote tip, writes the file of the
 * document or entry as the merge of {@link StateMerge} (the tip's file with the keys the draft changed against the file
 * it started from, and the state), validates the data, checks that the target of every link field exists through the
 * {@link LinkTargets} of the application (GDR-FORMS-8), checks that every newly entered person field names a current
 * member of the {@link PersonDirectory} (GDR-FORMS-13), checks {@code required} when the transition leaves the initial
 * state or finalizes (GDR-FORMS-2), and regenerates the output from the data of that attempt (GDR-FORMS-4). The file
 * the draft started from is read before the save: the file at the merge base of the draft and the branch of the key,
 * else the file on that branch. When the caller edits that file in the call, its content is explicit whole-file intent
 * and is the draft's file of the merge; a caller who needs a concurrent change of it detected passes
 * {@link Change#expectedBlobIds()} (GDR-STORE-4).</li>
 * <li>{@code finalize} is the same single save, whose commit carries the state and the regenerated output, followed by
 * {@link StoreWriter#finalizeVersion(Caller, Attestation, DocumentKey, String)}, pinned to the commit the transition
 * saved, so a new version commit is written only from that commit. When an earlier version of the document is merged
 * into {@code main} but its reference is missing, the store only completes that earlier version, whose commit holds the
 * state of an earlier save. The transition is then {@link FormsOutcome#SAVED_NOT_FINALIZED} when the store reports
 * {@link Version#newerSaveExists()}, and, for a numbered entry, also when the version's {@code Source-Commit} does not
 * have in its history the newest commit of the saved commit that changed the entry's file, although the entry's file
 * has the same bytes: the store compares only those bytes for a numbered entry. {@link Result.Performed} is returned
 * only for a version of the saved state. A finalize that fails after the save is passed on and leaves the saved state
 * in place; a branch that moved
 * after the save refuses the finalize with the passed-on outcome of the store, the saved state stays in place, and no
 * compensating write is made.</li>
 * </ul>
 * A document or entry whose state the workflow marks {@code frozen: true} is changed by nothing (GDR-FORMS-17):
 * {@link #perform}, {@link #complete} and {@link #reopen} end {@link FormsOutcome#DOCUMENT_FROZEN} before a right is
 * asked and before anything is written, a draft write included, and every attempt of a save checks the state of the
 * tip it commits on first, so a save whose branch a frozen finalize reached during the call is refused the same way.
 * Only a call of the finalize transition that entered the frozen state runs further: its right is asked and its
 * identity verification runs, as for the resumption described below, and it ends
 * {@link FormsOutcome#DOCUMENT_FROZEN} when the version exists already. A write through
 * {@link StoreWriter} that does not pass these calls is not checked.
 * <p>
 * A document or entry whose file holds a state the workflow does not declare, as after the state was renamed in or
 * removed from the workflow file, is written by nothing either: the workflow answers no frozen mark and no right for
 * such a name, so {@link #perform}, {@link #complete} and {@link #reopen} end with the passed-on
 * {@link de.cuioss.git.document.store.StoreOutcome#MALFORMED} and a detail that names no state, before a right is
 * asked and before anything is written, and on every attempt of a save. {@link #possible} offers no transition for it
 * and answers that the content cannot be changed. Reading, listing and searching such a document stay as they are.
 * <p>
 * A call writes only files in the directory of the document or entry it names (GDR-FORMS-22). An edit outside it ends
 * {@link #perform}, {@link #complete} and {@link #reopen} right after the attestation is checked, before the state of
 * the document is read, and a draft of the caller that changes a file outside it ends them after the rights and before
 * the verifier, each with the passed-on {@link de.cuioss.git.document.store.StoreOutcome#MALFORMED}, nothing written
 * and no path named. Every attempt of a save checks the files the draft changes again.
 * <p>
 * A workflow with {@code reopen-on-save} has, in every finalized state that is not frozen, the transition
 * {@value Workflow#REOPEN_ID} on {@code save} (GDR-FORMS-18), which the application performs for the first save of a
 * finalized document: its one commit holds the edits and the state the option names and carries the trailer
 * {@code Transition: gdr-reopen}, and the next finalize gives the next version. It needs the right of the state it
 * leaves and no identity verification. In such a workflow no other save keeps a finalized document finalized:
 * {@link #complete} and {@link #reopen} on a document in a finalized state are
 * {@link FormsOutcome#TRANSITION_REFUSED} with the detail {@value TransitionOutcomes#STAGE_AFTER_REOPENING}, and the
 * workflow declares no transition on {@code save} from a finalized state into a finalized state.
 * <p>
 * A {@link Change} may name the commit its reviewer saw ({@link Change#reviewed(String)}, GDR-FORMS-19). Such a call
 * saves no content of its own and is performed only while the branch still holds what was reviewed: the tip of the
 * target branch is that commit, or, on the branch a numbered kind shares, has it in its history with the directory of
 * the entry unchanged. It is checked on the clone before the verifier is called and on every attempt of the save
 * against the tip the attempt commits on; a branch that moved on, and a call that would save changed content, is
 * {@link FormsOutcome#CHANGED_SINCE_REVIEW}, nothing saved. The finalize is pinned to the commit that save wrote.
 * <p>
 * A transition that declares {@code distinct-from} is performed only by a person the rule does not name
 * (GDR-FORMS-20, {@link Transition.Distinct}): not by the {@code Actor} of the one newest commit since the last
 * version of the document or entry that carries any of the listed transitions, and, with {@code editors}, not by the
 * {@code Actor} of any save since the last version, nor by a call that saves changed content itself. The commits are
 * those that changed the directory of the document or entry and that its highest version does not hold. For a call
 * that saves, the rule is checked on the clone after the rights and before the verifier, and on every attempt of the
 * save; a call it names is {@link FormsOutcome#SAME_PERSON}, nothing saved. The listed transition must leave the commit
 * the rule reads: on {@code save} it is {@link FormsOutcome#NOTHING_RECORDED} when its save changes nothing. A workflow
 * without the key asks nothing.
 * <p>
 * A transition on {@code finalize} whose save succeeded and whose finalize did not is resumed by performing it again:
 * its {@code from} is no longer the current state, but when the workflow has a transition of that id on
 * {@code finalize} whose {@code to} is the current state, its right is asked and its identity verification runs
 * first, once, before the
 * fetch and before anything is written; then, when the clone, fetched through {@link StoreWriter#fetch()} (a failed
 * fetch passed on), shows no version of the saved state and that state entered from the transition's
 * {@code from} (the newest commit of the target branch that changed the file to another state holds {@code from}; an
 * absent file counts as the initial state) by a commit that carries the id of the transition in its trailer
 * {@code Transition}, the tip is finalized into a version, pinned to it, without a second state
 * write and without the caller's edits. A state reached by another transition, such as a save that leads to the same
 * state or another finalize transition with the same {@code from} and {@code to}, and a state saved by a commit that
 * names no transition, is not resumed. A resumed call that names a reviewed commit finalizes only when the commit
 * that entered the state was saved onto what was reviewed and the tip still holds the document or entry as that
 * commit does; the rule {@code distinct-from} is applied to the resumed call on the fetched clone, after its
 * identity verification. The saved state has no version when the tip of the target branch holds the file in that state
 * and, for a document, no version of the key points at a commit that has the tip in its history, so the version is
 * decided by commit ancestry and a cycle back to data byte-identical to an earlier version is finalized again; for a
 * numbered entry, whose version commit has only {@code main} as its parent, when the commit the trailer
 * {@code Source-Commit} of the highest version's commit names, the finalized source commit the store records, does not
 * have in its history the newest commit of the tip that changed the entry's file, so a cycle byte-identical to that
 * version that was never finalized is finalized on retry, and a save of another entry does not lead to a second
 * version; only a version commit without that trailer falls back to the comparison of the file of the highest version
 * with the file of the tip, byte for byte.
 * A branch that moved since is refused by the pin with nothing written.
 * Any other transition whose {@code from} is not the current state stays {@link FormsOutcome#TRANSITION_REFUSED}, and
 * so does a finalize transition whose saved state already has its version.
 * A save whose draft changes nothing, such as a self-loop from {@code approved} to {@code approved} that writes identical
 * content, runs no step in the store. Its saved commit is then verified before anything is finalized: the checks of the
 * step are applied to the files of that commit, a refusal ends the transition as a refusal of the step would, and an
 * output that is stale on that commit is rewritten through a second draft and save, whose commit is the one finalized.
 * The draft written before the save of a transition stays when the save does not succeed, as every draft of the user
 * does; the draft of a stage operation is restored instead, as described below, and so is the draft of a transition
 * whose draft write overtook one of the author ({@link Result.Conflicting}).
 * <p>
 * For a workflow that declares stages (GDR-FORMS-5), {@link #complete} and {@link #reopen} write and remove
 * {@code gdr.completion} in the part of a stage by a save that keeps the state, and every save checks on every
 * attempt that the part and the fragments of a stage completed on the tip stay unchanged and that
 * {@code gdr.completion} is written by those two operations only. When the save of such an operation saves nothing,
 * one further draft commit puts back the files the author's draft held before the call at the paths the operation
 * wrote, so the staged part leaves no change behind. That restore is best effort: a path that a later draft write of
 * the author changed meanwhile is left as that write left it, a draft that no longer exists is not written again, a
 * failed restore leaves the draft as it is, and the result of the operation is the same in every case.
 * <p>
 * A new entry of a numbered kind is drafted under the ULID key of {@link RunningNumbers#newKey(Kind)} and receives its
 * running number on its first {@code save} or {@code finalize} (GDR-FORMS-9): the step of every attempt reads the counter
 * of the attempt's tip, takes the next number, moves the directory of the draft to the directory of that number, with
 * its parts, fragments and attached files, and writes the advanced counter and the output in the one save commit, which
 * the compare-and-swap of the store pushes, so two concurrent creators never
 * receive the same number. {@link Result.Performed#key()} then holds the key of the number, the key the caller uses from
 * then on; a finalize finalizes the entry under it. When that save succeeded and its finalize failed or created no
 * version of the saved state, {@link Result.NotPerformed#allocatedKey()} holds the key of the number: the caller retries
 * under it, which resumes the finalize and allocates no second number.
 * <p>
 * An exception of an {@link de.cuioss.git.document.store.IndexContributor} or a
 * {@link de.cuioss.git.document.store.CommitListener} called after a save or a finalize of the transition pushed
 * propagates in place of the result, as the store documents. The forms of {@link #perform}, {@link #complete} and
 * {@link #reopen} that take a {@link SaveReceipt} leave the caller what was written all the same: the store records the
 * commit of the save, also of the second save that rewrites a stale output, and the version of the finalize before
 * those callbacks run, and the step records the key of the
 * running number it allocated to a new entry before the commit is pushed (GDR-FORMS-9), so the caller finds the entry
 * and performs the transition again under that key; a save that pushed nothing leaves the key of the call there.
 * <p>
 * A new entry that needs the counter of an earlier repository ({@link Definition#continuing}) and is refused for it is
 * decided once more after a {@link StoreWriter#fetch()}, before anything is written (GDR-FORMS-24): a fetch that fails
 * ends the transition with its passed-on result, and an exception of a contributor or listener called by that fetch
 * propagates with nothing pushed.
 * <p>
 * The current state is read through the bare clone of the writer, which the caller opens on the git directory it
 * passed to {@link StoreWriter#open}; this class only reads it, through the package-private {@link CloneReader}. This
 * class is the facade of the package-private {@link TransitionRunner}, which runs a transition over
 * {@link TransitionContext}, {@link TransitionSave}, {@link DraftStaging}, {@link UnchangedSave} and
 * {@link TransitionOutcomes}. A detail names a path of the document, a reference or
 * the problem, never a data value or an attested value; a detail passed on from the store can name a draft reference,
 * which holds the pseudonym of the user; violations and the JSON Pointers of missing fields are data
 * of {@link Result.Refused}, conflicting paths data of {@link Result.Conflicting} (GDR-NFR-3). Every result is logged
 * as {@code GIT_FORMS-2} or {@code GIT_FORMS-3} with the mechanism and the commit id or the name of the outcome only.
 *
 * @since 0.1
 */
public final class DocumentTransitions {

    /** The detail of a transition whose {@code from} is not the current state of the document. */
    static final String NOT_IN_CURRENT_STATE = "transition: not allowed in the current state";

    /** The detail of a call whose transition or stage operation declares a right the access check denied. */
    static final String ACCESS_DENIED_DETAIL = AccessGate.DENIED_DETAIL;

    /** The detail of a call with edits in a state whose right the access check denied. */
    static final String STATE_ACCESS_DENIED_DETAIL = AccessGate.STATE_DENIED_DETAIL;

    /** The detail of a transition whose identity verification the verifier refused. */
    static final String IDENTITY_NOT_VERIFIED_DETAIL = "identity: not verified";

    /** The detail of a transition whose verifier could not decide. */
    static final String VERIFIER_UNAVAILABLE_DETAIL = "identity: the verifier could not decide";

    /** The detail of a transition whose verifier returned no result. */
    static final String VERIFIER_NO_RESULT_DETAIL = "identity: verifier: no result";

    /** The detail of a finalize that only completed an earlier finalize of another save. */
    static final String SAVED_NOT_FINALIZED_DETAIL = "finalize: an earlier finalize was completed, the saved state is not"
            + " finalized";

    /** The name of the receipt argument in its null check. */
    private static final String RECEIPT = "receipt";

    /** The name of the argument that holds the caller, for a {@code NullPointerException}. */
    private static final String CALLER_ARGUMENT = "caller";

    private final TransitionRunner runner;

    /**
     * Creates the transitions of a kind whose workflow declares no right.
     *
     * @param writer     the write path of the repository of the kind
     * @param repository the bare clone of the writer, read for the current state and the draft
     * @param definition the kind, its schema, its workflow and its template
     * @param links      the resolution of the targets of the link fields (GDR-FORMS-8)
     * @param persons    the person directory that decides about a newly entered person field (GDR-FORMS-13)
     * @param verifier   the verification of the identity of the user the application decides (GDR-FORMS-7);
     *                   {@code null} only for a workflow none of whose transitions and stage operations requires it
     * @throws NullPointerException     if an argument other than {@code verifier} is {@code null}
     * @throws IllegalArgumentException as
     *                                  {@link #DocumentTransitions(StoreWriter, Repository, Definition, LinkTargets, PersonDirectory, IdentityVerifier, AccessCheck)}
     *                                  throws it without an access check, so also for a workflow that declares a right
     */
    public DocumentTransitions(StoreWriter writer, Repository repository, Definition definition, LinkTargets links,
            PersonDirectory persons, @Nullable IdentityVerifier verifier) {
        this(writer, repository, definition, links, persons, verifier, null);
    }

    /**
     * Creates the transitions of a kind.
     * <p>
     * A workflow with a transition whose {@link Transition#stepUp()} is {@code true}, as the default workflow's
     * transitions on {@code finalize} are, or with a stage whose {@code complete} or {@code reopen} requires identity
     * verification, needs a verifier; a workflow without either may be given none. A workflow that declares a
     * {@code right}, on a transition, on a stage operation or on a state, needs an access check; a workflow that
     * declares none may be given none.
     *
     * @param writer     the write path of the repository of the kind
     * @param repository the bare clone of the writer, read for the current state and the draft
     * @param definition the kind, its schema, its workflow and its template
     * @param links      the resolution of the targets of the link fields (GDR-FORMS-8)
     * @param persons    the person directory that decides whether a newly entered value of a field of the format
     *                   {@code gdr-person} names a current member (GDR-FORMS-13), read through its interface only,
     *                   usually the active directory of the writer; it is asked while a save holds the locks of the
     *                   store, so it must answer from memory, as {@code GitPersonDirectory} of {@code git-directory} does
     * @param verifier   the verification of the identity of the user the application decides (GDR-FORMS-7), called
     *                   for every transition and stage operation that requires it; {@code null} only for a workflow
     *                   none of whose transitions and stage operations requires it
     * @param access     the check of the rights the workflow declares, decided by the application (GDR-FORMS-5),
     *                   called for every transition, stage operation and state that declares one; {@code null} only
     *                   for a workflow that declares no right
     * @throws NullPointerException     if an argument other than {@code verifier} and {@code access} is {@code null}
     * @throws IllegalArgumentException if the layout of the kind cannot be created ({@link DocumentLayout}), if the
     *                                  definition is used within another entry of the registry than the one the
     *                                  writer was opened for
     *                                  ({@link Definition#within(RepositoryRegistry, StoreRepository)}), if a
     *                                  transition or a stage operation of the workflow requires identity verification
     *                                  and no verifier was passed, or if a transition, a stage operation or a state
     *                                  of the workflow declares a right and no access check was passed; the detail
     *                                  names the transition, the stage or the state
     */
    public DocumentTransitions(StoreWriter writer, Repository repository, Definition definition, LinkTargets links,
            PersonDirectory persons, @Nullable IdentityVerifier verifier, @Nullable AccessCheck access) {
        Objects.requireNonNull(writer, "writer");
        Objects.requireNonNull(repository, "repository");
        Objects.requireNonNull(definition, "definition");
        Objects.requireNonNull(links, "links");
        Objects.requireNonNull(persons, "persons");
        if (verifier == null) {
            definition.workflow().transitions().stream().filter(Transition::stepUp).findFirst()
                    .ifPresent(transition -> {
                        throw new IllegalArgumentException("verifier: the transition " + transition.id()
                                + " requires identity verification and no verifier was passed");
                    });
            definition.workflow().stages().stream()
                    .filter(stage -> stage.complete().stepUp() || stage.reopen().stepUp()).findFirst()
                    .ifPresent(stage -> {
                        throw new IllegalArgumentException("verifier: the stage " + stage.name()
                                + " requires identity verification and no verifier was passed");
                    });
        }
        if (access == null) {
            undecidedRight(definition.workflow()).ifPresent(declaring -> {
                throw new IllegalArgumentException("access: " + declaring
                        + " declares a right and no access check was passed");
            });
        }
        RunningNumbers.@Nullable Rollover rollover = definition.rollover();
        if (rollover != null) {
            rollover.requireWriter(writer);
        }
        this.runner = new TransitionRunner(writer, repository, definition, links, persons, verifier, access);
    }

    /**
     * Finds what declares a right in a workflow, for the refusal of a workflow whose rights nothing would decide.
     *
     * @param workflow the workflow
     * @return {@code the transition <id>}, {@code the stage <name>} or {@code the state <name>} of the first
     *         declaration, transitions before stages before states, each in file order; empty for a workflow that
     *         declares no right
     */
    static Optional<String> undecidedRight(Workflow workflow) {
        Optional<String> transition = workflow.transitions().stream().filter(declared -> declared.right() != null)
                .map(declared -> "the transition " + declared.id()).findFirst();
        if (transition.isPresent()) {
            return transition;
        }
        Optional<String> stage = workflow.stages().stream()
                .filter(declared -> declared.complete().right() != null || declared.reopen().right() != null)
                .map(declared -> "the stage " + declared.name()).findFirst();
        if (stage.isPresent()) {
            return stage;
        }
        return workflow.states().stream().filter(state -> workflow.right(state).isPresent())
                .map(state -> "the state " + state).findFirst();
    }

    /**
     * Performs a transition of the workflow on a document or entry.
     * <p>
     * An exception of the {@link AccessCheck} or of the {@link IdentityVerifier} propagates unchanged, before anything
     * is written. Of the
     * {@link CatalogResolver} of the {@link LinkTargets}, an {@link java.io.UncheckedIOException} ends the transition
     * with the passed-on {@link GitOutcome#FAILED}, as the store ends a save whose step throws one, and every other
     * exception propagates unchanged out of the save that checks the link, nothing being pushed.
     * <p>
     * Every save and finalize checks the fields of the format {@code gdr-person} of valid data (GDR-FORMS-13) on every
     * attempt: a value the tip the attempt commits on holds in the same field is held and stays valid, also for a
     * former member. In a list the field is the pointer with its indices left open, and a value is held as often as the
     * tip holds it there. A newly entered value must be a current member of the {@link PersonDirectory}, else it
     * is a {@link Violation} at its JSON Pointer with the message {@code person: not a current member}, which never
     * carries the value; a directory that is not attached or is stale ends the transition with the passed-on
     * {@link StoreOutcome#UNAVAILABLE}.
     * <p>
     * The pseudonym of the caller is resolved once through {@link StoreWriter#pseudonym(Caller)}, after the collection
     * check and before anything is read or written: it is the pseudonym of the {@link VerificationRequest}. Every
     * write of the store asks the person directory again for the owner of the draft and the author of its commits, and
     * expects that pseudonym ({@link Caller#expecting(String)}), so the pseudonym of the request, the owner of the
     * draft and the author of the commits are one. When the directory's answer for the caller changes during the call,
     * the next write ends the transition with the passed-on {@link GitOutcome#CONFLICT} and the detail
     * {@value Caller#IDENTITY_CHANGED}, nothing written under the other pseudonym. A non-success of that
     * resolution ends the transition with the passed-on outcome of the directory, nothing written and the verifier not
     * called.
     *
     * @param caller      the caller: by its pseudonym the owner of the draft and the author of the commits
     * @param attestation what the caller attests about themselves: passed to the {@link IdentityVerifier} of a
     *                    transition that requires verification, and written as the trailers of every save and version
     *                    commit, marked as verified when the transition was verified
     * @param key         the document or entry, of the collection of the kind
     * @param transition  the id of the transition
     * @param change      the edits, the expected blob ids and the message of the call
     * @return {@link Result.Performed} with the commit the transition wrote and the key of the document or entry, the
     *         key of the allocated running number after the first save of a new entry; {@link Result.Refused} with the
     *         findings
     *         for {@link FormsOutcome#INVALID} or {@link FormsOutcome#MANDATORY_FIELDS_MISSING}, a link field of the
     *         data whose text is of neither link form or whose target does not exist being a {@link Violation} at its
     *         JSON Pointer with the message {@code link: no such target} for a missing target (GDR-FORMS-8), and a newly
     *         entered person field that names no current member a {@link Violation} at its JSON Pointer with the
     *         message {@code person: not a current member} (GDR-FORMS-13);
     *         {@link Result.Conflicting} with the conflicting paths; or {@link Result.NotPerformed} with
     *         {@link FormsOutcome#TRANSITION_REFUSED}, {@link FormsOutcome#ACCESS_DENIED} when the access check
     *         denied the right of the transition (detail {@value #ACCESS_DENIED_DETAIL}) or, for a call that changes
     *         the content, the right of the current state (detail {@value #STATE_ACCESS_DENIED_DETAIL}),
     *         {@link FormsOutcome#DOCUMENT_FROZEN} for a document or entry in a frozen state,
     *         {@link FormsOutcome#CHANGED_SINCE_REVIEW} for a call that names a reviewed commit the branch moved on
     *         from, {@link FormsOutcome#SAME_PERSON} for a performer the rule {@code distinct-from} names,
     *         {@link FormsOutcome#NOTHING_RECORDED} for a transition on {@code save} that a {@code distinct-from} lists
     *         and whose save changed nothing, {@link FormsOutcome#IDENTITY_NOT_VERIFIED} when the verifier
     *         returned {@link VerificationResult#NOT_VERIFIED}, {@link FormsOutcome#SAVED_NOT_FINALIZED} for a
     *         finalize that only completed an earlier finalize of another save, the saved state staying on the branch
     *         until the transition is performed again, or the passed-on outcome of the store or of Git, for example
     *         the non-success of the person directory that resolves the pseudonym of the caller,
     *         {@link de.cuioss.git.document.store.StoreOutcome#UNAVAILABLE} when the access check or the verifier
     *         could not decide, {@link GitOutcome#FAILED} when one of them returned no result,
     *         {@link de.cuioss.git.document.store.StoreOutcome#MALFORMED} for a file of the document
     *         that cannot be read, an attestation the store refuses, or an edit or a changed file of the draft outside
     *         the directory of the document or entry (GDR-FORMS-22), the outcome of a failed resolution of a link
     *         target, the non-success of the person directory for a newly entered person field, among them
     *         {@link de.cuioss.git.document.store.StoreOutcome#UNAVAILABLE} for a directory that is not attached or is
     *         stale, or {@link GitOutcome#REJECTED} after the last attempt of the save; a finalize whose save
     *         allocated a running number and that failed, or that created no version of the saved state, carries the key of that
     *         number in {@link Result.NotPerformed#allocatedKey()}, under which the transition is performed again
     * @throws NullPointerException     if an argument is {@code null}
     * @throws IllegalArgumentException if the key is not of the collection of the kind
     */
    public Result perform(Caller caller, Attestation attestation, DocumentKey key, String transition, Change change) {
        return perform(caller, attestation, key, transition, change, new SaveReceipt());
    }

    /**
     * Performs a transition of the workflow on a document or entry like
     * {@link #perform(Caller, Attestation, DocumentKey, String, Change)} and records what it wrote in the caller's
     * receipt (GDR-STORE-10, GDR-FORMS-9). The receipt is emptied first, before the other arguments are checked, so it
     * holds nothing of an earlier call. The save and the finalize of the transition record there, before their
     * events reach the indexes and the listeners, the commit they wrote and the version of the finalize; so does the
     * second save that rewrites an output that is stale on the commit of an unchanged save, replacing the commit of the
     * first, whose own save wrote no commit and recorded the tip of the target branch. A finalize that reached no
     * version commit and a second save that saved nothing leave the commit recorded before them; the step of
     * the first save of a new entry of a numbered kind replaces the key of the call with the key of the running number
     * it allocated, before the commit is pushed, and a save that pushed nothing gets the key of the call back once it
     * returned or threw. When an {@link de.cuioss.git.document.store.IndexContributor} or a
     * {@link de.cuioss.git.document.store.CommitListener} throws after the push, its exception propagates in place of
     * the result, and the receipt still holds the commit, the version of a completed finalize and the allocated key,
     * under which the caller finds the entry and performs the transition again. One that throws while the events of
     * the save before a finalize are emitted ends the call before the finalize runs, so the receipt then holds the
     * commit of that save and no version. An {@code intermediate-save} writes
     * only a draft and records nothing.
     *
     * @param caller      the caller: by its pseudonym the owner of the draft and the author of the commits
     * @param attestation what the caller attests about themselves, as for the receipt-less form
     * @param key         the document or entry, of the collection of the kind
     * @param transition  the id of the transition
     * @param change      the edits, the expected blob ids and the message of the call
     * @param receipt     the receipt of this call, confined to its thread
     * @return the results of {@link #perform(Caller, Attestation, DocumentKey, String, Change)}
     * @throws NullPointerException     if an argument is {@code null}
     * @throws IllegalArgumentException if the key is not of the collection of the kind
     */
    public Result perform(Caller caller, Attestation attestation, DocumentKey key, String transition, Change change,
            SaveReceipt receipt) {
        Objects.requireNonNull(receipt, RECEIPT).clear();
        Objects.requireNonNull(caller, CALLER_ARGUMENT);
        Objects.requireNonNull(attestation, "attestation");
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(transition, "transition");
        Objects.requireNonNull(change, "change");
        return runner.perform(caller, attestation, key, transition, change, receipt);
    }

    /**
     * Completes a stage of a document (GDR-FORMS-5): a save that keeps the state and writes
     * {@code completion: {at, by}} into the part of the stage, {@code at} the instant of the call in UTC, ISO 8601 to
     * the second, and {@code by} the pseudonym of the caller, resolved once as for {@link #perform}.
     * <p>
     * The current state is read as {@link #perform} reads it. A stage the workflow does not have is
     * {@link FormsOutcome#TRANSITION_REFUSED} with the detail {@value TransitionOutcomes#STAGE_NOT_IN_WORKFLOW}. When
     * the stage declares {@code complete.right}, and when the call changes the content, by its edits or by changed
     * content of the caller's draft, and the current state declares a right, the {@link AccessCheck} is asked as for
     * {@link #perform}, before the verifier. A document in a state the workflow does not declare is the passed-on
     * {@link de.cuioss.git.document.store.StoreOutcome#MALFORMED}, and one in a frozen state is
     * {@link FormsOutcome#DOCUMENT_FROZEN}. When
     * the stage declares {@code complete.step-up}, the {@link IdentityVerifier} is called once, with a
     * {@link VerificationRequest} whose transition is the self-loop of the current state on {@code save} with the id
     * {@code complete} and whose {@code stage} names the stage, before anything is written (GDR-FORMS-7), with the
     * results of {@link #perform}. The save commit carries the trailer {@code Stage: <stage> complete}. The caller's edits of other files and the part with {@code gdr.completion} are
     * written as a draft and saved through {@link StoreWriter#save} with the step of the save, which on every attempt
     * writes the part as the author's draft holds it, with its edits (the part of the tip when the draft holds none),
     * with {@code gdr.completion} added and refuses: a state on the tip that is no
     * longer the current state the call read, a stage that does not apply or is already completed, as
     * {@link FormsOutcome#TRANSITION_REFUSED} ({@value TransitionOutcomes#STAGE_DOES_NOT_APPLY},
     * {@value TransitionOutcomes#STAGE_ALREADY_COMPLETED}); a stage with an open predecessor as
     * {@link FormsOutcome#STAGES_OPEN} naming the open predecessors ({@code stages: open: <name>}); a part that lacks
     * a mandatory field as {@link FormsOutcome#MANDATORY_FIELDS_MISSING} (the part written, the draft's edits included),
     * its JSON Pointers all starting with the part;
     * a change of the part or a fragment of another, completed stage, or of {@code gdr.completion} of another
     * stage, as {@link FormsOutcome#INVALID}. Then the data are validated, the links and the newly entered person
     * fields checked (GDR-FORMS-13, as for {@link #perform}) and the output regenerated as by every save. The
     * operation is never finalized. When its save saves nothing, refused, conflicting or passed on, the author's draft
     * is restored, best effort, to the files it held before the call at the paths the operation wrote, except at a path a later draft write of the author is seen to have changed meanwhile. The
     * check and the write of the restore are not atomic, because the store has no compare-and-swap on a draft, so
     * a draft write that lands between them is not detected.
     *
     * @param caller      the caller: by its pseudonym the owner of the draft, the author of the commit and the
     *                    {@code by} of the completion
     * @param attestation what the caller attests about themselves, as for {@link #perform}
     * @param key         the document, of the collection of the kind
     * @param stage       the name of the stage
     * @param change      the edits, the expected blob ids and the message; an edit of the part of the stage is the
     *                    content of the part the operation writes, saved and validated with it, so one call saves
     *                    the part and operates on its stage
     * @return {@link Result.Performed} with the save commit; {@link Result.Refused} with the findings of
     *         {@link FormsOutcome#INVALID} or {@link FormsOutcome#MANDATORY_FIELDS_MISSING}; {@link Result.Conflicting}
     *         with the conflicting paths; or {@link Result.NotPerformed} with {@link FormsOutcome#TRANSITION_REFUSED},
     *         {@link FormsOutcome#STAGES_OPEN}, {@link FormsOutcome#ACCESS_DENIED},
     *         {@link FormsOutcome#IDENTITY_NOT_VERIFIED}, or the passed-on outcome of
     *         the store or of Git, as for {@link #perform}
     * @throws NullPointerException     if an argument is {@code null}
     * @throws IllegalArgumentException if the key is not of the collection of the kind
     */
    public Result complete(Caller caller, Attestation attestation, DocumentKey key, String stage, Change change) {
        return complete(caller, attestation, key, stage, change, new SaveReceipt());
    }

    /**
     * Completes a stage of a document like {@link #complete(Caller, Attestation, DocumentKey, String, Change)} and
     * records the commit its save wrote in the caller's receipt before the events of the save reach the indexes and the
     * listeners, so the receipt holds it also when one of them throws and its exception replaces the result. The
     * receipt is emptied first, before the other arguments are checked, so it holds nothing of an earlier call. When the
     * save changed nothing and the output is stale on the saved commit, the second save that rewrites it records its
     * commit there in the same way; when that second save saves nothing, the receipt keeps the commit the first one
     * recorded.
     *
     * @param caller      the caller, as for the receipt-less form
     * @param attestation what the caller attests about themselves, as for {@link #perform}
     * @param key         the document, of the collection of the kind
     * @param stage       the name of the stage
     * @param change      the edits, the expected blob ids and the message
     * @param receipt     the receipt of this call, confined to its thread
     * @return the results of {@link #complete(Caller, Attestation, DocumentKey, String, Change)}
     * @throws NullPointerException     if an argument is {@code null}
     * @throws IllegalArgumentException if the key is not of the collection of the kind
     */
    public Result complete(Caller caller, Attestation attestation, DocumentKey key, String stage, Change change,
            SaveReceipt receipt) {
        return operate(caller, attestation, key, stage, change, TransitionCall.Operation.COMPLETE, receipt);
    }

    /**
     * Reopens a completed stage of a document (GDR-FORMS-5): a save that keeps the state and removes
     * {@code gdr.completion} from the part of the stage, after which the part and the fragments of the stage may be
     * changed again.
     * <p>
     * The current state, the lookup of the stage, the refusal of a frozen document, the access check when the stage
     * declares {@code reopen.right} or the call changes the content in a state with a right, the identity
     * verification when the stage declares
     * {@code reopen.step-up} (the self-loop with the id {@code reopen}) and the save are those of {@link #complete};
     * the save commit carries the trailer {@code Stage: <stage> reopen}.
     * On every attempt the step writes the part as the author's draft holds it (the part of the tip when the draft
     * holds none) without {@code gdr.completion} and refuses a part that
     * holds none on the tip as {@link FormsOutcome#TRANSITION_REFUSED} with the detail
     * {@value TransitionOutcomes#STAGE_NOT_COMPLETED}, and a change of the part or a fragment of another, completed
     * stage, or of {@code gdr.completion} of another stage, as {@link FormsOutcome#INVALID}; the data, the links and
     * the newly entered person fields are checked as by every save (GDR-FORMS-13, as for {@link #perform}). The
     * operation is never finalized. When its save saves nothing, the author's draft is restored as for
     * {@link #complete}, best effort, not at a path a later draft write of the author is seen to have changed, and
     * without an atomic check and write (see {@link #complete}).
     *
     * @param caller      the caller: by its pseudonym the owner of the draft and the author of the commit, resolved
     *                    once as for {@link #perform}
     * @param attestation what the caller attests about themselves, as for {@link #perform}
     * @param key         the document, of the collection of the kind
     * @param stage       the name of the stage
     * @param change      the edits, the expected blob ids and the message; an edit of the part of the stage is the
     *                    content of the part the operation writes, saved and validated with it, so one call saves
     *                    the part and operates on its stage
     * @return {@link Result.Performed} with the save commit; {@link Result.Refused} with the findings of
     *         {@link FormsOutcome#INVALID}; {@link Result.Conflicting} with the conflicting paths; or
     *         {@link Result.NotPerformed} with {@link FormsOutcome#TRANSITION_REFUSED},
     *         {@link FormsOutcome#ACCESS_DENIED}, {@link FormsOutcome#IDENTITY_NOT_VERIFIED}, or the passed-on outcome
     *         of the store or of Git, as for {@link #perform}
     * @throws NullPointerException     if an argument is {@code null}
     * @throws IllegalArgumentException if the key is not of the collection of the kind
     */
    public Result reopen(Caller caller, Attestation attestation, DocumentKey key, String stage, Change change) {
        return reopen(caller, attestation, key, stage, change, new SaveReceipt());
    }

    /**
     * Reopens a completed stage of a document like {@link #reopen(Caller, Attestation, DocumentKey, String, Change)} and
     * records the commit its save wrote in the caller's receipt, as
     * {@link #complete(Caller, Attestation, DocumentKey, String, Change, SaveReceipt)} does.
     *
     * @param caller      the caller, as for the receipt-less form
     * @param attestation what the caller attests about themselves, as for {@link #perform}
     * @param key         the document, of the collection of the kind
     * @param stage       the name of the stage
     * @param change      the edits, the expected blob ids and the message
     * @param receipt     the receipt of this call, confined to its thread
     * @return the results of {@link #reopen(Caller, Attestation, DocumentKey, String, Change)}
     * @throws NullPointerException     if an argument is {@code null}
     * @throws IllegalArgumentException if the key is not of the collection of the kind
     */
    public Result reopen(Caller caller, Attestation attestation, DocumentKey key, String stage, Change change,
            SaveReceipt receipt) {
        return operate(caller, attestation, key, stage, change, TransitionCall.Operation.REOPEN, receipt);
    }

    /**
     * Answers what a user may do with a document or entry in its current state (GDR-FORMS-5), without doing it: the
     * transitions whose {@code from} is the current state, in the order of the workflow file, each with its id, the
     * state it enters, its right, whether it requires identity verification, whether it finalizes and whether the user
     * holds its right; and whether the user may change the content in that state, which is the right of the state.
     * <p>
     * The pseudonym of the caller is resolved through {@link StoreWriter#pseudonym(Caller)} and the current state read
     * as {@link #perform} reads it, from the clone as it is, without a fetch. The {@link AccessCheck} is asked once
     * per distinct right, first for the right of the state, then for the rights of the transitions in their order; a
     * transition or a state without a right is granted without a call. A denied right is no refusal of the query: the
     * transition is listed with {@code granted} {@code false}. The answer is a statement about the moment of the call:
     * {@link #perform} asks the check again. A finalize that a retry would resume is not listed, since its
     * {@code from} is not the current state. For a state the workflow does not declare the answer holds no transition
     * and {@code editable} {@code false}, and no right is asked. Nothing is written and nothing is logged.
     *
     * @param caller the caller, whose pseudonym the access check is asked for
     * @param key    the document or entry, of the collection of the kind
     * @return {@link FormsOutcome#OK} with the current state, whether the caller may edit and the transitions; the
     *         non-success of the person directory that resolves the pseudonym, passed on; the passed-on
     *         {@link de.cuioss.git.document.store.StoreOutcome#MALFORMED} for a file whose state cannot be read; the
     *         passed-on {@link de.cuioss.git.document.store.StoreOutcome#UNAVAILABLE} when the access check could not
     *         decide about a right; the passed-on {@link GitOutcome#FAILED} when it returned no result, and for an
     *         I/O failure while reading the clone
     * @throws NullPointerException     if an argument is {@code null}
     * @throws IllegalArgumentException if the key is not of the collection of the kind
     */
    public FormsResult<PossibleTransitions> possible(Caller caller, DocumentKey key) {
        Objects.requireNonNull(caller, CALLER_ARGUMENT);
        Objects.requireNonNull(key, "key");
        return runner.possible(caller, key);
    }

    private Result operate(Caller caller, Attestation attestation, DocumentKey key, String stage, Change change,
            TransitionCall.Operation operation, SaveReceipt receipt) {
        Objects.requireNonNull(receipt, RECEIPT).clear();
        Objects.requireNonNull(caller, CALLER_ARGUMENT);
        Objects.requireNonNull(attestation, "attestation");
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(stage, "stage");
        Objects.requireNonNull(change, "change");
        return runner.operate(caller, attestation, key, stage, change, operation, receipt);
    }

    /**
     * What a kind brings to its transitions: the kind, its schema, its workflow and its template.
     * <p>
     * The stages of the workflow are checked against the schema and the template (GDR-FORMS-5): a numbered kind has
     * no stages, the part of every stage is a split part of the schema (a top-level property of type {@code object}
     * with {@value FormSchema#SPLIT} {@code true}), and every narrative name of a stage is a fragment the template
     * inserts with {@code {{>name}}}, a kind without a template inserting none. A stage that breaks one of these rules
     * is a configuration the application read, so {@link #of} returns it as a result; a template given to a kind
     * without one, or none given to a kind with one, is a wiring error of the caller and is thrown.
     *
     * @since 0.1
     */
    public static final class Definition {

        private static final String FORMAT = "format";

        /** The problem of a {@code when} that needs a field the structure of the schema rules out. */
        private static final String UNREACHABLE = "a field the schema cannot hold";

        private static final String MARKED = "marked with " + FormSchema.PERSONAL + ", whose value the index would hold";

        private final Kind kind;
        private final FormSchema schema;
        private final Workflow workflow;
        private final @Nullable DocumentTemplate template;
        private final RunningNumbers.@Nullable Earlier earlier;
        private final RunningNumbers.@Nullable Rollover rollover;

        private Definition(Kind kind, FormSchema schema, Workflow workflow, @Nullable DocumentTemplate template,
                RunningNumbers.@Nullable Earlier earlier, RunningNumbers.@Nullable Rollover rollover) {
            this.kind = kind;
            this.schema = schema;
            this.workflow = workflow;
            this.template = template;
            this.earlier = earlier;
            this.rollover = rollover;
        }

        /**
         * Returns this definition for a repository its alias rolled over to (GDR-FORMS-24): the first running number
         * allocated there continues after the counter the earlier repository reached. The counter is read once per
         * attempt of a save that finds no counter file in its own repository; from the first allocation on, the
         * counter file of the later repository decides, also for an instance whose clone does not hold it yet: a
         * transition that is refused for this counter fetches and is decided again. {@link
         * RunningNumbers#earlier(Repository, Kind)} answers the counter of an earlier repository only once it is closed
         * ({@link RunningNumbers#close}), so the first allocation of the later repository is refused until then. A
         * repository that is closed before it allocated a number is closed at that counter, so the repository after it
         * continues the numbers of the alias.
         *
         * @param earlier the counter of the earlier repository of the alias, such as
         *                {@link RunningNumbers#earlier(Repository, Kind)}
         * @return the definition with that counter and everything else unchanged
         * @throws NullPointerException     if {@code earlier} is {@code null}
         * @throws IllegalArgumentException if the kind is not numbered
         */
        public Definition continuing(RunningNumbers.Earlier earlier) {
            Objects.requireNonNull(earlier, "earlier");
            if (!kind.isNumbered()) {
                throw new IllegalArgumentException("kind: a per-document kind has no running numbers");
            }
            return new Definition(kind, schema, workflow, template, earlier, rollover);
        }

        /**
         * Returns this definition for the repository of one entry of an alias that rolls over (GDR-FORMS-24), with
         * the system clock in UTC; see {@link #within(RepositoryRegistry, StoreRepository, Clock)}.
         *
         * @param registry the registry that holds the entries of the alias
         * @param entry    the entry of the repository the definition is used in
         * @return the definition with that registry and entry and everything else unchanged
         * @throws NullPointerException     if an argument is {@code null}
         * @throws IllegalArgumentException if the kind is not numbered, or if the entry is not the entry of the
         *                                  registry the kind lies in
         */
        public Definition within(RepositoryRegistry registry, StoreRepository entry) {
            return within(registry, entry, Clock.systemUTC());
        }

        /**
         * Returns this definition for the repository of one entry of an alias that rolls over (GDR-FORMS-24): a
         * running number is allocated there only while that entry is the one the alias writes its new documents to
         * ({@link RepositoryRegistry#current(String, java.time.Instant)}). A transition that would allocate a
         * number asks the registry before it writes its draft, and every attempt of its save asks again: in a
         * repository that is not the current one the transition ends with the passed-on
         * {@link StoreOutcome#REFUSED}. A later repository of the alias
         * allocates its first number only with the counter of the earlier one
         * ({@link #continuing(RunningNumbers.Earlier)}); without it the transition ends with the passed-on
         * {@link StoreOutcome#MALFORMED}, once the clone holds no counter file of that repository after a fetch
         * either, so no numbering starts again at 1. A branch the store holds back stays behind its fetched tip after a
         * fetch ({@link StoreWriter#heldBranches()}), so the refusal then says nothing about the remote. The entries a
         * repository holds keep their saves, transitions and attached files. The definition is used with the writer of
         * that entry only ({@link StoreWriter#entry()}): {@link DocumentTransitions} and {@link RunningNumbers#close}
         * refuse another one, and the closing refuses the repository that is the current one.
         *
         * @param registry the registry that holds the entries of the alias
         * @param entry    the entry of the repository the definition is used in: its alias and its path are those of
         *                 the kind
         * @param clock    the clock the instant of an allocation and of a closing is read from
         * @return the definition with that registry, entry and clock and everything else unchanged
         * @throws NullPointerException     if an argument is {@code null}
         * @throws IllegalArgumentException if the kind is not numbered, or if the entry is not the entry of the
         *                                  registry the kind lies in
         */
        public Definition within(RepositoryRegistry registry, StoreRepository entry, Clock clock) {
            Objects.requireNonNull(registry, "registry");
            Objects.requireNonNull(entry, "entry");
            Objects.requireNonNull(clock, "clock");
            if (!kind.isNumbered()) {
                throw new IllegalArgumentException("kind: a per-document kind has no running numbers");
            }
            if (!entry.alias().equals(kind.repository()) || !entry.path().equals(kind.path())
                    || !registry.repositories(entry.alias()).contains(entry)) {
                throw new IllegalArgumentException("entry: not the entry of the registry the kind lies in");
            }
            return new Definition(kind, schema, workflow, template, earlier,
                    new RunningNumbers.Rollover(registry, entry, clock));
        }

        /**
         * The counter of an earlier repository of the alias.
         *
         * @return the counter, or {@code null} for a kind whose alias has no earlier repository
         */
        RunningNumbers.@Nullable Earlier earlier() {
            return earlier;
        }

        /**
         * The registry and the entry the definition is used within.
         *
         * @return them, or {@code null} for a definition that was not given a registry
         */
        RunningNumbers.@Nullable Rollover rollover() {
            return rollover;
        }

        /**
         * Creates the definition of a kind, checking the stages of its workflow against the kind, the schema and the
         * template (GDR-FORMS-5).
         *
         * @param kind     the kind of document
         * @param schema   the schema of the kind
         * @param workflow the workflow of the kind
         * @param template the template of the kind, {@code null} exactly when the kind declares none
         * @return {@link FormsOutcome#OK} with the definition; or the passed-on
         *         {@link de.cuioss.git.document.store.StoreOutcome#MALFORMED} for a stage that does not match, with the
         *         detail {@code stages: a numbered kind has no stages},
         *         {@code stages[<n>].part: not a split object property of the schema},
         *         {@code stages[<n>].narrative[<m>]: a fragment the template does not insert} or, for a {@code when}
         *         that can never hold, since the structure of the schema rules out the field of a condition, of every
         *         alternative of an {@code any} or of one condition of an {@code all}, so that
         *         the stage would never apply, {@code stages[<n>].when: a field the schema cannot hold} (a schema that permits
         *         further properties rules no field out), the same for the {@code when} of a deadline
         *         ({@code deadlines[<n>].when: ...}), and for a deadline with
         *         an {@code offset} whose field the schema declares neither with {@code "format": "date-time"} nor,
         *         for an offset of whole days, with {@code "format": "date"} (GDR-FORMS-6, detail
         *         {@code deadlines[<n>].offset: ...}), and for a field the schema marks with
         *         {@value FormSchema#PERSONAL} although a deadline is computed from it or it is a tag field
         *         (GDR-FORMS-21, detail {@code deadlines[<n>].field: ...} or the path of the schema file with the JSON
         *         Pointer of the tag field), naming the key path and the rule, never a value
         * @throws NullPointerException     if an argument other than {@code template} is {@code null}
         * @throws IllegalArgumentException if a template is given for a kind without one or none for a kind with one
         */
        public static FormsResult<Definition> of(Kind kind, FormSchema schema, Workflow workflow,
                @Nullable DocumentTemplate template) {
            Objects.requireNonNull(kind, "kind");
            Objects.requireNonNull(schema, "schema");
            Objects.requireNonNull(workflow, "workflow");
            if ((kind.template() == null) != (template == null)) {
                throw new IllegalArgumentException("template: given exactly when the kind declares one");
            }
            return stageMismatch(kind, schema, workflow, template).or(() -> unreachableWhen(schema, workflow))
                    .or(() -> offsetMismatch(schema, workflow))
                    .or(() -> markedField(schema, workflow))
                    .<FormsResult<Definition>>map(detail -> FormsResult.passOn(
                            StoreResult.of(StoreOutcome.MALFORMED, detail)))
                    .orElseGet(() -> FormsResult.ok(new Definition(kind, schema, workflow, template, null, null)));
        }

        private static Optional<String> stageMismatch(Kind kind, FormSchema schema, Workflow workflow,
                @Nullable DocumentTemplate template) {
            List<Stage> stages = workflow.stages();
            if (!stages.isEmpty() && kind.isNumbered()) {
                return Optional.of("stages: a numbered kind has no stages");
            }
            Set<String> inserted = template == null ? Set.of() : template.fragmentNames();
            for (int index = 0; index < stages.size(); index++) {
                Stage stage = stages.get(index);
                String path = "stages[" + index + "]";
                if (!schema.splitProperties().contains(stage.part())) {
                    return Optional.of(path + ".part: not a split object property of the schema");
                }
                for (int position = 0; position < stage.narrative().size(); position++) {
                    if (!inserted.contains(stage.narrative().get(position))) {
                        return Optional.of(path + ".narrative[" + position
                                + "]: a fragment the template does not insert");
                    }
                }
            }
            return Optional.empty();
        }

        /**
         * The first {@code when} of a stage, then of a deadline, that can never hold ({@link Condition#canHold}),
         * since it needs a field the structure of the schema rules out ({@link FormSchema#reaches}): the stage would
         * never apply and leave the gate of the finalize, and the deadline would never be due. A condition that can
         * hold through another alternative of an {@code any} is not refused.
         */
        private static Optional<String> unreachableWhen(FormSchema schema, Workflow workflow) {
            List<Stage> stages = workflow.stages();
            for (int index = 0; index < stages.size(); index++) {
                if (namesUnreachable(schema, stages.get(index).when())) {
                    return Optional.of("stages[" + index + "].when: " + UNREACHABLE);
                }
            }
            List<Deadline> deadlines = workflow.deadlines();
            for (int index = 0; index < deadlines.size(); index++) {
                if (namesUnreachable(schema, deadlines.get(index).when())) {
                    return Optional.of("deadlines[" + index + "].when: " + UNREACHABLE);
                }
            }
            return Optional.empty();
        }

        private static boolean namesUnreachable(FormSchema schema, @Nullable Condition when) {
            return when != null && !Condition.canHold(when, schema::reaches);
        }

        /**
         * The first deadline with an offset whose field the schema does not declare as a date (GDR-FORMS-6): the
         * property the name or the pointer leads to must carry {@code "format": "date-time"}, in its own schema or one
         * it reaches through references, or {@code "format": "date"} for an offset of whole days, a {@link Period}.
         */
        private static Optional<String> offsetMismatch(FormSchema schema, Workflow workflow) {
            List<Deadline> deadlines = workflow.deadlines();
            for (int index = 0; index < deadlines.size(); index++) {
                if (deadlines.get(index).rule() instanceof Deadline.FieldOffset(String field, var offset)) {
                    Set<@Nullable Object> formats = formats(schema, field);
                    if (!formats.contains("date-time") && !(formats.contains("date") && offset instanceof Period)) {
                        return Optional.of("deadlines[" + index + "].offset: the field is not declared with the "
                                + "format date-time, or with the format date for an offset of whole days");
                    }
                }
            }
            return Optional.empty();
        }

        /**
         * The first field that is marked as personal data and whose value the index holds (GDR-FORMS-21): the field a
         * deadline is computed from, then a tag field. The field of {@code met-by} may be marked: the index holds only
         * whether it is set.
         */
        private static Optional<String> markedField(FormSchema schema, Workflow workflow) {
            List<Deadline> deadlines = workflow.deadlines();
            for (int index = 0; index < deadlines.size(); index++) {
                @Nullable String field = switch (deadlines.get(index).rule()) {
                    case Deadline.DateField(String name) -> name;
                    case Deadline.FieldOffset(String name, var _) -> name;
                    case Deadline.Within _, Deadline.ReviewInterval _ -> null;
                };
                if (field != null && schema.marksField(field)) {
                    return Optional.of("deadlines[" + index + "].field: " + MARKED);
                }
            }
            return schema.markedTagField()
                    .map(location -> schema.path() + ": " + location + ": a tag field " + MARKED);
        }

        /**
         * The values of {@code format} the field of a deadline declares: in its own schema and in every schema it
         * reaches through references. Each step of a pointer is followed through {@code properties} of the schemas so
         * reached; an item of a list and a property another keyword describes declare no format here. A segment
         * that may name an item of a list ends the walk ({@link #namesProperty}).
         */
        private static Set<@Nullable Object> formats(FormSchema schema, String field) {
            List<String> path = DataField.path(field);
            List<Map<?, ?>> reached = withReferenced(schema, List.of(schema.schema()));
            for (int depth = 0; depth < path.size(); depth++) {
                String name = path.get(depth);
                // the data are a mapping, so the first segment is always a property
                if (depth > 0 && !namesProperty(reached, name)) {
                    return Set.of();
                }
                List<Map<?, ?>> below = new ArrayList<>();
                for (Map<?, ?> holding : reached) {
                    if (holding.get("properties") instanceof Map<?, ?> properties
                            && properties.get(name) instanceof Map<?, ?> property) {
                        below.add(property);
                    }
                }
                reached = withReferenced(schema, below);
            }
            Set<@Nullable Object> formats = new HashSet<>();
            reached.forEach(declaring -> formats.add(declaring.get(FORMAT)));
            return formats;
        }

        /**
         * Whether a segment of a pointer into a value names a property of an object and no item of a list, by the
         * {@code type} of the schemas applied to the value. The data say nothing here, so a segment that can be an
         * index names a property only where a type rules out a list.
         */
        private static boolean namesProperty(List<Map<?, ?>> applied, String segment) {
            return applied.stream().allMatch(schema -> permits(schema, "object"))
                    && (SchemaResources.itemIndex(segment) < 0
                    || applied.stream().anyMatch(schema -> !permits(schema, "array")));
        }

        /** Whether the {@code type} of a schema permits a type of value; a schema that declares none permits each. */
        private static boolean permits(Map<?, ?> schema, String name) {
            @Nullable Object type = schema.get("type");
            return type == null || name.equals(type) || type instanceof List<?> types && types.contains(name);
        }

        /**
         * The schemas with every schema they reach through references, also a reference of a referenced schema. Each is
         * read once, so references that lead back end.
         */
        private static List<Map<?, ?>> withReferenced(FormSchema schema, List<Map<?, ?>> schemas) {
            List<Map<?, ?>> read = new ArrayList<>(schemas);
            for (int index = 0; index < read.size(); index++) {
                for (Map<?, ?> referenced : schema.referencedSchemas(read.get(index))) {
                    if (read.stream().noneMatch(seen -> seen == referenced)) {
                        read.add(referenced);
                    }
                }
            }
            return read;
        }

        /**
         * The kind of document.
         *
         * @return the kind
         */
        public Kind kind() {
            return kind;
        }

        /**
         * The schema of the kind.
         *
         * @return the schema
         */
        public FormSchema schema() {
            return schema;
        }

        /**
         * The workflow of the kind.
         *
         * @return the workflow
         */
        public Workflow workflow() {
            return workflow;
        }

        /**
         * The template of the kind.
         *
         * @return the template, {@code null} exactly when the kind declares none
         */
        public @Nullable DocumentTemplate template() {
            return template;
        }
    }

    /**
     * The input of a transition besides its name: the caller's edits, the blob ids the caller loaded and the message.
     *
     * @param edits           the edits, each of a path in the directory of the document or entry the call names
     *                        (GDR-FORMS-22); for {@code intermediate-save} the draft's edits, for
     *                        {@code save} and {@code finalize} written as a draft before the save, together with the
     *                        state; an edit of the file of the document or entry is whole-file intent, merged onto
     *                        the tip key by key against the file the draft started from, so a concurrent change of that
     *                        file is detected only through {@code expectedBlobIds}
     * @param expectedBlobIds the full blob id the caller loaded per repository-relative path, checked by a save
     *                        (GDR-STORE-4); the zero id expects the path to be absent; empty for no check
     * @param message         the message of the draft and the save commit
     * @param reviewedCommitId the full id of the commit a reviewer saw (GDR-FORMS-19), or {@code null} for a call
     *                        that follows no review: the save then commits only onto that commit and saves no content
     *                        of the call, else the call ends {@link FormsOutcome#CHANGED_SINCE_REVIEW}; on the shared
     *                        branch of a numbered kind the tip may have moved on with the saves of other entries
     * @since 0.1
     */
    public record Change(List<GitTreeEdit> edits, Map<String, String> expectedBlobIds, String message,
    @Nullable String reviewedCommitId) {

        /**
         * Checks and copies the components.
         *
         * @param edits            the edits
         * @param expectedBlobIds  the expected blob ids
         * @param message          the message
         * @param reviewedCommitId the reviewed commit, or {@code null}; its form is checked by the call, which
         *                         returns a text that is no full commit id as the passed-on
         *                         {@link de.cuioss.git.document.store.StoreOutcome#MALFORMED}
         * @throws NullPointerException if a component other than {@code reviewedCommitId}, an edit, a path or a blob
         *                              id is {@code null}
         */
        public Change {
            edits = List.copyOf(Objects.requireNonNull(edits, "edits"));
            expectedBlobIds = Map.copyOf(Objects.requireNonNull(expectedBlobIds, "expectedBlobIds"));
            Objects.requireNonNull(message, "message");
        }

        /**
         * Creates the input of a transition that follows no review.
         *
         * @param edits           the edits
         * @param expectedBlobIds the expected blob ids
         * @param message         the message
         * @throws NullPointerException if an argument, an edit, a path or a blob id is {@code null}
         */
        public Change(List<GitTreeEdit> edits, Map<String, String> expectedBlobIds, String message) {
            this(edits, expectedBlobIds, message, null);
        }

        /**
         * The same input for a transition that follows a review (GDR-FORMS-19).
         *
         * @param commitId the full id of the commit the reviewer saw, 40 hexadecimal digits in lower case
         * @return the input with the reviewed commit
         * @throws NullPointerException if {@code commitId} is {@code null}
         */
        public Change reviewed(String commitId) {
            return new Change(edits, expectedBlobIds, message, Objects.requireNonNull(commitId, "commitId"));
        }

        /**
         * Creates the input of a transition without expected blob ids.
         *
         * @param edits   the edits
         * @param message the message
         * @return the input
         * @throws NullPointerException if an argument or an edit is {@code null}
         */
        public static Change of(List<GitTreeEdit> edits, String message) {
            return new Change(edits, Map.of(), message);
        }
    }

    /**
     * The result of a transition (GDR-GEN-3), which carries its findings as data.
     * <p>
     * A result has the shape GDR-GEN-3 prescribes, an {@linkplain #outcome() outcome} and a {@linkplain #detail()
     * detail} for every non-success, plus the data of its variant, as {@link de.cuioss.git.document.store.SaveResult}
     * and {@link ValidationResult} do: a non-success that names its violations, its missing fields or its conflicting
     * paths would break the invariant of a {@link FormsResult} without value. A caller reads the findings from the
     * variant and never parses a detail.
     *
     * @since 0.1
     */
    public sealed interface Result
            permits Result.Performed, Result.Refused, Result.Conflicting, Result.NotPerformed {

        /**
         * The outcome of the transition.
         *
         * @return {@link FormsOutcome#OK} for {@link Performed}, the outcome of the findings for {@link Refused}, the
         *         passed-on {@link GitOutcome#CONFLICT} for {@link Conflicting}, the recorded outcome for
         *         {@link NotPerformed}
         */
        FormsResult.Outcome outcome();

        /**
         * The detail of a non-success.
         *
         * @return the detail, present exactly when the transition was not performed
         */
        Optional<String> detail();

        /**
         * Converts the result into the plain GDR-GEN-3 shape.
         *
         * @return {@link FormsOutcome#OK} with the commit id for {@link Performed}; otherwise the outcome and the
         *         detail, without the findings
         */
        default FormsResult<String> toResult() {
            if (this instanceof Performed performed) {
                return FormsResult.ok(performed.commitId());
            }
            return new FormsResult<>(outcome(), null, detail().orElseThrow());
        }

        /**
         * A performed transition.
         *
         * @param commitId the full id of the commit the transition wrote: the draft commit of an
         *                 {@code intermediate-save}, the save commit of a {@code save} (or the unchanged tip, when
         *                 the transition changed nothing), the version commit of a {@code finalize}
         * @param key      the key of the document or entry after the transition: the key of the call, or, after the
         *                 first save of a new entry of a numbered kind whose key was the ULID of its draft, the key of
         *                 its running number (GDR-FORMS-9), under which the entry is found from then on
         * @param version  the {@link Version} a {@code finalize} created; {@code null} otherwise
         * @since 0.1
         */
        record Performed(String commitId, DocumentKey key, @Nullable Version version) implements Result {

            /**
             * Checks the commit id and the key.
             *
             * @param commitId the commit id
             * @param key      the key
             * @param version  the version, or {@code null}
             * @throws NullPointerException if {@code commitId} or {@code key} is {@code null}
             */
            public Performed {
                Objects.requireNonNull(commitId, "commitId");
                Objects.requireNonNull(key, "key");
            }

            /**
             * The outcome of a performed transition.
             *
             * @return {@link FormsOutcome#OK}
             */
            @Override
            public FormsResult.Outcome outcome() {
                return FormsOutcome.OK;
            }

            /**
             * A success carries no detail.
             *
             * @return an empty detail
             */
            @Override
            public Optional<String> detail() {
                return Optional.empty();
            }
        }

        /**
         * A transition refused by its validation (GDR-FORMS-2): nothing was saved.
         *
         * @param findings the findings, {@link ValidationResult.Invalid} or
         *                 {@link ValidationResult.MandatoryFieldsMissing}
         * @since 0.1
         */
        record Refused(ValidationResult findings) implements Result {

            /**
             * Checks the findings.
             *
             * @param findings the findings
             * @throws NullPointerException     if {@code findings} is {@code null}
             * @throws IllegalArgumentException if {@code findings} is {@link ValidationResult.Valid}
             */
            public Refused {
                Objects.requireNonNull(findings, "findings");
                if (findings instanceof ValidationResult.Valid) {
                    throw new IllegalArgumentException("findings: a valid result refuses nothing");
                }
            }

            /**
             * The outcome of the findings.
             *
             * @return {@link FormsOutcome#INVALID} or {@link FormsOutcome#MANDATORY_FIELDS_MISSING}
             */
            @Override
            public FormsResult.Outcome outcome() {
                return findings.outcome();
            }

            /**
             * The detail of the findings, naming their number only.
             *
             * @return the detail
             */
            @Override
            public Optional<String> detail() {
                return findings.detail();
            }
        }

        /**
         * A save that conflicts on at least one path (GDR-STORE-4, GDR-STORE-5), or a transition whose draft write
         * overtook a change it had not read, at those paths (GDR-FORMS-5): an autosave of the author, or, where there
         * was no draft yet, a commit that moved the branch the new draft started from. Nothing was saved. In the second
         * case the draft is restored, best effort, to what it held right before the write. A restore that fails leaves
         * the draft as it is, the write of the transition included, and so does one that is skipped because the person
         * directory now answers another pseudonym for the caller. A restore skipped for any other reason writes
         * nothing and leaves the draft as later writes left it: a later draft write of the author changed every path
         * the transition wrote, the draft no longer exists, or it was written again from a commit that does not have
         * the transition's draft commit in its history. A path a later draft write changed is left as that write left
         * it also when the other paths are restored. Either way, read the draft before performing again.
         *
         * @param paths the conflicting paths, repository-relative, sorted and distinct; never empty
         * @since 0.1
         */
        record Conflicting(List<String> paths) implements Result {

            /**
             * Sorts and copies the paths.
             *
             * @param paths the conflicting paths
             * @throws NullPointerException     if {@code paths} or one of its elements is {@code null}
             * @throws IllegalArgumentException if {@code paths} is empty
             */
            public Conflicting {
                paths = List.copyOf(new TreeSet<>(Objects.requireNonNull(paths, "paths")));
                if (paths.isEmpty()) {
                    throw new IllegalArgumentException("paths: a conflict names at least one path");
                }
            }

            /**
             * The outcome of a conflicting save.
             *
             * @return the passed-on {@link GitOutcome#CONFLICT}
             */
            @Override
            public FormsResult.Outcome outcome() {
                return new FormsResult.PassedOn(new StoreResult.PassedOn(GitOutcome.CONFLICT));
            }

            /**
             * The detail of the conflict, naming the number of conflicting paths only.
             *
             * @return {@code "N conflicting paths"}
             */
            @Override
            public Optional<String> detail() {
                return Optional.of(paths.size() + " conflicting paths");
            }
        }

        /**
         * Every other transition that was not performed.
         *
         * @param outcome      the outcome, never {@link FormsOutcome#OK}
         * @param reason       the detail, not blank and free of anything GDR-NFR-3 forbids
         * @param allocatedKey the key of the running number the save of this call allocated (GDR-FORMS-9), when that
         *                     save succeeded and its finalize failed or created no version of the saved state
         *                     ({@link FormsOutcome#SAVED_NOT_FINALIZED}): the caller performs the transition again
         *                     under this key, which resumes the finalize and allocates no second number; {@code null}
         *                     for every other result
         * @since 0.1
         */
        record NotPerformed(FormsResult.Outcome outcome, String reason, @Nullable DocumentKey allocatedKey)
                implements Result {

            /**
             * Checks the outcome and the reason.
             *
             * @param outcome      the outcome
             * @param reason       the detail
             * @param allocatedKey the key of the running number the save of this call allocated, or {@code null}
             * @throws NullPointerException     if {@code outcome} or {@code reason} is {@code null}
             * @throws IllegalArgumentException if {@code outcome} is {@link FormsOutcome#OK} or {@code reason} is blank
             */
            public NotPerformed {
                Objects.requireNonNull(outcome, "outcome");
                Objects.requireNonNull(reason, "reason");
                if (outcome == FormsOutcome.OK) {
                    throw new IllegalArgumentException("a transition that was not performed is no OK");
                }
                if (reason.isBlank()) {
                    throw new IllegalArgumentException("a transition that was not performed needs a detail");
                }
            }

            /**
             * Creates a transition that was not performed and allocated no running number.
             *
             * @param outcome the outcome
             * @param reason  the detail
             * @throws NullPointerException     if an argument is {@code null}
             * @throws IllegalArgumentException if {@code outcome} is {@link FormsOutcome#OK} or {@code reason} is blank
             */
            public NotPerformed(FormsResult.Outcome outcome, String reason) {
                this(outcome, reason, null);
            }

            /**
             * The detail of the non-success.
             *
             * @return the reason
             */
            @Override
            public Optional<String> detail() {
                return Optional.of(reason);
            }
        }
    }
}
