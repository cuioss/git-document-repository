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

import java.io.IOException;
import java.time.DateTimeException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;


import de.cuioss.git.document.core.RepositoryOperations.GitCommitInfo;
import org.eclipse.jgit.errors.CorruptObjectException;
import org.eclipse.jgit.errors.InvalidObjectIdException;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectReader;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.treewalk.TreeWalk;
import org.eclipse.jgit.treewalk.filter.AndTreeFilter;
import org.eclipse.jgit.treewalk.filter.PathFilter;
import org.eclipse.jgit.treewalk.filter.TreeFilter;

/**
 * Reads a repository without a working tree: the files of a commit, the history of a path and the paths changed
 * between two commits (GDR-CORE-9; checked against JGit 7.8.1).
 * <p>
 * The reader takes a JGit {@link Repository}, so it reads an in-memory repository as well as one on disk, and changes
 * nothing: it writes no object and no reference.
 * <p>
 * A revision of {@link #snapshot(Repository, String)} and {@link #history(Repository, String, String, int)} is a
 * reference, by its short or full name, or a full commit id, resolved exactly as
 * {@link RepositoryOperations#log(java.nio.file.Path, String, int)} resolves it, through the one resolution the two
 * share ({@code JGitRepositoryOperations.resolveRevision}): an ambiguous revision is {@link GitOutcome#AMBIGUOUS}, an
 * abbreviated commit id or a revision expression {@link GitOutcome#NOT_FOUND}, a full commit id that reaches another
 * commit {@link GitOutcome#IDENTITY_MISMATCH}, and an annotated tag is peeled to its commit. The commits of
 * {@link #changes(Repository, String, String)} are full commit ids, parsed as they are with JGit 7.8.1
 * {@code RevWalk.parseAny} and required to be commits.
 * <p>
 * A detail names the input field and the reason, never a path or content (GDR-NFR-3); a failure detail names the
 * exception class only.
 *
 * @since 0.1
 */
public final class RepositoryReader {

    /** The input field of the repository. */
    private static final String REPOSITORY = "repository";

    /** The input field of the revision of a snapshot or a history. */
    private static final String REVISION = "revision";

    /** The input field of the path of a history. */
    private static final String PATH = "path";

    /** The input field of the older commit of a comparison. */
    private static final String FROM = "from";

    /** The input field of the newer commit of a comparison. */
    private static final String TO = "to";

    /** Creates the reader. It holds no state, so one instance may serve every repository and thread. */
    public RepositoryReader() {
        // stateless
    }

    /**
     * The kind of file a snapshot holds: git's regular and executable file modes.
     *
     * @since 0.1
     */
    public enum FileKind {

        /** A regular file, mode {@code 100644}. */
        REGULAR,

        /** An executable file, mode {@code 100755}. */
        EXECUTABLE
    }

    /**
     * A file of a snapshot.
     *
     * @param path   the repository-relative path, with {@code /} between its segments
     * @param kind   the kind of the file
     * @param blobId the full id of the file's content
     * @since 0.1
     */
    public record SnapshotFile(String path, FileKind kind, String blobId) {

        /**
         * Checks the components.
         *
         * @param path   the path
         * @param kind   the kind
         * @param blobId the blob id
         * @throws NullPointerException if a component is {@code null}
         */
        public SnapshotFile {
            Objects.requireNonNull(path, PATH);
            Objects.requireNonNull(kind, "kind");
            Objects.requireNonNull(blobId, "blobId");
        }
    }

    /**
     * The files of a commit.
     *
     * @param commitId the full id of the commit
     * @param treeId   the full id of the commit's tree
     * @param files    every regular and executable file of the tree, recursively, in the tree's order; a symbolic
     *                 link or a submodule entry is not a file of the snapshot
     * @since 0.1
     */
    public record Snapshot(String commitId, String treeId, List<SnapshotFile> files) {

        /**
         * Checks the components and copies the files.
         *
         * @param commitId the commit id
         * @param treeId   the tree id
         * @param files    the files
         * @throws NullPointerException if a component or a file is {@code null}
         */
        public Snapshot {
            Objects.requireNonNull(commitId, "commitId");
            Objects.requireNonNull(treeId, "treeId");
            files = List.copyOf(files);
        }
    }

    /**
     * How a path changed between two commits.
     *
     * @since 0.1
     */
    public enum ChangeType {

        /** The path exists in the newer commit only. */
        ADDED,

        /** The path exists in both commits with another content or file mode. */
        MODIFIED,

        /** The path exists in the older commit only. */
        DELETED
    }

    /**
     * A path changed between two commits.
     *
     * @param path the repository-relative path
     * @param type how it changed
     * @since 0.1
     */
    public record PathChange(String path, ChangeType type) {

