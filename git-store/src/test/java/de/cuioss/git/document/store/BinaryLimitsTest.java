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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.Period;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.JGitRepositoryOperations;
import de.cuioss.git.document.core.RemotePolicy;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.storage.file.FileRepositoryBuilder;
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The limits, checks and transforms of an upload (GDR-STORE-27) against a {@code git-testing} local remote: the
 * configured {@code store.binaries.max-size} checked against the declared length before a byte is read, a use's limit
 * that lowers it and never raises it, a {@link BinaryCheck} that sees the content while it streams and refuses it, and
 * a {@link BinaryCheck.Transform} bounded to 1 MiB in memory. Every refusal is a result, nothing referenced.
 * <p>
 * Sizes, names and contents are generated; the configuration key, the reference prefix and the details are the
 * specified vocabulary and kept as literals.
 */
@EnableGeneratorController
@DisplayName("StoreWriter binary limits and checks (GDR-STORE-27)")
class BinaryLimitsTest {

    private static final StoreResult.PassedOn REFUSED_BY_POLICY = new StoreResult.PassedOn(GitOutcome.REFUSED_BY_POLICY);

    @TempDir
    Path temp;

    private final TestPersonDirectory persons = new TestPersonDirectory();

    private static String word() {
        return Generators.strings("abcdefghijklmnopqrstuvwxyz", 6, 16).next();
    }

    private static <V> V value(StoreResult<V> result) {
        assertTrue(result.isOk(), () -> "accepted: " + result.detail());
        return Objects.requireNonNull(result.value(), "a success carries its value");
    }

