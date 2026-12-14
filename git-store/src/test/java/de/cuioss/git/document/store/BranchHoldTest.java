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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.Period;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;


import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.core.JGitRepositoryOperations;
import de.cuioss.git.document.core.RemotePolicy;
import de.cuioss.git.document.store.DocumentCollection.Kind;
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
import org.eclipse.jgit.lib.CommitBuilder;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.RefUpdate;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The hold of the clone's branches before a commit outside the paths of its key (GDR-STORE-26), through
 * {@link StoreWriter} against a {@code git-testing} local remote: a branch whose newest commit is signed by a key
 * restricted to a directory and changes a file outside it is held at the commit before, on open and on fetch; the clone
 * reads that commit, a save and a finalize onto the branch are {@code REFUSED} naming the offending commit while a draft
 * is still written; an unsigned commit or one of an unknown key is not held; a commit of an unrestricted key that
 * restores the files releases the hold, an unsigned revert does not; an offending merge is restored by the content of
 * the clean three-way merge of its parents; without {@code signing.allowed-signers} nothing is checked, and an
 * unreadable configured file ends open and fetch with its result. No log record names a key, a principal or a path.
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

    private static StoreConfiguration configuration(@Nullable Path allowedSigners) {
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
        var now = Instant.ofEpochSecond(Generators.integers(1_500_000_000, 1_900_000_000).next());
        return StoreWriter.open(new StoreRepository(word(), remote.uri().toString(), word(), null),
                temp.resolve(word() + ".git"),
                new TechnicalUser(word(), null, new UsernamePasswordCredentialsProvider(word(), word())),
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
            var ident = new PersonIdent(word(), "", Instant.ofEpochSecond(
                    Generators.integers(1_500_000_000, 1_900_000_000).next()), ZoneOffset.UTC);
            commit.setTreeId(index.writeTree(inserter));
            commit.setParentIds(parents);
            commit.setAuthor(ident);
            commit.setCommitter(ident);
            commit.setMessage(word());
            byte[] payload = commit.build();
            var id = key == null ? inserter.insert(Constants.OBJ_COMMIT, payload)
                    : inserter.insert(Constants.OBJ_COMMIT, withSignature(payload, key));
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

    private static @Nullable ObjectId tip(Repository repository, String ref) throws IOException {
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
        for (var logRecord : TestLoggerFactory.getTestHandler().getRecords()) {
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
    @DisplayName("GDR-STORE-26: open and fetch hold main at the commit before the one outside the paths of its key")
    void heldOnOpenAndFetch(@Remote LocalRemote remote) throws Exception {
        var keys = Keys.generate();
        var paths = Paths.generate();
        var history = history(remote.repository(), keys, paths);
        var third = commit(remote.repository(), StoreReferences.MAIN, keys.restricted(),
                files(history.inside(), paths.outside(), word()), history.second());
        var expected = new StoreWriter.HeldBranch(StoreReferences.MAIN, history.second().name(), third.name());

        try (var writer = value(open(remote, keys, signersFile(keys.lines(paths))))) {
            var opened = writer.heldBranches();
            var fetched = value(writer.fetch());
            var text = logged();

            assertAll(
                    () -> assertEquals(List.of(expected), opened, "open holds main before the third commit"),
                    () -> assertEquals(List.of(expected), writer.heldBranches(), "the fetch keeps the hold"),
                    () -> assertEquals(List.of(), fetched, "the fetch moved no branch of the clone"),
                    () -> assertEquals(history.second(), tip(writer.repository(), StoreReferences.MAIN),
                            "the clone reads the second commit"),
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
}
