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
package de.cuioss.git.document.core.worktrees;

import static de.cuioss.git.document.core.worktrees.CommitListedPathsTest.commitAll;
import static de.cuioss.git.document.core.worktrees.CommitListedPathsTest.content;
import static de.cuioss.git.document.core.worktrees.CommitListedPathsTest.edit;
import static de.cuioss.git.document.core.worktrees.CommitListedPathsTest.input;
import static de.cuioss.git.document.core.worktrees.CommitListedPathsTest.tree;
import static de.cuioss.git.document.core.worktrees.JGitWorktreeOperationsTest.mainTree;
import static de.cuioss.git.document.core.worktrees.JGitWorktreeOperationsTest.name;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Method;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import java.util.stream.Stream;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitResult;
import de.cuioss.git.document.core.RepositoryOperations.GitCommitInfo;
import de.cuioss.git.document.core.worktrees.WorktreeOperations.GitCommitInput;
import de.cuioss.git.document.core.worktrees.WorktreeOperations.Worktree;
import de.cuioss.git.document.core.worktrees.WorktreeOperations.WorktreeAddInput;
import de.cuioss.git.document.core.worktrees.WorktreeOperations.WorktreeStatus;
import de.cuioss.git.document.testing.HermeticGitConfiguration;
import de.cuioss.git.document.testing.LocalRepository;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.errors.JGitInternalException;
import org.eclipse.jgit.dircache.DirCache;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Repository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The repository states a real checkout has and a working tree made by the library has not: a sparse checkout
 * (GDR-CORE-13), a {@code reftable} repository with a linked working tree (GDR-CORE-12) and a root whose working tree
 * is gone (GDR-CORE-12). In each of them an operation does the right thing or is refused before anything is written.
 * <p>
 * A sparse checkout and a {@code reftable} repository with a linked working tree are states only git makes: JGit
 * 8.0.0 {@code DirCacheEntry} reads the mark of an entry outside the sparse checkout and has no setter for it, and
 * JGit adds no linked working tree. Those tests are skipped through a JUnit assumption when no {@code git} binary is
 * found or it does not know the state. The names of the git commands and their options are git's own vocabulary.
 */
@HermeticGitConfiguration
@EnableGeneratorController
@DisplayName("repository states of real checkouts")
class RepositoryStatesTest {

    @TempDir
    Path temp;

    private JGitWorktreeOperations operations;

    private InstalledGit git;

    @BeforeEach
    void createOperations() {
        operations = new JGitWorktreeOperations();
        git = new InstalledGit(temp);
    }

    /** The commit {@code HEAD} names. */
    private static ObjectId head(Path root) throws IOException {
        try (Git opened = Git.open(root.toFile())) {
            return opened.getRepository().resolve(Constants.HEAD);
        }
    }

    /** The index: each entry with its stage, its mode, its object and its mark of the sparse checkout. */
    private static List<String> index(Path root) throws IOException {
        var entries = new ArrayList<String>();
        try (Git opened = Git.open(root.toFile())) {
            DirCache index = opened.getRepository().readDirCache();
            for (int i = 0; i < index.getEntryCount(); i++) {
                var entry = index.getEntry(i);
                entries.add(entry.getPathString() + " " + entry.getStage() + " " + entry.getFileMode() + " "
                        + entry.getObjectId().name() + (entry.isSkipWorkTree() ? " outside" : ""));
            }
        }
        return entries;
    }

    /** The outcome and the detail of each result, in order. */
    private static List<String> answers(List<? extends GitResult<?>> results) {
        return results.stream().map(result -> result.outcome() + " " + result.detail()).toList();
    }

    private static WorktreeAddInput addition(Path root) {
        return WorktreeAddInput.builder().root(root).path(root.resolve(name())).branch(name()).createBranch(true)
                .startPoint(Constants.HEAD).build();
    }

    /**
     * Every operation {@link WorktreeOperations} declares, called with the given root. The operations are read from
     * the interface, so a new one is called as well.
     */
    private List<GitResult<?>> everyOperation(Path root) throws ReflectiveOperationException {
        var results = new ArrayList<GitResult<?>>();
        var declared = Stream.of(WorktreeOperations.class.getMethods())
                .sorted(Comparator.comparing(Method::toGenericString)).toList();
        for (Method operation : declared) {
            var arguments = Stream.of(operation.getParameterTypes()).map(type -> argument(type, root)).toArray();
            results.add((GitResult<?>) operation.invoke(operations, arguments));
        }
        return results;
    }

