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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.forms.CloneReader.ReadFailure;
import de.cuioss.git.document.forms.DocumentTransitions.Result;
import de.cuioss.git.document.store.Caller;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.StoreWriter;
import org.jspecify.annotations.Nullable;

/**
 * The queries of {@link DocumentTransitions}: what a caller may do with a document or entry in its current state, its
 * revision and the verdicts on it. They read the tip of the clone, so an answer can be behind the remote, and write,
 * fetch and log nothing. A transition asks the same conditions again when it is performed ({@link TransitionRunner}).
 */
final class TransitionQueries {

    private final StoreWriter writer;
    private final TransitionContext context;
    private final AccessGate gate;

    /**
     * Creates the queries of a kind.
     *
     * @param writer  the write path of the repository of the kind, asked for the pseudonym of a caller only
     * @param context what the transitions of the kind read from the clone
     * @param gate    the check of the rights the workflow declares
     */
    TransitionQueries(StoreWriter writer, TransitionContext context, AccessGate gate) {
        this.writer = writer;
        this.context = context;
        this.gate = gate;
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
}
