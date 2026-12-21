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
import java.util.OptionalInt;
import java.util.OptionalLong;
import java.util.function.Function;
import java.util.function.Supplier;


import de.cuioss.git.document.core.RepositoryOperations.GitCommitInfo;
import org.eclipse.jgit.errors.CorruptObjectException;
import org.eclipse.jgit.errors.IncorrectObjectTypeException;
import org.eclipse.jgit.errors.InvalidObjectIdException;
import org.eclipse.jgit.errors.LargeObjectException;
import org.eclipse.jgit.errors.MissingObjectException;
import org.eclipse.jgit.lib.AnyObjectId;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectLoader;
import org.eclipse.jgit.lib.ObjectReader;
import org.eclipse.jgit.lib.ObjectStream;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.RefUpdate;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevObject;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.treewalk.TreeWalk;
import org.eclipse.jgit.treewalk.filter.AndTreeFilter;
import org.eclipse.jgit.treewalk.filter.PathFilter;
import org.eclipse.jgit.treewalk.filter.TreeFilter;
import org.jspecify.annotations.Nullable;

/**
 * Reads a repository without a working tree: the files of a commit, the history of a path and the paths changed
 * between two commits (GDR-CORE-9; checked against JGit 8.0.0).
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
 * {@link #changes(Repository, String, String)} are full commit ids, parsed as they are with JGit 8.0.0
 * {@code RevWalk.parseAny} and required to be commits.
 * <p>
 * A detail names the input field and the reason, never a path or content (GDR-NFR-3); a failure detail names the
 * exception class only.
 * <h2>The one reader of objects</h2>
 * The static members are the one read path of every module for a commit, an object, a blob and a path of a tree:
 * {@link #parseCommit}, {@link #parseAny}, {@link #parseRaw}, {@link #isMergedInto}, {@link #next},
 * {@link #author}, {@link #committer}, {@link #readBlob}, {@link #openBlob} (a blob as a stream),
 * {@link #findBlobSize} (a blob's size, its content unread), {@link #findMode}, {@link #findRawMode},
 * {@link #findObjectId}, {@link #findEntry} (raw mode and object id in one walk) and, for any other
 * walk, {@link #read}. Each takes the caller's {@link RevWalk} or {@link ObjectReader}, or the parsed
 * {@link RevCommit} whose identity it reads, so a walk over a reader of the caller's own keeps reading through it.
 * {@code JGitRepositoryOperations} reads its log, the two identities of every commit the log lists included, and
 * {@code readFile} through them as well. Reads that JGit makes
 * inside an API this class does not wrap stay outside it and keep their own documented mapping of
 * {@link LargeObjectException} to a result: the note blob and note map reads of {@code GitNotes}, the merge and the
 * walk of conflicting paths of {@code InCoreMerger}, the {@code GitTreeSource} of {@code InCoreWriter} and the
 * {@code DirCacheCheckout} of {@code JGitWorktreeOperations}.
 * <p>
 * JGit 8.0.0 (checked against the sources of {@code org.eclipse.jgit} 8.0.0.202612020050-r) reads a malformed object
 * unchecked. {@code RevCommit.parseCanonical}, which {@code RevWalk.parseCommit}, {@code RevWalk.parseAny},
 * {@code RevCommit.parse}, {@code RevWalk.next} and the walk of {@code RevWalk.isMergedInto} reach for every commit
 * they parse, raises {@link InvalidObjectIdException} for a tree or parent line that is no object id
 * ({@code MutableObjectId.fromString}), {@link ArrayIndexOutOfBoundsException} for a commit that ends within its
 * header lines (the read of {@code raw[ptr]}), and {@link ClassCastException} for a tree or parent line naming an
 * object the walk already holds as another type ({@code RevWalk.lookupTree} and {@code lookupCommit} cast the pooled
 * object unchecked). Its {@code CanonicalTreeParser} reads a tree that ends inside an entry past its end, with
 * {@link ArrayIndexOutOfBoundsException}. {@code RevWalk.getCachedBytes} raises {@link LargeObjectException} for a
 * commit or tag above 5 MiB that the object database streams, and {@code ObjectLoader.getBytes} for an object that
 * cannot be held in memory. {@code RawParseUtils.parsePersonIdent} hands the seconds of an identity line to
 * {@code Instant.ofEpochSecond}, which raises {@link DateTimeException} beyond the range of
 * {@link java.time.Instant}. One private conversion turns each of them into the checked
 * {@link CorruptObjectException} it means, naming the object, with the exception of JGit or the JDK as its cause
 * ({@link Throwable#initCause}: JGit 8.0.0 {@code CorruptObjectException(AnyObjectId, String)} sets none). A caller
 * reports the class of the converted exception only, never its message or the message of its cause (GDR-NFR-3).
 * Every other exception propagates.
 * <h2>The one walk</h2>
 * {@link #walk(Repository)} and {@link #walk(ObjectReader)} give the walk every module walks with. It reads every
 * commit from its object and never from a commit-graph file. JGit 8.0.0 (checked against the sources of
 * {@code org.eclipse.jgit} 8.0.0.202612020050-r) reads such a file while {@code core.commitGraph} is {@code true}
 * (default {@code false}): {@code RevWalk.createCommit} gives a commit the file lists its position in it, and
 * {@code RevCommit.parseHeaders} and {@code parseCanonical} then fill the tree, the parents and the commit time from
 * the file ({@code parseInGraph}) without parsing the commit object, {@code RevCommit.parse(RevWalk, byte[])}
 * included, and {@code parseHeaders} reads the object at all only when the walk retains bodies. Such a walk would
 * answer a commit that is missing, too large or malformed from the file, and would follow the parents the file names
 * instead of those the commit names. The walk of this class gives every commit the position {@code -1}, so none of
 * that applies to it. {@link #parseCommit}, {@link #parseAny}, {@link #parseRaw}, {@link #isMergedInto} and
 * {@link #next} refuse another walk with {@link IllegalArgumentException} when its reader has a commit-graph file in
 * use; without such a file any walk is read as before. The reader is asked at the time of the call
 * ({@code ObjectReader.getCommitGraph}); what another walk read from such a file before, JGit does not expose.
 * {@link #update(Repository, RefUpdate)} and {@link #delete(Repository, RefUpdate)} run a reference update on a walk of
 * this class, since {@code RefUpdate.update()} and {@code delete()} open one of JGit's own, and convert the unchecked
 * parse failures of the objects the update parses. Walks JGit opens inside a command or an operation that takes no
 * walk, such as those of a transport or {@code Repository.resolve}, stay outside it; {@code InCoreMerger} hands JGit's
 * merger the trees of a merge base it selects on a walk of this class, so that merger walks no commit.
 *
 * @since 0.1
 */