    /** The argument of an operation by its type: every path is the root, every input names it. */
    private static Object argument(Class<?> type, Path root) {
        if (type == Path.class) {
            return root;
        }
        if (type == String.class) {
            return name();
        }
        if (type == boolean.class) {
            return false;
        }
        if (type == GitCommitInput.class) {
            return input(root);
        }
        if (type == WorktreeAddInput.class) {
            return addition(root);
        }
        throw new IllegalStateException("no argument for the type " + type.getName());
    }

    /** What a test does when the commit under test has written the index for the n-th time. */
    @FunctionalInterface
    private interface IndexWrite {

        void written(int write) throws IOException;
    }

    /**
     * Commits every change of the working tree while the test is told each write of its index: JGit 8.0.0
     * {@code DirCache.commit} tells the listeners of {@code Repository.getGlobalListenerList()} after it replaced the
     * index file with content that differs from the one it read. The commit opens its own repository, so this is the
     * one place a test reaches the steps between its writes; an exception the test throws there leaves the write that
     * was told.
     */
    private GitResult<GitCommitInfo> commitObserving(Path root, IndexWrite onWrite) {
        var writes = new AtomicInteger();
        var handle = Repository.getGlobalListenerList().addIndexChangedListener(event -> {
            if (!root.equals(event.getRepository().getWorkTree().toPath())) {
                return;
            }
            try {
                onWrite.written(writes.incrementAndGet());
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        });
        try {
            return operations.commit(input(root));
        } finally {
            handle.remove();
        }
    }

    /** Deletes a directory with everything below it. */
    private static void deleteDirectory(Path directory) throws IOException {
        try (Stream<Path> paths = Files.walk(directory)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(path);
            }
        }
    }

    @Nested
    @DisplayName("sparse checkout")
    class SparseCheckout {

        /**
         * A sparse checkout of git: the root, a file inside the cone and a file outside it, which the working tree does
         * not hold.
         */
        private record Sparse(Path root, String inside, String outside, String outsideDirectory) {
        }

        private Sparse sparse(Repository source, String... options) throws Exception {
            assumeTrue(git.installed(), "a git binary is installed");
            var root = mainTree(source, temp).root();
            var insideDirectory = name();
            var outsideDirectory = name();
            var inside = insideDirectory + "/" + name();
            var outside = outsideDirectory + "/" + name();
            for (String file : List.of(inside, outside)) {
                Files.createDirectories(root.resolve(file).getParent());
                Files.writeString(root.resolve(file), content() + "\n");
            }
            commitAll(root);
            // git takes a file out of the working tree only when the index says it is unchanged, and the index JGit
            // wrote holds no file data git trusts
            assumeTrue(git.succeeds(List.of("-C", root.toString(), "update-index", "-q", "--refresh")),
                    "git refreshes the index");
            var command = new ArrayList<>(List.of("-C", root.toString(), "sparse-checkout", "set"));
            command.addAll(List.of(options));
            command.add(insideDirectory);
            assumeTrue(git.succeeds(command), "git makes the sparse checkout");
            assertFalse(Files.exists(root.resolve(outside)), "git removed the file outside the cone");
            return new Sparse(root, inside, outside, outsideDirectory);
        }

        @Test
        @DisplayName("GDR-CORE-13: a commit of one edit keeps every file outside the cone")
        void commitKeepsFilesOutsideTheCone(@LocalRepository Repository source) throws Exception {
            var sparse = sparse(source);
            var before = tree(sparse.root(), Constants.HEAD);
            var indexBefore = index(sparse.root());
            edit(sparse.root().resolve(sparse.inside()));

            var result = operations.commit(input(sparse.root()));

            var after = tree(sparse.root(), Constants.HEAD);
            var indexAfter = index(sparse.root());
            var status = operations.worktreeStatus(sparse.root());
            assertAll(
                    () -> assertEquals(GitOutcome.OK, result.outcome(), "the edit is committed: " + result.detail()),
                    () -> assertEquals(before.keySet(), after.keySet(), "no file left the commit"),
                    () -> assertEquals(before.get(sparse.outside()), after.get(sparse.outside()),
                            "the file outside the cone is the one it was"),
                    () -> assertNotEquals(before.get(sparse.inside()), after.get(sparse.inside()),
                            "the edit is in the commit"),
                    () -> assertEquals(indexBefore.stream().filter(entry -> entry.endsWith(" outside")).toList(),
                            indexAfter.stream().filter(entry -> entry.endsWith(" outside")).toList(),
                            "the index holds every entry outside the cone, marked as before"),
                    () -> assertTrue(indexBefore.stream().anyMatch(entry -> entry.startsWith(sparse.outside() + " ")
                            && entry.endsWith(" outside")), "the arrangement marked the file outside the cone"),
                    () -> assertFalse(Files.exists(sparse.root().resolve(sparse.outside())),
                            "the working tree still does not hold the file outside the cone"),
                    () -> assertEquals(new WorktreeStatus(Set.of(), Set.of(), Set.of(), Set.of(), Set.of()),
                            status.value(), "the working tree is clean after the commit"));
        }

