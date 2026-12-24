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

import static de.cuioss.git.document.core.worktrees.JGitWorktreeOperationsTest.name;
import static de.cuioss.git.document.core.worktrees.JGitWorktreeOperationsTest.symbolicLink;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitResult;
import de.cuioss.git.document.core.RepositoryOperations.GitCommitInfo;
import de.cuioss.git.document.core.RepositoryOperations.Identity;
import de.cuioss.git.document.core.worktrees.WorktreeOperations.GitCommitInput;
import de.cuioss.git.document.core.worktrees.WorktreeOperations.WorktreeAddInput;
import de.cuioss.git.document.testing.HermeticGitConfiguration;
import de.cuioss.git.document.testing.LocalRepository;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.dircache.DirCache;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.treewalk.TreeWalk;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The commit of listed paths from a working tree (GDR-CORE-20): what the commit carries and what it leaves in the
 * index, and the index of a call that finds nothing to commit. The refusals are in
 * {@link CommitListedPathsRefusalTest}. The working trees are prepared with JGit's porcelain API in the test, never
 * through the operations under test; a commit is read as its tree, each path with its mode and object.
 */
@HermeticGitConfiguration
@EnableGeneratorController
@DisplayName("commit of listed paths")
class CommitListedPathsTest {

    @TempDir
    Path temp;

    private JGitWorktreeOperations operations;

    @BeforeEach
    void createOperations() {
        operations = new JGitWorktreeOperations();
    }

    static String content() {
        return Generators.letterStrings(1, 40).next();
    }

    private static Identity identity() {
        var name = name();
        return new Identity(name, name + "@example.invalid");
    }

    static PersonIdent ident() {
        return new PersonIdent(name(), name() + "@example.invalid");
    }

    /** The input of a commit of the listed paths. */
    static GitCommitInput input(Path root, String... paths) {
        return GitCommitInput.builder().root(root).message(content()).author(identity()).committer(identity())
                .paths(List.of(paths)).build();
    }

    /** Appends to a file, so its content differs from what it was for certain. */
    static void edit(Path file) throws Exception {
        Files.writeString(file, Files.readString(file) + content() + "\n");
    }

    /** Commits every change of a working tree with JGit, as the arrangement of a test. */
    static void commitAll(Path root) throws Exception {
        try (Git git = Git.open(root.toFile())) {
            git.add().addFilepattern(".").call();
            git.commit().setAll(true).setMessage(content()).setAuthor(ident()).setCommitter(ident()).setSign(false)
                    .call();
        }
    }

    /** Stages one path with JGit, as another process would. */
    static void stage(Path root, String path) throws Exception {
        try (Git git = Git.open(root.toFile())) {
            git.add().addFilepattern(path).call();
        }
    }

    /** The tree of a revision: each path with its mode and its object. */
    static Map<String, String> tree(Path root, String revision) throws Exception {
        var entries = new TreeMap<String, String>();
        try (Git git = Git.open(root.toFile()); TreeWalk walk = new TreeWalk(git.getRepository())) {
            ObjectId tree = git.getRepository().resolve(revision + "^{tree}");
            if (tree == null) {
                return entries;
            }
            walk.addTree(tree);
            walk.setRecursive(true);
            while (walk.next()) {
                entries.put(walk.getPathString(), walk.getFileMode(0) + " " + walk.getObjectId(0).name());
            }
        }
        return entries;
    }

    /** The index: each entry with its stage, its mode and its object, in the order of the index. */
    static List<String> index(Path root) throws Exception {
        var entries = new ArrayList<String>();
        try (Git git = Git.open(root.toFile())) {
            DirCache index = git.getRepository().readDirCache();
            for (int i = 0; i < index.getEntryCount(); i++) {
                var entry = index.getEntry(i);
                entries.add(entry.getPathString() + " " + entry.getStage() + " " + entry.getFileMode() + " "
                        + entry.getObjectId().name());
            }
        }
        return entries;
    }

    /** The entry of one path in a tree, or in the index at stage 0, as {@link #tree} and {@link #index} give it. */
    private static String entry(FileMode mode, ObjectId object) {
        return mode + " " + object.name();
    }

