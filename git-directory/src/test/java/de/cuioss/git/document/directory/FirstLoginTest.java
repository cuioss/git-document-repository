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
import static de.cuioss.git.document.directory.DirectoryFixtures.catalogs;
import static de.cuioss.git.document.directory.DirectoryFixtures.commitOnMain;
import static de.cuioss.git.document.directory.DirectoryFixtures.directory;
import static de.cuioss.git.document.directory.DirectoryFixtures.fileOnMain;
import static de.cuioss.git.document.directory.DirectoryFixtures.hookedSigning;
import static de.cuioss.git.document.directory.DirectoryFixtures.mainCommit;
import static de.cuioss.git.document.directory.DirectoryFixtures.member;
import static de.cuioss.git.document.directory.DirectoryFixtures.openPersons;
import static de.cuioss.git.document.directory.DirectoryFixtures.tree;
import static de.cuioss.git.document.directory.DirectoryFixtures.unboundHolding;
import static de.cuioss.git.document.directory.DirectoryFixtures.value;
import static de.cuioss.git.document.directory.DirectoryFixtures.word;
import static de.cuioss.git.document.directory.DirectoryFixtures.wordStartingOtherThan;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.LogRecord;


import de.cuioss.git.document.core.GitOutcome;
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
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.TestLoggerFactory;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.treewalk.TreeWalk;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * GDR-DIR-3: the first login of a user against the person directory {@code git}, through a real {@code StoreWriter} of
 * the persons' repository over a {@code git-testing} local remote: the login of a pair with a bound entry, the report
 * that an entry is required, the creation of a new bound entry and the binding of an unbound one, the refusal of an
 * entry that cannot be bound, the author and the {@code Actor} of every commit, concurrent first logins and binds of two
 * instances over two clones of one remote, and an interrupted first login. No detail, log or commit names the name,
 * the subject or the subject hash (GDR-NFR-3).
 */
@EnableGeneratorController
@EnableTestLogger(rootLevel = TestLogLevel.TRACE)
@DisplayName("First login: GDR-DIR-3")
class FirstLoginTest {

