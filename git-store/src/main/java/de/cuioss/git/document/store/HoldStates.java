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
import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.IntStream;


import de.cuioss.git.document.core.InCoreMerger;
import de.cuioss.git.document.core.RepositoryReader;
import de.cuioss.git.document.core.RepositoryReader.PathEntry;
import de.cuioss.git.document.core.RepositoryReader.TreeEntries;
import org.eclipse.jgit.lib.AnyObjectId;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectReader;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevSort;
import org.eclipse.jgit.revwalk.RevWalk;
import org.jspecify.annotations.Nullable;

/**
 * What the commits of a clone mean for the hold of its branches under one list of allowed signers (GDR-STORE-26): for
 * every commit judged, the offending commits unresolved and resolved as seen from it, and the held tip and offending
 * commit of a branch whose fetched tip it is. The rules are those of {@link BranchHold}.
 * <p>
 * A state is a function of the commit's history and the list alone, never of a branch or of the order in which the
 * branches are judged, so a commit is judged once and its state holds for every branch and every later call:
 * {@link #judge} reads and verifies the commits it has no state for, parents first, and answers a commit it knows without
 * a read. A branch that stays held therefore costs its new commits only, and so does one the remote rewrote. A judgement
 * that ends early leaves the states of the commits it completed, each with the states of all its ancestors, so the next
 * one goes on from there. The states are dropped with this object, which {@link BranchHold} replaces when the list
 * changes and drops while no key is restricted.
 * <p>
 * A commit of a restricted key is an offense on the whole tree when its own tree or that of a parent is above the bound
 * of {@link BoundedTrees} or cannot be read, also when every path it changed lies inside its scope: only a commit with exactly the tree of the
 * newest usable commit before it, or of the commit its branch is held at, restores it. While one is open, a commit
 * with the tree the branch is held at restores every other open offense as well. So one such commit is judged
 * like every other one, and the commits on top of it as well.
 * <p>
 * One entry per commit stays in memory, also of a commit no branch reaches any more; the sets of offending commits are
 * shared by the commits that see the same ones.
 * <p>
 * The history is read by headers only ({@link HeaderOnlyReader}). Not thread-safe: used under the transport lock of the
 * clone.
 */
final class HoldStates {

    private final Repository repository;
    private final AllowedSigners signers;
    private final BoundedTrees trees;
    private final Map<ObjectId, State> states = new HashMap<>();
    private final Map<ObjectId, Offense> offenses = new HashMap<>();

    /**
     * Creates the states of a clone, none yet.
     *
     * @param repository the clone, read only
     * @param signers    the allowed signers, at least one entry restricted
     * @param trees      the check of the trees of the clone
     */
    HoldStates(Repository repository, AllowedSigners signers, BoundedTrees trees) {
        this.repository = Objects.requireNonNull(repository, "repository");
        this.signers = Objects.requireNonNull(signers, "signers");
        this.trees = Objects.requireNonNull(trees, "trees");
    }

    /**
     * Tells whether the commits were judged with the same keys as another read of the list names.
     *
     * @param other the other read
     * @return whether both list the same lines
     */
    boolean judgedWith(AllowedSigners other) {
        return signers.sameLines(other);
    }

    /**
     * Judges a commit as the fetched tip of a branch, reading only the commits of its history without a state.
     *
     * @param tip the commit, or an annotated tag of it
     * @return the hold of the branch, or empty when no unresolved offending commit is reachable from the commit
     * @throws org.eclipse.jgit.errors.CorruptObjectException if a commit is malformed or too large to load
     * @throws IOException                                    if a commit cannot be read
     */
    Optional<Held> judge(ObjectId tip) throws IOException {
        ObjectId commit = states.containsKey(tip) ? tip : judgeHistory(tip);
        return Optional.ofNullable(state(commit).held());
    }

    /**
     * Tells whether a judged commit is offending itself.
     *
     * @param commit the commit
     * @return whether its own check is {@link SignatureVerification.Reason#OUTSIDE_PATHS}, or a restricted key signed
     *         it and its tree or that of a parent cannot be read as a whole
     */
    boolean offending(ObjectId commit) {
        return offenses.containsKey(commit);
    }

