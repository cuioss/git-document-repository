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
package de.cuioss.git.document.store;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Function;


import de.cuioss.git.document.core.GitResult;
import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.core.RepositoryReader;
import de.cuioss.git.document.core.RepositoryReader.ChangeType;
import de.cuioss.git.document.core.RepositoryReader.PathChange;
import org.eclipse.jgit.errors.CorruptObjectException;
import org.eclipse.jgit.lib.AnyObjectId;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectChecker;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.ObjectReader;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevTree;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.treewalk.TreeWalk;
import org.eclipse.jgit.treewalk.filter.PathFilter;
import org.jspecify.annotations.Nullable;

/**
 * The tree reads of one attempt of an {@link ExplicitSave} (GDR-STORE-3, GDR-STORE-4, GDR-STORE-5): the paths the
 * draft changed, the conflicts of those paths with the fetched base, the edits of the draft, the check whether the
 * edits leave the base's tree as it is, and the read-only {@link View} the per-attempt step reads. It writes nothing.
 * <p>
 * Every commit parse and commit walk, and every read of a tree of the draft or of the base, goes through
 * {@link RepositoryReader}, which turns JGit's unchecked parse failure into a {@link CorruptObjectException} keeping it
 * as the cause. The edits of the draft reference its blobs by id ({@link GitTreeEdit.PutBlob}), so no blob is read to
 * save it; a blob is read only for the step's {@link View}, bounded by {@link ExplicitSave#BLOB_LIMIT}
 * ({@link ExplicitSave#readBlob}). The split from {@link ExplicitSave} keeps its behaviour; the save decides, these
 * methods read.
 */
final class SaveTrees {

    /** The reader of the changes between two commits, stateless. */
    private static final RepositoryReader READER = new RepositoryReader();

    /** The name of the object type a tree read reports. */
    private static final String TREE = "tree";

    /** The detail of a changed path the draft tree does not hold, which the diff of the draft never reports. */
    private static final String CHANGED_PATH_ON_DRAFT = "a changed path exists on the draft";

    private SaveTrees() {
    }

    /**
     * The paths the draft changed: since the draft commit a former save applied ({@link AppliedDrafts}); otherwise between the merge base of draft tip and base and the draft tip ({@link RepositoryReader#changes}), or
     * every entry of the draft tree when there is no merge base ({@link #entries}).
     *
     * @param repository the clone
     * @param draft      the draft commit
     * @param base       the base commit; {@code null} for none
     * @param applied    the draft commit a former save applied, which the draft descends from; {@code null} for none
     * @return the changed paths, or the non-success of {@link RepositoryReader#changes}
     * @throws IOException if a commit or a tree cannot be read
     */
    static GitResult<List<PathChange>> changes(Repository repository, RevCommit draft, @Nullable RevCommit base,
            @Nullable ObjectId applied) throws IOException {
        // RepositoryReader.changes returns a commit or tree JGit cannot parse as FAILED itself
        if (applied != null) {
            return READER.changes(repository, applied.name(), draft.name());
        }
        @Nullable ObjectId mergeBase = base == null ? null : mergeBase(repository, draft, base);
        if (mergeBase != null) {
            return READER.changes(repository, mergeBase.name(), draft.name());
        }
        RevTree tree = draft.getTree();
        return GitResult.ok(RepositoryReader.read(tree, TREE, () -> entries(repository, tree)));
    }

    /**
     * Every entry of a tree but a directory, each as an added path: a regular or executable file, a symbolic link and
     * a gitlink alike, so {@link #edits} sees a gitlink and keeps the mode of a symbolic link. A recursive
     * {@link TreeWalk} of JGit 8.0.0 enters only subtrees (mode {@code 040000}); a gitlink (mode {@code 160000}) is
     * returned as an entry and never entered. No blob is read.
     */
    private static List<PathChange> entries(Repository repository, RevTree tree) throws IOException {
        List<PathChange> entries = new ArrayList<>();
        try (TreeWalk walk = RepositoryReader.treeWalk(repository)) {
            walk.addTree(tree);
            walk.setRecursive(true);
            while (walk.next()) {
                entries.add(new PathChange(walk.getPathString(), ChangeType.ADDED));
            }
        }
        return entries;
    }

    /**
     * The merge base of the draft and the base, {@code null} without a common commit: the first of the one merge-base
     * walk of {@code git-core} ({@link RepositoryReader#mergeBases}), the newest of several.
     */
    private static @Nullable ObjectId mergeBase(Repository repository, RevCommit draft, RevCommit base)
            throws IOException {
        try (ObjectReader reader = repository.newObjectReader()) {
            List<ObjectId> bases = RepositoryReader.mergeBases(reader, draft, base);
            return bases.isEmpty() ? null : bases.getFirst();
        }
    }

