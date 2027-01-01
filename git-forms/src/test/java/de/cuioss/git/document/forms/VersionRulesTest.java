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
import static de.cuioss.git.document.forms.DocumentTransitionsTest.data;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.defined;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.seedMain;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.tip;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.value;
import static de.cuioss.git.document.forms.IntegrityFixtures.AUTHOR;
import static de.cuioss.git.document.forms.IntegrityFixtures.REVIEWER;
import static de.cuioss.git.document.forms.IntegrityFixtures.perform;
import static de.cuioss.git.document.forms.IntegrityFixtures.performed;
import static de.cuioss.git.document.forms.PlacedFixtures.ALIAS;
import static de.cuioss.git.document.forms.PlacedFixtures.PATH;
import static de.cuioss.git.document.forms.PlacedFixtures.gitDir;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.forms.DocumentTransitions.Result;
import de.cuioss.git.document.forms.DocumentTransitionsTest.Fixture;
import de.cuioss.git.document.forms.DocumentTransitionsTest.TestSigning;
import de.cuioss.git.document.forms.PlacedFixtures.Ran;
import de.cuioss.git.document.store.Caller;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.Ulid;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Rules around the versions of a document and of an entry of a numbered kind, against a {@code git-testing} local
 * remote: a completed finalize is not performed again (GDR-FORMS-5), a key of a numbered kind that names no entry is
 * refused (GDR-FORMS-9), and {@link VerifyFourEyes} reports every version it did not check (GDR-FORMS-20).
 * <p>
 * The workflows, the outcomes and the lines of the main class are the contract and kept as literals; ULIDs are
 * generated.
 */
@DisplayName("Versions: a completed finalize, a key without an entry, versions not checked")
class VersionRulesTest {

    /** A workflow whose finalized state has a save that stays in it, and one stage. */
    private static final String STAYING = """
            start draft

            state draft
                link next save [noop] ()
                    mechanism save
                    do doc.perform
                        performed -> draft
                link next store [noop] ()
                    mechanism save
                    do doc.perform
                        performed -> draft
                link next submit [noop] ()
                    do doc.perform
                        performed -> review

            state review
                link next save [noop] ()
                    mechanism save
                    do doc.perform
                        performed -> review
                link next approve [noop] ()
                    step-up no
                    do doc.perform
                        performed -> approved

            state approved
                finalized
                link next save [noop] ()
                    mechanism save
                    do doc.perform
                        performed -> approved
                link next annotate [noop] ()
                    mechanism save
                    do doc.perform
                        performed -> approved
            """;

    /** The stage of the workflow of a document; a numbered kind has no stages. */
    private static final String STAGE = """
            stages:
              - { name: triage, part: triage }
            """;

    /** The path the alias rolls over to inside the same repository. */
    private static final String LATER_PATH = "later";

    @TempDir
    Path temp;

    private Fixture staying(LocalRemote remote, boolean numbered) {
        var kind = numbered ? DocumentTransitionsTest.numbered() : DocumentTransitionsTest.perDocument();
        var template = numbered ? null
                : Objects.requireNonNull(DocumentTemplate.parse("templates/item.adoc.tpl", bytes("= {{title}}\n"))
                .value());
        var definition = defined(kind, StageOperationsTest.schema(), TestWorkflow.of(STAYING, numbered ? null : STAGE),
                template);
        var fixture = DocumentTransitionsTest.open(temp, remote, definition, new TestSigning(Integer.MAX_VALUE));
        value(fixture.writer().fetch());
        return fixture;
    }

    private static DocumentKey newKey(Kind kind) {
        return kind.isNumbered() ? RunningNumbers.newKey(kind)
                : new DocumentKey(kind.documentCollection(), Ulid.next());
    }

    private static String directory(Kind kind, DocumentKey key) {
        return kind.documentCollection().directory() + "/" + key.id() + "/";
    }

