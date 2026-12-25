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
import static de.cuioss.git.document.directory.DirectoryFixtures.email;
import static de.cuioss.git.document.directory.DirectoryFixtures.fileOnMain;
import static de.cuioss.git.document.directory.DirectoryFixtures.hookedSigning;
import static de.cuioss.git.document.directory.DirectoryFixtures.loggedIn;
import static de.cuioss.git.document.directory.DirectoryFixtures.mainCommit;
import static de.cuioss.git.document.directory.DirectoryFixtures.open;
import static de.cuioss.git.document.directory.DirectoryFixtures.openPersons;
import static de.cuioss.git.document.directory.DirectoryFixtures.phone;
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


import de.cuioss.git.document.store.Caller;
import de.cuioss.git.document.store.Membership;
import de.cuioss.git.document.store.PersonEntry;
import de.cuioss.git.document.store.PersonQuery;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.TagCriteria;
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
import org.junit.jupiter.params.provider.MethodSource;

/**
 * GDR-DIR-12: the tags of a person in the attested writes of the person directory {@code git}, through a real
 * {@code StoreWriter} over a {@code git-testing} local remote whose {@code main} holds the persons and the tag
 * catalogs of {@link TagFixtures}: {@code saveUnbound}, {@code save} and the confirmation with tags write the tags
 * they are given, each checked against the tag catalogs before the save and on the tip of an attempt; a first login
 * takes none, a bind and every write that sets no tags keep the stored ones; a retired tag stays with its holder and
 * is never newly assigned; an erasure drops the tags and {@code erasures.yaml} records none; and no commit message,
 * trailer, detail or log line carries a tag (GDR-NFR-3).
 */
@EnableGeneratorController
@EnableTestLogger(rootLevel = TestLogLevel.TRACE)
@DisplayName("Tags in the attested writes: GDR-DIR-12")
class PersonTagWritesTest {

    private static final String AUTHORITY = "https://idp.example";
    private static final Set<Membership> MEMBERSHIPS = Set.of(new Membership("catalogs/team/payments", "catalogs/role/champion"));
    private static final String GIP = "catalogs/company/gip";
    private static final String ACME = "catalogs/company/acme";
    private static final String FORMER = "catalogs/company/former";
    private static final String JAVA = "catalogs/skill/java";
    private static final String AUDIT = "catalogs/skill/audit";
    private static final String COBOL = "catalogs/skill/cobol";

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

