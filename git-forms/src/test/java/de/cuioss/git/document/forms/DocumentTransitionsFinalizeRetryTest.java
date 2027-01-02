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
import static de.cuioss.git.document.forms.DocumentTransitionsTest.stored;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.template;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.tip;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.value;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.stream.Stream;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.forms.DocumentTransitionsTest.Fixture;
import de.cuioss.git.document.forms.DocumentTransitionsTest.TestSigning;
import de.cuioss.git.document.store.Caller;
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
 * The resumption of a finalize transition whose save succeeded and whose finalize did not (GDR-FORMS-5), against a
 * {@code git-testing} local remote reached through {@link ScriptedOperations}: for each failure of the first finalize
 * that needs a scripted transport (the push of {@code main} unreachable, its lease lost on every attempt, its push
 * rejected, and an incomplete push of the Git tag storing the version) a retry through {@link DocumentTransitions} ends
 * with the version on {@code main}; a pinned finalize that completes an earlier, incomplete finalize of an older
 * state finalizes the saved state in the same call, so both versions exist; for a numbered entry
 * also when that earlier version has the same entry file but its {@code Source-Commit} does not hold the saved state,
 * while a completed version of the entry's own save after a save of another entry is performed. Whether a finalize is
 * complete is decided by commit ancestry for a document, so a cycle back to data byte-identical to v1 whose finalize of
 * v2 failed is resumed, and by the {@code Source-Commit} trailer of the highest version for a numbered entry, so its
 * byte-identical cycle whose finalize failed is resumed as well; a state the finalize transition leads to but that was
 * reached by a save from another state is not resumed; a fetched tip whose file holds a state that cannot be read ends
 * the retry with that failure passed on, while a readable tip in another state is refused as before, nothing written
 * either way; a failed finalize of a new numbered entry reports the key of its allocated number, under which the retry
 * finalizes it (GDR-FORMS-9); a resumed finalize checks the data of its tip as a finalize does, so a tip whose split
 * part a save in {@code approved} left without a required field is refused with the findings of a finalize of such a
 * tip and nothing written, while a complete tip is finalized exactly. The refused signing and the pin refusal of a
 * moved branch are in
 * {@link DocumentTransitionsTest}.
 * <p>
 * The workflow, the states and the outcomes are the contract and kept as literals; ULIDs are generated.
 */
@EnableTestLogger(rootLevel = TestLogLevel.DEBUG)
@DisplayName("DocumentTransitions, the retry of a finalize (GDR-FORMS-5)")
class DocumentTransitionsFinalizeRetryTest {

    /** The attempts of a save and a finalize in the configuration of the fixture. */
    private static final int ATTEMPTS = 3;

    private static final Caller AUTHOR = TestPersons.caller("p-author");

    @TempDir
    Path temp;

