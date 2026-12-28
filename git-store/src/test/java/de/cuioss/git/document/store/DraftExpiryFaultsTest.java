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
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.Period;
import java.time.ZoneOffset;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.UnaryOperator;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.core.InCoreWriter;
import de.cuioss.git.document.core.JGitRepositoryOperations;
import de.cuioss.git.document.core.ReferenceUpdater;
import de.cuioss.git.document.core.RemotePolicy;
import de.cuioss.git.document.store.DocumentCollection.Kind;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.MalformedObjects;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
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
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The expiry of drafts of GDR-STORE-7 on a clone with a fault: a directory of references that cannot be listed, a commit
 * JGit cannot parse behind a branch, a draft that cannot be read, and a collection another process keeps from running.
 * The expiry destroys nothing it cannot see, one bad draft stops nobody, and the caller learns what was deleted however
 * the run ends.
 * <p>
 * Names, ids, pseudonyms, contents, periods and times are generated; the reference prefixes and the details are the
 * specified vocabulary and kept as literals.
 */
@EnableGeneratorController
@EnableTestLogger
@DisplayName("DraftExpiry on a clone with a fault (GDR-STORE-7)")
class DraftExpiryFaultsTest {

    private static final int ATTEMPTS = 3;

    private static final Attestation ATTESTATION = Attestation.empty();

    private static final StoreResult.Outcome FAILED = new StoreResult.PassedOn(GitOutcome.FAILED);

    /** A directory its owner may enter and write to, but not list. */
    private static final Set<PosixFilePermission> UNLISTABLE = EnumSet.of(PosixFilePermission.OWNER_WRITE,
            PosixFilePermission.OWNER_EXECUTE);

    @TempDir
    Path temp;

    private final TestPersonDirectory persons = new TestPersonDirectory();

    private static String word() {
        return Generators.strings("abcdefghijklmnopqrstuvwxyz", 6, 16).next();
    }

    private static byte[] content() {
        return Generators.letterStrings(32, 64).next().getBytes(StandardCharsets.UTF_8);
    }

    private static Instant time() {
        return Instant.ofEpochSecond(Generators.integers(1_000_000_000, 2_000_000_000).next());
    }

    private static Period expiry() {
        return Period.ofDays(Generators.integers(1, 90).next());
    }

    private static <V> V value(StoreResult<V> result) {
        assertTrue(result.isOk(), () -> "accepted: " + result.detail());
        return Objects.requireNonNull(result.value(), "a success carries its value");
    }

    private static DocumentKey key() {
        var collection = value(DocumentCollection.of("c" + word(), Kind.PER_DOCUMENT));
        return value(DocumentKey.of(collection, Ulid.next()));
    }

    private static StoreConfiguration configuration(Period expiry) {
        Map<String, Object> tree = new LinkedHashMap<>();
        tree.put("save", Map.of("max-attempts", Generators.integers(1, 10).next()));
        tree.put("drafts", Map.of("expiry", expiry.toString()));
        tree.put("fetch", Map.of("interval", Duration.ofMinutes(Generators.integers(1, 60).next()).toString()));
        tree.put("signing", Map.of("key", word()));
        return value(StoreConfiguration.from(tree, RemotePolicy.localOnly()));
    }

