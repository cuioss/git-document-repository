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
import static de.cuioss.git.document.forms.DocumentTransitionsTest.data;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.defined;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.directory;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.document;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.files;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.numbered;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.perDocument;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.schema;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.seedMain;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.tip;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.value;
import static de.cuioss.git.document.forms.IntegrityFixtures.AUTHOR;
import static de.cuioss.git.document.forms.IntegrityFixtures.REVIEWER;
import static de.cuioss.git.document.forms.IntegrityFixtures.THIRD;
import static de.cuioss.git.document.forms.IntegrityFixtures.WORKFLOW;
import static de.cuioss.git.document.forms.IntegrityFixtures.perform;
import static de.cuioss.git.document.forms.IntegrityFixtures.performed;
import static de.cuioss.git.document.forms.IntegrityFixtures.refused;
import static de.cuioss.git.document.forms.IntegrityFixtures.submitted;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;


import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.forms.DocumentTransitions.Change;
import de.cuioss.git.document.forms.DocumentTransitions.Result;
import de.cuioss.git.document.forms.DocumentTransitionsTest.Fixture;
import de.cuioss.git.document.forms.DocumentTransitionsTest.TestSigning;
import de.cuioss.git.document.store.Caller;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.SaveResult;
import de.cuioss.git.document.store.SaveStep;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.store.Ulid;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The directory of a document or entry that is reserved to the library, {@code <collection>/<id>/gdr/}, against a
 * {@code git-testing} local remote: no call brings, changes or deletes a file below it (GDR-FORMS-3, GDR-FORMS-22),
 * and a file below it is no content (GDR-FORMS-5, GDR-FORMS-19, GDR-FORMS-20). Every refusal has a control beside it:
 * the same call with a content file of the document is performed.
 * <p>
 * No call can write below the directory, so the tests that need a file there write it as the library does, through the
 * save from the step alone of {@code git-store} ({@code StoreWriter.saveFromStep}).
 * <p>
 * The workflows, the outcomes and the details are the contract and kept as literals; ULIDs are generated.
 */
@EnableTestLogger(rootLevel = TestLogLevel.DEBUG)
@DisplayName("The reserved directory of a document (GDR-FORMS-3, -5, -19, -20, -22)")
class ReservedDirectoryTest {

    private static final FormsResult.Outcome MALFORMED = new FormsResult.PassedOn(StoreOutcome.MALFORMED);

    private static final String RESERVED_EDIT = "edits: a path below the reserved directory of the document";

    private static final String RESERVED_DRAFT = "draft: a changed file below the reserved directory of the document";

    private static final Result EDIT_REFUSED = refused(MALFORMED, RESERVED_EDIT);

    private static final Result DRAFT_REFUSED = refused(MALFORMED, RESERVED_DRAFT);

    @TempDir
    Path temp;

    /** A file below the reserved directory of a document or entry. */
    private static String reserved(DocumentKey key) {
        return directory(key) + "gdr/status.yaml";
    }

    private static GitTreeEdit reservedPut(DocumentKey key, String text) {
        return new GitTreeEdit.Put(reserved(key), bytes(text));
    }

    /** A content file of a document or entry, which leaves its fields. */
    private static GitTreeEdit content(DocumentKey key, String text) {
        return new GitTreeEdit.Put(directory(key) + "narrative/summary.adoc", bytes(text));
    }

    private static GitTreeEdit entry(DocumentKey key, String title) {
        return new GitTreeEdit.Put(directory(key) + DocumentLayout.DOCUMENT_FILE, data(title, "owner", null));
    }

    private static void autosave(Fixture fixture, Caller caller, DocumentKey key, GitTreeEdit... edits) {
        value(fixture.writer().draft(caller, key, List.of(edits), "Autosave"));
    }

    /** Writes onto the branch as the library does: one commit whose edits come from the step alone. */
    private static String library(Fixture fixture, Caller caller, DocumentKey key, GitTreeEdit... edits) {
        var saved = fixture.writer().saveFromStep(caller, ATTESTATION, key, "Library write",
                attempt -> new SaveStep.Edits(List.of(edits)));
        return assertInstanceOf(SaveResult.Saved.class, saved, () -> "the library write is saved: " + saved)
                .commitId();
    }

