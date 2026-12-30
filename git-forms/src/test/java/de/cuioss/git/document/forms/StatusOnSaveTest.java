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
import static de.cuioss.git.document.forms.DocumentTransitionsTest.files;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.parents;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.savedBy;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.seedMain;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.state;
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
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;


import de.cuioss.git.document.forms.DocumentTransitions.Result;
import de.cuioss.git.document.forms.DocumentTransitionsTest.Fixture;
import de.cuioss.git.document.forms.DocumentTransitionsTest.Performed;
import de.cuioss.git.document.forms.DocumentTransitionsTest.TestSigning;
import de.cuioss.git.document.store.Caller;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.SaveReceipt;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Repository;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The status of a document on a save (GDR-FORMS-3, GDR-FORMS-5): every attempt of a transition derives the status from
 * the tip it commits on; a call that is refused or lost leaves the drafts of its caller as they were and no status in
 * one; and after every kind of call the file of the document holds no state and the reserved directory holds the
 * status alone.
 * <p>
 * The workflows, the transitions, the states and the details are the contract and kept as literals; ULIDs are
 * generated.
 */
@EnableTestLogger(rootLevel = TestLogLevel.DEBUG)
@DisplayName("DocumentTransitions, the status on a save (GDR-FORMS-3, GDR-FORMS-5)")
class StatusOnSaveTest {

    /** {@link IntegrityFixtures#WORKFLOW} with the option: a save of an approved document reopens it as a draft. */
    private static final String REOPENING = "reopen-on-save draft\n" + WORKFLOW;

    private static final String SUMMARY = "narrative/summary.adoc";

    private static final Result NOT_IN_STATE = refused(FormsOutcome.TRANSITION_REFUSED,
            DocumentTransitions.NOT_IN_CURRENT_STATE);

    @TempDir
    Path temp;

    private static String documentPath(DocumentKey key) {
        return directory(key) + DocumentLayout.DOCUMENT_FILE;
    }

    /**
     * Writes a commit of another writer onto the working branch of the remote, on its tip and with its files: the
     * status of a given state when one is given, the summary when one is given.
     */
    private static ObjectId rival(LocalRemote remote, DocumentKey key, String transition, @Nullable String state,
            @Nullable String summary) {
        String target = StoreReferences.target(key);
        ObjectId parent = Objects.requireNonNull(tip(remote.repository(), target), "the branch of the document");
        Map<String, byte[]> files = new LinkedHashMap<>();
        files(remote.repository(), target).forEach((path, content) -> files.put(path, bytes(content)));
        if (state != null) {
            files.put(TestWorkflow.statusPath(documentPath(key)), TestWorkflow.status(state));
        }
        if (summary != null) {
            files.put(directory(key) + SUMMARY, bytes(summary));
        }
        return savedBy(remote.repository(), target, new Performed("p-rival", transition), files, parent);
    }

    /** The files below the reserved directory of a document on a reference. */
    private static List<String> reserved(Repository repository, String ref, DocumentKey key) {
        return files(repository, ref).keySet().stream().filter(path -> path.startsWith(directory(key) + "gdr/"))
                .toList();
    }

    /** Whether the file of the document on a reference holds a state under its reserved key. */
    private static boolean holdsState(Repository repository, String ref, DocumentKey key, FormSchema schema) {
        String content = Objects.requireNonNull(files(repository, ref).get(documentPath(key)),
                "the file of the document");
        Map<String, @Nullable Object> document = value(new YamlDocumentCodec(schema).decode(bytes(content)));
        return document.get("gdr") instanceof Map<?, ?> block && block.containsKey("state");
    }

    private static String draftOf(String pseudonym, DocumentKey key) {
        return value(StoreReferences.draft(pseudonym, key));
    }

    @Nested
    @DisplayName("two transitions at once")
    class TwoAtOnce {

        @Test
        @DisplayName("GDR-FORMS-5: a transition whose push is lost to one that moved the state is refused against the"
                + " new tip")
        void rivalMovedTheState(@Remote LocalRemote remote) {
            seedMain(remote);
            var key = document();
            var target = StoreReferences.target(key);
            var racing = TestPersons.caller("p-racing-rework");
            try (var fixture = IntegrityFixtures.open(temp, remote, WORKFLOW)) {
                submitted(fixture, key);
                // after the resolution read the state as review, before the save: another writer reworks the document
                ObjectId[] moved = new ObjectId[1];
                TestPersons.beforeLookup(racing, 1, () -> moved[0] = rival(remote, key, "rework", "draft", null));

                var result = perform(fixture, racing, key, "rework");

                assertAll(
                        () -> assertEquals(NOT_IN_STATE, result, "the status of the new tip decides"),
                        () -> assertEquals(moved[0], tip(remote.repository(), target),
                                "the branch as the other writer left it"),
                        () -> assertEquals("draft", state(remote.repository(), target, documentPath(key)),
                                "its status"),
                        () -> assertNull(tip(fixture.bareClone(), draftOf("p-racing-rework", key)),
                                "no draft left behind"));
            } finally {
                TestPersons.forget(racing);
            }
        }

