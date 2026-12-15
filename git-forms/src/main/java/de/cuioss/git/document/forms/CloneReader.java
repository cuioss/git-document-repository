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
package de.cuioss.git.document.forms;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.TreeMap;
import java.util.function.Function;


import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.SaveStep;
import de.cuioss.git.document.store.StoreReferences;
import org.eclipse.jgit.errors.CorruptObjectException;
import org.eclipse.jgit.errors.InvalidObjectIdException;
import org.eclipse.jgit.lib.AnyObjectId;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectLoader;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.revwalk.filter.RevFilter;
import org.eclipse.jgit.treewalk.TreeWalk;
import org.eclipse.jgit.treewalk.filter.PathFilter;
import org.jspecify.annotations.Nullable;

/**
 * The read side of the bare clone of a writer for {@link DocumentTransitions} (GDR-FORMS-5): whether a reference
 * exists and the commit it points at, a file of that commit, also with its mode, or of a commit given by its id, the
 * versions of a document and its highest version, whether a commit is in the history of another, the
 * file the draft started from, and a saved commit read as the attempt of a save, whose
 * {@link SaveStep.Attempt#mode(String)} reports the mode of a regular, executable or symbolic-link file and no mode for
 * a directory or a gitlink, as the view of the store does. It only reads the clone; an I/O failure, and a file larger than {@link OutputCheck#MAX_FILE_BYTES},
 * is a {@link ReadFailure}. So is a fetched commit or tree that JGit cannot parse: every read of a commit, a commit
 * walk or a tree converts JGit's unchecked parse failure into a {@link CorruptObjectException} with that failure as its
 * cause ({@link #malformed}). A reader serves the thread of one transition.
 */
final class CloneReader {

    private final Repository repository;

    /**
     * Creates the reader of a clone.
     *
     * @param repository the bare clone of the writer
     * @throws NullPointerException if {@code repository} is {@code null}
     */
    CloneReader(Repository repository) {
        this.repository = Objects.requireNonNull(repository, "repository");
    }

    /**
     * Whether a reference exists and points at an object.
     *
     * @param ref the full name of the reference
     * @return whether it exists
     * @throws ReadFailure for an I/O failure while reading the clone
     */
    boolean exists(String ref) {
        try {
            Ref found = repository.exactRef(ref);
            return found != null && found.getObjectId() != null;
        } catch (IOException e) {
            throw new ReadFailure(e);
        }
    }

    /**
     * The commit a reference points at.
     *
     * @param ref the full name of the reference
     * @return the full id of the object the reference points at, or empty when the reference is absent
     * @throws ReadFailure for an I/O failure while reading the clone
     */
    Optional<String> tip(String ref) {
        try {
            Ref found = repository.exactRef(ref);
            ObjectId id = found == null ? null : found.getObjectId();
            return id == null ? Optional.empty() : Optional.of(id.name());
        } catch (IOException e) {
            throw new ReadFailure(e);
        }
    }

    /**
     * The objects the versions of a document or entry point at in the clone, as the last fetch mirrored them: every
     * reference below {@link StoreReferences#versions(DocumentKey)} that is a version of the key
     * ({@link StoreReferences#versionNumber(DocumentKey, String)}). The store stores a version as a lightweight Git tag,
     * so each is the id of a version commit; {@link #readAt(String, String)} peels an annotated tag to its commit.
     *
     * @param key the document or entry
     * @return the full object ids, in the order of the reference names
     * @throws ReadFailure for an I/O failure while reading the clone
     */
    List<String> versionTargets(DocumentKey key) {
        List<String> targets = new ArrayList<>();
        try {
            for (Ref ref : repository.getRefDatabase().getRefsByPrefix(StoreReferences.versions(key))) {
                ObjectId id = ref.getObjectId();
                if (id != null && StoreReferences.versionNumber(key, ref.getName()).isPresent()) {
                    targets.add(id.name());
                }
            }
        } catch (IOException e) {
            throw new ReadFailure(e);
        }
        return targets;
    }

    /**
     * The object the highest version of a document or entry points at in the clone, as the last fetch mirrored it: of
     * the references {@link #versionTargets(DocumentKey)} reads, the one whose
     * {@link StoreReferences#versionNumber(DocumentKey, String)} is highest.
     *
     * @param key the document or entry
     * @return the full object id, or empty when the key has no version
     * @throws ReadFailure for an I/O failure while reading the clone
     */
    Optional<String> latestVersionTarget(DocumentKey key) {
        int highest = 0;
        @Nullable String latest = null;
        try {
            for (Ref ref : repository.getRefDatabase().getRefsByPrefix(StoreReferences.versions(key))) {
                ObjectId id = ref.getObjectId();
                OptionalInt version = StoreReferences.versionNumber(key, ref.getName());
                if (id != null && version.isPresent() && version.getAsInt() > highest) {
                    highest = version.getAsInt();
                    latest = id.name();
                }
            }
        } catch (IOException e) {
            throw new ReadFailure(e);
        }
        return Optional.ofNullable(latest);
    }

