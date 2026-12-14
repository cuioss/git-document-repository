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
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.core.JGitRepositoryOperations;
import de.cuioss.git.document.core.RemotePolicy;
import de.cuioss.git.document.store.DocumentCollection.Kind;
import de.cuioss.git.document.store.SignatureVerification.Reason;
import de.cuioss.git.document.store.SignatureVerification.UnverifiedCommit;
import de.cuioss.git.document.testing.GitGenerators;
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
import org.eclipse.jgit.internal.storage.dfs.DfsRepositoryDescription;
import org.eclipse.jgit.internal.storage.dfs.InMemoryRepository;
import org.eclipse.jgit.internal.storage.file.FileRepository;
import org.eclipse.jgit.lib.CommitBuilder;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.GpgSignature;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.ObjectReader;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.RefDatabase;
import org.eclipse.jgit.lib.RefUpdate;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.lib.StoredConfig;
import org.eclipse.jgit.lib.TreeFormatter;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The signature verification of GDR-STORE-14 over commits the store wrote, against a {@code git-testing} local remote:
 * every signed save verifies; an unsigned commit, a signature in another format, a malformed and a tampered signature,
 * an unknown key, a key outside its validity at the committer time and a key whose namespaces exclude {@code git} are
 * listed with their {@link Reason}, in the order of the walk, newest first; an allowed-signers file inside the
 * repository is never consulted; an unknown reference is the passed-on {@code NOT_FOUND}; a walk that reaches a shallow
 * commit, or over a shallow boundary that changed while it ran, is {@code INCOMPLETE}. Crafted commits pin the header
 * rules: a signed merge verifies and both parents are walked, a {@code mergetag} header is part of the signed payload, a
 * second {@code gpgsig} header is {@code INVALID}, a commit above the read bound is {@code MALFORMED}, a commit JGit
 * cannot parse, or whose tree or parent header names an object of another type, is the passed-on {@code FAILED}, any other exception of the repository propagates, and no log record
 * names the reference. A key restricted to paths (GDR-STORE-26) verifies a commit that changes only files under them
 * and lists one that also changes a file outside as {@code OUTSIDE_PATHS}: a root commit changes every file, a rename
 * both names, a merge what differs from either parent; the validity of the key is checked first.
 * <p>
 * The commit time of the store is fixed per test, and every validity bound lies a day away from it, so the fixture
 * times differ by construction. Principals, paths, contents and pseudonyms are generated; the reasons, the outcomes and
 * the details are the specified vocabulary and kept as literals.
 */
@EnableGeneratorController
@EnableTestLogger
@DisplayName("SignatureVerification (GDR-STORE-14, GDR-STORE-26)")
class SignatureVerificationTest {

    private static final Attestation ATTESTATION = Attestation.empty();

    private static final DateTimeFormatter TIMESTAMP = DateTimeFormatter.ofPattern("uuuuMMddHHmmss'Z'")
            .withZone(ZoneOffset.UTC);

    @TempDir
    Path temp;

    private static String word() {
        return Generators.strings("abcdefghijklmnopqrstuvwxyz", 8, 16).next();
    }

    private static <V> V value(StoreResult<V> result) {
        assertTrue(result.isOk(), () -> "accepted: " + result.detail());
        return Objects.requireNonNull(result.value(), "a success carries its value");
    }

    private static StoreConfiguration configuration() {
        Map<String, Object> tree = new LinkedHashMap<>();
        tree.put("save", Map.of("max-attempts", 3));
        tree.put("drafts", Map.of("expiry", Period.ofDays(30).toString()));
        tree.put("fetch", Map.of("interval", Duration.ofMinutes(5).toString()));
        tree.put("signing", Map.of("key", word()));
        return value(StoreConfiguration.from(tree, RemotePolicy.localOnly()));
    }

    /** The store, its signing key and its fixed commit time, saving onto {@code main} of the remote. */
    private record Store(StoreWriter writer, TestKeys.Source source, Instant now, DocumentKey key,
    TestPersonDirectory persons) implements AutoCloseable {

        /** Saves one new file onto {@code main} and returns the commit. */
        ObjectId save() {
            var author = persons.caller("p-" + word());
            value(writer.draft(author, key, List.of(new GitTreeEdit.Put(word(),
                    word().getBytes(StandardCharsets.UTF_8))), word()));
            var saved = assertInstanceOf(SaveResult.Saved.class,
                    writer.save(author, ATTESTATION, key, Map.of(), word()));
            return ObjectId.fromString(saved.commitId());
        }

        @Override
        public void close() {
            writer.close();
        }
    }

    private Store open(LocalRemote remote) {
        var source = TestKeys.ed25519().source();
        var now = Instant.ofEpochSecond(Generators.integers(1_500_000_000, 1_900_000_000).next());
        var persons = new TestPersonDirectory();
        var writer = value(StoreWriter.open(new StoreRepository(word(), remote.uri().toString(), word(), null),
                temp.resolve(word() + ".git"),
                new TechnicalUser(word(), null, new UsernamePasswordCredentialsProvider(word(), word())),
                configuration(), List.of(), new StoreProviders(source, persons, null),
                new JGitRepositoryOperations(RemotePolicy.localOnly()), Clock.fixed(now, ZoneOffset.UTC)));
        var key = value(DocumentKey.of(value(DocumentCollection.of("c" + word(), Kind.MAIN)), "R-" + word()));
        return new Store(writer, source, now, key, persons);
    }

