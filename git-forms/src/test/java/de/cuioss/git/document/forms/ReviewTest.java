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
import static de.cuioss.git.document.forms.DocumentTransitionsTest.perDocumentDefinition;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.seedMain;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.tip;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.value;
import static de.cuioss.git.document.forms.IntegrityFixtures.AUTHOR;
import static de.cuioss.git.document.forms.IntegrityFixtures.REVIEWED;
import static de.cuioss.git.document.forms.IntegrityFixtures.REVIEWER;
import static de.cuioss.git.document.forms.IntegrityFixtures.THIRD;
import static de.cuioss.git.document.forms.IntegrityFixtures.perform;
import static de.cuioss.git.document.forms.IntegrityFixtures.performed;
import static de.cuioss.git.document.forms.IntegrityFixtures.refused;
import static de.cuioss.git.document.forms.IntegrityFixtures.savedSummary;
import static de.cuioss.git.document.forms.IntegrityFixtures.submitted;
import static de.cuioss.git.document.forms.IntegrityFixtures.summary;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicInteger;


import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.forms.DocumentTransitions.Change;
import de.cuioss.git.document.forms.DocumentTransitions.Result;
import de.cuioss.git.document.forms.DocumentTransitionsTest.Fixture;
import de.cuioss.git.document.forms.DocumentTransitionsTest.TestSigning;
import de.cuioss.git.document.forms.PossibleTransitions.Reason;
import de.cuioss.git.document.forms.ReviewRecord.Verdict;
import de.cuioss.git.document.store.Caller;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.StoreIndex;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.store.Ulid;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.TestLoggerFactory;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import org.eclipse.jgit.lib.ObjectId;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The review the library ships (GDR-FORMS-20) against a {@code git-testing} local remote: a finalize takes the
 * approvals a workflow asks, each given on the revision that is finalized by a person who saved none of it.
 * <p>
 * The outcomes and their details are the contract and kept as literals; ULIDs are generated.
 */
@EnableGeneratorController
@EnableTestLogger(rootLevel = TestLogLevel.DEBUG)
@DisplayName("DocumentTransitions, the review (GDR-FORMS-20)")
class ReviewTest {

    private static final Caller FOURTH = TestPersons.caller("p-fourth");

    private static final Result SAVED_CONTENT = refused(FormsOutcome.SAME_PERSON,
            "review: the performer saved content since the last version");

    private static final Result VERDICT_GIVEN = refused(FormsOutcome.VERDICT_GIVEN,
            "review: the performer has given a verdict on this revision");

    private static final Result APPROVALS_MISSING = refused(FormsOutcome.APPROVALS_MISSING,
            "review: approvals of this revision are missing");

    private static final Result CHANGES_REQUESTED = refused(FormsOutcome.CHANGES_REQUESTED,
            "review: changes of this revision are requested");

    @TempDir
    Path temp;

    private Fixture open(LocalRemote remote, int approvals) {
        return IntegrityFixtures.open(temp, remote,
                REVIEWED.replace("approvals = 2", "approvals = " + approvals));
    }

    private static String revision(Fixture fixture, DocumentKey key) {
        return Objects.requireNonNull(fixture.transitions().revision(key).value(), "a revision").revision();
    }

    private static Change on(String revision) {
        return Change.of(List.of(), "Review").ofRevision(revision);
    }

    /** A verdict, or a finalize, on the revision the tip holds. */
    private static Result act(Fixture fixture, Caller caller, DocumentKey key, String act) {
        return perform(fixture, caller, key, act, on(revision(fixture, key)));
    }

    private static @Nullable Integer version(Result result) {
        return Objects.requireNonNull(performed(result).version(), "a version").number();
    }

    private static List<ReviewRecord> reviews(Fixture fixture, DocumentKey key) {
        return Objects.requireNonNull(fixture.transitions().reviews(key).value(), "the records");
    }

    private static Map<String, @Nullable Reason> reasons(Fixture fixture, Caller caller, DocumentKey key) {
        Map<String, @Nullable Reason> reasons = new LinkedHashMap<>();
        Objects.requireNonNull(fixture.transitions().possible(caller, key).value()).transitions()
                .forEach(entry -> reasons.put(entry.id(), entry.reason()));
        return reasons;
    }

