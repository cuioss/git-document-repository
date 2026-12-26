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
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicReference;


import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The limits of a match against a pattern of a schema (GDR-FORMS-2): whatever the pattern and the text, a match ends
 * after a number of reads that grows with the length of the text, and a match that needs more is a violation at the
 * field, also where the schema negates the pattern or offers an alternative to it.
 */
@EnableGeneratorController
@DisplayName("Limits of a pattern (GDR-FORMS-2)")
class PatternLimitsTest {

    /** Far above what a bounded match takes; an unbounded one of these tests runs for minutes. */
    private static final Duration HANGS = Duration.ofSeconds(20);

    private static final String UNANCHORED = "[^@\\\\s]+@[^@\\\\s]+";

    private final SchemaValidator validator = new SchemaValidator();

    private static FormSchema schema(String keywords) {
        return SchemaValidatorTest.schema(
                "{ \"$schema\": \"https://json-schema.org/draft/2020-12/schema\", " + keywords + " }");
    }

    private static FormSchema ofProperty(String subSchema) {
        return schema("\"properties\": { \"field\": " + subSchema + " }");
    }

    private static String letters(int length) {
        return Generators.letterStrings(1, 1).next().repeat(length);
    }

    private ValidationResult validate(FormSchema schema, Map<String, @Nullable Object> data) {
        return assertTimeoutPreemptively(HANGS, () -> validator.validate(schema, data), "the validation ends");
    }

    private static void assertRefused(String pointer, String message, @Nullable ValidationResult result) {
        var invalid = assertInstanceOf(ValidationResult.Invalid.class, result, "the data is refused");
        assertEquals(List.of(new Violation(pointer, message)), invalid.violations(), "at the field, with the limit");
    }

