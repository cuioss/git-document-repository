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
import static de.cuioss.git.document.directory.TagFixtures.SKILL;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.logging.LogRecord;
import java.util.stream.Stream;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.TagCatalog;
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
 * GDR-DIR-9, GDR-DIR-10, GDR-DIR-11 and GDR-DIR-14 against a {@code git-testing} local remote, through a real
 * {@code StoreWriter}: the catalog search {@link Catalogs#find(CatalogQuery)} with its declared order and its text
 * criterion, the texts of a catalog and of an entry per language, the display attributes of an entry, the
 * declarations of the tag catalogs and the reserved file of a catalog of one file per entry. The catalog files are
 * those of {@link TagFixtures}.
 */
@EnableGeneratorController
@EnableTestLogger(rootLevel = TestLogLevel.TRACE)
@DisplayName("Catalog search, texts per language, order and display attributes: GDR-DIR-9, -10, -11, -14")
class CatalogSearchTest {

    private static final String STANDARD = "standard";
    private static final String STANDARDS = "catalog/standards";

    @TempDir
    Path temp;

    /** The catalogs of the fixture's section, unattached. */
    private static Catalogs catalogs(String alias) {
        return value(Catalogs.from(tree(TagFixtures.section(alias), DirectoryFixtures.EMPTY_DIRECTORY_ID)));
    }

    /** Commits the files onto {@code main}, opens a writer and attaches new catalogs of the fixture to it. */
    private Attached attached(LocalRemote remote, Map<String, String> files) throws Exception {
        commitOnMain(remote.repository(), files);
        var alias = word();
        var catalogs = catalogs(alias);
        var opened = open(remote, alias, tree(TagFixtures.section(alias), DirectoryFixtures.EMPTY_DIRECTORY_ID),
                temp);
        value(catalogs.attach(opened.writer(), opened.repository()));
        return new Attached(catalogs, opened);
    }

    private record Attached(Catalogs catalogs, DirectoryFixtures.Opened opened) implements AutoCloseable {

        @Override
        public void close() {
            opened.close();
        }
    }

    /** The ids of the matches of a search, in their order. */
    private static List<String> ids(StoreResult<List<CatalogEntry>> found) {
        return value(found).stream().map(CatalogEntry::id).toList();
    }

    /** The files of the fixture with the companies replaced. */
    private static Map<String, String> withCompanies(String companies) {
        var files = TagFixtures.files();
        files.put(COMPANIES_FILE, companies);
        return files;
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
    @DisplayName("GDR-DIR-14: find lists a catalog without its retired entries and, on request, with them")
    void shouldListCatalogWithAndWithoutRetiredEntries(@Remote LocalRemote remote) throws Exception {
        try (var attached = attached(remote, TagFixtures.files())) {
            var current = attached.catalogs().find(CatalogQuery.of(SKILL));
            var all = attached.catalogs().find(CatalogQuery.of(SKILL).withRetired());

            assertAll(
                    () -> assertEquals(List.of("audit", "java"), ids(current), "the current entries"),
                    () -> assertEquals(List.of("audit", "cobol", "java"), ids(all), "the retired entry included"),
                    () -> assertTrue(value(all).get(1).retired(), "the retired entry is returned as retired"),
                    () -> assertEquals(List.of("champion", "lead"),
                            ids(attached.catalogs().find(CatalogQuery.of(DirectoryConfiguration.ROLE))),
                            "a built-in catalog is listed as well"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-9: find lists the entries in the declared order, the entries the order leaves out in id order, and in id order without one")
    void shouldListInDeclaredOrderWithIdOrderAsFallback(@Remote LocalRemote remote) throws Exception {
        try (var attached = attached(remote, TagFixtures.files())) {
            var ordered = attached.catalogs().find(CatalogQuery.of(COMPANY).withRetired());
            var withoutRetired = attached.catalogs().find(CatalogQuery.of(COMPANY));
            var byId = attached.catalogs().find(CatalogQuery.of(DirectoryConfiguration.TEAM));

            assertAll(
                    () -> assertEquals(List.of("gip", "acme", "beta", "former"), ids(ordered),
                            "the two ordered ids first, the others by id"),
                    () -> assertEquals(List.of("gip", "acme", "beta"), ids(withoutRetired),
                            "the order holds without the retired entry"),
                    () -> assertEquals(List.of("billing", "engineering", "payments", "payments-api"), ids(byId),
                            "a catalog without an order is listed by id, not by its file"));
        }
    }

    /** The orders that make their catalog unreadable, each with its rule. */
    static Stream<Arguments> refusedOrders() {
        return Stream.of(
                Arguments.of("order: gip", "the root.order: not a sequence"),
                Arguments.of("order:", "the root.order: not a sequence"),
                Arguments.of("order: [gip, 7]", "the root.order[1]: not an id of the form [A-Za-z0-9_-]+"),
                Arguments.of("order: [gip, unknown]", "the root.order[1]: no entry of the catalog"),
                Arguments.of("order: [gip, acme, gip]", "the root.order[2]: a duplicate id"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("refusedOrders")
    @DisplayName("GDR-DIR-9: an order that is no list of ids of the catalog's entries, each once, makes the catalog unreadable")
    void shouldRefuseOrder(String order, String rule, @Remote LocalRemote remote) throws Exception {
        try (var attached = attached(remote, withCompanies(COMPANIES.replace("order: [gip, acme]", order)))) {
            var listed = attached.catalogs().find(CatalogQuery.of(COMPANY));

            assertAll(
                    () -> assertTrue(COMPANIES.contains("order: [gip, acme]"), "the fixture holds the valid order"),
                    () -> assertEquals(StoreOutcome.UNAVAILABLE, listed.outcome(), "an unreadable catalog is not listed"),
                    () -> assertEquals(Catalogs.UNREADABLE, listed.detail(), "the detail"),
                    () -> assertEquals(StoreOutcome.MALFORMED, attached.catalogs().resolve(COMPANY, "gip").outcome(),
                            "and resolves nothing"),
                    () -> assertEquals(List.of("audit", "java"), ids(attached.catalogs().find(CatalogQuery.of(SKILL))),
                            "the other catalogs stay readable"),
                    () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN, COMPANIES_FILE + ": " + rule));
        }
    }

    @Test
    @DisplayName("GDR-DIR-10: a tag entry carries description, color and icon, an entry without them carries none")
    void shouldReadDisplayAttributes(@Remote LocalRemote remote) throws Exception {
        try (var attached = attached(remote, TagFixtures.files())) {
            var gip = value(attached.catalogs().entry("catalogs/company/gip"));
            var acme = value(attached.catalogs().entry("catalogs/company/acme"));

            assertAll(
                    () -> assertEquals("Employees and contractors of GIP", gip.description(), "the description"),
                    () -> assertEquals("#0969da", gip.display().color(), "the color"),
                    () -> assertEquals("building", gip.display().icon(), "the icon"),
                    () -> assertEquals(Map.of(), gip.fields(), "neither is left among the free fields"),
                    () -> assertNull(acme.description(), "no description"),
                    () -> assertEquals(CatalogEntry.Display.none(), acme.display(), "no color and no icon"),
                    () -> assertNull(acme.display().color(), "the absent color"),
                    () -> assertNull(acme.display().icon(), "the absent icon"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-10: a role and a team carry the display attributes as an application entry does")
    void shouldReadDisplayAttributesOfBuiltInCatalogs(@Remote LocalRemote remote) throws Exception {
        var files = TagFixtures.files();
        files.put(CatalogSnapshot.ROLES, TagFixtures.ROLES + "- id: auditor\n  name: Auditor\n  color: '#AA00ff'\n");
        files.put(CatalogSnapshot.TEAMS, TagFixtures.TEAMS + "- id: platform\n  name: Platform\n  icon: server-2\n");

        try (var attached = attached(remote, files)) {
            var role = value(attached.catalogs().entry("catalogs/role/auditor"));
            var team = value(attached.catalogs().entry("catalogs/team/platform"));

            assertAll(
                    () -> assertEquals(new CatalogEntry.Display("#AA00ff", null), role.display(), "the role's color"),
                    () -> assertEquals(new CatalogEntry.Display(null, "server-2"), team.display(), "the team's icon"));
        }
    }

    /** The display attributes that make their catalog unreadable: the line of the entry, its rule, a planted value. */
    static Stream<Arguments> refusedDisplayAttributes() {
        String planted = GitGenerators.distinctTexts().next();
        return Stream.of(
                Arguments.of("an invalid color: a name", "color: " + planted, "color: not of the form #rrggbb",
                        planted),
                Arguments.of("an invalid color: five digits", "color: '#" + "12345'", "color: not of the form #rrggbb",
                        "12345"),
                Arguments.of("an invalid color: a number", "color: 969", "color: not of the form #rrggbb", "969"),
                Arguments.of("an invalid color: no value", "color:", "color: not of the form #rrggbb", "null"),
                Arguments.of("an invalid icon: an upper-case letter", "icon: B" + planted,
                        "icon: not 1 to 64 characters of [a-z0-9-]", planted),
                Arguments.of("an invalid icon: 65 characters", "icon: " + "a".repeat(65),
                        "icon: not 1 to 64 characters of [a-z0-9-]", "a".repeat(65)),
                Arguments.of("an invalid icon: empty", "icon: ''", "icon: not 1 to 64 characters of [a-z0-9-]",
                        "''"),
                Arguments.of("an invalid icon: a path", "icon: icons/" + planted + ".svg",
                        "icon: not 1 to 64 characters of [a-z0-9-]", planted));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("refusedDisplayAttributes")
    @DisplayName("GDR-DIR-10 and GDR-NFR-3: an invalid color or icon makes its catalog unreadable, logged with its position and never its value")
    void shouldRefuseInvalidDisplayAttribute(String description, String line, String rule, String value,
            @Remote LocalRemote remote) throws Exception {
        String attribute = line.substring(0, line.indexOf(':'));
        String valid = "color".equals(attribute) ? "color: '#0969da'" : "icon: building";

        try (var attached = attached(remote, withCompanies(COMPANIES.replace(valid, line)))) {
            var resolved = attached.catalogs().entry("catalogs/company/gip");
            var listed = attached.catalogs().find(CatalogQuery.of(COMPANY));

            assertAll(description,
                    () -> assertTrue(COMPANIES.contains(valid), "the fixture holds the valid attribute"),
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.MALFORMED), resolved.outcome(),
                            "the catalog is unreadable"),
                    () -> assertEquals(Catalogs.UNREADABLE, resolved.detail(), "the detail names no value"),
                    () -> assertEquals(StoreOutcome.UNAVAILABLE, listed.outcome(), "and is not listed"),
                    () -> assertTrue(value(attached.catalogs().resolve(SKILL, "java")),
                            "the other catalogs stay readable"),
                    () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                            "GIT_DIRECTORY-101"),
                    () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                            COMPANIES_FILE + ": entries[1]." + rule),
                    () -> LogAsserts.assertNoLogMessagePresent(TestLogLevel.WARN, value));
        }
    }

    @Test
    @DisplayName("GDR-DIR-10: a color of upper-case digits and an icon of 64 characters are accepted")
    void shouldAcceptDisplayAttributesAtTheirBounds(@Remote LocalRemote remote) throws Exception {
        String icon = "a".repeat(63) + "-";
        String companies = COMPANIES.replace("color: '#0969da'", "color: '#0969DA'").replace("icon: building",
                "icon: " + icon);

        try (var attached = attached(remote, withCompanies(companies))) {
            var gip = value(attached.catalogs().entry("catalogs/company/gip"));

            assertEquals(new CatalogEntry.Display("#0969DA", icon), gip.display(), "the attributes as written");
        }
    }

    @Test
    @DisplayName("GDR-DIR-9: an entry and a catalog carry name and description in two languages, the plain texts being the fallback")
    void shouldReadTextsPerLanguage(@Remote LocalRemote remote) throws Exception {
        try (var attached = attached(remote, TagFixtures.files())) {
            var gip = value(attached.catalogs().entry("catalogs/company/gip"));
            var acme = value(attached.catalogs().entry("catalogs/company/acme"));
            var company = value(attached.catalogs().texts(COMPANY));
            var skill = value(attached.catalogs().texts(SKILL));

            assertAll(
                    () -> assertEquals("GIP mbH", gip.name("de"), "the entry's name in German"),
                    () -> assertEquals("GIP SARL", gip.name("fr"), "and in French"),
                    () -> assertEquals("GIP", gip.name("it"), "the plain name is the fallback"),
                    () -> assertEquals("GIP", gip.name(), "the plain name"),
                    () -> assertEquals(Optional.of("Beschäftigte und Auftragnehmer der GIP"), gip.description("de"),
                            "the entry's description in German"),
                    () -> assertEquals(Optional.of("Salariés et prestataires de GIP"), gip.description("fr"),
                            "and in French"),
                    () -> assertEquals(Optional.of("Employees and contractors of GIP"), gip.description("it"),
                            "the plain description is the fallback"),
                    () -> assertEquals(Map.of("de", "Beschäftigte und Auftragnehmer der GIP", "fr",
                                    "Salariés et prestataires de GIP"), gip.translations().descriptions(),
                            "the descriptions per language"),
                    () -> assertEquals(Map.of("de", "GIP mbH", "fr", "GIP SARL"), gip.translations().names(),
                            "the names per language"),
                    () -> assertEquals("Acme", acme.name("de"), "an entry without names per language"),
                    () -> assertEquals(Optional.empty(), acme.description("de"), "and without a description"),
                    () -> assertEquals(Translations.none(), acme.translations(), "carries no translation"),
                    () -> assertEquals(Optional.of("Unternehmen"), company.name("de"), "the catalog's name in German"),
                    () -> assertEquals(Optional.of("Company"), company.name("en-GB"), "and in British English"),
                    () -> assertEquals(Optional.of("Company"), company.name("fr"), "the plain name is the fallback"),
                    () -> assertEquals(Optional.of("Das Unternehmen einer Person"), company.description("de"),
                            "the catalog's description in German"),
                    () -> assertEquals(Optional.of("L'entreprise d'une personne"), company.description("fr"),
                            "and in French"),
                    () -> assertEquals(Optional.of("The company a person works for"), company.description("en-GB"),
                            "the plain description is the fallback"),
                    () -> assertEquals(new CatalogTexts(SKILL, null, null, Translations.none()), skill,
                            "a catalog without texts carries none"),
                    () -> assertEquals(Optional.empty(), skill.name("de"), "no name at all"),
                    () -> assertEquals(Optional.empty(), skill.description("de"), "no description at all"));
        }
    }

    /** The texts per language that make their catalog unreadable: what is replaced, by what, and the rule. */
    static Stream<Arguments> refusedTexts() {
        String entryNames = "names:\n    de: GIP mbH\n    fr: GIP SARL\n";
        String catalogNames = "names:\n  de: Unternehmen\n  en-GB: Company\n";
        return Stream.of(
                Arguments.of("a malformed language tag of an entry", entryNames,
                        "names:\n    de_DE: GIP mbH\n", "entries[1].names: a key that is no BCP 47 language tag"),
                Arguments.of("an empty language tag of an entry", entryNames, "names:\n    '': GIP mbH\n",
                        "entries[1].names: a key that is no BCP 47 language tag"),
                Arguments.of("a language twice in another case", entryNames,
                        "names:\n    de: GIP mbH\n    DE: GIP\n", "entries[1].names: a language twice"),
                Arguments.of("a text that is no string", entryNames, "names:\n    de: 7\n",
                        "entries[1].names: a text that is no non-blank string"),
                Arguments.of("a blank text", entryNames, "names:\n    de: ' '\n",
                        "entries[1].names: a text that is no non-blank string"),
                Arguments.of("names that are no mapping", entryNames, "names: GIP mbH\n",
                        "entries[1].names: not a mapping"),
                Arguments.of("a malformed language tag of a description", "descriptions:\n    de: Beschäftigte",
                        "descriptions:\n    german language: Beschäftigte",
                        "entries[1].descriptions: a key that is no BCP 47 language tag"),
                Arguments.of("a malformed language tag of the catalog", catalogNames,
                        "names:\n  de_DE: Unternehmen\n", "the root.names: a key that is no BCP 47 language tag"),
                Arguments.of("a malformed language tag of the catalog's description",
                        "descriptions:\n  de: Das", "descriptions:\n  d: Das",
                        "the root.descriptions: a key that is no BCP 47 language tag"),
                Arguments.of("a blank name of the catalog", "name: Company\n", "name: ''\n",
                        "the root.name: not a non-blank string"),
                Arguments.of("a description of the catalog that is no string",
                        "description: The company a person works for\n", "description: [a]\n",
                        "the root.description: not a string"),
                Arguments.of("an unknown key of the root", "name: Company\n", "name: Company\ntitle: Company\n",
                        "the root: unknown key"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("refusedTexts")
    @DisplayName("GDR-DIR-9: a malformed language tag or text makes the catalog unreadable")
    void shouldRefuseMalformedTexts(String description, String valid, String invalid, String rule,
            @Remote LocalRemote remote) throws Exception {
        try (var attached = attached(remote, withCompanies(COMPANIES.replace(valid, invalid)))) {
            var texts = attached.catalogs().texts(COMPANY);
            var listed = attached.catalogs().find(CatalogQuery.of(COMPANY));

            assertAll(description,
                    () -> assertTrue(COMPANIES.contains(valid), "the fixture holds the valid text"),
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.MALFORMED), texts.outcome(),
                            "the texts of an unreadable catalog"),
                    () -> assertEquals(Catalogs.UNREADABLE, texts.detail(), "the detail"),
                    () -> assertEquals(StoreOutcome.UNAVAILABLE, listed.outcome(), "the catalog is not listed"),
                    () -> assertEquals(StoreOutcome.MALFORMED, attached.catalogs().resolve(COMPANY, "gip").outcome(),
                            "and resolves nothing"),
                    () -> assertTrue(value(attached.catalogs().resolve(SKILL, "java")),
                            "the other catalogs stay readable"),
                    () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN, COMPANIES_FILE + ": " + rule));
        }
    }

    @Test
    @DisplayName("GDR-DIR-9: a list file whose root is a sequence, or whose entries are no sequence, makes the catalog unreadable")
    void shouldRefuseRootSequence(@Remote LocalRemote remote) throws Exception {
        var files = TagFixtures.files();
        files.put(COMPANIES_FILE, "- id: gip\n  name: GIP\n");
        files.put(TagFixtures.SKILLS_FILE, "name: Skills\n");

        try (var attached = attached(remote, files)) {
            var company = attached.catalogs().find(CatalogQuery.of(COMPANY));
            var skill = attached.catalogs().find(CatalogQuery.of(SKILL));

            assertAll(
                    () -> assertEquals(StoreOutcome.UNAVAILABLE, company.outcome(), "a root sequence"),
                    () -> assertEquals(StoreOutcome.UNAVAILABLE, skill.outcome(), "a root without entries"),
                    () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                            COMPANIES_FILE + ": the root: not a mapping"),
                    () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                            TagFixtures.SKILLS_FILE + ": the root.entries: not a sequence"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-9: a catalog of one file per entry takes its texts and its order from catalog.meta.yaml, which is no entry")
    void shouldReadMetaFileOfDirectoryCatalog(@Remote LocalRemote remote) throws Exception {
        var files = TagFixtures.files();
        files.put(STANDARDS + "/iso-27001.yaml", "id: iso-27001\nname: ISO 27001\n");
        files.put(STANDARDS + "/bsi.yaml", "id: bsi\nname: BSI\nnames:\n  de: BSI-Grundschutz\nicon: shield\n");
        files.put(STANDARDS + "/" + CatalogSnapshot.META_FILE, """
                name: Standards
                names:
                  de: Normen
                description: The standards a system follows
                order: [iso-27001]
                """);
        commitOnMain(remote.repository(), files);
        var alias = word();
        Map<String, Object> section = TagFixtures.section(alias);
        section.put("catalogs", List.of(Map.of("name", STANDARD, "directory", STANDARDS, "schema",
                TagFixtures.SCHEMA_FILE)));
        var catalogs = value(Catalogs.from(tree(section, DirectoryFixtures.EMPTY_DIRECTORY_ID)));

        try (var opened = open(remote, alias, tree(section, DirectoryFixtures.EMPTY_DIRECTORY_ID), temp)) {
            value(catalogs.attach(opened.writer(), opened.repository()));

            var listed = catalogs.find(CatalogQuery.of(STANDARD));
            var texts = value(catalogs.texts(STANDARD));

            assertAll(
                    () -> assertEquals(List.of("iso-27001", "bsi"), ids(listed),
                            "the declared order, and the reserved file is no entry"),
                    () -> assertEquals("BSI-Grundschutz", value(listed).get(1).name("de"), "an entry file's name"),
                    () -> assertEquals("shield", value(listed).get(1).display().icon(), "an entry file's icon"),
                    () -> assertEquals(Optional.of("Normen"), texts.name("de"), "the catalog's name in German"),
                    () -> assertEquals(Optional.of("Standards"), texts.name("fr"), "the plain name"),
                    () -> assertEquals(Optional.of("The standards a system follows"), texts.description("de"),
                            "the plain description"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-9: a commit that changes only catalog.meta.yaml is read: its order and texts, a broken rule and its repair")
    void shouldRereadAChangedMetaFile(@Remote LocalRemote remote) throws Exception {
        String meta = STANDARDS + "/" + CatalogSnapshot.META_FILE;
        var files = TagFixtures.files();
        files.put(STANDARDS + "/iso-27001.yaml", "id: iso-27001\nname: ISO 27001\n");
        files.put(STANDARDS + "/bsi.yaml", "id: bsi\nname: BSI\n");
        files.put(meta, "name: Standards\norder: [iso-27001]\n");
        commitOnMain(remote.repository(), files);
        var alias = word();
        Map<String, Object> section = TagFixtures.section(alias);
        section.put("catalogs", List.of(Map.of("name", STANDARD, "directory", STANDARDS, "schema",
                TagFixtures.SCHEMA_FILE)));
        var catalogs = value(Catalogs.from(tree(section, DirectoryFixtures.EMPTY_DIRECTORY_ID)));

        try (var opened = open(remote, alias, tree(section, DirectoryFixtures.EMPTY_DIRECTORY_ID), temp)) {
            value(catalogs.attach(opened.writer(), opened.repository()));
            var first = ids(catalogs.find(CatalogQuery.of(STANDARD)));

            files.put(meta, "name: Norms\norder: [bsi]\n");
            commitOnMain(remote.repository(), files);
            value(opened.writer().fetch());
            var changed = ids(catalogs.find(CatalogQuery.of(STANDARD)));
            var changedName = value(catalogs.texts(STANDARD)).name("de");

            files.put(meta, "order: [nope]\n");
            commitOnMain(remote.repository(), files);
            value(opened.writer().fetch());
            var broken = catalogs.find(CatalogQuery.of(STANDARD)).outcome();

            files.put(meta, "name: Norms\n");
            commitOnMain(remote.repository(), files);
            value(opened.writer().fetch());
            var repaired = catalogs.find(CatalogQuery.of(STANDARD));

            assertAll(
                    () -> assertEquals(List.of("iso-27001", "bsi"), first, "the order of the first read"),
                    () -> assertEquals(List.of("bsi", "iso-27001"), changed, "the order of the changed file"),
                    () -> assertEquals(Optional.of("Norms"), changedName, "the name of the changed file"),
                    () -> assertEquals(StoreOutcome.UNAVAILABLE, broken, "an order naming no entry"),
                    () -> assertEquals(List.of("bsi", "iso-27001"), ids(repaired), "readable after the repair"),
                    () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                            meta + ": the root.order[0]: no entry of the catalog"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-9: a catalog.meta.yaml that holds entries or an order naming no entry makes its catalog unreadable; without the file the catalog carries no texts")
    void shouldRefuseMalformedMetaFile(@Remote LocalRemote remote) throws Exception {
        var files = TagFixtures.files();
        files.put(STANDARDS + "/iso-27001.yaml", "id: iso-27001\nname: ISO 27001\n");
        files.put("catalog/norms/din.yaml", "id: din\nname: DIN\n");
        files.put("catalog/plain/one.yaml", "id: one\nname: One\n");
        files.put(STANDARDS + "/" + CatalogSnapshot.META_FILE, "name: Standards\nentries: []\n");
        files.put("catalog/norms/" + CatalogSnapshot.META_FILE, "order: [iso]\n");
        commitOnMain(remote.repository(), files);
        var alias = word();
        Map<String, Object> section = TagFixtures.section(alias);
        section.put("catalogs", List.of(
                Map.of("name", STANDARD, "directory", STANDARDS, "schema", TagFixtures.SCHEMA_FILE),
                Map.of("name", "norm", "directory", "catalog/norms", "schema", TagFixtures.SCHEMA_FILE),
                Map.of("name", "plain", "directory", "catalog/plain", "schema", TagFixtures.SCHEMA_FILE)));
        var catalogs = value(Catalogs.from(tree(section, DirectoryFixtures.EMPTY_DIRECTORY_ID)));

        try (var opened = open(remote, alias, tree(section, DirectoryFixtures.EMPTY_DIRECTORY_ID), temp)) {
            value(catalogs.attach(opened.writer(), opened.repository()));

            assertAll(
                    () -> assertEquals(StoreOutcome.UNAVAILABLE, catalogs.find(CatalogQuery.of(STANDARD)).outcome(),
                            "entries in the reserved file"),
                    () -> assertEquals(StoreOutcome.UNAVAILABLE, catalogs.find(CatalogQuery.of("norm")).outcome(),
                            "an order naming no entry"),
                    () -> assertEquals(List.of("one"), ids(catalogs.find(CatalogQuery.of("plain"))),
                            "a directory without the reserved file"),
                    () -> assertEquals(new CatalogTexts("plain", null, null, Translations.none()),
                            value(catalogs.texts("plain")), "carries no texts"),
                    () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                            STANDARDS + "/" + CatalogSnapshot.META_FILE + ": the root: unknown key"),
                    () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                            "catalog/norms/" + CatalogSnapshot.META_FILE
                                    + ": the root.order[0]: no entry of the catalog"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-14: the text criterion matches the entry name, plain or per language, ignoring case and diacritics")
    void shouldFindByText(@Remote LocalRemote remote) throws Exception {
        try (var attached = attached(remote, TagFixtures.files())) {
            var catalogs = attached.catalogs();

            assertAll(
                    () -> assertEquals(List.of("gip"), ids(catalogs.find(CatalogQuery.of(COMPANY).withText("gIp"))),
                            "ignoring case"),
                    () -> assertEquals(List.of("beta"),
                            ids(catalogs.find(CatalogQuery.of(COMPANY).withText("BETA ZURICH"))),
                            "ignoring diacritics in the name"),
                    () -> assertEquals(List.of("beta"),
                            ids(catalogs.find(CatalogQuery.of(COMPANY).withText("zürich"))),
                            "ignoring diacritics in the query"),
                    () -> assertEquals(List.of("gip"), ids(catalogs.find(CatalogQuery.of(COMPANY).withText("sarl"))),
                            "a name per language"),
                    () -> assertEquals(List.of("acme", "beta", "former"),
                            ids(catalogs.find(CatalogQuery.of(COMPANY).withRetired().withText("  E  "))),
                            "a part of the name, in the declared order, the retired entry on request"),
                    () -> assertEquals(List.of("acme", "beta"),
                            ids(catalogs.find(CatalogQuery.of(COMPANY).withText("e"))), "without the retired one"),
                    () -> assertEquals(List.of(), ids(catalogs.find(CatalogQuery.of(COMPANY).withText("employees"))),
                            "the description is not searched"),
                    () -> assertEquals(List.of(), ids(catalogs.find(CatalogQuery.of(COMPANY).withText("building"))),
                            "nor the icon"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-14 and GDR-NFR-3: a blank or over-long text is MALFORMED naming the position, and no detail, rendering or log record carries a query text")
    void shouldRefuseTextNamingThePositionOnly(@Remote LocalRemote remote) throws Exception {
        String secret = GitGenerators.distinctTexts().next();
        String tooLong = secret + "x".repeat(SearchText.MAX_LENGTH + 1 - secret.length());
        String longest = secret + "x".repeat(SearchText.MAX_LENGTH - secret.length());

        try (var attached = attached(remote, TagFixtures.files())) {
            var catalogs = attached.catalogs();
            var blank = catalogs.find(CatalogQuery.of(COMPANY).withText(" \t"));
            var long129 = catalogs.find(CatalogQuery.of(COMPANY).withText(tooLong));
            var long128 = catalogs.find(CatalogQuery.of(COMPANY).withText(longest));
            var found = catalogs.find(CatalogQuery.of(COMPANY).withText(secret));
            var query = CatalogQuery.of(COMPANY).withText(secret);

            assertAll(
                    () -> assertEquals(StoreOutcome.MALFORMED, blank.outcome(), "a blank text"),
                    () -> assertEquals("text: blank", blank.detail(), "its position and rule"),
                    () -> assertEquals(StoreOutcome.MALFORMED, long129.outcome(), "129 characters"),
                    () -> assertEquals("text: longer than 128 characters", long129.detail(), "its position and rule"),
                    () -> assertEquals(List.of(), ids(long128), "128 characters are searched"),
                    () -> assertEquals(List.of(), ids(found), "the secret text matches nothing"),
                    () -> assertFalse(query.toString().contains(secret), "the rendering of the query"),
                    () -> assertFalse(String.valueOf(found).contains(secret), "the rendering of the result"),
                    () -> assertFalse(String.valueOf(long129).contains(secret), "the rendering of the refusal"),
                    () -> assertFalse(String.valueOf(catalogs).contains(secret), "the rendering of the catalogs"));
            for (String text : logTexts()) {
                assertFalse(text.contains(secret), () -> "a query text in the log: " + text);
            }
        }
    }

    @Test
    @DisplayName("GDR-DIR-14: a text holding an unpaired surrogate is MALFORMED naming the position, never an empty result")
    void shouldRefuseTextWithUnpairedSurrogate(@Remote LocalRemote remote) throws Exception {
        try (var attached = attached(remote, TagFixtures.files())) {
            var catalogs = attached.catalogs();
            var alone = catalogs.find(CatalogQuery.of(COMPANY).withText("\uD800"));
            var within = catalogs.find(CatalogQuery.of(COMPANY).withText(word() + "\uDC00" + word()));
            var paired = catalogs.find(CatalogQuery.of(COMPANY).withText("\uD83D\uDE00"));

            assertAll(
                    () -> assertEquals(StoreOutcome.MALFORMED, alone.outcome(), "a high surrogate alone"),
                    () -> assertEquals("text: no well-formed text", alone.detail(), "its position and rule"),
                    () -> assertEquals(StoreOutcome.MALFORMED, within.outcome(), "a low surrogate within a text"),
                    () -> assertEquals("text: no well-formed text", within.detail(), "its position and rule"),
                    () -> assertEquals(List.of(), ids(paired), "a surrogate pair is a text and is searched"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-14: a name that is no catalog is MALFORMED; before the attach and after a failed read the search is UNAVAILABLE, before any other refusal")
    void shouldRefuseUnknownCatalogAndAnswerUnavailableFirst(@Remote LocalRemote remote) throws Exception {
        var detached = catalogs(word());
        var beforeAttach = detached.find(CatalogQuery.of("no-catalog").withText(" "));

        try (var attached = attached(remote, TagFixtures.files())) {
            var catalogs = attached.catalogs();
            var unknown = catalogs.find(CatalogQuery.of("no-catalog"));
            var unknownTexts = catalogs.texts("no-catalog");
            var unknownWithBlankText = catalogs.find(CatalogQuery.of("no-catalog").withText(" "));
            commitMissingBlobOnMain(attached.opened().repository(), CatalogSnapshot.ROLES);
            catalogs.refresh();
            var stale = catalogs.find(CatalogQuery.of("no-catalog").withText(" "));
            var staleTexts = catalogs.texts(COMPANY);

            assertAll(
                    () -> assertEquals(StoreOutcome.UNAVAILABLE, beforeAttach.outcome(), "before the attach"),
                    () -> assertEquals(Catalogs.NOT_ATTACHED, beforeAttach.detail(), "its detail"),
                    () -> assertEquals(StoreOutcome.MALFORMED, unknown.outcome(), "a name that is no catalog"),
                    () -> assertEquals(Catalogs.NO_CATALOG, unknown.detail(), "its detail"),
                    () -> assertEquals(new DirectoryResult.PassedOn(new StoreResult.PassedOn(GitOutcome.NOT_FOUND)),
                            unknownTexts.outcome(),
                            "no texts of a name that is no catalog"),
                    () -> assertEquals(Catalogs.NO_CATALOG, unknownWithBlankText.detail(),
                            "the catalog is refused before the text"),
                    () -> assertEquals(StoreOutcome.UNAVAILABLE, stale.outcome(), "after a failed read"),
                    () -> assertEquals(Catalogs.STALE, stale.detail(), "its detail"),
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.UNAVAILABLE), staleTexts.outcome(),
                            "the texts of stale catalogs"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-11: the catalogs expose the tag catalogs of the configuration with what they apply to and their cardinality, also before the attach")
    void shouldExposeTagCatalogs() {
        var catalogs = catalogs(word());

        assertAll(
                () -> assertEquals(List.of(
                                new TagCatalog(COMPANY, Set.of(TagCatalog.Carrier.PERSONS, TagCatalog.Carrier.DOCUMENTS,
                                        TagCatalog.Carrier.ENTRIES), TagCatalog.Cardinality.ONE),
                                new TagCatalog(SKILL, Set.of(TagCatalog.Carrier.PERSONS), TagCatalog.Cardinality.MANY),
                                new TagCatalog(TagFixtures.TOPIC, Set.of(TagCatalog.Carrier.DOCUMENTS),
                                        TagCatalog.Cardinality.MANY)),
                        catalogs.tagCatalogs(), "the tag catalogs in the order of the configuration"),
                () -> assertEquals(Optional.of(TagCatalog.Cardinality.ONE),
                        catalogs.tagCatalog(COMPANY).map(TagCatalog::cardinality), "one declaration by its name"),
                () -> assertEquals(Optional.empty(), catalogs.tagCatalog(TagFixtures.SITE),
                        "an application catalog without the block is no tag catalog"),
                () -> assertEquals(Optional.empty(), catalogs.tagCatalog(DirectoryConfiguration.TEAM),
                        "nor is a built-in catalog"),
                () -> assertEquals(Optional.empty(), catalogs.tagCatalog(word()), "nor an unknown name"));
    }

    @Test
    @DisplayName("GDR-DIR-14: find and the declarations refuse null")
    void shouldRefuseNull() {
        var catalogs = catalogs(word());

        assertAll(
                () -> assertThrows(NullPointerException.class, () -> catalogs.find(null), "a null query"),
                () -> assertThrows(NullPointerException.class, () -> catalogs.texts(null), "a null catalog"),
                () -> assertThrows(NullPointerException.class, () -> catalogs.tagCatalog(null), "a null name"));
    }
}