    /** Writes a commit with one file at the given committer time onto a reference, forced. */
    private static ObjectId commit(Repository repository, String ref, Instant when) throws IOException {
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            var tree = new TreeFormatter();
            tree.append(word(), FileMode.REGULAR_FILE, inserter.insert(Constants.OBJ_BLOB, content()));
            var commit = new CommitBuilder();
            var ident = new PersonIdent(word(), "", when, ZoneOffset.UTC);
            commit.setTreeId(inserter.insert(tree));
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
            assertTrue(result == RefUpdate.Result.NEW || result == RefUpdate.Result.FORCED,
                    () -> "the fixture reference " + ref + " is written: " + result);
            return id;
        }
    }

    /** Writes a loose reference as a file: a reference update of JGit parses the commit it points at. */
    private static void point(Path gitDir, String ref, ObjectId id) throws IOException {
        Path file = gitDir.resolve(ref);
        Files.createDirectories(file.getParent());
        Files.writeString(file, id.name() + "\n");
    }

    private static Repository openRepository(Path gitDir) throws IOException {
        return new FileRepositoryBuilder().setGitDir(gitDir.toFile()).setMustExist(true).build();
    }

    private Path bareRepository() throws IOException {
        var gitDir = temp.resolve(word() + ".git");
        try (Repository created = new FileRepositoryBuilder().setGitDir(gitDir.toFile()).setBare()
                     .setRefStorageFormat(RefStorageFormat.FILES).build()) {
            created.create(true);
        }
        return gitDir;
    }

    private static DraftExpiry expiryOf(Repository repository, Period expiry) {
        return new DraftExpiry(word(), repository, new RepositoryGuard(), new ReferenceUpdater(new InCoreWriter()),
                expiry, ATTEMPTS, new Uploads(word(), repository, new RepositoryGuard(), Clock.systemUTC(), 1));
    }

    private StoreWriter open(StoreRepository storeRepository, Path gitDir, StoreConfiguration configuration,
            Instant now) {
        var user = new TechnicalUser(word(), null, new UsernamePasswordCredentialsProvider(word(), word()));
        return value(StoreWriter.open(storeRepository, gitDir, user, configuration, List.of(),
                new StoreProviders(TestKeys.ed25519().source(), persons, null),
                new JGitRepositoryOperations(RemotePolicy.localOnly()), Clock.fixed(now, ZoneOffset.UTC)));
    }

    private static boolean has(Repository repository, ObjectId id) {
        try {
            return repository.getObjectDatabase().has(id);
        } catch (IOException e) {
            throw new IllegalStateException("the object database is readable", e);
        }
    }

    /**
     * The directory of the drafts of one user loses the right to be listed for one expiry. JGit 8.0.0
     * {@code RefDirectory.scanTree} takes a directory {@code File.list} answers {@code null} for as an empty one, so
     * without the check the draft in it counts as garbage: the expiry would answer {@code OK} and destroy its commit.
     */
    @Test
    @DisplayName("GDR-STORE-7: while a directory of drafts cannot be listed the expiry is FAILED and deletes nothing")
    void unlistableDirectoryEndsTheExpiryBeforeItDeletes(@Remote LocalRemote remote) throws Exception {
        expiryDeletesNothingItCannotSee(remote, Path::getParent, UNLISTABLE);
    }

    /**
     * The loose reference of a fresh draft loses the right to be read for one expiry. JGit 8.0.0
     * {@code RefDirectory.scanOne} takes a reference file whose read fails for no reference, so without the check
     * the draft counts as garbage as in the test above.
     */
    @Test
    @DisplayName("GDR-STORE-7: while a reference file cannot be read the expiry is FAILED and deletes nothing")
    void unreadableReferenceFileEndsTheExpiryBeforeItDeletes(@Remote LocalRemote remote) throws Exception {
        expiryDeletesNothingItCannotSee(remote, UnaryOperator.identity(), EnumSet.noneOf(PosixFilePermission.class));
    }

    /**
     * Runs one expiry while a place of the fresh draft's reference has the given rights only, beside a stale draft of
     * another user, and asserts that nothing is deleted and the fresh draft opens and saves afterwards.
     *
     * @param place  the place whose rights are taken, from the file of the fresh draft's reference
     * @param rights the rights the place has during the expiry
     */
    private void expiryDeletesNothingItCannotSee(LocalRemote remote, UnaryOperator<Path> place,
            Set<PosixFilePermission> rights) throws IOException {
        commit(remote.repository(), StoreReferences.MAIN, time());
        var expiry = expiry();
        var configuration = configuration(expiry);
        var storeRepository = new StoreRepository(word(), remote.uri().toString(), word(), null);
        var gitDir = temp.resolve(word() + ".git");
        var staleAt = time();
        var now = staleAt.atOffset(ZoneOffset.UTC).plus(expiry).toInstant();
        var staleCaller = persons.caller("a" + word());
        var staleKey = key();
        var freshPseudonym = "z" + word();
        var freshCaller = persons.caller(freshPseudonym);
        var freshKey = key();
        var freshRef = value(StoreReferences.draft(freshPseudonym, freshKey));
        var path = freshKey.collection().name() + "/" + freshKey.id() + "/" + word();

        try (var staleWriter = open(storeRepository, gitDir, configuration, staleAt)) {
            value(staleWriter.draft(staleCaller, staleKey, List.of(new GitTreeEdit.Put(word(), content())), word()));
        }
        try (var writer = open(storeRepository, gitDir, configuration, now)) {
            var freshCommit = value(writer.draft(freshCaller, freshKey, List.of(new GitTreeEdit.Put(path, content())),
                    word()));
            List<String> before;
            try (Repository clone = openRepository(gitDir)) {
                before = clone.getRefDatabase().getRefs().stream().map(Ref::getName).sorted().toList();
            }
            Path target = place.apply(gitDir.resolve(freshRef));
            assumeTrue(Files.getFileStore(target).supportsFileAttributeView("posix"),
                    "the file system knows no rights of a file");
            var given = Files.getPosixFilePermissions(target);
            StoreResult<ExpiryReport> result;
            Files.setPosixFilePermissions(target, rights);
            try {
                assumeFalse(Files.isReadable(target), "the account reads without the right");
                result = writer.expireDrafts(now);
            } finally {
                Files.setPosixFilePermissions(target, given);
            }

            try (Repository clone = openRepository(gitDir)) {
                var after = clone.getRefDatabase().getRefs().stream().map(Ref::getName).sorted().toList();
                var drafts = writer.draftFinder().find(DraftQuery.of(freshPseudonym));
                var saved = writer.save(freshCaller, ATTESTATION, freshKey, Map.of(), word());
                assertAll(
                        () -> assertEquals(FAILED, result.outcome(), "the expiry fails: " + result),
                        () -> assertEquals("refs/: AccessDeniedException", result.detail(),
                                "the detail names the prefix and the class only"),
                        () -> assertEquals(before, after, "no reference is deleted"),
                        () -> assertTrue(before.contains(freshRef), "the fresh draft is among them"),
                        () -> assertTrue(has(clone, ObjectId.fromString(freshCommit)), "its commit is kept"),
                        () -> assertTrue(drafts.isOk(), () -> "the draft opens afterwards: " + drafts.detail()),
                        () -> assertInstanceOf(SaveResult.Saved.class, saved, "and saves"));
            }
        }
        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                GitStoreLogMessages.WARN.REFERENCES_NOT_LISTED.resolveIdentifierString());
    }

    /**
     * A branch of the clone on a commit that ends after its tree line: JGit 8.0.0 {@code RevCommit.parseCanonical}
     * raises an {@code ArrayIndexOutOfBoundsException} for it, which {@code GarbageCollectCommand} does not wrap.
     */
    @Test
    @DisplayName("GDR-STORE-7: a commit JGit cannot parse ends the collection as FAILED, at every run, no exception")
    void unparsableCommitEndsTheCollectionAsFailed() throws Exception {
        var gitDir = bareRepository();
        try (Repository writer = openRepository(gitDir)) {
            var malformed = MalformedObjects.endsAfterTreeLineCommit(writer, MalformedObjects.emptyTree(writer));
            MalformedObjects.writeLooseRef(writer, Constants.R_HEADS + word(), malformed);
        }

        try (Repository repository = openRepository(gitDir)) {
            var run = expiryOf(repository, expiry());

            var first = assertDoesNotThrow(() -> run.expire(time()), "the first run throws nothing");
            var second = assertDoesNotThrow(() -> run.expire(time()), "the second run throws nothing");

            assertAll(
                    () -> assertEquals(FAILED, first.outcome(), "the first run fails: " + first),
                    () -> assertEquals("gc: CorruptObjectException", first.detail(), "naming the class only"),
                    () -> assertEquals(first, second, "the second run ends the same way"));
        }
        LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                GitStoreLogMessages.WARN.GARBAGE_COLLECTION_FAILED.resolveIdentifierString());
    }

    @Test
    @DisplayName("GDR-STORE-7: an unreadable draft is kept and counted; the stale draft and upload after it are deleted")
    void unreadableDraftStopsNobody(@Remote LocalRemote remote) throws Exception {
        commit(remote.repository(), StoreReferences.MAIN, time());
        var expiry = expiry();
        var configuration = configuration(expiry);
        var storeRepository = new StoreRepository(word(), remote.uri().toString(), word(), null);
        var gitDir = temp.resolve(word() + ".git");
        var staleAt = time();
        var now = staleAt.atOffset(ZoneOffset.UTC).plus(expiry).toInstant();
        var unreadableRef = value(StoreReferences.draft("a" + word(), key()));
        var stalePseudonym = "z" + word();
        var staleKey = key();
        var staleRef = value(StoreReferences.draft(stalePseudonym, staleKey));
        var upload = content();

        try (var writer = open(storeRepository, gitDir, configuration, staleAt)) {
            value(writer.draft(persons.caller(stalePseudonym), staleKey,
                    List.of(new GitTreeEdit.Put(word(), content())), word()));
            value(writer.binaries().upload(new ByteArrayInputStream(upload), upload.length));
            ObjectId unreadable;
            try (Repository clone = openRepository(gitDir)) {
                unreadable = FixtureRefs.committerOutOfRangeCommit(clone, unreadableRef,
                        MalformedObjects.emptyTree(clone));
            }

            var result = writer.expireDrafts(now);

            try (Repository clone = openRepository(gitDir)) {
                assertAll(
                        () -> assertTrue(result.isOk(), () -> "the run deleted a draft: " + result),
                        () -> assertEquals(new ExpiryReport(List.of(staleRef), 1, Set.of()), result.value(),
                                "the stale draft is reported and the unreadable one counted"),
                        () -> assertNull(clone.exactRef(staleRef), "the stale draft of the other user is gone"),
                        () -> assertEquals(List.of(), clone.getRefDatabase().getRefsByPrefix(StoreReferences.UPLOADS),
                                "the stale upload is gone"),
                        () -> assertEquals(unreadable, Objects.requireNonNull(clone.exactRef(unreadableRef),
                                "the unreadable draft is kept").getObjectId(), "at its commit"));
            }
        }
        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                GitStoreLogMessages.WARN.DRAFTS_UNREADABLE.resolveIdentifierString());
    }

    @Test
    @DisplayName("GDR-STORE-7: a run that deleted a draft and could not collect names the draft and logs the number")
    void deletedDraftsAreReportedWhenTheCollectionIsSkipped() throws Exception {
        var gitDir = bareRepository();
        var expiry = expiry();
        var staleAt = time();
        var now = staleAt.atOffset(ZoneOffset.UTC).plus(expiry).toInstant();
        var draftRef = value(StoreReferences.draft(word(), key()));
        try (Repository writer = openRepository(gitDir)) {
            commit(writer, draftRef, staleAt);
        }
        Files.writeString(gitDir.resolve(DraftExpiry.GC_PID), word() + " " + word());

        try (Repository repository = openRepository(gitDir)) {
            var result = expiryOf(repository, expiry).expire(now);

            assertAll(
                    () -> assertTrue(result.isOk(), () -> "the run deleted a draft: " + result),
                    () -> assertEquals(new ExpiryReport(List.of(draftRef), 0, Set.of(ExpiryReport.Undone.COLLECTION)),
                            result.value(), "the caller reads the name of the draft and what is left undone"),
                    () -> assertNull(repository.exactRef(draftRef), "which is deleted"));
        }
        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.INFO,
                GitStoreLogMessages.INFO.DRAFTS_EXPIRED.resolveIdentifierString());
        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.INFO, ": 1 deleted");
        LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                GitStoreLogMessages.WARN.GARBAGE_COLLECTION_SKIPPED.resolveIdentifierString());
        assertTrue(Files.exists(gitDir.resolve(DraftExpiry.GC_PID)), "gc.pid is still held");
    }

    /**
     * The record of a save whose draft is gone stays locked: its delete loses on every attempt although the record
     * did not change, so the record stays and the run is not complete.
     */
    @Test
    @DisplayName("GDR-STORE-7: a record without a draft that stays locked is reported as left undone")
    void lockedOrphanedRecordIsLeftUndone() throws Exception {
        var gitDir = bareRepository();
        var orphan = StoreReferences.applied(value(StoreReferences.draft(word(), key())));
        ObjectId commit;
        try (Repository writer = openRepository(gitDir)) {
            commit = commit(writer, orphan, time());
        }
        Files.writeString(gitDir.resolve(orphan + Constants.LOCK_SUFFIX), "");

        try (Repository repository = openRepository(gitDir)) {
            var result = expiryOf(repository, expiry()).expire(time());

            assertAll(
                    () -> assertEquals(new StoreResult.PassedOn(GitOutcome.CONFLICT), result.outcome(),
                            "a run that left a record locked is no success: " + result),
                    () -> assertEquals("refs/applied/: locked, cleanup incomplete", result.detail(),
                            "the detail names the prefix and the rule, no draft"),
                    () -> assertEquals(commit, Objects.requireNonNull(repository.exactRef(orphan),
                            "the record is kept").getObjectId(), "at its commit"));
        }
    }

    /**
     * The commit of an unreadable draft ends after a tree line that names the commit of a stale draft of a later
     * name. JGit 8.0.0 enters the id of a tree line into the pool of its walk as a tree before the commit fails to
     * parse, so a walk shared by all drafts would read the later draft as no commit and keep it uncounted.
     */
    @Test
    @DisplayName("GDR-STORE-7: an unreadable draft whose tree line names a later draft does not hide that draft")
    void unreadableDraftNamingALaterDraftHidesNothing() throws Exception {
        var gitDir = bareRepository();
        var expiry = expiry();
        var staleAt = time();
        var now = staleAt.atOffset(ZoneOffset.UTC).plus(expiry).toInstant();
        var unreadableRef = value(StoreReferences.draft("a" + word(), key()));
        var staleRef = value(StoreReferences.draft("z" + word(), key()));
        try (Repository writer = openRepository(gitDir)) {
            var stale = commit(writer, staleRef, staleAt);
            point(gitDir, unreadableRef, MalformedObjects.endsAfterTreeLineCommit(writer, stale));
        }

        try (Repository repository = openRepository(gitDir)) {
            var result = expiryOf(repository, expiry).expire(now);

            assertAll(
                    () -> assertTrue(result.isOk(), () -> "the run deleted a draft: " + result),
                    () -> assertEquals(List.of(staleRef), Objects.requireNonNull(result.value()).deleted(),
                            "the stale draft is deleted"),
                    () -> assertEquals(1, Objects.requireNonNull(result.value()).unreadable(),
                            "and the unreadable one counted"));
        }
    }

    /**
     * A lock file appears beside a stale draft while the process runs: the delete loses on every attempt although
     * the draft did not change, so the draft stays and the run is not complete.
     */
    @Test
    @DisplayName("GDR-STORE-7: a stale draft that stays locked is reported as left undone")
    void lockedStaleDraftIsLeftUndone(@Remote LocalRemote remote) throws Exception {
        commit(remote.repository(), StoreReferences.MAIN, time());
        var expiry = expiry();
        var configuration = configuration(expiry);
        var storeRepository = new StoreRepository(word(), remote.uri().toString(), word(), null);
        var gitDir = temp.resolve(word() + ".git");
        var staleAt = time();
        var now = staleAt.atOffset(ZoneOffset.UTC).plus(expiry).toInstant();
        var pseudonym = word();
        var key = key();
        var draftRef = value(StoreReferences.draft(pseudonym, key));

        try (var staleWriter = open(storeRepository, gitDir, configuration, staleAt)) {
            value(staleWriter.draft(persons.caller(pseudonym), key, List.of(new GitTreeEdit.Put(word(), content())),
                    word()));
        }
        try (var writer = open(storeRepository, gitDir, configuration, now)) {
            Files.writeString(gitDir.resolve(draftRef + Constants.LOCK_SUFFIX), "");

            var result = writer.expireDrafts(now);

            try (Repository clone = openRepository(gitDir)) {
                assertAll(
                        () -> assertEquals(new StoreResult.PassedOn(GitOutcome.CONFLICT), result.outcome(),
                                "a run that deleted no draft and left one locked is no success: " + result),
                        () -> assertEquals("refs/drafts/: locked, cleanup incomplete", result.detail(),
                                "the detail names the prefix and the rule, no draft"),
                        () -> assertNotNull(clone.exactRef(draftRef), "the draft is kept"));
            }
        }
    }
}