        @Test
        @DisplayName("GDR-CORE-13: a linked working tree at a path outside the cone does not refuse the commit")
        void linkedTreeOutsideTheConeDoesNotRefuse(@LocalRepository Repository source) throws Exception {
            var sparse = sparse(source);
            var before = tree(sparse.root(), Constants.HEAD);
            var added = operations.worktreeAdd(WorktreeAddInput.builder().root(sparse.root())
                    .path(sparse.root().resolve(sparse.outsideDirectory())).branch(name()).createBranch(true)
                    .startPoint(Constants.HEAD).build());
            edit(sparse.root().resolve(sparse.inside()));

            var result = operations.commit(input(sparse.root()));

            var after = tree(sparse.root(), Constants.HEAD);
            assertAll(
                    () -> assertEquals(GitOutcome.OK, added.outcome(), "the linked tree is added: " + added.detail()),
                    () -> assertEquals(GitOutcome.OK, result.outcome(), "the edit is committed: " + result.detail()),
                    () -> assertEquals(before.keySet(), after.keySet(),
                            "no file left the commit and the linked root is not in it"),
                    () -> assertEquals(before.get(sparse.outside()), after.get(sparse.outside()),
                            "the file outside the cone is the one it was"),
                    () -> assertNotEquals(before.get(sparse.inside()), after.get(sparse.inside()),
                            "the edit is in the commit"));
        }

        @Test
        @DisplayName("GDR-CORE-13: an unchanged sparse tree has nothing to commit and keeps its index")
        void unchangedIsNothingToCommit(@LocalRepository Repository source) throws Exception {
            var sparse = sparse(source);
            var headBefore = head(sparse.root());
            var indexBefore = index(sparse.root());

            var result = operations.commit(input(sparse.root()));

            var headAfter = head(sparse.root());
            var indexAfter = index(sparse.root());
            assertAll(
                    () -> assertEquals(GitOutcome.NOTHING_TO_COMMIT, result.outcome(), "nothing differs from HEAD"),
                    () -> assertEquals(headBefore, headAfter, "no commit is written"),
                    () -> assertEquals(indexBefore, indexAfter, "the index is as it was"));
        }

        @Test
        @DisplayName("GDR-CORE-20: a listed path outside the cone is refused and deletes nothing")
        void listedPathOutsideTheConeRefused(@LocalRepository Repository source) throws Exception {
            var sparse = sparse(source);
            edit(sparse.root().resolve(sparse.inside()));
            var headBefore = head(sparse.root());
            var indexBefore = index(sparse.root());

            var alone = operations.commit(input(sparse.root(), sparse.outside()));
            var second = operations.commit(input(sparse.root(), sparse.inside(), sparse.outside()));

            var headAfter = head(sparse.root());
            var indexAfter = index(sparse.root());
            assertAll(
                    () -> assertEquals(List.of(GitOutcome.PATH_REFUSED + " paths[0]: outside the sparse checkout",
                                    GitOutcome.PATH_REFUSED + " paths[1]: outside the sparse checkout"),
                            answers(List.of(alone, second)), "the path is refused by its place in the list"),
                    () -> assertEquals(headBefore, headAfter, "no commit is written"),
                    () -> assertEquals(indexBefore, indexAfter, "nothing is staged"));
        }

        @Test
        @DisplayName("GDR-CORE-20: a listed path inside the cone is committed and keeps every file outside it")
        void listedPathInsideTheConeCommitted(@LocalRepository Repository source) throws Exception {
            var sparse = sparse(source);
            var before = tree(sparse.root(), Constants.HEAD);
            edit(sparse.root().resolve(sparse.inside()));

            var result = operations.commit(input(sparse.root(), sparse.inside()));

            var after = tree(sparse.root(), Constants.HEAD);
            assertAll(
                    () -> assertEquals(GitOutcome.OK, result.outcome(), "the edit is committed: " + result.detail()),
                    () -> assertEquals(before.keySet(), after.keySet(), "no file left the commit"),
                    () -> assertEquals(before.get(sparse.outside()), after.get(sparse.outside()),
                            "the file outside the cone is the one it was"));
        }

