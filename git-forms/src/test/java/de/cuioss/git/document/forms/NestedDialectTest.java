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
import static de.cuioss.git.document.forms.SchemaValidatorTest.PATH;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;


import de.cuioss.git.document.store.StoreOutcome;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The dialect of a schema file (GDR-FORMS-2): {@code $schema} is absent or names Draft 2020-12 at every schema object
 * of the file, by the rule of the root. A schema below {@code $defs} that names an older dialect would be evaluated by
 * the rules of that dialect, which ignores the keywords beside a {@code $ref}, while the checks of the library read it
 * as Draft 2020-12. A property named {@code $schema} and a literal value are no such keyword.
 * <p>
 * The schema texts and the reason are the contract and kept as literals.
 */
@DisplayName("The dialect of every schema object of a file (GDR-FORMS-2)")
class NestedDialectTest {

    private static final String DRAFT_7 = "http://json-schema.org/draft-07/schema#";

    private static final String REASON = PATH + ": $schema: not the dialect Draft 2020-12";

    /** A schema that bundles a second one below {@code $defs}, with the given keywords at its start. */
    private static String bundling(String keywords) {
        return """
                {"$schema": "https://json-schema.org/draft/2020-12/schema", "type": "object",
                 "properties": {"contact": {"$ref": "#/$defs/contact"}},
                 "$defs": {"contact": {%s "type": "object",
                   "properties": {"code": {"type": "string", "maxLength": 3}}}}}
                """.formatted(keywords);
    }

    static Stream<Arguments> refused() {
        return Stream.of(
                Arguments.of("Draft 7 in an object under an unknown keyword that encloses a referenced schema", """
                        {"type": "object",
                         "properties": {"code": {"$ref": "lib#/definitions/a"}},
                         "x-lib": {"$id": "lib", "$schema": "http://json-schema.org/draft-07/schema#",
                                   "definitions": {"a": {"type": "string", "maxLength": 3}}}}
                        """),
                Arguments.of("Draft 7 in a schema with an $id",
                        bundling("\"$schema\": \"" + DRAFT_7 + "\", \"$id\": \"https://example.invalid/contact\",")),
                Arguments.of("Draft 7 in a schema without an $id", bundling("\"$schema\": \"" + DRAFT_7 + "\",")),
                Arguments.of("Draft 2019-09 in a schema with an $id",
                        bundling("\"$schema\": \"https://json-schema.org/draft/2019-09/schema\","
                                + " \"$id\": \"https://example.invalid/contact\",")),
                Arguments.of("a value that is no text", bundling("\"$schema\": 7,")),
                Arguments.of("Draft 7 in a schema below properties", """
                        {"type": "object",
                         "properties": {"contact": {"$schema": "http://json-schema.org/draft-07/schema#",
                                                    "type": "object"}}}
                        """),
                Arguments.of("Draft 7 in a schema of a list of schemas", """
                        {"type": "object",
                         "allOf": [{"$schema": "http://json-schema.org/draft-07/schema#", "type": "object"}]}
                        """));
    }

    static Stream<Arguments> accepted() {
        return Stream.of(
                Arguments.of("the dialect itself in a nested schema with an $id",
                        bundling("\"$schema\": \"https://json-schema.org/draft/2020-12/schema\","
                                + " \"$id\": \"https://example.invalid/contact\",")),
                Arguments.of("a property named $schema", """
                        {"type": "object",
                         "properties": {"$schema": {"type": "string"}, "$id": {"type": "string"}}}
                        """),
                Arguments.of("a literal value that holds the key", """
                        {"type": "object",
                         "properties": {"origin": {"const": {"$schema": "http://json-schema.org/draft-07/schema#"}},
                                        "kind": {"enum": [{"$schema": "http://json-schema.org/draft-07/schema#"}]},
                                        "start": {"type": "object",
                                                  "default": {"$schema": "http://json-schema.org/draft-07/schema#"}}}}
                        """));
    }

    @ParameterizedTest(name = "GDR-FORMS-2: a nested schema is refused for {0}")
    @MethodSource("refused")
    void nestedSchemaOfAnotherDialect(String what, String schema) {
        var parsed = FormSchema.parse(PATH, bytes(schema));

        assertAll(what,
                () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.MALFORMED), parsed.outcome(), "refused"),
                () -> assertEquals(REASON, parsed.detail(), "the reason of the root, which quotes nothing of the schema"));
    }

    @ParameterizedTest(name = "GDR-FORMS-2: a schema loads with {0}")
    @MethodSource("accepted")
    void noKeyword(String what, String schema) {
        var parsed = FormSchema.parse(PATH, bytes(schema));

        assertTrue(parsed.isOk(), () -> what + ": " + parsed.detail());
    }

    @Test
    @DisplayName("GDR-FORMS-2: a property named $schema is data, checked by its declared type")
    void propertyNamedAsTheKeywordIsValidated() {
        var parsed = Objects.requireNonNull(FormSchema.parse(PATH,
                bytes("{\"type\": \"object\", \"properties\": {\"$schema\": {\"type\": \"string\"}}}")).value());

        var result = new SchemaValidator().validate(parsed, Map.of("$schema", 7));

        assertEquals(new ValidationResult.Invalid(List.of(new Violation("/$schema", "must be of type string"))), result,
                "the type of the property is checked");
    }
}
