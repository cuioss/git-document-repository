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

import static de.cuioss.git.document.core.worktrees.CommitListedPathsTest.content;
import static de.cuioss.git.document.core.worktrees.CommitListedPathsTest.ident;
import static de.cuioss.git.document.core.worktrees.JGitWorktreeOperationsTest.branchOn;
import static de.cuioss.git.document.core.worktrees.JGitWorktreeOperationsTest.mainTree;
import static de.cuioss.git.document.core.worktrees.JGitWorktreeOperationsTest.name;
import static de.cuioss.git.document.core.worktrees.JGitWorktreeOperationsTest.onExistingBranch;
import static de.cuioss.git.document.core.worktrees.JGitWorktreeOperationsTest.onNewBranch;
import static de.cuioss.git.document.core.worktrees.JGitWorktreeOperationsTest.open;
import static de.cuioss.git.document.core.worktrees.JGitWorktreeOperationsTest.refId;
import static de.cuioss.git.document.core.worktrees.JGitWorktreeOperationsTest.reservations;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.IntUnaryOperator;


import de.cuioss.git.document.core.GitIdentity;
import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitResult;
import de.cuioss.git.document.core.worktrees.JGitWorktreeOperationsTest.FailingCheckoutFS;
import de.cuioss.git.document.core.worktrees.JGitWorktreeOperationsTest.MainTree;
import de.cuioss.git.document.core.worktrees.WorktreeOperations.Worktree;
import de.cuioss.git.document.core.worktrees.WorktreeOperations.WorktreeAddInput;
import de.cuioss.git.document.testing.HermeticGitConfiguration;
import de.cuioss.git.document.testing.LocalRepository;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.RebaseResult;
import org.eclipse.jgit.api.errors.GitAPIException;
import org.eclipse.jgit.api.errors.JGitInternalException;
import org.eclipse.jgit.lib.CommitBuilder;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.RefUpdate;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.lib.TreeFormatter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * What an addition leaves when its process ends, and the way out of it (GDR-CORE-12, GDR-CORE-15), and the branches a
 * rebase or a bisect of a working tree holds (GDR-CORE-12).
 * <p>
 * A process that ended is an addition run without its rollback: {@code AddAttempt.run} is called as
 * {@code worktreeAdd} calls it, and nothing is rolled back after it returned or threw. After the reservation it ends in
 * the refusal of a pin the branch is not at; during the checkout a file system fails the checkout once.
 */
@HermeticGitConfiguration
@EnableGeneratorController
@DisplayName("an addition whose process ended, and a branch a rebase or a bisect holds")
class CrashedAdditionTest {

    private static final String CHECKED_OUT = "branch: checked out in another working tree";

    /** The name of the file the {@code .git} file of a target is written to before it is moved into place. */
    private static final String PARTIAL_GIT_FILE = ".git.partial";

    @TempDir
    Path temp;

    private JGitWorktreeOperations operations;

    @BeforeEach
    void createOperations() {
        operations = new JGitWorktreeOperations();
    }

    /** Runs an addition as {@code worktreeAdd} does and rolls nothing back: the state of a process that ended. */
    private static GitResult<Worktree> endWithoutRollback(JGitWorktreeOperations adding, MainTree main,
            WorktreeAddInput input) throws IOException {
        return endWithoutRollback(adding, main, main.root().resolve(Constants.DOT_GIT), input);
    }

    /** The same for a main working tree whose git directory is {@code commonDir}. */
    private static GitResult<Worktree> endWithoutRollback(JGitWorktreeOperations adding, MainTree main,
            Path commonDir, WorktreeAddInput input) throws IOException {
        try (Repository repository = open(main.root())) {
            var lookup = Objects.requireNonNull(GitIdentity.lookup(repository, input.startPoint()).value(),
                    "the start point is looked up");
            var attempt = adding.new AddAttempt(repository, commonDir, input, input.path());
            return attempt.run(lookup);
        }
    }

    /**
     * An addition of an existing branch that ends after it reserved the branch: the pin names another commit than the
     * branch is at, which is refused after the reservation and before anything is registered.
     */
    private GitResult<Worktree> endAfterReservation(MainTree main, Path path, String branch) throws IOException {
        return endWithoutRollback(operations, main, onExistingBranch(main, path, branch, main.head().name()));
    }

    /** An addition that ends during its checkout, with the working tree registered and locked. */
    private static void endDuringCheckout(MainTree main, WorktreeAddInput input) {
        var failing = new JGitWorktreeOperations(new FailingCheckoutFS(input.path(), () -> {
        }));
        assertThrows(JGitInternalException.class, () -> endWithoutRollback(failing, main, input),
                "the checkout fails and nothing is rolled back");
    }

    private List<Worktree> listed(MainTree main) {
        var result = operations.worktreeList(main.root());
        return Objects.requireNonNull(result.value(), "the working trees are listed: " + result.detail());
    }

    /**
     * The state of an addition that ended between the write of the partial {@code .git} file of its target and the
     * move of that file into place, made of one that ended after its reservation: the administration directory is
     * written as an addition writes it, and the {@code .git} file it wrote is put back beside the empty file of the
     * claim.
     *
     * @return the administration directory
     */
    private static Path endBeforeTheMove(MainTree main, Path path, String branch) throws IOException {
        var admin = LinkedWorktrees.create(main.root().resolve(Constants.DOT_GIT), path, Constants.R_HEADS + branch);
        var gitFile = path.resolve(Constants.DOT_GIT);
        Files.move(gitFile, path.resolve(PARTIAL_GIT_FILE));
        Files.createFile(gitFile);
        return admin;
    }

    /**
     * The state of an addition that ended after its checkout and before it unlocked the working tree, made of a
     * complete one: the working tree is locked again with the text of an addition, and the reservation of the branch
     * records the claim.
     */
    private static void endAfterCheckout(MainTree main, Path path, String branch) throws IOException {
        Files.writeString(main.admin(path.getFileName().toString()).resolve(LinkedWorktrees.LOCKED),
                LinkedWorktrees.INITIALIZING + "\n");
        var reservation = LinkedWorktrees.reserveBranch(main.root().resolve(Constants.DOT_GIT),
                Constants.R_HEADS + branch).orElseThrow();
        LinkedWorktrees.recordClaim(reservation, new LinkedWorktrees.Claim(main.root(), path, true));
    }

    /** Creates a branch of the main working tree whose commit holds a submodule at a path, without checking it out. */
    private static void branchWithSubmodule(MainTree main, String branch, String path) throws IOException {
        try (Repository repository = open(main.root()); ObjectInserter inserter = repository.newObjectInserter()) {
            var tree = new TreeFormatter();
            tree.append(path, FileMode.GITLINK, main.head());
            var commit = new CommitBuilder();
            commit.setTreeId(inserter.insert(tree));
            commit.setParentId(main.head());
            commit.setAuthor(ident());
            commit.setCommitter(ident());
            commit.setMessage(content());
            var id = inserter.insert(commit);
            inserter.flush();
            RefUpdate update = repository.updateRef(Constants.R_HEADS + branch);
            update.setNewObjectId(id);
            assertEquals(RefUpdate.Result.NEW, update.update(), "the branch with the submodule is created");
        }
    }

    /** Initialises a repository in a directory and commits a file there. */
    private static String repositoryWithACommit(Path directory) throws IOException, GitAPIException {
        try (Git git = Git.init().setDirectory(directory.toFile()).call()) {
            Files.writeString(directory.resolve(name()), content() + "\n");
            git.add().addFilepattern(".").call();
            return git.commit().setMessage(content()).setAuthor(ident()).setCommitter(ident()).setSign(false).call()
                    .name();
        }
    }

    /** The id of a commit as the repository of a working tree reads it. */
    private static String commitOf(Path root, String id) throws IOException {
        try (Repository repository = open(root)) {
            return Objects.requireNonNull(repository.resolve(id + "^{commit}"), "the commit").name();
        }
    }

    @Nested
    @DisplayName("ended after the reservation")
    class AfterReservation {

        @Test
        @DisplayName("GDR-CORE-15: the release removes the directory the addition created, and the same addition "
                + "succeeds again")
        void createdDirectoryIsRemoved(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var branch = name();
            var tip = branchOn(main, branch);
            var path = main.root().resolve(name());

            var ended = endAfterReservation(main, path, branch);
            var claim = path.resolve(Constants.DOT_GIT);
            var claimSize = Files.size(claim);
            var reservedAfterEnd = reservations(main).size();
            var sameTarget = operations.worktreeAdd(onExistingBranch(main, path, branch, Constants.HEAD));
            var otherTarget = operations.worktreeAdd(
                    onExistingBranch(main, main.root().resolve(name()), branch, Constants.HEAD));
            var released = operations.releaseBranchReservation(main.root(), branch);
            var directoryAfterRelease = Files.exists(path);
            var reservedAfterRelease = reservations(main).size();
            var retried = operations.worktreeAdd(onExistingBranch(main, path, branch, Constants.HEAD));

            assertAll(
                    () -> assertEquals(GitOutcome.IDENTITY_MISMATCH, ended.outcome(),
                            "the addition ended after it reserved the branch"),
                    () -> assertEquals(0, claimSize, "it left its claim, an empty .git file"),
                    () -> assertEquals(1, reservedAfterEnd, "and its reservation"),
                    () -> assertEquals(GitOutcome.ALREADY_EXISTS, sameTarget.outcome(), "the target is taken"),
                    () -> assertEquals(GitResult.of(GitOutcome.BRANCH_CHECKED_OUT, CHECKED_OUT), otherTarget,
                            "the branch is taken"),
                    () -> assertEquals(GitResult.ok(Constants.R_HEADS + branch), released, "the release"),
                    () -> assertFalse(directoryAfterRelease, "the directory the addition created is removed"),
                    () -> assertEquals(0, reservedAfterRelease, "the reservation is deleted"),
                    () -> assertEquals(GitOutcome.OK, retried.outcome(),
                            "the same addition succeeds again: " + retried.detail()),
                    () -> assertEquals(tip.name(), Objects.requireNonNull(retried.value()).head(),
                            "the working tree is at the branch"));
        }

