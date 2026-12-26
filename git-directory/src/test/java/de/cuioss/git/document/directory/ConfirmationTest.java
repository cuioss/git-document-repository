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

import static de.cuioss.git.document.directory.DirectoryFixtures.COMMUNICATION_TYPES;
import static de.cuioss.git.document.directory.DirectoryFixtures.attachedCatalogs;
import static de.cuioss.git.document.directory.DirectoryFixtures.attestation;
import static de.cuioss.git.document.directory.DirectoryFixtures.commitOnMain;
import static de.cuioss.git.document.directory.DirectoryFixtures.directory;
import static de.cuioss.git.document.directory.DirectoryFixtures.dueForConfirmation;
import static de.cuioss.git.document.directory.DirectoryFixtures.email;
import static de.cuioss.git.document.directory.DirectoryFixtures.fileOnMain;
import static de.cuioss.git.document.directory.DirectoryFixtures.holdersOf;
import static de.cuioss.git.document.directory.DirectoryFixtures.mainCommit;
import static de.cuioss.git.document.directory.DirectoryFixtures.openPersons;
import static de.cuioss.git.document.directory.DirectoryFixtures.phone;
import static de.cuioss.git.document.directory.DirectoryFixtures.pseudonyms;
import static de.cuioss.git.document.directory.DirectoryFixtures.tree;
import static de.cuioss.git.document.directory.DirectoryFixtures.value;
import static de.cuioss.git.document.directory.DirectoryFixtures.word;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.store.Caller;
import de.cuioss.git.document.store.Membership;
import de.cuioss.git.document.store.PersonEntry;
import de.cuioss.git.document.store.PersonQuery;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.revwalk.RevCommit;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * GDR-DIR-5: the periodic confirmation of the person directory {@code git} against a {@code git-testing} local remote:
 * the bound entries whose {@code confirmed} lies more than {@code directory.confirmation-interval} before today are
 * listed, none without the interval; confirming sets {@code confirmed} to today, keeps every other line of the entry
 * file, and drops the entry from the listing. Today comes from the clock seam of {@link GitPersonDirectory}.
 */
@EnableGeneratorController
@EnableTestLogger(rootLevel = TestLogLevel.INFO)
@DisplayName("Periodic confirmation: GDR-DIR-5")
class ConfirmationTest {

