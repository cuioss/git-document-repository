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
import static de.cuioss.git.document.forms.DocumentTransitionsTest.seedMain;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.stored;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.tip;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.value;
import static de.cuioss.git.document.forms.IntegrityFixtures.AUTHOR;
import static de.cuioss.git.document.forms.IntegrityFixtures.REVIEWER;
import static de.cuioss.git.document.forms.IntegrityFixtures.WORKFLOW;
import static de.cuioss.git.document.forms.IntegrityFixtures.complete;
import static de.cuioss.git.document.forms.IntegrityFixtures.perform;
import static de.cuioss.git.document.forms.IntegrityFixtures.performed;
import static de.cuioss.git.document.forms.IntegrityFixtures.refused;
import static de.cuioss.git.document.forms.IntegrityFixtures.submitted;
import static de.cuioss.git.document.forms.IntegrityFixtures.summary;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;


import de.cuioss.git.document.forms.AccessCheckTest.Recording;
import de.cuioss.git.document.forms.DocumentTransitions.Result;
import de.cuioss.git.document.forms.DocumentTransitionsTest.Fixture;
import de.cuioss.git.document.forms.DocumentTransitionsTest.TestSigning;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.store.Ulid;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.RefUpdate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The frozen state of a workflow (GDR-FORMS-17) against a {@code git-testing} local remote: a document finalized into
 * a state marked {@code frozen: true} takes no transition, no draft write, no stage operation and no attached file,
 * each refused as {@link FormsOutcome#DOCUMENT_FROZEN} with nothing written; the refusal holds for a save whose
 * branch a frozen finalize reached while the call ran; the query of the possible transitions reports the state as
 * frozen; and the workflow file accepts the mark only where a frozen state can be entered and never left.
 * <p>
 * The workflows, the outcome and its detail are the contract and kept as literals; ULIDs are generated.
 */
@EnableGeneratorController
@EnableTestLogger(rootLevel = TestLogLevel.DEBUG)
@DisplayName("DocumentTransitions, the frozen state (GDR-FORMS-17)")
class FrozenStateTest {

    private static final Result FROZEN = refused(FormsOutcome.DOCUMENT_FROZEN, "document: frozen");

    /** The states and transitions of a staged workflow whose {@code release} enters a frozen state. */
    private static final String STAGED = """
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

            state review
                link next save [noop] ()
                    mechanism save
                    do doc.perform
                        performed -> review
                link next release [noop] ()
                    mechanism finalize
                    step-up no
                    do doc.perform
                        performed -> released

            state released terminal done success
                finalized
                frozen
            """;

    /** Two finalize transitions into the frozen state, each with a right of its own, one with verification. */
    private static final String TWO_WAYS = """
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
                    do doc.perform
                        performed -> review

            state review
                link next save [noop] ()
                    mechanism save
                    do doc.perform
                        performed -> review
                link next release [noop] ()
                    step-up no
                    right release
                    do doc.perform
                        performed -> released
                link next publish [noop] ()
                    step-up yes
                    right publish
                    do doc.perform
                        performed -> released

            state released terminal done success
                finalized
                frozen
            """;

    @TempDir
    Path temp;

    private Fixture staged(LocalRemote remote) {
        var fixture = DocumentTransitionsTest.open(temp, remote,
                StageOperationsTest.definition(StageOperationsTest.workflow(STAGED, false)),
                new TestSigning(Integer.MAX_VALUE));
        value(fixture.writer().fetch());
        return fixture;
    }

    /** The files of the tip of the working branch of a document with another state in its status. */
    private static Map<String, byte[]> inState(LocalRemote remote, DocumentKey key, String state) {
        Map<String, byte[]> moved = new LinkedHashMap<>();
        files(remote.repository(), StoreReferences.target(key)).forEach((path, content) -> moved.put(path,
                bytes(content)));
        moved.put(TestWorkflow.statusPath(directory(key) + DocumentLayout.DOCUMENT_FILE), TestWorkflow.status(state));
        return moved;
    }

    @Test
    @DisplayName("GDR-FORMS-17: on a frozen document a finalize transition that did not enter its state is refused"
            + " as frozen before its access check and its identity verification")
    void finalizeIntoTheFrozenStateOfAFrozenDocument(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        var check = new Recording(Map.of("publish", AccessResult.DENIED));
        List<VerificationRequest> verifications = new ArrayList<>();
        IdentityVerifier verifier = request -> {
            verifications.add(request);
            return VerificationResult.VERIFIED;
        };
        try (var fixture = DocumentTransitionsTest.openChecked(temp, remote,
                     DocumentTransitionsTest.perDocumentDefinition(IntegrityFixtures.workflow(TWO_WAYS)),
                     new TestSigning(Integer.MAX_VALUE), verifier, check)) {
            submitted(fixture, key);
            performed(perform(fixture, REVIEWER, key, "release"));
            List<String> asked = List.copyOf(check.rights());

            var other = perform(fixture, REVIEWER, key, "publish");
            List<String> askedByTheOther = List.copyOf(check.rights());
            var again = perform(fixture, REVIEWER, key, "release");

            assertAll(
                    () -> assertEquals(FROZEN, other, "the transition that did not enter the state"),
                    () -> assertEquals(asked, askedByTheOther, "no right asked for it"),
                    () -> assertEquals(List.of(), verifications, "and no identity verification"),
                    () -> assertEquals(FROZEN, again, "the transition that entered it, its finalize complete"),
                    () -> assertEquals(List.of("release", "release"), check.rights(),
                            "the entering transition is asked its right before the fetch that decides"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-17: a version whose reference reached the clone and not the remote is still published by"
            + " the transition that entered the frozen state")
    void versionReferenceLeftUnpushed(@Remote LocalRemote remote) throws Exception {
        seedMain(remote);
        var key = document();
        var version = StoreReferences.version(key, 1);
        try (var fixture = IntegrityFixtures.open(temp, remote, WORKFLOW)) {
            submitted(fixture, key);
            var released = performed(perform(fixture, REVIEWER, key, "release"));
            // as a finalize leaves it whose push of the version reference failed: main holds the version commit and
            // the clone its reference, the remote none
            RefUpdate removal = remote.repository().updateRef(version);
            removal.setForceUpdate(true);
            removal.delete();

            var retried = perform(fixture, REVIEWER, key, "release");

            assertAll(
                    () -> assertEquals(released.commitId(), performed(retried).commitId(),
                            "the retry completes the finalize with the version commit main holds"),
                    () -> assertNotNull(remote.repository().exactRef(version),
                            "and the remote holds the reference of the version"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-17: while the finalize into a frozen state is unfinished, only the transition that entered"
            + " the state is asked its right; another finalize transition into it is refused as frozen")
    void unfinishedFinalizeIntoTheFrozenState(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        var target = StoreReferences.target(key);
        var check = new Recording(Map.of("publish", AccessResult.DENIED));
        try (var fixture = DocumentTransitionsTest.openChecked(temp, remote,
                     DocumentTransitionsTest.perDocumentDefinition(IntegrityFixtures.workflow(TWO_WAYS)),
                     new TestSigning(Integer.MAX_VALUE), DocumentTransitionsTest.VERIFY_EVERY, check)) {
            submitted(fixture, key);
            // the save of a finalize through release, whose version was not created
            Map<String, byte[]> saved = inState(remote, key, "released");
            var unfinished = savedThrough(remote.repository(), target, "release", saved,
                    tip(remote.repository(), target));
            value(fixture.writer().fetch());

            var other = perform(fixture, REVIEWER, key, "publish");
            List<String> askedByTheOther = List.copyOf(check.rights());
            var resumed = perform(fixture, REVIEWER, key, "release");

            assertAll(
                    () -> assertEquals(FROZEN, other, "the transition that did not enter the state"),
                    () -> assertEquals(List.of(), askedByTheOther, "no right asked for it"),
                    () -> assertEquals(List.of("release"), check.rights(),
                            "the entering transition is asked its right"),
                    () -> assertEquals(1, Objects.requireNonNull(performed(resumed).version()).number(),
                            "and completes the finalize: the first version"),
                    () -> assertEquals(unfinished, tip(remote.repository(), target),
                            "of the saved commit, nothing saved onto it"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-17: a document finalized into a frozen state refuses every transition, nothing written")
    void frozenDocumentRefusesEveryTransition(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        var target = StoreReferences.target(key);
        try (var fixture = IntegrityFixtures.open(temp, remote, WORKFLOW)) {
            submitted(fixture, key);
            var released = performed(perform(fixture, REVIEWER, key, "release"));
            var saved = tip(remote.repository(), target);
            var main = tip(remote.repository(), StoreReferences.MAIN);

            var noted = fixture.perform(AUTHOR, ATTESTATION, key, "note", List.of(summary(key, "Changed.\n")));
            var edited = fixture.perform(AUTHOR, ATTESTATION, key, "edit", complete(key, "Second"));
            var again = perform(fixture, REVIEWER, key, "release");
            var unknown = perform(fixture, AUTHOR, key, "no-such-transition");

            assertAll(
                    () -> assertEquals(1, Objects.requireNonNull(released.version()).number(), "the version"),
                    () -> assertEquals(FROZEN, noted, "a save transition with edits"),
                    () -> assertEquals(FROZEN, edited, "a draft write"),
                    () -> assertEquals(FROZEN, again, "the finalize that is complete"),
                    () -> assertEquals(FROZEN, unknown, "a transition the workflow does not have"),
                    () -> assertEquals(saved, tip(remote.repository(), target), "the working branch unchanged"),
                    () -> assertEquals(main, tip(remote.repository(), StoreReferences.MAIN), "main unchanged"),
                    () -> assertNull(tip(remote.repository(), StoreReferences.version(key, 2)), "no second version"),
                    () -> assertTrue(files(fixture.bareClone(), value(StoreReferences.draft("p-author", key)))
                                    .values().stream().noneMatch(content -> content.contains("Second")),
                            "the draft holds no edit of a refused call"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-17: the possible transitions of a frozen document: frozen, not editable, none")
    void possibleOfFrozenDocument(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        try (var fixture = IntegrityFixtures.open(temp, remote, WORKFLOW)) {
            submitted(fixture, key);
            var inReview = fixture.transitions().possible(AUTHOR, key);
            performed(perform(fixture, REVIEWER, key, "release"));

            var possible = fixture.transitions().possible(AUTHOR, key);

            assertAll(
                    () -> assertEquals(FormsResult.ok(new PossibleTransitions("released",
                                    PossibleTransitions.Granted.NO, true, List.of())), possible,
                            "frozen, not editable and no transition"),
                    () -> assertFalse(Objects.requireNonNull(inReview.value()).frozen(), "a state that is not frozen"),
                    () -> assertEquals(PossibleTransitions.Granted.YES,
                            Objects.requireNonNull(inReview.value()).editable(), "and takes content"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-17: a save whose branch a frozen finalize reached during the call is DOCUMENT_FROZEN")
    void concurrentSaveRacingFrozenFinalize(@Remote LocalRemote remote) {
        var main = seedMain(remote);
        var key = document();
        var target = StoreReferences.target(key);
        var document = directory(key) + DocumentLayout.DOCUMENT_FILE;
        var inReview = commit(remote.repository(), target, stored(document, "First", "owner", "review"), main);
        var racing = TestPersons.caller("p-racing-save");
        try (var fixture = IntegrityFixtures.open(temp, remote, WORKFLOW)) {
            value(fixture.writer().fetch());
            // the lookups of the call are the resolution, the draft write and the save: before the save, after the
            // state was read as review, the finalize of another writer reaches the branch
            ObjectId[] released = new ObjectId[1];
            TestPersons.beforeLookup(racing, 2, () -> released[0] = savedThrough(remote.repository(), target,
                    "release", stored(document, "First", "owner", "released"), inReview));

            var result = fixture.perform(racing, ATTESTATION, key, "note", List.of(summary(key, "Too late.\n")));

            assertAll(
                    () -> assertEquals(FROZEN, result, "refused on the attempt, against the tip it commits on"),
                    () -> assertEquals(released[0], tip(remote.repository(), target),
                            "the frozen document as the finalize left it"));
        } finally {
            TestPersons.forget(racing);
        }
    }

    @Test
    @DisplayName("GDR-FORMS-17: a stage operation on a frozen document is DOCUMENT_FROZEN, nothing written")
    void stageOperationOnFrozenDocument(@Remote LocalRemote remote) {
        var key = document();
        var seeded = StageOperationsTest.seed(remote, key, "released",
                StageOperationsTest.completed(Map.of("relevant", false)), null, null);
        try (var fixture = staged(remote)) {
            var reopened = fixture.transitions().reopen(AUTHOR, ATTESTATION, key, "triage",
                    DocumentTransitions.Change.of(List.of(), "Reopen"));
            var completed = fixture.transitions().complete(AUTHOR, ATTESTATION, key, "response",
                    DocumentTransitions.Change.of(List.of(), "Complete"));

            assertAll(
                    () -> assertEquals(FROZEN, reopened, "reopen, refused before anything is written"),
                    () -> assertEquals(FROZEN, completed, "complete"),
                    () -> assertEquals(seeded, tip(remote.repository(), StoreReferences.target(key)), "nothing saved"),
                    () -> assertNull(tip(fixture.bareClone(), value(StoreReferences.draft("p-author", key))),
                            "no draft written"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-17: a stage operation whose branch a frozen finalize reached during the call is"
            + " DOCUMENT_FROZEN")
    void stageOperationRacingFrozenFinalize(@Remote LocalRemote remote) {
        var key = document();
        var target = StoreReferences.target(key);
        var inReview = StageOperationsTest.seed(remote, key, "review",
                StageOperationsTest.completed(Map.of("relevant", false)), null, null);
        var racing = TestPersons.caller("p-racing-stage");
        try (var fixture = staged(remote)) {
            // before the save of the operation, after its state was read as review and its draft written
            ObjectId[] released = new ObjectId[1];
            TestPersons.beforeLookup(racing, 2, () -> released[0] = savedThrough(remote.repository(), target,
                    "release", inState(remote, key, "released"), inReview));

            var reopened = fixture.transitions().reopen(racing, ATTESTATION, key, "triage",
                    DocumentTransitions.Change.of(List.of(), "Reopen"));

            assertAll(
                    () -> assertEquals(FROZEN, reopened, "refused on the attempt"),
                    () -> assertEquals(released[0], tip(remote.repository(), target),
                            "the frozen document as the finalize left it"),
                    () -> assertTrue(StageOperationsTest.hasCompletion(StageOperationsTest.partOnRemote(remote, key,
                            "triage")), "the completion of the stage kept"));
        } finally {
            TestPersons.forget(racing);
        }
    }

    @Test
    @DisplayName("GDR-FORMS-17: attach and detach on a frozen document are DOCUMENT_FROZEN, nothing read or written")
    void attachmentsOnFrozenDocument(@Remote LocalRemote remote) {
        var main = seedMain(remote);
        var key = document();
        var seeded = commit(remote.repository(), StoreReferences.target(key),
                stored(directory(key) + DocumentLayout.DOCUMENT_FILE, "First", "owner", "released"), main);
        var content = bytes("an offer");
        try (var fixture = IntegrityFixtures.open(temp, remote, WORKFLOW)) {
            value(fixture.writer().fetch());
            var attachments = new Attachments(fixture.writer(), DocumentTransitionsTest.perDocument(),
                    DocumentTransitionsTest.schema(), IntegrityFixtures.workflow(WORKFLOW).units(), null);
            var attachment = Objects.requireNonNull(Attachment.of(Ulid.next(),
                    "offer.txt", "text/plain", content.length).value());

            var attached = attachments.attach(AUTHOR, key, "offer.txt", "text/plain",
                    new ByteArrayInputStream(content), content.length, "Attach");
            var detached = attachments.detach(AUTHOR, key, attachment, "Detach");

            assertAll(
                    () -> assertEquals(FormsResult.of(FormsOutcome.DOCUMENT_FROZEN, "document: frozen"), attached,
                            "attach"),
                    () -> assertEquals(FormsResult.of(FormsOutcome.DOCUMENT_FROZEN, "document: frozen"), detached,
                            "detach"),
                    () -> assertNull(tip(fixture.bareClone(), value(StoreReferences.draft("p-author", key))),
                            "no draft written"),
                    () -> assertEquals(seeded, tip(remote.repository(), StoreReferences.target(key)),
                            "nothing saved"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-17: frozen marks a finalized state that is entered on finalize and never left")
    void frozenInTheWorkflowFile() {
        var units = IntegrityFixtures.workflow(WORKFLOW).units();
        String notFinalized = WORKFLOW.replace("state review\n", "state review\n    frozen\n");
        String left = WORKFLOW.replace("""
                state released terminal done success
                    finalized
                    frozen
                """, """
                state released
                    finalized
                    frozen
                    link next recall [noop] ()
                        do doc.perform
                            performed -> draft
                """);
        String onSave = IntegrityFixtures.withClauses(WORKFLOW, "release", "mechanism save");
        String initial = WORKFLOW.replace("start draft", "start released");

        assertAll(
                () -> assertEquals(List.of(false, false, true, true),
                        List.of(units.isFrozen("review"), units.isFrozen("approved"), units.isFrozen("released"),
                                units.hasFrozenState()), "the marked state"),
                () -> DocumentUnitsTest.assertFinding(TestWorkflow.parse(notFinalized, null), notFinalized,
                        "state review", "document.frozen", "a state that is not finalized"),
                () -> DocumentUnitsTest.assertFinding(TestWorkflow.parse(left, null), left, "link next recall",
                        "document.frozen", "a transition that leaves a frozen state"),
                () -> DocumentUnitsTest.assertFinding(TestWorkflow.parse(onSave, null), onSave, "link next release",
                        "document.frozen", "a frozen state entered on save"),
                () -> DocumentUnitsTest.assertFinding(TestWorkflow.parse(initial, null), initial, "state released",
                        "document.frozen", "a frozen initial state"));
    }
}
