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
import java.time.Duration;
import java.time.Period;
import java.time.format.DateTimeParseException;
import java.time.temporal.TemporalAmount;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;


import de.cuioss.git.document.store.Membership;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.TypedLink;
import org.jspecify.annotations.Nullable;

/**
 * The workflow of a kind of document (GDR-FORMS-5, GDR-FORMS-7): its states, the allowed transitions between them,
 * each on a mechanism of the store, and its deadlines. One file serves the library and the application: the library
 * reads the keys below, and every key that starts with {@code x-} is kept for the application, in the root and in
 * the mapping of a state, a transition, a deadline, a stage and a stage operation; the library accepts such a key with
 * any value and reads none. A condition ({@code when}) is of the condition language and takes no such key.
 * <p>
 * The workflow file holds these keys:
 * <ul>
 * <li>{@code states}, a list of states. A state is its name, or a mapping with {@code name} and the optional
 * {@code finalized} (a boolean, {@code false} by default: a transition into the state finalizes), {@code frozen} (a
 * boolean, {@code false} by default, only on a state marked {@code finalized: true}: a document finalized into the
 * state is never written again, GDR-FORMS-17), {@code notify}
 * ({@code <team>/<role>}, the holders of a role in a team a document in that state is brought to; parsed and returned
 * by {@link #notify(String)}, never interpreted) and {@code right} (the right a caller needs to change the content of
 * a document in that state, asked through the {@link AccessCheck} of the application, never interpreted).</li>
 * <li>{@code initial}, optional, the name of the initial state; the first state without it.</li>
 * <li>{@code reopen-on-save}, optional, the name of a state that is not marked {@code finalized} (GDR-FORMS-18): the
 * workflow then has the transition {@value #REOPEN_ID} from every state marked {@code finalized} and not
 * {@code frozen} into that state, on {@code save}, without identity verification and with the right of the state it
 * leaves.</li>
 * <li>{@code transitions}, a list of transitions with the keys {@code id}, unique in the workflow, {@code from},
 * {@code to} and the optional {@code mechanism}, {@code step-up} (a boolean), {@code right} (the right a caller
 * needs to perform the transition) and {@code distinct-from} (a list of transition ids of the workflow and the word
 * {@value Transition.Distinct#EVERY_EDITOR}: the persons the performer must differ from, {@link Transition.Distinct},
 * GDR-FORMS-20). The mechanisms are {@code intermediate-save}, {@code save} and {@code finalize};
 * without {@code mechanism} a transition into a state marked {@code finalized: true} is on {@code finalize} and every
 * other on {@code save}. Without {@code step-up} a transition on {@code finalize} requires identity verification and
 * every other does not. An id that starts with {@value #RESERVED_ID_PREFIX} is reserved for the transitions the
 * library defines itself.</li>
 * <li>{@code deadlines}, optional, a list of entries with the key {@code state}, exactly one of {@code within},
 * {@code review-interval} and {@code field}, with {@code field} the optional {@code offset} (a duration added to the
 * value of the field), the optional {@code met-by} (a field that ends the deadline once it is set) and the optional
 * condition {@code when} of the condition language, {@link Condition}. {@code field} and {@code met-by} name a top-level
 * property, or with a JSON Pointer (RFC 6901), a text that starts with {@code /}, a field of the document joined with
 * its parts.</li>
 * <li>{@code stages}, optional, the stages within a document ({@link Stage}: {@code name}, {@code part},
 * {@code after}, {@code when}, {@code narrative}, and {@code complete} and {@code reopen}, each a mapping with the
 * optional boolean {@code step-up}, {@code false} by default, and the optional {@code right}).</li>
 * </ul>
 * The id of a transition and the name of a stage are written into the commits of the transition and the stage
 * operation (GDR-FORMS-5), so each is at most {@value #MAX_NAME_LENGTH} characters without whitespace and without a
 * control character. The deadlines are evaluated by {@link Deadlines} (GDR-FORMS-6), computed from the index and the
 * history of the state and never stored. {@link #defaultWorkflow()} is the default workflow of GDR-FORMS-5.
 * <p>
 * The file is read as YAML within the JSON data model of ADR-0008 through the reader of the other files of the
 * configuration, with its bounds, and at most {@value #MAX_FILE_BYTES} bytes. A workflow the loader does not accept is
 * the passed-on {@link StoreOutcome#MALFORMED}: a file too large, not UTF-8 or not YAML of the data model, a root that
 * is not a mapping, a missing key, an unknown key that does not start with {@code x-}, a value of the wrong type, an
 * empty list of states, a state that is neither a non-blank name nor a mapping, a duplicate state, an {@code initial}
 * that names no state, a {@code notify} that is not {@code <team>/<role>}, a transition whose {@code from} or
 * {@code to} names no state, a duplicate transition id, an id with the reserved prefix, an id or a stage name outside
 * its form, an unknown mechanism, a {@code step-up}, a {@code finalized} or a {@code frozen} that is not a boolean, a
 * {@code frozen} state that is not marked {@code finalized} or is the initial state, a transition that leaves a
 * {@code frozen} state or enters one on another mechanism than {@code finalize}, a {@code reopen-on-save} that names
 * no state or one marked {@code finalized}, a {@code distinct-from} that is no list of non-blank strings, names
 * neither a transition of the workflow nor {@value Transition.Distinct#EVERY_EDITOR}, names its own transition or stands
 * on a transition on {@code intermediate-save}, a transition on
 * {@code intermediate-save} that declares {@code step-up: true} (GDR-FORMS-7) or changes the state, a deadline whose
 * state names no state, a deadline without or with more than one rule, an {@code offset} without {@code field}, a
 * duration that is not a positive ISO 8601
 * duration, a {@code field} or a {@code met-by} that is blank or starts with {@code /} and is no JSON Pointer, a {@code when} the condition language refuses (malformed, or beyond a bound
 * of {@link Condition}), a duplicate stage name, a part another stage owns, an {@code after} that names no stage, a
 * cycle of {@code after}, and a narrative name that is no name segment.
 * The detail names the file, the key path, positions counted from 0, and the rule
 * ({@code workflows/approval.yaml: transitions[1].mechanism: unknown mechanism}), or the line and column of the text,
 * never a configured value (GDR-NFR-3). A workflow is immutable and may serve every thread.
 *
 * @since 0.1
 */
