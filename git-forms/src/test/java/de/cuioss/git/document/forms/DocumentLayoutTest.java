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

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;


import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.Ulid;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.TypedGenerator;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/**
 * The data layout (GDR-FORMS-3): the paths of a document and of an entry of a numbered kind, stored alike (fields,
 * split part below {@code parts/}, fragment, attached file, output) with the counter of a numbered kind, the refusal of
 * a name segment that is empty, holds a {@code /} or starts with {@code .}, the split of the data by
 * {@value FormSchema#SPLIT} and the join back.
 * <p>
 * Collections, ULIDs, names and numbers are generated; the file names {@code document.yaml}, {@code narrative},
 * {@code .counter} and the refused segments are the contract and kept as literals. The schema is that of
 * {@link SchemaValidatorTest}, whose property {@code details} is split.
 */
@EnableGeneratorController
@DisplayName("DocumentLayout (GDR-FORMS-3)")
class DocumentLayoutTest {

    private static final TypedGenerator<String> NAMES =
            Generators.uniqueValues(Generators.strings("abcdefghijklmnopqrstuvwxyz0123456789", 8, 20));

    /** The segments every check refuses. */
    private static final List<String> REFUSED = List.of("", "a/b", ".hidden", ".", "..", "/");

    private static String name() {
        return NAMES.next();
    }

    private static Kind perDocument(String collection) {
        return new Kind(name(), name(), collection, name(), name(), name(), null);
    }

    private static Kind numbered(String collection) {
        return new Kind(name(), name(), collection, name(), null, name(), new Numbering("R-", 3));
    }

    private static Kind numberedWithTemplate(String collection) {
        return new Kind(name(), name(), collection, name(), name(), name(), new Numbering("R-", 3));
    }

    private static DocumentLayout layout(Kind kind) {
        return new DocumentLayout(kind, SchemaValidatorTest.schema(SchemaValidatorTest.SCHEMA));
    }

    private static <T> void assertInvalid(String argument, FormsResult<T> result) {
        assertEquals(FormsResult.of(FormsOutcome.INVALID, argument + ": not a name segment"), result,
                "the " + argument + " is refused, naming the argument");
    }

    @Nested
    @DisplayName("Paths")
    class Paths {

        @Test
        @DisplayName("GDR-FORMS-3: a document stores its data, parts, fragments and files under <collection>/<id>/")
        void documentPaths() {
            var collection = name();
            var ulid = name();
            var fragment = name();
            var layout = layout(perDocument(collection));

            assertAll(
                    () -> assertEquals(FormsResult.ok(collection + "/" + ulid), layout.directory(ulid),
                            "the directory of the document"),
                    () -> assertEquals(FormsResult.ok(collection + "/" + ulid + "/document.yaml"), layout.document(ulid),
                            "the structured fields"),
                    () -> assertEquals(FormsResult.ok(collection + "/" + ulid + "/narrative/" + fragment + ".adoc"),
                            layout.narrative(ulid, fragment), "a free-text fragment"),
                    () -> assertEquals(FormsResult.ok(collection + "/" + ulid + "/parts/details.yaml"),
                            layout.part(ulid, "details"), "a split part, below parts/"));
        }

        @Test
        @DisplayName("GDR-FORMS-3: an entry of a numbered kind is a directory like a document, beside <collection>/.counter")
        void numberedPaths() {
            var collection = name();
            var number = "R-" + Generators.integers(100, 999).next();
            var fragment = name();
            var layout = layout(numberedWithTemplate(collection));

            assertAll(
                    () -> assertEquals(FormsResult.ok(collection + "/" + number), layout.directory(number),
                            "the directory of the entry"),
                    () -> assertEquals(FormsResult.ok(collection + "/" + number + "/document.yaml"),
                            layout.document(number), "the structured fields of the entry"),
                    () -> assertEquals(FormsResult.ok(collection + "/" + number + "/parts/details.yaml"),
                            layout.part(number, "details"), "a split part of the entry"),
                    () -> assertEquals(FormsResult.ok(collection + "/" + number + "/narrative/" + fragment + ".adoc"),
                            layout.narrative(number, fragment), "a free-text fragment of the entry"),
                    () -> assertEquals(FormsResult.ok(collection + "/" + number + "/report.adoc"),
                            layout.output(number), "the generated output of the entry"),
                    () -> assertEquals(collection + "/.counter", layout.counter(), "the counter file"),
                    () -> assertEquals(collection + "/.closed", layout.closed(), "the closing record"));
        }

