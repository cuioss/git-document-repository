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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;


import de.cuioss.git.document.core.GitTreeEdit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The comparison that decides whether a save changes the content of a document or entry (GDR-FORMS-5): what the
 * library writes itself is no content, the generated output only for a kind that generates one, and a document that
 * did not exist is created with content only when it holds more than the library writes.
 * <p>
 * The paths and the files are the contract and kept as literals; the blob ids are any two texts that differ.
 */
@DisplayName("ContentChange (GDR-FORMS-5)")
class ContentChangeTest {

    private static final String DIRECTORY = "items/A";

    private static final String DOCUMENT = DIRECTORY + "/document.yaml";

    private static final String OUTPUT = DIRECTORY + "/report.adoc";

    private static final String NOTES = DIRECTORY + "/narrative/notes.adoc";

    private static final String WRITTEN_BY_THE_LIBRARY = "gdr:\n  kind: item\n";

    /** The status of the document, which the step of a save writes into the reserved directory. */
    private static final String STATUS = DIRECTORY + "/gdr/status.yaml";

    /** A side of the files given as path and content; the blob id of a file is its content. */
    private static ContentChange.Side side(Map<String, String> files) {
        return side(files, GitTreeEdit.Mode.REGULAR_FILE);
    }

    /** A side whose files all have the given mode. */
    private static ContentChange.Side side(Map<String, String> files, GitTreeEdit.Mode mode) {
        Map<String, GitTreeEdit.Mode> modes = new LinkedHashMap<>();
        files.keySet().forEach(path -> modes.put(path, mode));
        return new ContentChange.Side(files, modes, path -> Optional.ofNullable(files.get(path))
                .map(DocumentTransitionsTest::bytes));
    }

    private static Map<String, String> files(String... pathsAndContents) {
        Map<String, String> files = new LinkedHashMap<>();
        for (int index = 0; index < pathsAndContents.length; index += 2) {
            files.put(pathsAndContents[index], pathsAndContents[index + 1]);
        }
        return files;
    }

    private static boolean changed(Map<String, String> before, Map<String, String> after, boolean generated) {
        return ContentChange.between(side(before), side(after),
                new ContentChange.Scope(DIRECTORY, DOCUMENT, generated, Set.of("triage")));
    }

    @Test
    @DisplayName("the mode of a file is content: another mode of an unchanged file, a new file that is no regular file")
    void modeOfAFileIsContent() {
        var files = files(DOCUMENT, "title: A\n", OUTPUT, "= A\n", NOTES, "Notes.\n");
        var created = files(DOCUMENT, WRITTEN_BY_THE_LIBRARY, NOTES, "");
        var nothing = side(Map.of());

        assertAll(
                () -> assertFalse(changed(files, files, true), "the same files with the same mode"),
                () -> assertFalse(between(side(files, GitTreeEdit.Mode.EXECUTABLE_FILE),
                        side(files, GitTreeEdit.Mode.EXECUTABLE_FILE)), "executable files left as they are"),
                () -> assertTrue(between(side(files), side(files, GitTreeEdit.Mode.EXECUTABLE_FILE)),
                        "an unchanged file made executable"),
                () -> assertTrue(between(side(files), side(files, GitTreeEdit.Mode.SYMLINK)),
                        "an unchanged file made a link"),
                () -> assertTrue(between(side(files, GitTreeEdit.Mode.EXECUTABLE_FILE), side(files)),
                        "an executable file made regular"),
                () -> assertTrue(between(nothing, side(created, GitTreeEdit.Mode.SYMLINK)),
                        "a document created with a file that is a link"));
    }

    @Test
    @DisplayName("the modes of the document file and of the generated output are the library's: every save writes"
            + " both as regular files")
    void modeOfAFileTheLibraryWrites() {
        var written = files(DOCUMENT, "title: A\n", OUTPUT, "= A\n");
        var created = files(DOCUMENT, WRITTEN_BY_THE_LIBRARY);
        var regular = side(written);
        var executable = side(written, GitTreeEdit.Mode.EXECUTABLE_FILE);
        var notGenerated = new ContentChange.Scope(DIRECTORY, DOCUMENT, false, Set.of());

        assertAll(
                () -> assertFalse(between(executable, regular), "both files as a save writes them"),
                () -> assertFalse(between(regular, executable), "a draft that holds them with another mode"),
                () -> assertFalse(between(side(Map.of()), side(created, GitTreeEdit.Mode.SYMLINK)),
                        "a document created with what the library writes"),
                () -> assertTrue(ContentChange.between(regular, executable, notGenerated),
                        "the output file of a kind that generates none is content, and so is its mode"));
    }

    private static boolean between(ContentChange.Side before, ContentChange.Side after) {
        return ContentChange.between(before, after, new ContentChange.Scope(DIRECTORY, DOCUMENT, true,
                Set.of("triage")));
    }

