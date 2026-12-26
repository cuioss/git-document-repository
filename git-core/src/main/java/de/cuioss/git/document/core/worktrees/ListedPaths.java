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

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitResult;
import de.cuioss.git.document.core.RepositoryReader;
import de.cuioss.git.document.core.RepositoryReader.PathEntry;
import org.eclipse.jgit.api.AddCommand;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.errors.GitAPIException;
import org.eclipse.jgit.dircache.DirCache;
import org.eclipse.jgit.dircache.DirCacheBuilder;
import org.eclipse.jgit.dircache.DirCacheEntry;
import org.eclipse.jgit.dircache.DirCacheIterator;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectReader;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevTree;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.treewalk.FileTreeIterator;
import org.eclipse.jgit.treewalk.NameConflictTreeWalk;
import org.eclipse.jgit.treewalk.TreeWalk.OperationType;
import org.eclipse.jgit.treewalk.WorkingTreeIterator;
import org.eclipse.jgit.treewalk.filter.PathFilterGroup;
import org.jspecify.annotations.Nullable;

/**
 * The listed paths of a commit from a working tree (GDR-CORE-20): the rules that refuse a listed path before anything
 * is staged, the staging of the listed paths, the comparison of what was staged with {@code HEAD}, and the index as
 * it was before the call.
 * <p>
 * The rules exist because of how JGit 8.0.0 reads a path, checked against its sources:
 * <ul>
 * <li>{@code AddCommand.addFilepattern} and {@code CommitCommand.setOnly} take a path as a prefix:
 * {@code PathFilterGroup} and {@code CommitCommand.lookupOnly} match the path and every path below it. A listed path
 * that is a directory, in the working tree, the index or {@code HEAD}, would therefore stand for every file below it,
 * so it is refused.</li>
 * <li>{@code AddCommand.call} does not walk into a directory of the index that the working tree holds as a file or a
 * symbolic link ({@code isDirectoryFileConflict}): it adds the entry of the file, and the entries below the
 * directory, which it neither enters nor keeps, leave the index. That is how a symbolic link that replaced a
 * directory is staged as the link. It is also why a listed path below such a directory is refused: the walk reaches
 * the directory as a prefix of the path, adds the file or the link in its place and drops every entry below it, which
 * stages paths that are not listed.</li>
 * <li>{@code AddCommand.call} skips an entry of the working tree that an ignore rule excludes and the index does not
 * hold, without an error, a pattern that names it exactly included. A listed path would so be left out of a commit
 * that succeeds, or be answered as nothing to commit; it is refused, as {@code git add} refuses it without
 * {@code --force}. An ignore rule does not apply to a path the index holds.</li>
 * <li>{@code CommitCommand.createTemporaryIndex} builds the tree of a commit with {@code setOnly} from {@code HEAD}
 * and takes the listed paths from the working tree, so an entry of the index outside the listed paths is not
 * committed. It takes the entry of {@code HEAD} at every other path as it is, so a listed path below a file of
 * {@code HEAD} would put a file and a directory of one name into that index, which {@code DirCacheBuilder.finish}
 * answers with the unchecked {@code DirCacheNameConflictException}, whose message holds both paths; such a path is
 * refused. It writes one entry for a path in conflict, taken from the working tree, which would resolve the conflict
 * unasked; such a path is refused. It answers a commit without a change with a {@code JGitInternalException} that only its message tells
 * from another failure, so the comparison with {@code HEAD} is made here and only the paths that differ reach
 * {@code setOnly}.</li>
 * <li>{@code AddCommand.call} and {@code CommitCommand.createTemporaryIndex} do not look at the mark of an entry
 * outside a sparse checkout ({@code DirCacheEntry.isSkipWorkTree}): a listed path with that mark, whose file the
 * working tree deliberately does not hold, would be staged and committed as a deletion; it is refused
 * ({@link SparseEntries}).</li>
 * <li>{@code FileTreeIterator} reports a directory that holds a {@code .git} entry as a submodule
 * ({@code DefaultFileModeStrategy}: {@code new File(directory, ".git").exists()}), and {@code AddCommand.call} does
 * not walk into it unless the index holds files below it: a listed path below such a directory, the root of a linked
 * working tree or a nested repository, that the index does not hold is not staged, and the commit would succeed
 * without it or be answered as nothing to commit. Such a path is refused, whether the index holds it or not.</li>
 * <li>{@code CommitCommand.call} adds the merge heads as parents in the state {@code MERGING_RESOLVED}, and in the
 * states {@code REBASING_MERGE} and {@code REBASING_INTERACTIVE} when the repository holds merge heads
 * ({@code isMergeDuringRebase}), and it clears the head of a cherry-pick or revert, also with {@code setOnly}; a
 * commit of listed paths would conclude the operation with part of its changes. What it concludes is a head the
 * repository holds, so the rule reads the heads themselves, {@code Repository.readMergeHeads},
 * {@code readCherryPickHead} and {@code readRevertHead}, and names no state: listed paths are refused while one of
 * them is held, also in a state in which {@code CommitCommand} would leave it.</li>
 * </ul>
 * A detail names the place of a path in the list, never its text (GDR-NFR-3).
 */
