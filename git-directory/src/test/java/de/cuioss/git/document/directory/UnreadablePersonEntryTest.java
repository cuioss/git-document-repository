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
import static de.cuioss.git.document.directory.DirectoryFixtures.changingMain;
import static de.cuioss.git.document.directory.DirectoryFixtures.commitBytesOnMain;
import static de.cuioss.git.document.directory.DirectoryFixtures.directory;
import static de.cuioss.git.document.directory.DirectoryFixtures.filesOnMain;
import static de.cuioss.git.document.directory.DirectoryFixtures.hookedSigning;
import static de.cuioss.git.document.directory.DirectoryFixtures.mainCommit;
import static de.cuioss.git.document.directory.DirectoryFixtures.openPersons;
import static de.cuioss.git.document.directory.DirectoryFixtures.tree;
import static de.cuioss.git.document.directory.DirectoryFixtures.value;
import static de.cuioss.git.document.directory.DirectoryFixtures.word;
import static java.nio.charset.StandardCharsets.ISO_8859_1;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;


import de.cuioss.git.document.store.Membership;
import de.cuioss.git.document.store.PersonEntry;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.TestLoggerFactory;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Repository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * GDR-DIR-3, GDR-DIR-4 and GDR-DIR-6: an entry file that does not read is not a missing entry. The pair whose subject
 * hash the file holds gets no second entry: its {@code login}, {@code create}, {@code bind} and {@code erase} are
 * {@code MALFORMED}, before the save and on the tip of every attempt, and {@code entry} of the pseudonym of the file is
 * no definite {@code NOT_FOUND}. Another person logs in beside it. A file that does not tell whose it is blocks nobody
 * and is logged as such. No detail and no log names a name, a subject or a subject hash (GDR-NFR-3).
 */
@EnableGeneratorController
@EnableTestLogger(rootLevel = TestLogLevel.INFO)
@DisplayName("Unreadable person entry: GDR-DIR-3, GDR-DIR-4, GDR-DIR-6")
class UnreadablePersonEntryTest {

    private static final String AUTHORITY = "https://idp.example";
    private static final String TEAM = "catalogs/team/payments";
    private static final String ROLE = "catalogs/role/security-champion";
    private static final Set<Membership> MEMBERSHIPS = Set.of(new Membership(TEAM, ROLE));
    private static final String OWNER_UNKNOWN = "GIT_DIRECTORY-104";

    @TempDir
    Path temp;

    private final Pseudonyms pseudonyms = new Pseudonyms();

    /** The administrator of the test, whose bound entry every test commits with its files. */
    private final DirectoryFixtures.SeededAdministrator seeded = DirectoryFixtures.SeededAdministrator.of(AUTHORITY);

    /** Runs before the signature of the next commit, so between the check of an attempt and its push. */
    private final AtomicReference<Runnable> beforeSignature = new AtomicReference<>(() -> {
    });

    /** Runs once with the next pseudonym a login draws, so between its look at the index and its second one. */
    private final AtomicReference<Runnable> beforePseudonym = new AtomicReference<>(() -> {
    });

    /** Runs once with the next look at the clock: in a create between its look at the index and its second one. */
    private final AtomicReference<Runnable> beforeClock = new AtomicReference<>(() -> {
    });

