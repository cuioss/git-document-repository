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

import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;


import de.cuioss.git.document.store.Membership;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The one workflow format of the library and the application (GDR-FORMS-5): a unit of the workflow engine with the
 * clauses of {@link DocumentDialect}. A transition is identified by its id, the unit names its start state, a state
 * declares {@code finalized}, {@code notify} and {@code right}, the mechanism is derived from the state a transition
 * enters, a transition declares {@code right}, and the id prefix {@code gdr-} is reserved. The stages and deadlines
 * lie in a file of their own, in which a key that starts with {@code x-} is kept for the application.
 * <p>
 * The units and the ids of the rules are literals, being the rows of the specification.
 */
@DisplayName("Workflow, the format (GDR-FORMS-5)")
class WorkflowFormatTest {

    private static final String FORMAT = """
            start draft

            state review
                link next note-release [noop] ()
                    right approve
                    do doc.perform
                        performed -> released
                link next note-reject [noop] ()
                    step-up yes
                    do doc.perform
                        performed -> draft
                link next note-archive [noop] ()
                    mechanism save
                    do doc.perform
                        performed -> released

            state draft
                link next note-submit [noop] ()
                    right edit
                    do doc.perform
                        performed -> review

            state released
                finalized
                notify quality/reviewer
                right read-released
                link next note-reissue [noop] ()
                    mechanism finalize
                    step-up no
                    do doc.perform
                        performed -> released
            """;

    /** The stages and deadlines beside {@link #FORMAT}, with keys of the application. */
    private static final String FORMAT_STAGES = """
            x-owner: { team: quality }
            deadlines:
              - { state: review, within: P14D, x-escalate: quality/lead }
            """;

    /** A unit of the state {@code draft} and the terminal state {@code a}, which holds the clauses given. */
    private static String state(String... clauses) {
        var body = new StringBuilder("""
                start draft

                state draft
                    link next finish [noop] ()
                        do doc.perform
                            performed -> a

                state a terminal done success
                """);
        for (String clause : clauses) {
            body.append("    ").append(clause).append('\n');
        }
        return body.toString();
    }

    /** A unit of the states {@code draft} and {@code done} with one transition: its id and its clauses. */
    private static String transition(String id, String... clauses) {
        var body = new StringBuilder("start draft\n\nstate draft\n    link next " + id + " [noop] ()\n");
        for (String clause : clauses) {
            body.append("        ").append(clause).append('\n');
        }
        return body.append("""
                        do doc.perform
                            performed -> done

                state done terminal done success
                    finalized
                """).toString();
    }

    @Test
    @DisplayName("GDR-FORMS-5: start names the initial state, whichever state the unit declares first")
    void initial() {
        var declared = DocumentUnitsTest.units(FORMAT);

        assertAll(
                () -> assertEquals("draft", declared.initialState(), "the declared initial state"),
                () -> assertEquals(List.of("review", "draft", "released"), declared.states(),
                        "the states in file order"));
    }

    @Test
    @DisplayName("GDR-FORMS-5: the mechanism follows the state entered, finalize into a finalized state, else save")
    void mechanismFromTheState() {
        var units = DocumentUnitsTest.units(FORMAT);

        assertEquals(List.of(
                        new Transition("note-release", "review", "released", Mechanism.FINALIZE, true, "approve"),
                        new Transition("note-reject", "review", "draft", Mechanism.SAVE, true, null),
                        new Transition("note-archive", "review", "released", Mechanism.SAVE, false, null),
                        new Transition("note-submit", "draft", "review", Mechanism.SAVE, false, "edit"),
                        new Transition("note-reissue", "released", "released", Mechanism.FINALIZE, false, null)),
                units.transitions(),
                "the derived mechanism with its default step-up, the right, and a declared mechanism and step-up");
    }

