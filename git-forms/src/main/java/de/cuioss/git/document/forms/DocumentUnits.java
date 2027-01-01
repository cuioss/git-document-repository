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

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.store.Membership;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.TypedLink;
import de.cuioss.workflow.dsl.Parsed;
import de.cuioss.workflow.dsl.UnitParser;
import de.cuioss.workflow.model.Act;
import de.cuioss.workflow.model.ActionCall;
import de.cuioss.workflow.model.Clause;
import de.cuioss.workflow.model.Event;
import de.cuioss.workflow.model.Form;
import de.cuioss.workflow.model.Instance;
import de.cuioss.workflow.model.Location;
import de.cuioss.workflow.model.Route;
import de.cuioss.workflow.model.State;
import de.cuioss.workflow.model.StateBody;
import de.cuioss.workflow.model.Token;
import de.cuioss.workflow.model.Unit;
import de.cuioss.workflow.runtime.Invocation;
import de.cuioss.workflow.runtime.Migrated;
import de.cuioss.workflow.runtime.Offered;
import de.cuioss.workflow.runtime.Refusal;
import de.cuioss.workflow.runtime.Runtime;
import de.cuioss.workflow.runtime.Step;
import de.cuioss.workflow.spi.Finding;
import de.cuioss.workflow.spi.Grant;
import de.cuioss.workflow.verify.Verification;
import de.cuioss.workflow.verify.Verifier;
import org.jspecify.annotations.Nullable;

/**
 * The verified unit of the workflow engine that holds the states and the transitions of a kind of document
 * (GDR-FORMS-5, GDR-FORMS-7, GDR-FORMS-17, GDR-FORMS-18, GDR-FORMS-20, ADR-0019), read from its text in the dialect
 * {@link DocumentDialect}.
 * <p>
 * The start state of the unit is the initial state of a document. A transition is an act of a state; its id is unique
 * in the unit and is written into the commit of the transition (GDR-FORMS-5), so it is at most
 * {@value #MAX_NAME_LENGTH} characters. The one id that may stand in several states, once in each, is
 * {@value #SAVE_ID}: the transition that saves the content of a document in its state. It stays in that state on the
 * mechanism {@code save}, and its right is the right a caller needs to change the content there ({@link #save}). A
 * right stands on a transition only; a state carries none. An id that starts with {@value #RESERVED_ID_PREFIX} is
 * reserved for the transitions the library defines itself. With the clause {@value DocumentDialect#REOPEN_ON_SAVE}
 * the unit has the transition {@value #REOPEN_ID} from every state marked {@value DocumentDialect#FINALIZED} and not
 * {@value DocumentDialect#FROZEN} into the state the clause names, on {@code save}, without identity verification and
 * with the right of the transition {@value #SAVE_ID} of the state it enters; no text declares it.
 * {@link #defaultUnits()} is the default workflow of GDR-FORMS-5.
 * <p>
 * The text is read by the parser of the engine and held against the rules of its verifier and of the dialect, with
 * the transition of {@value DocumentDialect#REOPEN_ON_SAVE} in place, so a state that only this transition enters is
 * reached. A text they do not accept is the passed-on {@link StoreOutcome#MALFORMED}: a file larger than
 * {@value #MAX_FILE_BYTES} bytes or not UTF-8, a text the parser refuses (a word or a clause the dialect does not
 * have, an id twice, a clause at a place it does not stand at), a unit the verifier refuses (a state that is never
 * reached or without a body, a route to a state the unit does not have, an outcome that is not routed) and a unit
 * that breaks a rule of the dialect ({@code document.clause}: a clause whose words are not of its form;
 * {@code document.clause-once}; {@code document.state-body}: a state that neither waits for transitions nor is
 * terminal; {@code document.transition-form}: a transition with parameters, of another form than {@code noop} or
 * with a condition; {@code document.route-target}: an entry, an exit or an input of the unit, or a transition that
 * leads to no state of it;
 * {@code document.transition-id}: an id another transition has, with the reserved prefix or too long;
 * {@code document.save}: a transition {@value #SAVE_ID} that leaves its state, is on another mechanism than
 * {@code save}, requires identity verification or declares {@code distinct-from};
 * {@code document.frozen}: a frozen state that is not finalized, is the start state, is left, or is entered on
 * another mechanism than {@code finalize}; {@code document.intermediate-save}: a transition on
 * {@code intermediate-save} that changes the state, requires identity verification or declares
 * {@value DocumentDialect#DISTINCT_FROM}; {@code document.distinct-from}: an entry that names no transition of the
 * unit, the transition itself or one on {@code intermediate-save}; {@code document.reopen-on-save}: a clause that
 * names no state, a finalized one or one without the transition {@value #SAVE_ID}, and with it a transition on
 * {@code save} from a finalized state into a finalized one). The detail names the file, the line and the column of each finding and its rule
 * ({@code workflows/approval.cwf:12:5: document.frozen}), never a word of the text (GDR-NFR-3). The units are
 * immutable and may serve every thread.
 *
 * @since 0.1
 */