public final class Workflow {

    /** The largest workflow file the loader reads, in bytes (1 MiB), the bound of the other files of the configuration. */
    public static final int MAX_FILE_BYTES = KindConfiguration.MAX_FILE_BYTES;

    /** The prefix of a transition id that is reserved for the transitions the library defines itself. */
    public static final String RESERVED_ID_PREFIX = "gdr-";

    /**
     * The id of the transition the library defines for a workflow with {@code reopen-on-save} (GDR-FORMS-18): from a
     * state marked {@code finalized} and not {@code frozen} into the state the option names. No workflow file declares
     * it. {@link DocumentTransitions} writes the trailer {@code Transition: gdr-reopen} for this transition only. The
     * trailer alone proves no more than any other: a caller of {@code StoreWriter} can write it as well, through
     * {@code Attestation.operation}.
     */
    public static final String REOPEN_ID = RESERVED_ID_PREFIX + Workflow.REOPEN;

    /** The longest id of a transition and the longest name of a stage, in characters. */
    public static final int MAX_NAME_LENGTH = 255;

    /** The rule of a key the library does not read and the file does not keep for the application. */
    private static final String UNKNOWN_KEY = ": unknown key";

    /** The prefix of the keys the file keeps for the application. */
    private static final String APPLICATION_PREFIX = "x-";

    /** U+202A LEFT-TO-RIGHT EMBEDDING, the first of the bidirectional formatting characters refused in a name. */
    private static final int BIDI_FIRST = 0x202A;

    /** U+202E RIGHT-TO-LEFT OVERRIDE, the last of the bidirectional formatting characters refused in a name. */
    private static final int BIDI_LAST = 0x202E;

    private static final String STATES = "states";
    private static final String INITIAL = "initial";

    private static final String NOT_A_NAME = ": not a non-blank string";

    private static final String NO_STATE = ": names no state of the workflow";
    private static final String TRANSITIONS = "transitions";
    private static final String DEADLINES = "deadlines";
    private static final String NAME = "name";
    private static final String ID = "id";
    private static final String FROM = "from";
    private static final String TO = "to";
    private static final String MECHANISM = "mechanism";
    private static final String STEP_UP = "step-up";
    private static final String RIGHT = "right";
    private static final String FINALIZED = "finalized";
    private static final String NOTIFY = "notify";
    private static final String FROZEN = "frozen";
    private static final String REOPEN_ON_SAVE = "reopen-on-save";
    private static final String DISTINCT_FROM = "distinct-from";
    private static final String OFFSET = "offset";
    private static final String MET_BY = "met-by";
    private static final String STATE = "state";
    private static final String WITHIN = "within";
    private static final String REVIEW_INTERVAL = "review-interval";
    private static final String FIELD = "field";
    private static final String WHEN = "when";
    private static final String STAGES = "stages";
    private static final String PART = "part";
    private static final String AFTER = "after";
    private static final String NARRATIVE = "narrative";
    private static final String COMPLETE = "complete";
    private static final String REOPEN = "reopen";

    private static final Set<String> WORKFLOW_KEYS = Set.of(STATES, INITIAL, REOPEN_ON_SAVE, TRANSITIONS, DEADLINES,
            STAGES);
    private static final Set<String> STATE_KEYS = Set.of(NAME, FINALIZED, FROZEN, NOTIFY, RIGHT);
    private static final Set<String> STAGE_KEYS = Set.of(NAME, PART, AFTER, WHEN, NARRATIVE, COMPLETE, REOPEN);
    private static final Set<String> OPERATION_KEYS = Set.of(STEP_UP, RIGHT);
    private static final Set<String> TRANSITION_KEYS = Set.of(ID, FROM, TO, MECHANISM, STEP_UP, RIGHT,
            DISTINCT_FROM);
    private static final Set<String> DEADLINE_KEYS = Set.of(STATE, WITHIN, REVIEW_INTERVAL, FIELD, OFFSET, MET_BY,
            WHEN);
    private static final List<String> DEADLINE_RULES = List.of(WITHIN, REVIEW_INTERVAL, FIELD);

    /** The path the default workflow is read under. */
    private static final String DEFAULT_PATH = "default workflow";

    /** The default workflow of GDR-FORMS-5. */
    private static final String DEFAULT_TEXT = """
            states:
              - draft
              - review
              - { name: approved,   finalized: true }
              - { name: superseded, finalized: true }
            transitions:
              - { id: edit,      from: draft,    to: draft,      mechanism: intermediate-save }
              - { id: submit,    from: draft,    to: review }
              - { id: approve,   from: review,   to: approved }
              - { id: rework,    from: review,   to: draft }
              - { id: revise,    from: approved, to: draft }
              - { id: supersede, from: approved, to: superseded }
            deadlines:
              - { state: review,   within: P14D }
              - { state: approved, review-interval: P1Y }
            """;

    private static final YamlReader YAML = new YamlReader();

    private static final Workflow DEFAULT = Objects.requireNonNull(
            parse(DEFAULT_PATH, DEFAULT_TEXT.getBytes(StandardCharsets.UTF_8)).value(), "the default workflow");

    private final Map<String, State> statesByName;
    private final List<String> stateNames;
    private final String initialState;
    private final @Nullable String reopenState;
    private final Map<String, Transition> transitionsById;
    private final List<Deadline> declaredDeadlines;
    private final List<Stage> declaredStages;

    private Workflow(Map<String, State> states, Entry entry, Map<String, Transition> transitions,
            List<Deadline> deadlines, List<Stage> stages) {
        this.statesByName = states;
        this.stateNames = List.copyOf(states.keySet());
        this.initialState = entry.initial();
        this.reopenState = entry.reopen();
        this.transitionsById = transitions;
        this.declaredDeadlines = List.copyOf(deadlines);
        this.declaredStages = List.copyOf(stages);
    }

