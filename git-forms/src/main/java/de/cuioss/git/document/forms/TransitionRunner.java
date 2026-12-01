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
import java.util.List;
import java.util.Objects;
import java.util.Optional;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.forms.CloneReader.ReadFailure;
import de.cuioss.git.document.forms.DocumentTransitions.Change;
import de.cuioss.git.document.forms.DocumentTransitions.Definition;
import de.cuioss.git.document.forms.DocumentTransitions.Result;
import de.cuioss.git.document.store.Attestation;
import de.cuioss.git.document.store.Author;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.StoreWriter;
import de.cuioss.tools.logging.CuiLogger;
import org.eclipse.jgit.lib.Repository;
import org.jspecify.annotations.Nullable;

/**
 * The run of one transition of {@link DocumentTransitions}: the collection check of the key, the current state, the
 * lookup of the transition in that state, the resumption of a release transition whose release did not complete (a
 * transition on {@code release} of that name whose {@code to} is the current state, checked after a fetch of the
 * writer, so the clone mirrors the remote's release tags, and only when no release holds the saved tip,
 * {@link TransitionContext#unreleasedTip}, and its state was entered from the transition's {@code from},
 * {@link TransitionContext#enteredFrom}), the one call of the {@link IdentityVerifier} for a transition that requires
 * verification, before anything is written and outside every lock of the store, for a resumed release before the
 * fetch and never a second time, and the mechanism through {@link TransitionSave}, which checks the saved tip of a
 * resumed release as a release checks its data, {@code required} included, before it releases it. It runs a
 * {@code complete} or {@code reopen} of a stage the same way ({@link #operate}): the current state, the lookup of the
 * stage, the one call of the verifier when the stage requires it for the operation, and the save of the self-loop of the
 * current state. Every result is logged as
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

    /**
     * Creates the run of the transitions of a kind.
     *
     * @param writer     the write path of the repository of the kind
     * @param repository the bare clone of the writer, read for the current state and the draft
     * @param definition the kind, its schema, its workflow and its template
     * @param links      the resolution of the targets of the link fields
     * @param verifier   the verification of the identity of the user, {@code null} only when no transition of the
     *                   workflow requires it
     * @throws IllegalArgumentException if the layout of the kind cannot be created ({@link DocumentLayout})
     */
    TransitionRunner(StoreWriter writer, Repository repository, Definition definition, LinkTargets links,
            @Nullable IdentityVerifier verifier) {
        this.writer = writer;
        this.context = new TransitionContext(repository, definition, links);
        this.save = new TransitionSave(writer, context);
        this.verifier = verifier;
    }

    /**
     * Performs a transition of the workflow on a document or entry, see {@link DocumentTransitions#perform}.
     *
     * @param author      the author
     * @param attestation what the caller attests about the author
     * @param key         the document or entry
     * @param transition  the name of the transition
     * @param change      the edits, the expected blob ids and the message of the call
     * @return the result of the transition, logged
     * @throws IllegalArgumentException if the key is not of the collection of the kind
     */
    Result perform(Author author, Attestation attestation, DocumentKey key, String transition, Change change) {
        context.requireCollection(key);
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
        Resolution resolution = found.isOk() ? new Allowed(Objects.requireNonNull(found.value()), null, false)
                : resume(new Caller(author, attestation, key), documentPath, transition, state, found);
        return switch (resolution) {
            case Ended(String mechanism, Result ended) -> report(mechanism, ended);
            case Allowed allowed -> run(author, attestation, key, change, documentPath, allowed);
        };
    }

    /**
     * Runs a {@code complete} or {@code reopen} of a stage (GDR-FORMS-5), see {@link DocumentTransitions#complete} and
     * {@link DocumentTransitions#reopen}: the current state, the lookup of the stage, a stage the workflow does not have
     * refused as {@link FormsOutcome#TRANSITION_REFUSED}, the one call of the verifier when the stage declares
     * {@code verify-identity} for the operation, before anything is written, then the save of the self-loop of the
     * current state on {@code save} named after the operation, whose step writes the part of the stage. Logged with
     * the mechanism {@code save}.
     *
     * @param caller    the author, the attestation and the key of the call
     * @param stageName the name of the stage
     * @param change    the edits of other files, the expected blob ids and the message of the call
     * @param operation {@code complete} or {@code reopen}
     * @return the result of the operation, logged
     * @throws IllegalArgumentException if the key is not of the collection of the kind
     */
    Result operate(Caller caller, String stageName, Change change, TransitionCall.Operation operation) {
        DocumentKey key = caller.key();
        context.requireCollection(key);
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
        boolean verify = operation.verifyIdentity(stage);
        var selfLoop = new Transition(operation.label(), state, state, Mechanism.SAVE, verify);
        String mechanism = Mechanism.SAVE.fileName();
        if (verify) {
            @Nullable Result refusal = verify(new VerificationRequest(caller.attestation(),
                    caller.author().pseudonym(), key, selfLoop, stage.name()));
            if (refusal != null) {
                return report(mechanism, refusal);
            }
        }
        var call = new TransitionCall(caller.author(), caller.attestation(), verify, key, selfLoop, change,
                documentPath, new TransitionCall.StageOperation(operation, stage), Instant.now());
        return report(mechanism, save.perform(call));
    }

    /**
     * Who performs a transition on what, before the transition is known.
     *
     * @param author      the author
     * @param attestation what the caller attests about the author
     * @param key         the document or entry
     */
    record Caller(Author author, Attestation attestation, DocumentKey key) {
    }

    /** How the lookup of a transition in the current state ended: a transition to run, or a result that ends it. */
    private sealed interface Resolution permits Allowed, Ended {
    }

    /**
     * A transition to run.
     *
     * @param transition the transition
     * @param unreleased the commit id of the saved, unreleased tip a resumed release transition releases, {@code null}
     *                   for a transition found in the current state
     * @param verified   whether the identity verification of the transition already ran and verified the user, as it
     *                   does for a resumed release before the fetch
     */
    private record Allowed(Transition transition, @Nullable String unreleased, boolean verified)
            implements Resolution {
    }

    /**
     * A result that ends the transition before its mechanism runs.
     *
     * @param mechanism the mechanism named in the log: {@code none}, or that of a resumed release whose identity
     *                  verification ended it
     * @param result    the result
     */
    private record Ended(String mechanism, Result result) implements Resolution {

        Ended(Result result) {
            this(NO_MECHANISM, result);
        }
    }

    /**
     * Looks up the resumption of a release transition whose release did not complete, for a transition not found in the
     * current state: the resumable release transition, then its identity verification when it requires one, before
     * the fetch and before anything is written, then a fetch of the writer, so the clone mirrors the remote's release
     * tags, then the saved tip no release holds, whose state was entered from the transition's {@code from}.
     *
     * @param caller       the author, the attestation and the key of the call, without a transition yet
     * @param documentPath the path of its document file
     * @param transition   the name of the transition
     * @param state        the current state
     * @param found        the failed lookup of the transition in the current state
     * @return {@link Allowed} with the release transition, the unreleased tip and whether it was verified; otherwise
     *         {@link Ended} with the lookup failure when no release transition of that name leads to the state, no
     *         unreleased tip exists or its state was not entered from {@code from}, the refusal of the verification,
     *         the passed-on failure of the fetch or of the history, the failed state read of the file of the tip or of
     *         an older version of it ({@link TransitionStep#readState}), checked before the entering of the state, or
     *         the read failure of the clone
     */
    private Resolution resume(Caller caller, String documentPath, String transition, String state,
            FormsResult<Transition> found) {
        Optional<Transition> resumable = context.resumable(transition, state);
        if (resumable.isEmpty()) {
            return new Ended(TransitionOutcomes.notPerformed(found));
        }
        Transition release = resumable.get();
        boolean verified = false;
        if (release.verifyIdentity()) {
            @Nullable Result refusal = verify(new VerificationRequest(caller.attestation(),
                    caller.author().pseudonym(), caller.key(), release, null));
            if (refusal != null) {
                return new Ended(release.mechanism().fileName(), refusal);
            }
            verified = true;
        }
        StoreResult<List<String>> fetched = writer.fetch();
        if (!fetched.isOk()) {
            return new Ended(TransitionOutcomes.passOn(fetched));
        }
        DocumentKey key = caller.key();
        try {
            FormsResult<Optional<String>> located = context.unreleasedTip(key, documentPath, release);
            if (!located.isOk()) {
                return new Ended(TransitionOutcomes.notPerformed(located));
            }
            Optional<String> tip = Objects.requireNonNull(located.value());
            if (tip.isEmpty()) {
                return new Ended(TransitionOutcomes.notPerformed(found));
            }
            FormsResult<Boolean> entered = context.enteredFrom(tip.get(), documentPath, release);
            if (!entered.isOk()) {
                return new Ended(TransitionOutcomes.notPerformed(entered));
            }
            return Boolean.TRUE.equals(entered.value()) ? new Allowed(release, tip.get(), verified)
                    : new Ended(TransitionOutcomes.notPerformed(found));
        } catch (ReadFailure e) {
            return new Ended(TransitionOutcomes.readFailed(e));
        }
    }

    /**
     * Runs an allowed transition: the one call of the verifier when the transition requires identity verification,
     * then the mechanism, or the resumption of the release of the unreleased tip, whose data are checked as a release
     * checks them before anything is written ({@link TransitionSave#resumeRelease}).
     *
     * @param author       the author
     * @param attestation  what the caller attests about the author
     * @param key          the document or entry
     * @param change       the edits, the expected blob ids and the message of the call
     * @param documentPath the path of its document file
     * @param resolution   the allowed transition and, for a resumed release, the unreleased tip
     * @return the result, logged with the mechanism of the transition
     */
    private Result run(Author author, Attestation attestation, DocumentKey key, Change change, String documentPath,
            Allowed resolution) {
        Transition allowed = resolution.transition();
        @Nullable String unreleased = resolution.unreleased();
        String mechanism = allowed.mechanism().fileName();
        boolean verified = resolution.verified();
        if (allowed.verifyIdentity() && !verified) {
            @Nullable Result refusal = verify(new VerificationRequest(attestation, author.pseudonym(), key, allowed,
                    null));
            if (refusal != null) {
                return report(mechanism, refusal);
            }
            verified = true;
        }
        var call = new TransitionCall(author, attestation, verified, key, allowed, change, documentPath);
        return report(mechanism, unreleased == null ? save.perform(call) : save.resumeRelease(call, unreleased));
    }

    /**
     * Calls the verifier once for a transition that requires identity verification, before anything is written and
     * outside every lock of the store.
     *
     * @param request the transition to verify
     * @return {@code null} when the verifier returned {@link VerificationResult#VERIFIED}; otherwise the result that
     *         ends the transition: {@link FormsOutcome#IDENTITY_NOT_VERIFIED}, the passed-on
     *         {@link de.cuioss.git.document.store.StoreOutcome#UNAVAILABLE}, or the passed-on {@link GitOutcome#FAILED}
     *         for a verifier that threw or returned no result
     */
    private @Nullable Result verify(VerificationRequest request) {
        // the constructor of DocumentTransitions refuses a workflow that requires verification without a verifier
        IdentityVerifier identityVerifier = Objects.requireNonNull(verifier, "verifier");
        VerificationResult decision;
        try {
            decision = identityVerifier.verifyIdentity(request);
        } catch (VirtualMachineError e) {
            throw e;
        }
        // the verifier is the application's callback; its failure ends the transition as a result, never as a throw
        // cui-rewrite:disable InvalidExceptionUsageRecipe
        catch (@SuppressWarnings("java:S1181") RuntimeException | Error e) {
            return TransitionOutcomes.verifierFailed(e);
        }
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
