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

import static de.cuioss.git.document.directory.DirectoryFixtures.catalogs;
import static de.cuioss.git.document.directory.DirectoryFixtures.commitOnMain;
import static de.cuioss.git.document.directory.DirectoryFixtures.directory;
import static de.cuioss.git.document.directory.DirectoryFixtures.holdersOf;
import static de.cuioss.git.document.directory.DirectoryFixtures.open;
import static de.cuioss.git.document.directory.DirectoryFixtures.tree;
import static de.cuioss.git.document.directory.DirectoryFixtures.value;
import static de.cuioss.git.document.directory.DirectoryFixtures.word;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;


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
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.api.io.TempDir;

/**
 * GDR-DIR-4: a pseudonym resolves to its entry, bound or unbound, or to a former member with the memberships of
 * {@code erasures.yaml}; a role in a team resolves to the pseudonyms holding it. While the file or one of its items
 * does not read, a pseudonym without an entry is {@code UNAVAILABLE}; {@link UnreadableErasuresTest} holds the cases of
 * a file that stops reading on a running directory.
 */
@EnableGeneratorController
@EnableTestLogger(rootLevel = TestLogLevel.INFO)
@DisplayName("Person resolution: GDR-DIR-4")
class PersonResolutionTest {

    private static final String PAYMENTS = "catalogs/team/payments";
    private static final String BILLING = "catalogs/team/billing";
    private static final String CHAMPION = "catalogs/role/security-champion";
    private static final String LEAD = "catalogs/role/lead";

    /** Ascending pseudonyms, so the expected order of the holders is known. */
    private static final String BOUND = "p-00000000000000000000000001";
    private static final String UNBOUND = "p-00000000000000000000000002";
    private static final String OTHER_ROLE = "p-00000000000000000000000003";
    private static final String ERASED = "p-00000000000000000000000004";

    /** A blob id of the form of {@code image.id}, 40 lowercase hex digits. */
    private static final String BLOB_ID = "0123456789abcdef".repeat(2) + "01234567";

    @TempDir
    Path temp;

    private static String memberships(String... pairs) {
        var text = new StringBuilder("memberships:\n");
        for (int index = 0; index < pairs.length; index += 2) {
            text.append("  - team: ").append(pairs[index]).append("\n    role: ").append(pairs[index + 1])
                    .append('\n');
        }
        return text.toString();
    }

    private static Map<String, String> files() {
        Map<String, String> files = new TreeMap<>();
        files.put(PersonIndex.PERSONS + BOUND + ".yaml", "subject-hash: " + value(SubjectHash.of(word(), word()))
                + "\nname: " + word() + "\n" + memberships(PAYMENTS, CHAMPION, BILLING, LEAD)
                + "since: 2026-11-17\nconfirmed: 2026-11-18\n");
        files.put(PersonIndex.PERSONS + UNBOUND + ".yaml", "name: " + word() + "\n" + memberships(PAYMENTS, CHAMPION)
                + "since: 2026-11-17\n");
        files.put(PersonIndex.PERSONS + OTHER_ROLE + ".yaml", "name: " + word() + "\n" + memberships(PAYMENTS, LEAD)
                + "since: 2026-11-17\n");
        files.put(PersonIndex.ERASURES, "- pseudonym: " + ERASED + "\n  date: 2026-11-17\n  memberships:\n"
                + "    - team: " + PAYMENTS + "\n      role: " + CHAMPION + "\n");
        return files;
    }

    private GitPersonDirectory configured(LocalRemote remote, Map<String, String> files, String alias)
            throws IOException {
        commitOnMain(remote.repository(), files);
        return value(GitPersonDirectory.from(tree(directory(alias), GitPersonDirectory.PROVIDER_ID)));
    }

