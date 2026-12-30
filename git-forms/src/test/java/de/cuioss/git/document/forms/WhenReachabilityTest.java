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

import static de.cuioss.git.document.forms.DocumentTransitionsTest.bytes;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Objects;
import java.util.stream.Stream;


import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The check of {@link DocumentDefinition#of} on the {@code when} of a stage and of a deadline (GDR-FORMS-5, GDR-FORMS-6): a
 * condition on a field the structure of the schema rules out could never hold, so the stage would never apply and
 * leave the gate of the finalize. Such a workflow is refused as {@code MALFORMED} naming the stage by its position; a
 * schema that permits further properties rules no field out, and its workflow loads.
 * <p>
 * The schemas, the pointers and the details are the contract and kept as literals.
 */
@DisplayName("DocumentDefinition.of, a when on a field the schema cannot hold (GDR-FORMS-5)")
class WhenReachabilityTest {

    /** The part {@code triage}, closed, in the schema of the staged kind. */
    private static final String CLOSED_TRIAGE = """
            {"type": "object", "gdr-split": true, "additionalProperties": false,
             "properties": {"relevant": {"type": "boolean"}}}""";

    private static final String OPEN_TRIAGE = """
            {"type": "object", "gdr-split": true, "properties": {"relevant": {"type": "boolean"}}}""";

    private static FormSchema schema(String triage, String rest) {
        var parsed = FormSchema.parse("schemas/staged.schema.json", bytes("""
                {"$schema": "https://json-schema.org/draft/2020-12/schema", "type": "object",
                 "properties": {"title": {"type": "string"}, "owner": {"type": "string"},
                                "triage": %s,
                                "assessment": {"type": "object", "gdr-split": true,
                                               "properties": {"finding": {"type": "string"}},
                                               "required": ["finding"]}}%s}
                """.formatted(triage, rest)));
        assertTrue(parsed.isOk(), () -> "the schema is read: " + parsed.detail());
        return Objects.requireNonNull(parsed.value());
    }

    /** The body of the unit of the kind: {@code draft}, {@code review} and {@code approved}. */
    private static final String UNIT = """
            start draft

            state draft
                link next submit [noop] ()
                    mechanism save
                    do doc.perform
                        performed -> review

            state review
                link next approve [noop] ()
                    mechanism finalize
                    do doc.perform
                        performed -> approved

            state approved terminal done success
            """;

    private static TestWorkflow workflow(String pointer, String deadlines) {
        return workflowWhen("{ field: %s, equals: true }".formatted(pointer), deadlines);
    }

    private static TestWorkflow workflowWhen(String when, String deadlines) {
        return TestWorkflow.of(UNIT, """
                stages:
                  - { name: triage, part: triage }
                  - name: assessment
                    part: assessment
                    after: [triage]
                    when: %s
                """.formatted(when) + deadlines);
    }

    private static FormsResult<DocumentDefinition> defined(FormSchema schema, TestWorkflow workflow) {
        return workflow.definition(DocumentTransitionsTest.perDocument(), schema, DocumentTransitionsTest.template());
    }

    private static FormsResult<DocumentDefinition> refused(String detail) {
        return FormsResult.passOn(StoreResult.of(StoreOutcome.MALFORMED, detail));
    }

    @Test
    @DisplayName("GDR-FORMS-5: one wrong letter in the pointer of a stage is MALFORMED over a closed schema, and loads"
            + " over an open one")
    void oneWrongLetter() {
        var mistyped = workflow("/triage/relevent", "");

        var closed = defined(schema(CLOSED_TRIAGE, ""), mistyped);
        var open = defined(schema(OPEN_TRIAGE, ""), mistyped);
        var correct = defined(schema(CLOSED_TRIAGE, ""), workflow("/triage/relevant", ""));

        assertAll(
                () -> assertEquals(refused("stages[1].when: a field the schema cannot hold"), closed,
                        "the stage would never apply, and the finalize would not wait for it"),
                () -> assertTrue(open.isOk(), () -> "a schema that permits further properties: " + open.detail()),
                () -> assertTrue(correct.isOk(), () -> "the declared field: " + correct.detail()));
    }

    static Stream<Arguments> ruledOut() {
        return Stream.of(
                Arguments.of("a property the closed root does not declare", OPEN_TRIAGE,
                        ", \"additionalProperties\": false", "/triag/relevant"),
                Arguments.of("an escaped name the closed part does not declare", CLOSED_TRIAGE, "",
                        "/triage/rel~1evant"),
                Arguments.of("a position in a part that is an object only", CLOSED_TRIAGE, "", "/triage/0"),
                Arguments.of("a member of a field that is a text", """
                        {"type": "object", "gdr-split": true, "properties": {"relevant": {"type": "string"}}}""", "",
                        "/triage/relevant/value"),
                Arguments.of("a position in a part whose type lists the object alone", """
                        {"type": "object", "gdr-split": true, "properties": {"detail": {"type": ["object"],
                         "additionalProperties": false, "properties": {"level": {"type": "boolean"}}}}}""", "",
                        "/triage/detail/0"),
                Arguments.of("a property the part declares as false", """
                        {"type": "object", "gdr-split": true, "additionalProperties": false,
                         "properties": {"relevant": false, "urgent": {"type": "boolean"}}}""", "",
                        "/triage/relevant"),
                Arguments.of("a member of a text that another declaration permits as true", """
                        {"type": "object", "gdr-split": true, "properties": {"relevant": true},
                         "allOf": [{"properties": {"relevant": {"type": "string"}}}]}""", "",
                        "/triage/relevant/value"),
                Arguments.of("a position in a field that is a text", """
                        {"type": "object", "gdr-split": true, "properties": {"relevant": {"type": "string"}}}""", "",
                        "/triage/relevant/0"),
                Arguments.of("a part closed through a reference", """
                        {"type": "object", "gdr-split": true, "properties": {"relevant": {"type": "boolean"},
                         "detail": {"$ref": "#/$defs/detail"}}}""", """
                        , "$defs": {"detail": {"type": "object", "additionalProperties": false,
                                                "properties": {"level": {"type": "boolean"}}}}""",
                        "/triage/detail/levl"),
                Arguments.of("a part closed by unevaluatedProperties over allOf", """
                        {"type": "object", "gdr-split": true, "unevaluatedProperties": false,
                         "allOf": [{"properties": {"relevant": {"type": "boolean"}}}]}""", "", "/triage/relevent"));
    }

    @ParameterizedTest(name = "GDR-FORMS-5: {0} is ruled out")
    @MethodSource("ruledOut")
    void ruledOutByTheStructure(String name, String triage, String rest, String pointer) {
        var result = defined(schema(triage, rest), workflow(pointer, ""));

        assertEquals(refused("stages[1].when: a field the schema cannot hold"), result, name);
    }

    static Stream<Arguments> notRuledOut() {
        return Stream.of(
                Arguments.of("a property a pattern may select", """
                        {"type": "object", "gdr-split": true, "additionalProperties": false,
                         "patternProperties": {"^rel": {"type": "boolean"}}}""", "", "/triage/relevent"),
                Arguments.of("a property only a branch of anyOf declares", """
                        {"type": "object", "gdr-split": true, "unevaluatedProperties": false,
                         "anyOf": [{"properties": {"relevant": {"type": "boolean"}}},
                                   {"properties": {"urgent": {"type": "boolean"}}}]}""", "", "/triage/urgent"),
                Arguments.of("a property declared through a reference", """
                        {"type": "object", "gdr-split": true, "properties": {"relevant": {"type": "boolean"},
                         "detail": {"$ref": "#/$defs/detail"}}}""", """
                        , "$defs": {"detail": {"type": "object", "additionalProperties": false,
                                                "properties": {"level": {"type": "boolean"}}}}""",
                        "/triage/detail/level"),
                Arguments.of("a property declared beside unevaluatedProperties through allOf", """
                        {"type": "object", "gdr-split": true, "unevaluatedProperties": false,
                         "allOf": [{"properties": {"relevant": {"type": "boolean"}}}]}""", "", "/triage/relevant"),
                Arguments.of("a property only a branch declares as false", """
                        {"type": "object", "gdr-split": true,
                         "anyOf": [{"properties": {"relevant": false}},
                                   {"properties": {"relevant": {"type": "boolean"}}}]}""", "", "/triage/relevant"),
                Arguments.of("a member of a field that may be an object", """
                        {"type": "object", "gdr-split": true,
                         "properties": {"relevant": {"type": ["object", "null"]}}}""", "", "/triage/relevant/value"),
                Arguments.of("a field of an item of a list, which is not checked", """
                        {"type": "object", "gdr-split": true, "additionalProperties": false,
                         "properties": {"flags": {"type": "array", "items": {"type": "object",
                             "additionalProperties": false, "properties": {"set": {"type": "boolean"}}}}}}""", "",
                        "/triage/flags/0/sett"),
                Arguments.of("an item of a list", """
                        {"type": "object", "gdr-split": true, "additionalProperties": false,
                         "properties": {"flags": {"type": "array", "items": {"type": "boolean"}}}}""", "",
                        "/triage/flags/0"),
                Arguments.of("further properties a schema describes", """
                        {"type": "object", "gdr-split": true, "additionalProperties": {"type": "boolean"}}""", "",
                        "/triage/relevent"));
    }

    @ParameterizedTest(name = "GDR-FORMS-5: {0} is not ruled out")
    @MethodSource("notRuledOut")
    void leftToTheData(String name, String triage, String rest, String pointer) {
        var result = defined(schema(triage, rest), workflow(pointer, ""));

        assertTrue(result.isOk(), () -> name + ": " + result.detail());
    }

    @Test
    @DisplayName("GDR-FORMS-5: a when that can hold through one alternative loads, one that cannot is MALFORMED")
    void alternatives() {
        var schema = schema(CLOSED_TRIAGE, "");

        var oneAlternative = defined(schema, workflowWhen("""
                { any: [ { field: /triage/relevent, equals: true }, { field: /triage/relevant, equals: true } ] }""",
                ""));
        var noAlternative = defined(schema, workflowWhen("""
                { any: [ { field: /triage/relevent, equals: true }, { field: /triage/relevnt, equals: true } ] }""",
                ""));
        var oneOfAll = defined(schema, workflowWhen("""
                { all: [ { field: /triage/relevent, equals: true }, { field: /triage/relevant, equals: true } ] }""",
                ""));

        assertAll(
                () -> assertTrue(oneAlternative.isOk(),
                        () -> "the condition holds through the declared field: " + oneAlternative.detail()),
                () -> assertEquals(refused("stages[1].when: a field the schema cannot hold"), noAlternative,
                        "no alternative can hold"),
                () -> assertEquals(refused("stages[1].when: a field the schema cannot hold"), oneOfAll,
                        "every condition of all must hold, and one cannot"));
    }

    @Test
    @DisplayName("GDR-FORMS-6: the when of a deadline on a field the closed schema cannot hold is MALFORMED")
    void deadlineCondition() {
        var mistyped = workflow("/triage/relevant", """
                deadlines:
                  - { state: review, within: P14D }
                  - { state: review, within: P7D, when: { field: /triage/relevent, equals: true } }
                """);

        var closed = defined(schema(CLOSED_TRIAGE, ""), mistyped);
        var open = defined(schema(OPEN_TRIAGE, ""), mistyped);

        assertAll(
                () -> assertEquals(refused("deadlines[1].when: a field the schema cannot hold"), closed,
                        "the deadline would never be due"),
                () -> assertTrue(open.isOk(), () -> "a schema that permits further properties: " + open.detail()));
    }
}
