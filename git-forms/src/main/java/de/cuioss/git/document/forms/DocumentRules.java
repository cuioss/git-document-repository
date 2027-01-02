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
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiConsumer;


import de.cuioss.workflow.model.Act;
import de.cuioss.workflow.model.ArgValue;
import de.cuioss.workflow.model.Clause;
import de.cuioss.workflow.model.Form;
import de.cuioss.workflow.model.Location;
import de.cuioss.workflow.model.Route;
import de.cuioss.workflow.model.State;
import de.cuioss.workflow.model.StateBody;
import de.cuioss.workflow.model.Unit;
import de.cuioss.workflow.spi.Check;
import de.cuioss.workflow.spi.Finding;
import de.cuioss.workflow.spi.UnitLookup;

/**
 * The rules of {@link DocumentDialect} that the verifier of the engine holds a unit against, beside its own
 * (GDR-FORMS-5, GDR-FORMS-7, GDR-FORMS-17, GDR-FORMS-18, GDR-FORMS-20), and how the clauses of a unit are read.
 * <p>
 * Every rule has an id that starts with {@code document.}; a finding carries the rule and the place of the state, the
 * transition or the clause that breaks it. The message of a finding is for the tools of the engine; a detail of this
 * library names the place and the rule only (GDR-NFR-3).
 */
final class DocumentRules {

    /** A clause that stands more than once at its place. */
    static final String CLAUSE_ONCE = "document.clause-once";

    /** A state that neither waits for transitions nor is terminal. */
    static final String STATE_BODY = "document.state-body";

    /** A transition with parameters, of another form than {@code noop}, or with a condition. */
    static final String TRANSITION_FORM = "document.transition-form";

    /** A unit that declares an entry, an exit or an input, or a transition that leads to no state of the unit. */
    static final String ROUTE_TARGET = "document.route-target";

    /**
     * A transition id that another transition of the unit or its review has, with the reserved prefix
     * {@value DocumentUnits#RESERVED_ID_PREFIX} or longer than allowed. The id
     * {@value DocumentUnits#SAVE_ID} may stand in several states.
     */
    static final String TRANSITION_ID = "document.transition-id";

    /** A frozen state that is not finalized, is the start state, is left, or is entered on another mechanism. */
    static final String FROZEN_STATE = "document.frozen";

    /** A transition on intermediate-save that changes the state, or requires identity verification. */
    static final String INTERMEDIATE_SAVE = "document.intermediate-save";

    /**
     * A transition {@value DocumentUnits#SAVE_ID} that leaves its state without reopening a finalized one, stays in a
     * finalized one, is on another mechanism than save or requires identity verification; and a reopening ({@value
     * DocumentDialect#REOPEN_ACTION}) by another transition, of a state that is not finalized or frozen, or into one
     * that is finalized or offers no transition {@value DocumentUnits#SAVE_ID}.
     */
    static final String SAVE_ACT = "document.save";

    /**
     * A second state that calls the review, a call marked finalized or frozen, with a condition, or whose ends lead
     * to other states than a finalized and a not finalized one; a {@value DocumentDialect#REVIEW_RIGHT} on another
     * state; and, in a unit that calls the review, another transition that finalizes a document.
     */
    static final String REVIEW = "document.review";

    private DocumentRules() {
    }

    /**
     * The rules, in the order the verifier runs them.
     *
     * @return the rules of the dialect
     */
    static List<Check> all() {
        return List.of(rule(CLAUSE_ONCE, DocumentRules::clauseOnce), rule(STATE_BODY, DocumentRules::stateBody),
                rule(TRANSITION_FORM, DocumentRules::transitionForm), rule(ROUTE_TARGET, DocumentRules::routeTarget),
                rule(TRANSITION_ID, DocumentRules::transitionId), rule(SAVE_ACT, DocumentRules::saveAct),
                rule(FROZEN_STATE, DocumentRules::frozen), rule(INTERMEDIATE_SAVE, DocumentRules::intermediateSave),
                rule(REVIEW, DocumentRules::review));
    }

    private static Check rule(String id, BiConsumer<Unit, Found> body) {
        return new Check() {

            @Override
            public String rule() {
                return id;
            }

            @Override
            public List<Finding> check(Unit unit, UnitLookup units) {
                Found found = new Found(id);
                if (DocumentDialect.SCOPE.equals(unit.scope())) {
                    body.accept(unit, found);
                }
                return found.findings;
            }
        };
    }

    /** The findings of one rule on one unit. */
    private static final class Found {

        private final String rule;
        private final List<Finding> findings = new ArrayList<>();

        Found(String rule) {
            this.rule = rule;
        }

        void at(Location location, String message) {
            findings.add(Finding.error(rule, location, message));
        }
    }