        @Test
        @DisplayName("GDR-CORE-15: the release removes the claim from a directory the caller supplied and keeps the "
                + "directory")
        void suppliedDirectoryIsKept(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var branch = name();
            branchOn(main, branch);
            var path = Files.createDirectory(main.root().resolve(name()));

            endAfterReservation(main, path, branch);
            var claimed = Files.exists(path.resolve(Constants.DOT_GIT));
            var released = operations.releaseBranchReservation(main.root(), branch);
            List<Path> left;
            try (var entries = Files.list(path)) {
                left = entries.toList();
            }
            var retried = operations.worktreeAdd(onExistingBranch(main, path, branch, Constants.HEAD));

            assertAll(
                    () -> assertTrue(claimed, "the addition left its claim in the supplied directory"),
                    () -> assertEquals(GitResult.ok(Constants.R_HEADS + branch), released, "the release"),
                    () -> assertEquals(List.of(), left, "the directory is kept, empty"),
                    () -> assertEquals(GitOutcome.OK, retried.outcome(),
                            "the same addition succeeds again: " + retried.detail()));
        }

        @Test
        @DisplayName("GDR-CORE-15: the release keeps what another program wrote into the claimed directory")
        void otherContentIsKept(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var branch = name();
            branchOn(main, branch);
            var path = main.root().resolve(name());
            endAfterReservation(main, path, branch);
            var notes = Files.writeString(path.resolve(name()), content());

            var released = operations.releaseBranchReservation(main.root(), branch);
            var sameTarget = operations.worktreeAdd(onExistingBranch(main, path, branch, Constants.HEAD));
            var otherTarget = operations.worktreeAdd(
                    onExistingBranch(main, main.root().resolve(name()), branch, Constants.HEAD));

            assertAll(
                    () -> assertEquals(GitResult.ok(Constants.R_HEADS + branch), released, "the release"),
                    () -> assertFalse(Files.exists(path.resolve(Constants.DOT_GIT)), "the claim is removed"),
                    () -> assertTrue(Files.exists(notes), "the file of the other program is kept"),
                    () -> assertEquals(GitOutcome.ALREADY_EXISTS, sameTarget.outcome(),
                            "the directory is not empty, so it is no target"),
                    () -> assertEquals(GitOutcome.OK, otherTarget.outcome(),
                            "the branch is added at another target: " + otherTarget.detail()));
        }

        @Test
        @DisplayName("GDR-CORE-15: the release deletes the partial file of a record with the reservation, and leaves "
                + "an administration directory that names no working tree")
        void partialRecordIsDeleted(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var branch = name();
            branchOn(main, branch);
            var path = main.root().resolve(name());
            endAfterReservation(main, path, branch);
            var reservation = reservations(main).getFirst();
            // an addition whose process ended while it wrote the record, and one that had only locked its directory
            var partial = Files.writeString(reservation.resolveSibling(reservation.getFileName() + ".partial"),
                    content());
            var unnamed = Files.createDirectories(main.admin(name()));
            Files.writeString(unnamed.resolve(LinkedWorktrees.LOCKED), LinkedWorktrees.INITIALIZING + "\n");

            var released = operations.releaseBranchReservation(main.root(), branch);

            assertAll(
                    () -> assertEquals(GitResult.ok(Constants.R_HEADS + branch), released, "the release"),
                    () -> assertFalse(Files.exists(partial), "the partial file is deleted"),
                    () -> assertEquals(List.of(), reservations(main), "the reservation is deleted"),
                    () -> assertFalse(Files.exists(path), "the claim is removed"),
                    () -> assertTrue(Files.isDirectory(unnamed),
                            "an administration directory without gitdir is no working tree of the addition"));
        }

        @Test
        @DisplayName("GDR-CORE-15: the release removes the claim of a target whose name holds a line break and a "
                + "backslash")
        void targetWithALineBreakIsReleased(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var branch = name();
            branchOn(main, branch);
            assumeTrue("/".equals(FileSystems.getDefault().getSeparator()), "a backslash in a file name");
            var path = main.root().resolve(name() + "\n" + name() + "\\" + name());

            endAfterReservation(main, path, branch);
            var claimed = Files.exists(path.resolve(Constants.DOT_GIT));
            var released = operations.releaseBranchReservation(main.root(), branch);

            assertAll(
                    () -> assertTrue(claimed, "the addition left its claim"),
                    () -> assertEquals(GitResult.ok(Constants.R_HEADS + branch), released, "the release"),
                    () -> assertFalse(Files.exists(path), "the directory the addition created is removed"),
                    () -> assertEquals(List.of(), reservations(main), "the reservation is deleted"));
        }

        @Test
        @DisplayName("GDR-CORE-15: with a git directory that lies apart from the main working tree, the release "
                + "removes the claim, at the main and at a linked working tree")
        void separateGitDirectoryIsReleased(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var gitDirectory = Files.createDirectory(temp.resolve(name())).toRealPath().resolve(name());
            Files.move(main.root().resolve(Constants.DOT_GIT), gitDirectory);
            Files.writeString(main.root().resolve(Constants.DOT_GIT), "gitdir: " + gitDirectory + "\n");
            var linked = operations.worktreeAdd(onNewBranch(main, main.root().resolve(name()), name()));
            var atMain = name();
            var atLinked = name();
            branchOn(main, atMain);
            branchOn(main, atLinked);
            var first = main.root().resolve(name());
            var second = main.root().resolve(name());
            endWithoutRollback(operations, main, gitDirectory,
                    onExistingBranch(main, first, atMain, main.head().name()));
            endWithoutRollback(operations, main, gitDirectory,
                    onExistingBranch(main, second, atLinked, main.head().name()));

            var releasedAtMain = operations.releaseBranchReservation(main.root(), atMain);
            var releasedAtLinked = operations.releaseBranchReservation(
                    Objects.requireNonNull(linked.value(), "the linked working tree: " + linked.detail()).path(),
                    atLinked);
            var retried = operations.worktreeAdd(onExistingBranch(main, first, atMain, Constants.HEAD));

            assertAll(
                    () -> assertEquals(GitResult.ok(Constants.R_HEADS + atMain), releasedAtMain,
                            "the release at the main working tree"),
                    () -> assertEquals(GitResult.ok(Constants.R_HEADS + atLinked), releasedAtLinked,
                            "the release at a linked working tree"),
                    () -> assertFalse(Files.exists(second), "the directory the second addition created is removed"),
                    () -> assertEquals(GitOutcome.OK, retried.outcome(),
                            "the first addition succeeds again: " + retried.detail()));
        }

        @Test
        @DisplayName("GDR-CORE-15: a reservation that names a directory outside the main working tree, the root, a "
                + "path of the git directory, a path through a symbolic link, a root that is not the main working "
                + "tree or no complete path removes the reservation only")
        void recordOutsideTheWorkingTreeRemovesNothing(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var commonDir = main.root().resolve(Constants.DOT_GIT);
            var outside = Files.createDirectory(temp.resolve(name()));
            Files.createFile(outside.resolve(Constants.DOT_GIT));
            var inGitDirectory = Files.createDirectory(commonDir.resolve(name()));
            Files.createFile(inGitDirectory.resolve(Constants.DOT_GIT));
            var claimed = Files.createDirectory(main.root().resolve(name()));
            Files.createFile(claimed.resolve(Constants.DOT_GIT));
            var inClaimed = Files.createDirectory(claimed.resolve(name()));
            Files.createFile(inClaimed.resolve(Constants.DOT_GIT));
            var linked = Objects.requireNonNull(
                    operations.worktreeAdd(onNewBranch(main, main.root().resolve(name()), name())).value(),
                    "a linked working tree").path();
            var inLinked = Files.createDirectory(linked.resolve(name()));
            Files.createFile(inLinked.resolve(Constants.DOT_GIT));
            // an administration directory locked as an addition leaves it, which names the .git entry of the root:
            // a release that took the root for the target of an addition would remove it
            var ofRoot = Files.createDirectories(main.admin(name()));
            Files.writeString(ofRoot.resolve(LinkedWorktrees.LOCKED), LinkedWorktrees.INITIALIZING + "\n");
            Files.writeString(ofRoot.resolve(Constants.GITDIR_FILE), commonDir + "\n");
            // a directory above the claim became a symbolic link: the recorded target is a claim, an empty .git
            // file in a directory, and is not its own real path
            var link = Files.createSymbolicLink(main.root().resolve(name()), claimed);
            var atRoot = "created\n" + main.root() + "\n";
            // the first four name a target outside the root, the root, a path of the git directory and a path
            // through a symbolic link; the next three a root that holds no repository, one whose .git file names
            // none and a linked working tree; the eighth is cut off before its end: no line end after the target;
            // the others name no kind of directory, no root, a relative path, a path that is not normalized, no
            // path of the file system, an escape a record does not hold, half an escape, and more than a record
            // holds
            var records = List.of(atRoot + outside + "\n", atRoot + main.root() + "\n",
                    atRoot + inGitDirectory + "\n",
                    atRoot + link.resolve(inClaimed.getFileName()) + "\n",
                    "created\n" + temp.toRealPath() + "\n" + outside + "\n",
                    "created\n" + claimed + "\n" + inClaimed + "\n",
                    "created\n" + linked + "\n" + inLinked + "\n",
                    atRoot + claimed, "claimed\n" + main.root() + "\n" + claimed + "\n",
                    "created\n" + claimed + "\n",
                    atRoot + main.root().relativize(claimed) + "\n",
                    atRoot + claimed.resolve("..").resolve(claimed.getFileName()) + "\n",
                    atRoot + claimed + "\0\n",
                    atRoot + claimed + "\\t\n",
                    atRoot + claimed + "\\\n",
                    atRoot + claimed + "\n" + "\n".repeat(16 * 1024));
            var before = JGitWorktreeOperationsTest.tree(temp);
            var reserved = new ArrayList<Path>();

            var results = new ArrayList<GitResult<String>>();
            var expected = new ArrayList<GitResult<String>>();
            for (String written : records) {
                var branch = name();
                var reservation = LinkedWorktrees.reserveBranch(commonDir, Constants.R_HEADS + branch).orElseThrow();
                Files.writeString(reservation, written);
                reserved.add(reservation);
                results.add(operations.releaseBranchReservation(main.root(), branch));
                expected.add(GitResult.ok(Constants.R_HEADS + branch));
            }

            var after = JGitWorktreeOperationsTest.tree(temp);
            assertAll(
                    () -> assertEquals(expected, results, "each reservation is released"),
                    () -> assertEquals(before, after, "nothing but the reservations is deleted"),
                    () -> assertEquals(List.of(), reserved.stream().filter(Files::exists).toList(),
                            "the reservations are deleted"));
        }
    }

