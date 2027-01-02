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
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;


import org.eclipse.jgit.api.errors.GitAPIException;
import org.eclipse.jgit.api.errors.JGitInternalException;
import org.eclipse.jgit.dircache.DirCache;
import org.eclipse.jgit.dircache.DirCacheEditor;
import org.eclipse.jgit.dircache.DirCacheEditor.DeletePath;
import org.eclipse.jgit.dircache.DirCacheEditor.PathEdit;
import org.eclipse.jgit.dircache.DirCacheEntry;
import org.eclipse.jgit.dircache.InvalidPathException;
import org.eclipse.jgit.errors.CorruptObjectException;
import org.eclipse.jgit.errors.LargeObjectException;
import org.eclipse.jgit.lib.CommitBuilder;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.GpgConfig;
import org.eclipse.jgit.lib.ObjectChecker;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.ObjectReader;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import org.jspecify.annotations.Nullable;

/**
 * Writes blobs, trees and commits from in-memory content, without a working tree (GDR-CORE-4; checked against JGit
 * 8.0.0).
 * <p>
 * The new tree is built from the first parent's tree, read into an in-core {@link DirCache} through
 * {@link RepositoryReader#readIndex}, which calls {@code DirCache.read(ObjectReader, AnyObjectId)} (an empty {@code DirCache.newInCore()} for a root commit). The edits
 * are applied through a {@link DirCacheEditor}: a {@link GitTreeEdit.Put} as a {@link PathEdit} that sets a file of its
 * {@link GitTreeEdit.Mode} (mode {@code 100644}, {@code 100755} or {@code 120000}), a {@link GitTreeEdit.PutBlob} as
 * the same {@link PathEdit} set to the existing blob, whose type is checked and whose length is taken from the object
 * database through {@link RepositoryReader#findBlobSize}, a {@link GitTreeEdit.Delete} as a {@link DeletePath}. The
 * content of a blob stored whole is not read; JGit 8.0.0 {@code Pack.load} rebuilds a blob stored as a pack delta in
 * memory for that type check. Blobs, the tree
 * ({@code DirCache.writeTree(ObjectInserter)}) and the commit go through one {@link ObjectInserter}, which is flushed
 * once, after the commit was inserted. With a {@link GitCommitSigning}, the commit is signed through JGit's
 * {@code Signer.signObject(Repository, GpgConfig, ObjectBuilder, PersonIdent, String, CredentialsProvider)} before it
 * is inserted.
 * <p>
 * The writer creates objects only: it reads and writes no reference, so nothing outside the object database changes.
 * Moving a reference to the new commit is the caller's step (GDR-CORE-5).
 * <p>
 * The path a {@link GitTreeEdit.Put} or a {@link GitTreeEdit.PutBlob} creates is checked with one strictness on every
 * host, a {@code PutBlob} in every check below exactly as a {@code Put}: a JGit {@link ObjectChecker}
 * with {@code setSafeForWindows(true)} and {@code setSafeForMacOS(true)}, whatever the platform the library runs on, so
 * a tree written on Linux checks out on Windows and macOS too; JGit 8.0.0 {@code SystemReader.checkPath} would apply
 * the checks of the running platform only. A put that overwrites an existing entry whose name is invalid on one of the
 * platforms is refused as well, since the put names the created name. The path a {@link GitTreeEdit.Delete} removes is
 * checked with a plain {@link ObjectChecker} only, the rules JGit 8.0.0 applies on every host (an empty segment,
 * {@code .}, {@code ..}, {@code .git} and {@code git~1} in any case), so a name that is valid on Linux and invalid on
 * Windows, such as {@code aux.txt}, {@code trailing.} or {@code a:b}, which another writer left in the tree, can be
 * deleted. {@link GitTreeEdit} has no rename, so no other edit creates a name.
 * <p>
 * The paths are compared after Unicode normalization (form NFC) and without case, a simple per-code-point fold and
 * no full Unicode case folding: two edits with equal paths are
 * refused, except a delete and a put that spell the path differently, a rename that changes only case or composition
 * (a delete of {@code readme} with a put of {@code README}); and so are two edits of one kind of which one names a
 * directory of the other's path. A delete and a put may overlap in both directions: a delete of the file {@code a}
 * with a put of {@code a/b} replaces a file by a directory, and a put of {@code a} with the delete of every file the
 * first parent's tree holds below {@code a}, in whichever spelling, replaces a directory by a file; JGit 8.0.0
 * {@code DirCacheEditor} applies both. Such a put is refused when the tree holds a file below it that no delete of the
 * same write names in its exact spelling. Two puts that name one directory in two spellings are refused as well (a put of
 * {@code Docs/x} with a put of {@code docs/y}), also below a deleted file. A put whose path, or a directory of it,
 * equals an entry or a directory of the first parent's tree in this comparison but is spelled differently is refused
 * too (a put of {@code README} onto a tree holding {@code readme}), unless a delete of the same write names that entry
 * in its exact spelling; this comparison runs on every write against the
 * tree that write reads, so in a compare-and-swap on every attempt. JGit 8.0.0 {@code DirCacheEditor} keeps only one of two equal paths, and a tree
 * holding two names that differ in case or only in their composition cannot be checked out on a file system that folds
 * them, such as HFS+, which stores names decomposed.
 * <p>
 * Code of the caller runs on the caller's contract: an unchecked exception of the {@link GitCommitSigning#signer()}
 * other than a {@link JGitInternalException} propagates unchanged, as does a {@code null} the caller passes.
 * <p>
 * A detail names the input field and the reason, never the caller's value, and a failure detail names the exception
 * class without its message (GDR-NFR-3).
 *
 * @since 0.1
 */