final class ListedPaths {

    /** The detail of a path that is no repository-relative path by its text or by the file system. */
    static final String NOT_RELATIVE = "not a repository-relative path";

    /** The detail of a path the working tree holds a directory at. */
    static final String DIRECTORY = "a directory";

    /** The detail of a path a symbolic link among its parent directories carries outside the working tree. */
    static final String PARENT_LEAVES = "a parent directory leaves the working tree";

    /** The detail of a path one of whose parent directories holds a {@code .git} entry. */
    static final String BELOW_GIT_ENTRY = "below a directory with a .git entry";

    /** The detail of a path that is a directory of the index or of {@code HEAD} and none of the working tree. */
    static final String TRACKED_DIRECTORY = "a directory of the index or of HEAD";

    /** The detail of a path below a file of the index or of {@code HEAD}. */
    static final String PARENT_IS_FILE = "a parent is a file of the index or of HEAD";

    /** The detail of a path below a directory of the index or of {@code HEAD} that the working tree holds as a file. */
    static final String PARENT_NO_DIRECTORY = "a parent directory of the index or of HEAD is no directory";

    /** The detail of a path the working tree holds, an ignore rule excludes and the index does not hold. */
    static final String IGNORED = "excluded by an ignore rule and not in the index";

    /** The detail of a path the index holds an unresolved conflict entry at or below. */
    static final String UNRESOLVED_CONFLICT = "unresolved conflict";

    /** The detail of a commit of listed paths while a merge, cherry-pick or revert is in progress. */
    static final String OPERATION_IN_PROGRESS = "paths: a merge, cherry-pick or revert is in progress";

    private ListedPaths() {
    }

    /**
     * The textual rule, decided without a repository: the path rule of {@link RepositoryReader}, and no backslash,
     * which is a separator on one platform and a character of a name on another.
     *
     * @return the refusal of the first path outside the rule, or empty
     */
    static <V> Optional<GitResult<V>> refusedText(List<String> paths) {
        for (int i = 0; i < paths.size(); i++) {
            String path = paths.get(i);
            if (!RepositoryReader.isRepositoryPath(path) || path.indexOf('\\') >= 0) {
                return Optional.of(refused(GitOutcome.PATH_REFUSED, i, NOT_RELATIVE));
            }
        }
        return Optional.empty();
    }