        /**
         * Checks the components.
         *
         * @param path the path
         * @param type the change
         * @throws NullPointerException if a component is {@code null}
         */
        public PathChange {
            Objects.requireNonNull(path, PATH);
            Objects.requireNonNull(type, "type");
        }
    }

    /**
     * Reads the files of a commit.
     * <p>
     * The outcomes:
     * <ul>
     * <li>{@link GitOutcome#OK}: the value is the commit, its tree and every regular and executable file of the tree,
     * recursively;</li>
     * <li>{@link GitOutcome#AMBIGUOUS}, {@link GitOutcome#NOT_FOUND}, {@link GitOutcome#IDENTITY_MISMATCH}: the
     * revision is no supported identity, names nothing, or is a full commit id that reaches another commit; the detail
     * names the field {@code revision};</li>
     * <li>{@link GitOutcome#FAILED}: an I/O failure; the detail names the exception class.</li>
     * </ul>
     *
     * @param repository the repository
     * @param revision   a reference, by its short or full name, or a full commit id
     * @return the snapshot, or the outcome that prevented it
     * @throws NullPointerException if an argument is {@code null}
     */
    public GitResult<Snapshot> snapshot(Repository repository, String revision) {
        Objects.requireNonNull(repository, REPOSITORY);
        Objects.requireNonNull(revision, REVISION);
        try (RevWalk walk = new RevWalk(repository)) {
            GitResult<ObjectId> resolved = JGitRepositoryOperations.resolveRevision(repository, revision, REVISION);
            if (!resolved.isOk()) {
                return JGitRepositoryOperations.withoutValue(resolved);
            }
            RevCommit commit = walk.parseCommit(Objects.requireNonNull(resolved.value()));
            List<SnapshotFile> files = new ArrayList<>();
            try (TreeWalk tree = new TreeWalk(repository)) {
                tree.addTree(commit.getTree());
                tree.setRecursive(true);
                while (tree.next()) {
                    fileKind(tree.getFileMode(0)).ifPresent(kind -> files.add(
                            new SnapshotFile(tree.getPathString(), kind, tree.getObjectId(0).name())));
                }
            }
            return GitResult.ok(new Snapshot(commit.name(), commit.getTree().name(), files));
        } catch (IOException e) {
            return JGitRepositoryOperations.failure(e);
        }
    }

    /**
     * Reads the commits that changed a path, newest first.
     * <p>
     * The walk starts at the revision's commit and visits its whole ancestry, with no tree filter on the
     * {@code RevWalk}, and keeps a commit whose tree differs at the path from the tree of at least one of its parents,
     * compared per parent by a {@code TreeWalk} with {@code PathFilter} and {@code TreeFilter.ANY_DIFF} (JGit 7.8.1); a
     * root commit that holds the path counts as a change, and a merge that equals every parent at the path does not. A
     * merge that equals one parent at the path and differs from another is kept: a {@code RevWalk} tree filter would
     * drop it, because JGit 7.8.1 {@code TreeRevFilter} follows only the parent the merge equals. The path names a
     * file or a directory; a directory changes when a path below it changes. No rename is followed. The parents of a
     * returned commit are its real parents: without a tree filter, the walk rewrites no parent. The walk stops once
     * {@code maxCount} commits are found ({@code RevWalk.next()}, which reads no commit ahead).
     * <p>
     * The outcomes:
     * <ul>
     * <li>{@link GitOutcome#OK}: the value is the commits that changed the path, at most {@code maxCount}, newest
     * first; empty when no commit changed it;</li>
     * <li>{@link GitOutcome#AMBIGUOUS}, {@link GitOutcome#NOT_FOUND}, {@link GitOutcome#IDENTITY_MISMATCH}: as for
     * {@link #snapshot(Repository, String)}, naming the field {@code revision};</li>
     * <li>{@link GitOutcome#NOT_FOUND} with detail {@code path: not a valid path}: the path is blank, starts or ends
     * with {@code /} or holds an empty segment;</li>
     * <li>{@link GitOutcome#FAILED}: an I/O failure, a commit or tree the walk reads that JGit cannot parse, or a commit
     * that changed the path whose author or committer line cannot be read; the detail names the exception class.</li>
     * </ul>
     * <p>
     * JGit 7.8.1 (checked against the sources of {@code org.eclipse.jgit} 7.8.1.202611041320-r) parses a malformed
     * commit or tree unchecked: a tree or parent line that is no object id raises {@link InvalidObjectIdException}, a
     * commit that ends within its header lines or a tree that ends inside an entry
     * {@link ArrayIndexOutOfBoundsException}, and a tree or parent line naming an object the walk already holds as
     * another type {@link ClassCastException}. The identities of a commit the history returns are read from its author
     * and committer lines: {@code RevCommit.getAuthorIdent} and {@code getCommitterIdent} return {@code null} for a
     * missing or malformed line, and seconds beyond {@code Instant.MAX} raise {@link DateTimeException} from
     * {@code Instant.ofEpochSecond} in {@code RawParseUtils.parsePersonIdent}. Once the revision is resolved, every
     * commit and tree the walk reads, the resolved commit itself included, is read under a catch of the three parse
     * failures and {@link DateTimeException}, and a commit the history returns is checked for both identities before
     * it is described; each case is returned as {@link GitOutcome#FAILED} with the detail
     * {@code CorruptObjectException}, the simple name of {@link CorruptObjectException}. The resolution of the
     * revision, which {@link #snapshot(Repository, String)} and {@code log} share, catches none of them, and every
     * other unchecked exception propagates.
     *
     * @param repository the repository
     * @param revision   a reference, by its short or full name, or a full commit id
     * @param path       the repository-relative path of a file or a directory
     * @param maxCount   the most commits returned; a value below 1 counts as 1, as for {@code log}
     * @return the commits that changed the path, or the outcome that prevented the walk
     * @throws NullPointerException if an argument is {@code null}
     */
    public GitResult<List<GitCommitInfo>> history(Repository repository, String revision, String path, int maxCount) {
        Objects.requireNonNull(repository, REPOSITORY);
        Objects.requireNonNull(revision, REVISION);
        Objects.requireNonNull(path, PATH);
        if (!isValidPath(path)) {
            return GitResult.of(GitOutcome.NOT_FOUND, PATH + ": not a valid path");
        }
        try (RevWalk walk = new RevWalk(repository)) {
            GitResult<ObjectId> start = JGitRepositoryOperations.resolveRevision(repository, revision, REVISION);
            if (!start.isOk()) {
                return JGitRepositoryOperations.withoutValue(start);
            }
            return walkedHistory(walk, Objects.requireNonNull(start.value()), PathFilter.create(path),
                    Math.max(1, maxCount));
        } catch (IOException e) {
            return JGitRepositoryOperations.failure(e);
        }
    }

