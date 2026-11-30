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
 * {@link TransitionContext#unreleasedTip}), the one
 * call of the {@link IdentityVerifier} for a transition that requires verification, before anything is written and
 * outside every lock of the store, and the mechanism through {@link TransitionSave}. Every result is logged as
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
        Resolution resolution = found.isOk() ? new Allowed(Objects.requireNonNull(found.value()), null)
                : resume(key, documentPath, transition, state, found);
        return switch (resolution) {
            case Ended(Result ended) -> report(NO_MECHANISM, ended);
            case Allowed allowed -> run(author, attestation, key, change, documentPath, allowed);
        };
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
     */
    private record Allowed(Transition transition, @Nullable String unreleased) implements Resolution {
    }

    /**
     * A result that ends the transition before its mechanism runs.
     *
     * @param result the result, logged with the mechanism {@code none}
     */
    private record Ended(Result result) implements Resolution {
    }

    /**
     * Looks up the resumption of a release transition whose release did not complete, for a transition not found in the
     * current state: the resumable release transition, then a fetch of the writer, so the clone mirrors the remote's
     * release tags, then the saved tip no release holds.
     *
     * @param key          the document or entry
     * @param documentPath the path of its document file
     * @param transition   the name of the transition
     * @param state        the current state
     * @param found        the failed lookup of the transition in the current state
     * @return {@link Allowed} with the release transition and the unreleased tip; otherwise {@link Ended} with the
     *         lookup failure when no release transition of that name leads to the state or no unreleased tip exists,
     *         the passed-on failure of the fetch, or the read failure of the tip
     */
    private Resolution resume(DocumentKey key, String documentPath, String transition, String state,
            FormsResult<Transition> found) {
        Optional<Transition> release = context.resumable(transition, state);
        if (release.isEmpty()) {
            return new Ended(TransitionOutcomes.notPerformed(found));
        }
        StoreResult<List<String>> fetched = writer.fetch();
        if (!fetched.isOk()) {
            return new Ended(TransitionOutcomes.passOn(fetched));
        }
        Optional<String> tip;
        try {
            tip = context.unreleasedTip(key, documentPath, release.get());
        } catch (ReadFailure e) {
            return new Ended(TransitionOutcomes.readFailed(e));
        }
        return tip.<Resolution>map(commitId -> new Allowed(release.get(), commitId))
                .orElseGet(() -> new Ended(TransitionOutcomes.notPerformed(found)));
    }

    /**
     * Runs an allowed transition: the one call of the verifier when the transition requires identity verification,
     * then the mechanism, or the resumption of the release of the unreleased tip.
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
        boolean verified = false;
        if (allowed.verifyIdentity()) {
            @Nullable Result refusal = verify(new VerificationRequest(attestation, author.pseudonym(), key, allowed));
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
