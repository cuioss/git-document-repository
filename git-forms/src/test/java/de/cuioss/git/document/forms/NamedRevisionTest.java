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
import static de.cuioss.git.document.forms.IntegrityFixtures.savedSummary;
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


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.forms.DocumentTransitions.Change;
import de.cuioss.git.document.forms.DocumentTransitions.Result;
import de.cuioss.git.document.forms.DocumentTransitionsTest.Fixture;
import de.cuioss.git.document.forms.DocumentTransitionsTest.TestSigning;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.store.StoreResult;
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
 * A call that names the revision its reviewer saw (GDR-FORMS-19) against a {@code git-testing} local remote: it is
 * performed while the tip holds that revision, whatever the library wrote since, and is
 * {@link FormsOutcome#CHANGED_SINCE_REVIEW} when the tip holds another one before the call, during it or on a retry,
 * when the call saves content of its own, and when the commit it names in addition is none of the history of the tip
 * or holds another revision.
 */
@EnableGeneratorController
@EnableTestLogger(rootLevel = TestLogLevel.DEBUG)
@DisplayName("DocumentTransitions, a named revision (GDR-FORMS-19)")
class NamedRevisionTest {

    private static final Result OTHER_REVISION = refused(FormsOutcome.CHANGED_SINCE_REVIEW,
            "review: the document is not at the reviewed revision");

    @TempDir
    Path temp;

    private static Change naming(String revision) {
        return Change.of(List.of(), "Approve").ofRevision(revision);
    }

    private static DocumentRevision revision(Fixture fixture, DocumentKey key) {
        FormsResult<DocumentRevision> read = fixture.transitions().revision(key);
        assertEquals(FormsOutcome.OK, read.outcome(), "the revision is read");
        return Objects.requireNonNull(read.value());
    }

    /** A commit of another writer that changes only a file of the reserved directory. */
    private static ObjectId reservedOnly(LocalRemote remote, DocumentKey key) {
        String target = StoreReferences.target(key);
        Map<String, byte[]> held = new LinkedHashMap<>();
        files(remote.repository(), target).forEach((path, text) -> held.put(path, bytes(text)));
        held.put(directory(key) + "gdr/other.yaml", bytes("key: value\n"));
        return commit(remote.repository(), target, held, Objects.requireNonNull(tip(remote.repository(), target)));
    }

    @Test
    @DisplayName("GDR-FORMS-19: the revision names the content of the tip and the commit it was read from")
    void revisionOfADocument(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        try (var fixture = IntegrityFixtures.open(temp, remote, WORKFLOW)) {
            var absent = fixture.transitions().revision(key);
            var seen = submitted(fixture, key);
            var first = revision(fixture, key);
            var summary = savedSummary(remote, key);
            performed(perform(fixture, AUTHOR, key, "rework"));
            var moved = revision(fixture, key);
            performed(fixture.perform(AUTHOR, ATTESTATION, key, "save", List.of(summary(key, "Changed.\n"))));
            var changed = revision(fixture, key);
            performed(fixture.perform(AUTHOR, ATTESTATION, key, "save", List.of(summary(key, summary))));
            var restored = revision(fixture, key);

            assertAll(
                    () -> assertEquals(new FormsResult.PassedOn(new StoreResult.PassedOn(GitOutcome.NOT_FOUND)),
                            absent.outcome(), "a document nobody saved has none"),
                    () -> assertEquals(seen, first.commitId(), "the commit of the tip"),
                    () -> assertEquals(first.revision(), moved.revision(), "a transition changes no revision"),
                    () -> assertNotEquals(first.commitId(), moved.commitId(), "though it wrote a commit"),
                    () -> assertNotEquals(first.revision(), changed.revision(), "a save of content does"),
                    () -> assertEquals(first.revision(), restored.revision(), "the same content, the same revision"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-19: completing and reopening a stage changes no revision, a field of its part does")
    void completionChangesNoRevision(@Remote LocalRemote remote) {
        var key = document();
        StageOperationsTest.seed(remote, key, Map.of("relevant", false), null, null);
        try (var fixture = DocumentTransitionsTest.open(temp, remote, StageOperationsTest.definition(false),
                     new TestSigning(Integer.MAX_VALUE))) {
            value(fixture.writer().fetch());
            var change = Change.of(List.of(), "Stage");
            var before = revision(fixture, key);
            performed(fixture.transitions().complete(AUTHOR, ATTESTATION, key, "triage", change));
            var completed = revision(fixture, key);
            performed(fixture.transitions().reopen(AUTHOR, ATTESTATION, key, "triage", change));
            var reopened = revision(fixture, key);

            assertAll(
                    () -> assertNotEquals(before.commitId(), completed.commitId(), "the operation wrote a commit"),
                    () -> assertEquals(before.revision(), completed.revision(), "completed"),
                    () -> assertEquals(before.revision(), reopened.revision(), "reopened"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-19: a finalize of the revision or the commit its reviewer saw is performed after a commit"
            + " that changes only the reserved directory")
    void reservedDirectoryLeavesTheReview(@Remote LocalRemote remote) {
        seedMain(remote);
        var byRevision = document();
        var byCommit = document();
        try (var fixture = IntegrityFixtures.open(temp, remote, WORKFLOW)) {
            submitted(fixture, byRevision);
            var seen = revision(fixture, byRevision);
            var commit = submitted(fixture, byCommit);
            reservedOnly(remote, byRevision);
            reservedOnly(remote, byCommit);

            var named = performed(perform(fixture, REVIEWER, byRevision, "approve",
                    naming(seen.revision()).reviewed(seen.commitId())));
            var namedCommit = performed(perform(fixture, REVIEWER, byCommit, "approve",
                    Change.of(List.of(), "Approve").reviewed(commit)));

            assertAll(
                    () -> assertEquals(1, Objects.requireNonNull(named.version()).number(), "named by both"),
                    () -> assertEquals(1, Objects.requireNonNull(namedCommit.version()).number(),
                            "named by its commit alone"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-19: a finalize of another revision than the tip holds is refused, nothing written")
    void otherRevisionIsRefused(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        try (var fixture = IntegrityFixtures.open(temp, remote, WORKFLOW)) {
            submitted(fixture, key);
            var seen = revision(fixture, key);
            var noted = performed(fixture.perform(AUTHOR, ATTESTATION, key, "note",
                    List.of(summary(key, "Changed after the review.\n")))).commitId();

            var approved = perform(fixture, REVIEWER, key, "approve", naming(seen.revision()));

            assertAll(
                    () -> assertEquals(OTHER_REVISION, approved, "the outcome, with a detail that names no data"),
                    () -> assertEquals(noted, Objects.requireNonNull(tip(remote.repository(),
                            StoreReferences.target(key))).name(), "the branch as the later save left it"),
                    () -> assertNull(tip(remote.repository(), StoreReferences.version(key, 1)), "no version"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-19: a commit named beside the revision must lie in the history of the tip and hold it")
    void commitBesideTheRevision(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        var other = document();
        try (var fixture = IntegrityFixtures.open(temp, remote, WORKFLOW)) {
            var first = submitted(fixture, key);
            var unrelated = submitted(fixture, other);
            performed(fixture.perform(AUTHOR, ATTESTATION, key, "note", List.of(summary(key, "Changed.\n"))));
            var current = revision(fixture, key);

            assertAll(
                    () -> assertEquals(OTHER_REVISION, perform(fixture, REVIEWER, key, "approve",
                            naming(current.revision()).reviewed(first)), "an ancestor that holds another revision"),
                    () -> assertEquals(FormsOutcome.CHANGED_SINCE_REVIEW, perform(fixture, REVIEWER, key, "approve",
                            naming(current.revision()).reviewed(unrelated)).outcome(), "a commit of another branch"),
                    () -> assertEquals(FormsOutcome.CHANGED_SINCE_REVIEW, perform(fixture, REVIEWER, key, "approve",
                            naming(current.revision()).reviewed("1".repeat(40))).outcome(), "a commit nobody has"),
                    () -> assertEquals(current.commitId(), Objects.requireNonNull(tip(remote.repository(),
                            StoreReferences.target(key))).name(), "nothing saved"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-19: content of the draft of the caller is no reviewed content")
    void draftContentIsRefused(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        try (var fixture = IntegrityFixtures.open(temp, remote, WORKFLOW)) {
            submitted(fixture, key);
            var seen = revision(fixture, key);
            value(fixture.writer().draft(REVIEWER, key, List.of(summary(key, "Drafted.\n")), "Autosave"));

            var approved = perform(fixture, REVIEWER, key, "approve", naming(seen.revision()));

            assertAll(
                    () -> assertEquals(refused(FormsOutcome.CHANGED_SINCE_REVIEW,
                            "review: the call saves content of its own"), approved, "the outcome"),
                    () -> assertEquals(seen, revision(fixture, key), "nothing saved"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-19: a tip that takes another revision during the call is refused on the attempt")
    void revisionMovingDuringTheCall(@Remote LocalRemote remote) {
        var main = seedMain(remote);
        var key = document();
        var target = StoreReferences.target(key);
        var documentPath = directory(key) + DocumentLayout.DOCUMENT_FILE;
        var seen = commit(remote.repository(), target, stored(documentPath, "First", "owner", "review"), main);
        var racing = TestPersons.caller("p-racing-revision");
        try (var fixture = IntegrityFixtures.open(temp, remote, WORKFLOW)) {
            value(fixture.writer().fetch());
            var named = revision(fixture, key).revision();
            ObjectId[] moved = new ObjectId[1];
            TestPersons.beforeLookup(racing, 1, () -> moved[0] = commit(remote.repository(), target,
                    storedWith(documentPath, "First", "owner", "review",
                            Map.of(directory(key) + "narrative/summary.adoc", bytes("Written meanwhile.\n"))),
                    seen));

            var approved = perform(fixture, racing, key, "approve", naming(named));

            assertAll(
                    () -> assertEquals(OTHER_REVISION, approved, "refused against the tip the save commits on"),
                    () -> assertEquals(moved[0], tip(remote.repository(), target), "the branch as the writer left it"),
                    () -> assertNull(tip(remote.repository(), StoreReferences.version(key, 1)), "no version"));
        } finally {
            TestPersons.forget(racing);
        }
    }

    @Test
    @DisplayName("GDR-FORMS-19: a retry resumes the finalize of the named revision, and of no other")
    void resumedFinalizeKeepsTheRevision(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        // the save of submit and the save of approve are signed, the version commit of the first approve is not
        var signing = new TestSigning(2);
        try (var fixture = IntegrityFixtures.open(temp, remote, WORKFLOW, signing)) {
            submitted(fixture, key);
            var seen = revision(fixture, key);

            var first = perform(fixture, REVIEWER, key, "approve", naming(seen.revision()));
            signing.allowEvery();
            var other = perform(fixture, REVIEWER, key, "approve", naming("0".repeat(64)));
            var retried = performed(perform(fixture, REVIEWER, key, "approve", naming(seen.revision())));

            assertAll(
                    () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.REFUSED),
                            assertInstanceOf(Result.NotPerformed.class, first).outcome(),
                            "the first finalize fails after its save"),
                    () -> assertEquals(OTHER_REVISION, other, "a retry that names another revision"),
                    () -> assertEquals(1, Objects.requireNonNull(retried.version()).number(), "the named one"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-19: a text that is no revision, and a revision passed to an intermediate save, are MALFORMED")
    void formOfTheRevision(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        var malformed = new FormsResult.PassedOn(StoreOutcome.MALFORMED);
        try (var fixture = IntegrityFixtures.open(temp, remote, WORKFLOW)) {
            submitted(fixture, key);
            var seen = revision(fixture, key).revision();
            var other = document();

            assertAll(
                    () -> assertEquals(refused(malformed, "review: not a revision"),
                            perform(fixture, REVIEWER, key, "approve", naming(seen.substring(1))), "too short"),
                    () -> assertEquals(refused(malformed, "review: not a revision"), perform(fixture, REVIEWER, key,
                            "approve", naming(("a" + seen.substring(1)).toUpperCase(Locale.ROOT))), "upper case"),
                    () -> assertEquals(refused(malformed, "review: not for the mechanism intermediate-save"),
                            perform(fixture, AUTHOR, other, "edit", Change.of(IntegrityFixtures.complete(other,
                                    "Other"), "Edit").ofRevision(seen)), "a draft write reviews nothing"));
        }
    }
}
