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
import static de.cuioss.git.document.forms.IntegrityFixtures.approved;
import static de.cuioss.git.document.forms.IntegrityFixtures.onRevision;
import static de.cuioss.git.document.forms.IntegrityFixtures.perform;
import static de.cuioss.git.document.forms.IntegrityFixtures.performed;
import static de.cuioss.git.document.forms.IntegrityFixtures.submitted;
import static de.cuioss.git.document.forms.IntegrityFixtures.summary;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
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
import de.cuioss.git.document.store.Ulid;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.eclipse.jgit.lib.ObjectId;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The check of the versions of a repository against the review their workflow asks (GDR-FORMS-20), run against the
 * repository of a {@code git-testing} local remote: {@link VerifyFourEyes} applies the workflow of its configuration
 * directory and reports every version whose list of persons leaves out one who changed content, whose records name a
 * person who did not commit them, and whose revision fewer persons approved than the workflow asks, for a
 * per-document and a numbered kind; {@code --since} leaves out the versions up to a commit; a kind without approvals
 * is not read; and a usage error and a non-success end the run with one line.
 * <p>
 * The arguments, the lines and the exit codes are the contract and kept as literals; ULIDs are generated.
 */
@EnableGeneratorController
@DisplayName("VerifyFourEyes (GDR-FORMS-20)")
class VerifyFourEyesTest {

    private static final String ALIAS = "register";

    private static final String NO_VERSION_OF_ITEM = "INCOMPLETE item: no version to check";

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