public final class InCoreWriter {

    /** The input field of the parents. */
    private static final String PARENTS = "parents";

    /** The input field of the edits. */
    private static final String EDITS = "edits";

    /** The detail of a commit whose signer returned and set no signature. */
    static final String NO_SIGNATURE = "signing: no signature";

    /** The detail of an edit whose path overlaps another path as a file and a directory. */
    private static final String OVERLAPPING = EDITS + ": overlapping path";

    /** Creates the writer. It holds no state, so one instance may serve every repository and thread. */
    public InCoreWriter() {
        // stateless
    }

    /**
     * Writes a commit whose tree is the first parent's tree with the edits applied.
     * <p>
     * The outcomes:
     * <ul>
     * <li>{@link GitOutcome#OK}: the commit was written; the value is its full 40-digit id;</li>
     * <li>{@link GitOutcome#NOT_FOUND}: a parent is no full commit id or no commit of the repository (the id of an
     * annotated tag included, even one that points at a commit), or an edit names an invalid path (detail
     * {@code edits: invalid path}): a put a path invalid on any of Linux, Windows and macOS, a delete a path JGit
     * refuses on every host; or a path another edit names too, also when compared after Unicode normalization (form
     * NFC) and without case, unless one is a delete and the other a put spelled differently, or a put a path that
     * equals an entry or a directory of the first parent's tree in that comparison but is spelled differently, an entry
     * a delete of the write names exactly left aside, or two puts that name one directory, or one path, in two spellings
     * ({@code edits: duplicate path}); or a path of which the path of another edit of the same kind, a put or a
     * delete, is a directory, compared the same way, or a put with a delete below it while the first parent's tree
     * holds another file below it that no delete of the write names exactly ({@code edits: overlapping path}). The detail
     * names the field ({@code parents} or {@code edits}) and the reason. A {@link GitTreeEdit.PutBlob} whose id is no
     * full, 40-digit hexadecimal object id is {@code edits: not a full blob id}, one whose id names no blob of the
     * repository {@code edits: blob not found}. Nothing is written;</li>
     * <li>{@link GitOutcome#FAILED}: an I/O or a signing failure, a tree of the first parent holding a path JGit
     * refuses ({@code InvalidPathException}, e.g. {@code .GIT} or {@code git~1}), a parent commit or a tree of the
     * first parent JGit cannot parse, a subtree that ends inside an entry or a tree too large to be read in one piece
     * included ({@code CorruptObjectException}, converted by {@link RepositoryReader} with the JGit exception as its
     * cause), a tree of the first parent that holds one name twice, which a fetch can bring
     * ({@code IllegalStateException} of JGit 8.0.0 {@code DirCache.read} for two files, its subclass
     * {@code DirCacheNameConflictException} for a file and a directory, mapped by
     * {@link RepositoryReader#readIndex}), a tree of the first parent or of the commit
     * itself above the bound ({@link TreeBound}, {@code TreeTooLargeException}), or an invalid {@code gpg.format} of the configuration when the commit is signed
     * ({@code IllegalArgumentException} of JGit 8.0.0 {@code GpgConfig}); the detail names the exception class, by its
     * binary name for an anonymous class. A signer that sets no signature is {@code signing: no signature}.</li>
     * </ul>
     * <p>
     * An unchecked exception of the caller's {@code Signer}, other than a {@link JGitInternalException}, propagates
     * unchanged, and so does the {@link IllegalArgumentException} JGit 8.0.0 {@code CommitBuilder.build} raises for a
     * signature that is not ASCII.
     *
     * @param repository the repository whose object database receives the objects
     * @param parents    the full commit ids of the parents, in order; empty for a root commit, whose tree holds only the
     *                   puts of the edits
     * @param metadata   author, committer, message and signing of the commit
     * @param edits      the edits of the first parent's tree; empty to keep it unchanged
     * @return the full id of the new commit, or the outcome that prevented it
     * @throws NullPointerException if an argument or an element of a list is {@code null}
     */
    public GitResult<String> write(Repository repository, List<String> parents, GitCommitMetadata metadata,
            List<GitTreeEdit> edits) {
        Objects.requireNonNull(repository, "repository");
        List<String> parentIds = List.copyOf(Objects.requireNonNull(parents, PARENTS));
        Objects.requireNonNull(metadata, "metadata");
        List<GitTreeEdit> treeEdits = List.copyOf(Objects.requireNonNull(edits, EDITS));
        if (!parentIds.stream().allMatch(GitIdentity::isFullCommitId)) {
            return GitResult.of(GitOutcome.NOT_FOUND, PARENTS + ": not a full commit id");
        }
        Optional<String> invalidEdits = checkPaths(treeEdits);
        if (invalidEdits.isPresent()) {
            return GitResult.of(GitOutcome.NOT_FOUND, invalidEdits.get());
        }
        return writeCommit(repository, parentIds, metadata, (reader, inserter, firstParentTree) -> {
            // JGit 8.0.0 DirCache.read walks every subtree with a CanonicalTreeParser, which reads a tree that ends
            // inside an entry past its end; the reader converts that into CorruptObjectException
            var bound = new TreeBound();
            if (firstParentTree != null) {
                // DirCache.read visits every entry of the tree and recurses into every level
                bound.require(reader, firstParentTree);
            }
            GitResult<DirCache> parentTree = firstParentTree == null ? GitResult.ok(DirCache.newInCore())
                    : RepositoryReader.readIndex(reader, firstParentTree);
            if (!parentTree.isOk()) {
                // a tree that holds one name twice
                return JGitRepositoryOperations.withoutValue(parentTree);
            }
            DirCache tree = Objects.requireNonNull(parentTree.value());
            Optional<String> collision = checkAgainstTree(tree, treeEdits);
            if (collision.isPresent()) {
                return GitResult.of(GitOutcome.NOT_FOUND, collision.get());
            }
            Optional<Map<String, Long>> blobLengths = blobLengths(reader, treeEdits);
            if (blobLengths.isEmpty()) {
                return GitResult.of(GitOutcome.NOT_FOUND, EDITS + ": blob not found");
            }
            applyEdits(tree, treeEdits, blobLengths.get(), inserter);
            ObjectId written = tree.writeTree(inserter);
            // no later write could be made on a commit whose own tree is above the bound; the subtrees taken over are
            // measured already
            try (ObjectReader ofInserter = inserter.newReader()) {
                bound.require(ofInserter, written);
            }
            return GitResult.ok(written);
        });
    }