    /**
     * The conflicts of a draft no former save of which the target branch holds unsettled
     * ({@link #conflicts(Repository, List, Map, RevCommit, List)} without such a save).
     *
     * @param repository the clone
     * @param changed    the paths the draft changed
     * @param expected   the expected blob id per path; the zero id expects the path to be absent
     * @param base       the base commit; {@code null} for none
     * @return the conflicting paths, in the order of {@code changed}
     * @throws IOException if a tree of the base cannot be read
     */
    static List<String> conflicts(Repository repository, List<PathChange> changed, Map<String, ObjectId> expected,
            @Nullable RevCommit base) throws IOException {
        return conflicts(repository, changed, expected, base, List.of());
    }

    /**
     * Every changed path with an expected blob id that differs from the path's blob on the base, and every written
     * path that overlaps the base as a file and a directory in a way the draft did not resolve.
     * <p>
     * The caller's own saves are no conflict (GDR-STORE-5): where a former save of the draft is on the base although
     * its answer never reached the caller, the caller still expects what it loaded before that save. So a path is as
     * expected also when the base holds the blob such a save commit wrote to it, a deletion included. A path one of
     * these save commits wrote is compared although the draft did not change it since, so a change somebody else made
     * to it after the caller's save is a conflict of the repeat and not passed over.
     *
     * @param repository the clone
     * @param changed    the paths the draft changed
     * @param expected   the expected blob id per path; the zero id expects the path to be absent
     * @param base       the base commit; {@code null} for none
     * @param own        the save commits of former saves of the draft that the base holds unsettled
     *                   ({@link AppliedDrafts#published}), possibly none
     * @return the conflicting paths: those of {@code changed} in its order, then the others in the order of their names
     * @throws IOException if a tree of the base or of a save commit cannot be read
     */
    static List<String> conflicts(Repository repository, List<PathChange> changed, Map<String, ObjectId> expected,
            @Nullable RevCommit base, List<RevCommit> own) throws IOException {
        Set<String> changedPaths = new HashSet<>();
        changed.forEach(change -> changedPaths.add(change.path()));
        List<String> conflicts = new ArrayList<>();
        for (PathChange change : changed) {
            ObjectId expectation = expected.get(change.path());
            boolean differs = expectation != null && !asExpected(repository, change.path(), expectation, base, own);
            boolean overlaps = change.type() != ChangeType.DELETED && base != null
                    && overlaps(repository, change.path(), changedPaths, base.getTree());
            if (differs || overlaps) {
                conflicts.add(change.path());
            }
        }
        if (!own.isEmpty()) {
            for (Map.Entry<String, ObjectId> expectation : new TreeMap<>(expected).entrySet()) {
                String path = expectation.getKey();
                if (!changedPaths.contains(path) && wroteAnother(repository, path, base, own)
                        && !expectation.getValue().equals(blob(repository, path, base))) {
                    conflicts.add(path);
                }
            }
        }
        return conflicts;
    }

    /**
     * The paths of the edits of a step that the base holds with another blob than the caller expects, by the rule of
     * {@link #conflicts}: the blob a former save of the caller gave the path is no conflict.
     *
     * @param repository the clone
     * @param edits      the edits of the step, those of its moves and binaries included
     * @param expected   the expected blob id per path; the zero id expects the path to be absent
     * @param base       the base commit; {@code null} for none
     * @param own        the save commits of former saves of the draft that the base holds unsettled, possibly none
     * @return the paths that are not as expected
     * @throws IOException if a tree of the base or of a save commit cannot be read
     */
    static List<String> unexpected(Repository repository, List<GitTreeEdit> edits, Map<String, ObjectId> expected,
            @Nullable RevCommit base, List<RevCommit> own) throws IOException {
        List<String> unexpected = new ArrayList<>();
        for (GitTreeEdit edit : edits) {
            ObjectId expectation = expected.get(edit.path());
            if (expectation != null && !asExpected(repository, edit.path(), expectation, base, own)) {
                unexpected.add(edit.path());
            }
        }
        return unexpected;
    }

    /**
     * Whether the base holds a path as the caller expects it: with the expected blob, or with the blob the newest of
     * the caller's own save commits that wrote the path gave it.
     */
    private static boolean asExpected(Repository repository, String path, ObjectId expectation,
            @Nullable RevCommit base, List<RevCommit> own) throws IOException {
        ObjectId held = blob(repository, path, base);
        return expectation.equals(held) || held.equals(lastWritten(repository, path, own));
    }

