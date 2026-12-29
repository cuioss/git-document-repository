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
package de.cuioss.git.document.directory;

import java.io.IOException;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitResult;
import de.cuioss.git.document.core.RepositoryReader;
import de.cuioss.git.document.store.StoreResult;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectReader;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevTree;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.treewalk.TreeWalk;
import org.eclipse.jgit.treewalk.filter.PathFilterGroup;
import org.jspecify.annotations.Nullable;

/**
 * The tip of {@code refs/heads/main} of a bare clone as one reader needs it: its commit id and the files of the
 * reader's {@link Scope}, and the bounded read of a file's content.
 * <p>
 * The read walks only the scope, never the whole tree: a {@link TreeWalk} over the tip tree, filtered with
 * {@link PathFilterGroup#createFromStrings(java.util.Collection)} to the scope's files and directories, enters only the
 * directories of the scope and those on the way to them, and takes from a directory of the scope only its direct entry
 * files {@code <name>.yaml}, at most one beyond the directory's bound. A file nested deeper or outside the scope is never
 * walked, so the cost of a read is bounded by the scope, not by the tree (checked against JGit 8.0.0: a
 * {@code PathFilterGroup} includes a path that is a scope path, lies below one, or is a directory on the way to one;
 * {@code TreeWalk.isSubtree} and {@code TreeWalk.enterSubtree} descend into a directory only when called).
 * <p>
 * A clone without {@code main} has an empty tip: no commit and no file. Every commit, tree and blob is read through
 * {@link RepositoryReader} of {@code git-core}, which converts JGit's unchecked parse failures into a
 * {@link org.eclipse.jgit.errors.CorruptObjectException}; a blob is read by {@link RepositoryReader#readBlob} only after
 * its size showed at most {@value DirectoryYaml#MAX_FILE_BYTES} bytes, since JGit 8.0.0
 * {@code ObjectLoader.getBytes(int)} returns a cached object whole whatever its limit.
 * <p>
 * The tip read with the scope of {@link CatalogSnapshot#scope(DirectoryConfiguration)} is the
 * {@link CatalogSnapshot.Source} {@link Catalogs} reads its catalogs from; the tip read with {@link PersonIndex#SCOPE}
 * is the one {@link PersonIndex} and the person-save step read.
 *
 * @param repository the clone the tip was read from
 * @param commitId   the full id of the tip commit, or {@code null} when the clone has no {@code main}
 * @param files      the blob id of every regular and executable file of the tip the scope took, by its
 *                   repository-relative path
 * @param occupied   the paths of the single files of the scope at which the tip holds an entry that is no regular or
 *                   executable file: a symbolic link, a submodule or a directory
 */