    /**
     * Writes a commit whose tree is the finished tree a {@link GitTreeSource} inserts (checked against JGit 8.0.0).
     * <p>
     * The parents are parsed as {@link #write(Repository, List, GitCommitMetadata, List)} parses them; the source is then
     * called once with the reader and the inserter of the commit and the tree of the first parent, and the id it
     * returns becomes the commit's tree as it is. The source's objects, the commit and its signature go through the one
     * inserter, which is flushed once, after the commit was inserted. A source that fails prevents that flush and the
     * caller's reference update, but it does not undo an insertion: JGit 8.0.0 {@code ObjectDirectoryInserter} writes
     * each object of a file-backed repository as a loose object when it is inserted, so the objects the source had
     * already inserted may stay in the object database, unreferenced.
     * <p>
     * The outcomes are those of the public {@code write}, except that no edit is checked: {@link GitOutcome#OK} with the
     * full id of the new commit; {@link GitOutcome#NOT_FOUND} for a parent that is no full commit id or no commit of the
     * repository, the detail naming the field {@code parents}; {@link GitOutcome#FAILED} for an I/O failure, of the
     * source included ({@code JGitRepositoryOperations.failure}), an {@code InvalidPathException} or a
     * {@code LargeObjectException} of the source (JGit 8.0.0 {@code DirCache.read} and {@code NoteMap.readTree} read a
     * tree in one piece through {@code ObjectLoader.getCachedBytes()} and build a {@code DirCacheEntry} per path), an
     * invalid {@code gpg.format} or a signing failure, the detail naming the exception class only. Any other unchecked
     * exception of the source propagates unchanged.
     *
     * @param repository the repository whose object database receives the objects
     * @param parents    the full commit ids of the parents, in order; empty for a root commit
     * @param metadata   author, committer, message and signing of the commit
     * @param source     inserts the finished tree of the commit and returns its id
     * @return the full id of the new commit, or the outcome that prevented it
     * @throws NullPointerException if an argument or an element of {@code parents} is {@code null}
     */
    GitResult<String> writeTree(Repository repository, List<String> parents, GitCommitMetadata metadata,
            GitTreeSource source) {
        Objects.requireNonNull(repository, "repository");
        List<String> parentIds = List.copyOf(Objects.requireNonNull(parents, PARENTS));
        Objects.requireNonNull(metadata, "metadata");
        Objects.requireNonNull(source, "source");
        if (!parentIds.stream().allMatch(GitIdentity::isFullCommitId)) {
            return GitResult.of(GitOutcome.NOT_FOUND, PARENTS + ": not a full commit id");
        }
        return writeCommit(repository, parentIds, metadata,
                (reader, inserter, firstParentTree) -> GitResult.ok(source.write(reader, inserter, firstParentTree)));
    }