    /**
     * Whether a commit is a given commit or one of its ancestors: {@link RevWalk#isMergedInto} of JGit 7.8.1 (checked
     * against its source), which peels an annotated tag to its commit and answers {@code true} for the commit itself.
     *
     * @param tipCommitId the full id of the commit whose history is searched, or of an annotated tag of it
     * @param commitId    the full id of the commit looked for
     * @return whether {@code commitId} is {@code tipCommitId} or reachable from it
     * @throws ReadFailure for an I/O failure, a commit the clone does not hold included
     */
    boolean contains(String tipCommitId, String commitId) {
        ObjectId tipId = ObjectId.fromString(tipCommitId);
        ObjectId id = ObjectId.fromString(commitId);
        try (RevWalk walk = new RevWalk(repository)) {
            RevCommit tip = walk.parseCommit(tipId);
            RevCommit commit = walk.parseCommit(id);
            return walk.isMergedInto(commit, tip);
        } catch (IOException e) {
            throw new ReadFailure(e);
        } catch (InvalidObjectIdException | ArrayIndexOutOfBoundsException | ClassCastException e) {
            throw malformed(tipId, e);
        }
    }

    /**
     * Reads a file of the commit a reference points at.
     *
     * @param ref  the full name of the reference
     * @param path the repository-relative path of the file
     * @return the content, or empty when the reference, the commit or the file is absent
     * @throws ReadFailure for an I/O failure, and for a file larger than {@link OutputCheck#MAX_FILE_BYTES}
     */
    Optional<byte[]> read(String ref, String path) {
        ObjectId commit = commitOf(ref);
        return commit == null ? Optional.empty() : read(commit, path);
    }

    /**
     * The object a reference points at, {@code null} when the reference is absent.
     *
     * @throws ReadFailure for an I/O failure while reading the clone
     */
    private @Nullable ObjectId commitOf(String ref) {
        try {
            Ref found = repository.exactRef(ref);
            return found == null ? null : found.getObjectId();
        } catch (IOException e) {
            throw new ReadFailure(e);
        }
    }

    /**
     * Reads a file of the commit a reference points at together with its mode, as the edit that puts it back: a
     * regular, executable or symbolic-link file, with the mode {@link SaveStep.Attempt#mode(String)} reports for it.
     *
     * @param ref  the full name of the reference
     * @param path the repository-relative path of the file
     * @return the file as a put of its content with its mode, or empty when the reference, the commit or the file is
     *         absent or the path is a directory
     * @throws ReadFailure for an I/O failure, for a gitlink at the path, and for a file larger than
     *                     {@link OutputCheck#MAX_FILE_BYTES}
     */
    Optional<GitTreeEdit.Put> file(String ref, String path) {
        ObjectId commit = commitOf(ref);
        return commit == null ? Optional.empty() : file(commit, path);
    }

    /**
     * Reads a file of a commit given by its id together with its mode, as {@link #file(String, String)} does for the
     * commit of a reference.
     *
     * @param commitId the full id of the commit
     * @param path     the repository-relative path of the file
     * @return the file as a put of its content with its mode, or empty when the file is absent or the path is a
     *         directory
     * @throws ReadFailure for an I/O failure, a commit the clone does not hold included, for a gitlink at the path, and
     *                     for a file larger than {@link OutputCheck#MAX_FILE_BYTES}
     */
    Optional<GitTreeEdit.Put> fileAt(String commitId, String path) {
        return file(ObjectId.fromString(commitId), path);
    }

    /**
     * The values of a trailer of a commit: {@link RevCommit#getFooterLines(String)} of JGit 7.8.1 (checked against its
     * source), which reads the footer lines of the last paragraph of the message and compares the key without regard
     * to case, as Git compares trailer keys; {@link RevWalk#parseCommit} peels an annotated tag to its commit.
     *
     * @param commitId the full id of the commit, or of an annotated tag of it
     * @param key      the key of the trailer
     * @return the values in the order of the message, empty when the commit carries no such trailer
     * @throws ReadFailure for an I/O failure, a commit the clone does not hold included
     */
    List<String> trailerValues(String commitId, String key) {
        ObjectId id = ObjectId.fromString(commitId);
        try (RevWalk walk = new RevWalk(repository)) {
            return List.copyOf(walk.parseCommit(id).getFooterLines(key));
        } catch (IOException e) {
            throw new ReadFailure(e);
        } catch (InvalidObjectIdException | ArrayIndexOutOfBoundsException | ClassCastException e) {
            throw malformed(id, e);
        }
    }

