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
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.Period;
import java.time.ZoneOffset;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.JGitRepositoryOperations;
import de.cuioss.git.document.core.RemotePolicy;
import de.cuioss.git.document.store.DocumentCollection.Kind;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import jdk.jfr.consumer.RecordedEvent;
import jdk.jfr.consumer.RecordingStream;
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
import org.eclipse.jgit.util.sha1.SHA1;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The done-when test of binary streaming (GDR-STORE-27): a binary streams through upload, save (the push to a
 * {@code git-testing} local remote) and download without any buffer of its size being allocated, and a binary above the
 * configured limit at read time is refused as a result.
 * <p>
 * <b>How the test proves that no buffer of the content's size is allocated.</b> Each of the three phases runs under a
 * JDK Flight Recorder stream ({@link LargestAllocation}) that receives the events {@code jdk.ObjectAllocationOutsideTLAB}
 * and {@code jdk.ObjectAllocationInNewTLAB} of every thread of the JVM, the in-process receiving side of the local remote
 * included. An allocation either fits the current thread-local allocation buffer, which holds far less than the
 * content, or raises one of the two events with its size; so every array of a size near the content's is seen. The test
 * asserts that the largest allocation of each phase stays below {@value #LARGEST_ALLOWED_BYTES} bytes, a quarter of the
 * content of {@value #CONTENT_BYTES} bytes, which the test generates on the fly and never holds itself. A phase that
 * held the content whole, in one array or in the growing arrays of a buffer, which pass through half its size, fails
 * the assertion. A control first allocates an array of the content's size under the same recorder and asserts that it
 * is seen, so the measurement cannot pass for want of events. The assertion depends on no heap size, so it holds under
 * the heap settings of every CI Java version.
 * <p>
 * The content is below the 50 MiB process-wide stream-file threshold of JGit 8.0.0, below which JGit loads a loose object
 * into memory when a push or a read opens it, so the test fails for an upload that stores the blob loose; the limit is
 * raised above it.
 * <p>
 * Content, names and ids are generated; the configuration key and the reference prefixes are the specified vocabulary
 * and kept as literals.
 */
@EnableGeneratorController
@DisplayName("StoreWriter binary streaming (GDR-STORE-27)")
class BinaryStreamingTest {

    /** The size of the content: 40 MiB, below the 50 MiB stream-file threshold of JGit 8.0.0. */
    static final int CONTENT_BYTES = 40 * 1024 * 1024;

    /** The largest single allocation a phase may make: a quarter of the content. */
    static final long LARGEST_ALLOWED_BYTES = CONTENT_BYTES / 4L;

    /** The configured limit: 48 MiB, raised above the content. */
    static final long LIMIT_BYTES = 48L * 1024 * 1024;

    /** The event of an allocation outside a thread-local allocation buffer. */
    private static final String OUTSIDE_TLAB = "jdk.ObjectAllocationOutsideTLAB";

    /** The event of an allocation that opens a new thread-local allocation buffer. */
    private static final String IN_NEW_TLAB = "jdk.ObjectAllocationInNewTLAB";

    private static final Attestation ATTESTATION = Attestation.empty();

    @TempDir
    Path temp;

    private final TestPersonDirectory persons = new TestPersonDirectory();

    /** Where the control allocation is kept, so the JIT cannot remove it. */
    private byte[] sink = new byte[0];

    private static String word() {
        return Generators.strings("abcdefghijklmnopqrstuvwxyz", 6, 16).next();
    }

    private static String pseudonym() {
        return Generators.strings("abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789-", 8, 24).next();
    }

    private static <V> V value(StoreResult<V> result) {
        assertTrue(result.isOk(), () -> "accepted: " + result.detail());
        return Objects.requireNonNull(result.value(), "a success carries its value");
    }

    private static StoreConfiguration configuration(long maxSize) {
        Map<String, Object> tree = new LinkedHashMap<>();
        tree.put("save", Map.of("max-attempts", Generators.integers(1, 10).next()));
        tree.put("drafts", Map.of("expiry", Period.ofDays(Generators.integers(1, 90).next()).toString()));
        tree.put("fetch", Map.of("interval", Duration.ofMinutes(Generators.integers(1, 60).next()).toString()));
        tree.put("signing", Map.of("key", word()));
        tree.put("store", Map.of("binaries", Map.of("max-size", maxSize)));
        return value(StoreConfiguration.from(tree, RemotePolicy.localOnly()));
    }

    private StoreWriter open(LocalRemote remote, long maxSize) {
        var storeRepository = new StoreRepository(word(), remote.uri().toString(), word(), null);
        var gitDir = temp.resolve(word() + ".git");
        var user = new TechnicalUser(word(), null, new UsernamePasswordCredentialsProvider(word(), word()));
        return value(StoreWriter.open(storeRepository, gitDir, user, configuration(maxSize), List.of(),
                new StoreProviders(TestKeys.ed25519().source(), persons, null),
                new JGitRepositoryOperations(RemotePolicy.localOnly()), Clock.fixed(Instant.now(), ZoneOffset.UTC)));
    }

    private static DocumentKey key() {
        var collection = value(DocumentCollection.of("c" + word(), Kind.PER_DOCUMENT));
        return value(DocumentKey.of(collection, Ulid.next()));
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

    /**
     * A content of a given length generated on the fly from a seed by a xorshift sequence: not compressible, never
     * held whole. Two instances of one seed and length yield the same bytes.
     */
    private static final class Generated extends InputStream {

        private final long length;
        private long state;
        private long position;

        private Generated(long seed, long length) {
            this.state = seed == 0 ? 1 : seed;
            this.length = length;
        }

        private byte next() {
            state ^= state << 13;
            state ^= state >>> 7;
            state ^= state << 17;
            position++;
            return (byte) state;
        }

        @Override
        public int read() {
            return position < length ? next() & 0xFF : -1;
        }

        @Override
        public int read(byte[] buffer, int offset, int count) {
            if (position >= length) {
                return -1;
            }
            int n = (int) Math.min(count, length - position);
            for (int index = 0; index < n; index++) {
                buffer[offset + index] = next();
            }
            return n;
        }
    }

    /** The blob id of a generated content, computed by streaming it once through SHA-1. */
    private static String blobId(long seed, long length) throws IOException {
        SHA1 digest = SHA1.newInstance().setDetectCollision(false);
        digest.update(("blob " + length + "\0").getBytes(StandardCharsets.US_ASCII));
        try (var content = new Generated(seed, length)) {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = content.read(buffer, 0, buffer.length)) >= 0) {
                digest.update(buffer, 0, read);
            }
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    /** An output that hashes what it receives as the content of a blob and keeps none of it. */
    private static final class Hashing extends OutputStream {

        private final SHA1 digest = SHA1.newInstance().setDetectCollision(false);
        private long count;

        private Hashing(long length) {
            digest.update(("blob " + length + "\0").getBytes(StandardCharsets.US_ASCII));
        }

        @Override
        public void write(int value) {
            digest.update((byte) value);
            count++;
        }

        @Override
        public void write(byte[] buffer, int offset, int length) {
            digest.update(buffer, offset, length);
            count += length;
        }

        String blobId() {
            return HexFormat.of().formatHex(digest.digest());
        }
    }

    /**
     * The largest allocation of every thread of the JVM while it records: a JDK Flight Recorder stream of the events
     * {@value #OUTSIDE_TLAB} and {@value #IN_NEW_TLAB}, each carrying the size of the allocation that raised it.
     */
    private static final class LargestAllocation implements AutoCloseable {

        private final RecordingStream stream = new RecordingStream();
        private final AtomicLong largest = new AtomicLong();
        private final AtomicReference<String> largestType = new AtomicReference<>("none");

        private LargestAllocation() {
            stream.enable(OUTSIDE_TLAB);
            stream.enable(IN_NEW_TLAB);
            stream.onEvent(OUTSIDE_TLAB, this::onAllocation);
            stream.onEvent(IN_NEW_TLAB, this::onAllocation);
            stream.startAsync();
        }

        private void onAllocation(RecordedEvent event) {
            long size = event.getLong("allocationSize");
            if (largest.accumulateAndGet(size, Math::max) == size) {
                largestType.set(event.getClass("objectClass").getName() + " on " + event.getThread().getJavaName());
            }
        }

        /** Stops the recording once every event of it was handled, and returns the largest size seen. */
        private long stop() {
            stream.stop();
            return largest.get();
        }

        @Override
        public void close() {
            stream.close();
        }
    }

    /** Runs a phase while recording, and asserts that no allocation of it reached the allowed size. */
    private static <V> V recorded(String phase, Supplier<V> run) {
        try (var recorder = new LargestAllocation()) {
            V result = run.get();
            long largest = recorder.stop();
            assertTrue(largest < LARGEST_ALLOWED_BYTES, () -> "the largest allocation of " + phase + " is " + largest
                    + " bytes (" + recorder.largestType.get() + "), at least " + LARGEST_ALLOWED_BYTES);
            return result;
        }
    }

    @Test
    @DisplayName("the recorder sees an allocation of the content's size")
    void recorderSeesAContentSizedAllocation() {
        var recorder = new LargestAllocation();
        try (recorder) {
            sink = new byte[CONTENT_BYTES];
            long largest = recorder.stop();

            assertAll(
                    () -> assertEquals(CONTENT_BYTES, sink.length, "the control allocation is kept"),
                    () -> assertTrue(largest >= CONTENT_BYTES,
                            () -> "the control allocation is seen, largest " + largest));
        } finally {
            sink = new byte[0];
        }
    }

    @Test
    @DisplayName("GDR-STORE-27: a binary streams through upload, save and download, no buffer of its size allocated")
    void streamsThroughUploadSaveAndDownload(@Remote LocalRemote remote) throws Exception {
        startMain(remote.repository());
        var key = key();
        var path = key.collection().name() + "/" + key.id() + "/" + word() + ".bin";
        var caller = persons.caller(pseudonym());
        long seed = Generators.longs().next();
        String expected = blobId(seed, CONTENT_BYTES);

        try (var writer = open(remote, LIMIT_BYTES)) {
            var handle = recorded("the upload",
                    () -> value(writer.binaries().upload(new Generated(seed, CONTENT_BYTES), CONTENT_BYTES)));
            var saved = recorded("the save", () -> {
                value(writer.binaries().draft(caller, key, List.of(), Map.of(path, handle), word()));
                return writer.save(caller, ATTESTATION, key, Map.of(), word());
            });
            var target = new Hashing(CONTENT_BYTES);
            var downloaded = recorded("the download", () -> {
                try (BinaryContent content = value(writer.binaries().open(key, path, StoreReferences.target(key)))) {
                    content.transferTo(target);
                    return content.id();
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            });

            assertAll(
                    () -> assertEquals(CONTENT_BYTES, handle.size(), "the size of the upload"),
                    () -> assertInstanceOf(SaveResult.Saved.class, saved, "the save is pushed"),
                    () -> assertTrue(remote.repository().getObjectDatabase().has(ObjectId.fromString(expected)),
                            "the remote holds the blob"),
                    () -> assertEquals(expected, downloaded, "the id of the downloaded blob"),
                    () -> assertEquals(CONTENT_BYTES, target.count, "every byte downloaded"),
                    () -> assertEquals(expected, target.blobId(), "the downloaded content"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-27: a binary above the configured limit at read time is refused as a result, unopened")
    void aboveLimitAtReadTimeIsRefused(@Remote LocalRemote remote) throws Exception {
        startMain(remote.repository());
        var key = key();
        var path = key.collection().name() + "/" + key.id() + "/" + word() + ".bin";
        var caller = persons.caller(pseudonym());
        int length = Generators.integers(70_000, 140_000).next();
        long seed = Generators.longs().next();

        SaveResult.Saved saved;
        try (var writer = open(remote, length)) {
            var handle = value(writer.binaries().upload(new Generated(seed, length), length));
            value(writer.binaries().draft(caller, key, List.of(), Map.of(path, handle), word()));
            saved = assertInstanceOf(SaveResult.Saved.class, writer.save(caller, ATTESTATION, key, Map.of(), word()),
                    "the save is pushed");
        }
        try (var reader = open(remote, length - 1L)) {
            var opened = reader.binaries().open(key, path, saved.commitId());

            assertAll(
                    () -> assertEquals(new StoreResult.PassedOn(GitOutcome.REFUSED_BY_POLICY), opened.outcome(),
                            "above the limit of the reading writer"),
                    () -> assertEquals("blob: larger than the limit", opened.detail(), "naming the field"));
        }
    }
}
