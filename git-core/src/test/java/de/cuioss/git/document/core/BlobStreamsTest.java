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
package de.cuioss.git.document.core;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.SequenceInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;


import de.cuioss.git.document.testing.HermeticGitConfiguration;
import de.cuioss.git.document.testing.InMemory;
import de.cuioss.git.document.testing.LocalRepository;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.ObjectReader;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.lib.TreeFormatter;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * Bounded blob streams (GDR-CORE-16) against the local-repository and the in-memory fixtures of {@code git-testing}: a
 * declared length outside the limits is refused before a byte is read, a stream shorter or longer than declared is
 * refused with nothing left in the object database, an exact stream is written as one pack and read back, the same
 * content twice is one blob, and a read asks the size first and streams the content.
 */
@HermeticGitConfiguration
@EnableGeneratorController
@DisplayName("BlobStreams (GDR-CORE-16)")
class BlobStreamsTest {

    /** The directory of the object database inside a bare repository: part of git's repository layout. */
    private static final String OBJECTS = "objects";

    /** The name prefix JGit 8.0.0 {@code ObjectDirectoryPackParser} gives its temporary pack and index. */
    private static final String INCOMING = "incoming_";

    private final BlobStreams streams = new BlobStreams();

    /**
     * Generates content of a size: a generated line repeated and cut to the size.
     *
     * @param size the size in bytes
     * @return the content
     */
    static byte[] content(int size) {
        byte[] line = (Generators.letterStrings(10, 80).next() + "\n").getBytes(UTF_8);
        byte[] content = new byte[size];
        for (int index = 0; index < size; index++) {
            content[index] = line[index % line.length];
        }
        return content;
    }

    /** Content larger than the stream-file threshold of a read, so a read streams it. */
    static byte[] largeContent() {
        return content(BlobStreams.STREAM_FILE_THRESHOLD_BYTES * 3 + Generators.integers(1, 4096).next());
    }

    /** Content below the stream-file threshold of a read. */
    static byte[] smallContent() {
        return content(Generators.integers(1, 4096).next());
    }

    /** The id content has as a blob, computed without inserting it. */
    static ObjectId blobId(byte[] content) {
        try (var formatter = new ObjectInserter.Formatter()) {
            return formatter.idFor(Constants.OBJ_BLOB, content);
        }
    }

    /** A stream that fails on its first read, proving a refusal reads nothing. */
    static InputStream unreadable() {
        return new InputStream() {

            @Override
            public int read() throws IOException {
                throw new AssertionError("the stream must not be read");
            }
        };
    }

    /** A stream that yields a prefix and then fails with an {@link IOException}. */
    static InputStream failingAfter(byte[] prefix) {
        return new SequenceInputStream(new ByteArrayInputStream(prefix), new InputStream() {

            @Override
            public int read() throws IOException {
                throw new IOException("the caller's stream failed");
            }
        });
    }

    /** Every file of the object directory whose name starts with the prefix, recursively. */
    static List<Path> objectFiles(Repository repository, String prefix) throws IOException {
        try (Stream<Path> files = Files.walk(repository.getDirectory().toPath().resolve(OBJECTS))) {
            return files.filter(Files::isRegularFile)
                    .filter(file -> file.getFileName().toString().startsWith(prefix)).toList();
        }
    }

    /** The packs of the object directory. */
    static List<Path> packs(Repository repository) throws IOException {
        return objectFiles(repository, "pack-").stream().filter(file -> file.toString().endsWith(".pack")).toList();
    }

    /** The loose objects of the object directory: files below a two-digit fan-out directory. */
    static List<Path> looseObjects(Repository repository) throws IOException {
        try (Stream<Path> files = Files.walk(repository.getDirectory().toPath().resolve(OBJECTS))) {
            return files.filter(Files::isRegularFile)
                    .filter(file -> file.getParent().getFileName().toString().matches("[0-9a-f]{2}")).toList();
        }
    }