public final class DocumentUnits {

    /** The largest unit text the loader reads, in bytes (1 MiB), the bound of the other files of the configuration. */
    public static final int MAX_FILE_BYTES = KindConfiguration.MAX_FILE_BYTES;

    /** The prefix of a transition id that is reserved for the transitions the library defines itself. */
    public static final String RESERVED_ID_PREFIX = "gdr-";

    /**
     * The id of the transition the library defines for a unit with {@value DocumentDialect#REOPEN_ON_SAVE}
     * (GDR-FORMS-18): from a state marked {@value DocumentDialect#FINALIZED} and not {@value DocumentDialect#FROZEN}
     * into the state the clause names. No text declares it. {@link DocumentTransitions} writes the trailer
     * {@code Transition: gdr-reopen} for this transition only. The trailer alone proves no more than any other: a
     * caller of {@code StoreWriter} can write it as well, through {@code Attestation.operation}.
     */
    public static final String REOPEN_ID = RESERVED_ID_PREFIX + "reopen";

    /**
     * The id of the transition that saves the content of a document in its state (GDR-FORMS-5): an act that stays in
     * its state on the mechanism {@code save}. It may stand once in each state.
     */
    public static final String SAVE_ID = "save";

    /** The longest id of a transition, in characters. */
    public static final int MAX_NAME_LENGTH = 255;

    /** The most findings a detail names. */
    private static final int MAX_FINDINGS = 5;

    private static final String STATE = "state";

    private static final String DEFAULT_PATH = "default workflow";

    private static final String DEFAULT_TEXT = """
            ---
            type: document
            ---
            workflow default version 1 format 1
            scope document
            start draft

            state draft
                link next save [noop] ()
                    mechanism save
                    do doc.perform
                        performed -> draft
                link next edit [noop] ()
                    mechanism intermediate-save
                    do doc.perform
                        performed -> draft
                link next submit [noop] ()
                    do doc.perform
                        performed -> review

            state review
                link next save [noop] ()
                    mechanism save
                    do doc.perform
                        performed -> review
                link next approve [noop] ()
                    do doc.perform
                        performed -> approved
                link next rework [noop] ()
                    do doc.perform
                        performed -> draft

            state approved
                finalized
                link next revise [noop] ()
                    do doc.perform
                        performed -> draft
                link next supersede [noop] ()
                    do doc.perform
                        performed -> superseded

            state superseded terminal superseded success
                finalized
            """;

    /** The subject of every step: the dialect has no condition that reads one. */
    private static final Object SUBJECT = new Object();

    private static final DocumentUnits DEFAULT = Objects.requireNonNull(
            parse(DEFAULT_PATH, DEFAULT_TEXT.getBytes(StandardCharsets.UTF_8)).value(), "the default unit");

    private final Unit declared;
    private final Unit effective;
    private final Runtime<Object, Object> runtime;
    private final Map<String, Marks> statesByName;
    private final @Nullable String reopenState;
    private final @Nullable String reopenRight;
    private final List<Transition> declaredTransitions;
    private final Map<Place, List<Clause>> transitionClauses;