    /**
     * The default workflow of GDR-FORMS-5: the states {@code draft}, {@code review}, {@code approved} and
     * {@code superseded}, the last two marked {@code finalized}; the transitions {@code edit} (intermediate-save),
     * {@code submit}, {@code rework} and {@code revise} (save), {@code approve} and {@code supersede} (finalize, with
     * identity verification); no right and no {@code notify}; the deadlines
     * {@code within: P14D} in {@code review} and {@code review-interval: P1Y} in {@code approved}.
     *
     * @return the default workflow
     */
    public static Workflow defaultWorkflow() {
        return DEFAULT;
    }

    /**
     * Reads a workflow file.
     *
     * @param path    the repository-relative path of the file, named in the detail of a refusal
     * @param content the content of the file
     * @return {@link FormsOutcome#OK} with the workflow, or the passed-on {@link StoreOutcome#MALFORMED} whose detail
     *         names the file, the key path and the rule
     * @throws NullPointerException if an argument is {@code null}
     */
    public static FormsResult<Workflow> parse(String path, byte[] content) {
        Objects.requireNonNull(path, "path");
        Objects.requireNonNull(content, "content");
        if (content.length > MAX_FILE_BYTES) {
            return malformed(path, "too large, more than " + MAX_FILE_BYTES + " bytes");
        }
        String text = YamlReader.decodeUtf8(content);
        if (text == null) {
            return malformed(path, "not UTF-8");
        }
        FormsResult<Map<String, @Nullable Object>> root = YAML.readMapping(text,
                "line 1, column 1: a workflow that is not a mapping");
        if (!root.isOk()) {
            return malformed(path, Objects.requireNonNull(root.detail()));
        }
        try {
            return FormsResult.ok(workflow(Objects.requireNonNull(root.value())));
        } catch (Malformed e) {
            return malformed(path, Objects.requireNonNull(e.getMessage()));
        }
    }

    private static Workflow workflow(Map<String, @Nullable Object> root) {
        Map<String, @Nullable Object> keys = mapping(root, "the root", WORKFLOW_KEYS);
        Map<String, State> states = states(list(require(keys, STATES, STATES), STATES));
        String first = keys.containsKey(INITIAL) ? initial(keys, states) : states.keySet().iterator().next();
        if (states.get(first).frozen()) {
            throw new Malformed(INITIAL + ": a frozen state");
        }
        @Nullable String reopen = keys.containsKey(REOPEN_ON_SAVE) ? reopenState(keys, states) : null;
        Map<String, Transition> transitions = new LinkedHashMap<>();
        List<?> declared = list(require(keys, TRANSITIONS, TRANSITIONS), TRANSITIONS);
        for (int index = 0; index < declared.size(); index++) {
            String path = TRANSITIONS + "[" + index + "]";
            Transition transition = transition(declared.get(index), path, states);
            if (transitions.putIfAbsent(transition.id(), transition) != null) {
                throw new Malformed(path + "." + ID + ": duplicate transition id");
            }
            if (reopen != null && staysFinalized(transition, states)) {
                throw new Malformed(path + "." + MECHANISM + ": with " + REOPEN_ON_SAVE
                        + ", a save of a finalized document enters a state that is not finalized");
            }
        }
        refuseUnknownDistinct(transitions, reopen != null);
        List<Deadline> deadlines = new ArrayList<>();
        if (keys.containsKey(DEADLINES)) {
            List<?> entries = list(require(keys, DEADLINES, DEADLINES), DEADLINES);
            for (int index = 0; index < entries.size(); index++) {
                deadlines.add(deadline(entries.get(index), DEADLINES + "[" + index + "]", states.keySet()));
            }
        }
        List<Stage> stages = keys.containsKey(STAGES) ? stages(list(require(keys, STAGES, STAGES), STAGES)) : List.of();
        return new Workflow(states, new Entry(first, reopen), transitions, deadlines, stages);
    }

    /**
     * Whether a transition saves a finalized document and leaves it finalized, which a workflow with
     * {@code reopen-on-save} does not declare (GDR-FORMS-18): there the first save of a finalized document reopens it.
     */
    private static boolean staysFinalized(Transition transition, Map<String, State> states) {
        return transition.mechanism() == Mechanism.SAVE && states.get(transition.from()).finalized()
                && states.get(transition.to()).finalized();
    }

    /** The state {@code reopen-on-save} names: a state of the workflow that is not marked {@code finalized}. */
    private static String reopenState(Map<String, @Nullable Object> keys, Map<String, State> states) {
        if (!(require(keys, REOPEN_ON_SAVE, REOPEN_ON_SAVE) instanceof String declared) || declared.isBlank()) {
            throw new Malformed(REOPEN_ON_SAVE + NOT_A_NAME);
        }
        State state = states.get(declared);
        if (state == null) {
            throw new Malformed(REOPEN_ON_SAVE + NO_STATE);
        }
        if (state.finalized()) {
            throw new Malformed(REOPEN_ON_SAVE + ": a finalized state");
        }
        return declared;
    }

    /**
     * Refuses a {@code distinct-from} entry that names no transition of the workflow: an id the file declares, or
     * {@value #REOPEN_ID} in a workflow with {@code reopen-on-save}; and one that names a transition on
     * {@code intermediate-save}, which writes a draft and no commit the rule could read its performer from.
     */
    private static void refuseUnknownDistinct(Map<String, Transition> transitions, boolean reopens) {
        int index = 0;
        for (Transition transition : transitions.values()) {
            for (String id : transition.distinct().transitions()) {
                if (!transitions.containsKey(id) && !(reopens && REOPEN_ID.equals(id))) {
                    throw new Malformed(TRANSITIONS + "[" + index + "]." + DISTINCT_FROM
                            + ": names no transition of the workflow");
                }
                Transition listed = transitions.get(id);
                if (listed != null && listed.mechanism() == Mechanism.INTERMEDIATE_SAVE) {
                    throw new Malformed(TRANSITIONS + "[" + index + "]." + DISTINCT_FROM
                            + ": names a transition on intermediate-save, which no commit records");
                }
            }
            index++;
        }
    }

    /** The declared initial state, which names a state of the workflow. */
    private static String initial(Map<String, @Nullable Object> keys, Map<String, State> states) {
        if (!(require(keys, INITIAL, INITIAL) instanceof String declared) || declared.isBlank()) {
            throw new Malformed(INITIAL + NOT_A_NAME);
        }
        if (!states.containsKey(declared)) {
            throw new Malformed(INITIAL + NO_STATE);
        }
        return declared;
    }