    /**
     * Parses the parents, builds the tree, then signs, inserts and flushes the commit; the shared body of both
     * {@code write} variants, whose parent ids are already checked to be full commit ids.
     */
    private static GitResult<String> writeCommit(Repository repository, List<String> parentIds,
            GitCommitMetadata metadata, GitTreeBuilder builder) {
        try (ObjectReader reader = repository.newObjectReader();
             RevWalk walk = RepositoryReader.walk(reader);
             ObjectInserter inserter = repository.newObjectInserter()) {
            List<RevCommit> parentCommits = new ArrayList<>(parentIds.size());
            for (String parentId : parentIds) {
                // parsed as it is and required to be a commit: JGit 8.0.0 RevWalk.parseCommit would peel the id of an
                // annotated tag and write the tagged commit as the parent
                Optional<RevCommit> parent = JGitRepositoryOperations.parseCommit(walk, parentId);
                if (parent.isEmpty()) {
                    return GitResult.of(GitOutcome.NOT_FOUND, PARENTS + ": not found");
                }
                parentCommits.add(parent.get());
            }
            @Nullable ObjectId firstParentTree = parentCommits.isEmpty() ? null : parentCommits.getFirst().getTree();
            GitResult<ObjectId> tree = buildTree(builder, reader, inserter, firstParentTree);
            if (!tree.isOk()) {
                return JGitRepositoryOperations.withoutValue(tree);
            }
            CommitBuilder commit = new CommitBuilder();
            commit.setTreeId(Objects.requireNonNull(tree.value()));
            commit.setParentIds(parentCommits);
            commit.setAuthor(metadata.author());
            commit.setCommitter(metadata.committer());
            commit.setMessage(metadata.message());
            Optional<GitResult<String>> unsigned = sign(repository, metadata, commit);
            if (unsigned.isPresent()) {
                return unsigned.get();
            }
            ObjectId commitId = inserter.insert(commit);
            inserter.flush();
            return GitResult.ok(commitId.name());
        } catch (IOException | GitAPIException | JGitInternalException e) {
            return JGitRepositoryOperations.failure(e);
        }
    }

    /**
     * Calls the builder for the commit's tree. An {@link InvalidPathException} or a {@link LargeObjectException} of the
     * builder, of a {@link GitTreeSource} or of JGit reading the first parent's tree, is {@link GitOutcome#FAILED}, its
     * detail the exception class only; an {@link IOException} and every other unchecked exception propagate to the
     * caller.
     *
     * @return the id of the inserted tree, or the outcome that prevented it
     * @throws IOException if the builder fails to read or insert an object
     */
    private static GitResult<ObjectId> buildTree(GitTreeBuilder builder, ObjectReader reader, ObjectInserter inserter,
            @Nullable ObjectId firstParentTree) throws IOException {
        try {
            return builder.build(reader, inserter, firstParentTree);
        } catch (InvalidPathException | LargeObjectException e) {
            return JGitRepositoryOperations.failure(e);
        }
    }

