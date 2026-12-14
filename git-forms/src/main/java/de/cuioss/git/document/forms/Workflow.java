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
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;


import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import org.jspecify.annotations.Nullable;

/**
 * The workflow of a kind of document (GDR-FORMS-5, GDR-FORMS-7): its states, the allowed transitions between them,
 * each on a mechanism of the store, and its deadlines.
 * <p>
 * The workflow file holds the keys {@code states} (a list of state names, the first being the initial state),
 * {@code transitions} (a list of transitions with the keys {@code name}, {@code from}, {@code to}, {@code mechanism}
 * and the optional boolean {@code verify-identity}) and the optional {@code deadlines} (a list of entries with the key
 * {@code state}, exactly one of {@code within}, {@code review-interval} and {@code field}, and the optional condition
 * {@code when} of the condition language, {@link Condition}) and the optional {@code stages}, the stages within a
 * document ({@link Stage}: {@code name}, {@code part}, {@code after}, {@code when}, {@code narrative}, and
 * {@code complete} and {@code reopen}, each with the optional boolean {@code verify-identity}, {@code false} by
 * default). The mechanisms are
 * {@code intermediate-save}, {@code save} and {@code finalize}; without {@code verify-identity} a transition on
 * {@code finalize} requires identity verification and every other does not. The deadlines are evaluated by
 * {@link Deadlines} (GDR-FORMS-6), computed from the index and the history of the state and never stored.
 * {@link #defaultWorkflow()} is the default workflow of GDR-FORMS-5.
 * <p>
 * The file is read as YAML within the JSON data model of ADR-0008 through the reader of the other files of the
 * configuration, with its bounds, and at most {@value #MAX_FILE_BYTES} bytes. A workflow the loader does not accept is
 * the passed-on {@link StoreOutcome#MALFORMED}: a file too large, not UTF-8 or not YAML of the data model, a root that
 * is not a mapping, a missing or unknown key, a value of the wrong type, an empty list of states, a blank or duplicate
 * state, a transition whose {@code from} or {@code to} names no state, a duplicate transition name, an unknown
 * mechanism, a {@code verify-identity} that is not a boolean, a transition on {@code intermediate-save} that declares
 * {@code verify-identity: true} (GDR-FORMS-7) or changes the state, a deadline whose state names no state, a deadline
 * without or with more than one rule, a duration that is not a positive ISO 8601 duration, a {@code field} that is
 * blank, a {@code when} the condition language refuses (malformed, or beyond a bound of {@link Condition}), a
 * duplicate stage name, a part another stage owns, an {@code after} that names no stage, a cycle of {@code after}, and
 * a narrative name that is no name segment.
 * The detail names the file, the key path, positions counted from 0, and the rule
 * ({@code workflows/approval.yaml: transitions[1].mechanism: unknown mechanism}), or the line and column of the text,
 * never a configured value (GDR-NFR-3). A workflow is immutable and may serve every thread.
 *
 * @since 0.1
 */
public final class Workflow {

    /** The largest workflow file the loader reads, in bytes (1 MiB), the bound of the other files of the configuration. */
    public static final int MAX_FILE_BYTES = KindConfiguration.MAX_FILE_BYTES;

    private static final String STATES = "states";
    private static final String TRANSITIONS = "transitions";
    private static final String DEADLINES = "deadlines";
    private static final String NAME = "name";
    private static final String FROM = "from";
    private static final String TO = "to";
    private static final String MECHANISM = "mechanism";
    private static final String VERIFY_IDENTITY = "verify-identity";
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

    private static final Set<String> WORKFLOW_KEYS = Set.of(STATES, TRANSITIONS, DEADLINES, STAGES);
    private static final Set<String> STAGE_KEYS = Set.of(NAME, PART, AFTER, WHEN, NARRATIVE, COMPLETE, REOPEN);
    private static final Set<String> OPERATION_KEYS = Set.of(VERIFY_IDENTITY);
    private static final Set<String> TRANSITION_KEYS = Set.of(NAME, FROM, TO, MECHANISM, VERIFY_IDENTITY);
    private static final Set<String> DEADLINE_KEYS = Set.of(STATE, WITHIN, REVIEW_INTERVAL, FIELD, WHEN);
    private static final List<String> DEADLINE_RULES = List.of(WITHIN, REVIEW_INTERVAL, FIELD);