    /**
     * The first parent of a commit.
     *
     * @param commitId the full id of the commit
     * @return the full id of its first parent, or empty for a root commit
     * @throws ReadFailure for an I/O failure, a commit the clone does not hold included
     */
    Optional<String> firstParent(String commitId) {
        ObjectId id = ObjectId.fromString(commitId);
        try (RevWalk walk = new RevWalk(repository)) {
            RevCommit commit = walk.parseCommit(id);
            return commit.getParentCount() == 0 ? Optional.empty() : Optional.of(commit.getParent(0).name());
        } catch (IOException e) {
            throw new ReadFailure(e);
        } catch (InvalidObjectIdException | ArrayIndexOutOfBoundsException | ClassCastException e) {
            throw malformed(id, e);
        }
    }

    /**
     * Reads a file of a commit together with its mode.
     *
     * @throws ReadFailure for an I/O failure, for a gitlink at the path, and for a file larger than
     *                     {@link OutputCheck#MAX_FILE_BYTES}
     */
    private Optional<GitTreeEdit.Put> file(ObjectId commit, String path) {
        try (RevWalk walk = new RevWalk(repository);
             TreeWalk file = TreeWalk.forPath(repository, path, walk.parseCommit(commit).getTree())) {
            if (file == null || FileMode.TREE.equals(file.getRawMode(0))) {
                return Optional.empty();
            }
            Optional<GitTreeEdit.Mode> mode = modeOf(file.getRawMode(0));
            if (mode.isEmpty()) {
                throw new ReadFailure(new IOException("not a file"));
            }
            return Optional.of(new GitTreeEdit.Put(path, load(file.getObjectId(0)), mode.get()));
        } catch (IOException e) {
            throw new ReadFailure(e);
        } catch (InvalidObjectIdException | ArrayIndexOutOfBoundsException | ClassCastException e) {
            throw malformed(commit, e);
        }
    }

    /**
     * Reads a file of a commit given by its id.
     *
     * @param commitId the full id of the commit
     * @param path     the repository-relative path of the file
     * @return the content, or empty when the file is absent
     * @throws ReadFailure for an I/O failure, a commit the clone does not hold included, and for a file larger than
     *                     {@link OutputCheck#MAX_FILE_BYTES}
     */
    Optional<byte[]> readAt(String commitId, String path) {
        return read(ObjectId.fromString(commitId), path);
    }

    /**
     * Reads the file the draft started from: the file at the merge base of the draft and the branch
     * ({@code RevFilter.MERGE_BASE} of JGit 7.8.1) when the draft exists and they have a common commit, else the file on
     * the branch, so that a draft that does not exist yet has changed nothing.
     *
     * @param draft  the full name of the draft reference
     * @param branch the full name of the branch of the key
     * @param path   the repository-relative path of the file
     * @return the content, or empty when there is no file
     * @throws ReadFailure for an I/O failure, and for a file larger than {@link OutputCheck#MAX_FILE_BYTES}
     */
    Optional<byte[]> startedFrom(String draft, String branch, String path) {
        @Nullable ObjectId mergeBase = exists(draft) ? mergeBase(draft, branch) : null;
        return mergeBase == null ? read(branch, path) : read(mergeBase, path);
    }

    /**
     * A saved commit read as the attempt of a save: its tip and its produced tree are both the commit, so the checks of
     * a step apply to what the commit holds, {@link SaveStep.Attempt#tipBlobIds(String)} and
     * {@link SaveStep.Attempt#blobIds(String)} both give the blob ids of the commit, and
     * {@link SaveStep.Attempt#tipModes(String)} and {@link SaveStep.Attempt#modes(String)} both its modes. Its methods
     * throw {@link ReadFailure} for an I/O failure.
     *
     * @param commitId the full id of the commit
     * @return the attempt over the commit
     */
    SaveStep.Attempt savedCommit(String commitId) {
        return new SavedCommit(commitId);
    }

