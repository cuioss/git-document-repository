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
import de.cuioss.workflow.model.Clause;
import de.cuioss.workflow.model.Form;
import de.cuioss.workflow.model.Location;
import de.cuioss.workflow.model.State;
import de.cuioss.workflow.model.StateBody;
import de.cuioss.workflow.model.Token;
import de.cuioss.workflow.model.Unit;
import de.cuioss.workflow.spi.Check;
import de.cuioss.workflow.spi.Finding;
import de.cuioss.workflow.spi.UnitLookup;
import org.jspecify.annotations.Nullable;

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
     * A transition id that another transition of the unit has, with the reserved prefix or longer than allowed. The id
     * {@value DocumentUnits#SAVE_ID} may stand in several states.
     */
    static final String TRANSITION_ID = "document.transition-id";

    /** A frozen state that is not finalized, is the start state, is left, or is entered on another mechanism. */
    static final String FROZEN_STATE = "document.frozen";

    /** A transition on intermediate-save that changes the state, requires identity verification or names persons. */
    static final String INTERMEDIATE_SAVE = "document.intermediate-save";

    /** A {@code distinct-from} that names no transition, its own or one on intermediate-save. */
    static final String DISTINCT = "document.distinct-from";

    /**
     * A {@code reopen-on-save} that names no state, a finalized one or one without the transition
     * {@value DocumentUnits#SAVE_ID}, or a save that stays finalized with it.
     */
    static final String REOPEN = "document.reopen-on-save";

    /**
     * A transition {@value DocumentUnits#SAVE_ID} that leaves its state, is on another mechanism than save, requires
     * identity verification or declares {@code distinct-from}.
     */
    static final String SAVE_ACT = "document.save";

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
                rule(DISTINCT, DocumentRules::distinct), rule(REOPEN, DocumentRules::reopen));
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
                body.accept(unit, found);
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
     * The entries of the clause {@value DocumentDialect#DISTINCT_FROM} of a transition.
     *
     * @param act a transition
     * @return the words of the clause, empty without it
     */
    static List<String> distinctFrom(Act act) {
        return clause(act.clauses(), DocumentDialect.DISTINCT_FROM)
                .map(clause -> clause.tokens().stream().map(Token::text).toList()).orElse(List.of());
    }

    /**
     * Whether an act is the transition the library adds for {@value DocumentDialect#REOPEN_ON_SAVE}: it has the
     * reserved id and stands at the place of that clause, where no text declares an act.
     *
     * @param unit a unit
     * @param act  an act of it
     * @return whether the library added the act
     */
    static boolean isReopening(Unit unit, Act act) {
        return DocumentUnits.REOPEN_ID.equals(act.id()) && clause(unit.header(), DocumentDialect.REOPEN_ON_SAVE)
                .filter(clause -> clause.location().equals(act.location())).isPresent();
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
            if (!seen.add(clause.keyword())) {
                found.at(clause.location(), "A clause stands once at its place");
            }
        }
    }

    private static void stateBody(Unit unit, Found found) {
        for (State state : unit.states()) {
            if (!(state.body() instanceof StateBody.Wait) && !(state.body() instanceof StateBody.Terminal)) {
                found.at(state.location(), "A state of a document waits for its transitions or is terminal");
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
        Set<String> seen = new HashSet<>();
        for (State state : unit.states()) {
            acts(state).stream().filter(act -> !isReopening(unit, act)).forEach(act -> transitionId(act, seen, found));
        }
    }

    /** Holds the id of one declared transition against the rule; the id of the transition save may stand again. */
    private static void transitionId(Act act, Set<String> seen, Found found) {
        if (act.id().startsWith(DocumentUnits.RESERVED_ID_PREFIX)) {
            found.at(act.location(), "The prefix of the id of a transition is reserved");
        }
        if (act.id().length() > DocumentUnits.MAX_NAME_LENGTH) {
            found.at(act.location(), "The id of a transition is too long");
        }
        if (!DocumentUnits.SAVE_ID.equals(act.id()) && !seen.add(act.id())) {
            found.at(act.location(), "The id of a transition is unique in the unit");
        }
    }

    private static void saveAct(Unit unit, Found found) {
        Map<String, State> states = statesById(unit);
        for (State state : unit.states()) {
            for (Act act : acts(state)) {
                if (!DocumentUnits.SAVE_ID.equals(act.id())) {
                    continue;
                }
                String target = target(act, state);
                if (!target.equals(state.id()) || mechanism(act, isFinalized(states, target)) != Mechanism.SAVE) {
                    found.at(act.location(), "The transition save stays in its state on the mechanism save");
                }
                if (stepUp(act, Mechanism.SAVE) || clause(act.clauses(), DocumentDialect.DISTINCT_FROM).isPresent()) {
                    found.at(act.location(),
                            "The transition save requires no identity verification and declares no distinct-from");
                }
            }
        }
    }

    /**
     * The transition {@value DocumentUnits#SAVE_ID} of a state, which saves the content of a document in it.
     *
     * @param state a state
     * @return the act, or empty for a state that offers none
     */
    static Optional<Act> saveOf(State state) {
        return acts(state).stream().filter(act -> DocumentUnits.SAVE_ID.equals(act.id())).findFirst();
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
                if (!distinctFrom(act).isEmpty()) {
                    found.at(act.location(), "An intermediate-save names no person");
                }
            }
        }
    }

    private static void distinct(Unit unit, Found found) {
        Map<String, Mechanism> mechanisms = mechanismsById(unit);
        boolean reopens = clause(unit.header(), DocumentDialect.REOPEN_ON_SAVE).isPresent();
        for (State state : unit.states()) {
            for (Act act : acts(state)) {
                distinctFrom(act).stream()
                        .filter(id -> !Transition.Distinct.EVERY_EDITOR.equals(id))
                        .filter(id -> !(reopens && DocumentUnits.REOPEN_ID.equals(id)))
                        .forEach(id -> listed(act, id, mechanisms.get(id), found));
            }
        }
    }

    /** The mechanism of every transition of a unit by its id, of the first one for an id that stands twice. */
    private static Map<String, Mechanism> mechanismsById(Unit unit) {
        Map<String, State> states = statesById(unit);
        Map<String, Mechanism> mechanisms = new HashMap<>();
        for (State state : unit.states()) {
            for (Act act : acts(state)) {
                mechanisms.putIfAbsent(act.id(), mechanism(act, isFinalized(states, target(act, state))));
            }
        }
        return mechanisms;
    }

    /** Holds one id a {@code distinct-from} lists against the transitions of the unit. */
    private static void listed(Act act, String id, @Nullable Mechanism listed, Found found) {
        if (listed == null) {
            found.at(act.location(), "A distinct-from names a transition of the unit");
        } else if (id.equals(act.id())) {
            found.at(act.location(), "A distinct-from names another transition");
        } else if (listed == Mechanism.INTERMEDIATE_SAVE) {
            found.at(act.location(), "A distinct-from names a transition that a commit records");
        }
    }

    private static void reopen(Unit unit, Found found) {
        Optional<Clause> declared = clause(unit.header(), DocumentDialect.REOPEN_ON_SAVE);
        if (declared.isEmpty()) {
            return;
        }
        Clause clause = declared.get();
        Map<String, State> states = statesById(unit);
        String target = DocumentDialect.text(clause);
        if (!states.containsKey(target)) {
            found.at(clause.location(), "The clause names a state of the unit");
        } else if (isFinalized(states, target)) {
            found.at(clause.location(), "The clause names a state that is not finalized");
        } else if (saveOf(states.get(target)).isEmpty()) {
            found.at(clause.location(), "The clause names a state that offers the transition save");
        }
        for (State state : unit.states()) {
            for (Act act : acts(state)) {
                String entered = target(act, state);
                if (!isReopening(unit, act) && isMarked(state, DocumentDialect.FINALIZED)
                        && isFinalized(states, entered)
                        && mechanism(act, true) == Mechanism.SAVE) {
                    found.at(act.location(), "With the clause, a save of a finalized document reopens it");
                }
            }
        }
    }
}
