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
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Predicate;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.forms.CloneReader.ReadFailure;
import de.cuioss.git.document.forms.DocumentTransitions.Change;
import de.cuioss.git.document.forms.DocumentTransitions.Result;
import de.cuioss.git.document.store.Attestation;
import de.cuioss.git.document.store.Caller;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.PersonDirectory;
import de.cuioss.git.document.store.SaveReceipt;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.StoreWriter;
import de.cuioss.git.document.store.Ulid;
import de.cuioss.tools.logging.CuiLogger;
import org.eclipse.jgit.lib.Repository;
import org.jspecify.annotations.Nullable;

/**
 * The run of one transition of {@link DocumentTransitions}: the collection check of the key, the resolution of the
 * pseudonym, the freeze and syntax check of the attestation ({@link TransitionCall#freeze}), the current state, the
 * lookup of the transition in that state, the resumption of a finalize transition whose finalize did not complete (a
 * transition on {@code finalize} of that id whose {@code to} is the current state, checked after a fetch of the
 * writer, so the clone mirrors the remote's versions, and only when its state was entered from the transition's
 * {@code from} by a commit that names the transition, {@link TransitionContext#enteredThrough}, and no version holds
 * that commit, {@link TransitionContext#finalizeComplete}), the calls of the {@link AccessCheck} for the rights the
 * workflow declares ({@link AccessGate}: the right of the transition, and the right of the transition {@code save} of
 * the current state when the call changes the content by its edits or by changed content of the caller's draft), the
 * rules of {@link TransitionGuards} on the clone (a frozen state, a reviewed revision, the conditions of the review),
 * before the verifier, the one call of the {@link IdentityVerifier} for a transition that requires verification, before
 * anything is written and outside every lock of the store, for a resumed finalize before the fetch and never a second
 * time, and the mechanism through {@link TransitionSave}, which checks the saved tip of a resumed finalize as a
 * finalize checks its data, {@code required} included, before it finalizes it. It runs a {@code complete} or {@code
 * reopen} of a stage the same way ({@link #operate}): the current state, the lookup of the stage, the rights of the
 * operation and of the transition {@code save} of the state, the one call of the verifier when the stage requires it
 * for the operation, and the save of the self-loop of the current state. {@link #possible} answers what a caller may do
 * in the current state without doing it. Every result of a transition or stage operation is logged as {@code
 * GIT_FORMS-2} or {@code GIT_FORMS-3} with the mechanism and the commit id or the name of the outcome only, under the
 * logger of {@link DocumentTransitions}.
 */
final class TransitionRunner {

    private static final CuiLogger LOGGER = new CuiLogger(DocumentTransitions.class);

    /** The mechanism named in the log when no transition was found. */
    private static final String NO_MECHANISM = "none";

    private final StoreWriter writer;
    private final TransitionContext context;
    private final TransitionSave save;
    private final @Nullable IdentityVerifier verifier;
    private final AccessGate gate;

    /**
     * Creates the run of the transitions of a kind.
     *
     * @param writer     the write path of the repository of the kind
     * @param repository the bare clone of the writer, read for the current state and the draft
     * @param definition the kind, its schema, its workflow and its template
     * @param links      the resolution of the targets of the link fields
     * @param persons    the person directory that decides about a newly entered person field (GDR-FORMS-13)
     * @param verifier   the verification of the identity of the user, {@code null} only when no transition of the
     *                   workflow requires it
     * @param access     the check of the rights the workflow declares, {@code null} only when it declares none
     * @throws IllegalArgumentException if the layout of the kind cannot be created ({@link DocumentLayout})
     */
    TransitionRunner(StoreWriter writer, Repository repository, DocumentDefinition definition, LinkTargets links,
            PersonDirectory persons, @Nullable IdentityVerifier verifier, @Nullable AccessCheck access) {
        this.writer = writer;
        this.context = new TransitionContext(repository, definition, links, persons);
        this.save = new TransitionSave(writer, context);
        this.verifier = verifier;
        this.gate = new AccessGate(access);
    }

