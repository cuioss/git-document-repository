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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Stream;


import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.workflow.model.Instance;
import de.cuioss.workflow.model.UnitRef;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The status of a document (GDR-FORMS-3, GDR-FORMS-5): the file {@code gdr/status.yaml} holds the unit and the state,
 * a document without it is in the initial state, a file that cannot be decoded and a status the unit has no place for
 * are {@code MALFORMED}, and the file of the document holds no state of its own.
 * <p>
 * The path, the keys, the bound and the details are the contract and kept as literals; a marker stands for a value a
 * detail must not name.
 */
@DisplayName("The status of a document (GDR-FORMS-3, GDR-FORMS-5)")
class DocumentStatusTest {

    private static final String DOCUMENT = "items/A/document.yaml";

    private static final String STATUS = "items/A/gdr/status.yaml";

    private static final String KIND = "item";

    /** A value of a file that no detail may name. */
    private static final String MARKER = "zz-marker";

    private static final FormsResult.Outcome MALFORMED = new FormsResult.PassedOn(StoreOutcome.MALFORMED);

    private static final DocumentUnits UNITS = TestWorkflow.defaults().units();

    private static byte[] bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    private static Instance instance(String unit, int version, String state) {
        return new Instance(new UnitRef(unit, version), state, List.of());
    }

    private static <T> FormsResult<T> malformed(String detail) {
        return FormsResult.passOn(StoreResult.of(StoreOutcome.MALFORMED, detail));
    }

    /** The files of a commit: the file of the document and its status, each left out when {@code null}. */
    private static Function<String, Optional<byte[]>> files(@Nullable String document, @Nullable String status) {
        Map<String, byte[]> files = new LinkedHashMap<>();
        if (document != null) {
            files.put(DOCUMENT, bytes(document));
        }
        if (status != null) {
            files.put(STATUS, bytes(status));
        }
        return path -> Optional.ofNullable(files.get(path));
    }

    private static YamlDocumentCodec codec() {
        return new YamlDocumentCodec(DocumentTransitionsTest.schema());
    }

    /** The instance alone of what a status holds, or the refusal. */
    private static FormsResult<Instance> instance(FormsResult<DocumentStatus.Held> held) {
        return held.isOk() ? FormsResult.ok(Objects.requireNonNull(held.value()).instance())
                : new FormsResult<>(held.outcome(), null, held.detail());
    }

    private static byte[] encode(Instance instance) {
        return DocumentStatus.encode(new DocumentStatus.Held(instance, List.of()));
    }

    private static FormsResult<Instance> decode(byte[] content) {
        return instance(DocumentStatus.decode(content, STATUS));
    }

    private static FormsResult<Instance> read(@Nullable String document, @Nullable String status) {
        return instance(DocumentStatus.read(codec(), files(document, status), DOCUMENT, KIND, UNITS));
    }

    private static FormsResult<String> state(@Nullable String document, @Nullable String status) {
        return DocumentStatus.state(codec(), files(document, status), DOCUMENT, KIND, UNITS);
    }

    @Nested
    @DisplayName("File")
    class File {

        @Test
        @DisplayName("GDR-FORMS-3: the status lies in the reserved directory beside the file of the document")
        void path() {
            assertAll(
                    () -> assertEquals(STATUS, DocumentStatus.path(DOCUMENT), "from the file of the document"),
                    () -> assertEquals(STATUS, DocumentStatus.inDirectory("items/A"), "from its directory"),
                    () -> assertEquals("repository/items/R-001/gdr/status.yaml",
                            DocumentStatus.path("repository/items/R-001/document.yaml"), "of an entry below a path"));
        }

        @Test
        @DisplayName("GDR-FORMS-5: the status holds the unit with its version and the state, and is read back as written")
        void roundTrip() {
            var written = encode(instance("default", 1, "review"));

            assertAll(
                    () -> assertEquals("unit: default@1\nstate: review\n", new String(written, StandardCharsets.UTF_8),
                            "the unit and the state, no other key"),
                    () -> assertEquals(FormsResult.ok(instance("default", 1, "review")),
                            decode(written), "read back"),
                    () -> assertEquals(FormsResult.ok(instance("orders.intake", 12, "in-review")),
                            decode(encode(instance("orders.intake", 12, "in-review"))), "another unit, version and state"),
                    () -> assertEquals(FormsResult.ok(instance("default", 1, "review")),
                            decode(bytes("unit: default@1\nstate: review\ncalls: []\n")),
                            "no open call, named as the empty list"));
        }