    /**
     * The transitions of a state: the acts of a state that waits, none of any other state.
     *
     * @param state a state
     * @return its acts, in the order of the text
     */
    static List<Act> acts(State state) {
        return state.body() instanceof StateBody.Wait(List<Act> acts) ? acts : List.of();
    }

    /**
     * The clause of a keyword among clauses.
     *
     * @param clauses the clauses of a place
     * @param keyword the keyword
     * @return the first clause of the keyword, or empty
     */
    static Optional<Clause> clause(List<Clause> clauses, String keyword) {
        return clauses.stream().filter(clause -> clause.keyword().equals(keyword)).findFirst();
    }

    /**
     * The value of a clause among clauses.
     *
     * @param clauses the clauses of a place
     * @param keyword the keyword
     * @return the text of the first clause of the keyword ({@link DocumentDialect#text}), or empty
     */
    static Optional<String> value(List<Clause> clauses, String keyword) {
        return clause(clauses, keyword).map(DocumentDialect::text);
    }

    /**
     * Whether a state carries a clause that is its keyword alone.
     *
     * @param state   a state
     * @param keyword {@value DocumentDialect#FINALIZED} or {@value DocumentDialect#FROZEN}
     * @return whether the state carries it
     */
    static boolean isMarked(State state, String keyword) {
        return clause(state.clauses(), keyword).isPresent();
    }

    /**
     * The state a transition enters: the target of its first route. A verified transition has exactly one route, that
     * of the one outcome of its action.
     *
     * @param act   a transition
     * @param state the state it leaves, which a transition without a route stays in
     * @return the id of the state
     */
    static String target(Act act, State state) {
        return act.routes().isEmpty() ? state.id() : act.routes().getFirst().target();
    }

    /**
     * The mechanism of a transition: that of its clause, else {@code finalize} into a state marked
     * {@value DocumentDialect#FINALIZED} and {@code save} into every other.
     *
     * @param act       a transition
     * @param finalized whether the state it enters is marked {@value DocumentDialect#FINALIZED}
     * @return the mechanism
     */
    static Mechanism mechanism(Act act, boolean finalized) {
        return value(act.clauses(), DocumentDialect.MECHANISM).flatMap(Mechanism::fromFileName)
                .orElseGet(() -> Transition.defaultMechanism(finalized));
    }

    /**
     * Whether a transition requires identity verification: what its clause says, else whether its mechanism is
     * {@code finalize}.
     *
     * @param act       a transition
     * @param mechanism its mechanism
     * @return whether it requires identity verification
     */
    static boolean stepUp(Act act, Mechanism mechanism) {
        return value(act.clauses(), DocumentDialect.STEP_UP).map(DocumentDialect.YES::equals)
                .orElseGet(() -> Transition.defaultStepUp(mechanism));
    }

    /**
     * The call of the review of a state.
     *
     * @param state a state
     * @return the call, or empty for a state that calls none
     */
    static Optional<StateBody.Call> call(State state) {
        return state.body() instanceof StateBody.Call call ? Optional.of(call) : Optional.empty();
    }

    /**
     * The state a call leads to when the review ends.
     *
     * @param call the call
     * @param exit {@value ReviewUnit#FINALIZED} or {@value ReviewUnit#WITHDRAWN}
     * @return the id of the state, or empty for an end that is not routed
     */
    static Optional<String> target(StateBody.Call call, String exit) {
        return call.routes().stream().filter(route -> route.outcome().equals(exit)).map(Route::target).findFirst();
    }

    /**
     * The approvals a call of the review asks.
     *
     * @param call the call
     * @return the number, {@code 0} for a call the verifier refuses
     */
    static int approvals(StateBody.Call call) {
        return call.args().get(ReviewUnit.APPROVALS) instanceof ArgValue.IntValue(int approvals) ? approvals : 0;
    }

    /**
     * Whether an act reopens a finalized document (GDR-FORMS-18).
     *
     * @param act a transition
     * @return whether it runs the action {@value DocumentDialect#REOPEN_ACTION}
     */
    static boolean isReopening(Act act) {
        return DocumentDialect.REOPEN_ACTION.equals(act.action().id());
    }

    private static Map<String, State> statesById(Unit unit) {
        Map<String, State> states = new HashMap<>();
        unit.states().forEach(state -> states.putIfAbsent(state.id(), state));
        return states;
    }

    private static boolean isFinalized(Map<String, State> states, String id) {
        State state = states.get(id);
        return state != null && isMarked(state, DocumentDialect.FINALIZED);
    }

    private static boolean isFrozen(Map<String, State> states, String id) {
        State state = states.get(id);
        return state != null && isMarked(state, DocumentDialect.FROZEN);
    }

