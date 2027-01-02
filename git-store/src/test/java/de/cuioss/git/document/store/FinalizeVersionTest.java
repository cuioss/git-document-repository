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
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.LogRecord;
import java.util.stream.IntStream;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.core.RemotePolicy;
import de.cuioss.git.document.store.DocumentCollection.Kind;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.MalformedObjects;
import de.cuioss.git.document.testing.MalformedObjects.TreeCut;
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
import org.eclipse.jgit.errors.CorruptObjectException;
import org.eclipse.jgit.lib.CommitBuilder;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.RefUpdate;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.lib.TreeFormatter;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider;
import org.eclipse.jgit.treewalk.TreeWalk;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The finalizing of a document or numbered entry into a version against a {@code git-testing} local remote
 * (GDR-STORE-6): the merge into {@code main} as the versions {@code v1}, {@code v2}, each stored as a Git tag, the
 * entry-path-only merge of a numbered collection, the push of {@code main} and the version reference,
 * {@code INCOMPLETE} with its recovery, {@code REJECTED}, the lost lease, the version reference a pruning fetch of a
 * concurrent save cannot delete, and an existing version reference that is never moved.
 * {@link ScriptedRepositoryOperations} fails the push of one named reference and moves the remote between fetch and
 * push. With every log record captured down to trace, no path, content or pseudonym reaches a log record or a detail
 * (GDR-NFR-3). The version commit carries the store-composed subject {@code Finalize <collection>/<id> v<n>} followed by
 * the identity trailers (GDR-STORE-13) and, last, {@code Source-Commit} naming the finalized source commit, and a save that imitates both is never taken for a version commit whose
 * reference is missing.
 * <p>
 * Names, ids, pseudonyms, paths and contents are generated, long enough to appear nowhere by chance; the reference
 * layout, the message of the version commit, the outcomes and the details are the specified vocabulary and kept as
 * literals.
 */
@EnableGeneratorController
@EnableTestLogger(rootLevel = TestLogLevel.TRACE)
@DisplayName("Finalize a version (GDR-STORE-6)")
class FinalizeVersionTest {

    /** The attempts of every test: enough for one lost lease. */
    private static final int ATTEMPTS = 3;

    /** The deadline of a wait for a thread to park on a lock. */
    private static final long PARK_SECONDS = 10;

    /** The neutral trailers of the attestation of every finalize and save. */
    private static final List<Trailer> TRAILERS = List.of(new Trailer("Example-Key", "example value"),
            new Trailer("Example-Level", "2"));

    /** The fixed attestation of every finalize and save. */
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

