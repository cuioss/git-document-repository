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
import static de.cuioss.git.document.directory.DirectoryFixtures.commitOnMain;
import static de.cuioss.git.document.directory.DirectoryFixtures.fileOnMain;
import static de.cuioss.git.document.directory.DirectoryFixtures.openPersons;
import static de.cuioss.git.document.directory.DirectoryFixtures.tree;
import static de.cuioss.git.document.directory.DirectoryFixtures.value;
import static de.cuioss.git.document.directory.DirectoryFixtures.word;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;


import de.cuioss.git.document.store.Caller;
import de.cuioss.git.document.store.PersonEntry;
import de.cuioss.git.document.store.PersonQuery;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.TagCriteria;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.TestLoggerFactory;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * GDR-DIR-1 and GDR-DIR-15: a configured catalog whose file or directory the tip does not hold, against a
 * {@code git-testing} local remote, through a real {@code StoreWriter}. Such a catalog is unreadable and not empty, so
 * a tag catalog without its file behaves as one with a broken file: the stored tags of a person and of a catalog entry
 * are returned unchecked, the catalog carrying such a tag stays readable, a search naming the catalog is
 * {@code UNAVAILABLE}, a write of tags is refused before anything is written, and the log names the missing file.
 * A built-in catalog without its file stays an empty list, and so does a catalog written with no entry.
 */
@EnableGeneratorController
@EnableTestLogger
@DisplayName("A configured catalog without its file: GDR-DIR-1, GDR-DIR-15")
class MissingCatalogFileTest {

    private static final String AUTHORITY = "https://idp.example";
    private static final String TEAM = DirectoryConfiguration.TEAM;
    private static final String GIP = "catalogs/company/gip";
    private static final String JAVA = "catalogs/skill/java";
    private static final String STANDARD = "standard";
    private static final String STANDARDS = "catalog/standards";
    private static final String UNREADABLE_CRITERION = "tags.allOf[0]: catalog: unreadable";

    /** The log message of a refused file: its code, then the file and the rule. */
    private static final String REFUSED = "GIT_DIRECTORY-101";

    @TempDir
    Path temp;

    /** The directory and the catalogs over one clone, with the bound person whose entry holds two tags. */
    private record Attached(GitPersonDirectory directory, Catalogs catalogs, DirectoryFixtures.Opened opened,
    Caller pair, String person) implements AutoCloseable {

        @Override
        public void close() {
            opened.close();
        }
    }

    /** The catalogs of the tag fixture, a directory catalog and one team that carries a tag of the companies. */
    private static Map<String, String> files() {
        var files = TagFixtures.files();
        files.put(CatalogSnapshot.TEAMS, TagFixtures.TEAMS + "  tags: [" + GIP + "]\n");
        files.put(STANDARDS + "/iso-27001.yaml", "id: iso-27001\nname: ISO 27001\n");
        return files;
    }

    /**
     * Commits the files and the entry of a bound person of GIP with the skill Java onto {@code main} and attaches the
     * catalogs and the directory to one clone.
     */
    private Attached attached(LocalRemote remote, Map<String, String> files) throws Exception {
        String person = new Pseudonyms().next();
        var pair = Caller.of(AUTHORITY, word());
        files.put(PersonIndex.PERSONS + person + ".yaml", String.join("\n",
                "subject-hash: " + value(SubjectHash.of(pair.authority(), pair.subject())),
                "confirmed: " + LocalDate.now().minusDays(1),
                "name: Zoe Miller",
                "memberships:",
                "  - team: catalogs/team/engineering",
                "    role: catalogs/role/lead",
                "initials: ZM",
                "tags:",
                "  - \"" + GIP + "\"",
                "  - \"" + JAVA + "\"",
                "since: 2026-11-17",
                ""));
        commitOnMain(remote.repository(), files);
        var alias = word();
        Map<String, Object> section = TagFixtures.section(alias);
        List<Object> configured = new ArrayList<>((List<?>) section.get("catalogs"));
        configured.add(Map.of("name", STANDARD, "directory", STANDARDS, "schema", TagFixtures.SCHEMA_FILE));
        section.put("catalogs", configured);
        Map<String, Object> tree = tree(section, GitPersonDirectory.PROVIDER_ID);
        var directory = value(GitPersonDirectory.from(tree));
        var catalogs = value(Catalogs.from(tree));
        var opened = openPersons(remote, alias, tree, temp, directory);
        value(catalogs.attach(opened.writer(), opened.repository()));
        value(directory.attach(opened.writer(), opened.repository(), catalogs));
        return new Attached(directory, catalogs, opened, pair, person);
    }