    @Nested
    @DisplayName("ended during the checkout")
    class DuringCheckout {

        @Test
        @DisplayName("GDR-CORE-15: the release removes the registered, locked working tree, and the same addition "
                + "succeeds again")
        void lockedTreeIsRemoved(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var branch = name();
            var tip = branchOn(main, branch);
            var path = main.root().resolve(name());
            var admin = main.admin(path.getFileName().toString());

            endDuringCheckout(main, onExistingBranch(main, path, branch, Constants.HEAD));
            var lock = Files.readString(admin.resolve(LinkedWorktrees.LOCKED)).strip();
            var blocked = operations.worktreeAdd(
                    onExistingBranch(main, main.root().resolve(name()), branch, Constants.HEAD));
            var removal = operations.worktreeRemove(main.root(), path);
            var released = operations.releaseBranchReservation(main.root(), branch);
            var adminAfterRelease = Files.exists(admin);
            var directoryAfterRelease = Files.exists(path);
            var listedAfterRelease = listed(main).size();
            var reservedAfterRelease = reservations(main).size();
            var retried = operations.worktreeAdd(onExistingBranch(main, path, branch, Constants.HEAD));

            assertAll(
                    () -> assertEquals("initializing", lock, "the addition left its working tree locked"),
                    () -> assertEquals(GitResult.of(GitOutcome.BRANCH_CHECKED_OUT, CHECKED_OUT), blocked,
                            "the branch is taken"),
                    () -> assertEquals(GitOutcome.WORKTREE_LOCKED, removal.outcome(),
                            "the working tree left behind is not removed by a removal"),
                    () -> assertEquals(GitResult.ok(Constants.R_HEADS + branch), released, "the release"),
                    () -> assertFalse(adminAfterRelease, "the administration directory is removed"),
                    () -> assertFalse(directoryAfterRelease, "the directory the addition created is removed"),
                    () -> assertEquals(1, listedAfterRelease, "only the main working tree is listed"),
                    () -> assertEquals(0, reservedAfterRelease, "the reservation is deleted"),
                    () -> assertEquals(GitOutcome.OK, retried.outcome(),
                            "the same addition succeeds again: " + retried.detail()),
                    () -> assertEquals(tip.name(), Objects.requireNonNull(retried.value()).head(),
                            "the working tree is at the branch"));
        }

        @Test
        @DisplayName("GDR-CORE-15: the release empties a directory the caller supplied and keeps it")
        void suppliedDirectoryIsEmptied(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var branch = name();
            branchOn(main, branch);
            var path = Files.createDirectory(main.root().resolve(name()));
            var admin = main.admin(path.getFileName().toString());

            endDuringCheckout(main, onExistingBranch(main, path, branch, Constants.HEAD));
            var registered = Files.isDirectory(admin);
            var released = operations.releaseBranchReservation(main.root(), branch);
            List<Path> left;
            try (var entries = Files.list(path)) {
                left = entries.toList();
            }
            var adminAfterRelease = Files.exists(admin);
            var retried = operations.worktreeAdd(onExistingBranch(main, path, branch, Constants.HEAD));

            assertAll(
                    () -> assertTrue(registered, "the addition registered its working tree"),
                    () -> assertEquals(GitResult.ok(Constants.R_HEADS + branch), released, "the release"),
                    () -> assertEquals(List.of(), left, "the directory is kept, empty"),
                    () -> assertFalse(adminAfterRelease, "the administration directory is removed"),
                    () -> assertEquals(GitOutcome.OK, retried.outcome(),
                            "the same addition succeeds again: " + retried.detail()));
        }

        @Test
        @DisplayName("GDR-CORE-15: a working tree registered before its .git file was written is removed by its "
                + "administration directory")
        void registeredBeforeTheGitFileIsRemoved(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var branch = name();
            branchOn(main, branch);
            var path = main.root().resolve(name());
            endAfterReservation(main, path, branch);
            // the state between the last administration file and the .git file of the working tree, which is still
            // the empty file of the claim
            var admin = Files.createDirectories(main.admin(path.getFileName().toString()));
            Files.writeString(admin.resolve(LinkedWorktrees.LOCKED), LinkedWorktrees.INITIALIZING + "\n");
            Files.writeString(admin.resolve(Constants.GITDIR_FILE), path.resolve(Constants.DOT_GIT) + "\n");
            Files.writeString(admin.resolve(Constants.HEAD), "ref: " + Constants.R_HEADS + branch + "\n");

            var released = operations.releaseBranchReservation(main.root(), branch);

            assertAll(
                    () -> assertEquals(GitResult.ok(Constants.R_HEADS + branch), released, "the release"),
                    () -> assertFalse(Files.exists(admin), "the administration directory is removed"),
                    () -> assertFalse(Files.exists(path), "the directory the addition created is removed"),
                    () -> assertEquals(List.of(), reservations(main), "the reservation is deleted"));
        }

        @Test
        @DisplayName("GDR-CORE-15: the release removes the partial .git file of an addition that ended before it "
                + "moved that file into place, and the same addition succeeds again")
        void partialGitFileIsRemoved(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var branch = name();
            var tip = branchOn(main, branch);
            var path = main.root().resolve(name());
            endAfterReservation(main, path, branch);
            var admin = endBeforeTheMove(main, path, branch);
            var partial = path.resolve(PARTIAL_GIT_FILE);
            var partialAfterEnd = Files.readString(partial);

            var released = operations.releaseBranchReservation(main.root(), branch);
            var targetAfterRelease = Files.exists(path);
            var adminAfterRelease = Files.exists(admin);
            var retried = operations.worktreeAdd(onExistingBranch(main, path, branch, Constants.HEAD));

            assertAll(
                    () -> assertEquals("gitdir: " + admin + "\n", partialAfterEnd,
                            "the addition left the partial file that names its administration directory"),
                    () -> assertEquals(GitResult.ok(Constants.R_HEADS + branch), released, "the release"),
                    () -> assertFalse(targetAfterRelease,
                            "no file of the addition is left, so the directory it created is removed"),
                    () -> assertFalse(adminAfterRelease, "the administration directory is removed"),
                    () -> assertEquals(GitOutcome.OK, retried.outcome(),
                            "the same addition succeeds again: " + retried.detail()),
                    () -> assertEquals(tip.name(), Objects.requireNonNull(retried.value()).head(),
                            "the working tree is at the branch"),
                    () -> assertFalse(Files.exists(partial), "and holds no partial file"));
        }

        @Test
        @DisplayName("GDR-CORE-15: the release removes a partial .git file whose write was cut off, from a directory "
                + "the caller supplied as well")
        void cutOffPartialGitFileIsRemoved(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var results = new ArrayList<GitResult<String>>();
            var expected = new ArrayList<GitResult<String>>();
            var left = new ArrayList<List<Path>>();
            var retried = new ArrayList<GitOutcome>();

            // the whole line without its end, half of it, and the file as it is created, before a byte is written
            List<IntUnaryOperator> cuts = List.of(length -> length - 1, length -> length / 2, _ -> 0);
            for (IntUnaryOperator cut : cuts) {
                var branch = name();
                branchOn(main, branch);
                var path = Files.createDirectory(main.root().resolve(name()));
                endAfterReservation(main, path, branch);
                endBeforeTheMove(main, path, branch);
                var partial = path.resolve(PARTIAL_GIT_FILE);
                var line = Files.readAllBytes(partial);
                Files.write(partial, Arrays.copyOf(line, cut.applyAsInt(line.length)));
                results.add(operations.releaseBranchReservation(main.root(), branch));
                expected.add(GitResult.ok(Constants.R_HEADS + branch));
                try (var entries = Files.list(path)) {
                    left.add(entries.toList());
                }
                retried.add(operations.worktreeAdd(onExistingBranch(main, path, branch, Constants.HEAD)).outcome());
            }

            assertAll(
                    () -> assertEquals(expected, results, "each release"),
                    () -> assertEquals(List.of(List.of(), List.of(), List.of()), left,
                            "the supplied directory is kept, empty"),
                    () -> assertEquals(List.of(GitOutcome.OK, GitOutcome.OK, GitOutcome.OK), retried,
                            "the same addition succeeds again"));
        }

        @Test
        @DisplayName("GDR-CORE-15: the release keeps a file beside the claim that is named as a partial .git file and "
                + "does not hold the line of the addition")
        void partialFileOfAnotherWriterIsKept(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var results = new ArrayList<GitResult<String>>();
            var expected = new ArrayList<GitResult<String>>();
            var kept = new ArrayList<Path>();
            var written = new ArrayList<Path>();
            var claims = new ArrayList<Path>();

            // another text, the line of the addition with more after it, the line of an administration directory
            // that is not the one of the addition, and a directory of that name
            for (int other = 0; other < 4; other++) {
                var branch = name();
                branchOn(main, branch);
                var path = main.root().resolve(name());
                endAfterReservation(main, path, branch);
                var admin = endBeforeTheMove(main, path, branch);
                var partial = path.resolve(PARTIAL_GIT_FILE);
                switch (other) {
                    case 0 -> Files.writeString(partial, content() + "\n");
                    case 1 -> Files.writeString(partial, Files.readString(partial) + content() + "\n");
                    case 2 -> Files.writeString(partial, "gitdir: " + admin.resolveSibling(name()) + "\n");
                    default -> {
                        Files.delete(partial);
                        Files.createDirectory(partial);
                    }
                }
                written.add(partial);
                claims.add(path.resolve(Constants.DOT_GIT));
                results.add(operations.releaseBranchReservation(main.root(), branch));
                expected.add(GitResult.ok(Constants.R_HEADS + branch));
                if (Files.exists(partial)) {
                    kept.add(partial);
                }
            }

            assertAll(
                    () -> assertEquals(expected, results, "each release"),
                    () -> assertEquals(written, kept, "the file of another writer is kept"),
                    () -> assertEquals(List.of(), claims.stream().filter(Files::exists).toList(),
                            "the claim is removed"));
        }

