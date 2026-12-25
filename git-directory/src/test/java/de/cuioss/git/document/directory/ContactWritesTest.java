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
import static de.cuioss.git.document.directory.DirectoryFixtures.boundAdministrator;
import static de.cuioss.git.document.directory.DirectoryFixtures.catalogs;
import static de.cuioss.git.document.directory.DirectoryFixtures.commitOnMain;
import static de.cuioss.git.document.directory.DirectoryFixtures.directory;
import static de.cuioss.git.document.directory.DirectoryFixtures.email;
import static de.cuioss.git.document.directory.DirectoryFixtures.hookedSigning;
import static de.cuioss.git.document.directory.DirectoryFixtures.loggedIn;
import static de.cuioss.git.document.directory.DirectoryFixtures.mainCommit;
import static de.cuioss.git.document.directory.DirectoryFixtures.open;
import static de.cuioss.git.document.directory.DirectoryFixtures.openPersons;
import static de.cuioss.git.document.directory.DirectoryFixtures.phone;
import static de.cuioss.git.document.directory.DirectoryFixtures.tree;
import static de.cuioss.git.document.directory.DirectoryFixtures.value;
import static de.cuioss.git.document.directory.DirectoryFixtures.word;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.LogRecord;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.store.Caller;
import de.cuioss.git.document.store.Membership;
import de.cuioss.git.document.store.PersonEntry;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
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
import org.eclipse.jgit.treewalk.TreeWalk;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * GDR-DIR-2, GDR-DIR-16: the contacts of a person entry in the attested writes of the person directory {@code git},
 * through a real {@code StoreWriter} of the persons' repository over a {@code git-testing} local remote whose
 * {@code main} holds the catalog {@code communication-type} as well: {@code create}, {@code bind}, {@code saveUnbound},
 * {@code save}, {@code confirm} and {@code saveContacts} write the contacts they are given; the contacts of a bound entry
 * are changed by its pair and by a bound administrator, while its name and memberships stay unchangeable;
 * {@code saveContacts} assigns initials to an entry written by hand without them; a contact the
 * communication types refuse is refused before the save and on the tip of an attempt; an entry deleted or unbound and an
 * author no longer bound since the check before the save are refused on the tip of an attempt; catalogs detached before
 * an attempt make it {@link StoreOutcome#UNAVAILABLE}; a write with contacts while the
 * catalogs are not attached is {@link StoreOutcome#UNAVAILABLE}; and no commit message, trailer, detail or log line
 * carries a contact value (GDR-NFR-3).
 * <p>
 * Every administrator write is authored by an administrator bound to an entry ({@link
 * DirectoryFixtures#boundAdministrator}). The tests assert the contacts written, not the whole entry, so that a further
 * attribute of an entry leaves them valid.
 */
@EnableGeneratorController
@EnableTestLogger(rootLevel = TestLogLevel.TRACE)
@DisplayName("Contacts in the attested writes: GDR-DIR-16")
class ContactWritesTest {

    private static final String AUTHORITY = "https://idp.example";
    private static final Set<Membership> MEMBERSHIPS = Set.of(new Membership("catalogs/team/payments",
            "catalogs/role/security-champion"));

    @TempDir
    Path temp;

    /** Every detail the code produced. */
    private final List<String> details = new ArrayList<>();

    /** The directory of the persons' repository of the alias, unattached. */
    private static GitPersonDirectory directoryOf(String alias) {
        return value(GitPersonDirectory.from(tree(directory(alias), GitPersonDirectory.PROVIDER_ID)));
    }

    /**
     * Commits the communication types onto {@code main} of the remote, opens a clone of the persons' repository and
     * attaches the directory to it with the catalogs of the same repository attached.
     */
    private DirectoryFixtures.Opened attached(LocalRemote remote, String alias, GitPersonDirectory persons)
            throws IOException {
        commitOnMain(remote.repository(), Map.of(CatalogSnapshot.COMMUNICATION_TYPES, COMMUNICATION_TYPES));
        var opened = openPersons(remote, alias, tree(directory(alias), GitPersonDirectory.PROVIDER_ID), temp,
                persons);
        value(persons.attach(opened.writer(), opened.repository(), attachedCatalogs(opened)));
        return opened;
    }

    /** Records the detail of a result for the check of GDR-NFR-3 and returns the result. */
    private <V> DirectoryResult<V> recorded(DirectoryResult<V> result) {
        details.add(String.valueOf(result.detail()));
        return result;
    }

    /** The contacts of the entry of a pseudonym, which must be a member. */
    private static List<PersonEntry.Contact> contactsOf(GitPersonDirectory persons, String pseudonym) {
        return assertInstanceOf(PersonEntry.Member.class, value(persons.entry(pseudonym)), "a member").contacts();
    }

    /** Creates the bound entry of a new pair under {@link #AUTHORITY} with the contacts and returns its pair. */
    private Caller created(GitPersonDirectory persons, List<PersonEntry.Contact> contacts) {
        var pair = loggedIn(persons, AUTHORITY);
        value(recorded(persons.create(pair.authority(), pair.subject(), word(), MEMBERSHIPS, contacts,
                attestation())));
        return pair;
    }

    /** The pseudonym a pair is bound to. */
    private static String pseudonymOf(GitPersonDirectory persons, Caller pair) {
        return value(persons.pseudonym(pair.authority(), pair.subject()));
    }

    /**
     * Asserts that no recorded detail, no log text and no message, trailer or identity of a commit reachable from
     * {@code main} carries one of the contact values.
     */
    private void assertNoContactValue(Repository remote, List<PersonEntry.Contact> contacts) throws IOException {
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
        for (PersonEntry.Contact contact : contacts) {
            for (String text : texts) {
                assertFalse(text.contains(contact.value()), () -> "a contact value in: " + text);
            }
        }
    }

    @Test
    @DisplayName("GDR-DIR-16: create writes the contacts of the first login in their order")
    void shouldCreateWithContacts(@Remote LocalRemote remote) throws Exception {
        var alias = word();
        var persons = directoryOf(alias);
        List<PersonEntry.Contact> contacts = List.of(phone(), email(true), email(false));

        try (var ignored = attached(remote, alias, persons)) {
            var pair = created(persons, contacts);

            assertEquals(contacts, contactsOf(persons, pseudonymOf(persons, pair)), "the contacts in their order");
            assertNoContactValue(remote.repository(), contacts);
        }
    }

    @Test
    @DisplayName("GDR-DIR-16: saveUnbound and save write the contacts of a prefilled entry, bind those the user entered")
    void shouldWriteContactsOfPrefilledEntry(@Remote LocalRemote remote) throws Exception {
        var alias = word();
        var persons = directoryOf(alias);
        List<PersonEntry.Contact> prefilled = List.of(email(true));
        List<PersonEntry.Contact> changed = List.of(email(false), phone());
        List<PersonEntry.Contact> entered = List.of(phone());

        try (var ignored = attached(remote, alias, persons)) {
            var administrator = boundAdministrator(persons, AUTHORITY);
            String pseudonym = value(recorded(persons.saveUnbound(administrator, attestation(), word(), MEMBERSHIPS,
                    prefilled)));
            var afterSaveUnbound = contactsOf(persons, pseudonym);
            value(recorded(persons.save(administrator, attestation(),
                    new PersonEntry.Member(pseudonym, word(), MEMBERSHIPS, changed, null, null))));
            var afterSave = contactsOf(persons, pseudonym);
            String bound = value(recorded(persons.bind(pseudonym, AUTHORITY, word(), word(), MEMBERSHIPS, entered,
                    attestation())));

            assertAll(
                    () -> assertEquals(prefilled, afterSaveUnbound, "saveUnbound writes the contacts"),
                    () -> assertEquals(changed, afterSave, "save replaces them"),
                    () -> assertEquals(pseudonym, bound, "the prefilled entry is bound"),
                    () -> assertEquals(entered, contactsOf(persons, pseudonym), "bind writes those entered"));
            List<PersonEntry.Contact> all = new ArrayList<>(prefilled);
            all.addAll(changed);
            all.addAll(entered);
            assertNoContactValue(remote.repository(), all);
        }
    }

    @Test
    @DisplayName("GDR-DIR-5, GDR-DIR-16: confirm with contacts writes them, confirm without keeps those the entry holds")
    void shouldConfirmWithContacts(@Remote LocalRemote remote) throws Exception {
        var alias = word();
        var persons = directoryOf(alias);
        List<PersonEntry.Contact> initial = List.of(email(true));
        List<PersonEntry.Contact> confirmed = List.of(email(true), phone());

        try (var ignored = attached(remote, alias, persons)) {
            var pair = created(persons, initial);
            String pseudonym = pseudonymOf(persons, pair);

            value(recorded(persons.confirm(pseudonym, pair, attestation(), confirmed)));
            var afterConfirmation = contactsOf(persons, pseudonym);
            value(recorded(persons.confirm(pseudonym, pair, attestation())));

            assertAll(
                    () -> assertEquals(confirmed, afterConfirmation, "the confirmed contacts are written"),
                    () -> assertEquals(confirmed, contactsOf(persons, pseudonym),
                            "a confirmation without contacts keeps them"));
            List<PersonEntry.Contact> all = new ArrayList<>(initial);
            all.addAll(confirmed);
            assertNoContactValue(remote.repository(), all);
        }
    }

    @Test
    // the entries take their fax contacts while the type is current; the catalog then retires it on main, so every
    // later write meets a held contact of a retired type
    @DisplayName("GDR-DIR-16: save, confirm with contacts and saveContacts keep a held contact whose type was retired since, and refuse a new one of that type")
    void shouldKeepAHeldContactOfARetiredType(@Remote LocalRemote remote) throws Exception {
        var alias = word();
        var persons = directoryOf(alias);
        String current = COMMUNICATION_TYPES.replace("  retired: true\n", "");
        var fax = new PersonEntry.Contact("fax", phone().value(), false);
        var unboundFax = new PersonEntry.Contact("fax", phone().value(), false);
        var newFax = new PersonEntry.Contact("fax", phone().value(), false);
        commitOnMain(remote.repository(), Map.of(CatalogSnapshot.COMMUNICATION_TYPES, current));

        try (var opened = openPersons(remote, alias, tree(directory(alias), GitPersonDirectory.PROVIDER_ID), temp,
                     persons)) {
            value(persons.attach(opened.writer(), opened.repository(), attachedCatalogs(opened)));
            var administrator = boundAdministrator(persons, AUTHORITY);
            var pair = created(persons, List.of(fax));
            String bound = pseudonymOf(persons, pair);
            String unbound = value(recorded(persons.saveUnbound(administrator, attestation(), word(), MEMBERSHIPS,
                    List.of(unboundFax))));
            DirectoryFixtures.changingMain(remote.repository(), files -> files.put(
                            CatalogSnapshot.COMMUNICATION_TYPES, COMMUNICATION_TYPES.getBytes(StandardCharsets.UTF_8)),
                    new AtomicReference<>()).run();
            value(opened.writer().fetch());

            var refused = recorded(persons.saveContacts(pair, attestation(), bound, List.of(fax, newFax)));
            // a second copy of the held fax, here the preferred one, is a new contact of the retired type
            var preferredCopy = new PersonEntry.Contact(fax.type(), fax.value(), true);
            var copyByContacts = recorded(persons.saveContacts(pair, attestation(), bound,
                    List.of(fax, preferredCopy)));
            var copyByConfirmation = recorded(persons.confirm(bound, pair, attestation(), List.of(fax, fax)));
            var copyBySave = recorded(persons.save(administrator, attestation(),
                    new PersonEntry.Member(unbound, word(), MEMBERSHIPS, List.of(unboundFax, unboundFax), null, null)));
            var heldBeforeWrites = contactsOf(persons, bound);
            List<PersonEntry.Contact> byContacts = List.of(fax, phone());
            value(recorded(persons.saveContacts(pair, attestation(), bound, byContacts)));
            var afterContacts = contactsOf(persons, bound);
            List<PersonEntry.Contact> byConfirmation = List.of(fax, email(true));
            value(recorded(persons.confirm(bound, pair, attestation(), byConfirmation)));
            var afterConfirmation = contactsOf(persons, bound);
            List<PersonEntry.Contact> bySave = List.of(unboundFax, email(false));
            value(recorded(persons.save(administrator, attestation(),
                    new PersonEntry.Member(unbound, word(), MEMBERSHIPS, bySave, null, null))));

            assertAll(
                    () -> assertEquals(COMMUNICATION_TYPES, current + "  retired: true\n",
                            "the fixture retires the last type, fax"),
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.MALFORMED), refused.outcome(),
                            "the control: a new contact of the retired type is refused"),
                    () -> assertEquals("contacts[1]." + Contacts.RETIRED_TYPE, refused.detail(), "its rule"),
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.MALFORMED), copyByContacts.outcome(),
                            "saveContacts refuses a second copy of the held fax"),
                    () -> assertEquals("contacts[1]." + Contacts.RETIRED_TYPE, copyByContacts.detail(), "its rule"),
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.MALFORMED),
                            copyByConfirmation.outcome(), "confirm with contacts refuses it"),
                    () -> assertEquals("contacts[1]." + Contacts.RETIRED_TYPE, copyByConfirmation.detail(),
                            "its rule"),
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.MALFORMED), copyBySave.outcome(),
                            "save refuses it"),
                    () -> assertEquals("contacts[1]." + Contacts.RETIRED_TYPE, copyBySave.detail(), "its rule"),
                    () -> assertEquals(List.of(fax), heldBeforeWrites, "the refusals leave the held fax alone"),
                    () -> assertEquals(byContacts, afterContacts, "saveContacts keeps the held fax"),
                    () -> assertEquals(byConfirmation, afterConfirmation, "confirm with contacts keeps it"),
                    () -> assertEquals(bySave, contactsOf(persons, unbound), "save keeps the held fax of an entry"));
            assertNoContactValue(remote.repository(), List.of(fax, unboundFax, newFax));
        }
    }

    @Test
    @DisplayName("GDR-DIR-2, GDR-DIR-16: the contacts of a bound entry are changed by its pair and by a bound administrator, the rest of the entry kept")
    void shouldChangeContactsOfBoundEntry(@Remote LocalRemote remote) throws Exception {
        var alias = word();
        var persons = directoryOf(alias);
        List<PersonEntry.Contact> initial = List.of(email(true));
        List<PersonEntry.Contact> byPair = List.of(phone(), email(true));
        List<PersonEntry.Contact> byAdministrator = List.of(email(false));

        try (var ignored = attached(remote, alias, persons)) {
            var pair = created(persons, initial);
            String pseudonym = pseudonymOf(persons, pair);
            var before = assertInstanceOf(PersonEntry.Member.class, value(persons.entry(pseudonym)));
            var administrator = boundAdministrator(persons, AUTHORITY);
            String administratorPseudonym = pseudonymOf(persons, administrator);

            value(recorded(persons.saveContacts(pair, attestation(), pseudonym, byPair)));
            var afterPair = contactsOf(persons, pseudonym);
            RevCommit pairCommit = mainCommit(remote.repository());
            value(recorded(persons.saveContacts(administrator, attestation(), pseudonym, byAdministrator)));
            RevCommit administratorCommit = mainCommit(remote.repository());
            var after = assertInstanceOf(PersonEntry.Member.class, value(persons.entry(pseudonym)));

            assertAll(
                    () -> assertEquals(byPair, afterPair, "the pair changes its contacts"),
                    () -> assertEquals(pseudonym, pairCommit.getAuthorIdent().getName(), "authored by the pair"),
                    () -> assertEquals(byAdministrator, after.contacts(), "the administrator changes them"),
                    () -> assertEquals(administratorPseudonym, administratorCommit.getAuthorIdent().getName(),
                            "authored by the administrator"),
                    () -> assertEquals(before.name(), after.name(), "the name is kept"),
                    () -> assertEquals(before.memberships(), after.memberships(), "the memberships are kept"),
                    () -> assertEquals(pseudonym, value(persons.pseudonym(pair.authority(), pair.subject())),
                            "and the entry stays bound to the pair"));
            List<PersonEntry.Contact> all = new ArrayList<>(initial);
            all.addAll(byPair);
            all.addAll(byAdministrator);
            assertNoContactValue(remote.repository(), all);
        }
    }

    @Test
    // the entry is created through the directory and its initials then removed on main by hand, so saveContacts meets
    // a bound entry without initials
    @DisplayName("GDR-DIR-16, GDR-DIR-18: saveContacts assigns initials to a hand-written entry without them")
    void shouldAssignInitialsThroughSaveContacts(@Remote LocalRemote remote) throws Exception {
        var alias = word();
        var persons = directoryOf(alias);
        List<PersonEntry.Contact> contacts = List.of(email(true));

        try (var opened = attached(remote, alias, persons)) {
            var pair = created(persons, List.of());
            String pseudonym = pseudonymOf(persons, pair);
            DirectoryFixtures.withoutInitialsOnMain(remote.repository(), pseudonym);
            value(opened.writer().fetch());
            var before = assertInstanceOf(PersonEntry.Member.class, value(persons.entry(pseudonym)));

            value(recorded(persons.saveContacts(pair, attestation(), pseudonym, contacts)));
            var after = assertInstanceOf(PersonEntry.Member.class, value(persons.entry(pseudonym)));

            assertAll(
                    () -> assertNull(before.initials(), "the hand-written entry reads without initials"),
                    () -> assertEquals(contacts, after.contacts(), "the contacts are written"),
                    () -> assertNotNull(after.initials(), "and initials assigned"));
            assertNoContactValue(remote.repository(), contacts);
        }
    }

    @Test
    @DisplayName("GDR-DIR-2: a change of the name or the memberships of a bound entry stays REFUSED and writes nothing")
    void shouldRefuseChangeOfNameAndMembershipsOfBoundEntry(@Remote LocalRemote remote) throws Exception {
        var alias = word();
        var persons = directoryOf(alias);

        try (var ignored = attached(remote, alias, persons)) {
            var pair = created(persons, List.of(email(true)));
            String pseudonym = pseudonymOf(persons, pair);
            var before = assertInstanceOf(PersonEntry.Member.class, value(persons.entry(pseudonym)));
            var administrator = boundAdministrator(persons, AUTHORITY);
            ObjectId tip = mainCommit(remote.repository()).getId();

            var renamed = recorded(persons.save(administrator, attestation(), new PersonEntry.Member(pseudonym,
                    word(), before.memberships(), before.contacts(), null, null)));
            var regrouped = recorded(persons.save(administrator, attestation(), new PersonEntry.Member(pseudonym,
                    before.name(), Set.of(new Membership("catalogs/team/platform", "catalogs/role/reviewer")), before.contacts(), null,
                    null)));
            var byPair = recorded(persons.save(pair, attestation(), new PersonEntry.Member(pseudonym, word(),
                    before.memberships(), before.contacts(), null, null)));

            assertAll(
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.REFUSED), renamed.outcome(),
                            "a new name"),
                    () -> assertEquals(GitPersonDirectory.ENTRY_BOUND_DETAIL, renamed.detail(), "the detail"),
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.REFUSED), regrouped.outcome(),
                            "new memberships"),
                    () -> assertEquals(GitPersonDirectory.ENTRY_BOUND_DETAIL, regrouped.detail(), "the detail"),
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.REFUSED), byPair.outcome(),
                            "nor by the pair itself"),
                    () -> assertEquals(tip, mainCommit(remote.repository()).getId(), "nothing pushed"),
                    () -> assertEquals(before, value(persons.entry(pseudonym)), "the entry is unchanged"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-16: saveContacts REFUSES an unbound entry and an author whose pseudonym names no bound entry, and writes nothing")
    void shouldRefuseSaveContactsOfUnboundEntryOrUnboundAuthor(@Remote LocalRemote remote) throws Exception {
        var alias = word();
        var persons = directoryOf(alias);
        List<PersonEntry.Contact> contacts = List.of(email(true));

        try (var ignored = attached(remote, alias, persons)) {
            var administrator = boundAdministrator(persons, AUTHORITY);
            String unbound = value(persons.saveUnbound(administrator, attestation(), word(), MEMBERSHIPS, List.of()));
            String bound = pseudonymOf(persons, created(persons, List.of()));
            var withoutEntry = loggedIn(persons, AUTHORITY);
            ObjectId tip = mainCommit(remote.repository()).getId();

            var ofUnbound = recorded(persons.saveContacts(administrator, attestation(), unbound, contacts));
            var byUnboundAuthor = recorded(persons.saveContacts(withoutEntry, attestation(), bound, contacts));

            assertAll(
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.REFUSED), ofUnbound.outcome(),
                            "an unbound entry changes its contacts through save"),
                    () -> assertEquals(GitPersonDirectory.NOT_BOUND_DETAIL, ofUnbound.detail(), "the detail"),
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.REFUSED), byUnboundAuthor.outcome(),
                            "an author without an entry"),
                    () -> assertEquals(GitPersonDirectory.NO_BOUND_ENTRY, byUnboundAuthor.detail(),
                            "refused by the resolution of the author, which answers no pair without an entry"),
                    () -> assertEquals(tip, mainCommit(remote.repository()).getId(), "nothing pushed"),
                    () -> assertEquals(List.of(), contactsOf(persons, bound), "the bound entry holds none"));
            assertNoContactValue(remote.repository(), contacts);
        }
    }

    @Test
    @DisplayName("GDR-DIR-16: a contact the communication types refuse is MALFORMED before the save of every write, naming the position and the rule, and nothing is written")
    void shouldRefuseInvalidContactBeforeTheSave(@Remote LocalRemote remote) throws Exception {
        var alias = word();
        var persons = directoryOf(alias);
        var noMatch = new PersonEntry.Contact("email", word(), false);
        var unknownType = new PersonEntry.Contact(word(), word() + "@" + word(), false);
        var retired = new PersonEntry.Contact("fax", phone().value(), false);
        var secondPreferred = List.of(email(true), email(true));

        try (var ignored = attached(remote, alias, persons)) {
            var administrator = boundAdministrator(persons, AUTHORITY);
            var pair = created(persons, List.of());
            String bound = pseudonymOf(persons, pair);
            String unbound = value(persons.saveUnbound(administrator, attestation(), word(), MEMBERSHIPS, List.of()));
            var newPair = loggedIn(persons, AUTHORITY);
            ObjectId tip = mainCommit(remote.repository()).getId();

            var create = recorded(persons.create(newPair.authority(), newPair.subject(), word(), MEMBERSHIPS,
                    List.of(noMatch), attestation()));
            var saveUnbound = recorded(persons.saveUnbound(administrator, attestation(), word(), MEMBERSHIPS,
                    List.of(email(false), unknownType)));
            var save = recorded(persons.save(administrator, attestation(),
                    new PersonEntry.Member(unbound, word(), MEMBERSHIPS, List.of(retired), null, null)));
            var bind = recorded(persons.bind(unbound, AUTHORITY, word(), word(), MEMBERSHIPS, secondPreferred,
                    attestation()));
            // an entry that is bound already is not bindable: the malformed contact is refused before that state
            var bindNotBindable = recorded(persons.bind(bound, AUTHORITY, word(), word(), MEMBERSHIPS,
                    List.of(noMatch), attestation()));
            var confirm = recorded(persons.confirm(bound, pair, attestation(), List.of(noMatch)));
            var saveContacts = recorded(persons.saveContacts(pair, attestation(), bound, List.of(retired)));

            var malformed = new DirectoryResult.PassedOn(StoreOutcome.MALFORMED);
            assertAll(
                    () -> assertEquals(malformed, create.outcome(), "create"),
                    () -> assertEquals("contacts[0]." + Contacts.NO_MATCH, create.detail(), "create's rule"),
                    () -> assertEquals(malformed, saveUnbound.outcome(), "saveUnbound"),
                    () -> assertEquals("contacts[1]." + Contacts.UNKNOWN_TYPE, saveUnbound.detail(),
                            "saveUnbound's rule"),
                    () -> assertEquals(malformed, save.outcome(), "save"),
                    () -> assertEquals("contacts[0]." + Contacts.RETIRED_TYPE, save.detail(), "save's rule"),
                    () -> assertEquals(malformed, bind.outcome(), "bind"),
                    () -> assertEquals("contacts[1]." + Contacts.SECOND_PREFERRED, bind.detail(), "bind's rule"),
                    () -> assertEquals(malformed, bindNotBindable.outcome(), "bind, malformed before the state"),
                    () -> assertEquals("contacts[0]." + Contacts.NO_MATCH, bindNotBindable.detail(),
                            "bind's rule before the state"),
                    () -> assertEquals(malformed, confirm.outcome(), "confirm"),
                    () -> assertEquals(malformed, saveContacts.outcome(), "saveContacts"),
                    () -> assertEquals("contacts[0]." + Contacts.RETIRED_TYPE, saveContacts.detail(),
                            "saveContacts' rule"),
                    () -> assertEquals(tip, mainCommit(remote.repository()).getId(), "nothing pushed"));
            List<PersonEntry.Contact> all = new ArrayList<>(List.of(noMatch, unknownType, retired));
            all.addAll(secondPreferred);
            assertNoContactValue(remote.repository(), all);
        }
    }

    @Test
    // the catalogs live in a repository of their own; the signing key source runs in the window after the first
    // attempt ran its step and before its push, retires the type of the contact in that repository and fetches it, so
    // the catalogs publish the retirement, and moves main of the persons' repository, so the push is refused and the
    // second attempt runs the step again on the new tip
    @DisplayName("GDR-DIR-16: a contact whose type the catalogs retire between the check before the save and an attempt is MALFORMED on the tip of that attempt")
    void shouldRefuseContactOnTheTipOfAnAttempt(@Remote LocalRemote personsRemote, @Remote LocalRemote catalogRemote)
            throws Exception {
        commitOnMain(personsRemote.repository(), Map.of("README.md", word()));
        commitOnMain(catalogRemote.repository(), Map.of(CatalogSnapshot.COMMUNICATION_TYPES, COMMUNICATION_TYPES));
        var catalogAlias = word();
        var personsAlias = word();
        Map<String, Object> section = directory(catalogAlias);
        section.put("persons", Map.of("repository", personsAlias));
        var persons = value(GitPersonDirectory.from(tree(section, GitPersonDirectory.PROVIDER_ID)));
        var catalogs = value(Catalogs.from(tree(section, GitPersonDirectory.PROVIDER_ID)));
        AtomicReference<Runnable> beforeSign = new AtomicReference<>(() -> {
        });
        var email = email(true);
        String retiredEmail = COMMUNICATION_TYPES.replace("  pattern: '[^@\\s]+@[^@\\s]+'\n",
                "  pattern: '[^@\\s]+@[^@\\s]+'\n  retired: true\n");

        try (var catalogWriter = open(catalogRemote, catalogAlias, tree(section,
                     DirectoryFixtures.EMPTY_DIRECTORY_ID), temp);
             var opened = openPersons(personsRemote, personsAlias, tree(section, GitPersonDirectory.PROVIDER_ID),
                     temp, persons, hookedSigning(beforeSign))) {
            value(catalogs.attach(catalogWriter.writer(), catalogWriter.repository()));
            value(persons.attach(opened.writer(), opened.repository(), catalogs));
            var pair = loggedIn(persons, AUTHORITY);
            ObjectId tip = mainCommit(personsRemote.repository()).getId();
            beforeSign.set(() -> {
                try {
                    commitOnMain(catalogRemote.repository(),
                            Map.of(CatalogSnapshot.COMMUNICATION_TYPES, retiredEmail));
                    value(catalogWriter.writer().fetch());
                    commitOnMain(personsRemote.repository(), Map.of("README.md", word()));
                } catch (IOException e) {
                    throw new IllegalStateException(e);
                }
            });

            var created = recorded(persons.create(pair.authority(), pair.subject(), word(), MEMBERSHIPS,
                    List.of(email), attestation()));
            ObjectId moved = mainCommit(personsRemote.repository()).getId();

            assertAll(
                    () -> assertTrue(retiredEmail.contains("+'\n  retired: true\n- id: phone"),
                            "the fixture retires the e-mail"),
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.MALFORMED), created.outcome(),
                            () -> "the second attempt refuses the retired type: " + created.detail()),
                    () -> assertEquals(GitPersonDirectory.CONTACTS_REFUSED_DETAIL, created.detail(),
                            "the fixed detail of a refusal on the tip"),
                    () -> assertNotEquals(tip, moved, "main of the persons moved in the window"),
                    () -> assertEquals(List.of(), entryFiles(personsRemote.repository()), "no entry is pushed"));
            assertNoContactValue(personsRemote.repository(), List.of(email));
        }
    }

    @Test
    // the catalogs live in a repository of their own; the signing key source runs in the window after the first
    // attempt ran its step and before its push, detaches the catalogs and moves main of the persons' repository, so
    // the push is refused and the second attempt runs the step again while no communication type can be read
    @DisplayName("GDR-DIR-16: a write whose catalogs are detached between the check before the save and an attempt is UNAVAILABLE on the tip of that attempt")
    void shouldBeUnavailableWhenCatalogsDetachBeforeAnAttempt(@Remote LocalRemote personsRemote,
            @Remote LocalRemote catalogRemote) throws Exception {
        commitOnMain(personsRemote.repository(), Map.of("README.md", word()));
        commitOnMain(catalogRemote.repository(), Map.of(CatalogSnapshot.COMMUNICATION_TYPES, COMMUNICATION_TYPES));
        var catalogAlias = word();
        var personsAlias = word();
        Map<String, Object> section = directory(catalogAlias);
        section.put("persons", Map.of("repository", personsAlias));
        var persons = value(GitPersonDirectory.from(tree(section, GitPersonDirectory.PROVIDER_ID)));
        var catalogs = value(Catalogs.from(tree(section, GitPersonDirectory.PROVIDER_ID)));
        AtomicReference<Runnable> beforeSign = new AtomicReference<>(() -> {
        });
        var email = email(true);

        try (var catalogWriter = open(catalogRemote, catalogAlias, tree(section,
                     DirectoryFixtures.EMPTY_DIRECTORY_ID), temp);
             var opened = openPersons(personsRemote, personsAlias, tree(section, GitPersonDirectory.PROVIDER_ID),
                     temp, persons, hookedSigning(beforeSign))) {
            var subscription = value(catalogs.attach(catalogWriter.writer(), catalogWriter.repository()));
            value(persons.attach(opened.writer(), opened.repository(), catalogs));
            var pair = loggedIn(persons, AUTHORITY);
            ObjectId tip = mainCommit(personsRemote.repository()).getId();
            beforeSign.set(() -> {
                subscription.close();
                try {
                    commitOnMain(personsRemote.repository(), Map.of("README.md", word()));
                } catch (IOException e) {
                    throw new IllegalStateException(e);
                }
            });

            var created = recorded(persons.create(pair.authority(), pair.subject(), word(), MEMBERSHIPS,
                    List.of(email), attestation()));
            ObjectId moved = mainCommit(personsRemote.repository()).getId();

            assertAll(
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.UNAVAILABLE), created.outcome(),
                            () -> "the second attempt reads no communication type: " + created.detail()),
                    () -> assertEquals(GitPersonDirectory.CONTACTS_UNAVAILABLE_DETAIL, created.detail(),
                            "the fixed detail of unavailable communication types on the tip"),
                    () -> assertNotEquals(tip, moved, "main of the persons moved in the window"),
                    () -> assertEquals(List.of(), entryFiles(personsRemote.repository()), "no entry is pushed"));
            assertNoContactValue(personsRemote.repository(), List.of(email));
        }
    }

    @Test
    @DisplayName("GDR-DIR-16: a write with contacts while the catalogs are not attached is UNAVAILABLE and writes nothing; one without contacts proceeds")
    void shouldBeUnavailableWithContactsWhileCatalogsUnattached(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), Map.of(CatalogSnapshot.COMMUNICATION_TYPES, COMMUNICATION_TYPES));
        var alias = word();
        var persons = directoryOf(alias);
        List<PersonEntry.Contact> contacts = List.of(email(true));

        try (var opened = openPersons(remote, alias, tree(directory(alias), GitPersonDirectory.PROVIDER_ID), temp,
                     persons)) {
            value(persons.attach(opened.writer(), opened.repository(), catalogs(opened)));
            var pair = loggedIn(persons, AUTHORITY);
            ObjectId tip = mainCommit(remote.repository()).getId();

            var withContacts = recorded(persons.create(pair.authority(), pair.subject(), word(), MEMBERSHIPS,
                    contacts, attestation()));
            var notWritten = mainCommit(remote.repository()).getId();
            var withoutContacts = recorded(persons.create(pair.authority(), pair.subject(), word(), MEMBERSHIPS,
                    List.of(), attestation()));
            String pseudonym = value(withoutContacts);
            var saveContacts = recorded(persons.saveContacts(pair, attestation(), pseudonym, contacts));

            assertAll(
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.UNAVAILABLE), withContacts.outcome(),
                            "the communication types cannot be read"),
                    () -> assertEquals(Catalogs.NOT_ATTACHED, withContacts.detail(), "the detail"),
                    () -> assertEquals(tip, notWritten, "nothing pushed"),
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.UNAVAILABLE), saveContacts.outcome(),
                            "saveContacts as well"),
                    () -> assertEquals(List.of(), contactsOf(persons, pseudonym),
                            "the write without contacts reads no catalog and proceeds"));
            assertNoContactValue(remote.repository(), contacts);
        }
    }

    @Test
    // the signing key source runs in the window after the first attempt ran its step and before its push and moves
    // main of the persons' repository, so the push is refused and the second attempt runs the step on the changed tip
    @DisplayName("GDR-DIR-16: saveContacts refuses on the tip of an attempt an entry deleted or unbound and an author no longer bound since the check before the save, and writes nothing")
    void shouldRefuseSaveContactsOnTheTipOfAnAttempt(@Remote LocalRemote remote) throws Exception {
        var alias = word();
        var persons = directoryOf(alias);
        AtomicReference<Runnable> beforeSign = new AtomicReference<>(() -> {
        });
        AtomicReference<ObjectId> moved = new AtomicReference<>();
        List<PersonEntry.Contact> contacts = List.of(email(true));
        commitOnMain(remote.repository(), Map.of(CatalogSnapshot.COMMUNICATION_TYPES, COMMUNICATION_TYPES));

        try (var opened = openPersons(remote, alias, tree(directory(alias), GitPersonDirectory.PROVIDER_ID), temp,
                     persons, hookedSigning(beforeSign))) {
            value(persons.attach(opened.writer(), opened.repository(), attachedCatalogs(opened)));
            var administrator = boundAdministrator(persons, AUTHORITY);
            String deleted = pseudonymOf(persons, created(persons, List.of()));
            String unbound = pseudonymOf(persons, created(persons, List.of()));
            String kept = pseudonymOf(persons, created(persons, List.of()));
            String administratorPath = PersonSave.path(pseudonymOf(persons, administrator));

            beforeSign.set(DirectoryFixtures.changingMain(remote.repository(),
                    files -> files.remove(PersonSave.path(deleted)), moved));
            var ofDeleted = recorded(persons.saveContacts(administrator, attestation(), deleted, contacts));
            ObjectId afterDeleted = mainCommit(remote.repository()).getId();
            ObjectId deletedMove = moved.get();
            beforeSign.set(DirectoryFixtures.changingMain(remote.repository(),
                    files -> files.computeIfPresent(PersonSave.path(unbound),
                            (path, entry) -> DirectoryFixtures.unbound(entry)), moved));
            var ofUnbound = recorded(persons.saveContacts(administrator, attestation(), unbound, contacts));
            ObjectId afterUnbound = mainCommit(remote.repository()).getId();
            ObjectId unboundMove = moved.get();
            beforeSign.set(DirectoryFixtures.changingMain(remote.repository(),
                    files -> files.remove(administratorPath), moved));
            var byUnboundAuthor = recorded(persons.saveContacts(administrator, attestation(), kept, contacts));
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
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.REFUSED), byUnboundAuthor.outcome(),
                            () -> "the author's entry is deleted meanwhile: " + byUnboundAuthor.detail()),
                    () -> assertEquals(GitPersonDirectory.AUTHOR_NOT_BOUND_DETAIL, byUnboundAuthor.detail(),
                            "the detail"),
                    () -> assertEquals(moved.get(), afterAuthor, "nothing pushed after the move"),
                    () -> assertEquals(List.of(), contactsOf(persons, kept), "the kept entry holds no contact"));
            assertNoContactValue(remote.repository(), contacts);
        }
    }

    @Test
    // the signing key source runs in the window after the first attempt ran its step and before its push and removes
    // the administrator's entry from main of the persons' repository behind this instance's back, so the push is
    // refused and the second attempt runs the step on a tip where the author's pseudonym names no entry
    @DisplayName("GDR-DIR-16: confirm with contacts refuses on the tip of an attempt an author whose entry was removed since the check before the save, and writes nothing")
    void shouldRefuseConfirmWithContactsOfAuthorRemovedOnTheTip(@Remote LocalRemote remote) throws Exception {
        var alias = word();
        var persons = directoryOf(alias);
        AtomicReference<Runnable> beforeSign = new AtomicReference<>(() -> {
        });
        AtomicReference<ObjectId> moved = new AtomicReference<>();
        List<PersonEntry.Contact> initial = List.of(email(true));
        List<PersonEntry.Contact> contacts = List.of(email(false), phone());
        commitOnMain(remote.repository(), Map.of(CatalogSnapshot.COMMUNICATION_TYPES, COMMUNICATION_TYPES));

        try (var opened = openPersons(remote, alias, tree(directory(alias), GitPersonDirectory.PROVIDER_ID), temp,
                     persons, hookedSigning(beforeSign))) {
            value(persons.attach(opened.writer(), opened.repository(), attachedCatalogs(opened)));
            var administrator = boundAdministrator(persons, AUTHORITY);
            String pseudonym = pseudonymOf(persons, created(persons, initial));
            String administratorPath = PersonSave.path(pseudonymOf(persons, administrator));
            var before = assertInstanceOf(PersonEntry.Member.class, value(persons.entry(pseudonym)));

            beforeSign.set(DirectoryFixtures.changingMain(remote.repository(),
                    files -> files.remove(administratorPath), moved));
            var confirmed = recorded(persons.confirm(pseudonym, administrator, attestation(), contacts));
            ObjectId afterConfirm = mainCommit(remote.repository()).getId();

            assertAll(
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.REFUSED), confirmed.outcome(),
                            () -> "the author's entry is removed meanwhile: " + confirmed.detail()),
                    () -> assertEquals(GitPersonDirectory.AUTHOR_NOT_BOUND_DETAIL, confirmed.detail(),
                            "the detail saveContacts gives"),
                    () -> assertEquals(moved.get(), afterConfirm, "nothing pushed after the move"),
                    () -> assertEquals(initial, contactsOf(persons, pseudonym), "the contacts are unchanged"),
                    () -> assertEquals(before, value(persons.entry(pseudonym)), "the entry is unchanged"));
            List<PersonEntry.Contact> all = new ArrayList<>(initial);
            all.addAll(contacts);
            assertNoContactValue(remote.repository(), all);
        }
    }

    @Test
    // the signing key source runs in the window after the first attempt ran its step and before its push and moves
    // main of the persons' repository, so the push is refused and the second attempt runs the step on the changed tip
    @DisplayName("GDR-DIR-16: confirm with contacts refuses on the tip of an attempt an entry deleted or unbound since the check before the save, and writes nothing")
    void shouldRefuseConfirmWithContactsOfEntryDeletedOrUnboundOnTheTip(@Remote LocalRemote remote)
            throws Exception {
        var alias = word();
        var persons = directoryOf(alias);
        AtomicReference<Runnable> beforeSign = new AtomicReference<>(() -> {
        });
        AtomicReference<ObjectId> moved = new AtomicReference<>();
        List<PersonEntry.Contact> contacts = List.of(email(true));
        commitOnMain(remote.repository(), Map.of(CatalogSnapshot.COMMUNICATION_TYPES, COMMUNICATION_TYPES));

        try (var opened = openPersons(remote, alias, tree(directory(alias), GitPersonDirectory.PROVIDER_ID), temp,
                     persons, hookedSigning(beforeSign))) {
            value(persons.attach(opened.writer(), opened.repository(), attachedCatalogs(opened)));
            var administrator = boundAdministrator(persons, AUTHORITY);
            String deleted = pseudonymOf(persons, created(persons, List.of()));
            String unbound = pseudonymOf(persons, created(persons, List.of()));

            beforeSign.set(DirectoryFixtures.changingMain(remote.repository(),
                    files -> files.remove(PersonSave.path(deleted)), moved));
            var ofDeleted = recorded(persons.confirm(deleted, administrator, attestation(), contacts));
            ObjectId afterDeleted = mainCommit(remote.repository()).getId();
            ObjectId deletedMove = moved.get();
            beforeSign.set(DirectoryFixtures.changingMain(remote.repository(),
                    files -> files.computeIfPresent(PersonSave.path(unbound),
                            (path, entry) -> DirectoryFixtures.unbound(entry)), moved));
            var ofUnbound = recorded(persons.confirm(unbound, administrator, attestation(), contacts));
            ObjectId afterUnbound = mainCommit(remote.repository()).getId();

            assertAll(
                    () -> assertEquals(new DirectoryResult.PassedOn(new StoreResult.PassedOn(GitOutcome.NOT_FOUND)),
                            ofDeleted.outcome(), () -> "the entry is deleted meanwhile: " + ofDeleted.detail()),
                    () -> assertEquals(GitPersonDirectory.NO_ENTRY, ofDeleted.detail(), "the detail"),
                    () -> assertEquals(deletedMove, afterDeleted, "nothing pushed after the move"),
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.REFUSED), ofUnbound.outcome(),
                            () -> "the entry is unbound meanwhile: " + ofUnbound.detail()),
                    () -> assertEquals(GitPersonDirectory.NOT_BOUND_DETAIL, ofUnbound.detail(), "the detail"),
                    () -> assertEquals(moved.get(), afterUnbound, "nothing pushed after the move"));
            assertNoContactValue(remote.repository(), contacts);
        }
    }

    /** The paths of the entry files on the tip of {@code main}. */
    private static List<String> entryFiles(Repository repository) throws IOException {
        List<String> paths = new ArrayList<>();
        RevCommit commit = mainCommit(repository);
        try (var walk = new TreeWalk(repository)) {
            walk.addTree(commit.getTree());
            walk.setRecursive(true);
            while (walk.next()) {
                if (walk.getPathString().startsWith(PersonIndex.PERSONS)) {
                    paths.add(walk.getPathString());
                }
            }
        }
        return paths;
    }
}
