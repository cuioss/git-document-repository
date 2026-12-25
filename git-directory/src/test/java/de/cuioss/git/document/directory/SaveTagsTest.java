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
import static de.cuioss.git.document.directory.DirectoryFixtures.fileOnMain;
import static de.cuioss.git.document.directory.DirectoryFixtures.hookedSigning;
import static de.cuioss.git.document.directory.DirectoryFixtures.loggedIn;
import static de.cuioss.git.document.directory.DirectoryFixtures.mainCommit;
import static de.cuioss.git.document.directory.DirectoryFixtures.open;
import static de.cuioss.git.document.directory.DirectoryFixtures.openPersons;
import static de.cuioss.git.document.directory.DirectoryFixtures.pseudonyms;
import static de.cuioss.git.document.directory.DirectoryFixtures.tree;
import static de.cuioss.git.document.directory.DirectoryFixtures.value;
import static de.cuioss.git.document.directory.DirectoryFixtures.word;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.LogRecord;
import java.util.stream.Stream;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.store.Attestation;
import de.cuioss.git.document.store.Caller;
import de.cuioss.git.document.store.Membership;
import de.cuioss.git.document.store.PersonEntry;
import de.cuioss.git.document.store.PersonQuery;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.TagCriteria;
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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * GDR-DIR-12: the tag write of a bound entry, {@link GitPersonDirectory#saveTags}, and the tag check on the tip of an
 * attempt of every write that sets tags, through a real {@code StoreWriter} over a {@code git-testing} local remote
 * whose {@code main} holds the persons and the tag catalogs of {@link TagFixtures}. The write changes the tags and no
 * other line of the entry file, {@code confirmed} among them, by the person and by an administrator, in one attested
 * commit; it refuses a retired tag the entry does not hold and every other invalid tag before the save and on the tip
 * of an attempt; and no commit message, trailer, detail or log line carries a tag (GDR-NFR-3).
 */
@EnableGeneratorController
@EnableTestLogger(rootLevel = TestLogLevel.TRACE)
@DisplayName("The tag write of a bound entry and the tag check on the tip: GDR-DIR-12")
class SaveTagsTest {

    private static final String AUTHORITY = "https://idp.example";
    private static final Set<Membership> MEMBERSHIPS = Set.of(new Membership("catalogs/team/payments", "catalogs/role/champion"));
    private static final String CONFIRMED_LINE = "confirmed: 2026-11-18\n";
    private static final String GIP = "catalogs/company/gip";
    private static final String ACME = "catalogs/company/acme";
    private static final String FORMER = "catalogs/company/former";
    private static final String JAVA = "catalogs/skill/java";
    private static final String AUDIT = "catalogs/skill/audit";
    private static final String COBOL = "catalogs/skill/cobol";
    private static final String JAVA_RETIRED = TagFixtures.SKILLS.replace("  name: Java\n",
            "  name: Java\n  retired: true\n");

    @TempDir
    Path temp;

    /** Every detail the code produced. */
    private final List<String> details = new ArrayList<>();

    /** The directory, the catalogs and the clone of one repository that holds the persons and the catalogs. */
    private record Attached(GitPersonDirectory directory, Catalogs catalogs, DirectoryFixtures.Opened opened)
            implements AutoCloseable {

        @Override
        public void close() {
            opened.close();
        }
    }

    /** The writes that set tags, each checked on the tip of an attempt. */
    enum TagWrite {
        SAVE, CONFIRM, SAVE_TAGS
    }

    private static String path(String pseudonym) {
        return PersonIndex.PERSONS + pseudonym + ".yaml";
    }

    /** A bound entry written by hand, confirmed weeks ago, with initials, so no write has any to assign. */
    private static String boundEntry(String subject) {
        return "subject-hash: " + value(SubjectHash.of(AUTHORITY, subject)) + "\n" + CONFIRMED_LINE + "name: "
                + word() + "\nmemberships:\n  - team: catalogs/team/payments\n    role: catalogs/role/champion\n"
                + "initials: \"QXZ\"\nsince: 2026-11-17\n";
    }

    /** Commits the files onto {@code main} and attaches new catalogs and a new directory of the fixture to one clone. */
    private Attached attached(LocalRemote remote, Map<String, String> files) throws IOException {
        commitOnMain(remote.repository(), files);
        var alias = word();
        Map<String, Object> tree = tree(TagFixtures.section(alias), GitPersonDirectory.PROVIDER_ID);
        var directory = value(GitPersonDirectory.from(tree));
        var catalogs = value(Catalogs.from(tree));
        var opened = openPersons(remote, alias, tree, temp, directory);
        value(catalogs.attach(opened.writer(), opened.repository()));
        value(directory.attach(opened.writer(), opened.repository(), catalogs));
        return new Attached(directory, catalogs, opened);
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

    private static List<String> tagsOf(GitPersonDirectory persons, String pseudonym) {
        return member(persons, pseudonym).tags();
    }

    /** The entry file of a pseudonym on {@code main} of the remote. */
    private static String fileOf(LocalRemote remote, String pseudonym) throws IOException {
        return fileOnMain(remote.repository(), path(pseudonym)).orElse("");
    }

    /** The lines an entry file holds for the tags, in their order. */
    private static String tagLines(String... tags) {
        var lines = new StringBuilder("tags:\n");
        for (String tag : tags) {
            lines.append("  - \"").append(tag).append("\"\n");
        }
        return lines.toString();
    }

    /** Creates the bound entry of a new pair under {@link #AUTHORITY} and returns its pair. */
    private Caller created(GitPersonDirectory persons) {
        var pair = loggedIn(persons, AUTHORITY);
        value(recorded(persons.create(pair.authority(), pair.subject(), word(), MEMBERSHIPS, List.of(),
                attestation())));
        return pair;
    }

    private static String pseudonymOf(GitPersonDirectory persons, Caller pair) {
        return value(persons.pseudonym(pair.authority(), pair.subject()));
    }

    /** Changes one file on {@code main} of the remote and has the clone fetch it, so the catalogs publish it. */
    private static void changeOnMain(LocalRemote remote, Attached attached, String path, String content) {
        DirectoryFixtures.changingMain(remote.repository(), files -> files.put(path, content.getBytes(UTF_8)),
                new AtomicReference<>()).run();
        value(attached.opened().writer().fetch());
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
            assertFalse(text.contains(secret), () -> "a tag in: " + text);
        }
    }

    @Test
    @DisplayName("GDR-DIR-12 and GDR-NFR-3: saveTags changes the tags of a bound entry and no other field, by the person and by an administrator, in one attested commit that carries no tag")
    void shouldChangeTagsAndNoOtherField(@Remote LocalRemote remote) throws Exception {
        String secretId = GitGenerators.distinctTexts().next();
        String secret = "catalogs/skill/" + secretId;
        String pseudonym = new Pseudonyms().next();
        String subject = word();
        var files = TagFixtures.files();
        files.put(TagFixtures.SKILLS_FILE, TagFixtures.SKILLS + "- id: " + secretId + "\n  name: Hidden\n");
        files.put(path(pseudonym), boundEntry(subject));

        try (var attached = attached(remote, files)) {
            var persons = attached.directory();
            var pair = Caller.of(AUTHORITY, subject);
            var administrator = boundAdministrator(persons, AUTHORITY);
            String administratorPseudonym = pseudonymOf(persons, administrator);
            var before = member(persons, pseudonym);
            String fileBefore = fileOf(remote, pseudonym);
            RevCommit tip = mainCommit(remote.repository());
            var trailer = new Trailer("Login-" + word(), word());

            String byPair = value(recorded(persons.saveTags(pair, value(Attestation.of(trailer)), pseudonym,
                    List.of(GIP, secret))));
            RevCommit pairCommit = mainCommit(remote.repository());
            var afterPair = member(persons, pseudonym);
            String fileAfterPair = fileOf(remote, pseudonym);
            value(recorded(persons.saveTags(pair, attestation(), pseudonym, List.of(GIP, secret))));
            RevCommit afterTheSameTags = mainCommit(remote.repository());
            value(recorded(persons.saveTags(administrator, attestation(), pseudonym, List.of(JAVA, ACME))));
            RevCommit administratorCommit = mainCommit(remote.repository());
            var afterAdministrator = member(persons, pseudonym);
            String fileAfterAdministrator = fileOf(remote, pseudonym);
            value(recorded(persons.saveTags(pair, attestation(), pseudonym, List.of())));
            String fileAfterNone = fileOf(remote, pseudonym);

            assertAll(
                    () -> assertEquals(pseudonym, byPair, "the pseudonym of the entry"),
                    () -> assertEquals(List.of(), before.tags(), "the control: the entry held no tag"),
                    () -> assertEquals(before.withTags(List.of(GIP, secret)), afterPair,
                            "the person sets the tags, in their order, and no other field changes"),
                    () -> assertEquals(fileBefore, fileAfterPair.replace(tagLines(GIP, secret), ""),
                            () -> "the file differs in the lines of the tags only: " + fileAfterPair),
                    () -> assertTrue(fileAfterPair.contains(CONFIRMED_LINE),
                            "the periodic confirmation is neither made nor reset"),
                    () -> assertEquals(tip, pairCommit.getParent(0), "one commit"),
                    () -> assertEquals(pseudonym, pairCommit.getAuthorIdent().getName(), "authored by the person"),
                    () -> assertEquals(List.of(trailer.value()), pairCommit.getFooterLines(trailer.key()),
                            "which carries the attestation"),
                    () -> assertEquals(pairCommit, afterTheSameTags, "setting the stored tags writes no commit"),
                    () -> assertEquals(before.withTags(List.of(JAVA, ACME)), afterAdministrator,
                            "an administrator replaces the tags, and no other field changes"),
                    () -> assertEquals(fileBefore, fileAfterAdministrator.replace(tagLines(JAVA, ACME), ""),
                            () -> "the file differs in the lines of the tags only: " + fileAfterAdministrator),
                    () -> assertEquals(pairCommit, administratorCommit.getParent(0), "one commit"),
                    () -> assertEquals(administratorPseudonym, administratorCommit.getAuthorIdent().getName(),
                            "authored by the administrator"),
                    () -> assertEquals(fileBefore, fileAfterNone, "an empty list removes the field and nothing else"),
                    () -> assertEquals(List.of(), tagsOf(persons, pseudonym), "the entry holds no tag any more"),
                    () -> assertEquals(pseudonym, value(persons.pseudonym(AUTHORITY, subject)),
                            "and stays bound to its pair"));
            assertNotDisclosed(remote.repository(), secretId);
        }
    }

    /** The tags the write refuses, each with the detail that names the position and the rule. */
    static Stream<Arguments> refusedTags() {
        return Stream.of(
                Arguments.of("a retired tag the entry does not hold", List.of(GIP, COBOL), "tags[1]: a retired tag"),
                Arguments.of("a retired tag of a catalog of the cardinality one", List.of(FORMER),
                        "tags[0]: a retired tag"),
                Arguments.of("a tag of a catalog that does not apply to persons", List.of(JAVA, "catalogs/topic/privacy"),
                        "tags[1]: no tag catalog that applies to persons"),
                Arguments.of("an entry of a catalog that is no tag catalog", List.of("catalogs/site/berlin"),
                        "tags[0]: no tag catalog that applies to persons"),
                Arguments.of("an entry of a built-in catalog", List.of("catalogs/team/payments"),
                        "tags[0]: no tag catalog that applies to persons"),
                Arguments.of("a second tag of a catalog of the cardinality one", List.of(GIP, JAVA, ACME),
                        "tags[2]: a second tag of a catalog of the cardinality one"),
                Arguments.of("an unknown tag", List.of(JAVA, "catalogs/company/unknown"),
                        "tags[1]: no entry of its tag catalog"),
                Arguments.of("a tag twice", List.of(JAVA, AUDIT, JAVA), "tags[2]: a duplicate"),
                Arguments.of("a text that is no reference", List.of("Company GIP"),
                        "tags[0]: not of the form catalogs/<catalog>/<id>"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("refusedTags")
    @DisplayName("GDR-DIR-12: a tag that breaks a rule is a MALFORMED result of saveTags, by the person and by an administrator, naming the position and the rule, nothing written")
    void shouldRefuseInvalidTag(String description, List<String> tags, String detail, @Remote LocalRemote remote)
            throws Exception {
        try (var attached = attached(remote, TagFixtures.files())) {
            var persons = attached.directory();
            var administrator = boundAdministrator(persons, AUTHORITY);
            var pair = created(persons);
            String pseudonym = pseudonymOf(persons, pair);
            value(persons.saveTags(pair, attestation(), pseudonym, List.of(AUDIT)));
            ObjectId tip = mainCommit(remote.repository()).getId();

            var byPair = recorded(persons.saveTags(pair, attestation(), pseudonym, tags));
            var byAdministrator = recorded(persons.saveTags(administrator, attestation(), pseudonym, tags));

            assertAll(description,
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.MALFORMED), byPair.outcome(),
                            "by the person"),
                    () -> assertEquals(detail, byPair.detail(), "its position and rule"),
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.MALFORMED),
                            byAdministrator.outcome(), "by an administrator"),
                    () -> assertEquals(detail, byAdministrator.detail(), "its position and rule"),
                    () -> assertEquals(tip, mainCommit(remote.repository()).getId(), "nothing is written"),
                    () -> assertEquals(List.of(AUDIT), tagsOf(persons, pseudonym), "the entry keeps its tags"));
        }
    }

    @Test
    // the entry takes its tag while the tag is current; the catalog then retires it on main, so the later writes
    // meet a held tag that is retired
    @DisplayName("GDR-DIR-12: saveTags keeps a retired tag the entry holds and refuses it for an entry that does not hold it, also once it was dropped")
    void shouldKeepAHeldRetiredTag(@Remote LocalRemote remote) throws Exception {
        try (var attached = attached(remote, TagFixtures.files())) {
            var persons = attached.directory();
            var holderPair = created(persons);
            String holder = pseudonymOf(persons, holderPair);
            var otherPair = created(persons);
            String other = pseudonymOf(persons, otherPair);
            value(persons.saveTags(holderPair, attestation(), holder, List.of(JAVA)));
            value(persons.saveTags(otherPair, attestation(), other, List.of(AUDIT)));
            changeOnMain(remote, attached, TagFixtures.SKILLS_FILE, JAVA_RETIRED);

            var kept = recorded(persons.saveTags(holderPair, attestation(), holder, List.of(GIP, JAVA)));
            var afterKept = tagsOf(persons, holder);
            var newlyAssigned = recorded(persons.saveTags(otherPair, attestation(), other, List.of(AUDIT, JAVA)));
            value(recorded(persons.saveTags(holderPair, attestation(), holder, List.of(GIP))));
            var again = recorded(persons.saveTags(holderPair, attestation(), holder, List.of(GIP, JAVA)));

            assertAll(
                    () -> assertNotEquals(TagFixtures.SKILLS, JAVA_RETIRED, "the fixture retires the tag"),
                    () -> assertEquals(holder, value(kept), "the held retired tag may stay"),
                    () -> assertEquals(List.of(GIP, JAVA), afterKept, "beside a new tag"),
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.MALFORMED), newlyAssigned.outcome(),
                            "an entry that does not hold it is refused"),
                    () -> assertEquals("tags[1]: a retired tag", newlyAssigned.detail(), "its position and rule"),
                    () -> assertEquals(List.of(AUDIT), tagsOf(persons, other), "the refused entry keeps its tags"),
                    () -> assertEquals("tags[1]: a retired tag", again.detail(),
                            "once dropped, the retired tag is not assigned again"),
                    () -> assertEquals(List.of(GIP), tagsOf(persons, holder), "the entry holds what it set last"));
        }
    }

    /** The stored fields the reading returns fewer tags of than they hold, each with the tags it reads. */
    static Stream<Arguments> shortenedTags() {
        return Stream.of(
                Arguments.of("an item that is no text", "tags:\n  - 17\n  - \"catalogs/skill/java\"\n", List.of(JAVA)),
                Arguments.of("items that are no text only", "tags: [17, true]\n", List.of()),
                Arguments.of("a scalar", "tags: 5\n", List.of()),
                Arguments.of("no value", "tags:\n", List.of()));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("shortenedTags")
    @DisplayName("GDR-DIR-12: saveTags with the tags an entry reads as still replaces a stored field that holds more than the reading returns")
    void shouldReplaceAStoredFieldTheReadingShortens(String description, String stored, List<String> read,
            @Remote LocalRemote remote) throws Exception {
        String pseudonym = new Pseudonyms().next();
        String subject = word();
        String entry = boundEntry(subject);
        var files = TagFixtures.files();
        files.put(path(pseudonym), entry.replace("since:", stored + "since:"));

        try (var attached = attached(remote, files)) {
            var persons = attached.directory();
            var readBefore = tagsOf(persons, pseudonym);
            RevCommit tip = mainCommit(remote.repository());

            value(recorded(persons.saveTags(Caller.of(AUTHORITY, subject), attestation(), pseudonym, read)));
            RevCommit written = mainCommit(remote.repository());
            String file = fileOf(remote, pseudonym);

            assertAll(description,
                    () -> assertEquals(read, readBefore, "the control: the entry reads as the tags given"),
                    () -> assertEquals(tip, written.getParent(0), "the write commits"),
                    () -> assertEquals(read.isEmpty() ? entry
                                    : entry.replace("since:", tagLines(read.toArray(String[]::new)) + "since:"), file,
                            "the file holds exactly the given tags and every other line as it was"),
                    () -> assertEquals(read, tagsOf(persons, pseudonym), "and reads as them"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-12: saveTags leaves a valid field written in another form as it is")
    void shouldKeepAValidFieldOfAnotherForm(@Remote LocalRemote remote) throws Exception {
        String pseudonym = new Pseudonyms().next();
        String subject = word();
        String entry = boundEntry(subject).replace("since:", "tags: [catalogs/skill/java, 'catalogs/company/gip']\nsince:");
        var files = TagFixtures.files();
        files.put(path(pseudonym), entry);

        try (var attached = attached(remote, files)) {
            var persons = attached.directory();
            RevCommit tip = mainCommit(remote.repository());

            value(recorded(persons.saveTags(Caller.of(AUTHORITY, subject), attestation(), pseudonym,
                    List.of(JAVA, GIP))));

            assertAll(
                    () -> assertEquals(tip, mainCommit(remote.repository()), "the stored tags write no commit"),
                    () -> assertEquals(entry, fileOf(remote, pseudonym), "and the file stays byte for byte"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-12: saveTags writes exactly the given tags, so a stored tag the read ignores is dropped with the first write")
    void shouldWriteExactlyTheGivenTags(@Remote LocalRemote remote) throws Exception {
        String pseudonym = new Pseudonyms().next();
        String subject = word();
        var files = TagFixtures.files();
        files.put(path(pseudonym), boundEntry(subject).replace("since:", tagLines("catalogs/topic/privacy", JAVA, FORMER)
                + "since:"));

        try (var attached = attached(remote, files)) {
            var persons = attached.directory();
            var pair = Caller.of(AUTHORITY, subject);
            var read = tagsOf(persons, pseudonym);
            List<String> edited = new ArrayList<>(read);
            edited.add(AUDIT);

            var refused = recorded(persons.saveTags(pair, attestation(), pseudonym, List.of("catalogs/topic/privacy", JAVA)));
            value(recorded(persons.saveTags(pair, attestation(), pseudonym, edited)));
            String file = fileOf(remote, pseudonym);

            assertAll(
                    () -> assertEquals(List.of(JAVA, FORMER), read,
                            "the invalid stored tag is not returned, the held retired one is"),
                    () -> assertEquals("tags[0]: no tag catalog that applies to persons", refused.detail(),
                            "the write checks a stored invalid tag like a new one"),
                    () -> assertTrue(file.contains(tagLines(JAVA, FORMER, AUDIT)),
                            () -> "the tags read, edited and saved: " + file),
                    () -> assertFalse(file.contains("catalogs/topic/privacy"), "the ignored stored tag is gone from the file"),
                    () -> assertTrue(file.contains(CONFIRMED_LINE), "the confirmation is as it was"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-12: saveTags REFUSES an unbound entry and an author without an entry, answers a missing entry and a text that is no pseudonym, and writes nothing")
    void shouldRefuseUnboundEntryAndAuthorWithoutEntry(@Remote LocalRemote remote) throws Exception {
        try (var attached = attached(remote, TagFixtures.files())) {
            var persons = attached.directory();
            var administrator = boundAdministrator(persons, AUTHORITY);
            String unbound = value(persons.saveUnbound(administrator, attestation(), word(), MEMBERSHIPS, List.of(),
                    List.of(AUDIT)));
            String bound = pseudonymOf(persons, created(persons));
            var withoutEntry = loggedIn(persons, AUTHORITY);
            ObjectId tip = mainCommit(remote.repository()).getId();
            List<String> tags = List.of(GIP);

            var ofUnbound = recorded(persons.saveTags(administrator, attestation(), unbound, tags));
            var byAuthorWithoutEntry = recorded(persons.saveTags(withoutEntry, attestation(), bound, tags));
            var ofMissing = recorded(persons.saveTags(administrator, attestation(), new Pseudonyms().next(), tags));
            var ofNoPseudonym = recorded(persons.saveTags(administrator, attestation(), "no pseudonym", tags));

            assertAll(
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.REFUSED), ofUnbound.outcome(),
                            "an unbound entry changes its tags through save"),
                    () -> assertEquals(GitPersonDirectory.NOT_BOUND_DETAIL, ofUnbound.detail(), "the detail"),
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.REFUSED),
                            byAuthorWithoutEntry.outcome(), "an author without an entry"),
                    () -> assertEquals(GitPersonDirectory.NO_BOUND_ENTRY, byAuthorWithoutEntry.detail(),
                            "refused by the resolution of the author, which answers no pair without an entry"),
                    () -> assertEquals(new DirectoryResult.PassedOn(new StoreResult.PassedOn(GitOutcome.NOT_FOUND)),
                            ofMissing.outcome(), "a pseudonym without an entry"),
                    () -> assertEquals(GitPersonDirectory.NO_ENTRY, ofMissing.detail(), "the detail"),
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.MALFORMED), ofNoPseudonym.outcome(),
                            "a text that is no pseudonym"),
                    () -> assertEquals(GitPersonDirectory.NOT_A_PSEUDONYM, ofNoPseudonym.detail(), "the detail"),
                    () -> assertEquals(tip, mainCommit(remote.repository()).getId(), "nothing pushed"),
                    () -> assertEquals(List.of(AUDIT), tagsOf(persons, unbound), "the unbound entry keeps its tags"),
                    () -> assertEquals(List.of(), tagsOf(persons, bound), "the bound entry holds none"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-12: saveTags is UNAVAILABLE while the catalog of a tag is unreadable or the catalogs are not attached, and nothing is written; an empty list needs no catalog")
    void shouldBeUnavailableWhileTagsCannotBeChecked(@Remote LocalRemote remote) throws Exception {
        var files = TagFixtures.files();
        files.put(TagFixtures.SKILLS_FILE, TagFixtures.SKILLS + "- id: java\n  name: Java again\n");
        commitOnMain(remote.repository(), files);
        var alias = word();
        Map<String, Object> tree = tree(TagFixtures.section(alias), GitPersonDirectory.PROVIDER_ID);
        var withCatalogs = value(GitPersonDirectory.from(tree));
        var withoutCatalogs = value(GitPersonDirectory.from(tree));

        try (var opened = openPersons(remote, alias, tree, temp, withCatalogs);
             var second = openPersons(remote, alias, tree, temp, withoutCatalogs)) {
            var catalogs = value(Catalogs.from(tree));
            value(catalogs.attach(opened.writer(), opened.repository()));
            value(withCatalogs.attach(opened.writer(), opened.repository(), catalogs));
            value(withoutCatalogs.attach(second.writer(), second.repository(), value(Catalogs.from(tree))));
            var administrator = boundAdministrator(withCatalogs, AUTHORITY);
            String pseudonym = pseudonymOf(withCatalogs, administrator);
            value(second.writer().fetch());
            ObjectId tip = mainCommit(remote.repository()).getId();

            var unreadable = recorded(withCatalogs.saveTags(administrator, attestation(), pseudonym,
                    List.of(GIP, JAVA)));
            var unattached = recorded(withoutCatalogs.saveTags(administrator, attestation(), pseudonym,
                    List.of(GIP)));
            var withoutTags = recorded(withoutCatalogs.saveTags(administrator, attestation(), pseudonym, List.of()));
            ObjectId afterRefusals = mainCommit(remote.repository()).getId();
            var readable = recorded(withCatalogs.saveTags(administrator, attestation(), pseudonym, List.of(GIP)));

            assertAll(
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.UNAVAILABLE), unreadable.outcome(),
                            "a tag of an unreadable catalog"),
                    () -> assertEquals("tags[1]: catalog: unreadable", unreadable.detail(), "its position"),
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.UNAVAILABLE), unattached.outcome(),
                            "tags while the catalogs are not attached"),
                    () -> assertEquals(Catalogs.NOT_ATTACHED, unattached.detail(), "the detail of the catalogs"),
                    () -> assertTrue(withoutTags.isOk(),
                            () -> "an empty list needs no catalog: " + withoutTags.detail()),
                    () -> assertEquals(tip, afterRefusals, "nothing is written"),
                    () -> assertTrue(readable.isOk(), () -> "a tag of a readable catalog is set: " + readable.detail()),
                    () -> assertEquals(List.of(GIP), tagsOf(withCatalogs, pseudonym), "the tag is set"));
        }
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(TagWrite.class)
    // the catalogs live in a repository of their own; the signing key source runs in the window after the first
    // attempt ran its step and before its push, retires the tag in that repository and fetches it, so the catalogs
    // publish the retirement, and moves main of the persons' repository, so the push is refused and the second
    // attempt runs the step again on the new tip
    @DisplayName("GDR-DIR-12: a tag the catalogs retire between the check before the save and an attempt is MALFORMED on the tip of that attempt, for save, the confirmation and saveTags")
    void shouldRefuseTagOnTheTipOfAnAttempt(TagWrite write, @Remote LocalRemote personsRemote,
            @Remote LocalRemote catalogRemote) throws Exception {
        var catalogAlias = word();
        var personsAlias = word();
        Map<String, Object> section = TagFixtures.section(catalogAlias);
        section.put("persons", Map.of("repository", personsAlias));
        var administrator = DirectoryFixtures.SeededAdministrator.of(AUTHORITY);
        commitOnMain(personsRemote.repository(), administrator.with(Map.of("README.md", word())));
        commitOnMain(catalogRemote.repository(), TagFixtures.files());
        var persons = value(GitPersonDirectory.from(tree(section, GitPersonDirectory.PROVIDER_ID)));
        var catalogs = value(Catalogs.from(tree(section, GitPersonDirectory.PROVIDER_ID)));
        AtomicReference<Runnable> beforeSign = new AtomicReference<>(() -> {
        });
        AtomicReference<ObjectId> moved = new AtomicReference<>();

        try (var catalogWriter = open(catalogRemote, catalogAlias, tree(section,
                     DirectoryFixtures.EMPTY_DIRECTORY_ID), temp);
             var opened = openPersons(personsRemote, personsAlias, tree(section, GitPersonDirectory.PROVIDER_ID),
                     temp, persons, hookedSigning(beforeSign))) {
            value(catalogs.attach(catalogWriter.writer(), catalogWriter.repository()));
            value(persons.attach(opened.writer(), opened.repository(), catalogs));
            String prefilled = value(persons.saveUnbound(administrator.caller(), attestation(), word(), MEMBERSHIPS,
                    List.of(), List.of(AUDIT)));
            ObjectId tip = mainCommit(personsRemote.repository()).getId();
            beforeSign.set(() -> {
                DirectoryFixtures.changingMain(catalogRemote.repository(),
                        files -> files.put(TagFixtures.SKILLS_FILE, JAVA_RETIRED.getBytes(UTF_8)),
                        new AtomicReference<>()).run();
                value(catalogWriter.writer().fetch());
                DirectoryFixtures.changingMain(personsRemote.repository(),
                        files -> files.put("README.md", word().getBytes(UTF_8)), moved).run();
            });

            DirectoryResult<?> refused = recorded(written(write, persons, administrator, prefilled,
                    List.of(AUDIT, JAVA)));

            assertAll(
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.MALFORMED), refused.outcome(),
                            () -> "the second attempt refuses the retired tag: " + refused.detail()),
                    () -> assertEquals(GitPersonDirectory.TAGS_REFUSED_DETAIL, refused.detail(),
                            "the fixed detail of a refusal on the tip"),
                    () -> assertNotEquals(tip, moved.get(), "main of the persons moved in the window"),
                    () -> assertEquals(moved.get(), mainCommit(personsRemote.repository()).getId(),
                            "nothing is pushed after the move"),
                    () -> assertEquals(List.of(AUDIT), tagsOf(persons, prefilled), "the prefilled entry keeps its tag"),
                    () -> assertEquals(List.of(), tagsOf(persons, administrator.pseudonym()),
                            "the bound entry holds none"));
        }
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(TagWrite.class)
    // as above, but the hook detaches the catalogs, so the second attempt can check no tag
    @DisplayName("GDR-DIR-12: a write whose catalogs are detached between the check before the save and an attempt is UNAVAILABLE on the tip of that attempt, for save, the confirmation and saveTags")
    void shouldBeUnavailableWhenCatalogsDetachBeforeAnAttempt(TagWrite write, @Remote LocalRemote personsRemote,
            @Remote LocalRemote catalogRemote) throws Exception {
        var catalogAlias = word();
        var personsAlias = word();
        Map<String, Object> section = TagFixtures.section(catalogAlias);
        section.put("persons", Map.of("repository", personsAlias));
        var administrator = DirectoryFixtures.SeededAdministrator.of(AUTHORITY);
        commitOnMain(personsRemote.repository(), administrator.with(Map.of("README.md", word())));
        commitOnMain(catalogRemote.repository(), TagFixtures.files());
        var persons = value(GitPersonDirectory.from(tree(section, GitPersonDirectory.PROVIDER_ID)));
        var catalogs = value(Catalogs.from(tree(section, GitPersonDirectory.PROVIDER_ID)));
        AtomicReference<Runnable> beforeSign = new AtomicReference<>(() -> {
        });
        AtomicReference<ObjectId> moved = new AtomicReference<>();

        try (var catalogWriter = open(catalogRemote, catalogAlias, tree(section,
                     DirectoryFixtures.EMPTY_DIRECTORY_ID), temp);
             var opened = openPersons(personsRemote, personsAlias, tree(section, GitPersonDirectory.PROVIDER_ID),
                     temp, persons, hookedSigning(beforeSign))) {
            var subscription = value(catalogs.attach(catalogWriter.writer(), catalogWriter.repository()));
            value(persons.attach(opened.writer(), opened.repository(), catalogs));
            String prefilled = value(persons.saveUnbound(administrator.caller(), attestation(), word(), MEMBERSHIPS,
                    List.of(), List.of(AUDIT)));
            beforeSign.set(() -> {
                subscription.close();
                DirectoryFixtures.changingMain(personsRemote.repository(),
                        files -> files.put("README.md", word().getBytes(UTF_8)), moved).run();
            });

            DirectoryResult<?> refused = recorded(written(write, persons, administrator, prefilled, List.of(GIP)));

            assertAll(
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.UNAVAILABLE), refused.outcome(),
                            () -> "the second attempt checks no tag: " + refused.detail()),
                    () -> assertEquals(GitPersonDirectory.TAGS_UNAVAILABLE_DETAIL, refused.detail(),
                            "the fixed detail of unavailable tag catalogs on the tip"),
                    () -> assertEquals(moved.get(), mainCommit(personsRemote.repository()).getId(),
                            "nothing is pushed after the move"));
        }
    }

    /**
     * Makes one of the writes that set tags as the administrator: {@code save} of the prefilled entry, the
     * confirmation of the administrator's own bound entry, or {@code saveTags} of it.
     */
    private static DirectoryResult<?> written(TagWrite write, GitPersonDirectory persons,
            DirectoryFixtures.SeededAdministrator administrator, String prefilled, List<String> tags) {
        return switch (write) {
            case SAVE -> persons.save(administrator.caller(), attestation(), new PersonEntry.Member(prefilled, word(),
                    MEMBERSHIPS, List.of(), null, null, tags));
            case CONFIRM -> persons.confirm(administrator.pseudonym(), administrator.caller(), attestation(),
                    List.of(), tags);
            case SAVE_TAGS -> persons.saveTags(administrator.caller(), attestation(), administrator.pseudonym(),
                    tags);
        };
    }

    @Test
    // the signing key source runs in the window after the first attempt ran its step and before its push and moves
    // main of the persons' repository, so the push is refused and the second attempt runs the step on the changed tip
    @DisplayName("GDR-DIR-12: saveTags refuses on the tip of an attempt an entry deleted or unbound and an author no longer bound since the check before the save, and writes nothing")
    void shouldRefuseSaveTagsOnTheTipOfAnAttempt(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), TagFixtures.files());
        var alias = word();
        Map<String, Object> tree = tree(TagFixtures.section(alias), GitPersonDirectory.PROVIDER_ID);
        var persons = value(GitPersonDirectory.from(tree));
        var catalogs = value(Catalogs.from(tree));
        AtomicReference<Runnable> beforeSign = new AtomicReference<>(() -> {
        });
        AtomicReference<ObjectId> moved = new AtomicReference<>();
        List<String> tags = List.of(GIP, JAVA);

        try (var opened = openPersons(remote, alias, tree, temp, persons, hookedSigning(beforeSign))) {
            value(catalogs.attach(opened.writer(), opened.repository()));
            value(persons.attach(opened.writer(), opened.repository(), catalogs));
            var administrator = boundAdministrator(persons, AUTHORITY);
            String deleted = pseudonymOf(persons, created(persons));
            String unbound = pseudonymOf(persons, created(persons));
            String kept = pseudonymOf(persons, created(persons));
            String administratorPath = PersonSave.path(pseudonymOf(persons, administrator));

            beforeSign.set(DirectoryFixtures.changingMain(remote.repository(),
                    files -> files.remove(PersonSave.path(deleted)), moved));
            var ofDeleted = recorded(persons.saveTags(administrator, attestation(), deleted, tags));
            ObjectId afterDeleted = mainCommit(remote.repository()).getId();
            ObjectId deletedMove = moved.get();
            beforeSign.set(DirectoryFixtures.changingMain(remote.repository(),
                    files -> files.computeIfPresent(PersonSave.path(unbound),
                            (_, entry) -> DirectoryFixtures.unbound(entry)), moved));
            var ofUnbound = recorded(persons.saveTags(administrator, attestation(), unbound, tags));
            ObjectId afterUnbound = mainCommit(remote.repository()).getId();
            ObjectId unboundMove = moved.get();
            beforeSign.set(DirectoryFixtures.changingMain(remote.repository(),
                    files -> files.remove(administratorPath), moved));
            var byUnboundAuthor = recorded(persons.saveTags(administrator, attestation(), kept, tags));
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
                    () -> assertEquals(List.of(), value(pseudonyms(persons.find(PersonQuery.tags(
                            TagCriteria.anyOf(GIP, JAVA))))), "nobody holds a tag"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-12: saveTags refuses a null argument and a null tag")
    void shouldRefuseNull(@Remote LocalRemote remote) throws Exception {
        try (var attached = attached(remote, TagFixtures.files())) {
            var persons = attached.directory();
            var administrator = boundAdministrator(persons, AUTHORITY);
            String pseudonym = pseudonymOf(persons, administrator);
            var attestation = attestation();
            List<String> tags = List.of(GIP);
            List<String> withNull = new ArrayList<>(tags);
            withNull.add(null);

            assertAll(
                    () -> assertThrows(NullPointerException.class,
                            () -> persons.saveTags(null, attestation, pseudonym, tags), "a null author"),
                    () -> assertThrows(NullPointerException.class,
                            () -> persons.saveTags(administrator, null, pseudonym, tags), "a null attestation"),
                    () -> assertThrows(NullPointerException.class,
                            () -> persons.saveTags(administrator, attestation, null, tags), "a null pseudonym"),
                    () -> assertThrows(NullPointerException.class,
                            () -> persons.saveTags(administrator, attestation, pseudonym, null), "null tags"),
                    () -> assertThrows(NullPointerException.class,
                            () -> persons.saveTags(administrator, attestation, pseudonym, withNull), "a null tag"),
                    () -> assertEquals(List.of(), tagsOf(persons, pseudonym), "nothing is written"));
        }
    }
}
