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
import java.util.Set;


import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import org.jspecify.annotations.Nullable;

/**
 * The stages and the deadlines of a kind of document (GDR-FORMS-5, GDR-FORMS-6), read from a YAML file of their own
 * beside the unit of the states and transitions ({@link DocumentUnits}). One file serves the library and the
 * application: the library reads the keys below, and every key that starts with {@code x-} is kept for the
 * application, in the root and in the mapping of a deadline, a stage and a stage operation; the library accepts such a
 * key with any value and reads none. A condition ({@code when}) is of the condition language and takes no such key.
 * <p>
 * The file holds these keys, both optional:
 * <ul>
 * <li>{@code deadlines}, a list of entries with the key {@code state}, exactly one of {@code within},
 * {@code review-interval} and {@code field}, with {@code field} the optional {@code offset} (a duration added to the
 * value of the field), the optional {@code met-by} (a field that ends the deadline once it is set) and the optional
 * condition {@code when} of the condition language, {@link Condition}. {@code field} and {@code met-by} name a top-level
 * property, or with a JSON Pointer (RFC 6901), a text that starts with {@code /}, a field of the document joined with
 * its parts.</li>
 * <li>{@code stages}, the stages within a document ({@link Stage}: {@code name}, {@code part},
 * {@code after}, {@code when}, {@code narrative}, and {@code complete} and {@code reopen}, each a mapping with the
 * optional boolean {@code step-up}, {@code false} by default, and the optional {@code right}).</li>
 * </ul>
 * The name of a stage is written into the commits of its stage operations (GDR-FORMS-5), so it is at most
 * {@value #MAX_NAME_LENGTH} characters without whitespace and without a control character. The deadlines are evaluated
 * by {@link Deadlines} (GDR-FORMS-6), computed from the index and the history of the state and never stored.
 * {@link #defaultStages()} holds the deadlines of the default workflow of GDR-FORMS-5. The state a deadline names is
 * checked against the unit of the kind by {@link DocumentDefinition#of}.
 * <p>
 * The file is read as YAML within the JSON data model of ADR-0008 through the reader of the other files of the
 * configuration, with its bounds, and at most {@value #MAX_FILE_BYTES} bytes. A file the loader does not accept is
 * the passed-on {@link StoreOutcome#MALFORMED}: a file too large, not UTF-8 or not YAML of the data model, a root that
 * is not a mapping, a missing key, an unknown key that does not start with {@code x-}, a value of the wrong type, a
 * stage name outside its form, a {@code step-up} that is not a boolean, a deadline whose state is no non-blank string,
 * a deadline without or with more than one rule, an {@code offset} without {@code field}, a duration that is not a
 * positive ISO 8601 duration, a {@code field} or a {@code met-by} that is blank or starts with {@code /} and is no
 * JSON Pointer, a {@code when} the condition language refuses (malformed, or beyond a bound of {@link Condition}), a
 * duplicate stage name, a part another stage owns, an {@code after} that names no stage, a cycle of {@code after},
 * and a narrative name that is no name segment.
 * The detail names the file, the key path, positions counted from 0, and the rule
 * ({@code workflows/approval.yaml: deadlines[1].within: not a positive ISO 8601 duration}), or the line and column of
 * the text, never a configured value (GDR-NFR-3). A stage set is immutable and may serve every thread.
 *
 * @since 0.1
 */
public final class StageSet {

    /** The largest file the loader reads, in bytes (1 MiB), the bound of the other files of the configuration. */
    public static final int MAX_FILE_BYTES = KindConfiguration.MAX_FILE_BYTES;

    /** The longest name of a stage, in characters. */
    public static final int MAX_NAME_LENGTH = 255;

    /** The rule of a key the library does not read and the file does not keep for the application. */
    private static final String UNKNOWN_KEY = ": unknown key";

    /** The prefix of the keys the file keeps for the application. */
    private static final String APPLICATION_PREFIX = "x-";

    /** U+202A LEFT-TO-RIGHT EMBEDDING, the first of the bidirectional formatting characters refused in a name. */
    private static final int BIDI_FIRST = 0x202A;

    /** U+202E RIGHT-TO-LEFT OVERRIDE, the last of the bidirectional formatting characters refused in a name. */
    private static final int BIDI_LAST = 0x202E;

    private static final String NOT_A_NAME = ": not a non-blank string";

    private static final String DEADLINES = "deadlines";
    private static final String NAME = "name";
    private static final String STEP_UP = "step-up";
    private static final String RIGHT = "right";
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

