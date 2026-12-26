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
package de.cuioss.git.document.directory;

import static de.cuioss.git.document.directory.DirectoryFixtures.attestation;
import static de.cuioss.git.document.directory.DirectoryFixtures.catalogs;
import static de.cuioss.git.document.directory.DirectoryFixtures.changingMain;
import static de.cuioss.git.document.directory.DirectoryFixtures.commitBytesOnMain;
import static de.cuioss.git.document.directory.DirectoryFixtures.commitOnMain;
import static de.cuioss.git.document.directory.DirectoryFixtures.commitSubmoduleOnMain;
import static de.cuioss.git.document.directory.DirectoryFixtures.directory;
import static de.cuioss.git.document.directory.DirectoryFixtures.filesOnMain;
import static de.cuioss.git.document.directory.DirectoryFixtures.mainCommit;
import static de.cuioss.git.document.directory.DirectoryFixtures.openPersons;
import static de.cuioss.git.document.directory.DirectoryFixtures.tree;
import static de.cuioss.git.document.directory.DirectoryFixtures.value;
import static de.cuioss.git.document.directory.DirectoryFixtures.word;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.store.Membership;
import de.cuioss.git.document.store.PersonEntry;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * GDR-DIR-4 and GDR-STORE-19: while {@code erasures.yaml} or one of its items does not read, the directory cannot tell
 * whether a pseudonym without an entry was erased, so {@code entry} answers it as {@code UNAVAILABLE}, which says
 * nothing about the pseudonym, and not as the passed-on {@code NOT_FOUND}, which says that it has no entry. The
 * members and the items that read are still answered, and no detail names a pseudonym (GDR-NFR-3).
 */
@EnableGeneratorController
@EnableTestLogger(rootLevel = TestLogLevel.INFO)
@DisplayName("Unreadable erasures: GDR-DIR-4")
class UnreadableErasuresTest {

    private static final String AUTHORITY = "https://idp.example";
    private static final String TEAM = "catalogs/team/payments";
    private static final String ROLE = "catalogs/role/security-champion";
    private static final Set<Membership> MEMBERSHIPS = Set.of(new Membership(TEAM, ROLE));

    /** What a merge outside the library leaves in the file: conflict markers, which are no YAML sequence. */
    private static final String CONFLICT_MARKERS = """
            <<<<<<< ours
            - pseudonym: p-00000000000000000000000008
              date: 2026-01-01
              memberships: []
            =======
            - pseudonym: p-00000000000000000000000009
              date: 2026-01-02
              memberships: []
            >>>>>>> theirs
            """;

    @TempDir
    Path temp;

    /** The administrator of the test, whose bound entry every test commits with its files. */
    private final DirectoryFixtures.SeededAdministrator seeded = DirectoryFixtures.SeededAdministrator.of(AUTHORITY);

    private static String path(String pseudonym) {
        return PersonIndex.PERSONS + pseudonym + ".yaml";
    }

    /** The content of a bound entry of a generated pair, holding the membership of the test. */
    private static String bound() {
        return "subject-hash: " + value(SubjectHash.of(AUTHORITY, word())) + "\nconfirmed: 2026-11-18\nname: " + word()
                + "\nmemberships:\n  - team: " + TEAM + "\n    role: " + ROLE + "\nsince: 2026-11-17\n";
    }

    /** A readable item of {@code erasures.yaml} without memberships. */
    private static String item(String pseudonym) {
        return "- pseudonym: " + pseudonym + "\n  date: 2026-11-17\n  memberships: []\n";
    }

    /** Opens a clone of the persons' repository and attaches a directory to it. */
    private Attached attached(LocalRemote remote) {
        var alias = word();
        Map<String, Object> tree = tree(directory(alias), GitPersonDirectory.PROVIDER_ID);
        var persons = value(GitPersonDirectory.from(tree));
        var clone = openPersons(remote, alias, tree, temp, persons);
        value(persons.attach(clone.writer(), clone.repository(), catalogs(clone)));
        return new Attached(persons, clone);
    }

    /** A directory and the clone it is attached to. */
    private record Attached(GitPersonDirectory persons, DirectoryFixtures.Opened opened) implements AutoCloseable {