    private static Kind kind(boolean numbered) {
        return numbered ? numbered() : perDocument();
    }

    private Fixture open(LocalRemote remote, boolean numbered, String workflow) {
        if (!numbered) {
            return IntegrityFixtures.open(temp, remote, workflow);
        }
        return DocumentTransitionsTest.open(temp, remote,
                defined(numbered(), schema(), IntegrityFixtures.workflow(workflow), null),
                new TestSigning(Integer.MAX_VALUE));
    }

    /** A document or entry written and submitted by the author, in {@code review}; returns its key. */
    private static DocumentKey inReview(Fixture fixture, boolean numbered) {
        if (!numbered) {
            var key = document();
            submitted(fixture, key);
            return key;
        }
        var draft = RunningNumbers.newKey(numbered());
        return performed(fixture.perform(AUTHOR, ATTESTATION, draft, "submit", List.of(entry(draft, "First")))).key();
    }

    @Nested
    @DisplayName("No call writes below it")
    class Refused {

        @ParameterizedTest(name = "an entry of a numbered kind: {0}")
        @ValueSource(booleans = {false, true})
        @DisplayName("GDR-FORMS-22: an edit below the reserved directory, a put or a deletion, is refused; an edit"
                + " of a content file is saved")
        void edits(boolean numbered, @Remote LocalRemote remote) {
            seedMain(remote);
            try (var fixture = open(remote, numbered, WORKFLOW)) {
                var key = inReview(fixture, numbered);
                var target = StoreReferences.target(key);
                var before = tip(remote.repository(), target);

                var put = fixture.perform(REVIEWER, ATTESTATION, key, "note", List.of(reservedPut(key, "a: 1\n")));
                var deleted = fixture.perform(REVIEWER, ATTESTATION, key, "note",
                        List.of(new GitTreeEdit.Delete(reserved(key))));
                var exact = fixture.perform(REVIEWER, ATTESTATION, key, "note",
                        List.of(new GitTreeEdit.Put(directory(key) + "gdr", bytes("a file at its place\n"))));
                var afterRefusals = tip(remote.repository(), target);
                var control = fixture.perform(REVIEWER, ATTESTATION, key, "note",
                        List.of(content(key, "Content.\n")));

                assertAll(
                        () -> assertEquals(EDIT_REFUSED, put, "a put, naming no path"),
                        () -> assertEquals(EDIT_REFUSED, deleted, "a deletion"),
                        () -> assertEquals(EDIT_REFUSED, exact, "a file at the place of the directory"),
                        () -> assertEquals(before, afterRefusals, "the branch unchanged"),
                        () -> assertNull(tip(fixture.bareClone(), value(StoreReferences.draft("p-reviewer", key))),
                                "no draft written by the refused calls"),
                        () -> performed(control));
            }
        }

        @ParameterizedTest(name = "an entry of a numbered kind: {0}")
        @ValueSource(booleans = {false, true})
        @DisplayName("GDR-FORMS-22: a draft that brings a file below the reserved directory is refused; a draft with"
                + " a content file is saved")
        void draft(boolean numbered, @Remote LocalRemote remote) {
            seedMain(remote);
            try (var fixture = open(remote, numbered, WORKFLOW)) {
                var key = inReview(fixture, numbered);
                var target = StoreReferences.target(key);
                var before = tip(remote.repository(), target);
                autosave(fixture, REVIEWER, key, reservedPut(key, "a: 1\n"), content(key, "Beside it.\n"));
                autosave(fixture, THIRD, key, content(key, "Content.\n"));

                var result = perform(fixture, REVIEWER, key, "note");
                var afterRefusal = tip(remote.repository(), target);
                var control = perform(fixture, THIRD, key, "note");

                assertAll(
                        () -> assertEquals(DRAFT_REFUSED, result, "refused, naming no path"),
                        () -> assertEquals(before, afterRefusal, "the branch unchanged"),
                        () -> performed(control),
                        () -> assertEquals("Content.\n", files(remote.repository(), target)
                                .get(directory(key) + "narrative/summary.adoc"), "the control is saved"));
            }
        }

