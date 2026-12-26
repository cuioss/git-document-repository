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
import static de.cuioss.git.document.directory.DirectoryFixtures.commitMissingBlobOnMain;
import static de.cuioss.git.document.directory.DirectoryFixtures.commitOnMain;
import static de.cuioss.git.document.directory.DirectoryFixtures.directory;
import static de.cuioss.git.document.directory.DirectoryFixtures.hookedSigning;
import static de.cuioss.git.document.directory.DirectoryFixtures.mainCommit;
import static de.cuioss.git.document.directory.DirectoryFixtures.member;
import static de.cuioss.git.document.directory.DirectoryFixtures.openPersons;
import static de.cuioss.git.document.directory.DirectoryFixtures.tree;
import static de.cuioss.git.document.directory.DirectoryFixtures.value;
import static de.cuioss.git.document.directory.DirectoryFixtures.word;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitResult;
import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.store.BinaryContent;
import de.cuioss.git.document.store.Caller;
import de.cuioss.git.document.store.DraftQuery;
import de.cuioss.git.document.store.Membership;
import de.cuioss.git.document.store.PersonDirectory;
import de.cuioss.git.document.store.PersonEntry;
import de.cuioss.git.document.store.PersonQuery;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * GDR-DIR-3, GDR-STORE-19: one identity for the writes of one first login. The pseudonym a create holds stays the
 * author of its draft and its save whatever a concurrent {@code drop} and {@code login} of the pair hold meanwhile; a
 * save the store ends because the directory answers another pseudonym than the draft was written under is no
 * {@code NOT_FOUND} of a draft looked up under another pseudonym, but the store's identity conflict, and a first login
 * answers the entry that holds the pair then.
 */
@EnableGeneratorController
@DisplayName("One identity for the writes of a first login")
class IdentityScopeTest {

