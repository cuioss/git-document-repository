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
import static de.cuioss.git.document.forms.DocumentTransitionsTest.COLLECTION;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.bytes;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.defined;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.directory;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.document;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.files;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.seedMain;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.tip;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.value;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;


import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.forms.DocumentTransitions.Result;
import de.cuioss.git.document.forms.DocumentTransitionsTest.Fixture;
import de.cuioss.git.document.forms.DocumentTransitionsTest.TestSigning;
import de.cuioss.git.document.store.Caller;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.store.Ulid;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The directory of a document as a save reads and writes it (GDR-FORMS-3): the attached files below {@code files/} with
 * their entries under {@code gdr.files}, the split parts below {@code parts/}, the workflow state in the status below
 * {@code gdr/}, beside the fields of the schema, and an entry of a numbered kind as a directory of the same inside.
 * <p>
 * The paths, the keys of the reserved block and the YAML of the files are the contract and kept as literals; every file
 * is written and read back through a transition, as a consumer does.
 */
@DisplayName("The directory of a document (GDR-FORMS-3)")
class DocumentDirectoryTest {

    private static final Caller AUTHOR = TestPersons.caller("p-author");

    /** The fields of every document of the tests: {@code state} is a field of the schema, a federal state. */
    private static final String FIELDS = "title: First\nowner: owner\nstate: Bavaria\n";

    @TempDir
    Path temp;

    /**
     * A schema that closes its properties, with a field named {@code state}, the split part {@code details} and, on
     * request, a split part named {@code document}.
     */
    private static FormSchema schema(boolean withPartNamedDocument) {
        String part = withPartNamedDocument ? """
                , "document": {"type": "object", "gdr-split": true,
                               "properties": {"number": {"type": "string"}}}""" : "";
        return Objects.requireNonNull(FormSchema.parse("schemas/item.schema.json", bytes("""
                {"$schema": "https://json-schema.org/draft/2020-12/schema", "type": "object",
                 "additionalProperties": false,
                 "properties": {"title": {"type": "string"}, "owner": {"type": "string"},
                                "state": {"type": "string", "enum": ["Bavaria", "Hesse"]},
                                "details": {"type": "object", "gdr-split": true,
                                            "properties": {"reason": {"type": "string"}}}%s},
                 "required": ["title", "owner"]}
                """.formatted(part))).value());
    }

    private static DocumentTemplate template() {
        return Objects.requireNonNull(DocumentTemplate.parse("templates/item.adoc.tpl", bytes("= {{title}}\n")).value());
    }

    private Fixture open(LocalRemote remote, Kind kind, FormSchema schema, @Nullable DocumentTemplate template) {
        return DocumentTransitionsTest.open(temp, remote, defined(kind, schema, TestWorkflow.defaults(), template),
                new TestSigning(Integer.MAX_VALUE));
    }

    private Fixture open(LocalRemote remote, FormSchema schema) {
        return open(remote, DocumentTransitionsTest.perDocument(), schema, template());
    }

    private static Result.Performed performed(Result result) {
        return assertInstanceOf(Result.Performed.class, result,
                () -> "performed: " + result.outcome() + " " + result.detail());
    }

    private static List<Violation> violations(Result result) {
        var refused = assertInstanceOf(Result.Refused.class, result,
                () -> "refused: " + result.outcome() + " " + result.detail());
        return assertInstanceOf(ValidationResult.Invalid.class, refused.findings()).violations();
    }

    private static GitTreeEdit put(DocumentKey key, String file, String content) {
        return new GitTreeEdit.Put(directory(key) + file, bytes(content));
    }

    /** The files of the collection on the target branch of a document, by their path below the collection. */
    private static Map<String, String> stored(LocalRemote remote, DocumentKey key) {
        Map<String, String> stored = new TreeMap<>();
        files(remote.repository(), StoreReferences.target(key)).forEach((path, content) -> {
            if (path.startsWith(COLLECTION + "/")) {
                stored.put(path.substring(COLLECTION.length() + 1), content);
            }
        });
        return stored;
    }

    /** The content of the status of a document in a state, whose content {@code AUTHOR} saved. */
    private static String status(String state) {
        return new String(TestWorkflow.status(state, "p-author"), StandardCharsets.UTF_8);
    }

    private static Map<String, @Nullable Object> decoded(FormSchema schema, @Nullable String content) {
        return value(new YamlDocumentCodec(schema).decode(bytes(Objects.requireNonNull(content, "the file"))));
    }