        @Test
        @DisplayName("GDR-CORE-13: a file in the place of a directory outside the cone is refused, nothing staged")
        void fileInThePlaceOfADirectoryOutsideTheConeRefused(@LocalRepository Repository source) throws Exception {
            var sparse = sparse(source);
            Files.writeString(sparse.root().resolve(sparse.outsideDirectory()), content() + "\n");
            var headBefore = head(sparse.root());
            var indexBefore = index(sparse.root());

            var result = operations.commit(input(sparse.root()));

            var headAfter = head(sparse.root());
            var indexAfter = index(sparse.root());
            assertAll(
                    () -> assertEquals(GitOutcome.PATH_REFUSED, result.outcome(), "the commit is refused"),
                    () -> assertEquals("sparse checkout: a path of the working tree collides with an entry outside it",
                            result.detail(), "the detail names the rule and no path"),
                    () -> assertEquals(headBefore, headAfter, "no commit is written"),
                    () -> assertEquals(indexBefore, indexAfter, "the index is as it was"));
        }

        @Test
        @DisplayName("GDR-CORE-13: a directory in the place of a file outside the sparse checkout is refused, nothing "
                + "staged")
        void directoryInThePlaceOfAFileOutsideRefused(@LocalRepository Repository source) throws Exception {
            assumeTrue(git.installed(), "a git binary is installed");
            var main = mainTree(source, temp);
            var outside = main.files().getFirst();
            assumeTrue(git.succeeds(List.of("-C", main.root().toString(), "update-index", "-q", "--refresh")),
                    "git refreshes the index");
            assumeTrue(git.succeeds(List.of("-C", main.root().toString(), "sparse-checkout", "set", "--no-cone", "/*",
                    "!/" + outside)), "git makes the sparse checkout of patterns");
            assertFalse(Files.exists(main.root().resolve(outside)), "git removed the file outside the patterns");
            Files.writeString(Files.createDirectories(main.root().resolve(outside)).resolve(name()), content() + "\n");
            var headBefore = head(main.root());
            var indexBefore = index(main.root());

            var result = operations.commit(input(main.root()));

            var headAfter = head(main.root());
            var indexAfter = index(main.root());
            assertAll(
                    () -> assertEquals(List.of(GitOutcome.PATH_REFUSED
                                    + " sparse checkout: a path of the working tree collides with an entry outside it"),
                            answers(List.of(result)), "the commit is refused with the rule"),
                    () -> assertEquals(headBefore, headAfter, "no commit is written"),
                    () -> assertEquals(indexBefore, indexAfter, "the index is as it was"));
        }

        @Test
        @DisplayName("GDR-CORE-13: a second staging call that fails leaves the index as it was and deletes nothing")
        void secondStagingFailureRestoresTheIndex(@LocalRepository Repository source) throws Exception {
            assumeTrue(FileSystems.getDefault().supportedFileAttributeViews().contains("posix"), "POSIX permissions");
            var sparse = sparse(source);
            var inside = sparse.root().resolve(sparse.inside());
            var committed = Files.readAllBytes(inside);
            var treeBefore = tree(sparse.root(), Constants.HEAD);
            var indexBefore = index(sparse.root());
            var staged = new ArrayList<List<String>>();
            GitResult<GitCommitInfo> failed;
            try {
                // the first staging call wrote the index: a file inside the cone is now changed and cannot be read,
                // so the second call fails at it
                failed = commitObserving(sparse.root(), write -> {
                    if (write == 1) {
                        staged.add(index(sparse.root()));
                        Files.writeString(inside, content() + "\n");
                        Files.setPosixFilePermissions(inside, PosixFilePermissions.fromString("---------"));
                        assumeFalse(Files.isReadable(inside), "the permissions deny the access to this user");
                    }
                });
            } finally {
                Files.setPosixFilePermissions(inside, PosixFilePermissions.fromString("rw-------"));
                Files.write(inside, committed);
            }
            var indexAfter = index(sparse.root());

            var following = operations.commit(input(sparse.root()));

            var treeAfter = tree(sparse.root(), Constants.HEAD);
            assertAll(
                    () -> assertEquals(List.of(GitOutcome.FAILED + " JGitInternalException",
                                    GitOutcome.NOTHING_TO_COMMIT + " no changes"), answers(List.of(failed, following)),
                            "the call fails, and the commit of every change after it finds nothing"),
                    () -> assertEquals(1, staged.size(), "the first staging call wrote the index once"),
                    () -> assertNotEquals(indexBefore, staged.getFirst(),
                            "the first staging call dropped the entry outside the cone"),
                    () -> assertEquals(indexBefore, indexAfter, "the index is as it was before the call"),
                    () -> assertEquals(treeBefore, treeAfter, "every file outside the cone is still in HEAD"),
                    () -> assertTrue(treeAfter.containsKey(sparse.outside()),
                            "the arrangement committed a file outside the cone"));
        }