        @Test
        @DisplayName("GDR-CORE-15: a repeated release keeps a file .git.partial in the working tree a later addition "
                + "completed at the recorded target")
        void partialFileBesideASuccessorIsKept(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var branch = name();
            var later = name();
            branchOn(main, branch);
            branchOn(main, later);
            var path = main.root().resolve(name());
            endAfterReservation(main, path, branch);
            // the addition had registered its working tree; a first release removed the target and failed before
            // it removed the administration directory
            var admin = Files.createDirectories(main.admin(path.getFileName().toString()));
            Files.writeString(admin.resolve(LinkedWorktrees.LOCKED), LinkedWorktrees.INITIALIZING + "\n");
            Files.writeString(admin.resolve(Constants.GITDIR_FILE), path.resolve(Constants.DOT_GIT) + "\n");
            Files.delete(path.resolve(Constants.DOT_GIT));
            Files.delete(path);
            var successor = operations.worktreeAdd(onExistingBranch(main, path, later, Constants.HEAD));
            // a file of that working tree with the name and a content the release takes for its own: the start of
            // the line that names the administration directory of the first addition
            var partial = Files.writeString(path.resolve(PARTIAL_GIT_FILE), "gitdir: ");
            var before = JGitWorktreeOperationsTest.tree(path);

            var released = operations.releaseBranchReservation(main.root(), branch);
            var after = Files.exists(path) ? JGitWorktreeOperationsTest.tree(path) : Set.of();

            assertAll(
                    () -> assertEquals(GitOutcome.OK, successor.outcome(),
                            "the later addition completes at the path: " + successor.detail()),
                    () -> assertEquals(GitResult.ok(Constants.R_HEADS + branch), released, "the release"),
                    () -> assertTrue(Files.exists(partial), "the file beside a .git file that is no claim is kept"),
                    () -> assertEquals(before, after, "with every file of the later working tree"),
                    () -> assertFalse(Files.exists(admin), "the administration directory of the first is removed"));
        }

        @Test
        @DisplayName("GDR-CORE-15: a release that finds its administration directory removed, with the reservation "
                + "still there, reads again what is left and releases")
        void releaseAfterItsAdministrationWasRemovedReleases(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var branch = name();
            branchOn(main, branch);
            var path = main.root().resolve(name());
            endAfterReservation(main, path, branch);
            var admin = endBeforeTheMove(main, path, branch);
            var commonDir = main.root().resolve(Constants.DOT_GIT);
            var removed = new ArrayList<Path>();

            // another release has removed the administration directory and not yet the reservation when this one,
            // which found the directory, comes to tell whether it can remove it
            var released = AbandonedAddition.release(commonDir, Constants.R_HEADS + branch, (asked, _) -> {
                LinkedWorktrees.deleteTree(asked);
                removed.add(asked);
                return false;
            });

            assertAll(
                    () -> assertEquals(List.of(admin), removed, "the administration directory is removed meanwhile"),
                    () -> assertEquals(AbandonedAddition.Release.RELEASED, released, "the release"),
                    () -> assertEquals(List.of(), reservations(main), "the reservation is deleted"));
        }

        @Test
        @DisplayName("GDR-CORE-15: a release that finds its administration directory removed by another release "
                + "answers as a release of a branch without a reservation")
        void secondOfTwoReleasesFindsNoReservation(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var branch = name();
            branchOn(main, branch);
            var path = main.root().resolve(name());
            endAfterReservation(main, path, branch);
            var admin = endBeforeTheMove(main, path, branch);
            var commonDir = main.root().resolve(Constants.DOT_GIT);
            var first = new ArrayList<GitResult<String>>();

            // the second release has read the reservation and found the administration directory when the first one
            // removes both: the rule is asked between the two, before the second tells whether it can remove it
            var second = AbandonedAddition.release(commonDir, Constants.R_HEADS + branch, (_, _) -> {
                first.add(operations.releaseBranchReservation(main.root(), branch));
                return false;
            });
            var missing = AbandonedAddition.release(commonDir, Constants.R_HEADS + branch, (_, _) -> false);

            assertAll(
                    () -> assertEquals(List.of(GitResult.ok(Constants.R_HEADS + branch)), first,
                            "the first release removes what the addition left"),
                    () -> assertFalse(Files.exists(admin), "the administration directory is gone"),
                    () -> assertEquals(AbandonedAddition.Release.NO_RESERVATION, missing,
                            "a release of a branch without a reservation"),
                    () -> assertEquals(missing, second, "the second release answers the same"));
        }

        @Test
        @DisplayName("GDR-CORE-15: the release keeps a complete working tree of the branch at the recorded target, "
                + "unlocked or locked by its user, and a working tree of the branch another target left locked")
        void otherWorkingTreesAreKept(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var commonDir = main.root().resolve(Constants.DOT_GIT);
            var branches = List.of(name(), name());
            var paths = List.of(main.root().resolve(name()), main.root().resolve(name()));
            var complete = new ArrayList<GitOutcome>();
            for (int i = 0; i < branches.size(); i++) {
                branchOn(main, branches.get(i));
                complete.add(operations.worktreeAdd(onExistingBranch(main, paths.get(i), branches.get(i),
                        Constants.HEAD)).outcome());
                // the reservation of a complete addition whose release failed records its target as well
                var reservation = LinkedWorktrees.reserveBranch(commonDir, Constants.R_HEADS + branches.get(i))
                        .orElseThrow();
                LinkedWorktrees.recordClaim(reservation, new LinkedWorktrees.Claim(main.root(), paths.get(i), true));
            }
            var admins = paths.stream().map(path -> main.admin(path.getFileName().toString())).toList();
            // the second is locked by its user, with another text than the one of an addition
            Files.writeString(admins.get(1).resolve(LinkedWorktrees.LOCKED), content() + "\n");
            // another target holds a working tree locked as an addition leaves it; its HEAD is made to name the first
            // branch, so nothing but the target it is registered for tells it from what the released addition left
            var other = main.root().resolve(name());
            endDuringCheckout(main, onNewBranch(main, other, name()));
            var otherAdmin = main.admin(other.getFileName().toString());
            Files.writeString(otherAdmin.resolve(Constants.HEAD), "ref: " + Constants.R_HEADS + branches.get(0) + "\n");
            var before = List.of(JGitWorktreeOperationsTest.tree(paths.get(0)),
                    JGitWorktreeOperationsTest.tree(paths.get(1)), JGitWorktreeOperationsTest.tree(other));

            var released = branches.stream().map(branch -> operations.releaseBranchReservation(main.root(), branch))
                    .toList();

            assertAll(
                    () -> assertEquals(List.of(GitOutcome.OK, GitOutcome.OK), complete, "the working trees are added"),
                    () -> assertEquals(branches.stream().map(branch -> GitResult.ok(Constants.R_HEADS + branch))
                            .toList(), released, "each reservation is released"),
                    () -> assertTrue(Files.isDirectory(paths.get(0)) && Files.isDirectory(admins.get(0)),
                            "the complete working tree of the branch is kept with its administration directory"),
                    () -> assertTrue(Files.isDirectory(paths.get(1)) && Files.isDirectory(admins.get(1)),
                            "also the one its user locked"),
                    () -> assertTrue(Files.isDirectory(otherAdmin),
                            "the working tree left locked at another target stays registered"),
                    () -> assertEquals(before, List.of(JGitWorktreeOperationsTest.tree(paths.get(0)),
                                    JGitWorktreeOperationsTest.tree(paths.get(1)), JGitWorktreeOperationsTest.tree(other)),
                            "and no file of the three is removed"));
        }

        @Test
        @DisplayName("GDR-CORE-15: the release keeps the working tree another addition is checking out at the "
                + "recorded target, one of another branch and one at a commit")
        void treeOfAnotherAdditionIsKept(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var commonDir = main.root().resolve(Constants.DOT_GIT);
            var onBranch = main.root().resolve(name());
            endDuringCheckout(main, onNewBranch(main, onBranch, name()));
            var atCommit = main.root().resolve(name());
            endDuringCheckout(main, WorktreeAddInput.builder().root(main.root()).path(atCommit).createBranch(false)
                    .startPoint(Constants.HEAD).build());
            var targets = List.of(onBranch, atCommit);
            // reservations of other branches that still record these targets, as a complete addition leaves one
            // whose release failed and whose working tree was removed since
            var branches = List.of(name(), name());
            for (int i = 0; i < targets.size(); i++) {
                var reservation = LinkedWorktrees.reserveBranch(commonDir, Constants.R_HEADS + branches.get(i))
                        .orElseThrow();
                LinkedWorktrees.recordClaim(reservation, new LinkedWorktrees.Claim(main.root(), targets.get(i), true));
            }
            var before = List.of(JGitWorktreeOperationsTest.tree(onBranch), JGitWorktreeOperationsTest.tree(atCommit));

            var released = branches.stream().map(branch -> operations.releaseBranchReservation(main.root(), branch))
                    .toList();

            var after = List.of(JGitWorktreeOperationsTest.tree(onBranch), JGitWorktreeOperationsTest.tree(atCommit));
            assertAll(
                    () -> assertEquals(branches.stream().map(branch -> GitResult.ok(Constants.R_HEADS + branch))
                            .toList(), released, "each stale reservation is released"),
                    () -> assertEquals(before, after, "the working trees of the other additions are kept"),
                    () -> assertEquals(List.of(), targets.stream()
                            .filter(target -> !Files.isDirectory(main.admin(target.getFileName().toString())))
                            .toList(), "with their administration directories"));
        }