    private static final Set<String> ROOT_KEYS = Set.of(DEADLINES, STAGES);
    private static final Set<String> STAGE_KEYS = Set.of(NAME, PART, AFTER, WHEN, NARRATIVE, COMPLETE, REOPEN);
    private static final Set<String> OPERATION_KEYS = Set.of(STEP_UP, RIGHT);
    private static final Set<String> DEADLINE_KEYS = Set.of(STATE, WITHIN, REVIEW_INTERVAL, FIELD, OFFSET, MET_BY,
            WHEN);
    private static final List<String> DEADLINE_RULES = List.of(WITHIN, REVIEW_INTERVAL, FIELD);

    /** The path the default stages are read under. */
    private static final String DEFAULT_PATH = "default stages";

    private static final String DEFAULT_TEXT = """
            deadlines:
              - { state: review,   within: P14D }
              - { state: approved, review-interval: P1Y }
            """;

    private static final YamlReader YAML = new YamlReader();

    private static final StageSet DEFAULT = Objects.requireNonNull(
            parse(DEFAULT_PATH, DEFAULT_TEXT.getBytes(StandardCharsets.UTF_8)).value(), "the default stages");

    private static final StageSet NONE = new StageSet(List.of(), List.of());

    private final List<Deadline> declaredDeadlines;
    private final List<Stage> declaredStages;

    private StageSet(List<Deadline> deadlines, List<Stage> stages) {
        this.declaredDeadlines = List.copyOf(deadlines);
        this.declaredStages = List.copyOf(stages);
    }

    /**
     * The deadlines of the default workflow (GDR-FORMS-5): {@code review} within 14 days and {@code approved} with a
     * review interval of one year; no stage.
     *
     * @return the default stage set
     */
    public static StageSet defaultStages() {
        return DEFAULT;
    }

    /**
     * A kind without stages and without deadlines.
     *
     * @return the empty stage set
     */
    public static StageSet none() {
        return NONE;
    }

    /**
     * Reads a file of stages and deadlines.
     *
     * @param path    the path of the file, named in the detail of a refusal
     * @param content the content of the file
     * @return {@link FormsOutcome#OK} with the stage set, or the passed-on {@link StoreOutcome#MALFORMED}
     * @throws NullPointerException if an argument is {@code null}
     */
    public static FormsResult<StageSet> parse(String path, byte[] content) {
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
                "line 1, column 1: a file that is not a mapping");
        if (!root.isOk()) {
            return malformed(path, Objects.requireNonNull(root.detail()));
        }
        try {
            return FormsResult.ok(stageSet(Objects.requireNonNull(root.value())));
        } catch (Malformed e) {
            return malformed(path, Objects.requireNonNull(e.getMessage()));
        }
    }

    private static StageSet stageSet(Map<String, @Nullable Object> root) {
        Map<String, @Nullable Object> keys = mapping(root, "the root", ROOT_KEYS);
        List<Deadline> deadlines = new ArrayList<>();
        if (keys.containsKey(DEADLINES)) {
            List<?> entries = list(require(keys, DEADLINES, DEADLINES), DEADLINES);
            for (int index = 0; index < entries.size(); index++) {
                deadlines.add(deadline(entries.get(index), DEADLINES + "[" + index + "]"));
            }
        }
        List<Stage> stages = keys.containsKey(STAGES) ? stages(list(require(keys, STAGES, STAGES), STAGES)) : List.of();
        return new StageSet(deadlines, stages);
    }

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
     * is bounded by the size of the file, at most {@value #MAX_FILE_BYTES} bytes; there is no further limit.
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

    private static Deadline deadline(@Nullable Object entry, String path) {
        Map<String, @Nullable Object> keys = mapping(entry, path, DEADLINE_KEYS);
        String state = string(keys, STATE, path);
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
        if (text.length() > MAX_NAME_LENGTH || text.chars().anyMatch(StageSet::breaksName)) {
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
     * The deadlines of the kind, evaluated by {@link Deadlines}.
     *
     * @return the deadlines in file order, unmodifiable
     */
    public List<Deadline> deadlines() {
        return declaredDeadlines;
    }

    /**
     * The stages within a document of the kind (GDR-FORMS-5), whose status {@link Stages} derives.
     *
     * @return the stages in file order, unmodifiable; empty for a file without the key {@code stages}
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

    /** A file the loader does not accept, carrying the detail: the key path and the rule. */
    private static final class Malformed extends RuntimeException {

        private static final long serialVersionUID = 1L;

        Malformed(String detail) {
            super(detail, null, false, false);
        }
    }
}
