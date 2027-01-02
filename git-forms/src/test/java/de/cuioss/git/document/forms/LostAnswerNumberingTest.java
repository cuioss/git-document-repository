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
import static de.cuioss.git.document.forms.DocumentTransitionsTest.data;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.files;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.numbered;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.schema;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.forms.DocumentTransitions.Result;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Repository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * A numbered entry is created once (GDR-FORMS-9): the first save of a new entry reaches the remote and its answer is
 * lost ({@link ScriptedOperations#loseAcknowledgment}), the caller gets {@code UNREACHABLE} without a number and
 * performs the transition again under the key of its draft. The second call finds the entry the first one created,
 * names it and allocates no second number. The numbering {@code R-001} is a literal, being the contract.
 */
@DisplayName("Running numbers: a repeat after a lost answer creates no second entry (GDR-FORMS-9)")
class LostAnswerNumberingTest {

    private static final String COUNTER = COLLECTION + "/" + DocumentLayout.COUNTER_FILE;

    private static final String TEMPLATE = "templates/item.adoc.tpl";

    @TempDir
    Path temp;

    /** The edit of the draft of a new entry under its ULID key. */
    private static List<GitTreeEdit> newEntry(DocumentKey draft, String title) {
        return List.of(new GitTreeEdit.Put(COLLECTION + "/" + draft.id() + "/document.yaml", data(title, "owner")));
    }

    private static String branch() {
        return StoreReferences.target(new DocumentKey(DocumentTransitionsTest.collection(numbered()), "R-001"));
    }

    /** The entries the collection branch of the remote holds, by their directory names. */
    private static TreeSet<String> entries(Map<String, String> onRemote) {
        return onRemote.keySet().stream()
                .filter(path -> path.startsWith(COLLECTION + "/") && path.endsWith("/document.yaml"))
                .map(path -> path.substring(COLLECTION.length() + 1, path.length() - "/document.yaml".length()))
                .collect(Collectors.toCollection(TreeSet::new));
    }

    private static String tip(Repository remote) throws IOException {
        return Objects.requireNonNull(remote.exactRef(branch()), "the collection branch exists").getObjectId().name();
    }

    private DocumentTransitionsTest.Fixture open(LocalRemote remote, String name, ScriptedOperations operations)
            throws IOException {
        var definition = DocumentTransitionsTest.defined(numbered(), schema(), TestWorkflow.defaults(), null);
        return DocumentTransitionsTest.open(Files.createDirectories(temp.resolve(name)), remote, definition,
                new DocumentTransitionsTest.TestSigning(Integer.MAX_VALUE), DocumentTransitionsTest.VERIFY_EVERY,
                operations);
    }

    /**
     * A workflow with two transitions into one state, a save that keeps the state and finalizes of a new entry: into a
     * state that is not finalized, a frozen one, and two finalized ones, {@code closed} with the reopening {@code save}
     * and {@code archived} without.
     */
    private static TestWorkflow branching() {
        return TestWorkflow.of("""
                start draft

                state draft
                    link next save [noop] ()
                        mechanism save
                        do doc.perform
                            performed -> draft
                    link next edit [noop] ()
                        mechanism intermediate-save
                        do doc.perform
                            performed -> draft
                    link next submit [noop] ()
                        mechanism save
                        do doc.perform
                            performed -> review
                    link next certify [noop] ()
                        mechanism save
                        do doc.perform
                            performed -> review
                    link next publish [noop] ()
                        mechanism finalize
                        do doc.perform
                            performed -> approved
                    link next seal [noop] ()
                        mechanism finalize
                        do doc.perform
                            performed -> sealed
                    link next close [noop] ()
                        step-up no
                        do doc.perform
                            performed -> closed
                    link next archive [noop] ()
                        step-up no
                        do doc.perform
                            performed -> archived

                state review
                    link next save [noop] ()
                        mechanism save
                        do doc.perform
                            performed -> review
                    link next amend [noop] ()
                        mechanism save
                        do doc.perform
                            performed -> review
                    link next rework [noop] ()
                        mechanism save
                        do doc.perform
                            performed -> draft

                state approved
                    link next save [noop] ()
                        mechanism save
                        do doc.perform
                            performed -> approved
                    link next republish [noop] ()
                        mechanism finalize
                        do doc.perform
                            performed -> approved

                state closed
                    finalized
                    link next save [noop] ()
                        do doc.reopen
                            reopened -> draft

                state archived
                    finalized
                    link next revise [noop] ()
                        do doc.perform
                            performed -> draft

                state sealed terminal done success
                    finalized
                    frozen
                """);
    }

    private DocumentTransitionsTest.Fixture openBranching(LocalRemote remote, String name,
            ScriptedOperations operations) throws IOException {
        var definition = DocumentTransitionsTest.defined(numbered(), schema(), branching(), null);
        return DocumentTransitionsTest.open(Files.createDirectories(temp.resolve(name)), remote, definition,
                new DocumentTransitionsTest.TestSigning(Integer.MAX_VALUE), DocumentTransitionsTest.VERIFY_EVERY,
                operations);
    }

    private DocumentTransitionsTest.Fixture openTemplated(LocalRemote remote, Kind kind, String template,
            ScriptedOperations operations) throws IOException {
        var parsed = Objects.requireNonNull(DocumentTemplate.parse(TEMPLATE, text(template)).value(), "a template");
        var definition = DocumentTransitionsTest.defined(kind, schema(), branching(), parsed);
        return DocumentTransitionsTest.open(Files.createDirectories(temp.resolve("templated")), remote, definition,
                new DocumentTransitionsTest.TestSigning(Integer.MAX_VALUE), DocumentTransitionsTest.VERIFY_EVERY,
                operations);
    }

    private static byte[] text(String content) {
        return content.getBytes(StandardCharsets.UTF_8);
    }

    private static void assertUnseen(Result unseen) {
        assertEquals(new FormsResult.PassedOn(new StoreResult.PassedOn(GitOutcome.UNREACHABLE)), unseen.outcome(),
                "the first call does not know whether it was published");
    }

    @Test
    @DisplayName("GDR-FORMS-9: submit of a new entry, called twice with the same key and edits, the first answer lost: one entry, one number, and the second call names it")
    void repeatNamesTheEntryTheFirstCallCreated(@Remote LocalRemote remote) throws Exception {
        DocumentTransitionsTest.seedMain(remote);
        var author = TestPersons.caller("p-author");
        try (var fixture = open(remote, "writer", new ScriptedOperations().loseAcknowledgment(branch()))) {
            var draft = RunningNumbers.newKey(numbered());

            var unseen = fixture.perform(author, ATTESTATION, draft, "submit", newEntry(draft, "Entry"));
            var published = tip(remote.repository());
            var repeat = fixture.perform(author, ATTESTATION, draft, "submit", newEntry(draft, "Entry"));

            var onRemote = files(remote.repository(), branch());
            var drafts = fixture.bareClone().getRefDatabase().getRefsByPrefix(StoreReferences.DRAFTS);
            assertUnseen(unseen);
            var performed = assertInstanceOf(Result.Performed.class, repeat,
                    () -> "the repeat is performed: " + repeat.outcome() + " " + repeat.detail());
            assertAll(
                    () -> assertTrue(drafts.isEmpty(), "the draft is settled"),
                    () -> assertEquals("R-001", performed.key().id(), "the second call names the entry"),
                    () -> assertEquals(published, performed.commitId(), "with the commit the first call published"),
                    () -> assertEquals(new TreeSet<>(List.of("R-001")), entries(onRemote), "one entry"),
                    () -> assertEquals("1\n", onRemote.get(COUNTER), "one number"),
                    () -> assertEquals(published, tip(remote.repository()), "the repeat wrote no commit"),
                    () -> assertTrue(String.valueOf(onRemote.get(COLLECTION + "/R-001/document.yaml"))
                            .contains("Entry"), "the entry of the first call"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-9: with an edit between the lost answer and the repeat the one entry holds the edit")
    void repeatWithAnEditGoesIntoTheEntry(@Remote LocalRemote remote) throws Exception {
        DocumentTransitionsTest.seedMain(remote);
        var author = TestPersons.caller("p-author");
        try (var fixture = open(remote, "writer", new ScriptedOperations().loseAcknowledgment(branch()))) {
            var draft = RunningNumbers.newKey(numbered());

            var unseen = fixture.perform(author, ATTESTATION, draft, "submit", newEntry(draft, "Entry"));
            var repeat = fixture.perform(author, ATTESTATION, draft, "submit", newEntry(draft, "Edited since"));

            var onRemote = files(remote.repository(), branch());
            var drafts = fixture.bareClone().getRefDatabase().getRefsByPrefix(StoreReferences.DRAFTS);
            assertUnseen(unseen);
            var performed = assertInstanceOf(Result.Performed.class, repeat,
                    () -> "the repeat is performed: " + repeat.outcome() + " " + repeat.detail());
            assertAll(
                    () -> assertTrue(drafts.isEmpty(), "the draft is settled"),
                    () -> assertEquals("R-001", performed.key().id(), "the second call names the entry"),
                    () -> assertEquals(tip(remote.repository()), performed.commitId(), "with the commit of the edit"),
                    () -> assertEquals(new TreeSet<>(List.of("R-001")), entries(onRemote), "one entry"),
                    () -> assertEquals("1\n", onRemote.get(COUNTER), "one number"),
                    () -> assertTrue(String.valueOf(onRemote.get(COLLECTION + "/R-001/document.yaml"))
                            .contains("Edited since"), "the entry holds the edit"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-9: an entry somebody else created after the lost answer is not taken for the caller's own")
    void repeatAfterAnEntryOfSomebodyElse(@Remote LocalRemote remote) throws Exception {
        DocumentTransitionsTest.seedMain(remote);
        var author = TestPersons.caller("p-author");
        try (var fixture = open(remote, "writer", new ScriptedOperations().loseAcknowledgment(branch()));
             var rival = open(remote, "rival", new ScriptedOperations())) {
            var draft = RunningNumbers.newKey(numbered());
            var rivalDraft = RunningNumbers.newKey(numbered());

            var unseen = fixture.perform(author, ATTESTATION, draft, "submit", newEntry(draft, "Entry"));
            var published = tip(remote.repository());
            var theirs = rival.perform(author, ATTESTATION, rivalDraft, "submit", newEntry(rivalDraft, "Rival"));
            var repeat = fixture.perform(author, ATTESTATION, draft, "submit", newEntry(draft, "Entry"));

            var onRemote = files(remote.repository(), branch());
            var drafts = fixture.bareClone().getRefDatabase().getRefsByPrefix(StoreReferences.DRAFTS);
            assertUnseen(unseen);
            var performed = assertInstanceOf(Result.Performed.class, repeat,
                    () -> "the repeat is performed: " + repeat.outcome() + " " + repeat.detail());
            assertAll(
                    () -> assertTrue(drafts.isEmpty(), "the draft is settled"),
                    () -> assertEquals("R-002", assertInstanceOf(Result.Performed.class, theirs).key().id(),
                            "the rival took the next number"),
                    () -> assertEquals("R-001", performed.key().id(), "the second call names its own entry"),
                    () -> assertEquals(published, performed.commitId(), "with the commit the first call published"),
                    () -> assertEquals(new TreeSet<>(List.of("R-001", "R-002")), entries(onRemote), "two entries"),
                    () -> assertEquals("2\n", onRemote.get(COUNTER), "two numbers"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-9: a file the draft deletes between the lost answer and the repeat is deleted in the entry")
    void repeatWithADeletionDeletesInTheEntry(@Remote LocalRemote remote) throws Exception {
        DocumentTransitionsTest.seedMain(remote);
        var author = TestPersons.caller("p-author");
        try (var fixture = open(remote, "writer", new ScriptedOperations().loseAcknowledgment(branch()))) {
            var draft = RunningNumbers.newKey(numbered());
            var notes = COLLECTION + "/" + draft.id() + "/notes.txt";
            var kept = COLLECTION + "/" + draft.id() + "/kept.txt";
            List<GitTreeEdit> first = new ArrayList<>(newEntry(draft, "Entry"));
            first.add(new GitTreeEdit.Put(notes, "Notes.\n".getBytes(StandardCharsets.UTF_8)));
            first.add(new GitTreeEdit.Put(kept, "Kept.\n".getBytes(StandardCharsets.UTF_8)));

            var unseen = fixture.perform(author, ATTESTATION, draft, "submit", first);
            var afterFirst = files(remote.repository(), branch());
            var repeat = fixture.perform(author, ATTESTATION, draft, "submit",
                    List.of(new GitTreeEdit.Delete(notes)));

            var onRemote = files(remote.repository(), branch());
            assertUnseen(unseen);
            var performed = assertInstanceOf(Result.Performed.class, repeat,
                    () -> "the repeat is performed: " + repeat.outcome() + " " + repeat.detail());
            assertAll(
                    () -> assertEquals("Notes.\n", afterFirst.get(COLLECTION + "/R-001/notes.txt"),
                            "the first call published the file"),
                    () -> assertEquals("R-001", performed.key().id(), "the second call names the entry"),
                    () -> assertEquals(new TreeSet<>(List.of("R-001")), entries(onRemote), "one entry"),
                    () -> assertNull(onRemote.get(COLLECTION + "/R-001/notes.txt"), "the entry lost the file"),
                    () -> assertEquals("Kept.\n", onRemote.get(COLLECTION + "/R-001/kept.txt"),
                            "and keeps the other"),
                    () -> assertEquals("1\n", onRemote.get(COUNTER), "one number"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-9: another transition from the same state is no repeat of the first call")
    void anotherTransitionIsNoRepeat(@Remote LocalRemote remote) throws Exception {
        DocumentTransitionsTest.seedMain(remote);
        var author = TestPersons.caller("p-author");
        try (var fixture = openBranching(remote, "writer", new ScriptedOperations().loseAcknowledgment(branch()))) {
            var draft = RunningNumbers.newKey(numbered());

            var unseen = fixture.perform(author, ATTESTATION, draft, "submit", newEntry(draft, "Entry"));
            var published = tip(remote.repository());
            var other = fixture.perform(author, ATTESTATION, draft, "certify", newEntry(draft, "Entry"));
            var repeat = fixture.perform(author, ATTESTATION, draft, "submit", newEntry(draft, "Entry"));

            var onRemote = files(remote.repository(), branch());
            assertUnseen(unseen);
            var performed = assertInstanceOf(Result.Performed.class, repeat,
                    () -> "the repeat is performed: " + repeat.outcome() + " " + repeat.detail());
            assertAll(
                    () -> assertEquals(FormsOutcome.TRANSITION_REFUSED, other.outcome(),
                            "the commit of the first call recorded another transition"),
                    () -> assertEquals("R-001", performed.key().id(), "the repeat names the entry"),
                    () -> assertEquals(published, performed.commitId(), "with the commit the first call published"),
                    () -> assertEquals(new TreeSet<>(List.of("R-001")), entries(onRemote), "one entry"),
                    () -> assertEquals("1\n", onRemote.get(COUNTER), "one number"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-9: a repeat does not overwrite a file of the entry somebody changed since the first call")
    void repeatKeepsTheChangeOfSomebodyElse(@Remote LocalRemote remote) throws Exception {
        DocumentTransitionsTest.seedMain(remote);
        var author = TestPersons.caller("p-author");
        try (var fixture = openBranching(remote, "writer", new ScriptedOperations().loseAcknowledgment(branch()));
             var rival = openBranching(remote, "rival", new ScriptedOperations())) {
            var draft = RunningNumbers.newKey(numbered());
            var entry = new DocumentKey(draft.collection(), "R-001");
            var notes = COLLECTION + "/" + draft.id() + "/notes.txt";
            var inEntry = COLLECTION + "/R-001/notes.txt";
            List<GitTreeEdit> first = new ArrayList<>(newEntry(draft, "Entry"));
            first.add(new GitTreeEdit.Put(notes, text("Notes.\n")));

            var unseen = fixture.perform(author, ATTESTATION, draft, "submit", first);
            var amended = rival.perform(author, ATTESTATION, entry, "amend",
                    List.of(new GitTreeEdit.Put(inEntry, text("Theirs.\n"))));
            var theirs = tip(remote.repository());
            var overwriting = fixture.perform(author, ATTESTATION, draft, "submit",
                    List.of(new GitTreeEdit.Put(notes, text("Mine.\n"))));
            var deleting = fixture.perform(author, ATTESTATION, draft, "submit",
                    List.of(new GitTreeEdit.Delete(notes)));

            var onRemote = files(remote.repository(), branch());
            var conflict = new FormsResult.PassedOn(new StoreResult.PassedOn(GitOutcome.CONFLICT));
            assertUnseen(unseen);
            assertInstanceOf(Result.Performed.class, amended,
                    () -> "the rival changed the file: " + amended.outcome() + " " + amended.detail());
            assertAll(
                    () -> assertEquals(conflict, overwriting.outcome(), "a write over their change is a conflict"),
                    () -> assertEquals(Optional.of(TransitionGuards.ENTRY_CHANGED), overwriting.detail(),
                            "which the step reports for the entry"),
                    () -> assertEquals(conflict, deleting.outcome(), "and so is a deletion of the file"),
                    () -> assertEquals("Theirs.\n", onRemote.get(inEntry), "their change is kept"),
                    () -> assertEquals(theirs, tip(remote.repository()), "nothing pushed"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-9: the repeat of a finalize of a new entry finalizes the entry the first call created")
    void repeatOfAFinalize(@Remote LocalRemote remote) throws Exception {
        DocumentTransitionsTest.seedMain(remote);
        var author = TestPersons.caller("p-author");
        try (var fixture = openBranching(remote, "writer", new ScriptedOperations().loseAcknowledgment(branch()))) {
            var draft = RunningNumbers.newKey(numbered());

            var unseen = fixture.perform(author, ATTESTATION, draft, "publish", newEntry(draft, "Entry"));
            var published = tip(remote.repository());
            var repeat = fixture.perform(author, ATTESTATION, draft, "publish", newEntry(draft, "Entry"));

            var onRemote = files(remote.repository(), branch());
            assertUnseen(unseen);
            var performed = assertInstanceOf(Result.Performed.class, repeat,
                    () -> "the repeat is performed: " + repeat.outcome() + " " + repeat.detail());
            assertAll(
                    () -> assertEquals("R-001", performed.key().id(), "the repeat names the entry"),
                    () -> assertNotNull(performed.version(), "and finalized it"),
                    () -> assertEquals(new TreeSet<>(List.of("R-001")), entries(onRemote), "one entry"),
                    () -> assertEquals("1\n", onRemote.get(COUNTER), "one number"),
                    () -> assertEquals(published, tip(remote.repository()), "the repeat wrote no save commit"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-9, GDR-FORMS-17: the repeat of a finalize into a frozen state writes no change into the entry")
    void repeatIntoAFrozenState(@Remote LocalRemote remote) throws Exception {
        DocumentTransitionsTest.seedMain(remote);
        var author = TestPersons.caller("p-author");
        try (var fixture = openBranching(remote, "writer", new ScriptedOperations().loseAcknowledgment(branch()))) {
            var draft = RunningNumbers.newKey(numbered());

            var unseen = fixture.perform(author, ATTESTATION, draft, "seal", newEntry(draft, "Entry"));
            var published = tip(remote.repository());
            var edited = fixture.perform(author, ATTESTATION, draft, "seal", newEntry(draft, "Edited since"));
            var afterEdit = tip(remote.repository());
            var repeat = fixture.perform(author, ATTESTATION, draft, "seal", newEntry(draft, "Entry"));

            var onRemote = files(remote.repository(), branch());
            assertUnseen(unseen);
            var performed = assertInstanceOf(Result.Performed.class, repeat,
                    () -> "the repeat is performed: " + repeat.outcome() + " " + repeat.detail());
            assertAll(
                    () -> assertEquals(FormsOutcome.DOCUMENT_FROZEN, edited.outcome(),
                            "an edit is not written into the frozen entry"),
                    () -> assertEquals(published, afterEdit, "the refused repeat pushed nothing"),
                    () -> assertEquals("R-001", performed.key().id(), "the repeat names the entry"),
                    () -> assertNotNull(performed.version(), "and finalized it"),
                    () -> assertEquals(new TreeSet<>(List.of("R-001")), entries(onRemote), "one entry"),
                    () -> assertEquals("1\n", onRemote.get(COUNTER), "one number"),
                    () -> assertEquals(published, tip(remote.repository()), "the repeat wrote no save commit"),
                    () -> assertTrue(String.valueOf(onRemote.get(COLLECTION + "/R-001/document.yaml"))
                            .contains("Entry"), "the entry of the first call"));
        }
    }

    @ParameterizedTest
    @CsvSource({"close, content: a finalized document is reopened by its first save",
            "archive, content: the current state offers no save"})
    @DisplayName("GDR-FORMS-9, GDR-FORMS-18: the repeat of a finalize into a finalized state writes no change into the entry")
    void repeatIntoAFinalizedState(String transition, String detail, @Remote LocalRemote remote) throws Exception {
        DocumentTransitionsTest.seedMain(remote);
        var author = TestPersons.caller("p-author");
        try (var fixture = openBranching(remote, "writer", new ScriptedOperations().loseAcknowledgment(branch()))) {
            var draft = RunningNumbers.newKey(numbered());
            var entry = new DocumentKey(draft.collection(), "R-001");

            var unseen = fixture.perform(author, ATTESTATION, draft, transition, newEntry(draft, "Entry"));
            var published = tip(remote.repository());
            var unfinished = fixture.perform(author, ATTESTATION, draft, transition, newEntry(draft, "Edited since"));
            var resumed = fixture.perform(TestPersons.caller("p-other"), ATTESTATION, entry, transition, List.of());
            var finished = fixture.perform(author, ATTESTATION, draft, transition, newEntry(draft, "Edited since"));
            var repeat = fixture.perform(author, ATTESTATION, draft, transition, newEntry(draft, "Entry"));

            assertUnseen(unseen);
            assertAll(
                    () -> assertEquals(FormsOutcome.TRANSITION_REFUSED, unfinished.outcome(), "before the version"),
                    () -> assertEquals(Optional.of(detail), unfinished.detail(), "with the rule of the state"));
            var version = assertInstanceOf(Result.Performed.class, resumed,
                    () -> "the finalize is resumed: " + resumed.outcome() + " " + resumed.detail()).version();
            var performed = assertInstanceOf(Result.Performed.class, repeat,
                    () -> "the repeat is performed: " + repeat.outcome() + " " + repeat.detail());
            assertAll(
                    () -> assertEquals(FormsOutcome.TRANSITION_REFUSED, finished.outcome(), "after the version"),
                    () -> assertEquals(Optional.of(detail), finished.detail(), "with the same rule"),
                    () -> assertEquals(version, performed.version(), "the repeat answers the version of the entry"),
                    () -> assertEquals(published, tip(remote.repository()), "no call wrote a save commit"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-9, GDR-FORMS-17: the repeat of a finalize into a frozen state does not write an output generated anew")
    void repeatIntoAFrozenStateKeepsItsOutput(@Remote LocalRemote remote) throws Exception {
        DocumentTransitionsTest.seedMain(remote);
        var author = TestPersons.caller("p-author");
        var kind = new Kind("entry", "register", COLLECTION, "schemas/item.schema.json", TEMPLATE, "workflows/approval.yaml",
                new Numbering("R-", 3));
        var draft = RunningNumbers.newKey(kind);
        String published;
        Map<String, String> afterFirst;
        Result unseen;
        try (var fixture = openTemplated(remote, kind, "= {{title}}\n",
                     new ScriptedOperations().loseAcknowledgment(branch()))) {
            unseen = fixture.perform(author, ATTESTATION, draft, "seal", newEntry(draft, "Entry"));
            published = tip(remote.repository());
            afterFirst = files(remote.repository(), branch());
        }
        try (var fixture = openTemplated(remote, kind, "= {{title}}\nGenerated anew.\n", new ScriptedOperations())) {

            var repeat = fixture.perform(author, ATTESTATION, draft, "seal", newEntry(draft, "Entry"));

            var onRemote = files(remote.repository(), branch());
            var output = COLLECTION + "/R-001/" + DocumentLayout.OUTPUT_FILE;
            assertUnseen(unseen);
            var performed = assertInstanceOf(Result.Performed.class, repeat,
                    () -> "the repeat is performed: " + repeat.outcome() + " " + repeat.detail());
            assertAll(
                    () -> assertEquals("R-001", performed.key().id(), "the repeat names the entry"),
                    () -> assertNotNull(performed.version(), "and finalized it"),
                    () -> assertEquals("= Entry\n", afterFirst.get(output), "the output of the first call"),
                    () -> assertEquals(published, tip(remote.repository()), "the repeat wrote no save commit"),
                    () -> assertEquals(afterFirst, onRemote, "and the entry is as the first call wrote it"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-9: a draft whose entry lost its file since the first call receives no second number")
    void repeatAfterTheEntryFileWasDeleted(@Remote LocalRemote remote) throws Exception {
        DocumentTransitionsTest.seedMain(remote);
        var author = TestPersons.caller("p-author");
        try (var fixture = open(remote, "writer", new ScriptedOperations().loseAcknowledgment(branch()))) {
            var draft = RunningNumbers.newKey(numbered());

            var unseen = fixture.perform(author, ATTESTATION, draft, "submit", newEntry(draft, "Entry"));
            Map<String, byte[]> without = new TreeMap<>();
            files(remote.repository(), branch()).forEach((path, content) -> without.put(path, text(content)));
            without.remove(COLLECTION + "/R-001/document.yaml");
            DocumentTransitionsTest.commit(remote.repository(), branch(), without,
                    ObjectId.fromString(tip(remote.repository())));
            var deleted = tip(remote.repository());
            var repeat = fixture.perform(author, ATTESTATION, draft, "submit", newEntry(draft, "Edited since"));

            var onRemote = files(remote.repository(), branch());
            assertUnseen(unseen);
            assertAll(
                    () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.MALFORMED), repeat.outcome(),
                            "the repeat is refused"),
                    () -> assertEquals(deleted, tip(remote.repository()), "and writes nothing"),
                    () -> assertNull(onRemote.get(COLLECTION + "/R-001/document.yaml"), "the file stays deleted"),
                    () -> assertEquals("1\n", onRemote.get(COUNTER), "one number"),
                    () -> assertTrue(onRemote.keySet().stream().noneMatch(path -> path.startsWith(COLLECTION + "/R-002/")),
                            "no second entry"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-9, GDR-FORMS-24: a repeat names its entry also after the running numbers were closed")
    void repeatAfterTheNumbersWereClosed(@Remote LocalRemote remote) throws Exception {
        DocumentTransitionsTest.seedMain(remote);
        var author = TestPersons.caller("p-author");
        var definition = DocumentTransitionsTest.defined(numbered(), schema(), TestWorkflow.defaults(), null);
        try (var fixture = open(remote, "writer", new ScriptedOperations().loseAcknowledgment(branch()));
             var rival = open(remote, "rival", new ScriptedOperations())) {
            var draft = RunningNumbers.newKey(numbered());
            var later = RunningNumbers.newKey(numbered());

            var unseen = fixture.perform(author, ATTESTATION, draft, "submit", newEntry(draft, "Entry"));
            var published = tip(remote.repository());
            var closedAt = RunningNumbers.close(rival.writer(), definition, author, ATTESTATION);
            var fetched = fixture.writer().fetch();
            var repeat = fixture.perform(author, ATTESTATION, draft, "submit", newEntry(draft, "Entry"));
            var refused = fixture.perform(author, ATTESTATION, later, "submit", newEntry(later, "Later"));

            var onRemote = files(remote.repository(), branch());
            assertUnseen(unseen);
            assertEquals(FormsResult.ok(1L), closedAt, "the numbers are closed at the counter of the first call");
            assertTrue(fetched.isOk(), "the clone knows the closing record");
            var performed = assertInstanceOf(Result.Performed.class, repeat,
                    () -> "the repeat is performed: " + repeat.outcome() + " " + repeat.detail());
            assertAll(
                    () -> assertEquals("R-001", performed.key().id(), "the repeat names the entry"),
                    () -> assertEquals(published, performed.commitId(), "with the commit the first call published"),
                    () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.REFUSED), refused.outcome(),
                            "a new entry is refused"),
                    () -> assertEquals(new TreeSet<>(List.of("R-001")), entries(onRemote), "one entry"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-9: a repeat without a change names the entry also after somebody moved it to another state")
    void repeatAfterTheEntryMovedOn(@Remote LocalRemote remote) throws Exception {
        DocumentTransitionsTest.seedMain(remote);
        var author = TestPersons.caller("p-author");
        try (var fixture = open(remote, "writer", new ScriptedOperations().loseAcknowledgment(branch()));
             var rival = open(remote, "rival", new ScriptedOperations())) {
            var draft = RunningNumbers.newKey(numbered());
            var entry = new DocumentKey(draft.collection(), "R-001");

            var unseen = fixture.perform(author, ATTESTATION, draft, "submit", newEntry(draft, "Entry"));
            var published = tip(remote.repository());
            var reworked = rival.perform(author, ATTESTATION, entry, "rework", List.of());
            var edited = fixture.perform(author, ATTESTATION, draft, "submit", newEntry(draft, "Edited since"));
            var repeat = fixture.perform(author, ATTESTATION, draft, "submit", newEntry(draft, "Entry"));

            var onRemote = files(remote.repository(), branch());
            assertUnseen(unseen);
            assertInstanceOf(Result.Performed.class, reworked,
                    () -> "the rival reworked the entry: " + reworked.outcome() + " " + reworked.detail());
            var performed = assertInstanceOf(Result.Performed.class, repeat,
                    () -> "the repeat is performed: " + repeat.outcome() + " " + repeat.detail());
            assertAll(
                    () -> assertEquals("R-001", performed.key().id(), "the second call names the entry"),
                    () -> assertEquals(published, performed.commitId(), "with the commit the first call published"),
                    () -> assertEquals(FormsOutcome.TRANSITION_REFUSED, edited.outcome(),
                            "an edit is not written into an entry in another state"),
                    () -> assertEquals(new TreeSet<>(List.of("R-001")), entries(onRemote), "one entry"),
                    () -> assertEquals("1\n", onRemote.get(COUNTER), "one number"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-9: without a lost answer two calls for two drafts create two entries")
    void twoDraftsAreTwoEntries(@Remote LocalRemote remote) throws Exception {
        DocumentTransitionsTest.seedMain(remote);
        var author = TestPersons.caller("p-author");
        try (var fixture = open(remote, "writer", new ScriptedOperations())) {
            var first = RunningNumbers.newKey(numbered());
            var second = RunningNumbers.newKey(numbered());

            var one = fixture.perform(author, ATTESTATION, first, "submit", newEntry(first, "Entry"));
            var two = fixture.perform(author, ATTESTATION, second, "submit", newEntry(second, "Entry"));

            var onRemote = files(remote.repository(), branch());
            assertAll(
                    () -> assertEquals("R-001", assertInstanceOf(Result.Performed.class, one).key().id(), "the first"),
                    () -> assertEquals("R-002", assertInstanceOf(Result.Performed.class, two).key().id(),
                            "the second, with the same content"),
                    () -> assertEquals(new TreeSet<>(List.of("R-001", "R-002")), entries(onRemote), "two entries"),
                    () -> assertEquals("2\n", onRemote.get(COUNTER), "two numbers"));
        }
    }
}
