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

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;


import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The one condition language of {@code git-forms} (GDR-FORMS-6): the four forms, their evaluation on data of the data
 * model (a missing field and a value of another type do not hold, numbers compare by value whatever their notation, a
 * pointer reaches into a split part), and every refusal of the reader as a result naming the key path and the rule,
 * never a value: each bound (depth, nodes, pointer length), an empty list and an unknown key.
 * <p>
 * The pointers, values and bounds are literals, being the contract.
 */
@DisplayName("Condition (GDR-FORMS-6)")
class ConditionTest {

    private static final String PATH = "deadlines[0].when";

    /** The data of a document joined with its split part {@code triage}. */
    private static Map<String, @Nullable Object> data() {
        Map<String, @Nullable Object> triage = new LinkedHashMap<>();
        triage.put("relevant", true);
        triage.put("severity", "high");
        triage.put("score", 10L);
        triage.put("missing", null);
        Map<String, @Nullable Object> data = new LinkedHashMap<>();
        data.put("title", "A title");
        data.put("state", "review");
        data.put("triage", triage);
        data.put("tags", List.of("a", "b"));
        data.put("a/b", "slash");
        data.put("c~d", "tilde");
        return data;
    }

    private static FormsResult<Condition> read(@Nullable Object value) {
        return ConditionReader.read(value, PATH);
    }

    private static Condition condition(@Nullable Object value) {
        var result = read(value);
        assertTrue(result.isOk(), () -> "the condition is read: " + result.detail());
        return Objects.requireNonNull(result.value());
    }

    private static Map<String, Object> field(String pointer, Object equals) {
        Map<String, Object> condition = new LinkedHashMap<>();
        condition.put("field", pointer);
        condition.put("equals", equals);
        return condition;
    }

    @Nested
    @DisplayName("evaluation")
    class Evaluation {

        @Test
        @DisplayName("GDR-FORMS-6: equals compares a string, a boolean and a number, and a pointer reaches into a part")
        void equalsForms() {
            assertAll(
                    () -> assertTrue(new Condition.Equals("/title", "A title").holds(data()), "a string"),
                    () -> assertTrue(new Condition.Equals("/triage/relevant", true).holds(data()),
                            "a boolean in the split part"),
                    () -> assertTrue(new Condition.Equals("/triage/score", 10L).holds(data()), "a number"),
                    () -> assertFalse(new Condition.Equals("/triage/relevant", false).holds(data()),
                            "another boolean"),
                    () -> assertFalse(new Condition.Equals("/title", "another").holds(data()), "another string"));
        }

        @Test
        @DisplayName("GDR-FORMS-6: numbers compare by value whatever their notation")
        void numbersByValue() {
            assertAll(
                    () -> assertTrue(new Condition.Equals("/triage/score", new BigDecimal("1e1")).holds(data()), "1e1"),
                    () -> assertTrue(new Condition.Equals("/triage/score", new BigDecimal("10.0")).holds(data()),
                            "10.0"),
                    () -> assertTrue(new Condition.Equals("/triage/score", 10).holds(data()), "an Integer"),
                    () -> assertTrue(new Condition.Equals("/triage/score", BigInteger.TEN).holds(data()),
                            "a BigInteger"),
                    () -> assertFalse(new Condition.Equals("/triage/score", new BigDecimal("10.5")).holds(data()),
                            "another value"));
        }

        @Test
        @DisplayName("GDR-FORMS-6: a missing field, a null value and a value of another type do not hold, no exception")
        void missingAndMismatched() {
            Map<String, @Nullable Object> outsideTheModel = new LinkedHashMap<>();
            outsideTheModel.put("score", 10.0d);
            assertAll(
                    () -> assertFalse(new Condition.Equals("/nothing", "x").holds(data()), "a missing field"),
                    () -> assertFalse(new Condition.Equals("/triage/nothing/deeper", "x").holds(data()),
                            "below a missing field"),
                    () -> assertFalse(new Condition.Equals("/title/deeper", "x").holds(data()), "below a scalar"),
                    () -> assertFalse(new Condition.Equals("/triage/missing", "x").holds(data()), "a null value"),
                    () -> assertFalse(new Condition.Equals("/triage/score", "10").holds(data()),
                            "a number against a string"),
                    () -> assertFalse(new Condition.Equals("/triage/relevant", "true").holds(data()),
                            "a boolean against a string"),
                    () -> assertFalse(new Condition.Equals("/triage", "x").holds(data()), "a mapping"),
                    () -> assertFalse(new Condition.Equals("/tags", "a").holds(data()), "a list"),
                    () -> assertFalse(new Condition.Equals("/score", 10L).holds(outsideTheModel),
                            "a value outside the data model"));
        }

