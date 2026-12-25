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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;


import de.cuioss.git.document.core.JGitRepositoryOperations;
import de.cuioss.git.document.core.RemotePolicy;
import de.cuioss.git.document.store.BranchHoldTest.Keys;
import de.cuioss.git.document.store.BranchHoldTest.Paths;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import org.eclipse.jgit.internal.storage.file.FileRepository;
import org.eclipse.jgit.lib.AnyObjectId;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectLoader;
import org.eclipse.jgit.lib.ObjectReader;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * What a hold reads and writes on a later fetch and save (GDR-STORE-26): the commits it opens, counted by a handle on
 * the clone that records them, and the objects the check of an offending merge leaves in the clone. The hold is built
 * over that handle directly, as the opening of a writer builds it. What a hold decides is in {@link BranchHoldTest}.
 * <p>
 * The commits of a history carry increasing commit times, as the commits of one writer do: a walk of JGit reads
 * commits by their time.
 */
@EnableGeneratorController
@EnableTestLogger
@DisplayName("BranchHold: the cost of a later fetch and save (GDR-STORE-26)")
class BranchHoldCostTest {

    /** The commits a walk may read of the known history: JGit reads a few beyond the boundary it is given. */
    private static final int BOUNDARY = 12;

    /** The commits of a history the hold must not read again: well above {@link #BOUNDARY}. */
    private static final int HISTORY = 60;

    @TempDir
    Path temp;

    private Instant time = Instant.ofEpochSecond(Generators.integers(1_500_000_000, 1_600_000_000).next());

    private static String word() {
        return Generators.strings("abcdefghijklmnopqrstuvwxyz", 8, 16).next();
    }

    private ObjectId commit(Repository repository, String ref, TestKeys.Ed25519 key, Map<String, String> files,
            ObjectId... parents) throws IOException {
        time = time.plusSeconds(60);
        return BranchHoldTest.commit(repository, ref, time, key, files, parents);
    }

    private Path signersFile(List<String> lines) throws IOException {
        var file = temp.resolve(word() + ".allowed");
        Files.write(file, lines);
        return file;
    }

    /** A second handle on a bare clone that records every commit its readers open. */
    private static final class RecordingClone extends FileRepository {

        private final List<ObjectId> opened = new ArrayList<>();

        RecordingClone(Path gitDir) throws IOException {
            super(gitDir.toFile());
        }

        /** The commits opened since the last call, each once. */
        Set<ObjectId> takeOpened() {
            Set<ObjectId> taken = Set.copyOf(opened);
            opened.clear();
            return taken;
        }

        @Override
        public ObjectReader newObjectReader() {
            return recording(super.newObjectReader());
        }

        private ObjectReader recording(ObjectReader reader) {
            return new ObjectReader.Filter() {

                @Override
                protected ObjectReader delegate() {
                    return reader;
                }

                @Override
                public ObjectReader newReader() {
                    return recording(reader.newReader());
                }

                @Override
                public ObjectLoader open(AnyObjectId id) throws IOException {
                    return open(id, OBJ_ANY);
                }

                @Override
                public ObjectLoader open(AnyObjectId id, int typeHint) throws IOException {
                    ObjectLoader loader = reader.open(id, typeHint);
                    if (loader.getType() == Constants.OBJ_COMMIT) {
                        opened.add(id.copy());
                    }
                    return loader;
                }
            };
        }
    }

    /** A bare clone of the remote with its recording handle and a hold over it, not opened yet. */
    private record Held(RecordingClone handle, BranchHold hold) implements AutoCloseable {

        void open() {
            var opened = hold.open(new ArrayList<>());
            assertTrue(opened.isOk(), () -> "opened: " + opened.detail());
        }

        /** The commits a fetch opened. */
        Set<ObjectId> fetch() {
            handle.takeOpened();
            var fetched = hold.fetch(new ArrayList<>());
            assertTrue(fetched.isOk(), () -> "fetched: " + fetched.detail());
            return handle.takeOpened();
        }

        @Override
        public void close() {
            handle.close();
        }
    }

