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

import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitResult;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import org.jspecify.annotations.Nullable;

/**
 * The one place that asks the {@link AccessCheck} of the application (GDR-FORMS-5): for the right of a transition or a
 * stage operation, for the right of the transition {@code save} of the current state when another call changes the
 * content, and for the query of {@link DocumentTransitions#possible}. A right that
 * is not declared is granted without a call. An exception of the check is not caught: it propagates unchanged to the
 * caller of the operation. A detail names the problem only, never a right, a pseudonym or a key (GDR-NFR-3).
 */
final class AccessGate {

    /** The detail of a call whose transition or stage operation declares a right the check denied. */
    static final String DENIED_DETAIL = "access: denied";

    /** The detail of a call that changes content and whose right to save it in the current state the check denied. */
    static final String CONTENT_DENIED_DETAIL = "access: denied for changed content";

    /** The detail of a call whose check could not decide. */
    static final String UNAVAILABLE_DETAIL = "access: the check could not decide";

    /** The detail of a call whose check returned no result. */
    static final String NO_RESULT_DETAIL = "access: check: no result";

    private final @Nullable AccessCheck check;

    /**
     * Creates the gate.
     *
     * @param check the check of the application, {@code null} only for a workflow that declares no right
     */
    AccessGate(@Nullable AccessCheck check) {
        this.check = check;
    }

    /**
     * Asks for the rights of a call that writes: the right of its transition or stage operation, then the right of
     * the transition {@code save} of the current state, which is asked only when it differs from the first.
     *
     * @param pseudonym      the pseudonym of the user behind the call
     * @param key            the document or entry
     * @param operationRight the right of the transition or stage operation, or {@code null} for none
     * @param contentRight   the right of the transition {@code save} of the current state the call needs for the
     *                       content it changes, or {@code null} for none
     * @return empty when both are granted; otherwise the non-success that ends the call:
     *         {@link FormsOutcome#ACCESS_DENIED} with {@value #DENIED_DETAIL} or {@value #CONTENT_DENIED_DETAIL}, or the
     *         non-success of {@link #holds}
     */
    Optional<FormsResult<Boolean>> refusal(String pseudonym, DocumentKey key, @Nullable String operationRight,
            @Nullable String contentRight) {
        Optional<FormsResult<Boolean>> operation = refusalOf(pseudonym, key, operationRight, DENIED_DETAIL);
        if (operation.isPresent() || contentRight == null || contentRight.equals(operationRight)) {
            return operation;
        }
        return refusalOf(pseudonym, key, contentRight, CONTENT_DENIED_DETAIL);
    }

    /** The non-success of one right: that of {@link #holds}, or the denial with the given detail. */
    private Optional<FormsResult<Boolean>> refusalOf(String pseudonym, DocumentKey key, @Nullable String right,
            String denied) {
        FormsResult<Boolean> held = holds(pseudonym, key, right);
        if (!held.isOk()) {
            return Optional.of(held);
        }
        return Boolean.TRUE.equals(held.value()) ? Optional.empty()
                : Optional.of(FormsResult.of(FormsOutcome.ACCESS_DENIED, denied));
    }

    /**
     * Asks whether a user holds a right on a document or entry.
     *
     * @param pseudonym the pseudonym of the user
     * @param key       the document or entry
     * @param right     the right, or {@code null} for none, which is granted without a call
     * @return {@link FormsOutcome#OK} with whether the check granted the right; the passed-on
     *         {@link StoreOutcome#UNAVAILABLE} with {@value #UNAVAILABLE_DETAIL} for a check that could not decide; the
     *         passed-on {@link GitOutcome#FAILED} with {@value #NO_RESULT_DETAIL} for a check that returned
     *         {@code null}
     */
    FormsResult<Boolean> holds(String pseudonym, DocumentKey key, @Nullable String right) {
        FormsResult<AccessResult> decision = decision(pseudonym, key, right);
        if (!decision.isOk()) {
            return new FormsResult<>(decision.outcome(), null, decision.detail());
        }
        return switch (Objects.requireNonNull(decision.value())) {
            case GRANTED -> FormsResult.ok(true);
            case DENIED -> FormsResult.ok(false);
            case UNAVAILABLE -> FormsResult.passOn(StoreResult.of(StoreOutcome.UNAVAILABLE, UNAVAILABLE_DETAIL));
        };
    }

    /**
     * Asks the check about a right on a document or entry and returns its decision as it is, for the query of
     * {@link DocumentTransitions#possible}, where a check that could not decide is an answer and no failure.
     *
     * @param pseudonym the pseudonym of the user
     * @param key       the document or entry
     * @param right     the right, or {@code null} for none, which is granted without a call
     * @return {@link FormsOutcome#OK} with the decision; the passed-on {@link GitOutcome#FAILED} with
     *         {@value #NO_RESULT_DETAIL} for a check that returned {@code null}
     */
    FormsResult<AccessResult> decision(String pseudonym, DocumentKey key, @Nullable String right) {
        if (right == null) {
            return FormsResult.ok(AccessResult.GRANTED);
        }
        // DocumentTransitions and Attachments refuse a workflow that declares a right when no check was passed
        AccessCheck asked = Objects.requireNonNull(check, "access");
        return decide(new AccessRequest(pseudonym, key, right), asked::check).map(FormsResult::ok)
                .orElseGet(() -> FormsResult.passOn(
                        StoreResult.passOn(GitResult.of(GitOutcome.FAILED, NO_RESULT_DETAIL))));
    }

    /**
     * Calls the check. It comes from outside the module, so it may return {@code null} against its contract; an
     * exception it throws propagates.
     *
     * @param request the request
     * @param decided the call of the check
     * @return the decision, or empty when the check returned {@code null}
     */
    private static Optional<AccessResult> decide(AccessRequest request,
            Function<AccessRequest, @Nullable AccessResult> decided) {
        return Optional.ofNullable(decided.apply(request));
    }
}