        @Test
        @DisplayName("GDR-CORE-15: a working tree registered before its HEAD was written is removed by its "
                + "administration directory")
        void registeredBeforeItsHeadIsRemoved(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var branch = name();
            branchOn(main, branch);
            var path = main.root().resolve(name());
            endAfterReservation(main, path, branch);
            // the state between the gitdir file and the HEAD file of the administration directory
            var admin = Files.createDirectories(main.admin(path.getFileName().toString()));
            Files.writeString(admin.resolve(LinkedWorktrees.LOCKED), LinkedWorktrees.INITIALIZING + "\n");
            Files.writeString(admin.resolve(Constants.GITDIR_FILE), path.resolve(Constants.DOT_GIT) + "\n");

            var released = operations.releaseBranchReservation(main.root(), branch);
            var adminAfterRelease = Files.exists(admin);
            var directoryAfterRelease = Files.exists(path);
            var retried = operations.worktreeAdd(onExistingBranch(main, path, branch, Constants.HEAD));

            assertAll(
                    () -> assertEquals(GitResult.ok(Constants.R_HEADS + branch), released, "the release"),
                    () -> assertFalse(adminAfterRelease, "the administration directory is removed"),
                    () -> assertFalse(directoryAfterRelease, "the directory the addition created is removed"),
                    () -> assertEquals(GitOutcome.OK, retried.outcome(),
                            "the same addition succeeds again: " + retried.detail()));
        }

        @Test
        @DisplayName("GDR-CORE-15: a repeated release keeps the working tree a later addition completed at the "
                + "recorded target")
        void successorAtTheSamePathIsKept(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var branch = name();
            var later = name();
            branchOn(main, branch);
            branchOn(main, later);
            var path = main.root().resolve(name());
            endAfterReservation(main, path, branch);
            // the addition had registered its working tree; a first release removed the target and failed before
            // it removed the administration directory
            var admin = Files.createDirectories(main.admin(path.getFileName().toString()));
            Files.writeString(admin.resolve(LinkedWorktrees.LOCKED), LinkedWorktrees.INITIALIZING + "\n");
            Files.writeString(admin.resolve(Constants.GITDIR_FILE), path.resolve(Constants.DOT_GIT) + "\n");
            Files.delete(path.resolve(Constants.DOT_GIT));
            Files.delete(path);
            var successor = operations.worktreeAdd(onExistingBranch(main, path, later, Constants.HEAD));
            var written = Files.writeString(path.resolve(name()), content());
            var before = JGitWorktreeOperationsTest.tree(path);

            var released = operations.releaseBranchReservation(main.root(), branch);
            var after = Files.exists(path) ? JGitWorktreeOperationsTest.tree(path) : Set.of();

            assertAll(
                    () -> assertEquals(GitOutcome.OK, successor.outcome(),
                            "the later addition completes at the path: " + successor.detail()),
                    () -> assertEquals(GitResult.ok(Constants.R_HEADS + branch), released, "the release"),
                    () -> assertEquals(before, after, "the working tree of the later addition is kept"),
                    () -> assertTrue(Files.exists(written), "also a file its index does not hold"),
                    () -> assertFalse(Files.exists(admin), "the administration directory of the first is removed"),
                    () -> assertEquals(List.of(later),
                            listed(main).stream().filter(tree -> !tree.main()).map(Worktree::branch).toList(),
                            "the later working tree stays listed"),
                    () -> assertEquals(List.of(), reservations(main), "the reservation is deleted"));
        }

        @Test
        @DisplayName("GDR-CORE-15: beside a claim that is still an empty file, the release keeps what the directory "
                + "holds")
        void contentBesideAnEmptyClaimIsKept(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var branch = name();
            branchOn(main, branch);
            var path = main.root().resolve(name());
            endAfterReservation(main, path, branch);
            // the state between the last administration file and the .git file of the working tree, and a file
            // someone else wrote into the directory since
            var admin = Files.createDirectories(main.admin(path.getFileName().toString()));
            Files.writeString(admin.resolve(LinkedWorktrees.LOCKED), LinkedWorktrees.INITIALIZING + "\n");
            Files.writeString(admin.resolve(Constants.GITDIR_FILE), path.resolve(Constants.DOT_GIT) + "\n");
            Files.writeString(admin.resolve(Constants.HEAD), "ref: " + Constants.R_HEADS + branch + "\n");
            var other = Files.writeString(path.resolve(name()), content());

            var released = operations.releaseBranchReservation(main.root(), branch);

            assertAll(
                    () -> assertEquals(GitResult.ok(Constants.R_HEADS + branch), released, "the release"),
                    () -> assertFalse(Files.exists(admin), "the administration directory is removed"),
                    () -> assertFalse(Files.exists(path.resolve(Constants.DOT_GIT)), "the claim is removed"),
                    () -> assertTrue(Files.exists(other), "the file of someone else is kept"));
        }

        @Test
        @DisplayName("GDR-CORE-15: the release refuses a registered working tree that holds the repository of a "
                + "submodule, removes nothing, and succeeds once that working tree is removed")
        void treeWithASubmoduleRepositoryIsRefused(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var branch = name();
            branchOn(main, branch);
            var path = main.root().resolve(name());
            var admin = main.admin(path.getFileName().toString());
            endDuringCheckout(main, onExistingBranch(main, path, branch, Constants.HEAD));
            // where git 2.56.1 keeps the repository of a submodule it initializes in a linked working tree
            var modules = Files.createDirectories(admin.resolve(LinkedWorktrees.MODULES).resolve(name()));
            var object = Files.writeString(modules.resolve(name()), content());
            var file = Files.writeString(path.resolve(name()), content());

            var refused = operations.releaseBranchReservation(main.root(), branch);
            var objectAfterRefusal = Files.exists(object);
            var fileAfterRefusal = Files.exists(file);
            var gitFileAfterRefusal = Files.exists(path.resolve(Constants.DOT_GIT));
            var lockAfterRefusal = Files.exists(admin.resolve(LinkedWorktrees.LOCKED));
            var reservedAfterRefusal = reservations(main).size();
            // what git worktree remove --force --force of git 2.56.1 leaves of such a working tree: nothing
            LinkedWorktrees.deleteTree(admin);
            LinkedWorktrees.deleteTree(path);
            var repeated = operations.releaseBranchReservation(main.root(), branch);
            var reservedAfterRepeat = reservations(main).size();
            var retried = operations.worktreeAdd(onExistingBranch(main, path, branch, Constants.HEAD));

            assertAll(
                    () -> assertEquals(GitResult.of(GitOutcome.PATH_REFUSED,
                                    "the working tree holds the repository of a submodule"), refused,
                            "the release is refused"),
                    () -> assertTrue(objectAfterRefusal, "the repository of the submodule is kept"),
                    () -> assertTrue(fileAfterRefusal, "a file of the working tree is kept"),
                    () -> assertTrue(gitFileAfterRefusal, "and its .git file"),
                    () -> assertTrue(lockAfterRefusal, "the working tree stays registered and locked"),
                    () -> assertEquals(1, reservedAfterRefusal, "the reservation is kept"),
                    () -> assertEquals(GitResult.ok(Constants.R_HEADS + branch), repeated,
                            "without that working tree the release succeeds"),
                    () -> assertEquals(0, reservedAfterRepeat, "the reservation is deleted"),
                    () -> assertEquals(GitOutcome.OK, retried.outcome(),
                            "the same addition succeeds again: " + retried.detail()));
        }

        @Test
        @DisplayName("GDR-CORE-15: the release keeps the branch the addition created, which is then added as an "
                + "existing one")
        void createdBranchIsKept(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var branch = name();
            var path = main.root().resolve(name());

            endDuringCheckout(main, onNewBranch(main, path, branch));
            var released = operations.releaseBranchReservation(main.root(), branch);
            var created = refId(main.root(), Constants.R_HEADS + branch);
            var asNew = operations.worktreeAdd(onNewBranch(main, path, branch));
            var asExisting = operations.worktreeAdd(onExistingBranch(main, path, branch, Constants.HEAD));

            assertAll(
                    () -> assertEquals(GitResult.ok(Constants.R_HEADS + branch), released, "the release"),
                    () -> assertEquals(main.head(), created, "the branch the addition created is kept at its start"),
                    () -> assertEquals(GitResult.of(GitOutcome.ALREADY_EXISTS, "branch: already exists"), asNew,
                            "the branch is not created a second time"),
                    () -> assertEquals(GitOutcome.OK, asExisting.outcome(),
                            "the branch is added as an existing one: " + asExisting.detail()));
        }

        @Test
        @DisplayName("GDR-CORE-15: a release that cannot delete a file fails, keeps the reservation and succeeds when "
                + "it is repeated")
        void failedReleaseIsRepeatable(@LocalRepository Repository source) throws Exception {
            assumeTrue(FileSystems.getDefault().supportedFileAttributeViews().contains("posix"), "POSIX permissions");
            var main = mainTree(source, temp);
            var branch = name();
            branchOn(main, branch);
            var path = main.root().resolve(name());
            var admin = main.admin(path.getFileName().toString());
            // the checkout wrote its index, so the release looks into no directory before it removes the files
            var added = operations.worktreeAdd(onExistingBranch(main, path, branch, Constants.HEAD));
            endAfterCheckout(main, path, branch);
            var closed = Files.createDirectory(path.resolve(name()));
            Files.writeString(closed.resolve(name()), content());
            Files.setPosixFilePermissions(closed, PosixFilePermissions.fromString("---------"));
            GitResult<String> failed;
            boolean adminAfterFailure;
            boolean gitFileAfterFailure;
            int reservedAfterFailure;
            try {
                assumeFalse(Files.isExecutable(closed), "the permissions deny the access to this user");

                failed = operations.releaseBranchReservation(main.root(), branch);
                adminAfterFailure = Files.exists(admin);
                gitFileAfterFailure = Files.exists(path.resolve(Constants.DOT_GIT));
                reservedAfterFailure = reservations(main).size();
            } finally {
                Files.setPosixFilePermissions(closed, PosixFilePermissions.fromString("rwx------"));
            }
            var repeated = operations.releaseBranchReservation(main.root(), branch);
            var again = operations.releaseBranchReservation(main.root(), branch);

            assertAll(
                    () -> assertEquals(GitOutcome.OK, added.outcome(), "the working tree is added: " + added.detail()),
                    () -> assertEquals(GitResult.of(GitOutcome.FAILED, "AccessDeniedException"), failed,
                            "the release fails with the exception class"),
                    () -> assertTrue(adminAfterFailure, "the working tree stays registered"),
                    () -> assertTrue(gitFileAfterFailure, "and its .git file still names the registration"),
                    () -> assertEquals(1, reservedAfterFailure, "the reservation is kept"),
                    () -> assertEquals(GitResult.ok(Constants.R_HEADS + branch), repeated, "the repeated release"),
                    () -> assertFalse(Files.exists(admin), "the administration directory is removed"),
                    () -> assertFalse(Files.exists(path), "the directory is removed"),
                    () -> assertEquals(GitResult.of(GitOutcome.NOT_FOUND, "branch: no reservation"), again,
                            "a further release finds no reservation"));
        }