    /**
     * Checks every path of the edits before anything is read or written: the path of a {@link GitTreeEdit.Put} with a
     * strict {@link ObjectChecker}, the checks for Windows and macOS included on every host, the path of a
     * {@link GitTreeEdit.Delete} with a plain {@link ObjectChecker}, which applies only the rules JGit 8.0.0 applies on
     * every host; then the paths against each other, compared after Unicode normalization and without case: a path
     * named twice is refused, unless by a delete and a put in two spellings (a rename of case or composition), and so is
     * a path that is a directory of the path of another edit of the same kind ({@link #nested(Set)}); last, the puts
     * that reach one comparison key, a directory they share included, under two spellings are refused ({@link #checkSpellings(Map, List)}). The comparison key is
     * {@link #comparisonKey(String)}, so the NFC and the NFD spelling of one name collide as they do on HFS+, which
     * stores names decomposed; the edit keeps its own path. The comparison with the first parent's tree, which also
     * decides a put with a delete below it, follows when that tree is read ({@link #checkAgainstTree(DirCache, List)}).
     */
    private static Optional<String> checkPaths(List<GitTreeEdit> edits) {
        ObjectChecker strict = checker(true);
        ObjectChecker plain = checker(false);
        Map<String, String> deletedByKey = new HashMap<>();
        Map<String, String> putByKey = new HashMap<>();
        for (GitTreeEdit edit : edits) {
            Optional<String> refusal = checkEdit(edit, edit instanceof GitTreeEdit.Delete ? plain : strict,
                    deletedByKey, putByKey);
            if (refusal.isPresent()) {
                return refusal;
            }
        }
        if (nested(deletedByKey.keySet()) || nested(putByKey.keySet())) {
            return Optional.of(OVERLAPPING);
        }
        return checkSpellings(new HashMap<>(), edits);
    }

    /**
     * Checks one edit of {@link #checkPaths(List)}: the blob id of a {@link GitTreeEdit.PutBlob}, the path with the
     * checker for its kind, and the path against the edits before it, recording its comparison key in the map of its
     * kind.
     *
     * @param edit         the edit
     * @param checker      the strict checker for a put, the plain one for a delete
     * @param deletedByKey the paths of the deletes so far, by comparison key
     * @param putByKey     the paths of the puts so far, by comparison key
     * @return the detail of the refusal, or empty when the edit passes
     */
    private static Optional<String> checkEdit(GitTreeEdit edit, ObjectChecker checker, Map<String, String> deletedByKey,
            Map<String, String> putByKey) {
        if (edit instanceof GitTreeEdit.PutBlob putBlob && !GitIdentity.isFullCommitId(putBlob.blobId())) {
            return Optional.of(EDITS + ": not a full blob id");
        }
        if (!passes(checker, edit.path())) {
            return Optional.of(EDITS + ": invalid path");
        }
        boolean delete = edit instanceof GitTreeEdit.Delete;
        String key = comparisonKey(edit.path());
        Map<String, String> same = delete ? deletedByKey : putByKey;
        String other = (delete ? putByKey : deletedByKey).get(key);
        if (same.putIfAbsent(key, edit.path()) != null || edit.path().equals(other)) {
            return Optional.of(EDITS + ": duplicate path");
        }
        return Optional.empty();
    }

    /**
     * Whether the path of an edit passes the check of a single path that {@link #write} applies to it. A path a put
     * creates passes the checks for every host, those of Windows and macOS included. A path a delete removes passes
     * those JGit 8.0.0 {@link ObjectChecker} applies on every host. Neither may hold an unpaired surrogate. An edit
     * that fails ends the write as {@code edits: invalid path}. The check reads the text only. Two paths of one write,
     * and a path and the tree it is written to, are compared by {@link #collide(String, String)}.
     *
     * @param edit the edit
     * @return whether its path can be written
     * @throws NullPointerException if {@code edit} is {@code null}
     */
    public static boolean isWritablePath(GitTreeEdit edit) {
        return passes(checker(!(Objects.requireNonNull(edit, "edit") instanceof GitTreeEdit.Delete)), edit.path());
    }

    /** The checker of a path: for every host where the path creates a name, otherwise JGit's rules alone. */
    private static ObjectChecker checker(boolean createsName) {
        return new ObjectChecker().setSafeForWindows(createsName).setSafeForMacOS(createsName);
    }

    private static boolean passes(ObjectChecker checker, String path) {
        if (TextChecks.hasUnpairedSurrogate(path)) {
            return false;
        }
        try {
            checker.checkPath(path);
            return true;
        } catch (CorruptObjectException _) {
            return false;
        }
    }