    /** Writes an allowed-signers file. */
    private AllowedSigners allowed(String... lines) throws IOException {
        var file = temp.resolve(word() + ".allowed");
        Files.writeString(file, String.join("\n", lines) + "\n");
        return value(AllowedSigners.read(file));
    }

    private static String line(String options, TestKeys.Ed25519 key) {
        return word() + "@example.org " + (options.isEmpty() ? "" : options + " ") + key.publicKeyLine();
    }

    /** Writes a commit with one file, an optional signature header and a committer time, onto a reference. */
    private static ObjectId commit(Repository repository, String ref, Instant when, @Nullable String signature,
            ObjectId... parents) throws IOException {
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            var tree = new TreeFormatter();
            tree.append(word(), FileMode.REGULAR_FILE,
                    inserter.insert(Constants.OBJ_BLOB, word().getBytes(StandardCharsets.UTF_8)));
            var commit = new CommitBuilder();
            var ident = new PersonIdent(word(), "", when, ZoneOffset.UTC);
            commit.setTreeId(inserter.insert(tree));
            commit.setParentIds(parents);
            commit.setAuthor(ident);
            commit.setCommitter(ident);
            commit.setMessage(word());
            if (signature != null) {
                commit.setGpgSignature(new GpgSignature(signature.getBytes(StandardCharsets.US_ASCII)));
            }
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

    private static UnverifiedCommit unverified(ObjectId commit, Reason reason) {
        return new UnverifiedCommit(commit.name(), reason);
    }

    private static List<UnverifiedCommit> verify(LocalRemote remote, String reference, AllowedSigners signers) {
        return value(SignatureVerification.verify(remote.repository(), reference, signers));
    }

    @Test
    @DisplayName("GDR-STORE-14: every commit the store signed verifies under its listed key")
    void allValid(@Remote LocalRemote remote) throws Exception {
        try (var store = open(remote)) {
            store.save();
            store.save();
            var signers = allowed(line("", store.source().key()));

            assertAll(
                    () -> assertEquals(List.of(), verify(remote, StoreReferences.MAIN, signers), "all valid"),
                    () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.INFO,
                            GitStoreLogMessages.INFO.SIGNATURES_VERIFIED.resolveIdentifierString()));
        }
    }

    @Test
    @DisplayName("GDR-STORE-14: unsigned commits are listed in the walk order, newest first; signed ones are not")
    void unsignedInWalkOrder(@Remote LocalRemote remote) throws Exception {
        try (var store = open(remote)) {
            var base = commit(remote.repository(), StoreReferences.MAIN, store.now().minus(Duration.ofDays(1)),
                    null);
            var saved = store.save();
            var top = commit(remote.repository(), StoreReferences.MAIN, store.now().plus(Duration.ofDays(1)), null,
                    saved);
            var signers = allowed(line("", store.source().key()));

            assertEquals(List.of(unverified(top, Reason.UNSIGNED), unverified(base, Reason.UNSIGNED)),
                    verify(remote, StoreReferences.MAIN, signers), "the unsigned commits, newest first");
        }
    }

    @Test
    @DisplayName("GDR-STORE-14: a signature by a key not listed is UNKNOWN_KEY")
    void unknownKey(@Remote LocalRemote remote) throws Exception {
        try (var store = open(remote)) {
            var saved = store.save();
            var signers = allowed(line("", TestKeys.ed25519()));

            assertEquals(List.of(unverified(saved, Reason.UNKNOWN_KEY)), verify(remote, StoreReferences.MAIN, signers),
                    "unknown key");
        }
    }

