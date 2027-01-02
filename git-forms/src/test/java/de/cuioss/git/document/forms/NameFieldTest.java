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
import static de.cuioss.git.document.forms.DocumentTransitionsTest.directory;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.document;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;


import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.IndexContributor;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.testing.GitGenerators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The name field of a kind (GDR-FORMS-14): the annotation keyword {@code gdr-title} on one top-level property of type
 * {@code string}, refused at parse anywhere else, with another value or on a second property; the property the schema
 * exposes; and the name the index contributor of the kind ({@link DocumentIndex#contributor}) keeps of every document.
 * <p>
 * The keyword, the schema texts and the details of a refusal are the specified vocabulary and kept as literals; the
 * name of a document is generated, being a value the library only carries.
 */
@EnableGeneratorController
@DisplayName("The name field of a kind (GDR-FORMS-14)")
class NameFieldTest {

    private static final String PATH = "schemas/item.schema.json";

    private static FormsResult<FormSchema> parse(String schema) {
        return FormSchema.parse(PATH, schema.getBytes(StandardCharsets.UTF_8));
    }

    /** A schema whose property {@code subject} is the name field, beside a property {@code title} that is none. */
    private static final String NAMED = """
            { "properties": { "title": { "type": "string" },
                              "subject": { "type": "string", "gdr-title": true },
                              "owner": { "type": "string", "gdr-title": false } } }""";

    /** The same properties without the keyword. */
    private static final String UNNAMED = """
            { "properties": { "title": { "type": "string" }, "subject": { "type": "string" } } }""";

    private static FormSchema schema(String schema) {
        return Objects.requireNonNull(parse(schema).value(), "the schema is accepted");
    }

    /** The entry the contributor of the kind keeps of a document in {@code review} of a kind with the schema. */
    private static @Nullable DocumentEntry indexed(String schema, String document) {
        DocumentKey key = document();
        var definition = DocumentTransitionsTest.defined(DocumentTransitionsTest.perDocument(), schema(schema),
                TestWorkflow.defaults(), DocumentTransitionsTest.template());
        return DocumentIndex.contributor(definition).contribute(new IndexContributor.Document(key,
                StoreReferences.target(key), TestWorkflow.stored(directory(key) + DocumentLayout.DOCUMENT_FILE,
                        bytes(document), "review")));
    }

    private static void assertMalformed(String schema, String problem) {
        var parsed = parse(schema);

        assertAll(
                () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.MALFORMED), parsed.outcome(), "refused"),
                () -> assertEquals(PATH + ": " + problem, parsed.detail(), "the file and the rule, no value"));
    }

    @Test
    @DisplayName("GDR-FORMS-14: a second gdr-title is MALFORMED at parse")
    void secondTitleRefused() {
        assertMalformed("""
                { "properties": { "title": { "type": "string", "gdr-title": true },
                                  "subject": { "type": "string", "gdr-title": true } } }""",
                "gdr-title: on more than one property");
    }

    static Stream<Arguments> refused() {
        return Stream.of(
                Arguments.of("a value that is no boolean",
                        "{ \"properties\": { \"title\": { \"type\": \"string\", \"gdr-title\": \"secret\" } } }",
                        "gdr-title: not a boolean"),
                Arguments.of("a top-level property of another type",
                        "{ \"properties\": { \"count\": { \"type\": \"integer\", \"gdr-title\": true } } }",
                        "gdr-title: only on a top-level property of type string"),
                Arguments.of("a top-level property without a type",
                        "{ \"properties\": { \"title\": { \"gdr-title\": true } } }",
                        "gdr-title: only on a top-level property of type string"),
                Arguments.of("a property of a split part",
                        "{ \"properties\": { \"details\": { \"type\": \"object\", \"gdr-split\": true, \"properties\":"
                                + " { \"title\": { \"type\": \"string\", \"gdr-title\": true } } } } }",
                        "gdr-title: only on a top-level property of type string"),
                Arguments.of("the root",
                        "{ \"type\": \"string\", \"gdr-title\": true }",
                        "gdr-title: only on a top-level property of type string"),
                Arguments.of("a schema only a reference selects",
                        "{ \"properties\": { \"title\": { \"$ref\": \"#/x\" } },"
                                + " \"x\": { \"type\": \"string\", \"gdr-title\": true } }",
                        "gdr-title: only on a top-level property of type string"),
                Arguments.of("a value that is no boolean in a schema only a reference selects",
                        "{ \"$ref\": \"#/x\", \"x\": { \"gdr-title\": 1 } }",
                        "gdr-title: not a boolean"));
    }

    @ParameterizedTest(name = "GDR-FORMS-14: gdr-title on {0} is MALFORMED at parse")
    @MethodSource("refused")
    void refusedAtParse(String where, String schema, String problem) {
        assertMalformed(schema, problem);
    }

    @Test
    @DisplayName("GDR-FORMS-14: the schema exposes the property marked true, none without the keyword or with false")
    void titlePropertyExposed() {
        assertAll(
                () -> assertEquals(Optional.of("subject"), schema(NAMED).titleProperty(), "the marked property"),
                () -> assertEquals(Optional.empty(), schema(UNNAMED).titleProperty(), "a kind without a name field"),
                () -> assertEquals(Optional.empty(), schema("""
                                { "properties": { "title": { "type": "string", "gdr-title": false } } }""").titleProperty(),
                        "false marks nothing"));
    }

    private static DocumentEntry entry(@Nullable String name) {
        return new DocumentEntry("review", name, Map.of(), Map.of(), Set.of(), Set.of(), List.of(), List.of());
    }

    @Test
    @DisplayName("GDR-FORMS-14: the contributor keeps the name of a document, none for a kind without a name field")
    void contributorKeepsTheName() {
        var name = GitGenerators.distinctTexts().next();
        var document = "title: other\nsubject: " + name + "\ngdr:\n  kind: item\n";

        var named = indexed(NAMED, document);
        var unnamed = indexed(UNNAMED, document);

        assertAll(
                () -> assertEquals(entry(name), named,
                        "the value of the name field, beside the state"),
                () -> assertEquals(entry(null), unnamed, "no name field, no name"),
                () -> assertNull(Objects.requireNonNull(indexed(NAMED, "title: other\n")).name(),
                        "a document without the field"),
                () -> assertNull(Objects.requireNonNull(indexed(NAMED, "subject: 7\n")).name(),
                        "a value that is no string is no name"));
    }

    @Test
    @DisplayName("GDR-FORMS-14, GDR-NFR-3: the text form of an index entry never carries the name")
    void entryTextCarriesNoName() {
        var name = GitGenerators.distinctTexts().next();

        var text = new DocumentEntry("review", name, Map.of("triage", StageStatus.OPEN), Map.of(), Set.of(), Set.of(),
                List.of(), List.of()).toString();

        assertAll(
                () -> assertEquals("DocumentEntry[state=review, stages={triage=OPEN}, deadlineFields=[], notHolding=[],"
                        + " met=[], tags=0, personalFields=0]", text, "the state and the status, the tags as a count"),
                () -> assertFalse(text.contains(name), "no name"));
    }
}
