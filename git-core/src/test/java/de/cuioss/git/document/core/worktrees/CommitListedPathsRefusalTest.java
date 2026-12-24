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
import static de.cuioss.git.document.core.worktrees.CommitListedPathsTest.ident;
import static de.cuioss.git.document.core.worktrees.CommitListedPathsTest.index;
import static de.cuioss.git.document.core.worktrees.CommitListedPathsTest.input;
import static de.cuioss.git.document.core.worktrees.CommitListedPathsTest.stage;
import static de.cuioss.git.document.core.worktrees.JGitWorktreeOperationsTest.name;
import static de.cuioss.git.document.core.worktrees.JGitWorktreeOperationsTest.symbolicLink;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitResult;
import de.cuioss.git.document.core.RepositoryOperations.GitCommitInfo;
import de.cuioss.git.document.testing.HermeticGitConfiguration;
import de.cuioss.git.document.testing.LocalRepository;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.MergeResult;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.lib.RepositoryState;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The refusals of the commit of listed paths (GDR-CORE-20). Each test lists a path with an edit first and the refused
 * path second, and asserts the outcome, the detail, which names the place in the list and never the path, and that
 * the index is as it was, so nothing was staged. The working trees are prepared with JGit's porcelain API.
 */
@HermeticGitConfiguration
@EnableGeneratorController
@DisplayName("commit of listed paths: refusals")
class CommitListedPathsRefusalTest {

    @TempDir
    Path temp;

    private JGitWorktreeOperations operations;

    @BeforeEach
    void createOperations() {
        operations = new JGitWorktreeOperations();
    }

    /**
     * Commits two different edits of one file on two branches and merges them into a conflict.
     *
     * @return the commit that was merged in
     */
    static String conflict(JGitWorktreeOperationsTest.MainTree main, String file) throws Exception {
        var other = name();
        var root = main.root();
        try (Git git = Git.open(root.toFile())) {
            git.checkout().setCreateBranch(true).setName(other).call();
            Files.writeString(root.resolve(file), content() + "\n" + other + "\n");
            git.commit().setAll(true).setMessage(content()).setAuthor(ident()).setCommitter(ident()).setSign(false)
                    .call();
            git.checkout().setName(main.branch()).call();
            Files.writeString(root.resolve(file), content() + "\n" + main.branch() + "\n");
            git.commit().setAll(true).setMessage(content()).setAuthor(ident()).setCommitter(ident()).setSign(false)
                    .call();
            var theirs = git.getRepository().exactRef(Constants.R_HEADS + other);
            var merge = git.merge().include(theirs).call();
            assertEquals(MergeResult.MergeStatus.CONFLICTING, merge.getMergeStatus(), "the merge conflicts");
            return theirs.getObjectId().name();
        }
    }

    /** A refusal of the path at place 1, with nothing staged: the index and the head are as they were. */
    private void assertRefused(Path root, GitOutcome outcome, String reason, List<String> before, String head,
            GitResult<GitCommitInfo> result) {
        assertAll(
                () -> assertEquals(outcome, result.outcome(), "the outcome"),
                () -> assertEquals("paths[1]: " + reason, result.detail(), "the detail names the place, not the path"),
                () -> assertEquals(before, index(root), "nothing was staged"),
                () -> assertEquals(head, head(root), "no commit was made"));
    }

    private static String head(Path root) throws Exception {
        try (Git git = Git.open(root.toFile())) {
            var head = git.getRepository().resolve(Constants.HEAD);
            return head == null ? "" : head.name();
        }
    }

    static Stream<String> noRepositoryRelativePaths() {
        var name = name();
        return Stream.of("", " ", "/" + name, name + "/", name + "//" + name, "./" + name, name + "/.",
                "../" + name, name + "/../" + name, name + "/..", name + "\\" + name, name + "\0" + name);
    }