        @Test
        @DisplayName("GDR-FORMS-3: an attached file is <collection>/<id>/files/<ulid>.<ext>, without a name of the user")
        void filePaths() {
            var collection = name();
            var id = name();
            var attachment = Ulid.next();
            var layout = layout(perDocument(collection));

            assertAll(
                    () -> assertEquals(FormsResult.ok(collection + "/" + id + "/files/" + attachment + ".pdf"),
                            layout.file(id, attachment, "pdf"), "with its extension"),
                    () -> assertEquals(FormsResult.ok(collection + "/" + id + "/files/" + attachment),
                            layout.file(id, attachment, null), "without an extension"),
                    () -> assertEquals(FormsResult.of(FormsOutcome.INVALID, "attachment: not a ULID"),
                            layout.file(id, name(), "pdf"), "an attachment that is no ULID names the argument"),
                    () -> assertAll(Stream.of("", "PDF", "tar.gz", "a/b", "abcdefghijk", "p df").<Executable>map(
                            extension -> () -> assertEquals(FormsResult.of(FormsOutcome.INVALID,
                                            "extension: not one to ten characters of [a-z0-9]"),
                                    layout.file(id, attachment, extension), "extension '" + extension + "'"))),
                    () -> assertInvalid("id", layout.file("a/b", attachment, "pdf")));
        }

        @Test
        @DisplayName("GDR-FORMS-4: the generated output is <collection>/<id>/report.adoc for a kind with a template")
        void outputPaths() {
            var collection = name();
            var ulid = name();
            var number = "R-" + Generators.integers(100, 999).next();
            var perDocument = layout(perDocument(collection));
            var numbered = layout(numberedWithTemplate(collection));
            var withoutTemplate = layout(numbered(collection));

            assertAll(
                    () -> assertEquals(FormsResult.ok(collection + "/" + ulid + "/report.adoc"), perDocument.output(ulid),
                            "the output of a document"),
                    () -> assertEquals(FormsResult.ok(collection + "/" + number + "/report.adoc"),
                            numbered.output(number), "the output of an entry"),
                    () -> assertTrue(perDocument.hasOutput(), "a per-document kind has a template"),
                    () -> assertFalse(withoutTemplate.hasOutput(), "a numbered kind may have none"),
                    () -> assertThrows(IllegalStateException.class, () -> withoutTemplate.output(number),
                            "a kind without a template has no output"));
        }

        @Test
        @DisplayName("GDR-FORMS-3: a segment that is empty, holds a slash or starts with a dot is INVALID")
        void refusedSegments() {
            var perDocument = layout(perDocument(name()));
            var numbered = layout(numberedWithTemplate(name()));
            var valid = name();

            assertAll(REFUSED.stream().<Executable>map(segment -> () -> assertAll("segment '" + segment + "'",
                    () -> assertInvalid("id", perDocument.directory(segment)),
                    () -> assertInvalid("id", perDocument.document(segment)),
                    () -> assertInvalid("id", perDocument.narrative(segment, valid)),
                    () -> assertInvalid("name", perDocument.narrative(valid, segment)),
                    () -> assertInvalid("id", perDocument.part(segment, "details")),
                    () -> assertInvalid("id", perDocument.output(segment)),
                    () -> assertInvalid("id", numbered.document(segment)),
                    () -> assertInvalid("id", numbered.output(segment)))));
        }

        @Test
        @DisplayName("GDR-FORMS-3: a part of a property that is not split is INVALID")
        void notSplitProperty() {
            var layout = layout(perDocument(name()));

            assertAll(Stream.of("title", "tags", name()).<Executable>map(
                    property -> () -> assertInvalid("property", layout.part(name(), property))));
        }

        @Test
        @DisplayName("GDR-FORMS-3: only a numbered kind has a counter")
        void counterOfANumberedKindOnly() {
            var perDocument = layout(perDocument(name()));

            assertAll(
                    () -> assertThrows(IllegalStateException.class, perDocument::counter,
                            "a per-document kind has no counter"),
                    () -> assertThrows(IllegalStateException.class, perDocument::closed,
                            "and no closing record"));
        }

