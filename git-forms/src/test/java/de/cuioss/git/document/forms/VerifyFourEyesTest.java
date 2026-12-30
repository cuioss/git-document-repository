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
import static de.cuioss.git.document.forms.DocumentTransitionsTest.data;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.defined;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.directory;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.document;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.files;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.numbered;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.savedBy;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.schema;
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
import static de.cuioss.git.document.forms.IntegrityFixtures.submitted;
import static de.cuioss.git.document.forms.IntegrityFixtures.summary;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;


import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.forms.DocumentTransitionsTest.Fixture;
import de.cuioss.git.document.forms.DocumentTransitionsTest.Performed;
import de.cuioss.git.document.forms.DocumentTransitionsTest.TestSigning;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The check of the versions of a repository against the rule {@code distinct-from} (GDR-FORMS-20), run against the
 * repository of a {@code git-testing} local remote whose versions the transitions of a workflow without the rule
 * finalized: {@link VerifyFourEyes} applies the workflow of its configuration directory and reports every version
 * whose performer that rule names, by the listed transitions and by {@code editors}, for a per-document and a
 * numbered kind; {@code --since} leaves out the versions up to a commit; a workflow without the rule is not read; a
 * version commit that names no transition is reported as not checked; and a usage error and a non-success end the
 * run with one line.
 * <p>
 * The arguments, the lines and the exit codes are the contract and kept as literals; ULIDs are generated.
 */
@DisplayName("VerifyFourEyes (GDR-FORMS-20)")
class VerifyFourEyesTest {

    private static final String ALIAS = "register";

    private static final String PER_DOCUMENT = """
            kinds:
              - id: item
                repository: register
                collection: items
                schema: schemas/item.schema.json
                template: templates/item.adoc.tpl
                workflow: workflows/approval.yaml
            """;

    private static final String NUMBERED = """
            kinds:
              - id: entry
                repository: register
                collection: items
                schema: schemas/item.schema.json
                workflow: workflows/approval.yaml
                numbering: { prefix: R-, digits: 3 }
            """;

    @TempDir
    Path temp;

    /** What a run printed and returned. */
    private record Ran(int code, List<String> out, List<String> err) {
    }

    private static Ran run(String... args) {
        var out = new ByteArrayOutputStream();
        var err = new ByteArrayOutputStream();
        int code;
        try (var outStream = new PrintStream(out, true, StandardCharsets.UTF_8);
             var errStream = new PrintStream(err, true, StandardCharsets.UTF_8)) {
            code = VerifyFourEyes.run(args, outStream, errStream);
        }
        return new Ran(code, out.toString(StandardCharsets.UTF_8).lines().toList(),
                err.toString(StandardCharsets.UTF_8).lines().toList());
    }

    /**
     * A configuration directory of a name with the kinds and the workflow, the body of its unit
     * ({@link TestWorkflow#text}), below the real path of the directory.
     */
    private String configuration(String name, String kinds, String workflow) throws IOException {
        Path directory = temp.toRealPath().resolve(name);
        Files.createDirectories(directory.resolve("schemas"));
        Files.createDirectories(directory.resolve("workflows"));
        Files.writeString(directory.resolve(KindConfiguration.FILE), kinds);
        Files.writeString(directory.resolve("schemas/item.schema.json"), DocumentTransitionsTest.SCHEMA);
        Files.writeString(directory.resolve("workflows/approval.yaml"), TestWorkflow.text(workflow));
        return directory.toString();
    }

    private static String gitDir(LocalRemote remote) {
        return remote.repository().getDirectory().toString();
    }

    private static String line(LocalRemote remote, DocumentKey key, String rest) {
        String reference = StoreReferences.version(key, 1);
        return reference + " " + Objects.requireNonNull(tip(remote.repository(), reference)).name() + " " + rest;
    }

    /** The lines in the order of their references, which is the order of the ids of their documents. */
    private static List<String> sorted(String... lines) {
        return Stream.of(lines).sorted().toList();
    }

