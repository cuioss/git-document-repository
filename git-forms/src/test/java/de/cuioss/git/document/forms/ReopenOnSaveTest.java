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
import static de.cuioss.git.document.forms.DocumentTransitionsTest.directory;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.document;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.files;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.seedMain;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.state;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.tip;
import static de.cuioss.git.document.forms.IntegrityFixtures.AUTHOR;
import static de.cuioss.git.document.forms.IntegrityFixtures.REVIEWER;
import static de.cuioss.git.document.forms.IntegrityFixtures.WORKFLOW;
import static de.cuioss.git.document.forms.IntegrityFixtures.perform;
import static de.cuioss.git.document.forms.IntegrityFixtures.performed;
import static de.cuioss.git.document.forms.IntegrityFixtures.refused;
import static de.cuioss.git.document.forms.IntegrityFixtures.submitted;
import static de.cuioss.git.document.forms.IntegrityFixtures.summary;
import static de.cuioss.git.document.forms.IntegrityFixtures.trailers;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;


import de.cuioss.git.document.forms.DocumentTransitionsTest.TestSigning;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The option {@code reopen-on-save} of a workflow (GDR-FORMS-18) against a {@code git-testing} local remote: a
 * finalized document that is not frozen offers the transition {@code gdr-reopen}, whose save moves the document to
 * the named state in the commit that holds its edits and carries the trailer {@code Transition: gdr-reopen}; the next
 * finalize gives the next version; a declared transition out of the finalized state stays valid beside it; a frozen
 * state and a workflow without the option have no such transition; and the unit accepts the clause only for
 * a state that is not finalized.
 * <p>
 * The workflows, the id of the transition, the trailer and the details are the contract and kept as literals; ULIDs
 * are generated.
 */
@EnableTestLogger(rootLevel = TestLogLevel.DEBUG)
@DisplayName("DocumentTransitions, reopen on save (GDR-FORMS-18)")
class ReopenOnSaveTest {

    /** {@link IntegrityFixtures#WORKFLOW} with the option: a save of an approved document reopens it as a draft. */
    private static final String REOPENING = "reopen-on-save draft\n" + WORKFLOW;

    @TempDir
    Path temp;

