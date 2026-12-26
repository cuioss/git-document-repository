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
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.RepositoryReader;
import de.cuioss.git.document.core.TreeBound;
import de.cuioss.git.document.core.TreeTooLargeException;
import org.eclipse.jgit.errors.CorruptObjectException;
import org.eclipse.jgit.errors.IncorrectObjectTypeException;
import org.eclipse.jgit.errors.MissingObjectException;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectReader;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import org.jspecify.annotations.Nullable;

/**
 * Tells a tree the store can read from one it cannot (GDR-STORE-26): a tree is usable when it is within the bound of
 * {@link TreeBound} and every directory of it reads. A tree above the bound, and one with a directory that is
 * malformed, too large to load, missing or no tree, is a property of the commit that holds it, so it is an answer here
 * and not a failure: the caller keeps the branch of that commit back, and no other one. Every other failure of a read
 * propagates.
 * <p>
 * An instance keeps the sizes of the trees it measured, so a tree that changed little costs its changed directories. It
 * also keeps the answers for the commits it was asked about since the pass over all branches before the last one
 * ({@link #nextPass}), so a branch that did not move costs no read and an answer nobody asks for again is dropped. Both
 * follow from the objects alone, but for an object the clone lacks: then the answers are dropped with the next pass.
 * Not thread-safe: used under the transport lock of the clone.
 */
final class BoundedTrees {

    private final Repository repository;
    private final TreeBound bound = new TreeBound();
    private Map<ObjectId, Usable> known = new HashMap<>();
    private Map<ObjectId, Usable> knownBefore = Map.of();
    private boolean lackedObject;

    /**
     * Creates the check of a clone.
     *
     * @param repository the clone, read only
     */
    BoundedTrees(Repository repository) {
        this.repository = Objects.requireNonNull(repository, "repository");
    }

    /**
     * Starts a pass over all branches: an answer not asked for since the start of the last pass is dropped. When the
     * clone lacked an object of a tree since then, every answer is dropped: the clone may hold the object by now, unlike
     * a tree above the bound or a malformed one, which its id makes so for good.
     *
     * @return whether the clone lacked an object, so what a caller concluded from {@link #reading} is no longer sure
     */
    boolean nextPass() {
        boolean lacked = lackedObject;
        knownBefore = lacked ? Map.of() : known;
        known = new HashMap<>();
        lackedObject = false;
        return lacked;
    }

    /** The kept answer for a commit, kept on; {@code null} without one. */
    private @Nullable Usable kept(ObjectId commit) {
        @Nullable Usable answer = known.get(commit);
        if (answer == null) {
            answer = knownBefore.get(commit);
            if (answer != null) {
                known.put(commit.copy(), answer);
            }
        }
        return answer;
    }

    /**
     * The newest commit of a first-parent chain with a usable tree.
     *
     * @param commit the commit, the start of the chain included; {@code null} when no commit of the chain has one
     * @param tree   its tree; the empty tree without a commit
     * @param next   the commit after it on the chain, whose tree is not usable; {@code null} when the chain starts at
     *               {@code commit}
     */
    record Usable(@Nullable ObjectId commit, ObjectId tree, @Nullable ObjectId next) {
    }

    /**
     * Finds the newest commit of a first-parent chain whose tree the store can read as a whole. Commits are read by
     * their headers only.
     *
     * @param start the commit the chain starts at, or an annotated tag of it
     * @return the newest usable commit; none, with {@code start} as the next one, when {@code start} leads to no commit
     * @throws IOException if a commit cannot be read
     */
    Usable newestUsable(ObjectId start) throws IOException {
        @Nullable Usable answer = kept(start);
        if (answer != null) {
            return answer;
        }
        List<ObjectId> passed = new ArrayList<>();
        try (var headers = new HeaderOnlyReader(repository); RevWalk walk = RepositoryReader.walk(headers)) {
            walk.setRetainBody(false);
            @Nullable ObjectId current = commitOf(walk, start) ? start : null;
            if (current == null) {
                passed.add(start);
            }
            while (answer == null) {
                if (current == null) {
                    answer = new Usable(null, Constants.EMPTY_TREE_ID, passed.getLast());
                } else {
                    answer = answered(walk, current, passed);
                    if (answer == null) {
                        RevCommit commit = RepositoryReader.parseCommit(walk, current);
                        passed.add(commit.copy());
                        current = commit.getParentCount() == 0 ? null : commit.getParent(0).copy();
                    }
                }
            }
        }
        for (ObjectId commit : passed) {
            known.put(commit, answer);
        }
        known.put(start.copy(), answer);
        return answer;
    }