    @Test
    @DisplayName("GDR-STORE-14: a key valid only after or only before the committer time is OUTSIDE_VALIDITY")
    void outsideValidity(@Remote LocalRemote remote) {
        try (var store = open(remote)) {
            var saved = store.save();
            var key = store.source().key();
            var dayAfter = TIMESTAMP.format(store.now().plus(Duration.ofDays(1)));
            var dayBefore = TIMESTAMP.format(store.now().minus(Duration.ofDays(1)));

            assertAll(
                    () -> assertEquals(List.of(unverified(saved, Reason.OUTSIDE_VALIDITY)),
                            verify(remote, StoreReferences.MAIN,
                                    allowed(line("valid-after=\"" + dayAfter + "\"", key))), "not yet valid"),
                    () -> assertEquals(List.of(unverified(saved, Reason.OUTSIDE_VALIDITY)),
                            verify(remote, StoreReferences.MAIN,
                                    allowed(line("valid-before=\"" + dayBefore + "\"", key))), "no longer valid"),
                    () -> assertEquals(List.of(), verify(remote, StoreReferences.MAIN, allowed(line(
                            "valid-after=\"" + dayBefore + "\",valid-before=\"" + dayAfter + "\"", key))),
                            "valid in between"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-14: a key whose namespaces exclude git is UNKNOWN_KEY")
    void namespaceExcludingGit(@Remote LocalRemote remote) throws Exception {
        try (var store = open(remote)) {
            var saved = store.save();

            assertEquals(List.of(unverified(saved, Reason.UNKNOWN_KEY)), verify(remote, StoreReferences.MAIN,
                    allowed(line("namespaces=\"file\"", store.source().key()))), "not for commits");
        }
    }

    @Test
    @DisplayName("GDR-STORE-14: a commit changed after its signing is INVALID")
    void tampered(@Remote LocalRemote remote) throws Exception {
        try (var store = open(remote)) {
            var saved = store.save();
            byte[] raw = remote.repository().open(saved).getBytes();
            byte[] changed = Arrays.copyOf(raw, raw.length + 1);
            changed[raw.length] = 'x';
            ObjectId tampered;
            try (ObjectInserter inserter = remote.repository().newObjectInserter()) {
                tampered = inserter.insert(Constants.OBJ_COMMIT, changed);
                inserter.flush();
            }
            setRef(remote.repository(), "refs/heads/tampered", tampered);
            var signers = allowed(line("", store.source().key()));

            try (RevWalk walk = new RevWalk(remote.repository())) {
                assertArrayEquals(walk.parseCommit(saved).getRawGpgSignature(),
                        walk.parseCommit(tampered).getRawGpgSignature(), "the signature is kept");
            }
            assertEquals(unverified(tampered, Reason.INVALID),
                    verify(remote, "refs/heads/tampered", signers).getFirst(), "the changed commit");
        }
    }

    @Test
    @DisplayName("GDR-STORE-14: a signature in another format is NOT_SSH and an unreadable one MALFORMED")
    void otherFormats(@Remote LocalRemote remote) throws Exception {
        var now = Instant.ofEpochSecond(Generators.integers(1_500_000_000, 1_900_000_000).next());
        var pgp = commit(remote.repository(), StoreReferences.MAIN, now,
                "-----BEGIN PGP SIGNATURE-----\n" + word() + "\n-----END PGP SIGNATURE-----");
        var malformed = commit(remote.repository(), StoreReferences.MAIN, now.plusSeconds(60),
                SshSignatures.BEGIN + "\n" + word() + "!\n" + SshSignatures.END, pgp);

        assertEquals(List.of(unverified(malformed, Reason.MALFORMED), unverified(pgp, Reason.NOT_SSH)),
                verify(remote, StoreReferences.MAIN, allowed(line("", TestKeys.ed25519()))), "both listed");
    }

    @Test
    @DisplayName("GDR-STORE-14: an allowed-signers file inside the repository is never consulted")
    void repositoryKeysAreNeverConsulted(@Remote LocalRemote remote) throws Exception {
        try (var store = open(remote)) {
            var trusted = line("", store.source().key());
            var author = store.persons().caller("p-" + word());
            value(store.writer().draft(author, store.key(), List.of(new GitTreeEdit.Put(
                    ".allowed_signers", (trusted + "\n").getBytes(StandardCharsets.UTF_8))), word()));
            var saved = assertInstanceOf(SaveResult.Saved.class, store.writer().save(author, ATTESTATION, store.key(),
                    Map.of(), word()));
            StoredConfig config = remote.repository().getConfig();
            config.setString("gpg", "ssh", "allowedSignersFile", ".allowed_signers");
            config.save();

            assertEquals(List.of(unverified(ObjectId.fromString(saved.commitId()), Reason.UNKNOWN_KEY)),
                    verify(remote, StoreReferences.MAIN, allowed(line("", TestKeys.ed25519()))),
                    "only the given allowed signers count");
        }
    }

    @Test
    @DisplayName("GDR-STORE-14: an unknown reference is the passed-on NOT_FOUND")
    void unknownReference(@Remote LocalRemote remote) throws Exception {
        var reference = "refs/heads/" + word();

        var result = SignatureVerification.verify(remote.repository(), reference, allowed(line("",
                TestKeys.ed25519())));

        assertEquals(new StoreResult<>(new StoreResult.PassedOn(GitOutcome.NOT_FOUND), null,
                reference + ": not found"), result, "not found");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"tree id that is no object id", "commit that ends after its tree line"})
    @DisplayName("GDR-STORE-14: a commit JGit cannot parse is the passed-on FAILED naming CorruptObjectException")
    void malformedCommit(String shape, @Remote LocalRemote remote) throws Exception {
        var reference = "refs/heads/" + word();
        // JGit 7.8.1 RevCommit.parseFromObject reads a tree line that is no object id as InvalidObjectIdException, and
        // reads past the end of a commit that holds its tree line only (ArrayIndexOutOfBoundsException)
        String raw = shape.startsWith("tree id") ? "tree " + "z".repeat(Constants.OBJECT_ID_STRING_LENGTH) + "\n\n"
                : "tree " + ObjectId.zeroId().name() + "\n";
        ObjectId malformed;
        try (ObjectInserter inserter = remote.repository().newObjectInserter()) {
            malformed = inserter.insert(Constants.OBJ_COMMIT, raw.getBytes(StandardCharsets.US_ASCII));
            inserter.flush();
        }
        // a reference update parses its new target, so the malformed commit is reached as the parent of a valid one
        commit(remote.repository(), reference, Instant.ofEpochSecond(Generators.integers(0, 2_000_000_000).next()),
                null, malformed);

        var result = SignatureVerification.verify(remote.repository(), reference, allowed(line("",
                TestKeys.ed25519())));

        assertEquals(new StoreResult<>(new StoreResult.PassedOn(GitOutcome.FAILED), null,
                reference + ": CorruptObjectException"), result, "the corrupt commit as a read failure");
    }

    /**
     * A commit whose tree header and parent header name one object: JGit 7.8.1 {@code RevCommit.parseCanonical} looks
     * the tree up first ({@code RevWalk.lookupTree}), which puts a {@code RevTree} of that id into the pool of the walk,
     * and then casts the pooled object of the parent id to {@code RevCommit} ({@code RevWalk.lookupCommit}), a
     * {@link ClassCastException}. {@code CommitParsing} turns it into a {@code CorruptObjectException}, so the
     * verification reports the passed-on {@code FAILED} instead of letting the exception escape. The object named is a
     * commit in one case, so the tree header names a commit, and a tree in the other, so the parent header names a tree.
     */
    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"tree header names a commit", "parent header names a tree"})
    @DisplayName("GDR-STORE-14: a header naming an object of another type is the passed-on FAILED, never an exception")
    void headerOfAnotherType(String shape, @Remote LocalRemote remote) throws Exception {
        var reference = "refs/heads/" + word();
        var time = Instant.ofEpochSecond(Generators.integers(1_000_000_000, 2_000_000_000).next());
        ObjectId named;
        if (shape.startsWith("tree")) {
            named = commit(remote.repository(), "refs/heads/" + word(), time.minusSeconds(1), null);
        } else {
            try (ObjectInserter inserter = remote.repository().newObjectInserter()) {
                var tree = new TreeFormatter();
                tree.append(word(), FileMode.REGULAR_FILE,
                        inserter.insert(Constants.OBJ_BLOB, word().getBytes(StandardCharsets.UTF_8)));
                named = inserter.insert(tree);
                inserter.flush();
            }
        }
        String ident = word() + " <> " + time.getEpochSecond() + " +0000";
        String raw = "tree " + named.name() + "\nparent " + named.name() + "\nauthor " + ident + "\ncommitter " + ident
                + "\n\n" + word() + "\n";
        ObjectId mismatched;
        try (ObjectInserter inserter = remote.repository().newObjectInserter()) {
            mismatched = inserter.insert(Constants.OBJ_COMMIT, raw.getBytes(StandardCharsets.US_ASCII));
            inserter.flush();
        }
        // a reference update parses its new target, so the commit is reached as the parent of a valid one
        commit(remote.repository(), reference, time.plusSeconds(1), null, mismatched);
        var signers = allowed(line("", TestKeys.ed25519()));

        var result = assertDoesNotThrow(() -> SignatureVerification.verify(remote.repository(), reference, signers),
                "no exception escapes the verification");

        assertEquals(new StoreResult<>(new StoreResult.PassedOn(GitOutcome.FAILED), null,
                reference + ": CorruptObjectException"), result, "the commit of the mismatched header as a read failure");
    }

    @Test
    // JGit 7.8.1 RawParseUtils.parsePersonIdent hands the seconds of the committer line to Instant.ofEpochSecond, which
    // throws DateTimeException beyond Instant.MAX; the committer is read only for a signature that verifies, at whose
    // time the validity of the key is checked, and CommitParsing.committer converts it into a CorruptObjectException
    @DisplayName("GDR-STORE-14: a verifying signature on a commit whose committer time lies beyond Instant.MAX is FAILED")
    void committerTimeOutOfRange(@Remote LocalRemote remote) throws Exception {
        var key = TestKeys.ed25519();
        var reference = "refs/heads/" + word();
        try (ObjectInserter inserter = remote.repository().newObjectInserter()) {
            var tree = new TreeFormatter();
            tree.append(word(), FileMode.REGULAR_FILE,
                    inserter.insert(Constants.OBJ_BLOB, word().getBytes(StandardCharsets.UTF_8)));
            var commit = new CommitBuilder();
            commit.setTreeId(inserter.insert(tree));
            commit.setAuthor(MalformedObjects.committedAt(word()));
            commit.setCommitter(MalformedObjects.committedAt(word()));
            commit.setMessage(word());
            byte[] payload = MalformedObjects.withCommitterOutOfRange(commit);
            var id = inserter.insert(Constants.OBJ_COMMIT, withHeaders(payload, gpgsigHeader(sign(key, payload))));
            inserter.flush();
            setRef(remote.repository(), reference, id);
        }

        var result = SignatureVerification.verify(remote.repository(), reference, allowed(line("", key)));

        assertEquals(new StoreResult<>(new StoreResult.PassedOn(GitOutcome.FAILED), null,
                reference + ": CorruptObjectException"), result, "the committer time out of range as a read failure");
    }

    @Test
    @DisplayName("GDR-STORE-14: an exception of the repository other than a read failure propagates unchanged")
    void unexpectedExceptionPropagates() throws Exception {
        var thrown = new IllegalStateException(word());
        var signers = allowed(line("", TestKeys.ed25519()));
        try (var repository = new ThrowingRefsRepository(thrown)) {
            repository.throwing = true;

            var propagated = assertThrows(IllegalStateException.class,
                    () -> SignatureVerification.verify(repository, StoreReferences.MAIN, signers),
                    "no RuntimeException is turned into a result");
            // close() of the repository reaches the reference database as well
            repository.throwing = false;

            assertSame(thrown, propagated, "the exception of the repository, unchanged");
        }
    }

    /** An in-memory repository whose reference database throws once {@link #throwing} is set. */
    private static final class ThrowingRefsRepository extends InMemoryRepository {

        private final IllegalStateException thrown;
        boolean throwing;

        ThrowingRefsRepository(IllegalStateException thrown) {
            super(new DfsRepositoryDescription(word()));
            this.thrown = thrown;
        }

        @Override
        public RefDatabase getRefDatabase() {
            if (throwing) {
                throw thrown;
            }
            return super.getRefDatabase();
        }
    }

    @Test
    @DisplayName("GDR-STORE-14: an unverified commit names a full commit id and a reason")
    void unverifiedCommitChecksItsComponents() {
        var notAnId = word();

        assertThrows(IllegalArgumentException.class, () -> new UnverifiedCommit(notAnId, Reason.UNSIGNED),
                "not a commit id");
    }

    @Test
    @DisplayName("GDR-STORE-14: a walk that reaches a shallow commit is INCOMPLETE, so an unchecked ancestor never passes")
    void shallowBoundary(@Remote LocalRemote remote) throws Exception {
        try (var store = open(remote)) {
            commit(remote.repository(), StoreReferences.MAIN, store.now().minus(Duration.ofDays(1)), null);
            var saved = store.save();
            var signers = allowed(line("", store.source().key()));
            remote.repository().getObjectDatabase().setShallowCommits(Set.of(saved));

            var result = SignatureVerification.verify(remote.repository(), StoreReferences.MAIN, signers);

            assertEquals(StoreResult.of(StoreOutcome.INCOMPLETE, StoreReferences.MAIN + ": history is shallow"),
                    result, "incomplete, not an empty list");
        }
    }

    @Test
    @DisplayName("GDR-STORE-14: a shallow boundary that appears while the walk runs is INCOMPLETE, never a result")
    void shallowBoundaryChangedDuringWalk(@Remote LocalRemote remote) throws Exception {
        try (var store = open(remote)) {
            commit(remote.repository(), StoreReferences.MAIN, store.now().minus(Duration.ofDays(1)), null);
            var saved = store.save();
            var signers = allowed(line("", store.source().key()));
            try (var racing = new BoundaryAddedOnWalk(remote.repository().getDirectory(), saved)) {

                var result = SignatureVerification.verify(racing, StoreReferences.MAIN, signers);

                assertAll(
                        () -> assertTrue(racing.added, "the boundary was added after the first read"),
                        () -> assertEquals(StoreResult.of(StoreOutcome.INCOMPLETE,
                                        StoreReferences.MAIN + ": shallow boundary changed"), result,
                                "incomplete, no list of verified commits"));
            }
        }
    }

    /** The armored SSH signature of a payload, made with a key in the namespace {@code git}. */
    private static String sign(TestKeys.Ed25519 key, byte[] payload) {
        byte[] signature = key.sign(SshSignatures.signedData(SshSignatures.NAMESPACE_GIT, payload));
        return SshSignatures.encode(key.publicKeyBlob(), SshSignatures.NAMESPACE_GIT, signature);
    }

    /** The header lines of a {@code gpgsig} header holding an armored signature, continuation lines indented. */
    private static String gpgsigHeader(String armored) {
        return "gpgsig " + String.join("\n ", armored.strip().split("\n")) + "\n";
    }

    /** Inserts header lines before the blank line that ends the header of a raw commit. */
    private static byte[] withHeaders(byte[] raw, String headers) {
        String text = new String(raw, StandardCharsets.UTF_8);
        int end = text.indexOf("\n\n");
        return (text.substring(0, end + 1) + headers + text.substring(end + 1)).getBytes(StandardCharsets.UTF_8);
    }

    /**
     * Writes a crafted commit onto a reference: the raw commit of the builder, extended by extra header lines, signed by
     * the key over that payload as Git signs it, with the {@code gpgsig} header placed after the other headers, and
     * optionally further header lines after it.
     */
    private static ObjectId crafted(Repository repository, String ref, Instant when, String extraHeaders,
            TestKeys.Ed25519 key, String afterSignature, ObjectId... parents) throws IOException {
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            var tree = new TreeFormatter();
            tree.append(word(), FileMode.REGULAR_FILE,
                    inserter.insert(Constants.OBJ_BLOB, word().getBytes(StandardCharsets.UTF_8)));
            var commit = new CommitBuilder();
            var ident = new PersonIdent(word(), "", when, ZoneOffset.UTC);
            commit.setTreeId(inserter.insert(tree));
            commit.setParentIds(parents);
            commit.setAuthor(ident);
            commit.setCommitter(ident);
            commit.setMessage(word());
            byte[] payload = withHeaders(commit.build(), extraHeaders);
            byte[] signed = withHeaders(payload, gpgsigHeader(sign(key, payload)) + afterSignature);
            var id = inserter.insert(Constants.OBJ_COMMIT, signed);
            inserter.flush();
            setRef(repository, ref, id);
            return id;
        }
    }