    /**
     * Performs a transition of the workflow on a document or entry, see {@link DocumentTransitions#perform}. The
     * pseudonym of the caller is resolved once through {@link StoreWriter#pseudonym(Caller)}, after the collection
     * check and before anything is read or written; a non-success is the transition's result, passed on. Right after
     * it the attestation is frozen and its syntax checked ({@link TransitionCall#freeze}), before the verifier is
     * called and before any draft is written: a malformed attestation ends the transition with the passed-on
     * {@link de.cuioss.git.document.store.StoreOutcome#MALFORMED}, and the verifier is not called. Whether the
     * attestation carries every key of {@code commit.required-trailers} is checked by the store on the save, since the
     * writer exposes no configuration. An edit outside the directory of the document or entry ends the transition next
     * ({@link OwnFiles}), before anything is read, and then a key of a numbered kind that names no entry
     * ({@link TransitionGuards#unknownEntry}, GDR-FORMS-9), before anything is written.
     *
     * @param caller      the caller
     * @param attestation what the caller attests about themselves
     * @param key         the document or entry
     * @param transition  the id of the transition
     * @param change      the edits, the expected blob ids and the message of the call
     * @param receipt     the receipt of the call, passed to the save and the finalize of the mechanism
     * @return the result of the transition, logged
     * @throws IllegalArgumentException if the key is not of the collection of the kind
     */
    Result perform(Caller caller, Attestation attestation, DocumentKey key, String transition, Change change,
            SaveReceipt receipt) {
        context.requireCollection(key);
        StoreResult<String> resolved = writer.pseudonym(caller);
        if (!resolved.isOk()) {
            return report(NO_MECHANISM, TransitionOutcomes.passOn(resolved));
        }
        String pseudonym = Objects.requireNonNull(resolved.value());
        StoreResult<Attestation> frozen = TransitionCall.freeze(attestation);
        if (!frozen.isOk()) {
            return report(NO_MECHANISM, TransitionOutcomes.passOn(frozen));
        }
        Optional<TransitionGuards.Refused> foreign = context.foreignEdits(change.edits(), key);
        if (foreign.isPresent()) {
            return report(NO_MECHANISM, TransitionOutcomes.notPerformed(foreign.get().result()));
        }
        @Nullable Result unknown = unknownEntry(key);
        if (unknown != null) {
            return report(NO_MECHANISM, unknown);
        }
        // every write of the transition expects the pseudonym resolved here, so a binding published meanwhile ends it
        var invocation = new Invocation(caller.expecting(pseudonym), pseudonym, attestation,
                Objects.requireNonNull(frozen.value()), key);
        String documentPath = context.documentPath(key);
        FormsResult<String> current;
        try {
            current = context.currentState(key, documentPath);
        } catch (ReadFailure e) {
            return report(NO_MECHANISM, TransitionOutcomes.readFailed(e));
        }
        if (!current.isOk()) {
            return report(NO_MECHANISM, TransitionOutcomes.notPerformed(current));
        }
        String state = Objects.requireNonNull(current.value());
        FormsResult<Transition> found = context.transition(transition, state);
        Resolution resolution = found.isOk()
                ? admit(invocation, Objects.requireNonNull(found.value()), change)
                : resume(invocation, transition, state, change, found);
        return switch (resolution) {
            case Ended(String mechanism, Result ended) -> report(mechanism, ended);
            case Allowed allowed -> run(invocation, change, documentPath, allowed, receipt);
        };
    }

    /**
     * The branches a call for a key reads and writes: {@code main} and the working or collection branch of the key.
     * A fetch for them ends at a fault of one of them and at none of another branch (GDR-STORE-26).
     *
     * @param key the key of the call
     * @return whether a branch, by its full name, is one of the two
     */
    static Predicate<String> branchesOf(DocumentKey key) {
        String target = StoreReferences.target(key);
        return branch -> StoreReferences.MAIN.equals(branch) || target.equals(branch);
    }

    /**
     * Refuses a key of a numbered kind that names no entry (GDR-FORMS-9) before anything is written. The clone may be
     * behind the remote, where another instance saved the entry, so a key the clone does not know is looked up once
     * more after a fetch; the step of the save asks again on every attempt.
     *
     * @param key the key of the call
     * @return the result of a call that is not performed, or {@code null} for a key that names an entry, the ULID of
     *         a draft or a per-document kind
     */
    private @Nullable Result unknownEntry(DocumentKey key) {
        try {
            if (context.unknownEntry(key).isEmpty()) {
                return null;
            }
            StoreResult<List<String>> fetched = writer.fetchFor(branchesOf(key));
            if (!fetched.isOk()) {
                return TransitionOutcomes.passOn(fetched);
            }
            return context.unknownEntry(key)
                    .map(refused -> TransitionOutcomes.notPerformed(refused.<String>result())).orElse(null);
        } catch (ReadFailure e) {
            return TransitionOutcomes.readFailed(e);
        }
    }

