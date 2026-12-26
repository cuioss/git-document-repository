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
import static de.cuioss.git.document.core.worktrees.CommitListedPathsTest.stage;
import static de.cuioss.git.document.core.worktrees.JGitWorktreeOperationsTest.mainTree;
import static de.cuioss.git.document.core.worktrees.JGitWorktreeOperationsTest.name;
import static de.cuioss.git.document.core.worktrees.JGitWorktreeOperationsTest.onNewBranch;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitResult;
import de.cuioss.git.document.core.worktrees.JGitWorktreeOperationsTest.MainTree;
import de.cuioss.git.document.core.worktrees.WorktreeOperations.Worktree;
import de.cuioss.git.document.testing.HermeticGitConfiguration;
import de.cuioss.git.document.testing.LocalRepository;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.errors.GitAPIException;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.storage.file.FileRepositoryBuilder;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * What a removal of a linked working tree keeps (GDR-CORE-12): a working tree counts as gone only when its
 * {@code .git} file is missing or lies below a file, so one the process cannot inspect ends the call as a failure with
 * its administration directory kept, and a working tree whose administration directory holds the repository of a
 * submodule is not removed.
 */
@HermeticGitConfiguration
@EnableGeneratorController
@DisplayName("what a removal of a linked working tree keeps")
class RemovalGuardsTest {

    private static final String SUBMODULE = "the working tree holds the repository of a submodule";

    @TempDir
    Path temp;

    private JGitWorktreeOperations operations;

    @BeforeEach
    void createOperations() {
        operations = new JGitWorktreeOperations();
    }

    private Worktree added(MainTree main) {
        var result = operations.worktreeAdd(onNewBranch(main, main.root().resolve(name()), name()));
        return Objects.requireNonNull(result.value(), "the working tree is added: " + result.detail());
    }

    /**
     * Initialises a repository in the administration directory of a linked working tree with its working tree below
     * that of the linked one, as git lays out an initialised submodule of a linked working tree (git 2.56.1 keeps it
     * in {@code worktrees/<name>/modules/<path>}), commits a file there and records that commit in the linked working
     * tree.
     *
     * @return the git directory of the submodule
     */
    private static Path addSubmodule(MainTree main, Worktree linked, String path)
            throws IOException, GitAPIException {
        var gitDirectory = main.admin(Objects.requireNonNull(linked.name())).resolve("modules").resolve(path);
        var workTree = linked.path().resolve(path);
        try (Git git = Git.init().setGitDir(gitDirectory.toFile()).setDirectory(workTree.toFile()).call()) {
            Files.writeString(workTree.resolve(name()), content() + "\n");
            git.add().addFilepattern(".").call();
            git.commit().setMessage(content()).setAuthor(ident()).setCommitter(ident()).setSign(false).call();
        }
        try (Git git = Git.open(linked.path().toFile())) {
            git.add().addFilepattern(".").call();
            git.commit().setMessage(content()).setAuthor(ident()).setCommitter(ident()).setSign(false).call();
        }
        return gitDirectory;
    }

    @Test
    @DisplayName("GDR-CORE-12: a linked working tree the process may not enter is not gone: listing and removal fail, "
            + "its administration directory and its staged change are kept")
    void treeWithoutAccessIsNotPrunable(@LocalRepository Repository source) throws Exception {
        assumeTrue(FileSystems.getDefault().supportedFileAttributeViews().contains("posix"), "POSIX permissions");
        var main = mainTree(source, temp);
        var linked = added(main);
        var file = main.files().getFirst();
        edit(linked.path().resolve(file));
        stage(linked.path(), file);
        var admin = main.admin(Objects.requireNonNull(linked.name()));
        var indexBefore = Files.readAllBytes(admin.resolve("index"));
        Files.setPosixFilePermissions(linked.path(), PosixFilePermissions.fromString("---------"));
        GitResult<List<Worktree>> listed;
        GitResult<Path> removed;
        boolean adminKept;
        try {
            assumeFalse(Files.isExecutable(linked.path()), "the permissions deny the access to this user");

            listed = operations.worktreeList(main.root());
            removed = operations.worktreeRemove(main.root(), linked.path());
            adminKept = Files.isDirectory(admin);
        } finally {
            Files.setPosixFilePermissions(linked.path(), PosixFilePermissions.fromString("rwx------"));
        }
        var afterwards = operations.worktreeList(main.root());

        assertAll(
                () -> assertEquals(GitResult.of(GitOutcome.FAILED, "AccessDeniedException"), listed,
                        "the working tree cannot be inspected, so the listing fails"),
                () -> assertEquals(GitResult.of(GitOutcome.FAILED, "AccessDeniedException"), removed,
                        "the working tree cannot be inspected, so the removal fails"),
                () -> assertTrue(adminKept, "the administration directory is kept"),
                () -> assertArrayEquals(indexBefore, Files.readAllBytes(admin.resolve("index")),
                        "the index with the staged change is kept"),
                () -> assertTrue(Files.isDirectory(linked.path()), "the directory is kept"),
                () -> assertEquals(List.of(false, false), Objects.requireNonNull(afterwards.value()).stream()
                        .map(Worktree::prunable).toList(), "with access, the working tree is listed and not prunable"));
    }