    /** What a run found, without the line of its counts and the note on signatures ({@link PlacedFixtures}). */
    private static Ran run(String... args) {
        var ran = PlacedFixtures.fourEyes(args);
        return new Ran(ran.code(), ran.out(), ran.err());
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
    @DisplayName("GDR-FORMS-20: every version fewer persons approved than the workflow asks is reported; --since leaves"
            + " out the versions up to a commit")
    void reportsVersionsThatBreakTheRule(@Remote LocalRemote remote) throws Exception {
        seedMain(remote);
        var reviewed = document();
        var notApproved = document();
        String afterTheReviewed;
        try (var fixture = IntegrityFixtures.open(Files.createDirectories(temp.resolve("reviewed")), remote,
                     IntegrityFixtures.REVIEWED_ONCE)) {
            submitted(fixture, reviewed);
            approved(fixture, REVIEWER, reviewed);
            afterTheReviewed = Objects.requireNonNull(tip(remote.repository(), StoreReferences.MAIN)).name();
        }
        try (var fixture = withoutRule(remote)) {
            submitted(fixture, notApproved);
            performed(perform(fixture, REVIEWER, notApproved, "approve"));
        }
        String ruled = configuration("ruled", PER_DOCUMENT, IntegrityFixtures.REVIEWED_ONCE);
        String twoApprovals = configuration("two", PER_DOCUMENT, IntegrityFixtures.REVIEWED);
        String plain = configuration("plain", PER_DOCUMENT, WORKFLOW);
        String noApproval = configuration("none", PER_DOCUMENT,
                IntegrityFixtures.REVIEWED.replace("approvals = 2", "approvals = 0"));
        String head = Objects.requireNonNull(tip(remote.repository(), StoreReferences.MAIN)).name();
        var before = DocumentTransitionsTest.files(remote.repository(), StoreReferences.MAIN);

        var whole = run(gitDir(remote), ruled, ALIAS);
        var two = run(gitDir(remote), twoApprovals, ALIAS);
        var sinceTheReviewed = run(VerifyFourEyes.SINCE, afterTheReviewed, gitDir(remote), twoApprovals, ALIAS);
        var sinceHead = run(VerifyFourEyes.SINCE, head, gitDir(remote), ruled, ALIAS);
        var withoutRule = run(gitDir(remote), plain, ALIAS);
        var withoutApprovals = run(gitDir(remote), noApproval, ALIAS);

        String missing = line(remote, notApproved, "APPROVALS_MISSING approve");
        assertAll(
                () -> assertEquals(new Ran(VerifyFourEyes.SAME_PERSON, List.of(missing), List.of()), whole,
                        "the version nobody approved; no line names a person"),
                () -> assertEquals(new Ran(VerifyFourEyes.SAME_PERSON, sorted(missing,
                                line(remote, reviewed, "APPROVALS_MISSING finalize")), List.of()), two,
                        "one approval where the workflow asks two, in the order of the ids"),
                () -> assertEquals(new Ran(VerifyFourEyes.SAME_PERSON, List.of(missing), List.of()), sinceTheReviewed,
                        "only the version finalized after the commit"),
                () -> assertEquals(new Ran(VerifyFourEyes.DISTINCT, List.of(), List.of()), sinceHead,
                        "no version after the tip of main"),
                () -> assertEquals(new Ran(VerifyFourEyes.DISTINCT, List.of(), List.of()), withoutRule,
                        "a workflow without a review reports nothing"),
                () -> assertEquals(new Ran(VerifyFourEyes.DISTINCT, List.of(), List.of()), withoutApprovals,
                        "and so does one whose review asks no approval"),
                () -> assertEquals(before, DocumentTransitionsTest.files(remote.repository(), StoreReferences.MAIN),
                        "nothing written"));
    }

    /** Commits files onto the working branch of a document by hand, as whoever may push can. */
    private static void pushed(LocalRemote remote, Fixture fixture, DocumentKey key, Performed performed,
            Map<String, byte[]> changed) {
        pushed(remote, fixture, key, performed, changed, List.of());
    }

    private static void pushed(LocalRemote remote, Fixture fixture, DocumentKey key, Performed performed,
            Map<String, byte[]> changed, List<ObjectId> merged) {
        var target = StoreReferences.target(key);
        List<ObjectId> parents = new ArrayList<>(List.of(Objects.requireNonNull(tip(remote.repository(), target))));
        parents.addAll(merged);
        Map<String, byte[]> files = new LinkedHashMap<>();
        files(remote.repository(), target).forEach((path, content) -> files.put(path, bytes(content)));
        files.putAll(changed);
        savedBy(remote.repository(), target, performed, files, parents.toArray(ObjectId[]::new));
        value(fixture.writer().fetch());
    }

    private static String revision(Fixture fixture, DocumentKey key) {
        return Objects.requireNonNull(fixture.transitions().revision(key).value()).revision();
    }

    /** The file of an approval with its path. */
    private static Map<String, byte[]> approval(DocumentKey key, String by, String revision) {
        String id = Ulid.next();
        return Map.of(directory(key) + "gdr/reviews/" + id + ".yaml", ReviewRecords.encode(new ReviewRecord(id, by,
                Instant.parse("2026-12-01T09:00:00Z"), ReviewRecord.Verdict.APPROVAL, null, revision)));
    }

    @Test
    @DisplayName("GDR-FORMS-20: a version whose list leaves out a person who changed content is EDITOR_MISSING, and an"
            + " approval of that person does not count")
    void listThatLeavesOutAPerson(@Remote LocalRemote remote) throws Exception {
        seedMain(remote);
        var approvedByAnother = document();
        var approvedByTheEditor = document();
        try (var fixture = IntegrityFixtures.open(temp, remote, IntegrityFixtures.REVIEWED_ONCE)) {
            for (DocumentKey key : List.of(approvedByAnother, approvedByTheEditor)) {
                submitted(fixture, key);
                pushed(remote, fixture, key, new Performed("p-third", "save"),
                        Map.of(directory(key) + "narrative/summary.adoc", bytes("Changed past the library.\n")));
            }
            approved(fixture, REVIEWER, approvedByAnother);
            approved(fixture, THIRD, approvedByTheEditor);
        }

        var ran = run(gitDir(remote), configuration("ruled", PER_DOCUMENT, IntegrityFixtures.REVIEWED_ONCE), ALIAS);

        List<String> expected = new ArrayList<>(List.of(line(remote, approvedByTheEditor, "EDITOR_MISSING finalize"),
                line(remote, approvedByTheEditor, "APPROVALS_MISSING finalize")));
        expected.add(approvedByAnother.id().compareTo(approvedByTheEditor.id()) < 0 ? 0 : 2,
                line(remote, approvedByAnother, "EDITOR_MISSING finalize"));
        assertEquals(new Ran(VerifyFourEyes.SAME_PERSON, expected, List.of()), ran,
                "the commits say who changed content, whatever the list holds");
    }

    @Test
    @DisplayName("GDR-FORMS-20: a version with a record of a person whose commit did not bring it in is"
            + " REVIEWER_UNKNOWN, and the record does not count")
    void recordOfAPersonNoCommitNames(@Remote LocalRemote remote) throws Exception {
        seedMain(remote);
        var forged = document();
        var changed = document();
        try (var fixture = IntegrityFixtures.open(temp, remote, IntegrityFixtures.REVIEWED_ONCE)) {
            submitted(fixture, forged);
            pushed(remote, fixture, forged, new Performed("p-author", "approve"),
                    approval(forged, "p-reviewer", revision(fixture, forged)));
            performed(perform(fixture, AUTHOR, forged, "finalize"));
            submitted(fixture, changed);
            performed(onRevision(fixture, REVIEWER, changed, "approve"));
            performed(fixture.perform(AUTHOR, ATTESTATION, changed, "save", List.of(summary(changed, "Later.\n"))));
            // the author rewrites the approval of the reviewer to the revision of the later save
            String path = files(remote.repository(), StoreReferences.target(changed)).keySet().stream()
                    .filter(name -> name.startsWith(directory(changed) + "gdr/reviews/")).findFirst().orElseThrow();
            byte[] rewritten = approval(changed, "p-reviewer", revision(fixture, changed)).values().iterator().next();
            pushed(remote, fixture, changed, new Performed("p-author", "save"), Map.of(path, rewritten));
            performed(perform(fixture, AUTHOR, changed, "finalize"));
        }

        var ran = run(gitDir(remote), configuration("ruled", PER_DOCUMENT, IntegrityFixtures.REVIEWED_ONCE), ALIAS);

        List<String> expected = Stream.of(forged, changed).sorted(Comparator.comparing(DocumentKey::id))
                .flatMap(key -> Stream.of(line(remote, key, "REVIEWER_UNKNOWN finalize"),
                        line(remote, key, "APPROVALS_MISSING finalize"))).toList();
        assertEquals(new Ran(VerifyFourEyes.SAME_PERSON, expected, List.of()), ran,
                "an added record and one rewritten to another revision");
    }

    @Test
    @DisplayName("GDR-FORMS-20: an approval of another revision than the version holds does not count")
    void approvalOfAnotherRevision(@Remote LocalRemote remote) throws Exception {
        seedMain(remote);
        var key = document();
        String noApproval = IntegrityFixtures.REVIEWED.replace("approvals = 2", "approvals = 0");
        try (var fixture = IntegrityFixtures.open(temp, remote, noApproval)) {
            submitted(fixture, key);
            performed(onRevision(fixture, REVIEWER, key, "approve"));
            performed(fixture.perform(AUTHOR, ATTESTATION, key, "save", List.of(summary(key, "Later.\n"))));
            performed(onRevision(fixture, AUTHOR, key, "finalize"));
        }

        var ran = run(gitDir(remote), configuration("ruled", PER_DOCUMENT, IntegrityFixtures.REVIEWED_ONCE), ALIAS);

        assertEquals(new Ran(VerifyFourEyes.SAME_PERSON, List.of(line(remote, key, "APPROVALS_MISSING finalize")),
                List.of()), ran, "approved before the last save");
    }

    @Test
    @DisplayName("GDR-FORMS-20: a version with a request for changes of its revision is CHANGES_REQUESTED, one whose"
            + " record cannot be read is UNREADABLE")
    void requestedChangesAndUnreadableRecords(@Remote LocalRemote remote) throws Exception {
        seedMain(remote);
        var requested = document();
        var restored = document();
        var unreadable = document();
        try (var fixture = withoutRule(remote)) {
            for (DocumentKey key : List.of(requested, restored)) {
                submitted(fixture, key);
                String id = Ulid.next();
                String path = directory(key) + "gdr/reviews/" + id + ".yaml";
                var request = Map.of(path, ReviewRecords.encode(new ReviewRecord(id, "p-reviewer",
                        Instant.parse("2026-12-01T09:00:00Z"), ReviewRecord.Verdict.CHANGES, "Not yet.",
                        revision(fixture, key))));
                pushed(remote, fixture, key, new Performed("p-reviewer", "changes"), request);
                if (key.equals(restored)) {
                    without(remote, fixture, key, path);
                    pushed(remote, fixture, key, new Performed("p-reviewer", "changes"), request);
                }
                performed(perform(fixture, AUTHOR, key, "approve"));
            }
            submitted(fixture, unreadable);
            pushed(remote, fixture, unreadable, new Performed("p-reviewer", "approve"),
                    Map.of(directory(unreadable) + "gdr/reviews/" + Ulid.next() + ".yaml", bytes("by: [\n")));
            performed(perform(fixture, AUTHOR, unreadable, "approve"));
        }

        var ran = run(gitDir(remote), configuration("ruled", PER_DOCUMENT, IntegrityFixtures.REVIEWED_ONCE), ALIAS);

        assertAll(
                () -> assertEquals(VerifyFourEyes.SAME_PERSON, ran.code(), "the exit code"),
                () -> assertEquals(sorted(line(remote, requested, "CHANGES_REQUESTED approve"),
                        line(remote, restored, "REVIEWER_UNKNOWN approve"),
                        line(remote, restored, "CHANGES_REQUESTED approve"),
                        line(remote, unreadable, "UNREADABLE approve")), ran.out().stream().sorted().toList(),
                        "none is a sound version"));
    }

    @Test
    @DisplayName("GDR-FORMS-20: a request for changes that was removed or rewritten past the library is still found")
    void removedRequestForChanges(@Remote LocalRemote remote) throws Exception {
        seedMain(remote);
        var removed = document();
        var rewritten = document();
        var forged = document();
        try (var fixture = IntegrityFixtures.open(temp, remote, IntegrityFixtures.REVIEWED_ONCE)) {
            submitted(fixture, forged);
            performed(onRevision(fixture, REVIEWER, forged, "approve"));
            var invented = new ReviewRecord(Ulid.next(), "p-third", Instant.parse("2026-12-01T09:00:00Z"),
                    ReviewRecord.Verdict.CHANGES, null, revision(fixture, forged));
            pushed(remote, fixture, forged, new Performed("p-author", "changes"), Map.of(
                    directory(forged) + "gdr/reviews/" + invented.id() + ".yaml", ReviewRecords.encode(invented)));
            withoutRequest(remote, fixture, forged);
            performed(onRevision(fixture, AUTHOR, forged, "finalize"));
            for (DocumentKey key : List.of(removed, rewritten)) {
                submitted(fixture, key);
                performed(onRevision(fixture, REVIEWER, key, "approve"));
                performed(onRevision(fixture, THIRD, key, "changes"));
            }
            withoutRequest(remote, fixture, removed);
            var asked = request(fixture, rewritten);
            pushed(remote, fixture, rewritten, new Performed("p-third", "save"), Map.of(
                    ReviewRecords.path(rewritten.collection().name() + "/" + rewritten.id(), asked.id()),
                    ReviewRecords.encode(new ReviewRecord(asked.id(), asked.by(), asked.at(),
                            ReviewRecord.Verdict.APPROVAL, null, asked.revision()))));
            performed(onRevision(fixture, AUTHOR, removed, "finalize"));
            performed(onRevision(fixture, AUTHOR, rewritten, "finalize"));
        }

        var ran = run(gitDir(remote), configuration("ruled", PER_DOCUMENT, IntegrityFixtures.REVIEWED_ONCE), ALIAS);

        assertEquals(new Ran(VerifyFourEyes.SAME_PERSON, sorted(line(remote, removed, "CHANGES_REQUESTED finalize"),
                        line(remote, rewritten, "CHANGES_REQUESTED finalize")), List.of()), ran,
                "the commits hold the request, and none of a person who never made it");
    }

    /** Removes the one request for changes of a document on its branch, past the library. */
    private static void withoutRequest(LocalRemote remote, Fixture fixture, DocumentKey key) {
        without(remote, fixture, key, directory(key) + "gdr/reviews/" + request(fixture, key).id() + ".yaml");
    }

    /** Removes a file of a document on its branch, past the library. */
    private static void without(LocalRemote remote, Fixture fixture, DocumentKey key, String removed) {
        var target = StoreReferences.target(key);
        Map<String, byte[]> files = new LinkedHashMap<>();
        files(remote.repository(), target).forEach((path, content) -> files.put(path, bytes(content)));
        files.remove(removed);
        savedBy(remote.repository(), target, new Performed("p-author", "save"), files,
                Objects.requireNonNull(tip(remote.repository(), target)));
        value(fixture.writer().fetch());
    }

    @ParameterizedTest(name = "by a merge: {0}")
    @ValueSource(booleans = {false, true})
    @DisplayName("GDR-FORMS-20: an approval that was deleted and that another person brought back is REVIEWER_UNKNOWN and"
            + " does not count")
    void approvalBroughtBack(boolean merged, @Remote LocalRemote remote) throws Exception {
        seedMain(remote);
        var ofTheFormerVersion = document();
        var ofThisVersion = document();
        try (var fixture = IntegrityFixtures.open(temp, remote, IntegrityFixtures.REVIEWED_ONCE)) {
            submitted(fixture, ofTheFormerVersion);
            performed(onRevision(fixture, REVIEWER, ofTheFormerVersion, "approve"));
            var former = approvalOf(remote, ofTheFormerVersion);
            var formerCommit = approvedCommit(remote, ofTheFormerVersion);
            performed(onRevision(fixture, AUTHOR, ofTheFormerVersion, "finalize"));
            performed(perform(fixture, AUTHOR, ofTheFormerVersion, "save"));
            performed(perform(fixture, AUTHOR, ofTheFormerVersion, "submit"));
            broughtBack(remote, fixture, ofTheFormerVersion, former, merged ? formerCommit : null);
            performed(onRevision(fixture, AUTHOR, ofTheFormerVersion, "finalize"));

            submitted(fixture, ofThisVersion);
            performed(onRevision(fixture, REVIEWER, ofThisVersion, "approve"));
            var deleted = approvalOf(remote, ofThisVersion);
            var deletedCommit = approvedCommit(remote, ofThisVersion);
            without(remote, fixture, ofThisVersion, deleted.keySet().iterator().next());
            broughtBack(remote, fixture, ofThisVersion, deleted, merged ? deletedCommit : null);
            performed(onRevision(fixture, AUTHOR, ofThisVersion, "finalize"));
        }

        var ran = run(gitDir(remote), configuration("ruled", PER_DOCUMENT, IntegrityFixtures.REVIEWED_ONCE), ALIAS);

        assertAll(
                () -> assertEquals(VerifyFourEyes.SAME_PERSON, ran.code(), "the exit code"),
                () -> assertEquals(Stream.of(
                                broughtBack(remote, ofTheFormerVersion, 2), broughtBack(remote, ofThisVersion, 1))
                                .flatMap(List::stream).sorted().toList(), ran.out().stream().sorted().toList(),
                        "the first version of the one and nothing else is sound"));
    }

    private static ObjectId approvedCommit(LocalRemote remote, DocumentKey key) {
        return Objects.requireNonNull(tip(remote.repository(), StoreReferences.target(key)));
    }

    /** Commits the file of an approval again, past the library: alone, or by merging a commit that holds it. */
    private static void broughtBack(LocalRemote remote, Fixture fixture, DocumentKey key, Map<String, byte[]> approval,
            @Nullable ObjectId merged) {
        pushed(remote, fixture, key, new Performed("p-author", "save"), approval,
                merged == null ? List.of() : List.of(merged));
    }

    private static List<String> broughtBack(LocalRemote remote, DocumentKey key, int number) {
        String reference = StoreReferences.version(key, number);
        String version = reference + " " + Objects.requireNonNull(tip(remote.repository(), reference)).name() + " ";
        return List.of(version + "REVIEWER_UNKNOWN finalize", version + "APPROVALS_MISSING finalize");
    }

    /** The file of the one verdict on a document, by its path. */
    private static Map<String, byte[]> approvalOf(LocalRemote remote, DocumentKey key) {
        Map<String, byte[]> held = new LinkedHashMap<>();
        files(remote.repository(), StoreReferences.target(key)).forEach((path, content) -> {
            if (path.startsWith(directory(key) + "gdr/reviews/")) {
                held.put(path, bytes(content));
            }
        });
        assertEquals(1, held.size(), "one verdict");
        return held;
    }

    @Test
    @DisplayName("GDR-FORMS-20: a request the library deleted with a reopening does not stand against a later version"
            + " of the same content")
    void requestOfAFormerVersion(@Remote LocalRemote remote) throws Exception {
        seedMain(remote);
        var key = document();
        try (var fixture = IntegrityFixtures.open(temp, remote, IntegrityFixtures.REVIEWED_ONCE)) {
            submitted(fixture, key);
            performed(fixture.perform(AUTHOR, ATTESTATION, key, "save", List.of(summary(key, "First.\n"))));
            performed(onRevision(fixture, THIRD, key, "changes"));
            performed(fixture.perform(AUTHOR, ATTESTATION, key, "save", List.of(summary(key, "Second.\n"))));
            performed(onRevision(fixture, REVIEWER, key, "approve"));
            performed(onRevision(fixture, AUTHOR, key, "finalize"));
            performed(fixture.perform(AUTHOR, ATTESTATION, key, "save", List.of(summary(key, "First.\n"))));
            performed(perform(fixture, AUTHOR, key, "submit"));
            performed(onRevision(fixture, REVIEWER, key, "approve"));
            performed(onRevision(fixture, AUTHOR, key, "finalize"));
        }

        var ran = run(gitDir(remote), configuration("ruled", PER_DOCUMENT, IntegrityFixtures.REVIEWED_ONCE), ALIAS);

        assertAll(
                () -> assertNotNull(tip(remote.repository(), StoreReferences.version(key, 2)), "two versions"),
                () -> assertEquals(new Ran(VerifyFourEyes.DISTINCT, List.of(), List.of()), ran, "both are sound"));
    }

    /** The one request for changes of a document. */
    private static ReviewRecord request(Fixture fixture, DocumentKey key) {
        return Objects.requireNonNull(fixture.transitions().reviews(key).value()).stream()
                .filter(held -> held.verdict() == ReviewRecord.Verdict.CHANGES).findFirst().orElseThrow();
    }

    @Test
    @DisplayName("GDR-FORMS-20: a version made by supersede of an approved one keeps the approvals, and a reopened"
            + " document needs its own")
    void laterVersions(@Remote LocalRemote remote) throws Exception {
        seedMain(remote);
        var key = document();
        String superseding = IntegrityFixtures.REVIEWED_ONCE + """
                    link next supersede [noop] ()
                        step-up no
                        do doc.perform
                            performed -> superseded

                state superseded terminal done success
                    finalized
                """;
        try (var fixture = IntegrityFixtures.open(temp, remote, superseding)) {
            submitted(fixture, key);
            approved(fixture, REVIEWER, key);
            performed(fixture.perform(THIRD, ATTESTATION, key, "save", List.of(summary(key, "Second.\n"))));
            performed(perform(fixture, THIRD, key, "submit"));
            // the author of the first version wrote nothing of the second
            approved(fixture, AUTHOR, key);
            performed(perform(fixture, THIRD, key, "supersede"));
        }

        var ran = run(gitDir(remote), configuration("ruled", PER_DOCUMENT, superseding), ALIAS);

        assertAll(
                () -> assertNotNull(tip(remote.repository(), StoreReferences.version(key, 3)), "three versions"),
                () -> assertEquals(new Ran(VerifyFourEyes.DISTINCT, List.of(), List.of()), ran, "all of them sound"));
    }

    @Test
    @DisplayName("GDR-FORMS-20: a kind that asks approvals and has no version is named beside the count, and the exit"
            + " code stays")
    void kindWithoutAVersionIsNamed(@Remote LocalRemote remote) throws Exception {
        seedMain(remote);
        var key = document();
        try (var fixture = IntegrityFixtures.open(temp, remote, IntegrityFixtures.REVIEWED_ONCE)) {
            submitted(fixture, key);
            approved(fixture, REVIEWER, key);
        }
        String two = configuration("two-kinds", PER_DOCUMENT + """
                  - id: other
                    repository: register
                    collection: others
                    schema: schemas/item.schema.json
                    template: templates/other.adoc.tpl
                    workflow: workflows/approval.yaml
                """, IntegrityFixtures.REVIEWED_ONCE);

        var ran = run(gitDir(remote), two, ALIAS);

        assertEquals(new Ran(VerifyFourEyes.DISTINCT, List.of(), List.of("INCOMPLETE other: no version to check")), ran,
                "the kind without a version, and the other one is sound");
    }

    @Test
    @DisplayName("GDR-FORMS-20: a commit that changed only the completion of a stage makes no editor and voids no"
            + " approval")
    void completionOfAStageIsNoContent(@Remote LocalRemote remote) throws Exception {
        seedMain(remote);
        var key = document();
        String part = directory(key) + "parts/triage.yaml";
        // not applicable before the part is there, so the submit leaves no stage open
        String stages = """
                stages:
                  - { name: triage, part: triage, when: { field: /triage/relevant, equals: true } }
                """;
        var staged = DocumentTransitionsTest.defined(DocumentTransitionsTest.perDocument(),
                StageOperationsTest.schema(), TestWorkflow.of(IntegrityFixtures.REVIEWED_ONCE, stages),
                DocumentTransitionsTest.template());
        try (var fixture = DocumentTransitionsTest.open(temp, remote, staged, new TestSigning(Integer.MAX_VALUE))) {
            submitted(fixture, key);
            pushed(remote, fixture, key, new Performed("p-author", "save"), Map.of(part, bytes("relevant: true\n")));
            performed(onRevision(fixture, REVIEWER, key, "approve"));
            pushed(remote, fixture, key, new Performed("p-third", "complete"), Map.of(part, bytes("""
                    relevant: true
                    gdr:
                      completion:
                        at: "2026-12-01T09:00:00Z"
                        by: p-third
                    """)));
            performed(onRevision(fixture, AUTHOR, key, "finalize"));
        }
        String withStages = configuration("staged", PER_DOCUMENT + "    stages: workflows/stages.yaml\n",
                IntegrityFixtures.REVIEWED_ONCE);
        Files.writeString(Path.of(withStages, "workflows/stages.yaml"), stages);
        String unstaged = configuration("unstaged", PER_DOCUMENT, IntegrityFixtures.REVIEWED_ONCE);
        for (String directory : List.of(withStages, unstaged)) {
            Files.writeString(Path.of(directory, "schemas/item.schema.json"), StageOperationsTest.SCHEMA);
        }

        var ran = run(gitDir(remote), withStages, ALIAS);
        var withoutStages = run(gitDir(remote), unstaged, ALIAS);

        assertAll(
                () -> assertEquals(new Ran(VerifyFourEyes.DISTINCT, List.of(), List.of()), ran,
                        "the completion of a stage is written by the library"),
                () -> assertEquals(new Ran(VerifyFourEyes.SAME_PERSON, List.of(
                                line(remote, key, "EDITOR_MISSING finalize"),
                                line(remote, key, "APPROVALS_MISSING finalize")), List.of()), withoutStages,
                        "for a kind without the stage the part is content like any other"));
    }

    @Test
    @DisplayName("GDR-FORMS-20: the schema of a kind is read only when its workflow asks approvals")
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
                IntegrityFixtures.REVIEWED_ONCE);
        Files.writeString(Path.of(withoutRule, "workflows/plain.yaml"), TestWorkflow.text(WORKFLOW));
        String withRule = configuration("ruled-other", PER_DOCUMENT + other.formatted("approval"),
                IntegrityFixtures.REVIEWED_ONCE);

