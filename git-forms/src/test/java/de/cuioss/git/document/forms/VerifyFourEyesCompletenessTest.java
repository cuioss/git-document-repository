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
import static de.cuioss.git.document.forms.DocumentTransitionsTest.files;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.savedBy;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.seedMain;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.tip;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.value;
import static de.cuioss.git.document.forms.IntegrityFixtures.AUTHOR;
import static de.cuioss.git.document.forms.IntegrityFixtures.REVIEWER;
import static de.cuioss.git.document.forms.IntegrityFixtures.WORKFLOW;
import static de.cuioss.git.document.forms.IntegrityFixtures.perform;
import static de.cuioss.git.document.forms.IntegrityFixtures.performed;
import static de.cuioss.git.document.forms.IntegrityFixtures.submitted;
import static de.cuioss.git.document.forms.IntegrityFixtures.summary;
import static de.cuioss.git.document.forms.PlacedFixtures.ALIAS;
import static de.cuioss.git.document.forms.PlacedFixtures.gitDir;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;


import de.cuioss.git.document.forms.DocumentTransitionsTest.Fixture;
import de.cuioss.git.document.forms.DocumentTransitionsTest.Performed;
import de.cuioss.git.document.forms.DocumentTransitionsTest.TestSigning;
import de.cuioss.git.document.forms.PlacedFixtures.Ran;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.store.Ulid;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.eclipse.jgit.api.Git;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * What an exit {@code 0} of {@link VerifyFourEyes} says (GDR-FORMS-20, SEC-B-4 and SEC-B-8 of the quality report),
 * against a {@code git-testing} local remote: the run prints what it checked, a clone that does not hold the whole
 * history or the tags is no passed check, with {@code --allowed-signers} a version is passed only when every commit
 * its rule read is verified, and the commits of a version are read once.
 * <p>
 * The options, the lines and the exit codes are the contract and kept as literals; ULIDs are generated.
 */
@EnableGeneratorController
@DisplayName("VerifyFourEyes says what it checked and by which signatures (GDR-FORMS-20)")
class VerifyFourEyesCompletenessTest {

    /** The line of a run without {@code --allowed-signers}. */
    static final String NOT_READ = "signatures: not read, the rule is applied to commits nobody verified"
            + " (--allowed-signers)";

    private static final String SIGNERS = "--allowed-signers";

    private static final String NO_VERSION = "INCOMPLETE versions: no version to check";

    private static final String NO_VERSION_OF_ITEM = "INCOMPLETE item: no version to check";

    private static final String SHALLOW = "INCOMPLETE git-dir: history is shallow";

    @TempDir
    Path temp;

    private String ruled() {
        return PlacedFixtures.configuration(temp, "ruled", DocumentTransitionsTest.perDocument(),
                IntegrityFixtures.REVIEWED_ONCE);
    }

    private static Ran run(String... args) {
        return PlacedFixtures.run((out, err) -> VerifyFourEyes.run(args, out, err));
    }

    private static String line(LocalRemote remote, DocumentKey key, String rest) {
        String reference = StoreReferences.version(key, 1);
        return reference + " " + Objects.requireNonNull(tip(remote.repository(), reference)).name() + " " + rest;
    }

    /** The file of allowed signers with the key of the store, for commits, written outside the repository. */
    private String signers(TestSigning signing, String options) throws IOException {
        return Files.writeString(temp.resolve("allowed-" + Integer.toHexString(options.hashCode())),
                "store@example.org " + options + value(signing.publicKey("test-key")) + "\n").toString();
    }

