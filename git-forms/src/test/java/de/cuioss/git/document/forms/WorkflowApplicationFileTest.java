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
 * The workflow file of the application, parsed unchanged (GDR-FORMS-5).
 * <p>
 * The resource {@code test-note-workflow.yaml} is a byte for byte copy of the workflow of the kind {@code note} of the
 * category {@code test-note} of Audit-Notary: {@code files[3].content} ({@code note/workflow.yaml}) of
 * {@code web-mock/src/main/resources/scenarios/data/admin-category-test-note.json}, read at the commit {@code 724264a}
 * of {@code cuioss/Audit-Notary}. Its keys and values are the contract with the application, so they are literals
 * here.
 */
@DisplayName("Workflow: the workflow file of the application (GDR-FORMS-5)")
class WorkflowApplicationFileTest {

    /** The path the file is named with in a refusal. */
    static final String PATH = "note/workflow.yaml";

    /** Reads the copied workflow file of the application. */
    static byte[] applicationFile() throws IOException {
        try (InputStream content = WorkflowApplicationFileTest.class.getResourceAsStream("test-note-workflow.yaml")) {
            return Objects.requireNonNull(content, "the copied workflow file").readAllBytes();
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: the application's workflow file is a workflow")
    void parsed() throws Exception {
        var result = Workflow.parse(PATH, applicationFile());

        assertEquals(FormsOutcome.OK, result.outcome(), () -> "parsed, not refused: " + result.detail());
    }

    @Test
    @DisplayName("GDR-FORMS-5: its ids, its initial state, its rights and its step-up are read as written")
    void readAsWritten() throws Exception {
        var workflow = Objects.requireNonNull(Workflow.parse(PATH, applicationFile()).value(), "the workflow");

        assertAll(
                () -> assertEquals("draft", workflow.initialState(), "initial"),
                () -> assertEquals(List.of("draft", "in-review", "released"), workflow.states(), "the states"),
                () -> assertEquals(List.of(
                                new Transition("test-note.submit", "draft", "in-review", Mechanism.SAVE, false, "edit"),
                                new Transition("test-note.release", "in-review", "released", Mechanism.SAVE, true, "approve")),
                        workflow.transitions(),
                        "the ids, the rights and the step-up; no state is marked finalized, so both are on save"));
    }
}