    private static ObjectId blob(Path file) throws Exception {
        try (var inserter = new ObjectInserter.Formatter()) {
            return inserter.idFor(Constants.OBJ_BLOB, Files.readAllBytes(file));
        }
    }

    private static GitCommitInfo committed(GitResult<GitCommitInfo> result) {
        return Objects.requireNonNull(result.value(), "the commit is created: " + result.outcome() + " "
                + result.detail());
    }

    private static List<String> parents(Path root, String commit) throws Exception {
        try (Git git = Git.open(root.toFile()); RevWalk walk = new RevWalk(git.getRepository())) {
            RevCommit parsed = walk.parseCommit(ObjectId.fromString(commit));
            return List.of(parsed.getParents()).stream().map(RevCommit::name).toList();
        }
    }

    @Test
    @DisplayName("GDR-CORE-20: the commit carries the listed path and no other change of the working tree")
    void carriesTheListedPathOnly(@LocalRepository Repository source) throws Exception {
        var main = JGitWorktreeOperationsTest.mainTree(source, temp);
        var listed = main.files().getFirst();
        var other = main.files().getLast();
        var untracked = name();
        edit(main.root().resolve(listed));
        edit(main.root().resolve(other));
        Files.writeString(main.root().resolve(untracked), content());
        var expected = new TreeMap<>(tree(main.root(), Constants.HEAD));
        expected.put(listed, entry(FileMode.REGULAR_FILE, blob(main.root().resolve(listed))));

        var result = operations.commit(input(main.root(), listed));

        var commit = committed(result);
        var status = Objects.requireNonNull(operations.worktreeStatus(main.root()).value(), "the status");
        assertAll(
                () -> assertEquals(expected, tree(main.root(), commit.id()), "only the listed path differs"),
                () -> assertEquals(List.of(main.head().name()), commit.parents(), "on top of the head"),
                () -> assertEquals(commit.id(), head(main.root()), "the branch is at the commit"),
                () -> assertEquals(Set.of(other), status.changed(), "the other edit stays in the working tree"),
                () -> assertEquals(Set.of(untracked), status.untracked(), "the new file stays untracked"));
    }

    @Test
    @DisplayName("GDR-CORE-20: a listed path below a directory of HEAD is carried, the other file of the directory not")
    void belowACommittedDirectory(@LocalRepository Repository source) throws Exception {
        var main = JGitWorktreeOperationsTest.mainTree(source, temp);
        var directory = name();
        var listed = directory + "/" + name() + "/" + name();
        var other = directory + "/" + name();
        Files.createDirectories(main.root().resolve(listed).getParent());
        Files.writeString(main.root().resolve(listed), content());
        Files.writeString(main.root().resolve(other), content());
        commitAll(main.root());
        edit(main.root().resolve(listed));
        edit(main.root().resolve(other));
        var expected = new TreeMap<>(tree(main.root(), Constants.HEAD));
        expected.put(listed, entry(FileMode.REGULAR_FILE, blob(main.root().resolve(listed))));

        var result = operations.commit(input(main.root(), listed));

        var commit = committed(result);
        var status = Objects.requireNonNull(operations.worktreeStatus(main.root()).value(), "the status");
        assertAll(
                () -> assertEquals(expected, tree(main.root(), commit.id()), "only the listed path differs"),
                () -> assertEquals(Set.of(other), status.changed(), "the other edit stays in the working tree"));
    }