    /**
     * The merge base of two references, or {@code null} when one is absent or they have no common commit.
     *
     * @throws ReadFailure for an I/O failure while reading the clone
     */
    private @Nullable ObjectId mergeBase(String first, String second) {
        try (RevWalk walk = new RevWalk(repository)) {
            Ref one = repository.exactRef(first);
            Ref other = repository.exactRef(second);
            @Nullable ObjectId oneId = one == null ? null : one.getObjectId();
            @Nullable ObjectId otherId = other == null ? null : other.getObjectId();
            if (oneId == null || otherId == null) {
                return null;
            }
            walk.setRevFilter(RevFilter.MERGE_BASE);
            return mergeBase(walk, oneId, otherId);
        } catch (IOException e) {
            throw new ReadFailure(e);
        }
    }

    /**
     * The merge base of two commits by a walk set to {@code RevFilter.MERGE_BASE}, or {@code null} when they have no
     * common commit.
     *
     * @throws IOException for an I/O failure while reading the clone
     * @throws ReadFailure for a commit on the way JGit cannot parse
     */
    private static @Nullable ObjectId mergeBase(RevWalk walk, ObjectId one, ObjectId other) throws IOException {
        try {
            walk.markStart(walk.parseCommit(one));
            walk.markStart(walk.parseCommit(other));
            RevCommit found = walk.next();
            return found == null ? null : found.copy();
        } catch (InvalidObjectIdException | ArrayIndexOutOfBoundsException | ClassCastException e) {
            throw malformed(one, e);
        }
    }

    /**
     * Reads a file of a commit.
     *
     * @return the content, or empty when the file is absent
     * @throws ReadFailure for an I/O failure, and for a file larger than {@link OutputCheck#MAX_FILE_BYTES}
     */
    private Optional<byte[]> read(ObjectId commit, String path) {
        try (RevWalk walk = new RevWalk(repository);
             TreeWalk file = TreeWalk.forPath(repository, path, walk.parseCommit(commit).getTree())) {
            if (file == null || FileMode.TREE.equals(file.getRawMode(0))) {
                return Optional.empty();
            }
            return Optional.of(load(file.getObjectId(0)));
        } catch (IOException e) {
            throw new ReadFailure(e);
        } catch (InvalidObjectIdException | ArrayIndexOutOfBoundsException | ClassCastException e) {
            throw malformed(commit, e);
        }
    }

    /**
     * Loads a blob.
     *
     * @throws IOException for an I/O failure, and for a blob larger than {@link OutputCheck#MAX_FILE_BYTES}
     */
    private byte[] load(ObjectId blob) throws IOException {
        ObjectLoader loader = repository.open(blob, Constants.OBJ_BLOB);
        // JGit 7.8.1 ObjectLoader.getBytes(int) returns a cached object whole, so the size is checked first.
        if (loader.getSize() > OutputCheck.MAX_FILE_BYTES) {
            throw new IOException("too large");
        }
        return loader.getBytes(OutputCheck.MAX_FILE_BYTES);
    }

    /**
     * The mode of a tree entry that is a file: a regular, executable or symbolic-link file; empty for a directory and
     * a gitlink, as the view of the store reports them.
     */
    private static Optional<GitTreeEdit.Mode> modeOf(int rawMode) {
        if (FileMode.TREE.equals(rawMode) || FileMode.GITLINK.equals(rawMode)) {
            return Optional.empty();
        }
        if (FileMode.EXECUTABLE_FILE.equals(rawMode)) {
            return Optional.of(GitTreeEdit.Mode.EXECUTABLE_FILE);
        }
        if (FileMode.SYMLINK.equals(rawMode)) {
            return Optional.of(GitTreeEdit.Mode.SYMLINK);
        }
        return Optional.of(GitTreeEdit.Mode.REGULAR_FILE);
    }

    /** A saved commit read as the attempt of a save. */
    private final class SavedCommit implements SaveStep.Attempt {

        private final String commitId;

        SavedCommit(String commitId) {
            this.commitId = commitId;
        }

        @Override
        public String tip() {
            return commitId;
        }

        @Override
        public Optional<byte[]> tipContent(String path) {
            return read(ObjectId.fromString(commitId), path);
        }

        @Override
        public Optional<byte[]> content(String path) {
            return tipContent(path);
        }

        @Override
        public Optional<GitTreeEdit.Mode> mode(String path) {
            Objects.requireNonNull(path, "path");
            ObjectId id = ObjectId.fromString(commitId);
            try (RevWalk walk = new RevWalk(repository);
                 TreeWalk file = TreeWalk.forPath(repository, path, walk.parseCommit(id).getTree())) {
                return file == null ? Optional.empty() : modeOf(file.getRawMode(0));
            } catch (IOException e) {
                throw new ReadFailure(e);
            } catch (InvalidObjectIdException | ArrayIndexOutOfBoundsException | ClassCastException e) {
                throw malformed(id, e);
            }
        }