    /**
     * Whether two paths cannot both lie in a working tree on a file system that ignores case or composition. Both reach
     * one file or one directory under two spellings, as {@code readme} and {@code README}, or {@code Docs/a} and
     * {@code docs/b}. Equal paths do not collide, and neither do two paths whose common levels are all spelled alike.
     * So a file and a directory of one spelling, as {@code docs} and {@code docs/a}, answer {@code false}, although
     * {@link #write} refuses them together. The comparison is that of {@link #comparisonKey(String)}, by which
     * {@link #write} refuses such paths as {@code edits: duplicate path}.
     *
     * @param one   a path
     * @param other another path
     * @return whether the two collide
     * @throws NullPointerException if an argument is {@code null}
     */
    public static boolean collide(String one, String other) {
        List<String> names = prefixes(Objects.requireNonNull(one, "one"));
        List<String> others = prefixes(Objects.requireNonNull(other, "other"));
        for (int level = 0; level < Math.min(names.size(), others.size()); level++) {
            if (!names.get(level).equals(others.get(level))) {
                // the first level spelled differently decides: below it the paths are apart, or already collide
                return comparisonKey(names.get(level)).equals(comparisonKey(others.get(level)));
            }
        }
        return false;
    }

    /** Whether one of the keys is a directory of another one: two puts, or two deletes, of which one lies below the other. */
    private static boolean nested(Set<String> keys) {
        return keys.stream().anyMatch(key -> directories(key).stream().anyMatch(keys::contains));
    }

    /**
     * Compares the path of every {@link GitTreeEdit.Put}, and each directory of it, with the names already known per
     * comparison key: a name whose key is known under another spelling is refused as {@code edits: duplicate path}.
     * The puts add their own names, so two puts below one directory spelled two ways ({@code Docs/x} and
     * {@code docs/y}) are refused, also when a delete of a directory admits both ({@code a} deleted with
     * {@code a/Docs/x} and {@code a/docs/y}); two puts below one directory in the same spelling stay valid. A delete's
     * spelling is not compared, since a delete creates no name.
     */
    private static Optional<String> checkSpellings(Map<String, Set<String>> spellingsByKey, List<GitTreeEdit> edits) {
        for (GitTreeEdit edit : edits) {
            if (!(edit instanceof GitTreeEdit.Delete)) {
                for (String name : prefixes(edit.path())) {
                    Set<String> spellings = spellingsByKey.computeIfAbsent(comparisonKey(name),
                            key -> new HashSet<>());
                    spellings.add(name);
                    if (spellings.size() > 1) {
                        return Optional.of(EDITS + ": duplicate path");
                    }
                }
            }
        }
        return Optional.empty();
    }

    /**
     * Compares the path of every {@link GitTreeEdit.Put}, and each directory of it, with the entries and directories of
     * the first parent's tree by the comparison key: a path whose key an entry or a directory of the tree shares
     * under another spelling is refused as {@code edits: duplicate path}. An entry below the path of a put that has a
     * delete below it is refused as {@code edits: overlapping path}: the put replaces a directory only when the write
     * deletes every file of it ({@link #replacedDirectories(List)}). An entry a {@link GitTreeEdit.Delete} of the
     * same write names in its exact spelling is left out, since JGit 8.0.0 {@code DirCacheEditor} removes it, so a
     * case-only rename ({@code readme} deleted, {@code README} put) passes. The spelling is compared as the bytes the
     * editor compares: the raw path of the entry with the UTF-8 bytes of the delete's path ({@code Constants.encode},
     * as {@link DeletePath} encodes it), not with the entry's decoded string, which JGit 8.0.0 decodes with a
     * replacement character for bytes that are no UTF-8, so a delete of that string removes nothing. A delete in
     * another spelling removes nothing and leaves the entry in the comparison. A tree that keeps two spellings of one
     * key refuses a put of either.
     */
    private static Optional<String> checkAgainstTree(DirCache tree, List<GitTreeEdit> edits) {
        if (tree.getEntryCount() == 0 || edits.stream().allMatch(GitTreeEdit.Delete.class::isInstance)) {
            return Optional.empty();
        }
        Set<ByteBuffer> deleted = new HashSet<>();
        for (GitTreeEdit edit : edits) {
            if (edit instanceof GitTreeEdit.Delete(String path)) {
                deleted.add(ByteBuffer.wrap(Constants.encode(path)));
            }
        }
        Set<String> replaced = replacedDirectories(edits);
        Map<String, Set<String>> spellingsByKey = new HashMap<>();
        for (int index = 0; index < tree.getEntryCount(); index++) {
            DirCacheEntry treeEntry = tree.getEntry(index);
            if (deleted.contains(ByteBuffer.wrap(treeEntry.getRawPath()))) {
                continue;
            }
            String entry = treeEntry.getPathString();
            if (!replaced.isEmpty() && directories(comparisonKey(entry)).stream().anyMatch(replaced::contains)) {
                return Optional.of(OVERLAPPING);
            }
            for (String name : prefixes(entry)) {
                spellingsByKey.computeIfAbsent(comparisonKey(name), key -> new HashSet<>()).add(name);
            }
        }
        return checkSpellings(spellingsByKey, edits);
    }

