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
import static de.cuioss.git.document.directory.DirectoryFixtures.directory;
import static de.cuioss.git.document.directory.DirectoryFixtures.email;
import static de.cuioss.git.document.directory.DirectoryFixtures.fileOnMain;
import static de.cuioss.git.document.directory.DirectoryFixtures.holdersOf;
import static de.cuioss.git.document.directory.DirectoryFixtures.mainCommit;
import static de.cuioss.git.document.directory.DirectoryFixtures.member;
import static de.cuioss.git.document.directory.DirectoryFixtures.openPersons;
import static de.cuioss.git.document.directory.DirectoryFixtures.phone;
import static de.cuioss.git.document.directory.DirectoryFixtures.tree;
import static de.cuioss.git.document.directory.DirectoryFixtures.unboundHolding;
import static de.cuioss.git.document.directory.DirectoryFixtures.value;
import static de.cuioss.git.document.directory.DirectoryFixtures.word;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import java.util.logging.LogRecord;


import de.cuioss.git.document.store.BinaryContent;
import de.cuioss.git.document.store.Caller;
import de.cuioss.git.document.store.Membership;
import de.cuioss.git.document.store.PersonDirectory;
import de.cuioss.git.document.store.PersonEntry;
import de.cuioss.git.document.store.PersonQuery;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.TestLoggerFactory;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * GDR-DIR-7: the prefilled, unbound entries of the person directory {@code git}, saved and changed by an administrator
 * through a real {@code StoreWriter} of the persons' repository over a {@code git-testing} local remote: an unbound entry
 * holds neither subject hash nor {@code confirmed}, resolves like a bound one and is a binding candidate; it holds at
 * least one membership; the administrator may change its name and memberships until a first login binds it, not after;
 * and its pseudonym authors no save before its binding. No detail or log names the name (GDR-NFR-3).
 */
@EnableGeneratorController
@EnableTestLogger(rootLevel = TestLogLevel.TRACE)
@DisplayName("Prefilled entries: GDR-DIR-7")
class PrefilledEntryTest {