        @Test
        @DisplayName("GDR-FORMS-6: an array index selects only in canonical form, escaped tokens are decoded")
        void pointerTokens() {
            assertAll(
                    () -> assertTrue(new Condition.Equals("/tags/1", "b").holds(data()), "a canonical index"),
                    () -> assertFalse(new Condition.Equals("/tags/01", "b").holds(data()), "a leading zero"),
                    () -> assertFalse(new Condition.Equals("/tags/2", "b").holds(data()), "beyond the list"),
                    () -> assertFalse(new Condition.Equals("/tags/-", "b").holds(data()), "no index"),
                    () -> assertFalse(new Condition.Equals("/tags/99999999999", "b").holds(data()),
                            "beyond the range of int"),
                    () -> assertTrue(new Condition.Equals("/a~1b", "slash").holds(data()), "~1 is a slash"),
                    () -> assertTrue(new Condition.Equals("/c~0d", "tilde").holds(data()), "~0 is a tilde"));
        }

        @Test
        @DisplayName("GDR-FORMS-6: in holds for one of its values, any for one condition, all for every one")
        void inAnyAll() {
            var relevant = new Condition.Equals("/triage/relevant", true);
            var low = new Condition.Equals("/triage/severity", "low");
            assertAll(
                    () -> assertTrue(new Condition.In("/triage/severity", List.of("low", "high")).holds(data()),
                            "in, one value equal"),
                    () -> assertFalse(new Condition.In("/triage/severity", List.of("low", 1L)).holds(data()),
                            "in, none equal"),
                    () -> assertTrue(new Condition.Any(List.of(low, relevant)).holds(data()), "any, one holds"),
                    () -> assertFalse(new Condition.Any(List.of(low, low)).holds(data()), "any, none holds"),
                    () -> assertTrue(new Condition.All(List.of(relevant, relevant)).holds(data()), "all hold"),
                    () -> assertFalse(new Condition.All(List.of(relevant, low)).holds(data()), "all, one fails"));
        }

        @Test
        @DisplayName("GDR-FORMS-6: the rendering of a condition names no value")
        void renderingNamesNoValue() {
            assertAll(
                    () -> assertFalse(new Condition.Equals("/title", "secret-value").toString().contains("secret"),
                            "equals"),
                    () -> assertFalse(new Condition.In("/title", List.of("secret-value")).toString().contains("secret"),
                            "in"));
        }
    }

    @Nested
    @DisplayName("reader")
    class Reader {

        @Test
        @DisplayName("GDR-FORMS-6: the reader reads every form")
        void everyForm() {
            Map<String, Object> in = new LinkedHashMap<>();
            in.put("field", "/triage/severity");
            in.put("in", List.of("high", true, 3L));

            assertAll(
                    () -> assertEquals(new Condition.Equals("/triage/relevant", true),
                            condition(field("/triage/relevant", true)), "equals"),
                    () -> assertEquals(new Condition.In("/triage/severity", List.of("high", true, 3L)), condition(in),
                            "in"),
                    () -> assertEquals(new Condition.Any(List.of(new Condition.Equals("/a", "x"))),
                            condition(Map.of("any", List.of(field("/a", "x")))), "any"),
                    () -> assertEquals(new Condition.All(List.of(new Condition.Equals("/a", "x"))),
                            condition(Map.of("all", List.of(field("/a", "x")))), "all"));
        }

