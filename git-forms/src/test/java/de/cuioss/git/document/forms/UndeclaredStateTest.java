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
import static de.cuioss.git.document.forms.DocumentTransitionsTest.commit;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.directory;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.document;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.files;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.savedThrough;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.tip;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.value;
import static de.cuioss.git.document.forms.IntegrityFixtures.AUTHOR;
import static de.cuioss.git.document.forms.IntegrityFixtures.performed;
import static de.cuioss.git.document.forms.IntegrityFixtures.refused;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;


import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.forms.AccessCheckTest.Recording;
import de.cuioss.git.document.forms.DocumentTransitions.Result;
import de.cuioss.git.document.forms.DocumentTransitionsTest.Fixture;
import de.cuioss.git.document.forms.DocumentTransitionsTest.TestSigning;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import org.eclipse.jgit.lib.ObjectId;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A document whose status the unit of its kind has no place for or cannot be read (GDR-FORMS-17, GDR-FORMS-5),
 * against a {@code git-testing} local remote. The causes: the unit lost the state, as after a state was renamed or
 * removed; the status names another unit; the status cannot be decoded; the status is larger than
 * {@link DocumentStatus#MAX_BYTES}; the file of the document holds a state of its own. For each of them a
 * transition, the query of the possible transitions, a stage operation and an attached file are refused as
 * {@code MALFORMED} before anything is written and on every attempt, and nothing is offered. A document without a
 * status is in the initial state, and a state the unit declares a migration for lets the document go on. What the
 * listing of the documents reads, {@link DocumentStatus#stated}, is held for every cause.
 * <p>
 * The units, the outcome and its details are the contract and kept as literals; ULIDs are generated.
 */
@DisplayName("DocumentTransitions and Attachments, a status the unit has no place for")
class UndeclaredStateTest {

    /** The states of the unit after its frozen state {@code released}. */
    private static final String STATES = """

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

            state review
                link next save [noop] ()
                    mechanism save
                    do doc.perform
                        performed -> review
                link next rework [noop] ()
                    mechanism save
                    do doc.perform
                        performed -> draft
                link next release [noop] ()
                    mechanism finalize
                    step-up no
                    do doc.perform
                        performed -> published

            state published terminal done success
                finalized
                frozen
            """;

    /** The unit after its frozen state {@code released} was renamed, without a migration. */
    private static final String RENAMED = "start draft\n" + STATES;

    /** The unit of the next version, which moves a document of the state {@code released} to {@code review}. */
    private static final String MIGRATING = "start draft\nmigrate released -> review\n" + STATES;

    private static final String DETAIL = "state: not declared by the workflow";

    private static final Result UNDECLARED = refused(new FormsResult.PassedOn(StoreOutcome.MALFORMED), DETAIL);

    @TempDir
    Path temp;

    private Fixture open(LocalRemote remote, Recording check) {
        return open(remote, check, StageOperationsTest.workflow(RENAMED, false));
    }

    private Fixture open(LocalRemote remote, Recording check, TestWorkflow workflow) {
        var fixture = DocumentTransitionsTest.openChecked(temp, remote, StageOperationsTest.definition(workflow),
                new TestSigning(Integer.MAX_VALUE), DocumentTransitionsTest.VERIFY_EVERY, check);
        value(fixture.writer().fetch());
        return fixture;
    }

    /** The workflow of {@link #MIGRATING}: the unit in its version 2 with the stages of the staged kind. */
    private static TestWorkflow migrating() {
        var units = DocumentUnits.parse(TestWorkflow.UNIT_PATH, (TestWorkflow.HEAD.replace("version 1", "version 2")
                + MIGRATING).getBytes(StandardCharsets.UTF_8));
        var stages = StageSet.parse(TestWorkflow.STAGES_PATH,
                StageOperationsTest.stages(false).getBytes(StandardCharsets.UTF_8));
        assertTrue(units.isOk(), () -> "the unit is read: " + units.detail());
        assertTrue(stages.isOk(), () -> "the stages are read: " + stages.detail());
        return new TestWorkflow(Objects.requireNonNull(units.value()), Objects.requireNonNull(stages.value()));
    }

    private static String documentPath(DocumentKey key) {
        return directory(key) + DocumentLayout.DOCUMENT_FILE;
    }

    private static String statusPath(DocumentKey key) {
        return TestWorkflow.statusPath(documentPath(key));
    }

    /**
     * Seeds a document of the staged kind in the state {@code review} with its triage completed, and commits a
     * change of its files onto it.
     *
     * @return the commit of the working branch
     */
    private static ObjectId seed(LocalRemote remote, DocumentKey key, Consumer<Map<String, byte[]>> change) {
        var target = StoreReferences.target(key);
        var seeded = StageOperationsTest.seed(remote, key, "review",
                StageOperationsTest.completed(Map.of("relevant", false)), null, null);
        Map<String, byte[]> files = new LinkedHashMap<>();
        files(remote.repository(), target).forEach((path, text) -> files.put(path, bytes(text)));
        change.accept(files);
        return commit(remote.repository(), target, files, seeded);
    }

    /**
     * Asserts that every write of a document is refused as {@code MALFORMED} with the detail, twice, that nothing is
     * offered and that nothing was written.
     *
     * @param readable whether the state can be read, so that the query of the possible transitions answers with it
     */
    private void assertNothingRuns(LocalRemote remote, DocumentKey key, ObjectId seeded, String detail,
            boolean readable) {
        var check = new Recording(Map.of());
        var content = bytes("an offer");
        var refusal = refused(new FormsResult.PassedOn(StoreOutcome.MALFORMED), detail);
        try (var fixture = open(remote, check)) {
            var attachments = new Attachments(fixture.writer(), DocumentTransitionsTest.perDocument(),
                    StageOperationsTest.schema(), StageOperationsTest.workflow(RENAMED, false).units(), check);

            var released = fixture.perform(AUTHOR, ATTESTATION, key, "release", List.of());
            var again = fixture.perform(AUTHOR, ATTESTATION, key, "rework", List.of(new GitTreeEdit.Put(
                    directory(key) + StageOperationsTest.NOTES, bytes("Changed.\n"))));
            var reopened = fixture.transitions().reopen(AUTHOR, ATTESTATION, key, "triage",
                    DocumentTransitions.Change.of(List.of(), "Reopen"));
            var completed = fixture.transitions().complete(AUTHOR, ATTESTATION, key, "response",
                    DocumentTransitions.Change.of(List.of(), "Complete"));
            var attached = attachments.attach(AUTHOR, key, "offer.txt", "text/plain",
                    new ByteArrayInputStream(content), content.length, "Attach");
            var possible = fixture.transitions().possible(AUTHOR, key);

            assertAll(
                    () -> assertEquals(refusal, released, "a transition"),
                    () -> assertEquals(refusal, again, "a second transition, with an edit"),
                    () -> assertEquals(refusal, reopened, "reopen"),
                    () -> assertEquals(refusal, completed, "complete"),
                    () -> assertEquals(FormsResult.passOn(StoreResult.of(StoreOutcome.MALFORMED, detail)), attached,
                            "attach"),
                    () -> {
                        if (readable) {
                            assertEquals(List.of(), Objects.requireNonNull(possible.value(),
                                    "the state is reported").transitions(), "nothing offered");
                            assertEquals(PossibleTransitions.Granted.NO, Objects.requireNonNull(possible.value()).editable(),
                                    "not editable");
                        } else {
                            assertEquals(new FormsResult.PassedOn(StoreOutcome.MALFORMED), possible.outcome(),
                                    "the query is refused");
                            assertEquals(detail, possible.detail(), "with the detail of the status");
                        }
                    },
                    () -> assertEquals(List.of(), check.rights(), "no right is asked"),
                    () -> assertEquals(seeded, tip(remote.repository(), StoreReferences.target(key)), "nothing saved"),
                    () -> assertNull(tip(fixture.bareClone(), value(StoreReferences.draft("p-author", key))),
                            "no draft written"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-17: after its frozen state was renamed, reopen, complete, attach and a"
            + " transition are refused, nothing is written, and the possible transitions offer nothing")
    void renamedFrozenState(@Remote LocalRemote remote) {
        var key = document();
        var seeded = StageOperationsTest.seed(remote, key, "released",
                StageOperationsTest.completed(Map.of("relevant", false)), null, null);
        var check = new Recording(Map.of());
        var content = bytes("an offer");
        try (var fixture = open(remote, check)) {
            var attachments = new Attachments(fixture.writer(), DocumentTransitionsTest.perDocument(),
                    StageOperationsTest.schema(), StageOperationsTest.workflow(RENAMED, false).units(), check);

            var reopened = fixture.transitions().reopen(AUTHOR, ATTESTATION, key, "triage",
                    DocumentTransitions.Change.of(List.of(new GitTreeEdit.Put(directory(key) + StageOperationsTest.NOTES,
                            bytes("Changed after the release.\n"))), "Reopen"));
            var completed = fixture.transitions().complete(AUTHOR, ATTESTATION, key, "response",
                    DocumentTransitions.Change.of(List.of(), "Complete"));
            var attached = attachments.attach(AUTHOR, key, "offer.txt", "text/plain",
                    new ByteArrayInputStream(content), content.length, "Attach");
            var released = fixture.perform(AUTHOR, ATTESTATION, key, "release", List.of());
            var possible = fixture.transitions().possible(AUTHOR, key);

            assertAll(
                    () -> assertEquals(UNDECLARED, reopened, "reopen with an edit, with a detail that names no state"),
                    () -> assertEquals(UNDECLARED, completed, "complete"),
                    () -> assertEquals(FormsResult.passOn(StoreResult.of(StoreOutcome.MALFORMED, DETAIL)), attached,
                            "attach"),
                    () -> assertEquals(UNDECLARED, released, "a transition"),
                    () -> assertEquals(FormsResult.ok(new PossibleTransitions("released", PossibleTransitions.Granted.NO, false, List.of())),
                            possible, "not editable and no transition"),
                    () -> assertEquals(List.of(), check.rights(), "no right is asked for a state without rules"),
                    () -> assertEquals(seeded, tip(remote.repository(), StoreReferences.target(key)), "nothing saved"),
                    () -> assertNull(tip(fixture.bareClone(), value(StoreReferences.draft("p-author", key))),
                            "no draft written"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-17: a status of a state the unit lost refuses every write on every attempt")
    void lostState(@Remote LocalRemote remote) {
        var key = document();
        var seeded = seed(remote, key, files -> files.put(statusPath(key), TestWorkflow.status("released")));

        assertNothingRuns(remote, key, seeded, DETAIL, true);
    }

    @Test
    @DisplayName("GDR-FORMS-17: a status of another unit refuses every write, also in a state the unit declares")
    void statusOfAnotherUnit(@Remote LocalRemote remote) {
        var key = document();
        var seeded = seed(remote, key, files -> files.put(statusPath(key),
                bytes("unit: other@1\nstate: review\n")));

        assertNothingRuns(remote, key, seeded, DETAIL, true);
    }

    @Test
    @DisplayName("GDR-FORMS-17: a status that cannot be decoded refuses every write, naming the file and the rule")
    void undecodableStatus(@Remote LocalRemote remote) {
        var key = document();
        var seeded = seed(remote, key, files -> files.put(statusPath(key),
                bytes("unit: default@1\nstate: review\nholder: somebody\n")));

        assertNothingRuns(remote, key, seeded, statusPath(key) + ": unknown key", false);
    }

    @Test
    @DisplayName("GDR-FORMS-17: a status above the bound of a status refuses every write, naming the file")
    void statusAboveTheBound(@Remote LocalRemote remote) {
        var key = document();
        byte[] large = new byte[DocumentStatus.MAX_BYTES + 1];
        Arrays.fill(large, (byte) ' ');
        var seeded = seed(remote, key, files -> files.put(statusPath(key), large));

        assertNothingRuns(remote, key, seeded, statusPath(key) + ": too large, more than 65536 bytes", false);
    }

    @Test
    @DisplayName("GDR-FORMS-5: a file of a document that holds a state of its own refuses every write")
    void stateInTheFileOfTheDocument(@Remote LocalRemote remote) {
        var key = document();
        var seeded = seed(remote, key, files -> files.put(documentPath(key),
                bytes("title: A title\nowner: owner\n" + Reserved.KEY + ":\n  " + Reserved.STATE_KEY
                        + ": review\n")));

        assertNothingRuns(remote, key, seeded, documentPath(key) + ": " + DocumentStatus.NO_STATE, false);
    }

    @Test
    @DisplayName("GDR-FORMS-5: a document without a status is in the initial state of the unit")
    void noStatus(@Remote LocalRemote remote) {
        var key = document();
        seed(remote, key, files -> files.remove(statusPath(key)));
        try (var fixture = open(remote, new Recording(Map.of()))) {
            var possible = Objects.requireNonNull(fixture.transitions().possible(AUTHOR, key).value());

            assertAll(
                    () -> assertEquals("draft", possible.state(), "the initial state"),
                    () -> assertEquals(List.of("save", "edit", "submit"),
                            possible.transitions().stream().map(PossibleTransitions.Entry::id).toList(),
                            "with its transitions"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: a state the next version of the unit declares a migration for lets the transition"
            + " and the stage operation run")
    void declaredMigration(@Remote LocalRemote remote) {
        var key = document();
        var target = StoreReferences.target(key);
        seed(remote, key, files -> files.put(statusPath(key), TestWorkflow.status("released")));
        try (var fixture = open(remote, new Recording(Map.of()), migrating())) {
            var possible = Objects.requireNonNull(fixture.transitions().possible(AUTHOR, key).value());

            var reworked = performed(fixture.perform(AUTHOR, ATTESTATION, key, "rework", List.of()));
            var reopened = performed(fixture.transitions().reopen(AUTHOR, ATTESTATION, key, "triage",
                    DocumentTransitions.Change.of(List.of(), "Reopen")));
            var saved = tip(remote.repository(), target);

            assertAll(
                    () -> assertEquals("review", possible.state(), "the state the migration leads to"),
                    () -> assertEquals(List.of("save", "rework", "release"),
                            possible.transitions().stream().map(PossibleTransitions.Entry::id).toList(),
                            "with its transitions"),
                    () -> assertNull(reworked.version(), "the transition saved, as a save does"),
                    () -> assertEquals("draft", DocumentTransitionsTest.state(remote.repository(), target,
                            documentPath(key)), "and moved the document"),
                    () -> assertTrue(files(remote.repository(), target).get(statusPath(key)).contains("default@2"),
                            "its status names the version of the unit it stands in"),
                    () -> assertEquals(reopened.commitId(), Objects.requireNonNull(saved).name(),
                            "the stage operation saved in the document the transition moved"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: a state the next version of the unit declares a migration for lets a file be attached")
    void declaredMigrationForAnAttachedFile(@Remote LocalRemote remote) {
        var key = document();
        var content = bytes("an offer");
        var seeded = seed(remote, key, files -> files.put(statusPath(key), TestWorkflow.status("released")));
        var check = new Recording(Map.of());
        try (var fixture = open(remote, check, migrating())) {
            var attachments = new Attachments(fixture.writer(), DocumentTransitionsTest.perDocument(),
                    StageOperationsTest.schema(), migrating().units(), check);

            var attached = attachments.attach(AUTHOR, key, "offer.txt", "text/plain",
                    new ByteArrayInputStream(content), content.length, "Attach");

            assertAll(
                    () -> assertTrue(attached.isOk(), () -> "attached in the state the migration leads to: "
                            + attached.detail()),
                    () -> assertEquals("offer.txt", Objects.requireNonNull(attached.value()).name(),
                            "the attached file"),
                    () -> assertEquals(seeded, tip(remote.repository(), StoreReferences.target(key)),
                            "a draft write, nothing saved"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: on a document without a status a stage operation runs and a file is attached, in the"
            + " initial state of the unit")
    void noStatusForAStageOperationAndAnAttachedFile(@Remote LocalRemote remote) {
        var key = document();
        var content = bytes("an offer");
        seed(remote, key, files -> files.remove(statusPath(key)));
        var check = new Recording(Map.of());
        try (var fixture = open(remote, check)) {
            var attachments = new Attachments(fixture.writer(), DocumentTransitionsTest.perDocument(),
                    StageOperationsTest.schema(), StageOperationsTest.workflow(RENAMED, false).units(), check);

            var reopened = performed(fixture.transitions().reopen(AUTHOR, ATTESTATION, key, "triage",
                    DocumentTransitions.Change.of(List.of(), "Reopen")));
            var attached = attachments.attach(AUTHOR, key, "offer.txt", "text/plain",
                    new ByteArrayInputStream(content), content.length, "Attach");
            var possible = Objects.requireNonNull(fixture.transitions().possible(AUTHOR, key).value());

            assertAll(
                    () -> assertEquals(reopened.commitId(), Objects.requireNonNull(tip(remote.repository(),
                            StoreReferences.target(key))).name(), "the stage operation saved"),
                    () -> assertTrue(attached.isOk(), () -> "attached: " + attached.detail()),
                    () -> assertEquals("draft", possible.state(), "the document stays in the initial state"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: the state a listing reads from a status: the initial state without one, the state a"
            + " migration leads to, a name the unit does not declare for a status it has no place for, MALFORMED for"
            + " one that cannot be decoded")
    void statedForAListing() {
        var units = StageOperationsTest.workflow(RENAMED, false).units();
        var next = migrating().units();
        String path = "items/a/gdr/status.yaml";
        byte[] large = new byte[DocumentStatus.MAX_BYTES + 1];
        Arrays.fill(large, (byte) ' ');

        assertAll(
                () -> assertEquals(FormsResult.ok("draft"), DocumentStatus.stated(Optional.empty(), path, units),
                        "no status"),
                () -> assertEquals(FormsResult.ok("review"), DocumentStatus.stated(Optional.of(
                        TestWorkflow.status("review")), path, units), "a state of the unit"),
                () -> assertEquals(FormsResult.ok("released"), DocumentStatus.stated(Optional.of(
                        TestWorkflow.status("released")), path, units), "a state the unit lost, which it does not"
                        + " declare"),
                () -> assertEquals(FormsResult.ok("review"), DocumentStatus.stated(Optional.of(
                        TestWorkflow.status("released")), path, next), "a state the unit declares a migration for"),
                () -> assertEquals(FormsResult.ok(DocumentStatus.ELSEWHERE + "review"), DocumentStatus.stated(
                                Optional.of(bytes("unit: other@1\nstate: review\n")), path, units),
                        "a state of another unit, which is not the state of the same name"),
                () -> assertEquals(FormsResult.passOn(StoreResult.of(StoreOutcome.MALFORMED, path + ": unknown key")),
                        DocumentStatus.stated(Optional.of(bytes("unit: default@1\nstate: review\nholder: x\n")), path,
                                units), "a status with another key"),
                () -> assertEquals(FormsResult.passOn(StoreResult.of(StoreOutcome.MALFORMED,
                                path + ": too large, more than 65536 bytes")),
                        DocumentStatus.stated(Optional.of(large), path, units), "a status above the bound"),
                () -> assertFalse(units.states().contains(DocumentStatus.ELSEWHERE + "review"),
                        "no state of a unit holds the mark"));
    }

    @Test
    @DisplayName("GDR-FORMS-17: a stage operation whose branch a commit with an undeclared state reached during the"
            + " call is refused on the attempt")
    void undeclaredStateOnTheAttempt(@Remote LocalRemote remote) {
        var key = document();
        var target = StoreReferences.target(key);
        var inReview = StageOperationsTest.seed(remote, key, "review",
                StageOperationsTest.completed(Map.of("relevant", false)), null, null);
        var racing = TestPersons.caller("p-racing-undeclared");
        try (var fixture = open(remote, new Recording(Map.of()))) {
            // before the save of the operation, after its state was read as review and its draft written
            ObjectId[] moved = new ObjectId[1];
            TestPersons.beforeLookup(racing, 2, () -> {
                Map<String, byte[]> files = new LinkedHashMap<>();
                files(remote.repository(), target).forEach((path, text) -> files.put(path, bytes(text)));
                files.put(statusPath(key), TestWorkflow.status("released"));
                moved[0] = savedThrough(remote.repository(), target, "release", files, inReview);
            });

            var reopened = fixture.transitions().reopen(racing, ATTESTATION, key, "triage",
                    DocumentTransitions.Change.of(List.of(), "Reopen"));

            assertAll(
                    () -> assertEquals(UNDECLARED, reopened, "refused on the attempt, against the tip it commits on"),
                    () -> assertEquals(moved[0], tip(remote.repository(), target), "nothing saved onto it"),
                    () -> assertTrue(StageOperationsTest.hasCompletion(StageOperationsTest.partOnRemote(remote, key,
                            "triage")), "the completion of the stage kept"));
        } finally {
            TestPersons.forget(racing);
        }
    }
}
