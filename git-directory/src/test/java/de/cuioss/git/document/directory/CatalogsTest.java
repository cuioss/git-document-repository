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

import static de.cuioss.git.document.directory.DirectoryFixtures.awaitBriefly;
import static de.cuioss.git.document.directory.DirectoryFixtures.commitMissingBlobOnMain;
import static de.cuioss.git.document.directory.DirectoryFixtures.commitOnMain;
import static de.cuioss.git.document.directory.DirectoryFixtures.deleteMain;
import static de.cuioss.git.document.directory.DirectoryFixtures.directory;
import static de.cuioss.git.document.directory.DirectoryFixtures.open;
import static de.cuioss.git.document.directory.DirectoryFixtures.rewindMain;
import static de.cuioss.git.document.directory.DirectoryFixtures.tree;
import static de.cuioss.git.document.directory.DirectoryFixtures.value;
import static de.cuioss.git.document.directory.DirectoryFixtures.word;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.forms.CatalogResolver;
import de.cuioss.git.document.store.CommitListener;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.MalformedObjects;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import org.eclipse.jgit.errors.CorruptObjectException;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * GDR-DIR-1 and the catalog part of GDR-DIR-4 against a {@code git-testing} local remote, through a real
 * {@code StoreWriter}: the catalogs {@code role}, {@code team}, a list-file application catalog {@code system} and a
 * one-file-per-entry application catalog {@code standard}, each validated against its schema.
 */
@EnableGeneratorController
@EnableTestLogger(rootLevel = TestLogLevel.INFO)
@DisplayName("Catalogs: GDR-DIR-1 and GDR-DIR-4")
class CatalogsTest {

    private static final String ROLES = """
            entries:
            - id: security-champion
              name: Security champion
              description: Champions security in a team
            - id: auditor
              name: Auditor
              retired: true
            """;

    private static final String TEAMS = """
            entries:
            - id: payments
              name: Payments
            - id: payments-api
              name: Payments API
              parent: catalogs/team/payments
            """;

    /** The communication types of the documented example: e-mail, phone and the retired mobile. */
    private static final String COMMUNICATION_TYPES = """
            entries:
            - id: email
              name: E-mail
              description: An e-mail address
              pattern: '[^@\\s]+@[^@\\s]+'
            - id: phone
              name: Phone
              pattern: '\\+?[0-9 ]+'
            - id: mobile
              name: Mobile
              pattern: '\\+?[0-9 ]+'
              retired: true
            """;

    private static final String SYSTEM_SCHEMA = """
            {"type": "object",
             "properties": {"id": {"type": "string"}, "name": {"type": "string"}, "owner": {"type": "string"}},
             "required": ["id", "name", "owner"]}
            """;

    private static final String SYSTEMS = """
            entries:
            - id: billing
              name: Billing
              owner: payments
            """;

    /** The system billing with a nested mapping and sequence, null values at several levels included. */
    private static final String NESTED_SYSTEMS = """
            entries:
            - id: billing
              name: Billing
              owner: payments
              details:
                note: null
                tags:
                  - first
                  - null
                  - nested:
                      deep: value
                      empty: null
            """;

    private static final String STANDARD_SCHEMA = """
            {"type": "object", "properties": {"version": {"type": "string"}}, "required": ["version"]}
            """;

    private static final String ISO = """
            id: iso-27001
            name: ISO 27001
            version: '2022'
            """;

    /** The number of teams of a long chain of parents, a few thousand within the bound of a file. */
    private static final int LONG_CHAIN = 5_000;
    /** How long the read of a long chain may take, generous for a slow host; a quadratic check takes far longer. */
    private static final long LONG_CHAIN_SECONDS = 20;
    /** How long a concurrent read may take before the test fails. */
    private static final long TIMEOUT_SECONDS = 60;

    @TempDir
    Path temp;

    /** The files of a repository holding every catalog. */
    private static Map<String, String> files() {
        Map<String, String> files = new TreeMap<>();
        files.put(CatalogSnapshot.ROLES, ROLES);
        files.put(CatalogSnapshot.TEAMS, TEAMS);
        files.put("schemas/system.json", SYSTEM_SCHEMA);
        files.put("catalog/systems.yaml", SYSTEMS);
        files.put("schemas/standard.json", STANDARD_SCHEMA);
        files.put("catalog/standards/iso-27001.yaml", ISO);
        files.put("README.md", word());
        return files;
    }

    /** The section {@code directory} with the two application catalogs. */
    private static Map<String, Object> section(String alias) {
        Map<String, Object> section = directory(alias);
        section.put("catalogs", List.of(
                Map.of("name", "system", "file", "catalog/systems.yaml", "schema", "schemas/system.json"),
                Map.of("name", "standard", "directory", "catalog/standards", "schema", "schemas/standard.json")));
        return section;
    }

    /** The catalogs of the section, unattached. */
    private static Catalogs catalogs(String alias) {
        return value(Catalogs.from(tree(section(alias), DirectoryFixtures.EMPTY_DIRECTORY_ID)));
    }

    private DirectoryFixtures.Opened opened(LocalRemote remote, String alias) {
        return open(remote, alias, tree(section(alias), DirectoryFixtures.EMPTY_DIRECTORY_ID), temp);
    }

    private static boolean resolves(CatalogResolver resolver, String catalog, String id) {
        StoreResult<Boolean> result = resolver.resolve(catalog, id);
        return value(result);
    }