    @Test
    @DisplayName("SEC-B-8: a sound repository ends with 0 and its counts; versions left out by --since are counted"
            + " apart")
    void printsWhatItChecked(@Remote LocalRemote remote) {
        seedMain(remote);
        var first = document();
        var second = document();
        String afterTheFirst;
        try (var fixture = IntegrityFixtures.open(temp, remote, IntegrityFixtures.REVIEWED_ONCE)) {
            submitted(fixture, first);
            IntegrityFixtures.approved(fixture, REVIEWER, first);
            afterTheFirst = Objects.requireNonNull(tip(remote.repository(), StoreReferences.MAIN)).name();
            submitted(fixture, second);
            IntegrityFixtures.approved(fixture, REVIEWER, second);
        }
        String head = Objects.requireNonNull(tip(remote.repository(), StoreReferences.MAIN)).name();
        String plain = PlacedFixtures.configuration(temp, "plain", DocumentTransitionsTest.perDocument(), WORKFLOW);

        var whole = run(gitDir(remote), ruled(), ALIAS);
        var since = run(VerifyFourEyes.SINCE, afterTheFirst, gitDir(remote), ruled(), ALIAS);
        var sinceHead = run(VerifyFourEyes.SINCE, head, gitDir(remote), ruled(), ALIAS);
        var withoutRule = run(gitDir(remote), plain, ALIAS);

        assertAll(
                () -> assertEquals(new Ran(0, List.of("kinds=1 versions=2"), List.of(NOT_READ)), whole,
                        "the kind with the rule and both versions"),
                () -> assertEquals(new Ran(0, List.of("kinds=1 versions=1 left-out=1"), List.of(NOT_READ)), since,
                        "the version up to the commit is counted apart"),
                () -> assertEquals(new Ran(0, List.of("kinds=1 versions=0 left-out=2"), List.of(NOT_READ)), sinceHead,
                        "versions that are all left out are no repository without a version"),
                () -> assertEquals(new Ran(0, List.of("kinds=0 versions=0"), List.of(NOT_READ)), withoutRule,
                        "an alias of which no kind has the rule"));
    }

    @Test
    @DisplayName("SEC-B-8: a shallow clone and a clone without tags of a repository whose whole clone ends with 1"
            + " end with 2")
    void aCloneThatDoesNotHoldEverythingDoesNotPass(@Remote LocalRemote remote) throws Exception {
        seedMain(remote);
        var selfApproved = document();
        try (var fixture = IntegrityFixtures.open(temp, remote, WORKFLOW)) {
            submitted(fixture, selfApproved);
            performed(perform(fixture, AUTHOR, selfApproved, "approve"));
        }
        Path shallow = temp.resolve("shallow.git");
        Path tagless = temp.resolve("tagless.git");
        Path complete = temp.resolve("complete.git");
        String uri = remote.repository().getDirectory().toURI().toString();
        Git.cloneRepository().setURI(uri).setDirectory(shallow.toFile()).setBare(true).setBranch(StoreReferences.MAIN)
                .setDepth(1).call().close();
        Git.cloneRepository().setURI(uri).setDirectory(tagless.toFile()).setBare(true).setBranch(StoreReferences.MAIN)
                .setNoTags().call().close();
        Git.cloneRepository().setURI(uri).setDirectory(complete.toFile()).setMirror(true).setBranch(StoreReferences.MAIN)
                .call().close();
        String found = line(remote, selfApproved, "APPROVALS_MISSING approve");

        var whole = run(complete.toString(), ruled(), ALIAS);
        var onShallow = run(shallow.toString(), ruled(), ALIAS);
        var withoutTags = run(tagless.toString(), ruled(), ALIAS);

        assertAll(
                () -> assertTrue(Files.isRegularFile(shallow.resolve("shallow")), "the clone has a shallow boundary"),
                () -> assertEquals(new Ran(1, List.of("kinds=1 versions=1", found), List.of(NOT_READ)), whole,
                        "the whole clone finds the version nobody approved"),
                () -> assertEquals(new Ran(2, List.of(), List.of(SHALLOW)), onShallow,
                        "a history behind a shallow boundary was not read"),
                () -> assertEquals(new Ran(2, List.of("kinds=1 versions=0"), List.of(NO_VERSION_OF_ITEM, NOT_READ, NO_VERSION)),
                        withoutTags, "a clone without tags holds no version to check"));
    }

