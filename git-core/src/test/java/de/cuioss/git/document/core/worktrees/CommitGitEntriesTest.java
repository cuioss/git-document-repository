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
import static de.cuioss.git.document.core.worktrees.CommitListedPathsTest.index;
import static de.cuioss.git.document.core.worktrees.CommitListedPathsTest.input;
import static de.cuioss.git.document.core.worktrees.CommitListedPathsTest.tree;
import static de.cuioss.git.document.core.worktrees.JGitWorktreeOperationsTest.mainTree;
import static de.cuioss.git.document.core.worktrees.JGitWorktreeOperationsTest.name;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.Objects;
import java.util.stream.Stream;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitResult;
import de.cuioss.git.document.core.worktrees.JGitWorktreeOperationsTest.MainTree;
import de.cuioss.git.document.core.worktrees.WorktreeOperations.WorktreeAddInput;
import de.cuioss.git.document.testing.HermeticGitConfiguration;
import de.cuioss.git.document.testing.LocalRepository;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.errors.GitAPIException;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.Repository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * The commit from a working tree that holds a directory with a {@code .git} entry (GDR-CORE-13, GDR-CORE-20). JGit
 * 8.0.0 {@code FileTreeIterator} reports such a directory as a submodule and does not walk into it, and
 * {@code WorkingTreeIterator.idSubmodule} gives it the null id when no commit can be read behind the entry. A commit of
 * every change therefore writes no such entry, and a listed path below such a directory is refused.
 */
@HermeticGitConfiguration
@EnableGeneratorController
@DisplayName("commit beside a directory with a .git entry")
class CommitGitEntriesTest {

    /** The detail of a commit of every change refused for a directory no commit can be read from. */
    private static final String NO_COMMIT = "a directory with a .git entry holds no commit";

    /** The detail of a listed path below a directory with a {@code .git} entry, after its place in the list. */
    private static final String BELOW_GIT_ENTRY = "below a directory with a .git entry";

    @TempDir
    Path temp;

    private JGitWorktreeOperations operations;

    @BeforeEach
    void createOperations() {
        operations = new JGitWorktreeOperations();
    }

    private static String head(Path root) throws IOException {
        try (Git git = Git.open(root.toFile())) {
            return Objects.requireNonNull(git.getRepository().resolve(Constants.HEAD), "the head").name();
        }
    }

    /** The id git gives the content of a file as a blob. */
    private static String blobId(Path file) throws IOException {
        try (var inserter = new ObjectInserter.Formatter()) {
            return inserter.idFor(Constants.OBJ_BLOB, Files.readAllBytes(file)).name();
        }
    }

    /** Adds a linked working tree on a new branch at {@code HEAD} and returns its root. */
    private Path linked(MainTree main) {
        var added = operations.worktreeAdd(WorktreeAddInput.builder().root(main.root())
                .path(main.root().resolve(name())).branch(name()).createBranch(true).startPoint(Constants.HEAD)
                .build());
        return Objects.requireNonNull(added.value(), "the working tree is added: " + added.detail()).path();
    }

