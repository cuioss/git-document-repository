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
import static de.cuioss.git.document.directory.DirectoryFixtures.directory;
import static de.cuioss.git.document.directory.DirectoryFixtures.fileOnMain;
import static de.cuioss.git.document.directory.DirectoryFixtures.signing;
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
import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;


import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.core.JGitRepositoryOperations;
import de.cuioss.git.document.core.RemotePolicy;
import de.cuioss.git.document.store.Attestation;
import de.cuioss.git.document.store.Caller;
import de.cuioss.git.document.store.DocumentCollection;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.Draft;
import de.cuioss.git.document.store.DraftQuery;
import de.cuioss.git.document.store.PersonDirectory;
import de.cuioss.git.document.store.SaveResult;
import de.cuioss.git.document.store.SaveStep;
import de.cuioss.git.document.store.StoreConfiguration;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreProviders;
import de.cuioss.git.document.store.StoreRepository;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.StoreWriter;
import de.cuioss.git.document.store.TechnicalUser;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.TestLoggerFactory;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import org.easymock.EasyMock;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The catalog check {@link Catalogs#saveStep()} against a {@code git-testing} local remote, through a real
 * {@link StoreWriter#save(Caller, Attestation, DocumentKey, Map, String, SaveStep)} of a draft of the collection
 * {@value #COLLECTION}, kind {@link DocumentCollection.Kind#MAIN}: a change the read of the catalogs would refuse or
 * leave out, and the deletion of an entry, are refused as {@link StoreOutcome#MALFORMED} with nothing pushed and the
 * draft kept; a valid change is saved onto {@code main}. Without the check each refused change would be pushed, so
 * every refusal test fails without it.
 */
@EnableGeneratorController
@EnableTestLogger(rootLevel = TestLogLevel.INFO)
@DisplayName("Catalogs.saveStep(): the catalog check")
class CatalogCheckTest {

    /** The name of the collection of the catalog changes. */
    private static final String COLLECTION = "catalog-changes";

    /** The collection of the catalog changes, saved onto {@code main}. */
    private static final DocumentCollection CHANGES = new DocumentCollection(COLLECTION,
            DocumentCollection.Kind.MAIN);

    /** The id of the person directory of the writer, which knows the one pseudonym of the test. */
    private static final String DIRECTORY_ID = "catalog-check-directory";

    private static final String ROLES = """
            entries:
            - id: security-champion
              name: Security champion
            - id: auditor
              name: Auditor
            """;

    private static final String TEAMS = """
            entries:
            - id: payments
              name: Payments
            - id: payments-api
              name: Payments API
              parent: catalogs/team/payments
            """;

    private static final String SYSTEMS_FILE = "catalog/systems.yaml";

    private static final String SYSTEM_SCHEMA_FILE = "schemas/system.json";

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

    private static final String STANDARDS = "catalog/standards";

    private static final String STANDARD_SCHEMA_FILE = "schemas/standard.json";

    private static final String STANDARD_SCHEMA = """
            {"type": "object", "properties": {"version": {"type": "string"}}, "required": ["version"]}
            """;

    @TempDir
    Path temp;

    /** The files on {@code main} before every save. */
    private static Map<String, String> files() {
        Map<String, String> files = new TreeMap<>();
        files.put(CatalogSnapshot.ROLES, ROLES);
        files.put(CatalogSnapshot.TEAMS, TEAMS);
        return files;
    }

    /** The commit {@code main} of the remote points at. */
    private static ObjectId remoteMain(LocalRemote remote) throws IOException {
        return remote.repository().exactRef(MainTip.MAIN).getObjectId();
    }

    /** Opens the writer of the directory's repository with the collection {@value #COLLECTION} declared. */
    private DirectoryFixtures.Opened open(LocalRemote remote, String alias, Map<String, Object> tree,
            PersonDirectory persons) {
        StoreConfiguration configuration = value(StoreConfiguration.from(tree, RemotePolicy.localOnly()));
        StoreProviders providers = value(StoreProviders.select(configuration, List.of(signing()), List.of(),
                List.of(persons)));
        var storeRepository = new StoreRepository(alias, remote.uri().toString(), word(), null);
        var user = new TechnicalUser(word(), null, new UsernamePasswordCredentialsProvider(word(), word()));
        Path gitDir = temp.resolve(alias + "-" + word() + ".git");
        StoreWriter writer = value(StoreWriter.open(storeRepository, gitDir, user, configuration, List.of(CHANGES),
                providers, new JGitRepositoryOperations(RemotePolicy.localOnly()), Clock.systemUTC()));
        return new DirectoryFixtures.Opened(writer, writer.repository());
    }

    /**
     * What one save of a catalog change reports, and what the remote and the writer hold afterwards: the drafts are
     * those of the pseudonym of the caller.
     */
    private record Outcome(SaveResult saved, ObjectId before, ObjectId after, List<Draft> drafts, String keyId) {

        boolean draftKept() {
            return drafts.stream()
                    .anyMatch(draft -> COLLECTION.equals(draft.collection()) && draft.id().equals(keyId));
        }
    }

    /**
     * Drafts the files of a change and saves the draft with the catalog check, the catalogs attached to the writer
     * when {@code attached}.
     */
    private Outcome save(LocalRemote remote, Map<String, String> change, boolean attached) throws IOException {
        commitOnMain(remote.repository(), files());
        List<GitTreeEdit> edits = change.entrySet().stream()
                .<GitTreeEdit>map(file -> new GitTreeEdit.Put(file.getKey(), file.getValue().getBytes(UTF_8)))
                .toList();
        return saveOnMain(remote, edits, attached);
    }

    /**
     * Drafts the edits onto the tip {@code main} of the remote holds and saves the draft with the catalog check, the
     * catalogs attached to the writer when {@code attached}.
     */
    private Outcome saveOnMain(LocalRemote remote, List<GitTreeEdit> edits, boolean attached) throws IOException {
        var alias = word();
        return saveOnMain(remote, alias, directory(alias), edits, attached);
    }

    /**
     * Drafts the edits onto the tip {@code main} of the remote holds and saves the draft with the catalog check of the
     * section {@code directory}, the catalogs attached to the writer when {@code attached}.
     */
    private Outcome saveOnMain(LocalRemote remote, String alias, Map<String, Object> section, List<GitTreeEdit> edits,
            boolean attached) throws IOException {
        var pseudonym = word();
        var persons = onePseudonym(pseudonym);
        Map<String, Object> tree = tree(section, DIRECTORY_ID);
        var catalogs = value(Catalogs.from(tree));
        ObjectId before = remoteMain(remote);

        try (var opened = open(remote, alias, tree, persons)) {
            StoreWriter writer = opened.writer();
            if (attached) {
                value(catalogs.attach(writer, opened.repository()));
            }
            var caller = Caller.of(word(), word());
            var attestation = attestation();
            var key = new DocumentKey(CHANGES, "catalogs");
            Map<String, String> leases = Map.of();
            var message = word();
            value(writer.draft(caller, key, edits, message));

            SaveStep check = catalogs.saveStep();
            SaveResult saved = writer.save(caller, attestation, key, leases, message, check);

            return new Outcome(saved, before, remoteMain(remote), value(writer.draftFinder().find(DraftQuery.of(pseudonym))), key.id());
        }
    }

    private static void assertRefused(Outcome outcome) {
        assertAll(
                () -> assertEquals(StoreOutcome.MALFORMED, outcome.saved().outcome(), "the check refuses the save"),
                () -> assertEquals(outcome.before(), outcome.after(), "nothing is pushed"),
                () -> assertTrue(outcome.draftKept(), "the draft is kept"));
    }

    @Test
    @DisplayName("a change that deletes an entry is refused")
    void shouldRefuseDeletedEntry(@Remote LocalRemote remote) throws Exception {
        var outcome = save(remote, Map.of(CatalogSnapshot.ROLES, """
                entries:
                - id: security-champion
                  name: Security champion
                """), false);

        assertRefused(outcome);
    }

    @Test
    @DisplayName("a change that gives a team an unknown parent is refused")
    void shouldRefuseUnknownTeamParent(@Remote LocalRemote remote) throws Exception {
        var outcome = save(remote, Map.of(CatalogSnapshot.TEAMS,
                TEAMS + "- id: platform\n  name: Platform\n  parent: catalogs/team/unknown\n"), false);

        assertAll(
                () -> assertRefused(outcome),
                () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                        "entries[2].parent: no team of the catalog"));
    }

    @Test
    @DisplayName("a change that makes two teams each other's parent is refused")
    void shouldRefuseTwoTeamCycle(@Remote LocalRemote remote) throws Exception {
        var outcome = save(remote, Map.of(CatalogSnapshot.TEAMS, TEAMS
                + "- id: first\n  name: First\n  parent: catalogs/team/second\n"
                + "- id: second\n  name: Second\n  parent: catalogs/team/first\n"), false);

        assertAll(
                () -> assertRefused(outcome),
                () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN, "GIT_DIRECTORY-101"));
    }

    @Test
    @DisplayName("a change that adds a duplicate id is refused")
    void shouldRefuseDuplicateId(@Remote LocalRemote remote) throws Exception {
        var outcome = save(remote, Map.of(CatalogSnapshot.ROLES,
                ROLES + "- id: auditor\n  name: Second auditor\n"), false);

        assertAll(
                () -> assertRefused(outcome),
                () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN, "GIT_DIRECTORY-101"));
    }

    @Test
    @DisplayName("a change that adds an entry the read leaves out, an id that is no string, is refused")
    void shouldRefuseEntryLeftOut(@Remote LocalRemote remote) throws Exception {
        var outcome = save(remote, Map.of(CatalogSnapshot.ROLES, ROLES + "- id: 42\n  name: Numbered\n"), false);

        assertAll(
                () -> assertRefused(outcome),
                () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN, "GIT_DIRECTORY-100"));
    }

    @Test
    @DisplayName("a valid change, a new entry and a retired flag set, is saved onto main")
    void shouldSaveValidChange(@Remote LocalRemote remote) throws Exception {
        var roles = """
                entries:
                - id: security-champion
                  name: Security champion
                - id: auditor
                  name: Auditor
                  retired: true
                - id: reviewer
                  name: Reviewer
                """;

        var outcome = save(remote, Map.of(CatalogSnapshot.ROLES, roles), true);

        assertAll(
                () -> assertInstanceOf(SaveResult.Saved.class, outcome.saved(), "the save goes through"),
                () -> assertEquals(Optional.of(roles), fileOnMain(remote.repository(), CatalogSnapshot.ROLES),
                        "main holds the change"),
                () -> LogAsserts.assertNoLogMessagePresent(TestLogLevel.WARN, "GIT_DIRECTORY-10"));
    }

    @Test
    @DisplayName("a valid change is saved by the check of catalogs not attached to the writer")
    void shouldSaveValidChangeUnattached(@Remote LocalRemote remote) throws Exception {
        var teams = TEAMS + "- id: platform\n  name: Platform\n  parent: catalogs/team/payments\n";

        var outcome = save(remote, Map.of(CatalogSnapshot.TEAMS, teams), false);

        assertAll(
                () -> assertInstanceOf(SaveResult.Saved.class, outcome.saved(), "the save goes through"),
                () -> assertEquals(Optional.of(teams), fileOnMain(remote.repository(), CatalogSnapshot.TEAMS),
                        "main holds the change"));
    }

    @Test
    @DisplayName("a change that puts a catalog file as a symbolic link, which the read of main does not see, is refused")
    void shouldRefuseCatalogFileAsSymbolicLink(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), files());
        var roles = ROLES + "- id: reviewer\n  name: Reviewer\n";

        var outcome = saveOnMain(remote, List.of(new GitTreeEdit.Put(CatalogSnapshot.ROLES, roles.getBytes(UTF_8),
                GitTreeEdit.Mode.SYMLINK)), false);

        assertRefused(outcome);
    }

    @Test
    @DisplayName("a catalog file on the tip that is a symbolic link serves no entry, so its replacement keeps none")
    void shouldSaveReplacementOfSymbolicLinkOnTip(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), files(), Set.of(CatalogSnapshot.ROLES));
        var roles = """
                entries:
                - id: security-champion
                  name: Security champion
                """;

        var outcome = saveOnMain(remote, List.of(new GitTreeEdit.Put(CatalogSnapshot.ROLES, roles.getBytes(UTF_8))),
                true);

        assertAll(
                () -> assertInstanceOf(SaveResult.Saved.class, outcome.saved(), "the save goes through"),
                () -> assertEquals(Optional.of(roles), fileOnMain(remote.repository(), CatalogSnapshot.ROLES),
                        "main holds the change"));
    }

    @Test
    @DisplayName("a change on a tip whose unchanged team catalog is unreadable is refused and logs that file and its rule once")
    void shouldLogUnreadableCatalogTheDraftLeavesUnchanged(@Remote LocalRemote remote) throws Exception {
        Map<String, String> files = files();
        files.put(CatalogSnapshot.TEAMS, TEAMS + "- id: first\n  name: First\n  parent: catalogs/team/second\n"
                + "- id: second\n  name: Second\n  parent: catalogs/team/first\n");
        commitOnMain(remote.repository(), files);
        var roles = ROLES + "- id: reviewer\n  name: Reviewer\n";

        var outcome = saveOnMain(remote, List.of(new GitTreeEdit.Put(CatalogSnapshot.ROLES, roles.getBytes(UTF_8))),
                false);

        assertAll(
                () -> assertRefused(outcome),
                () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                        "GIT_DIRECTORY-101"),
                () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                        "the file " + CatalogSnapshot.TEAMS + ": entries[2].parent: a cycle of teams"));
    }

    @Test
    @DisplayName("a change on a tip whose unchanged role catalog leaves out an entry is refused and logs that entry once")
    void shouldLogLeftOutEntryTheDraftLeavesUnchanged(@Remote LocalRemote remote) throws Exception {
        Map<String, String> files = files();
        files.put(CatalogSnapshot.ROLES, ROLES + "- id: 42\n  name: Numbered\n");
        commitOnMain(remote.repository(), files);
        var teams = TEAMS + "- id: platform\n  name: Platform\n  parent: catalogs/team/payments\n";

        var outcome = saveOnMain(remote, List.of(new GitTreeEdit.Put(CatalogSnapshot.TEAMS, teams.getBytes(UTF_8))),
                false);

        assertAll(
                () -> assertRefused(outcome),
                () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                        "GIT_DIRECTORY-100"),
                () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                        "the entry " + CatalogSnapshot.ROLES + ": entries[2].id: not a string"),
                () -> LogAsserts.assertNoLogMessagePresent(TestLogLevel.WARN, "GIT_DIRECTORY-101"));
    }

    @Test
    @DisplayName("a change that deletes an entry logs the catalog file and the rule once")
    void shouldLogDeletedEntry(@Remote LocalRemote remote) throws Exception {
        var outcome = save(remote, Map.of(CatalogSnapshot.ROLES, """
                entries:
                - id: security-champion
                  name: Security champion
                """), false);

        assertAll(
                () -> assertRefused(outcome),
                () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN, "GIT_DIRECTORY-101"),
                () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                        "the file " + CatalogSnapshot.ROLES + ": " + CatalogCheck.ENTRY_DELETED));
    }

    @Test
    @DisplayName("a catalog file of exactly the bound of the reading is saved")
    void shouldSaveCatalogFileAtSizeBound(@Remote LocalRemote remote) throws Exception {
        var roles = padded(ROLES, DirectoryYaml.MAX_FILE_BYTES);

        var outcome = save(remote, Map.of(CatalogSnapshot.ROLES, roles), false);

        assertAll(
                () -> assertInstanceOf(SaveResult.Saved.class, outcome.saved(), "the save goes through"),
                () -> assertEquals(Optional.of(roles), fileOnMain(remote.repository(), CatalogSnapshot.ROLES),
                        "main holds the change"));
    }

    @Test
    @DisplayName("a catalog file one byte above the bound of the reading is refused and logged with the bound")
    void shouldRefuseCatalogFileAboveSizeBound(@Remote LocalRemote remote) throws Exception {
        var outcome = save(remote, Map.of(CatalogSnapshot.ROLES, padded(ROLES, DirectoryYaml.MAX_FILE_BYTES + 1)),
                false);

        assertAll(
                () -> assertRefused(outcome),
                () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN, "the file "
                        + CatalogSnapshot.ROLES + ": larger than " + DirectoryYaml.MAX_FILE_BYTES + " bytes"));
    }

    @Test
    @DisplayName("a valid change of an application list file and an application directory is saved")
    void shouldSaveValidApplicationChange(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), applicationFiles());
        var alias = word();
        var systems = SYSTEMS + "- id: ledger\n  name: Ledger\n  owner: payments\n";
        var standard = "id: nist-csf\nname: NIST CSF\nversion: '2.0'\n";

        var outcome = saveOnMain(remote, alias, applicationSection(alias), List.of(
                new GitTreeEdit.Put(SYSTEMS_FILE, systems.getBytes(UTF_8)),
                new GitTreeEdit.Put(STANDARDS + "/nist-csf.yaml", standard.getBytes(UTF_8))), true);

        assertAll(
                () -> assertInstanceOf(SaveResult.Saved.class, outcome.saved(), "the save goes through"),
                () -> assertEquals(Optional.of(systems), fileOnMain(remote.repository(), SYSTEMS_FILE),
                        "main holds the list file"),
                () -> assertEquals(Optional.of(standard), fileOnMain(remote.repository(),
                        STANDARDS + "/nist-csf.yaml"), "main holds the entry file"),
                () -> LogAsserts.assertNoLogMessagePresent(TestLogLevel.WARN, "GIT_DIRECTORY-10"));
    }

    @Test
    @DisplayName("GDR-DIR-15: a change that gives entries valid tags is saved")
    void shouldSaveValidTags(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), TagFixtures.files());
        var alias = word();
        var teams = TagFixtures.TEAMS + "  tags: [catalogs/company/gip]\n";
        var sites = TagFixtures.SITES + "  tags: [catalogs/company/former]\n";

        var outcome = saveOnMain(remote, alias, TagFixtures.section(alias), List.of(
                new GitTreeEdit.Put(CatalogSnapshot.TEAMS, teams.getBytes(UTF_8)),
                new GitTreeEdit.Put(TagFixtures.SITES_FILE, sites.getBytes(UTF_8))), true);

        assertAll(
                () -> assertInstanceOf(SaveResult.Saved.class, outcome.saved(), "the save goes through"),
                () -> assertEquals(Optional.of(teams), fileOnMain(remote.repository(), CatalogSnapshot.TEAMS),
                        "main holds the tagged team"),
                () -> assertEquals(Optional.of(sites), fileOnMain(remote.repository(), TagFixtures.SITES_FILE),
                        "and the application entry with a retired tag, which the check takes"),
                () -> LogAsserts.assertNoLogMessagePresent(TestLogLevel.WARN, "GIT_DIRECTORY-10"));
    }

    @Test
    @DisplayName("GDR-DIR-15: a change that gives an entry a tag naming no entry of its tag catalog is refused, also when another tag catalog gains an entry of that id with it")
    void shouldRefuseUnknownTag(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), TagFixtures.files());
        var alias = word();
        var teams = TagFixtures.TEAMS + "  tags: [catalogs/company/nowhere]\n";
        var skills = TagFixtures.SKILLS + "- id: nowhere\n  name: Nowhere\n";

        var outcome = saveOnMain(remote, alias, TagFixtures.section(alias), List.of(
                new GitTreeEdit.Put(CatalogSnapshot.TEAMS, teams.getBytes(UTF_8)),
                new GitTreeEdit.Put(TagFixtures.SKILLS_FILE, skills.getBytes(UTF_8))), false);

        assertAll(
                () -> assertRefused(outcome),
                () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN, "the file "
                        + CatalogSnapshot.TEAMS + ": entries[3].tags[0]: no entry of its tag catalog"),
                () -> LogAsserts.assertNoLogMessagePresent(TestLogLevel.WARN, "nowhere"));
    }

    @Test
    @DisplayName("GDR-DIR-15: a change that repairs a tag catalog alone is refused when an unchanged catalog carries a tag naming none of its entries, and saved once the tag catalog serves that entry")
    void shouldJudgeTheTagsOfAnUnchangedCatalogAgainstTheRepairedTagCatalog(@Remote LocalRemote remote)
            throws Exception {
        var files = TagFixtures.files();
        files.put(TagFixtures.COMPANIES_FILE, "entries: 5\n");
        files.put(CatalogSnapshot.TEAMS, TagFixtures.TEAMS + "  tags: [catalogs/company/nowhere]\n");
        commitOnMain(remote.repository(), files);
        var alias = word();
        var serving = TagFixtures.COMPANIES + "- id: nowhere\n  name: Nowhere\n";

        var repairedAlone = saveOnMain(remote, alias, TagFixtures.section(alias), List.of(
                new GitTreeEdit.Put(TagFixtures.COMPANIES_FILE, TagFixtures.COMPANIES.getBytes(UTF_8))), true);
        var refusedLog = List.copyOf(TestLoggerFactory.getTestHandler().getRecords()).stream()
                .map(logRecord -> String.valueOf(logRecord.getMessage())).toList();
        var second = word();
        var withTheEntry = saveOnMain(remote, second, TagFixtures.section(second), List.of(
                new GitTreeEdit.Put(TagFixtures.COMPANIES_FILE, serving.getBytes(UTF_8))), true);

        assertAll(
                () -> assertRefused(repairedAlone),
                () -> assertTrue(refusedLog.stream().anyMatch(message -> message.contains("the file "
                                + CatalogSnapshot.TEAMS + ": entries[3].tags[0]: no entry of its tag catalog")),
                        () -> "the unchanged catalog is logged with the position of its tag: " + refusedLog),
                () -> assertTrue(refusedLog.stream().noneMatch(message -> message.contains("nowhere")),
                        "and never the tag"),
                () -> assertInstanceOf(SaveResult.Saved.class, withTheEntry.saved(),
                        "the repair that serves the entry goes through"),
                () -> assertEquals(Optional.of(serving),
                        fileOnMain(remote.repository(), TagFixtures.COMPANIES_FILE), "and main holds it"));
    }

    @Test
    @DisplayName("GDR-DIR-15: a catalog the tip holds back for a tag naming no entry keeps its entries from deletion: a repair that drops one is refused, the repair of the tag alone is saved")
    void shouldRefuseDeletionFromACatalogHeldBackForItsTag(@Remote LocalRemote remote) throws Exception {
        var files = TagFixtures.files();
        files.put(CatalogSnapshot.TEAMS, TagFixtures.TEAMS + "  tags: [catalogs/company/nowhere]\n");
        commitOnMain(remote.repository(), files);
        var alias = word();
        var withoutBilling = TagFixtures.TEAMS.replace("- id: billing\n  name: Billing\n", "");

        var dropping = saveOnMain(remote, alias, TagFixtures.section(alias), List.of(
                new GitTreeEdit.Put(CatalogSnapshot.TEAMS, withoutBilling.getBytes(UTF_8))), true);
        var second = word();
        var repairing = saveOnMain(remote, second, TagFixtures.section(second), List.of(
                new GitTreeEdit.Put(CatalogSnapshot.TEAMS, TagFixtures.TEAMS.getBytes(UTF_8))), true);

        assertAll(
                () -> assertFalse(withoutBilling.contains("billing"), "the control: the change drops the entry"),
                () -> assertRefused(dropping),
                () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                        "the file " + CatalogSnapshot.TEAMS + ": " + CatalogCheck.ENTRY_DELETED),
                () -> assertInstanceOf(SaveResult.Saved.class, repairing.saved(),
                        "the repair that keeps every entry goes through"),
                () -> assertEquals(Optional.of(TagFixtures.TEAMS),
                        fileOnMain(remote.repository(), CatalogSnapshot.TEAMS), "and main holds it"));
    }

    @Test
    @DisplayName("GDR-DIR-15: a change that gives an entry of a tag catalog a field tags, or an entry a tag above the cardinality, is refused")
    void shouldRefuseTagsOfATagCatalogAndAboveTheCardinality(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), TagFixtures.files());
        var alias = word();
        var skills = TagFixtures.SKILLS + "  tags: [catalogs/company/gip]\n";
        var roles = TagFixtures.ROLES + "  tags: [catalogs/company/gip, catalogs/company/acme]\n";

        var outcome = saveOnMain(remote, alias, TagFixtures.section(alias), List.of(
                new GitTreeEdit.Put(TagFixtures.SKILLS_FILE, skills.getBytes(UTF_8)),
                new GitTreeEdit.Put(CatalogSnapshot.ROLES, roles.getBytes(UTF_8))), true);

        assertAll(
                () -> assertRefused(outcome),
                () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN, "the file "
                        + TagFixtures.SKILLS_FILE + ": entries[2].tags: an entry of a tag catalog holds no tags"),
                () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN, "the file "
                        + CatalogSnapshot.ROLES
                        + ": entries[1].tags[1]: a second tag of a catalog of the cardinality one"));
    }

    @Test
    @DisplayName("a change that adds an entry of an application list file against its schema is refused")
    void shouldRefuseListEntryAgainstSchema(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), applicationFiles());
        var alias = word();
        var systems = SYSTEMS + "- id: ledger\n  name: Ledger\n";

        var outcome = saveOnMain(remote, alias, applicationSection(alias),
                List.of(new GitTreeEdit.Put(SYSTEMS_FILE, systems.getBytes(UTF_8))), false);

        assertAll(
                () -> assertRefused(outcome),
                () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                        "the file " + SYSTEMS_FILE + ": entries[1]: does not match the schema of the catalog"));
    }

    @Test
    @DisplayName("a change that adds an entry file of an application directory against its schema is refused")
    void shouldRefuseDirectoryEntryAgainstSchema(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), applicationFiles());
        var alias = word();
        var path = STANDARDS + "/nist-csf.yaml";

        var outcome = saveOnMain(remote, alias, applicationSection(alias),
                List.of(new GitTreeEdit.Put(path, "id: nist-csf\nname: NIST CSF\n".getBytes(UTF_8))), false);

        assertAll(
                () -> assertRefused(outcome),
                () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                        "the file " + path + ": the root: does not match the schema of the catalog"));
    }

    @Test
    @DisplayName("a change of the reserved file of an application directory alone that breaks a rule is refused, one that keeps the rules is saved")
    void shouldCheckChangedMetaFileOfDirectory(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), applicationFiles());
        var alias = word();
        var path = STANDARDS + "/" + CatalogSnapshot.META_FILE;

        var refused = saveOnMain(remote, alias, applicationSection(alias),
                List.of(new GitTreeEdit.Put(path, "order: [nope]\n".getBytes(UTF_8))), true);
        var other = word();
        var saved = saveOnMain(remote, other, applicationSection(other),
                List.of(new GitTreeEdit.Put(path, "name: Standards\norder: [iso-27001]\n".getBytes(UTF_8))), true);

        assertAll(
                () -> assertRefused(refused),
                () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                        "the file " + path + ": the root.order[0]: no entry of the catalog"),
                () -> assertEquals(StoreOutcome.OK, saved.saved().outcome(), "a file that keeps the rules is saved"),
                () -> assertNotEquals(saved.before(), saved.after(), "and pushed"));
    }

    @Test
    @DisplayName("a change that deletes the entry file of an application directory is refused and logged")
    void shouldRefuseDeletedDirectoryEntry(@Remote LocalRemote remote) throws Exception {
        var files = applicationFiles();
        // a second entry, so that the directory still holds a file after the deletion
        files.put(STANDARDS + "/nist-csf.yaml", "id: nist-csf\nname: NIST CSF\nversion: '2.0'\n");
        commitOnMain(remote.repository(), files);
        var alias = word();

        var outcome = saveOnMain(remote, alias, applicationSection(alias),
                List.of(new GitTreeEdit.Delete(STANDARDS + "/iso-27001.yaml")), false);

        assertAll(
                () -> assertRefused(outcome),
                () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN, "GIT_DIRECTORY-101"),
                () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                        "the file " + STANDARDS + ": " + CatalogCheck.ENTRY_DELETED));
    }

    @Test
    @DisplayName("a change that deletes the list file or the last file of the directory of an application catalog leaves it without its file and is refused and logged")
    void shouldRefuseDeletedCatalogFiles(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), applicationFiles());
        var alias = word();
        var other = word();

        var withoutDirectory = saveOnMain(remote, alias, applicationSection(alias),
                List.of(new GitTreeEdit.Delete(STANDARDS + "/iso-27001.yaml")), false);
        var withoutListFile = saveOnMain(remote, other, applicationSection(other),
                List.of(new GitTreeEdit.Delete(SYSTEMS_FILE)), false);

        assertAll(
                () -> assertRefused(withoutDirectory),
                () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                        "the file " + STANDARDS + ": missing directory"),
                () -> assertRefused(withoutListFile),
                () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                        "the file " + SYSTEMS_FILE + ": missing file"));
    }

    @Test
    @DisplayName("on a tip that lacks the list file of an application catalog, a change that leaves it missing is refused and one that adds the file is saved")
    void shouldSaveOnlyTheChangeThatAddsTheMissingCatalogFile(@Remote LocalRemote remote) throws Exception {
        Map<String, String> files = applicationFiles();
        files.remove(SYSTEMS_FILE);
        commitOnMain(remote.repository(), files);
        var alias = word();
        var other = word();
        var roles = ROLES + "- id: reviewer\n  name: Reviewer\n";

        var leavingItMissing = saveOnMain(remote, alias, applicationSection(alias),
                List.of(new GitTreeEdit.Put(CatalogSnapshot.ROLES, roles.getBytes(UTF_8))), false);
        var addingIt = saveOnMain(remote, other, applicationSection(other),
                List.of(new GitTreeEdit.Put(SYSTEMS_FILE, SYSTEMS.getBytes(UTF_8))), false);

        assertAll(
                () -> assertRefused(leavingItMissing),
                () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                        "the file " + SYSTEMS_FILE + ": missing file"),
                () -> assertInstanceOf(SaveResult.Saved.class, addingIt.saved(),
                        "the save that adds the file goes through"),
                () -> assertEquals(Optional.of(SYSTEMS), fileOnMain(remote.repository(), SYSTEMS_FILE),
                        "main holds the file"));
    }

    @Test
    @DisplayName("a change of the schema that the unchanged entries of the catalog violate is refused")
    void shouldRefuseSchemaTheEntriesViolate(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), applicationFiles());
        var alias = word();
        var schema = SYSTEM_SCHEMA.replace("\"required\": [\"id\", \"name\", \"owner\"]",
                "\"required\": [\"id\", \"name\", \"owner\", \"contact\"]");

        var outcome = saveOnMain(remote, alias, applicationSection(alias),
                List.of(new GitTreeEdit.Put(SYSTEM_SCHEMA_FILE, schema.getBytes(UTF_8))), false);

        assertAll(
                () -> assertTrue(schema.contains("contact"), "the schema requires a further field"),
                () -> assertRefused(outcome),
                () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                        "the file " + SYSTEMS_FILE + ": entries[0]: does not match the schema of the catalog"));
    }

    @Test
    @DisplayName("a change that removes the schema file of an application catalog is refused")
    void shouldRefuseMissingSchema(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), applicationFiles());
        var alias = word();

        var outcome = saveOnMain(remote, alias, applicationSection(alias),
                List.of(new GitTreeEdit.Delete(STANDARD_SCHEMA_FILE)), false);

        assertAll(
                () -> assertRefused(outcome),
                () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                        "the file " + STANDARD_SCHEMA_FILE + ": missing schema file"));
    }

    @Test
    @DisplayName("a change that gives a team itself as its parent is refused and logs the rule")
    void shouldRefuseSelfParent(@Remote LocalRemote remote) throws Exception {
        var outcome = save(remote, Map.of(CatalogSnapshot.TEAMS,
                TEAMS + "- id: platform\n  name: Platform\n  parent: catalogs/team/platform\n"), false);

        assertAll(
                () -> assertRefused(outcome),
                () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                        "entries[2].parent: the team itself"));
    }

    @Test
    @DisplayName("a change that deletes a parent team, so the chain of parents of its child runs through no team, is refused")
    void shouldRefuseChainThroughDeletedParent(@Remote LocalRemote remote) throws Exception {
        var outcome = save(remote, Map.of(CatalogSnapshot.TEAMS, """
                entries:
                - id: payments-api
                  name: Payments API
                  parent: catalogs/team/payments
                """), false);

        assertAll(
                () -> assertRefused(outcome),
                () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                        "entries[0].parent: no team of the catalog"));
    }

    @Test
    @DisplayName("a change that repairs a team catalog the tip holds unreadable, a cycle broken and every entry kept, is saved")
    void shouldSaveRepairOfUnreadableCatalog(@Remote LocalRemote remote) throws Exception {
        Map<String, String> files = files();
        files.put(CatalogSnapshot.TEAMS, TEAMS + "- id: first\n  name: First\n  parent: catalogs/team/second\n"
                + "- id: second\n  name: Second\n  parent: catalogs/team/first\n");
        commitOnMain(remote.repository(), files);
        var teams = TEAMS + "- id: first\n  name: First\n  parent: catalogs/team/second\n"
                + "- id: second\n  name: Second\n  parent: catalogs/team/payments\n";

        var outcome = saveOnMain(remote, List.of(new GitTreeEdit.Put(CatalogSnapshot.TEAMS, teams.getBytes(UTF_8))),
                false);

        assertAll(
                () -> assertInstanceOf(SaveResult.Saved.class, outcome.saved(), "the repair goes through"),
                () -> assertEquals(Optional.of(teams), fileOnMain(remote.repository(), CatalogSnapshot.TEAMS),
                        "main holds the repaired catalog"));
    }

    @Test
    @DisplayName("GDR-DIR-16: a change that deletes a communication type is refused, a type in use being retired, never deleted")
    void shouldRefuseDeletedCommunicationType(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), communicationFiles());
        var types = """
                entries:
                - id: email
                  name: E-mail
                  pattern: '[^@\\s]+@[^@\\s]+'
                - id: phone
                  name: Phone
                  pattern: '\\+?[0-9 ]+'
                """;

        var outcome = saveOnMain(remote, List.of(new GitTreeEdit.Put(CatalogSnapshot.COMMUNICATION_TYPES,
                types.getBytes(UTF_8))), false);

        assertAll(
                () -> assertRefused(outcome),
                () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                        "the file " + CatalogSnapshot.COMMUNICATION_TYPES + ": " + CatalogCheck.ENTRY_DELETED));
    }

    @Test
    @DisplayName("GDR-DIR-16: a change that adds a communication type without a pattern is refused")
    void shouldRefuseCommunicationTypeWithoutPattern(@Remote LocalRemote remote) throws Exception {
        var outcome = saveCommunicationTypes(remote, "- id: chat\n  name: Chat\n");

        assertAll(
                () -> assertRefused(outcome),
                () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN, "entries[3].pattern: missing key"));
    }

    @Test
    @DisplayName("GDR-DIR-16: a change that adds a communication type whose pattern does not compile is refused, naming no pattern")
    void shouldRefuseCommunicationTypeWithPatternThatDoesNotCompile(@Remote LocalRemote remote) throws Exception {
        String unclosed = "(" + word();

        var outcome = saveCommunicationTypes(remote, "- id: chat\n  name: Chat\n  pattern: '" + unclosed + "'\n");

        assertAll(
                () -> assertRefused(outcome),
                () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                        "entries[3].pattern: not a Java regular expression that compiles"),
                () -> LogAsserts.assertNoLogMessagePresent(TestLogLevel.WARN, unclosed));
    }

    @Test
    @DisplayName("GDR-DIR-16: a change that adds a communication type with an unknown key is refused")
    void shouldRefuseCommunicationTypeWithUnknownKey(@Remote LocalRemote remote) throws Exception {
        var outcome = saveCommunicationTypes(remote, "- id: chat\n  name: Chat\n  pattern: '.+'\n  channel: x\n");

        assertAll(
                () -> assertRefused(outcome),
                () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN, "entries[3]: unknown key"));
    }

    @Test
    @DisplayName("GDR-DIR-16: a change that retires a communication type and adds one is saved")
    void shouldSaveRetiredAndAddedCommunicationType(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), communicationFiles());
        var types = DirectoryFixtures.COMMUNICATION_TYPES.replace("  pattern: '\\+?[0-9 ]+'\n- id: fax",
                "  pattern: '\\+?[0-9 ]+'\n  retired: true\n- id: fax") + "- id: chat\n  name: Chat\n  pattern: '.+'\n";

        var outcome = saveOnMain(remote, List.of(new GitTreeEdit.Put(CatalogSnapshot.COMMUNICATION_TYPES,
                types.getBytes(UTF_8))), true);

        assertAll(
                () -> assertTrue(types.contains("retired: true\n- id: fax"), "the phone is retired"),
                () -> assertInstanceOf(SaveResult.Saved.class, outcome.saved(), "the save goes through"),
                () -> assertEquals(Optional.of(types),
                        fileOnMain(remote.repository(), CatalogSnapshot.COMMUNICATION_TYPES), "main holds the change"),
                () -> LogAsserts.assertNoLogMessagePresent(TestLogLevel.WARN, "GIT_DIRECTORY-10"));
    }

    /** The files on {@code main} with the communication types of {@link DirectoryFixtures#COMMUNICATION_TYPES}. */
    private static Map<String, String> communicationFiles() {
        Map<String, String> files = files();
        files.put(CatalogSnapshot.COMMUNICATION_TYPES, DirectoryFixtures.COMMUNICATION_TYPES);
        return files;
    }

    /** Saves the communication types of the tip with one item appended, through the check of unattached catalogs. */
    private Outcome saveCommunicationTypes(LocalRemote remote, String item) throws IOException {
        commitOnMain(remote.repository(), communicationFiles());
        return saveOnMain(remote, List.of(new GitTreeEdit.Put(CatalogSnapshot.COMMUNICATION_TYPES,
                (DirectoryFixtures.COMMUNICATION_TYPES + item).getBytes(UTF_8))), false);
    }

    /** A YAML text padded with a comment to exactly the given number of bytes; the text is ASCII. */
    private static String padded(String yaml, int bytes) {
        String text = yaml + "#" + "x".repeat(bytes - yaml.length() - 2) + "\n";
        assertEquals(bytes, text.getBytes(UTF_8).length, "the padded length");
        return text;
    }

    /** The files on {@code main} with the two application catalogs, a list file and a directory, and their schemas. */
    private static Map<String, String> applicationFiles() {
        Map<String, String> files = files();
        files.put(SYSTEM_SCHEMA_FILE, SYSTEM_SCHEMA);
        files.put(SYSTEMS_FILE, SYSTEMS);
        files.put(STANDARD_SCHEMA_FILE, STANDARD_SCHEMA);
        files.put(STANDARDS + "/iso-27001.yaml", "id: iso-27001\nname: ISO 27001\nversion: '2022'\n");
        return files;
    }

    /** The section {@code directory} with the application catalogs {@code system}, a list file, and {@code standard}. */
    private static Map<String, Object> applicationSection(String alias) {
        Map<String, Object> section = directory(alias);
        section.put("catalogs", List.of(
                Map.of("name", "system", "file", SYSTEMS_FILE, "schema", SYSTEM_SCHEMA_FILE),
                Map.of("name", "standard", "directory", STANDARDS, "schema", STANDARD_SCHEMA_FILE)));
        return section;
    }

    /**
     * A person directory over the operator's own source, with the id {@value #DIRECTORY_ID}, that answers every pair
     * with one pseudonym: an EasyMock mock in replay state whose scripted answers are the id and that pseudonym.
     */
    private static PersonDirectory onePseudonym(String pseudonym) {
        PersonDirectory directory = EasyMock.mock(PersonDirectory.class);
        EasyMock.expect(directory.id()).andStubReturn(DIRECTORY_ID);
        EasyMock.expect(directory.pseudonym(EasyMock.anyString(), EasyMock.anyString()))
                .andStubReturn(StoreResult.ok(pseudonym));
        EasyMock.replay(directory);
        return directory;
    }
}