    @ParameterizedTest(name = "GDR-CORE-20: [{index}] is no repository-relative path")
    @MethodSource("noRepositoryRelativePaths")
    @DisplayName("GDR-CORE-20: a path that is not repository-relative or leaves the working tree is refused")
    void notRepositoryRelative(String refused, @LocalRepository Repository source) throws Exception {
        var main = JGitWorktreeOperationsTest.mainTree(source, temp);
        var edited = main.files().getFirst();
        edit(main.root().resolve(edited));
        var before = index(main.root());

        var result = operations.commit(input(main.root(), edited, refused));

        assertRefused(main.root(), GitOutcome.PATH_REFUSED, ListedPaths.NOT_RELATIVE, before, main.head().name(),
                result);
    }

    @Test
    @DisplayName("GDR-CORE-20: a directory of the working tree is refused, also one with nothing tracked below it")
    void directory(@LocalRepository Repository source) throws Exception {
        var main = JGitWorktreeOperationsTest.mainTree(source, temp);
        var edited = main.files().getFirst();
        var directory = name();
        edit(main.root().resolve(edited));
        Files.createDirectories(main.root().resolve(directory));
        Files.writeString(main.root().resolve(directory).resolve(name()), content());
        var before = index(main.root());

        var result = operations.commit(input(main.root(), edited, directory));

        assertRefused(main.root(), GitOutcome.PATH_REFUSED, ListedPaths.DIRECTORY, before, main.head().name(),
                result);
    }

    @Test
    @DisplayName("GDR-CORE-20: a path whose parent a symbolic link carries outside the working tree is refused")
    void parentLeavesTheWorkingTree(@LocalRepository Repository source) throws Exception {
        var main = JGitWorktreeOperationsTest.mainTree(source, temp);
        var edited = main.files().getFirst();
        var outside = Files.createDirectories(temp.resolve(name()));
        var file = name();
        Files.writeString(outside.resolve(file), content());
        var link = name();
        symbolicLink(main.root().resolve(link), outside);
        edit(main.root().resolve(edited));
        var before = index(main.root());

        var existing = operations.commit(input(main.root(), edited, link + "/" + file));
        var absent = operations.commit(input(main.root(), edited, link + "/" + name() + "/" + name()));

        assertAll(
                () -> assertRefused(main.root(), GitOutcome.PATH_REFUSED, ListedPaths.PARENT_LEAVES, before,
                        main.head().name(), existing),
                () -> assertRefused(main.root(), GitOutcome.PATH_REFUSED, ListedPaths.PARENT_LEAVES, before,
                        main.head().name(), absent));
    }

    @Test
    @DisplayName("GDR-CORE-20: a path whose parent is a symbolic link without a target is refused")
    void parentWithoutTarget(@LocalRepository Repository source) throws Exception {
        var main = JGitWorktreeOperationsTest.mainTree(source, temp);
        var edited = main.files().getFirst();
        var link = name();
        symbolicLink(main.root().resolve(link), Path.of(name()));
        edit(main.root().resolve(edited));
        var before = index(main.root());

        var result = operations.commit(input(main.root(), edited, link + "/" + name()));

        assertRefused(main.root(), GitOutcome.PATH_REFUSED, ListedPaths.PARENT_LEAVES, before, main.head().name(),
                result);
    }

    @Test
    @DisplayName("GDR-CORE-20: a path below a symbolic link that stays inside the working tree names nothing and is not refused")
    void parentLinkInside(@LocalRepository Repository source) throws Exception {
        var main = JGitWorktreeOperationsTest.mainTree(source, temp);
        var directory = name();
        var file = name();
        var link = name();
        Files.createDirectories(main.root().resolve(directory));
        Files.writeString(main.root().resolve(directory).resolve(file), content());
        symbolicLink(main.root().resolve(link), Path.of(directory));
        var before = index(main.root());

        var result = operations.commit(input(main.root(), link + "/" + file));

        assertAll(
                () -> assertEquals(GitOutcome.NOTHING_TO_COMMIT, result.outcome(),
                        "git tracks no path below a link, so the path names nothing"),
                () -> assertEquals(before, index(main.root()), "the index is as it was"));
    }