public final class RepositoryReader {

    /** What a read of a commit names in the exception it converts. */
    private static final String COMMIT = "commit";

    /** What a read of a tree names in the exception it converts. */
    private static final String TREE = "tree";

    /** What a read of a blob names in the exception it converts. */
    private static final String BLOB = "blob";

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

    /** The input field of the caller's object reader. */
    private static final String READER = "reader";

    /** The input field of the caller's walk. */
    private static final String WALK = "walk";

    /** What a read of an object of any type names in the exception it converts. */
    private static final String OBJECT = "object";
    private static final String UPDATE = "update";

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
     * A read of one or more objects that JGit may parse unchecked, run by
     * {@link #read(AnyObjectId, String, ObjectRead)}.
     *
     * @param <T> the result of the read
     * @since 0.1
     */
    @FunctionalInterface
    public interface ObjectRead<T extends @Nullable Object> {

        /**
         * Runs the read.
         *
         * @return its result
         * @throws IOException for a missing object or an I/O failure
         */
        T read() throws IOException;
    }

    /**
     * Runs a read of objects, a tree walk or a commit walk among them, with JGit's unchecked parse failures converted
     * into the {@link CorruptObjectException} they mean (see the class description), naming the object the read starts
     * at. Every other member of this class that reads an object runs its read the same way.
     *
     * @param <T>  the result of the read
     * @param id   the object the read starts at, which names the exception
     * @param type what the object is, for the message of the exception, such as {@code commit} or {@code tree}
     * @param read the read
     * @return the result of the read
     * @throws CorruptObjectException if JGit cannot parse an object of the read, with the JGit exception as its cause
     * @throws IOException            as the read, for a missing object or an I/O failure
     * @throws NullPointerException   if an argument is {@code null}
     */
    public static <T extends @Nullable Object> T read(AnyObjectId id, String type, ObjectRead<T> read)
            throws IOException {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(read, "read");
        try {
            return read.read();
        } catch (InvalidObjectIdException | ArrayIndexOutOfBoundsException | ClassCastException
                | LargeObjectException | DateTimeException e) {
            throw corrupt(id, type, e);
        }
    }

    /**
     * The one conversion: the {@link CorruptObjectException} of an object JGit could not parse, with the exception JGit
     * or the JDK raised as its cause. JGit 8.0.0 {@code CorruptObjectException(AnyObjectId, String)} sets no cause, so
     * it is set by {@link Throwable#initCause}.
     */
    private static CorruptObjectException corrupt(AnyObjectId id, String type, RuntimeException cause) {
        var corrupt = new CorruptObjectException(id, type);
        corrupt.initCause(cause);
        return corrupt;
    }

    /**
     * A walk that reads every commit from its object, never from a commit-graph file; it closes its reader when it is
     * closed. Every walk of the libraries is one of these (see the class description).
     *
     * @param repository the repository to walk
     * @return a new walk, to be closed by the caller
     * @throws NullPointerException if {@code repository} is {@code null}
     */
    public static RevWalk walk(Repository repository) {
        return new CommitObjectWalk(Objects.requireNonNull(repository, REPOSITORY));
    }

    /**
     * A walk over the caller's reader that reads every commit from its object, never from a commit-graph file. As
     * JGit's {@code RevWalk(ObjectReader)}, it leaves the reader open when it is closed.
     *
     * @param reader the caller's reader
     * @return a new walk, to be closed by the caller
     * @throws NullPointerException if {@code reader} is {@code null}
     */
    public static RevWalk walk(ObjectReader reader) {
        return new CommitObjectWalk(Objects.requireNonNull(reader, READER));
    }

    /**
     * Runs a reference update on a walk of the reader, so that the objects the update parses and its decision whether
     * the new commit descends from the old one are read from the commit objects. JGit 8.0.0 {@code RefUpdate.update()}
     * opens a {@code RevWalk} of its own, which answers a commit that a commit-graph file lists from that file, and
     * {@code RefUpdate.updateImpl} decides between {@code FAST_FORWARD} and {@code REJECTED} with
     * {@code RevWalk.isMergedInto} on it. As in {@code RefUpdate.update()}, the walk retains no bodies.
     * <p>
     * {@code RefUpdate.updateImpl} parses the new object ({@code safeParseNew}) and the one the reference stands on
     * ({@code safeParseOld}) with {@code RevWalk.parseAny}, the force flag notwithstanding, and catches only a missing
     * object. The walk of this member converts JGit's unchecked failure of each of those parses, and of the walk of
     * {@code isMergedInto}, into the {@link CorruptObjectException} of every other read of this class, naming the
     * object the parse or the walk starts at.
     *
     * @param repository the repository of the reference
     * @param update     the prepared update
     * @return the result of {@code RefUpdate.update(RevWalk)}
     * @throws CorruptObjectException if JGit cannot parse an object of the update, with the JGit exception as its cause
     * @throws IOException            as {@code RefUpdate.update(RevWalk)}
     * @throws NullPointerException   if an argument is {@code null}
     */
    public static RefUpdate.Result update(Repository repository, RefUpdate update) throws IOException {
        Objects.requireNonNull(update, UPDATE);
        try (RevWalk walk = new UpdateWalk(Objects.requireNonNull(repository, REPOSITORY))) {
            walk.setRetainBody(false);
            return update.update(walk);
        }
    }

    /**
     * Deletes a reference on a walk of the reader, as {@link #update(Repository, RefUpdate)} updates one: JGit 8.0.0
     * {@code RefUpdate.delete()} opens a {@code RevWalk} of its own, with which it parses the object the reference
     * stands on. A reference at an object JGit cannot parse is not deleted: the parse is the
     * {@link CorruptObjectException} of {@link #update(Repository, RefUpdate)}.
     *
     * @param repository the repository of the reference
     * @param update     the prepared deletion
     * @return the result of {@code RefUpdate.delete(RevWalk)}
     * @throws CorruptObjectException if JGit cannot parse the object the reference stands on, with the JGit exception
     *                                as its cause
     * @throws IOException            as {@code RefUpdate.delete(RevWalk)}
     * @throws NullPointerException   if an argument is {@code null}
     */
    public static RefUpdate.Result delete(Repository repository, RefUpdate update) throws IOException {
        Objects.requireNonNull(update, UPDATE);
        try (RevWalk walk = new UpdateWalk(Objects.requireNonNull(repository, REPOSITORY))) {
            walk.setRetainBody(false);
            return update.delete(walk);
        }
    }

    /**
     * The walk of {@link #walk(Repository)} and {@link #walk(ObjectReader)}. JGit 8.0.0 creates every commit of a walk
     * through {@code RevWalk.createCommit(AnyObjectId, int)}, with the commit's position in the commit-graph file or
     * {@code -1}, and {@code RevCommit.parseHeaders} and {@code parseCanonical} read a commit with a position from the
     * file; this walk gives every commit the position {@code -1}.
     */
    private static class CommitObjectWalk extends RevWalk {

        /** The position JGit gives a commit the commit-graph file does not list. */
        private static final int NOT_IN_GRAPH = -1;

        CommitObjectWalk(Repository repository) {
            super(repository);
        }

        CommitObjectWalk(ObjectReader reader) {
            super(reader);
        }

        @Override
        protected RevCommit createCommit(AnyObjectId id, int graphPos) {
            return super.createCommit(id, NOT_IN_GRAPH);
        }
    }

    /**
     * The walk {@link #update(Repository, RefUpdate)} and {@link #delete(Repository, RefUpdate)} hand to JGit's
     * {@code RefUpdate}. JGit 8.0.0 {@code RefUpdate.updateImpl} reaches the walk through {@code RevWalk.parseAny}
     * ({@code safeParseNew}, {@code safeParseOld}) and {@code RevWalk.isMergedInto} only, so these two run through
     * {@link #read} here, where no caller can wrap them.
     */
    private static final class UpdateWalk extends CommitObjectWalk {

        UpdateWalk(Repository repository) {
            super(repository);
        }

        @Override
        public RevObject parseAny(AnyObjectId id) throws IOException {
            return read(id, OBJECT, () -> super.parseAny(id));
        }

        @Override
        public boolean isMergedInto(RevCommit base, RevCommit tip) throws IOException {
            return read(tip, COMMIT, () -> super.isMergedInto(base, tip));
        }
    }

    /**
     * Refuses a walk that would answer a commit from a commit-graph file: one not made by {@link #walk(Repository)} or
     * {@link #walk(ObjectReader)} whose reader has such a file in use. JGit 8.0.0 {@code ObjectReader.getCommitGraph}
     * declares {@link IOException} for the read of the file.
     */
    private static RevWalk fromObjects(RevWalk walk) throws IOException {
        Objects.requireNonNull(walk, WALK);
        if (!(walk instanceof CommitObjectWalk)) {
            ObjectReader reader = walk.getObjectReader();
            if (reader != null && reader.getCommitGraph().isPresent()) {
                throw new IllegalArgumentException(
                        "walk: reads commits through a commit-graph file; use RepositoryReader.walk");
            }
        }
        return walk;
    }

    /**
     * Parses a commit, an annotated tag peeled to its commit, as JGit 8.0.0 {@code RevWalk.parseCommit} does.
     *
     * @param walk the caller's walk, which keeps the commit in its pool
     * @param id   the commit or the tag
     * @return the parsed commit
     * @throws CorruptObjectException if JGit cannot parse a commit on the way, with the JGit exception as its cause
     * @throws IOException            as {@code RevWalk.parseCommit}: a missing object
     *                                ({@link org.eclipse.jgit.errors.MissingObjectException}), one that is no commit
     *                                ({@link org.eclipse.jgit.errors.IncorrectObjectTypeException}) or an I/O failure
     * @throws NullPointerException   if an argument is {@code null}
     * @throws IllegalArgumentException if the walk reads commits through a commit-graph file (see {@link #walk(Repository)})
     */
    public static RevCommit parseCommit(RevWalk walk, AnyObjectId id) throws IOException {
        fromObjects(walk);
        return read(id, COMMIT, () -> walk.parseCommit(id));
    }

    /**
     * Parses an object of any type as it is, a tag not peeled, as JGit 8.0.0 {@code RevWalk.parseAny} does.
     *
     * @param walk the caller's walk
     * @param id   the object
     * @return the parsed object
     * @throws CorruptObjectException if JGit cannot parse the object, with the JGit exception as its cause
     * @throws IOException            as {@code RevWalk.parseAny}: a missing object or an I/O failure
     * @throws NullPointerException   if an argument is {@code null}
     * @throws IllegalArgumentException if the walk reads commits through a commit-graph file (see {@link #walk(Repository)})
     */
    public static RevObject parseAny(RevWalk walk, AnyObjectId id) throws IOException {
        fromObjects(walk);
        return read(id, OBJECT, () -> walk.parseAny(id));
    }

    /**
     * Parses the raw bytes of a commit the caller already read, as JGit 8.0.0 {@code RevCommit.parse(RevWalk, byte[])}
     * does.
     *
     * @param walk the caller's walk, whose pool keeps the commit and its parents
     * @param id   the id of the commit, which names the exception
     * @param raw  the raw commit
     * @return the parsed commit
     * @throws CorruptObjectException if JGit cannot parse the commit, with the JGit exception as its cause
     * @throws IOException            as {@code RevCommit.parse}, which declares it
     * @throws NullPointerException   if an argument is {@code null}
     * @throws IllegalArgumentException if the walk reads commits through a commit-graph file (see {@link #walk(Repository)})
     */
    public static RevCommit parseRaw(RevWalk walk, AnyObjectId id, byte[] raw) throws IOException {
        fromObjects(walk);
        Objects.requireNonNull(raw, "raw");
        return read(id, COMMIT, () -> RevCommit.parse(walk, raw));
    }

    /**
     * Tells whether a commit is reachable from a tip, the tip itself included, as JGit 8.0.0
     * {@code RevWalk.isMergedInto} does; it parses every commit it walks.
     *
     * @param walk the caller's walk, reset by the call
     * @param base the commit looked for
     * @param tip  the tip the walk starts at, which names the exception
     * @return whether {@code base} is {@code tip} or reachable from it
     * @throws CorruptObjectException if JGit cannot parse a commit of the walk, with the JGit exception as its cause
     * @throws IOException            as {@code RevWalk.isMergedInto}: a missing object or an I/O failure
     * @throws NullPointerException   if an argument is {@code null}
     * @throws IllegalArgumentException if the walk reads commits through a commit-graph file (see {@link #walk(Repository)})
     */
    public static boolean isMergedInto(RevWalk walk, RevCommit base, RevCommit tip) throws IOException {
        fromObjects(walk);
        Objects.requireNonNull(base, "base");
        return read(tip, COMMIT, () -> walk.isMergedInto(base, tip));
    }

    /**
     * The next commit of a walk the caller started, as JGit 8.0.0 {@code RevWalk.next} gives it; it parses every
     * commit it reaches and, unlike the walk's iterator, reads no commit ahead.
     *
     * @param walk  the caller's walk, with its start commits marked
     * @param start the commit the walk was started at, which names the exception
     * @return the next commit, or empty when the walk is done
     * @throws CorruptObjectException if JGit cannot parse a commit of the walk, with the JGit exception as its cause
     * @throws IOException            as {@code RevWalk.next}: a missing object or an I/O failure
     * @throws NullPointerException   if an argument is {@code null}
     * @throws IllegalArgumentException if the walk reads commits through a commit-graph file (see {@link #walk(Repository)})
     */
    public static Optional<RevCommit> next(RevWalk walk, AnyObjectId start) throws IOException {
        fromObjects(walk);
        return read(start, COMMIT, () -> Optional.ofNullable(walk.next()));
    }

    /**
     * The author of a parsed commit.
     * <p>
     * JGit 8.0.0 {@code RevCommit.getAuthorIdent} returns {@code null} for a missing author line and for one
     * {@code RawParseUtils.parsePersonIdent} cannot read as an identity, and that parse passes the seconds of the line
     * to {@code Instant.ofEpochSecond}, which throws {@link DateTimeException} for a value outside the range of
     * {@link java.time.Instant}; an invalid zone offset is read as UTC and raises nothing.
     *
     * @param commit the commit, with its headers parsed
     * @return its author
     * @throws CorruptObjectException if the commit has no author line JGit can read, or one whose time lies outside the
     *                                range of {@link java.time.Instant}, then with the {@link DateTimeException} as its
     *                                cause
     * @throws NullPointerException   if {@code commit} is {@code null}
     */
    public static PersonIdent author(RevCommit commit) throws CorruptObjectException {
        Objects.requireNonNull(commit, COMMIT);
        return identity(commit, "author", commit::getAuthorIdent);
    }

    /**
     * The committer of a parsed commit.
     * <p>
     * JGit 8.0.0 {@code RevCommit.getCommitterIdent} returns {@code null} for a missing or malformed committer line,
     * and {@code RawParseUtils.parsePersonIdent} passes the seconds of the line to {@code Instant.ofEpochSecond}, which
     * throws {@link DateTimeException} for a value outside the range of {@link java.time.Instant}; an invalid zone
     * offset is read as UTC and raises nothing.
     *
     * @param commit the commit, with its headers parsed
     * @return its committer
     * @throws CorruptObjectException if the commit has no committer line JGit can read, or one whose time lies outside
     *                                the range of {@link java.time.Instant}, then with the {@link DateTimeException} as
     *                                its cause
     * @throws NullPointerException   if {@code commit} is {@code null}
     */
    public static PersonIdent committer(RevCommit commit) throws CorruptObjectException {
        Objects.requireNonNull(commit, COMMIT);
        return identity(commit, "committer", commit::getCommitterIdent);
    }

    /**
     * The one read of an identity line: an absent identity and a {@link DateTimeException} of its parse are the
     * {@link CorruptObjectException} of the commit, naming the line.
     */
    private static PersonIdent identity(RevCommit commit, String line, Supplier<@Nullable PersonIdent> parse)
            throws CorruptObjectException {
        PersonIdent identity;
        try {
            identity = parse.get();
        } catch (DateTimeException e) {
            throw corrupt(commit, line, e);
        }
        if (identity == null) {
            throw new CorruptObjectException(commit, line);
        }
        return identity;
    }

    /**
     * Reads a blob of at most a limit.
     * <p>
     * The size is asked first, through {@code ObjectReader.getObjectSize(blob, Constants.OBJ_BLOB)}, and the blob is
     * opened only when it lies within the limit, so a blob above the limit is never opened. Checked against JGit 8.0.0
     * (the sources of {@code org.eclipse.jgit} 8.0.0.202612020050-r): {@code ObjectReader.open} of a loose object below
     * the stream file threshold inflates it whole ({@code UnpackedObject.open}) before it returns, while
     * {@code getObjectSize} of the reader of a repository on disk ({@code WindowCursor}) reads the header of a loose
     * object only and that of an in-memory repository ({@code DfsReader}) the pack. A {@link LargeObjectException} JGit
     * still raises past that check, for an object it cannot hold in memory, is converted into
     * {@link CorruptObjectException}.
     * <p>
     * Neither {@code WindowCursor.getObjectSize} nor {@code DfsReader.getObjectSize} of JGit 8.0.0 checks the type of
     * the object; only {@code open} does. An object that is no blob is therefore
     * {@link org.eclipse.jgit.errors.IncorrectObjectTypeException} when it lies within the limit, and empty, like a
     * blob, when it is larger than the limit.
     *
     * @param reader the caller's reader
     * @param blob   the blob
     * @param limit  the most bytes read
     * @return the content, or empty when the object is larger than {@code limit} bytes
     * @throws CorruptObjectException   if JGit cannot read the blob in one piece, with the
     *                                  {@link LargeObjectException} as its cause
     * @throws IOException              as {@code ObjectReader.getObjectSize} and {@code ObjectReader.open}: a missing
     *                                  object ({@link org.eclipse.jgit.errors.MissingObjectException}), one within the
     *                                  limit that is no blob ({@link org.eclipse.jgit.errors.IncorrectObjectTypeException})
     *                                  or an I/O failure
     * @throws IllegalArgumentException if {@code limit} is negative
     * @throws NullPointerException     if an argument is {@code null}
     */
    public static Optional<byte[]> readBlob(ObjectReader reader, AnyObjectId blob, int limit) throws IOException {
        Objects.requireNonNull(reader, READER);
        if (limit < 0) {
            throw new IllegalArgumentException("limit must not be negative");
        }
        return read(blob, BLOB, () -> {
            if (reader.getObjectSize(blob, Constants.OBJ_BLOB) > limit) {
                return Optional.empty();
            }
            ObjectLoader loader = reader.open(blob, Constants.OBJ_BLOB);
            return Optional.of(loader.getBytes(limit));
        });
    }

    /**
     * Opens a blob of at most a limit as a stream, for a read that must not hold the blob in memory (GDR-CORE-16).
     * <p>
     * The size is asked first, as {@link #readBlob(ObjectReader, AnyObjectId, int)} asks it, and a blob above the limit
     * is never opened. Otherwise the blob is opened with the stream-file threshold of the caller's reader lowered to
     * {@code streamFileThreshold} for that one open and restored before the method returns; no process-wide setting,
     * such as JGit's {@code WindowCacheConfig}, is touched. Checked against JGit 8.0.0 (the sources of
     * {@code org.eclipse.jgit} 8.0.0.202612020050-r): the representation is chosen inside {@code ObjectReader.open},
     * from the threshold of the reader it is called on ({@code UnpackedObject.open} for a loose object,
     * {@code Pack.load} and {@code DfsPackFile.load} for a packed one), so a loose object or a whole packed object of at
     * least the threshold is a streaming loader ({@code LargeObject}, {@code LargePackedWholeObject}) and its stream
     * reads the object piece by piece. A deltified packed object is rebuilt in memory by JGit 8.0.0 {@code Pack.load}
     * whatever the threshold. An object below the threshold is held whole, at most the threshold in size.
     * <p>
     * The caller closes the returned stream. An exception JGit raises while the caller reads it surfaces as an
     * {@link IOException} of the stream, outside {@link #read(AnyObjectId, String, ObjectRead)}.
     *
     * @param reader              the caller's reader
     * @param blob                the blob
     * @param limit               the largest blob opened, in bytes
     * @param streamFileThreshold the stream-file threshold of the open, in bytes; a higher threshold the reader holds
     *                            is lowered to it, a lower one is kept
     * @return the open stream, whose {@code getSize()} is the size of the blob, or empty when the object is larger
     *         than {@code limit} bytes
     * @throws CorruptObjectException   if JGit cannot open the blob, with the {@link LargeObjectException} or the parse
     *                                  failure as its cause
     * @throws IOException              as {@code ObjectReader.getObjectSize} and {@code ObjectReader.open}: a missing
     *                                  object ({@link org.eclipse.jgit.errors.MissingObjectException}), one within the
     *                                  limit that is no blob ({@link org.eclipse.jgit.errors.IncorrectObjectTypeException})
     *                                  or an I/O failure
     * @throws IllegalArgumentException if {@code limit} or {@code streamFileThreshold} is negative
     * @throws NullPointerException     if an argument is {@code null}
     */
    public static Optional<ObjectStream> openBlob(ObjectReader reader, AnyObjectId blob, long limit,
            int streamFileThreshold) throws IOException {
        Objects.requireNonNull(reader, READER);
        if (limit < 0) {
            throw new IllegalArgumentException("limit must not be negative");
        }
        if (streamFileThreshold < 0) {
            throw new IllegalArgumentException("streamFileThreshold must not be negative");
        }
        return read(blob, BLOB, () -> {
            if (reader.getObjectSize(blob, Constants.OBJ_BLOB) > limit) {
                return Optional.empty();
            }
            return Optional.of(withThreshold(reader, streamFileThreshold,
                    () -> reader.open(blob, Constants.OBJ_BLOB).openStream()));
        });
    }

    /**
     * Finds the size of a blob without reading its content, for a tree entry that references the blob as it is.
     * <p>
     * The object is opened with the stream-file threshold of the caller's reader lowered to 0 for that one open, so
     * JGit 8.0.0 reads only the header of a loose or a whole packed object to learn its type (see
     * {@link #openBlob(ObjectReader, AnyObjectId, long, int)}); the threshold is restored before the method returns. A
     * deltified packed object is rebuilt in memory by JGit 8.0.0 {@code Pack.load} for that check. The size is then
     * asked through {@code ObjectReader.getObjectSize}.
     *
     * @param reader the caller's reader
     * @param blob   the blob
     * @return the size of the blob in bytes, or empty when the repository holds no object under the id or one that is
     *         no blob
     * @throws CorruptObjectException if JGit cannot open the object, with the JGit exception as its cause
     * @throws IOException            as {@code ObjectReader.open}: an I/O failure
     * @throws NullPointerException   if an argument is {@code null}
     */
    public static OptionalLong findBlobSize(ObjectReader reader, AnyObjectId blob) throws IOException {
        Objects.requireNonNull(reader, READER);
        return read(blob, BLOB, () -> {
            try {
                withThreshold(reader, 0, () -> reader.open(blob, Constants.OBJ_BLOB));
                return OptionalLong.of(reader.getObjectSize(blob, Constants.OBJ_BLOB));
            } catch (MissingObjectException | IncorrectObjectTypeException _) {
                return OptionalLong.empty();
            }
        });
    }

    /** Runs a read with the stream-file threshold of the reader lowered to at most a value, restored afterwards. */
    private static <T> T withThreshold(ObjectReader reader, int threshold, ObjectRead<T> read) throws IOException {
        int held = reader.getStreamFileThreshold();
        reader.setStreamFileThreshold(Math.min(held, threshold));
        try {
            return read.read();
        } finally {
            reader.setStreamFileThreshold(held);
        }
    }

    /**
     * Finds the file mode of the entry at a path of a tree, through one JGit 8.0.0 {@code TreeWalk.forPath}, which
     * returns {@code null} for a path the tree does not hold; the walk is closed before the mode is returned.
     * <p>
     * JGit 8.0.0 {@code CanonicalTreeParser} reads the object id of an entry only when it is asked for, so the mode of
     * an entry whose name and mode are whole and whose object id is cut off is returned; only
     * {@link #findObjectId(ObjectReader, String, AnyObjectId)} reads that id and converts its failure.
     *
     * @param reader the caller's reader
     * @param path   the repository-relative path
     * @param tree   the tree
     * @return the mode of the entry, as {@code TreeWalk.getFileMode(0)} of JGit 8.0.0 gives it (compare it with the
     *         constants of {@link FileMode}), or empty when the tree holds nothing at the path
     * @throws CorruptObjectException   if JGit cannot parse a tree on the way, with the JGit exception as its cause
     * @throws IOException              as {@code TreeWalk.forPath}: a missing tree or an I/O failure
     * @throws IllegalArgumentException as {@code TreeWalk.forPath}, for an empty path
     * @throws NullPointerException     if an argument is {@code null}
     */
    public static Optional<FileMode> findMode(ObjectReader reader, String path, AnyObjectId tree) throws IOException {
        return findAt(reader, path, tree, walk -> walk.getFileMode(0));
    }

    /**
     * Finds the raw mode of the entry at a path of a tree, through one JGit 8.0.0 {@code TreeWalk.forPath}, which
     * returns {@code null} for a path the tree does not hold; the walk is closed before the mode is returned.
     * <p>
     * Unlike {@link #findMode(ObjectReader, String, AnyObjectId)}, whose {@link FileMode} is canonical and so tells
     * apart a regular from an executable file only, the raw mode keeps every bit the tree entry holds, such as the
     * {@code 100666} of a regular file whose permission bits differ from {@code 100644}: a comparison of two entries by
     * their mode compares it. As for {@code findMode}, JGit 8.0.0 {@code CanonicalTreeParser} reads the object id of an
     * entry only when it is asked for, so the raw mode of an entry whose name and mode are whole and whose object id is
     * cut off is returned.
     *
     * @param reader the caller's reader
     * @param path   the repository-relative path
     * @param tree   the tree
     * @return the raw mode of the entry, as {@code TreeWalk.getRawMode(0)} of JGit 8.0.0 gives it, or empty when the
     *         tree holds nothing at the path
     * @throws CorruptObjectException   if JGit cannot parse a tree on the way, with the JGit exception as its cause
     * @throws IOException              as {@code TreeWalk.forPath}: a missing tree or an I/O failure
     * @throws IllegalArgumentException as {@code TreeWalk.forPath}, for an empty path
     * @throws NullPointerException     if an argument is {@code null}
     */
    public static OptionalInt findRawMode(ObjectReader reader, String path, AnyObjectId tree) throws IOException {
        Optional<Integer> rawMode = findAt(reader, path, tree, walk -> walk.getRawMode(0));
        return rawMode.map(OptionalInt::of).orElseGet(OptionalInt::empty);
    }

    /**
     * Finds the object id of the entry at a path of a tree, through one JGit 8.0.0 {@code TreeWalk.forPath}, which
     * returns {@code null} for a path the tree does not hold; the walk is closed before the id is returned.
     *
     * @param reader the caller's reader
     * @param path   the repository-relative path
     * @param tree   the tree
     * @return the id of the object the entry names (a blob, a tree or, for a gitlink, a commit of another repository),
     *         or empty when the tree holds nothing at the path
     * @throws CorruptObjectException   if JGit cannot parse a tree on the way, with the JGit exception as its cause
     * @throws IOException              as {@code TreeWalk.forPath}: a missing tree or an I/O failure
     * @throws IllegalArgumentException as {@code TreeWalk.forPath}, for an empty path
     * @throws NullPointerException     if an argument is {@code null}
     */
    public static Optional<ObjectId> findObjectId(ObjectReader reader, String path, AnyObjectId tree)
            throws IOException {
        return findAt(reader, path, tree, walk -> walk.getObjectId(0));
    }

    /**
     * The entry at a path of a tree, read in one walk by {@link #findEntry(ObjectReader, String, AnyObjectId)}.
     *
     * @param rawMode  the raw mode of the entry, as {@code TreeWalk.getRawMode(0)} of JGit 8.0.0 gives it (compare it
     *                 with the constants of {@link FileMode})
     * @param objectId the id of the object the entry names (a blob, a tree or, for a gitlink, a commit of another
     *                 repository)
     * @since 0.1
     */
    public record PathEntry(int rawMode, ObjectId objectId) {

        /**
         * Checks the components.
         *
         * @param rawMode  the raw mode
         * @param objectId the object id
         * @throws NullPointerException if {@code objectId} is {@code null}
         */
        public PathEntry {
            Objects.requireNonNull(objectId, "objectId");
        }
    }

    /**
     * Finds the raw mode and the object id of the entry at a path of a tree, through one JGit 8.0.0
     * {@code TreeWalk.forPath}, which returns {@code null} for a path the tree does not hold; the walk is closed before
     * the entry is returned. It is the lookup of {@link #findRawMode(ObjectReader, String, AnyObjectId)} and
     * {@link #findObjectId(ObjectReader, String, AnyObjectId)} in one walk, for a caller that reads both of a path.
     * <p>
     * Unlike {@code findRawMode}, it reads the object id of every entry it finds, so an entry whose name and mode are
     * whole and whose object id is cut off is a {@link CorruptObjectException}, as for {@code findObjectId}.
     *
     * @param reader the caller's reader
     * @param path   the repository-relative path
     * @param tree   the tree
     * @return the raw mode and the object id of the entry, or empty when the tree holds nothing at the path
     * @throws CorruptObjectException   if JGit cannot parse a tree on the way, with the JGit exception as its cause
     * @throws IOException              as {@code TreeWalk.forPath}: a missing tree or an I/O failure
     * @throws IllegalArgumentException as {@code TreeWalk.forPath}, for an empty path
     * @throws NullPointerException     if an argument is {@code null}
     */
    public static Optional<PathEntry> findEntry(ObjectReader reader, String path, AnyObjectId tree)
            throws IOException {
        return findAt(reader, path, tree, walk -> new PathEntry(walk.getRawMode(0), walk.getObjectId(0)));
    }

    /**
     * The one lookup of a path: runs {@code TreeWalk.forPath} through the conversion of the class description and
     * takes a value of the entry it stands on.
     */
    private static <T> Optional<T> findAt(ObjectReader reader, String path, AnyObjectId tree,
            Function<TreeWalk, T> value) throws IOException {
        Objects.requireNonNull(reader, READER);
        Objects.requireNonNull(path, PATH);
        Objects.requireNonNull(tree, TREE);
        return read(tree, TREE, () -> {
            TreeWalk found = TreeWalk.forPath(reader, path, tree);
            if (found == null) {
                return Optional.empty();
            }
            try (found) {
                return Optional.of(value.apply(found));
            }
        });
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
     * <li>{@link GitOutcome#FAILED}: an I/O failure, or a commit or tree JGit cannot parse (see the class
     * description), then with the detail {@code CorruptObjectException}; the detail names the exception class.</li>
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
        try (RevWalk walk = walk(repository)) {
            GitResult<ObjectId> resolved = JGitRepositoryOperations.resolveRevision(repository, revision, REVISION);
            if (!resolved.isOk()) {
                return JGitRepositoryOperations.withoutValue(resolved);
            }
            RevCommit commit = parseCommit(walk, Objects.requireNonNull(resolved.value()));
            List<SnapshotFile> files = read(commit.getTree(), TREE, () -> files(repository, commit));
            return GitResult.ok(new Snapshot(commit.name(), commit.getTree().name(), files));
        } catch (IOException e) {
            return JGitRepositoryOperations.failure(e);
        }
    }

    /** Every regular and executable file of a commit's tree, recursively, in the tree's order. */
    private static List<SnapshotFile> files(Repository repository, RevCommit commit) throws IOException {
        List<SnapshotFile> files = new ArrayList<>();
        try (TreeWalk tree = new TreeWalk(repository)) {
            tree.addTree(commit.getTree());
            tree.setRecursive(true);
            while (tree.next()) {
                fileKind(tree.getFileMode(0)).ifPresent(kind -> files.add(
                        new SnapshotFile(tree.getPathString(), kind, tree.getObjectId(0).name())));
            }
        }
        return files;
    }

    /**
     * Reads the commits that changed a path, newest first.
     * <p>
     * The walk starts at the revision's commit and visits its whole ancestry, with no tree filter on the
     * {@code RevWalk}, and keeps a commit whose tree differs at the path from the tree of at least one of its parents,
     * compared per parent by a {@code TreeWalk} with {@code PathFilter} and {@code TreeFilter.ANY_DIFF} (JGit 8.0.0); a
     * root commit that holds the path counts as a change, and a merge that equals every parent at the path does not. A
     * merge that equals one parent at the path and differs from another is kept: a {@code RevWalk} tree filter would
     * drop it, because JGit 8.0.0 {@code TreeRevFilter} follows only the parent the merge equals. The path names a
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
     * Once the revision is resolved, every commit and tree the walk reads, the resolved commit itself included, is read
     * through the conversion of the class description, and a commit the history returns is described with both
     * identities read through {@link #author(RevCommit)} and {@link #committer(RevCommit)}: a missing or malformed
     * author or committer line, or one whose time lies outside the range of {@link java.time.Instant}, is a
     * {@link CorruptObjectException}. Each case is returned as {@link GitOutcome#FAILED} with the
     * detail {@code CorruptObjectException}, the simple name of {@link CorruptObjectException}. The resolution of the
     * revision, which {@link #snapshot(Repository, String)} and {@code log} share, parses the selected object through
     * the same conversion, so an unparseable commit or tag the revision names is {@link GitOutcome#FAILED} as well.
     * Every other unchecked exception propagates.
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
        try (RevWalk walk = walk(repository)) {
            GitResult<ObjectId> start = JGitRepositoryOperations.resolveRevision(repository, revision, REVISION);
            if (!start.isOk()) {
                return JGitRepositoryOperations.withoutValue(start);
            }
            ObjectId startId = Objects.requireNonNull(start.value());
            return GitResult.ok(read(startId, COMMIT,
                    () -> walkHistory(walk, startId, PathFilter.create(path), Math.max(1, maxCount))));
        } catch (IOException e) {
            return JGitRepositoryOperations.failure(e);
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
        // no tree filter on the walk: JGit 8.0.0 TreeRevFilter drops a merge that equals one parent at the path,
        // so the walk visits the whole ancestry and changesPath decides per commit
        walk.markStart(parseCommit(walk, startId));
        List<GitCommitInfo> commits = new ArrayList<>();
        // RevWalk.next() rather than the iterator, which fetches one commit ahead and wraps an IOException in the
        // unchecked RevWalkException
        while (commits.size() < limit) {
            Optional<RevCommit> next = next(walk, startId);
            if (next.isEmpty()) {
                break;
            }
            RevCommit commit = next.get();
            if (changesPath(walk, commit, filter)) {
                // toInfo reads both identities through author and committer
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
     * 8.0.0), path by path and without rename detection: a path in the newer commit only is {@link ChangeType#ADDED},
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
     * <li>{@link GitOutcome#FAILED}: an I/O failure, or a commit or tree JGit cannot parse (see the class
     * description), then with the detail {@code CorruptObjectException}; the detail names the exception class.</li>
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
        try (RevWalk walk = walk(repository)) {
            Optional<RevCommit> fromCommit = JGitRepositoryOperations.parseCommit(walk, from);
            if (fromCommit.isEmpty()) {
                return GitResult.of(GitOutcome.NOT_FOUND, FROM + ": not found");
            }
            Optional<RevCommit> toCommit = JGitRepositoryOperations.parseCommit(walk, to);
            if (toCommit.isEmpty()) {
                return GitResult.of(GitOutcome.NOT_FOUND, TO + ": not found");
            }
            RevCommit older = fromCommit.get();
            RevCommit newer = toCommit.get();
            return GitResult.ok(read(newer, TREE, () -> changedPaths(repository, older, newer)));
        } catch (IOException e) {
            return JGitRepositoryOperations.failure(e);
        }
    }

    /** Every path whose entry differs between the trees of two commits, recursively, in the trees' order. */
    private static List<PathChange> changedPaths(Repository repository, RevCommit older, RevCommit newer)
            throws IOException {
        List<PathChange> changes = new ArrayList<>();
        try (TreeWalk tree = new TreeWalk(repository)) {
            tree.addTree(older.getTree());
            tree.addTree(newer.getTree());
            tree.setRecursive(true);
            tree.setFilter(TreeFilter.ANY_DIFF);
            while (tree.next()) {
                changes.add(new PathChange(tree.getPathString(), changeType(tree.getRawMode(0), tree.getRawMode(1))));
            }
        }
        return List.copyOf(changes);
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