    @Test
    @DisplayName("GDR-DIR-4: a pseudonym resolves to its entry, bound and unbound alike")
    void shouldResolveBoundAndUnboundEntries(@Remote LocalRemote remote) throws Exception {
        var alias = word();
        var persons = configured(remote, files(), alias);

        try (var opened = open(remote, alias, tree(directory(alias), GitPersonDirectory.PROVIDER_ID), temp,
                     List.of(persons))) {
            value(persons.attach(opened.writer(), opened.repository(), catalogs(opened)));

            assertAll(
                    () -> assertEquals(Set.of(new Membership(PAYMENTS, CHAMPION), new Membership(BILLING, LEAD)),
                            ((PersonEntry.Member) value(persons.entry(BOUND))).memberships(), "a bound entry"),
                    () -> assertEquals(BOUND, value(persons.entry(BOUND)).pseudonym(), "its pseudonym"),
                    () -> assertEquals(Set.of(new Membership(PAYMENTS, CHAMPION)),
                            ((PersonEntry.Member) value(persons.entry(UNBOUND))).memberships(),
                            "an unbound entry"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-4: an erased pseudonym resolves to a former member with the recorded memberships")
    void shouldResolveErasedPseudonymToFormerMember(@Remote LocalRemote remote) throws Exception {
        var alias = word();
        var persons = configured(remote, files(), alias);

        try (var opened = open(remote, alias, tree(directory(alias), GitPersonDirectory.PROVIDER_ID), temp,
                     List.of(persons))) {
            value(persons.attach(opened.writer(), opened.repository(), catalogs(opened)));

            assertEquals(new PersonEntry.FormerMember(ERASED, Set.of(new Membership(PAYMENTS, CHAMPION))),
                    value(persons.entry(ERASED)), "the former member");
        }
    }

    @Test
    @DisplayName("GDR-DIR-4: holders returns exactly the pseudonyms holding the role in the team, no former member")
    void shouldResolveHolders(@Remote LocalRemote remote) throws Exception {
        var alias = word();
        var persons = configured(remote, files(), alias);

        try (var opened = open(remote, alias, tree(directory(alias), GitPersonDirectory.PROVIDER_ID), temp,
                     List.of(persons))) {
            value(persons.attach(opened.writer(), opened.repository(), catalogs(opened)));

            assertAll(
                    () -> assertEquals(List.of(BOUND, UNBOUND), value(holdersOf(persons, PAYMENTS, CHAMPION)),
                            "the holders, former members excluded"),
                    () -> assertEquals(List.of(OTHER_ROLE), value(holdersOf(persons, PAYMENTS, LEAD)), "another role"),
                    () -> assertEquals(List.of(BOUND), value(holdersOf(persons, BILLING, LEAD)), "another team"),
                    () -> assertEquals(List.of(), value(holdersOf(persons, BILLING, CHAMPION)), "nobody"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-4: a malformed item of erasures.yaml is left out alone and logged with its position, and its pseudonym is UNAVAILABLE")
    void shouldSkipMalformedErasureItem(@Remote LocalRemote remote) throws Exception {
        var files = files();
        files.put(PersonIndex.ERASURES, "- pseudonym: " + ERASED + "\n  date: yesterday\n  memberships: []\n");
        var alias = word();
        var persons = configured(remote, files, alias);

        try (var opened = open(remote, alias, tree(directory(alias), GitPersonDirectory.PROVIDER_ID), temp,
                     List.of(persons))) {
            value(persons.attach(opened.writer(), opened.repository(), catalogs(opened)));

            assertAll(
                    () -> assertEquals(StoreOutcome.UNAVAILABLE, persons.entry(ERASED).outcome(),
                            "whether the pseudonym of the malformed item was erased cannot be told"),
                    () -> assertEquals(GitPersonDirectory.ERASURE_ITEM_UNREADABLE_DETAIL,
                            persons.entry(ERASED).detail(), "the detail names the rule"),
                    () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                            "GIT_DIRECTORY-100: Skipped the entry " + PersonIndex.ERASURES + ": [0].date"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-4: a malformed item and a duplicate pseudonym of erasures.yaml are skipped, every other item stays a former member")
    void shouldKeepOtherErasureItemsWhenOneIsMalformedOrDuplicate(@Remote LocalRemote remote) throws Exception {
        String second = "p-00000000000000000000000005";
        String third = "p-00000000000000000000000006";
        var files = files();
        files.put(PersonIndex.ERASURES, "- pseudonym: " + ERASED + "\n  date: 2026-11-17\n  memberships: []\n"
                + "- pseudonym: " + second + "\n  date: yesterday\n  memberships: []\n"
                + "- pseudonym: " + ERASED + "\n  date: 2026-11-18\n  memberships:\n"
                + "    - team: " + PAYMENTS + "\n      role: " + CHAMPION + "\n"
                + "- pseudonym: " + third + "\n  date: 2026-11-19\n  memberships: []\n");
        var alias = word();
        var persons = configured(remote, files, alias);

        try (var opened = open(remote, alias, tree(directory(alias), GitPersonDirectory.PROVIDER_ID), temp,
                     List.of(persons))) {
            value(persons.attach(opened.writer(), opened.repository(), catalogs(opened)));

            assertAll(
                    () -> assertEquals(new PersonEntry.FormerMember(ERASED, Set.of()), value(persons.entry(ERASED)),
                            "the first item of a duplicate pseudonym holds it"),
                    () -> assertEquals(new PersonEntry.FormerMember(third, Set.of()), value(persons.entry(third)),
                            "an item after the skipped ones stays a former member"),
                    () -> assertEquals(StoreOutcome.UNAVAILABLE, persons.entry(second).outcome(),
                            "the malformed item is left out, so its pseudonym is not known to have no entry"),
                    () -> assertEquals(GitPersonDirectory.ERASURE_ITEM_UNREADABLE_DETAIL,
                            persons.entry(second).detail(), "the detail names the rule"),
                    () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                            "GIT_DIRECTORY-100: Skipped the entry " + PersonIndex.ERASURES + ": [1].date"),
                    () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                            "GIT_DIRECTORY-100: Skipped the entry " + PersonIndex.ERASURES
                                    + ": [2].pseudonym: duplicate pseudonym"),
                    () -> LogAsserts.assertNoLogMessagePresent(TestLogLevel.WARN, "GIT_DIRECTORY-101"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-4: a second item of a pseudonym is skipped and hides nobody, so a pseudonym without an entry stays NOT_FOUND")
    void shouldKeepNotFoundBesideDuplicateErasureItem(@Remote LocalRemote remote) throws Exception {
        var files = files();
        files.put(PersonIndex.ERASURES, "- pseudonym: " + ERASED + "\n  date: 2026-11-17\n  memberships: []\n"
                + "- pseudonym: " + ERASED + "\n  date: 2026-11-18\n  memberships: []\n");
        var alias = word();
        var persons = configured(remote, files, alias);

        try (var opened = open(remote, alias, tree(directory(alias), GitPersonDirectory.PROVIDER_ID), temp,
                     List.of(persons))) {
            value(persons.attach(opened.writer(), opened.repository(), catalogs(opened)));
            var withoutEntry = persons.entry("p-00000000000000000000000005");

            assertAll(
                    () -> assertEquals(new PersonEntry.FormerMember(ERASED, Set.of()), value(persons.entry(ERASED)),
                            "the first item holds the pseudonym"),
                    () -> assertEquals(new StoreResult.PassedOn(GitOutcome.NOT_FOUND), withoutEntry.outcome(),
                            "every item reads, so a pseudonym without an entry has none"),
                    () -> assertEquals(GitPersonDirectory.NO_ENTRY, withoutEntry.detail(), "with its detail"),
                    () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                            "GIT_DIRECTORY-100: Skipped the entry " + PersonIndex.ERASURES
                                    + ": [1].pseudonym: duplicate pseudonym"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-4: a pseudonym with an entry and an item of erasures.yaml resolves to the member")
    void shouldPreferMemberOverErasureItem(@Remote LocalRemote remote) throws Exception {
        var files = files();
        files.put(PersonIndex.ERASURES, "- pseudonym: " + UNBOUND + "\n  date: 2026-11-17\n  memberships: []\n");
        var alias = word();
        var persons = configured(remote, files, alias);

        try (var opened = open(remote, alias, tree(directory(alias), GitPersonDirectory.PROVIDER_ID), temp,
                     List.of(persons))) {
            value(persons.attach(opened.writer(), opened.repository(), catalogs(opened)));

            assertEquals(Set.of(new Membership(PAYMENTS, CHAMPION)),
                    ((PersonEntry.Member) value(persons.entry(UNBOUND))).memberships(), "the member wins");
        }
    }

    @Test
    @DisplayName("GDR-DIR-4 and GDR-NFR-3: a person entry whose name is a number is left out alone, naming no value")
    void shouldSkipEntryWithNumberAsName(@Remote LocalRemote remote) throws Exception {
        String numbered = "p-00000000000000000000000007";
        var files = files();
        files.put(PersonIndex.PERSONS + numbered + ".yaml", "name: 4242\n" + memberships(PAYMENTS, CHAMPION)
                + "since: 2026-11-17\n");
        var alias = word();
        var persons = configured(remote, files, alias);

        try (var opened = open(remote, alias, tree(directory(alias), GitPersonDirectory.PROVIDER_ID), temp,
                     List.of(persons))) {
            value(persons.attach(opened.writer(), opened.repository(), catalogs(opened)));

            assertAll(
                    () -> assertEquals(GitPersonDirectory.ENTRY_UNREADABLE_DETAIL, persons.entry(numbered).detail(),
                            "the entry is left out, which is not the same as none"),
                    () -> assertEquals(BOUND, value(persons.entry(BOUND)).pseudonym(), "the others are read"),
                    () -> assertEquals(List.of(BOUND, UNBOUND), value(holdersOf(persons, PAYMENTS, CHAMPION)),
                            "the holders without the entry left out"),
                    () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                            "GIT_DIRECTORY-100: Skipped the entry " + PersonIndex.PERSONS + numbered + ".yaml: name"),
                    () -> LogAsserts.assertNoLogMessagePresent(TestLogLevel.WARN, "4242"));
        }
    }

    @Test
    // each entry breaks one rule of the reading of contacts, initials or image; its pseudonym is ascending after those
    // of files(), and the position the log names is the rule it breaks
    @DisplayName("GDR-DIR-4, GDR-DIR-16, GDR-DIR-17, GDR-DIR-18: an entry with malformed contacts, initials or image is left out alone, logged with the position")
    void shouldSkipEntriesWithMalformedContactsInitialsOrImage(@Remote LocalRemote remote) throws Exception {
        String id = "\n  id: " + BLOB_ID + "\n";
        // the keys of each malformed entry and the position of the rule it breaks
        List<List<String>> malformed = List.of(
                List.of("contacts: " + word() + "\n", "contacts"),
                List.of("contacts:\n  - " + word() + "\n", "contacts[0]"),
                List.of("contacts:\n  - type: ' '\n    value: " + word() + "\n", "contacts[0].type"),
                List.of("contacts:\n  - type: email\n    value: ' '\n", "contacts[0].value"),
                List.of("contacts:\n  - type: email\n    value: " + word() + "\n    preferred: '1'\n",
                        "contacts[0].preferred"),
                List.of("initials: A\n", "initials"),
                List.of("initials: ab\n", "initials"),
                List.of("initials: ABCDEFG\n", "initials"),
                List.of("image: " + word() + "\n", "image"),
                List.of("image:\n  format: '../x'" + id, "image.format"),
                List.of("image:\n  format: JPG" + id, "image.format"),
                List.of("image:\n  format: png\n  id: " + word() + "\n", "image.id"));
        var files = files();
        List<String> pseudonyms = new ArrayList<>();
        for (int index = 0; index < malformed.size(); index++) {
            String pseudonym = "p-000000000000000000000000" + (10 + index);
            pseudonyms.add(pseudonym);
            files.put(PersonIndex.PERSONS + pseudonym + ".yaml", "name: " + word() + "\n"
                    + memberships(PAYMENTS, CHAMPION) + malformed.get(index).getFirst() + "since: 2026-11-17\n");
        }
        var alias = word();
        var persons = configured(remote, files, alias);

        try (var opened = open(remote, alias, tree(directory(alias), GitPersonDirectory.PROVIDER_ID), temp,
                     List.of(persons))) {
            value(persons.attach(opened.writer(), opened.repository(), catalogs(opened)));

            List<Executable> checks = new ArrayList<>();
            for (int index = 0; index < malformed.size(); index++) {
                String pseudonym = pseudonyms.get(index);
                String position = malformed.get(index).get(1);
                checks.add(() -> assertEquals(GitPersonDirectory.ENTRY_UNREADABLE_DETAIL, persons.entry(pseudonym).detail(),
                        () -> "the entry breaking " + position + " is left out"));
                checks.add(() -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                        "GIT_DIRECTORY-100: Skipped the entry " + PersonIndex.PERSONS + pseudonym + ".yaml: "
                                + position + ":"));
            }
            checks.add(() -> assertEquals(BOUND, value(persons.entry(BOUND)).pseudonym(), "the others are read"));
            checks.add(() -> assertEquals(List.of(BOUND, UNBOUND), value(holdersOf(persons, PAYMENTS, CHAMPION)),
                    "the holders without the entries left out"));
            assertAll(checks);
        }
    }

    @Test
    @DisplayName("GDR-DIR-4, GDR-DIR-16, GDR-DIR-17, GDR-DIR-18: an entry with well-formed contacts, initials and image is read, the control of the malformed ones")
    void shouldReadEntryWithWellFormedContactsInitialsAndImage(@Remote LocalRemote remote) throws Exception {
        String wellFormed = "p-00000000000000000000000050";
        String address = word() + "@" + word() + ".example";
        var files = files();
        files.put(PersonIndex.PERSONS + wellFormed + ".yaml", "name: " + word() + "\n" + memberships(PAYMENTS, CHAMPION)
                + "contacts:\n  - type: email\n    value: " + address + "\n    preferred: true\n"
                + "initials: AB\nimage:\n  format: jpg\n  id: " + BLOB_ID + "\nsince: 2026-11-17\n");
        var alias = word();
        var persons = configured(remote, files, alias);

        try (var opened = open(remote, alias, tree(directory(alias), GitPersonDirectory.PROVIDER_ID), temp,
                     List.of(persons))) {
            value(persons.attach(opened.writer(), opened.repository(), catalogs(opened)));

            var member = (PersonEntry.Member) value(persons.entry(wellFormed));
            assertAll(
                    () -> assertEquals(List.of(new PersonEntry.Contact("email", address, true)),
                            member.contacts(), "the contacts"),
                    () -> assertEquals("AB", member.initials(), "the initials"),
                    () -> assertEquals(new PersonEntry.Image("jpg", BLOB_ID), member.image(), "the image"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-4: an erasures.yaml that is no sequence is logged, and an erased pseudonym is UNAVAILABLE while the members are answered")
    void shouldAnswerUnavailableWhileErasuresAreNoSequence(@Remote LocalRemote remote) throws Exception {
        var files = files();
        files.put(PersonIndex.ERASURES, "pseudonym: " + ERASED + "\n");
        var alias = word();
        var persons = configured(remote, files, alias);

        try (var opened = open(remote, alias, tree(directory(alias), GitPersonDirectory.PROVIDER_ID), temp,
                     List.of(persons))) {
            value(persons.attach(opened.writer(), opened.repository(), catalogs(opened)));

            assertAll(
                    () -> assertEquals(StoreOutcome.UNAVAILABLE, persons.entry(ERASED).outcome(),
                            "whether the pseudonym was erased cannot be told"),
                    () -> assertEquals(GitPersonDirectory.ERASURES_UNREADABLE_DETAIL, persons.entry(ERASED).detail(),
                            "the detail names the rule"),
                    () -> assertEquals(BOUND, value(persons.entry(BOUND)).pseudonym(), "a member is still answered"),
                    () -> assertEquals(List.of(BOUND, UNBOUND), value(holdersOf(persons, PAYMENTS, CHAMPION)),
                            "and so are the holders of a role"),
                    () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                            "GIT_DIRECTORY-101: Refused in repository " + alias + " the file " + PersonIndex.ERASURES));
        }
    }
}