    private static final String AUTHORITY = "https://idp.example";
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 1);
    /** The confirmation interval of the tests. */
    private static final String INTERVAL = "P1Y";

    @TempDir
    Path temp;

    /** The caller of the subject under {@link #AUTHORITY}: the pair of a bound entry confirms it as its own author. */
    private static Caller caller(String subject) {
        return Caller.of(AUTHORITY, subject);
    }

    private static String path(String pseudonym) {
        return PersonIndex.PERSONS + pseudonym + ".yaml";
    }

    /**
     * The initials a write assigns to a hand-written entry without them whose name is one generated word of lower-case
     * letters, when no other entry holds them (GDR-DIR-18): its first and its last letter, in upper case.
     */
    private static String firstAndLast(String name) {
        return (name.substring(0, 1) + name.substring(name.length() - 1)).toUpperCase(Locale.ROOT);
    }

    /** The content of a bound entry confirmed on the date, with a further key the operator added. */
    private static String bound(String subject, LocalDate confirmed) {
        return "subject-hash: " + value(SubjectHash.of(AUTHORITY, subject)) + "\nconfirmed: " + confirmed
                + "\nname: " + word() + "\nmemberships: []\nsince: 2020-01-01\nnote: kept\n";
    }

    /** The section {@code directory} of the alias, with the interval when one is given. */
    private static Map<String, Object> section(String alias, @Nullable String interval) {
        Map<String, Object> section = directory(alias);
        if (interval != null) {
            section.put("confirmation-interval", interval);
        }
        return section;
    }

    /** Opens a clone of the persons' repository and attaches a directory to it, today being {@link #TODAY}. */
    private GitPersonDirectory attached(LocalRemote remote, String alias, @Nullable String interval,
            List<DirectoryFixtures.Opened> opened) {
        Map<String, Object> tree = tree(section(alias, interval), GitPersonDirectory.PROVIDER_ID);
        var persons = value(GitPersonDirectory.from(tree, new Pseudonyms()::next, () -> {
        }, Clock.fixed(TODAY.atStartOfDay().toInstant(ZoneOffset.UTC), ZoneOffset.UTC)));
        var clone = openPersons(remote, alias, tree, temp, persons);
        opened.add(clone);
        value(persons.attach(clone.writer(), clone.repository(), attachedCatalogs(clone)));
        return persons;
    }

    @Test
    @DisplayName("GDR-DIR-5, GDR-DIR-16: a confirmation with contacts writes them together with confirmed in one commit, keeping the other lines")
    void shouldConfirmEntryWithContacts(@Remote LocalRemote remote) throws Exception {
        String due = new Pseudonyms().next();
        String subject = word();
        Map<String, String> files = new TreeMap<>();
        files.put(path(due), bound(subject, TODAY.minusYears(2)));
        files.put(CatalogSnapshot.COMMUNICATION_TYPES, COMMUNICATION_TYPES);
        ObjectId tip = commitOnMain(remote.repository(), files);
        var alias = word();
        List<DirectoryFixtures.Opened> opened = new ArrayList<>();
        List<PersonEntry.Contact> contacts = List.of(email(true), phone());

        try {
            var persons = attached(remote, alias, INTERVAL, opened);

            var confirmed = persons.confirm(due, caller(subject), attestation(), contacts);
            RevCommit commit = mainCommit(remote.repository());
            String file = fileOnMain(remote.repository(), path(due)).orElse("");

            assertAll(
                    () -> assertEquals(due, value(confirmed), () -> "confirmed: " + confirmed.detail()),
                    () -> assertEquals(tip, commit.getParent(0).getId(), "one commit"),
                    () -> assertTrue(file.contains("confirmed: \"" + TODAY + "\""), () -> "today: " + file),
                    () -> assertTrue(file.contains("note: kept"), "a further key is kept"),
                    () -> assertEquals(contacts, assertInstanceOf(PersonEntry.Member.class,
                            value(persons.entry(due))).contacts(), "the confirmed contacts in their order"),
                    () -> assertEquals(List.of(), value(dueForConfirmation(persons)), "no longer due"),
                    () -> contacts.forEach(contact -> assertFalse(commit.getFullMessage().contains(contact.value()),
                            "the commit message names no contact value")));
        } finally {
            opened.forEach(DirectoryFixtures.Opened::close);
        }
    }

    @Test
    @DisplayName("GDR-DIR-5, GDR-DIR-16: a confirmation with a contact the communication types refuse is MALFORMED and writes nothing")
    void shouldRefuseConfirmationWithInvalidContact(@Remote LocalRemote remote) throws Exception {
        String due = new Pseudonyms().next();
        String subject = word();
        Map<String, String> files = new TreeMap<>();
        files.put(path(due), bound(subject, TODAY.minusYears(2)));
        files.put(CatalogSnapshot.COMMUNICATION_TYPES, COMMUNICATION_TYPES);
        ObjectId tip = commitOnMain(remote.repository(), files);
        var alias = word();
        List<DirectoryFixtures.Opened> opened = new ArrayList<>();
        String value = word();

        try {
            var persons = attached(remote, alias, INTERVAL, opened);

            var confirmed = persons.confirm(due, caller(subject), attestation(),
                    List.of(new PersonEntry.Contact("email", value, false)));

            assertAll(
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.MALFORMED), confirmed.outcome(),
                            "the value does not match the pattern of its type"),
                    () -> assertEquals("contacts[0]." + Contacts.NO_MATCH, confirmed.detail(),
                            "the position and the rule"),
                    () -> assertEquals(tip, mainCommit(remote.repository()).getId(), "nothing pushed"),
                    () -> assertEquals(List.of(due), value(dueForConfirmation(persons)), "and stays due"));
        } finally {
            opened.forEach(DirectoryFixtures.Opened::close);
        }
    }

    @Test
    @DisplayName("GDR-DIR-5: the bound entries confirmed more than the interval before today are listed, the boundary date is not")
    void shouldListUnconfirmedEntries(@Remote LocalRemote remote) throws Exception {
        String due = "p-00000000000000000000000001";
        String boundary = "p-00000000000000000000000002";
        String recent = "p-00000000000000000000000003";
        String unbound = "p-00000000000000000000000004";
        Map<String, String> files = new TreeMap<>();
        files.put(path(due), bound(word(), TODAY.minusYears(1).minusDays(1)));
        files.put(path(boundary), bound(word(), TODAY.minusYears(1)));
        files.put(path(recent), bound(word(), TODAY));
        files.put(path(unbound), "name: " + word() + "\nmemberships: []\nsince: 2020-01-01\n");
        commitOnMain(remote.repository(), files);
        var alias = word();
        List<DirectoryFixtures.Opened> opened = new ArrayList<>();

        try {
            var withInterval = attached(remote, alias, INTERVAL, opened);
            var withoutInterval = attached(remote, alias, null, opened);

            assertAll(
                    () -> assertEquals(List.of(due), value(dueForConfirmation(withInterval)), "only the due entry"),
                    () -> assertEquals(Optional.empty(), withoutInterval.confirmationDueBefore(),
                            "without the interval no date is due, so nothing is asked for"),
                    () -> assertEquals(List.of(due, boundary),
                            value(pseudonyms(withoutInterval.find(PersonQuery.confirmedBefore(TODAY)))),
                            "a search by a date of the caller answers without the interval"));
        } finally {
            opened.forEach(DirectoryFixtures.Opened::close);
        }
    }

    @Test
    @DisplayName("GDR-DIR-5: confirming sets confirmed to today, keeps the other lines and drops the entry from the listing")
    void shouldConfirmEntry(@Remote LocalRemote remote) throws Exception {
        String due = new Pseudonyms().next();
        String subject = word();
        commitOnMain(remote.repository(), Map.of(path(due), bound(subject, TODAY.minusYears(2))));
        var alias = word();
        List<DirectoryFixtures.Opened> opened = new ArrayList<>();

        try {
            var persons = attached(remote, alias, INTERVAL, opened);
            var before = value(dueForConfirmation(persons));

            var confirmed = persons.confirm(due, caller(subject), attestation());
            String file = fileOnMain(remote.repository(), path(due)).orElse("");

            assertAll(
                    () -> assertEquals(List.of(due), before, "due before"),
                    () -> assertEquals(due, value(confirmed), "confirmed"),
                    () -> assertTrue(file.contains("confirmed: \"" + TODAY + "\""), () -> "today: " + file),
                    () -> assertTrue(file.contains("note: kept"), "a further key is kept"),
                    () -> assertTrue(file.contains("since: 2020-01-01"), "since is kept as written"),
                    () -> assertEquals(List.of(), value(dueForConfirmation(persons)), "no longer due"),
                    () -> assertEquals(List.of(due), mainCommit(remote.repository()).getFooterLines("Actor"),
                            "the Actor of the confirmation"));
        } finally {
            opened.forEach(DirectoryFixtures.Opened::close);
        }
    }

    @Test
    @DisplayName("GDR-DIR-5, GDR-DIR-2: a confirmation keeps the memberships, so the search answers the person for the confirmed team until a commit on main changes the entry")
    void shouldKeepMembershipsOverConfirmationUntilCommitChangesThem(@Remote LocalRemote remote) throws Exception {
        String due = new Pseudonyms().next();
        String subject = word();
        String role = "catalogs/role/security-champion";
        String left = "catalogs/team/payments";
        String joined = "catalogs/team/platform";
        String entry = "subject-hash: " + value(SubjectHash.of(AUTHORITY, subject)) + "\nconfirmed: "
                + TODAY.minusYears(2) + "\nname: " + word() + "\nmemberships:\n  - team: " + left + "\n    role: "
                + role + "\nsince: 2020-01-01\n";
        commitOnMain(remote.repository(), Map.of(path(due), entry));
        var alias = word();
        List<DirectoryFixtures.Opened> opened = new ArrayList<>();

        try {
            var persons = attached(remote, alias, INTERVAL, opened);
            value(persons.confirm(due, caller(subject), attestation()));
            var leftAfterConfirmation = value(holdersOf(persons, left, role));
            var joinedAfterConfirmation = value(holdersOf(persons, joined, role));
            String confirmedFile = fileOnMain(remote.repository(), path(due)).orElse("");

            commitOnMain(remote.repository(), Map.of(path(due), confirmedFile.replace(left, joined)));
            value(opened.getFirst().writer().fetch());

            assertAll(
                    () -> assertTrue(confirmedFile.contains("team: " + left), "the confirmation keeps the team"),
                    () -> assertEquals(List.of(due), leftAfterConfirmation,
                            "the search answers the person for the confirmed team"),
                    () -> assertEquals(List.of(), joinedAfterConfirmation, "and for no other one"),
                    () -> assertEquals(List.of(), value(holdersOf(persons, left, role)),
                            "after the commit the person no longer holds the role in the team left"),
                    () -> assertEquals(List.of(due), value(holdersOf(persons, joined, role)),
                            "and holds it in the team joined, under the same pseudonym"),
                    () -> assertEquals(due, value(persons.pseudonym(AUTHORITY, subject)),
                            "the pair still resolves to the entry"),
                    () -> assertEquals(List.of(), value(dueForConfirmation(persons)),
                            "the confirmation of the entry stays recorded"));
        } finally {
            opened.forEach(DirectoryFixtures.Opened::close);
        }
    }

    @Test
    @DisplayName("GDR-DIR-5: a same-day re-confirmation of an entry an operator extended is OK and writes no commit")
    void shouldWriteNoCommitForSameDayReconfirmation(@Remote LocalRemote remote) throws Exception {
        String due = new Pseudonyms().next();
        String subject = word();
        commitOnMain(remote.repository(), Map.of(path(due), bound(subject, TODAY.minusYears(2))));
        var alias = word();
        List<DirectoryFixtures.Opened> opened = new ArrayList<>();

        try {
            var persons = attached(remote, alias, INTERVAL, opened);
            value(persons.confirm(due, caller(subject), attestation()));
            ObjectId afterFirst = mainCommit(remote.repository()).getId();
            String fileAfterFirst = fileOnMain(remote.repository(), path(due)).orElse("");

            var again = persons.confirm(due, caller(subject), attestation());

            assertAll(
                    () -> assertEquals(due, value(again), () -> "the re-confirmation is OK: " + again.detail()),
                    () -> assertTrue(fileAfterFirst.contains("note: kept"), "the operator's key is kept"),
                    () -> assertEquals(afterFirst, mainCommit(remote.repository()).getId(), "no further commit"),
                    () -> assertEquals(fileAfterFirst, fileOnMain(remote.repository(), path(due)).orElse(""),
                            "the file is unchanged"));
        } finally {
            opened.forEach(DirectoryFixtures.Opened::close);
        }
    }

    @Test
    @DisplayName("GDR-DIR-5: a confirmation of a hand-written entry confirmed today, its values unquoted, is OK, keeps the file byte for byte and writes no commit")
    void shouldWriteNoCommitForConfirmationOfAHandWrittenEntryConfirmedToday(@Remote LocalRemote remote)
            throws Exception {
        String due = new Pseudonyms().next();
        String subject = word();
        // every value plain, none in the double-quoted form the module writes; the entry holds initials already
        String written = bound(subject, TODAY) + "initials: XYZ\n";
        ObjectId tip = commitOnMain(remote.repository(), Map.of(path(due), written));
        var alias = word();
        List<DirectoryFixtures.Opened> opened = new ArrayList<>();

        try {
            var persons = attached(remote, alias, INTERVAL, opened);

            var confirmed = persons.confirm(due, caller(subject), attestation());

            assertAll(
                    () -> assertEquals(due, value(confirmed), () -> "the confirmation is OK: " + confirmed.detail()),
                    () -> assertEquals(tip, mainCommit(remote.repository()).getId(), "no commit written"),
                    () -> assertEquals(written, fileOnMain(remote.repository(), path(due)).orElse(""),
                            "the file is unchanged, its values unquoted"));
        } finally {
            opened.forEach(DirectoryFixtures.Opened::close);
        }
    }

    @Test
    @DisplayName("GDR-DIR-5: a same-day re-confirmation on a clone that has not fetched the first one is OK and writes no commit")
    void shouldWriteNoCommitForReconfirmationOnAStaleClone(@Remote LocalRemote remote) throws Exception {
        String due = new Pseudonyms().next();
        String subject = word();
        commitOnMain(remote.repository(), Map.of(path(due), bound(subject, TODAY.minusYears(2))));
        var alias = word();
        List<DirectoryFixtures.Opened> opened = new ArrayList<>();

        try {
            var first = attached(remote, alias, INTERVAL, opened);
            var stale = attached(remote, alias, INTERVAL, opened);
            value(first.confirm(due, caller(subject), attestation()));
            ObjectId afterFirst = mainCommit(remote.repository()).getId();

            var again = stale.confirm(due, caller(subject), attestation());

            assertAll(
                    () -> assertEquals(due, value(again), () -> "the re-confirmation is OK: " + again.detail()),
                    () -> assertEquals(afterFirst, mainCommit(remote.repository()).getId(), "no further commit"),
                    () -> assertEquals(List.of(), value(dueForConfirmation(stale)), "and the stale clone caught up"));
        } finally {
            opened.forEach(DirectoryFixtures.Opened::close);
        }
    }

    @Test
    @DisplayName("GDR-DIR-5: confirming an entry whose quoted memberships hold a # succeeds, in place and through the canonical form")
    void shouldConfirmEntryWithHashInQuotedMembership(@Remote LocalRemote remote) throws Exception {
        var pseudonyms = new Pseudonyms();
        String inPlace = pseudonyms.next();
        String flow = pseudonyms.next();
        String name = word();
        String inPlaceSubject = word();
        String flowSubject = word();
        String block = "subject-hash: \"" + value(SubjectHash.of(AUTHORITY, inPlaceSubject))
                + "\"\nconfirmed: \"2020-01-01\"\n"
                + "name: \"" + name + "\"\nmemberships:\n  - team: \"Team #1\"\n    role: 'C#'\nsince: \"2020-01-01\"\n";
        // a flow mapping cannot be edited line by line, so the canonical form is written; no comment is in it
        String flowMapping = "{subject-hash: \"" + value(SubjectHash.of(AUTHORITY, flowSubject))
                + "\", confirmed: \"2020-01-01\", name: \"" + name + "\", memberships: [{team: \"Team #1\", role: 'C#'}]"
                + ", since: \"2020-01-01\"}\n";
        Map<String, String> files = new TreeMap<>();
        files.put(path(inPlace), block);
        files.put(path(flow), flowMapping);
        commitOnMain(remote.repository(), files);
        var alias = word();
        List<DirectoryFixtures.Opened> opened = new ArrayList<>();
        var hashed = new Membership("Team #1", "C#");

        try {
            var persons = attached(remote, alias, INTERVAL, opened);

            var inPlaceConfirmed = persons.confirm(inPlace, caller(inPlaceSubject), attestation());
            var flowConfirmed = persons.confirm(flow, caller(flowSubject), attestation());

            assertAll(
                    () -> assertEquals(inPlace, value(inPlaceConfirmed),
                            () -> "edited in place: " + inPlaceConfirmed.detail()),
                    () -> assertEquals(block.replace("confirmed: \"2020-01-01\"", "confirmed: \"" + TODAY + "\"")
                                    .replace("\nsince:", "\ninitials: \"" + firstAndLast(name) + "\"\nsince:"),
                            fileOnMain(remote.repository(), path(inPlace)).orElse(""),
                            "every other line unchanged, the initials the confirmation assigns added"),
                    () -> assertEquals(flow, value(flowConfirmed), () -> "rewritten: " + flowConfirmed.detail()),
                    () -> assertEquals(Set.of(hashed), value(persons.entry(flow)).memberships(),
                            "the memberships read back"),
                    () -> assertEquals(List.of(), value(dueForConfirmation(persons)), "neither is due any more"));
        } finally {
            opened.forEach(DirectoryFixtures.Opened::close);
        }
    }

    @Test
    @DisplayName("GDR-DIR-5: confirming keeps the comment of the confirmed line and every other line byte for byte")
    void shouldKeepCommentOfConfirmedLine(@Remote LocalRemote remote) throws Exception {
        String due = new Pseudonyms().next();
        String subject = word();
        String head = "subject-hash: " + value(SubjectHash.of(AUTHORITY, subject)) + "\n";
        String name = word();
        String tail = "name: " + name + "\nmemberships: []\nsince: 2020-01-01\nnote: kept\n";
        commitOnMain(remote.repository(), Map.of(path(due), head + "confirmed: 2020-01-01 # verified by payroll\n"
                + tail));
        String confirmedTail = "name: " + name + "\nmemberships: []\ninitials: \"" + firstAndLast(name)
                + "\"\nsince: 2020-01-01\nnote: kept\n";
        var alias = word();
        List<DirectoryFixtures.Opened> opened = new ArrayList<>();

        try {
            var persons = attached(remote, alias, INTERVAL, opened);

            var confirmed = persons.confirm(due, caller(subject), attestation());
            String file = fileOnMain(remote.repository(), path(due)).orElse("");

            assertAll(
                    () -> assertEquals(due, value(confirmed), "confirmed"),
                    () -> assertEquals(head + "confirmed: \"" + TODAY + "\" # verified by payroll\n" + confirmedTail,
                            file, "the new date with the comment, the assigned initials, every other line unchanged"));
        } finally {
            opened.forEach(DirectoryFixtures.Opened::close);
        }
    }

    @Test
    @DisplayName("GDR-DIR-5: confirm REFUSES an entry whose comment follows a bare carriage return and writes nothing, so the comment is never dropped")
    void shouldRefuseConfirmationOfCommentAfterBareCarriageReturn(@Remote LocalRemote remote) throws Exception {
        String due = new Pseudonyms().next();
        String subject = word();
        String head = "subject-hash: " + value(SubjectHash.of(AUTHORITY, subject)) + "\n";
        String tail = "name: " + word() + "\nmemberships: []\nsince: 2020-01-01\n";
        // YAML reads the bare carriage return as a line break, so the # after it starts a comment line
        String entry = head + "confirmed: 2020-01-01\r# verified by payroll\n" + tail;
        ObjectId tip = commitOnMain(remote.repository(), Map.of(path(due), entry));
        var alias = word();
        List<DirectoryFixtures.Opened> opened = new ArrayList<>();

        try {
            var persons = attached(remote, alias, INTERVAL, opened);

            var confirmed = persons.confirm(due, caller(subject), attestation());

            assertAll(
                    () -> assertTrue(persons.entry(due).isOk(), "the entry reads"),
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.REFUSED), confirmed.outcome(),
                            () -> "the comment would be dropped: " + confirmed.detail()),
                    () -> assertEquals(GitPersonDirectory.ENTRY_NOT_EDITABLE_DETAIL, confirmed.detail(),
                            "the fixed detail"),
                    () -> assertEquals(tip, mainCommit(remote.repository()).getId(), "nothing pushed"),
                    () -> assertEquals(entry, fileOnMain(remote.repository(), path(due)).orElse(""),
                            "the entry and its comment are unchanged"),
                    () -> assertEquals(List.of(due), value(dueForConfirmation(persons)), "and stays due"));
        } finally {
            opened.forEach(DirectoryFixtures.Opened::close);
        }
    }

    @Test
    @DisplayName("GDR-DIR-5: confirm REFUSES an entry it cannot edit in place without dropping a key and writes nothing; one the canonical form keeps whole is rewritten")
    void shouldRefuseConfirmationThatWouldDropKeys(@Remote LocalRemote remote) throws Exception {
        var pseudonyms = new Pseudonyms();
        String extended = pseudonyms.next();
        String plain = pseudonyms.next();
        String extendedSubject = word();
        String plainSubject = word();
        // flow mappings cannot be edited line by line; the first holds a key the operator added
        String withNote = "{subject-hash: \"" + value(SubjectHash.of(AUTHORITY, extendedSubject))
                + "\", confirmed: \"2020-01-01\""
                + ", name: \"" + word() + "\", memberships: [], since: \"2020-01-01\", note: kept}\n";
        String withoutNote = "{subject-hash: \"" + value(SubjectHash.of(AUTHORITY, plainSubject))
                + "\", confirmed: \"2020-01-01\", name: \"" + word() + "\", memberships: [], since: \"2020-01-01\"}\n";
        Map<String, String> files = new TreeMap<>();
        files.put(path(extended), withNote);
        files.put(path(plain), withoutNote);
        ObjectId tip = commitOnMain(remote.repository(), files);
        var alias = word();
        List<DirectoryFixtures.Opened> opened = new ArrayList<>();

        try {
            var persons = attached(remote, alias, INTERVAL, opened);

            var refused = persons.confirm(extended, caller(extendedSubject), attestation());
            var notWritten = mainCommit(remote.repository()).getId();
            var rewritten = persons.confirm(plain, caller(plainSubject), attestation());

            assertAll(
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.REFUSED), refused.outcome(),
                            "the key would be dropped"),
                    () -> assertEquals(GitPersonDirectory.ENTRY_NOT_EDITABLE_DETAIL, refused.detail(),
                            "the fixed detail"),
                    () -> assertEquals(tip, notWritten, "nothing pushed"),
                    () -> assertEquals(withNote, fileOnMain(remote.repository(), path(extended)).orElse(""),
                            "the entry is unchanged"),
                    () -> assertTrue(persons.entry(extended).isOk(), "and stays readable"),
                    () -> assertEquals(plain, value(rewritten), "an entry the canonical form keeps whole"),
                    () -> assertTrue(fileOnMain(remote.repository(), path(plain)).orElse("")
                            .contains("confirmed: \"" + TODAY + "\""), "is rewritten with today"));
        } finally {
            opened.forEach(DirectoryFixtures.Opened::close);
        }
    }

    @Test
    @DisplayName("GDR-DIR-5: confirm REFUSES an entry whose canonical form would drop a key nested in a membership or a comment; one without either is rewritten")
    void shouldRefuseConfirmationThatWouldDropNestedKeyOrComment(@Remote LocalRemote remote) throws Exception {
        var pseudonyms = new Pseudonyms();
        String nested = pseudonyms.next();
        String commented = pseudonyms.next();
        String plain = pseudonyms.next();
        String nestedSubject = word();
        String commentedSubject = word();
        String plainSubject = word();
        Function<String, String> start = subject -> "{subject-hash: \"" + value(SubjectHash.of(AUTHORITY, subject))
                + "\", confirmed: \"2020-01-01\", name: \"" + word() + "\", memberships: [";
        // flow mappings cannot be edited line by line; confirm does not own the memberships
        String withNestedKey = start.apply(nestedSubject)
                + "{team: \"t\", role: \"r\", grade: 3}], since: \"2020-01-01\"}\n";
        String withComment = start.apply(commentedSubject)
                + "{team: \"t\", role: \"r\"}], since: \"2020-01-01\"} # kept by the operator\n";
        String withoutExtra = start.apply(plainSubject)
                + "{team: \"u\", role: \"r\"}, {team: \"t\", role: \"r\"}], since: \"2020-01-01\"}\n";
        Map<String, String> files = new TreeMap<>();
        files.put(path(nested), withNestedKey);
        files.put(path(commented), withComment);
        files.put(path(plain), withoutExtra);
        ObjectId tip = commitOnMain(remote.repository(), files);
        var alias = word();
        List<DirectoryFixtures.Opened> opened = new ArrayList<>();

        try {
            var persons = attached(remote, alias, INTERVAL, opened);

            var refusedNested = persons.confirm(nested, caller(nestedSubject), attestation());
            var refusedComment = persons.confirm(commented, caller(commentedSubject), attestation());
            var notWritten = mainCommit(remote.repository()).getId();
            var rewritten = persons.confirm(plain, caller(plainSubject), attestation());
            String plainFile = fileOnMain(remote.repository(), path(plain)).orElse("");

            assertAll(
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.REFUSED), refusedNested.outcome(),
                            "the nested key would be dropped"),
                    () -> assertEquals(GitPersonDirectory.ENTRY_NOT_EDITABLE_DETAIL, refusedNested.detail(),
                            "the fixed detail"),
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.REFUSED), refusedComment.outcome(),
                            "the comment would be dropped"),
                    () -> assertEquals(GitPersonDirectory.ENTRY_NOT_EDITABLE_DETAIL, refusedComment.detail(),
                            "the fixed detail"),
                    () -> assertEquals(tip, notWritten, "nothing pushed"),
                    () -> assertEquals(withNestedKey, fileOnMain(remote.repository(), path(nested)).orElse(""),
                            "the entry with the nested key is unchanged"),
                    () -> assertEquals(withComment, fileOnMain(remote.repository(), path(commented)).orElse(""),
                            "the entry with the comment is unchanged"),
                    () -> assertTrue(persons.entry(nested).isOk(), "the entry with the nested key stays readable"),
                    () -> assertTrue(persons.entry(commented).isOk(), "the entry with the comment stays readable"),
                    () -> assertEquals(plain, value(rewritten), "an entry the canonical form keeps whole"),
                    () -> assertTrue(plainFile.contains("confirmed: \"" + TODAY + "\""),
                            () -> "is rewritten with today: " + plainFile));
        } finally {
            opened.forEach(DirectoryFixtures.Opened::close);
        }
    }

    @Test
    @DisplayName("GDR-DIR-5: an interval reaching before the earliest date lists no entry and confirming still works")
    void shouldStayTotalForIntervalBeyondEarliestDate(@Remote LocalRemote remote) throws Exception {
        String bound = new Pseudonyms().next();
        String subject = word();
        commitOnMain(remote.repository(), Map.of(path(bound), bound(subject, TODAY.minusYears(5))));
        var alias = word();
        List<DirectoryFixtures.Opened> opened = new ArrayList<>();

        try {
            // today minus this interval lies before LocalDate.MIN, so no confirmation can be older
            var persons = attached(remote, alias, "P1999999990Y", opened);

            var dueBefore = persons.confirmationDueBefore();
            var listed = persons.find(PersonQuery.confirmedBefore(LocalDate.MIN));
            var confirmed = persons.confirm(bound, caller(subject), attestation());

            assertAll(
                    () -> assertEquals(Optional.empty(), dueBefore, "no date lies that far back"),
                    () -> assertEquals(List.of(), value(listed), "and nothing is confirmed before the earliest date"),
                    () -> assertEquals(bound, value(confirmed), "the confirmation still works"),
                    () -> assertEquals(List.of(), value(dueForConfirmation(persons)), "nothing is due afterwards"));
        } finally {
            opened.forEach(DirectoryFixtures.Opened::close);
        }
    }

    @Test
    @DisplayName("GDR-DIR-5: a confirmation that would make the entry exceed the reader's bound is MALFORMED and writes nothing")
    void shouldRefuseConfirmationBeyondTheReaderBound(@Remote LocalRemote remote) throws Exception {
        String due = new Pseudonyms().next();
        String subject = word();
        String base = bound(subject, TODAY.minusYears(2));
        // the entry reads at one byte below the bound; quoting the new date adds two bytes
        String entry = base + "padding: \"" + "x".repeat(DirectoryYaml.MAX_FILE_BYTES - 13 - base.length()) + "\"\n";
        ObjectId tip = commitOnMain(remote.repository(), Map.of(path(due), entry));
        var alias = word();
        List<DirectoryFixtures.Opened> opened = new ArrayList<>();

        try {
            var persons = attached(remote, alias, INTERVAL, opened);

            var confirmed = persons.confirm(due, caller(subject), attestation());

            assertAll(
                    () -> assertEquals(DirectoryYaml.MAX_FILE_BYTES - 1, entry.length(), "the entry reads"),
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.MALFORMED), confirmed.outcome(),
                            "the confirmed entry would be too large"),
                    () -> assertEquals(GitPersonDirectory.ENTRY_TOO_LARGE, confirmed.detail(), "the fixed detail"),
                    () -> assertEquals(tip, mainCommit(remote.repository()).getId(), "nothing pushed"),
                    () -> assertEquals(entry, fileOnMain(remote.repository(), path(due)).orElse(""),
                            "the entry is unchanged"),
                    () -> assertEquals(List.of(due), value(dueForConfirmation(persons)), "and stays due"));
        } finally {
            opened.forEach(DirectoryFixtures.Opened::close);
        }
    }

    @Test
    @DisplayName("GDR-DIR-5: confirming an unbound entry is REFUSED, a missing one NOT_FOUND, and nothing is written")
    void shouldRefuseConfirmationOfUnboundOrMissingEntry(@Remote LocalRemote remote) throws Exception {
        String unbound = new Pseudonyms().next();
        // the administrator's bound entry is committed with the files: a pair without an entry authors no write
        var seeded = DirectoryFixtures.SeededAdministrator.of(AUTHORITY);
        ObjectId tip = commitOnMain(remote.repository(), seeded.with(Map.of(path(unbound), "name: " + word()
                + "\nmemberships: []\nsince: 2020-01-01\n")));
        var alias = word();
        List<DirectoryFixtures.Opened> opened = new ArrayList<>();

        try {
            var persons = attached(remote, alias, INTERVAL, opened);
            var administrator = seeded.caller();

            var ofUnbound = persons.confirm(unbound, administrator, attestation());
            var ofMissing = persons.confirm(new Pseudonyms().next(), administrator, attestation());

            assertAll(
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.REFUSED), ofUnbound.outcome(),
                            "an unbound entry"),
                    () -> assertEquals(GitPersonDirectory.NOT_BOUND_DETAIL, ofUnbound.detail(), "the detail"),
                    () -> assertEquals(new DirectoryResult.PassedOn(new StoreResult.PassedOn(GitOutcome.NOT_FOUND)),
                            ofMissing.outcome(), "a missing entry"),
                    () -> assertEquals(tip, mainCommit(remote.repository()).getId(), "nothing pushed"));
        } finally {
            opened.forEach(DirectoryFixtures.Opened::close);
        }
    }
}