    @ParameterizedTest(name = "an entry of a numbered kind: {0}, the save is a stage operation: {1}")
    @CsvSource({"false,false", "false,true", "true,false"})
    @DisplayName("GDR-FORMS-5: a finalize whose version exists is not performed again after a save within the"
            + " finalized state")
    void completedFinalizeIsNotRepeated(boolean numbered, boolean stage, @Remote LocalRemote remote) {
        seedMain(remote);
        var kind = numbered ? DocumentTransitionsTest.numbered() : DocumentTransitionsTest.perDocument();
        try (var fixture = staying(remote, numbered)) {
            var draft = newKey(kind);
            List<GitTreeEdit> edits = new ArrayList<>();
            edits.add(new GitTreeEdit.Put(directory(kind, draft) + DocumentLayout.DOCUMENT_FILE,
                    data("First", "owner")));
            edits.add(new GitTreeEdit.Put(directory(kind, draft) + "parts/triage.yaml",
                    StageOperationsTest.part("triage", Map.of("relevant", true))));
            if (!numbered) {
                performed(fixture.perform(AUTHOR, ATTESTATION, draft, "store", edits));
                performed(fixture.transitions().complete(AUTHOR, ATTESTATION, draft, "triage",
                        DocumentTransitions.Change.of(List.of(), "Stage operation")));
            }
            var key = performed(fixture.perform(AUTHOR, ATTESTATION, draft, "submit", numbered ? edits : List.of()))
                    .key();
            var first = performed(perform(fixture, REVIEWER, key, "approve"));
            var versionCommit = tip(remote.repository(), StoreReferences.MAIN);
            if (stage) {
                performed(fixture.transitions().reopen(AUTHOR, ATTESTATION, key, "triage",
                        DocumentTransitions.Change.of(List.of(), "Stage operation")));
                performed(fixture.transitions().complete(AUTHOR, ATTESTATION, key, "triage",
                        DocumentTransitions.Change.of(List.of(), "Stage operation")));
            } else {
                performed(fixture.perform(AUTHOR, ATTESTATION, key, "annotate", List.of(new GitTreeEdit.Put(
                        directory(kind, key) + DocumentLayout.DOCUMENT_FILE, data("Second", "owner")))));
            }

            var repeated = perform(fixture, REVIEWER, key, "approve");

            assertAll(
                    () -> assertEquals(1, Objects.requireNonNull(first.version()).number(), "the first version"),
                    () -> assertEquals(FormsOutcome.TRANSITION_REFUSED, repeated.outcome(),
                            () -> "the finalize is complete: " + repeated.detail()),
                    () -> assertNull(tip(remote.repository(), StoreReferences.version(key, 2)), "no new version"),
                    () -> assertEquals(versionCommit, tip(remote.repository(), StoreReferences.MAIN),
                            "main is where the first finalize left it"));
        }
    }