    /**
     * Runs a {@code complete} or {@code reopen} of a stage (GDR-FORMS-5), see {@link DocumentTransitions#complete} and
     * {@link DocumentTransitions#reopen}: the current state, the lookup of the stage, a stage the workflow does not have
     * refused as {@link FormsOutcome#TRANSITION_REFUSED}, a state the workflow does not declare refused as the
     * passed-on {@link de.cuioss.git.document.store.StoreOutcome#MALFORMED}
     * ({@link TransitionGuards#notDeclared}), a frozen state refused as {@link FormsOutcome#DOCUMENT_FROZEN}, the rights of the operation and, for a call that changes the content, of
     * the transition {@code save} of the current state ({@link AccessGate}), a draft that changes a file outside the directory of the document
     * ({@link OwnFiles}), the one call of the verifier when the stage declares
     * {@code step-up} for the operation, before anything is written, then the save of the self-loop of the
     * current state on {@code save} named after the operation, whose step writes the part of the stage. The pseudonym
     * of the caller is resolved once, and the attestation frozen and checked and the edits of the call checked right
     * after it, before the verifier, as for {@link #perform}. Logged with the mechanism {@code save}.
     *
     * @param caller      the caller
     * @param attestation what the caller attests about themselves
     * @param key         the document
     * @param stageName   the name of the stage
     * @param change      the edits of other files, the expected blob ids and the message of the call
     * @param operation   {@code complete} or {@code reopen}
     * @param receipt     the receipt of the call, passed to the save of the operation
     * @return the result of the operation, logged
     * @throws IllegalArgumentException if the key is not of the collection of the kind
     */
    Result operate(Caller caller, Attestation attestation, DocumentKey key, String stageName, Change change,
            TransitionCall.Operation operation, SaveReceipt receipt) {
        context.requireCollection(key);
        StoreResult<String> resolved = writer.pseudonym(caller);
        if (!resolved.isOk()) {
            return report(NO_MECHANISM, TransitionOutcomes.passOn(resolved));
        }
        String pseudonym = Objects.requireNonNull(resolved.value());
        StoreResult<Attestation> frozen = TransitionCall.freeze(attestation);
        if (!frozen.isOk()) {
            return report(NO_MECHANISM, TransitionOutcomes.passOn(frozen));
        }
        Optional<TransitionGuards.Refused> foreign = context.foreignEdits(change.edits(), key);
        if (foreign.isPresent()) {
            return report(NO_MECHANISM, TransitionOutcomes.notPerformed(foreign.get().result()));
        }
        String documentPath = context.documentPath(key);
        FormsResult<String> current;
        try {
            current = context.currentState(key, documentPath);
        } catch (ReadFailure e) {
            return report(NO_MECHANISM, TransitionOutcomes.readFailed(e));
        }
        if (!current.isOk()) {
            return report(NO_MECHANISM, TransitionOutcomes.notPerformed(current));
        }
        Optional<Stage> found = context.stage(stageName);
        if (found.isEmpty()) {
            return report(NO_MECHANISM, TransitionOutcomes.stageNotInWorkflow());
        }
        Stage stage = found.get();
        String state = Objects.requireNonNull(current.value());
        Stage.Requirements required = operation.requirements(stage);
        boolean verify = required.stepUp();
        var selfLoop = new Transition(operation.label(), state, state, Mechanism.SAVE, verify, required.right());
        String mechanism = Mechanism.SAVE.fileName();
        Optional<TransitionGuards.Refused> barred = context.guards().notWritableIn(state)
                .or(() -> context.guards().finalizedBeforeReopening(state))
                .or(() -> context.guards().reviewedForm(change, selfLoop));
        if (barred.isPresent()) {
            return report(mechanism, TransitionOutcomes.notPerformed(barred.get().result()));
        }
        FormsResult<ContentRight> needed = contentRight(pseudonym, key, change, selfLoop);
        if (!needed.isOk()) {
            return report(mechanism, TransitionOutcomes.notPerformed(needed));
        }
        ContentRight content = Objects.requireNonNull(needed.value());
        Optional<FormsResult<Boolean>> denied = gate.refusal(pseudonym, key, required.right(), content.asked());
        if (denied.isPresent()) {
            return report(mechanism, TransitionOutcomes.notPerformed(denied.get()));
        }
        try {
            barred = context.foreignDraft(pseudonym, key);
        } catch (ReadFailure e) {
            return report(mechanism, TransitionOutcomes.readFailed(e));
        }
        if (barred.isPresent()) {
            return report(mechanism, TransitionOutcomes.notPerformed(barred.get().result()));
        }
        if (verify) {
            @Nullable Result refusal = verify(new VerificationRequest(attestation, pseudonym, key, selfLoop,
                    stage.name()));
            if (refusal != null) {
                return report(mechanism, refusal);
            }
        }
        var call = new TransitionCall(caller.expecting(pseudonym), pseudonym, Objects.requireNonNull(frozen.value()),
                verify, key, selfLoop, change, documentPath, new TransitionCall.StageOperation(operation, stage),
                Instant.now(), content.unchecked(), Ulid.next());
        return report(mechanism, save.perform(call, receipt));
    }