    /** Writes content and returns its id, asserting the write succeeded. */
    private String written(Repository repository, byte[] content) {
        var result = streams.write(repository, new ByteArrayInputStream(content), content.length, content.length);
        assertEquals(GitOutcome.OK, result.outcome(), "the blob is written");
        return Objects.requireNonNull(result.value());
    }

    @Nested
    @DisplayName("write")
    class Write {

        @Test
        @DisplayName("GDR-CORE-16: a declared length over the limit, negative or above the pack cap is refused unread")
        void refusedBeforeReading(@LocalRepository Repository repository) {
            long limit = Generators.integers(0, 1 << 20).next();

            var overLimit = streams.write(repository, unreadable(), limit + 1, limit);
            var negative = streams.write(repository, unreadable(), -1, limit);
            var overCap = streams.write(repository, unreadable(), BlobStreams.MAX_BLOB_BYTES + 1, Long.MAX_VALUE);

            assertAll(
                    () -> assertEquals(GitOutcome.REFUSED_BY_POLICY, overLimit.outcome(), "over the limit"),
                    () -> assertEquals("length: larger than the limit", overLimit.detail(), "names the field"),
                    () -> assertEquals(GitOutcome.REFUSED_BY_POLICY, negative.outcome(), "negative"),
                    () -> assertEquals("length: negative", negative.detail(), "names the field"),
                    () -> assertEquals(GitOutcome.REFUSED_BY_POLICY, overCap.outcome(), "above the pack cap"),
                    () -> assertEquals("length: larger than a blob may be", overCap.detail(), "names the field"),
                    () -> assertNull(overLimit.value(), "no blob id"),
                    () -> assertTrue(packs(repository).isEmpty(), "no pack is written"));
        }

        @Test
        @DisplayName("GDR-CORE-16: a stream shorter than declared is refused, nothing is left in the object database")
        void shortStreamRefused(@LocalRepository Repository repository) {
            var content = largeContent();

            var result = streams.write(repository, new ByteArrayInputStream(content), content.length + 1L,
                    content.length + 1L);

            assertAll(
                    () -> assertEquals(GitOutcome.REFUSED_BY_POLICY, result.outcome(), "the short stream is refused"),
                    () -> assertEquals("stream: shorter than the declared length", result.detail(),
                            "names the field and the reason"),
                    () -> assertTrue(packs(repository).isEmpty(), "no pack is kept"),
                    () -> assertTrue(objectFiles(repository, INCOMING).isEmpty(), "no temporary pack is left"),
                    () -> assertTrue(looseObjects(repository).isEmpty(), "no loose object is written"),
                    () -> assertFalse(repository.getObjectDatabase().has(blobId(content)),
                            "the content is not in the object database"));
        }

        @Test
        @DisplayName("GDR-CORE-16: a stream longer than declared is refused, nothing is left in the object database")
        void longStreamRefused(@LocalRepository Repository repository) {
            var content = largeContent();
            var declared = Arrays.copyOf(content, content.length - 1);

            var result = streams.write(repository, new ByteArrayInputStream(content), declared.length,
                    content.length);

            assertAll(
                    () -> assertEquals(GitOutcome.REFUSED_BY_POLICY, result.outcome(), "the long stream is refused"),
                    () -> assertEquals("stream: longer than the declared length", result.detail(),
                            "names the field and the reason"),
                    () -> assertTrue(packs(repository).isEmpty(), "no pack is kept"),
                    () -> assertTrue(objectFiles(repository, INCOMING).isEmpty(), "no temporary pack is left"),
                    () -> assertFalse(repository.getObjectDatabase().has(blobId(declared)),
                            "the declared prefix is not in the object database"));
        }

