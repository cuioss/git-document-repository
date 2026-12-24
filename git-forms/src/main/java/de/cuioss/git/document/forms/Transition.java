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
 * interprets. A transition that declares {@code distinct-from} ({@link Distinct}, GDR-FORMS-20) is refused as
 * {@link FormsOutcome#SAME_PERSON} for a performer the rule names. A transition on {@link Mechanism#SAVE} that such a
 * declaration lists is refused as {@link FormsOutcome#NOTHING_RECORDED} when its save changes nothing.
 *
 * @param id        the id of the transition, unique within its workflow; written as the trailer {@code Transition} of
 *                  the commits of the transition
 * @param from      the state the transition leaves
 * @param to        the state the transition enters
 * @param mechanism the mechanism of the store
 * @param stepUp    whether the transition requires identity verification
 * @param right     the right a caller needs to perform the transition, or {@code null} for a transition open to every
 *                  caller
 * @param distinct  the persons the performer must differ from, {@link Distinct#NONE} for a transition without
 *                  {@code distinct-from}
 * @since 0.1
 */
public record Transition(String id, String from, String to, Mechanism mechanism, boolean stepUp,
@Nullable String right, Distinct distinct) {

    /**
     * Checks the components.
     *
     * @param id        the id
     * @param from      the state left
     * @param to        the state entered
     * @param mechanism the mechanism
     * @param stepUp    whether identity verification is required
     * @param right     the right, or {@code null}
     * @param distinct  the persons the performer must differ from
     * @throws NullPointerException     if a component other than {@code right} is {@code null}
     * @throws IllegalArgumentException if a transition on {@link Mechanism#INTERMEDIATE_SAVE} changes the state,
     *                                  requires identity verification or declares {@code distinct-from}, or if
     *                                  {@code right} is blank
     */
    public Transition {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(from, "from");
        Objects.requireNonNull(to, "to");
        Objects.requireNonNull(mechanism, "mechanism");
        Objects.requireNonNull(distinct, "distinct");
        if (mechanism == Mechanism.INTERMEDIATE_SAVE && (stepUp || !from.equals(to) || distinct.declared())) {
            throw new IllegalArgumentException(
                    "an intermediate-save keeps its state, requires no identity verification and names no person");
        }
        if (right != null && right.isBlank()) {
            throw new IllegalArgumentException("right: blank");
        }
    }

    /**
     * Creates a transition without {@code distinct-from}.
     *
     * @param id        the id
     * @param from      the state left
     * @param to        the state entered
     * @param mechanism the mechanism
     * @param stepUp    whether identity verification is required
     * @param right     the right, or {@code null}
     * @throws NullPointerException     if an argument other than {@code right} is {@code null}
     * @throws IllegalArgumentException as the canonical constructor throws it
     */
    public Transition(String id, String from, String to, Mechanism mechanism, boolean stepUp,
            @Nullable String right) {
        this(id, from, to, mechanism, stepUp, right, Distinct.NONE);
    }

    /**
     * The persons the performer of a transition must differ from (GDR-FORMS-20): the key {@code distinct-from} of the
     * transition, a list of transition ids of the workflow and the word {@value #EVERY_EDITOR}.
     * <p>
     * The rule looks at the commits that changed the document or entry since its last version. The performer must
     * not be the {@code Actor} of the one newest of those commits that carries the trailer {@code Transition} of any
     * listed id; when no such commit carries one, the list names nobody. With {@value #EVERY_EDITOR} the performer must
     * not be the {@code Actor} of any of those commits, and the call itself must save no content of its own, since its
     * performer would then be an editor of what it saves.
     *
     * @param transitions the ids of the transitions whose latest performer must be another person, unmodifiable
     * @param editors     whether every author of a commit since the last version must be another person
     * @since 0.1
     */
    public record Distinct(List<String> transitions, boolean editors) {

        /** The entry of {@code distinct-from} that names every author of a commit since the last version. */
        public static final String EVERY_EDITOR = "editors";

        /** A transition without {@code distinct-from}: nobody is named. */
        public static final Distinct NONE = new Distinct(List.of(), false);

        /**
         * Copies the ids.
         *
         * @param transitions the ids
         * @param editors     whether the editors are named
         * @throws NullPointerException if {@code transitions} or one of them is {@code null}
         */
        public Distinct {
            transitions = List.copyOf(Objects.requireNonNull(transitions, "transitions"));
        }

        /**
         * Whether the transition declares {@code distinct-from} at all.
         *
         * @return {@code true} when an id or the editors are named
         */
        public boolean declared() {
            return editors || !transitions.isEmpty();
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