    @Test
    @DisplayName("SEC-B-8: a repository without a version but with a tag that is none keeps the exit code of its"
            + " finding")
    void aFindingKeepsItsExitCode(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        String submit;
        try (var fixture = IntegrityFixtures.open(temp, remote, WORKFLOW)) {
            submit = submitted(fixture, key);
        }
        String foreign = StoreReferences.version(key, 1);
        PlacedFixtures.pushed(remote, foreign, submit);

        var ran = run(gitDir(remote), ruled(), ALIAS);

        assertEquals(new Ran(1, List.of("kinds=1 versions=0", foreign + " " + submit + " NOT_A_VERSION"),
                List.of(NO_VERSION_OF_ITEM, NOT_READ, NO_VERSION)), ran, "the finding, and the line of a run without a version");
    }

    /**
     * A document its author wrote and submitted, on whose branch an unsigned commit then adds an approval of
     * {@code p-reviewer} on the revision, finalized by its author.
     *
     * @param forgedActor the person the unsigned commit names
     */
    private static DocumentKey forgedApproval(Fixture fixture, LocalRemote remote, String forgedActor) {
        var key = document();
        var target = StoreReferences.target(key);
        submitted(fixture, key);
        String revision = Objects.requireNonNull(fixture.transitions().revision(key).value()).revision();
        String id = Ulid.next();
        Map<String, byte[]> files = new LinkedHashMap<>();
        files(remote.repository(), target).forEach((path, content) -> files.put(path, bytes(content)));
        files.put(directory(key) + "gdr/reviews/" + id + ".yaml", ReviewRecords.encode(new ReviewRecord(id,
                "p-reviewer", Instant.parse("2026-12-01T09:00:00Z"), ReviewRecord.Verdict.APPROVAL, null, revision)));
        savedBy(remote.repository(), target, new Performed(forgedActor, "approve"), files,
                Objects.requireNonNull(tip(remote.repository(), target)));
        value(fixture.writer().fetch());
        performed(perform(fixture, AUTHOR, key, "finalize"));
        return key;
    }

    @Test
    @DisplayName("SEC-B-4: with --allowed-signers a version whose approval an unsigned commit brought in is UNVERIFIED"
            + " and ends the run with 1; without the option the run passes it and says that it read no signature")
    void anUnsignedCommitDecidesNoVersion(@Remote LocalRemote remote) throws Exception {
        String seed = seedMain(remote).name();
        var signing = new TestSigning(Integer.MAX_VALUE);
        DocumentKey forged;
        try (var fixture = IntegrityFixtures.open(temp, remote, IntegrityFixtures.REVIEWED_ONCE, signing)) {
            forged = forgedApproval(fixture, remote, "p-reviewer");
        }
        String signers = signers(signing, "");

        var verified = run(SIGNERS, signers, gitDir(remote), ruled(), ALIAS);
        var optionLast = run(VerifyFourEyes.SINCE, seed, SIGNERS, signers, gitDir(remote), ruled(), ALIAS);
        var unread = run(gitDir(remote), ruled(), ALIAS);

        assertAll(
                () -> assertEquals(new Ran(1, List.of("kinds=1 versions=1", line(remote, forged, "UNVERIFIED finalize")),
                        List.of()), verified, "the rule read a commit without a valid signature"),
                () -> assertEquals(1, optionLast.code(), "the option after --since"),
                () -> assertEquals(new Ran(0, List.of("kinds=1 versions=1"), List.of(NOT_READ)), unread,
                        "without the option the trailers are believed, and the run says so"),
                () -> assertNoKey(verified, signers, signing));
    }