    /** Writes the ignore rules of a working tree, one per line. */
    private static void ignore(Path root, String... rules) throws Exception {
        Files.write(root.resolve(Constants.DOT_GIT_IGNORE), List.of(rules));
    }

    @Test
    @DisplayName("GDR-CORE-20: an untracked path an ignore rule excludes is refused, a tracked change listed before it not committed without it")
    void ignoredBesideATrackedChange(@LocalRepository Repository source) throws Exception {
        var main = JGitWorktreeOperationsTest.mainTree(source, temp);
        var edited = main.files().getFirst();
        var ignored = name();
        ignore(main.root(), "/" + ignored);
        Files.writeString(main.root().resolve(ignored), content());
        edit(main.root().resolve(edited));
        var before = index(main.root());

        var result = operations.commit(input(main.root(), edited, ignored));

        assertRefused(main.root(), GitOutcome.PATH_REFUSED, ListedPaths.IGNORED, before, main.head().name(), result);
    }

    @Test
    @DisplayName("GDR-CORE-20: an untracked path an ignore rule excludes, listed alone, is refused and not answered as nothing to commit")
    void ignoredAlone(@LocalRepository Repository source) throws Exception {
        var main = JGitWorktreeOperationsTest.mainTree(source, temp);
        var ignored = name();
        ignore(main.root(), "/" + ignored);
        Files.writeString(main.root().resolve(ignored), content());
        var before = index(main.root());

        var result = operations.commit(input(main.root(), ignored));

        assertAll(
                () -> assertEquals(GitOutcome.PATH_REFUSED, result.outcome(), "the outcome"),
                () -> assertEquals("paths[0]: " + ListedPaths.IGNORED, result.detail(), "the detail names the place"),
                () -> assertEquals(before, index(main.root()), "nothing was staged"),
                () -> assertEquals(main.head().name(), head(main.root()), "no commit was made"));
    }

    @Test
    @DisplayName("GDR-CORE-20: a path below a directory an ignore rule excludes is refused")
    void belowAnIgnoredDirectory(@LocalRepository Repository source) throws Exception {
        var main = JGitWorktreeOperationsTest.mainTree(source, temp);
        var edited = main.files().getFirst();
        var directory = name();
        var ignored = directory + "/" + name() + "/" + name();
        ignore(main.root(), "/" + directory + "/");
        Files.createDirectories(main.root().resolve(ignored).getParent());
        Files.writeString(main.root().resolve(ignored), content());
        edit(main.root().resolve(edited));
        var before = index(main.root());

        var result = operations.commit(input(main.root(), edited, ignored));

        assertRefused(main.root(), GitOutcome.PATH_REFUSED, ListedPaths.IGNORED, before, main.head().name(), result);
    }

    @Test
    @DisplayName("GDR-CORE-20: an ignored path HEAD holds and the index no longer does is refused")
    void ignoredAndRemovedFromTheIndex(@LocalRepository Repository source) throws Exception {
        var main = JGitWorktreeOperationsTest.mainTree(source, temp);
        var edited = main.files().getFirst();
        var removed = main.files().getLast();
        ignore(main.root(), "/" + removed);
        try (Git git = Git.open(main.root().toFile())) {
            git.rm().setCached(true).addFilepattern(removed).call();
        }
        edit(main.root().resolve(edited));
        var before = index(main.root());

        var result = operations.commit(input(main.root(), edited, removed));

        assertRefused(main.root(), GitOutcome.PATH_REFUSED, ListedPaths.IGNORED, before, main.head().name(), result);
    }

    /** A main working tree with a committed directory of two files, one of them in a directory below it. */
    private record Tracked(JGitWorktreeOperationsTest.MainTree main, String directory, String first, String second) {