    /**
     * Judges a commit and every ancestor without a state, each after its parents.
     *
     * @return the commit, that of an annotated tag peeled
     */
    private ObjectId judgeHistory(ObjectId tip) throws IOException {
        try (var headers = new HeaderOnlyReader(repository); RevWalk walk = RepositoryReader.walk(headers);
             RevWalk checks = SignatureVerification.walk(repository)) {
            walk.setRetainBody(false);
            Deque<RevCommit> pending = new ArrayDeque<>();
            RevCommit judged = RepositoryReader.parseCommit(walk, tip);
            pending.push(judged);
            while (!pending.isEmpty()) {
                RevCommit commit = pending.element();
                boolean ready = true;
                for (RevCommit parent : commit.getParents()) {
                    if (!states.containsKey(parent)) {
                        pending.push(RepositoryReader.parseCommit(walk, parent));
                        ready = false;
                    }
                }
                if (ready) {
                    pending.pop();
                    // a commit two children wait for is pending twice
                    if (!states.containsKey(commit)) {
                        add(walk, commit, SignatureVerification.holdCheck(checks, commit, signers));
                    }
                }
            }
            return judged.copy();
        }
    }

    /** Adds the state of a commit whose parents have one. */
    private void add(RevWalk walk, RevCommit commit, SignatureVerification.CommitCheck check) throws IOException {
        List<State> parents = new ArrayList<>();
        Set<ObjectId> open = new HashSet<>();
        Set<ObjectId> done = new HashSet<>();
        for (RevCommit parent : commit.getParents()) {
            State state = state(parent);
            parents.add(state);
            open.addAll(state.unresolved());
            done.addAll(state.resolved());
        }
        open.removeAll(done);
        if (check.unrestricted() && givesBackHeldTree(commit, open)) {
            done.addAll(open);
            open.clear();
        }
        if (check.unrestricted()) {
            for (ObjectId offending : List.copyOf(open)) {
                if (restores(walk, commit, offense(offending))) {
                    open.remove(offending);
                    done.add(offending);
                }
            }
        }
        ObjectId id = commit.copy();
        Optional<Set<ByteBuffer>> outside = offending(walk, commit, check);
        if (outside.isPresent()) {
            offenses.put(id, offense(walk, commit, outside.get(), open));
            open.add(id);
        }
        Set<ObjectId> unresolved = shared(open, parents.stream().map(State::unresolved).toList());
        Set<ObjectId> resolved = shared(done, parents.stream().map(State::resolved).toList());
        states.put(id, new State(unresolved, resolved, held(walk, commit, unresolved)));
    }

    /**
     * What a commit offends with: the files it changed outside its paths, none for an offense on the whole tree. Empty
     * for a commit that is not offending. The paths a commit changed say nothing about a tree above the bound that its
     * parent brought or that it brings inside them, so the trees of a restricted key are looked at as well.
     */
    private Optional<Set<ByteBuffer>> offending(RevWalk walk, RevCommit commit, SignatureVerification.CommitCheck check)
            throws IOException {
        boolean outside = check.reason() == SignatureVerification.Reason.OUTSIDE_PATHS;
        boolean restricted = check.reason() == null && !check.unrestricted();
        if (!outside && !restricted) {
            return Optional.empty();
        }
        if (!usableWithParents(walk, commit)) {
            return Optional.of(Set.of());
        }
        return outside ? Optional.of(Set.copyOf(check.outsideRawPaths())) : Optional.empty();
    }

    /** Whether the store can read the tree of a commit and that of each of its parents as a whole. */
    private boolean usableWithParents(RevWalk walk, RevCommit commit) throws IOException {
        if (!trees.usable(walk.getObjectReader(), commit.getTree().copy())) {
            return false;
        }
        for (RevCommit parent : commit.getParents()) {
            if (!trees.usable(walk.getObjectReader(), RepositoryReader.parseCommit(walk, parent).getTree().copy())) {
                return false;
            }
        }
        return true;
    }

    /**
     * Whether a commit has the tree its branch is held at, or that of its first parent when the branch is not held
     * there, while an offense on a whole tree is open. That tree holds the content of no open offense, so it resolves
     * each of them: one that a merge brought, and one on files that came on top of the tree nobody can compare with.
     */
    private boolean givesBackHeldTree(RevCommit commit, Set<ObjectId> open) throws IOException {
        if (commit.getParentCount() == 0
                || open.stream().allMatch(offending -> offense(offending).wholeTrees().isEmpty())) {
            return false;
        }
        RevCommit first = commit.getParent(0);
        @Nullable Held before = state(first).held();
        @Nullable ObjectId tip = before == null ? first.copy() : before.tip();
        return commit.getTree().equals(treeOf(tip));
    }

    /** The tree the clone reads at a held tip, the empty one without a tip. */
    private ObjectId treeOf(@Nullable ObjectId tip) throws IOException {
        return tip == null ? Constants.EMPTY_TREE_ID : trees.newestUsable(tip).tree();
    }

    /** The offense of an offending commit. */
    private Offense offense(ObjectId offending) {
        return Objects.requireNonNull(offenses.get(offending));
    }

    /** The state of a judged commit. */
    private State state(AnyObjectId commit) {
        return Objects.requireNonNull(states.get(commit));
    }

