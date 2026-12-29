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

import static de.cuioss.git.document.forms.SchemaValidatorTest.schema;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;


import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * What the budget of one check counts (GDR-FORMS-2): an evaluation of a keyword on a value it was evaluated on before,
 * and no other. So no value of the data lifts the budget, a schema that looks at each value once passes whatever the
 * size of the data, and a boolean schema counts as every other.
 * <p>
 * The tests count work and measure no time. The schemas, the sizes and the finding are the contract and kept as
 * literals.
 */
@DisplayName("The evaluations one check counts (GDR-FORMS-2)")
class RepeatedEvaluationsTest {

    /** A tree of conditions: the branches of {@code and} and of {@code or} describe the same children. */
    private static final String CONDITIONS = """
            {"$schema": "https://json-schema.org/draft/2020-12/schema", "type": "object",
             "properties": {"condition": {"$ref": "#/$defs/node"}},
             "$defs": {"node": {"oneOf": [
               {"type": "object", "properties": {"op": {"const": "and"},
                                                 "of": {"type": "array", "items": {"$ref": "#/$defs/node"}}}},
               {"type": "object", "properties": {"op": {"const": "or"},
                                                 "of": {"type": "array", "items": {"$ref": "#/$defs/node"}}}},
               {"type": "object", "properties": {"op": {"const": "field"}, "name": {"type": "string"}}}]}}}
            """;

    /** A tree whose node applies two branches that both describe its children; a node may hold a closed value. */
    private static final String TWO_BRANCHES_CLOSED = """
            {"$schema": "https://json-schema.org/draft/2020-12/schema", "type": "object",
             "properties": {"tree": {"$ref": "#/$defs/node"}},
             "$defs": {"node": {"type": "object",
               "properties": {"closed": {"type": "object", "additionalProperties": false},
                              "none": {"type": "array", "items": false}},
               "allOf": [{"properties": {"children": {"type": "array", "items": {"$ref": "#/$defs/node"}}}},
                         {"properties": {"children": {"items": {"$ref": "#/$defs/node"}}}}]}}}
            """;

    /**
     * A chain whose node leaves the properties its content does not describe to a schema with a mandatory field, so
     * the check of {@code required} asks at every level whether the content is satisfied.
     */
    private static final String UNEVALUATED_AT_EVERY_LEVEL = """
            {"$schema": "https://json-schema.org/draft/2020-12/schema", "type": "object",
             "properties": {"tree": {"$ref": "#/$defs/node"}},
             "$defs": {
               "node": {"allOf": [{"$ref": "#/$defs/content"}],
                        "unevaluatedProperties": {"type": "object", "required": ["id"]}},
               "content": {"type": "object", "properties": {
                 "next": {"$ref": "#/$defs/node"},
                 "rows": {"type": "array", "items": {"type": "object",
                                                     "properties": {"id": {"type": "integer"}}}}}}}}
            """;

    private static final ValidationResult BEYOND_THE_BUDGET = new ValidationResult.Invalid(List.of(new Violation("",
            "needs more than 131072 evaluations of a keyword of the schema on a value it was evaluated on before")));

    private final SchemaValidator validator = new SchemaValidator();

    /** A condition {@code levels} deep, {@code and} and {@code or} in turn, each with one condition. */
    private static Map<String, @Nullable Object> conditions(int levels) {
        Map<String, @Nullable Object> node = new LinkedHashMap<>();
        if (levels == 0) {
            node.put("op", "field");
            node.put("name", "amount");
            return node;
        }
        node.put("op", levels % 2 == 0 ? "and" : "or");
        List<Object> of = new ArrayList<>();
        of.add(conditions(levels - 1));
        node.put("of", of);
        return node;
    }

    /** A chain of nodes {@code levels} deep, each with one child; the last one holds the value. */
    private static Map<String, @Nullable Object> chain(int levels, String key, Object value) {
        Map<String, @Nullable Object> node = new LinkedHashMap<>();
        if (levels > 1) {
            List<Object> children = new ArrayList<>();
            children.add(chain(levels - 1, key, value));
            node.put("children", children);
        } else {
            node.put(key, value);
        }
        return node;
    }

    private static List<Object> zeros(int count) {
        List<Object> zeros = new ArrayList<>();
        for (int index = 0; index < count; index++) {
            zeros.add(0);
        }
        return zeros;
    }

    private static List<Object> rows(int count) {
        List<Object> rows = new ArrayList<>();
        for (int index = 0; index < count; index++) {
            Map<String, @Nullable Object> row = new LinkedHashMap<>();
            row.put("id", index);
            row.put("choice", "c" + index % 250);
            rows.add(row);
        }
        return rows;
    }

    @ParameterizedTest(name = "GDR-FORMS-2: a condition nested {0} levels deep is beyond the budget beside a list of"
            + " 100,000 values no schema looks at")
    @ValueSource(ints = {16, 20, 40})
    void valuesNoSchemaLooksAtLiftNothing(int levels) {
        Map<String, @Nullable Object> data = new LinkedHashMap<>();
        data.put("condition", conditions(levels));
        data.put("padding", zeros(100_000));

        var result = validator.validate(schema(CONDITIONS), data);

        assertEquals(BEYOND_THE_BUDGET, result, "the one finding names the limit, at the document");
    }

