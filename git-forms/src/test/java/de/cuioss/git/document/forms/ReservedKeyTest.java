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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;


import de.cuioss.git.document.store.StoreOutcome;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The reserved key {@code gdr} (GDR-FORMS-3): a schema that declares it, for the document or for a split part, is
 * refused at load; the validation leaves the block out, also under a schema that closes its properties; and the block
 * is read and written without changing the mapping it is read from.
 * <p>
 * The key, its members and the text of the refusal are the contract and kept as literals.
 */
@DisplayName("The reserved key gdr (GDR-FORMS-3)")
class ReservedKeyTest {

    private static final String PATH = "schemas/item.schema.json";

    private static final String RESERVED = PATH
            + ": gdr: a reserved name, no property of the document or of a split part";

    @Nested
    @DisplayName("Schema")
    class Schema {

        static Stream<Arguments> declaring() {
            return Stream.of(
                    Arguments.of("a property of the document",
                            """
                                    { "properties": { "gdr": { "type": "object" } } }"""),
                    Arguments.of("a required name of the document",
                            """
                                    { "properties": { "title": { "type": "string" } }, "required": ["title", "gdr"] }"""),
                    Arguments.of("a property of a split part",
                            """
                                    { "properties": { "details": { "type": "object", "gdr-split": true,
                                        "properties": { "gdr": { "type": "string" } } } } }"""),
                    Arguments.of("a required name of a split part",
                            """
                                    { "properties": { "details": { "type": "object", "gdr-split": true,
                                        "required": ["gdr"] } } }"""),
                    Arguments.of("a property of the document behind a reference",
                            """
                                    { "$ref": "#/$defs/base",
                                      "$defs": { "base": { "properties": { "gdr": { "type": "string" } } } } }"""),
                    Arguments.of("a property of the document inside allOf",
                            """
                                    { "allOf": [ { "properties": { "title": { "type": "string" } } },
                                                 { "properties": { "gdr": { "type": "string" } } } ] }"""),
                    Arguments.of("a property of the document inside anyOf",
                            """
                                    { "anyOf": [ { "properties": { "gdr": { "type": "string" } } } ] }"""),
                    Arguments.of("a property of the document inside oneOf",
                            """
                                    { "oneOf": [ { "properties": { "title": { "type": "string" } } },
                                                 { "properties": { "gdr": { "type": "string" } } } ] }"""),
                    Arguments.of("a property of the document inside not",
                            """
                                    { "not": { "properties": { "gdr": { "type": "string" } } } }"""),
                    Arguments.of("a property of the document inside a conditional branch",
                            """
                                    { "if": { "properties": { "title": { "const": "First" } } },
                                      "then": { "properties": { "title": { "type": "string" } } },
                                      "else": { "properties": { "gdr": { "type": "string" } } } }"""),
                    Arguments.of("a property of the document inside dependentSchemas",
                            """
                                    { "dependentSchemas": {
                                        "title": { "properties": { "gdr": { "type": "string" } } } } }"""),
                    Arguments.of("a property of a split part inside anyOf",
                            """
                                    { "properties": { "details": { "type": "object", "gdr-split": true,
                                        "anyOf": [ { "properties": { "gdr": { "type": "string" } } } ] } } }"""),
                    Arguments.of("a property of a split part behind a reference",
                            """
                                    { "properties": { "details": { "type": "object", "gdr-split": true,
                                                                   "$ref": "#/$defs/part" } },
                                      "$defs": { "part": { "type": "object",
                                          "properties": { "gdr": { "type": "string" } } } } }"""));
        }