    private static final String AUTHORITY = "https://idp.example";
    private static final String TEAM = "catalogs/team/payments";
    private static final String ROLE = "catalogs/role/security-champion";
    private static final Set<Membership> MEMBERSHIPS = Set.of(new Membership(TEAM, ROLE));
    private static final Set<Membership> CHANGED = Set.of(new Membership(TEAM, "catalogs/role/reviewer"),
            new Membership("catalogs/team/platform", ROLE));
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 1);
    /** The identifier of {@code PERSON_SAVED}, the start of its log message. */
    private static final String PERSON_SAVED = GitDirectoryLogMessages.PREFIX + "-3:";

    @TempDir
    Path temp;

    /** Every detail the code produced. */
    private final List<String> details = new ArrayList<>();

    private static String path(String pseudonym) {
        return PersonIndex.PERSONS + pseudonym + ".yaml";
    }

    /**
     * The initials assigned to an entry whose name is one generated word of lower-case letters, when no other entry
     * holds them (GDR-DIR-18): its first and its last letter, in upper case.
     */
    private static String firstAndLast(String name) {
        return (name.substring(0, 1) + name.substring(name.length() - 1)).toUpperCase(Locale.ROOT);
    }

    /** A member with a pseudonym, a name, memberships and initials, and no contacts or image. */
    private static PersonEntry.Member initialled(String pseudonym, String name, Set<Membership> memberships,
            String initials) {
        return new PersonEntry.Member(pseudonym, name, memberships, List.of(), initials, null);
    }

    /** The administrator of the test, whose bound entry every commit of the test carries. */
    private final DirectoryFixtures.SeededAdministrator seeded = DirectoryFixtures.SeededAdministrator.of(AUTHORITY);

    /**
     * Commits the files onto {@code main} of a repository together with the administrator's bound entry; it takes the
     * place of {@link DirectoryFixtures#commitOnMain} in this class. The entry holds no initials and no membership, so
     * the initials and the holders and candidates the tests expect stay as without it.
     */
    private ObjectId commitOnMain(Repository repository, Map<String, String> files) throws IOException {
        return DirectoryFixtures.commitOnMain(repository, seeded.with(files));
    }

    /**
     * The administrator authoring the saves: a pair the directory resolves through its bound entry, since a pair without
     * an entry authors no write.
     */
    private Caller administrator(GitPersonDirectory persons) {
        assertTrue(persons.pseudonym(seeded.authority(), seeded.subject()).isOk(),
                "the control: the administrator resolves through its entry");
        return seeded.caller();
    }

    /** The directory of the persons' repository of the alias, unattached, today being {@link #TODAY}. */
    private static GitPersonDirectory directoryOf(String alias) {
        return directoryOf(alias, new Pseudonyms()::next);
    }

    /**
     * The directory of the persons' repository of the alias, unattached, today being {@link #TODAY}, drawing every new
     * pseudonym from the given source.
     */
    private static GitPersonDirectory directoryOf(String alias, Supplier<String> newPseudonyms) {
        return value(GitPersonDirectory.from(tree(directory(alias), GitPersonDirectory.PROVIDER_ID),
                newPseudonyms, () -> {
                }, Clock.fixed(TODAY.atStartOfDay().toInstant(ZoneOffset.UTC), ZoneOffset.UTC)));
    }

    /** Opens a clone of the persons' repository and attaches the directory to it. */
    private DirectoryFixtures.Opened attached(LocalRemote remote, String alias, GitPersonDirectory persons)
            throws IOException {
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

    /** Asserts that no recorded detail, no log text and no commit message names one of the secrets. */
    private void assertNotDisclosed(Repository remote, String... secrets) throws IOException {
        List<String> texts = new ArrayList<>(details);
        for (LogRecord logRecord : List.copyOf(TestLoggerFactory.getTestHandler().getRecords())) {
            texts.add(String.valueOf(logRecord.getMessage()));
            if (logRecord.getParameters() != null) {
                for (Object parameter : logRecord.getParameters()) {
                    texts.add(String.valueOf(parameter));
                }
            }
        }
        texts.add(mainCommit(remote).getFullMessage());
        for (String secret : secrets) {
            for (String text : texts) {
                assertFalse(text.contains(secret), () -> "a name in: " + text);
            }
        }
    }

    @Test
    @DisplayName("GDR-DIR-7: an unbound entry is saved without subject hash and confirmed, resolves like a bound one and is a binding candidate")
    void shouldSaveUnboundEntry(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), Map.of("README.md", word()));
        var alias = word();
        var persons = directoryOf(alias);
        String name = word();

        try (var ignored = attached(remote, alias, persons)) {
            var administrator = administrator(persons);
            String administratorPseudonym = value(persons.pseudonym(administrator.authority(),
                    administrator.subject()));
            var saved = recorded(persons.saveUnbound(administrator, attestation(), name, MEMBERSHIPS, List.of()));
            String pseudonym = value(saved);
            String file = fileOnMain(remote.repository(), path(pseudonym)).orElse("");
            RevCommit commit = mainCommit(remote.repository());

            assertAll(
                    () -> assertTrue(Pseudonyms.isValid(pseudonym), "a new pseudonym"),
                    () -> assertFalse(file.contains("subject-hash"), "no subject hash"),
                    () -> assertFalse(file.contains("confirmed"), "no confirmed"),
                    () -> assertTrue(file.contains("since: \"" + TODAY + "\""), "since today"),
                    () -> assertTrue(file.contains("initials: \"" + firstAndLast(name) + "\""),
                            "initials assigned at creation"),
                    () -> assertEquals(initialled(pseudonym, name, MEMBERSHIPS, firstAndLast(name)),
                            value(persons.entry(pseudonym)), "resolves like a bound entry"),
                    () -> assertEquals(List.of(pseudonym), value(holdersOf(persons, TEAM, ROLE)), "holds its role"),
                    () -> assertEquals(List.of(pseudonym), value(unboundHolding(persons, MEMBERSHIPS)).stream()
                            .map(PersonEntry.Member::pseudonym).toList(), "a binding candidate"),
                    () -> assertNotEquals(administratorPseudonym, pseudonym, "the entry takes its own pseudonym"),
                    () -> assertEquals(administratorPseudonym, commit.getAuthorIdent().getName(),
                            "the administrator authors the save"),
                    () -> assertEquals(List.of(administratorPseudonym), commit.getFooterLines("Actor"),
                            "the administrator is the Actor"));
            assertNotDisclosed(remote.repository(), name);
        }
    }

    @Test
    @DisplayName("GDR-DIR-7, GDR-DIR-16: a prefilled entry with contacts keeps them when a first login binds it with them as its prefill")
    void shouldKeepContactsOfPrefilledEntryWhenBound(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), Map.of(CatalogSnapshot.COMMUNICATION_TYPES, COMMUNICATION_TYPES));
        var alias = word();
        var persons = directoryOf(alias);
        String subject = word();
        List<PersonEntry.Contact> contacts = List.of(phone(), email(true));

        try (var ignored = attached(remote, alias, persons)) {
            var administrator = administrator(persons);
            String pseudonym = value(recorded(persons.saveUnbound(administrator, attestation(), word(), MEMBERSHIPS,
                    contacts)));
            var prefilled = assertInstanceOf(PersonEntry.Member.class, value(persons.entry(pseudonym)));
            persons.login(AUTHORITY, subject);
            String bound = value(recorded(persons.bind(pseudonym, AUTHORITY, subject, word(), MEMBERSHIPS,
                    prefilled.contacts(), attestation())));
            var afterBinding = assertInstanceOf(PersonEntry.Member.class, value(persons.entry(bound)));

            assertAll(
                    () -> assertEquals(contacts, prefilled.contacts(), "the prefilled contacts in their order"),
                    () -> assertEquals(pseudonym, bound, "the prefilled entry is bound"),
                    () -> assertEquals(contacts, afterBinding.contacts(), "the bound entry keeps the contacts"),
                    () -> assertEquals(pseudonym, value(persons.pseudonym(AUTHORITY, subject)), "the pair is bound"));
            assertNotDisclosed(remote.repository(), contacts.stream().map(PersonEntry.Contact::value)
                    .toArray(String[]::new));
        }
    }

    @Test
    @DisplayName("GDR-DIR-7, GDR-DIR-18: a prefilled entry gets initials at creation and keeps them when a first login binds it under another name")
    void shouldKeepInitialsOfPrefilledEntryWhenBound(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), Map.of("README.md", word()));
        var alias = word();
        var persons = directoryOf(alias);
        String prefilledName = word();
        String enteredName = word();
        String subject = word();

        try (var ignored = attached(remote, alias, persons)) {
            var administrator = administrator(persons);
            String pseudonym = value(recorded(persons.saveUnbound(administrator, attestation(), prefilledName,
                    MEMBERSHIPS, List.of())));
            String prefilledInitials = assertInstanceOf(PersonEntry.Member.class, value(persons.entry(pseudonym)))
                    .initials();
            persons.login(AUTHORITY, subject);
            String bound = value(recorded(persons.bind(pseudonym, AUTHORITY, subject, enteredName, MEMBERSHIPS,
                    List.of(), attestation())));
            var afterBinding = assertInstanceOf(PersonEntry.Member.class, value(persons.entry(bound)));
            String file = fileOnMain(remote.repository(), path(pseudonym)).orElse("");

            assertAll(
                    () -> assertEquals(firstAndLast(prefilledName), prefilledInitials,
                            "the prefilled entry holds the initials of its name from its creation"),
                    () -> assertEquals(pseudonym, bound, "the prefilled entry is bound"),
                    () -> assertEquals(enteredName, afterBinding.name(), "the bound entry holds the entered name"),
                    () -> assertEquals(prefilledInitials, afterBinding.initials(),
                            "and keeps the initials of the prefilled entry"),
                    () -> assertTrue(file.contains("initials: \"" + firstAndLast(prefilledName) + "\""),
                            "the entry file keeps them"),
                    () -> assertTrue(file.contains("subject-hash"), "the entry is bound"));
            assertNotDisclosed(remote.repository(), prefilledName, enteredName, subject);
        }
    }

    @Test
    @DisplayName("GDR-DIR-7: an unbound entry without a membership, or with a blank name, is MALFORMED and writes nothing")
    void shouldRefuseEntryWithoutMembership(@Remote LocalRemote remote) throws Exception {
        ObjectId tip = commitOnMain(remote.repository(), Map.of("README.md", word()));
        var alias = word();
        var persons = directoryOf(alias);
        String name = word();

        try (var ignored = attached(remote, alias, persons)) {
            var withoutMembership = recorded(persons.saveUnbound(administrator(persons), attestation(), name, Set.of(),
                    List.of()));
            var blankName = recorded(persons.saveUnbound(administrator(persons), attestation(), " ", MEMBERSHIPS,
                    List.of()));

            assertAll(
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.MALFORMED),
                            withoutMembership.outcome(), "no membership"),
                    () -> assertEquals(GitPersonDirectory.NO_MEMBERSHIP, withoutMembership.detail(), "the detail"),
                    () -> assertEquals(GitPersonDirectory.BLANK_NAME, blankName.detail(), "a blank name"),
                    () -> assertEquals(tip, mainCommit(remote.repository()).getId(), "nothing pushed"));
            assertNotDisclosed(remote.repository(), name);
        }
    }

    @Test
    @DisplayName("GDR-DIR-7: the administrator's save REFUSES an entry it cannot edit in place without dropping a key and writes nothing")
    void shouldRefuseSaveThatWouldDropKeys(@Remote LocalRemote remote) throws Exception {
        String pseudonym = new Pseudonyms().next();
        // a flow mapping cannot be edited line by line, and it holds a key the operator added
        String flow = "{name: \"" + word() + "\", memberships: [{team: \"" + TEAM + "\", role: \"" + ROLE
                + "\"}], since: \"2026-11-17\", cost-centre: \"4711\"}\n";
        ObjectId tip = commitOnMain(remote.repository(), Map.of(path(pseudonym), flow));
        var alias = word();
        var persons = directoryOf(alias);
        String name = word();

        try (var ignored = attached(remote, alias, persons)) {
            var refused = recorded(persons.save(administrator(persons), attestation(),
                    member(pseudonym, name, CHANGED)));

            assertAll(
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.REFUSED), refused.outcome(),
                            "the key would be dropped"),
                    () -> assertEquals(GitPersonDirectory.ENTRY_NOT_EDITABLE_DETAIL, refused.detail(),
                            "the fixed detail"),
                    () -> assertEquals(tip, mainCommit(remote.repository()).getId(), "nothing pushed"),
                    () -> assertEquals(flow, fileOnMain(remote.repository(), path(pseudonym)).orElse(""),
                            "the entry is unchanged"),
                    () -> assertEquals(MEMBERSHIPS, value(persons.entry(pseudonym)).memberships(),
                            "and stays readable with its memberships"));
            assertNotDisclosed(remote.repository(), name);
        }
    }

    @Test
    @DisplayName("GDR-DIR-7: the administrator's save REFUSES an entry whose owned memberships hold a comment line and writes nothing")
    void shouldRefuseSaveThatWouldDropCommentInOwnedBlock(@Remote LocalRemote remote) throws Exception {
        String pseudonym = new Pseudonyms().next();
        String withComment = "name: " + word() + "\nmemberships:\n  # granted by the board\n  - team: " + TEAM
                + "\n    role: " + ROLE + "\nsince: 2026-11-17\n";
        ObjectId tip = commitOnMain(remote.repository(), Map.of(path(pseudonym), withComment));
        var alias = word();
        var persons = directoryOf(alias);
        String name = word();

        try (var ignored = attached(remote, alias, persons)) {
            var refused = recorded(persons.save(administrator(persons), attestation(),
                    member(pseudonym, name, CHANGED)));

            assertAll(
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.REFUSED), refused.outcome(),
                            "the comment would be dropped"),
                    () -> assertEquals(GitPersonDirectory.ENTRY_NOT_EDITABLE_DETAIL, refused.detail(),
                            "the fixed detail"),
                    () -> assertEquals(tip, mainCommit(remote.repository()).getId(), "nothing pushed"),
                    () -> assertEquals(withComment, fileOnMain(remote.repository(), path(pseudonym)).orElse(""),
                            "the entry is unchanged"));
            assertNotDisclosed(remote.repository(), name);
        }
    }

    @Test
    @DisplayName("GDR-DIR-7: the administrator's save REFUSES an entry whose owned memberships end a line with a comment and writes nothing")
    void shouldRefuseSaveThatWouldDropTrailingCommentInOwnedBlock(@Remote LocalRemote remote) throws Exception {
        String pseudonym = new Pseudonyms().next();
        String withComment = "name: " + word() + "\nmemberships:\n  - team: \"" + TEAM + "\" # granted by the board\n"
                + "    role: \"" + ROLE + "\"\nsince: 2026-11-17\n";
        ObjectId tip = commitOnMain(remote.repository(), Map.of(path(pseudonym), withComment));
        var alias = word();
        var persons = directoryOf(alias);
        String name = word();

        try (var ignored = attached(remote, alias, persons)) {
            var refused = recorded(persons.save(administrator(persons), attestation(),
                    member(pseudonym, name, CHANGED)));

            assertAll(
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.REFUSED), refused.outcome(),
                            "the comment would be dropped"),
                    () -> assertEquals(GitPersonDirectory.ENTRY_NOT_EDITABLE_DETAIL, refused.detail(),
                            "the fixed detail"),
                    () -> assertEquals(tip, mainCommit(remote.repository()).getId(), "nothing pushed"),
                    () -> assertEquals(withComment, fileOnMain(remote.repository(), path(pseudonym)).orElse(""),
                            "the entry is unchanged"));
            assertNotDisclosed(remote.repository(), name);
        }
    }

    @Test
    @DisplayName("GDR-DIR-7: the administrator's save REFUSES an entry whose owned name continues on a line that opens with a quote and ends with a comment, and writes nothing")
    void shouldRefuseSaveThatWouldDropCommentOnContinuationLine(@Remote LocalRemote remote) throws Exception {
        String pseudonym = new Pseudonyms().next();
        // the quote opens no quoted scalar inside a plain scalar, so " # the first programmer" is a comment
        String withComment = "name: " + word() + "\n  \"Lovelace # the first programmer\"\nmemberships:\n  - team: "
                + TEAM + "\n    role: " + ROLE + "\nsince: 2026-11-17\n";
        ObjectId tip = commitOnMain(remote.repository(), Map.of(path(pseudonym), withComment));
        var alias = word();
        var persons = directoryOf(alias);
        String name = word();

        try (var ignored = attached(remote, alias, persons)) {
            var refused = recorded(persons.save(administrator(persons), attestation(),
                    member(pseudonym, name, CHANGED)));

            assertAll(
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.REFUSED), refused.outcome(),
                            "the comment would be dropped"),
                    () -> assertEquals(GitPersonDirectory.ENTRY_NOT_EDITABLE_DETAIL, refused.detail(),
                            "the fixed detail"),
                    () -> assertEquals(tip, mainCommit(remote.repository()).getId(), "nothing pushed"),
                    () -> assertEquals(withComment, fileOnMain(remote.repository(), path(pseudonym)).orElse(""),
                            "the entry is unchanged"));
            assertNotDisclosed(remote.repository(), name);
        }
    }

    @Test
    @DisplayName("GDR-DIR-7: the administrator's save REFUSES an entry whose name is a block scalar and writes nothing")
    void shouldRefuseSaveOfEntryWithBlockScalarName(@Remote LocalRemote remote) throws Exception {
        String pseudonym = new Pseudonyms().next();
        // the comment search does not classify a block scalar, so it counts as a comment the rewrite could drop
        String withBlockScalar = "name: |\n  " + word() + "\nmemberships:\n  - team: " + TEAM + "\n    role: " + ROLE
                + "\nsince: 2026-11-17\n";
        ObjectId tip = commitOnMain(remote.repository(), Map.of(path(pseudonym), withBlockScalar));
        var alias = word();
        var persons = directoryOf(alias);
        String name = word();

        try (var ignored = attached(remote, alias, persons)) {
            var refused = recorded(persons.save(administrator(persons), attestation(),
                    member(pseudonym, name, CHANGED)));

            assertAll(
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.REFUSED), refused.outcome(),
                            () -> "the block scalar is not rewritten: " + refused.detail()),
                    () -> assertEquals(GitPersonDirectory.ENTRY_NOT_EDITABLE_DETAIL, refused.detail(),
                            "the fixed detail"),
                    () -> assertEquals(tip, mainCommit(remote.repository()).getId(), "nothing pushed"),
                    () -> assertEquals(withBlockScalar, fileOnMain(remote.repository(), path(pseudonym)).orElse(""),
                            "the entry is unchanged"));
            assertNotDisclosed(remote.repository(), name);
        }
    }

    @Test
    @DisplayName("GDR-DIR-7: the administrator's save of an entry whose quoted team and role hold a # succeeds and reads back")
    void shouldSaveEntryWithHashInQuotedMembership(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), Map.of("README.md", word()));
        var alias = word();
        var persons = directoryOf(alias);
        Set<Membership> withHash = Set.of(new Membership("Team #1", "C#"));
        Set<Membership> changedWithHash = Set.of(new Membership("Team #1", "C#"), new Membership("Team #2", "F# 'x'"));
        String changedName = word() + " #" + word();

        String prefilled = word();

        try (var ignored = attached(remote, alias, persons)) {
            var administrator = administrator(persons);
            String pseudonym = value(recorded(persons.saveUnbound(administrator, attestation(), prefilled, withHash,
                    List.of())));
            var saved = recorded(persons.save(administrator, attestation(),
                    member(pseudonym, changedName, changedWithHash)));
            // the initials assigned at creation stay when the name changes
            var expected = initialled(pseudonym, changedName, changedWithHash, firstAndLast(prefilled));

            assertAll(
                    () -> assertEquals(expected, value(saved), () -> "the save succeeds: " + saved.detail()),
                    () -> assertEquals(expected, value(persons.entry(pseudonym)),
                            "the entry reads back with those values"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-7: the administrator's save of an entry it cannot edit in place replaces the memberships it owns, a key nested in one included")
    void shouldSaveEntryReplacingOwnedMemberships(@Remote LocalRemote remote) throws Exception {
        String pseudonym = new Pseudonyms().next();
        // a flow mapping cannot be edited line by line; the nested key lies inside the memberships the save owns
        String flow = "{name: \"" + word() + "\", memberships: [{team: \"" + TEAM + "\", role: \"" + ROLE
                + "\", grade: 3}], since: \"2026-11-17\"}\n";
        commitOnMain(remote.repository(), Map.of(path(pseudonym), flow));
        var alias = word();
        var persons = directoryOf(alias);
        String name = word();

        try (var ignored = attached(remote, alias, persons)) {
            var saved = recorded(persons.save(administrator(persons), attestation(),
                    member(pseudonym, name, CHANGED)));

            assertAll(
                    () -> assertEquals(CHANGED, value(saved).memberships(), "saved with the new memberships"),
                    () -> assertEquals(initialled(pseudonym, name, CHANGED, firstAndLast(name)),
                            value(persons.entry(pseudonym)),
                            "the saved entry resolves with the new memberships and the initials the save assigns"));
            assertNotDisclosed(remote.repository(), name);
        }
    }

    @Test
    @DisplayName("GDR-DIR-7: a prefilled entry may take the last entry file the reading takes, one beyond it is REFUSED; a change of an existing entry is not")
    void shouldRefuseEntryBeyondEntryFileCeiling(@Remote LocalRemote remote) throws Exception {
        var pseudonyms = new Pseudonyms();
        Map<String, String> files = new HashMap<>();
        String existing = pseudonyms.next();
        String entry = "name: " + word() + "\nmemberships:\n  - team: " + TEAM + "\n    role: " + ROLE
                + "\nsince: 2026-11-17\n";
        files.put(path(existing), entry);
        // the administrator's entry, which commitOnMain adds, takes one of the entry files the reading takes
        while (files.size() < PersonIndex.MAX_ENTRY_FILES - 2) {
            files.put(path(pseudonyms.next()), entry);
        }
        commitOnMain(remote.repository(), files);
        var alias = word();
        var persons = directoryOf(alias);
        String lastName = word();
        String name = word();

        try (var ignored = attached(remote, alias, persons)) {
            var administrator = administrator(persons);
            var lastSlot = recorded(persons.saveUnbound(administrator, attestation(), lastName, MEMBERSHIPS,
                    List.of()));
            ObjectId tip = mainCommit(remote.repository()).getId();
            var refused = recorded(persons.saveUnbound(administrator, attestation(), name, MEMBERSHIPS, List.of()));
            var notSaved = mainCommit(remote.repository()).getId();
            var changed = recorded(persons.save(administrator, attestation(),
                    member(existing, word(), CHANGED)));

            assertAll(
                    () -> assertTrue(lastSlot.isOk(), () -> "the last entry file is admitted: " + lastSlot.detail()),
                    () -> assertEquals(initialled(value(lastSlot), lastName, MEMBERSHIPS, firstAndLast(lastName)),
                            value(persons.entry(value(lastSlot))), "and the directory reads it"),
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.REFUSED), refused.outcome(),
                            "the new entry is refused"),
                    () -> assertEquals(GitPersonDirectory.TOO_MANY_ENTRIES_DETAIL, refused.detail(), "the detail"),
                    () -> assertEquals(tip, notSaved, "nothing pushed"),
                    () -> assertEquals(CHANGED, value(changed).memberships(),
                            "the change of an existing entry stays allowed"),
                    () -> assertEquals(CHANGED, value(persons.entry(existing)).memberships(),
                            "and the directory reads it"));
            assertNotDisclosed(remote.repository(), name);
        }
    }

    @Test
    @DisplayName("GDR-DIR-7: a prefilled entry or change that would exceed the reader's bound is MALFORMED and writes nothing")
    void shouldRefuseEntryBeyondTheReaderBound(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), Map.of("README.md", word()));
        var alias = word();
        var persons = directoryOf(alias);
        String prefilled = word();
        String oversizedName = word() + "n".repeat(DirectoryYaml.MAX_FILE_BYTES);
        Set<Membership> oversizedMemberships = Set.of(new Membership(TEAM, ROLE),
                new Membership("t".repeat(DirectoryYaml.MAX_FILE_BYTES), ROLE));

        try (var ignored = attached(remote, alias, persons)) {
            var administrator = administrator(persons);
            String pseudonym = value(persons.saveUnbound(administrator, attestation(), prefilled, MEMBERSHIPS,
                    List.of()));
            ObjectId tip = mainCommit(remote.repository()).getId();
            String before = fileOnMain(remote.repository(), path(pseudonym)).orElse("");

            var newEntry = recorded(persons.saveUnbound(administrator, attestation(), oversizedName, MEMBERSHIPS,
                    List.of()));
            var change = recorded(persons.save(administrator, attestation(),
                    member(pseudonym, prefilled, oversizedMemberships)));

            assertAll(
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.MALFORMED), newEntry.outcome(),
                            "an oversized name"),
                    () -> assertEquals(GitPersonDirectory.ENTRY_TOO_LARGE, newEntry.detail(), "the detail"),
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.MALFORMED), change.outcome(),
                            "an oversized membership"),
                    () -> assertEquals(GitPersonDirectory.ENTRY_TOO_LARGE, change.detail(), "the detail of the change"),
                    () -> assertEquals(tip, mainCommit(remote.repository()).getId(), "nothing pushed"),
                    () -> assertEquals(before, fileOnMain(remote.repository(), path(pseudonym)).orElse(""),
                            "the entry is unchanged"),
                    () -> assertEquals(initialled(pseudonym, prefilled, MEMBERSHIPS, firstAndLast(prefilled)),
                            value(persons.entry(pseudonym)), "and stays readable"));
            assertNotDisclosed(remote.repository(), prefilled, oversizedName);
        }
    }

    @Test
    @DisplayName("GDR-DIR-7: the administrator changes name and memberships until a first login binds the entry, not after")
    void shouldChangeEntryUntilBound(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), Map.of("README.md", word()));
        var alias = word();
        var persons = directoryOf(alias);
        String prefilled = word();
        String changed = word();
        String entered = word();
        String subject = word();

        try (var ignored = attached(remote, alias, persons)) {
            var administrator = administrator(persons);
            String pseudonym = value(persons.saveUnbound(administrator, attestation(), prefilled, MEMBERSHIPS,
                    List.of()));

            var change = recorded(persons.save(administrator, attestation(),
                    member(pseudonym, changed, CHANGED)));
            var afterChange = value(persons.entry(pseudonym));
            var bound = recorded(persons.bind(pseudonym, AUTHORITY, subject, entered, CHANGED, List.of(),
                    attestation()));
            var login = recorded(persons.login(AUTHORITY, subject));
            ObjectId boundTip = mainCommit(remote.repository()).getId();
            var afterBinding = recorded(persons.save(administrator, attestation(),
                    member(pseudonym, word(), MEMBERSHIPS)));
            String file = fileOnMain(remote.repository(), path(pseudonym)).orElse("");

            assertAll(
                    () -> assertEquals(initialled(pseudonym, changed, CHANGED, firstAndLast(prefilled)), value(change),
                            "the change is saved, keeping the initials of the creation"),
                    () -> assertEquals(initialled(pseudonym, changed, CHANGED, firstAndLast(prefilled)), afterChange,
                            "and resolves at once"),
                    () -> assertEquals(pseudonym, value(bound), "a first login binds it"),
                    () -> assertEquals(pseudonym, value(login), "the user logs in under its pseudonym"),
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.REFUSED), afterBinding.outcome(),
                            "no change after the binding"),
                    () -> assertEquals(GitPersonDirectory.ENTRY_BOUND_DETAIL, afterBinding.detail(), "the detail"),
                    () -> assertEquals(boundTip, mainCommit(remote.repository()).getId(), "nothing pushed"),
                    () -> assertTrue(file.contains("since: \"" + TODAY + "\""), "since is kept"),
                    () -> assertTrue(file.contains("subject-hash"), "the entry is bound"));
            assertNotDisclosed(remote.repository(), prefilled, changed, entered, subject);
        }
    }

    @Test
    @DisplayName("GDR-DIR-7: the administrator's change writes name and memberships only and keeps every key and comment the operator added")
    void shouldKeepOperatorKeysOnChange(@Remote LocalRemote remote) throws Exception {
        String pseudonym = new Pseudonyms().next();
        String prefilled = word();
        String keptTail = "since: 2026-11-17\ncost-centre: \"4711\"\nnotes:\n  - first\n";
        commitOnMain(remote.repository(), Map.of(path(pseudonym), "# kept by the operator\nname: " + prefilled
                + "\nmemberships:\n  - team: " + TEAM + "\n    role: " + ROLE + "\n" + keptTail));
        var alias = word();
        var persons = directoryOf(alias);
        String changed = word();

        try (var ignored = attached(remote, alias, persons)) {
            var administrator = administrator(persons);
            var change = recorded(persons.save(administrator, attestation(),
                    member(pseudonym, changed, CHANGED)));
            String file = fileOnMain(remote.repository(), path(pseudonym)).orElse("");

            // the hand-written entry holds no initials, so the change assigns them from the changed name
            String initials = firstAndLast(changed);
            assertAll(
                    () -> assertEquals(initialled(pseudonym, changed, CHANGED, initials), value(change),
                            "the change is saved"),
                    () -> assertEquals("# kept by the operator\nname: \"" + changed + "\"\nmemberships:\n"
                            + "  - team: \"catalogs/team/payments\"\n    role: \"catalogs/role/reviewer\"\n"
                            + "  - team: \"catalogs/team/platform\"\n    role: \"" + ROLE + "\"\ninitials: \"" + initials
                            + "\"\n" + keptTail, file,
                            "name, memberships and the assigned initials are written, every other line is kept"),
                    () -> assertEquals(initialled(pseudonym, changed, CHANGED, initials),
                            value(persons.entry(pseudonym)), "and resolves at once"));
            assertNotDisclosed(remote.repository(), prefilled, changed);
        }
    }

    @Test
    @DisplayName("GDR-DIR-7: a change of an entry bound meanwhile on another instance is REFUSED on the tip")
    void shouldRefuseChangeOfEntryBoundMeanwhile(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), Map.of("README.md", word()));
        var alias = word();
        var administering = directoryOf(alias);
        var loggingIn = directoryOf(alias);

        try (var one = attached(remote, alias, administering); var two = attached(remote, alias, loggingIn)) {
            var administrator = administrator(administering);
            String pseudonym = value(administering.saveUnbound(administrator, attestation(), word(), MEMBERSHIPS,
                    List.of()));
            value(two.writer().fetch());
            value(loggingIn.bind(pseudonym, AUTHORITY, word(), word(), MEMBERSHIPS, List.of(), attestation()));
            ObjectId boundTip = mainCommit(remote.repository()).getId();

            var stale = recorded(administering.save(administrator, attestation(),
                    member(pseudonym, word(), MEMBERSHIPS)));

            assertAll(
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.REFUSED), stale.outcome(),
                            "the step refuses the bound entry"),
                    () -> assertEquals(GitPersonDirectory.ENTRY_BOUND_DETAIL, stale.detail(), "the detail"),
                    () -> assertEquals(boundTip, mainCommit(remote.repository()).getId(), "nothing pushed"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-7: re-saving unchanged values of an entry bound meanwhile on another instance is REFUSED")
    void shouldRefuseUnchangedChangeOfEntryBoundMeanwhile(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), Map.of("README.md", word()));
        var alias = word();
        var administering = directoryOf(alias);
        var loggingIn = directoryOf(alias);
        String name = word();
        String entered = word();
        String subject = word();

        try (var one = attached(remote, alias, administering); var two = attached(remote, alias, loggingIn)) {
            var administrator = administrator(administering);
            String pseudonym = value(administering.saveUnbound(administrator, attestation(), name, MEMBERSHIPS,
                    List.of()));
            value(two.writer().fetch());
            value(loggingIn.bind(pseudonym, AUTHORITY, subject, entered, MEMBERSHIPS, List.of(), attestation()));
            ObjectId boundTip = mainCommit(remote.repository()).getId();
            TestLoggerFactory.getTestHandler().clearRecords();

            var unchanged = recorded(administering.save(administrator, attestation(),
                    member(pseudonym, name, MEMBERSHIPS)));

            assertAll(
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.REFUSED), unchanged.outcome(),
                            "the unchanged values of a bound entry are refused"),
                    () -> assertEquals(GitPersonDirectory.ENTRY_BOUND_DETAIL, unchanged.detail(), "the detail"),
                    () -> assertEquals(boundTip, mainCommit(remote.repository()).getId(), "nothing pushed"),
                    () -> LogAsserts.assertNoLogMessagePresent(TestLogLevel.INFO, PERSON_SAVED));
            assertNotDisclosed(remote.repository(), name, entered, subject);
        }
    }

    @Test
    @DisplayName("GDR-DIR-7: a save logs PERSON_SAVED, re-saving unchanged values of an unbound entry is an OK no-op that logs none")
    void shouldSaveUnchangedEntryAsNoOp(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), Map.of("README.md", word()));
        var alias = word();
        var persons = directoryOf(alias);
        String name = word();

        try (var ignored = attached(remote, alias, persons)) {
            var administrator = administrator(persons);
            String pseudonym = value(recorded(persons.saveUnbound(administrator, attestation(), name, MEMBERSHIPS,
                    List.of())));
            ObjectId tip = mainCommit(remote.repository()).getId();
            LogAsserts.assertLogMessagePresentContaining(TestLogLevel.INFO, PERSON_SAVED + " Saved by saveUnbound");
            LogAsserts.assertLogMessagePresentContaining(TestLogLevel.INFO, "the entry of " + pseudonym);
            assertNotDisclosed(remote.repository(), name);
            TestLoggerFactory.getTestHandler().clearRecords();

            var unchanged = recorded(persons.save(administrator, attestation(),
                    member(pseudonym, name, MEMBERSHIPS)));

            assertAll(
                    () -> assertEquals(initialled(pseudonym, name, MEMBERSHIPS, firstAndLast(name)), value(unchanged),
                            "the unchanged entry"),
                    () -> assertEquals(tip, mainCommit(remote.repository()).getId(), "no commit"),
                    () -> LogAsserts.assertNoLogMessagePresent(TestLogLevel.INFO, PERSON_SAVED));
            assertNotDisclosed(remote.repository(), name);
        }
    }

    @Test
    @DisplayName("GDR-DIR-7: a pair whose login holds the pseudonym of an unbound entry is refused by the resolution and authors no save")
    void shouldRefuseLoginHoldingUnboundPseudonymAsAuthor(@Remote LocalRemote remote) throws Exception {
        String pseudonym = new Pseudonyms().next();
        ObjectId tip = commitOnMain(remote.repository(), Map.of(path(pseudonym), "name: " + word()
                + "\nmemberships:\n  - team: " + TEAM + "\n    role: " + ROLE + "\nsince: 2026-11-17\n"));
        var alias = word();
        // the source draws the unbound entry's pseudonym for the login of the pair
        var persons = directoryOf(alias, () -> pseudonym);

        try (var ignored = attached(remote, alias, persons)) {
            var pair = Caller.of(AUTHORITY, word());
            var login = persons.login(pair.authority(), pair.subject());
            var resolved = persons.pseudonym(pair.authority(), pair.subject());

            var newEntry = recorded(persons.saveUnbound(pair, attestation(), word(), MEMBERSHIPS, List.of()));
            var change = recorded(persons.save(pair, attestation(), member(pseudonym, word(), MEMBERSHIPS)));

            assertAll(
                    () -> assertEquals(DirectoryOutcome.ENTRY_REQUIRED, login.outcome(), "the login holds it"),
                    () -> assertEquals(StoreOutcome.REFUSED, resolved.outcome(), "the pair resolves to no pseudonym"),
                    () -> assertEquals(GitPersonDirectory.NO_BOUND_ENTRY, resolved.detail(), "the fixed detail"),
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.REFUSED), newEntry.outcome(),
                            "no new entry"),
                    () -> assertEquals(GitPersonDirectory.NO_BOUND_ENTRY, newEntry.detail(), "for that reason"),
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.REFUSED), change.outcome(),
                            "no change"),
                    () -> assertEquals(GitPersonDirectory.NO_BOUND_ENTRY, change.detail(),
                            "the detail of the change"),
                    () -> assertEquals(tip, mainCommit(remote.repository()).getId(), "nothing pushed"));
        }
    }

    @Test
    // the directory itself resolves no pair to an unbound entry, so the person directory of the writer is a double that
    // resolves every pair to the unbound entry's pseudonym and delegates the rest to the directory under test
    @DisplayName("GDR-DIR-7: the pseudonym of an unbound entry authors no directory save before its binding")
    void shouldRefuseUnboundPseudonymAsAuthor(@Remote LocalRemote remote) throws Exception {
        String pseudonym = new Pseudonyms().next();
        ObjectId tip = commitOnMain(remote.repository(), Map.of(path(pseudonym), "name: " + word()
                + "\nmemberships:\n  - team: " + TEAM + "\n    role: " + ROLE + "\nsince: 2026-11-17\n"));
        var alias = word();
        var persons = directoryOf(alias);
        var resolving = new ResolvingTo(persons, pseudonym);
        var opened = openPersons(remote, alias, tree(directory(alias), ResolvingTo.ID), temp, resolving);

        try (opened) {
            value(persons.attach(opened.writer(), opened.repository(), attachedCatalogs(opened)));
            var unboundAuthor = Caller.of(AUTHORITY, word());
            String resolved = value(opened.writer().pseudonym(unboundAuthor));

            var newEntry = recorded(persons.saveUnbound(unboundAuthor, attestation(), word(), MEMBERSHIPS,
                    List.of()));
            var change = recorded(persons.save(unboundAuthor, attestation(),
                    member(pseudonym, word(), MEMBERSHIPS)));

            assertAll(
                    () -> assertEquals(pseudonym, resolved, "the author resolves to the unbound entry's pseudonym"),
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.REFUSED), newEntry.outcome(),
                            "no new entry"),
                    () -> assertEquals(GitPersonDirectory.AUTHOR_NOT_BOUND_DETAIL, newEntry.detail(), "the detail"),
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.REFUSED), change.outcome(),
                            "no change"),
                    () -> assertEquals(GitPersonDirectory.AUTHOR_NOT_BOUND_DETAIL, change.detail(),
                            "the detail of the change"),
                    () -> assertEquals(tip, mainCommit(remote.repository()).getId(), "nothing pushed"));
        }
    }

    /**
     * The person directory of a writer that resolves every pair to one pseudonym and delegates every other call to the
     * directory under test. It stays written by hand: it delegates to a real directory, which an EasyMock mock would
     * have to re-implement as that delegation.
     *
     * @param directory the directory under test
     * @param pseudonym the pseudonym every pair resolves to
     */
    private record ResolvingTo(PersonDirectory directory, String pseudonym) implements PersonDirectory {

        /** The id of the double, the value of {@code directory.persons.provider} that selects it. */
        static final String ID = "resolving-to";

        @Override
        public String id() {
            return ID;
        }

        @Override
        public StoreResult<String> pseudonym(String authority, String subject) {
            return StoreResult.ok(pseudonym);
        }

        @Override
        public StoreResult<PersonEntry> entry(String pseudonym) {
            return directory.entry(pseudonym);
        }

        @Override
        public StoreResult<List<PersonEntry.Member>> find(PersonQuery query) {
            return directory.find(query);
        }

        @Override
        public StoreResult<BinaryContent> image(String pseudonym) {
            return directory.image(pseudonym);
        }
    }
}