        @Test
        @DisplayName("GDR-FORMS-20: the status holds the open review and the persons who saved, and is read back")
        void openReviewAndEditors() {
            var review = DocumentUnitsTest.units(IntegrityFixtures.REVIEWED).instanceIn("review");
            var held = new DocumentStatus.Held(review, List.of("p-author", "p-third"));

            var written = DocumentStatus.encode(held);

            assertAll(
                    () -> assertEquals("""
                            unit: default@1
                            state: asked
                            calls:
                              - unit: document.review@1
                                entry: review
                                state: review
                                args:
                                  approvals: 2
                            editors:
                              - p-author
                              - p-third
                            """, new String(written, StandardCharsets.UTF_8), "the form of the file"),
                    () -> assertEquals(FormsResult.ok(held), DocumentStatus.decode(written, STATUS), "read back"),
                    () -> assertEquals("review", held.state(), "the state of the document"));
        }

        @Test
        @DisplayName("GDR-FORMS-20: a document in the calling state follows the unit when it adds, drops or changes the"
                + " call of the review")
        void callOfTheReviewChanged() {
            var asked = DocumentUnitsTest.units(IntegrityFixtures.REVIEWED);
            var askedOnce = DocumentUnitsTest.units(IntegrityFixtures.REVIEWED_ONCE);
            var without = DocumentUnitsTest.units(IntegrityFixtures.WORKFLOW);
            byte[] plain = encode(without.instanceIn("review"));
            byte[] once = encode(askedOnce.instanceIn("review"));

            assertAll(
                    () -> assertEquals(FormsResult.ok(asked.instanceIn("review")),
                            instance(DocumentStatus.of(Optional.of(plain), STATUS, asked)), "the call is added"),
                    () -> assertEquals(FormsResult.ok(without.instanceIn("review")),
                            instance(DocumentStatus.of(Optional.of(once), STATUS, without)), "the call is dropped"),
                    () -> assertEquals(FormsResult.ok(asked.instanceIn("review")),
                            instance(DocumentStatus.of(Optional.of(once), STATUS, asked)), "two approvals, not one"));
        }

        @Test
        @DisplayName("GDR-FORMS-20: a status with another open call, or in the state of the review alone, has no place")
        void otherOpenCall() {
            var units = DocumentUnitsTest.units(IntegrityFixtures.REVIEWED);

            assertAll(Stream.of("""
                            unit: default@1
                            state: asked
                            """, """
                            unit: default@1
                            state: other
                            calls:
                              - { unit: document.review@1, entry: review, state: review, args: { approvals: 2 } }
                            """, """
                            unit: default@1
                            state: asked
                            calls:
                              - { unit: other@1, entry: review, state: review, args: {} }
                            """)
                    .map(status -> () -> assertEquals(malformed("state: not declared by the workflow"),
                            instance(DocumentStatus.of(Optional.of(bytes(status)), STATUS, units)), status)));
        }

