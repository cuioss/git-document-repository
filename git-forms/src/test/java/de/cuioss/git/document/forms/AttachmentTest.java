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
import java.util.Optional;
import java.util.stream.Stream;


import de.cuioss.git.document.store.Ulid;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * An attached file and its entry (GDR-FORMS-3): the rule of the display name and the media type, the extension of the
 * stored name, the entry under {@code gdr.files} and its reading, and a rendering that carries no name.
 * <p>
 * The names, the keys of an entry and the texts of the refusals are the contract and kept as literals.
 */
@DisplayName("Attachment (GDR-FORMS-3)")
class AttachmentTest {

    private static final String PDF = "application/pdf";

    private static final String NAME = "name: not 1 to 255 characters without a control character or an unpaired surrogate";

    private static final String MEDIA_TYPE = "mediaType: not 1 to 255 characters without a control character or an unpaired surrogate";

    /** One code point outside the basic plane, two chars. */
    private static final String SUPPLEMENTARY = new String(Character.toChars(0x1F4CE));

    private static Map<String, @Nullable Object> data(@Nullable Object files) {
        Map<String, @Nullable Object> block = new LinkedHashMap<>();
        block.put("kind", "item");
        block.put("files", files);
        Map<String, @Nullable Object> data = new LinkedHashMap<>();
        data.put("title", "First");
        data.put("gdr", block);
        return data;
    }

    private static Map<String, Object> entry(Object name, Object mediaType, Object size) {
        return Map.of("name", name, "media-type", mediaType, "size", size);
    }

    static Stream<Arguments> extensions() {
        return Stream.of(
                Arguments.of("Offer.PDF", "pdf"),
                Arguments.of("backup.tar.gz", "gz"),
                Arguments.of("photo.JPEG", "jpeg"),
                Arguments.of("a.0123456789", "0123456789"),
                Arguments.of(".profile", "profile"),
                Arguments.of("README", null),
                Arguments.of("notes.", null),
                Arguments.of("a.01234567890", null),
                Arguments.of("letter.my file", null),
                Arguments.of("draft.docx/", null),
                Arguments.of("résumé.dé", null));
    }

    @ParameterizedTest(name = "GDR-FORMS-3: the extension of \"{0}\" is {1}")
    @MethodSource("extensions")
    void extension(String name, @Nullable String extension) {
        var attachment = new Attachment(Ulid.next(), name, PDF, 1);

        assertEquals(Optional.ofNullable(extension), attachment.extension(),
                "the last extension, lower-cased, when it is one to ten characters of [a-z0-9]");
    }

    @Test
    @DisplayName("GDR-FORMS-3: a display name is free text of 1 to 255 characters without a control character or an unpaired surrogate")
    void freeTextName() {
        var id = Ulid.next();
        var free = "Angebot (final) – Müller & Söhne / 2026: \"v2\" *?<>|\\.pdf";

        assertAll(
                () -> assertEquals(FormsResult.ok(new Attachment(id, free, PDF, 0)), Attachment.of(id, free, PDF, 0),
                        "punctuation, spaces, separators and a size of 0"),
                () -> assertTrue(Attachment.of(id, "a".repeat(255), PDF, 1).isOk(), "255 characters"),
                () -> assertTrue(Attachment.of(id, SUPPLEMENTARY.repeat(255), PDF, 1).isOk(),
                        "255 characters outside the basic plane, counted as characters"),
                () -> assertTrue(Attachment.of(id, "a.pdf", "a".repeat(255), Long.MAX_VALUE).isOk(),
                        "a media type of 255 characters and the largest size"));
    }

    static Stream<Arguments> refused() {
        var id = Ulid.next();
        return Stream.of(
                Arguments.of("an id that is no ULID", "not-a-ulid", "a.pdf", PDF, 1L, "id: not a ULID"),
                Arguments.of("an empty name", id, "", PDF, 1L, NAME),
                Arguments.of("a name of 256 characters", id, "a".repeat(256), PDF, 1L, NAME),
                Arguments.of("a name of 256 characters outside the basic plane", id, SUPPLEMENTARY.repeat(256), PDF,
                        1L, NAME),
                Arguments.of("a line feed in the name", id, "a\nb.pdf", PDF, 1L, NAME),
                Arguments.of("a NUL in the name", id, "a\u0000.pdf", PDF, 1L, NAME),
                Arguments.of("a C1 control character in the name", id, "a\u0085.pdf", PDF, 1L, NAME),
                Arguments.of("a high surrogate alone in the name", id, "a\uD83D.pdf", PDF, 1L, NAME),
                Arguments.of("a low surrogate alone in the name", id, "a\uDCCE.pdf", PDF, 1L, NAME),
                Arguments.of("a surrogate alone in the media type", id, "a.pdf", "text/\uD800", 1L, MEDIA_TYPE),
                Arguments.of("an empty media type", id, "a.pdf", "", 1L, MEDIA_TYPE),
                Arguments.of("a media type of 256 characters", id, "a.pdf", "a".repeat(256), 1L, MEDIA_TYPE),
                Arguments.of("a tab in the media type", id, "a.pdf", "text/\tplain", 1L, MEDIA_TYPE),
                Arguments.of("a negative size", id, "a.pdf", PDF, -1L, "size: negative"));
    }