        @Test
        @DisplayName("GDR-CORE-15: a release beside an administration directory it cannot read fails and removes "
                + "nothing")
        void unreadableNeighbourFails(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var branch = name();
            branchOn(main, branch);
            var path = main.root().resolve(name());
            var admin = main.admin(path.getFileName().toString());
            endDuringCheckout(main, onExistingBranch(main, path, branch, Constants.HEAD));
            // the lock of another administration directory is a directory, which cannot be read as a file
            var neighbour = Files.createDirectories(main.admin(name()).resolve(LinkedWorktrees.LOCKED));

            var failed = operations.releaseBranchReservation(main.root(), branch);
            var adminAfterFailure = Files.exists(admin);
            var directoryAfterFailure = Files.exists(path);
            var reservedAfterFailure = reservations(main).size();
            Files.delete(neighbour);
            var repeated = operations.releaseBranchReservation(main.root(), branch);

            assertAll(
                    () -> assertEquals(GitResult.of(GitOutcome.FAILED, "IOException"), failed,
                            "the release fails with the exception class"),
                    () -> assertTrue(adminAfterFailure, "the working tree stays registered"),
                    () -> assertTrue(directoryAfterFailure, "its directory is kept"),
                    () -> assertEquals(1, reservedAfterFailure, "the reservation is kept"),
                    () -> assertEquals(GitResult.ok(Constants.R_HEADS + branch), repeated,
                            "the release succeeds once the neighbour can be read"),
                    () -> assertFalse(Files.exists(admin), "the administration directory is removed"));
        }
    }

    @Nested
    @DisplayName("ended with a working tree that holds a repository since")
    class HoldsRepository {

        private static final String SUBMODULE = "the working tree holds the repository of a submodule";

        @Test
        @DisplayName("GDR-CORE-15: the release refuses a working tree whose submodule holds a repository in its "
                + "directory, removes nothing, and succeeds once that repository is gone")
        void repositoryInASubmoduleDirectoryIsRefused(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var branch = name();
            var submodule = name();
            branchWithSubmodule(main, branch, submodule);
            var path = main.root().resolve(name());
            var added = operations.worktreeAdd(onExistingBranch(main, path, branch, Constants.HEAD));
            endAfterCheckout(main, path, branch);
            // a clone or an init in the directory of the submodule, with a commit no other repository holds
            var nested = path.resolve(submodule);
            var onlyThere = repositoryWithACommit(nested);
            var before = JGitWorktreeOperationsTest.tree(temp);

            var refused = operations.releaseBranchReservation(main.root(), branch);
            var afterRefusal = JGitWorktreeOperationsTest.tree(temp);

            assertAll(
                    () -> assertEquals(GitOutcome.OK, added.outcome(),
                            "the branch with the submodule is checked out: " + added.detail()),
                    () -> assertEquals(GitResult.of(GitOutcome.PATH_REFUSED, SUBMODULE), refused,
                            "the release is refused with the detail of a removal"),
                    () -> assertEquals(before, afterRefusal,
                            "nothing is removed: the working tree, its registration and the reservation are kept"),
                    () -> assertEquals(onlyThere, commitOf(nested, onlyThere), "the repository keeps its commit"));

            LinkedWorktrees.deleteTree(nested.resolve(Constants.DOT_GIT));
            var repeated = operations.releaseBranchReservation(main.root(), branch);

            assertAll(
                    () -> assertEquals(GitResult.ok(Constants.R_HEADS + branch), repeated,
                            "without that repository the release succeeds"),
                    () -> assertFalse(Files.exists(path), "and removes the working tree"));
        }

        @Test
        @DisplayName("GDR-CORE-15: a release whose working tree has an index that cannot be read fails and removes "
                + "nothing")
        void unreadableIndexFails(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var branch = name();
            branchOn(main, branch);
            var path = main.root().resolve(name());
            var added = operations.worktreeAdd(onExistingBranch(main, path, branch, Constants.HEAD));
            endAfterCheckout(main, path, branch);
            var index = main.admin(path.getFileName().toString()).resolve("index");
            var written = Files.readAllBytes(index);
            // no index: neither the signature nor the length of one
            Files.write(index, new byte[64]);
            var before = JGitWorktreeOperationsTest.tree(temp);

            var failed = operations.releaseBranchReservation(main.root(), branch);
            var afterFailure = JGitWorktreeOperationsTest.tree(temp);

            assertAll(
                    () -> assertEquals(GitOutcome.OK, added.outcome(), "the working tree is added: " + added.detail()),
                    () -> assertEquals(GitResult.of(GitOutcome.FAILED, "CorruptObjectException"), failed,
                            "the release fails with the exception class"),
                    () -> assertEquals(before, afterFailure, "nothing is removed"));

            Files.write(index, written);
            var repeated = operations.releaseBranchReservation(main.root(), branch);

            assertAll(
                    () -> assertEquals(GitResult.ok(Constants.R_HEADS + branch), repeated,
                            "with the index as the checkout wrote it the release succeeds"),
                    () -> assertFalse(Files.exists(path), "and removes the working tree"));
        }

        @Test
        @DisplayName("GDR-CORE-15: the release refuses a working tree whose checkout wrote no index and that holds a "
                + "repository in a directory below its root, and removes nothing")
        void repositoryInATreeWithoutIndexIsRefused(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var branch = name();
            branchOn(main, branch);
            var path = main.root().resolve(name());
            endDuringCheckout(main, onExistingBranch(main, path, branch, Constants.HEAD));
            var indexAfterEnd = Files.exists(main.admin(path.getFileName().toString()).resolve("index"));
            var nested = path.resolve(name()).resolve(name());
            Files.createDirectories(nested);
            var onlyThere = repositoryWithACommit(nested);
            var before = JGitWorktreeOperationsTest.tree(temp);

            var refused = operations.releaseBranchReservation(main.root(), branch);
            var afterRefusal = JGitWorktreeOperationsTest.tree(temp);

            assertAll(
                    () -> assertFalse(indexAfterEnd, "the checkout ended before it wrote the index"),
                    () -> assertEquals(GitResult.of(GitOutcome.PATH_REFUSED, SUBMODULE), refused,
                            "the release is refused with the detail of a removal"),
                    () -> assertEquals(before, afterRefusal, "nothing is removed"),
                    () -> assertEquals(onlyThere, commitOf(nested, onlyThere), "the repository keeps its commit"));

            LinkedWorktrees.deleteTree(nested.resolve(Constants.DOT_GIT));
            var repeated = operations.releaseBranchReservation(main.root(), branch);

            assertAll(
                    () -> assertEquals(GitResult.ok(Constants.R_HEADS + branch), repeated,
                            "without that repository the release succeeds"),
                    () -> assertFalse(Files.exists(path), "and removes the working tree"));
        }

        @Test
        @DisplayName("GDR-CORE-15: a .git entry that is a symbolic link to a missing target refuses the release as any "
                + "other, in a submodule of the index and in a working tree without an index")
        void danglingGitLinkIsRefused(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var indexed = name();
            var submodule = name();
            branchWithSubmodule(main, indexed, submodule);
            var indexedPath = main.root().resolve(name());
            var added = operations.worktreeAdd(onExistingBranch(main, indexedPath, indexed, Constants.HEAD));
            endAfterCheckout(main, indexedPath, indexed);
            var unindexed = name();
            branchOn(main, unindexed);
            var unindexedPath = main.root().resolve(name());
            endDuringCheckout(main, onExistingBranch(main, unindexedPath, unindexed, Constants.HEAD));
            // the repository the link names is out of reach, as on a volume that is not mounted
            var missing = temp.resolve(name());
            Files.createSymbolicLink(indexedPath.resolve(submodule).resolve(Constants.DOT_GIT), missing);
            Files.createSymbolicLink(Files.createDirectory(unindexedPath.resolve(name())).resolve(Constants.DOT_GIT),
                    missing);
            var before = JGitWorktreeOperationsTest.tree(temp);

            var ofIndexed = operations.releaseBranchReservation(main.root(), indexed);
            var ofUnindexed = operations.releaseBranchReservation(main.root(), unindexed);

            var after = JGitWorktreeOperationsTest.tree(temp);
            var refused = GitResult.of(GitOutcome.PATH_REFUSED, SUBMODULE);
            assertAll(
                    () -> assertEquals(GitOutcome.OK, added.outcome(),
                            "the branch with the submodule is checked out: " + added.detail()),
                    () -> assertEquals(refused, ofIndexed, "the working tree with the submodule in its index"),
                    () -> assertEquals(refused, ofUnindexed, "the working tree without an index"),
                    () -> assertEquals(before, after, "nothing is removed"));
        }