        @Test
        @DisplayName("GDR-CORE-16: a failure of the caller's stream is FAILED naming the class, nothing is kept")
        void callerStreamFailure(@LocalRepository Repository repository) {
            var content = largeContent();

            var result = streams.write(repository, failingAfter(content), content.length + 10L, content.length + 10L);

            assertAll(
                    () -> assertEquals(GitOutcome.FAILED, result.outcome(), "the failure is reported"),
                    () -> assertEquals("IOException", result.detail(), "the detail is the exception class only"),
                    () -> assertTrue(packs(repository).isEmpty(), "no pack is kept"),
                    () -> assertTrue(objectFiles(repository, INCOMING).isEmpty(), "no temporary pack is left"));
        }

        @Test
        @DisplayName("GDR-CORE-16: an exact stream is written as one pack, no loose object, and reads back whole")
        void exactStreamWrittenAsPack(@LocalRepository Repository repository) {
            var content = largeContent();

            var result = streams.write(repository, new ByteArrayInputStream(content), content.length,
                    content.length + 1L);

            var id = Objects.requireNonNull(result.value(), "the blob is written");
            assertAll(
                    () -> assertEquals(GitOutcome.OK, result.outcome(), "the blob is written"),
                    () -> assertNull(result.detail(), "a success carries no detail"),
                    () -> assertEquals(blobId(content).name(), id, "the value is the blob's id"),
                    () -> assertEquals(1, packs(repository).size(), "the blob is one pack"),
                    () -> assertTrue(looseObjects(repository).isEmpty(), "no loose object is written"),
                    () -> assertTrue(objectFiles(repository, INCOMING).isEmpty(), "no temporary pack is left"),
                    () -> assertArrayEquals(content, repository.open(ObjectId.fromString(id)).getBytes(),
                            "the blob reads back whole"));
        }

        @Test
        @DisplayName("GDR-CORE-16: empty content is written as the empty blob")
        void emptyContent(@LocalRepository Repository repository) {
            var result = streams.write(repository, new ByteArrayInputStream(new byte[0]), 0, 0);

            assertAll(
                    () -> assertEquals(GitOutcome.OK, result.outcome(), "the empty blob is written"),
                    () -> assertEquals(blobId(new byte[0]).name(), result.value(), "the id of the empty blob"),
                    () -> assertTrue(repository.getObjectDatabase().has(blobId(new byte[0])), "the blob exists"));
        }

        @Test
        @DisplayName("GDR-CORE-16: the same content above 64 KiB twice is one blob, the second write stores nothing")
        void existingBlobSkipped(@LocalRepository Repository repository) throws Exception {
            var content = largeContent();
            var first = written(repository, content);
            var packsBefore = packs(repository);

            var second = written(repository, content);

            assertAll(
                    () -> assertTrue(content.length > BlobStreams.STREAM_FILE_THRESHOLD_BYTES, "above 64 KiB"),
                    () -> assertEquals(first, second, "the same id"),
                    () -> assertEquals(packsBefore, packs(repository), "no second pack"),
                    () -> assertTrue(looseObjects(repository).isEmpty(), "no loose object is written"),
                    () -> assertTrue(objectFiles(repository, INCOMING).isEmpty(), "no temporary pack is left"));
        }

        @Test
        @DisplayName("GDR-CORE-16: an in-memory repository takes the same path, written, refused and skipped alike")
        void inMemory(@InMemory Repository repository) {
            var content = largeContent();

            var first = written(repository, content);
            var second = written(repository, content);
            var shortStream = streams.write(repository, new ByteArrayInputStream(content), content.length + 1L,
                    content.length + 1L);
            var other = smallContent();
            var longStream = streams.write(repository, new ByteArrayInputStream(other), other.length - 1L,
                    other.length);

            assertAll(
                    () -> assertEquals(blobId(content).name(), first, "the blob's id"),
                    () -> assertEquals(first, second, "the same content is one blob"),
                    () -> assertArrayEquals(content, repository.open(ObjectId.fromString(first)).getBytes(),
                            "the blob reads back whole"),
                    () -> assertEquals(GitOutcome.REFUSED_BY_POLICY, shortStream.outcome(), "short is refused"),
                    () -> assertEquals(GitOutcome.REFUSED_BY_POLICY, longStream.outcome(), "long is refused"),
                    () -> assertFalse(repository.getObjectDatabase().has(
                            blobId(Arrays.copyOf(other, other.length - 1))), "nothing of the long stream"));
        }

