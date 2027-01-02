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
import java.nio.ByteBuffer;
import java.time.DateTimeException;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.OptionalLong;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;


import de.cuioss.git.document.core.RepositoryOperations.GitCommitInfo;
import de.cuioss.git.document.core.RepositoryOperations.Identity;
import org.eclipse.jgit.api.errors.JGitInternalException;
import org.eclipse.jgit.blame.BlameGenerator;
import org.eclipse.jgit.blame.BlameResult;
import org.eclipse.jgit.diff.DiffEntry;
import org.eclipse.jgit.diff.RawText;
import org.eclipse.jgit.diff.RenameDetector;
import org.eclipse.jgit.dircache.DirCache;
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
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.RefDatabase;
import org.eclipse.jgit.lib.RefUpdate;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevObject;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.revwalk.filter.RevFilter;
import org.eclipse.jgit.treewalk.TreeWalk;
import org.eclipse.jgit.treewalk.filter.AndTreeFilter;
import org.eclipse.jgit.treewalk.filter.PathFilter;
import org.eclipse.jgit.treewalk.filter.TreeFilter;
import org.eclipse.jgit.util.RawParseUtils;
import org.jspecify.annotations.Nullable;

/**
 * Reads a repository without a working tree: the entries of a commit, the history of a path, the paths changed
 * between two commits (GDR-CORE-9), the merge base of two revisions (GDR-CORE-17) and the commit that last changed each
 * line of a file (GDR-CORE-18); checked against JGit 8.0.0.
 * <p>
 * The reader takes a JGit {@link Repository}, so it reads an in-memory repository as well as one on disk, and changes
 * nothing: it writes no object and no reference.
 * <p>
 * A revision of {@link #snapshot(Repository, String)}, {@link #history(Repository, String, String, int)},
 * {@link #mergeBase(Repository, String, String)} and {@link #blame(Repository, String, String, LineRange)} is a
 * reference, by its short or full name, or a full commit id, resolved exactly as
 * {@link RepositoryOperations#log(java.nio.file.Path, String, int)} resolves it, through the one resolution they
 * share ({@code JGitRepositoryOperations.resolveRevision}): an ambiguous revision is {@link GitOutcome#AMBIGUOUS}, an
 * abbreviated commit id or a revision expression {@link GitOutcome#NOT_FOUND}, a full commit id that reaches another
 * commit {@link GitOutcome#IDENTITY_MISMATCH}, and an annotated tag is peeled to its commit. The commits of
 * {@link #changes(Repository, String, String)} are full commit ids, parsed as they are with JGit 8.0.0
 * {@code RevWalk.parseAny} and required to be commits.
 * <p>
 * A path of {@link #history(Repository, String, String, int)} and {@link #blame(Repository, String, String, LineRange)}
 * and the path prefix of {@link #snapshot(Repository, String, String)} follow one rule: a repository-relative path with
 * {@code /} between its segments, not blank, neither starting nor ending with {@code /}, without an empty,
 * {@code .} or {@code ..} segment and without a NUL or an unpaired surrogate. A path outside the rule is
 * {@link GitOutcome#NOT_FOUND} with a detail that names the field and {@code not a valid path}.
 * <p>
 * A detail names the input field and the reason, never a path or content (GDR-NFR-3); a failure detail names the
 * exception class only.
 * <h2>The one reader of objects</h2>
 * The static members are the one read path of every module for a commit, an object, a blob and a path of a tree:
 * {@link #parseCommit}, {@link #parseAny}, {@link #parseRaw}, {@link #isMergedInto}, {@link #next},
 * {@link #mergeBases} (the one merge-base walk),
 * {@link #author}, {@link #committer}, {@link #readBlob}, {@link #openBlob} (a blob as a stream),
 * {@link #findBlobSize} (a blob's size, its content unread), {@link #findMode}, {@link #findRawMode},
 * {@link #findObjectId}, {@link #findEntry} (raw mode and object id in one walk), {@link #findEntries} (the entries at
 * a set of paths, byte for byte), {@link #treeWalk(ObjectReader)} (the one walk over trees, which ends above the bound
 * of a tree, {@link TreeBound}) and, for any other
 * walk, {@link #read}. Each takes the caller's {@link RevWalk} or {@link ObjectReader}, or the parsed
 * {@link RevCommit} whose identity it reads, so a walk over a reader of the caller's own keeps reading through it.
 * {@code JGitRepositoryOperations} reads its log, the two identities of every commit the log lists included, and
 * {@code readFile} through them as well. Reads that JGit makes
 * inside an API this class does not wrap stay outside it and keep their own documented mapping of
 * {@link LargeObjectException} to a result: the merge and the
 * walk of conflicting paths of {@code InCoreMerger}, the {@code GitTreeSource} of {@code InCoreWriter} and the
 * {@code DirCacheCheckout} of {@code JGitWorktreeOperations}. The blame runs JGit's {@code BlameGenerator} inside
 * {@link #read}, so its unchecked parse failures are converted like every other read.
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
 * use; without such a file they read on any walk. The reader is asked at the time of the call
 * ({@code ObjectReader.getCommitGraph}); what another walk read from such a file before, JGit does not expose.
 * {@link #update(Repository, RefUpdate)} and {@link #delete(Repository, RefUpdate)}, and the same two over a reader of
 * the caller's own, run a reference update on a walk of this class, since {@code RefUpdate.update()} and {@code delete()} open one of JGit's own, and convert the unchecked
 * parse failures of the objects the update parses. Walks JGit opens inside a command or an operation that takes no
 * walk, such as those of a transport, {@code Repository.resolve} or the {@code BlameGenerator} of
 * {@link #blame(Repository, String, String, LineRange)}, stay outside it; {@code InCoreMerger} hands JGit's
 * merger the trees of a merge base it selects on a walk of this class, so that merger walks no commit.
 *
 * @since 0.1
 */
public final class RepositoryReader {

    /** What a read of a commit names in the exception it converts. */
    private static final String COMMIT = "commit";

    /** What a read of a tree names in the exception it converts. */
    private static final String TREE = "tree";

    /** The detail suffix of a path a commit does not hold as a file. */
    private static final String NO_FILE_AT_COMMIT = ": no file at the commit";

    /** What a read of a blob names in the exception it converts. */
    private static final String BLOB = "blob";

    /** The input field of the repository. */
    private static final String REPOSITORY = "repository";

    /** The input field of the revision of a snapshot or a history. */
    private static final String REVISION = "revision";

    /** The input field of the path of a history or a blame. */
    private static final String PATH = "path";

    /** The input field of the path prefix of a snapshot. */
    private static final String PATH_PREFIX = "pathPrefix";

    /** The input field of the second revision of a merge base. */
    private static final String OTHER = "other";

    /** The input field of the line range of a blame. */
    private static final String RANGE = "range";

    /** The detail suffix of a path outside the path rule. */
    private static final String NOT_A_VALID_PATH = ": not a valid path";

    /** The characters that start a glob, which a path prefix must not hold. */
    private static final String GLOB_CHARACTERS = "*?[";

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
     * The kind of entry a snapshot holds: git's modes of a tree entry that is no directory.
     *
     * @since 0.1
     */
    public enum FileKind {

        /** A regular file, mode {@code 100644}. */
        REGULAR,

        /** An executable file, mode {@code 100755}. */
        EXECUTABLE,

        /**
         * A symbolic link, mode {@code 120000}. The entry is the link itself: its object is the blob holding the
         * link's target text, and the target is never read or followed.
         */
        SYMLINK,

        /**
         * A gitlink, the entry of a submodule, mode {@code 160000}. Its object id is a commit of the submodule's
         * repository, which this repository need not hold; the submodule is never entered.
         */
        GITLINK;

        /**
         * Whether the entry is a file with content of its own, {@link #REGULAR} or {@link #EXECUTABLE}.
         *
         * @return {@code true} for a regular or an executable file, {@code false} for a symbolic link and a gitlink
         */
        public boolean isFile() {
            return this == REGULAR || this == EXECUTABLE;
        }
    }

