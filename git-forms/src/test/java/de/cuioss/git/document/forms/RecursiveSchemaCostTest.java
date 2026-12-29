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

import java.io.Serial;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;


import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The work of one check under a recursive schema that reaches the same children through two branches (GDR-FORMS-2):
 * the validator evaluates every branch and remembers nothing, so its evaluations take a budget, and data nested deep in
 * such a schema is {@link ValidationResult.Invalid} with the one finding that names the limit; a tree of conditions of
 * ordinary depth stays valid. The check of {@code required} walks each schema once per value, whatever the number of
 * branches that lead to it, and reports the missing fields in the order of the data.
 * <p>
 * The tests count work and measure no time. The schemas, the depths and the finding are the contract and kept as
 * literals.
 */
@DisplayName("The work of one check under a recursive schema (GDR-FORMS-2)")
class RecursiveSchemaCostTest {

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

    /** A tree whose node applies two branches that both describe its children. */
    private static final String TWO_BRANCHES = """
            {"$schema": "https://json-schema.org/draft/2020-12/schema", "type": "object",
             "properties": {"tree": {"$ref": "#/$defs/node"}},
             "$defs": {"node": {"type": "object", "required": ["name"],
               "allOf": [{"properties": {"children": {"type": "array", "items": {"$ref": "#/$defs/node"}}}},
                         {"properties": {"children": {"items": {"$ref": "#/$defs/node"}}}}]}}}
            """;

    /** As {@link #TWO_BRANCHES}, with a schema for the properties its branches leave unevaluated. */
    private static final String TWO_BRANCHES_UNEVALUATED = """
            {"$schema": "https://json-schema.org/draft/2020-12/schema", "type": "object",
             "properties": {"tree": {"$ref": "#/$defs/node"}},
             "$defs": {"node": {"type": "object",
               "allOf": [{"properties": {"children": {"type": "array", "items": {"$ref": "#/$defs/node"}}}},
                         {"properties": {"children": {"items": {"$ref": "#/$defs/node"}}}}],
               "unevaluatedProperties": {"type": "object", "required": ["id"]}}}}
            """;

    /** A tree of conditions whose one branch describes the children, as the usage document recommends. */
    private static final String ONE_BRANCH = """
            {"$schema": "https://json-schema.org/draft/2020-12/schema", "type": "object",
             "properties": {"condition": {"$ref": "#/$defs/node"}},
             "$defs": {"node": {"type": "object",
               "properties": {"op": {"enum": ["and", "or", "field"]},
                              "of": {"type": "array", "items": {"$ref": "#/$defs/node"}}}}}}
            """;

    private static final ValidationResult BEYOND_THE_BUDGET = new ValidationResult.Invalid(List.of(new Violation("",
            "needs more than 131072 evaluations of a keyword of the schema on a value it was evaluated on before")));

    private final SchemaValidator validator = new SchemaValidator();

    /** A condition {@code levels} deep, {@code and} and {@code or} in turn, each with {@code width} conditions. */
    private static Map<String, @Nullable Object> conditions(int levels, int width) {
        Map<String, @Nullable Object> node = new LinkedHashMap<>();
        if (levels == 0) {
            node.put("op", "field");
            node.put("name", "amount");
            return node;
        }
        node.put("op", levels % 2 == 0 ? "and" : "or");
        List<Object> of = new ArrayList<>();
        for (int index = 0; index < width; index++) {
            of.add(conditions(levels - 1, width));
        }
        node.put("of", of);
        return node;
    }

    /** A chain of nodes {@code levels} deep, each with one child; every second node has no name. */
    private static Map<String, @Nullable Object> chain(int levels, AtomicInteger asked) {
        Map<String, @Nullable Object> node = new Counted(asked);
        if (levels % 2 == 0) {
            node.put("name", "a node");
        }
        if (levels > 1) {
            List<Object> children = new ArrayList<>();
            children.add(chain(levels - 1, asked));
            node.put("children", children);
        }
        return node;
    }

    private static Map<String, @Nullable Object> under(String key, Map<String, @Nullable Object> value) {
        Map<String, @Nullable Object> data = new LinkedHashMap<>();
        data.put(key, value);
        return data;
    }