    @ParameterizedTest(name = "the alias has a path: {0}")
    @ValueSource(booleans = {false, true})
    @DisplayName("GDR-FORMS-9: a first transition under a key that is no entry of the numbered kind is refused,"
            + " nothing is written and the counter goes on")
    void keyWithoutAnEntryIsRefused(boolean withPath, @Remote LocalRemote remote) {
        seedMain(remote);
        Kind kind = DocumentTransitionsTest.numbered().at(withPath ? PATH : "");
        var caller = TestPersons.caller("p-author");
        try (var fixture = PlacedFixtures.open(temp, remote, kind, TestWorkflow.defaults())) {
            value(fixture.writer().fetch());
            List<Result> refused = new ArrayList<>();
            List<Object> drafts = new ArrayList<>();
            for (String id : List.of("R-002", "foo")) {
                var key = new DocumentKey(kind.documentCollection(), id);
                refused.add(fixture.perform(caller, ATTESTATION, key, "submit", List.of(new GitTreeEdit.Put(
                        directory(kind, key) + DocumentLayout.DOCUMENT_FILE, data("First", "owner")))));
                drafts.add(tip(fixture.bareClone(),
                        value(StoreReferences.draft(TestPersons.pseudonymOf(caller), key))));
            }
            var branch = StoreReferences.target(new DocumentKey(kind.documentCollection(), "R-001"));
            var untouched = tip(remote.repository(), branch);
            var draft = RunningNumbers.newKey(kind);

            var allocated = performed(fixture.perform(caller, ATTESTATION, draft, "submit", List.of(
                    new GitTreeEdit.Put(directory(kind, draft) + DocumentLayout.DOCUMENT_FILE,
                            data("First", "owner")))));

            var notFound = new FormsResult.PassedOn(new StoreResult.PassedOn(GitOutcome.NOT_FOUND));
            assertAll(
                    () -> assertEquals(List.of(notFound, notFound), refused.stream().map(Result::outcome).toList(),
                            () -> "both refused: " + refused),
                    () -> assertTrue(refused.stream().noneMatch(result -> result.detail().orElse("").contains("R-002")
                            || result.detail().orElse("").contains("foo")), "no detail names the key"),
                    () -> assertEquals(Arrays.asList(null, null), drafts, "no draft written"),
                    () -> assertNull(untouched, "nothing saved"),
                    () -> assertEquals("R-001", allocated.key().id(), "the counter goes on"));
        }
    }

    @ParameterizedTest(name = "an entry of a numbered kind: {0}")
    @ValueSource(booleans = {false, true})
    @DisplayName("GDR-FORMS-20: a run without the path of the alias or with another one reports the versions it"
            + " could not check and exits 1")
    void versionsOfAnotherPathAreReported(boolean numbered, @Remote LocalRemote remote) {
        seedMain(remote);
        Kind kind = PlacedFixtures.placed(numbered);
        String ruled = PlacedFixtures.configuration(temp, "ruled", kind, IntegrityFixtures.REVIEWED_ONCE);
        DocumentKey key;
        try (var fixture = PlacedFixtures.open(temp, remote, kind,
                     IntegrityFixtures.workflow(IntegrityFixtures.WORKFLOW))) {
            key = ForeignVersionTagTest.submitted(fixture, kind).key();
            performed(perform(fixture, AUTHOR, key, "approve"));
        }
        String version = StoreReferences.version(key, 1) + " "
                + Objects.requireNonNull(tip(remote.repository(), StoreReferences.MAIN)).name();

        var withoutPath = PlacedFixtures.fourEyes(gitDir(remote), ruled, ALIAS);
        var wrongPath = PlacedFixtures.fourEyes(PathOption.NAME, "other", gitDir(remote), ruled, ALIAS);
        var rightPath = PlacedFixtures.fourEyes(PathOption.NAME, PATH, gitDir(remote), ruled, ALIAS);

        String notChecked = version + " not checked: the version commit holds no file of the document at a path"
                + " of the run";
        assertAll(
                () -> assertEquals(new Ran(VerifyFourEyes.SAME_PERSON, List.of(), List.of(notChecked)), withoutPath,
                        "without the path the version is not checked, and the run says so"),
                () -> assertEquals(new Ran(VerifyFourEyes.SAME_PERSON, List.of(), List.of(notChecked)), wrongPath,
                        "with another path too"),
                () -> assertEquals(new Ran(VerifyFourEyes.SAME_PERSON, List.of(version + " APPROVALS_MISSING approve"),
                        List.of()), rightPath, "with the path of the alias the version is checked"));
    }

    /**
     * Writes, submits and finalizes a document of a kind, with the approval of another person or without one; returns
     * the start of every line a run prints for its version, {@code <reference> <version commit>}.
     */
    private String finalized(LocalRemote remote, Kind kind, boolean approved) {
        try (var fixture = PlacedFixtures.open(temp, remote, kind, IntegrityFixtures.workflow(
                approved ? IntegrityFixtures.REVIEWED_ONCE : IntegrityFixtures.WORKFLOW))) {
            DocumentKey key = ForeignVersionTagTest.submitted(fixture, kind).key();
            if (approved) {
                IntegrityFixtures.approved(fixture, REVIEWER, key);
            } else {
                performed(perform(fixture, AUTHOR, key, "approve"));
            }
            return StoreReferences.version(key, 1) + " "
                    + Objects.requireNonNull(tip(remote.repository(), StoreReferences.MAIN)).name();
        }
    }