    @Test
    @DisplayName("GDR-CORE-20: a listed path of a directory the working tree no longer holds is deleted, the other file of the directory stays")
    void deletionBelowADeletedDirectory(@LocalRepository Repository source) throws Exception {
        var main = JGitWorktreeOperationsTest.mainTree(source, temp);
        var directory = name();
        var listed = directory + "/" + name();
        var other = directory + "/" + name();
        Files.createDirectories(main.root().resolve(directory));
        Files.writeString(main.root().resolve(listed), content());
        Files.writeString(main.root().resolve(other), content());
        commitAll(main.root());
        Files.delete(main.root().resolve(listed));
        Files.delete(main.root().resolve(other));
        Files.delete(main.root().resolve(directory));
        var expected = new TreeMap<>(tree(main.root(), Constants.HEAD));
        expected.remove(listed);

        var result = operations.commit(input(main.root(), listed));

        var commit = committed(result);
        var status = Objects.requireNonNull(operations.worktreeStatus(main.root()).value(), "the status");
        assertAll(
                () -> assertEquals(expected, tree(main.root(), commit.id()), "only the listed path left the tree"),
                () -> assertEquals(Set.of(other), status.deleted(), "the other deletion stays in the working tree"));
    }

    private static String head(Path root) throws Exception {
        try (Git git = Git.open(root.toFile())) {
            return Objects.requireNonNull(git.getRepository().resolve(Constants.HEAD), "the head").name();
        }
    }

    @Test
    @DisplayName("GDR-CORE-20: an entry another process staged is not carried into the commit and stays staged")
    void stagedByAnotherProcessIsNotCarried(@LocalRepository Repository source) throws Exception {
        var main = JGitWorktreeOperationsTest.mainTree(source, temp);
        var listed = main.files().getFirst();
        var other = main.files().getLast();
        var added = name();
        edit(main.root().resolve(listed));
        edit(main.root().resolve(other));
        Files.writeString(main.root().resolve(added), content());
        stage(main.root(), other);
        stage(main.root(), added);
        var stagedOther = entry(FileMode.REGULAR_FILE, blob(main.root().resolve(other)));
        var stagedAdded = entry(FileMode.REGULAR_FILE, blob(main.root().resolve(added)));
        var expected = new TreeMap<>(tree(main.root(), Constants.HEAD));
        expected.put(listed, entry(FileMode.REGULAR_FILE, blob(main.root().resolve(listed))));

        var result = operations.commit(input(main.root(), listed));

        var commit = committed(result);
        var index = index(main.root());
        assertAll(
                () -> assertEquals(expected, tree(main.root(), commit.id()),
                        "neither the staged edit nor the staged addition is committed"),
                () -> assertTrue(index.contains(other + " 0 " + stagedOther), "the edit stays staged"),
                () -> assertTrue(index.contains(added + " 0 " + stagedAdded), "the addition stays staged"));
    }

    @Test
    @DisplayName("GDR-CORE-20: a listed addition, a listed deletion and a listed change of the mode are committed")
    void additionDeletionAndMode(@LocalRepository Repository source) throws Exception {
        var main = JGitWorktreeOperationsTest.mainTree(source, temp);
        var deleted = main.files().getFirst();
        var executable = main.files().getLast();
        var added = name() + "/" + name();
        Files.delete(main.root().resolve(deleted));
        Files.setPosixFilePermissions(main.root().resolve(executable), PosixFilePermissions.fromString("rwxr-xr-x"));
        Files.createDirectories(main.root().resolve(added).getParent());
        Files.writeString(main.root().resolve(added), content());
        var expected = new TreeMap<>(tree(main.root(), Constants.HEAD));
        expected.remove(deleted);
        expected.put(executable, entry(FileMode.EXECUTABLE_FILE, blob(main.root().resolve(executable))));
        expected.put(added, entry(FileMode.REGULAR_FILE, blob(main.root().resolve(added))));

        var result = operations.commit(input(main.root(), added, deleted, executable));

        var commit = committed(result);
        var status = Objects.requireNonNull(operations.worktreeStatus(main.root()).value(), "the status");
        assertAll(
                () -> assertEquals(expected, tree(main.root(), commit.id()), "the three changes are committed"),
                () -> assertEquals(Set.of(), status.all(), "and nothing is left to commit"));
    }

