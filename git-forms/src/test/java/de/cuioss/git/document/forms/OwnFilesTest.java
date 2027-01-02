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
import static de.cuioss.git.document.forms.DocumentTransitionsTest.commit;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.data;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.directory;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.document;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.files;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.seedMain;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.stored;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.storedWith;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.tip;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.value;
import static de.cuioss.git.document.forms.IntegrityFixtures.AUTHOR;
import static de.cuioss.git.document.forms.IntegrityFixtures.REVIEWER;
import static de.cuioss.git.document.forms.IntegrityFixtures.WORKFLOW;
import static de.cuioss.git.document.forms.IntegrityFixtures.perform;
import static de.cuioss.git.document.forms.IntegrityFixtures.performed;
import static de.cuioss.git.document.forms.IntegrityFixtures.refused;
import static de.cuioss.git.document.forms.IntegrityFixtures.submitted;
import static de.cuioss.git.document.forms.IntegrityFixtures.summary;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.stream.Stream;


import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.forms.AccessCheckTest.Recording;
import de.cuioss.git.document.forms.DocumentTransitions.Change;
import de.cuioss.git.document.forms.DocumentTransitions.Result;
import de.cuioss.git.document.forms.DocumentTransitionsTest.Fixture;
import de.cuioss.git.document.forms.DocumentTransitionsTest.TestSigning;
import de.cuioss.git.document.store.BinaryCheck;
import de.cuioss.git.document.store.Caller;
import de.cuioss.git.document.store.DocumentCollection;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.store.Ulid;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import org.eclipse.jgit.lib.ObjectId;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The files a call may write (GDR-FORMS-22) against a {@code git-testing} local remote: every write path of the module
 * refuses an edit, and a file the draft of the caller changes, outside the directory of the document or entry the call
 * names, with nothing pushed and without a path in the detail; the refusal holds on the attempt of a save for a draft
 * written after the check; and the writes of the library itself, the counter and the moved files of a new entry, stay.
 * <p>
 * The workflows, the outcomes and the details are the contract and kept as literals; ULIDs are generated.
 */
@EnableGeneratorController
@EnableTestLogger(rootLevel = TestLogLevel.DEBUG)
@DisplayName("DocumentTransitions and Attachments, the files of a call (GDR-FORMS-22)")
class OwnFilesTest {

    private static final FormsResult.Outcome MALFORMED = new FormsResult.PassedOn(StoreOutcome.MALFORMED);

    private static final String FOREIGN_EDIT = "edits: a path outside the directory of the document";

    private static final String FOREIGN_DRAFT = "draft: a changed file outside the directory of the document";

    private static final Result EDIT_REFUSED = refused(MALFORMED, FOREIGN_EDIT);

    private static final Result DRAFT_REFUSED = refused(MALFORMED, FOREIGN_DRAFT);

    @TempDir
    Path temp;

    /** Writes into the draft of a caller as an autosave does, through the store and past the transitions. */
    private static void autosave(Fixture fixture, Caller caller, DocumentKey key, GitTreeEdit... edits) {
        value(fixture.writer().draft(caller, key, List.of(edits), "Autosave"));
    }

    private static String file(DocumentKey key) {
        return directory(key) + DocumentLayout.DOCUMENT_FILE;
    }

    /** An edit of the file of a document or entry the call does not name. */
    private static GitTreeEdit foreign(DocumentKey other) {
        return new GitTreeEdit.Put(file(other), data("Changed", "someone"));
    }

    @Nested
    @DisplayName("Entries of a numbered kind, which share a branch")
    class Numbered {

        private final DocumentCollection collection = value(
                DocumentCollection.of(COLLECTION, DocumentCollection.Kind.NUMBERED));
        private final DocumentKey entry = new DocumentKey(collection, "R-001");
        /** An entry in a frozen state, whose number starts with that of {@link #entry}. */
        private final DocumentKey frozen = new DocumentKey(collection, "R-0010");
        private final String branch = StoreReferences.target(entry);

        private ObjectId seed(LocalRemote remote, String state) {
            var main = seedMain(remote);
            Map<String, byte[]> files = storedWith(file(frozen), "Released", "owner", "released",
                    Map.of("README.adoc", bytes("= Register\n"),
                            COLLECTION + "/.counter", new CounterCodec().encode(1L)));
            files.putAll(stored(file(entry), "First", "owner", state));
            return commit(remote.repository(), branch, files, main);
        }

