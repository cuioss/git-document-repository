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
import static de.cuioss.git.document.forms.DocumentTransitionsTest.commit;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.data;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.defined;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.directory;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.document;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.numbered;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.schema;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.seedMain;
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

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;


import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.forms.DocumentTransitionsTest.Fixture;
import de.cuioss.git.document.forms.DocumentTransitionsTest.TestSigning;
import de.cuioss.git.document.store.DocumentCollection;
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

    /** A configuration directory of a name with the kinds and the workflow, below the real path of the directory. */
    private String configuration(String name, String kinds, String workflow) throws IOException {
        Path directory = temp.toRealPath().resolve(name);
        Files.createDirectories(directory.resolve("schemas"));
        Files.createDirectories(directory.resolve("workflows"));
        Files.writeString(directory.resolve(KindConfiguration.FILE), kinds);
        Files.writeString(directory.resolve("schemas/item.schema.json"), DocumentTransitionsTest.SCHEMA);
        Files.writeString(directory.resolve("workflows/approval.yaml"), workflow);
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
        Files.writeString(Path.of(withoutRule, "workflows/plain.yaml"), WORKFLOW);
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
        var collection = value(DocumentCollection.of(COLLECTION, DocumentCollection.Kind.NUMBERED));
        var selfApproved = new DocumentKey(collection, "R-001");
        var approvedByAnother = new DocumentKey(collection, "R-002");
        var definition = defined(numbered(), schema(), IntegrityFixtures.workflow(WORKFLOW), null);
        try (var fixture = DocumentTransitionsTest.open(temp, remote, definition,
                     new TestSigning(Integer.MAX_VALUE))) {
            for (DocumentKey key : List.of(selfApproved, approvedByAnother)) {
                performed(fixture.perform(AUTHOR, ATTESTATION, key, "submit", List.of(new GitTreeEdit.Put(
                        COLLECTION + "/" + key.id() + "/document.yaml", data("An entry", "owner", null)))));
            }
            performed(perform(fixture, AUTHOR, selfApproved, "approve"));
            performed(perform(fixture, REVIEWER, approvedByAnother, "approve"));
        }

        var ran = run(gitDir(remote), configuration("numbered", NUMBERED, FourEyesTest.DISTINCT), ALIAS);

        assertEquals(new Ran(VerifyFourEyes.SAME_PERSON, List.of(line(remote, selfApproved, "SAME_PERSON approve")),
                List.of()), ran, "the entry its submitter approved, not the one another person approved");
    }

    @Test
    @DisplayName("GDR-FORMS-20: a version commit that names no transition of the workflow is reported as not checked")
    void versionWithoutTransitionIsNotChecked(@Remote LocalRemote remote) throws Exception {
        var main = seedMain(remote);
        var key = document();
        commit(remote.repository(), StoreReferences.version(key, 1),
                Map.of(directory(key) + DocumentLayout.DOCUMENT_FILE, data("First", "owner", "approved")), main);
        var unknown = document();
        DocumentTransitionsTest.savedThrough(remote.repository(), StoreReferences.version(unknown, 1), "sign-off",
                Map.of(directory(unknown) + DocumentLayout.DOCUMENT_FILE, data("First", "owner", "approved")), main);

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
        var main = seedMain(remote);
        var key = document();
        // the second line of the transition is one more trailer of the version commit
        DocumentTransitionsTest.savedBy(remote.repository(), StoreReferences.version(key, 1),
                new DocumentTransitionsTest.Performed("p-third", "release\nSource-Commit: not-an-id"),
                Map.of(directory(key) + DocumentLayout.DOCUMENT_FILE, data("First", "owner", "released")), main);

        var ran = run(gitDir(remote), configuration("ruled", PER_DOCUMENT, FourEyesTest.DISTINCT), ALIAS);

        assertEquals(new Ran(VerifyFourEyes.FAILED, List.of(),
                        List.of("FAILED read: org.eclipse.jgit.errors.CorruptObjectException")), ran,
                "a failure of the read, not a version that breaks the rule");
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
                () -> assertEquals(VerifyFourEyes.DISTINCT, run(PathOption.NAME, "isms", gitDir, ruled, ALIAS).code(),
                        "a path of the alias"),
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
