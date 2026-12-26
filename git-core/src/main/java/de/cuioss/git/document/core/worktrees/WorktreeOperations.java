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
import lombok.Singular;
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
 * <strong>The root.</strong> Every operation takes the root of a working tree: the directory that holds its
 * {@code .git} entry, a directory in the main working tree and a file in a linked one. A root without that entry is
 * {@link GitOutcome#NOT_A_REPOSITORY}, also a directory below a root, the root of a removed linked working tree and a
 * bare repository: no parent directory is searched, so an operation never runs on another working tree than the one
 * its root names. A root whose entry cannot be inspected, such as one below a directory without access, is
 * {@link GitOutcome#FAILED} with the exception class.
 * <p>
 * <strong>Repository forms.</strong> In a repository that keeps its references in the {@code reftable} format only
 * the main working tree is served: every operation with the root of a linked working tree, every addition and the
 * removal of a linked working tree is {@link GitOutcome#REFUSED_BY_POLICY} with the detail
 * {@code a linked working tree of a reftable repository}, nothing written, and {@link #worktreeList(Path)} with the
 * main root lists the linked working trees without branch and {@code HEAD}. In a sparse checkout a commit keeps the
 * files the working tree deliberately does not hold; an index written as a sparse index cannot be read and ends
 * {@link GitOutcome#FAILED}.
 * <p>
 * An implementation reports every expected failure of an operation as a {@link de.cuioss.git.document.core.GitResult}
 * with its {@link GitOutcome}, caught by its specific type: an I/O failure, an invalid configuration value, a refused
 * capability, a repository without a working tree. Any other exception, an unexpected unchecked one of JGit or a
 * programming error, is not turned into {@link GitOutcome#FAILED}: it propagates unchanged to the caller of the
 * operation. {@link JGitWorktreeOperations} names the exceptions it reports, checked against JGit 8.0.0, and rolls back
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
     * created, the latter only while it still points at the start. A branch is checked out, and its addition
     * {@link GitOutcome#BRANCH_CHECKED_OUT}, while {@code HEAD} of a working tree names it and while a rebase or a
     * bisect of a working tree holds it ({@code rebase-merge/head-name}, {@code rebase-apply/head-name} and
     * {@code BISECT_START} of its git directory), during which {@code HEAD} names no branch or another one. A process
     * that ended during an addition on a branch leaves the reservation, which keeps the branch
     * {@link GitOutcome#BRANCH_CHECKED_OUT}, and what the addition had claimed by then, which keeps its target
     * {@link GitOutcome#ALREADY_EXISTS}; {@link #releaseBranchReservation(Path, String)} is the way out of both. An
     * addition without a branch reserves nothing, so what it leaves is removed by hand. The same holds for a
     * reservation whose release fails once the working tree is complete:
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
     *         path outside the main working tree, for a root that is a linked working tree and for a path inside the
     *         git directory or inside another linked working tree, {@link GitOutcome#REFUSED_BY_POLICY} for a branch
     *         name that is no valid branch name (also {@code HEAD}, {@code @}, a leading {@code -}, a component
     *         ending {@code .lock} and a name starting {@code refs/}), for a refused capability and for a repository
     *         of the {@code reftable} format, {@link GitOutcome#NOT_A_REPOSITORY}, also for a bare root, or
     *         {@link GitOutcome#FAILED}
     */
    GitResult<Worktree> worktreeAdd(WorktreeAddInput input);

    /**
     * Lists the working trees of a repository: the main working tree first, then the linked working trees by name. A
     * linked working tree is prunable only when its {@code .git} file is missing or lies below a file; one whose
     * {@code .git} file cannot be inspected, such as a directory the process may not enter, ends the listing
     * {@link GitOutcome#FAILED} with the exception class.
     *
     * @param root any working-tree root of the repository
     * @return {@link GitOutcome#OK} with the working trees, {@link GitOutcome#REFUSED_BY_POLICY} for the root of a
     *         linked working tree of a {@code reftable} repository, {@link GitOutcome#NOT_A_REPOSITORY} or
     *         {@link GitOutcome#FAILED}, also for a linked working tree of a bare repository and for a linked working
     *         tree that cannot be inspected
     */
    GitResult<List<Worktree>> worktreeList(Path root);

    /**
     * Removes a clean, unlocked linked working tree and its administration files; the removal is never forced. The
     * registered paths are compared as real paths, the repository at the registered path must be the registered
     * working tree, and a prunable working tree is removed by its administration files only, so a directory that
     * reuses its path is kept.
     * <p>
     * A working tree that holds the repository of a submodule is not removed: one whose administration directory holds
     * {@code modules}, where git keeps the repositories of the submodules of a linked working tree, prunable or not,
     * and one whose index holds a submodule whose directory holds a {@code .git} entry. An entry that is a symbolic
     * link counts wherever it leads, also to a missing target. A submodule at its recorded commit is clean whatever its
     * other branches hold, so the removal would delete commits that exist nowhere else. The detail is {@code the
     * working tree holds the repository of a submodule}.
     * <p>
     * The caller guarantees exclusive use of the working tree from the call until it returns: the check that the
     * working tree is clean and its deletion cannot be made one atomic step, so a change written in between is deleted
     * with it.
     * <p>
     * A path is resolved segment by segment as a real path, and only a missing segment, or one below a file, is taken
     * as missing; a segment that cannot be resolved for another reason, a directory without access or a symbolic-link
     * loop, ends the removal {@link GitOutcome#FAILED} with the exception class, nothing removed. The same holds for
     * the {@code .git} file of every registered working tree: one that cannot be inspected is not taken as gone, and
     * the removal of any working tree of that repository ends {@link GitOutcome#FAILED}, nothing removed.
     *
     * @param root     the main working-tree root
     * @param worktree the root of the linked working tree to remove
     * @return {@link GitOutcome#OK} with the removed root, {@link GitOutcome#WORKTREE_NOT_FOUND}, also for another
     *         repository at the registered path, {@link GitOutcome#WORKTREE_DIRTY}, {@link GitOutcome#WORKTREE_LOCKED},
     *         {@link GitOutcome#PATH_REFUSED} for the main working tree and for a working tree that holds the
     *         repository of a submodule, {@link GitOutcome#REFUSED_BY_POLICY}, also
     *         for a linked working tree of a {@code reftable} repository,
     *         {@link GitOutcome#NOT_A_REPOSITORY} or {@link GitOutcome#FAILED}, also for a linked working tree of a
     *         bare repository, for a path segment or a registered working tree that cannot be inspected (access
     *         denied, symbolic-link loop) and for an
     *         invalid configuration value the status check reads, such as {@code core.autocrlf}, with the failure
     *         class only
     */
    GitResult<Path> worktreeRemove(Path root, Path worktree);

    /**
     * Stages the changes of a working tree (additions, modifications, deletions) and commits them without signing:
     * every change when the input lists no path, else the changes of the listed paths and no other (GDR-CORE-20).
     * The root of a linked working tree inside it is not staged; a registration of a linked working tree whose
     * directory is gone keeps nothing out of the commit.
     * <p>
     * <strong>A directory with a {@code .git} entry.</strong> A directory that holds a {@code .git} entry and is no
     * registered linked working tree is committed as a submodule at the commit its repository has checked out, and
     * its files are not walked into. When no commit can be read behind the entry, a commit of every change ends
     * {@link GitOutcome#PATH_REFUSED} with the detail {@code a directory with a .git entry holds no commit}, the index
     * as it was: an empty {@code .git} file, a {@code .git} file whose administration directory is gone, a nested
     * repository without a commit. No commit holds a submodule entry with the null id, and no file is left out
     * silently. At the path of a registered linked working tree the rule of the registration holds, whatever the
     * {@code .git} entry there names: the directory is kept out of the commit and refuses nothing. A directory whose
     * files the index already holds is walked into, so their changes are committed.
     * <p>
     * In a sparse checkout every file the
     * working tree deliberately does not hold stays in the commit, and a sparse checkout without a change has nothing
     * to commit; while the working tree holds a file to stage where an entry outside the sparse checkout needs a
     * directory, or a file to stage below the path at which such an entry is a file, a commit of every change ends {@link GitOutcome#PATH_REFUSED} with the detail
     * {@code sparse checkout: a path of the working tree collides with an entry outside it}, the index as it was. A
     * present {@code pre-commit},
     * {@code commit-msg} or {@code post-commit} hook ends the operation before anything is staged or committed.
     * <p>
     * <strong>Listed paths.</strong> A listed path names one file by its repository-relative path. Each of the
     * following ends the operation before anything is staged, with a detail that names the place of the path in the
     * list ({@code paths[2]: a directory}) and never its text:
     * <ul>
     * <li>{@link GitOutcome#PATH_REFUSED}, {@code not a repository-relative path}: the path is outside the rule of
     * {@link de.cuioss.git.document.core.RepositoryReader#isRepositoryPath(String)}, holds a backslash, or is no legal
     * path of the file system or one that leaves the working tree;</li>
     * <li>{@link GitOutcome#PATH_REFUSED}, {@code a directory}: the working tree holds a directory there. A symbolic
     * link is not followed, so a link to a directory is a file;</li>
     * <li>{@link GitOutcome#PATH_REFUSED}, {@code a parent directory leaves the working tree}: a symbolic link among
     * the parent directories carries the path outside the working tree, or cannot be resolved;</li>
     * <li>{@link GitOutcome#PATH_REFUSED}, {@code below a directory with a .git entry}: a parent directory of the
     * path, below the root, holds a {@code .git} entry, as the root of a linked working tree and a nested repository
     * do. The file belongs to that working tree and is committed from its root, also when the index of this one holds
     * the path;</li>
     * <li>{@link GitOutcome#PATH_REFUSED}, {@code a directory of the index or of HEAD}: the index holds entries below
     * the path or {@code HEAD} holds a directory there, while the working tree holds no directory there. The one
     * shape that is not refused is a symbolic link that replaced the directory: it is staged as the link, and the
     * entries of the directory leave the index;</li>
     * <li>{@link GitOutcome#PATH_REFUSED}, {@code a parent is a file of the index or of HEAD}: the index or
     * {@code HEAD} holds a file, a symbolic link or a gitlink at a parent directory of the path;</li>
     * <li>{@link GitOutcome#PATH_REFUSED}, {@code a parent directory of the index or of HEAD is no directory}: the
     * working tree holds a file or a symbolic link at a parent directory of the path, while the index holds entries
     * below that parent or {@code HEAD} holds a directory there. Staging the path would stage the file or the link
     * and drop every entry below it, which are not listed;</li>
     * <li>{@link GitOutcome#PATH_REFUSED}, {@code excluded by an ignore rule and not in the index}: the working tree
     * holds a file there that an ignore rule excludes, by its own path or by a directory above it, and the index holds
     * no entry for it. Such a file is neither left out silently nor staged; to commit it, stage it before the
     * call. A path the index holds is committed whatever the ignore rules say;</li>
     * <li>{@link GitOutcome#PATH_REFUSED}, {@code outside the sparse checkout}: the index marks the path as one a
     * sparse checkout leaves out of the working tree, with its file present or not. Staging it would commit the
     * deliberately absent file as a deletion;</li>
     * <li>{@link GitOutcome#CONFLICT}, {@code unresolved conflict}: the index holds an unresolved conflict entry at
     * or below the path;</li>
     * <li>{@link GitOutcome#CONFLICT}, {@code paths: a merge, cherry-pick or revert is in progress}: the repository
     * holds merge heads or the head of a cherry-pick or revert, also within a rebase. A commit concludes such an
     * operation and so belongs to every change, not to listed paths.</li>
     * </ul>
     * A change between a file and a directory at one path is therefore committed with every change, not by a listed
     * path, except the link that replaced a directory. A listed path that names nothing, in the working tree, the
     * index and {@code HEAD}, adds no change. An entry of the index outside the listed paths, such as one another
     * process staged, is not carried into the commit and stays staged as it is, also when the working tree changes
     * during the call.
     * <p>
     * <strong>Nothing to commit.</strong> When the staged state equals {@code HEAD}, for the listed paths or, without
     * them, for the whole index, the index is written back as it was before the call, so a change that was staged
     * and that the working tree no longer holds stays staged, and the result is {@link GitOutcome#NOTHING_TO_COMMIT}.
     * The one commit of every change that is made although its tree equals the one of {@code HEAD} concludes a merge:
     * while the repository holds merge heads and no conflict is left after the staging, also within a rebase, the
     * commit is created with the merge heads as further parents and the merge is over. That is the merge whose
     * conflicts were resolved to the content of {@code HEAD}. A cherry-pick or a revert resolved that way has nothing
     * to commit and keeps its head and its conflict entries.
     * The index is read before the staging and written back as a whole, without a lock held in between: an entry
     * another process stages during the call is lost with it. The caller keeps other writers of the index away for
     * the duration of the call.
     * <p>
     * <strong>A failed staging.</strong> A commit of every change whose staging fails ends
     * {@link GitOutcome#FAILED}, or {@link GitOutcome#REFUSED_BY_POLICY} for a refused capability, with the index
     * written back as it was before the call, so a failed call leaves no
     * staged deletion of a file outside a sparse checkout. That write takes the lock of the index: when it fails too,
     * as while another process holds the lock, the index holds what the staging wrote, and the result does not tell
     * the two apart. An exception that propagates from the staging instead of ending in a result leaves the index as
     * the staging wrote it.
     * <p>
     * A
     * commit in a linked working tree writes its {@code HEAD} reflog entry to that working tree's own log, as git
     * does. A reflog entry that cannot be written for an expected reason does not fail a created commit: for an
     * {@link java.io.IOException} of a log file or of reading {@code HEAD}, and for an invalid
     * {@code core.logAllRefUpdates} value, the result is {@link GitOutcome#OK} with the commit, and the omission is
     * logged with the commit id. Any other exception of writing a reflog entry propagates after the commit and its
     * branch were stored, so the commit exists without a returned result. An invalid configuration
     * value the staging reads, such as {@code core.autocrlf}, ends {@link GitOutcome#FAILED} with the failure class
     * only, before anything is committed, and so does, with listed paths, a head file of a merge, cherry-pick or
     * revert that holds no object id.
     *
     * @param input the input
     * @return {@link GitOutcome#OK} with the commit, {@link GitOutcome#NOTHING_TO_COMMIT},
     *         {@link GitOutcome#PATH_REFUSED} or {@link GitOutcome#CONFLICT} for a listed path as above,
     *         {@link GitOutcome#PATH_REFUSED} also for a sparse checkout whose entries cannot be kept and for a
     *         directory whose {@code .git} entry gives no commit,
     *         {@link GitOutcome#REFUSED_BY_POLICY} for a present hook and for a linked working tree of a
     *         {@code reftable} repository, {@link GitOutcome#NOT_A_REPOSITORY} or {@link GitOutcome#FAILED}, also for
     *         an invalid configuration value and, for a commit of every change, while a registered linked working
     *         tree of the repository cannot be inspected
     * @throws RuntimeException an unchecked exception of writing a reflog entry other than the expected ones, after the
     *                          commit and its branch were stored
     */
    GitResult<GitCommitInfo> commit(GitCommitInput input);

    /**
     * Reports which paths of a working tree differ from its index or its {@code HEAD}, without the ignored paths:
     * {@link #worktreeStatus(Path, boolean)} with {@code ignored} off, so the set {@link WorktreeStatus#ignored()} is
     * empty.
     *
     * @param root the working-tree root, of the main or of a linked working tree
     * @return as {@link #worktreeStatus(Path, boolean)}
     */
    default GitResult<WorktreeStatus> worktreeStatus(Path root) {
        return worktreeStatus(root, false);
    }

    /**
     * Reports which paths of a working tree differ from its index or its {@code HEAD}, as five sets of
     * repository-relative paths with {@code /} separators (GDR-CORE-14): changed, untracked, deleted, conflicting and,
     * only on request, ignored.
     * <p>
     * A path may be in more than one set, within these rules:
     * <ul>
     * <li>a conflicting path is in none of the other four sets, so {@code conflicting} is disjoint from
     * {@code changed}, and a caller that treats a conflict apart from a change reads it from its own set;</li>
     * <li>an ignored path is in none of the other four sets: a path that {@code HEAD} holds, the index no longer holds
     * and the disk still holds is deleted and untracked, whatever an ignore rule says of it;</li>
     * <li>{@code changed}, {@code untracked} and {@code deleted} may share a path: a file removed from the index but
     * still on disk is both deleted and untracked, and a file added to the index and then removed from disk is both
     * changed and deleted.</li>
     * </ul>
     * The union of the five sets is every path the status reports, so a digest over the working tree's state is one
     * over that union.
     *
     * @param root    the working-tree root, of the main or of a linked working tree
     * @param ignored whether the ignored paths are reported; when off, {@link WorktreeStatus#ignored()} is empty
     *                whatever the working tree holds
     * @return {@link GitOutcome#OK} with the status, {@link GitOutcome#REFUSED_BY_POLICY} for a capability the
     *         policy refuses and for a linked working tree of a {@code reftable} repository,
     *         {@link GitOutcome#NOT_A_REPOSITORY} or {@link GitOutcome#FAILED}, also for an invalid configuration
     *         value the status reads, such as {@code core.autocrlf}, with the failure class only
     */
    GitResult<WorktreeStatus> worktreeStatus(Path root, boolean ignored);

    /**
     * Releases the reservation of a branch and removes what the addition that held it left (GDR-CORE-15). An addition
     * reserves its branch, a new one like an existing one,
     * with a reservation file in the common git directory, {@code worktree-branch-<SHA-1 of the full branch name>.lock},
     * and deletes it once the new working tree is registered or the addition ended. A process that ends between the two
     * leaves the reservation behind, as does a complete addition whose release of it failed, and every later addition
     * of that branch ends
     * {@link GitOutcome#BRANCH_CHECKED_OUT} although no working tree has it checked out; this operation is the way out.
     * <p>
     * <strong>What is removed.</strong> The reservation records the main working tree its addition was made at, the
     * target it claimed and whether it created that directory. With it the operation removes what the rollback of
     * that addition would have removed:
     * <ul>
     * <li>the administration directory of that branch the addition registered for that target and left locked while
     * it checked out, and with it the working tree at the target whose {@code .git} file names that directory:
     * every file there, also one written since, and the target directory when the addition created it. A working
     * tree at that target that is registered for another branch or at a commit, and one added there since, whose
     * {@code .git} file names another administration directory, are kept;</li>
     * <li>the partial file {@code .git.partial} in the target, which an addition writes the {@code .git} file to
     * before it moves it into place, while the {@code .git} file is still the empty claim and the partial file
     * holds the line that names such an administration directory or a start of that line. A file of that name
     * with another content, and one beside a {@code .git} file that is no claim, is kept. Until the release the
     * name with that content is reserved for the addition: a matching file, an empty one among them, is removed
     * whoever wrote it;</li>
     * <li>the claim: the empty {@code .git} file in the target, and the target directory when the addition created
     * it and it is then empty. Whatever else the directory holds is kept, and so is a {@code .git} entry that is no
     * empty file.</li>
     * </ul>
     * Afterwards the same addition can be made again. Nothing but the reservation is deleted when it records no
     * claim, as one of an addition that had not come that far, a root that is not the main working tree of this
     * repository, or a target that is no longer its own canonical path inside that root and outside the git
     * directory. The branch a new-branch addition created is kept:
     * the next addition names it as an existing branch. An administration directory the addition had only begun to
     * write, without the file that names its working tree, is kept as well; no listing shows it and no addition is
     * refused for it.
     * <p>
     * A working tree the addition left that holds the repository of a submodule is not removed, by the rule by
     * which {@link #worktreeRemove(Path, Path)} removes none: while its administration directory holds
     * {@code modules}, where git keeps the repositories of the submodules of a linked working tree, or its index
     * holds a submodule whose directory holds a {@code .git} entry, the release ends
     * {@link GitOutcome#PATH_REFUSED} with the detail {@code the working tree holds the repository of a submodule},
     * with nothing removed and the reservation kept. A working tree whose checkout ended before it wrote the index
     * names no submodule; the release refuses it the same way while a directory below its root holds a
     * {@code .git} entry. An entry that is a symbolic link counts wherever it leads, also to a missing target. An
     * index that cannot be read, and a directory of a working tree without an index that
     * cannot be listed, end the release {@link GitOutcome#FAILED}, with nothing removed.
     * <p>
     * The reservation is deleted last, so a release that fails, {@link GitOutcome#FAILED} with the exception class,
     * has kept it and is repeated once its cause is gone. A release of a reservation that records such a claim
     * fails, with nothing removed, while an administration directory of the repository cannot be inspected or read,
     * and while the entries of the one it is about to remove cannot be listed or the process may not write to it or
     * to the directory that holds it, and while the partial file of the target cannot be inspected, read or
     * deleted. A failure after that has removed a part, and the repeated release removes the
     * rest. A reservation that records no such claim is deleted without a look at the administration directories.
     * <p>
     * The caller guarantees that no addition of that branch, and none to the path the left addition named, runs in
     * any process from the call until it returns: a reservation held by a running addition cannot be told apart from a
     * left one, so releasing it would let a second addition of the branch proceed and would remove what the running
     * one has written, and the empty claim of another addition to that path cannot be told from the left one. The
     * deletion of the
     * reservation itself is one atomic {@link java.nio.file.Files#delete}, so of two concurrent releases exactly one
     * reports it. A release that finds an entry it was about to inspect or remove gone, as after another release
     * removed it, reads once more what is left: it then ends {@link GitOutcome#NOT_FOUND} when the reservation is
     * gone too, and else removes the rest. An entry that is gone on that second reading as well ends it
     * {@link GitOutcome#FAILED}, and it is repeated. The operation starts no process.
     * <p>
     * The branch is checked only for a valid reference name {@code refs/heads/<branch>} (JGit 8.0.0
     * {@code Repository.isValidRefName}), not for the branch-name rules an addition applies on top, so a reservation
     * left for {@code HEAD}, {@code @}, a name with a leading {@code -} or one starting {@code refs/} can be released.
     *
     * @param root   any working-tree root of the repository
     * @param branch the short branch name, as given to {@link #worktreeAdd(WorktreeAddInput)}
     * @return {@link GitOutcome#OK} with the full branch name ({@code refs/heads/<branch>}) whose reservation was
     *         deleted, with what its addition left, {@link GitOutcome#NOT_FOUND} if the branch has no reservation,
     *         {@link GitOutcome#PATH_REFUSED} if the working tree its addition left holds the repository of a
     *         submodule, or has no index and holds a directory with a {@code .git} entry,
     *         {@link GitOutcome#REFUSED_BY_POLICY} for a branch whose {@code refs/heads/<branch>} is no valid
     *         reference name and for the root of a linked working tree of a {@code reftable} repository,
     *         {@link GitOutcome#NOT_A_REPOSITORY}, also for a bare repository, or {@link GitOutcome#FAILED}
     * @throws NullPointerException if {@code root} or {@code branch} is {@code null}
     * @since 0.1
     */
    GitResult<String> releaseBranchReservation(Path root, String branch);

    /**
     * The status of a working tree: the paths that differ from its index or its {@code HEAD}, by kind, and the
     * ignored paths when they were asked for. Each set is an unmodifiable copy sorted by path. The record holds any
     * five sets; those {@link #worktreeStatus(Path, boolean)} returns follow its rules: {@code conflicting} and
     * {@code ignored} share no path with any other set, while {@code changed}, {@code untracked} and {@code deleted}
     * may share one.
     *
     * @param changed     the paths with content that differs and no conflict: added to the index, changed in the
     *                    index or modified on disk
     * @param untracked   the paths on disk that are neither in the index nor ignored
     * @param deleted     the paths removed from the index or missing on disk
     * @param conflicting the paths the index holds an unresolved conflict for
     * @param ignored     the paths on disk an ignore rule excludes and the index does not hold, a directory once, as
     *                    its path ending in {@code /}, without what is below it; empty unless asked for
     * @since 0.1
     */
    record WorktreeStatus(Set<String> changed, Set<String> untracked, Set<String> deleted, Set<String> conflicting,
    Set<String> ignored) {

        /**
         * Requires each set and stores an unmodifiable copy sorted by path.
         *
         * @param changed     the changed paths
         * @param untracked   the untracked paths
         * @param deleted     the deleted paths
         * @param conflicting the conflicting paths
         * @param ignored     the ignored paths
         * @throws NullPointerException if a set or one of its paths is {@code null}
         */
        public WorktreeStatus {
            changed = sortedCopy(changed, "changed");
            untracked = sortedCopy(untracked, "untracked");
            deleted = sortedCopy(deleted, "deleted");
            conflicting = sortedCopy(conflicting, "conflicting");
            ignored = sortedCopy(ignored, "ignored");
        }

        /**
         * Every path of the status: the union of the five sets, each path once.
         *
         * @return an unmodifiable copy sorted by path
         */
        public Set<String> all() {
            var all = new TreeSet<>(changed);
            all.addAll(untracked);
            all.addAll(deleted);
            all.addAll(conflicting);
            all.addAll(ignored);
            return Collections.unmodifiableSortedSet(all);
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
     * @param prunable whether the linked working tree is gone: its {@code .git} file is missing or lies below a file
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
     * Input of {@link #commit(GitCommitInput)}. The builder starts with no listed path and takes them one at a time
     * ({@code path}) or as a collection ({@code paths}).
     *
     * @param root      the working-tree root
     * @param message   the full commit message, held in memory and never written to a file
     * @param author    the author
     * @param committer the committer
     * @param paths     the listed paths, repository-relative with {@code /} separators, each naming one file: the
     *                  commit carries the changes of these paths and no other; empty for every change of the working
     *                  tree. An unmodifiable copy; a path named twice counts once
     * @since 0.1
     */
    @Builder
    record GitCommitInput(Path root, String message, Identity author, Identity committer,
    @Singular List<String> paths) {

        /**
         * Requires every value and copies the listed paths.
         *
         * @param root      the working-tree root
         * @param message   the message
         * @param author    the author
         * @param committer the committer
         * @param paths     the listed paths
         * @throws NullPointerException if a value or a listed path is {@code null}
         */
        public GitCommitInput {
            Objects.requireNonNull(root, "root");
            Objects.requireNonNull(message, "message");
            Objects.requireNonNull(author, "author");
            Objects.requireNonNull(committer, "committer");
            paths = List.copyOf(Objects.requireNonNull(paths, "paths"));
        }

        /**
         * The input of a commit of every change of the working tree: no listed path.
         *
         * @param root      the working-tree root
         * @param message   the message
         * @param author    the author
         * @param committer the committer
         * @throws NullPointerException if a value is {@code null}
         */
        public GitCommitInput(Path root, String message, Identity author, Identity committer) {
            this(root, message, author, committer, List.of());
        }
    }
}
