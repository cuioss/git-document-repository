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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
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
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.DeflaterOutputStream;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.core.JGitRepositoryOperations;
import de.cuioss.git.document.core.ReferenceListingException;
import de.cuioss.git.document.core.RemotePolicy;
import de.cuioss.git.document.store.DocumentCollection.Kind;
import de.cuioss.git.document.testing.GitGenerators;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.MalformedObjects;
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
import org.eclipse.jgit.lib.ObjectReader;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.RefUpdate;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.lib.TagBuilder;
import org.eclipse.jgit.lib.TreeFormatter;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider;
import org.eclipse.jgit.treewalk.TreeWalk;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The hold of the clone's branches before a commit outside the paths of its key (GDR-STORE-26), through
 * {@link StoreWriter} against a {@code git-testing} local remote: a branch whose newest commit is signed by a key
 * restricted to a directory and changes a file outside it is held at the commit before, on open and on fetch; the clone
 * and an index over it read that commit, a save and a finalize onto the branch are {@code REFUSED} naming the
 * offending commit while a draft is still written; with the writer's own key restricted to paths, a save and a finalize
 * outside them are {@code REFUSED} and push nothing, inside them they succeed; an unsigned commit or one of an unknown
 * key is not held; a commit of an unrestricted key that restores the files releases the hold, an unsigned revert does
 * not; an offending merge is restored by the content of the clean three-way merge of its parents; without
 * {@code signing.allowed-signers} nothing is checked, and an unreadable configured file ends open and fetch with its
 * result. No log record names a key, a principal or a path. While a key is restricted, a commit above
 * {@link ExplicitSave#BLOB_LIMIT} holds its branch whoever signed it, unless it changes no file, is restored by the same
 * rule, is read by its header only, and is not pushed by the store itself; without a restricted key nothing changes.
 * <p>
 * Principals, paths and contents are generated; the configuration keys, the reference layout, the outcomes and the
 * details are the specified vocabulary and kept as literals.
 */
@EnableGeneratorController
@EnableTestLogger
@DisplayName("BranchHold (GDR-STORE-26)")
class BranchHoldTest {

    private static final Attestation ATTESTATION = Attestation.empty();

    @TempDir
    Path temp;

    private final TestPersonDirectory persons = new TestPersonDirectory();

    private static String word() {
        return Generators.strings("abcdefghijklmnopqrstuvwxyz", 8, 16).next();
    }

    private static <V> V value(StoreResult<V> result) {
        assertTrue(result.isOk(), () -> "accepted: " + result.detail());
        return Objects.requireNonNull(result.value(), "a success carries its value");
    }

    /** The keys of a fixture: one restricted to a directory, one for every path, and the writer's own. */
    record Keys(TestKeys.Ed25519 restricted, TestKeys.Ed25519 unrestricted, TestKeys.Source writer,
    String restrictedPrincipal, String unrestrictedPrincipal) {

        static Keys generate() {
            return new Keys(TestKeys.ed25519(), TestKeys.ed25519(), TestKeys.ed25519().source(),
                    word() + "@example.org", word() + "@example.org");
        }

        /** The lines of an allowed-signers file: the restricted key with {@code paths}, the others without. */
        List<String> lines(Paths paths) {
            return List.of(restrictedPrincipal + " " + paths.restricted() + " " + restricted.publicKeyLine(),
                    unrestrictedPrincipal + " " + unrestricted.publicKeyLine(),
                    word() + "@example.org " + writer.key().publicKeyLine());
        }
    }

    /** The files of a fixture: a path inside the restricted directory, one outside and another one outside. */
    record Paths(String directory, String inside, String outside, String other) {

        static Paths generate() {
            var texts = GitGenerators.distinctTexts();
            var directory = texts.next() + "/";
            return new Paths(directory, directory + texts.next(), texts.next() + "/" + texts.next(), texts.next());
        }

        String restricted() {
            return "paths=\"" + directory + "\"";
        }
    }

    private Path signersFile(List<String> lines) throws IOException {
        var file = temp.resolve(word() + ".allowed");
        Files.writeString(file, String.join("\n", lines) + "\n");
        return file;
    }

    static StoreConfiguration configuration(@Nullable Path allowedSigners) {
        Map<String, Object> tree = new LinkedHashMap<>();
        tree.put("save", Map.of("max-attempts", 3));
        tree.put("drafts", Map.of("expiry", Period.ofDays(30).toString()));
        tree.put("fetch", Map.of("interval", Duration.ofMinutes(5).toString()));
        Map<String, Object> signing = new LinkedHashMap<>();
        signing.put("key", word());
        if (allowedSigners != null) {
            signing.put("allowed-signers", allowedSigners.toString());
        }
        tree.put("signing", signing);
        return value(StoreConfiguration.from(tree, RemotePolicy.localOnly()));
    }

    private StoreResult<StoreWriter> open(LocalRemote remote, Keys keys, @Nullable Path allowedSigners) {
        return open(remote, keys, allowedSigners, temp.resolve(word() + ".git"));
    }

    private StoreResult<StoreWriter> open(LocalRemote remote, Keys keys, @Nullable Path allowedSigners, Path gitDir) {
        return open(remote, keys, allowedSigners, gitDir, word());
    }

    private StoreResult<StoreWriter> open(LocalRemote remote, Keys keys, @Nullable Path allowedSigners, Path gitDir,
            String committer) {
        var now = Instant.ofEpochSecond(Generators.integers(1_500_000_000, 1_900_000_000).next());
        return StoreWriter.open(new StoreRepository(word(), remote.uri().toString(), word(), null),
                gitDir,
                new TechnicalUser(committer, null, new UsernamePasswordCredentialsProvider(word(), word())),
                configuration(allowedSigners), List.of(), new StoreProviders(keys.writer(), persons, null),
                new JGitRepositoryOperations(RemotePolicy.localOnly()), Clock.fixed(now, ZoneOffset.UTC));
    }

    /**
     * Writes a commit with the given files onto a reference, signed by the key as Git signs it, or unsigned without a
     * key.
     */
    static ObjectId commit(Repository repository, String ref, TestKeys.@Nullable Ed25519 key,
            Map<String, String> files, ObjectId... parents) throws IOException {
        return commit(repository, ref,
                Instant.ofEpochSecond(Generators.integers(1_500_000_000, 1_900_000_000).next()), key, files, parents);
    }

    /** The same commit at a given committer time. */
    static ObjectId commit(Repository repository, String ref, Instant when, TestKeys.@Nullable Ed25519 key,
            Map<String, String> files, ObjectId... parents) throws IOException {
        return commitTree(repository, ref, when, key, tree(repository, files, new byte[0], null), parents);
    }

    /** A message that alone puts a commit above {@link ExplicitSave#BLOB_LIMIT}. */
    private static String oversizedMessage() {
        return "x".repeat(ExplicitSave.BLOB_LIMIT + 1);
    }

    /** The same commit with a message above {@link ExplicitSave#BLOB_LIMIT}. */
    static ObjectId oversized(Repository repository, String ref, TestKeys.@Nullable Ed25519 key,
            Map<String, String> files, ObjectId... parents) throws IOException {
        return commitTree(repository, ref,
                Instant.ofEpochSecond(Generators.integers(1_500_000_000, 1_900_000_000).next()), key,
                tree(repository, files, new byte[0], null), oversizedMessage(), parents);
    }

    /**
     * Writes a loose commit that declares a size above {@link ExplicitSave#BLOB_LIMIT} and stores a short one, so a
     * reader that loads it whole fails and one that streams it reads its header.
     */
    private static ObjectId unloadable(Repository repository, ObjectId tree, ObjectId parent)
            throws IOException, NoSuchAlgorithmException {
        String ident = word() + " <> " + Generators.integers(1_500_000_000, 1_900_000_000).next() + " +0000";
        byte[] object = ("commit " + (ExplicitSave.BLOB_LIMIT + 1) + "\0tree " + tree.name() + "\nparent "
                + parent.name() + "\nauthor " + ident + "\ncommitter " + ident + "\n\n" + word().repeat(64))
                .getBytes(StandardCharsets.US_ASCII);
        ObjectId id = ObjectId.fromRaw(MessageDigest.getInstance("SHA-1").digest(object));
        Path file = repository.getDirectory().toPath().resolve("objects").resolve(id.name().substring(0, 2))
                .resolve(id.name().substring(2));
        Files.createDirectories(file.getParent());
        try (var deflater = new DeflaterOutputStream(Files.newOutputStream(file))) {
            deflater.write(object);
        }
        return id;
    }

    /** Writes a commit of a tree at a random time onto a reference, signed by the key or unsigned without one. */
    static ObjectId commitTree(Repository repository, String ref, TestKeys.@Nullable Ed25519 key, ObjectId tree,
            ObjectId... parents) throws IOException {
        return commitTree(repository, ref,
                Instant.ofEpochSecond(Generators.integers(1_500_000_000, 1_900_000_000).next()), key, tree, parents);
    }

    private static ObjectId commitTree(Repository repository, String ref, Instant when,
            TestKeys.@Nullable Ed25519 key, ObjectId tree, ObjectId... parents) throws IOException {
        return commitTree(repository, ref, when, key, tree, word(), parents);
    }

    private static ObjectId commitTree(Repository repository, String ref, Instant when,
            TestKeys.@Nullable Ed25519 key, ObjectId tree, String message, ObjectId... parents) throws IOException {
        var commit = new CommitBuilder();
        var ident = new PersonIdent(word(), "", when, ZoneOffset.UTC);
        commit.setTreeId(tree);
        commit.setParentIds(parents);
        commit.setAuthor(ident);
        commit.setCommitter(ident);
        commit.setMessage(message);
        return write(repository, ref, key, commit.build());
    }

    /** Writes a raw commit onto a reference, forcing it, signed by the key or unsigned without one. */
    static ObjectId write(Repository repository, String ref, TestKeys.@Nullable Ed25519 key, byte[] payload)
            throws IOException {
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            var id = inserter.insert(Constants.OBJ_COMMIT, key == null ? payload : withSignature(payload, key));
            inserter.flush();
            RefUpdate update = repository.updateRef(ref);
            update.setNewObjectId(id);
            update.setForceUpdate(true);
            var result = update.update();
            assertTrue(result == RefUpdate.Result.NEW || result == RefUpdate.Result.FORCED
                    || result == RefUpdate.Result.FAST_FORWARD, () -> "the fixture reference is written: " + result);
            return id;
        }
    }

    /** Writes a tree with one file of a name JGit refuses in an index, as a push can carry it. */
    private static ObjectId refusedTree(Repository repository) throws IOException {
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            var tree = new TreeFormatter();
            tree.append("git~1", FileMode.REGULAR_FILE,
                    inserter.insert(Constants.OBJ_BLOB, word().getBytes(StandardCharsets.UTF_8)));
            var id = inserter.insert(tree);
            inserter.flush();
            return id;
        }
    }

    /**
     * Writes the tree of the given files and, unless its content is {@code null}, of one more file whose name is given
     * as bytes, which need not be UTF-8.
     */
    private static ObjectId tree(Repository repository, Map<String, String> files, byte[] name,
            @Nullable String content) throws IOException {
        Map<byte[], String> entries = new LinkedHashMap<>();
        files.forEach((path, text) -> entries.put(path.getBytes(StandardCharsets.UTF_8), text));
        if (content != null) {
            entries.put(name, content);
        }
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            DirCache index = DirCache.newInCore();
            DirCacheBuilder builder = index.builder();
            for (var file : entries.entrySet()) {
                var entry = new DirCacheEntry(file.getKey());
                entry.setFileMode(FileMode.REGULAR_FILE);
                entry.setObjectId(inserter.insert(Constants.OBJ_BLOB, file.getValue().getBytes(StandardCharsets.UTF_8)));
                builder.add(entry);
            }
            builder.finish();
            var tree = index.writeTree(inserter);
            inserter.flush();
            return tree;
        }
    }

    /**
     * The tree of a commit with one more file of an empty name, written as raw bytes: JGit's index and tree formatter
     * refuse to write it.
     */
    private static ObjectId withEmptyName(Repository repository, ObjectId commit) throws IOException {
        try (ObjectInserter inserter = repository.newObjectInserter();
             ObjectReader reader = repository.newObjectReader()) {
            var raw = new ByteArrayOutputStream();
            var blob = inserter.insert(Constants.OBJ_BLOB, word().getBytes(StandardCharsets.UTF_8));
            raw.write("100644 \0".getBytes(StandardCharsets.UTF_8));
            blob.copyRawTo(raw);
            raw.write(reader.open(treeOf(repository, commit), Constants.OBJ_TREE).getBytes());
            var tree = inserter.insert(Constants.OBJ_TREE, raw.toByteArray());
            inserter.flush();
            return tree;
        }
    }

    /** A tree that ends inside the object id of its one entry. */
    static ObjectId truncatedTree(Repository repository) throws IOException {
        byte[] entry = ("100644 " + word() + "\0" + word().substring(0, 8)).getBytes(StandardCharsets.UTF_8);
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            var tree = inserter.insert(Constants.OBJ_TREE, entry);
            inserter.flush();
            return tree;
        }
    }

    private static void delete(Repository repository, String ref) throws IOException {
        RefUpdate update = repository.updateRef(ref);
        update.setForceUpdate(true);
        assertEquals(RefUpdate.Result.FORCED, update.delete(), "the fixture reference is deleted");
    }

    /** A reference no fetch carries, for a commit only a merge reaches. */
    private static String side() {
        return "refs/side/" + word();
    }

    private static List<StoreWriter.HeldBranch> heldMain(ObjectId held, ObjectId offending) {
        return List.of(new StoreWriter.HeldBranch(StoreReferences.MAIN, held.name(), offending.name()));
    }

    /** The raw commit with the {@code gpgsig} header of an SSH signature of the payload in the namespace git. */
    private static byte[] withSignature(byte[] payload, TestKeys.Ed25519 key) {
        byte[] signature = key.sign(SshSignatures.signedData(SshSignatures.NAMESPACE_GIT, payload));
        String armored = SshSignatures.encode(key.publicKeyBlob(), SshSignatures.NAMESPACE_GIT, signature);
        String header = "gpgsig " + String.join("\n ", armored.strip().split("\n")) + "\n";
        String text = new String(payload, StandardCharsets.UTF_8);
        int end = text.indexOf("\n\n");
        return (text.substring(0, end + 1) + header + text.substring(end + 1)).getBytes(StandardCharsets.UTF_8);
    }

    static Map<String, String> files(Map<String, String> files, String path, String content) {
        Map<String, String> changed = new LinkedHashMap<>(files);
        changed.put(path, content);
        return changed;
    }

    static @Nullable ObjectId tip(Repository repository, String ref) throws IOException {
        Ref found = repository.exactRef(ref);
        return found == null ? null : found.getObjectId();
    }

    /** The history of {@code main}: a root of the unrestricted key, then two commits of the restricted key. */
    private record History(Map<String, String> root, ObjectId first, Map<String, String> inside, ObjectId second) {
    }

    private static History history(Repository remote, Keys keys, Paths paths) throws IOException {
        Map<String, String> root = new LinkedHashMap<>();
        root.put(paths.inside(), word());
        root.put(paths.outside(), word());
        var first = commit(remote, StoreReferences.MAIN, keys.unrestricted(), root);
        var inside = files(root, paths.inside(), word());
        var second = commit(remote, StoreReferences.MAIN, keys.restricted(), inside, first);
        return new History(root, first, inside, second);
    }

    /** Every log record captured so far, its message and parameters, one per line. */
    private static String logged() {
        var logged = new StringBuilder();
        for (var logRecord : List.copyOf(TestLoggerFactory.getTestHandler().getRecords())) {
            logged.append(logRecord.getMessage()).append('\n');
            if (logRecord.getParameters() != null) {
                for (Object parameter : logRecord.getParameters()) {
                    logged.append(parameter).append('\n');
                }
            }
        }
        return logged.toString();
    }

    @Test
    @DisplayName("GDR-STORE-26: open and fetch hold main, and the index over it, at the commit before the one outside the paths of its key")
    void heldOnOpenAndFetch(@Remote LocalRemote remote) throws Exception {
        var keys = Keys.generate();
        var paths = Paths.generate();
        var history = history(remote.repository(), keys, paths);
        var third = commit(remote.repository(), StoreReferences.MAIN, keys.restricted(),
                files(history.inside(), paths.outside(), word()), history.second());
        var expected = new StoreWriter.HeldBranch(StoreReferences.MAIN, history.second().name(), third.name());
        var held = Optional.of(history.second().name());
        IndexContributor<String> contributor = document -> document.key().id();
        var collection = value(DocumentCollection.of("c" + word(), Kind.MAIN));

        try (var writer = value(open(remote, keys, signersFile(keys.lines(paths))));
             var index = value(StoreIndex.open(writer, Map.of(collection, contributor)))) {
            var opened = writer.heldBranches();
            var openedTip = tip(writer.repository(), StoreReferences.MAIN);
            var openedIndex = index.commitId(StoreReferences.MAIN);
            var fetched = value(writer.fetch());
            var text = logged();

            assertAll(
                    () -> assertEquals(List.of(expected), opened, "open holds main before the third commit"),
                    () -> assertEquals(history.second(), openedTip, "after open the clone reads the second commit"),
                    () -> assertEquals(held, openedIndex, "after open the index reads the second commit"),
                    () -> assertEquals(List.of(expected), writer.heldBranches(), "the fetch keeps the hold"),
                    () -> assertEquals(List.of(), fetched, "the fetch moved no branch of the clone"),
                    () -> assertEquals(history.second(), tip(writer.repository(), StoreReferences.MAIN),
                            "after the fetch the clone reads the second commit"),
                    () -> assertEquals(held, index.commitId(StoreReferences.MAIN),
                            "after the fetch the index reads the second commit"),
                    () -> assertEquals(third, tip(writer.repository(), StoreReferences.FETCHED_HEADS + "main"),
                            "the fetched tip is kept apart"),
                    () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                            GitStoreLogMessages.WARN.BRANCH_HELD.resolveIdentifierString()),
                    () -> assertFalse(text.contains(paths.directory()) || text.contains(paths.outside()),
                            "no record names a path"),
                    () -> assertFalse(text.contains(keys.restrictedPrincipal())
                            || text.contains(keys.unrestrictedPrincipal()), "no record names a principal"),
                    () -> assertFalse(text.contains(keys.restricted().publicKeyLine()), "no record names a key"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-26: a fetch that brings the commit outside the paths holds the branch and moves nothing")
    void heldOnFetch(@Remote LocalRemote remote) throws Exception {
        var keys = Keys.generate();
        var paths = Paths.generate();
        var history = history(remote.repository(), keys, paths);

        try (var writer = value(open(remote, keys, signersFile(keys.lines(paths))))) {
            var before = writer.heldBranches();
            var third = commit(remote.repository(), StoreReferences.MAIN, keys.restricted(),
                    files(history.inside(), paths.outside(), word()), history.second());

            var fetched = value(writer.fetch());

            assertAll(
                    () -> assertEquals(List.of(), before, "nothing held before"),
                    () -> assertEquals(List.of(new StoreWriter.HeldBranch(StoreReferences.MAIN,
                            history.second().name(), third.name())), writer.heldBranches(), "held after the fetch"),
                    () -> assertFalse(fetched.contains(StoreReferences.MAIN), "main of the clone did not move"),
                    () -> assertEquals(history.second(), tip(writer.repository(), StoreReferences.MAIN),
                            "the clone still reads the second commit"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-26: a save and a finalize onto a held branch are REFUSED, a draft is still written")
    void writesRefused(@Remote LocalRemote remote) throws Exception {
        var keys = Keys.generate();
        var paths = Paths.generate();
        var history = history(remote.repository(), keys, paths);
        var third = commit(remote.repository(), StoreReferences.MAIN, keys.restricted(),
                files(history.inside(), paths.outside(), word()), history.second());
        var mainKey = value(DocumentKey.of(value(DocumentCollection.of("c" + word(), Kind.MAIN)), "R-" + word()));
        var documentKey = value(DocumentKey.of(value(DocumentCollection.of("c" + word(), Kind.PER_DOCUMENT)),
                Ulid.next()));
        commit(remote.repository(), StoreReferences.target(documentKey), keys.unrestricted(),
                files(history.inside(), paths.other(), word()), history.second());
        var author = persons.caller(word() + "P0");

        try (var writer = value(open(remote, keys, signersFile(keys.lines(paths))))) {
            var draft = writer.draft(author, mainKey,
                    List.of(new GitTreeEdit.Put(word(), word().getBytes(StandardCharsets.UTF_8))), word());
            var saved = writer.save(author, ATTESTATION, mainKey, Map.of(), word());
            var finalized = writer.finalizeVersion(author, ATTESTATION, documentKey);

            var notSaved = assertInstanceOf(SaveResult.NotSaved.class, saved, "the save is refused");
            assertAll(
                    () -> assertTrue(draft.isOk(), () -> "the draft is written: " + draft.detail()),
                    () -> assertEquals(StoreOutcome.REFUSED, notSaved.outcome(), "refused"),
                    () -> assertEquals("refs/heads/main: held before " + third.name(), notSaved.reason(),
                            "the detail names the branch and the offending commit"),
                    () -> assertEquals(StoreResult.of(StoreOutcome.REFUSED, "refs/heads/main: held before "
                            + third.name()), finalized, "the finalize is refused while main is held"),
                    () -> assertEquals(third, tip(remote.repository(), StoreReferences.MAIN),
                            "the remote tip is unchanged"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-26: a save and a finalize of a writer key restricted to paths are REFUSED outside them, nothing pushed")
    void ownCommitOutsidePathsRefused(@Remote LocalRemote remote) throws Exception {
        var keys = Keys.generate();
        var paths = Paths.generate();
        var history = history(remote.repository(), keys, paths);
        var mainKey = value(DocumentKey.of(value(DocumentCollection.of("c" + word(), Kind.MAIN)), "R-" + word()));
        var documentKey = value(DocumentKey.of(value(DocumentCollection.of("c" + word(), Kind.PER_DOCUMENT)),
                Ulid.next()));
        var working = commit(remote.repository(), StoreReferences.target(documentKey), keys.unrestricted(),
                files(history.inside(), InputFixture.below(documentKey, word()), word()), history.second());
        var author = persons.caller(word() + "P0");
        var refused = "refs/heads/main: outside the paths of its key or above 16 MiB, not pushed";

        try (var writer = value(open(remote, keys, signersFile(writerRestricted(keys, paths))))) {
            var draft = writer.draft(author, mainKey,
                    List.of(new GitTreeEdit.Put(paths.outside(), word().getBytes(StandardCharsets.UTF_8))), word());
            var saved = writer.save(author, ATTESTATION, mainKey, Map.of(), word());
            var finalized = writer.finalizeVersion(author, ATTESTATION, documentKey);
            var clone = writer.repository();

            var notSaved = assertInstanceOf(SaveResult.NotSaved.class, saved, "the save is refused");
            assertAll(
                    () -> assertTrue(draft.isOk(), () -> "the draft is written: " + draft.detail()),
                    () -> assertEquals(StoreOutcome.REFUSED, notSaved.outcome(), "refused"),
                    () -> assertEquals(refused, notSaved.reason(), "the detail names the target branch only"),
                    () -> assertEquals(StoreResult.of(StoreOutcome.REFUSED, refused), finalized,
                            "the finalize is refused"),
                    () -> assertEquals(history.second(), tip(remote.repository(), StoreReferences.MAIN),
                            "the remote tip is unchanged"),
                    () -> assertEquals(working, tip(remote.repository(), StoreReferences.target(documentKey)),
                            "the remote working branch is unchanged"),
                    () -> assertNull(tip(remote.repository(), StoreReferences.version(documentKey, 1)),
                            "no version reference is pushed"),
                    () -> assertEquals(history.second(), tip(clone, StoreReferences.MAIN),
                            "the clone's main stays"),
                    () -> assertEquals(history.second(), tip(clone, StoreReferences.FETCHED_HEADS + "main"),
                            "the fetched main stays"),
                    () -> assertNull(tip(clone, StoreReferences.version(documentKey, 1)),
                            "no local version reference is left"),
                    () -> assertFalse(clone.getRefDatabase().getRefsByPrefix(StoreReferences.DRAFTS).isEmpty(),
                            "the draft is kept"),
                    () -> assertEquals(List.of(), writer.heldBranches(), "nothing is held"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-26: a save and a finalize of a writer key restricted to paths succeed inside them")
    void ownCommitInsidePathsPushed(@Remote LocalRemote remote) throws Exception {
        var keys = Keys.generate();
        var mainKey = value(DocumentKey.of(value(DocumentCollection.of("c" + word(), Kind.MAIN)), "R-" + word()));
        var documentKey = value(DocumentKey.of(value(DocumentCollection.of("c" + word(), Kind.PER_DOCUMENT)),
                Ulid.next()));
        var texts = GitGenerators.distinctTexts();
        // the directory the key of the store is restricted to is that of the document
        var directory = InputFixture.below(documentKey, "");
        var paths = new Paths(directory, directory + texts.next(), texts.next() + "/" + texts.next(), texts.next());
        var history = history(remote.repository(), keys, paths);
        commit(remote.repository(), StoreReferences.target(documentKey), keys.unrestricted(),
                files(history.inside(), paths.directory() + texts.next(), word()), history.second());
        var author = persons.caller(word() + "P0");

        try (var writer = value(open(remote, keys, signersFile(writerRestricted(keys, paths))))) {
            value(writer.draft(author, mainKey, List.of(new GitTreeEdit.Put(paths.directory() + texts.next(),
                    word().getBytes(StandardCharsets.UTF_8))), word()));
            var saved = writer.save(author, ATTESTATION, mainKey, Map.of(), word());
            var finalized = writer.finalizeVersion(author, ATTESTATION, documentKey);

            var commit = assertInstanceOf(SaveResult.Saved.class, saved, () -> "the save is pushed: " + saved);
            var version = value(finalized);
            assertAll(
                    () -> assertEquals(commit.commitId(), remote.repository().resolve(version.commitId() + "^1").name(),
                            "the version commit merges onto the saved commit"),
                    () -> assertEquals(ObjectId.fromString(version.commitId()),
                            tip(remote.repository(), StoreReferences.MAIN), "the remote main holds the version"),
                    () -> assertEquals(List.of(), writer.heldBranches(), "nothing is held"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-26: a commit checked before the push against another signers list is checked again by the next hold")
    void recheckedAfterAPushCheckedWithAnotherList(@Remote LocalRemote remote) throws Exception {
        var keys = Keys.generate();
        var paths = Paths.generate();
        var history = history(remote.repository(), keys, paths);
        var mainKey = value(DocumentKey.of(value(DocumentCollection.of("c" + word(), Kind.MAIN)), "R-" + word()));
        var author = persons.caller(word() + "P0");
        var strict = writerRestricted(keys, paths);
        var file = signersFile(strict);
        var looser = keys.unrestrictedPrincipal() + " " + keys.writer().key().publicKeyLine() + "\n";

        try (var writer = value(open(remote, keys, file))) {
            value(writer.draft(author, mainKey,
                    List.of(new GitTreeEdit.Put(paths.outside(), word().getBytes(StandardCharsets.UTF_8))), word()));
            // the step runs after the hold of the attempt and before the check of the written commit
            var saved = writer.save(author, ATTESTATION, mainKey, Map.of(), word(), attempt -> {
                try {
                    Files.writeString(file, looser);
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
                return new SaveStep.Edits(List.of());
            });
            var commit = assertInstanceOf(SaveResult.Saved.class, saved, () -> "the save is pushed: " + saved);
            Files.writeString(file, String.join("\n", strict) + "\n");

            value(writer.fetch());

            assertAll(
                    () -> assertEquals(heldMain(history.second(), ObjectId.fromString(commit.commitId())),
                            writer.heldBranches(), "the pushed commit is held under the first list"),
                    () -> assertEquals(history.second(), tip(writer.repository(), StoreReferences.MAIN),
                            "the clone reads the commit before it"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-26: a save whose signers list changes during the attempt is refused when the new list holds the history it builds on")
    void historyCheckedAgainWhenTheListChangesDuringASave(@Remote LocalRemote remote) throws Exception {
        var keys = Keys.generate();
        var paths = Paths.generate();
        var history = history(remote.repository(), keys, paths);
        var third = commit(remote.repository(), StoreReferences.MAIN, keys.restricted(),
                files(history.inside(), paths.outside(), word()), history.second());
        var mainKey = value(DocumentKey.of(value(DocumentCollection.of("c" + word(), Kind.MAIN)), "R-" + word()));
        var author = persons.caller(word() + "P0");
        // every key listed without paths: nothing is held, and main of the clone reads the third commit
        var lenient = List.of(keys.restrictedPrincipal() + " " + keys.restricted().publicKeyLine(),
                keys.unrestrictedPrincipal() + " " + keys.unrestricted().publicKeyLine(),
                word() + "@example.org " + keys.writer().key().publicKeyLine());
        var file = signersFile(lenient);
        var strict = keys.lines(paths);

        try (var writer = value(open(remote, keys, file))) {
            var opened = tip(writer.repository(), StoreReferences.MAIN);
            value(writer.draft(author, mainKey,
                    List.of(new GitTreeEdit.Put(paths.other(), word().getBytes(StandardCharsets.UTF_8))), word()));
            // the step runs after the hold of the attempt and before the check of the written commit
            var saved = writer.save(author, ATTESTATION, mainKey, Map.of(), word(), attempt -> {
                try {
                    Files.writeString(file, String.join("\n", strict) + "\n");
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
                return new SaveStep.Edits(List.of());
            });

            var notSaved = assertInstanceOf(SaveResult.NotSaved.class, saved, () -> "the save is refused: " + saved);
            assertAll(
                    () -> assertEquals(third, opened, "nothing was held under the first list"),
                    () -> assertEquals(StoreOutcome.REFUSED, notSaved.outcome(), "refused"),
                    () -> assertEquals(StoreReferences.MAIN + BranchHold.HELD_BEFORE + third.name(),
                            notSaved.reason(), "the detail names the branch and the commit the new list holds"),
                    () -> assertEquals(third, tip(remote.repository(), StoreReferences.MAIN),
                            "nothing is pushed"),
                    () -> assertFalse(writer.repository().getRefDatabase().getRefsByPrefix(StoreReferences.DRAFTS)
                            .isEmpty(), "the draft is kept"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-26: a tip another writer of the clone moved the branch to is checked with its history")
    void tipMovedByAnotherWriterCheckedAgain(@Remote LocalRemote remote) throws Exception {
        var keys = Keys.generate();
        var paths = Paths.generate();
        var history = history(remote.repository(), keys, paths);
        var gitDir = temp.resolve(word() + ".git");

        try (var writer = value(open(remote, keys, signersFile(keys.lines(paths)), gitDir))) {
            var before = writer.heldBranches();
            var third = commit(remote.repository(), StoreReferences.MAIN, keys.restricted(),
                    files(history.inside(), paths.outside(), word()), history.second());
            List<StoreWriter.HeldBranch> held;
            // a writer of the same clone that checks nothing reads main on to the third commit
            try (var other = value(open(remote, keys, null, gitDir))) {
                value(other.fetch());
                held = other.heldBranches();
            }
            var movedByTheOther = tip(writer.repository(), StoreReferences.MAIN);

            value(writer.fetch());

            assertAll(
                    () -> assertEquals(List.of(), before, "nothing held before"),
                    () -> assertEquals(List.of(), held, "the other writer holds nothing"),
                    () -> assertEquals(third, movedByTheOther, "the other writer moved main"),
                    () -> assertEquals(heldMain(history.second(), third), writer.heldBranches(),
                            "the first writer checks the moved tip and holds main"),
                    () -> assertEquals(history.second(), tip(writer.repository(), StoreReferences.MAIN),
                            "the clone reads the second commit again"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-26: a move a fetch emits late reaches no listener once a later hold held the branch before it")
    void lateEmissionDeliversNoHeldCommit(@Remote LocalRemote remote) throws Exception {
        var keys = Keys.generate();
        var paths = Paths.generate();
        var history = history(remote.repository(), keys, paths);
        // a branch whose update the fetch emits before the one of main, its name sorting first
        var side = "refs/heads/a" + word();
        commit(remote.repository(), side, keys.unrestricted(), history.root(), history.first());
        var lenient = List.of(keys.restrictedPrincipal() + " " + keys.restricted().publicKeyLine(),
                keys.unrestrictedPrincipal() + " " + keys.unrestricted().publicKeyLine(),
                word() + "@example.org " + keys.writer().key().publicKeyLine());
        var file = signersFile(lenient);
        List<String> delivered = new CopyOnWriteArrayList<>();
        var entered = new CountDownLatch(1);
        var resume = new CountDownLatch(1);
        CommitListener blocking = (branch, commitId) -> {
            entered.countDown();
            try {
                assertTrue(resume.await(30, TimeUnit.SECONDS), "resumed");
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(e);
            }
        };

        // the listener of the other branch subscribes first, so a dispatch calls it before the listener of main
        try (var writer = value(open(remote, keys, file));
             var _ = writer.subscribe(side, blocking);
             var _ = writer.subscribe(StoreReferences.MAIN, (branch, commitId) -> delivered.add(commitId))) {
            var third = commit(remote.repository(), StoreReferences.MAIN, keys.restricted(),
                    files(history.inside(), paths.outside(), word()), history.second());
            commit(remote.repository(), side, keys.unrestricted(), files(history.root(), paths.other(), word()),
                    history.first());
            // the first fetch moves main to the third commit and stops in the listener of the other branch, after it
            // released its locks and before the update of main reached the listener of main
            var late = CompletableFuture.supplyAsync(writer::fetch);
            assertTrue(entered.await(30, TimeUnit.SECONDS), "the first fetch emits");
            Files.writeString(file, String.join("\n", keys.lines(paths)) + "\n");
            value(writer.fetch());
            var heldBeforeTheLateEmission = writer.heldBranches();
            resume.countDown();
            value(late.get(30, TimeUnit.SECONDS));

            assertAll(
                    () -> assertEquals(heldMain(history.second(), third), heldBeforeTheLateEmission,
                            "the second fetch holds main"),
                    () -> assertEquals(history.second(), tip(writer.repository(), StoreReferences.MAIN),
                            "the clone reads the second commit"),
                    () -> assertEquals(List.of(), delivered, "the listener of main gets no held commit"));
        }
    }

    @ParameterizedTest(name = "finalize: {0}")
    @ValueSource(booleans = {true, false})
    @DisplayName("GDR-STORE-26: an accepted push whose fetched reference cannot be written stays the branch tip, also after a reopen")
    void acceptedPushKeptWhenTheFetchedReferenceIsNotWritten(boolean finalize, @Remote LocalRemote remote)
            throws Exception {
        var keys = Keys.generate();
        var paths = Paths.generate();
        var history = history(remote.repository(), keys, paths);
        var mainKey = value(DocumentKey.of(value(DocumentCollection.of("c" + word(), Kind.MAIN)), "R-" + word()));
        var documentKey = value(DocumentKey.of(value(DocumentCollection.of("c" + word(), Kind.PER_DOCUMENT)),
                Ulid.next()));
        commit(remote.repository(), StoreReferences.target(documentKey), keys.unrestricted(),
                files(history.inside(), InputFixture.below(documentKey, word()), word()), history.second());
        var author = persons.caller(word() + "P0");
        var gitDir = temp.resolve(word() + ".git");
        ObjectId pushed;
        Path lock;

        try (var writer = value(open(remote, keys, null, gitDir))) {
            // a lock file of the fetched reference of main makes its write fail with LOCK_FAILURE
            lock = writer.repository().getDirectory().toPath()
                    .resolve(StoreReferences.FETCHED_HEADS + "main.lock");
            Files.createDirectories(lock.getParent());
            Files.createFile(lock);
            if (finalize) {
                pushed = ObjectId.fromString(value(writer.finalizeVersion(author, ATTESTATION, documentKey))
                        .commitId());
            } else {
                value(writer.draft(author, mainKey,
                        List.of(new GitTreeEdit.Put(paths.other(), word().getBytes(StandardCharsets.UTF_8))), word()));
                var saved = writer.save(author, ATTESTATION, mainKey, Map.of(), word());
                pushed = ObjectId.fromString(assertInstanceOf(SaveResult.Saved.class, saved,
                        () -> "the save is pushed: " + saved).commitId());
            }
            assertEquals(pushed, tip(writer.repository(), StoreReferences.MAIN), "the clone's main moved");
        }
        Files.delete(lock);

        try (var reopened = value(open(remote, keys, null, gitDir))) {
            assertAll(
                    () -> assertEquals(pushed, tip(remote.repository(), StoreReferences.MAIN),
                            "the remote accepted the push"),
                    () -> assertEquals(pushed, tip(reopened.repository(), StoreReferences.MAIN),
                            "the reopen keeps the accepted commit"),
                    () -> assertEquals(pushed, tip(reopened.repository(), StoreReferences.FETCHED_HEADS + "main"),
                            "the fetched reference follows it"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-26: the branch moves of another writer's open reach the index of a writer of the same clone")
    void openOfAnotherWriterReachesTheIndex(@Remote LocalRemote remote) throws Exception {
        var keys = Keys.generate();
        var paths = Paths.generate();
        var history = history(remote.repository(), keys, paths);
        var third = commit(remote.repository(), StoreReferences.MAIN, keys.restricted(),
                files(history.inside(), paths.outside(), word()), history.second());
        var lenient = List.of(keys.restrictedPrincipal() + " " + keys.restricted().publicKeyLine(),
                keys.unrestrictedPrincipal() + " " + keys.unrestricted().publicKeyLine(),
                word() + "@example.org " + keys.writer().key().publicKeyLine());
        var file = signersFile(lenient);
        var gitDir = temp.resolve(word() + ".git");
        IndexContributor<String> contributor = document -> document.key().id();
        var collection = value(DocumentCollection.of("c" + word(), Kind.MAIN));

        try (var writer = value(open(remote, keys, file, gitDir));
             var index = value(StoreIndex.open(writer, Map.of(collection, contributor)))) {
            var before = index.commitId(StoreReferences.MAIN);
            // the operator restricts the key; the next writer of the clone holds main back on its open
            Files.writeString(file, String.join("\n", keys.lines(paths)) + "\n");
            List<StoreWriter.HeldBranch> held;
            try (var other = value(open(remote, keys, file, gitDir))) {
                held = other.heldBranches();
            }
            var afterOpen = index.commitId(StoreReferences.MAIN);

            assertAll(
                    () -> assertEquals(Optional.of(third.name()), before, "the index read the third commit"),
                    () -> assertEquals(heldMain(history.second(), third), held, "the other writer holds main"),
                    () -> assertEquals(history.second(), tip(writer.repository(), StoreReferences.MAIN),
                            "the clone's main is held back"),
                    () -> assertEquals(Optional.of(history.second().name()), afterOpen,
                            "the index of the first writer reads the held tip"));
        }
    }

    /** An observer of a writer's events that records the references it was told of and how often it was marked. */
    private static final class Recording implements StoreEvents.Observer {

        private final List<String> moved = new CopyOnWriteArrayList<>();
        private final List<String> invalidated = new CopyOnWriteArrayList<>();
        private final boolean throwing;

        private Recording(boolean throwing) {
            this.throwing = throwing;
        }

        @Override
        public void invalidate() {
            invalidated.add("invalidate");
        }

        @Override
        public void moved(List<StoreEvents.Update> updates) {
            updates.forEach(update -> moved.add(update.ref()));
            if (throwing) {
                throw new IllegalStateException("observer");
            }
        }
    }

    @Test
    @DisplayName("GDR-STORE-26: the branches an open moved before its hold failed reach the other writers of the clone")
    void movesOfAFailedOpenReachTheOtherWriters(@Remote LocalRemote remote) throws Exception {
        var keys = Keys.generate();
        var paths = Paths.generate();
        var history = history(remote.repository(), keys, paths);
        commit(remote.repository(), StoreReferences.MAIN, keys.restricted(),
                files(history.inside(), paths.outside(), word()), history.second());
        // a branch sorting before main, which the hold moves first
        var side = "refs/heads/a" + word();
        var sideBase = commit(remote.repository(), side, keys.unrestricted(), history.root(), history.first());
        commit(remote.repository(), side, keys.restricted(), files(history.root(), paths.outside(), word()),
                sideBase);
        var lenient = List.of(keys.restrictedPrincipal() + " " + keys.restricted().publicKeyLine(),
                keys.unrestrictedPrincipal() + " " + keys.unrestricted().publicKeyLine(),
                word() + "@example.org " + keys.writer().key().publicKeyLine());
        var file = signersFile(lenient);
        var gitDir = temp.resolve(word() + ".git");
        var observer = new Recording(false);

        try (var writer = value(open(remote, keys, file, gitDir))) {
            writer.binaries().storeClone().events().register(observer);
            Files.writeString(file, String.join("\n", keys.lines(paths)) + "\n");
            // a lock file of main makes its move fail after the move of the side branch
            var lock = writer.repository().getDirectory().toPath().resolve(StoreReferences.MAIN + ".lock");
            Files.createFile(lock);
            var failed = open(remote, keys, file, gitDir);
            Files.delete(lock);

            assertAll(
                    () -> assertFalse(failed.isOk(), "the open fails: " + failed),
                    () -> assertTrue(String.valueOf(failed.detail()).endsWith(": the held tip was not moved"),
                            "the hold failed moving main: " + failed.detail()),
                    () -> assertTrue(observer.moved.contains(side),
                            "the other writer is told of the branch the failed open moved: " + observer.moved));
        }
    }

    @Test
    @DisplayName("GDR-STORE-26: an observer that throws on the open of another writer keeps no writer of the clone unmarked")
    void everyWriterIsMarkedBeforeTheFirstIsEmittedTo(@Remote LocalRemote remote) throws Exception {
        var keys = Keys.generate();
        var paths = Paths.generate();
        var history = history(remote.repository(), keys, paths);
        commit(remote.repository(), StoreReferences.MAIN, keys.restricted(),
                files(history.inside(), paths.outside(), word()), history.second());
        var lenient = List.of(keys.restrictedPrincipal() + " " + keys.restricted().publicKeyLine(),
                keys.unrestrictedPrincipal() + " " + keys.unrestricted().publicKeyLine(),
                word() + "@example.org " + keys.writer().key().publicKeyLine());
        var file = signersFile(lenient);
        var gitDir = temp.resolve(word() + ".git");
        var first = new Recording(true);
        var second = new Recording(true);

        try (var one = value(open(remote, keys, file, gitDir));
             var two = value(open(remote, keys, file, gitDir))) {
            one.binaries().storeClone().events().register(first);
            two.binaries().storeClone().events().register(second);
            Files.writeString(file, String.join("\n", keys.lines(paths)) + "\n");
            assertThrows(IllegalStateException.class, () -> open(remote, keys, file, gitDir),
                    "an observer's exception reaches the caller of the open");

            assertAll(
                    () -> assertFalse(first.invalidated.isEmpty(), "the first writer is marked"),
                    () -> assertFalse(second.invalidated.isEmpty(),
                            "the second writer is marked, whichever the exception of the other left uncalled"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-26: a commit whose tree holds a restored file twice restores nothing, one entry of it does")
    void fileHeldTwiceRestoresNothing(@Remote LocalRemote remote) throws Exception {
        var keys = Keys.generate();
        var paths = Paths.generate();
        var repository = remote.repository();
        Map<String, String> base = new LinkedHashMap<>();
        base.put(paths.inside(), word());
        base.put(paths.other(), word());
        var root = commit(repository, StoreReferences.MAIN, keys.unrestricted(), base);
        var offending = commit(repository, StoreReferences.MAIN, keys.restricted(),
                files(base, paths.other(), word()), root);
        byte[] other = paths.other().getBytes(StandardCharsets.UTF_8);
        var restored = entriesOf(repository, treeOf(repository, root)).stream()
                .filter(entry -> Arrays.equals(entry.name(), other)).findFirst().orElseThrow();
        // the offending entry first, the one readers get, the restored one second
        List<RawEntry> twice = new ArrayList<>(entriesOf(repository, treeOf(repository, offending)));
        twice.add(restored);

        try (var writer = value(open(remote, keys, signersFile(keys.lines(paths))))) {
            var rolledBack = writer.heldBranches();
            var duplicate = commitTree(repository, StoreReferences.MAIN, keys.unrestricted(),
                    rawTree(repository, twice), offending);
            value(writer.fetch());
            var afterDuplicate = writer.heldBranches();
            var single = commit(repository, StoreReferences.MAIN, keys.unrestricted(), base, duplicate);

            value(writer.fetch());

            assertAll(
                    () -> assertEquals(heldMain(root, offending), rolledBack, "held before the offending commit"),
                    () -> assertEquals(heldMain(root, offending), afterDuplicate,
                            "the file held twice restores nothing"),
                    () -> assertEquals(List.of(), writer.heldBranches(), "the file held once restores"),
                    () -> assertEquals(single, tip(writer.repository(), StoreReferences.MAIN),
                            "the clone reads on to the restoring commit"));
        }
    }

    /** The lines of an allowed-signers file in which no entry is restricted to paths. */
    private static List<String> unrestrictedOnly(Keys keys) {
        return List.of(keys.unrestrictedPrincipal() + " " + keys.unrestricted().publicKeyLine(),
                word() + "@example.org " + keys.writer().key().publicKeyLine());
    }

    /** Who signed the commit above the read bound. */
    enum Signer {
        NOBODY, UNRESTRICTED, UNKNOWN;

        TestKeys.@Nullable Ed25519 key(Keys keys) {
            return switch (this) {
                case NOBODY -> null;
                case UNRESTRICTED -> keys.unrestricted();
                case UNKNOWN -> TestKeys.ed25519();
            };
        }
    }

    @ParameterizedTest(name = "signed by {0}")
    @EnumSource(Signer.class)
    @DisplayName("GDR-STORE-26: with a restricted key listed, a commit above the read bound holds its branch whoever signed it")
    void oversizedCommitHeld(Signer signer, @Remote LocalRemote remote) throws Exception {
        var keys = Keys.generate();
        var paths = Paths.generate();
        var history = history(remote.repository(), keys, paths);
        var large = oversized(remote.repository(), StoreReferences.MAIN, signer.key(keys),
                files(history.inside(), paths.inside(), word()), history.second());

        try (var writer = value(open(remote, keys, signersFile(keys.lines(paths))))) {
            assertAll(
                    () -> assertEquals(heldMain(history.second(), large), writer.heldBranches(), "held"),
                    () -> assertEquals(history.second(), tip(writer.repository(), StoreReferences.MAIN),
                            "the clone reads the commit before it"));
        }
        try (var writer = value(open(remote, keys, signersFile(unrestrictedOnly(keys))))) {
            assertAll(
                    () -> assertEquals(List.of(), writer.heldBranches(), "not held without a restricted key"),
                    () -> assertEquals(large, tip(writer.repository(), StoreReferences.MAIN), "read up to it"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-26: a commit above the read bound that changes no file holds nothing")
    void oversizedCommitWithoutChangeNotHeld(@Remote LocalRemote remote) throws Exception {
        var keys = Keys.generate();
        var paths = Paths.generate();
        var history = history(remote.repository(), keys, paths);
        var large = oversized(remote.repository(), StoreReferences.MAIN, null, history.inside(), history.second());

        try (var writer = value(open(remote, keys, signersFile(keys.lines(paths))))) {
            assertAll(
                    () -> assertEquals(List.of(), writer.heldBranches(), "not held"),
                    () -> assertEquals(large, tip(writer.repository(), StoreReferences.MAIN), "read up to it"));
        }
    }

    @ParameterizedTest(name = "root commit: {0}")
    @ValueSource(booleans = {false, true})
    @DisplayName("GDR-STORE-26: an unrestricted repair releases the hold of a commit above the read bound, also with a later offense on the file")
    void oversizedCommitReleasedByRepair(boolean rootCommit, @Remote LocalRemote remote) throws Exception {
        var keys = Keys.generate();
        var paths = Paths.generate();
        var repository = remote.repository();
        Map<String, String> base = new LinkedHashMap<>();
        base.put(paths.inside(), word());
        base.put(paths.outside(), word());
        var changed = files(base, paths.outside(), word());
        ObjectId held = rootCommit ? null : commit(repository, StoreReferences.MAIN, keys.unrestricted(), base);
        var large = rootCommit ? oversized(repository, StoreReferences.MAIN, keys.unrestricted(), changed)
                : oversized(repository, StoreReferences.MAIN, keys.unrestricted(), changed, held);
        var later = commit(repository, StoreReferences.MAIN, keys.restricted(),
                files(changed, paths.outside(), word()), large);
        var expected = List.of(new StoreWriter.HeldBranch(StoreReferences.MAIN, held == null ? null : held.name(),
                large.name()));

        try (var writer = value(open(remote, keys, signersFile(keys.lines(paths))))) {
            var before = writer.heldBranches();
            // a root commit counts every file, so its repair removes them all
            var repaired = commit(repository, StoreReferences.MAIN, keys.unrestricted(),
                    rootCommit ? Map.of() : base, later);

            value(writer.fetch());

            assertAll(
                    () -> assertEquals(expected, before, "held before the repair"),
                    () -> assertEquals(List.of(), writer.heldBranches(), "one repair commit releases"),
                    () -> assertEquals(repaired, tip(writer.repository(), StoreReferences.MAIN), "read up to it"));
        }
    }

    @ParameterizedTest(name = "conflicting parents: {0}")
    @ValueSource(booleans = {false, true})
    @DisplayName("GDR-STORE-26: an offending merge above the read bound is restored by the content of the three-way merge of its parents")
    void oversizedMergeRestoredByThreeWayContent(boolean conflicting, @Remote LocalRemote remote) throws Exception {
        var keys = Keys.generate();
        var paths = Paths.generate();
        var repository = remote.repository();
        Map<String, String> base = new LinkedHashMap<>();
        base.put(paths.inside(), word());
        base.put(paths.outside(), word());
        base.put(paths.other(), word());
        var root = commit(repository, "refs/heads/" + word(), keys.unrestricted(), base);
        var otherChanged = files(base, paths.other(), word());
        var outsideBranch = commit(repository, "refs/heads/" + word(), keys.unrestricted(), otherChanged, root);
        var insideChanged = files(base, paths.inside(), word());
        var leftFiles = conflicting ? files(insideChanged, paths.other(), word()) : insideChanged;
        var insideBranch = commit(repository, "refs/heads/" + word(), keys.unrestricted(), leftFiles, root);
        var mergedFiles = files(otherChanged, paths.inside(), insideChanged.get(paths.inside()));
        var merge = oversized(repository, StoreReferences.MAIN, keys.unrestricted(), mergedFiles, insideBranch,
                outsideBranch);
        var restoring = commit(repository, StoreReferences.MAIN, keys.unrestricted(), mergedFiles, merge);
        var diverging = "refs/heads/" + word();
        commit(repository, diverging, keys.unrestricted(), files(mergedFiles, paths.other(), word()), merge);

        try (var writer = value(open(remote, keys, signersFile(keys.lines(paths))))) {
            assertAll(
                    () -> assertEquals(restoring, tip(writer.repository(), StoreReferences.MAIN),
                            "the merged content restores the merge"),
                    () -> assertEquals(List.of(new StoreWriter.HeldBranch(diverging, insideBranch.name(),
                            merge.name())), writer.heldBranches(), "other content restores nothing"));
        }
    }

    @ParameterizedTest(name = "with the fetched reference: {0}")
    @ValueSource(booleans = {false, true})
    @DisplayName("GDR-STORE-26: the hold reads the header of a commit above the read bound and never loads it")
    void oversizedCommitNeverLoaded(boolean fetchedReference, @Remote LocalRemote remote) throws Exception {
        var keys = Keys.generate();
        var paths = Paths.generate();
        var history = history(remote.repository(), keys, paths);
        var file = signersFile(keys.lines(paths));
        var gitDir = temp.resolve(word() + ".git");
        ObjectId large;

        try (var writer = value(open(remote, keys, file, gitDir))) {
            var clone = writer.repository();
            large = unloadable(clone, tree(clone, files(history.inside(), paths.outside(), word()), new byte[0], null),
                    history.second());
        }
        // the branch and its fetched tip name the commit itself, so the move back starts at it; written as files,
        // because a reference update of JGit would load it
        for (String ref : List.of(StoreReferences.MAIN, StoreReferences.FETCHED_HEADS + "main")) {
            Files.createDirectories(gitDir.resolve(ref).getParent());
            Files.writeString(gitDir.resolve(ref), large.name() + "\n");
        }
        if (!fetchedReference) {
            // as in a clone written before the fetched references: the open creates it at the branch tip
            Files.delete(gitDir.resolve(StoreReferences.FETCHED_HEADS + "main"));
        }

        try (var writer = value(open(remote, keys, file, gitDir))) {
            assertAll(
                    () -> assertThrows(EOFException.class,
                            () -> writer.repository().open(large, Constants.OBJ_COMMIT),
                            "the fixture cannot be loaded whole"),
                    () -> assertEquals(heldMain(history.second(), large), writer.heldBranches(), "held"),
                    () -> assertEquals(history.second(), tip(writer.repository(), StoreReferences.MAIN),
                            "moved back"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-26: an offending merge with a parent above the read bound is judged without loading it")
    void mergeOfAnOversizedParentNeverLoadsIt(@Remote LocalRemote remote) throws Exception {
        var keys = Keys.generate();
        var paths = Paths.generate();
        var history = history(remote.repository(), keys, paths);
        var file = signersFile(keys.lines(paths));
        var gitDir = temp.resolve(word() + ".git");
        var outsideChanged = files(history.inside(), paths.outside(), word());
        ObjectId repair;

        try (var writer = value(open(remote, keys, file, gitDir))) {
            var clone = writer.repository();
            var fetched = StoreReferences.FETCHED_HEADS + "main";
            var large = unloadable(clone,
                    tree(clone, files(history.inside(), paths.inside(), word()), new byte[0], null), history.second());
            var other = commit(clone, side(), keys.unrestricted(), outsideChanged, history.second());
            var merge = commit(clone, fetched, keys.restricted(), files(history.inside(), paths.outside(), word()),
                    large, other);
            // the file the large commit changed as before it, the file the merge changed as the three-way merge gives
            // it: the first parent's content, the rule for a merger that cannot load a parent, would not release
            repair = commit(clone, fetched, keys.unrestricted(), outsideChanged, merge);
        }

        try (var writer = value(open(remote, keys, file, gitDir))) {
            assertAll(
                    () -> assertEquals(List.of(), writer.heldBranches(), "released"),
                    () -> assertEquals(repair, tip(writer.repository(), StoreReferences.MAIN), "read up to it"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-26: an offending merge whose merge base has a tree too large to load is restored by its first parent's content without reading the merge base")
    void mergeOfAnUnloadableMergeBaseRestoredByFirstParent(@Remote LocalRemote remote) throws Exception {
        var keys = Keys.generate();
        var paths = Paths.generate();
        var history = history(remote.repository(), keys, paths);
        var file = signersFile(keys.lines(paths));
        var gitDir = temp.resolve(word() + ".git");
        var firstFiles = files(history.inside(), paths.other(), word());
        ObjectId repair;

        // the merge base and both parents are unsigned, so no check reads a tree beside them; the merger cannot load
        // the merge base's tree and is refused, so the merge is restored only as its first parent holds the files
        try (var writer = value(open(remote, keys, file, gitDir))) {
            var clone = writer.repository();
            var fetched = StoreReferences.FETCHED_HEADS + "main";
            var base = commitTree(clone, side(), null, unloadableTree(clone), history.second());
            var first = commit(clone, side(), (TestKeys.Ed25519) null, firstFiles, base);
            var other = commit(clone, side(), (TestKeys.Ed25519) null,
                    files(history.inside(), paths.outside(), word()), base);
            var merge = commit(clone, fetched, keys.restricted(), files(firstFiles, paths.outside(), word()), first,
                    other);
            repair = commit(clone, fetched, keys.unrestricted(), firstFiles, merge);
        }

        try (var writer = value(open(remote, keys, file, gitDir))) {
            assertAll(
                    () -> assertEquals(List.of(), writer.heldBranches(), "released"),
                    () -> assertEquals(repair, tip(writer.repository(), StoreReferences.MAIN), "read up to it"));
        }
    }

    /**
     * Writes a loose tree whose header declares {@link Integer#MAX_VALUE} bytes and stores a few: JGit 8.0.0
     * {@code UnpackedObject.open} returns a loose object at or above the streaming threshold as a {@code LargeObject},
     * whose {@code getCachedBytes()}, which {@code CanonicalTreeParser.reset} calls, throws a {@code LargeObjectException}.
     */
    private static ObjectId unloadableTree(Repository repository) throws IOException {
        byte[] stub = word().getBytes(StandardCharsets.US_ASCII);
        ObjectId id;
        try (var formatter = new ObjectInserter.Formatter()) {
            id = formatter.idFor(Constants.OBJ_TREE, stub);
        }
        Path file = repository.getDirectory().toPath().resolve("objects").resolve(id.name().substring(0, 2))
                .resolve(id.name().substring(2));
        Files.createDirectories(file.getParent());
        try (var deflater = new DeflaterOutputStream(Files.newOutputStream(file))) {
            deflater.write((Constants.TYPE_TREE + " " + Integer.MAX_VALUE + "\0").getBytes(StandardCharsets.US_ASCII));
            deflater.write(stub);
        }
        return id;
    }

    @Test
    @DisplayName("GDR-STORE-26: an own save or finalize above the read bound is REFUSED and not pushed")
    void ownOversizedCommitRefused(@Remote LocalRemote remote) throws Exception {
        var keys = Keys.generate();
        var paths = Paths.generate();
        var history = history(remote.repository(), keys, paths);
        var mainKey = value(DocumentKey.of(value(DocumentCollection.of("c" + word(), Kind.MAIN)), "R-" + word()));
        var documentKey = value(DocumentKey.of(value(DocumentCollection.of("c" + word(), Kind.PER_DOCUMENT)),
                Ulid.next()));
        var working = commit(remote.repository(), StoreReferences.target(documentKey), keys.unrestricted(),
                files(history.inside(), InputFixture.below(documentKey, word()), word()), history.second());
        var author = persons.caller(word() + "P0");
        var refused = "refs/heads/main: outside the paths of its key or above 16 MiB, not pushed";
        var file = signersFile(keys.lines(paths));

        try (var writer = value(open(remote, keys, file))) {
            value(writer.draft(author, mainKey,
                    List.of(new GitTreeEdit.Put(paths.inside(), word().getBytes(StandardCharsets.UTF_8))), word()));
            var saved = writer.save(author, ATTESTATION, mainKey, Map.of(), oversizedMessage());

            var notSaved = assertInstanceOf(SaveResult.NotSaved.class, saved, "the save is refused");
            assertAll(
                    () -> assertEquals(StoreOutcome.REFUSED, notSaved.outcome(), "refused"),
                    () -> assertEquals(refused, notSaved.reason(), "the detail names the target branch only"),
                    () -> assertEquals(history.second(), tip(remote.repository(), StoreReferences.MAIN),
                            "the remote tip is unchanged"));
        }
        // the message of a version commit is bounded by the attestation, so only its committer makes it that large
        try (var writer = value(open(remote, keys, file, temp.resolve(word() + ".git"), oversizedMessage()))) {
            var finalized = writer.finalizeVersion(author, ATTESTATION, documentKey);

            assertAll(
                    () -> assertEquals(StoreResult.of(StoreOutcome.REFUSED, refused), finalized, "refused"),
                    () -> assertEquals(history.second(), tip(remote.repository(), StoreReferences.MAIN),
                            "the remote tip is unchanged"),
                    () -> assertEquals(working, tip(remote.repository(), StoreReferences.target(documentKey)),
                            "the remote working branch is unchanged"),
                    () -> assertNull(tip(remote.repository(), StoreReferences.version(documentKey, 1)),
                            "no version reference is pushed"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-26: without a restricted key an own commit above the read bound is pushed")
    void ownOversizedCommitPushedWithoutRestriction(@Remote LocalRemote remote) throws Exception {
        var keys = Keys.generate();
        var paths = Paths.generate();
        history(remote.repository(), keys, paths);
        var mainKey = value(DocumentKey.of(value(DocumentCollection.of("c" + word(), Kind.MAIN)), "R-" + word()));
        var author = persons.caller(word() + "P0");

        try (var writer = value(open(remote, keys, signersFile(unrestrictedOnly(keys))))) {
            value(writer.draft(author, mainKey,
                    List.of(new GitTreeEdit.Put(paths.outside(), word().getBytes(StandardCharsets.UTF_8))), word()));
            var saved = writer.save(author, ATTESTATION, mainKey, Map.of(), oversizedMessage());

            var commit = assertInstanceOf(SaveResult.Saved.class, saved, () -> "the save is pushed");
            assertEquals(ObjectId.fromString(commit.commitId()), tip(remote.repository(), StoreReferences.MAIN),
                    "the remote main holds it");
        }
    }

    /** The lines of an allowed-signers file in which the writer's own key is restricted to the directory. */
    private static List<String> writerRestricted(Keys keys, Paths paths) {
        return List.of(keys.restrictedPrincipal() + " " + paths.restricted() + " " + keys.restricted().publicKeyLine(),
                keys.unrestrictedPrincipal() + " " + keys.unrestricted().publicKeyLine(),
                word() + "@example.org " + paths.restricted() + " " + keys.writer().key().publicKeyLine());
    }

    @ParameterizedTest(name = "signed: {0}")
    @ValueSource(booleans = {false, true})
    @DisplayName("GDR-STORE-26: an unsigned commit or one of an unknown key outside the paths is not held")
    void unverifiedCommitNotHeld(boolean signed, @Remote LocalRemote remote) throws Exception {
        var keys = Keys.generate();
        var paths = Paths.generate();
        var history = history(remote.repository(), keys, paths);
        var third = commit(remote.repository(), StoreReferences.MAIN, signed ? TestKeys.ed25519() : null,
                files(history.inside(), paths.outside(), word()), history.second());

        try (var writer = value(open(remote, keys, signersFile(keys.lines(paths))))) {
            assertAll(
                    () -> assertEquals(List.of(), writer.heldBranches(), "not held"),
                    () -> assertEquals(third, tip(writer.repository(), StoreReferences.MAIN),
                            "the clone reads the third commit"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-26: an unsigned revert keeps the hold, a restoring commit of an unrestricted key releases it")
    void restoreReleases(@Remote LocalRemote remote) throws Exception {
        var keys = Keys.generate();
        var paths = Paths.generate();
        var history = history(remote.repository(), keys, paths);
        var third = commit(remote.repository(), StoreReferences.MAIN, keys.restricted(),
                files(history.inside(), paths.outside(), word()), history.second());

        try (var writer = value(open(remote, keys, signersFile(keys.lines(paths))))) {
            var revert = commit(remote.repository(), StoreReferences.MAIN, null, history.inside(), third);
            value(writer.fetch());
            var afterRevert = writer.heldBranches();
            var restored = commit(remote.repository(), StoreReferences.MAIN, keys.unrestricted(), history.inside(),
                    revert);

            var fetched = value(writer.fetch());

            assertAll(
                    () -> assertEquals(List.of(new StoreWriter.HeldBranch(StoreReferences.MAIN,
                                    history.second().name(), third.name())), afterRevert,
                            "an unsigned revert restores nothing"),
                    () -> assertEquals(List.of(), writer.heldBranches(), "the restoring commit releases the hold"),
                    () -> assertEquals(restored, tip(writer.repository(), StoreReferences.MAIN),
                            "the clone reads on to the restoring commit"),
                    () -> assertTrue(fetched.contains(StoreReferences.MAIN), "the fetch moved main"),
                    () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.INFO,
                            GitStoreLogMessages.INFO.HOLD_RELEASED.resolveIdentifierString()));
        }
    }

    @Test
    @DisplayName("GDR-STORE-26: an offending merge is restored by the content of the clean three-way merge of its parents")
    void mergeRestoredByThreeWayContent(@Remote LocalRemote remote) throws Exception {
        var keys = Keys.generate();
        var paths = Paths.generate();
        Map<String, String> base = new LinkedHashMap<>();
        base.put(paths.inside(), word());
        base.put(paths.outside(), word());
        base.put(paths.other(), word());
        var root = commit(remote.repository(), "refs/heads/" + word(), keys.unrestricted(), base);
        var otherChanged = files(base, paths.other(), word());
        var outsideBranch = commit(remote.repository(), "refs/heads/" + word(), keys.unrestricted(), otherChanged,
                root);
        var insideChanged = files(base, paths.inside(), word());
        var insideBranch = commit(remote.repository(), "refs/heads/" + word(), keys.restricted(), insideChanged,
                root);
        var mergedFiles = files(otherChanged, paths.inside(), insideChanged.get(paths.inside()));
        var merge = commit(remote.repository(), StoreReferences.MAIN, keys.restricted(), mergedFiles, insideBranch,
                outsideBranch);
        var restoring = commit(remote.repository(), StoreReferences.MAIN, keys.unrestricted(), mergedFiles, merge);
        var diverging = "refs/heads/" + word();
        commit(remote.repository(), diverging, keys.unrestricted(), files(mergedFiles, paths.other(), word()), merge);

        try (var writer = value(open(remote, keys, signersFile(keys.lines(paths))))) {
            assertAll(
                    () -> assertEquals(restoring, tip(writer.repository(), StoreReferences.MAIN),
                            "the merged content restores the merge"),
                    () -> assertEquals(List.of(new StoreWriter.HeldBranch(diverging, insideBranch.name(),
                            merge.name())), writer.heldBranches(), "other content restores nothing"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-26: an offending merge of a file and a directory of its name is restored by the directory")
    void fileAgainstADirectoryIsRestoredByTheDirectory(@Remote LocalRemote remote) throws Exception {
        var keys = Keys.generate();
        var paths = Paths.generate();
        var repository = remote.repository();
        var base = Map.of(paths.inside(), word());
        var root = commit(repository, "refs/heads/" + word(), keys.unrestricted(), base);
        var directory = files(base, paths.other() + "/" + word(), word());
        var file = commit(repository, "refs/heads/" + word(), keys.unrestricted(), files(base, paths.other(), word()),
                root);
        var other = commit(repository, "refs/heads/" + word(), keys.unrestricted(), directory, root);
        var merge = commit(repository, StoreReferences.MAIN, keys.restricted(), files(base, paths.other(), word()),
                file, other);
        var restoring = commit(repository, StoreReferences.MAIN, keys.unrestricted(), directory, merge);
        var neither = "refs/heads/" + word();
        commit(repository, neither, keys.unrestricted(), base, merge);

        try (var writer = value(open(remote, keys, signersFile(keys.lines(paths))))) {
            assertAll(
                    () -> assertEquals(restoring, tip(writer.repository(), StoreReferences.MAIN),
                            "the file is absent, the file of the directory is there"),
                    () -> assertEquals(List.of(new StoreWriter.HeldBranch(neither, file.name(), merge.name())),
                            writer.heldBranches(), "without the file of the directory nothing is restored"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-26: a branch at an annotated tag object is judged by the commit of the tag")
    void branchAtAnAnnotatedTag(@Remote LocalRemote remote) throws Exception {
        var keys = Keys.generate();
        var paths = Paths.generate();
        var repository = remote.repository();
        var base = Map.of(paths.inside(), word());
        var first = commit(repository, StoreReferences.MAIN, keys.unrestricted(), base);
        var offending = commit(repository, StoreReferences.MAIN, keys.restricted(),
                files(base, paths.outside(), word()), first);
        var tag = new TagBuilder();
        tag.setTag(word());
        tag.setObjectId(offending, Constants.OBJ_COMMIT);
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            var id = inserter.insert(tag);
            inserter.flush();
            // no reference update: JGit refuses a branch at a tag object, a foreign tool need not
            Files.writeString(repository.getDirectory().toPath().resolve(StoreReferences.MAIN), id.name() + "\n");
        }

        try (var writer = value(open(remote, keys, signersFile(keys.lines(paths))))) {
            assertEquals(List.of(new StoreWriter.HeldBranch(StoreReferences.MAIN, first.name(), offending.name())),
                    writer.heldBranches(), "held before the offending commit");
        }
    }

    @ParameterizedTest(name = "a commit above the read bound in the history: {0}")
    @ValueSource(booleans = {false, true})
    @DisplayName("GDR-STORE-26: a file both parents of an offending merge changed is restored by either parent's content, not by a merge of their lines")
    void changesOfBothParentsToOneFileConflict(boolean large, @Remote LocalRemote remote) throws Exception {
        var keys = Keys.generate();
        var paths = Paths.generate();
        var repository = remote.repository();
        String top = word();
        String between = "\n" + word() + "\n" + word() + "\n" + word() + "\n";
        String bottom = word();
        String topChanged = word();
        String bottomChanged = word();
        Map<String, String> base = new LinkedHashMap<>();
        base.put(paths.inside(), word());
        base.put(paths.outside(), top + between + bottom + "\n");
        var root = commit(repository, StoreReferences.MAIN, keys.unrestricted(), base);
        var ours = files(base, paths.outside(), topChanged + between + bottom + "\n");
        var theirs = files(base, paths.outside(), top + between + bottomChanged + "\n");
        var lines = files(base, paths.outside(), topChanged + between + bottomChanged + "\n");
        // a commit above the bound that changes no file holds nothing
        var start = large ? oversized(repository, StoreReferences.MAIN, keys.unrestricted(), base, root) : root;
        var first = commit(repository, StoreReferences.MAIN, keys.unrestricted(), ours, start);
        var second = commit(repository, side(), keys.unrestricted(), theirs, root);
        var merge = commit(repository, StoreReferences.MAIN, keys.restricted(),
                files(base, paths.outside(), word()), first, second);
        var oursRestored = commit(repository, StoreReferences.MAIN, keys.unrestricted(), ours, merge);
        var theirsBranch = "refs/heads/" + word();
        var theirsRestored = commit(repository, theirsBranch, keys.unrestricted(), theirs, merge);
        var linesBranch = "refs/heads/" + word();
        commit(repository, linesBranch, keys.unrestricted(), lines, merge);

        try (var writer = value(open(remote, keys, signersFile(keys.lines(paths))))) {
            assertAll(
                    () -> assertEquals(List.of(new StoreWriter.HeldBranch(linesBranch, first.name(), merge.name())),
                            writer.heldBranches(), "the merged lines restore nothing"),
                    () -> assertEquals(oursRestored, tip(writer.repository(), StoreReferences.MAIN), "ours"),
                    () -> assertEquals(theirsRestored, tip(writer.repository(), theirsBranch),
                            "theirs: the checked branch moves to the repair"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-26: without signing.allowed-signers nothing is checked and nothing held")
    void nothingCheckedWithoutFile(@Remote LocalRemote remote) throws Exception {
        var keys = Keys.generate();
        var paths = Paths.generate();
        var history = history(remote.repository(), keys, paths);
        var third = commit(remote.repository(), StoreReferences.MAIN, keys.restricted(),
                files(history.inside(), paths.outside(), word()), history.second());

        try (var writer = value(open(remote, keys, null))) {
            assertAll(
                    () -> assertEquals(List.of(), writer.heldBranches(), "not held"),
                    () -> assertEquals(third, tip(writer.repository(), StoreReferences.MAIN),
                            "the clone reads the fetched tip"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-26: a configured allowed-signers file that cannot be read ends open and fetch with its result")
    void unreadableFileEndsOpenAndFetch(@Remote LocalRemote remote) throws Exception {
        var keys = Keys.generate();
        var paths = Paths.generate();
        var history = history(remote.repository(), keys, paths);
        var unreadable = StoreResult.of(StoreOutcome.UNAVAILABLE, AllowedSigners.UNREADABLE);
        var file = signersFile(keys.lines(paths));

        var missing = open(remote, keys, temp.resolve(word() + ".missing"));
        try (var writer = value(open(remote, keys, file))) {
            Files.delete(file);
            var third = commit(remote.repository(), StoreReferences.MAIN, keys.restricted(),
                    files(history.inside(), paths.outside(), word()), history.second());

            var fetched = writer.fetch();

            assertAll(
                    () -> assertEquals(unreadable.outcome(), missing.outcome(), "open ends with the outcome"),
                    () -> assertEquals(unreadable.detail(), missing.detail(), "open ends with the detail"),
                    () -> assertNull(missing.value(), "no writer"),
                    () -> assertEquals(unreadable.outcome(), fetched.outcome(), "the fetch ends with the outcome"),
                    () -> assertEquals(unreadable.detail(), fetched.detail(), "the fetch ends with the detail"),
                    () -> assertEquals(history.second(), tip(writer.repository(), StoreReferences.MAIN),
                            "no branch moved"),
                    () -> assertEquals(third, tip(writer.repository(), StoreReferences.FETCHED_HEADS + "main"),
                            "the fetch itself ran"));
        }
    }

    @ParameterizedTest(name = "two merge bases: {0}, above the read bound: {1}")
    @CsvSource({"false,false", "true,false", "false,true", "true,true"})
    @DisplayName("GDR-STORE-26: an offending merge of more than two parents, or with two merge bases, is restored only as its first parent holds the file")
    void unmergeableMergeRestoredByFirstParent(boolean crissCross, boolean large, @Remote LocalRemote remote)
            throws Exception {
        var keys = Keys.generate();
        var paths = Paths.generate();
        var repository = remote.repository();
        Map<String, String> base = new LinkedHashMap<>();
        base.put(paths.inside(), word());
        base.put(paths.outside(), word());
        var root = commit(repository, StoreReferences.MAIN, keys.unrestricted(), base);
        var changed = files(base, paths.outside(), word());
        var sideFiles = files(base, paths.other(), word());
        var first = commit(repository, StoreReferences.MAIN, keys.unrestricted(), changed, root);
        ObjectId offending;
        Map<String, String> offendingFiles;
        if (crissCross) {
            var second = commit(repository, side(), keys.unrestricted(), sideFiles, root);
            var left = commit(repository, StoreReferences.MAIN, keys.unrestricted(),
                    files(changed, paths.other(), sideFiles.get(paths.other())), first, second);
            var right = commit(repository, side(), keys.unrestricted(), sideFiles, second, first);
            first = left;
            offendingFiles = sideFiles;
            offending = large
                    ? oversized(repository, StoreReferences.MAIN, keys.unrestricted(), offendingFiles, left, right)
                    : commit(repository, StoreReferences.MAIN, keys.restricted(), offendingFiles, left, right);
        } else {
            var third = commit(repository, side(), keys.unrestricted(), sideFiles, root);
            offendingFiles = base;
            offending = large
                    ? oversized(repository, StoreReferences.MAIN, keys.unrestricted(), offendingFiles, first, root,
                    third)
                    : commit(repository, StoreReferences.MAIN, keys.restricted(), offendingFiles, first, root, third);
        }
        var alone = commit(repository, StoreReferences.MAIN, keys.unrestricted(),
                files(offendingFiles, paths.inside(), word()), offending);
        var expected = heldMain(first, offending);

        try (var writer = value(open(remote, keys, signersFile(keys.lines(paths))))) {
            var rolledBack = writer.heldBranches();
            var repaired = files(offendingFiles, paths.outside(), changed.get(paths.outside()));
            commit(repository, StoreReferences.MAIN, keys.unrestricted(), repaired, alone);

            value(writer.fetch());

            assertAll(
                    () -> assertEquals(expected, rolledBack, "a commit that leaves the file alone restores nothing"),
                    () -> assertEquals(List.of(), writer.heldBranches(), "the first parent's content restores"));
        }
    }

    @ParameterizedTest(name = "above the read bound: {0}")
    @ValueSource(booleans = {false, true})
    @DisplayName("GDR-STORE-26: an offending merge the merger refuses for a path is restored only as its first parent holds the files")
    void refusedPathMergeRestoredByFirstParent(boolean large, @Remote LocalRemote remote) throws Exception {
        var keys = Keys.generate();
        var paths = Paths.generate();
        var repository = remote.repository();
        Map<String, String> base = new LinkedHashMap<>();
        base.put(paths.inside(), word());
        base.put(paths.outside(), word());
        var root = commit(repository, StoreReferences.MAIN, keys.unrestricted(), base);
        var changed = files(base, paths.outside(), word());
        var first = commit(repository, StoreReferences.MAIN, keys.unrestricted(), changed, root);
        var refused = commitTree(repository, side(), keys.unrestricted(), refusedTree(repository), root);
        var offending = large
                ? oversized(repository, StoreReferences.MAIN, keys.unrestricted(), base, first, refused)
                : commit(repository, StoreReferences.MAIN, keys.restricted(), base, first, refused);
        var expected = heldMain(first, offending);

        try (var writer = value(open(remote, keys, signersFile(keys.lines(paths))))) {
            var rolledBack = writer.heldBranches();
            commit(repository, StoreReferences.MAIN, keys.unrestricted(), changed, offending);

            value(writer.fetch());

            assertAll(
                    () -> assertEquals(expected, rolledBack),
                    () -> assertEquals(List.of(), writer.heldBranches(), "the first parent's content restores"));
        }
    }

    @ParameterizedTest(name = "carried by a merge: {0}")
    @ValueSource(booleans = {false, true})
    @DisplayName("GDR-STORE-26: restoring what a file held before the first offending change also settles the later ones")
    void stackedOffensesSettledByOneRepair(boolean merge, @Remote LocalRemote remote) throws Exception {
        var keys = Keys.generate();
        var paths = Paths.generate();
        var repository = remote.repository();
        Map<String, String> base = new LinkedHashMap<>();
        base.put(paths.inside(), word());
        base.put(paths.outside(), word());
        var root = commit(repository, StoreReferences.MAIN, keys.unrestricted(), base);
        var first = files(base, paths.outside(), word());
        ObjectId held;
        ObjectId offending;
        ObjectId tip;
        Map<String, String> repaired;
        if (merge) {
            repaired = files(base, paths.other(), word());
            held = commit(repository, StoreReferences.MAIN, keys.unrestricted(), repaired, root);
            offending = commit(repository, side(), keys.restricted(), first, root);
            tip = commit(repository, StoreReferences.MAIN, keys.restricted(),
                    files(repaired, paths.outside(), first.get(paths.outside())), held, offending);
        } else {
            repaired = base;
            held = root;
            offending = commit(repository, StoreReferences.MAIN, keys.restricted(), first, root);
            tip = commit(repository, StoreReferences.MAIN, keys.restricted(),
                    files(first, paths.outside(), word()), offending);
        }
        var expected = heldMain(held, offending);

        try (var writer = value(open(remote, keys, signersFile(keys.lines(paths))))) {
            var before = writer.heldBranches();
            var repair = commit(repository, StoreReferences.MAIN, keys.unrestricted(), repaired, tip);

            value(writer.fetch());

            assertAll(
                    () -> assertEquals(expected, before, "held before the repair"),
                    () -> assertEquals(List.of(), writer.heldBranches(), "one repair commit releases"),
                    () -> assertEquals(repair, tip(writer.repository(), StoreReferences.MAIN), "read up to it"));
        }
    }

    @ParameterizedTest(name = "octopus: {0}")
    @ValueSource(booleans = {false, true})
    @DisplayName("GDR-STORE-26: an offense a merge carries in from an old commit does not let the merge roll a file back")
    void carriedOffenseDoesNotRestoreARollback(boolean octopus, @Remote LocalRemote remote) throws Exception {
        var keys = Keys.generate();
        var paths = Paths.generate();
        var repository = remote.repository();
        Map<String, String> base = new LinkedHashMap<>();
        base.put(paths.inside(), word());
        base.put(paths.outside(), word());
        var root = commit(repository, StoreReferences.MAIN, keys.unrestricted(), base);
        var changed = files(base, paths.outside(), word());
        var first = commit(repository, StoreReferences.MAIN, keys.unrestricted(), changed, root);
        var decoy = commit(repository, side(), keys.restricted(), files(base, paths.outside(), word()), root);
        var parents = octopus ? new ObjectId[]{first, decoy, root} : new ObjectId[]{first, decoy};
        var offending = commit(repository, StoreReferences.MAIN, keys.restricted(), base, parents);
        var alone = commit(repository, StoreReferences.MAIN, keys.unrestricted(), files(base, paths.inside(), word()),
                offending);
        var expected = heldMain(first, decoy);

        try (var writer = value(open(remote, keys, signersFile(keys.lines(paths))))) {
            var rolledBack = writer.heldBranches();
            commit(repository, StoreReferences.MAIN, keys.unrestricted(), changed, alone);

            value(writer.fetch());

            assertAll(
                    () -> assertEquals(expected, rolledBack, "the old content restores the decoy, not the merge"),
                    () -> assertEquals(List.of(), writer.heldBranches(), "the first parent's content releases"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-26: an offense on a side line is judged on a fetch as on an open")
    void sideOffenseJudgedAsOnOpen(@Remote LocalRemote remote) throws Exception {
        var keys = Keys.generate();
        var paths = Paths.generate();
        var repository = remote.repository();
        Map<String, String> base = new LinkedHashMap<>();
        base.put(paths.inside(), word());
        base.put(paths.outside(), word());
        var root = commit(repository, StoreReferences.MAIN, keys.unrestricted(), base);
        var offending = commit(repository, StoreReferences.MAIN, keys.restricted(),
                files(base, paths.outside(), word()), root);
        var sideLine = commit(repository, side(), keys.restricted(), files(base, paths.outside(), word()), offending);

        try (var writer = value(open(remote, keys, signersFile(keys.lines(paths))))) {
            var restored = commit(repository, StoreReferences.MAIN, keys.unrestricted(), base, offending);
            value(writer.fetch());
            var released = writer.heldBranches();
            var merged = commit(repository, StoreReferences.MAIN, keys.unrestricted(), base, restored, sideLine);

            value(writer.fetch());

            assertAll(
                    () -> assertEquals(List.of(), released, "released before the merge"),
                    () -> assertEquals(List.of(), writer.heldBranches(), "the merge holds what restores both"),
                    () -> assertEquals(merged, tip(writer.repository(), StoreReferences.MAIN), "read up to it"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-26: a held branch the remote deletes is released, also one without a readable commit")
    void deletedBranchReleasesItsHold(@Remote LocalRemote remote) throws Exception {
        var keys = Keys.generate();
        var paths = Paths.generate();
        var repository = remote.repository();
        var history = history(repository, keys, paths);
        var branch = "refs/heads/" + word();
        var orphan = "refs/heads/" + word();
        commit(repository, branch, keys.restricted(), files(history.inside(), paths.outside(), word()),
                history.second());
        commit(repository, orphan, keys.restricted(), Map.of(paths.outside(), word()));

        try (var writer = value(open(remote, keys, signersFile(keys.lines(paths))))) {
            var before = writer.heldBranches();
            delete(repository, branch);
            delete(repository, orphan);

            value(writer.fetch());

            assertAll(
                    () -> assertEquals(2, before.size(), "both held before"),
                    () -> assertEquals(List.of(), writer.heldBranches(), "no hold of a deleted branch"),
                    () -> assertNull(tip(writer.repository(), branch), "the clone has no such branch"),
                    () -> assertNull(tip(writer.repository(), orphan), "nor the other"),
                    () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.INFO,
                            GitStoreLogMessages.INFO.HOLD_RELEASED.resolveIdentifierString()));
        }
    }

    @ParameterizedTest(name = "the key is listed: {0}")
    @ValueSource(booleans = {false, true})
    @DisplayName("GDR-STORE-26: a pushed commit whose committer time cannot be read stops no open, fetch or save, and is unverified")
    void unreadableCommitterTime(boolean listed, @Remote LocalRemote remote) throws Exception {
        var keys = Keys.generate();
        var paths = Paths.generate();
        var repository = remote.repository();
        var history = history(repository, keys, paths);
        var file = signersFile(keys.lines(paths));
        var gitDir = temp.resolve(word() + ".git");
        var branch = "refs/heads/" + word();
        var key = value(DocumentKey.of(value(DocumentCollection.of("c" + word(), Kind.MAIN)), "R-" + word()));
        var author = persons.caller(word() + "P0");
        var signer = listed ? keys.unrestricted() : TestKeys.ed25519();

        try (var writer = value(open(remote, keys, file, gitDir))) {
            var commit = new CommitBuilder();
            commit.setTreeId(treeOf(repository, history.second()));
            commit.setParentId(history.second());
            commit.setAuthor(MalformedObjects.builtAt(word()));
            commit.setCommitter(MalformedObjects.builtAt(word()));
            commit.setMessage(word());
            var pushed = write(repository, branch, signer, MalformedObjects.withCommitterOutOfRange(commit));

            var fetched = writer.fetch();
            value(writer.draft(author, key,
                    List.of(new GitTreeEdit.Put(paths.inside(), word().getBytes(StandardCharsets.UTF_8))), word()));
            var saved = writer.save(author, ATTESTATION, key, Map.of(), word());
            var reported = value(SignatureVerification.verify(writer.repository(), branch,
                    value(AllowedSigners.from(configuration(file)))));

            assertAll(
                    () -> assertTrue(fetched.isOk(), () -> "the fetch goes on: " + fetched.detail()),
                    () -> assertInstanceOf(SaveResult.Saved.class, saved, () -> "another document is saved: " + saved),
                    () -> assertEquals(List.of(), writer.heldBranches(), "an unverified commit holds nothing"),
                    () -> assertEquals(List.of(new SignatureVerification.UnverifiedCommit(pushed.name(), listed
                            ? SignatureVerification.Reason.OUTSIDE_VALIDITY
                            : SignatureVerification.Reason.UNKNOWN_KEY)), reported, "the commit is unverified"));
        }
        var reopened = open(remote, keys, file, gitDir);

        assertTrue(reopened.isOk(), () -> "the clone opens again: " + reopened.detail());
        value(reopened).close();
    }

    @Test
    @DisplayName("GDR-STORE-26: a branch whose hold fails is named, and the branches after it are held")
    void failingBranchIsNamed(@Remote LocalRemote remote) throws Exception {
        var keys = Keys.generate();
        var paths = Paths.generate();
        var repository = remote.repository();
        var history = history(repository, keys, paths);
        // a branch sorting before main
        var failing = "refs/heads/a" + word();
        commit(repository, failing, keys.unrestricted(), history.root(), history.first());

        try (var writer = value(open(remote, keys, signersFile(keys.lines(paths))))) {
            commit(repository, failing, keys.unrestricted(), history.inside(), history.first());
            var third = commit(repository, StoreReferences.MAIN, keys.restricted(),
                    files(history.inside(), paths.outside(), word()), history.second());
            // a lock file of the branch makes its move fail
            var lock = writer.repository().getDirectory().toPath().resolve(failing + ".lock");
            Files.createFile(lock);
            var failed = writer.fetch();
            Files.delete(lock);
            var held = writer.heldBranches();

            var fetched = writer.fetch();

            assertAll(
                    () -> assertEquals(new StoreResult.PassedOn(GitOutcome.FAILED), failed.outcome(), "it fails"),
                    () -> assertEquals(failing + BranchHold.NOT_MOVED, failed.detail(), "naming the branch"),
                    () -> assertEquals(heldMain(history.second(), third), held, "main was held all the same"),
                    () -> assertTrue(fetched.isOk(), () -> "the next fetch moves the branch: " + fetched.detail()));
        }
    }

    @Test
    @DisplayName("GDR-STORE-26: after a hold that failed part way every commit is checked again")
    void recheckedAfterAFailedHold(@Remote LocalRemote remote) throws Exception {
        var keys = Keys.generate();
        var paths = Paths.generate();
        var repository = remote.repository();
        var history = history(repository, keys, paths);
        var third = commit(repository, StoreReferences.MAIN, keys.restricted(),
                files(history.inside(), paths.outside(), word()), history.second());
        var looser = List.of(keys.restrictedPrincipal() + " " + keys.restricted().publicKeyLine(),
                keys.unrestrictedPrincipal() + " " + keys.unrestricted().publicKeyLine(),
                word() + "@example.org " + keys.writer().key().publicKeyLine(),
                word() + "@example.org " + paths.restricted() + " " + TestKeys.ed25519().publicKeyLine());
        // one rendering of the file: every call of lines() writes a new principal, which is another file
        var strict = keys.lines(paths);
        var file = signersFile(strict);
        var failing = "refs/heads/zz" + word();
        var expected = heldMain(history.second(), third);

        try (var writer = value(open(remote, keys, file))) {
            var before = writer.heldBranches();
            Files.writeString(file, String.join("\n", looser) + "\n");
            // a lock file of the new branch makes its move fail
            commit(repository, failing, keys.unrestricted(), history.inside(), history.second());
            var lock = writer.repository().getDirectory().toPath().resolve(failing + ".lock");
            Files.createFile(lock);
            var failed = writer.fetch();
            Files.delete(lock);
            var movedByTheFailedHold = tip(writer.repository(), StoreReferences.MAIN);
            Files.writeString(file, String.join("\n", strict) + "\n");
            delete(repository, failing);

            value(writer.fetch());

            assertAll(
                    () -> assertEquals(expected, before, "held under the first file"),
                    () -> assertEquals(new StoreResult.PassedOn(GitOutcome.FAILED), failed.outcome(),
                            "the second hold fails"),
                    () -> assertEquals(failing + BranchHold.NOT_MOVED, failed.detail(), "naming the branch"),
                    () -> assertEquals(third, movedByTheFailedHold, "it released main all the same"),
                    () -> assertEquals(expected, writer.heldBranches(), "held again under the first file"),
                    () -> assertEquals(history.second(), tip(writer.repository(), StoreReferences.MAIN),
                            "the clone reads the second commit"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-26: a branch whose reference file is no reference is a fault of its own, and the other branches are held with the list as read")
    void damagedReferenceFailsTheHold(@Remote LocalRemote remote) throws Exception {
        var keys = Keys.generate();
        var paths = Paths.generate();
        var repository = remote.repository();
        var history = history(repository, keys, paths);
        var third = commit(repository, StoreReferences.MAIN, keys.restricted(),
                files(history.inside(), paths.outside(), word()), history.second());
        var looser = List.of(keys.restrictedPrincipal() + " " + keys.restricted().publicKeyLine(),
                keys.unrestrictedPrincipal() + " " + keys.unrestricted().publicKeyLine(),
                word() + "@example.org " + keys.writer().key().publicKeyLine(),
                word() + "@example.org " + paths.restricted() + " " + TestKeys.ed25519().publicKeyLine());
        var file = signersFile(keys.lines(paths));
        var branch = "refs/heads/zz" + word();
        var branchTip = commit(repository, branch, keys.unrestricted(), history.inside(), history.second());
        var expected = heldMain(history.second(), third);

        try (var writer = value(open(remote, keys, file))) {
            var intact = writer.fetch();
            var before = writer.heldBranches();
            Files.writeString(file, String.join("\n", looser) + "\n");
            var reference = writer.repository().getDirectory().toPath().resolve(branch);
            Files.writeString(reference, "");
            var failed = writer.fetch();
            var heldByTheFailedHold = writer.heldBranches();
            var mainAfterTheFailedHold = tip(writer.repository(), StoreReferences.MAIN);
            Files.writeString(reference, branchTip.name() + "\n");

            var repaired = writer.fetch();

            assertAll(
                    () -> assertTrue(intact.isOk(), () -> "the hold of the intact clone succeeds: " + intact.detail()),
                    () -> assertEquals(expected, before, "held under the first file"),
                    () -> assertEquals(new StoreResult<List<String>>(new StoreResult.PassedOn(GitOutcome.FAILED), null,
                                    branch + ": hold: " + ReferenceListingException.class.getSimpleName()), failed,
                            "the fetch names the branch that cannot be checked and the class of the exception only"),
                    () -> assertEquals(List.of(), heldByTheFailedHold,
                            "main, which was checked, is held by the second file, which releases it"),
                    () -> assertEquals(third, mainAfterTheFailedHold, "and reads its third commit"),
                    () -> assertTrue(repaired.isOk(), () -> "the next hold succeeds: " + repaired.detail()),
                    () -> assertEquals(List.of(), writer.heldBranches(), "with no branch held"),
                    () -> assertEquals(third, tip(writer.repository(), StoreReferences.MAIN),
                            "the clone reads the third commit"),
                    () -> assertEquals(branchTip, tip(writer.repository(), branch), "and the repaired branch"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-26: a file whose name is not UTF-8 is restored only by its content")
    void nameThatIsNotUtf8ComparedByBytes(@Remote LocalRemote remote) throws Exception {
        var keys = Keys.generate();
        var paths = Paths.generate();
        var repository = remote.repository();
        byte[] name = {(byte) 0xe9, 'x'};
        Map<String, String> inside = Map.of(paths.inside(), word());
        var original = tree(repository, inside, name, word());
        var root = commitTree(repository, StoreReferences.MAIN, keys.unrestricted(), original);
        var changed = tree(repository, inside, name, word());
        var offending = commitTree(repository, StoreReferences.MAIN, keys.restricted(), changed, root);
        var alone = commitTree(repository, StoreReferences.MAIN, keys.unrestricted(), changed, offending);
        var expected = heldMain(root, offending);

        try (var writer = value(open(remote, keys, signersFile(keys.lines(paths))))) {
            var unchanged = writer.heldBranches();
            commitTree(repository, StoreReferences.MAIN, keys.unrestricted(), original, alone);

            value(writer.fetch());

            assertAll(
                    () -> assertEquals(expected, unchanged, "the file left changed restores nothing"),
                    () -> assertEquals(List.of(), writer.heldBranches(), "its content before releases"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-26: a directory whose bytes are not those of a listed one in UTF-8 lies outside the paths")
    void scopeComparedByBytes(@Remote LocalRemote remote) throws Exception {
        var keys = Keys.generate();
        var directory = word() + "ï/";
        var paths = new Paths(directory, directory + word(), word() + "/" + word(), word());
        var repository = remote.repository();
        Map<String, String> base = Map.of(paths.inside(), word());
        var root = commit(repository, StoreReferences.MAIN, keys.unrestricted(), base);
        var written = files(base, directory + word(), word());
        var inside = commit(repository, StoreReferences.MAIN, keys.restricted(), written, root);
        // the same directory name in ISO-8859-1: other bytes, which JGit decodes to the same text
        byte[] lookalike = (directory + word()).getBytes(StandardCharsets.ISO_8859_1);
        var offending = commitTree(repository, StoreReferences.MAIN, keys.restricted(),
                tree(repository, written, lookalike, word()), inside);
        var expected = heldMain(inside, offending);

        try (var writer = value(open(remote, keys, signersFile(keys.lines(paths))))) {
            var before = writer.heldBranches();
            commit(repository, StoreReferences.MAIN, keys.unrestricted(), written, offending);

            value(writer.fetch());

            assertAll(
                    () -> assertEquals(expected, before, "held before the file outside, not before the one inside"),
                    () -> assertEquals(List.of(), writer.heldBranches(), "released without the file"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-26: a file of an empty name holds its branch and is removed by the repair")
    void emptyNameHeldAndRepaired(@Remote LocalRemote remote) throws Exception {
        var keys = Keys.generate();
        var paths = Paths.generate();
        var repository = remote.repository();
        var history = history(repository, keys, paths);
        var offending = commitTree(repository, StoreReferences.MAIN, keys.restricted(),
                withEmptyName(repository, history.second()), history.second());
        var expected = heldMain(history.second(), offending);

        try (var writer = value(open(remote, keys, signersFile(keys.lines(paths))))) {
            var before = writer.heldBranches();
            commit(repository, StoreReferences.MAIN, keys.unrestricted(), history.inside(), offending);

            value(writer.fetch());

            assertAll(
                    () -> assertEquals(expected, before, "held before the commit"),
                    () -> assertEquals(List.of(), writer.heldBranches(), "released without the file"));
        }
    }

    @ParameterizedTest(name = "in the merge base: {0}")
    @ValueSource(booleans = {false, true})
    @DisplayName("GDR-STORE-26: a commit whose changed files a truncated tree hides is offending, and the open succeeds")
    void truncatedTreeHoldsItsBranch(boolean inTheMergeBase, @Remote LocalRemote remote) throws Exception {
        var keys = Keys.generate();
        var paths = Paths.generate();
        var history = history(remote.repository(), keys, paths);
        var file = signersFile(keys.lines(paths));
        var gitDir = temp.resolve(word() + ".git");

        ObjectId offending;
        ObjectId held;

        // no transport of JGit carries such a tree, so it is written into the clone, which the second open reads
        try (var writer = value(open(remote, keys, file, gitDir))) {
            var clone = writer.repository();
            var fetched = StoreReferences.FETCHED_HEADS + "main";
            if (inTheMergeBase) {
                var base = commitTree(clone, side(), null, truncatedTree(clone), history.second());
                var left = commit(clone, side(), (TestKeys.Ed25519) null, Map.of(paths.inside(), word()), base);
                var right = commit(clone, side(), (TestKeys.Ed25519) null, Map.of(paths.other(), word()), base);
                offending = commit(clone, fetched, keys.restricted(), Map.of(paths.outside(), word()), left, right);
                held = left;
            } else {
                offending = commitTree(clone, fetched, keys.restricted(), truncatedTree(clone), history.second());
                held = history.second();
            }
            // the second open takes the fetched reference as the tip only while the branch lies behind it
            assertEquals(history.second(), tip(clone, StoreReferences.MAIN), "main lies behind the fetched tip");
        }

        try (var writer = value(open(remote, keys, file, gitDir))) {
            assertEquals(heldMain(held, offending), writer.heldBranches(), "held before the commit");
        }
    }

    private static ObjectId treeOf(Repository repository, ObjectId commit) throws IOException {
        try (RevWalk walk = new RevWalk(repository)) {
            return walk.parseCommit(commit).getTree().copy();
        }
    }

    /** The shapes of a tree with two entries of one name. */
    enum Duplicate {
        FILE_ELSEWHERE, FILE_AND_DIRECTORY_ELSEWHERE, FILE_ON_CHANGED_PATH, FILE_AND_DIRECTORY_ON_CHANGED_PATH,
        FILE_IN_BOTH_PARENTS
    }

    /** One raw entry of a tree. */
    private record RawEntry(byte[] name, FileMode mode, ObjectId id) {
    }

    /** The top-level entries of a tree. */
    private static List<RawEntry> entriesOf(Repository repository, ObjectId tree) throws IOException {
        List<RawEntry> entries = new ArrayList<>();
        try (var walk = new TreeWalk(repository)) {
            walk.addTree(tree);
            while (walk.next()) {
                entries.add(new RawEntry(walk.getRawPath(), walk.getFileMode(0), walk.getObjectId(0)));
            }
        }
        return entries;
    }

    /** Writes a tree of the entries in Git's order, keeping two entries of one name, which TreeFormatter allows. */
    private static ObjectId rawTree(Repository repository, List<RawEntry> entries) throws IOException {
        List<RawEntry> sorted = new ArrayList<>(entries);
        sorted.sort((a, b) -> Arrays.compareUnsigned(sortName(a), sortName(b)));
        var tree = new TreeFormatter();
        for (RawEntry entry : sorted) {
            tree.append(entry.name(), entry.mode(), entry.id());
        }
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            var id = inserter.insert(tree);
            inserter.flush();
            return id;
        }
    }

    private static byte[] sortName(RawEntry entry) {
        return FileMode.TREE.equals(entry.mode())
                ? (new String(entry.name(), StandardCharsets.UTF_8) + "/").getBytes(StandardCharsets.UTF_8)
                : entry.name();
    }

    private static ObjectId blob(Repository repository) throws IOException {
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            var id = inserter.insert(Constants.OBJ_BLOB, word().getBytes(StandardCharsets.UTF_8));
            inserter.flush();
            return id;
        }
    }

    /** A tree of the given one with two more entries of the name: two files, or a file and a directory. */
    private static ObjectId withTwice(Repository repository, ObjectId tree, String name, boolean directory)
            throws IOException {
        List<RawEntry> entries = new ArrayList<>(entriesOf(repository, tree));
        byte[] raw = name.getBytes(StandardCharsets.UTF_8);
        entries.add(new RawEntry(raw, FileMode.REGULAR_FILE, blob(repository)));
        entries.add(directory
                ? new RawEntry(raw, FileMode.TREE, rawTree(repository,
                List.of(new RawEntry(word().getBytes(StandardCharsets.UTF_8), FileMode.REGULAR_FILE, blob(repository)))))
                : new RawEntry(raw, FileMode.REGULAR_FILE, blob(repository)));
        return rawTree(repository, entries);
    }

    /**
     * A tree of the given one whose directory {@code a} of the path {@code a/b} holds the file {@code b} as before and
     * a second entry {@code b}: a file of another content, or a directory.
     */
    private static ObjectId withChangedPathTwice(Repository repository, ObjectId tree, String path, boolean directory)
            throws IOException {
        String[] parts = path.split("/", 2);
        List<RawEntry> entries = new ArrayList<>();
        for (RawEntry entry : entriesOf(repository, tree)) {
            if (Arrays.equals(entry.name(), parts[0].getBytes(StandardCharsets.UTF_8))) {
                entries.add(new RawEntry(entry.name(), FileMode.TREE,
                        withTwice(repository, entry.id(), parts[1], directory)));
            } else {
                entries.add(entry);
            }
        }
        return rawTree(repository, entries);
    }

    @ParameterizedTest
    @EnumSource(Duplicate.class)
    @DisplayName("GDR-STORE-26: an offending merge of a parent tree with two entries of one name, which the merger refuses, is restored only as its first parent holds the files")
    void mergeOfATreeWithTwoEntriesOfOneName(Duplicate shape, @Remote LocalRemote remote) throws Exception {
        var keys = Keys.generate();
        var paths = Paths.generate();
        var repository = remote.repository();
        Map<String, String> base = new LinkedHashMap<>();
        base.put(paths.inside(), word());
        base.put(paths.outside(), word());
        var root = commit(repository, StoreReferences.MAIN, keys.unrestricted(), base);
        var changed = files(base, paths.outside(), word());
        var changedTree = tree(repository, changed, new byte[0], null);
        var baseTree = treeOf(repository, root);
        var sideTree = switch (shape) {
            case FILE_ELSEWHERE, FILE_IN_BOTH_PARENTS -> withTwice(repository, baseTree, paths.other(), false);
            case FILE_AND_DIRECTORY_ELSEWHERE -> withTwice(repository, baseTree, paths.other(), true);
            case FILE_ON_CHANGED_PATH -> withChangedPathTwice(repository, baseTree, paths.outside(), false);
            case FILE_AND_DIRECTORY_ON_CHANGED_PATH -> withChangedPathTwice(repository, baseTree, paths.outside(), true);
        };
        var firstTree = shape == Duplicate.FILE_IN_BOTH_PARENTS
                ? rawTree(repository, mergedEntries(repository, changedTree, sideTree, paths.other()))
                : changedTree;
        var first = commitTree(repository, StoreReferences.MAIN, keys.unrestricted(), firstTree, root);
        var sideCommit = commitTree(repository, side(), keys.unrestricted(), sideTree, root);
        var offending = commitTree(repository, StoreReferences.MAIN, keys.restricted(), sideTree, first, sideCommit);
        var expected = heldMain(first, offending);

        try (var writer = value(open(remote, keys, signersFile(keys.lines(paths))))) {
            var rolledBack = writer.heldBranches();
            commitTree(repository, StoreReferences.MAIN, keys.unrestricted(), firstTree, offending);

            value(writer.fetch());

            assertAll(
                    () -> assertEquals(expected, rolledBack, "held before the merge"),
                    () -> assertEquals(List.of(), writer.heldBranches(), "the first parent's content restores"));
        }
    }

    /**
     * The side parent adds an entry of the mode {@code 644}, the first parent adds a file. The three-way merge would
     * hold both; the merger refuses the mode, so only the first parent's state restores the merge, and a commit that
     * keeps the side's entry beside the first parent's file does not.
     */
    @ParameterizedTest(name = "the first parent's state: {0}")
    @ValueSource(booleans = {true, false})
    @DisplayName("GDR-STORE-26: an offending merge of a parent tree with an entry of a mode without a file type, which the merger refuses, is restored only as its first parent holds the files")
    void mergeOfATreeWithAModeWithoutAType(boolean firstParentState, @Remote LocalRemote remote) throws Exception {
        var keys = Keys.generate();
        var paths = Paths.generate();
        var history = history(remote.repository(), keys, paths);
        var file = signersFile(keys.lines(paths));
        var gitDir = temp.resolve(word() + ".git");
        var fetched = StoreReferences.FETCHED_HEADS + "main";
        ObjectId first;
        ObjectId offending;
        ObjectId firstTree;
        ObjectId bothSides;

        // JGit's object walk refuses to serve such a tree, so it is written into the clone, which the second open reads
        try (var writer = value(open(remote, keys, file, gitDir))) {
            var clone = writer.repository();
            var typeless = new RawEntry(word().getBytes(StandardCharsets.UTF_8), FileMode.fromBits(0644), blob(clone));
            List<RawEntry> entries = new ArrayList<>(entriesOf(clone, treeOf(clone, history.second())));
            entries.add(typeless);
            var sideTree = rawTree(clone, entries);
            var sideCommit = commitTree(clone, side(), keys.unrestricted(), sideTree, history.second());
            first = commit(clone, side(), keys.unrestricted(), files(history.inside(), paths.other(), word()),
                    history.second());
            firstTree = treeOf(clone, first);
            List<RawEntry> merged = new ArrayList<>(entriesOf(clone, firstTree));
            merged.add(typeless);
            bothSides = rawTree(clone, merged);
            offending = commitTree(clone, fetched, keys.restricted(), sideTree, first, sideCommit);
        }
        var expected = heldMain(first, offending);

        List<StoreWriter.HeldBranch> before;
        try (var writer = value(open(remote, keys, file, gitDir))) {
            before = writer.heldBranches();
            commitTree(writer.repository(), fetched, keys.unrestricted(), firstParentState ? firstTree : bothSides,
                    offending);
        }

        try (var writer = value(open(remote, keys, file, gitDir))) {
            assertAll(
                    () -> assertEquals(expected, before, "held before the merge"),
                    () -> assertEquals(firstParentState ? List.of() : expected, writer.heldBranches(),
                            "only the first parent's state restores"));
        }
    }

    @ParameterizedTest(name = "the directory kept: {0}")
    @ValueSource(booleans = {false, true})
    @DisplayName("GDR-STORE-26: an empty directory of a file's name does not stand for the file, neither to restore it nor against its repair")
    void emptyDirectoryBesideAFileDoesNotStandForIt(boolean kept, @Remote LocalRemote remote) throws Exception {
        var keys = Keys.generate();
        var paths = Paths.generate();
        var repository = remote.repository();
        Map<String, String> base = new LinkedHashMap<>();
        base.put(paths.inside(), word());
        base.put(paths.other(), word());
        var root = commit(repository, StoreReferences.MAIN, keys.unrestricted(), base);
        // changes no file, so it lies within the paths of the restricted key
        var shadowed = commitTree(repository, StoreReferences.MAIN, keys.restricted(),
                withEmptyDirectory(repository, treeOf(repository, root), paths.other()), root);
        var changed = withEmptyDirectory(repository,
                tree(repository, files(base, paths.other(), word()), new byte[0], null), paths.other());
        var offending = commitTree(repository, StoreReferences.MAIN, keys.restricted(), changed, shadowed);
        var expected = heldMain(shadowed, offending);

        try (var writer = value(open(remote, keys, signersFile(keys.lines(paths))))) {
            var before = writer.heldBranches();
            if (kept) {
                commitTree(repository, StoreReferences.MAIN, keys.unrestricted(), changed, offending);
            } else {
                commit(repository, StoreReferences.MAIN, keys.unrestricted(), base, offending);
            }

            value(writer.fetch());

            assertAll(
                    () -> assertEquals(expected, before, "held before the changed file"),
                    () -> assertEquals(kept ? expected : List.of(), writer.heldBranches(),
                            "only the file's content restores it"));
        }
    }

    /** A tree of the given one with an empty directory of the name added, beside a file of that name. */
    private static ObjectId withEmptyDirectory(Repository repository, ObjectId tree, String name) throws IOException {
        List<RawEntry> entries = new ArrayList<>(entriesOf(repository, tree));
        entries.add(new RawEntry(name.getBytes(StandardCharsets.UTF_8), FileMode.TREE,
                rawTree(repository, List.of())));
        return rawTree(repository, entries);
    }

    /** The entries of a tree with the entries of another tree of one name added. */
    private static List<RawEntry> mergedEntries(Repository repository, ObjectId tree, ObjectId from, String name)
            throws IOException {
        List<RawEntry> entries = new ArrayList<>(entriesOf(repository, tree));
        for (RawEntry entry : entriesOf(repository, from)) {
            if (Arrays.equals(entry.name(), name.getBytes(StandardCharsets.UTF_8))) {
                entries.add(entry);
            }
        }
        return entries;
    }

    /**
     * A tree too large to load ({@link #unloadableTree}, JGit 8.0.0 {@code LargeObjectException}) of an offending
     * commit is no failure of the hold, on open and before a push: the commit is an offense on the whole tree, which
     * the commit after it restores with the tree before it.
     */
    @ParameterizedTest(name = "before a push: {0}")
    @ValueSource(booleans = {false, true})
    @DisplayName("GDR-STORE-26: a commit whose tree is too large to load is restored by the tree before it, on open and before a push")
    void unloadableTreeIsRestored(boolean beforePush, @Remote LocalRemote remote) throws Exception {
        var keys = Keys.generate();
        var paths = Paths.generate();
        var history = history(remote.repository(), keys, paths);
        var file = signersFile(keys.lines(paths));
        var alias = word();

        try (var writer = value(open(remote, keys, file))) {
            var clone = writer.repository();
            // written into the clone, which no transport could carry it into; the hold is built over it directly, as
            // the opening of a writer builds it
            var offending = commitTree(clone, side(), keys.restricted(), unloadableTree(clone), history.second());
            var tip = commit(clone, beforePush ? side() : StoreReferences.FETCHED_HEADS + "main", keys.unrestricted(),
                    history.inside(), offending);
            var hold = new BranchHold(
                    new ExplicitSave.Clone(alias, "", clone, clone.getDirectory().toPath(), new RepositoryGuard(),
                            new AtomicBoolean()),
                    new JGitRepositoryOperations(RemotePolicy.localOnly()),
                    new TechnicalUser(word(), null, new UsernamePasswordCredentialsProvider(word(), word())),
                    configuration(file));

            StoreResult<?> checked = beforePush ? hold.beforePush(StoreReferences.MAIN, tip)
                    : hold.open(new ArrayList<>());

            assertAll(
                    () -> assertTrue(checked.isOk(), () -> "no failure: " + checked.detail()),
                    () -> assertEquals(beforePush ? Optional.empty() : Boolean.TRUE, checked.value(), "no refusal"),
                    () -> assertEquals(List.of(), hold.heldBranches(), "the branch is not held"));
        }
    }
}