    @Test
    @DisplayName("GDR-CORE-20: a tracked path an ignore rule excludes is committed, and an excluded path that names nothing adds no change")
    void trackedIgnoredPath(@LocalRepository Repository source) throws Exception {
        var main = JGitWorktreeOperationsTest.mainTree(source, temp);
        var listed = main.files().getFirst();
        var absent = name();
        Files.write(main.root().resolve(Constants.DOT_GIT_IGNORE), List.of("/" + listed, "/" + absent));
        edit(main.root().resolve(listed));
        var expected = new TreeMap<>(tree(main.root(), Constants.HEAD));
        expected.put(listed, entry(FileMode.REGULAR_FILE, blob(main.root().resolve(listed))));

        var result = operations.commit(input(main.root(), listed, absent));

        assertEquals(expected, tree(main.root(), committed(result).id()), "the tracked change is committed");
    }

    @Test
    @DisplayName("GDR-CORE-20: a path listed twice counts once, and a listed path that names nothing adds no change")
    void twiceAndNothing(@LocalRepository Repository source) throws Exception {
        var main = JGitWorktreeOperationsTest.mainTree(source, temp);
        var listed = main.files().getFirst();
        edit(main.root().resolve(listed));
        var expected = new TreeMap<>(tree(main.root(), Constants.HEAD));
        expected.put(listed, entry(FileMode.REGULAR_FILE, blob(main.root().resolve(listed))));

        var result = operations.commit(input(main.root(), listed, name(), listed, name() + "/" + name()));

        assertEquals(expected, tree(main.root(), committed(result).id()), "the one change is committed");
    }

    @Test
    @DisplayName("GDR-CORE-20: the staging changes no entry outside the listed paths, also when a directory became a link after the rules ran")
    void stagingKeepsUnlistedEntries(@LocalRepository Repository source) throws Exception {
        var main = JGitWorktreeOperationsTest.mainTree(source, temp);
        var root = main.root();
        var directory = name();
        var listed = directory + "/" + name();
        var unlisted = directory + "/" + name();
        Files.createDirectories(root.resolve(directory));
        Files.writeString(root.resolve(listed), content());
        Files.writeString(root.resolve(unlisted), content());
        commitAll(root);
        // a change staged outside the list, which stays as it is staged
        edit(root.resolve(unlisted));
        stage(root, unlisted);
        var expected = new ArrayList<>(index(root));
        expected.removeIf(entry -> entry.startsWith(listed + " "));
        // the working tree changes its shape as another writer would change it between the rules and the staging
        Files.delete(root.resolve(listed));
        Files.delete(root.resolve(unlisted));
        Files.delete(root.resolve(directory));
        symbolicLink(root.resolve(directory), Files.createDirectories(root.resolve(name())).getFileName());

        try (Git git = Git.open(root.toFile())) {
            ListedPaths.stage(git, git.getRepository().readDirCache(), List.of(listed));
        }

        assertEquals(expected, index(root), "the listed path left the index, every other entry is as it was staged");
    }

    @Test
    @DisplayName("GDR-CORE-20: a symbolic link to a directory is a file: the link is committed, not what it points to")
    void linkToDirectoryIsAFile(@LocalRepository Repository source) throws Exception {
        var main = JGitWorktreeOperationsTest.mainTree(source, temp);
        var directory = name();
        var link = name();
        Files.createDirectories(main.root().resolve(directory));
        Files.writeString(main.root().resolve(directory).resolve(name()), content());
        symbolicLink(main.root().resolve(link), Path.of(directory));
        var expected = new TreeMap<>(tree(main.root(), Constants.HEAD));

        var result = operations.commit(input(main.root(), link));

        var committed = tree(main.root(), committed(result).id());
        var linkEntry = Objects.requireNonNull(committed.remove(link), "the link is committed");
        assertAll(
                () -> assertEquals(expected, committed, "nothing below the directory is committed"),
                () -> assertTrue(linkEntry.startsWith(FileMode.SYMLINK + " "), "as a symbolic link"));
    }