    private static void clauseOnce(Unit unit, Found found) {
        repeated(unit.header(), found);
        for (State state : unit.states()) {
            repeated(state.clauses(), found);
            acts(state).forEach(act -> repeated(act.clauses(), found));
        }
    }

    private static void repeated(List<Clause> clauses, Found found) {
        Set<String> seen = new HashSet<>();
        for (Clause clause : clauses) {
            // the rights of a review stand once per act
            String place = DocumentDialect.REVIEW_RIGHT.equals(clause.keyword())
                    ? clause.keyword() + " " + DocumentDialect.text(clause).split(" ", -1)[0] : clause.keyword();
            if (!seen.add(place)) {
                found.at(clause.location(), "A clause stands once at its place");
            }
        }
    }

    private static void stateBody(Unit unit, Found found) {
        for (State state : unit.states()) {
            boolean reviews = call(state).filter(call -> ReviewUnit.ID.equals(call.unit())).isPresent();
            if (!reviews && !(state.body() instanceof StateBody.Wait)
                    && !(state.body() instanceof StateBody.Terminal)) {
                found.at(state.location(),
                        "A state of a document waits for its transitions, calls the review or is terminal");
            }
        }
    }

    private static void transitionForm(Unit unit, Found found) {
        for (State state : unit.states()) {
            for (Act act : acts(state)) {
                boolean guarded = act.guard() != null || act.routes().stream().anyMatch(route -> route.guard() != null);
                if (act.form() != Form.NOOP || !act.parameters().isEmpty() || guarded) {
                    found.at(act.location(), "A transition takes no parameters and has no condition");
                }
            }
        }
    }

    private static void routeTarget(Unit unit, Found found) {
        if (!unit.entries().isEmpty() || !unit.exits().isEmpty() || !unit.inputs().isEmpty()) {
            found.at(unit.location(), "A unit of a document declares no entry, no exit and no input");
        }
        Map<String, State> states = statesById(unit);
        for (State state : unit.states()) {
            for (Act act : acts(state)) {
                if (!states.containsKey(target(act, state))) {
                    found.at(act.location(), "A transition leads to a state of the unit");
                }
            }
        }
    }

    private static void transitionId(Unit unit, Found found) {
        // the acts of the review are transitions of the unit that calls it
        Set<String> seen = new HashSet<>(unit.states().stream().anyMatch(state -> call(state).isPresent())
                ? ReviewUnit.ACTS : List.of());
        for (State state : unit.states()) {
            acts(state).forEach(act -> transitionId(act, seen, found));
        }
    }

    /** Holds the id of one declared transition against the rule; the id of the transition save may stand again. */
    private static void transitionId(Act act, Set<String> seen, Found found) {
        if (act.id().length() > DocumentUnits.MAX_NAME_LENGTH) {
            found.at(act.location(), "The id of a transition is too long");
        }
        if (act.id().startsWith(DocumentUnits.RESERVED_ID_PREFIX)) {
            found.at(act.location(), "The prefix of the id of a transition is reserved");
        }
        if (!DocumentUnits.SAVE_ID.equals(act.id()) && !seen.add(act.id())) {
            found.at(act.location(), "The id of a transition is unique in the unit");
        }
    }

    private static void saveAct(Unit unit, Found found) {
        Map<String, State> states = statesById(unit);
        for (State state : unit.states()) {
            for (Act act : acts(state)) {
                if (isReopening(act)) {
                    reopening(states, state, act, found);
                } else if (DocumentUnits.SAVE_ID.equals(act.id())) {
                    plainSave(states, state, act, found);
                }
                if (DocumentUnits.SAVE_ID.equals(act.id()) && stepUp(act, Mechanism.SAVE)) {
                    found.at(act.location(), "The transition save requires no identity verification");
                }
            }
        }
    }

    /** Holds a transition save that does not reopen a document against the rule. */
    private static void plainSave(Map<String, State> states, State state, Act act, Found found) {
        if (isMarked(state, DocumentDialect.FINALIZED)) {
            found.at(act.location(), "The transition save of a finalized state reopens the document");
            return;
        }
        String target = target(act, state);
        if (!target.equals(state.id()) || mechanism(act, isFinalized(states, target)) != Mechanism.SAVE) {
            found.at(act.location(), "The transition save stays in its state on the mechanism save");
        }
    }

