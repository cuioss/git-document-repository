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

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;


import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.store.Ulid;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The check of the attached files on a save (GDR-FORMS-3): every entry under {@code gdr.files} has the form of an entry
 * and names a file below {@code files/}, and every file there has an entry. The check compares names only; it reads no
 * content.
 * <p>
 * The pointers and the texts of the violations are the contract and kept as literals.
 */
@DisplayName("AttachmentChecks (GDR-FORMS-3)")
class AttachmentChecksTest {

    private static final Attachment PDF = new Attachment(Ulid.next(), "Offer.PDF", "application/pdf", 4);

    private static final Attachment PLAIN = new Attachment(Ulid.next(), "scan", "image/png", 3);

    private static Map<String, Object> data(Object files) {
        return Map.of("title", "First", "gdr", Map.of("state", "draft", "files", files));
    }

    private static Map<String, Object> entries(Attachment... attachments) {
        Map<String, Object> entries = new LinkedHashMap<>();
        for (Attachment attachment : attachments) {
            entries.put(attachment.id(), attachment.entry());
        }
        return entries;
    }

    @Test
    @DisplayName("GDR-FORMS-3: entries and files that name each other are no violation")
    void matching() {
        assertAll(
                () -> assertEquals(List.of(), AttachmentChecks.violations(data(entries(PDF, PLAIN)),
                        List.of(PLAIN.id(), PDF.id() + ".pdf")), "a file per entry, with and without an extension"),
                () -> assertEquals(List.of(), AttachmentChecks.violations(Map.of("title", "First"), List.of()),
                        "a document without attached files"),
                () -> assertEquals(PDF.id() + ".pdf", AttachmentChecks.fileName(PDF), "the stored name of an entry"),
                () -> assertEquals(PLAIN.id(), AttachmentChecks.fileName(PLAIN), "without an extension"));
    }

    @Test
    @DisplayName("GDR-FORMS-3: an entry without its file is a violation at the entry")
    void entryWithoutFile() {
        assertAll(
                () -> assertEquals(List.of(new Violation("/gdr/files/" + PDF.id(), "attachment: no file of this entry")),
                        AttachmentChecks.violations(data(entries(PDF, PLAIN)), List.of(PLAIN.id())), "no file"),
                () -> assertEquals(List.of(new Violation("/gdr/files/" + PDF.id(), "attachment: no file of this entry"),
                                new Violation("/gdr/files", "attachment: a file without an entry")),
                        AttachmentChecks.violations(data(entries(PDF)), List.of(PDF.id() + ".txt")),
                        "a file of the same ULID under another extension is not the file of the entry"));
    }

    @Test
    @DisplayName("GDR-FORMS-3: a file that is no regular or executable file is a violation, whatever its entry says")
    void fileOfAnotherMode() {
        Map<String, GitTreeEdit.Mode> opened = new LinkedHashMap<>();
        opened.put(PDF.id() + ".pdf", GitTreeEdit.Mode.REGULAR_FILE);
        opened.put(PLAIN.id(), GitTreeEdit.Mode.EXECUTABLE_FILE);
        Map<String, GitTreeEdit.Mode> link = Map.of(PDF.id() + ".pdf", GitTreeEdit.Mode.SYMLINK);

        assertAll(
                () -> assertEquals(List.of(), AttachmentChecks.violations(data(entries(PDF, PLAIN)), opened),
                        "a regular and an executable file are opened as attached files"),
                () -> assertEquals(List.of(new Violation("/gdr/files", "attachment: not a regular file")),
                        AttachmentChecks.violations(data(entries(PDF)), link),
                        "a symbolic link has its entry and is refused all the same"));
    }

    @Test
    @DisplayName("GDR-FORMS-3: a file without an entry is one violation, naming no file")
    void fileWithoutEntry() {
        assertAll(
                () -> assertEquals(List.of(new Violation("/gdr/files", "attachment: a file without an entry")),
                        AttachmentChecks.violations(data(entries(PDF)),
                                List.of(PDF.id() + ".pdf", "Kuendigung.pdf", "second.bin")),
                        "two files no entry names give one violation"),
                () -> assertEquals(List.of(new Violation("/gdr/files", "attachment: a file without an entry")),
                        AttachmentChecks.violations(Map.of("title", "First"), List.of(PLAIN.id())),
                        "a file of a document without entries"));
    }

    @Test
    @DisplayName("GDR-FORMS-3: an entry outside its form is a violation that names no value")
    void entryOutsideItsForm() {
        var notAnEntry = new Violation("/gdr/files",
                "attachment: not an entry of a name, a media type and a size by its ULID");
        Map<String, Object> mixed = entries(PDF);
        mixed.put("Kuendigung.pdf", Map.of("name", "Kuendigung.pdf"));

        assertAll(
                () -> assertEquals(List.of(notAnEntry),
                        AttachmentChecks.violations(data(List.of("a.pdf")), List.of()), "files that are a list"),
                () -> assertEquals(List.of(notAnEntry),
                        AttachmentChecks.violations(data("a.pdf"), List.of("a.pdf")),
                        "files that are a text: nothing else is compared"),
                () -> assertEquals(List.of(notAnEntry),
                        AttachmentChecks.violations(data(mixed), List.of(PDF.id() + ".pdf")),
                        "one entry outside its form beside a valid one"));
    }
}