        @Test
        @DisplayName("GDR-CORE-16: a negative limit and null arguments are programming errors")
        void argumentChecks(@InMemory Repository repository) {
            var content = new ByteArrayInputStream(new byte[0]);
            Repository noRepository = nullValue();
            InputStream noContent = nullValue();

            assertAll(
                    () -> assertThrows(IllegalArgumentException.class, () -> streams.write(repository, content, 0, -1)),
                    () -> assertThrows(NullPointerException.class, () -> streams.write(noRepository, content, 0, 0)),
                    () -> assertThrows(NullPointerException.class, () -> streams.write(repository, noContent, 0, 0)));
        }
    }

    @Nested
    @DisplayName("read")
    class Read {

        @Test
        @DisplayName("GDR-CORE-16: a blob within the limit is opened as a stream of its content and size")
        void openStreamsContent(@LocalRepository Repository repository) throws Exception {
            var content = largeContent();
            var id = ObjectId.fromString(written(repository, content));

            try (ObjectReader reader = repository.newObjectReader()) {
                int threshold = reader.getStreamFileThreshold();
                var result = streams.open(reader, id, content.length);

                try (var open = Objects.requireNonNull(result.value(), "the blob is opened")) {
                    assertAll(
                            () -> assertEquals(GitOutcome.OK, result.outcome(), "the blob is opened"),
                            () -> assertEquals(id.name(), open.blobId(), "the id"),
                            () -> assertEquals(content.length, open.size(), "the size"),
                            () -> assertArrayEquals(content, open.stream().readAllBytes(), "the content"),
                            () -> assertFalse(open.toString().contains(new String(content, 0, 10, UTF_8)),
                                    "the rendering names no content"),
                            () -> assertEquals(threshold, reader.getStreamFileThreshold(),
                                    "the reader's threshold is restored"));
                }
            }
        }

        @Test
        @DisplayName("GDR-CORE-16: a blob over the limit is refused unopened, the same on an in-memory repository")
        void overLimitRefused(@LocalRepository Repository repository, @InMemory Repository memory) {
            var content = largeContent();
            var onDisk = ObjectId.fromString(written(repository, content));
            var inMemory = ObjectId.fromString(written(memory, content));

            try (ObjectReader reader = repository.newObjectReader();
                 ObjectReader memoryReader = memory.newObjectReader()) {
                var refused = streams.open(reader, onDisk, content.length - 1L);
                var refusedInMemory = streams.open(memoryReader, inMemory, content.length - 1L);

                assertAll(
                        () -> assertEquals(GitOutcome.REFUSED_BY_POLICY, refused.outcome(), "refused"),
                        () -> assertEquals("blob: larger than the limit", refused.detail(), "names the field"),
                        () -> assertNull(refused.value(), "nothing is opened"),
                        () -> assertEquals(GitOutcome.REFUSED_BY_POLICY, refusedInMemory.outcome(),
                                "refused in memory"));
            }
        }

        @Test
        @DisplayName("GDR-CORE-16: a blob is copied into a stream with the count of the bytes copied")
        void copyIntoStream(@InMemory Repository repository) {
            var content = largeContent();
            var id = ObjectId.fromString(written(repository, content));
            var target = new ByteArrayOutputStream();

            try (ObjectReader reader = repository.newObjectReader()) {
                var result = streams.copy(reader, id, content.length, target);

                assertAll(
                        () -> assertEquals(GitOutcome.OK, result.outcome(), "the blob is copied"),
                        () -> assertEquals(content.length, result.value(), "the count of the bytes copied"),
                        () -> assertArrayEquals(content, target.toByteArray(), "the content"));
            }
        }