        @Test
        @DisplayName("GDR-FORMS-3: a collection that is no name segment is refused")
        void refusedCollection() {
            var schema = SchemaValidatorTest.schema(SchemaValidatorTest.SCHEMA);

            assertAll(REFUSED.stream().<Executable>map(collection -> {
                var kind = perDocument(collection);
                return () -> assertThrows(IllegalArgumentException.class, () -> new DocumentLayout(kind, schema),
                        "collection '" + collection + "'");
            }));
        }

        @Test
        @DisplayName("GDR-FORMS-3: a split property named document is a part like any other, below parts/")
        void splitPropertyNamedDocument() {
            var kind = perDocument(name());
            var schema = SchemaValidatorTest.schema("""
                    { "properties": { "document": { "type": "object", "gdr-split": true } } }
                    """);
            var ulid = name();

            var layout = new DocumentLayout(kind, schema);

            assertAll(
                    () -> assertEquals(FormsResult.ok(kind.collection() + "/" + ulid + "/parts/document.yaml"),
                            layout.part(ulid, "document"), "the part does not meet the file of the document"),
                    () -> assertEquals(FormsResult.ok(kind.collection() + "/" + ulid + "/document.yaml"),
                            layout.document(ulid), "which stays where it is"));
        }

        @Test
        @DisplayName("GDR-FORMS-3: a split property that is no name segment is refused")
        void splitPropertyNoSegment() {
            var kind = perDocument(name());
            var schema = SchemaValidatorTest.schema("""
                    { "properties": { "details/summary": { "type": "object", "gdr-split": true } } }
                    """);

            var refused = assertThrows(IllegalArgumentException.class, () -> new DocumentLayout(kind, schema),
                    "the part has no path");
            assertEquals("gdr-split: a split property that is no name segment", refused.getMessage(),
                    "the reason names no value");
        }

        @Test
        @DisplayName("GDR-FORMS-3: an index contributor reads every file of a document but an attached one")
        void attachedFilesAreNotRead() {
            var collection = name();
            var id = name();
            var layout = layout(perDocument(collection));
            var attached = collection + "/" + id + "/files/" + Ulid.next() + ".pdf";

            assertAll(
                    () -> assertFalse(layout.isRead(attached), "an attached file is not read"),
                    () -> assertTrue(layout.isRead(collection + "/" + id + "/document.yaml"), "the fields are"),
                    () -> assertTrue(layout.isRead(collection + "/" + id + "/parts/files.yaml"), "a part is"),
                    () -> assertTrue(layout.isRead(collection + "/" + id + "/narrative/files/" + name() + ".adoc"),
                            "a directory named files elsewhere in the document is"),
                    () -> assertTrue(layout.isRead(collection + "/files/" + name()),
                            "a document whose id is files is"),
                    () -> assertTrue(layout.isRead(name() + "/" + id + "/files/" + name()),
                            "a path of another collection is left to its contributor"));
        }

