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
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;


import de.cuioss.git.document.core.RepositoryReader.PathEntry;
import de.cuioss.git.document.core.RepositoryReader.TreeEntries;
import org.eclipse.jgit.errors.CorruptObjectException;
import org.eclipse.jgit.errors.LargeObjectException;
import org.eclipse.jgit.lib.AnyObjectId;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.ObjectLoader;
import org.eclipse.jgit.lib.ObjectReader;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.merge.MergeStrategy;
import org.eclipse.jgit.merge.ThreeWayMerger;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.treewalk.EmptyTreeIterator;
import org.eclipse.jgit.treewalk.NameConflictTreeWalk;
import org.jspecify.annotations.Nullable;

/**
 * Merges two commits at path level, in core, without a working tree (GDR-CORE-6; checked against JGit 8.0.0).
 * <p>
 * The merge runs JGit's {@code MergeStrategy.SIMPLE_TWO_WAY_IN_CORE} on a {@link ThreeWayMerger}, never the recursive
 * strategy (ADR-0001): no textual content is merged. JGit 8.0.0 {@code StrategySimpleTwoWayInCore.InCoreMerger} walks
 * the merge base and both tips with a {@code NameConflictTreeWalk}: an entry equal on both sides, or unchanged on one
 * side, is taken as it is, a whole subtree included; a subtree changed on both sides is entered; any other entry that
 * is no tree on one of the three sides is a conflict, a file on one side and a directory on the other included.
 * <p>
 * The merge base is the one merge base of the two commits, selected as JGit 8.0.0 {@code Merger.getBaseCommit} selects
 * it ({@code RevFilter.MERGE_BASE}), by the one merge-base walk of the libraries, {@link RepositoryReader#mergeBases};
 * two commits without a common ancestor merge against the empty tree, and more than one merge base is a conflict.
 * The merger is handed the tree of the merge base ({@code ThreeWayMerger.setBase}) and the trees of both tips, so it
 * reads no commit. Left to itself, JGit 8.0.0
 * {@code Merger} parses the tips and walks to the merge base on a {@code RevWalk} of its own, which answers a commit
 * that a commit-graph file lists from that file: the parents the file names would select the merge base, and the tree
 * the file names would be merged, the commit object unread. A clean merge inserts the merged tree through the merger's
 * own inserter and flushes it; no commit is written and no reference is moved. The empty tree a merge without a common
 * ancestor is merged against is given to the merger from memory and never written.
 * <p>
 * {@link #mergedFiles} answers what a merge of two commits gives a set of files, for a caller that judges a merge
 * another tool wrote. It runs the same merger for its refusals and writes no object at all.
 * <p>
 * Trees that read normally can still be refused by the merger: a path JGit refuses, an entry of a mode without a file
 * type, and two entries of one name in a tree are each a failure ({@link #merge(Repository, String, String)}).
 * <p>
 * The merger reports no conflicting paths, so on failure the library computes them itself, with the walk the merger
 * runs (the package-private {@code conflictingPathsOf}): a path is conflicting
 * when its entry, object id or file mode, differs from the merge base on both sides and differs between the sides. That
 * decision on one path ({@code side}) is written once, for the conflicting paths and for {@link #mergedFiles}.
 * <p>
 * A detail names the field and the reason, never a path or content (GDR-NFR-3); a failure detail names the exception
 * class only.
 *
 * @since 0.1
 */
public final class InCoreMerger {

    /** The input field of our commit. */
    private static final String OURS = "ours";

    /** The input field of their commit. */
    private static final String THEIRS = "theirs";

    /** The tree positions of the walk over the merge base and the two tips. */
    private static final int BASE = 0;
    private static final int OURS_TREE = 1;
    private static final int THEIRS_TREE = 2;

    /** Creates the merger. It holds no state, so one instance may serve every repository and thread. */
    public InCoreMerger() {
        // stateless
    }