    /**
     * Answers what a caller may do with a document or entry in its current state, see
     * {@link DocumentTransitions#possible}: the pseudonym of the caller, the current state, the transitions the engine
     * offers a document in that state ({@link DocumentUnits#offered}), then one call of the {@link AccessCheck} per
     * distinct right, in the order of the unit. A check that could not decide makes the transitions of that right
     * unknown and ends nothing. For a state the workflow does not declare nothing is offered and no right is asked:
     * no transition, and no change of the content. Nothing is written, fetched or logged.
     *
     * @param caller the caller
     * @param key    the document or entry
     * @return the transitions of the current state and whether the caller may change the content, or the non-success
     * @throws IllegalArgumentException if the key is not of the collection of the kind
     */
    FormsResult<PossibleTransitions> possible(Caller caller, DocumentKey key) {
        context.requireCollection(key);
        StoreResult<String> resolved = writer.pseudonym(caller);
        if (!resolved.isOk()) {
            return FormsResult.passOn(resolved);
        }
        String pseudonym = Objects.requireNonNull(resolved.value());
        FormsResult<String> current;
        try {
            current = context.currentState(key, context.documentPath(key));
        } catch (ReadFailure e) {
            Result failed = TransitionOutcomes.readFailed(e);
            return new FormsResult<>(failed.outcome(), null, failed.detail().orElseThrow());
        }
        if (!current.isOk()) {
            return new FormsResult<>(current.outcome(), null, current.detail());
        }
        String state = Objects.requireNonNull(current.value());
        if (context.guards().notDeclared(state).isPresent()) {
            // no rule of the workflow can be read for the state: nothing is offered, and no right is asked
            return FormsResult.ok(new PossibleTransitions(state, PossibleTransitions.Granted.NO, false, List.of()));
        }
        Map<String, AccessResult> decided = new HashMap<>();
        List<PossibleTransitions.Entry> entries = new ArrayList<>();
        for (Transition transition : context.transitionsFrom(state)) {
            FormsResult<PossibleTransitions.@Nullable Reason> refusing = refusing(decided, transition, pseudonym,
                    key);
            if (!refusing.isOk()) {
                return new FormsResult<>(refusing.outcome(), null, refusing.detail());
            }
            entries.add(PossibleTransitions.Entry.of(transition, refusing.value()));
        }
        boolean frozen = context.guards().frozenIn(state).isPresent();
        Optional<String> saving = context.saveOf(state).map(Transition::id);
        PossibleTransitions.Granted editable = frozen ? PossibleTransitions.Granted.NO
                : entries.stream().filter(entry -> saving.filter(entry.id()::equals).isPresent()).findFirst()
                .map(PossibleTransitions.Entry::granted).orElse(PossibleTransitions.Granted.NO);
        return FormsResult.ok(new PossibleTransitions(state, editable, frozen, entries));
    }

    /**
     * Reads the revision of a document or entry on the tip of the clone, see {@link DocumentTransitions#revision}.
     *
     * @param key the document or entry
     * @return the revision and the commit it was read from, or the non-success
     * @throws IllegalArgumentException if the key is not of the collection of the kind
     */
    FormsResult<DocumentRevision> revision(DocumentKey key) {
        context.requireCollection(key);
        try {
            @Nullable String tip = context.tipOf(key);
            Optional<String> revision = tip == null ? Optional.empty() : context.guards().revisionAt(key, tip);
            return revision.map(held -> FormsResult.ok(new DocumentRevision(held, Objects.requireNonNull(tip))))
                    .orElseGet(() -> new FormsResult<>(new FormsResult.PassedOn(
                            new StoreResult.PassedOn(GitOutcome.NOT_FOUND)), null, TransitionGuards.NOT_ON_TIP));
        } catch (ReadFailure e) {
            return TransitionGuards.readFailed(e).result();
        }
    }

    /**
     * Reads the verdicts on a document or entry on the tip of the clone, see {@link DocumentTransitions#reviews}.
     *
     * @param key the document or entry
     * @return the records, or the non-success
     * @throws IllegalArgumentException if the key is not of the collection of the kind
     */
    FormsResult<List<ReviewRecord>> reviews(DocumentKey key) {
        FormsResult<DocumentRevision> held = revision(key);
        if (!held.isOk()) {
            return new FormsResult<>(held.outcome(), null, held.detail());
        }
        try {
            return context.guards().records(key, Objects.requireNonNull(held.value()).commitId());
        } catch (ReadFailure e) {
            return TransitionGuards.readFailed(e).result();
        }
    }

    /**
     * Why a caller may not perform a transition, as the call itself finds it first: the decision of the access check
     * about its right, asked once per distinct right of a query, then the conditions of the review
     * (GDR-FORMS-20), read on the tip of the clone.
     *
     * @return {@link FormsOutcome#OK} with the reason, or with {@code null} for a transition the caller may perform;
     *         the passed-on {@link GitOutcome#FAILED} of a check that returned no result, or the read failure of the
     *         clone
     */
    private FormsResult<PossibleTransitions.@Nullable Reason> refusing(Map<String, AccessResult> decided,
            Transition transition, String pseudonym, DocumentKey key) {
        @Nullable String right = transition.right();
        @Nullable AccessResult decision = right == null ? AccessResult.GRANTED : decided.get(right);
        if (decision == null) {
            FormsResult<AccessResult> asked = gate.decision(pseudonym, key, right);
            if (!asked.isOk()) {
                return new FormsResult<>(asked.outcome(), null, asked.detail());
            }
            decision = Objects.requireNonNull(asked.value());
            decided.put(Objects.requireNonNull(right), decision);
        }
        if (decision == AccessResult.DENIED) {
            return new FormsResult<>(FormsOutcome.OK, PossibleTransitions.Reason.RIGHT_DENIED, null);
        }
        if (decision == AccessResult.UNAVAILABLE) {
            return new FormsResult<>(FormsOutcome.OK, PossibleTransitions.Reason.CHECK_UNDECIDED, null);
        }
        try {
            FormsResult<Optional<ReviewUnit.Refusal>> reviewed = context.guards().reviewed(transition, pseudonym, key,
                    context.tipOf(key));
            return reviewed.isOk()
                    ? new FormsResult<>(FormsOutcome.OK, Objects.requireNonNull(reviewed.value())
                    .map(ReviewUnit.Refusal::reason).orElse(null), null)
                    : new FormsResult<>(reviewed.outcome(), null, reviewed.detail());
        } catch (ReadFailure e) {
            return TransitionGuards.readFailed(e).result();
        }
    }