    /**
     * The stages of the workflow (GDR-FORMS-5): each a mapping with a unique {@code name}, a {@code part} no other stage
     * owns, the predecessors {@code after}, each a stage of the workflow without a cycle, the condition {@code when},
     * the fragment names {@code narrative} and the operations {@code complete} and {@code reopen}.
     */
    private static List<Stage> stages(List<?> entries) {
        List<Stage> stages = new ArrayList<>();
        Set<String> names = new HashSet<>();
        Set<String> parts = new HashSet<>();
        for (int index = 0; index < entries.size(); index++) {
            String path = STAGES + "[" + index + "]";
            Stage stage = stage(entries.get(index), path);
            if (!names.add(stage.name())) {
                throw new Malformed(path + "." + NAME + ": duplicate stage name");
            }
            if (!parts.add(stage.part())) {
                throw new Malformed(path + "." + PART + ": the part of another stage");
            }
            stages.add(stage);
        }
        for (int index = 0; index < stages.size(); index++) {
            List<String> after = stages.get(index).after();
            for (int position = 0; position < after.size(); position++) {
                if (!names.contains(after.get(position))) {
                    throw new Malformed(STAGES + "[" + index + "]." + AFTER + "[" + position
                            + "]: names no stage of the workflow");
                }
            }
        }
        refuseCycles(stages);
        return stages;
    }

    private static Stage stage(@Nullable Object entry, String path) {
        Map<String, @Nullable Object> keys = mapping(entry, path, STAGE_KEYS);
        String name = name(keys, NAME, path);
        String part = string(keys, PART, path);
        List<String> after = keys.containsKey(AFTER) ? strings(keys, AFTER, path) : List.of();
        @Nullable Condition when = keys.containsKey(WHEN) ? condition(keys.get(WHEN), path + "." + WHEN) : null;
        List<String> narrative = keys.containsKey(NARRATIVE) ? strings(keys, NARRATIVE, path) : List.of();
        for (int position = 0; position < narrative.size(); position++) {
            if (!isSegment(narrative.get(position))) {
                throw new Malformed(path + "." + NARRATIVE + "[" + position + "]: not a name segment");
            }
        }
        return new Stage(name, part, after, when, narrative, requirements(keys, COMPLETE, path),
                requirements(keys, REOPEN, path));
    }

    /** The list of non-blank strings under a key. */
    private static List<String> strings(Map<String, @Nullable Object> keys, String key, String path) {
        String keyPath = path + "." + key;
        List<?> list = list(require(keys, key, keyPath), keyPath);
        List<String> strings = new ArrayList<>();
        for (int position = 0; position < list.size(); position++) {
            if (!(list.get(position) instanceof String text) || text.isBlank()) {
                throw new Malformed(keyPath + "[" + position + "]: not a non-blank string");
            }
            strings.add(text);
        }
        return strings;
    }

    /** What an operation of a stage requires: nothing when the operation is absent, else its declarations. */
    private static Stage.Requirements requirements(Map<String, @Nullable Object> keys, String operation, String path) {
        if (!keys.containsKey(operation)) {
            return Stage.Requirements.NONE;
        }
        String operationPath = path + "." + operation;
        Map<String, @Nullable Object> declared = mapping(keys.get(operation), operationPath, OPERATION_KEYS);
        return new Stage.Requirements(flag(declared, STEP_UP, operationPath, false),
                optional(declared, RIGHT, operationPath));
    }

    /**
     * Refuses a cycle of {@code after}, a stage after itself included, naming the first stage of the file that lies on
     * one. One linear pass of Kahn's algorithm, with the number of unsettled predecessors per stage and a queue of the
     * stages whose predecessors are all settled, settles every stage no cycle reaches, in time linear in the stages and
     * their {@code after} entries. Only when stages remain, each on a cycle or after one, are they searched once more,
     * again in linear time ({@link CycleSearch}), for the stages that lie on a cycle. The number of stages and entries
     * is bounded by the size of the workflow file, at most {@value #MAX_FILE_BYTES} bytes; there is no further limit.
     */
    private static void refuseCycles(List<Stage> stages) {
        Map<String, List<String>> after = new LinkedHashMap<>();
        Map<String, List<String>> successors = new HashMap<>();
        Map<String, Integer> unsettled = new HashMap<>();
        for (Stage stage : stages) {
            after.put(stage.name(), stage.after());
            unsettled.put(stage.name(), stage.after().size());
            for (String predecessor : stage.after()) {
                successors.computeIfAbsent(predecessor, _ -> new ArrayList<>()).add(stage.name());
            }
        }
        ArrayDeque<String> ready = new ArrayDeque<>();
        unsettled.forEach((name, count) -> {
            if (count == 0) {
                ready.add(name);
            }
        });
        Set<String> settled = new HashSet<>();
        while (!ready.isEmpty()) {
            String name = ready.poll();
            settled.add(name);
            for (String successor : successors.getOrDefault(name, List.of())) {
                if (unsettled.merge(successor, -1, Integer::sum) == 0) {
                    ready.add(successor);
                }
            }
        }
        if (settled.size() == stages.size()) {
            return;
        }
        Set<String> cyclic = new CycleSearch(after, settled).run();
        for (int index = 0; index < stages.size(); index++) {
            if (cyclic.contains(stages.get(index).name())) {
                throw new Malformed(STAGES + "[" + index + "]." + AFTER + ": a cycle of after");
            }
        }
    }

    /**
     * The search for the stages that lie on a cycle of {@code after}: those of a strongly connected component of more
     * than one stage, and a stage after itself, found among the stages Kahn's pass left unsettled by Tarjan's algorithm
     * over an explicit stack of {@link Visit}s, each stage entered once and each of its {@code after} entries followed
     * once, so the search is linear in the unsettled stages and their entries.
     */
    private static final class CycleSearch {