    /**
     * Merges two commits at path level.
     * <p>
     * The results:
     * <ul>
     * <li>{@link MergeResult.Merged}: the merge is clean; the value is the full id of the merged tree, written to the
     * object database;</li>
     * <li>{@link MergeResult.Conflicting}: the merge conflicts; the value is every conflicting path, sorted;</li>
     * <li>{@link MergeResult.NotMerged} with {@link GitOutcome#NOT_FOUND}: a commit id is no full commit id or no
     * commit of the repository (the id of an annotated tag or a tree included); the detail names the field
     * ({@code ours} or {@code theirs});</li>
     * <li>{@link MergeResult.NotMerged} with {@link GitOutcome#CONFLICT}: the commits have more than one merge base;
     * detail {@code merge base: more than one}, no paths, because none were computed;</li>
     * <li>{@link MergeResult.NotMerged} with {@link GitOutcome#FAILED}: an I/O failure; a tree of the merge base or a
     * tip that the merger refuses, which JGit 8.0.0 {@code StrategySimpleTwoWayInCore} reports with an unchecked
     * exception while it builds a {@code DirCacheEntry} per entry it takes: a path JGit refuses, such as {@code .GIT}
     * or {@code git~1} (the entry's path check throws an {@code InvalidPathException}), an entry of a mode without a
     * file type, such as {@code 644} ({@code DirCacheEntry.setFileMode} throws an {@code IllegalArgumentException}),
     * or two entries of one name, two files or a file and a directory ({@code DirCacheBuilder} throws an
     * {@code IllegalStateException}, for a file and a directory its subclass
     * {@code DirCacheNameConflictException}); a tree above the bound ({@link TreeBound},
     * {@code TreeTooLargeException}), measured before the merger reads it, or a merged tree above it; or
     * a tree too large to be read in one piece
     * ({@code LargeObjectException}: JGit 8.0.0 {@code CanonicalTreeParser.reset} reads a tree through
     * {@code ObjectLoader.getCachedBytes()}, which throws it above the streaming threshold: {@link #attempt} maps it
     * for the tree reads of JGit 8.0.0 {@code StrategySimpleTwoWayInCore}, and the catch of
     * {@code LargeObjectException} here for those of the walk of the conflicting paths, neither of which
     * {@link RepositoryReader} wraps); or a tip, a merge base or a commit between them that JGit cannot parse, read
     * through {@link RepositoryReader} before the merger runs ({@code CorruptObjectException}, with the JGit exception
     * as its cause); or a tip or a merge base whose tree line names an object that is no tree
     * ({@code IncorrectObjectTypeException}), which JGit 8.0.0 {@code RevWalk.parseTree} would replace by the tree of
     * the commit it names. The detail names the exception class only, never its message, which names the path.</li>
     * </ul>
     *
     * @param repository the repository holding both commits
     * @param ours       the full id of our commit
     * @param theirs     the full id of their commit
     * @return the merged tree, the conflicting paths, or the outcome that prevented the merge
     * @throws NullPointerException if an argument is {@code null}
     */
    public MergeResult merge(Repository repository, String ours, String theirs) {
        Objects.requireNonNull(repository, "repository");
        Objects.requireNonNull(ours, OURS);
        Objects.requireNonNull(theirs, THEIRS);
        if (!GitIdentity.isFullCommitId(ours)) {
            return new MergeResult.NotMerged(GitOutcome.NOT_FOUND, OURS + ": not a full commit id");
        }
        if (!GitIdentity.isFullCommitId(theirs)) {
            return new MergeResult.NotMerged(GitOutcome.NOT_FOUND, THEIRS + ": not a full commit id");
        }
        try (RevWalk walk = RepositoryReader.walk(repository)) {
            Optional<RevCommit> oursCommit = JGitRepositoryOperations.parseCommit(walk, ours);
            if (oursCommit.isEmpty()) {
                return new MergeResult.NotMerged(GitOutcome.NOT_FOUND, OURS + ": not found");
            }
            Optional<RevCommit> theirsCommit = JGitRepositoryOperations.parseCommit(walk, theirs);
            if (theirsCommit.isEmpty()) {
                return new MergeResult.NotMerged(GitOutcome.NOT_FOUND, THEIRS + ": not found");
            }
            return mergeParsed(repository, walk, oursCommit.get(), theirsCommit.get());
        } catch (IOException | LargeObjectException e) {
            return notMerged(e);
        }
    }