    @ParameterizedTest(name = "{0} letters under {1}")
    @CsvSource({
            "3000000, [^@\\\\s]+@[^@\\\\s]+",
            "3000000, ^(\\\\w|[ -])+$",
            "4097,    ^[a-zA-Z]+$"
    })
    @DisplayName("GDR-FORMS-2: a text above the length a pattern is matched against is a violation at the field")
    void textTooLong(int length, String pattern) {
        var result = validate(ofProperty("{ \"pattern\": \"" + pattern + "\" }"), Map.of("field", letters(length)));

        assertRefused("/field", "must have at most 4096 characters to be matched against the pattern of the schema",
                result);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"^(\\\\w+\\\\s?){1,50}$", "^\\\\w*\\\\w*\\\\w*\\\\w*\\\\w*!$"})
    @DisplayName("GDR-FORMS-2: a match that reads its text too often is a violation at the field")
    void matchTooCostly(String pattern) {
        var result = validate(ofProperty("{ \"pattern\": \"" + pattern + "\" }"), Map.of("field", "a".repeat(200) + "?"));

        assertRefused("/field", MatchBudget.TOO_COSTLY, result);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "{ \"not\": { \"pattern\": \"^(\\\\w+\\\\s?){1,50}$\" } }",
            "{ \"anyOf\": [ { \"pattern\": \"^(\\\\w+\\\\s?){1,50}$\" }, { \"type\": \"string\" } ] }",
            "{ \"if\": { \"pattern\": \"^(\\\\w+\\\\s?){1,50}$\" }, \"then\": false }",
            "{ \"$ref\": \"#/$defs/costly\" }"
    })
    @DisplayName("GDR-FORMS-2: a match that was not decided never passes, also where the schema would accept a text that does not match")
    void undecidedNeverPasses(String subSchema) {
        var schema = schema("\"$defs\": { \"costly\": { \"pattern\": \"^(\\\\w+\\\\s?){1,50}$\" } }, "
                + "\"properties\": { \"field\": " + subSchema + " }");

        assertRefused("/field", MatchBudget.TOO_COSTLY, validate(schema, Map.of("field", "a".repeat(200) + "?")));
    }

    @Test
    @DisplayName("GDR-FORMS-2: a text of the longest length passes under an unanchored pattern and under a character class")
    void longestTextPasses() {
        var unanchored = ofProperty("{ \"pattern\": \"" + UNANCHORED + "\" }");
        var characters = ofProperty("{ \"pattern\": \"^[\\\\w -]+$\" }");
        var half = letters(MatchBudget.MAX_LENGTH / 2 - 1);

        assertAll(
                () -> assertEquals(new ValidationResult.Valid(), validate(unanchored, Map.of("field", half + "@" + half)),
                        "a long address matches"),
                () -> assertEquals(new ValidationResult.Valid(),
                        validate(characters, Map.of("field", letters(MatchBudget.MAX_LENGTH))), "a long text of words"));
    }

    @Test
    @DisplayName("GDR-FORMS-2: a match that needs more stack than its thread has is a violation at the field")
    void matchTooDeep() throws Exception {
        var group = ofProperty("{ \"pattern\": \"^(\\\\w|[ -])+$\" }");
        Map<String, @Nullable Object> data = Map.of("field", letters(MatchBudget.MAX_LENGTH));
        var result = new AtomicReference<ValidationResult>();
        var thread = new Thread(null, () -> result.set(validator.validate(group, data)), "small", 256 * 1024L);

        thread.start();
        thread.join(HANGS);

        assertRefused("/field", MatchBudget.TOO_COSTLY, result.get());
    }

    @Test
    @DisplayName("GDR-FORMS-2: many texts under a pattern that reads each once stay within the budget of the document")
    void manyTextsPass() {
        var schema = schema("\"additionalProperties\": { \"pattern\": \"^[a-z]+(-[a-z]+)*$\" }");
        Map<String, @Nullable Object> data = new HashMap<>();
        for (int field = 0; field < 700; field++) {
            data.put("f" + field, "ab".repeat(2000));
        }

        assertEquals(new ValidationResult.Valid(), validate(schema, data), "each text adds to the budget");
    }

    @Test
    @DisplayName("GDR-FORMS-2: many texts that are costly together are refused, so the document as a whole is bounded")
    void budgetOfTheDocument() {
        var schema = schema("\"additionalProperties\": { \"pattern\": \"" + UNANCHORED + "\" }");
        Map<String, @Nullable Object> data = new TreeMap<>();
        for (int field = 0; field < 700; field++) {
            data.put("f" + (1000 + field), letters(MatchBudget.MAX_LENGTH));
        }

        var invalid = assertInstanceOf(ValidationResult.Invalid.class, validate(schema, data), "refused");

        assertTrue(invalid.violations().contains(new Violation("/f1699", MatchBudget.TOO_COSTLY)),
                "the last field is not matched any more");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "\"patternProperties\": { \"^(\\\\w+\\\\s?){1,50}$\": { \"type\": \"string\" } }",
            "\"patternProperties\": { \"^(\\\\w+\\\\s?){1,50}$\": { \"type\": \"string\" } }, \"additionalProperties\": false",
            "\"propertyNames\": { \"pattern\": \"^(\\\\w+\\\\s?){1,50}$\" }"
    })
    @DisplayName("GDR-FORMS-2: a property name that is too costly to match is a violation at the object that holds it")
    void propertyName(String keywords) {
        var result = validate(schema(keywords), Map.of("a".repeat(200) + "?", "x"));

        assertRefused("", MatchBudget.TOO_COSTLY, result);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "\"patternProperties\": { \"^(\\\\w+\\\\s?){1,50}$\": { \"required\": [\"a\"] } }",
            "\"patternProperties\": { \"^(\\\\w+\\\\s?){1,50}$\": true }, \"unevaluatedProperties\": { \"required\": [\"a\"] }"
    })
    @DisplayName("GDR-FORMS-2: the check of the mandatory fields refuses such a name the same way")
    void propertyNameOfTheMandatoryFields(String keywords) {
        var schema = schema(keywords);
        Map<String, @Nullable Object> data = Map.of("a".repeat(200) + "?", Map.of());

        var result = assertTimeoutPreemptively(HANGS, () -> validator.required(schema, data), "the check ends");

        assertRefused("", MatchBudget.TOO_COSTLY, result);
    }

    @Test
    @DisplayName("GDR-FORMS-21: a name that is too costly to match counts as selected, so its value counts as personal data")
    void undecidedNameIsPersonal() {
        var schema = schema("\"patternProperties\": { \"^(\\\\w+\\\\s?){1,50}$\": { \"gdr-personal\": true } }");
        Map<String, @Nullable Object> data = Map.of("a".repeat(200) + "?", "x");

        var fields = assertTimeoutPreemptively(HANGS, () -> schema.personalFields(data), "the lookup ends");

        assertEquals(List.of(""), fields, "found, at the object that holds the key");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"additionalProperties", "unevaluatedProperties"})
    @DisplayName("GDR-FORMS-21: a name that cannot be matched may be one of the other keys, so a mark on those still covers its value")
    void undecidedNameKeepsTheOtherKeys(String keyword) {
        var schema = schema("\"patternProperties\": { \"^t_\": { \"format\": \"gdr-tag\" } }, \"" + keyword
                + "\": { \"gdr-personal\": true }");
        var tooLong = "p".repeat(MatchBudget.MAX_LENGTH + 1);

        var found = schema.fields(Map.of(tooLong, "catalogs/topic/a"));
        var matched = schema.fields(Map.of("t_a", "catalogs/topic/b"));

        assertAll(
                () -> assertEquals(List.of(""), found.personal(), "found, at the object that holds the key"),
                () -> assertEquals(List.of(), found.tags(), "and not read as a tag"),
                () -> assertEquals(List.of(), matched.personal(), "a key that matches is none of the others"),
                () -> assertEquals(List.of("catalogs/topic/b"), matched.tags(), "and a tag"));
    }
}