    private Fixture withoutRule(LocalRemote remote) {
        return IntegrityFixtures.open(temp, remote, WORKFLOW);
    }

    @Test
    @DisplayName("GDR-FORMS-20: every version whose performer the rule names is reported; --since leaves out the"
            + " versions up to a commit")
    void reportsVersionsThatBreakTheRule(@Remote LocalRemote remote) throws Exception {
        seedMain(remote);
        var selfApproved = document();
        var approvedByAnother = document();
        var releasedByEditor = document();
        var releasedByThird = document();
        String beforeTheLast;
        try (var fixture = withoutRule(remote)) {
            submitted(fixture, selfApproved);
            performed(perform(fixture, AUTHOR, selfApproved, "approve"));
            submitted(fixture, approvedByAnother);
            performed(perform(fixture, REVIEWER, approvedByAnother, "approve"));
            submitted(fixture, releasedByThird);
            performed(fixture.perform(REVIEWER, ATTESTATION, releasedByThird, "note",
                    List.of(summary(releasedByThird, "Reviewed.\n"))));
            performed(perform(fixture, THIRD, releasedByThird, "release"));
            beforeTheLast = Objects.requireNonNull(tip(remote.repository(), StoreReferences.MAIN)).name();
            submitted(fixture, releasedByEditor);
            performed(fixture.perform(REVIEWER, ATTESTATION, releasedByEditor, "note",
                    List.of(summary(releasedByEditor, "Reviewed.\n"))));
            performed(perform(fixture, REVIEWER, releasedByEditor, "release"));
        }
        String ruled = configuration("ruled", PER_DOCUMENT, FourEyesTest.DISTINCT);
        String plain = configuration("plain", PER_DOCUMENT, WORKFLOW);
        String head = Objects.requireNonNull(tip(remote.repository(), StoreReferences.MAIN)).name();
        var before = DocumentTransitionsTest.files(remote.repository(), StoreReferences.MAIN);

        var whole = run(gitDir(remote), ruled, ALIAS);
        var sinceLast = run(VerifyFourEyes.SINCE, beforeTheLast, gitDir(remote), ruled, ALIAS);
        var sinceHead = run(VerifyFourEyes.SINCE, head, gitDir(remote), ruled, ALIAS);
        var withoutRule = run(gitDir(remote), plain, ALIAS);

        assertAll(
                () -> assertEquals(new Ran(VerifyFourEyes.SAME_PERSON, sorted(
                                line(remote, selfApproved, "SAME_PERSON approve"),
                                line(remote, releasedByEditor, "SAME_PERSON release")), List.of()), whole,
                        "the version its submitter approved and the one an editor released, in the order of the ids;"
                                + " no line names a person"),
                () -> assertEquals(new Ran(VerifyFourEyes.SAME_PERSON, List.of(
                                line(remote, releasedByEditor, "SAME_PERSON release")), List.of()), sinceLast,
                        "only the version finalized after the commit"),
                () -> assertEquals(new Ran(VerifyFourEyes.DISTINCT, List.of(), List.of()), sinceHead,
                        "no version after the tip of main"),
                () -> assertEquals(new Ran(VerifyFourEyes.DISTINCT, List.of(), List.of()), withoutRule,
                        "a workflow without the rule reports nothing"),
                () -> assertEquals(before, DocumentTransitionsTest.files(remote.repository(), StoreReferences.MAIN),
                        "nothing written"));
    }

    private static String line(LocalRemote remote, DocumentKey key, int number, String rest) {
        String reference = StoreReferences.version(key, number);
        return reference + " " + Objects.requireNonNull(tip(remote.repository(), reference)).name() + " " + rest;
    }