    private static final String AUTHORITY = "https://idp.example";
    private static final Set<Membership> MEMBERSHIPS = Set.of(new Membership("catalogs/team/payments", "catalogs/role/security-champion"));
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 1);

    /** The id of the person directory of the scripted answers. */
    private static final String SCRIPTED_ID = "scripted-identity";

    @TempDir
    Path temp;

    private static String path(String pseudonym) {
        return PersonIndex.PERSONS + pseudonym + ".yaml";
    }

    private static String hash(String subject) {
        return value(SubjectHash.of(AUTHORITY, subject));
    }

    private static GitPersonDirectory directoryOf(String alias) {
        return value(GitPersonDirectory.from(tree(directory(alias), GitPersonDirectory.PROVIDER_ID),
                new Pseudonyms()::next, () -> {
                }, Clock.fixed(TODAY.atStartOfDay().toInstant(ZoneOffset.UTC), ZoneOffset.UTC)));
    }

    @Test
    @DisplayName("GDR-DIR-3: a create keeps the pseudonym it holds when the pair is dropped and logged in again meanwhile")
    void createKeepsItsPseudonymWhenTheHoldIsReplaced(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), Map.of("README.md", word()));
        var alias = word();
        List<String> drawn = new CopyOnWriteArrayList<>();
        var pseudonyms = new Pseudonyms();
        var persons = value(GitPersonDirectory.from(tree(directory(alias), GitPersonDirectory.PROVIDER_ID), () -> {
            String next = pseudonyms.next();
            drawn.add(next);
            return next;
        }, () -> {
        }, Clock.fixed(TODAY.atStartOfDay().toInstant(ZoneOffset.UTC), ZoneOffset.UTC)));
        String subject = word();
        AtomicReference<Runnable> beforeSign = new AtomicReference<>(() -> {
        });
        var opened = openPersons(remote, alias, tree(directory(alias), GitPersonDirectory.PROVIDER_ID), temp,
                persons, hookedSigning(beforeSign));

        try (opened) {
            value(persons.attach(opened.writer(), opened.repository(), catalogs(opened)));
            persons.login(AUTHORITY, subject);
            // the pseudonym the login holds is never answered by pseudonym, so it is read from the source
            String held = drawn.getLast();
            AtomicReference<String> seenByCreate = new AtomicReference<>();
            AtomicReference<String> replacing = new AtomicReference<>();
            AtomicReference<StoreResult<String>> seenByOthers = new AtomicReference<>();
            beforeSign.set(() -> {
                // another thread of the application ends the first login of the pair and starts a new one
                value(persons.drop(AUTHORITY, subject));
                persons.login(AUTHORITY, subject);
                replacing.set(drawn.getLast());
                seenByCreate.set(value(persons.pseudonym(AUTHORITY, subject)));
                seenByOthers.set(CompletableFuture.supplyAsync(() -> persons.pseudonym(AUTHORITY, subject)).join());
            });

            var created = persons.create(AUTHORITY, subject, word(), MEMBERSHIPS, List.of(), attestation());

            assertAll(
                    () -> assertEquals(held, value(created), "the entry is created under the pseudonym of the create"),
                    () -> assertEquals(held, seenByCreate.get(), "the writes of the create resolve that pseudonym"),
                    () -> assertNotEquals(held, replacing.get(), "while the replaced hold names another one"),
                    () -> assertEquals(StoreOutcome.REFUSED, seenByOthers.get().outcome(),
                            "which no other thread is answered"),
                    () -> assertEquals(GitPersonDirectory.NO_BOUND_ENTRY, seenByOthers.get().detail(),
                            "the pair has no entry for it"),
                    () -> assertEquals(held, value(persons.pseudonym(AUTHORITY, subject)), "afterwards it is bound"),
                    () -> assertTrue(
                            DirectoryFixtures.fileOnMain(remote.repository(), path(held)).isPresent(),
                            "the entry file of the held pseudonym is on main"));
            assertEquals(held, mainCommit(remote.repository()).getAuthorIdent().getName(),
                    "the author of the commit is the held pseudonym");
        }
    }

    @Test
    @DisplayName("GDR-DIR-3, GDR-STORE-19: a save of the first login whose pair the directory binds elsewhere between draft and save is the store's identity conflict")
    void bindingBetweenDraftAndSaveIsAnIdentityConflict(@Remote LocalRemote remote) throws Exception {
        var tip = commitOnMain(remote.repository(), Map.of("README.md", word()));
        var alias = word();
        var author = new Pseudonyms().next();
        var other = new Pseudonyms().next();
        var scripted = new Scripted(author, other);
        var opened = openPersons(remote, alias, tree(directory(alias), SCRIPTED_ID), temp, scripted);

        try (opened) {
            var caller = Caller.of(AUTHORITY, word());
            var entry = new Pseudonyms().next();
            // the resolution, the discard of a draft left behind, the draft and the save are the lookups of the save:
            // the fourth finds the pair bound
            scripted.switchAfter(3);

            var result = PersonSave.save(opened.writer(), opened.repository(), caller, entry, attestation(),
                    List.of(new GitTreeEdit.Put(path(entry), word().getBytes(StandardCharsets.UTF_8))), "create",
                    null, current -> new PersonSave.Proceed(List.of()));

            var failed = assertInstanceOf(PersonSave.Failed.class, result, "the save ends");
            assertAll(
                    () -> assertEquals(new StoreResult.PassedOn(GitOutcome.CONFLICT), failed.result().outcome(),
                            "as a conflict, not as a draft looked up under another pseudonym"),
                    () -> assertEquals(Caller.IDENTITY_CHANGED, failed.result().detail(), "naming no pseudonym"),
                    () -> assertEquals(1, value(opened.writer().draftFinder().find(DraftQuery.of(author))).size(),
                            "the draft written under the pseudonym of the operation stays for its expiry"),
                    () -> assertTrue(value(opened.writer().draftFinder().find(DraftQuery.of(other))).isEmpty(),
                            "nothing is written under the pseudonym the directory answers now"),
                    () -> assertEquals(tip, mainCommit(remote.repository()), "nothing is pushed"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-3: a first login whose save ended as an identity conflict answers the entry that holds the pair now")
    void identityConflictAnswersTheHolder(@Remote LocalRemote remote) throws Exception {
        String holder = new Pseudonyms().next();
        String subject = word();
        commitOnMain(remote.repository(), Map.of(path(holder), "subject-hash: " + hash(subject)
                + "\nconfirmed: 2026-11-18\nname: " + word() + "\nmemberships:\n  - team: catalogs/team/payments\n"
                + "    role: catalogs/role/security-champion\nsince: 2026-11-17\n"));
        var alias = word();
        var persons = directoryOf(alias);
        var opened = openPersons(remote, alias, tree(directory(alias), GitPersonDirectory.PROVIDER_ID), temp,
                persons);
        var conflict = StoreResult.<String>passOn(GitResult.of(GitOutcome.CONFLICT, Caller.IDENTITY_CHANGED));

        try (opened) {
            value(persons.attach(opened.writer(), opened.repository(), catalogs(opened)));

            var bound = persons.failedSave(hash(subject), conflict);
            var unbound = persons.failedSave(hash(word()), conflict);

            assertAll(
                    () -> assertEquals(holder, value(bound), "the holder of the subject hash"),
                    () -> assertEquals(new DirectoryResult.PassedOn(new StoreResult.PassedOn(GitOutcome.CONFLICT)),
                            unbound.outcome(), "without a holder the conflict is the result"),
                    () -> assertEquals(Caller.IDENTITY_CHANGED, unbound.detail(), "with its detail"));
        }
    }

    @Test
    // the refresh fails through an unreadable tip of main, as shouldBeStaleAfterFailedRefresh of GitPersonDirectoryTest
    // does; the index the failed read retains still holds the subject hash
    @DisplayName("GDR-DIR-3: an identity conflict of a first login stays the conflict while the directory is stale, as the reads of the directory are")
    void identityConflictStaysTheConflictWhileStale(@Remote LocalRemote remote) throws Exception {
        String holder = new Pseudonyms().next();
        String subject = word();
        commitOnMain(remote.repository(), Map.of(path(holder), "subject-hash: " + hash(subject)
                + "\nconfirmed: 2026-11-18\nname: " + word() + "\nmemberships:\n  - team: catalogs/team/payments\n"
                + "    role: catalogs/role/security-champion\nsince: 2026-11-17\n"));
        var alias = word();
        var persons = directoryOf(alias);
        var opened = openPersons(remote, alias, tree(directory(alias), GitPersonDirectory.PROVIDER_ID), temp,
                persons);
        var conflict = StoreResult.<String>passOn(GitResult.of(GitOutcome.CONFLICT, Caller.IDENTITY_CHANGED));

        try (opened) {
            value(persons.attach(opened.writer(), opened.repository(), catalogs(opened)));
            String bound = value(persons.pseudonym(AUTHORITY, subject));
            commitMissingBlobOnMain(opened.repository(), path(new Pseudonyms().next()));

            var result = persons.failedSave(hash(subject), conflict);
            var pseudonym = persons.pseudonym(AUTHORITY, subject);

            assertAll(
                    () -> assertEquals(holder, bound, "the index holds the subject hash before the read fails"),
                    () -> assertEquals(new DirectoryResult.PassedOn(new StoreResult.PassedOn(GitOutcome.CONFLICT)),
                            result.outcome(), "the conflict is the result, no holder is recovered from a stale index"),
                    () -> assertEquals(Caller.IDENTITY_CHANGED, result.detail(), "with its detail"),
                    () -> assertEquals(StoreOutcome.UNAVAILABLE, pseudonym.outcome(),
                            "the directory answers no pseudonym for the same state"),
                    () -> assertEquals(GitPersonDirectory.STALE, pseudonym.detail(), "because it is stale"));
        }
    }

    @Test
    // the check of every write requires an administrator whose pseudonym names a bound entry, so the first pseudonym
    // the scripted directory answers is that of the administrator's bound entry; the second one names no entry
    @DisplayName("GDR-DIR-7, GDR-STORE-19: an administrative write whose administrator the directory answers differently after the check of the bound author is the store's identity conflict")
    void administrativeWritesStayUnderTheCheckedPseudonym(@Remote LocalRemote remote) throws Exception {
        String bound = new Pseudonyms().next();
        String unbound = new Pseudonyms().next();
        String checked = new Pseudonyms().next();
        String memberships = "\nmemberships:\n  - team: catalogs/team/payments\n    role: catalogs/role/security-champion\n";
        var tip = commitOnMain(remote.repository(), Map.of(
                path(bound), "subject-hash: " + hash(word()) + "\nconfirmed: 2026-11-18\nname: " + word()
                + memberships + "since: 2026-11-17\n",
                path(checked), "subject-hash: " + hash(word()) + "\nconfirmed: 2026-11-18\nname: " + word()
                + memberships + "since: 2026-11-17\n",
                path(unbound), "name: " + word() + memberships + "since: 2026-11-17\n"));
        var alias = word();
        var persons = directoryOf(alias);
        var scripted = new Scripted(checked, new Pseudonyms().next());
        var opened = openPersons(remote, alias, tree(directory(alias), SCRIPTED_ID), temp, scripted);

        try (opened) {
            value(persons.attach(opened.writer(), opened.repository(), catalogs(opened)));
            var administrator = Caller.of(AUTHORITY, word());

            // every write first resolves the administrator for the check, and the save resolves the pair again
            scripted.switchAfter(1);
            var prefilled = persons.saveUnbound(administrator, attestation(), word(), MEMBERSHIPS, List.of());
            scripted.switchAfter(1);
            var changed = persons.save(administrator, attestation(),
                    member(unbound, word(), MEMBERSHIPS));
            scripted.switchAfter(1);
            var confirmed = persons.confirm(bound, administrator, attestation());
            scripted.switchAfter(1);
            var erased = persons.erase(unbound, administrator, attestation());

            var conflict = new DirectoryResult.PassedOn(new StoreResult.PassedOn(GitOutcome.CONFLICT));
            assertAll(
                    () -> assertEquals(conflict, prefilled.outcome(), "saveUnbound"),
                    () -> assertEquals(conflict, changed.outcome(), "save"),
                    () -> assertEquals(conflict, confirmed.outcome(), "confirm"),
                    () -> assertEquals(conflict, erased.outcome(), "erase"),
                    () -> assertEquals(Caller.IDENTITY_CHANGED, prefilled.detail(), "naming no pseudonym"),
                    () -> assertEquals(tip, mainCommit(remote.repository()), "nothing is pushed"));
        }
    }

    /**
     * A person directory that answers one pseudonym and, after a number of lookups, another. It stays written by hand:
     * its answer depends on a count of lookups that the test sets again between the writes of one test, while the
     * writer it is attached to keeps asking; an EasyMock mock would need a reset and a new replay for each change of
     * the count, between calls the writer makes.
     */
    private static final class Scripted implements PersonDirectory {

        private static final String NOT_SUPPORTED = "the scripted directory keeps no entries";

        private final String first;
        private final String second;
        private final AtomicInteger remaining = new AtomicInteger(Integer.MAX_VALUE);

        Scripted(String first, String second) {
            this.first = first;
            this.second = second;
        }

        /** Answers the second pseudonym from the lookup after the given number of lookups on. */
        void switchAfter(int lookups) {
            remaining.set(lookups);
        }

        @Override
        public String id() {
            return SCRIPTED_ID;
        }

        @Override
        public StoreResult<String> pseudonym(String authority, String subject) {
            return StoreResult.ok(remaining.getAndDecrement() > 0 ? first : second);
        }

        @Override
        public StoreResult<PersonEntry> entry(String pseudonym) {
            return StoreResult.of(StoreOutcome.NOT_SUPPORTED, NOT_SUPPORTED);
        }

        @Override
        public StoreResult<List<PersonEntry.Member>> find(PersonQuery query) {
            return StoreResult.of(StoreOutcome.NOT_SUPPORTED, NOT_SUPPORTED);
        }

        @Override
        public StoreResult<BinaryContent> image(String pseudonym) {
            return StoreResult.of(StoreOutcome.NOT_SUPPORTED, NOT_SUPPORTED);
        }
    }
}