        @Test
        @DisplayName("GDR-CORE-16: a copy of a blob over the limit writes nothing into the target")
        void copyOverLimitRefused(@InMemory Repository repository) {
            var content = smallContent();
            var id = ObjectId.fromString(written(repository, content));
            var target = new ByteArrayOutputStream();

            try (ObjectReader reader = repository.newObjectReader()) {
                var result = streams.copy(reader, id, content.length - 1L, target);

                assertAll(
                        () -> assertEquals(GitOutcome.REFUSED_BY_POLICY, result.outcome(), "refused"),
                        () -> assertEquals(0, target.size(), "nothing is written into the target"));
            }
        }

        @Test
        @DisplayName("GDR-CORE-16: a target that fails is a failure naming the class, with the bytes before it written")
        void copyIntoFailingTarget(@InMemory Repository repository) {
            var content = largeContent();
            var id = ObjectId.fromString(written(repository, content));
            var accepted = new ByteArrayOutputStream();
            var target = new OutputStream() {

                @Override
                public void write(int octet) throws IOException {
                    write(new byte[]{(byte) octet}, 0, 1);
                }

                @Override
                public void write(byte[] bytes, int offset, int length) throws IOException {
                    if (accepted.size() > 0) {
                        throw new IOException("the caller's target failed");
                    }
                    accepted.write(bytes, offset, length);
                }
            };

            try (ObjectReader reader = repository.newObjectReader()) {
                var result = streams.copy(reader, id, content.length, target);

                assertAll(
                        () -> assertEquals(GitResult.of(GitOutcome.FAILED, "IOException"), result, "the failure"),
                        () -> assertArrayEquals(Arrays.copyOf(content, accepted.size()), accepted.toByteArray(),
                                "the bytes before the failure"),
                        () -> assertTrue(accepted.size() < content.length, "the copy ended at the failure"));
            }
        }

        @Test
        @DisplayName("GDR-CORE-16: a missing object or one that is no blob is not found")
        void missingOrNoBlob(@InMemory Repository repository) throws Exception {
            ObjectId tree;
            try (ObjectInserter inserter = repository.newObjectInserter()) {
                tree = inserter.insert(new TreeFormatter());
                inserter.flush();
            }
            var missing = blobId(smallContent());

            try (ObjectReader reader = repository.newObjectReader()) {
                var absent = streams.open(reader, missing, Long.MAX_VALUE);
                var noBlob = streams.open(reader, tree, Long.MAX_VALUE);
                var copied = streams.copy(reader, missing, Long.MAX_VALUE, new ByteArrayOutputStream());

                assertAll(
                        () -> assertEquals(GitOutcome.NOT_FOUND, absent.outcome(), "missing"),
                        () -> assertEquals("blob: not found", absent.detail(), "names the field"),
                        () -> assertEquals(GitOutcome.NOT_FOUND, noBlob.outcome(), "no blob"),
                        () -> assertEquals(GitOutcome.NOT_FOUND, copied.outcome(), "missing on copy"));
            }
        }

        @Test
        @DisplayName("GDR-CORE-16: a negative limit and null arguments are programming errors")
        void argumentChecks(@InMemory Repository repository) {
            var id = blobId(smallContent());
            ObjectReader noReader = nullValue();
            ObjectId noBlob = nullValue();
            OutputStream noTarget = nullValue();

            try (ObjectReader reader = repository.newObjectReader()) {
                assertAll(
                        () -> assertThrows(IllegalArgumentException.class, () -> streams.open(reader, id, -1)),
                        () -> assertThrows(NullPointerException.class, () -> streams.open(noReader, id, 0)),
                        () -> assertThrows(NullPointerException.class, () -> streams.open(reader, noBlob, 0)),
                        () -> assertThrows(NullPointerException.class, () -> streams.copy(reader, id, 0, noTarget)));
            }
        }
    }

    /** Passes {@code null} where the signature forbids it, to exercise the null checks. */
    @SuppressWarnings("unchecked")
    private static <T> T nullValue() {
        @Nullable Object value = null;
        return (T) value;
    }
}