    /** Holds a transition that reopens a document against the rule, and the other saves of the state it leaves. */
    private static void reopening(Map<String, State> states, State state, Act act, Found found) {
        if (!DocumentUnits.SAVE_ID.equals(act.id())) {
            found.at(act.location(), "Only the transition save reopens a document");
        }
        if (!isMarked(state, DocumentDialect.FINALIZED) || isMarked(state, DocumentDialect.FROZEN)) {
            found.at(act.location(), "Only a document in a finalized state that is not frozen is reopened");
        }
        String target = target(act, state);
        State entered = states.get(target);
        if (isFinalized(states, target) || entered == null || !offersSave(entered)) {
            found.at(act.location(), "A document is reopened into a state in which its content is saved");
        }
        if (mechanism(act, false) != Mechanism.SAVE) {
            found.at(act.location(), "A document is reopened on the mechanism save");
        }
        for (Act other : acts(state)) {
            if (other != act && isFinalized(states, target(other, state)) && mechanism(other, true) == Mechanism.SAVE) {
                found.at(other.location(), "A save of a finalized document reopens it");
            }
        }
    }

    /** Whether the content of a document is saved in a state: by a transition of the state or of its review. */
    private static boolean offersSave(State state) {
        return call(state).isPresent()
                || acts(state).stream().anyMatch(act -> DocumentUnits.SAVE_ID.equals(act.id()));
    }

    private static void frozen(Unit unit, Found found) {
        Map<String, State> states = statesById(unit);
        for (State state : unit.states()) {
            boolean frozen = isMarked(state, DocumentDialect.FROZEN);
            if (frozen && !isMarked(state, DocumentDialect.FINALIZED)) {
                found.at(state.location(), "Only a finalized state is frozen");
            }
            if (frozen && state.id().equals(unit.start())) {
                found.at(state.location(), "The start state is not frozen");
            }
            for (Act act : acts(state)) {
                String target = target(act, state);
                if (frozen) {
                    found.at(act.location(), "No transition leaves a frozen state");
                } else if (isFrozen(states, target)
                        && mechanism(act, isFinalized(states, target)) != Mechanism.FINALIZE) {
                    found.at(act.location(), "A frozen state is entered on finalize");
                }
            }
        }
    }

    private static void intermediateSave(Unit unit, Found found) {
        Map<String, State> states = statesById(unit);
        for (State state : unit.states()) {
            for (Act act : acts(state)) {
                String target = target(act, state);
                if (mechanism(act, isFinalized(states, target)) != Mechanism.INTERMEDIATE_SAVE) {
                    continue;
                }
                if (!target.equals(state.id())) {
                    found.at(act.location(), "An intermediate-save keeps the state");
                }
                if (stepUp(act, Mechanism.INTERMEDIATE_SAVE)) {
                    found.at(act.location(), "An intermediate-save requires no identity verification");
                }
            }
        }
    }

    private static void review(Unit unit, Found found) {
        Map<String, State> states = statesById(unit);
        boolean called = false;
        for (State state : unit.states()) {
            Optional<StateBody.Call> call = call(state);
            if (call.isEmpty()) {
                clause(state.clauses(), DocumentDialect.REVIEW_RIGHT).ifPresent(right -> found.at(right.location(),
                        "The right of an act of the review stands on the state that calls it"));
                continue;
            }
            if (called) {
                found.at(state.location(), "One state of a unit calls the review");
            }
            called = true;
            called(states, state, call.get(), found);
        }
        if (called) {
            finalizedOtherwise(unit, states, found);
        }
    }

    /** Holds one call of the review against the rule. */
    private static void called(Map<String, State> states, State state, StateBody.Call call, Found found) {
        if (isMarked(state, DocumentDialect.FINALIZED) || isMarked(state, DocumentDialect.FROZEN)) {
            found.at(state.location(), "A document in review is not finalized");
        }
        if (call.routes().stream().anyMatch(route -> route.guard() != null)) {
            found.at(state.location(), "The ends of the review have no condition");
        }
        if (target(call, ReviewUnit.FINALIZED).filter(target -> !isFinalized(states, target)).isPresent()) {
            found.at(state.location(), "A finalized review leads to a finalized state");
        }
        if (target(call, ReviewUnit.WITHDRAWN).filter(target -> target.equals(state.id())
                || !states.containsKey(target) || isFinalized(states, target)).isPresent()) {
            found.at(state.location(), "A withdrawn review leads to another state that is not finalized");
        }
    }

    /**
     * Refuses the transitions of a unit with a review that finalize a document past it: also a review that asks no
     * approval holds a request for changes against the finalize.
     */
    private static void finalizedOtherwise(Unit unit, Map<String, State> states, Found found) {
        for (State state : unit.states()) {
            if (isMarked(state, DocumentDialect.FINALIZED)) {
                continue;
            }
            for (Act act : acts(state)) {
                boolean finalized = isFinalized(states, target(act, state));
                if (finalized || mechanism(act, false) == Mechanism.FINALIZE) {
                    found.at(act.location(), "Only the review finalizes a document");
                }
            }
        }
    }
}
