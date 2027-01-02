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
import static de.cuioss.git.document.forms.DocumentTransitionsTest.bytes;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.directory;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.document;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.tip;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.value;
import static de.cuioss.git.document.forms.IntegrityFixtures.performed;
import static de.cuioss.git.document.forms.IntegrityFixtures.refused;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.forms.AccessCheckTest.Recording;
import de.cuioss.git.document.forms.DocumentTransitions.Change;
import de.cuioss.git.document.forms.DocumentTransitions.Result;
import de.cuioss.git.document.forms.DocumentTransitionsTest.Fixture;
import de.cuioss.git.document.forms.DocumentTransitionsTest.TestSigning;
import de.cuioss.git.document.store.Caller;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.SigningKeySource;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.Ulid;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The right of the act {@code save} of the current state for content a call takes from the draft of its caller (GDR-FORMS-5) against a
 * {@code git-testing} local remote: a transition on {@code save} or {@code finalize} and a stage operation, called
 * without edits, ask the right of the act {@code save} of the state when the draft of the caller holds changed
 * content, whoever wrote it there, so a denied caller ends {@link FormsOutcome#ACCESS_DENIED} with the branch unchanged; the same calls without
 * changed content in the draft ask only the right of their operation; and content written into the draft after the
 * check is not saved.
 * <p>
 * The workflow, the rights, the outcomes and the details are the contract and kept as literals; ULIDs are generated.
 */
@EnableGeneratorController
@EnableTestLogger(rootLevel = TestLogLevel.DEBUG)
@DisplayName("DocumentTransitions, the right of the act save for draft content (GDR-FORMS-5)")
class SaveRightOnDraftContentTest {

    private static final Caller AUTHOR = TestPersons.caller("p-author");

    /** A changed content of each state needs the right of its act {@code save}, beside the right of each transition. */
    private static final String RIGHTS = """
            start draft

            state draft
                link next save [noop] ()
                    mechanism save
                    right edit
                    do doc.perform
                        performed -> draft
                link next edit [noop] ()
                    mechanism intermediate-save
                    do doc.perform
                        performed -> draft
                link next submit [noop] ()
                    mechanism save
                    right submit
                    do doc.perform
                        performed -> review

            state review
                link next save [noop] ()
                    mechanism save
                    right amend
                    do doc.perform
                        performed -> review
                link next approve [noop] ()
                    mechanism finalize
                    step-up no
                    right approve
                    do doc.perform
                        performed -> approved

            state approved terminal done success
                finalized
            """;

    /** The stage of the workflow of {@link #RIGHTS}. */
    private static final String STAGES = """
            stages:
              - { name: triage, part: triage }
            """;

    private static final Result CONTENT_DENIED = refused(FormsOutcome.ACCESS_DENIED,
            "access: denied for changed content");

    private static final Map<String, Object> TRIAGED = StageOperationsTest.completed(Map.of("relevant", false));

    @TempDir
    Path temp;

    private Fixture open(LocalRemote remote, AccessCheck check) {
        var fixture = DocumentTransitionsTest.openChecked(temp, remote,
                StageOperationsTest.definition(TestWorkflow.of(RIGHTS, STAGES)),
                new TestSigning(Integer.MAX_VALUE), DocumentTransitionsTest.VERIFY_EVERY, check);
        value(fixture.writer().fetch());
        return fixture;
    }

    private static GitTreeEdit notes(DocumentKey key, String text) {
        return new GitTreeEdit.Put(directory(key) + StageOperationsTest.NOTES, bytes(text));
    }

    /** Writes into the draft of a caller as an autosave does, through the store and past the transitions. */
    private static void autosave(Fixture fixture, Caller caller, DocumentKey key, GitTreeEdit edit) {
        value(fixture.writer().draft(caller, key, List.of(edit), "Autosave"));
    }

    private static Result perform(Fixture fixture, DocumentKey key, String transition) {
        return fixture.perform(AUTHOR, ATTESTATION, key, transition, List.of());
    }

    private static Result complete(Fixture fixture, Caller caller, DocumentKey key) {
        return fixture.transitions().complete(caller, ATTESTATION, key, "triage", Change.of(List.of(), "Complete"));
    }

    @Test
    @DisplayName("GDR-FORMS-5: the act save with edits asks its own right alone: denied, branch unchanged")
    void saveWithEditsIsDenied(@Remote LocalRemote remote) {
        var key = document();
        var seeded = StageOperationsTest.seed(remote, key, "draft", TRIAGED, null, null);
        var check = new Recording(Map.of("edit", AccessResult.DENIED));
        try (var fixture = open(remote, check)) {
            var result = fixture.perform(AUTHOR, ATTESTATION, key, "save", List.of(notes(key, "Changed.\n")));

            assertAll(
                    () -> assertEquals(refused(FormsOutcome.ACCESS_DENIED, "access: denied"), result, "the outcome"),
                    () -> assertEquals(List.of("edit"), check.rights(), "the right of the act save, once"),
                    () -> assertEquals(seeded, tip(remote.repository(), StoreReferences.target(key)),
                            "the target branch unchanged"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: another act with edits asks its own right, then the right of the act save: denied,"
            + " branch unchanged")
    void otherActWithEditsIsDenied(@Remote LocalRemote remote) {
        var key = document();
        var seeded = StageOperationsTest.seed(remote, key, "draft", TRIAGED, null, null);
        var check = new Recording(Map.of("edit", AccessResult.DENIED));
        try (var fixture = open(remote, check)) {
            var result = fixture.perform(AUTHOR, ATTESTATION, key, "submit", List.of(notes(key, "Changed.\n")));

            assertAll(
                    () -> assertEquals(CONTENT_DENIED, result, "the outcome"),
                    () -> assertEquals(List.of("submit", "edit"), check.rights(),
                            "the right of the transition, then the right of the act save"),
                    () -> assertEquals(seeded, tip(remote.repository(), StoreReferences.target(key)),
                            "the target branch unchanged"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: a save transition without edits that would save changed draft content asks the right"
            + " of the act save: denied, branch unchanged")
    void saveTransitionWithDraftContentIsDenied(@Remote LocalRemote remote) {
        var key = document();
        var seeded = StageOperationsTest.seed(remote, key, "draft", TRIAGED, null, null);
        var check = new Recording(Map.of("edit", AccessResult.DENIED));
        try (var fixture = open(remote, check)) {
            autosave(fixture, AUTHOR, key, notes(key, "Written past the check.\n"));

            var result = perform(fixture, key, "submit");

            assertAll(
                    () -> assertEquals(CONTENT_DENIED, result, "the outcome"),
                    () -> assertEquals(List.of("submit", "edit"), check.rights(),
                            "the right of the transition, then the right of the act save"),
                    () -> assertEquals(seeded, tip(remote.repository(), StoreReferences.target(key)),
                            "the target branch unchanged"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: a draft that changes only the mode of a file holds changed content, so the right of the"
            + " state is asked: denied, branch unchanged")
    void modeOnlyChangeInTheDraftIsContent(@Remote LocalRemote remote) {
        var key = document();
        var seeded = StageOperationsTest.seed(remote, key, "draft", TRIAGED, null, null);
        var check = new Recording(Map.of("edit", AccessResult.DENIED));
        try (var fixture = open(remote, check)) {
            // the notes as the branch holds them, a file the library does not write itself
            autosave(fixture, AUTHOR, key, new GitTreeEdit.Put(directory(key) + StageOperationsTest.NOTES,
                    bytes("Notes.\n"), GitTreeEdit.Mode.EXECUTABLE_FILE));

            var result = perform(fixture, key, "submit");

            assertAll(
                    () -> assertEquals(CONTENT_DENIED, result, "the outcome"),
                    () -> assertEquals(List.of("submit", "edit"), check.rights(),
                            "the right of the transition, then the right of the act save"),
                    () -> assertEquals(seeded, tip(remote.repository(), StoreReferences.target(key)),
                            "the target branch unchanged"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: a finalize transition without edits that would save changed draft content asks the"
            + " right of the act save: denied, branch unchanged, no version")
    void finalizeTransitionWithDraftContentIsDenied(@Remote LocalRemote remote) {
        var key = document();
        var seeded = StageOperationsTest.seed(remote, key, "review", TRIAGED, null, null);
        var main = tip(remote.repository(), StoreReferences.MAIN);
        var check = new Recording(Map.of("amend", AccessResult.DENIED));
        try (var fixture = open(remote, check)) {
            autosave(fixture, AUTHOR, key, notes(key, "Written past the check.\n"));

            var result = perform(fixture, key, "approve");

            assertAll(
                    () -> assertEquals(CONTENT_DENIED, result, "the outcome"),
                    () -> assertEquals(List.of("approve", "amend"), check.rights(),
                            "the right of the transition, then the right of the act save"),
                    () -> assertEquals(seeded, tip(remote.repository(), StoreReferences.target(key)),
                            "the target branch unchanged"),
                    () -> assertEquals(main, tip(remote.repository(), StoreReferences.MAIN), "main unchanged"),
                    () -> assertNull(tip(remote.repository(), StoreReferences.version(key, 1)), "no version"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: complete without edits that would save changed draft content asks the right of the"
            + " state: denied, branch unchanged")
    void completeWithDraftContentIsDenied(@Remote LocalRemote remote) {
        var key = document();
        var seeded = StageOperationsTest.seed(remote, key, "draft", Map.of("relevant", true), null, null);
        var check = new Recording(Map.of("edit", AccessResult.DENIED));
        try (var fixture = open(remote, check)) {
            autosave(fixture, AUTHOR, key, new GitTreeEdit.Put(directory(key) + "parts/triage.yaml",
                    StageOperationsTest.part("triage", Map.of("relevant", false))));

            var result = complete(fixture, AUTHOR, key);

            assertAll(
                    () -> assertEquals(CONTENT_DENIED, result, "the outcome"),
                    () -> assertEquals(List.of("edit"), check.rights(), "the right of the act save"),
                    () -> assertEquals(seeded, tip(remote.repository(), StoreReferences.target(key)),
                            "the target branch unchanged"),
                    () -> assertEquals(Map.of("relevant", true), StageOperationsTest.partOnRemote(remote, key,
                            "triage"), "the part as it was, not completed"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: the same calls without changed content in the draft do not ask the right of the act save")
    void withoutDraftContentOnlyTheOperationIsAsked(@Remote LocalRemote remote) {
        var submitted = document();
        var approved = document();
        var completed = document();
        StageOperationsTest.seed(remote, submitted, "draft", TRIAGED, null, null);
        var main = tip(remote.repository(), StoreReferences.MAIN);
        DocumentTransitionsTest.commit(remote.repository(), StoreReferences.target(approved),
                moved(remote, submitted, approved, "review"), main);
        var open = moved(remote, submitted, completed, "draft");
        open.put(directory(completed) + "parts/triage.yaml", StageOperationsTest.part("triage",
                Map.of("relevant", false)));
        DocumentTransitionsTest.commit(remote.repository(), StoreReferences.target(completed), open, main);
        // every right of an act save is denied: a call that asked for one would end ACCESS_DENIED
        var check = new Recording(Map.of("edit", AccessResult.DENIED, "amend", AccessResult.DENIED));
        try (var fixture = open(remote, check)) {
            // a draft that holds the content of the branch, as an autosave of an unchanged form writes it
            autosave(fixture, AUTHOR, submitted, notes(submitted, "Notes.\n"));

            var save = performed(perform(fixture, submitted, "submit"));
            var finalize = performed(perform(fixture, approved, "approve"));
            var stage = performed(complete(fixture, AUTHOR, completed));

            assertAll(
                    () -> assertEquals(List.of("submit", "approve"), check.rights(),
                            "the rights of the two transitions; the stage operation declares none"),
                    () -> assertNull(save.version(), "the save transition saved"),
                    () -> assertEquals(1, Objects.requireNonNull(finalize.version()).number(),
                            "the finalize transition finalized"),
                    () -> assertEquals(stage.commitId(), Objects.requireNonNull(tip(remote.repository(),
                            StoreReferences.target(completed))).name(), "the stage operation saved"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: a new document performed without edits and without a draft holds no content: the right"
            + " of the act save is not asked, and the save is not refused as content written meanwhile")
    void newDocumentWithoutContent(@Remote LocalRemote remote) {
        DocumentTransitionsTest.seedMain(remote);
        var key = document();
        var check = new Recording(Map.of("edit", AccessResult.DENIED));
        try (var fixture = open(remote, check)) {
            var created = perform(fixture, key, "submit");

            assertAll(
                    () -> assertEquals(List.of("submit"), check.rights(), "the right of the transition alone"),
                    () -> assertEquals(FormsOutcome.STAGES_OPEN, created.outcome(),
                            "the save went on to its checks, which find the stage of a document without data open"),
                    () -> assertNull(tip(remote.repository(), StoreReferences.target(key)), "nothing saved"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: content written into the draft after the check is not saved; the retry asks the right"
            + " of the act save")
    void draftWrittenAfterTheCheckDoesNotSlipPast(@Remote LocalRemote remote) {
        var key = document();
        var seeded = StageOperationsTest.seed(remote, key, "draft", TRIAGED, null, null);
        var check = new Recording(Map.of("edit", AccessResult.DENIED));
        var caller = TestPersons.caller("p-slipping");
        try (var fixture = open(remote, check)) {
            // after the resolution and the check, before the draft write of the transition
            TestPersons.beforeLookup(caller, 1, () -> autosave(fixture, caller, key,
                    notes(key, "Written between the check and the save.\n")));

            var first = fixture.perform(caller, ATTESTATION, key, "submit", List.of());
            var asked = List.copyOf(check.rights());
            var retried = fixture.perform(caller, ATTESTATION, key, "submit", List.of());

            assertAll(
                    () -> assertEquals(new FormsResult.PassedOn(new StoreResult.PassedOn(GitOutcome.CONFLICT)),
                            first.outcome(), "the first call is refused on its attempt"),
                    () -> assertEquals(Optional.of("draft: content written during the call"), first.detail(),
                            "naming the rule, no content"),
                    () -> assertEquals(List.of("submit"), asked, "the first call found no content to ask for"),
                    () -> assertEquals(CONTENT_DENIED, retried, "the retry finds the content and asks"),
                    () -> assertEquals(seeded, tip(remote.repository(), StoreReferences.target(key)),
                            "the target branch unchanged"));
        } finally {
            TestPersons.forget(caller);
        }
    }

    /**
     * A key source that runs an action once, while a save signs its commit: the save has read the draft by then, so a
     * draft write of the action is newer than what the save applies, and the save keeps that draft.
     */
    private static final class DuringSave implements SigningKeySource {

        private final TestSigning signing = new TestSigning(Integer.MAX_VALUE);
        private final AtomicReference<Runnable> action = new AtomicReference<>();

        @Override
        public String id() {
            return signing.id();
        }

        @Override
        public StoreResult<byte[]> sign(String keyReference, byte[] data) {
            var once = action.getAndSet(null);
            if (once != null) {
                once.run();
            }
            return signing.sign(keyReference, data);
        }

        @Override
        public StoreResult<String> publicKey(String keyReference) {
            return signing.publicKey(keyReference);
        }
    }

    /**
     * Submits a document with an edit of its author while an autosave of the author lands, and returns the fixture
     * whose clone holds that newer draft.
     */
    private Fixture submittedWithNewerDraft(LocalRemote remote, DocumentKey key, AccessCheck check, GitTreeEdit saved,
            GitTreeEdit newer) {
        StageOperationsTest.seed(remote, key, "draft", TRIAGED, null, null);
        var during = new DuringSave();
        var fixture = DocumentTransitionsTest.openChecked(temp, remote,
                StageOperationsTest.definition(TestWorkflow.of(RIGHTS, STAGES)), during,
                DocumentTransitionsTest.VERIFY_EVERY, check);
        value(fixture.writer().fetch());
        during.action.set(() -> autosave(fixture, AUTHOR, key, newer));
        performed(fixture.perform(AUTHOR, ATTESTATION, key, "submit", List.of(saved)));
        assertNull(during.action.get(), "the newer draft was written during the save");
        return fixture;
    }

    private static GitTreeEdit titled(DocumentKey key, String title) {
        return new GitTreeEdit.Put(directory(key) + DocumentLayout.DOCUMENT_FILE,
                DocumentTransitionsTest.data(title, "owner"));
    }

    private static Object title(LocalRemote remote, DocumentKey key) {
        return DocumentTransitionsTest.decoded(remote, StoreReferences.target(key), key).get("title");
    }

    @Test
    @DisplayName("GDR-FORMS-5: after a save that kept a newer draft, a call whose draft adds no content is not asked"
            + " for the right of the act save")
    void newerDraftWithoutNewContent(@Remote LocalRemote remote) {
        var key = document();
        var check = new Recording(Map.of("amend", AccessResult.DENIED));
        try (var fixture = submittedWithNewerDraft(remote, key, check, notes(key, "Saved.\n"),
                     notes(key, "Saved.\n"))) {

            var approved = performed(perform(fixture, key, "approve"));

            assertAll(
                    () -> assertEquals(List.of("submit", "edit", "approve"), check.rights(),
                            "the content of the draft is saved already, so nothing asks for amend"),
                    () -> assertEquals(1, Objects.requireNonNull(approved.version()).number(), "performed"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: after a save that kept a newer draft, a draft that takes the saved content back is"
            + " changed content: the right of the act save is asked, and its holder performs the call")
    void newerDraftTakesSavedContentBack(@Remote LocalRemote remote) {
        var key = document();
        var check = new Recording(Map.of());
        try (var fixture = submittedWithNewerDraft(remote, key, check, notes(key, "Saved.\n"),
                     notes(key, "Notes.\n"))) {

            var approved = perform(fixture, key, "approve");

            assertAll(
                    () -> assertEquals(FormsOutcome.OK, approved.outcome(), () -> "performed: " + approved.detail()),
                    () -> assertEquals(List.of("submit", "edit", "approve", "amend"), check.rights(),
                            "the right of the act save is asked"),
                    () -> assertEquals("Notes.\n", DocumentTransitionsTest.files(remote.repository(),
                                    StoreReferences.target(key)).get(directory(key) + StageOperationsTest.NOTES),
                            "the content taken back is saved"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: a field the newer draft takes back to its value before the save is taken back")
    void newerDraftTakesSavedFieldBack(@Remote LocalRemote remote) {
        var key = document();
        var check = new Recording(Map.of());
        try (var fixture = submittedWithNewerDraft(remote, key, check, titled(key, "Saved title"),
                     titled(key, "A title"))) {
            var saved = title(remote, key);

            performed(perform(fixture, key, "approve"));

            assertAll(
                    () -> assertEquals("Saved title", saved, "the first save"),
                    () -> assertEquals("A title", title(remote, key), "the value the author took back"),
                    () -> assertEquals(List.of("submit", "edit", "approve", "amend"), check.rights(),
                            "the right of the act save is asked"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: a field the newer draft only repeats does not undo a later change of another writer")
    void newerDraftDoesNotUndoAnotherWriter(@Remote LocalRemote remote) {
        var key = document();
        var check = new Recording(Map.of());
        try (var fixture = submittedWithNewerDraft(remote, key, check, titled(key, "Saved title"),
                     notes(key, "More notes.\n"))) {
            var target = StoreReferences.target(key);
            Map<String, byte[]> files = new LinkedHashMap<>();
            DocumentTransitionsTest.files(remote.repository(), target)
                    .forEach((path, content) -> files.put(path, bytes(content)));
            files.put(directory(key) + DocumentLayout.DOCUMENT_FILE,
                    DocumentTransitionsTest.data("Title of another writer", "owner"));
            DocumentTransitionsTest.commit(remote.repository(), target, files,
                    Objects.requireNonNull(tip(remote.repository(), target)));

            performed(perform(fixture, key, "approve"));

            assertAll(
                    () -> assertEquals("Title of another writer", title(remote, key), "the later value stays"),
                    () -> assertEquals("More notes.\n", DocumentTransitionsTest.files(remote.repository(), target)
                            .get(directory(key) + StageOperationsTest.NOTES), "the new content of the draft is saved"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5, GDR-FORMS-9: the newer draft of an entry a save numbered is content under its former"
            + " key, also when it repeats the saved content: the right of the act save is asked, and nothing is saved")
    void newerDraftOfANumberedEntry(@Remote LocalRemote remote) {
        DocumentTransitionsTest.seedMain(remote);
        var kind = DocumentTransitionsTest.numbered();
        var key = new DocumentKey(DocumentTransitionsTest.collection(kind), Ulid.next());
        var check = new Recording(Map.of());
        var during = new DuringSave();
        var workflow = TestWorkflow.of(RIGHTS);
        try (var fixture = DocumentTransitionsTest.openChecked(temp, remote,
                     DocumentTransitionsTest.defined(kind, DocumentTransitionsTest.schema(), workflow, null), during,
                     DocumentTransitionsTest.VERIFY_EVERY, check)) {
            value(fixture.writer().fetch());
            var entry = new GitTreeEdit.Put(directory(key) + DocumentLayout.DOCUMENT_FILE,
                    DocumentTransitionsTest.data("An entry", "owner"));
            during.action.set(() -> autosave(fixture, AUTHOR, key, entry));
            var first = performed(fixture.perform(AUTHOR, ATTESTATION, key, "submit", List.of(entry)));
            check.requests.clear();

            var second = perform(fixture, key, "submit");

            assertAll(
                    () -> assertEquals("R-001", first.key().id(), "the first save numbered the entry"),
                    () -> assertEquals(List.of("submit", "edit"), check.rights(), "the right of the act save is asked"),
                    () -> assertEquals(refused(new FormsResult.PassedOn(StoreOutcome.MALFORMED),
                            directory(key) + DocumentLayout.DOCUMENT_FILE + ": missing file"), second,
                            "the entry is under its number"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: a value another save of the same draft applied meanwhile does not undo a later change of"
            + " another writer")
    void overlappingSaveOfTheSameDraft(@Remote LocalRemote remote) {
        DocumentTransitionsTest.seedMain(remote);
        var key = document();
        var target = StoreReferences.target(key);
        var during = new DuringSave();
        var caller = TestPersons.caller("p-overlapping");
        var changed = new GitTreeEdit.Put(directory(key) + DocumentLayout.DOCUMENT_FILE,
                DocumentTransitionsTest.data("Changed", "owner"));
        var newer = new GitTreeEdit.Put(directory(key) + DocumentLayout.DOCUMENT_FILE,
                DocumentTransitionsTest.data("Changed", "another owner"));
        try (var fixture = DocumentTransitionsTest.openChecked(temp, remote,
                     DocumentTransitionsTest.perDocumentDefinition(
                             IntegrityFixtures.workflow(IntegrityFixtures.WORKFLOW)),
                     during, DocumentTransitionsTest.VERIFY_EVERY, new Recording(Map.of()))) {
            IntegrityFixtures.submitted(fixture, key);
            // the call has written its draft and looks its caller up for the save: another call of the same caller
            // saves that draft and keeps a newer one, then another writer changes the saved field
            TestPersons.beforeLookup(caller, 2, () -> {
                during.action.set(() -> autosave(fixture, caller, key, newer));
                performed(IntegrityFixtures.perform(fixture, caller, key, "note"));
                Map<String, byte[]> files = new LinkedHashMap<>();
                DocumentTransitionsTest.files(remote.repository(), target)
                        .forEach((path, content) -> files.put(path, bytes(content)));
                files.put(directory(key) + DocumentLayout.DOCUMENT_FILE,
                        DocumentTransitionsTest.data("Title of another writer", "owner"));
                DocumentTransitionsTest.commit(remote.repository(), target, files,
                        Objects.requireNonNull(tip(remote.repository(), target)));
            });

            performed(fixture.perform(caller, ATTESTATION, key, "note", List.of(changed)));

            var saved = DocumentTransitionsTest.decoded(remote, target, key);
            assertAll(
                    () -> assertEquals("Title of another writer", saved.get("title"), "the later value stays"),
                    () -> assertEquals("another owner", saved.get("owner"), "the new content of the draft is saved"));
        } finally {
            TestPersons.forget(caller);
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: a draft that shares no commit with the branch of another writer deletes none of its"
            + " fields")
    void draftWithoutACommonCommit(@Remote LocalRemote remote) {
        var key = document();
        var target = StoreReferences.target(key);
        var path = directory(key) + DocumentLayout.DOCUMENT_FILE;
        try (var fixture = IntegrityFixtures.open(temp, remote, IntegrityFixtures.WORKFLOW)) {
            // the clone holds neither main nor this branch, so the draft of the call has no parent
            DocumentTransitionsTest.commit(remote.repository(), target,
                    DocumentTransitionsTest.stored(path, "Title of another writer", "owner", "draft"));

            performed(fixture.perform(AUTHOR, ATTESTATION, key, "submit",
                    List.of(new GitTreeEdit.Put(path, DocumentTransitionsTest.data("Changed", null)))));

            var saved = DocumentTransitionsTest.decoded(remote, target, key);
            assertAll(
                    () -> assertEquals("Changed", saved.get("title"), "the field of the draft"),
                    () -> assertEquals("owner", saved.get("owner"), "the field only the other writer has"));
        }
    }

    /** The files of a seeded document under the directory of another key, in a state. */
    private static Map<String, byte[]> moved(LocalRemote remote, DocumentKey from, DocumentKey to, String state) {
        Map<String, byte[]> files = new LinkedHashMap<>();
        DocumentTransitionsTest.files(remote.repository(), StoreReferences.target(from)).forEach((path, content) ->
                files.put(path.replace(from.id(), to.id()), bytes(content)));
        files.putAll(DocumentTransitionsTest.stored(directory(to) + DocumentLayout.DOCUMENT_FILE, "A title", "owner",
                state));
        return files;
    }
}
