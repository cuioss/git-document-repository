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
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The one workflow format of the library and the application (GDR-FORMS-5): transitions identified by {@code id}, an
 * explicit optional {@code initial}, a state as a name or as a mapping with {@code finalized}, {@code notify} and
 * {@code right}, a mechanism derived from the state a transition enters, {@code right} on a transition, keys that
 * start with {@code x-} kept for the application in every mapping, and the reserved id prefix {@code gdr-}.
 * <p>
 * The workflows and the rules are literals, being the rows of the specification.
 */
@DisplayName("Workflow, the format (GDR-FORMS-5)")
class WorkflowFormatTest {

    private static final String FORMAT = """
            x-owner: { team: quality }
            initial: draft
            states:
              - review
              - draft
              - { name: released, finalized: true, notify: quality/reviewer, right: read-released, x-colour: green }
            transitions:
              - { id: note.submit, from: draft, to: review, right: edit, x-label: Submit }
              - { id: note.release, from: review, to: released, right: approve }
              - { id: note.reject, from: review, to: draft, step-up: true }
              - { id: note.archive, from: review, to: released, mechanism: save }
              - { id: note.reissue, from: released, to: released, mechanism: finalize, step-up: false }
            deadlines:
              - { state: review, within: P14D, x-escalate: quality/lead }
            """;

    @Test
    @DisplayName("GDR-FORMS-5: initial names the initial state; without it the first state is the initial state")
    void initial() {
        var declared = WorkflowTest.workflow(FORMAT);
        var first = WorkflowTest.workflow("states: [review, draft]\ntransitions: []\n");

        assertAll(
                () -> assertEquals("draft", declared.initialState(), "the declared initial state"),
                () -> assertEquals(List.of("review", "draft", "released"), declared.states(),
                        "the states in file order, a name and a mapping alike"),
                () -> assertEquals("review", first.initialState(), "the first state without the key"));
    }

    @Test
    @DisplayName("GDR-FORMS-5: the mechanism follows the state entered, finalize into a finalized state, else save")
    void mechanismFromTheState() {
        var workflow = WorkflowTest.workflow(FORMAT);

        assertEquals(List.of(
                        new Transition("note.submit", "draft", "review", Mechanism.SAVE, false, "edit"),
                        new Transition("note.release", "review", "released", Mechanism.FINALIZE, true, "approve"),
                        new Transition("note.reject", "review", "draft", Mechanism.SAVE, true, null),
                        new Transition("note.archive", "review", "released", Mechanism.SAVE, false, null),
                        new Transition("note.reissue", "released", "released", Mechanism.FINALIZE, false, null)),
                workflow.transitions(),
                "the derived mechanism with its default step-up, the right, and a declared mechanism and step-up");
    }

    @Test
    @DisplayName("GDR-FORMS-5: a state declares finalized, notify and right; a plain state declares none")
    void stateDeclarations() {
        var workflow = WorkflowTest.workflow(FORMAT);
        var unknown = WorkflowTest.name();

        assertAll(
                () -> assertTrue(workflow.isFinalized("released"), "finalized"),
                () -> assertFalse(workflow.isFinalized("review"), "a plain state"),
                () -> assertFalse(workflow.isFinalized(unknown), "no state of the workflow"),
                () -> assertEquals(Optional.of(new Membership("quality", "reviewer")), workflow.notify("released"),
                        "the team and the role of notify, parsed and not interpreted"),
                () -> assertEquals(Optional.empty(), workflow.notify("review"), "no notify"),
                () -> assertEquals(Optional.empty(), workflow.notify(unknown), "no state of the workflow"),
                () -> assertEquals(Optional.of("read-released"), workflow.right("released"), "the right of a state"),
                () -> assertEquals(Optional.empty(), workflow.right("draft"), "a state without a right"),
                () -> assertEquals(Optional.empty(), workflow.right(unknown), "no state of the workflow"));
    }

