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
 * What a user may do with a document or entry in its current state (GDR-FORMS-5), as
 * {@link DocumentTransitions#possible} computes it: whether the user may change its content, and every transition the
 * workflow has from that state, each with whether the user holds its right. A transition the user does not hold the
 * right of is listed with {@code granted} {@code false}, and one whose {@code distinct-from} names the user with
 * {@code samePerson} {@code true}, so an application shows each with its reason.
 *
 * @param state       the current state of the document or entry
 * @param editable    whether the user may change the content in that state: {@code false} for a frozen state, else
 *                    {@code true} for a state without a right and the decision of the {@link AccessCheck} about the
 *                    right of the state
 * @param frozen      whether the state is marked {@code frozen: true} (GDR-FORMS-17): nothing writes the document or
 *                    entry any more, and no transition leaves the state
 * @param transitions the transitions whose {@code from} is the current state, in the order of the workflow file, the
 *                    transition {@value Workflow#REOPEN_ID} of a workflow with {@code reopen-on-save} last,
 *                    unmodifiable
 * @since 0.1
 */
public record PossibleTransitions(String state, boolean editable, boolean frozen, List<Entry> transitions) {

    /**
     * Checks and copies the components.
     *
     * @param state       the current state
     * @param editable    whether the user may change the content
     * @param frozen      whether the state is frozen
     * @param transitions the transitions
     * @throws NullPointerException if {@code state}, {@code transitions} or one of them is {@code null}
     */
    public PossibleTransitions {
        Objects.requireNonNull(state, "state");
        transitions = List.copyOf(Objects.requireNonNull(transitions, "transitions"));
    }

    /**
     * Creates the answer for a state that is not frozen.
     *
     * @param state       the current state
     * @param editable    whether the user may change the content
     * @param transitions the transitions
     * @throws NullPointerException if {@code state}, {@code transitions} or one of them is {@code null}
     */
    public PossibleTransitions(String state, boolean editable, List<Entry> transitions) {
        this(state, editable, false, transitions);
    }

    /**
     * One transition of the current state.
     *
     * @param id        the id of the transition
     * @param to        the state the transition enters
     * @param right     the right the transition declares, or {@code null} for a transition open to every caller
     * @param stepUp    whether the transition requires identity verification (GDR-FORMS-7)
     * @param finalizes whether the transition is on the mechanism {@code finalize} and so creates a version
     * @param granted   whether the user may perform it as far as its right goes: {@code true} for a transition
     *                  without a right, else the decision of the {@link AccessCheck}
     * @param samePerson whether the {@code distinct-from} of the transition names the user (GDR-FORMS-20), so
     *                  performing it ends {@link FormsOutcome#SAME_PERSON}; {@code false} for a transition without
     *                  the rule
     * @since 0.1
     */
    public record Entry(String id, String to, @Nullable String right, boolean stepUp, boolean finalizes,
    boolean granted, boolean samePerson) {

        /**
         * Checks the components.
         *
         * @param id        the id
         * @param to        the state entered
         * @param right     the right, or {@code null}
         * @param stepUp    whether identity verification is required
         * @param finalizes whether the transition finalizes
         * @param granted   whether the right is granted
         * @param samePerson whether the rule {@code distinct-from} names the user
         * @throws NullPointerException if {@code id} or {@code to} is {@code null}
         */
        public Entry {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(to, "to");
        }

        /**
         * Creates the entry of a transition whose {@code distinct-from} does not name the user.
         *
         * @param id        the id
         * @param to        the state entered
         * @param right     the right, or {@code null}
         * @param stepUp    whether identity verification is required
         * @param finalizes whether the transition finalizes
         * @param granted   whether the right is granted
         * @throws NullPointerException if {@code id} or {@code to} is {@code null}
         */
        public Entry(String id, String to, @Nullable String right, boolean stepUp, boolean finalizes,
                boolean granted) {
            this(id, to, right, stepUp, finalizes, granted, false);
        }
    }
}