    @Test
    @DisplayName("GDR-DIR-1: every catalog resolves its entries, a retired one included; an unknown id or catalog not")
    void shouldResolveEntriesOfEveryCatalog(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), files());
        var alias = word();
        var catalogs = catalogs(alias);

        try (var opened = opened(remote, alias)) {
            value(catalogs.attach(opened.writer(), opened.repository()));

            assertAll(
                    () -> assertTrue(resolves(catalogs, "role", "security-champion"), "a role"),
                    () -> assertTrue(resolves(catalogs, "role", "auditor"), "a retired role resolves"),
                    () -> assertTrue(resolves(catalogs, "team", "payments-api"), "a team"),
                    () -> assertTrue(resolves(catalogs, "system", "billing"), "an entry of a list file"),
                    () -> assertTrue(resolves(catalogs, "standard", "iso-27001"), "an entry of its own file"),
                    () -> assertFalse(resolves(catalogs, "role", "payments"), "an unknown id"),
                    () -> assertFalse(resolves(catalogs, word(), "billing"), "an unknown catalog"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-8: a clone that is not the writer's own is MALFORMED and subscribes nothing; the writer's own attaches")
    void shouldRefuseForeignClone(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), files());
        var alias = word();
        var catalogs = catalogs(alias);

        try (var opened = opened(remote, alias); var foreign = new ThrowingClone(opened.repository())) {
            var refused = catalogs.attach(opened.writer(), foreign);
            var whileRefused = catalogs.resolve("role", "auditor");
            var attached = catalogs.attach(opened.writer(), opened.writer().repository());

            assertAll(
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.MALFORMED), refused.outcome(),
                            "a second repository over the same clone is refused"),
                    () -> assertEquals(Catalogs.FOREIGN_CLONE, refused.detail(), "the fixed detail"),
                    () -> assertEquals(StoreOutcome.UNAVAILABLE, whileRefused.outcome(), "nothing is attached"),
                    () -> assertTrue(attached.isOk(), () -> "the writer's own clone attaches: " + attached.detail()),
                    () -> assertTrue(resolves(catalogs, "role", "auditor"), "the catalogs are read"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-4: a reference resolves to its entry in role, team and the application catalogs")
    void shouldResolveReferencesToEntries(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), files());
        var alias = word();
        var catalogs = catalogs(alias);

        try (var opened = opened(remote, alias)) {
            value(catalogs.attach(opened.writer(), opened.repository()));

            var champion = value(catalogs.entry("catalogs/role/security-champion"));
            var auditor = value(catalogs.entry("catalogs/role/auditor"));
            var api = value(catalogs.entry("catalogs/team/payments-api"));
            var billing = value(catalogs.entry("catalogs/system/billing"));
            var iso = value(catalogs.entry("catalogs/standard/iso-27001"));

            assertAll(
                    () -> assertEquals(new CatalogEntry("role", "security-champion", "Security champion",
                            "Champions security in a team", false, null, Map.of()), champion, "a role"),
                    () -> assertTrue(auditor.retired(), "a retired role is returned as retired"),
                    () -> assertEquals("catalogs/team/payments", api.parent(), "the parent of a team"),
                    () -> assertEquals(Map.of("owner", "payments"), billing.fields(), "the further fields"),
                    () -> assertEquals("catalogs/system/billing", billing.reference(), "the reference"),
                    () -> assertEquals(Map.of("version", "2022"), iso.fields(), "the fields of an entry file"),
                    () -> assertNull(iso.description(), "no description"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-4: an unknown entry or catalog is NOT_FOUND, a reference outside the form MALFORMED")
    void shouldRefuseUnknownAndMalformedReferences(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), files());
        var alias = word();
        var catalogs = catalogs(alias);
        var planted = word();

        try (var opened = opened(remote, alias)) {
            value(catalogs.attach(opened.writer(), opened.repository()));

            var unknownEntry = catalogs.entry("catalogs/role/" + planted);
            var unknownCatalog = catalogs.entry("catalogs/" + planted + "/billing");
            var malformed = catalogs.entry(planted);

            assertAll(
                    () -> assertEquals(new DirectoryResult.PassedOn(new StoreResult.PassedOn(GitOutcome.NOT_FOUND)),
                            unknownEntry.outcome(), "an unknown entry"),
                    () -> assertEquals(new DirectoryResult.PassedOn(new StoreResult.PassedOn(GitOutcome.NOT_FOUND)),
                            unknownCatalog.outcome(), "an unknown catalog"),
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.MALFORMED), malformed.outcome(),
                            "a reference outside the form"),
                    () -> assertFalse(String.valueOf(unknownEntry.detail()).contains(planted), "no id in a detail"),
                    () -> assertFalse(String.valueOf(malformed.detail()).contains(planted),
                            "no reference in a detail"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-1: a list file with a duplicate id makes its catalog MALFORMED and leaves the others readable")
    void shouldRefuseMalformedCatalog(@Remote LocalRemote remote) throws Exception {
        var files = files();
        files.put(CatalogSnapshot.ROLES, ROLES + "- id: auditor\n  name: Second auditor\n");
        commitOnMain(remote.repository(), files);
        var alias = word();
        var catalogs = catalogs(alias);

        try (var opened = opened(remote, alias)) {
            value(catalogs.attach(opened.writer(), opened.repository()));

            var role = catalogs.resolve("role", "security-champion");

            assertAll(
                    () -> assertEquals(StoreOutcome.MALFORMED, role.outcome(), "the role catalog is unreadable"),
                    () -> assertEquals(CatalogSnapshot.UNREADABLE, role.detail(), "the detail names no id"),
                    () -> assertTrue(resolves(catalogs, "team", "payments"), "the team catalog stays readable"),
                    () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                            "GIT_DIRECTORY-101"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-1: a team naming itself as its parent makes the team catalog MALFORMED")
    void shouldRefuseTeamNamingItselfAsParent(@Remote LocalRemote remote) throws Exception {
        var files = files();
        files.put(CatalogSnapshot.TEAMS, TEAMS + "- id: platform\n  name: Platform\n  parent: catalogs/team/platform\n");
        commitOnMain(remote.repository(), files);
        var alias = word();
        var catalogs = catalogs(alias);

        try (var opened = opened(remote, alias)) {
            value(catalogs.attach(opened.writer(), opened.repository()));

            var team = catalogs.resolve("team", "payments");

            assertAll(
                    () -> assertEquals(StoreOutcome.MALFORMED, team.outcome(), "the team catalog is unreadable"),
                    () -> assertEquals(CatalogSnapshot.UNREADABLE, team.detail(), "the detail names no id"),
                    () -> assertTrue(resolves(catalogs, "role", "auditor"), "the role catalog stays readable"),
                    () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                            "entries[2].parent: the team itself"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-1: a team whose parent is no team of the catalog makes the team catalog MALFORMED")
    void shouldRefuseTeamWithParentOutsideCatalog(@Remote LocalRemote remote) throws Exception {
        var files = files();
        files.put(CatalogSnapshot.TEAMS, TEAMS + "- id: platform\n  name: Platform\n  parent: catalogs/team/unknown\n");
        commitOnMain(remote.repository(), files);
        var alias = word();
        var catalogs = catalogs(alias);

        try (var opened = opened(remote, alias)) {
            value(catalogs.attach(opened.writer(), opened.repository()));

            var team = catalogs.resolve("team", "payments");

            assertAll(
                    () -> assertEquals(StoreOutcome.MALFORMED, team.outcome(), "the team catalog is unreadable"),
                    () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                            "entries[2].parent: no team of the catalog"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-1: a team whose parent was left out is left out alone with its descendants, the rest of the catalog stays readable")
    void shouldLeaveOutTeamWhoseParentWasLeftOut(@Remote LocalRemote remote) throws Exception {
        var files = files();
        files.put(CatalogSnapshot.TEAMS, TEAMS
                + "- id: 123\n  name: Numbered\n"
                + "- id: child\n  name: Child\n  parent: catalogs/team/123\n"
                + "- id: grandchild\n  name: Grandchild\n  parent: catalogs/team/child\n"
                + "- id: named\n  name: true\n"
                + "- id: under-named\n  name: Under named\n  parent: catalogs/team/named\n");
        commitOnMain(remote.repository(), files);
        var alias = word();
        var catalogs = catalogs(alias);

        try (var opened = opened(remote, alias)) {
            value(catalogs.attach(opened.writer(), opened.repository()));

            assertAll(
                    () -> assertTrue(resolves(catalogs, "team", "payments"), "the team catalog stays readable"),
                    () -> assertEquals("catalogs/team/payments", value(catalogs.entry("catalogs/team/payments-api")).parent(),
                            "a team whose parent was kept is served"),
                    () -> assertFalse(resolves(catalogs, "team", "child"), "a team whose parent was left out"),
                    () -> assertFalse(resolves(catalogs, "team", "grandchild"), "and its own child"),
                    () -> assertFalse(resolves(catalogs, "team", "under-named"),
                            "a team under an entry left out for its name"),
                    () -> assertTrue(resolves(catalogs, "role", "security-champion"), "roles keep working"),
                    () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                            "entries[3].parent: a team left out of the catalog"),
                    () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                            "entries[4].parent: a team left out of the catalog"),
                    () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                            "entries[6].parent: a team left out of the catalog"),
                    () -> LogAsserts.assertNoLogMessagePresent(TestLogLevel.WARN, "GIT_DIRECTORY-101"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-1: an application entry that violates the schema of its catalog refuses its file")
    void shouldRefuseEntryViolatingSchema(@Remote LocalRemote remote) throws Exception {
        var files = files();
        files.put("catalog/systems.yaml", SYSTEMS + "- id: ledger\n  name: Ledger\n");
        files.put("catalog/standards/nist.yaml", "id: nist\nname: NIST\nversion: 2\n");
        commitOnMain(remote.repository(), files);
        var alias = word();
        var catalogs = catalogs(alias);

        try (var opened = opened(remote, alias)) {
            value(catalogs.attach(opened.writer(), opened.repository()));

            assertAll(
                    () -> assertEquals(StoreOutcome.MALFORMED, catalogs.resolve("system", "billing").outcome(),
                            "a required field missing refuses the list file"),
                    () -> assertEquals(StoreOutcome.MALFORMED, catalogs.resolve("standard", "iso-27001").outcome(),
                            "a field of the wrong type refuses the directory catalog"),
                    () -> assertTrue(resolves(catalogs, "role", "auditor"), "the built-in catalogs stay readable"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-1 and GDR-NFR-3: an entry file whose name is no id is logged with a fixed text, never its name")
    void shouldLogNoNameOfEntryFileThatIsNoId(@Remote LocalRemote remote) throws Exception {
        var local = word();
        var domain = word();
        var files = files();
        files.put("catalog/standards/" + local + "@" + domain + ".com.yaml", ISO);
        commitOnMain(remote.repository(), files);
        var alias = word();
        var catalogs = catalogs(alias);

        try (var opened = opened(remote, alias)) {
            value(catalogs.attach(opened.writer(), opened.repository()));

            var standard = catalogs.resolve("standard", "iso-27001");

            assertAll(
                    () -> assertEquals(StoreOutcome.MALFORMED, standard.outcome(), "the directory catalog is unreadable"),
                    () -> assertEquals(CatalogSnapshot.UNREADABLE, standard.detail(), "the detail names no value"),
                    () -> assertTrue(resolves(catalogs, "system", "billing"), "the other catalogs stay readable"),
                    () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN, "GIT_DIRECTORY-101"),
                    () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                            "catalog/standards/" + CatalogSnapshot.NOT_AN_ID_FILE),
                    () -> LogAsserts.assertNoLogMessagePresent(TestLogLevel.WARN, local),
                    () -> LogAsserts.assertNoLogMessagePresent(TestLogLevel.WARN, domain));
        }
    }

    @Test
    @DisplayName("GDR-DIR-1: an entry file whose name is an id is logged with its path when it is refused")
    void shouldLogPathOfRefusedEntryFileWithIdName(@Remote LocalRemote remote) throws Exception {
        var name = word();
        var files = files();
        files.put("catalog/standards/" + name + ".yaml", ISO);
        commitOnMain(remote.repository(), files);
        var alias = word();
        var catalogs = catalogs(alias);

        try (var opened = opened(remote, alias)) {
            value(catalogs.attach(opened.writer(), opened.repository()));

            var standard = catalogs.resolve("standard", "iso-27001");

            assertAll(
                    () -> assertEquals(StoreOutcome.MALFORMED, standard.outcome(), "the directory catalog is unreadable"),
                    () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                            "catalog/standards/" + name + ".yaml"),
                    () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                            "the root.id: not the file name"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-1: a team accepts the common keys of a role, description and retired included, and parent")
    void shouldAcceptCommonKeysOfRoleForTeam(@Remote LocalRemote remote) throws Exception {
        var files = files();
        files.put(CatalogSnapshot.TEAMS, TEAMS
                + "- id: platform\n  name: Platform\n  description: Runs the platform\n  retired: true\n"
                + "  parent: catalogs/team/payments\n");
        commitOnMain(remote.repository(), files);
        var alias = word();
        var catalogs = catalogs(alias);

        try (var opened = opened(remote, alias)) {
            value(catalogs.attach(opened.writer(), opened.repository()));

            var platform = value(catalogs.entry("catalogs/team/platform"));

            assertEquals(new CatalogEntry("team", "platform", "Platform", "Runs the platform", true, "catalogs/team/payments",
                    Map.of()), platform, "a team with every common key and a parent");
        }
    }

    @Test
    @DisplayName("GDR-DIR-1: a repository without catalog files has empty role and team catalogs")
    void shouldReadMissingFilesAsEmpty(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), Map.of("README.md", word()));
        var alias = word();
        var catalogs = value(Catalogs.from(tree(directory(alias), DirectoryFixtures.EMPTY_DIRECTORY_ID)));

        try (var opened = opened(remote, alias)) {
            value(catalogs.attach(opened.writer(), opened.repository()));

            assertAll(
                    () -> assertFalse(resolves(catalogs, "role", "auditor"), "no role"),
                    () -> assertFalse(resolves(catalogs, "team", "payments"), "no team"),
                    () -> assertTrue(catalogs.resolve(DirectoryConfiguration.COMMUNICATION_TYPE, "email").isOk(),
                            "an empty catalog of communication types, readable"),
                    () -> assertFalse(resolves(catalogs, DirectoryConfiguration.COMMUNICATION_TYPE, "email"),
                            "no communication type"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-16: the catalog communication-type reads its entries with the pattern of each, a retired one included")
    void shouldReadCommunicationTypes(@Remote LocalRemote remote) throws Exception {
        var files = files();
        files.put(CatalogSnapshot.COMMUNICATION_TYPES, COMMUNICATION_TYPES);
        commitOnMain(remote.repository(), files);
        var alias = word();
        var catalogs = catalogs(alias);

        try (var opened = opened(remote, alias)) {
            value(catalogs.attach(opened.writer(), opened.repository()));

            var email = value(catalogs.entry("catalogs/communication-type/email"));
            var mobile = value(catalogs.entry("catalogs/communication-type/mobile"));

            assertAll(
                    () -> assertEquals(new CatalogEntry(DirectoryConfiguration.COMMUNICATION_TYPE, "email", "E-mail",
                            "An e-mail address", false, null,
                            Map.of(CatalogSnapshot.PATTERN_KEY, "[^@\\s]+@[^@\\s]+")), email, "a type with its pattern"),
                    () -> assertTrue(resolves(catalogs, DirectoryConfiguration.COMMUNICATION_TYPE, "phone"),
                            "a second type"),
                    () -> assertTrue(mobile.retired(), "a retired type is returned as retired"),
                    () -> assertTrue(resolves(catalogs, "role", "auditor"), "the other catalogs stay readable"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-16 and GDR-NFR-3: a missing pattern, a pattern that does not compile or an unknown key makes the catalog communication-type unreadable, logged without the pattern")
    void shouldRefuseMalformedCommunicationTypes(@Remote LocalRemote remote) throws Exception {
        var planted = word();
        var cases = Map.of(
                "entries:\n- id: email\n  name: E-mail\n", "entries[0].pattern: missing key",
                "entries:\n- id: email\n  name: E-mail\n  pattern: '(" + planted + "'\n",
                "entries[0].pattern: not a Java regular expression that compiles",
                "entries:\n- id: email\n  name: E-mail\n  pattern: '.+'\n  channel: " + planted + "\n", "entries[0]: unknown key",
                "entries:\n- id: email\n  name: E-mail\n  pattern: 7\n", "entries[0].pattern: not a string");

        for (Map.Entry<String, String> refused : cases.entrySet()) {
            var files = files();
            files.put(CatalogSnapshot.COMMUNICATION_TYPES, refused.getKey());
            commitOnMain(remote.repository(), files);
            var alias = word();
            var catalogs = catalogs(alias);

            try (var opened = opened(remote, alias)) {
                value(catalogs.attach(opened.writer(), opened.repository()));

                var type = catalogs.resolve(DirectoryConfiguration.COMMUNICATION_TYPE, "email");

                assertAll(refused.getValue(),
                        () -> assertEquals(StoreOutcome.MALFORMED, type.outcome(), "the catalog is unreadable"),
                        () -> assertEquals(CatalogSnapshot.UNREADABLE, type.detail(), "the detail names no value"),
                        () -> assertTrue(resolves(catalogs, "role", "auditor"), "the other catalogs stay readable"),
                        () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                                CatalogSnapshot.COMMUNICATION_TYPES + ": " + refused.getValue()),
                        () -> LogAsserts.assertNoLogMessagePresent(TestLogLevel.WARN, planted));
            }
        }
    }

    @Test
    @DisplayName("GDR-DIR-11: retired answers a retired entry, no other, MALFORMED for an unreadable catalog")
    void shouldAnswerWhetherAnEntryIsRetired(@Remote LocalRemote remote) throws Exception {
        var files = files();
        files.put(CatalogSnapshot.TEAMS, TEAMS + "- id: payments\n  name: Second payments\n");
        commitOnMain(remote.repository(), files);
        var alias = word();
        var catalogs = catalogs(alias);
        var unattached = catalogs.retired("role", "auditor");

        try (var opened = opened(remote, alias)) {
            value(catalogs.attach(opened.writer(), opened.repository()));

            var unreadable = catalogs.retired("team", "payments");

            assertAll(
                    () -> assertEquals(StoreResult.of(StoreOutcome.UNAVAILABLE, Catalogs.NOT_ATTACHED), unattached,
                            "before attach"),
                    () -> assertEquals(StoreResult.ok(true), catalogs.retired("role", "auditor"), "a retired entry"),
                    () -> assertEquals(StoreResult.ok(false), catalogs.retired("role", "security-champion"),
                            "an entry in use"),
                    () -> assertEquals(StoreResult.ok(false), catalogs.retired("role", word()), "no such entry"),
                    () -> assertEquals(StoreResult.ok(false), catalogs.retired(word(), "auditor"), "no such catalog"),
                    () -> assertEquals(StoreResult.of(StoreOutcome.MALFORMED, CatalogSnapshot.UNREADABLE), unreadable,
                            "a catalog that cannot be read, the detail naming no id"),
                    () -> assertThrows(NullPointerException.class, () -> catalogs.retired(null, "auditor"),
                            "a null catalog"),
                    () -> assertThrows(NullPointerException.class, () -> catalogs.retired("role", null),
                            "a null id"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-1: before attach every read is UNAVAILABLE")
    void shouldBeUnavailableBeforeAttach() {
        var catalogs = catalogs(word());

        var resolved = catalogs.resolve("role", "auditor");
        var entry = catalogs.entry("catalogs/role/auditor");

        assertAll(
                () -> assertEquals(StoreOutcome.UNAVAILABLE, resolved.outcome(), "resolve"),
                () -> assertEquals(Catalogs.NOT_ATTACHED, resolved.detail(), "the detail"),
                () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.UNAVAILABLE), entry.outcome(), "entry"));
    }

    @Test
    @DisplayName("GDR-DIR-1: a commit pushed to the remote is visible after the writer fetched it")
    void shouldRefreshAfterFetch(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), files());
        var alias = word();
        var catalogs = catalogs(alias);

        try (var opened = opened(remote, alias)) {
            value(catalogs.attach(opened.writer(), opened.repository()));
            var files = files();
            files.put(CatalogSnapshot.ROLES, ROLES + "- id: architect\n  name: Architect\n");
            commitOnMain(remote.repository(), files);
            boolean beforeFetch = resolves(catalogs, "role", "architect");

            value(opened.writer().fetch());

            assertAll(
                    () -> assertFalse(beforeFetch, "not visible before the fetch"),
                    () -> assertTrue(resolves(catalogs, "role", "architect"), "visible after the fetch"),
                    () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.INFO, "GIT_DIRECTORY-1"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-1: the nested mappings and sequences of a published entry are unmodifiable at every level")
    void shouldPublishUnmodifiableNestedValues(@Remote LocalRemote remote) throws Exception {
        var files = files();
        files.put("catalog/systems.yaml", NESTED_SYSTEMS);
        commitOnMain(remote.repository(), files);
        var alias = word();
        var catalogs = catalogs(alias);
        Map<String, @Nullable Object> deepest = new LinkedHashMap<>();
        deepest.put("deep", "value");
        deepest.put("empty", null);
        List<@Nullable Object> tags = Arrays.asList("first", null, Map.of("nested", deepest));
        Map<String, @Nullable Object> details = new LinkedHashMap<>();
        details.put("note", null);
        details.put("tags", tags);
        Map<String, @Nullable Object> expected = new LinkedHashMap<>();
        expected.put("owner", "payments");
        expected.put("details", details);

        try (var opened = opened(remote, alias)) {
            value(catalogs.attach(opened.writer(), opened.repository()));

            var billing = value(catalogs.entry("catalogs/system/billing"));
            Map<?, ?> mapping = assertInstanceOf(Map.class, billing.fields().get("details"));
            List<?> sequence = assertInstanceOf(List.class, mapping.get("tags"));
            Map<?, ?> inSequence = assertInstanceOf(Map.class, sequence.get(2));
            Map<?, ?> innermost = assertInstanceOf(Map.class, inSequence.get("nested"));

            assertAll(
                    () -> assertThrows(UnsupportedOperationException.class, () -> mapping.put(null, null),
                            "put on the nested mapping"),
                    () -> assertThrows(UnsupportedOperationException.class, () -> mapping.remove("note"),
                            "remove on the nested mapping"),
                    () -> assertThrows(UnsupportedOperationException.class, mapping::clear,
                            "clear on the nested mapping"),
                    () -> assertThrows(UnsupportedOperationException.class, () -> sequence.add(null),
                            "add on the nested sequence"),
                    () -> assertThrows(UnsupportedOperationException.class, () -> sequence.set(0, null),
                            "set on the nested sequence"),
                    () -> assertThrows(UnsupportedOperationException.class, sequence::removeFirst,
                            "remove on the nested sequence"),
                    () -> assertThrows(UnsupportedOperationException.class, sequence::clear,
                            "clear on the nested sequence"),
                    () -> assertThrows(UnsupportedOperationException.class, () -> inSequence.put(null, null),
                            "put on the mapping in the sequence"),
                    () -> assertThrows(UnsupportedOperationException.class, () -> innermost.put(null, null),
                            "put on the mapping in the mapping in the sequence"),
                    () -> assertThrows(UnsupportedOperationException.class, innermost::clear,
                            "clear on the innermost mapping"),
                    () -> assertTrue(mapping.containsKey("note") && mapping.get("note") == null,
                            "a null value of a mapping stays"),
                    () -> assertNull(sequence.get(1), "a null element of a sequence stays"),
                    () -> assertTrue(innermost.containsKey("empty") && innermost.get("empty") == null,
                            "a null value of the innermost mapping stays"),
                    () -> assertEquals(expected, billing.fields(), "the fields, in order"),
                    () -> assertEquals(expected, value(catalogs.entry("catalogs/system/billing")).fields(),
                            "a second read returns the unchanged values"),
                    () -> assertEquals(billing, value(catalogs.entry("catalogs/system/billing")), "an equal entry"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-1 and GDR-NFR-3: a number with an exponent beyond the bound of 1000 makes its catalog unreadable, naming no value")
    void shouldRefuseNumberWithHugeExponent(@Remote LocalRemote remote) throws Exception {
        var files = files();
        files.put("catalog/systems.yaml", SYSTEMS + "  size: 1e2147483648\n");
        files.put("catalog/standards/iso-27001.yaml", ISO + "size: 1e-2147483649\n");
        commitOnMain(remote.repository(), files);
        var alias = word();
        var catalogs = catalogs(alias);

        try (var opened = opened(remote, alias)) {
            value(catalogs.attach(opened.writer(), opened.repository()));

            var system = catalogs.resolve("system", "billing");
            var standard = catalogs.resolve("standard", "iso-27001");

            assertAll(
                    () -> assertEquals(StoreOutcome.MALFORMED, system.outcome(), "the list-file catalog is unreadable"),
                    () -> assertEquals(CatalogSnapshot.UNREADABLE, system.detail(), "the detail names no value"),
                    () -> assertEquals(StoreOutcome.MALFORMED, standard.outcome(),
                            "the directory catalog is unreadable"),
                    () -> assertTrue(resolves(catalogs, "role", "auditor"), "the role catalog stays readable"),
                    () -> assertTrue(resolves(catalogs, "team", "payments"), "the team catalog stays readable"),
                    () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                            "GIT_DIRECTORY-101"),
                    () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                            "line 5, column 9"),
                    () -> LogAsserts.assertNoLogMessagePresent(TestLogLevel.WARN, "2147483648"),
                    () -> LogAsserts.assertNoLogMessagePresent(TestLogLevel.WARN, "2147483649"));
        }
    }

    @ParameterizedTest(name = "GDR-DIR-1: a catalog with the text {0}")
    @ValueSource(strings = {"\"\\UFFFFFFFF\"\n", "\"\\u"})
    @DisplayName("GDR-DIR-1: a refresh with an escape that is no number marks only its catalog unreadable, and the catalogs are not stale")
    void shouldRefreshOtherCatalogsBesideAnEscapeThatIsNoNumber(String text, @Remote LocalRemote remote)
            throws Exception {
        commitOnMain(remote.repository(), files());
        var alias = word();
        var catalogs = catalogs(alias);

        try (var opened = opened(remote, alias)) {
            value(catalogs.attach(opened.writer(), opened.repository()));
            var changed = files();
            changed.put(CatalogSnapshot.ROLES, ROLES + "- id: architect\n  name: Architect\n");
            changed.put("catalog/systems.yaml", SYSTEMS + "  size: " + text);
            commitOnMain(remote.repository(), changed);

            value(opened.writer().fetch());

            var system = catalogs.resolve("system", "billing");
            assertAll(
                    () -> assertEquals(StoreOutcome.MALFORMED, system.outcome(), "only its catalog is unreadable"),
                    () -> assertTrue(resolves(catalogs, "role", "architect"), "the new read replaced the snapshot"),
                    () -> assertTrue(resolves(catalogs, "team", "payments"), "the team catalog"),
                    () -> LogAsserts.assertNoLogMessagePresent(TestLogLevel.WARN, "GIT_DIRECTORY-102"));
        }
    }

    /** A schema of the catalog {@code system} whose number field is checked with {@code multipleOf}. */
    private static final String MULTIPLE_OF_SCHEMA = """
            {"type": "object",
             "properties": {"id": {"type": "string"}, "name": {"type": "string"}, "owner": {"type": "string"},
                            "size": {"type": "number", "multipleOf": 0.5}},
             "required": ["id", "name", "owner"]}
            """;

    @Test
    @DisplayName("GDR-DIR-1: attach on a tip whose catalog holds a number beyond the bound neither throws nor spoils the others")
    void shouldAttachOnTipWithNumberBeyondBound(@Remote LocalRemote remote) throws Exception {
        var files = files();
        files.put("schemas/system.json", MULTIPLE_OF_SCHEMA);
        files.put("catalog/systems.yaml", SYSTEMS + "  size: 1e2147483647\n");
        commitOnMain(remote.repository(), files);
        var alias = word();
        var catalogs = catalogs(alias);

        try (var opened = opened(remote, alias)) {
            var attached = assertDoesNotThrow(() -> catalogs.attach(opened.writer(), opened.repository()),
                    "the number does not escape the first read");

            var system = catalogs.resolve("system", "billing");

            assertAll(
                    () -> assertTrue(attached.isOk(), () -> "the attach succeeds: " + attached.detail()),
                    () -> assertEquals(StoreOutcome.MALFORMED, system.outcome(), "only its catalog is unreadable"),
                    () -> assertEquals(CatalogSnapshot.UNREADABLE, system.detail(), "the detail names no value"),
                    () -> assertTrue(resolves(catalogs, "standard", "iso-27001"), "the other application catalog"),
                    () -> assertTrue(resolves(catalogs, "role", "auditor"), "the role catalog"),
                    () -> assertTrue(resolves(catalogs, "team", "payments"), "the team catalog"),
                    () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN, "GIT_DIRECTORY-101"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-1: a refresh with a number beyond the bound marks only its catalog unreadable and replaces the snapshot of the others")
    void shouldRefreshOtherCatalogsWhenNumberExceedsBound(@Remote LocalRemote remote) throws Exception {
        var initial = files();
        initial.put("schemas/system.json", MULTIPLE_OF_SCHEMA);
        commitOnMain(remote.repository(), initial);
        var alias = word();
        var catalogs = catalogs(alias);

        try (var opened = opened(remote, alias)) {
            value(catalogs.attach(opened.writer(), opened.repository()));
            var changed = files();
            changed.put("schemas/system.json", MULTIPLE_OF_SCHEMA);
            changed.put(CatalogSnapshot.ROLES, ROLES + "- id: architect\n  name: Architect\n");
            changed.put("catalog/systems.yaml", SYSTEMS + "  size: 1e2147483647\n");
            commitOnMain(remote.repository(), changed);

            value(opened.writer().fetch());

            var system = catalogs.resolve("system", "billing");
            assertAll(
                    () -> assertEquals(StoreOutcome.MALFORMED, system.outcome(), "only its catalog is unreadable"),
                    () -> assertTrue(resolves(catalogs, "role", "architect"), "the new read replaced the snapshot"),
                    () -> assertTrue(resolves(catalogs, "standard", "iso-27001"), "the other application catalog"),
                    () -> assertTrue(resolves(catalogs, "team", "payments"), "the team catalog"),
                    () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN, "GIT_DIRECTORY-101"),
                    () -> LogAsserts.assertNoLogMessagePresent(TestLogLevel.WARN, "GIT_DIRECTORY-102"));
        }
    }

    @Test
    // no data the reader accepts makes the first read throw an unchecked exception, so it is forced through the
    // package-private seam from(tree, afterSubscribe), which runs inside the rollback of attach before the first read
    @DisplayName("GDR-DIR-1: an unchecked exception of the first read of attach propagates unchanged after the rollback")
    void shouldPropagateUncheckedExceptionOfFirstReadAfterRollBack(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), files());
        var alias = word();
        var planted = new IllegalStateException(word());
        AtomicBoolean fail = new AtomicBoolean(true);
        var catalogs = value(Catalogs.from(tree(section(alias), DirectoryFixtures.EMPTY_DIRECTORY_ID), () -> {
            if (fail.getAndSet(false)) {
                throw planted;
            }
        }));

        try (var opened = opened(remote, alias)) {
            var writer = opened.writer();
            var repository = opened.repository();
            var thrown = assertThrows(IllegalStateException.class,
                    () -> catalogs.attach(writer, repository), "the unchecked exception propagates");
            var resolved = catalogs.resolve("role", "auditor");
            var entry = catalogs.entry("catalogs/role/auditor");
            var again = catalogs.attach(opened.writer(), opened.repository());

            assertAll(
                    () -> assertSame(planted, thrown, "the exception is passed on unchanged"),
                    () -> assertEquals(StoreOutcome.UNAVAILABLE, resolved.outcome(), "resolve as unattached"),
                    () -> assertEquals(Catalogs.NOT_ATTACHED, resolved.detail(), "nothing stays published"),
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.UNAVAILABLE), entry.outcome(),
                            "entry as unattached"),
                    () -> assertTrue(again.isOk(), () -> "a later attach succeeds: " + again.detail()),
                    () -> assertTrue(resolves(catalogs, "role", "auditor"), "and reads the catalogs"));
        }
    }

    @Test
    // the window between the subscription and the first read of attach cannot be reached through the public API, so
    // the test uses the package-private seam from(tree, afterSubscribe), which changes no public contract
    @DisplayName("GDR-DIR-1: a failed attach leaves no published snapshot, even one a commit of main published meanwhile")
    void shouldLeaveNoSnapshotAfterFailedAttach(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), files());
        var alias = word();
        AtomicReference<Runnable> afterSubscribe = new AtomicReference<>(() -> {
        });
        AtomicReference<StoreResult<Boolean>> publishedMeanwhile = new AtomicReference<>();
        var catalogs = value(Catalogs.from(tree(section(alias), DirectoryFixtures.EMPTY_DIRECTORY_ID),
                () -> afterSubscribe.getAndSet(() -> {
                }).run()));

        try (var opened = opened(remote, alias)) {
            afterSubscribe.set(() -> {
                try {
                    // a commit of main the subscription reads and publishes before the first read of attach
                    var changed = files();
                    changed.put(CatalogSnapshot.ROLES, ROLES + "- id: architect\n  name: Architect\n");
                    commitOnMain(remote.repository(), changed);
                    value(opened.writer().fetch());
                    publishedMeanwhile.set(catalogs.resolve("role", "architect"));
                    // then a tip of main the first read cannot read
                    commitMissingBlobOnMain(opened.repository(), CatalogSnapshot.ROLES);
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            });

            var failed = catalogs.attach(opened.writer(), opened.repository());
            var resolved = catalogs.resolve("role", "architect");
            var entry = catalogs.entry("catalogs/role/architect");

            commitOnMain(opened.repository(), files());
            var again = catalogs.attach(opened.writer(), opened.repository());

            assertAll(
                    () -> assertTrue(value(publishedMeanwhile.get()),
                            "the commit of main was published before the first read failed"),
                    () -> assertFalse(failed.isOk(), "the attach fails with the first read"),
                    () -> assertEquals(StoreOutcome.UNAVAILABLE, resolved.outcome(), "resolve as unattached"),
                    () -> assertEquals(Catalogs.NOT_ATTACHED, resolved.detail(), "the detail"),
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.UNAVAILABLE), entry.outcome(),
                            "entry as unattached"),
                    () -> assertTrue(again.isOk(), () -> "a later attach succeeds: " + again.outcome()),
                    () -> assertTrue(resolves(catalogs, "role", "auditor"), "and reads the catalogs again"),
                    () -> assertFalse(resolves(catalogs, "role", "architect"), "the repaired tip holds no architect"));
        }
    }

    @Test
    // the store delivers a commit of main queued while a subscription starts before subscribe returns, closing the
    // subscription when the listener throws; no test of this module can queue a commit in that window, so the
    // package-private seam attach(writer, clone, subscribe) subscribes and then delivers two commits as the store does,
    // the first read publishing a snapshot and the second throwing inside the read of the clone
    @DisplayName("GDR-DIR-1: an attach whose subscription throws leaves no reservation and no snapshot, and may be repeated")
    void shouldReleaseAttachWhoseSubscriptionThrows(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), files());
        var alias = word();
        var planted = new IllegalStateException(word());
        var catalogs = catalogs(alias);
        AtomicReference<@Nullable StoreResult<Boolean>> publishedMeanwhile = new AtomicReference<>();

        try (var opened = opened(remote, alias); var clone = new ThrowingClone(opened.repository())) {
            var writer = opened.writer();
            var tip = Objects.requireNonNull(opened.repository().resolve(MainTip.MAIN)).name();
            Function<CommitListener, CommitListener.Subscription> deliveringQueuedCommits = listener -> {
                var subscription = writer.subscribe(MainTip.MAIN, listener);
                boolean delivered = false;
                try {
                    listener.committed(MainTip.MAIN, tip);
                    publishedMeanwhile.set(catalogs.resolve("role", "auditor"));
                    clone.plant(planted);
                    listener.committed(MainTip.MAIN, tip);
                    delivered = true;
                } finally {
                    if (!delivered) {
                        subscription.close();
                    }
                }
                return subscription;
            };

            var thrown = assertThrows(IllegalStateException.class,
                    () -> catalogs.attach(writer, clone, deliveringQueuedCommits), "the unchecked exception propagates");
            clone.heal();
            var resolved = catalogs.resolve("role", "auditor");
            var again = catalogs.attach(writer, clone, listener -> writer.subscribe(MainTip.MAIN, listener));

            assertAll(
                    () -> assertTrue(value(Objects.requireNonNull(publishedMeanwhile.get())),
                            "the first delivered commit published a snapshot"),
                    () -> assertSame(planted, thrown, "the exception is passed on unchanged"),
                    () -> assertEquals(StoreOutcome.UNAVAILABLE, resolved.outcome(), "resolve as unattached"),
                    () -> assertEquals(Catalogs.NOT_ATTACHED, resolved.detail(), "no snapshot stays published"),
                    () -> assertTrue(again.isOk(), () -> "a later attach succeeds: " + again.detail()),
                    () -> assertTrue(resolves(catalogs, "role", "auditor"), "and reads the catalogs"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-1: a writer of another repository is refused, and a second attach as well")
    void shouldRefuseForeignWriterAndSecondAttach(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), files());
        var alias = word();
        var catalogs = catalogs(alias);
        Map<String, Object> other = new LinkedHashMap<>(section(alias));

        try (var foreign = open(remote, word(), tree(other, DirectoryFixtures.EMPTY_DIRECTORY_ID), temp);
             var opened = opened(remote, alias)) {
            var refused = catalogs.attach(foreign.writer(), foreign.repository());
            value(catalogs.attach(opened.writer(), opened.repository()));
            var second = catalogs.attach(opened.writer(), opened.repository());

            assertAll(
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.MALFORMED), refused.outcome(),
                            "a writer of another alias"),
                    () -> assertEquals("directory.repository: another repository", refused.detail(), "the key"),
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.REFUSED), second.outcome(),
                            "a second attach"));
        }
    }

    /** Attaches the catalogs of a repository whose team catalog holds the further teams, and resolves a team. */
    private StoreResult<Boolean> teamWith(LocalRemote remote, String furtherTeams) throws IOException {
        var files = files();
        files.put(CatalogSnapshot.TEAMS, TEAMS + furtherTeams);
        commitOnMain(remote.repository(), files);
        var alias = word();
        var catalogs = catalogs(alias);
        try (var opened = opened(remote, alias)) {
            value(catalogs.attach(opened.writer(), opened.repository()));
            assertTrue(resolves(catalogs, "role", "auditor"), "the role catalog stays readable");
            return catalogs.resolve("team", "payments");
        }
    }

    @Test
    @DisplayName("GDR-DIR-1: a parent cycle of two teams makes the team catalog MALFORMED")
    void shouldRefuseParentCycleOfTwoTeams(@Remote LocalRemote remote) throws Exception {
        var team = teamWith(remote, """
                - id: alpha
                  name: Alpha
                  parent: catalogs/team/beta
                - id: beta
                  name: Beta
                  parent: catalogs/team/alpha
                """);

        assertAll(
                () -> assertEquals(StoreOutcome.MALFORMED, team.outcome(), "the team catalog is unreadable"),
                () -> assertEquals(CatalogSnapshot.UNREADABLE, team.detail(), "the detail names no id"),
                () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                        "GIT_DIRECTORY-101: Refused in repository"),
                () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                        "entries[2].parent: a cycle of teams"));
    }

    @Test
    @DisplayName("GDR-DIR-1: a parent cycle of three teams makes the team catalog MALFORMED")
    void shouldRefuseParentCycleOfThreeTeams(@Remote LocalRemote remote) throws Exception {
        var team = teamWith(remote, """
                - id: alpha
                  name: Alpha
                  parent: catalogs/team/payments-api
                - id: beta
                  name: Beta
                  parent: catalogs/team/alpha
                - id: gamma
                  name: Gamma
                  parent: catalogs/team/beta
                - id: delta
                  name: Delta
                  parent: catalogs/team/gamma
                - id: omega
                  name: Omega
                  parent: catalogs/team/omicron
                - id: omicron
                  name: Omicron
                  parent: catalogs/team/pi
                - id: pi
                  name: Pi
                  parent: catalogs/team/omega
                """);

        assertAll(
                () -> assertEquals(StoreOutcome.MALFORMED, team.outcome(), "the team catalog is unreadable"),
                () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                        "entries[6].parent: a cycle of teams"));
    }

    @Test
    @DisplayName("GDR-DIR-1: a chain of parents without a cycle stays readable")
    void shouldAcceptChainOfParents(@Remote LocalRemote remote) throws Exception {
        var team = teamWith(remote, """
                - id: alpha
                  name: Alpha
                  parent: catalogs/team/payments-api
                - id: beta
                  name: Beta
                  parent: catalogs/team/alpha
                """);

        assertTrue(value(team), "the team catalog is readable");
    }

    /** Reads the snapshot of a repository whose team catalog holds the given teams, through the reader directly. */
    private static CatalogSnapshot snapshotWithTeams(LocalRemote remote, String alias, String teams)
            throws IOException {
        var files = files();
        files.put(CatalogSnapshot.TEAMS, teams);
        commitOnMain(remote.repository(), files);
        var configuration = value(DirectoryConfiguration.from(tree(section(alias),
                DirectoryFixtures.EMPTY_DIRECTORY_ID)));
        return CatalogSnapshot.read(value(MainTip.read(remote.repository(), CatalogSnapshot.scope(configuration))),
                configuration, alias, null);
    }

    @Test
    @DisplayName("GDR-DIR-1: a long valid chain of parents is checked in time linear in the teams and stays readable")
    void shouldAcceptLongChainOfParents(@Remote LocalRemote remote) {
        var teams = new StringBuilder("entries:\n- id: t0\n  name: Root\n");
        for (int index = 1; index < LONG_CHAIN; index++) {
            teams.append("- id: t").append(index).append("\n  name: Team\n  parent: catalogs/team/t").append(index - 1)
                    .append('\n');
        }

        var snapshot = assertTimeoutPreemptively(Duration.ofSeconds(LONG_CHAIN_SECONDS),
                () -> snapshotWithTeams(remote, word(), teams.toString()), "the chain is checked in time");

        assertAll(
                () -> assertTrue(value(snapshot.resolve("team", "t" + (LONG_CHAIN - 1))), "the deepest team"),
                () -> assertEquals(LONG_CHAIN, Objects.requireNonNull(snapshot.entries("team")).size(),
                        "every team is served"));
    }

    @Test
    @DisplayName("GDR-DIR-1: a long chain below a left-out root, deepest first, is left out in time linear in the teams")
    void shouldLeaveOutLongChainBelowLeftOutRoot(@Remote LocalRemote remote) {
        var teams = new StringBuilder("entries:\n- id: payments\n  name: Payments\n");
        for (int index = LONG_CHAIN - 1; index >= 1; index--) {
            teams.append("- id: t").append(index).append("\n  name: Team\n  parent: catalogs/team/")
                    .append(index == 1 ? "7" : "t" + (index - 1)).append('\n');
        }
        teams.append("- id: 7\n  name: Numbered\n");

        var snapshot = assertTimeoutPreemptively(Duration.ofSeconds(LONG_CHAIN_SECONDS),
                () -> snapshotWithTeams(remote, word(), teams.toString()), "the chain is left out in time");

        assertAll(
                () -> assertTrue(value(snapshot.resolve("team", "payments")), "the catalog stays readable"),
                () -> assertFalse(value(snapshot.resolve("team", "t1")), "the child of the left-out root"),
                () -> assertFalse(value(snapshot.resolve("team", "t" + (LONG_CHAIN - 1))), "the deepest team"),
                () -> assertEquals(1, Objects.requireNonNull(snapshot.entries("team")).size(), "only payments"),
                () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                        "entries[1].parent: a team left out of the catalog"),
                () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                        "[" + (LONG_CHAIN - 1) + "].parent: a team left out of the catalog"),
                () -> LogAsserts.assertNoLogMessagePresent(TestLogLevel.WARN, "GIT_DIRECTORY-101"));
    }

    @Test
    @DisplayName("GDR-DIR-1: a team kept with an id wins over an entry left out with the same id: its children stay")
    void shouldKeepChildrenOfRetainedParentWithIdOfLeftOutEntry(@Remote LocalRemote remote) throws Exception {
        var snapshot = snapshotWithTeams(remote, word(), TEAMS + """
                - id: 7
                  name: Numbered
                - id: '7'
                  name: Seven
                - id: kid
                  name: Kid
                  parent: catalogs/team/7
                """);

        assertAll(
                () -> assertTrue(value(snapshot.resolve("team", "7")), "the kept team"),
                () -> assertTrue(value(snapshot.resolve("team", "kid")), "its child stays"),
                () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN, "entries[2].id: not a string"),
                () -> LogAsserts.assertNoLogMessagePresent(TestLogLevel.WARN, "a team left out of the catalog"),
                () -> LogAsserts.assertNoLogMessagePresent(TestLogLevel.WARN, "GIT_DIRECTORY-101"));
    }

    @Test
    @DisplayName("GDR-DIR-1 and GDR-NFR-3: an entry whose id or name is a number, a boolean or null is left out alone")
    void shouldSkipEntryWithScalarIdOrName(@Remote LocalRemote remote) throws Exception {
        var files = files();
        files.put(CatalogSnapshot.ROLES, ROLES + "- id: 123\n  name: Numbered\n- id: true\n  name: Flagged\n"
                + "- id: unnamed\n  name: null\n");
        files.put("catalog/standards/nist.yaml", "id: nist\nname: 42\nversion: '1'\n");
        commitOnMain(remote.repository(), files);
        var alias = word();
        var catalogs = catalogs(alias);

        try (var opened = opened(remote, alias)) {
            value(catalogs.attach(opened.writer(), opened.repository()));

            assertAll(
                    () -> assertTrue(resolves(catalogs, "role", "security-champion"), "the others are served"),
                    () -> assertFalse(resolves(catalogs, "role", "unnamed"), "an entry with a null name is left out"),
                    () -> assertTrue(resolves(catalogs, "standard", "iso-27001"), "the directory catalog is served"),
                    () -> assertFalse(resolves(catalogs, "standard", "nist"), "an entry file with a number as name"),
                    () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                            "GIT_DIRECTORY-100: Skipped the entry " + CatalogSnapshot.ROLES + ": entries[2].id: not a string"),
                    () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                            CatalogSnapshot.ROLES + ": entries[3].id: not a string"),
                    () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                            CatalogSnapshot.ROLES + ": entries[4].name: not a string"),
                    () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                            "catalog/standards/nist.yaml: the root.name: not a string"),
                    () -> LogAsserts.assertNoLogMessagePresent(TestLogLevel.WARN, "GIT_DIRECTORY-101"),
                    () -> LogAsserts.assertNoLogMessagePresent(TestLogLevel.WARN, "Numbered"),
                    () -> LogAsserts.assertNoLogMessagePresent(TestLogLevel.WARN, "Flagged"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-1: an id of string type outside the form still refuses the file")
    void shouldRefuseFileWithIdStringOutsideForm(@Remote LocalRemote remote) throws Exception {
        var files = files();
        files.put(CatalogSnapshot.ROLES, ROLES + "- id: 'not an id'\n  name: Spaced\n");
        commitOnMain(remote.repository(), files);
        var alias = word();
        var catalogs = catalogs(alias);

        try (var opened = opened(remote, alias)) {
            value(catalogs.attach(opened.writer(), opened.repository()));

            assertEquals(StoreOutcome.MALFORMED, catalogs.resolve("role", "auditor").outcome(),
                    "the role catalog is unreadable");
        }
    }

    @Test
    // a tip of the clone that no fetch delivers is read through the package-private seam refresh()
    @DisplayName("GDR-DIR-1: a failed refresh makes every read UNAVAILABLE and stale until a commit reads again")
    void shouldBeStaleAfterFailedRefresh(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), files());
        var alias = word();
        var catalogs = catalogs(alias);

        try (var opened = opened(remote, alias)) {
            value(catalogs.attach(opened.writer(), opened.repository()));
            commitMissingBlobOnMain(opened.repository(), CatalogSnapshot.ROLES);

            catalogs.refresh();
            var resolved = catalogs.resolve("role", "auditor");
            var entry = catalogs.entry("catalogs/role/auditor");
            var team = catalogs.resolve("team", "payments");
            commitOnMain(opened.repository(), files());
            catalogs.refresh();

            assertAll(
                    () -> assertEquals(StoreOutcome.UNAVAILABLE, resolved.outcome(), "resolve while stale"),
                    () -> assertEquals(Catalogs.STALE, resolved.detail(), "the fixed detail"),
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.UNAVAILABLE), entry.outcome(),
                            "entry while stale"),
                    () -> assertEquals(Catalogs.STALE, entry.detail(), "the fixed detail of entry"),
                    () -> assertEquals(StoreOutcome.UNAVAILABLE, team.outcome(),
                            "no catalog of the previous snapshot is served"),
                    () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                            "GIT_DIRECTORY-102: Could not read in repository " + alias
                                    + " the catalogs, marking the directory stale"),
                    () -> assertTrue(resolves(catalogs, "role", "auditor"), "the next read clears the mark"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-1: an attach on a clone whose main is a commit JGit cannot parse is FAILED, naming the converted class")
    void shouldFailAttachOnMalformedTipCommit(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), files());
        var alias = word();
        var catalogs = catalogs(alias);

        try (var opened = opened(remote, alias)) {
            MalformedObjects.writeLooseRef(opened.repository(), MainTip.MAIN,
                    MalformedObjects.invalidTreeIdCommit(opened.repository()));

            var failed = catalogs.attach(opened.writer(), opened.repository());
            var resolved = catalogs.resolve("role", "auditor");

            assertAll(
                    () -> assertEquals(new DirectoryResult.PassedOn(new StoreResult.PassedOn(GitOutcome.FAILED)),
                            failed.outcome(), "the attach passes the failed read on"),
                    () -> assertEquals(MainTip.MAIN + ": " + CorruptObjectException.class.getSimpleName(),
                            failed.detail(), "naming the converted class"),
                    () -> assertEquals(Catalogs.NOT_ATTACHED, resolved.detail(), "nothing stays attached"));
        }
    }

    @Test
    // a tip of the clone that no fetch delivers is read through the package-private seam refresh()
    @DisplayName("GDR-DIR-1: a refresh onto a commit JGit cannot parse marks the catalogs stale")
    void shouldBeStaleAfterRefreshOntoMalformedCommit(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), files());
        var alias = word();
        var catalogs = catalogs(alias);

        try (var opened = opened(remote, alias)) {
            value(catalogs.attach(opened.writer(), opened.repository()));
            MalformedObjects.writeLooseRef(opened.repository(), MainTip.MAIN,
                    MalformedObjects.endsAfterTreeLineCommit(opened.repository(),
                            MalformedObjects.emptyTree(opened.repository())));

            catalogs.refresh();
            var resolved = catalogs.resolve("role", "auditor");

            assertAll(
                    () -> assertEquals(StoreOutcome.UNAVAILABLE, resolved.outcome(), "resolve while stale"),
                    () -> assertEquals(Catalogs.STALE, resolved.detail(), "the fixed detail"),
                    () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                            "GIT_DIRECTORY-102: Could not read in repository " + alias
                                    + " the catalogs, marking the directory stale"));
        }
    }

    @Test
    // no data the reader accepts makes a read throw an unchecked exception, so it is planted inside the read itself,
    // into the reference read of the clone the catalogs are attached to; the exception is not caught, so it is no
    // failed result and is not logged (shouldBeStaleAfterFailedRefresh is the control of a failed result), but the
    // catalogs fail closed; the refresh is called through the package-private seam refresh()
    @DisplayName("GDR-DIR-1: an unchecked exception of a refresh propagates unchanged and leaves the reads UNAVAILABLE")
    void shouldPropagateUncheckedExceptionOfRefresh(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), files());
        var alias = word();
        var planted = new IllegalStateException(word());
        var catalogs = catalogs(alias);

        try (var opened = opened(remote, alias); var clone = new ThrowingClone(opened.repository())) {
            var writer = opened.writer();
            value(catalogs.attach(writer, clone, listener -> writer.subscribe(MainTip.MAIN, listener)));
            clone.plant(planted);

            var thrown = assertThrows(IllegalStateException.class, catalogs::refresh,
                    "the unchecked exception propagates");
            clone.heal();
            var resolved = catalogs.resolve("role", "auditor");
            var entry = catalogs.entry("catalogs/role/auditor");
            commitOnMain(opened.repository(), files());
            catalogs.refresh();

            assertAll(
                    () -> assertSame(planted, thrown, "the exception is passed on unchanged"),
                    () -> assertEquals(StoreOutcome.UNAVAILABLE, resolved.outcome(),
                            "the previous snapshot is not served as current"),
                    () -> assertEquals(Catalogs.STALE, resolved.detail(), "the fixed detail"),
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.UNAVAILABLE), entry.outcome(),
                            "entry while stale"),
                    () -> LogAsserts.assertNoLogMessagePresent(TestLogLevel.WARN, "GIT_DIRECTORY-102"),
                    () -> assertTrue(resolves(catalogs, "role", "auditor"),
                            "the next successful read of a new commit clears the mark"));
        }
    }

    @Test
    // the window between a failed read and its stale mark is reached through the package-private seam
    // from(tree, afterSubscribe, afterFailedRead); the newer read runs on another thread, as the first read of an attach
    // does beside the read of a delivered commit
    @DisplayName("GDR-DIR-1: a failed read never leaves stale a newer snapshot another read published while it was pending")
    void shouldNotLeaveNewerSnapshotStale(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), files());
        var alias = word();
        AtomicReference<Runnable> afterFailedRead = new AtomicReference<>(() -> {
        });
        var catalogs = value(Catalogs.from(tree(section(alias), DirectoryFixtures.EMPTY_DIRECTORY_ID), () -> {
        }, () -> afterFailedRead.getAndSet(() -> {
        }).run()));
        ExecutorService executor = Executors.newSingleThreadExecutor();

        try (var opened = opened(remote, alias)) {
            value(catalogs.attach(opened.writer(), opened.repository()));
            commitMissingBlobOnMain(opened.repository(), CatalogSnapshot.ROLES);
            AtomicReference<Future<?>> newer = new AtomicReference<>();
            afterFailedRead.set(() -> {
                // a newer commit of main whose read succeeds, read on another thread while the failed read is pending
                newer.set(executor.submit(() -> {
                    commitOnMain(opened.repository(), files());
                    catalogs.refresh();
                    return null;
                }));
                awaitBriefly(newer.get());
            });

            catalogs.refresh();
            newer.get().get(TIMEOUT_SECONDS, TimeUnit.SECONDS);

            assertTrue(resolves(catalogs, "role", "auditor"), "the newer read is served, the catalogs are not stale");
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    @DisplayName("GDR-DIR-1: closing the subscription detaches the catalogs, and a new attach succeeds")
    void shouldAttachAgainAfterClose(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), files());
        var alias = word();
        var catalogs = catalogs(alias);

        try (var opened = opened(remote, alias)) {
            var subscription = value(catalogs.attach(opened.writer(), opened.repository()));

            subscription.close();
            var detached = catalogs.resolve("role", "auditor");
            var again = catalogs.attach(opened.writer(), opened.repository());
            subscription.close();

            assertAll(
                    () -> assertEquals(StoreOutcome.UNAVAILABLE, detached.outcome(), "unattached after the close"),
                    () -> assertEquals(Catalogs.NOT_ATTACHED, detached.detail(), "the detail"),
                    () -> assertTrue(again.isOk(), () -> "a new attach succeeds: " + again.detail()),
                    () -> assertTrue(resolves(catalogs, "role", "auditor"),
                            "closing the old subscription again leaves the new attachment"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-1: a directory catalog with more entry files than the ceiling is unreadable")
    void shouldRefuseDirectoryAboveCeiling(@Remote LocalRemote remote) throws Exception {
        var files = files();
        for (int index = 0; index < CatalogSnapshot.MAX_ENTRY_FILES; index++) {
            files.put("catalog/standards/s" + index + ".yaml", ISO);
        }
        commitOnMain(remote.repository(), files);
        var alias = word();
        var catalogs = catalogs(alias);

        try (var opened = opened(remote, alias)) {
            value(catalogs.attach(opened.writer(), opened.repository()));

            assertAll(
                    () -> assertEquals(StoreOutcome.MALFORMED, catalogs.resolve("standard", "iso-27001").outcome(),
                            "the directory catalog is unreadable"),
                    () -> assertTrue(resolves(catalogs, "system", "billing"), "the other catalogs stay readable"),
                    () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                            "catalog/standards: more than " + CatalogSnapshot.MAX_ENTRY_FILES + " entry files"));
        }
    }

    @Test
    // the one definition of the built-in catalogs drives the scope; the literal paths are the contract it must keep
    @DisplayName("GDR-DIR-1: the scope of a read holds the list file of every built-in catalog")
    void shouldScopeTheListFileOfEveryBuiltInCatalog() {
        var configuration = value(DirectoryConfiguration.from(tree(section(word()),
                DirectoryFixtures.EMPTY_DIRECTORY_ID)));

        var files = CatalogSnapshot.scope(configuration).files();

        assertAll(
                () -> assertEquals(List.of("catalog/roles.yaml", "catalog/teams.yaml",
                        "catalog/communication-types.yaml"), Arrays.stream(CatalogSnapshot.BuiltIn.values())
                        .map(CatalogSnapshot.BuiltIn::listFile).toList(), "the built-in catalogs and their list files"),
                () -> assertTrue(Arrays.stream(CatalogSnapshot.BuiltIn.values())
                        .allMatch(builtIn -> files.contains(builtIn.listFile())), () -> "the scope: " + files));
    }

    @Test
    // no data the reader accepts makes the validator of git-forms throw, so the failure is forced through the
    // package-private seam CatalogSnapshot.read(tip, configuration, alias, previous, validation)
    @DisplayName("GDR-DIR-1 and GDR-NFR-3: the IllegalArgumentException the validator declares refuses only its catalog, logged without the exception text")
    void shouldRefuseOnlyCatalogWhoseValidationFails(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), files());
        var alias = word();
        var planted = word();
        var configuration = value(DirectoryConfiguration.from(tree(section(alias),
                DirectoryFixtures.EMPTY_DIRECTORY_ID)));
        var tip = value(MainTip.read(remote.repository(), CatalogSnapshot.scope(configuration)));

        var snapshot = CatalogSnapshot.read(tip, configuration, alias, null, (schema, entry) -> {
            if ("billing".equals(entry.get("id"))) {
                throw new IllegalArgumentException(planted);
            }
            return CatalogSnapshot.SCHEMA_VALIDATION.valid(schema, entry);
        });
        var system = snapshot.resolve("system", "billing");

        assertAll(
                () -> assertEquals(StoreOutcome.MALFORMED, system.outcome(), "the catalog of the failure is unreadable"),
                () -> assertEquals(CatalogSnapshot.UNREADABLE, system.detail(), "the detail names no value"),
                () -> assertTrue(value(snapshot.resolve("standard", "iso-27001")), "the other application catalog"),
                () -> assertTrue(value(snapshot.resolve("role", "auditor")), "the role catalog"),
                () -> assertTrue(value(snapshot.resolve("team", "payments")), "the team catalog"),
                () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                        "GIT_DIRECTORY-101: Refused in repository " + alias),
                () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                        "entries[0]: outside the data model of the schema validation"),
                () -> LogAsserts.assertNoLogMessagePresent(TestLogLevel.WARN, planted),
                () -> LogAsserts.assertNoLogMessagePresent(TestLogLevel.WARN, "IllegalArgumentException"));
    }

    @Test
    // no data the reader accepts makes the validator of git-forms throw, so the failure is forced through the
    // package-private seam CatalogSnapshot.read(tip, configuration, alias, previous, validation)
    @DisplayName("GDR-DIR-1: any other exception of the validator, here an ArithmeticException, propagates unchanged out of the read")
    void shouldPropagateOtherExceptionOfValidation(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), files());
        var alias = word();
        var configuration = value(DirectoryConfiguration.from(tree(section(alias),
                DirectoryFixtures.EMPTY_DIRECTORY_ID)));
        var tip = value(MainTip.read(remote.repository(), CatalogSnapshot.scope(configuration)));
        var planted = new ArithmeticException(word());

        var thrown = assertThrows(ArithmeticException.class,
                () -> CatalogSnapshot.read(tip, configuration, alias, null, (schema, entry) -> {
                    throw planted;
                }), "the exception the validator does not declare propagates");

        assertSame(planted, thrown, "the exception is passed on unchanged");
    }

    @Test
    @DisplayName("GDR-DIR-1: a rewind of main delivers no refresh and leaves the published catalogs until the next commit")
    void shouldKeepCatalogsAfterRewindOfMain(@Remote LocalRemote remote) throws Exception {
        var first = commitOnMain(remote.repository(), files());
        var alias = word();
        var catalogs = catalogs(alias);

        try (var opened = opened(remote, alias)) {
            value(catalogs.attach(opened.writer(), opened.repository()));
            var changed = files();
            changed.put(CatalogSnapshot.ROLES, ROLES + "- id: architect\n  name: Architect\n");
            commitOnMain(remote.repository(), changed);
            value(opened.writer().fetch());
            var published = catalogs.snapshot();

            rewindMain(remote.repository(), first);
            value(opened.writer().fetch());
            var afterRewind = catalogs.snapshot();
            boolean architectAfterRewind = resolves(catalogs, "role", "architect");
            var next = files();
            next.put(CatalogSnapshot.ROLES, ROLES + "- id: builder\n  name: Builder\n");
            commitOnMain(remote.repository(), next);
            value(opened.writer().fetch());

            assertAll(
                    () -> assertSame(published, afterRewind, "the rewind publishes nothing"),
                    () -> assertTrue(architectAfterRewind, "the rewound commit is still served"),
                    () -> assertTrue(resolves(catalogs, "role", "builder"), "the next commit refreshes"),
                    () -> assertFalse(resolves(catalogs, "role", "architect"), "and replaces the rewound state"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-1: a deletion of main delivers no refresh and leaves the published catalogs until the next commit")
    void shouldKeepCatalogsAfterDeletionOfMain(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), files());
        var alias = word();
        var catalogs = catalogs(alias);

        try (var opened = opened(remote, alias)) {
            value(catalogs.attach(opened.writer(), opened.repository()));
            var published = catalogs.snapshot();

            deleteMain(remote.repository());
            value(opened.writer().fetch());
            var afterDeletion = catalogs.snapshot();
            boolean auditorAfterDeletion = resolves(catalogs, "role", "auditor");
            var next = files();
            next.put(CatalogSnapshot.ROLES, ROLES + "- id: builder\n  name: Builder\n");
            commitOnMain(remote.repository(), next);
            value(opened.writer().fetch());

            assertAll(
                    () -> assertSame(published, afterDeletion, "the deletion publishes nothing"),
                    () -> assertTrue(auditorAfterDeletion, "the deleted tip is still served"),
                    () -> assertTrue(resolves(catalogs, "role", "builder"), "the next commit refreshes"));
        }
    }

    @Test
    // a late delivery of the earlier commit is simulated through the package-private seam refresh()
    @DisplayName("GDR-DIR-1: of two refreshes the later commit wins, and a late refresh never brings back the earlier one")
    void shouldKeepLaterCommitOfTwoRefreshes(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), files());
        var alias = word();
        var catalogs = catalogs(alias);

        try (var opened = opened(remote, alias)) {
            value(catalogs.attach(opened.writer(), opened.repository()));
            var earlier = files();
            earlier.put(CatalogSnapshot.ROLES, ROLES + "- id: architect\n  name: Architect\n");
            commitOnMain(remote.repository(), earlier);
            value(opened.writer().fetch());
            var later = files();
            later.put(CatalogSnapshot.ROLES, ROLES + "- id: builder\n  name: Builder\n");
            var laterId = commitOnMain(remote.repository(), later);
            value(opened.writer().fetch());
            var published = catalogs.snapshot();

            catalogs.refresh();

            assertAll(
                    () -> assertEquals(laterId.name(), Objects.requireNonNull(published).commitId(),
                            "the later commit is published"),
                    () -> assertSame(published, catalogs.snapshot(), "a late refresh publishes nothing"),
                    () -> assertTrue(resolves(catalogs, "role", "builder"), "the later commit is served"),
                    () -> assertFalse(resolves(catalogs, "role", "architect"), "the earlier one never again"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-1: a commit that touches no file of a catalog reuses that catalog unparsed")
    void shouldReuseUnchangedCatalogs(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), files());
        var alias = word();
        var catalogs = catalogs(alias);

        try (var opened = opened(remote, alias)) {
            value(catalogs.attach(opened.writer(), opened.repository()));
            var before = Objects.requireNonNull(catalogs.snapshot());
            var changed = files();
            changed.put(CatalogSnapshot.ROLES, ROLES + "- id: architect\n  name: Architect\n");
            commitOnMain(remote.repository(), changed);

            value(opened.writer().fetch());
            var after = Objects.requireNonNull(catalogs.snapshot());

            assertAll(
                    () -> assertNotSame(before, after, "a new snapshot"),
                    () -> assertNotSame(before.entries("role"), after.entries("role"), "the changed catalog"),
                    () -> assertSame(before.entries("team"), after.entries("team"), "the team catalog is reused"),
                    () -> assertSame(before.entries("system"), after.entries("system"), "a list-file catalog"),
                    () -> assertSame(before.entries("standard"), after.entries("standard"), "a directory catalog"),
                    () -> assertTrue(resolves(catalogs, "role", "architect"), "the changed catalog is read"));
        }
    }
}