    /** The path the default workflow is read under. */
    private static final String DEFAULT_PATH = "default workflow";

    /** The default workflow of GDR-FORMS-5. */
    private static final String DEFAULT_TEXT = """
            states: [draft, review, approved, superseded]
            transitions:
              - { name: edit,      from: draft,    to: draft,      mechanism: intermediate-save }
              - { name: submit,    from: draft,    to: review,     mechanism: save }
              - { name: approve,   from: review,   to: approved,   mechanism: finalize }
              - { name: rework,    from: review,   to: draft,      mechanism: save }
              - { name: revise,    from: approved, to: draft,      mechanism: save }
              - { name: supersede, from: approved, to: superseded, mechanism: finalize }
            deadlines:
              - { state: review,   within: P14D }
              - { state: approved, review-interval: P1Y }
            """;

    private static final YamlReader YAML = new YamlReader();

    private static final Workflow DEFAULT = Objects.requireNonNull(
            parse(DEFAULT_PATH, DEFAULT_TEXT.getBytes(StandardCharsets.UTF_8)).value(), "the default workflow");

    private final List<String> stateNames;
    private final Map<String, Transition> transitionsByName;
    private final List<Deadline> declaredDeadlines;
    private final List<Stage> declaredStages;

    private Workflow(List<String> states, Map<String, Transition> transitions, List<Deadline> deadlines,
            List<Stage> stages) {
        this.stateNames = List.copyOf(states);
        this.transitionsByName = transitions;
        this.declaredDeadlines = List.copyOf(deadlines);
        this.declaredStages = List.copyOf(stages);
    }

    /**
     * The default workflow of GDR-FORMS-5: the states {@code draft}, {@code review}, {@code approved} and
     * {@code superseded}; the transitions {@code edit} (intermediate-save), {@code submit}, {@code rework} and
     * {@code revise} (save), {@code approve} and {@code supersede} (finalize, with identity verification); the deadlines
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
        List<String> states = states(list(require(keys, STATES, STATES), STATES));
        Map<String, Transition> transitions = new LinkedHashMap<>();
        List<?> declared = list(require(keys, TRANSITIONS, TRANSITIONS), TRANSITIONS);
        for (int index = 0; index < declared.size(); index++) {
            String path = TRANSITIONS + "[" + index + "]";
            Transition transition = transition(declared.get(index), path, states);
            if (transitions.putIfAbsent(transition.name(), transition) != null) {
                throw new Malformed(path + "." + NAME + ": duplicate transition name");
            }
        }
        List<Deadline> deadlines = new ArrayList<>();
        if (keys.containsKey(DEADLINES)) {
            List<?> entries = list(require(keys, DEADLINES, DEADLINES), DEADLINES);
            for (int index = 0; index < entries.size(); index++) {
                deadlines.add(deadline(entries.get(index), DEADLINES + "[" + index + "]", states));
            }
        }
        List<Stage> stages = keys.containsKey(STAGES) ? stages(list(require(keys, STAGES, STAGES), STAGES)) : List.of();
        return new Workflow(states, transitions, deadlines, stages);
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
        String name = string(keys, NAME, path);
        String part = string(keys, PART, path);
        List<String> after = keys.containsKey(AFTER) ? strings(keys, AFTER, path) : List.of();
        @Nullable Condition when = keys.containsKey(WHEN) ? condition(keys.get(WHEN), path + "." + WHEN) : null;
        List<String> narrative = keys.containsKey(NARRATIVE) ? strings(keys, NARRATIVE, path) : List.of();
        for (int position = 0; position < narrative.size(); position++) {
            if (!isSegment(narrative.get(position))) {
                throw new Malformed(path + "." + NARRATIVE + "[" + position + "]: not a name segment");
            }
        }
        return new Stage(name, part, after, when, narrative, verifyIdentity(keys, COMPLETE, path),
                verifyIdentity(keys, REOPEN, path));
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

    /** The {@code verify-identity} of an operation of a stage, {@code false} when it or the operation is absent. */
    private static boolean verifyIdentity(Map<String, @Nullable Object> keys, String operation, String path) {
        if (!keys.containsKey(operation)) {
            return false;
        }
        String operationPath = path + "." + operation;
        Map<String, @Nullable Object> declared = mapping(keys.get(operation), operationPath, OPERATION_KEYS);
        if (!declared.containsKey(VERIFY_IDENTITY)) {
            return false;
        }
        if (!(declared.get(VERIFY_IDENTITY) instanceof Boolean verify)) {
            throw new Malformed(operationPath + "." + VERIFY_IDENTITY + ": not a boolean");
        }
        return verify;
    }