    @Test
    @DisplayName("GDR-STORE-14: a signed merge commit verifies and both of its parents are walked")
    void mergeCommit(@Remote LocalRemote remote) throws Exception {
        var key = TestKeys.ed25519();
        var now = Instant.ofEpochSecond(Generators.integers(1_500_000_000, 1_900_000_000).next());
        var first = commit(remote.repository(), "refs/heads/" + word(), now.minus(Duration.ofDays(2)), null);
        var second = commit(remote.repository(), "refs/heads/" + word(), now.minus(Duration.ofDays(1)), null);
        var merge = crafted(remote.repository(), StoreReferences.MAIN, now, "", key, "", first, second);

        var result = verify(remote, StoreReferences.MAIN, allowed(line("", key)));

        assertAll(
                () -> assertEquals(List.of(unverified(second, Reason.UNSIGNED), unverified(first, Reason.UNSIGNED)),
                        result, "the merge verifies, both unsigned parents are listed"),
                () -> assertEquals(2, remote.repository().parseCommit(merge).getParentCount(), "a merge commit"));
    }

    @Test
    @DisplayName("GDR-STORE-14: a mergetag header is part of the signed payload, so changing it is INVALID")
    void mergetagHeader(@Remote LocalRemote remote) throws Exception {
        var key = TestKeys.ed25519();
        var now = Instant.ofEpochSecond(Generators.integers(1_500_000_000, 1_900_000_000).next());
        var parent = commit(remote.repository(), "refs/heads/" + word(), now.minus(Duration.ofDays(1)), null);
        var tagged = commit(remote.repository(), "refs/heads/" + word(), now.minus(Duration.ofDays(2)), null);
        var tagName = word();
        var mergetag = "mergetag object " + tagged.name() + "\n type commit\n tag " + tagName + "\n tagger "
                + word() + " <> " + now.minus(Duration.ofDays(2)).getEpochSecond() + " +0000\n \n " + word() + "\n";
        var signedMerge = crafted(remote.repository(), StoreReferences.MAIN, now, mergetag, key, "", parent, tagged);
        byte[] raw = remote.repository().open(signedMerge).getBytes();
        byte[] changed = new String(raw, StandardCharsets.UTF_8).replace(" tag " + tagName + "\n",
                " tag " + word() + "\n").getBytes(StandardCharsets.UTF_8);
        ObjectId tampered;
        try (ObjectInserter inserter = remote.repository().newObjectInserter()) {
            tampered = inserter.insert(Constants.OBJ_COMMIT, changed);
            inserter.flush();
        }
        setRef(remote.repository(), "refs/heads/tampered", tampered);
        var signers = allowed(line("", key));

        assertAll(
                () -> assertEquals(List.of(unverified(parent, Reason.UNSIGNED), unverified(tagged, Reason.UNSIGNED)),
                        verify(remote, StoreReferences.MAIN, signers),
                        "the signed merge with its mergetag verifies, its unsigned parents are listed"),
                () -> assertEquals(unverified(tampered, Reason.INVALID),
                        verify(remote, "refs/heads/tampered", signers).getFirst(), "a changed mergetag"));
    }