        @Test
        @DisplayName("GDR-CORE-13: a first staging call that fails after its write leaves the index as it was")
        void firstStagingFailureRestoresTheIndex(@LocalRepository Repository source) throws Exception {
            var sparse = sparse(source);
            edit(sparse.root().resolve(sparse.inside()));
            var indexBefore = index(sparse.root());
            var message = name();

            var failed = commitObserving(sparse.root(), write -> {
                if (write == 1) {
                    throw new JGitInternalException(message);
                }
            });

            var indexAfter = index(sparse.root());
            assertAll(
                    () -> assertEquals(List.of(GitOutcome.FAILED + " JGitInternalException"), answers(List.of(failed)),
                            "the call fails with the exception class"),
                    () -> assertEquals(indexBefore, indexAfter, "the index is as it was before the call"));
        }

        @Test
        @DisplayName("GDR-CORE-13: a put-back that fails leaves the index as it was, the edit unstaged")
        void putBackFailureRestoresTheIndex(@LocalRepository Repository source) throws Exception {
            var sparse = sparse(source);
            var treeBefore = tree(sparse.root(), Constants.HEAD);
            edit(sparse.root().resolve(sparse.inside()));
            var indexBefore = index(sparse.root());
            var message = name();

            // the first write is the staging's, the second the put-back's
            var failed = commitObserving(sparse.root(), write -> {
                if (write == 2) {
                    throw new JGitInternalException(message);
                }
            });

            var indexAfter = index(sparse.root());
            var following = operations.commit(input(sparse.root()));
            var treeAfter = tree(sparse.root(), Constants.HEAD);
            assertAll(
                    () -> assertEquals(List.of(GitOutcome.FAILED + " JGitInternalException", GitOutcome.OK + " null"),
                            answers(List.of(failed, following)), "the call fails, and the commit after it succeeds"),
                    () -> assertEquals(indexBefore, indexAfter, "the index is as it was before the call"),
                    () -> assertEquals(treeBefore.keySet(), treeAfter.keySet(), "no file left the commit"),
                    () -> assertNotEquals(treeBefore.get(sparse.inside()), treeAfter.get(sparse.inside()),
                            "the edit is in the commit"));
        }

        @Test
        @DisplayName("GDR-CORE-13: an index another process keeps locked is not written back")
        void lockedIndexIsNotWrittenBack(@LocalRepository Repository source) throws Exception {
            var sparse = sparse(source);
            var indexBefore = index(sparse.root());
            var lock = sparse.root().resolve(Constants.DOT_GIT).resolve("index.lock");
            GitResult<GitCommitInfo> failed;
            try {
                // the lock is taken after the first staging call wrote the index, and kept
                failed = commitObserving(sparse.root(), write -> {
                    if (write == 1) {
                        Files.createFile(lock);
                    }
                });
            } finally {
                Files.deleteIfExists(lock);
            }

            var indexAfter = index(sparse.root());
            assertAll(
                    () -> assertEquals(List.of(GitOutcome.FAILED + " JGitInternalException"), answers(List.of(failed)),
                            "the call fails with the exception class"),
                    () -> assertEquals(indexBefore.stream().filter(entry -> !entry.endsWith(" outside")).toList(),
                            indexAfter, "the index holds what the first staging call wrote"));
        }

        @Test
        @DisplayName("GDR-CORE-13: a sparse index fails the commit and the status, nothing written")
        void sparseIndexFails(@LocalRepository Repository source) throws Exception {
            var sparse = sparse(source, "--sparse-index");
            var indexFile = sparse.root().resolve(Constants.DOT_GIT).resolve("index");
            var indexBefore = Files.readAllBytes(indexFile);
            edit(sparse.root().resolve(sparse.inside()));
            var headBefore = head(sparse.root());

            var committed = operations.commit(input(sparse.root()));
            var status = operations.worktreeStatus(sparse.root());

            var headAfter = head(sparse.root());
            assertAll(
                    () -> assertEquals(List.of(GitOutcome.FAILED + " CorruptObjectException",
                                    GitOutcome.FAILED + " JGitInternalException"), answers(List.of(committed, status)),
                            "the commit and the status fail at the index JGit cannot read"),
                    () -> assertEquals(headBefore, headAfter, "no commit is written"),
                    () -> assertArrayEquals(indexBefore, Files.readAllBytes(indexFile), "the index is not written"));
        }
    }

    @Nested
    @DisplayName("registered linked working trees")
    class RegisteredRoots {