        var skipped = run(gitDir(remote), withoutRule, ALIAS);
        var read = run(gitDir(remote), withRule, ALIAS);

        assertAll(
                () -> assertEquals(new Ran(VerifyFourEyes.FAILED, List.of(), List.of(NO_VERSION_OF_ITEM, VerifyFourEyes.NO_VERSION)),
                        skipped, "the kind without the rule is left out before its schema is read; the run then"
                        + " ends on the kind with the rule, which has no version"),
                () -> assertEquals(VerifyFourEyes.FAILED, read.code(), "a kind with the rule needs its schema"),
                () -> assertEquals(1, read.err().size(), "one line"));
    }

    @Test
    @DisplayName("GDR-FORMS-20: the entries of a numbered kind are checked through the commit their version finalized")
    void numberedKind(@Remote LocalRemote remote) throws Exception {
        seedMain(remote);
        List<DocumentKey> entries = new ArrayList<>();
        String noApproval = IntegrityFixtures.REVIEWED.replace("approvals = 2", "approvals = 0");
        var definition = defined(numbered(), schema(), IntegrityFixtures.workflow(noApproval), null);
        try (var fixture = DocumentTransitionsTest.open(temp, remote, definition,
                     new TestSigning(Integer.MAX_VALUE))) {
            for (int entry = 0; entry < 2; entry++) {
                var draft = RunningNumbers.newKey(numbered());
                entries.add(performed(fixture.perform(AUTHOR, ATTESTATION, draft, "submit", List.of(
                        new GitTreeEdit.Put(COLLECTION + "/" + draft.id() + "/document.yaml",
                                data("An entry", "owner"))))).key());
            }
            performed(perform(fixture, AUTHOR, entries.get(0), "finalize"));
            approved(fixture, REVIEWER, entries.get(1));
        }
        var notApproved = entries.get(0);

        var ran = run(gitDir(remote), configuration("numbered", NUMBERED, IntegrityFixtures.REVIEWED_ONCE), ALIAS);

        assertEquals(new Ran(VerifyFourEyes.SAME_PERSON, List.of(line(remote, notApproved, "APPROVALS_MISSING finalize")),
                List.of()), ran, "the entry nobody approved, not the one another person approved");
    }

    @Test
    @DisplayName("GDR-FORMS-20: a version commit that names no transition of the workflow is judged like any other, with"
            + " - for the transition")
    void versionThatNamesNoTransition(@Remote LocalRemote remote) throws Exception {
        seedMain(remote);
        var key = document();
        DocumentTransitionsTest.versionOnMain(remote.repository(), key, 1, "",
                stored(directory(key) + DocumentLayout.DOCUMENT_FILE, "First", "owner", "approved"));
        var unknown = document();
        DocumentTransitionsTest.versionOnMain(remote.repository(), unknown, 1,
                "Actor: p-fixture\nTransition: sign-off\n",
                stored(directory(unknown) + DocumentLayout.DOCUMENT_FILE, "First", "owner", "approved"));

        var ran = run(gitDir(remote), configuration("ruled", PER_DOCUMENT, IntegrityFixtures.REVIEWED_ONCE), ALIAS);

        List<String> expected = Stream.of(key, unknown).sorted(Comparator.comparing(DocumentKey::id))
                .flatMap(each -> Stream.of(line(remote, each, "EDITOR_MISSING -"),
                        line(remote, each, "APPROVALS_MISSING -"))).toList();
        assertEquals(new Ran(VerifyFourEyes.SAME_PERSON, expected, List.of()), ran,
                "a commit that names nobody, and one that names a person the list leaves out");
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

        var ran = run(gitDir(remote), configuration("ruled", PER_DOCUMENT, IntegrityFixtures.REVIEWED_ONCE), ALIAS);

        assertEquals(new Ran(VerifyFourEyes.FAILED, List.of(),
                        List.of("FAILED read: org.eclipse.jgit.errors.CorruptObjectException")), ran,
                "a failure of the read, not a version that breaks the rule");
    }

    @Test
    @DisplayName("GDR-FORMS-20: a tag of a version whose reference file is no reference ends the run with one line"
            + " and the exit code 2, not as a repository without that version")
    void versionTagThatIsNoReference(@Remote LocalRemote remote) throws Exception {
        seedMain(remote);
        var notApproved = document();
        try (var fixture = withoutRule(remote)) {
            submitted(fixture, notApproved);
            performed(perform(fixture, AUTHOR, notApproved, "approve"));
        }
        String ruled = configuration("ruled", PER_DOCUMENT, IntegrityFixtures.REVIEWED_ONCE);
        String reported = line(remote, notApproved, "APPROVALS_MISSING approve");
        Path tag = remote.repository().getDirectory().toPath().resolve(StoreReferences.version(notApproved, 1));
        boolean loose = Files.isRegularFile(tag);

        var whole = run(gitDir(remote), ruled, ALIAS);
        // an empty reference file, as a crash or a full disk leaves it: JGit lists it as no reference
        Files.writeString(tag, "");
        var damaged = run(gitDir(remote), ruled, ALIAS);

        assertAll(
                () -> assertTrue(loose, "the tag of the version is a loose reference of the repository"),
                () -> assertEquals(new Ran(VerifyFourEyes.SAME_PERSON, List.of(reported), List.of()), whole,
                        "the version nobody approved is reported while its tag is listed"),
                () -> assertEquals(new Ran(VerifyFourEyes.FAILED, List.of(),
                                List.of("FAILED read: de.cuioss.git.document.core.ReferenceListingException")), damaged,
                        "a failure of the read, not a run that passes over the version"));
    }

    @Test
    @DisplayName("GDR-FORMS-20: a usage error and a non-success end the run with one line and the exit code 2")
    void usageAndFailures(@Remote LocalRemote remote) throws Exception {
        var main = seedMain(remote);
        String gitDir = gitDir(remote);
        String ruled = configuration("ruled", PER_DOCUMENT, IntegrityFixtures.REVIEWED_ONCE);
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
                () -> assertEquals(new Ran(VerifyFourEyes.FAILED, List.of(), List.of(NO_VERSION_OF_ITEM,
                                VerifyFourEyes.NO_VERSION)),
                        run(VerifyFourEyes.SINCE, main.name(), gitDir, ruled, ALIAS),
                        "a repository without versions is no passed check"));
    }
}