    @Test
    @DisplayName("GDR-STORE-14: a second gpgsig header on a validly signed commit is INVALID")
    void secondGpgsigHeader(@Remote LocalRemote remote) throws Exception {
        var key = TestKeys.ed25519();
        var foreign = TestKeys.ed25519();
        var now = Instant.ofEpochSecond(Generators.integers(1_500_000_000, 1_900_000_000).next());
        var singleRef = "refs/heads/" + word();
        crafted(remote.repository(), singleRef, now, "", key, "");
        var smuggled = gpgsigHeader(sign(foreign, word().getBytes(StandardCharsets.UTF_8)));
        var doubled = crafted(remote.repository(), StoreReferences.MAIN, now, "", key, smuggled);
        var signers = allowed(line("", key));

        assertAll(
                () -> assertEquals(2, SignatureVerification.gpgsigHeaders(remote.repository().open(doubled)
                        .getBytes()), "the crafted commit carries two gpgsig headers"),
                () -> assertEquals(List.of(), verify(remote, singleRef, signers),
                        "a commit crafted the same way with one header verifies"),
                () -> assertEquals(List.of(unverified(doubled, Reason.INVALID)),
                        verify(remote, StoreReferences.MAIN, signers), "two headers never verify"));
    }

    @Test
    @DisplayName("GDR-STORE-14: a commit above the 16 MiB read bound is MALFORMED, never read whole")
    void oversizedCommit(@Remote LocalRemote remote) throws Exception {
        var now = Instant.ofEpochSecond(Generators.integers(1_500_000_000, 1_900_000_000).next());
        ObjectId large;
        try (ObjectInserter inserter = remote.repository().newObjectInserter()) {
            var tree = new TreeFormatter();
            tree.append(word(), FileMode.REGULAR_FILE,
                    inserter.insert(Constants.OBJ_BLOB, word().getBytes(StandardCharsets.UTF_8)));
            var commit = new CommitBuilder();
            var ident = new PersonIdent(word(), "", now, ZoneOffset.UTC);
            commit.setTreeId(inserter.insert(tree));
            commit.setAuthor(ident);
            commit.setCommitter(ident);
            commit.setMessage("x".repeat(ExplicitSave.BLOB_LIMIT + 1));
            large = inserter.insert(commit);
            inserter.flush();
        }
        setRef(remote.repository(), StoreReferences.MAIN, large);

        assertEquals(List.of(unverified(large, Reason.MALFORMED)),
                verify(remote, StoreReferences.MAIN, allowed(line("", TestKeys.ed25519()))), "bounded");
    }

