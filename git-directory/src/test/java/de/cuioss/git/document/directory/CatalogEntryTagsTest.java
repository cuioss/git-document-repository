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

import static de.cuioss.git.document.directory.DirectoryFixtures.commitMissingBlobOnMain;
import static de.cuioss.git.document.directory.DirectoryFixtures.commitOnMain;
import static de.cuioss.git.document.directory.DirectoryFixtures.open;
import static de.cuioss.git.document.directory.DirectoryFixtures.tree;
import static de.cuioss.git.document.directory.DirectoryFixtures.value;
import static de.cuioss.git.document.directory.DirectoryFixtures.word;
import static de.cuioss.git.document.directory.TagFixtures.COMPANIES;
import static de.cuioss.git.document.directory.TagFixtures.COMPANIES_FILE;
import static de.cuioss.git.document.directory.TagFixtures.COMPANY;
import static de.cuioss.git.document.directory.TagFixtures.SITE;
import static de.cuioss.git.document.directory.TagFixtures.SITES_FILE;
import static de.cuioss.git.document.directory.TagFixtures.SKILL;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.logging.LogRecord;
import java.util.stream.Stream;


import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.TagCriteria;
import de.cuioss.git.document.testing.GitGenerators;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.TestLoggerFactory;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * GDR-DIR-15 and the tag criteria of GDR-DIR-14 against a {@code git-testing} local remote, through a real
 * {@code StoreWriter}: the field {@code tags} of an entry of a role, a team, a communication type and an application
 * catalog, of a list file and of an entry file; the tag that makes its catalog unreadable; the tag catalog that
 * cannot be read; and the catalog search by the tags an entry holds. The catalog files are those of
 * {@link TagFixtures}, with a tag catalog {@code region} of the cardinality {@code many} that applies to entries only
 * and a catalog {@code standard} of one file per entry. The files are literals, being the contract the tests read.
 */
@EnableGeneratorController
@EnableTestLogger(rootLevel = TestLogLevel.TRACE)
@DisplayName("Tags on catalog entries and the catalog search by tags: GDR-DIR-14, GDR-DIR-15")
class CatalogEntryTagsTest {

    private static final String TEAM = DirectoryConfiguration.TEAM;
    private static final String REGION = "region";
    private static final String REGIONS_FILE = "catalog/regions.yaml";
    private static final String STANDARD = "standard";
    private static final String STANDARDS = "catalog/standards";
    private static final String GIP = "catalogs/company/gip";
    private static final String ACME = "catalogs/company/acme";
    private static final String FORMER = "catalogs/company/former";
    private static final String EMEA = "catalogs/region/emea";
    private static final String APAC = "catalogs/region/apac";
    private static final String UNREADABLE_CRITERION = "catalog: unreadable";

    /** The regions: a tag catalog of the cardinality {@code many} that applies to entries only. */
    private static final String REGIONS = """
            entries:
            - id: emea
              name: EMEA
            - id: apac
              name: APAC
            """;

    /** The teams of the fixture, three of them tagged; billing, the last, holds no tag. */
    private static final String TAGGED_TEAMS = """
            entries:
            - id: engineering
              name: Engineering
              tags: [catalogs/company/gip, catalogs/region/emea, catalogs/region/apac]
            - id: payments
              name: Payments
              parent: catalogs/team/engineering
              tags:
              - catalogs/region/emea
              - catalogs/company/acme
            - id: payments-api
              name: Payments API
              parent: catalogs/team/payments
              tags: [catalogs/company/former]
            - id: billing
              name: Billing
            """;

    @TempDir
    Path temp;

    /** The section of the fixture with the tag catalog {@code region} and the directory catalog {@code standard}. */
    private static Map<String, Object> section(String alias) {
        Map<String, Object> section = TagFixtures.section(alias);
        List<Object> catalogs = new ArrayList<>((List<?>) section.get("catalogs"));
        catalogs.add(Map.of("name", REGION, "file", REGIONS_FILE, "schema", TagFixtures.SCHEMA_FILE, "tag",
                Map.of("applies-to", List.of("entries"), "cardinality", "many")));
        catalogs.add(Map.of("name", STANDARD, "directory", STANDARDS, "schema", TagFixtures.SCHEMA_FILE));
        section.put("catalogs", catalogs);
        return section;
    }

