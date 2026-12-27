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
import static de.cuioss.git.document.directory.DirectoryFixtures.commitOnMain;
import static de.cuioss.git.document.directory.DirectoryFixtures.directory;
import static de.cuioss.git.document.directory.DirectoryFixtures.fileOnMain;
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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.LogRecord;
import java.util.stream.Collectors;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.store.Caller;
import de.cuioss.git.document.store.Membership;
import de.cuioss.git.document.store.PersonEntry;
import de.cuioss.git.document.store.SigningKeySource;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.TestLoggerFactory;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.treewalk.TreeWalk;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * GDR-DIR-6: the erasure of a person from the person directory {@code git} against a {@code git-testing} local remote:
 * one commit authored by the administrator deletes the entry and appends its item to {@code erasures.yaml}, the earlier
 * items kept byte for byte; the history is not rewritten, so the earlier version of the entry stays reachable; the
 * pseudonym resolves to the former member with the recorded memberships; the next login of the same pair gets a new
 * pseudonym; two concurrent erasures both land; and no detail, log or commit message names the name, the subject or the
 * subject hash (GDR-NFR-3).
 */
@EnableGeneratorController
@EnableTestLogger(rootLevel = TestLogLevel.TRACE)
@DisplayName("Erasure: GDR-DIR-6")
class ErasureTest {

