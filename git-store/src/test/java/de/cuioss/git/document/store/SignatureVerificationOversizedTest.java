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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Stream;
import java.util.zip.CRC32;
import java.util.zip.DeflaterOutputStream;


import de.cuioss.git.document.store.SignatureVerification.Reason;
import de.cuioss.git.document.store.SignatureVerification.UnverifiedCommit;
import de.cuioss.git.document.testing.MalformedObjects;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.eclipse.jgit.errors.MissingObjectException;
import org.eclipse.jgit.internal.storage.dfs.DfsRepositoryDescription;
import org.eclipse.jgit.internal.storage.dfs.InMemoryRepository;
import org.eclipse.jgit.lib.CommitBuilder;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.ObjectReader;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.RefStorageFormat;
import org.eclipse.jgit.lib.RefUpdate;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.lib.TagBuilder;
import org.eclipse.jgit.lib.TreeFormatter;
import org.eclipse.jgit.storage.file.FileRepositoryBuilder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * A commit larger than the read bound in the history of a verified reference, or named by that reference through
 * annotated tags (GDR-STORE-14): it is one {@link Reason#MALFORMED} finding, never loaded, and the commits behind it
 * are verified as well. The repository streams
 * every object above 1 MiB (JGit 8.0.0 {@code DfsReaderOptions.setStreamFileThreshold}), so a walk that loaded the
 * oversized commit would fail with JGit's {@code LargeObjectException} instead of reporting it. The reference
 * {@code refs/heads/main} is the specified layout and kept as a literal; names and contents are generated. A
 * repository on disk is covered for a commit stored as a loose object and as a whole object of a pack that no delta is
 * based on. The delta-base case is not covered: a commit stored as a delta in a pack, or stored whole in a pack as the
 * delta base of an object the walk reads, is loaded whole, because {@code Pack.load(WindowCursor, long)} inflates a
 * delta base and applies a delta into one array whatever the stream threshold (source checked: {@code Pack.java},
 * package {@code org.eclipse.jgit.internal.storage.file}, of the sources jar of JGit 8.0.0.202612020050-r, tag
 * {@code v8.0.0.202612020050-r}; GDR-STORE-21, the limit accepted by the owner on 2026-12-03).
 */
@EnableGeneratorController
@DisplayName("Signature verification of an oversized commit (GDR-STORE-14)")
class SignatureVerificationOversizedTest {

    @TempDir
    Path temp;

    private static String word() {
        return Generators.strings("abcdefghijklmnopqrstuvwxyz", 12, 20).next();
    }

    private static ObjectId commit(Repository repository, String message, long time, ObjectId... parents)
            throws IOException {
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            var tree = new TreeFormatter();
            tree.append(word(), FileMode.REGULAR_FILE,
                    inserter.insert(Constants.OBJ_BLOB, word().getBytes(StandardCharsets.UTF_8)));
            var commit = new CommitBuilder();
            var ident = new PersonIdent(word(), "", time * 1000, 0);
            commit.setTreeId(inserter.insert(tree));
            commit.setParentIds(parents);
            commit.setAuthor(ident);
            commit.setCommitter(ident);
            commit.setMessage(message);
            var id = inserter.insert(commit);
            inserter.flush();
            return id;
        }
    }

    private static ObjectId tag(Repository repository, ObjectId target, int type, long time) throws IOException {
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            var tag = new TagBuilder();
            tag.setTag(word());
            tag.setObjectId(target, type);
            tag.setTagger(new PersonIdent(word(), "", time * 1000, 0));
            tag.setMessage(word());
            var id = inserter.insert(tag);
            inserter.flush();
            return id;
        }
    }

    private static InMemoryRepository inMemory() {
        return new InMemoryRepository(new DfsRepositoryDescription(word()));
    }

    /**
     * Streams every object above 1 MiB from here on, so that loading the oversized commit fails. Called once the
     * references are written, because a reference update itself parses what it points at. The threshold is set on the
     * reader options of the object database: JGit 8.0.0 {@code InMemoryRepository} gives that database options of its
     * own and ignores those of the builder.
     */
    private static void streamLargeObjects(InMemoryRepository repository, ObjectId oversized) throws IOException {
        repository.getObjectDatabase().getReaderOptions().setStreamFileThreshold(1024 * 1024);
        assertTrue(repository.open(oversized).isLarge(), "the repository streams the oversized commit");
    }

    private static void point(Repository repository, String reference, ObjectId target) throws IOException {
        RefUpdate update = repository.updateRef(reference);
        update.setNewObjectId(target);
        assertEquals(RefUpdate.Result.NEW, update.update(), "the reference is written");
    }

    private StoreResult<List<UnverifiedCommit>> verifyWithoutSigners(Repository repository, String reference)
            throws IOException {
        var signersFile = Files.writeString(temp.resolve(word()), "# no signer\n");
        var noSigners = AllowedSigners.read(signersFile);
        assertTrue(noSigners.isOk(), "an empty allowed signers list is valid");
        return SignatureVerification.verify(repository, reference, Objects.requireNonNull(noSigners.value()));
    }

    @Test
    @DisplayName("GDR-STORE-14: an oversized commit is MALFORMED and the verification goes on behind it")
    void oversizedCommitIsOneFinding() throws Exception {
        try (InMemoryRepository repository = inMemory()) {
            long time = Generators.integers(1_000_000_000, 1_500_000_000).next();
            ObjectId root = commit(repository, word(), time);
            ObjectId oversized = commit(repository, "x".repeat(ExplicitSave.BLOB_LIMIT + 1), time + 1, root);
            ObjectId tip = commit(repository, word(), time + 2, oversized);
            String reference = StoreReferences.MAIN;
            point(repository, reference, tip);
            streamLargeObjects(repository, oversized);

            var result = verifyWithoutSigners(repository, reference);

            assertTrue(result.isOk(), () -> "the verification ends with a report: " + result.detail());
            assertEquals(List.of(new UnverifiedCommit(tip.name(), Reason.UNSIGNED),
                            new UnverifiedCommit(oversized.name(), Reason.MALFORMED),
                            new UnverifiedCommit(root.name(), Reason.UNSIGNED)), result.value(),
                    "the oversized commit is one finding, and the commit behind it is verified");
        }
    }

    @Test
    @DisplayName("GDR-STORE-14: the source of a version commit the repository streams is read within the read bound")
    void sourceOfAStreamedCommitIsFollowed() throws Exception {
        try (InMemoryRepository repository = inMemory()) {
            long time = Generators.integers(1_000_000_000, 1_500_000_000).next();
            ObjectId root = commit(repository, word(), time);
            ObjectId source = commit(repository, word(), time + 1);
            // above the 5 MiB a walk loads of a streamed object, below the read bound
            ObjectId streamed = commit(repository, "x".repeat(MalformedObjects.WALK_LOAD_LIMIT + 1)
                    + "\n\nSource-Commit: " + source.name() + "\n", time + 2, root);
            ObjectId tip = commit(repository, word(), time + 3, streamed);
            String reference = StoreReferences.MAIN;
            point(repository, reference, tip);
            streamLargeObjects(repository, streamed);

            var result = verifyWithoutSigners(repository, reference);

            assertTrue(result.isOk(), () -> "the verification ends with a report: " + result.detail());
            assertEquals(Set.of(new UnverifiedCommit(tip.name(), Reason.UNSIGNED),
                            new UnverifiedCommit(streamed.name(), Reason.UNSIGNED),
                            new UnverifiedCommit(source.name(), Reason.UNSIGNED),
                            new UnverifiedCommit(root.name(), Reason.UNSIGNED)),
                    Set.copyOf(Objects.requireNonNull(result.value())),
                    "the commit, the commits around it and the commit its trailer names are each checked");
        }
    }

    @ParameterizedTest(name = "through {0} annotated tag(s)")
    @ValueSource(ints = {1, 2})
    @DisplayName("GDR-STORE-14: an oversized commit behind annotated tags is MALFORMED and never loaded")
    void oversizedCommitBehindTagsIsOneFinding(int tags) throws Exception {
        try (InMemoryRepository repository = inMemory()) {
            long time = Generators.integers(1_000_000_000, 1_500_000_000).next();
            ObjectId root = commit(repository, word(), time);
            ObjectId oversized = commit(repository, "x".repeat(ExplicitSave.BLOB_LIMIT + 1), time + 1, root);
            ObjectId target = tag(repository, oversized, Constants.OBJ_COMMIT, time + 2);
            for (int outer = 1; outer < tags; outer++) {
                target = tag(repository, target, Constants.OBJ_TAG, time + 2 + outer);
            }
            String reference = Constants.R_TAGS + word();
            point(repository, reference, target);
            streamLargeObjects(repository, oversized);

            var result = verifyWithoutSigners(repository, reference);

            assertTrue(result.isOk(), () -> "the verification ends with a report: " + result.detail());
            assertEquals(List.of(new UnverifiedCommit(oversized.name(), Reason.MALFORMED),
                            new UnverifiedCommit(root.name(), Reason.UNSIGNED)), result.value(),
                    "the oversized commit is one finding, and the commit behind it is verified");
        }
    }

    @Test
    @DisplayName("GDR-STORE-14: a reference naming an oversized annotated tag is one MALFORMED finding, never loaded")
    void oversizedTagIsOneFinding() throws Exception {
        try (InMemoryRepository repository = inMemory()) {
            long time = Generators.integers(1_000_000_000, 1_500_000_000).next();
            ObjectId root = commit(repository, word(), time);
            ObjectId oversized;
            try (ObjectInserter inserter = repository.newObjectInserter()) {
                var tag = new TagBuilder();
                tag.setTag(word());
                tag.setObjectId(root, Constants.OBJ_COMMIT);
                tag.setTagger(new PersonIdent(word(), "", (time + 1) * 1000, 0));
                tag.setMessage("x".repeat(ExplicitSave.BLOB_LIMIT + 1));
                oversized = inserter.insert(tag);
                inserter.flush();
            }
            String reference = Constants.R_TAGS + word();
            point(repository, reference, oversized);
            streamLargeObjects(repository, oversized);

            var result = verifyWithoutSigners(repository, reference);

            assertTrue(result.isOk(), () -> "the verification ends with a report: " + result.detail());
            assertEquals(List.of(new UnverifiedCommit(oversized.name(), Reason.MALFORMED)), result.value(),
                    "the oversized tag is one finding; it is never parsed, so nothing behind it is reached");
        }
    }

    /** How the oversized commit is stored in the repository on disk. */
    enum Storage {
        /** A loose object under {@code objects/}. */
        LOOSE,
        /** A whole, not deltified, object of a pack. */
        PACKED_WHOLE
    }

    /** The size the oversized commit declares: one byte above the read bound. */
    private static final long DECLARED_SIZE = ExplicitSave.BLOB_LIMIT + 1L;

    static Stream<Arguments> storagesAndTags() {
        return Stream.of(Storage.values()).flatMap(storage -> Stream.of(Arguments.of(storage, 0),
                Arguments.of(storage, 1)));
    }

    /**
     * A repository on disk, read through JGit's file object database, whose stream threshold is that of the JVM, 50
     * MiB by default (JGit 8.0.0.202612020050-r {@code WindowCacheConfig},
     * {@code PackConfig.DEFAULT_BIG_FILE_THRESHOLD}). The oversized commit declares {@link #DECLARED_SIZE} bytes but stores a complete zlib stream of its header and a
     * short message only, so a reader that loads it whole fails (JGit 8.0.0.202612020050-r {@code UnpackedObject.open}
     * reads the declared size fully, {@code Pack.load} throws when the inflated size differs), while a reader that
     * streams it reads its header, which comes first, without reaching the end. The verification can therefore only
     * report the commit if it streams it. A delta packed commit is not covered: JGit inflates it whole whatever the
     * threshold.
     */
    @ParameterizedTest(name = "{0}, through {1} annotated tag(s)")
    @MethodSource("storagesAndTags")
    @DisplayName("GDR-STORE-14: on disk, an oversized loose or whole packed commit is streamed and MALFORMED")
    void oversizedCommitOnDiskIsStreamed(Storage storage, int tags) throws Exception {
        Path directory = temp.resolve(word() + ".git");
        long time = Generators.integers(1_000_000_000, 1_500_000_000).next();
        ObjectId root;
        ObjectId oversized;
        List<UnverifiedCommit> newer;
        String reference;
        try (Repository repository = new FileRepositoryBuilder().setGitDir(directory.toFile())
                     .setRefStorageFormat(RefStorageFormat.FILES).build()) {
            repository.create(true);
            root = commit(repository, word(), time);
            byte[] object = oversizedCommit(repository, root, time + 1);
            oversized = storage == Storage.LOOSE ? writeLoose(directory, object) : writePack(directory, object);
            if (tags == 0) {
                ObjectId tip = commit(repository, word(), time + 2, oversized);
                newer = List.of(new UnverifiedCommit(tip.name(), Reason.UNSIGNED));
                reference = StoreReferences.MAIN;
                point(repository, reference, tip);
            } else {
                newer = List.of();
                reference = Constants.R_TAGS + word();
                point(repository, reference, tag(repository, oversized, Constants.OBJ_COMMIT, time + 2));
            }
        }
        ObjectId stored = oversized;
        try (Repository repository = FileRepositoryBuilder.create(directory.toFile());
             ObjectReader reader = repository.newObjectReader()) {
            assertEquals(DECLARED_SIZE, reader.getObjectSize(stored, Constants.OBJ_COMMIT),
                    "the oversized commit is stored and declares one byte above the read bound");
            // loading it whole fails: loose with the EOFException of the short stream, packed as missing, since the
            // pack directory treats the short stream as a transient error of the pack and finds the object nowhere
            Class<? extends IOException> loadFailure =
                    storage == Storage.LOOSE ? EOFException.class : MissingObjectException.class;
            assertThrows(loadFailure,
                    () -> reader.open(stored, Constants.OBJ_COMMIT),
                    "the fixture cannot be loaded whole, so only a streaming read reaches its header");
            reader.setStreamFileThreshold((int) DECLARED_SIZE);
            assertTrue(reader.open(stored, Constants.OBJ_COMMIT).isLarge(),
                    "at a threshold of its size the same commit is streamed");
        }
        try (Repository repository = FileRepositoryBuilder.create(directory.toFile())) {
            var result = verifyWithoutSigners(repository, reference);

            assertTrue(result.isOk(), () -> "the verification ends with a report: " + result.detail());
            var expected = Stream.concat(newer.stream(),
                    Stream.of(new UnverifiedCommit(oversized.name(), Reason.MALFORMED),
                            new UnverifiedCommit(root.name(), Reason.UNSIGNED))).toList();
            assertEquals(expected, result.value(),
                    "the oversized commit is one finding, and the commit behind it is verified");
        }
        try (Repository repository = FileRepositoryBuilder.create(directory.toFile())) {
            var signersFile = Files.writeString(temp.resolve(word()), "# no signer\n");
            var noSigners = Objects.requireNonNull(AllowedSigners.read(signersFile).value(), "a valid list");

            var byCommit = SignatureVerification.verifyCommit(repository, oversized.name(), noSigners);

            assertTrue(byCommit.isOk(), () -> "the verification by commit id ends with a report: " + byCommit.detail());
            assertEquals(List.of(new UnverifiedCommit(oversized.name(), Reason.MALFORMED),
                            new UnverifiedCommit(root.name(), Reason.UNSIGNED)), byCommit.value(),
                    "named by its id, the oversized commit is the same finding");
        }
    }

    /** The raw oversized commit with its object header: it declares {@link #DECLARED_SIZE} bytes and holds fewer. */
    private static byte[] oversizedCommit(Repository repository, ObjectId parent, long time) throws IOException {
        ObjectId tree;
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            tree = inserter.insert(new TreeFormatter());
            inserter.flush();
        }
        String ident = word() + " <> " + time + " +0000";
        String content = "tree " + tree.name() + "\nparent " + parent.name() + "\nauthor " + ident + "\ncommitter "
                + ident + "\n\n" + word().repeat(64);
        return ("commit " + DECLARED_SIZE + "\0" + content).getBytes(StandardCharsets.US_ASCII);
    }

    /** Writes the object as a loose object; its id is the SHA-1 of what it stores. */
    private static ObjectId writeLoose(Path directory, byte[] object)
            throws IOException, NoSuchAlgorithmException {
        ObjectId id = ObjectId.fromRaw(sha1(object));
        Path file = directory.resolve("objects").resolve(id.name().substring(0, 2)).resolve(id.name().substring(2));
        Files.createDirectories(file.getParent());
        Files.write(file, deflate(object));
        return id;
    }

    /**
     * Writes the object as the one whole object of a new pack (version 2) with its index (version 2), in the layout of
     * the Git pack format; its id is the SHA-1 of the object with its header.
     */
    private static ObjectId writePack(Path directory, byte[] object) throws Exception {
        ObjectId id = ObjectId.fromRaw(sha1(object));
        int start = indexOf(object, (byte) 0) + 1;
        var entry = new ByteArrayOutputStream();
        long size = DECLARED_SIZE;
        int next = Constants.OBJ_COMMIT << 4 | (int) (size & 15);
        size >>>= 4;
        while (size != 0) {
            entry.write(next | 0x80);
            next = (int) (size & 0x7f);
            size >>>= 7;
        }
        entry.write(next);
        entry.write(deflate(Arrays.copyOfRange(object, start, object.length)));
        var pack = new ByteArrayOutputStream();
        pack.write("PACK".getBytes(StandardCharsets.US_ASCII));
        pack.write(int32(2));
        pack.write(int32(1));
        int offset = pack.size();
        pack.write(entry.toByteArray());
        byte[] packChecksum = sha1(pack.toByteArray());
        pack.write(packChecksum);

        var index = new ByteArrayOutputStream();
        index.write(new byte[]{(byte) 0xff, 't', 'O', 'c'});
        index.write(int32(2));
        for (int bucket = 0; bucket < 256; bucket++) {
            index.write(int32(bucket >= id.getFirstByte() ? 1 : 0));
        }
        id.copyRawTo(index);
        var crc = new CRC32();
        crc.update(entry.toByteArray());
        index.write(int32((int) crc.getValue()));
        index.write(int32(offset));
        index.write(packChecksum);
        index.write(sha1(index.toByteArray()));

        Path packs = Files.createDirectories(directory.resolve("objects").resolve("pack"));
        String name = "pack-" + ObjectId.fromRaw(packChecksum).name();
        Files.write(packs.resolve(name + ".pack"), pack.toByteArray());
        Files.write(packs.resolve(name + ".idx"), index.toByteArray());
        return id;
    }

    private static int indexOf(byte[] data, byte value) {
        for (int position = 0; position < data.length; position++) {
            if (data[position] == value) {
                return position;
            }
        }
        throw new IllegalArgumentException("no such byte");
    }

    private static byte[] deflate(byte[] data) throws IOException {
        var out = new ByteArrayOutputStream();
        try (var deflater = new DeflaterOutputStream(out)) {
            deflater.write(data);
        }
        return out.toByteArray();
    }

    private static byte[] int32(int value) {
        return ByteBuffer.allocate(4).putInt(value).array();
    }

    private static byte[] sha1(byte[] data) throws NoSuchAlgorithmException {
        return MessageDigest.getInstance("SHA-1").digest(data);
    }
}