        private final Map<String, List<String>> after;
        private final Set<String> settled;
        private final Map<String, Integer> order = new HashMap<>();
        private final Map<String, Integer> low = new HashMap<>();
        private final ArrayDeque<String> component = new ArrayDeque<>();
        private final Set<String> onComponent = new HashSet<>();
        private final Set<String> cyclic = new HashSet<>();

        CycleSearch(Map<String, List<String>> after, Set<String> settled) {
            this.after = after;
            this.settled = settled;
        }

        /** Searches from every unsettled stage not yet entered and returns the stages on a cycle. */
        Set<String> run() {
            for (String start : after.keySet()) {
                if (!settled.contains(start) && !order.containsKey(start)) {
                    search(start);
                }
            }
            return cyclic;
        }

        /** The depth-first search from one stage, over an explicit stack. */
        private void search(String start) {
            ArrayDeque<Visit> visits = new ArrayDeque<>();
            visits.push(enter(start));
            while (!visits.isEmpty()) {
                Visit visit = visits.peek();
                if (visit.predecessors().hasNext()) {
                    follow(visit, visit.predecessors().next(), visits);
                } else {
                    visits.pop();
                    leave(visit, visits.peek());
                }
            }
        }

        /** Follows one {@code after} entry of the visited stage: enters an unvisited stage, or lowers the link. */
        private void follow(Visit visit, String next, ArrayDeque<Visit> visits) {
            if (settled.contains(next)) {
                return;
            }
            if (!order.containsKey(next)) {
                visits.push(enter(next));
            } else if (onComponent.contains(next)) {
                low.merge(visit.stage(), order.get(next), Math::min);
            }
        }

        /**
         * Leaves a visited stage: passes its link to the stage it was entered from, and closes its component when it is
         * the root of one.
         *
         * @param parent the visit it was entered from, {@code null} for the start of the search
         */
        private void leave(Visit visit, @Nullable Visit parent) {
            String stage = visit.stage();
            if (parent != null) {
                low.merge(parent.stage(), low.get(stage), Math::min);
            }
            if (low.get(stage).equals(order.get(stage))) {
                closeComponent(stage);
            }
        }

        /** Pops the component of its root; a component of more than one stage, or a stage after itself, is cyclic. */
        private void closeComponent(String root) {
            List<String> members = new ArrayList<>();
            String member;
            do {
                member = component.pop();
                onComponent.remove(member);
                members.add(member);
            } while (!member.equals(root));
            if (members.size() > 1 || after.get(root).contains(root)) {
                cyclic.addAll(members);
            }
        }

        /** Numbers a stage and puts it on the stack of its component. */
        private Visit enter(String stage) {
            order.put(stage, order.size());
            low.put(stage, order.get(stage));
            component.push(stage);
            onComponent.add(stage);
            return new Visit(stage, after.get(stage).iterator());
        }
    }

    /**
     * A stage of {@link CycleSearch} under visit, with the predecessors not yet followed.
     *
     * @param stage        the stage
     * @param predecessors its {@code after} entries not yet followed
     */
    private record Visit(String stage, Iterator<String> predecessors) {
    }

    /** Whether a text is a name segment of the layout: not empty, no {@code /}, no leading {@code .}. */
    private static boolean isSegment(String text) {
        return !text.isEmpty() && text.indexOf('/') < 0 && text.charAt(0) != '.';
    }

    private static Map<String, State> states(List<?> list) {
        if (list.isEmpty()) {
            throw new Malformed(STATES + ": an empty list");
        }
        Map<String, State> states = new LinkedHashMap<>();
        for (int index = 0; index < list.size(); index++) {
            String path = STATES + "[" + index + "]";
            State state = state(list.get(index), path);
            if (states.putIfAbsent(state.name(), state) != null) {
                throw new Malformed(path + ": duplicate state");
            }
        }
        return states;
    }

    /** A state: its name alone, or a mapping with its name and what it declares. */
    private static State state(@Nullable Object entry, String path) {
        if (entry instanceof String name && !name.isBlank()) {
            return new State(name, new Marks(false, false), null, null);
        }
        if (!(entry instanceof Map<?, ?>)) {
            throw new Malformed(path + ": neither a non-blank string nor a mapping");
        }
        Map<String, @Nullable Object> keys = mapping(entry, path, STATE_KEYS);
        boolean finalized = flag(keys, FINALIZED, path, false);
        boolean frozen = flag(keys, FROZEN, path, false);
        if (frozen && !finalized) {
            throw new Malformed(path + "." + FROZEN + ": only a finalized state is frozen");
        }
        return new State(string(keys, NAME, path), new Marks(finalized, frozen), notified(keys, path),
                optional(keys, RIGHT, path));
    }

    /**
     * The {@code notify} of a state, {@code <team>/<role>}, or {@code null}. The team and the role are each a name
     * without a {@code /} or a catalog reference {@code catalogs/<catalog>/<id>}, as a membership holds them. The
     * name {@code catalogs} always starts a reference, so a declaration has one reading.
     */
    private static @Nullable Membership notified(Map<String, @Nullable Object> keys, String path) {
        if (!keys.containsKey(NOTIFY)) {
            return null;
        }
        String[] segments = string(keys, NOTIFY, path).split("/", -1);
        int team = nameLength(segments, 0);
        int role = nameLength(segments, team);
        if (team == 0 || role == 0 || team + role != segments.length
                || Arrays.stream(segments).anyMatch(String::isBlank)) {
            throw new Malformed(path + "." + NOTIFY + ": not <team>/<role>");
        }
        return new Membership(String.join("/", Arrays.copyOfRange(segments, 0, team)),
                String.join("/", Arrays.copyOfRange(segments, team, team + role)));
    }

    /**
     * The number of segments the name that starts at a position takes: three for a catalog reference, one for any
     * other name, none behind the last segment and none for {@code catalogs} without the two segments of a reference.
     */
    private static int nameLength(String[] segments, int start) {
        if (start >= segments.length) {
            return 0;
        }
        if (TypedLink.CATALOGS.equals(segments[start])) {
            return start + 3 <= segments.length ? 3 : 0;
        }
        return 1;
    }

