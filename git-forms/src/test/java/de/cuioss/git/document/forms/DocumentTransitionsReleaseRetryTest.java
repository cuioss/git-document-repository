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
import static de.cuioss.git.document.forms.DocumentTransitionsTest.collection;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.commit;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.data;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.directory;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.document;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.files;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.numbered;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.perDocument;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.perDocumentDefinition;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.schema;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.seedMain;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.state;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.template;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.tip;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.value;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.forms.DocumentTransitionsTest.Fixture;
import de.cuioss.git.document.forms.DocumentTransitionsTest.TestSigning;
import de.cuioss.git.document.store.Author;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The resumption of a release transition whose save succeeded and whose release did not (GDR-FORMS-5), against a
 * {@code git-testing} local remote reached through {@link ScriptedOperations}: for each failure of the first release
 * that needs a scripted transport (the push of {@code main} unreachable, its lease lost on every attempt, its push
 * rejected, and an incomplete push of the tag) a retry through {@link DocumentTransitions} ends with the release on
 * {@code main} and its tag; a pinned release that only completes an earlier, incomplete release of an older state is
 * {@link FormsOutcome#SAVED_NOT_RELEASED}, and the retry then releases the saved state. Whether a release is complete is
 * decided by commit ancestry for a document, so a cycle back to data byte-identical to v1 whose release of v2 failed is
 * resumed, and against the highest release only for a numbered entry, whose byte-identical cycle still reads as
 * released; a state the release transition leads to but that was reached by a save from another state is not resumed;
 * a fetched tip whose file holds a state that cannot be read ends the retry with that failure passed on, while a
 * readable tip in another state is refused as before, nothing written either way;
 * a failed release of a new numbered entry reports the key of its allocated number, under which the retry
 * releases it (GDR-FORMS-9); a resumed release checks the data of its tip as a release does, so a tip whose split part
 * a save in {@code approved} left without a required field is refused with the findings of a release of such a tip and
 * nothing written, while a complete tip is released exactly. The refused signing and the pin refusal of a moved branch
 * are in
 * {@link DocumentTransitionsTest}.
 * <p>
 * The workflow, the states and the outcomes are the contract and kept as literals; ULIDs are generated.
 */
@EnableTestLogger(rootLevel = TestLogLevel.DEBUG)
@DisplayName("DocumentTransitions, the retry of a release (GDR-FORMS-5)")
class DocumentTransitionsReleaseRetryTest {

    /** The attempts of a save and a release in the configuration of the fixture. */
    private static final int ATTEMPTS = 3;

    private static final Author AUTHOR = Author.of("p-author");

    @TempDir
    Path temp;

    private Fixture open(LocalRemote remote, ScriptedOperations operations) {
        return DocumentTransitionsTest.open(temp, remote, perDocumentDefinition(Workflow.defaultWorkflow()),
                new TestSigning(Integer.MAX_VALUE), DocumentTransitionsTest.VERIFY_EVERY, operations);
    }

    private static DocumentTransitions.Result.Performed performed(DocumentTransitions.Result result) {
        return assertInstanceOf(DocumentTransitions.Result.Performed.class, result,
                () -> "performed: " + result.outcome() + " " + result.detail());
    }

    /** A document in review on the remote, with {@code main} seeded; returns its key. */
    private static DocumentKey inReview(LocalRemote remote) {
        var main = seedMain(remote);
        var key = document();
        commit(remote.repository(), StoreReferences.target(key),
                Map.of(directory(key) + DocumentLayout.DOCUMENT_FILE, data("First", "owner", "review")), main);
        return key;
    }

    static Stream<Arguments> failures() {
        return Stream.of(
                Arguments.of(ScriptedOperations.Call.PUSH_MAIN, GitOutcome.UNREACHABLE, 1,
                        new FormsResult.PassedOn(new StoreResult.PassedOn(GitOutcome.UNREACHABLE))),
                Arguments.of(ScriptedOperations.Call.PUSH_MAIN, GitOutcome.LEASE_REFUSED, ATTEMPTS,
                        new FormsResult.PassedOn(new StoreResult.PassedOn(GitOutcome.REJECTED))),
                Arguments.of(ScriptedOperations.Call.PUSH_MAIN, GitOutcome.REJECTED, 1,
                        new FormsResult.PassedOn(new StoreResult.PassedOn(GitOutcome.REJECTED))),
                Arguments.of(ScriptedOperations.Call.PUSH_TAG, GitOutcome.UNREACHABLE, 1,
                        new FormsResult.PassedOn(StoreOutcome.INCOMPLETE)));
    }

    @ParameterizedTest(name = "{0} {1} x{2}")
    @MethodSource("failures")
    @DisplayName("GDR-FORMS-5: a release that failed after its save is released by the retry, without a second save")
    void retryReleasesTheSavedState(ScriptedOperations.Call call, GitOutcome failure, int times,
            FormsResult.Outcome expected, @Remote LocalRemote remote) {
        var key = inReview(remote);
        var target = StoreReferences.target(key);
        var document = directory(key) + DocumentLayout.DOCUMENT_FILE;
        var operations = new ScriptedOperations().fail(call, failure, times);
        try (var fixture = open(remote, operations)) {
            value(fixture.writer().fetch());

            var first = fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of());
            var saved = tip(remote.repository(), target);
            var tagAfterFirst = tip(remote.repository(), StoreReferences.releaseTag(key, 1));
            var retried = performed(fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of()));

            var mainTip = Objects.requireNonNull(tip(remote.repository(), StoreReferences.MAIN));
            assertAll(
                    () -> assertEquals(times, operations.failed(call), "the scripted failures happened"),
                    () -> assertEquals(expected, first.outcome(), "the failure of the first release, passed on"),
                    () -> assertNull(tagAfterFirst, "no tag after the first release"),
                    () -> assertEquals(saved, tip(remote.repository(), target), "no second save"),
                    () -> assertEquals("approved", state(remote.repository(), StoreReferences.MAIN, document),
                            "the saved state is on main"),
                    () -> assertEquals(mainTip.name(), retried.commitId(), "the release commit is the tip of main"),
                    () -> assertEquals(mainTip, tip(remote.repository(), StoreReferences.releaseTag(key, 1)),
                            "the tag v1 points at it"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: a release that only completes an earlier one is SAVED_NOT_RELEASED, the retry releases")
    void savedNotReleased(@Remote LocalRemote remote) {
        var key = inReview(remote);
        var target = StoreReferences.target(key);
        var document = directory(key) + DocumentLayout.DOCUMENT_FILE;
        var operations = new ScriptedOperations().fail(ScriptedOperations.Call.PUSH_TAG, GitOutcome.UNREACHABLE, 1);
        try (var fixture = open(remote, operations)) {
            value(fixture.writer().fetch());
            var incomplete = fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of());
            var firstRelease = Objects.requireNonNull(tip(remote.repository(), StoreReferences.MAIN));
            performed(fixture.perform(AUTHOR, ATTESTATION, key, "revise",
                    List.of(new GitTreeEdit.Put(document, data("Second", "owner", null)))));
            performed(fixture.perform(AUTHOR, ATTESTATION, key, "submit", List.of()));

            var notReleased = fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of());
            var saved = tip(remote.repository(), target);
            var tagV1 = tip(remote.repository(), StoreReferences.releaseTag(key, 1));
            var retried = performed(fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of()));

            assertAll(
                    () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.INCOMPLETE), incomplete.outcome(),
                            "the first release lacks its tag"),
                    () -> assertEquals(new DocumentTransitions.Result.NotPerformed(FormsOutcome.SAVED_NOT_RELEASED,
                                    DocumentTransitions.SAVED_NOT_RELEASED_DETAIL), notReleased,
                            "the pinned release only completed the earlier one"),
                    () -> assertEquals(firstRelease, tagV1, "v1 holds the earlier state"),
                    () -> assertEquals(saved, tip(remote.repository(), target), "the retry writes no second save"),
                    () -> assertEquals(Objects.requireNonNull(tip(remote.repository(), StoreReferences.MAIN)).name(),
                            retried.commitId(), "the retry releases onto main"),
                    () -> assertEquals(ObjectId.fromString(retried.commitId()),
                            tip(remote.repository(), StoreReferences.releaseTag(key, 2)), "as v2"),
                    () -> assertEquals(files(remote.repository(), target).get(document),
                            files(remote.repository(), StoreReferences.MAIN).get(document),
                            "main holds the saved state"));
        }
    }

    static Stream<Arguments> cycles() {
        return Stream.of(
                Arguments.of(ScriptedOperations.Call.PUSH_MAIN, GitOutcome.REJECTED, false,
                        new FormsResult.PassedOn(new StoreResult.PassedOn(GitOutcome.REJECTED))),
                Arguments.of(ScriptedOperations.Call.PUSH_TAG, GitOutcome.UNREACHABLE, false,
                        new FormsResult.PassedOn(StoreOutcome.INCOMPLETE)),
                Arguments.of(ScriptedOperations.Call.PUSH_MAIN, GitOutcome.REJECTED, true,
                        new FormsResult.PassedOn(new StoreResult.PassedOn(GitOutcome.REJECTED))));
    }

    @ParameterizedTest(name = "{0} {1}, data changed: {2}")
    @MethodSource("cycles")
    @DisplayName("GDR-FORMS-5: a document cycled back to approved whose release of v2 failed is released by the retry")
    void cycleIsReleasedByTheRetry(ScriptedOperations.Call call, GitOutcome failure, boolean changed,
            FormsResult.Outcome expected, @Remote LocalRemote remote) {
        var key = inReview(remote);
        var target = StoreReferences.target(key);
        var document = directory(key) + DocumentLayout.DOCUMENT_FILE;
        var operations = new ScriptedOperations();
        try (var fixture = open(remote, operations)) {
            value(fixture.writer().fetch());
            performed(fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of()));
            var v1 = tip(remote.repository(), StoreReferences.releaseTag(key, 1));
            List<GitTreeEdit> edits = changed ? List.of(new GitTreeEdit.Put(document, data("Second", "owner", null)))
                    : List.of();
            performed(fixture.perform(AUTHOR, ATTESTATION, key, "revise", edits));
            performed(fixture.perform(AUTHOR, ATTESTATION, key, "submit", List.of()));
            operations.fail(call, failure, 1);

            var first = fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of());
            var saved = tip(remote.repository(), target);
            var retried = performed(fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of()));

            var savedFile = files(remote.repository(), target).get(document);
            assertAll(
                    () -> assertEquals(expected, first.outcome(), "the failure of the release of v2, passed on"),
                    () -> assertEquals(!changed,
                            Objects.equals(files(remote.repository(), StoreReferences.releaseTag(key, 1)).get(document),
                                    savedFile), "the saved file is byte-identical to v1 exactly without a change"),
                    () -> assertEquals(saved, tip(remote.repository(), target), "no second save"),
                    () -> assertEquals(2, Objects.requireNonNull(retried.release()).version(), "released as v2"),
                    () -> assertEquals(ObjectId.fromString(retried.commitId()),
                            tip(remote.repository(), StoreReferences.releaseTag(key, 2)), "the tag v2 points at it"),
                    () -> assertEquals(v1, tip(remote.repository(), StoreReferences.releaseTag(key, 1)),
                            "v1 is never moved"),
                    () -> assertEquals(savedFile, files(remote.repository(), StoreReferences.MAIN).get(document),
                            "main holds the saved state"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: a release transition whose release is complete stays TRANSITION_REFUSED")
    void completeReleaseIsRefused(@Remote LocalRemote remote) {
        var key = inReview(remote);
        try (var fixture = open(remote, new ScriptedOperations())) {
            value(fixture.writer().fetch());
            performed(fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of()));
            var main = tip(remote.repository(), StoreReferences.MAIN);

            var again = fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of());

            assertAll(
                    () -> assertEquals(new DocumentTransitions.Result.NotPerformed(FormsOutcome.TRANSITION_REFUSED,
                            DocumentTransitions.NOT_IN_CURRENT_STATE), again, "the release is complete"),
                    () -> assertEquals(main, tip(remote.repository(), StoreReferences.MAIN), "main unchanged"),
                    () -> assertNull(tip(remote.repository(), StoreReferences.releaseTag(key, 2)), "no v2"));
        }
    }

    static Stream<Arguments> fetchedTips() {
        var malformed = new FormsResult.PassedOn(StoreOutcome.MALFORMED);
        return Stream.of(
                Arguments.of("malformed YAML", "title: [unclosed\nstate: approved\n", malformed),
                Arguments.of("a state that is not a string", "title: First\nowner: owner\nstate: [approved]\n",
                        malformed),
                Arguments.of("a readable state other than approved",
                        "title: First\nowner: owner\nstate: draft\n", FormsOutcome.TRANSITION_REFUSED));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("fetchedTips")
    @DisplayName("GDR-FORMS-5: a resumed release whose fetched tip file cannot be read ends with that failure, a "
            + "readable tip in another state stays TRANSITION_REFUSED, nothing written")
    void fetchedTipStateDecidesTheResume(String name, String fetchedTip, FormsResult.Outcome expected,
            @Remote LocalRemote remote) {
        var key = inReview(remote);
        var target = StoreReferences.target(key);
        var document = directory(key) + DocumentLayout.DOCUMENT_FILE;
        var operations = new ScriptedOperations();
        try (var fixture = open(remote, operations)) {
            value(fixture.writer().fetch());
            operations.fail(ScriptedOperations.Call.PUSH_MAIN, GitOutcome.REJECTED, 1);
            var failed = fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of());
            var saved = Objects.requireNonNull(tip(remote.repository(), target));
            var fetched = commit(remote.repository(), target, Map.of(document, bytes(fetchedTip)), saved);
            var mainBefore = tip(remote.repository(), StoreReferences.MAIN);

            var resumed = fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of());

            assertAll(
                    () -> assertEquals(new FormsResult.PassedOn(new StoreResult.PassedOn(GitOutcome.REJECTED)),
                            failed.outcome(), "the first release failed after its save"),
                    () -> assertInstanceOf(DocumentTransitions.Result.NotPerformed.class, resumed,
                            "the transition is not performed"),
                    () -> assertEquals(expected, resumed.outcome(), "the outcome decided by the fetched tip"),
                    () -> assertEquals(fetched, tip(remote.repository(), target), "no commit on the branch"),
                    () -> assertEquals(mainBefore, tip(remote.repository(), StoreReferences.MAIN),
                            "nothing released onto main"),
                    () -> assertNull(tip(remote.repository(), StoreReferences.releaseTag(key, 1)), "no tag"));
        }
    }

    /** A workflow that reaches {@code approved} by a save from {@code draft} as well as by the release from review. */
    private static final String SAVE_TO_RELEASED_STATE = """
            states: [draft, review, approved]
            transitions:
              - { name: submit,   from: draft,  to: review,   mechanism: save }
              - { name: shortcut, from: draft,  to: approved, mechanism: save }
              - { name: approve,  from: review, to: approved, mechanism: release }
            """;

    @Test
    @DisplayName("GDR-FORMS-5: a state reached by a save is not resumed by the release to it, one entered from review is")
    void stateReachedBySaveIsNotResumed(@Remote LocalRemote remote) {
        var main = seedMain(remote);
        var bySave = document();
        var fromReview = document();
        commit(remote.repository(), StoreReferences.target(bySave),
                Map.of(directory(bySave) + DocumentLayout.DOCUMENT_FILE, data("First", "owner", "draft")), main);
        commit(remote.repository(), StoreReferences.target(fromReview),
                Map.of(directory(fromReview) + DocumentLayout.DOCUMENT_FILE, data("First", "owner", "review")), main);
        var operations = new ScriptedOperations();
        try (var fixture = DocumentTransitionsTest.open(temp, remote,
                     perDocumentDefinition(WorkflowTest.workflow(SAVE_TO_RELEASED_STATE)), new TestSigning(Integer.MAX_VALUE),
                     DocumentTransitionsTest.VERIFY_EVERY, operations)) {
            value(fixture.writer().fetch());
            performed(fixture.perform(AUTHOR, ATTESTATION, bySave, "shortcut", List.of()));
            var savedApproved = tip(remote.repository(), StoreReferences.target(bySave));
            var mainBefore = tip(remote.repository(), StoreReferences.MAIN);

            var refused = fixture.perform(AUTHOR, ATTESTATION, bySave, "approve", List.of());

            var mainAfterRefusal = tip(remote.repository(), StoreReferences.MAIN);
            operations.fail(ScriptedOperations.Call.PUSH_MAIN, GitOutcome.REJECTED, 1);
            var failed = fixture.perform(AUTHOR, ATTESTATION, fromReview, "approve", List.of());
            var resumed = performed(fixture.perform(AUTHOR, ATTESTATION, fromReview, "approve", List.of()));

            assertAll(
                    () -> assertEquals("approved", state(remote.repository(), StoreReferences.target(bySave),
                            directory(bySave) + DocumentLayout.DOCUMENT_FILE), "approved reached by the save"),
                    () -> assertEquals(new DocumentTransitions.Result.NotPerformed(FormsOutcome.TRANSITION_REFUSED,
                            DocumentTransitions.NOT_IN_CURRENT_STATE), refused, "the release is not resumed"),
                    () -> assertEquals(mainBefore, mainAfterRefusal, "nothing released onto main"),
                    () -> assertNull(tip(remote.repository(), StoreReferences.releaseTag(bySave, 1)), "no tag"),
                    () -> assertEquals(savedApproved, tip(remote.repository(), StoreReferences.target(bySave)),
                            "no second save"),
                    () -> assertEquals(new FormsResult.PassedOn(new StoreResult.PassedOn(GitOutcome.REJECTED)),
                            failed.outcome(), "the release from review failed after its save"),
                    () -> assertEquals(1, Objects.requireNonNull(resumed.release()).version(),
                            "a state entered from review is resumed and released as v1"),
                    () -> assertEquals(ObjectId.fromString(resumed.commitId()),
                            tip(remote.repository(), StoreReferences.releaseTag(fromReview, 1)), "the tag v1"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: a per-document release commit has the saved tip as its second parent and ancestor")
    void perDocumentReleaseTopology(@Remote LocalRemote remote) {
        var key = inReview(remote);
        try (var fixture = open(remote, new ScriptedOperations())) {
            value(fixture.writer().fetch());

            var released = performed(fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of()));

            var saved = Objects.requireNonNull(tip(remote.repository(), StoreReferences.target(key)));
            var release = ObjectId.fromString(released.commitId());
            assertAll(
                    () -> assertEquals(2, parents(remote.repository(), release).size(), "a merge commit"),
                    () -> assertEquals(saved, parents(remote.repository(), release).get(1), "the second parent"),
                    () -> assertTrue(new CloneReader(remote.repository()).contains(release.name(), saved.name()),
                            "the saved tip is in the history of the release"));
        }
    }

    /** A workflow with a save of {@code approved} to {@code approved}, which the default workflow does not have. */
    private static final String SAVE_IN_APPROVED = """
            states: [draft, review, approved]
            transitions:
              - { name: submit,  from: draft,    to: review,   mechanism: save }
              - { name: approve, from: review,   to: approved, mechanism: release }
              - { name: amend,   from: approved, to: approved, mechanism: save }
            """;

    /** The file of the split part {@code details} of a document, relative to its directory. */
    private static final String DETAILS = "details.yaml";

    /** The schema of the item with the split part {@code details}, whose field {@code risk} is required. */
    private static final String REQUIRED_IN_PART = """
            {"$schema": "https://json-schema.org/draft/2020-12/schema", "type": "object",
             "properties": {"title": {"type": "string"}, "owner": {"type": "string"}, "state": {"type": "string"},
                            "details": {"type": "object", "gdr-split": true,
                                        "properties": {"risk": {"type": "string"}, "note": {"type": "string"}},
                                        "required": ["risk"]}},
             "required": ["title", "owner"]}
            """;

    private Fixture openRequiredInPart(LocalRemote remote, ScriptedOperations operations) {
        var schema = Objects.requireNonNull(FormSchema.parse("schemas/item.schema.json", bytes(REQUIRED_IN_PART))
                .value());
        return DocumentTransitionsTest.open(temp, remote, new DocumentTransitions.Definition(perDocument(), schema,
                        WorkflowTest.workflow(SAVE_IN_APPROVED), template()), new TestSigning(Integer.MAX_VALUE),
                DocumentTransitionsTest.VERIFY_EVERY, operations);
    }

    /** A document in review on the remote, its split part {@code details} holding the content; returns its key. */
    private static DocumentKey inReviewWithDetails(LocalRemote remote, ObjectId main, String details) {
        var key = document();
        commit(remote.repository(), StoreReferences.target(key),
                Map.of(directory(key) + DocumentLayout.DOCUMENT_FILE, data("First", "owner", "review"),
                        directory(key) + DETAILS, bytes(details)), main);
        return key;
    }

    @Test
    @DisplayName("GDR-FORMS-5: a resumed release of a tip whose split part lost a required field is refused as a "
            + "release of that tip is, nothing written")
    void resumedReleaseChecksRequired(@Remote LocalRemote remote) {
        var main = seedMain(remote);
        var key = inReviewWithDetails(remote, main, "risk: high\nnote: first\n");
        var incomplete = inReviewWithDetails(remote, main, "note: first\n");
        var target = StoreReferences.target(key);
        var operations = new ScriptedOperations();
        try (var fixture = openRequiredInPart(remote, operations)) {
            value(fixture.writer().fetch());
            operations.fail(ScriptedOperations.Call.PUSH_MAIN, GitOutcome.REJECTED, 1);
            var failed = fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of());
            var documentAfterFailure = files(remote.repository(), target).get(directory(key)
                    + DocumentLayout.DOCUMENT_FILE);
            performed(fixture.perform(AUTHOR, ATTESTATION, key, "amend",
                    List.of(new GitTreeEdit.Put(directory(key) + DETAILS, bytes("note: second\n")))));
            var amended = tip(remote.repository(), target);
            var mainBefore = tip(remote.repository(), StoreReferences.MAIN);

            var resumed = fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of());

            var normal = fixture.perform(AUTHOR, ATTESTATION, incomplete, "approve", List.of());
            var refused = assertInstanceOf(DocumentTransitions.Result.Refused.class, resumed,
                    () -> "refused: " + resumed.outcome() + " " + resumed.detail());
            assertAll(
                    () -> assertEquals(new FormsResult.PassedOn(new StoreResult.PassedOn(GitOutcome.REJECTED)),
                            failed.outcome(), "the first release failed after its save"),
                    () -> assertEquals(documentAfterFailure, files(remote.repository(), target).get(directory(key)
                            + DocumentLayout.DOCUMENT_FILE), "the save in approved left document.yaml unchanged"),
                    () -> assertEquals(FormsOutcome.MANDATORY_FIELDS_MISSING, resumed.outcome(),
                            "the required field of the split part is missing"),
                    () -> assertEquals(new ValidationResult.MandatoryFieldsMissing(List.of("/details/risk")),
                            refused.findings(), "the pointer of the missing field"),
                    () -> assertEquals(normal, resumed, "the outcome and the findings of a release of such a tip"),
                    () -> assertEquals(amended, tip(remote.repository(), target), "no commit on the branch"),
                    () -> assertEquals(mainBefore, tip(remote.repository(), StoreReferences.MAIN),
                            "nothing released onto main"),
                    () -> assertNull(tip(remote.repository(), StoreReferences.releaseTag(key, 1)), "no tag"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: a resumed release of a complete tip after a save in approved releases exactly that tip")
    void resumedReleaseOfCompleteTipReleasesIt(@Remote LocalRemote remote) {
        var main = seedMain(remote);
        var key = inReviewWithDetails(remote, main, "risk: high\nnote: first\n");
        var target = StoreReferences.target(key);
        var details = directory(key) + DETAILS;
        var operations = new ScriptedOperations();
        try (var fixture = openRequiredInPart(remote, operations)) {
            value(fixture.writer().fetch());
            operations.fail(ScriptedOperations.Call.PUSH_MAIN, GitOutcome.REJECTED, 1);
            fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of());
            performed(fixture.perform(AUTHOR, ATTESTATION, key, "amend",
                    List.of(new GitTreeEdit.Put(details, bytes("risk: low\nnote: second\n")))));
            var amended = tip(remote.repository(), target);

            var resumed = performed(fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of()));

            var releaseCommit = ObjectId.fromString(resumed.commitId());
            assertAll(
                    () -> assertEquals(1, Objects.requireNonNull(resumed.release()).version(), "released as v1"),
                    () -> assertEquals(amended, tip(remote.repository(), target), "no second save"),
                    () -> assertEquals(amended, parents(remote.repository(), releaseCommit).get(1),
                            "the release commit has the saved tip as its second parent"),
                    () -> assertEquals("risk: low\nnote: second\n",
                            files(remote.repository(), StoreReferences.MAIN).get(details),
                            "main holds the split part of the saved tip"),
                    () -> assertEquals(releaseCommit, tip(remote.repository(), StoreReferences.releaseTag(key, 1)),
                            "the tag v1 points at the release"));
        }
    }

    /** A workflow of a numbered kind whose first transition is a release. */
    private static final String RELEASE_FIRST = """
            states: [draft, approved]
            transitions:
              - { name: approve, from: draft, to: approved, mechanism: release }
            """;

    @Test
    @DisplayName("GDR-FORMS-9: a failed release of a new entry reports its number, the retry releases it under that key")
    void failedReleaseOfNewEntryReportsItsNumber(@Remote LocalRemote remote) {
        seedMain(remote);
        var definition = new DocumentTransitions.Definition(numbered(), schema(), WorkflowTest.workflow(RELEASE_FIRST),
                null);
        var draft = RunningNumbers.newKey(numbered());
        var number = new DocumentKey(collection(numbered()), "R-001");
        var operations = new ScriptedOperations().fail(ScriptedOperations.Call.PUSH_MAIN, GitOutcome.REJECTED, 1);
        try (var fixture = DocumentTransitionsTest.open(temp, remote, definition, new TestSigning(Integer.MAX_VALUE),
                     DocumentTransitionsTest.VERIFY_EVERY, operations)) {
            value(fixture.writer().fetch());

            var first = assertInstanceOf(DocumentTransitions.Result.NotPerformed.class,
                    fixture.perform(AUTHOR, ATTESTATION, draft, "approve", List.of(new GitTreeEdit.Put(
                            COLLECTION + "/" + draft.id() + ".yaml", data("Entry", "owner", null)))));
            var retried = performed(fixture.perform(AUTHOR, ATTESTATION, number, "approve", List.of()));

            var onBranch = files(remote.repository(), StoreReferences.target(number));
            assertAll(
                    () -> assertEquals(new FormsResult.PassedOn(new StoreResult.PassedOn(GitOutcome.REJECTED)),
                            first.outcome(), "the failed release, passed on"),
                    () -> assertEquals(number, first.allocatedKey(), "the allocated key is reported"),
                    () -> assertEquals(number, retried.key(), "the retry releases the entry under its number"),
                    () -> assertEquals(1, Objects.requireNonNull(retried.release()).version(), "as v1"),
                    () -> assertEquals("1\n", onBranch.get(COLLECTION + "/" + DocumentLayout.COUNTER_FILE),
                            "the counter advanced once"),
                    () -> assertTrue(onBranch.containsKey(COLLECTION + "/R-001.yaml"), "the entry R-001"),
                    () -> assertFalse(onBranch.containsKey(COLLECTION + "/R-002.yaml"), "no second number"),
                    () -> assertFalse(onBranch.containsKey(COLLECTION + "/" + draft.id() + ".yaml"),
                            "no entry under the ULID"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: a numbered entry is compared with its highest release only")
    void numberedEntryComparedWithHighestRelease(@Remote LocalRemote remote) {
        seedMain(remote);
        var definition = new DocumentTransitions.Definition(numbered(), schema(), Workflow.defaultWorkflow(), null);
        var draft = RunningNumbers.newKey(numbered());
        var operations = new ScriptedOperations();
        try (var fixture = DocumentTransitionsTest.open(temp, remote, definition, new TestSigning(Integer.MAX_VALUE),
                     DocumentTransitionsTest.VERIFY_EVERY, operations)) {
            value(fixture.writer().fetch());
            var key = performed(fixture.perform(AUTHOR, ATTESTATION, draft, "submit", List.of(new GitTreeEdit.Put(
                    COLLECTION + "/" + draft.id() + ".yaml", data("Data A", "owner", null))))).key();
            var entry = COLLECTION + "/" + key.id() + ".yaml";
            var v1 = performed(fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of()));
            cycle(fixture, key, List.of(new GitTreeEdit.Put(entry, data("Data B", "owner", null))));
            performed(fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of()));
            cycle(fixture, key, List.of(new GitTreeEdit.Put(entry, data("Data A", "owner", null))));
            operations.fail(ScriptedOperations.Call.PUSH_MAIN, GitOutcome.REJECTED, 1);
            var failedV3 = fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of());

            var v3 = performed(fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of()));
            cycle(fixture, key, List.of());
            operations.fail(ScriptedOperations.Call.PUSH_MAIN, GitOutcome.REJECTED, 1);
            var failedV4 = fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of());
            var identicalToV3 = fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of());

            var rejected = new FormsResult.PassedOn(new StoreResult.PassedOn(GitOutcome.REJECTED));
            assertAll(
                    () -> assertEquals(rejected, failedV3.outcome(), "the release of v3 failed"),
                    () -> assertEquals(rejected, failedV4.outcome(), "the release of v4 failed"),
                    () -> assertEquals(1, parents(remote.repository(), ObjectId.fromString(v1.commitId())).size(),
                            "a numbered release commit has one parent"),
                    () -> assertEquals(3, Objects.requireNonNull(v3.release()).version(),
                            "data changed back to v1 is resumed and released as v3"),
                    () -> assertEquals(new DocumentTransitions.Result.NotPerformed(FormsOutcome.TRANSITION_REFUSED,
                                    DocumentTransitions.NOT_IN_CURRENT_STATE), identicalToV3,
                            "the limit: a cycle byte-identical to the highest version reads as released"),
                    () -> assertNull(tip(remote.repository(), StoreReferences.releaseTag(key, 4)), "no v4"));
        }
    }

    /** Performs {@code revise} with the edits and {@code submit}, each asserted performed. */
    private static void cycle(Fixture fixture, DocumentKey key, List<GitTreeEdit> edits) {
        performed(fixture.perform(AUTHOR, ATTESTATION, key, "revise", edits));
        performed(fixture.perform(AUTHOR, ATTESTATION, key, "submit", List.of()));
    }

    /** The parents of a commit, in order. */
    private static List<ObjectId> parents(Repository repository, ObjectId commit) {
        try (RevWalk walk = new RevWalk(repository)) {
            return Stream.of(walk.parseCommit(commit).getParents()).<ObjectId>map(RevCommit::copy).toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
