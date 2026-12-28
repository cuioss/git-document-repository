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
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.abort;
import static org.junit.jupiter.api.Assumptions.assumeFalse;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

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


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.core.JGitRepositoryOperations;
import de.cuioss.git.document.core.RemotePolicy;
import de.cuioss.git.document.store.DocumentCollection.Kind;
import de.cuioss.git.document.store.StoreWriter.ExpiryReport;
import de.cuioss.git.document.testing.LocalRemote;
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
import org.eclipse.jgit.lib.RefUpdate;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.lib.TreeFormatter;
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The lock files a process that ended left in a clone (GDR-STORE-26): the opening of the first writer of the clone in
 * the JVM removes them with a warning, so the branches move, the expiry runs and the draft is saved; a later opening
 * removes nothing. The files are made by hand, as the leftover of a killed process is: JGit 8.0.0 names the lock of a
 * reference after its file with {@code .lock} appended ({@code LockFile.getLockFile}).
 * <p>
 * A restart is a clone at a path no writer of this JVM has opened: the guard of a clone lives as long as the JVM, so
 * the test moves the clone to a new directory before it opens it again.
 */
@EnableGeneratorController
@EnableTestLogger
@DisplayName("Leftover lock files (GDR-STORE-26)")
class LeftoverLocksTest {

    private static final Attestation ATTESTATION = Attestation.empty();

    private static final String LOCK = ".lock";

    @TempDir
    Path temp;

    private final TestPersonDirectory persons = new TestPersonDirectory();

    private static String word() {
        return Generators.strings("abcdefghijklmnopqrstuvwxyz", 6, 16).next();
    }

    private static byte[] content() {
        return Generators.letterStrings(32, 64).next().getBytes(StandardCharsets.UTF_8);
    }

    private static <V> V value(StoreResult<V> result) {
        assertTrue(result.isOk(), () -> "accepted: " + result.detail());
        return Objects.requireNonNull(result.value(), "a success carries its value");
    }

    private static DocumentKey key() {
        var collection = value(DocumentCollection.of("c" + word(), Kind.PER_DOCUMENT));
        return value(DocumentKey.of(collection, Ulid.next()));
    }

    private static List<GitTreeEdit> put(DocumentKey key) {
        return List.of(new GitTreeEdit.Put(key.collection().name() + "/" + key.id() + "/" + word(), content()));
    }

    private static StoreConfiguration configuration() {
        Map<String, Object> tree = new LinkedHashMap<>();
        tree.put("save", Map.of("max-attempts", Generators.integers(1, 10).next()));
        tree.put("drafts", Map.of("expiry", Period.ofDays(Generators.integers(1, 90).next()).toString()));
        tree.put("fetch", Map.of("interval", Duration.ofMinutes(Generators.integers(1, 60).next()).toString()));
        tree.put("signing", Map.of("key", word()));
        return value(StoreConfiguration.from(tree, RemotePolicy.localOnly()));
    }