        @Test
        @DisplayName("GDR-CORE-13: a registration whose directory is gone hides no change of the main working tree")
        void staleRegistrationHidesNoChange(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var added = operations.worktreeAdd(addition(main.root()));
            var linked = Objects.requireNonNull(added.value(), "the working tree is added: " + added.detail()).path();
            deleteDirectory(linked);
            var created = main.root().relativize(linked) + "/" + name();
            Files.createDirectories(linked);
            Files.writeString(main.root().resolve(created), content() + "\n");

            var creation = operations.commit(input(main.root()));
            var afterCreation = tree(main.root(), Constants.HEAD);
            edit(main.root().resolve(created));
            var change = operations.commit(input(main.root()));
            var afterChange = tree(main.root(), Constants.HEAD);
            Files.delete(main.root().resolve(created));
            var deletion = operations.commit(input(main.root()));
            var afterDeletion = tree(main.root(), Constants.HEAD);

            var listed = Objects.requireNonNull(operations.worktreeList(main.root()).value(), "the list");
            assertAll(
                    () -> assertEquals(Collections.nCopies(3, GitOutcome.OK + " null"),
                            answers(List.of(creation, change, deletion)), "each change is committed"),
                    () -> assertTrue(afterCreation.containsKey(created), "the commit holds the created file"),
                    () -> assertNotEquals(afterCreation.get(created), afterChange.get(created),
                            "the commit holds the changed file"),
                    () -> assertFalse(afterDeletion.containsKey(created), "the commit holds the deletion"),
                    () -> assertEquals(List.of(false, true), listed.stream().map(Worktree::prunable).toList(),
                            "the registration is still there, its directory gone"));
        }

        @Test
        @DisplayName("GDR-CORE-13: a linked working tree whose directory goes while the commit stages is left out")
        void rootRemovedDuringTheStagingIsLeftOut(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var added = operations.worktreeAdd(addition(main.root()));
            var linked = Objects.requireNonNull(added.value(), "the working tree is added: " + added.detail()).path();
            var treeBefore = tree(main.root(), Constants.HEAD);
            var edited = main.files().getFirst();
            edit(main.root().resolve(edited));
            var removals = new AtomicInteger();

            // the first staging call staged the root as a gitlink; its directory goes before the roots are unstaged
            var result = commitObserving(main.root(), write -> {
                if (write == 1) {
                    deleteDirectory(linked);
                    removals.incrementAndGet();
                }
            });

            var treeAfter = tree(main.root(), Constants.HEAD);
            assertAll(
                    () -> assertEquals(List.of(GitOutcome.OK + " null"), answers(List.of(result)),
                            "the edit is committed"),
                    () -> assertEquals(1, removals.get(), "the directory went after the first staging call"),
                    () -> assertEquals(treeBefore.keySet(), treeAfter.keySet(), "the linked root is not in the commit"),
                    () -> assertNotEquals(treeBefore.get(edited), treeAfter.get(edited), "the edit is in the commit"));
        }

        @Test
        @DisplayName("GDR-CORE-13: one registered root inside another ends in a result and keeps the entries below")
        void nestedRootsEndInAResult(@LocalRepository Repository source) throws Exception {
            assumeTrue(git.installed(), "a git binary is installed");
            var main = mainTree(source, temp);
            var outer = name();
            var inner = outer + "/" + name();
            var below = inner + "/" + name();
            Files.createDirectories(main.root().resolve(inner));
            Files.writeString(main.root().resolve(below), content() + "\n");
            commitAll(main.root());
            deleteDirectory(main.root().resolve(outer));
            for (String root : List.of(outer, inner)) {
                assertTrue(git.succeeds(List.of("-C", main.root().toString(), "worktree", "add", "-b", name(),
                        main.root().resolve(root).toString())), "git adds the linked working tree");
            }
            var treeBefore = tree(main.root(), Constants.HEAD);
            var edited = main.files().getFirst();
            edit(main.root().resolve(edited));

            var result = operations.commit(input(main.root()));

            var treeAfter = tree(main.root(), Constants.HEAD);
            assertAll(
                    () -> assertEquals(List.of(GitOutcome.OK + " null"), answers(List.of(result)),
                            "the edit is committed"),
                    () -> assertEquals(treeBefore.keySet(), treeAfter.keySet(),
                            "no linked root is in the commit and no file below one left it"),
                    () -> assertEquals(treeBefore.get(below), treeAfter.get(below),
                            "the file below both roots is the one it was"),
                    () -> assertNotEquals(treeBefore.get(edited), treeAfter.get(edited), "the edit is in the commit"));
        }
    }

    @Nested
    @DisplayName("reftable")
    class Reftable {

        private static final String REFUSED = GitOutcome.REFUSED_BY_POLICY
                + " a linked working tree of a reftable repository";