    /**
     * The history of {@link #history}, with the four unchecked failures of JGit on a malformed commit converted to the
     * outcome {@code FAILED} that names {@link CorruptObjectException}.
     *
     * @throws IOException for a missing object or an I/O failure
     */
    private static GitResult<List<GitCommitInfo>> walkedHistory(RevWalk walk, ObjectId startId, PathFilter filter,
            int limit) throws IOException {
        try {
            return GitResult.ok(walkHistory(walk, startId, filter, limit));
        } catch (InvalidObjectIdException | ArrayIndexOutOfBoundsException | ClassCastException
                | DateTimeException e) {
            return GitResult.of(GitOutcome.FAILED, CorruptObjectException.class.getSimpleName());
        }
    }

    /**
     * Walks the ancestry of the start commit and collects, newest first, at most {@code limit} commits that changed the
     * path.
     *
     * @throws CorruptObjectException for a commit that changed the path without a readable author or committer line
     * @throws IOException            for a missing object or an I/O failure
     */
    private static List<GitCommitInfo> walkHistory(RevWalk walk, ObjectId startId, PathFilter filter, int limit)
            throws IOException {
        // no tree filter on the walk: JGit 7.8.1 TreeRevFilter drops a merge that equals one parent at the path,
        // so the walk visits the whole ancestry and changesPath decides per commit
        walk.markStart(walk.parseCommit(startId));
        List<GitCommitInfo> commits = new ArrayList<>();
        // RevWalk.next() rather than the iterator, which fetches one commit ahead and wraps an IOException in the
        // unchecked RevWalkException
        while (commits.size() < limit) {
            RevCommit commit = walk.next();
            if (commit == null) {
                break;
            }
            if (changesPath(walk, commit, filter)) {
                // JGit 7.8.1 RevCommit.getAuthorIdent and getCommitterIdent return null for a missing or malformed
                // line, which toInfo would dereference
                if (commit.getAuthorIdent() == null || commit.getCommitterIdent() == null) {
                    throw new CorruptObjectException(commit, "author or committer");
                }
                commits.add(JGitRepositoryOperations.toInfo(commit));
            }
        }
        return List.copyOf(commits);
    }

