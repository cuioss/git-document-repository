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
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Stream;


import de.cuioss.git.document.store.StoreOutcome;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The annotation keyword {@code gdr-personal} (GDR-FORMS-21): refused at parse with another value than a boolean and
 * where it marks no field; the locations a schema marks; the marked fields of data that hold a value, found from the
 * structure of the schema also for data the schema refuses, below {@code items}, behind a {@code $ref} and under every
 * keyword that applies a schema to a field; the pointers named for them; the name field with a mark; and a mark on a
 * field whose value the index holds, refused by {@link DocumentTransitions.Definition#of}.
 * <p>
 * The keyword, the schema texts, the pointers and the details are the contract and kept as literals.
 */
@DisplayName("Personal data marked in a schema (GDR-FORMS-21)")
class PersonalDataTest {

    private static final String PATH = "schemas/item.schema.json";

    private static final String MARK = "{ \"gdr-personal\": true }";

    private static FormSchema schema(String text) {
        var parsed = FormSchema.parse(PATH, bytes(text));
        assertTrue(parsed.isOk(), () -> "the schema is accepted: " + parsed.detail());
        return Objects.requireNonNull(parsed.value());
    }

    private static void assertMalformed(String detail, FormsResult<?> result) {
        assertAll(
                () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.MALFORMED), result.outcome(), "refused"),
                () -> assertEquals(detail, result.detail(), "the position and the rule, no value"));
    }

    static Stream<Arguments> refused() {
        String noField = "gdr-personal: only below not, propertyNames, contentSchema or additionalItems, where it"
                + " marks no field";
        return Stream.of(
                Arguments.of("a value that is no boolean",
                        "{ \"properties\": { \"name\": { \"gdr-personal\": \"secret\" } } }",
                        "gdr-personal: not a boolean"),
                Arguments.of("no boolean in a schema only a reference selects",
                        "{ \"$ref\": \"#/x\", \"x\": { \"gdr-personal\": 1 } }", "gdr-personal: not a boolean"),
                Arguments.of("a mark below not",
                        "{ \"properties\": { \"name\": { \"not\": { \"properties\": { \"a\": " + MARK + " } } } } }",
                        noField),
                Arguments.of("a mark below propertyNames, behind a reference",
                        "{ \"propertyNames\": { \"$ref\": \"#/$defs/n\" }, \"$defs\": { \"n\": " + MARK + " } }",
                        noField));
    }

    @ParameterizedTest(name = "GDR-FORMS-21: {0} is MALFORMED at parse")
    @MethodSource("refused")
    void refusedAtParse(String what, String schema, String problem) {
        assertMalformed(PATH + ": " + problem, FormSchema.parse(PATH, bytes(schema)));
    }

    @Test
    @DisplayName("GDR-FORMS-21: the schema answers where it marks personal data; false and no keyword mark nothing")
    void locations() {
        var marked = schema("""
                { "properties": { "name": { "gdr-personal": true }, "owner": { "gdr-personal": false },
                                  "people": { "items": { "$ref": "#/$defs/person" } } },
                  "patternProperties": { "^x_": { "gdr-personal": true } },
                  "$defs": { "person": { "properties": { "mail": { "gdr-personal": true } } } } }""");
        var unmarked = schema("{ \"properties\": { \"owner\": { \"gdr-personal\": false } } }");

        assertAll(
                () -> assertEquals(List.of("/$defs/person/properties/mail", "/patternProperties/*", "/properties/name"),
                        marked.personalLocations(), "the marked schema objects, a pattern not named"),
                () -> assertEquals(List.of(), unmarked.personalLocations(), "nothing stated"),
                () -> assertEquals(List.of(), unmarked.personalFields(Map.of("owner", "x")), "nothing marked"));
    }

    static Stream<Arguments> found() {
        var person = Map.of("name", "A", "team", "b");
        return Stream.of(
                Arguments.of("a property",
                        "{ \"properties\": { \"name\": " + MARK + " } }", Map.of("name", "A"), List.of("/name")),
                Arguments.of("a property below items",
                        "{ \"properties\": { \"people\": { \"items\": { \"properties\": { \"name\": " + MARK
                                + " } } } } }",
                        Map.of("people", List.of(Map.of("team", "b"), person)), List.of("/people/1/name")),
                Arguments.of("a property behind a reference",
                        "{ \"properties\": { \"by\": { \"$ref\": \"#/$defs/p\" } }, \"$defs\": { \"p\":"
                                + " { \"properties\": { \"name\": " + MARK + " } } } }",
                        Map.of("by", person), List.of("/by/name")),
                Arguments.of("a recursive schema",
                        "{ \"properties\": { \"name\": " + MARK + ", \"child\": { \"$ref\": \"#\" } } }",
                        Map.of("child", Map.of("child", Map.of("name", "A"))), List.of("/child/child/name")),
                Arguments.of("an object, which covers everything below it",
                        "{ \"properties\": { \"by\": { \"gdr-personal\": true, \"properties\": { \"name\": " + MARK
                                + " } } } }",
                        Map.of("by", person), List.of("/by")),
                Arguments.of("the items themselves",
                        "{ \"properties\": { \"names\": { \"prefixItems\": [ {} ], \"items\": " + MARK + " } } }",
                        Map.of("names", List.of("a", "B")), List.of("/names/1")),
                Arguments.of("a branch of oneOf the value does not satisfy",
                        "{ \"properties\": { \"by\": { \"oneOf\": [ { \"type\": \"integer\", \"gdr-personal\": true },"
                                + " { \"type\": \"string\" } ] } } }",
                        Map.of("by", "A"), List.of("/by")),
                Arguments.of("anyOf, allOf and a conditional",
                        "{ \"anyOf\": [ { \"properties\": { \"a\": " + MARK + " } } ],"
                                + " \"allOf\": [ { \"properties\": { \"b\": " + MARK + " } } ],"
                                + " \"if\": { \"properties\": { \"k\": { \"const\": 1 } } },"
                                + " \"else\": { \"properties\": { \"c\": " + MARK + " } } }",
                        Map.of("a", 1, "b", 0, "c", false, "k", 1), List.of("/a", "/b", "/c")),
                Arguments.of("contains and dependentSchemas",
                        "{ \"properties\": { \"l\": { \"contains\": " + MARK + " } },"
                                + " \"dependentSchemas\": { \"other\": { \"properties\": { \"d\": " + MARK
                                + " } } } }",
                        Map.of("l", List.of("A"), "d", "A"), List.of("/d", "/l/0")),
                Arguments.of("a key no property declares, which is not named",
                        "{ \"properties\": { \"phones\": { \"additionalProperties\": " + MARK + " },"
                                + " \"mails\": { \"patternProperties\": { \"^p-\": { \"properties\": { \"name\": "
                                + MARK + " } } } } } }",
                        Map.of("phones", Map.of("Some One", "1", "Some Two", "2"), "mails",
                                Map.of("p-1", Map.of("name", "A"), "q-1", Map.of("name", "A"))),
                        List.of("/mails", "/phones")),
                Arguments.of("a property named beside additionalProperties, which does not apply to it",
                        "{ \"properties\": { \"open\": {} }, \"additionalProperties\": " + MARK + " }",
                        Map.of("open", "x"), List.of()),
                Arguments.of("an unevaluated property and item only",
                        "{ \"allOf\": [ { \"properties\": { \"open\": {}, \"l\": { \"prefixItems\": [ {} ],"
                                + " \"unevaluatedItems\": " + MARK + " } } } ], \"unevaluatedProperties\": " + MARK
                                + " }",
                        Map.of("open", "x", "l", List.of("a", "B")), List.of("/l/1")),
                Arguments.of("the unevaluated properties of the document itself",
                        "{ \"allOf\": [ { \"properties\": { \"open\": {} } } ], \"unevaluatedProperties\": " + MARK
                                + " }",
                        Map.of("open", "x", "Some One", "1"), List.of("")),
                Arguments.of("a name with characters a pointer escapes",
                        "{ \"properties\": { \"a/b~c\": " + MARK + " } }", Map.of("a/b~c", "A"),
                        List.of("/a~1b~0c")),
                Arguments.of("fields without a value",
                        "{ \"properties\": { \"a\": " + MARK + ", \"b\": " + MARK + ", \"c\": " + MARK + " } }",
                        Map.of("a", "", "b", List.of(), "c", Map.of("d", List.of(""))), List.of()),
                Arguments.of("a document the schema refuses",
                        "{ \"additionalProperties\": false, \"properties\": { \"name\": { \"type\": \"integer\","
                                + " \"gdr-personal\": true } } }",
                        Map.of("name", "A", "gone", 1), List.of("/name")));
    }

    @ParameterizedTest(name = "GDR-FORMS-21: the marked fields with a value: {0}")
    @MethodSource("found")
    void markedFields(String what, String schema, Map<String, Object> data, List<String> pointers) {
        assertEquals(pointers, schema(schema).personalFields(data).stream().sorted().toList(), what);
    }

    @Test
    @DisplayName("GDR-FORMS-21: a field cleared with null holds no value, and the reserved block is never a field")
    void clearedAndReserved() {
        var schema = schema("{ \"gdr-personal\": true, \"properties\": { \"name\": {} } }");
        var cleared = new LinkedHashMap<String, Object>();
        cleared.put("name", null);
        cleared.put("gdr", Map.of("state", "review"));

        assertAll(
                () -> assertEquals(List.of(), schema.personalFields(cleared), "nothing but the block of the library"),
                () -> assertEquals(List.of(""), schema.personalFields(Map.of("name", "A")),
                        "a mark at the root covers the document"),
                () -> assertThrows(IllegalArgumentException.class, () -> schema.personalFields(Map.of("name", 'c')),
                        "a value outside the data model"));
    }

    @Test
    @DisplayName("GDR-FORMS-21, GDR-NFR-3: a finding in a marked field names no key the schema does not declare")
    void findingsNameNoUndeclaredKey() {
        var schema = schema("""
                { "properties": { "people": { "additionalProperties": { "required": ["name", "team"], "properties": {
                      "name": { "type": "string", "gdr-personal": true }, "team": { "type": "string" } } } },
                    "names": { "items": { "gdr-personal": true, "type": "string" } } },
                  "additionalProperties": { "required": ["name"],
                      "properties": { "name": { "gdr-personal": true } } } }""");
        Map<String, Object> data = Map.of("people", Map.of("Some One", Map.of("name", 7, "team", 7)),
                "names", List.of("a", 7));

        var invalid = assertInstanceOf(ValidationResult.Invalid.class, new SchemaValidator().validate(schema, data));
        var missing = assertInstanceOf(ValidationResult.MandatoryFieldsMissing.class, new SchemaValidator()
                .required(schema, Map.of("people", Map.of("Some One", Map.of()), "Some Two", Map.of())));

        assertAll(
                () -> assertEquals(List.of("/names/1", "/people", "/people/Some One/team"),
                        invalid.violations().stream().map(Violation::pointer).sorted().toList(),
                        "the marked field at the object that holds the key, the other field as it is"),
                () -> assertEquals(List.of("", "/people", "/people/Some One/team"),
                        missing.pointers().stream().sorted().toList(), "the same for a missing field"));
    }

    @Test
    @DisplayName("GDR-FORMS-21: a marked name field stays the name field, and its value is no name the library shows")
    void markedNameField() {
        var own = schema("{ \"properties\": { \"n\": { \"type\": \"string\", \"gdr-title\": true,"
                + " \"gdr-personal\": true } } }");
        var applied = schema("{ \"properties\": { \"n\": { \"type\": \"string\", \"gdr-title\": true } },"
                + " \"allOf\": [ { \"properties\": { \"n\": " + MARK + " } } ] }");
        var other = schema("{ \"properties\": { \"n\": { \"type\": \"string\", \"gdr-title\": true }, \"o\": " + MARK
                + " } }");

        assertAll(
                () -> assertEquals(Optional.of("n"), own.titleProperty(), "the application reads it from the document"),
                () -> assertNull(own.titleOf(Map.of("n", "A")), "marked by its own schema"),
                () -> assertNull(applied.titleOf(Map.of("n", "A")), "marked by a schema applied to it"),
                () -> assertEquals("A", other.titleOf(Map.of("n", "A")), "a mark elsewhere leaves the name"));
    }

    private static final String WORKFLOW = """
            states: [draft, review]
            transitions:
              - { id: submit, from: draft, to: review, mechanism: save }
            deadlines:
              - { state: draft, within: P1D }
              - { state: review, field: due, met-by: answered }
              - { state: review, field: entered, offset: P14D }
            """;

    private static FormsResult<DocumentTransitions.Definition> definition(String properties) {
        var kind = new Kind("note", "register", "notes", PATH, "templates/note.adoc.tpl", "workflows/w.yaml", null);
        return DocumentTransitions.Definition.of(kind, schema("{ \"properties\": {" + properties + "} }"),
                Objects.requireNonNull(Workflow.parse("workflows/w.yaml", bytes(WORKFLOW)).value()),
                Objects.requireNonNull(DocumentTemplate.parse("templates/note.adoc.tpl", bytes("= Note\n")).value()));
    }

    static Stream<Arguments> heldByTheIndex() {
        String deadline = ".field: marked with gdr-personal, whose value the index would hold";
        String tag = ": a tag field marked with gdr-personal, whose value the index would hold";
        String entered = "\"entered\": { \"format\": \"date\" }";
        return Stream.of(
                Arguments.of("the field of a deadline", "\"due\": " + MARK + ", " + entered, "deadlines[1]" + deadline),
                Arguments.of("the field of a deadline with an offset",
                        "\"entered\": { \"format\": \"date\", \"gdr-personal\": true }", "deadlines[2]" + deadline),
                Arguments.of("a tag field", entered + ", \"tag\": { \"format\": \"gdr-tag\", \"gdr-personal\": true }",
                        PATH + ": /properties/tag" + tag),
                Arguments.of("a list of tags, marked on its items",
                        entered + ", \"tags\": { \"format\": \"gdr-tag\", \"items\": " + MARK + " }",
                        PATH + ": /properties/tags" + tag),
                Arguments.of("an object that holds a tag field",
                        entered + ", \"by\": { \"gdr-personal\": true, \"properties\": { \"l\": { \"items\":"
                                + " { \"format\": \"gdr-tag\" } } } }",
                        PATH + ": /properties/by/properties/l/items" + tag),
                Arguments.of("a tag field below a free-form map, by another branch",
                        entered + ", \"m\": { \"patternProperties\": { \"^a\": { \"allOf\": [ " + MARK
                                + ", { \"format\": \"gdr-tag\" } ] } } }",
                        PATH + ": /properties/m/patternProperties/*/allOf/1" + tag));
    }

    @ParameterizedTest(name = "GDR-FORMS-21: a mark on {0} is MALFORMED when the definition is loaded")
    @MethodSource("heldByTheIndex")
    void markOnAFieldTheIndexHolds(String what, String properties, String detail) {
        assertMalformed(detail, definition(properties));
    }

    @Test
    @DisplayName("GDR-FORMS-21: a mark on another field, on the met-by field and beside a tag field is accepted")
    void markElsewhere() {
        var accepted = definition("\"entered\": { \"format\": \"date\" }, \"answered\": " + MARK
                + ", \"list\": { \"items\": { \"properties\": { \"tag\": { \"format\": \"gdr-tag\" }, \"name\": "
                + MARK + ", \"next\": { \"$ref\": \"#/properties/list\" } } } }");

        assertTrue(accepted.isOk(), () -> "accepted: " + accepted.detail());
    }

    @Test
    @DisplayName("GDR-FORMS-21: a value two patterns select as a tag and as personal data is no tag of the index entry")
    void markedValueIsNoTag() {
        var schema = schema("{ \"patternProperties\": { \"^a\": { \"format\": \"gdr-tag\" }, \"b$\": " + MARK + " } }");

        var found = schema.fields(Map.of("ab", "company:gip", "ac", "company:acme"));

        assertAll(
                () -> assertEquals(List.of("company:acme"), found.tags(), "the unmarked one"),
                () -> assertEquals(List.of(""), found.personal(), "the marked one, its key not named"));
    }
}