    private static void deleteDirectory(Path directory) throws IOException {
        try (Stream<Path> paths = Files.walk(directory)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(path);
            }
        }
    }

    /** A directory with a {@code .git} entry JGit 8.0.0 reads no commit from; each holds one file. */
    enum Unreadable {

        /** An empty {@code .git} file, as an addition leaves it whose process ended after it claimed its target. */
        EMPTY_GIT_FILE {
            @Override
            Path arrange(CommitGitEntriesTest test, MainTree main) throws IOException {
                var directory = Files.createDirectories(main.root().resolve(JGitWorktreeOperationsTest.name()));
                Files.createFile(directory.resolve(Constants.DOT_GIT));
                return directory;
            }
        },

        /** A linked working tree whose administration directory is gone, so its {@code .git} file names nothing. */
        PRUNED_ADMINISTRATION {
            @Override
            Path arrange(CommitGitEntriesTest test, MainTree main) throws IOException {
                var directory = test.linked(main);
                deleteDirectory(main.admin(directory.getFileName().toString()));
                return directory;
            }
        },

        /** A nested repository without a commit, as {@code git init} in a subdirectory leaves it. */
        NESTED_WITHOUT_COMMIT {
            @Override
            Path arrange(CommitGitEntriesTest test, MainTree main) throws GitAPIException {
                var directory = main.root().resolve(JGitWorktreeOperationsTest.name());
                Git.init().setDirectory(directory.toFile()).call().close();
                return directory;
            }
        };

        abstract Path arrange(CommitGitEntriesTest test, MainTree main) throws IOException, GitAPIException;
    }

    @Nested
    @DisplayName("every change")
    class EveryChange {

        @ParameterizedTest(name = "GDR-CORE-13: {0}")
        @EnumSource(Unreadable.class)
        @DisplayName("GDR-CORE-13: a directory whose .git entry gives no commit refuses the commit, no entry with the "
                + "null id is written and the index is as it was")
        void directoryWithoutACommitIsRefused(Unreadable state, @LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var directory = state.arrange(CommitGitEntriesTest.this, main);
            Files.writeString(directory.resolve(name()), content() + "\n");
            edit(main.root().resolve(main.files().getFirst()));
            var headBefore = head(main.root());
            var indexBefore = index(main.root());

            var result = operations.commit(input(main.root()));

            var nullId = FileMode.GITLINK + " " + ObjectId.zeroId().name();
            assertAll(
                    () -> assertEquals(GitResult.of(GitOutcome.PATH_REFUSED, NO_COMMIT), result,
                            "the commit is refused, the detail naming the rule and no path"),
                    () -> assertEquals(headBefore, head(main.root()), "no commit is made"),
                    () -> assertFalse(tree(main.root(), Constants.HEAD).containsValue(nullId),
                            "no commit holds an entry with the null id"),
                    () -> assertFalse(indexBefore.isEmpty(), "the index was read"),
                    () -> assertEquals(indexBefore, index(main.root()), "the index is as it was"));
        }

        @Test
        @DisplayName("GDR-CORE-13: a nested repository with a commit is committed as a submodule at that commit")
        void nestedRepositoryWithACommitIsCommitted(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var nested = name();
            var directory = main.root().resolve(nested);
            Git.init().setDirectory(directory.toFile()).call().close();
            Files.writeString(directory.resolve(name()), content() + "\n");
            commitAll(directory);
            var nestedHead = head(directory);

            var result = operations.commit(input(main.root()));

            assertAll(
                    () -> assertEquals(GitOutcome.OK, result.outcome(), "the commit is made: " + result.detail()),
                    () -> assertEquals(FileMode.GITLINK + " " + nestedHead, tree(main.root(), Constants.HEAD).get(nested),
                            "the directory is the commit of the nested repository"));
        }

        @Test
        @DisplayName("GDR-CORE-13: a directory whose .git entry was removed is committed with its files, in the "
                + "place of the submodule it was recorded as")
        void directoryWithoutItsGitEntryIsCommittedAsFiles(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var nested = name();
            var file = name();
            var directory = main.root().resolve(nested);
            Git.init().setDirectory(directory.toFile()).call().close();
            Files.writeString(directory.resolve(file), content() + "\n");
            commitAll(directory);
            var recorded = operations.commit(input(main.root()));
            var recordedAs = tree(main.root(), Constants.HEAD).get(nested);
            deleteDirectory(directory.resolve(Constants.DOT_GIT));

            var result = operations.commit(input(main.root()));

            var committed = tree(main.root(), Constants.HEAD);
            assertAll(
                    () -> assertEquals(GitOutcome.OK, recorded.outcome(), "the submodule is recorded"),
                    () -> assertNotNull(recordedAs, "as an entry at its directory"),
                    () -> assertEquals(GitOutcome.OK, result.outcome(), "the commit is made: " + result.detail()),
                    () -> assertFalse(committed.containsKey(nested), "the entry of the submodule is gone"),
                    () -> assertEquals(FileMode.REGULAR_FILE + " " + blobId(directory.resolve(file)),
                            committed.get(nested + "/" + file), "the file of the directory is committed"),
                    () -> assertFalse(committed.containsValue(FileMode.GITLINK + " " + ObjectId.zeroId().name()),
                            "no commit holds an entry with the null id"));
        }

        @Test
        @DisplayName("GDR-CORE-13: a repository without a commit at the path of a stale registration is kept out of "
                + "the commit as a linked working tree, and refuses nothing")
        void repositoryAtAStaleRegistrationIsKeptOut(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var linked = linked(main);
            deleteDirectory(linked);
            Git.init().setDirectory(linked.toFile()).call().close();
            Files.writeString(linked.resolve(name()), content() + "\n");
            var edited = main.files().getLast();
            edit(main.root().resolve(edited));
            var treeBefore = tree(main.root(), Constants.HEAD);

            var result = operations.commit(input(main.root()));

            var treeAfter = tree(main.root(), Constants.HEAD);
            assertAll(
                    () -> assertEquals(GitOutcome.OK, result.outcome(),
                            "the rule of the registered root holds: " + result.detail()),
                    () -> assertEquals(treeBefore.keySet(), treeAfter.keySet(),
                            "the directory at the registered path is not in the commit"),
                    () -> assertNotEquals(treeBefore.get(edited), treeAfter.get(edited),
                            "the edit of the main working tree is in the commit"));
        }
    }

    @Nested
    @DisplayName("listed paths")
    class Listed {

        @Test
        @DisplayName("GDR-CORE-20: a listed file of a linked working tree is refused by its place, nothing staged")
        void fileOfALinkedTreeIsRefused(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var file = main.files().getFirst();
            var linked = linked(main);
            edit(main.root().resolve(file));
            edit(linked.resolve(file));
            var below = main.root().relativize(linked.resolve(file)).toString();
            var headBefore = head(main.root());
            var indexBefore = index(main.root());

            var result = operations.commit(input(main.root(), file, below));

            assertAll(
                    () -> assertEquals(GitResult.of(GitOutcome.PATH_REFUSED, "paths[1]: " + BELOW_GIT_ENTRY), result,
                            "the path is refused, the detail naming its place in the list and not its text"),
                    () -> assertEquals(headBefore, head(main.root()), "no commit is made"),
                    () -> assertFalse(indexBefore.isEmpty(), "the index was read"),
                    () -> assertEquals(indexBefore, index(main.root()), "nothing is staged"));
        }

        @Test
        @DisplayName("GDR-CORE-20: a listed file the index holds is refused as well once its directory holds a .git "
                + "entry, and the commit of every change carries it")
        void trackedFileBelowAGitEntryIsRefused(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var directory = Files.createDirectory(main.root().resolve(name()));
            var file = Files.writeString(directory.resolve(name()), content() + "\n");
            commitAll(main.root());
            Git.init().setDirectory(directory.toFile()).call().close();
            edit(file);
            var below = main.root().relativize(file).toString();
            var headBefore = head(main.root());
            var indexBefore = index(main.root());

            var listed = operations.commit(input(main.root(), below));
            var headAfterListed = head(main.root());
            var indexAfterListed = index(main.root());
            var everyChange = operations.commit(input(main.root()));

            var committed = tree(main.root(), Constants.HEAD);
            assertAll(
                    () -> assertEquals(GitResult.of(GitOutcome.PATH_REFUSED, "paths[0]: " + BELOW_GIT_ENTRY), listed,
                            "the listed path is refused"),
                    () -> assertEquals(headBefore, headAfterListed, "no commit is made"),
                    () -> assertEquals(indexBefore, indexAfterListed, "nothing is staged"),
                    () -> assertEquals(GitOutcome.OK, everyChange.outcome(),
                            "JGit 8.0.0 AddCommand walks into a directory the index holds files below: "
                                    + everyChange.detail()),
                    () -> assertEquals(FileMode.REGULAR_FILE + " " + blobId(file), committed.get(below),
                            "the commit of every change carries the edit"),
                    () -> assertFalse(committed.containsValue(FileMode.GITLINK + " " + ObjectId.zeroId().name()),
                            "and no entry with the null id"));
        }

        @ParameterizedTest(name = "GDR-CORE-20: {0}")
        @EnumSource(Unreadable.class)
        @DisplayName("GDR-CORE-20: a listed file below a directory whose .git entry gives no commit is refused by its "
                + "place, nothing staged")
        void fileBelowAnUnreadableEntryIsRefused(Unreadable state, @LocalRepository Repository source)
                throws Exception {
            var main = mainTree(source, temp);
            var directory = state.arrange(CommitGitEntriesTest.this, main);
            var deep = Files.createDirectories(directory.resolve(name())).resolve(name());
            Files.writeString(deep, content() + "\n");
            var below = main.root().relativize(deep).toString();
            var indexBefore = index(main.root());
            var headBefore = head(main.root());

            var result = operations.commit(input(main.root(), below));

            assertAll(
                    () -> assertEquals(GitResult.of(GitOutcome.PATH_REFUSED, "paths[0]: " + BELOW_GIT_ENTRY), result,
                            "the path is refused, whatever lies between it and the directory with the entry"),
                    () -> assertEquals(headBefore, head(main.root()), "no commit is made"),
                    () -> assertEquals(indexBefore, index(main.root()), "nothing is staged"));
        }
    }
}