    @Test
    @DisplayName("GDR-FORMS-20: a rule on a transition out of a finalized state is checked against the commits since"
            + " the version before: the workflow of ADR 0016, published by its author")
    void transitionOutOfAFinalizedState(@Remote LocalRemote remote) throws Exception {
        seedMain(remote);
        var byAuthor = document();
        var byThird = document();
        String withoutRule = IntegrityFixtures.withClauses(
                IntegrityFixtures.withClauses(DistinctFromAfterVersionTest.ADR_0016, "approve"), "publish");
        try (var fixture = IntegrityFixtures.open(temp, remote, withoutRule)) {
            for (DocumentKey key : List.of(byAuthor, byThird)) {
                performed(fixture.perform(AUTHOR, ATTESTATION, key, "submit", IntegrityFixtures.complete(key, "First")));
                performed(perform(fixture, REVIEWER, key, "approve"));
            }
            performed(perform(fixture, AUTHOR, byAuthor, "publish"));
            performed(perform(fixture, THIRD, byThird, "publish"));
        }

        var ran = run(gitDir(remote), configuration("adr", PER_DOCUMENT, DistinctFromAfterVersionTest.ADR_0016), ALIAS);

        assertEquals(new Ran(VerifyFourEyes.SAME_PERSON, List.of(line(remote, byAuthor, 2, "SAME_PERSON publish")),
                List.of()), ran, "the version its author published, not the one a third person published, and no"
                + " first version, which another person approved");
    }

    @Test
    @DisplayName("GDR-FORMS-20: a rule on a transition on save is checked on every commit between two versions that"
            + " names it")
    void ruleOnASave(@Remote LocalRemote remote) throws Exception {
        seedMain(remote);
        var signedOffBySubmitter = document();
        var signedOffByAnother = document();
        try (var fixture = withoutRule(remote)) {
            submitted(fixture, signedOffBySubmitter);
            performed(fixture.perform(AUTHOR, ATTESTATION, signedOffBySubmitter, "note",
                    List.of(summary(signedOffBySubmitter, "Signed off.\n"))));
            performed(perform(fixture, REVIEWER, signedOffBySubmitter, "approve"));
            submitted(fixture, signedOffByAnother);
            performed(fixture.perform(REVIEWER, ATTESTATION, signedOffByAnother, "note",
                    List.of(summary(signedOffByAnother, "Signed off.\n"))));
            performed(perform(fixture, THIRD, signedOffByAnother, "approve"));
        }
        String signOff = IntegrityFixtures.withClauses(WORKFLOW, "note", "distinct-from submit");

        var ran = run(gitDir(remote), configuration("sign-off", PER_DOCUMENT, signOff), ALIAS);

        assertEquals(new Ran(VerifyFourEyes.SAME_PERSON,
                        List.of(line(remote, signedOffBySubmitter, 1, "SAME_PERSON note")), List.of()), ran,
                "the version whose sign-off its submitter saved, named with the transition on save");
    }

    @Test
    @DisplayName("GDR-FORMS-20: with editors, the commit of the transition itself counts when it changed content")
    void contentInTheCommitOfTheTransitionItself(@Remote LocalRemote remote) throws Exception {
        seedMain(remote);
        var releasedWithContent = document();
        var releasedAsItWas = document();
        try (var fixture = withoutRule(remote)) {
            submitted(fixture, releasedWithContent);
            performed(fixture.perform(THIRD, ATTESTATION, releasedWithContent, "release",
                    List.of(summary(releasedWithContent, "Written by the one who releases.\n"))));
            submitted(fixture, releasedAsItWas);
            performed(perform(fixture, THIRD, releasedAsItWas, "release"));
        }
        String ruled = configuration("ruled", PER_DOCUMENT, FourEyesTest.DISTINCT);

        var ran = run(gitDir(remote), ruled, ALIAS);

        assertEquals(new Ran(VerifyFourEyes.SAME_PERSON, List.of(
                        line(remote, releasedWithContent, "SAME_PERSON release")), List.of()), ran,
                "the save of the release carries its id and the content of its performer; a release that only"
                        + " moved the state is none of an editor");
    }

