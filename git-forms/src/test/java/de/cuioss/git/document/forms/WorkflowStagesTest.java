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
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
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
 * The stages of a workflow (GDR-FORMS-5): the key {@code stages} of the file of the stages and deadlines
 * ({@link StageSet}) read into {@link Stage} with its defaults, every load
 * rule refused as the passed-on {@link StoreOutcome#MALFORMED} naming the key path and the rule, and every cross-file
 * rule of {@link DocumentDefinition#of} against the kind, the schema and the template returned as the
 * passed-on {@link StoreOutcome#MALFORMED} naming the key path, never a value; a template that does not match the kind
 * is thrown.
 * <p>
 * The workflows, schemas and templates are literals, being the contract.
 */
@DisplayName("Workflow stages (GDR-FORMS-5)")
class WorkflowStagesTest {

    private static final String PATH = "workflows/stages.yaml";

    /** The body of the unit of the kind: {@code draft} and {@code review} with the transition {@code submit}. */
    private static final String UNIT = """
            start draft

            state draft
                link next submit [noop] ()
                    mechanism save
                    do doc.perform
                        performed -> review

            state review terminal done success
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

    private static FormsResult<StageSet> parse(String stages) {
        return StageSet.parse(PATH, stages.getBytes(StandardCharsets.UTF_8));
    }

    /** The workflow of the kind with the stages given. */
    static TestWorkflow workflow(String stages) {
        return TestWorkflow.of(UNIT, stages);
    }

    static FormSchema schema() {
        return Objects.requireNonNull(FormSchema.parse("schemas/staged.schema.json",
                SCHEMA.getBytes(StandardCharsets.UTF_8)).value());
    }

    static DocumentTemplate template() {
        return Objects.requireNonNull(DocumentTemplate.parse("templates/staged.adoc.tpl",
                TEMPLATE.getBytes(StandardCharsets.UTF_8)).value());
    }

    static FormsResult<DocumentDefinition> define(TestWorkflow workflow) {
        return workflow.definition(DocumentTransitionsTest.perDocument(), schema(), template());
    }

    static DocumentDefinition definition(TestWorkflow workflow) {
        return DocumentTransitionsTest.defined(DocumentTransitionsTest.perDocument(), schema(), workflow, template());
    }

    private static FormsResult<DocumentDefinition> malformed(String detail) {
        return FormsResult.passOn(StoreResult.of(StoreOutcome.MALFORMED, detail));
    }

    @Test
    @DisplayName("GDR-FORMS-5: stages are read with every key; step-up defaults to false and right to none")
    void stagesRead() {
        var workflow = workflow("""
                stages:
                  - { name: triage, part: triage }
                  - name: assessment
                    part: assessment
                    after: [triage]
                    when: { field: /triage/relevant, equals: true }
                    narrative: [assessment-notes]
                    complete: { step-up: true }
                    reopen: { right: reopen-stage, x-label: kept for the application }
                """);

        assertAll(
                () -> assertEquals(List.of(
                                new Stage("triage", "triage", List.of(), null, List.of(), Stage.Requirements.NONE,
                                        Stage.Requirements.NONE),
                                new Stage("assessment", "assessment", List.of("triage"),
                                        new Condition.Equals("/triage/relevant", true), List.of("assessment-notes"),
                                        new Stage.Requirements(true, null), new Stage.Requirements(false, "reopen-stage"))),
                        workflow.stages().stages(), "the stages, the defaults false and no right"),
                () -> assertEquals(List.of(), TestWorkflow.defaults().stages().stages(), "no stages by default"));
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
                Arguments.of("stages: [{ name: a, part: triage, complete: { step-up: yes } }]",
                        "stages[0].complete.step-up: not a boolean"),
                Arguments.of("stages: [{ name: a, part: triage, reopen: { verify-identity: true } }]",
                        "stages[0].reopen: unknown key"),
                Arguments.of("stages: [{ name: a, part: triage, reopen: { right: \" \" } }]",
                        "stages[0].reopen.right: not a non-blank string"),
                Arguments.of("stages: [{ name: \"a\\u0007b\", part: triage }]",
                        "stages[0].name: whitespace, a control character or more than 255 characters"),
                Arguments.of("stages: [{ name: " + "a".repeat(StageSet.MAX_NAME_LENGTH + 1) + ", part: triage }]",
                        "stages[0].name: whitespace, a control character or more than 255 characters"),
                Arguments.of("stages: [{ name: a b, part: triage }]",
                        "stages[0].name: whitespace, a control character or more than 255 characters"),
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
    @DisplayName("GDR-FORMS-5: a long chain of after with a cycle at its end is refused, naming the stage")
    void longChainWithCycleAtItsEnd() {
        int count = 10_000;
        var stages = new StringBuilder("stages:\n  - { name: s0, part: p0 }\n");
        for (int index = 1; index < count - 2; index++) {
            stages.append("  - { name: s").append(index).append(", part: p").append(index).append(", after: [s")
                    .append(index - 1).append("] }\n");
        }
        int first = count - 2;
        int second = count - 1;
        stages.append("  - { name: s").append(first).append(", part: p").append(first).append(", after: [s")
                .append(first - 1).append(", s").append(second).append("] }\n");
        stages.append("  - { name: s").append(second).append(", part: p").append(second).append(", after: [s")
                .append(first).append("] }\n");

        var result = assertTimeoutPreemptively(Duration.ofSeconds(10), () -> parse(stages.toString()),
                "a long chain ends in a result");

        assertEquals(FormsResult.passOn(StoreResult.of(StoreOutcome.MALFORMED,
                        PATH + ": stages[" + first + "].after: a cycle of after")), result,
                "the first stage of the file on the cycle, not one of the stages before it");
    }

    /** A short stage name for a chain index, a letter and the index in base 36, so it is never read as a number. */
    private static String chainName(int index) {
        return "s" + Integer.toString(index, 36);
    }

    /**
     * A chain of stages that all lie after a cycle and come before it in the file: Kahn's pass settles none of them, so
     * a search per remaining stage for a path back to itself walks the whole rest of the chain down to the cycle each
     * time, about 2.9 * 10^8 steps for the 24,000 stages of this file within {@link StageSet#MAX_FILE_BYTES}. Measured
     * on 2026-12-13 through JUnit under Maven Surefire on Linux x64: a check with a search per remaining stage took
     * about 13 seconds, one linear pass and one linear search over what remains about 0.6 seconds, the reading of the
     * file and the start of the test class included. The bound of 6 seconds lies between the two with a margin of
     * ten above the linear check, for a loaded machine, and of two below the other. The chain of {@link #longChainWithCycleAtItsEnd()}, its stages in the order of {@code after},
     * is settled by one pass even of a check that searches per remaining stage, so it cannot tell the two apart.
     */
    @Test
    @DisplayName("GDR-FORMS-5: a long chain after a cycle, the cycle last in the file, is refused in linear time")
    void longChainAfterCycleLastInFile() {
        int count = 24_000;
        var stages = new StringBuilder("stages:\n- {name: ").append(chainName(0)).append(", part: ")
                .append(chainName(0)).append(", after: [x-0]}\n");
        for (int index = 1; index < count; index++) {
            stages.append("- {name: ").append(chainName(index)).append(", part: ").append(chainName(index))
                    .append(", after: [").append(chainName(index - 1)).append("]}\n");
        }
        stages.append("- {name: x-0, part: x-0, after: [x-1]}\n");
        stages.append("- {name: x-1, part: x-1, after: [x-0]}\n");
        assertTrue(stages.length() <= StageSet.MAX_FILE_BYTES, "the file is within the size limit");

        var result = assertTimeoutPreemptively(Duration.ofSeconds(6), () -> parse(stages.toString()),
                "one linear pass and one linear search, no search per stage");

        assertEquals(FormsResult.passOn(StoreResult.of(StoreOutcome.MALFORMED,
                        PATH + ": stages[" + count + "].after: a cycle of after")), result,
                "the first stage of the file on the cycle, none of the stages after it");
    }

    @Test
    @DisplayName("GDR-FORMS-5: a stage that does not match the kind, the schema or the template is MALFORMED")
    void crossFileRules() {
        var notSplit = workflow("stages: [{ name: a, part: notes }]");
        var notInSchema = workflow("stages: [{ name: a, part: other }]");
        var notInserted = workflow("stages: [{ name: a, part: triage, narrative: [summary] }]");
        var fine = workflow("stages: [{ name: a, part: assessment, narrative: [assessment-notes] }]");
        var numbered = new Kind("entry", "register", "items", "schemas/staged.schema.json", null,
                "workflows/stages.yaml", new Numbering("R-", 3));
        var stagedSchema = schema();

        assertAll(
                () -> assertEquals(malformed("stages[0].part: not a split object property of the schema"),
                        define(notSplit), "an object property without gdr-split"),
                () -> assertEquals(malformed("stages[0].part: not a split object property of the schema"),
                        define(notInSchema), "no property of the schema"),
                () -> assertEquals(malformed("stages[0].narrative[0]: a fragment the template does not insert"),
                        define(notInserted), "a fragment the template does not insert"),
                () -> assertEquals(malformed("stages: a numbered kind has no stages"),
                        fine.definition(numbered, stagedSchema, null), "a numbered kind"),
                () -> assertEquals(fine.stages(), definition(fine).stages(), "a fragment inserted inside a section"));
    }

    @Test
    @DisplayName("GDR-FORMS-5: a template that does not match the kind is a wiring error and is thrown")
    void templateMismatchThrows() {
        var fine = workflow("stages: [{ name: a, part: assessment, narrative: [assessment-notes] }]");
        var withoutTemplate = new Kind("entry", "register", "items", "schemas/staged.schema.json", null,
                "workflows/stages.yaml", new Numbering("R-", 3));
        var stagedSchema = schema();
        var stagedTemplate = template();
        var withTemplate = DocumentTransitionsTest.perDocument();
        var defaultWorkflow = TestWorkflow.defaults();

        assertAll(
                () -> assertEquals("template: given exactly when the kind declares one",
                        assertThrows(IllegalArgumentException.class,
                                () -> fine.definition(withTemplate, stagedSchema, null))
                                .getMessage(),
                        "no template for a kind with one"),
                () -> assertEquals("template: given exactly when the kind declares one",
                        assertThrows(IllegalArgumentException.class,
                                () -> defaultWorkflow.definition(withoutTemplate, stagedSchema, stagedTemplate))
                                .getMessage(),
                        "a template for a kind without one"));
    }

    @Test
    @DisplayName("GDR-FORMS-5: the template names the fragments it inserts, also inside a section")
    void fragmentNames() {
        assertEquals(Set.of("assessment-notes"), template().fragmentNames(), "the fragment names");
    }
}
