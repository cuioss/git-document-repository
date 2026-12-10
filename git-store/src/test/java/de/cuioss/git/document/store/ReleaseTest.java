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
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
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
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.LogRecord;
import java.util.stream.IntStream;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.core.RemotePolicy;
import de.cuioss.git.document.store.DocumentCollection.Kind;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.TestLoggerFactory;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import org.eclipse.jgit.dircache.DirCache;
import org.eclipse.jgit.dircache.DirCacheBuilder;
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
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider;
import org.eclipse.jgit.treewalk.TreeWalk;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The release of a document or numbered entry against a {@code git-testing} local remote (GDR-STORE-6): the merge into
 * {@code main} with the tags {@code v1}, {@code v2}, the entry-path-only merge of a numbered collection, the push of
 * {@code main} and the tag, {@code INCOMPLETE} with its recovery, {@code REJECTED}, the lost lease, the tag a pruning
 * fetch of a concurrent save cannot delete, and an existing tag that is never moved. {@link ScriptedRepositoryOperations}
 * fails the push of one named reference and moves the remote between fetch and push. With every log record captured
 * down to trace, no path, content or pseudonym reaches a log record or a detail (GDR-NFR-3). The release commit carries
 * the store-composed subject followed by the identity trailers (GDR-STORE-13), and a save that imitates both is never
 * taken for a release whose tag is missing.
 * <p>
 * Names, ids, pseudonyms, paths and contents are generated, long enough to appear nowhere by chance; the reference
 * layout, the message of the release commit, the outcomes and the details are the specified vocabulary and kept as
 * literals.
 */
@EnableGeneratorController
@EnableTestLogger(rootLevel = TestLogLevel.TRACE)
@DisplayName("Release (GDR-STORE-6)")
class ReleaseTest {

    /** The attempts of every test: enough for one lost lease. */
    private static final int ATTEMPTS = 3;

    /** The deadline of a wait for a thread to park on a lock. */
    private static final long PARK_SECONDS = 10;

    /** The neutral trailers of the attestation of every release and save. */
    private static final List<Trailer> TRAILERS = List.of(new Trailer("Example-Key", "example value"),
            new Trailer("Example-Level", "2"));

    /** The fixed attestation of every release and save. */
    private static final Attestation ATTESTATION = Objects.requireNonNull(
            Attestation.of(TRAILERS.toArray(Trailer[]::new)).value(), "a well-formed attestation");

    @TempDir
    Path temp;

    /** A path segment long enough to appear in no log text by chance. */
    private static String word() {
        return Generators.strings("abcdefghijklmnopqrstuvwxyz", 12, 20).next();
    }

    private static String pseudonym() {
        return Generators.strings("abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789", 16, 24).next();
    }

    /** A content long enough to appear in no log text by chance. */
    private static String content() {
        return Generators.letterStrings(24, 40).next();
    }

    private static <V> V value(StoreResult<V> result) {
        assertTrue(result.isOk(), () -> "accepted: " + result.detail());
        return Objects.requireNonNull(result.value(), "a success carries its value");
    }

    private static DocumentCollection collection(Kind kind) {
        return value(DocumentCollection.of("c" + word(), kind));
    }

    private static DocumentKey document() {
        return value(DocumentKey.of(collection(Kind.PER_DOCUMENT), Ulid.next()));
    }

    private static DocumentKey entry(DocumentCollection collection) {
        return value(DocumentKey.of(collection, "R-" + Generators.integers(1, 99_999).next()));
    }

    private static StoreConfiguration configuration() {
        return configuration(List.of());
    }

    private static StoreConfiguration configuration(List<String> requiredTrailers) {
        return configuration(requiredTrailers, ATTEMPTS);
    }

    private static StoreConfiguration configuration(List<String> requiredTrailers, int attempts) {
        Map<String, Object> tree = new LinkedHashMap<>();
        tree.put("save", Map.of("max-attempts", attempts));
        tree.put("drafts", Map.of("expiry", Period.ofDays(Generators.integers(1, 90).next()).toString()));
        tree.put("fetch", Map.of("interval", Duration.ofMinutes(Generators.integers(1, 60).next()).toString()));
        tree.put("signing", Map.of("key", word()));
        if (!requiredTrailers.isEmpty()) {
            tree.put("commit", Map.of("required-trailers", requiredTrailers));
        }
        return value(StoreConfiguration.from(tree, RemotePolicy.localOnly()));
    }

    /** The trailer block {@link #ATTESTATION} and the pseudonym produce, after the blank line. */
    private static String trailers(String pseudonym) {
        var block = new StringBuilder("Actor: ").append(pseudonym).append('\n');
        TRAILERS.forEach(trailer -> block.append(trailer.key()).append(": ").append(trailer.value()).append('\n'));
        return block.toString();
    }

    private static Map<String, String> files(String... names) {
        Map<String, String> files = new TreeMap<>();
        for (String name : names) {
            files.put(name, content());
        }
        return files;
    }

    private static Map<String, String> merged(Map<String, String> base, Map<String, String> changes) {
        Map<String, String> merged = new TreeMap<>(base);
        merged.putAll(changes);
        return merged;
    }

    /** Writes a commit holding exactly the files, nested paths included, onto a reference, forcing the reference. */
    private static ObjectId commit(Repository repository, String ref, Map<String, String> files,
            ObjectId... parents) {
        return commit(repository, ref, files, Map.of(), word(), parents);
    }