    @Test
    @DisplayName("the output file is no content only for a kind that generates it")
    void outputOfAKindWithoutTemplateIsContent() {
        var before = files(DOCUMENT, "title: A\n", OUTPUT, "= A\n");
        var after = files(DOCUMENT, "title: A\n", OUTPUT, "= Written by hand\n");

        assertAll(
                () -> assertFalse(changed(before, after, true), "regenerated by the library"),
                () -> assertTrue(changed(before, after, false), "a file of the user where nothing generates it"),
                () -> assertTrue(changed(files(DOCUMENT, "title: A\n"), after, false),
                        "also when the file is new"));
    }

    @Test
    @DisplayName("a document that did not exist is created with content only when it holds more than the library"
            + " writes")
    void creationWithoutContent() {
        Map<String, String> none = Map.of();

        assertAll(
                () -> assertFalse(changed(none, files(DOCUMENT, WRITTEN_BY_THE_LIBRARY), true),
                        "the kind alone"),
                () -> assertFalse(changed(none, files(DOCUMENT, WRITTEN_BY_THE_LIBRARY, STATUS,
                        "unit: default@1\nstate: review\n"), true), "the kind and the status"),
                () -> assertFalse(changed(none, files(DOCUMENT, WRITTEN_BY_THE_LIBRARY, OUTPUT, "= \n"), true),
                        "with the generated output"),
                () -> assertTrue(changed(none, files(DOCUMENT, WRITTEN_BY_THE_LIBRARY, OUTPUT, "= \n"), false),
                        "an output file nothing generates"),
                () -> assertTrue(changed(none, files(DOCUMENT, WRITTEN_BY_THE_LIBRARY + "title: A\n"), true),
                        "a field"),
                () -> assertTrue(changed(none, files(DOCUMENT, WRITTEN_BY_THE_LIBRARY,
                        DIRECTORY + "/narrative/summary.adoc", "A summary.\n"), true), "a fragment"),
                () -> assertTrue(changed(none, files(DOCUMENT, "- no mapping\n"), true),
                        "a file that is no mapping"),
                () -> assertFalse(changed(none, none, true), "nothing at all"));
    }

    @Test
    @DisplayName("the kind, the status and the completion of a part are no content; a field is")
    void whatTheLibraryWrites() {
        var before = files(DOCUMENT, "title: A\n", STATUS, "unit: default@1\nstate: draft\n",
                DIRECTORY + "/parts/triage.yaml", "relevant: false\n");
        var moved = files(DOCUMENT, "title: A\ngdr:\n  kind: item\n", STATUS, "unit: default@1\nstate: review\n",
                DIRECTORY + "/parts/triage.yaml",
                "relevant: false\ngdr:\n  completion:\n    at: 2026-12-01T09:00:00Z\n    by: p-1\n");
        var edited = files(DOCUMENT, "title: B\n", STATUS, "unit: default@1\nstate: draft\n",
                DIRECTORY + "/parts/triage.yaml", "relevant: false\n");

        assertAll(
                () -> assertFalse(changed(before, moved, true), "what a transition and a stage operation write"),
                () -> assertTrue(changed(before, edited, true), "a field"),
                () -> assertTrue(changed(before, files(DOCUMENT, "title: A\n",
                        DIRECTORY + "/parts/triage.yaml", "relevant: true\n"), true), "a field of a part"));
    }

    @Test
    @DisplayName("the completion is no content in the part of a stage only, also in a part the operation creates")
    void completionBelongsToThePartOfAStage() {
        String document = "title: A\n";
        String completion = "gdr:\n  completion:\n    at: 2026-12-01T09:00:00Z\n    by: p-1\n";
        String triage = DIRECTORY + "/parts/triage.yaml";
        String notes = DIRECTORY + "/parts/notes.yaml";
        var withoutParts = files(DOCUMENT, document);

        assertAll(
                () -> assertFalse(changed(withoutParts, files(DOCUMENT, document, triage, completion), true),
                        "the part of a stage created with its completion alone"),
                () -> assertFalse(changed(files(DOCUMENT, document, triage, completion), withoutParts, true),
                        "and removed again"),
                () -> assertTrue(changed(withoutParts, files(DOCUMENT, document, triage, "relevant: true\n"
                        + completion), true), "created with a field"),
                () -> assertTrue(changed(withoutParts, files(DOCUMENT, document, triage, "- no mapping\n"), true),
                        "created as a file that is no mapping"),
                () -> assertTrue(changed(files(DOCUMENT, document, notes, "text: a\n"),
                        files(DOCUMENT, document, notes, "text: a\n" + completion), true),
                        "a completion in a part no stage owns"),
                () -> assertTrue(changed(withoutParts, files(DOCUMENT, document, notes, completion), true),
                        "also in a new one"));
    }
}