    /** The files of the fixture with the regions and the tagged teams. */
    private static Map<String, String> files() {
        var files = TagFixtures.files();
        files.put(REGIONS_FILE, REGIONS);
        files.put(CatalogSnapshot.TEAMS, TAGGED_TEAMS);
        return files;
    }

    /** The files of the fixture with the last team, billing, holding a line more. */
    private static Map<String, String> withBilling(String line) {
        var files = files();
        files.put(CatalogSnapshot.TEAMS, TAGGED_TEAMS + "  " + line + "\n");
        return files;
    }

    /** Commits the files onto {@code main}, opens a writer and attaches new catalogs of the section to it. */
    private Attached attached(LocalRemote remote, Map<String, String> files) throws Exception {
        commitOnMain(remote.repository(), files);
        var alias = word();
        Map<String, Object> tree = tree(section(alias), DirectoryFixtures.EMPTY_DIRECTORY_ID);
        var catalogs = value(Catalogs.from(tree));
        var opened = open(remote, alias, tree, temp);
        value(catalogs.attach(opened.writer(), opened.repository()));
        return new Attached(catalogs, opened, remote);
    }

    private record Attached(Catalogs catalogs, DirectoryFixtures.Opened opened, LocalRemote remote)
            implements AutoCloseable {

        /** Commits the files onto {@code main} of the remote and has the clone fetch them, so the catalogs read them. */
        void publish(Map<String, String> files) throws Exception {
            commitOnMain(remote.repository(), files);
            value(opened.writer().fetch());
        }

        @Override
        public void close() {
            opened.close();
        }
    }

    /** The ids of the matches of a search, in their order. */
    private static List<String> ids(StoreResult<List<CatalogEntry>> found) {
        return value(found).stream().map(CatalogEntry::id).toList();
    }