    /** The log messages that name a refused file. */
    private static List<String> refusedFiles() {
        return List.copyOf(TestLoggerFactory.getTestHandler().getRecords()).stream()
                .map(logRecord -> String.valueOf(logRecord.getMessage()))
                .filter(message -> message.contains(REFUSED))
                .toList();
    }

    private static boolean refused(String fileAndRule) {
        return refusedFiles().stream().anyMatch(message -> message.endsWith(fileAndRule));
    }

    @Test
    @DisplayName("GDR-DIR-15: a tag catalog whose file is missing is unreadable: the stored tags are returned, the catalog carrying one stays readable, a search naming it is UNAVAILABLE, a write of tags is refused, and GIT_DIRECTORY-101 names the file")
    void shouldTreatATagCatalogWithoutItsFileAsUnreadable(@Remote LocalRemote remote) throws Exception {
        var files = files();
        files.remove(TagFixtures.COMPANIES_FILE);

        try (var attached = attached(remote, files)) {
            var catalogs = attached.catalogs();
            var directory = attached.directory();
            var stored = assertInstanceOf(PersonEntry.Member.class, value(directory.entry(attached.person())),
                    "a member").tags();
            var carrying = catalogs.entry("catalogs/team/billing");
            var teamsByTag = catalogs.find(CatalogQuery.of(TEAM).withTags(TagCriteria.allOf(GIP)));
            var personsByTag = directory.find(PersonQuery.tags(TagCriteria.allOf(GIP)));
            var missing = catalogs.find(CatalogQuery.of(TagFixtures.COMPANY));
            var resolved = catalogs.entry(GIP);
            var written = directory.saveTags(attached.pair(), attestation(), attached.person(), stored);
            String entryFile = fileOnMain(remote.repository(), PersonIndex.PERSONS + attached.person() + ".yaml")
                    .orElseThrow();

            assertAll(
                    () -> assertEquals(List.of(GIP, JAVA), stored, "the stored tags are returned"),
                    () -> assertTrue(carrying.isOk(), () -> "the catalog carrying the tag stays readable: "
                            + carrying.outcome() + " " + carrying.detail()),
                    () -> assertEquals(List.of(GIP), value(carrying).tags(), "with its tag unchecked"),
                    () -> assertEquals(StoreOutcome.UNAVAILABLE, teamsByTag.outcome(),
                            "a catalog search naming a tag of the missing catalog"),
                    () -> assertEquals(UNREADABLE_CRITERION, teamsByTag.detail(), "the position of the criterion"),
                    () -> assertEquals(StoreOutcome.UNAVAILABLE, personsByTag.outcome(),
                            "a person search naming a tag of the missing catalog"),
                    () -> assertEquals(UNREADABLE_CRITERION, personsByTag.detail(), "the position of the criterion"),
                    () -> assertEquals(StoreOutcome.UNAVAILABLE, missing.outcome(), "a search of the missing catalog"),
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.MALFORMED), resolved.outcome(),
                            "a resolution in the missing catalog"),
                    () -> assertEquals(Catalogs.UNREADABLE, resolved.detail(), "the detail of that resolution"),
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.UNAVAILABLE), written.outcome(),
                            "a write of the tags just read"),
                    () -> assertEquals("tags[0]: " + Catalogs.UNREADABLE, written.detail(),
                            "names the position of the tag whose catalog cannot be read"),
                    () -> assertTrue(entryFile.contains(GIP), "the tag is still in the entry file on main"),
                    () -> assertTrue(refused(TagFixtures.COMPANIES_FILE + ": missing file"),
                            () -> "GIT_DIRECTORY-101 names the missing file and the rule: " + refusedFiles()));
        }
    }

    @Test
    @DisplayName("GDR-DIR-1: a directory catalog whose directory holds no file is unreadable, logged as a missing directory")
    void shouldTreatADirectoryCatalogWithoutItsDirectoryAsUnreadable(@Remote LocalRemote remote) throws Exception {
        var files = files();
        files.remove(STANDARDS + "/iso-27001.yaml");

        try (var attached = attached(remote, files)) {
            var missing = attached.catalogs().find(CatalogQuery.of(STANDARD));
            var resolved = attached.catalogs().entry("catalogs/" + STANDARD + "/iso-27001");

            assertAll(
                    () -> assertEquals(StoreOutcome.UNAVAILABLE, missing.outcome(), "a search of the missing catalog"),
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.MALFORMED), resolved.outcome(),
                            "a resolution in the missing catalog"),
                    () -> assertEquals(Catalogs.UNREADABLE, resolved.detail(), "the detail of that resolution"),
                    () -> assertTrue(refused(STANDARDS + ": missing directory"),
                            () -> "GIT_DIRECTORY-101 names the missing directory and the rule: " + refusedFiles()));
        }
    }

    @Test
    @DisplayName("GDR-DIR-1: a configured catalog that lacks its schema too is logged with its missing file or directory")
    void shouldNameTheMissingSourceOfACatalogWithoutItsSchema(@Remote LocalRemote remote) throws Exception {
        var files = files();
        files.remove(TagFixtures.SCHEMA_FILE);
        files.remove(TagFixtures.COMPANIES_FILE);
        files.remove(STANDARDS + "/iso-27001.yaml");

        try (var attached = attached(remote, files)) {
            var missing = attached.catalogs().find(CatalogQuery.of(STANDARD));

            assertAll(
                    () -> assertEquals(StoreOutcome.UNAVAILABLE, missing.outcome(), "a search of the missing catalog"),
                    () -> assertTrue(refused(TagFixtures.COMPANIES_FILE + ": missing file"),
                            () -> "GIT_DIRECTORY-101 names the missing file and the rule: " + refusedFiles()),
                    () -> assertTrue(refused(STANDARDS + ": missing directory"),
                            () -> "GIT_DIRECTORY-101 names the missing directory and the rule: " + refusedFiles()));
        }
    }

    @Test
    @DisplayName("GDR-DIR-1: a built-in catalog without its file is an empty list, and so are a list file with entries: [] and a directory that holds only catalog.meta.yaml")
    void shouldReadACatalogWrittenEmptyAndABuiltInWithoutItsFileAsEmpty(@Remote LocalRemote remote) throws Exception {
        var files = files();
        files.remove(CatalogSnapshot.COMMUNICATION_TYPES);
        files.put(TagFixtures.SITES_FILE, "entries: []\n");
        files.remove(STANDARDS + "/iso-27001.yaml");
        files.put(STANDARDS + "/" + CatalogSnapshot.META_FILE, "name: Standards\n");

        try (var attached = attached(remote, files)) {
            var catalogs = attached.catalogs();

            assertAll(
                    () -> assertEquals(List.of(), value(catalogs.find(CatalogQuery.of(
                            DirectoryConfiguration.COMMUNICATION_TYPE))), "the built-in catalog without its file"),
                    () -> assertEquals(List.of(), value(catalogs.find(CatalogQuery.of(TagFixtures.SITE))),
                            "the list file with entries: []"),
                    () -> assertEquals(List.of(), value(catalogs.find(CatalogQuery.of(STANDARD))),
                            "the directory that holds only its reserved file"),
                    () -> assertEquals(List.of(), refusedFiles(), "nothing is refused"));
        }
    }
}