        void deleteFromTheWorkingTree() throws Exception {
            Files.delete(main.root().resolve(second));
            Files.delete(main.root().resolve(second).getParent());
            Files.delete(main.root().resolve(first));
            Files.delete(main.root().resolve(directory));
        }
    }

    private Tracked trackedDirectory(Repository source, boolean committed) throws Exception {
        var main = JGitWorktreeOperationsTest.mainTree(source, temp);
        var directory = name();
        var first = directory + "/" + name();
        var second = directory + "/" + name() + "/" + name();
        Files.createDirectories(main.root().resolve(second).getParent());
        Files.writeString(main.root().resolve(first), content());
        Files.writeString(main.root().resolve(second), content());
        if (committed) {
            commitAll(main.root());
        } else {
            stage(main.root(), directory);
        }
        return new Tracked(main, directory, first, second);
    }

    @Test
    @DisplayName("GDR-CORE-20: a directory of the index and of HEAD that the working tree no longer holds is refused")
    void trackedDirectoryGone(@LocalRepository Repository source) throws Exception {
        var tracked = trackedDirectory(source, true);
        var root = tracked.main().root();
        var edited = tracked.main().files().getFirst();
        tracked.deleteFromTheWorkingTree();
        edit(root.resolve(edited));
        var before = index(root);
        var head = head(root);

        var result = operations.commit(input(root, edited, tracked.directory()));

        assertRefused(root, GitOutcome.PATH_REFUSED, ListedPaths.TRACKED_DIRECTORY, before, head, result);
    }

    @Test
    @DisplayName("GDR-CORE-20: a directory of the index and of HEAD that a file replaced is refused")
    void trackedDirectoryReplacedByFile(@LocalRepository Repository source) throws Exception {
        var tracked = trackedDirectory(source, true);
        var root = tracked.main().root();
        var edited = tracked.main().files().getFirst();
        tracked.deleteFromTheWorkingTree();
        Files.writeString(root.resolve(tracked.directory()), content());
        edit(root.resolve(edited));
        var before = index(root);
        var head = head(root);

        var result = operations.commit(input(root, edited, tracked.directory()));

        assertRefused(root, GitOutcome.PATH_REFUSED, ListedPaths.TRACKED_DIRECTORY, before, head, result);
    }

    @ParameterizedTest(name = "GDR-CORE-20: committed={0}, replaced by a link={1}")
    @CsvSource({"true,false", "true,true", "false,false", "false,true"})
    @DisplayName("GDR-CORE-20: a path below a directory of the index or of HEAD that a file or a link replaced is refused")
    void parentDirectoryReplaced(boolean committed, boolean link, @LocalRepository Repository source)
            throws Exception {
        var tracked = trackedDirectory(source, committed);
        var root = tracked.main().root();
        var edited = tracked.main().files().getFirst();
        tracked.deleteFromTheWorkingTree();
        if (link) {
            var target = name();
            Files.createDirectories(root.resolve(target));
            symbolicLink(root.resolve(tracked.directory()), Path.of(target));
        } else {
            Files.writeString(root.resolve(tracked.directory()), content());
        }
        edit(root.resolve(edited));
        var before = index(root);
        var head = head(root);

        var result = operations.commit(input(root, edited, tracked.first()));

        assertRefused(root, GitOutcome.PATH_REFUSED, ListedPaths.PARENT_NO_DIRECTORY, before, head, result);
    }

