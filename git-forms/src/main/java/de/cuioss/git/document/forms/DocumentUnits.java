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
import java.util.OptionalInt;
import java.util.stream.Stream;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.store.Membership;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.TypedLink;
import de.cuioss.workflow.dsl.Parsed;
import de.cuioss.workflow.dsl.UnitParser;
import de.cuioss.workflow.model.Act;
import de.cuioss.workflow.model.ArgValue;
import de.cuioss.workflow.model.Clause;
import de.cuioss.workflow.model.Event;
import de.cuioss.workflow.model.Frame;
import de.cuioss.workflow.model.Instance;
import de.cuioss.workflow.model.State;
import de.cuioss.workflow.model.StateBody;
import de.cuioss.workflow.model.Unit;
import de.cuioss.workflow.runtime.Invocation;
import de.cuioss.workflow.runtime.Migrated;
import de.cuioss.workflow.runtime.Offered;
import de.cuioss.workflow.runtime.OfferedAct;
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
 * mechanism {@code save}, and its right is the right a caller needs to change the content there ({@link #save}). In a
 * finalized state it must reopen the document, with the action {@value DocumentDialect#REOPEN_ACTION}, into the state
 * editing starts in (GDR-FORMS-18). A right stands on a transition only; a state carries none.
 * <p>
 * One state of a unit may call the review the library ships, {@code document.review} (GDR-FORMS-20). The acts of the
 * review are then the transitions of that state: {@code save}, {@code approve} and {@code changes}, which stay in it,
 * {@code finalize}, which enters the state the call routes {@code finalized} to, and {@code withdraw}, which enters the
 * one of {@code withdrawn}. The state of a document in review is the state that calls it, everywhere the library
 * shows or compares a state. {@link #reviewApprovals()} is the number of approvals the call asks.
 * {@link #defaultUnits()} is the default workflow of GDR-FORMS-5.
 * <p>
 * The text is read by the parser of the engine and held against the rules of its verifier and of the dialect,
 * together with the review. A text they do not accept is the passed-on {@link StoreOutcome#MALFORMED}: a file larger
 * than {@value #MAX_FILE_BYTES} bytes or not UTF-8, a text the parser refuses (a word or a clause the dialect does not
 * have, an id twice, a clause at a place it does not stand at), a unit the verifier refuses (a state that is never
 * reached or without a body, a route to a state the unit does not have, an outcome that is not routed) and a unit that
 * breaks a rule of the dialect ({@code document.clause}: a clause whose words are not of its form; {@code
 * document.clause-once}; {@code document.state-body}: a state that neither waits for transitions nor calls the review
 * nor is terminal; {@code document.transition-form}: a transition with parameters, of another form than {@code noop} or
 * with a condition; {@code document.route-target}: an entry, an exit or an input of the unit, or a transition that
 * leads to no state of it; {@code document.transition-id}: an id another transition or the review has, with the
 * reserved prefix or too long; {@code document.save}: a transition {@value #SAVE_ID} that leaves its state without
 * reopening a finalized one, stays in a finalized one, is on another mechanism than {@code save} or requires identity
 * verification, a reopening by another transition, from a state that is not finalized or is frozen, or into a state
 * that is finalized or offers no transition {@value #SAVE_ID}, and beside a reopening a transition on {@code save} into
 * a finalized state; {@code document.frozen}: a frozen state that is not finalized, is the start state, is left, or is
 * entered on another mechanism than {@code finalize}; {@code document.intermediate-save}: a transition on {@code
 * intermediate-save} that changes the state or requires identity verification; {@code document.review}: a second state
 * that calls the review, a call in a finalized state, with a condition or whose ends lead elsewhere than to a finalized
 * and to another, not finalized state, a right of the review on a state that does not call it, and in a unit that calls
 * it another transition that finalizes a document; {@code document.scope}: a unit of another scope or with the id of
 * the review). The detail names the file, the line and the column of each finding and its rule ({@code
 * workflows/approval.cwf:12:5: document.frozen}), never a word of the text (GDR-NFR-3). The units are immutable and may
 * serve every thread.
 *
 * @since 0.1
 */
public final class DocumentUnits {

    /** The largest unit text the loader reads, in bytes (1 MiB), the bound of the other files of the configuration. */
    public static final int MAX_FILE_BYTES = KindConfiguration.MAX_FILE_BYTES;

    /** The prefix of a transition id that is reserved for the library: no unit declares one. */
    public static final String RESERVED_ID_PREFIX = "gdr-";

    /**
     * The id of the transition that saves the content of a document in its state (GDR-FORMS-5): an act that stays in
     * its state on the mechanism {@code save}, or reopens a finalized document (GDR-FORMS-18). It may stand once in
     * each state.
     */
    public static final String SAVE_ID = "save";

    /** The longest id of a transition, in characters. */
    public static final int MAX_NAME_LENGTH = 255;

    /** The most findings a detail names. */
    private static final int MAX_FINDINGS = 5;

    /** The rule of a unit of another scope than that of a document, or with the id of the review. */
    private static final String SCOPE_RULE = "document.scope";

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
                call document.review(approvals = 0)
                    finalized -> approved
                    withdrawn -> draft

            state approved
                finalized
                link next save [noop] ()
                    do doc.reopen
                        reopened -> draft
                link next supersede [noop] ()
                    do doc.perform
                        performed -> superseded

            state superseded terminal superseded success
                finalized
            """;

    /** The subject of a question no condition answers. */
    private static final ReviewUnit.Subject NOBODY = new ReviewUnit.Subject("", List.of(), List.of(), null, false);

    private static final DocumentUnits DEFAULT = shipped();

    private final Unit unit;
    private final Unit review;
    private final Runtime<Object, Object> runtime;
    private final Map<String, Marks> statesByName;
    private final @Nullable Reviewing reviewing;
    private final List<Transition> transitions;
    private final Map<Place, List<Clause>> transitionClauses;

    private DocumentUnits(Unit unit, Unit review, Runtime<Object, Object> runtime) {
        this.unit = unit;
        this.review = review;
        this.runtime = runtime;
        Map<String, Marks> states = new LinkedHashMap<>();
        for (State state : unit.states()) {
            states.put(state.id(), new Marks(DocumentRules.isMarked(state, DocumentDialect.FINALIZED),
                    DocumentRules.isMarked(state, DocumentDialect.FROZEN),
                    DocumentRules.value(state.clauses(), DocumentDialect.NOTIFIED).map(DocumentUnits::membership)
                            .orElse(null), state.clauses()));
        }
        this.statesByName = states;
        List<Transition> resolved = new ArrayList<>();
        Map<Place, List<Clause>> clauses = new LinkedHashMap<>();
        @Nullable Reviewing called = null;
        for (State state : unit.states()) {
            for (Act act : DocumentRules.acts(state)) {
                String target = DocumentRules.target(act, state);
                resolved.add(resolved(state.id(), act, target, states.get(target).finalized(),
                        DocumentRules.value(act.clauses(), DocumentDialect.RIGHT).orElse(null)));
                clauses.put(new Place(state.id(), act.id()), act.clauses());
            }
            Optional<StateBody.Call> call = DocumentRules.call(state);
            if (call.isPresent()) {
                called = new Reviewing(state.id(), DocumentRules.approvals(call.get()), call.get().args());
                for (Act act : review.states().stream().flatMap(own -> DocumentRules.acts(own).stream()).toList()) {
                    String end = act.routes().getFirst().target();
                    Optional<String> routed = DocumentRules.target(call.get(), end);
                    String target = routed.orElse(state.id());
                    resolved.add(resolved(state.id(), act, target, states.get(target).finalized(),
                            reviewRight(state, act.id())));
                    clauses.put(new Place(state.id(), act.id()), act.clauses());
                }
            }
        }
        this.reviewing = called;
        this.transitions = List.copyOf(resolved);
        this.transitionClauses = clauses;
    }

    private static Transition resolved(String from, Act act, String target, boolean finalized,
            @Nullable String right) {
        Mechanism mechanism = DocumentRules.mechanism(act, finalized);
        return new Transition(act.id(), from, target, mechanism, DocumentRules.stepUp(act, mechanism), right);
    }

    /** The right a state that calls the review declares for an act of it. */
    private static @Nullable String reviewRight(State state, String act) {
        return state.clauses().stream()
                .filter(clause -> DocumentDialect.REVIEW_RIGHT.equals(clause.keyword()))
                .map(clause -> DocumentDialect.text(clause).split(" ", -1))
                .filter(words -> words[0].equals(act)).map(words -> words[1]).findFirst().orElse(null);
    }

    /**
     * The call of the review a unit makes.
     *
     * @param state     the state that calls it
     * @param approvals the approvals it asks
     * @param args      the arguments of the call, as the engine binds them
     */
    private record Reviewing(String state, int approvals, Map<String, ArgValue> args) {
    }

    /**
     * The default workflow (GDR-FORMS-5): {@code draft}, {@code review}, {@code approved} and {@code superseded},
     * the last two marked {@value DocumentDialect#FINALIZED}, with the transitions {@value #SAVE_ID} (in
     * {@code draft}, and in {@code approved}, where it reopens the document into {@code draft}), {@code edit} (an
     * {@code intermediate-save} in {@code draft}), {@code submit} and {@code supersede}. {@code review} calls the
     * review the library ships and asks no approval. No transition declares a right.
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
        if (!DocumentDialect.SCOPE.equals(unit.scope()) || ReviewUnit.ID.equals(unit.ref().id())) {
            return malformed(places(List.of(Finding.error(SCOPE_RULE, unit.location(),
                    "A unit of a document has the scope document and an id of its own"))));
        }
        // read in the same dialect, since an application extends the words both are written in
        Parsed shipped = UnitParser.parse(ReviewUnit.path(), ReviewUnit.text(), dialect.engine());
        if (!(shipped instanceof Parsed.Ready(Unit review, var _))) {
            return malformed(places(shipped.findings()));
        }
        return switch (Verifier.verify(List.of(unit, review), dialect.engine())) {
            case Verification.Verified verified -> FormsResult.ok(
                    new DocumentUnits(unit, review, Runtime.of(verified.units(), dialect.engine())));
            case Verification.Refused refused -> malformed(places(refused.findings()));
        };
    }

    private static DocumentUnits shipped() {
        FormsResult<DocumentUnits> parsed = parse(DEFAULT_PATH, DEFAULT_TEXT.getBytes(StandardCharsets.UTF_8));
        return Objects.requireNonNull(parsed.value(), () -> "the default unit: " + parsed.detail());
    }

    /** The places and the rules of findings, as the detail of a refusal names them. */
    private static String places(List<Finding> findings) {
        List<String> places = findings.stream().limit(MAX_FINDINGS)
                .map(finding -> finding.resource() + ":" + finding.line() + ":" + finding.column() + ": "
                        + finding.rule())
                .toList();
        return String.join("; ", places) + (findings.size() > MAX_FINDINGS ? "; and further findings" : "");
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
     * The unit as its text declares it, for the tools of the engine that print or draw a unit.
     *
     * @return the unit
     */
    public Unit unit() {
        return unit;
    }

    /**
     * The id of the unit with its version, as the status of a document names it.
     *
     * @return {@code <id>@<version>}
     */
    public String reference() {
        return unit.ref().id() + "@" + unit.ref().version();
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
        return unit.start();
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
     * The approvals the finalize of a document takes (GDR-FORMS-20).
     *
     * @return the number the state that calls the review asks, {@code 0} included, or empty for a unit without review
     */
    public OptionalInt reviewApprovals() {
        @Nullable Reviewing called = reviewing;
        return called == null ? OptionalInt.empty() : OptionalInt.of(called.approvals());
    }

    /**
     * Whether the conditions of the review decide a transition (GDR-FORMS-20): a verdict or a finalize of a unit with
     * review.
     *
     * @param transition a transition of the unit
     * @return whether its call reads the verdicts
     */
    boolean asksReview(Transition transition) {
        return reviewing != null && (transition.mechanism() == Mechanism.FINALIZE || verdict(transition).isPresent());
    }

    /**
     * Whether a transition reopens a finalized document (GDR-FORMS-18).
     *
     * @param transition a transition of the unit
     * @return whether it is the transition {@value #SAVE_ID} of a finalized state into one that is not
     */
    boolean reopens(Transition transition) {
        return SAVE_ID.equals(transition.id()) && leavesFinalized(transition);
    }

    /**
     * Whether a transition leads from a finalized state to one that is not.
     *
     * @param transition a transition of the unit
     * @return whether editing starts again with it
     */
    boolean leavesFinalized(Transition transition) {
        return isFinalized(transition.from()) && !isFinalized(transition.to());
    }

    /**
     * The verdict a transition records.
     *
     * @param transition a transition of the unit
     * @return the verdict of an act of the review, empty for every other transition
     */
    Optional<ReviewRecord.Verdict> verdict(Transition transition) {
        @Nullable Reviewing called = reviewing;
        return called != null && called.state().equals(transition.from()) ? ReviewUnit.verdict(transition.id())
                : Optional.empty();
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
     * {@value #SAVE_ID} of the state, which reopens the document when the state is finalized and the unit says so.
     * Its right is the right a caller needs to change the content of a document in the state, by any call; a state
     * without such a transition takes no changed content.
     *
     * @param state the name of a state
     * @return the transition, or empty for a state that offers none and for a name the unit does not have
     * @throws NullPointerException if {@code state} is {@code null}
     */
    public Optional<Transition> save(String state) {
        return transitions(state).stream()
                .filter(transition -> SAVE_ID.equals(transition.id()))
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
     * The transitions of the unit, in the order of its text, those of the review at the state that calls it.
     *
     * @return the transitions
     */
    public List<Transition> transitions() {
        return transitions;
    }

    /**
     * The transitions that leave a state, in the order of the text.
     *
     * @param state the name of a state
     * @return the transitions, none for a name the unit does not have
     * @throws NullPointerException if {@code state} is {@code null}
     */
    public List<Transition> transitions(String state) {
        Objects.requireNonNull(state, STATE);
        return transitions.stream().filter(transition -> transition.from().equals(state)).toList();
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
        List<Transition> named = transitions.stream().filter(transition -> transition.id().equals(id))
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
        return transitions.stream().filter(transition -> transition.id().equals(id)).findFirst();
    }

    /**
     * The instance of a document without a status: the unit in its start state.
     *
     * @return the instance
     */
    Instance start() {
        return instanceIn(unit.start());
    }

    /**
     * The instance of a document in a state: with the review open in the state that calls it, which has one state of
     * its own, and without an open call in every other.
     *
     * @param state the name of a state of the unit
     * @return the instance
     */
    Instance instanceIn(String state) {
        @Nullable Reviewing called = reviewing;
        if (called == null || !called.state().equals(state)) {
            return new Instance(unit.ref(), state, List.of());
        }
        return new Instance(unit.ref(), ReviewUnit.STATE,
                List.of(new Frame(review.ref(), ReviewUnit.ENTRY, state, called.args())));
    }

    /**
     * The state of a document by its instance: the state of the unit, also while its review is open.
     *
     * @param instance an instance of the unit
     * @return the state the instance is in, or the one that made its first open call
     */
    static String documentState(Instance instance) {
        return instance.frames().isEmpty() ? instance.state() : instance.frames().getFirst().callerState();
    }

    /**
     * The instance of a status as this unit sees it: the state of the document, moved by the migrations the unit
     * declares, with the review open when the unit calls it there. So a document in that state follows a unit that adds
     * or drops the call or asks another number of approvals: the verdicts lie beside the status, and a finalize counts
     * them by the unit as it is. The version a status names decides nothing: a state the unit has stays whatever the
     * version, as the engine migrates ({@code Runtime.normalise} of workflow-core 0.1.0-SNAPSHOT).
     *
     * @param instance the instance a status holds
     * @return {@link FormsOutcome#OK} with the instance, or the passed-on {@link StoreOutcome#MALFORMED} with
     *         {@value TransitionGuards#UNDECLARED} for an instance of another unit, in a state the unit neither has nor
     *         declares a migration from, and with another open call than that of the review
     */
    FormsResult<Instance> current(Instance instance) {
        boolean reviewed = instance.frames().size() == 1 && ReviewUnit.STATE.equals(instance.state())
                && ReviewUnit.ID.equals(instance.frames().getFirst().unit().id())
                && ReviewUnit.ENTRY.equals(instance.frames().getFirst().entry());
        Instance resting = reviewed ? new Instance(instance.unit(), documentState(instance), List.of()) : instance;
        return instance.unit().id().equals(unit.ref().id()) && resting.frames().isEmpty()
                && runtime.normalise(resting) instanceof Migrated.Current(Instance moved)
                ? FormsResult.ok(instanceIn(moved.state())) : malformed(TransitionGuards.UNDECLARED);
    }

    /**
     * Performs a transition as one step of the engine.
     *
     * @param instance the instance of the document, as {@link #current(Instance)} returned it
     * @param id       the id of the transition
     * @param subject  what the conditions of the review read
     * @param now      the time of the call
     * @return {@link FormsOutcome#OK} with the instance in the state the transition enters;
     *         {@link FormsOutcome#TRANSITION_REFUSED} for a transition the state does not have and for one the
     *         engine refuses otherwise; the outcome of a condition of the review that does not hold
     *         ({@link ReviewUnit.Refusal}); the passed-on {@link StoreOutcome#MALFORMED} with
     *         {@value TransitionGuards#UNDECLARED} for an instance the unit has no place for; the passed-on
     *         {@link GitOutcome#FAILED} for a step the engine could not settle. A detail names the rule, never a
     *         state or an id
     */
    FormsResult<Instance> advance(Instance instance, String id, ReviewUnit.Subject subject, Instant now) {
        Optional<ReviewUnit.Refusal> unreviewed = unreviewed(documentState(instance), id, subject);
        if (unreviewed.isPresent()) {
            return unreviewed.get().refused().result();
        }
        Step<Object> step = runtime.advance(instance, new Event.Act(instance.state(), id, Map.of()),
                new Invocation<>(subject, now));
        return switch (step) {
            case Step.Resting<Object> resting -> FormsResult.ok(resting.instance());
            case Step.Ended<Object> ended -> FormsResult.ok(ended.instance());
            case Step.Refused<Object> refused -> refusal(refused.refusal());
            case Step.Held<Object> _, Step.Unsettled<Object> _ -> new FormsResult<>(
                    new FormsResult.PassedOn(new StoreResult.PassedOn(GitOutcome.FAILED)), null,
                    "workflow: the step did not settle");
        };
    }

    /**
     * Why a finalize that leaves a finalized state of a unit with a review is refused: it makes a version without a
     * review of its own, so it takes the content the last one approved and none of the call.
     */
    private Optional<ReviewUnit.Refusal> unreviewed(String state, String id, ReviewUnit.Subject subject) {
        @Nullable Reviewing called = reviewing;
        boolean finalizes = called != null && isFinalized(state) && transitions(state).stream()
                .anyMatch(leaving -> leaving.id().equals(id) && leaving.mechanism() == Mechanism.FINALIZE);
        if (!finalizes) {
            return Optional.empty();
        }
        return subject.changed() ? Optional.of(ReviewUnit.Refusal.APPROVALS_MISSING)
                : subject.finalizeRefused(called.approvals());
    }

    private static FormsResult<Instance> refusal(Refusal refusal) {
        Optional<ReviewUnit.Refusal> condition = ReviewUnit.Refusal.of(refusal.reason());
        if (condition.isPresent()) {
            return condition.get().refused().result();
        }
        return switch (refusal.code()) {
            case UNKNOWN_ACT, STALE_STATE -> FormsResult.of(FormsOutcome.TRANSITION_REFUSED,
                    DocumentTransitions.NOT_IN_CURRENT_STATE);
            case NO_MIGRATION -> malformed(TransitionGuards.UNDECLARED);
            case PARAMETERS, GUARD_NOT_HELD, GUARD_UNDECIDED -> FormsResult.of(FormsOutcome.TRANSITION_REFUSED,
                    "transition: refused by the workflow");
        };
    }

    /**
     * The transitions the engine offers a document, in the order of the text, whether or not a condition of the review
     * holds for the caller ({@link #refused}).
     *
     * @param state the state of the document
     * @param now   the time of the call
     * @return the transitions the engine offers; none for a state the unit does not have
     */
    List<Transition> offered(String state, Instant now) {
        return offer(state, NOBODY, now).stream()
                .flatMap(offered -> Optional.ofNullable(transition(offered.act().id(), state).value()).stream())
                .toList();
    }

    /**
     * Why a condition of the review refuses a transition of a document in the state it leaves, asked from the engine.
     *
     * @param transition a transition of the unit
     * @param subject    what the conditions read
     * @param now        the time of the call
     * @return the refusal, or empty for a transition whose conditions hold
     */
    Optional<ReviewUnit.Refusal> refused(Transition transition, ReviewUnit.Subject subject, Instant now) {
        return unreviewed(transition.from(), transition.id(), subject)
                .or(() -> offer(transition.from(), subject, now).stream()
                        .filter(offered -> offered.act().id().equals(transition.id()))
                        .flatMap(offered -> offered.grant() instanceof Grant.NotHeld(var reason)
                                ? ReviewUnit.Refusal.of(reason).stream() : Stream.empty()).findFirst());
    }

    private List<OfferedAct> offer(String state, ReviewUnit.Subject subject, Instant now) {
        return statesByName.containsKey(state) && runtime.offer(instanceIn(state), new Invocation<>(subject, now))
                instanceof Offered.Offer offer ? offer.acts() : List.of();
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