    /** The set of a parent where a commit sees the same offending commits as that parent, a copy otherwise. */
    private static Set<ObjectId> shared(Set<ObjectId> seen, List<Set<ObjectId>> ofParents) {
        return ofParents.stream().filter(seen::equals).findFirst().orElseGet(() -> Set.copyOf(seen));
    }

    /**
     * The hold of a branch with a commit as its fetched tip: none without an unresolved offending commit; that of the
     * first parent, when the first parent is held itself; otherwise the first parent is the held tip, and the commit is
     * the next one of the chain, whose oldest unresolved offending commit the hold names.
     */
    private @Nullable Held held(RevWalk walk, RevCommit commit, Set<ObjectId> unresolved) throws IOException {
        if (unresolved.isEmpty()) {
            return null;
        }
        if (commit.getParentCount() == 0) {
            return new Held(null, commit.copy());
        }
        RevCommit first = commit.getParent(0);
        @Nullable Held before = state(first).held();
        return before != null ? before : new Held(first.copy(), oldest(walk.getObjectReader(), commit, unresolved));
    }

    /**
     * The oldest of the unresolved offending commits seen from the commit after a held tip: with more than one, which a
     * merge brings, the first in the topological order of what the commit adds to the held tip, parents first. None of
     * them is reachable from the held tip, since each would be resolved there and so be resolved as seen from the
     * commit.
     */
    private static ObjectId oldest(ObjectReader reader, RevCommit commit, Set<ObjectId> unresolved)
            throws IOException {
        if (unresolved.size() == 1) {
            return unresolved.iterator().next();
        }
        try (RevWalk walk = RepositoryReader.walk(reader)) {
            walk.setRetainBody(false);
            walk.sort(RevSort.TOPO, true);
            walk.sort(RevSort.REVERSE, true);
            walk.markStart(RepositoryReader.parseCommit(walk, commit));
            walk.markUninteresting(RepositoryReader.parseCommit(walk, commit.getParent(0)));
            for (Optional<RevCommit> next = RepositoryReader.next(walk, commit); next.isPresent();
                 next = RepositoryReader.next(walk, commit)) {
                if (unresolved.contains(next.get())) {
                    return next.get().copy();
                }
            }
        }
        throw new IllegalStateException("a held commit reaches no offending commit");
    }

    /**
     * Whether a commit holds every file of an offense as restored, or, for an offense on the whole tree, that tree. A
     * commit whose own tree cannot be read restores nothing. A file its tree holds twice restores nothing,
     * whichever entry matches: a reader takes the first (JGit 8.0.0 {@code TreeWalk.forPath}), so a second entry
     * of the restored state would release the hold while readers still get the offending content.
     */
    private boolean restores(RevWalk walk, RevCommit commit, Offense offense) throws IOException {
        if (!offense.wholeTrees().isEmpty()) {
            return offense.wholeTrees().contains(commit.getTree().copy());
        }
        return trees.reading(() -> entries(walk, commit, offense.restored().keySet()))
                .filter(held -> held.repeated().isEmpty() && offense.restored().entrySet().stream()
                        .allMatch(file -> file.getValue().contains(held.file(file.getKey()))))
                .isPresent();
    }

    /**
     * The offense of a commit: the states that restore each file it changed outside its paths, with the states of the
     * offenses still unresolved at its parents taken over. An offense on the whole tree when its changed paths are not
     * listed, or when the states cannot be read from its parents.
     */
    private Offense offense(RevWalk walk, RevCommit commit, Set<ByteBuffer> files, Set<ObjectId> earlier)
            throws IOException {
        RevCommit[] parents = commit.getParents();
        for (RevCommit parent : parents) {
            // a parent judged before is not parsed in this walk
            RepositoryReader.parseCommit(walk, parent);
        }
        if (!files.isEmpty()) {
            Optional<Map<ByteBuffer, Set<PathEntry>>> restoring = trees.reading(() -> {
                Map<ByteBuffer, Set<PathEntry>> restored = restoring(walk, parents, files);
                return earlier.isEmpty() ? restored : takingOver(walk, parents, restored, earlier);
            });
            if (restoring.isPresent()) {
                return new Offense(restoring.get(), Set.of());
            }
        }
        return new Offense(Map.of(), restoringTrees(commit));
    }

    /**
     * The trees that restore an offense on the whole tree: that of the newest usable commit before it on the
     * first-parent chain, and, on a chain that is held already, that of the held tip, which gives back what the clone
     * reads.
     */
    private Set<ObjectId> restoringTrees(RevCommit commit) throws IOException {
        if (commit.getParentCount() == 0) {
            return Set.of(Constants.EMPTY_TREE_ID);
        }
        RevCommit first = commit.getParent(0);
        Set<ObjectId> restoring = new HashSet<>();
        restoring.add(trees.newestUsable(first.copy()).tree());
        @Nullable Held before = state(first).held();
        if (before != null) {
            restoring.add(treeOf(before.tip()));
        }
        return Set.copyOf(restoring);
    }