    private DocumentUnits(Unit declared, Unit effective, Runtime<Object, Object> runtime) {
        this.declared = declared;
        this.effective = effective;
        this.runtime = runtime;
        Map<String, Marks> states = new LinkedHashMap<>();
        for (State state : declared.states()) {
            states.put(state.id(), new Marks(DocumentRules.isMarked(state, DocumentDialect.FINALIZED),
                    DocumentRules.isMarked(state, DocumentDialect.FROZEN),
                    DocumentRules.value(state.clauses(), DocumentDialect.NOTIFIED).map(DocumentUnits::membership)
                            .orElse(null), state.clauses()));
        }
        this.statesByName = states;
        this.reopenState = DocumentRules.value(declared.header(), DocumentDialect.REOPEN_ON_SAVE).orElse(null);
        this.reopenRight = reopenRight(declared).map(DocumentDialect::text).orElse(null);
        List<Transition> transitions = new ArrayList<>();
        Map<Place, List<Clause>> clauses = new LinkedHashMap<>();
        for (State state : declared.states()) {
            for (Act act : DocumentRules.acts(state)) {
                String target = DocumentRules.target(act, state);
                Mechanism mechanism = DocumentRules.mechanism(act, states.get(target).finalized());
                List<String> listed = DocumentRules.distinctFrom(act);
                Transition.Distinct distinct = listed.isEmpty() ? Transition.Distinct.NONE
                        : new Transition.Distinct(
                        listed.stream().filter(id -> !Transition.Distinct.EVERY_EDITOR.equals(id)).distinct()
                                .toList(),
                        listed.contains(Transition.Distinct.EVERY_EDITOR));
                transitions.add(new Transition(act.id(), state.id(), target, mechanism,
                        DocumentRules.stepUp(act, mechanism),
                        DocumentRules.value(act.clauses(), DocumentDialect.RIGHT).orElse(null), distinct));
                clauses.put(new Place(state.id(), act.id()), act.clauses());
            }
        }
        this.declaredTransitions = List.copyOf(transitions);
        this.transitionClauses = clauses;
    }

    /**
     * The default workflow (GDR-FORMS-5): {@code draft}, {@code review}, {@code approved} and {@code superseded},
     * the last two marked {@value DocumentDialect#FINALIZED}, with the transitions {@value #SAVE_ID} (in
     * {@code draft} and in {@code review}), {@code edit} (an {@code intermediate-save} in {@code draft}),
     * {@code submit}, {@code approve}, {@code rework}, {@code revise} and {@code supersede}. No transition declares a
     * right.
     *
     * @return the default unit
     */
    public static DocumentUnits defaultUnits() {
        return DEFAULT;
    }

    /**
     * The text of the default unit, as {@link #defaultUnits()} reads it.
     *
     * @return the unit text
     */
    static String defaultText() {
        return DEFAULT_TEXT;
    }

    /**
     * Reads a unit text in the dialect of the library.
     *
     * @param path    the path of the file, named in the detail of a refusal
     * @param content the content of the file
     * @return {@link FormsOutcome#OK} with the units, or the passed-on {@link StoreOutcome#MALFORMED}
     * @throws NullPointerException if an argument is {@code null}
     */
    public static FormsResult<DocumentUnits> parse(String path, byte[] content) {
        return parse(path, content, DocumentDialect.standard());
    }

    /**
     * Reads a unit text in a dialect, the one of the library or one an application extended.
     *
     * @param path    the path of the file, named in the detail of a refusal
     * @param content the content of the file
     * @param dialect the dialect
     * @return {@link FormsOutcome#OK} with the units, or the passed-on {@link StoreOutcome#MALFORMED}
     * @throws NullPointerException if an argument is {@code null}
     */
    public static FormsResult<DocumentUnits> parse(String path, byte[] content, DocumentDialect dialect) {
        Objects.requireNonNull(path, "path");
        Objects.requireNonNull(content, "content");
        Objects.requireNonNull(dialect, "dialect");
        if (content.length > MAX_FILE_BYTES) {
            return malformed(path + ": too large, more than " + MAX_FILE_BYTES + " bytes");
        }
        String text = YamlReader.decodeUtf8(content);
        if (text == null) {
            return malformed(path + ": not UTF-8");
        }
        Parsed parsed = UnitParser.parse(path, text, dialect.engine());
        if (!(parsed instanceof Parsed.Ready(Unit unit, var _))) {
            return malformed(places(parsed.findings()));
        }
        Unit effective = reopening(unit);
        return switch (Verifier.verify(List.of(effective), dialect.engine())) {
            case Verification.Verified verified -> FormsResult.ok(
                    new DocumentUnits(unit, effective, Runtime.of(verified.units(), dialect.engine())));
            case Verification.Refused refused -> malformed(places(refused.findings()));
        };
    }

