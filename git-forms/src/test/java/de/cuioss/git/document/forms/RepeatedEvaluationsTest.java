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
import java.util.stream.Collectors;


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

    private static final String DRAFT = "\"$schema\": \"https://json-schema.org/draft/2020-12/schema\"";

    /** Twenty references to a definition, as the members of an {@code allOf}. */
    private static String twentyTimes(String definition) {
        return "[" + ("{\"$ref\": \"#/$defs/" + definition + "\"}, ").repeat(19) + "{\"$ref\": \"#/$defs/" + definition
                + "\"}]";
    }

    /**
     * The definitions {@code l1} to {@code l4}, each of the first three an {@code allOf} of twenty references to the
     * next: a schema that applies {@code l1} twenty times applies {@code last} to its value 160,000 times, within
     * the chain of schemas applied in place.
     */
    private static String levels(String last) {
        var levels = new StringBuilder("\"$defs\": {");
        for (int level = 1; level <= 3; level++) {
            levels.append("\"l").append(level).append("\": {\"allOf\": ").append(twentyTimes("l" + (level + 1)))
                    .append("}, ");
        }
        return levels.append("\"l4\": ").append(last).append("}").toString();
    }

    @Test
    @DisplayName("GDR-FORMS-2: a schema applied again and again to a document without a value of the schema is beyond"
            + " the budget")
    void emptyDocumentCounts() {
        var often = schema("{" + DRAFT + ", \"allOf\": " + twentyTimes("l1") + ", " + levels("{\"type\": \"object\"}")
                + "}");
        Map<String, @Nullable Object> onlyReserved = new LinkedHashMap<>();
        onlyReserved.put("gdr", Map.of("state", "draft"));

        assertAll(
                () -> assertEquals(BEYOND_THE_BUDGET, validator.validate(often, onlyReserved),
                        "the document holds the reserved key alone, so the schema sees an empty mapping"),
                () -> assertEquals(BEYOND_THE_BUDGET, validator.validate(often, Map.of("field", 1)),
                        "as for a document with a field"));
    }

    @Test
    @DisplayName("GDR-FORMS-2: a schema applied again and again to the name of a property is beyond the budget")
    void namesCount() {
        var names = schema("{" + DRAFT + ", \"type\": \"object\", \"propertyNames\": {\"allOf\": " + twentyTimes("l1")
                + "}, " + levels("{\"type\": \"string\"}") + "}");

        assertEquals(BEYOND_THE_BUDGET, validator.validate(names, Map.of("field", 1)),
                "a name is told by its object and its place there");
    }

    @Test
    @DisplayName("GDR-FORMS-2: property names under a plain schema stay valid, whatever their number")
    void manyNamesStayValid() {
        var names = schema("""
                {"$schema": "https://json-schema.org/draft/2020-12/schema", "type": "object",
                 "propertyNames": {"type": "string", "maxLength": 12}}
                """);
        Map<String, @Nullable Object> data = new LinkedHashMap<>();
        for (int index = 0; index < 200_000; index++) {
            data.put("k" + index, index);
        }

        assertInstanceOf(ValidationResult.Valid.class, validator.validate(names, data),
                "each keyword looks at each name once");
    }

    @Test
    @DisplayName("GDR-FORMS-2: required counts what each level validates again, and ends at the evaluations it may"
            + " make across its validations")
    void requiredCountsWhatEachLevelValidatesAgain() {
        Map<String, @Nullable Object> node = new LinkedHashMap<>();
        node.put("rows", rows(40_000));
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
                () -> assertEquals(new ValidationResult.Invalid(List.of(new Violation("", "needs more than 2097152"
                                + " evaluations of a keyword of the schema on a value to decide what the schema leaves"
                                + " unevaluated"))), validator.required(everyLevel, data),
                        "40 levels validate the 40,000 rows again"));
    }

    /**
     * Rows of three alternatives. With {@code shared} each alternative includes the base, so the keywords of the base
     * are evaluated on a row once for each alternative; without it the base stands beside the choice.
     */
    private static FormSchema union(boolean shared) {
        String base = "{\"$ref\": \"#/$defs/base\"}";
        String alternatives = "abc".chars().mapToObj(kind -> "{" + (shared ? "\"allOf\": [" + base + "], " : "")
                + "\"properties\": {\"kind\": {\"const\": \"" + (char) kind + "\"}}}")
                .collect(Collectors.joining(", "));
        return schema("{" + DRAFT + ", \"type\": \"object\", "
                + "\"properties\": {\"rows\": {\"type\": \"array\", \"items\": {"
                + (shared ? "" : "\"allOf\": [" + base + "], ") + "\"oneOf\": [" + alternatives + "]}}}, "
                + "\"$defs\": {\"base\": {\"type\": \"object\", \"properties\": {\"id\": {\"type\": \"integer\"}, "
                + "\"name\": {\"type\": \"string\"}, \"kind\": {\"type\": \"string\"}}}}}");
    }

    private static Map<String, @Nullable Object> unionRows(int count) {
        List<Object> rows = new ArrayList<>();
        for (int index = 0; index < count; index++) {
            Map<String, @Nullable Object> row = new LinkedHashMap<>();
            row.put("id", index);
            row.put("name", "n" + index);
            row.put("kind", String.valueOf("abc".charAt(index % 3)));
            rows.add(row);
        }
        Map<String, @Nullable Object> data = new LinkedHashMap<>();
        data.put("rows", rows);
        return data;
    }

    @Test
    @DisplayName("GDR-FORMS-2: rows of three alternatives that each include a common base evaluate the base three times,"
            + " so 2,000 rows pass and 20,000 do not; with the base beside the choice 20,000 pass")
    void unionRowsWithASharedBase() {
        assertAll(
                () -> assertInstanceOf(ValidationResult.Valid.class, validator.validate(union(true), unionRows(2_000)),
                        "2,000 rows are within the budget"),
                () -> assertEquals(BEYOND_THE_BUDGET, validator.validate(union(true), unionRows(20_000)),
                        "20,000 rows evaluate the base again too often"),
                () -> assertInstanceOf(ValidationResult.Valid.class, validator.validate(union(false), unionRows(20_000)),
                        "the base beside the choice is evaluated once for each row"));
    }

    @Test
    @DisplayName("GDR-FORMS-2: required passes where validate passes, also when the one level that asks what its"
            + " content leaves unevaluated includes that content through a reference")
    void requiredValidatesAReferenceAndItsTargetOnce() {
        String base = "{\"$ref\": \"#/$defs/base\"}";
        String alternatives = "abc".chars().mapToObj(kind -> "{\"allOf\": [" + base + "], \"properties\": {\"kind\": "
                + "{\"const\": \"" + (char) kind + "\"}}}").collect(Collectors.joining(", "));
        var included = schema("{" + DRAFT + ", \"type\": \"object\", \"allOf\": [{\"$ref\": \"#/$defs/content\"}], "
                + "\"unevaluatedProperties\": {\"type\": \"object\", \"required\": [\"id\"]}, "
                + "\"$defs\": {\"content\": {\"type\": \"object\", \"properties\": {\"rows\": {\"type\": \"array\", "
                + "\"items\": {\"oneOf\": [" + alternatives + "]}}}}, "
                + "\"base\": {\"type\": \"object\", \"properties\": {\"id\": {\"type\": \"integer\"}, "
                + "\"name\": {\"type\": \"string\"}, \"kind\": {\"type\": \"string\"}}}}}");
        Map<String, @Nullable Object> data = unionRows(7_000);

        assertAll(
                () -> assertInstanceOf(ValidationResult.Valid.class, validator.validate(included, data),
                        "7,000 rows evaluate the base again within the budget"),
                () -> assertInstanceOf(ValidationResult.Valid.class, validator.required(included, data),
                        "the member that is the reference and its target are one validation"));
    }

    @Test
    @DisplayName("GDR-FORMS-2: a schema applied twice to each name counts each of its keywords once for each name")
    void namesCountOnceForEachNameAndKeyword() {
        var twice = schema("{" + DRAFT + ", \"type\": \"object\", \"propertyNames\": {\"allOf\": [{\"$ref\": "
                + "\"#/$defs/name\"}, {\"$ref\": \"#/$defs/name\"}]}, "
                + "\"$defs\": {\"name\": {\"type\": \"string\", \"maxLength\": 20}}}");
        Map<String, @Nullable Object> within = new LinkedHashMap<>();
        // the two keywords of the definition are evaluated a second time on each name: 131,072 evaluations again
        for (int index = 0; index < 65_536; index++) {
            within.put("k" + index, index);
        }
        Map<String, @Nullable Object> beyond = new LinkedHashMap<>(within);
        beyond.put("one-more", 0);

        assertAll(
                () -> assertInstanceOf(ValidationResult.Valid.class, validator.validate(twice, within),
                        "65,536 names are within the budget"),
                () -> assertEquals(BEYOND_THE_BUDGET, validator.validate(twice, beyond), "one more name is beyond it"));
    }

    @Test
    @DisplayName("GDR-FORMS-2: definitions that stand before the schema that uses them count the same")
    void definitionsBeforeTheirUse() {
        var before = schema("{" + DRAFT + ", " + levels("{\"type\": \"object\"}") + ", \"allOf\": " + twentyTimes("l1")
                + "}");

        assertEquals(BEYOND_THE_BUDGET, validator.validate(before, Map.of("field", 1)));
    }

    @Test
    @DisplayName("GDR-FORMS-2: required validates the scalar items of a list alone, each as a value of its own")
    void scalarItemsValidatedAlone() {
        var contains = schema("{" + DRAFT + ", \"type\": \"object\", \"properties\": {\"list\": {\"type\": \"array\", "
                + "\"contains\": {\"type\": \"integer\"}, "
                + "\"unevaluatedItems\": {\"type\": \"object\", \"required\": [\"id\"]}}}}");
        List<Object> items = new ArrayList<>();
        for (int index = 0; index < 200_000; index++) {
            items.add(index);
        }
        Map<String, @Nullable Object> data = new LinkedHashMap<>();
        data.put("list", items);

        assertAll(
                () -> assertInstanceOf(ValidationResult.Valid.class, validator.validate(contains, data)),
                () -> assertInstanceOf(ValidationResult.Valid.class, validator.required(contains, data),
                        "200,000 validations of one integer each evaluate nothing again"));
    }

    @Test
    @DisplayName("GDR-FORMS-2: the empty values of a mapping held at many places count with it in the check of the"
            + " mandatory fields")
    void emptyValuesOfASharedMappingCount() {
        var properties = new StringBuilder();
        for (int index = 0; index < 32; index++) {
            properties.append(index == 0 ? "" : ", ").append("\"e").append(index)
                    .append("\": {\"type\": \"object\", \"required\": [\"x\"]}");
        }
        var rows = schema("{" + DRAFT + ", \"type\": \"object\", \"properties\": {\"rows\": {\"type\": \"array\", "
                + "\"items\": {\"type\": \"object\", \"properties\": {" + properties + "}}}}}");
        List<Object> shared = new ArrayList<>();
        List<Object> own = new ArrayList<>();
        Map<String, @Nullable Object> one = emptyValues();
        for (int row = 0; row < 4_500; row++) {
            shared.add(one);
            own.add(emptyValues());
        }

        assertAll(
                () -> assertEquals(BEYOND_THE_BUDGET, validator.required(rows, Map.of("rows", shared)),
                        "4,499 further places of a mapping and its 32 empty values"),
                () -> assertEquals(144_000,
                        assertInstanceOf(ValidationResult.MandatoryFieldsMissing.class,
                                validator.required(rows, Map.of("rows", own))).pointers().size(),
                        "rows of their own are met once, and each empty value misses its field"));
    }

    private static Map<String, @Nullable Object> emptyValues() {
        Map<String, @Nullable Object> row = new LinkedHashMap<>();
        for (int index = 0; index < 32; index++) {
            row.put("e" + index, new LinkedHashMap<>());
        }
        return row;
    }

    @ParameterizedTest
    @ValueSource(ints = {63, 64})
    @DisplayName("GDR-FORMS-2: a boolean schema counts at every depth the reader takes a schema at")
    void booleanSchemaAtTheDeepestLevel(int levels) {
        // each level is a schema object and its mapping of properties: 64 levels nest 128 mappings
        var deep = schema("{" + DRAFT + ", \"type\": \"object\", \"properties\": {\"a\": "
                + "{\"properties\": {\"a\": ".repeat(levels - 1) + "true" + "}}".repeat(levels - 1) + "}}");

        assertInstanceOf(ValidationResult.Valid.class, validator.validate(deep, Map.of("a", Map.of())));
    }
}