    @Test
    @DisplayName("GDR-FORMS-18: the first save of a finalized document reopens it in the same commit; the next"
            + " finalize is version 2")
    void firstSaveReopens(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        var target = StoreReferences.target(key);
        var document = directory(key) + DocumentLayout.DOCUMENT_FILE;
        try (var fixture = IntegrityFixtures.open(temp, remote, REOPENING)) {
            submitted(fixture, key);
            var first = performed(perform(fixture, REVIEWER, key, "approve"));
            var possible = Objects.requireNonNull(fixture.transitions().possible(AUTHOR, key).value());

            var reopened = performed(fixture.perform(AUTHOR, ATTESTATION, key, DocumentUnits.REOPEN_ID,
                    List.of(summary(key, "Changed after the first version.\n"))));
            var saved = tip(remote.repository(), target);
            performed(perform(fixture, AUTHOR, key, "submit"));
            var second = performed(perform(fixture, REVIEWER, key, "approve"));

            assertAll(
                    () -> assertEquals(1, Objects.requireNonNull(first.version()).number(), "the first version"),
                    () -> assertEquals(List.of(new PossibleTransitions.Entry("revise", "draft", null, false, false),
                                    new PossibleTransitions.Entry("gdr-reopen", "draft", null, false, false)),
                            possible.transitions(),
                            "the declared transition, then the one the option adds"),
                    () -> assertEquals(reopened.commitId(), Objects.requireNonNull(saved).name(), "one save commit"),
                    () -> assertNull(reopened.version(), "a save, no version"),
                    () -> assertTrue(trailers(remote.repository(), saved).contains("Transition: gdr-reopen"),
                            () -> "the trailer of the library's transition: "
                                    + trailers(remote.repository(), saved)),
                    () -> assertEquals(2, Objects.requireNonNull(second.version()).number(), "the next version"),
                    () -> assertEquals("Changed after the first version.\n", files(remote.repository(),
                                    StoreReferences.version(key, 2)).get(directory(key) + "narrative/summary.adoc"),
                            "the edit of the reopening save is in the second version"),
                    () -> assertEquals("approved", state(remote.repository(), StoreReferences.version(key, 2),
                            document), "finalized again"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-18: the reopening commit holds the state and the edit together")
    void reopeningCommitHoldsStateAndEdit(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        var target = StoreReferences.target(key);
        try (var fixture = IntegrityFixtures.open(temp, remote, REOPENING)) {
            submitted(fixture, key);
            performed(perform(fixture, REVIEWER, key, "approve"));
            var approved = tip(remote.repository(), target);

            performed(fixture.perform(AUTHOR, ATTESTATION, key, "gdr-reopen", List.of(summary(key, "Changed.\n"))));

            var files = files(remote.repository(), target);
            assertAll(
                    () -> assertEquals("draft", state(remote.repository(), target,
                            directory(key) + DocumentLayout.DOCUMENT_FILE), "the state the option names"),
                    () -> assertEquals("Changed.\n", files.get(directory(key) + "narrative/summary.adoc"),
                            "the edit"),
                    () -> assertEquals(List.of(Objects.requireNonNull(approved)), DocumentTransitionsTest.parents(
                                    remote.repository(), Objects.requireNonNull(tip(remote.repository(), target))),
                            "one commit on the approved one"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-18: a declared transition out of the finalized state stays valid beside the option")
    void declaredRevisionStaysValid(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        var target = StoreReferences.target(key);
        try (var fixture = IntegrityFixtures.open(temp, remote, REOPENING)) {
            submitted(fixture, key);
            performed(perform(fixture, REVIEWER, key, "approve"));

            performed(perform(fixture, AUTHOR, key, "revise"));

            assertAll(
                    () -> assertEquals("draft", state(remote.repository(), target,
                            directory(key) + DocumentLayout.DOCUMENT_FILE), "revised"),
                    () -> assertTrue(trailers(remote.repository(), tip(remote.repository(), target))
                            .contains("Transition: revise"), "under its own id"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-18: no reopening from a state that is not finalized, from a frozen one or without the"
            + " option")
    void noReopeningElsewhere(@Remote LocalRemote remote) {
        seedMain(remote);
        var inReview = document();
        var frozen = document();
        var plain = document();
        try (var fixture = IntegrityFixtures.open(temp, remote, REOPENING);
             var without = IntegrityFixtures.open(temp.resolve("without"), remote, WORKFLOW)) {
            submitted(fixture, inReview);
            submitted(fixture, frozen);
            performed(perform(fixture, REVIEWER, frozen, "release"));
            submitted(without, plain);
            performed(perform(without, REVIEWER, plain, "approve"));
            var notAllowed = refused(FormsOutcome.TRANSITION_REFUSED, DocumentTransitions.NOT_IN_CURRENT_STATE);

            assertAll(
                    () -> assertEquals(notAllowed, perform(fixture, AUTHOR, inReview, "gdr-reopen"),
                            "a state that is not finalized"),
                    () -> assertEquals(refused(FormsOutcome.DOCUMENT_FROZEN, "document: frozen"),
                            perform(fixture, AUTHOR, frozen, "gdr-reopen"), "a frozen state"),
                    () -> assertEquals(refused(FormsOutcome.TRANSITION_REFUSED, "transition: not in the workflow"),
                            perform(without, AUTHOR, plain, "gdr-reopen"), "a workflow without the option"),
                    () -> assertEquals(Optional.empty(), IntegrityFixtures.workflow(WORKFLOW).units().reopenOnSave(),
                            "no option"),
                    () -> assertEquals(Optional.of("draft"), IntegrityFixtures.workflow(REOPENING).units().reopenOnSave(),
                            "the option"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-18: with reopen-on-save a stage operation on a finalized document is refused until the"
            + " document is reopened")
    void stageOperationWaitsForTheReopening(@Remote LocalRemote remote) {
        var key = document();
        var target = StoreReferences.target(key);
        var approved = StageOperationsTest.seed(remote, key, "approved",
                StageOperationsTest.completed(Map.of("relevant", false)), null, null);
        var definition = StageOperationsTest.definition(StageOperationsTest.workflow("""
                reopen-on-save draft
                start draft

                state draft
                    link next save [noop] ()
                        mechanism save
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
                    link next approve [noop] ()
                        mechanism finalize
                        step-up no
                        do doc.perform
                            performed -> approved

                state approved terminal done success
                    finalized
                """, false));
        try (var fixture = DocumentTransitionsTest.open(temp, remote, definition, new TestSigning(Integer.MAX_VALUE))) {
            DocumentTransitionsTest.value(fixture.writer().fetch());
            var change = DocumentTransitions.Change.of(List.of(), "Reopen triage");

            var finalized = fixture.transitions().reopen(AUTHOR, ATTESTATION, key, "triage", change);
            var saved = tip(remote.repository(), target);
            performed(perform(fixture, AUTHOR, key, "gdr-reopen"));
            var reopened = performed(fixture.transitions().reopen(AUTHOR, ATTESTATION, key, "triage", change));

            assertAll(
                    () -> assertEquals(refused(FormsOutcome.TRANSITION_REFUSED,
                            "stage: a finalized document is reopened by its first save"), finalized,
                            "no save keeps a finalized document finalized"),
                    () -> assertEquals(approved, saved, "nothing saved by the refused call"),
                    () -> assertEquals("draft", state(remote.repository(), target,
                            directory(key) + DocumentLayout.DOCUMENT_FILE), "reopened"),
                    () -> assertEquals(reopened.commitId(), Objects.requireNonNull(tip(remote.repository(), target))
                            .name(), "the stage operation saved in the reopened document"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-18: reopen-on-save names a state of the workflow that is not finalized")
    void optionInTheWorkflowFile() {
        String staysFinalized = REOPENING.replace("""
                    link next revise [noop] ()
                        do doc.perform
                            performed -> draft
                """, """
                    link next revise [noop] ()
                        mechanism save
                        do doc.perform
                            performed -> approved
                """);
        String unknown = "reopen-on-save archived\n" + WORKFLOW;
        String finalized = "reopen-on-save approved\n" + WORKFLOW;
        String number = "reopen-on-save 7\n" + WORKFLOW;
        String twoWords = "reopen-on-save draft review\n" + WORKFLOW;

        assertAll(
                () -> DocumentUnitsTest.assertFinding(TestWorkflow.parse(staysFinalized, null), staysFinalized,
                        "link next revise", "document.reopen-on-save", "a save that stays finalized"),
                () -> DocumentUnitsTest.assertFinding(TestWorkflow.parse(unknown, null), unknown, "reopen-on-save",
                        "document.reopen-on-save", "an unknown state"),
                () -> DocumentUnitsTest.assertFinding(TestWorkflow.parse(finalized, null), finalized,
                        "reopen-on-save", "document.reopen-on-save", "a finalized state"),
                () -> DocumentUnitsTest.assertFinding(TestWorkflow.parse(number, null), number, "reopen-on-save",
                        "document.reopen-on-save", "no name of a state"),
                () -> DocumentUnitsTest.assertFinding(TestWorkflow.parse(twoWords, null), twoWords, "reopen-on-save",
                        "document.clause", "more than one word"));
    }
}