    /**
     * The rules that need the repository, in the order of the list: the file system, the index and {@code HEAD}, then
     * the ignore rules, then the conflicts, and last the heads of a merge, cherry-pick or revert. Nothing is staged or
     * written.
     *
     * @param index the index as it is before the call
     * @param head  the commit {@code HEAD} names, {@code null} before the first commit
     * @return the refusal of the first path a rule refuses, or empty
     * @throws IOException              if the working tree, the index, {@code HEAD} or a head of an operation cannot
     *                                  be read
     * @throws IllegalArgumentException as JGit 8.0.0 {@code Repository.readMergeHeads}, {@code readCherryPickHead}
     *                                  and {@code readRevertHead}: a head file that holds no object id
     */
    static <V> Optional<GitResult<V>> refused(Repository repository, DirCache index, @Nullable ObjectId head,
            List<String> paths) throws IOException {
        Path workTree = repository.getWorkTree().toPath().toRealPath();
        try (ObjectReader reader = repository.newObjectReader(); RevWalk walk = RepositoryReader.walk(reader)) {
            RevTree tree = head == null ? null : RepositoryReader.parseCommit(walk, head).getTree();
            for (int i = 0; i < paths.size(); i++) {
                String reason = reason(workTree, index, reader, tree, paths.get(i));
                if (reason != null) {
                    return Optional.of(refused(GitOutcome.PATH_REFUSED, i, reason));
                }
            }
        }
        Set<String> ignored = ignored(repository, index, workTree, paths);
        for (int i = 0; i < paths.size(); i++) {
            if (ignored.contains(paths.get(i))) {
                return Optional.of(refused(GitOutcome.PATH_REFUSED, i, IGNORED));
            }
        }
        for (int i = 0; i < paths.size(); i++) {
            if (isInConflict(index, paths.get(i))) {
                return Optional.of(refused(GitOutcome.CONFLICT, i, UNRESOLVED_CONFLICT));
            }
        }
        if (repository.readMergeHeads() != null || repository.readCherryPickHead() != null
                || repository.readRevertHead() != null) {
            return Optional.of(GitResult.of(GitOutcome.CONFLICT, OPERATION_IN_PROGRESS));
        }
        return Optional.empty();
    }

    private static <V> GitResult<V> refused(GitOutcome outcome, int position, String reason) {
        return GitResult.of(outcome, "paths[" + position + "]: " + reason);
    }

    /** The reason one path is refused for, by the file system first, then by the index and {@code HEAD}. */
    private static @Nullable String reason(Path workTree, DirCache index, ObjectReader reader, @Nullable RevTree head,
            String path) throws IOException {
        Path file;
        try {
            file = workTree.resolve(path).normalize();
        } catch (InvalidPathException _) {
            return NOT_RELATIVE;
        }
        if (!file.startsWith(workTree) || file.equals(workTree)) {
            // the textual rule leaves no such path on a file system whose only separator is the slash
            return NOT_RELATIVE;
        }
        if (Files.isDirectory(file, LinkOption.NOFOLLOW_LINKS)) {
            return DIRECTORY;
        }
        if (!isParentInside(workTree, file)) {
            return PARENT_LEAVES;
        }
        if (isBelowGitEntry(workTree, file)) {
            return BELOW_GIT_ENTRY;
        }
        DirCacheEntry held = index.getEntry(path);
        if (held != null && held.isSkipWorkTree()) {
            return SparseEntries.OUTSIDE;
        }
        boolean link = Files.isSymbolicLink(file);
        if (!link && (index.getEntriesWithin(path).length > 0 || isDirectory(findEntry(reader, head, path)))) {
            return TRACKED_DIRECTORY;
        }
        return parentReason(workTree, index, reader, head, path);
    }

    /**
     * The reason a path is refused for by one of its parent paths: the index or {@code HEAD} holds a file there, or
     * they hold a directory there that the working tree holds as a file or a symbolic link.
     */
    private static @Nullable String parentReason(Path workTree, DirCache index, ObjectReader reader,
            @Nullable RevTree head, String path) throws IOException {
        for (int end = path.lastIndexOf('/'); end > 0; end = path.lastIndexOf('/', end - 1)) {
            String parent = path.substring(0, end);
            Optional<PathEntry> tracked = findEntry(reader, head, parent);
            if (index.getEntry(parent) != null || tracked.isPresent() && !isDirectory(tracked)) {
                return PARENT_IS_FILE;
            }
            if (isNoDirectory(workTree.resolve(parent))
                    && (index.getEntriesWithin(parent).length > 0 || isDirectory(tracked))) {
                return PARENT_NO_DIRECTORY;
            }
        }
        return null;
    }

    /** Whether the working tree holds something at the path that is no directory; a symbolic link is not followed. */
    private static boolean isNoDirectory(Path held) {
        return Files.exists(held, LinkOption.NOFOLLOW_LINKS) && !Files.isDirectory(held, LinkOption.NOFOLLOW_LINKS);
    }