    /**
     * The trailer block of a version commit: {@link #trailers(String)} followed, last, by {@code Source-Commit} with the
     * full id of the finalized source commit.
     */
    private static String versionTrailers(String pseudonym, ObjectId source) {
        return trailers(pseudonym) + "Source-Commit: " + source.name() + "\n";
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
        for (LogRecord logRecord : List.copyOf(TestLoggerFactory.getTestHandler().getRecords())) {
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

    /**
     * The writer under test with its transport double, its pause between lost leases, which never sleeps, and its
     * person directory.
     */
    private record Fixture(StoreWriter writer, ScriptedRepositoryOperations operations, RecordingLeasePause pause,
    TestPersonDirectory persons) implements AutoCloseable {

        /** The caller the directory of the writer resolves to the author. */
        Caller caller(Author author) {
            return persons.caller(author);
        }

        StoreResult<Version> finalizeVersion(Author author, DocumentKey key) {
            return writer.finalizeVersion(caller(author), ATTESTATION, key);
        }

        StoreResult<Version> finalizeVersion(Author author, DocumentKey key, ObjectId pinned) {
            return writer.finalizeVersion(caller(author), ATTESTATION, key, pinned.name());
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
        var persons = new TestPersonDirectory();
        var writer = value(CloneOpening.writer(new CloneOpening.Arguments(storeRepository, gitDir, user, configuration,
                        List.of(), operations, Clock.fixed(now, ZoneOffset.UTC), pause),
                new StoreProviders(source, persons, null)));
        return new Fixture(writer, operations, pause, persons);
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

    /** The subject of the version commit with the number, {@code Finalize <collection>/<id> v<n>}. */
    private static String message(DocumentKey key, int number) {
        return "Finalize " + key.collection().name() + "/" + key.id() + " v" + number;
    }

    @Nested
    @DisplayName("The attestation of a finalize (GDR-STORE-13)")
    class AttestationOfAFinalize {

        /** Asserts that the finalize wrote nothing: no further fetch, no push, main unchanged and no version reference. */
        private static void assertNothingWritten(Fixture fixture, int fetchesBefore, LocalRemote remote,
                DocumentKey key, Forked forked) {
            assertAll(
                    () -> assertEquals(fetchesBefore, fixture.operations().fetches().size(), "nothing was fetched"),
                    () -> assertEquals(List.of(), fixture.operations().pushes(), "nothing was pushed"),
                    () -> assertEquals(forked.main(), tip(remote.repository(), StoreReferences.MAIN),
                            "main is unchanged"),
                    () -> assertEquals(forked.working(), tip(remote.repository(), StoreReferences.target(key)),
                            "the working branch is unchanged"),
                    () -> assertNull(tip(remote.repository(), StoreReferences.version(key, 1)),
                            "no version reference"));
        }

        @Test
        @DisplayName("GDR-STORE-13: the exception trailers() throws on finalize propagates, nothing written")
        void throwingTrailersOnFinalize(@Remote LocalRemote remote) {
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
                var author = fixture.persons().caller(pseudonym());

                var failure = assertThrows(IllegalStateException.class,
                        () -> writer.finalizeVersion(author, throwing, key),
                        "the exception of the attestation is not caught");

                assertSame(thrown, failure, "the same exception");
                assertNothingWritten(fixture, fetches, remote, key, forked);
                assertNoRecordCarries(secret);
            }
        }

        @Test
        @DisplayName("GDR-STORE-13: the exception trailers() throws on a pinned finalize propagates, nothing written")
        void throwingTrailersOnPinnedFinalize(@Remote LocalRemote remote) {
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
                var author = fixture.persons().caller(pseudonym());
                var pinned = forked.working().name();

                var failure = assertThrows(UnsupportedOperationException.class,
                        () -> writer.finalizeVersion(author, throwing, key, pinned),
                        "the exception of the attestation is not caught");

                assertSame(thrown, failure, "the same exception");
                assertNothingWritten(fixture, fetches, remote, key, forked);
                assertNoRecordCarries(secret);
            }
        }

        /** Asserts that no log record's message carries {@code secret}. */
        private static void assertNoRecordCarries(String secret) {
            assertTrue(List.copyOf(TestLoggerFactory.getTestHandler().getRecords()).stream()
                            .noneMatch(logRecord -> String.valueOf(logRecord.getMessage()).contains(secret)),
                    "no log record carries the message");
        }

        @Test
        @DisplayName("GDR-STORE-13: a missing required trailer on finalize is MALFORMED, nothing written")
        void requiredTrailerMissingOnFinalize(@Remote LocalRemote remote) {
            var key = document();
            var forked = fork(remote.repository(), key);

            try (var fixture = open(remote, TestKeys.ed25519().source(), configuration(List.of("Missing-Key")))) {
                int fetches = fixture.operations().fetches().size();

                var result = fixture.finalizeVersion(Author.of(pseudonym()), key);

                assertEquals(StoreResult.of(StoreOutcome.MALFORMED, "attestation: required trailer 1: missing"),
                        result, "the position, never the key");
                assertNothingWritten(fixture, fetches, remote, key, forked);
            }
        }

        @Test
        @DisplayName("GDR-STORE-13: the version commit carries Actor, the attestation and Source-Commit last")
        void finalizeCarriesActorAndAttestation(@Remote LocalRemote remote) throws Exception {
            var key = document();
            var forked = fork(remote.repository(), key);
            var author = Author.of(pseudonym());

            try (var fixture = open(remote, TestKeys.ed25519().source(),
                         configuration(List.of("Example-Key", "Example-Level")))) {
                var version = value(fixture.finalizeVersion(author, key));

                assertEquals(message(key, 1) + "\n\n" + versionTrailers(author.pseudonym(), forked.working()),
                        parse(remote.repository(), ObjectId.fromString(version.commitId())).getFullMessage(),
                        "the subject, Actor, the attestation verbatim and in order, and the finalized source commit");
            }
        }
    }

    @Nested
    @DisplayName("Version commit and version reference (GDR-STORE-6)")
    class VersionCommits {

        @Test
        @DisplayName("GDR-STORE-6: a per-document finalize merges into main as v1, then v2; main and v<n> pushed")
        void perDocumentFinalizesV1ThenV2(@Remote LocalRemote remote) {
            var key = document();
            var target = StoreReferences.target(key);
            var forked = fork(remote.repository(), key);
            var author = Author.of(pseudonym());

            try (var fixture = open(remote)) {
                var first = value(fixture.finalizeVersion(author, key));
                var firstCommit = ObjectId.fromString(first.commitId());
                var later = merged(forked.merged(), files(key.collection().name() + "/" + key.id() + "/" + word()));
                var working = commit(remote.repository(), target, later, forked.working());

                var second = value(fixture.finalizeVersion(author, key));

                var secondCommit = ObjectId.fromString(second.commitId());
                assertAll(
                        () -> assertEquals(new Version(StoreReferences.version(key, 1), first.commitId(), 1, false),
                                first,
                                "the first finalize is v1"),
                        () -> assertEquals(List.of(forked.main(), forked.working()),
                                parents(remote.repository(), firstCommit), "main tip and working tip"),
                        () -> assertEquals(forked.merged(), tree(remote.repository(), firstCommit),
                                "the merged tree"),
                        () -> assertEquals(message(key, 1) + "\n\n"
                                + versionTrailers(author.pseudonym(), forked.working()),
                                parse(remote.repository(), firstCommit).getFullMessage(),
                                "the store-composed subject, the identity trailers and the merged working tip"),
                        () -> assertEquals(message(key, 2) + "\n\n" + versionTrailers(author.pseudonym(), working),
                                parse(remote.repository(), secondCommit).getFullMessage(),
                                "v2 names the later working tip"),
                        () -> assertEquals(author.pseudonym(),
                                parse(remote.repository(), firstCommit).getAuthorIdent().getName(),
                                "the user who finalizes is the author"),
                        () -> assertEquals(firstCommit, tip(remote.repository(), StoreReferences.version(key, 1)),
                                "v1 stays on the first version commit"),
                        () -> assertEquals(StoreReferences.version(key, 2), second.reference(), "the second is v2"),
                        () -> assertEquals(2, second.number(), "version 2"),
                        () -> assertEquals(List.of(firstCommit, working),
                                parents(remote.repository(), secondCommit), "on the first version commit"),
                        () -> assertEquals(later, tree(remote.repository(), secondCommit), "the later change"),
                        () -> assertEquals(secondCommit, tip(remote.repository(), StoreReferences.MAIN),
                                "main on the remote"),
                        () -> assertEquals(secondCommit, tip(remote.repository(), second.reference()),
                                "the reference on the remote"),
                        () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.INFO,
                                GitStoreLogMessages.INFO.FINALIZED.resolveIdentifierString()));
            }
        }

        @Test
        @DisplayName("GDR-STORE-6: a numbered finalize merges only the entry's paths, main its only parent")
        void numberedFinalizeMergesOnlyTheEntry(@Remote LocalRemote remote) {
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
            var collectionTip = commit(remote.repository(), StoreReferences.target(key), branch, mainTip);
            var author = Author.of(pseudonym());

            try (var fixture = open(remote)) {
                var version = value(fixture.finalizeVersion(author, key));

                var commit = ObjectId.fromString(version.commitId());
                assertAll(
                        () -> assertEquals(message(key, 1) + "\n\n" + versionTrailers(author.pseudonym(), collectionTip),
                                parse(remote.repository(), commit).getFullMessage(),
                                "Source-Commit names the collection branch tip the entry was taken from"),
                        () -> assertEquals(StoreReferences.version(key, 1), version.reference(), "v1"),
                        () -> assertEquals(List.of(mainTip), parents(remote.repository(), commit),
                                "main is the only parent"),
                        () -> assertEquals(merged(base, entryFiles), tree(remote.repository(), commit),
                                "only the entry's paths; no other entry, no counter file"),
                        () -> assertEquals(commit, tip(remote.repository(), version.reference()), "the reference pushed"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-13: a pinned finalize names the pinned commit in Source-Commit; v1 stays lightweight")
        void pinnedFinalizeNamesThePinnedCommit(@Remote LocalRemote remote) throws Exception {
            var key = document();
            var forked = fork(remote.repository(), key);
            var author = Author.of(pseudonym());

            try (var fixture = open(remote)) {
                var version = value(fixture.finalizeVersion(author, key, forked.working()));

                var commit = ObjectId.fromString(version.commitId());
                Ref reference = Objects.requireNonNull(remote.repository().exactRef(version.reference()),
                        "the version reference exists");
                assertAll(
                        () -> assertEquals(message(key, 1) + "\n\n"
                                + versionTrailers(author.pseudonym(), forked.working()),
                                parse(remote.repository(), commit).getFullMessage(), "Source-Commit last, the pin"),
                        () -> assertEquals(commit, reference.getObjectId(), "the reference names the commit"),
                        () -> assertNull(remote.repository().getRefDatabase().peel(reference).getPeeledObjectId(),
                                "a lightweight reference, no annotated tag object"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-6: an existing version reference is never moved; the finalize takes the next version")
        void existingReferenceIsNeverMoved(@Remote LocalRemote remote) throws Exception {
            var key = document();
            var forked = fork(remote.repository(), key);
            var v1 = StoreReferences.version(key, 1);
            setRef(remote.repository(), v1, forked.main());
            var author = Author.of(pseudonym());

            try (var fixture = open(remote)) {
                var version = value(fixture.finalizeVersion(author, key));

                assertAll(
                        () -> assertEquals(StoreReferences.version(key, 2), version.reference(), "the next version"),
                        () -> assertEquals(forked.main(), tip(remote.repository(), v1), "v1 is not moved"),
                        () -> assertEquals(ObjectId.fromString(version.commitId()),
                                tip(remote.repository(), version.reference()), "v2 on the version commit"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-6: after v999999999 the next finalize is REFUSED, nothing written or pushed")
        void refusesFinalizeBeyondHighestVersion(@Remote LocalRemote remote) throws Exception {
            var key = document();
            fork(remote.repository(), key);
            var highest = StoreReferences.version(key, StoreReferences.MAX_VERSION_NUMBER);
            var version = FixtureRefs.versionCommit(remote.repository(), highest, Instant.ofEpochSecond(100_000));
            var main = tip(remote.repository(), StoreReferences.MAIN);
            var author = Author.of(pseudonym());

            try (var fixture = open(remote)) {
                var refused = fixture.finalizeVersion(author, key);

                assertAll(
                        () -> assertEquals(StoreOutcome.REFUSED, refused.outcome(), "refused"),
                        () -> assertEquals(DocumentFinalization.VERSIONS_EXHAUSTED, refused.detail(),
                                "the detail names the rule"),
                        () -> assertFalse(String.valueOf(refused.detail()).contains(key.id()),
                                "the detail never names the key"),
                        () -> assertEquals(List.of(), fixture.operations().pushes(), "nothing is pushed"),
                        () -> assertEquals(main, tip(remote.repository(), StoreReferences.MAIN),
                                "main is unchanged"),
                        () -> assertEquals(version, tip(remote.repository(), highest),
                                "the highest version is not moved"),
                        () -> assertNull(tip(remote.repository(), StoreReferences.versions(key) + "v1000000000"),
                                "no reference beyond the highest version on the remote"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-6: content without versions and a missing branch finalize nothing")
        void refusals(@Remote LocalRemote remote) {
            var mainContent = entry(collection(Kind.MAIN));
            var missing = document();
            var mainTip = commit(remote.repository(), StoreReferences.MAIN, files(word()));
            var author = Author.of(pseudonym());

            try (var fixture = open(remote)) {
                assertAll(
                        () -> assertEquals(StoreResult.of(StoreOutcome.MALFORMED, "key: content without versions"),
                                fixture.finalizeVersion(author, mainContent), "content without versions"),
                        () -> assertEquals(new StoreResult<>(new StoreResult.PassedOn(GitOutcome.NOT_FOUND), null,
                                        StoreReferences.target(missing) + ": not found"),
                                fixture.finalizeVersion(author, missing), "a missing working branch"),
                        () -> assertEquals(List.of(), fixture.operations().pushes(), "nothing is pushed"),
                        () -> assertEquals(mainTip, tip(remote.repository(), StoreReferences.MAIN),
                                "main is unchanged"),
                        () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                                GitStoreLogMessages.WARN.FINALIZE_NOT_COMPLETED.resolveIdentifierString()));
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
                var result = fixture.finalizeVersion(author, key);

                assertAll(
                        () -> assertEquals(new StoreResult<>(new StoreResult.PassedOn(GitOutcome.CONFLICT), null,
                                target + ": 1 conflicting paths"), result, "the number of paths only"),
                        () -> assertEquals(List.of(), fixture.operations().pushes(), "nothing is pushed"),
                        () -> assertEquals(mainTip, tip(remote.repository(), StoreReferences.MAIN),
                                "main is unchanged"),
                        () -> assertNull(tip(remote.repository(), StoreReferences.version(key, 1)), "no v1"),
                        () -> assertNothingLeaks(result.detail(),
                                List.of(path, base.get(path), mine, theirs, author.pseudonym())));
            }
        }

        @Test
        @DisplayName("GDR-STORE-6: a finalize keeps the mode of an executable file the working branch adds or changes")
        void finalizeKeepsFileModes(@Remote LocalRemote remote) {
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
                var version = value(fixture.finalizeVersion(author, key));

                var commit = ObjectId.fromString(version.commitId());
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
        @DisplayName("GDR-STORE-6: a save on main with the subject of a missing version is none; the finalize merges")
        void saveWithFinalizeSubjectIsNoVersionCommit(@Remote LocalRemote remote) throws Exception {
            var key = document();
            var forked = fork(remote.repository(), key);
            var saved = commit(remote.repository(), StoreReferences.MAIN,
                    merged(tree(remote.repository(), forked.main()), files("m" + word() + "/" + word())), Map.of(),
                    message(key, 1), forked.main());
            var author = Author.of(pseudonym());

            try (var fixture = open(remote)) {
                var version = value(fixture.finalizeVersion(author, key));

                var commit = ObjectId.fromString(version.commitId());
                assertAll(
                        () -> assertNotEquals(saved, commit, "the save is not taken for the version commit"),
                        () -> assertEquals(StoreReferences.version(key, 1), version.reference(), "v1"),
                        () -> assertEquals(List.of(saved, forked.working()), parents(remote.repository(), commit),
                                "merged onto the save"),
                        () -> assertEquals(commit, tip(remote.repository(), StoreReferences.MAIN), "main moved"),
                        () -> assertEquals(commit, tip(remote.repository(), version.reference()),
                                "the version reference on the version commit, not on the save"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-13: a save imitating the finalize subject and its trailers is refused; the finalize merges")
        void saveImitatingFinalizeSubjectAndTrailersIsRefused(@Remote LocalRemote remote) {
            var key = document();
            var forked = fork(remote.repository(), key);
            var author = Author.of(pseudonym());
            var forger = Author.of(pseudonym());
            var crafted = message(key, 1) + "\n\n" + trailers(author.pseudonym());

            try (var fixture = open(remote)) {
                value(fixture.writer().draft(fixture.caller(forger), key, List.of(new GitTreeEdit.Put(
                        key.collection().name() + "/" + key.id() + ".json",
                        content().getBytes(StandardCharsets.UTF_8))), word()));
                var refused = fixture.writer().save(fixture.caller(forger), ATTESTATION, key, Map.of(), crafted);

                var version = value(fixture.finalizeVersion(author, key));

                var commit = ObjectId.fromString(version.commitId());
                assertAll(
                        () -> assertEquals(new SaveResult.NotSaved(StoreOutcome.MALFORMED,
                                IdentityTrailers.MESSAGE_RESERVED), refused, "the save is refused"),
                        () -> assertEquals(StoreReferences.version(key, 1), version.reference(), "v1"),
                        () -> assertEquals(List.of(forked.main(), forked.working()),
                                parents(remote.repository(), commit), "a version commit merged onto main"),
                        () -> assertEquals(commit, tip(remote.repository(), version.reference()),
                                "the version reference on the version commit"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-6: a save of an entry with the finalize subject and a body never becomes a version")
        void numberedSaveWithFinalizeSubjectAndBodyNeverBecomesAVersion(@Remote LocalRemote remote) {
            var collection = collection(Kind.NUMBERED);
            var key = entry(collection);
            var path = collection.name() + "/" + key.id() + ".json";
            var base = files(word());
            var mainTip = commit(remote.repository(), StoreReferences.MAIN, base);
            commit(remote.repository(), StoreReferences.target(key), merged(base, files(path)), mainTip);
            var author = Author.of(pseudonym());

            try (var fixture = open(remote)) {
                value(fixture.writer().draft(fixture.caller(author), key, List.of(new GitTreeEdit.Put(path,
                        content().getBytes(StandardCharsets.UTF_8))), word()));
                var refused = fixture.writer().save(fixture.caller(author), ATTESTATION, key, Map.of(),
                        message(key, 1) + "\n\n" + word());

                var version = value(fixture.finalizeVersion(author, key));

                var commit = ObjectId.fromString(version.commitId());
                assertAll(
                        () -> assertEquals(new SaveResult.NotSaved(StoreOutcome.MALFORMED,
                                ExplicitSave.FINALIZE_SUBJECT), refused, "the save is refused"),
                        () -> assertEquals(List.of(mainTip), parents(remote.repository(), commit),
                                "a new version commit onto main"),
                        () -> assertTrue(parse(remote.repository(), commit).getFullMessage()
                                        .startsWith(message(key, 1) + "\n\n" + "Actor: "),
                                "the version commit carries the trailers"),
                        () -> assertEquals(commit, tip(remote.repository(), version.reference()),
                                "the version reference on the version commit"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-13: a save onto main with the finalize subject of another entry is refused")
        void saveOntoMainWithFinalizeSubjectOfAnotherEntryIsRefused(@Remote LocalRemote remote) throws Exception {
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
                value(fixture.writer().draft(fixture.caller(author), mainKey, List.of(new GitTreeEdit.Put(entryPath,
                        forged.getBytes(StandardCharsets.UTF_8))), word()));
                var refused = fixture.writer().save(fixture.caller(author), ATTESTATION, mainKey, Map.of(), message(key, 1));
                var mainAfterRefusal = tip(remote.repository(), StoreReferences.MAIN);

                var version = value(fixture.finalizeVersion(author, key));

                var commit = ObjectId.fromString(version.commitId());
                assertAll(
                        () -> assertEquals(new SaveResult.NotSaved(StoreOutcome.MALFORMED,
                                ExplicitSave.FINALIZE_SUBJECT), refused, "the save is refused"),
                        () -> assertEquals(mainTip, mainAfterRefusal, "main is unchanged by the refused save"),
                        () -> assertEquals(List.of(mainTip), parents(remote.repository(), commit),
                                "a new version commit onto main"),
                        () -> assertNotEquals(forged, tree(remote.repository(), commit).get(entryPath),
                                "the entry finalized from the collection branch, not the forged content"),
                        () -> assertEquals(commit, tip(remote.repository(), version.reference()),
                                "the version reference on the version commit"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-13: a save onto main keeps an ordinary subject and one that only starts with Finalize")
        void saveOntoMainWithOrdinarySubjectIsSaved(@Remote LocalRemote remote) {
            var mainKey = entry(collection(Kind.MAIN));
            var other = entry(collection(Kind.NUMBERED));
            commit(remote.repository(), StoreReferences.MAIN, files(word()));
            var author = Author.of(pseudonym());
            List<String> subjects = List.of(word(), "Finalize notes " + word(), message(other, 1) + " " + word(),
                    "Finalize " + other.collection().name() + "/" + other.id() + " v");

            try (var fixture = open(remote)) {
                for (String subject : subjects) {
                    value(fixture.writer().draft(fixture.caller(author), mainKey, List.of(new GitTreeEdit.Put(word(),
                            content().getBytes(StandardCharsets.UTF_8))), word()));
                    var saved = fixture.writer().save(fixture.caller(author), ATTESTATION, mainKey, Map.of(), subject);

                    assertInstanceOf(SaveResult.Saved.class, saved, () -> "saved: " + saved);
                }
            }
        }

        @Test
        @DisplayName("GDR-STORE-6: before main exists a save onto a working branch with the finalize subject of another "
                + "document is refused, so the first version commit puts no such commit on main")
        void saveWithFinalizeSubjectOfAnotherDocumentBeforeMainIsRefused(@Remote LocalRemote remote) throws Exception {
            var key = document();
            var other = value(DocumentKey.of(key.collection(), Ulid.next()));
            var path = key.collection().name() + "/" + key.id() + ".json";
            var target = StoreReferences.target(key);
            var workingTip = commit(remote.repository(), target, files(path));
            var author = Author.of(pseudonym());

            try (var fixture = open(remote)) {
                value(fixture.writer().draft(fixture.caller(author), key, List.of(new GitTreeEdit.Put(path,
                        content().getBytes(StandardCharsets.UTF_8))), word()));
                var refused = fixture.writer().save(fixture.caller(author), ATTESTATION, key, Map.of(),
                        message(other, 1));
                var branchAfterRefusal = tip(remote.repository(), target);

                var version = value(fixture.finalizeVersion(author, key));
                // what another writer than the store can still do: the tag of the other document onto that branch
                setRef(remote.repository(), StoreReferences.version(other, 1),
                        Objects.requireNonNull(branchAfterRefusal));
                var tags = VersionTags.of(remote.repository(), other);

                var commit = ObjectId.fromString(version.commitId());
                assertAll(
                        () -> assertEquals(new SaveResult.NotSaved(StoreOutcome.MALFORMED,
                                ExplicitSave.FINALIZE_SUBJECT), refused, "the save is refused"),
                        () -> assertEquals(workingTip, branchAfterRefusal, "nothing reached the working branch"),
                        () -> assertEquals(List.of(workingTip), parents(remote.repository(), commit),
                                "the first version commit has the working branch as its only parent"),
                        () -> assertEquals(commit, tip(remote.repository(), StoreReferences.MAIN),
                                "main starts at the version commit"),
                        () -> assertEquals(List.of(), tags.versions(),
                                "a tag of the other document on the chain of main is no version"),
                        () -> assertEquals(List.of(new VersionTags.ForeignTag(StoreReferences.version(other, 1),
                                workingTip)), tags.foreign(), "it is a foreign tag"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-6: a save outside the entry with the subject of its missing version is no version commit")
        void numberedSaveWithFinalizeSubjectIsNoVersionCommit(@Remote LocalRemote remote) {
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
                var version = value(fixture.finalizeVersion(author, key));

                var commit = ObjectId.fromString(version.commitId());
                assertAll(
                        () -> assertNotEquals(saved, commit, "the save is not taken for the version commit"),
                        () -> assertEquals(List.of(saved), parents(remote.repository(), commit), "onto the save"),
                        () -> assertEquals(merged(savedFiles, entryFiles), tree(remote.repository(), commit),
                                "the entry merged"),
                        () -> assertEquals(commit, tip(remote.repository(), version.reference()),
                                "the version reference on the version commit, not on the save"));
            }
        }
    }

    @Nested
    @DisplayName("Push of main and the version reference (GDR-STORE-6)")
    class Pushes {

        @Test
        @DisplayName("GDR-STORE-6: a failed push of v<n> is INCOMPLETE; the repeat creates only the missing reference")
        void incompleteThenRepeatCreatesOnlyTheReference(@Remote LocalRemote remote) throws Exception {
            var key = document();
            var forked = fork(remote.repository(), key);
            var reference = StoreReferences.version(key, 1);
            var author = Author.of(pseudonym());

            try (var fixture = open(remote)) {
                fixture.operations().failPushTo(reference, GitOutcome.UNREACHABLE);

                var incomplete = fixture.finalizeVersion(author, key);

                var mainTip = requiredTip(remote.repository(), StoreReferences.MAIN);
                int pushesBefore = fixture.operations().pushes().size();
                var repeated = value(fixture.finalizeVersion(author, key));
                var pushes = fixture.operations().pushes();
                assertAll(
                        () -> assertEquals(
                                StoreResult.of(StoreOutcome.INCOMPLETE, reference + ": not pushed (UNREACHABLE)"),
                                incomplete, "incomplete"),
                        () -> assertEquals(List.of(forked.main(), forked.working()),
                                parents(remote.repository(), mainTip), "main moved to the version commit"),
                        () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                                GitStoreLogMessages.WARN.FINALIZE_INCOMPLETE.resolveIdentifierString()),
                        () -> assertEquals(new Version(reference, mainTip.name(), 1, false), repeated,
                                "the version reference on that commit, the working branch unchanged since"),
                        () -> assertEquals(mainTip, tip(remote.repository(), StoreReferences.MAIN),
                                "no second merge"),
                        () -> assertEquals(mainTip, tip(remote.repository(), reference), "the reference on the remote"),
                        () -> assertEquals(pushesBefore + 1, pushes.size(), "one push only"),
                        () -> assertEquals(reference, pushes.getLast().remoteRef(), "the push of the version reference"),
                        () -> assertNothingLeaks(incomplete.detail(),
                                List.of(key.collection().name() + "/" + key.id() + ".json", author.pseudonym())));
            }
        }

        @Test
        @DisplayName("GDR-STORE-12: a repeat that only pushes the missing v<n> succeeds with an unavailable signing source")
        void referenceOnlyRecoveryNeedsNoSigning(@Remote LocalRemote remote) throws Exception {
            var key = document();
            fork(remote.repository(), key);
            var reference = StoreReferences.version(key, 1);
            var author = Author.of(pseudonym());
            var source = new SwitchableSource();

            try (var fixture = open(remote, source)) {
                fixture.operations().failPushTo(reference, GitOutcome.UNREACHABLE);
                var incomplete = fixture.finalizeVersion(author, key);
                var mainTip = requiredTip(remote.repository(), StoreReferences.MAIN);
                source.makeUnavailable();
                int publicKeyCalls = source.publicKeyCalls();

                var repeated = fixture.finalizeVersion(author, key);

                assertAll(
                        () -> assertEquals(StoreOutcome.INCOMPLETE, incomplete.outcome(), "first incomplete"),
                        () -> assertEquals(StoreResult.ok(new Version(reference, mainTip.name(), 1, false)), repeated,
                                "the version reference pushed without signing"),
                        () -> assertEquals(mainTip, tip(remote.repository(), reference), "the reference on the remote"),
                        () -> assertEquals(publicKeyCalls, source.publicKeyCalls(), "the source was not asked"));
            }
        }

        /**
         * A pinned finalize merged v1 but its reference did not reach the remote; another save then moved the working
         * branch. The retry pinned to the same saved commit completes v1 and compares that pinned commit, not the moved
         * tip, with what v1 merged: its saved commit is in v1, so no newer save of its own exists.
         */
        @Test
        @DisplayName("GDR-STORE-6: a pinned repair after another save reports newerSaveExists against the pin, false")
        void pinnedRepairComparesThePin(@Remote LocalRemote remote) throws Exception {
            var key = document();
            var forked = fork(remote.repository(), key);
            var reference = StoreReferences.version(key, 1);
            var author = Author.of(pseudonym());

            try (var fixture = open(remote)) {
                fixture.operations().failPushTo(reference, GitOutcome.UNREACHABLE);
                var incomplete = fixture.finalizeVersion(author, key, forked.working());
                var versionCommit = requiredTip(remote.repository(), StoreReferences.MAIN);
                var later = commit(remote.repository(), StoreReferences.target(key),
                        merged(tree(remote.repository(), forked.working()), files(word() + "n")), forked.working());

                var repaired = fixture.finalizeVersion(author, key, forked.working());

                assertAll(
                        () -> assertEquals(StoreOutcome.INCOMPLETE, incomplete.outcome(), "first incomplete"),
                        () -> assertEquals(List.of(forked.main(), forked.working()),
                                parents(remote.repository(), versionCommit), "v1 merged the pinned commit"),
                        () -> assertEquals(StoreResult.ok(new Version(reference, versionCommit.name(), 1, false)),
                                repaired, "v1 completed; the pinned commit is no newer than v1"),
                        () -> assertEquals(versionCommit, tip(remote.repository(), reference),
                                "the reference on the remote"),
                        () -> assertEquals(later, tip(remote.repository(), StoreReferences.target(key)),
                                "the working branch moved on to the other save"));
            }
        }

        /** The pin of a repair, resolved from the commit the unfinished finalize saved. */
        private interface PinOf {

            ObjectId of(Repository repository, ObjectId saved) throws IOException;
        }

        /**
         * A numbered entry whose finalize merged v1 without its reference is repaired by a finalize pinned to a commit
         * the clone does not hold as a commit: the repair completes v1 and reports a newer save, as for a per-document
         * collection, and the retry that pins the same id is the conflict of the pin check.
         */
        private void numberedRepairWithAPin(LocalRemote remote, PinOf pinOf) throws IOException {
            var collection = collection(Kind.NUMBERED);
            var key = entry(collection);
            var path = collection.name() + "/" + key.id() + ".json";
            var reference = StoreReferences.version(key, 1);
            var base = files(word());
            var start = commit(remote.repository(), StoreReferences.MAIN, base);
            var saved = commit(remote.repository(), StoreReferences.target(key), merged(base, files(path)), start);
            var author = Author.of(pseudonym());

            try (var fixture = open(remote)) {
                fixture.operations().failPushTo(reference, GitOutcome.UNREACHABLE);
                var incomplete = fixture.finalizeVersion(author, key, saved);
                var versionCommit = requiredTip(remote.repository(), StoreReferences.MAIN);
                var pin = pinOf.of(remote.repository(), saved);

                var repaired = fixture.finalizeVersion(author, key, pin);
                var retried = fixture.finalizeVersion(author, key, pin);

                assertAll(
                        () -> assertEquals(StoreOutcome.INCOMPLETE, incomplete.outcome(), "first incomplete"),
                        () -> assertEquals(StoreResult.ok(new Version(reference, versionCommit.name(), 1, true)),
                                repaired, "v1 completed; a pin that is no commit of the clone is not v1's commit"),
                        () -> assertEquals(versionCommit, tip(remote.repository(), reference),
                                "the reference on the remote"),
                        () -> assertEquals(new StoreResult.PassedOn(GitOutcome.CONFLICT), retried.outcome(),
                                "the retry is the conflict of the pin check"),
                        () -> assertEquals(versionCommit, tip(remote.repository(), StoreReferences.MAIN),
                                "main unchanged by the repair and the retry"));
            }
        }

        /**
         * The branch of a numbered collection holds every entry, so the repair of v1 reports a newer save for a save of
         * its own entry only, not for one of a neighbour.
         */
        @ParameterizedTest
        @ValueSource(booleans = {false, true})
        @DisplayName("GDR-STORE-6: a numbered repair reports a newer save when the entry was saved again, not when another was")
        void numberedRepairAfterAnotherSave(boolean sameEntry, @Remote LocalRemote remote) throws Exception {
            var collection = collection(Kind.NUMBERED);
            var key = entry(collection);
            var path = collection.name() + "/" + key.id() + ".json";
            var savedAgain = sameEntry ? path : collection.name() + "/" + entry(collection).id() + ".json";
            var reference = StoreReferences.version(key, 1);
            var base = files(word());
            var start = commit(remote.repository(), StoreReferences.MAIN, base);
            var first = merged(base, files(path));
            var saved = commit(remote.repository(), StoreReferences.target(key), first, start);
            var author = Author.of(pseudonym());

            try (var fixture = open(remote)) {
                fixture.operations().failPushTo(reference, GitOutcome.UNREACHABLE);
                var incomplete = fixture.finalizeVersion(author, key);
                var versionCommit = requiredTip(remote.repository(), StoreReferences.MAIN);
                commit(remote.repository(), StoreReferences.target(key), merged(first, files(savedAgain)), saved);

                var repaired = fixture.finalizeVersion(author, key);

                assertAll(
                        () -> assertEquals(StoreOutcome.INCOMPLETE, incomplete.outcome(), "first incomplete"),
                        () -> assertEquals(StoreResult.ok(new Version(reference, versionCommit.name(), 1, sameEntry)),
                                repaired, "v1 completed"),
                        () -> assertEquals(versionCommit, tip(remote.repository(), reference),
                                "the reference on the remote"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-6: a numbered version commit whose name another tag took is what the next finalize"
                + " compares main with")
        void numberedFinalizeAfterItsNameWasTaken(@Remote LocalRemote remote) throws Exception {
            var collection = collection(Kind.NUMBERED);
            var key = entry(collection);
            var path = collection.name() + "/" + key.id() + ".json";
            var base = files(word());
            var start = commit(remote.repository(), StoreReferences.MAIN, base);
            var saved = commit(remote.repository(), StoreReferences.target(key), merged(base, files(path)), start);
            var author = Author.of(pseudonym());

            try (var fixture = open(remote)) {
                fixture.operations().failPushTo(StoreReferences.version(key, 1), GitOutcome.UNREACHABLE);
                var incomplete = fixture.finalizeVersion(author, key);
                var untagged = requiredTip(remote.repository(), StoreReferences.MAIN);
                MalformedObjects.writeLooseRef(remote.repository(), StoreReferences.version(key, 1), saved);
                var changed = commit(remote.repository(), StoreReferences.target(key), merged(base, files(path)),
                        saved);

                var second = fixture.finalizeVersion(author, key);

                assertAll(
                        () -> assertEquals(StoreOutcome.INCOMPLETE, incomplete.outcome(), "first incomplete"),
                        () -> assertTrue(second.isOk(), () -> "the changed entry is finalized: " + second.detail()),
                        () -> assertEquals(2, Objects.requireNonNull(second.value()).number(),
                                "under the next free number"),
                        () -> assertEquals(List.of(untagged), parents(remote.repository(),
                                requiredTip(remote.repository(), StoreReferences.MAIN)),
                                "on top of the version commit without a reference"),
                        () -> assertEquals(saved, tip(remote.repository(), StoreReferences.version(key, 1)),
                                "the other tag is left as it is"),
                        () -> assertEquals(tree(remote.repository(), changed).get(path), tree(remote.repository(),
                                        requiredTip(remote.repository(), StoreReferences.MAIN)).get(path),
                                "main holds the entry"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-6: a numbered repair pinned to an id the clone never fetched completes v1, newer save")
        void numberedRepairPinnedToAMissingCommit(@Remote LocalRemote remote) throws Exception {
            numberedRepairWithAPin(remote, (repository, saved) -> ObjectId.fromString("1".repeat(40)));
        }

        @Test
        @DisplayName("GDR-STORE-6: a numbered repair pinned to a tree id completes v1, newer save")
        void numberedRepairPinnedToATree(@Remote LocalRemote remote) throws Exception {
            numberedRepairWithAPin(remote, (repository, saved) -> {
                try (var walk = new RevWalk(repository)) {
                    return walk.parseCommit(saved).getTree().copy();
                }
            });
        }

        /**
         * A numbered entry whose finalize merged v1 without its reference is repeated pinned to a commit of the clone
         * whose root tree holds one directory with a tree cut off inside its one entry: the comparison of the pinned
         * commit with v1 enters that directory, whose tree the {@code CanonicalTreeParser} of JGit 8.0.0 reads with
         * {@link ArrayIndexOutOfBoundsException} and
         * {@code RepositoryReader} converts. The repeat ends as the passed-on {@code FAILED}, and its receipt still holds
         * the version commit it found on {@code main}, recorded before the comparison, and no version.
         */
        @ParameterizedTest(name = "{0}")
        @EnumSource(TreeCut.class)
        @DisplayName("GDR-STORE-10: a numbered repair whose pin comparison fails records the version commit on main")
        void numberedRepairWithAFailingComparisonRecordsTheVersionCommit(TreeCut shape, @Remote LocalRemote remote)
                throws Exception {
            var collection = collection(Kind.NUMBERED);
            var key = entry(collection);
            var path = collection.name() + "/" + key.id() + ".json";
            var reference = StoreReferences.version(key, 1);
            var base = files(word());
            var start = commit(remote.repository(), StoreReferences.MAIN, base);
            var saved = commit(remote.repository(), StoreReferences.target(key), merged(base, files(path)), start);
            var author = Author.of(pseudonym());

            try (var fixture = open(remote)) {
                fixture.operations().failPushTo(reference, GitOutcome.UNREACHABLE);
                var incomplete = fixture.finalizeVersion(author, key, saved);
                var versionCommit = requiredTip(remote.repository(), StoreReferences.MAIN);
                Repository clone = fixture.writer().repository();
                // the directory sorts before the collection, so the walk enters it before it meets a path of the entry
                var pin = MalformedObjects.commit(clone,
                        MalformedObjects.truncatedDirectoryTree(clone, "a" + word(), word(), shape), word());
                var receipt = new SaveReceipt();

                var repeated = fixture.writer().finalizeVersion(fixture.caller(author), ATTESTATION, key, pin.name(),
                        receipt);

                assertAll(
                        () -> assertEquals(StoreOutcome.INCOMPLETE, incomplete.outcome(), "first incomplete"),
                        () -> assertEquals(new StoreResult.PassedOn(GitOutcome.FAILED), repeated.outcome(), "failed"),
                        () -> assertEquals(StoreReferences.target(key) + ": " + CorruptObjectException.class.getName(),
                                repeated.detail(), "naming the converted class"),
                        () -> assertEquals(Optional.of(versionCommit.name()), receipt.commitId(),
                                "the receipt holds the version commit on main"),
                        () -> assertEquals(versionCommit, tip(remote.repository(), StoreReferences.MAIN),
                                "main unchanged by the repeat"),
                        () -> assertEquals(Optional.empty(), receipt.version(), "no version"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-6: a refused push of main is REJECTED at once; no version reference reaches the remote")
        void refusedPushOfMainIsRejected(@Remote LocalRemote remote) {
            var key = document();
            var forked = fork(remote.repository(), key);
            var author = Author.of(pseudonym());

            try (var fixture = open(remote)) {
                fixture.operations().failPushTo(StoreReferences.MAIN, GitOutcome.REJECTED);

                var result = fixture.finalizeVersion(author, key);

                assertAll(
                        () -> assertEquals(new StoreResult<>(new StoreResult.PassedOn(GitOutcome.REJECTED), null,
                                ScriptedRepositoryOperations.SCRIPTED), result, "rejected"),
                        () -> assertEquals(1, fixture.operations().pushes().size(),
                                "no further attempt, no version reference"),
                        () -> assertEquals(forked.main(), tip(remote.repository(), StoreReferences.MAIN),
                                "main is unchanged"),
                        () -> assertNull(tip(remote.repository(), StoreReferences.version(key, 1)),
                                "no version reference on the remote"),
                        () -> assertNull(tip(fixture.writer().binaries().storeClone().repository(),
                                StoreReferences.version(key, 1)), "the local v1 of the attempt is deleted again"),
                        () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                                GitStoreLogMessages.WARN.FINALIZE_NOT_COMPLETED.resolveIdentifierString()));
            }
        }

        @Test
        @DisplayName("GDR-STORE-6: a lease of main lost on every attempt leaves no local v1; its snapshot finds nothing")
        void lostLeaseOnEveryAttemptLeavesNoLocalReference(@Remote LocalRemote remote) {
            var key = document();
            var forked = fork(remote.repository(), key);
            var reference = StoreReferences.version(key, 1);
            var author = Author.of(pseudonym());

            try (var fixture = open(remote)) {
                fixture.operations().failPushTo(StoreReferences.MAIN, refusals(ATTEMPTS));

                var result = fixture.finalizeVersion(author, key);

                var clone = fixture.writer().binaries().storeClone().repository();
                try (var index = value(StoreIndex.<String>open(fixture.writer(), Map.of()))) {
                    var snapshot = index.snapshot(reference);
                    assertAll(
                            () -> assertEquals(new StoreResult<>(new StoreResult.PassedOn(GitOutcome.REJECTED), null,
                                            StoreReferences.MAIN + ": lease refused on every attempt (" + ATTEMPTS + ")"),
                                    result, "rejected after the last attempt"),
                            () -> assertNull(tip(clone, reference),
                                    "no local version reference of a commit the remote never accepted"),
                            () -> assertEquals(new StoreResult.PassedOn(GitOutcome.NOT_FOUND), snapshot.outcome(),
                                    "the snapshot of the version reference finds nothing"),
                            () -> assertEquals(forked.main(), tip(clone, StoreReferences.MAIN),
                                    "the local main is not moved"),
                            () -> assertNull(tip(remote.repository(), reference), "no version reference on the remote"));
                }
            }
        }

        @Test
        @DisplayName("GDR-STORE-6: a lost lease of main retries from the fetch and finalizes onto the new tip")
        void lostLeaseRetries(@Remote LocalRemote remote) {
            var key = document();
            var forked = fork(remote.repository(), key);
            var author = Author.of(pseudonym());

            try (var fixture = open(remote)) {
                ObjectId[] moved = new ObjectId[1];
                fixture.operations().beforeNextPush(() -> moved[0] = commit(remote.repository(),
                        StoreReferences.MAIN, merged(forked.merged(), files(word() + "y")), forked.main()));

                var version = value(fixture.finalizeVersion(author, key));

                var commit = ObjectId.fromString(version.commitId());
                assertAll(
                        () -> assertEquals(StoreReferences.version(key, 1), version.reference(),
                                "still v1: the unpushed local version reference was deleted after the lost lease"),
                        () -> assertEquals(2, fixture.operations().fetches().size(), "a second attempt"),
                        () -> assertEquals(List.of(moved[0], forked.working()), parents(remote.repository(), commit),
                                "on the new tip"),
                        () -> assertEquals(commit, tip(remote.repository(), StoreReferences.MAIN), "main moved"),
                        () -> assertEquals(commit, tip(remote.repository(), version.reference()), "the reference pushed"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-6: a pruning fetch of a concurrent save waits on the transport lock for the push of v1")
        void concurrentSaveCannotPruneTheUnpushedReference(@Remote LocalRemote remote) throws Exception {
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
                value(fixture.writer().draft(fixture.caller(saver), saveKey, List.of(new GitTreeEdit.Put(word(),
                        content().getBytes(StandardCharsets.UTF_8))), word()));
                fixture.operations().beforeNextPush(() -> {
                    save[0] = new Thread(() -> saved.set(fixture.writer().save(fixture.caller(saver), ATTESTATION, saveKey, Map.of(),
                            word())));
                    save[0].start();
                    try {
                        ThreadStates.awaitParkedOrEnded(save[0], PARK_SECONDS);
                    } catch (InterruptedException _) {
                        Thread.currentThread().interrupt();
                    }
                    parked[0] = save[0].getState();
                });

                var version = value(fixture.finalizeVersion(author, key));
                save[0].join(TimeUnit.SECONDS.toMillis(PARK_SECONDS));

                assertAll(
                        () -> assertEquals(Thread.State.WAITING, parked[0],
                                "the save waits on the transport lock while the finalize pushes"),
                        () -> assertEquals(ObjectId.fromString(version.commitId()),
                                tip(remote.repository(), version.reference()), "the reference reached the remote"),
                        () -> assertInstanceOf(SaveResult.Saved.class, saved.get(), "the save ran afterwards"),
                        () -> assertEquals(2, fixture.operations().fetches().size(),
                                "the save fetched after the finalize"));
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
    @DisplayName("Refused version references, gitlinks, repairs and numbered conflicts (GDR-STORE-6)")
    class Outcomes {

        @Test
        @DisplayName("GDR-STORE-6: v1 the remote refuses because it holds it at the version commit completes the finalize")
        void refusedReferenceAtTheVersionCommitCompletes(@Remote LocalRemote remote) {
            var key = document();
            fork(remote.repository(), key);
            var reference = StoreReferences.version(key, 1);
            var author = Author.of(pseudonym());

            try (var fixture = open(remote)) {
                fixture.operations().beforePushTo(reference, input -> setRefQuietly(remote.repository(), reference,
                        ObjectId.fromString(input.localRef())));

                var version = value(fixture.finalizeVersion(author, key));

                var commit = ObjectId.fromString(version.commitId());
                assertAll(
                        () -> assertEquals(new Version(reference, commit.name(), 1, false), version, "complete, v1"),
                        () -> assertEquals(commit, tip(remote.repository(), StoreReferences.MAIN), "main pushed"),
                        () -> assertEquals(commit, tip(remote.repository(), reference), "the reference the remote holds"),
                        () -> assertEquals(commit, tip(fixture.writer().binaries().storeClone().repository(), reference),
                                "the local version reference"),
                        () -> assertTrue(logTexts().stream().noneMatch(text -> text.contains(
                                        GitStoreLogMessages.WARN.FINALIZE_INCOMPLETE.resolveIdentifierString())),
                                "not logged as incomplete"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-6: v1 the remote holds at another commit leaves the finalize INCOMPLETE, never moved")
        void refusedReferenceAtAnotherCommitIsIncomplete(@Remote LocalRemote remote) {
            var key = document();
            var forked = fork(remote.repository(), key);
            var reference = StoreReferences.version(key, 1);
            var author = Author.of(pseudonym());

            try (var fixture = open(remote)) {
                fixture.operations().beforePushTo(reference,
                        input -> setRefQuietly(remote.repository(), reference, forked.main()));

                var result = fixture.finalizeVersion(author, key);

                assertAll(
                        () -> assertEquals(StoreResult.of(StoreOutcome.INCOMPLETE,
                                reference + ": not pushed (LEASE_REFUSED)"), result, "incomplete"),
                        () -> assertEquals(forked.main(), tip(remote.repository(), reference),
                                "the remote version reference is not moved"),
                        () -> assertEquals(List.of(forked.main(), forked.working()),
                                parents(remote.repository(), requiredTip(remote.repository(), StoreReferences.MAIN)),
                                "main moved to the version commit"),
                        () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                                GitStoreLogMessages.WARN.FINALIZE_INCOMPLETE.resolveIdentifierString()));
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
                var result = fixture.finalizeVersion(author, key);

                assertAll(
                        () -> assertEquals(StoreResult.of(StoreOutcome.MALFORMED, DocumentFinalization.GITLINK), result,
                                "malformed, a defined outcome"),
                        () -> assertEquals("entry: a gitlink path cannot be finalized", result.detail(),
                                "the specified detail"),
                        () -> assertEquals(List.of(), fixture.operations().pushes(), "nothing is pushed"),
                        () -> assertEquals(start, tip(remote.repository(), StoreReferences.MAIN), "main unchanged"),
                        () -> assertNull(tip(fixture.writer().binaries().storeClone().repository(), StoreReferences.version(key, 1)),
                                "no local version reference"),
                        () -> assertNothingLeaks(result.detail(), List.of(link, author.pseudonym())));
            }
        }

        /**
         * The first finalize of a document while {@code main} is absent keeps the tree of the working branch as it is,
         * so a gitlink anywhere in that tree, here one nested below a directory, would reach {@code main}.
         */
        @Test
        @DisplayName("GDR-STORE-6: a first finalize onto an absent main whose working branch holds a gitlink is MALFORMED")
        void gitlinkOntoAbsentMainIsMalformed(@Remote LocalRemote remote) {
            var key = document();
            var target = StoreReferences.target(key);
            var link = key.collection().name() + "/" + key.id() + "/" + word();
            var working = files(key.collection().name() + "/" + key.id() + ".json", link);
            var workingTip = commit(remote.repository(), target, working, Map.of(link, FileMode.GITLINK), word());
            var author = Author.of(pseudonym());

            try (var fixture = open(remote)) {
                var result = fixture.finalizeVersion(author, key);

                assertAll(
                        () -> assertEquals(StoreResult.of(StoreOutcome.MALFORMED, DocumentFinalization.GITLINK), result,
                                "malformed, a defined outcome"),
                        () -> assertEquals("entry: a gitlink path cannot be finalized", result.detail(),
                                "the specified detail"),
                        () -> assertEquals(List.of(), fixture.operations().pushes(), "nothing is pushed"),
                        () -> assertNull(tip(remote.repository(), StoreReferences.MAIN), "no main is pushed"),
                        () -> assertNull(tip(remote.repository(), StoreReferences.version(key, 1)),
                                "no version reference on the remote"),
                        () -> assertNull(tip(fixture.writer().binaries().storeClone().repository(),
                                StoreReferences.version(key, 1)), "no local version reference"),
                        () -> assertNull(tip(fixture.writer().binaries().storeClone().repository(), StoreReferences.MAIN),
                                "no local main"),
                        () -> assertEquals(workingTip, tip(remote.repository(), target),
                                "the working branch is unchanged"),
                        () -> assertNothingLeaks(result.detail(), List.of(link, author.pseudonym())));
            }
        }

        @Test
        @DisplayName("GDR-STORE-27: a fetched blob above 16 MiB is finalized by its id, never read into memory")
        void oversizedBlobIsFinalizedById(@Remote LocalRemote remote) {
            var key = document();
            var base = files(word());
            var start = commit(remote.repository(), StoreReferences.MAIN, base);
            var large = key.collection().name() + "/" + key.id() + ".json";
            var working = commit(remote.repository(), StoreReferences.target(key),
                    merged(base, Map.of(large, "x".repeat(ExplicitSave.BLOB_LIMIT + 1))), start);
            var author = Author.of(pseudonym());

            try (var fixture = open(remote)) {
                var result = fixture.finalizeVersion(author, key);

                assertTrue(result.isOk(), () -> "finalized: " + result.detail());
                var version = ObjectId.fromString(Objects.requireNonNull(result.value()).commitId());
                assertAll(
                        () -> assertEquals(version, tip(remote.repository(), StoreReferences.MAIN),
                                "main holds the version commit"),
                        () -> assertEquals(blobAt(remote.repository(), working, large),
                                blobAt(remote.repository(), version, large),
                                "the version references the blob of the working branch as it is"));
            }
        }

        /** The blob id a commit holds at a path. */
        private static ObjectId blobAt(Repository repository, ObjectId commit, String path) throws IOException {
            try (TreeWalk walk = TreeWalk.forPath(repository, path, parse(repository, commit).getTree())) {
                assertNotNull(walk, "the commit holds the path");
                return walk.getObjectId(0);
            }
        }

        @Test
        @DisplayName("GDR-STORE-6: a repair after INCOMPLETE reports that the working branch moved on")
        void repairReportsTheMovedBranch(@Remote LocalRemote remote) throws Exception {
            var key = document();
            var forked = fork(remote.repository(), key);
            var reference = StoreReferences.version(key, 1);
            var author = Author.of(pseudonym());

            try (var fixture = open(remote)) {
                fixture.operations().failPushTo(reference, GitOutcome.UNREACHABLE);
                var incomplete = fixture.finalizeVersion(author, key);
                var mainTip = requiredTip(remote.repository(), StoreReferences.MAIN);
                commit(remote.repository(), StoreReferences.target(key),
                        merged(tree(remote.repository(), forked.working()), files(word() + "w")), forked.working());

                var repaired = value(fixture.finalizeVersion(author, key));

                assertAll(
                        () -> assertEquals(StoreOutcome.INCOMPLETE, incomplete.outcome(), "first incomplete"),
                        () -> assertEquals(new Version(reference, mainTip.name(), 1, true), repaired,
                                "the version reference on the finalized commit; the working branch moved on since"),
                        () -> assertEquals(mainTip, tip(remote.repository(), reference), "the reference on the remote"),
                        () -> assertEquals(mainTip, tip(remote.repository(), StoreReferences.MAIN), "no merge"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-6: a numbered entry main changed since the previous version is CONFLICT; nothing pushed")
        void numberedEntryChangedOnMainConflicts(@Remote LocalRemote remote) throws Exception {
            var collection = collection(Kind.NUMBERED);
            var key = entry(collection);
            var path = collection.name() + "/" + key.id() + ".json";
            var target = StoreReferences.target(key);
            var base = files(word());
            var start = commit(remote.repository(), StoreReferences.MAIN, base);
            var finalized = commit(remote.repository(), target, merged(base, files(path)), start);
            var author = Author.of(pseudonym());

            try (var fixture = open(remote)) {
                var first = value(fixture.finalizeVersion(author, key));
                var firstCommit = ObjectId.fromString(first.commitId());
                var changedOnMain = commit(remote.repository(), StoreReferences.MAIN,
                        merged(tree(remote.repository(), firstCommit), files(path)), firstCommit);
                commit(remote.repository(), target, merged(base, files(path)), finalized);

                var result = fixture.finalizeVersion(author, key);

                assertAll(
                        () -> assertEquals(new StoreResult<>(new StoreResult.PassedOn(GitOutcome.CONFLICT), null,
                                        target + ": 1 paths changed on main since the previous version"), result,
                                "a conflict naming the number of paths only"),
                        () -> assertEquals(changedOnMain, tip(remote.repository(), StoreReferences.MAIN),
                                "main is unchanged"),
                        () -> assertNull(tip(remote.repository(), StoreReferences.version(key, 2)), "no v2"),
                        () -> assertNothingLeaks(result.detail(), List.of(path, author.pseudonym())));
            }
        }

        @Test
        @DisplayName("GDR-STORE-6: a numbered entry whose raw mode alone main changed since the previous version is CONFLICT")
        void numberedEntryModeOnlyChangedOnMainConflicts(@Remote LocalRemote remote) throws Exception {
            var collection = collection(Kind.NUMBERED);
            var key = entry(collection);
            var name = key.id() + ".json";
            var path = collection.name() + "/" + name;
            var target = StoreReferences.target(key);
            var base = files(word());
            var start = commit(remote.repository(), StoreReferences.MAIN, base);
            var finalized = commit(remote.repository(), target, merged(base, files(path)), start);
            var author = Author.of(pseudonym());

            try (var fixture = open(remote)) {
                var first = value(fixture.finalizeVersion(author, key));
                var firstCommit = ObjectId.fromString(first.commitId());
                var changedOnMain = withRawMode(remote.repository(), firstCommit, collection.name(), name, 0100666);
                commit(remote.repository(), target, merged(base, files(path)), finalized);

                var result = fixture.finalizeVersion(author, key);

                assertAll(
                        () -> assertEquals(tree(remote.repository(), firstCommit),
                                tree(remote.repository(), changedOnMain), "main holds the same blobs"),
                        () -> assertEquals(new StoreResult<>(new StoreResult.PassedOn(GitOutcome.CONFLICT), null,
                                        target + ": 1 paths changed on main since the previous version"), result,
                                "the raw mode 100666 is a change of the path, though its canonical mode is regular"),
                        () -> assertEquals(changedOnMain, tip(remote.repository(), StoreReferences.MAIN),
                                "main is unchanged"),
                        () -> assertNull(tip(remote.repository(), StoreReferences.version(key, 2)), "no v2"));
            }
        }

        /**
         * Commits onto {@code main}, with the given commit as its parent, the tree of that commit in which the one entry
         * of a directory of the root has the given raw mode, the blob kept. The directory tree is the one-entry tree of
         * {@link MalformedObjects#rawModeTree}, since JGit 8.0.0 writes canonical modes only.
         */
        private static ObjectId withRawMode(Repository repository, ObjectId parent, String directory, String name,
                int rawMode) throws IOException {
            try (ObjectInserter inserter = repository.newObjectInserter();
                 TreeWalk walk = new TreeWalk(repository)) {
                walk.addTree(parse(repository, parent).getTree());
                var root = new TreeFormatter();
                while (walk.next()) {
                    if (directory.equals(walk.getNameString())) {
                        ObjectId blob;
                        try (TreeWalk entry = TreeWalk.forPath(repository, name, walk.getObjectId(0))) {
                            blob = Objects.requireNonNull(entry, "the entry exists").getObjectId(0);
                        }
                        root.append(directory, FileMode.TREE,
                                MalformedObjects.rawModeTree(repository, name, rawMode, blob));
                    } else {
                        root.append(walk.getNameString(), walk.getFileMode(0), walk.getObjectId(0));
                    }
                }
                var commit = new CommitBuilder();
                var ident = new PersonIdent(pseudonym(), "");
                commit.setTreeId(inserter.insert(root));
                commit.setParentIds(parent);
                commit.setAuthor(ident);
                commit.setCommitter(ident);
                commit.setMessage(word());
                var id = inserter.insert(commit);
                inserter.flush();
                setRef(repository, StoreReferences.MAIN, id);
                return id;
            }
        }

        @Test
        @DisplayName("GDR-STORE-6: a numbered entry main left alone since the previous version is finalized as v2")
        void numberedEntryUnchangedOnMainFinalizes(@Remote LocalRemote remote) {
            var collection = collection(Kind.NUMBERED);
            var key = entry(collection);
            var path = collection.name() + "/" + key.id() + ".json";
            var target = StoreReferences.target(key);
            var base = files(word());
            var start = commit(remote.repository(), StoreReferences.MAIN, base);
            var finalized = commit(remote.repository(), target, merged(base, files(path)), start);
            var author = Author.of(pseudonym());

            try (var fixture = open(remote)) {
                value(fixture.finalizeVersion(author, key));
                var next = merged(base, files(path));
                commit(remote.repository(), target, next, finalized);

                var second = value(fixture.finalizeVersion(author, key));

                assertAll(
                        () -> assertEquals(2, second.number(), "v2"),
                        () -> assertEquals(next.get(path),
                                tree(remote.repository(), ObjectId.fromString(second.commitId())).get(path),
                                "the entry copied onto main"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-6: two concurrent finalizes of one state through two clones both return v1; main holds one version commit")
        void concurrentFinalizesOfOneStateShareTheVersion(@Remote LocalRemote remote) {
            var key = document();
            fork(remote.repository(), key);
            var author = Author.of(pseudonym());

            try (var one = open(remote); var two = open(remote)) {
                // the interleaving is forced, not raced: the first writer pauses right before its push of main, the
                // second finalizes in full meanwhile, then the first resumes with a lease main no longer matches
                List<StoreResult<Version>> interleaved = new ArrayList<>();
                one.operations().beforePushTo(StoreReferences.MAIN,
                        input -> interleaved.add(two.finalizeVersion(author, key)));

                var first = value(one.finalizeVersion(author, key));

                var second = value(interleaved.getFirst());
                long mainPushes = one.operations().pushes().stream()
                        .filter(push -> StoreReferences.MAIN.equals(push.remoteRef())).count();
                assertAll(
                        () -> assertEquals(1, second.number(), "the writer that pushed first finalized v1"),
                        () -> assertEquals(second, first,
                                "the paused writer retried, found its state as v1 and returns that version"),
                        () -> assertEquals(1, mainPushes, "its one push of main lost the lease; the retry pushed none"),
                        () -> assertEquals(ObjectId.fromString(second.commitId()),
                                tip(remote.repository(), second.reference()), "the reference on its commit"),
                        () -> assertEquals(ObjectId.fromString(second.commitId()),
                                tip(remote.repository(), StoreReferences.MAIN), "main holds the one version commit"),
                        () -> assertNull(tip(remote.repository(), StoreReferences.version(key, 2)), "no v2"));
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

                var result = fixture.finalizeVersion(author, key);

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
                        () -> assertNull(tip(remote.repository(), StoreReferences.version(key, 1)), "no v1"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-6: an interrupted pause ends the finalize as REJECTED, the interrupt flag set again")
        void interruptedPauseEndsTheFinalize(@Remote LocalRemote remote) {
            var key = document();
            var forked = fork(remote.repository(), key);
            var author = Author.of(pseudonym());
            var pause = RecordingLeasePause.interruptedAt(1);

            try (var fixture = open(remote, TestKeys.ed25519().source(), configuration(), pause)) {
                fixture.operations().failPushTo(StoreReferences.MAIN, refusals(ATTEMPTS));

                StoreResult<Version> result;
                boolean flagged;
                try {
                    result = fixture.finalizeVersion(author, key);
                } finally {
                    flagged = Thread.interrupted();
                }

                var finalized = result;
                var interrupted = flagged;
                assertAll(
                        () -> assertEquals(new StoreResult<>(new StoreResult.PassedOn(GitOutcome.REJECTED), null,
                                        StoreReferences.MAIN + ": lease refused, retry interrupted"), finalized,
                                "the retry ends"),
                        () -> assertTrue(interrupted, "the interrupt flag is set again"),
                        () -> assertEquals(List.of(1), pause.calls(), "the one interrupted pause"),
                        () -> assertEquals(1, fixture.operations().pushes().size(), "no further attempt"),
                        () -> assertEquals(forked.main(), tip(remote.repository(), StoreReferences.MAIN),
                                "main unchanged"),
                        () -> assertNull(tip(remote.repository(), StoreReferences.version(key, 1)), "no v1"));
            }
        }

        /**
         * The writer is closed by another thread while the finalize sleeps in its pause; the close does not wait for the
         * finalize, and the finalize reads the closed flag when the pause ends and starts no further attempt on the
         * released clone.
         */
        @Test
        @DisplayName("GDR-STORE-6: a close while the pause sleeps ends the finalize as REJECTED, no further attempt")
        void closeDuringPauseEndsTheFinalize(@Remote LocalRemote remote) {
            var key = document();
            var forked = fork(remote.repository(), key);
            var author = Author.of(pseudonym());
            var pause = RecordingLeasePause.recording();

            try (var fixture = open(remote, TestKeys.ed25519().source(), configuration(), pause)) {
                fixture.operations().failPushTo(StoreReferences.MAIN, refusals(ATTEMPTS));
                var closed = new AtomicBoolean();
                pause.runDuring(() -> {
                    // the close runs on another thread, as an application closes its writer; the finalize holds the
                    // shared maintenance lock, so a close from its own thread would be refused as a callback
                    var closing = Thread.ofPlatform().name("closing").start(fixture.writer()::close);
                    try {
                        closing.join();
                        closed.set(true);
                    } catch (InterruptedException _) {
                        Thread.currentThread().interrupt();
                    }
                });

                var result = fixture.finalizeVersion(author, key);

                assertAll(
                        () -> assertTrue(closed.get(), "the close ended while the finalize paused"),
                        () -> assertEquals(new StoreResult<>(new StoreResult.PassedOn(GitOutcome.REJECTED), null,
                                        StoreReferences.MAIN + ": lease refused, writer closed during the retry pause"),
                                result, "the finalize ends after the pause"),
                        () -> assertEquals(List.of(1), pause.calls(), "the one pause"),
                        () -> assertEquals(1, fixture.operations().pushes().size(), "no further attempt"),
                        () -> assertEquals(forked.main(), tip(remote.repository(), StoreReferences.MAIN),
                                "main unchanged"),
                        () -> assertNull(tip(remote.repository(), StoreReferences.version(key, 1)), "no v1"));
            }
        }
    }

    @Nested
    @DisplayName("Finalize pinned to the saved commit (GDR-STORE-6)")
    class Pinned {

        /** The detail of a pinned finalize whose branch moved. */
        private static String moved(DocumentKey key) {
            return StoreReferences.target(key) + ": no longer points to the saved commit";
        }

        /** Moves the working branch of the document one commit on from its tip. */
        private static ObjectId moveBranch(Repository repository, DocumentKey key, ObjectId tip) throws IOException {
            var later = merged(tree(repository, tip), files(key.collection().name() + "/" + key.id() + "/" + word()));
            return commit(repository, StoreReferences.target(key), later, tip);
        }

        @Test
        @DisplayName("GDR-STORE-6: a finalize pinned to the tip succeeds; the pinned commit is its source parent")
        void pinnedTipIsFinalized(@Remote LocalRemote remote) {
            var key = document();
            var forked = fork(remote.repository(), key);
            var author = Author.of(pseudonym());

            try (var fixture = open(remote)) {
                var version = value(fixture.finalizeVersion(author, key, forked.working()));

                var commit = ObjectId.fromString(version.commitId());
                assertAll(
                        () -> assertEquals(StoreReferences.version(key, 1), version.reference(), "v1"),
                        () -> assertEquals(List.of(forked.main(), forked.working()),
                                parents(remote.repository(), commit), "the pinned commit is the second parent"),
                        () -> assertEquals(forked.merged(), tree(remote.repository(), commit), "the merged tree"),
                        () -> assertEquals(commit, tip(remote.repository(), version.reference()), "the reference pushed"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-6: a pinned finalize after a further save moved the branch is CONFLICT; nothing written")
        void movedBranchIsRefused(@Remote LocalRemote remote) throws Exception {
            var key = document();
            var forked = fork(remote.repository(), key);
            var author = Author.of(pseudonym());
            moveBranch(remote.repository(), key, forked.working());

            try (var fixture = open(remote)) {
                var result = fixture.finalizeVersion(author, key, forked.working());

                assertAll(
                        () -> assertEquals(new StoreResult<>(new StoreResult.PassedOn(GitOutcome.CONFLICT), null,
                                moved(key)), result, "refused, naming the branch"),
                        () -> assertEquals(List.of(), fixture.operations().pushes(), "nothing is pushed"),
                        () -> assertEquals(forked.main(), tip(remote.repository(), StoreReferences.MAIN),
                                "main is unchanged"),
                        () -> assertNull(tip(remote.repository(), StoreReferences.version(key, 1)), "no v1"),
                        () -> assertNull(tip(fixture.writer().binaries().storeClone().repository(),
                                StoreReferences.version(key, 1)), "no local version reference"),
                        () -> assertNothingLeaks(result.detail(), List.of(author.pseudonym())));
            }
        }

        @Test
        @DisplayName("GDR-STORE-6: the finalize without a pin still finalizes the moved tip of the branch")
        void unpinnedFinalizesTheMovedTip(@Remote LocalRemote remote) throws Exception {
            var key = document();
            var forked = fork(remote.repository(), key);
            var author = Author.of(pseudonym());
            var movedTip = moveBranch(remote.repository(), key, forked.working());

            try (var fixture = open(remote)) {
                var version = value(fixture.finalizeVersion(author, key));

                assertEquals(List.of(forked.main(), movedTip),
                        parents(remote.repository(), ObjectId.fromString(version.commitId())), "the moved tip");
            }
        }

        @Test
        @DisplayName("GDR-STORE-6: a retry after a lost lease that finds the branch moved is refused, not finalized")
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

                var result = fixture.finalizeVersion(author, key, forked.working());

                assertAll(
                        () -> assertEquals(new StoreResult<>(new StoreResult.PassedOn(GitOutcome.CONFLICT), null,
                                moved(key)), result, "the second attempt is refused"),
                        () -> assertEquals(2, fixture.operations().fetches().size(), "a second attempt"),
                        () -> assertEquals(1, fixture.operations().pushes().size(),
                                "only the push that lost its lease"),
                        () -> assertEquals(movedMain[0], tip(remote.repository(), StoreReferences.MAIN),
                                "main as the other writer left it"),
                        () -> assertNull(tip(remote.repository(), StoreReferences.version(key, 1)), "no v1"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-6: a finalize pinned to a later save completes and names v1; a retry finalizes the save")
        void referenceOnlyRecoveryAfterTheBranchMoved(@Remote LocalRemote remote) throws Exception {
            var key = document();
            var forked = fork(remote.repository(), key);
            var firstReference = StoreReferences.version(key, 1);
            var secondReference = StoreReferences.version(key, 2);
            var author = Author.of(pseudonym());

            try (var fixture = open(remote)) {
                fixture.operations().failPushTo(firstReference, GitOutcome.UNREACHABLE);
                var incomplete = fixture.finalizeVersion(author, key, forked.working());
                var versionA = requiredTip(remote.repository(), StoreReferences.MAIN);
                var savedB = moveBranch(remote.repository(), key, forked.working());

                var completed = fixture.finalizeVersion(author, key, savedB);

                var mainAfterCompletion = tip(remote.repository(), StoreReferences.MAIN);
                var secondReferenceAfterCompletion = tip(remote.repository(), secondReference);
                var localSecondReferenceAfterCompletion = tip(fixture.writer().binaries().storeClone().repository(),
                        secondReference);
                long mainPushesAfterCompletion = fixture.operations().pushes().stream()
                        .filter(push -> StoreReferences.MAIN.equals(push.remoteRef())).count();

                var versionB = value(fixture.finalizeVersion(author, key, savedB));

                var versionBCommit = ObjectId.fromString(versionB.commitId());
                assertAll(
                        () -> assertEquals(StoreOutcome.INCOMPLETE, incomplete.outcome(), "A incomplete"),
                        () -> assertEquals(StoreResult.ok(new Version(firstReference, versionA.name(), 1, true)),
                                completed, "OK naming A's version commit and v1, not the pin; the branch moved on since"),
                        () -> assertEquals(versionA, tip(remote.repository(), firstReference), "v1 on A's version commit"),
                        () -> assertEquals(versionA, mainAfterCompletion, "main unchanged: no version commit for B"),
                        () -> assertEquals(1, mainPushesAfterCompletion, "only A's finalize pushed main"),
                        () -> assertNull(secondReferenceAfterCompletion, "no v2 on the remote after the completion"),
                        () -> assertNull(localSecondReferenceAfterCompletion, "no local v2 after the completion"),
                        () -> assertEquals(secondReference, versionB.reference(), "the retry finalizes v2"),
                        () -> assertEquals(2, versionB.number(), "version 2"),
                        () -> assertFalse(versionB.newerSaveExists(), "the retry finalizes the saved commit"),
                        () -> assertEquals(List.of(versionA, savedB), parents(remote.repository(), versionBCommit),
                                "B's version commit merges the pinned save onto A's version commit"),
                        () -> assertEquals(versionBCommit, tip(remote.repository(), StoreReferences.MAIN),
                                "main on B's version commit"),
                        () -> assertEquals(versionBCommit, tip(remote.repository(), secondReference), "v2 on the remote"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-6: a finalize pinned to the commit the earlier finalize merged completes v1, unmoved")
        void referenceOnlyRecoveryPinnedToTheMergedCommit(@Remote LocalRemote remote) throws Exception {
            var key = document();
            var forked = fork(remote.repository(), key);
            var reference = StoreReferences.version(key, 1);
            var author = Author.of(pseudonym());

            try (var fixture = open(remote)) {
                fixture.operations().failPushTo(reference, GitOutcome.UNREACHABLE);
                var incomplete = fixture.finalizeVersion(author, key, forked.working());
                var versionA = requiredTip(remote.repository(), StoreReferences.MAIN);

                var completed = fixture.finalizeVersion(author, key, forked.working());

                assertAll(
                        () -> assertEquals(StoreOutcome.INCOMPLETE, incomplete.outcome(), "A incomplete"),
                        () -> assertEquals(StoreResult.ok(new Version(reference, versionA.name(), 1, false)), completed,
                                "OK naming A's version commit; the branch did not move on"),
                        () -> assertEquals(versionA, tip(remote.repository(), reference), "v1 on A's version commit"),
                        () -> assertEquals(versionA, tip(remote.repository(), StoreReferences.MAIN), "no new merge"),
                        () -> assertNull(tip(remote.repository(), StoreReferences.version(key, 2)), "no v2"));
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
                var caller = fixture.caller(author);
                assertAll(
                        () -> assertEquals(expected, writer.finalizeVersion(caller, ATTESTATION, key, abbreviated),
                                "abbreviated"),
                        () -> assertEquals(expected, writer.finalizeVersion(caller, ATTESTATION, key, upperCase),
                                "upper case"),
                        () -> assertEquals(expected, writer.finalizeVersion(caller, ATTESTATION, key, word()), "no hex"),
                        () -> assertEquals(List.of(), fixture.operations().fetches(), "nothing fetched"),
                        () -> assertEquals(List.of(), fixture.operations().pushes(), "nothing pushed"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-6: a pinned numbered finalize takes the entry's paths of the pinned commit")
        void numberedPinnedFinalize(@Remote LocalRemote remote) {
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
                var version = value(fixture.finalizeVersion(author, key, pinned));

                var commit = ObjectId.fromString(version.commitId());
                assertAll(
                        () -> assertEquals(List.of(mainTip), parents(remote.repository(), commit),
                                "main is the only parent"),
                        () -> assertEquals(merged(base, entryFiles), tree(remote.repository(), commit),
                                "the entry's paths of the pinned commit, no counter file"));
            }
        }
    }

    @Nested
    @DisplayName("Version record (GDR-STORE-6)")
    class Records {

        @Test
        @DisplayName("GDR-STORE-6: a version names its reference, a full commit id and a number from 1")
        void versionRecordChecksItsComponents() {
            var key = document();
            var commit = ObjectId.zeroId().name().replace('0', 'a');
            var reference = StoreReferences.version(key, 1);
            var notACommit = word();

            assertAll(
                    () -> assertThrows(IllegalArgumentException.class, () -> new Version(StoreReferences.MAIN, commit,
                            1, false), "not a version reference"),
                    () -> assertThrows(IllegalArgumentException.class, () -> new Version(reference, notACommit, 1, false),
                            "not a commit id"),
                    () -> assertThrows(IllegalArgumentException.class, () -> new Version(reference, commit, 0, false),
                            "number 0"),
                    () -> assertNotEquals(StoreReferences.version(key, 1), StoreReferences.version(key, 2),
                            "one reference per version"));
        }
    }

    @Nested
    @DisplayName("Malformed fetched objects (GDR-STORE-6)")
    class MalformedFetched {

        /**
         * A fetched working branch whose tree holds a directory that ends inside its one entry, with no {@code main}: the
         * hold of the attempt cannot read the tree and holds the branch before the commit, so the finalize is
         * {@code REFUSED} naming that commit, and nothing escapes raw. The fetch of JGit 8.0.0 refuses such a tree
         * itself, so the tip is written into the clone, as the branch and as its fetched tip, and the fetch of the
         * attempt changes nothing.
         */
        @ParameterizedTest(name = "{0}")
        @EnumSource(TreeCut.class)
        @DisplayName("GDR-STORE-6: a fetched working branch with a truncated tree is held and refuses the finalize")
        void truncatedTreeOfTheSourceHoldsTheSource(TreeCut shape, @Remote LocalRemote remote) throws Exception {
            var key = document();
            var target = StoreReferences.target(key);
            var start = commit(remote.repository(), target, files(key.collection().name() + "/" + key.id() + ".json"));
            var directory = word();
            var name = word();
            var author = Author.of(pseudonym());

            try (var fixture = open(remote)) {
                Repository clone = fixture.writer().repository();
                var broken = FixtureRefs.truncatedDirectoryCommit(clone, target, directory, name, shape, start);
                FixtureRefs.writeFetchedTip(clone, target, broken);
                fixture.operations().unchangedFetches(1);

                var result = fixture.finalizeVersion(author, key);

                assertAll(
                        () -> assertEquals(StoreOutcome.REFUSED, result.outcome(), "refused"),
                        () -> assertEquals(target + ": held before " + broken.name(), result.detail(),
                                "naming the commit the branch is held before"),
                        () -> assertEquals(List.of(), fixture.operations().pushes(), "nothing was pushed"),
                        () -> assertNull(tip(remote.repository(), StoreReferences.MAIN), "no main"),
                        () -> assertNothingLeaks(result.detail(), List.of(directory, name)));
            }
        }

        /**
         * A working branch in the writer's clone that names a commit whose tree line is no object id: the hold of
         * the attempt parses the commit, which JGit 8.0.0 {@code RevCommit.parseCanonical} reads with an unchecked
         * {@code InvalidObjectIdException}, and {@code RepositoryReader} converts it. The finalize ends as the
         * passed-on {@code FAILED} naming the class of the converted exception, and nothing escapes raw. A fetch never
         * brings such a commit in, so the reference is written into the clone directly, as the branch and as its
         * fetched tip, and the fetch of the attempt changes nothing.
         */
        @Test
        @DisplayName("GDR-STORE-6: a working branch on an unparseable commit ends the finalize as FAILED")
        void unparseableSourceCommitIsPassedOn(@Remote LocalRemote remote) throws Exception {
            var key = document();
            var target = StoreReferences.target(key);
            commit(remote.repository(), target, files(key.collection().name() + "/" + key.id() + ".json"));
            var author = Author.of(pseudonym());

            try (var fixture = open(remote)) {
                Repository clone = fixture.writer().repository();
                var unparseable = MalformedObjects.invalidTreeIdCommit(clone);
                MalformedObjects.writeLooseRef(clone, target, unparseable);
                FixtureRefs.writeFetchedTip(clone, target, unparseable);
                fixture.operations().unchangedFetches(1);

                var result = fixture.finalizeVersion(author, key);

                assertAll(
                        () -> assertEquals(new StoreResult.PassedOn(GitOutcome.FAILED), result.outcome(), "failed"),
                        () -> assertEquals(target + ": hold: " + CorruptObjectException.class.getSimpleName(),
                                result.detail(),
                                "naming the converted class"),
                        () -> assertEquals(List.of(), fixture.operations().pushes(), "nothing was pushed"),
                        () -> assertNull(tip(remote.repository(), StoreReferences.MAIN), "no main"));
            }
        }
    }
}