        @Test
        @DisplayName("GDR-CORE-15: the release removes a working tree whose submodule holds no repository, and the "
                + "same addition succeeds again")
        void submoduleWithoutARepositoryIsRemoved(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var branch = name();
            var submodule = name();
            branchWithSubmodule(main, branch, submodule);
            var path = main.root().resolve(name());
            var added = operations.worktreeAdd(onExistingBranch(main, path, branch, Constants.HEAD));
            endAfterCheckout(main, path, branch);
            var directoryOfTheSubmodule = Files.isDirectory(path.resolve(submodule));

            var released = operations.releaseBranchReservation(main.root(), branch);
            var targetAfterRelease = Files.exists(path);
            var retried = operations.worktreeAdd(onExistingBranch(main, path, branch, Constants.HEAD));

            assertAll(
                    () -> assertEquals(GitOutcome.OK, added.outcome(),
                            "the branch with the submodule is checked out: " + added.detail()),
                    () -> assertTrue(directoryOfTheSubmodule, "the checkout created the directory of the submodule"),
                    () -> assertEquals(GitResult.ok(Constants.R_HEADS + branch), released, "the release"),
                    () -> assertFalse(targetAfterRelease, "the working tree is removed"),
                    () -> assertEquals(GitOutcome.OK, retried.outcome(),
                            "the same addition succeeds again: " + retried.detail()));
        }
    }

    @Nested
    @DisplayName("ended during the checkout, with administration directories the process may not use")
    class Permissions {

        @Test
        @DisplayName("GDR-CORE-15: a working tree without an index whose directory cannot be listed fails the release "
                + "with everything in place")
        void unlistableDirectoryOfATreeWithoutIndexFails(@LocalRepository Repository source) throws Exception {
            assumeTrue(FileSystems.getDefault().supportedFileAttributeViews().contains("posix"), "POSIX permissions");
            var main = mainTree(source, temp);
            var branch = name();
            branchOn(main, branch);
            var path = main.root().resolve(name());
            endDuringCheckout(main, onExistingBranch(main, path, branch, Constants.HEAD));
            var closed = Files.createDirectory(path.resolve(name()));
            Files.writeString(closed.resolve(name()), content());
            var before = JGitWorktreeOperationsTest.tree(temp);
            Files.setPosixFilePermissions(closed, PosixFilePermissions.fromString("---------"));
            GitResult<String> failed;
            try {
                assumeFalse(Files.isExecutable(closed), "the permissions deny the access to this user");

                failed = operations.releaseBranchReservation(main.root(), branch);
            } finally {
                Files.setPosixFilePermissions(closed, PosixFilePermissions.fromString("rwx------"));
            }
            var afterFailure = JGitWorktreeOperationsTest.tree(temp);
            var repeated = operations.releaseBranchReservation(main.root(), branch);

            assertAll(
                    () -> assertEquals(GitResult.of(GitOutcome.FAILED, "AccessDeniedException"), failed,
                            "the release fails with the exception class"),
                    () -> assertEquals(before, afterFailure, "nothing is removed"),
                    () -> assertEquals(GitResult.ok(Constants.R_HEADS + branch), repeated, "the repeated release"),
                    () -> assertFalse(Files.exists(path), "which removes the working tree"));
        }

        private Path worktrees(MainTree main) {
            return main.root().resolve(Constants.DOT_GIT).resolve(LinkedWorktrees.WORKTREES);
        }

        @Test
        @DisplayName("GDR-CORE-15: while the administration directories cannot be inspected, the release and the "
                + "listing fail, and the release keeps the reservation")
        void uninspectableAdministrationsFail(@LocalRepository Repository source) throws Exception {
            assumeTrue(FileSystems.getDefault().supportedFileAttributeViews().contains("posix"), "POSIX permissions");
            var main = mainTree(source, temp);
            var branch = name();
            branchOn(main, branch);
            var path = main.root().resolve(name());
            var admin = main.admin(path.getFileName().toString());
            endDuringCheckout(main, onExistingBranch(main, path, branch, Constants.HEAD));
            // the entries can be listed and none can be inspected
            Files.setPosixFilePermissions(worktrees(main), PosixFilePermissions.fromString("rw-------"));
            GitResult<String> failed;
            GitResult<List<Worktree>> listing;
            int reservedAfterFailure;
            try {
                assumeFalse(Files.isExecutable(worktrees(main)), "the permissions deny the access to this user");

                failed = operations.releaseBranchReservation(main.root(), branch);
                listing = operations.worktreeList(main.root());
                reservedAfterFailure = reservations(main).size();
            } finally {
                Files.setPosixFilePermissions(worktrees(main), PosixFilePermissions.fromString("rwx------"));
            }
            var adminAfterFailure = Files.exists(admin);
            var directoryAfterFailure = Files.exists(path);
            var repeated = operations.releaseBranchReservation(main.root(), branch);

            assertAll(
                    () -> assertEquals(GitResult.of(GitOutcome.FAILED, "AccessDeniedException"), failed,
                            "the release fails with the exception class"),
                    () -> assertEquals(GitResult.of(GitOutcome.FAILED, "AccessDeniedException"), listing,
                            "the listing fails with the exception class"),
                    () -> assertEquals(1, reservedAfterFailure, "the reservation is kept"),
                    () -> assertTrue(adminAfterFailure, "the working tree stays registered"),
                    () -> assertTrue(directoryAfterFailure, "its directory is kept"),
                    () -> assertEquals(GitResult.ok(Constants.R_HEADS + branch), repeated, "the repeated release"),
                    () -> assertFalse(Files.exists(admin), "the administration directory is removed"),
                    () -> assertFalse(Files.exists(path), "the directory is removed"));
        }

        @Test
        @DisplayName("GDR-CORE-15: a release that may not delete the administration directory fails before it "
                + "deletes a file of it, and removes it when it is repeated")
        void undeletableAdministrationIsRepeatable(@LocalRepository Repository source) throws Exception {
            assumeTrue(FileSystems.getDefault().supportedFileAttributeViews().contains("posix"), "POSIX permissions");
            var main = mainTree(source, temp);
            var branch = name();
            branchOn(main, branch);
            var path = main.root().resolve(name());
            var admin = main.admin(path.getFileName().toString());
            endDuringCheckout(main, onExistingBranch(main, path, branch, Constants.HEAD));
            // the files of an administration directory can be deleted, the directory itself cannot
            Files.setPosixFilePermissions(worktrees(main), PosixFilePermissions.fromString("r-x------"));
            GitResult<String> failed;
            int reservedAfterFailure;
            try {
                assumeFalse(Files.isWritable(worktrees(main)), "the permissions deny the access to this user");

                failed = operations.releaseBranchReservation(main.root(), branch);
                reservedAfterFailure = reservations(main).size();
            } finally {
                Files.setPosixFilePermissions(worktrees(main), PosixFilePermissions.fromString("rwx------"));
            }
            var lockAfterFailure = Files.exists(admin.resolve(LinkedWorktrees.LOCKED));
            var namedAfterFailure = Files.exists(admin.resolve(Constants.GITDIR_FILE));
            var repeated = operations.releaseBranchReservation(main.root(), branch);
            var adminAfterRepeat = Files.exists(admin);
            var retried = operations.worktreeAdd(onExistingBranch(main, path, branch, Constants.HEAD));

            assertAll(
                    () -> assertEquals(GitResult.of(GitOutcome.FAILED, "AccessDeniedException"), failed,
                            "the release fails with the exception class"),
                    () -> assertEquals(1, reservedAfterFailure, "the reservation is kept"),
                    () -> assertTrue(lockAfterFailure, "the administration directory keeps its lock"),
                    () -> assertTrue(namedAfterFailure, "and the file that names its working tree"),
                    () -> assertEquals(GitResult.ok(Constants.R_HEADS + branch), repeated, "the repeated release"),
                    () -> assertFalse(adminAfterRepeat, "the administration directory is removed"),
                    () -> assertEquals(GitOutcome.OK, retried.outcome(),
                            "the same addition succeeds again: " + retried.detail()));
        }

        @Test
        @DisplayName("GDR-CORE-15: a release that may not delete the partial .git file of the addition fails with "
                + "everything in place, and removes it when it is repeated")
        void undeletablePartialGitFileIsRepeatable(@LocalRepository Repository source) throws Exception {
            assumeTrue(FileSystems.getDefault().supportedFileAttributeViews().contains("posix"), "POSIX permissions");
            var main = mainTree(source, temp);
            var branch = name();
            branchOn(main, branch);
            var path = main.root().resolve(name());
            endAfterReservation(main, path, branch);
            var admin = endBeforeTheMove(main, path, branch);
            var before = JGitWorktreeOperationsTest.tree(main.root());
            // the files of the target can be read, none can be deleted
            Files.setPosixFilePermissions(path, PosixFilePermissions.fromString("r-x------"));
            GitResult<String> failed;
            try {
                assumeFalse(Files.isWritable(path), "the permissions deny the access to this user");

                failed = operations.releaseBranchReservation(main.root(), branch);
            } finally {
                Files.setPosixFilePermissions(path, PosixFilePermissions.fromString("rwx------"));
            }
            var afterFailure = JGitWorktreeOperationsTest.tree(main.root());
            var repeated = operations.releaseBranchReservation(main.root(), branch);
            var adminAfterRepeat = Files.exists(admin);
            var retried = operations.worktreeAdd(onExistingBranch(main, path, branch, Constants.HEAD));

            assertAll(
                    () -> assertEquals(GitResult.of(GitOutcome.FAILED, "AccessDeniedException"), failed,
                            "the release fails with the exception class"),
                    () -> assertEquals(before, afterFailure,
                            "the partial file, the claim, the administration directory and the reservation are kept"),
                    () -> assertEquals(GitResult.ok(Constants.R_HEADS + branch), repeated, "the repeated release"),
                    () -> assertFalse(adminAfterRepeat, "the administration directory is removed"),
                    () -> assertEquals(GitOutcome.OK, retried.outcome(),
                            "the same addition succeeds again: " + retried.detail()));
        }

