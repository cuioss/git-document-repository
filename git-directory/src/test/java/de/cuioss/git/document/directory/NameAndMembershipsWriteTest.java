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
import static de.cuioss.git.document.directory.DirectoryFixtures.boundAdministrator;
import static de.cuioss.git.document.directory.DirectoryFixtures.commitOnMain;
import static de.cuioss.git.document.directory.DirectoryFixtures.email;
import static de.cuioss.git.document.directory.DirectoryFixtures.fileOnMain;
import static de.cuioss.git.document.directory.DirectoryFixtures.holdersOf;
import static de.cuioss.git.document.directory.DirectoryFixtures.hookedSigning;
import static de.cuioss.git.document.directory.DirectoryFixtures.loggedIn;
import static de.cuioss.git.document.directory.DirectoryFixtures.mainCommit;
import static de.cuioss.git.document.directory.DirectoryFixtures.openPersons;
import static de.cuioss.git.document.directory.DirectoryFixtures.tree;
import static de.cuioss.git.document.directory.DirectoryFixtures.value;
import static de.cuioss.git.document.directory.DirectoryFixtures.word;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.LogRecord;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.store.Attestation;
import de.cuioss.git.document.store.Caller;
import de.cuioss.git.document.store.Membership;
import de.cuioss.git.document.store.PersonEntry;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.Trailer;
import de.cuioss.git.document.testing.GitGenerators;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.TestLoggerFactory;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * GDR-DIR-2: the write of the name and the memberships of a bound entry,
 * {@link GitPersonDirectory#saveNameAndMemberships}, through a real {@code StoreWriter} over a {@code git-testing}
 * local remote whose {@code main} holds the persons and the catalogs of {@link TagFixtures}. The person or an
 * administrator changes both in one attested commit that keeps the pseudonym, the subject hash, {@code since}, the
 * contacts, the initials and the image; the person's own write is a confirmation, an administrator's is none. What
 * reads the memberships follows: the holders of a role, on the writing instance and on one that fetched, and the item
 * of a later erasure. No commit message, trailer, detail or log line carries a name or a membership (GDR-NFR-3).
 * Today comes from the clock seam of {@link GitPersonDirectory}.
 */
@EnableGeneratorController
@EnableTestLogger(rootLevel = TestLogLevel.TRACE)
@DisplayName("The write of name and memberships of a bound entry: GDR-DIR-2")
class NameAndMembershipsWriteTest {

    private static final String AUTHORITY = "https://idp.example";
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 1);
    private static final LocalDate CONFIRMED = LocalDate.of(2026, 11, 18);
    private static final String CONFIRMED_LINE = "confirmed: " + CONFIRMED + "\n";
    private static final String SINCE_LINE = "since: 2026-11-17\n";
    private static final String NOTE_LINE = "note: kept\n";
    private static final Membership PAYMENTS_CHAMPION = new Membership("catalogs/team/payments",
            "catalogs/role/champion");
    private static final Membership BILLING_LEAD = new Membership("catalogs/team/billing", "catalogs/role/lead");
    private static final Membership ENGINEERING_CHAMPION = new Membership("catalogs/team/engineering",
            "catalogs/role/champion");
    private static final Set<Membership> OLD = Set.of(PAYMENTS_CHAMPION);
    private static final Set<Membership> NEW = Set.of(BILLING_LEAD, ENGINEERING_CHAMPION);
    private static final String GIP = "catalogs/company/gip";
    private static final String JAVA = "catalogs/skill/java";
    private static final String AUDIT = "catalogs/skill/audit";

    @TempDir
    Path temp;

    /** Every detail the code produced. */
    private final List<String> details = new ArrayList<>();

    /** The alias and the configuration every instance of a test shares. */
    private final String alias = word();
    private final Map<String, Object> tree = tree(TagFixtures.section(alias), GitPersonDirectory.PROVIDER_ID);

    /** One instance of the application: the directory, its catalogs and the clone both are attached to. */
    private record Instance(GitPersonDirectory directory, DirectoryFixtures.Opened opened) implements AutoCloseable {

        @Override
        public void close() {
            opened.close();
        }
    }

    private static String path(String pseudonym) {
        return PersonIndex.PERSONS + pseudonym + ".yaml";
    }

    /**
     * A bound entry written by hand: a champion of payments, confirmed weeks ago, with initials, so no write has any
     * to assign, and with a further key an operator added.
     */
    private static String boundEntry(String subject, String name) {
        return "subject-hash: " + value(SubjectHash.of(AUTHORITY, subject)) + "\n" + CONFIRMED_LINE + "name: " + name
                + "\nmemberships:\n  - team: catalogs/team/payments\n    role: catalogs/role/champion\n"
                + "initials: \"QXZ\"\n" + SINCE_LINE + NOTE_LINE;
    }

    /** The files of {@link TagFixtures} with one entry file. */
    private static Map<String, String> filesWith(String pseudonym, String entry) {
        var files = TagFixtures.files();
        files.put(path(pseudonym), entry);
        return files;
    }

    /** Opens a clone of the remote and attaches new catalogs and a new directory to it, today being {@link #TODAY}. */
    private Instance instance(LocalRemote remote, AtomicReference<Runnable> beforeSign) {
        var directory = value(GitPersonDirectory.from(tree, new Pseudonyms()::next, () -> {
        }, Clock.fixed(TODAY.atStartOfDay().toInstant(ZoneOffset.UTC), ZoneOffset.UTC)));
        var catalogs = value(Catalogs.from(tree));
        var opened = openPersons(remote, alias, tree, temp, directory, hookedSigning(beforeSign));
        value(catalogs.attach(opened.writer(), opened.repository()));
        value(directory.attach(opened.writer(), opened.repository(), catalogs));
        return new Instance(directory, opened);
    }

    private Instance instance(LocalRemote remote) {
        return instance(remote, new AtomicReference<>(() -> {
        }));
    }

    /** Records the detail of a result for the check of GDR-NFR-3 and returns the result. */
    private <V> DirectoryResult<V> recorded(DirectoryResult<V> result) {
        details.add(String.valueOf(result.detail()));
        return result;
    }

    /** The entry of a pseudonym, which must be a member. */
    private static PersonEntry.Member member(GitPersonDirectory persons, String pseudonym) {
        return assertInstanceOf(PersonEntry.Member.class, value(persons.entry(pseudonym)), "a member");
    }

    /** The entry file of a pseudonym on {@code main} of the remote. */
    private static String fileOf(LocalRemote remote, String pseudonym) throws IOException {
        return fileOnMain(remote.repository(), path(pseudonym)).orElse("");
    }

    /** A member with another name and other memberships, everything else as it holds it. */
    private static PersonEntry.Member changed(PersonEntry.Member member, String name, Set<Membership> memberships) {
        return new PersonEntry.Member(member.pseudonym(), name, memberships, member.contacts(), member.initials(),
                member.image(), member.tags());
    }

    /** Creates the bound entry of a new pair, a champion of payments, and returns its pair. */
    private Caller created(GitPersonDirectory persons) {
        var pair = loggedIn(persons, AUTHORITY);
        value(recorded(persons.create(pair.authority(), pair.subject(), word(), OLD, List.of(), attestation())));
        return pair;
    }

    private static String pseudonymOf(GitPersonDirectory persons, Caller pair) {
        return value(persons.pseudonym(pair.authority(), pair.subject()));
    }

    /**
     * Asserts that no recorded detail, no log text and no message, trailer or identity of a commit reachable from
     * {@code main} carries the text.
     */
    private void assertNotDisclosed(Repository remote, String secret) throws IOException {
        List<String> texts = new ArrayList<>(details);
        for (LogRecord logRecord : List.copyOf(TestLoggerFactory.getTestHandler().getRecords())) {
            texts.add(String.valueOf(logRecord.getMessage()));
            if (logRecord.getParameters() != null) {
                for (Object parameter : logRecord.getParameters()) {
                    texts.add(String.valueOf(parameter));
                }
            }
        }
        try (var walk = new RevWalk(remote)) {
            walk.markStart(walk.parseCommit(remote.exactRef(MainTip.MAIN).getObjectId()));
            for (RevCommit commit : walk) {
                texts.add(commit.getFullMessage());
                texts.add(commit.getAuthorIdent().toExternalString());
                texts.add(commit.getCommitterIdent().toExternalString());
                commit.getFooterLines().forEach(footer -> texts.add(footer.getKey() + ": " + footer.getValue()));
            }
        }
        assertFalse(texts.isEmpty(), "texts to check");
        for (String text : texts) {
            assertFalse(text.contains(secret), () -> "a name or a membership in: " + text);
        }
    }

    @Test
    @DisplayName("GDR-DIR-2, GDR-DIR-5 and GDR-NFR-3: the person changes the own name and memberships in one attested commit that confirms the entry and keeps pseudonym, subject hash, since, contacts, initials and image")
    void shouldChangeNameAndMembershipsAsThePerson(@Remote LocalRemote remote) throws Exception {
        var secrets = GitGenerators.distinctTexts();
        String oldName = secrets.next();
        String newName = secrets.next();
        Set<Membership> planted = Set.of(new Membership(secrets.next(), secrets.next()));
        String pseudonym = new Pseudonyms().next();
        String subject = word();
        commitOnMain(remote.repository(), filesWith(pseudonym, boundEntry(subject, oldName)));

        try (var instance = instance(remote)) {
            var persons = instance.directory();
            var pair = Caller.of(AUTHORITY, subject);
            value(persons.saveContacts(pair, attestation(), pseudonym, List.of(email(true))));
            byte[] image = ProfileImages.png(ProfileImages.dimension(), ProfileImages.dimension(),
                    ProfileImages.data(), false);
            value(persons.saveImage(pair, attestation(), pseudonym, new ByteArrayInputStream(image), image.length));
            var before = member(persons, pseudonym);
            String fileBefore = fileOf(remote, pseudonym);
            RevCommit tip = mainCommit(remote.repository());
            var trailer = new Trailer("Login-" + word(), word());

            var result = recorded(persons.saveNameAndMemberships(pair, value(Attestation.of(trailer)), pseudonym,
                    newName, planted));
            RevCommit commit = mainCommit(remote.repository());
            var after = member(persons, pseudonym);
            String file = fileOf(remote, pseudonym);
            var again = recorded(persons.saveNameAndMemberships(pair, attestation(), pseudonym, newName, planted));
            RevCommit afterTheSame = mainCommit(remote.repository());

            assertAll(
                    () -> assertEquals(TODAY, value(result), "the date of the confirmation the write makes"),
                    () -> assertEquals(1, before.contacts().size(), "the control: the entry holds a contact"),
                    () -> assertNotNull(before.image(), "the control: the entry holds an image"),
                    () -> assertEquals("QXZ", before.initials(), "the control: the entry holds initials"),
                    () -> assertEquals(changed(before, newName, planted), after,
                            "the name and the memberships change, and contacts, initials, image and tags stay"),
                    () -> assertEquals(tip, commit.getParent(0), "one commit"),
                    () -> assertEquals(pseudonym, commit.getAuthorIdent().getName(), "authored by the person"),
                    () -> assertEquals(List.of(trailer.value()), commit.getFooterLines(trailer.key()),
                            "which carries the attestation"),
                    () -> assertTrue(fileBefore.contains(CONFIRMED_LINE), "the control: confirmed weeks ago"),
                    () -> assertTrue(file.contains("confirmed: \"" + TODAY + "\"\n"),
                            () -> "the person's own write confirms the entry: " + file),
                    () -> assertTrue(file.startsWith("subject-hash: " + value(SubjectHash.of(AUTHORITY, subject))
                            + "\n"), "the subject hash stays"),
                    () -> assertTrue(file.contains(SINCE_LINE), "since stays"),
                    () -> assertTrue(file.contains(NOTE_LINE), "a further key is kept"),
                    () -> assertFalse(file.contains(oldName), "the old name is gone from the file"),
                    () -> assertEquals(pseudonym, value(persons.pseudonym(AUTHORITY, subject)),
                            "the pair stays bound to its pseudonym"),
                    () -> assertEquals(TODAY, value(again), "the same values answer the date the entry holds"),
                    () -> assertEquals(commit, afterTheSame, "and write no commit"));
            assertNotDisclosed(remote.repository(), oldName);
            assertNotDisclosed(remote.repository(), newName);
            for (Membership membership : planted) {
                assertNotDisclosed(remote.repository(), membership.team());
                assertNotDisclosed(remote.repository(), membership.role());
            }
        }
    }

    @Test
    @DisplayName("GDR-DIR-2, GDR-DIR-5: an administrator changes the name and memberships of a bound entry in one commit that leaves confirmed and every other line")
    void shouldChangeNameAndMembershipsAsAnAdministrator(@Remote LocalRemote remote) throws Exception {
        String pseudonym = new Pseudonyms().next();
        String subject = word();
        String oldName = word();
        String newName = word();
        commitOnMain(remote.repository(), filesWith(pseudonym, boundEntry(subject, oldName)));

        try (var instance = instance(remote)) {
            var persons = instance.directory();
            var administrator = boundAdministrator(persons, AUTHORITY);
            String administratorPseudonym = pseudonymOf(persons, administrator);
            var before = member(persons, pseudonym);
            RevCommit tip = mainCommit(remote.repository());

            var result = recorded(persons.saveNameAndMemberships(administrator, attestation(), pseudonym, newName,
                    NEW));
            RevCommit commit = mainCommit(remote.repository());
            var after = member(persons, pseudonym);
            String file = fileOf(remote, pseudonym);
            var again = recorded(persons.saveNameAndMemberships(administrator, attestation(), pseudonym, newName,
                    NEW));
            RevCommit afterTheSame = mainCommit(remote.repository());

            assertAll(
                    () -> assertEquals(CONFIRMED, value(result),
                            "the date of the last confirmation, which an administrator's write does not make"),
                    () -> assertEquals(changed(before, newName, NEW), after,
                            "the name and the memberships change, and nothing else"),
                    () -> assertEquals(tip, commit.getParent(0), "one commit"),
                    () -> assertEquals(administratorPseudonym, commit.getAuthorIdent().getName(),
                            "authored by the administrator"),
                    () -> assertTrue(file.contains(CONFIRMED_LINE), () -> "confirmed stays as written: " + file),
                    () -> assertTrue(file.contains("initials: \"QXZ\"\n"), "the initials stay with a new name"),
                    () -> assertTrue(file.contains(SINCE_LINE), "since stays"),
                    () -> assertTrue(file.contains(NOTE_LINE), "a further key is kept"),
                    () -> assertEquals(pseudonym, value(persons.pseudonym(AUTHORITY, subject)),
                            "the pair stays bound to its pseudonym"),
                    () -> assertEquals(CONFIRMED, value(again), "the same values answer the date the entry holds"),
                    () -> assertEquals(commit, afterTheSame, "and write no commit"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-2, GDR-DIR-12: the write with tags sets name, memberships and tags in one commit, the write without tags keeps them, and an invalid tag writes nothing")
    void shouldSetTagsInTheSameCommit(@Remote LocalRemote remote) throws Exception {
        String pseudonym = new Pseudonyms().next();
        String subject = word();
        commitOnMain(remote.repository(), filesWith(pseudonym, boundEntry(subject, word())));

        try (var instance = instance(remote)) {
            var persons = instance.directory();
            var pair = Caller.of(AUTHORITY, subject);
            var administrator = boundAdministrator(persons, AUTHORITY);
            String name = word();
            RevCommit tip = mainCommit(remote.repository());

            value(recorded(persons.saveNameAndMemberships(pair, attestation(), pseudonym, name, NEW,
                    List.of(GIP, JAVA))));
            RevCommit withTags = mainCommit(remote.repository());
            var afterTags = member(persons, pseudonym);
            var refused = recorded(persons.saveNameAndMemberships(administrator, attestation(), pseudonym, word(),
                    OLD, List.of(AUDIT, "catalogs/topic/privacy")));
            RevCommit afterRefusal = mainCommit(remote.repository());
            value(recorded(persons.saveNameAndMemberships(administrator, attestation(), pseudonym, name, OLD)));
            var afterWithout = member(persons, pseudonym);
            value(recorded(persons.saveNameAndMemberships(administrator, attestation(), pseudonym, name, OLD,
                    List.of())));

            assertAll(
                    () -> assertEquals(tip, withTags.getParent(0), "one commit for name, memberships and tags"),
                    () -> assertEquals(List.of(GIP, JAVA), afterTags.tags(), "the tags, in their order"),
                    () -> assertEquals(NEW, afterTags.memberships(), "beside the memberships"),
                    () -> assertEquals(name, afterTags.name(), "and the name"),
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.MALFORMED), refused.outcome(),
                            "an invalid tag"),
                    () -> assertEquals("tags[1]: no tag catalog that applies to persons", refused.detail(),
                            "its position and rule"),
                    () -> assertEquals(withTags, afterRefusal, "nothing is written"),
                    () -> assertEquals(List.of(GIP, JAVA), afterWithout.tags(), "a write without tags keeps them"),
                    () -> assertEquals(OLD, afterWithout.memberships(), "and changes the memberships"),
                    () -> assertEquals(List.of(), member(persons, pseudonym).tags(),
                            "an empty list removes the tags"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-2: the write refuses no membership, a blank name and a team or role a file cannot hold, and writes nothing")
    void shouldRefuseValuesAFirstLoginRefuses(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), TagFixtures.files());

        try (var instance = instance(remote)) {
            var persons = instance.directory();
            var administrator = boundAdministrator(persons, AUTHORITY);
            var pair = created(persons);
            String bound = pseudonymOf(persons, pair);
            var before = member(persons, bound);
            ObjectId tip = mainCommit(remote.repository()).getId();
            String name = word();
            // a membership with a blank team or role cannot be built; one a file cannot hold is refused by the rule
            Set<Membership> blankTeam = Set.of(BILLING_LEAD, new Membership("\uD800", "catalogs/role/lead"));
            Set<Membership> blankRole = Set.of(new Membership("catalogs/team/billing", "\uDC00"));

            var noMembership = recorded(persons.saveNameAndMemberships(pair, attestation(), bound, name, Set.of()));
            var blankName = recorded(persons.saveNameAndMemberships(pair, attestation(), bound, " ", NEW));
            var unwritableName = recorded(persons.saveNameAndMemberships(pair, attestation(), bound, "a\uD800",
                    NEW));
            var ofBlankTeam = recorded(persons.saveNameAndMemberships(pair, attestation(), bound, name, blankTeam));
            var ofBlankRole = recorded(persons.saveNameAndMemberships(administrator, attestation(), bound, name,
                    blankRole));

            assertAll(
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.MALFORMED), noMembership.outcome(),
                            "no membership"),
                    () -> assertEquals(GitPersonDirectory.NO_MEMBERSHIP, noMembership.detail(), "its rule"),
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.MALFORMED), blankName.outcome(),
                            "a blank name"),
                    () -> assertEquals(GitPersonDirectory.BLANK_NAME, blankName.detail(), "its rule"),
                    () -> assertEquals(GitPersonDirectory.BLANK_NAME, unwritableName.detail(),
                            "a name a file cannot hold breaks the same rule"),
                    () -> assertThrows(IllegalArgumentException.class, () -> new Membership(" ", "catalogs/role/lead"),
                            "a membership with a blank team is none"),
                    () -> assertThrows(IllegalArgumentException.class, () -> new Membership("catalogs/team/billing", ""),
                            "nor is one with a blank role"),
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.MALFORMED), ofBlankTeam.outcome(),
                            "a team a file cannot hold"),
                    () -> assertEquals(GitPersonDirectory.BLANK_MEMBERSHIP, ofBlankTeam.detail(), "its rule"),
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.MALFORMED), ofBlankRole.outcome(),
                            "a role a file cannot hold"),
                    () -> assertEquals(GitPersonDirectory.BLANK_MEMBERSHIP, ofBlankRole.detail(), "its rule"),
                    () -> assertEquals(tip, mainCommit(remote.repository()).getId(), "nothing pushed"),
                    () -> assertEquals(before, member(persons, bound), "the entry is as it was"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-2: the write refuses an unbound and a missing entry, a text that is no pseudonym and an author without a bound entry, and writes nothing")
    void shouldRefuseAndWriteNothing(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), TagFixtures.files());

        try (var instance = instance(remote)) {
            var persons = instance.directory();
            var administrator = boundAdministrator(persons, AUTHORITY);
            String unbound = value(persons.saveUnbound(administrator, attestation(), word(), OLD, List.of()));
            var pair = created(persons);
            String bound = pseudonymOf(persons, pair);
            var withoutEntry = loggedIn(persons, AUTHORITY);
            var before = member(persons, bound);
            ObjectId tip = mainCommit(remote.repository()).getId();
            String name = word();

            var ofUnbound = recorded(persons.saveNameAndMemberships(administrator, attestation(), unbound, name,
                    NEW));
            var ofMissing = recorded(persons.saveNameAndMemberships(administrator, attestation(),
                    new Pseudonyms().next(), name, NEW));
            var ofNoPseudonym = recorded(persons.saveNameAndMemberships(administrator, attestation(), "no pseudonym",
                    name, NEW));
            var byAuthorWithoutEntry = recorded(persons.saveNameAndMemberships(withoutEntry, attestation(), bound,
                    name, NEW));

            assertAll(
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.REFUSED), ofUnbound.outcome(),
                            "an unbound entry changes through save"),
                    () -> assertEquals(GitPersonDirectory.NOT_BOUND_DETAIL, ofUnbound.detail(), "the detail"),
                    () -> assertEquals(new DirectoryResult.PassedOn(new StoreResult.PassedOn(GitOutcome.NOT_FOUND)),
                            ofMissing.outcome(), "a pseudonym without an entry"),
                    () -> assertEquals(GitPersonDirectory.NO_ENTRY, ofMissing.detail(), "the detail"),
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.MALFORMED), ofNoPseudonym.outcome(),
                            "a text that is no pseudonym"),
                    () -> assertEquals(GitPersonDirectory.NOT_A_PSEUDONYM, ofNoPseudonym.detail(), "the detail"),
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.REFUSED),
                            byAuthorWithoutEntry.outcome(), "an author without an entry"),
                    () -> assertEquals(GitPersonDirectory.NO_BOUND_ENTRY, byAuthorWithoutEntry.detail(),
                            "refused by the resolution of the author, which answers no pair without an entry"),
                    () -> assertEquals(tip, mainCommit(remote.repository()).getId(), "nothing pushed"),
                    () -> assertEquals(before, member(persons, bound), "the bound entry is as it was"),
                    () -> assertEquals(OLD, member(persons, unbound).memberships(), "and so is the unbound one"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-2: the write refuses an entry that does not read, one it cannot edit without dropping a comment and one the new name makes larger than the reading reads, and is UNAVAILABLE before the attach")
    void shouldRefuseEntriesItCannotWrite(@Remote LocalRemote remote) throws Exception {
        var pseudonyms = new Pseudonyms();
        String unreadable = pseudonyms.next();
        String commented = pseudonyms.next();
        String large = pseudonyms.next();
        var files = TagFixtures.files();
        files.put(path(unreadable), boundEntry(word(), word()).replace(SINCE_LINE, "since: no date\n"));
        files.put(path(commented), boundEntry(word(), word()).replace("memberships:\n",
                "memberships:\n  # the team of the first day\n"));
        files.put(path(large), boundEntry(word(), word()));
        commitOnMain(remote.repository(), files);
        var unattached = value(GitPersonDirectory.from(tree));

        try (var instance = instance(remote)) {
            var persons = instance.directory();
            var administrator = boundAdministrator(persons, AUTHORITY);
            ObjectId tip = mainCommit(remote.repository()).getId();
            String name = word();

            var ofUnreadable = recorded(persons.saveNameAndMemberships(administrator, attestation(), unreadable,
                    name, NEW));
            var ofCommented = recorded(persons.saveNameAndMemberships(administrator, attestation(), commented, name,
                    NEW));
            var ofLarge = recorded(persons.saveNameAndMemberships(administrator, attestation(), large,
                    name.repeat(DirectoryYaml.MAX_FILE_BYTES / name.length() + 1), NEW));
            var beforeAttach = recorded(unattached.saveNameAndMemberships(administrator, attestation(), large, name,
                    NEW));

            assertAll(
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.MALFORMED), ofUnreadable.outcome(),
                            "an entry that does not read is no missing entry"),
                    () -> assertEquals(GitPersonDirectory.ENTRY_UNREADABLE_DETAIL, ofUnreadable.detail(), "its rule"),
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.REFUSED), ofCommented.outcome(),
                            "a comment in the memberships cannot be kept"),
                    () -> assertEquals(GitPersonDirectory.ENTRY_NOT_EDITABLE_DETAIL, ofCommented.detail(),
                            "its rule"),
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.MALFORMED), ofLarge.outcome(),
                            "a file the reading would leave out"),
                    () -> assertEquals(GitPersonDirectory.ENTRY_TOO_LARGE, ofLarge.detail(), "its rule"),
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.UNAVAILABLE),
                            beforeAttach.outcome(), "before the attach"),
                    () -> assertEquals(tip, mainCommit(remote.repository()).getId(), "nothing pushed"));
        }
    }

    @Test
    // the signing key source runs in the window after the first attempt ran its step and before its push and moves
    // main, so the push is refused and the second attempt runs the step on the changed tip
    @DisplayName("GDR-DIR-2, GDR-DIR-7: the write refuses on the tip of an attempt an entry deleted, unbound or unreadable and an author no longer bound since the check before the save, and writes nothing")
    void shouldRefuseOnTheTipOfAnAttempt(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), TagFixtures.files());
        AtomicReference<Runnable> beforeSign = new AtomicReference<>(() -> {
        });
        AtomicReference<ObjectId> moved = new AtomicReference<>();
        String name = word();

        try (var instance = instance(remote, beforeSign)) {
            var persons = instance.directory();
            var administrator = boundAdministrator(persons, AUTHORITY);
            String deleted = pseudonymOf(persons, created(persons));
            String unbound = pseudonymOf(persons, created(persons));
            String broken = pseudonymOf(persons, created(persons));
            String kept = pseudonymOf(persons, created(persons));
            String administratorPath = PersonSave.path(pseudonymOf(persons, administrator));

            beforeSign.set(DirectoryFixtures.changingMain(remote.repository(),
                    files -> files.remove(PersonSave.path(deleted)), moved));
            var ofDeleted = recorded(persons.saveNameAndMemberships(administrator, attestation(), deleted, name,
                    NEW));
            ObjectId afterDeleted = mainCommit(remote.repository()).getId();
            ObjectId deletedMove = moved.get();
            beforeSign.set(DirectoryFixtures.changingMain(remote.repository(),
                    files -> files.computeIfPresent(PersonSave.path(unbound),
                            (_, entry) -> DirectoryFixtures.unbound(entry)), moved));
            var ofUnbound = recorded(persons.saveNameAndMemberships(administrator, attestation(), unbound, name,
                    NEW));
            ObjectId afterUnbound = mainCommit(remote.repository()).getId();
            ObjectId unboundMove = moved.get();
            beforeSign.set(DirectoryFixtures.changingMain(remote.repository(),
                    files -> files.computeIfPresent(PersonSave.path(broken),
                            (_, entry) -> (new String(entry, UTF_8) + "since: no date\n").getBytes(UTF_8)), moved));
            var ofBroken = recorded(persons.saveNameAndMemberships(administrator, attestation(), broken, name, NEW));
            ObjectId afterBroken = mainCommit(remote.repository()).getId();
            ObjectId brokenMove = moved.get();
            beforeSign.set(DirectoryFixtures.changingMain(remote.repository(),
                    files -> files.remove(administratorPath), moved));
            var byUnboundAuthor = recorded(persons.saveNameAndMemberships(administrator, attestation(), kept, name,
                    NEW));
            ObjectId afterAuthor = mainCommit(remote.repository()).getId();

            assertAll(
                    () -> assertEquals(new DirectoryResult.PassedOn(new StoreResult.PassedOn(GitOutcome.NOT_FOUND)),
                            ofDeleted.outcome(), () -> "the entry is deleted meanwhile: " + ofDeleted.detail()),
                    () -> assertEquals(GitPersonDirectory.NO_ENTRY, ofDeleted.detail(), "the detail"),
                    () -> assertEquals(deletedMove, afterDeleted, "nothing pushed after the move"),
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.REFUSED), ofUnbound.outcome(),
                            () -> "the entry is unbound meanwhile: " + ofUnbound.detail()),
                    () -> assertEquals(GitPersonDirectory.NOT_BOUND_DETAIL, ofUnbound.detail(), "the detail"),
                    () -> assertEquals(unboundMove, afterUnbound, "nothing pushed after the move"),
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.MALFORMED), ofBroken.outcome(),
                            () -> "the entry does not read meanwhile: " + ofBroken.detail()),
                    () -> assertEquals(GitPersonDirectory.ENTRY_UNREADABLE_DETAIL, ofBroken.detail(), "the detail"),
                    () -> assertEquals(brokenMove, afterBroken, "nothing pushed after the move"),
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.REFUSED), byUnboundAuthor.outcome(),
                            () -> "the author's entry is deleted meanwhile: " + byUnboundAuthor.detail()),
                    () -> assertEquals(GitPersonDirectory.AUTHOR_NOT_BOUND_DETAIL, byUnboundAuthor.detail(),
                            "the detail"),
                    () -> assertEquals(moved.get(), afterAuthor, "nothing pushed after the move"),
                    () -> assertEquals(List.of(), value(holdersOf(persons, BILLING_LEAD.team(), BILLING_LEAD.role())),
                            "nobody holds a new membership"));
        }
    }

    @Test
    // the hook confirms the entry between the check before the save and the attempt, as a confirm of the person does
    @DisplayName("GDR-DIR-5: an administrator's write answers the date the entry holds on the tip it is saved on")
    void shouldAnswerTheConfirmationOfTheTip(@Remote LocalRemote remote) throws Exception {
        String pseudonym = new Pseudonyms().next();
        commitOnMain(remote.repository(), filesWith(pseudonym, boundEntry(word(), word())));
        AtomicReference<Runnable> beforeSign = new AtomicReference<>(() -> {
        });
        AtomicReference<ObjectId> moved = new AtomicReference<>();
        LocalDate later = CONFIRMED.plusDays(7);

        try (var instance = instance(remote, beforeSign)) {
            var persons = instance.directory();
            var administrator = boundAdministrator(persons, AUTHORITY);
            beforeSign.set(DirectoryFixtures.changingMain(remote.repository(),
                    files -> files.computeIfPresent(path(pseudonym), (_, entry) -> new String(entry, UTF_8)
                            .replace(CONFIRMED_LINE, "confirmed: " + later + "\n").getBytes(UTF_8)), moved));

            var result = recorded(persons.saveNameAndMemberships(administrator, attestation(), pseudonym, word(),
                    NEW));
            String file = fileOf(remote, pseudonym);

            assertAll(
                    () -> assertNotNull(moved.get(), "the control: main moved in the window"),
                    () -> assertEquals(later, value(result), () -> "the date of the tip: " + result.detail()),
                    () -> assertTrue(file.contains("confirmed: " + later + "\n"),
                            () -> "the confirmation made meanwhile stays: " + file));
        }
    }

    @Test
    @DisplayName("GDR-DIR-5: the person's write of the values the entry holds confirms it on a later day, in one commit")
    void shouldConfirmWithUnchangedValuesOnALaterDay(@Remote LocalRemote remote) throws Exception {
        String pseudonym = new Pseudonyms().next();
        String subject = word();
        String name = word();
        commitOnMain(remote.repository(), filesWith(pseudonym, boundEntry(subject, name)));

        try (var instance = instance(remote)) {
            var persons = instance.directory();
            var before = member(persons, pseudonym);
            RevCommit tip = mainCommit(remote.repository());

            var result = recorded(persons.saveNameAndMemberships(Caller.of(AUTHORITY, subject), attestation(),
                    pseudonym, name, OLD));
            RevCommit commit = mainCommit(remote.repository());
            String file = fileOf(remote, pseudonym);

            assertAll(
                    () -> assertEquals(TODAY, value(result), () -> "confirmed today: " + result.detail()),
                    () -> assertEquals(tip, commit.getParent(0), "one commit"),
                    () -> assertTrue(file.contains("confirmed: \"" + TODAY + "\"\n"),
                            () -> "the date is written: " + file),
                    () -> assertEquals(before, member(persons, pseudonym), "the entry is otherwise as it was"));
        }
    }

    @Test
    // the hook changes a line of the entry the write does not own between the check before the save and the attempt
    @DisplayName("GDR-DIR-2: a concurrent change of the entry is kept: the write sets name and memberships onto the entry of the tip")
    void shouldWriteOntoTheEntryOfTheTip(@Remote LocalRemote remote) throws Exception {
        String pseudonym = new Pseudonyms().next();
        String subject = word();
        commitOnMain(remote.repository(), filesWith(pseudonym, boundEntry(subject, word())));
        AtomicReference<Runnable> beforeSign = new AtomicReference<>(() -> {
        });
        AtomicReference<ObjectId> moved = new AtomicReference<>();
        String name = word();

        try (var instance = instance(remote, beforeSign)) {
            var persons = instance.directory();
            beforeSign.set(DirectoryFixtures.changingMain(remote.repository(),
                    files -> files.computeIfPresent(path(pseudonym), (_, entry) -> new String(entry, UTF_8)
                            .replace(NOTE_LINE, "note: changed\n").replace("QXZ", "QXY").getBytes(UTF_8)), moved));

            var result = recorded(persons.saveNameAndMemberships(Caller.of(AUTHORITY, subject), attestation(),
                    pseudonym, name, NEW));
            RevCommit commit = mainCommit(remote.repository());
            String file = fileOf(remote, pseudonym);
            var after = member(persons, pseudonym);

            assertAll(
                    () -> assertEquals(TODAY, value(result), () -> "written: " + result.detail()),
                    () -> assertNotNull(moved.get(), "the control: main moved in the window"),
                    () -> assertEquals(moved.get(), commit.getParent(0).getId(), "the write lands on the moved tip"),
                    () -> assertTrue(file.contains("note: changed\n"), () -> "the concurrent change is kept: " + file),
                    () -> assertEquals("QXY", after.initials(), "also in a field the directory reads"),
                    () -> assertEquals(name, after.name(), "the given name is written"),
                    () -> assertEquals(NEW, after.memberships(), "and the given memberships"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-2, GDR-DIR-13: after the change the holders of the new role answer the entry and those of the old role no longer, on the writing instance and on one that fetched")
    void shouldAnswerTheNewHoldersOnEveryInstance(@Remote LocalRemote remote) throws Exception {
        String pseudonym = new Pseudonyms().next();
        String subject = word();
        commitOnMain(remote.repository(), filesWith(pseudonym, boundEntry(subject, word())));

        try (var writing = instance(remote); var fetching = instance(remote)) {
            var persons = writing.directory();
            var other = fetching.directory();
            var oldBefore = value(holdersOf(persons, PAYMENTS_CHAMPION.team(), PAYMENTS_CHAMPION.role()));
            var oldBeforeOnOther = value(holdersOf(other, PAYMENTS_CHAMPION.team(), PAYMENTS_CHAMPION.role()));
            var newBefore = value(holdersOf(persons, BILLING_LEAD.team(), BILLING_LEAD.role()));

            value(recorded(persons.saveNameAndMemberships(Caller.of(AUTHORITY, subject), attestation(), pseudonym,
                    word(), NEW)));
            var staleOnOther = value(holdersOf(other, BILLING_LEAD.team(), BILLING_LEAD.role()));
            value(fetching.opened().writer().fetch());

            assertAll(
                    () -> assertEquals(List.of(pseudonym), oldBefore, "the control: a holder of the old role"),
                    () -> assertEquals(List.of(pseudonym), oldBeforeOnOther, "on both instances"),
                    () -> assertEquals(List.of(), newBefore, "and none of the new one"),
                    () -> assertEquals(List.of(), staleOnOther, "the control: the other instance has not fetched"),
                    () -> assertEquals(List.of(pseudonym), value(holdersOf(persons, BILLING_LEAD.team(),
                            BILLING_LEAD.role())), "the writing instance answers a new role"),
                    () -> assertEquals(List.of(pseudonym), value(holdersOf(persons, ENGINEERING_CHAMPION.team(),
                            ENGINEERING_CHAMPION.role())), "and the other new role"),
                    () -> assertEquals(List.of(), value(holdersOf(persons, PAYMENTS_CHAMPION.team(),
                            PAYMENTS_CHAMPION.role())), "and no longer the old one"),
                    () -> assertEquals(List.of(pseudonym), value(holdersOf(other, BILLING_LEAD.team(),
                            BILLING_LEAD.role())), "the instance that fetched answers the new role"),
                    () -> assertEquals(List.of(), value(holdersOf(other, PAYMENTS_CHAMPION.team(),
                            PAYMENTS_CHAMPION.role())), "and no longer the old one"),
                    () -> assertEquals(NEW, member(other, pseudonym).memberships(),
                            "the resolution of the pseudonym shows the memberships of today"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-2, GDR-DIR-6: an erasure after the change records the memberships the entry held last")
    void shouldEraseWithTheNewMemberships(@Remote LocalRemote remote) throws Exception {
        String pseudonym = new Pseudonyms().next();
        String subject = word();
        commitOnMain(remote.repository(), filesWith(pseudonym, boundEntry(subject, word())));

        try (var instance = instance(remote)) {
            var persons = instance.directory();
            var administrator = boundAdministrator(persons, AUTHORITY);
            value(recorded(persons.saveNameAndMemberships(Caller.of(AUTHORITY, subject), attestation(), pseudonym,
                    word(), NEW)));

            value(recorded(persons.erase(pseudonym, administrator, attestation())));
            String erasures = fileOnMain(remote.repository(), PersonIndex.ERASURES).orElse("");

            assertAll(
                    () -> assertEquals(new PersonEntry.FormerMember(pseudonym, NEW), value(persons.entry(pseudonym)),
                            "the former member carries the new memberships"),
                    () -> assertTrue(erasures.contains(BILLING_LEAD.team()), () -> "the item records them: " + erasures),
                    () -> assertFalse(erasures.contains(PAYMENTS_CHAMPION.team()),
                            "and not the membership the entry no longer held"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-2, GDR-DIR-18: the write assigns initials to an entry written by hand without them, from the new name")
    void shouldAssignInitialsToAnEntryWithoutThem(@Remote LocalRemote remote) throws Exception {
        String pseudonym = new Pseudonyms().next();
        String subject = word();
        commitOnMain(remote.repository(), filesWith(pseudonym, boundEntry(subject, word())
                .replace("initials: \"QXZ\"\n", "")));

        try (var instance = instance(remote)) {
            var persons = instance.directory();
            var before = member(persons, pseudonym);

            value(recorded(persons.saveNameAndMemberships(Caller.of(AUTHORITY, subject), attestation(), pseudonym,
                    "Quentin Xavier", NEW)));

            assertAll(
                    () -> assertNull(before.initials(), "the control: the entry holds no initials"),
                    () -> assertEquals("QX", member(persons, pseudonym).initials(),
                            "the initials of the name the write sets"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-2: the write refuses a null argument and writes nothing")
    void shouldRefuseNull(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), TagFixtures.files());

        try (var instance = instance(remote)) {
            var persons = instance.directory();
            var administrator = boundAdministrator(persons, AUTHORITY);
            String pseudonym = pseudonymOf(persons, administrator);
            var attestation = attestation();
            String name = word();
            List<String> tags = List.of(GIP);
            ObjectId tip = mainCommit(remote.repository()).getId();

            assertAll(
                    () -> assertThrows(NullPointerException.class,
                            () -> persons.saveNameAndMemberships(null, attestation, pseudonym, name, NEW),
                            "a null author"),
                    () -> assertThrows(NullPointerException.class,
                            () -> persons.saveNameAndMemberships(administrator, null, pseudonym, name, NEW),
                            "a null attestation"),
                    () -> assertThrows(NullPointerException.class,
                            () -> persons.saveNameAndMemberships(administrator, attestation, null, name, NEW),
                            "a null pseudonym"),
                    () -> assertThrows(NullPointerException.class,
                            () -> persons.saveNameAndMemberships(administrator, attestation, pseudonym, null, NEW),
                            "a null name"),
                    () -> assertThrows(NullPointerException.class,
                            () -> persons.saveNameAndMemberships(administrator, attestation, pseudonym, name, null),
                            "null memberships"),
                    () -> assertThrows(NullPointerException.class,
                            () -> persons.saveNameAndMemberships(administrator, attestation, pseudonym, name, NEW,
                                    null), "null tags"),
                    () -> assertThrows(NullPointerException.class,
                            () -> persons.saveNameAndMemberships(null, attestation, pseudonym, name, NEW, tags),
                            "a null author of the write with tags"),
                    () -> assertEquals(tip, mainCommit(remote.repository()).getId(), "nothing is written"),
                    () -> assertNotEquals(name, member(persons, pseudonym).name(), "the entry keeps its name"));
        }
    }
}
