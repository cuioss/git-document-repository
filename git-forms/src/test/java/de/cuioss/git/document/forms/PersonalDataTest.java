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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Stream;


import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.testing.GitGenerators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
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
 * field whose value the index holds, refused by {@link DocumentDefinition#of}.
 * <p>
 * The keyword, the schema texts, the pointers and the details are the contract and kept as literals.
 */
@EnableGeneratorController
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
        String noField = "gdr-personal: on a schema that marks no field";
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
                        noField),
                Arguments.of("a mark on the properties additionalProperties leaves, which are none",
                        "{ \"additionalProperties\": true, \"unevaluatedProperties\": " + MARK + " }", noField),
                Arguments.of("a mark on the properties a schema of allOf leaves, which are none",
                        "{ \"allOf\": [ { \"unevaluatedProperties\": {} } ], \"unevaluatedProperties\": " + MARK + " }",
                        noField),
                Arguments.of("a mark on the items items leaves, which are none",
                        "{ \"items\": {}, \"unevaluatedItems\": " + MARK + " }", noField),
                Arguments.of("a mark on the items a schema of allOf leaves, which are none",
                        "{ \"allOf\": [ { \"unevaluatedItems\": {} } ], \"unevaluatedItems\": " + MARK + " }",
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
        var unused = schema("{ \"properties\": { \"owner\": {} }, \"$defs\": { \"person\": " + MARK + " } }");

        assertAll(
                () -> assertEquals(List.of("/$defs/person/properties/mail", "/patternProperties/*", "/properties/name"),
                        marked.personalLocations(), "the marked schema objects, a pattern not named"),
                () -> assertEquals(List.of(), unmarked.personalLocations(), "nothing stated"),
                () -> assertEquals(List.of(), unused.personalLocations(), "a mark nothing applies marks no field"),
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
                Arguments.of("an unevaluated property a dynamic reference may select or not",
                        "{ \"$dynamicRef\": \"#node\", \"unevaluatedProperties\": " + MARK + ", \"$defs\": {"
                                + " \"a\": { \"$dynamicAnchor\": \"node\", \"properties\": { \"open\": {} } },"
                                + " \"b\": { \"$id\": \"b\", \"$dynamicAnchor\": \"node\","
                                + " \"properties\": { \"contact\": {} } } } }",
                        Map.of("contact", "A Person"), List.of("/contact")),
                Arguments.of("a name with characters a pointer escapes",
                        "{ \"properties\": { \"a/b~c\": " + MARK + " } }", Map.of("a/b~c", "A"),
                        List.of("/a~1b~0c")),
                Arguments.of("fields without a value",
                        "{ \"properties\": { \"a\": " + MARK + ", \"b\": " + MARK + ", \"c\": { \"gdr-personal\":"
                                + " true, \"properties\": { \"d\": {} } }, \"e\": { \"gdr-personal\": true,"
                                + " \"required\": [\"f\"] } } }",
                        Map.of("a", "", "b", List.of(), "c", Map.of("d", List.of("")), "e", Map.of("f", "")),
                        List.of()),
                Arguments.of("a document the schema refuses",
                        "{ \"additionalProperties\": false, \"properties\": { \"name\": { \"type\": \"integer\","
                                + " \"gdr-personal\": true } } }",
                        Map.of("name", "A", "gone", 1), List.of("/name")));
    }

    /** Data with one key whose value is {@code null}, which {@link Map#of} does not take. */
    private static Map<String, Object> cleared(String key) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put(key, null);
        return map;
    }

    static Stream<Arguments> undeclaredKeys() {
        String key = "Jane Example";
        String phones = "{ \"properties\": { \"phones\": %s } }";
        return Stream.of(
                Arguments.of("an empty text below a mark on the object", phones.formatted(MARK),
                        Map.of("phones", Map.of(key, "")), List.of("/phones")),
                Arguments.of("null below a mark on the object", phones.formatted(MARK),
                        Map.of("phones", cleared(key)), List.of("/phones")),
                Arguments.of("an empty list below a mark on the object", phones.formatted(MARK),
                        Map.of("phones", Map.of(key, List.of())), List.of("/phones")),
                Arguments.of("an empty text under a mark on additionalProperties",
                        phones.formatted("{ \"additionalProperties\": " + MARK + " }"),
                        Map.of("phones", Map.of(key, "")), List.of("/phones")),
                Arguments.of("null under a mark on additionalProperties",
                        phones.formatted("{ \"additionalProperties\": " + MARK + " }"),
                        Map.of("phones", cleared(key)), List.of("/phones")),
                Arguments.of("an empty text under a mark on patternProperties",
                        phones.formatted("{ \"patternProperties\": { \"^J\": " + MARK + " } }"),
                        Map.of("phones", Map.of(key, "")), List.of("/phones")),
                Arguments.of("an empty text under a mark on unevaluatedProperties",
                        phones.formatted("{ \"unevaluatedProperties\": " + MARK + " }"),
                        Map.of("phones", Map.of(key, "")), List.of("/phones")),
                Arguments.of("a key two objects below the mark",
                        "{ \"properties\": { \"contact\": { \"gdr-personal\": true, \"properties\": {"
                                + " \"phones\": { \"type\": \"object\" } } } } }",
                        Map.of("contact", Map.of("phones", Map.of(key, ""))), List.of("/contact")),
                Arguments.of("a key in an item of a marked list", "{ \"properties\": { \"calls\": " + MARK + " } }",
                        Map.of("calls", List.of(List.of(), cleared(key))), List.of("/calls")),
                Arguments.of("a key of the document under a mark on additionalProperties",
                        "{ \"properties\": { \"status\": {} }, \"additionalProperties\": " + MARK + " }",
                        Map.of("status", "known", key, ""), List.of("")),
                Arguments.of("a declared key beside it holds nothing",
                        "{ \"properties\": { \"phones\": { \"gdr-personal\": true, \"properties\": {"
                                + " \"home\": {} } } } }",
                        Map.of("phones", Map.of("home", "")), List.of()),
                Arguments.of("a marked object without a key", phones.formatted(MARK), Map.of("phones", Map.of()),
                        List.of()),
                Arguments.of("an unmarked key beside a marked pattern holds nothing",
                        phones.formatted("{ \"patternProperties\": { \"^J\": " + MARK + " } }"),
                        Map.of("phones", Map.of("Other", "")), List.of()));
    }

    @ParameterizedTest(name = "GDR-FORMS-21: a key the schema does not declare counts as a value below a mark: {0}")
    @MethodSource("undeclaredKeys")
    void undeclaredKeyBelowAMark(String what, String schema, Map<String, Object> data, List<String> pointers) {
        var found = schema(schema).personalFields(data);

        assertAll(what,
                () -> assertEquals(pointers, found, "the object that holds the key, until the key is removed"),
                () -> assertFalse(found.toString().contains("Jane"), "the key is never named"));
    }

    @ParameterizedTest(name = "GDR-FORMS-21: the marked fields with a value: {0}")
    @MethodSource("found")
    void markedFields(String what, String schema, Map<String, Object> data, List<String> pointers) {
        assertEquals(pointers, schema(schema).personalFields(data).stream().sorted().toList(), what);
    }

    @Test
    @DisplayName("GDR-FORMS-21: the data are a mapping, so a mark on the items of the root covers no property named by"
            + " a number, one on the items of a field does")
    void markOnTheItemsOfTheRoot() {
        var root = schema("{ \"properties\": { \"0\": {} }, \"items\": " + MARK + " }");
        var field = schema("{ \"properties\": { \"calls\": { \"items\": " + MARK + " } } }");

        assertAll(
                () -> assertFalse(root.marksField("0"), "a property of the document"),
                () -> assertTrue(field.marksField("/calls/0"), "an item of a list"));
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
                () -> assertEquals(List.of(), schema.personalFields(Map.of()), "an empty document"));
    }

    @Test
    @DisplayName("GDR-FORMS-21: a list held at many places of the data is looked at once for a value")
    void sharedValue() {
        var schema = schema("{ \"properties\": { \"name\": " + MARK + " } }");
        List<Object> shared = List.of();
        for (int level = 0; level < 60; level++) {
            shared = List.of(shared, shared);
        }
        Map<String, Object> data = Map.of("name", shared);

        var found = assertTimeoutPreemptively(Duration.ofSeconds(30), () -> schema.personalFields(data));

        assertEquals(List.of(), found, "it holds nothing");
    }

    @Test
    @DisplayName("GDR-FORMS-21, GDR-NFR-3: an exception for a marked value the data model does not know names no value")
    void exceptionNamesNoValue() {
        var schema = schema("{ \"properties\": { \"name\": " + MARK + " } }");
        var secret = GitGenerators.distinctTexts().next();
        Map<String, Object> data = Map.of("name", new StringBuilder(secret));
        var validator = new SchemaValidator();
        var codec = new YamlDocumentCodec(schema);

        var searched = assertThrows(IllegalArgumentException.class, () -> schema.personalFields(data));
        var validated = assertThrows(IllegalArgumentException.class, () -> validator.validate(schema, data));
        var encoded = assertThrows(IllegalArgumentException.class, () -> codec.encode(data));

        assertAll(Stream.of(searched, validated, encoded).map(thrown -> () -> assertFalse(
                String.valueOf(thrown.getMessage()).contains(secret), "the message carries no value")));
    }

    @Test
    @DisplayName("GDR-FORMS-21: a missing field the schema names in required only is named")
    void missingFieldOfAMarkedObject() {
        var schema = schema("{ \"properties\": { \"by\": { \"gdr-personal\": true, \"required\": [\"name\", \"mail\"] }"
                + " } }");

        var missing = assertInstanceOf(ValidationResult.MandatoryFieldsMissing.class,
                new SchemaValidator().required(schema, Map.of("by", Map.of())));

        assertEquals(List.of("/by/mail", "/by/name"), missing.pointers().stream().sorted().toList(),
                "a name of the schema, no key of the data");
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
            start draft

            state draft
                link next submit [noop] ()
                    mechanism save
                    do doc.perform
                        performed -> review

            state review terminal done success
            """;

    private static final String DEADLINES = """
            deadlines:
              - { state: draft, within: P1D }
              - { state: review, field: due, met-by: answered }
              - { state: review, field: entered, offset: P14D }
            """;

    private static FormsResult<DocumentDefinition> definition(String properties) {
        var kind = new Kind("note", "register", "notes", PATH, "templates/note.adoc.tpl", "workflows/w.yaml", null);
        return TestWorkflow.of(WORKFLOW, DEADLINES).definition(kind, schema("{ \"properties\": {" + properties + "} }"),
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
                Arguments.of("the keys of a map another schema tags by a pattern",
                        entered + ", \"m\": { \"allOf\": [ { \"additionalProperties\": " + MARK
                                + " }, { \"patternProperties\": { \"^t_\": { \"format\": \"gdr-tag\" } } } ] }",
                        PATH + ": /properties/m/allOf/1/patternProperties/*" + tag),
                Arguments.of("the keys two patterns may both match",
                        entered + ", \"m\": { \"patternProperties\": { \"^a\": { \"format\": \"gdr-tag\" }, \"b$\": "
                                + MARK + " } }",
                        PATH + ": /properties/m/patternProperties/*" + tag),
                Arguments.of("the keys two patterns of the same beginning may both match, in two schemas",
                        entered + ", \"m\": { \"allOf\": [ { \"patternProperties\": { \"^ab?\": " + MARK
                                + " } }, { \"patternProperties\": { \"^ac\": { \"format\": \"gdr-tag\" } } } ] }",
                        PATH + ": /properties/m/allOf/1/patternProperties/*" + tag),
                Arguments.of("the keys an alternative of a pattern may match",
                        entered + ", \"m\": { \"patternProperties\": { \"^t_\": { \"format\": \"gdr-tag\" }, \"^p_|t_\": "
                                + MARK + " } }",
                        PATH + ": /properties/m/patternProperties/*" + tag),
                Arguments.of("the keys a pattern matches that leaves its last letter out behind an empty quote",
                        entered + ", \"m\": { \"patternProperties\": { \"^ab\\\\Q\\\\E?\": " + MARK
                                + ", \"^ac\": { \"format\": \"gdr-tag\" } } }",
                        PATH + ": /properties/m/patternProperties/*" + tag),
                Arguments.of("an item no schema names, behind a leading one",
                        entered + ", \"l\": { \"allOf\": [ { \"prefixItems\": [ {} ] } ], \"unevaluatedItems\":"
                                + " { \"gdr-personal\": true, \"format\": \"gdr-tag\" } }",
                        PATH + ": /properties/l/unevaluatedItems" + tag),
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
    @DisplayName("GDR-FORMS-21: maps whose mark and tag never meet in one key are accepted")
    void markAndTagApart() {
        String entered = "\"entered\": { \"format\": \"date\" }, \"m\": ";
        var patterns = definition(entered + "{ \"patternProperties\": { \"^t_\": { \"format\": \"gdr-tag\" }, \"^p_\": "
                + MARK + " } }");
        var others = definition(entered + "{ \"patternProperties\": { \"^t_\": { \"format\": \"gdr-tag\" } },"
                + " \"additionalProperties\": " + MARK + " }");
        var evaluated = definition(entered + "{ \"allOf\": [ { \"patternProperties\": { \"^t_\": { \"format\": \"gdr-tag\" }"
                + " } } ], \"unevaluatedProperties\": " + MARK + " }");

        assertAll(
                () -> assertTrue(patterns.isOk(), () -> "two patterns: " + patterns.detail()),
                () -> assertTrue(others.isOk(), () -> "the keys no pattern selects: " + others.detail()),
                () -> assertTrue(evaluated.isOk(), () -> "the keys the branch leaves: " + evaluated.detail()));
    }

    @Test
    @DisplayName("GDR-FORMS-21: the check of the tag fields ends soon for schemas that combine in many ways")
    void manyCombinations() {
        int count = 40;
        var definitions = new StringBuilder("{ \"properties\": { \"tag\": { \"format\": \"gdr-tag\" }, \"name\": " + MARK
                + ", \"s\": { \"$ref\": \"#/$defs/s0\" } }, \"$defs\": { \"s0\": { \"properties\": { \"a\":"
                + " { \"anyOf\": [ { \"$ref\": \"#/$defs/s0\" }, { \"$ref\": \"#/$defs/s1\" } ] },"
                + " \"b\": { \"$ref\": \"#/$defs/s0\" } } }");
        for (int index = 1; index < count; index++) {
            String next = "{ \"$ref\": \"#/$defs/s" + (index + 1) + "\" }";
            definitions.append(", \"s").append(index).append("\": { \"properties\": { \"a\": ").append(next)
                    .append(", \"b\": ").append(next).append(" } }");
        }
        var schema = schema(definitions.append(", \"s").append(count).append("\": {} } }").toString());

        var marked = assertTimeoutPreemptively(Duration.ofSeconds(30), schema::markedTagField);

        assertEquals(Optional.empty(), marked, "the mark and the tag are two fields");
    }

    @Test
    @DisplayName("GDR-FORMS-21: a value two patterns select as a tag and as personal data is no tag of the index entry")
    void markedValueIsNoTag() {
        var schema = schema("{ \"patternProperties\": { \"^a\": { \"format\": \"gdr-tag\" }, \"b$\": " + MARK + " } }");

        var found = schema.fields(Map.of("ab", "catalogs/company/gip", "ac", "catalogs/company/acme"));

        assertAll(
                () -> assertEquals(List.of("catalogs/company/acme"), found.tags(), "the unmarked one"),
                () -> assertEquals(List.of(""), found.personal(), "the marked one, its key not named"));
    }
}