        static Stream<Arguments> refused() {
            Map<String, Object> inEmpty = new LinkedHashMap<>();
            inEmpty.put("field", "/a");
            inEmpty.put("in", List.of());
            Map<String, Object> twoForms = new LinkedHashMap<>(field("/a", "x"));
            twoForms.put("in", List.of("x"));
            Map<String, Object> anyWithField = new LinkedHashMap<>();
            anyWithField.put("any", List.of(field("/a", "x")));
            anyWithField.put("field", "/a");
            Map<String, Object> unknownKey = new LinkedHashMap<>(field("/a", "x"));
            unknownKey.put("unless", "x");
            Map<String, Object> inNoList = new LinkedHashMap<>();
            inNoList.put("field", "/a");
            inNoList.put("in", "x");
            return Stream.of(
                    Arguments.of("x", PATH + ": not a mapping"),
                    Arguments.of(unknownKey, PATH + ": unknown key"),
                    Arguments.of(Map.of("field", "/a"), PATH + ": not exactly one of equals, in, any and all"),
                    Arguments.of(twoForms, PATH + ": not exactly one of equals, in, any and all"),
                    Arguments.of(Map.of("equals", "x"), PATH + ".field: missing key"),
                    Arguments.of(field("a", "x"), PATH + ".field: not a JSON Pointer"),
                    Arguments.of(field("/a~2", "x"), PATH + ".field: not a JSON Pointer"),
                    Arguments.of(field("/a~", "x"), PATH + ".field: not a JSON Pointer"),
                    Arguments.of(field("", "x"), PATH + ".field: not a JSON Pointer"),
                    Arguments.of(Map.of("field", 1L, "equals", "x"), PATH + ".field: not a string"),
                    Arguments.of(field("/a", List.of("x")), PATH + ".equals: not a scalar"),
                    Arguments.of(field("/a", Map.of("x", "y")), PATH + ".equals: not a scalar"),
                    Arguments.of(inEmpty, PATH + ".in: an empty list"),
                    Arguments.of(inNoList, PATH + ".in: not a list"),
                    Arguments.of(Map.of("any", List.of()), PATH + ".any: an empty list"),
                    Arguments.of(Map.of("all", List.of()), PATH + ".all: an empty list"),
                    Arguments.of(Map.of("any", "x"), PATH + ".any: not a list"),
                    Arguments.of(Map.of("all", List.of("x")), PATH + ".all[0]: not a mapping"),
                    Arguments.of(anyWithField, PATH + ".field: only with equals and in"));
        }

        @ParameterizedTest(name = "{1}")
        @MethodSource("refused")
        @DisplayName("GDR-FORMS-6: a malformed condition is refused as MALFORMED, naming the key path and the rule")
        void malformed(Object value, String detail) {
            assertEquals(FormsResult.passOn(StoreResult.of(StoreOutcome.MALFORMED, detail)), read(value),
                    "the key path and the rule, never a value");
        }

        @Test
        @DisplayName("GDR-FORMS-6: a literal of each number class of the data model is read, a Double is refused")
        void numberLiterals() {
            assertAll(
                    () -> assertEquals(new Condition.Equals("/a", 1L), condition(field("/a", 1L)), "a Long"),
                    () -> assertEquals(new Condition.Equals("/a", 1), condition(field("/a", 1)), "an Integer"),
                    () -> assertEquals(new Condition.Equals("/a", BigInteger.ONE), condition(field("/a",
                            BigInteger.ONE)), "a BigInteger"),
                    () -> assertEquals(new Condition.Equals("/a", new BigDecimal("1.5")), condition(field("/a",
                            new BigDecimal("1.5"))), "a BigDecimal"),
                    () -> assertEquals(FormsResult.passOn(StoreResult.of(StoreOutcome.MALFORMED,
                            PATH + ".equals: not a scalar")), read(field("/a", 1.5d)), "a Double, outside the model"));
        }

        @Test
        @DisplayName("GDR-FORMS-6: a null value of in is refused, never a NullPointerException")
        void nullValueOfIn() {
            Map<String, Object> in = new LinkedHashMap<>();
            in.put("field", "/a");
            in.put("in", Collections.singletonList(null));

            assertEquals(FormsResult.passOn(StoreResult.of(StoreOutcome.MALFORMED, PATH + ".in[0]: not a scalar")),
                    read(in), "not a scalar");
        }

        @Test
        @DisplayName("GDR-FORMS-6: a refusal names no configured value")
        void refusalNamesNoValue() {
            var result = read(field("secret-pointer", "x"));

            assertFalse(String.valueOf(result.detail()).contains("secret"), "the detail names no value");
        }
    }

    @Nested
    @DisplayName("bounds")
    class Bounds {