    /** Writes a commit with one file onto a reference of the remote, forced. */
    private static ObjectId commit(Repository repository, String ref, ObjectId... parents) throws IOException {
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            var tree = new TreeFormatter();
            tree.append(word(), FileMode.REGULAR_FILE, inserter.insert(Constants.OBJ_BLOB, content()));
            var commit = new CommitBuilder();
            var ident = new PersonIdent(word(), "");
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
        }
    }

    private StoreResult<StoreWriter> open(StoreRepository storeRepository, Path gitDir,
            StoreConfiguration configuration, Instant now) {
        var user = new TechnicalUser(word(), null, new UsernamePasswordCredentialsProvider(word(), word()));
        return StoreWriter.open(storeRepository, gitDir, user, configuration, List.of(),
                new StoreProviders(TestKeys.ed25519().source(), persons, null),
                new JGitRepositoryOperations(RemotePolicy.localOnly()), Clock.fixed(now, ZoneOffset.UTC));
    }

    /** Leaves an empty lock file beside a reference, or at a path of the git directory. */
    private static Path leave(Path gitDir, String name) throws IOException {
        Path lock = gitDir.resolve(name + LOCK);
        Files.createDirectories(lock.getParent());
        return Files.writeString(lock, "");
    }

    @Nested
    @DisplayName("Through the writer")
    class ThroughWriter {

        @Test
        @DisplayName("GDR-STORE-26: the first writer after a restart removes the lock files; saves and the expiry run")
        void firstWriterRemovesTheLeftovers(@Remote LocalRemote remote) throws Exception {
            var main = commit(remote.repository(), StoreReferences.MAIN);
            var movedKey = key();
            var branch = StoreReferences.target(movedKey);
            var before = commit(remote.repository(), branch, main);
            var configuration = configuration();
            var storeRepository = new StoreRepository(word(), remote.uri().toString(), word(), null);
            var killed = temp.resolve(word() + ".git");
            var now = Instant.now();
            var pseudonym = word();
            var caller = persons.caller(pseudonym);
            var draftKey = key();
            var draftRef = value(StoreReferences.draft(pseudonym, draftKey));
            var otherKey = key();

            try (var writer = value(open(storeRepository, killed, configuration, now))) {
                value(writer.draft(caller, draftKey, put(draftKey), word()));
            }
            // the remote moves the branch, so the next fetch has to move it in the clone
            var moved = commit(remote.repository(), branch, before);
            var restarted = temp.resolve(word() + ".git");
            Files.move(killed, restarted);
            var branchLock = leave(restarted, branch);
            var packedLock = leave(restarted, Constants.PACKED_REFS);
            var draftLock = leave(restarted, draftRef);

            try (var writer = value(open(storeRepository, restarted, configuration, now))) {
                value(writer.draft(caller, otherKey, put(otherKey), word()));
                var other = writer.save(caller, ATTESTATION, otherKey, Map.of(), word());
                var expired = writer.expireDrafts(now);
                var saved = writer.save(caller, ATTESTATION, draftKey, Map.of(), word());

                assertAll(
                        () -> assertFalse(Files.exists(branchLock), "the lock beside the branch is removed"),
                        () -> assertFalse(Files.exists(packedLock), "packed-refs.lock is removed"),
                        () -> assertFalse(Files.exists(draftLock), "the lock beside the draft is removed"),
                        () -> assertEquals(moved, Objects.requireNonNull(
                                        writer.repository().exactRef(branch), "the branch exists").getObjectId(),
                                "the branch moved to the tip of the remote"),
                        () -> assertInstanceOf(SaveResult.Saved.class, other, "another document is saved"),
                        () -> assertEquals(StoreResult.ok(new ExpiryReport(List.of(), 0, Set.of())), expired,
                                "the expiry runs and is complete"),
                        () -> assertInstanceOf(SaveResult.Saved.class, saved, "the draft is saved"));
            }
            LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                    GitStoreLogMessages.WARN.LEFTOVER_LOCKS_REMOVED.resolveIdentifierString());
            LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN, "refs/heads/");
            LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN, "refs/drafts/");
            LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN, LeftoverLocks.PACKED_REFS_LOCK);
            LogAsserts.assertNoLogMessagePresent(TestLogLevel.WARN, pseudonym);
        }

        @Test
        @DisplayName("GDR-STORE-26: a later opening in the same JVM removes nothing: the lock may belong to a writer")
        void laterOpeningRemovesNothing(@Remote LocalRemote remote) throws Exception {
            var main = commit(remote.repository(), StoreReferences.MAIN);
            var movedKey = key();
            var branch = StoreReferences.target(movedKey);
            var before = commit(remote.repository(), branch, main);
            var configuration = configuration();
            var storeRepository = new StoreRepository(word(), remote.uri().toString(), word(), null);
            var gitDir = temp.resolve(word() + ".git");
            var now = Instant.now();

            try (var first = value(open(storeRepository, gitDir, configuration, now))) {
                commit(remote.repository(), branch, before);
                var lock = leave(gitDir, branch);

                var fetched = first.fetch();
                var second = open(storeRepository, gitDir, configuration, now);

                assertAll(
                        () -> assertTrue(Files.exists(lock), "the lock file is kept"),
                        () -> assertEquals(new StoreResult.PassedOn(GitOutcome.FAILED), fetched.outcome(),
                                "the branch cannot be moved under the lock of another update"),
                        () -> assertEquals(new StoreResult.PassedOn(GitOutcome.FAILED), second.outcome(),
                                "nor by the opening of a second writer"),
                        () -> assertEquals(before, Objects.requireNonNull(first.repository().exactRef(branch),
                                "the branch exists").getObjectId(), "and stays where it was"));
            }
        }
    }

    @Nested
    @DisplayName("The search")
    class TheSearch {

        private Path gitDirectory() throws IOException {
            Path gitDir = temp.resolve(word() + ".git");
            Files.createDirectories(gitDir.resolve("refs").resolve("heads"));
            return gitDir;
        }

        @Test
        @DisplayName("GDR-STORE-26: only regular files ending in .lock are removed, counted by their place")
        void removesRegularLockFilesOnly() throws Exception {
            var gitDir = gitDirectory();
            var alias = word();
            var first = leave(gitDir, "refs/heads/" + word() + "/" + word());
            var second = leave(gitDir, "refs/heads/" + word());
            var top = leave(gitDir, "refs/" + word());
            var reference = Files.writeString(gitDir.resolve("refs/heads/" + word()), word());
            var directory = Files.createDirectories(gitDir.resolve("refs/heads/" + word() + LOCK));
            var outside = leave(gitDir, "config");
            var gcPid = Files.writeString(gitDir.resolve(DraftExpiry.GC_PID), word());

            LeftoverLocks.remove(alias, gitDir);

            assertAll(
                    () -> assertFalse(Files.exists(first), "a lock below a directory of branches is removed"),
                    () -> assertFalse(Files.exists(second), "a lock beside a branch is removed"),
                    () -> assertFalse(Files.exists(top), "a lock directly below refs/ is removed"),
                    () -> assertTrue(Files.exists(reference), "a reference is kept"),
                    () -> assertTrue(Files.isDirectory(directory), "a directory of that ending is kept"),
                    () -> assertTrue(Files.exists(outside), "config.lock is not covered"),
                    () -> assertTrue(Files.exists(gcPid), "gc.pid is not covered"));
            LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                    "Removed 2 leftover lock files of repository " + alias + ": refs/heads/");
            LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                    "Removed 1 leftover lock files of repository " + alias + ": refs/");
        }

        @Test
        @DisplayName("GDR-STORE-26: a symbolic link is neither removed nor followed")
        void keepsSymbolicLinks() throws Exception {
            var gitDir = gitDirectory();
            var elsewhere = Files.createDirectories(temp.resolve(word()));
            var target = Files.writeString(elsewhere.resolve(word() + LOCK), "");
            Path fileLink = gitDir.resolve("refs/heads/" + word() + LOCK);
            Path directoryLink = gitDir.resolve("refs/" + word());
            Path packedLink = gitDir.resolve(LeftoverLocks.PACKED_REFS_LOCK);
            try {
                Files.createSymbolicLink(fileLink, target);
                Files.createSymbolicLink(directoryLink, elsewhere);
                Files.createSymbolicLink(packedLink, target);
            } catch (UnsupportedOperationException | IOException e) {
                abort("the file system makes no symbolic link: " + e.getClass().getSimpleName());
            }

            LeftoverLocks.remove(word(), gitDir);

            assertAll(
                    () -> assertTrue(Files.isSymbolicLink(fileLink), "a link of that ending is kept"),
                    () -> assertTrue(Files.isSymbolicLink(packedLink), "a link at packed-refs.lock is kept"),
                    () -> assertTrue(Files.isSymbolicLink(directoryLink), "a link to a directory is kept"),
                    () -> assertTrue(Files.exists(target), "the file behind a linked directory is kept"));
            LogAsserts.assertNoLogMessagePresent(TestLogLevel.WARN,
                    GitStoreLogMessages.WARN.LEFTOVER_LOCKS_REMOVED.resolveIdentifierString());
        }

        @Test
        @DisplayName("GDR-STORE-26: a git directory without refs/ and without a lock file logs nothing")
        void nothingToRemove() throws Exception {
            var gitDir = Files.createDirectories(temp.resolve(word() + ".git"));

            LeftoverLocks.remove(word(), gitDir);

            LogAsserts.assertNoLogMessagePresent(TestLogLevel.WARN, "leftover lock files");
        }

        @Test
        @DisplayName("GDR-STORE-26: a directory that cannot be listed is logged by class; the other locks are removed")
        void goesOnAfterADirectoryItCannotList() throws Exception {
            var gitDir = gitDirectory();
            var alias = word();
            var closed = Files.createDirectories(gitDir.resolve("refs/drafts/" + word()));
            var hidden = leave(gitDir, "refs/drafts/" + closed.getFileName() + "/" + word());
            var open = leave(gitDir, "refs/heads/" + word());
            assumeTrue(Files.getFileStore(closed).supportsFileAttributeView("posix"),
                    "the file system knows no rights of a directory");
            var rights = Files.getPosixFilePermissions(closed);
            Files.setPosixFilePermissions(closed, EnumSet.of(PosixFilePermission.OWNER_WRITE,
                    PosixFilePermission.OWNER_EXECUTE));
            try {
                assumeFalse(Files.isReadable(closed), "the account lists a directory without the right");

                LeftoverLocks.remove(alias, gitDir);
            } finally {
                Files.setPosixFilePermissions(closed, rights);
            }

            assertAll(
                    () -> assertTrue(Files.exists(hidden), "the lock in the closed directory stays"),
                    () -> assertFalse(Files.exists(open), "the lock elsewhere is removed"));
            LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                    "Could not remove the leftover lock files of repository " + alias + ": AccessDeniedException");
            LogAsserts.assertNoLogMessagePresent(TestLogLevel.WARN, temp.toString());
        }
    }
}