    @Test
    @DisplayName("GDR-FORMS-5: a state declares finalized, notify and right; a plain state declares none")
    void stateDeclarations() {
        var units = DocumentUnitsTest.units(FORMAT);
        var unknown = DocumentUnitsTest.name();

        assertAll(
                () -> assertTrue(units.isFinalized("released"), "finalized"),
                () -> assertFalse(units.isFinalized("review"), "a plain state"),
                () -> assertFalse(units.isFinalized(unknown), "no state of the workflow"),
                () -> assertEquals(Optional.of(new Membership("quality", "reviewer")), units.notify("released"),
                        "the team and the role of notify, parsed and not interpreted"),
                () -> assertEquals(Optional.empty(), units.notify("review"), "no notify"),
                () -> assertEquals(Optional.empty(), units.notify(unknown), "no state of the workflow"),
                () -> assertEquals(Optional.of("read-released"), units.right("released"), "the right of a state"),
                () -> assertEquals(Optional.empty(), units.right("draft"), "a state without a right"),
                () -> assertEquals(Optional.empty(), units.right(unknown), "no state of the workflow"));
    }

    @Test
    @DisplayName("GDR-FORMS-5: the team and the role of notify are each a name or a catalog reference, read one way")
    void notifyWithReferences() {
        var references = DocumentUnitsTest.units(state("notify catalogs/team/quality/catalogs/role/reviewer"));
        var mixed = DocumentUnitsTest.units(state("notify quality/catalogs/role/reviewer"));
        var named = DocumentUnitsTest.units(state("notify catalogs/catalogs/roles/reviewer"));

        assertAll(
                () -> assertEquals(Optional.of(new Membership("catalogs/team/quality", "catalogs/role/reviewer")),
                        references.notify("a"), "two references"),
                () -> assertEquals(Optional.of(new Membership("quality", "catalogs/role/reviewer")),
                        mixed.notify("a"), "a name and a reference"),
                () -> assertEquals(Optional.of(new Membership("catalogs/catalogs/roles", "reviewer")),
                        named.notify("a"), "catalogs starts a reference, so the text has one reading"));
    }

    @Test
    @DisplayName("GDR-FORMS-5: the transitions of a state are those that leave it, in file order")
    void transitionsOfAState() {
        var units = DocumentUnitsTest.units(FORMAT);

        assertAll(
                () -> assertEquals(List.of("note-release", "note-reject", "note-archive"),
                        units.transitions("review").stream().map(Transition::id).toList(), "from review"),
                () -> assertEquals(List.of("note-reissue"),
                        units.transitions("released").stream().map(Transition::id).toList(), "a self-loop"),
                () -> assertEquals(List.of(), units.transitions(DocumentUnitsTest.name()),
                        "no state of the workflow"),
                () -> assertEquals(Optional.of("approve"), units.transition("note-release")
                        .map(Transition::right), "found by its id alone"),
                () -> assertEquals(Optional.empty(), units.transition(DocumentUnitsTest.name()), "no such id"));
    }

    @Test
    @DisplayName("GDR-FORMS-5: a key that starts with x- is kept for the application in every mapping of the stages"
            + " and deadlines but a condition")
    void applicationKeys() {
        var workflow = TestWorkflow.of(FORMAT, FORMAT_STAGES);
        var staged = TestWorkflow.of(FORMAT, """
                x-version: 3
                x-ui: { columns: [id, state], dense: true }
                deadlines:
                  - { state: draft, within: P1D, x-notify: true }
                stages:
                  - name: triage
                    part: triage
                    x-icon: flag
                    complete: { x-hint: none }
                """);

        assertAll(
                () -> assertEquals(1, workflow.stages().deadlines().size(), "the deadline beside the unit"),
                () -> assertEquals(1, staged.stages().deadlines().size(), "the deadline"),
                () -> assertEquals(Stage.Requirements.NONE, staged.stages().stages().getFirst().complete(),
                        "the stage operation"));
    }