    /** The places and the rules of findings, as the detail of a refusal names them. */
    private static String places(List<Finding> findings) {
        List<String> places = findings.stream().limit(MAX_FINDINGS)
                .map(finding -> finding.resource() + ":" + finding.line() + ":" + finding.column() + ": "
                        + finding.rule())
                .toList();
        return String.join("; ", places) + (findings.size() > MAX_FINDINGS ? "; and further findings" : "");
    }

    /**
     * The unit with the transition {@value #REOPEN_ID} in every state marked {@value DocumentDialect#FINALIZED} and
     * not {@value DocumentDialect#FROZEN}, for a unit with the clause {@value DocumentDialect#REOPEN_ON_SAVE}; the
     * unit itself without it. The added act stands at the place of the clause and carries the right of the transition
     * {@value #SAVE_ID} of the state the clause names.
     */
    private static Unit reopening(Unit unit) {
        Optional<Clause> clause = DocumentRules.clause(unit.header(), DocumentDialect.REOPEN_ON_SAVE);
        if (clause.isEmpty()) {
            return unit;
        }
        Location place = clause.get().location();
        String target = DocumentDialect.text(clause.get());
        List<State> states = new ArrayList<>();
        for (State state : unit.states()) {
            boolean reopened = DocumentRules.isMarked(state, DocumentDialect.FINALIZED)
                    && !DocumentRules.isMarked(state, DocumentDialect.FROZEN)
                    && (state.body() instanceof StateBody.Wait || state.body() instanceof StateBody.Terminal);
            if (!reopened) {
                states.add(state);
                continue;
            }
            List<Clause> clauses = new ArrayList<>();
            clauses.add(new Clause(DocumentDialect.MECHANISM,
                    List.of(new Token(Mechanism.SAVE.fileName(), place)), place));
            clauses.add(new Clause(DocumentDialect.STEP_UP, List.of(new Token(DocumentDialect.NO, place)), place));
            reopenRight(unit).ifPresent(clauses::add);
            List<Act> acts = new ArrayList<>(DocumentRules.acts(state));
            acts.add(new Act(DocumentDialect.RELATION, Form.NOOP, REOPEN_ID, List.of(), null,
                    new ActionCall(DocumentDialect.ACTION, Map.of(), place),
                    List.of(new Route(DocumentDialect.OUTCOME, target, null, List.of(), place)), clauses, place));
            states.add(new State(state.id(), new StateBody.Wait(acts), state.clauses(), state.location(),
                    state.lastLine()));
        }
        return new Unit(unit.ref(), unit.format(), unit.headerLine(), unit.verbatim(), unit.scope(), unit.type(),
                unit.frontmatter(), unit.header(), unit.inputs(), unit.entries(), unit.exits(), unit.start(), states,
                unit.migrations(), unit.location(), unit.startsAt());
    }

    /**
     * The clause {@value DocumentDialect#RIGHT} of the transition {@value #SAVE_ID} of the state a unit reopens into.
     *
     * @return the clause, or empty for a unit without {@value DocumentDialect#REOPEN_ON_SAVE}, for a state the unit
     *         does not have or that offers no such transition, and for a transition without a right
     */
    private static Optional<Clause> reopenRight(Unit unit) {
        Optional<String> target = DocumentRules.value(unit.header(), DocumentDialect.REOPEN_ON_SAVE);
        return unit.states().stream().filter(state -> target.filter(state.id()::equals).isPresent()).findFirst()
                .flatMap(DocumentRules::saveOf)
                .flatMap(save -> DocumentRules.clause(save.clauses(), DocumentDialect.RIGHT));
    }

    /** The team and the role of a clause {@value DocumentDialect#NOTIFIED}, the role alone when it has no other form. */
    private static @Nullable Membership membership(String text) {
        String[] segments = text.split("/", -1);
        int team = nameLength(segments, 0);
        int role = nameLength(segments, team);
        if (team == 0 || role == 0 || team + role != segments.length
                || Arrays.stream(segments).anyMatch(String::isBlank)) {
            return null;
        }
        return new Membership(String.join("/", Arrays.copyOfRange(segments, 0, team)),
                String.join("/", Arrays.copyOfRange(segments, team, team + role)));
    }

    /** Whether a text is of the form {@code <team>/<role>} of the clause {@value DocumentDialect#NOTIFIED}. */
    static boolean isMembership(String text) {
        return membership(text) != null;
    }

