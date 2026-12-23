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


import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The identity-verification declaration of a transition (GDR-FORMS-7): without a declaration a transition on
 * {@code finalize} requires identity verification and one on {@code save} or {@code intermediate-save} does not; an
 * explicit {@code step-up} is honoured in both directions; a workflow that declares it on an
 * {@code intermediate-save} transition is refused when it is loaded; the key {@code verify-identity} is an unknown
 * key; and the requirement is readable from the public {@link Transition}.
 * <p>
 * The workflows are literals, being the rows of the specification.
 */
@DisplayName("Workflow step-up declaration (GDR-FORMS-7)")
class WorkflowStepUpTest {

    private static final String STATES = "states: [draft, review, approved]\n";

    private static Transition only(String transitions) {
        return WorkflowTest.workflow(STATES + "transitions:\n" + transitions).transitions().getFirst();
    }

    @Test
    @DisplayName("GDR-FORMS-7: without a declaration, finalize requires verification, save and intermediate-save do not")
    void defaults() {
        assertAll(
                () -> assertTrue(only("  - { id: a, from: review, to: approved, mechanism: finalize }\n")
                        .stepUp(), "finalize"),
                () -> assertFalse(only("  - { id: a, from: draft, to: review, mechanism: save }\n")
                        .stepUp(), "save"),
                () -> assertFalse(only("  - { id: a, from: draft, to: draft, mechanism: intermediate-save }\n")
                        .stepUp(), "intermediate-save"),
                () -> assertTrue(Transition.defaultStepUp(Mechanism.FINALIZE), "the default of finalize"),
                () -> assertFalse(Transition.defaultStepUp(Mechanism.SAVE), "the default of save"),
                () -> assertFalse(Transition.defaultStepUp(Mechanism.INTERMEDIATE_SAVE),
                        "the default of intermediate-save"));
    }

    @Test
    @DisplayName("GDR-FORMS-7: an explicit step-up: true on save and false on finalize are honoured")
    void explicit() {
        assertAll(
                () -> assertTrue(only(
                        "  - { id: a, from: draft, to: review, mechanism: save, step-up: true }\n")
                        .stepUp(), "save with verification"),
                () -> assertFalse(only(
                        "  - { id: a, from: review, to: approved, mechanism: finalize, step-up: false }\n")
                        .stepUp(), "finalize without verification"),
                () -> assertFalse(only(
                        "  - { id: a, from: draft, to: draft, mechanism: intermediate-save, step-up: false }\n")
                        .stepUp(), "an intermediate-save may declare false"));
    }

    @Test
    @DisplayName("GDR-FORMS-7: a deviating workflow: submit requires verification, approve does not")
    void deviatingExample() {
        var workflow = WorkflowTest.workflow(STATES + """
                transitions:
                  - { id: submit,  from: draft,  to: review,   mechanism: save,    step-up: true }
                  - { id: approve, from: review, to: approved, mechanism: finalize, step-up: false }
                """);

        assertEquals(List.of(new Transition("submit", "draft", "review", Mechanism.SAVE, true, null),
                        new Transition("approve", "review", "approved", Mechanism.FINALIZE, false, null)), workflow.transitions(),
                "both directions");
    }

    @Test
    @DisplayName("GDR-FORMS-7: a step-up that is not a boolean is refused at load")
    void notABoolean() {
        var result = WorkflowTest.parse(STATES + """
                transitions:
                  - { id: approve, from: review, to: approved, mechanism: finalize, step-up: "yes" }
                """);

        assertEquals(FormsResult.passOn(StoreResult.of(StoreOutcome.MALFORMED, WorkflowTest.PATH
                + ": transitions[0].step-up: not a boolean")), result, "refused");
    }

    @Test
    @DisplayName("GDR-FORMS-7: a workflow that declares verification on an intermediate-save is refused at load")
    void intermediateSaveRefused() {
        var result = WorkflowTest.parse(STATES + """
                transitions:
                  - { id: edit, from: draft, to: draft, mechanism: intermediate-save, step-up: true }
                """);

        assertEquals(FormsResult.passOn(StoreResult.of(StoreOutcome.MALFORMED, WorkflowTest.PATH
                        + ": transitions[0].step-up: not allowed for the mechanism intermediate-save")), result,
                "refused");
    }

    @Test
    @DisplayName("GDR-FORMS-7: the key verify-identity is refused at load as an unknown key")
    void otherKeyRefused() {
        var result = WorkflowTest.parse(STATES + """
                transitions:
                  - { id: approve, from: review, to: approved, mechanism: finalize, verify-identity: false }
                """);

        assertEquals(FormsResult.passOn(StoreResult.of(StoreOutcome.MALFORMED, WorkflowTest.PATH
                + ": transitions[0]: unknown key")), result, "refused as an unknown key");
    }

    @Test
    @DisplayName("GDR-FORMS-7: the requirement is readable from the transitions of the default workflow")
    void readableFromDefaultWorkflow() {
        var workflow = Workflow.defaultWorkflow();

        var requiring = workflow.transitions().stream().filter(Transition::stepUp).map(Transition::id)
                .toList();

        assertEquals(List.of("approve", "supersede"), requiring, "the finalize transitions of the default workflow");
    }

    @Test
    @DisplayName("GDR-FORMS-7: a transition record on intermediate-save requiring verification is a programming error")
    void recordRefusesIntermediateSaveVerification() {
        assertAll(
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new Transition("edit", "draft", "draft", Mechanism.INTERMEDIATE_SAVE, true, null)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new Transition("edit", "draft", "review", Mechanism.INTERMEDIATE_SAVE, false, null)));
    }
}