    /**
     * Whether a commit changed the path: a root commit when the path exists in its tree, any other commit when its
     * tree differs at the path from the tree of at least one parent.
     */
    private static boolean changesPath(RevWalk walk, RevCommit commit, PathFilter path) throws IOException {
        ObjectReader objects = walk.getObjectReader();
        if (commit.getParentCount() == 0) {
            return matches(objects, path, commit.getTree());
        }
        TreeFilter differs = AndTreeFilter.create(path, TreeFilter.ANY_DIFF);
        for (RevCommit parent : commit.getParents()) {
            walk.parseHeaders(parent);
            if (matches(objects, differs, parent.getTree(), commit.getTree())) {
                return true;
            }
        }
        return false;
    }

    /** Whether a recursive walk of the trees under the filter yields an entry. */
    private static boolean matches(ObjectReader objects, TreeFilter filter, ObjectId... trees) throws IOException {
        try (TreeWalk tree = new TreeWalk(objects)) {
            tree.reset(trees);
            tree.setRecursive(true);
            tree.setFilter(filter);
            return tree.next();
        }
    }

    /**
     * Reads the paths changed between two commits.
     * <p>
     * The trees of both commits are compared recursively ({@code TreeWalk} with {@code TreeFilter.ANY_DIFF}, JGit
     * 7.8.1), path by path and without rename detection: a path in the newer commit only is {@link ChangeType#ADDED},
     * in the older one only {@link ChangeType#DELETED}, and in both with another content or file mode
     * {@link ChangeType#MODIFIED}. A file replaced by a directory of the same name is the file deleted and the files
     * below the directory added.
     * <p>
     * The outcomes:
     * <ul>
     * <li>{@link GitOutcome#OK}: the value is every changed path in the trees' order; empty when the trees are
     * equal;</li>
     * <li>{@link GitOutcome#NOT_FOUND}: a commit id is no full commit id or no commit of the repository (the id of an
     * annotated tag or a tree included); the detail names the field ({@code from} or {@code to});</li>
     * <li>{@link GitOutcome#FAILED}: an I/O failure; the detail names the exception class.</li>
     * </ul>
     *
     * @param repository the repository
     * @param from       the full id of the older commit
     * @param to         the full id of the newer commit
     * @return the changed paths, or the outcome that prevented the comparison
     * @throws NullPointerException if an argument is {@code null}
     */
    public GitResult<List<PathChange>> changes(Repository repository, String from, String to) {
        Objects.requireNonNull(repository, REPOSITORY);
        Objects.requireNonNull(from, FROM);
        Objects.requireNonNull(to, TO);
        if (!GitIdentity.isFullCommitId(from)) {
            return GitResult.of(GitOutcome.NOT_FOUND, FROM + ": not a full commit id");
        }
        if (!GitIdentity.isFullCommitId(to)) {
            return GitResult.of(GitOutcome.NOT_FOUND, TO + ": not a full commit id");
        }
        try (RevWalk walk = new RevWalk(repository)) {
            Optional<RevCommit> fromCommit = JGitRepositoryOperations.parseCommit(walk, from);
            if (fromCommit.isEmpty()) {
                return GitResult.of(GitOutcome.NOT_FOUND, FROM + ": not found");
            }
            Optional<RevCommit> toCommit = JGitRepositoryOperations.parseCommit(walk, to);
            if (toCommit.isEmpty()) {
                return GitResult.of(GitOutcome.NOT_FOUND, TO + ": not found");
            }
            List<PathChange> changes = new ArrayList<>();
            try (TreeWalk tree = new TreeWalk(repository)) {
                tree.addTree(fromCommit.get().getTree());
                tree.addTree(toCommit.get().getTree());
                tree.setRecursive(true);
                tree.setFilter(TreeFilter.ANY_DIFF);
                while (tree.next()) {
                    changes.add(new PathChange(tree.getPathString(), changeType(tree.getRawMode(0),
                            tree.getRawMode(1))));
                }
            }
            return GitResult.ok(List.copyOf(changes));
        } catch (IOException e) {
            return JGitRepositoryOperations.failure(e);
        }
    }

    private static ChangeType changeType(int fromMode, int toMode) {
        if (fromMode == FileMode.MISSING.getBits()) {
            return ChangeType.ADDED;
        }
        return toMode == FileMode.MISSING.getBits() ? ChangeType.DELETED : ChangeType.MODIFIED;
    }

    private static Optional<FileKind> fileKind(FileMode mode) {
        if (FileMode.REGULAR_FILE.equals(mode)) {
            return Optional.of(FileKind.REGULAR);
        }
        return FileMode.EXECUTABLE_FILE.equals(mode) ? Optional.of(FileKind.EXECUTABLE) : Optional.empty();
    }

    /** A repository-relative path: not blank, neither starting nor ending with {@code /}, without an empty segment. */
    private static boolean isValidPath(String path) {
        return !path.isBlank() && !path.startsWith("/") && !path.endsWith("/") && !path.contains("//");
    }
}
