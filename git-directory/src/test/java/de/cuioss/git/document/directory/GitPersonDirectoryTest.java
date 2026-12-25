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
import static de.cuioss.git.document.directory.DirectoryFixtures.deleteMain;
import static de.cuioss.git.document.directory.DirectoryFixtures.directory;
import static de.cuioss.git.document.directory.DirectoryFixtures.holdersOf;
import static de.cuioss.git.document.directory.DirectoryFixtures.open;
import static de.cuioss.git.document.directory.DirectoryFixtures.rewindMain;
import static de.cuioss.git.document.directory.DirectoryFixtures.tree;
import static de.cuioss.git.document.directory.DirectoryFixtures.value;
import static de.cuioss.git.document.directory.DirectoryFixtures.word;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.RemotePolicy;
import de.cuioss.git.document.store.CommitListener;
import de.cuioss.git.document.store.Membership;
import de.cuioss.git.document.store.PersonEntry;
import de.cuioss.git.document.store.PersonQuery;
import de.cuioss.git.document.store.StoreConfiguration;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreProviders;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.testing.InMemory;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.MalformedObjects;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import org.eclipse.jgit.lib.Repository;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * GDR-DIR-2: the person directory {@code git} against a {@code git-testing} local remote, through a real
 * {@code StoreWriter} selected with {@code directory.persons.provider: git}.
 */
@EnableGeneratorController
@EnableTestLogger(rootLevel = TestLogLevel.INFO)
@DisplayName("GitPersonDirectory: GDR-DIR-2")
class GitPersonDirectoryTest {

    private static final String AUTHORITY = "https://idp.example";
    private static final String TEAM = "catalogs/team/payments";
    private static final String ROLE = "catalogs/role/security-champion";
    /** A file name that is no pseudonym and, like a person's name, must reach no log (GDR-NFR-3). */
    private static final String NOT_A_PSEUDONYM_FILE = "jane.doe@example.org";
    /** How long a concurrent read may take before the test fails. */
    private static final long TIMEOUT_SECONDS = 60;

    @TempDir
    Path temp;

    /** The content of a bound entry. */
    static String bound(String subjectHash, String name) {
        return "subject-hash: " + subjectHash + "\nname: " + name + "\nmemberships:\n  - team: " + TEAM
                + "\n    role: " + ROLE + "\nsince: 2026-11-17\nconfirmed: 2026-11-18\n";
    }

    /** The content of an unbound entry. */
    static String unbound(String name) {
        return "name: " + name + "\nmemberships:\n  - team: " + TEAM + "\n    role: " + ROLE + "\nsince: 2026-11-17\n";
    }

    private static String path(String pseudonym) {
        return PersonIndex.PERSONS + pseudonym + ".yaml";
    }

    private static String hash(String subject) {
        return value(SubjectHash.of(AUTHORITY, subject));
    }

    /** The directory built from the section, unattached. */
    private static GitPersonDirectory directoryOf(Map<String, Object> section) {
        return value(GitPersonDirectory.from(tree(section, GitPersonDirectory.PROVIDER_ID)));
    }

    /** The directory built from the section, unattached, adding every pseudonym it draws to the given list. */
    private static GitPersonDirectory directoryOf(Map<String, Object> section, List<String> drawn) {
        var pseudonyms = new Pseudonyms();
        return value(GitPersonDirectory.from(tree(section, GitPersonDirectory.PROVIDER_ID), () -> {
            String next = pseudonyms.next();
            drawn.add(next);
            return next;
        }));
    }

    /** Opens the writer of the alias, with the directory as the selected person directory. */
    private DirectoryFixtures.Opened opened(LocalRemote remote, String alias, Map<String, Object> section,
            GitPersonDirectory persons) {
        return open(remote, alias, tree(section, GitPersonDirectory.PROVIDER_ID), temp, List.of(persons));
    }

