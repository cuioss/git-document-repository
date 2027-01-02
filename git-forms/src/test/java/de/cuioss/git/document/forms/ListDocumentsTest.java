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

import static de.cuioss.git.document.forms.DocumentTransitionsTest.bytes;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.commit;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;


import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.testing.GitGenerators;
import de.cuioss.git.document.testing.LocalRepository;
import de.cuioss.git.document.testing.MalformedObjects;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.TestLoggerFactory;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.RefUpdate;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.lib.TreeFormatter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The main class that lists the documents and entries of a repository (GDR-FORMS-16) through
 * {@link ListDocuments#run}, against a local repository that holds a per-document and a numbered kind and a
 * configuration directory with their {@code kinds.yaml}, schemas and workflows.
 * <p>
 * The configuration, the keys, the times and the printed lines are literals, being the contract of the tool; the two
 * ULIDs are fixed so that the times they encode are known. The name of a document is generated, being a value the tool
 * only carries.
 */
@EnableGeneratorController
@DisplayName("ListDocuments (GDR-FORMS-16)")
@EnableTestLogger(rootLevel = TestLogLevel.DEBUG)
class ListDocumentsTest {

    /** The alias the kinds of the listed repository are configured for. */
    private static final String ALIAS = "register";

    /** Two kinds of the listed repository, and one of another repository whose files do not exist. */
    private static final String KINDS = """
            kinds:
              - id: assessment
                repository: register
                collection: assessments
                schema: schemas/assessment.schema.json
                template: templates/assessment.adoc.tpl
                workflow: workflows/approval.cwf
              - id: risk
                repository: register
                collection: risks
                schema: schemas/risk.schema.json
                workflow: workflows/risk.cwf
                numbering: { prefix: R-, digits: 3 }
              - id: memo
                repository: archive
                collection: memos
                schema: schemas/memo.schema.json
                template: templates/memo.adoc.tpl
                workflow: workflows/memo.cwf
            """;

    /** The schema of the per-document kind, whose property {@code subject} is its name field. */
    private static final String ASSESSMENT_SCHEMA = """
            {"$schema": "https://json-schema.org/draft/2020-12/schema", "type": "object",
             "properties": {"subject": {"type": "string", "gdr-title": true}, "owner": {"type": "string"}}}
            """;

    /** The schema of the numbered kind, which has no name field. */
    private static final String RISK_SCHEMA = """
            {"$schema": "https://json-schema.org/draft/2020-12/schema", "type": "object",
             "properties": {"subject": {"type": "string"}}}
            """;

    /** The unit of the per-document kind. */
    private static final String APPROVAL = TestWorkflow.text("""
            start draft

            state draft
                link next submit [noop] ()
                    mechanism save
                    do doc.perform
                        performed -> review

            state review
                link next approve [noop] ()
                    mechanism finalize
                    do doc.perform
                        performed -> approved

            state approved terminal done success
            """);

    /** The unit of the numbered kind. */
    private static final String RISK_WORKFLOW = TestWorkflow.text("""
            start open

            state open
                link next close [noop] ()
                    mechanism save
                    do doc.perform
                        performed -> closed

            state closed terminal done success
            """);

    /** The path of the status of the document or entry whose file lies at a path. */
    private static String status(String documentPath) {
        return TestWorkflow.statusPath(documentPath);
    }

    /** A ULID whose first ten characters encode 2016-07-30T23:54:10.259Z, the example of the ULID specification. */
    private static final String FIRST = "01ARZ3NDEKTSV4RRFFQ69G5FAV";

    /** A ULID whose first ten characters encode 2024-06-08T23:41:42.739Z. */
    private static final String SECOND = "01HZX3NDEKTSV4RRFFQ69G5FAV";

    private static final String FIRST_PATH = "assessments/" + FIRST + "/document.yaml";
    private static final String SECOND_PATH = "assessments/" + SECOND + "/document.yaml";
    private static final String FIRST_BRANCH = "refs/heads/assessments/" + FIRST;
    private static final String RISKS = "refs/heads/risks";

    /** The time of the commit that added the first entry of the numbered kind. */
    private static final Instant FIRST_ENTRY = Instant.parse("2026-03-04T05:06:07Z");

    /** The time of the commit that added the second entry and changed the first. */
    private static final Instant SECOND_ENTRY = Instant.parse("2026-05-06T07:08:09Z");

    @TempDir
    Path temp;

    /** What a run printed and returned. */
    private record Ran(int code, String out, String err) {

        List<String> lines() {
            return out.lines().toList();
        }

        List<String> diagnostics() {
            return err.lines().toList();
        }
    }

    private static Ran run(String... args) {
        var out = new ByteArrayOutputStream();
        var err = new ByteArrayOutputStream();
        int code;
        try (var outStream = new PrintStream(out, true, StandardCharsets.UTF_8);
             var errStream = new PrintStream(err, true, StandardCharsets.UTF_8)) {
            code = ListDocuments.run(args, outStream, errStream);
        }
        return new Ran(code, out.toString(StandardCharsets.UTF_8), err.toString(StandardCharsets.UTF_8));
    }

    private static String line(String... columns) {
        return String.join("\t", columns);
    }

    private static PersonIdent at(Instant time) {
        return new PersonIdent("fixture", "", time, ZoneOffset.UTC);
    }

    /**
     * The configuration directory, below the real path of the temporary directory: the tool refuses a file reached
     * through a symbolic link below the configuration directory, and takes the directory itself as given.
     */
    private Path configuration() throws IOException {
        return configuration("configuration", ASSESSMENT_SCHEMA, RISK_WORKFLOW);
    }

    /** A configuration directory of a name with the schema of the first kind and the workflow of the second. */
    private Path configuration(String name, String assessmentSchema, String riskWorkflow) throws IOException {
        Path directory = temp.toRealPath().resolve(name);
        if (Files.notExists(directory)) {
            Files.createDirectories(directory.resolve("schemas"));
            Files.createDirectories(directory.resolve("workflows"));
            Files.writeString(directory.resolve(KindConfiguration.FILE), KINDS);
            Files.writeString(directory.resolve("schemas/assessment.schema.json"), assessmentSchema);
            Files.writeString(directory.resolve("schemas/risk.schema.json"), RISK_SCHEMA);
            Files.writeString(directory.resolve("workflows/approval.cwf"), APPROVAL);
            Files.writeString(directory.resolve("workflows/risk.cwf"), riskWorkflow);
        }
        return directory;
    }

    private Ran list(Repository repository, String... options) throws IOException {
        List<String> args = new ArrayList<>(List.of(options));
        args.addAll(List.of(repository.getDirectory().toString(), configuration().toString(), ALIAS));
        return run(args.toArray(String[]::new));
    }

    /**
     * The fixture repository: a document on its own branch with an older state on {@code main}, a document on
     * {@code main} only that records neither kind nor state, and two entries of the numbered kind on its collection
     * branch, the first added by an earlier commit than the second.
     *
     * @param name the name of the first document
     */
    private static void fixture(Repository repository, String name) {
        commit(repository, StoreReferences.MAIN, Map.of(
                "README.adoc", bytes("= Register\n"),
                FIRST_PATH, bytes("subject: " + name + "\ngdr:\n  kind: assessment\n"),
                status(FIRST_PATH), TestWorkflow.status("draft"),
                SECOND_PATH, bytes("owner: p-7f3a2c\n"),
                "assessments/" + SECOND + "/report.adoc", bytes("= Report\n")));
        commit(repository, FIRST_BRANCH, Map.of(
                FIRST_PATH, bytes("subject: " + name + "\ngdr:\n  kind: assessment\n"),
                status(FIRST_PATH), TestWorkflow.status("review")));
        ObjectId first = commit(repository, RISKS, at(FIRST_ENTRY), Map.of(
                "risks/.counter", bytes("1\n"),
                "risks/R-001/document.yaml", bytes("subject: " + name + "\ngdr:\n  kind: risk\n"),
                status("risks/R-001/document.yaml"), TestWorkflow.status("open")));
        commit(repository, RISKS, at(SECOND_ENTRY), Map.of(
                "risks/.counter", bytes("2\n"),
                "risks/R-001/document.yaml", bytes("subject: " + name + "\ngdr:\n  kind: risk\n"),
                status("risks/R-001/document.yaml"), TestWorkflow.status("closed"),
                "risks/R-002/document.yaml", bytes("gdr:\n  kind: risk\n")), first);
    }

    /** Every reference of the repository with the object it points at. */
    private static Map<String, String> references(Repository repository) throws IOException {
        Map<String, String> references = new TreeMap<>();
        for (Ref ref : repository.getRefDatabase().getRefs()) {
            references.put(ref.getName(), String.valueOf(ref.getObjectId()));
        }
        return references;
    }

    /** Every file below the git directory. */
    private static List<String> files(Repository repository) throws IOException {
        try (Stream<Path> paths = Files.walk(repository.getDirectory().toPath())) {
            return paths.filter(Files::isRegularFile).map(Path::toString).sorted().toList();
        }
    }

    @Test
    @DisplayName("GDR-FORMS-16: one line per document and entry of a per-document and a numbered kind")
    void listsBothKinds(@LocalRepository Repository repository) throws Exception {
        fixture(repository, GitGenerators.distinctTexts().next());

        var ran = list(repository);

        assertAll(
                () -> assertEquals(List.of(
                                line("assessments/" + FIRST, "2016-07-30T23:54:10Z", "assessment", "review", "-"),
                                line("assessments/" + SECOND, "2024-06-08T23:41:42Z", "assessment", "draft", "-"),
                                line("risks/R-001", "2026-03-04T05:06:07Z", "risk", "closed", "-"),
                                line("risks/R-002", "2026-05-06T07:08:09Z", "risk", "open", "-")), ran.lines(),
                        "key, creation time in UTC, kind, state and no name: the file of the branch before that of"
                                + " main, the initial state for a file without one, the first commit of an entry"),
                () -> assertEquals("", ran.err(), "no diagnostic"),
                () -> assertEquals(ListDocuments.LISTED, ran.code(), "the exit code"));
    }

    @Test
    @DisplayName("GDR-FORMS-23: with --path the documents and entries below the path of the alias are listed")
    void listsBelowAPath(@LocalRepository Repository repository) throws Exception {
        commit(repository, StoreReferences.MAIN, Map.of(
                "isms/" + FIRST_PATH, bytes("gdr:\n  kind: assessment\n")));
        commit(repository, FIRST_BRANCH, Map.of(
                "isms/" + FIRST_PATH, bytes("gdr:\n  kind: assessment\n"),
                status("isms/" + FIRST_PATH), TestWorkflow.status("review")));
        commit(repository, RISKS, at(FIRST_ENTRY), Map.of(
                "isms/risks/R-001/document.yaml", bytes("gdr:\n  kind: risk\n")));

        var below = list(repository, PathOption.NAME, "isms");
        var named = list(repository, PathOption.NAME, "isms", ListDocuments.NAMES);
        var root = list(repository);
        var invalid = list(repository, PathOption.NAME, "Isms");
        var missing = run(PathOption.NAME);

        assertAll(
                () -> assertEquals(List.of(
                                line("assessments/" + FIRST, "2016-07-30T23:54:10Z", "assessment", "review", "-"),
                                line("risks/R-001", "2026-03-04T05:06:07Z", "risk", "open", "-")), below.lines(),
                        "the keys as at the root, the files read below the path"),
                () -> assertEquals(ListDocuments.LISTED, below.code(), "the exit code"),
                () -> assertEquals(below.lines(), named.lines(), "the option stands before --names"),
                () -> assertEquals(List.of(), root.lines(), "the root holds none of them"),
                () -> assertEquals(new Ran(ListDocuments.FAILED, "", PathOption.NOT_A_PATH + System.lineSeparator()),
                        invalid, "a value that is no path, not named"),
                () -> assertEquals(ListDocuments.FAILED, missing.code(), "the option without a value"));
    }

    @Test
    @DisplayName("GDR-FORMS-16: a kind whose collection the store reserves ends the run as MALFORMED, not named")
    void reservedCollection(@LocalRepository Repository repository) throws Exception {
        Path directory = configuration("reserved", ASSESSMENT_SCHEMA, RISK_WORKFLOW);
        Files.writeString(directory.resolve(KindConfiguration.FILE),
                KINDS.replace("collection: risks", "collection: main"));

        var ran = run(repository.getDirectory().toString(), directory.toString(), ALIAS);

        assertEquals(new Ran(ListDocuments.FAILED, "", "MALFORMED " + ListDocuments.NO_COLLECTION + "\n"), ran,
                "a result, no exception");
    }

    @Test
    @DisplayName("GDR-FORMS-21: a name the schema marks as personal data is not printed, also not with --names")
    void markedNameIsNotPrinted(@LocalRepository Repository repository) throws Exception {
        String name = GitGenerators.distinctTexts().next();
        fixture(repository, name);
        Path marked = configuration("marked", ASSESSMENT_SCHEMA.replace("\"gdr-title\": true",
                "\"gdr-title\": true, \"gdr-personal\": true"), RISK_WORKFLOW);

        var shown = list(repository, ListDocuments.NAMES);
        var ran = run(ListDocuments.NAMES, repository.getDirectory().toString(), marked.toString(), ALIAS);

        assertAll(
                () -> assertTrue(shown.out().contains(name), "a name without the mark is printed"),
                () -> assertEquals(ListDocuments.LISTED, ran.code(), "every document is listed"),
                () -> assertEquals(shown.lines().size(), ran.lines().size(), "the marked one as well"),
                () -> assertTrue(ran.lines().stream().allMatch(line -> line.endsWith("\t" + ListDocuments.NONE)),
                        "without a name"),
                () -> assertFalse((ran.out() + ran.err()).contains(name), "printed nowhere"));
    }

    @Test
    @DisplayName("GDR-FORMS-16, GDR-NFR-3: the name is printed with --names only, to standard output, and never logged")
    void namesOnlyWithTheFlag(@LocalRepository Repository repository) throws Exception {
        var name = GitGenerators.distinctTexts().next();
        fixture(repository, name);

        var without = list(repository);
        var with = list(repository, ListDocuments.NAMES);

        assertAll(
                () -> assertFalse(without.out().contains(name), "without the option the name is not printed"),
                () -> assertEquals(List.of(
                                line("assessments/" + FIRST, "2016-07-30T23:54:10Z", "assessment", "review", name),
                                line("assessments/" + SECOND, "2024-06-08T23:41:42Z", "assessment", "draft", "-"),
                                line("risks/R-001", "2026-03-04T05:06:07Z", "risk", "closed", "-"),
                                line("risks/R-002", "2026-05-06T07:08:09Z", "risk", "open", "-")), with.lines(),
                        "the name of the document that has one; none for a document without the field and for a"
                                + " kind without a name field, whatever its property of the same name holds"),
                () -> assertEquals("", without.err() + with.err(), "standard error carries no name"),
                () -> assertFalse(TestLoggerFactory.getTestHandler().getRecords().isEmpty(), "the runs logged"),
                () -> assertAll(List.copyOf(TestLoggerFactory.getTestHandler().getRecords()).stream()
                        .map(logged -> () -> assertFalse(String.valueOf(logged.getMessage()).contains(name)
                                || Arrays.toString(logged.getParameters()).contains(name), "no log record"))));
    }

    @Test
    @DisplayName("GDR-FORMS-16: a name is printed on one line")
    void nameOnOneLine(@LocalRepository Repository repository) throws Exception {
        commit(repository, FIRST_BRANCH, Map.of(FIRST_PATH, bytes("subject: \"first\\nsecond\\tthird\"\n")));

        var ran = list(repository, ListDocuments.NAMES);

        assertEquals(List.of(line("assessments/" + FIRST, "2016-07-30T23:54:10Z", "assessment", "draft",
                "first\\u000asecond\\u0009third")), ran.lines(), "a line feed and a tabulator are escaped");
    }

    @Test
    @DisplayName("GDR-FORMS-16: a format character of a name is escaped")
    void invisibleCharactersOfAName(@LocalRepository Repository repository) throws Exception {
        commit(repository, FIRST_BRANCH, Map.of(FIRST_PATH, bytes("subject: \"first\\u202Esecond\\u200B\"\n")));

        var ran = list(repository, ListDocuments.NAMES);

        assertEquals(List.of(line("assessments/" + FIRST, "2016-07-30T23:54:10Z", "assessment", "draft",
                "first\\u202esecond\\u200b")), ran.lines(), "an override of the direction and a zero width space");
    }

    @Test
    @DisplayName("GDR-FORMS-16: the listing writes nothing into the repository")
    void writesNothing(@LocalRepository Repository repository) throws Exception {
        fixture(repository, GitGenerators.distinctTexts().next());
        var references = references(repository);
        var files = files(repository);

        var ran = list(repository, ListDocuments.NAMES);

        assertAll(
                () -> assertEquals(ListDocuments.LISTED, ran.code(), "listed"),
                () -> assertEquals(references, references(repository), "no reference created or moved"),
                () -> assertEquals(files, files(repository), "no object, index or other file written"));
    }

    @Test
    @DisplayName("GDR-FORMS-5, GDR-FORMS-16: a document whose status names a state the unit does not have is listed"
            + " with the state of its status")
    void stateTheUnitDoesNotHave(@LocalRepository Repository repository) throws Exception {
        var name = GitGenerators.distinctTexts().next();
        commit(repository, StoreReferences.MAIN, Map.of(
                FIRST_PATH, bytes("subject: " + name + "\ngdr:\n  kind: assessment\n"),
                status(FIRST_PATH), TestWorkflow.status("retired")));

        var ran = list(repository, ListDocuments.NAMES);

        assertAll(
                () -> assertEquals(List.of(line("assessments/" + FIRST, "2016-07-30T23:54:10Z", "assessment",
                        "retired", name)), ran.lines(), "listed with the state the status names"),
                () -> assertEquals(List.of(), ran.diagnostics(), "no diagnostic"));
    }

    @Test
    @DisplayName("GDR-FORMS-5, GDR-FORMS-16: an entry whose status names a state the unit declares a migration for is"
            + " listed with the state the migration leads to")
    void stateTheUnitMigrates(@LocalRepository Repository repository) throws Exception {
        String migrating = TestWorkflow.text("""
                start open
                migrate pending -> open

                state open
                    link next close [noop] ()
                        mechanism save
                        do doc.perform
                            performed -> closed

                state closed terminal done success
                """);
        commit(repository, RISKS, at(FIRST_ENTRY), Map.of(
                "risks/.counter", bytes("1\n"),
                "risks/R-001/document.yaml", bytes("gdr:\n  kind: risk\n"),
                status("risks/R-001/document.yaml"), TestWorkflow.status("pending")));

        var ran = run(repository.getDirectory().toString(),
                configuration("migrating", ASSESSMENT_SCHEMA, migrating).toString(), ALIAS);

        assertAll(
                () -> assertEquals(List.of(line("risks/R-001", "2026-03-04T05:06:07Z", "risk", "open", "-")),
                        ran.lines(), "listed with the state the migration leads to"),
                () -> assertEquals(List.of(), ran.diagnostics(), "no diagnostic"),
                () -> assertEquals(ListDocuments.LISTED, ran.code(), "the exit code"));
    }

    @Test
    @DisplayName("GDR-FORMS-5, GDR-FORMS-16: a document whose status is above its bound is reported by the path of"
            + " the status and left out")
    void statusAboveItsBound(@LocalRepository Repository repository) throws Exception {
        byte[] large = new byte[DocumentStatus.MAX_BYTES + 1];
        Arrays.fill(large, (byte) ' ');
        commit(repository, StoreReferences.MAIN, Map.of(
                FIRST_PATH, bytes("gdr:\n  kind: assessment\n"),
                status(FIRST_PATH), large));

        var ran = list(repository);

        assertAll(
                () -> assertEquals(List.of(), ran.lines(), "not listed"),
                () -> assertEquals(List.of("MALFORMED " + status(FIRST_PATH) + ": too large, more than "
                                + DocumentStatus.MAX_BYTES + " bytes"), ran.diagnostics(),
                        "the path of the status and its bound"),
                () -> assertEquals(ListDocuments.UNREADABLE, ran.code(), "the exit code"));
    }

    @Test
    @DisplayName("GDR-FORMS-15, GDR-FORMS-16: a document that cannot be read is reported and left out, the others listed")
    void unreadableDocumentsAreReported(@LocalRepository Repository repository) throws Exception {
        var name = GitGenerators.distinctTexts().next();
        String otherKind = "assessments/01HZX3NDEKTSV4RRFFQ69G5FA0/document.yaml";
        String noYaml = "assessments/01HZX3NDEKTSV4RRFFQ69G5FA1/document.yaml";
        String noState = "assessments/01HZX3NDEKTSV4RRFFQ69G5FA2/document.yaml";
        String tooLarge = "assessments/01HZX3NDEKTSV4RRFFQ69G5FA3/document.yaml";
        String noStatus = "assessments/01HZX3NDEKTSV4RRFFQ69G5FA4/document.yaml";
        byte[] large = new byte[OutputCheck.MAX_FILE_BYTES + 1];
        Arrays.fill(large, (byte) 'a');
        Map<String, byte[]> files = new LinkedHashMap<>();
        files.put(FIRST_PATH, bytes("subject: " + name + "\ngdr:\n  kind: assessment\n"));
        files.put(status(FIRST_PATH), TestWorkflow.status("review"));
        files.put(otherKind, bytes("subject: " + name + "\ngdr:\n  kind: risk\n"));
        files.put(noYaml, bytes("subject: [" + name + "\n"));
        files.put(noState, bytes("subject: " + name + "\ngdr:\n  state: 7\n"));
        files.put(tooLarge, large);
        files.put(noStatus, bytes("subject: " + name + "\n"));
        files.put(status(noStatus), bytes("state: [" + name + "\n"));
        commit(repository, StoreReferences.MAIN, files);

        var ran = list(repository, ListDocuments.NAMES);

        assertAll(
                () -> assertEquals(List.of(line("assessments/" + FIRST, "2016-07-30T23:54:10Z", "assessment",
                        "review", name)), ran.lines(), "the readable document is listed"),
                () -> assertEquals(5, ran.diagnostics().size(), "one diagnostic per unreadable document"),
                () -> assertEquals("MALFORMED " + otherKind + ": gdr.kind: not the kind of the collection",
                        ran.diagnostics().getFirst(), "a document that records another kind"),
                () -> assertTrue(ran.diagnostics().get(1).startsWith("MALFORMED " + noYaml + ": "),
                        "a file that is no YAML"),
                () -> assertEquals("MALFORMED " + noState + ": " + DocumentStatus.NO_STATE,
                        ran.diagnostics().get(2), "a file that holds a state of its own"),
                () -> assertEquals("MALFORMED " + tooLarge + ": too large, more than " + OutputCheck.MAX_FILE_BYTES
                        + " bytes", ran.diagnostics().get(3), "a file above the limit of the store"),
                () -> assertTrue(ran.diagnostics().get(4).startsWith("MALFORMED " + status(noStatus) + ": "),
                        "a status that cannot be decoded, named by its path"),
                () -> assertFalse(ran.err().contains(name), "no diagnostic carries a value of a document"),
                () -> assertEquals(ListDocuments.UNREADABLE, ran.code(), "the exit code"));
    }

    @Test
    @DisplayName("GDR-FORMS-16: what is no document of a kind is not listed")
    void otherContentIsNotListed(@LocalRepository Repository repository) throws Exception {
        commit(repository, StoreReferences.MAIN, Map.of(
                "README.adoc", bytes("= Register\n"),
                "assessments/README.adoc", bytes("= Assessments\n"),
                "assessments/" + FIRST + "/report.adoc", bytes("= Report\n"),
                "assessments/own-id/document.yaml", bytes("owner: p-7f3a2c\n"),
                "memos/" + SECOND + "/document.yaml", bytes("owner: p-7f3a2c\n"),
                "risks/.counter", bytes("0\n")));
        commit(repository, "refs/heads/assessments/" + SECOND, Map.of("README.adoc", bytes("= Register\n")));
        commit(repository, "refs/heads/assessments/nested/" + SECOND,
                Map.of("assessments/nested/" + SECOND + "/document.yaml", bytes("owner: p\n")));
        commit(repository, "refs/heads/assessments/directory",
                Map.of("assessments/directory/document.yaml/inner.yaml", bytes("owner: p\n")));
        repository.updateRef("refs/heads/assessments/" + FIRST).link("refs/heads/unborn");
        commit(repository, "refs/drafts/p-7f3a2c/assessments/" + SECOND, Map.of(SECOND_PATH, bytes("owner: p\n")));

        var ran = list(repository);

        assertEquals(new Ran(ListDocuments.LISTED, line("assessments/own-id", "-", "assessment", "draft", "-")
                + "\n", ""), ran, "a directory without document.yaml, a branch without the file, a branch below"
                + " another name, a directory at the path of the file, a branch without a tip, a draft and the"
                + " collection of another repository are left out; an id that is no ULID has no time");
    }

    @Test
    @DisplayName("GDR-FORMS-16: the kinds are listed in the order of the configuration")
    void kindsInTheOrderOfTheConfiguration(@LocalRepository Repository repository) throws Exception {
        Path renamed = configuration("renamed", ASSESSMENT_SCHEMA, RISK_WORKFLOW);
        Files.writeString(renamed.resolve(KindConfiguration.FILE), KINDS.replace("collection: assessments",
                "collection: verdicts"));
        commit(repository, StoreReferences.MAIN, Map.of(
                "verdicts/" + FIRST + "/document.yaml", bytes("owner: p-7f3a2c\n"),
                "risks/R-001/document.yaml", bytes("gdr:\n  kind: risk\n")));

        var ran = run(repository.getDirectory().toString(), renamed.toString(), ALIAS);

        assertEquals(List.of("verdicts/" + FIRST, "risks/R-001"),
                ran.lines().stream().map(listed -> listed.substring(0, listed.indexOf('\t'))).toList(),
                "the first kind of the configuration first, although its collection sorts after the second");
    }

    @Test
    @DisplayName("GDR-FORMS-16: a repository without a document lists nothing")
    void emptyRepository(@LocalRepository Repository repository) throws Exception {
        var ran = list(repository);

        assertEquals(new Ran(ListDocuments.LISTED, "", ""), ran, "neither main nor a branch of a collection");
    }

    @Test
    @DisplayName("GDR-FORMS-16: exit code 2 for a usage error")
    void usage(@LocalRepository Repository repository) throws Exception {
        String gitDir = repository.getDirectory().toString();
        String configuration = configuration().toString();
        var usage = new Ran(ListDocuments.FAILED, "", ListDocuments.USAGE + "\n");

        assertAll(
                () -> assertEquals(usage, run(), "no argument"),
                () -> assertEquals(usage, run(gitDir, configuration), "too few"),
                () -> assertEquals(usage, run(gitDir, configuration, ALIAS, "more"), "too many"),
                () -> assertEquals(usage, run("--other", gitDir, configuration, ALIAS), "an unknown option"),
                () -> assertEquals(usage, run(gitDir, configuration, ALIAS, ListDocuments.NAMES),
                        "the option after the arguments"),
                () -> assertEquals(new Ran(ListDocuments.FAILED, "", "MALFORMED arguments: not a valid path\n"),
                        run("a\0b", configuration, ALIAS), "an argument that is no path"),
                () -> assertEquals(new Ran(ListDocuments.FAILED, "", "MALFORMED arguments: not a valid path\n"),
                        run(gitDir, "a\0b", ALIAS), "a configuration directory that is no path"));
    }

    @Test
    @DisplayName("GDR-FORMS-16: exit code 2 for a configuration or a repository that cannot be read")
    void failures(@LocalRepository Repository repository) throws Exception {
        fixture(repository, GitGenerators.distinctTexts().next());
        String gitDir = repository.getDirectory().toString();
        String configuration = configuration().toString();
        Path empty = Files.createDirectory(temp.toRealPath().resolve("empty"));
        String noSchema = configuration("no-schema", ASSESSMENT_SCHEMA.replace("\"gdr-title\": true",
                "\"gdr-title\": 7"), RISK_WORKFLOW).toString();
        var noWorkflow = run(gitDir, configuration("no-workflow", ASSESSMENT_SCHEMA,
                TestWorkflow.text("start missing\n")).toString(), ALIAS);

        assertAll(
                () -> assertEquals(new Ran(ListDocuments.FAILED, "", "NOT_A_REPOSITORY git-dir: not a repository\n"),
                        run(empty.toString(), configuration, ALIAS), "no repository"),
                () -> assertEquals(new Ran(ListDocuments.FAILED, "", "MALFORMED kinds.yaml: missing file\n"),
                        run(gitDir, empty.toString(), ALIAS), "no kinds.yaml"),
                () -> assertEquals(new Ran(ListDocuments.FAILED, "", "MALFORMED alias: no kind of this repository\n"),
                        run(gitDir, configuration, "unknown"), "an alias without a kind"),
                () -> assertEquals(new Ran(ListDocuments.FAILED, "",
                                "MALFORMED schemas/memo.schema.json: missing file\n"),
                        run(gitDir, configuration, "archive"), "a kind whose schema file is missing"),
                () -> assertEquals(new Ran(ListDocuments.FAILED, "",
                                "MALFORMED schemas/assessment.schema.json: gdr-title: not a boolean\n"),
                        run(gitDir, noSchema, ALIAS), "a schema the library does not accept"),
                () -> assertEquals(ListDocuments.FAILED, noWorkflow.code(), "a workflow the library does not accept"),
                () -> assertEquals("", noWorkflow.out(), "nothing listed"),
                () -> assertTrue(noWorkflow.err().startsWith("MALFORMED workflows/risk.cwf:"),
                        "the file of the unit and the place of the finding"));
    }

    @Test
    @DisplayName("GDR-FORMS-16: the configuration is read without a registry, an alias being any name of its form")
    void configurationWithoutRegistry(@LocalRepository Repository repository) throws Exception {
        String gitDir = repository.getDirectory().toString();
        Path noAlias = configuration("no-alias", ASSESSMENT_SCHEMA, RISK_WORKFLOW);
        Files.writeString(noAlias.resolve(KindConfiguration.FILE), KINDS.replace("repository: archive",
                "repository: Not_An_Alias"));
        Path shared = configuration("shared", ASSESSMENT_SCHEMA, RISK_WORKFLOW);
        Files.writeString(shared.resolve(KindConfiguration.FILE), KINDS.replace("collection: risks",
                "collection: assessments"));

        assertAll(
                () -> assertEquals(new Ran(ListDocuments.FAILED, "",
                                "MALFORMED kinds.yaml: kinds[2].repository: unknown alias\n"),
                        run(gitDir, noAlias.toString(), ALIAS), "a repository outside the form of an alias"),
                () -> assertEquals(new Ran(ListDocuments.FAILED, "", "MALFORMED kinds.yaml: kinds[1].collection:"
                                + " a collection another kind of the same repository uses\n"),
                        run(gitDir, shared.toString(), ALIAS), "two kinds of one alias with one collection"));
    }

    @Test
    @DisplayName("GDR-FORMS-16: a file of the configuration is never read through a symbolic link")
    void linkedConfigurationFile(@LocalRepository Repository repository) throws Exception {
        Path linked = configuration("linked", ASSESSMENT_SCHEMA, RISK_WORKFLOW);
        Files.delete(linked.resolve("workflows/risk.cwf"));
        assumeTrue(createLink(linked.resolve("workflows/risk.cwf"), linked.resolve("workflows/approval.cwf")),
                "the file system creates symbolic links");

        var ran = run(repository.getDirectory().toString(), linked.toString(), ALIAS);

        assertEquals(new Ran(ListDocuments.FAILED, "", "MALFORMED workflows/risk.cwf: a symbolic link, not read\n"),
                ran, "the reference is named, the file not read");
    }

    @Test
    @DisplayName("GDR-FORMS-16: the first commit of an entry is the one no other change precedes, whatever the clocks")
    void firstCommitOfAMergedHistoryWithSkewedClocks(@LocalRepository Repository repository) throws Exception {
        String path = "risks/R-001/document.yaml";
        byte[] added = bytes("subject: added\ngdr:\n  kind: risk\n");
        byte[] edited = bytes("subject: edited\ngdr:\n  kind: risk\n");
        byte[] closed = TestWorkflow.status("closed");
        ObjectId root = commit(repository, RISKS, at(Instant.parse("2026-03-03T00:00:00Z")), Map.of(path, added));
        ObjectId edit = commit(repository, RISKS, at(Instant.parse("2026-03-01T00:00:00Z")),
                Map.of(path, edited, status(path), closed), root);
        ObjectId other = commit(repository, RISKS, at(Instant.parse("2026-03-02T00:00:00Z")),
                Map.of(path, added, "risks/.counter", bytes("1\n")), root);
        commit(repository, RISKS, at(Instant.parse("2026-03-04T00:00:00Z")),
                Map.of(path, edited, status(path), closed, "risks/.counter", bytes("1\n")), edit, other);

        var ran = list(repository);

        assertEquals(new Ran(ListDocuments.LISTED, line("risks/R-001", "2026-03-03T00:00:00Z", "risk", "closed", "-")
                + "\n", ""), ran, "the time of the root commit that added the file, although the edit that follows it"
                + " carries an earlier commit time and a walk by commit time reaches it last");
    }

    @Test
    @DisplayName("GDR-FORMS-16: an entry is listed with the time of the oldest commit of a long history")
    void firstCommitOfALongHistory(@LocalRepository Repository repository) throws Exception {
        ObjectId parent = null;
        for (int number = 0; number <= 2 * Deadlines.FIRST_PAGE; number++) {
            Map<String, byte[]> files = Map.of("risks/R-001/document.yaml", bytes("subject: s" + number + "\n"));
            PersonIdent ident = at(FIRST_ENTRY.plusSeconds(60L * number));
            parent = parent == null ? commit(repository, RISKS, ident, files)
                    : commit(repository, RISKS, ident, files, parent);
        }

        var ran = list(repository);

        assertEquals(new Ran(ListDocuments.LISTED, line("risks/R-001", "2026-03-04T05:06:07Z", "risk", "open", "-")
                + "\n", ""), ran, "the first of 33 commits, read over three pages of the history");
    }

    @Test
    @DisplayName("GDR-FORMS-16: a symbolic link at the place of the file of a document is reported, not followed")
    void symbolicLinkInTheRepository(@LocalRepository Repository repository) throws Exception {
        ObjectId target;
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            target = inserter.insert(Constants.OBJ_BLOB, bytes("../other.yaml"));
            inserter.flush();
        }
        point(repository, StoreReferences.MAIN, MalformedObjects.commit(repository,
                tree(repository, "assessments", FIRST, FileMode.SYMLINK, target), "fixture"));

        var ran = list(repository);

        assertEquals(new Ran(ListDocuments.UNREADABLE, "", "MALFORMED " + FIRST_PATH + ": not a regular file\n"), ran,
                "the entry is named and left out");
    }

    @Test
    @DisplayName("GDR-FORMS-16: a file of a document whose blob the repository does not hold ends the run with exit code 2")
    void missingBlob(@LocalRepository Repository repository) throws Exception {
        ObjectId missing = ObjectId.fromString("0123456789abcdef0123456789abcdef01234567");
        point(repository, StoreReferences.MAIN, MalformedObjects.commit(repository,
                tree(repository, "assessments", FIRST, FileMode.REGULAR_FILE, missing), "fixture"));

        var ran = list(repository);

        assertEquals(new Ran(ListDocuments.FAILED, "", "FAILED read: org.eclipse.jgit.errors.MissingObjectException\n"),
                ran, "the exception class is named, nothing listed");
    }

    @Test
    @DisplayName("GDR-FORMS-16: a tip or a history JGit cannot parse ends the run with exit code 2")
    void unreadableCommits(@LocalRepository Repository tip, @LocalRepository Repository branch,
            @LocalRepository Repository history) throws Exception {
        MalformedObjects.writeLooseRef(tip, StoreReferences.MAIN, MalformedObjects.invalidTreeIdCommit(tip));
        MalformedObjects.writeLooseRef(branch, FIRST_BRANCH, MalformedObjects.invalidTreeIdCommit(branch));
        ObjectId content;
        try (ObjectInserter inserter = history.newObjectInserter()) {
            content = inserter.insert(Constants.OBJ_BLOB, bytes("gdr:\n  kind: risk\n"));
            inserter.flush();
        }
        ObjectId tree = tree(history, "risks", "R-001", FileMode.REGULAR_FILE, content);
        point(history, RISKS, MalformedObjects.commit(history, tree, "fixture",
                MalformedObjects.invalidTreeIdCommit(history)));

        var unreadableTip = list(tip);
        var unreadableBranch = list(branch);
        var unreadableHistory = list(history);

        assertAll(
                () -> assertEquals(new Ran(ListDocuments.FAILED, "", "FAILED CorruptObjectException\n"), unreadableTip,
                        "the tip of main is a commit whose tree line is no object id"),
                () -> assertEquals(new Ran(ListDocuments.FAILED, "",
                                "FAILED read: org.eclipse.jgit.errors.CorruptObjectException\n"), unreadableBranch,
                        "the tip of the branch of a document is such a commit"),
                () -> assertEquals(new Ran(ListDocuments.FAILED, "",
                                "FAILED read: org.eclipse.jgit.errors.CorruptObjectException\n"), unreadableHistory,
                        "the parent of the tip of the collection branch is such a commit"));
    }

    @Test
    @DisplayName("GDR-FORMS-16: a branch of a document whose reference file is no reference ends the run with exit"
            + " code 2")
    void branchThatIsNoReference(@LocalRepository Repository repository) throws Exception {
        fixture(repository, GitGenerators.distinctTexts().next());
        Path branch = repository.getDirectory().toPath().resolve(FIRST_BRANCH);
        boolean loose = Files.isRegularFile(branch);

        var listed = list(repository);
        // an empty reference file, as a crash or a full disk leaves it: JGit lists it as no reference
        Files.writeString(branch, "");
        var damaged = list(repository);

        assertAll(
                () -> assertTrue(loose, "the branch of the document is a loose reference of the repository"),
                () -> assertEquals(ListDocuments.LISTED, listed.code(), "the exit code while the branch is listed"),
                () -> assertTrue(listed.lines().contains(
                                line("assessments/" + FIRST, "2016-07-30T23:54:10Z", "assessment", "review", "-")),
                        "the document is listed with the state of its branch while the branch is listed"),
                () -> assertEquals(new Ran(ListDocuments.FAILED, "",
                                "FAILED read: de.cuioss.git.document.core.ReferenceListingException\n"), damaged,
                        "the exception class is named, nothing listed: not the older state of main"));
    }

    @Test
    @DisplayName("GDR-FORMS-16: a main whose reference file is no reference ends the run with exit code 2")
    void mainThatIsNoReference(@LocalRepository Repository repository) throws Exception {
        fixture(repository, GitGenerators.distinctTexts().next());
        Path main = repository.getDirectory().toPath().resolve(StoreReferences.MAIN);
        boolean loose = Files.isRegularFile(main);
        String tip = Files.readString(main);

        var listed = list(repository);
        // an empty reference file: JGit answers no reference of that name, as for a repository without main
        Files.writeString(main, "");
        var damaged = list(repository);
        Files.writeString(main, tip);
        var repaired = list(repository);

        assertAll(
                () -> assertTrue(loose, "main is a loose reference of the repository"),
                () -> assertEquals(ListDocuments.LISTED, listed.code(), "the exit code while main is read"),
                () -> assertEquals(new Ran(ListDocuments.FAILED, "",
                                "FAILED read: de.cuioss.git.document.core.ReferenceListingException\n"), damaged,
                        "the exception class is named, nothing listed: not the documents without those of main"),
                () -> assertEquals(listed, repaired, "the same list again once the file holds its id"));
    }

    @Test
    @DisplayName("GDR-FORMS-16: a commit above the bound of a tree in the history of a listed branch ends the run with exit code 2")
    void treeAboveTheBoundInTheHistory(@LocalRepository Repository repository) throws Exception {
        ObjectId content;
        ObjectId large;
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            content = inserter.insert(Constants.OBJ_BLOB, bytes("gdr:\n  kind: risk\n"));
            // 100 names on three levels below the collection: 1,010,100 entries, above the 200,000 of a tree
            var root = new TreeFormatter();
            root.append("risks", FileMode.TREE, MalformedObjects.repeatingTree(repository, 100, 3));
            large = inserter.insert(root);
            inserter.flush();
        }
        // the tip is within the bound, as after the commit that took the files away again
        point(repository, RISKS, MalformedObjects.commit(repository,
                tree(repository, "risks", "R-001", FileMode.REGULAR_FILE, content), "fixture",
                MalformedObjects.commit(repository, large, "fixture")));

        var ran = list(repository);

        assertEquals(new Ran(ListDocuments.FAILED, "",
                        "FAILED read: de.cuioss.git.document.core.TreeTooLargeException\n"), ran,
                "the exception class is named, nothing listed");
    }

    /** Writes the tree of a collection that holds one document or entry whose file is an entry of a mode and object. */
    private static ObjectId tree(Repository repository, String collection, String id, FileMode mode, ObjectId file)
            throws IOException {
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            var document = new TreeFormatter();
            document.append(DocumentLayout.DOCUMENT_FILE, mode, file);
            var documents = new TreeFormatter();
            documents.append(id, FileMode.TREE, inserter.insert(document));
            var root = new TreeFormatter();
            root.append(collection, FileMode.TREE, inserter.insert(documents));
            ObjectId tree = inserter.insert(root);
            inserter.flush();
            return tree;
        }
    }

    private static void point(Repository repository, String ref, ObjectId commit) throws IOException {
        RefUpdate update = repository.updateRef(ref);
        update.setNewObjectId(commit);
        update.update();
    }

    private static boolean createLink(Path link, Path target) {
        try {
            Files.createSymbolicLink(link, target);
            return true;
        } catch (IOException | UnsupportedOperationException | SecurityException _) {
            return false;
        }
    }
}