    /** The ids of the teams whose tags satisfy the criteria. */
    private static List<String> teams(Catalogs catalogs, TagCriteria criteria) {
        return ids(catalogs.find(CatalogQuery.of(TEAM).withTags(criteria)));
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

    /** How many log records carry a rule in their message. */
    private static long logged(String rule) {
        return List.copyOf(TestLoggerFactory.getTestHandler().getRecords()).stream()
                .filter(logRecord -> String.valueOf(logRecord.getMessage()).contains(rule))
                .count();
    }

    @Test
    @DisplayName("GDR-DIR-15: a team returns the tags its entry holds, in their order, and the catalog search finds it by them")
    void shouldReturnAndFindEntryByItsTags(@Remote LocalRemote remote) throws Exception {
        try (var attached = attached(remote, files())) {
            var catalogs = attached.catalogs();
            var engineering = value(catalogs.entry("catalogs/team/engineering"));
            var payments = value(catalogs.entry("catalogs/team/payments"));
            var billing = value(catalogs.entry("catalogs/team/billing"));

            assertAll(
                    () -> assertEquals(List.of(GIP, EMEA, APAC), engineering.tags(), "a flow sequence, in its order"),
                    () -> assertEquals(List.of(EMEA, ACME), payments.tags(), "a block sequence, in its order"),
                    () -> assertEquals(List.of(), billing.tags(), "an entry without the field holds none"),
                    () -> assertEquals(Map.of(), engineering.fields(), "the tags are no free field"),
                    () -> assertEquals(List.of("engineering"), teams(catalogs, TagCriteria.allOf(GIP)),
                            "the search by one tag"),
                    () -> assertEquals(List.of("engineering", "payments"), teams(catalogs, TagCriteria.allOf(EMEA)),
                            "a tag two entries hold, in the declared order"),
                    () -> assertEquals(List.of("engineering"), teams(catalogs, TagCriteria.allOf(EMEA, APAC)),
                            "every tag of allOf"),
                    () -> assertEquals(List.of("engineering", "payments"),
                            teams(catalogs, TagCriteria.anyOf(GIP, ACME)), "at least one tag of anyOf"),
                    () -> assertEquals(List.of("billing", "payments-api"), teams(catalogs, TagCriteria.noneOf(EMEA)),
                            "no tag of noneOf: the untagged entry matches too"),
                    () -> assertEquals(List.of("payments"),
                            teams(catalogs, TagCriteria.allOf(EMEA).andNoneOf(GIP)), "the lists combined"),
                    () -> assertEquals(List.of("payments"), ids(catalogs.find(CatalogQuery.of(TEAM)
                            .withTags(TagCriteria.allOf(EMEA)).withText("pay"))), "the tags beside a text"),
                    () -> assertEquals(List.of("billing", "engineering", "payments", "payments-api"),
                            teams(catalogs, TagCriteria.none()), "no criterion restricts nothing"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-15: an entry of a role, a communication type, an application catalog and an entry file holds tags, which the schema of its catalog is not shown")
    void shouldReadTagsOfEveryCatalogOtherThanATagCatalog(@Remote LocalRemote remote) throws Exception {
        var files = files();
        files.put(CatalogSnapshot.ROLES, TagFixtures.ROLES + "  tags: [catalogs/company/acme]\n");
        files.put(CatalogSnapshot.COMMUNICATION_TYPES, DirectoryFixtures.COMMUNICATION_TYPES
                + "  tags: [catalogs/region/apac]\n");
        files.put(SITES_FILE, TagFixtures.SITES + "  tags: [catalogs/company/gip, catalogs/region/emea]\n");
        files.put(STANDARDS + "/bsi.yaml", "id: bsi\nname: BSI\ntags: [catalogs/region/emea]\n");
        files.put(STANDARDS + "/iso-27001.yaml", "id: iso-27001\nname: ISO 27001\ntags: []\n");

        try (var attached = attached(remote, files)) {
            var catalogs = attached.catalogs();
            var site = value(catalogs.entry("catalogs/site/berlin"));

            assertAll(
                    () -> assertEquals(List.of(ACME), value(catalogs.entry("catalogs/role/lead")).tags(), "a role"),
                    () -> assertEquals(List.of(APAC), value(catalogs.entry("catalogs/communication-type/fax")).tags(),
                            "a communication type"),
                    () -> assertEquals(List.of(GIP, EMEA), site.tags(),
                            "an application entry, whose schema allows no further key"),
                    () -> assertEquals(Map.of(), site.fields(), "the tags are no field of the schema"),
                    () -> assertEquals(List.of(EMEA), value(catalogs.entry("catalogs/standard/bsi")).tags(), "an entry file"),
                    () -> assertEquals(List.of(), value(catalogs.entry("catalogs/standard/iso-27001")).tags(),
                            "an empty sequence holds none"),
                    () -> assertEquals(List.of("lead"), ids(catalogs.find(CatalogQuery.of(DirectoryConfiguration.ROLE)
                            .withTags(TagCriteria.allOf(ACME)))), "the search of a built-in catalog"),
                    () -> assertEquals(List.of("fax"), ids(catalogs.find(CatalogQuery
                            .of(DirectoryConfiguration.COMMUNICATION_TYPE).withRetired()
                            .withTags(TagCriteria.anyOf(APAC)))), "a retired entry on request"),
                    () -> assertEquals(List.of(), ids(catalogs.find(CatalogQuery
                            .of(DirectoryConfiguration.COMMUNICATION_TYPE).withTags(TagCriteria.anyOf(APAC)))),
                            "and not without the request"),
                    () -> assertEquals(List.of("berlin"), ids(catalogs.find(CatalogQuery.of(SITE)
                            .withTags(TagCriteria.allOf(GIP, EMEA)))), "the search of an application catalog"),
                    () -> assertEquals(List.of("iso-27001"), ids(catalogs.find(CatalogQuery.of(STANDARD)
                            .withTags(TagCriteria.noneOf(EMEA)))), "the search of a catalog of one file per entry"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-15, GDR-DIR-11: a retired tag an entry holds is read, returned and searched")
    void shouldReadARetiredTag(@Remote LocalRemote remote) throws Exception {
        try (var attached = attached(remote, files())) {
            var catalogs = attached.catalogs();

            assertAll(
                    () -> assertTrue(value(catalogs.entry(FORMER)).retired(), "the fixture's tag is retired"),
                    () -> assertEquals(List.of(FORMER), value(catalogs.entry("catalogs/team/payments-api")).tags(),
                            "the entry holds it"),
                    () -> assertEquals(List.of("payments-api"), teams(catalogs, TagCriteria.allOf(FORMER)),
                            "and a query may name it"));
        }
    }

    /** The lines that give an entry of a tag catalog a field {@code tags}. */
    static Stream<Arguments> tagsInATagCatalog() {
        return Stream.of(
                Arguments.of("a valid tag of another tag catalog", "tags: [catalogs/region/emea]"),
                Arguments.of("a tag of its own catalog", "tags: [catalogs/company/gip]"),
                Arguments.of("an empty sequence", "tags: []"),
                Arguments.of("no value", "tags:"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("tagsInATagCatalog")
    @DisplayName("GDR-DIR-15: an entry of a tag catalog holding a field tags makes its catalog unreadable")
    void shouldRefuseTagsInATagCatalog(String description, String line, @Remote LocalRemote remote)
            throws Exception {
        var files = files();
        files.put(COMPANIES_FILE, COMPANIES + "  " + line + "\n");

        try (var attached = attached(remote, files)) {
            var catalogs = attached.catalogs();
            var resolved = catalogs.entry(GIP);
            var listed = catalogs.find(CatalogQuery.of(COMPANY));

            assertAll(description,
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.MALFORMED), resolved.outcome(),
                            "the tag catalog is unreadable"),
                    () -> assertEquals(Catalogs.UNREADABLE, resolved.detail(), "the detail"),
                    () -> assertEquals(StoreOutcome.UNAVAILABLE, listed.outcome(), "and is not listed"),
                    () -> assertEquals(List.of("apac", "emea"), ids(catalogs.find(CatalogQuery.of(REGION))),
                            "the other tag catalog stays readable"),
                    () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN, COMPANIES_FILE
                            + ": entries[3].tags: an entry of a tag catalog holds no tags"));
        }
    }

    /** The fields {@code tags} that make the catalog of their entry unreadable: the line, the rule, a planted value. */
    static Stream<Arguments> refusedTags() {
        String planted = GitGenerators.distinctTexts().next();
        return Stream.of(
                Arguments.of("malformed: a scalar", "tags: catalogs/company/gip", "tags: not a sequence", "catalogs/company/gip"),
                Arguments.of("malformed: no value", "tags: # " + planted, "tags: not a sequence", planted),
                Arguments.of("malformed: a mapping", "tags: {company: " + planted + "}", "tags: not a sequence", planted),
                Arguments.of("malformed: a text that is no reference", "tags: [catalogs/region/emea, Company " + planted + "]",
                        "tags[1]: not of the form catalogs/<catalog>/<id>", planted),
                Arguments.of("malformed: an item that is no text", "tags: [[" + planted + "]]",
                        "tags[0]: not of the form catalogs/<catalog>/<id>", planted),
                Arguments.of("malformed: a tag twice", "tags: [catalogs/region/emea, catalogs/region/apac, catalogs/region/emea]",
                        "tags[2]: a duplicate", "catalogs/region/emea"),
                Arguments.of("unknown: no entry of its tag catalog", "tags: [catalogs/company/gip, catalogs/region/" + planted + "]",
                        "tags[1]: no entry of its tag catalog", planted),
                Arguments.of("not applying to entries: a tag catalog of persons", "tags: [catalogs/skill/java]",
                        "tags[0]: no tag catalog that applies to entries", "catalogs/skill/java"),
                Arguments.of("not applying to entries: a tag catalog of documents", "tags: [catalogs/topic/privacy]",
                        "tags[0]: no tag catalog that applies to entries", "catalogs/topic/privacy"),
                Arguments.of("not applying to entries: a catalog that is no tag catalog", "tags: [catalogs/site/berlin]",
                        "tags[0]: no tag catalog that applies to entries", "catalogs/site/berlin"),
                Arguments.of("not applying to entries: a built-in catalog", "tags: [catalogs/region/apac, catalogs/team/payments]",
                        "tags[1]: no tag catalog that applies to entries", "catalogs/team/payments"),
                Arguments.of("not applying to entries: a name that is no catalog", "tags: [catalogs/" + planted + "/gip]",
                        "tags[0]: no tag catalog that applies to entries", planted),
                Arguments.of("above the cardinality: a second tag of a catalog of the cardinality one",
                        "tags: [catalogs/company/gip, catalogs/region/emea, catalogs/company/acme]",
                        "tags[2]: a second tag of a catalog of the cardinality one", "catalogs/company/acme"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("refusedTags")
    @DisplayName("GDR-DIR-15 and GDR-NFR-3: an invalid tag makes the catalog of its entry unreadable, logged with its position and never its value")
    void shouldRefuseInvalidTag(String description, String line, String rule, String value,
            @Remote LocalRemote remote) throws Exception {
        try (var attached = attached(remote, withBilling(line))) {
            var catalogs = attached.catalogs();
            var resolved = catalogs.entry("catalogs/team/engineering");
            var listed = catalogs.find(CatalogQuery.of(TEAM));

            assertAll(description,
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.MALFORMED), resolved.outcome(),
                            "the catalog of the entry is unreadable"),
                    () -> assertEquals(Catalogs.UNREADABLE, resolved.detail(), "the detail names no value"),
                    () -> assertEquals(StoreOutcome.UNAVAILABLE, listed.outcome(), "and is not listed"),
                    () -> assertEquals(StoreOutcome.MALFORMED, catalogs.resolve(TEAM, "billing").outcome(),
                            "nor resolved"),
                    () -> assertTrue(value(catalogs.resolve(COMPANY, "gip")), "the tag catalogs stay readable"),
                    () -> assertTrue(value(catalogs.resolve(DirectoryConfiguration.ROLE, "lead")),
                            "and so do the other catalogs"),
                    () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN, "GIT_DIRECTORY-101"),
                    () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                            CatalogSnapshot.TEAMS + ": entries[3]." + rule),
                    () -> LogAsserts.assertNoLogMessagePresent(TestLogLevel.WARN, value));
        }
    }

    @Test
    @DisplayName("GDR-DIR-15: an invalid tag in an entry file makes its catalog unreadable, logged with the path of the file")
    void shouldRefuseInvalidTagOfAnEntryFile(@Remote LocalRemote remote) throws Exception {
        var files = files();
        files.put(STANDARDS + "/bsi.yaml", "id: bsi\nname: BSI\ntags: [catalogs/region/emea, catalogs/region/nowhere]\n");
        files.put(STANDARDS + "/iso-27001.yaml", "id: iso-27001\nname: ISO 27001\n");

        try (var attached = attached(remote, files)) {
            var catalogs = attached.catalogs();
            var unknown = catalogs.find(CatalogQuery.of(STANDARD));
            files.put(STANDARDS + "/bsi.yaml", "id: bsi\nname: BSI\ntags: [catalogs/skill/java]\n");
            attached.publish(files);
            var notForEntries = catalogs.find(CatalogQuery.of(STANDARD));
            files.put(STANDARDS + "/bsi.yaml", "id: bsi\nname: BSI\ntags: [catalogs/region/emea]\n");
            attached.publish(files);

            assertAll(
                    () -> assertEquals(StoreOutcome.UNAVAILABLE, unknown.outcome(), "an unknown tag"),
                    () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                            STANDARDS + "/bsi.yaml: the root.tags[1]: no entry of its tag catalog"),
                    () -> assertEquals(StoreOutcome.UNAVAILABLE, notForEntries.outcome(),
                            "a tag of a catalog that does not apply to entries"),
                    () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                            STANDARDS + "/bsi.yaml: the root.tags[0]: no tag catalog that applies to entries"),
                    () -> assertEquals(List.of("bsi", "iso-27001"), ids(catalogs.find(CatalogQuery.of(STANDARD))),
                            "the repaired file makes the catalog readable again"));
        }
    }

    @Test
    // the tag catalog region is unreadable at first, so the teams are read with their region tags unchecked, one of
    // them naming no entry; the repair of the tag catalog alone then lets the unchanged teams be judged again
    @DisplayName("GDR-DIR-15: while a tag catalog cannot be read, the catalogs carrying its tags stay readable with those tags unchecked, and a search naming one is UNAVAILABLE")
    void shouldKeepCatalogsReadableWhileTheirTagCatalogIsUnreadable(@Remote LocalRemote remote) throws Exception {
        String rule = "entries[3].tags[1]: no entry of its tag catalog";
        var files = withBilling("tags: [catalogs/company/gip, catalogs/region/latam]");
        files.put(REGIONS_FILE, REGIONS + "- id: emea\n  name: EMEA again\n");

        try (var attached = attached(remote, files)) {
            var catalogs = attached.catalogs();
            var whileUnreadable = value(catalogs.entry("catalogs/team/billing")).tags();
            var byReadableTag = teams(catalogs, TagCriteria.allOf(GIP));
            var byUnreadableTag = catalogs.find(CatalogQuery.of(TEAM).withTags(TagCriteria.allOf(GIP).andAnyOf(EMEA)));
            var byUnknownTagOfUnreadable = catalogs.find(CatalogQuery.of(TEAM)
                    .withTags(TagCriteria.noneOf("catalogs/region/" + word())));
            long loggedWhileUnreadable = logged(rule);
            var teamsWhileUnreadable = Objects.requireNonNull(catalogs.snapshot()).entries(TEAM);

            files.put(REGIONS_FILE, REGIONS);
            attached.publish(files);
            var afterRepair = catalogs.find(CatalogQuery.of(TEAM));
            var resolvedAfterRepair = catalogs.entry("catalogs/team/engineering");
            long loggedAfterRepair = logged(rule);

            files.put("README.md", word());
            attached.publish(files);
            var afterAnotherCommit = catalogs.find(CatalogQuery.of(TEAM));
            long loggedAfterAnotherCommit = logged(rule);

            files.put(REGIONS_FILE, REGIONS + "- id: latam\n  name: LATAM\n");
            attached.publish(files);
            var teamsAfterNewTag = Objects.requireNonNull(catalogs.snapshot()).entries(TEAM);

            assertAll(
                    () -> assertEquals(List.of(GIP, "catalogs/region/latam"), whileUnreadable,
                            "the tags of an unreadable tag catalog are returned unchecked"),
                    () -> assertEquals(List.of("billing", "engineering"), byReadableTag,
                            "a tag of a readable tag catalog is searched"),
                    () -> assertEquals(StoreOutcome.UNAVAILABLE, byUnreadableTag.outcome(),
                            "a search naming a tag of the unreadable tag catalog"),
                    () -> assertEquals("tags.anyOf[0]: " + UNREADABLE_CRITERION, byUnreadableTag.detail(),
                            "names the position of the criterion"),
                    () -> assertEquals(StoreOutcome.UNAVAILABLE, byUnknownTagOfUnreadable.outcome(),
                            "never as an unknown tag"),
                    () -> assertEquals("tags.noneOf[0]: " + UNREADABLE_CRITERION, byUnknownTagOfUnreadable.detail(),
                            "its position"),
                    () -> assertEquals(0, loggedWhileUnreadable, "nothing is refused for the unchecked tag"),
                    () -> assertEquals(StoreOutcome.UNAVAILABLE, afterRepair.outcome(),
                            "once the tag catalog is readable the unknown tag makes the teams unreadable"),
                    () -> assertEquals(Catalogs.UNREADABLE, resolvedAfterRepair.detail(), "for a resolution as well"),
                    () -> assertEquals(1, loggedAfterRepair, "logged with the position of the tag"),
                    () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                            CatalogSnapshot.TEAMS + ": " + rule),
                    () -> assertEquals(StoreOutcome.UNAVAILABLE, afterAnotherCommit.outcome(),
                            "a commit that changes no catalog leaves the teams unreadable"),
                    () -> assertEquals(1, loggedAfterAnotherCommit, "and logs the same refusal no second time"),
                    () -> assertEquals(List.of(GIP, "catalogs/region/latam"), value(catalogs.entry("catalogs/team/billing")).tags(),
                            "a tag catalog that gains the entry makes the teams readable again"),
                    () -> assertSame(teamsWhileUnreadable, teamsAfterNewTag,
                            "the unchanged teams were parsed once and reused by every read"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-15: a tag that names an entry its tag catalog leaves out makes the catalog of its entry unreadable")
    void shouldRefuseTagNamingALeftOutEntry(@Remote LocalRemote remote) throws Exception {
        var files = withBilling("tags: [catalogs/region/7]");
        files.put(REGIONS_FILE, REGIONS + "- id: 007\n  name: Seven\n");

        try (var attached = attached(remote, files)) {
            var catalogs = attached.catalogs();

            assertAll(
                    () -> assertEquals(List.of("apac", "emea"), ids(catalogs.find(CatalogQuery.of(REGION))),
                            "the tag catalog is readable without the entry it leaves out"),
                    () -> assertEquals(StoreOutcome.UNAVAILABLE, catalogs.find(CatalogQuery.of(TEAM)).outcome(),
                            "the tag names no entry the tag catalog serves"),
                    () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                            CatalogSnapshot.TEAMS + ": entries[3].tags[0]: no entry of its tag catalog"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-14 and GDR-NFR-3: a tag criterion that is no reference, names no tag catalog applying to entries or names no entry is MALFORMED naming the position, never the value")
    void shouldRefuseTagCriterionNamingThePositionOnly(@Remote LocalRemote remote) throws Exception {
        String secret = GitGenerators.distinctTexts().next();

        try (var attached = attached(remote, files())) {
            var catalogs = attached.catalogs();
            var noReference = catalogs.find(CatalogQuery.of(TEAM).withTags(TagCriteria.allOf(GIP, "Company "
                    + secret)));
            var notForEntries = catalogs.find(CatalogQuery.of(TEAM).withTags(TagCriteria.anyOf("catalogs/skill/java")));
            var noTagCatalog = catalogs.find(CatalogQuery.of(TEAM).withTags(TagCriteria.allOf(GIP)
                    .andNoneOf(EMEA, "catalogs/site/berlin")));
            var noCatalog = catalogs.find(CatalogQuery.of(TEAM).withTags(TagCriteria.anyOf("catalogs/" + secret + "/gip")));
            var unknown = catalogs.find(CatalogQuery.of(TEAM).withTags(TagCriteria.noneOf(EMEA, "catalogs/region/"
                    + secret)));
            var beforeTheText = catalogs.find(CatalogQuery.of(TEAM).withText(" ")
                    .withTags(TagCriteria.allOf("catalogs/region/" + secret)));
            var afterTheCatalog = catalogs.find(CatalogQuery.of("no-catalog")
                    .withTags(TagCriteria.allOf("catalogs/region/" + secret)));
            var query = CatalogQuery.of(TEAM).withText(secret).withTags(TagCriteria.allOf(GIP));

            assertAll(
                    () -> assertEquals(StoreOutcome.MALFORMED, noReference.outcome(), "a text that is no reference"),
                    () -> assertEquals("tags.allOf[1]: not of the form catalogs/<catalog>/<id>", noReference.detail(),
                            "its position"),
                    () -> assertEquals(StoreOutcome.MALFORMED, notForEntries.outcome(),
                            "a tag of a catalog that applies to persons only"),
                    () -> assertEquals("tags.anyOf[0]: no tag catalog that applies to entries",
                            notForEntries.detail(), "its position"),
                    () -> assertEquals("tags.noneOf[1]: no tag catalog that applies to entries",
                            noTagCatalog.detail(), "an entry of a catalog that is no tag catalog"),
                    () -> assertEquals("tags.anyOf[0]: no tag catalog that applies to entries", noCatalog.detail(),
                            "a name that is no catalog"),
                    () -> assertEquals(StoreOutcome.MALFORMED, unknown.outcome(), "an unknown tag"),
                    () -> assertEquals("tags.noneOf[1]: no entry of its tag catalog", unknown.detail(),
                            "its position"),
                    () -> assertEquals("text: blank", beforeTheText.detail(), "the text is refused before the tags"),
                    () -> assertEquals(Catalogs.NO_CATALOG, afterTheCatalog.detail(),
                            "and the catalog before both"),
                    () -> assertFalse(query.toString().contains(secret), "the rendering of a query with tags"));
            for (String text : logTexts()) {
                assertFalse(text.contains(secret), () -> "a criterion in the log: " + text);
            }
        }
    }

    @Test
    @DisplayName("GDR-DIR-14, GDR-DIR-15: the entries of a tag catalog hold no tags, so a tag criterion matches none of them and noneOf all")
    void shouldSearchATagCatalogByTags(@Remote LocalRemote remote) throws Exception {
        try (var attached = attached(remote, files())) {
            var catalogs = attached.catalogs();

            assertAll(
                    () -> assertEquals(List.of(), ids(catalogs.find(CatalogQuery.of(COMPANY)
                            .withTags(TagCriteria.allOf(GIP)))), "a tag is not tagged with itself"),
                    () -> assertEquals(List.of("gip", "acme", "beta"), ids(catalogs.find(CatalogQuery.of(COMPANY)
                            .withTags(TagCriteria.noneOf(EMEA)))), "every entry holds none"),
                    () -> assertEquals(List.of(), value(catalogs.entry(GIP)).tags(), "a tag holds no tags"),
                    () -> assertEquals(List.of("audit", "java"), ids(catalogs.find(CatalogQuery.of(SKILL))),
                            "a search without tag criteria reads no tag catalog"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-14: before the attach and after a failed read a search with tag criteria is UNAVAILABLE, before the refusal of a criterion")
    void shouldAnswerUnavailableBeforeATagCriterionIsRefused(@Remote LocalRemote remote) throws Exception {
        var detached = value(Catalogs.from(tree(section(word()), DirectoryFixtures.EMPTY_DIRECTORY_ID)));
        var query = CatalogQuery.of(TEAM).withTags(TagCriteria.allOf("no reference"));
        var beforeAttach = detached.find(query);

        try (var attached = attached(remote, files())) {
            var catalogs = attached.catalogs();
            var attachedRefusal = catalogs.find(query);
            commitMissingBlobOnMain(attached.opened().repository(), CatalogSnapshot.ROLES);
            catalogs.refresh();
            var stale = catalogs.find(query);

            assertAll(
                    () -> assertEquals(StoreOutcome.UNAVAILABLE, beforeAttach.outcome(), "before the attach"),
                    () -> assertEquals(Catalogs.NOT_ATTACHED, beforeAttach.detail(), "its detail"),
                    () -> assertEquals(StoreOutcome.MALFORMED, attachedRefusal.outcome(), "the control: refused"),
                    () -> assertEquals(StoreOutcome.UNAVAILABLE, stale.outcome(), "after a failed read"),
                    () -> assertEquals(Catalogs.STALE, stale.detail(), "its detail"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-15: a commit that changes only a tag catalog reuses the catalogs carrying its tags and judges their tags again")
    void shouldJudgeTheTagsOfAReusedCatalogAgain(@Remote LocalRemote remote) throws Exception {
        var files = files();

        try (var attached = attached(remote, files)) {
            var catalogs = attached.catalogs();
            var before = Objects.requireNonNull(catalogs.snapshot()).entries(TEAM);

            files.put(REGIONS_FILE, REGIONS.replace("  name: APAC\n", "  name: APAC\n  retired: true\n"));
            attached.publish(files);
            var afterRetirement = Objects.requireNonNull(catalogs.snapshot()).entries(TEAM);
            var heldRetired = value(catalogs.entry("catalogs/team/engineering")).tags();

            files.put(REGIONS_FILE, "entries:\n- id: emea\n  name: EMEA\n");
            attached.publish(files);
            var afterRemoval = catalogs.find(CatalogQuery.of(TEAM));

            assertAll(
                    () -> assertSame(before, afterRetirement, "the teams are not parsed again"),
                    () -> assertEquals(List.of(GIP, EMEA, APAC), heldRetired,
                            "a tag retired meanwhile stays with the entry that holds it"),
                    () -> assertEquals(StoreOutcome.UNAVAILABLE, afterRemoval.outcome(),
                            "a tag whose entry a commit outside the check removed makes the teams unreadable"),
                    () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                            CatalogSnapshot.TEAMS + ": entries[0].tags[2]: no entry of its tag catalog"));
        }
    }
}
