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


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.forms.CloneReader.ReadFailure;
import de.cuioss.git.document.forms.DocumentTransitions.Change;
import de.cuioss.git.document.forms.DocumentTransitions.Definition;
import de.cuioss.git.document.forms.DocumentTransitions.Result;
import de.cuioss.git.document.store.Attestation;
import de.cuioss.git.document.store.Caller;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.PersonDirectory;
import de.cuioss.git.document.store.SaveReceipt;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.StoreWriter;
import de.cuioss.tools.logging.CuiLogger;
import org.eclipse.jgit.lib.Repository;
import org.jspecify.annotations.Nullable;

/**
 * The run of one transition of {@link DocumentTransitions}: the collection check of the key, the resolution of the
 * pseudonym, the freeze and syntax check of the attestation ({@link TransitionCall#freeze}), the current state, the
 * lookup of the transition in that state, the resumption of a finalize transition whose finalize did not complete (a
 * transition on {@code finalize} of that name whose {@code to} is the current state, checked after a fetch of the
 * writer, so the clone mirrors the remote's versions, and only when no version holds the saved tip,
 * {@link TransitionContext#tipWithoutVersion}, and its state was entered from the transition's {@code from},
 * {@link TransitionContext#enteredFrom}), the calls of the {@link AccessCheck} for the rights the workflow declares
 * ({@link AccessGate}: the right of the transition, and the right of the current state when the call carries edits),
 * before the verifier, the one call of the {@link IdentityVerifier} for a transition that requires
 * verification, before anything is written and outside every lock of the store, for a resumed finalize before the
 * fetch and never a second time, and the mechanism through {@link TransitionSave}, which checks the saved tip of a
 * resumed finalize as a finalize checks its data, {@code required} included, before it finalizes it. It runs a
 * {@code complete} or {@code reopen} of a stage the same way ({@link #operate}): the current state, the lookup of the
 * stage, the rights of the operation and of the state, the one call of the verifier when the stage requires it for
 * the operation, and the save of the self-loop of the current state. {@link #possible} answers what a caller may do
 * in the current state without doing it. Every result of a transition or stage operation is logged as
 * {@code GIT_FORMS-2} or {@code GIT_FORMS-3} with the mechanism and the commit id or the name of the outcome only,
 * under the logger of {@link DocumentTransitions}.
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
    TransitionRunner(StoreWriter writer, Repository repository, Definition definition, LinkTargets links,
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
     * writer exposes no configuration.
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
                ? admit(invocation, Objects.requireNonNull(found.value()), rightForEdits(change, state))
                : resume(invocation, documentPath, transition, state, found);
        return switch (resolution) {
            case Ended(String mechanism, Result ended) -> report(mechanism, ended);
            case Allowed allowed -> run(invocation, change, documentPath, allowed, receipt);
        };
    }

    /**
     * Runs a {@code complete} or {@code reopen} of a stage (GDR-FORMS-5), see {@link DocumentTransitions#complete} and
     * {@link DocumentTransitions#reopen}: the current state, the lookup of the stage, a stage the workflow does not have
     * refused as {@link FormsOutcome#TRANSITION_REFUSED}, the rights of the operation and, for a call with edits, of
     * the current state ({@link AccessGate}), the one call of the verifier when the stage declares
     * {@code step-up} for the operation, before anything is written, then the save of the self-loop of the
     * current state on {@code save} named after the operation, whose step writes the part of the stage. The pseudonym
     * of the caller is resolved once and the attestation frozen and checked right after it, before the verifier, as
     * for {@link #perform}. Logged with the mechanism {@code save}.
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
        Optional<FormsResult<Boolean>> denied = gate.refusal(pseudonym, key, required.right(),
                rightForEdits(change, state));
        if (denied.isPresent()) {
            return report(mechanism, TransitionOutcomes.notPerformed(denied.get()));
        }
        if (verify) {
            @Nullable Result refusal = verify(new VerificationRequest(attestation, pseudonym, key, selfLoop,
                    stage.name()));
            if (refusal != null) {
                return report(mechanism, refusal);
            }
        }
        var call = new TransitionCall(caller.expecting(pseudonym), pseudonym, Objects.requireNonNull(frozen.value()),
                verify, key, selfLoop, change, documentPath, new TransitionCall.StageOperation(operation, stage), Instant.now());
        return report(mechanism, save.perform(call, receipt));
    }

    /**
     * Answers what a caller may do with a document or entry in its current state, see
     * {@link DocumentTransitions#possible}: the pseudonym of the caller, the current state, then one call of the
     * {@link AccessCheck} per distinct right, first the right of the state, then the rights of the transitions that
     * leave the state, in the order of the workflow file. Nothing is written, fetched or logged.
     *
     * @param caller the caller
     * @param key    the document or entry
     * @return the transitions of the current state and whether the caller may edit, or the non-success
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
        Map<String, Boolean> decided = new HashMap<>();
        FormsResult<Boolean> editable = held(decided, pseudonym, key, context.stateRight(state));
        if (!editable.isOk()) {
            return new FormsResult<>(editable.outcome(), null, editable.detail());
        }
        List<PossibleTransitions.Entry> entries = new ArrayList<>();
        for (Transition transition : context.transitionsFrom(state)) {
            FormsResult<Boolean> granted = held(decided, pseudonym, key, transition.right());
            if (!granted.isOk()) {
                return new FormsResult<>(granted.outcome(), null, granted.detail());
            }
            entries.add(new PossibleTransitions.Entry(transition.id(), transition.to(), transition.right(),
                    transition.stepUp(), transition.mechanism() == Mechanism.FINALIZE,
                    Boolean.TRUE.equals(granted.value())));
        }
        return FormsResult.ok(new PossibleTransitions(state, Boolean.TRUE.equals(editable.value()), entries));
    }

    /** Asks for a right once per query: a right already decided is answered from the decisions of the query. */
    private FormsResult<Boolean> held(Map<String, Boolean> decided, String pseudonym, DocumentKey key,
            @Nullable String right) {
        @Nullable Boolean known = right == null ? null : decided.get(right);
        if (known != null) {
            return FormsResult.ok(known);
        }
        FormsResult<Boolean> asked = gate.holds(pseudonym, key, right);
        if (right != null && asked.isOk()) {
            decided.put(right, Boolean.TRUE.equals(asked.value()));
        }
        return asked;
    }

    /**
     * The right of the current state a call needs (GDR-FORMS-5): the right the state declares when the call carries
     * edits of the caller, which change the content of the document in that state; none for a call without edits.
     *
     * @param change the edits of the call
     * @param state  the current state
     * @return the right, or {@code null} when the call carries no edits or the state declares none
     */
    private @Nullable String rightForEdits(Change change, String state) {
        return change.edits().isEmpty() ? null : context.stateRight(state);
    }

    /**
     * Asks the rights of a transition found in the current state: its own right, then the right of the state when
     * the call carries edits.
     *
     * @param invocation the caller, its pseudonym and the key of the call
     * @param found      the transition
     * @param stateRight the right of the current state the call needs, or {@code null}
     * @return {@link Allowed} with the transition, or {@link Ended} with the refusal of the access check, logged with
     *         the mechanism of the transition
     */
    private Resolution admit(Invocation invocation, Transition found, @Nullable String stateRight) {
        return gate.refusal(invocation.pseudonym(), invocation.key(), found.right(), stateRight)
                .<Resolution>map(denied -> new Ended(found.mechanism().fileName(),
                        TransitionOutcomes.notPerformed(denied)))
                .orElseGet(() -> new Allowed(found, null, false));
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
     */
    private record Allowed(Transition transition, @Nullable String unfinalized, boolean verified)
            implements Resolution {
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
     * finalize did (the right of the state is not asked, since a resumed finalize takes no edits), then its identity
     * verification when it requires one,
     * before the fetch and before anything is written, then a fetch of the writer, so the clone mirrors the remote's
     * versions, then the saved tip no version holds, whose state was entered from the transition's {@code from}.
     *
     * @param caller       the caller, its pseudonym, the attestation and the key of the call, without a transition yet
     * @param documentPath the path of its document file
     * @param transition   the id of the transition
     * @param state        the current state
     * @param found        the failed lookup of the transition in the current state
     * @return {@link Allowed} with the finalize transition, the tip without a version and whether it was verified;
     *         otherwise {@link Ended} with the lookup failure when no finalize transition of that name leads to the
     *         state, no tip without a version exists or its state was not entered from {@code from}, the refusal of the
     *         access check or of the verification, the passed-on failure of the fetch or of the history, the failed state read of the file of
     *         the tip or of an older revision of it ({@link TransitionStep#readState}), checked before the entering of
     *         the state, or the read failure of the clone
     */
    private Resolution resume(Invocation caller, String documentPath, String transition, String state,
            FormsResult<Transition> found) {
        Optional<Transition> resumable = context.resumable(transition, state);
        if (resumable.isEmpty()) {
            return new Ended(TransitionOutcomes.notPerformed(found));
        }
        Transition finalizing = resumable.get();
        Optional<FormsResult<Boolean>> denied = gate.refusal(caller.pseudonym(), caller.key(), finalizing.right(),
                null);
        if (denied.isPresent()) {
            return new Ended(finalizing.mechanism().fileName(), TransitionOutcomes.notPerformed(denied.get()));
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
        StoreResult<List<String>> fetched = writer.fetch();
        if (!fetched.isOk()) {
            return new Ended(TransitionOutcomes.passOn(fetched));
        }
        DocumentKey key = caller.key();
        try {
            FormsResult<Optional<String>> located = context.tipWithoutVersion(key, documentPath, finalizing);
            if (!located.isOk()) {
                return new Ended(TransitionOutcomes.notPerformed(located));
            }
            Optional<String> tip = Objects.requireNonNull(located.value());
            if (tip.isEmpty()) {
                return new Ended(TransitionOutcomes.notPerformed(found));
            }
            FormsResult<Boolean> entered = context.enteredFrom(tip.get(), documentPath, finalizing);
            if (!entered.isOk()) {
                return new Ended(TransitionOutcomes.notPerformed(entered));
            }
            return Boolean.TRUE.equals(entered.value()) ? new Allowed(finalizing, tip.get(), verified)
                    : new Ended(TransitionOutcomes.notPerformed(found));
        } catch (ReadFailure e) {
            return new Ended(TransitionOutcomes.readFailed(e));
        }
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
                key, allowed, change, documentPath);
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