    private static void assertNoKey(Ran ran, String signers, TestSigning signing) {
        String text = String.join("\n", ran.out()) + "\n" + String.join("\n", ran.err());
        assertAll(
                () -> assertFalse(text.contains(signers), "no path of the file"),
                () -> assertFalse(text.contains("store@example.org"), "no principal"),
                () -> assertFalse(text.contains(value(signing.publicKey("test-key")).split(" ")[1]), "no key"),
                () -> assertFalse(text.contains("p-author") || text.contains("p-reviewer"), "no person"));
    }

    @Test
    @DisplayName("SEC-B-4: a signed history that keeps the rule ends with 0; a signed version nobody approved and an"
            + " unsigned approval of a person who did not commit it are reported by the rule")
    void aSignedHistoryIsJudgedByTheRule(@Remote LocalRemote remote) throws Exception {
        seedMain(remote);
        var signing = new TestSigning(Integer.MAX_VALUE);
        var reviewed = document();
        String signers = signers(signing, "");
        Ran sound;
        DocumentKey notApproved = document();
        DocumentKey forged;
        try (var fixture = IntegrityFixtures.open(temp, remote, IntegrityFixtures.REVIEWED_ONCE, signing)) {
            submitted(fixture, reviewed);
            IntegrityFixtures.approved(fixture, REVIEWER, reviewed);
            sound = run(SIGNERS, signers, gitDir(remote), ruled(), ALIAS);
            forged = forgedApproval(fixture, remote, "p-author");
        }
        Path other = Files.createDirectories(temp.resolve("without-review"));
        try (var fixture = IntegrityFixtures.open(other, remote, WORKFLOW, signing)) {
            submitted(fixture, notApproved);
            performed(perform(fixture, AUTHOR, notApproved, "approve"));
        }

        var broken = run(SIGNERS, signers, gitDir(remote), ruled(), ALIAS);

        List<String> ofTheForged = List.of(line(remote, forged, "REVIEWER_UNKNOWN finalize"),
                line(remote, forged, "APPROVALS_MISSING finalize"));
        List<String> ofTheOther = List.of(line(remote, notApproved, "APPROVALS_MISSING approve"));
        List<String> expected = new ArrayList<>(List.of("kinds=1 versions=3"));
        expected.addAll(forged.id().compareTo(notApproved.id()) < 0 ? ofTheForged : ofTheOther);
        expected.addAll(forged.id().compareTo(notApproved.id()) < 0 ? ofTheOther : ofTheForged);
        assertAll(
                () -> assertEquals(new Ran(0, List.of("kinds=1 versions=1"), List.of()), sound,
                        "every commit the rule read is signed by the key of the file, and another person approved"),
                () -> assertEquals(new Ran(1, expected, List.of()), broken,
                        "a version that breaks the rule is told so whatever its signatures say"));
    }