        @Override
        public List<String> paths(String directory) {
            String prefix = directory.isEmpty() ? "" : directory + "/";
            List<String> paths = new ArrayList<>();
            ObjectId id = ObjectId.fromString(commitId);
            try (RevWalk walk = new RevWalk(repository); TreeWalk tree = new TreeWalk(repository)) {
                tree.addTree(walk.parseCommit(id).getTree());
                tree.setRecursive(true);
                while (tree.next()) {
                    if (tree.getPathString().startsWith(prefix)) {
                        paths.add(tree.getPathString());
                    }
                }
            } catch (IOException e) {
                throw new ReadFailure(e);
            } catch (InvalidObjectIdException | ArrayIndexOutOfBoundsException | ClassCastException e) {
                throw malformed(id, e);
            }
            return paths.stream().sorted().toList();
        }

        @Override
        public Map<String, String> tipBlobIds(String directory) {
            return files(directory, tree -> tree.getObjectId(0).name());
        }

        @Override
        public Map<String, String> blobIds(String directory) {
            return tipBlobIds(directory);
        }

        @Override
        public Map<String, GitTreeEdit.Mode> tipModes(String directory) {
            // every entry the walk lists is a file, neither a directory nor a gitlink, so it has a mode
            return files(directory, tree -> modeOf(tree.getRawMode(0)).orElseThrow());
        }

        @Override
        public Map<String, GitTreeEdit.Mode> modes(String directory) {
            return tipModes(directory);
        }

        /**
         * What one walk of the commit's trees reads of every file below a directory, by path in path order; a gitlink
         * is not listed.
         */
        private <V> Map<String, V> files(String directory, Function<TreeWalk, V> read) {
            Objects.requireNonNull(directory, "directory");
            String prefix = directory.isEmpty() ? "" : directory + "/";
            Map<String, V> files = new TreeMap<>();
            ObjectId id = ObjectId.fromString(commitId);
            try (RevWalk walk = new RevWalk(repository); TreeWalk tree = new TreeWalk(repository)) {
                tree.addTree(walk.parseCommit(id).getTree());
                tree.setRecursive(true);
                if (!directory.isEmpty()) {
                    // JGit 7.8.1 PathFilter.create matches the directory and every path below it
                    tree.setFilter(PathFilter.create(directory));
                }
                while (tree.next()) {
                    String path = tree.getPathString();
                    // JGit 7.8.1 FileMode.GITLINK: a submodule entry, a commit of another repository and no file
                    if (path.startsWith(prefix) && !FileMode.GITLINK.equals(tree.getRawMode(0))) {
                        files.put(path, read.apply(tree));
                    }
                }
            } catch (IOException e) {
                throw new ReadFailure(e);
            } catch (InvalidObjectIdException | ArrayIndexOutOfBoundsException | ClassCastException e) {
                throw malformed(id, e);
            }
            return Collections.unmodifiableMap(files);
        }
    }

    /**
     * The failure of a read that met an object the clone holds but JGit 7.8.1 cannot parse (checked against its source):
     * a tree or parent line of a commit that is no object id ({@link InvalidObjectIdException}), a commit that ends
     * within its header lines or a tree that ends inside an entry ({@link ArrayIndexOutOfBoundsException}), or a tree or
     * parent line naming an object the walk holds as another type ({@link ClassCastException}). It is the
     * {@link CorruptObjectException} that means, naming the commit the read started at, with the exception of JGit as
     * its cause, so no raw JGit exception leaves the reader. The store's own conversion is package-private to
     * {@code git-store}; this one is the reader's.
     *
     * @param commit the commit the read started at
     * @param cause  the exception of JGit
     * @return the failure
     */
    private static ReadFailure malformed(AnyObjectId commit, RuntimeException cause) {
        var corrupt = new CorruptObjectException(commit, "commit");
        // JGit 7.8.1 CorruptObjectException(AnyObjectId, String) sets no cause
        corrupt.initCause(cause);
        return new ReadFailure(corrupt);
    }

    /** An I/O failure while reading the clone; its message is unused, its cause names the kind of failure. */
    static final class ReadFailure extends RuntimeException {

        private static final long serialVersionUID = 1L;

        ReadFailure(IOException cause) {
            super(null, cause, false, false);
        }
    }
}
