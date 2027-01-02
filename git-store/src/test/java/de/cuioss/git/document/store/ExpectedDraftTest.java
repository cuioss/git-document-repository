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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.Period;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.core.JGitRepositoryOperations;
import de.cuioss.git.document.core.RemotePolicy;
import de.cuioss.git.document.store.DocumentCollection.Kind;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.eclipse.jgit.dircache.DirCache;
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
 * A draft write onto the blobs its caller read ({@link Binaries#draft(Caller, DocumentKey, List, Map, Map, String)}):
 * written when the commit it follows holds them, refused as a conflict with nothing written when a file changed.
 */
@EnableGeneratorController
@DisplayName("A draft write that expects blob ids (GDR-STORE-3)")
class ExpectedDraftTest {

    private static final StoreResult.Outcome CONFLICT = new StoreResult.PassedOn(GitOutcome.CONFLICT);

    @TempDir
    Path temp;

    private final TestPersonDirectory persons = new TestPersonDirectory();

    private static String word() {
        return Generators.strings("abcdefghijklmnopqrstuvwxyz", 6, 16).next();
    }

    private static byte[] content() {
        return Generators.letterStrings(20, 60).next().getBytes(StandardCharsets.UTF_8);
    }

    private static <V> V value(StoreResult<V> result) {
        assertTrue(result.isOk(), () -> "accepted: " + result.detail());
        return Objects.requireNonNull(result.value(), "a success carries its value");
    }

    private static DocumentKey key() {
        var collection = value(DocumentCollection.of("c" + word(), Kind.PER_DOCUMENT));
        return value(DocumentKey.of(collection, Ulid.next()));
    }

    private static String pathOf(DocumentKey key) {
        return key.collection().name() + "/" + key.id() + "/" + word() + ".yaml";
    }

    private static String blobId(byte[] content) {
        try (ObjectInserter.Formatter formatter = new ObjectInserter.Formatter()) {
            return formatter.idFor(Constants.OBJ_BLOB, content).name();
        }
    }

    private static List<GitTreeEdit> put(String path, byte[] content) {
        return List.of(new GitTreeEdit.Put(path, content));
    }

    /** Writes {@code main} with one file, so the first commit of a draft has a parent that holds it. */
    private static void startMain(Repository repository, String path, byte[] content) throws IOException {
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            var index = DirCache.newInCore();
            var builder = index.builder();
            var entry = new DirCacheEntry(path);
            entry.setFileMode(FileMode.REGULAR_FILE);
            entry.setObjectId(inserter.insert(Constants.OBJ_BLOB, content));
            builder.add(entry);
            builder.finish();
            var commit = new CommitBuilder();
            var ident = new PersonIdent(word(), "");
            commit.setTreeId(index.writeTree(inserter));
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

    private record Fixture(StoreWriter writer, Path gitDir) implements AutoCloseable {

        /** The tip of the draft of the caller's pseudonym, or {@code null} when it holds none. */
        @Nullable
        String draftTip(String pseudonym, DocumentKey key) throws IOException {
            try (Repository clone = new FileRepositoryBuilder().setGitDir(gitDir.toFile()).setMustExist(true).build()) {
                Ref ref = clone.exactRef(value(StoreReferences.draft(pseudonym, key)));
                return ref == null ? null : Objects.requireNonNull(ref.getObjectId()).name();
            }
        }

        /** The blob id of a path on a commit, or {@code null} when the commit holds no such path. */
        @Nullable
        String blobAt(String commitId, String path) throws IOException {
            try (Repository clone = new FileRepositoryBuilder().setGitDir(gitDir.toFile()).setMustExist(true).build();
                 RevWalk walk = new RevWalk(clone);
                 TreeWalk found = TreeWalk.forPath(clone, path,
                         walk.parseCommit(ObjectId.fromString(commitId)).getTree())) {
                return found == null ? null : found.getObjectId(0).name();
            }
        }

        int uploads() throws IOException {
            try (Repository clone = new FileRepositoryBuilder().setGitDir(gitDir.toFile()).setMustExist(true).build()) {
                return clone.getRefDatabase().getRefsByPrefix(StoreReferences.UPLOADS).size();
            }
        }

        @Override
        public void close() {
            writer.close();
        }
    }

    private Fixture open(LocalRemote remote) {
        Map<String, Object> tree = new LinkedHashMap<>();
        tree.put("save", Map.of("max-attempts", Generators.integers(1, 10).next()));
        tree.put("drafts", Map.of("expiry", Period.ofDays(Generators.integers(1, 90).next()).toString()));
        tree.put("fetch", Map.of("interval", Duration.ofMinutes(Generators.integers(1, 60).next()).toString()));
        tree.put("signing", Map.of("key", word()));
        var configuration = value(StoreConfiguration.from(tree, RemotePolicy.localOnly()));
        var gitDir = temp.resolve(word() + ".git");
        var storeRepository = new StoreRepository(word(), remote.uri().toString(), word(), null);
        var user = new TechnicalUser(word(), null, new UsernamePasswordCredentialsProvider(word(), word()));
        var writer = value(StoreWriter.open(storeRepository, gitDir, user, configuration, List.of(),
                new StoreProviders(TestKeys.ed25519().source(), persons, null),
                new JGitRepositoryOperations(RemotePolicy.localOnly()), Clock.fixed(Instant.now(), ZoneOffset.UTC)));
        return new Fixture(writer, gitDir);
    }

    @Test
    @DisplayName("GDR-STORE-3: a draft write lands on the blob it read, first on the parent of the draft, then on its tip")
    void writtenOntoTheBlobItRead(@Remote LocalRemote remote) throws Exception {
        var key = key();
        var path = pathOf(key);
        var absent = pathOf(key);
        var onMain = content();
        var first = content();
        var second = content();
        startMain(remote.repository(), path, onMain);
        var pseudonym = word();
        var caller = persons.caller(pseudonym);

        try (var fixture = open(remote)) {
            var binaries = fixture.writer().binaries();

            var firstCommit = value(binaries.draft(caller, key, put(path, first), Map.of(),
                    Map.of(path, blobId(onMain), absent, ObjectId.zeroId().name()), word()));
            var secondCommit = value(binaries.draft(caller, key, put(path, second), Map.of(),
                    Map.of(path, blobId(first)), word()));

            assertAll(
                    () -> assertEquals(blobId(first), fixture.blobAt(firstCommit, path),
                            "the first commit of the draft follows main, which holds the expected blob"),
                    () -> assertEquals(blobId(second), fixture.blobAt(secondCommit, path),
                            "the next commit follows the tip of the draft"),
                    () -> assertEquals(secondCommit, fixture.draftTip(pseudonym, key), "the draft is at the last write"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-3: a draft write that read another blob is a conflict, nothing written, its upload kept")
    void refusedWhenTheFileChanged(@Remote LocalRemote remote) throws Exception {
        var key = key();
        var path = pathOf(key);
        var uploadPath = pathOf(key);
        var read = content();
        var autosaved = content();
        var uploaded = content();
        startMain(remote.repository(), word(), content());
        var pseudonym = word();
        var caller = persons.caller(pseudonym);

        try (var fixture = open(remote)) {
            var writer = fixture.writer();
            value(writer.draft(caller, key, put(path, read), word()));
            var autosave = value(writer.draft(caller, key, put(path, autosaved), word()));
            var handle = value(writer.binaries().upload(new ByteArrayInputStream(uploaded), uploaded.length));

            var refused = writer.binaries().draft(caller, key, put(path, content()), Map.of(uploadPath, handle),
                    Map.of(path, blobId(read)), word());
            var tipAfterRefusal = fixture.draftTip(pseudonym, key);
            var uploadsAfterRefusal = fixture.uploads();
            var written = value(writer.binaries().draft(caller, key, List.of(), Map.of(uploadPath, handle),
                    Map.of(path, blobId(autosaved)), word()));

            assertAll(
                    () -> assertEquals(CONFLICT, refused.outcome(), "the file changed since it was read"),
                    () -> assertEquals(Binaries.CHANGED_SINCE_READ, refused.detail(), "the detail names no path"),
                    () -> assertEquals(autosave, tipAfterRefusal, "the draft stays at the write it did not read"),
                    () -> assertEquals(1, uploadsAfterRefusal, "the upload is kept for the next call"),
                    () -> assertEquals(blobId(autosaved), fixture.blobAt(written, path),
                            "the write that read the autosave keeps it"),
                    () -> assertEquals(blobId(uploaded), fixture.blobAt(written, uploadPath),
                            "and consumes the upload the refused write left"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-3: an expected absence and an expected blob are compared with the draft and with its parent")
    void absenceAndPresenceAreCompared(@Remote LocalRemote remote) throws Exception {
        var key = key();
        var held = pathOf(key);
        var absent = pathOf(key);
        var directory = key.collection().name() + "/" + key.id();
        var heldContent = content();
        startMain(remote.repository(), word(), content());
        var pseudonym = word();
        var caller = persons.caller(pseudonym);
        var other = persons.caller(word());

        try (var fixture = open(remote)) {
            var binaries = fixture.writer().binaries();
            var draft = value(fixture.writer().draft(caller, key, put(held, heldContent), word()));

            var expectedAbsent = binaries.draft(caller, key, put(held, content()), Map.of(),
                    Map.of(held, ObjectId.zeroId().name()), word());
            var expectedPresent = binaries.draft(caller, key, put(absent, content()), Map.of(),
                    Map.of(absent, blobId(content())), word());
            var expectedFile = binaries.draft(caller, key, put(absent, content()), Map.of(),
                    Map.of(directory, blobId(heldContent)), word());
            var firstWrite = binaries.draft(other, key, put(held, content()), Map.of(),
                    Map.of(held, blobId(heldContent)), word());

            assertAll(
                    () -> assertEquals(CONFLICT, expectedAbsent.outcome(), "the draft holds the path expected absent"),
                    () -> assertEquals(CONFLICT, expectedPresent.outcome(), "the draft holds no such path"),
                    () -> assertEquals(CONFLICT, expectedFile.outcome(), "a directory is no blob"),
                    () -> assertEquals(draft, fixture.draftTip(pseudonym, key), "nothing written"),
                    () -> assertEquals(CONFLICT, firstWrite.outcome(),
                            "the parent of a first draft commit, main, holds no such path"),
                    () -> assertEquals(Binaries.CHANGED_SINCE_READ, firstWrite.detail(), "the same detail"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-3: a file expected absent takes the place of a directory the write deletes, and of no other one")
    void absenceAtADirectory(@Remote LocalRemote remote) throws Exception {
        var key = key();
        var file = pathOf(key);
        var below = file + "/" + word();
        startMain(remote.repository(), below, content());
        var caller = persons.caller(Author.of("p" + word()));
        try (var fixture = open(remote)) {
            var binaries = fixture.writer().binaries();
            var put = new GitTreeEdit.Put(file, content());
            var absent = Map.of(file, ObjectId.zeroId().name());

            var kept = binaries.draft(caller, key, List.of(put), Map.of(), absent, word());
            var beside = binaries.draft(caller, key, List.of(new GitTreeEdit.Put(pathOf(key), content()),
                    new GitTreeEdit.Delete(file + "/0")), Map.of(), absent, word());
            var replaced = binaries.draft(caller, key, List.of(put, new GitTreeEdit.Delete(below)), Map.of(), absent,
                    word());

            assertAll(
                    () -> assertEquals(CONFLICT, kept.outcome(), "a directory with a file nobody deletes"),
                    () -> assertEquals(CONFLICT, beside.outcome(), "a directory no put replaces"),
                    () -> assertTrue(replaced.isOk(), () -> "a directory the write deletes: " + replaced.detail()));
        }
    }

    @Test
    @DisplayName("GDR-STORE-3: an expected blob id that is no object id and an expected path that is no path are MALFORMED")
    void malformedExpectations(@Remote LocalRemote remote) throws Exception {
        var key = key();
        var path = pathOf(key);
        startMain(remote.repository(), word(), content());
        var pseudonym = word();
        var caller = persons.caller(pseudonym);

        try (var fixture = open(remote)) {
            var binaries = fixture.writer().binaries();

            var noId = binaries.draft(caller, key, put(path, content()), Map.of(), Map.of(path, word()), word());
            var noPath = binaries.draft(caller, key, put(path, content()), Map.of(),
                    Map.of("/" + word(), ObjectId.zeroId().name()), word());

            assertAll(
                    () -> assertEquals(StoreOutcome.MALFORMED, noId.outcome(), "no full object id"),
                    () -> assertEquals(ExplicitSave.INVALID_EXPECTED_BLOB_ID, noId.detail(), "never the value"),
                    () -> assertEquals(StoreOutcome.MALFORMED, noPath.outcome(), "no path of a repository"),
                    () -> assertEquals(Binaries.INVALID_EXPECTED_PATH, noPath.detail(), "never the value"),
                    () -> assertNull(fixture.draftTip(pseudonym, key), "nothing written"),
                    () -> assertEquals(StoreOutcome.OK,
                            binaries.draft(caller, key, put(path, content()), Map.of(), Map.of(), word()).outcome(),
                            "a write that expects nothing is written"));
        }
    }

    /**
     * JGit 8.0.0 {@code ObjectId.isId} casts each character to a byte and so takes U+0130 for the digit {@code 0};
     * {@code ObjectId.fromString} then refuses the text with an exception whose message holds it.
     */
    @Test
    @DisplayName("GDR-STORE-3: an expected blob id of 39 zeros and U+0130 is MALFORMED for a draft and a save, no value named")
    void expectedBlobIdWithANonAsciiDigitIsMalformed(@Remote LocalRemote remote) throws Exception {
        var key = key();
        var path = pathOf(key);
        startMain(remote.repository(), word(), content());
        var pseudonym = word();
        var caller = persons.caller(pseudonym);
        var id = "0".repeat(39) + '\u0130';

        try (var fixture = open(remote)) {
            var writer = fixture.writer();
            var binaries = writer.binaries();

            var drafted = assertDoesNotThrow(
                    () -> binaries.draft(caller, key, put(path, content()), Map.of(), Map.of(path, id), word()),
                    "the draft write throws nothing");
            value(writer.draft(caller, key, put(path, content()), word()));
            var saved = assertDoesNotThrow(
                    () -> writer.save(caller, Attestation.empty(), key, Map.of(path, id), word()),
                    "the save throws nothing");

            assertAll(
                    () -> assertEquals(StoreOutcome.MALFORMED, drafted.outcome(), "the draft write is refused"),
                    () -> assertEquals(ExplicitSave.INVALID_EXPECTED_BLOB_ID, drafted.detail(), "never the value"),
                    () -> assertEquals(StoreOutcome.MALFORMED, saved.outcome(), "the save is refused"),
                    () -> assertEquals(ExplicitSave.INVALID_EXPECTED_BLOB_ID, saved.detail().orElseThrow(),
                            "never the value"),
                    () -> assertFalse(Objects.requireNonNull(drafted.detail()).contains(id), "no value in the detail"));
        }
    }
}
