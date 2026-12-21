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

import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitResult;
import de.cuioss.git.document.core.RefusingFS;
import de.cuioss.git.document.core.RepositoryOperations.GitCommitInfo;
import de.cuioss.git.document.core.RepositoryOperations.Identity;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The operations on the working trees of a repository: adding, listing and removing linked working trees
 * (GDR-CORE-12), the commit from a working tree (GDR-CORE-13), the status of a working tree and the release of a branch
 * reservation left by an ended process (GDR-CORE-15). One method per operation, typed inputs, and results carrying the
 * closed {@link GitOutcome} of {@code git-core} (GDR-GEN-3).
 * <p>
 * Every repository an implementation opens is built on {@link RefusingFS}, so no operation starts a process through
 * the repository's file system; an operation that would run a hook ends {@link GitOutcome#REFUSED_BY_POLICY} with the
 * refused capability in the detail. The guarantee is conditional on the startup exception of {@code git-core}
 * (GDR-CORE-1): JGit reads the user and system configuration through its process-wide {@code SystemReader}, which the
 * operations do not replace, and the default reader runs {@code git} once per JVM to locate the system
 * configuration. No process starts only where the application installed {@link RefusingFS#systemReader} before any
 * JGit use. No result detail carries an author or committer name, an e-mail address or a commit message (GDR-NFR-3).
 * <p>
 * An implementation reports every expected failure of an operation as a {@link de.cuioss.git.document.core.GitResult}
 * with its {@link GitOutcome}, caught by its specific type: an I/O failure, an invalid configuration value, a refused
 * capability, a repository without a working tree. Any other exception, an unexpected unchecked one of JGit or a
 * programming error, is not turned into {@link GitOutcome#FAILED}: it propagates unchanged to the caller of the
 * operation. {@link JGitWorktreeOperations} names the exceptions it reports, checked against JGit 7.8.1, and rolls back
 * an addition before such an exception leaves {@link #worktreeAdd(WorktreeAddInput)}.
 *
 * @since 0.1
 */
public interface WorktreeOperations {

    /**
     * Creates a linked working tree in git's own layout, so {@code git worktree list} reads it. The start point and
     * the branch are classified by {@code GitIdentity}: an ambiguous name is refused with its candidates in the detail,
     * and an abbreviated or unknown start point is never resolved, also not for an existing branch. The target is
     * claimed exclusively and the branch, a new one like an existing one, is reserved until the new working tree is
     * complete, registered and checked out, so of two concurrent additions for one target or one branch exactly one
     * succeeds. A refused or failed addition removes only
     * what it created itself: the target directory or its contents, its administration directory and the branch it
     * created, the latter only while it still points at the start. A reservation left by a process that ended during an
     * addition keeps its branch {@link GitOutcome#BRANCH_CHECKED_OUT}; {@link #releaseBranchReservation(Path, String)}
     * is the way out of it. The same holds for a reservation whose release fails once the working tree is complete:
     * the addition ends {@link GitOutcome#OK} with the working tree kept, the failure is logged without an argument,
     * and the reservation left behind is released by {@link #releaseBranchReservation(Path, String)}. An invalid
     * configuration value the checkout reads, such as {@code core.autocrlf}, ends {@link GitOutcome#FAILED} with the
     * failure class only, after the addition was rolled back.
     *
     * @param input the input
     * @return {@link GitOutcome#OK} with the new working tree, also if its branch reservation could not be released,
     *         {@link GitOutcome#ALREADY_EXISTS} if the path is not
     *         empty or claimed by another addition, or the branch to create exists,
     *         {@link GitOutcome#BRANCH_CHECKED_OUT} also for a branch another addition reserved,
     *         {@link GitOutcome#NOT_FOUND} for an unknown branch or an unknown or abbreviated start point,
     *         {@link GitOutcome#AMBIGUOUS}, {@link GitOutcome#IDENTITY_MISMATCH}, {@link GitOutcome#PATH_REFUSED} for a
     *         path outside the main working tree, for a root that is a linked working tree, for a bare root, whose
     *         root is its git directory, and for a path inside the git directory or inside another linked working
     *         tree, {@link GitOutcome#REFUSED_BY_POLICY} for a branch name that is no valid branch name (also
     *         {@code HEAD}, {@code @}, a leading {@code -}, a component ending {@code .lock} and a name starting
     *         {@code refs/}) and for a refused capability, {@link GitOutcome#NOT_A_REPOSITORY} or
     *         {@link GitOutcome#FAILED}
     */
    GitResult<Worktree> worktreeAdd(WorktreeAddInput input);

    /**
     * Lists the working trees of a repository: the main working tree first, then the linked working trees by name.
     *
     * @param root any working-tree root of the repository
     * @return {@link GitOutcome#OK} with the working trees, {@link GitOutcome#NOT_A_REPOSITORY} or
     *         {@link GitOutcome#FAILED}, also for a repository without a working tree
     */
    GitResult<List<Worktree>> worktreeList(Path root);

    /**
     * Removes a clean, unlocked linked working tree and its administration files; the removal is never forced. The
     * registered paths are compared as real paths, the repository at the registered path must be the registered
     * working tree, and a prunable working tree is removed by its administration files only, so a directory that
     * reuses its path is kept.
     * <p>
     * The caller guarantees exclusive use of the working tree from the call until it returns: the check that the
     * working tree is clean and its deletion cannot be made one atomic step, so a change written in between is deleted
     * with it.
     * <p>
     * A path is resolved segment by segment as a real path, and only a missing segment, or one below a file, is taken
     * as missing; a segment that cannot be resolved for another reason, a directory without access or a symbolic-link
     * loop, ends the removal {@link GitOutcome#FAILED} with the exception class, nothing removed.
     *
     * @param root     the main working-tree root
     * @param worktree the root of the linked working tree to remove
     * @return {@link GitOutcome#OK} with the removed root, {@link GitOutcome#WORKTREE_NOT_FOUND}, also for another
     *         repository at the registered path, {@link GitOutcome#WORKTREE_DIRTY}, {@link GitOutcome#WORKTREE_LOCKED},
     *         {@link GitOutcome#PATH_REFUSED} for the main working tree, {@link GitOutcome#REFUSED_BY_POLICY},
     *         {@link GitOutcome#NOT_A_REPOSITORY} or {@link GitOutcome#FAILED}, also for a repository without a
     *         working tree, for a path segment that cannot be resolved (access denied, symbolic-link loop) and for an
     *         invalid configuration value the status check reads, such as {@code core.autocrlf}, with the failure
     *         class only
     */
    GitResult<Path> worktreeRemove(Path root, Path worktree);

    /**
     * Stages every change of a working tree (additions, modifications, deletions) and commits it without signing. The
     * root of a registered linked working tree inside it is not staged. A present {@code pre-commit},
     * {@code commit-msg} or {@code post-commit} hook ends the operation before anything is staged or committed. A
     * commit in a linked working tree writes its {@code HEAD} reflog entry to that working tree's own log, as git
     * does. A reflog entry that cannot be written for an expected reason does not fail a created commit: for an
     * {@link java.io.IOException} of a log file or of reading {@code HEAD}, and for an invalid
     * {@code core.logAllRefUpdates} value, the result is {@link GitOutcome#OK} with the commit, and the omission is
     * logged with the commit id. Any other exception of writing a reflog entry propagates after the commit and its
     * branch were stored, so the commit exists without a returned result. An invalid configuration
     * value the staging reads, such as {@code core.autocrlf}, ends {@link GitOutcome#FAILED} with the failure class
     * only, before anything is committed.
     *
     * @param input the input
     * @return {@link GitOutcome#OK} with the commit, {@link GitOutcome#NOTHING_TO_COMMIT},
     *         {@link GitOutcome#REFUSED_BY_POLICY} for a present hook, {@link GitOutcome#NOT_A_REPOSITORY} or
     *         {@link GitOutcome#FAILED}, also for a repository without a working tree and for an invalid
     *         configuration value
     * @throws RuntimeException an unchecked exception of writing a reflog entry other than the expected ones, after the
     *                          commit and its branch were stored
     */
    GitResult<GitCommitInfo> commit(GitCommitInput input);

    /**
     * Reports which paths of a working tree differ from its index or its {@code HEAD}, as three sets of
     * repository-relative paths with {@code /} separators; ignored files are not reported. A path may be in more
     * than one set: a file removed from the index but still on disk is both deleted and untracked.
     *
     * @param root the working-tree root, of the main or of a linked working tree
     * @return {@link GitOutcome#OK} with the status, {@link GitOutcome#REFUSED_BY_POLICY} for a capability the
     *         policy refuses, {@link GitOutcome#NOT_A_REPOSITORY} or {@link GitOutcome#FAILED}, also for a repository
     *         without a working tree and for an invalid configuration value the status reads, such as
     *         {@code core.autocrlf}, with the failure class only
     */
    GitResult<WorktreeStatus> worktreeStatus(Path root);

    /**
     * Releases the reservation of a branch (GDR-CORE-15). An addition reserves its branch, a new one like an existing one,
     * with a reservation file in the common git directory, {@code worktree-branch-<SHA-1 of the full branch name>.lock},
     * and deletes it once the new working tree is registered or the addition ended. A process that ends between the two
     * leaves the reservation behind, as does a complete addition whose release of it failed, and every later addition
     * of that branch ends
     * {@link GitOutcome#BRANCH_CHECKED_OUT} although no working tree has it checked out; this operation is the way out.
     * <p>
     * The caller guarantees that no addition of that branch runs, in any process, from the call until it returns: a
     * reservation held by a running addition cannot be told apart from a left one, so releasing it would let a second
     * addition of the branch proceed. The deletion itself is one atomic {@link java.nio.file.Files#delete} of the
     * reservation file, so of two concurrent releases exactly one reports it. The operation deletes the reservation
     * file and nothing else, and starts no process.
     * <p>
     * The branch is checked only for a valid reference name {@code refs/heads/<branch>} (JGit 7.8.1
     * {@code Repository.isValidRefName}), not for the branch-name rules an addition applies on top, so a reservation
     * left for {@code HEAD}, {@code @}, a name with a leading {@code -} or one starting {@code refs/} can be released.
     *
     * @param root   any working-tree root of the repository
     * @param branch the short branch name, as given to {@link #worktreeAdd(WorktreeAddInput)}
     * @return {@link GitOutcome#OK} with the full branch name ({@code refs/heads/<branch>}) whose reservation was
     *         deleted, {@link GitOutcome#NOT_FOUND} if the branch has no reservation,
     *         {@link GitOutcome#REFUSED_BY_POLICY} for a branch whose {@code refs/heads/<branch>} is no valid
     *         reference name,
     *         {@link GitOutcome#NOT_A_REPOSITORY} or {@link GitOutcome#FAILED}, also for a repository without a working
     *         tree
     * @throws NullPointerException if {@code root} or {@code branch} is {@code null}
     * @since 0.1
     */
    GitResult<String> releaseBranchReservation(Path root, String branch);

    /**
     * The status of a working tree: the paths that differ from its index or its {@code HEAD}, by kind. Each set is
     * an unmodifiable copy sorted by path; the sets need not be disjoint.
     *
     * @param changed   the paths with content that differs: added to the index, changed in the index, modified on
     *                  disk or in conflict
     * @param untracked the paths on disk that are neither in the index nor ignored
     * @param deleted   the paths removed from the index or missing on disk
     * @since 0.1
     */
    record WorktreeStatus(Set<String> changed, Set<String> untracked, Set<String> deleted) {

        /**
         * Requires each set and stores an unmodifiable copy sorted by path.
         *
         * @param changed   the changed paths
         * @param untracked the untracked paths
         * @param deleted   the deleted paths
         * @throws NullPointerException if a set or one of its paths is {@code null}
         */
        public WorktreeStatus {
            changed = sortedCopy(changed, "changed");
            untracked = sortedCopy(untracked, "untracked");
            deleted = sortedCopy(deleted, "deleted");
        }

        private static Set<String> sortedCopy(Set<String> paths, String component) {
            Objects.requireNonNull(paths, component);
            return Collections.unmodifiableSortedSet(new TreeSet<>(paths));
        }
    }

    /**
     * A working tree of a repository.
     *
     * @param path     the working-tree root
     * @param name     the administrative name; {@code null} for the main working tree
     * @param branch   the checked-out branch; {@code null} when detached
     * @param head     the {@code HEAD} commit id; {@code null} when unborn or not recorded as an id
     * @param main     whether this is the main working tree
     * @param locked   whether the linked working tree is locked
     * @param prunable whether the directory of the linked working tree is gone
     * @since 0.1
     */
    @Builder
    record Worktree(Path path, @Nullable String name, @Nullable String branch, @Nullable String head, boolean main,
    boolean locked, boolean prunable) {

        /**
         * Requires the path.
         *
         * @param path     the working-tree root
         * @param name     the administrative name
         * @param branch   the branch
         * @param head     the head commit id
         * @param main     whether this is the main working tree
         * @param locked   whether the working tree is locked
         * @param prunable whether the working tree is prunable
         * @throws NullPointerException if {@code path} is {@code null}
         */
        public Worktree {
            Objects.requireNonNull(path, "path");
        }
    }

    /**
     * Input of {@link #worktreeAdd(WorktreeAddInput)}.
     *
     * @param root         the main working-tree root
     * @param path         the new working-tree root; must lie inside {@code root}, outside its git directory and
     *                     outside every linked working-tree root, and not exist or be empty
     * @param branch       the branch to check out; {@code null} for a detached working tree
     * @param createBranch whether to create {@code branch} at {@code startPoint}
     * @param startPoint   the start point: {@code HEAD}, a reference by its short or full name, or a full commit id;
     *                     for an existing branch it must be known, and only a full commit id is checked against the
     *                     branch
     * @since 0.1
     */
    @Builder
    record WorktreeAddInput(Path root, Path path, @Nullable String branch, boolean createBranch, String startPoint) {

        /**
         * Requires the roots and the start point.
         *
         * @param root         the main working-tree root
         * @param path         the new working-tree root
         * @param branch       the branch
         * @param createBranch whether to create the branch
         * @param startPoint   the start point
         * @throws NullPointerException if {@code root}, {@code path} or {@code startPoint} is {@code null}
         */
        public WorktreeAddInput {
            Objects.requireNonNull(root, "root");
            Objects.requireNonNull(path, "path");
            Objects.requireNonNull(startPoint, "startPoint");
        }
    }

    /**
     * Input of {@link #commit(GitCommitInput)}.
     *
     * @param root      the working-tree root
     * @param message   the full commit message, held in memory and never written to a file
     * @param author    the author
     * @param committer the committer
     * @since 0.1
     */
    @Builder
    record GitCommitInput(Path root, String message, Identity author, Identity committer) {

        /**
         * Requires every value.
         *
         * @param root      the working-tree root
         * @param message   the message
         * @param author    the author
         * @param committer the committer
         * @throws NullPointerException if a value is {@code null}
         */
        public GitCommitInput {
            Objects.requireNonNull(root, "root");
            Objects.requireNonNull(message, "message");
            Objects.requireNonNull(author, "author");
            Objects.requireNonNull(committer, "committer");
        }
    }
}
