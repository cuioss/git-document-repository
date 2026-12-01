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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Stream;


import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The stages of a workflow (GDR-FORMS-5): the key {@code stages} read into {@link Stage} with its defaults, every load
 * rule refused as the passed-on {@link StoreOutcome#MALFORMED} naming the key path and the rule, and every cross-file
 * rule of {@link DocumentTransitions.Definition} against the kind, the schema and the template refused naming the key
 * path, never a value.
 * <p>
 * The workflows, schemas and templates are literals, being the contract.
 */
@DisplayName("Workflow stages (GDR-FORMS-5)")
class WorkflowStagesTest {

    private static final String PATH = "workflows/stages.yaml";

    private static final String HEAD = """
            states: [draft, review]
            transitions:
              - { name: submit, from: draft, to: review, mechanism: save }
            """;

    /** A schema with the split parts {@code triage} and {@code assessment} and the plain object {@code notes}. */
    static final String SCHEMA = """
            {"$schema": "https://json-schema.org/draft/2020-12/schema", "type": "object",
             "properties": {"title": {"type": "string"}, "owner": {"type": "string"}, "state": {"type": "string"},
                            "notes": {"type": "object"},
                            "triage": {"type": "object", "gdr-split": true,
                                       "properties": {"relevant": {"type": "boolean"}}},
                            "assessment": {"type": "object", "gdr-split": true,
                                           "properties": {"finding": {"type": "string"}}}}}
            """;

    /** A template that inserts the fragment {@code assessment-notes} inside a section. */
    static final String TEMPLATE = """
            = {{title}}
            {{#assessment}}
            {{>assessment-notes}}
            {{/assessment}}
            """;

    private static FormsResult<Workflow> parse(String stages) {
        return Workflow.parse(PATH, (HEAD + stages).getBytes(StandardCharsets.UTF_8));
    }

    static Workflow workflow(String stages) {
        var result = parse(stages);
        assertTrue(result.isOk(), () -> "the workflow is read: " + result.detail());
        return Objects.requireNonNull(result.value());
    }

    static FormSchema schema() {
        return Objects.requireNonNull(FormSchema.parse("schemas/staged.schema.json",
                SCHEMA.getBytes(StandardCharsets.UTF_8)).value());
    }

    static DocumentTemplate template() {
        return Objects.requireNonNull(DocumentTemplate.parse("templates/staged.adoc.tpl",
                TEMPLATE.getBytes(StandardCharsets.UTF_8)).value());
    }

    static DocumentTransitions.Definition definition(Workflow workflow) {
        return new DocumentTransitions.Definition(DocumentTransitionsTest.perDocument(), schema(), workflow,
                template());
    }

    @Test
    @DisplayName("GDR-FORMS-5: stages are read with every key, and verify-identity defaults to false")
    void stagesRead() {
        var workflow = workflow("""
                stages:
                  - { name: triage, part: triage }
                  - name: assessment
                    part: assessment
                    after: [triage]
                    when: { field: /triage/relevant, equals: true }
                    narrative: [assessment-notes]
                    complete: { verify-identity: true }
                    reopen: {}
                """);

        assertAll(
                () -> assertEquals(List.of(
                        new Stage("triage", "triage", List.of(), null, List.of(), false, false),
                        new Stage("assessment", "assessment", List.of("triage"),
                                new Condition.Equals("/triage/relevant", true), List.of("assessment-notes"), true,
                                false)), workflow.stages(), "the stages, the defaults false"),
                () -> assertEquals(List.of(), Workflow.defaultWorkflow().stages(), "no stages by default"));
    }

    static Stream<Arguments> refused() {
        return Stream.of(
                Arguments.of("stages: x", "stages: not a list"),
                Arguments.of("stages: [x]", "stages[0]: not a mapping"),
                Arguments.of("stages: [{ name: a, part: triage, colour: red }]", "stages[0]: unknown key"),
                Arguments.of("stages: [{ part: triage }]", "stages[0].name: missing key"),
                Arguments.of("stages: [{ name: a }]", "stages[0].part: missing key"),
                Arguments.of("stages: [{ name: a, part: triage }, { name: a, part: assessment }]",
                        "stages[1].name: duplicate stage name"),
                Arguments.of("stages: [{ name: a, part: triage }, { name: b, part: triage }]",
                        "stages[1].part: the part of another stage"),
                Arguments.of("stages: [{ name: a, part: triage, after: [b] }]",
                        "stages[0].after[0]: names no stage of the workflow"),
                Arguments.of("stages: [{ name: a, part: triage, after: x }]", "stages[0].after: not a list"),
                Arguments.of("stages: [{ name: a, part: triage, after: [1] }]",
                        "stages[0].after[0]: not a non-blank string"),
                Arguments.of("stages: [{ name: a, part: triage, after: [a] }]", "stages[0].after: a cycle of after"),
                Arguments.of("stages: [{ name: c, part: notes }, { name: a, part: triage, after: [b] },"
                        + " { name: b, part: assessment, after: [a] }]", "stages[1].after: a cycle of after"),
                Arguments.of("stages: [{ name: a, part: triage, when: { field: x, equals: 1 } }]",
                        "stages[0].when.field: not a JSON Pointer"),
                Arguments.of("stages: [{ name: a, part: triage, narrative: [../x] }]",
                        "stages[0].narrative[0]: not a name segment"),
                Arguments.of("stages: [{ name: a, part: triage, narrative: [a/b] }]",
                        "stages[0].narrative[0]: not a name segment"),
                Arguments.of("stages: [{ name: a, part: triage, complete: { verify-identity: yes } }]",
                        "stages[0].complete.verify-identity: not a boolean"),
                Arguments.of("stages: [{ name: a, part: triage, reopen: { step-up: true } }]",
                        "stages[0].reopen: unknown key"),
                Arguments.of("stages: [{ name: a, part: triage, complete: true }]",
                        "stages[0].complete: not a mapping"));
    }

    @ParameterizedTest(name = "{1}")
    @MethodSource("refused")
    @DisplayName("GDR-FORMS-5: a stage the loader refuses is MALFORMED, naming the key path and the rule")
    void malformed(String stages, String problem) {
        assertEquals(FormsResult.passOn(StoreResult.of(StoreOutcome.MALFORMED, PATH + ": " + problem)), parse(stages),
                "the key path and the rule");
    }

    @Test
    @DisplayName("GDR-FORMS-5: the stages are checked against the schema and the template of the kind")
    void crossFileRules() {
        var notSplit = workflow("stages: [{ name: a, part: notes }]");
        var notInSchema = workflow("stages: [{ name: a, part: other }]");
        var notInserted = workflow("stages: [{ name: a, part: triage, narrative: [summary] }]");
        var fine = workflow("stages: [{ name: a, part: assessment, narrative: [assessment-notes] }]");
        var numbered = new Kind("entry", "register", "items", "schemas/staged.schema.json", null,
                "workflows/stages.yaml", new Numbering("R-", 3));
        var stagedSchema = schema();

        assertAll(
                () -> assertEquals("stages[0].part: not a split object property of the schema",
                        assertThrows(IllegalArgumentException.class, () -> definition(notSplit)).getMessage(),
                        "an object property without gdr-split"),
                () -> assertEquals("stages[0].part: not a split object property of the schema",
                        assertThrows(IllegalArgumentException.class, () -> definition(notInSchema)).getMessage(),
                        "no property of the schema"),
                () -> assertEquals("stages[0].narrative[0]: a fragment the template does not insert",
                        assertThrows(IllegalArgumentException.class, () -> definition(notInserted)).getMessage(),
                        "a fragment the template does not insert"),
                () -> assertEquals("stages: a numbered kind has no stages",
                        assertThrows(IllegalArgumentException.class, () -> new DocumentTransitions.Definition(numbered,
                                stagedSchema, fine, null)).getMessage(), "a numbered kind"),
                () -> assertEquals(fine, definition(fine).workflow(), "a fragment inserted inside a section"));
    }

    @Test
    @DisplayName("GDR-FORMS-5: the template names the fragments it inserts, also inside a section")
    void fragmentNames() {
        assertEquals(Set.of("assessment-notes"), template().fragmentNames(), "the fragment names");
    }
}