    @Test
    @DisplayName("GDR-FORMS-20: a commit of the transition itself that changed only the completion of a stage is no"
            + " content of an editor")
    void completionOfAStageIsNoContent(@Remote LocalRemote remote) throws Exception {
        seedMain(remote);
        var key = document();
        var target = StoreReferences.target(key);
        String part = directory(key) + "parts/triage.yaml";
        try (var fixture = withoutRule(remote)) {
            submitted(fixture, key);
            Map<String, byte[]> files = new LinkedHashMap<>();
            files(remote.repository(), target).forEach((path, content) -> files.put(path, bytes(content)));
            files.put(part, bytes("relevant: true\n"));
            var opened = savedBy(remote.repository(), target, new Performed("p-author", "note"), files,
                    Objects.requireNonNull(tip(remote.repository(), target)));
            files.put(part, bytes("""
                    relevant: true
                    gdr:
                      completion:
                        at: "2026-12-01T09:00:00Z"
                        by: p-third
                    """));
            savedBy(remote.repository(), target, new Performed("p-third", "release"), files, opened);
            value(fixture.writer().fetch());
            performed(perform(fixture, THIRD, key, "release"));
        }
        String staged = configuration("staged", PER_DOCUMENT + "    stages: workflows/stages.yaml\n",
                FourEyesTest.DISTINCT);
        Files.writeString(Path.of(staged, "workflows/stages.yaml"), "stages:\n  - { name: triage, part: triage }\n");
        String unstaged = configuration("unstaged", PER_DOCUMENT, FourEyesTest.DISTINCT);

        var ran = run(gitDir(remote), staged, ALIAS);
        var withoutStages = run(gitDir(remote), unstaged, ALIAS);

        assertAll(
                () -> assertEquals(new Ran(VerifyFourEyes.DISTINCT, List.of(), List.of()), ran,
                        "the completion of a stage is written by the library, so its commit is a save of the"
                                + " release itself"),
                () -> assertEquals(new Ran(VerifyFourEyes.SAME_PERSON,
                                List.of(line(remote, key, "SAME_PERSON release")), List.of()), withoutStages,
                        "for a kind without the stage the part is content like any other"));
    }

    @Test
    @DisplayName("GDR-FORMS-20: the schema of a kind is read only when its workflow declares the rule")
    void kindWithoutTheRuleIsNotRead(@Remote LocalRemote remote) throws Exception {
        seedMain(remote);
        String other = """
                  - id: other
                    repository: register
                    collection: others
                    schema: schemas/absent.schema.json
                    template: templates/other.adoc.tpl
                    workflow: workflows/%s.yaml
                """;
        String withoutRule = configuration("plain-other", PER_DOCUMENT + other.formatted("plain"),
                FourEyesTest.DISTINCT);
        Files.writeString(Path.of(withoutRule, "workflows/plain.yaml"), TestWorkflow.text(WORKFLOW));
        String withRule = configuration("ruled-other", PER_DOCUMENT + other.formatted("approval"),
                FourEyesTest.DISTINCT);

        var skipped = run(gitDir(remote), withoutRule, ALIAS);
        var read = run(gitDir(remote), withRule, ALIAS);

        assertAll(
                () -> assertEquals(new Ran(VerifyFourEyes.DISTINCT, List.of(), List.of()), skipped,
                        "the kind without the rule is left out before its schema is read"),
                () -> assertEquals(VerifyFourEyes.FAILED, read.code(), "a kind with the rule needs its schema"),
                () -> assertEquals(1, read.err().size(), "one line"));
    }