    /**
     * The right a call needs for the content it changes (GDR-FORMS-5): the right of the transition {@code save} of
     * the current state ({@link DocumentUnits#save}), when the call is another transition or a stage operation and
     * changes the content of the document, by its edits or by changed content its save takes from the caller's draft,
     * whoever wrote it there ({@link TransitionContext#draftHoldsContent}). A state that offers no such transition
     * takes no changed content. A call that saves no changed content needs no further right; its save then refuses an
     * attempt that writes changed content after all, as a draft written since this check would
     * ({@link TransitionGuards#attempt}). The transition {@code save} itself, and a call whose own right is the right
     * of that transition, are covered by their own right.
     *
     * @param pseudonym the pseudonym of the caller
     * @param key       the document or entry
     * @param change    the edits of the call
     * @param operation the transition, or the self-loop of a stage operation, whose {@code from} is the current state
     * @return {@link FormsOutcome#OK} with the right to ask and whether the content was left unchecked;
     *         {@link FormsOutcome#TRANSITION_REFUSED} with {@value DocumentTransitions#NO_SAVE} for changed content
     *         in a state without the transition; the passed-on outcome of a draft that cannot be named, or the
     *         passed-on {@link GitOutcome#FAILED} of a clone that cannot be read
     */
    private FormsResult<ContentRight> contentRight(String pseudonym, DocumentKey key, Change change,
            Transition operation) {
        Optional<Transition> saveAct = context.saveOf(operation.from());
        boolean covered = saveAct.filter(saving -> covers(saving, operation)).isPresent();
        if (covered) {
            return FormsResult.ok(new ContentRight(null, false));
        }
        FormsResult<ContentRight> needed = saveAct
                .map(saving -> FormsResult.ok(new ContentRight(saving.right(), false)))
                .orElseGet(() -> FormsResult.of(FormsOutcome.TRANSITION_REFUSED, DocumentTransitions.NO_SAVE));
        if (!change.edits().isEmpty()) {
            return needed;
        }
        if (operation.mechanism() == Mechanism.INTERMEDIATE_SAVE) {
            // without edits a draft write writes nothing
            return FormsResult.ok(new ContentRight(null, false));
        }
        FormsResult<Boolean> drafted;
        try {
            drafted = context.draftHoldsContent(pseudonym, key);
        } catch (ReadFailure e) {
            return TransitionGuards.readFailed(e).result();
        }
        if (!drafted.isOk()) {
            return new FormsResult<>(drafted.outcome(), null, drafted.detail());
        }
        return Boolean.TRUE.equals(drafted.value()) ? needed : FormsResult.ok(new ContentRight(null, true));
    }

    /**
     * Whether the right of an operation covers the content its call saves: the operation is the transition
     * {@code save} itself, that transition declares no right, or it declares the right of the operation.
     *
     * @param saving    the transition {@code save} of the current state
     * @param operation the transition or the self-loop of a stage operation of the call
     * @return whether no further right is to ask
     */
    private static boolean covers(Transition saving, Transition operation) {
        String right = saving.right();
        return saving.equals(operation) || right == null || right.equals(operation.right());
    }

    /**
     * The right a call needs for the content it changes.
     *
     * @param asked     the right to ask, or {@code null} when the call is covered by its own right or saves no changed
     *                  content
     * @param unchecked whether the call was found to save no changed content although its own right does not cover
     *                  any, so its save must write none
     */
    private record ContentRight(@Nullable String asked, boolean unchecked) {
    }

    /**
     * Admits a transition found in the current state: the form of what it names as reviewed (GDR-FORMS-19), the refusal
     * of changed content in a state without the transition {@code save}, its own right, then the right of that
     * transition when the call saves changed content, then, on the clone and before the verifier, the files the draft
     * of the caller changes (GDR-FORMS-22), the reviewed revision and, when the clone holds what the call names, the
     * conditions of the review (GDR-FORMS-20). The save checks them again on every attempt.
     *
     * @param invocation the caller, its pseudonym and the key of the call
     * @param found      the transition
     * @param change     the edits of the call and what it names as reviewed
     * @return {@link Allowed} with the transition, or {@link Ended} with the refusal, logged with the mechanism of the
     *         transition
     */
    private Resolution admit(Invocation invocation, Transition found, Change change) {
        String mechanism = found.mechanism().fileName();
        Optional<TransitionGuards.Refused> malformed = context.guards().reviewedForm(change, found);
        if (malformed.isPresent()) {
            return new Ended(mechanism, TransitionOutcomes.notPerformed(malformed.get().result()));
        }
        String pseudonym = invocation.pseudonym();
        DocumentKey key = invocation.key();
        FormsResult<ContentRight> needed = contentRight(pseudonym, key, change, found);
        if (!needed.isOk()) {
            return new Ended(mechanism, TransitionOutcomes.notPerformed(needed));
        }
        ContentRight content = Objects.requireNonNull(needed.value());
        Optional<FormsResult<Boolean>> denied = gate.refusal(pseudonym, key, found.right(), content.asked());
        if (denied.isPresent()) {
            return new Ended(mechanism, TransitionOutcomes.notPerformed(denied.get()));
        }
        Optional<TransitionGuards.Refused> barred;
        try {
            barred = context.foreignDraft(pseudonym, key)
                    .or(() -> context.guards().movedOn(key, change, context.tipOf(key)));
            if (barred.isEmpty() && unreviewed(found, pseudonym, key, change).isPresent()) {
                StoreResult<List<String>> fetched = writer.fetchFor(branchesOf(key));
                if (!fetched.isOk()) {
                    return new Ended(mechanism, TransitionOutcomes.passOn(fetched));
                }
                barred = leftMeanwhile(found, key)
                        .or(() -> context.guards().movedOn(key, change, context.tipOf(key)))
                        .or(() -> unreviewed(found, pseudonym, key, change));
            }
        } catch (ReadFailure e) {
            return new Ended(mechanism, TransitionOutcomes.readFailed(e));
        }
        return barred.<Resolution>map(refused -> new Ended(mechanism,
                TransitionOutcomes.notPerformed(refused.result())))
                .orElseGet(() -> new Allowed(found, null, false, content.unchecked()));
    }