    /**
     * Whether the nearest existing parent directory of a file, with every symbolic link followed, lies inside the
     * working tree. A link that cannot be followed, such as one without a target, is not shown to stay inside.
     */
    private static boolean isParentInside(Path workTree, Path file) {
        Path parent = Objects.requireNonNull(file.getParent(), "parent");
        while (!Files.exists(parent, LinkOption.NOFOLLOW_LINKS)) {
            parent = Objects.requireNonNull(parent.getParent(), "parent");
        }
        try {
            return parent.toRealPath().startsWith(workTree);
        } catch (IOException _) {
            return false;
        }
    }

    /**
     * Whether a parent directory of a file, below the root of the working tree, holds a {@code .git} entry. The test
     * is the one of JGit 8.0.0 {@code FileTreeIterator}, which follows a symbolic link and answers a directory it
     * cannot inspect as one without the entry.
     */
    private static boolean isBelowGitEntry(Path workTree, Path file) {
        for (Path parent = file.getParent(); parent != null && !parent.equals(workTree); parent = parent.getParent()) {
            if (Files.exists(parent.resolve(Constants.DOT_GIT))) {
                return true;
            }
        }
        return false;
    }

    private static Optional<PathEntry> findEntry(ObjectReader reader, @Nullable RevTree head, String path)
            throws IOException {
        return head == null ? Optional.empty() : RepositoryReader.findEntry(reader, path, head);
    }

    private static boolean isDirectory(Optional<PathEntry> entry) {
        return entry.filter(found -> FileMode.TREE.equals(found.rawMode())).isPresent();
    }

    /**
     * The listed paths the staging would leave out because an ignore rule excludes them: those the working tree holds
     * and the index does not, found by the walk and the test of JGit 8.0.0 {@code AddCommand.call}, so that what is
     * refused is what that command skips. It skips an ignored directory as a whole, with every path below it.
     */
    private static Set<String> ignored(Repository repository, DirCache index, Path workTree, List<String> paths)
            throws IOException {
        List<String> untracked = paths.stream().filter(path -> index.getEntry(path) == null
                && Files.exists(workTree.resolve(path), LinkOption.NOFOLLOW_LINKS)).distinct().toList();
        if (untracked.isEmpty()) {
            return Set.of();
        }
        Set<String> ignored = new HashSet<>();
        try (NameConflictTreeWalk walk = new NameConflictTreeWalk(repository)) {
            walk.setOperationType(OperationType.CHECKIN_OP);
            walk.addTree(new DirCacheIterator(index));
            var files = new FileTreeIterator(repository);
            files.setDirCacheIterator(walk, 0);
            walk.addTree(files);
            walk.setFilter(PathFilterGroup.createFromStrings(untracked));
            while (walk.next()) {
                WorkingTreeIterator file = walk.getTree(1, WorkingTreeIterator.class);
                if (walk.getTree(0, DirCacheIterator.class) == null && file != null && file.isEntryIgnored()) {
                    String excluded = walk.getPathString();
                    untracked.stream().filter(path -> path.equals(excluded) || path.startsWith(excluded + "/"))
                            .forEach(ignored::add);
                } else if (walk.isSubtree() && !walk.isDirectoryFileConflict()) {
                    walk.enterSubtree();
                }
            }
        }
        return ignored;
    }

    /** Whether the index holds an entry of a stage above 0 at the path or below it. */
    private static boolean isInConflict(DirCache index, String path) {
        DirCacheEntry entry = index.getEntry(path);
        if (entry != null && entry.getStage() > 0) {
            return true;
        }
        for (DirCacheEntry below : index.getEntriesWithin(path)) {
            if (below.getStage() > 0) {
                return true;
            }
        }
        return false;
    }