    /**
     * Merges two parsed commits of the repository, see {@link #merge(Repository, String, String)} for the results.
     *
     * @param repository   the repository holding both commits
     * @param walk         the walk that parsed both commits
     * @param oursCommit   our commit
     * @param theirsCommit their commit
     * @return the merged tree, the conflicting paths, or the outcome that prevented the merge
     * @throws IOException           if an object cannot be read; a commit JGit cannot parse included
     * @throws LargeObjectException  if a tree of the conflicting paths is too large to be read in one piece
     */
    private static MergeResult mergeParsed(Repository repository, RevWalk walk, RevCommit oursCommit,
            RevCommit theirsCommit) throws IOException {
        List<ObjectId> bases = RepositoryReader.mergeBases(walk.getObjectReader(), oursCommit, theirsCommit);
        if (bases.size() > 1) {
            return new MergeResult.NotMerged(GitOutcome.CONFLICT, "merge base: more than one");
        }
        @Nullable ObjectId baseTree = bases.isEmpty() ? null
                : RepositoryReader.parseCommit(walk, bases.getFirst()).getTree();
        TreeMerge merge = writeMerge(repository, baseTree, oursCommit.getTree(), theirsCommit.getTree());
        @Nullable String refusedAs = merge.attempt().refusedAs();
        if (refusedAs != null) {
            return new MergeResult.NotMerged(GitOutcome.FAILED, refusedAs);
        }
        @Nullable ObjectId merged = merge.tree();
        if (merged != null) {
            return new MergeResult.Merged(merged.name());
        }
        try (ObjectReader reader = repository.newObjectReader()) {
            List<String> paths = conflictingPathsOf(reader, baseTree, oursCommit.getTree(), theirsCommit.getTree());
            return paths.isEmpty() ? new MergeResult.NotMerged(GitOutcome.CONFLICT, "merge: no conflicting path")
                    : new MergeResult.Conflicting(paths);
        }
    }

    /**
     * The outcome of {@link #mergeTrees}.
     *
     * @param attempt the result of the merge, or the refusal
     * @param tree    the merged tree of a clean merge, {@code null} otherwise
     */
    private record TreeMerge(Attempt attempt, @Nullable ObjectId tree) {
    }

    /** Merges the trees of two tips and writes the merged tree of a clean merge to the object database. */
    private static TreeMerge writeMerge(Repository repository, @Nullable AnyObjectId baseTree, AnyObjectId ours,
            AnyObjectId theirs) throws IOException {
        try (ObjectInserter inserter = repository.newObjectInserter(); ObjectReader reader = inserter.newReader()) {
            var objects = new MergerReader(reader);
            TreeMerge merge = mergeTrees(repository, new MergerInserter(inserter, objects), objects, baseTree, ours,
                    theirs);
            @Nullable ObjectId merged = merge.tree();
            if (merged != null) {
                // two trees within the bound may give one above it, which nothing could read
                new TreeBound().require(objects, merged);
            }
            return merge;
        } catch (TreeTooLargeException e) {
            return new TreeMerge(new Attempt(false, JGitRepositoryOperations.failureName(e)), null);
        }
    }

    /**
     * Merges the trees of two tips against the tree of their merge base, the one merge of this class: it checks that
     * each id names a tree and creates the merger over the inserter and the reader of the caller, who closes both
     * however the merge ends.
     *
     * @param repository the repository holding the trees, for its configuration
     * @param inserter   the inserter of the merger, which gives it {@code reader}
     * @param reader     the reader of the merger
     * @param baseTree   the tree of the merge base; {@code null} for tips without a common ancestor, which merge
     *                   against the empty tree
     * @param ours       the tree of our tip
     * @param theirs     the tree of their tip
     * @return the attempt, with the merged tree of a clean one
     * @throws IOException if a tree is missing, an id names no tree or an object cannot be read
     */
    private static TreeMerge mergeTrees(Repository repository, ObjectInserter inserter, MergerReader reader,
            @Nullable AnyObjectId baseTree, AnyObjectId ours, AnyObjectId theirs) throws IOException {
        if (baseTree != null) {
            requireTree(reader.delegate(), baseTree);
        }
        requireTree(reader.delegate(), ours);
        requireTree(reader.delegate(), theirs);
        Optional<Attempt> refused = refuseUnbounded(reader, baseTree, ours, theirs);
        if (refused.isPresent()) {
            return new TreeMerge(refused.get(), null);
        }
        // JGit 8.0.0 StrategySimpleTwoWayInCore.newMerger(ObjectInserter, Config) returns a ThreeWayMerger, which
        // the type of the constant, ThreeWayMergeStrategy, declares for a repository only
        ThreeWayMerger merger = (ThreeWayMerger) MergeStrategy.SIMPLE_TWO_WAY_IN_CORE.newMerger(inserter,
                repository.getConfig());
        merger.setBase(baseTree != null ? baseTree : Constants.EMPTY_TREE_ID);
        Attempt attempt = attempt(merger, ours, theirs);
        return new TreeMerge(attempt, attempt.clean() ? merger.getResultTreeId() : null);
    }