    @Test
    @DisplayName("GDR-FORMS-20: after a rollover to a further path a version that breaks the rule at the later path"
            + " alone is reported by a run over both paths, and not by a run over the earlier one")
    void ruleBrokenAtTheLaterPathOnly(@Remote LocalRemote remote) {
        seedMain(remote);
        Kind earlier = PlacedFixtures.placed(false);
        Kind later = earlier.at(LATER_PATH);
        String ruled = PlacedFixtures.configuration(temp, "ruled", earlier, IntegrityFixtures.REVIEWED_ONCE);
        finalized(remote, earlier, true);
        String broken = finalized(remote, later, false);

        var both = PlacedFixtures.fourEyes(PathOption.NAME, PATH, PathOption.NAME, LATER_PATH, gitDir(remote), ruled,
                ALIAS);
        var laterFirst = PlacedFixtures.fourEyes(PathOption.NAME, LATER_PATH, PathOption.NAME, PATH, gitDir(remote),
                ruled, ALIAS);
        var earlierAlone = PlacedFixtures.fourEyes(PathOption.NAME, PATH, gitDir(remote), ruled, ALIAS);

        var reported = new Ran(VerifyFourEyes.SAME_PERSON, List.of(broken + " APPROVALS_MISSING approve"), List.of());
        assertAll(
                () -> assertEquals(reported, both, "the version at the later path is checked and reported"),
                () -> assertEquals(reported, laterFirst, "in whichever order the paths are given"),
                () -> assertEquals(new Ran(VerifyFourEyes.SAME_PERSON, List.of(),
                                List.of(broken + " " + VerifyFourEyes.NO_DIRECTORY)), earlierAlone,
                        "a run over the earlier path alone says that it did not check it"));
    }

    @Test
    @DisplayName("GDR-FORMS-20: a version whose version commit holds its document below several paths of the run is"
            + " reported as not checked, and the run exits 1")
    void documentBelowSeveralPathsOfTheRun(@Remote LocalRemote remote) {
        Kind earlier = PlacedFixtures.placed(false);
        Kind later = earlier.at(LATER_PATH);
        DocumentKey key = new DocumentKey(earlier.documentCollection(), Ulid.next());
        // main holds a directory of the id below the later path before the document is written below the earlier one
        DocumentTransitionsTest.commit(remote.repository(), StoreReferences.MAIN, Map.of("README.adoc",
                bytes("= Register\n"), later.documentCollection().directory() + "/" + key.id() + "/"
                + DocumentLayout.DOCUMENT_FILE, data("Other", "owner")));
        String ruled = PlacedFixtures.configuration(temp, "ruled", earlier, IntegrityFixtures.REVIEWED_ONCE);
        String directory = earlier.documentCollection().directory() + "/" + key.id() + "/";
        String version;
        try (var fixture = PlacedFixtures.open(temp, remote, earlier,
                     IntegrityFixtures.workflow(IntegrityFixtures.REVIEWED_ONCE))) {
            performed(fixture.perform(AUTHOR, ATTESTATION, key, "edit", List.of(
                    new GitTreeEdit.Put(directory + DocumentLayout.DOCUMENT_FILE, data("First", "owner")),
                    new GitTreeEdit.Put(directory + "narrative/summary.adoc", bytes("A summary.\n")))));
            performed(perform(fixture, AUTHOR, key, "submit"));
            IntegrityFixtures.approved(fixture, REVIEWER, key);
            version = StoreReferences.version(key, 1) + " "
                    + Objects.requireNonNull(tip(remote.repository(), StoreReferences.MAIN)).name();
        }

        var both = PlacedFixtures.fourEyes(PathOption.NAME, PATH, PathOption.NAME, LATER_PATH, gitDir(remote), ruled,
                ALIAS);
        var onePath = PlacedFixtures.fourEyes(PathOption.NAME, PATH, gitDir(remote), ruled, ALIAS);

        assertAll(
                () -> assertEquals(new Ran(VerifyFourEyes.SAME_PERSON, List.of(),
                                List.of(version + " " + VerifyFourEyes.SEVERAL_DIRECTORIES)), both,
                        "the run cannot tell the path of the version and says so"),
                () -> assertEquals(new Ran(VerifyFourEyes.DISTINCT, List.of(), List.of()), onePath,
                        "a run over the one path checks it there"));
    }