    private static String path(String pseudonym) {
        return PersonIndex.PERSONS + pseudonym + ".yaml";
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

    private Attached attached(LocalRemote remote) throws IOException {
        return attached(remote, TagFixtures.files());
    }

    /** Records the detail of a result for the check of GDR-NFR-3 and returns the result. */
    private <V> DirectoryResult<V> recorded(DirectoryResult<V> result) {
        details.add(String.valueOf(result.detail()));
        return result;
    }

    /** The tags the entry of a pseudonym holds, which must be a member. */
    private static List<String> tagsOf(GitPersonDirectory persons, String pseudonym) {
        return assertInstanceOf(PersonEntry.Member.class, value(persons.entry(pseudonym)), "a member").tags();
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

    /** A member to save with a new name, the memberships of the tests, no contacts and the tags. */
    private static PersonEntry.Member changed(String pseudonym, String... tags) {
        return new PersonEntry.Member(pseudonym, word(), MEMBERSHIPS, List.of(), null, null, List.of(tags));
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
    @DisplayName("GDR-DIR-12 and GDR-NFR-3: saveUnbound writes the tags of a prefilled entry, save replaces them, and no commit, detail or log line carries a tag")
    void shouldWriteTagsOfPrefilledEntry(@Remote LocalRemote remote) throws Exception {
        String secretId = GitGenerators.distinctTexts().next();
        String secret = "catalogs/company/" + secretId;
        var files = TagFixtures.files();
        files.put(TagFixtures.COMPANIES_FILE, TagFixtures.COMPANIES + "- id: " + secretId + "\n  name: Hidden\n");

        try (var attached = attached(remote, files)) {
            var persons = attached.directory();
            var administrator = boundAdministrator(persons, AUTHORITY);

            String pseudonym = value(recorded(persons.saveUnbound(administrator, attestation(), word(), MEMBERSHIPS,
                    List.of(), List.of(secret, JAVA, AUDIT))));
            var afterSaveUnbound = tagsOf(persons, pseudonym);
            String fileAfterSaveUnbound = fileOf(remote, pseudonym);
            String withoutTags = value(recorded(persons.saveUnbound(administrator, attestation(), word(),
                    MEMBERSHIPS, List.of())));
            var saved = value(recorded(persons.save(administrator, attestation(), changed(pseudonym, AUDIT, GIP))));
            var afterSave = tagsOf(persons, pseudonym);
            String fileAfterSave = fileOf(remote, pseudonym);
            var withoutAny = value(recorded(persons.save(administrator, attestation(), changed(pseudonym))));

            assertAll(
                    () -> assertEquals(List.of(secret, JAVA, AUDIT), afterSaveUnbound,
                            "saveUnbound writes the tags in their order"),
                    () -> assertTrue(fileAfterSaveUnbound.contains(tagLines(secret, JAVA, AUDIT)),
                            () -> "the field tags of the file: " + fileAfterSaveUnbound),
                    () -> assertEquals(List.of(), tagsOf(persons, withoutTags), "saveUnbound without tags sets none"),
                    () -> assertFalse(fileOf(remote, withoutTags).contains("tags"), "and writes no field"),
                    () -> assertEquals(List.of(AUDIT, GIP), saved.tags(), "save returns the entry with its tags"),
                    () -> assertEquals(List.of(AUDIT, GIP), afterSave, "save writes exactly the tags of the entry"),
                    () -> assertTrue(fileAfterSave.contains(tagLines(AUDIT, GIP)), () -> "the file: " + fileAfterSave),
                    () -> assertFalse(fileAfterSave.contains(secretId), "a tag the entry lacks is dropped"),
                    () -> assertEquals(List.of(), tagsOf(persons, pseudonym), "save without tags drops them all"),
                    () -> assertFalse(fileOf(remote, pseudonym).contains("tags"), "and the field with them"),
                    () -> assertEquals(List.of(pseudonym), value(pseudonyms(persons.find(PersonQuery.all()
                            .withBinding(PersonQuery.Binding.UNBOUND).withText(withoutAny.name())))),
                            "the entry stays unbound and searchable"));
            assertNotDisclosed(remote.repository(), secretId);
        }
    }

    /** The tags a write refuses, each with the detail that names the position and the rule. */
    static Stream<Arguments> refusedTags() {
        return Stream.of(
                Arguments.of("a tag of a catalog that does not apply to persons", List.of(JAVA, "catalogs/topic/privacy"),
                        "tags[1]: no tag catalog that applies to persons"),
                Arguments.of("an entry of a catalog that is no tag catalog", List.of("catalogs/site/berlin"),
                        "tags[0]: no tag catalog that applies to persons"),
                Arguments.of("an entry of a built-in catalog", List.of("catalogs/team/payments"),
                        "tags[0]: no tag catalog that applies to persons"),
                Arguments.of("a second tag of a catalog of the cardinality one", List.of(GIP, JAVA, ACME),
                        "tags[2]: a second tag of a catalog of the cardinality one"),
                Arguments.of("a newly assigned retired tag", List.of(FORMER), "tags[0]: a retired tag"),
                Arguments.of("a newly assigned retired tag of a catalog of the cardinality many",
                        List.of(JAVA, AUDIT, COBOL), "tags[2]: a retired tag"),
                Arguments.of("an unknown tag", List.of(JAVA, "catalogs/company/unknown"),
                        "tags[1]: no entry of its tag catalog"),
                Arguments.of("a tag twice", List.of(JAVA, AUDIT, JAVA), "tags[2]: a duplicate"),
                Arguments.of("a text that is no reference", List.of("Company GIP"),
                        "tags[0]: not of the form catalogs/<catalog>/<id>"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("refusedTags")
    @DisplayName("GDR-DIR-12: a tag that breaks a rule is a MALFORMED result of saveUnbound, save and the confirmation, naming the position and the rule, nothing written")
    void shouldRefuseTagAsResult(String description, List<String> tags, String detail, @Remote LocalRemote remote)
            throws Exception {
        try (var attached = attached(remote)) {
            var persons = attached.directory();
            var administrator = boundAdministrator(persons, AUTHORITY);
            String prefilled = value(persons.saveUnbound(administrator, attestation(), word(), MEMBERSHIPS,
                    List.of(), List.of(AUDIT)));
            var pair = created(persons);
            String bound = pseudonymOf(persons, pair);
            ObjectId tip = mainCommit(remote.repository()).getId();

            var bySaveUnbound = recorded(persons.saveUnbound(administrator, attestation(), word(), MEMBERSHIPS,
                    List.of(), tags));
            var bySave = recorded(persons.save(administrator, attestation(),
                    changed(prefilled, tags.toArray(String[]::new))));
            var byConfirmation = recorded(persons.confirm(bound, pair, attestation(), List.of(), tags));

            assertAll(description,
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.MALFORMED), bySaveUnbound.outcome(),
                            "saveUnbound"),
                    () -> assertEquals(detail, bySaveUnbound.detail(), "its position and rule"),
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.MALFORMED), bySave.outcome(), "save"),
                    () -> assertEquals(detail, bySave.detail(), "its position and rule"),
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.MALFORMED),
                            byConfirmation.outcome(), "the confirmation with tags"),
                    () -> assertEquals(detail, byConfirmation.detail(), "its position and rule"),
                    () -> assertEquals(tip, mainCommit(remote.repository()).getId(), "nothing is written"),
                    () -> assertEquals(List.of(AUDIT), tagsOf(persons, prefilled), "the entry keeps its tags"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-5, GDR-DIR-12: the confirmation with tags writes them with the date and the contacts in one commit, a confirmation without keeps the tags")
    void shouldConfirmWithTags(@Remote LocalRemote remote) throws Exception {
        try (var attached = attached(remote)) {
            var persons = attached.directory();
            var administrator = boundAdministrator(persons, AUTHORITY);
            var pair = created(persons);
            String pseudonym = pseudonymOf(persons, pair);
            List<PersonEntry.Contact> contacts = List.of(email(true), phone());
            ObjectId before = mainCommit(remote.repository()).getId();

            String confirmed = value(recorded(persons.confirm(pseudonym, pair, attestation(), contacts,
                    List.of(GIP, JAVA))));
            RevCommit commit = mainCommit(remote.repository());
            var entry = assertInstanceOf(PersonEntry.Member.class, value(persons.entry(pseudonym)));
            value(recorded(persons.confirm(pseudonym, pair, attestation())));
            var afterPlainConfirmation = tagsOf(persons, pseudonym);
            value(recorded(persons.confirm(pseudonym, pair, attestation(), List.of(phone()))));
            var afterConfirmationWithContacts = tagsOf(persons, pseudonym);
            value(recorded(persons.confirm(pseudonym, administrator, attestation(), contacts, List.of(ACME))));
            var byAdministrator = tagsOf(persons, pseudonym);
            value(recorded(persons.confirm(pseudonym, pair, attestation(), contacts, List.of())));

            assertAll(
                    () -> assertEquals(pseudonym, confirmed, "the confirmed pseudonym"),
                    () -> assertEquals(before, commit.getParent(0).getId(), "one commit"),
                    () -> assertEquals(List.of(GIP, JAVA), entry.tags(), "the confirmed tags"),
                    () -> assertEquals(contacts, entry.contacts(), "written with the contacts"),
                    () -> assertEquals(List.of(GIP, JAVA), afterPlainConfirmation,
                            "a confirmation without tags keeps them"),
                    () -> assertEquals(List.of(GIP, JAVA), afterConfirmationWithContacts,
                            "a confirmation with contacts alone keeps them"),
                    () -> assertEquals(List.of(ACME), byAdministrator,
                            "a bound administrator confirms the tags of another entry"),
                    () -> assertEquals(List.of(), tagsOf(persons, pseudonym),
                            "a confirmation with an empty list drops them"),
                    () -> assertFalse(fileOf(remote, pseudonym).contains("tags"), "and the field with them"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-12: a first login takes no tags, and binding a prefilled entry keeps the tags it holds")
    void shouldKeepTagsOnBind(@Remote LocalRemote remote) throws Exception {
        try (var attached = attached(remote)) {
            var persons = attached.directory();
            var administrator = boundAdministrator(persons, AUTHORITY);
            String prefilled = value(persons.saveUnbound(administrator, attestation(), word(), MEMBERSHIPS,
                    List.of(), List.of(GIP, AUDIT)));
            var pair = created(persons);
            String name = word();

            String bound = value(recorded(persons.bind(prefilled, AUTHORITY, word(), name, MEMBERSHIPS,
                    List.of(phone()), attestation())));

            assertAll(
                    () -> assertEquals(List.of(), tagsOf(persons, pseudonymOf(persons, pair)),
                            "the entry a first login creates holds no tag"),
                    () -> assertEquals(prefilled, bound, "the prefilled entry is bound"),
                    () -> assertEquals(List.of(GIP, AUDIT), tagsOf(persons, prefilled), "and keeps its tags"),
                    () -> assertTrue(fileOf(remote, prefilled).contains(tagLines(GIP, AUDIT)), "in its file"),
                    () -> assertEquals(List.of(prefilled), value(pseudonyms(persons.find(PersonQuery
                            .tags(TagCriteria.allOf(GIP)).withBinding(PersonQuery.Binding.BOUND)))),
                            "the bound entry is found by its tag"));
        }
    }

    @Test
    // the entries take their tags while the tag is current; the catalog then retires it on main, so every later
    // write meets a held tag that is retired
    @DisplayName("GDR-DIR-12: a retired tag stays with the entry that holds it and is never newly assigned")
    void shouldKeepAHeldRetiredTag(@Remote LocalRemote remote) throws Exception {
        try (var attached = attached(remote)) {
            var persons = attached.directory();
            var administrator = boundAdministrator(persons, AUTHORITY);
            String holder = value(persons.saveUnbound(administrator, attestation(), word(), MEMBERSHIPS, List.of(),
                    List.of(JAVA)));
            String other = value(persons.saveUnbound(administrator, attestation(), word(), MEMBERSHIPS, List.of(),
                    List.of(AUDIT)));
            var pair = created(persons);
            String bound = pseudonymOf(persons, pair);
            value(persons.confirm(bound, pair, attestation(), List.of(), List.of(JAVA)));
            String retired = TagFixtures.SKILLS.replace("  name: Java\n", "  name: Java\n  retired: true\n");
            changeOnMain(remote, attached, TagFixtures.SKILLS_FILE, retired);

            var kept = recorded(persons.save(administrator, attestation(), changed(holder, JAVA, AUDIT)));
            var keptByConfirmation = recorded(persons.confirm(bound, pair, attestation(), List.of(),
                    List.of(GIP, JAVA)));
            var newlyAssigned = recorded(persons.save(administrator, attestation(), changed(other, AUDIT, JAVA)));
            var newlyPrefilled = recorded(persons.saveUnbound(administrator, attestation(), word(), MEMBERSHIPS,
                    List.of(), List.of(JAVA)));
            value(recorded(persons.save(administrator, attestation(), changed(holder, AUDIT))));
            var again = recorded(persons.save(administrator, attestation(), changed(holder, AUDIT, JAVA)));

            assertAll(
                    () -> assertNotEquals(TagFixtures.SKILLS, retired, "the fixture retires the tag"),
                    () -> assertEquals(List.of(JAVA, AUDIT), value(kept).tags(), "save keeps the held retired tag"),
                    () -> assertEquals(bound, value(keptByConfirmation), "the confirmation keeps it"),
                    () -> assertEquals(List.of(GIP, JAVA), tagsOf(persons, bound), "beside a new tag"),
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.MALFORMED), newlyAssigned.outcome(),
                            "an entry that does not hold it is refused"),
                    () -> assertEquals("tags[1]: a retired tag", newlyAssigned.detail(), "its position and rule"),
                    () -> assertEquals("tags[0]: a retired tag", newlyPrefilled.detail(), "nor is it prefilled"),
                    () -> assertEquals(List.of(AUDIT), tagsOf(persons, other), "the refused entry keeps its tags"),
                    () -> assertEquals("tags[1]: a retired tag", again.detail(),
                            "once dropped, the retired tag is not assigned again"),
                    () -> assertEquals(List.of(bound), value(pseudonyms(persons.find(PersonQuery.tags(
                            TagCriteria.allOf(JAVA))))), "the retired tag is searched and matches who still holds it"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-12: a write that sets no tags leaves the stored ones as they are, an invalid one included; a write that sets tags writes exactly its list")
    void shouldLeaveStoredTagsToWritesThatSetNone(@Remote LocalRemote remote) throws Exception {
        String pseudonym = new Pseudonyms().next();
        String subject = word();
        var files = TagFixtures.files();
        files.put(path(pseudonym), "subject-hash: " + value(SubjectHash.of(AUTHORITY, subject))
                + "\nconfirmed: 2026-11-18\nname: " + word() + "\nmemberships:\n  - team: catalogs/team/payments\n"
                + "    role: catalogs/role/champion\n" + tagLines("catalogs/topic/privacy", JAVA, FORMER) + "since: 2026-11-17\n");

        try (var attached = attached(remote, files)) {
            var persons = attached.directory();
            var pair = Caller.of(AUTHORITY, subject);
            var read = tagsOf(persons, pseudonym);

            value(recorded(persons.saveContacts(pair, attestation(), pseudonym, List.of(phone()))));
            value(recorded(persons.confirm(pseudonym, pair, attestation())));
            value(recorded(persons.confirm(pseudonym, pair, attestation(), List.of(email(true)))));
            value(recorded(persons.saveInitials(pair, attestation(), pseudonym, "QXZ")));
            String afterWritesWithoutTags = fileOf(remote, pseudonym);
            var refused = recorded(persons.confirm(pseudonym, pair, attestation(), List.of(),
                    List.of("catalogs/topic/privacy", JAVA)));
            value(recorded(persons.confirm(pseudonym, pair, attestation(), List.of(), List.of(FORMER, AUDIT))));
            String afterWriteWithTags = fileOf(remote, pseudonym);

            assertAll(
                    () -> assertEquals(List.of(JAVA, FORMER), read,
                            "the invalid stored tag is not returned, the held retired one is"),
                    () -> assertTrue(afterWritesWithoutTags.contains(tagLines("catalogs/topic/privacy", JAVA, FORMER)),
                            () -> "four writes without tags leave the field as stored: " + afterWritesWithoutTags),
                    () -> assertTrue(afterWritesWithoutTags.contains("initials: \"QXZ\""),
                            () -> "the control: the writes changed the entry: " + afterWritesWithoutTags),
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.MALFORMED), refused.outcome(),
                            "a write that sets the invalid stored tag checks it like a new one"),
                    () -> assertEquals("tags[0]: no tag catalog that applies to persons", refused.detail(),
                            "its position and rule"),
                    () -> assertTrue(afterWriteWithTags.contains(tagLines(FORMER, AUDIT)),
                            () -> "a write that sets tags writes exactly its list: " + afterWriteWithTags),
                    () -> assertFalse(afterWriteWithTags.contains("catalogs/topic/privacy"), "the invalid tag is gone"),
                    () -> assertEquals(List.of(FORMER, AUDIT), tagsOf(persons, pseudonym), "the tags as read"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-12: a stored field tags of another shape holds no tag, and an item that is no text is left out; the person stays visible")
    void shouldReadStoredTagsOfAnyShape(@Remote LocalRemote remote) throws Exception {
        var pseudonyms = new Pseudonyms();
        String scalar = pseudonyms.next();
        String mixed = pseudonyms.next();
        String head = "name: " + word() + "\nmemberships:\n  - team: catalogs/team/payments\n    role: catalogs/role/champion\n";
        var files = TagFixtures.files();
        files.put(path(scalar), head + "tags: catalogs/company/gip\nsince: 2026-11-17\n");
        files.put(path(mixed), head + "tags:\n  - 7\n  - \"catalogs/skill/java\"\n  - [catalogs/skill/audit]\n  - null\n"
                + "since: 2026-11-17\n");

        try (var attached = attached(remote, files)) {
            var persons = attached.directory();

            assertAll(
                    () -> assertEquals(List.of(), tagsOf(persons, scalar), "a field that is no sequence"),
                    () -> assertEquals(List.of(JAVA), tagsOf(persons, mixed), "the texts of a mixed sequence"),
                    () -> assertEquals(List.of(mixed), value(pseudonyms(persons.find(PersonQuery.tags(
                            TagCriteria.allOf(JAVA))))), "which are searched"),
                    () -> assertEquals(Stream.of(scalar, mixed).sorted().toList(),
                            value(pseudonyms(persons.find(PersonQuery.anyMembership(MEMBERSHIPS)))),
                            "both persons stay visible"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-6, GDR-DIR-12: an erasure drops the tags with the entry, and erasures.yaml records none")
    void shouldDropTagsOnErasure(@Remote LocalRemote remote) throws Exception {
        String secretId = GitGenerators.distinctTexts().next();
        String secret = "catalogs/skill/" + secretId;
        var files = TagFixtures.files();
        files.put(TagFixtures.SKILLS_FILE, TagFixtures.SKILLS + "- id: " + secretId + "\n  name: Hidden\n");

        try (var attached = attached(remote, files)) {
            var persons = attached.directory();
            var administrator = boundAdministrator(persons, AUTHORITY);
            var pair = created(persons);
            String pseudonym = pseudonymOf(persons, pair);
            value(recorded(persons.confirm(pseudonym, pair, attestation(), List.of(), List.of(GIP, secret))));
            var before = value(pseudonyms(persons.find(PersonQuery.tags(TagCriteria.allOf(secret)))));

            String erased = value(recorded(persons.erase(pseudonym, administrator, attestation())));
            String erasures = fileOnMain(remote.repository(), PersonIndex.ERASURES).orElse("");
            var entry = value(persons.entry(pseudonym));

            assertAll(
                    () -> assertEquals(List.of(pseudonym), before, "the control: the person held the tag"),
                    () -> assertEquals(pseudonym, erased, "erased"),
                    () -> assertEquals(new PersonEntry.FormerMember(pseudonym, MEMBERSHIPS), entry,
                            "the current record is a former member, which holds no tag"),
                    () -> assertTrue(fileOnMain(remote.repository(), path(pseudonym)).isEmpty(),
                            "the entry with its tags is deleted"),
                    () -> assertTrue(erasures.contains("- pseudonym: \"" + pseudonym + "\""),
                            () -> "the control: the erasure is recorded: " + erasures),
                    () -> assertFalse(erasures.contains("tags"), () -> "no field tags in: " + erasures),
                    () -> assertFalse(erasures.contains(secretId), () -> "no tag in: " + erasures),
                    () -> assertFalse(erasures.contains("catalogs/company/"), () -> "no tag in: " + erasures),
                    () -> assertEquals(List.of(), value(pseudonyms(persons.find(PersonQuery.tags(
                            TagCriteria.allOf(secret))))), "the tag matches nobody any more"),
                    () -> assertEquals(List.of(), value(pseudonyms(persons.find(PersonQuery.tags(
                            TagCriteria.allOf(GIP))))), "nor does the other one"));
            assertNotDisclosed(remote.repository(), secretId);
        }
    }

    @Test
    @DisplayName("GDR-DIR-12: tags set while their catalog is unreadable or the catalogs are not attached are UNAVAILABLE and nothing is written; a write without tags proceeds")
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
            value(second.writer().fetch());
            ObjectId tip = mainCommit(remote.repository()).getId();

            var unreadable = recorded(withCatalogs.saveUnbound(administrator, attestation(), word(), MEMBERSHIPS,
                    List.of(), List.of(GIP, JAVA)));
            var unattached = recorded(withoutCatalogs.saveUnbound(administrator, attestation(), word(), MEMBERSHIPS,
                    List.of(), List.of(GIP)));
            ObjectId afterRefusals = mainCommit(remote.repository()).getId();
            var readable = recorded(withCatalogs.saveUnbound(administrator, attestation(), word(), MEMBERSHIPS,
                    List.of(), List.of(GIP)));
            var withoutTags = recorded(withoutCatalogs.saveUnbound(administrator, attestation(), word(), MEMBERSHIPS,
                    List.of(), List.of()));

            assertAll(
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.UNAVAILABLE), unreadable.outcome(),
                            "a tag of an unreadable catalog"),
                    () -> assertEquals("tags[1]: catalog: unreadable", unreadable.detail(), "its position"),
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.UNAVAILABLE), unattached.outcome(),
                            "tags while the catalogs are not attached"),
                    () -> assertEquals(Catalogs.NOT_ATTACHED, unattached.detail(), "the detail of the catalogs"),
                    () -> assertEquals(tip, afterRefusals, "nothing is written"),
                    () -> assertTrue(readable.isOk(), () -> "a tag of a readable catalog is set: " + readable.detail()),
                    () -> assertTrue(withoutTags.isOk(),
                            () -> "a write without tags needs no catalog: " + withoutTags.detail()));
        }
    }

    @Test
    // the catalogs live in a repository of their own; the signing key source runs in the window after the first
    // attempt ran its step and before its push, retires the tag in that repository and fetches it, so the catalogs
    // publish the retirement, and moves main of the persons' repository, so the push is refused and the second
    // attempt runs the step again on the new tip
    @DisplayName("GDR-DIR-12: a tag the catalogs retire between the check before the save and an attempt is MALFORMED on the tip of that attempt")
    void shouldRefuseTagOnTheTipOfAnAttempt(@Remote LocalRemote personsRemote, @Remote LocalRemote catalogRemote)
            throws Exception {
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
        String retired = TagFixtures.SKILLS.replace("  name: Java\n", "  name: Java\n  retired: true\n");

        try (var catalogWriter = open(catalogRemote, catalogAlias, tree(section,
                     DirectoryFixtures.EMPTY_DIRECTORY_ID), temp);
             var opened = openPersons(personsRemote, personsAlias, tree(section, GitPersonDirectory.PROVIDER_ID),
                     temp, persons, hookedSigning(beforeSign))) {
            value(catalogs.attach(catalogWriter.writer(), catalogWriter.repository()));
            value(persons.attach(opened.writer(), opened.repository(), catalogs));
            ObjectId tip = mainCommit(personsRemote.repository()).getId();
            beforeSign.set(() -> {
                DirectoryFixtures.changingMain(catalogRemote.repository(),
                        files -> files.put(TagFixtures.SKILLS_FILE, retired.getBytes(UTF_8)),
                        new AtomicReference<>()).run();
                value(catalogWriter.writer().fetch());
                DirectoryFixtures.changingMain(personsRemote.repository(),
                        files -> files.put("README.md", word().getBytes(UTF_8)), new AtomicReference<>()).run();
            });

            var saved = recorded(persons.saveUnbound(administrator.caller(), attestation(), word(), MEMBERSHIPS,
                    List.of(), List.of(GIP, JAVA)));
            ObjectId moved = mainCommit(personsRemote.repository()).getId();

            assertAll(
                    () -> assertNotEquals(TagFixtures.SKILLS, retired, "the fixture retires the tag"),
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.MALFORMED), saved.outcome(),
                            () -> "the second attempt refuses the retired tag: " + saved.detail()),
                    () -> assertEquals(GitPersonDirectory.TAGS_REFUSED_DETAIL, saved.detail(),
                            "the fixed detail of a refusal on the tip"),
                    () -> assertNotEquals(tip, moved, "main of the persons moved in the window"),
                    () -> assertEquals(List.of(administrator.pseudonym()),
                            value(pseudonyms(persons.find(PersonQuery.all()))), "no entry is pushed"));
        }
    }

    @Test
    // as above, but the hook detaches the catalogs, so the second attempt can check no tag
    @DisplayName("GDR-DIR-12: a write whose catalogs are detached between the check before the save and an attempt is UNAVAILABLE on the tip of that attempt")
    void shouldBeUnavailableWhenCatalogsDetachBeforeAnAttempt(@Remote LocalRemote personsRemote,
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

        try (var catalogWriter = open(catalogRemote, catalogAlias, tree(section,
                     DirectoryFixtures.EMPTY_DIRECTORY_ID), temp);
             var opened = openPersons(personsRemote, personsAlias, tree(section, GitPersonDirectory.PROVIDER_ID),
                     temp, persons, hookedSigning(beforeSign))) {
            var subscription = value(catalogs.attach(catalogWriter.writer(), catalogWriter.repository()));
            value(persons.attach(opened.writer(), opened.repository(), catalogs));
            ObjectId tip = mainCommit(personsRemote.repository()).getId();
            beforeSign.set(() -> {
                subscription.close();
                DirectoryFixtures.changingMain(personsRemote.repository(),
                        files -> files.put("README.md", word().getBytes(UTF_8)), new AtomicReference<>()).run();
            });

            var saved = recorded(persons.saveUnbound(administrator.caller(), attestation(), word(), MEMBERSHIPS,
                    List.of(), List.of(GIP)));
            ObjectId moved = mainCommit(personsRemote.repository()).getId();

            assertAll(
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.UNAVAILABLE), saved.outcome(),
                            () -> "the second attempt checks no tag: " + saved.detail()),
                    () -> assertEquals(GitPersonDirectory.TAGS_UNAVAILABLE_DETAIL, saved.detail(),
                            "the fixed detail of unavailable tag catalogs on the tip"),
                    () -> assertNotEquals(tip, moved, "main of the persons moved in the window"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-12: the writes refuse null tags")
    void shouldRefuseNull(@Remote LocalRemote remote) throws Exception {
        try (var attached = attached(remote)) {
            var persons = attached.directory();
            var administrator = boundAdministrator(persons, AUTHORITY);
            var attestation = attestation();
            String name = word();
            List<PersonEntry.Contact> none = List.of();

            assertAll(
                    () -> assertThrows(NullPointerException.class, () -> persons.saveUnbound(administrator,
                            attestation, name, MEMBERSHIPS, none, null), "saveUnbound"),
                    () -> assertThrows(NullPointerException.class, () -> persons.confirm(name, administrator,
                            attestation, none, null), "the confirmation with tags"));
        }
    }
}