    /**
     * Refuses trees above the bound ({@link TreeBound}) before the merger reads them: JGit 8.0.0
     * {@code StrategySimpleTwoWayInCore} builds an entry for every path of the merged tree and enters every level. A
     * tree too large to be read in one piece is the refusal it is for the merger ({@link #attempt(ThreeWayMerger,
     * AnyObjectId, AnyObjectId)}).
     * <p>
     * The base is measured too, although no tip holds what only the base does: in a directory the tips hold differently
     * the merger reads every entry the base has there, and one wide directory of the base may lie at every path of the
     * tips.
     *
     * @return the refusal, or empty when every tree is within the bound
     * @throws IOException if a tree is missing or malformed or cannot be read
     */
    private static Optional<Attempt> refuseUnbounded(ObjectReader reader, @Nullable AnyObjectId baseTree,
            AnyObjectId ours, AnyObjectId theirs) throws IOException {
        var bound = new TreeBound();
        try {
            if (baseTree != null) {
                bound.require(reader, baseTree);
            }
            bound.require(reader, ours);
            bound.require(reader, theirs);
            return Optional.empty();
        } catch (TreeTooLargeException e) {
            return Optional.of(new Attempt(false, JGitRepositoryOperations.failureName(e)));
        } catch (CorruptObjectException e) {
            if (e.getCause() instanceof LargeObjectException large) {
                return Optional.of(new Attempt(false, JGitRepositoryOperations.failureName(large)));
            }
            throw e;
        }
    }

    /**
     * Refuses an id a commit names as its tree that is no tree. A commit is parsed without a look at the object its
     * tree line names, and JGit 8.0.0 {@code RevWalk.parseTree}, with which the merger parses its base and its tips,
     * takes the tree of a commit it is given instead, so the merger would merge a tree the commit does not name.
     *
     * @param reader the reader of the merge
     * @param tree   the id a commit names as its tree
     * @throws IOException if the object is missing, is no tree ({@code IncorrectObjectTypeException}) or cannot be read
     */
    private static void requireTree(ObjectReader reader, AnyObjectId tree) throws IOException {
        RepositoryReader.read(tree, Constants.TYPE_TREE, () -> reader.open(tree, Constants.OBJ_TREE));
    }

    /**
     * The reader of a merger, over a reader its caller closes. It answers the empty tree from memory, so a merge without
     * a merge base needs no such object in the repository, and it stays open when the merger closes it: JGit 8.0.0
     * {@code Merger} closes its inserter and its reader only at the end of {@code mergeImpl}, so neither when
     * {@code ThreeWayMerger.setBase} fails nor when {@code Merger.merge} fails to parse a tip, and the caller closes both
     * in every case.
     * <p>
     * Checked against JGit 8.0.0: {@code ObjectReader.Filter.open(AnyObjectId)} calls the delegate directly, so both
     * {@code open} methods are overridden.
     */
    private static final class MergerReader extends ObjectReader.Filter {

        private final ObjectReader reader;

        MergerReader(ObjectReader reader) {
            this.reader = reader;
        }

        @Override
        protected ObjectReader delegate() {
            return reader;
        }

        @Override
        public ObjectLoader open(AnyObjectId id) throws IOException {
            return isEmptyTree(id) ? emptyTree() : reader.open(id);
        }

        @Override
        public ObjectLoader open(AnyObjectId id, int typeHint) throws IOException {
            return isEmptyTree(id) ? emptyTree() : reader.open(id, typeHint);
        }

        @Override
        public void close() {
            // the caller of the merge closes the reader
        }

        private static boolean isEmptyTree(AnyObjectId id) {
            return AnyObjectId.isEqual(id, Constants.EMPTY_TREE_ID);
        }

        private static ObjectLoader emptyTree() {
            return new ObjectLoader.SmallObject(Constants.OBJ_TREE, new byte[0]);
        }
    }

    /** The inserter of a merger that writes: the caller's inserter, with the reader of the merge, closed by the caller. */
    private static final class MergerInserter extends ObjectInserter.Filter {

        private final ObjectInserter inserter;
        private final ObjectReader reader;