    private static Transition transition(@Nullable Object entry, String path, Map<String, State> states) {
        Map<String, @Nullable Object> keys = mapping(entry, path, TRANSITION_KEYS);
        String id = name(keys, ID, path);
        if (id.startsWith(RESERVED_ID_PREFIX)) {
            throw new Malformed(path + "." + ID + ": the prefix " + RESERVED_ID_PREFIX + " is reserved");
        }
        String from = state(keys, FROM, path, states.keySet());
        String to = state(keys, TO, path, states.keySet());
        Mechanism mechanism = keys.containsKey(MECHANISM)
                ? Mechanism.fromFileName(string(keys, MECHANISM, path))
                .orElseThrow(() -> new Malformed(path + "." + MECHANISM + ": unknown mechanism"))
                : Transition.defaultMechanism(states.get(to).finalized());
        boolean stepUp = flag(keys, STEP_UP, path, Transition.defaultStepUp(mechanism));
        if (mechanism == Mechanism.INTERMEDIATE_SAVE && stepUp) {
            throw new Malformed(path + "." + STEP_UP + ": not allowed for the mechanism intermediate-save");
        }
        if (mechanism == Mechanism.INTERMEDIATE_SAVE && !from.equals(to)) {
            throw new Malformed(path + "." + TO + ": an intermediate-save keeps the state");
        }
        if (states.get(from).frozen()) {
            throw new Malformed(path + "." + FROM + ": a frozen state");
        }
        if (states.get(to).frozen() && mechanism != Mechanism.FINALIZE) {
            throw new Malformed(path + "." + MECHANISM + ": a frozen state is entered on finalize");
        }
        Transition.Distinct distinct = keys.containsKey(DISTINCT_FROM) ? distinct(keys, path)
                : Transition.Distinct.NONE;
        if (mechanism == Mechanism.INTERMEDIATE_SAVE && distinct.declared()) {
            throw new Malformed(path + "." + DISTINCT_FROM + ": not allowed for the mechanism intermediate-save");
        }
        if (distinct.transitions().contains(id)) {
            throw new Malformed(path + "." + DISTINCT_FROM + ": names the transition itself");
        }
        return new Transition(id, from, to, mechanism, stepUp, optional(keys, RIGHT, path), distinct);
    }

    /** The {@code distinct-from} of a transition: transition ids and the word for the editors, each once. */
    private static Transition.Distinct distinct(Map<String, @Nullable Object> keys, String path) {
        List<String> entries = strings(keys, DISTINCT_FROM, path);
        if (entries.isEmpty()) {
            throw new Malformed(path + "." + DISTINCT_FROM + ": an empty list");
        }
        List<String> ids = entries.stream().filter(entry -> !Transition.Distinct.EVERY_EDITOR.equals(entry)).distinct()
                .toList();
        return new Transition.Distinct(ids, entries.contains(Transition.Distinct.EVERY_EDITOR));
    }

    private static Deadline deadline(@Nullable Object entry, String path, Collection<String> states) {
        Map<String, @Nullable Object> keys = mapping(entry, path, DEADLINE_KEYS);
        String state = state(keys, STATE, path, states);
        List<String> rules = DEADLINE_RULES.stream().filter(keys::containsKey).toList();
        if (rules.size() != 1) {
            throw new Malformed(path + ": not exactly one of within, review-interval and field");
        }
        if (keys.containsKey(OFFSET) && !FIELD.equals(rules.getFirst())) {
            throw new Malformed(path + "." + OFFSET + ": only with field");
        }
        Deadline.Rule rule = switch (rules.getFirst()) {
            case WITHIN -> new Deadline.Within(duration(keys, WITHIN, path));
            case REVIEW_INTERVAL -> new Deadline.ReviewInterval(duration(keys, REVIEW_INTERVAL, path));
            default -> fieldRule(keys, path);
        };
        return new Deadline(state, rule, keys.containsKey(WHEN) ? condition(keys.get(WHEN), path + "." + WHEN) : null,
                keys.containsKey(MET_BY) ? dataField(keys, MET_BY, path) : null);
    }

    /** The name of a field of the data: a plain name, or a well-formed JSON Pointer ({@link DataField}). */
    private static String dataField(Map<String, @Nullable Object> keys, String key, String path) {
        String name = string(keys, key, path);
        if (!DataField.isField(name)) {
            throw new Malformed(path + "." + key + ": " + DataField.NOT_A_POINTER);
        }
        return name;
    }

    /** The rule of the key {@code field}: the date of the field, or with {@code offset} the date plus the offset. */
    private static Deadline.Rule fieldRule(Map<String, @Nullable Object> keys, String path) {
        String field = dataField(keys, FIELD, path);
        return keys.containsKey(OFFSET) ? new Deadline.FieldOffset(field, duration(keys, OFFSET, path))
                : new Deadline.DateField(field);
    }

    /** A condition of the condition language (GDR-FORMS-6), or the refusal naming its key path and rule. */
    private static Condition condition(@Nullable Object value, String path) {
        FormsResult<Condition> read = ConditionReader.read(value, path);
        if (!read.isOk()) {
            throw new Malformed(Objects.requireNonNull(read.detail()));
        }
        return Objects.requireNonNull(read.value());
    }

    /**
     * A positive ISO 8601 duration, a {@link Period} or, with a time part, a {@link Duration}. A text whose arithmetic
     * overflows is refused like any other: on Java 25, {@link Period#parse(CharSequence)} throws an
     * {@link ArithmeticException}, not a {@link DateTimeParseException}, when it converts weeks to days or adds them to
     * the days ({@code P306783379W}, {@code P1W2147483647D}).
     */
    private static TemporalAmount duration(Map<String, @Nullable Object> keys, String key, String path) {
        String text = string(keys, key, path);
        String problem = path + "." + key + ": not a positive ISO 8601 duration";
        try {
            Period period = Period.parse(text);
            if (period.isNegative() || period.isZero()) {
                throw new Malformed(problem);
            }
            return period;
        } catch (DateTimeParseException _) {
            return timeBased(text, problem);
        } catch (ArithmeticException _) {
            throw new Malformed(problem);
        }
    }

    /** A positive ISO 8601 duration with a time part, or the refusal {@code problem}. */
    private static Duration timeBased(String text, String problem) {
        try {
            Duration duration = Duration.parse(text);
            if (duration.isNegative() || duration.isZero()) {
                throw new Malformed(problem);
            }
            return duration;
        } catch (DateTimeParseException | ArithmeticException _) {
            throw new Malformed(problem);
        }
    }

