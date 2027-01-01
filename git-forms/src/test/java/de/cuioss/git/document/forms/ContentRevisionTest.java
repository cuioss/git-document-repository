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
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;


import de.cuioss.git.document.core.GitTreeEdit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The digest of the content of a document or entry (GDR-FORMS-19): it differs for what {@link ContentChange} counts
 * as changed content, and stays for what the library writes itself. The paths and the files are the contract and kept
 * as literals; the blob id of a file is its content.
 */
@DisplayName("ContentRevision (GDR-FORMS-19)")
class ContentRevisionTest {

    private static final String DIRECTORY = "items/A";

    private static final String DOCUMENT = DIRECTORY + "/document.yaml";

    private static final String OUTPUT = DIRECTORY + "/report.adoc";

    private static final String NOTES = DIRECTORY + "/narrative/notes.adoc";

    private static final String TRIAGE = DIRECTORY + "/parts/triage.yaml";

    private static final String COMPLETION = "gdr:\n  completion:\n    at: 2026-12-01T09:00:00Z\n    by: p-1\n";

    private static final Map<String, String> BASE = files(DOCUMENT, "title: A\n", NOTES, "Notes.\n", TRIAGE,
            "relevant: false\n");

    private static Map<String, String> files(String... pathsAndContents) {
        Map<String, String> files = new LinkedHashMap<>();
        for (int index = 0; index < pathsAndContents.length; index += 2) {
            files.put(pathsAndContents[index], pathsAndContents[index + 1]);
        }
        return files;
    }

    private static Map<String, String> with(String path, String content) {
        Map<String, String> files = new LinkedHashMap<>(BASE);
        files.put(path, content);
        return files;
    }

    private static Map<String, String> without(String path) {
        Map<String, String> files = new LinkedHashMap<>(BASE);
        files.remove(path);
        return files;
    }

    private static String revision(Map<String, String> files) {
        return revision(files, Map.of(), true);
    }

    private static String revision(Map<String, String> files, Map<String, GitTreeEdit.Mode> otherModes,
            boolean generated) {
        Map<String, GitTreeEdit.Mode> modes = new LinkedHashMap<>();
        files.keySet().forEach(path -> modes.put(path,
                otherModes.getOrDefault(path, GitTreeEdit.Mode.REGULAR_FILE)));
        var side = new ContentChange.Side(files, modes, path -> Optional.ofNullable(files.get(path))
                .map(DocumentTransitionsTest::bytes));
        return ContentRevision.of(side, new ContentChange.Scope(DIRECTORY, DOCUMENT, generated, Set.of("triage")));
    }

    @Test
    @DisplayName("a field, a fragment, a part, a renamed, added or removed file and a mode give another revision")
    void contentGivesAnotherRevision() {
        String base = revision(BASE);
        Map<String, String> renamed = without(NOTES);
        renamed.put(DIRECTORY + "/narrative/other.adoc", "Notes.\n");

        assertAll(
                () -> assertNotEquals(base, revision(with(DOCUMENT, "title: B\n")), "a field"),
                () -> assertNotEquals(base, revision(with(DOCUMENT, "title: [A]\n")), "a value of another type"),
                () -> assertNotEquals(revision(with(DOCUMENT, "title: '1'\n")),
                        revision(with(DOCUMENT, "title: 1\n")), "a text and a number of the same digits"),
                () -> assertNotEquals(revision(with(DOCUMENT, "title: A\nlist: [a, b]\n")),
                        revision(with(DOCUMENT, "title: A\nlist: [b, a]\n")), "the order of a list"),
                () -> assertNotEquals(revision(with(DOCUMENT, "title: A\nlist: [a, [b]]\n")),
                        revision(with(DOCUMENT, "title: A\nlist: [[a], b]\n")), "the nesting of a list"),
                () -> assertNotEquals(base, revision(with(NOTES, "Other.\n")), "a fragment"),
                () -> assertNotEquals(base, revision(with(TRIAGE, "relevant: true\n")), "a field of a part"),
                () -> assertNotEquals(base, revision(renamed), "a renamed file"),
                () -> assertNotEquals(base, revision(without(NOTES)), "a removed file"),
                () -> assertNotEquals(base, revision(with(DIRECTORY + "/files/f.pdf", "x")), "an added file"),
                () -> assertNotEquals(base, revision(BASE, Map.of(NOTES, GitTreeEdit.Mode.EXECUTABLE_FILE), true),
                        "a file made executable"),
                () -> assertNotEquals(base, revision(BASE, Map.of(TRIAGE, GitTreeEdit.Mode.EXECUTABLE_FILE), true),
                        "the file of a stage made executable"),
                () -> assertNotEquals(base, revision(with(DOCUMENT, "- no mapping\n")),
                        "a file that is no mapping"));
    }

    @Test
    @DisplayName("the reserved directory, the kind, the completion of a stage, the output and the form of the document"
            + " file give the same revision")
    void whatTheLibraryWritesGivesTheSameRevision() {
        String base = revision(BASE);

        assertAll(
                () -> assertEquals(base, revision(with(DIRECTORY + "/gdr/status.yaml", "state: review\n")),
                        "the status"),
                () -> assertEquals(base, revision(with(DIRECTORY + "/gdr/reviews/x.yaml", "verdict: approval\n")),
                        "a record"),
                () -> assertEquals(base, revision(with(DOCUMENT, "title: A\ngdr:\n  kind: item\n")), "the kind"),
                () -> assertEquals(base, revision(with(DOCUMENT, "# comment\n\"title\": \"A\"\n")),
                        "a document file the next save writes in the form of the library"),
                () -> assertEquals(revision(with(DOCUMENT, "title: A\nowner: o\n")),
                        revision(with(DOCUMENT, "owner: o\ntitle: A\n")), "the order of the fields"),
                () -> assertEquals(base, revision(with(TRIAGE, "relevant: false\n" + COMPLETION)),
                        "the completion of a stage"),
                () -> assertEquals(revision(without(TRIAGE)), revision(with(TRIAGE, COMPLETION)),
                        "a part created with the completion alone"),
                () -> assertEquals(base, revision(with(OUTPUT, "= A\n")), "the generated output"),
                () -> assertEquals(base, revision(BASE, Map.of(DOCUMENT, GitTreeEdit.Mode.EXECUTABLE_FILE), true),
                        "the mode of the document file, which every save writes as a regular file"));
    }

    @Test
    @DisplayName("an output file nothing generates and a completion in a part no stage owns are content")
    void whatTheLibraryDoesNotWriteIsContent() {
        String notes = DIRECTORY + "/parts/notes.yaml";

        assertAll(
                () -> assertNotEquals(revision(BASE, Map.of(), false),
                        revision(with(OUTPUT, "= A\n"), Map.of(), false), "the output file of a kind without template"),
                () -> assertNotEquals(revision(with(notes, "text: a\n")),
                        revision(with(notes, "text: a\n" + COMPLETION)), "a completion in another part"));
    }

    @Test
    @DisplayName("a revision is 64 hexadecimal digits in lower case")
    void form() {
        String revision = revision(BASE);

        assertAll(
                () -> assertTrue(ContentRevision.isRevision(revision), "a computed one"),
                () -> assertFalse(ContentRevision.isRevision(revision.substring(1)), "a shorter text"),
                () -> assertFalse(ContentRevision.isRevision(revision.substring(1) + "A"), "upper case"),
                () -> assertFalse(ContentRevision.isRevision(revision.substring(1) + "g"), "another letter"));
    }
}
