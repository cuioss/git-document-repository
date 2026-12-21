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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.DeflaterOutputStream;


import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.eclipse.jgit.internal.storage.dfs.DfsRepositoryDescription;
import org.eclipse.jgit.internal.storage.dfs.InMemoryRepository;
import org.eclipse.jgit.internal.storage.file.FileRepository;
import org.eclipse.jgit.lib.AnyObjectId;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.NullProgressMonitor;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.ObjectLoader;
import org.eclipse.jgit.lib.ObjectReader;
import org.eclipse.jgit.lib.RefStorageFormat;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.storage.file.FileRepositoryBuilder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The read bound of every blob of the store ({@link ExplicitSave#readBlob}, GDR-STORE-3): the size is asked before the
 * blob is opened, so a blob above {@link ExplicitSave#BLOB_LIMIT} is refused before any of its content is loaded. A
 * reader that counts its {@code open} calls observes it (JGit 8.0.0 {@link ObjectReader.Filter}). A blob within the
 * bound stored as a delta against a larger base is read with its base loaded, the limit GDR-STORE-21 accepts.
 */
@EnableGeneratorController
@DisplayName("Blob read bound (GDR-STORE-3)")
class ExplicitSaveBlobBoundTest {

    private static String word() {
        return Generators.strings("abcdefghijklmnopqrstuvwxyz", 12, 20).next();
    }

    /** A reader that delegates and counts its opens. */
    private static final class CountingReader extends ObjectReader.Filter {

        private final ObjectReader delegate;
        private final AtomicInteger opens = new AtomicInteger();

        CountingReader(ObjectReader delegate) {
            this.delegate = delegate;
        }

        @Override
        protected ObjectReader delegate() {
            return delegate;
        }

        @Override
        public ObjectLoader open(AnyObjectId objectId, int typeHint) throws IOException {
            opens.incrementAndGet();
            return super.open(objectId, typeHint);
        }
    }

    private static ObjectId insert(Repository repository, byte[] content) throws IOException {
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            ObjectId id = inserter.insert(Constants.OBJ_BLOB, content);
            inserter.flush();
            return id;
        }
    }

    @Test
    @DisplayName("GDR-STORE-3: a blob above the bound is refused by its size and never opened")
    void blobAboveTheBoundIsNeverOpened() throws Exception {
        try (Repository repository = new InMemoryRepository(new DfsRepositoryDescription(word()))) {
            ObjectId large = insert(repository, new byte[ExplicitSave.BLOB_LIMIT + 1]);

            try (var reader = new CountingReader(repository.newObjectReader())) {
                assertThrows(ExplicitSave.BlobTooLargeException.class, () -> ExplicitSave.readBlob(reader, large),
                        "the blob above the bound is refused");
                assertEquals(0, reader.opens.get(), "its content was never opened");
            }
        }
    }

    @Test
    @DisplayName("GDR-STORE-3: a blob within the bound is read unchanged")
    void blobWithinTheBoundIsRead() throws Exception {
        try (Repository repository = new InMemoryRepository(new DfsRepositoryDescription(word()))) {
            byte[] content = word().getBytes(StandardCharsets.UTF_8);
            ObjectId small = insert(repository, content);

            try (var reader = new CountingReader(repository.newObjectReader())) {
                byte[] read = ExplicitSave.readBlob(reader, small);

                assertAll(
                        () -> assertArrayEquals(content, read, "the content"),
                        () -> assertEquals(1, reader.opens.get(), "opened once"));
            }
        }
    }

    /**
     * Pins the limit of JGit 8.0.0.202612020050-r that GDR-STORE-21 accepts for blobs: a blob within the bound that is
     * packed as a delta against a base above the bound passes the size check, since its object header gives the size of
     * the result, and is read; resolving the delta inflates the whole base ({@code Pack.load} decompresses the end of a
     * delta chain whatever its size). The pack is written by hand, so the small blob has no other representation than
     * that delta: should JGit bound or refuse the base, this read fails and the accepted limit has to be revisited.
     */
    @Test
    @DisplayName("GDR-STORE-21: a blob within the bound stored as a delta against a larger base is read, base loaded")
    void deltaAgainstALargerBaseIsRead(@TempDir Path temp) throws Exception {
        byte[] baseContent = new byte[ExplicitSave.BLOB_LIMIT + 1];
        byte[] content = word().getBytes(StandardCharsets.UTF_8);
        byte[] pack = DeltaPack.of(baseContent, content);
        ObjectId base;
        ObjectId small;
        try (ObjectInserter.Formatter formatter = new ObjectInserter.Formatter()) {
            base = formatter.idFor(Constants.OBJ_BLOB, baseContent);
            small = formatter.idFor(Constants.OBJ_BLOB, content);
        }

        try (FileRepository repository = (FileRepository) new FileRepositoryBuilder()
                     .setGitDir(temp.resolve(word() + ".git").toFile()).setBare()
                     .setRefStorageFormat(RefStorageFormat.FILES).build()) {
            repository.create(true);
            try (ObjectInserter inserter = repository.newObjectInserter()) {
                inserter.newPackParser(new ByteArrayInputStream(pack)).parse(NullProgressMonitor.INSTANCE);
            }
            var packs = List.copyOf(repository.getObjectDatabase().getPacks());

            try (var reader = new CountingReader(repository.newObjectReader())) {
                byte[] read = ExplicitSave.readBlob(reader, small);

                assertAll(
                        () -> assertEquals(1, packs.size(), "one pack holds both objects"),
                        () -> assertArrayEquals(pack, Files.readAllBytes(packs.getFirst().getPackFile().toPath()),
                                "the pack is kept as written, so the small blob is stored only as the delta"),
                        () -> assertTrue(ExplicitSave.BLOB_LIMIT < reader.getObjectSize(base, Constants.OBJ_BLOB),
                                "the base lies above the bound"),
                        () -> assertArrayEquals(content, read, "the small blob is read through its delta"),
                        () -> assertEquals(1, reader.opens.get(), "the small blob is opened once"));
            }
        }
    }

    /** Writes a pack of a blob and a second blob stored as an offset delta against it, made of insert commands. */
    private static final class DeltaPack {

        /** The most bytes one insert command of a delta carries. */
        private static final int MAX_INSERT = 127;

        private final ByteArrayOutputStream out = new ByteArrayOutputStream();

        static byte[] of(byte[] base, byte[] result) throws IOException {
            var writer = new DeltaPack();
            writer.out.write(Constants.PACK_SIGNATURE);
            writer.out.write(new byte[]{0, 0, 0, 2, 0, 0, 0, 2});
            int basePosition = writer.out.size();
            writer.header(Constants.OBJ_BLOB, base.length);
            writer.out.write(deflate(base));
            int deltaPosition = writer.out.size();
            byte[] delta = delta(base.length, result);
            writer.header(Constants.OBJ_OFS_DELTA, delta.length);
            writer.out.write(offset(deltaPosition - basePosition));
            writer.out.write(deflate(delta));
            writer.out.write(Constants.newMessageDigest().digest(writer.out.toByteArray()));
            return writer.out.toByteArray();
        }

        /** The object header: the type and the low four bits of the size, then the size in groups of seven bits. */
        private void header(int type, long size) {
            long rest = size >>> 4;
            int first = (type << 4) | (int) (size & 0x0f);
            out.write(rest == 0 ? first : first | 0x80);
            while (rest != 0) {
                int next = (int) (rest & 0x7f);
                rest >>>= 7;
                out.write(rest == 0 ? next : next | 0x80);
            }
        }

        /** The distance back to the base, in the big-endian encoding of an offset delta. */
        private static byte[] offset(long distance) {
            byte[] buffer = new byte[10];
            int position = buffer.length - 1;
            long rest = distance;
            buffer[position] = (byte) (rest & 0x7f);
            while ((rest >>>= 7) > 0) {
                rest--;
                buffer[--position] = (byte) (0x80 | (rest & 0x7f));
            }
            return Arrays.copyOfRange(buffer, position, buffer.length);
        }

        /** A delta of the base size, the result size and the result as insert commands, copying nothing. */
        private static byte[] delta(long baseSize, byte[] result) {
            var delta = new ByteArrayOutputStream();
            size(delta, baseSize);
            size(delta, result.length);
            for (int start = 0; start < result.length; start += MAX_INSERT) {
                int length = Math.min(MAX_INSERT, result.length - start);
                delta.write(length);
                delta.write(result, start, length);
            }
            return delta.toByteArray();
        }

        /** A size of a delta header, in groups of seven bits, the lowest first. */
        private static void size(ByteArrayOutputStream delta, long size) {
            long rest = size;
            do {
                int next = (int) (rest & 0x7f);
                rest >>>= 7;
                delta.write(rest == 0 ? next : next | 0x80);
            } while (rest != 0);
        }

        private static byte[] deflate(byte[] content) throws IOException {
            var deflated = new ByteArrayOutputStream();
            try (var stream = new DeflaterOutputStream(deflated)) {
                stream.write(content);
            }
            return deflated.toByteArray();
        }
    }
}