    private static String state(Map<String, @Nullable Object> keys, String key, String path,
            Collection<String> states) {
        String state = string(keys, key, path);
        if (!states.contains(state)) {
            throw new Malformed(path + "." + key + NO_STATE);
        }
        return state;
    }

    private static Map<String, @Nullable Object> mapping(@Nullable Object value, String path, Set<String> allowed) {
        if (!(value instanceof Map<?, ?> map)) {
            throw new Malformed(path + ": not a mapping");
        }
        Map<String, @Nullable Object> keys = new LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : map.entrySet()) {
            if (!(entry.getKey() instanceof String key)) {
                throw new Malformed(path + UNKNOWN_KEY);
            }
            if (allowed.contains(key)) {
                keys.put(key, entry.getValue());
            } else if (!key.startsWith(APPLICATION_PREFIX)) {
                throw new Malformed(path + UNKNOWN_KEY);
            }
        }
        return keys;
    }

    private static List<?> list(Object value, String path) {
        if (!(value instanceof List<?> list)) {
            throw new Malformed(path + ": not a list");
        }
        return list;
    }

    /** The value of a required key; a key with the value {@code null} counts as missing. */
    private static Object require(Map<String, @Nullable Object> keys, String key, String path) {
        Object value = keys.get(key);
        if (value == null) {
            throw new Malformed(path + ": missing key");
        }
        return value;
    }

    private static String string(Map<String, @Nullable Object> keys, String key, String path) {
        String keyPath = path + "." + key;
        if (!(require(keys, key, keyPath) instanceof String text) || text.isBlank()) {
            throw new Malformed(keyPath + NOT_A_NAME);
        }
        return text;
    }

    /** The string under an optional key, {@code null} when the key is absent. */
    private static @Nullable String optional(Map<String, @Nullable Object> keys, String key, String path) {
        return keys.containsKey(key) ? string(keys, key, path) : null;
    }

    /** The boolean under an optional key, {@code absent} when the key is absent. */
    private static boolean flag(Map<String, @Nullable Object> keys, String key, String path, boolean absent) {
        if (!keys.containsKey(key)) {
            return absent;
        }
        if (!(keys.get(key) instanceof Boolean declared)) {
            throw new Malformed(path + "." + key + ": not a boolean");
        }
        return declared;
    }

    /**
     * The id of a transition or the name of a stage: a non-blank string of at most {@value #MAX_NAME_LENGTH}
     * characters without whitespace, a control character or a bidirectional formatting character, so the trailer of a
     * commit holds it on one line as it is (GDR-FORMS-5).
     */
    private static String name(Map<String, @Nullable Object> keys, String key, String path) {
        String text = string(keys, key, path);
        if (text.length() > MAX_NAME_LENGTH || text.chars().anyMatch(Workflow::breaksName)) {
            throw new Malformed(path + "." + key + ": whitespace, a control character or more than " + MAX_NAME_LENGTH
                    + " characters");
        }
        return text;
    }

    private static boolean breaksName(int character) {
        return Character.isWhitespace(character) || Character.isSpaceChar(character)
                || Character.isISOControl(character) || character >= BIDI_FIRST && character <= BIDI_LAST;
    }

    private static <T> FormsResult<T> malformed(String path, String problem) {
        return FormsResult.passOn(StoreResult.of(StoreOutcome.MALFORMED, path + ": " + problem));
    }

    /**
     * The states of the workflow.
     *
     * @return the state names in file order, unmodifiable
     */
    public List<String> states() {
        return stateNames;
    }

    /**
     * The initial state, the state {@code initial} names or else the first state of the file: the state of a document
     * whose data hold no {@code gdr.state}.
     *
     * @return the initial state
     */
    public String initialState() {
        return initialState;
    }

    /**
     * Whether a state is marked {@code finalized: true}: a transition into it without a declared mechanism is on
     * {@code finalize}.
     *
     * @param state a state
     * @return whether the state is marked; {@code false} for a name the workflow does not have
     * @throws NullPointerException if {@code state} is {@code null}
     */
    public boolean isFinalized(String state) {
        State declared = statesByName.get(Objects.requireNonNull(state, STATE));
        return declared != null && declared.finalized();
    }

    /**
     * Whether a state is marked {@code frozen: true} (GDR-FORMS-17): a document finalized into it is never written
     * again, and no transition leaves it.
     *
     * @param state a state
     * @return whether the state is marked; {@code false} for a name the workflow does not have
     * @throws NullPointerException if {@code state} is {@code null}
     */
    public boolean isFrozen(String state) {
        State declared = statesByName.get(Objects.requireNonNull(state, STATE));
        return declared != null && declared.frozen();
    }

    /**
     * Whether a state of the workflow is marked {@code frozen: true}.
     *
     * @return {@code true} when at least one state is
     */
    public boolean hasFrozenState() {
        return statesByName.values().stream().anyMatch(State::frozen);
    }

    /**
     * The state {@code reopen-on-save} names (GDR-FORMS-18): the state the transition {@value #REOPEN_ID} enters.
     *
     * @return the state, or empty for a workflow without the option
     */
    public Optional<String> reopenOnSave() {
        return Optional.ofNullable(reopenState);
    }

    /**
     * The {@code notify} of a state: the team and the role whose holders a document in that state is brought to. The
     * library parses the declaration and interprets nothing of it; the module that sends the messages reads it.
     *
     * @param state a state
     * @return the team and the role, or empty for a state without {@code notify} and for a name the workflow does not
     *         have
     * @throws NullPointerException if {@code state} is {@code null}
     */
    public Optional<Membership> notify(String state) {
        State declared = statesByName.get(Objects.requireNonNull(state, STATE));
        return Optional.ofNullable(declared == null ? null : declared.notified());
    }

    /**
     * The right a state declares for the changes of the content of a document in that state (GDR-FORMS-5): an opaque
     * name the {@link AccessCheck} of the application decides about, never interpreted here.
     *
     * @param state a state
     * @return the right, or empty for a state without one, which stays open to every caller, and for a name the
     *         workflow does not have
     * @throws NullPointerException if {@code state} is {@code null}
     */
    public Optional<String> right(String state) {
        State declared = statesByName.get(Objects.requireNonNull(state, STATE));
        return Optional.ofNullable(declared == null ? null : declared.right());
    }

    /**
     * The transitions the workflow file declares. The transition {@value #REOPEN_ID} of a workflow with
     * {@code reopen-on-save} is not among them: it leaves more than one state, and {@link #transitions(String)} and
     * {@link #transition(String, String)} return it for each.
     *
     * @return the transitions in file order, unmodifiable
     */
    public List<Transition> transitions() {
        return List.copyOf(transitionsById.values());
    }

    /**
     * The transitions that leave a state: those whose {@code from} is the state, a self-loop included, and last the
     * transition {@value #REOPEN_ID} when the workflow declares {@code reopen-on-save} and the state is marked
     * {@code finalized} and not {@code frozen}.
     *
     * @param state a state
     * @return the transitions in file order, unmodifiable; empty for a state no transition leaves
     * @throws NullPointerException if {@code state} is {@code null}
     */
    public List<Transition> transitions(String state) {
        Objects.requireNonNull(state, STATE);
        List<Transition> leaving = new ArrayList<>(
                transitionsById.values().stream().filter(transition -> transition.from().equals(state)).toList());
        reopening(state).ifPresent(leaving::add);
        return List.copyOf(leaving);
    }

    /**
     * The transition {@value #REOPEN_ID} that leaves a state (GDR-FORMS-18): on {@code save}, into the state
     * {@code reopen-on-save} names, without identity verification, with the right of the state it leaves.
     *
     * @param state a state
     * @return the transition, or empty for a workflow without the option and for a state that is not marked
     *         {@code finalized} or is {@code frozen}
     */
    private Optional<Transition> reopening(String state) {
        State declared = statesByName.get(state);
        @Nullable String target = reopenState;
        if (target == null || declared == null || !declared.finalized() || declared.frozen()) {
            return Optional.empty();
        }
        return Optional.of(new Transition(REOPEN_ID, state, target, Mechanism.SAVE, false, declared.right()));
    }

    /**
     * The deadlines of the workflow, evaluated by {@link Deadlines}.
     *
     * @return the deadlines in file order, unmodifiable
     */
    public List<Deadline> deadlines() {
        return declaredDeadlines;
    }

    /**
     * The stages within a document of the workflow (GDR-FORMS-5), whose status {@link Stages} derives.
     *
     * @return the stages in file order, unmodifiable; empty for a workflow without the key {@code stages}
     */
    public List<Stage> stages() {
        return declaredStages;
    }

    /**
     * The deadlines of one state.
     *
     * @param state a state
     * @return the deadlines whose state is the given one, in file order, unmodifiable; empty for a state without one
     * @throws NullPointerException if {@code state} is {@code null}
     */
    public List<Deadline> deadlines(String state) {
        Objects.requireNonNull(state, STATE);
        return declaredDeadlines.stream().filter(deadline -> deadline.state().equals(state)).toList();
    }

    /**
     * Finds a transition the workflow allows in a state.
     *
     * @param id           the id of the transition
     * @param currentState the current state of the document
     * @return {@link FormsOutcome#OK} with the transition, or {@link FormsOutcome#TRANSITION_REFUSED} for an id the
     *         workflow does not have or a transition whose {@code from} is not the current state, among them
     *         {@value #REOPEN_ID} in a state it does not leave; the detail names neither the transition nor the state
     * @throws NullPointerException if an argument is {@code null}
     */
    public FormsResult<Transition> transition(String id, String currentState) {
        Objects.requireNonNull(id, ID);
        Objects.requireNonNull(currentState, "currentState");
        if (REOPEN_ID.equals(id) && reopenState != null) {
            return reopening(currentState).map(FormsResult::ok).orElseGet(
                    () -> FormsResult.of(FormsOutcome.TRANSITION_REFUSED, DocumentTransitions.NOT_IN_CURRENT_STATE));
        }
        Transition transition = transitionsById.get(id);
        if (transition == null) {
            return FormsResult.of(FormsOutcome.TRANSITION_REFUSED, "transition: not in the workflow");
        }
        if (!transition.from().equals(currentState)) {
            return FormsResult.of(FormsOutcome.TRANSITION_REFUSED, DocumentTransitions.NOT_IN_CURRENT_STATE);
        }
        return FormsResult.ok(transition);
    }

    /**
     * Finds a transition the workflow file declares by its id alone, whatever the current state; transition ids are
     * unique within a workflow.
     *
     * @param id the id of the transition
     * @return the transition, or empty for an id the file does not declare, {@value #REOPEN_ID} included
     * @throws NullPointerException if {@code id} is {@code null}
     */
    public Optional<Transition> transition(String id) {
        Objects.requireNonNull(id, ID);
        return Optional.ofNullable(transitionsById.get(id));
    }

    /**
     * A state as the file declares it.
     *
     * @param name     the name of the state
     * @param marks    whether the state is marked {@code finalized} and {@code frozen}
     * @param notified the team and the role the state names under {@code notify}, or {@code null}
     * @param right    the right the state declares for the changes of its documents, or {@code null}
     */
    private record State(String name, Marks marks, @Nullable Membership notified, @Nullable String right) {

        boolean finalized() {
            return marks.finalized();
        }

        boolean frozen() {
            return marks.frozen();
        }
    }

    /**
     * The marks of a state.
     *
     * @param finalized whether a transition into the state finalizes without a declared mechanism
     * @param frozen    whether a document finalized into the state is never written again
     */
    private record Marks(boolean finalized, boolean frozen) {
    }

    /**
     * The states a document enters without a declared transition.
     *
     * @param initial the initial state
     * @param reopen  the state {@code reopen-on-save} names, or {@code null}
     */
    private record Entry(String initial, @Nullable String reopen) {
    }

    /** A workflow the loader does not accept, carrying the detail: the key path and the rule. */
    private static final class Malformed extends RuntimeException {

        private static final long serialVersionUID = 1L;

        Malformed(String detail) {
            super(detail, null, false, false);
        }
    }
}