    private Held held(LocalRemote remote, Path signers) throws IOException {
        var user = new TechnicalUser(word(), null, new UsernamePasswordCredentialsProvider(word(), word()));
        var operations = new JGitRepositoryOperations(RemotePolicy.localOnly());
        var gitDir = temp.resolve(word() + ".git");
        var providers = new StoreProviders(TestKeys.ed25519().source(), new TestPersonDirectory(), null);
        var writer = StoreWriter.open(new StoreRepository(word(), remote.uri().toString(), word(), null), gitDir, user,
                BranchHoldTest.configuration(null), List.of(), providers, operations, Clock.systemUTC());
        assertTrue(writer.isOk(), () -> "cloned: " + writer.detail());
        Objects.requireNonNull(writer.value()).close();
        var clone = new RecordingClone(gitDir);
        return new Held(clone, new BranchHold(new ExplicitSave.Clone(word(), "", clone, gitDir, new RepositoryGuard(),
                new AtomicBoolean()), operations, user, BranchHoldTest.configuration(signers)));
    }

    /** A history of {@code main} whose tip lies outside the paths of its key: the branch stays held. */
    private record HeldHistory(Map<String, String> files, List<ObjectId> known, ObjectId before, ObjectId offending) {
    }

    private HeldHistory heldHistory(Repository remote, Keys keys, Paths paths) throws IOException {
        Map<String, String> files = new LinkedHashMap<>();
        files.put(paths.inside(), word());
        files.put(paths.outside(), word());
        List<ObjectId> known = new ArrayList<>();
        known.add(commit(remote, StoreReferences.MAIN, keys.unrestricted(), files));
        for (int index = 1; index < HISTORY; index++) {
            files = BranchHoldTest.files(files, paths.inside(), word());
            known.add(commit(remote, StoreReferences.MAIN, keys.unrestricted(), files, known.getLast()));
        }
        files = BranchHoldTest.files(files, paths.outside(), word());
        var before = known.getLast();
        var offending = commit(remote, StoreReferences.MAIN, keys.restricted(), files, before);
        known.add(offending);
        return new HeldHistory(files, known, before, offending);
    }

    @Test
    @DisplayName("GDR-STORE-26: a fetch onto a branch that stays held reads the commits new to it, not its history again")
    void laterFetchOfAHeldBranchReadsNewCommitsOnly(@Remote LocalRemote remote) throws Exception {
        var keys = Keys.generate();
        var paths = Paths.generate();
        var history = heldHistory(remote.repository(), keys, paths);
        var expected = List.of(new StoreWriter.HeldBranch(StoreReferences.MAIN, history.before().name(),
                history.offending().name()));

        try (var held = held(remote, signersFile(keys.lines(paths)))) {
            held.open();
            var opened = held.handle().takeOpened();
            var unchanged = held.fetch();
            List<Set<ObjectId>> later = new ArrayList<>();
            var tip = history.offending();
            var files = history.files();
            for (int fetch = 0; fetch < 3; fetch++) {
                files = BranchHoldTest.files(files, paths.inside(), word());
                tip = commit(remote.repository(), StoreReferences.MAIN, keys.unrestricted(), files, tip);
                later.add(held.fetch());
            }

            var stillHeld = held.hold().heldBranches();
            // the branch rewritten below the offending commit: its history is known, its tip is not
            var rewritten = commit(remote.repository(), StoreReferences.MAIN, keys.unrestricted(),
                    Map.of(word(), word()), history.before());
            var afterRewrite = held.fetch();

            var newest = tip;
            assertAll(
                    () -> assertTrue(opened.containsAll(history.known()), "the open reads the whole history"),
                    () -> assertEquals(expected, stillHeld, "the branch stays held"),
                    () -> assertEquals(Set.of(), unchanged, "a fetch without a new commit reads none"),
                    () -> assertTrue(later.getLast().contains(newest), "the new commit is read"),
                    () -> later.forEach(read -> assertTrue(readAgain(read, history.known()) <= BOUNDARY,
                            () -> "of " + history.known().size() + " known commits a fetch read again "
                                    + readAgain(read, history.known()))),
                    () -> assertEquals(List.of(), held.hold().heldBranches(), "the rewritten branch is released"),
                    () -> assertTrue(afterRewrite.contains(rewritten), "its new tip is read"),
                    () -> assertTrue(readAgain(afterRewrite, history.known()) <= BOUNDARY,
                            () -> "after the rewrite " + readAgain(afterRewrite, history.known()) + " read again"));
        }
    }

