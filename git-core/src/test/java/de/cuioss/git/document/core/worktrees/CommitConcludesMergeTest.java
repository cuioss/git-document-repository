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
import static de.cuioss.git.document.core.worktrees.CommitListedPathsTest.index;
import static de.cuioss.git.document.core.worktrees.CommitListedPathsTest.input;
import static de.cuioss.git.document.core.worktrees.CommitListedPathsTest.tree;
import static de.cuioss.git.document.core.worktrees.JGitWorktreeOperationsTest.mainTree;
import static de.cuioss.git.document.core.worktrees.JGitWorktreeOperationsTest.name;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.IntStream;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitResult;
import de.cuioss.git.document.testing.HermeticGitConfiguration;
import de.cuioss.git.document.testing.LocalRepository;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.eclipse.jgit.api.CherryPickResult;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.dircache.DirCache;
import org.eclipse.jgit.dircache.DirCacheEntry;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.treewalk.TreeWalk;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The commit of every change that concludes a merge whose conflicts were resolved to the content of {@code HEAD}
 * (GDR-CORE-13): the staged tree then equals {@code HEAD}, and the commit is created all the same, with the parents of
 * the merge. A cherry-pick resolved that way has nothing to commit.
 */
@HermeticGitConfiguration
@EnableGeneratorController
@DisplayName("commit that concludes a merge resolved to the content of HEAD")
class CommitConcludesMergeTest {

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

    /** Writes the content {@code HEAD} holds at a path into the working tree, as a resolution to our side does. */
    private static void takeOurs(Path root, String file) throws IOException {
        try (Git git = Git.open(root.toFile())) {
            Repository repository = git.getRepository();
            ObjectId tree = repository.resolve(Constants.HEAD + "^{tree}");
            try (TreeWalk walk = Objects.requireNonNull(TreeWalk.forPath(repository, file, tree), "the file of HEAD")) {
                Files.write(root.resolve(file), repository.open(walk.getObjectId(0)).getBytes());
            }
        }
    }

    private static List<String> parents(Path root, String commit) throws IOException {
        try (Git git = Git.open(root.toFile()); RevWalk walk = new RevWalk(git.getRepository())) {
            RevCommit parsed = walk.parseCommit(ObjectId.fromString(commit));
            return List.of(parsed.getParents()).stream().map(RevCommit::name).toList();
        }
    }

    /** The paths the index holds an entry of a stage above 0 for. */
    private static List<String> inConflict(Path root) throws IOException {
        try (Git git = Git.open(root.toFile())) {
            DirCache index = git.getRepository().readDirCache();
            return IntStream.range(0, index.getEntryCount()).mapToObj(index::getEntry)
                    .filter(entry -> entry.getStage() != DirCacheEntry.STAGE_0).map(DirCacheEntry::getPathString)
                    .distinct().toList();
        }
    }

    private static Path gitDir(Path root) throws IOException {
        try (Git git = Git.open(root.toFile())) {
            return git.getRepository().getDirectory().toPath();
        }
    }

    @ParameterizedTest(name = "GDR-CORE-13: interactive rebase {0}")
    @ValueSource(booleans = { false, true })
    @DisplayName("GDR-CORE-13: a merge within a rebase that is resolved to the content of HEAD is concluded with both "
            + "parents")
    void mergeDuringRebaseIsConcluded(boolean interactive, @LocalRepository Repository source) throws Exception {
        var main = mainTree(source, temp);
        var file = main.files().getFirst();
        var merged = CommitListedPathsRefusalTest.conflict(main, file);
        var mine = head(main.root());
        takeOurs(main.root(), file);
        // the state JGit 8.0.0 Repository.getRepositoryState reads as a rebase: the directory rebase-merge, with
        // the file interactive for an interactive one
        var state = Files.createDirectory(gitDir(main.root()).resolve("rebase-merge"));
        if (interactive) {
            Files.createFile(state.resolve("interactive"));
        }

        var result = operations.commit(input(main.root()));

        assertAll(
                () -> assertEquals(GitOutcome.OK, result.outcome(), "the merge is concluded: " + result.detail()),
                () -> assertEquals(List.of(mine, merged), parents(main.root(), head(main.root())),
                        "the commit has the parents of the merge"),
                () -> assertEquals(List.of(), inConflict(main.root()), "no entry is left in conflict"));
    }

    @Test
    @DisplayName("GDR-CORE-13: a merge resolved to the content of HEAD is concluded with both parents, no entry left in "
            + "conflict")
    void mergeResolvedToOurSideIsConcluded(@LocalRepository Repository source) throws Exception {
        var main = mainTree(source, temp);
        var file = main.files().getFirst();
        var merged = CommitListedPathsRefusalTest.conflict(main, file);
        var mine = head(main.root());
        var ours = tree(main.root(), Constants.HEAD);
        var conflictBefore = inConflict(main.root());
        takeOurs(main.root(), file);

        var result = operations.commit(input(main.root()));

        var commit = result.value();
        assertAll(
                () -> assertFalse(conflictBefore.isEmpty(), "the merge left the file in conflict"),
                () -> assertEquals(GitOutcome.OK, result.outcome(), "the merge is concluded: " + result.detail()),
                () -> assertNotNull(commit, "the commit is returned"),
                () -> assertEquals(List.of(mine, merged), parents(main.root(), head(main.root())),
                        "the commit has the parents of the merge"),
                () -> assertEquals(ours, tree(main.root(), Constants.HEAD), "its tree is the one HEAD had"),
                () -> assertEquals(List.of(), inConflict(main.root()), "no entry is left in conflict"),
                () -> assertEquals(Set.of(), Objects.requireNonNull(operations.worktreeStatus(main.root()).value())
                        .all(), "nothing is left to commit"),
                () -> assertFalse(Files.exists(gitDir(main.root()).resolve(Constants.MERGE_HEAD)),
                        "the head of the merge is cleared"));
    }

    @Test
    @DisplayName("GDR-CORE-13: a cherry-pick resolved to the content of HEAD has nothing to commit and keeps its "
            + "conflict entries")
    void cherryPickResolvedToOurSideHasNothingToCommit(@LocalRepository Repository source) throws Exception {
        var main = mainTree(source, temp);
        var file = main.files().getFirst();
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
            var picked = git.cherryPick().include(git.getRepository().exactRef(Constants.R_HEADS + other)).call();
            assertEquals(CherryPickResult.CherryPickStatus.CONFLICTING, picked.getStatus(), "the cherry-pick conflicts");
        }
        var mine = head(root);
        var indexBefore = index(root);
        takeOurs(root, file);

        var result = operations.commit(input(root));

        assertAll(
                () -> assertEquals(GitResult.of(GitOutcome.NOTHING_TO_COMMIT, "no changes"), result,
                        "the staged tree equals HEAD and the repository holds no merge heads"),
                () -> assertNull(result.value(), "no commit is returned"),
                () -> assertEquals(mine, head(root), "no commit is made"),
                () -> assertEquals(indexBefore, index(root), "the index is as it was, the conflict entries included"),
                () -> assertFalse(inConflict(root).isEmpty(), "the file is still in conflict"));
    }
}