    @Test
    @DisplayName("GDR-FORMS-20: two approvals of one revision by persons who did not save allow the finalize")
    void twoApprovalsAllowTheFinalize(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        try (var fixture = open(remote, 2)) {
            submitted(fixture, key);
            var none = act(fixture, AUTHOR, key, "finalize");
            performed(act(fixture, REVIEWER, key, "approve"));
            var one = act(fixture, AUTHOR, key, "finalize");
            performed(act(fixture, THIRD, key, "approve"));
            var revision = revision(fixture, key);

            var finalized = act(fixture, AUTHOR, key, "finalize");

            assertAll(
                    () -> assertEquals(APPROVALS_MISSING, none, "without an approval"),
                    () -> assertEquals(APPROVALS_MISSING, one, "with one"),
                    () -> assertEquals(1, version(finalized), "with two"),
                    () -> assertEquals(revision, revision(fixture, key), "a verdict changes no revision"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-20: who approved may finalize")
    void approverFinalizes(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        try (var fixture = open(remote, 1)) {
            submitted(fixture, key);
            performed(act(fixture, REVIEWER, key, "approve"));

            assertEquals(1, version(act(fixture, REVIEWER, key, "finalize")), "performed");
        }
    }

    @Test
    @DisplayName("GDR-FORMS-20: who saved gives no verdict, and nobody gives two on one revision: nothing is written")
    void verdictsRefused(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        var target = StoreReferences.target(key);
        try (var fixture = open(remote, 2)) {
            submitted(fixture, key);
            performed(act(fixture, REVIEWER, key, "approve"));
            var before = tip(remote.repository(), target);

            var byEditor = act(fixture, AUTHOR, key, "approve");
            var changesByEditor = act(fixture, AUTHOR, key, "changes");
            var second = act(fixture, REVIEWER, key, "approve");
            var otherVerdict = act(fixture, REVIEWER, key, "changes");

            assertAll(
                    () -> assertEquals(SAVED_CONTENT, byEditor, "an approval of an editor"),
                    () -> assertEquals(SAVED_CONTENT, changesByEditor, "a request of an editor"),
                    () -> assertEquals(VERDICT_GIVEN, second, "a second approval"),
                    () -> assertEquals(VERDICT_GIVEN, otherVerdict, "another verdict"),
                    () -> assertEquals(before, tip(remote.repository(), target), "nothing written"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-20: a request for changes blocks the finalize until the content changes")
    void changesRequested(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        try (var fixture = open(remote, 1)) {
            submitted(fixture, key);
            performed(act(fixture, REVIEWER, key, "approve"));
            performed(act(fixture, THIRD, key, "changes"));
            var blocked = act(fixture, AUTHOR, key, "finalize");
            performed(fixture.perform(AUTHOR, ATTESTATION, key, "save", List.of(summary(key, "Changed.\n"))));
            performed(act(fixture, THIRD, key, "approve"));

            var finalized = act(fixture, AUTHOR, key, "finalize");

            assertAll(
                    () -> assertEquals(CHANGES_REQUESTED, blocked, "an open request"),
                    () -> assertEquals(1, version(finalized), "the person who asked approves the changed content"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-20: without approvals asked the finalize is performed, and a request still blocks it")
    void noApprovalsAsked(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        var other = document();
        try (var fixture = open(remote, 0)) {
            submitted(fixture, key);
            submitted(fixture, other);
            performed(act(fixture, REVIEWER, other, "changes"));

            var unnamed = perform(fixture, AUTHOR, key, "finalize");
            var requested = perform(fixture, AUTHOR, other, "finalize");

            assertAll(
                    () -> assertEquals(1, version(unnamed), "one person, and no revision is to name"),
                    () -> assertEquals(CHANGES_REQUESTED, requested, "an open request"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-20: a save after an approval voids it, and so do a renamed file and a changed mode")
    void approvalOfAnEarlierRevision(@Remote LocalRemote remote) {
        seedMain(remote);
        var saved = document();
        var renamed = document();
        var mode = document();
        try (var fixture = open(remote, 1)) {
            for (DocumentKey key : List.of(saved, renamed, mode)) {
                submitted(fixture, key);
                performed(act(fixture, REVIEWER, key, "approve"));
            }
            var approved = revision(fixture, saved);
            var fragment = bytes(savedSummary(remote, renamed));
            var ofMode = bytes(savedSummary(remote, mode));
            performed(fixture.perform(AUTHOR, ATTESTATION, saved, "save", List.of(summary(saved, "Changed.\n"))));
            performed(fixture.perform(AUTHOR, ATTESTATION, renamed, "save", List.of(
                    new GitTreeEdit.Delete(directory(renamed) + "narrative/summary.adoc"),
                    new GitTreeEdit.Put(directory(renamed) + "narrative/renamed.adoc", fragment))));
            performed(fixture.perform(AUTHOR, ATTESTATION, mode, "save", List.of(new GitTreeEdit.Put(
                    directory(mode) + "narrative/summary.adoc", ofMode, GitTreeEdit.Mode.EXECUTABLE_FILE))));

            var named = perform(fixture, AUTHOR, saved, "finalize", on(approved));

            assertAll(
                    () -> assertEquals(FormsOutcome.CHANGED_SINCE_REVIEW, named.outcome(),
                            "a finalize of the approved revision"),
                    () -> assertEquals(APPROVALS_MISSING, act(fixture, AUTHOR, saved, "finalize"), "changed bytes"),
                    () -> assertEquals(APPROVALS_MISSING, act(fixture, AUTHOR, renamed, "finalize"), "a renamed file"),
                    () -> assertEquals(APPROVALS_MISSING, act(fixture, AUTHOR, mode, "finalize"), "a changed mode"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-20: who approved and then saves is an editor, also when a later save restores the content")
    void approverBecomesEditor(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        try (var fixture = open(remote, 1)) {
            submitted(fixture, key);
            performed(act(fixture, REVIEWER, key, "approve"));
            var approved = revision(fixture, key);
            var summary = savedSummary(remote, key);
            performed(fixture.perform(REVIEWER, ATTESTATION, key, "save", List.of(summary(key, "Changed.\n"))));
            performed(fixture.perform(THIRD, ATTESTATION, key, "save", List.of(summary(key, summary))));

            var finalized = act(fixture, AUTHOR, key, "finalize");
            var again = act(fixture, REVIEWER, key, "approve");
            performed(act(fixture, FOURTH, key, "approve"));

            assertAll(
                    () -> assertEquals(approved, revision(fixture, key), "the content is restored"),
                    () -> assertEquals(APPROVALS_MISSING, finalized, "the approval no longer counts"),
                    () -> assertEquals(SAVED_CONTENT, again, "and none is given again"),
                    () -> assertEquals(1, version(act(fixture, AUTHOR, key, "finalize")), "another person's does"));
        }
    }

    /**
     * Two writers over clones of their own: an action of the rival lands between the fetch and the push of the first
     * attempt of the other one, so that push is lost.
     */
    private final class Race implements AutoCloseable {

        private final ScriptedOperations operations = new ScriptedOperations();
        private final Fixture rival;
        private final Fixture loser;
        private int fetchesBeforeThePush = -1;

        Race(LocalRemote remote, int approvals) throws IOException {
            String workflow = REVIEWED.replace("approvals = 2", "approvals = " + approvals);
            rival = IntegrityFixtures.open(Files.createDirectory(temp.resolve("rival")), remote, workflow);
            loser = DocumentTransitionsTest.open(Files.createDirectory(temp.resolve("loser")), remote,
                    perDocumentDefinition(IntegrityFixtures.workflow(workflow)), new TestSigning(Integer.MAX_VALUE),
                    DocumentTransitionsTest.VERIFY_EVERY, operations);
        }

        /** Runs an action of the rival right before the next push of the branch of a document by the other writer. */
        void beforePush(DocumentKey key, Runnable action) {
            operations.beforePush(StoreReferences.target(key), () -> {
                fetchesBeforeThePush = operations.fetches();
                action.run();
            });
        }

        /** The attempts of the save: the one whose push the rival overtook, and every fetch for a further one. */
        int attempts() {
            assertTrue(fetchesBeforeThePush >= 0, "the first attempt reached its push");
            return 1 + operations.fetches() - fetchesBeforeThePush;
        }

        int pushes(DocumentKey key) {
            return operations.pushes(StoreReferences.target(key));
        }

        @Override
        public void close() {
            rival.close();
            loser.close();
        }
    }

    @Test
    @DisplayName("GDR-FORMS-20: two approvals at the same time both count: the one whose push is lost is applied again")
    void simultaneousApprovals(@Remote LocalRemote remote) throws Exception {
        seedMain(remote);
        var key = document();
        try (var race = new Race(remote, 2)) {
            submitted(race.rival, key);
            value(race.loser.writer().fetch());
            var revision = revision(race.loser, key);
            race.beforePush(key, () -> performed(perform(race.rival, REVIEWER, key, "approve", on(revision))));

            var later = perform(race.loser, THIRD, key, "approve", on(revision));
            var attempts = race.attempts();

            assertAll(
                    () -> performed(later),
                    () -> assertEquals(2, race.pushes(key), "the first push is lost, the second is taken"),
                    () -> assertEquals(2, attempts, "two attempts of the save"),
                    () -> assertEquals(List.of("p-reviewer", "p-third"),
                            reviews(race.loser, key).stream().map(ReviewRecord::by).sorted().toList(), "both recorded"),
                    () -> assertEquals(1, version(act(race.loser, AUTHOR, key, "finalize")), "both counted"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-20: a request for changes that lands before the push of a finalize refuses it: no version")
    void requestBeforeThePushOfAFinalize(@Remote LocalRemote remote) throws Exception {
        seedMain(remote);
        var key = document();
        var target = StoreReferences.target(key);
        var main = tip(remote.repository(), StoreReferences.MAIN);
        try (var race = new Race(remote, 1)) {
            submitted(race.rival, key);
            performed(act(race.rival, REVIEWER, key, "approve"));
            value(race.loser.writer().fetch());
            var revision = revision(race.loser, key);
            race.beforePush(key, () -> performed(perform(race.rival, THIRD, key, "changes", on(revision))));

            var finalized = perform(race.loser, AUTHOR, key, "finalize", on(revision));
            var attempts = race.attempts();

            assertAll(
                    () -> assertEquals(CHANGES_REQUESTED, finalized, "the second attempt reads the request"),
                    () -> assertEquals(1, race.pushes(key), "the first push is lost, and no other one is made"),
                    () -> assertEquals(2, attempts, "two attempts of the save"),
                    () -> assertEquals(tip(race.rival.bareClone(), target), tip(remote.repository(), target),
                            "the branch stays at the request"),
                    () -> assertEquals(main, tip(remote.repository(), StoreReferences.MAIN), "main unchanged"),
                    () -> assertNull(tip(remote.repository(), StoreReferences.version(key, 1)), "no version"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-20: a save that lands before the push of an approval refuses it: given on another revision")
    void saveBeforeThePushOfAnApproval(@Remote LocalRemote remote) throws Exception {
        seedMain(remote);
        var key = document();
        try (var race = new Race(remote, 1)) {
            submitted(race.rival, key);
            value(race.loser.writer().fetch());
            var revision = revision(race.loser, key);
            race.beforePush(key, () -> performed(race.rival.perform(THIRD, ATTESTATION, key, "save",
                    List.of(summary(key, "Meanwhile.\n")))));

            var approval = perform(race.loser, REVIEWER, key, "approve", on(revision));
            var attempts = race.attempts();

            assertAll(
                    () -> assertEquals(refused(FormsOutcome.CHANGED_SINCE_REVIEW,
                            "review: the document is not at the reviewed revision"), approval, "the second attempt"),
                    () -> assertEquals(1, race.pushes(key), "the first push is lost, and no other one is made"),
                    () -> assertEquals(2, attempts, "two attempts of the save"),
                    () -> assertEquals(List.of(), reviews(race.rival, key), "no record"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-20: a verdict names a revision and saves no content; another revision is refused during"
            + " the call")
    void verdictOfARevision(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        var racing = TestPersons.caller("p-racing-verdict");
        try (var fixture = open(remote, 1)) {
            submitted(fixture, key);
            var revision = revision(fixture, key);
            var unnamed = perform(fixture, REVIEWER, key, "approve");
            var withContent = perform(fixture, THIRD, key, "approve",
                    Change.of(List.of(summary(key, "Own.\n")), "Review").ofRevision(revision));
            TestPersons.beforeLookup(racing, 1, () -> performed(
                    fixture.perform(AUTHOR, ATTESTATION, key, "save", List.of(summary(key, "Meanwhile.\n")))));
            var overtaken = perform(fixture, racing, key, "approve", on(revision));

            assertAll(
                    () -> assertEquals(refused(new FormsResult.PassedOn(StoreOutcome.MALFORMED),
                            "review: a verdict names the revision it is given on"), unnamed, "no revision named"),
                    () -> assertEquals(refused(FormsOutcome.CHANGED_SINCE_REVIEW,
                            "review: the call saves content of its own"), withContent, "content of its own"),
                    () -> assertEquals(FormsOutcome.CHANGED_SINCE_REVIEW, overtaken.outcome(),
                            "a save that lands during the call"),
                    () -> assertEquals(List.of(), reviews(fixture, key), "no record"));
        } finally {
            TestPersons.forget(racing);
        }
    }

    @Test
    @DisplayName("GDR-FORMS-20: the records say who, when, what, on which revision; the note stays in its file")
    void recordsOfADocument(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        var note = "Paragraph two: names \"somebody\"\nand a second line";
        try (var fixture = open(remote, 2)) {
            submitted(fixture, key);
            var revision = revision(fixture, key);
            performed(perform(fixture, REVIEWER, key, "approve", on(revision)));
            var commit = performed(perform(fixture, THIRD, key, "changes", on(revision).withNote(note))).commitId();
            var notAVerdict = perform(fixture, AUTHOR, key, "withdraw", Change.of(List.of(), "Back").withNote(note));

            List<ReviewRecord> records = reviews(fixture, key);

            assertAll(
                    () -> assertEquals(List.of("p-reviewer", "p-third"),
                            records.stream().map(ReviewRecord::by).toList(), "who, in the order given"),
                    () -> assertEquals(List.of(Verdict.APPROVAL, Verdict.CHANGES),
                            records.stream().map(ReviewRecord::verdict).toList(), "the verdicts"),
                    () -> assertEquals(List.of(revision, revision),
                            records.stream().map(ReviewRecord::revision).toList(), "the revision"),
                    () -> assertNull(records.getFirst().note(), "no note"),
                    () -> assertEquals(note, records.getLast().note(), "the note as written"),
                    () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.MALFORMED), notAVerdict.outcome(),
                            "a note of another act"),
                    () -> assertFalse(String.join("\n", IntegrityFixtures.trailers(remote.repository(),
                            ObjectId.fromString(commit))).contains("somebody"), "no trailer"),
                    () -> assertTrue(List.copyOf(TestLoggerFactory.getTestHandler().getRecords()).stream()
                                    .noneMatch(logged -> String.valueOf(logged.getMessage()).contains("somebody")),
                            "no log line"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-20: the offer says why an act of the review is not granted")
    void offerSaysWhy(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        try (var fixture = open(remote, 1)) {
            submitted(fixture, key);
            var toAuthor = reasons(fixture, AUTHOR, key);
            performed(act(fixture, REVIEWER, key, "changes"));
            var toReviewer = reasons(fixture, REVIEWER, key);
            var byAuthor = act(fixture, AUTHOR, key, "approve");
            var byReviewer = act(fixture, REVIEWER, key, "approve");
            var finalized = act(fixture, REVIEWER, key, "finalize");

            assertAll(
                    () -> assertEquals(SAVED_CONTENT, byAuthor, "the call of who saved"),
                    () -> assertEquals(VERDICT_GIVEN, byReviewer, "the call of who gave a verdict"),
                    () -> assertEquals(CHANGES_REQUESTED, finalized, "the call of the finalize"),
                    () -> assertEquals(expected(null, Reason.SAVED_CONTENT, Reason.SAVED_CONTENT,
                            Reason.APPROVALS_MISSING, null), toAuthor, "to who saved"),
                    () -> assertEquals(expected(null, Reason.VERDICT_GIVEN, Reason.VERDICT_GIVEN,
                            Reason.CHANGES_REQUESTED, null), toReviewer, "to who gave a verdict"));
        }
    }

    private static Map<String, @Nullable Reason> expected(@Nullable Reason save, @Nullable Reason approve,
            @Nullable Reason changes, @Nullable Reason finalize, @Nullable Reason withdraw) {
        Map<String, @Nullable Reason> reasons = new LinkedHashMap<>();
        reasons.put("save", save);
        reasons.put("approve", approve);
        reasons.put("changes", changes);
        reasons.put("finalize", finalize);
        reasons.put("withdraw", withdraw);
        return reasons;
    }

    @Test
    @DisplayName("GDR-FORMS-20: while the review is open the state is that of the document; withdraw leads back")
    void stateOfTheDocument(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        try (var fixture = open(remote, 1)) {
            submitted(fixture, key);
            var inReview = Objects.requireNonNull(fixture.transitions().possible(AUTHOR, key).value()).state();
            var output = files(remote.repository(), StoreReferences.target(key))
                    .get(directory(key) + DocumentLayout.OUTPUT_FILE);
            performed(act(fixture, REVIEWER, key, "approve"));
            performed(perform(fixture, AUTHOR, key, "withdraw"));
            var withdrawn = Objects.requireNonNull(fixture.transitions().possible(AUTHOR, key).value()).state();

            assertAll(
                    () -> assertEquals("review", inReview, "the state the unit of the kind names"),
                    () -> assertFalse(String.valueOf(output).contains("asked"), "no state of the review in the output"),
                    () -> assertTrue(String.valueOf(output).contains("State: review"), "the state of the document"),
                    () -> assertEquals("draft", withdrawn, "back to editing"),
                    () -> assertEquals(1, reviews(fixture, key).size(), "an approval of an unchanged revision stays"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-18: a finalized document is reopened by save, and its next version needs its own approvals")
    void reopenedBySave(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        try (var fixture = open(remote, 1)) {
            submitted(fixture, key);
            performed(act(fixture, REVIEWER, key, "approve"));
            performed(act(fixture, AUTHOR, key, "finalize"));
            var ofTheVersion = reviews(fixture, key).size();

            performed(fixture.perform(REVIEWER, ATTESTATION, key, "save", List.of(summary(key, "Second.\n"))));
            var reopened = Objects.requireNonNull(fixture.transitions().possible(AUTHOR, key).value()).state();
            var left = reviews(fixture, key);
            performed(perform(fixture, REVIEWER, key, "submit"));
            var unapproved = act(fixture, REVIEWER, key, "finalize");
            var byEditor = act(fixture, REVIEWER, key, "approve");
            performed(act(fixture, AUTHOR, key, "approve"));

            assertAll(
                    () -> assertEquals(1, ofTheVersion, "the records stay with the version"),
                    () -> assertEquals("draft", reopened, "the state editing starts in"),
                    () -> assertEquals(List.of(), left, "the records of the former version leave the branch"),
                    () -> assertEquals(APPROVALS_MISSING, unapproved, "no approval is carried over"),
                    () -> assertEquals(SAVED_CONTENT, byEditor, "who reopened is an editor"),
                    () -> assertEquals(2, version(act(fixture, REVIEWER, key, "finalize")),
                            "the editor of the first version approves the second"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-20: a document reopened after a finalize that made no version needs approvals of its own,"
            + " also for the same content")
    void reopenedAfterAnUnfinishedFinalize(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        // submit, changes, save, approve and the save of the finalize are signed, the version commit is not
        var signing = new TestSigning(5);
        try (var fixture = DocumentTransitionsTest.open(temp, remote, perDocumentDefinition(IntegrityFixtures.workflow(
                     REVIEWED.replace("approvals = 2", "approvals = 1"))), signing)) {
            submitted(fixture, key);
            performed(act(fixture, THIRD, key, "changes"));
            performed(fixture.perform(AUTHOR, ATTESTATION, key, "save", List.of(summary(key, "Changed.\n"))));
            performed(act(fixture, REVIEWER, key, "approve"));
            var unfinished = act(fixture, AUTHOR, key, "finalize");
            signing.allowEvery();

            performed(perform(fixture, AUTHOR, key, "save"));
            var left = reviews(fixture, key).stream().map(ReviewRecord::verdict).toList();
            performed(perform(fixture, AUTHOR, key, "submit"));
            var unapproved = act(fixture, AUTHOR, key, "finalize");
            performed(act(fixture, REVIEWER, key, "approve"));

            assertAll(
                    () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.REFUSED), unfinished.outcome(),
                            "the finalize fails after its save"),
                    () -> assertEquals(List.of(Verdict.CHANGES), left, "the approval ends, the request is kept"),
                    () -> assertEquals(APPROVALS_MISSING, unapproved, "the former approval does not count"),
                    () -> assertEquals(1, version(act(fixture, AUTHOR, key, "finalize")), "approved anew"));
            assertEquals(0, PlacedFixtures.fourEyes(PlacedFixtures.gitDir(remote), PlacedFixtures.configuration(temp,
                            "reopened", DocumentTransitionsTest.perDocument(), IntegrityFixtures.REVIEWED_ONCE),
                    PlacedFixtures.ALIAS).code(), "a sound version beside the request of another revision");
        }
    }

    @Test
    @DisplayName("GDR-FORMS-20: a finalize is performed on a clone that is behind the approval of another instance")
    void approvalOfAnotherInstance(@Remote LocalRemote remote) throws Exception {
        seedMain(remote);
        var key = document();
        var elsewhere = Files.createDirectory(temp.resolve("elsewhere"));
        try (var fixture = open(remote, 1); var other = IntegrityFixtures.open(elsewhere, remote,
                     IntegrityFixtures.REVIEWED_ONCE)) {
            submitted(fixture, key);
            value(other.writer().fetch());
            performed(act(other, REVIEWER, key, "approve"));

            var finalized = act(fixture, AUTHOR, key, "finalize");

            assertEquals(1, version(finalized), "the approval is fetched before the finalize is refused");
        }
    }

    @ParameterizedTest(name = "finalized elsewhere: {0}")
    @ValueSource(booleans = {false, true})
    @DisplayName("GDR-FORMS-20: a call the fetched clone refuses, since another instance changed or finalized the document,"
            + " ends before the verifier")
    void movedOnBeforeTheFetch(boolean finalized, @Remote LocalRemote remote) throws Exception {
        seedMain(remote);
        var key = document();
        var verified = new AtomicInteger();
        IdentityVerifier counting = request -> {
            verified.incrementAndGet();
            return VerificationResult.VERIFIED;
        };
        var elsewhere = Files.createDirectory(temp.resolve("elsewhere"));
        try (var fixture = DocumentTransitionsTest.open(temp, remote, perDocumentDefinition(IntegrityFixtures.workflow(
                     IntegrityFixtures.REVIEWED_ONCE)), new TestSigning(Integer.MAX_VALUE), counting);
             var other = IntegrityFixtures.open(elsewhere, remote, IntegrityFixtures.REVIEWED_ONCE)) {
            submitted(fixture, key);
            var seen = Objects.requireNonNull(fixture.transitions().revision(key).value()).commitId();
            value(other.writer().fetch());
            if (finalized) {
                performed(act(other, REVIEWER, key, "approve"));
                performed(act(other, AUTHOR, key, "finalize"));
            } else {
                performed(other.perform(AUTHOR, ATTESTATION, key, "save", List.of(summary(key, "Changed.\n"))));
            }

            var refused = perform(fixture, AUTHOR, key, "finalize", Change.of(List.of(), "Review").reviewed(seen));

            assertAll(
                    () -> assertEquals(finalized ? FormsOutcome.TRANSITION_REFUSED : FormsOutcome.CHANGED_SINCE_REVIEW,
                            refused.outcome(), "another state, or other content"),
                    () -> assertEquals(0, verified.get(), "nobody verifies for a call that is refused"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-19: a call that names a commit is not refused by a clone behind a save that restored the"
            + " content of that commit")
    void restoredBeforeTheFetch(@Remote LocalRemote remote) throws Exception {
        seedMain(remote);
        var key = document();
        var elsewhere = Files.createDirectory(temp.resolve("elsewhere"));
        try (var fixture = open(remote, 1);
             var other = IntegrityFixtures.open(elsewhere, remote, IntegrityFixtures.REVIEWED_ONCE)) {
            submitted(fixture, key);
            performed(fixture.perform(AUTHOR, ATTESTATION, key, "save", List.of(summary(key, "First.\n"))));
            var seen = Objects.requireNonNull(fixture.transitions().revision(key).value()).commitId();
            value(other.writer().fetch());
            performed(other.perform(AUTHOR, ATTESTATION, key, "save", List.of(summary(key, "Second.\n"))));
            value(fixture.writer().fetch());
            performed(other.perform(AUTHOR, ATTESTATION, key, "save", List.of(summary(key, "First.\n"))));

            performed(perform(fixture, REVIEWER, key, "approve", Change.of(List.of(), "Review").reviewed(seen)));

            assertEquals(1, reviews(fixture, key).size(), "the verdict is recorded");
        }
    }

    @Test
    @DisplayName("GDR-FORMS-18: a file that is no verdict stops no reopening after a finalize that made no version")
    void reopenedBesideAnUnreadableVerdict(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        // submit, approve and the save of the finalize are signed, the version commit is not
        var signing = new TestSigning(3);
        try (var fixture = IntegrityFixtures.open(temp, remote, IntegrityFixtures.REVIEWED_ONCE, signing)) {
            submitted(fixture, key);
            performed(act(fixture, REVIEWER, key, "approve"));
            act(fixture, AUTHOR, key, "finalize");
            signing.allowEvery();
            pushedVerdict(remote, fixture, key);

            performed(perform(fixture, AUTHOR, key, "save"));

            assertEquals("draft", Objects.requireNonNull(fixture.transitions().possible(AUTHOR, key).value()).state(),
                    "back to editing");
        }
    }

    /** Pushes a file that is no record below the directory of the verdicts, past the library. */
    private static void pushedVerdict(LocalRemote remote, Fixture fixture, DocumentKey key) {
        var target = StoreReferences.target(key);
        Map<String, byte[]> files = new LinkedHashMap<>();
        files(remote.repository(), target).forEach((path, text) -> files.put(path, bytes(text)));
        files.put(directory(key) + "gdr/reviews/" + Ulid.next() + ".yaml", bytes("by: [\n"));
        commit(remote.repository(), target, files, Objects.requireNonNull(tip(remote.repository(), target)));
        value(fixture.writer().fetch());
    }

    @Test
    @DisplayName("GDR-FORMS-20: a finalize that changes the content is refused while a request for changes of any"
            + " revision stands, since it may restore that one")
    void finalizeRestoringRequestedContent(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        try (var fixture = open(remote, 0)) {
            submitted(fixture, key);
            performed(fixture.perform(AUTHOR, ATTESTATION, key, "save", List.of(summary(key, "First.\n"))));
            performed(act(fixture, REVIEWER, key, "changes"));
            performed(fixture.perform(AUTHOR, ATTESTATION, key, "save", List.of(summary(key, "Second.\n"))));

            var restored = fixture.perform(AUTHOR, ATTESTATION, key, "finalize", List.of(summary(key, "First.\n")));

            assertAll(
                    () -> assertEquals(CHANGES_REQUESTED, restored, "the content changes are requested of"),
                    // the refused edit stays in the draft of the author
                    () -> assertEquals(1, version(act(fixture, THIRD, key, "finalize")), "the saved content"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-20: a file that is no verdict stops a verdict and a finalize, and no save and no way back")
    void unreadableVerdict(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        try (var fixture = open(remote, 1)) {
            submitted(fixture, key);
            pushedVerdict(remote, fixture, key);

            var approved = act(fixture, REVIEWER, key, "approve");
            var finalized = act(fixture, AUTHOR, key, "finalize");

            var malformed = new FormsResult.PassedOn(StoreOutcome.MALFORMED);
            assertAll(
                    () -> assertEquals(malformed, approved.outcome(), "a verdict"),
                    () -> assertEquals(malformed, finalized.outcome(), "a finalize"),
                    () -> performed(fixture.perform(AUTHOR, ATTESTATION, key, "save",
                            List.of(summary(key, "Changed.\n")))),
                    () -> performed(perform(fixture, AUTHOR, key, "withdraw")));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-20: the listing and the search show a document in review in the state of its workflow")
    void listedAndFoundInReview(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        var definition = perDocumentDefinition(IntegrityFixtures.workflow(REVIEWED));
        try (var fixture = open(remote, 2)) {
            submitted(fixture, key);
            String configuration = PlacedFixtures.configuration(temp, "listed", definition.kind(), REVIEWED);
            var listed = PlacedFixtures.run((out, err) -> ListDocuments.run(new String[]{
                    PlacedFixtures.gitDir(remote), configuration, PlacedFixtures.ALIAS}, out, err));
            try (var index = value(StoreIndex.open(fixture.writer(),
                         DocumentIndex.contributors(List.of(definition))))) {
                var documents = new DocumentIndex(List.of(definition), index, fixture.bareClone(), new TestCatalogs());

                assertAll(
                        () -> assertEquals(List.of("review"), listed.out().stream()
                                .map(line -> line.split("\t")[3]).toList(), () -> "the listing: " + listed),
                        () -> assertEquals(List.of(key), value(documents.find(DocumentQuery.all().withState("review")))
                                .stream().map(DocumentIndex.Hit::key).toList(), "found by the state"),
                        () -> assertEquals(StoreOutcome.MALFORMED,
                                documents.find(DocumentQuery.all().withState("asked")).outcome(),
                                "a state of the review is none of the kind"));
            }
        }
    }

    @ParameterizedTest(name = "the file of the part is {0}")
    @EnumSource(value = GitTreeEdit.Mode.class, names = {"REGULAR_FILE", "EXECUTABLE_FILE"})
    @DisplayName("GDR-FORMS-20: completing a stage during a review voids no approval and makes no editor")
    void completedStageKeepsTheApproval(GitTreeEdit.Mode mode, @Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        // not applicable before the part is there, so the submit leaves no stage open
        var staged = DocumentTransitionsTest.defined(DocumentTransitionsTest.perDocument(),
                StageOperationsTest.schema(), TestWorkflow.of(IntegrityFixtures.REVIEWED_ONCE, """
                        stages:
                          - { name: triage, part: triage, when: { field: /triage/relevant, equals: true } }
                        """), DocumentTransitionsTest.template());
        try (var fixture = DocumentTransitionsTest.open(temp, remote, staged, new TestSigning(Integer.MAX_VALUE))) {
            submitted(fixture, key);
            performed(fixture.perform(AUTHOR, ATTESTATION, key, "save", List.of(new GitTreeEdit.Put(
                    directory(key) + "parts/triage.yaml", bytes("relevant: true\n"), mode))));
            performed(act(fixture, REVIEWER, key, "approve"));

            performed(fixture.transitions().complete(THIRD, ATTESTATION, key, "triage",
                    Change.of(List.of(), "Triage")));

            assertAll(
                    () -> assertNull(reasons(fixture, THIRD, key).get("approve"), "who completed a stage is no editor"),
                    () -> assertEquals(1, version(act(fixture, AUTHOR, key, "finalize")), "the approval counts"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: a finalize left unfinished becomes a version of the approved revision only")
    void unfinishedFinalize(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        // submit, approve and the save of the finalize are signed, the version commit is not
        var signing = new TestSigning(3);
        try (var fixture = DocumentTransitionsTest.open(temp, remote, perDocumentDefinition(IntegrityFixtures.workflow(
                     REVIEWED.replace("approvals = 2", "approvals = 1"))), signing)) {
            submitted(fixture, key);
            performed(act(fixture, REVIEWER, key, "approve"));
            var revision = revision(fixture, key);
            var first = perform(fixture, AUTHOR, key, "finalize", on(revision));
            signing.allowEvery();
            var entered = Objects.requireNonNull(tip(remote.repository(), StoreReferences.target(key)));
            // another writer changes the content of the finalized document
            Map<String, byte[]> changed = new LinkedHashMap<>();
            files(remote.repository(), StoreReferences.target(key)).forEach((path, text) -> changed.put(path,
                    bytes(path.endsWith("summary.adoc") ? "Foreign.\n" : text)));
            commit(remote.repository(), StoreReferences.target(key), changed, entered);

            var unnamed = perform(fixture, AUTHOR, key, "finalize");
            var named = perform(fixture, AUTHOR, key, "finalize", on(revision));
            DocumentTransitionsTest.move(remote.repository(), StoreReferences.target(key), entered);
            value(fixture.writer().fetch());
            var resumed = perform(fixture, AUTHOR, key, "finalize", on(revision));

            assertAll(
                    () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.REFUSED), first.outcome(),
                            "the finalize fails after its save"),
                    () -> assertEquals(APPROVALS_MISSING, unnamed, "other content, no revision named"),
                    () -> assertEquals(FormsOutcome.CHANGED_SINCE_REVIEW, named.outcome(), "other content"),
                    () -> assertEquals(1, version(resumed), "the approved revision"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-20: an unfinished finalize is not completed with an output that was changed after its save")
    void outputChangedAfterTheSave(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        var signing = new TestSigning(3);
        try (var fixture = DocumentTransitionsTest.open(temp, remote, approvedOnce(DocumentTransitionsTest.template()),
                     signing)) {
            var entered = unfinished(fixture, remote, key, signing);
            var output = directory(key) + DocumentLayout.OUTPUT_FILE;
            Map<String, byte[]> changed = new LinkedHashMap<>();
            files(remote.repository(), StoreReferences.target(key)).forEach((path, text) -> changed.put(path,
                    bytes(path.equals(output) ? "= Foreign\n" : text)));
            commit(remote.repository(), StoreReferences.target(key), changed, entered);

            var refused = act(fixture, AUTHOR, key, "finalize");
            var version = tip(remote.repository(), StoreReferences.version(key, 1));
            DocumentTransitionsTest.move(remote.repository(), StoreReferences.target(key), entered);
            value(fixture.writer().fetch());
            var resumed = act(fixture, AUTHOR, key, "finalize");

            assertAll(
                    () -> assertEquals(refused(FormsOutcome.MISMATCH, output + ": not the generated output"), refused,
                            "the output of somebody else"),
                    () -> assertNull(version, "no version holds it"),
                    () -> assertEquals(1, version(resumed), "the output of the library"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-20: an unfinished finalize is completed with the output of its save, also when the template"
            + " changed since")
    void templateChangedAfterTheSave(@Remote LocalRemote remote) throws Exception {
        seedMain(remote);
        var key = document();
        var signing = new TestSigning(3);
        var elsewhere = Files.createDirectory(temp.resolve("elsewhere"));
        var template = Objects.requireNonNull(DocumentTemplate.parse("templates/item.adoc.tpl",
                bytes("= Changed {{title}}\n")).value());
        try (var fixture = DocumentTransitionsTest.open(temp, remote, approvedOnce(DocumentTransitionsTest.template()),
                     signing);
             var later = DocumentTransitionsTest.open(elsewhere, remote, approvedOnce(template),
                     new TestSigning(Integer.MAX_VALUE))) {
            unfinished(fixture, remote, key, signing);
            value(later.writer().fetch());

            assertEquals(1, version(act(later, AUTHOR, key, "finalize")), "the version");
        }
    }

    private static DocumentDefinition approvedOnce(DocumentTemplate template) {
        return DocumentTransitionsTest.defined(DocumentTransitionsTest.perDocument(), DocumentTransitionsTest.schema(),
                IntegrityFixtures.workflow(IntegrityFixtures.REVIEWED_ONCE), template);
    }

    /** Approves a document and finalizes it up to its save; returns the commit of that save. */
    private static ObjectId unfinished(Fixture fixture, LocalRemote remote, DocumentKey key, TestSigning signing) {
        submitted(fixture, key);
        performed(act(fixture, REVIEWER, key, "approve"));
        assertEquals(new FormsResult.PassedOn(StoreOutcome.REFUSED), act(fixture, AUTHOR, key, "finalize").outcome(),
                "the finalize fails after its save");
        signing.allowEvery();
        return Objects.requireNonNull(tip(remote.repository(), StoreReferences.target(key)));
    }
}