    /** Whether one of the caller's own save commits wrote a path that the base holds with another blob. */
    private static boolean wroteAnother(Repository repository, String path, @Nullable RevCommit base,
            List<RevCommit> own) throws IOException {
        @Nullable ObjectId written = lastWritten(repository, path, own);
        return written != null && !written.equals(blob(repository, path, base));
    }

    /**
     * The blob the newest of the caller's own save commits that wrote a path gave it, the zero id for a deletion;
     * {@code null} when none of them wrote the path.
     */
    private static @Nullable ObjectId lastWritten(Repository repository, String path, List<RevCommit> own)
            throws IOException {
        @Nullable ObjectId written = null;
        for (RevCommit save : own) {
            if (wrote(repository, path, save)) {
                written = blob(repository, path, save);
            }
        }
        return written;
    }

    /** Whether a save commit changed a path against its parent, the empty tree for a root commit. */
    private static boolean wrote(Repository repository, String path, RevCommit save) throws IOException {
        try (RevWalk walk = RepositoryReader.walk(repository)) {
            @Nullable RevCommit parent = save.getParentCount() == 0 ? null
                    : RepositoryReader.parseCommit(walk, save.getParent(0));
            return !blob(repository, path, save).equals(blob(repository, path, parent));
        }
    }

    /**
     * The former save of a draft as its step learns it ({@link SaveStep.Attempt#formerSave()}): the save commit and the
     * paths it changed against its parent, every file of its tree for a root commit.
     *
     * @param repository the clone
     * @param save       the save commit
     * @return the former save, or the non-success of {@link RepositoryReader#changes}
     * @throws IOException if a commit or a tree cannot be read
     */
    static GitResult<SaveStep.FormerSave> former(Repository repository, RevCommit save) throws IOException {
        List<PathChange> changes;
        if (save.getParentCount() == 0) {
            RevTree tree = save.getTree();
            changes = RepositoryReader.read(tree, TREE, () -> entries(repository, tree));
        } else {
            var read = READER.changes(repository, save.getParent(0).name(), save.name());
            if (!read.isOk()) {
                @Nullable String detail = read.detail();
                return GitResult.of(read.outcome(), detail == null ? save.name() : detail);
            }
            changes = Objects.requireNonNull(read.value());
        }
        return GitResult.ok(new SaveStep.FormerSave(save.name(),
                changes.stream().map(PathChange::path).distinct().sorted().toList()));
    }

    /**
     * Whether writing a file at the path would replace what the draft did not change in a tree: a file at one of the
     * path's parents, which the edit turns into a directory, or a file below the path, which the edit replaces by the
     * file. A change of the draft at that place, such as the delete of the parent file, resolves the overlap.
     */
    private static boolean overlaps(Repository repository, String path, Set<String> changed, AnyObjectId tree)
            throws IOException {
        for (int slash = path.indexOf('/'); slash > 0; slash = path.indexOf('/', slash + 1)) {
            String parent = path.substring(0, slash);
            if (!changed.contains(parent) && isFile(repository, parent, tree)) {
                return true;
            }
        }
        return RepositoryReader.read(tree, TREE, () -> holdsUnchangedBelow(repository, path, changed, tree));
    }