    @Test
    @DisplayName("GDR-FORMS-20: the entries of a numbered kind are checked through the commit their version finalized")
    void numberedKind(@Remote LocalRemote remote) throws Exception {
        seedMain(remote);
        List<DocumentKey> entries = new ArrayList<>();
        var definition = defined(numbered(), schema(), IntegrityFixtures.workflow(WORKFLOW), null);
        try (var fixture = DocumentTransitionsTest.open(temp, remote, definition,
                     new TestSigning(Integer.MAX_VALUE))) {
            for (int entry = 0; entry < 2; entry++) {
                var draft = RunningNumbers.newKey(numbered());
                entries.add(performed(fixture.perform(AUTHOR, ATTESTATION, draft, "submit", List.of(
                        new GitTreeEdit.Put(COLLECTION + "/" + draft.id() + "/document.yaml",
                                data("An entry", "owner"))))).key());
            }
            performed(perform(fixture, AUTHOR, entries.get(0), "approve"));
            performed(perform(fixture, REVIEWER, entries.get(1), "approve"));
        }
        var selfApproved = entries.get(0);

        var ran = run(gitDir(remote), configuration("numbered", NUMBERED, FourEyesTest.DISTINCT), ALIAS);

        assertEquals(new Ran(VerifyFourEyes.SAME_PERSON, List.of(line(remote, selfApproved, "SAME_PERSON approve")),
                List.of()), ran, "the entry its submitter approved, not the one another person approved");
    }

    @Test
    @DisplayName("GDR-FORMS-20: a version commit that names no transition of the workflow is reported as not checked")
    void versionWithoutTransitionIsNotChecked(@Remote LocalRemote remote) throws Exception {
        seedMain(remote);
        var key = document();
        DocumentTransitionsTest.versionOnMain(remote.repository(), key, 1, "",
                stored(directory(key) + DocumentLayout.DOCUMENT_FILE, "First", "owner", "approved"));
        var unknown = document();
        DocumentTransitionsTest.versionOnMain(remote.repository(), unknown, 1,
                "Actor: p-fixture\nTransition: sign-off\n",
                stored(directory(unknown) + DocumentLayout.DOCUMENT_FILE, "First", "owner", "approved"));

        var ran = run(gitDir(remote), configuration("ruled", PER_DOCUMENT, FourEyesTest.DISTINCT), ALIAS);

        List<String> expected = sorted(line(remote, key, "not checked: names no transition of the workflow"),
                line(remote, unknown, "not checked: names no transition of the workflow"));
        assertEquals(new Ran(VerifyFourEyes.DISTINCT, List.of(), expected), ran,
                "one line each on standard error, and no failure of the check");
    }

    @Test
    @DisplayName("GDR-FORMS-20: a version whose trailer Source-Commit names no commit id ends the run with one line"
            + " and the exit code 2")
    void sourceCommitThatIsNoId(@Remote LocalRemote remote) throws Exception {
        seedMain(remote);
        var key = document();
        DocumentTransitionsTest.versionOnMain(remote.repository(), key, 1,
                "Actor: p-third\nTransition: release\nSource-Commit: not-an-id\n",
                stored(directory(key) + DocumentLayout.DOCUMENT_FILE, "First", "owner", "released"));

        var ran = run(gitDir(remote), configuration("ruled", PER_DOCUMENT, FourEyesTest.DISTINCT), ALIAS);

        assertEquals(new Ran(VerifyFourEyes.FAILED, List.of(),
                        List.of("FAILED read: org.eclipse.jgit.errors.CorruptObjectException")), ran,
                "a failure of the read, not a version that breaks the rule");
    }

    @Test
    @DisplayName("GDR-FORMS-20: a tag of a version whose reference file is no reference ends the run with one line"
            + " and the exit code 2, not as a repository without that version")
    void versionTagThatIsNoReference(@Remote LocalRemote remote) throws Exception {
        seedMain(remote);
        var selfApproved = document();
        try (var fixture = withoutRule(remote)) {
            submitted(fixture, selfApproved);
            performed(perform(fixture, AUTHOR, selfApproved, "approve"));
        }
        String ruled = configuration("ruled", PER_DOCUMENT, FourEyesTest.DISTINCT);
        String reported = line(remote, selfApproved, "SAME_PERSON approve");
        Path tag = remote.repository().getDirectory().toPath().resolve(StoreReferences.version(selfApproved, 1));
        boolean loose = Files.isRegularFile(tag);

        var whole = run(gitDir(remote), ruled, ALIAS);
        // an empty reference file, as a crash or a full disk leaves it: JGit lists it as no reference
        Files.writeString(tag, "");
        var damaged = run(gitDir(remote), ruled, ALIAS);

        assertAll(
                () -> assertTrue(loose, "the tag of the version is a loose reference of the repository"),
                () -> assertEquals(new Ran(VerifyFourEyes.SAME_PERSON, List.of(reported), List.of()), whole,
                        "the version its submitter approved is reported while its tag is listed"),
                () -> assertEquals(new Ran(VerifyFourEyes.FAILED, List.of(),
                                List.of("FAILED read: de.cuioss.git.document.core.ReferenceListingException")), damaged,
                        "a failure of the read, not a run that passes over the version"));
    }