        @ParameterizedTest(name = "an entry of a numbered kind: {0}")
        @ValueSource(booleans = {false, true})
        @DisplayName("GDR-FORMS-22: a draft that changes or deletes a file the library wrote there is refused")
        void draftOverALibraryFile(boolean numbered, @Remote LocalRemote remote) {
            seedMain(remote);
            try (var fixture = open(remote, numbered, WORKFLOW)) {
                var key = inReview(fixture, numbered);
                var target = StoreReferences.target(key);
                var written = library(fixture, AUTHOR, key, reservedPut(key, "a: 1\n"));
                autosave(fixture, REVIEWER, key, reservedPut(key, "a: 2\n"));
                autosave(fixture, THIRD, key, new GitTreeEdit.Delete(reserved(key)));

                var changed = perform(fixture, REVIEWER, key, "note");
                var deleted = perform(fixture, THIRD, key, "note");

                assertAll(
                        () -> assertEquals(DRAFT_REFUSED, changed, "a changed file"),
                        () -> assertEquals(DRAFT_REFUSED, deleted, "a deleted file"),
                        () -> assertEquals(written, Objects.requireNonNull(tip(remote.repository(), target)).name(),
                                "the branch as the library left it"),
                        () -> assertEquals("a: 1\n", files(remote.repository(), target).get(reserved(key)),
                                "the file of the library"));
            }
        }

        @ParameterizedTest(name = "an entry of a numbered kind: {0}, the file written meanwhile is reserved: {1}")
        @CsvSource({"false,true", "false,false", "true,true", "true,false"})
        @DisplayName("GDR-FORMS-22: a draft file below the reserved directory written between the check and the save"
                + " is refused on the attempt; a content file written then is saved")
        void draftWrittenDuringTheSave(boolean numbered, boolean reservedFile, @Remote LocalRemote remote) {
            seedMain(remote);
            var caller = TestPersons.caller("p-late-" + numbered + "-" + reservedFile);
            try (var fixture = open(remote, numbered, WORKFLOW)) {
                var key = inReview(fixture, numbered);
                var target = StoreReferences.target(key);
                var before = tip(remote.repository(), target);
                // the lookups are the resolution, the draft write and the save: the write lands before the save
                TestPersons.beforeLookup(caller, 2, () -> autosave(fixture, caller, key,
                        reservedFile ? reservedPut(key, "a: 1\n") : content(key, "Written meanwhile.\n")));

                var result = perform(fixture, caller, key, "approve");

                if (reservedFile) {
                    assertAll(
                            () -> assertEquals(DRAFT_REFUSED, result, "refused on the attempt"),
                            () -> assertEquals(before, tip(remote.repository(), target), "the branch unchanged"),
                            () -> assertNull(tip(remote.repository(), StoreReferences.version(key, 1)),
                                    "no version"));
                } else {
                    assertAll(
                            () -> performed(result),
                            () -> assertEquals("Written meanwhile.\n", files(remote.repository(), target)
                                    .get(directory(key) + "narrative/summary.adoc"), "the content file is saved"));
                }
            } finally {
                TestPersons.forget(caller);
            }
        }