    /**
     * Refuses a cycle of {@code after}, a stage after itself included, naming the first stage of the file that lies on
     * one. One linear pass of Kahn's algorithm, with the number of unsettled predecessors per stage and a queue of the
     * stages whose predecessors are all settled, settles every stage no cycle reaches, in time linear in the stages and
     * their {@code after} entries. Only when stages remain, each on a cycle or after one, are they searched once more,
     * again in linear time ({@link #onCycle}), for the stages that lie on a cycle. The number of stages and entries is
     * bounded by the size of the workflow file, at most {@value #MAX_FILE_BYTES} bytes; there is no further limit.
     */
    private static void refuseCycles(List<Stage> stages) {
        Map<String, List<String>> after = new LinkedHashMap<>();
        Map<String, List<String>> successors = new HashMap<>();
        Map<String, Integer> unsettled = new HashMap<>();
        for (Stage stage : stages) {
            after.put(stage.name(), stage.after());
            unsettled.put(stage.name(), stage.after().size());
            for (String predecessor : stage.after()) {
                successors.computeIfAbsent(predecessor, name -> new ArrayList<>()).add(stage.name());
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
        Set<String> cyclic = onCycle(after, settled);
        for (int index = 0; index < stages.size(); index++) {
            if (cyclic.contains(stages.get(index).name())) {
                throw new Malformed(STAGES + "[" + index + "]." + AFTER + ": a cycle of after");
            }
        }
    }

    /**
     * The stages that lie on a cycle of {@code after}: those of a strongly connected component of more than one stage,
     * and a stage after itself, found among the stages Kahn's pass left unsettled by Tarjan's algorithm over an explicit
     * stack, in time linear in those stages and their {@code after} entries.
     *
     * @param after   the predecessors of every stage
     * @param settled the stages no cycle reaches
     * @return the stages on a cycle
     */
    private static Set<String> onCycle(Map<String, List<String>> after, Set<String> settled) {
        return new CycleSearch(after, settled).run();
    }

    /**
     * Tarjan's algorithm of {@link #onCycle} over an explicit stack of {@link Visit}s, each stage entered once and each
     * of its {@code after} entries followed once, so the search is linear in the unsettled stages and their entries.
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
     * A stage of {@link #onCycle} under visit, with the predecessors not yet followed.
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

    private static List<String> states(List<?> list) {
        if (list.isEmpty()) {
            throw new Malformed(STATES + ": an empty list");
        }
        List<String> states = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (int index = 0; index < list.size(); index++) {
            String path = STATES + "[" + index + "]";
            if (!(list.get(index) instanceof String state) || state.isBlank()) {
                throw new Malformed(path + ": not a non-blank string");
            }
            if (!seen.add(state)) {
                throw new Malformed(path + ": duplicate state");
            }
            states.add(state);
        }
        return states;
    }

    private static Transition transition(@Nullable Object entry, String path, List<String> states) {
        Map<String, @Nullable Object> keys = mapping(entry, path, TRANSITION_KEYS);
        String name = string(keys, NAME, path);
        String from = state(keys, FROM, path, states);
        String to = state(keys, TO, path, states);
        Mechanism mechanism = Mechanism.fromFileName(string(keys, MECHANISM, path))
                .orElseThrow(() -> new Malformed(path + "." + MECHANISM + ": unknown mechanism"));
        boolean verifyIdentity = Transition.defaultVerifyIdentity(mechanism);
        if (keys.containsKey(VERIFY_IDENTITY)) {
            if (!(keys.get(VERIFY_IDENTITY) instanceof Boolean declared)) {
                throw new Malformed(path + "." + VERIFY_IDENTITY + ": not a boolean");
            }
            verifyIdentity = declared;
        }
        if (mechanism == Mechanism.INTERMEDIATE_SAVE && verifyIdentity) {
            throw new Malformed(path + "." + VERIFY_IDENTITY + ": not allowed for the mechanism intermediate-save");
        }
        if (mechanism == Mechanism.INTERMEDIATE_SAVE && !from.equals(to)) {
            throw new Malformed(path + "." + TO + ": an intermediate-save keeps the state");
        }
        return new Transition(name, from, to, mechanism, verifyIdentity);
    }

    private static Deadline deadline(@Nullable Object entry, String path, List<String> states) {
        Map<String, @Nullable Object> keys = mapping(entry, path, DEADLINE_KEYS);
        String state = state(keys, STATE, path, states);
        List<String> rules = DEADLINE_RULES.stream().filter(keys::containsKey).toList();
        if (rules.size() != 1) {
            throw new Malformed(path + ": not exactly one of within, review-interval and field");
        }
        Deadline.Rule rule = switch (rules.getFirst()) {
            case WITHIN -> new Deadline.Within(duration(keys, WITHIN, path));
            case REVIEW_INTERVAL -> new Deadline.ReviewInterval(duration(keys, REVIEW_INTERVAL, path));
            default -> new Deadline.DateField(string(keys, FIELD, path));
        };
        return new Deadline(state, rule, keys.containsKey(WHEN) ? condition(keys.get(WHEN), path + "." + WHEN) : null);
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
     * overflows is refused like any other: on Java 21, {@link Period#parse(CharSequence)} throws an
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
        } catch (DateTimeParseException notAPeriod) {
            return timeBased(text, problem);
        } catch (ArithmeticException overflow) {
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
        } catch (DateTimeParseException | ArithmeticException notADuration) {
            throw new Malformed(problem);
        }
    }

    private static String state(Map<String, @Nullable Object> keys, String key, String path, List<String> states) {
        String state = string(keys, key, path);
        if (!states.contains(state)) {
            throw new Malformed(path + "." + key + ": names no state of the workflow");
        }
        return state;
    }

    private static Map<String, @Nullable Object> mapping(@Nullable Object value, String path, Set<String> allowed) {
        if (!(value instanceof Map<?, ?> map)) {
            throw new Malformed(path + ": not a mapping");
        }
        Map<String, @Nullable Object> keys = new LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : map.entrySet()) {
            if (!(entry.getKey() instanceof String key) || !allowed.contains(key)) {
                throw new Malformed(path + ": unknown key");
            }
            keys.put(key, entry.getValue());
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
            throw new Malformed(keyPath + ": not a non-blank string");
        }
        return text;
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
     * The initial state, the first state of the file: the state of a document whose data hold no {@code state}.
     *
     * @return the first state
     */
    public String initialState() {
        return stateNames.getFirst();
    }

    /**
     * The transitions of the workflow.
     *
     * @return the transitions in file order, unmodifiable
     */
    public List<Transition> transitions() {
        return List.copyOf(transitionsByName.values());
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
     * @param name         the name of the transition
     * @param currentState the current state of the document
     * @return {@link FormsOutcome#OK} with the transition, or {@link FormsOutcome#TRANSITION_REFUSED} for a name the
     *         workflow does not have or a transition whose {@code from} is not the current state; the detail names
     *         neither the transition nor the state
     * @throws NullPointerException if an argument is {@code null}
     */
    public FormsResult<Transition> transition(String name, String currentState) {
        Objects.requireNonNull(name, NAME);
        Objects.requireNonNull(currentState, "currentState");
        Transition transition = transitionsByName.get(name);
        if (transition == null) {
            return FormsResult.of(FormsOutcome.TRANSITION_REFUSED, "transition: not in the workflow");
        }
        if (!transition.from().equals(currentState)) {
            return FormsResult.of(FormsOutcome.TRANSITION_REFUSED, DocumentTransitions.NOT_IN_CURRENT_STATE);
        }
        return FormsResult.ok(transition);
    }

    /**
     * Finds a transition of the workflow by its name alone, whatever the current state; transition names are unique
     * within a workflow.
     *
     * @param name the name of the transition
     * @return the transition, or empty for a name the workflow does not have
     * @throws NullPointerException if {@code name} is {@code null}
     */
    public Optional<Transition> transition(String name) {
        Objects.requireNonNull(name, NAME);
        return Optional.ofNullable(transitionsByName.get(name));
    }

    /** A workflow the loader does not accept, carrying the detail: the key path and the rule. */
    private static final class Malformed extends RuntimeException {

        private static final long serialVersionUID = 1L;

        Malformed(String detail) {
            super(detail, null, false, false);
        }
    }
}