        static Stream<Arguments> undecodable() {
            return Stream.of(
                    Arguments.of("no mapping", "- " + MARKER + "\n",
                            STATUS + ": line 1, column 1: a status that is not a mapping"),
                    Arguments.of("an unknown key", "unit: default@1\nstate: review\nnote: " + MARKER + "\n",
                            STATUS + ": unknown key"),
                    Arguments.of("no unit", "state: review\n", STATUS + ": unit: not <id>@<version>"),
                    Arguments.of("a unit without a version", "unit: " + MARKER + "\nstate: review\n",
                            STATUS + ": unit: not <id>@<version>"),
                    Arguments.of("a unit without an id", "unit: \"@1\"\nstate: review\n",
                            STATUS + ": unit: not <id>@<version>"),
                    Arguments.of("a version that is no number", "unit: default@" + MARKER + "\nstate: review\n",
                            STATUS + ": unit: not <id>@<version>"),
                    Arguments.of("a version below 1", "unit: default@0\nstate: review\n",
                            STATUS + ": unit: not <id>@<version>"),
                    Arguments.of("a version with a leading zero", "unit: default@01\nstate: review\n",
                            STATUS + ": unit: not <id>@<version>"),
                    Arguments.of("a version with leading zeros", "unit: default@001\nstate: review\n",
                            STATUS + ": unit: not <id>@<version>"),
                    Arguments.of("a version beyond the range", "unit: default@12345678901\nstate: review\n",
                            STATUS + ": unit: not <id>@<version>"),
                    Arguments.of("a unit that is no string", "unit: 7\nstate: review\n",
                            STATUS + ": unit: not <id>@<version>"),
                    Arguments.of("no state", "unit: default@1\n", STATUS + ": state: not a non-blank string"),
                    Arguments.of("a state that is no string", "unit: default@1\nstate: [" + MARKER + "]\n",
                            STATUS + ": state: not a non-blank string"),
                    Arguments.of("a blank state", "unit: default@1\nstate: \" \"\n",
                            STATUS + ": state: not a non-blank string"),
                    Arguments.of("an open call", "unit: default@1\nstate: review\ncalls: [" + MARKER + "]\n",
                            STATUS + ": calls: not the open calls of a document"),
                    Arguments.of("two open calls", "unit: default@1\nstate: asked\ncalls:\n"
                            + "  - { unit: a@1, entry: e, state: s, args: {} }\n".repeat(2),
                            STATUS + ": calls: not the open calls of a document"),
                    Arguments.of("a call without its entry", """
                            unit: default@1
                            state: asked
                            calls:
                              - { unit: a@1, state: s, args: {} }
                            """,
                            STATUS + ": calls: not the open calls of a document"),
                    Arguments.of("an argument that is no number", "unit: default@1\nstate: asked\ncalls:\n"
                            + "  - { unit: a@1, entry: e, state: s, args: { approvals: " + MARKER + " } }\n",
                            STATUS + ": calls: not the open calls of a document"),
                    Arguments.of("editors that are no list", "unit: default@1\nstate: review\neditors: " + MARKER + "\n",
                            STATUS + ": editors: not a list of non-blank strings, each once"),
                    Arguments.of("an editor named twice", "unit: default@1\nstate: review\neditors: [" + MARKER + ", "
                            + MARKER + "]\n", STATUS + ": editors: not a list of non-blank strings, each once"),
                    Arguments.of("calls that are no list", "unit: default@1\nstate: review\ncalls: " + MARKER + "\n",
                            STATUS + ": calls: not the open calls of a document"));
        }

        @ParameterizedTest(name = "GDR-FORMS-5: a status with {0} is MALFORMED, naming the file and the rule")
        @MethodSource("undecodable")
        void undecodableRefused(String description, String content, String detail) {
            var decoded = decode(bytes(content));

            assertAll(
                    () -> assertEquals(MALFORMED, decoded.outcome(), description),
                    () -> assertTrue(Objects.requireNonNull(decoded.detail()).startsWith(STATUS + ": "),
                            "the detail names the file"),
                    () -> assertFalse(Objects.requireNonNull(decoded.detail()).contains(MARKER),
                            "the detail names no value (GDR-NFR-3)"),
                    () -> assertEquals(detail, decoded.detail(), "the rule"));
        }

        @Test
        @DisplayName("GDR-FORMS-5: a status that is not UTF-8 or above its bound is MALFORMED")
        void notTextOrTooLarge() {
            byte[] atBound = bytes("unit: default@1\nstate: review\n" + "#".repeat(DocumentStatus.MAX_BYTES - 30));
            byte[] aboveBound = bytes("unit: default@1\nstate: review\n" + "#".repeat(DocumentStatus.MAX_BYTES - 29));

            assertAll(
                    () -> assertEquals(65_536, DocumentStatus.MAX_BYTES, "the bound, which several hundred persons fit in"),
                    () -> assertEquals(malformed(STATUS + ": not UTF-8"),
                            decode(new byte[]{(byte) 0xC3, (byte) 0x28}), "not UTF-8"),
                    () -> assertEquals(DocumentStatus.MAX_BYTES, atBound.length, "a file at the bound"),
                    () -> assertEquals(FormsResult.ok(instance("default", 1, "review")),
                            decode(atBound), "is read"),
                    () -> assertEquals(malformed(STATUS + ": too large, more than 65536 bytes"),
                            decode(aboveBound), "one byte more is refused"));
        }
    }