        @ParameterizedTest(name = "an entry of a numbered kind: {0}")
        @ValueSource(booleans = {false, true})
        @DisplayName("GDR-FORMS-22: attach and detach onto a draft with a file below the reserved directory are"
                + " refused, nothing uploaded; onto a draft with a content file a file is attached")
        void attachedFile(boolean numbered, @Remote LocalRemote remote) {
            seedMain(remote);
            var bytes = bytes("an offer");
            try (var fixture = open(remote, numbered, WORKFLOW)) {
                var key = inReview(fixture, numbered);
                autosave(fixture, REVIEWER, key, reservedPut(key, "a: 1\n"));
                autosave(fixture, THIRD, key, content(key, "Content.\n"));
                var draft = value(StoreReferences.draft("p-reviewer", key));
                var drafted = tip(fixture.bareClone(), draft);
                var attachments = new Attachments(fixture.writer(), kind(numbered), schema(),
                        IntegrityFixtures.workflow(WORKFLOW), null);
                var attachment = Objects.requireNonNull(Attachment.of(Ulid.next(), "offer.txt", "text/plain",
                        bytes.length).value());
                var stream = new ByteArrayInputStream(bytes);

                var attached = attachments.attach(REVIEWER, key, "offer.txt", "text/plain", stream, bytes.length,
                        "Attach");
                var detached = attachments.detach(REVIEWER, key, attachment, "Detach");
                var control = attachments.attach(THIRD, key, "offer.txt", "text/plain",
                        new ByteArrayInputStream(bytes), bytes.length, "Attach");

                assertAll(
                        () -> assertEquals(new FormsResult<>(MALFORMED, null, RESERVED_DRAFT), attached, "attach"),
                        () -> assertEquals(bytes.length, stream.available(), "nothing read"),
                        () -> assertEquals(new FormsResult<>(MALFORMED, null, RESERVED_DRAFT), detached, "detach"),
                        () -> assertEquals(drafted, tip(fixture.bareClone(), draft), "the draft unchanged"),
                        () -> assertTrue(control.isOk(), () -> "the control is attached: " + control.detail()));
            }
        }

        @Test
        @DisplayName("GDR-FORMS-22: an intermediate save with an edit below the reserved directory writes no draft")
        void intermediateSave(@Remote LocalRemote remote) {
            seedMain(remote);
            var key = document();
            try (var fixture = IntegrityFixtures.open(temp, remote, WORKFLOW)) {
                var edited = fixture.perform(AUTHOR, ATTESTATION, key, "edit", List.of(reservedPut(key, "a: 1\n")));
                var afterEdit = tip(fixture.bareClone(), value(StoreReferences.draft("p-author", key)));
                var control = fixture.perform(AUTHOR, ATTESTATION, key, "edit", List.of(content(key, "Own.\n")));

                assertAll(
                        () -> assertEquals(EDIT_REFUSED, edited, "the edit"),
                        () -> assertNull(afterEdit, "no draft written"),
                        () -> performed(control));
            }
        }

        @Test
        @DisplayName("GDR-FORMS-22: complete and reopen of a stage refuse an edit and a draft below the reserved"
                + " directory")
        void stageOperations(@Remote LocalRemote remote) {
            var key = document();
            var seeded = StageOperationsTest.seed(remote, key, "draft",
                    StageOperationsTest.completed(Map.of("relevant", false)), null, null);
            try (var fixture = DocumentTransitionsTest.open(temp, remote, StageOperationsTest.definition(false),
                         new TestSigning(Integer.MAX_VALUE))) {
                value(fixture.writer().fetch());

                var completed = fixture.transitions().complete(AUTHOR, ATTESTATION, key, "triage",
                        Change.of(List.of(reservedPut(key, "a: 1\n")), "Complete"));
                autosave(fixture, REVIEWER, key, reservedPut(key, "a: 1\n"));
                var reopened = fixture.transitions().reopen(REVIEWER, ATTESTATION, key, "triage",
                        Change.of(List.of(), "Reopen"));
                var control = fixture.transitions().reopen(AUTHOR, ATTESTATION, key, "triage",
                        Change.of(List.of(), "Reopen"));

                assertAll(
                        () -> assertEquals(EDIT_REFUSED, completed, "complete with an edit"),
                        () -> assertEquals(DRAFT_REFUSED, reopened, "reopen with a draft"),
                        () -> assertEquals(List.of(seeded), DocumentTransitionsTest.parents(remote.repository(),
                                tip(remote.repository(), StoreReferences.target(key))),
                                "only the control moved the branch"),
                        () -> performed(control));
            }
        }
    }

    @Nested
    @DisplayName("A file below it is no content")
    class NoContent {