    @ParameterizedTest(name = "GDR-CORE-20: {0}")
    @ValueSource(strings = {Constants.MERGE_HEAD, Constants.CHERRY_PICK_HEAD, Constants.REVERT_HEAD})
    @DisplayName("GDR-CORE-20: listed paths are refused while the repository holds the head of a merge, cherry-pick or revert, whatever state JGit names")
    void headOfAnOperation(String headFile, @LocalRepository Repository source) throws Exception {
        var main = JGitWorktreeOperationsTest.mainTree(source, temp);
        var edited = main.files().getFirst();
        edit(main.root().resolve(edited));
        var head = head(main.root());
        Path gitDir;
        try (Git git = Git.open(main.root().toFile())) {
            gitDir = git.getRepository().getDirectory().toPath();
        }
        // JGit 8.0.0 Repository.getRepositoryState names REBASING for this directory, whatever head file exists
        Files.createDirectories(gitDir.resolve("rebase-apply"));
        Files.writeString(gitDir.resolve(headFile), head + "\n");
        var before = index(main.root());

        var result = operations.commit(input(main.root(), edited));

        assertAll(
                () -> assertEquals(GitResult.of(GitOutcome.CONFLICT, ListedPaths.OPERATION_IN_PROGRESS), result,
                        "refused"),
                () -> assertEquals(before, index(main.root()), "nothing was staged"),
                () -> assertEquals(head, head(main.root()), "no commit was made"),
                () -> assertTrue(Files.exists(gitDir.resolve(headFile)), "the head of the operation is kept"));
    }

    @Test
    @DisplayName("GDR-CORE-20: a head file that holds no object id ends listed paths as FAILED, nothing staged")
    void headFileWithoutAnId(@LocalRepository Repository source) throws Exception {
        var main = JGitWorktreeOperationsTest.mainTree(source, temp);
        var edited = main.files().getFirst();
        edit(main.root().resolve(edited));
        var head = head(main.root());
        try (Git git = Git.open(main.root().toFile())) {
            Files.writeString(git.getRepository().getDirectory().toPath().resolve(Constants.CHERRY_PICK_HEAD),
                    name());
        }
        var before = index(main.root());

        var result = operations.commit(input(main.root(), edited));

        assertAll(
                () -> assertEquals(GitResult.of(GitOutcome.FAILED, "InvalidObjectIdException"), result,
                        "JGit 8.0.0 Repository.readCherryPickHead throws for it"),
                () -> assertEquals(before, index(main.root()), "nothing was staged"),
                () -> assertEquals(head, head(main.root()), "no commit was made"));
    }

    @ParameterizedTest(name = "GDR-CORE-20: interactive rebase={0}")
    @ValueSource(booleans = {false, true})
    @DisplayName("GDR-CORE-20: listed paths are refused while a rebase holds a merge to conclude, and committed during a rebase without one")
    void mergeDuringRebase(boolean interactive, @LocalRepository Repository source) throws Exception {
        var main = JGitWorktreeOperationsTest.mainTree(source, temp);
        var edited = main.files().getFirst();
        edit(main.root().resolve(edited));
        Path gitDir;
        try (Git git = Git.open(main.root().toFile())) {
            gitDir = git.getRepository().getDirectory().toPath();
        }
        Files.createDirectories(gitDir.resolve("rebase-merge"));
        if (interactive) {
            Files.writeString(gitDir.resolve("rebase-merge").resolve("interactive"), "");
        }
        Files.writeString(gitDir.resolve(Constants.MERGE_HEAD), main.head().name() + "\n");
        var before = index(main.root());

        var refused = operations.commit(input(main.root(), edited));
        var afterTheRefusal = index(main.root());
        Files.delete(gitDir.resolve(Constants.MERGE_HEAD));
        var committed = operations.commit(input(main.root(), edited));

        assertAll(
                () -> assertEquals(GitResult.of(GitOutcome.CONFLICT, ListedPaths.OPERATION_IN_PROGRESS), refused,
                        "the commit would conclude the merge with a part of its changes"),
                () -> assertEquals(before, afterTheRefusal, "nothing was staged"),
                () -> assertEquals(GitOutcome.OK, committed.outcome(), "a rebase without a merge refuses nothing"));
    }

    @Test
    @DisplayName("GDR-CORE-20: a directory of the index alone that the working tree no longer holds is refused")
    void stagedDirectoryGone(@LocalRepository Repository source) throws Exception {
        var tracked = trackedDirectory(source, false);
        var root = tracked.main().root();
        var edited = tracked.main().files().getFirst();
        tracked.deleteFromTheWorkingTree();
        edit(root.resolve(edited));
        var before = index(root);

        var result = operations.commit(input(root, edited, tracked.directory()));

        assertRefused(root, GitOutcome.PATH_REFUSED, ListedPaths.TRACKED_DIRECTORY, before,
                tracked.main().head().name(), result);
    }