    /**
     * The states that restore the files, from the parents of an offending commit: for a merge of two parents what the
     * merge of {@code git-core} gives each file ({@link InCoreMerger#mergedFiles}, which writes nothing), either
     * parent's state for a file that conflicts. The first parent's state for a commit of one parent, for a merge of two
     * without such an answer, because it has more than one merge base or the merger refuses its trees, and for a merge
     * of more than two, whose signer chooses the others. A root commit has none.
     */
    private Map<ByteBuffer, Set<PathEntry>> restoring(RevWalk walk, RevCommit[] parents, Set<ByteBuffer> files)
            throws IOException {
        if (parents.length == 2) {
            var merged = InCoreMerger.mergedFiles(repository, walk.getObjectReader(), parents[0], parents[1], files);
            if (merged.isPresent()) {
                return merged.get();
            }
        }
        Map<ByteBuffer, Set<PathEntry>> restored = new HashMap<>();
        if (parents.length == 0) {
            files.forEach(path -> restored.put(path, Set.of(PathEntry.ABSENT)));
        } else {
            TreeEntries first = entries(walk, parents[0], files);
            files.forEach(path -> restored.put(path, Set.of(first.file(path))));
        }
        return restored;
    }

    /**
     * The states that restore an offense with those of the offenses still unresolved at the parents of its commit taken
     * over, file by file. A state is taken over only when every parent holds the file in that state or reaches an
     * unresolved offense on it: a merge that brings an offense from an old commit would otherwise accept that commit's
     * content for a file another parent changed without offense.
     */
    private Map<ByteBuffer, Set<PathEntry>> takingOver(RevWalk walk, RevCommit[] parents,
            Map<ByteBuffer, Set<PathEntry>> own, Set<ObjectId> earlier) throws IOException {
        List<TreeEntries> held = new ArrayList<>();
        for (RevCommit parent : parents) {
            held.add(entries(walk, parent, own.keySet()));
        }
        Map<ByteBuffer, Set<PathEntry>> restored = new HashMap<>();
        own.forEach((path, entries) -> {
            Set<PathEntry> accepted = new HashSet<>(entries);
            earlier.stream()
                    .flatMap(offending -> offenses.get(offending).restored().getOrDefault(path, Set.of()).stream())
                    .filter(entry -> IntStream.range(0, parents.length)
                            .allMatch(index -> reachesOffenseOn(parents[index], path)
                                    || entry.equals(held.get(index).file(path))))
                    .forEach(accepted::add);
            restored.put(path, accepted);
        });
        return restored;
    }

    /** Whether an unresolved offense on the file is seen from a judged commit. */
    private boolean reachesOffenseOn(AnyObjectId commit, ByteBuffer path) {
        return state(commit).unresolved().stream()
                .anyMatch(offending -> offenses.get(offending).restored().containsKey(path));
    }

    /** The entries of a parsed commit's tree at the paths, compared byte for byte. */
    private static TreeEntries entries(RevWalk walk, RevCommit commit, Set<ByteBuffer> paths) throws IOException {
        return RepositoryReader.findEntries(walk.getObjectReader(), commit.getTree(), paths);
    }

    /**
     * The hold of a branch.
     *
     * @param tip       the newest commit of the first-parent chain without an unresolved offending commit in its
     *                  history; {@code null} for none
     * @param offending the oldest unresolved offending commit the next commit of the chain reaches
     */
    record Held(@Nullable ObjectId tip, ObjectId offending) {
    }

    /**
     * The files an offending commit changed outside its paths, each with the states that restore it, or the whole tree
     * that restores a commit whose changed files are not listed.
     *
     * @param restored   the acceptable states per path, {@link PathEntry#ABSENT} for none, each path as the bytes its
     *                   trees hold; empty with {@code wholeTrees}
     * @param wholeTrees the trees each of which restores the commit; empty for an offense on files
     */
    private record Offense(Map<ByteBuffer, Set<PathEntry>> restored, Set<ObjectId> wholeTrees) {
    }

    /**
     * The state of one judged commit.
     *
     * @param unresolved the offending commits it reaches unresolved
     * @param resolved   the offending commits resolved as seen from it
     * @param held       the hold of a branch with the commit as its fetched tip; {@code null} for none
     */
    private record State(Set<ObjectId> unresolved, Set<ObjectId> resolved, @Nullable Held held) {
    }
}