    /**
     * Why the conditions of the review refuse a transition on the clone. The clone may be behind a verdict another
     * instance recorded, which changes no revision, so {@link #admit} asks once more after a fetch before it refuses.
     */
    private Optional<TransitionGuards.Refused> unreviewed(Transition found, String pseudonym, DocumentKey key,
            Change change) {
        @Nullable String tip = context.tipOf(key);
        return context.guards().decides(key, change, tip)
                ? context.guards().unreviewed(found, pseudonym, key, tip) : Optional.empty();
    }

    /** The refusal of a transition whose state the fetched document has left. */
    private Optional<TransitionGuards.Refused> leftMeanwhile(Transition found, DocumentKey key) {
        FormsResult<String> current = context.currentState(key, context.documentPath(key));
        if (!current.isOk()) {
            return Optional.of(new TransitionGuards.Refused(current.outcome(),
                    Objects.requireNonNull(current.detail())));
        }
        return found.from().equals(current.value()) ? Optional.empty()
                : Optional.of(new TransitionGuards.Refused(FormsOutcome.TRANSITION_REFUSED,
                DocumentTransitions.NOT_IN_CURRENT_STATE));
    }

    /**
     * Who performs a transition on what, before the transition is known.
     *
     * @param caller      the caller
     * @param pseudonym   the pseudonym of the caller, resolved once through {@link StoreWriter#pseudonym(Caller)}
     * @param attestation what the caller attests about themselves, as the caller passed it, for the verifier
     * @param frozen      the attestation frozen through {@link TransitionCall#freeze}, for the commits
     * @param key         the document or entry
     */
    private record Invocation(Caller caller, String pseudonym, Attestation attestation, Attestation frozen,
    DocumentKey key) {
    }

    /** How the lookup of a transition in the current state ended: a transition to run, or a result that ends it. */
    private sealed interface Resolution permits Allowed, Ended {
    }

    /**
     * A transition to run.
     *
     * @param transition the transition
     * @param unfinalized the commit id of the saved tip without a version a resumed finalize transition finalizes,
     *                    {@code null} for a transition found in the current state
     * @param verified    whether the identity verification of the transition already ran and verified the user, as it
     *                    does for a resumed finalize before the fetch
     * @param contentUnchecked whether the call was found to save no changed content, see
     *                    {@link TransitionCall#contentUnchecked()}
     */
    private record Allowed(Transition transition, @Nullable String unfinalized, boolean verified,
    boolean contentUnchecked) implements Resolution {
    }

    /**
     * A result that ends the transition before its mechanism runs.
     *
     * @param mechanism the mechanism named in the log: {@code none}, or that of a transition whose access check
     *                  or whose identity verification, as that of a resumed finalize, ended it
     * @param result    the result
     */
    private record Ended(String mechanism, Result result) implements Resolution {

        Ended(Result result) {
            this(NO_MECHANISM, result);
        }
    }