        MergerInserter(ObjectInserter inserter, ObjectReader reader) {
            this.inserter = inserter;
            this.reader = reader;
        }

        @Override
        protected ObjectInserter delegate() {
            return inserter;
        }

        @Override
        public ObjectReader newReader() {
            return reader;
        }

        @Override
        public void close() {
            // the caller of the merge closes the inserter
        }
    }

    /**
     * The inserter of a merger that writes nothing: it computes the id of an object and drops its content. JGit 8.0.0
     * {@code StrategySimpleTwoWayInCore} inserts the merged tree with its subtrees at the end of a clean merge and reads
     * none of them back. {@code ObjectInserter.Formatter} alone does not serve: it refuses {@code insert} and
     * {@code newReader} with an {@code UnsupportedOperationException}.
     */
    private static final class UnwrittenInserter extends ObjectInserter.Formatter {

        private final ObjectReader reader;

        UnwrittenInserter(ObjectReader reader) {
            this.reader = reader;
        }

        @Override
        public ObjectId insert(int objectType, long length, InputStream in) throws IOException {
            return idFor(objectType, length, in);
        }

        @Override
        public ObjectReader newReader() {
            return reader;
        }
    }

    /**
     * The outcome of an attempt.
     *
     * @param clean     whether the merge is clean; {@code false} for a conflict and for a refusal
     * @param refusedAs the class name of the failure the merger refused the trees with, as a failure detail names it;
     *                  {@code null} when the merger ran to a clean or a conflicting result
     */
    record Attempt(boolean clean, @Nullable String refusedAs) {

        /** Whether the merger refused the trees: whether {@link #refusedAs()} is set. */
        boolean refused() {
            return refusedAs != null;
        }
    }

    /**
     * Merges the trees of two tips against the tree of their merge base and reads a refusal as a result, writing
     * nothing. It is the merge of {@link #merge(Repository, String, String)} from the trees on, with the same refusals
     * ({@link #attempt(ThreeWayMerger, AnyObjectId, AnyObjectId)}) but that of a merged tree above the bound, since no
     * merged tree is there to measure: it reads no commit and selects no merge base.
     * Neither the merged tree of a clean merge nor the empty tree of a merge without a merge base reaches the object
     * database ({@link UnwrittenInserter}, {@link MergerReader}).
     * <p>
     * Each id must name a tree: an id that names another object is an {@code IncorrectObjectTypeException}, because
     * JGit 8.0.0 {@code RevWalk.parseTree} would merge the tree of a commit it is given instead.
     *
     * @param repository the repository holding the trees, for its configuration
     * @param reader     the reader of the trees, left open
     * @param baseTree   the tree of the merge base; {@code null} for tips without a common ancestor, which merge
     *                   against the empty tree
     * @param ours       the tree of our tip
     * @param theirs     the tree of their tip
     * @return the result of the merge, or the refusal
     * @throws IOException if a tree is missing, an id names no tree or an object cannot be read
     */
    static Attempt attempt(Repository repository, ObjectReader reader, @Nullable AnyObjectId baseTree, AnyObjectId ours,
            AnyObjectId theirs) throws IOException {
        var objects = new MergerReader(reader);
        return mergeTrees(repository, new UnwrittenInserter(objects), objects, baseTree, ours, theirs).attempt();
    }