    /** A mapping that counts how often it is asked for the mandatory field of its node. */
    private static final class Counted extends LinkedHashMap<String, @Nullable Object> {

        @Serial
        private static final long serialVersionUID = 1L;

        private final transient AtomicInteger asked;

        Counted(AtomicInteger asked) {
            this.asked = asked;
        }

        @Override
        public boolean equals(@Nullable Object other) {
            return super.equals(other);
        }

        @Override
        public int hashCode() {
            return super.hashCode();
        }

        @Override
        public boolean containsKey(Object key) {
            if ("name".equals(key)) {
                asked.incrementAndGet();
            }
            return super.containsKey(key);
        }
    }

    @ParameterizedTest(name = "GDR-FORMS-2: a condition nested {0} levels deep is beyond the evaluations of one check")
    @ValueSource(ints = {20, 40, 60})
    void deepConditionIsRefused(int levels) {
        var result = validator.validate(schema(CONDITIONS), under("condition", conditions(levels, 1)));

        assertEquals(BEYOND_THE_BUDGET, result, "the one finding names the limit, at the document");
    }

    @ParameterizedTest(name = "GDR-FORMS-2: a tree of two branches nested {0} levels deep is beyond the evaluations"
            + " of one check")
    @ValueSource(ints = {20, 40, 60})
    void deepTreeOfTwoBranchesIsRefused(int levels) {
        var result = validator.validate(schema(TWO_BRANCHES), under("tree", chain(levels, new AtomicInteger())));

        assertEquals(BEYOND_THE_BUDGET, result, "the one finding names the limit, at the document");
    }

    @Test
    @DisplayName("GDR-FORMS-2: a tree of conditions of ordinary depth stays valid")
    void ordinaryConditionsStayValid() {
        var conditions = schema(CONDITIONS);

        assertAll(
                () -> assertInstanceOf(ValidationResult.Valid.class,
                        validator.validate(conditions, under("condition", conditions(5, 3))),
                        "five levels of three conditions each"),
                () -> assertInstanceOf(ValidationResult.Valid.class,
                        validator.validate(conditions, under("condition", conditions(12, 1))),
                        "twelve levels of one condition each"),
                () -> assertInstanceOf(ValidationResult.Valid.class,
                        validator.validate(schema(TWO_BRANCHES), under("tree", chain(12, new AtomicInteger()))),
                        "twelve levels below two branches"));
    }

    @ParameterizedTest(name = "GDR-FORMS-2: required walks each schema once per value, {0} levels deep")
    @ValueSource(ints = {20, 60})
    void requiredWalksEachSchemaOncePerValue(int levels) {
        var asked = new AtomicInteger();
        var data = under("tree", chain(levels, asked));
        List<String> expected = new ArrayList<>();
        var pointer = new StringBuilder("/tree");
        for (int level = levels; level >= 1; level--) {
            if (level % 2 != 0) {
                expected.add(pointer + "/name");
            }
            pointer.append("/children/0");
        }

        var result = validator.required(schema(TWO_BRANCHES), data);

        assertAll(
                () -> assertEquals(new ValidationResult.MandatoryFieldsMissing(expected), result,
                        "the missing fields, in the order of the data"),
                () -> assertEquals(levels, asked.get(),
                        "each node is asked for its mandatory field once, whatever the branches that lead to it"));
    }

    @Test
    @DisplayName("GDR-FORMS-2: the evaluations that decide what a schema leaves unevaluated take the budget of the"
            + " check of required")
    void unevaluatedPropertiesTakeTheBudget() {
        var result = validator.required(schema(TWO_BRANCHES_UNEVALUATED),
                under("tree", chain(24, new AtomicInteger())));

        assertEquals(BEYOND_THE_BUDGET, result, "the one finding names the limit, at the document");
    }