    @Test
    @DisplayName("GDR-CORE-12: a linked working tree whose directory is gone or replaced by a file is prunable, and "
            + "its removal deletes the administration directory only")
    void missingTreeIsPrunable(@LocalRepository Repository source) throws Exception {
        var main = mainTree(source, temp);
        var gone = added(main);
        var replaced = added(main);
        LinkedWorktrees.deleteTree(gone.path());
        LinkedWorktrees.deleteTree(replaced.path());
        Files.writeString(replaced.path(), content());

        var prunable = Objects.requireNonNull(operations.worktreeList(main.root()).value()).stream()
                .filter(Worktree::prunable).map(Worktree::path).collect(Collectors.toSet());
        var goneRemoved = operations.worktreeRemove(main.root(), gone.path());
        var replacedRemoved = operations.worktreeRemove(main.root(), replaced.path());

        assertAll(
                () -> assertEquals(Set.of(gone.path(), replaced.path()), prunable, "both are listed prunable"),
                () -> assertEquals(GitOutcome.OK, goneRemoved.outcome(), "the missing one: " + goneRemoved.detail()),
                () -> assertEquals(GitOutcome.OK, replacedRemoved.outcome(),
                        "the one below a file: " + replacedRemoved.detail()),
                () -> assertFalse(Files.exists(main.admin(Objects.requireNonNull(gone.name()))),
                        "the administration directory of the missing one is deleted"),
                () -> assertFalse(Files.exists(main.admin(Objects.requireNonNull(replaced.name()))),
                        "the administration directory of the replaced one is deleted"),
                () -> assertTrue(Files.isRegularFile(replaced.path()), "the file at the path is kept"));
    }

    @Test
    @DisplayName("GDR-CORE-12: a clean linked working tree with an initialised submodule is not removed, and the "
            + "repository of the submodule keeps its commits")
    void treeWithASubmoduleIsRefused(@LocalRepository Repository source) throws Exception {
        var main = mainTree(source, temp);
        var linked = added(main);
        var path = name();
        var gitDirectory = addSubmodule(main, linked, path);
        String onlyThere;
        try (Git git = Git.open(linked.path().resolve(path).toFile())) {
            var recorded = git.getRepository().resolve(Constants.HEAD);
            git.checkout().setCreateBranch(true).setName(name()).call();
            Files.writeString(linked.path().resolve(path).resolve(name()), content() + "\n");
            git.add().addFilepattern(".").call();
            onlyThere = git.commit().setMessage(content()).setAuthor(ident()).setCommitter(ident()).setSign(false)
                    .call().name();
            git.checkout().setName(recorded.name()).call();
        }
        var status = operations.worktreeStatus(linked.path());

        var result = operations.worktreeRemove(main.root(), linked.path());

        assertAll(
                () -> assertEquals(Set.of(), Objects.requireNonNull(status.value()).all(),
                        "the working tree is clean: the submodule is at its recorded commit"),
                () -> assertEquals(GitResult.of(GitOutcome.PATH_REFUSED, SUBMODULE), result,
                        "the removal is refused with a detail of its own"),
                () -> assertTrue(Files.isDirectory(linked.path()), "the working tree is kept"),
                () -> assertTrue(Files.isDirectory(gitDirectory), "the repository of the submodule is kept"),
                () -> assertEquals(onlyThere, commitOf(gitDirectory, onlyThere), "with the commit only it holds"));
    }