    /**
     * Looks up the resumption of a finalize transition whose finalize did not complete, for a transition not found in
     * the current state: the resumable finalize transition, then its right, which a resumed finalize needs as the
     * finalize did (no right for content is asked, since a resumed finalize takes no edits), then the files the
     * draft of the caller changes ({@link OwnFiles}), then its identity verification when it requires one,
     * before the fetch and before anything is written, then a fetch of the writer, so the clone mirrors the remote's
     * versions, then the saved tip no version holds, whose state was entered from the transition's {@code from}.
     *
     * A state the workflow does not declare ends every call with the passed-on
     * {@link de.cuioss.git.document.store.StoreOutcome#MALFORMED} ({@link TransitionGuards#notDeclared}): no
     * transition leaves or enters it. A state marked {@code frozen} ends every call that resumes nothing with
     * {@link FormsOutcome#DOCUMENT_FROZEN} (GDR-FORMS-17), and before the access check and the verification when the
     * clone already shows that ({@link #resumesNothing}). The commit that entered the state must carry the id of the
     * resumed transition in its trailer {@code Transition}; with a reviewed commit it must have been saved onto the
     * reviewed state (GDR-FORMS-19), and the conditions of the review are read from the tip
     * (GDR-FORMS-20).
     *
     * @param caller     the caller, its pseudonym, the attestation and the key of the call, without a transition yet
     * @param transition the id of the transition, which the current state does not have
     * @param state      the current state
     * @param change     the edits of the call and what it names as reviewed
     * @param found      the failed lookup of the transition in the current state
     * @return {@link Allowed} with the finalize transition, the tip without a version and whether it was verified;
     *         otherwise {@link Ended} with the lookup failure, or {@link FormsOutcome#DOCUMENT_FROZEN} in a frozen
     *         state, when no finalize transition of that id leads to the
     *         state, no tip without a version exists, its state was not entered through that transition or a version
     *         holds the commit that entered it, the refusal
     *         of the access check, of the draft or of the verification, the passed-on failure of the fetch or of the history, the failed state read of the file of
     *         the tip or of an older revision of it ({@link DocumentStatus#read}), checked before the entering of
     *         the state, the refusal of a rule of {@link TransitionGuards}, or the read failure of the clone
     */
    private Resolution resume(Invocation caller, String transition, String state, Change change,
            FormsResult<Transition> found) {
        Result notResumed = context.guards().notWritableIn(state)
                .map(frozen -> TransitionOutcomes.notPerformed(frozen.result()))
                .orElseGet(() -> TransitionOutcomes.notPerformed(found));
        Optional<Transition> resumable = context.resumable(transition, state);
        if (resumable.isEmpty()) {
            return new Ended(notResumed);
        }
        Transition finalizing = resumable.get();
        if (context.guards().frozenIn(state).isPresent() && resumesNothing(caller.key(), finalizing)) {
            return new Ended(notResumed);
        }
        Optional<TransitionGuards.Refused> malformed = context.guards().reviewedForm(change, finalizing);
        if (malformed.isPresent()) {
            return new Ended(finalizing.mechanism().fileName(),
                    TransitionOutcomes.notPerformed(malformed.get().result()));
        }
        Optional<FormsResult<Boolean>> denied = gate.refusal(caller.pseudonym(), caller.key(), finalizing.right(),
                null);
        if (denied.isPresent()) {
            return new Ended(finalizing.mechanism().fileName(), TransitionOutcomes.notPerformed(denied.get()));
        }
        try {
            Optional<TransitionGuards.Refused> foreign = context.foreignDraft(caller.pseudonym(), caller.key());
            if (foreign.isPresent()) {
                return new Ended(finalizing.mechanism().fileName(),
                        TransitionOutcomes.notPerformed(foreign.get().result()));
            }
        } catch (ReadFailure e) {
            return new Ended(finalizing.mechanism().fileName(), TransitionOutcomes.readFailed(e));
        }
        boolean verified = false;
        if (finalizing.stepUp()) {
            @Nullable Result refusal = verify(new VerificationRequest(caller.attestation(), caller.pseudonym(),
                    caller.key(), finalizing, null));
            if (refusal != null) {
                return new Ended(finalizing.mechanism().fileName(), refusal);
            }
            verified = true;
        }
        StoreResult<List<String>> fetched = writer.fetchFor(branchesOf(caller.key()));
        if (!fetched.isOk()) {
            return new Ended(TransitionOutcomes.passOn(fetched));
        }
        try {
            return located(caller, change, finalizing, verified, notResumed);
        } catch (ReadFailure e) {
            return new Ended(TransitionOutcomes.readFailed(e));
        }
    }

    /**
     * Whether the clone as it is, before a fetch, shows that a finalize transition into a frozen state resumes
     * nothing: the state of the tip was entered through another transition
     * ({@link TransitionContext#enteredOtherwise}). Such a call is refused as frozen before its access check and its
     * identity verification (GDR-FORMS-17), which only the transition that entered the state passes first. Whether
     * the finalize of the entering transition is complete is not decided here: the clone may hold the reference of a
     * version whose push failed, so that is read on the fetched clone. A read failure leaves the decision to that
     * lookup too.
     *
     * @param key        the key of the call
     * @param finalizing the finalize transition of the called id that leads to the frozen state
     * @return whether the call resumes nothing
     */
    private boolean resumesNothing(DocumentKey key, Transition finalizing) {
        try {
            return context.enteredOtherwise(key, context.documentPath(key), finalizing);
        } catch (ReadFailure _) {
            return false;
        }
    }