    @Test
    @DisplayName("GDR-FORMS-20: after a rollover to a further path in one repository a run over both paths passes"
            + " while every version keeps the rule, reports a version that breaks it at either path, and still"
            + " reports the versions below no path of the run")
    void rolloverToAFurtherPathInOneRepository(@Remote LocalRemote remote) {
        seedMain(remote);
        Kind earlier = PlacedFixtures.placed(false);
        Kind later = earlier.at(LATER_PATH);
        String ruled = PlacedFixtures.configuration(temp, "ruled", earlier, IntegrityFixtures.REVIEWED_ONCE);
        String[] both = {PathOption.NAME, PATH, PathOption.NAME, LATER_PATH, gitDir(remote), ruled, ALIAS};
        String keptEarlier = finalized(remote, earlier, true);
        String keptLater = finalized(remote, later, true);

        var kept = PlacedFixtures.fourEyes(both);
        String brokenEarlier = finalized(remote, earlier, false);
        var oneBroken = PlacedFixtures.fourEyes(both);
        String brokenLater = finalized(remote, later, false);
        var twoBroken = PlacedFixtures.fourEyes(both);
        var onePath = PlacedFixtures.fourEyes(PathOption.NAME, PATH, gitDir(remote), ruled, ALIAS);
        var wrongPath = PlacedFixtures.fourEyes(PathOption.NAME, "other", gitDir(remote), ruled, ALIAS);

        String missing = " APPROVALS_MISSING approve";
        String notChecked = " " + VerifyFourEyes.NO_DIRECTORY;
        assertAll(
                () -> assertEquals(new Ran(VerifyFourEyes.DISTINCT, List.of(), List.of()), kept,
                        "versions at both paths that keep the rule pass"),
                () -> assertEquals(new Ran(VerifyFourEyes.SAME_PERSON, List.of(brokenEarlier + missing),
                        List.of()), oneBroken, "a version that breaks the rule at the earlier path"),
                () -> assertEquals(VerifyFourEyes.SAME_PERSON, twoBroken.code(), "and one at the later path"),
                () -> assertEquals(Set.of(brokenEarlier + missing, brokenLater + missing),
                        Set.copyOf(twoBroken.out()), "both are reported"),
                () -> assertEquals(List.of(), twoBroken.err(), "and every version was checked"),
                () -> assertEquals(VerifyFourEyes.SAME_PERSON, onePath.code(), "a run over one of the paths"),
                () -> assertEquals(List.of(brokenEarlier + missing), onePath.out(),
                        "checks the versions of that path"),
                () -> assertEquals(Set.of(keptLater + notChecked, brokenLater + notChecked),
                        Set.copyOf(onePath.err()), "and reports those of the other one as not checked"),
                () -> assertEquals(VerifyFourEyes.SAME_PERSON, wrongPath.code(), "a run over a wrong path"),
                () -> assertEquals(List.of(), wrongPath.out(), "checks nothing"),
                () -> assertEquals(Set.of(keptEarlier + notChecked, keptLater + notChecked,
                                brokenEarlier + notChecked, brokenLater + notChecked), Set.copyOf(wrongPath.err()),
                        "and reports every version as not checked"));
    }
}
