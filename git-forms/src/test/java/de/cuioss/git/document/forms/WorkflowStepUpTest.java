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


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The identity-verification declaration of a transition (GDR-FORMS-7): without a declaration a transition on
 * {@code finalize} requires identity verification and one on {@code save} or {@code intermediate-save} does not; an
 * explicit {@code step-up} is honoured in both directions; a unit that declares it on an
 * {@code intermediate-save} transition is refused when it is loaded; the keyword {@code verify-identity} is no clause;
 * and the requirement is readable from the public {@link Transition}.
 * <p>
 * The units are literals, being the rows of the specification.
 */
@DisplayName("Workflow step-up declaration (GDR-FORMS-7)")
class WorkflowStepUpTest {

    /**
     * The body of a unit of the states {@code draft}, {@code review} and {@code approved} with the transition
     * {@code a}.
     *
     * @param from    the state the transition leaves
     * @param to      the state it enters
     * @param clauses its clauses
     */
    private static String unit(String from, String to, String... clauses) {
        var act = new StringBuilder("    link next a [noop] ()\n");
        for (String clause : clauses) {
            act.append("        ").append(clause).append('\n');
        }
        act.append("        do doc.perform\n            performed -> ").append(to).append('\n');
        return """
                start draft

                state draft
                %s    link next forward [noop] ()
                        do doc.perform
                            performed -> review

                state review
                %s    link next onward [noop] ()
                        do doc.perform
                            performed -> approved

                state approved terminal done success
                """.formatted("draft".equals(from) ? act : "", "review".equals(from) ? act : "");
    }

    private static Transition only(String from, String to, String... clauses) {
        return DocumentUnitsTest.units(unit(from, to, clauses)).transition("a").orElseThrow();
    }

    @Test
    @DisplayName("GDR-FORMS-7: without a declaration, finalize requires verification, save and intermediate-save do not")
    void defaults() {
        assertAll(
                () -> assertTrue(only("review", "approved", "mechanism finalize").stepUp(), "finalize"),
                () -> assertFalse(only("draft", "review", "mechanism save").stepUp(), "save"),
                () -> assertFalse(only("draft", "draft", "mechanism intermediate-save").stepUp(),
                        "intermediate-save"),
                () -> assertTrue(Transition.defaultStepUp(Mechanism.FINALIZE), "the default of finalize"),
                () -> assertFalse(Transition.defaultStepUp(Mechanism.SAVE), "the default of save"),
                () -> assertFalse(Transition.defaultStepUp(Mechanism.INTERMEDIATE_SAVE),
                        "the default of intermediate-save"));
    }

    @Test
    @DisplayName("GDR-FORMS-7: an explicit step-up: yes on save and no on finalize are honoured")
    void explicit() {
        assertAll(
                () -> assertTrue(only("draft", "review", "mechanism save", "step-up yes").stepUp(),
                        "save with verification"),
                () -> assertFalse(only("review", "approved", "mechanism finalize", "step-up no").stepUp(),
                        "finalize without verification"),
                () -> assertFalse(only("draft", "draft", "mechanism intermediate-save", "step-up no").stepUp(),
                        "an intermediate-save may declare no"));
    }

    @Test
    @DisplayName("GDR-FORMS-7: a deviating workflow: submit requires verification, approve does not")
    void deviatingExample() {
        var units = DocumentUnitsTest.units("""
                start draft

                state draft
                    link next submit [noop] ()
                        mechanism save
                        step-up yes
                        do doc.perform
                            performed -> review

                state review
                    link next approve [noop] ()
                        mechanism finalize
                        step-up no
                        do doc.perform
                            performed -> approved

                state approved terminal done success
                """);

        assertEquals(List.of(new Transition("submit", "draft", "review", Mechanism.SAVE, true, null),
                        new Transition("approve", "review", "approved", Mechanism.FINALIZE, false, null)),
                units.transitions(), "both directions");
    }

    @Test
    @DisplayName("GDR-FORMS-7: a step-up that is neither yes nor no is refused at load")
    void notYesOrNo() {
        String word = unit("review", "approved", "mechanism finalize", "step-up true");
        String quoted = unit("review", "approved", "mechanism finalize", "step-up \"yes\"");
        String none = unit("review", "approved", "mechanism finalize", "step-up");

        assertAll(
                () -> DocumentUnitsTest.assertFinding(DocumentUnitsTest.parse(word), word, "step-up true",
                        DocumentDialect.CLAUSE_RULE, "another word"),
                () -> DocumentUnitsTest.assertFinding(DocumentUnitsTest.parse(quoted), quoted, "step-up", null,
                        "a quoted word"),
                () -> DocumentUnitsTest.assertFinding(DocumentUnitsTest.parse(none), none, "        step-up",
                        DocumentDialect.CLAUSE_RULE, "no word"));
    }

    @Test
    @DisplayName("GDR-FORMS-7: a unit that declares verification on an intermediate-save is refused at load")
    void intermediateSaveRefused() {
        String body = unit("draft", "draft", "mechanism intermediate-save", "step-up yes");

        var result = DocumentUnitsTest.parse(body);

        DocumentUnitsTest.assertFinding(result, body, "link next a", "document.intermediate-save", "refused");
    }

    @Test
    @DisplayName("GDR-FORMS-7: the keyword verify-identity is refused at load as no clause of a transition")
    void otherKeyRefused() {
        String body = unit("review", "approved", "mechanism finalize", "verify-identity no");

        var result = DocumentUnitsTest.parse(body);

        DocumentUnitsTest.assertFinding(result, body, "verify-identity", "dsl.structure", "refused as no clause");
    }

    @Test
    @DisplayName("GDR-FORMS-7: the requirement is readable from the transitions of the default workflow")
    void readableFromDefaultWorkflow() {
        var workflow = DocumentUnits.defaultUnits();

        var requiring = workflow.transitions().stream().filter(Transition::stepUp).map(Transition::id)
                .toList();

        assertEquals(List.of("finalize", "supersede"), requiring, "the finalize transitions of the default workflow");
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