        @Test
        @DisplayName("GDR-CORE-15: a release whose administration directory cannot be listed fails before it "
                + "removes a file of the working tree, and removes both when it is repeated")
        void unlistableAdministrationKeepsItsTree(@LocalRepository Repository source) throws Exception {
            assumeTrue(FileSystems.getDefault().supportedFileAttributeViews().contains("posix"), "POSIX permissions");
            var main = mainTree(source, temp);
            var branch = name();
            branchOn(main, branch);
            var path = main.root().resolve(name());
            var admin = main.admin(path.getFileName().toString());
            endDuringCheckout(main, onExistingBranch(main, path, branch, Constants.HEAD));
            var file = Files.writeString(path.resolve(name()), content());
            // the files of the administration directory can be read by their names, its entries cannot be listed
            Files.setPosixFilePermissions(admin, PosixFilePermissions.fromString("-wx------"));
            GitResult<String> failed;
            int reservedAfterFailure;
            try {
                assumeFalse(Files.isReadable(admin), "the permissions deny the access to this user");

                failed = operations.releaseBranchReservation(main.root(), branch);
                reservedAfterFailure = reservations(main).size();
            } finally {
                Files.setPosixFilePermissions(admin, PosixFilePermissions.fromString("rwx------"));
            }
            var fileAfterFailure = Files.exists(file);
            var gitFileAfterFailure = Files.exists(path.resolve(Constants.DOT_GIT));
            var repeated = operations.releaseBranchReservation(main.root(), branch);

            assertAll(
                    () -> assertEquals(GitResult.of(GitOutcome.FAILED, "AccessDeniedException"), failed,
                            "the release fails with the exception class"),
                    () -> assertEquals(1, reservedAfterFailure, "the reservation is kept"),
                    () -> assertTrue(fileAfterFailure, "the file of the working tree is kept"),
                    () -> assertTrue(gitFileAfterFailure, "and its .git file"),
                    () -> assertEquals(GitResult.ok(Constants.R_HEADS + branch), repeated, "the repeated release"),
                    () -> assertFalse(Files.exists(admin), "the administration directory is removed"),
                    () -> assertFalse(Files.exists(path), "the directory is removed"));
        }
    }

    @Nested
    @DisplayName("a branch a rebase or a bisect holds")
    class BranchInUse {

        @Test
        @DisplayName("GDR-CORE-12: a branch whose rebase stopped is checked out, also while HEAD is detached")
        void stoppedRebaseHoldsItsBranch(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var file = main.files().getFirst();
            var topic = name();
            var root = main.root();
            String headDuringRebase;
            try (Git git = Git.open(root.toFile())) {
                git.checkout().setCreateBranch(true).setName(topic).call();
                Files.writeString(root.resolve(file), content() + "\n" + topic + "\n");
                git.commit().setAll(true).setMessage(content()).setAuthor(ident()).setCommitter(ident())
                        .setSign(false).call();
                git.checkout().setName(main.branch()).call();
                Files.writeString(root.resolve(file), content() + "\n" + main.branch() + "\n");
                git.commit().setAll(true).setMessage(content()).setAuthor(ident()).setCommitter(ident())
                        .setSign(false).call();
                git.checkout().setName(topic).call();
                var rebase = git.rebase().setUpstream(main.branch()).call();
                assertEquals(RebaseResult.Status.STOPPED, rebase.getStatus(), "the rebase stops at the conflict");
                headDuringRebase = git.getRepository().getFullBranch();
            }
            var path = root.resolve(name());

            var result = operations.worktreeAdd(onExistingBranch(main, path, topic, Constants.HEAD));

            assertAll(
                    () -> assertFalse(headDuringRebase.startsWith(Constants.R_REFS),
                            "HEAD names no branch while the rebase is stopped"),
                    () -> assertEquals(GitResult.of(GitOutcome.BRANCH_CHECKED_OUT, CHECKED_OUT), result,
                            "the branch that is being rebased is not added a second time"),
                    () -> assertFalse(Files.exists(path), "no target is left"),
                    () -> assertEquals(List.of(), reservations(main), "no reservation is left"));
        }

        @ParameterizedTest(name = "GDR-CORE-12: {0}")
        @CsvSource({"rebase-merge/head-name,refs/heads/", "rebase-apply/head-name,refs/heads/", "BISECT_START,''"})
        @DisplayName("GDR-CORE-12: a branch named in the state of a rebase or a bisect, of the main or of a linked "
                + "working tree, is checked out until that state is gone")
        void stateFileHoldsItsBranch(String stateFile, String prefix, @LocalRepository Repository source)
                throws Exception {
            var main = mainTree(source, temp);
            var linkedName = name();
            var linked = operations.worktreeAdd(onNewBranch(main, main.root().resolve(linkedName), name()));
            assertEquals(GitOutcome.OK, linked.outcome(), "the linked working tree is added: " + linked.detail());
            var results = new ArrayList<GitResult<Worktree>>();
            var afterwards = new ArrayList<GitOutcome>();

            for (Path gitDirectory : List.of(main.root().resolve(Constants.DOT_GIT), main.admin(linkedName))) {
                var branch = name();
                branchOn(main, branch);
                var state = gitDirectory.resolve(stateFile);
                Files.createDirectories(state.getParent());
                Files.writeString(state, prefix + branch + "\n");
                results.add(operations.worktreeAdd(
                        onExistingBranch(main, main.root().resolve(name()), branch, Constants.HEAD)));
                Files.delete(state);
                afterwards.add(operations.worktreeAdd(
                        onExistingBranch(main, main.root().resolve(name()), branch, Constants.HEAD)).outcome());
            }

            assertAll(
                    () -> assertEquals(List.of(GitResult.of(GitOutcome.BRANCH_CHECKED_OUT, CHECKED_OUT),
                                    GitResult.of(GitOutcome.BRANCH_CHECKED_OUT, CHECKED_OUT)), results,
                            "the branch is in use in the main and in the linked working tree"),
                    () -> assertEquals(List.of(GitOutcome.OK, GitOutcome.OK), afterwards,
                            "without the state the branch is added"));
        }

        @Test
        @DisplayName("GDR-CORE-12: a state file of a rebase that cannot be read fails the addition, and nothing is "
                + "left")
        void unreadableStateFileFailsTheAddition(@LocalRepository Repository source) throws Exception {
            assumeTrue(FileSystems.getDefault().supportedFileAttributeViews().contains("posix"), "POSIX permissions");
            var main = mainTree(source, temp);
            var branch = name();
            branchOn(main, branch);
            var state = main.root().resolve(Constants.DOT_GIT).resolve("rebase-merge").resolve("head-name");
            Files.createDirectories(state.getParent());
            // the rebase of another branch: once the file can be read, it does not hold the added one
            Files.writeString(state, Constants.R_HEADS + name() + "\n");
            var path = main.root().resolve(name());
            var before = JGitWorktreeOperationsTest.tree(main.root());
            Files.setPosixFilePermissions(state, PosixFilePermissions.fromString("---------"));
            GitResult<Worktree> failed;
            Set<Path> afterFailure;
            try {
                assumeFalse(Files.isReadable(state), "the permissions deny the access to this user");

                failed = operations.worktreeAdd(onExistingBranch(main, path, branch, Constants.HEAD));
                afterFailure = JGitWorktreeOperationsTest.tree(main.root());
            } finally {
                Files.setPosixFilePermissions(state, PosixFilePermissions.fromString("rw-------"));
            }
            var readable = operations.worktreeAdd(onExistingBranch(main, path, branch, Constants.HEAD));

            assertAll(
                    () -> assertEquals(GitResult.of(GitOutcome.FAILED, "AccessDeniedException"), failed,
                            "the addition fails with the exception class"),
                    () -> assertEquals(before, afterFailure, "no target, no reservation and no registration is left"),
                    () -> assertEquals(GitOutcome.OK, readable.outcome(),
                            "once the state can be read the branch is added: " + readable.detail()));
        }

        @Test
        @DisplayName("GDR-CORE-12: the state of a rebase or a bisect that started without a branch holds none")
        void stateWithoutABranchHoldsNone(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var branch = name();
            branchOn(main, branch);
            var gitDirectory = main.root().resolve(Constants.DOT_GIT);
            Files.createDirectories(gitDirectory.resolve("rebase-merge"));
            Files.createDirectories(gitDirectory.resolve("rebase-apply"));
            // a rebase that started on a detached HEAD: git 2.56.1 writes the text, JGit 8.0.0 RebaseCommand the id
            Files.writeString(gitDirectory.resolve("rebase-merge").resolve("head-name"), "detached HEAD\n");
            Files.writeString(gitDirectory.resolve("rebase-apply").resolve("head-name"), main.head().name() + "\n");
            // a bisect that started on a detached HEAD, as git 2.56.1 writes it
            Files.writeString(gitDirectory.resolve("BISECT_START"), main.head().name() + "\n");

            var result = operations.worktreeAdd(
                    onExistingBranch(main, main.root().resolve(name()), branch, Constants.HEAD));

            assertEquals(GitOutcome.OK, result.outcome(), "no branch is held: " + result.detail());
        }

        @Test
        @DisplayName("GDR-CORE-12: a branch named like a commit id is checked out while its bisect runs")
        void branchNamedLikeACommitIdIsHeldByItsBisect(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            // 40 hexadecimal digits that name no commit of the repository
            var branch = ObjectId.fromRaw(Constants.newMessageDigest().digest(name().getBytes(StandardCharsets.UTF_8)))
                    .name();
            branchOn(main, branch);
            var state = main.root().resolve(Constants.DOT_GIT).resolve("BISECT_START");
            // git 2.56.1 writes the short name of the branch, also one of this form
            Files.writeString(state, branch + "\n");

            var held = operations.worktreeAdd(
                    onExistingBranch(main, main.root().resolve(name()), branch, Constants.HEAD));
            Files.delete(state);
            var afterwards = operations.worktreeAdd(
                    onExistingBranch(main, main.root().resolve(name()), branch, Constants.HEAD));

            assertAll(
                    () -> assertEquals(GitResult.of(GitOutcome.BRANCH_CHECKED_OUT, CHECKED_OUT), held,
                            "the branch is in use while it is bisected"),
                    () -> assertEquals(GitOutcome.OK, afterwards.outcome(),
                            "without the state the branch is added: " + afterwards.detail()));
        }
    }
}