        @Test
        @DisplayName("GDR-FORMS-5: a transition that keeps the state and brings no content is decided after a fetch, by"
                + " the status another writer left")
        void rivalMovedTheStateBeforeASelfLoop(@Remote LocalRemote remote) {
            seedMain(remote);
            var key = document();
            var target = StoreReferences.target(key);
            try (var fixture = IntegrityFixtures.open(temp, remote, WORKFLOW)) {
                submitted(fixture, key);
                // the clone does not hold it yet: another writer reworks the document on the remote
                var moved = rival(remote, key, "rework", "draft", null);

                var result = perform(fixture, REVIEWER, key, "note");

                assertAll(
                        () -> assertEquals(NOT_IN_STATE, result, "the status of the fetched tip decides"),
                        () -> assertEquals(moved, tip(remote.repository(), target),
                                "the branch as the other writer left it"));
            }
        }

        @Test
        @DisplayName("GDR-FORMS-5: a transition whose push is lost to a save of content derives its status from the new"
                + " tip and keeps that content")
        void rivalSavedContent(@Remote LocalRemote remote) {
            seedMain(remote);
            var key = document();
            var target = StoreReferences.target(key);
            var racing = TestPersons.caller("p-racing-content");
            try (var fixture = IntegrityFixtures.open(temp, remote, WORKFLOW)) {
                submitted(fixture, key);
                // before the save: another writer saves content, the status stays review
                ObjectId[] noted = new ObjectId[1];
                TestPersons.beforeLookup(racing, 1,
                        () -> noted[0] = rival(remote, key, "note", null, "Written by another.\n"));

                var result = performed(perform(fixture, racing, key, "rework"));

                var saved = tip(remote.repository(), target);
                assertAll(
                        () -> assertEquals(result.commitId(), Objects.requireNonNull(saved).name(), "the saved commit"),
                        () -> assertEquals(List.of(Objects.requireNonNull(noted[0])),
                                parents(remote.repository(), saved), "one commit on the one of the other writer"),
                        () -> assertEquals("draft", state(remote.repository(), target, documentPath(key)),
                                "the status advanced from the one of the new tip"),
                        () -> assertEquals("Written by another.\n",
                                files(remote.repository(), target).get(directory(key) + SUMMARY),
                                "the content of the other writer kept"),
                        () -> assertEquals(List.of(TestWorkflow.statusPath(documentPath(key))),
                                reserved(remote.repository(), target, key), "the status alone"));
            } finally {
                TestPersons.forget(racing);
            }
        }
    }

    @Nested
    @DisplayName("the drafts after a call that is refused or lost")
    class Drafts {

        private static final Caller EDITING = TestPersons.caller("p-editing");
        private static final Caller DRAFTED = TestPersons.caller("p-drafted");
        private static final Caller PLAIN = TestPersons.caller("p-plain");