    /** The comparison key of every put that has a delete of the same write below its path. */
    private static Set<String> replacedDirectories(List<GitTreeEdit> edits) {
        Set<String> puts = new HashSet<>();
        Set<String> deletedBelow = new HashSet<>();
        for (GitTreeEdit edit : edits) {
            String key = comparisonKey(edit.path());
            if (edit instanceof GitTreeEdit.Delete) {
                deletedBelow.addAll(directories(key));
            } else {
                puts.add(key);
            }
        }
        puts.retainAll(deletedBelow);
        return puts;
    }

    /** Every directory of the path, from the outermost, and then the path itself. */
    private static List<String> prefixes(String path) {
        List<String> names = directories(path);
        names.add(path);
        return names;
    }

    /** Every directory of the path, from the outermost, in a list of its own. */
    private static List<String> directories(String path) {
        List<String> names = new ArrayList<>();
        for (int slash = path.indexOf('/'); slash > 0; slash = path.indexOf('/', slash + 1)) {
            names.add(path.substring(0, slash));
        }
        return names;
    }

    /**
     * The key two edit paths are compared by, in three steps: the path in normalization form NFD, so a composed letter
     * and its decomposed spelling reach the same code points before case is considered; each code point mapped to
     * upper case and back to lower case with {@link Character#toUpperCase(int)} and
     * {@link Character#toLowerCase(int)}; and the result in normalization form NFC, so the key is the same for every
     * spelling that folds alike. Normalizing before the fold matters: in NFC the capital {@code I} with a combining dot
     * above composes to U+0130 and the small {@code i} with it stays two code points, so they would get different keys.
     * <p>
     * {@code String.toLowerCase} is not used: it applies context-sensitive mappings, such as the Final_Sigma rule that
     * lower-cases a capital sigma at the end of a word to the final small sigma, so {@code ΑΣ} and {@code ασ}, which
     * differ only in case, would get different keys and both be written. The round trip through upper case also
     * gives the final small sigma {@code ς} and the small sigma {@code σ} one key.
     * <p>
     * This is a simple fold per code point, not a full Unicode case folding: a spelling that needs the full case
     * folding, one that folds a code point to several (such as the sharp s {@code ß} and {@code ss}), is not detected.
     * The fold also joins names a file system may keep apart: the dotless {@code ı} (U+0131) upper-cases to {@code I}
     * and gets the key of {@code i}. The mapping is that of the running JDK's character data.
     */
    private static String comparisonKey(String path) {
        String decomposed = Normalizer.normalize(path, Normalizer.Form.NFD);
        StringBuilder folded = new StringBuilder(decomposed.length());
        decomposed.codePoints().forEach(
                codePoint -> folded.appendCodePoint(Character.toLowerCase(Character.toUpperCase(codePoint))));
        return Normalizer.normalize(folded, Normalizer.Form.NFC);
    }

    /**
     * The length of the blob of every {@link GitTreeEdit.PutBlob}, by its id, read through
     * {@link RepositoryReader#findBlobSize(ObjectReader, org.eclipse.jgit.lib.AnyObjectId)}, which reads no content of
     * a blob stored whole; JGit 8.0.0 {@code Pack.load} rebuilds a blob stored as a pack delta in memory for its type
     * check;
     * empty when an id names no blob of the repository. It runs before any blob is inserted, so a refused write inserts
     * nothing.
     */
    private static Optional<Map<String, Long>> blobLengths(ObjectReader reader, List<GitTreeEdit> edits)
            throws IOException {
        Map<String, Long> lengths = new HashMap<>();
        for (GitTreeEdit edit : edits) {
            if (edit instanceof GitTreeEdit.PutBlob putBlob && !lengths.containsKey(putBlob.blobId())) {
                OptionalLong length = RepositoryReader.findBlobSize(reader, ObjectId.fromString(putBlob.blobId()));
                if (length.isEmpty()) {
                    return Optional.empty();
                }
                lengths.put(putBlob.blobId(), length.getAsLong());
            }
        }
        return Optional.of(lengths);
    }

