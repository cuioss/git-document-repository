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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Stream;


import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.TypedGenerator;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The states and transitions of a workflow (GDR-FORMS-5): the default unit, a unit with states of its own, every
 * refusal at load as the passed-on {@link StoreOutcome#MALFORMED} whose detail names the file, the line and the
 * column of each finding and its rule, and {@link FormsOutcome#TRANSITION_REFUSED} for a transition the unit does not
 * allow. No detail carries a configured value (GDR-NFR-3).
 * <p>
 * The default unit and the ids of the rules are literals, being the contract; the names of states and transitions of
 * a unit are generated from lower-case letters, the only letters the text format admits in a name. The rules of the
 * frozen state are held in {@link FrozenStateTest}, those of {@code reopen-on-save} in {@link ReopenOnSaveTest}, those
 * of the stages and deadlines in {@link StageSetTest}.
 */
@EnableGeneratorController
@DisplayName("DocumentUnits (GDR-FORMS-5)")
class DocumentUnitsTest {

    static final String PATH = TestWorkflow.UNIT_PATH;

    private static final TypedGenerator<String> NAMES =
            Generators.uniqueValues(Generators.strings("abcdefghijklmnopqrstuvwxyz", 12, 20));

    /** One finding of a detail: the file, the line, the column and the id of the rule, and nothing else. */
    private static final String PLACE = Pattern.quote(PATH) + ":\\d+:\\d+: [a-z]+\\.[a-z-]+";

    /** A detail: its findings, and the note that the unit has more of them. */
    private static final Pattern DETAIL = Pattern.compile(PLACE + "(; " + PLACE + ")*(; and further findings)?");

    /** A name of lower-case letters, which no id of a rule and no path of a test holds. */
    static String name() {
        return NAMES.next();
    }

    /** Reads a unit from its body ({@link TestWorkflow#text}). */
    static FormsResult<DocumentUnits> parse(String body) {
        return parseText(TestWorkflow.text(body));
    }

    private static FormsResult<DocumentUnits> parseText(String text) {
        return DocumentUnits.parse(PATH, text.getBytes(StandardCharsets.UTF_8));
    }

    /** The unit of a body ({@link TestWorkflow#text}), asserted to be read. */
    static DocumentUnits units(String body) {
        var result = parse(body);
        assertTrue(result.isOk(), () -> "the unit is read: " + result.detail());
        return Objects.requireNonNull(result.value(), "a success carries the unit");
    }

    /**
     * Asserts that a unit was refused as {@link StoreOutcome#MALFORMED} with a detail of findings alone, one of them
     * of the rule on a line that holds the marker.
     *
     * @param result  the result of reading the unit
     * @param body    the body of the unit ({@link TestWorkflow#text})
     * @param marker  a text of the line the finding names, {@code null} for any line
     * @param rule    the id of the rule, {@code null} for any rule
     * @param message what the unit breaks
     */
    static void assertFinding(FormsResult<?> result, String body, @Nullable String marker, @Nullable String rule,
            String message) {
        assertFindingIn(result, TestWorkflow.text(body), marker, rule, message);
    }

    private static void assertFindingIn(FormsResult<?> result, String text, @Nullable String marker,
            @Nullable String rule, String message) {
        assertEquals(new FormsResult.PassedOn(StoreOutcome.MALFORMED), result.outcome(), message + ": malformed");
        String detail = Objects.requireNonNull(result.detail(), "a refusal carries a detail");
        assertTrue(DETAIL.matcher(detail).matches(),
                () -> message + ": the file, the place and the rule of each finding, and no value: " + detail);
        List<String> lines = new ArrayList<>();
        String[] all = text.split("\n", -1);
        for (int index = 0; index < all.length; index++) {
            if (marker == null || all[index].contains(marker)) {
                lines.add(String.valueOf(index + 1));
            }
        }
        assertFalse(lines.isEmpty(), () -> message + ": the unit holds the marker");
        Pattern expected = Pattern.compile(Pattern.quote(PATH) + ":(" + String.join("|", lines) + "):\\d+: "
                + (rule == null ? "[a-z.-]+" : Pattern.quote(rule)));
        assertTrue(Arrays.stream(detail.replace("; and further findings", "").split("; "))
                        .anyMatch(place -> expected.matcher(place).matches()),
                () -> message + ": a finding of " + rule + " on the line of the marker: " + detail);
    }

    @Nested
    @DisplayName("Default unit")
    class DefaultUnit {

        @Test
        @DisplayName("GDR-FORMS-5: the default unit has the states of GDR-FORMS-5 with their marks")
        void states() {
            var units = DocumentUnits.defaultUnits();

            assertAll(
                    () -> assertEquals(List.of("draft", "review", "approved", "superseded"), units.states(),
                            "the states"),
                    () -> assertEquals("draft", units.initialState(), "the initial state"),
                    () -> assertEquals(List.of(false, false, true, true),
                            units.states().stream().map(units::isFinalized).toList(), "the finalized states"),
                    () -> assertEquals(List.of(false, false, false, false),
                            units.states().stream().map(units::isFrozen).toList(), "no frozen state"),
                    () -> assertFalse(units.hasFrozenState(), "no frozen state at all"),
                    () -> assertEquals(Optional.empty(), units.reopenOnSave(), "no reopening on save"),
                    () -> assertEquals(List.of(Optional.empty(), Optional.empty(), Optional.empty(),
                                    Optional.empty()), units.states().stream().map(units::notify).toList(),
                            "no state notifies"),
                    () -> assertEquals(List.of(Optional.of("save"), Optional.of("save"), Optional.empty(),
                                    Optional.empty()), units.states().stream()
                                    .map(state -> units.save(state).map(Transition::id)).toList(),
                            "draft and review offer the transition save"),
                    () -> assertTrue(units.transitions().stream().allMatch(declared -> declared.right() == null),
                            "no transition declares a right"),
                    () -> assertEquals("default@1", units.reference(), "the id and the version of the unit"));
        }

        @Test
        @DisplayName("GDR-FORMS-5: the default unit has the transitions of GDR-FORMS-5 with their mechanisms and"
                + " identity verification")
        void transitions() {
            var units = DocumentUnits.defaultUnits();
            var save = new Transition("save", "draft", "draft", Mechanism.SAVE, false, null);
            var amend = new Transition("save", "review", "review", Mechanism.SAVE, false, null);
            var edit = new Transition("edit", "draft", "draft", Mechanism.INTERMEDIATE_SAVE, false, null);
            var submit = new Transition("submit", "draft", "review", Mechanism.SAVE, false, null);
            var approve = new Transition("approve", "review", "approved", Mechanism.FINALIZE, true, null);
            var rework = new Transition("rework", "review", "draft", Mechanism.SAVE, false, null);
            var revise = new Transition("revise", "approved", "draft", Mechanism.SAVE, false, null);
            var supersede = new Transition("supersede", "approved", "superseded", Mechanism.FINALIZE, true, null);

            assertAll(
                    () -> assertEquals(List.of(save, edit, submit, amend, approve, rework, revise, supersede),
                            units.transitions(), "the transitions in the order of the unit"),
                    () -> assertEquals(List.of(save, edit, submit), units.transitions("draft"), "out of draft"),
                    () -> assertEquals(List.of(amend, approve, rework), units.transitions("review"),
                            "out of review"),
                    () -> assertEquals(List.of(Optional.of(save), Optional.of(amend), Optional.empty()),
                            List.of(units.save("draft"), units.save("review"), units.save("approved")),
                            "the transition save of each state"),
                    () -> assertEquals(Optional.of(save), units.transition("save"),
                            "by its id alone the one of the first state"),
                    () -> assertEquals(List.of(revise, supersede), units.transitions("approved"),
                            "out of approved"),
                    () -> assertEquals(List.of(), units.transitions("superseded"), "none out of superseded"),
                    () -> assertEquals(Optional.of(approve), units.transition("approve"), "by its id"),
                    () -> assertEquals(Optional.empty(), units.transition(name()), "no such id"));
        }

        @Test
        @DisplayName("GDR-FORMS-5: a transition is found in its from state and refused otherwise")
        void transitionInItsState() {
            var units = DocumentUnits.defaultUnits();
            var unknown = name();

            assertAll(
                    () -> assertEquals(FormsResult.ok(new Transition("submit", "draft", "review", Mechanism.SAVE,
                            false, null)), units.transition("submit", "draft"), "allowed"),
                    () -> assertEquals(FormsResult.of(FormsOutcome.TRANSITION_REFUSED,
                                    "transition: not allowed in the current state"), units.transition("approve", "draft"),
                            "not from the current state"),
                    () -> assertEquals(FormsResult.of(FormsOutcome.TRANSITION_REFUSED,
                                    "transition: not in the workflow"), units.transition(unknown, "draft"),
                            "not in the workflow"));
        }
    }

    @Nested
    @DisplayName("Unit file")
    class UnitFile {

        /** A unit of two states and one transition: the first state, the second, the transition, its clause. */
        private static final String TWO_STATES = """
                start %1$s

                state %1$s
                    link next %3$s [noop] ()
                        %4$s
                        do doc.perform
                            performed -> %2$s

                state %2$s terminal done success
                """;

        @Test
        @DisplayName("GDR-FORMS-5: a unit with states of its own")
        void ownStates() {
            var open = name();
            var closed = name();
            var close = name();

            var units = units(TWO_STATES.formatted(open, closed, close, "mechanism finalize"));

            assertAll(
                    () -> assertEquals(List.of(open, closed), units.states(), "the states"),
                    () -> assertEquals(open, units.initialState(), "the initial state"),
                    () -> assertEquals(FormsResult.ok(new Transition(close, open, closed, Mechanism.FINALIZE, true,
                            null)), units.transition(close, open), "the transition"),
                    () -> assertEquals(List.of(), units.transitions(closed), "no transition out of the last state"));
        }

        @Test
        @DisplayName("GDR-FORMS-5: the mechanism release is refused like an unknown mechanism, finalize is accepted")
        void releaseRefusedFinalizeAccepted() {
            var from = name();
            var to = name();
            var transition = name();
            String released = TWO_STATES.formatted(from, to, transition, "mechanism release");

            var release = parse(released);
            var unknown = parse(TWO_STATES.formatted(from, to, transition, "mechanism " + name()));
            var finalize = parse(TWO_STATES.formatted(from, to, transition, "mechanism finalize"));

            assertAll(
                    () -> assertFinding(release, released, "mechanism release", DocumentDialect.CLAUSE_RULE,
                            "release is no mechanism"),
                    () -> assertEquals(unknown, release, "refused exactly like an unknown mechanism"),
                    () -> assertEquals(FormsResult.ok(new Transition(transition, from, to, Mechanism.FINALIZE, true,
                            null)), Objects.requireNonNull(finalize.value(), "finalize is read")
                            .transition(transition, from), "finalize is accepted"));
        }

        static Stream<Arguments> refused() {
            String a = name();
            String b = name();
            String c = name();
            String t = name();
            String u = name();
            String base = TWO_STATES.formatted(a, b, t, "mechanism save");
            String link = "    link next " + t + " [noop] ()\n";
            String route = "            performed -> " + b + "\n";
            String loop = """
                    start %1$s

                    state %1$s
                        link next %3$s [noop] ()
                            mechanism intermediate-save
                            %5$s
                            do doc.perform
                                performed -> %1$s
                        link next %4$s [noop] ()
                            do doc.perform
                                performed -> %2$s

                    state %2$s terminal done success
                    """;
            String back = """
                    start %1$s

                    state %1$s
                        link next %3$s [noop] ()
                            do doc.perform
                                performed -> %2$s

                    state %2$s
                        link next %4$s [noop] ()
                            do doc.perform
                                performed -> %1$s
                    """;
            return Stream.of(
                    Arguments.of("a text that is no unit", "- " + a + "\n", null, null),
                    Arguments.of("a unit without its header line", "---\ntype: document\n---\n" + base, null, null),
                    Arguments.of("a unit without a scope", TestWorkflow.text(base).replace("scope document\n", ""),
                            "start " + a, "dsl.missing-scope"),
                    Arguments.of("a unit of another scope", TestWorkflow.text(base).replace("scope document",
                            "scope " + c), "scope " + c, null),
                    Arguments.of("a unit without a start state", TestWorkflow.text(base.replace("start " + a + "\n",
                            "")), "state " + a, "dsl.structure"),
                    Arguments.of("a line that is no clause of the header", TestWorkflow.text(c + " 1\n" + base),
                            c + " 1", "dsl.structure"),
                    Arguments.of("a unit without a state", TestWorkflow.text("start " + a + "\n"), "start " + a,
                            "dsl.structure"),
                    Arguments.of("a state whose id is a number", TestWorkflow.text(base
                            + "\nstate 1 terminal done success\n"), "state 1", "dsl.structure"),
                    Arguments.of("a state declared twice", TestWorkflow.text(base + "\nstate " + b
                            + " terminal done success\n"), "state " + b, "dsl.duplicate-id"),
                    Arguments.of("a state that neither waits nor is terminal", TestWorkflow.text(base.replace(
                            "state " + b + " terminal done success", "state " + b)), "state " + b, "dsl.structure"),
                    Arguments.of("a state no transition reaches", TestWorkflow.text(base + "\nstate " + c
                            + " terminal done success\n"), "state " + c, "verify.graph"),
                    Arguments.of("a start state the unit does not have", TestWorkflow.text(base.replace(
                            "start " + a, "start " + c)), null, "verify.graph"),
                    Arguments.of("a transition into a state the unit does not have", TestWorkflow.text(base.replace(
                            route, "            performed -> " + c + "\n")), "performed -> " + c, "verify.graph"),
                    Arguments.of("a state that runs an action instead of waiting", TestWorkflow.text("""
                            start %1$s

                            state %1$s
                                auto doc.perform
                                    performed -> %2$s

                            state %2$s terminal done success
                            """.formatted(a, b)), "state " + a, "document.state-body"),
                    Arguments.of("a line that is no clause of a transition", TestWorkflow.text(base.replace(
                            "mechanism save", c + " 1")), c + " 1", "dsl.structure"),
                    Arguments.of("a line that is no clause of a state", TestWorkflow.text(base.replace(link,
                            "    " + c + " 1\n" + link)), c + " 1", "dsl.structure"),
                    Arguments.of("an unknown mechanism", TestWorkflow.text(base.replace("mechanism save",
                            "mechanism " + c)), "mechanism " + c, "document.clause"),
                    Arguments.of("a mechanism of two words", TestWorkflow.text(base.replace("mechanism save",
                            "mechanism save finalize")), "mechanism save", "document.clause"),
                    Arguments.of("a step-up that is neither yes nor no", TestWorkflow.text(base.replace(
                            "mechanism save", "step-up true")), "step-up true", "document.clause"),
                    Arguments.of("a right of two values", TestWorkflow.text(base.replace("mechanism save",
                            "right " + c + " " + u)), "right " + c, "document.clause"),
                    Arguments.of("a right without a value", TestWorkflow.text(base.replace("mechanism save",
                            "right")), "        right", "document.clause"),
                    Arguments.of("a clause twice on one transition", TestWorkflow.text(base.replace(
                                    "mechanism save\n", "mechanism save\n        mechanism save\n")), "mechanism save",
                            "document.clause-once"),
                    Arguments.of("a finalized with a value", TestWorkflow.text(base + "    finalized yes\n"),
                            "finalized yes", "document.clause"),
                    Arguments.of("a frozen with a value", TestWorkflow.text(base + "    finalized\n    frozen no\n"),
                            "frozen no", "document.clause"),
                    Arguments.of("a notify that names a team alone", TestWorkflow.text(base + "    notify " + c
                            + "\n"), "notify " + c, "document.clause"),
                    Arguments.of("a notify with an empty role", TestWorkflow.text(base + "    notify " + c + "/\n"),
                            "notify " + c, "document.clause"),
                    Arguments.of("a notify of two values", TestWorkflow.text(base + "    notify " + c + "/" + u + " "
                            + u + "\n"), "notify " + c, "document.clause"),
                    Arguments.of("the id of a transition twice", TestWorkflow.text(back.formatted(a, b, t, t)),
                            "link next " + t, "document.transition-id"),
                    Arguments.of("the id of a transition twice in one state", TestWorkflow.text(base.replace(link,
                            link + "        do doc.perform\n" + route + link)), "link next " + t, null),
                    Arguments.of("an id with the reserved prefix", TestWorkflow.text(base.replace("link next " + t,
                            "link next gdr-" + t)), "link next gdr-", "document.transition-id"),
                    Arguments.of("an id of more than 255 characters", TestWorkflow.text(base.replace(
                            "link next " + t, "link next " + "a".repeat(256))), "link next ", null),
                    Arguments.of("an id with an upper-case letter", TestWorkflow.text(base.replace("link next " + t,
                            "link next X" + t)), "link next X", "dsl.structure"),
                    Arguments.of("an id with a dot", TestWorkflow.text(base.replace("link next " + t,
                            "link next " + c + "." + t)), "link next " + c, "dsl.structure"),
                    Arguments.of("an id with a letter beyond ASCII", TestWorkflow.text(base.replace("link next " + t,
                            "link next \u00e4" + t)), "link next \u00e4", "dsl.structure"),
                    Arguments.of("an id with a no-break space", TestWorkflow.text(base.replace("link next " + t,
                            "link next " + c + "\u00a0" + t)), "link next " + c, "dsl.structure"),
                    Arguments.of("an id with a control character", TestWorkflow.text(base.replace("link next " + t,
                            "link next " + c + "\u0007" + t)), "link next " + c, "dsl.structure"),
                    Arguments.of("an id with a bidirectional control", TestWorkflow.text(base.replace(
                            "link next " + t, "link next " + c + "\u202e" + t)), "link next " + c, null),
                    Arguments.of("a transition that takes a form", TestWorkflow.text(base.replace("[noop]",
                            "[submit]")), "link next " + t, "document.transition-form"),
                    Arguments.of("an intermediate-save that changes the state", TestWorkflow.text(base.replace(
                                    "mechanism save", "mechanism intermediate-save")), "link next " + t,
                            "document.intermediate-save"),
                    Arguments.of("an intermediate-save with identity verification", TestWorkflow.text(loop.formatted(
                            a, b, t, u, "step-up yes")), "link next " + t, "document.intermediate-save"),
                    Arguments.of("an intermediate-save that names a person", TestWorkflow.text(loop.formatted(a, b, t,
                            u, "distinct-from " + u)), "link next " + t, "document.intermediate-save"),
                    Arguments.of("a distinct-from without a name", TestWorkflow.text(base.replace("mechanism save",
                            "distinct-from")), "distinct-from", "document.clause"),
                    Arguments.of("a distinct-from that names no transition", TestWorkflow.text(base.replace(
                            "mechanism save", "distinct-from " + c)), "link next " + t, "document.distinct-from"),
                    Arguments.of("a distinct-from that names its own transition", TestWorkflow.text(base.replace(
                            "mechanism save", "distinct-from " + t)), "link next " + t, "document.distinct-from"),
                    Arguments.of("a distinct-from that names an intermediate-save", TestWorkflow.text(loop.formatted(
                                    a, b, t, u, "step-up no").replace("link next " + u + " [noop] ()\n",
                                    "link next " + u + " [noop] ()\n        distinct-from " + t + "\n")), "link next " + u,
                            "document.distinct-from"),
                    Arguments.of("a transition that leads to an exit of the unit, no state", """
                            ---
                            type: document
                            exit: done
                            ---
                            workflow default version 1 format 1
                            scope document
                            start %1$s

                            state %1$s
                                link next %2$s [noop] ()
                                    do doc.perform
                                        performed -> done
                            """.formatted(a, t), null, "document.route-target"));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("refused")
        @DisplayName("GDR-FORMS-5: a unit the loader refuses is MALFORMED, naming the place and the rule, never a"
                + " value")
        void malformed(String name, String text, @Nullable String marker, @Nullable String rule) {
            var result = parseText(text);

            assertFindingIn(result, text, marker, rule, name);
        }

        @Test
        @DisplayName("GDR-FORMS-5: equivalent units are refused alike: the indentation and blank lines do not count")
        void equivalentUnits() {
            var from = name();
            var to = name();
            var transition = name();
            String indented = TWO_STATES.formatted(from, to, transition, "mechanism release");
            String flat = indented.replace("        mechanism", "mechanism").replace("\n\n", "\n");

            var first = parse(indented);
            var second = parse(flat);

            assertAll(
                    () -> assertFinding(first, indented, "mechanism release", DocumentDialect.CLAUSE_RULE,
                            "the indented unit"),
                    () -> assertFinding(second, flat, "mechanism release", DocumentDialect.CLAUSE_RULE,
                            "the unit without indentation of the clause and without blank lines"));
        }

        @Test
        @DisplayName("GDR-FORMS-5: a detail names at most five findings and says that there are more")
        void atMostFiveFindings() {
            var state = name();
            var last = name();
            var body = new StringBuilder("start " + state + "\n\nstate " + state + "\n");
            for (int index = 0; index < 6; index++) {
                body.append("    link next ").append(name()).append(" [noop] ()\n        mechanism release\n")
                        .append("        do doc.perform\n            performed -> ").append(last).append('\n');
            }
            body.append("\nstate ").append(last).append(" terminal done success\n");

            var result = parse(body.toString());

            assertAll(
                    () -> assertFinding(result, body.toString(), "mechanism release", DocumentDialect.CLAUSE_RULE,
                            "six broken clauses"),
                    () -> assertEquals(5, Objects.requireNonNull(result.detail()).split(PATH, -1).length - 1,
                            "five findings"),
                    () -> assertTrue(Objects.requireNonNull(result.detail()).endsWith("; and further findings"),
                            "and the note"));
        }

        @Test
        @DisplayName("GDR-FORMS-5: a file that is not UTF-8 or too large is MALFORMED")
        void notUtf8OrTooLarge() {
            var notUtf8 = DocumentUnits.parse(PATH, new byte[]{(byte) 0xC3, (byte) 0x28});
            var tooLarge = DocumentUnits.parse(PATH, new byte[DocumentUnits.MAX_FILE_BYTES + 1]);

            assertAll(
                    () -> assertEquals(FormsResult.passOn(StoreResult.of(StoreOutcome.MALFORMED, PATH + ": not UTF-8")),
                            notUtf8, "not UTF-8"),
                    () -> assertEquals(FormsResult.passOn(StoreResult.of(StoreOutcome.MALFORMED,
                            PATH + ": too large, more than 1048576 bytes")), tooLarge, "too large"));
        }
    }

    @Test
    @DisplayName("GDR-GEN-3: a null argument is refused")
    void nullArguments() {
        var units = DocumentUnits.defaultUnits();
        String nullText = nullValue();
        byte[] nullContent = nullValue();
        DocumentDialect nullDialect = nullValue();

        assertAll(
                () -> assertThrows(NullPointerException.class, () -> DocumentUnits.parse(nullText, new byte[0])),
                () -> assertThrows(NullPointerException.class, () -> DocumentUnits.parse(PATH, nullContent)),
                () -> assertThrows(NullPointerException.class,
                        () -> DocumentUnits.parse(PATH, new byte[0], nullDialect)),
                () -> assertThrows(NullPointerException.class, () -> units.transition(nullText, "draft")),
                () -> assertThrows(NullPointerException.class, () -> units.transition("edit", nullText)),
                () -> assertThrows(NullPointerException.class, () -> units.transition(nullText)),
                () -> assertThrows(NullPointerException.class, () -> units.transitions(nullText)),
                () -> assertThrows(NullPointerException.class, () -> units.isFinalized(nullText)),
                () -> assertThrows(NullPointerException.class, () -> Mechanism.fromFileName(nullText)));
    }

    /** Passes {@code null} where the signature forbids it, to exercise the null checks. */
    private static <T> @Nullable T nullValue() {
        return null;
    }
}
