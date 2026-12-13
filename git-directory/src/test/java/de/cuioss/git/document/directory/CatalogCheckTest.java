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
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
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
import de.cuioss.git.document.store.PersonDirectory;
import de.cuioss.git.document.store.PersonEntry;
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
            - id: security-champion
              name: Security champion
            - id: auditor
              name: Auditor
            """;

    private static final String TEAMS = """
            - id: payments
              name: Payments
            - id: payments-api
              name: Payments API
              parent: team:payments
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
            PersonDirectory persons) throws IOException {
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
        var pseudonym = word();
        var persons = onePseudonym(pseudonym);
        Map<String, Object> tree = tree(directory(alias), DIRECTORY_ID);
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

            return new Outcome(saved, before, remoteMain(remote), value(writer.drafts(pseudonym)), key.id());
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
                - id: security-champion
                  name: Security champion
                """), false);

        assertRefused(outcome);
    }

    @Test
    @DisplayName("a change that gives a team an unknown parent is refused")
    void shouldRefuseUnknownTeamParent(@Remote LocalRemote remote) throws Exception {
        var outcome = save(remote, Map.of(CatalogSnapshot.TEAMS,
                TEAMS + "- id: platform\n  name: Platform\n  parent: team:unknown\n"), false);

        assertAll(
                () -> assertRefused(outcome),
                () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                        "[2].parent: no team of the catalog"));
    }

    @Test
    @DisplayName("a change that makes two teams each other's parent is refused")
    void shouldRefuseTwoTeamCycle(@Remote LocalRemote remote) throws Exception {
        var outcome = save(remote, Map.of(CatalogSnapshot.TEAMS, TEAMS
                + "- id: first\n  name: First\n  parent: team:second\n"
                + "- id: second\n  name: Second\n  parent: team:first\n"), false);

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
        var teams = TEAMS + "- id: platform\n  name: Platform\n  parent: team:payments\n";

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

    /**
     * A person directory over the operator's own source, with the id {@value #DIRECTORY_ID}, that answers every pair
     * with one pseudonym: an EasyMock mock in replay state whose scripted answers are that pseudonym, a former member
     * without memberships for any pseudonym, and no holders of any role.
     */
    private static PersonDirectory onePseudonym(String pseudonym) {
        PersonDirectory directory = EasyMock.mock(PersonDirectory.class);
        EasyMock.expect(directory.id()).andStubReturn(DIRECTORY_ID);
        EasyMock.expect(directory.pseudonym(EasyMock.anyString(), EasyMock.anyString()))
                .andStubReturn(StoreResult.ok(pseudonym));
        EasyMock.expect(directory.entry(EasyMock.anyString())).andStubAnswer(
                () -> StoreResult.ok(new PersonEntry.FormerMember((String) EasyMock.getCurrentArgument(0), Set.of())));
        EasyMock.expect(directory.holders(EasyMock.anyString(), EasyMock.anyString()))
                .andStubReturn(StoreResult.ok(List.of()));
        EasyMock.replay(directory);
        return directory;
    }
}