    @Test
    @DisplayName("GDR-CORE-20: a symbolic link that replaced a tracked directory is staged as the link, and the entries of the directory leave the index")
    void linkReplacesTrackedDirectory(@LocalRepository Repository source) throws Exception {
        var main = JGitWorktreeOperationsTest.mainTree(source, temp);
        var directory = name();
        var first = directory + "/" + name();
        var second = directory + "/" + name() + "/" + name();
        var target = name();
        Files.createDirectories(main.root().resolve(second).getParent());
        Files.writeString(main.root().resolve(first), content());
        Files.writeString(main.root().resolve(second), content());
        // two names git sorts between the link and the entries of the directory it replaced
        Files.writeString(main.root().resolve(directory + "-" + name()), content());
        Files.writeString(main.root().resolve(directory + "." + name()), content());
        commitAll(main.root());
        Files.delete(main.root().resolve(second));
        Files.delete(main.root().resolve(second).getParent());
        Files.delete(main.root().resolve(first));
        Files.delete(main.root().resolve(directory));
        symbolicLink(main.root().resolve(directory), Path.of(target));
        var expected = new TreeMap<>(tree(main.root(), Constants.HEAD));
        expected.remove(first);
        expected.remove(second);

        var result = operations.commit(input(main.root(), directory));

        var committed = tree(main.root(), committed(result).id());
        var linkEntry = Objects.requireNonNull(committed.remove(directory), "the link is committed");
        var index = index(main.root());
        assertAll(
                () -> assertEquals(expected, committed, "the files of the directory are gone from the commit"),
                () -> assertTrue(linkEntry.startsWith(FileMode.SYMLINK + " "), "the path is a symbolic link"),
                () -> assertEquals(List.of(), index.stream().filter(entry -> entry.startsWith(directory + "/"))
                        .toList(), "no entry of the directory is left in the index"),
                () -> assertTrue(index.contains(directory + " 0 " + linkEntry), "the index holds the link"));
    }

    @Test
    @DisplayName("GDR-CORE-20: before the first commit the listed path is committed and another file stays untracked")
    void beforeTheFirstCommit() throws Exception {
        var root = Files.createDirectories(temp.resolve(name())).toRealPath();
        Git.init().setDirectory(root.toFile()).call().close();
        var listed = name();
        var other = name();
        Files.writeString(root.resolve(listed), content());
        Files.writeString(root.resolve(other), content());

        var result = operations.commit(input(root, listed));

        var commit = committed(result);
        assertAll(
                () -> assertEquals(Map.of(listed, entry(FileMode.REGULAR_FILE, blob(root.resolve(listed)))),
                        tree(root, commit.id()), "the first commit holds the listed file only"),
                () -> assertEquals(List.of(), commit.parents(), "it has no parent"),
                () -> assertEquals(Set.of(other), Objects.requireNonNull(operations.worktreeStatus(root).value())
                        .untracked(), "the other file stays untracked"));
    }

    @Test
    @DisplayName("GDR-CORE-20: a linked working tree commits its listed path on its own branch")
    void linkedWorkingTree(@LocalRepository Repository source) throws Exception {
        var main = JGitWorktreeOperationsTest.mainTree(source, temp);
        var added = operations.worktreeAdd(WorktreeAddInput.builder().root(main.root())
                .path(main.root().resolve(name())).branch(name()).createBranch(true).startPoint(Constants.HEAD)
                .build());
        var linked = Objects.requireNonNull(added.value(), "the linked working tree is added").path();
        var listed = main.files().getFirst();
        var other = main.files().getLast();
        edit(linked.resolve(listed));
        edit(linked.resolve(other));
        var expected = new TreeMap<>(tree(linked, Constants.HEAD));
        expected.put(listed, entry(FileMode.REGULAR_FILE, blob(linked.resolve(listed))));

        var result = operations.commit(input(linked, listed));

        var commit = committed(result);
        assertAll(
                () -> assertEquals(expected, tree(linked, commit.id()), "only the listed path differs"),
                () -> assertEquals(commit.id(), head(linked), "the branch of the linked working tree is at it"),
                () -> assertEquals(main.head().name(), head(main.root()), "the main working tree stays where it was"));
    }

