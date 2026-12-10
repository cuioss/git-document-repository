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
 * explicit {@code verify-identity} is honoured in both directions; a workflow that declares it on an
 * {@code intermediate-save} transition is refused when it is loaded; the former key {@code step-up} is an unknown key;
 * and the requirement is readable from the public {@link Transition}.
 * <p>
 * The workflows are literals, being the rows of the specification.
 */
@DisplayName("Workflow verify-identity declaration (GDR-FORMS-7)")
class WorkflowVerifyIdentityTest {

    private static final String STATES = "states: [draft, review, approved]\n";

    private static Transition only(String transitions) {
        return WorkflowTest.workflow(STATES + "transitions:\n" + transitions).transitions().getFirst();
    }

    @Test
    @DisplayName("GDR-FORMS-7: without a declaration, finalize requires verification, save and intermediate-save do not")
    void defaults() {
        assertAll(
                () -> assertTrue(only("  - { name: a, from: review, to: approved, mechanism: finalize }\n")
                        .verifyIdentity(), "finalize"),
                () -> assertFalse(only("  - { name: a, from: draft, to: review, mechanism: save }\n")
                        .verifyIdentity(), "save"),
                () -> assertFalse(only("  - { name: a, from: draft, to: draft, mechanism: intermediate-save }\n")
                        .verifyIdentity(), "intermediate-save"),
                () -> assertTrue(Transition.defaultVerifyIdentity(Mechanism.FINALIZE), "the default of finalize"),
                () -> assertFalse(Transition.defaultVerifyIdentity(Mechanism.SAVE), "the default of save"),
                () -> assertFalse(Transition.defaultVerifyIdentity(Mechanism.INTERMEDIATE_SAVE),
                        "the default of intermediate-save"));
    }

    @Test
    @DisplayName("GDR-FORMS-7: an explicit verify-identity: true on save and false on finalize are honoured")
    void explicit() {
        assertAll(
                () -> assertTrue(only(
                        "  - { name: a, from: draft, to: review, mechanism: save, verify-identity: true }\n")
                        .verifyIdentity(), "save with verification"),
                () -> assertFalse(only(
                        "  - { name: a, from: review, to: approved, mechanism: finalize, verify-identity: false }\n")
                        .verifyIdentity(), "finalize without verification"),
                () -> assertFalse(only(
                        "  - { name: a, from: draft, to: draft, mechanism: intermediate-save, verify-identity: false }\n")
                        .verifyIdentity(), "an intermediate-save may declare false"));
    }

    @Test
    @DisplayName("GDR-FORMS-7: a deviating workflow: submit requires verification, approve does not")
    void deviatingExample() {
        var workflow = WorkflowTest.workflow(STATES + """
                transitions:
                  - { name: submit,  from: draft,  to: review,   mechanism: save,    verify-identity: true }
                  - { name: approve, from: review, to: approved, mechanism: finalize, verify-identity: false }
                """);

        assertEquals(List.of(new Transition("submit", "draft", "review", Mechanism.SAVE, true),
                        new Transition("approve", "review", "approved", Mechanism.FINALIZE, false)), workflow.transitions(),
                "both directions");
    }

    @Test
    @DisplayName("GDR-FORMS-7: a verify-identity that is not a boolean is refused at load")
    void notABoolean() {
        var result = WorkflowTest.parse(STATES + """
                transitions:
                  - { name: approve, from: review, to: approved, mechanism: finalize, verify-identity: "yes" }
                """);

        assertEquals(FormsResult.passOn(StoreResult.of(StoreOutcome.MALFORMED, WorkflowTest.PATH
                + ": transitions[0].verify-identity: not a boolean")), result, "refused");
    }

    @Test
    @DisplayName("GDR-FORMS-7: a workflow that declares verification on an intermediate-save is refused at load")
    void intermediateSaveRefused() {
        var result = WorkflowTest.parse(STATES + """
                transitions:
                  - { name: edit, from: draft, to: draft, mechanism: intermediate-save, verify-identity: true }
                """);

        assertEquals(FormsResult.passOn(StoreResult.of(StoreOutcome.MALFORMED, WorkflowTest.PATH
                        + ": transitions[0].verify-identity: not allowed for the mechanism intermediate-save")), result,
                "refused");
    }

    @Test
    @DisplayName("GDR-FORMS-7: the former key step-up is refused at load as an unknown key")
    void formerKeyRefused() {
        var result = WorkflowTest.parse(STATES + """
                transitions:
                  - { name: approve, from: review, to: approved, mechanism: finalize, step-up: false }
                """);

        assertEquals(FormsResult.passOn(StoreResult.of(StoreOutcome.MALFORMED, WorkflowTest.PATH
                + ": transitions[0]: unknown key")), result, "refused as an unknown key");
    }

    @Test
    @DisplayName("GDR-FORMS-7: the requirement is readable from the transitions of the default workflow")
    void readableFromDefaultWorkflow() {
        var workflow = Workflow.defaultWorkflow();

        var requiring = workflow.transitions().stream().filter(Transition::verifyIdentity).map(Transition::name)
                .toList();

        assertEquals(List.of("approve", "supersede"), requiring, "the finalize transitions of the default workflow");
    }

    @Test
    @DisplayName("GDR-FORMS-7: a transition record on intermediate-save requiring verification is a programming error")
    void recordRefusesIntermediateSaveVerification() {
        assertAll(
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new Transition("edit", "draft", "draft", Mechanism.INTERMEDIATE_SAVE, true)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new Transition("edit", "draft", "review", Mechanism.INTERMEDIATE_SAVE, false)));
    }
}