        @Test
        @DisplayName("GDR-FORMS-3: the reserved directory is <collection>/<id>/gdr, and an index contributor reads the"
                + " status of the document there and no other file of it")
        void reservedDirectoryIsNotRead() {
            var collection = name();
            var id = name();
            var layout = layout(perDocument(collection));
            var directory = collection + "/" + id;

            assertAll(
                    () -> assertEquals(directory + "/gdr", layout.reserved(id).value(), "its path"),
                    () -> assertEquals(FormsOutcome.INVALID, layout.reserved("a/b").outcome(), "an id of two segments"),
                    () -> assertTrue(layout.isRead(directory + "/gdr/status.yaml"), "the status of the document is"),
                    () -> assertEquals(directory + "/gdr/status.yaml",
                            DocumentStatus.path(directory + "/document.yaml"), "its path, beside the file it belongs to"),
                    () -> assertFalse(layout.isRead(directory + "/gdr/status.yaml/" + name()), "a file below its path"),
                    () -> assertFalse(layout.isRead(directory + "/gdr/" + name() + "/status.yaml"),
                            "a file of its name deeper"),
                    () -> assertFalse(layout.isRead(directory + "/gdr/" + name() + ".yaml"), "another file of it"),
                    () -> assertFalse(layout.isRead(directory + "/gdr/" + name() + "/" + name()), "a file deeper"),
                    () -> assertFalse(layout.isRead(directory + "/gdr"), "a file at its place"),
                    () -> assertTrue(layout.isRead(directory + "/gdr.yaml"), "a file whose name starts with it is"),
                    () -> assertTrue(layout.isRead(directory + "/parts/gdr.yaml"), "a part of its name is"),
                    () -> assertTrue(layout.isRead(directory + "/narrative/gdr/" + name() + ".adoc"),
                            "a directory of its name elsewhere in the document is"),
                    () -> assertTrue(layout.isRead(collection + "/gdr/document.yaml"),
                            "the fields of a document whose id is its name are"),
                    () -> assertFalse(layout.isRead(collection + "/gdr/gdr/" + name()),
                            "the reserved directory of that document is not"),
                    () -> assertTrue(layout.isRead(collection + "/gdr/gdr/status.yaml"),
                            "the status of that document is"));
        }

        @Test
        @DisplayName("GDR-FORMS-3: a path is reserved below <directory>/gdr and at its place, and nowhere else")
        void reservedPaths() {
            var directory = name() + "/" + name();
            var file = directory + "/gdr/" + name();
            var files = new LinkedHashMap<String, String>();
            files.put(directory + "/document.yaml", "a");
            files.put(file, "b");
            var beside = directory + "/gdrx/" + name();
            files.put(beside, "c");

            assertAll(
                    () -> assertTrue(DocumentLayout.isReserved(file, directory), "a file of it"),
                    () -> assertTrue(DocumentLayout.isReserved(directory + "/gdr", directory), "a file at its place"),
                    () -> assertFalse(DocumentLayout.isReserved(beside, directory),
                            "a directory whose name starts with it"),
                    () -> assertFalse(DocumentLayout.isReserved(directory + "/GDR/" + name(), directory),
                            "another case is another name in a Git tree"),
                    () -> assertFalse(DocumentLayout.isReserved(directory + "/files/gdr/" + name(), directory),
                            "a directory of its name deeper"),
                    () -> assertFalse(DocumentLayout.isReserved("gdr/" + name(), directory), "outside the document"),
                    () -> assertEquals(List.of(directory + "/document.yaml", beside),
                            List.copyOf(DocumentLayout.content(files, directory).keySet()), "the content files"));
        }
    }

    @Nested
    @DisplayName("Split and join")
    class SplitAndJoin {

        private Map<String, @Nullable Object> data() {
            Map<String, @Nullable Object> data = new LinkedHashMap<>();
            data.put("title", name());
            data.put("details", new LinkedHashMap<>(Map.of("reason", name())));
            data.put("owner", name());
            return data;
        }

        @Test
        @DisplayName("GDR-FORMS-3: a property marked gdr-split becomes a part, and the join restores the data")
        void splitAndJoin() {
            var layout = layout(perDocument(name()));
            var data = data();

            var split = layout.split(data);
            var joined = layout.join(split.document(), split.parts());

            assertAll(
                    () -> assertEquals(List.of("title", "owner"), List.copyOf(split.document().keySet()),
                            "the document keeps every other property in order"),
                    () -> assertEquals(Map.of("details", data.get("details")), split.parts(), "the split part"),
                    () -> assertEquals(FormsResult.ok(data), joined, "the join restores the data"));
        }

        @Test
        @DisplayName("GDR-FORMS-3: a split property that is no object, or absent, stays in the document")
        void notAnObject() {
            var layout = layout(perDocument(name()));
            var data = data();
            data.put("details", name());

            var split = layout.split(data);
            var withoutPart = layout.split(Map.of("title", name()));

            assertAll(
                    () -> assertEquals(data, split.document(), "the value stays in the document"),
                    () -> assertEquals(Map.of(), split.parts(), "no part"),
                    () -> assertEquals(Map.of(), withoutPart.parts(), "no part for an absent property"));
        }