        @ParameterizedTest(name = "GDR-FORMS-3: gdr as {0} is MALFORMED at load")
        @MethodSource("declaring")
        void refusedAtLoad(String description, String schema) {
            var result = FormSchema.parse(PATH, schema.getBytes(StandardCharsets.UTF_8));

            assertAll(
                    () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.MALFORMED), result.outcome(), description),
                    () -> assertEquals(RESERVED, result.detail(), "the detail names the file and the rule"));
        }

        @Test
        @DisplayName("GDR-FORMS-3: gdr below a property that is not split, and a field named state, are the schema's own")
        void notReservedElsewhere() {
            var result = FormSchema.parse(PATH, """
                    { "properties": { "state": { "type": "string" }, "completion": { "type": "string" },
                                      "address": { "type": "object",
                                                   "properties": { "gdr": { "type": "string" } } } } }
                    """.getBytes(StandardCharsets.UTF_8));

            assertTrue(result.isOk(), () -> "the schema is read: " + result.detail());
        }
    }

    @Nested
    @DisplayName("Validation")
    class Validation {

        private static final String CLOSED = """
                { "$schema": "https://json-schema.org/draft/2020-12/schema", "type": "object",
                  "additionalProperties": false, "required": ["title"],
                  "properties": { "title": { "type": "string" },
                                  "details": { "type": "object", "gdr-split": true, "additionalProperties": false,
                                               "required": ["reason"],
                                               "properties": { "reason": { "type": "string" } } } } }
                """;

        private final SchemaValidator validator = new SchemaValidator();

        private static Map<String, @Nullable Object> data(@Nullable Object title) {
            Map<String, @Nullable Object> details = new LinkedHashMap<>();
            details.put("reason", "late");
            details.put("gdr", Map.of("completion", Map.of("at", "2026-12-01T09:00:00Z", "by", "p-1")));
            Map<String, @Nullable Object> data = new LinkedHashMap<>();
            if (title != null) {
                data.put("title", title);
            }
            data.put("details", details);
            data.put("gdr", Map.of("state", "review", "files", Map.of()));
            return data;
        }

        @Test
        @DisplayName("GDR-FORMS-3: a schema that closes its properties does not refuse the block of the document or of a part")
        void closedSchemaAcceptsTheBlock() {
            var schema = SchemaValidatorTest.schema(CLOSED);
            var data = data("First");
            var before = new LinkedHashMap<>(data);

            assertAll(
                    () -> assertEquals(new ValidationResult.Valid(), validator.validate(schema, data),
                            "the block is no property of the document or of the part"),
                    () -> assertEquals(new ValidationResult.Valid(), validator.required(schema, data),
                            "nor a mandatory field"),
                    () -> assertEquals(before, data, "the data keeps its block"));
        }

        @Test
        @DisplayName("GDR-FORMS-3: a value outside the data model below the block is refused as anywhere else")
        void dataModelHoldsBelowTheBlock() {
            var schema = SchemaValidatorTest.schema("{}");
            Map<String, Object> data = Map.of("title", "First", "gdr", Map.of("state", new StringBuilder("review")));

            assertAll(
                    () -> assertThrows(IllegalArgumentException.class, () -> validator.validate(schema, data),
                            "the validator does not see the block, the data model still holds for it"),
                    () -> assertThrows(IllegalArgumentException.class, () -> validator.required(schema, data),
                            "as for the mandatory fields"));
        }

        @Test
        @DisplayName("GDR-FORMS-3: the fields beside the block are validated as without it")
        void fieldsBesideTheBlock() {
            var schema = SchemaValidatorTest.schema(CLOSED);
            Map<String, @Nullable Object> undeclared = data("First");
            undeclared.put("extra", 1);

            assertAll(
                    () -> assertEquals(List.of("/title"), violations(validator.validate(schema, data(7))),
                            "a value of the wrong type"),
                    () -> assertEquals(new ValidationResult.MandatoryFieldsMissing(List.of("/title")),
                            validator.required(schema, data(null)), "a missing mandatory field"),
                    () -> assertFalse(violations(validator.validate(schema, undeclared)).isEmpty(),
                            "another undeclared key is still refused"));
        }

        private static List<String> violations(ValidationResult result) {
            return result instanceof ValidationResult.Invalid invalid
                    ? invalid.violations().stream().map(Violation::pointer).toList()
                    : List.of();
        }
    }

    @Nested
    @DisplayName("Block")
    class Block {

        @Test
        @DisplayName("GDR-FORMS-3: the state is gdr.state, the initial state without it, none for a block of another form")
        void state() {
            Map<String, @Nullable Object> nullBlock = new LinkedHashMap<>();
            nullBlock.put("gdr", null);

            assertAll(
                    () -> assertEquals(Optional.of("review"), Reserved.state(Map.of("gdr", Map.of("state", "review")),
                            "draft"), "the stored state"),
                    () -> assertEquals(Optional.of("draft"), Reserved.state(Map.of("state", "review"), "draft"),
                            "a field named state is not the state"),
                    () -> assertEquals(Optional.of("draft"), Reserved.state(Map.of("gdr", Map.of("files", Map.of())),
                            "draft"), "a block without state"),
                    () -> assertEquals(Optional.empty(), Reserved.state(Map.of("gdr", Map.of("state", 3)), "draft"),
                            "a state that is no text"),
                    () -> assertEquals(Optional.empty(), Reserved.state(Map.of("gdr", "review"), "draft"),
                            "a block that is no mapping"),
                    () -> assertEquals(Optional.empty(), Reserved.state(nullBlock, "draft"), "a block of null"));
        }

        @Test
        @DisplayName("GDR-FORMS-3: a member is put and removed in a copy of the block; the last one removed leaves no key")
        void putAndRemove() {
            Map<String, Object> held = Map.of("state", "draft");
            Map<String, @Nullable Object> data = new LinkedHashMap<>();
            data.put("title", "First");
            data.put("gdr", held);

            Reserved.put(data, "files", Map.of("A", "entry"));
            var withFiles = new LinkedHashMap<>(data);
            Reserved.remove(data, "files");
            var withoutFiles = new LinkedHashMap<>(data);
            Reserved.remove(data, "files");
            Reserved.remove(data, "state");

            assertAll(
                    () -> assertEquals(Map.of("title", "First", "gdr", Map.of("state", "draft", "files",
                            Map.of("A", "entry"))), withFiles, "the member put beside the others"),
                    () -> assertEquals(Map.of("state", "draft"), held, "the block read from is not written"),
                    () -> assertEquals(Map.of("title", "First", "gdr", Map.of("state", "draft")), withoutFiles,
                            "the member removed"),
                    () -> assertEquals(Map.of("title", "First"), data, "no empty block left"));
        }

        @Test
        @DisplayName("GDR-FORMS-3: the members are read from a mapping only, as copies")
        void reads() {
            var data = Map.of("gdr", Map.of("state", "draft", "files", Map.of("A", "entry")));
            var files = Reserved.files(data);
            files.put("B", "added");

            assertAll(
                    () -> assertTrue(Reserved.has(data, "files"), "a member of the block"),
                    () -> assertFalse(Reserved.has(data, "completion"), "no such member"),
                    () -> assertFalse(Reserved.has(Map.of("gdr", "text"), "state"), "a block that is no mapping"),
                    () -> assertEquals("draft", Reserved.get(data, "state"), "a member"),
                    () -> assertNull(Reserved.get(Map.of("files", "x"), "files"), "outside the block"),
                    () -> assertEquals(Map.of("A", "entry"), Reserved.get(data, "files"), "the copy was written, not the data"),
                    () -> assertEquals(Map.of(), Reserved.files(Map.of("gdr", Map.of("files", "text"))),
                            "files that are no mapping"),
                    () -> assertEquals(Map.of(), Reserved.block(Map.of("title", "x")), "no block"));
        }

        @Test
        @DisplayName("GDR-FORMS-3: the data without the block equal the data when they hold none")
        void without() {
            Map<String, Object> plain = Map.of("title", "First", "details", Map.of("reason", "late"));
            Map<String, Object> marked = Map.of("title", "First", "gdr", Map.of("state", "draft"),
                    "details", Map.of("reason", "late", "gdr", Map.of("completion", "x")),
                    "address", Map.of("gdr", "kept"));

            assertAll(
                    () -> assertEquals(plain, Reserved.without(plain, List.of("details")), "nothing to leave out"),
                    () -> assertEquals(Map.of("title", "First", "details", Map.of("reason", "late"),
                                    "address", Map.of("gdr", "kept")), Reserved.without(marked, List.of("details")),
                            "the block of the document and of the split part, not a key of another mapping"));
        }
    }
}
