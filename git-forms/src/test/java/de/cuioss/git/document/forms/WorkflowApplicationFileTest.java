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

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Objects;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The workflow of the application, read as a unit (GDR-FORMS-5).
 * <p>
 * The resource {@code test-note-workflow.cwf} holds the workflow of the kind {@code note} of the category
 * {@code test-note} of Audit-Notary as a unit of {@link DocumentDialect}: its states, its initial state, its rights
 * and its step-up. Its states and clauses are the contract with the application, so they are literals here.
 */
@DisplayName("Workflow: the workflow of the application (GDR-FORMS-5)")
class WorkflowApplicationFileTest {

    /** The path the file is named with in a refusal. */
    static final String PATH = "note/workflow.cwf";

    /** Reads the unit of the application. */
    static byte[] applicationFile() throws IOException {
        try (InputStream content = WorkflowApplicationFileTest.class.getResourceAsStream("test-note-workflow.cwf")) {
            return Objects.requireNonNull(content, "the unit of the application").readAllBytes();
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: the application's workflow is a unit")
    void parsed() throws Exception {
        var result = DocumentUnits.parse(PATH, applicationFile());

        assertEquals(FormsOutcome.OK, result.outcome(), () -> "parsed, not refused: " + result.detail());
    }

    @Test
    @DisplayName("GDR-FORMS-5: its ids, its initial state, its rights and its step-up are read as written")
    void readAsWritten() throws Exception {
        var units = Objects.requireNonNull(DocumentUnits.parse(PATH, applicationFile()).value(), "the unit");

        assertAll(
                () -> assertEquals("draft", units.initialState(), "initial"),
                () -> assertEquals(List.of("draft", "in-review", "released"), units.states(), "the states"),
                () -> assertEquals(List.of(
                                new Transition("save", "draft", "draft", Mechanism.SAVE, false, "edit"),
                                new Transition("submit", "draft", "in-review", Mechanism.SAVE, false, "edit"),
                                new Transition("save", "in-review", "in-review", Mechanism.SAVE, false, "amend"),
                                new Transition("release", "in-review", "released", Mechanism.SAVE, true, "approve")),
                        units.transitions(),
                        "the ids, the rights and the step-up; no state is marked finalized, so all are on save"));
    }
}