    /**
     * Stages the listed paths: additions, modifications and deletions. The entries below a listed path, which after
     * {@link #refused(Repository, DirCache, ObjectId, List)} only a symbolic link that replaced a directory has,
     * leave the index with it.
     * <p>
     * No entry outside the listed paths changes: the rules are checked before {@code AddCommand} reads the working
     * tree, so a writer of the working tree can still replace a directory above a listed path by a file or a link in
     * between, and {@code AddCommand} then stages that entry and drops the entries below it. Every entry that is
     * neither at a listed path nor below one is therefore written back as it was before the staging.
     *
     * @param before the index as it was before the call
     * @throws GitAPIException as {@code AddCommand.call}
     * @throws IOException     if the index cannot be read, locked or written
     */
    static void stage(Git git, DirCache before, List<String> paths) throws GitAPIException, IOException {
        AddCommand add = git.add().setAll(true);
        paths.forEach(add::addFilepattern);
        add.call();
        DirCache staged = git.getRepository().lockDirCache();
        try {
            List<DirCacheEntry> kept = entries(before, paths, false);
            if (!sameEntries(kept, entries(staged, paths, false))) {
                List<DirCacheEntry> listed = entries(staged, paths, true);
                DirCacheBuilder builder = staged.builder();
                kept.forEach(builder::add);
                listed.forEach(builder::add);
                write(builder);
            }
        } finally {
            staged.unlock();
        }
    }

    /** The entries of an index that are at a listed path or below one, or those that are not, in its order. */
    private static List<DirCacheEntry> entries(DirCache index, List<String> paths, boolean listed) {
        var entries = new ArrayList<DirCacheEntry>();
        for (int i = 0; i < index.getEntryCount(); i++) {
            DirCacheEntry entry = index.getEntry(i);
            String path = entry.getPathString();
            if (listed == paths.stream().anyMatch(at -> path.equals(at) || path.startsWith(at + "/"))) {
                entries.add(entry);
            }
        }
        return entries;
    }

    private static boolean sameEntries(List<DirCacheEntry> one, List<DirCacheEntry> other) {
        if (one.size() != other.size()) {
            return false;
        }
        for (int i = 0; i < one.size(); i++) {
            DirCacheEntry left = one.get(i);
            DirCacheEntry right = other.get(i);
            if (!left.getPathString().equals(right.getPathString()) || left.getStage() != right.getStage()
                    || left.getRawMode() != right.getRawMode() || !left.getObjectId().equals(right.getObjectId())) {
                return false;
            }
        }
        return true;
    }

    /**
     * Writes the index a builder holds. JGit 8.0.0 {@code DirCache.commit} answers a lock file it could not put in
     * place with {@code false}, which is the {@link IOException} of this method.
     */
    static void write(DirCacheBuilder builder) throws IOException {
        if (!builder.commit()) {
            throw new IOException("the index was not written");
        }
    }

    /**
     * The listed paths whose staged entry differs from the entry of {@code HEAD}: in presence, in the object or in
     * the mode. A path neither of them holds differs in nothing.
     *
     * @param head the commit {@code HEAD} names, {@code null} before the first commit
     * @return the paths that differ, each once, in the order of the list
     * @throws IOException if the index or {@code HEAD} cannot be read
     */
    static List<String> differing(Repository repository, @Nullable ObjectId head, List<String> paths)
            throws IOException {
        DirCache staged = repository.readDirCache();
        var differing = new ArrayList<String>();
        try (ObjectReader reader = repository.newObjectReader(); RevWalk walk = RepositoryReader.walk(reader)) {
            RevTree tree = head == null ? null : RepositoryReader.parseCommit(walk, head).getTree();
            for (String path : paths) {
                if (!differing.contains(path) && differs(staged.getEntry(path), findEntry(reader, tree, path))) {
                    differing.add(path);
                }
            }
        }
        return differing;
    }

    private static boolean differs(@Nullable DirCacheEntry staged, Optional<PathEntry> committed) {
        if (staged == null) {
            return committed.isPresent();
        }
        return committed.filter(entry -> entry.rawMode() == staged.getRawMode()
                && entry.objectId().equals(staged.getObjectId())).isEmpty();
    }

    /**
     * Writes the index back as it was: every entry of every stage, with the file data it was read with.
     *
     * @param index the index as it was before the call
     * @throws IOException if the index cannot be locked or written
     */
    static void restore(Repository repository, DirCache index) throws IOException {
        DirCache locked = repository.lockDirCache();
        try {
            DirCacheBuilder builder = locked.builder();
            for (int i = 0; i < index.getEntryCount(); i++) {
                builder.add(index.getEntry(i));
            }
            write(builder);
        } finally {
            locked.unlock();
        }
    }
}
