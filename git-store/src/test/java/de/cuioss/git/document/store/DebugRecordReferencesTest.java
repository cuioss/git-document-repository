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
package de.cuioss.git.document.store;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.Period;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.logging.Level;
import java.util.logging.LogRecord;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.core.InCoreWriter;
import de.cuioss.git.document.core.ReferenceUpdater;
import de.cuioss.git.document.core.RemotePolicy;
import de.cuioss.git.document.store.DocumentCollection.Kind;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.TestLoggerFactory;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import org.eclipse.jgit.internal.storage.file.FileRepository;
import org.eclipse.jgit.lib.CommitBuilder;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.RefStorageFormat;
import org.eclipse.jgit.lib.RefUpdate;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.lib.TreeFormatter;
import org.eclipse.jgit.storage.file.FileRepositoryBuilder;
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.api.io.TempDir;

/**
 * The debug records of the write path name the alias of the repository and the outcome or the class of an exception,
 * never a reference that carries a document: not the working or collection branch, not a version reference, not a draft
 * reference, each of which names the document id, and a draft reference also the pseudonym (GDR-NFR-3). Seven paths
 * are driven, each once: a finalize that loses its lease and one that only completes its version reference, a save
 * that loses its lease and one whose step throws, a draft write that loses its draft, an expiry that keeps a draft
 * changed meanwhile, and a listener whose new commits cannot be read. Every lost lease uses the
 * {@link RecordingLeasePause} that never sleeps.
 * <p>
 * The test covers these seven paths only. A debug record of {@code git-store} on any other path, and any record a path
 * writes only under an input the test does not supply, is not checked here; the test is no sweep of every debug record
 * of the module. Only the debug records of {@code git-store} are inspected: the catalogued INFO and WARN records and the
 * result details name a reference by the specification's contract. Names, ids, pseudonyms, paths and contents are
 * generated; the outcomes are the specified vocabulary.
 */
@EnableGeneratorController
@EnableTestLogger(rootLevel = TestLogLevel.DEBUG)
@DisplayName("Debug records name the alias, never a document reference (GDR-NFR-3)")
class DebugRecordReferencesTest {

    /** The attempts of every writer: enough for one lost lease. */
    private static final int ATTEMPTS = 3;

    /** The package whose debug records are inspected. */
    private static final String STORE_PACKAGE = "de.cuioss.git.document.store";

    @TempDir
    Path temp;

    /** The person directory of the writers, which knows the pseudonym of every caller the test creates. */
    private final TestPersonDirectory persons = new TestPersonDirectory();

    private static String word() {
        return Generators.strings("abcdefghijklmnopqrstuvwxyz", 8, 16).next();
    }

    private static String pseudonym() {
        return Generators.strings("abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789", 16, 24).next();
    }

    private static byte[] content() {
        return Generators.letterStrings(24, 48).next().getBytes(StandardCharsets.UTF_8);
    }

    private static Instant time() {
        return Instant.ofEpochSecond(Generators.integers(1_000_000_000, 1_500_000_000).next());
    }

    private static <V> V value(StoreResult<V> result) {
        assertTrue(result.isOk(), () -> "accepted: " + result.detail());
        return Objects.requireNonNull(result.value(), "a success carries its value");
    }

    private static DocumentKey key() {
        var collection = value(DocumentCollection.of("c" + word(), Kind.PER_DOCUMENT));
        return value(DocumentKey.of(collection, Ulid.next()));
    }

    private static StoreConfiguration configuration() {
        Map<String, Object> tree = new LinkedHashMap<>();
        tree.put("save", Map.of("max-attempts", ATTEMPTS));
        tree.put("drafts", Map.of("expiry", Period.ofDays(Generators.integers(1, 90).next()).toString()));
        tree.put("fetch", Map.of("interval", Duration.ofMinutes(Generators.integers(1, 60).next()).toString()));
        tree.put("signing", Map.of("key", word()));
        return value(StoreConfiguration.from(tree, RemotePolicy.localOnly()));
    }

    private static List<GitTreeEdit> put() {
        return List.of(new GitTreeEdit.Put(word(), content()));
    }

