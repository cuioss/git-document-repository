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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;
import java.util.stream.Stream;


import de.cuioss.git.document.store.StoreOutcome;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The names a configuration keeps for the application and for the library: {@code kinds.yaml} accepts a key that
 * starts with {@code x-} in the root, in a kind, in {@code numbering} and in {@code attachments} and reads none
 * (GDR-FORMS-1), every other unknown key staying {@code MALFORMED}; and a schema keeps the prefix {@code gdr-} for
 * the library (GDR-FORMS-2): a keyword and a {@code format} with the prefix that the library does not define are
 * {@code MALFORMED} at load, while a property may be named with it and a value may hold it.
 * <p>
 * The files, the keys and the details are the contract and kept as literals.
 */
@DisplayName("The names of a configuration (GDR-FORMS-1, GDR-FORMS-2)")
class ConfigurationNamesTest {

    private static final String PATH = "schemas/item.schema.json";

    /** A per-document kind with attachments and a numbered kind, without a key of the application. */
    private static final String KINDS = """
            kinds:
              - id: item
                repository: register
                collection: items
                schema: schemas/item.schema.json
                template: templates/item.adoc.tpl
                workflow: workflows/approval.yaml
                attachments: { max-size: 1024 }
              - id: entry
                repository: register
                collection: entries
                schema: schemas/entry.schema.json
                workflow: workflows/approval.yaml
                numbering: { prefix: R-, digits: 3 }
            """;

    /** {@link #KINDS} with a key of the application in the root, in each kind, in the numbering and the attachments. */
    private static final String WITH_APPLICATION_KEYS = """
            x-generated-by: { tool: admin-ui, revision: 7 }
            kinds:
              - id: item
                x-label: Item
                repository: register
                collection: items
                schema: schemas/item.schema.json
                template: templates/item.adoc.tpl
                workflow: workflows/approval.yaml
                attachments: { max-size: 1024, x-accept: [pdf, png] }
              - id: entry
                repository: register
                collection: entries
                schema: schemas/entry.schema.json
                workflow: workflows/approval.yaml
                numbering: { prefix: R-, digits: 3, x-first: 100 }
                x-icon:
            """;

    @TempDir
    Path temp;

    private FormsResult<KindConfiguration> load(String name, String yaml) throws IOException {
        Path directory = Files.createDirectories(temp.resolve(name));
        Files.writeString(directory.resolve(KindConfiguration.FILE), yaml);
        return KindConfiguration.fromDirectory(directory);
    }

    @Test
    @DisplayName("GDR-FORMS-1: kinds.yaml accepts a key starting with x- at the root, in a kind, in numbering and in"
            + " attachments, and reads none")
    void applicationKeysAreAccepted() throws Exception {
        var plain = load("plain", KINDS);
        var extended = load("extended", WITH_APPLICATION_KEYS);

        assertAll(
                () -> assertTrue(extended.isOk(), () -> "loaded: " + extended.detail()),
                () -> assertEquals(Objects.requireNonNull(plain.value()).kinds(),
                        Objects.requireNonNull(extended.value()).kinds(),
                        "the kinds of the file without the keys: no key of the application is read"));
    }

    static Stream<Arguments> unknownKeys() {
        return Stream.of(
                Arguments.of("the root", WITH_APPLICATION_KEYS.replace("x-generated-by:", "generated-by:"),
                        "kinds.yaml: the root: unknown key"),
                Arguments.of("a kind", WITH_APPLICATION_KEYS.replace("x-label:", "label:"),
                        "kinds.yaml: kinds[0]: unknown key"),
                Arguments.of("attachments", WITH_APPLICATION_KEYS.replace("x-accept:", "accept:"),
                        "kinds.yaml: kinds[0].attachments: unknown key"),
                Arguments.of("numbering", WITH_APPLICATION_KEYS.replace("x-first:", "first:"),
                        "kinds.yaml: kinds[1].numbering: unknown key"),
                Arguments.of("a kind, with the prefix in upper case",
                        WITH_APPLICATION_KEYS.replace("x-icon:", "X-icon:"), "kinds.yaml: kinds[1]: unknown key"),
                Arguments.of("a kind, with the prefix alone and no hyphen",
                        WITH_APPLICATION_KEYS.replace("x-icon:", "xicon:"), "kinds.yaml: kinds[1]: unknown key"));
    }