    @ParameterizedTest(name = "GDR-FORMS-3: {0} is INVALID, naming the argument")
    @MethodSource("refused")
    void refusedValues(String description, String id, String name, String mediaType, long size, String detail) {
        var thrown = assertThrows(IllegalArgumentException.class, () -> new Attachment(id, name, mediaType, size),
                "the record refuses what the result refuses");

        assertAll(
                () -> assertEquals(FormsResult.of(FormsOutcome.INVALID, detail),
                        Attachment.of(id, name, mediaType, size), description),
                () -> assertEquals(detail, thrown.getMessage(), "the same reason, no value"));
    }

    @Test
    @DisplayName("GDR-FORMS-3: the entry holds the display name, the media type and the size, and is read back")
    void entryAndList() {
        var first = new Attachment(Ulid.next(), "Offer.PDF", PDF, 4);
        var second = new Attachment(Ulid.next(), "scan", "image/png", 0);
        Map<String, Object> files = new LinkedHashMap<>();
        files.put(first.id(), first.entry());
        files.put(second.id(), entry("scan", "image/png", 0));

        assertAll(
                () -> assertEquals(Map.of("name", "Offer.PDF", "media-type", PDF, "size", 4L), first.entry(),
                        "the three keys of an entry"),
                () -> assertEquals(List.of("name", "media-type", "size"), List.copyOf(first.entry().keySet()),
                        "in this order"),
                () -> assertEquals(FormsResult.ok(List.of(first, second)), Attachment.list(data(files)),
                        "the entries in their order, a size read as an int or a long"),
                () -> assertEquals(FormsResult.ok(List.of()), Attachment.list(Map.of("title", "First")),
                        "a document without the reserved key"),
                () -> assertEquals(FormsResult.ok(List.of()), Attachment.list(Map.of("gdr", Map.of("kind", "item"))),
                        "a document without files"),
                () -> assertEquals(FormsResult.ok(List.of()), Attachment.list(Map.of("gdr", "text")),
                        "a reserved key that is no mapping holds no files"));
    }

    static Stream<Arguments> unreadable() {
        var id = Ulid.next();
        Map<String, Object> withFourthKey = new LinkedHashMap<>(entry("a.pdf", PDF, 1));
        withFourthKey.put("path", "files/a.pdf");
        Map<Object, Object> numberAsId = new LinkedHashMap<>();
        numberAsId.put(7, entry("a.pdf", PDF, 1));
        return Stream.of(
                Arguments.of("files that are a list", List.of(entry("a.pdf", PDF, 1))),
                Arguments.of("files that are a text", "a.pdf"),
                Arguments.of("an id that is no ULID", Map.of("a.pdf", entry("a.pdf", PDF, 1))),
                Arguments.of("an id that is no text", numberAsId),
                Arguments.of("an entry that is no mapping", Map.of(id, "a.pdf")),
                Arguments.of("an entry without a size", Map.of(id, Map.of("name", "a.pdf", "media-type", PDF))),
                Arguments.of("an entry with a fourth key", Map.of(id, withFourthKey)),
                Arguments.of("a name that is no text", Map.of(id, entry(7, PDF, 1))),
                Arguments.of("a media type that is no text", Map.of(id, entry("a.pdf", 7, 1))),
                Arguments.of("a size that is a text", Map.of(id, entry("a.pdf", PDF, "1"))),
                Arguments.of("a size that is a fraction", Map.of(id, entry("a.pdf", PDF, 1.5))),
                Arguments.of("a negative size", Map.of(id, entry("a.pdf", PDF, -1))),
                Arguments.of("a name with a control character", Map.of(id, entry("a\nb", PDF, 1))),
                Arguments.of("a name with an unpaired surrogate", Map.of(id, entry("a\uD800", PDF, 1))));
    }

    @ParameterizedTest(name = "GDR-FORMS-3: {0} is INVALID and names no value")
    @MethodSource("unreadable")
    void unreadableEntries(String description, Object files) {
        assertEquals(FormsResult.of(FormsOutcome.INVALID, "gdr.files: not a mapping of attached files"),
                Attachment.list(data(files)), description);
    }

    @Test
    @DisplayName("GDR-NFR-3: the rendering of an attached file carries neither its name nor its media type")
    void renderingCarriesNoName() {
        var attachment = new Attachment(Ulid.next(), "Kuendigung Mueller.pdf", "application/x-secret", 42);

        var rendered = attachment.toString();

        assertAll(Stream.<Executable>of(
                () -> assertEquals("Attachment[id=" + attachment.id() + ", size=42]", rendered, "the id and the size"),
                () -> assertFalse(rendered.contains("Mueller"), "no display name"),
                () -> assertFalse(rendered.contains("x-secret"), "no media type")));
    }
}
