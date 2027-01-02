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
package de.cuioss.git.document.forms;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.core.JGitRepositoryOperations;
import de.cuioss.git.document.core.RemotePolicy;
import de.cuioss.git.document.core.RepositoryOperations;
import de.cuioss.git.document.store.AliasDocuments;
import de.cuioss.git.document.store.Attestation;
import de.cuioss.git.document.store.Caller;
import de.cuioss.git.document.store.DocumentCollection;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.RepositoryRegistry;
import de.cuioss.git.document.store.SaveReceipt;
import de.cuioss.git.document.store.SigningKeySource;
import de.cuioss.git.document.store.StoreConfiguration;
import de.cuioss.git.document.store.StoreIndex;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreProviders;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.store.StoreRepository;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.StoreWriter;
import de.cuioss.git.document.store.TechnicalUser;
import de.cuioss.git.document.store.Trailer;
import de.cuioss.git.document.store.Ulid;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import org.eclipse.jgit.dircache.DirCache;
import org.eclipse.jgit.dircache.DirCacheBuilder;
import org.eclipse.jgit.dircache.DirCacheEntry;
import org.eclipse.jgit.lib.CommitBuilder;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.RefUpdate;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.storage.file.FileRepositoryBuilder;
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider;
import org.eclipse.jgit.treewalk.TreeWalk;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The transitions of a workflow over the mechanisms of the store against a {@code git-testing} local remote
 * (GDR-FORMS-2, GDR-FORMS-4, GDR-FORMS-5): every transition of the default workflow on its mechanism with the field
 * {@code state} it writes, the refusal of a transition the current state does not allow, {@code required} on leaving
 * the initial state and on every finalize, an invalid document, the output regenerated in the save commit also on a
 * moved remote tip and absent for a numbered kind without a template, a finalize that fails after its save, which leaves
 * the saved state and is resumed by performing the transition again, the bounds of a draft (a blob over 16 MiB, a part
 * nested at the limit) and the output replaced by every save. The fixtures pass a verifier that verifies every
 * transition; the identity verification itself (GDR-FORMS-7) is in {@link IdentityVerificationTest}. The failures of
 * the first finalize that need a scripted transport are in {@link DocumentTransitionsFinalizeRetryTest}.
 * <p>
 * The schema, the template, the workflows and the attestation are literals, being the contract; ULIDs and the values
 * of the data are generated or fixed per test.
 */
@EnableGeneratorController
@EnableTestLogger(rootLevel = TestLogLevel.DEBUG)
@DisplayName("DocumentTransitions (GDR-FORMS-4, GDR-FORMS-5)")
class DocumentTransitionsTest {

    /** The instant of every commit. */
    static final Instant NOW = Instant.parse("2026-11-23T12:00:00Z");

    /** The collection of the test kinds. */
    static final String COLLECTION = "items";

    /**
     * The attestation of every call: one trailer the libraries carry and never interpret, naming no authentication
     * method, since none is part of their contract (ADR-0009).
     */
    static final Attestation ATTESTATION = value(Attestation.of(new Trailer("Request-Id", "r-1")));

    /** The attestation trailer as it ends a commit message. */
    static final String ATTESTATION_LINE = "Request-Id: r-1";

    /** The verifier of the fixtures: it verifies every transition that requires verification. */
    static final IdentityVerifier VERIFY_EVERY = request -> VerificationResult.VERIFIED;

    static final String SCHEMA = """
            {"$schema": "https://json-schema.org/draft/2020-12/schema", "type": "object",
             "properties": {"title": {"type": "string", "maxLength": 40}, "owner": {"type": "string"},
                            "state": {"type": "string"}},
             "required": ["title", "owner"]}
            """;

    static final String TEMPLATE = """
            = {{title}}
            Owner: {{owner}}
            State: {{gdr.state}}

            {{>summary}}
            """;

    @TempDir
    Path temp;

    static FormSchema schema() {
        return Objects.requireNonNull(FormSchema.parse("schemas/item.schema.json",
                SCHEMA.getBytes(StandardCharsets.UTF_8)).value());
    }

    static DocumentTemplate template() {
        return Objects.requireNonNull(DocumentTemplate.parse("templates/item.adoc.tpl",
                TEMPLATE.getBytes(StandardCharsets.UTF_8)).value());
    }

    static Kind perDocument() {
        return new Kind("item", "register", COLLECTION, "schemas/item.schema.json", "templates/item.adoc.tpl",
                "workflows/approval.yaml", null);
    }

    static Kind numbered() {
        return new Kind("entry", "register", COLLECTION, "schemas/item.schema.json", null, "workflows/approval.yaml",
                new Numbering("R-", 3));
    }

    static <V> V value(StoreResult<V> result) {
        assertTrue(result.isOk(), () -> "accepted: " + result.detail());
        return Objects.requireNonNull(result.value());
    }

    /** The definition of a kind through {@link DocumentDefinition#of}, asserted to be created. */
    static DocumentDefinition defined(Kind kind, FormSchema schema, TestWorkflow workflow,
            @Nullable DocumentTemplate template) {
        var defined = workflow.definition(kind, schema, template);
        assertTrue(defined.isOk(), () -> "the definition is created: " + defined.detail());
        return Objects.requireNonNull(defined.value());
    }

    static DocumentKey document() {
        return new DocumentKey(value(DocumentCollection.of(COLLECTION, DocumentCollection.Kind.PER_DOCUMENT)),
                Ulid.next());
    }

    static String directory(DocumentKey key) {
        return COLLECTION + "/" + key.id() + "/";
    }

    /** The files of {@link #stored(String, String, String, String)} and further files of the document. */
    static Map<String, byte[]> storedWith(String documentPath, @Nullable String title, @Nullable String owner,
            @Nullable String state, Map<String, byte[]> further) {
        Map<String, byte[]> files = stored(documentPath, title, owner, state);
        files.putAll(further);
        return files;
    }

    /**
     * The content of {@code document.yaml} with the given fields, {@code null} values left out; it names no state,
     * which lies in the status.
     */
    static byte[] data(@Nullable String title, @Nullable String owner) {
        Map<String, @Nullable Object> data = new LinkedHashMap<>();
        if (title != null) {
            data.put("title", title);
        }
        if (owner != null) {
            data.put("owner", owner);
        }
        return new YamlDocumentCodec(schema()).encode(data);
    }

    /**
     * The files of a document that stands in a state: its file with the fields given and its status
     * ({@link TestWorkflow#stored}); without a state the file alone, a document in the initial state.
     */
    static Map<String, byte[]> stored(String documentPath, @Nullable String title, @Nullable String owner,
            @Nullable String state) {
        return TestWorkflow.stored(documentPath, data(title, owner), state);
    }

    static byte[] bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    /** Writes a commit holding exactly the files onto a reference, forcing it. */
    static ObjectId commit(Repository repository, String ref, Map<String, byte[]> files, ObjectId... parents) {
        return commit(repository, ref, new PersonIdent("fixture", ""), files, parents);
    }

    /** Writes a commit of an author and committer holding exactly the files onto a reference, forcing it. */
    static ObjectId commit(Repository repository, String ref, PersonIdent ident, Map<String, byte[]> files,
            ObjectId... parents) {
        return commit(repository, ref, new Signed(ident, "fixture"), files, parents);
    }

    /**
     * Writes a commit holding exactly the files onto a reference as the save of a transition writes it: with the
     * trailers {@code Actor} and {@code Transition}, by which a retry of a finalize recognises the commit it resumes.
     */
    static ObjectId savedThrough(Repository repository, String ref, String transition, Map<String, byte[]> files,
            ObjectId... parents) {
        return savedBy(repository, ref, new Performed("p-fixture", transition), files, parents);
    }

    /** Who performed which transition, as the trailers of a save commit name them. */
    record Performed(String actor, String transition) {
    }

    /** Writes a commit as {@link #savedThrough} does, with the trailer {@code Actor} of a given pseudonym. */
    static ObjectId savedBy(Repository repository, String ref, Performed performed, Map<String, byte[]> files,
            ObjectId... parents) {
        return commit(repository, ref, new Signed(new PersonIdent("fixture", ""), "fixture\n\nActor: "
                + performed.actor() + "\nTransition: " + performed.transition() + "\n"), files, parents);
    }