        @Test
        @DisplayName("GDR-FORMS-5: a transition refused before its save writes no draft, also for a call with edits, and"
                + " leaves a draft written before as it was; no draft holds the new status")
        void refusedCall(@Remote LocalRemote remote) {
            seedMain(remote);
            var key = document();
            var target = StoreReferences.target(key);
            var receipt = new SaveReceipt();
            try (var fixture = IntegrityFixtures.open(temp, remote, WORKFLOW)) {
                var inReview = submitted(fixture, key);
                value(fixture.writer().draft(DRAFTED, key, List.of(summary(key, "Drafted before.\n")), "Autosave"));
                var before = files(fixture.bareClone(), draftOf("p-drafted", key));

                // submit leaves the state draft: not allowed in review
                var edited = fixture.perform(EDITING, ATTESTATION, key, "submit",
                        List.of(summary(key, "Edited by the call.\n")));
                var unchanged = perform(fixture, DRAFTED, key, "submit");
                var none = fixture.transitions().perform(PLAIN, ATTESTATION, key, "submit",
                        DocumentTransitions.Change.of(List.of(), "Submit"), receipt);

                assertAll(
                        () -> assertEquals(List.of(NOT_IN_STATE, NOT_IN_STATE, NOT_IN_STATE),
                                List.of(edited, unchanged, none), "each refused"),
                        () -> assertEquals(before, files(fixture.bareClone(), draftOf("p-drafted", key)),
                                "the draft written before, as it was"),
                        () -> assertNull(tip(fixture.bareClone(), draftOf("p-plain", key)),
                                "no draft for the caller without one"),
                        () -> assertNotEquals("draft", state(fixture.bareClone(), draftOf("p-drafted", key),
                                documentPath(key)), "no status of the call in a draft"),
                        () -> assertEquals(Optional.empty(), receipt.commitId(), "the receipt names no commit"),
                        () -> assertNull(tip(fixture.bareClone(), draftOf("p-editing", key)),
                                "none for the edits of a call that was refused before its save"),
                        () -> assertEquals(ObjectId.fromString(inReview), tip(remote.repository(), target),
                                "nothing saved"));
            }
        }

        @Test
        @DisplayName("GDR-FORMS-5: a transition lost to another one leaves a draft with the edits of the call, a draft"
                + " written before as it was, and none for a caller without one; no draft holds the new status")
        void lostCall(@Remote LocalRemote remote) {
            seedMain(remote);
            var key = document();
            var target = StoreReferences.target(key);
            var receipt = new SaveReceipt();
            try (var fixture = IntegrityFixtures.open(temp, remote, WORKFLOW)) {
                submitted(fixture, key);
                value(fixture.writer().draft(DRAFTED, key, List.of(summary(key, "Drafted before.\n")), "Autosave"));
                var before = files(fixture.bareClone(), draftOf("p-drafted", key));
                // before each call another writer moves the state on the remote, which the clone does not hold yet: the
                // call builds on the tip of the clone, loses its push and is refused against the new tip
                rival(remote, key, "rework", "draft", null);
                var edited = fixture.perform(EDITING, ATTESTATION, key, "rework",
                        List.of(summary(key, "Edited by the call.\n")));
                rival(remote, key, "submit", "review", null);
                var unchanged = perform(fixture, DRAFTED, key, "submit");
                var moved = rival(remote, key, "rework", "draft", null);
                var none = fixture.transitions().perform(PLAIN, ATTESTATION, key, "rework",
                        DocumentTransitions.Change.of(List.of(), "Rework"), receipt);

                var editing = files(fixture.bareClone(), draftOf("p-editing", key));
                var drafted = files(fixture.bareClone(), draftOf("p-drafted", key));
                assertAll(
                        () -> assertEquals(List.of(NOT_IN_STATE, NOT_IN_STATE, NOT_IN_STATE),
                                List.of(edited, unchanged, none), "each refused against the new tip"),
                        () -> assertEquals("Edited by the call.\n", editing.get(directory(key) + SUMMARY),
                                "the edits of the call stay in the draft of their author"),
                        () -> assertEquals(before.get(directory(key) + SUMMARY), drafted.get(directory(key) + SUMMARY),
                                "the content of the draft written before"),
                        () -> assertNull(tip(fixture.bareClone(), draftOf("p-plain", key)),
                                "no draft for the caller without one"),
                        () -> assertNotEquals("draft", state(fixture.bareClone(), draftOf("p-editing", key),
                                documentPath(key)), "no status of the call in the draft with its edits"),
                        () -> assertEquals(before.get(TestWorkflow.statusPath(documentPath(key))),
                                drafted.get(TestWorkflow.statusPath(documentPath(key))),
                                "nor in the draft written before, which holds of the status what it held"),
                        () -> assertEquals(Optional.empty(), receipt.commitId(), "the receipt names no commit"),
                        () -> assertEquals(Optional.of(key), receipt.key(), "the receipt names the key"),
                        () -> assertEquals(moved, tip(remote.repository(), target),
                                "the branch as the other writer left it"));
            }
        }
    }

    @Nested
    @DisplayName("no state in the file of the document, the status alone in the reserved directory")
    class StatusAlone {

        private void assertStatusAlone(Repository repository, String ref, DocumentKey key, FormSchema schema,
                String expected, String description) {
            assertAll(description,
                    () -> assertEquals(List.of(TestWorkflow.statusPath(documentPath(key))),
                            reserved(repository, ref, key), "the reserved directory holds the status alone"),
                    () -> assertEquals(expected, state(repository, ref, documentPath(key)), "the state of the status"),
                    () -> assertFalse(holdsState(repository, ref, key, schema),
                            "the file of the document holds no state"));
        }