    @Test
    @DisplayName("SEC-B-4: a key restricted to paths counts as VerifySignatures counts it, and a file of signers"
            + " that cannot be read ends the run with 2")
    void restrictedKeyAndUnreadableFile(@Remote LocalRemote remote) throws Exception {
        seedMain(remote);
        var signing = new TestSigning(Integer.MAX_VALUE);
        var key = document();
        try (var fixture = IntegrityFixtures.open(temp, remote, IntegrityFixtures.REVIEWED_ONCE, signing)) {
            submitted(fixture, key);
            IntegrityFixtures.approved(fixture, REVIEWER, key);
        }
        String elsewhere = signers(signing, "paths=\"elsewhere/\" ");
        String within = signers(signing, "paths=\"" + DocumentTransitionsTest.COLLECTION + "/\" ");
        String absent = temp.resolve("absent").toString();
        String otherKey = signers(new TestSigning(Integer.MAX_VALUE), "");

        var outside = run(SIGNERS, elsewhere, gitDir(remote), ruled(), ALIAS);
        var inside = run(SIGNERS, within, gitDir(remote), ruled(), ALIAS);
        var unknownKey = run(SIGNERS, otherKey, gitDir(remote), ruled(), ALIAS);
        var unreadable = run(SIGNERS, absent, gitDir(remote), ruled(), ALIAS);
        var noPath = run(SIGNERS, "a\0b", gitDir(remote), ruled(), ALIAS);
        var twice = run(SIGNERS, within, SIGNERS, within, gitDir(remote), ruled(), ALIAS);
        var withoutValue = run(SIGNERS);

        String unverified = line(remote, key, "UNVERIFIED finalize");
        assertAll(
                () -> assertEquals(new Ran(1, List.of("kinds=1 versions=1", unverified), List.of()), outside,
                        "the commits changed paths outside those of the key"),
                () -> assertEquals(new Ran(0, List.of("kinds=1 versions=1"), List.of()), inside,
                        "the commits the rule read changed paths of the key only"),
                () -> assertEquals(new Ran(1, List.of("kinds=1 versions=1", unverified), List.of()), unknownKey,
                        "a key the file does not list"),
                () -> assertEquals(2, unreadable.code(), "a file that does not exist"),
                () -> assertEquals(List.of(), unreadable.out(), "nothing checked"),
                () -> assertEquals(1, unreadable.err().size(), "one line"),
                () -> assertFalse(unreadable.err().getFirst().contains(absent), "which does not name the path"),
                () -> assertEquals(new Ran(2, List.of(), List.of(VerifyOutput.INVALID_PATH)), noPath,
                        "a value that is no path"),
                () -> assertEquals(new Ran(2, List.of(), List.of(VerifyFourEyes.USAGE)), twice, "the option twice"),
                () -> assertEquals(new Ran(2, List.of(), List.of(VerifyFourEyes.USAGE)), withoutValue,
                        "the option without a value"),
                () -> assertTrue(VerifyFourEyes.USAGE.contains("never from the checkout"),
                        "the usage line says where the file comes from"));
    }

    /** The commits a run read for a document with a number of saves before its approval. */
    private long commitsReadFor(LocalRemote remote, int saves) {
        seedMain(remote);
        var key = document();
        try (var fixture = IntegrityFixtures.open(temp.resolve("writer-" + saves), remote,
                     IntegrityFixtures.REVIEWED_ONCE)) {
            submitted(fixture, key);
            for (int save = 0; save < saves; save++) {
                performed(fixture.perform(AUTHOR, ATTESTATION, key, "save",
                        List.of(summary(key, "Note " + save + ".\n"))));
            }
            IntegrityFixtures.approved(fixture, REVIEWER, key);
        }
        var reader = new AtomicReference<CloneReader>();
        String[] args = {gitDir(remote), ruled(), ALIAS};

        Ran ran = PlacedFixtures.run((out, err) -> VerifyFourEyes.run(args, out, err, DocumentDialect.standard(),
                repository -> {
                    reader.set(new CloneReader(repository));
                    return reader.get();
                }));

        assertEquals(new Ran(0, List.of("kinds=1 versions=1"), List.of(NOT_READ)), ran,
                "the version with " + saves + " saves keeps the rule");
        return reader.get().commitsRead();
    }

    @Test
    @DisplayName("GDR-FORMS-20: the commits read for a version grow with the number of its saves, not"
            + " with their square")
    void readsTheHistoryOfAVersionOnce(@Remote LocalRemote few, @Remote LocalRemote many) throws Exception {
        Files.createDirectories(temp.resolve("writer-6"));
        Files.createDirectories(temp.resolve("writer-12"));

        long forSix = commitsReadFor(few, 6);
        long forTwelve = commitsReadFor(many, 12);

        assertAll(
                () -> assertTrue(forTwelve > forSix, () -> "more saves, more commits: " + forSix + ", " + forTwelve),
                () -> assertTrue(forTwelve <= 2 * forSix, () -> "twice the saves read at most twice the commits: "
                        + forSix + " for 6 saves, " + forTwelve + " for 12"));
    }
}
