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
import static de.cuioss.git.document.forms.DocumentTransitionsTest.commit;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.data;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.defined;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.directory;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.document;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.files;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.numbered;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.schema;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.seedMain;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.stored;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.storedWith;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.tip;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.value;
import static de.cuioss.git.document.forms.IntegrityFixtures.AUTHOR;
import static de.cuioss.git.document.forms.IntegrityFixtures.REVIEWER;
import static de.cuioss.git.document.forms.IntegrityFixtures.WORKFLOW;
import static de.cuioss.git.document.forms.IntegrityFixtures.perform;
import static de.cuioss.git.document.forms.IntegrityFixtures.performed;
import static de.cuioss.git.document.forms.IntegrityFixtures.refused;
import static de.cuioss.git.document.forms.IntegrityFixtures.submitted;
import static de.cuioss.git.document.forms.IntegrityFixtures.summary;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;


import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.forms.DocumentTransitions.Change;
import de.cuioss.git.document.forms.DocumentTransitions.Result;
import de.cuioss.git.document.forms.DocumentTransitionsTest.TestSigning;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import org.eclipse.jgit.lib.ObjectId;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The reviewed revision of a transition (GDR-FORMS-19) against a {@code git-testing} local remote: a call that names
 * the commit its reviewer saw is performed only while the branch still holds that commit, and is
 * {@link FormsOutcome#CHANGED_SINCE_REVIEW} when the branch moved on before the call or during it, when the call
 * saves content of its own, and when a retry resumes a finalize that was saved onto another commit; the branch a
 * numbered kind shares may move with the saves of other entries; an id of another form is refused.
 * <p>
 * The workflow, the outcome and its details are the contract and kept as literals; ULIDs are generated.
 */
@EnableGeneratorController
@EnableTestLogger(rootLevel = TestLogLevel.DEBUG)
@DisplayName("DocumentTransitions, the reviewed revision (GDR-FORMS-19)")
class ReviewedRevisionTest {

    private static final Result MOVED = refused(FormsOutcome.CHANGED_SINCE_REVIEW,
            "review: the branch has moved since the reviewed commit");

    @TempDir
    Path temp;

    private static Change reviewed(String commitId) {
        return Change.of(List.of(), "Approve").reviewed(commitId);
    }

    @Test
    @DisplayName("GDR-FORMS-19: a finalize of the commit its reviewer saw is performed")
    void reviewedTipIsFinalized(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        try (var fixture = IntegrityFixtures.open(temp, remote, WORKFLOW)) {
            var seen = submitted(fixture, key);

            var approved = performed(perform(fixture, REVIEWER, key, "approve", reviewed(seen)));

            assertAll(
                    () -> assertEquals(1, Objects.requireNonNull(approved.version()).number(), "the version"),
                    () -> assertEquals(List.of(ObjectId.fromString(seen)), DocumentTransitionsTest.parents(
                                    remote.repository(), tip(remote.repository(), StoreReferences.target(key))),
                            "the save of the finalize stands on the reviewed commit"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-19: a finalize whose tip moved after the review is CHANGED_SINCE_REVIEW, nothing written")
    void movedTipIsRefused(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        var target = StoreReferences.target(key);
        try (var fixture = IntegrityFixtures.open(temp, remote, WORKFLOW)) {
            var seen = submitted(fixture, key);
            var noted = performed(fixture.perform(AUTHOR, ATTESTATION, key, "note",
                    List.of(summary(key, "Changed after the review.\n"))));
            var main = tip(remote.repository(), StoreReferences.MAIN);

            var approved = perform(fixture, REVIEWER, key, "approve", reviewed(seen));

            assertAll(
                    () -> assertEquals(MOVED, approved, "the outcome, with a detail that names no data"),
                    () -> assertEquals(noted.commitId(), Objects.requireNonNull(tip(remote.repository(), target))
                            .name(), "the branch as the later save left it"),
                    () -> assertEquals(main, tip(remote.repository(), StoreReferences.MAIN), "no version commit"),
                    () -> assertNull(tip(remote.repository(), StoreReferences.version(key, 1)), "no version"),
                    () -> assertNull(tip(fixture.bareClone(), value(StoreReferences.draft("p-reviewer", key))),
                            "no draft written"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-19: a tip that moves during the call is CHANGED_SINCE_REVIEW on the attempt")
    void tipMovingDuringTheCallIsRefused(@Remote LocalRemote remote) {
        var main = seedMain(remote);
        var key = document();
        var target = StoreReferences.target(key);
        var document = directory(key) + DocumentLayout.DOCUMENT_FILE;
        var seen = commit(remote.repository(), target, stored(document, "First", "owner", "review"), main);
        var racing = TestPersons.caller("p-racing-review");
        try (var fixture = IntegrityFixtures.open(temp, remote, WORKFLOW)) {
            value(fixture.writer().fetch());
            // before the save of the finalize, after the clone showed the reviewed commit as the tip
            ObjectId[] moved = new ObjectId[1];
            TestPersons.beforeLookup(racing, 1, () -> moved[0] = commit(remote.repository(), target,
                    storedWith(document, "First", "owner", "review",
                            Map.of(directory(key) + "narrative/summary.adoc", bytes("Written meanwhile.\n"))),
                    seen));

            var approved = perform(fixture, racing, key, "approve", reviewed(seen.name()));

            assertAll(
                    () -> assertEquals(MOVED, approved, "refused against the tip the save commits on"),
                    () -> assertEquals(moved[0], tip(remote.repository(), target), "the branch as the writer left it"),
                    () -> assertNull(tip(remote.repository(), StoreReferences.version(key, 1)), "no version"));
        } finally {
            TestPersons.forget(racing);
        }
    }

    @Test
    @DisplayName("GDR-FORMS-19: a reviewed call that saves content of its own is CHANGED_SINCE_REVIEW")
    void ownContentIsRefused(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        var target = StoreReferences.target(key);
        try (var fixture = IntegrityFixtures.open(temp, remote, WORKFLOW)) {
            var seen = submitted(fixture, key);

            var approved = perform(fixture, REVIEWER, key, "approve",
                    Change.of(List.of(summary(key, "Slipped in.\n")), "Approve").reviewed(seen));

            assertAll(
                    () -> assertEquals(refused(FormsOutcome.CHANGED_SINCE_REVIEW,
                            "review: the call saves content of its own"), approved, "the outcome"),
                    () -> assertEquals(seen, Objects.requireNonNull(tip(remote.repository(), target)).name(),
                            "nothing saved"),
                    () -> assertNull(tip(remote.repository(), StoreReferences.version(key, 1)), "no version"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-19: an id that is no full commit id, and one passed to an intermediate save, are MALFORMED")
    void formOfTheReviewedCommit(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        var other = document();
        var malformed = new FormsResult.PassedOn(StoreOutcome.MALFORMED);
        try (var fixture = IntegrityFixtures.open(temp, remote, WORKFLOW)) {
            var seen = submitted(fixture, key);
            var edits = IntegrityFixtures.complete(other, "Other");

            assertAll(
                    () -> assertEquals(refused(malformed, "review: not a full commit id"),
                            perform(fixture, REVIEWER, key, "approve", reviewed(seen.substring(0, 12))),
                            "an abbreviated id"),
                    () -> assertEquals(refused(malformed, "review: not a full commit id"),
                            perform(fixture, REVIEWER, key, "approve", reviewed(seen.toUpperCase(Locale.ROOT))),
                            "upper case"),
                    () -> assertEquals(refused(malformed, "review: not for the mechanism intermediate-save"),
                            perform(fixture, AUTHOR, other, "edit", Change.of(edits, "Edit").reviewed(seen)),
                            "a draft write reviews nothing"),
                    () -> assertEquals(seen, Objects.requireNonNull(tip(remote.repository(),
                            StoreReferences.target(key))).name(), "nothing saved"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-19: a retry resumes the finalize of the reviewed commit, and of no other")
    void resumedFinalizeKeepsTheReview(@Remote LocalRemote remote) {
        var main = seedMain(remote);
        var key = document();
        var target = StoreReferences.target(key);
        // the save of submit and the save of approve are signed, the version commit of the first approve is not
        var signing = new TestSigning(2);
        try (var fixture = IntegrityFixtures.open(temp, remote, WORKFLOW, signing)) {
            var seen = submitted(fixture, key);

            var first = perform(fixture, REVIEWER, key, "approve", reviewed(seen));
            var saved = tip(remote.repository(), target);
            signing.allowEvery();
            var other = perform(fixture, REVIEWER, key, "approve", reviewed(main.name()));
            var onItsOwnSave = perform(fixture, REVIEWER, key, "approve",
                    reviewed(Objects.requireNonNull(saved).name()));
            var retried = performed(perform(fixture, REVIEWER, key, "approve", reviewed(seen)));

            assertAll(
                    () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.REFUSED),
                            assertInstanceOf(Result.NotPerformed.class, first).outcome(),
                            "the first finalize fails after its save"),
                    () -> assertEquals(MOVED, other, "a retry that names another commit"),
                    () -> assertEquals(MOVED, onItsOwnSave, "a retry that names the save of the finalize itself"),
                    () -> assertEquals(1, Objects.requireNonNull(retried.version()).number(),
                            "the retry with the reviewed commit finalizes"),
                    () -> assertEquals(saved, tip(remote.repository(), target), "no second save"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-19: the modes the library writes are no content: a reviewed document whose file another"
            + " writer made executable is finalized, also by a retry of its unfinished finalize")
    void modeTheLibraryWritesIsNoContent(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        var target = StoreReferences.target(key);
        String documentPath = directory(key) + DocumentLayout.DOCUMENT_FILE;
        // the save of submit and the save of approve are signed, the version commit of the first approve is not
        var signing = new TestSigning(2);
        try (var fixture = IntegrityFixtures.open(temp, remote, WORKFLOW, signing)) {
            submitted(fixture, key);
            Map<String, byte[]> files = new LinkedHashMap<>();
            files(remote.repository(), target).forEach((path, text) -> files.put(path, bytes(text)));
            var seen = DocumentTransitionsTest.commitWithExecutables(remote.repository(), target, files,
                    Set.of(documentPath), tip(remote.repository(), target)).name();
            value(fixture.writer().fetch());

            var first = perform(fixture, REVIEWER, key, "approve", reviewed(seen));
            signing.allowEvery();
            var retried = perform(fixture, REVIEWER, key, "approve", reviewed(seen));

            assertAll(
                    () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.REFUSED),
                            assertInstanceOf(Result.NotPerformed.class, first).outcome(),
                            "the first finalize fails after its save, which wrote the file as a regular one"),
                    () -> assertEquals(1, Objects.requireNonNull(performed(retried).version()).number(),
                            "the retry with the reviewed commit finalizes"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-19: a retry with the reviewed commit does not finalize content that the unfinished"
            + " finalize of a call without a review saved onto it")
    void retryDoesNotFinalizeUnreviewedContent(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        var target = StoreReferences.target(key);
        // the save of submit and the save of approve are signed, the version commit of the first approve is not
        var signing = new TestSigning(2);
        try (var fixture = IntegrityFixtures.open(temp, remote, WORKFLOW, signing)) {
            var seen = submitted(fixture, key);

            var first = fixture.perform(REVIEWER, ATTESTATION, key, "approve",
                    List.of(summary(key, "Written after the review.\n")));
            var saved = Objects.requireNonNull(tip(remote.repository(), target));
            signing.allowEvery();
            var retried = perform(fixture, REVIEWER, key, "approve", reviewed(seen));
            var withoutReview = performed(perform(fixture, REVIEWER, key, "approve"));

            assertAll(
                    () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.REFUSED),
                            assertInstanceOf(Result.NotPerformed.class, first).outcome(),
                            "the finalize with content fails after its save"),
                    () -> assertEquals(Optional.of(seen),
                            new CloneReader(remote.repository()).firstParent(saved.name()),
                            "its save is the child of the commit the reviewer saw"),
                    () -> assertEquals(MOVED, retried, "the retry names the parent, whose content is not what the"
                            + " save holds"),
                    () -> assertEquals(1, Objects.requireNonNull(withoutReview.version()).number(),
                            "a retry without a reviewed commit resumes the finalize"),
                    () -> assertEquals(saved, tip(remote.repository(), target), "no second save"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-19: the shared branch of a numbered kind may move with other entries, not with the"
            + " reviewed one")
    void numberedBranchMovesWithOtherEntries(@Remote LocalRemote remote) {
        seedMain(remote);
        var definition = defined(numbered(), schema(), IntegrityFixtures.workflow(WORKFLOW), null);
        try (var fixture = DocumentTransitionsTest.open(temp, remote, definition,
                     new TestSigning(Integer.MAX_VALUE))) {
            var firstDraft = RunningNumbers.newKey(numbered());
            var firstSave = performed(fixture.perform(AUTHOR, ATTESTATION, firstDraft, "submit", List.of(entry(
                    firstDraft, "First"))));
            var secondDraft = RunningNumbers.newKey(numbered());
            var secondSave = performed(fixture.perform(AUTHOR, ATTESTATION, secondDraft, "submit", List.of(entry(
                    secondDraft, "Second"))));
            var reviewedEntry = firstSave.key();
            var changedEntry = secondSave.key();
            var first = firstSave.commitId();
            var second = secondSave.commitId();
            performed(fixture.perform(AUTHOR, ATTESTATION, changedEntry, "note", List.of(entry(changedEntry,
                    "Second, changed"))));

            var unchanged = perform(fixture, REVIEWER, reviewedEntry, "approve", reviewed(first));
            var changed = perform(fixture, REVIEWER, changedEntry, "approve", reviewed(second));

            Map<String, Object> outcomes = new LinkedHashMap<>();
            outcomes.put("R-001", unchanged.outcome());
            outcomes.put("R-002", changed);
            assertEquals(Map.of("R-001", FormsOutcome.OK, "R-002", MOVED), outcomes,
                    "the entry no save changed since its review is finalized, the changed one refused");
            assertEquals("Second, changed", files(remote.repository(), StoreReferences.target(changedEntry))
                    .get(COLLECTION + "/R-002/document.yaml").lines().filter(line -> line.startsWith("title"))
                    .findFirst().orElseThrow().substring("title: ".length()), "the changed entry as its save left it");
        }
    }

    @Test
    @DisplayName("GDR-FORMS-19: a save that changes only the mode of a file of the reviewed entry moves it on")
    void modeOnlyChangeMovesTheReviewedEntry(@Remote LocalRemote remote) {
        seedMain(remote);
        var definition = defined(numbered(), schema(), IntegrityFixtures.workflow(WORKFLOW), null);
        // a file the library does not write itself, so its mode is saved as the draft holds it
        String notes = COLLECTION + "/R-001/" + StageOperationsTest.NOTES;
        byte[] text = bytes("Notes.\n");
        try (var fixture = DocumentTransitionsTest.open(temp, remote, definition,
                     new TestSigning(Integer.MAX_VALUE))) {
            var draft = RunningNumbers.newKey(numbered());
            var submitted = performed(fixture.perform(AUTHOR, ATTESTATION, draft, "submit", List.of(
                    entry(draft, "First"), new GitTreeEdit.Put(COLLECTION + "/" + draft.id() + "/"
                            + StageOperationsTest.NOTES, text))));
            var key = submitted.key();
            var first = submitted.commitId();
            value(fixture.writer().draft(AUTHOR, key, List.of(new GitTreeEdit.Put(notes, text,
                    GitTreeEdit.Mode.EXECUTABLE_FILE)), "Autosave"));
            var saved = performed(fixture.perform(AUTHOR, ATTESTATION, key, "note", List.of())).commitId();

            var result = perform(fixture, REVIEWER, key, "approve", reviewed(first));

            assertAll(
                    () -> assertNotEquals(first, saved, "the save of the mode wrote a commit"),
                    () -> assertEquals(MOVED, result, "the entry is no longer what the reviewer saw"));
        }
    }

    private static GitTreeEdit entry(DocumentKey key, String title) {
        return new GitTreeEdit.Put(COLLECTION + "/" + key.id() + "/document.yaml", data(title, "owner"));
    }
}