    /** Whether the tree holds a path below the path that the draft did not change. */
    private static boolean holdsUnchangedBelow(Repository repository, String path, Set<String> changed,
            AnyObjectId tree) throws IOException {
        try (TreeWalk below = RepositoryReader.treeWalk(repository)) {
            below.addTree(tree);
            below.setRecursive(true);
            below.setFilter(PathFilter.create(path));
            while (below.next()) {
                if (!changed.contains(below.getPathString())) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Every put of the save commit's edits, the draft's and the step's together, that overlaps as a file and a
     * directory what the edits do not resolve: another put at one of its parents or below it, or the base as
     * {@link #overlaps} checks it with every path of the edits counting as changed. Sorted and distinct.
     *
     * @param repository the clone
     * @param edits      the edits of the save commit
     * @param base       the base commit; {@code null} for none
     * @return the overlapping paths, sorted and distinct
     * @throws IOException if a tree of the base cannot be read
     */
    static List<String> overlapping(Repository repository, List<GitTreeEdit> edits, @Nullable RevCommit base)
            throws IOException {
        Set<String> paths = new HashSet<>();
        Set<String> puts = new HashSet<>();
        for (GitTreeEdit edit : edits) {
            paths.add(edit.path());
            if (isPut(edit)) {
                puts.add(edit.path());
            }
        }
        Set<String> conflicts = new TreeSet<>();
        for (String path : puts) {
            if (nested(path, puts) || base != null && overlaps(repository, path, paths, base.getTree())) {
                conflicts.add(path);
            }
        }
        return List.copyOf(conflicts);
    }

    /**
     * Whether a put of a draft write would drop a file the write does not name: one below the path of the put, whose
     * directory the put replaces, or one at a parent of the path, which the put turns into a directory
     * ({@link #overlaps}). Two puts that overlap each other, and a write with an invalid path, are left to the writer
     * of the commit, which refuses them.
     *
     * @param repository the clone
     * @param edits      the edits of the draft write
     * @param tree       the tree the edits are applied onto; {@code null} for none, which holds no file
     * @return whether a file would be dropped
     * @throws IOException if the tree cannot be read
     */
    static boolean dropsFile(Repository repository, List<GitTreeEdit> edits, @Nullable ObjectId tree)
            throws IOException {
        if (tree == null || !edits.stream().allMatch(SaveTrees::isWritablePath)) {
            return false;
        }
        Set<String> paths = new HashSet<>();
        edits.forEach(edit -> paths.add(edit.path()));
        for (GitTreeEdit edit : edits) {
            if (isPut(edit) && overlaps(repository, edit.path(), paths, tree)) {
                return true;
            }
        }
        return false;
    }

    /** Whether another put lies at one of the path's parents or below the path. */
    private static boolean nested(String path, Set<String> puts) {
        for (int slash = path.indexOf('/'); slash > 0; slash = path.indexOf('/', slash + 1)) {
            if (puts.contains(path.substring(0, slash))) {
                return true;
            }
        }
        String prefix = path + "/";
        return puts.stream().anyMatch(other -> other.startsWith(prefix));
    }

    /**
     * Whether an edit creates a name: a {@link GitTreeEdit.Put} and a {@link GitTreeEdit.PutBlob} alike, which differ
     * only in where the content comes from; a delete creates none.
     */
    static boolean isPut(GitTreeEdit edit) {
        return switch (edit) {
            case GitTreeEdit.Put _ -> true;
            case GitTreeEdit.PutBlob _ -> true;
            case GitTreeEdit.Delete _ -> false;
        };
    }

    /** Whether the tree holds a file, anything but a directory, at the path. */
    private static boolean isFile(Repository repository, String path, AnyObjectId tree) throws IOException {
        try (ObjectReader objects = repository.newObjectReader()) {
            return RepositoryReader.findMode(objects, path, tree).filter(mode -> !isTree(mode)).isPresent();
        }
    }

    /** Whether a mode is that of a directory. */
    private static boolean isTree(FileMode mode) {
        return (mode.getBits() & FileMode.TYPE_MASK) == FileMode.TYPE_TREE;
    }

    /**
     * The blob id of a path on a commit; the zero id when the commit or the path is absent, and for a directory, since a
     * caller that expects no file at the path expects nothing else of it. Whether a written file may replace the
     * directory is decided by {@link #overlaps}.
     */
    private static ObjectId blob(Repository repository, String path, @Nullable RevCommit commit) throws IOException {
        if (commit == null) {
            return ObjectId.zeroId();
        }
        try (ObjectReader objects = repository.newObjectReader()) {
            return RepositoryReader.findEntry(objects, path, commit.getTree())
                    .filter(entry -> !FileMode.TREE.equals(entry.rawMode()))
                    .map(RepositoryReader.PathEntry::objectId).orElse(ObjectId.zeroId());
        }
    }

    /**
     * The edits of the save: a {@link GitTreeEdit.PutBlob} of every added or modified path of the draft, by the blob
     * id the draft holds and with the mode the draft holds it in, so an executable file or a symbolic link stays one
     * ({@link DocumentFinalization#mode}), and a delete of every other. No blob is read here: the save commit references
     * the draft's blobs as they are, so a binary stored whole of any size is saved without being held in memory; JGit
     * 8.0.0 {@code Pack.load} rebuilds one stored as a pack delta for the type check of the commit writer
     * ({@code RepositoryReader.findBlobSize}). A blob above
     * {@link ExplicitSave#BLOB_LIMIT} fails only a step that reads its content ({@link View#content}). A gitlink among
     * the added or modified paths (mode {@code 160000}, a submodule entry a foreign tool wrote into the draft) names a
     * commit of another repository, not a blob, and {@link GitTreeEdit.Mode} carries no gitlink: it ends the save as
     * {@link StoreOutcome#MALFORMED} with the detail {@value ExplicitSave#GITLINK}, which names the class of the path,
     * never the path.
     *
     * @param repository the clone
     * @param changed    the paths the draft changed
     * @param draftTree  the tree of the draft commit
     * @return {@link StoreOutcome#OK} with the edits, or {@link StoreOutcome#MALFORMED} with
     *         {@value ExplicitSave#GITLINK}
     * @throws IOException if a tree of the draft cannot be read
     */
    static StoreResult<List<GitTreeEdit>> edits(Repository repository, List<PathChange> changed, RevTree draftTree)
            throws IOException {
        List<GitTreeEdit> edits = new ArrayList<>(changed.size());
        try (ObjectReader objects = repository.newObjectReader()) {
            for (PathChange change : changed) {
                String path = change.path();
                if (change.type() == ChangeType.DELETED) {
                    edits.add(new GitTreeEdit.Delete(path));
                    continue;
                }
                // the raw mode and the object id in one walk of the one reader; no blob is opened
                RepositoryReader.PathEntry entry = RepositoryReader.findEntry(objects, path, draftTree)
                        .orElseThrow(() -> new IllegalStateException(CHANGED_PATH_ON_DRAFT));
                if (FileMode.GITLINK.equals(entry.rawMode())) {
                    return StoreResult.of(StoreOutcome.MALFORMED, ExplicitSave.GITLINK);
                }
                edits.add(new GitTreeEdit.PutBlob(path, entry.objectId().name(),
                        DocumentFinalization.mode(entry.rawMode())));
            }
        }
        return StoreResult.ok(edits);
    }

    /**
     * Whether the commit of the edits would hold the tree the tip already holds: every put sets a file of the tip to
     * the content and mode the tip holds it in, and every delete names a path the tip holds no file at, a directory
     * included (JGit 8.0.0 {@code DirCacheEditor.DeletePath} removes a single file entry). An edit whose path
     * {@code InCoreWriter.write} refuses is never taken as unchanged, so the writer refuses it; the rules between two
     * paths apply only to a commit that is written. No blob is read: the id of the content of a put is computed by
     * {@link ObjectInserter.Formatter}, which writes no object (JGit 8.0.0).
     *
     * @param repository the clone
     * @param tip        the tip of the existing target branch
     * @param edits      the edits of the save commit
     * @return whether the edits leave the tree of the tip as it is
     * @throws IOException if the tip or its tree cannot be read
     */
    static boolean leavesTreeAsItIs(Repository repository, ObjectId tip, List<GitTreeEdit> edits)
            throws IOException {
        try (RevWalk walk = RepositoryReader.walk(repository); var formatter = new ObjectInserter.Formatter()) {
            ObjectReader objects = walk.getObjectReader();
            RevTree tree = RepositoryReader.parseCommit(walk, tip).getTree();
            for (GitTreeEdit edit : edits) {
                if (!isWritablePath(edit)) {
                    return false;
                }
                // the path lookups of the one reader: empty for a path the tree does not hold, and a tree that ends
                // inside an entry is the CorruptObjectException that ends the save as the passed-on FAILED
                boolean same = switch (edit) {
                    case GitTreeEdit.Delete _ -> RepositoryReader.findMode(objects, edit.path(), tree)
                            .map(SaveTrees::isTree).orElse(true);
                    // the mode and the id in one walk; a directory or a gitlink never holds the id of a blob, so only
                    // a file reaches the mode
                    case GitTreeEdit.Put put -> RepositoryReader.findEntry(objects, edit.path(), tree)
                            .filter(held -> formatter.idFor(Constants.OBJ_BLOB, put.content()).equals(held.objectId())
                                    && DocumentFinalization.mode(held.rawMode()) == put.mode())
                            .isPresent();
                    // the blob id compared as it is, no content hashed
                    case GitTreeEdit.PutBlob putBlob -> RepositoryReader.findEntry(objects, edit.path(), tree)
                            .filter(held -> held.objectId().name().equalsIgnoreCase(putBlob.blobId())
                                    && DocumentFinalization.mode(held.rawMode()) == putBlob.mode())
                            .isPresent();
                };
                if (!same) {
                    return false;
                }
            }
        }
        return true;
    }

    /**
     * Whether the path of an edit passes the check {@code InCoreWriter.write} applies to it: a put's path the checks for
     * every host, those of Windows and macOS included, a delete's path those JGit applies on every host.
     */
    private static boolean isWritablePath(GitTreeEdit edit) {
        ObjectChecker checker = switch (edit) {
            case GitTreeEdit.Put _ -> new ObjectChecker().setSafeForWindows(true).setSafeForMacOS(true);
            case GitTreeEdit.PutBlob _ -> new ObjectChecker().setSafeForWindows(true).setSafeForMacOS(true);
            case GitTreeEdit.Delete _ -> new ObjectChecker();
        };
        try {
            checker.checkPath(edit.path());
            return true;
        } catch (CorruptObjectException _) {
            return false;
        }
    }

    /**
     * The read-only view of one attempt given to the per-attempt step: the base tree overlaid with the draft's edits,
     * read on demand, writing no object. A {@link GitTreeEdit.PutBlob} counts as a put everywhere; its content is read,
     * bounded by {@link ExplicitSave#BLOB_LIMIT}, only when the step asks for it ({@link #content}). The blob ids of a
     * directory come from one walk of the base tree, overlaid with the ids of the draft's puts, the id a put by id
     * carries or, for a put of content, the id computed by {@link ObjectInserter.Formatter} without writing an object,
     * and its modes from one walk overlaid with the modes of those puts; no blob is read for them. A read failure
     * surfaces as an {@link UncheckedIOException}, which ends the save with the passed-on
     * {@link de.cuioss.git.document.core.GitOutcome#FAILED}. That includes a tree of the base that ends inside an entry,
     * for which the {@code CanonicalTreeParser} of JGit 8.0.0 raises {@link ArrayIndexOutOfBoundsException}.
     */
    static final class View implements SaveStep.Attempt {

        /** The name of the argument the directory reads take, as their null checks report it. */
        private static final String DIRECTORY = "directory";

        private final Repository repository;
        private final @Nullable RevCommit base;
        private final Map<String, GitTreeEdit> edits = new HashMap<>();
        private final SaveStep.@Nullable FormerSave former;

        /**
         * Creates the view of an attempt of a draft without a former save the base holds unsettled.
         *
         * @param repository the clone
         * @param base       the base commit; {@code null} for none
         * @param draftEdits the edits of the draft
         */
        View(Repository repository, @Nullable RevCommit base, List<GitTreeEdit> draftEdits) {
            this(repository, base, draftEdits, null);
        }

        /**
         * Creates the view of an attempt.
         *
         * @param repository the clone
         * @param base       the base commit; {@code null} for none
         * @param draftEdits the edits of the draft
         * @param former     the former save of the draft that the base holds unsettled; {@code null} for none
         */
        View(Repository repository, @Nullable RevCommit base, List<GitTreeEdit> draftEdits,
                SaveStep.@Nullable FormerSave former) {
            this.repository = repository;
            this.base = base;
            draftEdits.forEach(edit -> edits.put(edit.path(), edit));
            this.former = former;
        }

        @Override
        public List<String> deleted(String directory) {
            Objects.requireNonNull(directory, DIRECTORY);
            String prefix = directory.isEmpty() ? "" : directory + "/";
            List<String> deleted = new ArrayList<>();
            for (GitTreeEdit edit : edits.values()) {
                if (edit instanceof GitTreeEdit.Delete && edit.path().startsWith(prefix)) {
                    deleted.add(edit.path());
                }
            }
            Collections.sort(deleted);
            return deleted;
        }

        @Override
        public Optional<SaveStep.FormerSave> formerSave() {
            return Optional.ofNullable(former);
        }

        @Override
        public @Nullable String tip() {
            return base == null ? null : base.name();
        }

        @Override
        public Optional<byte[]> tipContent(String path) {
            Objects.requireNonNull(path, "path");
            try {
                return baseContent(path);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }

        @Override
        public Optional<byte[]> content(String path) {
            Objects.requireNonNull(path, "path");
            GitTreeEdit edit = edits.get(path);
            if (edit instanceof GitTreeEdit.Put put) {
                return Optional.of(put.content());
            }
            if (edit instanceof GitTreeEdit.PutBlob putBlob) {
                // the step asked for the content: the blob is read, bounded as every blob the store reads
                try {
                    return Optional.of(ExplicitSave.readBlob(repository, ObjectId.fromString(putBlob.blobId())));
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            }
            if (edit != null || replaced(path) || becameDirectory(path)) {
                return Optional.empty();
            }
            return tipContent(path);
        }

        @Override
        public Optional<GitTreeEdit.Mode> mode(String path) {
            Objects.requireNonNull(path, "path");
            GitTreeEdit edit = edits.get(path);
            if (edit != null && isPut(edit)) {
                return Optional.of(putMode(edit));
            }
            if (edit != null || replaced(path) || becameDirectory(path) || base == null || path.isEmpty()) {
                return Optional.empty();
            }
            try (ObjectReader objects = repository.newObjectReader()) {
                // a gitlink names a commit of another repository, no file of this tree: it has no file mode
                return RepositoryReader.findMode(objects, path, base.getTree())
                        .filter(found -> !FileMode.TREE.equals(found) && !FileMode.GITLINK.equals(found))
                        .map(found -> DocumentFinalization.mode(found.getBits()));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }

        /**
         * The put that writes the file the produced tree holds at a path at another path, for a move of a step
         * ({@link SaveStep.Edits#moves()}): with the mode of the file and by its blob id, the id the draft's put by id
         * carries or the id the tip holds, so no blob is read; a put of content keeps its content.
         *
         * @param from the repository-relative path of the file
         * @param to   the repository-relative path it is put at
         * @return the put, or empty when the produced tree holds no file at {@code from}, also for a directory and a
         *         gitlink
         * @throws UncheckedIOException if a tree of the tip cannot be read
         */
        Optional<GitTreeEdit> relocated(String from, String to) {
            GitTreeEdit edit = edits.get(from);
            if (edit instanceof GitTreeEdit.Put put) {
                return Optional.of(new GitTreeEdit.Put(to, put.content(), put.mode()));
            }
            if (edit instanceof GitTreeEdit.PutBlob putBlob) {
                return Optional.of(new GitTreeEdit.PutBlob(to, putBlob.blobId(), putBlob.mode()));
            }
            if (edit != null || replaced(from) || becameDirectory(from) || base == null || from.isEmpty()) {
                return Optional.empty();
            }
            try (ObjectReader objects = repository.newObjectReader()) {
                // a directory is no file, and a gitlink names a commit of another repository
                return RepositoryReader.findEntry(objects, from, base.getTree())
                        .filter(found -> !FileMode.TREE.equals(found.rawMode())
                                && !FileMode.GITLINK.equals(found.rawMode()))
                        .map(found -> new GitTreeEdit.PutBlob(to, found.objectId().name(),
                                DocumentFinalization.mode(found.rawMode())));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }

        @Override
        public List<String> paths(String directory) {
            Objects.requireNonNull(directory, DIRECTORY);
            String prefix = directory.isEmpty() ? "" : directory + "/";
            Set<String> paths = new TreeSet<>();
            @Nullable RevCommit commit = base;
            if (commit != null) {
                try {
                    RepositoryReader.read(commit.getTree(), TREE, () -> {
                        try (TreeWalk walk = RepositoryReader.treeWalk(repository)) {
                            walk.addTree(commit.getTree());
                            walk.setRecursive(true);
                            if (!directory.isEmpty()) {
                                walk.setFilter(PathFilter.create(directory));
                            }
                            while (walk.next()) {
                                String path = walk.getPathString();
                                if (path.startsWith(prefix) && !edits.containsKey(path) && !replaced(path)
                                        && !becameDirectory(path)) {
                                    paths.add(path);
                                }
                            }
                        }
                        return paths;
                    });
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            }
            edits.values().stream().filter(SaveTrees::isPut).map(GitTreeEdit::path)
                    .filter(path -> path.startsWith(prefix)).forEach(paths::add);
            return List.copyOf(paths);
        }

        @Override
        public Map<String, String> tipBlobIds(String directory) {
            Objects.requireNonNull(directory, DIRECTORY);
            return Collections.unmodifiableMap(baseFiles(directory, false, View::blobId));
        }

        @Override
        public Map<String, String> blobIds(String directory) {
            Objects.requireNonNull(directory, DIRECTORY);
            String prefix = directory.isEmpty() ? "" : directory + "/";
            Map<String, String> ids = baseFiles(directory, true, View::blobId);
            // JGit 8.0.0 ObjectInserter.Formatter computes the id a blob of the content would have, writing nothing
            try (var formatter = new ObjectInserter.Formatter()) {
                for (GitTreeEdit edit : edits.values()) {
                    if (!edit.path().startsWith(prefix)) {
                        continue;
                    }
                    // the id of a put's content is computed; a put by id carries it, lower-cased as JGit names ids
                    switch (edit) {
                        case GitTreeEdit.Put put -> ids.put(put.path(),
                                formatter.idFor(Constants.OBJ_BLOB, put.content()).name());
                        case GitTreeEdit.PutBlob putBlob -> ids.put(putBlob.path(),
                                ObjectId.fromString(putBlob.blobId()).name());
                        case GitTreeEdit.Delete _ -> {
                            // a delete leaves no file
                        }
                    }
                }
            }
            return Collections.unmodifiableMap(ids);
        }

        @Override
        public Map<String, GitTreeEdit.Mode> tipModes(String directory) {
            Objects.requireNonNull(directory, DIRECTORY);
            return Collections.unmodifiableMap(baseFiles(directory, false, View::fileMode));
        }

        @Override
        public Map<String, GitTreeEdit.Mode> modes(String directory) {
            Objects.requireNonNull(directory, DIRECTORY);
            String prefix = directory.isEmpty() ? "" : directory + "/";
            Map<String, GitTreeEdit.Mode> modes = baseFiles(directory, true, View::fileMode);
            for (GitTreeEdit edit : edits.values()) {
                if (isPut(edit) && edit.path().startsWith(prefix)) {
                    modes.put(edit.path(), putMode(edit));
                }
            }
            return Collections.unmodifiableMap(modes);
        }

        /** The mode a put or a put by id writes its path with; only a put of either kind reaches it. */
        private static GitTreeEdit.Mode putMode(GitTreeEdit edit) {
            return switch (edit) {
                case GitTreeEdit.Put put -> put.mode();
                case GitTreeEdit.PutBlob putBlob -> putBlob.mode();
                case GitTreeEdit.Delete _ -> throw new IllegalArgumentException("a delete has no mode");
            };
        }

        /** The mode of the file the walk stands on, which is no directory and no gitlink. */
        private static GitTreeEdit.Mode fileMode(TreeWalk walk) {
            return DocumentFinalization.mode(walk.getRawMode(0));
        }

        /** The blob id of the file the walk stands on. */
        private static String blobId(TreeWalk walk) {
            return walk.getObjectId(0).name();
        }

        /**
         * What one walk of the trees of the base reads of every file below a directory, by path in path order, without
         * a blob; a gitlink is not listed. With {@code overlaid}, a path the draft edits, or that a put of the draft
         * replaced or turned into a directory, is left out as well.
         */
        private <V> Map<String, V> baseFiles(String directory, boolean overlaid, Function<TreeWalk, V> read) {
            String prefix = directory.isEmpty() ? "" : directory + "/";
            Map<String, V> files = new TreeMap<>();
            @Nullable RevCommit commit = base;
            if (commit == null) {
                return files;
            }
            // a tree of the base that ends inside an entry is the CorruptObjectException of the one reader, with the
            // ArrayIndexOutOfBoundsException of JGit 8.0.0 CanonicalTreeParser as its cause
            try {
                RepositoryReader.read(commit.getTree(), TREE, () -> {
                    try (TreeWalk walk = RepositoryReader.treeWalk(repository)) {
                        walk.addTree(commit.getTree());
                        walk.setRecursive(true);
                        if (!directory.isEmpty()) {
                            // JGit 8.0.0 PathFilter.create matches the directory and every path below it
                            walk.setFilter(PathFilter.create(directory));
                        }
                        while (walk.next()) {
                            String path = walk.getPathString();
                            // JGit 8.0.0 FileMode.GITLINK: a submodule entry, a commit of another repository, no file
                            boolean file = !FileMode.GITLINK.equals(walk.getRawMode(0));
                            boolean kept = !overlaid
                                    || !edits.containsKey(path) && !replaced(path) && !becameDirectory(path);
                            if (file && kept && path.startsWith(prefix)) {
                                files.put(path, read.apply(walk));
                            }
                        }
                    }
                    return files;
                });
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            return files;
        }

        /** Whether a put of the draft at one of the path's parents replaced the directory holding the path. */
        private boolean replaced(String path) {
            for (int slash = path.indexOf('/'); slash > 0; slash = path.indexOf('/', slash + 1)) {
                GitTreeEdit parent = edits.get(path.substring(0, slash));
                if (parent != null && isPut(parent)) {
                    return true;
                }
            }
            return false;
        }

        /** Whether a put of the draft below the path turned a file of the base at the path into a directory. */
        private boolean becameDirectory(String path) {
            String prefix = path + "/";
            return edits.values().stream().anyMatch(edit -> isPut(edit) && edit.path().startsWith(prefix));
        }

        private Optional<byte[]> baseContent(String path) throws IOException {
            if (base == null || path.isEmpty()) {
                return Optional.empty();
            }
            Optional<ObjectId> blob;
            try (ObjectReader objects = repository.newObjectReader()) {
                boolean file = RepositoryReader.findMode(objects, path, base.getTree())
                        .filter(found -> !FileMode.TREE.equals(found)).isPresent();
                blob = file ? RepositoryReader.findObjectId(objects, path, base.getTree()) : Optional.empty();
            }
            if (blob.isEmpty()) {
                return Optional.empty();
            }
            return Optional.of(ExplicitSave.readBlob(repository, blob.get()));
        }
    }
}
