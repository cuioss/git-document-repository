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
package de.cuioss.git.document.core;

/**
 * The closed list of Git outcomes (GDR-GEN-3).
 * <p>
 * Every operation of the foundation whose expected outcomes include a non-success reports one of these constants in
 * a {@link GitResult}; an expected non-success is never signalled by an exception. The list holds Git outcomes only
 * and carries no domain term; it includes the outcomes raised by the {@code worktrees} package. {@link #FAILED} is an
 * I/O failure outside the other outcomes.
 *
 * @since 0.1
 */
public enum GitOutcome {

    /** Success: the operation completed. Raised by every operation. */
    OK,

    /**
     * Conflict: a concurrent change could not be reconciled. Raised by compare-and-swap after the last attempt, by the
     * in-core merge, and by the commit of listed paths from a working tree whose index holds an unresolved conflict
     * entry at or below a listed path, or in which a merge, cherry-pick or revert is in progress.
     */
    CONFLICT,

    /**
     * Rejected: {@code push} was refused by the remote (non-fast-forward, a protected branch or another refusal of the
     * remote, but not a leased push that lost a race, which is {@link #LEASE_REFUSED}), or a reference update was refused locally: by JGit, or, for compare-and-swap, compare-and-delete and the
     * write of a note, because the reference does not exist and its name conflicts with an existing reference (detail
     * {@code refName: name conflict}) or because the reference points at no commit.
     */
    REJECTED,

    /**
     * Lease refused: {@code push} with a lease, the remote reference moved away from the expected value, seen in the
     * advertisement or, after it, by a remote that could not lock the reference for the update or found it no longer
     * at the old value the push sent (a lost race).
     */
    LEASE_REFUSED,

    /**
     * Unreachable: {@code fetch}, {@code push}, {@code cloneIfMissing} or {@code fetchCommit} could not reach the
     * remote, or could not use its answer. Such an answer is no repository at the URL, an incomplete one, or an object
     * the check of {@code fetchCommit} refuses. A retry helps only when the remote did not answer.
     */
    UNREACHABLE,

    /**
     * Credentials expired or invalid: {@code fetch}, {@code push}, {@code cloneIfMissing} or {@code fetchCommit} was
     * refused authentication by the remote.
     */
    CREDENTIALS_INVALID,

    /**
     * Refused by policy: the library does not do what the input asks for, whatever the state of the repository. The
     * detail names what was refused. The refusals are of these kinds, and each operation documents its own:
     * <ul>
     * <li>a remote or its URL, such as one outside the {@link RemotePolicy}, or one with user information. It is
     * refused before any contact with the refused host, which for a redirect is its target. A server that does not
     * speak the smart HTTP protocol is refused after its first answer;</li>
     * <li>a destination or a reference name, such as one that is not valid or lies outside the namespace the
     * operation writes to; refused before any file is touched;</li>
     * <li>a capability {@link RefusingFS} refuses: a present hook or a process start;</li>
     * <li>a directory, such as one of another account;</li>
     * <li>a size above a limit, such as a file or a note larger than 16 MiB; refused before the content is read;</li>
     * <li>a repository format the working-tree operations do not serve.</li>
     * </ul>
     * {@code open} checks no configured remote: it reports a valid repository as {@link #OK} whatever its remotes are.
     */
    REFUSED_BY_POLICY,

    /**
     * Not found: an unknown revision, reference, remote or path; the detail names which. Raised by {@code log},
     * {@code fetch}, {@code push}, {@code fetchCommit}, {@code readFile} (for the commit; a path the commit does not
     * hold as a regular file is {@link #PATH_NOT_FOUND}) and the reads of {@code RepositoryReader}.
     */
    NOT_FOUND,

    /**
     * Path not found: the commit exists and holds no regular file at the path; the path is absent or names a
     * directory, a symbolic link or a submodule. Raised by {@code readFile}.
     */
    PATH_NOT_FOUND,

    /**
     * No common ancestor: two commits whose histories share no commit have no merge base. Raised by
     * {@code RepositoryReader.mergeBase}.
     */
    NO_COMMON_ANCESTOR,

    /**
     * Binary file: an operation that reads a file line by line was given a file with binary content. Raised by
     * {@code RepositoryReader.blame}.
     */
    BINARY_FILE,

    /**
     * Range refused: a line range that does not lie within the file: a first line below 1, a last line below the
     * first, or a last line beyond the last line of the file. Raised by {@code RepositoryReader.blame}.
     */
    RANGE_REFUSED,

    /**
     * Unavailable: an operation that answers whole or not at all could not produce its answer and reports that
     * instead of a partial one (fail closed); the detail names the step that failed. No operation of {@code git-core}
     * raises it: it is in the closed list for an operation a consumer composes from these, such as a digest over the
     * status of a working tree, so that its caller switches on a constant of this list.
     */
    UNAVAILABLE,

    /** Unserved: {@code fetchCommit}, the remote does not serve the requested commit. */
    UNSERVED,

    /**
     * Ambiguous: a name resolves as two references, or as a reference and a full object id; the detail lists the
     * candidates. Raised by identity resolution, e.g. in {@code log}.
     */
    AMBIGUOUS,

    /**
     * Not a repository: the path is not a Git repository. Raised by {@code open}, {@code log}, {@code fetch},
     * {@code push}, {@code cloneIfMissing} and the cache repository operations, and by the working-tree operations for
     * a root that holds no {@code .git} entry.
     */
    NOT_A_REPOSITORY,

    /** Identity mismatch: the commit an operation reached differs from the pinned commit it was meant to reach. */
    IDENTITY_MISMATCH,

    /**
     * Failed: an I/O failure outside the outcomes above, an invalid value of a configuration key the operation reads,
     * or a stored tree JGit cannot take in, such as one holding a path it refuses or one too large to be read in one
     * piece. Raised by every operation.
     */
    FAILED,

    /**
     * Nothing to commit: a commit from a working tree whose staged state equals {@code HEAD}, for the listed paths
     * or, without them, for every change. The index is as it was before the call. Raised by the {@code worktrees}
     * package.
     */
    NOTHING_TO_COMMIT,

    /**
     * Already exists: the target path or the branch of a new working tree exists. Raised by the {@code worktrees}
     * package.
     */
    ALREADY_EXISTS,

    /**
     * Branch checked out: the branch is checked out in another working tree. Raised by the {@code worktrees} package.
     */
    BRANCH_CHECKED_OUT,

    /** Working tree not found: no linked working tree at that path. Raised by the {@code worktrees} package. */
    WORKTREE_NOT_FOUND,

    /**
     * Working tree dirty: the working tree has uncommitted or untracked changes. Raised by the {@code worktrees}
     * package.
     */
    WORKTREE_DIRTY,

    /** Working tree locked: the working tree is locked. Raised by the {@code worktrees} package. */
    WORKTREE_LOCKED,

    /**
     * Path refused: a derived path lies outside the permitted root or is the main working tree, or a listed path of a
     * commit from a working tree is no repository-relative path of one file inside it, or a commit of every change
     * cannot keep the entries outside a sparse checkout or meets a directory whose {@code .git} entry gives no commit,
     * or the linked working tree to remove, also the one a release of a branch reservation would remove, holds the
     * repository of a submodule. Raised by the {@code worktrees} package.
     */
    PATH_REFUSED
}