    private static int nameLength(String[] segments, int start) {
        if (start >= segments.length) {
            return 0;
        }
        if (TypedLink.CATALOGS.equals(segments[start])) {
            return start + 3 <= segments.length ? 3 : 0;
        }
        return 1;
    }

    /**
     * The unit as its text declares it, for the tools of the engine that print or draw a unit. It does not hold the
     * transition {@value #REOPEN_ID}.
     *
     * @return the unit
     */
    public Unit unit() {
        return declared;
    }

    /**
     * The id of the unit with its version, as the status of a document names it.
     *
     * @return {@code <id>@<version>}
     */
    public String reference() {
        return declared.ref().id() + "@" + declared.ref().version();
    }

    /**
     * The states, in the order of the text.
     *
     * @return the names of the states
     */
    public List<String> states() {
        return List.copyOf(statesByName.keySet());
    }

    /**
     * The initial state of a document: the start state of the unit.
     *
     * @return the name of the state
     */
    public String initialState() {
        return declared.start();
    }

    /**
     * Whether a transition into a state finalizes.
     *
     * @param state the name of a state
     * @return whether the state is marked {@value DocumentDialect#FINALIZED}; {@code false} for a name the unit does
     *         not have
     * @throws NullPointerException if {@code state} is {@code null}
     */
    public boolean isFinalized(String state) {
        Marks marks = statesByName.get(Objects.requireNonNull(state, STATE));
        return marks != null && marks.finalized();
    }

    /**
     * Whether a document in a state is never written again (GDR-FORMS-17).
     *
     * @param state the name of a state
     * @return whether the state is marked {@value DocumentDialect#FROZEN}; {@code false} for a name the unit does not
     *         have
     * @throws NullPointerException if {@code state} is {@code null}
     */
    public boolean isFrozen(String state) {
        Marks marks = statesByName.get(Objects.requireNonNull(state, STATE));
        return marks != null && marks.frozen();
    }

    /**
     * Whether the unit has a frozen state.
     *
     * @return whether a state is marked {@value DocumentDialect#FROZEN}
     */
    public boolean hasFrozenState() {
        return statesByName.values().stream().anyMatch(Marks::frozen);
    }

    /**
     * The state a save of a finalized document reopens it into (GDR-FORMS-18).
     *
     * @return the state of the clause {@value DocumentDialect#REOPEN_ON_SAVE}, or empty without it
     */
    public Optional<String> reopenOnSave() {
        return Optional.ofNullable(reopenState);
    }

    /**
     * The holders of a role in a team a document in a state is brought to; the library never interprets them.
     *
     * @param state the name of a state
     * @return the team and the role of the clause {@value DocumentDialect#NOTIFIED}, or empty for a state without it
     *         and for a name the unit does not have
     * @throws NullPointerException if {@code state} is {@code null}
     */
    public Optional<Membership> notify(String state) {
        Marks marks = statesByName.get(Objects.requireNonNull(state, STATE));
        return Optional.ofNullable(marks == null ? null : marks.notified());
    }

    /**
     * The transition that saves the content of a document in a state (GDR-FORMS-5): the transition
     * {@value #SAVE_ID} of the state, or the transition {@value #REOPEN_ID} of a finalized state the unit reopens.
     * Its right is the right a caller needs to change the content of a document in the state, by any call; a state
     * without such a transition takes no changed content.
     *
     * @param state the name of a state
     * @return the transition, or empty for a state that offers none and for a name the unit does not have
     * @throws NullPointerException if {@code state} is {@code null}
     */
    public Optional<Transition> save(String state) {
        return transitions(state).stream()
                .filter(transition -> SAVE_ID.equals(transition.id()) || REOPEN_ID.equals(transition.id()))
                .findFirst();
    }

    /**
     * The clauses of a state, those of an application included, in the order of the text.
     *
     * @param state the name of a state
     * @return the clauses, each a {@code Clause} of the engine (workflow-core), none for a name the unit does not have
     * @throws NullPointerException if {@code state} is {@code null}
     */
    public List<Clause> stateClauses(String state) {
        Marks marks = statesByName.get(Objects.requireNonNull(state, STATE));
        return marks == null ? List.of() : marks.clauses();
    }