    @Test
    @DisplayName("GDR-CORE-20: a directory of HEAD alone that the working tree no longer holds is refused")
    void committedDirectoryGone(@LocalRepository Repository source) throws Exception {
        var tracked = trackedDirectory(source, true);
        var root = tracked.main().root();
        var edited = tracked.main().files().getFirst();
        try (Git git = Git.open(root.toFile())) {
            git.rm().setCached(true).addFilepattern(tracked.directory()).call();
        }
        tracked.deleteFromTheWorkingTree();
        edit(root.resolve(edited));
        var before = index(root);
        var head = head(root);

        var result = operations.commit(input(root, edited, tracked.directory()));

        assertAll(
                () -> assertFalse(before.stream().anyMatch(entry -> entry.startsWith(tracked.directory() + "/")),
                        "the index holds nothing below the directory, so HEAD alone refuses"),
                () -> assertRefused(root, GitOutcome.PATH_REFUSED, ListedPaths.TRACKED_DIRECTORY, before, head,
                        result));
    }

    @Test
    @DisplayName("GDR-CORE-20: a path below a file of the index and of HEAD is refused")
    void parentIsATrackedFile(@LocalRepository Repository source) throws Exception {
        var main = JGitWorktreeOperationsTest.mainTree(source, temp);
        var edited = main.files().getFirst();
        var replaced = main.files().getLast();
        var below = replaced + "/" + name() + "/" + name();
        Files.delete(main.root().resolve(replaced));
        Files.createDirectories(main.root().resolve(below).getParent());
        Files.writeString(main.root().resolve(below), content());
        edit(main.root().resolve(edited));
        var before = index(main.root());

        var result = operations.commit(input(main.root(), edited, below));

        assertRefused(main.root(), GitOutcome.PATH_REFUSED, ListedPaths.PARENT_IS_FILE, before, main.head().name(),
                result);
    }

    @Test
    @DisplayName("GDR-CORE-20: a path below a file of HEAD alone is refused")
    void parentIsACommittedFile(@LocalRepository Repository source) throws Exception {
        var main = JGitWorktreeOperationsTest.mainTree(source, temp);
        var edited = main.files().getFirst();
        var replaced = main.files().getLast();
        var below = replaced + "/" + name();
        try (Git git = Git.open(main.root().toFile())) {
            git.rm().addFilepattern(replaced).call();
        }
        Files.createDirectories(main.root().resolve(replaced));
        Files.writeString(main.root().resolve(below), content());
        edit(main.root().resolve(edited));
        var before = index(main.root());

        var result = operations.commit(input(main.root(), edited, below));

        assertAll(
                () -> assertFalse(before.stream().anyMatch(entry -> entry.startsWith(replaced + " ")),
                        "the index no longer holds the file, so HEAD alone refuses"),
                () -> assertRefused(main.root(), GitOutcome.PATH_REFUSED, ListedPaths.PARENT_IS_FILE, before,
                        main.head().name(), result));
    }

    @Test
    @DisplayName("GDR-CORE-20: a path below a file of the index alone is refused")
    void parentIsAStagedFile(@LocalRepository Repository source) throws Exception {
        var main = JGitWorktreeOperationsTest.mainTree(source, temp);
        var edited = main.files().getFirst();
        var staged = name();
        var below = staged + "/" + name();
        Files.writeString(main.root().resolve(staged), content());
        stage(main.root(), staged);
        Files.delete(main.root().resolve(staged));
        Files.createDirectories(main.root().resolve(staged));
        Files.writeString(main.root().resolve(below), content());
        edit(main.root().resolve(edited));
        var before = index(main.root());

        var result = operations.commit(input(main.root(), edited, below));

        assertRefused(main.root(), GitOutcome.PATH_REFUSED, ListedPaths.PARENT_IS_FILE, before, main.head().name(),
                result);
    }