    /**
     * What the merge of two commits gives a set of files, by the rules of {@link #merge(Repository, String, String)}:
     * the entry one side gives a file that merges clean, and the entry of either side for a file that conflicts. A file
     * without an entry on that side is {@link PathEntry#ABSENT}. Nothing is written: no merged tree, no empty tree and
     * no reference.
     * <p>
     * A file conflicts when what the trees hold at its path, object id or file mode, differs from the merge base on both
     * sides and between the sides, and one of the three is no directory. A mode-only change on both sides to different
     * modes conflicts, and so does a file on one side against a directory of its name on the other, where the merge base
     * holds neither: the entries of the file are then the file and {@link PathEntry#ABSENT}, since a directory is no
     * file. No file content is merged, so two changes of one file conflict also where their lines would merge.
     * <p>
     * There is no such answer when the commits have more than one merge base, and when the merger refuses their trees: a
     * path or a mode it rejects, two entries of one name, a tree above the bound or one too large to be read in one
     * piece ({@link #merge(Repository, String, String)} names each). The files are not read then.
     *
     * @param repository the repository holding both commits
     * @param reader     the reader of every commit and tree, left open
     * @param ours       our commit, parsed
     * @param theirs     their commit, parsed
     * @param paths      the paths of the files, each a buffer of the bytes a tree holds
     * @return the possible entries of each file, one or two; empty when the commits have more than one merge base or the
     *         merger refuses their trees
     * @throws org.eclipse.jgit.errors.CorruptObjectException if a commit or a tree of the merge is malformed, with the
     *                                                        JGit exception as its cause
     * @throws IOException                                    if an object cannot be read, a tree is missing or the tree
     *                                                        line of a commit names an object that is no tree
     * @throws NullPointerException                           if an argument is {@code null}
     * @since 0.1
     */
    public static Optional<Map<ByteBuffer, Set<PathEntry>>> mergedFiles(Repository repository, ObjectReader reader,
            RevCommit ours, RevCommit theirs, Set<ByteBuffer> paths) throws IOException {
        Objects.requireNonNull(repository, "repository");
        Objects.requireNonNull(reader, "reader");
        Objects.requireNonNull(ours, OURS);
        Objects.requireNonNull(theirs, THEIRS);
        Objects.requireNonNull(paths, "paths");
        List<ObjectId> bases = RepositoryReader.mergeBases(reader, ours, theirs);
        if (bases.size() > 1) {
            return Optional.empty();
        }
        @Nullable ObjectId baseTree = bases.isEmpty() ? null : treeOf(reader, bases.getFirst());
        // JGit's merger reads the trees where RepositoryReader cannot wrap them: a tree that ends inside an entry is
        // converted here
        Attempt attempt = RepositoryReader.read(ours, Constants.TYPE_TREE,
                () -> attempt(repository, reader, baseTree, ours.getTree(), theirs.getTree()));
        if (attempt.refused()) {
            return Optional.empty();
        }
        TreeEntries base = baseTree == null ? new TreeEntries(Map.of(), Map.of(), Set.of())
                : RepositoryReader.findEntries(reader, baseTree, paths);
        TreeEntries left = RepositoryReader.findEntries(reader, ours.getTree(), paths);
        TreeEntries right = RepositoryReader.findEntries(reader, theirs.getTree(), paths);
        Map<ByteBuffer, Set<PathEntry>> merged = new HashMap<>();
        for (ByteBuffer path : paths) {
            Set<PathEntry> entries = new HashSet<>();
            Side side = side(base.any(path), left.any(path), right.any(path));
            if (side != Side.THEIRS) {
                entries.add(left.file(path));
            }
            if (side == Side.THEIRS || side == Side.CONFLICT) {
                entries.add(right.file(path));
            }
            merged.put(path, Set.copyOf(entries));
        }
        return Optional.of(Map.copyOf(merged));
    }

    /** The tree of a commit, by its id. */
    private static ObjectId treeOf(ObjectReader reader, ObjectId commit) throws IOException {
        try (RevWalk walk = RepositoryReader.walk(reader)) {
            return RepositoryReader.parseCommit(walk, commit).getTree().copy();
        }
    }

    /**
     * Runs a merger over two tips and reads a refusal as a result: the one place that names which failures of JGit
     * 8.0.0's merger on trees that read normally are a refusal (checked against JGit 8.0.0).
     * <p>
     * The refusals are the unchecked failures of {@code DirCacheBuilder} and {@code DirCacheEntry}: an
     * {@code IllegalStateException} for two entries of one name, two files ("Duplicate stages not allowed") or a file
     * and a directory (its subclass {@code DirCacheNameConflictException}), and an {@code IllegalArgumentException}
     * from {@code DirCacheEntry.setFileMode} for a mode without a file type, such as 644, and as its subclass
     * {@code InvalidPathException} from the {@code DirCacheEntry} constructor for a path it rejects. A tree too large
     * to be read in one piece is a refusal as well: the merger reads every tree it walks through
     * {@code CanonicalTreeParser.reset}, which calls {@code ObjectLoader.getCachedBytes()} and throws the unchecked
     * {@link LargeObjectException} above the streaming threshold, a read {@link RepositoryReader} does not wrap, so its
     * one mapping lives here. Every other exception propagates.
     *
     * @param merger the merger; for tips that are trees, one whose base is set
     * @param ours   our tip
     * @param theirs their tip
     * @return the result of the merge, or the refusal
     * @throws NullPointerException if an argument is {@code null}
     * @throws IOException          if an object cannot be read
     */
    static Attempt attempt(ThreeWayMerger merger, AnyObjectId ours, AnyObjectId theirs) throws IOException {
        Objects.requireNonNull(merger, "merger");
        Objects.requireNonNull(ours, OURS);
        Objects.requireNonNull(theirs, THEIRS);
        try {
            return new Attempt(merger.merge(ours, theirs), null);
        } catch (IllegalStateException | IllegalArgumentException | LargeObjectException e) {
            return new Attempt(false, JGitRepositoryOperations.failureName(e));
        }
    }

