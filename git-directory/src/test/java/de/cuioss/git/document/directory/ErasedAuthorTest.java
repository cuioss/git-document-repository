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
import static de.cuioss.git.document.directory.DirectoryFixtures.commitOnMain;
import static de.cuioss.git.document.directory.DirectoryFixtures.directory;
import static de.cuioss.git.document.directory.DirectoryFixtures.mainCommit;
import static de.cuioss.git.document.directory.DirectoryFixtures.member;
import static de.cuioss.git.document.directory.DirectoryFixtures.openPersons;
import static de.cuioss.git.document.directory.DirectoryFixtures.tree;
import static de.cuioss.git.document.directory.DirectoryFixtures.value;
import static de.cuioss.git.document.directory.DirectoryFixtures.word;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;


import de.cuioss.git.document.store.Caller;
import de.cuioss.git.document.store.Membership;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * GDR-DIR-6 and GDR-DIR-7: an attested write on an existing or a prefilled entry requires an author whose pseudonym
 * names a bound entry on the tip of the attempt. An instance that has not fetched still resolves an administrator
 * another instance erased; its write is refused on the fetched tip, so {@code main} holds no commit authored by a
 * former member after that member's erasure.
 */
@EnableGeneratorController
@EnableTestLogger(rootLevel = TestLogLevel.INFO)
@DisplayName("Erased author: GDR-DIR-6, GDR-DIR-7")
class ErasedAuthorTest {

    private static final String AUTHORITY = "https://idp.example";
    private static final Set<Membership> MEMBERSHIPS = Set.of(new Membership("catalogs/team/payments",
            "catalogs/role/security-champion"));

    @TempDir
    Path temp;

    /** The administrator who is erased on the first instance and writes on the second. */
    private final DirectoryFixtures.SeededAdministrator erased = DirectoryFixtures.SeededAdministrator.of(AUTHORITY);

    /** The administrator who erases the other one. */
    private final DirectoryFixtures.SeededAdministrator erasing = DirectoryFixtures.SeededAdministrator.of(AUTHORITY);

    /** The writes of an existing or a prefilled entry the finding names, each by an author. */
    enum AuthoredWrite {

        ERASE((persons, author, entries) -> persons.erase(entries.bound(), author, attestation())),
        SAVE_UNBOUND((persons, author, entries) -> persons.saveUnbound(author, attestation(), word(), MEMBERSHIPS,
                List.of())),
        SAVE((persons, author, entries) -> persons.save(author, attestation(),
                member(entries.unbound(), word(), MEMBERSHIPS))),
        PLAIN_CONFIRM((persons, author, entries) -> persons.confirm(entries.bound(), author, attestation())),
        SAVE_NAME_AND_MEMBERSHIPS((persons, author, entries) -> persons.saveNameAndMemberships(author, attestation(),
                entries.bound(), word(), MEMBERSHIPS)),
        SAVE_NAME_AND_MEMBERSHIPS_WITH_TAGS((persons, author, entries) -> persons.saveNameAndMemberships(author,
                attestation(), entries.bound(), word(), MEMBERSHIPS, List.of()));

        private final Write write;

        AuthoredWrite(Write write) {
            this.write = write;
        }

        /** Calls the write as the author on the entries of the test. */
        DirectoryResult<?> by(GitPersonDirectory persons, Caller author, Entries entries) {
            return write.call(persons, author, entries);
        }
    }

    /** One call of a write as an author. */
    @FunctionalInterface
    private interface Write {

        DirectoryResult<?> call(GitPersonDirectory persons, Caller author, Entries entries);
    }

    /** The pseudonyms of the bound and the unbound entry the writes change. */
    private record Entries(String bound, String unbound) {
    }

    private static String path(String pseudonym) {
        return PersonIndex.PERSONS + pseudonym + ".yaml";
    }

    private static String memberships() {
        return "memberships:\n  - team: catalogs/team/payments\n    role: catalogs/role/security-champion\n";
    }

    /** Opens a clone of the persons' repository, as an instance of the application does, and attaches a directory. */
    private GitPersonDirectory attached(LocalRemote remote, String alias, List<DirectoryFixtures.Opened> opened) {
        Map<String, Object> tree = tree(directory(alias), GitPersonDirectory.PROVIDER_ID);
        var persons = value(GitPersonDirectory.from(tree));
        var clone = openPersons(remote, alias, tree, temp, persons);
        opened.add(clone);
        value(persons.attach(clone.writer(), clone.repository(), catalogs(clone)));
        return persons;
    }

    /** The authors of the commits of {@code main} after a commit, newest first. */
    private static List<String> authorsAfter(Repository repository, ObjectId commit) throws IOException {
        List<String> authors = new ArrayList<>();
        try (var walk = new RevWalk(repository)) {
            walk.markStart(walk.parseCommit(mainCommit(repository)));
            walk.markUninteresting(walk.parseCommit(commit));
            for (RevCommit later : walk) {
                authors.add(later.getAuthorIdent().getName());
            }
        }
        return authors;
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(AuthoredWrite.class)
    @DisplayName("GDR-DIR-6, GDR-DIR-7: an instance that has not fetched refuses the write of an administrator erased on another one, and main holds no commit of the erased pseudonym after its erasure")
    void shouldRefuseWriteOfAuthorErasedOnAnotherInstance(AuthoredWrite write, @Remote LocalRemote remote)
            throws Exception {
        var pseudonyms = new Pseudonyms();
        var entries = new Entries(pseudonyms.next(), pseudonyms.next());
        Map<String, String> files = new TreeMap<>();
        files.put(path(entries.bound()), "subject-hash: " + value(SubjectHash.of(AUTHORITY, word()))
                + "\nconfirmed: 2026-11-18\nname: " + word() + "\n" + memberships() + "since: 2026-11-17\n");
        files.put(path(entries.unbound()), "name: " + word() + "\n" + memberships() + "since: 2026-11-17\n");
        commitOnMain(remote.repository(), erasing.with(erased.with(files)));
        var alias = word();
        List<DirectoryFixtures.Opened> opened = new ArrayList<>();

        try {
            var first = attached(remote, alias, opened);
            var second = attached(remote, alias, opened);
            value(first.erase(erased.pseudonym(), erasing.caller(), attestation()));
            ObjectId erasure = mainCommit(remote.repository()).getId();
            var stillResolved = second.pseudonym(erased.authority(), erased.subject());

            var result = write.by(second, erased.caller(), entries);

            assertAll(
                    () -> assertEquals(erased.pseudonym(), value(stillResolved),
                            "the control: the second instance has not fetched and still resolves the erased author"),
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.REFUSED), result.outcome(),
                            () -> "refused on the tip, was " + result.outcome() + " " + result.detail()),
                    () -> assertEquals(GitPersonDirectory.AUTHOR_NOT_BOUND_DETAIL, result.detail(),
                            "the detail the other writes give"),
                    () -> assertEquals(erasure, mainCommit(remote.repository()).getId(),
                            "nothing is pushed by a person without an entry on the tip"),
                    () -> assertFalse(authorsAfter(remote.repository(), erasure).contains(erased.pseudonym()),
                            "main holds no commit authored by the erased pseudonym after its erasure"));
        } finally {
            opened.forEach(DirectoryFixtures.Opened::close);
        }
    }
}