    @Test
    @DisplayName("GDR-FORMS-3: the workflow state lies in gdr/status.yaml, beside a field of the schema named state")
    void workflowStateInTheStatus(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        var schema = schema(false);
        try (var fixture = open(remote, schema)) {
            performed(fixture.perform(AUTHOR, ATTESTATION, key, "submit",
                    List.of(put(key, "document.yaml", FIELDS))));
            var afterSubmit = stored(remote, key);
            var submitted = decoded(schema, afterSubmit.get(key.id() + "/document.yaml"));

            performed(fixture.perform(AUTHOR, ATTESTATION, key, "rework", List.of()));

            var afterRework = stored(remote, key);
            var reworked = decoded(schema, afterRework.get(key.id() + "/document.yaml"));
            assertAll(
                    () -> assertEquals(Map.of("title", "First", "owner", "owner", "state", "Bavaria",
                                    "gdr", Map.of("kind", "item")), submitted,
                            "the field keeps its value, the file holds no state, and the closed schema does not "
                                    + "refuse the reserved key"),
                    () -> assertEquals(status("review"), afterSubmit.get(key.id() + "/gdr/status.yaml"),
                            "the state is written into the status"),
                    () -> assertEquals(Map.of("title", "First", "owner", "owner", "state", "Bavaria",
                            "gdr", Map.of("kind", "item")), reworked, "the field is kept by the next save"),
                    () -> assertEquals(status("draft"), afterRework.get(key.id() + "/gdr/status.yaml"),
                            "the next transition reads the state from the status, not from the field"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-3: a split part is read from parts/<property>.yaml")
    void splitPartBelowParts(@Remote LocalRemote remote) {
        seedMain(remote);
        var invalid = document();
        var valid = document();
        var schema = schema(false);
        try (var fixture = open(remote, schema)) {
            var refused = fixture.perform(AUTHOR, ATTESTATION, invalid, "submit", List.of(
                    put(invalid, "document.yaml", FIELDS), put(invalid, "parts/details.yaml", "reason: 7\n")));

            performed(fixture.perform(AUTHOR, ATTESTATION, valid, "submit", List.of(
                    put(valid, "document.yaml", FIELDS), put(valid, "parts/details.yaml", "reason: late\n"))));

            assertAll(
                    () -> assertEquals(List.of("/details/reason"), violations(refused).stream()
                            .map(Violation::pointer).toList(), "the part is validated as the property it is split from"),
                    () -> assertNull(tip(remote.repository(), StoreReferences.target(invalid)), "nothing saved"),
                    () -> assertEquals("reason: late\n", stored(remote, valid).get(valid.id() + "/parts/details.yaml"),
                            "the part is stored below parts/"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-4: a save over a split part that is a symbolic link is MALFORMED, nothing committed")
    void linkedSplitPart(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        var part = directory(key) + "parts/details.yaml";
        try (var fixture = open(remote, schema(false))) {
            var refused = fixture.perform(AUTHOR, ATTESTATION, key, "submit", List.of(
                    put(key, "document.yaml", FIELDS),
                    new GitTreeEdit.Put(part, bytes("reason: late\n"), GitTreeEdit.Mode.SYMLINK)));

            assertAll(
                    () -> assertEquals(new Result.NotPerformed(new FormsResult.PassedOn(StoreOutcome.MALFORMED),
                            part + ": not a regular file"), refused, "refused as the check of the output refuses it"),
                    () -> assertNull(tip(remote.repository(), StoreReferences.target(key)), "nothing committed"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-3: a split property named document is a part beside the file of the document")
    void splitPropertyNamedDocument(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        var schema = schema(true);
        try (var fixture = open(remote, schema)) {
            performed(fixture.perform(AUTHOR, ATTESTATION, key, "submit", List.of(
                    put(key, "document.yaml", FIELDS), put(key, "parts/document.yaml", "number: A-1\n"))));

            var stored = stored(remote, key);
            assertAll(
                    () -> assertEquals("number: A-1\n", stored.get(key.id() + "/parts/document.yaml"), "the part"),
                    () -> assertEquals("First", decoded(schema, stored.get(key.id() + "/document.yaml")).get("title"),
                            "the file of the document holds the fields, not the part"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-3: a file below files/ and its entry under gdr.files belong together")
    void attachedFileAndEntryBelongTogether(@Remote LocalRemote remote) {
        seedMain(remote);
        var withoutEntry = document();
        var withoutFile = document();
        var complete = document();
        var attachment = Ulid.next();
        var entry = "gdr:\n  files:\n    " + attachment
                + ": {name: Offer 2026.PDF, media-type: application/pdf, size: 4}\n";
        var schema = schema(false);
        try (var fixture = open(remote, schema)) {
            var fileOnly = fixture.perform(AUTHOR, ATTESTATION, withoutEntry, "submit", List.of(
                    put(withoutEntry, "document.yaml", FIELDS),
                    put(withoutEntry, "files/" + attachment + ".pdf", "%PDF")));
            var entryOnly = fixture.perform(AUTHOR, ATTESTATION, withoutFile, "submit", List.of(
                    put(withoutFile, "document.yaml", FIELDS + entry)));

            performed(fixture.perform(AUTHOR, ATTESTATION, complete, "submit", List.of(
                    put(complete, "document.yaml", FIELDS + entry),
                    put(complete, "files/" + attachment + ".pdf", "%PDF"))));

            var stored = stored(remote, complete);
            assertAll(
                    () -> assertEquals(List.of(new Violation("/gdr/files", "attachment: a file without an entry")),
                            violations(fileOnly), "a file no entry names"),
                    () -> assertEquals(List.of(new Violation("/gdr/files/" + attachment,
                            "attachment: no file of this entry")), violations(entryOnly), "an entry without its file"),
                    () -> assertEquals("%PDF", stored.get(complete.id() + "/files/" + attachment + ".pdf"),
                            "the file is stored by its ULID and the extension of its name, lower-cased"),
                    () -> assertEquals(Map.of("kind", "item", "files", Map.of(attachment, Map.of(
                                    "name", "Offer 2026.PDF", "media-type", "application/pdf", "size", 4L))),
                            decoded(schema, stored.get(complete.id() + "/document.yaml")).get("gdr"),
                            "the entry holds the display name, the media type and the size, beside the kind"),
                    () -> assertEquals(status("review"), stored.get(complete.id() + "/gdr/status.yaml"),
                            "the state of the save lies in the status"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-3, GDR-FORMS-9: an entry of a numbered kind is a directory, moved whole when it receives its number")
    void numberedEntryIsADirectory(@Remote LocalRemote remote) {
        seedMain(remote);
        var kind = DocumentTransitionsTest.numbered();
        var draft = RunningNumbers.newKey(kind);
        var attachment = Ulid.next();
        var fields = FIELDS + "gdr:\n  files:\n    " + attachment
                + ": {name: scan, media-type: image/png, size: 3}\n";
        var schema = schema(false);
        try (var fixture = open(remote, kind, schema, null)) {
            var saved = performed(fixture.perform(AUTHOR, ATTESTATION, draft, "submit", List.of(
                    put(draft, "document.yaml", fields),
                    put(draft, "parts/details.yaml", "reason: late\n"),
                    put(draft, "narrative/summary.adoc", "A summary.\n"),
                    put(draft, "files/" + attachment, "PNG"))));
            var onBranch = stored(remote, saved.key());

            var finalized = performed(fixture.perform(AUTHOR, ATTESTATION, saved.key(), "approve", List.of()));

            var onMain = files(remote.repository(), StoreReferences.MAIN);
            assertAll(
                    () -> assertEquals("R-001", saved.key().id(), "the number"),
                    () -> assertEquals(List.of(".counter", "R-001/document.yaml", "R-001/files/" + attachment,
                                    "R-001/gdr/status.yaml", "R-001/narrative/summary.adoc",
                                    "R-001/parts/details.yaml"),
                            List.copyOf(onBranch.keySet()),
                            "every file of the draft and the status below the number, none left below the ULID"),
                    () -> assertEquals(status("review"), onBranch.get("R-001/gdr/status.yaml"),
                            "the entry takes its status along to its number"),
                    () -> assertEquals("reason: late\n", onBranch.get("R-001/parts/details.yaml"), "the part"),
                    () -> assertEquals("A summary.\n", onBranch.get("R-001/narrative/summary.adoc"), "the fragment"),
                    () -> assertEquals("PNG", onBranch.get("R-001/files/" + attachment), "the attached file"),
                    () -> assertEquals("1\n", onBranch.get(".counter"), "the counter"),
                    () -> assertEquals(saved.key(), finalized.key(), "the finalize keeps the number"),
                    () -> assertTrue(onMain.keySet().containsAll(List.of(COLLECTION + "/R-001/document.yaml",
                                    COLLECTION + "/R-001/files/" + attachment,
                                    COLLECTION + "/R-001/gdr/status.yaml",
                                    COLLECTION + "/R-001/narrative/summary.adoc",
                                    COLLECTION + "/R-001/parts/details.yaml")),
                            "the version holds the directory of the entry"));
        }
    }
}