        @Test
        @DisplayName("GDR-FORMS-3: a document that also holds a split part is MALFORMED, a foreign part is refused")
        void refusedJoin() {
            var layout = layout(perDocument(name()));
            Map<String, Map<String, ?>> part = Map.of("details", Map.of("reason", name()));
            Map<String, Map<String, ?>> foreign = Map.of("title", Map.of());
            Map<String, @Nullable Object> empty = Map.of();

            assertAll(
                    () -> assertEquals(FormsResult.passOn(StoreResult.of(StoreOutcome.MALFORMED,
                                    "document.yaml: holds a property that is stored as a part")),
                            layout.join(Map.of("details", Map.of()), part), "the part is held twice"),
                    () -> assertThrows(IllegalArgumentException.class, () -> layout.join(empty, foreign),
                            "a part of a property that is not split"));
        }

        @Test
        @DisplayName("GDR-FORMS-3: a part at the nesting limit, one level deeper once joined, is MALFORMED, not thrown")
        void partAtTheNestingLimit() {
            var layout = layout(perDocument(name()));
            Map<String, Map<String, ?>> atTheLimit = Map.of("details", nested(DataNode.MAX_DEPTH));
            Map<String, Map<String, ?>> belowTheLimit = Map.of("details", nested(DataNode.MAX_DEPTH - 1));
            Map<String, @Nullable Object> document = Map.of("title", name());

            assertAll(
                    () -> assertEquals(FormsResult.passOn(StoreResult.of(StoreOutcome.MALFORMED,
                                    "document.yaml: nested deeper than 128 levels, joined with its parts")),
                            layout.join(document, atTheLimit), "a part of 128 levels holds 129 once joined"),
                    () -> assertTrue(layout.join(document, belowTheLimit).isOk(),
                            "a part of 127 levels holds 128 once joined, the limit"));
        }

        /** A mapping of {@code depth} nested mappings, the outermost counting 1. */
        private static Map<String, ?> nested(int depth) {
            Map<String, Object> innermost = new LinkedHashMap<>();
            Map<String, Object> outer = innermost;
            for (int level = 1; level < depth; level++) {
                Map<String, Object> next = new LinkedHashMap<>();
                next.put("inner", outer);
                outer = next;
            }
            return outer;
        }

        @Test
        @DisplayName("GDR-FORMS-3: the split is a copy, unaffected by a later change of the data")
        void copy() {
            var layout = layout(perDocument(name()));
            var data = data();
            var split = layout.split(data);
            var document = split.document();
            var key = name();
            var value = name();

            data.clear();

            assertFalse(document.isEmpty(), "the split keeps its document");
            assertThrows(UnsupportedOperationException.class, () -> document.put(key, value),
                    "the document of a split is unmodifiable");
        }
    }

    @Test
    @DisplayName("GDR-GEN-3: a null argument is refused")
    void nullArguments() {
        var kind = perDocument(name());
        var layout = layout(kind);
        var schema = SchemaValidatorTest.schema(SchemaValidatorTest.SCHEMA);
        var ulid = name();
        Map<String, @Nullable Object> document = Map.of();
        Map<String, Map<String, ?>> parts = Map.of();
        Kind nullKind = nullValue();
        FormSchema nullSchema = nullValue();
        String nullText = nullValue();
        Map<String, @Nullable Object> nullDocument = nullValue();
        Map<String, Map<String, ?>> nullParts = nullValue();

        assertAll(
                () -> assertThrows(NullPointerException.class, () -> new DocumentLayout(nullKind, schema)),
                () -> assertThrows(NullPointerException.class, () -> new DocumentLayout(kind, nullSchema)),
                () -> assertThrows(NullPointerException.class, () -> layout.document(nullText)),
                () -> assertThrows(NullPointerException.class, () -> layout.narrative(ulid, nullText)),
                () -> assertThrows(NullPointerException.class, () -> layout.part(ulid, nullText)),
                () -> assertThrows(NullPointerException.class, () -> layout.split(nullDocument)),
                () -> assertThrows(NullPointerException.class, () -> layout.join(nullDocument, parts)),
                () -> assertThrows(NullPointerException.class, () -> layout.join(document, nullParts)));
    }

    /** Passes {@code null} where the signature forbids it, to exercise the null checks. */
    private static <T> @Nullable T nullValue() {
        return null;
    }
}