    @Test
    @DisplayName("GDR-STORE-14: no log record of the verification names the reference, which may carry a document id")
    void logCarriesNoReference(@Remote LocalRemote remote) throws Exception {
        var key = TestKeys.ed25519();
        var token = word();
        var reference = "refs/heads/" + token;
        var now = Instant.ofEpochSecond(Generators.integers(1_500_000_000, 1_900_000_000).next());
        crafted(remote.repository(), reference, now, "", key, "");

        verify(remote, reference, allowed(line("", key)));

        var logged = new StringBuilder();
        for (var logRecord : TestLoggerFactory.getTestHandler().getRecords()) {
            logged.append(logRecord.getMessage()).append('\n');
            if (logRecord.getParameters() != null) {
                for (Object parameter : logRecord.getParameters()) {
                    logged.append(parameter).append('\n');
                }
            }
        }
        assertAll(
                () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.INFO,
                        GitStoreLogMessages.INFO.SIGNATURES_VERIFIED.resolveIdentifierString()),
                () -> assertFalse(logged.toString().contains(token), "no record names the reference"));
    }

    /** Writes a commit with the given files, signed by the key, onto a reference. */
    private static ObjectId signedFiles(Repository repository, String ref, Instant when, TestKeys.Ed25519 key,
            Map<String, String> files, ObjectId... parents) throws IOException {
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            DirCache index = DirCache.newInCore();
            DirCacheBuilder builder = index.builder();
            for (var file : files.entrySet()) {
                var entry = new DirCacheEntry(file.getKey());
                entry.setFileMode(FileMode.REGULAR_FILE);
                entry.setObjectId(inserter.insert(Constants.OBJ_BLOB, file.getValue().getBytes(StandardCharsets.UTF_8)));
                builder.add(entry);
            }
            builder.finish();
            var commit = new CommitBuilder();
            var ident = new PersonIdent(word(), "", when, ZoneOffset.UTC);
            commit.setTreeId(index.writeTree(inserter));
            commit.setParentIds(parents);
            commit.setAuthor(ident);
            commit.setCommitter(ident);
            commit.setMessage(word());
            byte[] payload = commit.build();
            var id = inserter.insert(Constants.OBJ_COMMIT, withHeaders(payload, gpgsigHeader(sign(key, payload))));
            inserter.flush();
            setRef(repository, ref, id);
            return id;
        }
    }

    /** The files of a fixture: a path inside the restricted directory and one outside, with generated contents. */
    private record Paths(String directory, String inside, String outside, String other) {

        static Paths generate() {
            var texts = GitGenerators.distinctTexts();
            var directory = texts.next() + "/";
            return new Paths(directory, directory + texts.next(), texts.next() + "/" + texts.next(), texts.next());
        }

        String restricted() {
            return "paths=\"" + directory + "\"";
        }
    }

    private static Map<String, String> files(String... paths) {
        Map<String, String> files = new LinkedHashMap<>();
        for (String path : paths) {
            files.put(path, word());
        }
        return files;
    }

    private static Map<String, String> with(Map<String, String> files, String path, String content) {
        Map<String, String> changed = new LinkedHashMap<>(files);
        changed.put(path, content);
        return changed;
    }

    @Test
    @DisplayName("GDR-STORE-26: a restricted key changing only files under its paths verifies, also as a root commit")
    void restrictedInsidePaths(@Remote LocalRemote remote) throws Exception {
        var key = TestKeys.ed25519();
        var paths = Paths.generate();
        var now = Instant.ofEpochSecond(Generators.integers(1_500_000_000, 1_900_000_000).next());
        var root = files(paths.inside());
        var first = signedFiles(remote.repository(), StoreReferences.MAIN, now, key, root);
        signedFiles(remote.repository(), StoreReferences.MAIN, now.plusSeconds(60), key,
                with(root, paths.directory() + word(), word()), first);

        assertEquals(List.of(), verify(remote, StoreReferences.MAIN, allowed(line(paths.restricted(), key))),
                "every change lies under the paths");
    }

    @Test
    @DisplayName("GDR-STORE-26: a restricted key also changing a file outside its paths is OUTSIDE_PATHS")
    void restrictedOutsidePaths(@Remote LocalRemote remote) throws Exception {
        var key = TestKeys.ed25519();
        var paths = Paths.generate();
        var now = Instant.ofEpochSecond(Generators.integers(1_500_000_000, 1_900_000_000).next());
        var root = files(paths.inside());
        var first = signedFiles(remote.repository(), StoreReferences.MAIN, now, key, root);
        var outside = signedFiles(remote.repository(), StoreReferences.MAIN, now.plusSeconds(60), key,
                with(with(root, paths.inside(), word()), paths.outside(), word()), first);

        assertAll(
                () -> assertEquals(List.of(unverified(outside, Reason.OUTSIDE_PATHS)),
                        verify(remote, StoreReferences.MAIN, allowed(line(paths.restricted(), key))),
                        "the commit that changed a file outside"),
                () -> assertEquals(List.of(), verify(remote, StoreReferences.MAIN, allowed(line("", key))),
                        "an unrestricted key verifies both"));
    }

    @Test
    @DisplayName("GDR-STORE-26: a root commit changes every file it holds")
    void rootCommitCountsEveryFile(@Remote LocalRemote remote) throws Exception {
        var key = TestKeys.ed25519();
        var paths = Paths.generate();
        var now = Instant.ofEpochSecond(Generators.integers(1_500_000_000, 1_900_000_000).next());
        var root = signedFiles(remote.repository(), StoreReferences.MAIN, now, key,
                files(paths.inside(), paths.other()));
        var signers = allowed(line(paths.restricted(), key));

        try (RevWalk walk = SignatureVerification.walk(remote.repository())) {
            var check = SignatureVerification.check(walk, root, signers);

            assertAll(
                    () -> assertEquals(Reason.OUTSIDE_PATHS, check.reason(), "the file outside the paths"),
                    () -> assertEquals(List.of(paths.other()), check.outsidePaths(), "only the file outside"),
                    () -> assertFalse(check.toString().contains(paths.other()), "the rendering names no path"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-26: a rename changes both names, so moving a file into the paths is OUTSIDE_PATHS")
    void renameCountsBothNames(@Remote LocalRemote remote) throws Exception {
        var key = TestKeys.ed25519();
        var unrestricted = TestKeys.ed25519();
        var paths = Paths.generate();
        var now = Instant.ofEpochSecond(Generators.integers(1_500_000_000, 1_900_000_000).next());
        var content = word();
        var base = signedFiles(remote.repository(), StoreReferences.MAIN, now, unrestricted,
                Map.of(paths.outside(), content));
        var renamed = signedFiles(remote.repository(), StoreReferences.MAIN, now.plusSeconds(60), key,
                Map.of(paths.inside(), content), base);
        var signers = allowed(line(paths.restricted(), key), line("", unrestricted));

        try (RevWalk walk = SignatureVerification.walk(remote.repository())) {
            assertAll(
                    () -> assertEquals(Set.of(paths.outside(), paths.inside()),
                            Set.copyOf(SignatureVerification.changedPaths(walk.getObjectReader(),
                                    walk.parseCommit(renamed))), "both names of the rename"),
                    () -> assertEquals(List.of(unverified(renamed, Reason.OUTSIDE_PATHS)),
                            verify(remote, StoreReferences.MAIN, signers), "the old name lies outside"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-26: a merge changes what differs from either parent")
    void mergeCountsEitherParent(@Remote LocalRemote remote) throws Exception {
        var key = TestKeys.ed25519();
        var unrestricted = TestKeys.ed25519();
        var paths = Paths.generate();
        var now = Instant.ofEpochSecond(Generators.integers(1_500_000_000, 1_900_000_000).next());
        var baseFiles = files(paths.inside(), paths.outside());
        var base = signedFiles(remote.repository(), "refs/heads/" + word(), now, unrestricted, baseFiles);
        var outsideFiles = with(baseFiles, paths.other(), word());
        var outsideBranch = signedFiles(remote.repository(), "refs/heads/" + word(), now.plusSeconds(60),
                unrestricted, outsideFiles, base);
        var insideContent = word();
        var insideBranch = signedFiles(remote.repository(), "refs/heads/" + word(), now.plusSeconds(120), key,
                with(baseFiles, paths.inside(), insideContent), base);
        var offending = signedFiles(remote.repository(), "refs/heads/offending", now.plusSeconds(180), key,
                with(outsideFiles, paths.inside(), insideContent), insideBranch, outsideBranch);
        var clean = signedFiles(remote.repository(), "refs/heads/clean", now.plusSeconds(180), key,
                with(baseFiles, paths.inside(), insideContent), insideBranch, base);
        var signers = allowed(line(paths.restricted(), key), line("", unrestricted));

        assertAll(
                () -> assertEquals(List.of(unverified(offending, Reason.OUTSIDE_PATHS)),
                        verify(remote, "refs/heads/offending", signers),
                        "against the first parent the merge brings in the file outside"),
                () -> assertEquals(List.of(), verify(remote, "refs/heads/clean", signers),
                        "a merge that differs from its parents only under the paths"));
    }

    @Test
    @DisplayName("GDR-STORE-26: an expired restricted key stays OUTSIDE_VALIDITY, also for a change outside its paths")
    void expiredRestrictedKey(@Remote LocalRemote remote) throws Exception {
        var key = TestKeys.ed25519();
        var paths = Paths.generate();
        var now = Instant.ofEpochSecond(Generators.integers(1_500_000_000, 1_900_000_000).next());
        var root = signedFiles(remote.repository(), StoreReferences.MAIN, now, key, files(paths.other()));
        var dayBefore = TIMESTAMP.format(now.minus(Duration.ofDays(1)));

        assertEquals(List.of(unverified(root, Reason.OUTSIDE_VALIDITY)), verify(remote, StoreReferences.MAIN,
                allowed(line("valid-before=\"" + dayBefore + "\"," + paths.restricted(), key))),
                "the validity is checked before the paths");
    }

    /**
     * A repository that makes a commit shallow when the walk opens its reader: after the verification has read the
     * shallow commits and before the walk parses the start commit, which reads the boundary itself.
     */
    private static final class BoundaryAddedOnWalk extends FileRepository {

        private final ObjectId boundary;

        private boolean added;

        BoundaryAddedOnWalk(File gitDir, ObjectId boundary) throws IOException {
            super(gitDir);
            this.boundary = boundary;
        }

        @Override
        public ObjectReader newObjectReader() {
            if (!added) {
                added = true;
                try {
                    getObjectDatabase().setShallowCommits(Set.of(boundary));
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            }
            return super.newObjectReader();
        }
    }
}