        /** A condition of {@code levels} nested {@code any} around one field condition. */
        private static Object nested(int levels) {
            Object condition = field("/a", "x");
            for (int level = 0; level < levels; level++) {
                condition = Map.of("any", List.of(condition));
            }
            return condition;
        }

        private static Map<String, Object> anyOf(int conditions) {
            List<Object> items = new ArrayList<>();
            for (int index = 0; index < conditions; index++) {
                items.add(field("/a", "x"));
            }
            return Map.of("any", items);
        }

        private static Map<String, Object> inOf(int values) {
            List<Object> items = new ArrayList<>();
            for (int index = 0; index < values; index++) {
                items.add((long) index);
            }
            Map<String, Object> in = new LinkedHashMap<>();
            in.put("field", "/a");
            in.put("in", items);
            return in;
        }

        @Test
        @DisplayName("GDR-FORMS-6: 16 levels of any and all are read, the 17th is refused as a result")
        void depth() {
            var refused = read(nested(17));
            var detail = String.valueOf(refused.detail());

            assertAll(
                    () -> assertEquals(16, condition(nested(16)).depth(), "16 levels read"),
                    () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.MALFORMED), refused.outcome(),
                            "17 levels refused"),
                    () -> assertTrue(detail.startsWith(PATH + ".any[0]."), "the key path of the innermost list"),
                    () -> assertTrue(detail.endsWith(".any: nested deeper than 16 levels of any and all"),
                            "the rule"));
        }

        @Test
        @DisplayName("GDR-FORMS-6: 256 nodes are read, the 257th is refused as a result, in values counting")
        void nodes() {
            assertAll(
                    () -> assertEquals(256, condition(anyOf(255)).nodes(), "an any of 255 conditions: 256 nodes"),
                    () -> assertEquals(FormsResult.passOn(StoreResult.of(StoreOutcome.MALFORMED,
                            PATH + ": more than 256 nodes")), read(anyOf(256)), "257 nodes"),
                    () -> assertEquals(256, condition(inOf(255)).nodes(), "an in of 255 values: 256 nodes"),
                    () -> assertEquals(FormsResult.passOn(StoreResult.of(StoreOutcome.MALFORMED,
                            PATH + ": more than 256 nodes")), read(inOf(256)), "an in of 256 values"));
        }

        @Test
        @DisplayName("GDR-FORMS-6: a pointer of 1024 characters is read, one of 1025 is refused as a result")
        void pointerLength() {
            var longest = "/" + "a".repeat(1023);
            var tooLong = "/" + "a".repeat(1024);

            assertAll(
                    () -> assertEquals(new Condition.Equals(longest, "x"), condition(field(longest, "x")), "1024"),
                    () -> assertEquals(FormsResult.passOn(StoreResult.of(StoreOutcome.MALFORMED,
                            PATH + ".field: longer than 1024 characters")), read(field(tooLong, "x")), "1025"));
        }

        @Test
        @DisplayName("GDR-FORMS-6: a condition built in memory beyond a bound is a programming error")
        void constructorsCheckTheBounds() {
            Condition sixteen = condition(nested(16));
            List<Condition> tooMany = new ArrayList<>();
            for (int index = 0; index < 256; index++) {
                tooMany.add(new Condition.Equals("/a", "x"));
            }
            List<Object> tooManyValues = new ArrayList<>();
            for (int index = 0; index < 256; index++) {
                tooManyValues.add("x");
            }
            List<Condition> tooDeep = List.of(sixteen);
            List<String> notScalar = List.of("x");

            assertAll(
                    () -> assertThrows(IllegalArgumentException.class, () -> new Condition.All(tooDeep),
                            "17 levels"),
                    () -> assertThrows(IllegalArgumentException.class, () -> new Condition.Any(tooMany), "257 nodes"),
                    () -> assertThrows(IllegalArgumentException.class, () -> new Condition.In("/a", tooManyValues),
                            "257 nodes of in"),
                    () -> assertThrows(IllegalArgumentException.class, () -> new Condition.Any(List.of()),
                            "an empty list"),
                    () -> assertThrows(IllegalArgumentException.class, () -> new Condition.Equals("a", "x"),
                            "no pointer"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new Condition.Equals("/a", notScalar), "no scalar"));
        }
    }
}
