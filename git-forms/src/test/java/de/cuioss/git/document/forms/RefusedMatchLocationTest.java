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

import static de.cuioss.git.document.forms.DocumentTransitionsTest.ATTESTATION;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.bytes;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.commit;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.directory;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.document;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.seedMain;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.tip;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.value;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;


import de.cuioss.git.document.forms.DocumentTransitions.Result;
import de.cuioss.git.document.forms.DocumentTransitionsTest.TestSigning;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.testing.GitGenerators;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The place of a match the check of the mandatory fields refuses (GDR-FORMS-2, GDR-FORMS-21, GDR-NFR-3):
 * {@link SchemaValidator#required(FormSchema, Map)} validates a value inside the data alone to learn which of its
 * properties and items a schema evaluates, and a match refused there is reported at its field from the root of the
 * data, as the validation of the whole data reports it.
 * <p>
 * The schemas, the pointers and the messages are literals, being the contract; the texts and the keys are generated.
 */
@EnableGeneratorController
@DisplayName("The place of a refused match in the check of the mandatory fields (GDR-FORMS-2)")
class RefusedMatchLocationTest {

    private static final String LETTERS = "^[a-zA-Z]+$";

    /** A pattern that reads a text without {@code @} about once from each position, so its cost grows with the square. */
    private static final String UNANCHORED = "[^@\\\\s]+@[^@\\\\s]+";

    private static final String MAIL = "{ \"properties\": { \"mail\": { \"pattern\": \"" + LETTERS + "\" } } }";

    /** The sub-schema that makes the check look for the evaluated properties, and names a field no data here holds. */
    private static final String UNEVALUATED = "\"unevaluatedProperties\": { \"required\": [\"x\"] }";

    /**
     * A kind with the split part {@code report}, whose schemas applied in place form a chain: the check of the mandatory
     * fields validates the part once for each of them, the validation of the document once in all. The chain is of
     * {@code anyOf}: the answer of a schema settles that of the members of its {@code allOf}, which are not validated.
     * The root holds a list {@code entries}, the part a mapping of that name.
     */
    private static final String STAGED = """
            {"$schema": "https://json-schema.org/draft/2020-12/schema", "type": "object",
             "properties": {"title": {"type": "string"}, "owner": {"type": "string"},
                            "secret": {"type": "string", "gdr-personal": true},
                            "entries": {"type": "array"},
                            "report": {"type": "object", "gdr-split": true,
                                       "anyOf": [{"anyOf": [{"anyOf": [{"anyOf": [{"anyOf": [{"anyOf": [
                                         {"properties": {"entries": {"properties": {"mail":
                                           {"not": {"pattern": "%s"}}}}}}]}]}]}]}]}],
                                       "unevaluatedProperties": {"required": ["x"]}}}}
            """.formatted(UNANCHORED);

    private static final String WORKFLOW = """
            start draft

            state draft
                link next edit [noop] ()
                    mechanism intermediate-save
                    do doc.perform
                        performed -> draft
                link next submit [noop] ()
                    mechanism save
                    do doc.perform
                        performed -> review

            state review
                link next approve [noop] ()
                    mechanism finalize
                    step-up no
                    do doc.perform
                        performed -> approved

            state approved terminal done success
            """;

    private static final String STAGES = """
            stages:
              - { name: report, part: report }
            """;

    private final SchemaValidator validator = new SchemaValidator();

    @TempDir
    Path temp;

    private static FormSchema schema(String keywords) {
        return SchemaValidatorTest.schema(
                "{ \"$schema\": \"https://json-schema.org/draft/2020-12/schema\", " + keywords + " }");
    }

    /** A text one character above the length a pattern is matched against. */
    private static String tooLong() {
        return Generators.letterStrings(1, 1).next().repeat(MatchBudget.MAX_LENGTH + 1);
    }

    private static ValidationResult.Invalid refused(ValidationResult result) {
        return assertInstanceOf(ValidationResult.Invalid.class, result, "the check has no other result");
    }

    @Test
    @DisplayName("GDR-FORMS-2: a match refused in a value validated alone is reported at its field from the root of the data")
    void refusedAtItsField() {
        var schema = schema("\"properties\": { \"report\": { \"allOf\": [" + MAIL + "], " + UNEVALUATED + " } }");
        Map<String, @Nullable Object> data = Map.of("report", Map.of("mail", tooLong()));

        var result = validator.required(schema, data);

        assertEquals(List.of(new Violation("/report/mail", MatchBudget.TOO_LONG)), refused(result).violations(),
                "at the field in the property, as the validation of the whole data reports it");
    }

    @Test
    @DisplayName("GDR-FORMS-2: matches refused in several items checked against contains are reported at each item")
    void refusedAtEachItem() {
        var schema = schema("\"properties\": { \"list\": { \"contains\": " + MAIL
                + ", \"unevaluatedItems\": { \"required\": [\"x\"] } } }");
        Map<String, @Nullable Object> data = Map.of("list",
                List.of(Map.of("mail", tooLong()), Map.of("mail", tooLong())));

        var result = validator.required(schema, data);

        assertEquals(List.of(new Violation("/list/0/mail", MatchBudget.TOO_LONG),
                        new Violation("/list/1/mail", MatchBudget.TOO_LONG)),
                refused(result).violations(), "one finding for each item, none merged with another");
    }

    @Test
    @DisplayName("GDR-FORMS-2: a value that lies at two places of the data is refused at both, though it is validated once")
    void refusedAtEveryPlaceOfASharedValue() {
        var schema = schema("\"$defs\": { \"report\": { \"allOf\": [" + MAIL + "], " + UNEVALUATED + " } }, "
                + "\"properties\": { \"first\": { \"$ref\": \"#/$defs/report\" }, "
                + "\"second\": { \"$ref\": \"#/$defs/report\" } }");
        Map<String, Object> shared = Map.of("mail", tooLong());
        Map<String, @Nullable Object> data = new LinkedHashMap<>();
        data.put("first", shared);
        data.put("second", shared);

        var result = validator.required(schema, data);

        assertEquals(List.of(new Violation("/first/mail", MatchBudget.TOO_LONG),
                        new Violation("/second/mail", MatchBudget.TOO_LONG)),
                refused(result).violations(), "the answer kept by the identity of the value names every place");
    }

    @Test
    @DisplayName("GDR-FORMS-21, GDR-NFR-3: a match refused below a key of a map marked as personal data names no key")
    void refusedInMarkedMapNamesNoKey() {
        var schema = schema("\"properties\": { \"people\": { \"gdr-personal\": true, "
                + "\"allOf\": [ { \"additionalProperties\": " + MAIL + " } ], " + UNEVALUATED + " } }");
        var name = GitGenerators.distinctTexts().next();
        Map<String, @Nullable Object> data = Map.of("people", Map.of(name, Map.of("mail", tooLong())));

        var violations = refused(validator.required(schema, data)).violations();

        assertAll(
                () -> assertEquals(List.of(new Violation("/people", MatchBudget.TOO_LONG)), violations,
                        "at the object that holds the key the schema does not declare"),
                () -> assertFalse(violations.toString().contains(name), "the key is the name of a person"));
    }

    @Test
    @DisplayName("GDR-FORMS-2: a match refused in a mapping is located there, also when the root holds a list of its name")
    void refusedBesideListOfTheSameName() {
        var schema = schema("\"properties\": { \"secret\": { \"gdr-personal\": true }, "
                + "\"entries\": { \"type\": \"array\" }, \"report\": { \"allOf\": [ { \"properties\": { \"entries\": "
                + MAIL + " } } ], " + UNEVALUATED + " } }");
        Map<String, @Nullable Object> data = Map.of("entries", List.of("first"),
                "report", Map.of("entries", Map.of("mail", tooLong())));

        var result = validator.required(schema, data);

        assertEquals(List.of(new Violation("/report/entries/mail", MatchBudget.TOO_LONG)),
                refused(result).violations(), "the list at the root is not where the match was refused");
    }

    @Test
    @DisplayName("GDR-NFR-3: a pointer that names no position below a list is followed no further into the data")
    void pointerWithoutPositionBelowList() {
        var schema = schema("\"properties\": { \"secret\": { \"gdr-personal\": true }, "
                + "\"entries\": { \"type\": \"array\" } }");
        Map<String, @Nullable Object> data = Map.of("entries", List.of("first"));

        assertEquals("/entries/mail", schema.named("/entries/mail", data), "no mark on the way, so the pointer itself");
    }

    @Test
    @DisplayName("GDR-FORMS-5, GDR-FORMS-2: the completion of a stage is refused at the field of a match its check of the mandatory fields refuses")
    void completionRefusedAtItsField(@Remote LocalRemote remote) {
        var schema = Objects.requireNonNull(FormSchema.parse("schemas/staged.schema.json", bytes(STAGED)).value());
        var workflow = TestWorkflow.of(WORKFLOW, STAGES);
        var template = Objects.requireNonNull(
                DocumentTemplate.parse("templates/staged.adoc.tpl", bytes("= {{title}}\n")).value());
        var definition = DocumentTransitionsTest.defined(DocumentTransitionsTest.perDocument(), schema, workflow,
                template);
        Map<String, @Nullable Object> document = new LinkedHashMap<>();
        document.put("title", "A title");
        document.put("entries", List.of("first"));
        Map<String, @Nullable Object> report = new LinkedHashMap<>();
        report.put("entries", Map.of("mail", Generators.letterStrings(1, 1).next().repeat(3000)));
        Map<String, @Nullable Object> joined = new LinkedHashMap<>(document);
        joined.put("report", report);
        var codec = new YamlDocumentCodec(schema);
        var key = document();
        Map<String, byte[]> files = new LinkedHashMap<>();
        files.put(directory(key) + DocumentLayout.DOCUMENT_FILE, codec.encode(document));
        files.put(directory(key) + "parts/report.yaml", codec.part("report").encode(report));
        var seeded = commit(remote.repository(), StoreReferences.target(key), files, seedMain(remote));
        try (var fixture = DocumentTransitionsTest.open(temp, remote, definition, new TestSigning(Integer.MAX_VALUE))) {
            value(fixture.writer().fetch());

            var result = fixture.transitions().complete(StageOperationsTest.AUTHOR, ATTESTATION, key, "report",
                    DocumentTransitions.Change.of(List.of(), "Stage operation"));

            assertAll(
                    () -> assertEquals(new ValidationResult.Valid(), validator.validate(schema, joined),
                            "the validation of the document decides every match, so the check refused it"),
                    () -> assertEquals(new Result.Refused(new ValidationResult.Invalid(List.of(
                                    new Violation("/report/entries/mail", MatchBudget.TOO_COSTLY)))), result,
                            "at the field of the part, and no exception leaves the call"),
                    () -> assertEquals(seeded, tip(remote.repository(), StoreReferences.target(key)),
                            "nothing saved"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-3: a validation apart inside another one is refused, and the budget serves the next one")
    void validationApartInsideAnother() {
        var budget = new MatchBudget();

        var thrown = assertThrows(IllegalStateException.class, () -> budget.apart(() -> budget.apart(() -> true)));

        assertAll(
                () -> assertEquals("a validation apart inside another one", thrown.getMessage()),
                () -> assertEquals(new MatchBudget.Apart<>(true, List.of()), budget.apart(() -> true),
                        "the failed one left nothing behind"));
    }
}