        /** Moves {@code main} of the remote by one commit that changes its files, and lets the directory read it. */
        void publish(LocalRemote remote, Consumer<Map<String, byte[]>> edit) {
            changingMain(remote.repository(), edit, new AtomicReference<>()).run();
            value(opened.writer().fetch());
        }

        /** Moves {@code main} of the remote by one commit that puts a symbolic link at a path, and lets it be read. */
        void publishLink(LocalRemote remote, String path, String target) throws IOException {
            Map<String, byte[]> files = filesOnMain(remote.repository());
            files.put(path, target.getBytes(UTF_8));
            commitBytesOnMain(remote.repository(), files, Set.of(path));
            value(opened.writer().fetch());
        }

        @Override
        public void close() {
            opened.close();
        }
    }

    private static void assertSaysNothing(StoreResult<PersonEntry> answer, String detail, String what) {
        assertAll(what,
                () -> assertEquals(StoreOutcome.UNAVAILABLE, answer.outcome(),
                        "UNAVAILABLE says nothing about the pseudonym, the passed-on NOT_FOUND says it has no entry"),
                () -> assertEquals(detail, answer.detail(), "the detail names the rule"));
    }

    @Test
    @DisplayName("GDR-DIR-4: an erased pseudonym is UNAVAILABLE, not NOT_FOUND, once erasures.yaml is no sequence; a current member is still answered")
    void shouldAnswerUnavailableForErasedPseudonymWhileErasuresAreNoSequence(@Remote LocalRemote remote)
            throws Exception {
        String erased = new Pseudonyms().next();
        String unknown = new Pseudonyms().next();
        commitOnMain(remote.repository(), seeded.with(Map.of(path(erased), bound())));

        try (var attached = attached(remote)) {
            var persons = attached.persons();
            value(persons.erase(erased, seeded.caller(), attestation()));
            var marker = persons.entry(erased);

            attached.publish(remote, files -> files.put(PersonIndex.ERASURES, CONFLICT_MARKERS.getBytes(UTF_8)));
            var afterwards = persons.entry(erased);
            var withoutEntry = persons.entry(unknown);
            var member = persons.entry(seeded.pseudonym());

            assertAll(
                    () -> assertEquals(new PersonEntry.FormerMember(erased, MEMBERSHIPS), value(marker),
                            "the former-member marker while the file reads"),
                    () -> assertSaysNothing(afterwards, GitPersonDirectory.ERASURES_UNREADABLE_DETAIL,
                            "the erased pseudonym"),
                    () -> assertSaysNothing(withoutEntry, GitPersonDirectory.ERASURES_UNREADABLE_DETAIL,
                            "a pseudonym that never had an entry"),
                    () -> assertEquals(seeded.pseudonym(), value(member).pseudonym(),
                            "a current member is still answered"),
                    () -> assertFalse(Objects.requireNonNull(afterwards.detail()).contains(erased),
                            "the detail names no pseudonym"),
                    () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                            "GIT_DIRECTORY-101: Refused in repository " + attached.opened().writer().alias()
                                    + " the file " + PersonIndex.ERASURES));
        }
    }

    @Test
    @DisplayName("GDR-DIR-4: one broken item of two leaves the readable one a former member and every pseudonym without an entry UNAVAILABLE")
    void shouldAnswerUnavailableWithoutEntryWhileOneItemDoesNotRead(@Remote LocalRemote remote) throws Exception {
        var pseudonyms = new Pseudonyms();
        String readable = pseudonyms.next();
        String broken = pseudonyms.next();
        String unknown = pseudonyms.next();
        Map<String, String> files = new TreeMap<>();
        files.put(PersonIndex.ERASURES, item(readable) + "- pseudonym: " + broken
                + "\n  date: yesterday\n  memberships: []\n");
        commitOnMain(remote.repository(), seeded.with(files));

        try (var attached = attached(remote)) {
            var persons = attached.persons();

            var ofReadable = persons.entry(readable);
            var ofBroken = persons.entry(broken);
            var withoutEntry = persons.entry(unknown);
            var member = persons.entry(seeded.pseudonym());

            assertAll(
                    () -> assertEquals(new PersonEntry.FormerMember(readable, Set.of()), value(ofReadable),
                            "the pseudonym of the readable item is a former member"),
                    () -> assertSaysNothing(ofBroken, GitPersonDirectory.ERASURE_ITEM_UNREADABLE_DETAIL,
                            "the pseudonym of the broken item"),
                    () -> assertSaysNothing(withoutEntry, GitPersonDirectory.ERASURE_ITEM_UNREADABLE_DETAIL,
                            "a pseudonym without an entry"),
                    () -> assertEquals(seeded.pseudonym(), value(member).pseudonym(),
                            "a current member is still answered"),
                    () -> assertFalse(Objects.requireNonNull(ofBroken.detail()).contains(broken),
                            "the detail names no pseudonym"),
                    () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                            "GIT_DIRECTORY-100: Skipped the entry " + PersonIndex.ERASURES + ": [1].date"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-4: the answer stays UNAVAILABLE over a commit that leaves the broken file as it is, and is NOT_FOUND again once the file reads")
    void shouldKeepTheAnswerUntilTheFileReadsAgain(@Remote LocalRemote remote) throws Exception {
        var pseudonyms = new Pseudonyms();
        String erased = pseudonyms.next();
        String unknown = pseudonyms.next();
        String added = pseudonyms.next();
        Map<String, String> files = new TreeMap<>();
        files.put(PersonIndex.ERASURES, "pseudonym: " + erased + "\n");
        commitOnMain(remote.repository(), seeded.with(files));

        try (var attached = attached(remote)) {
            var persons = attached.persons();
            var atAttach = persons.entry(unknown);

            // the file is unchanged, so the read reuses what it made of it: also that it does not read
            attached.publish(remote, tip -> tip.put(path(added), bound().getBytes(UTF_8)));
            var afterAnotherCommit = persons.entry(unknown);
            var newMember = persons.entry(added);

            attached.publish(remote, tip -> tip.put(PersonIndex.ERASURES, item(erased).getBytes(UTF_8)));
            var repaired = persons.entry(unknown);
            var formerMember = persons.entry(erased);

            assertAll(
                    () -> assertSaysNothing(atAttach, GitPersonDirectory.ERASURES_UNREADABLE_DETAIL,
                            "a file that is a mapping"),
                    () -> assertSaysNothing(afterAnotherCommit, GitPersonDirectory.ERASURES_UNREADABLE_DETAIL,
                            "after a commit that leaves the file as it is"),
                    () -> assertEquals(added, value(newMember).pseudonym(), "the member of that commit is answered"),
                    () -> assertEquals(new StoreResult.PassedOn(GitOutcome.NOT_FOUND), repaired.outcome(),
                            "a pseudonym without an entry is NOT_FOUND once the file reads"),
                    () -> assertEquals(GitPersonDirectory.NO_ENTRY, repaired.detail(), "with its detail"),
                    () -> assertEquals(new PersonEntry.FormerMember(erased, Set.of()), value(formerMember),
                            "and the erased pseudonym is a former member"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-4: an erasures.yaml that is a symbolic link is no file the read takes, so a pseudonym without an entry is UNAVAILABLE until a file lies there")
    void shouldAnswerUnavailableWhileErasuresAreNoFile(@Remote LocalRemote remote) throws Exception {
        var pseudonyms = new Pseudonyms();
        String erased = pseudonyms.next();
        String unknown = pseudonyms.next();
        commitOnMain(remote.repository(), seeded.with(new TreeMap<>()));

        try (var attached = attached(remote)) {
            var persons = attached.persons();
            var withoutFile = persons.entry(unknown);

            attached.publishLink(remote, PersonIndex.ERASURES, "elsewhere.yaml");
            var overLink = persons.entry(unknown);
            var member = persons.entry(seeded.pseudonym());

            attached.publish(remote, tip -> tip.put(PersonIndex.ERASURES, item(erased).getBytes(UTF_8)));
            var overFile = persons.entry(unknown);
            var formerMember = persons.entry(erased);

            assertAll(
                    () -> assertEquals(new StoreResult.PassedOn(GitOutcome.NOT_FOUND), withoutFile.outcome(),
                            "without the file nobody is erased"),
                    () -> assertSaysNothing(overLink, GitPersonDirectory.ERASURES_UNREADABLE_DETAIL,
                            "a symbolic link at the path"),
                    () -> assertEquals(seeded.pseudonym(), value(member).pseudonym(), "a member is still answered"),
                    () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                            "the file " + PersonIndex.ERASURES + ": " + PersonIndex.NOT_A_FILE),
                    () -> assertEquals(new StoreResult.PassedOn(GitOutcome.NOT_FOUND), overFile.outcome(),
                            "a pseudonym without an entry is NOT_FOUND once a file that reads lies there"),
                    () -> assertEquals(new PersonEntry.FormerMember(erased, Set.of()), value(formerMember),
                            "and the erased pseudonym is a former member"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-4: an erasures.yaml that holds comments only records nobody, so a pseudonym without an entry is NOT_FOUND")
    void shouldReadFileWithoutContentAsNoErasure(@Remote LocalRemote remote) throws Exception {
        Map<String, String> files = new TreeMap<>();
        files.put(PersonIndex.ERASURES, "# erased persons\n\n");
        commitOnMain(remote.repository(), seeded.with(files));

        try (var attached = attached(remote)) {
            var withoutEntry = attached.persons().entry(new Pseudonyms().next());

            assertAll(
                    () -> assertEquals(new StoreResult.PassedOn(GitOutcome.NOT_FOUND), withoutEntry.outcome(),
                            "a file without an item reads, as the check of a new entry reads it"),
                    () -> assertEquals(GitPersonDirectory.NO_ENTRY, withoutEntry.detail(), "with its detail"));
        }
    }

    /** What a commit holds at the path of {@code erasures.yaml} instead of a file. */
    enum NoFile {

        DIRECTORY {
            @Override
            void commit(LocalRemote remote, Map<String, byte[]> files) throws IOException {
                files.put(PersonIndex.ERASURES + "/kept.yaml", item(new Pseudonyms().next()).getBytes(UTF_8));
                commitBytesOnMain(remote.repository(), files);
            }
        },

        SUBMODULE {
            @Override
            void commit(LocalRemote remote, Map<String, byte[]> files) throws IOException {
                files.put(PersonIndex.ERASURES, word().getBytes(UTF_8));
                commitSubmoduleOnMain(remote.repository(), files, PersonIndex.ERASURES);
            }
        },

        /** A link whose target reads as a sequence of items, so that only the mode tells it from a file. */
        SYMBOLIC_LINK {
            @Override
            void commit(LocalRemote remote, Map<String, byte[]> files) throws IOException {
                files.put(PersonIndex.ERASURES, item(new Pseudonyms().next()).getBytes(UTF_8));
                commitBytesOnMain(remote.repository(), files, Set.of(PersonIndex.ERASURES));
            }
        };

        /** Commits the files and what stands for the file onto {@code main}. */
        abstract void commit(LocalRemote remote, Map<String, byte[]> files) throws IOException;
    }

    @ParameterizedTest(name = "GDR-DIR-3, GDR-DIR-6: {0}")
    @EnumSource(NoFile.class)
    @DisplayName("GDR-DIR-3, GDR-DIR-6: create and erase are MALFORMED while something that is no file lies at the path of erasures.yaml, and main is unchanged")
    void shouldRefuseCreateAndEraseWhileErasuresAreNoFile(NoFile noFile, @Remote LocalRemote remote) throws Exception {
        String member = new Pseudonyms().next();
        String subject = word();
        commitOnMain(remote.repository(), seeded.with(Map.of(path(member), bound())));

        try (var attached = attached(remote)) {
            var persons = attached.persons();
            persons.login(AUTHORITY, subject);
            // behind the back of the clone, so the check of the attempt is the first to see it
            noFile.commit(remote, filesOnMain(remote.repository()));
            var tip = mainCommit(remote.repository()).getId();

            var created = persons.create(AUTHORITY, subject, word(), MEMBERSHIPS, List.of(), attestation());
            var erased = persons.erase(member, seeded.caller(), attestation());

            assertAll(
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.MALFORMED), created.outcome(),
                            () -> "whether the pseudonym was erased cannot be told: " + created.detail()),
                    () -> assertEquals(GitPersonDirectory.ERASURES_UNREADABLE_DETAIL, created.detail(), "its rule"),
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.MALFORMED), erased.outcome(),
                            () -> "nothing is replaced: " + erased.detail()),
                    () -> assertEquals(GitPersonDirectory.ERASURES_DETAIL, erased.detail(), "its rule"),
                    () -> assertEquals(tip, mainCommit(remote.repository()).getId(), "main is unchanged"));
        }
    }
}