    private Fixture open(LocalRemote remote, ScriptedOperations operations) {
        return DocumentTransitionsTest.open(temp, remote, perDocumentDefinition(TestWorkflow.defaults()),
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
                stored(directory(key) + DocumentLayout.DOCUMENT_FILE, "First", "owner", "review"), main);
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
                Arguments.of(ScriptedOperations.Call.PUSH_VERSION, GitOutcome.UNREACHABLE, 1,
                        new FormsResult.PassedOn(StoreOutcome.INCOMPLETE)));
    }

    @ParameterizedTest(name = "{0} {1} x{2}")
    @MethodSource("failures")
    @DisplayName("GDR-FORMS-5: a finalize that failed after its save is finalized by the retry, without a second save")
    void retryFinalizesTheSavedState(ScriptedOperations.Call call, GitOutcome failure, int times,
            FormsResult.Outcome expected, @Remote LocalRemote remote) {
        var key = inReview(remote);
        var target = StoreReferences.target(key);
        var document = directory(key) + DocumentLayout.DOCUMENT_FILE;
        var operations = new ScriptedOperations().fail(call, failure, times);
        try (var fixture = open(remote, operations)) {
            value(fixture.writer().fetch());

            var first = fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of());
            var saved = tip(remote.repository(), target);
            var versionAfterFirst = tip(remote.repository(), StoreReferences.version(key, 1));
            var retried = performed(fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of()));

            var mainTip = Objects.requireNonNull(tip(remote.repository(), StoreReferences.MAIN));
            assertAll(
                    () -> assertEquals(times, operations.failed(call), "the scripted failures happened"),
                    () -> assertEquals(expected, first.outcome(), "the failure of the first finalize, passed on"),
                    () -> assertNull(versionAfterFirst, "no version after the first finalize"),
                    () -> assertEquals(saved, tip(remote.repository(), target), "no second save"),
                    () -> assertEquals("approved", state(remote.repository(), StoreReferences.MAIN, document),
                            "the saved state is on main"),
                    () -> assertEquals(mainTip.name(), retried.commitId(), "the version commit is the tip of main"),
                    () -> assertEquals(mainTip, tip(remote.repository(), StoreReferences.version(key, 1)),
                            "the version v1 points at it"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-22: the retry of a finalize whose draft holds a file of another document is refused, no"
            + " version written")
    void retryWithForeignDraft(@Remote LocalRemote remote) {
        var key = inReview(remote);
        var foreign = directory(document()) + DocumentLayout.DOCUMENT_FILE;
        var operations = new ScriptedOperations().fail(ScriptedOperations.Call.PUSH_MAIN, GitOutcome.UNREACHABLE, 1);
        try (var fixture = open(remote, operations)) {
            value(fixture.writer().fetch());
            fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of());
            value(fixture.writer().draft(AUTHOR, key,
                    List.of(new GitTreeEdit.Put(foreign, data("Other", "owner"))), "Autosave"));

            var refused = fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of());
            var version = tip(remote.repository(), StoreReferences.version(key, 1));
            value(fixture.writer().draft(AUTHOR, key, List.of(new GitTreeEdit.Delete(foreign)), "Put back"));
            var resumed = fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of());

            assertAll(
                    () -> assertEquals(IntegrityFixtures.refused(new FormsResult.PassedOn(StoreOutcome.MALFORMED),
                            "draft: a changed file outside the directory of the document"), refused, "refused"),
                    () -> assertNull(version, "no version written by the refused call"),
                    () -> assertInstanceOf(DocumentTransitions.Result.Performed.class, resumed,
                            "resumed once the file is put back"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: a finalize that completes an earlier one finalizes its own state in the same call")
    void earlierFinalizeIsCompletedFirst(@Remote LocalRemote remote) {
        var key = inReview(remote);
        var target = StoreReferences.target(key);
        var document = directory(key) + DocumentLayout.DOCUMENT_FILE;
        var operations = new ScriptedOperations().fail(ScriptedOperations.Call.PUSH_VERSION, GitOutcome.UNREACHABLE, 1);
        try (var fixture = open(remote, operations)) {
            value(fixture.writer().fetch());
            var incomplete = fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of());
            var firstVersion = Objects.requireNonNull(tip(remote.repository(), StoreReferences.MAIN));
            // approved offers no transition save: the content changes with the submit out of draft
            performed(fixture.perform(AUTHOR, ATTESTATION, key, "revise", List.of()));
            performed(fixture.perform(AUTHOR, ATTESTATION, key, "submit",
                    List.of(new GitTreeEdit.Put(document, data("Second", "owner")))));

            var finalized = performed(fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of()));
            var repeated = fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of());

            assertAll(
                    () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.INCOMPLETE), incomplete.outcome(),
                            "the first finalize lacks the Git tag of its version"),
                    () -> assertEquals(firstVersion, tip(remote.repository(), StoreReferences.version(key, 1)),
                            "v1 holds the earlier state"),
                    () -> assertEquals(Objects.requireNonNull(tip(remote.repository(), StoreReferences.MAIN)).name(),
                            finalized.commitId(), "the second finalize is on main"),
                    () -> assertEquals(FormsOutcome.TRANSITION_REFUSED, repeated.outcome(), "nothing is left to do"),
                    () -> assertEquals(ObjectId.fromString(finalized.commitId()),
                            tip(remote.repository(), StoreReferences.version(key, 2)), "as v2"),
                    () -> assertEquals(files(remote.repository(), target).get(document),
                            files(remote.repository(), StoreReferences.MAIN).get(document),
                            "main holds the saved state"));
        }
    }

    static Stream<Arguments> cycles() {
        return Stream.of(
                Arguments.of(ScriptedOperations.Call.PUSH_MAIN, GitOutcome.REJECTED, false,
                        new FormsResult.PassedOn(new StoreResult.PassedOn(GitOutcome.REJECTED))),
                Arguments.of(ScriptedOperations.Call.PUSH_VERSION, GitOutcome.UNREACHABLE, false,
                        new FormsResult.PassedOn(StoreOutcome.INCOMPLETE)),
                Arguments.of(ScriptedOperations.Call.PUSH_MAIN, GitOutcome.REJECTED, true,
                        new FormsResult.PassedOn(new StoreResult.PassedOn(GitOutcome.REJECTED))));
    }

    @ParameterizedTest(name = "{0} {1}, data changed: {2}")
    @MethodSource("cycles")
    @DisplayName("GDR-FORMS-5: a document cycled back to approved whose finalize of v2 failed is finalized by the retry")
    void cycleIsFinalizedByTheRetry(ScriptedOperations.Call call, GitOutcome failure, boolean changed,
            FormsResult.Outcome expected, @Remote LocalRemote remote) {
        var key = inReview(remote);
        var target = StoreReferences.target(key);
        var document = directory(key) + DocumentLayout.DOCUMENT_FILE;
        var operations = new ScriptedOperations();
        try (var fixture = open(remote, operations)) {
            value(fixture.writer().fetch());
            performed(fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of()));
            var v1 = tip(remote.repository(), StoreReferences.version(key, 1));
            List<GitTreeEdit> edits = changed ? List.of(new GitTreeEdit.Put(document, data("Second", "owner")))
                    : List.of();
            performed(fixture.perform(AUTHOR, ATTESTATION, key, "revise", List.of()));
            performed(fixture.perform(AUTHOR, ATTESTATION, key, "submit", edits));
            operations.fail(call, failure, 1);

            var first = fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of());
            var saved = tip(remote.repository(), target);
            var retried = performed(fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of()));

            var savedFile = files(remote.repository(), target).get(document);
            assertAll(
                    () -> assertEquals(expected, first.outcome(), "the failure of the finalize of v2, passed on"),
                    () -> assertEquals(!changed,
                            Objects.equals(files(remote.repository(), StoreReferences.version(key, 1)).get(document),
                                    savedFile), "the saved file is byte-identical to v1 exactly without a change"),
                    () -> assertEquals(saved, tip(remote.repository(), target), "no second save"),
                    () -> assertEquals(2, Objects.requireNonNull(retried.version()).number(), "finalized as v2"),
                    () -> assertEquals(ObjectId.fromString(retried.commitId()),
                            tip(remote.repository(), StoreReferences.version(key, 2)), "the version v2 points at it"),
                    () -> assertEquals(v1, tip(remote.repository(), StoreReferences.version(key, 1)),
                            "v1 is never moved"),
                    () -> assertEquals(savedFile, files(remote.repository(), StoreReferences.MAIN).get(document),
                            "main holds the saved state"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: a finalize transition whose finalize is complete stays TRANSITION_REFUSED")
    void completeFinalizeIsRefused(@Remote LocalRemote remote) {
        var key = inReview(remote);
        try (var fixture = open(remote, new ScriptedOperations())) {
            value(fixture.writer().fetch());
            performed(fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of()));
            var main = tip(remote.repository(), StoreReferences.MAIN);

            var again = fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of());

            assertAll(
                    () -> assertEquals(new DocumentTransitions.Result.NotPerformed(FormsOutcome.TRANSITION_REFUSED,
                            DocumentTransitions.NOT_IN_CURRENT_STATE), again, "the finalize is complete"),
                    () -> assertEquals(main, tip(remote.repository(), StoreReferences.MAIN), "main unchanged"),
                    () -> assertNull(tip(remote.repository(), StoreReferences.version(key, 2)), "no v2"));
        }
    }

    static Stream<Arguments> fetchedTips() {
        var malformed = new FormsResult.PassedOn(StoreOutcome.MALFORMED);
        var readable = "title: First\nowner: owner\n";
        return Stream.of(
                Arguments.of("malformed YAML", "title: [unclosed\n", TestWorkflow.status("approved"), malformed),
                Arguments.of("a state that is not a string", readable,
                        bytes("unit: default@1\nstate: [approved]\n"), malformed),
                Arguments.of("a readable state other than approved", readable, TestWorkflow.status("draft"),
                        FormsOutcome.TRANSITION_REFUSED));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("fetchedTips")
    @DisplayName("GDR-FORMS-5: a resumed finalize whose fetched tip file or status cannot be read ends with that"
            + " failure, a readable tip in another state stays TRANSITION_REFUSED, nothing written")
    void fetchedTipStateDecidesTheResume(String name, String fetchedTip, byte[] fetchedStatus,
            FormsResult.Outcome expected, @Remote LocalRemote remote) {
        var key = inReview(remote);
        var target = StoreReferences.target(key);
        var document = directory(key) + DocumentLayout.DOCUMENT_FILE;
        var operations = new ScriptedOperations();
        try (var fixture = open(remote, operations)) {
            value(fixture.writer().fetch());
            operations.fail(ScriptedOperations.Call.PUSH_MAIN, GitOutcome.REJECTED, 1);
            var failed = fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of());
            var saved = Objects.requireNonNull(tip(remote.repository(), target));
            var fetched = commit(remote.repository(), target, Map.of(document, bytes(fetchedTip),
                    TestWorkflow.statusPath(document), fetchedStatus), saved);
            var mainBefore = tip(remote.repository(), StoreReferences.MAIN);

            var resumed = fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of());

            assertAll(
                    () -> assertEquals(new FormsResult.PassedOn(new StoreResult.PassedOn(GitOutcome.REJECTED)),
                            failed.outcome(), "the first finalize failed after its save"),
                    () -> assertInstanceOf(DocumentTransitions.Result.NotPerformed.class, resumed,
                            "the transition is not performed"),
                    () -> assertEquals(expected, resumed.outcome(), "the outcome decided by the fetched tip"),
                    () -> assertEquals(fetched, tip(remote.repository(), target), "no commit on the branch"),
                    () -> assertEquals(mainBefore, tip(remote.repository(), StoreReferences.MAIN),
                            "nothing finalized onto main"),
                    () -> assertNull(tip(remote.repository(), StoreReferences.version(key, 1)), "no version"));
        }
    }

    /** A workflow that reaches {@code approved} by a save from {@code draft} as well as by the finalize from review. */
    private static final String SAVE_TO_FINALIZED_STATE = """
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
                link next shortcut [noop] ()
                    mechanism save
                    do doc.perform
                        performed -> approved

            state review
                link next save [noop] ()
                    mechanism save
                    do doc.perform
                        performed -> review
                link next approve [noop] ()
                    mechanism finalize
                    do doc.perform
                        performed -> approved

            state approved terminal done success
            """;

    @Test
    @DisplayName("GDR-FORMS-5: a state reached by a save is not resumed by the finalize to it, one entered from review is")
    void stateReachedBySaveIsNotResumed(@Remote LocalRemote remote) {
        var main = seedMain(remote);
        var bySave = document();
        var fromReview = document();
        commit(remote.repository(), StoreReferences.target(bySave),
                stored(directory(bySave) + DocumentLayout.DOCUMENT_FILE, "First", "owner", "draft"), main);
        commit(remote.repository(), StoreReferences.target(fromReview),
                stored(directory(fromReview) + DocumentLayout.DOCUMENT_FILE, "First", "owner", "review"), main);
        var operations = new ScriptedOperations();
        try (var fixture = DocumentTransitionsTest.open(temp, remote,
                     perDocumentDefinition(TestWorkflow.of(SAVE_TO_FINALIZED_STATE)), new TestSigning(Integer.MAX_VALUE),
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
                            DocumentTransitions.NOT_IN_CURRENT_STATE), refused, "the finalize is not resumed"),
                    () -> assertEquals(mainBefore, mainAfterRefusal, "nothing finalized onto main"),
                    () -> assertNull(tip(remote.repository(), StoreReferences.version(bySave, 1)), "no version"),
                    () -> assertEquals(savedApproved, tip(remote.repository(), StoreReferences.target(bySave)),
                            "no second save"),
                    () -> assertEquals(new FormsResult.PassedOn(new StoreResult.PassedOn(GitOutcome.REJECTED)),
                            failed.outcome(), "the finalize from review failed after its save"),
                    () -> assertEquals(1, Objects.requireNonNull(resumed.version()).number(),
                            "a state entered from review is resumed and finalized as v1"),
                    () -> assertEquals(ObjectId.fromString(resumed.commitId()),
                            tip(remote.repository(), StoreReferences.version(fromReview, 1)), "the version v1"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: a per-document version commit has the saved tip as its second parent and ancestor")
    void perDocumentVersionTopology(@Remote LocalRemote remote) {
        var key = inReview(remote);
        try (var fixture = open(remote, new ScriptedOperations())) {
            value(fixture.writer().fetch());

            var finalized = performed(fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of()));

            var saved = Objects.requireNonNull(tip(remote.repository(), StoreReferences.target(key)));
            var version = ObjectId.fromString(finalized.commitId());
            assertAll(
                    () -> assertEquals(2, parents(remote.repository(), version).size(), "a merge commit"),
                    () -> assertEquals(saved, parents(remote.repository(), version).get(1), "the second parent"),
                    () -> assertTrue(new CloneReader(remote.repository()).contains(version.name(), saved.name()),
                            "the saved tip is in the history of the version commit"));
        }
    }

    /** A workflow with a save of {@code approved} to {@code approved}, which the default workflow does not have. */
    private static final String SAVE_IN_APPROVED = """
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
                    do doc.perform
                        performed -> approved

            state approved
                link next save [noop] ()
                    mechanism save
                    do doc.perform
                        performed -> approved
                link next amend [noop] ()
                    mechanism save
                    do doc.perform
                        performed -> approved
            """;

    /** The file of the split part {@code details} of a document, relative to its directory. */
    private static final String DETAILS = "parts/details.yaml";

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
        return DocumentTransitionsTest.open(temp, remote, DocumentTransitionsTest.defined(perDocument(), schema,
                        TestWorkflow.of(SAVE_IN_APPROVED), template()), new TestSigning(Integer.MAX_VALUE),
                DocumentTransitionsTest.VERIFY_EVERY, operations);
    }

    /** A document in review on the remote, its split part {@code details} holding the content; returns its key. */
    private static DocumentKey inReviewWithDetails(LocalRemote remote, ObjectId main, String details) {
        var key = document();
        Map<String, byte[]> files = stored(directory(key) + DocumentLayout.DOCUMENT_FILE, "First", "owner", "review");
        files.put(directory(key) + DETAILS, bytes(details));
        commit(remote.repository(), StoreReferences.target(key), files, main);
        return key;
    }

    @Test
    @DisplayName("GDR-FORMS-5: a resumed finalize of a tip whose split part lost a required field is refused as a "
            + "finalize of that tip is, nothing written")
    void resumedFinalizeChecksRequired(@Remote LocalRemote remote) {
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
                            failed.outcome(), "the first finalize failed after its save"),
                    () -> assertEquals(documentAfterFailure, files(remote.repository(), target).get(directory(key)
                            + DocumentLayout.DOCUMENT_FILE), "the save in approved left document.yaml unchanged"),
                    () -> assertEquals(FormsOutcome.MANDATORY_FIELDS_MISSING, resumed.outcome(),
                            "the required field of the split part is missing"),
                    () -> assertEquals(new ValidationResult.MandatoryFieldsMissing(List.of("/details/risk")),
                            refused.findings(), "the pointer of the missing field"),
                    () -> assertEquals(normal, resumed, "the outcome and the findings of a finalize of such a tip"),
                    () -> assertEquals(amended, tip(remote.repository(), target), "no commit on the branch"),
                    () -> assertEquals(mainBefore, tip(remote.repository(), StoreReferences.MAIN),
                            "nothing finalized onto main"),
                    () -> assertNull(tip(remote.repository(), StoreReferences.version(key, 1)), "no version"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: a resumed finalize of a complete tip after a save in approved finalizes exactly that tip")
    void resumedFinalizeOfCompleteTipFinalizesIt(@Remote LocalRemote remote) {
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

            var versionCommit = ObjectId.fromString(resumed.commitId());
            assertAll(
                    () -> assertEquals(1, Objects.requireNonNull(resumed.version()).number(), "finalized as v1"),
                    () -> assertEquals(amended, tip(remote.repository(), target), "no second save"),
                    () -> assertEquals(amended, parents(remote.repository(), versionCommit).get(1),
                            "the version commit has the saved tip as its second parent"),
                    () -> assertEquals("risk: low\nnote: second\n",
                            files(remote.repository(), StoreReferences.MAIN).get(details),
                            "main holds the split part of the saved tip"),
                    () -> assertEquals(versionCommit, tip(remote.repository(), StoreReferences.version(key, 1)),
                            "the version v1 points at the version commit"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: a finalize completed after a later save of the content finalizes that content too")
    void completedVersionWithoutTheLaterSave(@Remote LocalRemote remote) {
        var main = seedMain(remote);
        var key = inReviewWithDetails(remote, main, "risk: high\nnote: first\n");
        var details = directory(key) + DETAILS;
        var operations = new ScriptedOperations().fail(ScriptedOperations.Call.PUSH_VERSION, GitOutcome.UNREACHABLE, 1);
        try (var fixture = openRequiredInPart(remote, operations)) {
            value(fixture.writer().fetch());
            var incomplete = fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of());
            performed(fixture.perform(AUTHOR, ATTESTATION, key, "amend",
                    List.of(new GitTreeEdit.Put(details, bytes("risk: low\nnote: second\n")))));

            var resumed = performed(fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of()));

            assertAll(
                    () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.INCOMPLETE), incomplete.outcome(),
                            "the first finalize lacks the Git tag of its version"),
                    () -> assertNotNull(tip(remote.repository(), StoreReferences.version(key, 1)), "completed as v1"),
                    () -> assertEquals(2, Objects.requireNonNull(resumed.version()).number(), "the later save as v2"),
                    () -> assertEquals("risk: low\nnote: second\n",
                            files(remote.repository(), StoreReferences.MAIN).get(details), "main holds it"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: a file of the document that main alone holds makes its version no unfinished one")
    void fileThatMainAloneHolds(@Remote LocalRemote remote) {
        var key = inReview(remote);
        var main = Objects.requireNonNull(tip(remote.repository(), StoreReferences.MAIN));
        var foreign = directory(key) + "extra.txt";
        Map<String, byte[]> held = new TreeMap<>();
        files(remote.repository(), StoreReferences.MAIN).forEach((path, text) -> held.put(path, bytes(text)));
        held.put(foreign, bytes("past the application"));
        commit(remote.repository(), StoreReferences.MAIN, held, main);
        try (var fixture = open(remote, new ScriptedOperations())) {
            value(fixture.writer().fetch());

            var approved = performed(fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of()));

            assertAll(
                    () -> assertEquals(1, Objects.requireNonNull(approved.version()).number(), "the version"),
                    () -> assertEquals("past the application",
                            files(remote.repository(), StoreReferences.MAIN).get(foreign), "main keeps the file"));
        }
    }

    /** A workflow of a numbered kind whose first transition is a finalize. */
    private static final String FINALIZE_FIRST = """
            start draft

            state draft
                link next save [noop] ()
                    mechanism save
                    do doc.perform
                        performed -> draft
                link next approve [noop] ()
                    mechanism finalize
                    do doc.perform
                        performed -> approved

            state approved terminal done success
            """;

    @Test
    @DisplayName("GDR-FORMS-9: a failed finalize of a new entry reports its number, the retry finalizes it under that key")
    void failedFinalizeOfNewEntryReportsItsNumber(@Remote LocalRemote remote) {
        seedMain(remote);
        var definition = DocumentTransitionsTest.defined(numbered(), schema(), TestWorkflow.of(FINALIZE_FIRST),
                null);
        var draft = RunningNumbers.newKey(numbered());
        var number = new DocumentKey(collection(numbered()), "R-001");
        var operations = new ScriptedOperations().fail(ScriptedOperations.Call.PUSH_MAIN, GitOutcome.REJECTED, 1);
        try (var fixture = DocumentTransitionsTest.open(temp, remote, definition, new TestSigning(Integer.MAX_VALUE),
                     DocumentTransitionsTest.VERIFY_EVERY, operations)) {
            value(fixture.writer().fetch());

            var first = assertInstanceOf(DocumentTransitions.Result.NotPerformed.class,
                    fixture.perform(AUTHOR, ATTESTATION, draft, "approve", List.of(new GitTreeEdit.Put(
                            COLLECTION + "/" + draft.id() + "/document.yaml", data("Entry", "owner")))));
            var retried = performed(fixture.perform(AUTHOR, ATTESTATION, number, "approve", List.of()));

            var onBranch = files(remote.repository(), StoreReferences.target(number));
            assertAll(
                    () -> assertEquals(new FormsResult.PassedOn(new StoreResult.PassedOn(GitOutcome.REJECTED)),
                            first.outcome(), "the failed finalize, passed on"),
                    () -> assertEquals(number, first.allocatedKey(), "the allocated key is reported"),
                    () -> assertEquals(number, retried.key(), "the retry finalizes the entry under its number"),
                    () -> assertEquals(1, Objects.requireNonNull(retried.version()).number(), "as v1"),
                    () -> assertEquals("1\n", onBranch.get(COLLECTION + "/" + DocumentLayout.COUNTER_FILE),
                            "the counter advanced once"),
                    () -> assertTrue(onBranch.containsKey(COLLECTION + "/R-001/document.yaml"), "the entry R-001"),
                    () -> assertFalse(onBranch.containsKey(COLLECTION + "/R-002/document.yaml"), "no second number"),
                    () -> assertFalse(onBranch.containsKey(COLLECTION + "/" + draft.id() + "/document.yaml"),
                            "no entry under the ULID"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: a numbered entry is resumed until its highest version holds the saved state")
    void numberedEntryComparedWithHighestVersion(@Remote LocalRemote remote) {
        seedMain(remote);
        var definition = DocumentTransitionsTest.defined(numbered(), schema(), TestWorkflow.defaults(), null);
        var draft = RunningNumbers.newKey(numbered());
        var operations = new ScriptedOperations();
        try (var fixture = DocumentTransitionsTest.open(temp, remote, definition, new TestSigning(Integer.MAX_VALUE),
                     DocumentTransitionsTest.VERIFY_EVERY, operations)) {
            value(fixture.writer().fetch());
            var key = performed(fixture.perform(AUTHOR, ATTESTATION, draft, "submit", List.of(new GitTreeEdit.Put(
                    COLLECTION + "/" + draft.id() + "/document.yaml", data("Data A", "owner"))))).key();
            var entry = COLLECTION + "/" + key.id() + "/document.yaml";
            var v1 = performed(fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of()));
            cycle(fixture, key, List.of(new GitTreeEdit.Put(entry, data("Data B", "owner"))));
            performed(fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of()));
            cycle(fixture, key, List.of(new GitTreeEdit.Put(entry, data("Data A", "owner"))));
            operations.fail(ScriptedOperations.Call.PUSH_MAIN, GitOutcome.REJECTED, 1);
            var failedV3 = fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of());

            var v3 = performed(fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of()));
            cycle(fixture, key, List.of());
            operations.fail(ScriptedOperations.Call.PUSH_MAIN, GitOutcome.REJECTED, 1);
            var failedV4 = fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of());
            var identicalToV3 = fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of());

            var rejected = new FormsResult.PassedOn(new StoreResult.PassedOn(GitOutcome.REJECTED));
            assertAll(
                    () -> assertEquals(rejected, failedV3.outcome(), "the finalize of v3 failed"),
                    () -> assertEquals(rejected, failedV4.outcome(), "the finalize of v4 failed"),
                    () -> assertEquals(1, parents(remote.repository(), ObjectId.fromString(v1.commitId())).size(),
                            "a numbered version commit has one parent"),
                    () -> assertEquals(3, Objects.requireNonNull(v3.version()).number(),
                            "data changed back to v1 is resumed and finalized as v3"),
                    () -> assertEquals(4, Objects.requireNonNull(performed(identicalToV3).version()).number(),
                            "a cycle byte-identical to v3 whose finalize failed is resumed and finalized as v4"),
                    () -> assertEquals(ObjectId.fromString(performed(identicalToV3).commitId()),
                            tip(remote.repository(), StoreReferences.version(key, 4)), "v4 is the resumed version"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: a save of another entry on the shared branch does not finalize an entry a second time")
    void otherEntrySaveDoesNotFinalizeAgain(@Remote LocalRemote remote) {
        seedMain(remote);
        var definition = DocumentTransitionsTest.defined(numbered(), schema(), TestWorkflow.defaults(), null);
        try (var fixture = DocumentTransitionsTest.open(temp, remote, definition, new TestSigning(Integer.MAX_VALUE),
                     DocumentTransitionsTest.VERIFY_EVERY, new ScriptedOperations())) {
            value(fixture.writer().fetch());
            var first = submittedEntry(fixture, "Data A");
            performed(fixture.perform(AUTHOR, ATTESTATION, first, "approve", List.of()));
            submittedEntry(fixture, "Data B");

            var repeated = fixture.perform(AUTHOR, ATTESTATION, first, "approve", List.of());

            assertAll(
                    () -> assertEquals(FormsOutcome.TRANSITION_REFUSED, repeated.outcome(), "v1 holds the entry"),
                    () -> assertNull(tip(remote.repository(), StoreReferences.version(first, 2)), "no second version"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: a numbered finalize that completes the version of an earlier save finalizes "
            + "the last save in the same call")
    void numberedCompletionOfEarlierSaveIsFinalizedToo(@Remote LocalRemote remote) {
        seedMain(remote);
        var definition = DocumentTransitionsTest.defined(numbered(), schema(), TestWorkflow.defaults(), null);
        var operations = new ScriptedOperations();
        try (var fixture = DocumentTransitionsTest.open(temp, remote, definition, new TestSigning(Integer.MAX_VALUE),
                     DocumentTransitionsTest.VERIFY_EVERY, operations)) {
            value(fixture.writer().fetch());
            var key = submittedEntry(fixture, "Data A");
            performed(fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of()));
            cycle(fixture, key, List.of());
            operations.fail(ScriptedOperations.Call.PUSH_VERSION, GitOutcome.UNREACHABLE, 1);
            var firstIncomplete = fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of());
            cycle(fixture, key, List.of());
            operations.fail(ScriptedOperations.Call.PUSH_VERSION, GitOutcome.UNREACHABLE, 1);
            var secondIncomplete = fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of());
            var lastSave = Objects.requireNonNull(tip(remote.repository(), StoreReferences.target(key)));

            var v3 = performed(fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of()));

            var incomplete = new FormsResult.PassedOn(StoreOutcome.INCOMPLETE);
            assertAll(
                    () -> assertEquals(incomplete, firstIncomplete.outcome(), "the first finalize lacks its Git tag"),
                    () -> assertEquals(incomplete, secondIncomplete.outcome(), "the second finalize lacks it as well"),
                    () -> assertNotNull(tip(remote.repository(), StoreReferences.version(key, 2)),
                            "v2 is the completed version of the earlier save"),
                    () -> assertEquals(3, Objects.requireNonNull(v3.version()).number(), "the last save is v3"),
                    () -> assertEquals(lastSave, tip(remote.repository(), StoreReferences.target(key)),
                            "no further save"),
                    () -> assertEquals(List.of(lastSave.name()), new CloneReader(remote.repository())
                            .trailerValues(v3.commitId(), TransitionContext.SOURCE_COMMIT),
                            "the Source-Commit of v3 is the last save"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: a numbered finalize that completes the version of its own save after a save of another "
            + "entry is performed")
    void numberedCompletionAfterOtherEntrySaveIsPerformed(@Remote LocalRemote remote) {
        seedMain(remote);
        var definition = DocumentTransitionsTest.defined(numbered(), schema(), TestWorkflow.defaults(), null);
        var operations = new ScriptedOperations();
        try (var fixture = DocumentTransitionsTest.open(temp, remote, definition, new TestSigning(Integer.MAX_VALUE),
                     DocumentTransitionsTest.VERIFY_EVERY, operations)) {
            value(fixture.writer().fetch());
            var key = submittedEntry(fixture, "Data A");
            operations.fail(ScriptedOperations.Call.PUSH_VERSION, GitOutcome.UNREACHABLE, 1);
            var incomplete = fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of());
            var versionCommit = tip(remote.repository(), StoreReferences.MAIN);
            submittedEntry(fixture, "Data B");

            var completed = performed(fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of()));

            assertAll(
                    () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.INCOMPLETE), incomplete.outcome(),
                            "the finalize lacks its Git tag"),
                    () -> assertEquals(1, Objects.requireNonNull(completed.version()).number(), "completed as v1"),
                    () -> assertEquals(versionCommit, ObjectId.fromString(completed.commitId()),
                            "the version commit of the save of the entry"),
                    () -> assertEquals(versionCommit, tip(remote.repository(), StoreReferences.version(key, 1)),
                            "the version v1 points at it"),
                    () -> assertNull(tip(remote.repository(), StoreReferences.version(key, 2)), "no second version"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: a version without Source-Commit holds a saved state only with the same bytes of the file")
    void versionWithoutSourceComparedByBytes(@Remote LocalRemote remote) {
        seedMain(remote);
        var definition = DocumentTransitionsTest.defined(numbered(), schema(), TestWorkflow.defaults(), null);
        var operations = new ScriptedOperations();
        try (var fixture = DocumentTransitionsTest.open(temp, remote, definition, new TestSigning(Integer.MAX_VALUE),
                     DocumentTransitionsTest.VERIFY_EVERY, operations)) {
            value(fixture.writer().fetch());
            // the save of each approve is published, its finalize is not
            var same = submittedEntry(fixture, "Data A");
            operations.fail(ScriptedOperations.Call.PUSH_MAIN, GitOutcome.REJECTED, 1);
            var firstUnfinished = fixture.perform(AUTHOR, ATTESTATION, same, "approve", List.of());
            var other = submittedEntry(fixture, "Data B");
            operations.fail(ScriptedOperations.Call.PUSH_MAIN, GitOutcome.REJECTED, 1);
            var secondUnfinished = fixture.perform(AUTHOR, ATTESTATION, other, "approve", List.of());
            var earlier = submittedEntry(fixture, "Data C");
            operations.fail(ScriptedOperations.Call.PUSH_MAIN, GitOutcome.REJECTED, 1);
            var thirdUnfinished = fixture.perform(AUTHOR, ATTESTATION, earlier, "approve", List.of());
            // the first version of each, written by hand as a commit without the trailer
            writtenVersion(remote, same, 1,
                    files(remote.repository(), StoreReferences.target(same)).get(entryPath(same)));
            writtenVersion(remote, other, 1, "title: other\n");
            // the same bytes in a version that is not the highest one
            writtenVersion(remote, earlier, 1,
                    files(remote.repository(), StoreReferences.target(earlier)).get(entryPath(earlier)));
            writtenVersion(remote, earlier, 2, "title: other\n");
            value(fixture.writer().fetch());

            var sameBytes = fixture.perform(AUTHOR, ATTESTATION, same, "approve", List.of());
            var otherBytes = performed(fixture.perform(AUTHOR, ATTESTATION, other, "approve", List.of()));
            var earlierBytes = performed(fixture.perform(AUTHOR, ATTESTATION, earlier, "approve", List.of()));

            assertAll(
                    () -> assertEquals(List.of(false, false, false), List.of(
                            firstUnfinished.outcome() == FormsOutcome.OK, secondUnfinished.outcome() == FormsOutcome.OK,
                            thirdUnfinished.outcome() == FormsOutcome.OK), "no finalize was completed"),
                    () -> assertEquals(3, Objects.requireNonNull(earlierBytes.version()).number(),
                            "an earlier version with the same bytes completes nothing: finalized as v3"),
                    () -> assertEquals(FormsOutcome.TRANSITION_REFUSED, sameBytes.outcome(), "v1 holds the file"),
                    () -> assertNull(tip(remote.repository(), StoreReferences.version(same, 2)), "no second version"),
                    () -> assertEquals(2, Objects.requireNonNull(otherBytes.version()).number(),
                            "v1 does not hold the file: finalized as v2"));
        }
    }

    private static String entryPath(DocumentKey key) {
        return COLLECTION + "/" + key.id() + "/document.yaml";
    }

    /** Writes a version of an entry as a commit of {@code main} that holds the content and no trailer. */
    private static void writtenVersion(LocalRemote remote, DocumentKey key, int number, String content) {
        Map<String, byte[]> held = new TreeMap<>();
        files(remote.repository(), StoreReferences.MAIN).forEach((path, text) -> held.put(path, bytes(text)));
        held.put(entryPath(key), bytes(content));
        DocumentTransitionsTest.versionOnMain(remote.repository(), key, number, "", held);
    }

    /** A new entry of the numbered kind, saved by {@code submit}. */
    private static DocumentKey submittedEntry(Fixture fixture, String title) {
        var draft = RunningNumbers.newKey(numbered());
        return performed(fixture.perform(AUTHOR, ATTESTATION, draft, "submit", List.of(new GitTreeEdit.Put(
                COLLECTION + "/" + draft.id() + "/document.yaml", data(title, "owner"))))).key();
    }

    /** Performs {@code revise} and {@code submit} with the edits, each asserted performed. */
    private static void cycle(Fixture fixture, DocumentKey key, List<GitTreeEdit> edits) {
        performed(fixture.perform(AUTHOR, ATTESTATION, key, "revise", List.of()));
        performed(fixture.perform(AUTHOR, ATTESTATION, key, "submit", edits));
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