        @Test
        @DisplayName("GDR-FORMS-3, GDR-FORMS-5: after a save and a finalize, on the branch, the version and main")
        void afterSaveAndFinalize(@Remote LocalRemote remote) {
            seedMain(remote);
            var key = document();
            var target = StoreReferences.target(key);
            var schema = DocumentTransitionsTest.schema();
            try (var fixture = IntegrityFixtures.open(temp, remote, WORKFLOW)) {
                submitted(fixture, key);
                var inReview = Map.copyOf(files(remote.repository(), target));

                performed(perform(fixture, REVIEWER, key, "approve"));

                assertAll(
                        () -> assertEquals(TestWorkflow.statusPath(documentPath(key)), inReview.keySet().stream()
                                        .filter(path -> path.startsWith(directory(key) + "gdr/")).findFirst().orElse(null),
                                "after the save: the status"),
                        () -> assertStatusAlone(remote.repository(), target, key, schema, "approved", "the branch"),
                        () -> assertStatusAlone(remote.repository(), StoreReferences.version(key, 1), key, schema,
                                "approved", "the version"),
                        () -> assertStatusAlone(remote.repository(), StoreReferences.MAIN, key, schema, "approved",
                                "main"));
            }
        }

        @Test
        @DisplayName("GDR-FORMS-5, GDR-FORMS-18: after the reopening save of a finalized document")
        void afterReopenOnSave(@Remote LocalRemote remote) {
            seedMain(remote);
            var key = document();
            var target = StoreReferences.target(key);
            try (var fixture = IntegrityFixtures.open(temp, remote, REOPENING)) {
                submitted(fixture, key);
                performed(perform(fixture, REVIEWER, key, "approve"));

                performed(fixture.perform(AUTHOR, ATTESTATION, key, DocumentUnits.REOPEN_ID,
                        List.of(summary(key, "Changed after the first version.\n"))));

                assertStatusAlone(remote.repository(), target, key, DocumentTransitionsTest.schema(), "draft",
                        "the reopened document");
            }
        }

        @Test
        @DisplayName("GDR-FORMS-5: an intermediate save writes a draft without a file of the reserved directory and"
                + " no branch")
        void afterIntermediateSave(@Remote LocalRemote remote) {
            seedMain(remote);
            var key = document();
            try (var fixture = IntegrityFixtures.open(temp, remote, WORKFLOW)) {

                performed(fixture.perform(AUTHOR, ATTESTATION, key, "edit", complete(key, "First")));

                var draft = draftOf("p-author", key);
                assertAll(
                        () -> assertNotNull(tip(fixture.bareClone(), draft), "the draft"),
                        () -> assertEquals(List.of(), reserved(fixture.bareClone(), draft, key),
                                "no file of the reserved directory in the draft"),
                        () -> assertFalse(holdsState(fixture.bareClone(), draft, key,
                                DocumentTransitionsTest.schema()), "no state in the file of the draft"),
                        () -> assertNull(tip(remote.repository(), StoreReferences.target(key)), "no branch"));
            }
        }

        @Test
        @DisplayName("GDR-FORMS-5: after the completion and the reopening of a stage")
        void afterStageOperations(@Remote LocalRemote remote) {
            var key = document();
            var target = StoreReferences.target(key);
            StageOperationsTest.seed(remote, key, Map.of("relevant", true), null, null);
            try (Fixture fixture = DocumentTransitionsTest.open(temp, remote, StageOperationsTest.definition(false),
                         new TestSigning(Integer.MAX_VALUE))) {
                value(fixture.writer().fetch());
                var change = DocumentTransitions.Change.of(List.of(), "Stage operation");

                performed(fixture.transitions().complete(AUTHOR, ATTESTATION, key, "triage", change));
                var completed = List.copyOf(reserved(remote.repository(), target, key));
                performed(fixture.transitions().reopen(AUTHOR, ATTESTATION, key, "triage", change));

                assertAll(
                        () -> assertEquals(List.of(TestWorkflow.statusPath(documentPath(key))), completed,
                                "after the completion: the status alone"),
                        () -> assertStatusAlone(remote.repository(), target, key, StageOperationsTest.schema(),
                                "draft", "after the reopening"));
            }
        }
    }
}