    /**
     * An entry of a snapshot.
     *
     * @param path   the repository-relative path, with {@code /} between its segments
     * @param kind   the kind of the entry
     * @param blobId the full id of the object the entry names: the blob of a file's content, the blob holding the
     *               target text of a {@link FileKind#SYMLINK}, or, for a {@link FileKind#GITLINK}, the commit of the
     *               submodule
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
     * The entries of a commit.
     *
     * @param commitId the full id of the commit
     * @param treeId   the full id of the commit's tree
     * @param files    every entry of the tree that is no directory, recursively, in the tree's order, each with its
     *                 {@link FileKind}: regular and executable files, symbolic links and gitlinks; for a snapshot
     *                 with a path prefix, the entries at or below the prefix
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
     * A range of lines of a file, both ends included, the first line of a file being 1. The record holds any two
     * numbers; {@link #blame(Repository, String, String, LineRange)} refuses a range that does not lie within the file
     * as {@link GitOutcome#RANGE_REFUSED}.
     *
     * @param start the first line of the range
     * @param end   the last line of the range
     * @since 0.1
     */
    public record LineRange(int start, int end) {
    }

    /**
     * A line of a file with the commit that last changed it.
     *
     * @param number       the number of the line in the file as the blamed commit holds it, the first line being 1
     * @param originalPath the repository-relative path the file had in {@code commit}, which differs from the blamed
     *                     path when the file was renamed since
     * @param commit       the full id of the commit that last changed the line
     * @param author       the author of that commit
     * @param committedAt  the commit time of that commit, the time of its committer line
     * @since 0.1
     */
    public record BlameLine(int number, String originalPath, String commit, Identity author, Instant committedAt) {