    @Nested
    @DisplayName("Where a document stands")
    class Standing {

        @Test
        @DisplayName("GDR-FORMS-5: a document without a status is in the initial state of the unit")
        void noStatus() {
            assertAll(
                    () -> assertEquals(FormsResult.ok(instance("default", 1, "draft")), read("title: First\n", null),
                            "the unit in its start state"),
                    () -> assertEquals(FormsResult.ok(instance("default", 1, "draft")), read(null, null),
                            "also without the file of the document"),
                    () -> assertEquals(FormsResult.ok("draft"), state("title: First\n", null), "the state reported"),
                    () -> assertEquals(FormsResult.ok("draft"), DocumentStatus.stated(Optional.empty(), STATUS, UNITS),
                            "from no content"),
                    () -> assertEquals(FormsResult.ok(instance("default", 1, "draft")),
                            instance(DocumentStatus.of(Optional.empty(), STATUS, UNITS)), "the instance from no content"));
        }

        @Test
        @DisplayName("GDR-FORMS-5: the state is the one the status names, whatever a field named state holds")
        void statusNamesTheState() {
            String document = "title: First\nstate: Bavaria\ngdr:\n  kind: item\n";
            String status = "unit: default@1\nstate: review\n";

            assertAll(
                    () -> assertEquals(FormsResult.ok(instance("default", 1, "review")), read(document, status),
                            "the instance of the status"),
                    () -> assertEquals(FormsResult.ok("review"), state(document, status), "its state"),
                    () -> assertEquals(FormsResult.ok(instance("default", 1, "review")),
                            instance(DocumentStatus.of(Optional.of(bytes(status)), STATUS, UNITS)), "from the content"),
                    () -> assertEquals(FormsResult.ok("review"),
                            DocumentStatus.stated(Optional.of(bytes(status)), STATUS, UNITS), "the state from it"));
        }

        static Stream<Arguments> noPlace() {
            return Stream.of(
                    Arguments.of("a state the unit does not have", "unit: default@1\nstate: " + MARKER + "\n", MARKER),
                    Arguments.of("another unit with a state the unit does not have",
                            "unit: other@1\nstate: " + MARKER + "\n", MARKER),
                    Arguments.of("another unit with a state of the same name", "unit: other@1\nstate: review\n",
                            "?review"));
        }

        @ParameterizedTest(name = "GDR-FORMS-5: a status of {0} is MALFORMED for a step and an undeclared state for a reader")
        @MethodSource("noPlace")
        void statusWithoutAPlace(String description, String status, String reported) {
            var read = read("title: First\n", status);
            var stated = state("title: First\n", status);

            assertAll(
                    () -> assertEquals(malformed("state: not declared by the workflow"), read,
                            "the rule, neither the unit nor the state: " + description),
                    () -> assertEquals(read, instance(DocumentStatus.of(Optional.of(bytes(status)), STATUS, UNITS)),
                            "the same from the content"),
                    () -> assertEquals(FormsResult.ok(reported), stated, "a name the unit does not declare"),
                    () -> assertFalse(UNITS.states().contains(reported), "so the rule of the undeclared state answers"));
        }

        @Test
        @DisplayName("GDR-FORMS-5: a status of another version of the unit stays in a state the unit has")
        void otherVersionOfTheUnit() {
            String status = "unit: default@2\nstate: review\n";

            assertAll(
                    () -> assertEquals(FormsResult.ok(instance("default", 1, "review")), read("title: First\n", status),
                            "the instance in the version of the unit"),
                    () -> assertEquals(FormsResult.ok("review"), state("title: First\n", status), "its state"));
        }

        @Test
        @DisplayName("GDR-FORMS-5: a status that cannot be decoded is MALFORMED for a step and for a reader")
        void undecodableStatus() {
            String status = "unit: default@1\nstate: review\nnote: " + MARKER + "\n";

            assertAll(
                    () -> assertEquals(malformed(STATUS + ": unknown key"), read("title: First\n", status), "a step"),
                    () -> assertEquals(malformed(STATUS + ": unknown key"), state("title: First\n", status),
                            "a reader"),
                    () -> assertEquals(malformed(STATUS + ": unknown key"),
                            DocumentStatus.stated(Optional.of(bytes(status)), STATUS, UNITS), "from the content"));
        }
    }