    @Test
    @DisplayName("GDR-FORMS-2: a long list under a plain schema stays valid, since no keyword looks at a value twice")
    void longListStaysValid() {
        var plain = schema("""
                {"$schema": "https://json-schema.org/draft/2020-12/schema", "type": "object",
                 "properties": {"rows": {"type": "array", "items": {"type": "object", "required": ["id"],
                   "properties": {"id": {"type": "integer", "minimum": 0}, "label": {"type": "string"}}}}}}
                """);
        List<Object> rows = new ArrayList<>();
        // 60,000 rows take 300,004 evaluations, each the first of its keyword on its value
        for (int index = 0; index < 60_000; index++) {
            Map<String, @Nullable Object> row = new LinkedHashMap<>();
            row.put("id", index);
            row.put("label", "row");
            rows.add(row);
        }
        Map<String, @Nullable Object> data = new LinkedHashMap<>();
        data.put("rows", rows);

        assertInstanceOf(ValidationResult.Valid.class, validator.validate(plain, data));
    }

    @Test
    @DisplayName("GDR-FORMS-2: six levels of three conditions each are beyond the evaluations under two branches")
    void wideTreeOfSixLevelsIsRefused() {
        var result = validator.validate(schema(CONDITIONS), under("condition", conditions(6, 3)));

        assertEquals(BEYOND_THE_BUDGET, result, "the one finding names the limit, at the document");
    }

    @Test
    @DisplayName("GDR-FORMS-2: a schema whose one branch describes the children stays valid at any depth")
    void oneBranchStaysValid() {
        var oneBranch = schema(ONE_BRANCH);

        assertAll(
                () -> assertInstanceOf(ValidationResult.Valid.class,
                        validator.validate(oneBranch, under("condition", conditions(60, 1))), "sixty levels"),
                () -> assertInstanceOf(ValidationResult.Valid.class,
                        validator.validate(oneBranch, under("condition", conditions(6, 3))),
                        "six levels of three conditions each"));
    }

    @Test
    @DisplayName("GDR-FORMS-2: required applies each of many branches to each of many rows once, which is no"
            + " evaluation made again")
    void requiredOfManyBranchesStaysValid() {
        var branches = new StringBuilder();
        for (int branch = 0; branch < 1_000; branch++) {
            branches.append(branch == 0 ? "" : ", ").append("{\"required\": [\"id\"], \"title\": \"").append(branch)
                    .append("\"}");
        }
        var manyBranches = schema("""
                {"$schema": "https://json-schema.org/draft/2020-12/schema", "type": "object",
                 "properties": {"rows": {"type": "array", "items": {"type": "object", "allOf": [%s]}}}}
                """.formatted(branches));
        List<Object> rows = new ArrayList<>();
        // 1,000 rows under 1,000 branches are a million schemas applied, each to its row once
        for (int index = 0; index < 1_000; index++) {
            Map<String, @Nullable Object> row = new LinkedHashMap<>();
            row.put("id", index);
            rows.add(row);
        }
        Map<String, @Nullable Object> data = new LinkedHashMap<>();
        data.put("rows", rows);

        assertInstanceOf(ValidationResult.Valid.class, validator.required(manyBranches, data));
    }

    @Test
    @DisplayName("GDR-FORMS-2: required counts a schema it applies to a row held at a further place of data built in"
            + " memory")
    void requiredOfSharedRowsTakesTheBudget() {
        var branches = new StringBuilder();
        for (int branch = 0; branch < 1_000; branch++) {
            branches.append(branch == 0 ? "" : ", ").append("{\"required\": [\"id\"], \"title\": \"").append(branch)
                    .append("\"}");
        }
        var manyBranches = schema("""
                {"$schema": "https://json-schema.org/draft/2020-12/schema", "type": "object",
                 "properties": {"rows": {"type": "array", "items": {"type": "object", "allOf": [%s]}}}}
                """.formatted(branches));
        Map<String, @Nullable Object> row = new LinkedHashMap<>();
        row.put("id", 1);
        List<Object> rows = new ArrayList<>();
        // the one row at 200 places: 199 of them apply each of the 1,001 schemas of a row again
        for (int index = 0; index < 200; index++) {
            rows.add(row);
        }
        Map<String, @Nullable Object> data = new LinkedHashMap<>();
        data.put("rows", rows);

        assertAll(
                () -> assertEquals(BEYOND_THE_BUDGET, validator.required(manyBranches, data),
                        "the one finding names the limit, at the document"),
                () -> assertInstanceOf(ValidationResult.Valid.class,
                        validator.required(manyBranches, Map.of("rows", rows.subList(0, 100))),
                        "a hundred places are within it"));
    }
}