        private static final Result MOVED = refused(FormsOutcome.CHANGED_SINCE_REVIEW,
                "review: the branch has moved since the reviewed commit");

        private static final Result SAME_PERSON = refused(FormsOutcome.SAME_PERSON,
                "distinct-from: the performer wrote a commit the transition names");

        private static final String KINDS = """
                kinds:
                  - id: item
                    repository: register
                    collection: items
                    schema: schemas/item.schema.json
                    template: templates/item.adoc.tpl
                    workflow: workflows/approval.yaml
                """;

        @Test
        @DisplayName("GDR-FORMS-19: the reviewed commit of a numbered entry stays valid after a commit of the reserved"
                + " directory alone, and not after one of a content file")
        void reviewedCommitStaysValid(@Remote LocalRemote remote) {
            seedMain(remote);
            try (var fixture = open(remote, true, WORKFLOW)) {
                var first = RunningNumbers.newKey(numbered());
                var firstSave = performed(fixture.perform(AUTHOR, ATTESTATION, first, "submit",
                        List.of(entry(first, "First"))));
                var second = RunningNumbers.newKey(numbered());
                var secondSave = performed(fixture.perform(AUTHOR, ATTESTATION, second, "submit",
                        List.of(entry(second, "Second"))));
                library(fixture, THIRD, firstSave.key(), reservedPut(firstSave.key(), "a: 1\n"));
                library(fixture, THIRD, secondSave.key(), content(secondSave.key(), "Content.\n"));

                var reviewed = perform(fixture, REVIEWER, firstSave.key(), "approve",
                        Change.of(List.of(), "Approve").reviewed(firstSave.commitId()));
                var control = perform(fixture, REVIEWER, secondSave.key(), "approve",
                        Change.of(List.of(), "Approve").reviewed(secondSave.commitId()));

                assertAll(
                        () -> assertEquals(1, Objects.requireNonNull(performed(reviewed).version()).number(),
                                "the entry is finalized as reviewed"),
                        () -> assertEquals("a: 1\n", files(remote.repository(),
                                        StoreReferences.target(firstSave.key())).get(reserved(firstSave.key())),
                                "the file of the library stays"),
                        () -> assertEquals(MOVED, control, "a content file moves the reviewed entry on"));
            }
        }

        @Test
        @DisplayName("GDR-FORMS-20: distinct-from: editors names nobody for a commit of the reserved directory alone,"
                + " and names the writer of a content file")
        void editorsNamesNobody(@Remote LocalRemote remote) {
            seedMain(remote);
            var key = document();
            var other = document();
            try (var fixture = open(remote, false, FourEyesTest.DISTINCT)) {
                submitted(fixture, key);
                submitted(fixture, other);
                library(fixture, REVIEWER, key, reservedPut(key, "a: 1\n"));
                library(fixture, REVIEWER, other, content(other, "Content.\n"));

                var released = perform(fixture, REVIEWER, key, "release");
                var control = perform(fixture, REVIEWER, other, "release");

                assertAll(
                        () -> assertEquals(1, Objects.requireNonNull(performed(released).version()).number(),
                                "the writer of the reserved directory alone is no editor"),
                        () -> assertEquals(SAME_PERSON, control, "the writer of a content file is one"));
            }
        }

        @ParameterizedTest(name = "an entry of a numbered kind: {0}")
        @ValueSource(booleans = {false, true})
        @DisplayName("GDR-FORMS-5: a finalize is complete after a commit of the reserved directory alone: it is not"
                + " performed again")
        void finalizeIsCompleteAfterIt(boolean numbered, @Remote LocalRemote remote) {
            seedMain(remote);
            try (var fixture = open(remote, numbered, WORKFLOW)) {
                var key = inReview(fixture, numbered);
                var first = performed(perform(fixture, REVIEWER, key, "approve"));
                var versionCommit = tip(remote.repository(), StoreReferences.MAIN);
                library(fixture, THIRD, key, reservedPut(key, "a: 1\n"));

                var repeated = perform(fixture, REVIEWER, key, "approve");

                assertAll(
                        () -> assertEquals(1, Objects.requireNonNull(first.version()).number(), "the first version"),
                        () -> assertEquals(FormsOutcome.TRANSITION_REFUSED, repeated.outcome(),
                                () -> "the finalize is complete: " + repeated.detail()),
                        () -> assertNull(tip(remote.repository(), StoreReferences.version(key, 2)),
                                "no new version"),
                        () -> assertEquals(versionCommit, tip(remote.repository(), StoreReferences.MAIN),
                                "main is where the finalize left it"));
            }
        }