    private static byte[] content(int length) {
        byte[] content = new byte[length];
        for (int index = 0; index < length; index++) {
            content[index] = (byte) Generators.integers(0, 255).next().intValue();
        }
        return content;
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

    /** The writer under test with its clone directory. */
    private record Fixture(StoreWriter writer, Path gitDir) implements AutoCloseable {

        List<String> uploadReferences() throws IOException {
            try (Repository clone = new FileRepositoryBuilder().setGitDir(gitDir.toFile()).setMustExist(true)
                         .build()) {
                return clone.getRefDatabase().getRefsByPrefix(StoreReferences.UPLOADS).stream()
                        .map(Ref::getName).toList();
            }
        }

        /** The content of the blob the one upload reference of the clone points at. */
        byte[] uploadedContent() throws IOException {
            try (Repository clone = new FileRepositoryBuilder().setGitDir(gitDir.toFile()).setMustExist(true)
                         .build()) {
                List<Ref> uploads = clone.getRefDatabase().getRefsByPrefix(StoreReferences.UPLOADS);
                assertEquals(1, uploads.size(), "one upload reference");
                return clone.open(Objects.requireNonNull(uploads.getFirst().getObjectId())).getBytes();
            }
        }

        @Override
        public void close() {
            writer.close();
        }
    }

    private Fixture open(LocalRemote remote, long maxSize) {
        var storeRepository = new StoreRepository(word(), remote.uri().toString(), word(), null);
        var gitDir = temp.resolve(word() + ".git");
        var user = new TechnicalUser(word(), null, new UsernamePasswordCredentialsProvider(word(), word()));
        var writer = value(StoreWriter.open(storeRepository, gitDir, user, configuration(maxSize), List.of(),
                new StoreProviders(TestKeys.ed25519().source(), persons, null),
                new JGitRepositoryOperations(RemotePolicy.localOnly()), Clock.fixed(Instant.now(), ZoneOffset.UTC)));
        return new Fixture(writer, gitDir);
    }

    /** A stream that records whether it was read and holds no byte. */
    private static final class Untouched extends InputStream {

        private boolean read;

        @Override
        public int read() {
            read = true;
            return -1;
        }

        @Override
        public int read(byte[] buffer, int offset, int length) {
            read = true;
            return -1;
        }
    }

    /** A check that records every byte it sees and answers a fixed decision. */
    private static final class Recording implements BinaryCheck {

        private final ByteArrayOutputStream seen = new ByteArrayOutputStream();
        private final boolean decision;
        private boolean asked;

        private Recording(boolean decision) {
            this.decision = decision;
        }

        @Override
        public void update(byte[] buffer, int offset, int length) {
            assertFalse(asked, "every piece is seen before the decision");
            seen.write(buffer, offset, length);
        }

        @Override
        public boolean accepted() {
            asked = true;
            return decision;
        }
    }

    @Nested
    @DisplayName("Limits")
    class Limits {

        @Test
        @DisplayName("GDR-STORE-27: a declared length above the configured limit is refused unread, nothing referenced")
        void aboveConfiguredLimitIsRefusedUnread(@Remote LocalRemote remote) {
            long maxSize = Generators.longs(1, 1_000_000).next();

            try (var fixture = open(remote, maxSize)) {
                var stream = new Untouched();
                var result = fixture.writer().binaries().upload(stream, maxSize + 1);

                assertAll(
                        () -> assertEquals(REFUSED_BY_POLICY, result.outcome(), "above the configured limit"),
                        () -> assertEquals("length: larger than the limit", result.detail(), "naming the field"),
                        () -> assertFalse(stream.read, "not a byte read"),
                        () -> assertEquals(List.of(), fixture.uploadReferences(), "nothing referenced"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-27: a use's limit lowers the configured one, a length above it refused unread")
        void lowerLimitRefusesUnread(@Remote LocalRemote remote) {
            long lower = Generators.longs(1, 100_000).next();

            try (var fixture = open(remote, lower * 2)) {
                var stream = new Untouched();
                var result = fixture.writer().binaries().upload(stream, lower + 1, lower, BinaryCheck.none());

                assertAll(
                        () -> assertEquals(REFUSED_BY_POLICY, result.outcome(), "above the use's limit"),
                        () -> assertFalse(stream.read, "not a byte read"),
                        () -> assertEquals(List.of(), fixture.uploadReferences(), "nothing referenced"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-27: a use's limit above the configured one never raises it")
        void higherLimitNeverRaises(@Remote LocalRemote remote) {
            long maxSize = Generators.longs(1, 100_000).next();

            try (var fixture = open(remote, maxSize)) {
                var stream = new Untouched();
                var result = fixture.writer().binaries().upload(stream, maxSize + 1,
                        maxSize + Generators.longs(2, Long.MAX_VALUE - maxSize).next(), BinaryCheck.none());

                assertAll(
                        () -> assertEquals(REFUSED_BY_POLICY, result.outcome(), "the configured limit stands"),
                        () -> assertFalse(stream.read, "not a byte read"),
                        () -> assertEquals(List.of(), fixture.uploadReferences(), "nothing referenced"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-27: a content of exactly the lowered limit is uploaded")
        void exactlyTheLoweredLimitIsUploaded(@Remote LocalRemote remote) {
            var content = content(Generators.integers(1, 4096).next());

            try (var fixture = open(remote, content.length * 2L)) {
                var handle = value(fixture.writer().binaries().upload(new ByteArrayInputStream(content), content.length,
                        content.length, BinaryCheck.none()));

                assertAll(
                        () -> assertEquals(content.length, handle.size(), "the size"),
                        () -> assertEquals(1, fixture.uploadReferences().size(), "one upload reference"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-27: a negative limit of a use is a programming error")
        void negativeLimitThrows(@Remote LocalRemote remote) {
            long negative = -Generators.longs(1, Long.MAX_VALUE).next();

            try (var fixture = open(remote, BinaryCheck.TRANSFORM_LIMIT_BYTES)) {
                var binaries = fixture.writer().binaries();
                var stream = new Untouched();
                var check = BinaryCheck.none();
                assertThrows(IllegalArgumentException.class, () -> binaries.upload(stream, 0, negative, check),
                        "a negative limit");
            }
        }
    }

    @Nested
    @DisplayName("Checks")
    class Checks {

        @Test
        @DisplayName("GDR-STORE-27: a check sees the whole content while it streams and keeps the upload it accepts")
        void acceptedCheckSeesTheContent(@Remote LocalRemote remote) {
            var content = content(Generators.integers(70_000, 140_000).next());
            var check = new Recording(true);

            try (var fixture = open(remote, StoreConfiguration.Binaries.DEFAULT_MAX_SIZE)) {
                var handle = value(fixture.writer().binaries().upload(new ByteArrayInputStream(content), content.length,
                        content.length, check));

                assertAll(
                        () -> assertArrayEquals(content, check.seen.toByteArray(), "every byte, in order"),
                        () -> assertTrue(check.asked, "the check decided"),
                        () -> assertEquals(content.length, handle.size(), "the size"),
                        () -> assertEquals(1, fixture.uploadReferences().size(), "one upload reference"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-27: a refusing check ends the upload as MALFORMED, nothing referenced")
        void refusingCheckIsAResult(@Remote LocalRemote remote) {
            var content = content(Generators.integers(1, 8192).next());
            var check = new Recording(false);

            try (var fixture = open(remote, StoreConfiguration.Binaries.DEFAULT_MAX_SIZE)) {
                var result = fixture.writer().binaries().upload(new ByteArrayInputStream(content), content.length,
                        StoreConfiguration.Binaries.DEFAULT_MAX_SIZE, check);

                assertAll(
                        () -> assertEquals(StoreOutcome.MALFORMED, result.outcome(), "refused by the check"),
                        () -> assertEquals(Uploads.REFUSED_BY_CHECK, result.detail(), "naming the field"),
                        () -> assertArrayEquals(content, check.seen.toByteArray(), "the check saw the content"),
                        () -> assertEquals(List.of(), fixture.uploadReferences(), "nothing referenced"));
            }
        }
    }

    @Nested
    @DisplayName("Transforms")
    class Transforms {

        @Test
        @DisplayName("GDR-STORE-27: a declared length above 1 MiB is refused unread for a transform")
        void transformAboveOneMebibyteIsRefusedUnread(@Remote LocalRemote remote) {
            long length = BinaryCheck.TRANSFORM_LIMIT_BYTES + Generators.longs(1, 1_000_000).next();

            try (var fixture = open(remote, StoreConfiguration.Binaries.DEFAULT_MAX_SIZE)) {
                var stream = new Untouched();
                var result = fixture.writer().binaries().upload(stream, length, StoreConfiguration.Binaries.DEFAULT_MAX_SIZE,
                        BinaryCheck.none(), bytes -> bytes);

                assertAll(
                        () -> assertEquals(REFUSED_BY_POLICY, result.outcome(), "above the transform bound"),
                        () -> assertEquals(Uploads.LENGTH_TOO_LARGE, result.detail(), "naming the field"),
                        () -> assertFalse(stream.read, "not a byte read"),
                        () -> assertEquals(List.of(), fixture.uploadReferences(), "nothing referenced"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-27: a transformed content above 1 MiB is refused, nothing written or referenced")
        void transformedAboveOneMebibyteIsRefused(@Remote LocalRemote remote) {
            var content = content(Generators.integers(1, 4096).next());
            var grown = new byte[BinaryCheck.TRANSFORM_LIMIT_BYTES + Generators.integers(1, 4096).next()];

            try (var fixture = open(remote, StoreConfiguration.Binaries.DEFAULT_MAX_SIZE)) {
                var result = fixture.writer().binaries().upload(new ByteArrayInputStream(content), content.length,
                        StoreConfiguration.Binaries.DEFAULT_MAX_SIZE, BinaryCheck.none(), bytes -> grown);

                assertAll(
                        () -> assertEquals(REFUSED_BY_POLICY, result.outcome(), "above the transform bound"),
                        () -> assertEquals(Uploads.TRANSFORMED_TOO_LARGE, result.detail(), "naming the field"),
                        () -> assertEquals(List.of(), fixture.uploadReferences(), "nothing referenced"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-27: a transform stores the content it returns, the check seeing the content uploaded")
        void transformStoresItsResult(@Remote LocalRemote remote) {
            // lower-case letters and their upper case: distinct contents of equal length
            String letters = word();
            var content = letters.getBytes(StandardCharsets.UTF_8);
            var transformed = letters.toUpperCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8);
            var check = new Recording(true);

            try (var fixture = open(remote, StoreConfiguration.Binaries.DEFAULT_MAX_SIZE)) {
                var handle = value(fixture.writer().binaries().upload(new ByteArrayInputStream(content), content.length,
                        StoreConfiguration.Binaries.DEFAULT_MAX_SIZE, check, bytes -> transformed));

                assertAll(
                        () -> assertEquals(content.length, transformed.length, "equal lengths"),
                        () -> assertFalse(Arrays.equals(content, transformed), "distinct contents"),
                        () -> assertEquals(transformed.length, handle.size(), "the size of the transformed content"),
                        () -> assertArrayEquals(content, check.seen.toByteArray(), "the check saw the upload"),
                        () -> assertArrayEquals(transformed, fixture.uploadedContent(),
                                "the stored blob is the transformed content"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-27: a check refusing before a transform writes nothing")
        void refusingCheckBeforeTransform(@Remote LocalRemote remote) {
            var content = content(Generators.integers(1, 4096).next());

            try (var fixture = open(remote, StoreConfiguration.Binaries.DEFAULT_MAX_SIZE)) {
                var result = fixture.writer().binaries().upload(new ByteArrayInputStream(content), content.length,
                        StoreConfiguration.Binaries.DEFAULT_MAX_SIZE, new Recording(false), bytes -> fail("no transform after a refusal"));

                assertAll(
                        () -> assertEquals(StoreOutcome.MALFORMED, result.outcome(), "refused by the check"),
                        () -> assertEquals(List.of(), fixture.uploadReferences(), "nothing referenced"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-27: a stream that differs from its declared length is refused for a transform")
        void lengthMismatchForTransform(@Remote LocalRemote remote) {
            var content = content(Generators.integers(2, 4096).next());

            try (var fixture = open(remote, StoreConfiguration.Binaries.DEFAULT_MAX_SIZE)) {
                var writer = fixture.writer();
                var shorter = writer.binaries().upload(new ByteArrayInputStream(content), content.length + 1L,
                        StoreConfiguration.Binaries.DEFAULT_MAX_SIZE, BinaryCheck.none(), bytes -> bytes);
                var longer = writer.binaries().upload(new ByteArrayInputStream(content), content.length - 1L,
                        StoreConfiguration.Binaries.DEFAULT_MAX_SIZE, BinaryCheck.none(), bytes -> bytes);
                var negative = writer.binaries().upload(new ByteArrayInputStream(content), -1,
                        StoreConfiguration.Binaries.DEFAULT_MAX_SIZE, BinaryCheck.none(), bytes -> bytes);

                assertAll(
                        () -> assertEquals(Uploads.STREAM_SHORT, shorter.detail(), "a shorter stream"),
                        () -> assertEquals(Uploads.STREAM_LONG, longer.detail(), "a longer stream"),
                        () -> assertEquals(Uploads.LENGTH_NEGATIVE, negative.detail(), "a negative length"),
                        () -> assertEquals(List.of(), fixture.uploadReferences(), "nothing referenced"));
            }
        }
    }
}
