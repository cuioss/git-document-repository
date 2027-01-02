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

import static java.nio.charset.StandardCharsets.US_ASCII;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.Period;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.RemotePolicy;
import de.cuioss.git.document.store.AnchorVerification.Finding;
import de.cuioss.git.document.store.AnchorVerification.Kind;
import de.cuioss.git.document.store.AnchorVerification.ProvenTime;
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
import de.cuioss.tools.logging.LogRecord;
import org.easymock.EasyMock;
import org.eclipse.jgit.errors.LargeObjectException;
import org.eclipse.jgit.internal.storage.dfs.DfsRepositoryDescription;
import org.eclipse.jgit.internal.storage.dfs.InMemoryRepository;
import org.eclipse.jgit.lib.CommitBuilder;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectIdRef;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.ObjectReader;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.RefDatabase;
import org.eclipse.jgit.lib.RefUpdate;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.lib.SymbolicRef;
import org.eclipse.jgit.lib.TagBuilder;
import org.eclipse.jgit.lib.TreeFormatter;
import org.eclipse.jgit.notes.NoteMap;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The anchor verification {@link AnchorVerification#verifyAnchors} against a {@code git-testing} local remote
 * (GDR-STORE-17, GDR-STORE-18). The anchoring is written by the engine through {@link StoreWriter#anchor()} with the
 * provider {@code signed} over a generated anchor key, and verified with {@link SignedAnchorProvider#verifier} against
 * the anchor allowed signers: a clean chain; a missing checkpoint number and a gap; an unreachable, a deleted and a
 * retargeted listed reference; a subject without a proof; and, with notes written directly onto the notes reference,
 * an imprint mismatch, an invalid signature, a key the allowed signers do not list, a sequence gap, a wrong predecessor
 * hash, a decreasing time and a note that is no base64; a commit JGit cannot parse in the notes chain is the passed-on
 * {@code FAILED}, never an exception. Each proof is read just before the provider verifies it. The checkpoint and notes commits the engine writes verify under
 * {@link SignatureVerification} with no unverified commit (GDR-STORE-14).
 * <p>
 * Keys, names, ids and contents are generated; the reference layout, the namespace and the outcomes are the specified
 * vocabulary and kept as literals.
 */
@EnableGeneratorController
@EnableTestLogger(rootLevel = TestLogLevel.TRACE)
@DisplayName("Anchor verification (GDR-STORE-17, GDR-STORE-18)")
class AnchorVerificationTest {

    /** The checkpoint interval of every test. */
    private static final Duration INTERVAL = Duration.ofHours(1);

    /** The principal of every allowed-signers line. */
    private static final String PRINCIPAL = "anchor@example.invalid";

    @TempDir
    Path temp;

    private final TestKeys.Source commitKeys = TestKeys.ed25519().source();
    private final TestKeys.Source anchorKeys = TestKeys.ed25519().source();
    private final MovableClock clock = new MovableClock(
            Instant.ofEpochSecond(Generators.integers(1_000_000_000, 2_000_000_000).next()));

    private static String word() {
        return Generators.strings("abcdefghijklmnopqrstuvwxyz", 12, 20).next();
    }

    private static <V> V value(StoreResult<V> result) {
        assertTrue(result.isOk(), () -> "accepted: " + result.outcome() + " " + result.detail());
        return Objects.requireNonNull(result.value(), "a success carries its value");
    }

    /** A clock that stands still until a test moves it. */
    private static final class MovableClock extends Clock {

        private volatile Instant now;

        MovableClock(Instant start) {
            now = start;
        }

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    private static StoreConfiguration configuration() {
        Map<String, Object> tree = new LinkedHashMap<>();
        tree.put("save", Map.of("max-attempts", 3));
        tree.put("drafts", Map.of("expiry", Period.ofDays(Generators.integers(1, 90).next()).toString()));
        tree.put("fetch", Map.of("interval", Duration.ofMinutes(Generators.integers(1, 60).next()).toString()));
        tree.put("signing", Map.of("key", word()));
        tree.put("anchor", Map.of("provider", SignedAnchorProvider.PROVIDER_ID, "checkpoint-interval", INTERVAL.toString(),
                "retry-interval", Duration.ofHours(12).toString()));
        return value(StoreConfiguration.from(tree, RemotePolicy.localOnly()));
    }

    private AllowedSigners signers(TestKeys.Ed25519 key, String options) throws IOException {
        Path file = Files.writeString(temp.resolve(word()), PRINCIPAL + " " + options + key.publicKeyLine() + "\n",
                US_ASCII);
        return value(AllowedSigners.read(file));
    }

    /** The anchor allowed signers: the anchor key, for the namespace of the anchoring only. */
    private AllowedSigners anchorSigners() throws IOException {
        return signers(anchorKeys.key(), "namespaces=\"" + SignedAnchorProvider.NAMESPACE + "\" ");
    }

    private SignedAnchorProvider signing() {
        var accepted = assertInstanceOf(SshSignatures.AcceptedKey.class,
                SshSignatures.parsePublicKeyLine(anchorKeys.key().publicKeyLine()), "the public key line parses");
        return new SignedAnchorProvider(new SignedAnchorProvider.AnchorKey(anchorKeys, word(), accepted), null,
                Duration.ofMinutes(5), clock);
    }

    private StoreWriter open(LocalRemote remote) {
        return open(remote, new ScriptedRepositoryOperations());
    }

    private StoreWriter open(LocalRemote remote, ScriptedRepositoryOperations operations) {
        var storeRepository = new StoreRepository(word(), remote.uri().toString(), word(), null);
        var user = new TechnicalUser(word(), null, new UsernamePasswordCredentialsProvider(word(), word()));
        return value(StoreWriter.open(storeRepository, temp.resolve(word() + ".git"), user, configuration(), List.of(),
                new StoreProviders(commitKeys, new TestPersonDirectory(), signing()), operations, clock));
    }

    private AnchorVerification.Report verify(LocalRemote remote) throws IOException {
        return value(AnchorVerification.verifyAnchors(remote.repository(),
                SignedAnchorProvider.verifier(anchorSigners())));
    }

    /** Writes a commit holding one generated file at a time onto a reference, forcing the reference. */
    private static ObjectId commit(Repository repository, String ref, Instant time, ObjectId... parents)
            throws IOException {
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            var tree = new TreeFormatter();
            tree.append(word(), FileMode.REGULAR_FILE,
                    inserter.insert(Constants.OBJ_BLOB, word().getBytes(StandardCharsets.UTF_8)));
            var commit = new CommitBuilder();
            var ident = new PersonIdent(word(), "", time, ZoneOffset.UTC);
            commit.setTreeId(inserter.insert(tree));
            commit.setParentIds(parents);
            commit.setAuthor(ident);
            commit.setCommitter(ident);
            commit.setMessage(word());
            var id = inserter.insert(commit);
            inserter.flush();
            setRef(repository, ref, id);
            return id;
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

    private static void delete(Repository repository, String ref) throws IOException {
        RefUpdate update = repository.updateRef(ref);
        update.setForceUpdate(true);
        assertEquals(RefUpdate.Result.FORCED, update.delete(), "the fixture reference is deleted");
    }

    private static ObjectId tip(Repository repository, String ref) throws IOException {
        Ref found = repository.exactRef(ref);
        assertNotNull(found, () -> "the reference exists: " + ref);
        return found.getObjectId();
    }

    private static String versionReference() {
        var collection = value(DocumentCollection.of("c" + word(), DocumentCollection.Kind.PER_DOCUMENT));
        return StoreReferences.version(value(DocumentKey.of(collection, Ulid.next())), 1);
    }

    /** Anchors {@code count} checkpoints, moving {@code main} and the clock between them. */
    private void checkpoints(StoreWriter writer, Repository remote, int count) throws IOException {
        for (int n = 1; n <= count; n++) {
            value(writer.anchor());
            commit(remote, StoreReferences.MAIN, clock.instant(), tip(remote, StoreReferences.MAIN));
            clock.advance(INTERVAL);
        }
    }

    /** The finding of a stored proof about a commit that is no subject. */
    private static Finding withoutSubject(ObjectId commit) {
        return new Finding(Kind.PROOF_WITHOUT_SUBJECT, commit.name(), null, null);
    }

    /** The exit code of {@link VerifyAnchors} on the remote, with the anchor allowed signers of this test. */
    private int exitCode(LocalRemote remote) throws IOException {
        Path file = Files.writeString(temp.resolve(word()), PRINCIPAL + " namespaces=\"" + SignedAnchorProvider.NAMESPACE
                + "\" " + anchorKeys.key().publicKeyLine() + "\n", US_ASCII);
        try (var sink = new PrintStream(OutputStream.nullOutputStream(), true, StandardCharsets.UTF_8)) {
            return VerifyAnchors.run(new String[]{remote.repository().getDirectory().getAbsolutePath(), file.toString()},
                    sink, sink);
        }
    }

    /** Writes a commit of the form of a checkpoint, unsigned, without moving a reference. */
    private static ObjectId checkpointCommit(Repository repository, int number, ObjectId parent, byte[] listed,
            Instant time) throws IOException {
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            var tree = new TreeFormatter();
            tree.append(Checkpoints.REFS_FILE, FileMode.REGULAR_FILE, inserter.insert(Constants.OBJ_BLOB, listed));
            var commit = new CommitBuilder();
            var ident = new PersonIdent(word(), "", time, ZoneOffset.UTC);
            commit.setTreeId(inserter.insert(tree));
            commit.setParentId(parent);
            commit.setAuthor(ident);
            commit.setCommitter(ident);
            commit.setMessage(Checkpoints.MESSAGE + number);
            var id = inserter.insert(commit);
            inserter.flush();
            return id;
        }
    }

    /** Removes the note of a subject in a new notes commit on top of the notes reference. */
    private static void removeNote(Repository repository, String notesRef, ObjectId subject) throws IOException {
        writeNote(repository, notesRef, subject, null);
    }

    /** Adds a notes commit that sets the note of a subject to a content, or removes it for {@code null}. */
    private static void writeNote(Repository repository, String notesRef, ObjectId subject, byte @Nullable [] content)
            throws IOException {
        ObjectId tip = tip(repository, notesRef);
        try (ObjectInserter inserter = repository.newObjectInserter();
             ObjectReader reader = repository.newObjectReader(); RevWalk walk = new RevWalk(reader)) {
            NoteMap map = NoteMap.read(reader, walk.parseCommit(tip));
            map.set(subject, content == null ? null : inserter.insert(Constants.OBJ_BLOB, content));
            var commit = new CommitBuilder();
            var ident = new PersonIdent(word(), "");
            commit.setTreeId(map.writeTree(inserter));
            commit.setParentId(tip);
            commit.setAuthor(ident);
            commit.setCommitter(ident);
            commit.setMessage(word());
            var id = inserter.insert(commit);
            inserter.flush();
            setRef(repository, notesRef, id);
        }
    }

    /** The WARN records of the test log that carry the identifier of a record. */
    private static List<String> warnings(LogRecord warning) {
        return List.copyOf(TestLoggerFactory.getTestHandler().getRecords()).stream()
                .map(logRecord -> String.valueOf(logRecord.getMessage()))
                .filter(message -> message.contains(warning.resolveIdentifierString())).toList();
    }

    /** A provider of the id {@code signed} whose verification throws, and whose id may throw. */
    private static AnchorProvider failing(AnchorProvider delegate, Error verifyError, boolean idFails) {
        return new AnchorProvider() {

            @Override
            public String id() {
                if (idFails) {
                    throw new AssertionError(word());
                }
                return delegate.id();
            }

            @Override
            public StoreResult<byte[]> obtain(String repository, ObjectId subject, Instant commitTime,
                    byte[] previous) {
                return delegate.obtain(repository, subject, commitTime, previous);
            }

            @Override
            public StoreResult<Instant> verify(ObjectId subject, byte[] proof, byte[] previous) {
                throw verifyError;
            }
        };
    }

    @Nested
    @DisplayName("A failing provider (GDR-STORE-17)")
    class FailingProvider {

        @Test
        @DisplayName("GDR-STORE-17: an Error of the provider's verify propagates unchanged")
        void errorOfVerifyPropagates(@Remote LocalRemote remote) throws Exception {
            var repository = remote.repository();
            commit(repository, StoreReferences.MAIN, Instant.ofEpochSecond(100_000));
            try (var writer = open(remote)) {
                checkpoints(writer, repository, 2);
            }
            var error = new AssertionError(word());
            var provider = failing(SignedAnchorProvider.verifier(anchorSigners()), error, false);

            var thrown = assertThrows(AssertionError.class,
                    () -> AnchorVerification.verifyAnchors(repository, provider), "the error is not caught");

            assertSame(error, thrown, "the same error");
        }

        @Test
        @DisplayName("GDR-STORE-17: an Error of the provider's id propagates, as does a VirtualMachineError of verify")
        void errorOfIdPropagates(@Remote LocalRemote remote) throws Exception {
            var repository = remote.repository();
            commit(repository, StoreReferences.MAIN, Instant.ofEpochSecond(100_000));
            try (var writer = open(remote)) {
                checkpoints(writer, repository, 1);
            }
            var verifier = SignedAnchorProvider.verifier(anchorSigners());
            var unnamed = failing(verifier, new AssertionError(word()), true);
            var exhausted = failing(verifier, new StackOverflowError(), false);

            assertAll(
                    () -> assertThrows(AssertionError.class,
                            () -> AnchorVerification.verifyAnchors(repository, unnamed), "the id's error propagates"),
                    () -> assertThrows(StackOverflowError.class,
                            () -> AnchorVerification.verifyAnchors(repository, exhausted),
                            "a VirtualMachineError propagates"));
        }

        @Test
        @DisplayName("GDR-STORE-17: an UncheckedIOException of the provider's id propagates unchanged, never FAILED")
        void uncheckedIoOfIdPropagates(@Remote LocalRemote remote) throws Exception {
            var repository = remote.repository();
            commit(repository, StoreReferences.MAIN, Instant.ofEpochSecond(100_000));
            var failure = new UncheckedIOException(new IOException(word()));
            var verifier = SignedAnchorProvider.verifier(anchorSigners());
            var provider = new AnchorProvider() {

                @Override
                public String id() {
                    throw failure;
                }

                @Override
                public StoreResult<byte[]> obtain(String repositoryName, ObjectId subject, Instant commitTime,
                        byte[] previous) {
                    return verifier.obtain(repositoryName, subject, commitTime, previous);
                }

                @Override
                public StoreResult<Instant> verify(ObjectId subject, byte[] proof, byte[] previous) {
                    return verifier.verify(subject, proof, previous);
                }
            };

            var thrown = assertThrows(UncheckedIOException.class,
                    () -> AnchorVerification.verifyAnchors(repository, provider),
                    "the id's exception is not turned into FAILED");

            assertSame(failure, thrown, "the same exception");
        }
    }

    @Nested
    @DisplayName("Proofs without a subject (GDR-STORE-17)")
    class WithoutSubject {

        @Test
        @DisplayName("GDR-STORE-17: a deleted newest checkpoint tag shows by the proof it left, and VerifyAnchors exits 1")
        void deletedNewestCheckpoint(@Remote LocalRemote remote) throws Exception {
            var repository = remote.repository();
            commit(repository, StoreReferences.MAIN, Instant.ofEpochSecond(100_000));
            try (var writer = open(remote)) {
                checkpoints(writer, repository, 2);
            }
            var newest = tip(repository, StoreReferences.checkpoint(2));
            delete(repository, StoreReferences.checkpoint(2));

            var report = verify(remote);

            assertAll(
                    () -> assertEquals(List.of(withoutSubject(newest)), report.findings(),
                            "the proof of the deleted checkpoint is about no subject"),
                    () -> assertFalse(report.clean(), "not clean"),
                    () -> assertEquals(1, report.checkpoints(), "one checkpoint is left"),
                    () -> assertEquals(VerifyAnchors.FINDINGS, exitCode(remote), "exit 1"));
        }

        @Test
        @DisplayName("GDR-STORE-17: a deleted version made after the last checkpoint shows by the proof it left")
        void deletedVersionAfterCheckpoint(@Remote LocalRemote remote) throws Exception {
            var repository = remote.repository();
            commit(repository, StoreReferences.MAIN, Instant.ofEpochSecond(100_000));
            String reference = versionReference();
            ObjectId version;
            try (var writer = open(remote)) {
                value(writer.anchor());
                version = FixtureRefs.versionCommit(repository, reference, Instant.ofEpochSecond(200_000));
                assertEquals(List.of(version.name()), value(writer.anchor()).anchored(), "the version is anchored");
            }
            delete(repository, reference);

            var report = verify(remote);

            assertAll(
                    () -> assertEquals(List.of(withoutSubject(version)), report.findings(),
                            "the proof of the deleted version is about no subject"),
                    () -> assertEquals(VerifyAnchors.FINDINGS, exitCode(remote), "exit 1"));
        }

        @Test
        @DisplayName("GDR-STORE-17: a version tag moved to another commit leaves the proof of the version without a subject")
        void movedVersionTag(@Remote LocalRemote remote) throws Exception {
            var repository = remote.repository();
            commit(repository, StoreReferences.MAIN, Instant.ofEpochSecond(100_000));
            String reference = versionReference();
            ObjectId version;
            try (var writer = open(remote)) {
                value(writer.anchor());
                version = FixtureRefs.versionCommit(repository, reference, Instant.ofEpochSecond(200_000));
                value(writer.anchor());
            }
            var elsewhere = tip(repository, StoreReferences.MAIN);
            setRef(repository, reference, elsewhere);

            var report = verify(remote);

            assertAll(
                    () -> assertEquals(Set.of(new Finding(Kind.NOT_A_VERSION, elsewhere.name(), reference, null),
                                    withoutSubject(version)), Set.copyOf(report.findings()),
                            "the moved tag is no version, and the proof of the version is about no subject"),
                    () -> assertEquals(VerifyAnchors.FINDINGS, exitCode(remote), "exit 1"));
        }

        @Test
        @DisplayName("GDR-STORE-17: a repository set back to an earlier checkpoint shows by the proofs of the later ones")
        void repositorySetBack(@Remote LocalRemote remote) throws Exception {
            var repository = remote.repository();
            var start = commit(repository, StoreReferences.MAIN, Instant.ofEpochSecond(100_000));
            try (var writer = open(remote)) {
                checkpoints(writer, repository, 3);
            }
            var second = tip(repository, StoreReferences.checkpoint(2));
            var third = tip(repository, StoreReferences.checkpoint(3));
            delete(repository, StoreReferences.checkpoint(3));
            delete(repository, StoreReferences.checkpoint(2));
            setRef(repository, StoreReferences.MAIN, start);

            var report = verify(remote);

            assertAll(
                    () -> assertEquals(Set.of(withoutSubject(second), withoutSubject(third)),
                            Set.copyOf(report.findings()), "the proofs of the two removed checkpoints"),
                    () -> assertEquals(2, report.findings().size(), "one finding for each, nothing else"),
                    () -> assertEquals(1, report.checkpoints(), "the repository holds the first checkpoint only"),
                    () -> assertEquals(VerifyAnchors.FINDINGS, exitCode(remote), "exit 1"));
        }

        /** Replaces the newest of two checkpoints by an unsigned commit with the right parent and the right list. */
        private Replaced replaceNewest(StoreWriter writer, Repository repository) throws IOException {
            checkpoints(writer, repository, 2);
            String tag = StoreReferences.checkpoint(2);
            ObjectId original = tip(repository, tag);
            ObjectId replacement = checkpointCommit(repository, 2, tip(repository, StoreReferences.checkpoint(1)),
                    Checkpoints.refsFile(repository), clock.instant());
            setRef(repository, tag, replacement);
            return new Replaced(tag, original, replacement);
        }

        private record Replaced(String tag, ObjectId original, ObjectId replacement) {
        }

        @Test
        @DisplayName("GDR-STORE-16, GDR-STORE-17: a replaced newest checkpoint is not clean after the due check that anchors it")
        void replacedNewestCheckpoint(@Remote LocalRemote remote) throws Exception {
            var repository = remote.repository();
            commit(repository, StoreReferences.MAIN, Instant.ofEpochSecond(100_000));
            Replaced replaced;
            StoreWriter.Anchoring anchoring;
            try (var writer = open(remote)) {
                replaced = replaceNewest(writer, repository);

                anchoring = value(writer.anchor());
            }

            var report = verify(remote);

            assertAll(
                    () -> assertEquals(List.of(replaced.replacement().name()), anchoring.anchored(),
                            "the due check anchors the replacement, which proves no more than that it exists"),
                    () -> assertEquals(List.of(withoutSubject(replaced.original())), report.findings(),
                            "the proof of the replaced checkpoint stays behind"),
                    () -> assertFalse(report.clean(), "not clean"),
                    () -> assertEquals(VerifyAnchors.FINDINGS, exitCode(remote), "exit 1"));
        }

        @Test
        @DisplayName("GDR-STORE-16, GDR-STORE-17: a replaced newest checkpoint shows before the due check, to the signature verification and in the log of the fetch")
        void replacedNewestCheckpointBeforeTheDueCheck(@Remote LocalRemote remote) throws Exception {
            var repository = remote.repository();
            commit(repository, StoreReferences.MAIN, Instant.ofEpochSecond(100_000));
            String notes = StoreReferences.anchorNotes(SignedAnchorProvider.PROVIDER_ID);
            var commitSigners = signers(commitKeys.key(), "");
            try (var writer = open(remote)) {
                var replaced = replaceNewest(writer, repository);

                var before = verify(remote).findings();
                var unsigned = value(SignatureVerification.verify(repository, replaced.tag(), commitSigners));
                value(writer.fetch());

                assertAll(
                        () -> assertEquals(Set.of(new Finding(Kind.NO_PROOF, replaced.replacement().name(), null, null),
                                        withoutSubject(replaced.original())), Set.copyOf(before),
                                "the replacement has no proof yet, and the proof of the original no subject"),
                        () -> assertEquals(List.of(new SignatureVerification.UnverifiedCommit(
                                        replaced.replacement().name(), SignatureVerification.Reason.UNSIGNED)), unsigned,
                                "the signature verification of the newest checkpoint tag finds who did not make it"),
                        () -> assertEquals(List.of(),
                                value(SignatureVerification.verify(repository, notes, commitSigners)),
                                "and that of the notes reference finds every notes commit signed by the store"),
                        () -> assertEquals(1, warnings(GitStoreLogMessages.WARN.ANCHORING_REFERENCE_SET_BACK).stream()
                                        .filter(message -> message.endsWith(replaced.tag())).count(),
                                "the fetch that moved the checkpoint tag is logged once"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-26: a fetch that moved a checkpoint tag and then ended as a failure logs the move")
        void replacedCheckpointOfAFailedFetch(@Remote LocalRemote remote) throws Exception {
            var repository = remote.repository();
            commit(repository, StoreReferences.MAIN, Instant.ofEpochSecond(100_000));
            var operations = new ScriptedRepositoryOperations();
            try (var writer = open(remote, operations)) {
                var replaced = replaceNewest(writer, repository);
                operations.failFetchesAfterTheyRan(1);

                var fetched = writer.fetch();

                assertAll(
                        () -> assertEquals(1, warnings(GitStoreLogMessages.WARN.ANCHORING_REFERENCE_SET_BACK).stream()
                                        .filter(message -> message.endsWith(replaced.tag())).count(),
                                "the move of the checkpoint tag is logged once"),
                        () -> assertEquals(replaced.replacement(), tip(writer.repository(), replaced.tag()),
                                "which the failed fetch had written"),
                        () -> assertTrue(fetched.isOk(), () -> "the fetch branch by branch succeeds: " + fetched.detail()));
            }
        }
    }

    @Nested
    @DisplayName("The time a proof states (GDR-STORE-15, GDR-STORE-17)")
    class ProvenTimes {

        @Test
        @DisplayName("GDR-STORE-15: the report holds the time of every proof, in chain order")
        void timeOfEachSubject(@Remote LocalRemote remote) throws Exception {
            var repository = remote.repository();
            Instant start = clock.instant();
            commit(repository, StoreReferences.MAIN, Instant.ofEpochSecond(100_000));
            var version = FixtureRefs.versionCommit(repository, versionReference(), Instant.ofEpochSecond(200_000));
            try (var writer = open(remote)) {
                checkpoints(writer, repository, 2);
            }
            var first = tip(repository, StoreReferences.checkpoint(1));
            var second = tip(repository, StoreReferences.checkpoint(2));

            var report = verify(remote);

            assertAll(
                    () -> assertEquals(List.of(new ProvenTime(version.name(), start),
                                    new ProvenTime(first.name(), start), new ProvenTime(second.name(), start.plus(INTERVAL))),
                            report.times(), "the statement time of each proof: the version, then the two checkpoints"),
                    () -> assertEquals(List.of(), report.findings(), "a time is no finding"));
        }

        @Test
        @DisplayName("GDR-STORE-17: a commit proven again after its note was removed is a finding with both times")
        void provenAgain(@Remote LocalRemote remote) throws Exception {
            var repository = remote.repository();
            String notesRef = StoreReferences.anchorNotes(SignedAnchorProvider.PROVIDER_ID);
            commit(repository, StoreReferences.MAIN, Instant.ofEpochSecond(100_000));
            var version = FixtureRefs.versionCommit(repository, versionReference(), Instant.ofEpochSecond(200_000));
            Instant earlier = clock.instant();
            Duration gap = Duration.ofDays(200);
            StoreWriter.Anchoring again;
            try (var writer = open(remote)) {
                value(writer.anchor());
                removeNote(repository, notesRef, version);
                clock.advance(gap);

                again = value(writer.anchor());
            }

            var report = verify(remote);

            var finding = new Finding(Kind.PROVEN_AGAIN, version.name(), null, null,
                    List.of(earlier, earlier.plus(gap)));
            assertAll(
                    () -> assertEquals(List.of(version.name()), again.anchored(),
                            "the due check proves the version again, with the time of that day"),
                    () -> assertEquals(List.of(finding), report.findings(), "the second proof, with both times"),
                    () -> assertEquals(3, report.times().size(), "the checkpoint and both proofs of the version"),
                    () -> assertEquals("PROVEN_AGAIN " + version.name() + " " + earlier + " " + earlier.plus(gap),
                            VerifyAnchors.line(finding), "the line prints the earliest and the latest time"),
                    () -> assertEquals(VerifyAnchors.FINDINGS, exitCode(remote), "exit 1"),
                    () -> assertEquals(List.of(), warnings(GitStoreLogMessages.WARN.ANCHORING_REFERENCE_SET_BACK),
                            "a notes commit on top of the notes sets nothing back"));
        }
    }

    @Nested
    @DisplayName("A further proof the provider rejects (GDR-STORE-17)")
    class RejectedAgain {

        @Test
        @DisplayName("GDR-STORE-17: a second note of a commit that is no proof is rejected and is no second proof")
        void rejectedSecondProof(@Remote LocalRemote remote) throws Exception {
            var repository = remote.repository();
            String notesRef = StoreReferences.anchorNotes(SignedAnchorProvider.PROVIDER_ID);
            commit(repository, StoreReferences.MAIN, Instant.ofEpochSecond(100_000));
            var version = FixtureRefs.versionCommit(repository, versionReference(), Instant.ofEpochSecond(200_000));
            try (var writer = open(remote)) {
                value(writer.anchor());
            }
            writeNote(repository, notesRef, version, "%%%".getBytes(StandardCharsets.US_ASCII));

            var report = verify(remote);

            assertAll(
                    () -> assertEquals(List.of(new Finding(Kind.PROOF_REJECTED, version.name(), null,
                                    StoreOutcome.SIGNATURE_INVALID)), report.findings(),
                            "the note that is no base64 is rejected, and one verified proof is no repetition"),
                    () -> assertEquals(2, report.times().size(), "the checkpoint and the one verified proof"),
                    () -> assertEquals(VerifyAnchors.FINDINGS, exitCode(remote), "exit 1"));
        }
    }

    @Nested
    @DisplayName("A fetch that removes or sets back a reference of the anchoring (GDR-STORE-16, GDR-STORE-17)")
    class Fetched {

        private final String notesRef = StoreReferences.anchorNotes(SignedAnchorProvider.PROVIDER_ID);

        @Test
        @DisplayName("GDR-STORE-17: a fetch that removes the notes reference of the provider is logged as WARN")
        void removedNotes(@Remote LocalRemote remote) throws Exception {
            var repository = remote.repository();
            commit(repository, StoreReferences.MAIN, Instant.ofEpochSecond(100_000));
            try (var writer = open(remote)) {
                value(writer.anchor());
                delete(repository, notesRef);

                value(writer.fetch());
            }

            assertEquals(1, warnings(GitStoreLogMessages.WARN.ANCHORING_REFERENCE_SET_BACK).stream()
                    .filter(message -> message.endsWith(notesRef)).count(), "one record naming the notes reference");
        }

        @Test
        @DisplayName("GDR-STORE-16, GDR-STORE-17: a fetch that sets the notes back and removes a checkpoint tag logs each")
        void notesSetBackAndCheckpointRemoved(@Remote LocalRemote remote) throws Exception {
            var repository = remote.repository();
            commit(repository, StoreReferences.MAIN, Instant.ofEpochSecond(100_000));
            String tag = StoreReferences.checkpoint(2);
            try (var writer = open(remote)) {
                checkpoints(writer, repository, 2);
                try (RevWalk walk = new RevWalk(repository)) {
                    setRef(repository, notesRef, walk.parseCommit(tip(repository, notesRef)).getParent(0));
                }
                delete(repository, tag);

                value(writer.fetch());
            }

            var records = warnings(GitStoreLogMessages.WARN.ANCHORING_REFERENCE_SET_BACK);
            assertAll(
                    () -> assertEquals(1, records.stream().filter(message -> message.endsWith(notesRef)).count(),
                            "the notes that were set back to an earlier commit"),
                    () -> assertEquals(1, records.stream().filter(message -> message.endsWith(tag)).count(),
                            "the removed checkpoint tag"),
                    () -> assertEquals(2, records.size(), "nothing else"));
        }

        @Test
        @DisplayName("GDR-STORE-17: notes that reach the earlier tip through a second parent only do not continue it")
        void earlierNotesBehindASecondParent(@Remote LocalRemote remote) throws Exception {
            var repository = remote.repository();
            commit(repository, StoreReferences.MAIN, Instant.ofEpochSecond(100_000));
            try (var writer = open(remote)) {
                checkpoints(writer, repository, 2);
                ObjectId earlier = tip(repository, notesRef);
                ObjectId before;
                try (RevWalk walk = new RevWalk(repository)) {
                    before = walk.parseCommit(earlier).getParent(0).copy();
                }
                commit(repository, notesRef, clock.instant(), before, earlier);

                value(writer.fetch());
            }

            assertEquals(1, warnings(GitStoreLogMessages.WARN.ANCHORING_REFERENCE_SET_BACK).stream()
                            .filter(message -> message.endsWith(notesRef)).count(),
                    "the verification reads the first parents, which no longer hold the earlier tip");
        }

        @Test
        @DisplayName("GDR-STORE-17, GDR-NFR-3: a removed notes reference of a name a remote writer chose is logged without that name")
        void removedNotesOfAnotherName(@Remote LocalRemote remote) throws Exception {
            var repository = remote.repository();
            ObjectId main = commit(repository, StoreReferences.MAIN, Instant.ofEpochSecond(100_000));
            String chosen = word() + "@" + word() + ".test";
            String foreign = StoreReferences.ANCHOR_NOTES + chosen;
            try (var writer = open(remote)) {
                setRef(repository, foreign, main);
                value(writer.fetch());
                delete(repository, foreign);

                value(writer.fetch());
            }

            var records = warnings(GitStoreLogMessages.WARN.ANCHORING_REFERENCE_SET_BACK);
            assertAll(
                    () -> assertEquals(1, records.size(), () -> "one record: " + records),
                    () -> assertTrue(records.getFirst().endsWith(FetchedAnchoring.OTHER_NOTES),
                            () -> "the record says that a notes reference of another form went: " + records),
                    () -> assertFalse(List.copyOf(TestLoggerFactory.getTestHandler().getRecords()).stream()
                                    .anyMatch(logRecord -> String.valueOf(logRecord.getMessage()).contains(chosen)),
                            "no log line carries the chosen name"));
        }

        @ParameterizedTest
        @ValueSource(strings = {"a/b", "Signed", "a.b", "a@b", "a_b", "a b"})
        @DisplayName("GDR-NFR-3: a notes reference outside the form of a provider id is logged without its name")
        void named(String chosen) {
            assertEquals(FetchedAnchoring.OTHER_NOTES, FetchedAnchoring.named(StoreReferences.ANCHOR_NOTES + chosen),
                    "the name is replaced");
        }

        @Test
        @DisplayName("GDR-STORE-17: a checkpoint tag and the notes of a provider id of any length are logged by name")
        void namedAsItIs() {
            String longId = "a-1".repeat(40);
            assertAll(
                    () -> assertEquals(notesRef, FetchedAnchoring.named(notesRef), "the notes of the provider signed"),
                    () -> assertEquals(StoreReferences.anchorNotes(longId),
                            FetchedAnchoring.named(StoreReferences.anchorNotes(longId)), "an id of 120 characters"),
                    () -> assertEquals(StoreReferences.checkpoint(7), FetchedAnchoring.named(StoreReferences.checkpoint(7)),
                            "a checkpoint tag"),
                    () -> assertEquals(FetchedAnchoring.OTHER_NOTES, FetchedAnchoring.named(StoreReferences.ANCHOR_NOTES),
                            "a reference without a last part"));
        }

        @Test
        @DisplayName("GDR-STORE-17: a fetch that brings new notes and a new checkpoint tag of another clone logs nothing")
        void forwardMovesAreNotLogged(@Remote LocalRemote remote) throws Exception {
            var repository = remote.repository();
            commit(repository, StoreReferences.MAIN, Instant.ofEpochSecond(100_000));
            try (var writer = open(remote); var other = open(remote)) {
                checkpoints(writer, repository, 1);
                value(other.fetch());
                checkpoints(writer, repository, 2);

                var moved = value(other.fetch());

                assertAll(
                        () -> assertTrue(moved.contains(notesRef), () -> "the notes moved forward: " + moved),
                        () -> assertTrue(moved.contains(StoreReferences.checkpoint(3)),
                                () -> "a new checkpoint tag arrived: " + moved),
                        () -> assertEquals(List.of(), warnings(GitStoreLogMessages.WARN.ANCHORING_REFERENCE_SET_BACK),
                                "no record for a reference that only moves forward"));
            }
        }
    }

    @Nested
    @DisplayName("The guards of the verification (GDR-STORE-17)")
    class Guards {

        @Test
        @DisplayName("GDR-STORE-17: a repository with a shallow boundary is INCOMPLETE, and VerifyAnchors exits 2")
        void shallowRepository(@Remote LocalRemote remote) throws Exception {
            var repository = remote.repository();
            commit(repository, StoreReferences.MAIN, Instant.ofEpochSecond(100_000));
            try (var writer = open(remote)) {
                checkpoints(writer, repository, 1);
            }
            repository.getObjectDatabase().setShallowCommits(Set.of(tip(repository, StoreReferences.MAIN)));

            var result = AnchorVerification.verifyAnchors(repository, SignedAnchorProvider.verifier(anchorSigners()));

            assertAll(
                    () -> assertEquals(StoreResult.of(StoreOutcome.INCOMPLETE, AnchorVerification.SHALLOW), result,
                            "never a report"),
                    () -> assertEquals(VerifyAnchors.FAILED, exitCode(remote), "exit 2"));
        }

        @Test
        @DisplayName("GDR-STORE-17: a deleted Git tag a checkpoint lists is reported")
        void deletedListedTag(@Remote LocalRemote remote) throws Exception {
            var repository = remote.repository();
            var main = commit(repository, StoreReferences.MAIN, Instant.ofEpochSecond(100_000));
            String tag = "refs/tags/" + word();
            setRef(repository, tag, main);
            try (var writer = open(remote)) {
                checkpoints(writer, repository, 1);
            }
            var checkpoint = tip(repository, StoreReferences.checkpoint(1)).name();
            delete(repository, tag);

            var report = verify(remote);

            assertEquals(List.of(new Finding(Kind.GIT_TAG_RETARGETED, checkpoint, tag, null)), report.findings(),
                    "the listed tag is gone");
        }

        @Test
        @DisplayName("GDR-STORE-17: a listed notes reference is clean while it moves forward and reported once rewritten")
        void listedNotesReference(@Remote LocalRemote remote) throws Exception {
            var repository = remote.repository();
            commit(repository, StoreReferences.MAIN, Instant.ofEpochSecond(100_000));
            String notes = "refs/notes/" + word();
            var listed = commit(repository, notes, Instant.ofEpochSecond(110_000));
            try (var writer = open(remote)) {
                checkpoints(writer, repository, 1);
            }
            var checkpoint = tip(repository, StoreReferences.checkpoint(1)).name();
            commit(repository, notes, Instant.ofEpochSecond(120_000), listed);
            var forward = verify(remote).findings();
            commit(repository, notes, Instant.ofEpochSecond(130_000));

            var rewritten = verify(remote).findings();

            assertAll(
                    () -> assertEquals(List.of(), forward, "the notes moved forward and still reach the listed commit"),
                    () -> assertEquals(List.of(new Finding(Kind.REFERENCE_UNREACHABLE, checkpoint, notes, null)),
                            rewritten, "the rewritten notes no longer reach it"));
        }
    }

    @Nested
    @DisplayName("The reason of a refused proof (GDR-STORE-15)")
    class Refused {

        @Test
        @DisplayName("GDR-STORE-15: the result and the log name why the provider signed refused")
        void reasonOfARefusedProof(@Remote LocalRemote remote) throws Exception {
            var repository = remote.repository();
            commit(repository, StoreReferences.MAIN, Instant.ofEpochSecond(100_000));
            String reason = "REFUSED: " + SignedAnchorProvider.CLOCK_BEHIND_PREVIOUS;
            try (var writer = open(remote)) {
                value(writer.anchor());
                var version = FixtureRefs.versionCommit(repository, versionReference(), Instant.ofEpochSecond(200_000));
                clock.advance(Duration.ofDays(-1));

                var refused = value(writer.anchor());

                assertAll(
                        () -> assertEquals(List.of(), refused.anchored(), "nothing is anchored"),
                        () -> assertEquals(version.name(), refused.pending().getFirst(),
                                "the version stays pending, the oldest subject first"),
                        () -> assertEquals(reason, refused.reason(), "with the reason of the provider"),
                        () -> assertEquals(1, warnings(GitStoreLogMessages.WARN.ANCHORING_PENDING).stream()
                                .filter(message -> message.endsWith(reason)).count(), "and the log names it once"));
            }
        }
    }

    @Nested
    @DisplayName("Checkpoints, subjects and listed references (GDR-STORE-17)")
    class Anchoring {

        @Test
        @DisplayName("GDR-STORE-17, GDR-STORE-18: a chain the engine wrote with the provider signed verifies clean")
        void cleanChain(@Remote LocalRemote remote) throws Exception {
            var repository = remote.repository();
            commit(repository, StoreReferences.MAIN, Instant.ofEpochSecond(100_000));
            FixtureRefs.versionCommit(repository, versionReference(), Instant.ofEpochSecond(200_000));

            try (var writer = open(remote)) {
                checkpoints(writer, repository, 2);
            }
            var report = verify(remote);

            assertAll(
                    () -> assertEquals(List.of(), report.findings(), "no finding"),
                    () -> assertTrue(report.clean(), "clean"),
                    () -> assertEquals(2, report.checkpoints(), "two checkpoints"),
                    () -> assertEquals(3, report.subjects(), "two checkpoints and a version commit"),
                    () -> assertEquals(3, report.proofs(), "three proofs in chain order"),
                    () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.INFO,
                            GitStoreLogMessages.INFO.ANCHORS_VERIFIED.resolveIdentifierString()));
        }

        @Test
        @DisplayName("GDR-STORE-17: a missing checkpoint number and a gap of numbers are listed")
        void missingCheckpointNumbers(@Remote LocalRemote remote) throws Exception {
            var repository = remote.repository();
            commit(repository, StoreReferences.MAIN, Instant.ofEpochSecond(100_000));
            try (var writer = open(remote)) {
                checkpoints(writer, repository, 6);
            }
            List<Finding> left = new ArrayList<>();
            for (int number : List.of(2, 4, 5)) {
                left.add(withoutSubject(tip(repository, StoreReferences.checkpoint(number))));
                delete(repository, StoreReferences.checkpoint(number));
            }

            var report = verify(remote);

            assertAll(
                    () -> assertEquals(List.of(new Finding(Kind.CHECKPOINT_MISSING, "refs/tags/checkpoints/2", null, null),
                                    new Finding(Kind.CHECKPOINT_MISSING, "refs/tags/checkpoints/4..5", null, null)),
                            report.findings().subList(0, 2), "the missing number and the gap"),
                    () -> assertEquals(Set.copyOf(left), Set.copyOf(report.findings().subList(2, 5)),
                            "and the proofs of the three deleted checkpoints"),
                    () -> assertEquals(5, report.findings().size(), "nothing else"));
        }

        @Test
        @DisplayName("GDR-STORE-17: a listed branch rewritten or deleted and a listed tag retargeted are listed")
        void unreachableAndRetargetedReferences(@Remote LocalRemote remote) throws Exception {
            var repository = remote.repository();
            var main = commit(repository, StoreReferences.MAIN, Instant.ofEpochSecond(100_000));
            String branch = "refs/heads/" + word();
            String tag = "refs/tags/" + word();
            commit(repository, branch, Instant.ofEpochSecond(110_000), main);
            setRef(repository, tag, main);
            try (var writer = open(remote)) {
                checkpoints(writer, repository, 1);
            }
            var checkpoint = tip(repository, StoreReferences.checkpoint(1)).name();
            commit(repository, StoreReferences.MAIN, Instant.ofEpochSecond(120_000));
            delete(repository, branch);
            setRef(repository, tag, commit(repository, "refs/heads/" + word(), Instant.ofEpochSecond(130_000)));

            var report = verify(remote);

            assertEquals(Set.of(new Finding(Kind.REFERENCE_UNREACHABLE, checkpoint, StoreReferences.MAIN, null),
                            new Finding(Kind.REFERENCE_UNREACHABLE, checkpoint, branch, null),
                            new Finding(Kind.GIT_TAG_RETARGETED, checkpoint, tag, null)), Set.copyOf(report.findings()),
                    "the rewritten main, the deleted branch and the retargeted tag");
        }

        @Test
        @DisplayName("GDR-STORE-17: a branch that moved forward still reaches the listed id")
        void forwardMoveReachesListedId(@Remote LocalRemote remote) throws Exception {
            var repository = remote.repository();
            commit(repository, StoreReferences.MAIN, Instant.ofEpochSecond(100_000));
            try (var writer = open(remote)) {
                checkpoints(writer, repository, 1);
            }

            assertEquals(List.of(), verify(remote).findings(), "moving forward keeps the listed id reachable");
        }

        @Test
        @DisplayName("GDR-STORE-17: a version commit without a note is listed as without a proof")
        void subjectWithoutProof(@Remote LocalRemote remote) throws Exception {
            var repository = remote.repository();
            commit(repository, StoreReferences.MAIN, Instant.ofEpochSecond(100_000));
            try (var writer = open(remote)) {
                checkpoints(writer, repository, 1);
            }
            var version = FixtureRefs.versionCommit(repository, versionReference(), Instant.ofEpochSecond(200_000));

            var report = verify(remote);

            assertAll(
                    () -> assertEquals(List.of(new Finding(Kind.NO_PROOF, version.name(), null, null)),
                            report.findings(), "the version commit has no proof"),
                    () -> assertEquals(2, report.subjects(), "the checkpoint and the version commit"));
        }

        @Test
        @DisplayName("GDR-STORE-17: an annotated version reference on a commit is peeled and verifies clean")
        void annotatedVersionReferenceVerifies(@Remote LocalRemote remote) throws Exception {
            var repository = remote.repository();
            commit(repository, StoreReferences.MAIN, Instant.ofEpochSecond(100_000));
            String reference = versionReference();
            var version = FixtureRefs.versionCommit(repository, reference, Instant.ofEpochSecond(200_000));
            try (ObjectInserter inserter = repository.newObjectInserter()) {
                var annotated = new TagBuilder();
                annotated.setObjectId(version, Constants.OBJ_COMMIT);
                annotated.setTag(word());
                annotated.setTagger(new PersonIdent(word(), "", Instant.ofEpochSecond(200_000), ZoneOffset.UTC));
                annotated.setMessage(word());
                var tagObject = inserter.insert(annotated);
                inserter.flush();
                setRef(repository, reference, tagObject);
            }
            try (var writer = open(remote)) {
                checkpoints(writer, repository, 1);
            }

            var report = verify(remote);

            assertAll(
                    () -> assertEquals(List.of(), report.findings(), "no finding"),
                    () -> assertEquals(2, report.subjects(), "the checkpoint and the peeled version commit"));
        }

        @Test
        @DisplayName("GDR-STORE-17: a version reference on a blob is no subject and is reported as no version")
        void versionReferenceOnBlobIsReported(@Remote LocalRemote remote) throws Exception {
            var repository = remote.repository();
            commit(repository, StoreReferences.MAIN, Instant.ofEpochSecond(100_000));
            try (var writer = open(remote)) {
                checkpoints(writer, repository, 1);
            }
            var before = AnchorVerification.verifyAnchors(repository, SignedAnchorProvider.verifier(anchorSigners()));
            String reference = versionReference();
            String target;
            try (ObjectInserter inserter = repository.newObjectInserter()) {
                var blob = inserter.insert(Constants.OBJ_BLOB, word().getBytes(StandardCharsets.UTF_8));
                inserter.flush();
                setRef(repository, reference, blob);
                target = blob.name();
            }

            var result = AnchorVerification.verifyAnchors(repository, SignedAnchorProvider.verifier(anchorSigners()));

            String blobId = target;
            var report = value(result);
            assertAll(
                    () -> assertEquals(value(before).subjects(), report.subjects(), "the blob is no subject"),
                    () -> assertEquals(List.of(new Finding(Kind.NOT_A_VERSION, blobId, reference, null)),
                            report.findings(), "the tag is reported as no version"));
        }

        @Test
        @DisplayName("GDR-STORE-17: a checkpoint tag on a missing object fails the verification, never a clean report")
        void checkpointTagOnMissingObjectFails(@Remote LocalRemote remote) throws Exception {
            var repository = remote.repository();
            commit(repository, StoreReferences.MAIN, Instant.ofEpochSecond(100_000));
            try (var writer = open(remote)) {
                checkpoints(writer, repository, 1);
            }
            // JGit refuses a reference update onto a missing object, so the loose reference is written as a file
            Path loose = repository.getDirectory().toPath().resolve(StoreReferences.checkpoint(2));
            Files.writeString(loose, Generators.strings("0123456789abcdef", 40, 40).next() + "\n", US_ASCII);

            var result = AnchorVerification.verifyAnchors(repository, SignedAnchorProvider.verifier(anchorSigners()));

            assertAll(
                    () -> assertEquals(new StoreResult.PassedOn(GitOutcome.FAILED), result.outcome(), "a failure"),
                    () -> assertEquals("anchors: MissingObjectException", result.detail(),
                            "the target is missing"));
        }

        /**
         * {@code Ref.getObjectId} may answer {@code null}, the value of a symbolic reference to a reference that does
         * not exist. The reference databases of JGit 8.0.0 leave such a reference out of a listing, so this one of a
         * double answers it.
         */
        @Test
        @DisplayName("GDR-STORE-16: a checkpoint tag that names no object is unreadable, and the verification goes on")
        void checkpointTagWithoutAnObject() throws Exception {
            var tag = StoreReferences.checkpoint(1);
            Ref dangling = new SymbolicRef(tag,
                    new ObjectIdRef.Unpeeled(Ref.Storage.NEW, Constants.R_HEADS + word(), null));
            RefDatabase references = EasyMock.createNiceMock(RefDatabase.class);
            EasyMock.expect(references.getRefsByPrefix(EasyMock.anyString())).andAnswer(
                    () -> tag.startsWith(EasyMock.<String>getCurrentArgument(0)) ? List.of(dangling) : List.of())
                    .anyTimes();
            EasyMock.replay(references);
            try (var repository = new InMemoryRepository(new DfsRepositoryDescription(word())) {

                     @Override
                     public RefDatabase getRefDatabase() {
                         return references;
                     }
                 }) {
                var report = value(AnchorVerification.verifyAnchors(repository,
                        SignedAnchorProvider.verifier(anchorSigners())));

                assertEquals(List.of(new Finding(Kind.CHECKPOINT_UNREADABLE, tag, tag, null)), report.findings(),
                        "the tag is the finding");
            }
        }

        @Test
        @DisplayName("GDR-STORE-14: the checkpoint and notes commits of the engine verify under SignatureVerification")
        void engineCommitsVerifyAsSigned(@Remote LocalRemote remote) throws Exception {
            var repository = remote.repository();
            commit(repository, StoreReferences.MAIN, Instant.ofEpochSecond(100_000));
            try (var writer = open(remote)) {
                checkpoints(writer, repository, 2);
            }
            var commitSigners = signers(commitKeys.key(), "");

            var checkpoints = value(SignatureVerification.verify(repository, StoreReferences.checkpoint(2),
                    commitSigners));
            var notes = value(SignatureVerification.verify(repository,
                    StoreReferences.anchorNotes(SignedAnchorProvider.PROVIDER_ID), commitSigners));

            assertAll(
                    () -> assertEquals(List.of(), checkpoints, "every checkpoint commit is signed and valid"),
                    () -> assertEquals(List.of(), notes, "every notes commit is signed and valid"));
        }
    }

    @Nested
    @DisplayName("The chain of the checkpoints (GDR-STORE-16, GDR-STORE-17)")
    class CheckpointChain {

        /**
         * Writes a commit shaped as a checkpoint, a message and one file in its tree, and points a checkpoint tag at it.
         */
        private ObjectId crafted(Repository repository, int number, String message, String file, byte[] content,
                ObjectId... parents) throws IOException {
            try (ObjectInserter inserter = repository.newObjectInserter()) {
                var tree = new TreeFormatter();
                tree.append(file, FileMode.REGULAR_FILE, inserter.insert(Constants.OBJ_BLOB, content));
                var commit = new CommitBuilder();
                var ident = new PersonIdent(word(), "", clock.instant(), ZoneOffset.UTC);
                commit.setTreeId(inserter.insert(tree));
                commit.setParentIds(parents);
                commit.setAuthor(ident);
                commit.setCommitter(ident);
                commit.setMessage(message);
                var id = inserter.insert(commit);
                inserter.flush();
                setRef(repository, StoreReferences.checkpoint(number), id);
                return id;
            }
        }

        /** Anchors three checkpoints the engine writes and returns their commits, oldest first. */
        private List<ObjectId> threeCheckpoints(LocalRemote remote) throws IOException {
            var repository = remote.repository();
            commit(repository, StoreReferences.MAIN, Instant.ofEpochSecond(100_000));
            try (var writer = open(remote)) {
                checkpoints(writer, repository, 3);
            }
            assertEquals(List.of(), verify(remote).findings(), "the chain the engine wrote verifies clean");
            return List.of(tip(repository, StoreReferences.checkpoint(1)), tip(repository,
                    StoreReferences.checkpoint(2)), tip(repository, StoreReferences.checkpoint(3)));
        }

        private static Finding chain(ObjectId commit, int number, Kind kind) {
            return new Finding(kind, commit.name(), StoreReferences.checkpoint(number), null);
        }

        @Test
        @DisplayName("GDR-STORE-16: a checkpoint tag moved onto another commit breaks the chain at it and after it")
        void movedTag(@Remote LocalRemote remote) throws Exception {
            var repository = remote.repository();
            var engine = threeCheckpoints(remote);
            var elsewhere = commit(repository, "refs/heads/" + word(), clock.instant());
            setRef(repository, StoreReferences.checkpoint(2), elsewhere);

            var findings = verify(remote).findings();

            assertAll(
                    () -> assertTrue(findings.contains(chain(elsewhere, 2, Kind.CHECKPOINT_CHAIN_BROKEN)),
                            () -> "the moved tag does not follow checkpoint 1: " + findings),
                    () -> assertTrue(findings.contains(chain(elsewhere, 2, Kind.CHECKPOINT_UNREADABLE)),
                            () -> "nor has it the shape of a checkpoint: " + findings),
                    () -> assertTrue(findings.contains(chain(engine.get(2), 3, Kind.CHECKPOINT_CHAIN_BROKEN)),
                            () -> "checkpoint 3 no longer follows checkpoint 2: " + findings),
                    () -> assertTrue(findings.contains(new Finding(Kind.NO_PROOF, elsewhere.name(), null, null)),
                            () -> "the new target carries no proof: " + findings));
        }

        @Test
        @DisplayName("GDR-STORE-16: a checkpoint tag on the commit of a lower checkpoint is a duplicate subject")
        void duplicateSubject(@Remote LocalRemote remote) throws Exception {
            var repository = remote.repository();
            var engine = threeCheckpoints(remote);
            setRef(repository, StoreReferences.checkpoint(3), engine.get(1));

            var findings = verify(remote).findings();

            assertEquals(List.of(chain(engine.get(1), 3, Kind.CHECKPOINT_DUPLICATE), withoutSubject(engine.get(2))),
                    findings, "the duplicate, and the proof of the commit the tag left");
        }

        @Test
        @DisplayName("GDR-STORE-16: a history rewritten between two checkpoints breaks the chain, though every shape holds")
        void rewrittenBetweenCheckpoints(@Remote LocalRemote remote) throws Exception {
            var repository = remote.repository();
            var engine = threeCheckpoints(remote);
            byte[] refs = Checkpoints.content(repository, repository.parseCommit(engine.get(1)));
            var detour = commit(repository, "refs/heads/" + word(), clock.instant());
            var rewritten = crafted(repository, 2, Checkpoints.MESSAGE + 2, Checkpoints.REFS_FILE, refs, detour);

            var findings = verify(remote).findings();

            assertAll(
                    () -> assertTrue(findings.contains(chain(rewritten, 2, Kind.CHECKPOINT_CHAIN_BROKEN)),
                            () -> "checkpoint 2 does not follow checkpoint 1: " + findings),
                    () -> assertTrue(findings.contains(chain(engine.get(2), 3, Kind.CHECKPOINT_CHAIN_BROKEN)),
                            () -> "checkpoint 3 does not follow the rewritten checkpoint 2: " + findings),
                    () -> assertFalse(findings.stream().anyMatch(finding -> finding.kind()
                            == Kind.CHECKPOINT_UNREADABLE), () -> "every checkpoint has its shape: " + findings));
        }

        /**
         * A checkpoint whose tree ends inside its one entry {@code refs}: JGit 8.0.0
         * {@code CanonicalTreeParser.parseEntry} reads past its end ({@code ArrayIndexOutOfBoundsException}), which the
         * verification converts into a {@code CorruptObjectException} and reports as an unreadable checkpoint, by its
         * tag and by its file, instead of throwing.
         */
        @ParameterizedTest(name = "{0}")
        @EnumSource(TreeCut.class)
        @DisplayName("GDR-STORE-16: a checkpoint tree that ends inside its entry is unreadable, no exception")
        void truncatedCheckpointTree(TreeCut shape, @Remote LocalRemote remote) throws Exception {
            var repository = remote.repository();
            var engine = threeCheckpoints(remote);
            var truncated = FixtureRefs.truncatedTreeCommit(repository, StoreReferences.checkpoint(4),
                    Checkpoints.REFS_FILE, Checkpoints.MESSAGE + 4, shape, engine.get(2));

            var findings = verify(remote).findings();

            assertAll(
                    () -> assertTrue(findings.contains(chain(truncated, 4, Kind.CHECKPOINT_UNREADABLE)),
                            () -> "the checkpoint by its tag: " + findings),
                    () -> assertTrue(findings.contains(new Finding(Kind.CHECKPOINT_UNREADABLE, truncated.name(),
                            Checkpoints.REFS_FILE, null)), () -> "the checkpoint by its file: " + findings),
                    () -> assertFalse(findings.contains(chain(truncated, 4, Kind.CHECKPOINT_CHAIN_BROKEN)),
                            () -> "it follows checkpoint 3: " + findings));
        }

        @Test
        @DisplayName("GDR-STORE-16: a checkpoint tag on a blob, a tree without the refs file and a malformed line are unreadable")
        void unreadableCheckpoints(@Remote LocalRemote remote) throws Exception {
            var repository = remote.repository();
            var engine = threeCheckpoints(remote);
            ObjectId blob;
            try (ObjectInserter inserter = repository.newObjectInserter()) {
                blob = inserter.insert(Constants.OBJ_BLOB, word().getBytes(StandardCharsets.UTF_8));
                inserter.flush();
            }
            setRef(repository, StoreReferences.checkpoint(4), blob);
            var noRefsFile = crafted(repository, 5, Checkpoints.MESSAGE + 5, word(),
                    word().getBytes(StandardCharsets.UTF_8));
            var malformed = crafted(repository, 6, Checkpoints.MESSAGE + 6, Checkpoints.REFS_FILE,
                    (word() + " " + StoreReferences.MAIN + "\n").getBytes(StandardCharsets.UTF_8), noRefsFile);

            var findings = verify(remote).findings();

            assertAll(
                    () -> assertTrue(findings.contains(new Finding(Kind.CHECKPOINT_UNREADABLE,
                                    StoreReferences.checkpoint(4), StoreReferences.checkpoint(4), null)),
                            () -> "the tag on a blob: " + findings),
                    () -> assertTrue(findings.contains(chain(noRefsFile, 5, Kind.CHECKPOINT_UNREADABLE)),
                            () -> "the tree without the refs file: " + findings),
                    () -> assertTrue(findings.contains(new Finding(Kind.CHECKPOINT_UNREADABLE, malformed.name(),
                            Checkpoints.REFS_FILE, null)), () -> "the malformed line: " + findings),
                    () -> assertFalse(findings.contains(chain(engine.get(2), 3, Kind.CHECKPOINT_CHAIN_BROKEN)),
                            "the engine's checkpoints still follow each other"));
        }
    }

    @Nested
    @DisplayName("The chain of the provider signed (GDR-STORE-18)")
    class Chain {

        private final String notesRef = StoreReferences.anchorNotes(SignedAnchorProvider.PROVIDER_ID);

        private byte[] sign(TestKeys.Ed25519 key, AnchorStatement statement) {
            byte[] statementBytes = statement.encode();
            byte[] signature = key.sign(SshSignatures.signedData(SignedAnchorProvider.NAMESPACE, statementBytes));
            byte[] armored = SshSignatures.encode(key.publicKeyBlob(), SignedAnchorProvider.NAMESPACE, signature)
                    .getBytes(US_ASCII);
            byte[] proof = Arrays.copyOf(statementBytes, statementBytes.length + armored.length);
            System.arraycopy(armored, 0, proof, statementBytes.length, armored.length);
            return proof;
        }

        private byte[] sign(AnchorStatement statement) {
            return sign(anchorKeys.key(), statement);
        }

        private static byte[] sha256(byte[] data) {
            try {
                return MessageDigest.getInstance("SHA-256").digest(data);
            } catch (NoSuchAlgorithmException e) {
                throw new IllegalStateException("every Java platform provides SHA-256", e);
            }
        }

        /** Adds one note in a new notes commit onto the notes reference of the provider signed. */
        private void note(Repository repository, ObjectId subject, byte[] content) throws IOException {
            Ref ref = repository.exactRef(notesRef);
            try (ObjectInserter inserter = repository.newObjectInserter();
                 ObjectReader reader = repository.newObjectReader(); RevWalk walk = new RevWalk(reader)) {
                NoteMap map = ref == null ? NoteMap.newEmptyMap()
                        : NoteMap.read(reader, walk.parseCommit(ref.getObjectId()));
                map.set(subject, inserter.insert(Constants.OBJ_BLOB, content));
                var commit = new CommitBuilder();
                var ident = new PersonIdent(word(), "");
                commit.setTreeId(map.writeTree(inserter));
                if (ref != null) {
                    commit.setParentId(ref.getObjectId());
                }
                commit.setAuthor(ident);
                commit.setCommitter(ident);
                commit.setMessage(word());
                var id = inserter.insert(commit);
                inserter.flush();
                setRef(repository, notesRef, id);
            }
        }

        private void proof(Repository repository, ObjectId subject, byte[] proof) throws IOException {
            note(repository, subject, Base64.getEncoder().encode(proof));
        }

        /** Two subjects; the first carries a valid first proof. */
        private record Started(ObjectId first, ObjectId second, byte[] firstProof, Instant time) {
        }

        private Started start(Repository repository) throws IOException {
            // the subjects are versions: a proof about any other commit is a finding of its own
            var first = FixtureRefs.versionCommit(repository, versionReference(), Instant.ofEpochSecond(100_000));
            var second = FixtureRefs.versionCommit(repository, versionReference(), Instant.ofEpochSecond(110_000));
            var time = Instant.ofEpochSecond(1_700_000_000);
            byte[] firstProof = sign(new AnchorStatement(first, time, 1, null));
            proof(repository, first, firstProof);
            return new Started(first, second, firstProof, time);
        }

        private List<Finding> verifyChain(LocalRemote remote) throws IOException {
            return verify(remote).findings();
        }

        private static Finding rejected(ObjectId subject, StoreOutcome outcome) {
            return new Finding(Kind.PROOF_REJECTED, subject.name(), null, outcome);
        }

        @Test
        @DisplayName("GDR-STORE-18: a chain of two proofs written directly verifies clean")
        void directChainVerifies(@Remote LocalRemote remote) throws Exception {
            var started = start(remote.repository());
            proof(remote.repository(), started.second(), sign(new AnchorStatement(started.second(),
                    started.time().plusSeconds(60), 2, sha256(started.firstProof()))));

            var report = verify(remote);

            assertAll(
                    () -> assertEquals(List.of(), report.findings(), "no finding"),
                    () -> assertEquals(2, report.proofs(), "two proofs"));
        }

        /**
         * The verification reads each proof just before the provider verifies it. The provider removes the loose
         * object of the last note when it verifies the first proof: a verification that read every proof up front
         * would still verify both, while one that reads each proof when it gets to it cannot read the last one and
         * ends as the passed-on {@code FAILED}.
         */
        @Test
        @DisplayName("GDR-STORE-18: the provider is called before the last note is read")
        void providerCalledBeforeLastNoteIsRead(@Remote LocalRemote remote) throws Exception {
            var repository = remote.repository();
            var started = start(repository);
            byte[] secondNote = Base64.getEncoder().encode(sign(new AnchorStatement(started.second(),
                    started.time().plusSeconds(60), 2, sha256(started.firstProof()))));
            note(repository, started.second(), secondNote);
            String lastNote = new ObjectInserter.Formatter().idFor(Constants.OBJ_BLOB, secondNote).name();
            Path loose = repository.getDirectory().toPath().resolve("objects").resolve(lastNote.substring(0, 2))
                    .resolve(lastNote.substring(2));
            assertTrue(Files.exists(loose), "the last note is a loose object");
            var verifier = SignedAnchorProvider.verifier(anchorSigners());
            List<ObjectId> verified = new ArrayList<>();
            var provider = new AnchorProvider() {

                @Override
                public String id() {
                    return verifier.id();
                }

                @Override
                public StoreResult<byte[]> obtain(String repositoryName, ObjectId subject, Instant commitTime,
                        byte[] previous) {
                    return verifier.obtain(repositoryName, subject, commitTime, previous);
                }

                @Override
                public StoreResult<Instant> verify(ObjectId subject, byte[] proof, byte[] previous) {
                    verified.add(subject);
                    try {
                        Files.deleteIfExists(loose);
                    } catch (IOException e) {
                        throw new UncheckedIOException(e);
                    }
                    return verifier.verify(subject, proof, previous);
                }
            };

            var result = AnchorVerification.verifyAnchors(repository, provider);

            assertAll(
                    () -> assertEquals(List.of(started.first()), verified,
                            "the first proof was verified before the last note was read"),
                    () -> assertEquals(new StoreResult<AnchorVerification.Report>(
                                    new StoreResult.PassedOn(GitOutcome.FAILED), null,
                                    "anchors: MissingObjectException"), result,
                            "the last note, read after the first verify, is gone"));
        }

        @Test
        @DisplayName("GDR-STORE-18: a proof about another object is an imprint mismatch")
        void imprintMismatch(@Remote LocalRemote remote) throws Exception {
            var started = start(remote.repository());
            proof(remote.repository(), started.second(), sign(new AnchorStatement(started.first(),
                    started.time().plusSeconds(60), 2, sha256(started.firstProof()))));

            assertEquals(List.of(rejected(started.second(), StoreOutcome.IMPRINT_MISMATCH)), verifyChain(remote),
                    "the second proof names the first subject");
        }

        @Test
        @DisplayName("GDR-STORE-18: a statement changed after signing has an invalid signature")
        void invalidSignature(@Remote LocalRemote remote) throws Exception {
            var started = start(remote.repository());
            byte[] signed = sign(new AnchorStatement(started.second(), started.time().plusSeconds(60), 2,
                    sha256(started.firstProof())));
            byte[] forged = new AnchorStatement(started.second(), started.time().plusSeconds(61), 2,
                    sha256(started.firstProof())).encode();
            byte[] tampered = Arrays.copyOf(signed, signed.length);
            System.arraycopy(forged, 0, tampered, 0, forged.length);
            proof(remote.repository(), started.second(), tampered);

            assertEquals(List.of(rejected(started.second(), StoreOutcome.SIGNATURE_INVALID)), verifyChain(remote),
                    "the signature does not cover the changed time");
        }

        @Test
        @DisplayName("GDR-STORE-18: a proof signed by a key the anchor allowed signers do not list is invalid")
        void keyNotAllowed(@Remote LocalRemote remote) throws Exception {
            var started = start(remote.repository());
            proof(remote.repository(), started.second(), sign(TestKeys.ed25519(), new AnchorStatement(
                    started.second(), started.time().plusSeconds(60), 2, sha256(started.firstProof()))));

            assertEquals(List.of(rejected(started.second(), StoreOutcome.SIGNATURE_INVALID)), verifyChain(remote),
                    "an unlisted key");
        }

        @Test
        @DisplayName("GDR-STORE-18: a sequence that skips a number breaks the chain")
        void sequenceGap(@Remote LocalRemote remote) throws Exception {
            var started = start(remote.repository());
            proof(remote.repository(), started.second(), sign(new AnchorStatement(started.second(),
                    started.time().plusSeconds(60), 3, sha256(started.firstProof()))));

            assertEquals(List.of(rejected(started.second(), StoreOutcome.CHAIN_BROKEN)), verifyChain(remote),
                    "sequence 3 after sequence 1");
        }

        @Test
        @DisplayName("GDR-STORE-18: a previous hash that is not the SHA-256 of the previous proof breaks the chain")
        void wrongPredecessorHash(@Remote LocalRemote remote) throws Exception {
            var started = start(remote.repository());
            proof(remote.repository(), started.second(), sign(new AnchorStatement(started.second(),
                    started.time().plusSeconds(60), 2, sha256(word().getBytes(US_ASCII)))));

            assertEquals(List.of(rejected(started.second(), StoreOutcome.CHAIN_BROKEN)), verifyChain(remote),
                    "the previous hash names another proof");
        }

        @Test
        @DisplayName("GDR-STORE-18: a time before the time of the previous proof breaks the chain")
        void decreasingTime(@Remote LocalRemote remote) throws Exception {
            var started = start(remote.repository());
            proof(remote.repository(), started.second(), sign(new AnchorStatement(started.second(),
                    started.time().minusSeconds(1), 2, sha256(started.firstProof()))));

            assertEquals(List.of(rejected(started.second(), StoreOutcome.CHAIN_BROKEN)), verifyChain(remote),
                    "one second before the previous proof");
        }

        @Test
        @DisplayName("GDR-STORE-18: a note that is no base64 is a proof that cannot be read")
        void noteNotBase64(@Remote LocalRemote remote) throws Exception {
            var started = start(remote.repository());
            note(remote.repository(), started.second(), "*** not base64 ***".getBytes(US_ASCII));

            assertEquals(List.of(rejected(started.second(), StoreOutcome.SIGNATURE_INVALID)), verifyChain(remote),
                    "unreadable");
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"tree id that is no object id", "commit that ends after its tree line",
                "parent line that names its own tree"})
        @DisplayName("GDR-STORE-17: a commit JGit cannot parse in the notes chain is the passed-on FAILED, no exception")
        void malformedCommitInChain(String shape, @Remote LocalRemote remote) throws Exception {
            var repository = remote.repository();
            start(repository);
            // JGit 8.0.0 RevCommit.parseCanonical reads a tree line that is no object id as InvalidObjectIdException,
            // reads past the end of a commit that holds its tree line only (ArrayIndexOutOfBoundsException), and casts
            // the tree it pooled for the tree line to a commit for a parent line naming the same id (ClassCastException)
            String raw = malformedCommit(shape);
            ObjectId malformed;
            try (ObjectInserter inserter = repository.newObjectInserter()) {
                malformed = inserter.insert(Constants.OBJ_COMMIT, raw.getBytes(US_ASCII));
                inserter.flush();
            }
            // a reference update parses its new target, so the malformed commit is reached as the first parent of the
            // notes tip, which the walk of the chain parses
            commit(repository, notesRef, Instant.ofEpochSecond(120_000), malformed);

            var result = AnchorVerification.verifyAnchors(repository, SignedAnchorProvider.verifier(anchorSigners()));

            assertEquals(new StoreResult<>(new StoreResult.PassedOn(GitOutcome.FAILED), null,
                    "anchors: CorruptObjectException"), result, "the corrupt commit as a read failure");
        }

        /** The raw text of a commit JGit 8.0.0 cannot parse, in the shape the parameter names. */
        private static String malformedCommit(String shape) {
            String tree = ObjectId.zeroId().name();
            if (shape.startsWith("tree id")) {
                return "tree " + "z".repeat(Constants.OBJECT_ID_STRING_LENGTH) + "\n\n";
            }
            if (shape.startsWith("parent line")) {
                return "tree " + tree + "\nparent " + tree + "\nauthor a <a> 0 +0000\ncommitter a <a> 0 +0000\n\nm\n";
            }
            return "tree " + tree + "\n";
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(TreeCut.class)
        @DisplayName("GDR-STORE-17: a truncated notes tree in the chain is the passed-on FAILED, no exception")
        void truncatedNotesTreeInChain(TreeCut shape, @Remote LocalRemote remote) throws Exception {
            var repository = remote.repository();
            var started = start(repository);
            // JGit 8.0.0 CanonicalTreeParser reads past the end of a tree that ends inside an entry
            // (ArrayIndexOutOfBoundsException); RepositoryReader.read converts it into a CorruptObjectException
            var truncated = FixtureRefs.truncatedTreeCommit(repository, "refs/heads/" + word(), started.second(),
                    shape);
            commit(repository, notesRef, Instant.ofEpochSecond(120_000), truncated);

            var result = AnchorVerification.verifyAnchors(repository, SignedAnchorProvider.verifier(anchorSigners()));

            assertEquals(new StoreResult<>(new StoreResult.PassedOn(GitOutcome.FAILED), null,
                    "anchors: CorruptObjectException"), result, "the corrupt notes tree as a read failure");
        }

        /** A notes tree that names one commit by a flat path and below a directory does not tell which proof counts. */
        @Test
        @DisplayName("GDR-STORE-17: two proofs of one commit in a notes tree are the passed-on FAILED, not a clean report")
        void twoProofsOfOneCommit(@Remote LocalRemote remote) throws Exception {
            var repository = remote.repository();
            var started = start(repository);
            String id = started.first().name();
            ObjectId tree;
            try (ObjectInserter inserter = repository.newObjectInserter()) {
                ObjectId proof = inserter.insert(Constants.OBJ_BLOB, started.firstProof());
                var below = new TreeFormatter();
                below.append(id.substring(2), FileMode.REGULAR_FILE, proof);
                var root = new TreeFormatter();
                root.append(id.substring(0, 2), FileMode.TREE, inserter.insert(below));
                root.append(id, FileMode.REGULAR_FILE, proof);
                tree = inserter.insert(root);
                inserter.flush();
            }
            setRef(repository, notesRef, MalformedObjects.commit(repository, tree, word(), tip(repository, notesRef)));

            var result = AnchorVerification.verifyAnchors(repository, SignedAnchorProvider.verifier(anchorSigners()));

            assertEquals(new StoreResult<>(new StoreResult.PassedOn(GitOutcome.FAILED), null,
                    "anchors: CorruptObjectException"), result, "the malformed notes tree as a read failure");
        }

        /** A provider whose verify fails with what {@link #fail()} throws; it obtains nothing. */
        private abstract static class FailingVerify implements AnchorProvider {

            @Override
            public String id() {
                return SignedAnchorProvider.PROVIDER_ID;
            }

            @Override
            public StoreResult<byte[]> obtain(String repository, ObjectId subject, Instant commitTime,
                    byte[] previous) {
                return StoreResult.of(StoreOutcome.REFUSED, "verify only");
            }

            @Override
            public StoreResult<Instant> verify(ObjectId subject, byte[] proof, byte[] previous) {
                fail();
                return StoreResult.of(StoreOutcome.REFUSED, "fail() throws");
            }

            /** Throws the exception of the test. */
            abstract void fail();
        }

        @Test
        // an UncheckedIOException is a read failure when the repository raises it (reachesQuietly); the provider is
        // called outside that handler, so its own one propagates
        @DisplayName("GDR-STORE-18: an UncheckedIOException of a provider's verify propagates unchanged, not as FAILED")
        void providerUncheckedIOExceptionPropagates(@Remote LocalRemote remote) throws Exception {
            start(remote.repository());
            var thrown = new UncheckedIOException(new IOException(word()));
            var provider = new FailingVerify() {

                @Override
                void fail() {
                    throw thrown;
                }
            };
            var repository = remote.repository();

            var failure = assertThrows(UncheckedIOException.class,
                    () -> AnchorVerification.verifyAnchors(repository, provider), "not turned into FAILED");

            assertSame(thrown, failure, "the same exception");
        }

        @Test
        // a LargeObjectException is a read failure when JGit raises it for an object too large to load; the provider
        // is called outside that handler, so its own one propagates
        @DisplayName("GDR-STORE-18: a LargeObjectException of a provider's verify propagates unchanged, not as FAILED")
        void providerLargeObjectExceptionPropagates(@Remote LocalRemote remote) throws Exception {
            start(remote.repository());
            var thrown = new LargeObjectException();
            var provider = new FailingVerify() {

                @Override
                void fail() {
                    throw thrown;
                }
            };
            var repository = remote.repository();

            var failure = assertThrows(LargeObjectException.class,
                    () -> AnchorVerification.verifyAnchors(repository, provider), "not turned into FAILED");

            assertSame(thrown, failure, "the same exception");
        }

        @Test
        @DisplayName("GDR-STORE-18: the exception of a provider's verify propagates to the caller of the verification")
        void throwingProvider(@Remote LocalRemote remote) throws Exception {
            start(remote.repository());
            var thrown = new IllegalStateException(word());
            var throwing = new AnchorProvider() {

                @Override
                public String id() {
                    return SignedAnchorProvider.PROVIDER_ID;
                }

                @Override
                public StoreResult<byte[]> obtain(String repository, ObjectId subject, Instant commitTime,
                        byte[] previous) {
                    return StoreResult.of(StoreOutcome.REFUSED, "verify only");
                }

                @Override
                public StoreResult<Instant> verify(ObjectId subject, byte[] proof, byte[] previous) {
                    throw thrown;
                }
            };
            var repository = remote.repository();

            var failure = assertThrows(IllegalStateException.class,
                    () -> AnchorVerification.verifyAnchors(repository, throwing), "not turned into a finding");

            assertSame(thrown, failure, "the same exception");
        }

        @Test
        @DisplayName("GDR-STORE-17: the exception of a provider's id propagates, its message in no log record")
        void throwingIdPropagates(@Remote LocalRemote remote) {
            var repository = remote.repository();
            String secret = word();
            var failing = new AnchorProvider() {

                @Override
                public String id() {
                    throw new IllegalStateException(secret);
                }

                @Override
                public StoreResult<byte[]> obtain(String alias, ObjectId subject, Instant commitTime,
                        byte[] previous) {
                    return StoreResult.of(StoreOutcome.REFUSED, "never");
                }

                @Override
                public StoreResult<Instant> verify(ObjectId subject, byte[] proof, byte[] previous) {
                    return StoreResult.of(StoreOutcome.SIGNATURE_INVALID, "never");
                }
            };

            var failure = assertThrows(IllegalStateException.class,
                    () -> AnchorVerification.verifyAnchors(repository, failing), "the id's exception propagates");

            assertAll(
                    () -> assertEquals(secret, failure.getMessage(), "the provider's own exception"),
                    () -> assertTrue(TestLoggerFactory.getTestHandler().getRecords().stream()
                                    .noneMatch(logRecord -> String.valueOf(logRecord.getMessage()).contains(secret)),
                            "no log record carries the message"));
        }
    }
}
