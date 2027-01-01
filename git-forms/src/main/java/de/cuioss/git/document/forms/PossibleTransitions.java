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
 * The offer (GDR-FORMS-5, ADR-0019): what a user may do with a document or entry in its current state, as
 * {@link DocumentTransitions#possible} computes it. It names every transition the workflow engine offers a document in
 * that state, each with what it needs, whether the user may perform it and the reason when not, and whether the user
 * may change the content, which follows from the transition {@code save} of the state.
 * <p>
 * A reason is one of a closed set and names neither a person nor a right (GDR-NFR-3). An answer of
 * {@link Granted#YES} says that the call is not refused for one of these reasons while nothing moved: the access
 * check is asked again by the call, and the branch may move between the two.
 *
 * @param state       the current state of the document or entry
 * @param editable    whether the user may change the content in that state: what the transition that saves the content
 *                    of the state says ({@link DocumentUnits#save}), and {@link Granted#NO} for a state that offers
 *                    none and for a frozen state
 * @param frozen      whether the state is marked {@code frozen} (GDR-FORMS-17): nothing writes the document or
 *                    entry any more, and no transition leaves the state
 * @param transitions the transitions the engine offers in the current state, in the order of the unit, the
 *                    transition {@value DocumentUnits#REOPEN_ID} of a workflow with {@code reopen-on-save} last,
 *                    unmodifiable
 * @since 0.1
 */
public record PossibleTransitions(String state, Granted editable, boolean frozen, List<Entry> transitions) {

    /**
     * Checks and copies the components.
     *
     * @param state       the current state
     * @param editable    whether the user may change the content
     * @param frozen      whether the state is frozen
     * @param transitions the transitions
     * @throws NullPointerException if {@code state}, {@code editable}, {@code transitions} or one of them is
     *                              {@code null}
     */
    public PossibleTransitions {
        Objects.requireNonNull(state, "state");
        Objects.requireNonNull(editable, "editable");
        transitions = List.copyOf(Objects.requireNonNull(transitions, "transitions"));
    }

    /**
     * Whether a user may perform a transition, or change the content.
     *
     * @since 0.1
     */
    public enum Granted {

        /** The user may: no right is needed or the access check granted it, and no rule on the performer excludes the user. */
        YES,

        /** The user may not, for the {@link Reason} beside it. */
        NO,

        /** The access check could not decide about the right, so the library does not know. */
        UNKNOWN
    }

    /**
     * Why a transition is not granted. The set is closed, and no value names a person or a right.
     *
     * @since 0.1
     */
    public enum Reason {

        /** The access check denied the right of the transition; performing it ends {@link FormsOutcome#ACCESS_DENIED}. */
        RIGHT_DENIED,

        /**
         * The access check could not decide about the right of the transition; performing it ends as the passed-on
         * {@link de.cuioss.git.document.store.StoreOutcome#UNAVAILABLE} while the check stays undecided.
         */
        CHECK_UNDECIDED,

        /**
         * The user saved content since the last version, so the user gives no verdict on it (GDR-FORMS-20);
         * performing the transition ends {@link FormsOutcome#SAME_PERSON}.
         */
        SAVED_CONTENT,

        /**
         * The user has given a verdict on this revision (GDR-FORMS-20); performing the transition ends
         * {@link FormsOutcome#VERDICT_GIVEN}.
         */
        VERDICT_GIVEN,

        /**
         * Fewer persons than the workflow asks approved this revision (GDR-FORMS-20); performing the transition ends
         * {@link FormsOutcome#APPROVALS_MISSING}.
         */
        APPROVALS_MISSING,

        /**
         * Somebody asks for changes on this revision (GDR-FORMS-20); performing the transition ends
         * {@link FormsOutcome#CHANGES_REQUESTED}.
         */
        CHANGES_REQUESTED;

        /**
         * What the offer says about a transition with this reason.
         *
         * @return {@link Granted#UNKNOWN} for {@link #CHECK_UNDECIDED}, {@link Granted#NO} for every other reason
         */
        public Granted granted() {
            return this == CHECK_UNDECIDED ? Granted.UNKNOWN : Granted.NO;
        }
    }

    /**
     * One transition of the current state.
     *
     * @param id        the id of the transition
     * @param to        the state the transition enters
     * @param right     the right the transition declares, or {@code null} for a transition open to every caller
     * @param stepUp    whether the transition requires identity verification (GDR-FORMS-7)
     * @param finalizes whether the transition is on the mechanism {@code finalize} and so creates a version
     * @param granted   whether the user may perform it
     * @param reason    why not, {@code null} exactly when {@code granted} is {@link Granted#YES}
     * @since 0.1
     */
    public record Entry(String id, String to, @Nullable String right, boolean stepUp, boolean finalizes,
    Granted granted, @Nullable Reason reason) {

        /**
         * Checks the components.
         *
         * @param id        the id
         * @param to        the state entered
         * @param right     the right, or {@code null}
         * @param stepUp    whether identity verification is required
         * @param finalizes whether the transition finalizes
         * @param granted   whether the user may perform it
         * @param reason    why not, or {@code null}
         * @throws NullPointerException     if {@code id}, {@code to} or {@code granted} is {@code null}
         * @throws IllegalArgumentException if {@code granted} is not what the reason says ({@link Reason#granted()}),
         *                                  {@link Granted#YES} without one
         */
        public Entry {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(to, "to");
            Objects.requireNonNull(granted, "granted");
            if (granted != (reason == null ? Granted.YES : reason.granted())) {
                throw new IllegalArgumentException("granted: not what the reason says");
            }
        }

        /**
         * Creates the entry of a transition the user may perform.
         *
         * @param id        the id
         * @param to        the state entered
         * @param right     the right, or {@code null}
         * @param stepUp    whether identity verification is required
         * @param finalizes whether the transition finalizes
         * @throws NullPointerException if {@code id} or {@code to} is {@code null}
         */
        public Entry(String id, String to, @Nullable String right, boolean stepUp, boolean finalizes) {
            this(id, to, right, stepUp, finalizes, Granted.YES, null);
        }

        /**
         * The entry of a transition of a unit.
         *
         * @param transition the transition
         * @param reason     why the user may not perform it, or {@code null} for a transition the user may perform
         * @return the entry
         * @throws NullPointerException if {@code transition} is {@code null}
         */
        public static Entry of(Transition transition, @Nullable Reason reason) {
            Objects.requireNonNull(transition, "transition");
            return new Entry(transition.id(), transition.to(), transition.right(), transition.stepUp(),
                    transition.mechanism() == Mechanism.FINALIZE, reason == null ? Granted.YES : reason.granted(),
                    reason);
        }
    }
}