        private Fixture open(LocalRemote remote) {
            var fixture = DocumentTransitionsTest.open(temp, remote,
                    DocumentTransitionsTest.defined(DocumentTransitionsTest.numbered(),
                            DocumentTransitionsTest.schema(), IntegrityFixtures.workflow(WORKFLOW), null),
                    new TestSigning(Integer.MAX_VALUE));
            value(fixture.writer().fetch());
            return fixture;
        }

        @Test
        @DisplayName("GDR-FORMS-22: a call whose edits hold a file of another, frozen entry is refused, nothing written")
        void editsOfAnotherEntry(@Remote LocalRemote remote) {
            var seeded = seed(remote, "draft");
            try (var fixture = open(remote)) {
                var result = fixture.perform(AUTHOR, ATTESTATION, entry, "submit", List.of(
                        new GitTreeEdit.Put(file(entry), data("Second", "owner")), foreign(frozen)));

                assertAll(
                        () -> assertEquals(EDIT_REFUSED, result, "refused, naming no path"),
                        () -> assertEquals(seeded, tip(remote.repository(), branch), "the branch unchanged"),
                        () -> assertNull(tip(fixture.bareClone(), value(StoreReferences.draft("p-author", entry))),
                                "no draft written"));
            }
        }

        @Test
        @DisplayName("GDR-FORMS-22: a call whose draft holds a file of another, frozen entry is refused, the branch"
                + " unchanged")
        void draftOfAnotherEntry(@Remote LocalRemote remote) {
            var seeded = seed(remote, "draft");
            try (var fixture = open(remote)) {
                autosave(fixture, AUTHOR, entry, new GitTreeEdit.Put(file(entry), data("Second", "owner")),
                        foreign(frozen));

                var result = perform(fixture, AUTHOR, entry, "submit");

                assertAll(
                        () -> assertEquals(DRAFT_REFUSED, result, "refused, naming no path"),
                        () -> assertEquals(seeded, tip(remote.repository(), branch), "the branch unchanged"));
            }
        }

        @Test
        @DisplayName("GDR-FORMS-22: the counter of the collection is the library's to write: an edit of it is refused")
        void counterInTheEdits(@Remote LocalRemote remote) {
            var seeded = seed(remote, "draft");
            try (var fixture = open(remote)) {
                var result = fixture.perform(AUTHOR, ATTESTATION, entry, "submit", List.of(
                        new GitTreeEdit.Put(COLLECTION + "/.counter", new CounterCodec().encode(41L))));

                assertAll(
                        () -> assertEquals(EDIT_REFUSED, result, "refused"),
                        () -> assertEquals(seeded, tip(remote.repository(), branch), "the branch unchanged"));
            }
        }

        @Test
        @DisplayName("GDR-FORMS-22: a finalize whose draft holds a file of another entry is refused, main unchanged")
        void finalizeWithDraftOfAnotherEntry(@Remote LocalRemote remote) {
            var seeded = seed(remote, "review");
            var main = tip(remote.repository(), StoreReferences.MAIN);
            try (var fixture = open(remote)) {
                autosave(fixture, REVIEWER, entry, new GitTreeEdit.Delete(file(frozen)));

                var result = perform(fixture, REVIEWER, entry, "approve");

                assertAll(
                        () -> assertEquals(DRAFT_REFUSED, result, "a deletion is refused like a write"),
                        () -> assertEquals(seeded, tip(remote.repository(), branch), "the branch unchanged"),
                        () -> assertEquals(main, tip(remote.repository(), StoreReferences.MAIN), "main unchanged"));
            }
        }

        @Test
        @DisplayName("GDR-FORMS-22: a new entry still gets its number, its counter and its moved files")
        void newEntryKeepsTheWritesOfTheLibrary(@Remote LocalRemote remote) {
            seed(remote, "draft");
            var created = new DocumentKey(collection, Ulid.next());
            try (var fixture = open(remote)) {
                autosave(fixture, AUTHOR, created, summary(created, "Written in the draft.\n"));

                var result = performed(fixture.perform(AUTHOR, ATTESTATION, created, "submit",
                        List.of(new GitTreeEdit.Put(file(created), data("New", "owner")))));

                var saved = files(remote.repository(), branch);
                assertAll(
                        () -> assertEquals("R-002", result.key().id(), "the number"),
                        () -> assertEquals(new String(new CounterCodec().encode(2L),
                                        StandardCharsets.UTF_8), saved.get(COLLECTION + "/.counter"),
                                "the counter"),
                        () -> assertEquals("Written in the draft.\n",
                                saved.get(COLLECTION + "/R-002/narrative/summary.adoc"), "the moved file"),
                        () -> assertEquals(List.of(), saved.keySet().stream()
                                        .filter(path -> path.startsWith(directory(created))).toList(),
                                "nothing left under the ULID"));
            }
        }
    }