    /**
     * Writes a version as a finalize leaves it, by hand: a commit on {@code main} with the subject of the version and
     * the given trailers, holding exactly the files, and the version tag on it.
     *
     * @param trailers the trailer lines, each ending in a line feed; empty for none
     */
    static ObjectId versionOnMain(Repository repository, DocumentKey key, int number, String trailers,
            Map<String, byte[]> files) {
        String message = "Finalize " + key.collection().name() + "/" + key.id() + " v" + number + "\n"
                + (trailers.isEmpty() ? "" : "\n" + trailers);
        ObjectId main = tip(repository, StoreReferences.MAIN);
        ObjectId[] parents = main == null ? new ObjectId[0] : new ObjectId[]{main};
        ObjectId version = commit(repository, StoreReferences.MAIN,
                new Signed(new PersonIdent("fixture", ""), message), files, parents);
        try {
            RefUpdate tag = repository.updateRef(StoreReferences.version(key, number));
            tag.setNewObjectId(version);
            tag.setForceUpdate(true);
            tag.update();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return version;
    }

    /** Who writes a fixture commit, and its message. */
    record Signed(PersonIdent ident, String message) {
    }

    /**
     * Writes a commit holding exactly the files onto a reference, forcing it, the listed paths as executable files:
     * a commit only a writer outside {@link DocumentTransitions} makes.
     */
    static ObjectId commitWithExecutables(Repository repository, String ref, Map<String, byte[]> files,
            Set<String> executable, ObjectId... parents) {
        return commit(repository, ref, new Signed(new PersonIdent("fixture", ""), "fixture"), files, executable,
                parents);
    }

    private static ObjectId commit(Repository repository, String ref, Signed signed, Map<String, byte[]> files,
            ObjectId... parents) {
        return commit(repository, ref, signed, files, Set.of(), parents);
    }

    private static ObjectId commit(Repository repository, String ref, Signed signed, Map<String, byte[]> files,
            Set<String> executable, ObjectId... parents) {
        PersonIdent ident = signed.ident();
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            DirCache index = DirCache.newInCore();
            DirCacheBuilder builder = index.builder();
            for (Map.Entry<String, byte[]> file : new TreeMap<>(files).entrySet()) {
                var entry = new DirCacheEntry(file.getKey());
                entry.setFileMode(executable.contains(file.getKey()) ? FileMode.EXECUTABLE_FILE
                        : FileMode.REGULAR_FILE);
                entry.setObjectId(inserter.insert(Constants.OBJ_BLOB, file.getValue()));
                builder.add(entry);
            }
            builder.finish();
            var commit = new CommitBuilder();
            commit.setTreeId(index.writeTree(inserter));
            commit.setParentIds(parents);
            commit.setAuthor(ident);
            commit.setCommitter(ident);
            commit.setMessage(signed.message());
            ObjectId id = inserter.insert(commit);
            inserter.flush();
            RefUpdate update = repository.updateRef(ref);
            update.setNewObjectId(id);
            update.setForceUpdate(true);
            update.update();
            return id;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Moves a reference to a commit the repository holds, forcing it. */
    static void move(Repository repository, String ref, ObjectId commit) {
        try {
            RefUpdate update = repository.updateRef(ref);
            update.setNewObjectId(commit);
            update.setForceUpdate(true);
            update.update();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static @Nullable ObjectId tip(Repository repository, String ref) {
        try {
            Ref found = repository.exactRef(ref);
            return found == null ? null : found.getObjectId();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The files of the tip of a reference, path to UTF-8 content; empty when the reference is absent. */
    static Map<String, String> files(Repository repository, String ref) {
        Map<String, String> files = new TreeMap<>();
        @Nullable ObjectId id = tip(repository, ref);
        if (id == null) {
            return files;
        }
        try (RevWalk walk = new RevWalk(repository); TreeWalk tree = new TreeWalk(repository)) {
            tree.addTree(walk.parseCommit(id).getTree());
            tree.setRecursive(true);
            while (tree.next()) {
                files.put(tree.getPathString(),
                        new String(repository.open(tree.getObjectId(0)).getBytes(), StandardCharsets.UTF_8));
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return files;
    }

    /**
     * The state the status of a document names on a reference, or {@code null} without a status.
     *
     * @param path the path of the file of the document or entry
     */
    static @Nullable Object state(Repository repository, String ref, String path) {
        String content = files(repository, ref).get(TestWorkflow.statusPath(path));
        if (content == null) {
            return null;
        }
        var status = DocumentStatus.decode(bytes(content), TestWorkflow.statusPath(path));
        assertTrue(status.isOk(), () -> "the status is read: " + status.detail());
        return Objects.requireNonNull(status.value()).state();
    }

    /**
     * A writer over a local remote, the transitions of one kind over it, its clone, and the index of the kind's
     * collection through which the link targets resolve.
     */
    record Fixture(StoreWriter writer, Repository bareClone, DocumentTransitions transitions, StoreIndex<Boolean> index)
            implements AutoCloseable {

        DocumentTransitions.Result perform(Caller caller, Attestation attestation, DocumentKey key, String transition,
                List<GitTreeEdit> edits) {
            return transitions.perform(caller, attestation, key, transition, DocumentTransitions.Change.of(edits,
                    "Transition " + transition));
        }

        @Override
        public void close() {
            index.close();
            bareClone.close();
            writer.close();
        }
    }

    /** The one catalog entry the fixtures resolve: {@code catalogs/team/payments}. */
    static final CatalogResolver CATALOG = (catalog, id) -> StoreResult.ok("team".equals(catalog)
            && "payments".equals(id));

    /**
     * The link targets of the fixtures (GDR-FORMS-8): the kind of the definition as the one kind of the configuration,
     * the index of its repository {@code register}, and {@link #CATALOG}.
     */
    static LinkTargets links(Path temp, LocalRemote remote, Kind kind, StoreIndex<Boolean> index) {
        return links(temp, remote, kind, index, CATALOG);
    }

    /**
     * The link targets of the fixtures over a given catalog resolver: the kind as the one kind of the configuration and
     * the index of its repository {@code register}.
     */
    static LinkTargets links(Path temp, LocalRemote remote, Kind kind, StoreIndex<Boolean> index,
            CatalogResolver catalogs) {
        try {
            Path directory = Files.createDirectories(temp.resolve("configuration"));
            @Nullable Numbering numbered = kind.numbering();
            String numbering = numbered == null ? ""
                    : "    numbering: { prefix: \"" + numbered.prefix() + "\", digits: " + numbered.digits() + " }\n";
            String template = kind.template() == null ? "" : "    template: " + kind.template() + "\n";
            Files.writeString(directory.resolve(KindConfiguration.FILE), "kinds:\n"
                    + "  - id: " + kind.id() + "\n"
                    + "    repository: " + kind.repository() + "\n"
                    + "    collection: " + kind.collection() + "\n"
                    + "    schema: " + kind.schema() + "\n"
                    + template
                    + "    workflow: " + kind.workflow() + "\n"
                    + numbering);
            var entry = new StoreRepository(kind.repository(), remote.uri().toString(), "internal", null);
            var registry = value(RepositoryRegistry.of(List.of(entry), RemotePolicy.localOnly()));
            var kinds = Objects.requireNonNull(KindConfiguration.fromDirectory(directory, registry).value());
            var documents = value(AliasDocuments.of(registry, kind.repository(), Map.of(entry, index)));
            return new LinkTargets(kinds, Map.of(kind.repository(), documents), catalogs);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The collection of a kind, as the store names it. */
    static DocumentCollection collection(Kind kind) {
        return value(DocumentCollection.of(kind.collection(),
                kind.isNumbered() ? DocumentCollection.Kind.NUMBERED : DocumentCollection.Kind.PER_DOCUMENT));
    }

    static Fixture open(Path temp, LocalRemote remote, DocumentDefinition definition,
            SigningKeySource signing) {
        return open(temp, remote, definition, signing, VERIFY_EVERY);
    }

    static Fixture open(Path temp, LocalRemote remote, DocumentDefinition definition,
            SigningKeySource signing, @Nullable IdentityVerifier verifier) {
        return open(temp, remote, definition, signing, verifier,
                new JGitRepositoryOperations(RemotePolicy.localOnly()));
    }

    /** Opens the fixture over the given repository operations, a test double of the transport included. */
    static Fixture open(Path temp, LocalRemote remote, DocumentDefinition definition,
            SigningKeySource signing, @Nullable IdentityVerifier verifier, RepositoryOperations operations) {
        return open(temp, remote, definition, new Wiring(signing, verifier, null, operations), null);
    }

    /** Opens the fixture of a workflow that declares rights, over the access check of the test (GDR-FORMS-5). */
    static Fixture openChecked(Path temp, LocalRemote remote, DocumentDefinition definition,
            SigningKeySource signing, @Nullable IdentityVerifier verifier, @Nullable AccessCheck access) {
        return open(temp, remote, definition, new Wiring(signing, verifier, access,
                new JGitRepositoryOperations(RemotePolicy.localOnly())), null);
    }

    /** Opens the fixture of a store whose {@code store.binaries.max-size} is the given one, the default for none. */
    static Fixture open(Path temp, LocalRemote remote, DocumentDefinition definition,
            @Nullable Long binariesMaxSize) {
        return open(temp, remote, definition, new Wiring(new TestSigning(Integer.MAX_VALUE), VERIFY_EVERY, null,
                new JGitRepositoryOperations(RemotePolicy.localOnly())), binariesMaxSize);
    }

    /** The services a fixture is opened over. */
    private record Wiring(SigningKeySource signing, @Nullable IdentityVerifier verifier, @Nullable AccessCheck access,
    RepositoryOperations operations) {
    }

    private static Fixture open(Path temp, LocalRemote remote, DocumentDefinition definition,
            Wiring wiring, @Nullable Long binariesMaxSize) {
        SigningKeySource signing = wiring.signing();
        @Nullable IdentityVerifier verifier = wiring.verifier();
        RepositoryOperations operations = wiring.operations();
        Map<String, Object> tree = new LinkedHashMap<>();
        if (binariesMaxSize != null) {
            tree.put("store", Map.of("binaries", Map.of("max-size", binariesMaxSize)));
        }
        tree.put("save", Map.of("max-attempts", 3));
        tree.put("drafts", Map.of("expiry", "P30D"));
        tree.put("fetch", Map.of("interval", "PT10M"));
        tree.put("signing", Map.of("key", "test-key"));
        var configuration = value(StoreConfiguration.from(tree, RemotePolicy.localOnly()));
        var gitDir = temp.resolve("clone.git");
        var writer = value(StoreWriter.open(new StoreRepository("register", remote.uri().toString(), "internal", null),
                gitDir, new TechnicalUser("store", null, new UsernamePasswordCredentialsProvider("store", "secret")),
                configuration, List.of(), new StoreProviders(signing, TestPersons.DIRECTORY, null), operations,
                Clock.fixed(NOW, ZoneOffset.UTC)));
        try {
            Repository clone = new FileRepositoryBuilder().setGitDir(gitDir.toFile()).setMustExist(true).build();
            StoreIndex<Boolean> index = value(StoreIndex.open(writer,
                    Map.of(collection(definition.kind()), document -> Boolean.TRUE)));
            LinkTargets links = links(temp, remote, definition.kind(), index);
            return new Fixture(writer, clone, new DocumentTransitions(writer, clone, definition, links,
                            TestPersons.DIRECTORY, verifier, wiring.access()),
                    index);
        } catch (IOException e) {
            writer.close();
            throw new UncheckedIOException(e);
        }
    }

    static DocumentDefinition perDocumentDefinition(TestWorkflow workflow) {
        return defined(perDocument(), schema(), workflow, template());
    }

    private Fixture open(LocalRemote remote) {
        return open(temp, remote, perDocumentDefinition(TestWorkflow.defaults()), new TestSigning(Integer.MAX_VALUE));
    }

    /**
     * Seeds {@code main} on the remote, which every finalize merges into, without a file: a branch a test writes onto it
     * holds the files of its document only, and would delete any other one.
     */
    static ObjectId seedMain(LocalRemote remote) {
        return commit(remote.repository(), StoreReferences.MAIN, Map.of());
    }

    private static List<GitTreeEdit> complete(DocumentKey key, String title) {
        return List.of(new GitTreeEdit.Put(directory(key) + DocumentLayout.DOCUMENT_FILE, data(title, "owner")),
                new GitTreeEdit.Put(directory(key) + "narrative/summary.adoc",
                        bytes(UserTexts.fragments().next())));
    }

    private static DocumentTransitions.Result.Performed performed(DocumentTransitions.Result result) {
        return assertInstanceOf(DocumentTransitions.Result.Performed.class, result,
                () -> "performed: " + result.outcome() + " " + result.detail());
    }

    /** The transitions up to and including the first finalize of the default workflow. */
    private static final String[] TO_FIRST_VERSION = {"edit", "submit", "rework", "submit", "approve"};

    /**
     * Performs transitions of the default workflow in order, each asserted performed: {@code edit} with a complete
     * document, every other transition without edits, each with {@link #ATTESTATION}.
     *
     * @return the last transition performed
     */
    private static DocumentTransitions.Result.Performed perform(Fixture fixture, DocumentKey key,
            String... transitions) {
        DocumentTransitions.Result.@Nullable Performed last = null;
        for (String transition : transitions) {
            List<GitTreeEdit> edits = "edit".equals(transition) ? complete(key, UserTexts.titles().next())
                    : List.of();
            last = performed(fixture.perform(TestPersons.caller("p-author"), ATTESTATION, key, transition, edits));
        }
        return Objects.requireNonNull(last, "at least one transition");
    }

    private static String[] then(String[] prefix, String... transitions) {
        String[] all = Arrays.copyOf(prefix, prefix.length + transitions.length);
        System.arraycopy(transitions, 0, all, prefix.length, transitions.length);
        return all;
    }

    @Test
    @DisplayName("GDR-FORMS-5: edit of the default workflow is an intermediate save")
    void defaultWorkflowEdit(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        try (var fixture = open(remote)) {
            var edited = perform(fixture, key, "edit");
            assertAll("edit is an intermediate save",
                    () -> assertEquals(edited.commitId(),
                            Objects.requireNonNull(tip(fixture.bareClone(), value(StoreReferences.draft("p-author", key))))
                                    .name(), "the draft commit"),
                    () -> assertNull(tip(remote.repository(), StoreReferences.target(key)), "nothing saved"),
                    () -> assertNull(edited.version(), "no version"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: submit and rework of the default workflow save the state")
    void defaultWorkflowSubmitAndRework(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        var target = StoreReferences.target(key);
        var document = directory(key) + DocumentLayout.DOCUMENT_FILE;
        try (var fixture = open(remote)) {
            perform(fixture, key, "edit", "submit");
            assertEquals("review", state(remote.repository(), target, document), "submit saves review");

            perform(fixture, key, "rework");
            assertEquals("draft", state(remote.repository(), target, document), "rework saves draft");
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: approve of the default workflow is a save and a finalize")
    void defaultWorkflowApprove(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        var target = StoreReferences.target(key);
        var document = directory(key) + DocumentLayout.DOCUMENT_FILE;
        try (var fixture = open(remote)) {
            var approved = perform(fixture, key, TO_FIRST_VERSION);
            assertAll("approve is a save and a finalize",
                    () -> assertEquals("approved", state(remote.repository(), target, document), "saved approved"),
                    () -> assertEquals("approved", state(remote.repository(), StoreReferences.MAIN, document),
                            "finalized approved"),
                    () -> assertEquals(1, Objects.requireNonNull(approved.version()).number(), "v1"),
                    () -> assertEquals(approved.commitId(),
                            Objects.requireNonNull(tip(remote.repository(), StoreReferences.version(key, 1))).name(),
                            "the version reference on the version commit"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-10: a transition whose listener throws after the push leaves the commit and the version in the receipt")
    void throwingListenerLeavesTheReceipt(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        var target = StoreReferences.target(key);
        var author = TestPersons.caller("p-author");
        var thrown = new IllegalStateException("listener");
        try (var fixture = open(remote)) {
            perform(fixture, key, "edit");
            var transitions = fixture.transitions();
            var submitReceipt = new SaveReceipt();
            var submit = DocumentTransitions.Change.of(List.of(), "Transition submit");
            IllegalStateException submitFailure;
            try (var onTarget = fixture.writer().subscribe(target, (branch, commitId) -> {
                     throw thrown;
                 })) {
                submitFailure = assertThrows(IllegalStateException.class,
                        () -> transitions.perform(author, ATTESTATION, key, "submit", submit, submitReceipt),
                        "the exception of the listener replaces the result of the save");
            }
            var submitted = Objects.requireNonNull(tip(remote.repository(), target)).name();
            var submittedState = state(remote.repository(), target, directory(key) + DocumentLayout.DOCUMENT_FILE);
            perform(fixture, key, "rework", "submit");
            var approveReceipt = new SaveReceipt();
            var approve = DocumentTransitions.Change.of(List.of(), "Transition approve");
            IllegalStateException approveFailure;
            try (var onMain = fixture.writer().subscribe(StoreReferences.MAIN, (branch, commitId) -> {
                     throw thrown;
                 })) {
                approveFailure = assertThrows(IllegalStateException.class,
                        () -> transitions.perform(author, ATTESTATION, key, "approve", approve, approveReceipt),
                        "the exception of the listener replaces the result of the finalize");
            }
            var version = approveReceipt.version().orElseThrow();

            assertAll("the receipts",
                    () -> assertEquals(thrown, submitFailure, "the save passes the exception unchanged"),
                    () -> assertEquals(thrown, approveFailure, "the finalize passes the exception unchanged"),
                    () -> assertEquals(Optional.of(submitted), submitReceipt.commitId(), "the pushed save commit"),
                    () -> assertEquals("review", submittedState, "the submit was saved"),
                    () -> assertEquals(Optional.of(key), submitReceipt.key(), "the key of the transition"),
                    () -> assertEquals(1, version.number(), "the first version"),
                    () -> assertEquals(Objects.requireNonNull(tip(remote.repository(), StoreReferences.version(key, 1)))
                            .name(), version.commitId(), "the version reference on the version commit"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-10: a receipt passed to a later transition holds nothing of an earlier one")
    void reusedReceiptHoldsNothingOfAnEarlierTransition(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        var author = TestPersons.caller("p-author");
        try (var fixture = open(remote)) {
            perform(fixture, key, "edit");
            var transitions = fixture.transitions();
            var receipt = new SaveReceipt();
            var submit = DocumentTransitions.Change.of(List.of(), "Transition submit");
            assertInstanceOf(DocumentTransitions.Result.Performed.class,
                    transitions.perform(author, ATTESTATION, key, "submit", submit, receipt), "the first submit");
            var afterSubmit = receipt.commitId();

            var refused = assertInstanceOf(DocumentTransitions.Result.NotPerformed.class,
                    transitions.perform(author, ATTESTATION, key, "submit", submit, receipt),
                    "a second submit is not allowed in the state review");

            assertAll("the receipt",
                    () -> assertTrue(afterSubmit.isPresent(), "the first submit recorded its commit"),
                    () -> assertEquals(FormsOutcome.TRANSITION_REFUSED, refused.outcome(),
                            "refused before anything was written"),
                    () -> assertEquals(List.of(Optional.empty(), Optional.empty(), Optional.empty()),
                            List.of(receipt.key(), receipt.commitId(), receipt.version()),
                            "nothing of the first submit"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: revise of the default workflow saves draft and keeps main")
    void defaultWorkflowRevise(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        var target = StoreReferences.target(key);
        var document = directory(key) + DocumentLayout.DOCUMENT_FILE;
        try (var fixture = open(remote)) {
            perform(fixture, key, then(TO_FIRST_VERSION, "revise"));
            assertAll("revise saves draft and keeps main",
                    () -> assertEquals("draft", state(remote.repository(), target, document), "the working branch"),
                    () -> assertEquals("approved", state(remote.repository(), StoreReferences.MAIN, document),
                            "main keeps the last version"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: supersede of the default workflow is the last version")
    void defaultWorkflowSupersede(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        var document = directory(key) + DocumentLayout.DOCUMENT_FILE;
        try (var fixture = open(remote)) {
            var superseded = perform(fixture, key,
                    then(TO_FIRST_VERSION, "revise", "submit", "approve", "supersede"));
            assertAll("supersede is the last version",
                    () -> assertEquals("superseded", state(remote.repository(), StoreReferences.MAIN, document),
                            "finalized superseded"),
                    () -> assertEquals(3, Objects.requireNonNull(superseded.version()).number(), "v3"),
                    () -> assertNotNull(tip(remote.repository(), StoreReferences.version(key, 1)),
                            "the earlier versions stay"),
                    () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.INFO,
                            GitFormsLogMessages.INFO.TRANSITION_PERFORMED.resolveIdentifierString()));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: a transition the current state does not allow, or the workflow lacks, is refused")
    void transitionRefused(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        var author = TestPersons.caller("p-author");
        try (var fixture = open(remote)) {
            var notAllowed = fixture.perform(author, ATTESTATION, key, "approve", complete(key, "First"));
            var unknown = fixture.perform(author, ATTESTATION, key, "publish", complete(key, "First"));

            assertAll(
                    () -> assertEquals(new DocumentTransitions.Result.NotPerformed(FormsOutcome.TRANSITION_REFUSED,
                            "transition: not allowed in the current state"), notAllowed, "approve in draft"),
                    () -> assertEquals(new DocumentTransitions.Result.NotPerformed(FormsOutcome.TRANSITION_REFUSED,
                            "transition: not in the workflow"), unknown, "a name the workflow lacks"),
                    () -> assertNull(tip(fixture.bareClone(), value(StoreReferences.draft("p-author", key))),
                            "no draft written"),
                    () -> assertNull(tip(remote.repository(), StoreReferences.target(key)), "nothing saved"),
                    () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.INFO,
                            GitFormsLogMessages.INFO.TRANSITION_NOT_PERFORMED.resolveIdentifierString()));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: a failed resolution of the caller's pseudonym is passed on by a transition, nothing written and the verifier not called")
    void failedPseudonymResolutionIsPassedOn(@Remote LocalRemote remote) {
        var main = seedMain(remote);
        var key = document();
        var working = commit(remote.repository(), StoreReferences.target(key),
                stored(directory(key) + DocumentLayout.DOCUMENT_FILE, "First", "owner", "review"), main);
        var verifierCalls = new AtomicInteger();
        IdentityVerifier counting = request -> {
            verifierCalls.incrementAndGet();
            return VerificationResult.VERIFIED;
        };
        // the test directory resolves only its one authority, so this caller has no pseudonym
        var unknown = Caller.of("unknown-authority", TestPersons.SUBJECT_PREFIX + "p-author");
        try (var fixture = open(temp, remote, perDocumentDefinition(TestWorkflow.defaults()),
                     new TestSigning(Integer.MAX_VALUE), counting)) {
            value(fixture.writer().fetch());

            var result = fixture.perform(unknown, ATTESTATION, key, "approve", List.of());

            assertAll(
                    () -> assertInstanceOf(DocumentTransitions.Result.NotPerformed.class, result, "not performed"),
                    () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.UNAVAILABLE), result.outcome(),
                            "the directory's outcome passed on"),
                    () -> assertEquals(Optional.of("the test directory knows one authority"), result.detail(),
                            "the directory's detail"),
                    () -> assertEquals(0, verifierCalls.get(), "the verifier is not called"),
                    () -> assertNull(tip(fixture.bareClone(), value(StoreReferences.draft("p-author", key))),
                            "no draft written"),
                    () -> assertEquals(working, tip(remote.repository(), StoreReferences.target(key)),
                            "the working branch unchanged"),
                    () -> assertEquals(main, tip(remote.repository(), StoreReferences.MAIN), "main unchanged"),
                    () -> assertNull(tip(remote.repository(), StoreReferences.version(key, 1)), "no version"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-2: leaving the initial state checks required and names the JSON Pointers")
    void requiredOnLeavingInitialState(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        var author = TestPersons.caller("p-author");
        try (var fixture = open(remote)) {
            var edits = List.<GitTreeEdit>of(new GitTreeEdit.Put(directory(key) + DocumentLayout.DOCUMENT_FILE,
                    data("First", null)));

            var result = fixture.perform(author, ATTESTATION, key, "submit", edits);

            assertAll(
                    () -> assertEquals(new DocumentTransitions.Result.Refused(
                            new ValidationResult.MandatoryFieldsMissing(List.of("/owner"))), result, "the pointer"),
                    () -> assertEquals(FormsOutcome.MANDATORY_FIELDS_MISSING, result.outcome(), "the outcome"),
                    () -> assertEquals("1 mandatory fields missing", result.detail().orElseThrow(),
                            "the detail names the number only"),
                    () -> assertNull(tip(remote.repository(), StoreReferences.target(key)), "nothing saved"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-2: every finalize checks required; a save that stays out of the initial state does not")
    void requiredOnFinalize(@Remote LocalRemote remote) {
        var main = seedMain(remote);
        var inReview = document();
        var approved = document();
        commit(remote.repository(), StoreReferences.target(inReview),
                stored(directory(inReview) + DocumentLayout.DOCUMENT_FILE, "First", null, "review"), main);
        commit(remote.repository(), StoreReferences.target(approved),
                stored(directory(approved) + DocumentLayout.DOCUMENT_FILE, "Second", null, "approved"), main);
        var author = TestPersons.caller("p-author");
        try (var fixture = open(remote)) {
            value(fixture.writer().fetch());
            var mainBefore = tip(remote.repository(), StoreReferences.MAIN);

            var finalizing = fixture.perform(author, ATTESTATION, inReview, "approve", List.of());
            var revise = fixture.perform(author, ATTESTATION, approved, "revise", List.of());

            assertAll(
                    () -> assertEquals(new DocumentTransitions.Result.Refused(
                            new ValidationResult.MandatoryFieldsMissing(List.of("/owner"))), finalizing, "approve"),
                    () -> assertEquals(mainBefore, tip(remote.repository(), StoreReferences.MAIN), "nothing finalized"),
                    () -> assertEquals("review", state(remote.repository(), StoreReferences.target(inReview),
                            directory(inReview) + DocumentLayout.DOCUMENT_FILE), "the state stays"),
                    () -> performed(revise),
                    () -> assertEquals("draft", state(remote.repository(), StoreReferences.target(approved),
                            directory(approved) + DocumentLayout.DOCUMENT_FILE), "revise without required"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-2: an invalid document is refused as INVALID with its violations as data")
    void invalidRefused(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        var author = TestPersons.caller("p-author");
        try (var fixture = open(remote)) {
            var result = fixture.perform(author, ATTESTATION, key, "submit", complete(key, "x".repeat(41)));

            var refused = assertInstanceOf(DocumentTransitions.Result.Refused.class, result);
            var invalid = assertInstanceOf(ValidationResult.Invalid.class, refused.findings());
            assertAll(
                    () -> assertEquals(FormsOutcome.INVALID, result.outcome(), "the outcome"),
                    () -> assertEquals(List.of("/title"), invalid.violations().stream().map(Violation::pointer)
                            .toList(), "the pointer of the violation"),
                    () -> assertEquals("1 violations", result.detail().orElseThrow(), "the number only"),
                    () -> assertEquals(FormsResult.of(FormsOutcome.INVALID, "1 violations"), result.toResult(),
                            "the plain shape"),
                    () -> assertNull(tip(remote.repository(), StoreReferences.target(key)), "nothing saved"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-4: the save commit carries the output regenerated from its data on the moved remote tip")
    void outputRegeneratedOnMovedTip(@Remote LocalRemote remote) {
        var main = seedMain(remote);
        var key = document();
        var target = StoreReferences.target(key);
        var document = directory(key) + DocumentLayout.DOCUMENT_FILE;
        var summary = directory(key) + "narrative/summary.adoc";
        Map<String, byte[]> seeded = stored(document, "First", "owner", "draft");
        seeded.put(summary, bytes("The first summary.\n"));
        var first = commit(remote.repository(), target, seeded, main);
        var author = TestPersons.caller("p-author");
        try (var fixture = open(remote)) {
            value(fixture.writer().fetch());
            performed(fixture.perform(author, ATTESTATION, key, "edit",
                    List.of(new GitTreeEdit.Put(document, data("Second", "owner")))));
            Map<String, byte[]> moved = new TreeMap<>(stored(document, "First", "owner", "draft"));
            moved.put(summary, bytes("A concurrent summary.\n"));
            commit(remote.repository(), target, moved, first);

            var saved = performed(fixture.perform(author, ATTESTATION, key, "submit", List.of()));

            var files = files(remote.repository(), target);
            var output = Objects.requireNonNull(files.get(directory(key) + DocumentLayout.OUTPUT_FILE));
            assertAll(
                    () -> assertEquals(saved.commitId(), Objects.requireNonNull(tip(remote.repository(), target))
                            .name(), "one save commit"),
                    () -> assertEquals("= Second\nOwner: owner\nState: review\n\nA concurrent summary.\n", output,
                            "the data of the commit and the fragment of the moved tip"),
                    () -> assertEquals(FormsOutcome.OK,
                            new OutputCheck(perDocument(), schema(), TestWorkflow.defaults().units(), template()).check(remote.repository(), target)
                                    .outcome(), "the committed output matches its data"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-4: a numbered kind without a template saves its entry and generates no output")
    void numberedWithoutTemplate(@Remote LocalRemote remote) {
        seedMain(remote);
        var draft = RunningNumbers.newKey(numbered());
        var entry = COLLECTION + "/R-001/document.yaml";
        var definition = defined(numbered(), schema(), TestWorkflow.defaults(), null);
        var author = TestPersons.caller("p-author");
        try (var fixture = open(temp, remote, definition, new TestSigning(Integer.MAX_VALUE))) {
            var key = performed(fixture.perform(author, ATTESTATION, draft, "submit", List.of(new GitTreeEdit.Put(
                    COLLECTION + "/" + draft.id() + "/document.yaml", data("First", "owner"))))).key();
            assertEquals("R-001", key.id(), "the first number");

            var files = files(remote.repository(), StoreReferences.target(key));
            assertAll(
                    () -> assertEquals("review", state(remote.repository(), StoreReferences.target(key), entry),
                            "the entry carries the state"),
                    () -> assertFalse(files.containsKey(COLLECTION + "/R-001/report.adoc"), "no output"),
                    () -> assertEquals(List.of(COLLECTION + "/.counter", entry, TestWorkflow.statusPath(entry)),
                            files.keySet().stream().filter(path -> path.startsWith(COLLECTION + "/")).toList(),
                            "the counter, the entry and its status only"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: a verified finalize is one save with the step and then the finalize")
    void finalizeIsOneSaveThenFinalize(@Remote LocalRemote remote) {
        var main = seedMain(remote);
        var key = document();
        var target = StoreReferences.target(key);
        var working = commit(remote.repository(), target,
                stored(directory(key) + DocumentLayout.DOCUMENT_FILE, "First", "owner", "review"), main);
        var author = TestPersons.caller("p-author");
        try (var fixture = open(remote)) {
            value(fixture.writer().fetch());

            var finalized = performed(fixture.perform(author, ATTESTATION, key, "approve", List.of()));

            var saveCommit = Objects.requireNonNull(tip(remote.repository(), target));
            var files = files(remote.repository(), target);
            Map<String, String> onMain = new TreeMap<>(files(remote.repository(), StoreReferences.MAIN));
            onMain.keySet().removeIf(path -> !path.startsWith(COLLECTION + "/"));
            assertAll(
                    () -> assertNotEquals(working, saveCommit, "the save moved the working branch"),
                    () -> assertTrue(Objects.requireNonNull(files.get(directory(key) + DocumentLayout.OUTPUT_FILE))
                            .contains("State: approved"), "the output of the save commit carries the new state"),
                    () -> assertEquals(files, onMain, "main holds the saved document"),
                    () -> assertEquals(finalized.commitId(), Objects.requireNonNull(
                            tip(remote.repository(), StoreReferences.MAIN)).name(), "the version commit"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: a finalize refused after its save keeps the saved state, and performing it again finalizes"
            + " that state without a second save")
    void refusedFinalizeIsResumed(@Remote LocalRemote remote) {
        var main = seedMain(remote);
        var key = document();
        var target = StoreReferences.target(key);
        var document = directory(key) + DocumentLayout.DOCUMENT_FILE;
        commit(remote.repository(), target, stored(document, "First", "owner", "review"), main);
        var author = TestPersons.caller("p-author");
        var signing = new TestSigning(1);
        try (var fixture = open(temp, remote, perDocumentDefinition(TestWorkflow.defaults()), signing)) {
            value(fixture.writer().fetch());

            var first = fixture.perform(author, ATTESTATION, key, "approve", List.of());
            var saved = Objects.requireNonNull(tip(remote.repository(), target));
            signing.allowEvery();
            var retried = performed(fixture.perform(author, ATTESTATION, key, "approve", List.of()));

            var notPerformed = assertInstanceOf(DocumentTransitions.Result.NotPerformed.class, first);
            assertAll(
                    () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.REFUSED), notPerformed.outcome(),
                            "the outcome of the first finalize, passed on"),
                    () -> assertEquals(saved, tip(remote.repository(), target), "no second state write"),
                    () -> assertEquals("approved", state(remote.repository(), StoreReferences.MAIN, document),
                            "the saved state is finalized"),
                    () -> assertEquals(retried.commitId(), Objects.requireNonNull(
                            tip(remote.repository(), StoreReferences.MAIN)).name(), "the version commit"),
                    () -> assertEquals(retried.commitId(), Objects.requireNonNull(
                            tip(remote.repository(), StoreReferences.version(key, 1))).name(), "the version v1"),
                    () -> assertEquals(List.of(main, saved), parents(remote.repository(),
                            ObjectId.fromString(retried.commitId())), "the saved commit is merged"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: a finalize transition whose finalize is complete, and any other transition, stay refused")
    void completedFinalizeIsNotResumed(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        try (var fixture = open(remote)) {
            perform(fixture, key, TO_FIRST_VERSION);
            var finalized = tip(remote.repository(), StoreReferences.MAIN);

            var again = fixture.perform(TestPersons.caller("p-author"), ATTESTATION, key, "approve", List.of());
            var submit = fixture.perform(TestPersons.caller("p-author"), ATTESTATION, key, "submit", List.of());

            assertAll(
                    () -> assertEquals(new DocumentTransitions.Result.NotPerformed(FormsOutcome.TRANSITION_REFUSED,
                            DocumentTransitions.NOT_IN_CURRENT_STATE), again, "the finalize is complete"),
                    () -> assertEquals(new DocumentTransitions.Result.NotPerformed(FormsOutcome.TRANSITION_REFUSED,
                            DocumentTransitions.NOT_IN_CURRENT_STATE), submit, "a save transition is not resumed"),
                    () -> assertEquals(finalized, tip(remote.repository(), StoreReferences.MAIN), "nothing finalized"),
                    () -> assertNull(tip(remote.repository(), StoreReferences.version(key, 2)), "no second version"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: a resumed finalize whose branch moves after the fetch is refused by the pin, nothing"
            + " written")
    void movedBranchRefusesTheResumedFinalize(@Remote LocalRemote remote) {
        var main = seedMain(remote);
        var key = document();
        var target = StoreReferences.target(key);
        var document = directory(key) + DocumentLayout.DOCUMENT_FILE;
        commit(remote.repository(), target, stored(document, "First", "owner", "review"), main);
        var author = TestPersons.caller("p-author");
        var signing = new TestSigning(1);
        AtomicBoolean moved = new AtomicBoolean();
        try (var fixture = open(temp, remote, perDocumentDefinition(TestWorkflow.defaults()), signing)) {
            value(fixture.writer().fetch());
            assertInstanceOf(DocumentTransitions.Result.NotPerformed.class,
                    fixture.perform(author, ATTESTATION, key, "approve", List.of()), "the first finalize is refused");
            Map<String, byte[]> further = new LinkedHashMap<>();
            files(remote.repository(), target).forEach((path, text) -> further.put(path, bytes(text)));
            further.put(directory(key) + "notes.txt", bytes("Another file"));
            var other = commit(remote.repository(), target, further,
                    Objects.requireNonNull(tip(remote.repository(), target)));
            signing.allowEvery();
            // the fetch of the retry brings the other save; a third save lands before the finalize fetches
            try (var subscription = fixture.writer().subscribe(target, (branch, commitId) -> {
                     if (moved.compareAndSet(false, true)) {
                         commit(remote.repository(), target, stored(document, "Third", "owner", "approved"),
                                 other);
                     }
                 })) {
                var result = fixture.perform(author, ATTESTATION, key, "approve", List.of());

                var notPerformed = assertInstanceOf(DocumentTransitions.Result.NotPerformed.class, result);
                assertAll(
                        () -> assertTrue(moved.get(), "the branch moved after the fetch of the retry"),
                        () -> assertEquals(new FormsResult.PassedOn(new StoreResult.PassedOn(GitOutcome.CONFLICT)),
                                notPerformed.outcome(), "the pin of the store refuses"),
                        () -> assertEquals(main, tip(remote.repository(), StoreReferences.MAIN), "nothing finalized"),
                        () -> assertNull(tip(remote.repository(), StoreReferences.version(key, 1)), "no version"));
            }
        }
    }

    @Test
    @DisplayName("GDR-FORMS-4: a save whose draft puts a fragment one byte over 16 MiB ends FAILED, nothing committed")
    void fragmentOverTheBlobLimit(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        byte[] fragment = new byte[OutputCheck.MAX_FILE_BYTES + 1];
        Arrays.fill(fragment, (byte) 'a');
        List<GitTreeEdit> edits = List.of(
                new GitTreeEdit.Put(directory(key) + DocumentLayout.DOCUMENT_FILE, data("First", "owner")),
                new GitTreeEdit.Put(directory(key) + "narrative/summary.adoc", fragment));
        try (var fixture = open(remote)) {
            var result = fixture.perform(TestPersons.caller("p-author"), ATTESTATION, key, "submit", edits);

            var notPerformed = assertInstanceOf(DocumentTransitions.Result.NotPerformed.class, result,
                    () -> "not performed: " + result.outcome() + " " + result.detail());
            assertAll(
                    () -> assertEquals(new FormsResult.PassedOn(new StoreResult.PassedOn(GitOutcome.FAILED)),
                            notPerformed.outcome(), "the passed-on FAILED of the bounded blob read of the store"),
                    () -> assertNull(tip(remote.repository(), StoreReferences.target(key)), "nothing committed"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-4: a save over a fragment that is a symbolic link is MALFORMED, nothing committed")
    void linkedFragment(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        var fragment = directory(key) + "narrative/summary.adoc";
        var author = TestPersons.caller("p-author");
        try (var fixture = open(remote)) {
            perform(fixture, key, "edit");

            var refused = fixture.perform(author, ATTESTATION, key, "submit",
                    List.of(new GitTreeEdit.Put(fragment, bytes("other.adoc"), GitTreeEdit.Mode.SYMLINK)));
            var untouched = tip(remote.repository(), StoreReferences.target(key));
            var repaired = fixture.perform(author, ATTESTATION, key, "submit",
                    List.of(new GitTreeEdit.Put(fragment, bytes("text\n"))));

            assertAll(
                    () -> assertEquals(new DocumentTransitions.Result.NotPerformed(
                                    new FormsResult.PassedOn(StoreOutcome.MALFORMED), fragment + ": not a regular file"),
                            refused, "refused as the check of the output refuses it"),
                    () -> assertNull(untouched, "nothing committed"),
                    () -> assertInstanceOf(DocumentTransitions.Result.Performed.class, repaired,
                            "a regular file in its place is saved"));
        }
    }

    /** The detail of the store's refusal of a put by blob id among a caller's edits (GDR-STORE-27). */
    static final String RAW_BLOB = "edits: a put by blob id is not accepted";

    /** The id of a blob of the given content, computed without writing it. */
    static String blobId(byte[] content) {
        return new ObjectInserter.Formatter().idFor(Constants.OBJ_BLOB, content).name();
    }

    /**
     * Performs {@code rework} (a save that checks no {@code required}) and {@code approve} (a finalize) from
     * {@code review} with a caller's put by blob id at the file of the document or entry, and asserts that each ends as
     * the store's refusal with nothing written: no draft, the working branch and {@code main} unchanged.
     */
    private static void assertPutByBlobIdRefused(Fixture fixture, LocalRemote remote, DocumentKey key, String file,
            ObjectId working, ObjectId main) {
        var author = TestPersons.caller("p-author");
        List<GitTreeEdit> edits = List.of(new GitTreeEdit.PutBlob(file, blobId(data("Other", "owner"))));
        for (String transition : List.of("rework", "approve")) {
            var result = fixture.perform(author, ATTESTATION, key, transition, edits);

            assertAll(transition,
                    () -> assertEquals(new DocumentTransitions.Result.NotPerformed(
                                    new FormsResult.PassedOn(StoreOutcome.MALFORMED), RAW_BLOB), result,
                            "the store's refusal of the put by blob id"),
                    () -> assertNull(tip(fixture.bareClone(), value(StoreReferences.draft("p-author", key))),
                            "no draft written"),
                    () -> assertEquals(working, tip(remote.repository(), StoreReferences.target(key)),
                            "the working branch unchanged"),
                    () -> assertEquals(main, tip(remote.repository(), StoreReferences.MAIN), "nothing finalized"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-27: a caller's put by blob id at the document file ends a save or finalize MALFORMED, nothing"
            + " written")
    void putByBlobIdAtTheDocumentFileIsRefused(@Remote LocalRemote remote) {
        var main = seedMain(remote);
        var key = document();
        var document = directory(key) + DocumentLayout.DOCUMENT_FILE;
        var working = commit(remote.repository(), StoreReferences.target(key),
                stored(document, "First", "owner", "review"), main);
        try (var fixture = open(remote)) {
            value(fixture.writer().fetch());

            assertPutByBlobIdRefused(fixture, remote, key, document, working, main);
        }
    }

    @Test
    @DisplayName("GDR-STORE-27: a caller's put by blob id at the entry file ends a save or finalize MALFORMED, nothing"
            + " written")
    void putByBlobIdAtTheEntryFileIsRefused(@Remote LocalRemote remote) {
        var main = seedMain(remote);
        var collection = value(DocumentCollection.of(COLLECTION, DocumentCollection.Kind.NUMBERED));
        var key = new DocumentKey(collection, "R-001");
        var entry = COLLECTION + "/R-001/document.yaml";
        var working = commit(remote.repository(), StoreReferences.target(key),
                stored(entry, "First", "owner", "review"), main);
        var definition = defined(numbered(), schema(), TestWorkflow.defaults(), null);
        try (var fixture = open(temp, remote, definition, new TestSigning(Integer.MAX_VALUE))) {
            value(fixture.writer().fetch());

            assertPutByBlobIdRefused(fixture, remote, key, entry, working, main);
        }
    }

    /** The schema of the item with the split part {@code details} (GDR-FORMS-3). */
    static final String SPLIT_SCHEMA = """
            {"$schema": "https://json-schema.org/draft/2020-12/schema", "type": "object",
             "properties": {"title": {"type": "string"}, "owner": {"type": "string"}, "state": {"type": "string"},
                            "details": {"type": "object", "gdr-split": true}},
             "required": ["title", "owner"]}
            """;

    @Test
    @DisplayName("GDR-FORMS-4: a save whose part is nested at the limit, deeper once joined, ends MALFORMED")
    void partNestedAtTheLimit(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        var schema = Objects.requireNonNull(FormSchema.parse("schemas/item.schema.json", bytes(SPLIT_SCHEMA)).value());
        List<GitTreeEdit> edits = List.of(
                new GitTreeEdit.Put(directory(key) + DocumentLayout.DOCUMENT_FILE, data("First", "owner")),
                new GitTreeEdit.Put(directory(key) + "parts/details.yaml", OutputCheckTest.nestedYaml(DataNode.MAX_DEPTH)),
                new GitTreeEdit.Put(directory(key) + "narrative/summary.adoc", bytes("A summary.\n")));
        try (var fixture = open(temp, remote, defined(perDocument(), schema,
                     TestWorkflow.defaults(), template()), new TestSigning(Integer.MAX_VALUE))) {
            var result = fixture.perform(TestPersons.caller("p-author"), ATTESTATION, key, "submit", edits);

            assertAll(
                    () -> assertEquals(new DocumentTransitions.Result.NotPerformed(
                                    new FormsResult.PassedOn(StoreOutcome.MALFORMED),
                                    "document.yaml: nested deeper than 128 levels, joined with its parts"), result,
                            "the refusal of the join, not a failed step"),
                    () -> assertNull(tip(remote.repository(), StoreReferences.target(key)), "nothing committed"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-4: stale or foreign content at the output path is replaced by the save")
    void foreignOutputIsReplaced(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        var output = directory(key) + DocumentLayout.OUTPUT_FILE;
        List<GitTreeEdit> edits = new ArrayList<>(complete(key, "First"));
        edits.add(new GitTreeEdit.Put(output, bytes("foreign content\n")));
        try (var fixture = open(remote)) {
            performed(fixture.perform(TestPersons.caller("p-author"), ATTESTATION, key, "submit", edits));

            var committed = Objects.requireNonNull(files(remote.repository(), StoreReferences.target(key)).get(output));
            assertAll(
                    () -> assertFalse(committed.contains("foreign content"), "the foreign content is gone"),
                    () -> assertTrue(committed.contains("State: review"), "the output of the saved data"));
        }
    }

    /** A workflow with self-loops on {@code finalize} and {@code save} from the state {@code approved}. */
    static TestWorkflow selfLoopWorkflow() {
        return TestWorkflow.of("""
                start draft

                state draft
                    link next save [noop] ()
                        mechanism save
                        do doc.perform
                            performed -> draft
                    link next edit [noop] ()
                        mechanism intermediate-save
                        do doc.perform
                            performed -> draft
                    link next submit [noop] ()
                        mechanism save
                        do doc.perform
                            performed -> review

                state review
                    link next save [noop] ()
                        mechanism save
                        do doc.perform
                            performed -> review
                    link next rework [noop] ()
                        mechanism save
                        do doc.perform
                            performed -> draft
                    link next approve [noop] ()
                        mechanism finalize
                        do doc.perform
                            performed -> approved

                state approved
                    link next save [noop] ()
                        mechanism save
                        do doc.perform
                            performed -> approved
                    link next republish [noop] ()
                        mechanism finalize
                        do doc.perform
                            performed -> approved
                    link next resave [noop] ()
                        mechanism save
                        do doc.perform
                            performed -> approved
                """);
    }

    private Fixture openSelfLoops(LocalRemote remote) {
        return open(temp, remote, perDocumentDefinition(selfLoopWorkflow()), new TestSigning(Integer.MAX_VALUE));
    }

    /** The parents of a commit. */
    static List<ObjectId> parents(Repository repository, @Nullable ObjectId commit) {
        try (RevWalk walk = new RevWalk(repository)) {
            return List.of(walk.parseCommit(Objects.requireNonNull(commit, "a commit")).getParents()).stream()
                    .map(ObjectId::copy).toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The content of {@code document.yaml} with every field of the map. */
    static byte[] fields(Map<String, @Nullable Object> fields) {
        return new YamlDocumentCodec(schema()).encode(new LinkedHashMap<>(fields));
    }

    /** The decoded {@code document.yaml} of a document on a reference of the remote. */
    static Map<String, @Nullable Object> decoded(LocalRemote remote, String ref, DocumentKey key) {
        String content = Objects.requireNonNull(files(remote.repository(), ref).get(directory(key)
                + DocumentLayout.DOCUMENT_FILE), "the file of the document");
        return value(new YamlDocumentCodec(schema()).decode(bytes(content)));
    }

    @Test
    @DisplayName("GDR-FORMS-5: an unchanged self-loop finalize of invalid data is refused as INVALID; nothing finalized")
    void selfLoopFinalizeOfInvalidDataIsRefused(@Remote LocalRemote remote) {
        var main = seedMain(remote);
        var key = document();
        var target = StoreReferences.target(key);
        var working = commit(remote.repository(), target,
                stored(directory(key) + DocumentLayout.DOCUMENT_FILE, "x".repeat(41), "owner", "approved"), main);
        try (var fixture = openSelfLoops(remote)) {
            value(fixture.writer().fetch());

            var result = fixture.perform(TestPersons.caller("p-author"), ATTESTATION, key, "republish", List.of());

            assertAll(
                    () -> assertEquals(FormsOutcome.INVALID, result.outcome(), "the validation of the saved commit"),
                    () -> assertInstanceOf(DocumentTransitions.Result.Refused.class, result, "findings as data"),
                    () -> assertEquals(main, tip(remote.repository(), StoreReferences.MAIN), "nothing finalized"),
                    () -> assertNull(tip(remote.repository(), StoreReferences.version(key, 1)), "no version"),
                    () -> assertEquals(working, tip(remote.repository(), target), "nothing written"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: an unchanged self-loop finalize without a required field is MANDATORY_FIELDS_MISSING")
    void selfLoopFinalizeWithoutRequiredFieldIsRefused(@Remote LocalRemote remote) {
        var main = seedMain(remote);
        var key = document();
        commit(remote.repository(), StoreReferences.target(key),
                stored(directory(key) + DocumentLayout.DOCUMENT_FILE, "First", null, "approved"), main);
        try (var fixture = openSelfLoops(remote)) {
            value(fixture.writer().fetch());

            var result = fixture.perform(TestPersons.caller("p-author"), ATTESTATION, key, "republish", List.of());

            assertAll(
                    () -> assertEquals(new DocumentTransitions.Result.Refused(
                            new ValidationResult.MandatoryFieldsMissing(List.of("/owner"))), result, "the pointer"),
                    () -> assertEquals(main, tip(remote.repository(), StoreReferences.MAIN), "nothing finalized"),
                    () -> assertNull(tip(remote.repository(), StoreReferences.version(key, 1)), "no version"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5, GDR-STORE-6: an unchanged self-loop finalize of a valid document returns the version the state is, writing no commit")
    void selfLoopFinalizeOfValidDocument(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        var target = StoreReferences.target(key);
        try (var fixture = openSelfLoops(remote)) {
            perform(fixture, key, "edit", "submit", "approve");
            var saved = tip(remote.repository(), target);

            var republished = performed(fixture.perform(TestPersons.caller("p-author"), ATTESTATION, key, "republish",
                    List.of()));

            var versionCommit = ObjectId.fromString(republished.commitId());
            assertAll(
                    () -> assertEquals(1, Objects.requireNonNull(republished.version()).number(),
                            "the state is v1 already, and no second version of it is written"),
                    () -> assertEquals(saved, tip(remote.repository(), target), "no commit before the finalize"),
                    () -> assertEquals(saved, parents(remote.repository(), versionCommit).get(1),
                            "the saved commit finalized"));
        }
    }

    /** The files of a document in {@code approved} whose output does not match its data. */
    private static Map<String, byte[]> approvedWithStaleOutput(DocumentKey key) {
        Map<String, byte[]> files = stored(directory(key) + DocumentLayout.DOCUMENT_FILE, "First", "owner", "approved");
        files.put(directory(key) + "narrative/summary.adoc", bytes("A summary.\n"));
        files.put(directory(key) + DocumentLayout.OUTPUT_FILE, bytes("stale\n"));
        return files;
    }

    @Test
    @DisplayName("GDR-FORMS-5: an unchanged self-loop with a stale output writes the regenerated output and finalizes it")
    void selfLoopWithStaleOutputIsRewritten(@Remote LocalRemote remote) {
        var main = seedMain(remote);
        var key = document();
        var target = StoreReferences.target(key);
        var stale = commit(remote.repository(), target, approvedWithStaleOutput(key), main);
        try (var fixture = openSelfLoops(remote)) {
            value(fixture.writer().fetch());

            var republished = performed(fixture.perform(TestPersons.caller("p-author"), ATTESTATION, key, "republish",
                    List.of()));

            var rewritten = tip(remote.repository(), target);
            assertAll(
                    () -> assertNotEquals(stale, rewritten, "the regenerated output written"),
                    () -> assertEquals(List.of(stale), parents(remote.repository(), rewritten), "one commit"),
                    () -> assertEquals(FormsOutcome.OK, new OutputCheck(perDocument(), schema(),
                                    selfLoopWorkflow().units(), template()).check(remote.repository(), target).outcome(),
                            "the output matches its data"),
                    () -> assertEquals(rewritten, parents(remote.repository(),
                            ObjectId.fromString(republished.commitId())).get(1), "the rewritten commit finalized"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-10: a listener that throws after the rewrite of a stale output leaves the rewrite's commit in the receipt")
    void throwingListenerAfterStaleOutputRewriteLeavesItsCommit(@Remote LocalRemote remote) {
        var main = seedMain(remote);
        var key = document();
        var target = StoreReferences.target(key);
        var stale = commit(remote.repository(), target, approvedWithStaleOutput(key), main);
        var thrown = new IllegalStateException("listener");
        try (var fixture = openSelfLoops(remote)) {
            value(fixture.writer().fetch());
            var transitions = fixture.transitions();
            var receipt = new SaveReceipt();
            var resave = DocumentTransitions.Change.of(List.of(), "Transition resave");
            var author = TestPersons.caller("p-author");
            IllegalStateException failure;
            try (var onTarget = fixture.writer().subscribe(target, (branch, commitId) -> {
                     throw thrown;
                 })) {
                failure = assertThrows(IllegalStateException.class,
                        () -> transitions.perform(author, ATTESTATION, key, "resave", resave, receipt),
                        "the exception of the listener replaces the result of the rewrite");
            }

            var rewritten = Objects.requireNonNull(tip(remote.repository(), target), "the rewrite");
            assertAll(
                    () -> assertEquals(thrown, failure, "the exception passed on unchanged"),
                    () -> assertNotEquals(stale, rewritten, "the stale output rewritten by a second save"),
                    () -> assertEquals(Optional.of(rewritten.name()), receipt.commitId(),
                            "the receipt holds the commit of the rewrite, not of the unchanged save"),
                    () -> assertEquals(Optional.of(key), receipt.key(), "the key of the transition"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: a self-loop save that changes data runs the step once and writes one commit")
    void changedSelfLoopSaveIsOneCommit(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        var target = StoreReferences.target(key);
        try (var fixture = openSelfLoops(remote)) {
            perform(fixture, key, "edit", "submit", "approve");
            var before = tip(remote.repository(), target);

            var saved = performed(fixture.perform(TestPersons.caller("p-author"), ATTESTATION, key, "resave",
                    List.of(new GitTreeEdit.Put(directory(key) + DocumentLayout.DOCUMENT_FILE, data("Second", "owner")))));

            var after = tip(remote.repository(), target);
            assertAll(
                    () -> assertEquals(Objects.requireNonNull(after).name(), saved.commitId(), "the save commit"),
                    () -> assertEquals(List.of(before), parents(remote.repository(), after), "one commit"),
                    () -> assertTrue(Objects.requireNonNull(files(remote.repository(), target)
                                    .get(directory(key) + DocumentLayout.OUTPUT_FILE)).startsWith("= Second\n"),
                            "the output regenerated by the step"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: a state-only transition keeps a title another writer changed on the tip")
    void stateOnlyTransitionKeepsConcurrentChange(@Remote LocalRemote remote) {
        var main = seedMain(remote);
        var key = document();
        var target = StoreReferences.target(key);
        var document = directory(key) + DocumentLayout.DOCUMENT_FILE;
        var first = commit(remote.repository(), target, stored(document, "First", "owner", "review"), main);
        try (var fixture = open(remote)) {
            value(fixture.writer().fetch());
            commit(remote.repository(), target, stored(document, "Changed", "owner", "review"), first);

            performed(fixture.perform(TestPersons.caller("p-author"), ATTESTATION, key, "rework", List.of()));

            assertAll(
                    () -> assertEquals(Map.of("title", "Changed", "owner", "owner", "gdr", Map.of("kind", "item")),
                            decoded(remote, target, key), "the concurrent title"),
                    () -> assertEquals("draft", state(remote.repository(), target, document), "the new state"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: an intermediate-save edit is kept by the state transition, a concurrent change too")
    void draftEditAndConcurrentChangeAreKept(@Remote LocalRemote remote) {
        var main = seedMain(remote);
        var key = document();
        var target = StoreReferences.target(key);
        var document = directory(key) + DocumentLayout.DOCUMENT_FILE;
        var first = commit(remote.repository(), target, stored(document, "First", "owner", "draft"), main);
        var author = TestPersons.caller("p-author");
        try (var fixture = open(remote)) {
            value(fixture.writer().fetch());
            performed(fixture.perform(author, ATTESTATION, key, "edit",
                    List.of(new GitTreeEdit.Put(document, data("First", "other")))));
            commit(remote.repository(), target, stored(document, "Changed", "owner", "draft"), first);

            performed(fixture.perform(author, ATTESTATION, key, "submit", List.of()));

            assertAll(
                    () -> assertEquals(Map.of("title", "Changed", "owner", "other", "gdr", Map.of("kind", "item")),
                            decoded(remote, target, key), "the draft's owner, the tip's title"),
                    () -> assertEquals("review", state(remote.repository(), target, document), "the new state"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: a field the draft changed wins over the tip's change of the same field")
    void draftChangeWins(@Remote LocalRemote remote) {
        var main = seedMain(remote);
        var key = document();
        var target = StoreReferences.target(key);
        var document = directory(key) + DocumentLayout.DOCUMENT_FILE;
        var first = commit(remote.repository(), target, stored(document, "First", "owner", "draft"), main);
        var author = TestPersons.caller("p-author");
        try (var fixture = open(remote)) {
            value(fixture.writer().fetch());
            performed(fixture.perform(author, ATTESTATION, key, "edit",
                    List.of(new GitTreeEdit.Put(document, data("Mine", "owner")))));
            commit(remote.repository(), target, stored(document, "Theirs", "owner", "draft"), first);

            performed(fixture.perform(author, ATTESTATION, key, "submit", List.of()));

            assertEquals("Mine", decoded(remote, target, key).get("title"), "the draft changed the title");
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: a key the draft deleted is removed from the tip's file")
    void draftDeletionRemovesTheKey(@Remote LocalRemote remote) {
        var main = seedMain(remote);
        var key = document();
        var target = StoreReferences.target(key);
        var document = directory(key) + DocumentLayout.DOCUMENT_FILE;
        Map<String, @Nullable Object> withNote = new LinkedHashMap<>();
        withNote.put("title", "First");
        withNote.put("owner", "owner");
        withNote.put("note", "remove me");
        var first = commit(remote.repository(), target, TestWorkflow.stored(document, fields(withNote), "draft"),
                main);
        var author = TestPersons.caller("p-author");
        try (var fixture = open(remote)) {
            value(fixture.writer().fetch());
            performed(fixture.perform(author, ATTESTATION, key, "edit",
                    List.of(new GitTreeEdit.Put(document, data("First", "owner")))));
            Map<String, @Nullable Object> moved = new LinkedHashMap<>(withNote);
            moved.put("title", "Changed");
            commit(remote.repository(), target, TestWorkflow.stored(document, fields(moved), "draft"), first);

            performed(fixture.perform(author, ATTESTATION, key, "submit", List.of()));

            assertAll(
                    () -> assertEquals(Map.of("title", "Changed", "owner", "owner", "gdr", Map.of("kind", "item")),
                            decoded(remote, target, key), "the note removed, the tip's title kept"),
                    () -> assertEquals("review", state(remote.repository(), target, document), "the new state"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: the version commit merges exactly the commit the transition saved")
    void finalizeMergesTheSavedCommit(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        var target = StoreReferences.target(key);
        try (var fixture = open(remote)) {
            var approved = perform(fixture, key, TO_FIRST_VERSION);

            var versionCommit = ObjectId.fromString(approved.commitId());
            assertAll(
                    () -> assertEquals(tip(remote.repository(), target), parents(remote.repository(), versionCommit).get(1),
                            "the save commit is the second parent"),
                    () -> assertEquals(approved.commitId(), Objects.requireNonNull(approved.version()).commitId(),
                            "the result carries the version commit"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: a branch that moves between the save and the finalize refuses the finalize")
    void movedBranchRefusesTheFinalize(@Remote LocalRemote remote) {
        var main = seedMain(remote);
        var key = document();
        var target = StoreReferences.target(key);
        var document = directory(key) + DocumentLayout.DOCUMENT_FILE;
        commit(remote.repository(), target, stored(document, "First", "owner", "review"), main);
        AtomicBoolean moved = new AtomicBoolean();
        ObjectId[] saved = new ObjectId[1];
        try (var fixture = open(remote)) {
            value(fixture.writer().fetch());
            // another writer saves the document right after this save pushed, before the finalize fetches
            try (var subscription = fixture.writer().subscribe(target, (branch, commitId) -> {
                     if (moved.compareAndSet(false, true)) {
                         saved[0] = ObjectId.fromString(commitId);
                         commit(remote.repository(), target, stored(document, "Other", "owner", "draft"),
                                 saved[0]);
                     }
                 })) {
                var result = fixture.perform(TestPersons.caller("p-author"), ATTESTATION, key, "approve", List.of());

                var notPerformed = assertInstanceOf(DocumentTransitions.Result.NotPerformed.class, result);
                assertAll(
                        () -> assertEquals(new FormsResult.PassedOn(new StoreResult.PassedOn(GitOutcome.CONFLICT)),
                                notPerformed.outcome(), "the refusal of the store, passed on"),
                        () -> assertEquals(target + ": no longer points to the saved commit", notPerformed.reason(),
                                "the branch named, no data"),
                        () -> assertEquals(main, tip(remote.repository(), StoreReferences.MAIN), "nothing finalized"),
                        () -> assertNull(tip(remote.repository(), StoreReferences.version(key, 1)), "no version"),
                        () -> assertEquals(List.of(saved[0]), parents(remote.repository(),
                                tip(remote.repository(), target)), "the saved commit stays under the other save"));
            }
        }
    }

    /** The schema of the item with the link field {@code related} (GDR-FORMS-8). */
    static final String LINK_SCHEMA = """
            {"$schema": "https://json-schema.org/draft/2020-12/schema", "type": "object",
             "properties": {"title": {"type": "string"}, "owner": {"type": "string"}, "state": {"type": "string"},
                            "related": {"type": "string", "format": "gdr-link"}},
             "required": ["title", "owner"]}
            """;

    static FormSchema linkSchema() {
        return Objects.requireNonNull(FormSchema.parse("schemas/item.schema.json", bytes(LINK_SCHEMA)).value());
    }

    /** The edits of a complete item whose field {@code related} holds a link. */
    private static List<GitTreeEdit> linking(DocumentKey key, String related) {
        Map<String, @Nullable Object> data = new LinkedHashMap<>();
        data.put("title", "Linking");
        data.put("owner", "owner");
        data.put("related", related);
        return List.of(new GitTreeEdit.Put(directory(key) + DocumentLayout.DOCUMENT_FILE,
                        new YamlDocumentCodec(linkSchema()).encode(data)),
                new GitTreeEdit.Put(directory(key) + "narrative/summary.adoc", bytes("A summary.\n")));
    }

    private Fixture openLinking(LocalRemote remote) {
        return open(temp, remote, defined(perDocument(), linkSchema(),
                TestWorkflow.defaults(), template()), new TestSigning(Integer.MAX_VALUE));
    }

    /** Edits an item with a link and submits it, the save that checks the link. */
    private static DocumentTransitions.Result submitLinking(Fixture fixture, DocumentKey key, String related) {
        performed(fixture.perform(TestPersons.caller("p-author"), ATTESTATION, key, "edit", linking(key, related)));
        return fixture.perform(TestPersons.caller("p-author"), ATTESTATION, key, "submit", List.of());
    }

    @Test
    @DisplayName("GDR-FORMS-8: a save whose link names a missing document is refused INVALID at the field, nothing saved")
    void missingLinkTargetRefusesTheSave(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        var missing = Ulid.next();
        try (var fixture = openLinking(remote)) {
            var result = submitLinking(fixture, key, "register/item/" + missing);

            var refused = assertInstanceOf(DocumentTransitions.Result.Refused.class, result,
                    () -> "refused: " + result.outcome() + " " + result.detail());
            assertAll("the missing target",
                    () -> assertEquals(FormsOutcome.INVALID, refused.outcome(), "invalid"),
                    () -> assertEquals(new ValidationResult.Invalid(List.of(new Violation("/related",
                            "link: no such target"))), refused.findings(), "the pointer of the field"),
                    () -> assertFalse(refused.detail().orElseThrow().contains(missing), "no link in the detail"),
                    () -> assertNull(tip(remote.repository(), StoreReferences.target(key)), "nothing saved"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-8: a save whose links name an existing document, a thing inside it, or a catalog entry passes")
    void existingLinkTargetsPass(@Remote LocalRemote remote) {
        seedMain(remote);
        var target = document();
        var key = document();
        try (var fixture = openLinking(remote)) {
            performed(submitLinking(fixture, target, "catalogs/team/payments"));

            performed(submitLinking(fixture, key, "register/item/" + target.id() + "/narrative/summary"));

            assertEquals("review", state(remote.repository(), StoreReferences.target(key),
                    directory(key) + DocumentLayout.DOCUMENT_FILE), "the linking document is saved");
        }
    }

    /**
     * A signing key source whose {@code sign} throws the given exception, as a third-party source may; its public key
     * is that of a {@link TestSigning}. The store does not catch it (GDR-STORE-12), so it leaves the save before
     * anything is pushed.
     */
    static final class ThrowingSigning implements SigningKeySource {

        private final TestSigning keys = new TestSigning(Integer.MAX_VALUE);
        private final IllegalStateException failure;

        ThrowingSigning(IllegalStateException failure) {
            this.failure = failure;
        }

        @Override
        public String id() {
            return keys.id();
        }

        @Override
        public StoreResult<byte[]> sign(String keyReference, byte[] data) {
            throw failure;
        }

        @Override
        public StoreResult<String> publicKey(String keyReference) {
            return keys.publicKey(keyReference);
        }
    }

    /**
     * An in-memory signing key source over a generated Ed25519 key that signs a given number of times and refuses
     * every later call; its public key line is the OpenSSH form {@code ssh-ed25519 <base64>}.
     */
    static final class TestSigning implements SigningKeySource {

        private final KeyPair pair;
        private final AtomicInteger signatures;
        private final AtomicInteger signed = new AtomicInteger();

        TestSigning(int signatures) {
            try {
                this.pair = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
            } catch (GeneralSecurityException e) {
                throw new IllegalStateException("every Java platform from Java 15 on provides Ed25519", e);
            }
            this.signatures = new AtomicInteger(signatures);
        }

        /** Signs every later call, as a source that refused and is reachable again. */
        void allowEvery() {
            signatures.set(Integer.MAX_VALUE);
        }

        @Override
        public String id() {
            return "test";
        }

        @Override
        public StoreResult<byte[]> sign(String keyReference, byte[] data) {
            if (signed.incrementAndGet() > signatures.get()) {
                return StoreResult.of(StoreOutcome.REFUSED, "signing: refused");
            }
            try {
                var signature = Signature.getInstance("Ed25519");
                signature.initSign(pair.getPrivate());
                signature.update(data);
                return StoreResult.ok(signature.sign());
            } catch (GeneralSecurityException e) {
                throw new IllegalStateException("Ed25519 signing with a generated key", e);
            }
        }

        @Override
        public StoreResult<String> publicKey(String keyReference) {
            byte[] encoded = pair.getPublic().getEncoded();
            // the X.509 SubjectPublicKeyInfo of an Ed25519 key ends with the 32 key bytes (RFC 8410, section 4)
            byte[] key = Arrays.copyOfRange(encoded, encoded.length - 32, encoded.length);
            var blob = new ByteArrayOutputStream();
            writeString(blob, "ssh-ed25519".getBytes(StandardCharsets.US_ASCII));
            writeString(blob, key);
            return StoreResult.ok("ssh-ed25519 " + Base64.getEncoder().encodeToString(blob.toByteArray()));
        }

        private static void writeString(ByteArrayOutputStream out, byte[] value) {
            out.writeBytes(ByteBuffer.allocate(Integer.BYTES).putInt(value.length).array());
            out.writeBytes(value);
        }
    }
}
