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
import java.util.TreeSet;
import java.util.stream.Collectors;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.forms.DocumentTransitions.Result;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import org.eclipse.jgit.lib.Repository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A numbered entry is created once (GDR-FORMS-9): the first save of a new entry reaches the remote and its answer is
 * lost ({@link ScriptedOperations#loseAcknowledgment}), the caller gets {@code UNREACHABLE} without a number and
 * performs the transition again under the key of its draft. The second call finds the entry the first one created,
 * names it and allocates no second number. The numbering {@code R-001} is a literal, being the contract.
 */
@DisplayName("Running numbers: a repeat after a lost answer creates no second entry (GDR-FORMS-9)")
class LostAnswerNumberingTest {

    private static final String COUNTER = COLLECTION + "/" + DocumentLayout.COUNTER_FILE;

    @TempDir
    Path temp;

    /** The edit of the draft of a new entry under its ULID key. */
    private static List<GitTreeEdit> newEntry(DocumentKey draft, String title) {
        return List.of(new GitTreeEdit.Put(COLLECTION + "/" + draft.id() + "/document.yaml", data(title, "owner", null)));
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
        var definition = DocumentTransitionsTest.defined(numbered(), schema(), Workflow.defaultWorkflow(), null);
        return DocumentTransitionsTest.open(Files.createDirectories(temp.resolve(name)), remote, definition,
                new DocumentTransitionsTest.TestSigning(Integer.MAX_VALUE), DocumentTransitionsTest.VERIFY_EVERY,
                operations);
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