    /**
     * Computes the conflicting paths of a merge with the walk JGit 8.0.0 {@code StrategySimpleTwoWayInCore} runs.
     * <p>
     * A {@link NameConflictTreeWalk} over the merge base and both tips, so a file on one side and a directory of the
     * same name on the other meet as one entry: an entry one side gives ({@link #side}) is skipped, a subtree included;
     * any other entry is conflicting when it is no tree on one of the three sides, and is entered when it is a tree on
     * one of them. The merge has measured the three trees ({@link TreeBound}), so the walk visits a bounded number of
     * entries.
     *
     * @param reader     the reader of the repository
     * @param baseTree   the tree of the merge base; {@code null} when the commits have no common ancestor
     * @param oursTree   the tree of our commit
     * @param theirsTree the tree of their commit
     * @return the conflicting paths in the walk's order
     * @throws IOException if a tree cannot be read
     */
    static List<String> conflictingPathsOf(ObjectReader reader, @Nullable AnyObjectId baseTree, AnyObjectId oursTree,
            AnyObjectId theirsTree) throws IOException {
        List<String> paths = new ArrayList<>();
        try (NameConflictTreeWalk walk = new NameConflictTreeWalk(reader)) {
            if (baseTree == null) {
                walk.addTree(new EmptyTreeIterator());
            } else {
                walk.addTree(baseTree);
            }
            walk.addTree(oursTree);
            walk.addTree(theirsTree);
            while (walk.next()) {
                Side side = side(entry(walk, BASE), entry(walk, OURS_TREE), entry(walk, THEIRS_TREE));
                if (side == Side.OURS || side == Side.THEIRS) {
                    continue;
                }
                if (side == Side.CONFLICT) {
                    paths.add(walk.getPathString());
                }
                if (walk.isSubtree()) {
                    walk.enterSubtree();
                }
            }
        }
        return paths;
    }

    /** The entry of one tree of a walk, {@link PathEntry#ABSENT} where the tree holds none. */
    private static PathEntry entry(NameConflictTreeWalk walk, int tree) {
        return new PathEntry(walk.getRawMode(tree), walk.getObjectId(tree));
    }

    /** What a merge at path level takes for one entry. */
    private enum Side {

        /** Our entry: equal on both sides, or changed on ours only. */
        OURS,

        /** Their entry: changed on theirs only. */
        THEIRS,

        /** Neither: changed on both sides differently, and no directory on one of the three. */
        CONFLICT,

        /** A directory changed on both sides: decided by the entries below it. */
        DIRECTORY
    }

    /**
     * The rule of the merge for one entry, that of JGit 8.0.0 {@code StrategySimpleTwoWayInCore.InCoreMerger.mergeImpl}:
     * an entry, object id and file mode, equal on both sides is taken as it is, and one equal to the base on one side is
     * taken from the other; any other is a conflict when it is no directory in one of the three trees.
     *
     * @param base   the entry of the merge base, {@link PathEntry#ABSENT} for none, as for the two sides
     * @param ours   our entry
     * @param theirs their entry
     * @return the side the merge takes
     */
    private static Side side(PathEntry base, PathEntry ours, PathEntry theirs) {
        if (ours.equals(theirs) || theirs.equals(base)) {
            return Side.OURS;
        }
        if (ours.equals(base)) {
            return Side.THEIRS;
        }
        return nonTree(base) || nonTree(ours) || nonTree(theirs) ? Side.CONFLICT : Side.DIRECTORY;
    }

    private static boolean nonTree(PathEntry entry) {
        return entry.rawMode() != 0 && !FileMode.TREE.equals(entry.rawMode());
    }

    private static MergeResult notMerged(Exception e) {
        GitResult<String> failure = JGitRepositoryOperations.failure(e);
        return new MergeResult.NotMerged(failure.outcome(), Objects.requireNonNull(failure.detail()));
    }
}