    @Test
    @DisplayName("GDR-DIR-2: the entries are read at attach; a bound pair gets the pseudonym of its entry")
    void shouldReadEntriesAtAttach(@Remote LocalRemote remote) throws Exception {
        var pseudonyms = new Pseudonyms();
        String bound = pseudonyms.next();
        String unbound = pseudonyms.next();
        String subject = word();
        Map<String, String> files = new TreeMap<>();
        files.put(path(bound), bound(hash(subject), word()));
        files.put(path(unbound), unbound(word()));
        commitOnMain(remote.repository(), files);
        var alias = word();
        var persons = directoryOf(directory(alias));

        try (var opened = opened(remote, alias, directory(alias), persons)) {
            value(persons.attach(opened.writer(), opened.repository(), catalogs(opened)));

            assertAll(
                    () -> assertEquals(bound, value(persons.pseudonym(AUTHORITY, subject)), "the bound pseudonym"),
                    () -> assertEquals(Set.of(new Membership(TEAM, ROLE)),
                            value(persons.entry(bound)).memberships(), "the bound entry"),
                    () -> assertInstanceOf(PersonEntry.Member.class, value(persons.entry(unbound)),
                            "the unbound entry"),
                    () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.INFO, "GIT_DIRECTORY-2"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-8: a clone that is not the writer's own is MALFORMED and subscribes nothing; the writer's own attaches")
    void shouldRefuseForeignClone(@Remote LocalRemote remote) throws Exception {
        String bound = new Pseudonyms().next();
        String subject = word();
        commitOnMain(remote.repository(), Map.of(path(bound), bound(hash(subject), word())));
        var alias = word();
        var persons = directoryOf(directory(alias));

        try (var opened = opened(remote, alias, directory(alias), persons);
             var foreign = new ThrowingClone(opened.repository())) {
            var refused = persons.attach(opened.writer(), foreign, catalogs(opened));
            var whileRefused = persons.pseudonym(AUTHORITY, subject);
            var attached = persons.attach(opened.writer(), opened.writer().repository(), catalogs(opened));

            assertAll(
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.MALFORMED), refused.outcome(),
                            "a second repository over the same clone is refused"),
                    () -> assertEquals(Catalogs.FOREIGN_CLONE, refused.detail(), "the fixed detail"),
                    () -> assertEquals(StoreOutcome.UNAVAILABLE, whileRefused.outcome(), "nothing is attached"),
                    () -> assertTrue(attached.isOk(), () -> "the writer's own clone attaches: " + attached.detail()),
                    () -> assertEquals(bound, value(persons.pseudonym(AUTHORITY, subject)), "the index is read"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-2: a pair without an entry is REFUSED before and after its login, which holds one new valid pseudonym per pair in memory")
    void shouldHoldNewPseudonymInMemory(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), Map.of("README.md", word()));
        var alias = word();
        List<String> drawn = new CopyOnWriteArrayList<>();
        var persons = directoryOf(directory(alias), drawn);

        try (var opened = opened(remote, alias, directory(alias), persons)) {
            value(persons.attach(opened.writer(), opened.repository(), catalogs(opened)));
            String subject = word();
            String otherSubject = word();

            var beforeLogin = persons.pseudonym(AUTHORITY, subject);
            var firstLogin = persons.login(AUTHORITY, subject);
            var secondLogin = persons.login(AUTHORITY, subject);
            var otherLogin = persons.login(AUTHORITY, otherSubject);
            var afterLogin = persons.pseudonym(AUTHORITY, subject);

            assertAll(
                    () -> assertEquals(StoreOutcome.REFUSED, beforeLogin.outcome(), "no pseudonym before the login"),
                    () -> assertEquals(GitPersonDirectory.NO_BOUND_ENTRY, beforeLogin.detail(), "the fixed detail"),
                    () -> assertEquals(DirectoryOutcome.ENTRY_REQUIRED, firstLogin.outcome(), "the first login"),
                    () -> assertEquals(DirectoryOutcome.ENTRY_REQUIRED, secondLogin.outcome(), "a further login"),
                    () -> assertEquals(DirectoryOutcome.ENTRY_REQUIRED, otherLogin.outcome(), "another pair"),
                    () -> assertEquals(2, drawn.size(), "one pseudonym per pair, a further login draws none"),
                    () -> assertTrue(drawn.stream().allMatch(Pseudonyms::isValid), "valid pseudonyms"),
                    () -> assertNotEquals(drawn.getFirst(), drawn.getLast(), "another pair, another pseudonym"),
                    () -> assertEquals(StoreOutcome.REFUSED, afterLogin.outcome(),
                            "the held pseudonym is never answered"),
                    () -> assertEquals(GitPersonDirectory.NO_BOUND_ENTRY, afterLogin.detail(), "the same detail"),
                    () -> assertEquals(new StoreResult.PassedOn(GitOutcome.NOT_FOUND),
                            persons.entry(drawn.getFirst()).outcome(), "no entry is written"));
        }
    }

    /**
     * Attaches the directory to a writer over a fresh remote and makes it stale: the tip of the clone it reads through
     * the package-private seam {@code refresh()} names a blob the clone does not hold.
     */
    private DirectoryFixtures.Opened staleDirectory(LocalRemote remote, String alias, GitPersonDirectory persons)
            throws IOException {
        commitOnMain(remote.repository(), Map.of("README.md", word()));
        var opened = opened(remote, alias, directory(alias), persons);
        value(persons.attach(opened.writer(), opened.repository(), catalogs(opened)));
        commitMissingBlobOnMain(opened.repository(), path(new Pseudonyms().next()));
        persons.refresh();
        assertEquals(GitPersonDirectory.STALE, persons.pseudonym(AUTHORITY, word()).detail(),
                "the control: the directory is stale");
        return opened;
    }

    @Test
    @DisplayName("GDR-DIR-2: pseudonym of a stale directory is UNAVAILABLE before its pair is checked as malformed")
    void shouldAnswerUnavailableBeforeMalformedPseudonym(@Remote LocalRemote remote) throws Exception {
        var alias = word();
        var persons = directoryOf(directory(alias));

        try (var ignored = staleDirectory(remote, alias, persons)) {
            var resolved = persons.pseudonym(AUTHORITY + "\n", word() + "\uD800");

            assertAll(
                    () -> assertEquals(StoreOutcome.UNAVAILABLE, resolved.outcome(), "the unavailable directory first"),
                    () -> assertEquals(GitPersonDirectory.STALE, resolved.detail(), "the detail"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-3: login of a stale directory is UNAVAILABLE before its pair is checked as malformed")
    void shouldAnswerUnavailableBeforeMalformedLogin(@Remote LocalRemote remote) throws Exception {
        var alias = word();
        var persons = directoryOf(directory(alias));

        try (var ignored = staleDirectory(remote, alias, persons)) {
            var login = persons.login(AUTHORITY + "\n", word() + "\uD800");

            assertAll(
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.UNAVAILABLE), login.outcome(),
                            "the unavailable directory first"),
                    () -> assertEquals(GitPersonDirectory.STALE, login.detail(), "the detail"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-3: bind of a stale directory is UNAVAILABLE before its pair, pseudonym, name and memberships are checked")
    void shouldAnswerUnavailableBeforeMalformedBind(@Remote LocalRemote remote) throws Exception {
        var alias = word();
        var persons = directoryOf(directory(alias));

        try (var ignored = staleDirectory(remote, alias, persons)) {
            var bound = persons.bind(word(), AUTHORITY + "\n", word() + "\uD800", " ", Set.of(), List.of(),
                    attestation());

            assertAll(
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.UNAVAILABLE), bound.outcome(),
                            "the unavailable directory first"),
                    () -> assertEquals(GitPersonDirectory.STALE, bound.detail(), "the detail"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-3: create of a stale directory is UNAVAILABLE before its pair, name and memberships are checked")
    void shouldAnswerUnavailableBeforeMalformedCreate(@Remote LocalRemote remote) throws Exception {
        var alias = word();
        var persons = directoryOf(directory(alias));

        try (var ignored = staleDirectory(remote, alias, persons)) {
            var created = persons.create(AUTHORITY + "\n", word() + "\uD800", " ", Set.of(), List.of(),
                    attestation());

            assertAll(
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.UNAVAILABLE), created.outcome(),
                            "the unavailable directory first"),
                    () -> assertEquals(GitPersonDirectory.STALE, created.detail(), "the detail"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-2: an authority or subject with an unpaired surrogate is MALFORMED, never one pseudonym with its look-alike")
    void shouldRefuseUnpairedSurrogate(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), Map.of("README.md", word()));
        var alias = word();
        var persons = directoryOf(directory(alias));

        try (var opened = opened(remote, alias, directory(alias), persons)) {
            value(persons.attach(opened.writer(), opened.repository(), catalogs(opened)));
            String subject = word();

            var surrogateSubject = persons.pseudonym(AUTHORITY, subject + "\uD800");
            var surrogateAuthority = persons.pseudonym(AUTHORITY + "\uDC00", subject);
            var surrogateLogin = persons.login(AUTHORITY, subject + "\uD800");
            var lookAlike = persons.login(AUTHORITY, subject + "?");

            assertAll(
                    () -> assertEquals(StoreOutcome.MALFORMED, surrogateSubject.outcome(), "the subject"),
                    () -> assertEquals(SubjectHash.SUBJECT_WITH_UNPAIRED_SURROGATE, surrogateSubject.detail(),
                            "the detail of the subject"),
                    () -> assertEquals(StoreOutcome.MALFORMED, surrogateAuthority.outcome(), "the authority"),
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.MALFORMED), surrogateLogin.outcome(),
                            "the login of the subject"),
                    () -> assertEquals(DirectoryOutcome.ENTRY_REQUIRED, lookAlike.outcome(),
                            "the look-alike is a person of its own"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-2: the entries are read again after a fetch that moved main")
    void shouldRefreshAfterFetch(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), Map.of("README.md", word()));
        var alias = word();
        List<String> drawn = new CopyOnWriteArrayList<>();
        var persons = directoryOf(directory(alias), drawn);
        String subject = word();

        try (var opened = opened(remote, alias, directory(alias), persons)) {
            value(persons.attach(opened.writer(), opened.repository(), catalogs(opened)));
            persons.login(AUTHORITY, subject);
            String held = drawn.getLast();
            String bound = new Pseudonyms().next();
            commitOnMain(remote.repository(), Map.of(path(bound), bound(hash(subject), word())));
            var beforeFetch = persons.entry(bound).outcome();

            value(opened.writer().fetch());

            assertAll(
                    () -> assertEquals(new StoreResult.PassedOn(GitOutcome.NOT_FOUND), beforeFetch,
                            "not visible before the fetch"),
                    () -> assertInstanceOf(PersonEntry.Member.class, value(persons.entry(bound)),
                            "visible after the fetch"),
                    () -> assertEquals(bound, value(persons.pseudonym(AUTHORITY, subject)),
                            "the bound entry replaces the pseudonym held in memory"),
                    () -> assertNotEquals(held, bound, "a new pseudonym was held before"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-3: an entry bound while login() runs wins over the pseudonym held meanwhile")
    void shouldPreferEntryBoundDuringLogin(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), Map.of("README.md", word()));
        var alias = word();
        String subject = word();
        String bound = new Pseudonyms().next();
        String created = new Pseudonyms().next();
        // runs inside login(), after the first read of the index and before the held lookup is decided
        AtomicReference<Runnable> bindMeanwhile = new AtomicReference<>(() -> {
        });
        var persons = value(GitPersonDirectory.from(tree(directory(alias), GitPersonDirectory.PROVIDER_ID), () -> {
            bindMeanwhile.getAndSet(() -> {
            }).run();
            return created;
        }));

        try (var opened = opened(remote, alias, directory(alias), persons)) {
            value(persons.attach(opened.writer(), opened.repository(), catalogs(opened)));
            bindMeanwhile.set(() -> {
                try {
                    commitOnMain(remote.repository(), Map.of(path(bound), bound(hash(subject), word())));
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
                value(opened.writer().fetch());
            });

            String answered = value(persons.login(AUTHORITY, subject));
            String again = value(persons.pseudonym(AUTHORITY, subject));
            boolean dropped = value(persons.drop(AUTHORITY, subject));

            assertAll(
                    () -> assertInstanceOf(PersonEntry.Member.class, value(persons.entry(bound)),
                            "the entry was bound during the call"),
                    () -> assertEquals(bound, answered, "the bound entry wins, not the held pseudonym"),
                    () -> assertNotEquals(created, answered, "the pseudonym created meanwhile is not returned"),
                    () -> assertEquals(bound, again, "and stays the answer"),
                    () -> assertFalse(dropped, "the pseudonym held meanwhile is no longer held"));
        }
    }

    @Test
    // the window between the subscription and the first read of attach cannot be reached through the public API, so
    // the test uses the package-private seam from(tree, newPseudonym, afterSubscribe), which changes no public contract
    @DisplayName("GDR-DIR-2: a failed attach leaves no published index, even one a commit of main published meanwhile")
    void shouldLeaveNoIndexAfterFailedAttach(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), Map.of("README.md", word()));
        var alias = word();
        String subject = word();
        String bound = new Pseudonyms().next();
        AtomicReference<Runnable> afterSubscribe = new AtomicReference<>(() -> {
        });
        AtomicReference<StoreResult<PersonEntry>> publishedMeanwhile = new AtomicReference<>();
        var persons = value(GitPersonDirectory.from(tree(directory(alias), GitPersonDirectory.PROVIDER_ID),
                new Pseudonyms()::next, () -> afterSubscribe.getAndSet(() -> {
                }).run()));

        try (var opened = opened(remote, alias, directory(alias), persons)) {
            afterSubscribe.set(() -> {
                try {
                    // a commit of main the subscription reads and publishes before the first read of attach
                    commitOnMain(remote.repository(), Map.of(path(bound), bound(hash(subject), word())));
                    value(opened.writer().fetch());
                    publishedMeanwhile.set(persons.entry(bound));
                    // then a tip of main the first read cannot read
                    commitMissingBlobOnMain(opened.repository(), path(new Pseudonyms().next()));
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            });

            var failed = persons.attach(opened.writer(), opened.repository(), catalogs(opened));
            var pseudonym = persons.pseudonym(AUTHORITY, subject);
            var entry = persons.entry(bound);
            var holders = holdersOf(persons, TEAM, ROLE);

            commitOnMain(opened.repository(), Map.of(path(bound), bound(hash(subject), word())));
            var again = persons.attach(opened.writer(), opened.repository(), catalogs(opened));

            assertAll(
                    () -> assertTrue(publishedMeanwhile.get().isOk(),
                            () -> "the commit of main was published before the first read failed: "
                                    + publishedMeanwhile.get().outcome()),
                    () -> assertFalse(failed.isOk(), "the attach fails with the first read"),
                    () -> assertEquals(StoreOutcome.UNAVAILABLE, pseudonym.outcome(), "pseudonym as unattached"),
                    () -> assertEquals(GitPersonDirectory.NOT_ATTACHED, pseudonym.detail(), "the detail"),
                    () -> assertEquals(StoreOutcome.UNAVAILABLE, entry.outcome(), "entry as unattached"),
                    () -> assertEquals(StoreOutcome.UNAVAILABLE, holders.outcome(), "holders as unattached"),
                    () -> assertTrue(again.isOk(), () -> "a later attach succeeds: " + again.outcome()),
                    () -> assertEquals(bound, value(persons.pseudonym(AUTHORITY, subject)),
                            "and reads the entries again"));
        }
    }

    @Test
    // no data the reader accepts makes the first read throw an unchecked exception, so it is forced through the
    // package-private seam from(tree, newPseudonym, afterSubscribe), which runs inside the rollback of attach before the
    // first read
    @DisplayName("GDR-DIR-2: an unchecked exception of the first read of attach propagates unchanged after the rollback")
    void shouldPropagateUncheckedExceptionOfFirstReadAfterRollBack(@Remote LocalRemote remote) throws Exception {
        String bound = new Pseudonyms().next();
        String subject = word();
        commitOnMain(remote.repository(), Map.of(path(bound), bound(hash(subject), word())));
        var alias = word();
        var planted = new IllegalStateException(word());
        AtomicBoolean fail = new AtomicBoolean(true);
        var persons = value(GitPersonDirectory.from(tree(directory(alias), GitPersonDirectory.PROVIDER_ID),
                new Pseudonyms()::next, () -> {
                    if (fail.getAndSet(false)) {
                        throw planted;
                    }
                }));

        try (var opened = opened(remote, alias, directory(alias), persons)) {
            var writer = opened.writer();
            var repository = opened.repository();
            var catalogs = catalogs(opened);
            var thrown = assertThrows(IllegalStateException.class,
                    () -> persons.attach(writer, repository, catalogs), "the unchecked exception propagates");
            var pseudonym = persons.pseudonym(AUTHORITY, subject);
            var entry = persons.entry(bound);
            var again = persons.attach(opened.writer(), opened.repository(), catalogs(opened));

            assertAll(
                    () -> assertSame(planted, thrown, "the exception is passed on unchanged"),
                    () -> assertEquals(StoreOutcome.UNAVAILABLE, pseudonym.outcome(), "pseudonym as unattached"),
                    () -> assertEquals(StoreOutcome.UNAVAILABLE, entry.outcome(), "entry as unattached"),
                    () -> assertTrue(again.isOk(), () -> "a later attach succeeds: " + again.detail()),
                    () -> assertEquals(bound, value(persons.pseudonym(AUTHORITY, subject)),
                            "and reads the entries"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-2: directory.persons.repository names another repository than directory.repository")
    void shouldReadPersonsRepository(@Remote LocalRemote remote) throws Exception {
        String pseudonym = new Pseudonyms().next();
        commitOnMain(remote.repository(), Map.of(path(pseudonym), unbound(word())));
        var directoryAlias = word();
        var personsAlias = word();
        Map<String, Object> section = directory(directoryAlias);
        section.put("persons", Map.of("repository", personsAlias));
        var persons = directoryOf(section);

        try (var opened = opened(remote, personsAlias, section, persons)) {
            var foreign = persons.attach(opened.writer(), opened.repository(), catalogs(opened));
            assertTrue(foreign.isOk(), () -> "the persons' repository is attached: " + foreign.detail());

            assertInstanceOf(PersonEntry.Member.class, value(persons.entry(pseudonym)), "read from it");
        }
    }

    @Test
    @DisplayName("GDR-DIR-2: directory.persons.repository defaults to directory.repository")
    void shouldDefaultToDirectoryRepository(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), Map.of("README.md", word()));
        var directoryAlias = word();
        var personsAlias = word();
        Map<String, Object> section = directory(directoryAlias);
        var persons = directoryOf(section);

        try (var other = opened(remote, personsAlias, section, persons)) {
            var refused = persons.attach(other.writer(), other.repository(), catalogs(other));

            assertAll(
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.MALFORMED), refused.outcome(),
                            "a writer of another repository"),
                    () -> assertEquals("directory.persons.repository: another repository", refused.detail(),
                            "the key"));
        }
        try (var opened = opened(remote, directoryAlias, section, persons)) {
            value(persons.attach(opened.writer(), opened.repository(), catalogs(opened)));
            var second = persons.attach(opened.writer(), opened.repository(), catalogs(opened));

            assertEquals(new DirectoryResult.PassedOn(StoreOutcome.REFUSED), second.outcome(), "a second attach");
        }
    }

    @Test
    @DisplayName("GDR-DIR-2: a malformed entry is left out and logged; the others are read")
    void shouldLeaveOutMalformedEntry(@Remote LocalRemote remote) throws Exception {
        var pseudonyms = new Pseudonyms();
        String good = pseudonyms.next();
        String noName = pseudonyms.next();
        String halfBound = pseudonyms.next();
        String badDate = pseudonyms.next();
        Map<String, String> files = new TreeMap<>();
        files.put(path(good), unbound(word()));
        files.put(path(noName), "memberships: []\nsince: 2026-11-17\n");
        files.put(path(halfBound), "subject-hash: " + hash(word()) + "\n" + unbound(word()));
        files.put(path(badDate), "name: " + word() + "\nmemberships: []\nsince: yesterday\n");
        files.put(PersonIndex.PERSONS + NOT_A_PSEUDONYM_FILE + ".yaml", unbound(word()));
        commitOnMain(remote.repository(), files);
        var alias = word();
        var persons = directoryOf(directory(alias));

        try (var opened = opened(remote, alias, directory(alias), persons)) {
            value(persons.attach(opened.writer(), opened.repository(), catalogs(opened)));

            assertAll(
                    () -> assertInstanceOf(PersonEntry.Member.class, value(persons.entry(good)), "a good entry"),
                    () -> assertEquals(new StoreResult.PassedOn(GitOutcome.NOT_FOUND), persons.entry(noName).outcome(),
                            "an entry without a name"),
                    () -> assertEquals(new StoreResult.PassedOn(GitOutcome.NOT_FOUND),
                            persons.entry(halfBound).outcome(), "a subject hash without confirmed"),
                    () -> assertEquals(new StoreResult.PassedOn(GitOutcome.NOT_FOUND),
                            persons.entry(badDate).outcome(), "since outside ISO 8601"),
                    () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                            "GIT_DIRECTORY-100: Skipped the entry " + path(noName)),
                    () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                            "GIT_DIRECTORY-100: Skipped the entry " + PersonIndex.UNNAMED_ENTRY),
                    () -> LogAsserts.assertNoLogMessagePresent(TestLogLevel.WARN, NOT_A_PSEUDONYM_FILE));
        }
    }

    @Test
    @DisplayName("GDR-DIR-2: of two entries with one subject hash the first in path order holds it")
    void shouldKeepFirstOfDuplicateSubjectHash(@Remote LocalRemote remote) throws Exception {
        String first = "p-00000000000000000000000001";
        String second = "p-00000000000000000000000002";
        String subject = word();
        commitOnMain(remote.repository(), Map.of(path(first), bound(hash(subject), word()), path(second),
                bound(hash(subject), word())));
        var alias = word();
        var persons = directoryOf(directory(alias));

        try (var opened = opened(remote, alias, directory(alias), persons)) {
            value(persons.attach(opened.writer(), opened.repository(), catalogs(opened)));

            assertAll(
                    () -> assertEquals(first, value(persons.pseudonym(AUTHORITY, subject)), "the first holds it"),
                    () -> assertInstanceOf(PersonEntry.Member.class, value(persons.entry(second)),
                            "the second stays resolvable"),
                    () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN, "GIT_DIRECTORY-103"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-2: before attach every read is UNAVAILABLE, a pseudonym outside the form MALFORMED")
    void shouldBeUnavailableBeforeAttach(@Remote LocalRemote remote) throws Exception {
        var persons = directoryOf(directory(word()));

        assertAll(
                () -> assertEquals(StoreOutcome.UNAVAILABLE, persons.pseudonym(AUTHORITY, word()).outcome(),
                        "pseudonym"),
                () -> assertEquals(StoreOutcome.UNAVAILABLE, persons.entry(new Pseudonyms().next()).outcome(),
                        "entry"),
                () -> assertEquals(StoreOutcome.UNAVAILABLE, holdersOf(persons, TEAM, ROLE).outcome(), "holders"),
                () -> assertEquals(GitPersonDirectory.NOT_ATTACHED, holdersOf(persons, TEAM, ROLE).detail(),
                        "the detail"));

        commitOnMain(remote.repository(), Map.of("README.md", word()));
        var alias = word();
        var attached = directoryOf(directory(alias));
        try (var opened = opened(remote, alias, directory(alias), attached)) {
            value(attached.attach(opened.writer(), opened.repository(), catalogs(opened)));

            var malformed = attached.entry(word());
            // a blank team is refused by Membership itself, so the team that is no text stands for the malformed one
            var noTeam = holdersOf(attached, word() + "\uD83D", ROLE);

            assertAll(
                    () -> assertEquals(StoreOutcome.MALFORMED, malformed.outcome(), "a pseudonym outside the form"),
                    () -> assertEquals(GitPersonDirectory.NOT_A_PSEUDONYM, malformed.detail(), "the detail"),
                    () -> assertEquals(StoreOutcome.MALFORMED, noTeam.outcome(), "a team that is no text"),
                    () -> assertEquals(GitPersonDirectory.MEMBERSHIP_NO_TEXT, noTeam.detail(), "the detail"),
                    () -> assertEquals(StoreOutcome.MALFORMED, attached.find(PersonQuery.text(" ")).outcome(),
                            "a blank text criterion"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-2: StoreProviders.select with directory.persons.provider git selects the instance of from")
    void shouldBeSelectedByStoreProviders() {
        var alias = word();
        Map<String, Object> tree = tree(directory(alias), GitPersonDirectory.PROVIDER_ID);
        var persons = value(GitPersonDirectory.from(tree));
        StoreConfiguration configuration = value(StoreConfiguration.from(tree, RemotePolicy.localOnly()));

        StoreProviders providers = value(StoreProviders.select(configuration, List.of(DirectoryFixtures.signing()),
                List.of(), List.of(DirectoryFixtures.emptyDirectory(), persons)));

        assertSame(persons, providers.persons(), "the configured instance");
    }

    @Test
    @DisplayName("GDR-DIR-2: a rewind of main delivers no refresh and leaves the published index until the next commit")
    void shouldKeepIndexAfterRewindOfMain(@Remote LocalRemote remote) throws Exception {
        var first = commitOnMain(remote.repository(), Map.of("README.md", word()));
        var alias = word();
        var persons = directoryOf(directory(alias));
        var pseudonyms = new Pseudonyms();
        String rewound = pseudonyms.next();
        String next = pseudonyms.next();

        try (var opened = opened(remote, alias, directory(alias), persons)) {
            value(persons.attach(opened.writer(), opened.repository(), catalogs(opened)));
            commitOnMain(remote.repository(), Map.of(path(rewound), unbound(word())));
            value(opened.writer().fetch());
            var published = persons.index();

            rewindMain(remote.repository(), first);
            value(opened.writer().fetch());
            var afterRewind = persons.index();
            var rewoundAfterRewind = persons.entry(rewound);
            commitOnMain(remote.repository(), Map.of(path(next), unbound(word())));
            value(opened.writer().fetch());

            assertAll(
                    () -> assertSame(published, afterRewind, "the rewind publishes nothing"),
                    () -> assertInstanceOf(PersonEntry.Member.class, value(rewoundAfterRewind),
                            "the rewound commit is still served"),
                    () -> assertInstanceOf(PersonEntry.Member.class, value(persons.entry(next)),
                            "the next commit refreshes"),
                    () -> assertEquals(new StoreResult.PassedOn(GitOutcome.NOT_FOUND),
                            persons.entry(rewound).outcome(), "and replaces the rewound state"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-2: a deletion of main delivers no refresh and leaves the published index until the next commit")
    void shouldKeepIndexAfterDeletionOfMain(@Remote LocalRemote remote) throws Exception {
        var pseudonyms = new Pseudonyms();
        String kept = pseudonyms.next();
        String next = pseudonyms.next();
        commitOnMain(remote.repository(), Map.of(path(kept), unbound(word())));
        var alias = word();
        var persons = directoryOf(directory(alias));

        try (var opened = opened(remote, alias, directory(alias), persons)) {
            value(persons.attach(opened.writer(), opened.repository(), catalogs(opened)));
            var published = persons.index();

            deleteMain(remote.repository());
            value(opened.writer().fetch());
            var afterDeletion = persons.index();
            var keptAfterDeletion = persons.entry(kept);
            commitOnMain(remote.repository(), Map.of(path(next), unbound(word())));
            value(opened.writer().fetch());

            assertAll(
                    () -> assertSame(published, afterDeletion, "the deletion publishes nothing"),
                    () -> assertInstanceOf(PersonEntry.Member.class, value(keptAfterDeletion),
                            "the deleted tip is still served"),
                    () -> assertInstanceOf(PersonEntry.Member.class, value(persons.entry(next)),
                            "the next commit refreshes"));
        }
    }

    @Test
    // a late delivery of the earlier commit is simulated through the package-private seam refresh()
    @DisplayName("GDR-DIR-2: of two refreshes the later commit wins, and a late refresh never brings back the earlier one")
    void shouldKeepLaterCommitOfTwoRefreshes(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), Map.of("README.md", word()));
        var alias = word();
        var persons = directoryOf(directory(alias));
        var pseudonyms = new Pseudonyms();
        String earlier = pseudonyms.next();
        String later = pseudonyms.next();

        try (var opened = opened(remote, alias, directory(alias), persons)) {
            value(persons.attach(opened.writer(), opened.repository(), catalogs(opened)));
            commitOnMain(remote.repository(), Map.of(path(earlier), unbound(word())));
            value(opened.writer().fetch());
            var laterId = commitOnMain(remote.repository(), Map.of(path(later), unbound(word())));
            value(opened.writer().fetch());
            var published = persons.index();

            persons.refresh();

            assertAll(
                    () -> assertEquals(laterId.name(), Objects.requireNonNull(published).commitId(),
                            "the later commit is published"),
                    () -> assertSame(published, persons.index(), "a late refresh publishes nothing"),
                    () -> assertInstanceOf(PersonEntry.Member.class, value(persons.entry(later)),
                            "the later commit is served"),
                    () -> assertEquals(new StoreResult.PassedOn(GitOutcome.NOT_FOUND),
                            persons.entry(earlier).outcome(), "the earlier one never again"));
        }
    }

    @Test
    // a tip of the clone that no fetch delivers is read through the package-private seam refresh()
    @DisplayName("GDR-DIR-2: after a failed refresh every read is UNAVAILABLE and stale until a commit reads again")
    void shouldBeStaleAfterFailedRefresh(@Remote LocalRemote remote) throws Exception {
        String bound = new Pseudonyms().next();
        String subject = word();
        Map<String, String> files = Map.of(path(bound), bound(hash(subject), word()));
        commitOnMain(remote.repository(), files);
        var alias = word();
        var persons = directoryOf(directory(alias));

        try (var opened = opened(remote, alias, directory(alias), persons)) {
            value(persons.attach(opened.writer(), opened.repository(), catalogs(opened)));
            commitMissingBlobOnMain(opened.repository(), path(new Pseudonyms().next()));

            persons.refresh();
            var pseudonym = persons.pseudonym(AUTHORITY, subject);
            var entry = persons.entry(bound);
            var holders = holdersOf(persons, TEAM, ROLE);
            commitOnMain(opened.repository(), files);
            persons.refresh();

            assertAll(
                    () -> assertEquals(StoreOutcome.UNAVAILABLE, pseudonym.outcome(), "pseudonym while stale"),
                    () -> assertEquals(GitPersonDirectory.STALE, pseudonym.detail(), "the fixed detail"),
                    () -> assertEquals(StoreOutcome.UNAVAILABLE, entry.outcome(),
                            "no entry of the previous index is served"),
                    () -> assertEquals(GitPersonDirectory.STALE, entry.detail(), "the detail of entry"),
                    () -> assertEquals(StoreOutcome.UNAVAILABLE, holders.outcome(), "holders while stale"),
                    () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                            "GIT_DIRECTORY-102: Could not read in repository " + alias
                                    + " the person directory, marking the directory stale"),
                    () -> assertEquals(bound, value(persons.pseudonym(AUTHORITY, subject)),
                            "the next read clears the mark"));
        }
    }

    @Test
    // no data the reader accepts makes a read throw an unchecked exception, so it is planted inside the read itself,
    // into the reference read of the clone the provider is attached to; the exception is not caught, so it is no
    // failed result and is not logged (shouldBeStaleAfterFailedRefresh is the control of a failed result), but the
    // directory fails closed; the refresh is called through the package-private seam refresh()
    @DisplayName("GDR-DIR-2: an unchecked exception of a refresh propagates unchanged and leaves the reads UNAVAILABLE")
    void shouldPropagateUncheckedExceptionOfRefresh(@Remote LocalRemote remote) throws Exception {
        String bound = new Pseudonyms().next();
        String subject = word();
        Map<String, String> files = Map.of(path(bound), bound(hash(subject), word()));
        commitOnMain(remote.repository(), files);
        var alias = word();
        var planted = new IllegalStateException(word());
        var persons = value(GitPersonDirectory.from(tree(directory(alias), GitPersonDirectory.PROVIDER_ID)));

        try (var opened = opened(remote, alias, directory(alias), persons);
             var clone = new ThrowingClone(opened.repository())) {
            var writer = opened.writer();
            value(persons.attach(writer, clone, catalogs(opened),
                    listener -> writer.subscribe(MainTip.MAIN, listener)));
            clone.plant(planted);

            var thrown = assertThrows(IllegalStateException.class, persons::refresh,
                    "the unchecked exception propagates");
            clone.heal();
            var pseudonym = persons.pseudonym(AUTHORITY, subject);
            var entry = persons.entry(bound);
            commitOnMain(opened.repository(), files);
            persons.refresh();

            assertAll(
                    () -> assertSame(planted, thrown, "the exception is passed on unchanged"),
                    () -> assertEquals(StoreOutcome.UNAVAILABLE, pseudonym.outcome(),
                            "the previous index is not served as current"),
                    () -> assertEquals(GitPersonDirectory.STALE, pseudonym.detail(), "the fixed detail"),
                    () -> assertEquals(StoreOutcome.UNAVAILABLE, entry.outcome(), "no entry is served"),
                    () -> LogAsserts.assertNoLogMessagePresent(TestLogLevel.WARN, "GIT_DIRECTORY-102"),
                    () -> assertEquals(bound, value(persons.pseudonym(AUTHORITY, subject)),
                            "the next successful read of a new commit clears the mark"));
        }
    }

    @Test
    // the store delivers a commit of main queued while a subscription starts before subscribe returns, closing the
    // subscription when the listener throws; no test of this module can queue a commit in that window, so the
    // package-private seam attach(writer, clone, subscribe) subscribes and then delivers two commits as the store does,
    // the first read publishing an index and the second throwing inside the read of the clone
    @DisplayName("GDR-DIR-2: an attach whose subscription throws leaves no reservation and no index, and may be repeated")
    void shouldReleaseAttachWhoseSubscriptionThrows(@Remote LocalRemote remote) throws Exception {
        String bound = new Pseudonyms().next();
        String subject = word();
        commitOnMain(remote.repository(), Map.of(path(bound), bound(hash(subject), word())));
        var alias = word();
        var planted = new IllegalStateException(word());
        var persons = value(GitPersonDirectory.from(tree(directory(alias), GitPersonDirectory.PROVIDER_ID)));
        AtomicReference<@Nullable StoreResult<String>> publishedMeanwhile = new AtomicReference<>();

        try (var opened = opened(remote, alias, directory(alias), persons);
             var clone = new ThrowingClone(opened.repository())) {
            var writer = opened.writer();
            var tip = Objects.requireNonNull(opened.repository().resolve(MainTip.MAIN)).name();
            Function<CommitListener, CommitListener.Subscription> deliveringQueuedCommits = listener -> {
                var subscription = writer.subscribe(MainTip.MAIN, listener);
                boolean delivered = false;
                try {
                    listener.committed(MainTip.MAIN, tip);
                    publishedMeanwhile.set(persons.pseudonym(AUTHORITY, subject));
                    clone.plant(planted);
                    listener.committed(MainTip.MAIN, tip);
                    delivered = true;
                } finally {
                    if (!delivered) {
                        subscription.close();
                    }
                }
                return subscription;
            };

            var catalogs = catalogs(opened);
            var thrown = assertThrows(IllegalStateException.class,
                    () -> persons.attach(writer, clone, catalogs, deliveringQueuedCommits),
                    "the unchecked exception propagates");
            clone.heal();
            var pseudonym = persons.pseudonym(AUTHORITY, subject);
            var again = persons.attach(writer, clone, catalogs, listener -> writer.subscribe(MainTip.MAIN, listener));

            assertAll(
                    () -> assertEquals(bound, value(Objects.requireNonNull(publishedMeanwhile.get())),
                            "the first delivered commit published an index"),
                    () -> assertSame(planted, thrown, "the exception is passed on unchanged"),
                    () -> assertEquals(StoreOutcome.UNAVAILABLE, pseudonym.outcome(), "pseudonym as unattached"),
                    () -> assertEquals(GitPersonDirectory.NOT_ATTACHED, pseudonym.detail(),
                            "no index stays published"),
                    () -> assertTrue(again.isOk(), () -> "a later attach succeeds: " + again.detail()),
                    () -> assertEquals(bound, value(persons.pseudonym(AUTHORITY, subject)), "and reads the entries"));
        }
    }

    @Test
    // the window between a failed read and its stale mark is reached through the package-private seam
    // from(tree, newPseudonym, afterSubscribe, clock, afterFailedRead); the newer read runs on another thread, as the
    // read after a save does beside the read of a delivered commit; a latch counted down just before that thread calls
    // refresh() establishes that it reached the read, and its thread state shows that it waits for the monitor the
    // pending failed read holds
    @DisplayName("GDR-DIR-2: a failed read never leaves stale a newer index another read published while it was pending")
    void shouldNotLeaveNewerIndexStale(@Remote LocalRemote remote) throws Exception {
        String bound = new Pseudonyms().next();
        String subject = word();
        Map<String, String> files = Map.of(path(bound), bound(hash(subject), word()));
        commitOnMain(remote.repository(), files);
        var alias = word();
        AtomicReference<Runnable> afterFailedRead = new AtomicReference<>(() -> {
        });
        var persons = value(GitPersonDirectory.from(tree(directory(alias), GitPersonDirectory.PROVIDER_ID),
                new Pseudonyms()::next, () -> {
                }, Clock.systemUTC(), () -> afterFailedRead.getAndSet(() -> {
                }).run()));
        AtomicReference<Thread> reading = new AtomicReference<>();
        ExecutorService executor = Executors.newSingleThreadExecutor(task -> {
            var thread = new Thread(task);
            reading.set(thread);
            return thread;
        });

        try (var opened = opened(remote, alias, directory(alias), persons)) {
            value(persons.attach(opened.writer(), opened.repository(), catalogs(opened)));
            commitMissingBlobOnMain(opened.repository(), path(new Pseudonyms().next()));
            AtomicReference<Future<?>> newer = new AtomicReference<>();
            AtomicBoolean blockedWhileFailedReadPending = new AtomicBoolean();
            afterFailedRead.set(() -> {
                // a newer commit of main whose read succeeds, read on another thread while the failed read is pending
                var atRefresh = new CountDownLatch(1);
                newer.set(executor.submit(() -> {
                    commitOnMain(opened.repository(), files);
                    atRefresh.countDown();
                    persons.refresh();
                    return null;
                }));
                blockedWhileFailedReadPending.set(awaitBlocked(atRefresh, reading, newer.get()));
            });

            persons.refresh();
            newer.get().get(TIMEOUT_SECONDS, TimeUnit.SECONDS);

            assertAll(
                    () -> assertTrue(blockedWhileFailedReadPending.get(),
                            "the newer read waits while the failed read and its stale mark hold the monitor"),
                    () -> assertEquals(bound, value(persons.pseudonym(AUTHORITY, subject)),
                            "the newer read is served, the directory is not stale"),
                    () -> assertInstanceOf(PersonEntry.Member.class, value(persons.entry(bound)), "the entry"));
        } finally {
            executor.shutdownNow();
        }
    }

    /**
     * Waits until a thread reached a read and then until it is blocked, giving up when its task ended first.
     *
     * @return whether the thread was blocked while its task had not ended
     */
    private static boolean awaitBlocked(CountDownLatch reached, AtomicReference<Thread> thread, Future<?> task) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(TIMEOUT_SECONDS);
        try {
            assertTrue(reached.await(TIMEOUT_SECONDS, TimeUnit.SECONDS), "the thread reaches the read");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
        while (!task.isDone() && System.nanoTime() < deadline) {
            if (thread.get().getState() == Thread.State.BLOCKED) {
                return !task.isDone();
            }
            Thread.onSpinWait();
        }
        return false;
    }

    @Test
    @DisplayName("GDR-DIR-3: a login beyond the ceiling of the pseudonyms held in memory is REFUSED, drop frees one")
    void shouldBoundPseudonymsHeldInMemory(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), Map.of("README.md", word()));
        var alias = word();
        var persons = directoryOf(directory(alias));

        try (var opened = opened(remote, alias, directory(alias), persons)) {
            value(persons.attach(opened.writer(), opened.repository(), catalogs(opened)));
            String first = "subject-0";
            for (int index = 0; index < GitPersonDirectory.MAX_HELD_IN_MEMORY; index++) {
                assertEquals(DirectoryOutcome.ENTRY_REQUIRED, persons.login(AUTHORITY, "subject-" + index).outcome(),
                        "a login below the ceiling holds a pseudonym");
            }
            String beyondSubject = word();

            var beyond = persons.login(AUTHORITY, beyondSubject);
            var beyondPseudonym = persons.pseudonym(AUTHORITY, beyondSubject);
            var heldAgain = persons.login(AUTHORITY, first);
            var dropped = persons.drop(AUTHORITY, first);
            var afterDrop = persons.login(AUTHORITY, word());
            var droppedAgain = persons.drop(AUTHORITY, first);

            assertAll(
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.REFUSED), beyond.outcome(),
                            "one more is refused"),
                    () -> assertEquals(GitPersonDirectory.TOO_MANY_HELD, beyond.detail(), "the detail"),
                    () -> assertEquals(GitPersonDirectory.NO_BOUND_ENTRY, beyondPseudonym.detail(),
                            "the pair has no entry"),
                    () -> assertEquals(DirectoryOutcome.ENTRY_REQUIRED, heldAgain.outcome(),
                            "a login whose pseudonym is held already still succeeds"),
                    () -> assertTrue(value(dropped), "drop releases the held pseudonym"),
                    () -> assertEquals(DirectoryOutcome.ENTRY_REQUIRED, afterDrop.outcome(),
                            () -> "a new one is held after the drop: " + afterDrop.detail()),
                    () -> assertFalse(value(droppedAgain), "nothing is held for the pair any more"));
        }
    }

    @Test
    // the call of the pair runs on another thread and reaches the ceiling check while the test thread fills the last
    // slot inside the source of new pseudonyms, the package-private seam from(tree, newPseudonym); that source binds the
    // pair before the slot is taken, so the call sees the ceiling reached and the pair bound only after its first read
    @DisplayName("GDR-DIR-3: at the ceiling a pair bound while login() runs gets its pseudonym, an unbound pair stays REFUSED")
    void shouldAnswerPairBoundWhileCeilingReached(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), Map.of("README.md", word()));
        var alias = word();
        String subject = word();
        String bound = new Pseudonyms().next();
        var pseudonyms = new Pseudonyms();
        AtomicReference<Runnable> fillingLastSlot = new AtomicReference<>(() -> {
        });
        var persons = value(GitPersonDirectory.from(tree(directory(alias), GitPersonDirectory.PROVIDER_ID), () -> {
            fillingLastSlot.getAndSet(() -> {
            }).run();
            return pseudonyms.next();
        }));
        AtomicReference<Thread> asking = new AtomicReference<>();
        ExecutorService executor = Executors.newSingleThreadExecutor(task -> {
            var thread = new Thread(task);
            asking.set(thread);
            return thread;
        });

        try (var opened = opened(remote, alias, directory(alias), persons)) {
            value(persons.attach(opened.writer(), opened.repository(), catalogs(opened)));
            for (int index = 0; index < GitPersonDirectory.MAX_HELD_IN_MEMORY - 1; index++) {
                assertEquals(DirectoryOutcome.ENTRY_REQUIRED, persons.login(AUTHORITY, "subject-" + index).outcome(),
                        "a login below the ceiling holds a pseudonym");
            }
            AtomicReference<Future<DirectoryResult<String>>> asked = new AtomicReference<>();
            fillingLastSlot.set(() -> {
                asked.set(executor.submit(() -> persons.login(AUTHORITY, subject)));
                awaitBlockedOnHeldPseudonyms(asking, asked.get());
                try {
                    commitOnMain(remote.repository(), Map.of(path(bound), bound(hash(subject), word())));
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
                value(opened.writer().fetch());
            });

            var last = persons.login(AUTHORITY, "subject-last");
            var answered = asked.get().get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            var unboundPair = persons.login(AUTHORITY, word());

            assertAll(
                    () -> assertEquals(DirectoryOutcome.ENTRY_REQUIRED, last.outcome(), "the last slot is taken"),
                    () -> assertEquals(bound, value(answered), "the bound pair is answered with its pseudonym"),
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.REFUSED), unboundPair.outcome(),
                            "an unbound pair is refused"),
                    () -> assertEquals(GitPersonDirectory.TOO_MANY_HELD, unboundPair.detail(), "the detail"));
        } finally {
            executor.shutdownNow();
        }
    }

    /**
     * Waits until the thread of the call is blocked, past its first read of the index. The only monitor the calling
     * thread holds while it waits here is that of the pseudonyms held in memory, taken by the source of new pseudonyms,
     * so the call can block on nothing else.
     */
    private static void awaitBlockedOnHeldPseudonyms(AtomicReference<Thread> thread, Future<?> call) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(TIMEOUT_SECONDS);
        while (thread.get() == null || thread.get().getState() != Thread.State.BLOCKED) {
            assertFalse(call.isDone(), "the call waits for the slot");
            assertTrue(System.nanoTime() < deadline, "the call reaches the ceiling check in time");
            Thread.onSpinWait();
        }
    }

    @Test
    @DisplayName("GDR-DIR-2: closing the subscription detaches the provider, and a new attach succeeds")
    void shouldAttachAgainAfterClose(@Remote LocalRemote remote) throws Exception {
        String bound = new Pseudonyms().next();
        commitOnMain(remote.repository(), Map.of(path(bound), unbound(word())));
        var alias = word();
        var persons = directoryOf(directory(alias));

        try (var opened = opened(remote, alias, directory(alias), persons)) {
            var subscription = value(persons.attach(opened.writer(), opened.repository(), catalogs(opened)));

            subscription.close();
            var detached = persons.entry(bound);
            var again = persons.attach(opened.writer(), opened.repository(), catalogs(opened));
            subscription.close();

            assertAll(
                    () -> assertEquals(StoreOutcome.UNAVAILABLE, detached.outcome(), "unattached after the close"),
                    () -> assertEquals(GitPersonDirectory.NOT_ATTACHED, detached.detail(), "the detail"),
                    () -> assertTrue(again.isOk(), () -> "a new attach succeeds: " + again.detail()),
                    () -> assertInstanceOf(PersonEntry.Member.class, value(persons.entry(bound)),
                            "closing the old subscription again leaves the new attachment"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-2: a tip with more entry files than the ceiling is a failed read")
    void shouldFailReadAboveEntryFileCeiling(@Remote LocalRemote remote) throws Exception {
        Map<String, String> files = new TreeMap<>();
        String content = unbound(word());
        for (int index = 0; index <= PersonIndex.MAX_ENTRY_FILES; index++) {
            files.put(PersonIndex.PERSONS + "entry-" + index + ".yaml", content);
        }
        commitOnMain(remote.repository(), files);
        var alias = word();
        var persons = directoryOf(directory(alias));

        try (var opened = opened(remote, alias, directory(alias), persons)) {
            var failed = persons.attach(opened.writer(), opened.repository(), catalogs(opened));

            assertAll(
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.MALFORMED), failed.outcome(),
                            "the read fails"),
                    () -> assertEquals(PersonIndex.TOO_MANY_ENTRIES, failed.detail(), "the detail"),
                    () -> assertEquals(StoreOutcome.UNAVAILABLE, holdersOf(persons, TEAM, ROLE).outcome(),
                            "nothing is published"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-2: a commit that leaves an entry file unchanged reuses its parsed entry")
    void shouldReuseUnchangedEntries(@Remote LocalRemote remote) throws Exception {
        var pseudonyms = new Pseudonyms();
        String kept = pseudonyms.next();
        String added = pseudonyms.next();
        Map<String, String> files = new TreeMap<>();
        files.put(path(kept), unbound(word()));
        commitOnMain(remote.repository(), files);
        var alias = word();
        var persons = directoryOf(directory(alias));

        try (var opened = opened(remote, alias, directory(alias), persons)) {
            value(persons.attach(opened.writer(), opened.repository(), catalogs(opened)));
            var before = value(persons.entry(kept));
            files.put(path(added), unbound(word()));
            commitOnMain(remote.repository(), files);

            value(opened.writer().fetch());

            assertAll(
                    () -> assertInstanceOf(PersonEntry.Member.class, value(persons.entry(added)), "the new entry"),
                    () -> assertSame(before, value(persons.entry(kept)), "the unchanged entry is reused"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-2: a tip whose history JGit cannot parse lacks the saved commit, so the directory stays stale")
    void shouldTreatAnUnparsableHistoryAsLackingTheCommit(@InMemory Repository repository) throws Exception {
        var empty = MalformedObjects.emptyTree(repository);
        var saved = MalformedObjects.commit(repository, empty, word());
        var afterHeader = MalformedObjects.commit(repository, empty, word(),
                MalformedObjects.endsAfterTreeLineCommit(repository, empty));
        var afterInvalidId = MalformedObjects.commit(repository, empty, word(),
                MalformedObjects.invalidTreeIdCommit(repository));
        var parentIsItsTree = MalformedObjects.parentIsItsTreeCommit(repository, empty);

        assertAll(
                () -> assertFalse(GitPersonDirectory.contains(repository, afterHeader.name(), saved.name()),
                        "a parent that ends after its tree line"),
                () -> assertFalse(GitPersonDirectory.contains(repository, afterInvalidId.name(), saved.name()),
                        "a parent whose tree line is no object id"),
                () -> assertFalse(GitPersonDirectory.contains(repository, parentIsItsTree.name(), saved.name()),
                        "a tip whose parent line names its own tree"),
                () -> assertFalse(GitPersonDirectory.contains(repository, saved.name(), afterHeader.name()),
                        "the saved commit descends from none of them"),
                () -> assertTrue(GitPersonDirectory.contains(repository, saved.name(), saved.name()),
                        "the commit itself"));
    }
}