    private static final String AUTHORITY = "https://idp.example";
    private static final String TEAM = "catalogs/team/payments";
    private static final String ROLE = "catalogs/role/security-champion";
    private static final Set<Membership> MEMBERSHIPS = Set.of(new Membership(TEAM, ROLE));
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 1);
    /** An earlier item of {@code erasures.yaml}, with a comment and without a final line feed. */
    private static final String EARLIER_ITEMS = """
            # erased persons
            - pseudonym: p-00000000000000000000000009
              date: 2026-01-01
              memberships: []""";

    @TempDir
    Path temp;

    private static String path(String pseudonym) {
        return PersonIndex.PERSONS + pseudonym + ".yaml";
    }

    private static String hash(String subject) {
        return value(SubjectHash.of(AUTHORITY, subject));
    }

    /** The content of a bound entry holding the membership of the test. */
    private static String bound(String subject, String name) {
        return "subject-hash: " + hash(subject) + "\nconfirmed: 2026-11-18\nname: " + name + "\nmemberships:\n"
                + "  - team: " + TEAM + "\n    role: " + ROLE + "\nsince: 2026-11-17\n";
    }

    /** The administrator of the test, whose bound entry every test commits with its files. */
    private final DirectoryFixtures.SeededAdministrator seeded = DirectoryFixtures.SeededAdministrator.of(AUTHORITY);

    /**
     * The administrator authoring the erasures: a pair the directory resolves through its bound entry, which every
     * test commits through {@link #withAdministrator}, since a pair without an entry authors no write.
     */
    private Caller administrator(GitPersonDirectory persons) {
        assertTrue(persons.pseudonym(seeded.authority(), seeded.subject()).isOk(),
                "the control: the administrator resolves through its entry");
        return seeded.caller();
    }

    /** The files of a test with the administrator's entry added. */
    private Map<String, String> withAdministrator(Map<String, String> files) {
        return seeded.with(files);
    }

    /** Opens a clone of the persons' repository and attaches a directory to it, today being {@link #TODAY}. */
    private GitPersonDirectory attached(LocalRemote remote, String alias, List<DirectoryFixtures.Opened> opened) {
        return attached(remote, alias, opened, DirectoryFixtures.signing());
    }

    /** Opens a clone signing through the given source and attaches a directory to it, today being {@link #TODAY}. */
    private GitPersonDirectory attached(LocalRemote remote, String alias, List<DirectoryFixtures.Opened> opened,
            SigningKeySource signing) {
        Map<String, Object> tree = tree(directory(alias), GitPersonDirectory.PROVIDER_ID);
        var persons = value(GitPersonDirectory.from(tree, new Pseudonyms()::next, () -> {
        }, Clock.fixed(TODAY.atStartOfDay().toInstant(ZoneOffset.UTC), ZoneOffset.UTC)));
        var clone = openPersons(remote, alias, tree, temp, persons, signing);
        opened.add(clone);
        value(persons.attach(clone.writer(), clone.repository(), catalogs(clone)));
        return persons;
    }

    /** The blob id of a file of a commit, or the zero id when the commit holds none there. */
    private static ObjectId blobOf(Repository repository, ObjectId commitId, String path) throws IOException {
        try (var revWalk = new RevWalk(repository);
             var walk = TreeWalk.forPath(repository, path, revWalk.parseCommit(commitId).getTree())) {
            return walk == null ? ObjectId.zeroId() : walk.getObjectId(0);
        }
    }

    /** Every text the logs captured: the messages and their parameters. */
    private static List<String> logTexts() {
        List<String> texts = new ArrayList<>();
        for (LogRecord logRecord : List.copyOf(TestLoggerFactory.getTestHandler().getRecords())) {
            texts.add(String.valueOf(logRecord.getMessage()));
            if (logRecord.getParameters() != null) {
                for (Object parameter : logRecord.getParameters()) {
                    texts.add(String.valueOf(parameter));
                }
            }
        }
        return texts;
    }

    @Test
    @DisplayName("GDR-DIR-6: one commit deletes the entry and appends its item; the history keeps the earlier version")
    void shouldEraseInOneCommit(@Remote LocalRemote remote) throws Exception {
        String erased = new Pseudonyms().next();
        String subject = word();
        String name = word();
        Map<String, String> files = new TreeMap<>();
        files.put(path(erased), bound(subject, name));
        files.put(PersonIndex.ERASURES, EARLIER_ITEMS);
        ObjectId before = commitOnMain(remote.repository(), withAdministrator(files));
        var alias = word();
        List<DirectoryFixtures.Opened> opened = new ArrayList<>();

        try {
            var persons = attached(remote, alias, opened);
            var administrator = administrator(persons);
            ObjectId entryBlob = blobOf(remote.repository(), mainCommit(remote.repository()), path(erased));
            String administratorPseudonym = value(persons.pseudonym(administrator.authority(),
                    administrator.subject()));

            var result = persons.erase(erased, administrator, attestation());
            RevCommit commit = mainCommit(remote.repository());
            String erasures = fileOnMain(remote.repository(), PersonIndex.ERASURES).orElse("");
            var entry = value(persons.entry(erased));
            List<String> texts = new ArrayList<>(logTexts());
            texts.add(String.valueOf(result.detail()));
            texts.add(commit.getFullMessage());

            assertAll(
                    () -> assertEquals(erased, value(result), "erased"),
                    () -> assertEquals(before, commit.getParent(0).getId(), "one commit on the former tip"),
                    () -> assertTrue(fileOnMain(remote.repository(), path(erased)).isEmpty(), "the entry is deleted"),
                    () -> assertTrue(erasures.startsWith(EARLIER_ITEMS + "\n"), "the earlier items are kept"),
                    () -> assertTrue(erasures.contains("- pseudonym: \"" + erased + "\"\n  date: \"" + TODAY + "\"\n"),
                            () -> "the item is appended: " + erasures),
                    () -> assertTrue(remote.repository().getObjectDatabase().has(entryBlob),
                            "the earlier version of the entry stays reachable"),
                    () -> assertEquals(entryBlob, blobOf(remote.repository(), commit.getParent(0), path(erased)),
                            "the history is not rewritten"),
                    () -> assertEquals(new PersonEntry.FormerMember(erased, MEMBERSHIPS), entry,
                            "the former member with the recorded memberships"),
                    () -> assertEquals(administratorPseudonym, commit.getAuthorIdent().getName(),
                            "the administrator authors the erasure"),
                    () -> assertEquals(List.of(administratorPseudonym), commit.getFooterLines("Actor"),
                            "the administrator is the Actor"),
                    () -> assertTrue(commit.getFullMessage().contains(erased), "the message names the pseudonym"),
                    () -> texts.forEach(text -> assertAll(
                            () -> assertFalse(text.contains(name), () -> "the name in: " + text),
                            () -> assertFalse(text.contains(subject), () -> "the subject in: " + text),
                            () -> assertFalse(text.contains(hash(subject)), () -> "the subject hash in: " + text))));
        } finally {
            opened.forEach(DirectoryFixtures.Opened::close);
        }
    }

    @Test
    @DisplayName("GDR-DIR-6, GDR-DIR-16: the erasure removes the contacts from the current record of main, and no commit message or log names them")
    void shouldRemoveContactsWithTheEntry(@Remote LocalRemote remote) throws Exception {
        String erased = new Pseudonyms().next();
        String subject = word();
        var email = DirectoryFixtures.email(true);
        var phone = DirectoryFixtures.phone();
        var member = new PersonEntry.Member(erased, word(), MEMBERSHIPS, List.of(email, phone), null, null);
        commitOnMain(remote.repository(), withAdministrator(Map.of(path(erased), new String(PersonYaml.entry(
                hash(subject), TODAY.minusDays(1), member, TODAY.minusYears(1)), UTF_8))));
        var alias = word();
        List<DirectoryFixtures.Opened> opened = new ArrayList<>();

        try {
            var persons = attached(remote, alias, opened);
            var before = assertInstanceOf(PersonEntry.Member.class, value(persons.entry(erased)), "a member before");
            var administrator = administrator(persons);

            var result = persons.erase(erased, administrator, attestation());
            RevCommit commit = mainCommit(remote.repository());
            List<String> files = filesOnMain(remote.repository());
            List<String> texts = new ArrayList<>(logTexts());
            texts.add(String.valueOf(result.detail()));
            texts.add(commit.getFullMessage());

            assertAll(
                    () -> assertEquals(List.of(email, phone), before.contacts(), "the contacts before the erasure"),
                    () -> assertEquals(erased, value(result), "erased"),
                    () -> assertTrue(fileOnMain(remote.repository(), path(erased)).isEmpty(), "the entry is deleted"),
                    () -> assertEquals(new PersonEntry.FormerMember(erased, MEMBERSHIPS), value(persons.entry(erased)),
                            "the former member holds no contacts"),
                    () -> files.forEach(file -> assertAll(
                            () -> assertFalse(file.contains(email.value()), "no file of main holds the e-mail"),
                            () -> assertFalse(file.contains(phone.value()), "no file of main holds the phone"))),
                    () -> texts.forEach(text -> assertAll(
                            () -> assertFalse(text.contains(email.value()), () -> "the e-mail in: " + text),
                            () -> assertFalse(text.contains(phone.value()), () -> "the phone in: " + text))));
        } finally {
            opened.forEach(DirectoryFixtures.Opened::close);
        }
    }

    @Test
    @DisplayName("GDR-DIR-6, GDR-DIR-17: the erasure deletes the image file of the entry and of every further entry of its subject hash, and the history keeps it")
    void shouldRemoveTheImageWithTheEntry(@Remote LocalRemote remote) throws Exception {
        var pseudonyms = new Pseudonyms();
        String erased = pseudonyms.next();
        String duplicate = pseudonyms.next();
        String subject = word();
        byte[] png = ProfileImages.Sample.PNG.build();
        byte[] webp = ProfileImages.Sample.WEBP_LOSSY.build();
        var image = new PersonEntry.Image(ProfileImage.Format.PNG.id(),
                new ObjectInserter.Formatter().idFor(Constants.OBJ_BLOB, png).name());
        var member = new PersonEntry.Member(erased, word(), MEMBERSHIPS, List.of(), null, image);
        String erasedImage = ProfileImage.path(erased, ProfileImage.Format.PNG);
        // a file of another format beside the entry, left by a manual edit, and an image of a duplicate entry
        String strayImage = ProfileImage.path(erased, ProfileImage.Format.JPEG);
        String duplicateImage = ProfileImage.path(duplicate, ProfileImage.Format.WEBP);
        Map<String, byte[]> files = new TreeMap<>();
        files.put(path(erased), PersonYaml.entry(hash(subject), TODAY.minusDays(1), member, TODAY.minusYears(1)));
        files.put(erasedImage, png);
        files.put(strayImage, ProfileImages.Sample.JPEG.build());
        files.put(path(duplicate), bound(subject, word()).getBytes(UTF_8));
        files.put(duplicateImage, webp);
        files.put(seeded.path(), seeded.content().getBytes(UTF_8));
        ObjectId tip = DirectoryFixtures.commitBytesOnMain(remote.repository(), files);
        ObjectId imageBlob = blobOf(remote.repository(), tip, erasedImage);
        var alias = word();
        List<DirectoryFixtures.Opened> opened = new ArrayList<>();

        try {
            var persons = attached(remote, alias, opened);
            var before = assertInstanceOf(PersonEntry.Member.class, value(persons.entry(erased)), "a member before");

            var result = persons.erase(erased, administrator(persons), attestation());
            RevCommit commit = mainCommit(remote.repository());
            var afterwards = persons.image(erased);

            assertAll(
                    () -> assertEquals(image, before.image(), "the reference before the erasure"),
                    () -> assertEquals(erased, value(result), () -> "erased: " + result.detail()),
                    () -> assertEquals(tip, commit.getParent(0).getId(), "one commit on the former tip"),
                    () -> assertEquals(ObjectId.zeroId(), blobOf(remote.repository(), commit, erasedImage),
                            "the image file is deleted"),
                    () -> assertEquals(ObjectId.zeroId(), blobOf(remote.repository(), commit, strayImage),
                            "so is the file of another format"),
                    () -> assertEquals(ObjectId.zeroId(), blobOf(remote.repository(), commit, duplicateImage),
                            "and the image of the duplicate entry erased with it"),
                    () -> assertEquals(new PersonEntry.FormerMember(erased, MEMBERSHIPS), value(persons.entry(erased)),
                            "the former member holds no image reference"),
                    () -> assertEquals(new StoreResult.PassedOn(GitOutcome.NOT_FOUND), afterwards.outcome(),
                            "no image is read for the erased pseudonym"),
                    () -> assertEquals(imageBlob, blobOf(remote.repository(), commit.getParent(0), erasedImage),
                            "the history is not rewritten"));
        } finally {
            opened.forEach(DirectoryFixtures.Opened::close);
        }
    }

    /** The paths of the files on {@code main} named after a pseudonym, {@code persons/<pseudonym>.<extension>}. */
    private static Set<String> filesNamedAfter(Repository repository, String pseudonym) throws IOException {
        String prefix = PersonIndex.PERSONS + pseudonym + ".";
        return DirectoryFixtures.filesOnMain(repository).keySet().stream().filter(path -> path.startsWith(prefix))
                .collect(Collectors.toCollection(TreeSet::new));
    }

    @Test
    // a manual edit gave the entry an image of the format jpg, which the reading accepts and the module never writes,
    // and left a file of a further extension beside it and an image of that format beside the duplicate entry
    @DisplayName("GDR-DIR-6, GDR-DIR-17: the erasure deletes every file named after the pseudonym, an image of a format written by hand among them, also of a duplicate entry, and keeps those of other persons")
    void shouldDeleteEveryFileNamedAfterTheErasedPseudonym(@Remote LocalRemote remote) throws Exception {
        var pseudonyms = new Pseudonyms();
        String erased = pseudonyms.next();
        String duplicate = pseudonyms.next();
        String other = pseudonyms.next();
        String subject = word();
        byte[] jpg = ProfileImages.Sample.JPEG.build();
        var image = new PersonEntry.Image("jpg", new ObjectInserter.Formatter().idFor(Constants.OBJ_BLOB, jpg).name());
        var member = new PersonEntry.Member(erased, word(), MEMBERSHIPS, List.of(), null, image);
        Map<String, byte[]> files = new TreeMap<>();
        files.put(path(erased), PersonYaml.entry(hash(subject), TODAY.minusDays(1), member, TODAY.minusYears(1)));
        files.put(PersonIndex.PERSONS + erased + ".jpg", jpg);
        files.put(PersonIndex.PERSONS + erased + ".gif", word().getBytes(UTF_8));
        files.put(path(duplicate), bound(subject, word()).getBytes(UTF_8));
        files.put(PersonIndex.PERSONS + duplicate + ".jpg", ProfileImages.Sample.JPEG.build());
        files.put(path(other), bound(word(), word()).getBytes(UTF_8));
        files.put(PersonIndex.PERSONS + other + ".jpg", ProfileImages.Sample.JPEG.build());
        files.put(seeded.path(), seeded.content().getBytes(UTF_8));
        DirectoryFixtures.commitBytesOnMain(remote.repository(), files);
        var alias = word();
        List<DirectoryFixtures.Opened> opened = new ArrayList<>();

        try {
            var persons = attached(remote, alias, opened);
            var before = assertInstanceOf(PersonEntry.Member.class, value(persons.entry(erased)), "a member before");

            var result = persons.erase(erased, administrator(persons), attestation());

            assertAll(
                    () -> assertEquals(image, before.image(), "the entry reads with the image of the format jpg"),
                    () -> assertEquals(erased, value(result), () -> "erased: " + result.detail()),
                    () -> assertEquals(Set.of(), filesNamedAfter(remote.repository(), erased),
                            "no file named after the erased pseudonym stays on main"),
                    () -> assertEquals(Set.of(), filesNamedAfter(remote.repository(), duplicate),
                            "nor one named after the duplicate entry erased with it"),
                    () -> assertEquals(Set.of(path(other), PersonIndex.PERSONS + other + ".jpg"),
                            filesNamedAfter(remote.repository(), other), "the files of another person stay"),
                    () -> assertEquals(new PersonEntry.FormerMember(erased, MEMBERSHIPS), value(persons.entry(erased)),
                            "the former member"));
        } finally {
            opened.forEach(DirectoryFixtures.Opened::close);
        }
    }

    @Test
    // an erasure whose signature is refused fails after its draft is written, so the draft that deletes the entry and
    // its image stays; a confirmation by the same administrator must commit only what it changes itself
    @DisplayName("GDR-DIR-6, GDR-DIR-17: a confirmation after a refused erasure keeps the image file and the entry's reference to it")
    void shouldKeepTheImageForAWriteAfterARefusedErasure(@Remote LocalRemote remote) throws Exception {
        String entry = new Pseudonyms().next();
        byte[] png = ProfileImages.Sample.PNG.build();
        var image = new PersonEntry.Image(ProfileImage.Format.PNG.id(),
                new ObjectInserter.Formatter().idFor(Constants.OBJ_BLOB, png).name());
        var member = new PersonEntry.Member(entry, word(), MEMBERSHIPS, List.of(), null, image);
        String imagePath = ProfileImage.path(entry, ProfileImage.Format.PNG);
        Map<String, byte[]> files = new TreeMap<>();
        files.put(path(entry), PersonYaml.entry(hash(word()), TODAY.minusDays(30), member, TODAY.minusYears(1)));
        files.put(imagePath, png);
        files.put(seeded.path(), seeded.content().getBytes(UTF_8));
        ObjectId tip = DirectoryFixtures.commitBytesOnMain(remote.repository(), files);
        ObjectId imageBlob = blobOf(remote.repository(), tip, imagePath);
        var refuseNext = new AtomicBoolean();
        var alias = word();
        List<DirectoryFixtures.Opened> opened = new ArrayList<>();

        try {
            var persons = attached(remote, alias, opened, DirectoryFixtures.refusingSigning(refuseNext));
            var administrator = administrator(persons);
            refuseNext.set(true);

            var refused = persons.erase(entry, administrator, attestation());
            ObjectId afterRefusal = mainCommit(remote.repository()).getId();
            var confirmed = persons.confirm(entry, administrator, attestation());
            RevCommit commit = mainCommit(remote.repository());

            assertAll(
                    () -> assertFalse(refused.isOk(), "the refused erasure leaves its draft"),
                    () -> assertEquals(tip, afterRefusal, "the refused erasure pushed nothing"),
                    () -> assertEquals(entry, value(confirmed), () -> "confirmed: " + confirmed.detail()),
                    () -> assertEquals(tip, commit.getParent(0).getId(), "one commit on the former tip"),
                    () -> assertEquals(imageBlob, blobOf(remote.repository(), commit, imagePath),
                            "the image file is kept"),
                    () -> assertNotEquals(ObjectId.zeroId(), blobOf(remote.repository(), commit, path(entry)),
                            "and the entry file"),
                    () -> assertEquals(image, assertInstanceOf(PersonEntry.Member.class, value(persons.entry(entry)),
                            "a member").image(), "the entry references the image"),
                    () -> assertTrue(fileOnMain(remote.repository(), path(entry)).orElse("").contains(TODAY.toString()),
                            "the confirmation of today is written"));
        } finally {
            opened.forEach(DirectoryFixtures.Opened::close);
        }
    }

    /** The content of every file of the tip of {@code main}, in UTF-8. */
    private static List<String> filesOnMain(Repository repository) throws IOException {
        List<String> contents = new ArrayList<>();
        RevCommit commit = mainCommit(repository);
        try (var walk = new TreeWalk(repository)) {
            walk.addTree(commit.getTree());
            walk.setRecursive(true);
            while (walk.next()) {
                contents.add(new String(repository.open(walk.getObjectId(0)).getBytes(), UTF_8));
            }
        }
        return contents;
    }

    /** The subject hash an entry file of a commit holds, without the quotes the module writes it in. */
    private static String subjectHashOf(Repository repository, ObjectId commitId, String path) throws IOException {
        String key = PersonIndex.SUBJECT_HASH + ":";
        String content = new String(repository.open(blobOf(repository, commitId, path)).getBytes(), UTF_8);
        return content.lines().filter(line -> line.startsWith(key))
                .map(line -> line.substring(key.length()).replace("\"", "").strip()).findFirst()
                .orElseThrow(() -> new AssertionError("the entry holds a subject hash"));
    }

    @Test
    @DisplayName("GDR-DIR-6, GDR-DIR-7: a single administrator replaces the own entry: prefills the new one first, erases the own, logs in and binds")
    void shouldLetASingleAdministratorReplaceTheOwnEntry(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), withAdministrator(Map.of()));
        var alias = word();
        List<DirectoryFixtures.Opened> opened = new ArrayList<>();

        try {
            var persons = attached(remote, alias, opened);
            var administrator = administrator(persons);

            String prefilled = value(persons.saveUnbound(administrator, attestation(), seeded.name(), MEMBERSHIPS,
                    List.of()));
            var erased = persons.erase(seeded.pseudonym(), administrator, attestation());
            var login = persons.login(seeded.authority(), seeded.subject());
            var bound = persons.bind(prefilled, seeded.authority(), seeded.subject(), seeded.name(), MEMBERSHIPS,
                    List.of(), attestation());
            var confirmed = persons.confirm(prefilled, administrator, attestation());

            assertAll(
                    () -> assertEquals(seeded.pseudonym(), value(erased), "the own entry is erased"),
                    () -> assertEquals(DirectoryOutcome.ENTRY_REQUIRED, login.outcome(), "a first login"),
                    () -> assertEquals(prefilled, value(bound), "the prefilled entry is bound"),
                    () -> assertEquals(prefilled, value(confirmed), "and authors the next write"),
                    () -> assertEquals(MEMBERSHIPS, value(persons.entry(prefilled)).memberships(),
                            "with the new memberships"));
        } finally {
            opened.forEach(DirectoryFixtures.Opened::close);
        }
    }

    @Test
    @DisplayName("GDR-DIR-6: after the erasure the same authority and subject get a new pseudonym only through a login; the history of main links both through the subject hash")
    void shouldGiveNewPseudonymAfterErasure(@Remote LocalRemote remote) throws Exception {
        String erased = new Pseudonyms().next();
        String subject = word();
        commitOnMain(remote.repository(), withAdministrator(Map.of(path(erased), bound(subject, word()))));
        var alias = word();
        List<DirectoryFixtures.Opened> opened = new ArrayList<>();

        try {
            var persons = attached(remote, alias, opened);
            var loginBefore = persons.login(AUTHORITY, subject);
            ObjectId beforeErasure = mainCommit(remote.repository()).getId();

            value(persons.erase(erased, administrator(persons), attestation()));
            var beforeLogin = persons.pseudonym(AUTHORITY, subject);
            var loginAfter = persons.login(AUTHORITY, subject);
            var afterLogin = persons.pseudonym(AUTHORITY, subject);
            String next = value(persons.create(AUTHORITY, subject, word(), MEMBERSHIPS, List.of(), attestation()));

            assertAll(
                    () -> assertEquals(erased, value(loginBefore), "bound before"),
                    () -> assertEquals(StoreOutcome.REFUSED, beforeLogin.outcome(),
                            "no pseudonym after the erasure"),
                    () -> assertEquals(GitPersonDirectory.NO_BOUND_ENTRY, beforeLogin.detail(), "the fixed detail"),
                    () -> assertEquals(DirectoryOutcome.ENTRY_REQUIRED, loginAfter.outcome(),
                            "an entry is required again"),
                    () -> assertEquals(GitPersonDirectory.NO_BOUND_ENTRY, afterLogin.detail(),
                            "and the pair has no pseudonym until it has one"),
                    () -> assertNotEquals(erased, next, "the create saves under a new pseudonym"),
                    () -> assertTrue(Pseudonyms.isValid(next), "of the form"),
                    () -> assertEquals(next, value(persons.pseudonym(AUTHORITY, subject)),
                            "the pair resolves to its new entry"),
                    () -> assertEquals(new PersonEntry.FormerMember(erased, MEMBERSHIPS), value(persons.entry(erased)),
                            "the erased pseudonym stays a former member, under another pseudonym than the new entry"),
                    () -> assertEquals(hash(subject), subjectHashOf(remote.repository(), beforeErasure, path(erased)),
                            "the history keeps the erased entry with the subject hash of the pair"),
                    () -> assertEquals(hash(subject),
                            subjectHashOf(remote.repository(), mainCommit(remote.repository()), path(next)),
                            "the new entry on main carries the same subject hash, which links the two pseudonyms "
                                    + "for a reader of this repository"));
        } finally {
            opened.forEach(DirectoryFixtures.Opened::close);
        }
    }

    @Test
    // both erasures start from the same tip: the second instance's first attempt has read its base and runs its step
    // when its commit is signed, and the source signing it lets the first instance erase and push at that point, so
    // the second push loses its lease and its retry re-applies the item onto the first erasure
    @DisplayName("GDR-DIR-6: two erasures of different entries on two instances from one tip both land, the retry after the lost lease keeps the first item")
    void shouldKeepBothConcurrentErasures(@Remote LocalRemote remote) throws Exception {
        var pseudonyms = new Pseudonyms();
        String first = pseudonyms.next();
        String second = pseudonyms.next();
        Map<String, String> files = new TreeMap<>();
        files.put(path(first), bound(word(), word()));
        files.put(path(second), bound(word(), word()));
        ObjectId start = commitOnMain(remote.repository(), withAdministrator(files));
        var alias = word();
        List<DirectoryFixtures.Opened> opened = new ArrayList<>();
        AtomicReference<Runnable> beforeSign = new AtomicReference<>(() -> {
        });

        try {
            var one = attached(remote, alias, opened);
            var two = attached(remote, alias, opened, DirectoryFixtures.hookedSigning(beforeSign));
            AtomicReference<DirectoryResult<String>> firstResult = new AtomicReference<>();
            AtomicReference<ObjectId> firstCommit = new AtomicReference<>();
            beforeSign.set(() -> {
                firstResult.set(one.erase(first, administrator(one), attestation()));
                try {
                    firstCommit.set(mainCommit(remote.repository()).getId());
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            });

            var secondResult = two.erase(second, administrator(two), attestation());
            RevCommit secondCommit = mainCommit(remote.repository());
            String erasures = fileOnMain(remote.repository(), PersonIndex.ERASURES).orElse("");
            value(opened.getFirst().writer().fetch());

            assertAll(
                    () -> assertEquals(first, value(firstResult.get()), "the first erasure"),
                    () -> assertEquals(second, value(secondResult), "the second erasure"),
                    () -> assertNotEquals(start, firstCommit.get(), "the first erasure was pushed meanwhile"),
                    () -> assertEquals(firstCommit.get(), secondCommit.getParent(0).getId(),
                            "the second erasure was re-applied onto the first after its lease was lost"),
                    () -> assertTrue(erasures.contains("pseudonym: \"" + first + "\""), "the first item"),
                    () -> assertTrue(erasures.contains("pseudonym: \"" + second + "\""), "the second item"),
                    () -> assertTrue(fileOnMain(remote.repository(), path(first)).isEmpty(), "first deleted"),
                    () -> assertTrue(fileOnMain(remote.repository(), path(second)).isEmpty(), "second deleted"),
                    () -> assertEquals(new PersonEntry.FormerMember(first, MEMBERSHIPS), value(one.entry(first)),
                            "the first is a former member"),
                    () -> assertEquals(new PersonEntry.FormerMember(second, MEMBERSHIPS), value(one.entry(second)),
                            "the second is a former member"));
        } finally {
            opened.forEach(DirectoryFixtures.Opened::close);
        }
    }

    @Test
    @DisplayName("GDR-DIR-6: erasing one entry of a pair that shares a subject hash erases both in one commit")
    void shouldEraseEveryEntryOfSharedSubjectHash(@Remote LocalRemote remote) throws Exception {
        String first = "p-00000000000000000000000001";
        String second = "p-00000000000000000000000002";
        String subject = word();
        String name = word();
        String otherName = word();
        Map<String, String> files = new TreeMap<>();
        files.put(path(first), bound(subject, name));
        files.put(path(second), bound(subject, otherName));
        ObjectId tip = commitOnMain(remote.repository(), withAdministrator(files));
        var alias = word();
        List<DirectoryFixtures.Opened> opened = new ArrayList<>();

        try {
            var persons = attached(remote, alias, opened);

            var erasing = persons.erase(second, administrator(persons), attestation());
            RevCommit commit = mainCommit(remote.repository());
            String erasures = fileOnMain(remote.repository(), PersonIndex.ERASURES).orElse("");
            var loginAfter = persons.login(AUTHORITY, subject);
            List<String> texts = new ArrayList<>(logTexts());
            texts.add(String.valueOf(erasing.detail()));
            texts.add(commit.getFullMessage());

            assertAll(
                    () -> assertEquals(second, value(erasing), "the erased pseudonym"),
                    () -> assertEquals(tip, commit.getParent(0).getId(), "one commit on the former tip"),
                    () -> assertTrue(fileOnMain(remote.repository(), path(first)).isEmpty(), "the first is deleted"),
                    () -> assertTrue(fileOnMain(remote.repository(), path(second)).isEmpty(),
                            "the second is deleted"),
                    () -> assertTrue(erasures.contains("- pseudonym: \"" + first + "\"\n  date: \"" + TODAY + "\"\n"),
                            () -> "the item of the first: " + erasures),
                    () -> assertTrue(erasures.contains("- pseudonym: \"" + second + "\"\n  date: \"" + TODAY + "\"\n"),
                            () -> "the item of the second: " + erasures),
                    () -> assertEquals(new PersonEntry.FormerMember(first, MEMBERSHIPS), value(persons.entry(first)),
                            "the first is a former member"),
                    () -> assertEquals(new PersonEntry.FormerMember(second, MEMBERSHIPS), value(persons.entry(second)),
                            "the second is a former member"),
                    () -> assertEquals(DirectoryOutcome.ENTRY_REQUIRED, loginAfter.outcome(),
                            "the person is bound through no entry"),
                    () -> texts.forEach(text -> assertAll(
                            () -> assertFalse(text.contains(name), () -> "the name in: " + text),
                            () -> assertFalse(text.contains(otherName), () -> "the other name in: " + text),
                            () -> assertFalse(text.contains(subject), () -> "the subject in: " + text),
                            () -> assertFalse(text.contains(hash(subject)), () -> "the subject hash in: " + text))));
        } finally {
            opened.forEach(DirectoryFixtures.Opened::close);
        }
    }

    @Test
    @DisplayName("GDR-DIR-6: an erasures.yaml above the store's read limit refuses the erasure as too large, nothing pushed")
    void shouldRefuseErasureOfFileAboveReadLimit(@Remote LocalRemote remote) throws Exception {
        String entry = new Pseudonyms().next();
        // one comment line larger than the 16 MiB the store reads of a blob
        String oversized = "#" + "x".repeat(16 * 1024 * 1024 + 1) + "\n";
        Map<String, String> files = new TreeMap<>();
        files.put(path(entry), bound(word(), word()));
        files.put(PersonIndex.ERASURES, oversized);
        ObjectId tip = commitOnMain(remote.repository(), withAdministrator(files));
        var alias = word();
        List<DirectoryFixtures.Opened> opened = new ArrayList<>();

        try {
            var persons = attached(remote, alias, opened);

            var full = persons.erase(entry, administrator(persons), attestation());

            assertAll(
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.REFUSED), full.outcome(),
                            () -> "the erasure is refused as too large: " + full.detail()),
                    () -> assertEquals(GitPersonDirectory.ERASURES_FULL_DETAIL, full.detail(), "the detail"),
                    () -> assertEquals(tip, mainCommit(remote.repository()).getId(), "nothing pushed"),
                    () -> assertInstanceOf(PersonEntry.Member.class, value(persons.entry(entry)), "the entry is kept"));
        } finally {
            opened.forEach(DirectoryFixtures.Opened::close);
        }
    }

    @Test
    @DisplayName("GDR-DIR-6: an unrelated entry file above the store's read limit is skipped, the erasure lands and leaves it untouched")
    void shouldEraseBesideEntryFileAboveReadLimit(@Remote LocalRemote remote) throws Exception {
        var pseudonyms = new Pseudonyms();
        String erased = pseudonyms.next();
        String stray = pseudonyms.next();
        String subject = word();
        String name = word();
        Map<String, String> files = new TreeMap<>();
        files.put(path(erased), bound(subject, name));
        // one comment line larger than the 16 MiB the store reads of a blob, under a name of a valid pseudonym
        files.put(path(stray), "#" + "x".repeat(16 * 1024 * 1024 + 1) + "\n");
        ObjectId tip = commitOnMain(remote.repository(), withAdministrator(files));
        ObjectId strayBlob = blobOf(remote.repository(), tip, path(stray));
        var alias = word();
        List<DirectoryFixtures.Opened> opened = new ArrayList<>();

        try {
            var persons = attached(remote, alias, opened);

            var erasing = persons.erase(erased, administrator(persons), attestation());
            RevCommit commit = mainCommit(remote.repository());
            List<String> texts = new ArrayList<>(logTexts());
            texts.add(String.valueOf(erasing.detail()));
            texts.add(commit.getFullMessage());

            assertAll(
                    () -> assertEquals(erased, value(erasing), () -> "the erasure lands: " + erasing.detail()),
                    () -> assertEquals(tip, commit.getParent(0).getId(), "one commit on the former tip"),
                    () -> assertTrue(fileOnMain(remote.repository(), path(erased)).isEmpty(), "the entry is deleted"),
                    () -> assertEquals(strayBlob, blobOf(remote.repository(), commit.getId(), path(stray)),
                            "the oversized file stays untouched"),
                    () -> assertEquals(new PersonEntry.FormerMember(erased, MEMBERSHIPS), value(persons.entry(erased)),
                            "the former member"),
                    () -> texts.forEach(text -> assertAll(
                            () -> assertFalse(text.contains(name), () -> "the name in: " + text),
                            () -> assertFalse(text.contains(subject), () -> "the subject in: " + text),
                            () -> assertFalse(text.contains(hash(subject)), () -> "the subject hash in: " + text))));
        } finally {
            opened.forEach(DirectoryFixtures.Opened::close);
        }
    }

    @Test
    @DisplayName("GDR-DIR-6: an erasures.yaml that is a non-empty flow sequence refuses the erasure, a missing entry is NOT_FOUND")
    void shouldRefuseErasure(@Remote LocalRemote remote) throws Exception {
        String entry = new Pseudonyms().next();
        String flowItems = "[{pseudonym: \"" + new Pseudonyms().next() + "\", date: \"2026-01-01\", memberships: []}]\n";
        Map<String, String> files = new TreeMap<>();
        files.put(path(entry), bound(word(), word()));
        files.put(PersonIndex.ERASURES, flowItems);
        ObjectId tip = commitOnMain(remote.repository(), withAdministrator(files));
        var alias = word();
        List<DirectoryFixtures.Opened> opened = new ArrayList<>();

        try {
            var persons = attached(remote, alias, opened);

            var flow = persons.erase(entry, administrator(persons), attestation());
            var missing = persons.erase(new Pseudonyms().next(), administrator(persons), attestation());

            assertAll(
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.MALFORMED), flow.outcome(),
                            "a flow sequence"),
                    () -> assertEquals(GitPersonDirectory.ERASURES_DETAIL, flow.detail(), "the detail"),
                    () -> assertEquals(new DirectoryResult.PassedOn(new StoreResult.PassedOn(GitOutcome.NOT_FOUND)),
                            missing.outcome(), "a missing entry"),
                    () -> assertEquals(tip, mainCommit(remote.repository()).getId(), "nothing pushed"),
                    () -> assertEquals(flowItems, new String(remote.repository().open(blobOf(remote.repository(),
                                    mainCommit(remote.repository()), PersonIndex.ERASURES)).getBytes(), UTF_8),
                            "erasures.yaml unchanged"));
        } finally {
            opened.forEach(DirectoryFixtures.Opened::close);
        }
    }

    @Test
    @DisplayName("GDR-DIR-6: an erasures.yaml holding the empty flow sequence [] is appended to as an empty sequence")
    void shouldAppendToEmptyFlowSequence(@Remote LocalRemote remote) throws Exception {
        String erased = new Pseudonyms().next();
        Map<String, String> files = new TreeMap<>();
        files.put(path(erased), bound(word(), word()));
        files.put(PersonIndex.ERASURES, "# erased persons\n[] # none yet\n");
        ObjectId tip = commitOnMain(remote.repository(), withAdministrator(files));
        var alias = word();
        List<DirectoryFixtures.Opened> opened = new ArrayList<>();

        try {
            var persons = attached(remote, alias, opened);

            var result = persons.erase(erased, administrator(persons), attestation());
            String erasures = fileOnMain(remote.repository(), PersonIndex.ERASURES).orElse("");

            assertAll(
                    () -> assertEquals(erased, value(result), () -> "the erasure lands: " + result.detail()),
                    () -> assertEquals(tip, mainCommit(remote.repository()).getParent(0).getId(),
                            "one commit on the former tip"),
                    () -> assertTrue(erasures.startsWith("# erased persons\n# none yet\n- pseudonym: \"" + erased
                            + "\"\n"), () -> "the [] line gives way to the item, the comments kept: " + erasures),
                    () -> assertFalse(erasures.contains("[]\n"), () -> "no flow sequence left: " + erasures),
                    () -> assertEquals(new PersonEntry.FormerMember(erased, MEMBERSHIPS), value(persons.entry(erased)),
                            "write and read agree: the pseudonym resolves to the former member"));
        } finally {
            opened.forEach(DirectoryFixtures.Opened::close);
        }
    }

    @Test
    @DisplayName("GDR-DIR-6: erasing an already erased entry is NOT_FOUND and writes nothing")
    void shouldRefuseErasureOfErasedEntry(@Remote LocalRemote remote) throws Exception {
        String erased = new Pseudonyms().next();
        commitOnMain(remote.repository(), withAdministrator(Map.of(path(erased), bound(word(), word()))));
        var alias = word();
        List<DirectoryFixtures.Opened> opened = new ArrayList<>();

        try {
            var persons = attached(remote, alias, opened);
            var administrator = administrator(persons);
            value(persons.erase(erased, administrator, attestation()));
            ObjectId afterFirst = mainCommit(remote.repository()).getId();
            String erasuresAfterFirst = fileOnMain(remote.repository(), PersonIndex.ERASURES).orElse("");

            var again = persons.erase(erased, administrator, attestation());

            assertAll(
                    () -> assertEquals(new DirectoryResult.PassedOn(new StoreResult.PassedOn(GitOutcome.NOT_FOUND)),
                            again.outcome(), () -> "an erased entry is missing: " + again.detail()),
                    () -> assertEquals(afterFirst, mainCommit(remote.repository()).getId(), "nothing pushed"),
                    () -> assertEquals(erasuresAfterFirst,
                            fileOnMain(remote.repository(), PersonIndex.ERASURES).orElse(""),
                            "no second item is appended"));
        } finally {
            opened.forEach(DirectoryFixtures.Opened::close);
        }
    }

    @Test
    @DisplayName("GDR-DIR-6: an erasures.yaml ending with a document-end marker refuses the erasure and keeps the entry")
    void shouldRefuseErasureAfterDocumentEndMarker(@Remote LocalRemote remote) throws Exception {
        String entry = new Pseudonyms().next();
        String formerlyErased = new Pseudonyms().next();
        String earlier = "- pseudonym: " + formerlyErased + "\n  date: 2026-01-01\n  memberships: []\n";
        String ended = earlier + "...\n";
        Map<String, String> files = new TreeMap<>();
        files.put(path(entry), bound(word(), word()));
        files.put(PersonIndex.ERASURES, ended);
        ObjectId tip = commitOnMain(remote.repository(), withAdministrator(files));
        byte[] item = PersonYaml.erasureItem(entry, TODAY, MEMBERSHIPS);
        var alias = word();
        List<DirectoryFixtures.Opened> opened = new ArrayList<>();

        try {
            var persons = attached(remote, alias, opened);

            var refused = persons.erase(entry, administrator(persons), attestation());

            assertAll(
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.MALFORMED), refused.outcome(),
                            "a second document would follow the marker"),
                    () -> assertEquals(GitPersonDirectory.ERASURES_DETAIL, refused.detail(), "the detail"),
                    () -> assertEquals(tip, mainCommit(remote.repository()).getId(), "nothing pushed"),
                    () -> assertInstanceOf(PersonEntry.Member.class, value(persons.entry(entry)), "the entry is kept"),
                    () -> assertEquals(new PersonEntry.FormerMember(formerlyErased, Set.of()),
                            value(persons.entry(formerlyErased)), "the earlier erasure still resolves"),
                    () -> assertEquals(earlier + new String(item, UTF_8),
                            new String(Objects.requireNonNull(PersonYaml.appendErasure(earlier.getBytes(UTF_8), item)),
                                    UTF_8),
                            "a file without the marker still appends byte for byte"));
        } finally {
            opened.forEach(DirectoryFixtures.Opened::close);
        }
    }

    @Test
    @DisplayName("GDR-DIR-6: an erasure whose item would push erasures.yaml past the reader's bound is refused")
    void shouldRefuseErasureBeyondTheReaderBound(@Remote LocalRemote remote) throws Exception {
        String entry = new Pseudonyms().next();
        String formerlyErased = new Pseudonyms().next();
        String subject = word();
        String name = word();
        String earlier = "- pseudonym: " + formerlyErased + "\n  date: 2026-01-01\n  memberships: []\n";
        // a comment fills the file up to a few bytes below the bound, so it reads, but no further item fits
        String padding = "#" + "x".repeat(DirectoryYaml.MAX_FILE_BYTES - earlier.length() - 16) + "\n";
        String erasures = earlier + padding;
        Map<String, String> files = new TreeMap<>();
        files.put(path(entry), bound(subject, name));
        files.put(PersonIndex.ERASURES, erasures);
        ObjectId tip = commitOnMain(remote.repository(), withAdministrator(files));
        var alias = word();
        List<DirectoryFixtures.Opened> opened = new ArrayList<>();

        try {
            var persons = attached(remote, alias, opened);

            var full = persons.erase(entry, administrator(persons), attestation());
            List<String> texts = new ArrayList<>(logTexts());
            texts.add(String.valueOf(full.detail()));

            assertAll(
                    () -> assertTrue(erasures.length() <= DirectoryYaml.MAX_FILE_BYTES, "the file reads before"),
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.REFUSED), full.outcome(),
                            "the erasure is refused"),
                    () -> assertEquals(GitPersonDirectory.ERASURES_FULL_DETAIL, full.detail(), "the detail"),
                    () -> assertEquals(tip, mainCommit(remote.repository()).getId(), "nothing pushed"),
                    () -> assertEquals(new PersonEntry.FormerMember(formerlyErased, Set.of()),
                            value(persons.entry(formerlyErased)), "the earlier erasure still resolves"),
                    () -> assertInstanceOf(PersonEntry.Member.class, value(persons.entry(entry)), "the entry is kept"),
                    () -> texts.forEach(text -> assertAll(
                            () -> assertFalse(text.contains(name), () -> "the name in: " + text),
                            () -> assertFalse(text.contains(subject), () -> "the subject in: " + text),
                            () -> assertFalse(text.contains(hash(subject)), () -> "the subject hash in: " + text))));
        } finally {
            opened.forEach(DirectoryFixtures.Opened::close);
        }
    }
}
