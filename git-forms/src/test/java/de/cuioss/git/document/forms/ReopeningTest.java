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
import static de.cuioss.git.document.forms.IntegrityFixtures.REOPENING;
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


import de.cuioss.git.document.forms.DocumentTransitionsTest.TestSigning;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Reopening a finalized document by the transition {@code save} (GDR-FORMS-18) against a {@code git-testing} local
 * remote: one commit holds the edit and the state editing starts in and carries the trailer {@code Transition: save};
 * the next finalize gives the next version; a frozen state and a state without the transition are not reopened; and a
 * stage operation waits for the reopening.
 * <p>
 * The workflows, the trailer and the details are the contract and kept as literals; ULIDs are generated.
 */
@EnableGeneratorController
@DisplayName("DocumentTransitions, reopening by save (GDR-FORMS-18)")
class ReopeningTest {

    @TempDir
    Path temp;

    @Test
    @DisplayName("GDR-FORMS-18: the first save of a finalized document reopens it in the same commit; the next"
            + " finalize is version 2")
    void firstSaveReopens(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        var target = StoreReferences.target(key);
        var path = directory(key) + DocumentLayout.DOCUMENT_FILE;
        try (var fixture = IntegrityFixtures.open(temp, remote, REOPENING)) {
            submitted(fixture, key);
            performed(perform(fixture, REVIEWER, key, "approve"));
            var approved = Objects.requireNonNull(tip(remote.repository(), target));
            var possible = Objects.requireNonNull(fixture.transitions().possible(AUTHOR, key).value());

            var reopened = performed(fixture.perform(AUTHOR, ATTESTATION, key, "save",
                    List.of(summary(key, "Changed after the first version.\n"))));
            var saved = Objects.requireNonNull(tip(remote.repository(), target));
            var inDraft = state(remote.repository(), target, path);
            performed(perform(fixture, AUTHOR, key, "submit"));
            var second = performed(perform(fixture, REVIEWER, key, "approve"));

            assertAll(
                    () -> assertEquals(List.of(new PossibleTransitions.Entry("save", "draft", null, false, false)),
                            possible.transitions(), "the one transition out of the finalized state"),
                    () -> assertEquals(reopened.commitId(), saved.name(), "one save commit"),
                    () -> assertEquals(List.of(approved), DocumentTransitionsTest.parents(remote.repository(), saved),
                            "on the approved one"),
                    () -> assertNull(reopened.version(), "a save, no version"),
                    () -> assertEquals("draft", inDraft, "in the state editing starts in"),
                    () -> assertTrue(trailers(remote.repository(), saved).contains("Transition: save"),
                            () -> "the trailer: " + trailers(remote.repository(), saved)),
                    () -> assertEquals(2, Objects.requireNonNull(second.version()).number(), "the next version"),
                    () -> assertEquals("Changed after the first version.\n", files(remote.repository(),
                                    StoreReferences.version(key, 2)).get(directory(key) + "narrative/summary.adoc"),
                            "the edit of the reopening save is in the second version"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-18: a save without a change reopens a finalized document too")
    void reopenedWithoutAChange(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        var target = StoreReferences.target(key);
        try (var fixture = IntegrityFixtures.open(temp, remote, REOPENING)) {
            submitted(fixture, key);
            performed(perform(fixture, REVIEWER, key, "approve"));

            var reopened = performed(perform(fixture, AUTHOR, key, "save"));

            assertAll(
                    () -> assertEquals("draft", state(remote.repository(), target,
                            directory(key) + DocumentLayout.DOCUMENT_FILE), "reopened"),
                    () -> assertEquals(reopened.commitId(), Objects.requireNonNull(tip(remote.repository(), target))
                            .name(), "by a commit of its own"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-18: a frozen document and a finalized one whose state offers no save are not reopened")
    void noReopeningElsewhere(@Remote LocalRemote remote) {
        seedMain(remote);
        var frozen = document();
        var plain = document();
        try (var fixture = IntegrityFixtures.open(temp, remote, REOPENING);
             var without = IntegrityFixtures.open(temp.resolve("without"), remote, WORKFLOW)) {
            submitted(fixture, frozen);
            performed(perform(fixture, REVIEWER, frozen, "release"));
            submitted(without, plain);
            performed(perform(without, REVIEWER, plain, "approve"));

            assertAll(
                    () -> assertEquals(refused(FormsOutcome.DOCUMENT_FROZEN, "document: frozen"),
                            perform(fixture, AUTHOR, frozen, "save"), "a frozen state"),
                    () -> assertEquals(refused(FormsOutcome.TRANSITION_REFUSED,
                            DocumentTransitions.NOT_IN_CURRENT_STATE), perform(without, AUTHOR, plain, "save"),
                            "a finalized state without the transition"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-18: a stage operation on a finalized document that save reopens is refused until the"
            + " document is reopened")
    void stageOperationWaitsForTheReopening(@Remote LocalRemote remote) {
        var key = document();
        var target = StoreReferences.target(key);
        var approved = StageOperationsTest.seed(remote, key, "approved",
                StageOperationsTest.completed(Map.of("relevant", false)), null, null);
        var definition = StageOperationsTest.definition(StageOperationsTest.workflow(REOPENING, false));
        try (var fixture = DocumentTransitionsTest.open(temp, remote, definition, new TestSigning(Integer.MAX_VALUE))) {
            DocumentTransitionsTest.value(fixture.writer().fetch());
            var change = DocumentTransitions.Change.of(List.of(), "Reopen triage");

            var finalized = fixture.transitions().reopen(AUTHOR, ATTESTATION, key, "triage", change);
            var saved = tip(remote.repository(), target);
            performed(perform(fixture, AUTHOR, key, "save"));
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
}