    /** The clock of the directory, which runs {@link #beforeClock}. */
    private final class HookedClock extends Clock {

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
            beforeClock.getAndSet(() -> {
            }).run();
            return Instant.parse("2026-12-26T12:00:00Z");
        }
    }

    private String hookedPseudonym() {
        beforePseudonym.getAndSet(() -> {
        }).run();
        return pseudonyms.next();
    }

    /** A directory and the clone it is attached to. */
    private record Attached(GitPersonDirectory persons, DirectoryFixtures.Opened opened) implements AutoCloseable {

        /** Moves {@code main} of the remote by one commit that changes its files, and lets the directory read it. */
        void publish(LocalRemote remote, Consumer<Map<String, byte[]>> edit) {
            changingMain(remote.repository(), edit, new AtomicReference<>()).run();
            value(opened.writer().fetch());
        }

        @Override
        public void close() {
            opened.close();
        }
    }

    private static String path(String pseudonym) {
        return PersonIndex.PERSONS + pseudonym + ".yaml";
    }

    private static String hash(String subject) {
        return value(SubjectHash.of(AUTHORITY, subject));
    }

    private static String unbound(String name) {
        return "name: " + name + "\nmemberships:\n  - team: " + TEAM + "\n    role: " + ROLE
                + "\nsince: 2026-11-17\n";
    }

    private static String bound(String subject, String name) {
        return "subject-hash: " + hash(subject) + "\nconfirmed: 2026-11-18\n" + unbound(name);
    }

    /** Commits the files with the entry of the administrator and attaches a directory to a clone. */
    private Attached attached(LocalRemote remote, Map<String, byte[]> files) throws IOException {
        Map<String, byte[]> all = new TreeMap<>(files);
        all.put(seeded.path(), seeded.content().getBytes(UTF_8));
        commitBytesOnMain(remote.repository(), all);
        var alias = word();
        Map<String, Object> tree = tree(directory(alias), GitPersonDirectory.PROVIDER_ID);
        var persons = value(GitPersonDirectory.from(tree, this::hookedPseudonym, () -> {
        }, new HookedClock()));
        var clone = openPersons(remote, alias, tree, temp, persons, hookedSigning(beforeSignature));
        value(persons.attach(clone.writer(), clone.repository(), catalogs(clone)));
        return new Attached(persons, clone);
    }

    /** The paths of the entry files on the tip of {@code main}. */
    private static Set<String> entryFiles(Repository repository) throws IOException {
        Map<String, byte[]> files = filesOnMain(repository);
        files.keySet().removeIf(path -> !PersonIndex.isEntryFile(path));
        return files.keySet();
    }

    private static ObjectId tip(LocalRemote remote) throws IOException {
        return mainCommit(remote.repository()).getId();
    }

    private static void assertMalformed(DirectoryResult<?> result, String detail, String what) {
        assertAll(what,
                () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.MALFORMED), result.outcome(),
                        () -> what + " is refused: " + result.detail()),
                () -> assertEquals(detail, result.detail(), "the detail names the rule"));
    }

    /** Asserts that no log message names one of the secrets. */
    private static void assertNotLogged(String... secrets) {
        for (var logged : List.copyOf(TestLoggerFactory.getTestHandler().getRecords())) {
            for (String secret : secrets) {
                assertFalse(String.valueOf(logged.getMessage()).contains(secret),
                        () -> "a name, subject or subject hash in: " + logged.getMessage());
            }
        }
    }

    private static boolean ownerUnknownLogged(String path) {
        return List.copyOf(TestLoggerFactory.getTestHandler().getRecords()).stream()
                .map(logged -> String.valueOf(logged.getMessage()))
                .anyMatch(message -> message.contains(OWNER_UNKNOWN) && message.contains(path));
    }

    private static Arguments broken(String rule, UnaryOperator<String> edit) {
        return Arguments.of(rule, edit);
    }

    /** An entry of a bound person broken by each rule of the reading, its subject hash still in the file. */
    static Stream<Arguments> brokenEntries() {
        return Stream.of(
                broken("initials of one letter", entry -> entry + "initials: a\n"),
                broken("no confirmation date", entry -> entry.replace("confirmed: 2026-11-18\n", "")),
                broken("a malformed confirmation date", entry -> entry.replace("2026-11-18", "yesterday")),
                broken("no name", entry -> entry.replaceFirst("name: \\w+\n", "")),
                broken("memberships that are no sequence", entry -> entry.replace("- team", "  team")),
                broken("a membership without a role", entry -> entry.replace("role: ", "rolle: ")),
                broken("contacts that are no sequence", entry -> entry + "contacts: none\n"),
                broken("a contact without a value", entry -> entry + "contacts:\n  - type: email\n"),
                broken("a contact whose preference is no boolean",
                        entry -> entry + "contacts:\n  - type: email\n    value: a\n    preferred: often\n"),
                broken("an image without a blob id", entry -> entry + "image:\n  format: png\n"),
                broken("no date of creation", entry -> entry.replace("since: 2026-11-17\n", "")),
                broken("a subject hash in upper case", entry -> entry.replaceFirst("(?<=subject-hash: )\\w+",
                        entry.substring("subject-hash: ".length(), entry.indexOf('\n')).toUpperCase(Locale.ROOT))),
                broken("the conflict markers of a merge",
                        entry -> "<<<<<<< ours\n" + entry + "=======\n" + entry + ">>>>>>> theirs\n"),
                broken("a duplicate key", entry -> entry + "since: 2026-11-17\n"),
                broken("an anchor", entry -> entry + "x-note: &note a\n"),
                broken("an escape that is no number", entry -> entry + "x-note: \"\\UFFFFFFFF\"\n"),
                broken("a quoted subject hash and a text that ends in an escape", entry -> entry.replaceFirst(
                        "subject-hash: (\\w+)", "\"subject-hash\" : \"$1\"") + "x-note: \"\\u"),
                broken("bytes that are no UTF-8", entry -> entry + "x-note: \u00e9\n"),
                broken("the entry below a further key", entry -> "person:\n" + entry.indent(2)),
                broken("the entries as items of a sequence", entry -> "- " + entry.indent(2).strip() + "\n"),
                broken("a flow mapping that does not end",
                        entry -> "{" + entry.substring(0, entry.indexOf('\n')) + ", name: a,"),
                broken("the form of JSON, not ended", entry -> "{\n  \"name\": \"a\",\n  \"subject-hash\":\""
                        + entry.substring("subject-hash: ".length(), entry.indexOf('\n')) + "\",\n"),
                broken("a flow mapping below a further key", entry -> "person: {name: a, "
                        + entry.substring(0, entry.indexOf('\n')) + "}\n"),
                broken("an entry indented below a quoted name", entry -> "name: \"a\"\n" + entry.indent(2)),
                broken("an entry indented below a name with quotes in it",
                        entry -> "name: it's \"a\n" + entry.indent(2)),
                broken("an entry indented below a quoted name with an escaped quote",
                        entry -> "name: \"a \\\" b\" # \"c\n" + entry.indent(2)),
                broken("an entry behind a block text", entry -> "x-note: |\n  a\n\n  b\n" + entry + "initials: a\nx-end: \"\\u"),
                broken("a byte order mark and carriage returns before an anchor",
                        entry -> "\u00ef\u00bb\u00bf" + entry.replace("\n", "\r\n") + "x-note: &note a\r\n"));
    }

    @ParameterizedTest(name = "GDR-DIR-3: {0}")
    @MethodSource("brokenEntries")
    @DisplayName("GDR-DIR-3, GDR-DIR-4, GDR-DIR-6: the person of an unreadable entry gets no second one, and another person logs in and creates an entry beside it")
    void shouldRefuseThePersonOfAnUnreadableEntry(String rule, UnaryOperator<String> edit, @Remote LocalRemote remote)
            throws Exception {
        String broken = pseudonyms.next();
        String prefilled = pseudonyms.next();
        String subject = word();
        String name = word();
        String other = word();
        try (var attached = attached(remote, Map.of(
                     path(broken), edit.apply(bound(subject, name)).getBytes(ISO_8859_1),
                     path(prefilled), unbound(word()).getBytes(UTF_8)))) {
            var persons = attached.persons();
            ObjectId before = tip(remote);

            var login = persons.login(AUTHORITY, subject);
            var create = persons.create(AUTHORITY, subject, name, MEMBERSHIPS, List.of(), attestation());
            var bind = persons.bind(prefilled, AUTHORITY, subject, name, MEMBERSHIPS, List.of(), attestation());
            var erase = persons.erase(broken, seeded.caller(), attestation());
            var confirm = persons.confirm(broken, seeded.caller(), attestation());
            var pseudonym = persons.pseudonym(AUTHORITY, subject);
            var entry = persons.entry(broken);
            var image = persons.image(broken);
            ObjectId afterRefusals = tip(remote);

            persons.login(AUTHORITY, other);
            var ofOther = persons.create(AUTHORITY, other, word(), MEMBERSHIPS, List.of(), attestation());

            assertAll(rule,
                    () -> assertMalformed(login, GitPersonDirectory.PAIR_UNREADABLE_DETAIL, "the login"),
                    () -> assertMalformed(create, GitPersonDirectory.PAIR_UNREADABLE_DETAIL, "the create"),
                    () -> assertMalformed(bind, GitPersonDirectory.PAIR_UNREADABLE_DETAIL, "the bind"),
                    () -> assertMalformed(erase, GitPersonDirectory.ENTRY_UNREADABLE_DETAIL, "the erasure"),
                    () -> assertMalformed(confirm, GitPersonDirectory.ENTRY_UNREADABLE_DETAIL, "the confirmation"),
                    () -> assertEquals(StoreOutcome.MALFORMED, pseudonym.outcome(), "no statement that none exists"),
                    () -> assertEquals(StoreOutcome.UNAVAILABLE, entry.outcome(),
                            "UNAVAILABLE says nothing about the pseudonym, NOT_FOUND says it has no entry"),
                    () -> assertEquals(GitPersonDirectory.ENTRY_UNREADABLE_DETAIL, entry.detail(), "its rule"),
                    () -> assertEquals(StoreOutcome.UNAVAILABLE, image.outcome(), "its image"),
                    () -> assertEquals(before, afterRefusals, "nothing is pushed"),
                    () -> assertTrue(ofOther.isOk(), () -> "another person creates an entry: " + ofOther.detail()),
                    () -> assertEquals(Set.of(path(broken), path(prefilled), seeded.path(), path(value(ofOther))),
                            entryFiles(remote.repository()), "no second entry of the person"),
                    () -> assertFalse(ownerUnknownLogged(broken), "the file tells whose it is"),
                    () -> assertNotLogged(name, subject, hash(subject)));
        }
    }

    @Test
    @DisplayName("GDR-DIR-3: the person of a repaired entry logs in under the pseudonym of that entry")
    void shouldLoginOnceTheEntryIsRepaired(@Remote LocalRemote remote) throws Exception {
        String broken = pseudonyms.next();
        String subject = word();
        String entry = bound(subject, word());
        try (var attached = attached(remote, Map.of(path(broken), (entry + "initials: a\n").getBytes(UTF_8)))) {
            var persons = attached.persons();
            var refused = persons.login(AUTHORITY, subject);
            // a commit that leaves the file as it is: the read reuses what it made of it
            attached.publish(remote, files -> files.put("README.md", word().getBytes(UTF_8)));
            var stillRefused = persons.login(AUTHORITY, subject);

            attached.publish(remote, files -> files.put(path(broken), entry.getBytes(UTF_8)));
            var repaired = persons.login(AUTHORITY, subject);
            var member = persons.entry(broken);

            assertAll(
                    () -> assertMalformed(refused, GitPersonDirectory.PAIR_UNREADABLE_DETAIL, "the login"),
                    () -> assertMalformed(stillRefused, GitPersonDirectory.PAIR_UNREADABLE_DETAIL,
                            "the login after another commit"),
                    () -> assertEquals(broken, value(repaired), "the pseudonym of the entry"),
                    () -> assertEquals(broken, value(member).pseudonym(), "the entry resolves"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-3: an entry that breaks on main after the check of a create or a bind refuses it on the next attempt")
    void shouldRefuseOnTheTipOfTheAttempt(@Remote LocalRemote remote) throws Exception {
        String prefilled = pseudonyms.next();
        String broken = pseudonyms.next();
        String subject = word();
        byte[] unreadable = (bound(subject, word()) + "initials: a\n").getBytes(UTF_8);
        try (var attached = attached(remote, Map.of(path(prefilled), unbound(word()).getBytes(UTF_8)))) {
            var persons = attached.persons();
            Runnable breaking = changingMain(remote.repository(), files -> files.put(path(broken), unreadable),
                    new AtomicReference<>());
            persons.login(AUTHORITY, subject);

            beforeSignature.set(breaking);
            var create = persons.create(AUTHORITY, subject, word(), MEMBERSHIPS, List.of(), attestation());
            Set<String> afterCreate = entryFiles(remote.repository());

            attached.publish(remote, files -> files.remove(path(broken)));
            beforeSignature.set(breaking);
            var bind = persons.bind(prefilled, AUTHORITY, subject, word(), MEMBERSHIPS, List.of(), attestation());
            String prefilledAfter = new String(filesOnMain(remote.repository()).get(path(prefilled)), UTF_8);

            assertAll(
                    () -> assertMalformed(create, GitPersonDirectory.PAIR_UNREADABLE_DETAIL, "the create"),
                    () -> assertEquals(Set.of(path(prefilled), path(broken), seeded.path()), afterCreate,
                            "no second entry"),
                    () -> assertMalformed(bind, GitPersonDirectory.PAIR_UNREADABLE_DETAIL, "the bind"),
                    () -> assertFalse(prefilledAfter.contains(hash(subject)), "the prefilled entry stays unbound"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-6: the erasure of a person is refused while a second file of the person does not read, before the save and on the next attempt")
    void shouldRefuseErasureWhileASecondFileDoesNotRead(@Remote LocalRemote remote) throws Exception {
        String readable = pseudonyms.next();
        String broken = pseudonyms.next();
        String subject = word();
        byte[] entry = bound(subject, word()).getBytes(UTF_8);
        byte[] unreadable = (bound(subject, word()) + "initials: a\n").getBytes(UTF_8);
        try (var attached = attached(remote, Map.of(path(readable), entry, path(broken), unreadable))) {
            var persons = attached.persons();
            var beforeTheSave = persons.erase(readable, seeded.caller(), attestation());
            var login = persons.login(AUTHORITY, subject);
            var pseudonym = persons.pseudonym(AUTHORITY, subject);
            Set<String> kept = entryFiles(remote.repository());

            attached.publish(remote, files -> files.remove(path(broken)));
            beforeSignature.set(changingMain(remote.repository(), files -> files.put(path(broken), unreadable),
                    new AtomicReference<>()));
            var onTheTip = persons.erase(readable, seeded.caller(), attestation());

            attached.publish(remote, files -> files.remove(path(broken)));
            beforeSignature.set(changingMain(remote.repository(), files -> files.put(path(readable), unreadable),
                    new AtomicReference<>()));
            var brokenMeanwhile = persons.erase(readable, seeded.caller(), attestation());
            Map<String, byte[]> afterwards = filesOnMain(remote.repository());

            assertAll(
                    () -> assertMalformed(beforeTheSave, GitPersonDirectory.PAIR_UNREADABLE_DETAIL, "the erasure"),
                    () -> assertMalformed(login, GitPersonDirectory.PAIR_UNREADABLE_DETAIL, "the login"),
                    () -> assertEquals(readable, value(pseudonym), "the entry that reads authors as before"),
                    () -> assertEquals(Set.of(path(readable), path(broken), seeded.path()), kept, "nothing erased"),
                    () -> assertMalformed(onTheTip, GitPersonDirectory.PAIR_UNREADABLE_DETAIL,
                            "the erasure on the next attempt"),
                    () -> assertMalformed(brokenMeanwhile, GitPersonDirectory.ENTRY_UNREADABLE_DETAIL,
                            "the erasure of an entry broken meanwhile"),
                    () -> assertTrue(afterwards.containsKey(path(readable)), "the entry is kept"),
                    () -> assertFalse(afterwards.containsKey(PersonIndex.ERASURES), "no item is recorded"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-3: an unreadable file published while a login or a create runs refuses it, also beside an entry that reads and holds the subject hash")
    void shouldRefuseForAFilePublishedMeanwhile(@Remote LocalRemote remote) throws Exception {
        String readable = pseudonyms.next();
        String broken = pseudonyms.next();
        String subject = word();
        String content = bound(subject, word());
        Map<String, byte[]> both = Map.of(path(readable), content.getBytes(UTF_8),
                path(broken), (content + "initials: a\n").getBytes(UTF_8));
        try (var attached = attached(remote, Map.of())) {
            var persons = attached.persons();

            beforePseudonym.set(() -> attached.publish(remote, files -> files.putAll(both)));
            var login = persons.login(AUTHORITY, subject);
            attached.publish(remote, files -> files.keySet().removeAll(both.keySet()));
            var first = persons.login(AUTHORITY, subject);
            beforeClock.set(() -> attached.publish(remote, files -> files.putAll(both)));
            var create = persons.create(AUTHORITY, subject, word(), MEMBERSHIPS, List.of(), attestation());

            assertAll(
                    () -> assertMalformed(login, GitPersonDirectory.PAIR_UNREADABLE_DETAIL, "the login"),
                    () -> assertEquals(DirectoryOutcome.ENTRY_REQUIRED, first.outcome(), "a first login without both"),
                    () -> assertMalformed(create, GitPersonDirectory.PAIR_UNREADABLE_DETAIL, "the create"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-3: a chosen entry another instance replaces by a file above the read limit of the store is MALFORMED on the tip of the attempt, as any that does not read")
    void shouldRefuseBindToAnEntryReplacedByAnOversizedFile(@Remote LocalRemote remote) throws Exception {
        String prefilled = pseudonyms.next();
        String subject = word();
        try (var attached = attached(remote, Map.of(path(prefilled), unbound(word()).getBytes(UTF_8)))) {
            beforeSignature.set(changingMain(remote.repository(),
                    files -> files.put(path(prefilled), new byte[(int) PersonSave.TipObjects.READ_LIMIT + 1]),
                    new AtomicReference<>()));

            var bind = attached.persons().bind(prefilled, AUTHORITY, subject, word(), MEMBERSHIPS, List.of(),
                    attestation());

            assertMalformed(bind, GitPersonDirectory.ENTRY_UNREADABLE_DETAIL, "the bind");
        }
    }

    /** Entry files that do not tell whose they are. */
    static Stream<Arguments> entriesWithoutOwner() {
        return Stream.of(
                broken("no subject hash beside a confirmation date",
                        entry -> entry.replaceFirst("subject-hash: \\w+\n", "")),
                broken("a subject hash that lost a digit", entry -> entry.replaceFirst("subject-hash: \\w", "subject-hash: ")),
                broken("a subject hash that gained a digit", entry -> entry.replaceFirst("subject-hash: ", "subject-hash: 0")),
                broken("a malformed subject hash behind an escaped key and no confirmation date", entry -> entry
                        .replaceFirst("subject-hash: \\w+\nconfirmed: [\\d-]+", "\"subject\\\\x2dhash\": a")),
                broken("a subject hash without a value", entry -> entry.replaceFirst("subject-hash: \\w+", "subject-hash:")),
                broken("a subject hash that lost a digit, below a further key", entry -> "person:\n"
                        + entry.replaceFirst("subject-hash: \\w", "subject-hash: ").indent(2)),
                broken("a flow mapping that does not end, the subject hash behind another key", entry -> "{name: a, "
                        + entry.substring(0, entry.indexOf('\n')) + ","),
                broken("no YAML and no subject hash",
                        entry -> "<<<<<<< ours\n" + entry.replaceFirst("subject-hash: \\w+\n", "")),
                broken("a file above the limit",
                        entry -> entry + "# " + "x".repeat(DirectoryYaml.MAX_FILE_BYTES) + "\n"));
    }

    @ParameterizedTest(name = "GDR-DIR-3: {0}")
    @MethodSource("entriesWithoutOwner")
    @DisplayName("GDR-DIR-3: an unreadable entry that does not tell whose it is blocks no first login and is logged with its path")
    void shouldLoginBesideAnEntryWithoutOwner(String rule, UnaryOperator<String> edit, @Remote LocalRemote remote)
            throws Exception {
        String broken = pseudonyms.next();
        String subject = word();
        String prefilled = pseudonyms.next();
        String other = word();
        try (var attached = attached(remote, Map.of(path(broken), edit.apply(bound(word(), word())).getBytes(UTF_8),
                     path(prefilled), unbound(word()).getBytes(UTF_8)))) {
            var persons = attached.persons();

            var login = persons.login(AUTHORITY, subject);
            var create = persons.create(AUTHORITY, subject, word(), MEMBERSHIPS, List.of(), attestation());
            var bind = persons.bind(prefilled, AUTHORITY, other, word(), MEMBERSHIPS, List.of(), attestation());
            var erase = persons.erase(prefilled, seeded.caller(), attestation());
            var entry = persons.entry(broken);

            assertAll(rule,
                    () -> assertEquals(DirectoryOutcome.ENTRY_REQUIRED, login.outcome(), "the first login goes on"),
                    () -> assertTrue(create.isOk(), () -> "the create lands: " + create.detail()),
                    () -> assertEquals(prefilled, value(bind), "the bind lands"),
                    () -> assertEquals(prefilled, value(erase), "the erasure lands"),
                    () -> assertEquals(StoreOutcome.UNAVAILABLE, entry.outcome(), "the pseudonym has a file"),
                    () -> assertTrue(ownerUnknownLogged(path(broken)), "the log names the file"));
        }
    }

    /** Texts that name the subject hash of another pair in an unreadable file without holding it as its own. */
    static Stream<Arguments> foreignSubjectHashes() {
        return Stream.of(
                broken("a key that ends with the name of the key", hash -> "old-subject-hash: " + hash),
                broken("a key of the application", hash -> "x.subject-hash: " + hash),
                broken("a comment", hash -> "# subject-hash: " + hash),
                broken("a comment behind a value", hash -> "x-note: a # subject-hash: " + hash),
                broken("the text of a value", hash -> "x-note: \"subject-hash: " + hash + "\""),
                broken("a further key of a flow mapping", hash -> "x-note: {subject-hash: a, other: " + hash + "}"),
                broken("a comment behind the key", hash -> "subject-hash: # " + hash),
                broken("a flow mapping in a comment", hash -> "# {subject-hash: " + hash + "}"),
                broken("a flow mapping in the text of a value", hash -> "x-note: \"{subject-hash: " + hash + "}\""),
                broken("a block text", hash -> "x-note: |\n  a\n\n  subject-hash: " + hash),
                broken("a folded block text of an item", hash -> "x-notes:\n  - >-\n    subject-hash: " + hash),
                broken("a quoted text of several lines", hash -> "x-note: \"a\n  subject-hash: " + hash + "\""),
                broken("a quoted text with an escaped quote",
                        hash -> "x-note: \"a \\\"\n  subject-hash: " + hash + "\n  b\""),
                broken("a single-quoted text with a doubled quote",
                        hash -> "x-note: 'a ''\n  subject-hash: " + hash + "\n  b'"),
                broken("a quoted text below its key", hash -> "x-note:\n  \"a: b\n  subject-hash: " + hash + "\""),
                broken("a quoted text further in a flow mapping",
                        hash -> "x-note: {a: b, c: \"d\n  subject-hash: " + hash + "\"}"),
                broken("a block text with a tag", hash -> "x-note: !!str |\n  subject-hash: " + hash));
    }

    @ParameterizedTest(name = "GDR-DIR-3: {0}")
    @MethodSource("foreignSubjectHashes")
    @DisplayName("GDR-DIR-3: an unreadable entry that only mentions the subject hash of another person does not block that person, and is logged as one that does not tell whose it is")
    void shouldNotBlockAPersonAnUnreadableEntryOnlyMentions(String rule, UnaryOperator<String> mention,
            @Remote LocalRemote remote) throws Exception {
        String broken = pseudonyms.next();
        String subject = word();
        String content = unbound(word()) + mention.apply(hash(subject)) + "\nx-end: \"\\u";
        try (var attached = attached(remote, Map.of(path(broken), content.getBytes(UTF_8)))) {
            var login = attached.persons().login(AUTHORITY, subject);
            var create = attached.persons().create(AUTHORITY, subject, word(), MEMBERSHIPS, List.of(), attestation());

            assertAll(rule,
                    () -> assertEquals(DirectoryOutcome.ENTRY_REQUIRED, login.outcome(),
                            () -> "the first login goes on: " + login.detail()),
                    () -> assertTrue(create.isOk(), () -> "the create lands: " + create.detail()),
                    () -> assertTrue(ownerUnknownLogged(path(broken)), "the log names the file"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-7: an unreadable prefilled entry holds no person, so it is logged with its rule only, and a bind to it is MALFORMED")
    void shouldReadUnreadablePrefilledEntryAsHeldByNobody(@Remote LocalRemote remote) throws Exception {
        String broken = pseudonyms.next();
        String subject = word();
        try (var attached = attached(remote, Map.of(path(broken),
                     (unbound(word()) + "initials: a\n").getBytes(UTF_8)))) {
            var persons = attached.persons();

            var login = persons.login(AUTHORITY, subject);
            var bind = persons.bind(broken, AUTHORITY, subject, word(), MEMBERSHIPS, List.of(), attestation());
            var save = persons.save(seeded.caller(), attestation(),
                    new PersonEntry.Member(broken, word(), MEMBERSHIPS, List.of(), null, null));
            var erase = persons.erase(broken, seeded.caller(), attestation());

            assertAll(
                    () -> assertEquals(DirectoryOutcome.ENTRY_REQUIRED, login.outcome(), "a first login"),
                    () -> assertMalformed(bind, GitPersonDirectory.ENTRY_UNREADABLE_DETAIL, "the bind"),
                    () -> assertMalformed(save, GitPersonDirectory.ENTRY_UNREADABLE_DETAIL, "the save"),
                    () -> assertMalformed(erase, GitPersonDirectory.ENTRY_UNREADABLE_DETAIL, "the erasure"),
                    () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                            "GIT_DIRECTORY-100: Skipped the entry " + path(broken) + ": initials"),
                    () -> assertFalse(ownerUnknownLogged(broken), "an entry without a binding is nobody's"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-3: an entry whose file name is no pseudonym keeps its person from a second one, and the log does not name the file")
    void shouldRefuseThePersonOfAFileWhoseNameIsNoPseudonym(@Remote LocalRemote remote) throws Exception {
        String subject = word();
        String fileName = word();
        try (var attached = attached(remote, Map.of(path(fileName), bound(subject, word()).getBytes(UTF_8),
                     path(word()), "- a\n".getBytes(UTF_8)))) {
            var login = attached.persons().login(AUTHORITY, subject);
            var create = attached.persons().create(AUTHORITY, subject, word(), MEMBERSHIPS, List.of(),
                    attestation());

            assertAll(
                    () -> assertMalformed(login, GitPersonDirectory.PAIR_UNREADABLE_DETAIL, "the login"),
                    () -> assertMalformed(create, GitPersonDirectory.PAIR_UNREADABLE_DETAIL, "the create"),
                    () -> assertTrue(ownerUnknownLogged(PersonIndex.UNNAMED_ENTRY), "the file without a hash is logged"),
                    () -> assertNotLogged(fileName, subject, hash(subject)));
        }
    }

    @Test
    @DisplayName("GDR-DIR-4: a pseudonym with an unreadable entry and an item of erasures.yaml is UNAVAILABLE, since its entry would win")
    void shouldAnswerUnavailableForUnreadableEntryOfAnErasedPseudonym(@Remote LocalRemote remote) throws Exception {
        String broken = pseudonyms.next();
        try (var attached = attached(remote, Map.of(
                     path(broken), (bound(word(), word()) + "initials: a\n").getBytes(UTF_8),
                     PersonIndex.ERASURES, ("- pseudonym: " + broken + "\n  date: 2026-11-17\n  memberships: []\n")
                     .getBytes(UTF_8)))) {

            assertEquals(StoreOutcome.UNAVAILABLE, attached.persons().entry(broken).outcome(),
                    "neither a former member nor a definite NOT_FOUND");
        }
    }

    @Test
    @DisplayName("GDR-DIR-2: one person file with an escape that is no number leaves the other members answered, also after a restart")
    void shouldAnswerOthersBesideAnEscapeThatIsNoNumber(@Remote LocalRemote remote) throws Exception {
        String subject = word();
        String reader = pseudonyms.next();
        byte[] escape = "name: \"\\UFFFFFFFF\"\n".getBytes(UTF_8);
        byte[] cut = "name: \"\\u".getBytes(UTF_8);
        try (var attached = attached(remote, Map.of(path(reader), bound(subject, word()).getBytes(UTF_8)))) {
            attached.publish(remote, files -> {
                files.put(path(pseudonyms.next()), escape);
                files.put(path(pseudonyms.next()), cut);
            });

            var login = attached.persons().login(AUTHORITY, subject);
            var author = attached.persons().pseudonym(seeded.authority(), seeded.subject());

            assertAll(
                    () -> assertEquals(reader, value(login), "the directory is not stale"),
                    () -> assertEquals(seeded.pseudonym(), value(author), "the other member"));
        }
        try (var reopened = attached(remote, filesOnMain(remote.repository()))) {
            assertEquals(reader, value(reopened.persons().login(AUTHORITY, subject)), "answered after a new attach");
        }
    }
}