    /** Writes a commit with one generated file at the committer time onto a reference, forced, without a reflog. */
    private static ObjectId commit(Repository repository, String ref, Instant when, ObjectId... parents) {
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            var tree = new TreeFormatter();
            tree.append(word(), FileMode.REGULAR_FILE, inserter.insert(Constants.OBJ_BLOB, content()));
            var commit = new CommitBuilder();
            var ident = new PersonIdent(pseudonym(), "", when, ZoneOffset.UTC);
            commit.setTreeId(inserter.insert(tree));
            commit.setParentIds(parents);
            commit.setAuthor(ident);
            commit.setCommitter(ident);
            commit.setMessage(word());
            var id = inserter.insert(commit);
            inserter.flush();
            RefUpdate update = repository.updateRef(ref);
            update.setNewObjectId(id);
            update.setForceUpdate(true);
            update.disableRefLog();
            var result = update.update();
            assertTrue(result == RefUpdate.Result.NEW || result == RefUpdate.Result.FORCED
                    || result == RefUpdate.Result.FAST_FORWARD, () -> "the fixture reference is written: " + result);
            return id;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Creates an empty bare repository and returns its git directory. */
    private Path bareRepository() throws IOException {
        var gitDir = temp.resolve(word() + ".git");
        try (Repository created = new FileRepositoryBuilder().setGitDir(gitDir.toFile()).setBare()
                     .setRefStorageFormat(RefStorageFormat.FILES).build()) {
            created.create(true);
        }
        return gitDir;
    }

    /** Every text a captured debug record of {@code git-store} carries: its message and its parameters. */
    private static List<String> debugTexts() {
        List<String> texts = new ArrayList<>();
        for (LogRecord logRecord : TestLoggerFactory.getTestHandler().getRecords()) {
            String logger = logRecord.getLoggerName();
            if (logger == null || !logger.startsWith(STORE_PACKAGE) || !Level.FINE.equals(logRecord.getLevel())) {
                continue;
            }
            texts.add(String.valueOf(logRecord.getMessage()));
            Object[] parameters = logRecord.getParameters();
            if (parameters != null) {
                for (Object parameter : parameters) {
                    texts.add(String.valueOf(parameter));
                }
            }
        }
        return texts;
    }

    /** Asserts that the debug records name the alias and none of the document-bearing values. */
    private static void assertAliasOnly(String alias, List<String> documentValues) {
        List<String> texts = debugTexts();
        List<Executable> checks = new ArrayList<>();
        checks.add(() -> assertFalse(texts.isEmpty(), "the path wrote debug records"));
        checks.add(() -> assertTrue(texts.stream().anyMatch(text -> text.contains(alias)),
                "a debug record names the alias"));
        for (String documentValue : documentValues) {
            checks.add(() -> assertTrue(texts.stream().noneMatch(text -> text.contains(documentValue)),
                    "no debug record names a document id, a document reference or a pseudonym"));
        }
        assertAll(checks);
    }

    /** The document id, its collection-qualified form, its working branch and the pseudonym. */
    private static List<String> documentValues(DocumentKey key, Author author) {
        return List.of(key.id(), key.collection().name() + "/" + key.id(), StoreReferences.target(key),
                author.pseudonym());
    }

    /** A writer over a local remote with the transport double and a pause between lost leases that never sleeps. */
    private record Fixture(StoreWriter writer, String alias, ScriptedRepositoryOperations operations,
    RecordingLeasePause pause) implements AutoCloseable {

        @Override
        public void close() {
            writer.close();
        }
    }

    private Fixture open(LocalRemote remote) {
        var alias = word();
        var storeRepository = new StoreRepository(alias, remote.uri().toString(), word(), null);
        var operations = new ScriptedRepositoryOperations();
        var pause = RecordingLeasePause.recording();
        var user = new TechnicalUser(word(), null, new UsernamePasswordCredentialsProvider(word(), word()));
        var writer = value(CloneOpening.writer(new CloneOpening.Arguments(storeRepository,
                        temp.resolve(word() + ".git"), user, configuration(), List.of(), operations,
                        Clock.fixed(time(), ZoneOffset.UTC), pause),
                new StoreProviders(TestKeys.ed25519().source(), persons, null)));
        return new Fixture(writer, alias, operations, pause);
    }

    @Test
    @DisplayName("a finalize that loses its lease of main names the alias, not the branch or the version reference")
    void finalizeLosingItsLease(@Remote LocalRemote remote) throws Exception {
        commit(remote.repository(), StoreReferences.MAIN, time());
        var key = key();
        BranchHoldTest.commit(remote.repository(), StoreReferences.target(key), time(), null,
                Map.of(InputFixture.below(key, word()), word()));
        var author = Author.of(pseudonym());

        try (var fixture = open(remote)) {
            fixture.operations().failPushTo(StoreReferences.MAIN, GitOutcome.LEASE_REFUSED);

            var finalized = fixture.writer().finalizeVersion(persons.caller(author), Attestation.empty(), key);

            assertAll(
                    () -> assertTrue(finalized.isOk(), () -> "finalized on the second attempt: " + finalized.detail()),
                    () -> assertEquals(List.of(1), fixture.pause().calls(), "one lost lease"),
                    () -> assertAliasOnly(fixture.alias(), documentValues(key, author)));
        }
    }

    @Test
    @DisplayName("a finalize that only completes its version reference names the alias, not the reference")
    void finalizeCompletingItsVersionReference(@Remote LocalRemote remote) throws Exception {
        commit(remote.repository(), StoreReferences.MAIN, time());
        var key = key();
        BranchHoldTest.commit(remote.repository(), StoreReferences.target(key), time(), null,
                Map.of(InputFixture.below(key, word()), word()));
        var author = Author.of(pseudonym());

        try (var fixture = open(remote)) {
            fixture.operations().failPushTo(StoreReferences.version(key, 1), GitOutcome.REJECTED);
            var incomplete = fixture.writer().finalizeVersion(persons.caller(author), Attestation.empty(), key);

            var completed = fixture.writer().finalizeVersion(persons.caller(author), Attestation.empty(), key);

            assertAll(
                    () -> assertEquals(StoreOutcome.INCOMPLETE, incomplete.outcome(), "the version reference was not pushed"),
                    () -> assertEquals(StoreReferences.version(key, 1), value(completed).reference(),
                            "the second finalize completes the version reference of the first"),
                    () -> assertAliasOnly(fixture.alias(), documentValues(key, author)));
        }
    }

    @Test
    @DisplayName("a save that loses its lease names the alias, not the target branch")
    void saveLosingItsLease(@Remote LocalRemote remote) {
        var key = key();
        commit(remote.repository(), StoreReferences.target(key), time());
        var author = Author.of(pseudonym());

        try (var fixture = open(remote)) {
            value(fixture.writer().draft(persons.caller(author), key, put(), word()));
            fixture.operations().failPushTo(StoreReferences.target(key), GitOutcome.LEASE_REFUSED);

            var saved = fixture.writer().save(persons.caller(author), Attestation.empty(), key, Map.of(), word());

            assertAll(
                    () -> assertInstanceOf(SaveResult.Saved.class, saved, "saved on the second attempt"),
                    () -> assertEquals(List.of(1), fixture.pause().calls(), "one lost lease"),
                    () -> assertAliasOnly(fixture.alias(), documentValues(key, author)));
        }
    }

    @Test
    @DisplayName("a save whose step throws propagates; the debug records up to it name the alias, not the branch")
    void saveWithThrowingStep(@Remote LocalRemote remote) {
        var key = key();
        commit(remote.repository(), StoreReferences.target(key), time());
        var author = Author.of(pseudonym());

        try (var fixture = open(remote)) {
            value(fixture.writer().draft(persons.caller(author), key, put(), word()));
            // the first attempt loses its lease, which writes debug records; the step of the second attempt throws
            fixture.operations().failPushTo(StoreReferences.target(key), GitOutcome.LEASE_REFUSED);
            var writer = fixture.writer();
            var caller = persons.caller(author);
            var thrown = new IllegalStateException(word());
            int[] calls = new int[1];
            var attestation = Attestation.empty();
            Map<String, String> expectedBlobIds = Map.of();
            var message = word();
            SaveStep step = attempt -> {
                calls[0]++;
                if (calls[0] > 1) {
                    throw thrown;
                }
                return new SaveStep.Edits(List.of());
            };

            var failure = assertThrows(IllegalStateException.class,
                    () -> writer.save(caller, attestation, key, expectedBlobIds, message, step),
                    "the exception of the step is not caught");

            assertAll(
                    () -> assertSame(thrown, failure, "the same exception"),
                    () -> assertEquals(2, calls[0], "the step threw on the second attempt"),
                    () -> assertAliasOnly(fixture.alias(), documentValues(key, author)));
        }
    }

    @Test
    @DisplayName("a draft write that loses its draft names the alias, not the draft reference")
    void draftWriteLosingItsDraft() throws Exception {
        var gitDir = bareRepository();
        var alias = word();
        var author = Author.of(pseudonym());
        var key = key();
        var draftRef = value(StoreReferences.draft(author.pseudonym(), key));

        try (Repository repository = new FileRepositoryBuilder().setGitDir(gitDir.toFile()).setMustExist(true)
                     .build()) {
            commit(repository, StoreReferences.MAIN, time());
            value(drafts(alias, repository, Clock.fixed(time(), ZoneOffset.UTC)).write(author, key, put(), word()));
            var clock = new DeletingClock(repository, draftRef, time());

            var written = drafts(alias, repository, clock).write(author, key, put(), word());

            assertAll(
                    () -> assertTrue(written.isOk(), () -> "written on the next attempt: " + written.detail()),
                    () -> assertTrue(clock.deleted(), "the draft was deleted beneath the write"),
                    () -> assertAliasOnly(alias, List.of(key.id(), draftRef, author.pseudonym())));
        }
    }

    private static DraftReferences drafts(String alias, Repository repository, Clock clock) {
        var identities = new CommitIdentities(configuration().commit(),
                new TechnicalUser(word(), null, new UsernamePasswordCredentialsProvider(word(), word())));
        return new DraftReferences(alias, repository, new ReferenceUpdater(new InCoreWriter()), identities, clock,
                ATTEMPTS);
    }

    @Test
    @DisplayName("an expiry that keeps a draft changed meanwhile names the alias, not the draft reference")
    void expiryKeepingAChangedDraft() throws Exception {
        var gitDir = bareRepository();
        var alias = word();
        var author = Author.of(pseudonym());
        var key = key();
        var draftRef = value(StoreReferences.draft(author.pseudonym(), key));
        var draftAt = time();
        var now = draftAt.plus(Duration.ofDays(2));
        try (Repository writer = new FileRepositoryBuilder().setGitDir(gitDir.toFile()).setMustExist(true)
                     .build()) {
            commit(writer, draftRef, draftAt);
        }

        try (var repository = new MovingRepository(gitDir.toFile(), draftRef, now)) {
            var expired = new DraftExpiry(alias, repository, RepositoryGuard.of(gitDir),
                    new ReferenceUpdater(new InCoreWriter()), Period.ofDays(1), ATTEMPTS,
                    new Uploads(alias, repository, RepositoryGuard.of(gitDir), Clock.systemUTC(), 1)).expire(now);

            Ref kept = repository.exactRef(draftRef);
            assertAll(
                    () -> assertEquals(List.of(), value(expired).deleted(), "no draft deleted"),
                    () -> assertEquals(repository.movedTo(), Objects.requireNonNull(kept, "kept").getObjectId(),
                            "the changed draft is kept"),
                    () -> assertAliasOnly(alias, List.of(key.id(), draftRef, author.pseudonym())));
        }
    }

    @Test
    @DisplayName("a listener whose new commits cannot be read names the alias, not the branch")
    void listenerReadFailure() throws Exception {
        var gitDir = bareRepository();
        var alias = word();
        var key = key();
        var branch = StoreReferences.target(key);
        List<String> delivered = new ArrayList<>();

        try (Repository repository = new FileRepositoryBuilder().setGitDir(gitDir.toFile()).setMustExist(true)
                     .build()) {
            var tip = commit(repository, branch, time());
            // a commit id the clone does not hold: the walk to it fails on the read
            var missing = new ObjectInserter.Formatter().idFor(Constants.OBJ_COMMIT, content());
            var dispatch = new ListenerDispatch(alias, repository);

            try (var _ = dispatch.subscribe(branch, (name, commitId) -> delivered.add(commitId))) {
                dispatch.moved(List.of(StoreEvents.Update.pushed(branch, tip.name(), missing.name())));
            }

            assertAll(
                    () -> assertEquals(List.of(), delivered, "nothing is delivered"),
                    () -> assertAliasOnly(alias, List.of(key.id(), branch)));
        }
    }

    /**
     * A clock that deletes a reference on its first reading while the reference exists: another writer deleting the
     * draft between the draft write's read of it and its compare-and-swap.
     */
    private static final class DeletingClock extends Clock {

        private final Repository repository;
        private final String deleted;
        private final Instant now;
        private boolean done;

        DeletingClock(Repository repository, String deleted, Instant now) {
            this.repository = repository;
            this.deleted = deleted;
            this.now = now;
        }

        boolean deleted() {
            return done;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            throw new UnsupportedOperationException("the fixture clock stays in UTC");
        }

        @Override
        public Instant instant() {
            try {
                if (!done && repository.exactRef(deleted) != null) {
                    RefUpdate delete = repository.updateRef(deleted);
                    delete.setForceUpdate(true);
                    delete.disableRefLog();
                    assertEquals(RefUpdate.Result.FORCED, delete.delete(), "the fixture deletes the draft");
                    done = true;
                }
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            return now;
        }
    }

    /**
     * A repository whose first detached update of one reference is preceded by another writer moving that reference
     * onto a new commit, so the compare-and-delete of the expiry meets a draft changed meanwhile.
     */
    private static final class MovingRepository extends FileRepository {

        private final String moved;
        private final Instant when;
        private @Nullable ObjectId movedTo;

        MovingRepository(File gitDir, String moved, Instant when) throws IOException {
            super(gitDir);
            this.moved = moved;
            this.when = when;
        }

        @Override
        public RefUpdate updateRef(String ref, boolean detach) throws IOException {
            if (detach && movedTo == null && moved.equals(ref)) {
                Ref current = Objects.requireNonNull(exactRef(ref), "the moved reference exists");
                movedTo = commit(this, ref, when, current.getObjectId());
            }
            return super.updateRef(ref, detach);
        }

        ObjectId movedTo() {
            return Objects.requireNonNull(movedTo, "the reference was moved");
        }
    }
}