    @Test
    @DisplayName("GDR-FORMS-2: additionalProperties false under two branches ends by the budget, since each key it"
            + " refuses counts")
    void closedObjectUnderTwoBranchesEndsByTheBudget() {
        Map<String, @Nullable Object> closed = new LinkedHashMap<>();
        for (int index = 0; index < 200; index++) {
            closed.put("key" + index, 0);
        }
        Map<String, @Nullable Object> data = new LinkedHashMap<>();
        data.put("tree", chain(12, "closed", closed));

        var result = validator.validate(schema(TWO_BRANCHES_CLOSED), data);

        assertEquals(BEYOND_THE_BUDGET, result, "the one finding names the limit, at the document");
    }

    @Test
    @DisplayName("GDR-FORMS-2: items false under two branches ends by the budget, since each item it refuses counts")
    void closedListUnderTwoBranchesEndsByTheBudget() {
        Map<String, @Nullable Object> data = new LinkedHashMap<>();
        data.put("tree", chain(12, "none", zeros(200)));

        var result = validator.validate(schema(TWO_BRANCHES_CLOSED), data);

        assertEquals(BEYOND_THE_BUDGET, result, "the one finding names the limit, at the document");
    }

    @Test
    @DisplayName("GDR-FORMS-2: a closed object reached once reports each key, whatever their number")
    void closedObjectReachedOnceReportsEachKey() {
        Map<String, @Nullable Object> closed = new LinkedHashMap<>();
        closed.put("first", 0);
        closed.put("second", 0);
        Map<String, @Nullable Object> data = new LinkedHashMap<>();
        data.put("tree", chain(1, "closed", closed));

        var result = validator.validate(schema(TWO_BRANCHES_CLOSED), data);

        var invalid = assertInstanceOf(ValidationResult.Invalid.class, result);
        assertAll(
                () -> assertEquals(List.of("/tree/closed/first", "/tree/closed/second"),
                        invalid.violations().stream().map(Violation::pointer).toList(),
                        "one violation for each key"),
                () -> assertEquals("is not allowed by the schema", invalid.violations().getFirst().message(),
                        "the message of a schema that is false"));
    }

    @Test
    @DisplayName("GDR-FORMS-2: 1,000 rows with a labelled choice of 250 entries stay valid, since no keyword looks at"
            + " a value twice")
    void labelledChoiceOnManyRowsStaysValid() {
        var choices = new StringBuilder();
        for (int choice = 0; choice < 250; choice++) {
            choices.append(choice == 0 ? "" : ", ").append("{\"const\": \"c").append(choice)
                    .append("\", \"title\": \"Choice ").append(choice).append("\"}");
        }
        var labelled = schema("""
                {"$schema": "https://json-schema.org/draft/2020-12/schema", "type": "object",
                 "properties": {"rows": {"type": "array", "items": {"type": "object",
                   "properties": {"id": {"type": "integer"}, "choice": {"oneOf": [%s]}}}}}}
                """.formatted(choices));
        Map<String, @Nullable Object> data = new LinkedHashMap<>();
        data.put("rows", rows(1_000));

        assertAll(
                () -> assertInstanceOf(ValidationResult.Valid.class, validator.validate(labelled, data),
                        "504,004 evaluations, none of them a second one"),
                () -> assertInstanceOf(ValidationResult.Valid.class, validator.required(labelled, data),
                        "the check of the mandatory fields"));
    }

    @Test
    @DisplayName("GDR-FORMS-2: required passes where validate passes, also when every level asks what its content"
            + " leaves unevaluated")
    void requiredPassesWhereValidatePasses() {
        Map<String, @Nullable Object> node = new LinkedHashMap<>();
        node.put("rows", rows(4_000));
        for (int level = 0; level < 40; level++) {
            Map<String, @Nullable Object> outer = new LinkedHashMap<>();
            outer.put("next", node);
            node = outer;
        }
        Map<String, @Nullable Object> data = new LinkedHashMap<>();
        data.put("tree", node);
        var everyLevel = schema(UNEVALUATED_AT_EVERY_LEVEL);

        assertAll(
                () -> assertInstanceOf(ValidationResult.Valid.class, validator.validate(everyLevel, data),
                        "the validation looks at each value once"),
                () -> assertInstanceOf(ValidationResult.Valid.class, validator.required(everyLevel, data),
                        "each level validates its content anew, and none of them twice"));
    }

    @Test
    @DisplayName("GDR-FORMS-2: a list held at many places of data built in memory is a value evaluated again")
    void sharedListIsEvaluatedAgain() {
        var plain = schema("""
                {"$schema": "https://json-schema.org/draft/2020-12/schema", "type": "object",
                 "properties": {"lists": {"type": "array", "items": {"type": "array",
                                                                     "items": {"type": "integer"}}}}}
                """);
        List<Object> shared = zeros(1_000);
        List<Object> lists = new ArrayList<>();
        for (int place = 0; place < 200; place++) {
            lists.add(shared);
        }
        Map<String, @Nullable Object> data = new LinkedHashMap<>();
        data.put("lists", lists);

        assertAll(
                () -> assertEquals(BEYOND_THE_BUDGET, validator.validate(plain, data),
                        "199 further places of 1,000 items"),
                () -> assertInstanceOf(ValidationResult.Valid.class,
                        validator.validate(plain, Map.of("lists", lists.subList(0, 100))),
                        "99 further places are within it"));
    }
}