    @Test
    @DisplayName("GDR-CORE-20: an unresolved conflict entry at a listed path is refused, and the conflict stays in the index")
    void conflictAtListedPath(@LocalRepository Repository source) throws Exception {
        var main = JGitWorktreeOperationsTest.mainTree(source, temp);
        var conflicting = main.files().getFirst();
        var edited = main.files().getLast();
        conflict(main, conflicting);
        edit(main.root().resolve(edited));
        var before = index(main.root());
        var head = head(main.root());

        var result = operations.commit(input(main.root(), edited, conflicting));

        assertAll(
                () -> assertEquals(3, before.stream().filter(entry -> entry.startsWith(conflicting + " ")).count(),
                        "the index holds the three stages of the conflict"),
                () -> assertRefused(main.root(), GitOutcome.CONFLICT, ListedPaths.UNRESOLVED_CONFLICT, before, head,
                        result));
    }

    @Test
    @DisplayName("GDR-CORE-20: an unresolved conflict entry below a listed path, a link that replaced the directory, is refused")
    void conflictBelowListedPath(@LocalRepository Repository source) throws Exception {
        var main = JGitWorktreeOperationsTest.mainTree(source, temp);
        var edited = main.files().getFirst();
        var directory = name();
        var conflicting = directory + "/" + name();
        Files.createDirectories(main.root().resolve(directory));
        Files.writeString(main.root().resolve(conflicting), content());
        commitAll(main.root());
        conflict(main, conflicting);
        Files.delete(main.root().resolve(conflicting));
        Files.delete(main.root().resolve(directory));
        symbolicLink(main.root().resolve(directory), Path.of(name()));
        edit(main.root().resolve(edited));
        var before = index(main.root());
        var head = head(main.root());

        var result = operations.commit(input(main.root(), edited, directory));

        assertRefused(main.root(), GitOutcome.CONFLICT, ListedPaths.UNRESOLVED_CONFLICT, before, head, result);
    }

    @Test
    @DisplayName("GDR-CORE-20: listed paths are refused while a merge is in progress, resolved or not")
    void mergeInProgress(@LocalRepository Repository source) throws Exception {
        var main = JGitWorktreeOperationsTest.mainTree(source, temp);
        var conflicting = main.files().getFirst();
        var edited = main.files().getLast();
        conflict(main, conflicting);
        edit(main.root().resolve(edited));
        var unresolvedIndex = index(main.root());
        var head = head(main.root());

        var unresolved = operations.commit(input(main.root(), edited));
        Files.writeString(main.root().resolve(conflicting), content());
        stage(main.root(), conflicting);
        RepositoryState resolvedState;
        try (Git git = Git.open(main.root().toFile())) {
            resolvedState = git.getRepository().getRepositoryState();
        }
        var resolvedIndex = index(main.root());
        var resolved = operations.commit(input(main.root(), edited));

        assertAll(
                () -> assertEquals(GitOutcome.CONFLICT, unresolved.outcome(), "refused while a conflict is open"),
                () -> assertEquals(ListedPaths.OPERATION_IN_PROGRESS, unresolved.detail(), "the detail"),
                () -> assertEquals(RepositoryState.MERGING_RESOLVED, resolvedState, "the merge is resolved"),
                () -> assertEquals(GitOutcome.CONFLICT, resolved.outcome(), "refused after the conflict is resolved"),
                () -> assertEquals(ListedPaths.OPERATION_IN_PROGRESS, resolved.detail(), "the detail"),
                () -> assertEquals(resolvedIndex, index(main.root()), "nothing was staged"),
                () -> assertFalse(unresolvedIndex.isEmpty(), "the index was read"),
                () -> assertEquals(head, head(main.root()), "no commit was made"));
    }
}