        /**
         * Checks the components.
         *
         * @param number       the line number
         * @param originalPath the original path
         * @param commit       the commit id
         * @param author       the author
         * @param committedAt  the commit time
         * @throws NullPointerException if a component is {@code null}
         */
        public BlameLine {
            Objects.requireNonNull(originalPath, "originalPath");
            Objects.requireNonNull(commit, COMMIT);
            Objects.requireNonNull(author, "author");
            Objects.requireNonNull(committedAt, "committedAt");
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
     * <p>
     * The conversion goes by the type of the exception, not by who raised it: an
     * {@link ArrayIndexOutOfBoundsException}, a {@link ClassCastException} or a {@link DateTimeException} of the
     * caller's own code in {@code read} is reported as a corrupt object as well. Keep that code to the read itself. An
     * {@link IllegalArgumentException} other than {@link InvalidObjectIdException}, as JGit 8.0.0 {@code BinaryDelta}
     * raises for a damaged delta of a pack, is not converted and propagates.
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
     * The references whose name starts with a prefix, as JGit's {@code RefDatabase.getRefsByPrefix} answers them,
     * checked (GDR-CORE-23): the one listing of references of every module. JGit 8.0.0 lists the loose references of a
     * repository without an error for what it cannot use: a directory it cannot list is an empty one, and a reference
     * file it cannot read, an empty one, one shorter than an object id and one that holds no object id is no
     * reference ({@code RefDirectory.LooseScanner}). A caller that decides from the list would take such a reference
     * for one that is not there, or for the older one of {@code packed-refs}. This listing ends with a
     * {@link ReferenceListingException} instead, whose message names no reference.
     * <p>
     * It holds beside a fetch, a save and a garbage collection of the same repository: a reference deleted, created
     * or packed while it reads is no fault, and a lock file ({@code .lock}) is none. A repository without a directory
     * and one in the {@code reftable} format keep the answer of JGit. Each call walks the directory of the prefix
     * once, reading the attributes of its entries and opening no file, beside the scan JGit makes of it.
     *
     * @param repository the repository
     * @param prefix     the prefix of the reference names, such as {@code refs/heads/}
     * @return the references JGit answers, in its order
     * @throws ReferenceListingException if a directory below {@code refs/} cannot be listed, or a loose reference file
     *                                   is there that JGit does not answer as a reference
     * @throws IOException               if JGit fails to read the references
     * @throws NullPointerException      if an argument is {@code null}
     * @throws IllegalArgumentException  if a segment of the prefix is {@code .} or {@code ..}
     */
    public static List<Ref> references(Repository repository, String prefix) throws IOException {
        return CheckedReferences.below(Objects.requireNonNull(repository, REPOSITORY),
                Objects.requireNonNull(prefix, "prefix"));
    }

    /**
     * Every reference, as JGit's {@code RefDatabase.getRefs} answers them, with the check of
     * {@link #references(Repository, String)} on the references below {@code refs/}.
     *
     * @param repository the repository
     * @return the references JGit answers, in its order
     * @throws ReferenceListingException if a directory below {@code refs/} cannot be listed, or a loose reference file
     *                                   is there that JGit does not answer as a reference
     * @throws IOException               if JGit fails to read the references
     * @throws NullPointerException      if {@code repository} is {@code null}
     */
    public static List<Ref> references(Repository repository) throws IOException {
        return CheckedReferences.below(Objects.requireNonNull(repository, REPOSITORY), RefDatabase.ALL);
    }

    /**
     * The references whose name starts with a prefix, with the names of the loose reference files below it that are
     * no reference beside them, instead of the {@link ReferenceListingException} of
     * {@link #references(Repository, String)}: the listing of a caller that holds every name for itself, so a damaged
     * file is a fault of its name and the other references are answered. A directory that cannot be listed and a
     * damaged {@code packed-refs} end it as they end the other listing, since neither names what is missing.
     *
     * @param repository the repository
     * @param prefix     the prefix of the reference names, such as {@code refs/heads/}
     * @return the references JGit answers and the names of the damaged files
     * @throws ReferenceListingException if a directory below {@code refs/} cannot be listed or {@code packed-refs} is
     *                                   empty, cut off or without its header line
     * @throws IOException               if JGit fails to read the references
     * @throws NullPointerException      if an argument is {@code null}
     * @throws IllegalArgumentException  if a segment of the prefix is {@code .} or {@code ..}
     */
    public static ReferenceListing listing(Repository repository, String prefix) throws IOException {
        return CheckedReferences.listing(Objects.requireNonNull(repository, REPOSITORY),
                Objects.requireNonNull(prefix, "prefix"));
    }

    /**
     * The reference of one full name, or none, as JGit's {@code RefDatabase.exactRef} answers it, checked as the
     * listing is (GDR-CORE-23): the one lookup of every module that decides something from a reference that is not
     * there. JGit 8.0.0 answers a loose reference file that is empty or cut off as no reference, or as the older
     * value of {@code packed-refs}; this lookup ends with a {@link ReferenceListingException} instead, as it does for
     * a file of that name it may not read or that holds no object id, and for a {@code packed-refs} file that is
     * empty, cut off or without its header line. It looks at the file of the name alone: a damaged file of another
     * reference does not end it.
     * <p>
     * A name that is no valid reference name below {@code refs/}, as {@code HEAD}, a repository without a directory
     * and one in the {@code reftable} format keep the answer of JGit.
     *
     * @param repository the repository
     * @param name       the full name of the reference, such as {@code refs/heads/main}
     * @return the reference, or empty when there is none
     * @throws ReferenceListingException if the file of the name is there and is no reference, a directory above it
     *                                   cannot be inspected, or {@code packed-refs} is damaged
     * @throws IOException               if JGit fails to read the reference
     * @throws NullPointerException      if an argument is {@code null}
     */
    public static Optional<Ref> reference(Repository repository, String name) throws IOException {
        return Optional.ofNullable(CheckedReferences.exact(Objects.requireNonNull(repository, REPOSITORY),
                Objects.requireNonNull(name, "name")));
    }

    /**
     * Removes the loose reference file of a name when it is no reference, so that a caller a person asked to give a
     * reference up can do so although {@link #reference(Repository, String)} ends at the file; JGit 8.0.0 deletes no
     * such file. Nothing else calls it: the libraries repair and remove no reference on their own. The file is
     * removed under the lock file of the reference and only while it is no reference; a reference JGit answers is
     * left to a compare-and-delete, and an entry of {@code packed-refs} of the name is answered afterwards.
     *
     * @param repository the repository
     * @param name       the full name of the reference
     * @return whether a file that is no reference was removed
     * @throws ReferenceListingException if a directory above the file cannot be inspected
     * @throws IOException               if another writer holds the lock of the reference, or the file cannot be
     *                                   removed
     * @throws NullPointerException      if an argument is {@code null}
     */
    public static boolean deleteDamaged(Repository repository, String name) throws IOException {
        return CheckedReferences.removeDamaged(Objects.requireNonNull(repository, REPOSITORY),
                Objects.requireNonNull(name, "name"));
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
        try (ObjectReader reader = Objects.requireNonNull(repository, REPOSITORY).newObjectReader()) {
            return update(reader, update);
        }
    }

    /**
     * Runs a reference update as {@link #update(Repository, RefUpdate)} does, with the objects of the update read
     * through the caller's reader, for a caller whose reader does not read every commit as the repository holds it.
     *
     * @param reader the caller's reader, left open
     * @param update the prepared update
     * @return the result of {@code RefUpdate.update(RevWalk)}
     * @throws CorruptObjectException if JGit cannot parse an object of the update, with the JGit exception as its cause
     * @throws IOException            as {@code RefUpdate.update(RevWalk)}
     * @throws NullPointerException   if an argument is {@code null}
     */
    public static RefUpdate.Result update(ObjectReader reader, RefUpdate update) throws IOException {
        Objects.requireNonNull(update, UPDATE);
        try (RevWalk walk = new UpdateWalk(Objects.requireNonNull(reader, READER))) {
            walk.setRetainBody(false);
            return update.update(walk);
        }
    }

    /**
     * Deletes a reference on a walk of the reader, as {@link #update(Repository, RefUpdate)} updates one: JGit 8.0.0
     * {@code RefUpdate.delete()} opens a {@code RevWalk} of its own, with which it parses the object the reference
     * stands on. A deletion decides nothing from that object: JGit 8.0.0 {@code RefUpdate.updateImpl} (lines 699-742)
     * compares the expected id under the lock before it parses, and then asks the parsed object only whether it is
     * there, to answer {@link RefUpdate.Result#NO_CHANGE} for a missing one although it deletes the reference
     * ({@code RefUpdate.safeParseOld}, {@code RefDirectoryUpdate.doDelete}). So a forced deletion
     * ({@code RefUpdate.setForceUpdate}) reads nothing of that object: of a reference at an object JGit cannot parse
     * or read, and of one at an object the repository lacks, it deletes the reference as any other and answers
     * {@link RefUpdate.Result#FORCED}. A deletion
     * that is not forced keeps the answer of {@link #update(Repository, RefUpdate)} for an object JGit cannot parse,
     * the {@link CorruptObjectException}, and JGit's own for a missing one.
     *
     * @param repository the repository of the reference
     * @param update     the prepared deletion
     * @return the result of {@code RefUpdate.delete(RevWalk)}
     * @throws CorruptObjectException if the deletion is not forced and JGit cannot parse the object the reference
     *                                stands on, with the JGit exception as its cause
     * @throws IOException            as {@code RefUpdate.delete(RevWalk)}
     * @throws NullPointerException   if an argument is {@code null}
     */
    public static RefUpdate.Result delete(Repository repository, RefUpdate update) throws IOException {
        Objects.requireNonNull(update, UPDATE);
        try (ObjectReader reader = Objects.requireNonNull(repository, REPOSITORY).newObjectReader()) {
            return delete(reader, update);
        }
    }

    /**
     * Deletes a reference as {@link #delete(Repository, RefUpdate)} does, with the object the reference stands on read
     * through the caller's reader.
     *
     * @param reader the caller's reader, left open
     * @param update the prepared deletion
     * @return the result of {@code RefUpdate.delete(RevWalk)}
     * @throws CorruptObjectException if the deletion is not forced and JGit cannot parse the object the reference
     *                                stands on, with the JGit exception as its cause
     * @throws IOException            as {@code RefUpdate.delete(RevWalk)}
     * @throws NullPointerException   if an argument is {@code null}
     */
    public static RefUpdate.Result delete(ObjectReader reader, RefUpdate update) throws IOException {
        Objects.requireNonNull(update, UPDATE);
        try (RevWalk walk = new DeleteWalk(Objects.requireNonNull(reader, READER), update)) {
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
     * The walk {@link #delete(ObjectReader, RefUpdate)} hands to JGit's {@code RefUpdate}: for a forced deletion it
     * reads nothing and answers every object as one that is there and not parsed, since a forced deletion asks the
     * object the reference stands on for nothing (see {@link #delete(Repository, RefUpdate)}); for any other
     * deletion it parses as the walk of an update does.
     */
    private static final class DeleteWalk extends CommitObjectWalk {

        private final RefUpdate deletion;

        DeleteWalk(ObjectReader reader, RefUpdate deletion) {
            super(reader);
            this.deletion = deletion;
        }

        @Override
        public RevObject parseAny(AnyObjectId id) throws IOException {
            if (deletion.isForceUpdate()) {
                // nothing of the object is read: its type is not known and not asked for, it only has to be one
                return lookupAny(id, Constants.OBJ_BLOB);
            }
            return read(id, OBJECT, () -> super.parseAny(id));
        }
    }

    /**
     * The walk {@link #update(ObjectReader, RefUpdate)} hands to JGit's
     * {@code RefUpdate}. JGit 8.0.0 {@code RefUpdate.updateImpl} reaches the walk through {@code RevWalk.parseAny}
     * ({@code safeParseNew}, {@code safeParseOld}) and {@code RevWalk.isMergedInto} only, so these two run through
     * {@link #read} here, where no caller can wrap them.
     */
    private static final class UpdateWalk extends CommitObjectWalk {

        UpdateWalk(ObjectReader reader) {
            super(reader);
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
     * Reads a tree with every level below it into an in-core index, and answers a tree that holds one name twice as a
     * result (checked against JGit 8.0.0).
     * <p>
     * {@code DirCache.read(ObjectReader, AnyObjectId)} adds every entry to a {@code DirCacheBuilder} and ends in its
     * {@code finish}, which throws an {@link IllegalStateException} for two files of one name
     * ({@code DirCacheBuilder.bad}: "Duplicate stages not allowed") and its subclass
     * {@code DirCacheNameConflictException} for a file and a directory of one name
     * ({@code BaseDirCacheEditor.checkNameConflicts}); the message of either holds the path. Such a tree is no tree Git
     * writes, but an object database stores it and a fetch brings it. The {@link IllegalStateException} of this one
     * call is {@link GitOutcome#FAILED} with the name of its class as the detail, never its message (GDR-NFR-3).
     * <p>
     * A name held twice that the index can hold is read without a failure: a directory that holds no file gives the
     * index no entry, also beside a file of its name, and two directories of one name give it the files of both.
     * <p>
     * The caller measures the tree first where a bound applies ({@link TreeBound}): the read visits every entry.
     *
     * @param reader the caller's reader, left open
     * @param tree   the tree, which names the exception
     * @return the index, or {@link GitOutcome#FAILED} for a tree that holds one name twice
     * @throws CorruptObjectException if JGit cannot parse the tree or one below it, with the JGit exception as its
     *                                cause
     * @throws IOException            as {@code DirCache.read}: a missing object, one that is no tree, or an I/O
     *                                failure
     * @throws NullPointerException   if an argument is {@code null}
     */
    public static GitResult<DirCache> readIndex(ObjectReader reader, AnyObjectId tree) throws IOException {
        Objects.requireNonNull(reader, READER);
        Objects.requireNonNull(tree, TREE);
        try {
            return GitResult.ok(read(tree, TREE, () -> DirCache.read(reader, tree)));
        } catch (IllegalStateException e) {
            return JGitRepositoryOperations.failure(e);
        }
    }

    /**
     * The merge bases of two commits, read from the commit objects: the one merge-base walk of every module.
     * <p>
     * The walk is a second one of this class over the caller's reader, set to JGit 8.0.0
     * {@code RevFilter.MERGE_BASE}, so the flags of a walk of the caller stay as they are. It returns every merge base:
     * none for two commits without a common ancestor, one in a history without a criss-cross merge, the commit itself
     * for a commit and one of its descendants, and several for a criss-cross history.
     * <p>
     * No returned commit is an ancestor of another returned one, whatever the commit times are. JGit 8.0.0
     * {@code MergeBaseGenerator} takes the commits by commit time and so returns, beside the merge base, an ancestor of
     * it whose commit time is later than that of the commits between the two; when the walk returns more than one
     * commit, each that is merged into another one ({@link #isMergedInto}) is dropped. A walk that returns one commit
     * or none is followed by no further read. The comparison of several commits reads the history below them as far
     * as JGit's walk of two of them goes, so a commit there that is missing or cannot be parsed ends the read as one
     * above them does.
     * <p>
     * The order is fixed, so that a repeated call and a call with the two commits swapped give the same list: the
     * newest commit time first, and among equal commit times the lowest commit id first. JGit 8.0.0
     * {@code MergeBaseGenerator} takes the commits from a queue ordered by commit time alone, in which commits of one
     * commit time keep the order they were entered in, and that depends on the order of the two start commits; the
     * list is therefore sorted here. A caller that needs one merge base takes the first.
     * <p>
     * The commit times of several merge bases are compared in 64 bits, read from the commit objects: JGit 8.0.0
     * {@code RevCommit.getCommitTime} holds the time in an {@code int}, in which a time after 2038-01-19 is negative.
     *
     * @param reader the caller's reader, left open
     * @param one    a commit, or a tag peeled to its commit, which names the exception
     * @param other  the other commit, or a tag peeled to its commit
     * @return the full ids of the merge bases in the fixed order; empty for two commits without a common ancestor
     * @throws CorruptObjectException if JGit cannot parse a commit of the walk, with the JGit exception as its cause
     * @throws IOException            as {@code RevWalk.parseCommit} and {@code RevWalk.next}: a missing object, one
     *                                that is no commit, or an I/O failure
     * @throws NullPointerException   if an argument is {@code null}
     */
    public static List<ObjectId> mergeBases(ObjectReader reader, AnyObjectId one, AnyObjectId other)
            throws IOException {
        Objects.requireNonNull(one, "one");
        Objects.requireNonNull(other, OTHER);
        try (RevWalk bases = walk(reader)) {
            bases.setRetainBody(false);
            bases.setRevFilter(RevFilter.MERGE_BASE);
            bases.markStart(parseCommit(bases, one));
            bases.markStart(parseCommit(bases, other));
            List<RevCommit> found = new ArrayList<>();
            for (Optional<RevCommit> next = next(bases, one); next.isPresent(); next = next(bases, one)) {
                found.add(next.get());
            }
            List<ObjectId> ids = new ArrayList<>(found.stream().map(RevCommit::copy).toList());
            if (ids.size() > 1) {
                ids = withoutAncestors(reader, ids);
            }
            if (ids.size() > 1) {
                Map<ObjectId, Long> times = commitTimes(reader, ids);
                ids.sort(Comparator.<ObjectId, Long>comparing(times::get).reversed()
                        .thenComparing(Comparator.naturalOrder()));
            }
            return List.copyOf(ids);
        }
    }

    /**
     * The commits of the list that are no ancestor of another one of it, in the order of the list. JGit 8.0.0
     * {@code MergeBaseGenerator._next} takes the commits from a queue ordered by commit time and marks the ancestors
     * of a merge base only among the commits it has parsed by then ({@code carryOntoHistoryInnerLoop} ends at a commit
     * whose parents are not parsed), so a commit with a later commit time than its descendants is returned before the
     * walk reaches the merge base it is an ancestor of. Each pair is asked through {@link #isMergedInto}, on one
     * further walk over the reader; a commit that reaches the asked one gives it the mark of the other start commit
     * whenever it is taken from the queue ({@code carryOntoOne}), so that answer does not depend on the commit times.
     */
    private static List<ObjectId> withoutAncestors(ObjectReader reader, List<ObjectId> candidates)
            throws IOException {
        try (RevWalk ancestry = walk(reader)) {
            ancestry.setRetainBody(false);
            List<RevCommit> commits = new ArrayList<>(candidates.size());
            for (ObjectId candidate : candidates) {
                commits.add(parseCommit(ancestry, candidate));
            }
            List<ObjectId> kept = new ArrayList<>(candidates.size());
            for (RevCommit commit : commits) {
                if (!isAncestorOfAnother(ancestry, commit, commits)) {
                    kept.add(commit.copy());
                }
            }
            return kept;
        }
    }

    private static boolean isAncestorOfAnother(RevWalk ancestry, RevCommit commit, List<RevCommit> commits)
            throws IOException {
        for (RevCommit other : commits) {
            if (!other.equals(commit) && isMergedInto(ancestry, commit, other)) {
                return true;
            }
        }
        return false;
    }

    /**
     * The commit time of each commit in 64 bits, by the rule of JGit 8.0.0 {@code RevCommit.parseCanonical}, which
     * keeps the result in an {@code int}: the number after the address of the committer line, and 0 for a commit
     * without such a line.
     */
    private static Map<ObjectId, Long> commitTimes(ObjectReader reader, List<ObjectId> commits) throws IOException {
        Map<ObjectId, Long> times = new HashMap<>();
        try (RevWalk bodies = walk(reader)) {
            for (ObjectId id : commits) {
                byte[] raw = parseCommit(bodies, id).getRawBuffer();
                int committer = RawParseUtils.committer(raw, 0);
                times.put(id, committer < 0 ? 0L
                        : RawParseUtils.parseLongBase10(raw, RawParseUtils.nextLF(raw, committer, '>'), null));
            }
        }
        return times;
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
     * The one walk over trees, for a reader of the caller's own: a JGit {@link TreeWalk} that ends with a
     * {@link TreeTooLargeException} when it passes the bound of a tree ({@link TreeBound}). It counts every entry it
     * visits, those its filter leaves out and every directory included, for each of its trees apart, and may visit
     * {@link TreeBound#MAX_ENTRIES} entries of each; an entry below {@link TreeBound#MAX_LEVELS} levels
     * ends it as well. In everything else it is JGit's walk, so the caller runs it through {@link #read}, which converts
     * the parse failures of a malformed tree. One instance serves one walk: neither a {@code reset} nor another filter
     * starts the count again.
     *
     * @param reader the reader, left open when the walk is closed
     * @return the walk, without a tree, not recursive and with a filter that leaves nothing out
     * @throws NullPointerException if {@code reader} is {@code null}
     */
    public static TreeWalk treeWalk(ObjectReader reader) {
        return new BoundedTreeWalk(Objects.requireNonNull(reader, READER));
    }

    /**
     * The one walk over trees, for a repository: {@link #treeWalk(ObjectReader)} over a reader of its own, which the
     * walk closes.
     *
     * @param repository the repository
     * @return the walk, without a tree, not recursive and with a filter that leaves nothing out
     * @throws NullPointerException if {@code repository} is {@code null}
     */
    public static TreeWalk treeWalk(Repository repository) {
        return new BoundedTreeWalk(Objects.requireNonNull(repository, REPOSITORY));
    }

    /**
     * Finds the file mode of the entry at a path of a tree, as JGit 8.0.0 {@code TreeWalk.forPath} finds
     * it, on the bounded walk ({@link #treeWalk(ObjectReader)}); the walk is closed before the mode is returned.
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
     * @throws TreeTooLargeException    if the walk to the path passes the bound of a tree
     * @throws IOException              as {@code TreeWalk.forPath}: a missing tree or an I/O failure
     * @throws IllegalArgumentException as {@code TreeWalk.forPath}, for an empty path
     * @throws NullPointerException     if an argument is {@code null}
     */
    public static Optional<FileMode> findMode(ObjectReader reader, String path, AnyObjectId tree) throws IOException {
        return findAt(reader, path, tree, walk -> walk.getFileMode(0));
    }

    /**
     * Finds the raw mode of the entry at a path of a tree, as JGit 8.0.0 {@code TreeWalk.forPath} finds
     * it, on the bounded walk ({@link #treeWalk(ObjectReader)}); the walk is closed before the mode is returned.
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
     * @throws TreeTooLargeException    if the walk to the path passes the bound of a tree
     * @throws IOException              as {@code TreeWalk.forPath}: a missing tree or an I/O failure
     * @throws IllegalArgumentException as {@code TreeWalk.forPath}, for an empty path
     * @throws NullPointerException     if an argument is {@code null}
     */
    public static OptionalInt findRawMode(ObjectReader reader, String path, AnyObjectId tree) throws IOException {
        Optional<Integer> rawMode = findAt(reader, path, tree, walk -> walk.getRawMode(0));
        return rawMode.map(OptionalInt::of).orElseGet(OptionalInt::empty);
    }

    /**
     * Finds the object id of the entry at a path of a tree, as JGit 8.0.0 {@code TreeWalk.forPath} finds
     * it, on the bounded walk ({@link #treeWalk(ObjectReader)}); the walk is closed before the id is returned.
     *
     * @param reader the caller's reader
     * @param path   the repository-relative path
     * @param tree   the tree
     * @return the id of the object the entry names (a blob, a tree or, for a gitlink, a commit of another repository),
     *         or empty when the tree holds nothing at the path
     * @throws CorruptObjectException   if JGit cannot parse a tree on the way, with the JGit exception as its cause
     * @throws TreeTooLargeException    if the walk to the path passes the bound of a tree
     * @throws IOException              as {@code TreeWalk.forPath}: a missing tree or an I/O failure
     * @throws IllegalArgumentException as {@code TreeWalk.forPath}, for an empty path
     * @throws NullPointerException     if an argument is {@code null}
     */
    public static Optional<ObjectId> findObjectId(ObjectReader reader, String path, AnyObjectId tree)
            throws IOException {
        return findAt(reader, path, tree, walk -> walk.getObjectId(0));
    }

    /**
     * The entry at a path of a tree, read in one walk by {@link #findEntry(ObjectReader, String, AnyObjectId)} or
     * {@link #findEntries(ObjectReader, AnyObjectId, Set)}.
     *
     * @param rawMode  the raw mode of the entry, as {@code TreeWalk.getRawMode(0)} of JGit 8.0.0 gives it (compare it
     *                 with the constants of {@link FileMode})
     * @param objectId the id of the object the entry names (a blob, a tree or, for a gitlink, a commit of another
     *                 repository)
     * @since 0.1
     */
    public record PathEntry(int rawMode, ObjectId objectId) {

        /**
         * The value that stands for no entry where the absence of a path is compared like an entry: the raw mode 0 and
         * the zero id, as {@code TreeWalk} of JGit 8.0.0 answers for a tree that does not hold the path it stands on.
         */
        public static final PathEntry ABSENT = new PathEntry(0, ObjectId.zeroId());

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
     * Finds the raw mode and the object id of the entry at a path of a tree, as JGit 8.0.0
     * {@code TreeWalk.forPath} finds it, on the bounded walk ({@link #treeWalk(ObjectReader)}); the walk is closed
     * before the entry is returned. It is the lookup of {@link #findRawMode(ObjectReader, String, AnyObjectId)} and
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
     * @throws TreeTooLargeException    if the walk to the path passes the bound of a tree
     * @throws IOException              as {@code TreeWalk.forPath}: a missing tree or an I/O failure
     * @throws IllegalArgumentException as {@code TreeWalk.forPath}, for an empty path
     * @throws NullPointerException     if an argument is {@code null}
     */
    public static Optional<PathEntry> findEntry(ObjectReader reader, String path, AnyObjectId tree)
            throws IOException {
        return findAt(reader, path, tree, walk -> new PathEntry(walk.getRawMode(0), walk.getObjectId(0)));
    }

    /**
     * The entries a tree holds at a set of paths, read by {@link #findEntries(ObjectReader, AnyObjectId, Set)}. A path is
     * a buffer of the bytes the tree holds, so a name that is not UTF-8 is found and never confused with another one.
     *
     * @param files       the first entry that is no directory, by path; without the paths that have none
     * @param directories the first directory entry, by path; without the paths that have none
     * @param repeated    the paths the tree holds more than one entry that is no directory at, which no writer of Git
     *                    produces: a reader of the path gets the first (JGit 8.0.0 {@code TreeWalk.forPath})
     * @since 0.1
     */
    public record TreeEntries(Map<ByteBuffer, PathEntry> files, Map<ByteBuffer, PathEntry> directories,
    Set<ByteBuffer> repeated) {

        /**
         * Copies the components.
         *
         * @param files       the files
         * @param directories the directories
         * @param repeated    the repeated paths
         * @throws NullPointerException if a component is {@code null}
         */
        public TreeEntries {
            files = Map.copyOf(files);
            directories = Map.copyOf(directories);
            repeated = Set.copyOf(repeated);
        }

        /**
         * The file at a path, a symbolic link and a gitlink included.
         *
         * @param path the path
         * @return the first entry that is no directory, or {@link PathEntry#ABSENT}
         */
        public PathEntry file(ByteBuffer path) {
            return files.getOrDefault(path, PathEntry.ABSENT);
        }

        /**
         * What the tree holds at a path: the file, else the directory.
         *
         * @param path the path
         * @return the entry, or {@link PathEntry#ABSENT}
         */
        PathEntry any(ByteBuffer path) {
            return files.getOrDefault(path, directories.getOrDefault(path, PathEntry.ABSENT));
        }
    }

    /**
     * Finds the entries at a set of paths of a tree in one walk that enters only the directories leading to one of
     * them. The paths are compared byte for byte, so an empty name, which JGit 8.0.0 {@code PathFilter.create} refuses,
     * and one that is not UTF-8 are found. A tree that holds a file and a directory of one name, or a name twice, is
     * read as it is.
     *
     * @param reader the caller's reader
     * @param tree   the tree
     * @param paths  the paths, each a buffer of the bytes a tree holds
     * @return the entries at the paths
     * @throws CorruptObjectException if JGit cannot parse a tree on the way, with the JGit exception as its cause
     * @throws TreeTooLargeException  if the walk to the paths passes the bound of a tree
     * @throws IOException            if a tree is missing or cannot be read
     * @throws NullPointerException   if an argument is {@code null}
     */
    public static TreeEntries findEntries(ObjectReader reader, AnyObjectId tree, Set<ByteBuffer> paths)
            throws IOException {
        Objects.requireNonNull(reader, READER);
        Objects.requireNonNull(tree, TREE);
        Objects.requireNonNull(paths, "paths");
        return read(tree, TREE, () -> {
            Map<ByteBuffer, PathEntry> files = new HashMap<>();
            Map<ByteBuffer, PathEntry> directories = new HashMap<>();
            Set<ByteBuffer> repeated = new HashSet<>();
            try (TreeWalk walk = treeWalk(reader)) {
                walk.addTree(tree);
                while (walk.next()) {
                    ByteBuffer path = ByteBuffer.wrap(walk.getRawPath());
                    if (paths.contains(path)) {
                        var entry = new PathEntry(walk.getRawMode(0), walk.getObjectId(0));
                        if (walk.isSubtree()) {
                            directories.putIfAbsent(path, entry);
                        } else if (files.putIfAbsent(path, entry) != null) {
                            repeated.add(path);
                        }
                    }
                    if (walk.isSubtree() && leadsTo(path, paths)) {
                        walk.enterSubtree();
                    }
                }
            }
            return new TreeEntries(files, directories, repeated);
        });
    }

    /** Whether one of the paths lies below a directory. */
    private static boolean leadsTo(ByteBuffer directory, Set<ByteBuffer> paths) {
        int length = directory.remaining();
        return paths.stream().anyMatch(path -> path.remaining() > length && path.get(path.position() + length) == '/'
                && path.slice(path.position(), length).equals(directory));
    }

    /**
     * The one lookup of a path: the loop of JGit 8.0.0 {@code TreeWalk.forPath} on the bounded walk, through the
     * conversion of the class description; it takes a value of the first entry at the path.
     */
    private static <T> Optional<T> findAt(ObjectReader reader, String path, AnyObjectId tree,
            Function<TreeWalk, T> value) throws IOException {
        Objects.requireNonNull(reader, READER);
        Objects.requireNonNull(path, PATH);
        Objects.requireNonNull(tree, TREE);
        return read(tree, TREE, () -> {
            PathFilter at = PathFilter.create(path);
            try (TreeWalk walk = treeWalk(reader)) {
                walk.setFilter(at);
                walk.reset(tree);
                while (walk.next()) {
                    if (at.isDone(walk)) {
                        return Optional.of(value.apply(walk));
                    }
                    if (walk.isSubtree()) {
                        walk.enterSubtree();
                    }
                }
            }
            return Optional.empty();
        });
    }

    /**
     * Reads the entries of a commit: {@link #snapshot(Repository, String, String)} without a path prefix.
     *
     * @param repository the repository
     * @param revision   a reference, by its short or full name, or a full commit id
     * @return the snapshot, or the outcome that prevented it
     * @throws NullPointerException if an argument is {@code null}
     */
    public GitResult<Snapshot> snapshot(Repository repository, String revision) {
        return snapshot(repository, revision, null);
    }

    /**
     * Reads the entries of a commit, all of them or those at or below a path prefix.
     * <p>
     * Every entry of the tree that is no directory is listed with its {@link FileKind}, recursively: a regular and an
     * executable file, a symbolic link and a gitlink. A symbolic link and a gitlink are reported by their kind and never
     * followed: a recursive {@code TreeWalk} of JGit 8.0.0 enters only subtrees (mode {@code 040000}) and returns a
     * gitlink (mode {@code 160000}) as an entry. No blob is read. An entry of any other mode is left out.
     * <p>
     * The path prefix is a literal path: the path of one entry, or of a directory, which selects every entry below it.
     * It matches whole segments, so {@code src} selects {@code src/a.txt} and never {@code src2/b.txt} (JGit 8.0.0
     * {@code PathFilter}, whose {@code TreeWalk.isPathPrefix} compares up to a {@code /}). It is never a glob: a
     * prefix holding {@code *}, {@code ?} or {@code [} is refused, and so is one outside the path rule of the class
     * description, such as one with a {@code ..} segment. A prefix that selects nothing gives an empty list.
     * <p>
     * The outcomes:
     * <ul>
     * <li>{@link GitOutcome#OK}: the value is the commit, its tree and the selected entries;</li>
     * <li>{@link GitOutcome#AMBIGUOUS}, {@link GitOutcome#NOT_FOUND}, {@link GitOutcome#IDENTITY_MISMATCH}: the
     * revision is no supported identity, names nothing, or is a full commit id that reaches another commit; the detail
     * names the field {@code revision};</li>
     * <li>{@link GitOutcome#NOT_FOUND} with detail {@code pathPrefix: not a valid path}: the prefix is outside the path
     * rule or holds a glob character; nothing is read;</li>
     * <li>{@link GitOutcome#FAILED}: an I/O failure, or a commit or tree JGit cannot parse (see the class
     * description), then with the detail {@code CorruptObjectException}, or a tree above the bound ({@link TreeBound}),
     * then {@code TreeTooLargeException}; the detail names the exception class.</li>
     * </ul>
     *
     * @param repository the repository
     * @param revision   a reference, by its short or full name, or a full commit id
     * @param pathPrefix the repository-relative path of an entry or of a directory; {@code null} for every entry
     * @return the snapshot, or the outcome that prevented it
     * @throws NullPointerException if {@code repository} or {@code revision} is {@code null}
     */
    public GitResult<Snapshot> snapshot(Repository repository, String revision, @Nullable String pathPrefix) {
        Objects.requireNonNull(repository, REPOSITORY);
        Objects.requireNonNull(revision, REVISION);
        if (pathPrefix != null && !isValidPrefix(pathPrefix)) {
            return GitResult.of(GitOutcome.NOT_FOUND, PATH_PREFIX + NOT_A_VALID_PATH);
        }
        @Nullable TreeFilter filter = pathPrefix == null ? null : PathFilter.create(pathPrefix);
        try (RevWalk walk = walk(repository)) {
            GitResult<ObjectId> resolved = JGitRepositoryOperations.resolveRevision(repository, revision, REVISION);
            if (!resolved.isOk()) {
                return JGitRepositoryOperations.withoutValue(resolved);
            }
            RevCommit commit = parseCommit(walk, Objects.requireNonNull(resolved.value()));
            List<SnapshotFile> files = read(commit.getTree(), TREE, () -> files(repository, commit, filter));
            return GitResult.ok(new Snapshot(commit.name(), commit.getTree().name(), files));
        } catch (IOException e) {
            return JGitRepositoryOperations.failure(e);
        }
    }

    /** Every entry of a commit's tree that is no directory, recursively, in the tree's order, under the filter. */
    private static List<SnapshotFile> files(Repository repository, RevCommit commit, @Nullable TreeFilter filter)
            throws IOException {
        List<SnapshotFile> files = new ArrayList<>();
        try (TreeWalk tree = treeWalk(repository)) {
            tree.addTree(commit.getTree());
            tree.setRecursive(true);
            if (filter != null) {
                tree.setFilter(filter);
            }
            while (tree.next()) {
                fileKind(tree.getFileMode(0)).ifPresent(kind -> files.add(
                        new SnapshotFile(tree.getPathString(), kind, tree.getObjectId(0).name())));
            }
        }
        return files;
    }

    /**
     * Reads the merge base of two revisions: the commit both histories share and from which they diverged.
     * <p>
     * Both revisions are resolved as the other reads of this class resolve one, and the merge base is the first of
     * {@link #mergeBases(ObjectReader, AnyObjectId, AnyObjectId)}. A history with a criss-cross merge has more than one
     * merge base; the one returned is then the one with the newest commit time and, among equal commit times, the one
     * with the lowest commit id. The rule depends on neither the order of the arguments nor the call, so a repeated
     * call and a call with {@code revision} and {@code other} swapped answer the same commit. Two revisions of one
     * commit, and a commit with one of its descendants, have that commit as their merge base.
     * <p>
     * The outcomes:
     * <ul>
     * <li>{@link GitOutcome#OK}: the value is the full id of the merge base;</li>
     * <li>{@link GitOutcome#AMBIGUOUS}, {@link GitOutcome#NOT_FOUND}, {@link GitOutcome#IDENTITY_MISMATCH}: a revision
     * is no supported identity, names nothing, or is a full commit id that reaches another commit; the detail names the
     * field ({@code revision} or {@code other});</li>
     * <li>{@link GitOutcome#NO_COMMON_ANCESTOR}: the two histories share no commit;</li>
     * <li>{@link GitOutcome#FAILED}: an I/O failure, or a commit of either history down to the merge bases that JGit
     * cannot parse (see the class description), then with the detail {@code CorruptObjectException}; the detail names
     * the exception class.</li>
     * </ul>
     *
     * @param repository the repository
     * @param revision   a reference, by its short or full name, or a full commit id
     * @param other      the other revision, of the same forms
     * @return the full id of the merge base, or the outcome that prevented the read
     * @throws NullPointerException if an argument is {@code null}
     */
    public GitResult<String> mergeBase(Repository repository, String revision, String other) {
        Objects.requireNonNull(repository, REPOSITORY);
        Objects.requireNonNull(revision, REVISION);
        Objects.requireNonNull(other, OTHER);
        try (ObjectReader reader = repository.newObjectReader()) {
            GitResult<ObjectId> first = JGitRepositoryOperations.resolveRevision(repository, revision, REVISION);
            if (!first.isOk()) {
                return JGitRepositoryOperations.withoutValue(first);
            }
            GitResult<ObjectId> second = JGitRepositoryOperations.resolveRevision(repository, other, OTHER);
            if (!second.isOk()) {
                return JGitRepositoryOperations.withoutValue(second);
            }
            List<ObjectId> bases = mergeBases(reader, Objects.requireNonNull(first.value()),
                    Objects.requireNonNull(second.value()));
            return bases.isEmpty()
                    ? GitResult.of(GitOutcome.NO_COMMON_ANCESTOR, REVISION + ", " + OTHER + ": no common ancestor")
                    : GitResult.ok(bases.getFirst().name());
        } catch (IOException e) {
            return JGitRepositoryOperations.failure(e);
        }
    }

    /**
     * Reads, for each line of a file at a revision, the commit that last changed it.
     * <p>
     * The blame is that of JGit 8.0.0 {@code BlameGenerator} (checked against the sources of {@code org.eclipse.jgit}
     * 8.0.0.202612020050-r), started at the revision's commit ({@code push(null, commit)}), with its defaults:
     * <ul>
     * <li><em>Renames are followed.</em> The generator's constructor switches {@code setFollowFileRenames(true)} on,
     * which detects a rename between a commit and its parent with a {@code RenameDetector}; a line that an earlier
     * commit wrote under another path carries that path as its {@link BlameLine#originalPath()}. For a file its parent
     * lacks, the generator compares the whole trees of both commits, without a limit. The same comparisons run on the
     * bounded walk first; when one of them passes the bound ({@link TreeBound}), no rename is followed, and a line
     * belongs to the commit that brought the file to its path.</li>
     * <li><em>No copy or move detection.</em> The generator has none: a line moved within the file or copied from
     * another file is attributed to the commit that put it where it is ({@code git blame -M} and {@code -C} have no
     * counterpart). The rename detection also follows a file to the source of a copy the detector reports for a commit
     * that removed that source.</li>
     * <li><em>No revision is ignored</em> and no cache is used ({@code setIgnoreRevs}, {@code BlameCache}).</li>
     * </ul>
     * The file must be a regular or executable file of at most 16 MiB
     * ({@link JGitRepositoryOperations#READ_FILE_LIMIT_BYTES}) without binary content: its blob is read first, bounded
     * as {@link #readBlob(ObjectReader, AnyObjectId, int)} bounds a read, and tested with JGit 8.0.0
     * {@code RawText.isBinary}, which takes a NUL byte, or a carriage return no line feed follows, within the first
     * 8 KiB (its default buffer size) for binary content. The
     * bound covers the file at the revision only: the generator loads each earlier version of the file whole
     * ({@code Candidate.loadText}, {@code ObjectLoader.getCachedBytes(Integer.MAX_VALUE)}).
     * <p>
     * The generator walks the history on a {@code RevWalk} of its own, which this class cannot replace (see the class
     * description): in a repository whose {@code core.commitGraph} is {@code true} it reads the tree and the parents
     * of a commit the commit-graph file lists from that file. The whole run is inside
     * {@link #read(AnyObjectId, String, ObjectRead)}, so a commit or tree JGit cannot parse is the
     * {@link CorruptObjectException} of every other read, and the author and the commit time of every returned line
     * are read through {@link #author(RevCommit)} and {@link #committer(RevCommit)}.
     * <p>
     * With a range, only the lines of the range are returned, and the generator stops once each of them has its
     * commit ({@code BlameResult.computeRange}).
     * <p>
     * For every version of the file it loads, the generator asks for the attributes of the path
     * ({@code Candidate.loadText}, {@code LfsFactory.getAttributesForPath}): it reads the {@code .gitattributes} files
     * of that commit's tree, {@code info/attributes} of the repository and the attributes file the configuration
     * names. A registered LFS implementation would filter the content by them; this library registers none, and
     * JGit's default applies no filter. A {@code .gitattributes} that cannot be read ends the blame as
     * {@link GitOutcome#FAILED}: {@code TreeWalk.getAttributes} raises a {@code JGitInternalException} for it.
     * <p>
     * The outcomes:
     * <ul>
     * <li>{@link GitOutcome#OK}: the value is the lines of the file, or of the range, in the file's order; empty for an
     * empty file without a range;</li>
     * <li>{@link GitOutcome#AMBIGUOUS}, {@link GitOutcome#NOT_FOUND}, {@link GitOutcome#IDENTITY_MISMATCH}: as for
     * {@link #snapshot(Repository, String)}, naming the field {@code revision};</li>
     * <li>{@link GitOutcome#NOT_FOUND} with detail {@code path: not a valid path}: the path is outside the path rule of
     * the class description, as {@link #history(Repository, String, String, int)} refuses it;</li>
     * <li>{@link GitOutcome#NOT_FOUND} with detail {@code path: no file at the commit}: the commit holds nothing at
     * the path, or a directory, a symbolic link or a gitlink;</li>
     * <li>{@link GitOutcome#REFUSED_BY_POLICY}: the file is larger than 16 MiB; its content is not read;</li>
     * <li>{@link GitOutcome#BINARY_FILE}: the file has binary content;</li>
     * <li>{@link GitOutcome#RANGE_REFUSED}: the range does not lie within the file: its start is below 1, its end
     * below its start or beyond the last line; every range of an empty file;</li>
     * <li>{@link GitOutcome#FAILED}: an I/O failure, a commit or tree JGit cannot parse, a commit of a returned line
     * without a readable author or committer line, or an invalid value of a configuration key the rename detection
     * reads ({@code diff.renames}, {@code diff.renameLimit}: JGit 8.0.0 {@code DiffConfig} raises an
     * {@link IllegalArgumentException}), or a {@code .gitattributes} of a visited commit that cannot be read; the
     * detail names the exception class.</li>
     * </ul>
     *
     * @param repository the repository
     * @param revision   a reference, by its short or full name, or a full commit id
     * @param path       the repository-relative path of the file
     * @param range      the lines to return, both ends included; {@code null} for every line
     * @return the lines with their commits, or the outcome that prevented the blame
     * @throws NullPointerException if {@code repository}, {@code revision} or {@code path} is {@code null}
     */
    public GitResult<List<BlameLine>> blame(Repository repository, String revision, String path,
            @Nullable LineRange range) {
        Objects.requireNonNull(repository, REPOSITORY);
        Objects.requireNonNull(revision, REVISION);
        Objects.requireNonNull(path, PATH);
        if (!isValidPath(path)) {
            return GitResult.of(GitOutcome.NOT_FOUND, PATH + NOT_A_VALID_PATH);
        }
        try (RevWalk walk = walk(repository)) {
            GitResult<ObjectId> resolved = JGitRepositoryOperations.resolveRevision(repository, revision, REVISION);
            if (!resolved.isOk()) {
                return JGitRepositoryOperations.withoutValue(resolved);
            }
            RevCommit commit = parseCommit(walk, Objects.requireNonNull(resolved.value()));
            ObjectReader objects = walk.getObjectReader();
            Optional<ObjectId> file = findFile(objects, path, commit);
            if (file.isEmpty()) {
                return GitResult.of(GitOutcome.NOT_FOUND, PATH + NO_FILE_AT_COMMIT);
            }
            Optional<byte[]> content = readBlob(objects, file.get(),
                    Math.toIntExact(JGitRepositoryOperations.READ_FILE_LIMIT_BYTES));
            if (content.isEmpty()) {
                return GitResult.of(GitOutcome.REFUSED_BY_POLICY, JGitRepositoryOperations.LARGER_THAN_LIMIT);
            }
            if (RawText.isBinary(content.get())) {
                return GitResult.of(GitOutcome.BINARY_FILE, PATH + ": binary content");
            }
            return read(commit, COMMIT, () -> blameLines(repository, walk, commit, path, range));
        } catch (IOException e) {
            return JGitRepositoryOperations.failure(e);
        }
    }

    /**
     * Runs the blame of a text file a commit holds and maps the lines of the range.
     *
     * @return the lines, {@link GitOutcome#RANGE_REFUSED}, or {@link GitOutcome#FAILED} for an invalid value of a
     *         configuration key the rename detection reads and for attributes that cannot be read
     * @throws CorruptObjectException for a commit of a returned line without a readable author or committer line
     * @throws IOException            for a missing object or an I/O failure
     */
    private static GitResult<List<BlameLine>> blameLines(Repository repository, RevWalk walk, RevCommit commit,
            String path, @Nullable LineRange range) throws IOException {
        BlameGenerator created;
        RenameDetector renames;
        try {
            // JGit 8.0.0 RenameDetector(Repository), built by the constructor, parses DiffConfig
            created = new BlameGenerator(repository, path);
            renames = new RenameDetector(repository);
        } catch (IllegalArgumentException e) {
            return JGitRepositoryOperations.failure(e);
        }
        try (BlameGenerator generator = created) {
            if (!boundedRenameSearch(walk, renames, new FileVersion(commit.copy(), path))) {
                generator.setFollowFileRenames(false);
            }
            generator.push(null, commit);
            @Nullable BlameResult result = BlameResult.create(generator);
            if (result == null) {
                return GitResult.of(GitOutcome.NOT_FOUND, PATH + NO_FILE_AT_COMMIT);
            }
            int lines = result.getResultContents().size();
            int first = range == null ? 1 : range.start();
            int last = range == null ? lines : range.end();
            if (range != null && (first < 1 || last < first || last > lines)) {
                return GitResult.of(GitOutcome.RANGE_REFUSED, RANGE + ": not within the file");
            }
            result.computeRange(first - 1, last);
            List<BlameLine> blamed = new ArrayList<>(Math.max(0, last - first + 1));
            for (int line = first; line <= last; line++) {
                RevCommit source = result.getSourceCommit(line - 1);
                PersonIdent author = author(source);
                blamed.add(new BlameLine(line, result.getSourcePath(line - 1), source.name(),
                        new Identity(author.getName(), author.getEmailAddress()),
                        committer(source).getWhenAsInstant()));
            }
            return GitResult.ok(List.copyOf(blamed));
        } catch (JGitInternalException e) {
            // JGit 8.0.0 TreeWalk.getAttributes, which Candidate.loadText reaches for every version it loads
            return JGitRepositoryOperations.failure(e);
        }
    }

    /**
     * A file at a commit a blame visits.
     *
     * @param commit the commit
     * @param path   the path of the file in it
     */
    private record FileVersion(ObjectId commit, String path) {
    }

    /**
     * Whether the rename search of a blame reads within the bound of a tree. It visits what JGit 8.0.0
     * {@code BlameGenerator} may visit ({@code processOne}, {@code processMerge}): from a commit the first parent that
     * holds the same content at the path, or else every parent, at the path or at the one a rename gave the file. The
     * search itself is the generator's {@code findRename}, on the bounded walk.
     */
    private static boolean boundedRenameSearch(RevWalk walk, RenameDetector renames, FileVersion start)
            throws IOException {
        Set<FileVersion> seen = new HashSet<>(Set.of(start));
        Deque<FileVersion> pending = new ArrayDeque<>(seen);
        try {
            while (!pending.isEmpty()) {
                for (FileVersion earlier : earlierVersions(walk, renames, pending.pop())) {
                    if (seen.add(earlier)) {
                        pending.push(earlier);
                    }
                }
            }
            return true;
        } catch (TreeTooLargeException _) {
            return false;
        }
    }

    /** The versions of a file at the parents of its commit a blame goes on with. */
    private static List<FileVersion> earlierVersions(RevWalk walk, RenameDetector renames, FileVersion version)
            throws IOException {
        ObjectReader objects = walk.getObjectReader();
        RevCommit commit = parseCommit(walk, version.commit());
        Optional<ObjectId> content = findFile(objects, version.path(), commit);
        List<FileVersion> found = new ArrayList<>();
        List<RevCommit> without = new ArrayList<>();
        for (RevCommit named : commit.getParents()) {
            RevCommit parent = parseCommit(walk, named);
            Optional<ObjectId> earlier = findFile(objects, version.path(), parent);
            if (earlier.isEmpty()) {
                without.add(parent);
            } else {
                var same = new FileVersion(parent.copy(), version.path());
                if (earlier.equals(content)) {
                    return List.of(same);
                }
                found.add(same);
            }
        }
        for (RevCommit parent : without) {
            renamedFrom(objects, renames, parent, commit, version.path())
                    .ifPresent(path -> found.add(new FileVersion(parent.copy(), path)));
        }
        return found;
    }

    /** The content of the file at a path of a commit; empty for none, and for an entry of another kind. */
    private static Optional<ObjectId> findFile(ObjectReader objects, String path, RevCommit commit)
            throws IOException {
        return findEntry(objects, path, commit.getTree())
                .filter(entry -> (entry.rawMode() & FileMode.TYPE_MASK) == FileMode.TYPE_FILE)
                .map(PathEntry::objectId);
    }

    /**
     * The path a file had in the parent, as JGit 8.0.0 {@code BlameGenerator.findRename} finds it: every difference of
     * the two trees but the files added at other paths, given to the rename detector.
     */
    private static Optional<String> renamedFrom(ObjectReader objects, RenameDetector renames, RevCommit parent,
            RevCommit commit, String path) throws IOException {
        try (TreeWalk trees = treeWalk(objects)) {
            trees.setRecursive(true);
            trees.setFilter(TreeFilter.ANY_DIFF);
            trees.addTree(parent.getTree());
            trees.addTree(commit.getTree());
            renames.reset();
            renames.addAll(DiffEntry.scan(trees).stream()
                    .filter(entry -> entry.getChangeType() != DiffEntry.ChangeType.ADD
                            || path.equals(entry.getNewPath()))
                    .toList());
            return renames.compute().stream()
                    .filter(entry -> path.equals(entry.getNewPath())
                            && (entry.getChangeType() == DiffEntry.ChangeType.RENAME
                            || entry.getChangeType() == DiffEntry.ChangeType.COPY))
                    .findFirst().map(DiffEntry::getOldPath);
        }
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
     * <li>{@link GitOutcome#NOT_FOUND} with detail {@code path: not a valid path}: the path is outside the path rule of
     * the class description: blank, starting or ending with {@code /}, or with an empty, {@code .} or {@code ..}
     * segment;</li>
     * <li>{@link GitOutcome#FAILED}: an I/O failure, a commit or tree the walk reads that JGit cannot parse, a commit
     * that changed the path whose author or committer line cannot be read, or a tree above the bound
     * ({@link TreeBound}), then with the detail {@code TreeTooLargeException}; the detail names the exception
     * class.</li>
     * </ul>
     * <p>
     * Whether a commit changed the path is read on the bounded walk ({@link #treeWalk(ObjectReader)}), which counts
     * the entries it visits on the way to the path and below it, in the tree of the commit and of each parent: a
     * commit whose comparison passes the bound ends the history, however many commits were found before it.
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
            return GitResult.of(GitOutcome.NOT_FOUND, PATH + NOT_A_VALID_PATH);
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
        try (TreeWalk tree = treeWalk(objects)) {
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
     * description), then with the detail {@code CorruptObjectException}, or trees above the bound
     * ({@link TreeBound}), then {@code TreeTooLargeException}; the detail names the exception class.</li>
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
        try (TreeWalk tree = treeWalk(repository)) {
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

    /** The kind of an entry by its canonical mode; empty for a mode that is none of the four kinds. */
    private static Optional<FileKind> fileKind(FileMode mode) {
        if (FileMode.REGULAR_FILE.equals(mode)) {
            return Optional.of(FileKind.REGULAR);
        }
        if (FileMode.EXECUTABLE_FILE.equals(mode)) {
            return Optional.of(FileKind.EXECUTABLE);
        }
        if (FileMode.SYMLINK.equals(mode)) {
            return Optional.of(FileKind.SYMLINK);
        }
        return FileMode.GITLINK.equals(mode) ? Optional.of(FileKind.GITLINK) : Optional.empty();
    }

    /**
     * The path rule of the class, which the commit of listed paths from a working tree shares: a repository-relative
     * path with {@code /} separators that is not blank, holds no NUL, which ends a name in a Git tree, and no unpaired
     * surrogate, which has no UTF-8 form, neither starts nor ends with {@code /} and has no empty, {@code .} or
     * {@code ..} segment. The rule reads the text only, never a repository or a file system. It is the rule of a read;
     * the one of a write is {@link InCoreWriter#isWritablePath(GitTreeEdit)}.
     *
     * @param path the path
     * @return whether the path keeps the rule
     * @throws NullPointerException if {@code path} is {@code null}
     */
    public static boolean isRepositoryPath(String path) {
        return isValidPath(Objects.requireNonNull(path, "path"));
    }

    /** The path rule of the reads, as {@link #isRepositoryPath(String)} states it. */
    private static boolean isValidPath(String path) {
        if (path.isBlank() || path.indexOf('\0') >= 0 || path.startsWith("/") || path.endsWith("/")
                || TextChecks.hasUnpairedSurrogate(path)) {
            return false;
        }
        for (String segment : path.split("/", -1)) {
            if (segment.isEmpty() || ".".equals(segment) || "..".equals(segment)) {
                return false;
            }
        }
        return true;
    }

    /** A path prefix of a snapshot: a path of the path rule that holds no character starting a glob. */
    private static boolean isValidPrefix(String prefix) {
        return isValidPath(prefix) && prefix.chars().noneMatch(character -> GLOB_CHARACTERS.indexOf(character) >= 0);
    }
}