    private static final String AUTHORITY = "https://idp.example";
    private static final String TEAM = "catalogs/team/payments";
    private static final String ROLE = "catalogs/role/security-champion";
    private static final Set<Membership> MEMBERSHIPS = Set.of(new Membership(TEAM, ROLE));
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 1);
    private static final String SINCE = "2026-11-17";
    /** The identifier of {@code PERSON_SAVED}, the start of its log message. */
    private static final String PERSON_SAVED = GitDirectoryLogMessages.PREFIX + "-3:";
    /** How long a concurrent operation may take before the test fails. */
    private static final long TIMEOUT_SECONDS = 60;

    @TempDir
    Path temp;

    /** Every detail the code produced. */
    private final List<String> details = new ArrayList<>();

    /** The source of the pseudonyms the directories of a test draw. */
    private final Pseudonyms pseudonymSource = new Pseudonyms();

    /** Every pseudonym the directories of a test drew, in the order they drew them. */
    private final List<String> drawn = new CopyOnWriteArrayList<>();

    /** Draws a new pseudonym and records it, the source of the directories of a test. */
    private String draw() {
        String next = pseudonymSource.next();
        drawn.add(next);
        return next;
    }

    /**
     * Starts the first login of a pair without an entry and returns the pseudonym the login holds for it: the one the
     * directory drew last, since {@link GitPersonDirectory#pseudonym} never answers a held pseudonym.
     */
    private String heldAfterLogin(GitPersonDirectory persons, String subject) {
        int before = drawn.size();
        var login = recorded(persons.login(AUTHORITY, subject));
        assertEquals(DirectoryOutcome.ENTRY_REQUIRED, login.outcome(), () -> "an entry is required: " + login.detail());
        assertEquals(before + 1, drawn.size(), "the first login of the pair draws one pseudonym");
        return drawn.getLast();
    }

    private static String path(String pseudonym) {
        return PersonIndex.PERSONS + pseudonym + ".yaml";
    }

    private static String hash(String subject) {
        return value(SubjectHash.of(AUTHORITY, subject));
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

    /** The content of an unbound entry holding the membership of the test. */
    private static String unbound(String name) {
        return "name: " + name + "\nmemberships:\n  - team: " + TEAM + "\n    role: " + ROLE + "\nsince: " + SINCE
                + "\n";
    }

    /** The content of a bound entry holding the membership of the test. */
    private static String bound(String subjectHash, String name) {
        return "subject-hash: " + subjectHash + "\nconfirmed: 2026-11-18\n" + unbound(name);
    }

    /**
     * The directory of the persons' repository of the alias, unattached, today being {@link #TODAY}, drawing its
     * pseudonyms through {@link #draw()}.
     */
    private GitPersonDirectory directoryOf(String alias) {
        return value(GitPersonDirectory.from(tree(directory(alias), GitPersonDirectory.PROVIDER_ID),
                this::draw, () -> {
                }, Clock.fixed(TODAY.atStartOfDay().toInstant(ZoneOffset.UTC), ZoneOffset.UTC)));
    }

    /** Opens a clone of the persons' repository and attaches the directory to it. */
    private DirectoryFixtures.Opened attached(LocalRemote remote, String alias, GitPersonDirectory persons) {
        var opened = openPersons(remote, alias, tree(directory(alias), GitPersonDirectory.PROVIDER_ID), temp,
                persons);
        value(persons.attach(opened.writer(), opened.repository(), catalogs(opened)));
        return opened;
    }

    /** Records the detail of a result for the check of GDR-NFR-3 and returns the result. */
    private <V> DirectoryResult<V> recorded(DirectoryResult<V> result) {
        details.add(String.valueOf(result.detail()));
        return result;
    }

    /** The paths of the entry files on the tip of {@code main} of a repository. */
    private static List<String> entryFiles(Repository repository) throws IOException {
        List<String> paths = new ArrayList<>();
        try (var walk = new TreeWalk(repository)) {
            walk.addTree(mainCommit(repository).getTree());
            walk.setRecursive(true);
            while (walk.next()) {
                if (PersonIndex.isEntryFile(walk.getPathString())) {
                    paths.add(walk.getPathString());
                }
            }
        }
        return paths;
    }

    /** Every text the logs captured: the messages, their parameters and the messages of their causes. */
    private static List<String> logTexts() {
        List<String> texts = new ArrayList<>();
        for (LogRecord logRecord : List.copyOf(TestLoggerFactory.getTestHandler().getRecords())) {
            texts.add(String.valueOf(logRecord.getMessage()));
            if (logRecord.getParameters() != null) {
                for (Object parameter : logRecord.getParameters()) {
                    texts.add(String.valueOf(parameter));
                }
            }
            for (Throwable thrown = logRecord.getThrown(); thrown != null; thrown = thrown.getCause()) {
                texts.add(String.valueOf(thrown.getMessage()));
            }
        }
        return texts;
    }

    /** Asserts that no recorded detail, no log text and no commit message names one of the secrets. */
    private void assertNotDisclosed(Repository remote, String... secrets) throws IOException {
        List<String> texts = new ArrayList<>(details);
        texts.addAll(logTexts());
        texts.add(mainCommit(remote).getFullMessage());
        for (String secret : secrets) {
            for (String text : texts) {
                assertFalse(text.contains(secret), () -> "a name, subject or subject hash in: " + text);
            }
        }
    }

    /** Runs two calls at once and returns their results in the order of the calls. */
    private static <V> List<V> concurrently(Callable<V> first, Callable<V> second) throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            var start = new CountDownLatch(1);
            Future<V> one = executor.submit(() -> {
                start.await();
                return first.call();
            });
            Future<V> two = executor.submit(() -> {
                start.await();
                return second.call();
            });
            start.countDown();
            return List.of(one.get(TIMEOUT_SECONDS, TimeUnit.SECONDS), two.get(TIMEOUT_SECONDS, TimeUnit.SECONDS));
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    @DisplayName("GDR-DIR-3: the login of a pair with a bound entry is OK with the pseudonym of the entry")
    void shouldLoginBoundPair(@Remote LocalRemote remote) throws Exception {
        String pseudonym = new Pseudonyms().next();
        String subject = word();
        commitOnMain(remote.repository(), Map.of(path(pseudonym), bound(hash(subject), word())));
        var alias = word();
        var persons = directoryOf(alias);

        try (var ignored = attached(remote, alias, persons)) {
            var login = recorded(persons.login(AUTHORITY, subject));

            assertEquals(pseudonym, value(login), "the pseudonym of the bound entry");
        }
    }

    @Test
    @DisplayName("GDR-DIR-3: the login of an unknown pair is ENTRY_REQUIRED with the fixed detail and no prefill")
    void shouldRequireEntryForUnknownPair(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), Map.of("README.md", word()));
        var alias = word();
        var persons = directoryOf(alias);
        String subject = word();

        try (var ignored = attached(remote, alias, persons)) {
            var login = recorded(persons.login(AUTHORITY, subject));

            assertAll(
                    () -> assertEquals(DirectoryOutcome.ENTRY_REQUIRED, login.outcome(), "an entry is required"),
                    () -> assertEquals(GitPersonDirectory.ENTRY_REQUIRED, login.detail(), "the fixed detail"),
                    () -> assertNull(login.value(), "no prefill"));
            assertNotDisclosed(remote.repository(), subject, hash(subject));
        }
    }

    @Test
    @DisplayName("GDR-DIR-3: a pair with neither an entry nor a login has no pseudonym: pseudonym and create are REFUSED and nothing is written")
    void shouldRefuseUnknownPairWithoutLogin(@Remote LocalRemote remote) throws Exception {
        ObjectId tip = commitOnMain(remote.repository(), Map.of("README.md", word()));
        var alias = word();
        var persons = directoryOf(alias);
        String subject = word();
        String name = word();

        try (var ignored = attached(remote, alias, persons)) {
            var resolved = persons.pseudonym(AUTHORITY, subject);
            details.add(String.valueOf(resolved.detail()));
            var created = recorded(persons.create(AUTHORITY, subject, name, MEMBERSHIPS, List.of(), attestation()));
            var again = persons.pseudonym(AUTHORITY, subject);

            assertAll(
                    () -> assertEquals(StoreOutcome.REFUSED, resolved.outcome(), "no pseudonym is assigned"),
                    () -> assertEquals(GitPersonDirectory.NO_BOUND_ENTRY, resolved.detail(), "the fixed detail"),
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.REFUSED), created.outcome(),
                            "create without a login"),
                    () -> assertEquals(GitPersonDirectory.NO_LOGIN, created.detail(), "the detail of create"),
                    () -> assertEquals(StoreOutcome.REFUSED, again.outcome(), "resolving held nothing meanwhile"),
                    () -> assertEquals(tip, mainCommit(remote.repository()).getId(), "nothing pushed"),
                    () -> assertTrue(entryFiles(remote.repository()).isEmpty(), "no entry file"));
            assertNotDisclosed(remote.repository(), name, subject, hash(subject));
        }
    }

    @Test
    // the erasure of the held pseudonym is committed onto the remote behind the clone's back, as another instance does,
    // so only the check of the fetched tip sees it
    @DisplayName("GDR-DIR-3: create of a held pseudonym that erasures.yaml of the tip records is REFUSED and writes nothing")
    void shouldRefuseCreateOfErasedPseudonym(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), Map.of("README.md", word()));
        var alias = word();
        var persons = directoryOf(alias);
        String subject = word();
        String name = word();

        try (var ignored = attached(remote, alias, persons)) {
            String held = heldAfterLogin(persons, subject);
            ObjectId tip = commitOnMain(remote.repository(), Map.of("README.md", word(), PersonIndex.ERASURES,
                    "- pseudonym: " + held + "\n  date: 2026-11-30\n  memberships: []\n"));

            var created = recorded(persons.create(AUTHORITY, subject, name, MEMBERSHIPS, List.of(), attestation()));

            assertAll(
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.REFUSED), created.outcome(),
                            () -> "an erased pseudonym gets no entry: " + created.detail()),
                    () -> assertEquals(GitPersonDirectory.ERASED_DETAIL, created.detail(), "the fixed detail"),
                    () -> assertEquals(tip, mainCommit(remote.repository()).getId(), "nothing pushed"),
                    () -> assertTrue(entryFiles(remote.repository()).isEmpty(), "no entry file"));
            assertNotDisclosed(remote.repository(), name, subject, hash(subject));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"pseudonym: p-00000000000000000000000001\n", "<<<<<<< ours\n- a\n", "- [a\n", "- &a x\n",
            "too large"})
    @DisplayName("GDR-DIR-3, GDR-DIR-6: create is MALFORMED and writes nothing while erasures.yaml of the tip does not read")
    void shouldRefuseCreateOverUnreadableErasures(String erasures, @Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), Map.of("README.md", word()));
        var alias = word();
        var persons = directoryOf(alias);
        String subject = word();
        String name = word();
        String content = "too large".equals(erasures) ? "# " + "x".repeat(DirectoryYaml.MAX_FILE_BYTES) + "\n"
                : erasures;

        try (var ignored = attached(remote, alias, persons)) {
            String held = heldAfterLogin(persons, subject);
            ObjectId tip = commitOnMain(remote.repository(),
                    Map.of("README.md", word(), PersonIndex.ERASURES, content));

            var created = recorded(persons.create(AUTHORITY, subject, name, MEMBERSHIPS, List.of(), attestation()));
            int drawnBeforeLogin = drawn.size();
            var stillRequired = recorded(persons.login(AUTHORITY, subject));

            assertAll(
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.MALFORMED), created.outcome(),
                            () -> "an erased pseudonym cannot be told apart: " + created.detail()),
                    () -> assertEquals(GitPersonDirectory.ERASURES_UNREADABLE_DETAIL, created.detail(),
                            "the fixed detail"),
                    () -> assertEquals(DirectoryOutcome.ENTRY_REQUIRED, stillRequired.outcome(),
                            () -> "after the refused create the pair still needs an entry: " + stillRequired.detail()),
                    () -> assertEquals(drawnBeforeLogin, drawn.size(),
                            "the login draws no further pseudonym, the held one is kept"),
                    () -> assertEquals(tip, mainCommit(remote.repository()).getId(), "nothing pushed"),
                    () -> assertTrue(entryFiles(remote.repository()).isEmpty(), "no entry file"));
            assertNotDisclosed(remote.repository(), name, subject, hash(subject));

            commitOnMain(remote.repository(), Map.of("README.md", word(), PersonIndex.ERASURES, "[]\n"));
            var repaired = recorded(persons.create(AUTHORITY, subject, name, MEMBERSHIPS, List.of(), attestation()));

            assertAll(
                    () -> assertEquals(held, value(repaired),
                            () -> "the repaired file admits the create under the kept pseudonym: "
                                    + repaired.detail()),
                    () -> assertEquals(List.of(path(held)), entryFiles(remote.repository()),
                            "main holds the entry of the held pseudonym"));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "# none yet\n", "[]\n"})
    @DisplayName("GDR-DIR-3: create writes the entry while erasures.yaml of the tip holds no item")
    void shouldCreateOverAnErasureFileWithoutItems(String erasures, @Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), Map.of("README.md", word(), PersonIndex.ERASURES, erasures));
        var alias = word();
        var persons = directoryOf(alias);
        String subject = word();

        try (var ignored = attached(remote, alias, persons)) {
            recorded(persons.login(AUTHORITY, subject));

            var created = recorded(persons.create(AUTHORITY, subject, word(), MEMBERSHIPS, List.of(), attestation()));

            assertTrue(created.isOk(), () -> "no erasure is recorded: " + created.detail());
        }
    }

    @Test
    // the erasure of the held pseudonym is committed onto the remote behind the clone's back, as in
    // shouldRefuseCreateOfErasedPseudonym
    @DisplayName("GDR-DIR-3, GDR-DIR-6: a create refused as erased drops the held pseudonym, and the next login holds a new one the next create saves")
    void shouldDropErasedPseudonymAfterRefusedCreate(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), Map.of("README.md", word()));
        var alias = word();
        var persons = directoryOf(alias);
        String subject = word();
        String name = word();

        try (var ignored = attached(remote, alias, persons)) {
            String erased = heldAfterLogin(persons, subject);
            commitOnMain(remote.repository(), Map.of("README.md", word(), PersonIndex.ERASURES,
                    "- pseudonym: " + erased + "\n  date: 2026-11-30\n  memberships: []\n"));
            var refused = recorded(persons.create(AUTHORITY, subject, name, MEMBERSHIPS, List.of(), attestation()));
            var resolvedAfterRefusal = persons.pseudonym(AUTHORITY, subject);
            details.add(String.valueOf(resolvedAfterRefusal.detail()));

            var afterRefusal = recorded(persons.create(AUTHORITY, subject, name, MEMBERSHIPS, List.of(),
                    attestation()));
            String fresh = heldAfterLogin(persons, subject);
            var created = recorded(persons.create(AUTHORITY, subject, name, MEMBERSHIPS, List.of(), attestation()));

            assertAll(
                    () -> assertEquals(GitPersonDirectory.ERASED_DETAIL, refused.detail(), "the create is refused"),
                    () -> assertEquals(StoreOutcome.REFUSED, resolvedAfterRefusal.outcome(),
                            "after the refused create the pair resolves to no pseudonym"),
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.REFUSED), afterRefusal.outcome(),
                            "the erased pseudonym is no longer held for the pair"),
                    () -> assertEquals(GitPersonDirectory.NO_LOGIN, afterRefusal.detail(), "no login in progress"),
                    () -> assertNotEquals(erased, fresh, "the next login holds a new pseudonym"),
                    () -> assertEquals(fresh, value(created),
                            () -> "the next create saves under the new pseudonym: " + created.detail()),
                    () -> assertEquals(List.of(path(fresh)), entryFiles(remote.repository()),
                            "main holds the entry of the new pseudonym only"));
            assertNotDisclosed(remote.repository(), name, subject, hash(subject));
        }
    }

    @Test
    @DisplayName("GDR-DIR-3: after a login the held pseudonym of the pair is stable for every further login, never answered, and the create saves under it")
    void shouldKeepHeldPseudonymStableUntilBound(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), Map.of("README.md", word()));
        var alias = word();
        var persons = directoryOf(alias);
        String subject = word();

        try (var ignored = attached(remote, alias, persons)) {
            String held = heldAfterLogin(persons, subject);
            int drawnAfterFirst = drawn.size();
            var secondLogin = recorded(persons.login(AUTHORITY, subject));
            var resolved = persons.pseudonym(AUTHORITY, subject);
            details.add(String.valueOf(resolved.detail()));

            var created = recorded(persons.create(AUTHORITY, subject, word(), MEMBERSHIPS, List.of(), attestation()));
            String afterCreate = value(persons.pseudonym(AUTHORITY, subject));

            assertAll(
                    () -> assertEquals(DirectoryOutcome.ENTRY_REQUIRED, secondLogin.outcome(), "a further login"),
                    () -> assertEquals(drawnAfterFirst, drawn.size(), "a further login draws no new pseudonym"),
                    () -> assertEquals(StoreOutcome.REFUSED, resolved.outcome(),
                            "the held pseudonym is not answered"),
                    () -> assertEquals(GitPersonDirectory.NO_BOUND_ENTRY, resolved.detail(), "the fixed detail"),
                    () -> assertEquals(held, value(created), "the create saves under the held pseudonym"),
                    () -> assertEquals(held, afterCreate, "once bound, the pair resolves to its entry"));
            assertNotDisclosed(remote.repository(), subject, hash(subject));
        }
    }

    @Test
    // the other thread is a single-thread executor; the write through the writer is saveUnbound with the pair as its
    // caller, whose author the writer resolves through the directory
    @DisplayName("GDR-DIR-3, GDR-DIR-7: a pair without an entry is REFUSED on every thread, its write is refused for that reason, and its next write after the create is authored under the entry")
    void shouldRefuseUnboundPairUntilItHasAnEntry(@Remote LocalRemote remote) throws Exception {
        ObjectId tip = commitOnMain(remote.repository(), Map.of("README.md", word()));
        var alias = word();
        var persons = directoryOf(alias);
        String subject = word();
        var caller = Caller.of(AUTHORITY, subject);
        ExecutorService other = Executors.newSingleThreadExecutor();

        try (var opened = attached(remote, alias, persons)) {
            String held = heldAfterLogin(persons, subject);
            var onThisThread = persons.pseudonym(AUTHORITY, subject);
            var onOtherThread = resolvedOn(other, () -> persons.pseudonym(AUTHORITY, subject));
            var throughWriter = opened.writer().pseudonym(caller);
            var write = recorded(persons.saveUnbound(caller, attestation(), word(), MEMBERSHIPS, List.of()));
            ObjectId afterRefusedWrite = mainCommit(remote.repository()).getId();

            var created = recorded(persons.create(AUTHORITY, subject, word(), MEMBERSHIPS, List.of(), attestation()));
            RevCommit createCommit = mainCommit(remote.repository());
            var nextWrite = recorded(persons.saveInitials(caller, attestation(), held, "QZX"));
            RevCommit nextCommit = mainCommit(remote.repository());

            assertAll(
                    () -> assertEquals(StoreOutcome.REFUSED, onThisThread.outcome(), "the login's thread"),
                    () -> assertEquals(GitPersonDirectory.NO_BOUND_ENTRY, onThisThread.detail(), "the fixed detail"),
                    () -> assertEquals(StoreOutcome.REFUSED, onOtherThread.outcome(), "another thread"),
                    () -> assertEquals(GitPersonDirectory.NO_BOUND_ENTRY, onOtherThread.detail(),
                            "the same detail on another thread"),
                    () -> assertEquals(StoreOutcome.REFUSED, throughWriter.outcome(),
                            "the writer resolves no author for the pair"),
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.REFUSED), write.outcome(),
                            "a write of the pair is refused"),
                    () -> assertEquals(GitPersonDirectory.NO_BOUND_ENTRY, write.detail(), "for that reason"),
                    () -> assertEquals(tip, afterRefusedWrite, "nothing pushed"),
                    () -> assertEquals(held, value(created), "the create saves under its own pseudonym"),
                    () -> assertEquals(held, createCommit.getAuthorIdent().getName(), "and authors it"),
                    () -> assertEquals(held, value(nextWrite), () -> "the next write lands: " + nextWrite.detail()),
                    () -> assertNotEquals(createCommit.getId(), nextCommit.getId(), "the next write is a commit"),
                    () -> assertEquals(held, nextCommit.getAuthorIdent().getName(),
                            "authored under the entry's pseudonym"),
                    () -> assertEquals(List.of(held), nextCommit.getFooterLines("Actor"), "the Actor"));
            assertNotDisclosed(remote.repository(), subject, hash(subject));
        } finally {
            other.shutdownNow();
        }
    }

    @Test
    @DisplayName("GDR-DIR-3: create saves a bound entry under the held pseudonym, its author and Actor, and takes effect at once")
    void shouldCreateBoundEntry(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), Map.of("README.md", word()));
        var alias = word();
        var persons = directoryOf(alias);
        String subject = word();
        String name = word();

        try (var ignored = attached(remote, alias, persons)) {
            String held = heldAfterLogin(persons, subject);

            var created = recorded(persons.create(AUTHORITY, subject, name, MEMBERSHIPS, List.of(), attestation()));
            var entry = persons.entry(held);
            var login = recorded(persons.login(AUTHORITY, subject));
            RevCommit commit = mainCommit(remote.repository());
            String file = fileOnMain(remote.repository(), path(held)).orElse("");

            assertAll(
                    () -> assertEquals(held, value(created), "the held pseudonym"),
                    () -> assertEquals(initialled(held, name, MEMBERSHIPS, firstAndLast(name)), value(entry),
                            "the next entry returns it with the initials assigned at creation"),
                    () -> assertTrue(file.contains("initials: \"" + firstAndLast(name) + "\""), "the initials"),
                    () -> assertEquals(held, value(login), "the next login is OK"),
                    () -> assertEquals(held, commit.getAuthorIdent().getName(), "the author is the pseudonym"),
                    () -> assertEquals("", commit.getAuthorIdent().getEmailAddress(), "without an address"),
                    () -> assertEquals(List.of(held), commit.getFooterLines("Actor"), "the Actor"),
                    () -> assertTrue(file.contains("subject-hash: \"" + hash(subject) + "\""), "the subject hash"),
                    () -> assertTrue(file.contains("confirmed: \"" + TODAY + "\""), "confirmed today"),
                    () -> assertTrue(file.contains("since: \"" + TODAY + "\""), "since today"));
            assertNotDisclosed(remote.repository(), name, subject, hash(subject));
        }
    }

    @Test
    @DisplayName("GDR-DIR-3: a prefilled entry whose quoted team and role hold a # is bound and reads back with them")
    void shouldBindPrefilledEntryWithHashInQuotedMembership(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), Map.of("README.md", word()));
        var alias = word();
        var persons = directoryOf(alias);
        Set<Membership> withHash = Set.of(new Membership("Team #1", "C#"));
        String subject = word();
        String name = word();

        String prefilledName = word();

        try (var ignored = attached(remote, alias, persons)) {
            var administrator = boundAdministrator(persons, AUTHORITY, wordStartingOtherThan(prefilledName));
            String prefilled = value(persons.saveUnbound(administrator, attestation(), prefilledName, withHash,
                    List.of()));

            var bound = recorded(persons.bind(prefilled, AUTHORITY, subject, name, withHash, List.of(), attestation()));
            var login = recorded(persons.login(AUTHORITY, subject));

            assertAll(
                    () -> assertEquals(prefilled, value(bound), () -> "the bind succeeds: " + bound.detail()),
                    () -> assertEquals(prefilled, value(login), "the next login is OK"),
                    () -> assertEquals(initialled(prefilled, name, withHash, firstAndLast(prefilledName)),
                            value(persons.entry(prefilled)),
                            "the entry reads back with those values and the initials of the prefilled entry"));
            assertNotDisclosed(remote.repository(), name, subject, hash(subject));
        }
    }

    @Test
    // the window between the held lookup of create and its check of the published index is reached through the clock,
    // which create reads in that window and which the test passes to from(tree, newPseudonym, afterSubscribe, clock)
    @DisplayName("GDR-DIR-3: an entry bound while create runs wins: create answers its pseudonym, never the held one, and writes nothing")
    void shouldAnswerEntryBoundDuringCreate(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), Map.of("README.md", word()));
        var alias = word();
        String subject = word();
        String bound = new Pseudonyms().next();
        AtomicReference<Runnable> meanwhile = new AtomicReference<>(() -> {
        });
        var persons = value(GitPersonDirectory.from(tree(directory(alias), GitPersonDirectory.PROVIDER_ID),
                this::draw, () -> {
                }, new HookedClock(meanwhile)));
        AtomicReference<ObjectId> boundCommit = new AtomicReference<>();

        try (var opened = attached(remote, alias, persons)) {
            String held = heldAfterLogin(persons, subject);
            meanwhile.set(() -> {
                try {
                    boundCommit.set(commitOnMain(remote.repository(), Map.of(path(bound),
                            bound(hash(subject), word()))));
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
                value(opened.writer().fetch());
            });

            var created = recorded(persons.create(AUTHORITY, subject, word(), MEMBERSHIPS, List.of(), attestation()));

            assertAll(
                    () -> assertEquals(bound, value(created), "the pseudonym of the entry holding the subject hash"),
                    () -> assertNotEquals(held, bound, "a pseudonym was held before"),
                    () -> assertEquals(boundCommit.get(), mainCommit(remote.repository()).getId(), "nothing written"),
                    () -> assertEquals(new StoreResult.PassedOn(GitOutcome.NOT_FOUND), persons.entry(held).outcome(),
                            "no entry under the held pseudonym"));
        }
    }

    @Test
    // the window between the draft and the save is reached through the person directory the writer resolves every
    // author through: the resolution of PersonSave, the discard of a draft left behind, the draft and the save are the
    // writer's four lookups of one save, and the double runs the second instance's create and a fetch of this instance
    // before the fourth
    @DisplayName("GDR-DIR-3, GDR-STORE-19: a create whose pair another instance binds between its draft and its save answers that entry, and nothing is pushed under the held pseudonym")
    void shouldAnswerEntryBoundBetweenDraftAndSave(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), Map.of("README.md", word()));
        var alias = word();
        String subject = word();
        var persons = directoryOf(alias);
        var other = directoryOf(alias);
        var resolving = new HookedResolution(persons);
        var opened = openPersons(remote, alias, tree(directory(alias), HookedResolution.ID), temp, resolving);
        AtomicReference<String> boundByOther = new AtomicReference<>();

        try (opened; var ignored = attached(remote, alias, other)) {
            value(persons.attach(opened.writer(), opened.repository(), catalogs(opened)));
            String held = heldAfterLogin(persons, subject);
            resolving.beforeLookup(4, () -> {
                recorded(other.login(AUTHORITY, subject));
                boundByOther.set(value(recorded(other.create(AUTHORITY, subject, word(), MEMBERSHIPS,
                        List.of(), attestation()))));
                value(opened.writer().fetch());
            });

            var created = recorded(persons.create(AUTHORITY, subject, word(), MEMBERSHIPS, List.of(), attestation()));
            StoreResult<String> atSave = resolving.answered();

            assertAll(
                    () -> assertNotEquals(held, boundByOther.get(), "the other instance binds another pseudonym"),
                    () -> assertEquals(StoreResult.ok(boundByOther.get()), atSave,
                            "the save resolves the entry bound meanwhile, not the pseudonym of the draft"),
                    () -> assertEquals(boundByOther.get(), value(created),
                            () -> "create answers the entry that holds the subject hash: " + created.detail()),
                    () -> assertEquals(boundByOther.get(), value(persons.pseudonym(AUTHORITY, subject)),
                            "the pair resolves to it"),
                    () -> assertEquals(1, value(opened.writer().draftFinder().find(DraftQuery.of(held))).size(),
                            "the draft written under the held pseudonym stays in the clone"),
                    () -> assertEquals(boundByOther.get(), mainCommit(remote.repository()).getAuthorIdent().getName(),
                            "the last commit of main is the other instance's"),
                    () -> assertTrue(fileOnMain(remote.repository(), path(held)).isEmpty(),
                            "no entry file of the held pseudonym is pushed"),
                    () -> assertEquals(List.of(path(boundByOther.get())), entryFiles(remote.repository()),
                            "main holds the other instance's entry only"));
            assertNotDisclosed(remote.repository(), subject, hash(subject));
        }
    }

    @Test
    @DisplayName("GDR-DIR-3: a new entry may take the last entry file the reading takes, one beyond it is REFUSED; a bind of an existing entry is not")
    void shouldRefuseCreateBeyondEntryFileCeiling(@Remote LocalRemote remote) throws Exception {
        var pseudonyms = new Pseudonyms();
        Map<String, String> files = new HashMap<>();
        String chosen = pseudonyms.next();
        files.put(path(chosen), unbound(word()));
        while (files.size() < PersonIndex.MAX_ENTRY_FILES - 1) {
            files.put(path(pseudonyms.next()), unbound(word()));
        }
        commitOnMain(remote.repository(), files);
        var alias = word();
        var persons = directoryOf(alias);
        String last = word();
        String subject = word();

        try (var ignored = attached(remote, alias, persons)) {
            recorded(persons.login(AUTHORITY, last));
            var lastSlot = recorded(persons.create(AUTHORITY, last, word(), MEMBERSHIPS, List.of(), attestation()));
            var lastReads = recorded(persons.login(AUTHORITY, last));
            ObjectId tip = mainCommit(remote.repository()).getId();
            recorded(persons.login(AUTHORITY, subject));
            var refused = recorded(persons.create(AUTHORITY, subject, word(), MEMBERSHIPS, List.of(), attestation()));
            var notCreated = mainCommit(remote.repository()).getId();
            var stillReads = recorded(persons.login(AUTHORITY, subject));
            var bound = recorded(persons.bind(chosen, AUTHORITY, word(), word(), MEMBERSHIPS, List.of(), attestation()));

            assertAll(
                    () -> assertTrue(lastSlot.isOk(), () -> "the last entry file is admitted: " + lastSlot.detail()),
                    () -> assertEquals(value(lastSlot), value(lastReads), "and the directory reads it"),
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.REFUSED), refused.outcome(),
                            "the new entry is refused"),
                    () -> assertEquals(GitPersonDirectory.TOO_MANY_ENTRIES_DETAIL, refused.detail(), "the detail"),
                    () -> assertEquals(tip, notCreated, "nothing pushed"),
                    () -> assertEquals(DirectoryOutcome.ENTRY_REQUIRED, stillReads.outcome(),
                            "the directory still reads"),
                    () -> assertEquals(chosen, value(bound), "the edit of an existing entry stays allowed"),
                    () -> assertEquals(PersonIndex.MAX_ENTRY_FILES, entryFiles(remote.repository()).size(),
                            "no entry file is added"));
        }
    }

    @Test
    // the local main of the clone is locked after the attempt read its base and before the push, through the signing
    // key source the store calls in that window, so the store reports the save while the local main cannot follow it
    @DisplayName("GDR-DIR-3: while the local main lags behind a save, every read is UNAVAILABLE and stale until a read observes the saved commit")
    void shouldBeStaleWhileMainLagsBehindSave(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), Map.of("README.md", word()));
        var alias = word();
        var persons = directoryOf(alias);
        String subject = word();
        AtomicReference<Runnable> beforeSign = new AtomicReference<>(() -> {
        });
        var opened = openPersons(remote, alias, tree(directory(alias), GitPersonDirectory.PROVIDER_ID), temp,
                persons, hookedSigning(beforeSign));

        try (opened) {
            value(persons.attach(opened.writer(), opened.repository(), catalogs(opened)));
            Path lock = opened.repository().getDirectory().toPath().resolve("refs/heads/main.lock");
            beforeSign.set(() -> {
                try {
                    Files.createDirectories(lock.getParent());
                    Files.createFile(lock);
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            });
            recorded(persons.login(AUTHORITY, subject));

            var created = recorded(persons.create(AUTHORITY, subject, word(), MEMBERSHIPS, List.of(), attestation()));
            String saved = mainCommit(remote.repository()).name();
            var whileLagging = recorded(persons.login(AUTHORITY, subject));
            var entryWhileLagging = persons.entry(String.valueOf(created.value()));
            Files.delete(lock);
            value(opened.writer().fetch());
            // the store delivered the saved commit at the push already, so this fetch delivers none; the read the next
            // commit of main would run is reached through the package-private seam refresh()
            var beforeRead = recorded(persons.login(AUTHORITY, subject));
            persons.refresh();
            var afterFetch = recorded(persons.login(AUTHORITY, subject));

            assertAll(
                    () -> assertTrue(created.isOk(), () -> "the save stays successful: " + created.detail()),
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.UNAVAILABLE), whileLagging.outcome(),
                            "no read of the index without the saved commit"),
                    () -> assertEquals(GitPersonDirectory.STALE, whileLagging.detail(), "the directory is stale"),
                    () -> assertEquals(StoreOutcome.UNAVAILABLE, entryWhileLagging.outcome(), "entry while stale"),
                    () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                            "GIT_DIRECTORY-102: Could not read in repository " + alias),
                    () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                            "lacks the saved commit " + saved),
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.UNAVAILABLE), beforeRead.outcome(),
                            "a fetch alone publishes nothing"),
                    () -> assertEquals(value(created), value(afterFetch),
                            "a read that observes the saved commit serves the entry"));
            assertNotDisclosed(remote.repository(), subject, hash(subject));
        }
    }

    /**
     * A clock fixed at {@link #TODAY} that runs a hook, once, whenever it is read. It stays written by hand:
     * {@link Clock} is an abstract class of the JDK, not a functional contract, and the hook replaces itself on its first
     * run, a side effect an EasyMock answer would have to restate.
     */
    private static final class HookedClock extends Clock {

        private final AtomicReference<Runnable> hook;

        HookedClock(AtomicReference<Runnable> hook) {
            this.hook = hook;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            hook.getAndSet(() -> {
            }).run();
            return TODAY.atStartOfDay().toInstant(ZoneOffset.UTC);
        }
    }

    /**
     * The person directory of a writer that delegates every call to the directory under test and runs a hook, once,
     * before a counted resolution of a pseudonym, recording what that resolution answered. It stays written by hand: it
     * delegates to a real directory and adds a one-time side effect at a counted call, which an EasyMock mock would have
     * to re-implement as that delegation.
     */
    private static final class HookedResolution implements PersonDirectory {

        /** The id of the double, the value of {@code directory.persons.provider} that selects it. */
        static final String ID = "hooked-resolution";

        private final PersonDirectory directory;
        private final AtomicInteger remaining = new AtomicInteger();
        private final AtomicReference<Runnable> hook = new AtomicReference<>(() -> {
        });
        private final AtomicReference<@Nullable StoreResult<String>> answered = new AtomicReference<>();

        HookedResolution(PersonDirectory directory) {
            this.directory = directory;
        }

        /** Runs the action before the given resolution from now on, counting from 1. */
        void beforeLookup(int lookup, Runnable action) {
            hook.set(action);
            remaining.set(lookup);
        }

        /** What the hooked resolution answered, or {@code null} before it ran. */
        @Nullable
        StoreResult<String> answered() {
            return answered.get();
        }

        @Override
        public String id() {
            return ID;
        }

        @Override
        public StoreResult<String> pseudonym(String authority, String subject) {
            if (remaining.decrementAndGet() != 0) {
                return directory.pseudonym(authority, subject);
            }
            hook.getAndSet(() -> {
            }).run();
            StoreResult<String> resolved = directory.pseudonym(authority, subject);
            answered.set(resolved);
            return resolved;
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

    @Test
    @DisplayName("GDR-DIR-3: bind writes the subject hash and confirmed into the unbound entry, keeping its pseudonym and since")
    void shouldBindUnboundEntry(@Remote LocalRemote remote) throws Exception {
        String chosen = new Pseudonyms().next();
        commitOnMain(remote.repository(), Map.of(path(chosen), unbound(word())));
        var alias = word();
        var persons = directoryOf(alias);
        String subject = word();
        String name = word();

        try (var ignored = attached(remote, alias, persons)) {
            String held = heldAfterLogin(persons, subject);
            var candidates = value(unboundHolding(persons, MEMBERSHIPS));

            var bound = recorded(persons.bind(chosen, AUTHORITY, subject, name, MEMBERSHIPS, List.of(), attestation()));
            var entry = persons.entry(chosen);
            var login = recorded(persons.login(AUTHORITY, subject));
            var heldAfter = value(persons.pseudonym(AUTHORITY, subject));
            RevCommit commit = mainCommit(remote.repository());
            String file = fileOnMain(remote.repository(), path(chosen)).orElse("");

            assertAll(
                    () -> assertEquals(List.of(chosen), candidates.stream().map(PersonEntry.Member::pseudonym)
                            .toList(), "the unbound entry is a candidate"),
                    () -> assertEquals(chosen, value(bound), "bound to the chosen pseudonym"),
                    () -> assertEquals(initialled(chosen, name, MEMBERSHIPS, firstAndLast(name)), value(entry),
                            "the next entry returns it with the entered name and the initials the bind assigns"),
                    () -> assertEquals(chosen, value(login), "the next login is OK"),
                    () -> assertEquals(chosen, heldAfter, "the pair resolves to the bound entry"),
                    () -> assertNotEquals(held, chosen, "a pseudonym was held before"),
                    () -> assertEquals(chosen, commit.getAuthorIdent().getName(),
                            "the author is the chosen entry's pseudonym, not the held one"),
                    () -> assertEquals(List.of(chosen), commit.getFooterLines("Actor"), "the Actor"),
                    () -> assertEquals("", commit.getAuthorIdent().getEmailAddress(), "without an address"),
                    () -> assertTrue(file.contains("subject-hash: \"" + hash(subject) + "\""), "the subject hash"),
                    () -> assertTrue(file.contains("confirmed: \"" + TODAY + "\""), "confirmed today"),
                    () -> assertTrue(file.contains("\nsince: " + SINCE + "\n"), "since is kept as written"),
                    () -> assertTrue(value(unboundHolding(persons, MEMBERSHIPS)).isEmpty(), "no candidate is left"));
            assertNotDisclosed(remote.repository(), name, subject, hash(subject));
        }
    }

    @Test
    // the bind's save is reached through the signing key source, which the store calls on the thread of the save after
    // it resolved the author and before the push; the hook resolves the pair there and on another thread
    @DisplayName("GDR-DIR-7: while a bind's save runs only the bind's own thread resolves the chosen pseudonym, another thread is REFUSED as without the bind")
    void shouldConfineBindHoldToTheBindsThread(@Remote LocalRemote remote) throws Exception {
        String chosen = new Pseudonyms().next();
        commitOnMain(remote.repository(), Map.of(path(chosen), unbound(word())));
        var alias = word();
        var persons = directoryOf(alias);
        String subject = word();
        String name = word();
        AtomicReference<Runnable> beforeSign = new AtomicReference<>(() -> {
        });
        AtomicReference<StoreResult<String>> onBindThread = new AtomicReference<>();
        AtomicReference<StoreResult<String>> onOtherThread = new AtomicReference<>();
        var opened = openPersons(remote, alias, tree(directory(alias), GitPersonDirectory.PROVIDER_ID), temp,
                persons, hookedSigning(beforeSign));
        ExecutorService other = Executors.newSingleThreadExecutor();

        try (opened) {
            value(persons.attach(opened.writer(), opened.repository(), catalogs(opened)));
            String held = heldAfterLogin(persons, subject);
            beforeSign.set(() -> {
                onBindThread.set(persons.pseudonym(AUTHORITY, subject));
                onOtherThread.set(resolvedOn(other, () -> persons.pseudonym(AUTHORITY, subject)));
            });

            var bound = recorded(persons.bind(chosen, AUTHORITY, subject, name, MEMBERSHIPS, List.of(), attestation()));
            RevCommit commit = mainCommit(remote.repository());

            assertAll(
                    () -> assertEquals(chosen, value(bound), () -> "the bind lands: " + bound.detail()),
                    () -> assertEquals(chosen, commit.getAuthorIdent().getName(),
                            "the bind's own save is authored by the chosen pseudonym"),
                    () -> assertEquals(chosen, value(onBindThread.get()),
                            "the bind's thread resolves the chosen pseudonym while the save runs"),
                    () -> assertNotEquals(held, chosen, "a pseudonym was held before"),
                    () -> assertEquals(StoreOutcome.REFUSED, onOtherThread.get().outcome(),
                            "another thread is refused, as without the bind, never answered the chosen one"),
                    () -> assertEquals(GitPersonDirectory.NO_BOUND_ENTRY, onOtherThread.get().detail(),
                            "the pair has no entry for it"));
            assertNotDisclosed(remote.repository(), name, subject, hash(subject));
        } finally {
            other.shutdownNow();
        }
    }

    /** Runs a call on an executor and waits for its result, so the calling thread blocks until the other one ran it. */
    private static <V> V resolvedOn(ExecutorService executor, Callable<V> call) {
        try {
            return executor.submit(call).get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        } catch (ExecutionException | TimeoutException e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    @DisplayName("GDR-DIR-3: bind REFUSES an entry it cannot edit in place without dropping a key; one the canonical form keeps whole is bound")
    void shouldRefuseBindThatWouldDropKeys(@Remote LocalRemote remote) throws Exception {
        var pseudonyms = new Pseudonyms();
        String extended = pseudonyms.next();
        String plain = pseudonyms.next();
        // flow mappings cannot be edited line by line; the first holds a key the operator added
        String memberships = "[{team: \"" + TEAM + "\", role: \"" + ROLE + "\"}]";
        String withKey = "{name: \"" + word() + "\", memberships: " + memberships + ", since: \"" + SINCE
                + "\", cost-centre: \"4711\"}\n";
        String withoutKey = "{name: \"" + word() + "\", memberships: " + memberships + ", since: \"" + SINCE + "\"}\n";
        Map<String, String> files = new HashMap<>();
        files.put(path(extended), withKey);
        files.put(path(plain), withoutKey);
        ObjectId tip = commitOnMain(remote.repository(), files);
        var alias = word();
        var persons = directoryOf(alias);
        String subject = word();
        String name = word();

        try (var ignored = attached(remote, alias, persons)) {
            var refused = recorded(persons.bind(extended, AUTHORITY, subject, name, MEMBERSHIPS, List.of(),
                    attestation()));
            var notWritten = mainCommit(remote.repository()).getId();
            var bound = recorded(persons.bind(plain, AUTHORITY, subject, name, MEMBERSHIPS, List.of(),
                    attestation()));

            assertAll(
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.REFUSED), refused.outcome(),
                            "the key would be dropped"),
                    () -> assertEquals(GitPersonDirectory.ENTRY_NOT_EDITABLE_DETAIL, refused.detail(),
                            "the fixed detail"),
                    () -> assertEquals(tip, notWritten, "nothing pushed"),
                    () -> assertEquals(withKey, fileOnMain(remote.repository(), path(extended)).orElse(""),
                            "the entry is unchanged"),
                    () -> assertEquals(plain, value(bound), "an entry the canonical form keeps whole is bound"),
                    () -> assertTrue(fileOnMain(remote.repository(), path(plain)).orElse("")
                            .contains("subject-hash: \"" + hash(subject) + "\""), "with the subject hash"));
            assertNotDisclosed(remote.repository(), name, subject, hash(subject));
        }
    }

    @Test
    @DisplayName("GDR-DIR-3: bind of an entry it cannot edit in place replaces the memberships it owns, a key nested in one included")
    void shouldBindEntryReplacingOwnedMemberships(@Remote LocalRemote remote) throws Exception {
        String chosen = new Pseudonyms().next();
        // a flow mapping cannot be edited line by line; the nested key lies inside the memberships bind owns
        String flow = "{name: \"" + word() + "\", memberships: [{team: \"" + TEAM + "\", role: \"" + ROLE
                + "\", grade: 3}], since: \"" + SINCE + "\"}\n";
        commitOnMain(remote.repository(), Map.of(path(chosen), flow));
        var alias = word();
        var persons = directoryOf(alias);
        String subject = word();
        String name = word();

        try (var ignored = attached(remote, alias, persons)) {
            var bound = recorded(persons.bind(chosen, AUTHORITY, subject, name, MEMBERSHIPS, List.of(), attestation()));

            assertAll(
                    () -> assertEquals(chosen, value(bound), "bound to the chosen pseudonym"),
                    () -> assertEquals(initialled(chosen, name, MEMBERSHIPS, firstAndLast(name)),
                            value(persons.entry(chosen)), "the bound entry resolves with the initials the bind assigns"));
            assertNotDisclosed(remote.repository(), name, subject, hash(subject));
        }
    }

    @Test
    @DisplayName("GDR-DIR-3: bind changes only the keys it owns and keeps every key and comment the operator added")
    void shouldKeepOperatorKeysOnBind(@Remote LocalRemote remote) throws Exception {
        String chosen = new Pseudonyms().next();
        String extended = "# kept by the operator\n" + unbound(word()) + "cost-centre: \"4711\"\nnotes:\n  - first\n";
        commitOnMain(remote.repository(), Map.of(path(chosen), extended));
        var alias = word();
        var persons = directoryOf(alias);
        String subject = word();
        String name = word();

        try (var ignored = attached(remote, alias, persons)) {
            var bound = recorded(persons.bind(chosen, AUTHORITY, subject, name, MEMBERSHIPS, List.of(), attestation()));
            String file = fileOnMain(remote.repository(), path(chosen)).orElse("");

            assertAll(
                    () -> assertEquals(chosen, value(bound), "bound to the chosen pseudonym"),
                    () -> assertEquals("# kept by the operator\nsubject-hash: \"" + hash(subject) + "\"\nconfirmed: \""
                            + TODAY + "\"\nname: \"" + name + "\"\nmemberships:\n  - team: \"" + TEAM
                            + "\"\n    role: \"" + ROLE + "\"\ninitials: \"" + firstAndLast(name) + "\"\nsince: "
                            + SINCE + "\ncost-centre: \"4711\"\nnotes:\n  - first\n", file,
                            "the owned keys and the assigned initials are written, every other line is kept"),
                    () -> assertEquals(initialled(chosen, name, MEMBERSHIPS, firstAndLast(name)),
                            value(persons.entry(chosen)), "the bound entry resolves"),
                    () -> assertEquals(chosen, value(persons.login(AUTHORITY, subject)), "the next login is OK"));
            assertNotDisclosed(remote.repository(), name, subject, hash(subject));
        }
    }

    @Test
    @DisplayName("GDR-DIR-3: an unrelated entry file above the store's read limit is skipped, a create and a bind both land and leave it untouched")
    void shouldLoginBesideEntryFileAboveReadLimit(@Remote LocalRemote remote) throws Exception {
        var pseudonyms = new Pseudonyms();
        String chosen = pseudonyms.next();
        String stray = pseudonyms.next();
        Map<String, String> files = new HashMap<>();
        files.put(path(chosen), unbound(word()));
        // one comment line larger than the 16 MiB the store reads of a blob, under a name of a valid pseudonym
        files.put(path(stray), "#" + "x".repeat(16 * 1024 * 1024 + 1) + "\n");
        commitOnMain(remote.repository(), files);
        String strayContent = fileOnMain(remote.repository(), path(stray)).orElse("");
        var alias = word();
        var persons = directoryOf(alias);
        String created = word();
        String boundSubject = word();
        String name = word();

        try (var ignored = attached(remote, alias, persons)) {
            recorded(persons.login(AUTHORITY, created));
            var create = recorded(persons.create(AUTHORITY, created, name, MEMBERSHIPS, List.of(), attestation()));
            var bind = recorded(persons.bind(chosen, AUTHORITY, boundSubject, name, MEMBERSHIPS, List.of(),
                    attestation()));

            assertAll(
                    () -> assertTrue(create.isOk(), () -> "the first login creates its entry: " + create.detail()),
                    () -> assertEquals(value(create), value(persons.login(AUTHORITY, created)),
                            "the created entry resolves"),
                    () -> assertEquals(chosen, value(bind), () -> "the bind lands: " + bind.detail()),
                    () -> assertEquals(chosen, value(persons.login(AUTHORITY, boundSubject)),
                            "the bound entry resolves"),
                    () -> assertEquals(strayContent, fileOnMain(remote.repository(), path(stray)).orElse(""),
                            "the oversized file stays untouched"));
            assertNotDisclosed(remote.repository(), name, created, hash(created), boundSubject, hash(boundSubject));
        }
    }

    @Test
    @DisplayName("GDR-DIR-3: a bind whose kept keys would make the entry exceed the reader's bound is MALFORMED and writes nothing")
    void shouldRefuseBindBeyondTheReaderBoundWithKeptKeys(@Remote LocalRemote remote) throws Exception {
        String chosen = new Pseudonyms().next();
        String prefilled = word();
        String base = unbound(prefilled);
        String padding = "padding: \"" + "x".repeat(DirectoryYaml.MAX_FILE_BYTES - 16 - base.length()) + "\"\n";
        String unboundEntry = base + padding;
        ObjectId tip = commitOnMain(remote.repository(), Map.of(path(chosen), unboundEntry));
        var alias = word();
        var persons = directoryOf(alias);
        String subject = word();

        try (var ignored = attached(remote, alias, persons)) {
            var bound = recorded(persons.bind(chosen, AUTHORITY, subject, word(), MEMBERSHIPS, List.of(), attestation()));

            assertAll(
                    () -> assertTrue(unboundEntry.length() <= DirectoryYaml.MAX_FILE_BYTES, "the entry reads"),
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.MALFORMED), bound.outcome(),
                            "the bound entry would be too large"),
                    () -> assertEquals(GitPersonDirectory.ENTRY_TOO_LARGE, bound.detail(), "the detail"),
                    () -> assertEquals(tip, mainCommit(remote.repository()).getId(), "nothing pushed"),
                    () -> assertEquals(member(chosen, prefilled, MEMBERSHIPS),
                            value(persons.entry(chosen)), "the unbound entry stays readable"),
                    () -> assertEquals(DirectoryOutcome.ENTRY_REQUIRED, persons.login(AUTHORITY, subject).outcome(),
                            "the pair stays without an entry"));
            assertNotDisclosed(remote.repository(), prefilled, subject, hash(subject));
        }
    }

    @Test
    @DisplayName("GDR-DIR-3: bind to a bound entry or to one without a matching membership is NOT_BINDABLE and writes nothing")
    void shouldRefuseUnbindableEntry(@Remote LocalRemote remote) throws Exception {
        var pseudonyms = new Pseudonyms();
        String boundEntry = pseudonyms.next();
        String otherTeam = pseudonyms.next();
        String otherSubject = word();
        ObjectId tip = commitOnMain(remote.repository(), Map.of(path(boundEntry), bound(hash(otherSubject), word()),
                path(otherTeam), "name: " + word() + "\nmemberships:\n  - team: catalogs/team/other\n    role: " + ROLE
                + "\nsince: " + SINCE + "\n"));
        var alias = word();
        var persons = directoryOf(alias);
        String subject = word();
        String name = word();

        try (var ignored = attached(remote, alias, persons)) {
            var toBound = recorded(persons.bind(boundEntry, AUTHORITY, subject, name, MEMBERSHIPS, List.of(),
                    attestation()));
            var toOtherTeam = recorded(persons.bind(otherTeam, AUTHORITY, subject, name, MEMBERSHIPS, List.of(),
                    attestation()));
            var missing = recorded(persons.bind(pseudonyms.next(), AUTHORITY, subject, name, MEMBERSHIPS, List.of(),
                    attestation()));

            assertAll(
                    () -> assertEquals(DirectoryOutcome.NOT_BINDABLE, toBound.outcome(), "a bound entry"),
                    () -> assertEquals(GitPersonDirectory.NOT_BINDABLE_DETAIL, toBound.detail(), "the detail"),
                    () -> assertEquals(DirectoryOutcome.NOT_BINDABLE, toOtherTeam.outcome(),
                            "an entry without a matching membership"),
                    () -> assertEquals(new DirectoryResult.PassedOn(new StoreResult.PassedOn(GitOutcome.NOT_FOUND)),
                            missing.outcome(), "a missing entry"),
                    () -> assertEquals(DirectoryOutcome.ENTRY_REQUIRED, persons.login(AUTHORITY, subject).outcome(),
                            "the pair stays without an entry"),
                    () -> assertEquals(tip, mainCommit(remote.repository()).getId(), "nothing pushed"));
            assertNotDisclosed(remote.repository(), name, subject, hash(subject), hash(otherSubject));
        }
    }

    @Test
    @DisplayName("GDR-DIR-3: a bind that writes logs PERSON_SAVED, the same bind on a stale instance writes and logs nothing")
    void shouldLogPersonSavedOnlyForWrittenCommit(@Remote LocalRemote remote) throws Exception {
        String chosen = new Pseudonyms().next();
        commitOnMain(remote.repository(), Map.of(path(chosen), unbound(word())));
        var alias = word();
        var first = directoryOf(alias);
        var stale = directoryOf(alias);
        String subject = word();
        String name = word();

        try (var one = attached(remote, alias, first); var two = attached(remote, alias, stale)) {
            var bound = recorded(first.bind(chosen, AUTHORITY, subject, name, MEMBERSHIPS, List.of(), attestation()));
            ObjectId tip = mainCommit(remote.repository()).getId();
            LogAsserts.assertLogMessagePresentContaining(TestLogLevel.INFO, PERSON_SAVED + " Saved by bind");
            LogAsserts.assertLogMessagePresentContaining(TestLogLevel.INFO, "the entry of " + chosen);
            TestLoggerFactory.getTestHandler().clearRecords();

            var again = recorded(stale.bind(chosen, AUTHORITY, subject, name, MEMBERSHIPS, List.of(), attestation()));

            assertAll(
                    () -> assertEquals(chosen, value(bound), "bound"),
                    () -> assertEquals(chosen, value(again), "the stale instance resolves to the bound entry"),
                    () -> assertEquals(tip, mainCommit(remote.repository()).getId(), "nothing pushed"),
                    () -> LogAsserts.assertNoLogMessagePresent(TestLogLevel.INFO, PERSON_SAVED));
            assertNotDisclosed(remote.repository(), name, subject, hash(subject));
        }
    }

    @Test
    @DisplayName("GDR-DIR-3: a create or bind whose entry would exceed the reader's bound is MALFORMED and writes nothing")
    void shouldRefuseEntryBeyondTheReaderBound(@Remote LocalRemote remote) throws Exception {
        String chosen = new Pseudonyms().next();
        String prefilled = word();
        String unboundEntry = unbound(prefilled);
        ObjectId tip = commitOnMain(remote.repository(), Map.of(path(chosen), unboundEntry));
        var alias = word();
        var persons = directoryOf(alias);
        String subject = word();
        String otherSubject = word();
        String oversizedName = word() + "n".repeat(DirectoryYaml.MAX_FILE_BYTES);
        Set<Membership> oversizedMemberships = Set.of(new Membership(TEAM, ROLE),
                new Membership(TEAM, "r".repeat(DirectoryYaml.MAX_FILE_BYTES)));

        try (var ignored = attached(remote, alias, persons)) {
            recorded(persons.login(AUTHORITY, subject));
            var created = recorded(persons.create(AUTHORITY, subject, oversizedName, MEMBERSHIPS, List.of(),
                    attestation()));
            var bound = recorded(persons.bind(chosen, AUTHORITY, otherSubject, word(), oversizedMemberships,
                    List.of(), attestation()));

            assertAll(
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.MALFORMED), created.outcome(),
                            "an oversized name"),
                    () -> assertEquals(GitPersonDirectory.ENTRY_TOO_LARGE, created.detail(), "the detail"),
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.MALFORMED), bound.outcome(),
                            "an oversized membership"),
                    () -> assertEquals(GitPersonDirectory.ENTRY_TOO_LARGE, bound.detail(), "the detail of the bind"),
                    () -> assertEquals(tip, mainCommit(remote.repository()).getId(), "nothing pushed"),
                    () -> assertEquals(unboundEntry, fileOnMain(remote.repository(), path(chosen)).orElse(""),
                            "the unbound entry is unchanged"),
                    () -> assertEquals(member(chosen, prefilled, MEMBERSHIPS),
                            value(persons.entry(chosen)), "and stays readable"),
                    () -> assertEquals(DirectoryOutcome.ENTRY_REQUIRED, persons.login(AUTHORITY, subject).outcome(),
                            "the pair stays without an entry"));
            assertNotDisclosed(remote.repository(), oversizedName, subject, hash(subject), otherSubject,
                    hash(otherSubject));
        }
    }

    @Test
    @DisplayName("GDR-DIR-3: concurrent first logins of one identity on two instances yield exactly one entry, to which both resolve")
    void shouldCreateOneEntryForConcurrentFirstLogins(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), Map.of("README.md", word()));
        var alias = word();
        var first = directoryOf(alias);
        var second = directoryOf(alias);
        String subject = word();
        String name = word();

        try (var one = attached(remote, alias, first); var two = attached(remote, alias, second)) {
            var firstAttestation = attestation();
            var secondAttestation = attestation();
            recorded(first.login(AUTHORITY, subject));
            recorded(second.login(AUTHORITY, subject));
            List<DirectoryResult<String>> created = concurrently(
                    () -> first.create(AUTHORITY, subject, name, MEMBERSHIPS, List.of(), firstAttestation),
                    () -> second.create(AUTHORITY, subject, name, MEMBERSHIPS, List.of(), secondAttestation));
            created.forEach(this::recorded);
            String winner = value(created.getFirst());
            List<String> files = entryFiles(remote.repository());

            assertAll(
                    () -> assertEquals(winner, value(created.get(1)), "both resolve to one pseudonym"),
                    () -> assertEquals(List.of(path(winner)), files, "exactly one entry"),
                    () -> assertInstanceOf(PersonEntry.Member.class, value(first.entry(winner)),
                            "the first instance resolves it"),
                    () -> assertInstanceOf(PersonEntry.Member.class, value(second.entry(winner)),
                            "the second instance resolves it"),
                    () -> assertEquals(winner, value(first.login(AUTHORITY, subject)), "the first logs in"),
                    () -> assertEquals(winner, value(second.login(AUTHORITY, subject)), "the second logs in"));
            assertNotDisclosed(remote.repository(), name, subject, hash(subject));
        }
    }

    @Test
    @DisplayName("GDR-DIR-3: concurrent binds of one entry on two instances yield one bound entry and one NOT_BINDABLE")
    void shouldBindOnceForConcurrentBinds(@Remote LocalRemote remote) throws Exception {
        String chosen = new Pseudonyms().next();
        commitOnMain(remote.repository(), Map.of(path(chosen), unbound(word())));
        var alias = word();
        var first = directoryOf(alias);
        var second = directoryOf(alias);
        String firstSubject = word();
        String secondSubject = word();

        try (var one = attached(remote, alias, first); var two = attached(remote, alias, second)) {
            var firstAttestation = attestation();
            var secondAttestation = attestation();
            String firstName = word();
            String secondName = word();
            List<DirectoryResult<String>> bound = concurrently(
                    () -> first.bind(chosen, AUTHORITY, firstSubject, firstName, MEMBERSHIPS, List.of(),
                            firstAttestation),
                    () -> second.bind(chosen, AUTHORITY, secondSubject, secondName, MEMBERSHIPS, List.of(),
                            secondAttestation));
            bound.forEach(this::recorded);
            long succeeded = bound.stream().filter(DirectoryResult::isOk).count();
            @Nullable DirectoryResult<String> refused = bound.stream().filter(result -> !result.isOk()).findFirst()
                    .orElse(null);
            String winningSubject = bound.getFirst().isOk() ? firstSubject : secondSubject;
            String file = fileOnMain(remote.repository(), path(chosen)).orElse("");

            assertAll(
                    () -> assertEquals(1, succeeded, () -> "exactly one bind succeeds: " + bound),
                    () -> assertEquals(DirectoryOutcome.NOT_BINDABLE, refused == null ? null : refused.outcome(),
                            "the other is not bindable"),
                    () -> assertEquals(chosen, bound.stream().filter(DirectoryResult::isOk).findFirst()
                            .map(DirectoryResult::value).orElse(null), "bound to the chosen entry"),
                    () -> assertTrue(file.contains("subject-hash: \"" + hash(winningSubject) + "\""),
                            "the entry holds the subject hash of the successful bind"),
                    () -> assertEquals(List.of(path(chosen)), entryFiles(remote.repository()), "no other entry"));
            assertNotDisclosed(remote.repository(), firstSubject, secondSubject, hash(firstSubject),
                    hash(secondSubject));
        }
    }

    @Test
    @DisplayName("GDR-DIR-3: an interrupted first login leaves no commit, and after drop the pair gets a new pseudonym only through login")
    void shouldLeaveNothingForInterruptedFirstLogin(@Remote LocalRemote remote) throws Exception {
        ObjectId tip = commitOnMain(remote.repository(), Map.of("README.md", word()));
        var alias = word();
        var persons = directoryOf(alias);
        String subject = word();

        try (var ignored = attached(remote, alias, persons)) {
            String held = heldAfterLogin(persons, subject);

            boolean dropped = value(persons.drop(AUTHORITY, subject));
            var resolvedAfterDrop = persons.pseudonym(AUTHORITY, subject);
            details.add(String.valueOf(resolvedAfterDrop.detail()));
            var afterDrop = recorded(persons.create(AUTHORITY, subject, word(), MEMBERSHIPS, List.of(),
                    attestation()));
            ObjectId afterRefusedCreate = mainCommit(remote.repository()).getId();
            String next = heldAfterLogin(persons, subject);

            assertAll(
                    () -> assertEquals(tip, afterRefusedCreate, "no commit on the remote"),
                    () -> assertTrue(dropped, "the held pseudonym is dropped"),
                    () -> assertEquals(StoreOutcome.REFUSED, resolvedAfterDrop.outcome(),
                            "after the drop the pair resolves to no pseudonym"),
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.REFUSED), afterDrop.outcome(),
                            "no create without a login"),
                    () -> assertEquals(GitPersonDirectory.NO_LOGIN, afterDrop.detail(), "the fixed detail"),
                    () -> assertNotEquals(held, next, "a new pseudonym after the next login"),
                    () -> assertEquals(new StoreResult.PassedOn(GitOutcome.NOT_FOUND), persons.entry(held).outcome(),
                            "no entry under the held pseudonym"));
            assertNotDisclosed(remote.repository(), subject, hash(subject));
        }
    }
}
