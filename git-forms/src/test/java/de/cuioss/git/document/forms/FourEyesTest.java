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
import static de.cuioss.git.document.forms.DocumentTransitionsTest.perDocumentDefinition;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.savedBy;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.seedMain;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.stored;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.tip;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.value;
import static de.cuioss.git.document.forms.IntegrityFixtures.AUTHOR;
import static de.cuioss.git.document.forms.IntegrityFixtures.REVIEWER;
import static de.cuioss.git.document.forms.IntegrityFixtures.THIRD;
import static de.cuioss.git.document.forms.IntegrityFixtures.WORKFLOW;
import static de.cuioss.git.document.forms.IntegrityFixtures.perform;
import static de.cuioss.git.document.forms.IntegrityFixtures.performed;
import static de.cuioss.git.document.forms.IntegrityFixtures.refused;
import static de.cuioss.git.document.forms.IntegrityFixtures.submitted;
import static de.cuioss.git.document.forms.IntegrityFixtures.summary;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicInteger;


import de.cuioss.git.document.forms.DocumentTransitions.Result;
import de.cuioss.git.document.forms.DocumentTransitionsTest.Fixture;
import de.cuioss.git.document.forms.DocumentTransitionsTest.Performed;
import de.cuioss.git.document.forms.DocumentTransitionsTest.TestSigning;
import de.cuioss.git.document.store.Caller;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.SaveReceipt;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import org.eclipse.jgit.lib.ObjectId;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The rule {@code distinct-from} of a transition (GDR-FORMS-20) against a {@code git-testing} local remote: the
 * performer of a transition that declares it must not be the {@code Actor} of the newest commit since the last
 * version that carries one of the listed transitions, nor, with {@code editors}, of any save since the last version;
 * such a call is {@link FormsOutcome#SAME_PERSON} before the verifier is called and before anything is written, on
 * every attempt of its save, and is reported by the query of the possible transitions; a workflow without the rule
 * asks nothing; and the workflow file accepts only a list that names other transitions of the workflow.
 * <p>
 * The workflows, the outcome and its details are the contract and kept as literals; ULIDs are generated.
 */
@EnableTestLogger(rootLevel = TestLogLevel.DEBUG)
@DisplayName("DocumentTransitions, distinct-from (GDR-FORMS-20)")
class FourEyesTest {

    /**
     * {@link IntegrityFixtures#WORKFLOW} with the rule: who submitted does not approve, and who saved since the last
     * version does not release. {@code approve} requires identity verification, so a test sees the verifier called.
     */
    static final String DISTINCT = IntegrityFixtures.withClauses(
            IntegrityFixtures.withClauses(WORKFLOW, "approve", "distinct-from submit"), "release", "step-up no",
            "distinct-from editors");

    private static final Result SAME_PERSON = refused(FormsOutcome.SAME_PERSON,
            "distinct-from: the performer wrote a commit the transition names");

    @TempDir
    Path temp;

    private Fixture open(LocalRemote remote, AtomicInteger verifications) {
        return DocumentTransitionsTest.open(temp, remote, perDocumentDefinition(IntegrityFixtures.workflow(DISTINCT)),
                new TestSigning(Integer.MAX_VALUE), _ -> {
                    verifications.incrementAndGet();
                    return VerificationResult.VERIFIED;
                });
    }

    private Fixture open(LocalRemote remote) {
        return open(remote, new AtomicInteger());
    }

    /** Whether the query of the possible transitions reports the rule for a caller, by transition id. */
    private static Map<String, Boolean> samePerson(Fixture fixture, Caller caller, DocumentKey key) {
        Map<String, Boolean> reported = new LinkedHashMap<>();
        Objects.requireNonNull(fixture.transitions().possible(caller, key).value()).transitions()
                .forEach(entry -> reported.put(entry.id(),
                        entry.reason() == PossibleTransitions.Reason.PERFORMER_EXCLUDED));
        return reported;
    }

    @Test
    @DisplayName("GDR-FORMS-20: who submitted does not approve: SAME_PERSON before the verifier, nothing written")
    void submitterDoesNotApprove(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        var target = StoreReferences.target(key);
        var verifications = new AtomicInteger();
        try (var fixture = open(remote, verifications)) {
            var submitted = submitted(fixture, key);
            var draftBefore = tip(fixture.bareClone(), value(StoreReferences.draft("p-author", key)));

            var own = perform(fixture, AUTHOR, key, "approve");
            int asked = verifications.get();
            var reportedToAuthor = samePerson(fixture, AUTHOR, key);
            var reportedToReviewer = samePerson(fixture, REVIEWER, key);
            var other = performed(perform(fixture, REVIEWER, key, "approve"));

            assertAll(
                    () -> assertEquals(SAME_PERSON, own, "the outcome, with a detail that names no person"),
                    () -> assertEquals(0, asked, "the verifier is not called for a refused call"),
                    () -> assertEquals(draftBefore, tip(fixture.bareClone(),
                            value(StoreReferences.draft("p-author", key))), "no draft written"),
                    () -> assertEquals(Map.of("save", false, "note", false, "rework", false, "approve", true,
                            "release", true), reportedToAuthor, "reported to the submitter, who also saved"),
                    () -> assertEquals(Map.of("save", false, "note", false, "rework", false, "approve", false,
                            "release", false), reportedToReviewer, "not reported to another person"),
                    () -> assertEquals(1, Objects.requireNonNull(other.version()).number(),
                            "another person approves"),
                    () -> assertEquals(1, verifications.get(), "and is verified"),
                    () -> assertEquals(List.of(ObjectId.fromString(submitted)), DocumentTransitionsTest.parents(
                                    remote.repository(), tip(remote.repository(), target)),
                            "the refused call saved nothing before the approving one"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-20: of several listed transitions the one newest commit that carries any of them counts")
    void newestAmongTheListedTransitions(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        var listed = perDocumentDefinition(IntegrityFixtures.workflow(DISTINCT.replace("distinct-from submit", "distinct-from submit note")));
        try (var fixture = DocumentTransitionsTest.open(temp, remote, listed, new TestSigning(Integer.MAX_VALUE),
                     _ -> VerificationResult.VERIFIED)) {
            submitted(fixture, key);
            performed(fixture.perform(REVIEWER, ATTESTATION, key, "note", List.of(summary(key, "Noted.\n"))));

            var byTheNewest = perform(fixture, REVIEWER, key, "approve");
            var byAnEarlier = performed(perform(fixture, AUTHOR, key, "approve"));

            assertAll(
                    () -> assertEquals(SAME_PERSON, byTheNewest, "who wrote the newest commit of a listed transition"),
                    () -> assertEquals(1, Objects.requireNonNull(byAnEarlier.version()).number(),
                            "who wrote an earlier commit of another listed transition"));
        }
    }

    /** {@link #DISTINCT} with the self-loop {@code note} listed: a sign-off that stays in {@code review}. */
    private static final String SIGN_OFF = DISTINCT.replace("distinct-from submit", "distinct-from note");

    @Test
    @DisplayName("GDR-FORMS-20: a listed transition whose save changes nothing is refused, since no commit would name"
            + " its performer; with edits it is performed and counts")
    void listedTransitionWithoutChange(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        var target = StoreReferences.target(key);
        var receipt = new SaveReceipt();
        try (var fixture = IntegrityFixtures.open(temp, remote, SIGN_OFF)) {
            var submitted = submitted(fixture, key);

            var signedOff = fixture.transitions().perform(REVIEWER, ATTESTATION, key, "note",
                    DocumentTransitions.Change.of(List.of(), "Sign off"), receipt);
            var unchanged = tip(remote.repository(), target);
            performed(fixture.perform(REVIEWER, ATTESTATION, key, "note", List.of(summary(key, "Signed off.\n"))));
            var guarded = perform(fixture, REVIEWER, key, "approve");
            var another = performed(perform(fixture, THIRD, key, "approve"));

            assertAll(
                    () -> assertEquals(refused(FormsOutcome.NOTHING_RECORDED,
                            "distinct-from: the save changed nothing, so it records no performer"), signedOff,
                            "not reported as performed"),
                    () -> assertEquals(ObjectId.fromString(submitted), unchanged, "nothing written"),
                    () -> assertTrue(receipt.commitId().isEmpty(), "the receipt names no commit"),
                    () -> assertEquals(SAME_PERSON, guarded, "the recorded sign-off counts"),
                    () -> assertEquals(1, Objects.requireNonNull(another.version()).number(), "another person"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-20: a listed transition whose draft holds only what the branch holds already is refused")
    void listedTransitionWithContentAlreadySaved(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        try (var fixture = IntegrityFixtures.open(temp, remote, SIGN_OFF)) {
            submitted(fixture, key);
            // the draft of the reviewer changes the fragment against the commit it starts from; the author saves the
            // same text first, so the step of the reviewer's save runs and its tree equals the tip
            DocumentTransitionsTest.value(fixture.writer().draft(REVIEWER, key,
                    List.of(summary(key, "Agreed.\n")), "Autosave"));
            performed(fixture.perform(AUTHOR, ATTESTATION, key, "note", List.of(summary(key, "Agreed.\n"))));
            var saved = tip(remote.repository(), StoreReferences.target(key));

            var signedOff = perform(fixture, REVIEWER, key, "note");

            assertAll(
                    () -> assertEquals(FormsOutcome.NOTHING_RECORDED, signedOff.outcome(), "not performed"),
                    () -> assertEquals(saved, tip(remote.repository(), StoreReferences.target(key)),
                            "nothing written"));
        }
    }

    /**
     * The other call lands before a later lookup of the caller with every value; the call looks its caller up five times,
     * so with the last value the other call never runs, and this call regenerates the output itself.
     */
    @ParameterizedTest(name = "GDR-FORMS-20: a listed transition over a stale output another call regenerates before its"
            + " lookup {0} is performed only with a commit of its own performer")
    @ValueSource(ints = {0, 1, 2, 3, 4, 5})
    void listedTransitionOverAStaleOutput(int lookups, @Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        var target = StoreReferences.target(key);
        var signing = TestPersons.caller("p-signing-" + lookups);
        try (var fixture = IntegrityFixtures.open(temp, remote, SIGN_OFF)) {
            var submitted = submitted(fixture, key);
            Map<String, byte[]> files = new LinkedHashMap<>();
            DocumentTransitionsTest.files(remote.repository(), target)
                    .forEach((path, content) -> files.put(path, bytes(content)));
            files.put(directory(key) + DocumentLayout.OUTPUT_FILE, bytes("stale\n"));
            DocumentTransitionsTest.commit(remote.repository(), target, files, ObjectId.fromString(submitted));
            DocumentTransitionsTest.value(fixture.writer().fetch());
            TestPersons.beforeLookup(signing, lookups, () -> performed(perform(fixture, AUTHOR, key, "note")));

            var signedOff = perform(fixture, signing, key, "note");

            assertTrue(lookups < 5 || signedOff instanceof Result.Performed,
                    () -> "without another call it regenerates the output itself: " + signedOff.detail());
            if (signedOff instanceof Result.Performed performed) {
                assertEquals(List.of("p-signing-" + lookups),
                        new CloneReader(fixture.bareClone()).trailerValues(performed.commitId(), "Actor"),
                        "the commit of the transition names its performer");
            } else {
                assertEquals(FormsOutcome.NOTHING_RECORDED, signedOff.outcome(),
                        () -> "refused, since the other call wrote the output: " + signedOff.detail());
            }
        } finally {
            TestPersons.forget(signing);
        }
    }

    @Test
    @DisplayName("GDR-FORMS-20: a transition no rule lists is performed without a change")
    void unlistedTransitionWithoutChange(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        try (var fixture = open(remote)) {
            var submitted = submitted(fixture, key);

            var noted = performed(perform(fixture, REVIEWER, key, "note"));

            assertEquals(submitted, noted.commitId(), "performed with the commit that stands");
        }
    }

    @Test
    @DisplayName("GDR-FORMS-20: the newest commit of a listed transition counts, and only since the last version")
    void newestListedCommitSinceTheLastVersion(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        try (var fixture = open(remote)) {
            submitted(fixture, key);
            performed(perform(fixture, REVIEWER, key, "rework"));
            performed(perform(fixture, REVIEWER, key, "submit"));

            var bySecondSubmitter = perform(fixture, REVIEWER, key, "approve");
            var byFirstSubmitter = performed(perform(fixture, AUTHOR, key, "approve"));
            performed(perform(fixture, REVIEWER, key, "revise"));
            performed(perform(fixture, REVIEWER, key, "submit"));
            var afterTheVersion = performed(perform(fixture, AUTHOR, key, "approve"));

            assertAll(
                    () -> assertEquals(SAME_PERSON, bySecondSubmitter, "who submitted last"),
                    () -> assertEquals(1, Objects.requireNonNull(byFirstSubmitter.version()).number(),
                            "who submitted before the last submit"),
                    () -> assertEquals(2, Objects.requireNonNull(afterTheVersion.version()).number(),
                            "a submit before the last version does not count"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-20: with editors, nobody who saved since the last version performs the transition")
    void editorsDoNotRelease(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        var target = StoreReferences.target(key);
        try (var fixture = open(remote)) {
            submitted(fixture, key);
            performed(fixture.perform(REVIEWER, ATTESTATION, key, "note", List.of(summary(key, "Reviewed.\n"))));
            var saved = tip(remote.repository(), target);

            var bySubmitter = perform(fixture, AUTHOR, key, "release");
            var byEditor = perform(fixture, REVIEWER, key, "release");
            // a refused call leaves its edits in the draft of its caller, so another person makes it
            var withContent = fixture.perform(TestPersons.caller("p-fourth"), ATTESTATION, key, "release",
                    List.of(summary(key, "Released with a change.\n")));
            var unchanged = tip(remote.repository(), target);
            var byThird = performed(perform(fixture, THIRD, key, "release"));

            assertAll(
                    () -> assertEquals(SAME_PERSON, bySubmitter, "the author of the submitting save"),
                    () -> assertEquals(SAME_PERSON, byEditor, "the author of a save with edits"),
                    () -> assertEquals(refused(FormsOutcome.SAME_PERSON,
                            "distinct-from: the call saves content of its own"), withContent,
                            "a call that would make its performer an editor"),
                    () -> assertEquals(saved, unchanged, "nothing saved by the refused calls"),
                    () -> assertEquals(1, Objects.requireNonNull(byThird.version()).number(),
                            "a person who saved nothing releases"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-20: a retry of the performer resumes the finalize its own save left unfinished")
    void ownUnfinishedFinalizeIsResumed(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        // the save of submit and the save of release are signed, the version commit of the first release is not
        var signing = new TestSigning(2);
        try (var fixture = DocumentTransitionsTest.open(temp, remote,
                     perDocumentDefinition(IntegrityFixtures.workflow(DISTINCT)), signing)) {
            submitted(fixture, key);

            var first = perform(fixture, THIRD, key, "release");
            signing.allowEvery();
            var byEditor = perform(fixture, AUTHOR, key, "release");
            var retried = performed(perform(fixture, THIRD, key, "release"));

            assertAll(
                    () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.REFUSED), first.outcome(),
                            "the first finalize fails after its save"),
                    () -> assertEquals(SAME_PERSON, byEditor, "an editor does not resume it"),
                    () -> assertEquals(1, Objects.requireNonNull(retried.version()).number(),
                            "the save of the release itself makes its performer no editor"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-20: a commit of the performer that reaches the branch during the call is SAME_PERSON on"
            + " the attempt")
    void ruleHoldsOnTheAttempt(@Remote LocalRemote remote) {
        var main = seedMain(remote);
        var key = document();
        var target = StoreReferences.target(key);
        var document = directory(key) + DocumentLayout.DOCUMENT_FILE;
        var inReview = savedBy(remote.repository(), target, new Performed("p-author", "submit"),
                stored(document, "First", "owner", "review"), main);
        var racing = TestPersons.caller("p-racing-approval");
        try (var fixture = open(remote)) {
            value(fixture.writer().fetch());
            // before the save of the finalize: a rework and a submit of the performer, made elsewhere, reach the branch
            ObjectId[] resubmitted = new ObjectId[1];
            TestPersons.beforeLookup(racing, 1, () -> resubmitted[0] = savedBy(remote.repository(), target,
                    new Performed("p-racing-approval", "submit"), resubmittedFiles(key), inReview));

            var approved = perform(fixture, racing, key, "approve");

            assertAll(
                    () -> assertEquals(SAME_PERSON, approved, "refused against the tip the save commits on"),
                    () -> assertEquals(resubmitted[0], tip(remote.repository(), target), "nothing saved"),
                    () -> assertNull(tip(remote.repository(), StoreReferences.version(key, 1)), "no version"));
        } finally {
            TestPersons.forget(racing);
        }
    }

    /** The files of the document in {@code review} with a changed fragment. */
    private static Map<String, byte[]> resubmittedFiles(DocumentKey key) {
        Map<String, byte[]> files = stored(directory(key) + DocumentLayout.DOCUMENT_FILE, "First", "owner", "review");
        files.put(directory(key) + "narrative/summary.adoc", bytes("Resubmitted.\n"));
        return files;
    }

    @Test
    @DisplayName("GDR-FORMS-20: a workflow without the rule lets one person submit and approve")
    void offByDefault(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        try (var fixture = IntegrityFixtures.open(temp, remote, WORKFLOW)) {
            submitted(fixture, key);

            var approved = performed(perform(fixture, AUTHOR, key, "approve"));

            assertAll(
                    () -> assertEquals(1, Objects.requireNonNull(approved.version()).number(), "performed"),
                    () -> assertEquals(Transition.Distinct.NONE, IntegrityFixtures.workflow(WORKFLOW).units()
                            .transition("approve").orElseThrow().distinct(), "no rule declared"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-20: distinct-from lists other transitions of the workflow, or editors")
    void ruleInTheWorkflowFile() {
        var workflow = IntegrityFixtures.workflow(DISTINCT).units();

        assertAll(
                () -> assertEquals(new Transition.Distinct(List.of("submit"), false),
                        workflow.transition("approve").orElseThrow().distinct(), "a listed transition"),
                () -> assertEquals(new Transition.Distinct(List.of(), true),
                        workflow.transition("release").orElseThrow().distinct(), "editors"),
                () -> assertRefused("document.distinct-from",
                        DISTINCT.replace("distinct-from submit", "distinct-from sign-off"), "an unknown transition"),
                () -> assertRefused("document.distinct-from",
                        DISTINCT.replace("distinct-from submit", "distinct-from approve"), "the transition itself"),
                () -> assertRefused("document.distinct-from",
                        DISTINCT.replace("distinct-from submit", "distinct-from submit edit"),
                        "a transition that writes a draft"),
                () -> assertRefused("document.clause", DISTINCT.replace("distinct-from submit", "distinct-from"),
                        "an empty list"),
                () -> assertRefused("document.intermediate-save", IntegrityFixtures.withClauses(DISTINCT, "edit",
                        "mechanism intermediate-save", "distinct-from submit"), "a draft write"));
    }

    /** Asserts that a unit is refused at load by one rule, its detail naming the file, a place and the rule only. */
    private static void assertRefused(String rule, String body, String message) {
        var parsed = TestWorkflow.parse(body, null);
        assertAll(message,
                () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.MALFORMED), parsed.outcome(),
                        "refused at load"),
                () -> assertTrue(Objects.requireNonNull(parsed.detail())
                                .matches("workflows/w\\.cwf:\\d+:\\d+: " + rule.replace(".", "\\.")),
                        () -> "the place and the rule: " + parsed.detail()));
    }
}