    private static long readAgain(Set<ObjectId> read, List<ObjectId> known) {
        return read.stream().filter(known::contains).count();
    }

    @Test
    @DisplayName("GDR-STORE-26: after a change of the allowed signers the check before a push judges the history once, not on every save")
    void checkBeforeAPushJudgesAChangedListOnce(@Remote LocalRemote remote) throws Exception {
        var keys = Keys.generate();
        var paths = Paths.generate();
        var history = heldHistory(remote.repository(), keys, paths);
        var signers = signersFile(keys.lines(paths));

        try (var held = held(remote, signers)) {
            held.open();
            List<String> changed = new ArrayList<>(keys.lines(paths));
            changed.add(word() + "@example.org " + TestKeys.ed25519().publicKeyLine());
            Files.write(signers, changed);
            var side = "refs/side/" + word();
            var first = commit(held.handle(), side, keys.unrestricted(), Map.of(word(), word()), history.before());
            var second = commit(held.handle(), side, keys.unrestricted(), Map.of(word(), word()), first);

            var ofFirst = held.hold().beforePush(StoreReferences.MAIN, first);
            held.handle().takeOpened();
            var ofSecond = held.hold().beforePush(StoreReferences.MAIN, second);
            var read = held.handle().takeOpened();

            assertAll(
                    () -> assertEquals(StoreResult.ok(Optional.empty()), ofFirst, "the first commit may be pushed"),
                    () -> assertEquals(StoreResult.ok(Optional.empty()), ofSecond, "and so may the second"),
                    () -> assertTrue(readAgain(read, history.known()) <= BOUNDARY,
                            () -> "the second check read again " + readAgain(read, history.known())));
        }
    }

    /** The names of the object files and packs of a repository on disk. */
    private static Set<String> objects(Repository repository) throws IOException {
        Path objects = repository.getDirectory().toPath().resolve("objects");
        try (var files = Files.walk(objects)) {
            return files.filter(Files::isRegularFile).map(file -> objects.relativize(file).toString())
                    .collect(Collectors.toCollection(HashSet::new));
        }
    }

    @ParameterizedTest(name = "with a merge base: {0}")
    @ValueSource(booleans = {true, false})
    @DisplayName("GDR-STORE-26: the check of an offending merge adds no object to the clone, neither the merged nor the empty tree")
    void checkOfAMergeWritesNothing(boolean withBase, @Remote LocalRemote remote) throws Exception {
        var keys = Keys.generate();
        var paths = Paths.generate();
        var repository = remote.repository();
        Map<String, String> base = Map.of(paths.inside(), word(), paths.outside(), word());
        var root = commit(repository, StoreReferences.MAIN, keys.unrestricted(), base);
        var side = "refs/side/" + word();
        var ours = commit(repository, StoreReferences.MAIN, keys.unrestricted(),
                BranchHoldTest.files(base, paths.inside(), word()), root);
        var theirs = withBase
                ? commit(repository, side, keys.unrestricted(), BranchHoldTest.files(base, paths.other(), word()), root)
                : commit(repository, side, keys.unrestricted(), Map.of(paths.other(), word()));
        var offending = commit(repository, StoreReferences.MAIN, keys.restricted(),
                BranchHoldTest.files(base, paths.outside(), word()), ours, theirs);

        try (var held = held(remote, signersFile(keys.lines(paths)))) {
            var before = objects(held.handle());

            held.open();

            var after = objects(held.handle());
            assertAll(
                    () -> assertEquals(List.of(new StoreWriter.HeldBranch(StoreReferences.MAIN, ours.name(),
                            offending.name())), held.hold().heldBranches(), "the merge is offending"),
                    () -> assertFalse(before.isEmpty(), "the clone holds the fetched objects"),
                    () -> assertEquals(before, after, "the check wrote no object"));
        }
    }
}