    @Nested
    @DisplayName("The file of the document")
    class DocumentFile {

        static Stream<Arguments> refused() {
            return Stream.of(
                    Arguments.of("a state under the reserved key", "title: First\ngdr:\n  state: " + MARKER + "\n",
                            DocumentStatus.NO_STATE),
                    Arguments.of("a state beside the kind", "gdr:\n  kind: item\n  state: review\n",
                            DocumentStatus.NO_STATE),
                    Arguments.of("a reserved key that is no mapping", "gdr: " + MARKER + "\n", DocumentStatus.NO_STATE),
                    Arguments.of("another kind", "gdr:\n  kind: " + MARKER + "\n",
                            "gdr.kind: not the kind of the collection"));
        }

        @ParameterizedTest(name = "GDR-FORMS-3: a file of the document with {0} is MALFORMED, whatever the status holds")
        @MethodSource("refused")
        void refusedFile(String description, String document, String rule) {
            String status = "unit: default@1\nstate: review\n";

            assertAll(
                    () -> assertEquals(malformed(DOCUMENT + ": " + rule), read(document, status), description),
                    () -> assertEquals(malformed(DOCUMENT + ": " + rule), read(document, null), "without a status"),
                    () -> assertEquals(malformed(DOCUMENT + ": " + rule), state(document, status), "for a reader"));
        }

        @Test
        @DisplayName("GDR-FORMS-3: the detail of a file that holds a state names the key and the rule")
        void detailOfAStateOfItsOwn() {
            assertEquals("gdr: no mapping, or it holds state, which lies in the status", DocumentStatus.NO_STATE,
                    "the key and the rule, no value");
        }

        @Test
        @DisplayName("GDR-FORMS-3: a file of the document that cannot be decoded is MALFORMED, naming the file")
        void undecodableFile() {
            var read = read("title: [\n", "unit: default@1\nstate: review\n");
            var stated = state("title: [\n", null);

            assertAll(
                    () -> assertEquals(MALFORMED, read.outcome(), "a step"),
                    () -> assertTrue(Objects.requireNonNull(read.detail()).startsWith(DOCUMENT + ": "),
                            "the detail names the file"),
                    () -> assertEquals(read.detail(), stated.detail(), "a reader answers the same"));
        }

        @Test
        @DisplayName("GDR-FORMS-15: what refuses a decoded file is another kind first, then a state of its own")
        void refusal() {
            assertAll(
                    () -> assertEquals(Optional.empty(), DocumentStatus.refusal(Map.of("title", "First"), KIND),
                            "a file without the reserved key"),
                    () -> assertEquals(Optional.empty(),
                            DocumentStatus.refusal(Map.of("gdr", Map.of("kind", "item", "files", Map.of())), KIND),
                            "the kind of the collection and attached files"),
                    () -> assertEquals(Optional.of("gdr.kind: not the kind of the collection"),
                            DocumentStatus.refusal(Map.of("gdr", Map.of("kind", "invoice", "state", "review")), KIND),
                            "another kind"),
                    () -> assertEquals(Optional.of(DocumentStatus.NO_STATE),
                            DocumentStatus.refusal(Map.of("gdr", Map.of("kind", "item", "state", "review")), KIND),
                            "a state of its own"),
                    () -> assertEquals(Optional.of(DocumentStatus.NO_STATE),
                            DocumentStatus.refusal(Map.of("gdr", "text"), KIND), "a reserved key that is no mapping"));
        }

        @Test
        @DisplayName("GDR-FORMS-4: a template and a condition get the state under the reserved key of a copy")
        void withState() {
            Map<String, @Nullable Object> data = new LinkedHashMap<>();
            data.put("title", "First");
            data.put("gdr", Map.of("kind", "item"));

            var stated = DocumentStatus.withState(data, "review");

            assertAll(
                    () -> assertEquals(Map.of("title", "First", "gdr", Map.of("kind", "item", "state", "review")),
                            stated, "the state beside the kind"),
                    () -> assertEquals(Map.of("title", "First", "gdr", Map.of("kind", "item")), data,
                            "the data read from are not written"),
                    () -> assertEquals(Map.of("gdr", Map.of("state", "draft")),
                            DocumentStatus.withState(Map.of(), "draft"), "data without the reserved key"));
        }
    }
}