    /**
     * The clauses of a transition, those of an application included, in the order of the text.
     *
     * @param id the id of a transition
     * @return the clauses, each a {@code Clause} of the engine (workflow-core), none for an id the text does not
     *         declare; for {@value #SAVE_ID} those of the first state that declares it
     *         ({@link #transitionClauses(String, String)} answers for one state)
     * @throws NullPointerException if {@code id} is {@code null}
     */
    public List<Clause> transitionClauses(String id) {
        Objects.requireNonNull(id, "id");
        return transitionClauses.entrySet().stream().filter(entry -> entry.getKey().id().equals(id))
                .map(Map.Entry::getValue).findFirst().orElse(List.of());
    }

    /**
     * The clauses of a transition of a state, those of an application included, in the order of the text.
     *
     * @param state the name of the state the transition leaves
     * @param id    the id of the transition
     * @return the clauses, each a {@code Clause} of the engine (workflow-core), none for a transition the text does
     *         not declare in the state
     * @throws NullPointerException if an argument is {@code null}
     */
    public List<Clause> transitionClauses(String state, String id) {
        return transitionClauses.getOrDefault(
                new Place(Objects.requireNonNull(state, STATE), Objects.requireNonNull(id, "id")), List.of());
    }

    /**
     * The transitions the text declares, in its order; the transition {@value #REOPEN_ID} is not among them.
     *
     * @return the transitions
     */
    public List<Transition> transitions() {
        return declaredTransitions;
    }

    /**
     * The transitions that leave a state, in the order of the text, the transition {@value #REOPEN_ID} last.
     *
     * @param state the name of a state
     * @return the transitions, none for a name the unit does not have
     * @throws NullPointerException if {@code state} is {@code null}
     */
    public List<Transition> transitions(String state) {
        Objects.requireNonNull(state, STATE);
        List<Transition> leaving = new ArrayList<>(
                declaredTransitions.stream().filter(transition -> transition.from().equals(state)).toList());
        reopening(state).ifPresent(leaving::add);
        return List.copyOf(leaving);
    }

    private Optional<Transition> reopening(String state) {
        Marks marks = statesByName.get(state);
        @Nullable String target = reopenState;
        if (target == null || marks == null || !marks.finalized() || marks.frozen()) {
            return Optional.empty();
        }
        return Optional.of(new Transition(REOPEN_ID, state, target, Mechanism.SAVE, false, reopenRight));
    }

    /**
     * Looks a transition up for a document in a state.
     *
     * @param id           the id of the transition
     * @param currentState the current state of the document
     * @return {@link FormsOutcome#OK} with the transition, or {@link FormsOutcome#TRANSITION_REFUSED} for an id the
     *         unit does not have and for a transition that does not leave the state
     * @throws NullPointerException if an argument is {@code null}
     */
    public FormsResult<Transition> transition(String id, String currentState) {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(currentState, "currentState");
        if (REOPEN_ID.equals(id) && reopenState != null) {
            return reopening(currentState).map(FormsResult::ok).orElseGet(
                    () -> FormsResult.of(FormsOutcome.TRANSITION_REFUSED, DocumentTransitions.NOT_IN_CURRENT_STATE));
        }
        List<Transition> named = declaredTransitions.stream().filter(transition -> transition.id().equals(id))
                .toList();
        if (named.isEmpty()) {
            return FormsResult.of(FormsOutcome.TRANSITION_REFUSED, DocumentTransitions.NOT_IN_WORKFLOW);
        }
        return named.stream().filter(transition -> transition.from().equals(currentState)).findFirst()
                .map(FormsResult::ok).orElseGet(() -> FormsResult.of(FormsOutcome.TRANSITION_REFUSED,
                DocumentTransitions.NOT_IN_CURRENT_STATE));
    }

    /**
     * Looks a declared transition up by its id.
     *
     * @param id the id of the transition
     * @return the transition, or empty for an id the text does not declare; for {@value #SAVE_ID} that of the first
     *         state that declares it ({@link #save(String)} answers for one state)
     * @throws NullPointerException if {@code id} is {@code null}
     */
    public Optional<Transition> transition(String id) {
        Objects.requireNonNull(id, "id");
        return declaredTransitions.stream().filter(transition -> transition.id().equals(id)).findFirst();
    }

    /**
     * The instance of a document without a status: the unit in its start state.
     *
     * @return the instance
     */
    Instance start() {
        return new Instance(effective.ref(), effective.start(), List.of());
    }