    /** Whether an object is a commit or an annotated tag of one. */
    private static boolean commitOf(RevWalk walk, ObjectId start) throws IOException {
        try {
            RepositoryReader.parseCommit(walk, start);
            return true;
        } catch (IncorrectObjectTypeException _) {
            return false;
        }
    }

    /** The answer a commit of the chain gives, by its own tree or from an earlier call; {@code null} to go on. */
    private @Nullable Usable answered(RevWalk walk, ObjectId current, List<ObjectId> passed) throws IOException {
        @Nullable Usable before = kept(current);
        if (before == null) {
            ObjectId tree = RepositoryReader.parseCommit(walk, current).getTree().copy();
            if (!usable(walk.getObjectReader(), tree)) {
                return null;
            }
            before = new Usable(current, tree, null);
        }
        return before.next() != null || passed.isEmpty() ? before
                : new Usable(before.commit(), before.tree(), passed.getLast());
    }

    /**
     * Whether a tree is within the bound and every directory of it reads.
     *
     * @param reader the reader of the caller
     * @param tree   the tree
     * @return whether the store can read the tree as a whole
     * @throws IOException for a failure that is no property of the tree
     */
    boolean usable(ObjectReader reader, ObjectId tree) throws IOException {
        return !reading(() -> bound.exceededBy(reader, tree)).orElse(true);
    }

    /**
     * Reads trees as {@link #readable} and remembers until the next pass that the clone lacked an object.
     *
     * @param read the read
     * @param <T>  the type of the result
     * @return the result, or empty for a tree above the bound or one that cannot be read
     * @throws IOException for every other failure
     */
    <T> Optional<T> reading(RepositoryReader.ObjectRead<T> read) throws IOException {
        return readable(() -> {
            try {
                return read.read();
            } catch (MissingObjectException e) {
                lackedObject = true;
                throw e;
            }
        });
    }

    /**
     * Tells whether {@code git-core} wrote no commit or no merged tree because a tree would be above the bound.
     *
     * @param outcome the outcome of the write or the merge
     * @param detail  its detail, which names the class of the exception only
     * @return whether the bound of a tree ended it
     */
    static boolean refusedByBound(GitOutcome outcome, @Nullable String detail) {
        return outcome == GitOutcome.FAILED && TreeTooLargeException.class.getSimpleName().equals(detail);
    }

    /**
     * Reads trees, answering a tree above the bound or one that cannot be read as empty.
     *
     * @param read the read
     * @param <T>  the type of the result
     * @return the result, or empty for such a tree
     * @throws IOException for every other failure
     */
    static <T> Optional<T> readable(RepositoryReader.ObjectRead<T> read) throws IOException {
        try {
            return Optional.of(read.read());
        } catch (TreeTooLargeException | CorruptObjectException | IncorrectObjectTypeException
                | MissingObjectException _) {
            return Optional.empty();
        }
    }

    /**
     * Reads trees, answering a tree above the bound only as empty.
     *
     * @param read the read
     * @param <T>  the type of the result
     * @return the result, or empty for a tree above the bound
     * @throws IOException for every other failure, a malformed tree included
     */
    static <T> Optional<T> withinBound(RepositoryReader.ObjectRead<T> read) throws IOException {
        try {
            return Optional.of(read.read());
        } catch (TreeTooLargeException _) {
            return Optional.empty();
        }
    }
}