    /**
     * Locates what a resumed finalize finalizes on the fetched clone: the tip no version holds, the commit that
     * entered its state through the transition, which no version may hold either
     * ({@link TransitionContext#finalizeComplete}: a completed finalize is not performed again after a save within the
     * finalized state), and the rules of {@link TransitionGuards} on them.
     *
     * @param caller     the caller, its pseudonym and the key of the call
     * @param change     the revision and the commit the call names as reviewed, each of which may be absent
     * @param finalizing the transition on {@code finalize} a retry may resume, its right and its identity
     *                   verification passed
     * @param verified   whether its identity verification ran
     * @param notResumed the result of a call that resumes nothing
     * @return {@link Allowed} with the tip without a version, or {@link Ended}
     * @throws ReadFailure for an I/O failure while reading the clone
     */
    private Resolution located(Invocation caller, Change change, Transition finalizing, boolean verified,
            Result notResumed) {
        DocumentKey key = caller.key();
        String documentPath = context.documentPath(key);
        FormsResult<Optional<String>> located = context.savedTip(key, documentPath, finalizing);
        if (!located.isOk()) {
            return new Ended(TransitionOutcomes.notPerformed(located));
        }
        Optional<String> tip = Objects.requireNonNull(located.value());
        if (tip.isEmpty()) {
            return new Ended(notResumed);
        }
        String unfinalized = tip.get();
        FormsResult<Optional<String>> entered = context.enteredThrough(unfinalized, documentPath, finalizing);
        if (!entered.isOk()) {
            return new Ended(TransitionOutcomes.notPerformed(entered));
        }
        Optional<String> entering = Objects.requireNonNull(entered.value());
        if (entering.isEmpty()) {
            return new Ended(notResumed);
        }
        if (context.finalizeComplete(key, entering.get())) {
            return new Ended(notResumed);
        }
        Optional<TransitionGuards.Refused> barred = context.guards()
                .resumesReviewed(key, change, entering.get(), unfinalized);
        if (barred.isEmpty()) {
            barred = context.guards().unreviewed(finalizing, caller.pseudonym(), key, unfinalized);
        }
        return barred.<Resolution>map(refused -> new Ended(finalizing.mechanism().fileName(),
                TransitionOutcomes.notPerformed(refused.result())))
                .orElseGet(() -> new Allowed(finalizing, unfinalized, verified, false));
    }

    /**
     * Runs an allowed transition: the one call of the verifier when the transition requires identity verification,
     * then the mechanism, or the resumption of the finalize of the tip without a version, whose data are checked as a
     * finalize checks them before anything is written ({@link TransitionSave#resumeFinalize}).
     *
     * @param invocation   the caller, its pseudonym, the attestation and the key of the call
     * @param change       the edits, the expected blob ids and the message of the call
     * @param documentPath the path of its document file
     * @param resolution   the allowed transition and, for a resumed finalize, the tip without a version
     * @param receipt      the receipt of the call, passed to the save and the finalize
     * @return the result, logged with the mechanism of the transition
     */
    private Result run(Invocation invocation, Change change, String documentPath, Allowed resolution,
            SaveReceipt receipt) {
        Transition allowed = resolution.transition();
        @Nullable String unfinalized = resolution.unfinalized();
        String mechanism = allowed.mechanism().fileName();
        boolean verified = resolution.verified();
        DocumentKey key = invocation.key();
        if (allowed.stepUp() && !verified) {
            @Nullable Result refusal = verify(new VerificationRequest(invocation.attestation(),
                    invocation.pseudonym(), key, allowed, null));
            if (refusal != null) {
                return report(mechanism, refusal);
            }
            verified = true;
        }
        var call = new TransitionCall(invocation.caller(), invocation.pseudonym(), invocation.frozen(), verified,
                key, allowed, change, documentPath).withContentUnchecked(resolution.contentUnchecked());
        return report(mechanism, unfinalized == null ? save.perform(call, receipt)
                : save.resumeFinalize(call, unfinalized, receipt));
    }

    /**
     * Calls the verifier once for a transition that requires identity verification, before anything is written and
     * outside every lock of the store. An exception of the verifier is not caught: it propagates unchanged to the
     * caller of the transition, and nothing has been written.
     *
     * @param request the transition to verify
     * @return {@code null} when the verifier returned {@link VerificationResult#VERIFIED}; otherwise the result that
     *         ends the transition: {@link FormsOutcome#IDENTITY_NOT_VERIFIED}, the passed-on
     *         {@link de.cuioss.git.document.store.StoreOutcome#UNAVAILABLE}, or the passed-on {@link GitOutcome#FAILED}
     *         for a verifier that returned no result
     */
    private @Nullable Result verify(VerificationRequest request) {
        // the constructor of DocumentTransitions refuses a workflow that requires verification without a verifier
        IdentityVerifier identityVerifier = Objects.requireNonNull(verifier, "verifier");
        VerificationResult decision = identityVerifier.verifyIdentity(request);
        if (decision == null) { // NOSONAR java:S2583 - an application verifier may return null against its contract
            return TransitionOutcomes.verifierNoResult();
        }
        return switch (decision) {
            case VERIFIED -> null;
            case NOT_VERIFIED -> TransitionOutcomes.identityNotVerified();
            case UNAVAILABLE -> TransitionOutcomes.verifierUnavailable();
        };
    }

    /** Logs the result of a transition, naming the mechanism and the commit id or the outcome only, and returns it. */
    private static Result report(String mechanism, Result result) {
        if (result instanceof Result.Performed performed) {
            LOGGER.info(GitFormsLogMessages.INFO.TRANSITION_PERFORMED, mechanism, performed.commitId());
        } else {
            LOGGER.info(GitFormsLogMessages.INFO.TRANSITION_NOT_PERFORMED, mechanism,
                    TransitionOutcomes.name(result.outcome()));
        }
        return result;
    }
}