    @Test
    @DisplayName("GDR-FORMS-5: the team and the role of notify are each a name or a catalog reference, read one way")
    void notifyWithReferences() {
        var references = WorkflowTest.workflow(
                "states: [{ name: a, notify: catalogs/team/quality/catalogs/role/reviewer }]\ntransitions: []");
        var mixed = WorkflowTest.workflow(
                "states: [{ name: a, notify: quality/catalogs/role/reviewer }]\ntransitions: []");
        var named = WorkflowTest.workflow(
                "states: [{ name: a, notify: catalogs/catalogs/roles/reviewer }]\ntransitions: []");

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
        var workflow = WorkflowTest.workflow(FORMAT);

        assertAll(
                () -> assertEquals(List.of("note.release", "note.reject", "note.archive"),
                        workflow.transitions("review").stream().map(Transition::id).toList(), "from review"),
                () -> assertEquals(List.of("note.reissue"),
                        workflow.transitions("released").stream().map(Transition::id).toList(), "a self-loop"),
                () -> assertEquals(List.of(), workflow.transitions(WorkflowTest.name()), "no state of the workflow"),
                () -> assertEquals(Optional.of("approve"), workflow.transition("note.release")
                        .map(Transition::right), "found by its id alone"),
                () -> assertEquals(Optional.empty(), workflow.transition(WorkflowTest.name()), "no such id"));
    }

    @Test
    @DisplayName("GDR-FORMS-5: a key that starts with x- is kept for the application in every mapping but a condition")
    void applicationKeys() {
        var workflow = WorkflowTest.workflow("""
                x-version: 3
                x-ui: { columns: [id, state], dense: true }
                states:
                  - { name: draft, x-colour: grey }
                  - { name: done, x-list: [1, 2] }
                transitions:
                  - { id: finish, from: draft, to: done, x-confirm: null }
                deadlines:
                  - { state: draft, within: P1D, x-notify: true }
                stages:
                  - name: triage
                    part: triage
                    x-icon: flag
                    complete: { x-hint: none }
                """);

        assertAll(
                () -> assertEquals(List.of("draft", "done"), workflow.states(), "the states"),
                () -> assertEquals(List.of(new Transition("finish", "draft", "done", Mechanism.SAVE, false, null)),
                        workflow.transitions(), "the transition"),
                () -> assertEquals(1, workflow.deadlines().size(), "the deadline"),
                () -> assertEquals(Stage.Requirements.NONE, workflow.stages().getFirst().complete(),
                        "the stage operation"));
    }