    @Test
    @DisplayName("GDR-CORE-20: without a listed path the commit carries every change, also one that concludes a merge")
    void withoutListedPaths(@LocalRepository Repository source) throws Exception {
        var main = JGitWorktreeOperationsTest.mainTree(source, temp);
        var file = main.files().getFirst();
        var merged = CommitListedPathsRefusalTest.conflict(main, file);
        Files.writeString(main.root().resolve(file), content());
        var untracked = name();
        Files.writeString(main.root().resolve(untracked), content());
        var mine = head(main.root());

        var result = operations.commit(new GitCommitInput(main.root(), content(), identity(), identity()));

        var commit = committed(result);
        assertAll(
                () -> assertEquals(List.of(mine, merged), parents(main.root(), commit.id()),
                        "the commit concludes the merge"),
                () -> assertEquals(entry(FileMode.REGULAR_FILE, blob(main.root().resolve(untracked))),
                        tree(main.root(), commit.id()).get(untracked), "and carries the new file"),
                () -> assertEquals(Set.of(), Objects.requireNonNull(operations.worktreeStatus(main.root()).value())
                        .all(), "nothing is left to commit"));
    }

    @Test
    @DisplayName("GDR-CORE-20: a listed path whose staged state equals HEAD: nothing to commit, and the index is as it was")
    void nothingToCommitRestoresTheIndex(@LocalRepository Repository source) throws Exception {
        var main = JGitWorktreeOperationsTest.mainTree(source, temp);
        var listed = main.files().getFirst();
        var original = Files.readString(main.root().resolve(listed));
        edit(main.root().resolve(listed));
        stage(main.root(), listed);
        Files.writeString(main.root().resolve(listed), original);
        var before = index(main.root());

        var result = operations.commit(input(main.root(), listed));

        var after = index(main.root());
        assertAll(
                () -> assertEquals(GitOutcome.NOTHING_TO_COMMIT, result.outcome(), "the working tree equals the head"),
                () -> assertEquals("no changes", result.detail(), "the detail"),
                () -> assertEquals(before, after, "the edit that was staged is staged still"),
                () -> assertNotEquals(tree(main.root(), Constants.HEAD).get(listed),
                        after.stream().filter(entry -> entry.startsWith(listed + " 0 ")).findFirst().orElseThrow()
                                .substring(listed.length() + 3),
                        "and it differs from the head, so the test saw a staged edit"),
                () -> assertEquals(main.head().name(), head(main.root()), "no commit was made"));
    }

    @Test
    @DisplayName("GDR-CORE-20: without a listed path a staged state that equals HEAD: nothing to commit, and the index is as it was")
    void nothingToCommitRestoresTheWholeIndex(@LocalRepository Repository source) throws Exception {
        var main = JGitWorktreeOperationsTest.mainTree(source, temp);
        var edited = main.files().getFirst();
        var original = Files.readString(main.root().resolve(edited));
        edit(main.root().resolve(edited));
        stage(main.root(), edited);
        Files.writeString(main.root().resolve(edited), original);
        var before = index(main.root());

        var result = operations.commit(input(main.root()));

        assertAll(
                () -> assertEquals(GitOutcome.NOTHING_TO_COMMIT, result.outcome(), "the working tree equals the head"),
                () -> assertEquals(before, index(main.root()), "the edit that was staged is staged still"),
                () -> assertEquals(main.head().name(), head(main.root()), "no commit was made"));
    }

    @Test
    @DisplayName("GDR-CORE-20: a listed path without a change is nothing to commit, whatever else the working tree holds")
    void unchangedListedPath(@LocalRepository Repository source) throws Exception {
        var main = JGitWorktreeOperationsTest.mainTree(source, temp);
        var listed = main.files().getFirst();
        edit(main.root().resolve(main.files().getLast()));
        var before = index(main.root());

        var result = operations.commit(input(main.root(), listed, name()));

        assertAll(
                () -> assertEquals(GitOutcome.NOTHING_TO_COMMIT, result.outcome(), "the listed paths hold no change"),
                () -> assertEquals(before, index(main.root()), "the index is as it was"),
                () -> assertEquals(main.head().name(), head(main.root()), "no commit was made"));
    }
}
