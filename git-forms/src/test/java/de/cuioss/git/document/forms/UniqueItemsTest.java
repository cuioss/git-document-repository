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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.net.URI;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;


import dev.harrel.jsonschema.ValidatorFactory;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The keyword {@code uniqueItems} (GDR-FORMS-2): two items are duplicates when they are equal values of the JSON data
 * model, whatever the written form of a number and the order of the keys of an object. Every answer is the one the
 * evaluator of {@code dev.harrel:json-schema} 1.9.1 gives for the same list.
 * <p>
 * The schema, the lists and the finding are the contract and kept as literals.
 */
@DisplayName("uniqueItems (GDR-FORMS-2)")
class UniqueItemsTest {

    private static final String UNIQUE = """
            {"$schema": "https://json-schema.org/draft/2020-12/schema", "type": "object",
             "properties": {"list": {"type": "array", "uniqueItems": true},
                            "any": {"type": "array", "uniqueItems": false}}}
            """;

    private static final ValidationResult DUPLICATES = new ValidationResult.Invalid(
            List.of(new Violation("/list", "must not contain duplicate items")));

    private final SchemaValidator validator = new SchemaValidator();

    private static Map<String, @Nullable Object> ordered(Object... keysAndValues) {
        Map<String, @Nullable Object> map = new LinkedHashMap<>();
        for (int index = 0; index < keysAndValues.length; index += 2) {
            map.put((String) keysAndValues[index], keysAndValues[index + 1]);
        }
        return map;
    }

    private static List<@Nullable Object> list(@Nullable Object... items) {
        return new ArrayList<>(Arrays.asList(items));
    }

    static Stream<Arguments> duplicates() {
        return Stream.of(
                Arguments.of("two equal texts", list("a", "b", "a")),
                Arguments.of("an integer and the same number with a fraction part", list(1L, new BigDecimal("1.0"))),
                Arguments.of("a number in two written forms", list(new BigDecimal("1e1"), 10L)),
                Arguments.of("an integer of two types", list(7, new BigInteger("7"))),
                Arguments.of("objects with another key order", list(ordered("a", 1L, "b", 2L), ordered("b", 2L, "a", 1L))),
                Arguments.of("nested objects with another key order",
                        list(ordered("p", ordered("a", 1L, "b", list(1L, 2L))),
                                ordered("p", ordered("b", list(new BigDecimal("1.0"), 2L), "a", 1L)))),
                Arguments.of("two equal lists", list(list(1L, "a"), list(1L, "a"))),
                Arguments.of("null twice", list(null, "a", null)),
                Arguments.of("a boolean twice", list(true, false, true)),
                Arguments.of("two empty objects", list(Map.of(), Map.of())));
    }

    static Stream<Arguments> distinct() {
        return Stream.of(
                Arguments.of("an empty list", list()),
                Arguments.of("a number and its text", list(1L, "1")),
                Arguments.of("a number and a boolean", list(1L, true, 0L, false)),
                Arguments.of("null and an empty text", list(null, "")),
                Arguments.of("lists in another order", list(list(1L, 2L), list(2L, 1L))),
                Arguments.of("objects with another value", list(ordered("a", 1L), ordered("a", 2L))),
                Arguments.of("an object with a further key", list(ordered("a", 1L), ordered("a", 1L, "b", null))),
                Arguments.of("an empty object and an empty list", list(Map.of(), List.of())),
                Arguments.of("numbers that differ in a late digit",
                        list(new BigDecimal("1.0000000000000000001"), new BigDecimal("1.0000000000000000002"))));
    }

    /** The answer of the evaluator of the library for a list, through a validator without the evaluators of the module. */
    private static boolean libraryAccepts(List<@Nullable Object> items) {
        var library = new ValidatorFactory().withJsonNodeFactory(DataNode.FACTORY).createValidator();
        URI uri = library.registerSchema(DataNode.root(Map.of("uniqueItems", true)));
        return library.validate(uri, DataNode.root(items)).isValid();
    }