        /** A {@code reftable} repository of git with one commit, made through the library in its main working tree. */
        private Path reftable() throws IOException, InterruptedException {
            assumeTrue(git.installed(), "a git binary is installed");
            var created = temp.resolve(name());
            assumeTrue(git.succeeds(List.of("init", "--ref-format=reftable", created.toString())),
                    "git creates a reftable repository");
            var root = created.toRealPath();
            Files.writeString(root.resolve(name()), content() + "\n");
            var first = operations.commit(input(root));
            assertEquals(GitOutcome.OK, first.outcome(), "the main working tree commits: " + first.detail());
            return root;
        }

        /** A linked working tree git adds on a new branch, inside the main one. */
        private Path linkedByGit(Path root, String branch) throws IOException, InterruptedException {
            var linked = root.resolve(name());
            assertTrue(git.succeeds(List.of("-C", root.toString(), "worktree", "add", "-b", branch,
                    linked.toString())), "git adds the linked working tree");
            return linked;
        }

        /** What git prints for the arguments in a working tree; the run must succeed. */
        private String read(Path root, String... arguments) throws IOException, InterruptedException {
            var command = new ArrayList<>(List.of("-C", root.toString()));
            command.addAll(List.of(arguments));
            var run = git.run(command).orElseThrow();
            assertEquals(0, run.exitCode(), "git " + String.join(" ", arguments));
            return run.output();
        }

        /** Every reference of the repository with its commit, and the branch of the main working tree. */
        private String references(Path root) throws IOException, InterruptedException {
            return read(root, "for-each-ref") + read(root, "symbolic-ref", Constants.HEAD);
        }

        @Test
        @DisplayName("GDR-CORE-12: every operation on a linked working tree git made is refused, and no branch moves")
        void linkedTreeOfGitRefused() throws Exception {
            var root = reftable();
            var branch = name();
            var linked = linkedByGit(root, branch);
            Files.writeString(linked.resolve(name()), content() + "\n");
            var referencesBefore = references(root);
            var linkedBefore = read(linked, "status", "--porcelain", "--branch");

            var onLinkedRoot = everyOperation(linked);
            var removedFromMain = operations.worktreeRemove(root, linked);

            var referencesAfter = references(root);
            var linkedAfter = read(linked, "status", "--porcelain", "--branch");
            assertAll(
                    () -> assertEquals(Collections.nCopies(onLinkedRoot.size(), REFUSED), answers(onLinkedRoot),
                            "commit, status, list, release, addition and removal with the linked root are refused"),
                    () -> assertEquals(List.of(REFUSED), answers(List.of(removedFromMain)),
                            "the removal of the linked working tree from the main one is refused"),
                    () -> assertEquals(referencesBefore, referencesAfter, "no branch moves"),
                    () -> assertEquals(linkedBefore, linkedAfter,
                            "the linked working tree keeps its branch and its uncommitted file"));
        }

        @Test
        @DisplayName("GDR-CORE-12: an addition to a reftable repository is refused, nothing created")
        void additionRefused() throws Exception {
            var root = reftable();
            var input = addition(root);
            var referencesBefore = references(root);
            Set<Path> before;
            try (Stream<Path> paths = Files.walk(root)) {
                before = paths.collect(Collectors.toSet());
            }

            var result = operations.worktreeAdd(input);

            Set<Path> after;
            try (Stream<Path> paths = Files.walk(root)) {
                after = paths.collect(Collectors.toSet());
            }
            var referencesAfter = references(root);
            assertAll(
                    () -> assertEquals(List.of(REFUSED), answers(List.of(result)), "the addition is refused"),
                    () -> assertEquals(before, after, "no file is created"),
                    () -> assertEquals(referencesBefore, referencesAfter, "no branch is created or moved"));
        }