record MainTip(Repository repository, @Nullable String commitId, Map<String, String> files, Set<String> occupied)
        implements CatalogSnapshot.Source {

    /** The full name of the branch read. */
    static final String MAIN = Constants.R_HEADS + "main";

    /** The suffix of an entry file, the only file a directory of a scope takes. */
    private static final String YAML = ".yaml";

    MainTip {
        Objects.requireNonNull(repository, "repository");
        files = Collections.unmodifiableMap(new LinkedHashMap<>(files));
        occupied = Set.copyOf(occupied);
    }

    /** What the walk of a scope found: the files it took, and the single files of the scope that are no file. */
    private record Walked(Map<String, String> files, Set<String> occupied) {
    }

    /**
     * What one reader reads of a tip: single files by their paths, and directories whose direct entry files
     * {@code <name>.yaml} it reads, each with a bound. A read takes at most one entry file beyond the bound of a
     * directory, so a reader that refuses a directory above its bound still sees it above the bound. Every path is
     * repository-relative, without a leading or trailing {@code /}.
     *
     * @param directories the bound of every directory, by its path
     * @param files       the paths of the single files
     */
    record Scope(Map<String, Integer> directories, Set<String> files) {

        /**
         * Copies the paths.
         *
         * @param directories the bound of every directory, by its path
         * @param files       the paths of the single files
         * @throws NullPointerException if an argument or one of its elements is {@code null}
         */
        Scope {
            directories = Map.copyOf(directories);
            files = Set.copyOf(files);
        }

        /** Every path of the scope, the paths of the filter of the walk. */
        private Set<String> paths() {
            Set<String> paths = new TreeSet<>(files);
            paths.addAll(directories.keySet());
            return paths;
        }

        /** Tells whether the walk enters a directory: one of the scope, or one on the way to a path of the scope. */
        private boolean enters(String directory) {
            String prefix = directory + "/";
            return directories.containsKey(directory)
                    || directories.keySet().stream().anyMatch(path -> path.startsWith(prefix))
                    || files.stream().anyMatch(path -> path.startsWith(prefix));
        }
    }

    /**
     * Reads the tip of {@code main} of a clone, walking only a scope.
     *
     * @param repository the clone
     * @param scope      what the reader of the tip reads
     * @return {@link de.cuioss.git.document.store.StoreOutcome#OK} with the tip, empty when the clone has no
     *         {@code main}; or the passed-on {@link GitOutcome#FAILED} naming the exception class when the reference,
     *         the commit or a tree cannot be read, a tip commit or a tree JGit cannot parse included, which
     *         {@link RepositoryReader} of {@code git-core} converts into an
     *         {@link org.eclipse.jgit.errors.CorruptObjectException} keeping the JGit exception as its cause
     * @throws NullPointerException if an argument is {@code null}
     */
    static StoreResult<MainTip> read(Repository repository, Scope scope) {
        Objects.requireNonNull(repository, "repository");
        Objects.requireNonNull(scope, "scope");
        try {
            @Nullable Ref main = RepositoryReader.reference(repository, MAIN).orElse(null);
            @Nullable ObjectId commitId = main == null ? null : main.getObjectId();
            if (commitId == null) {
                return StoreResult.ok(new MainTip(repository, null, Map.of(), Set.of()));
            }
            try (ObjectReader reader = repository.newObjectReader(); RevWalk commits = RepositoryReader.walk(reader)) {
                RevTree tree = RepositoryReader.parseCommit(commits, commitId).getTree();
                Walked walked = RepositoryReader.read(tree, "tree", () -> walk(reader, tree, scope));
                return StoreResult.ok(new MainTip(repository, commitId.name(), walked.files(), walked.occupied()));
            }
        } catch (IOException e) {
            return StoreResult.passOn(GitResult.of(GitOutcome.FAILED, MAIN + ": " + e.getClass().getSimpleName()));
        }
    }

    /**
     * Walks the scope of a tree: enters the directories of the scope and those on the way to its paths only, takes a
     * single file of the scope and, per directory of the scope, its direct entry files up to one beyond the bound. An
     * entry that is no regular or executable file is taken as no file; where it lies at the path of a single file of
     * the scope, the walk records the path. The calls are those of JGit 8.0.0: {@code TreeWalk.setFilter} with
     * {@code PathFilterGroup.createFromStrings}, and in a walk that is not recursive {@code TreeWalk.isSubtree} and
     * {@code TreeWalk.enterSubtree}.
     *
     * @return the blob id of every file taken, by path, in the order of the walk, and the recorded paths
     * @throws IOException if a tree cannot be read
     */
    private static Walked walk(ObjectReader reader, RevTree tree, Scope scope) throws IOException {
        Map<String, String> files = new LinkedHashMap<>();
        Set<String> occupied = new TreeSet<>();
        Map<String, Integer> taken = new HashMap<>();
        try (TreeWalk walk = new TreeWalk(reader)) {
            walk.addTree(tree);
            walk.setRecursive(false);
            walk.setFilter(PathFilterGroup.createFromStrings(scope.paths()));
            while (walk.next()) {
                String path = walk.getPathString();
                if (isFile(walk)) {
                    if (takes(scope, path, taken)) {
                        files.put(path, walk.getObjectId(0).name());
                    }
                } else {
                    if (scope.files().contains(path)) {
                        occupied.add(path);
                    }
                    if (walk.isSubtree() && scope.enters(path)) {
                        walk.enterSubtree();
                    }
                }
            }
        }
        return new Walked(files, occupied);
    }

    /** Whether the entry the walk stands at is a regular or an executable file. */
    private static boolean isFile(TreeWalk walk) {
        if (walk.isSubtree()) {
            return false;
        }
        FileMode mode = walk.getFileMode(0);
        return FileMode.REGULAR_FILE.equals(mode) || FileMode.EXECUTABLE_FILE.equals(mode);
    }

    /**
     * Whether the walk of a scope takes a file: a file the scope names, which counts against no bound, else a
     * {@value #YAML} file of a directory of the scope up to one beyond its bound, which is counted.
     */
    private static boolean takes(Scope scope, String path, Map<String, Integer> taken) {
        if (scope.files().contains(path)) {
            return true;
        }
        int slash = path.lastIndexOf('/');
        String parent = slash < 0 ? "" : path.substring(0, slash);
        Integer bound = scope.directories().get(parent);
        int count = taken.getOrDefault(parent, 0);
        if (bound != null && path.endsWith(YAML) && count <= bound) {
            taken.put(parent, count + 1);
            return true;
        }
        return false;
    }

    /**
     * Reads the content of a file of the tip, bounded.
     *
     * @param path the repository-relative path
     * @return the content, or empty when the file is larger than {@value DirectoryYaml#MAX_FILE_BYTES} bytes; the
     *         content is not read then
     * @throws org.eclipse.jgit.errors.CorruptObjectException if JGit cannot read the blob in one piece, with its
     *                                                        {@link org.eclipse.jgit.errors.LargeObjectException} as
     *                                                        the cause ({@link RepositoryReader#readBlob})
     * @throws IOException              if the blob cannot be read
     * @throws NullPointerException     if {@code path} is {@code null}
     * @throws IllegalArgumentException if the tip holds no file at {@code path}
     */
    @Override
    public Optional<byte[]> content(String path) throws IOException {
        String blobId = files.get(Objects.requireNonNull(path, "path"));
        if (blobId == null) {
            throw new IllegalArgumentException("no file at the path");
        }
        try (ObjectReader reader = repository.newObjectReader()) {
            return RepositoryReader.readBlob(reader, ObjectId.fromString(blobId), DirectoryYaml.MAX_FILE_BYTES);
        }
    }

    /**
     * Returns the blob id of a file of the tip, which a later read compares to reuse what it parsed of an unchanged
     * file; no object is read.
     *
     * @param path the repository-relative path
     * @return the full blob id, or {@code null} when the tip holds no regular or executable file at {@code path}
     */
    @Override
    @Nullable
    public String blobId(String path) {
        return files.get(path);
    }

    /**
     * Returns the blob id of every file of the tip below a directory that the scope took; no object is read.
     *
     * @param directory the repository-relative directory
     * @return the full blob id by repository-relative path, in the order of {@link #files()}, possibly none
     * @throws NullPointerException if {@code directory} is {@code null}
     */
    @Override
    public Map<String, String> blobIds(String directory) {
        String prefix = Objects.requireNonNull(directory, "directory") + "/";
        Map<String, String> below = new LinkedHashMap<>();
        files.forEach((path, blobId) -> {
            if (path.startsWith(prefix)) {
                below.put(path, blobId);
            }
        });
        return below;
    }

    /**
     * Tells whether the tip holds a file at a path.
     *
     * @param path the repository-relative path
     * @return whether a regular or executable file the scope took lies there
     */
    boolean has(String path) {
        return files.containsKey(path);
    }

    /**
     * Tells whether the tip holds, at the path of a single file of the scope, an entry that is no file. Such a path
     * is not missing: what lies there cannot be read as the file.
     *
     * @param path the repository-relative path of a single file of the scope
     * @return whether a symbolic link, a submodule or a directory lies there
     */
    boolean holdsNoFileAt(String path) {
        return occupied.contains(path);
    }

    /**
     * Renders the commit id and the number of files, never a path or content.
     *
     * @return the rendering
     */
    @Override
    public String toString() {
        return "MainTip[commitId=" + commitId + ", files=" + files.size() + "]";
    }
}