        @Test
        @DisplayName("GDR-FORMS-20: VerifyFourEyes passes a version whose finalizer wrote the reserved directory alone"
                + " before it, and reports one whose finalizer wrote a content file")
        void verifyFourEyesPasses(@Remote LocalRemote remote) throws IOException {
            seedMain(remote);
            var key = document();
            var other = document();
            try (var fixture = open(remote, false, WORKFLOW)) {
                submitted(fixture, key);
                submitted(fixture, other);
                library(fixture, REVIEWER, key, reservedPut(key, "a: 1\n"));
                library(fixture, REVIEWER, other, content(other, "Content.\n"));
                performed(perform(fixture, REVIEWER, key, "release"));
                performed(perform(fixture, REVIEWER, other, "release"));
            }
            Path configuration = temp.toRealPath().resolve("configuration");
            Files.createDirectories(configuration.resolve("schemas"));
            Files.createDirectories(configuration.resolve("workflows"));
            Files.writeString(configuration.resolve(KindConfiguration.FILE), KINDS);
            Files.writeString(configuration.resolve("schemas/item.schema.json"), DocumentTransitionsTest.SCHEMA);
            Files.writeString(configuration.resolve("workflows/approval.yaml"), FourEyesTest.DISTINCT);
            var out = new ByteArrayOutputStream();
            var err = new ByteArrayOutputStream();
            int code;
            try (var outStream = new PrintStream(out, true, StandardCharsets.UTF_8);
                 var errStream = new PrintStream(err, true, StandardCharsets.UTF_8)) {
                code = VerifyFourEyes.run(new String[]{remote.repository().getDirectory().toString(),
                        configuration.toString(), "register"}, outStream, errStream);
            }

            var lines = out.toString(StandardCharsets.UTF_8).lines().toList();
            var reference = StoreReferences.version(other, 1);
            assertAll(
                    () -> assertEquals(VerifyFourEyes.SAME_PERSON, code, "the control breaks the rule"),
                    () -> assertEquals(List.of(reference + " "
                            + Objects.requireNonNull(tip(remote.repository(), reference)).name()
                            + " SAME_PERSON release"), lines, "only the version whose finalizer wrote content"),
                    () -> assertEquals("", err.toString(StandardCharsets.UTF_8), "no failure"));
        }
    }

    @Nested
    @DisplayName("A new entry of a numbered kind")
    class NewEntry {

        @Test
        @DisplayName("GDR-FORMS-9: a new entry with a file below the reserved directory keeps it below its number")
        void keepsItBelowItsNumber(@Remote LocalRemote remote) {
            seedMain(remote);
            try (var fixture = open(remote, true, WORKFLOW)) {
                // the collection branch must exist for a write of the library
                inReview(fixture, true);
                var created = RunningNumbers.newKey(numbered());
                var branch = StoreReferences.target(created);
                library(fixture, AUTHOR, created, reservedPut(created, "a: 1\n"));

                var result = performed(fixture.perform(AUTHOR, ATTESTATION, created, "submit",
                        List.of(entry(created, "New"))));

                var saved = files(remote.repository(), branch);
                assertAll(
                        () -> assertEquals("R-002", result.key().id(), "the number"),
                        () -> assertEquals("a: 1\n", saved.get(COLLECTION + "/R-002/gdr/status.yaml"),
                                "the file of the library below the number"),
                        () -> assertEquals(List.of(), saved.keySet().stream()
                                        .filter(path -> path.startsWith(directory(created))).toList(),
                                "nothing left under the ULID"));
            }
        }
    }
}