    /**
     * The instance of a status as this unit sees it: moved by the migrations the unit declares, in a state the unit
     * has. The version a status names decides nothing: a state the unit has stays whatever the version, as the engine
     * migrates ({@code Runtime.normalise} of workflow-core 0.1.0-SNAPSHOT).
     *
     * @param instance the instance a status holds
     * @return {@link FormsOutcome#OK} with the instance, or the passed-on {@link StoreOutcome#MALFORMED} with
     *         {@value TransitionGuards#UNDECLARED} for an instance of another unit, in a state the unit neither has nor
     *         declares a migration from, or with an open call, which no unit of the dialect makes
     */
    FormsResult<Instance> current(Instance instance) {
        if (!instance.unit().id().equals(effective.ref().id()) || !instance.frames().isEmpty()) {
            return malformed(TransitionGuards.UNDECLARED);
        }
        if (!(runtime.normalise(instance) instanceof Migrated.Current(Instance moved))
                || !moved.unit().equals(effective.ref()) || !statesByName.containsKey(moved.state())) {
            return malformed(TransitionGuards.UNDECLARED);
        }
        return FormsResult.ok(moved);
    }

    /**
     * Performs a transition as one step of the engine.
     *
     * @param instance the instance of the document, as {@link #current(Instance)} returned it
     * @param id       the id of the transition
     * @param now      the time of the call
     * @return {@link FormsOutcome#OK} with the instance in the state the transition enters;
     *         {@link FormsOutcome#TRANSITION_REFUSED} for a transition the state does not have and for one the
     *         engine refuses otherwise; the passed-on {@link StoreOutcome#MALFORMED} with
     *         {@value TransitionGuards#UNDECLARED} for an instance the unit has no place for; the passed-on
     *         {@link GitOutcome#FAILED} for a step the engine could not settle. A detail names the rule, never a
     *         state or an id
     */
    FormsResult<Instance> advance(Instance instance, String id, Instant now) {
        Step<Object> step = runtime.advance(instance, new Event.Act(instance.state(), id, Map.of()),
                new Invocation<>(SUBJECT, now));
        return switch (step) {
            case Step.Resting<Object> resting -> FormsResult.ok(resting.instance());
            case Step.Ended<Object> ended -> FormsResult.ok(ended.instance());
            case Step.Refused<Object> refused -> refusal(refused.refusal());
            case Step.Held<Object> _, Step.Unsettled<Object> _ -> new FormsResult<>(
                    new FormsResult.PassedOn(new StoreResult.PassedOn(GitOutcome.FAILED)), null,
                    "workflow: the step did not settle");
        };
    }

    private static FormsResult<Instance> refusal(Refusal refusal) {
        return switch (refusal.code()) {
            case UNKNOWN_ACT, STALE_STATE -> FormsResult.of(FormsOutcome.TRANSITION_REFUSED,
                    DocumentTransitions.NOT_IN_CURRENT_STATE);
            case NO_MIGRATION -> malformed(TransitionGuards.UNDECLARED);
            case PARAMETERS, GUARD_NOT_HELD, GUARD_UNDECIDED -> FormsResult.of(FormsOutcome.TRANSITION_REFUSED,
                    "transition: refused by the workflow");
        };
    }

    /**
     * The transitions the engine offers a document, in the order of the text, the transition {@value #REOPEN_ID}
     * last.
     *
     * @param state the state of the document
     * @param now   the time of the call
     * @return the transitions the engine offers and would perform; none for a state the unit does not have
     */
    List<Transition> offered(String state, Instant now) {
        if (!statesByName.containsKey(state) || !(runtime.offer(new Instance(effective.ref(), state, List.of()),
                new Invocation<>(SUBJECT, now)) instanceof Offered.Offer offer)) {
            return List.of();
        }
        List<Transition> offered = new ArrayList<>();
        for (var each : offer.acts()) {
            if (each.grant() instanceof Grant.Held) {
                Optional.ofNullable(transition(each.act().id(), offer.instance().state()).value())
                        .ifPresent(offered::add);
            }
        }
        return List.copyOf(offered);
    }

    private static <T> FormsResult<T> malformed(String detail) {
        return FormsResult.passOn(StoreResult.of(StoreOutcome.MALFORMED, detail));
    }

    /** What the clauses of a state declare. */
    private record Marks(boolean finalized, boolean frozen, @Nullable Membership notified, List<Clause> clauses) {
    }

    /** A transition by the state it leaves and its id. */
    private record Place(String state, String id) {
    }
}
