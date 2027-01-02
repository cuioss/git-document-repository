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
import static de.cuioss.git.document.forms.DocumentTransitionsTest.value;
import static de.cuioss.git.document.forms.IntegrityFixtures.AUTHOR;
import static de.cuioss.git.document.forms.IntegrityFixtures.REOPENING;
import static de.cuioss.git.document.forms.IntegrityFixtures.REVIEWER;
import static de.cuioss.git.document.forms.IntegrityFixtures.WORKFLOW;
import static de.cuioss.git.document.forms.IntegrityFixtures.perform;
import static de.cuioss.git.document.forms.IntegrityFixtures.performed;
import static de.cuioss.git.document.forms.IntegrityFixtures.refused;
import static de.cuioss.git.document.forms.IntegrityFixtures.savedSummary;
import static de.cuioss.git.document.forms.IntegrityFixtures.submitted;
import static de.cuioss.git.document.forms.IntegrityFixtures.summary;
import static de.cuioss.git.document.forms.IntegrityFixtures.trailers;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;


import de.cuioss.git.document.forms.DocumentTransitions.Result;
import de.cuioss.git.document.forms.DocumentTransitionsTest.Fixture;
import de.cuioss.git.document.forms.DocumentTransitionsTest.TestSigning;
import de.cuioss.git.document.store.Caller;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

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

    /**
     * {@link IntegrityFixtures#REOPENING} whose state {@code approved} also has {@code republish}, a finalize into the
     * finalized state {@code republished}, {@code jot}, an intermediate save, and {@code revise}, a save into
     * {@code draft}; {@code republished} offers {@code withdraw}, a save into {@code draft} as well, beside its
     * reopening {@code save}.
     */
    private static final String BESIDE = REOPENING.replace("""
                link next save [noop] ()
                    do doc.reopen
                        reopened -> draft
            """, """
                link next save [noop] ()
                    do doc.reopen
                        reopened -> draft
                link next republish [noop] ()
                    step-up no
                    do doc.perform
                        performed -> republished
                link next jot [noop] ()
                    mechanism intermediate-save
                    do doc.perform
                        performed -> approved
                link next revise [noop] ()
                    do doc.perform
                        performed -> draft

            state republished
                finalized
                link next save [noop] ()
                    do doc.reopen
                        reopened -> draft
                link next withdraw [noop] ()
                    do doc.perform
                        performed -> draft
            """);

    private static final Result REOPENED_FIRST = refused(FormsOutcome.TRANSITION_REFUSED,
            "content: a finalized document is reopened by its first save");

    /** How changed content reaches a call of another transition than {@code save}. */
    enum Content {
        EDITS, MOVED_BINARY, DRAFT, DRAFT_DURING_THE_CALL;

        /** Calls a transition of the finalized state with the content. */
        Result call(Fixture fixture, Caller caller, DocumentKey key, String transition) {
            var writer = fixture.writer();
            switch (this) {
                case EDITS -> {
                    return fixture.perform(caller, ATTESTATION, key, transition, List.of(summary(key, "Changed.\n")));
                }
                case MOVED_BINARY -> {
                    byte[] bytes = DocumentTransitionsTest.bytes("A scan.\n");
                    var scan = value(writer.binaries().upload(new ByteArrayInputStream(bytes), bytes.length));
                    value(writer.binaries().draft(caller, key, List.of(),
                            Map.of(directory(key) + "narrative/scan.adoc", scan), "Attach"));
                }
                case DRAFT -> value(writer.draft(caller, key, List.of(summary(key, "Changed.\n")), "Autosave"));
                case DRAFT_DURING_THE_CALL -> TestPersons.beforeLookup(caller, 1, () -> value(
                        writer.draft(caller, key, List.of(summary(key, "Changed.\n")), "Autosave")));
            }
            return perform(fixture, caller, key, transition);
        }
    }

    @ParameterizedTest
    @EnumSource(Content.class)
    @DisplayName("GDR-FORMS-18: a finalize out of a finalized state that save reopens takes no changed content")
    void onlySaveChangesTheContent(Content content, @Remote LocalRemote remote) {
        assertRefused(content, "republish", remote);
    }

    @ParameterizedTest
    @EnumSource(Content.class)
    @DisplayName("GDR-FORMS-18: a transition back to editing beside the reopening save takes no changed content")
    void noOtherWayBackChangesTheContent(Content content, @Remote LocalRemote remote) {
        assertRefused(content, "revise", remote);
    }

    @Test
    @DisplayName("GDR-FORMS-18: an intermediate save of a finalized document writes the draft only")
    void intermediateSaveKeepsTheDocument(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        var target = StoreReferences.target(key);
        try (var fixture = IntegrityFixtures.open(temp, remote, BESIDE)) {
            submitted(fixture, key);
            performed(perform(fixture, REVIEWER, key, "approve"));
            var approved = tip(remote.repository(), target);

            performed(fixture.perform(AUTHOR, ATTESTATION, key, "jot", List.of(summary(key, "Changed.\n"))));
            var withDraft = perform(fixture, AUTHOR, key, "republish");

            assertAll(
                    () -> assertEquals(REOPENED_FIRST, withDraft, "the draft is saved by the reopening only"),
                    () -> assertEquals(approved, tip(remote.repository(), target), "the document stays as it is"));
        }
    }

    private void assertRefused(Content content, String transition, LocalRemote remote) {
        seedMain(remote);
        var key = document();
        var target = StoreReferences.target(key);
        var caller = TestPersons.caller("p-beside-" + transition);
        try (var fixture = IntegrityFixtures.open(temp, remote, BESIDE)) {
            submitted(fixture, key);
            performed(perform(fixture, REVIEWER, key, "approve"));
            var approved = tip(remote.repository(), target);
            var main = tip(remote.repository(), StoreReferences.MAIN);

            var result = content.call(fixture, caller, key, transition);

            assertAll(
                    () -> assertEquals(REOPENED_FIRST, result, "refused"),
                    () -> assertEquals(approved, tip(remote.repository(), target), "nothing saved"),
                    () -> assertEquals(main, tip(remote.repository(), StoreReferences.MAIN), "main unchanged"),
                    () -> assertNull(tip(remote.repository(), StoreReferences.version(key, 2)), "no version"));
        } finally {
            TestPersons.forget(caller);
        }
    }

    @Test
    @DisplayName("GDR-FORMS-18: a finalize out of a finalized state without changed content creates the next version")
    void finalizedAgainWithoutAChange(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        try (var fixture = IntegrityFixtures.open(temp, remote, BESIDE)) {
            submitted(fixture, key);
            performed(perform(fixture, REVIEWER, key, "approve"));
            // a draft that repeats the saved content, as an autosave of an unchanged form writes it
            value(fixture.writer().draft(AUTHOR, key, List.of(summary(key, savedSummary(remote, key))), "Autosave"));

            var again = performed(perform(fixture, AUTHOR, key, "republish"));
            var back = performed(perform(fixture, AUTHOR, key, "withdraw"));

            assertAll(
                    () -> assertEquals(2, Objects.requireNonNull(again.version()).number(), "the next version"),
                    () -> assertEquals(files(remote.repository(), StoreReferences.version(key, 1))
                                    .get(directory(key) + "narrative/summary.adoc"),
                            files(remote.repository(), StoreReferences.version(key, 2))
                                    .get(directory(key) + "narrative/summary.adoc"), "of the same content"),
                    () -> assertNull(back.version(), "and the other way back to editing stays valid"));
        }
    }
}