    private static void applyEdits(DirCache tree, List<GitTreeEdit> edits, Map<String, Long> blobLengths,
            ObjectInserter inserter) throws IOException {
        DirCacheEditor editor = tree.editor();
        for (GitTreeEdit edit : edits) {
            switch (edit) {
                case GitTreeEdit.Put(String path, byte[] content, GitTreeEdit.Mode mode) -> editor.add(
                        setFile(path, inserter.insert(Constants.OBJ_BLOB, content), content.length, mode));
                case GitTreeEdit.PutBlob(String path, String blobId, GitTreeEdit.Mode mode) -> editor.add(setFile(
                        path, ObjectId.fromString(blobId), Objects.requireNonNull(blobLengths.get(blobId)), mode));
                case GitTreeEdit.Delete(String path) -> editor.add(new DeletePath(path));
            }
        }
        editor.finish();
    }

    /** The edit that sets a path to a blob of a length, as a file of a mode. */
    private static PathEdit setFile(String path, ObjectId blob, long length, GitTreeEdit.Mode mode) {
        FileMode fileMode = fileMode(mode);
        return new PathEdit(path) {
            @Override
            public void apply(DirCacheEntry entry) {
                entry.setFileMode(fileMode);
                entry.setObjectId(blob);
                entry.setLength(length);
            }
        };
    }

    /** The JGit mode of a tree entry a {@link GitTreeEdit.Put} or a {@link GitTreeEdit.PutBlob} writes. */
    private static FileMode fileMode(GitTreeEdit.Mode mode) {
        return switch (mode) {
            case REGULAR_FILE -> FileMode.REGULAR_FILE;
            case EXECUTABLE_FILE -> FileMode.EXECUTABLE_FILE;
            case SYMLINK -> FileMode.SYMLINK;
        };
    }

    /**
     * Signs the commit when the metadata carries a signing. Empty when it was signed or carries none. A signer that set
     * no signature or an invalid {@code gpg.format} of the configuration is the failure. JGit 8.0.0 {@code GpgConfig}
     * reads it through {@code Config.getEnum}, which throws an {@link IllegalArgumentException} for an unknown value.
     * Only that construction is guarded, so an unchecked exception of the caller's signer propagates.
     */
    private static Optional<GitResult<String>> sign(Repository repository, GitCommitMetadata metadata,
            CommitBuilder commit) throws IOException, GitAPIException {
        GitCommitSigning signing = metadata.signing();
        if (signing == null) {
            return Optional.empty();
        }
        GpgConfig config;
        try {
            config = new GpgConfig(repository.getConfig());
        } catch (IllegalArgumentException e) {
            return Optional.of(JGitRepositoryOperations.failure(e));
        }
        signing.signer().signObject(repository, config, commit, metadata.committer(), signing.signingKey(),
                signing.credentials());
        return commit.getGpgSignature() == null ? Optional.of(GitResult.of(GitOutcome.FAILED, NO_SIGNATURE))
                : Optional.empty();
    }

    /**
     * Produces the finished tree of a commit the writer writes (checked against JGit 8.0.0).
     * <p>
     * The writer calls the source once per commit, with the reader and the inserter of that commit, and takes the
     * returned id as the commit's tree as it is. The source inserts every object of the tree through the given
     * inserter and does not flush it: the writer flushes once, after the commit. A source used in a compare-and-swap is
     * called again after a lost race with the tree the concurrent writer left, so it must be free of side effects on
     * references and derive its tree from the tree it is handed, not from a tree it read earlier.
     */
    @FunctionalInterface
    interface GitTreeSource {

        /**
         * Inserts the finished tree and returns its id.
         *
         * @param reader          the reader of the commit's repository
         * @param inserter        the inserter of the commit, not to be flushed by the source
         * @param firstParentTree the tree of the first parent; {@code null} for a root commit
         * @return the id of the inserted tree
         * @throws IOException if reading or inserting an object fails
         */
        ObjectId write(ObjectReader reader, ObjectInserter inserter, @Nullable ObjectId firstParentTree)
                throws IOException;
    }

    /**
     * Builds the tree of a commit inside {@code writeCommit}: the id of the inserted tree, or the outcome that ends
     * the write before the commit is written.
     */
    @FunctionalInterface
    private interface GitTreeBuilder {

        GitResult<ObjectId> build(ObjectReader reader, ObjectInserter inserter, @Nullable ObjectId firstParentTree)
                throws IOException;
    }
}