    @Nested
    @DisplayName("Documents with a branch of their own, merged whole by a finalize")
    class PerDocument {

        private final DocumentKey key = document();
        private final DocumentKey frozen = document();
        private final String target = StoreReferences.target(key);

        /** Main with a document in a frozen state, and the document of the call in {@code review} on its branch. */
        private ObjectId seed(LocalRemote remote) {
            Map<String, byte[]> onMain = new LinkedHashMap<>(storedWith(file(frozen), "Released", "owner", "released",
                    Map.of("README.adoc", bytes("= Register\n"))));
            var main = commit(remote.repository(), StoreReferences.MAIN, onMain);
            onMain.putAll(stored(file(key), "First", "owner", "review"));
            onMain.put(directory(key) + "narrative/summary.adoc", bytes("A summary.\n"));
            return commit(remote.repository(), target, onMain, main);
        }

        private Fixture open(LocalRemote remote) {
            var fixture = IntegrityFixtures.open(temp, remote, WORKFLOW);
            value(fixture.writer().fetch());
            return fixture;
        }

        @Test
        @DisplayName("GDR-FORMS-22: a finalize whose edits hold a file of a frozen document is refused, main unchanged")
        void finalizeWithEditsOfAnotherDocument(@Remote LocalRemote remote) {
            var seeded = seed(remote);
            var main = tip(remote.repository(), StoreReferences.MAIN);
            try (var fixture = open(remote)) {
                var result = fixture.perform(REVIEWER, ATTESTATION, key, "approve", List.of(foreign(frozen)));

                assertAll(
                        () -> assertEquals(EDIT_REFUSED, result, "refused"),
                        () -> assertEquals(seeded, tip(remote.repository(), target), "the working branch unchanged"),
                        () -> assertEquals(main, tip(remote.repository(), StoreReferences.MAIN), "main unchanged"));
            }
        }

        @Test
        @DisplayName("GDR-FORMS-22: a finalize whose draft holds a file of a frozen document is refused, main unchanged")
        void finalizeWithDraftOfAnotherDocument(@Remote LocalRemote remote) {
            var seeded = seed(remote);
            var main = tip(remote.repository(), StoreReferences.MAIN);
            try (var fixture = open(remote)) {
                autosave(fixture, REVIEWER, key, foreign(frozen));

                var result = perform(fixture, REVIEWER, key, "approve");

                assertAll(
                        () -> assertEquals(DRAFT_REFUSED, result, "refused"),
                        () -> assertEquals(seeded, tip(remote.repository(), target), "the working branch unchanged"),
                        () -> assertEquals(main, tip(remote.repository(), StoreReferences.MAIN), "main unchanged"));
            }
        }

        @Test
        @DisplayName("GDR-FORMS-22: a draft put back to what it started from is saved again")
        void draftPutBack(@Remote LocalRemote remote) {
            seed(remote);
            try (var fixture = open(remote)) {
                autosave(fixture, REVIEWER, key, foreign(frozen));
                autosave(fixture, REVIEWER, key,
                        new GitTreeEdit.Put(file(frozen), data("Released", "owner")),
                        summary(key, "Own content.\n"));

                performed(perform(fixture, REVIEWER, key, "note"));

                assertEquals("Own content.\n", files(remote.repository(), target)
                        .get(directory(key) + "narrative/summary.adoc"), "the content of the document is saved");
            }
        }