    @Test
    @DisplayName("GDR-CORE-12: a prunable linked working tree whose administration directory holds the repository of "
            + "a submodule is not removed either")
    void prunableTreeWithASubmoduleIsRefused(@LocalRepository Repository source) throws Exception {
        var main = mainTree(source, temp);
        var linked = added(main);
        var gitDirectory = addSubmodule(main, linked, name());
        LinkedWorktrees.deleteTree(linked.path());

        var result = operations.worktreeRemove(main.root(), linked.path());

        assertAll(
                () -> assertEquals(GitResult.of(GitOutcome.PATH_REFUSED, SUBMODULE), result,
                        "the removal is refused with a detail of its own"),
                () -> assertTrue(Files.isDirectory(gitDirectory), "the repository of the submodule is kept"));
    }

    @Test
    @DisplayName("GDR-CORE-12: a clean linked working tree whose submodule keeps its repository in the working tree "
            + "is not removed")
    void treeWithANestedRepositoryIsRefused(@LocalRepository Repository source) throws Exception {
        var main = mainTree(source, temp);
        var linked = added(main);
        var nested = linked.path().resolve(name());
        try (Git git = Git.init().setDirectory(nested.toFile()).call()) {
            Files.writeString(nested.resolve(name()), content() + "\n");
            git.add().addFilepattern(".").call();
            git.commit().setMessage(content()).setAuthor(ident()).setCommitter(ident()).setSign(false).call();
        }
        commitAll(linked.path());
        var status = operations.worktreeStatus(linked.path());

        var result = operations.worktreeRemove(main.root(), linked.path());

        assertAll(
                () -> assertEquals(Set.of(), Objects.requireNonNull(status.value()).all(),
                        "the working tree is clean: the nested repository is at its recorded commit"),
                () -> assertEquals(GitResult.of(GitOutcome.PATH_REFUSED, SUBMODULE), result,
                        "the removal is refused with a detail of its own"),
                () -> assertTrue(Files.isDirectory(nested.resolve(Constants.DOT_GIT)),
                        "the repository in the working tree is kept"));
    }

    @Test
    @DisplayName("GDR-CORE-12: a linked working tree is not removed while the .git entry of a submodule or the "
            + "directory modules is a symbolic link to a missing target")
    void treeWithADanglingGitLinkIsRefused(@LocalRepository Repository source) throws Exception {
        var main = mainTree(source, temp);
        var linked = added(main);
        var nested = linked.path().resolve(name());
        try (Git git = Git.init().setDirectory(nested.toFile()).call()) {
            git.commit().setMessage(content()).setAuthor(ident()).setCommitter(ident()).setSign(false).call();
        }
        commitAll(linked.path());
        var other = added(main);
        // the repositories the links name are out of reach, as on a volume that is not mounted
        var missing = temp.resolve(name());
        var gitLink = nested.resolve(Constants.DOT_GIT);
        LinkedWorktrees.deleteTree(gitLink);
        Files.createSymbolicLink(gitLink, missing);
        var modulesLink = main.admin(Objects.requireNonNull(other.name())).resolve("modules");
        Files.createSymbolicLink(modulesLink, missing);

        var ofGitLink = operations.worktreeRemove(main.root(), linked.path());
        var ofModulesLink = operations.worktreeRemove(main.root(), other.path());

        var refused = GitResult.of(GitOutcome.PATH_REFUSED, SUBMODULE);
        assertAll(
                () -> assertEquals(refused, ofGitLink, "the submodule whose .git entry is a link"),
                () -> assertEquals(refused, ofModulesLink, "the administration directory whose modules is a link"),
                () -> assertTrue(Files.isSymbolicLink(gitLink), "the link in the working tree is kept"),
                () -> assertTrue(Files.isSymbolicLink(modulesLink), "the link in the administration is kept"));
    }

    /** The id of a commit as the repository in a git directory reads it. */
    private static String commitOf(Path gitDirectory, String id) throws IOException {
        try (Repository repository = new FileRepositoryBuilder()
                     .setGitDir(gitDirectory.toFile()).build()) {
            return Objects.requireNonNull(repository.resolve(id + "^{commit}"), "the commit").name();
        }
    }
}