    @Test
    @DisplayName("GDR-FORMS-20: a usage error and a non-success end the run with one line and the exit code 2")
    void usageAndFailures(@Remote LocalRemote remote) throws Exception {
        var main = seedMain(remote);
        String gitDir = gitDir(remote);
        String ruled = configuration("ruled", PER_DOCUMENT, FourEyesTest.DISTINCT);
        var usage = new Ran(VerifyFourEyes.FAILED, List.of(), List.of(VerifyFourEyes.USAGE));
        var notACommit = new Ran(VerifyFourEyes.FAILED, List.of(), List.of(VerifyFourEyes.NOT_A_COMMIT));
        String tree = "4b825dc642cb6eb9a060e54bf8d69288fbee4904";

        assertAll(
                () -> assertEquals(usage, run(gitDir, ruled), "too few"),
                () -> assertEquals(new Ran(VerifyFourEyes.FAILED, List.of(), List.of(PathOption.NOT_A_PATH)),
                        run(PathOption.NAME, "a//b", gitDir, ruled, ALIAS), "a path that is none, not named"),
                () -> assertEquals(new Ran(VerifyFourEyes.FAILED, List.of(), List.of(PathOption.NOT_A_PATH)),
                        run(PathOption.NAME, "isms", PathOption.NAME, "a//b", gitDir, ruled, ALIAS),
                        "a second path that is none"),
                () -> assertEquals(new Ran(VerifyFourEyes.FAILED, List.of(), List.of(PathOption.NOT_A_PATH)),
                        run(PathOption.NAME, "isms", PathOption.NAME), "the option without a value"),
                () -> assertEquals(usage, run(gitDir, ruled, ALIAS, "more"), "too many"),
                () -> assertEquals(usage, run("--until", main.name(), gitDir, ruled, ALIAS), "an unknown option"),
                () -> assertEquals(usage, run(VerifyFourEyes.SINCE, gitDir, ruled, ALIAS), "an option without a value"),
                () -> assertEquals(notACommit, run(VerifyFourEyes.SINCE, "main", gitDir, ruled, ALIAS),
                        "a name instead of a full id"),
                () -> assertEquals(notACommit, run(VerifyFourEyes.SINCE, "0".repeat(40), gitDir, ruled, ALIAS),
                        "an id the repository does not hold"),
                () -> assertEquals(notACommit, run(VerifyFourEyes.SINCE, tree, gitDir, ruled, ALIAS),
                        "an id that names no commit"),
                () -> assertEquals(new Ran(VerifyFourEyes.FAILED, List.of(), List.of(VerifyOutput.INVALID_PATH)),
                        run("a\0b", ruled, ALIAS), "a git directory that is no path"),
                () -> assertEquals(new Ran(VerifyFourEyes.FAILED, List.of(), List.of(VerifyOutput.NOT_A_REPOSITORY)),
                        run(temp.resolve("absent").toString(), ruled, ALIAS), "a directory that holds no repository"),
                () -> assertEquals(new Ran(VerifyFourEyes.FAILED, List.of(), List.of("MALFORMED "
                        + ListDocuments.NO_KIND)), run(gitDir, ruled, "unknown"), "an alias without a kind"),
                () -> assertEquals(new Ran(VerifyFourEyes.DISTINCT, List.of(), List.of()),
                        run(VerifyFourEyes.SINCE, main.name(), gitDir, ruled, ALIAS),
                        "a repository without versions"));
    }
}
