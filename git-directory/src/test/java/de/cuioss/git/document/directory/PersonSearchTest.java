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
import static de.cuioss.git.document.directory.DirectoryFixtures.commitMissingBlobOnMain;
import static de.cuioss.git.document.directory.DirectoryFixtures.commitOnMain;
import static de.cuioss.git.document.directory.DirectoryFixtures.openPersons;
import static de.cuioss.git.document.directory.DirectoryFixtures.pseudonyms;
import static de.cuioss.git.document.directory.DirectoryFixtures.tree;
import static de.cuioss.git.document.directory.DirectoryFixtures.value;
import static de.cuioss.git.document.directory.DirectoryFixtures.word;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.logging.LogRecord;
import java.util.stream.Stream;


import de.cuioss.git.document.store.Caller;
import de.cuioss.git.document.store.Membership;
import de.cuioss.git.document.store.PersonEntry;
import de.cuioss.git.document.store.PersonQuery;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.TagCriteria;
import de.cuioss.git.document.testing.GitGenerators;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.TestLoggerFactory;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * GDR-DIR-13 and the read side of GDR-DIR-12 against a {@code git-testing} local remote, through a real
 * {@code StoreWriter}: the person search {@link GitPersonDirectory#find(PersonQuery)} over the tags a person holds,
 * the memberships with the teams below a team, a text over name and initials, the binding and the date of the last
 * confirmation. The persons and the catalogs of {@link TagFixtures} share one repository.
 * <p>
 * The persons are literals, being the contract the searches read: seven entries written by hand, among them two with
 * stored tags that are invalid, and one prefilled entry an administrator saves with its tags through the directory.
 * Their pseudonyms are drawn and sorted, so the first field of {@link Persons} is the lowest and a result is compared
 * in the order of the search.
 */
@EnableGeneratorController
@EnableTestLogger(rootLevel = TestLogLevel.TRACE)
@DisplayName("Person search: GDR-DIR-13")
class PersonSearchTest {

    private static final String AUTHORITY = "https://idp.example";
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 1);
    private static final String GIP = "catalogs/company/gip";
    private static final String ACME = "catalogs/company/acme";
    private static final String FORMER = "catalogs/company/former";
    private static final String JAVA = "catalogs/skill/java";
    private static final String AUDIT = "catalogs/skill/audit";

    private static final Membership ENGINEERING_LEAD = new Membership("catalogs/team/engineering", "catalogs/role/lead");
    private static final Membership ENGINEERING_CHAMPION = new Membership("catalogs/team/engineering", "catalogs/role/champion");
    private static final Membership PAYMENTS_CHAMPION = new Membership("catalogs/team/payments", "catalogs/role/champion");
    private static final Membership API_CHAMPION = new Membership("catalogs/team/payments-api", "catalogs/role/champion");
    private static final Membership BILLING_CHAMPION = new Membership("catalogs/team/billing", "catalogs/role/champion");
    private static final Membership BILLING_LEAD = new Membership("catalogs/team/billing", "catalogs/role/lead");
    /** A membership whose team and role are bare ids, as an application may record them. */
    private static final Membership BARE_API_CHAMPION = new Membership("payments-api", "champion");

    @TempDir
    Path temp;

    /**
     * The pseudonyms of the persons of the fixture, in ascending order.
     *
     * @param administrator the bound administrator Ada Admin, initials AA, a lead of billing, without tags
     * @param zoe           the bound Zoë Müller, initials ZM, a lead of engineering, of GIP with the skill Java, last
     *                      confirmed in June 2025
     * @param renee         the prefilled, unbound Renée Dubois, initials RD, a champion of payments, of GIP with the
     *                      skill audit
     * @param carl          the bound Carl Jung, initials CJ, a champion of payments-api, of Acme with both skills
     * @param dora          the bound Dora Zimmer, initials DZ, a champion of billing, without tags
     * @param emil          the unbound Emil Zola, initials EZ, a champion of engineering, of the retired company
     * @param frank         the bound Frank Stein, initials FS, a champion of billing, whose entry stores four tags
     *                      that are none and the skill Java twice
     * @param gina          the bound Gina Rossi, initials GR, a champion of billing, whose entry stores two tags of
     *                      the catalog of the cardinality {@code one} and the skill audit
     * @param hank          the unbound Hank Hill, initials HH, whose membership names payments-api and champion by
     *                      their bare ids
     */
    private record Persons(String administrator, String zoe, String renee, String carl, String dora, String emil,
    String frank, String gina, String hank) {

        static Persons drawn() {
            var pseudonyms = new Pseudonyms();
            List<String> sorted = Stream.generate(pseudonyms::next).limit(9).sorted().toList();
            return new Persons(sorted.get(0), sorted.get(1), sorted.get(2), sorted.get(3), sorted.get(4),
                    sorted.get(5), sorted.get(6), sorted.get(7), sorted.get(8));
        }
    }

    /** The directory with its persons, the catalogs it reads the tags from and the clone both are attached to. */
    private record Attached(GitPersonDirectory directory, Catalogs catalogs, DirectoryFixtures.Opened opened,
    Persons persons) implements AutoCloseable {

        @Override
        public void close() {
            opened.close();
        }
    }

    private static String path(String pseudonym) {
        return PersonIndex.PERSONS + pseudonym + ".yaml";
    }

    /** The content of an entry written by hand: bound when a subject and the date of its confirmation are given. */
    private static String entry(@Nullable String subject, @Nullable LocalDate confirmed, String name, String initials,
            Membership membership, String... tags) {
        var text = new StringBuilder();
        if (subject != null) {
            text.append("subject-hash: ").append(value(SubjectHash.of(AUTHORITY, subject))).append("\nconfirmed: ")
                    .append(confirmed).append('\n');
        }
        text.append("name: ").append(name).append("\nmemberships:\n  - team: ").append(membership.team())
                .append("\n    role: ").append(membership.role()).append("\ninitials: ").append(initials).append('\n');
        if (tags.length > 0) {
            text.append("tags:\n");
            for (String tag : tags) {
                text.append("  - \"").append(tag).append("\"\n");
            }
        }
        return text.append("since: 2026-11-17\n").toString();
    }

    /**
     * Commits the catalogs of the fixture and the entries written by hand onto {@code main}, attaches the catalogs and
     * the directory to one clone, and has the administrator prefill the entry of Renée Dubois with the tags.
     */
    private Attached attached(LocalRemote remote, Map<String, String> catalogFiles, List<String> prefilledTags)
            throws Exception {
        Persons persons = Persons.drawn();
        String administrator = word();
        LocalDate recent = TODAY.minusDays(13);
        Map<String, String> files = catalogFiles;
        files.put(path(persons.administrator()), entry(administrator, recent, "Ada Admin", "AA", BILLING_LEAD));
        files.put(path(persons.zoe()), entry(word(), LocalDate.of(2025, 6, 1), "Zoë Müller", "ZM", ENGINEERING_LEAD,
                GIP, JAVA));
        files.put(path(persons.carl()), entry(word(), recent, "Carl Jung", "CJ", API_CHAMPION, ACME, JAVA, AUDIT));
        files.put(path(persons.dora()), entry(word(), recent, "Dora Zimmer", "DZ", BILLING_CHAMPION));
        files.put(path(persons.emil()), entry(null, null, "Emil Zola", "EZ", ENGINEERING_CHAMPION, FORMER));
        files.put(path(persons.frank()), entry(word(), recent, "Frank Stein", "FS", BILLING_CHAMPION,
                "catalogs/topic/privacy", "catalogs/company/unknown", "no reference", "catalogs/site/berlin", JAVA, JAVA));
        files.put(path(persons.gina()), entry(word(), recent, "Gina Rossi", "GR", BILLING_CHAMPION, GIP, ACME,
                AUDIT));
        files.put(path(persons.hank()), entry(null, null, "Hank Hill", "HH", BARE_API_CHAMPION));
        commitOnMain(remote.repository(), files);
        var alias = word();
        Map<String, Object> tree = tree(TagFixtures.section(alias), GitPersonDirectory.PROVIDER_ID);
        var directory = value(GitPersonDirectory.from(tree, persons::renee, () -> {
        }, Clock.fixed(TODAY.atStartOfDay().toInstant(ZoneOffset.UTC), ZoneOffset.UTC)));
        var catalogs = value(Catalogs.from(tree));
        var opened = openPersons(remote, alias, tree, temp, directory);
        value(catalogs.attach(opened.writer(), opened.repository()));
        value(directory.attach(opened.writer(), opened.repository(), catalogs));
        String prefilled = value(directory.saveUnbound(Caller.of(AUTHORITY, administrator), attestation(),
                "Renée Dubois", Set.of(PAYMENTS_CHAMPION), List.of(), prefilledTags));
        assertEquals(persons.renee(), prefilled, "the prefilled entry takes the drawn pseudonym");
        return new Attached(directory, catalogs, opened, persons);
    }

    private Attached attached(LocalRemote remote) throws Exception {
        return attached(remote, TagFixtures.files(), List.of(GIP, AUDIT));
    }

    /** The pseudonyms of the matches of a query, in the order of the search. */
    private static List<String> found(Attached attached, PersonQuery query) {
        return value(pseudonyms(attached.directory().find(query)));
    }

    /** The tags the entry of a pseudonym holds. */
    private static List<String> tagsOf(Attached attached, String pseudonym) {
        return assertInstanceOf(PersonEntry.Member.class, value(attached.directory().entry(pseudonym)), "a member")
                .tags();
    }

    /** Every text a log record carries: its message and its parameters. */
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
    @DisplayName("GDR-DIR-13: one find answers every person of catalogs/company/gip, a prefilled entry included, alone and combined with a membership")
    void shouldFindEveryPersonOfACompany(@Remote LocalRemote remote) throws Exception {
        try (var attached = attached(remote)) {
            Persons persons = attached.persons();
            var ofGip = attached.directory().find(PersonQuery.tags(TagCriteria.allOf(GIP)));

            assertAll(
                    () -> assertEquals(List.of(persons.zoe(), persons.renee()), value(pseudonyms(ofGip)),
                            "the bound and the prefilled person of the company, in pseudonym order"),
                    () -> assertEquals(List.of(List.of(GIP, JAVA), List.of(GIP, AUDIT)),
                            value(ofGip).stream().map(PersonEntry.Member::tags).toList(),
                            "each match holds its tags"),
                    () -> assertEquals(List.of("Zoë Müller", "Renée Dubois"),
                            value(ofGip).stream().map(PersonEntry.Member::name).toList(), "and its name"),
                    () -> assertEquals(List.of(persons.renee()), found(attached, PersonQuery
                            .tags(TagCriteria.allOf(GIP)).withAnyMembership(Set.of(PAYMENTS_CHAMPION))),
                            "combined with a membership: the champions of payments of the company"),
                    () -> assertEquals(List.of(persons.zoe(), persons.renee()), found(attached, PersonQuery
                            .tags(TagCriteria.allOf(GIP))
                            .withAnyMembership(Set.of(PAYMENTS_CHAMPION, ENGINEERING_LEAD))),
                            "any of two memberships"),
                    () -> assertEquals(List.of(), found(attached, PersonQuery.tags(TagCriteria.allOf(GIP))
                            .withAnyMembership(Set.of(BILLING_CHAMPION))), "a membership nobody of the company holds"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-13: the tag criteria allOf, anyOf and noneOf combine, and a retired tag is searched like a current one")
    void shouldCombineTagCriteria(@Remote LocalRemote remote) throws Exception {
        try (var attached = attached(remote)) {
            Persons persons = attached.persons();

            assertAll(
                    () -> assertEquals(List.of(persons.carl()),
                            found(attached, PersonQuery.tags(TagCriteria.allOf(JAVA, AUDIT))), "both skills"),
                    () -> assertEquals(List.of(persons.zoe(), persons.renee(), persons.carl(), persons.frank(),
                                    persons.gina()),
                            found(attached, PersonQuery.tags(TagCriteria.anyOf(JAVA, AUDIT))), "either skill"),
                    () -> assertEquals(List.of(persons.renee()),
                            found(attached, PersonQuery.tags(TagCriteria.allOf(GIP).andNoneOf(JAVA))),
                            "of the company without the skill"),
                    () -> assertEquals(List.of(persons.zoe(), persons.carl()),
                            found(attached, PersonQuery.tags(TagCriteria.allOf(JAVA).andAnyOf(GIP, ACME))),
                            "the skill and either company"),
                    () -> assertEquals(List.of(persons.administrator(), persons.dora(), persons.emil(),
                                    persons.hank()),
                            found(attached, PersonQuery.tags(TagCriteria.noneOf(JAVA, AUDIT))),
                            "noneOf alone lists everybody without the tags"),
                    () -> assertEquals(List.of(persons.emil()), found(attached, PersonQuery.tags(
                            TagCriteria.allOf(FORMER))), "a retired tag its holder keeps is searched"),
                    () -> assertEquals(9, found(attached, PersonQuery.all()).size(),
                            "a query without a criterion lists every current entry"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-12: an invalid stored tag is neither returned nor matched, and its person stays visible")
    void shouldIgnoreInvalidStoredTags(@Remote LocalRemote remote) throws Exception {
        try (var attached = attached(remote)) {
            Persons persons = attached.persons();

            assertAll(
                    () -> assertEquals(List.of(JAVA), tagsOf(attached, persons.frank()),
                            "a tag of a catalog not for persons, an unknown tag, a text that is no reference and a "
                                    + "tag of a catalog that is no tag catalog are left out, a tag stored twice "
                                    + "is returned once"),
                    () -> assertEquals(List.of(AUDIT), tagsOf(attached, persons.gina()),
                            "two stored tags of a catalog of the cardinality one are both left out"),
                    () -> assertEquals(List.of(persons.carl()), found(attached, PersonQuery.tags(
                            TagCriteria.allOf(ACME))), "an ignored tag matches no search"),
                    () -> assertEquals(List.of(persons.administrator(), persons.dora(), persons.frank(),
                                    persons.gina()),
                            found(attached, PersonQuery.anyMembership(Set.of(BILLING_CHAMPION, BILLING_LEAD))),
                            "both persons stay visible to the other criteria"),
                    () -> assertEquals(List.of(persons.carl(), persons.gina()), found(attached, PersonQuery
                            .tags(TagCriteria.allOf(AUDIT).andNoneOf(GIP))),
                            "and an ignored tag excludes nobody: only the prefilled person of the company is left out"),
                    () -> assertEquals(List.of(FORMER), tagsOf(attached, persons.emil()),
                            "a retired tag the entry holds is returned"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-13: a membership matches its named team only, and with includeSubTeams the teams below it along the parent chain over three levels")
    void shouldMatchSubTeamsOnRequest(@Remote LocalRemote remote) throws Exception {
        try (var attached = attached(remote)) {
            Persons persons = attached.persons();

            assertAll(
                    () -> assertEquals(List.of(persons.emil()),
                            found(attached, PersonQuery.anyMembership(Set.of(ENGINEERING_CHAMPION))),
                            "the named team only"),
                    () -> assertEquals(List.of(persons.zoe()),
                            found(attached, PersonQuery.anyMembership(Set.of(ENGINEERING_LEAD))),
                            "and the named role only"),
                    () -> assertEquals(List.of(persons.renee(), persons.carl(), persons.emil()),
                            found(attached, PersonQuery.anyMembership(Set.of(ENGINEERING_CHAMPION)).withSubTeams()),
                            "engineering, payments below it and payments-api below that"),
                    () -> assertEquals(List.of(persons.renee(), persons.carl()),
                            found(attached, PersonQuery.anyMembership(Set.of(PAYMENTS_CHAMPION)).withSubTeams()),
                            "from the middle of the chain downwards only"),
                    () -> assertEquals(List.of(persons.carl()),
                            found(attached, PersonQuery.anyMembership(Set.of(API_CHAMPION)).withSubTeams()),
                            "a team without teams below it"),
                    () -> assertEquals(List.of(persons.zoe()),
                            found(attached, PersonQuery.anyMembership(Set.of(ENGINEERING_LEAD)).withSubTeams()),
                            "the role is kept along the chain"),
                    () -> assertEquals(List.of(persons.dora(), persons.frank(), persons.gina()),
                            found(attached, PersonQuery.anyMembership(Set.of(BILLING_CHAMPION)).withSubTeams()),
                            "a team beside the chain"),
                    () -> assertEquals(List.of(persons.hank()), found(attached, PersonQuery
                            .anyMembership(Set.of(new Membership("engineering", "champion"))).withSubTeams()),
                            "a membership of bare ids matches the teams below it in the same form"),
                    () -> assertEquals(List.of(), found(attached, PersonQuery
                            .anyMembership(Set.of(new Membership("catalogs/team/" + word(), "catalogs/role/champion")))
                            .withSubTeams()),
                            "a team the catalog does not hold has no teams below it"),
                    () -> assertEquals(List.of(persons.renee()), found(attached, PersonQuery
                            .anyMembership(Set.of(ENGINEERING_CHAMPION)).withSubTeams()
                            .withTags(TagCriteria.allOf(GIP))),
                            "combined with a tag"),
                    () -> assertEquals(9, found(attached, PersonQuery.all().withSubTeams()).size(),
                            "without a membership the option restricts nothing"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-13: the text criterion matches name and initials, ignoring case and diacritics, alone and combined with a tag criterion")
    void shouldFindByText(@Remote LocalRemote remote) throws Exception {
        try (var attached = attached(remote)) {
            Persons persons = attached.persons();

            assertAll(
                    () -> assertEquals(List.of(persons.zoe()), found(attached, PersonQuery.text("zoe")),
                            "a name with a diaeresis, searched without"),
                    () -> assertEquals(List.of(persons.zoe()), found(attached, PersonQuery.text("MÜLLER")),
                            "searched in upper case with the umlaut"),
                    () -> assertEquals(List.of(persons.zoe()), found(attached, PersonQuery.text(" muller ")),
                            "searched without the umlaut, surrounding blanks ignored"),
                    () -> assertEquals(List.of(persons.renee()), found(attached, PersonQuery.text("RENEE D")),
                            "the name of the prefilled entry across its parts"),
                    () -> assertEquals(List.of(persons.zoe()), found(attached, PersonQuery.text("zm")),
                            "the initials"),
                    () -> assertEquals(List.of(persons.renee()), found(attached, PersonQuery.text("rd")),
                            "the initials the save assigned to the prefilled entry"),
                    () -> assertEquals(List.of(persons.zoe(), persons.dora(), persons.emil()),
                            found(attached, PersonQuery.text("z")), "a part of several names"),
                    () -> assertEquals(List.of(persons.zoe(), persons.emil()), found(attached, PersonQuery.text("z")
                            .withTags(TagCriteria.anyOf(GIP, FORMER))),
                            "combined with a tag criterion"),
                    () -> assertEquals(List.of(persons.emil()), found(attached, PersonQuery.text("z")
                            .withTags(TagCriteria.anyOf(GIP, FORMER)).withBinding(PersonQuery.Binding.UNBOUND)),
                            "and with the binding"),
                    () -> assertEquals(List.of(), found(attached, PersonQuery.text("engineering")),
                            "a membership is not searched by the text"),
                    () -> assertEquals(List.of(), found(attached, PersonQuery.text("gip")), "nor is a tag"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-13 and GDR-NFR-3: a blank or over-long text is MALFORMED naming the position, and no detail, rendering or log record carries a query text")
    void shouldRefuseTextNamingThePositionOnly(@Remote LocalRemote remote) throws Exception {
        String secret = GitGenerators.distinctTexts().next();
        String tooLong = secret + "x".repeat(SearchText.MAX_LENGTH + 1 - secret.length());
        String longest = secret + "x".repeat(SearchText.MAX_LENGTH - secret.length());

        try (var attached = attached(remote)) {
            var directory = attached.directory();
            var blank = directory.find(PersonQuery.text("  "));
            var marksOnly = directory.find(PersonQuery.text("\u0301"));
            var long129 = directory.find(PersonQuery.text(tooLong));
            var long128 = directory.find(PersonQuery.text(longest));
            var query = PersonQuery.text(secret).withTags(TagCriteria.allOf(GIP));
            var none = directory.find(query);
            var withUnknownTag = directory.find(PersonQuery.text(secret).withTags(TagCriteria.allOf("catalogs/company/x")));

            assertAll(
                    () -> assertEquals(StoreOutcome.MALFORMED, blank.outcome(), "a blank text"),
                    () -> assertEquals("text: blank", blank.detail(), "its position and rule"),
                    () -> assertEquals(StoreOutcome.MALFORMED, marksOnly.outcome(), "a text of marks only"),
                    () -> assertEquals("text: blank", marksOnly.detail(), "is blank once folded"),
                    () -> assertEquals(StoreOutcome.MALFORMED, long129.outcome(), "129 characters"),
                    () -> assertEquals("text: longer than 128 characters", long129.detail(), "its position and rule"),
                    () -> assertEquals(List.of(), value(long128), "128 characters are searched"),
                    () -> assertEquals(List.of(), value(none), "the secret text matches nobody"),
                    () -> assertEquals(StoreOutcome.MALFORMED, withUnknownTag.outcome(), "a refusal beside a text"),
                    () -> assertFalse(query.toString().contains(secret), "the rendering of the query"),
                    () -> assertFalse(String.valueOf(none).contains(secret), "the rendering of the result"),
                    () -> assertFalse(String.valueOf(long129).contains(secret), "the rendering of the refusal"),
                    () -> assertFalse(String.valueOf(withUnknownTag).contains(secret),
                            "the rendering of the other refusal"),
                    () -> assertFalse(String.valueOf(directory).contains(secret), "the rendering of the directory"));
            for (String text : logTexts()) {
                assertFalse(text.contains(secret), () -> "a query text in the log: " + text);
            }
        }
    }

    @Test
    @DisplayName("GDR-DIR-13: a text holding an unpaired surrogate is MALFORMED naming the position, never an empty result")
    void shouldRefuseTextWithUnpairedSurrogate(@Remote LocalRemote remote) throws Exception {
        try (var attached = attached(remote)) {
            var directory = attached.directory();
            var alone = directory.find(PersonQuery.text("\uD800"));
            var within = directory.find(PersonQuery.text(word() + "\uDC00" + word()));
            var paired = directory.find(PersonQuery.text("\uD83D\uDE00"));

            assertAll(
                    () -> assertEquals(StoreOutcome.MALFORMED, alone.outcome(), "a high surrogate alone"),
                    () -> assertEquals("text: no well-formed text", alone.detail(), "its position and rule"),
                    () -> assertEquals(StoreOutcome.MALFORMED, within.outcome(), "a low surrogate within a text"),
                    () -> assertEquals("text: no well-formed text", within.detail(), "its position and rule"),
                    () -> assertEquals(List.of(), value(paired), "a surrogate pair is a text and is searched"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-13 and GDR-NFR-3: a membership whose team or role holds an unpaired surrogate is MALFORMED naming the position, never an empty result")
    void shouldRefuseMalformedMembership(@Remote LocalRemote remote) throws Exception {
        String unpaired = word() + "\uD83D";

        try (var attached = attached(remote)) {
            var directory = attached.directory();
            var team = directory.find(PersonQuery.anyMembership(Set.of(new Membership(unpaired, "catalogs/role/champion"))));
            var role = directory.find(PersonQuery.anyMembership(Set.of(PAYMENTS_CHAMPION,
                    new Membership("catalogs/team/payments", unpaired))).withSubTeams());

            assertAll(
                    () -> assertEquals(StoreOutcome.MALFORMED, team.outcome(), "a team that is no text"),
                    () -> assertEquals("anyMembership: a team or role that is no well-formed text", team.detail(),
                            "its position and rule"),
                    () -> assertEquals(StoreOutcome.MALFORMED, role.outcome(), "a role that is no text"),
                    () -> assertEquals("anyMembership: a team or role that is no well-formed text", role.detail(),
                            "its position and rule"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-13 and GDR-NFR-3: an unknown tag, a tag of a catalog that does not apply to persons and a text that is no reference are MALFORMED results naming the position, never the value")
    void shouldRefuseTagCriterionNamingThePositionOnly(@Remote LocalRemote remote) throws Exception {
        String secret = GitGenerators.distinctTexts().next();

        try (var attached = attached(remote)) {
            var directory = attached.directory();
            var unknown = directory.find(PersonQuery.tags(TagCriteria.allOf(GIP, "catalogs/company/" + secret)));
            var notForPersons = directory.find(PersonQuery.tags(TagCriteria.anyOf("catalogs/topic/privacy")));
            var noTagCatalog = directory.find(PersonQuery.tags(TagCriteria.allOf(GIP).andNoneOf(JAVA,
                    "catalogs/site/berlin")));
            var noCatalog = directory.find(PersonQuery.tags(TagCriteria.anyOf("catalogs/" + secret + "/gip")));
            var builtIn = directory.find(PersonQuery.tags(TagCriteria.anyOf("catalogs/team/payments")));
            var noReference = directory.find(PersonQuery.tags(TagCriteria.allOf(JAVA).andAnyOf(GIP, ACME,
                    "Company " + secret)));

            assertAll(
                    () -> assertEquals(StoreOutcome.MALFORMED, unknown.outcome(), "an unknown tag"),
                    () -> assertEquals("tags.allOf[1]: no entry of its tag catalog", unknown.detail(), "its position"),
                    () -> assertEquals(StoreOutcome.MALFORMED, notForPersons.outcome(),
                            "a tag of a catalog that applies to documents only"),
                    () -> assertEquals("tags.anyOf[0]: no tag catalog that applies to persons",
                            notForPersons.detail(), "its position"),
                    () -> assertEquals("tags.noneOf[1]: no tag catalog that applies to persons",
                            noTagCatalog.detail(), "an entry of a catalog that is no tag catalog"),
                    () -> assertEquals("tags.anyOf[0]: no tag catalog that applies to persons", noCatalog.detail(),
                            "a catalog the configuration does not hold"),
                    () -> assertEquals("tags.anyOf[0]: no tag catalog that applies to persons", builtIn.detail(),
                            "an entry of a built-in catalog"),
                    () -> assertEquals(StoreOutcome.MALFORMED, noReference.outcome(), "a text that is no reference"),
                    () -> assertEquals("tags.anyOf[2]: not of the form catalogs/<catalog>/<id>", noReference.detail(),
                            "its position"));
            for (StoreResult<?> refused : List.of(unknown, noCatalog, noReference)) {
                assertFalse(String.valueOf(refused).contains(secret), () -> "a tag in: " + refused);
            }
            for (String text : logTexts()) {
                assertFalse(text.contains(secret), () -> "a tag of a query in the log: " + text);
            }
        }
    }

    @Test
    @DisplayName("GDR-DIR-13: the binding lists the bound or the unbound entries, and confirmedBefore the bound entries last confirmed before the date")
    void shouldFindByBindingAndConfirmation(@Remote LocalRemote remote) throws Exception {
        try (var attached = attached(remote)) {
            Persons persons = attached.persons();

            assertAll(
                    () -> assertEquals(List.of(persons.renee(), persons.emil(), persons.hank()),
                            found(attached, PersonQuery.all().withBinding(PersonQuery.Binding.UNBOUND)),
                            "the unbound entries"),
                    () -> assertEquals(List.of(persons.administrator(), persons.zoe(), persons.carl(), persons.dora(),
                                    persons.frank(), persons.gina()),
                            found(attached, PersonQuery.all().withBinding(PersonQuery.Binding.BOUND)),
                            "the bound entries"),
                    () -> assertEquals(List.of(persons.renee()), found(attached, PersonQuery
                            .anyMembership(Set.of(PAYMENTS_CHAMPION, ENGINEERING_LEAD))
                            .withBinding(PersonQuery.Binding.UNBOUND)),
                            "the binding candidates of a first login: unbound and holding a membership"),
                    () -> assertEquals(List.of(persons.zoe()),
                            found(attached, PersonQuery.confirmedBefore(LocalDate.of(2025, 6, 2))),
                            "last confirmed before the date"),
                    () -> assertEquals(List.of(),
                            found(attached, PersonQuery.confirmedBefore(LocalDate.of(2025, 6, 1))),
                            "the date itself is not before it"),
                    () -> assertEquals(List.of(persons.administrator(), persons.zoe(), persons.carl(), persons.dora(),
                                    persons.frank(), persons.gina()),
                            found(attached, PersonQuery.confirmedBefore(TODAY)),
                            "an unbound entry is never due, whatever the date"),
                    () -> assertEquals(List.of(), found(attached, PersonQuery.confirmedBefore(TODAY)
                            .withBinding(PersonQuery.Binding.UNBOUND)), "nor with the binding asked for"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-5: confirmationDueBefore is today less the configured interval, and empty without one")
    void shouldComputeTheDateAConfirmationIsDueBefore(@Remote LocalRemote remote) throws Exception {
        var clock = Clock.fixed(TODAY.atStartOfDay().toInstant(ZoneOffset.UTC), ZoneOffset.UTC);
        Map<String, Object> yearly = TagFixtures.section(word());
        yearly.put("confirmation-interval", "P1Y6M");
        Map<String, Object> never = TagFixtures.section(word());
        never.put("confirmation-interval", "P1999999990Y");
        var withInterval = value(GitPersonDirectory.from(tree(yearly, GitPersonDirectory.PROVIDER_ID),
                new Pseudonyms()::next, () -> {
                }, clock));
        var beyondTheCalendar = value(GitPersonDirectory.from(tree(never, GitPersonDirectory.PROVIDER_ID),
                new Pseudonyms()::next, () -> {
                }, clock));

        try (var attached = attached(remote)) {
            assertAll(
                    () -> assertEquals(Optional.of(LocalDate.of(2025, 6, 1)),
                            withInterval.confirmationDueBefore(), "today less the interval"),
                    () -> assertEquals(Optional.empty(), attached.directory().confirmationDueBefore(),
                            "no interval, no entry is ever due"),
                    () -> assertEquals(Optional.empty(), beyondTheCalendar.confirmationDueBefore(),
                            "a date before the earliest one"),
                    () -> assertEquals(Optional.empty(), new GitPersonDirectory().confirmationDueBefore(),
                            "the unconfigured instance"),
                    () -> assertEquals(List.of(), found(attached, PersonQuery.confirmedBefore(
                            withInterval.confirmationDueBefore().orElseThrow())),
                            "the entry confirmed on that day is not yet due"),
                    () -> assertEquals(List.of(attached.persons().zoe()), found(attached, PersonQuery.confirmedBefore(
                            withInterval.confirmationDueBefore().orElseThrow().plusDays(1))),
                            "a day later it is"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-12 and GDR-DIR-13: while a tag catalog is unreadable a search naming one of its tags is UNAVAILABLE, and its stored tags are returned unchecked")
    void shouldBeUnavailableForAnUnreadableTagCatalog(@Remote LocalRemote remote) throws Exception {
        var files = TagFixtures.files();
        files.put(TagFixtures.SKILLS_FILE, TagFixtures.SKILLS + "- id: java\n  name: Java again\n");

        // the prefilled entry takes the tag of the readable catalog only: a write cannot set one of the unreadable
        try (var attached = attached(remote, files, List.of(GIP))) {
            Persons persons = attached.persons();
            var bySkill = attached.directory().find(PersonQuery.tags(TagCriteria.allOf(GIP).andAnyOf(JAVA)));
            var byUnknownSkill = attached.directory().find(PersonQuery.tags(TagCriteria.noneOf("catalogs/skill/unknown")));

            assertAll(
                    () -> assertEquals(StoreOutcome.UNAVAILABLE, bySkill.outcome(),
                            "a tag of the unreadable catalog cannot be searched"),
                    () -> assertEquals("tags.anyOf[0]: catalog: unreadable", bySkill.detail(), "its position"),
                    () -> assertEquals(StoreOutcome.UNAVAILABLE, byUnknownSkill.outcome(),
                            "nor can its existence be decided"),
                    () -> assertEquals("tags.noneOf[0]: catalog: unreadable", byUnknownSkill.detail(), "its position"),
                    () -> assertEquals(List.of(persons.zoe(), persons.renee()),
                            found(attached, PersonQuery.tags(TagCriteria.allOf(GIP))),
                            "a tag of a readable catalog is searched"),
                    () -> assertEquals(List.of(GIP, JAVA), tagsOf(attached, persons.zoe()),
                            "a stored tag of the unreadable catalog is returned unchecked"),
                    () -> assertEquals(List.of(JAVA), tagsOf(attached, persons.frank()),
                            "the tags the configuration alone refuses are still left out"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-13: the stored tags are checked against the snapshot handed in, so a search judges a tag in one way although the catalogs are reread meanwhile")
    void shouldCheckStoredTagsAgainstOneSnapshot(@Remote LocalRemote remote) throws Exception {
        try (var attached = attached(remote)) {
            CatalogSnapshot ofTheSearch = value(attached.catalogs().current());
            // a commit past the save step leaves the tag catalog without the tag, and the catalogs are reread
            var files = TagFixtures.files();
            files.put(TagFixtures.SKILLS_FILE, "entries:\n- id: audit\n  name: Audit\n");
            commitOnMain(attached.opened().repository(), files);
            attached.catalogs().refresh();
            List<String> stored = List.of(GIP, JAVA);

            var pinned = PersonTags.effective(stored, attached.catalogs(), ofTheSearch);
            var reread = PersonTags.effective(stored, attached.catalogs());
            var unchecked = PersonTags.effective(stored, attached.catalogs(), null);

            assertAll(
                    () -> assertEquals(List.of(GIP, JAVA), pinned, "the snapshot of the search still holds the tag"),
                    () -> assertEquals(List.of(GIP), reread, "the reread catalogs hold it no longer"),
                    () -> assertEquals(List.of(GIP, JAVA), unchecked, "without a snapshot the tags are unchecked"),
                    () -> assertEquals(List.of(), PersonTags.effective(List.of(), attached.catalogs(), ofTheSearch),
                            "an entry without tags holds none"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-13: while the catalogs are stale a search naming a tag or the teams below the team of a membership is UNAVAILABLE, every other search answers, also one that asks for the teams below without a membership")
    void shouldBeUnavailableForTagsWhileTheCatalogsAreStale(@Remote LocalRemote remote) throws Exception {
        try (var attached = attached(remote)) {
            Persons persons = attached.persons();
            // the catalogs and the directory read one clone: the catalogs alone are refreshed on the unreadable tip,
            // so the directory still serves the read before it
            commitMissingBlobOnMain(attached.opened().repository(), CatalogSnapshot.TEAMS);
            attached.catalogs().refresh();

            var byTag = attached.directory().find(PersonQuery.tags(TagCriteria.allOf(GIP)));
            var bySubTeams = attached.directory().find(PersonQuery.anyMembership(Set.of(PAYMENTS_CHAMPION))
                    .withSubTeams());
            var subTeamsOfNoMembership = attached.directory().find(PersonQuery.all().withSubTeams());
            var subTeamsOfNoMembershipWithText = attached.directory().find(PersonQuery.text(word())
                    .withSubTeams().withBinding(PersonQuery.Binding.BOUND));

            assertAll(
                    () -> assertEquals(StoreOutcome.UNAVAILABLE, byTag.outcome(), "a search naming a tag"),
                    () -> assertEquals(Catalogs.STALE, byTag.detail(), "the detail of the catalogs"),
                    () -> assertEquals(StoreOutcome.UNAVAILABLE, bySubTeams.outcome(), "a search over sub-teams"),
                    () -> assertEquals(Catalogs.STALE, bySubTeams.detail(), "the detail of the catalogs"),
                    () -> assertEquals(StoreOutcome.OK, subTeamsOfNoMembership.outcome(),
                            "without a membership there is no team to widen, so no catalog is read"),
                    () -> assertEquals(value(attached.directory().find(PersonQuery.all())),
                            value(subTeamsOfNoMembership), "and the search answers as without the option"),
                    () -> assertEquals(9, value(subTeamsOfNoMembership).size(), "every person of the fixture"),
                    () -> assertEquals(List.of(), value(subTeamsOfNoMembershipWithText),
                            "beside other criteria as well"),
                    () -> assertEquals(List.of(persons.renee()),
                            found(attached, PersonQuery.anyMembership(Set.of(PAYMENTS_CHAMPION))),
                            "a search that needs no catalog answers"),
                    () -> assertEquals(List.of(GIP, JAVA), tagsOf(attached, persons.zoe()),
                            "the stored tags are returned unchecked"),
                    () -> assertEquals(List.of(AUDIT), tagsOf(attached, persons.gina()),
                            "but for what the configuration alone decides: the cardinality"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-13: with includeSubTeams an unreadable team catalog makes the search UNAVAILABLE")
    void shouldBeUnavailableForSubTeamsOfAnUnreadableTeamCatalog(@Remote LocalRemote remote) throws Exception {
        var files = TagFixtures.files();
        files.put(CatalogSnapshot.TEAMS, TagFixtures.TEAMS + "- id: billing\n  name: Billing again\n");

        try (var attached = attached(remote, files, List.of(GIP, AUDIT))) {
            var widened = attached.directory().find(PersonQuery.anyMembership(Set.of(PAYMENTS_CHAMPION))
                    .withSubTeams());

            assertAll(
                    () -> assertEquals(StoreOutcome.UNAVAILABLE, widened.outcome(), "the chain cannot be walked"),
                    () -> assertEquals(GitPersonDirectory.SUB_TEAMS_UNREADABLE, widened.detail(), "the detail"),
                    () -> assertEquals(List.of(attached.persons().renee()),
                            found(attached, PersonQuery.anyMembership(Set.of(PAYMENTS_CHAMPION))),
                            "the named team alone is searched"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-13: before the attach and while stale the search is UNAVAILABLE, before any refusal of the query")
    void shouldBeUnavailableBeforeAttachAndWhileStale(@Remote LocalRemote remote) throws Exception {
        var detached = value(GitPersonDirectory.from(tree(TagFixtures.section(word()),
                GitPersonDirectory.PROVIDER_ID)));
        var beforeAttach = detached.find(PersonQuery.text(" "));

        try (var attached = attached(remote)) {
            commitMissingBlobOnMain(attached.opened().repository(), path(attached.persons().zoe()));
            attached.directory().refresh();

            var stale = attached.directory().find(PersonQuery.text(" "));

            assertAll(
                    () -> assertEquals(StoreOutcome.UNAVAILABLE, beforeAttach.outcome(), "before the attach"),
                    () -> assertEquals(GitPersonDirectory.NOT_ATTACHED, beforeAttach.detail(), "its detail"),
                    () -> assertEquals(StoreOutcome.UNAVAILABLE, stale.outcome(), "while stale"),
                    () -> assertEquals(GitPersonDirectory.STALE, stale.detail(), "its detail"),
                    () -> assertThrows(NullPointerException.class, () -> detached.find(null), "a null query"));
        }
    }
}
