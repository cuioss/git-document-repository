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
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;


import org.eclipse.jgit.errors.LargeObjectException;
import org.eclipse.jgit.lib.AnyObjectId;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.ObjectReader;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.merge.MergeStrategy;
import org.eclipse.jgit.merge.ThreeWayMerger;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.revwalk.filter.RevFilter;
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
 * it ({@code RevFilter.MERGE_BASE}), on a walk of {@link RepositoryReader}; two commits without a common ancestor merge
 * against the empty tree, and more than one merge base is a conflict. The merger is handed the tree of the merge base
 * ({@code ThreeWayMerger.setBase}) and the trees of both tips, so it reads no commit. Left to itself, JGit 8.0.0
 * {@code Merger} parses the tips and walks to the merge base on a {@code RevWalk} of its own, which answers a commit
 * that a commit-graph file lists from that file: the parents the file names would select the merge base, and the tree
 * the file names would be merged, the commit object unread. A clean merge inserts the merged tree through the merger's
 * own inserter and flushes it; no commit is written and no reference is moved. The empty tree a merge without a common
 * ancestor is merged against is inserted the same way.
 * <p>
 * Trees that read normally can still be refused by the merger: a path JGit refuses, an entry of a mode without a file
 * type, and two entries of one name in a tree are each a failure ({@link #merge(Repository, String, String)}).
 * <p>
 * The merger reports no conflicting paths, so on failure the library computes them itself, with the walk the merger
 * runs (the package-private {@code conflictingPathsOf}): a path is conflicting
 * when its entry, object id or file mode, differs from the merge base on both sides and differs between the sides.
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
     * {@code DirCacheNameConflictException}); or a tree too large to be read in one piece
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
        List<ObjectId> bases = mergeBases(walk, oursCommit, theirsCommit);
        if (bases.size() > 1) {
            return new MergeResult.NotMerged(GitOutcome.CONFLICT, "merge base: more than one");
        }
        @Nullable ObjectId baseTree = bases.isEmpty() ? null
                : RepositoryReader.parseCommit(walk, bases.getFirst()).getTree();
        TreeMerge merge = mergeTrees(repository, baseTree, oursCommit.getTree(), theirsCommit.getTree());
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

    /**
     * Merges the trees of two tips against the tree of their merge base, the one merge of this class: it checks that
     * each id names a tree, creates the merger and owns the merger's inserter and reader, which it closes however the
     * merge ends, also when the merger never reaches its own cleanup. The reader is that of the inserter, so it sees
     * the empty tree before the flush of a clean merge.
     *
     * @param repository the repository holding the trees
     * @param baseTree   the tree of the merge base; {@code null} for tips without a common ancestor, which merge
     *                   against the empty tree
     * @param ours       the tree of our tip
     * @param theirs     the tree of their tip
     * @return the attempt, with the merged tree of a clean one
     * @throws IOException if a tree is missing, an id names no tree or an object cannot be read
     */
    private static TreeMerge mergeTrees(Repository repository, @Nullable AnyObjectId baseTree, AnyObjectId ours,
            AnyObjectId theirs) throws IOException {
        try (ObjectInserter inserter = repository.newObjectInserter(); ObjectReader reader = inserter.newReader()) {
            if (baseTree != null) {
                requireTree(reader, baseTree);
            }
            requireTree(reader, ours);
            requireTree(reader, theirs);
            // JGit 8.0.0 StrategySimpleTwoWayInCore.newMerger(ObjectInserter, Config) returns a ThreeWayMerger, which
            // the type of the constant, ThreeWayMergeStrategy, declares for a repository only
            ThreeWayMerger merger = (ThreeWayMerger) MergeStrategy.SIMPLE_TWO_WAY_IN_CORE
                    .newMerger(new MergerInserter(inserter, reader), repository.getConfig());
            merger.setBase(baseTree != null ? baseTree : inserter.insert(Constants.OBJ_TREE, new byte[0]));
            Attempt attempt = attempt(merger, ours, theirs);
            return new TreeMerge(attempt, attempt.clean() ? merger.getResultTreeId() : null);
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
     * The inserter of a merger whose resources {@link #mergeTrees} owns: it gives the merger the one reader that
     * method closes. JGit 8.0.0 {@code Merger} takes its reader from {@code ObjectInserter.newReader()} and closes
     * inserter and reader only at the end of {@code mergeImpl}, so neither when {@code ThreeWayMerger.setBase} fails
     * nor when {@code Merger.merge} fails to parse a tip; closing them a second time changes nothing.
     */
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
    }

    /**
     * The merge bases of two commits, read from the commit objects: the first two a walk of {@link RepositoryReader}
     * set to {@code RevFilter.MERGE_BASE} gives, as JGit 8.0.0 {@code Merger.getBaseCommit} asks for them. The walk is
     * a second one over the reader of the first, so the flags of the first stay as they are.
     *
     * @param walk   the walk that parsed both commits
     * @param ours   our commit
     * @param theirs their commit
     * @return no id for two commits without a common ancestor, one for the merge base, two for more than one
     * @throws IOException if a commit cannot be read; one JGit cannot parse included
     */
    private static List<ObjectId> mergeBases(RevWalk walk, RevCommit ours, RevCommit theirs) throws IOException {
        try (RevWalk bases = RepositoryReader.walk(walk.getObjectReader())) {
            bases.setRetainBody(false);
            bases.setRevFilter(RevFilter.MERGE_BASE);
            bases.markStart(RepositoryReader.parseCommit(bases, ours));
            bases.markStart(RepositoryReader.parseCommit(bases, theirs));
            Optional<RevCommit> first = RepositoryReader.next(bases, ours);
            if (first.isEmpty()) {
                return List.of();
            }
            Optional<RevCommit> second = RepositoryReader.next(bases, ours);
            return second.isEmpty() ? List.of(first.get().copy()) : List.of(first.get().copy(), second.get().copy());
        }
    }

    /**
     * The outcome of {@link #attempt}.
     *
     * @param clean     whether the merge is clean; {@code false} for a conflict and for a refusal
     * @param refusedAs the class name of the failure the merger refused the trees with, as a failure detail names it;
     *                  {@code null} when the merger ran to a clean or a conflicting result
     * @since 0.1
     */
    public record Attempt(boolean clean, @Nullable String refusedAs) {

        /**
         * Whether the merger refused the trees.
         *
         * @return whether {@link #refusedAs()} is set
         */
        public boolean refused() {
            return refusedAs != null;
        }
    }

    /**
     * Merges the trees of two tips against the tree of their merge base and reads a refusal as a result, for a caller
     * that asks of trees alone whether the merger refuses them. It is the merge of
     * {@link #merge(Repository, String, String)} from the trees on, with the same refusals
     * ({@link #attempt(ThreeWayMerger, AnyObjectId, AnyObjectId)}): it reads no commit and selects no merge base.
     * <p>
     * The merger, its inserter and its reader are created and closed here, however the merge ends. JGit 8.0.0
     * {@code Merger} closes its inserter and reader at the end of {@code mergeImpl} only, so a merger a caller
     * creates leaves both open when {@code ThreeWayMerger.setBase} fails or a tip cannot be parsed.
     * <p>
     * Each id must name a tree: an id that names another object is an {@code IncorrectObjectTypeException}, because
     * JGit 8.0.0 {@code RevWalk.parseTree} would merge the tree of a commit it is given instead. A clean merge writes
     * the merged tree to the object database, as {@link #merge(Repository, String, String)} does. Without a merge base
     * the empty tree is inserted as well, whatever the merge returns: a repository on disk writes it at once unless it
     * holds it (JGit 8.0.0 {@code ObjectDirectoryInserter.insert} writes a loose object, its {@code flush} does
     * nothing), and no reference names it.
     *
     * @param repository the repository holding the trees
     * @param baseTree   the tree of the merge base; {@code null} for tips without a common ancestor, which merge
     *                   against the empty tree
     * @param ours       the tree of our tip
     * @param theirs     the tree of their tip
     * @return the result of the merge, or the refusal
     * @throws NullPointerException if the repository or the tree of a tip is {@code null}
     * @throws IOException          if a tree is missing, an id names no tree or an object cannot be read
     */
    public static Attempt attempt(Repository repository, @Nullable AnyObjectId baseTree, AnyObjectId ours,
            AnyObjectId theirs) throws IOException {
        Objects.requireNonNull(repository, "repository");
        Objects.requireNonNull(ours, OURS);
        Objects.requireNonNull(theirs, THEIRS);
        return mergeTrees(repository, baseTree, ours, theirs).attempt();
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
     * same name on the other meet as one entry: an entry equal on both sides, or equal to the base on one side, is
     * skipped, a subtree included; any other entry is conflicting when it is no tree on one of the three sides, and is
     * entered when it is a tree on one of them. The rule is therefore the merger's own: an entry, object id or file
     * mode, that differs from the base on both sides and between the sides.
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
                int modeBase = walk.getRawMode(BASE);
                int modeOurs = walk.getRawMode(OURS_TREE);
                int modeTheirs = walk.getRawMode(THEIRS_TREE);
                boolean sidesEqual = modeOurs == modeTheirs && walk.idEqual(OURS_TREE, THEIRS_TREE);
                boolean oursUnchanged = modeBase == modeOurs && walk.idEqual(BASE, OURS_TREE);
                boolean theirsUnchanged = modeBase == modeTheirs && walk.idEqual(BASE, THEIRS_TREE);
                if (sidesEqual || oursUnchanged || theirsUnchanged) {
                    continue;
                }
                if (nonTree(modeBase) || nonTree(modeOurs) || nonTree(modeTheirs)) {
                    paths.add(walk.getPathString());
                }
                if (walk.isSubtree()) {
                    walk.enterSubtree();
                }
            }
        }
        return paths;
    }

    private static boolean nonTree(int mode) {
        return mode != 0 && !FileMode.TREE.equals(mode);
    }

    private static MergeResult notMerged(Exception e) {
        GitResult<String> failure = JGitRepositoryOperations.failure(e);
        return new MergeResult.NotMerged(failure.outcome(), Objects.requireNonNull(failure.detail()));
    }
}