    static Stream<Arguments> refused() {
        String states = "states: [draft, { name: done, finalized: true }]\n";
        return Stream.of(
                Arguments.of(states + "initial: other\ntransitions: []", "initial: names no state of the workflow"),
                Arguments.of(states + "initial: 1\ntransitions: []", "initial: not a non-blank string"),
                Arguments.of(states + "initial: \" \"\ntransitions: []", "initial: not a non-blank string"),
                Arguments.of("states: [{ name: a, 2: b }]\ntransitions: []",
                        "line 1, column 21: a key that is not a string"),
                Arguments.of(states + "transitions: []\nextra: 1", "the root: unknown key"),
                Arguments.of(states + "transitions: []\nX-upper: 1", "the root: unknown key"),
                Arguments.of("states: [{ finalized: true }]\ntransitions: []", "states[0].name: missing key"),
                Arguments.of("states: [{ name: \" \" }]\ntransitions: []", "states[0].name: not a non-blank string"),
                Arguments.of("states: [{ name: a, colour: red }]\ntransitions: []", "states[0]: unknown key"),
                Arguments.of("states: [{ name: a, finalized: \"true\" }]\ntransitions: []",
                        "states[0].finalized: not a boolean"),
                Arguments.of("states: [a, { name: a }]\ntransitions: []", "states[1]: duplicate state"),
                Arguments.of("states: [{ name: a, right: \"\" }]\ntransitions: []",
                        "states[0].right: not a non-blank string"),
                Arguments.of("states: [{ name: a, notify: quality }]\ntransitions: []",
                        "states[0].notify: not <team>/<role>"),
                Arguments.of("states: [{ name: a, notify: quality/ }]\ntransitions: []",
                        "states[0].notify: not <team>/<role>"),
                Arguments.of("states: [{ name: a, notify: catalogs/reviewer }]\ntransitions: []",
                        "states[0].notify: not <team>/<role>"),
                Arguments.of("states: [{ name: a, notify: quality/catalogs }]\ntransitions: []",
                        "states[0].notify: not <team>/<role>"),
                Arguments.of("states: [{ name: a, notify: catalogs/team/quality }]\ntransitions: []",
                        "states[0].notify: not <team>/<role>"),
                Arguments.of("states: [{ name: a, notify: /reviewer }]\ntransitions: []",
                        "states[0].notify: not <team>/<role>"),
                Arguments.of("states: [{ name: a, notify: a/b/c }]\ntransitions: []",
                        "states[0].notify: not <team>/<role>"),
                Arguments.of("states: [{ name: a, notify: 1 }]\ntransitions: []",
                        "states[0].notify: not a non-blank string"),
                Arguments.of(states + "transitions: []\ndeadlines: [{ state: draft, within: P1D, "
                        + "when: { field: /a, equals: b, x-note: c } }]", "deadlines[0].when: unknown key"),
                Arguments.of(states + "transitions: [{ id: gdr-create, from: draft, to: done }]",
                        "transitions[0].id: the prefix gdr- is reserved"),
                Arguments.of(states + "transitions: [{ id: \"a b\", from: draft, to: done }]",
                        "transitions[0].id: whitespace, a control character or more than 255 characters"),
                Arguments.of(states + "transitions: [{ id: \"a\\u00A0b\", from: draft, to: done }]",
                        "transitions[0].id: whitespace, a control character or more than 255 characters"),
                Arguments.of(states + "transitions: [{ id: \"a\\u0085b\", from: draft, to: done }]",
                        "transitions[0].id: whitespace, a control character or more than 255 characters"),
                Arguments.of(states + "transitions: [{ id: \"a\\u202Eb\", from: draft, to: done }]",
                        "transitions[0].id: whitespace, a control character or more than 255 characters"),
                Arguments.of(states + "transitions: [{ id: " + "a".repeat(256) + ", from: draft, to: done }]",
                        "transitions[0].id: whitespace, a control character or more than 255 characters"),
                Arguments.of(states + "transitions: [{ id: a, from: draft, to: done, right: 1 }]",
                        "transitions[0].right: not a non-blank string"),
                Arguments.of(states + "transitions: [{ id: a, from: draft, to: done, mechanism: 1 }]",
                        "transitions[0].mechanism: not a non-blank string"),
                Arguments.of(states + "transitions: [{ id: a, from: draft, to: done }, { id: a, from: draft, "
                        + "to: draft }]", "transitions[1].id: duplicate transition id"));
    }

    @ParameterizedTest(name = "{1}")
    @MethodSource("refused")
    @DisplayName("GDR-FORMS-5: a file outside the format is MALFORMED, naming the key path and the rule")
    void malformed(String text, String problem) {
        assertEquals(FormsResult.passOn(StoreResult.of(StoreOutcome.MALFORMED, WorkflowTest.PATH + ": " + problem)),
                WorkflowTest.parse(text), "refused");
    }

    @Test
    @DisplayName("GDR-FORMS-5: an id of 255 characters, one with the prefix inside and one of letters beyond ASCII are accepted")
    void acceptedIds() {
        var longest = "a".repeat(Workflow.MAX_NAME_LENGTH);
        var workflow = WorkflowTest.workflow("""
                states: [draft, done]
                transitions:
                  - { id: %s, from: draft, to: done }
                  - { id: note.gdr-create, from: draft, to: done }
                  - { id: "pr\u00FCfung.\u4E2D", from: draft, to: done }
                """.formatted(longest));

        assertEquals(List.of(longest, "note.gdr-create", "pr\u00FCfung.\u4E2D"),
                workflow.transitions().stream().map(Transition::id).toList(), "the three ids");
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
