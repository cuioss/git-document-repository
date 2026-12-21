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
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.Period;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicInteger;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.core.JGitRepositoryOperations;
import de.cuioss.git.document.core.RemotePolicy;
import de.cuioss.git.document.core.RepositoryOperations;
import de.cuioss.git.document.store.DocumentCollection.Kind;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.eclipse.jgit.errors.ConfigInvalidException;
import org.eclipse.jgit.lib.CommitBuilder;
import org.eclipse.jgit.lib.Config;
import org.eclipse.jgit.lib.ConfigConstants;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.RefUpdate;
import org.eclipse.jgit.lib.RefStorageFormat;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.lib.TreeFormatter;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.storage.file.FileBasedConfig;
import org.eclipse.jgit.storage.file.FileRepositoryBuilder;
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider;
import org.eclipse.jgit.treewalk.TreeWalk;
import org.eclipse.jgit.util.FS;
import org.eclipse.jgit.util.SystemReader;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Binary content of GDR-STORE-27 against a {@code git-testing} local remote: an upload streamed into the clone and
 * kept by a local-only reference {@code refs/uploads/<ulid>}, the handle consumed by a draft or a step of a save as a
 * put by blob id, the reference deleted by the consumer, and the content opened as a stream at the tip of the target
 * branch, at a commit and at a version. A put by blob id among a caller's edits, a handle of another writer and a
 * consumed one are {@link StoreOutcome#MALFORMED}, nothing written.
 * <p>
 * Names, ids, pseudonyms, paths and contents are generated; the configuration keys, the reference prefixes and the
 * details are the specified vocabulary and kept as literals. Every content is larger than the 64 KiB from which
 * {@code git-core} opens a blob stored whole as a stream.
 */
@EnableGeneratorController
@DisplayName("StoreWriter binaries (GDR-STORE-27)")
class BinariesTest {

    private static final Attestation ATTESTATION = Attestation.empty();

    @TempDir
    Path temp;

    private final TestPersonDirectory persons = new TestPersonDirectory();

    private static String word() {
        return Generators.strings("abcdefghijklmnopqrstuvwxyz", 6, 16).next();
    }

    private static String pseudonym() {
        return Generators.strings("abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789-", 8, 24).next();
    }

    /** A content above the 64 KiB stream-file threshold of a read. */
    private static byte[] binary() {
        return Generators.letterStrings(70_000, 90_000).next().getBytes(StandardCharsets.UTF_8);
    }

    private static <V> V value(StoreResult<V> result) {
        assertTrue(result.isOk(), () -> "accepted: " + result.detail());
        return Objects.requireNonNull(result.value(), "a success carries its value");
    }

    private static DocumentKey key() {
        var collection = value(DocumentCollection.of("c" + word(), Kind.PER_DOCUMENT));
        return value(DocumentKey.of(collection, Ulid.next()));
    }

    /** A path of a file below the directory of the document. */
    private static String pathOf(DocumentKey key) {
        return key.collection().name() + "/" + key.id() + "/" + word() + ".bin";
    }

    private static StoreConfiguration configuration(int maxAttempts) {
        Map<String, Object> tree = new LinkedHashMap<>();
        tree.put("save", Map.of("max-attempts", maxAttempts));
        tree.put("drafts", Map.of("expiry", Period.ofDays(Generators.integers(1, 90).next()).toString()));
        tree.put("fetch", Map.of("interval", Duration.ofMinutes(Generators.integers(1, 60).next()).toString()));
        tree.put("signing", Map.of("key", word()));
        return value(StoreConfiguration.from(tree, RemotePolicy.localOnly()));
    }

    private static ObjectId blobId(byte[] content) {
        try (ObjectInserter.Formatter formatter = new ObjectInserter.Formatter()) {
            return formatter.idFor(Constants.OBJ_BLOB, content);
        }
    }

    /** Writes a root commit with one generated file onto {@code main} of a repository. */
    private static void startMain(Repository repository) throws IOException {
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            var tree = new TreeFormatter();
            tree.append(word(), FileMode.REGULAR_FILE,
                    inserter.insert(Constants.OBJ_BLOB, word().getBytes(StandardCharsets.UTF_8)));
            var commit = new CommitBuilder();
            var ident = new PersonIdent(pseudonym(), "");
            commit.setTreeId(inserter.insert(tree));
            commit.setAuthor(ident);
            commit.setCommitter(ident);
            commit.setMessage(word());
            var id = inserter.insert(commit);
            inserter.flush();
            RefUpdate update = repository.updateRef(StoreReferences.MAIN);
            update.setNewObjectId(id);
            assertEquals(RefUpdate.Result.NEW, update.update(), "the fixture writes main");
        }
    }

    /** Creates a branch of a repository at the tip of its {@code main}. */
    private static void createBranch(Repository repository, String branch) {
        try {
            RefUpdate update = repository.updateRef(branch);
            update.setNewObjectId(repository.resolve(StoreReferences.MAIN));
            assertEquals(RefUpdate.Result.NEW, update.update(), "the fixture creates the branch");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The writer under test with its clone directory. */
    private record Fixture(StoreWriter writer, Path gitDir) implements AutoCloseable {

        Repository openClone() throws IOException {
            return new FileRepositoryBuilder().setGitDir(gitDir.toFile()).setMustExist(true).build();
        }

        List<String> uploadReferences() throws IOException {
            try (Repository clone = openClone()) {
                return clone.getRefDatabase().getRefsByPrefix(StoreReferences.UPLOADS).stream()
                        .map(Ref::getName).toList();
            }
        }

        boolean holdsDraft(String pseudonym, DocumentKey key) throws IOException {
            try (Repository clone = openClone()) {
                return clone.exactRef(value(StoreReferences.draft(pseudonym, key))) != null;
            }
        }

        ObjectId blobAt(String commitId, String path) throws IOException {
            try (Repository clone = openClone(); RevWalk walk = new RevWalk(clone);
                 TreeWalk found = TreeWalk.forPath(clone, path,
                         walk.parseCommit(ObjectId.fromString(commitId)).getTree())) {
                return Objects.requireNonNull(found, "the path exists on the commit").getObjectId(0).copy();
            }
        }

        @Override
        public void close() {
            writer.close();
        }
    }

    private Fixture open(LocalRemote remote) {
        return open(remote, Generators.integers(1, 10).next());
    }

    private Fixture open(LocalRemote remote, int maxAttempts) {
        return open(remote, temp.resolve(word() + ".git"), TestKeys.ed25519().source(), maxAttempts);
    }

    private Fixture open(LocalRemote remote, Path gitDir, SigningKeySource source, int maxAttempts) {
        return open(remote, gitDir, source, maxAttempts, new JGitRepositoryOperations(RemotePolicy.localOnly()));
    }

    private Fixture open(LocalRemote remote, Path gitDir, SigningKeySource source, int maxAttempts,
            RepositoryOperations operations) {
        var storeRepository = new StoreRepository(word(), remote.uri().toString(), word(), null);
        var user = new TechnicalUser(word(), null, new UsernamePasswordCredentialsProvider(word(), word()));
        var writer = value(StoreWriter.open(storeRepository, gitDir, user, configuration(maxAttempts), List.of(),
                new StoreProviders(source, persons, null), operations, Clock.fixed(Instant.now(), ZoneOffset.UTC)));
        return new Fixture(writer, gitDir);
    }

    /** Takes the lock file JGit's {@code RefDirectory} takes to update a loose reference, as another process would. */
    private static void lockReference(Path gitDir, String refName) throws IOException {
        Files.writeString(gitDir.resolve(refName + ".lock"), "");
    }

    /** The core configuration a clone holds in its own file, without the user or system configuration. */
    private static FileBasedConfig ownConfiguration(Path gitDir) throws IOException, ConfigInvalidException {
        var config = new FileBasedConfig(gitDir.resolve(Constants.CONFIG).toFile(), FS.DETECTED);
        config.load();
        return config;
    }

    /** A signing key source that refuses every call while it is told to and otherwise signs with a test key. */
    private static final class Refusing implements SigningKeySource {

        private final SigningKeySource signing = TestKeys.ed25519().source();
        private volatile boolean refusing;

        @Override
        public String id() {
            return signing.id();
        }

        @Override
        public StoreResult<byte[]> sign(String keyReference, byte[] data) {
            return refusing ? StoreResult.of(StoreOutcome.UNAVAILABLE, word()) : signing.sign(keyReference, data);
        }

        @Override
        public StoreResult<String> publicKey(String keyReference) {
            return refusing ? StoreResult.of(StoreOutcome.UNAVAILABLE, word())
                    : signing.publicKey(keyReference);
        }
    }

    /** A user configuration read from a file, installed as JGit's system reader for one test. */
    private static final class UserConfiguration extends SystemReader.Delegate implements AutoCloseable {

        private final SystemReader previous;
        private final File file;

        private UserConfiguration(SystemReader previous, File file) {
            super(previous);
            this.previous = previous;
            this.file = file;
        }

        static UserConfiguration install(File file) {
            var reader = new UserConfiguration(SystemReader.getInstance(), file);
            SystemReader.setInstance(reader);
            return reader;
        }

        @Override
        public FileBasedConfig openUserConfig(Config parent, FS fs) {
            return new FileBasedConfig(parent, file, fs);
        }

        @Override
        public void close() {
            SystemReader.setInstance(previous);
        }
    }

    private static BinaryRef upload(StoreWriter writer, byte[] content) {
        return value(writer.binaries().upload(new ByteArrayInputStream(content), content.length));
    }

    private static byte[] read(StoreResult<BinaryContent> opened) throws IOException {
        try (BinaryContent content = value(opened)) {
            var target = new ByteArrayOutputStream();
            content.transferTo(target);
            return target.toByteArray();
        }
    }

    @Nested
    @DisplayName("Upload and open")
    class UploadAndOpen {

        @Test
        @DisplayName("GDR-STORE-27: an upload saved through a draft is opened at the tip, the commit and the version")
        void roundTripAtTipCommitAndVersion(@Remote LocalRemote remote) throws Exception {
            startMain(remote.repository());
            var key = key();
            var path = pathOf(key);
            var content = binary();
            var caller = persons.caller(pseudonym());

            try (var fixture = open(remote)) {
                var writer = fixture.writer();
                var handle = upload(writer, content);
                value(writer.binaries().draft(caller, key, List.of(), Map.of(path, handle), word()));
                var saved = assertInstanceOf(SaveResult.Saved.class,
                        writer.save(caller, ATTESTATION, key, Map.of(), word()), "the draft is saved");
                var version = value(writer.finalizeVersion(caller, ATTESTATION, key));

                try (BinaryContent atTip = value(writer.binaries().open(key, path, StoreReferences.target(key)))) {
                    assertAll(
                            () -> assertEquals(content.length, handle.size(), "the handle carries the size"),
                            () -> assertEquals(blobId(content).name(), atTip.id(), "the id is the blob id"),
                            () -> assertEquals(content.length, atTip.size(), "the size of the blob"),
                            () -> assertArrayEquals(content, atTip.stream().readAllBytes(), "the content at the tip"),
                            () -> assertArrayEquals(content, read(writer.binaries().open(key, path, saved.commitId())),
                                    "the content at the commit"),
                            () -> assertArrayEquals(content, read(writer.binaries().open(key, path, version.reference())),
                                    "the content at the version"),
                            () -> assertEquals(blobId(content), fixture.blobAt(saved.commitId(), path),
                                    "the save commit references the uploaded blob"));
                }
            }
        }

        @Test
        @DisplayName("GDR-STORE-27: a closed content refuses every read, whether it was streamed or held in memory")
        void closedContentRefusesReads(@Remote LocalRemote remote) throws Exception {
            startMain(remote.repository());
            var key = key();
            var streamed = pathOf(key);
            var held = pathOf(key);
            var caller = persons.caller(pseudonym());

            try (var fixture = open(remote)) {
                var writer = fixture.writer();
                String draftCommit = value(writer.binaries().draft(caller, key,
                        List.of(new GitTreeEdit.Put(held, word().getBytes(StandardCharsets.UTF_8))),
                        Map.of(streamed, upload(writer, binary())), word()));

                for (String path : List.of(streamed, held)) {
                    BinaryContent content = value(writer.binaries().open(key, path, draftCommit));
                    content.stream().readNBytes(1);
                    content.close();

                    assertAll(
                            () -> assertThrows(IOException.class, () -> content.stream().read(), "read"),
                            () -> assertThrows(IOException.class,
                                    () -> content.transferTo(new ByteArrayOutputStream()), "transferTo"));
                    content.close();
                }
            }
        }

        @Test
        @DisplayName("GDR-STORE-27: an upload is kept by a local reference until the draft that consumes it is written")
        void uploadReferenceLivesUntilConsumed(@Remote LocalRemote remote) throws Exception {
            startMain(remote.repository());
            var key = key();
            var caller = persons.caller(pseudonym());

            try (var fixture = open(remote)) {
                var handle = upload(fixture.writer(), binary());
                List<String> afterUpload = fixture.uploadReferences();
                value(fixture.writer().binaries().draft(caller, key, List.of(), Map.of(pathOf(key), handle), word()));
                assertInstanceOf(SaveResult.Saved.class,
                        fixture.writer().save(caller, ATTESTATION, key, Map.of(), word()), "the draft is saved");

                assertAll(
                        () -> assertEquals(1, afterUpload.size(), "one upload reference"),
                        () -> assertTrue(afterUpload.getFirst().startsWith(StoreReferences.UPLOADS),
                                "below refs/uploads/"),
                        () -> assertTrue(Ulid.isValid(afterUpload.getFirst()
                                .substring(StoreReferences.UPLOADS.length())), "named by a ULID"),
                        () -> assertEquals(List.of(), fixture.uploadReferences(), "deleted by the draft"),
                        () -> assertEquals(List.of(), remote.repository().getRefDatabase()
                                .getRefsByPrefix(StoreReferences.UPLOADS), "never pushed"),
                        () -> assertFalse(handle.toString().contains(afterUpload.getFirst()
                                .substring(StoreReferences.UPLOADS.length())), "the handle renders no reference"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-27: a stream that differs from its declared length is refused, nothing referenced")
        void lengthMismatchIsRefused(@Remote LocalRemote remote) {
            var content = binary();

            try (var fixture = open(remote)) {
                var binaries = fixture.writer().binaries();
                var shorter = binaries.upload(new ByteArrayInputStream(content), content.length + 1L);
                var longer = binaries.upload(new ByteArrayInputStream(content), content.length - 1L);
                var negative = binaries.upload(new ByteArrayInputStream(content), -1);

                assertAll(
                        () -> assertEquals(new StoreResult.PassedOn(GitOutcome.REFUSED_BY_POLICY), shorter.outcome(),
                                "a shorter stream"),
                        () -> assertEquals(new StoreResult.PassedOn(GitOutcome.REFUSED_BY_POLICY), longer.outcome(),
                                "a longer stream"),
                        () -> assertEquals(new StoreResult.PassedOn(GitOutcome.REFUSED_BY_POLICY), negative.outcome(),
                                "a negative length"),
                        () -> assertEquals(List.of(), fixture.uploadReferences(), "no upload reference"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-27: the clone bounds its delta search to 1 MiB in its own configuration")
        void deltaSearchIsBoundedPerClone(@Remote LocalRemote remote) throws Exception {
            try (var fixture = open(remote); Repository clone = fixture.openClone()) {
                assertEquals(Uploads.DELTA_BOUND_BYTES, clone.getConfig().getInt(ConfigConstants.CONFIG_CORE_SECTION,
                        ConfigConstants.CONFIG_KEY_BIGFILE_THRESHOLD, -1), "core.bigFileThreshold of the clone");
            }
        }

        @Test
        @DisplayName("GDR-STORE-27: open refuses a path of another document, an unknown at and a missing file")
        void openRefusals(@Remote LocalRemote remote) throws Exception {
            startMain(remote.repository());
            var key = key();
            var other = key();

            try (var fixture = open(remote)) {
                var writer = fixture.writer();
                var foreignPath = writer.binaries().open(key, pathOf(other), StoreReferences.MAIN);
                var unknownAt = writer.binaries().open(key, pathOf(key), StoreReferences.MAIN);
                var missing = writer.binaries().open(key, pathOf(key), StoreReferences.target(key));

                assertAll(
                        () -> assertEquals(StoreOutcome.MALFORMED, foreignPath.outcome(), "a path of another document"),
                        () -> assertEquals(CloneWrites.OPEN_PATH, foreignPath.detail(), "naming the field"),
                        () -> assertEquals(StoreOutcome.MALFORMED, unknownAt.outcome(), "main is no at of open"),
                        () -> assertEquals(CloneWrites.OPEN_AT, unknownAt.detail(), "naming the field"),
                        () -> assertEquals(new StoreResult.PassedOn(GitOutcome.NOT_FOUND), missing.outcome(),
                                "no target branch"),
                        () -> assertEquals(CloneWrites.OPEN_NOT_FOUND, missing.detail(), "no path in the detail"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-27: open takes only the exact reference of a version, never one that leads elsewhere")
        void openTakesOnlyAnExactVersionReference(@Remote LocalRemote remote) throws Exception {
            startMain(remote.repository());
            var key = key();
            var path = pathOf(key);
            var caller = persons.caller(pseudonym());
            var otherPseudonym = pseudonym();
            var other = persons.caller(otherPseudonym);

            try (var fixture = open(remote)) {
                var writer = fixture.writer();
                value(writer.draft(caller, key, List.of(new GitTreeEdit.Put(key.collection().name() + "/" + key.id()
                        + ".json", word().getBytes(StandardCharsets.UTF_8))), word()));
                assertInstanceOf(SaveResult.Saved.class, writer.save(caller, ATTESTATION, key, Map.of(), word()),
                        "the draft is saved");
                var version = value(writer.finalizeVersion(caller, ATTESTATION, key));
                // the other user's unpublished draft holds a file the version does not
                value(writer.binaries().draft(other, key, List.of(), Map.of(path, upload(writer, binary())), word()));
                String draftReference = value(StoreReferences.draft(otherPseudonym, key));
                String traversal = StoreReferences.versions(key) + "../../../"
                        + draftReference.substring("refs/".length());

                var throughVersions = writer.binaries().open(key, path, traversal);
                var trailing = writer.binaries().open(key, path, version.reference() + "/" + word());
                var noNumber = writer.binaries().open(key, path, StoreReferences.versions(key) + word());

                assertAll(
                        () -> assertTrue(fixture.holdsDraft(otherPseudonym, key), "the other draft exists"),
                        () -> assertEquals(StoreOutcome.MALFORMED, throughVersions.outcome(),
                                "a traversal below the versions is no version"),
                        () -> assertEquals(CloneWrites.OPEN_AT, throughVersions.detail(), "naming the field"),
                        () -> assertEquals(StoreOutcome.MALFORMED, trailing.outcome(),
                                "a segment after the version is no version"),
                        () -> assertEquals(CloneWrites.OPEN_AT, trailing.detail(), "naming the field"),
                        () -> assertEquals(StoreOutcome.MALFORMED, noNumber.outcome(),
                                "a segment without a number is no version"),
                        () -> assertEquals(CloneWrites.OPEN_AT, noNumber.detail(), "naming the field"));
            }
        }
    }

    @Nested
    @DisplayName("Refused handles and edits")
    class Refusals {

        @Test
        @DisplayName("GDR-STORE-27: a handle another writer issued is MALFORMED, nothing written")
        void foreignHandleIsRefused(@Remote LocalRemote remote) throws Exception {
            startMain(remote.repository());
            var key = key();
            var pseudonym = pseudonym();
            var caller = persons.caller(pseudonym);

            try (var fixture = open(remote); var other = open(remote)) {
                var foreign = upload(other.writer(), binary());

                var result = fixture.writer().binaries().draft(caller, key, List.of(), Map.of(pathOf(key), foreign), word());

                assertAll(
                        () -> assertEquals(StoreOutcome.MALFORMED, result.outcome(), "another writer's handle"),
                        () -> assertEquals(Uploads.FOREIGN, result.detail(), "naming the field"),
                        () -> assertFalse(fixture.holdsDraft(pseudonym, key), "no draft written"),
                        () -> assertEquals(1, other.uploadReferences().size(), "the upload of the other is kept"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-27: a consumed handle is MALFORMED, nothing written")
        void consumedHandleIsRefused(@Remote LocalRemote remote) throws Exception {
            startMain(remote.repository());
            var key = key();
            var second = key();
            var pseudonym = pseudonym();
            var caller = persons.caller(pseudonym);

            try (var fixture = open(remote)) {
                var handle = upload(fixture.writer(), binary());
                value(fixture.writer().binaries().draft(caller, key, List.of(), Map.of(pathOf(key), handle), word()));

                var again = fixture.writer().binaries().newDraft(caller, second, List.of(), Map.of(pathOf(second), handle),
                        word());

                assertAll(
                        () -> assertEquals(StoreOutcome.MALFORMED, again.outcome(), "the handle was consumed"),
                        () -> assertEquals(Uploads.CONSUMED, again.detail(), "naming the field"),
                        () -> assertFalse(fixture.holdsDraft(pseudonym, second), "no draft written"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-27: a put by blob id is refused by draft and newDraft, nothing written")
        void rawPutBlobIsRefusedByDrafts(@Remote LocalRemote remote) throws Exception {
            startMain(remote.repository());
            var key = key();
            var pseudonym = pseudonym();
            var caller = persons.caller(pseudonym);
            List<GitTreeEdit> raw = List.of(new GitTreeEdit.PutBlob(pathOf(key), blobId(binary()).name()));

            try (var fixture = open(remote)) {
                var drafted = fixture.writer().draft(caller, key, raw, word());
                var created = fixture.writer().newDraft(caller, key, raw, word());

                assertAll(
                        () -> assertEquals(StoreOutcome.MALFORMED, drafted.outcome(), "refused by draft"),
                        () -> assertEquals(Uploads.RAW_BLOB, drafted.detail(), "naming the field"),
                        () -> assertEquals(StoreOutcome.MALFORMED, created.outcome(), "refused by newDraft"),
                        () -> assertEquals(Uploads.RAW_BLOB, created.detail(), "naming the field"),
                        () -> assertFalse(fixture.holdsDraft(pseudonym, key), "no draft written"));
            }
        }
    }

    @Nested
    @DisplayName("Binaries of a save step")
    class StepBinaries {

        @Test
        @DisplayName("GDR-STORE-27: a step's binary is saved by its blob id and its upload reference deleted after "
                + "the push")
        void stepBinaryIsSaved(@Remote LocalRemote remote) throws Exception {
            startMain(remote.repository());
            var key = key();
            var path = pathOf(key);
            var content = binary();
            var caller = persons.caller(pseudonym());

            try (var fixture = open(remote)) {
                var writer = fixture.writer();
                value(writer.draft(caller, key, List.of(new GitTreeEdit.Put(key.collection().name() + "/" + key.id()
                        + ".json", word().getBytes(StandardCharsets.UTF_8))), word()));
                var handle = upload(writer, content);

                var saved = assertInstanceOf(SaveResult.Saved.class, writer.save(caller, ATTESTATION, key, Map.of(),
                        word(), attempt -> new SaveStep.Edits(List.of(), Map.of(path, handle))), "saved");

                assertAll(
                        () -> assertEquals(blobId(content), fixture.blobAt(saved.commitId(), path),
                                "the save commit references the uploaded blob"),
                        () -> assertEquals(List.of(), fixture.uploadReferences(), "the upload reference is deleted"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-27: a handle a running save holds is MALFORMED for another call, then consumed once")
        void handleOfARunningSaveIsRefused(@Remote LocalRemote remote) throws Exception {
            startMain(remote.repository());
            var key = key();
            var second = key();
            var path = pathOf(key);
            var content = binary();
            var caller = persons.caller(pseudonym());
            var otherPseudonym = pseudonym();
            var other = persons.caller(otherPseudonym);

            try (var fixture = open(remote, Generators.integers(2, 10).next())) {
                var writer = fixture.writer();
                value(writer.draft(caller, key, List.of(new GitTreeEdit.Put(key.collection().name() + "/" + key.id()
                        + ".json", word().getBytes(StandardCharsets.UTF_8))), word()));
                var handle = upload(writer, content);
                var attempts = new AtomicInteger();
                var concurrent = new ArrayList<StoreResult<String>>();

                var saved = assertInstanceOf(SaveResult.Saved.class, writer.save(caller, ATTESTATION, key, Map.of(),
                        word(), attempt -> {
                            if (attempts.incrementAndGet() == 1) {
                                // the target appears on the remote, so this attempt loses its lease
                                createBranch(remote.repository(), StoreReferences.target(key));
                            } else {
                                // the save holds the handle since its first attempt
                                concurrent.add(writer.binaries().draft(other, second, List.of(),
                                        Map.of(pathOf(second), handle), word()));
                            }
                            return new SaveStep.Edits(List.of(), Map.of(path, handle));
                        }), "saved");

                var after = writer.binaries().draft(other, second, List.of(), Map.of(pathOf(second), handle), word());

                assertAll(
                        () -> assertEquals(1, concurrent.size(), "the second attempt tried the handle"),
                        () -> assertEquals(StoreOutcome.MALFORMED, concurrent.getFirst().outcome(), "refused"),
                        () -> assertEquals(Uploads.IN_USE, concurrent.getFirst().detail(), "naming the field"),
                        () -> assertEquals(blobId(content), fixture.blobAt(saved.commitId(), path),
                                "the save consumed the handle"),
                        () -> assertEquals(Uploads.CONSUMED, after.detail(), "consumed once the save ended"),
                        () -> assertFalse(fixture.holdsDraft(otherPseudonym, second), "no draft written"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-27: a put by blob id among a step's edits ends the save as MALFORMED, nothing pushed")
        void rawPutBlobOfAStepIsRefused(@Remote LocalRemote remote) throws Exception {
            startMain(remote.repository());
            var key = key();
            var pseudonym = pseudonym();
            var caller = persons.caller(pseudonym);
            var raw = new GitTreeEdit.PutBlob(pathOf(key), blobId(binary()).name());

            try (var fixture = open(remote)) {
                var writer = fixture.writer();
                value(writer.draft(caller, key, List.of(new GitTreeEdit.Put(key.collection().name() + "/" + key.id()
                        + ".json", word().getBytes(StandardCharsets.UTF_8))), word()));

                var result = writer.save(caller, ATTESTATION, key, Map.of(), word(),
                        attempt -> new SaveStep.Edits(List.of(raw)));

                var notSaved = assertInstanceOf(SaveResult.NotSaved.class, result, "not saved");
                assertAll(
                        () -> assertEquals(StoreOutcome.MALFORMED, notSaved.outcome(), "refused"),
                        () -> assertEquals(Uploads.RAW_BLOB, notSaved.reason(), "naming the field"),
                        () -> assertNull(remote.repository().exactRef(StoreReferences.target(key)),
                                "nothing pushed"),
                        () -> assertTrue(fixture.holdsDraft(pseudonym, key), "the draft is kept"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-27: a step that names one path by an edit and a binary ends the save as MALFORMED, "
                + "nothing pushed")
        void stepPathNamedTwiceIsRefused(@Remote LocalRemote remote) throws Exception {
            startMain(remote.repository());
            var key = key();
            var path = pathOf(key);
            var pseudonym = pseudonym();
            var caller = persons.caller(pseudonym);
            var marker = word();
            List<GitTreeEdit> putAndDelete = List.of(new GitTreeEdit.Put(path,
                    marker.getBytes(StandardCharsets.UTF_8)), new GitTreeEdit.Delete(path));

            try (var fixture = open(remote)) {
                var writer = fixture.writer();
                value(writer.draft(caller, key, List.of(new GitTreeEdit.Put(key.collection().name() + "/" + key.id()
                        + ".json", word().getBytes(StandardCharsets.UTF_8))), word()));
                var handle = upload(writer, binary());

                for (GitTreeEdit edit : putAndDelete) {
                    var result = writer.save(caller, ATTESTATION, key, Map.of(), word(),
                            attempt -> new SaveStep.Edits(List.of(edit), Map.of(path, handle)));

                    var notSaved = assertInstanceOf(SaveResult.NotSaved.class, result, "not saved");
                    assertAll(
                            () -> assertEquals(StoreOutcome.MALFORMED, notSaved.outcome(), "refused"),
                            () -> assertEquals(Uploads.PATH_TWICE, notSaved.reason(), "naming the field"),
                            () -> assertFalse(notSaved.reason().contains(path), "no path in the detail"),
                            () -> assertNull(remote.repository().exactRef(StoreReferences.target(key)),
                                    "nothing pushed"),
                            () -> assertTrue(fixture.holdsDraft(pseudonym, key), "the draft is kept"),
                            () -> assertEquals(1, fixture.uploadReferences().size(), "the upload is kept"));
                }
            }
        }

        @Test
        @DisplayName("GDR-STORE-27: a step's binary at a path the draft changed replaces the draft's edit")
        void stepBinaryReplacesADraftEdit(@Remote LocalRemote remote) throws Exception {
            startMain(remote.repository());
            var key = key();
            var path = pathOf(key);
            var content = binary();
            var caller = persons.caller(pseudonym());

            try (var fixture = open(remote)) {
                var writer = fixture.writer();
                value(writer.draft(caller, key, List.of(new GitTreeEdit.Put(path,
                        word().getBytes(StandardCharsets.UTF_8))), word()));
                var handle = upload(writer, content);

                var saved = assertInstanceOf(SaveResult.Saved.class, writer.save(caller, ATTESTATION, key, Map.of(),
                        word(), attempt -> new SaveStep.Edits(List.of(), Map.of(path, handle))), "saved");

                assertEquals(blobId(content), fixture.blobAt(saved.commitId(), path),
                        "the step's binary replaces the draft's put");
            }
        }

        @Test
        @DisplayName("GDR-STORE-27: draft and newDraft refuse one path named by an edit and a binary, nothing written")
        void draftPathNamedTwiceIsRefused(@Remote LocalRemote remote) throws Exception {
            startMain(remote.repository());
            var key = key();
            var path = pathOf(key);
            var pseudonym = pseudonym();
            var caller = persons.caller(pseudonym);
            List<GitTreeEdit> put = List.of(new GitTreeEdit.Put(path, word().getBytes(StandardCharsets.UTF_8)));

            try (var fixture = open(remote)) {
                var writer = fixture.writer();
                var drafted = writer.binaries().draft(caller, key, put, Map.of(path, upload(writer, binary())), word());
                var created = writer.binaries().newDraft(caller, key, put, Map.of(path, upload(writer, binary())), word());

                assertAll(
                        () -> assertFalse(drafted.isOk(), "refused by draft"),
                        () -> assertFalse(created.isOk(), "refused by newDraft"),
                        () -> assertEquals("edits: duplicate path", drafted.detail(), "the commit writer's detail"),
                        () -> assertEquals("edits: duplicate path", created.detail(), "the commit writer's detail"),
                        () -> assertFalse(fixture.holdsDraft(pseudonym, key), "no draft written"),
                        () -> assertEquals(2, fixture.uploadReferences().size(), "both uploads are kept"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-27: a step's handle of another writer ends the save as MALFORMED, nothing pushed")
        void foreignHandleOfAStepIsRefused(@Remote LocalRemote remote) throws Exception {
            startMain(remote.repository());
            var key = key();
            var caller = persons.caller(pseudonym());

            try (var fixture = open(remote); var other = open(remote)) {
                var writer = fixture.writer();
                value(writer.draft(caller, key, List.of(new GitTreeEdit.Put(key.collection().name() + "/" + key.id()
                        + ".json", word().getBytes(StandardCharsets.UTF_8))), word()));
                var foreign = upload(other.writer(), binary());

                var result = writer.save(caller, ATTESTATION, key, Map.of(), word(),
                        attempt -> new SaveStep.Edits(List.of(), Map.of(pathOf(key), foreign)));

                var notSaved = assertInstanceOf(SaveResult.NotSaved.class, result, "not saved");
                assertAll(
                        () -> assertEquals(StoreOutcome.MALFORMED, notSaved.outcome(), "refused"),
                        () -> assertEquals(Uploads.FOREIGN, notSaved.reason(), "naming the field"),
                        () -> assertNull(remote.repository().exactRef(StoreReferences.target(key)),
                                "nothing pushed"));
            }
        }
    }

    @Nested
    @DisplayName("Consumption and the clone's delta bound")
    class ConsumptionAndBound {

        private String jsonOf(DocumentKey key) {
            return key.collection().name() + "/" + key.id() + ".json";
        }

        @Test
        @DisplayName("GDR-STORE-27: a clone whose core.bigFileThreshold cannot be parsed opens and is repaired")
        void unparsableThresholdIsRepaired(@Remote LocalRemote remote) throws Exception {
            var gitDir = temp.resolve(word() + ".git");
            open(remote, gitDir, TestKeys.ed25519().source(), 1).close();
            var config = ownConfiguration(gitDir);
            config.setString(ConfigConstants.CONFIG_CORE_SECTION, null, ConfigConstants.CONFIG_KEY_BIGFILE_THRESHOLD,
                    word());
            config.save();

            try (var fixture = open(remote, gitDir, TestKeys.ed25519().source(), 1)) {
                assertEquals(Uploads.DELTA_BOUND_BYTES, ownConfiguration(fixture.gitDir()).getInt(
                                ConfigConstants.CONFIG_CORE_SECTION, ConfigConstants.CONFIG_KEY_BIGFILE_THRESHOLD, -1),
                        "the bound is written again");
            }
        }

        @Test
        @DisplayName("GDR-STORE-27: a delta bound the clone only inherits is pinned in its own configuration")
        void inheritedBoundIsPinned(@Remote LocalRemote remote) throws Exception {
            var userFile = temp.resolve(word() + ".gitconfig");
            Files.writeString(userFile, "[core]\n\tbigFileThreshold = " + Uploads.DELTA_BOUND_BYTES + "\n");
            var gitDir = temp.resolve(word() + ".git");

            try (var user = UserConfiguration.install(userFile.toFile());
                 var fixture = open(remote, gitDir, TestKeys.ed25519().source(), 1)) {
                assertTrue(ownConfiguration(fixture.gitDir())
                        .getNames(ConfigConstants.CONFIG_CORE_SECTION, null, false)
                        .contains(ConfigConstants.CONFIG_KEY_BIGFILE_THRESHOLD), "the clone holds the bound itself");
            }
        }

        /**
         * Saves a draft whose step names one uploaded binary, with the push of the save scripted to the outcome, then
         * names the same handle in a draft of another document.
         *
         * @return the result of the save, the upload references after it, and the result of the later draft
         */
        private PushEnded saveWithPushEnding(LocalRemote remote, GitOutcome outcome) throws IOException {
            startMain(remote.repository());
            var key = key();
            var second = key();
            var caller = persons.caller(pseudonym());
            var operations = new ScriptedRepositoryOperations().failPush(outcome);

            try (var fixture = open(remote, temp.resolve(word() + ".git"), TestKeys.ed25519().source(), 1,
                         operations)) {
                var writer = fixture.writer();
                value(writer.draft(caller, key, List.of(new GitTreeEdit.Put(jsonOf(key),
                        word().getBytes(StandardCharsets.UTF_8))), word()));
                var handle = upload(writer, binary());

                var saved = writer.save(caller, ATTESTATION, key, Map.of(), word(),
                        attempt -> new SaveStep.Edits(List.of(), Map.of(pathOf(key), handle)));
                var references = fixture.uploadReferences();
                var again = writer.binaries().draft(caller, second, List.of(), Map.of(pathOf(second), handle),
                        word());
                return new PushEnded(saved, references, again, operations.pushes().size());
            }
        }

        /**
         * What a save with a scripted push left.
         *
         * @param saved      the result of the save
         * @param references the upload references after the save
         * @param again      the later draft that names the same handle
         * @param pushes     the pushes the save made
         */
        private record PushEnded(SaveResult saved, List<String> references, StoreResult<String> again, int pushes) {
        }

        @Test
        @DisplayName("GDR-STORE-27: a step's handle is refused after a push that FAILED, its reference is kept")
        void handleIsRetiredAfterAnAmbiguousPush(@Remote LocalRemote remote) throws Exception {
            var ended = saveWithPushEnding(remote, GitOutcome.FAILED);

            var notSaved = assertInstanceOf(SaveResult.NotSaved.class, ended.saved(), "not saved");
            assertAll(
                    () -> assertEquals(new StoreResult.PassedOn(GitOutcome.FAILED), notSaved.outcome(),
                            "the push failed"),
                    () -> assertEquals(1, ended.pushes(), "the push was tried once"),
                    () -> assertEquals(1, ended.references().size(), "the upload reference is kept"),
                    () -> assertEquals(StoreOutcome.MALFORMED, ended.again().outcome(), "the handle is refused"),
                    () -> assertEquals(Uploads.CONSUMED, ended.again().detail(), "as a consumed one"));
        }

        @Test
        @DisplayName("GDR-STORE-27: a step's handle is refused after a push that ended UNREACHABLE, its reference is "
                + "kept")
        void handleIsRetiredAfterAnUnreachablePush(@Remote LocalRemote remote) throws Exception {
            startMain(remote.repository());
            var key = key();
            var second = key();
            var caller = persons.caller(pseudonym());
            Path remoteDir = remote.repository().getDirectory().toPath();
            Path away = remoteDir.resolveSibling(remoteDir.getFileName() + "-" + word());
            // the remote is gone right before the real push of git-core, so its connection fails as a lost one would
            var operations = new ScriptedRepositoryOperations().beforeNextPush(() -> {
                try {
                    Files.move(remoteDir, away);
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            });

            try (var fixture = open(remote, temp.resolve(word() + ".git"), TestKeys.ed25519().source(), 1,
                         operations)) {
                var writer = fixture.writer();
                value(writer.draft(caller, key, List.of(new GitTreeEdit.Put(jsonOf(key),
                        word().getBytes(StandardCharsets.UTF_8))), word()));
                var handle = upload(writer, binary());
                SaveResult saved;
                try {
                    saved = writer.save(caller, ATTESTATION, key, Map.of(), word(),
                            attempt -> new SaveStep.Edits(List.of(), Map.of(pathOf(key), handle)));
                } finally {
                    if (Files.exists(away)) {
                        Files.move(away, remoteDir);
                    }
                }
                var references = fixture.uploadReferences();
                var again = writer.binaries().draft(caller, second, List.of(), Map.of(pathOf(second), handle),
                        word());

                var notSaved = assertInstanceOf(SaveResult.NotSaved.class, saved, "not saved");
                assertAll(
                        () -> assertEquals(new StoreResult.PassedOn(GitOutcome.UNREACHABLE), notSaved.outcome(),
                                "the push could not reach the remote"),
                        () -> assertEquals(1, operations.pushes().size(), "the push was tried once"),
                        () -> assertEquals(1, references.size(), "the upload reference is kept"),
                        () -> assertEquals(StoreOutcome.MALFORMED, again.outcome(), "the handle is refused"),
                        () -> assertEquals(Uploads.CONSUMED, again.detail(), "as a consumed one"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-27: a step's handle stays usable after a push whose lease was refused")
        void handleStaysUsableAfterALostLease(@Remote LocalRemote remote) throws Exception {
            var ended = saveWithPushEnding(remote, GitOutcome.LEASE_REFUSED);

            var notSaved = assertInstanceOf(SaveResult.NotSaved.class, ended.saved(), "not saved");
            assertAll(
                    () -> assertEquals(new StoreResult.PassedOn(GitOutcome.REJECTED), notSaved.outcome(),
                            "the only attempt lost its lease"),
                    () -> assertEquals(1, ended.references().size(), "the upload reference is kept"),
                    () -> assertTrue(ended.again().isOk(), () -> "the handle is usable: " + ended.again().detail()));
        }

        @Test
        @DisplayName("GDR-STORE-27: a step's handle stays usable after a push that was REJECTED")
        void handleStaysUsableAfterARejectedPush(@Remote LocalRemote remote) throws Exception {
            var ended = saveWithPushEnding(remote, GitOutcome.REJECTED);

            var notSaved = assertInstanceOf(SaveResult.NotSaved.class, ended.saved(), "not saved");
            assertAll(
                    () -> assertEquals(new StoreResult.PassedOn(GitOutcome.REJECTED), notSaved.outcome(),
                            "the push was rejected"),
                    () -> assertEquals(1, ended.references().size(), "the upload reference is kept"),
                    () -> assertTrue(ended.again().isOk(), () -> "the handle is usable: " + ended.again().detail()));
        }

        @Test
        @DisplayName("GDR-STORE-27: a handle a draft consumed stays consumed when its upload reference cannot be "
                + "deleted")
        void draftConsumesALockedUpload(@Remote LocalRemote remote) throws Exception {
            startMain(remote.repository());
            var key = key();
            var second = key();
            var caller = persons.caller(pseudonym());

            try (var fixture = open(remote)) {
                var writer = fixture.writer();
                var handle = upload(writer, binary());
                var reference = fixture.uploadReferences().getFirst();
                lockReference(fixture.gitDir(), reference);

                value(writer.binaries().draft(caller, key, List.of(), Map.of(pathOf(key), handle), word()));
                var again = writer.binaries().draft(caller, second, List.of(), Map.of(pathOf(second), handle), word());

                assertAll(
                        () -> assertEquals(List.of(reference), fixture.uploadReferences(), "the reference is kept"),
                        () -> assertEquals(StoreOutcome.MALFORMED, again.outcome(), "the handle was consumed"),
                        () -> assertEquals(Uploads.CONSUMED, again.detail(), "naming the field"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-27: a handle a save consumed stays consumed when its upload reference cannot be "
                + "deleted")
        void saveConsumesALockedUpload(@Remote LocalRemote remote) throws Exception {
            startMain(remote.repository());
            var key = key();
            var second = key();
            var caller = persons.caller(pseudonym());

            try (var fixture = open(remote)) {
                var writer = fixture.writer();
                value(writer.draft(caller, key, List.of(new GitTreeEdit.Put(jsonOf(key),
                        word().getBytes(StandardCharsets.UTF_8))), word()));
                var handle = upload(writer, binary());
                var reference = fixture.uploadReferences().getFirst();
                lockReference(fixture.gitDir(), reference);

                assertInstanceOf(SaveResult.Saved.class, writer.save(caller, ATTESTATION, key, Map.of(), word(),
                        attempt -> new SaveStep.Edits(List.of(), Map.of(pathOf(key), handle))), "saved");
                var again = writer.binaries().draft(caller, second, List.of(), Map.of(pathOf(second), handle), word());

                assertAll(
                        () -> assertEquals(List.of(reference), fixture.uploadReferences(), "the reference is kept"),
                        () -> assertEquals(StoreOutcome.MALFORMED, again.outcome(), "the handle was consumed"),
                        () -> assertEquals(Uploads.CONSUMED, again.detail(), "naming the field"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-27: a handle of a save that leaves the target as it is is consumed")
        void unchangedSaveConsumesTheHandle(@Remote LocalRemote remote) throws Exception {
            startMain(remote.repository());
            var key = key();
            var second = key();
            var path = pathOf(key);
            var content = binary();
            var caller = persons.caller(pseudonym());

            try (var fixture = open(remote)) {
                var writer = fixture.writer();
                value(writer.binaries().draft(caller, key, List.of(), Map.of(path, upload(writer, content)), word()));
                var first = assertInstanceOf(SaveResult.Saved.class,
                        writer.save(caller, ATTESTATION, key, Map.of(), word()), "the first save");
                // the draft changes the path, the step's binary puts back what the target holds
                value(writer.draft(caller, key, List.of(new GitTreeEdit.Put(path,
                        word().getBytes(StandardCharsets.UTF_8))), word()));
                var same = upload(writer, content);

                var unchanged = assertInstanceOf(SaveResult.Saved.class, writer.save(caller, ATTESTATION, key,
                                Map.of(), word(), attempt -> new SaveStep.Edits(List.of(), Map.of(path, same))),
                        "saved as it is");
                var again = writer.binaries().draft(caller, second, List.of(), Map.of(pathOf(second), same), word());

                assertAll(
                        () -> assertEquals(first.commitId(), unchanged.commitId(), "no commit written"),
                        () -> assertEquals(Uploads.CONSUMED, again.detail(), "the handle was consumed"),
                        () -> assertEquals(List.of(), fixture.uploadReferences(), "its reference is deleted"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-27: a handle of a save that ends NotSaved after its binaries were resolved stays usable")
        void notSavedLeavesTheHandleUsable(@Remote LocalRemote remote) throws Exception {
            startMain(remote.repository());
            var key = key();
            var path = pathOf(key);
            var content = binary();
            var caller = persons.caller(pseudonym());
            var source = new Refusing();

            try (var fixture = open(remote, temp.resolve(word() + ".git"), source, 1)) {
                var writer = fixture.writer();
                value(writer.draft(caller, key, List.of(new GitTreeEdit.Put(jsonOf(key),
                        word().getBytes(StandardCharsets.UTF_8))), word()));
                var handle = upload(writer, content);
                SaveStep step = attempt -> new SaveStep.Edits(List.of(), Map.of(path, handle));

                source.refusing = true;
                var refused = writer.save(caller, ATTESTATION, key, Map.of(), word(), step);
                source.refusing = false;
                var saved = writer.save(caller, ATTESTATION, key, Map.of(), word(), step);

                assertAll(
                        () -> assertInstanceOf(SaveResult.NotSaved.class, refused, "the source refused to sign"),
                        () -> assertEquals(blobId(content), fixture.blobAt(
                                        assertInstanceOf(SaveResult.Saved.class, saved, "saved").commitId(), path),
                                "the handle was usable for the next save"));
            }
        }
    }

    @Nested
    @DisplayName("Open content across the draft expiry")
    class AcrossExpiry {

        /** A content spread over many windows of the pack, so a read after the repack needs a window not yet read. */
        private static byte[] large() {
            return Generators.letterStrings(600_000, 700_000).next().getBytes(StandardCharsets.UTF_8);
        }

        /** Reads a first part of a content that is not its whole. */
        private static byte[] firstPart(BinaryContent content) throws IOException {
            return content.stream().readNBytes(Generators.integers(1, 8 * 1024).next());
        }

        private static byte[] concat(byte[] first, byte[] rest) {
            var joined = new ByteArrayOutputStream();
            joined.writeBytes(first);
            joined.writeBytes(rest);
            return joined.toByteArray();
        }

        @Test
        @DisplayName("GDR-STORE-27: an open content read across the repack of the draft expiry is read whole, by "
                + "stream and by transferTo")
        void readableAcrossRepack(@Remote LocalRemote remote) throws Exception {
            startMain(remote.repository());
            var key = key();
            var path = pathOf(key);
            var content = large();
            var caller = persons.caller(pseudonym());

            try (var fixture = open(remote)) {
                var writer = fixture.writer();
                value(writer.binaries().draft(caller, key, List.of(), Map.of(path, upload(writer, content)), word()));
                assertInstanceOf(SaveResult.Saved.class, writer.save(caller, ATTESTATION, key, Map.of(), word()),
                        "the draft is saved");

                try (BinaryContent byStream = value(writer.binaries().open(key, path, StoreReferences.target(key)));
                     BinaryContent byTransfer = value(writer.binaries().open(key, path, StoreReferences.target(key)))) {
                    byte[] streamed = firstPart(byStream);
                    byte[] transferred = firstPart(byTransfer);
                    value(writer.expireDrafts(Instant.now()));
                    var target = new ByteArrayOutputStream();
                    target.writeBytes(transferred);
                    long copied = byTransfer.transferTo(target);
                    byte[] restStreamed = byStream.stream().readAllBytes();

                    assertAll(
                            () -> assertArrayEquals(content, concat(streamed, restStreamed), "read whole by stream"),
                            () -> assertArrayEquals(content, target.toByteArray(), "read whole by transferTo"),
                            () -> assertEquals(content.length - transferred.length, copied, "the rest is copied"),
                            () -> assertEquals(content.length, byStream.size(), "the size is unchanged"),
                            () -> assertEquals(-1, byStream.stream().read(), "the stream is at its end"));
                }
            }
        }

        @Test
        @DisplayName("GDR-STORE-27: an open content no reference reaches after the expiry fails with an IOException, "
                + "never with wrong or short bytes")
        void prunedContentFails(@Remote LocalRemote remote) throws Exception {
            startMain(remote.repository());
            var key = key();
            var path = pathOf(key);
            var content = large();
            var caller = persons.caller(pseudonym());

            try (var fixture = open(remote)) {
                var writer = fixture.writer();
                String draftCommit = value(writer.binaries().draft(caller, key, List.of(), Map.of(path,
                        upload(writer, content)), word()));

                try (BinaryContent opened = value(writer.binaries().open(key, path, draftCommit))) {
                    byte[] first = firstPart(opened);
                    // every draft is older than this cutoff, so the draft and its blob are collected
                    value(writer.expireDrafts(Instant.now().plus(Duration.ofDays(400))));

                    var rest = new ByteArrayOutputStream();
                    assertThrows(IOException.class, () -> opened.transferTo(rest), "the rest cannot be read");
                    assertAll(
                            () -> assertTrue(first.length + rest.size() < content.length,
                                    "the content was not read whole"),
                            () -> assertArrayEquals(Arrays.copyOfRange(content, first.length,
                                    first.length + rest.size()), rest.toByteArray(), "what was read is right"));
                }
            }
        }
    }

    @Nested
    @DisplayName("The record of spent handles across the draft expiry")
    class SpentAcrossExpiry {

        /**
         * A retired handle with the uploads that issued it and the time of its upload.
         *
         * @param uploads  the uploads of the clone
         * @param handle   the retired handle
         * @param uploaded the time of the upload, the time of its reference
         */
        private record Retired(Uploads uploads, BinaryRef handle, Instant uploaded) {
        }

        private Repository bareClone() throws IOException {
            Repository repository = new FileRepositoryBuilder().setGitDir(temp.resolve(word() + ".git").toFile())
                    .setRefStorageFormat(RefStorageFormat.FILES).build();
            repository.create(true);
            return repository;
        }

        /** Uploads a content and retires its handle, as a save whose push may have been published does. */
        private Retired retired(Repository repository) {
            Instant uploaded = Instant.now();
            var uploads = new Uploads(word(), repository, new RepositoryGuard(),
                    Clock.fixed(uploaded, ZoneOffset.UTC), 1L << 24);
            byte[] content = binary();
            var handle = value(uploads.upload(new ByteArrayInputStream(content), content.length, 1L << 24,
                    BinaryCheck.none()));
            try (var claims = uploads.claims()) {
                uploads.retire(value(uploads.resolve(Map.of(word() + ".bin", handle), claims)).consumed());
            }
            return new Retired(uploads, handle, uploaded);
        }

        private StoreResult<Uploads.Resolved> resolveAgain(Retired retired) {
            try (var claims = retired.uploads().claims()) {
                return retired.uploads().resolve(Map.of(word() + ".bin", retired.handle()), claims);
            }
        }

        @Test
        @DisplayName("GDR-STORE-27: the expiry drops the record of a retired handle whose reference it deleted, and the "
                + "handle stays refused")
        void expiryDropsTheRecordOfADeletedReference() throws Exception {
            try (Repository repository = bareClone()) {
                var retired = retired(repository);
                int recorded = retired.uploads().spentCount();

                var stale = retired.uploads().deleteStale(retired.uploaded().plus(Duration.ofDays(1)));
                var again = resolveAgain(retired);

                assertAll(
                        () -> assertEquals(1, recorded, "the retired handle was recorded"),
                        () -> assertEquals(new Uploads.Stale(1, 0), stale, "its reference is deleted"),
                        () -> assertEquals(0, retired.uploads().spentCount(), "its record is dropped"),
                        () -> assertEquals(StoreOutcome.MALFORMED, again.outcome(), "the handle is refused"),
                        () -> assertEquals(Uploads.CONSUMED, again.detail(), "as a consumed one"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-27: the record of a retired handle whose reference the expiry keeps stays and refuses "
                + "the handle")
        void recordOfAKeptReferenceStays() throws Exception {
            try (Repository repository = bareClone()) {
                var retired = retired(repository);

                // the reference is younger than the cutoff, so the expiry keeps it
                var stale = retired.uploads().deleteStale(retired.uploaded().minus(Duration.ofDays(1)));
                var again = resolveAgain(retired);

                assertAll(
                        () -> assertEquals(new Uploads.Stale(0, 0), stale, "no reference is deleted"),
                        () -> assertEquals(1, repository.getRefDatabase().getRefsByPrefix(StoreReferences.UPLOADS)
                                .size(), "the reference is kept"),
                        () -> assertEquals(1, retired.uploads().spentCount(), "its record stays"),
                        () -> assertEquals(StoreOutcome.MALFORMED, again.outcome(), "the handle is refused"),
                        () -> assertEquals(Uploads.CONSUMED, again.detail(), "as a consumed one"));
            }
        }
    }

    @Test
    @DisplayName("GDR-NFR-3: a handle and an open content render no content")
    void renderingsCarryNoContent(@Remote LocalRemote remote) throws Exception {
        startMain(remote.repository());
        var key = key();
        var path = pathOf(key);
        var marker = word() + word();
        byte[] content = (marker + new String(binary(), StandardCharsets.UTF_8)).getBytes(StandardCharsets.UTF_8);
        var caller = persons.caller(pseudonym());

        try (var fixture = open(remote)) {
            var handle = upload(fixture.writer(), content);
            String renderedHandle = handle.toString();
            value(fixture.writer().binaries().draft(caller, key, List.of(), Map.of(path, handle), word()));
            assertInstanceOf(SaveResult.Saved.class,
                    fixture.writer().save(caller, ATTESTATION, key, Map.of(), word()), "saved");

            try (BinaryContent opened = value(fixture.writer().binaries().open(key, path,
                         StoreReferences.target(key)))) {
                String renderedContent = opened.toString();
                assertAll(
                        () -> assertFalse(renderedHandle.contains(marker), "the handle renders no content"),
                        () -> assertFalse(renderedContent.contains(marker), "the content renders no content"),
                        () -> assertFalse(renderedContent.contains(path), "nor the path"),
                        () -> assertNotNull(opened.id(), "it renders its id"));
            }
        }
    }
}
