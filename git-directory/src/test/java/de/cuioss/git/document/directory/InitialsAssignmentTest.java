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
import static de.cuioss.git.document.directory.DirectoryFixtures.value;
import static de.cuioss.git.document.directory.DirectoryFixtures.word;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.AbstractSet;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;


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
import de.cuioss.test.juli.junit5.EnableTestLogger;
import org.eclipse.jgit.lib.ObjectId;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * GDR-DIR-18: the unique initials of the person entries of the directory {@code git}, assigned and changed through a
 * real {@code StoreWriter} of the persons' repository over a {@code git-testing} local remote: persons with colliding
 * names each get distinct initials, which stay when later persons are added, also when two instances save at once; the
 * fallback order once the 2 letters of one first letter, or all 2 letters, are taken; the growth of the length up to 6
 * when a length is used up; the refusal of a chosen value another current member holds or that is not of the form,
 * also one another instance gave a member meanwhile, refused on the tip; the refusal on the tip of an entry deleted and
 * of an author no longer bound since the check before the save; the initials an erasure frees; and the initials a
 * hand-written entry without them gets at its next attested write.
 * <p>
 * Every write is authored by an administrator bound to an entry of its own ({@link DirectoryFixtures#boundAdministrator}),
 * which holds initials itself: they are read from the directory and left out of every expected sequence, so the
 * assertions hold whatever generated name the administrator has.
 */
@EnableGeneratorController
@EnableTestLogger(rootLevel = TestLogLevel.INFO)
@DisplayName("Assignment of initials: GDR-DIR-18")
class InitialsAssignmentTest {

    private static final String AUTHORITY = "https://idp.example";
    private static final String TEAM = "catalogs/team/payments";
    private static final String ROLE = "catalogs/role/security-champion";
    private static final Set<Membership> MEMBERSHIPS = Set.of(new Membership(TEAM, ROLE));
    private static final Set<Membership> CHANGED = Set.of(new Membership(TEAM, "catalogs/role/reviewer"));
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 1);

    /** A colliding name: rule 1 gives AL, rule 2 AVE (A D A L O V E L A C E, the middle at index 5). */
    private static final String ADA = "Ada Lovelace";

    /** A colliding name: rule 1 gives QQ, rule 2 QIK (Q U E N T I N Q U A R K, the middle at index 5). */
    private static final String QUENTIN = "Quentin Quark";

    /** The letters A to Z. */
    private static final String ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ";

    @TempDir
    Path temp;

    private static String path(String pseudonym) {
        return PersonIndex.PERSONS + pseudonym + ".yaml";
    }

    /** The directory of the persons' repository of the alias, unattached, today being {@link #TODAY}. */
    private static GitPersonDirectory directoryOf(String alias) {
        return value(GitPersonDirectory.from(tree(directory(alias), GitPersonDirectory.PROVIDER_ID),
                new Pseudonyms()::next, () -> {
                }, Clock.fixed(TODAY.atStartOfDay().toInstant(ZoneOffset.UTC), ZoneOffset.UTC)));
    }

    /** Opens a clone of the persons' repository and attaches the directory to it. */
    private DirectoryFixtures.Opened attached(LocalRemote remote, String alias, GitPersonDirectory persons) {
        var opened = openPersons(remote, alias, tree(directory(alias), GitPersonDirectory.PROVIDER_ID), temp,
                persons);
        value(persons.attach(opened.writer(), opened.repository(), catalogs(opened)));
        return opened;
    }

    /** The content of a hand-written unbound entry holding the membership of the test and the given initials. */
    private static String handWritten(String name, String initials) {
        return "name: " + name + "\nmemberships:\n  - team: " + TEAM + "\n    role: " + ROLE + "\ninitials: "
                + initials + "\nsince: 2026-11-17\n";
    }

    /** The content of a hand-written unbound entry holding the membership of the test and no initials. */
    private static String withoutInitials(String name) {
        return "name: " + name + "\nmemberships:\n  - team: " + TEAM + "\n    role: " + ROLE
                + "\nsince: 2026-11-17\n";
    }

    /** The initials an entry of the directory holds, failing the test when it holds none. */
    private static String initialsOf(GitPersonDirectory persons, String pseudonym) {
        var entry = assertInstanceOf(PersonEntry.Member.class, value(persons.entry(pseudonym)));
        return Objects.requireNonNull(entry.initials(), () -> "the entry holds initials: " + pseudonym);
    }

    /** The initials of the administrator's own entry. */
    private static String initialsOfAdministrator(GitPersonDirectory persons, Caller administrator) {
        return initialsOf(persons, value(persons.pseudonym(administrator.authority(), administrator.subject())));
    }

    /**
     * Every 2 letters in the order of rule 3 for a name starting with a letter: the row of that letter, then the row of
     * every other letter, each in A-Z order.
     */
    private static List<String> twoLetters(char first) {
        List<String> order = new ArrayList<>();
        for (int second = 0; second < ALPHABET.length(); second++) {
            order.add("" + first + ALPHABET.charAt(second));
        }
        for (int row = 0; row < ALPHABET.length(); row++) {
            if (ALPHABET.charAt(row) != first) {
                for (int second = 0; second < ALPHABET.length(); second++) {
                    order.add("" + ALPHABET.charAt(row) + ALPHABET.charAt(second));
                }
            }
        }
        return order;
    }

    /**
     * The initials a number of persons of one name get one after another: the first candidates of the order, without
     * repetitions, that the given values do not hold.
     */
    private static List<String> expected(List<String> candidates, Set<String> taken, int count) {
        return candidates.stream().distinct().filter(candidate -> !taken.contains(candidate)).limit(count).toList();
    }

    /** Saves a number of prefilled entries of one name and returns their pseudonyms in the order of the saves. */
    private static List<String> saveAll(GitPersonDirectory persons, Caller administrator, String name, int count) {
        List<String> pseudonyms = new ArrayList<>();
        for (int index = 0; index < count; index++) {
            pseudonyms.add(value(persons.saveUnbound(administrator, attestation(), name, MEMBERSHIPS, List.of())));
        }
        return pseudonyms;
    }

    /** Every value of A-Z shorter than the length is taken, and every value of the given set. */
    private static Set<String> everyShorterThan(int length, Set<String> alsoTaken) {
        return new AbstractSet<>() {
            @Override
            public boolean contains(Object value) {
                return value instanceof String text && (text.length() < length || alsoTaken.contains(text));
            }

            @Override
            public Iterator<String> iterator() {
                throw new UnsupportedOperationException("the assignment only asks contains");
            }

            @Override
            public int size() {
                throw new UnsupportedOperationException("the assignment only asks contains");
            }
        };
    }

    @Test
    @DisplayName("GDR-DIR-18: persons with colliding names each get distinct initials, which stay when later persons are added")
    void shouldAssignDistinctInitialsToCollidingNames(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), Map.of("README.md", word()));
        var alias = word();
        var persons = directoryOf(alias);

        try (var ignored = attached(remote, alias, persons)) {
            var administrator = boundAdministrator(persons, AUTHORITY);
            String administratorInitials = initialsOfAdministrator(persons, administrator);
            List<String> candidates = Stream.concat(Stream.of("AL", "AVE"), twoLetters('A').stream()).toList();

            List<String> first = saveAll(persons, administrator, ADA, 4);
            Map<String, String> before = new LinkedHashMap<>();
            first.forEach(pseudonym -> before.put(pseudonym, initialsOf(persons, pseudonym)));
            List<String> later = saveAll(persons, administrator, ADA, 3);
            Map<String, String> after = new LinkedHashMap<>();
            first.forEach(pseudonym -> after.put(pseudonym, initialsOf(persons, pseudonym)));
            List<String> all = Stream.concat(first.stream(), later.stream())
                    .map(pseudonym -> initialsOf(persons, pseudonym)).toList();

            assertAll(
                    () -> assertEquals(expected(candidates, Set.of(administratorInitials), 7), all,
                            "rule 1, rule 2, then the row of A, the administrator's initials left out"),
                    () -> assertEquals(7, new HashSet<>(all).size(), "every person holds distinct initials"),
                    () -> assertTrue(all.stream().noneMatch(administratorInitials::equals),
                            "none holds the administrator's"),
                    () -> assertEquals(before, after, "the initials stay when later persons are added"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-18: two instances saving colliding names at once end with distinct initials, the later assigned anew on the tip")
    void shouldAssignAnewOnTheTipWhenTakenMeanwhile(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), Map.of("README.md", word()));
        var alias = word();
        var one = directoryOf(alias);
        var two = directoryOf(alias);

        try (var first = attached(remote, alias, one); var second = attached(remote, alias, two)) {
            var administrator = boundAdministrator(one, AUTHORITY);
            value(second.writer().fetch());
            String administratorInitials = initialsOfAdministrator(two, administrator);

            String savedFirst = value(one.saveUnbound(administrator, attestation(), ADA, MEMBERSHIPS, List.of()));
            // the second instance has not read the first save: it assigns before the save what the first one took
            String savedSecond = value(two.saveUnbound(administrator, attestation(), ADA, MEMBERSHIPS, List.of()));
            String initialsFirst = initialsOf(two, savedFirst);
            String initialsSecond = initialsOf(two, savedSecond);
            String file = fileOnMain(remote.repository(), path(savedSecond)).orElse("");

            assertAll(
                    () -> assertEquals(expected(List.of("AL", "AVE", "AA", "AB"), Set.of(administratorInitials), 2),
                            List.of(initialsFirst, initialsSecond), "the later save takes the next candidate"),
                    () -> assertTrue(file.contains("initials: \"" + initialsSecond + "\""),
                            "the entry file holds the initials assigned on the tip"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-18: when the 2 letters of the first letter are taken, the order is rule 1, rule 2, then the 2 letters of the other rows")
    void shouldFallBackToOtherRowsWhenTheFirstLetterIsUsedUp(@Remote LocalRemote remote) throws Exception {
        var pseudonyms = new Pseudonyms();
        Map<String, String> files = new HashMap<>();
        Set<String> handWritten = new HashSet<>();
        for (int second = 0; second < ALPHABET.length(); second++) {
            String initials = "Q" + ALPHABET.charAt(second);
            if (!"QQ".equals(initials)) {
                files.put(path(pseudonyms.next()), handWritten(word(), initials));
                handWritten.add(initials);
            }
        }
        commitOnMain(remote.repository(), files);
        var alias = word();
        var persons = directoryOf(alias);

        try (var ignored = attached(remote, alias, persons)) {
            var administrator = boundAdministrator(persons, AUTHORITY);
            Set<String> taken = new HashSet<>(handWritten);
            taken.add(initialsOfAdministrator(persons, administrator));
            List<String> candidates = Stream.concat(Stream.of("QQ", "QIK"), twoLetters('Q').stream()).toList();

            List<String> assigned = saveAll(persons, administrator, QUENTIN, 4).stream()
                    .map(pseudonym -> initialsOf(persons, pseudonym)).toList();

            assertAll(
                    () -> assertEquals(expected(candidates, taken, 4), assigned,
                            "QQ by rule 1, QIK by rule 2, then the row of A by rule 3"),
                    () -> assertTrue(assigned.stream().noneMatch(handWritten::contains),
                            "no initials a hand-written entry holds"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-18: when every 2 letters are taken, the order is rule 1, rule 2, then 3 letters by rule 4")
    void shouldGrowToThreeLettersWhenEveryTwoLettersAreTaken(@Remote LocalRemote remote) throws Exception {
        var pseudonyms = new Pseudonyms();
        Map<String, String> files = new HashMap<>();
        for (String initials : twoLetters('A')) {
            if (!"QQ".equals(initials)) {
                files.put(path(pseudonyms.next()), handWritten(word(), initials));
            }
        }
        commitOnMain(remote.repository(), files);
        var alias = word();
        var persons = directoryOf(alias);

        try (var ignored = attached(remote, alias, persons)) {
            var administrator = boundAdministrator(persons, AUTHORITY);
            String administratorInitials = initialsOfAdministrator(persons, administrator);

            List<String> assigned = saveAll(persons, administrator, QUENTIN, 4).stream()
                    .map(pseudonym -> initialsOf(persons, pseudonym)).toList();

            assertEquals(expected(List.of("QQ", "QIK", "QAA", "QAB", "QAC", "QAD"), Set.of(administratorInitials), 4),
                    assigned, "QQ by rule 1, QIK by rule 2, no 2 letters by rule 3, then any 3 letters of Q by rule 4");
        }
    }

    @Test
    @DisplayName("GDR-DIR-18: colliding names grow from 2 letters up to 6 when every shorter length is used up")
    void shouldGrowUpToSixLettersWhenALengthIsUsedUp() {
        String pseudonym = new Pseudonyms().next();
        Map<Integer, List<String>> byLength = new LinkedHashMap<>();
        for (int length = Initials.MIN_LENGTH; length <= Initials.MAX_LENGTH; length++) {
            // the index holds fewer entries than the combinations of 3 letters, so a set of taken values stands in, and
            // the reduced domain of the letters A and B asks a few combinations of each shorter length instead of
            // millions; the combinations starting with A come first in either domain, so the candidates are the same
            Set<String> assigned = new HashSet<>();
            List<String> colliding = new ArrayList<>();
            for (int person = 0; person < 2; person++) {
                String initials = Initials.assign(ADA, pseudonym, length == Initials.MIN_LENGTH ? assigned
                        : everyShorterThan(length, assigned), "AB", Initials.MAX_LENGTH);
                assigned.add(initials);
                colliding.add(initials);
            }
            byLength.put(length, colliding);
        }

        assertEquals(Map.of(
                        2, List.of("AL", "AVE"),
                        3, List.of("AVE", "AAA"),
                        4, List.of("ALEE", "AAAA"),
                        5, List.of("AAVLE", "AAAAA"),
                        6, List.of("AAOEAE", "AAAAAA")), byLength,
                "2 letters first; with every shorter length taken, the spread over the name, then any letters");
    }

    @Test
    @DisplayName("GDR-DIR-18: a change to initials another current member holds, or of the wrong form, is refused and writes nothing")
    void shouldRefuseChangeToTakenInitials(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), Map.of("README.md", word()));
        var alias = word();
        var persons = directoryOf(alias);

        try (var ignored = attached(remote, alias, persons)) {
            var administrator = boundAdministrator(persons, AUTHORITY);
            String administratorInitials = initialsOfAdministrator(persons, administrator);
            String ada = value(persons.saveUnbound(administrator, attestation(), ADA, MEMBERSHIPS, List.of()));
            String grace = value(persons.saveUnbound(administrator, attestation(), "Grace Hopper", MEMBERSHIPS,
                    List.of()));
            String adaInitials = initialsOf(persons, ada);
            String graceInitials = initialsOf(persons, grace);
            ObjectId tip = mainCommit(remote.repository()).getId();

            var takenByAda = persons.saveInitials(administrator, attestation(), grace, adaInitials);
            var takenByAdministrator = persons.saveInitials(administrator, attestation(), grace,
                    administratorInitials);
            var malformed = persons.saveInitials(administrator, attestation(), grace, "gh");
            var tooLong = persons.saveInitials(administrator, attestation(), grace, "GRACEHO");
            ObjectId afterRefusals = mainCommit(remote.repository()).getId();
            String afterRefusalsInitials = initialsOf(persons, grace);
            var unchanged = persons.saveInitials(administrator, attestation(), grace, graceInitials);
            ObjectId afterUnchanged = mainCommit(remote.repository()).getId();
            var chosen = persons.saveInitials(administrator, attestation(), grace, "GMH");

            assertAll(
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.REFUSED), takenByAda.outcome(),
                            "held by another member"),
                    () -> assertEquals(GitPersonDirectory.INITIALS_TAKEN_DETAIL, takenByAda.detail(), "the detail"),
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.REFUSED),
                            takenByAdministrator.outcome(), "held by the administrator"),
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.MALFORMED), malformed.outcome(),
                            "lower case"),
                    () -> assertEquals(Initials.MALFORMED, malformed.detail(), "the detail"),
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.MALFORMED), tooLong.outcome(),
                            "7 letters"),
                    () -> assertEquals(tip, afterRefusals, "nothing pushed"),
                    () -> assertEquals(graceInitials, afterRefusalsInitials, "the entry keeps its initials"),
                    () -> assertEquals(grace, value(unchanged), "setting the held initials is OK"),
                    () -> assertEquals(tip, afterUnchanged, "and writes no commit"),
                    () -> assertEquals(grace, value(chosen), () -> "a free value is saved: " + chosen.detail()),
                    () -> assertEquals("GMH", initialsOf(persons, grace), "and read back"),
                    () -> assertEquals(adaInitials, initialsOf(persons, ada), "the other entry is unchanged"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-18: a change to initials another instance gave another member meanwhile is refused on the tip and writes nothing")
    void shouldRefuseInitialsTakenMeanwhileOnTheTip(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), Map.of("README.md", word()));
        var alias = word();
        var one = directoryOf(alias);
        var two = directoryOf(alias);

        try (var first = attached(remote, alias, one); var second = attached(remote, alias, two)) {
            var administrator = boundAdministrator(one, AUTHORITY);
            String ada = value(one.saveUnbound(administrator, attestation(), ADA, MEMBERSHIPS, List.of()));
            String grace = value(one.saveUnbound(administrator, attestation(), "Grace Hopper", MEMBERSHIPS,
                    List.of()));
            value(second.writer().fetch());
            String graceInitials = initialsOf(two, grace);
            // three letters, which neither an assignment of these names nor the administrator's holds
            value(one.saveInitials(administrator, attestation(), ada, "QZX"));
            ObjectId tip = mainCommit(remote.repository()).getId();

            // the second instance has not read the change: its check before the save finds the value free
            var refused = two.saveInitials(administrator, attestation(), grace, "QZX");

            assertAll(
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.REFUSED), refused.outcome(),
                            () -> "taken on the tip: " + refused.detail()),
                    () -> assertEquals(GitPersonDirectory.INITIALS_TAKEN_DETAIL, refused.detail(), "the detail"),
                    () -> assertEquals(tip, mainCommit(remote.repository()).getId(), "nothing pushed"),
                    () -> assertEquals(graceInitials, initialsOf(two, grace), "the entry keeps its initials"),
                    () -> assertEquals("QZX", initialsOf(two, ada), "the other member holds the value"));
        }
    }

    @Test
    // the signing key source runs in the window after the first attempt ran its step and before its push and moves
    // main, so the push is refused and the second attempt runs the step on the changed tip
    @DisplayName("GDR-DIR-18: saveInitials refuses on the tip of an attempt an entry deleted and an author no longer bound since the check before the save, and writes nothing")
    void shouldRefuseSaveInitialsOnTheTipOfAnAttempt(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), Map.of("README.md", word()));
        var alias = word();
        var persons = directoryOf(alias);
        AtomicReference<Runnable> beforeSign = new AtomicReference<>(() -> {
        });
        AtomicReference<ObjectId> moved = new AtomicReference<>();

        try (var opened = openPersons(remote, alias, tree(directory(alias), GitPersonDirectory.PROVIDER_ID), temp,
                     persons, hookedSigning(beforeSign))) {
            value(persons.attach(opened.writer(), opened.repository(), catalogs(opened)));
            var administrator = boundAdministrator(persons, AUTHORITY);
            String administratorPath = path(value(persons.pseudonym(administrator.authority(),
                    administrator.subject())));
            String deleted = value(persons.saveUnbound(administrator, attestation(), ADA, MEMBERSHIPS, List.of()));
            String kept = value(persons.saveUnbound(administrator, attestation(), QUENTIN, MEMBERSHIPS, List.of()));
            String keptInitials = initialsOf(persons, kept);

            beforeSign.set(DirectoryFixtures.changingMain(remote.repository(), files -> files.remove(path(deleted)),
                    moved));
            var ofDeleted = persons.saveInitials(administrator, attestation(), deleted, "QZX");
            ObjectId afterDeleted = mainCommit(remote.repository()).getId();
            ObjectId deletedMove = moved.get();
            beforeSign.set(DirectoryFixtures.changingMain(remote.repository(),
                    files -> files.remove(administratorPath), moved));
            var byUnboundAuthor = persons.saveInitials(administrator, attestation(), kept, "QZX");
            ObjectId afterAuthor = mainCommit(remote.repository()).getId();

            assertAll(
                    () -> assertEquals(new DirectoryResult.PassedOn(new StoreResult.PassedOn(GitOutcome.NOT_FOUND)),
                            ofDeleted.outcome(), () -> "the entry is deleted meanwhile: " + ofDeleted.detail()),
                    () -> assertEquals(GitPersonDirectory.NO_ENTRY, ofDeleted.detail(), "the detail"),
                    () -> assertEquals(deletedMove, afterDeleted, "nothing pushed after the move"),
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.REFUSED), byUnboundAuthor.outcome(),
                            () -> "the author's entry is deleted meanwhile: " + byUnboundAuthor.detail()),
                    () -> assertEquals(GitPersonDirectory.AUTHOR_NOT_BOUND_DETAIL, byUnboundAuthor.detail(),
                            "the detail"),
                    () -> assertEquals(moved.get(), afterAuthor, "nothing pushed after the move"),
                    () -> assertEquals(keptInitials, initialsOf(persons, kept), "the kept entry keeps its initials"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-18, GDR-DIR-6: an erasure frees the initials of the erased entry for the next assignment and a chosen value")
    void shouldFreeInitialsOnErasure(@Remote LocalRemote remote) throws Exception {
        var pseudonyms = new Pseudonyms();
        String erasedAda = pseudonyms.next();
        String erasedGrace = pseudonyms.next();
        Map<String, String> files = new HashMap<>();
        files.put(path(erasedAda), "subject-hash: " + value(SubjectHash.of(AUTHORITY, word()))
                + "\nconfirmed: 2026-11-18\n" + handWritten(word(), "AL"));
        files.put(path(erasedGrace), "subject-hash: " + value(SubjectHash.of(AUTHORITY, word()))
                + "\nconfirmed: 2026-11-18\n" + handWritten(word(), "GH"));
        commitOnMain(remote.repository(), files);
        var alias = word();
        var persons = directoryOf(alias);

        try (var ignored = attached(remote, alias, persons)) {
            var administrator = boundAdministrator(persons, AUTHORITY);
            String administratorInitials = initialsOfAdministrator(persons, administrator);
            String whileHeld = value(persons.saveUnbound(administrator, attestation(), ADA, MEMBERSHIPS, List.of()));
            String whileHeldInitials = initialsOf(persons, whileHeld);
            var refusedWhileHeld = persons.saveInitials(administrator, attestation(), whileHeld, "GH");

            value(persons.erase(erasedAda, administrator, attestation()));
            value(persons.erase(erasedGrace, administrator, attestation()));
            String afterErasure = value(persons.saveUnbound(administrator, attestation(), ADA, MEMBERSHIPS,
                    List.of()));
            var chosenAfterErasure = persons.saveInitials(administrator, attestation(), whileHeld, "GH");

            assertAll(
                    () -> assertEquals(expected(List.of("AL", "AVE", "AA", "AB"),
                                    Set.of("AL", "GH", administratorInitials), 1).getFirst(), whileHeldInitials,
                            "while an entry holds AL, the next candidate"),
                    () -> assertEquals(GitPersonDirectory.INITIALS_TAKEN_DETAIL, refusedWhileHeld.detail(),
                            "GH cannot be chosen while held"),
                    () -> assertEquals("AL", initialsOf(persons, afterErasure),
                            "after the erasure AL is assigned again"),
                    () -> assertTrue(chosenAfterErasure.isOk(),
                            () -> "after the erasure GH may be chosen: " + chosenAfterErasure.detail()),
                    () -> assertEquals("GH", initialsOf(persons, whileHeld), "and is held"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-18: a hand-written entry without initials gets them at its next attested write; one that holds them keeps them")
    void shouldAssignInitialsToHandWrittenEntryAtNextWrite(@Remote LocalRemote remote) throws Exception {
        var pseudonyms = new Pseudonyms();
        String holder = pseudonyms.next();
        String without = pseudonyms.next();
        String keeping = pseudonyms.next();
        Map<String, String> files = new HashMap<>();
        files.put(path(holder), handWritten(word(), "AL"));
        files.put(path(without), withoutInitials(ADA));
        files.put(path(keeping), handWritten(word(), "XYZ"));
        commitOnMain(remote.repository(), files);
        var alias = word();
        var persons = directoryOf(alias);

        try (var ignored = attached(remote, alias, persons)) {
            var administrator = boundAdministrator(persons, AUTHORITY);
            String administratorInitials = initialsOfAdministrator(persons, administrator);
            var beforeWrite = assertInstanceOf(PersonEntry.Member.class, value(persons.entry(without)));

            var saved = persons.save(administrator, attestation(), member(without, ADA, CHANGED));
            var keptOnSave = persons.save(administrator, attestation(), member(keeping, ADA, CHANGED));
            String file = fileOnMain(remote.repository(), path(without)).orElse("");
            String expectedInitials = expected(List.of("AL", "AVE", "AA", "AB"),
                    Set.of("AL", administratorInitials), 1).getFirst();

            assertAll(
                    () -> assertNull(beforeWrite.initials(), "the hand-written entry reads without initials"),
                    () -> assertEquals(expectedInitials, value(saved).initials(),
                            () -> "the write lands and returns the entry with the initials it wrote: " + saved.detail()),
                    () -> assertEquals(expectedInitials, initialsOf(persons, without),
                            "it gets initials at the write, AL being held by another entry"),
                    () -> assertTrue(file.contains("initials: \"" + expectedInitials + "\""), "in its entry file"),
                    () -> assertTrue(keptOnSave.isOk(), () -> "the second write lands: " + keptOnSave.detail()),
                    () -> assertEquals("XYZ", initialsOf(persons, keeping),
                            "an entry that holds initials keeps them, also under a new name"),
                    () -> assertEquals("AL", initialsOf(persons, holder), "the holder is unchanged"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-18: setting the initials a hand-written entry holds unquoted is OK, keeps the file byte for byte and writes no commit")
    void shouldWriteNoCommitForTheInitialsAHandWrittenEntryHolds(@Remote LocalRemote remote) throws Exception {
        String pseudonym = new Pseudonyms().next();
        // every value plain, none in the double-quoted form the module writes
        String written = handWritten(word(), "XYZ");
        commitOnMain(remote.repository(), Map.of(path(pseudonym), written));
        var alias = word();
        var persons = directoryOf(alias);

        try (var ignored = attached(remote, alias, persons)) {
            var administrator = boundAdministrator(persons, AUTHORITY);
            ObjectId tip = mainCommit(remote.repository()).getId();

            var unchanged = persons.saveInitials(administrator, attestation(), pseudonym, "XYZ");

            assertAll(
                    () -> assertEquals(pseudonym, value(unchanged),
                            () -> "setting the held initials is OK: " + unchanged.detail()),
                    () -> assertEquals(tip, mainCommit(remote.repository()).getId(), "no commit written"),
                    () -> assertEquals(written, fileOnMain(remote.repository(), path(pseudonym)).orElse(""),
                            "the file is unchanged, its values unquoted"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-18: a change to initials only an entry file that is a symbolic link holds is saved, not refused on the tip, as the published index reads no link")
    void shouldSaveInitialsOnlyASymbolicLinkEntryHolds(@Remote LocalRemote remote) throws Exception {
        String link = path(new Pseudonyms().next());
        commitOnMain(remote.repository(), Map.of(link, handWritten(word(), "QZX")), Set.of(link));
        var alias = word();
        var persons = directoryOf(alias);

        try (var ignored = attached(remote, alias, persons)) {
            var administrator = boundAdministrator(persons, AUTHORITY);
            String grace = value(persons.saveUnbound(administrator, attestation(), "Grace Hopper", MEMBERSHIPS,
                    List.of()));

            var chosen = persons.saveInitials(administrator, attestation(), grace, "QZX");

            assertAll(
                    () -> assertTrue(chosen.isOk(),
                            () -> "saved, not refused: " + chosen.outcome() + " " + chosen.detail()),
                    () -> assertEquals("QZX", initialsOf(persons, grace), "and held"));
        }
    }
}
