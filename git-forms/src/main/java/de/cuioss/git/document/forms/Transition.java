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


import org.jspecify.annotations.Nullable;

/**
 * A transition of a workflow (GDR-FORMS-5, GDR-FORMS-7): from one state to another on a mechanism of the store.
 * <p>
 * The mechanism is resolved when the workflow is loaded: from the declaration {@code mechanism}, or by default
 * {@link Mechanism#FINALIZE} for a transition into a state marked {@code finalized: true} and {@link Mechanism#SAVE}
 * for every other. Whether the transition requires identity verification is resolved then as well: from the
 * declaration {@code step-up}, or by default, which requires it for the mechanism {@link Mechanism#FINALIZE} only. A
 * transition that requires it runs only after the {@link IdentityVerifier} of the application returned
 * {@link VerificationResult#VERIFIED}. A transition on {@link Mechanism#INTERMEDIATE_SAVE} keeps its state and never
 * requires identity verification. A transition that declares a {@code right} runs only after the {@link AccessCheck}
 * of the application returned {@link AccessResult#GRANTED} for it; the right is an opaque name the library never
 * interprets.
 *
 * @param id        the id of the transition, unique within its workflow but for {@value DocumentUnits#SAVE_ID}; written
 * as the trailer {@code Transition} of
 *                  the commits of the transition
 * @param from      the state the transition leaves
 * @param to        the state the transition enters
 * @param mechanism the mechanism of the store
 * @param stepUp    whether the transition requires identity verification
 * @param right     the right a caller needs to perform the transition, or {@code null} for a transition open to every
 *                  caller
 * @since 0.1
 */
public record Transition(String id, String from, String to, Mechanism mechanism, boolean stepUp,
@Nullable String right) {

    /**
     * Checks the components.
     *
     * @param id        the id
     * @param from      the state left
     * @param to        the state entered
     * @param mechanism the mechanism
     * @param stepUp    whether identity verification is required
     * @param right     the right, or {@code null}
     * @throws NullPointerException     if a component other than {@code right} is {@code null}
     * @throws IllegalArgumentException if a transition on {@link Mechanism#INTERMEDIATE_SAVE} changes the state or
     *                                  requires identity verification, or if {@code right} is blank
     */
    public Transition {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(from, "from");
        Objects.requireNonNull(to, "to");
        Objects.requireNonNull(mechanism, "mechanism");
        if (mechanism == Mechanism.INTERMEDIATE_SAVE && (stepUp || !from.equals(to))) {
            throw new IllegalArgumentException(
                    "an intermediate-save keeps its state and requires no identity verification");
        }
        if (right != null && right.isBlank()) {
            throw new IllegalArgumentException("right: blank");
        }
    }

    /**
     * The identity verification a transition requires without a declaration (GDR-FORMS-7).
     *
     * @param mechanism the mechanism of the transition
     * @return {@code true} for {@link Mechanism#FINALIZE}, {@code false} otherwise
     * @throws NullPointerException if {@code mechanism} is {@code null}
     */
    public static boolean defaultStepUp(Mechanism mechanism) {
        return Objects.requireNonNull(mechanism, "mechanism") == Mechanism.FINALIZE;
    }

    /**
     * The mechanism of a transition without a declaration (GDR-FORMS-5).
     *
     * @param intoFinalized whether the state the transition enters is marked {@code finalized: true}
     * @return {@link Mechanism#FINALIZE} into such a state, {@link Mechanism#SAVE} otherwise
     */
    public static Mechanism defaultMechanism(boolean intoFinalized) {
        return intoFinalized ? Mechanism.FINALIZE : Mechanism.SAVE;
    }
}