    static Stream<Arguments> refused() {
        return Stream.of(
                Arguments.of(transition("a").replace("start draft", "start other"), null, "verify.graph"),
                Arguments.of(transition("a").replace("start draft", "start 1"), "start 1", "dsl.structure"),
                Arguments.of("extra 1\n" + transition("a"), "extra 1", "dsl.structure"),
                Arguments.of("X-upper 1\n" + transition("a"), "X-upper 1", "dsl.structure"),
                Arguments.of(transition("a").replace("state done terminal", "state terminal"), "state terminal",
                        null),
                Arguments.of(state("colour red"), "colour red", "dsl.structure"),
                Arguments.of(state("finalized true"), "finalized true", "document.clause"),
                Arguments.of(state("right"), "    right", "document.clause"),
                Arguments.of(state("notify quality"), "notify", "document.clause"),
                Arguments.of(state("notify quality/"), "notify", "document.clause"),
                Arguments.of(state("notify catalogs/reviewer"), "notify", "document.clause"),
                Arguments.of(state("notify quality/catalogs"), "notify", "document.clause"),
                Arguments.of(state("notify catalogs/team/quality"), "notify", "document.clause"),
                Arguments.of(state("notify /reviewer"), "notify", "document.clause"),
                Arguments.of(state("notify a/b/c"), "notify", "document.clause"),
                Arguments.of(state("notify 1"), "notify", "document.clause"),
                Arguments.of(transition("gdr-create"), "link next gdr-create", "document.transition-id"),
                Arguments.of(transition("a b"), "link next a b", "dsl.structure"),
                Arguments.of(transition("a\u00A0b"), "link next a", null),
                Arguments.of(transition("a\u0085b"), "link next a", null),
                Arguments.of(transition("a\u202Eb"), "link next a", null),
                Arguments.of(transition("a".repeat(256)), "link next a", "document.transition-id"),
                Arguments.of(transition("a", "mechanism 1"), "mechanism 1", "document.clause"),
                Arguments.of(transition("a").replace("state done terminal done success\n    finalized\n", """
                        state done
                            finalized
                            link next a [noop] ()
                                do doc.perform
                                    performed -> draft
                        """), "link next a", "document.transition-id"));
    }

    @ParameterizedTest(name = "{1} {2}")
    @MethodSource("refused")
    @DisplayName("GDR-FORMS-5: a unit outside the format is MALFORMED, naming the place and the rule")
    void malformed(String body, @Nullable String marker, @Nullable String rule) {
        DocumentUnitsTest.assertFinding(DocumentUnitsTest.parse(body), body, marker, rule, "refused");
    }

    @Test
    @DisplayName("GDR-FORMS-6: a condition of a deadline keeps no key of the application")
    void conditionKeepsNoApplicationKey() {
        var result = TestWorkflow.parse(FORMAT, """
                deadlines:
                  - { state: draft, within: P1D, when: { field: /a, equals: b, x-note: c } }
                """);

        assertEquals(FormsResult.passOn(StoreResult.of(StoreOutcome.MALFORMED,
                TestWorkflow.STAGES_PATH + ": deadlines[0].when: unknown key")), result, "refused");
    }

    @Test
    @DisplayName("GDR-FORMS-5: an id of 255 characters, one with the prefix inside and a right written as a number"
            + " are accepted")
    void acceptedIds() {
        var longest = "a".repeat(DocumentUnits.MAX_NAME_LENGTH);
        var units = DocumentUnitsTest.units("""
                start draft

                state draft
                    link next %s [noop] ()
                        do doc.perform
                            performed -> done
                    link next note-gdr-create [noop] ()
                        right 1
                        do doc.perform
                            performed -> done

                state done terminal done success
                """.formatted(longest));

        assertAll(
                () -> assertEquals(List.of(longest, "note-gdr-create"),
                        units.transitions().stream().map(Transition::id).toList(), "the two ids"),
                () -> assertEquals(Optional.of("1"), units.transition("note-gdr-create").map(Transition::right),
                        "a right is the text of its clause"));
    }

    @Test
    @DisplayName("GDR-FORMS-5: a transition and the requirements of a stage operation refuse a blank right")
    void blankRightIsAProgrammingError() {
        assertAll(
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new Transition("a", "draft", "done", Mechanism.SAVE, false, " ")),
                () -> assertThrows(IllegalArgumentException.class, () -> new Stage.Requirements(false, "")),
                () -> assertEquals(Mechanism.FINALIZE, Transition.defaultMechanism(true), "into a finalized state"),
                () -> assertEquals(Mechanism.SAVE, Transition.defaultMechanism(false), "into every other state"));
    }
}