    @ParameterizedTest(name = "GDR-FORMS-2: uniqueItems finds {0}")
    @MethodSource("duplicates")
    void findsDuplicates(String what, List<@Nullable Object> items) {
        var result = validator.validate(schema(UNIQUE), Map.of("list", items));

        assertAll(what,
                () -> assertEquals(DUPLICATES, result, "refused at the list, naming no item"),
                () -> assertFalse(libraryAccepts(items), "as the evaluator of the library answers"));
    }

    @ParameterizedTest(name = "GDR-FORMS-2: uniqueItems accepts {0}")
    @MethodSource("distinct")
    void acceptsDistinctItems(String what, List<@Nullable Object> items) {
        var result = validator.validate(schema(UNIQUE), Map.of("list", items));

        assertAll(what,
                () -> assertInstanceOf(ValidationResult.Valid.class, result, "accepted"),
                () -> assertTrue(libraryAccepts(items), "as the evaluator of the library answers"));
    }

    @Test
    @DisplayName("GDR-FORMS-2: uniqueItems false asks for nothing, and a value that is no list is not its business")
    void offAndNoList() {
        var schema = schema(UNIQUE);

        assertAll(
                () -> assertInstanceOf(ValidationResult.Valid.class,
                        validator.validate(schema, Map.of("any", list("a", "a"))), "duplicates are allowed"),
                () -> assertEquals(new ValidationResult.Invalid(List.of(new Violation("/list", "must be of type array"))),
                        validator.validate(schema, Map.of("list", "a")), "only the type is refused"));
    }

    @Test
    @DisplayName("GDR-FORMS-2: a list that holds one list in many places takes the evaluations of the check")
    void sharedContainersTakeTheBudget() {
        Object shared = "x";
        for (int level = 0; level < 30; level++) {
            shared = List.of(shared, shared);
        }

        var result = validator.validate(schema(UNIQUE), Map.of("list", List.of(shared)));

        assertEquals(new ValidationResult.Invalid(List.of(new Violation("",
                "needs more than 131072 evaluations of a keyword of the schema on a value it was evaluated on before"))), result, "the one finding names the limit, at the document");
    }

    @Test
    @DisplayName("GDR-FORMS-2: equal lists and objects built apart are duplicates, as one held twice is")
    void equalContainersBuiltApart() {
        List<Object> held = List.of(Map.of("a", List.of(1, "b")));

        assertAll(
                () -> assertEquals(DUPLICATES, validator.validate(schema(UNIQUE), Map.of("list",
                                List.of(List.of(Map.of("a", List.of(1, "b"))), List.of(Map.of("a", List.of(1, "b")))))),
                        "built apart"),
                () -> assertEquals(DUPLICATES, validator.validate(schema(UNIQUE), Map.of("list", List.of(held, held))),
                        "one list held twice"));
    }

    @Test
    @DisplayName("GDR-FORMS-2: a long text held in many places makes no long key")
    void sharedLongText() {
        // 32,768 places of a text of 131,072 characters: written out, one key would be 2^32 characters
        Object shared = "x".repeat(1 << 17);
        for (int level = 0; level < 15; level++) {
            shared = List.of(shared, shared);
        }
        Object held = shared;

        assertAll(
                () -> assertInstanceOf(ValidationResult.Valid.class,
                        validator.validate(schema(UNIQUE), Map.of("list", List.of(held, "y"))), "distinct"),
                () -> assertEquals(DUPLICATES, validator.validate(schema(UNIQUE), Map.of("list",
                        List.of("x".repeat(1 << 17), "y", "x".repeat(1 << 17)))), "equal texts built apart"));
    }

    @Test
    @DisplayName("GDR-FORMS-2: an object held in many places is walked without a copy of its key for each place")
    void sharedObjectWithALongKey() {
        // 32,768 places of an object whose key of 131,072 slashes is twice as long as a reference token: a copy of
        // the token for each place would be 8 GiB
        Object shared = Map.of("/".repeat(1 << 17), 1);
        for (int level = 0; level < 15; level++) {
            shared = List.of(shared, shared);
        }

        assertInstanceOf(ValidationResult.Valid.class,
                validator.validate(schema(UNIQUE), Map.of("list", List.of(shared, "y"))), "distinct");
    }
}