        @Test
        @DisplayName("GDR-CORE-12: the main working tree lists, reports and commits as in a repository of files")
        void mainTreeWorks() throws Exception {
            var root = reftable();
            var branch = name();
            var linked = linkedByGit(root, branch);
            var linkedBranchBefore = read(root, "rev-parse", Constants.R_HEADS + branch);
            var mainBranch = read(root, "symbolic-ref", "--short", Constants.HEAD).strip();
            Files.writeString(root.resolve(name()), content() + "\n");

            var status = operations.worktreeStatus(root);
            var committed = operations.commit(input(root));
            var listed = operations.worktreeList(root);

            var mainHead = read(root, "rev-parse", Constants.HEAD).strip();
            var linkedBranchAfter = read(root, "rev-parse", Constants.R_HEADS + branch);
            var worktrees = Objects.requireNonNull(listed.value(), "the working trees are listed: " + listed.detail());
            var committedId = Objects.requireNonNull(committed.value(), "the commit: " + committed.detail()).id();
            assertAll(
                    () -> assertEquals(GitOutcome.OK, status.outcome(), "the status of the main working tree"),
                    () -> assertEquals(mainHead, committedId, "the commit is the head of the main working tree"),
                    () -> assertEquals(linkedBranchBefore, linkedBranchAfter, "the other branch does not move"),
                    () -> assertEquals(List.of(root, linked), worktrees.stream().map(Worktree::path).toList(),
                            "the main and the linked working tree are listed"),
                    () -> assertEquals(mainBranch, worktrees.getFirst().branch(), "the branch of the main tree"),
                    () -> assertEquals(mainHead, worktrees.getFirst().head(), "the head of the main tree"),
                    () -> assertNull(worktrees.getLast().branch(),
                            "the branch of a linked tree is in a table the library does not read"),
                    () -> assertNull(worktrees.getLast().head(), "so is its head"));
        }
    }

    @Nested
    @DisplayName("root without a working tree")
    class RootWithoutWorkingTree {

        @Test
        @DisplayName("GDR-CORE-12: an operation with the root of a removed working tree is not a repository and leaves "
                + "the main working tree as it is")
        void removedRootIsNoRepository(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var added = operations.worktreeAdd(addition(main.root()));
            var linked = Objects.requireNonNull(added.value(), "the working tree is added: " + added.detail()).path();
            assertEquals(GitOutcome.OK, operations.worktreeRemove(main.root(), linked).outcome(),
                    "the working tree is removed");
            var unfinished = name();
            Files.writeString(main.root().resolve(unfinished), content() + "\n");
            var headBefore = head(main.root());
            var indexBefore = index(main.root());

            var removed = everyOperation(linked);
            var emptyDirectory = everyOperation(Files.createDirectories(linked));
            var file = everyOperation(main.root().resolve(main.files().getFirst()));
            var gitDirectory = everyOperation(main.root().resolve(Constants.DOT_GIT));

            var headAfter = head(main.root());
            var indexAfter = index(main.root());
            var status = operations.worktreeStatus(main.root());
            assertAll(
                    () -> assertEquals(Collections.nCopies(removed.size(), GitOutcome.NOT_A_REPOSITORY + " " + linked),
                            answers(removed), "the root of the removed working tree holds no repository"),
                    () -> assertEquals(Collections.nCopies(removed.size(), GitOutcome.NOT_A_REPOSITORY + " " + linked),
                            answers(emptyDirectory), "a directory below the main root holds no repository"),
                    () -> assertEquals(Set.of(GitOutcome.NOT_A_REPOSITORY),
                            file.stream().map(GitResult::outcome).collect(Collectors.toSet()),
                            "a file holds no repository"),
                    () -> assertEquals(Set.of(GitOutcome.NOT_A_REPOSITORY),
                            gitDirectory.stream().map(GitResult::outcome).collect(Collectors.toSet()),
                            "the git directory is no working-tree root"),
                    () -> assertEquals(headBefore, headAfter, "the branch of the main working tree does not move"),
                    () -> assertEquals(indexBefore, indexAfter, "nothing is staged in the main working tree"),
                    () -> assertEquals(Set.of(unfinished), Objects.requireNonNull(status.value()).untracked(),
                            "the uncommitted file of the main working tree is still uncommitted"));
        }

        @Test
        @DisplayName("GDR-CORE-12: a root whose .git entry cannot be inspected fails and is not taken for absent")
        void deniedAccessFails(@LocalRepository Repository source) throws Exception {
            assumeTrue(FileSystems.getDefault().supportedFileAttributeViews().contains("posix"), "POSIX permissions");
            var main = mainTree(source, temp);
            var closed = Files.createDirectories(main.root().resolve(name()));
            var headBefore = head(main.root());
            Files.setPosixFilePermissions(closed, PosixFilePermissions.fromString("---------"));
            try {
                assumeFalse(Files.isExecutable(closed), "the permissions deny the access to this user");

                var results = List.<GitResult<?>>of(operations.commit(input(closed)),
                        operations.worktreeStatus(closed), operations.worktreeList(closed),
                        operations.releaseBranchReservation(closed, name()));

                var headAfter = head(main.root());
                assertAll(
                        () -> assertEquals(Collections.nCopies(4, GitOutcome.FAILED + " AccessDeniedException"),
                                answers(results), "a denied access is a failure with the exception class"),
                        () -> assertEquals(headBefore, headAfter, "the branch of the main working tree does not move"));
            } finally {
                Files.setPosixFilePermissions(closed, PosixFilePermissions.fromString("rwx------"));
            }
        }
    }
}