    /**
     * Writes a commit holding exactly the files, each a regular file unless the modes name another mode, with the
     * message, onto a reference, forcing the reference.
     */
    private static ObjectId commit(Repository repository, String ref, Map<String, String> files,
            Map<String, FileMode> modes, String message, ObjectId... parents) {
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            DirCache index = DirCache.newInCore();
            DirCacheBuilder builder = index.builder();
            for (Map.Entry<String, String> file : files.entrySet()) {
                var entry = new DirCacheEntry(file.getKey());
                entry.setFileMode(modes.getOrDefault(file.getKey(), FileMode.REGULAR_FILE));
                entry.setObjectId(
                        inserter.insert(Constants.OBJ_BLOB, file.getValue().getBytes(StandardCharsets.UTF_8)));
                builder.add(entry);
            }
            builder.finish();
            var commit = new CommitBuilder();
            var ident = new PersonIdent(pseudonym(), "");
            commit.setTreeId(index.writeTree(inserter));
            commit.setParentIds(parents);
            commit.setAuthor(ident);
            commit.setCommitter(ident);
            commit.setMessage(message);
            var id = inserter.insert(commit);
            inserter.flush();
            setRef(repository, ref, id);
            return id;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void setRef(Repository repository, String ref, ObjectId id) throws IOException {
        RefUpdate update = repository.updateRef(ref);
        update.setNewObjectId(id);
        update.setForceUpdate(true);
        var result = update.update();
        assertTrue(result == RefUpdate.Result.NEW || result == RefUpdate.Result.FORCED
                || result == RefUpdate.Result.FAST_FORWARD, () -> "the fixture reference is written: " + result);
    }

    private static @Nullable ObjectId tip(Repository repository, String ref) throws IOException {
        Ref found = repository.exactRef(ref);
        return found == null ? null : found.getObjectId();
    }

    private static ObjectId requiredTip(Repository repository, String ref) throws IOException {
        @Nullable ObjectId found = tip(repository, ref);
        assertNotNull(found, () -> "the reference exists: " + ref);
        return found;
    }

    private static RevCommit parse(Repository repository, ObjectId id) throws IOException {
        try (RevWalk walk = new RevWalk(repository)) {
            RevCommit commit = walk.parseCommit(id);
            walk.parseBody(commit);
            return commit;
        }
    }

    private static List<ObjectId> parents(Repository repository, ObjectId id) throws IOException {
        return List.of(parse(repository, id).getParents());
    }

    /** The files of a commit, path to content. */
    private static Map<String, String> tree(Repository repository, ObjectId id) throws IOException {
        Map<String, String> files = new TreeMap<>();
        try (TreeWalk walk = new TreeWalk(repository)) {
            walk.addTree(parse(repository, id).getTree());
            walk.setRecursive(true);
            while (walk.next()) {
                files.put(walk.getPathString(), new String(repository.open(walk.getObjectId(0)).getBytes(),
                        StandardCharsets.UTF_8));
            }
        }
        return files;
    }

    /** The modes of the files of a commit, path to mode. */
    private static Map<String, FileMode> modes(Repository repository, ObjectId id) throws IOException {
        Map<String, FileMode> modes = new TreeMap<>();
        try (TreeWalk walk = new TreeWalk(repository)) {
            walk.addTree(parse(repository, id).getTree());
            walk.setRecursive(true);
            while (walk.next()) {
                modes.put(walk.getPathString(), walk.getFileMode(0));
            }
        }
        return modes;
    }

    /** Every text a captured log record carries: message, parameters and the chain of its throwable. */
    private static List<String> logTexts() {
        List<String> texts = new ArrayList<>();
        for (LogRecord logRecord : TestLoggerFactory.getTestHandler().getRecords()) {
            texts.add(String.valueOf(logRecord.getMessage()));
            Object[] parameters = logRecord.getParameters();
            if (parameters != null) {
                for (Object parameter : parameters) {
                    texts.add(String.valueOf(parameter));
                }
            }
            for (Throwable thrown = logRecord.getThrown(); thrown != null; thrown = thrown.getCause()) {
                texts.add(String.valueOf(thrown));
            }
        }
        return texts;
    }

    /** Asserts that no log text and no detail carries one of the secrets. */
    private static void assertNothingLeaks(@Nullable String detail, List<String> secrets) {
        List<String> texts = new ArrayList<>(logTexts());
        texts.add(String.valueOf(detail));
        for (String secret : secrets) {
            assertTrue(texts.stream().noneMatch(text -> text.contains(secret)),
                    () -> "a log record or the detail carries a path, a content or a pseudonym");
        }
    }

    /** The writer under test with its transport double and its pause between lost leases, which never sleeps. */
    private record Fixture(StoreWriter writer, ScriptedRepositoryOperations operations, RecordingLeasePause pause)
            implements AutoCloseable {

        StoreResult<Release> release(Author author, DocumentKey key) {
            return writer.release(author, ATTESTATION, key);
        }

        StoreResult<Release> release(Author author, DocumentKey key, ObjectId pinned) {
            return writer.release(author, ATTESTATION, key, pinned.name());
        }

        @Override
        public void close() {
            writer.close();
        }
    }

    private Fixture open(LocalRemote remote) {
        return open(remote, TestKeys.ed25519().source());
    }

    private Fixture open(LocalRemote remote, SigningKeySource source) {
        return open(remote, source, configuration());
    }

    private Fixture open(LocalRemote remote, SigningKeySource source, StoreConfiguration configuration) {
        return open(remote, source, configuration, RecordingLeasePause.recording());
    }

    /** Opens the writer through the package-private seam, with a pause between lost leases that never sleeps. */
    private Fixture open(LocalRemote remote, SigningKeySource source, StoreConfiguration configuration,
            RecordingLeasePause pause) {
        var storeRepository = new StoreRepository(word(), remote.uri().toString(), word(), null);
        var gitDir = temp.resolve(word() + ".git");
        var user = new TechnicalUser(word(), null, new UsernamePasswordCredentialsProvider(word(), word()));
        var operations = new ScriptedRepositoryOperations();
        var now = Instant.ofEpochSecond(Generators.integers(1_000_000_000, 2_000_000_000).next());
        var writer = value(StoreWriter.open(new CloneOpening.Arguments(storeRepository, gitDir, user, configuration,
                List.of(), operations, Clock.fixed(now, ZoneOffset.UTC), pause), source));
        return new Fixture(writer, operations, pause);
    }

    /** A signing key source over a generated key that can be switched to unavailable. */
    private static final class SwitchableSource implements SigningKeySource {

        private final TestKeys.Source delegate = TestKeys.ed25519().source();
        private volatile boolean unavailable;

        void makeUnavailable() {
            unavailable = true;
        }

        int publicKeyCalls() {
            return delegate.publicKeyCalls();
        }

        @Override
        public String id() {
            return "switchable";
        }

        @Override
        public StoreResult<byte[]> sign(String keyReference, byte[] data) {
            return unavailable ? StoreResult.of(StoreOutcome.UNAVAILABLE, "switched off")
                    : delegate.sign(keyReference, data);
        }

        @Override
        public StoreResult<String> publicKey(String keyReference) {
            return unavailable ? StoreResult.of(StoreOutcome.UNAVAILABLE, "switched off")
                    : delegate.publicKey(keyReference);
        }
    }

    /** A per-document repository: {@code main} and a working branch that forked from it, both moved since. */
    private record Forked(ObjectId main, ObjectId working, Map<String, String> merged) {
    }

    private static Forked fork(Repository repository, DocumentKey key) {
        var base = files(word());
        var start = commit(repository, StoreReferences.MAIN, base);
        var documentFiles = files(key.collection().name() + "/" + key.id() + ".json");
        var working = commit(repository, StoreReferences.target(key), merged(base, documentFiles), start);
        var mainFiles = merged(base, files(word() + "m"));
        var main = commit(repository, StoreReferences.MAIN, mainFiles, start);
        return new Forked(main, working, merged(mainFiles, documentFiles));
    }

    private static String message(DocumentKey key, int version) {
        return "Release " + key.collection().name() + "/" + key.id() + " v" + version;
    }

    @Nested
    @DisplayName("The attestation of a release (GDR-STORE-13)")
    class AttestationOfARelease {

        /** Asserts that the release wrote nothing: no further fetch, no push, main unchanged and no tag. */
        private static void assertNothingWritten(Fixture fixture, int fetchesBefore, LocalRemote remote,
                DocumentKey key, Forked forked) {
            assertAll(
                    () -> assertEquals(fetchesBefore, fixture.operations().fetches().size(), "nothing was fetched"),
                    () -> assertEquals(List.of(), fixture.operations().pushes(), "nothing was pushed"),
                    () -> assertEquals(forked.main(), tip(remote.repository(), StoreReferences.MAIN),
                            "main is unchanged"),
                    () -> assertEquals(forked.working(), tip(remote.repository(), StoreReferences.target(key)),
                            "the working branch is unchanged"),
                    () -> assertNull(tip(remote.repository(), StoreReferences.releaseTag(key, 1)), "no tag"));
        }

        @Test
        @DisplayName("GDR-STORE-13: the exception trailers() throws on release propagates, nothing written")
        void throwingTrailersOnRelease(@Remote LocalRemote remote) {
            var key = document();
            var forked = fork(remote.repository(), key);
            var secret = word();
            var thrown = new IllegalStateException(secret);
            Attestation throwing = () -> {
                throw thrown;
            };

            try (var fixture = open(remote)) {
                int fetches = fixture.operations().fetches().size();
                var writer = fixture.writer();
                var author = Author.of(pseudonym());

                var failure = assertThrows(IllegalStateException.class, () -> writer.release(author, throwing, key),
                        "the exception of the attestation is not caught");

                assertSame(thrown, failure, "the same exception");
                assertNothingWritten(fixture, fetches, remote, key, forked);
                assertNoRecordCarries(secret);
            }
        }

        @Test
        @DisplayName("GDR-STORE-13: the exception trailers() throws on a pinned release propagates, nothing written")
        void throwingTrailersOnPinnedRelease(@Remote LocalRemote remote) {
            var key = document();
            var forked = fork(remote.repository(), key);
            var secret = word();
            var thrown = new UnsupportedOperationException(secret);
            Attestation throwing = () -> {
                throw thrown;
            };

            try (var fixture = open(remote)) {
                int fetches = fixture.operations().fetches().size();
                var writer = fixture.writer();
                var author = Author.of(pseudonym());
                var pinned = forked.working().name();

                var failure = assertThrows(UnsupportedOperationException.class,
                        () -> writer.release(author, throwing, key, pinned),
                        "the exception of the attestation is not caught");

                assertSame(thrown, failure, "the same exception");
                assertNothingWritten(fixture, fetches, remote, key, forked);
                assertNoRecordCarries(secret);
            }
        }

        /** Asserts that no log record's message carries {@code secret}. */
        private static void assertNoRecordCarries(String secret) {
            assertTrue(TestLoggerFactory.getTestHandler().getRecords().stream()
                            .noneMatch(logRecord -> String.valueOf(logRecord.getMessage()).contains(secret)),
                    "no log record carries the message");
        }

        @Test
        @DisplayName("GDR-STORE-13: a missing required trailer on release is MALFORMED, nothing written")
        void requiredTrailerMissingOnRelease(@Remote LocalRemote remote) {
            var key = document();
            var forked = fork(remote.repository(), key);

            try (var fixture = open(remote, TestKeys.ed25519().source(), configuration(List.of("Missing-Key")))) {
                int fetches = fixture.operations().fetches().size();

                var result = fixture.release(Author.of(pseudonym()), key);

                assertEquals(StoreResult.of(StoreOutcome.MALFORMED, "attestation: required trailer 1: missing"),
                        result, "the position, never the key");
                assertNothingWritten(fixture, fetches, remote, key, forked);
            }
        }

        @Test
        @DisplayName("GDR-STORE-13: the release commit carries Actor and the attestation when every required key is present")
        void releaseCarriesActorAndAttestation(@Remote LocalRemote remote) throws Exception {
            var key = document();
            fork(remote.repository(), key);
            var author = Author.of(pseudonym());

            try (var fixture = open(remote, TestKeys.ed25519().source(),
                         configuration(List.of("Example-Key", "Example-Level")))) {
                var release = value(fixture.release(author, key));

                assertEquals(message(key, 1) + "\n\n" + trailers(author.pseudonym()),
                        parse(remote.repository(), ObjectId.fromString(release.commitId())).getFullMessage(),
                        "the subject, Actor and the attestation verbatim and in order");
            }
        }
    }

    @Nested
    @DisplayName("Release commit and tag (GDR-STORE-6)")
    class Releases {

        @Test
        @DisplayName("GDR-STORE-6: a per-document release merges into main with tag v1, then v2; main and tag pushed")
        void perDocumentReleasesV1ThenV2(@Remote LocalRemote remote) {
            var key = document();
            var target = StoreReferences.target(key);
            var forked = fork(remote.repository(), key);
            var author = Author.of(pseudonym());

            try (var fixture = open(remote)) {
                var first = value(fixture.release(author, key));
                var firstCommit = ObjectId.fromString(first.commitId());
                var later = merged(forked.merged(), files(key.collection().name() + "/" + key.id() + "/" + word()));
                var working = commit(remote.repository(), target, later, forked.working());

                var second = value(fixture.release(author, key));

                var secondCommit = ObjectId.fromString(second.commitId());
                assertAll(
                        () -> assertEquals(new Release(StoreReferences.releaseTag(key, 1), first.commitId(), 1, false),
                                first,
                                "the first release is v1"),
                        () -> assertEquals(List.of(forked.main(), forked.working()),
                                parents(remote.repository(), firstCommit), "main tip and working tip"),
                        () -> assertEquals(forked.merged(), tree(remote.repository(), firstCommit),
                                "the merged tree"),
                        () -> assertEquals(message(key, 1) + "\n\n" + trailers(author.pseudonym()),
                                parse(remote.repository(), firstCommit).getFullMessage(),
                                "the store-composed subject followed by the identity trailers"),
                        () -> assertEquals(author.pseudonym(),
                                parse(remote.repository(), firstCommit).getAuthorIdent().getName(),
                                "the user who releases is the author"),
                        () -> assertEquals(firstCommit, tip(remote.repository(), StoreReferences.releaseTag(key, 1)),
                                "v1 stays on the first release"),
                        () -> assertEquals(StoreReferences.releaseTag(key, 2), second.tag(), "the second is v2"),
                        () -> assertEquals(2, second.version(), "version 2"),
                        () -> assertEquals(List.of(firstCommit, working),
                                parents(remote.repository(), secondCommit), "on the first release"),
                        () -> assertEquals(later, tree(remote.repository(), secondCommit), "the later change"),
                        () -> assertEquals(secondCommit, tip(remote.repository(), StoreReferences.MAIN),
                                "main on the remote"),
                        () -> assertEquals(secondCommit, tip(remote.repository(), second.tag()),
                                "the tag on the remote"),
                        () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.INFO,
                                GitStoreLogMessages.INFO.RELEASED.resolveIdentifierString()));
            }
        }

        @Test
        @DisplayName("GDR-STORE-6: a numbered release merges only the entry's paths, main its only parent")
        void numberedReleaseMergesOnlyTheEntry(@Remote LocalRemote remote) {
            var collection = collection(Kind.NUMBERED);
            var key = entry(collection);
            var other = value(DocumentKey.of(collection, key.id() + "0"));
            var prefix = collection.name() + "/";
            var base = files(word());
            var mainTip = commit(remote.repository(), StoreReferences.MAIN, base);
            var entryFiles = files(prefix + key.id() + ".json", prefix + key.id() + "/" + word());
            var otherFiles = files(prefix + other.id() + ".json");
            var counter = files(prefix + DocumentPaths.COUNTER);
            Map<String, String> branch = new TreeMap<>(base);
            branch.putAll(entryFiles);
            branch.putAll(otherFiles);
            branch.putAll(counter);
            commit(remote.repository(), StoreReferences.target(key), branch, mainTip);
            var author = Author.of(pseudonym());

            try (var fixture = open(remote)) {
                var release = value(fixture.release(author, key));

                var commit = ObjectId.fromString(release.commitId());
                assertAll(
                        () -> assertEquals(StoreReferences.releaseTag(key, 1), release.tag(), "v1"),
                        () -> assertEquals(List.of(mainTip), parents(remote.repository(), commit),
                                "main is the only parent"),
                        () -> assertEquals(merged(base, entryFiles), tree(remote.repository(), commit),
                                "only the entry's paths; no other entry, no counter file"),
                        () -> assertEquals(commit, tip(remote.repository(), release.tag()), "the tag pushed"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-6: an existing tag is never moved; the release takes the next version")
        void existingTagIsNeverMoved(@Remote LocalRemote remote) throws Exception {
            var key = document();
            var forked = fork(remote.repository(), key);
            var v1 = StoreReferences.releaseTag(key, 1);
            setRef(remote.repository(), v1, forked.main());
            var author = Author.of(pseudonym());

            try (var fixture = open(remote)) {
                var release = value(fixture.release(author, key));

                assertAll(
                        () -> assertEquals(StoreReferences.releaseTag(key, 2), release.tag(), "the next version"),
                        () -> assertEquals(forked.main(), tip(remote.repository(), v1), "v1 is not moved"),
                        () -> assertEquals(ObjectId.fromString(release.commitId()),
                                tip(remote.repository(), release.tag()), "v2 on the release commit"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-6: content without release and a missing branch release nothing")
        void refusals(@Remote LocalRemote remote) {
            var mainContent = entry(collection(Kind.MAIN));
            var missing = document();
            var mainTip = commit(remote.repository(), StoreReferences.MAIN, files(word()));
            var author = Author.of(pseudonym());

            try (var fixture = open(remote)) {
                assertAll(
                        () -> assertEquals(StoreResult.of(StoreOutcome.MALFORMED, "key: content without release"),
                                fixture.release(author, mainContent), "content without release"),
                        () -> assertEquals(new StoreResult<>(new StoreResult.PassedOn(GitOutcome.NOT_FOUND), null,
                                        StoreReferences.target(missing) + ": not found"), fixture.release(author, missing),
                                "a missing working branch"),
                        () -> assertEquals(List.of(), fixture.operations().pushes(), "nothing is pushed"),
                        () -> assertEquals(mainTip, tip(remote.repository(), StoreReferences.MAIN),
                                "main is unchanged"),
                        () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                                GitStoreLogMessages.WARN.RELEASE_NOT_COMPLETED.resolveIdentifierString()));
            }
        }

        @Test
        @DisplayName("GDR-STORE-6: a conflicting merge is CONFLICT naming the number of paths; nothing is pushed")
        void conflictingMerge(@Remote LocalRemote remote) {
            var key = document();
            var target = StoreReferences.target(key);
            var path = key.collection().name() + "/" + key.id() + ".json";
            var base = files(path);
            var start = commit(remote.repository(), StoreReferences.MAIN, base);
            var mine = content();
            var theirs = content();
            commit(remote.repository(), target, Map.of(path, mine), start);
            var mainTip = commit(remote.repository(), StoreReferences.MAIN, Map.of(path, theirs), start);
            var author = Author.of(pseudonym());

            try (var fixture = open(remote)) {
                var result = fixture.release(author, key);

                assertAll(
                        () -> assertEquals(new StoreResult<>(new StoreResult.PassedOn(GitOutcome.CONFLICT), null,
                                target + ": 1 conflicting paths"), result, "the number of paths only"),
                        () -> assertEquals(List.of(), fixture.operations().pushes(), "nothing is pushed"),
                        () -> assertEquals(mainTip, tip(remote.repository(), StoreReferences.MAIN),
                                "main is unchanged"),
                        () -> assertNull(tip(remote.repository(), StoreReferences.releaseTag(key, 1)), "no tag"),
                        () -> assertNothingLeaks(result.detail(),
                                List.of(path, base.get(path), mine, theirs, author.pseudonym())));
            }
        }

        @Test
        @DisplayName("GDR-STORE-6: a release keeps the mode of an executable file the working branch adds or changes")
        void releaseKeepsFileModes(@Remote LocalRemote remote) {
            var key = document();
            var prefix = key.collection().name() + "/" + key.id();
            var changed = prefix + ".sh";
            var added = prefix + "/" + word();
            var base = files(word(), changed);
            var start = commit(remote.repository(), StoreReferences.MAIN, base);
            var working = merged(base, files(added));
            var executable = Map.of(changed, FileMode.EXECUTABLE_FILE, added, FileMode.EXECUTABLE_FILE);
            commit(remote.repository(), StoreReferences.target(key), working, executable, word(), start);
            var mainFiles = merged(base, files(word() + "m"));
            commit(remote.repository(), StoreReferences.MAIN, mainFiles, start);
            var author = Author.of(pseudonym());

            try (var fixture = open(remote)) {
                var release = value(fixture.release(author, key));

                var commit = ObjectId.fromString(release.commitId());
                Map<String, FileMode> expected = new TreeMap<>();
                merged(mainFiles, working).keySet().forEach(path -> expected.put(path, FileMode.REGULAR_FILE));
                expected.putAll(executable);
                assertAll(
                        () -> assertEquals(merged(mainFiles, working), tree(remote.repository(), commit),
                                "the merged bytes"),
                        () -> assertEquals(expected, modes(remote.repository(), commit),
                                "the added and the changed file stay executable, the others regular"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-6: a save on main with the message of a missing release is no release; the release merges")
        void saveWithReleaseMessageIsNoRelease(@Remote LocalRemote remote) throws Exception {
            var key = document();
            var forked = fork(remote.repository(), key);
            var saved = commit(remote.repository(), StoreReferences.MAIN,
                    merged(tree(remote.repository(), forked.main()), files("m" + word() + "/" + word())), Map.of(),
                    message(key, 1), forked.main());
            var author = Author.of(pseudonym());

            try (var fixture = open(remote)) {
                var release = value(fixture.release(author, key));

                var commit = ObjectId.fromString(release.commitId());
                assertAll(
                        () -> assertNotEquals(saved, commit, "the save is not taken as the release"),
                        () -> assertEquals(StoreReferences.releaseTag(key, 1), release.tag(), "v1"),
                        () -> assertEquals(List.of(saved, forked.working()), parents(remote.repository(), commit),
                                "merged onto the save"),
                        () -> assertEquals(commit, tip(remote.repository(), StoreReferences.MAIN), "main moved"),
                        () -> assertEquals(commit, tip(remote.repository(), release.tag()),
                                "the tag on the release commit, not on the save"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-13: a save imitating the release subject and its trailers is refused; the release merges")
        void saveImitatingReleaseSubjectAndTrailersIsRefused(@Remote LocalRemote remote) {
            var key = document();
            var forked = fork(remote.repository(), key);
            var author = Author.of(pseudonym());
            var forger = Author.of(pseudonym());
            var crafted = message(key, 1) + "\n\n" + trailers(author.pseudonym());

            try (var fixture = open(remote)) {
                value(fixture.writer().draft(forger, key, List.of(new GitTreeEdit.Put(
                        key.collection().name() + "/" + key.id() + ".json",
                        content().getBytes(StandardCharsets.UTF_8))), word()));
                var refused = fixture.writer().save(forger, ATTESTATION, key, Map.of(), crafted);

                var release = value(fixture.release(author, key));

                var commit = ObjectId.fromString(release.commitId());
                assertAll(
                        () -> assertEquals(new SaveResult.NotSaved(StoreOutcome.MALFORMED,
                                ExplicitSave.RELEASE_SUBJECT), refused, "the save is refused"),
                        () -> assertEquals(StoreReferences.releaseTag(key, 1), release.tag(), "v1"),
                        () -> assertEquals(List.of(forked.main(), forked.working()),
                                parents(remote.repository(), commit), "a release commit merged onto main"),
                        () -> assertEquals(commit, tip(remote.repository(), release.tag()),
                                "the tag on the release commit"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-6: a save of an entry whose message has the release subject and a body is never tagged")
        void numberedSaveWithReleaseSubjectAndBodyIsNeverTagged(@Remote LocalRemote remote) {
            var collection = collection(Kind.NUMBERED);
            var key = entry(collection);
            var path = collection.name() + "/" + key.id() + ".json";
            var base = files(word());
            var mainTip = commit(remote.repository(), StoreReferences.MAIN, base);
            commit(remote.repository(), StoreReferences.target(key), merged(base, files(path)), mainTip);
            var author = Author.of(pseudonym());

            try (var fixture = open(remote)) {
                value(fixture.writer().draft(author, key, List.of(new GitTreeEdit.Put(path,
                        content().getBytes(StandardCharsets.UTF_8))), word()));
                var refused = fixture.writer().save(author, ATTESTATION, key, Map.of(),
                        message(key, 1) + "\n\n" + word());

                var release = value(fixture.release(author, key));

                var commit = ObjectId.fromString(release.commitId());
                assertAll(
                        () -> assertEquals(new SaveResult.NotSaved(StoreOutcome.MALFORMED,
                                ExplicitSave.RELEASE_SUBJECT), refused, "the save is refused"),
                        () -> assertEquals(List.of(mainTip), parents(remote.repository(), commit),
                                "a new release commit onto main"),
                        () -> assertTrue(parse(remote.repository(), commit).getFullMessage()
                                .startsWith(message(key, 1) + "\n\n" + "Actor: "), "the release carries the trailers"),
                        () -> assertEquals(commit, tip(remote.repository(), release.tag()),
                                "the tag on the release commit"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-13: a save onto main with the release subject of another entry is refused")
        void saveOntoMainWithReleaseSubjectOfAnotherEntryIsRefused(@Remote LocalRemote remote) throws Exception {
            var collection = collection(Kind.NUMBERED);
            var key = entry(collection);
            var mainKey = entry(collection(Kind.MAIN));
            var entryPath = collection.name() + "/" + key.id() + ".json";
            var base = files(word());
            var mainTip = commit(remote.repository(), StoreReferences.MAIN, base);
            commit(remote.repository(), StoreReferences.target(key), merged(base, files(entryPath)), mainTip);
            var author = Author.of(pseudonym());
            var forged = content();

            try (var fixture = open(remote)) {
                value(fixture.writer().draft(author, mainKey, List.of(new GitTreeEdit.Put(entryPath,
                        forged.getBytes(StandardCharsets.UTF_8))), word()));
                var refused = fixture.writer().save(author, ATTESTATION, mainKey, Map.of(), message(key, 1));
                var mainAfterRefusal = tip(remote.repository(), StoreReferences.MAIN);

                var release = value(fixture.release(author, key));

                var commit = ObjectId.fromString(release.commitId());
                assertAll(
                        () -> assertEquals(new SaveResult.NotSaved(StoreOutcome.MALFORMED,
                                ExplicitSave.RELEASE_SUBJECT), refused, "the save is refused"),
                        () -> assertEquals(mainTip, mainAfterRefusal, "main is unchanged by the refused save"),
                        () -> assertEquals(List.of(mainTip), parents(remote.repository(), commit),
                                "a new release commit onto main"),
                        () -> assertNotEquals(forged, tree(remote.repository(), commit).get(entryPath),
                                "the entry released from the collection branch, not the forged content"),
                        () -> assertEquals(commit, tip(remote.repository(), release.tag()),
                                "the tag on the release commit"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-13: a save onto main keeps an ordinary subject and one that only starts with Release")
        void saveOntoMainWithOrdinarySubjectIsSaved(@Remote LocalRemote remote) {
            var mainKey = entry(collection(Kind.MAIN));
            var other = entry(collection(Kind.NUMBERED));
            commit(remote.repository(), StoreReferences.MAIN, files(word()));
            var author = Author.of(pseudonym());
            List<String> subjects = List.of(word(), "Release notes " + word(), message(other, 1) + " " + word(),
                    "Release " + other.collection().name() + "/" + other.id() + " v");

            try (var fixture = open(remote)) {
                for (String subject : subjects) {
                    value(fixture.writer().draft(author, mainKey, List.of(new GitTreeEdit.Put(word(),
                            content().getBytes(StandardCharsets.UTF_8))), word()));
                    var saved = fixture.writer().save(author, ATTESTATION, mainKey, Map.of(), subject);

                    assertInstanceOf(SaveResult.Saved.class, saved, () -> "saved: " + saved);
                }
            }
        }

        @Test
        @DisplayName("GDR-STORE-6: a save outside the entry with the message of its missing release is no release")
        void numberedSaveWithReleaseMessageIsNoRelease(@Remote LocalRemote remote) {
            var collection = collection(Kind.NUMBERED);
            var key = entry(collection);
            var base = files(word());
            var mainTip = commit(remote.repository(), StoreReferences.MAIN, base);
            var entryFiles = files(collection.name() + "/" + key.id() + ".json");
            commit(remote.repository(), StoreReferences.target(key), merged(base, entryFiles), mainTip);
            var savedFiles = merged(base, files("m" + word() + "/" + word()));
            var saved = commit(remote.repository(), StoreReferences.MAIN, savedFiles, Map.of(), message(key, 1),
                    mainTip);
            var author = Author.of(pseudonym());

            try (var fixture = open(remote)) {
                var release = value(fixture.release(author, key));

                var commit = ObjectId.fromString(release.commitId());
                assertAll(
                        () -> assertNotEquals(saved, commit, "the save is not taken as the release"),
                        () -> assertEquals(List.of(saved), parents(remote.repository(), commit), "onto the save"),
                        () -> assertEquals(merged(savedFiles, entryFiles), tree(remote.repository(), commit),
                                "the entry merged"),
                        () -> assertEquals(commit, tip(remote.repository(), release.tag()),
                                "the tag on the release commit, not on the save"));
            }
        }
    }

    @Nested
    @DisplayName("Push of main and the tag (GDR-STORE-6)")
    class Pushes {

        @Test
        @DisplayName("GDR-STORE-6: a failed tag push is INCOMPLETE; the repeat creates only the missing tag")
        void incompleteThenRepeatCreatesOnlyTheTag(@Remote LocalRemote remote) throws Exception {
            var key = document();
            var forked = fork(remote.repository(), key);
            var tag = StoreReferences.releaseTag(key, 1);
            var author = Author.of(pseudonym());

            try (var fixture = open(remote)) {
                fixture.operations().failPushTo(tag, GitOutcome.UNREACHABLE);

                var incomplete = fixture.release(author, key);

                var mainTip = requiredTip(remote.repository(), StoreReferences.MAIN);
                int pushesBefore = fixture.operations().pushes().size();
                var repeated = value(fixture.release(author, key));
                var pushes = fixture.operations().pushes();
                assertAll(
                        () -> assertEquals(StoreResult.of(StoreOutcome.INCOMPLETE, tag + ": not pushed (UNREACHABLE)"),
                                incomplete, "incomplete"),
                        () -> assertEquals(List.of(forked.main(), forked.working()),
                                parents(remote.repository(), mainTip), "main moved to the release commit"),
                        () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                                GitStoreLogMessages.WARN.RELEASE_INCOMPLETE.resolveIdentifierString()),
                        () -> assertEquals(new Release(tag, mainTip.name(), 1, false), repeated,
                                "the tag on that commit, the working branch unchanged since"),
                        () -> assertEquals(mainTip, tip(remote.repository(), StoreReferences.MAIN),
                                "no second merge"),
                        () -> assertEquals(mainTip, tip(remote.repository(), tag), "the tag on the remote"),
                        () -> assertEquals(pushesBefore + 1, pushes.size(), "one push only"),
                        () -> assertEquals(tag, pushes.getLast().remoteRef(), "the push of the tag"),
                        () -> assertNothingLeaks(incomplete.detail(),
                                List.of(key.collection().name() + "/" + key.id() + ".json", author.pseudonym())));
            }
        }

        @Test
        @DisplayName("GDR-STORE-12: a repeat that only pushes the missing tag succeeds with an unavailable signing source")
        void tagOnlyRecoveryNeedsNoSigning(@Remote LocalRemote remote) throws Exception {
            var key = document();
            fork(remote.repository(), key);
            var tag = StoreReferences.releaseTag(key, 1);
            var author = Author.of(pseudonym());
            var source = new SwitchableSource();

            try (var fixture = open(remote, source)) {
                fixture.operations().failPushTo(tag, GitOutcome.UNREACHABLE);
                var incomplete = fixture.release(author, key);
                var mainTip = requiredTip(remote.repository(), StoreReferences.MAIN);
                source.makeUnavailable();
                int publicKeyCalls = source.publicKeyCalls();

                var repeated = fixture.release(author, key);

                assertAll(
                        () -> assertEquals(StoreOutcome.INCOMPLETE, incomplete.outcome(), "first incomplete"),
                        () -> assertEquals(StoreResult.ok(new Release(tag, mainTip.name(), 1, false)), repeated,
                                "the tag pushed without signing"),
                        () -> assertEquals(mainTip, tip(remote.repository(), tag), "the tag on the remote"),
                        () -> assertEquals(publicKeyCalls, source.publicKeyCalls(), "the source was not asked"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-6: a refused push of main is REJECTED at once; no tag reaches the remote")
        void refusedPushOfMainIsRejected(@Remote LocalRemote remote) {
            var key = document();
            var forked = fork(remote.repository(), key);
            var author = Author.of(pseudonym());

            try (var fixture = open(remote)) {
                fixture.operations().failPushTo(StoreReferences.MAIN, GitOutcome.REJECTED);

                var result = fixture.release(author, key);

                assertAll(
                        () -> assertEquals(new StoreResult<>(new StoreResult.PassedOn(GitOutcome.REJECTED), null,
                                ScriptedRepositoryOperations.SCRIPTED), result, "rejected"),
                        () -> assertEquals(1, fixture.operations().pushes().size(), "no further attempt, no tag"),
                        () -> assertEquals(forked.main(), tip(remote.repository(), StoreReferences.MAIN),
                                "main is unchanged"),
                        () -> assertNull(tip(remote.repository(), StoreReferences.releaseTag(key, 1)),
                                "no tag on the remote"),
                        () -> assertNull(tip(fixture.writer().storeClone().repository(), StoreReferences.releaseTag(key, 1)),
                                "the local tag of the attempt is deleted again"),
                        () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                                GitStoreLogMessages.WARN.RELEASE_NOT_COMPLETED.resolveIdentifierString()));
            }
        }

        @Test
        @DisplayName("GDR-STORE-6: a lease of main lost on every attempt leaves no local tag; its snapshot finds nothing")
        void lostLeaseOnEveryAttemptLeavesNoLocalTag(@Remote LocalRemote remote) {
            var key = document();
            var forked = fork(remote.repository(), key);
            var tag = StoreReferences.releaseTag(key, 1);
            var author = Author.of(pseudonym());

            try (var fixture = open(remote)) {
                fixture.operations().failPushTo(StoreReferences.MAIN, refusals(ATTEMPTS));

                var result = fixture.release(author, key);

                var clone = fixture.writer().storeClone().repository();
                try (var index = value(StoreIndex.<String>open(fixture.writer(), Map.of()))) {
                    var snapshot = index.snapshot(tag);
                    assertAll(
                            () -> assertEquals(new StoreResult<>(new StoreResult.PassedOn(GitOutcome.REJECTED), null,
                                            StoreReferences.MAIN + ": lease refused on every attempt (" + ATTEMPTS + ")"),
                                    result, "rejected after the last attempt"),
                            () -> assertNull(tip(clone, tag), "no local tag of a commit the remote never accepted"),
                            () -> assertEquals(new StoreResult.PassedOn(GitOutcome.NOT_FOUND), snapshot.outcome(),
                                    "the snapshot of the tag finds nothing"),
                            () -> assertEquals(forked.main(), tip(clone, StoreReferences.MAIN),
                                    "the local main is not moved"),
                            () -> assertNull(tip(remote.repository(), tag), "no tag on the remote"));
                }
            }
        }

        @Test
        @DisplayName("GDR-STORE-6: a lost lease of main retries from the fetch and releases onto the new tip")
        void lostLeaseRetries(@Remote LocalRemote remote) {
            var key = document();
            var forked = fork(remote.repository(), key);
            var author = Author.of(pseudonym());

            try (var fixture = open(remote)) {
                ObjectId[] moved = new ObjectId[1];
                fixture.operations().beforeNextPush(() -> moved[0] = commit(remote.repository(),
                        StoreReferences.MAIN, merged(forked.merged(), files(word() + "y")), forked.main()));

                var release = value(fixture.release(author, key));

                var commit = ObjectId.fromString(release.commitId());
                assertAll(
                        () -> assertEquals(StoreReferences.releaseTag(key, 1), release.tag(),
                                "still v1: the unpushed local tag was deleted after the lost lease"),
                        () -> assertEquals(2, fixture.operations().fetches().size(), "a second attempt"),
                        () -> assertEquals(List.of(moved[0], forked.working()), parents(remote.repository(), commit),
                                "on the new tip"),
                        () -> assertEquals(commit, tip(remote.repository(), StoreReferences.MAIN), "main moved"),
                        () -> assertEquals(commit, tip(remote.repository(), release.tag()), "the tag pushed"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-6: a pruning fetch of a concurrent save waits on the transport lock for the tag push")
        void concurrentSaveCannotPruneTheUnpushedTag(@Remote LocalRemote remote) throws Exception {
            var key = document();
            fork(remote.repository(), key);
            var saveKey = document();
            commit(remote.repository(), StoreReferences.target(saveKey), files(word()));
            var author = Author.of(pseudonym());
            var saver = Author.of(pseudonym());
            AtomicReference<SaveResult> saved = new AtomicReference<>();
            Thread[] save = new Thread[1];
            Thread.State[] parked = new Thread.State[1];

            try (var fixture = open(remote)) {
                value(fixture.writer().draft(saver, saveKey, List.of(new GitTreeEdit.Put(word(),
                        content().getBytes(StandardCharsets.UTF_8))), word()));
                fixture.operations().beforeNextPush(() -> {
                    save[0] = new Thread(() -> saved.set(fixture.writer().save(saver, ATTESTATION, saveKey, Map.of(),
                            word())));
                    save[0].start();
                    try {
                        ThreadStates.awaitParkedOrEnded(save[0], PARK_SECONDS);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                    parked[0] = save[0].getState();
                });

                var release = value(fixture.release(author, key));
                save[0].join(TimeUnit.SECONDS.toMillis(PARK_SECONDS));

                assertAll(
                        () -> assertEquals(Thread.State.WAITING, parked[0],
                                "the save waits on the transport lock while the release pushes"),
                        () -> assertEquals(ObjectId.fromString(release.commitId()),
                                tip(remote.repository(), release.tag()), "the tag reached the remote"),
                        () -> assertInstanceOf(SaveResult.Saved.class, saved.get(), "the save ran afterwards"),
                        () -> assertEquals(2, fixture.operations().fetches().size(),
                                "the save fetched after the release"));
            }
        }
    }

    /** Sets a reference of a fixture repository from within a push action, failing the test on an I/O error. */
    private static void setRefQuietly(Repository repository, String ref, ObjectId id) {
        try {
            setRef(repository, ref, id);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Nested
    @DisplayName("Refused tags, gitlinks, repairs and numbered conflicts (GDR-STORE-6)")
    class Outcomes {

        @Test
        @DisplayName("GDR-STORE-6: a tag the remote refuses because it holds it at the release commit completes the release")
        void refusedTagAtTheReleaseCommitCompletes(@Remote LocalRemote remote) {
            var key = document();
            fork(remote.repository(), key);
            var tag = StoreReferences.releaseTag(key, 1);
            var author = Author.of(pseudonym());

            try (var fixture = open(remote)) {
                fixture.operations().beforePushTo(tag, input -> setRefQuietly(remote.repository(), tag,
                        ObjectId.fromString(input.localRef())));

                var release = value(fixture.release(author, key));

                var commit = ObjectId.fromString(release.commitId());
                assertAll(
                        () -> assertEquals(new Release(tag, commit.name(), 1, false), release, "complete, v1"),
                        () -> assertEquals(commit, tip(remote.repository(), StoreReferences.MAIN), "main pushed"),
                        () -> assertEquals(commit, tip(remote.repository(), tag), "the tag the remote holds"),
                        () -> assertEquals(commit, tip(fixture.writer().storeClone().repository(), tag), "the local tag"),
                        () -> assertTrue(logTexts().stream().noneMatch(text -> text.contains(
                                        GitStoreLogMessages.WARN.RELEASE_INCOMPLETE.resolveIdentifierString())),
                                "not logged as incomplete"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-6: a tag the remote holds at another commit leaves the release INCOMPLETE, never moved")
        void refusedTagAtAnotherCommitIsIncomplete(@Remote LocalRemote remote) {
            var key = document();
            var forked = fork(remote.repository(), key);
            var tag = StoreReferences.releaseTag(key, 1);
            var author = Author.of(pseudonym());

            try (var fixture = open(remote)) {
                fixture.operations().beforePushTo(tag,
                        input -> setRefQuietly(remote.repository(), tag, forked.main()));

                var result = fixture.release(author, key);

                assertAll(
                        () -> assertEquals(StoreResult.of(StoreOutcome.INCOMPLETE,
                                tag + ": not pushed (LEASE_REFUSED)"), result, "incomplete"),
                        () -> assertEquals(forked.main(), tip(remote.repository(), tag), "the remote tag is not moved"),
                        () -> assertEquals(List.of(forked.main(), forked.working()),
                                parents(remote.repository(), requiredTip(remote.repository(), StoreReferences.MAIN)),
                                "main moved to the release commit"),
                        () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                                GitStoreLogMessages.WARN.RELEASE_INCOMPLETE.resolveIdentifierString()));
            }
        }

        @Test
        @DisplayName("GDR-STORE-6: a gitlink among the paths is MALFORMED naming the class of the path; nothing pushed")
        void gitlinkIsMalformed(@Remote LocalRemote remote) {
            var key = document();
            var base = files(word());
            var start = commit(remote.repository(), StoreReferences.MAIN, base);
            var link = key.collection().name() + "/" + key.id() + "-" + word();
            var working = merged(base, files(link));
            commit(remote.repository(), StoreReferences.target(key), working, Map.of(link, FileMode.GITLINK), word(),
                    start);
            var author = Author.of(pseudonym());

            try (var fixture = open(remote)) {
                var result = fixture.release(author, key);

                assertAll(
                        () -> assertEquals(StoreResult.of(StoreOutcome.MALFORMED, DocumentRelease.GITLINK), result,
                                "malformed, a defined outcome"),
                        () -> assertEquals("entry: a gitlink path cannot be released", result.detail(),
                                "the specified detail"),
                        () -> assertEquals(List.of(), fixture.operations().pushes(), "nothing is pushed"),
                        () -> assertEquals(start, tip(remote.repository(), StoreReferences.MAIN), "main unchanged"),
                        () -> assertNull(tip(fixture.writer().storeClone().repository(), StoreReferences.releaseTag(key, 1)),
                                "no local tag"),
                        () -> assertNothingLeaks(result.detail(), List.of(link, author.pseudonym())));
            }
        }

        /**
         * The first release of a document while {@code main} is absent keeps the tree of the working branch as it is,
         * so a gitlink anywhere in that tree, here one nested below a directory, would be published to {@code main}.
         */
        @Test
        @DisplayName("GDR-STORE-6: a first release onto an absent main whose working branch holds a gitlink is MALFORMED")
        void gitlinkOntoAbsentMainIsMalformed(@Remote LocalRemote remote) {
            var key = document();
            var target = StoreReferences.target(key);
            var link = key.collection().name() + "/" + key.id() + "/" + word();
            var working = files(key.collection().name() + "/" + key.id() + ".json", link);
            var workingTip = commit(remote.repository(), target, working, Map.of(link, FileMode.GITLINK), word());
            var author = Author.of(pseudonym());

            try (var fixture = open(remote)) {
                var result = fixture.release(author, key);

                assertAll(
                        () -> assertEquals(StoreResult.of(StoreOutcome.MALFORMED, DocumentRelease.GITLINK), result,
                                "malformed, a defined outcome"),
                        () -> assertEquals("entry: a gitlink path cannot be released", result.detail(),
                                "the specified detail"),
                        () -> assertEquals(List.of(), fixture.operations().pushes(), "nothing is pushed"),
                        () -> assertNull(tip(remote.repository(), StoreReferences.MAIN), "no main is pushed"),
                        () -> assertNull(tip(remote.repository(), StoreReferences.releaseTag(key, 1)),
                                "no tag on the remote"),
                        () -> assertNull(tip(fixture.writer().storeClone().repository(),
                                StoreReferences.releaseTag(key, 1)), "no local tag"),
                        () -> assertNull(tip(fixture.writer().storeClone().repository(), StoreReferences.MAIN),
                                "no local main"),
                        () -> assertEquals(workingTip, tip(remote.repository(), target),
                                "the working branch is unchanged"),
                        () -> assertNothingLeaks(result.detail(), List.of(link, author.pseudonym())));
            }
        }

        @Test
        @DisplayName("GDR-STORE-6: a fetched blob above 16 MiB ends the release with a defined outcome; nothing pushed")
        void oversizedBlobEndsTheRelease(@Remote LocalRemote remote) {
            var key = document();
            var base = files(word());
            var start = commit(remote.repository(), StoreReferences.MAIN, base);
            var large = key.collection().name() + "/" + key.id() + ".json";
            commit(remote.repository(), StoreReferences.target(key),
                    merged(base, Map.of(large, "x".repeat(ExplicitSave.BLOB_LIMIT + 1))), start);
            var author = Author.of(pseudonym());

            try (var fixture = open(remote)) {
                var result = fixture.release(author, key);

                assertAll(
                        () -> assertEquals(new StoreResult.PassedOn(GitOutcome.FAILED), result.outcome(),
                                "the passed-on failure of an unreadable object"),
                        () -> assertTrue(String.valueOf(result.detail()).contains(
                                        ExplicitSave.BlobTooLargeException.class.getSimpleName()),
                                () -> "the detail names the class of the failure: " + result.detail()),
                        () -> assertEquals(List.of(), fixture.operations().pushes(), "nothing is pushed"),
                        () -> assertEquals(start, tip(remote.repository(), StoreReferences.MAIN), "main unchanged"),
                        () -> assertNull(tip(fixture.writer().storeClone().repository(),
                                StoreReferences.releaseTag(key, 1)), "no local tag"),
                        () -> assertNothingLeaks(result.detail(), List.of(large, author.pseudonym())));
            }
        }

        @Test
        @DisplayName("GDR-STORE-6: a repair after INCOMPLETE reports that the working branch moved on")
        void repairReportsTheMovedBranch(@Remote LocalRemote remote) throws Exception {
            var key = document();
            var forked = fork(remote.repository(), key);
            var tag = StoreReferences.releaseTag(key, 1);
            var author = Author.of(pseudonym());

            try (var fixture = open(remote)) {
                fixture.operations().failPushTo(tag, GitOutcome.UNREACHABLE);
                var incomplete = fixture.release(author, key);
                var mainTip = requiredTip(remote.repository(), StoreReferences.MAIN);
                commit(remote.repository(), StoreReferences.target(key),
                        merged(tree(remote.repository(), forked.working()), files(word() + "w")), forked.working());

                var repaired = value(fixture.release(author, key));

                assertAll(
                        () -> assertEquals(StoreOutcome.INCOMPLETE, incomplete.outcome(), "first incomplete"),
                        () -> assertEquals(new Release(tag, mainTip.name(), 1, true), repaired,
                                "the tag on the released commit; the working branch moved on since"),
                        () -> assertEquals(mainTip, tip(remote.repository(), tag), "the tag on the remote"),
                        () -> assertEquals(mainTip, tip(remote.repository(), StoreReferences.MAIN), "no merge"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-6: a numbered entry main changed since the previous release is CONFLICT; nothing pushed")
        void numberedEntryChangedOnMainConflicts(@Remote LocalRemote remote) throws Exception {
            var collection = collection(Kind.NUMBERED);
            var key = entry(collection);
            var path = collection.name() + "/" + key.id() + ".json";
            var target = StoreReferences.target(key);
            var base = files(word());
            var start = commit(remote.repository(), StoreReferences.MAIN, base);
            var released = commit(remote.repository(), target, merged(base, files(path)), start);
            var author = Author.of(pseudonym());

            try (var fixture = open(remote)) {
                var first = value(fixture.release(author, key));
                var firstCommit = ObjectId.fromString(first.commitId());
                var changedOnMain = commit(remote.repository(), StoreReferences.MAIN,
                        merged(tree(remote.repository(), firstCommit), files(path)), firstCommit);
                commit(remote.repository(), target, merged(base, files(path)), released);

                var result = fixture.release(author, key);

                assertAll(
                        () -> assertEquals(new StoreResult<>(new StoreResult.PassedOn(GitOutcome.CONFLICT), null,
                                        target + ": 1 paths changed on main since the previous release"), result,
                                "a conflict naming the number of paths only"),
                        () -> assertEquals(changedOnMain, tip(remote.repository(), StoreReferences.MAIN),
                                "main is unchanged"),
                        () -> assertNull(tip(remote.repository(), StoreReferences.releaseTag(key, 2)), "no v2"),
                        () -> assertNothingLeaks(result.detail(), List.of(path, author.pseudonym())));
            }
        }

        @Test
        @DisplayName("GDR-STORE-6: a numbered entry main left alone since the previous release is released as v2")
        void numberedEntryUnchangedOnMainReleases(@Remote LocalRemote remote) {
            var collection = collection(Kind.NUMBERED);
            var key = entry(collection);
            var path = collection.name() + "/" + key.id() + ".json";
            var target = StoreReferences.target(key);
            var base = files(word());
            var start = commit(remote.repository(), StoreReferences.MAIN, base);
            var released = commit(remote.repository(), target, merged(base, files(path)), start);
            var author = Author.of(pseudonym());

            try (var fixture = open(remote)) {
                value(fixture.release(author, key));
                var next = merged(base, files(path));
                commit(remote.repository(), target, next, released);

                var second = value(fixture.release(author, key));

                assertAll(
                        () -> assertEquals(2, second.version(), "v2"),
                        () -> assertEquals(next.get(path),
                                tree(remote.repository(), ObjectId.fromString(second.commitId())).get(path),
                                "the entry copied onto main"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-6: two concurrent releases of one document through two clones count v1 and v2")
        void concurrentReleasesCountVersions(@Remote LocalRemote remote) {
            var key = document();
            fork(remote.repository(), key);
            var author = Author.of(pseudonym());

            try (var one = open(remote); var two = open(remote)) {
                // the interleaving is forced, not raced: the first writer pauses right before its push of main, the
                // second releases in full meanwhile, then the first resumes with a lease main no longer matches
                List<StoreResult<Release>> interleaved = new ArrayList<>();
                one.operations().beforePushTo(StoreReferences.MAIN,
                        input -> interleaved.add(two.release(author, key)));

                var first = value(one.release(author, key));

                var second = value(interleaved.getFirst());
                long mainPushes = one.operations().pushes().stream()
                        .filter(push -> StoreReferences.MAIN.equals(push.remoteRef())).count();
                assertAll(
                        () -> assertEquals(1, second.version(), "the writer that published first released v1"),
                        () -> assertEquals(2, first.version(), "the paused writer retried and released v2"),
                        () -> assertEquals(2, mainPushes, "its first push of main lost the lease, the retry won"),
                        () -> {
                            for (Release release : List.of(first, second)) {
                                assertEquals(ObjectId.fromString(release.commitId()),
                                        tip(remote.repository(), release.tag()), "the tag on its release commit");
                            }
                        },
                        () -> assertNull(tip(remote.repository(), StoreReferences.releaseTag(key, 3)), "no v3"));
            }
        }
    }

    /** The outcomes of a remote that refuses the lease of every one of a number of pushes. */
    private static GitOutcome[] refusals(int pushes) {
        var outcomes = new GitOutcome[pushes];
        Arrays.fill(outcomes, GitOutcome.LEASE_REFUSED);
        return outcomes;
    }

    @Nested
    @DisplayName("Pause between lost leases of main (GDR-STORE-6)")
    class LostLeasePause {

        @Test
        @DisplayName("GDR-STORE-6: n refused attempts pause n-1 times, after the lost attempts 1..n-1, then REJECTED")
        void pausesBetweenLostAttempts(@Remote LocalRemote remote) {
            var attempts = Generators.integers(2, 6).next();
            var key = document();
            var forked = fork(remote.repository(), key);
            var author = Author.of(pseudonym());

            try (var fixture = open(remote, TestKeys.ed25519().source(), configuration(List.of(), attempts))) {
                fixture.operations().failPushTo(StoreReferences.MAIN, refusals(attempts));

                var result = fixture.release(author, key);

                List<Integer> between = IntStream.range(1, attempts).boxed().toList();
                assertAll(
                        () -> assertEquals(new StoreResult<>(new StoreResult.PassedOn(GitOutcome.REJECTED), null,
                                        StoreReferences.MAIN + ": lease refused on every attempt (" + attempts + ")"), result,
                                "rejected after the last attempt"),
                        () -> assertEquals(between, fixture.pause().calls(),
                                "one pause between two attempts, none after the last"),
                        () -> assertEquals(attempts, fixture.operations().pushes().size(),
                                "one push of main per attempt"),
                        () -> assertEquals(forked.main(), tip(remote.repository(), StoreReferences.MAIN),
                                "main unchanged"),
                        () -> assertNull(tip(remote.repository(), StoreReferences.releaseTag(key, 1)), "no tag"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-6: an interrupted pause ends the release as REJECTED, the interrupt flag set again")
        void interruptedPauseEndsTheRelease(@Remote LocalRemote remote) {
            var key = document();
            var forked = fork(remote.repository(), key);
            var author = Author.of(pseudonym());
            var pause = RecordingLeasePause.interruptedAt(1);

            try (var fixture = open(remote, TestKeys.ed25519().source(), configuration(), pause)) {
                fixture.operations().failPushTo(StoreReferences.MAIN, refusals(ATTEMPTS));

                StoreResult<Release> result;
                boolean flagged;
                try {
                    result = fixture.release(author, key);
                } finally {
                    flagged = Thread.interrupted();
                }

                var released = result;
                var interrupted = flagged;
                assertAll(
                        () -> assertEquals(new StoreResult<>(new StoreResult.PassedOn(GitOutcome.REJECTED), null,
                                        StoreReferences.MAIN + ": lease refused, retry interrupted"), released,
                                "the retry ends"),
                        () -> assertTrue(interrupted, "the interrupt flag is set again"),
                        () -> assertEquals(List.of(1), pause.calls(), "the one interrupted pause"),
                        () -> assertEquals(1, fixture.operations().pushes().size(), "no further attempt"),
                        () -> assertEquals(forked.main(), tip(remote.repository(), StoreReferences.MAIN),
                                "main unchanged"),
                        () -> assertNull(tip(remote.repository(), StoreReferences.releaseTag(key, 1)), "no tag"));
            }
        }
    }

    @Nested
    @DisplayName("Release pinned to the saved commit (GDR-STORE-6)")
    class Pinned {

        /** The detail of a pinned release whose branch moved. */
        private static String moved(DocumentKey key) {
            return StoreReferences.target(key) + ": no longer points to the saved commit";
        }

        /** Moves the working branch of the document one commit on from its tip. */
        private static ObjectId moveBranch(Repository repository, DocumentKey key, ObjectId tip) throws IOException {
            var later = merged(tree(repository, tip), files(key.collection().name() + "/" + key.id() + "/" + word()));
            return commit(repository, StoreReferences.target(key), later, tip);
        }

        @Test
        @DisplayName("GDR-STORE-6: a release pinned to the tip succeeds; the pinned commit is its source parent")
        void pinnedTipIsReleased(@Remote LocalRemote remote) {
            var key = document();
            var forked = fork(remote.repository(), key);
            var author = Author.of(pseudonym());

            try (var fixture = open(remote)) {
                var release = value(fixture.release(author, key, forked.working()));

                var commit = ObjectId.fromString(release.commitId());
                assertAll(
                        () -> assertEquals(StoreReferences.releaseTag(key, 1), release.tag(), "v1"),
                        () -> assertEquals(List.of(forked.main(), forked.working()),
                                parents(remote.repository(), commit), "the pinned commit is the second parent"),
                        () -> assertEquals(forked.merged(), tree(remote.repository(), commit), "the merged tree"),
                        () -> assertEquals(commit, tip(remote.repository(), release.tag()), "the tag pushed"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-6: a pinned release after a further save moved the branch is CONFLICT; nothing written")
        void movedBranchIsRefused(@Remote LocalRemote remote) throws Exception {
            var key = document();
            var forked = fork(remote.repository(), key);
            var author = Author.of(pseudonym());
            moveBranch(remote.repository(), key, forked.working());

            try (var fixture = open(remote)) {
                var result = fixture.release(author, key, forked.working());

                assertAll(
                        () -> assertEquals(new StoreResult<>(new StoreResult.PassedOn(GitOutcome.CONFLICT), null,
                                moved(key)), result, "refused, naming the branch"),
                        () -> assertEquals(List.of(), fixture.operations().pushes(), "nothing is pushed"),
                        () -> assertEquals(forked.main(), tip(remote.repository(), StoreReferences.MAIN),
                                "main is unchanged"),
                        () -> assertNull(tip(remote.repository(), StoreReferences.releaseTag(key, 1)), "no tag"),
                        () -> assertNull(tip(fixture.writer().storeClone().repository(),
                                StoreReferences.releaseTag(key, 1)), "no local tag"),
                        () -> assertNothingLeaks(result.detail(), List.of(author.pseudonym())));
            }
        }

        @Test
        @DisplayName("GDR-STORE-6: the release without a pin still releases the moved tip of the branch")
        void unpinnedReleasesTheMovedTip(@Remote LocalRemote remote) throws Exception {
            var key = document();
            var forked = fork(remote.repository(), key);
            var author = Author.of(pseudonym());
            var movedTip = moveBranch(remote.repository(), key, forked.working());

            try (var fixture = open(remote)) {
                var release = value(fixture.release(author, key));

                assertEquals(List.of(forked.main(), movedTip),
                        parents(remote.repository(), ObjectId.fromString(release.commitId())), "the moved tip");
            }
        }

        @Test
        @DisplayName("GDR-STORE-6: a retry after a lost lease that finds the branch moved is refused, not released")
        void retryAfterLostLeaseFindsTheBranchMoved(@Remote LocalRemote remote) {
            var key = document();
            var forked = fork(remote.repository(), key);
            var author = Author.of(pseudonym());

            try (var fixture = open(remote)) {
                ObjectId[] movedMain = new ObjectId[1];
                fixture.operations().beforeNextPush(() -> {
                    movedMain[0] = commit(remote.repository(), StoreReferences.MAIN,
                            merged(forked.merged(), files(word() + "y")), forked.main());
                    try {
                        moveBranch(remote.repository(), key, forked.working());
                    } catch (IOException e) {
                        throw new UncheckedIOException(e);
                    }
                });

                var result = fixture.release(author, key, forked.working());

                assertAll(
                        () -> assertEquals(new StoreResult<>(new StoreResult.PassedOn(GitOutcome.CONFLICT), null,
                                moved(key)), result, "the second attempt is refused"),
                        () -> assertEquals(2, fixture.operations().fetches().size(), "a second attempt"),
                        () -> assertEquals(1, fixture.operations().pushes().size(),
                                "only the push that lost its lease"),
                        () -> assertEquals(movedMain[0], tip(remote.repository(), StoreReferences.MAIN),
                                "main as the other writer left it"),
                        () -> assertNull(tip(remote.repository(), StoreReferences.releaseTag(key, 1)), "no tag"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-6: a release pinned to a later save completes the earlier tag, naming it; a retry releases the save")
        void tagOnlyRecoveryAfterTheBranchMoved(@Remote LocalRemote remote) throws Exception {
            var key = document();
            var forked = fork(remote.repository(), key);
            var firstTag = StoreReferences.releaseTag(key, 1);
            var secondTag = StoreReferences.releaseTag(key, 2);
            var author = Author.of(pseudonym());

            try (var fixture = open(remote)) {
                fixture.operations().failPushTo(firstTag, GitOutcome.UNREACHABLE);
                var incomplete = fixture.release(author, key, forked.working());
                var releaseA = requiredTip(remote.repository(), StoreReferences.MAIN);
                var savedB = moveBranch(remote.repository(), key, forked.working());

                var completed = fixture.release(author, key, savedB);

                var mainAfterCompletion = tip(remote.repository(), StoreReferences.MAIN);
                var secondTagAfterCompletion = tip(remote.repository(), secondTag);
                var localSecondTagAfterCompletion = tip(fixture.writer().storeClone().repository(), secondTag);
                long mainPushesAfterCompletion = fixture.operations().pushes().stream()
                        .filter(push -> StoreReferences.MAIN.equals(push.remoteRef())).count();

                var releaseB = value(fixture.release(author, key, savedB));

                var releaseBCommit = ObjectId.fromString(releaseB.commitId());
                assertAll(
                        () -> assertEquals(StoreOutcome.INCOMPLETE, incomplete.outcome(), "A incomplete"),
                        () -> assertEquals(StoreResult.ok(new Release(firstTag, releaseA.name(), 1, true)), completed,
                                "OK naming A's release commit and v1, not the pin; the branch moved on since"),
                        () -> assertEquals(releaseA, tip(remote.repository(), firstTag), "v1 on A's release commit"),
                        () -> assertEquals(releaseA, mainAfterCompletion, "main unchanged: no release commit for B"),
                        () -> assertEquals(1, mainPushesAfterCompletion, "only A's release pushed main"),
                        () -> assertNull(secondTagAfterCompletion, "no v2 on the remote after the completion"),
                        () -> assertNull(localSecondTagAfterCompletion, "no local v2 after the completion"),
                        () -> assertEquals(secondTag, releaseB.tag(), "the retry releases v2"),
                        () -> assertEquals(2, releaseB.version(), "version 2"),
                        () -> assertFalse(releaseB.branchMovedOn(), "the retry releases the saved commit"),
                        () -> assertEquals(List.of(releaseA, savedB), parents(remote.repository(), releaseBCommit),
                                "B's release commit merges the pinned save onto A's release"),
                        () -> assertEquals(releaseBCommit, tip(remote.repository(), StoreReferences.MAIN),
                                "main on B's release commit"),
                        () -> assertEquals(releaseBCommit, tip(remote.repository(), secondTag), "v2 on the remote"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-6: a release pinned to the commit the earlier release merged completes its tag, unmoved")
        void tagOnlyRecoveryPinnedToTheMergedCommit(@Remote LocalRemote remote) throws Exception {
            var key = document();
            var forked = fork(remote.repository(), key);
            var tag = StoreReferences.releaseTag(key, 1);
            var author = Author.of(pseudonym());

            try (var fixture = open(remote)) {
                fixture.operations().failPushTo(tag, GitOutcome.UNREACHABLE);
                var incomplete = fixture.release(author, key, forked.working());
                var releaseA = requiredTip(remote.repository(), StoreReferences.MAIN);

                var completed = fixture.release(author, key, forked.working());

                assertAll(
                        () -> assertEquals(StoreOutcome.INCOMPLETE, incomplete.outcome(), "A incomplete"),
                        () -> assertEquals(StoreResult.ok(new Release(tag, releaseA.name(), 1, false)), completed,
                                "OK naming A's release commit; the branch did not move on"),
                        () -> assertEquals(releaseA, tip(remote.repository(), tag), "v1 on A's release commit"),
                        () -> assertEquals(releaseA, tip(remote.repository(), StoreReferences.MAIN), "no new merge"),
                        () -> assertNull(tip(remote.repository(), StoreReferences.releaseTag(key, 2)), "no v2"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-6: an expected commit id that is not a full commit id is MALFORMED; nothing fetched")
        void invalidCommitIdIsMalformed(@Remote LocalRemote remote) {
            var key = document();
            var forked = fork(remote.repository(), key);
            var author = Author.of(pseudonym());
            var abbreviated = forked.working().name().substring(0, 12);
            var upperCase = forked.working().name().toUpperCase(Locale.ROOT);
            var expected = StoreResult.of(StoreOutcome.MALFORMED, "expectedCommitId: not a full commit id");

            try (var fixture = open(remote)) {
                var writer = fixture.writer();
                assertAll(
                        () -> assertEquals(expected, writer.release(author, ATTESTATION, key, abbreviated), "abbreviated"),
                        () -> assertEquals(expected, writer.release(author, ATTESTATION, key, upperCase), "upper case"),
                        () -> assertEquals(expected, writer.release(author, ATTESTATION, key, word()), "no hex"),
                        () -> assertEquals(List.of(), fixture.operations().fetches(), "nothing fetched"),
                        () -> assertEquals(List.of(), fixture.operations().pushes(), "nothing pushed"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-6: a pinned numbered release takes the entry's paths of the pinned commit")
        void numberedPinnedRelease(@Remote LocalRemote remote) {
            var collection = collection(Kind.NUMBERED);
            var key = entry(collection);
            var prefix = collection.name() + "/";
            var base = files(word());
            var mainTip = commit(remote.repository(), StoreReferences.MAIN, base);
            var entryFiles = files(prefix + key.id() + ".json");
            var pinned = commit(remote.repository(), StoreReferences.target(key),
                    merged(merged(base, entryFiles), files(prefix + DocumentPaths.COUNTER)), mainTip);
            var author = Author.of(pseudonym());

            try (var fixture = open(remote)) {
                var release = value(fixture.release(author, key, pinned));

                var commit = ObjectId.fromString(release.commitId());
                assertAll(
                        () -> assertEquals(List.of(mainTip), parents(remote.repository(), commit),
                                "main is the only parent"),
                        () -> assertEquals(merged(base, entryFiles), tree(remote.repository(), commit),
                                "the entry's paths of the pinned commit, no counter file"));
            }
        }
    }

    @Nested
    @DisplayName("Release record (GDR-STORE-6)")
    class Records {

        @Test
        @DisplayName("GDR-STORE-6: a release names a tag, a full commit id and a version from 1")
        void releaseRecordChecksItsComponents() {
            var key = document();
            var commit = ObjectId.zeroId().name().replace('0', 'a');
            var tag = StoreReferences.releaseTag(key, 1);
            var notACommit = word();

            assertAll(
                    () -> assertThrows(IllegalArgumentException.class, () -> new Release(StoreReferences.MAIN, commit,
                            1, false), "not a tag"),
                    () -> assertThrows(IllegalArgumentException.class, () -> new Release(tag, notACommit, 1, false),
                            "not a commit id"),
                    () -> assertThrows(IllegalArgumentException.class, () -> new Release(tag, commit, 0, false),
                            "version 0"),
                    () -> assertNotEquals(StoreReferences.releaseTag(key, 1), StoreReferences.releaseTag(key, 2),
                            "one tag per version"));
        }
    }
}