        static Stream<Arguments> writesDuringTheCall() {
            BiConsumer<Fixture, Attempted> autosave = (fixture, attempted) -> autosave(fixture, attempted.caller(),
                    attempted.key(), foreign(attempted.other()));
            BiConsumer<Fixture, Attempted> mode = (fixture, attempted) -> autosave(fixture, attempted.caller(),
                    attempted.key(), new GitTreeEdit.Put(file(attempted.other()),
                            data("Released", "owner"), GitTreeEdit.Mode.EXECUTABLE_FILE));
            BiConsumer<Fixture, Attempted> removal = (fixture, attempted) -> autosave(fixture, attempted.caller(),
                    attempted.key(), new GitTreeEdit.Delete(file(attempted.other())));
            BiConsumer<Fixture, Attempted> binary = (fixture, attempted) -> {
                var binaries = fixture.writer().binaries();
                var content = bytes("not of this document");
                var uploaded = value(binaries.upload(new ByteArrayInputStream(content), content.length,
                        Long.MAX_VALUE, BinaryCheck.none()));
                value(binaries.draft(attempted.caller(), attempted.key(), List.of(),
                        Map.of(directory(attempted.other()) + "files/" + Ulid.next() + ".bin", uploaded), Map.of(),
                        "Upload"));
            };
            return Stream.of(Arguments.of("an autosave of the store", autosave),
                    Arguments.of("an autosave that changes the mode only", mode),
                    Arguments.of("an autosave that deletes the file", removal),
                    Arguments.of("an uploaded file", binary));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("writesDuringTheCall")
        @DisplayName("GDR-FORMS-22: a draft file outside the directory written between the check and the save is refused"
                + " on the attempt")
        void draftWrittenAfterTheCheck(String description, BiConsumer<Fixture, Attempted> write,
                @Remote LocalRemote remote) {
            var seeded = seed(remote);
            var main = tip(remote.repository(), StoreReferences.MAIN);
            var caller = TestPersons.caller("p-late");
            try (var fixture = open(remote)) {
                // the lookups are the resolution and the save: the write lands before the save
                TestPersons.beforeLookup(caller, 1, () -> write.accept(fixture, new Attempted(caller, key, frozen)));

                var result = perform(fixture, caller, key, "approve");

                assertAll(
                        () -> assertEquals(DRAFT_REFUSED, result, description),
                        () -> assertEquals(seeded, tip(remote.repository(), target), "the working branch unchanged"),
                        () -> assertEquals(main, tip(remote.repository(), StoreReferences.MAIN), "main unchanged"));
            } finally {
                TestPersons.forget(caller);
            }
        }

        @Test
        @DisplayName("GDR-FORMS-22: an intermediate save with an edit or a draft outside the directory writes no draft")
        void intermediateSave(@Remote LocalRemote remote) {
            seedMain(remote);
            var draft = value(StoreReferences.draft("p-author", key));
            try (var fixture = open(remote)) {
                var edited = fixture.perform(AUTHOR, ATTESTATION, key, "edit", List.of(foreign(frozen)));
                var afterEdit = tip(fixture.bareClone(), draft);
                autosave(fixture, AUTHOR, key, foreign(frozen));
                var drafted = tip(fixture.bareClone(), draft);

                var onto = fixture.perform(AUTHOR, ATTESTATION, key, "edit", List.of(summary(key, "Own.\n")));

                assertAll(
                        () -> assertEquals(EDIT_REFUSED, edited, "the edit"),
                        () -> assertNull(afterEdit, "no draft written"),
                        () -> assertEquals(DRAFT_REFUSED, onto, "an own edit onto a draft with a file of another one"),
                        () -> assertEquals(drafted, tip(fixture.bareClone(), draft), "the draft unchanged"));
            }
        }

        @Test
        @DisplayName("GDR-FORMS-22: attach and detach onto a draft with a file of another document are refused, nothing"
                + " uploaded")
        void attachments(@Remote LocalRemote remote) {
            seed(remote);
            var content = bytes("an offer");
            try (var fixture = open(remote)) {
                autosave(fixture, AUTHOR, key, foreign(frozen));
                var draft = value(StoreReferences.draft("p-author", key));
                var drafted = tip(fixture.bareClone(), draft);
                var attachments = new Attachments(fixture.writer(), DocumentTransitionsTest.perDocument(),
                        DocumentTransitionsTest.schema(), IntegrityFixtures.workflow(WORKFLOW).units(), null);
                var attachment = Objects.requireNonNull(Attachment.of(Ulid.next(), "offer.txt", "text/plain",
                        content.length).value());
                var stream = new ByteArrayInputStream(content);

                var attached = attachments.attach(AUTHOR, key, "offer.txt", "text/plain", stream, content.length,
                        "Attach");
                var detached = attachments.detach(AUTHOR, key, attachment, "Detach");

                assertAll(
                        () -> assertEquals(new FormsResult<>(MALFORMED, null, FOREIGN_DRAFT), attached, "attach"),
                        () -> assertEquals(content.length, stream.available(), "nothing read"),
                        () -> assertEquals(new FormsResult<>(MALFORMED, null, FOREIGN_DRAFT), detached, "detach"),
                        () -> assertEquals(drafted, tip(fixture.bareClone(), draft), "the draft unchanged"));
            }
        }

        @Test
        @DisplayName("GDR-FORMS-22: a transition that stays in its state, called with an edit outside the directory only,"
                + " is refused, nothing pushed")
        void stayingTransitionWithForeignEditOnly(@Remote LocalRemote remote) {
            var main = seedMain(remote);
            try (var fixture = IntegrityFixtures.open(temp, remote, IntegrityFixtures.WORKFLOW)) {
                var submitted = submitted(fixture, key);

                var signedOff = fixture.perform(REVIEWER, ATTESTATION, key, "note", List.of(foreign(frozen)));

                assertAll(
                        () -> assertEquals(EDIT_REFUSED, signedOff, "not performed"),
                        () -> assertEquals(ObjectId.fromString(submitted), tip(remote.repository(), target),
                                "nothing pushed"),
                        () -> assertEquals(main, tip(remote.repository(), StoreReferences.MAIN), "main unchanged"));
            }
        }

        @Test
        @DisplayName("GDR-FORMS-22: complete and reopen of a stage refuse an edit and a draft outside the directory")
        void stageOperations(@Remote LocalRemote remote) {
            var seeded = StageOperationsTest.seed(remote, key, "draft",
                    StageOperationsTest.completed(Map.of("relevant", false)), null, null);
            try (var fixture = DocumentTransitionsTest.open(temp, remote, StageOperationsTest.definition(false),
                         new TestSigning(Integer.MAX_VALUE))) {
                value(fixture.writer().fetch());

                var completed = fixture.transitions().complete(AUTHOR, ATTESTATION, key, "triage",
                        Change.of(List.of(foreign(frozen)), "Complete"));
                autosave(fixture, AUTHOR, key, foreign(frozen));
                var reopened = fixture.transitions().reopen(AUTHOR, ATTESTATION, key, "triage",
                        Change.of(List.of(), "Reopen"));

                assertAll(
                        () -> assertEquals(EDIT_REFUSED, completed, "complete with an edit"),
                        () -> assertEquals(DRAFT_REFUSED, reopened, "reopen with a draft"),
                        () -> assertEquals(seeded, tip(remote.repository(), target), "the branch unchanged"));
            }
        }

        @Test
        @DisplayName("GDR-FORMS-22: an edit outside the directory is refused before a right is asked and the user is"
                + " verified, a draft after the right")
        void orderOfTheChecks(@Remote LocalRemote remote) {
            seed(remote);
            var check = new Recording(Map.of());
            List<VerificationRequest> verifications = new ArrayList<>();
            var guarded = IntegrityFixtures.workflow(IntegrityFixtures.withClauses(WORKFLOW, "approve",
                    "step-up yes", "right approve"));
            try (var fixture = DocumentTransitionsTest.openChecked(temp, remote,
                         DocumentTransitionsTest.perDocumentDefinition(guarded), new TestSigning(Integer.MAX_VALUE),
                         request -> {
                             verifications.add(request);
                             return VerificationResult.VERIFIED;
                         }, check)) {
                value(fixture.writer().fetch());

                var edited = fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of(foreign(frozen)));
                var onFrozen = fixture.perform(AUTHOR, ATTESTATION, frozen, "approve", List.of(foreign(key)));
                var unknown = fixture.perform(AUTHOR, ATTESTATION, key, "missing", List.of(foreign(frozen)));
                var askedForTheEdit = List.copyOf(check.rights());
                autosave(fixture, AUTHOR, key, foreign(frozen));
                var drafted = perform(fixture, AUTHOR, key, "approve");

                assertAll(
                        () -> assertEquals(EDIT_REFUSED, edited, "the edit"),
                        () -> assertEquals(EDIT_REFUSED, onFrozen, "before the state is read, so also a frozen one"),
                        () -> assertEquals(EDIT_REFUSED, unknown, "before the transition is looked up"),
                        () -> assertEquals(List.of(), askedForTheEdit, "no right asked"),
                        () -> assertEquals(DRAFT_REFUSED, drafted, "the draft"),
                        () -> assertEquals(List.of("approve"), check.rights(), "after the right"),
                        () -> assertEquals(List.of(), verifications, "the user never verified"));
            }
        }
    }

    /** A call that runs while a write of its caller lands, and the document that write belongs to. */
    private record Attempted(Caller caller, DocumentKey key, DocumentKey other) {
    }
}
