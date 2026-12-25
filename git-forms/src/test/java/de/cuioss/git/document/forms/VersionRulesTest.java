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


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.forms.DocumentTransitions.Result;
import de.cuioss.git.document.forms.DocumentTransitionsTest.Fixture;
import de.cuioss.git.document.forms.DocumentTransitionsTest.TestSigning;
import de.cuioss.git.document.forms.PlacedFixtures.Ran;
import de.cuioss.git.document.store.DocumentCollection;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.Ulid;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import org.junit.jupiter.api.DisplayName;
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
            initial: draft
            states:
              - draft
              - review
              - { name: approved, finalized: true }
            transitions:
              - { id: store,    from: draft,    to: draft, mechanism: save }
              - { id: submit,   from: draft,    to: review }
              - { id: approve,  from: review,   to: approved, step-up: false }
              - { id: annotate, from: approved, to: approved, mechanism: save }
            """;

    /** The stage of the workflow of a document; a numbered kind has no stages. */
    private static final String STAGE = """
            stages:
              - { name: triage, part: triage }
            """;

    @TempDir
    Path temp;

    private Fixture staying(LocalRemote remote, boolean numbered) {
        var kind = numbered ? DocumentTransitionsTest.numbered() : DocumentTransitionsTest.perDocument();
        var template = numbered ? null
                : Objects.requireNonNull(DocumentTemplate.parse("templates/item.adoc.tpl", bytes("= {{title}}\n"))
                        .value());
        var definition = defined(kind, StageOperationsTest.schema(), IntegrityFixtures.workflow(numbered ? STAYING : STAYING + STAGE),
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
                    data("First", "owner", null)));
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
                        directory(kind, key) + DocumentLayout.DOCUMENT_FILE, data("Second", "owner", null)))));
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
    void keyWithoutAnEntryIsRefused(boolean withPath, @Remote LocalRemote remote) throws Exception {
        seedMain(remote);
        Kind kind = DocumentTransitionsTest.numbered().at(withPath ? PATH : "");
        var caller = TestPersons.caller("p-author");
        try (var fixture = PlacedFixtures.open(temp, remote, kind, Workflow.defaultWorkflow())) {
            value(fixture.writer().fetch());
            List<Result> refused = new ArrayList<>();
            List<Object> drafts = new ArrayList<>();
            for (String id : List.of("R-002", "foo")) {
                var key = new DocumentKey(kind.documentCollection(), id);
                refused.add(fixture.perform(caller, ATTESTATION, key, "submit", List.of(new GitTreeEdit.Put(
                        directory(kind, key) + DocumentLayout.DOCUMENT_FILE, data("First", "owner", null)))));
                drafts.add(tip(fixture.bareClone(),
                        value(StoreReferences.draft(TestPersons.pseudonymOf(caller), key))));
            }
            var branch = StoreReferences.target(new DocumentKey(kind.documentCollection(), "R-001"));
            var untouched = tip(remote.repository(), branch);
            var draft = RunningNumbers.newKey(kind);

            var allocated = performed(fixture.perform(caller, ATTESTATION, draft, "submit", List.of(
                    new GitTreeEdit.Put(directory(kind, draft) + DocumentLayout.DOCUMENT_FILE,
                            data("First", "owner", null)))));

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
    void versionsOfAnotherPathAreReported(boolean numbered, @Remote LocalRemote remote) throws Exception {
        seedMain(remote);
        Kind kind = PlacedFixtures.placed(numbered);
        String ruled = PlacedFixtures.configuration(temp, "ruled", kind, FourEyesTest.DISTINCT);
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

        String notChecked = version + " not checked: the version commit holds no file of the document at the path"
                + " of the run";
        assertAll(
                () -> assertEquals(new Ran(VerifyFourEyes.SAME_PERSON, List.of(), List.of(notChecked)), withoutPath,
                        "without the path the version is not checked, and the run says so"),
                () -> assertEquals(new Ran(VerifyFourEyes.SAME_PERSON, List.of(), List.of(notChecked)), wrongPath,
                        "with another path too"),
                () -> assertEquals(new Ran(VerifyFourEyes.SAME_PERSON, List.of(version + " SAME_PERSON approve"),
                        List.of()), rightPath, "with the path of the alias the version is checked"));
    }
}