    @ParameterizedTest(name = "GDR-FORMS-1: another unknown key in {0} stays MALFORMED")
    @MethodSource("unknownKeys")
    void otherUnknownKeyIsRefused(String where, String yaml, String detail) throws Exception {
        var loaded = load("refused", yaml);

        assertAll(
                () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.MALFORMED), loaded.outcome(), "refused"),
                () -> assertEquals(detail, loaded.detail(), "the file, the key path and the rule, no key"));
    }

    private static FormsResult<FormSchema> parse(String schema) {
        return FormSchema.parse(PATH, bytes(schema));
    }

    static Stream<Arguments> reservedNames() {
        String keyword = "a keyword with the prefix gdr- that the library does not define";
        String format = "format: a value with the prefix gdr- that the library does not define";
        return Stream.of(
                Arguments.of("a misspelt keyword on a property",
                        "{ \"properties\": { \"title\": { \"type\": \"string\", \"gdr-titel\": true } } }", keyword),
                Arguments.of("a misspelt keyword at the root",
                        "{ \"type\": \"object\", \"gdr-spilt\": true }", keyword),
                Arguments.of("a misspelt keyword in a nested schema",
                        "{ \"properties\": { \"rows\": { \"type\": \"array\", \"items\": { \"type\": \"object\","
                                + " \"gdr-splits\": true } } } }", keyword),
                Arguments.of("a misspelt keyword in a schema only a reference selects",
                        "{ \"properties\": { \"title\": { \"$ref\": \"#/x\" } },"
                                + " \"x\": { \"type\": \"string\", \"gdr-Title\": true } }", keyword),
                Arguments.of("a misspelt format on a property",
                        "{ \"properties\": { \"owner\": { \"type\": \"string\", \"format\": \"gdr-persn\" } } }",
                        format),
                Arguments.of("a misspelt format in a definition a property references",
                        "{ \"$defs\": { \"link\": { \"type\": \"string\", \"format\": \"gdr-links\" } },"
                                + " \"properties\": { \"related\": { \"$ref\": \"#/$defs/link\" } } }", format));
    }

    @ParameterizedTest(name = "GDR-FORMS-2: {0} is MALFORMED at load")
    @MethodSource("reservedNames")
    void unknownReservedNameIsRefused(String where, String schema, String problem) {
        var parsed = parse(schema);

        assertAll(
                () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.MALFORMED), parsed.outcome(), "refused"),
                () -> assertEquals(PATH + ": " + problem, parsed.detail(), "the file and the rule"),
                () -> assertFalse(Stream.of("titel", "spilt", "splits", "persn", "links").anyMatch(
                        Objects.requireNonNull(parsed.detail())::contains), "nothing of the schema is quoted"));
    }

    @Test
    @DisplayName("GDR-FORMS-2: a property named with gdr-, a value that holds it and the names the library defines"
            + " are accepted")
    void prefixOutsideKeywordsIsAccepted() {
        var named = parse("""
                { "type": "object",
                  "properties": { "gdr-note": { "type": "string" },
                                  "gdr-title": { "type": "string", "gdr-title": true },
                                  "gdr-format": { "type": "string", "format": "date" },
                                  "details": { "type": "object", "gdr-split": true,
                                               "properties": { "gdr-inner": { "type": "string" } } },
                                  "owner": { "type": "string", "format": "gdr-person" },
                                  "related": { "type": "string", "format": "gdr-link" },
                                  "choice": { "enum": [ { "gdr-unknown": 1 } ],
                                              "default": { "gdr-unknown": 1, "format": "gdr-unknown" } } },
                  "required": [ "gdr-note" ] }""");

        assertAll(
                () -> assertTrue(named.isOk(), () -> "accepted: " + named.detail()),
                () -> assertEquals("gdr-title", Objects.requireNonNull(named.value()).titleProperty().orElseThrow(),
                        "the property named like the keyword is the name field the keyword marks"));
    }
}
