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
import java.util.Arrays;


import org.eclipse.jgit.errors.StopWalkException;
import org.eclipse.jgit.lib.ObjectReader;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.treewalk.AbstractTreeIterator;
import org.eclipse.jgit.treewalk.TreeWalk;
import org.eclipse.jgit.treewalk.filter.TreeFilter;
import org.jspecify.annotations.Nullable;

/**
 * The walk of {@link RepositoryReader#treeWalk(ObjectReader)}: JGit's {@code TreeWalk}, ended with a
 * {@link TreeTooLargeException} above the bound of a tree ({@link TreeBound}).
 * <p>
 * The walk of JGit 8.0.0 keeps its own filter and recursion private. This one lets it give every entry, without a
 * filter and without recursion, and does the rest itself, as the loop of {@code TreeWalk.next} does: it counts the
 * entry, asks the filter and enters a directory of a recursive walk. So it counts each entry once, one the filter
 * leaves out and every directory included, before it enters it. A walk over several trees counts each of them for
 * itself: an entry counts for the trees that hold it.
 */
final class BoundedTreeWalk extends TreeWalk {

    /** The answer of {@code TreeFilter.matchFilter} for an entry left out with everything below it. */
    private static final int LEFT_OUT = 1;

    private TreeFilter entryFilter = TreeFilter.ALL;
    private boolean entersDirectories;
    /** The visited entries of each tree, by its position; grown when a tree is added. */
    private int[] visited = {};

    /**
     * Creates a walk without a tree.
     *
     * @param reader the reader, left open when the walk is closed
     */
    BoundedTreeWalk(ObjectReader reader) {
        super(reader);
    }

    /**
     * Creates a walk without a tree over a reader of its own, which it closes.
     *
     * @param repository the repository
     */
    BoundedTreeWalk(Repository repository) {
        super(repository);
    }

    @Override
    public TreeFilter getFilter() {
        return entryFilter;
    }

    @Override
    public void setFilter(@Nullable TreeFilter filter) {
        entryFilter = filter == null ? TreeFilter.ALL : filter;
    }

    @Override
    public boolean isRecursive() {
        return entersDirectories;
    }

    @Override
    public void setRecursive(boolean recursive) {
        entersDirectories = recursive;
    }

    /**
     * Moves to the next entry the filter includes.
     *
     * @return whether there is one
     * @throws TreeTooLargeException if the walk passes the bound
     * @throws IOException           as {@code TreeWalk.next}
     */
    @Override
    public boolean next() throws IOException {
        try {
            while (super.next()) {
                // a directory given again after its entries, by a walk in post order, was counted before them
                if (isPostChildren() || included()) {
                    return true;
                }
            }
            return false;
        } catch (StopWalkException _) {
            // a filter ends the walk, as in TreeWalk.next
            return false;
        }
    }

    /** Counts the current entry for every tree that holds it. */
    private void count() throws TreeTooLargeException {
        if (visited.length < getTreeCount()) {
            visited = Arrays.copyOf(visited, getTreeCount());
        }
        for (int tree = 0; tree < getTreeCount(); tree++) {
            // a tree without the entry has no iterator at it; its raw mode of 0 may be stored in a tree as well
            if (getTree(tree, AbstractTreeIterator.class) != null) {
                visited[tree]++;
            }
            if (visited[tree] > TreeBound.MAX_ENTRIES) {
                throw new TreeTooLargeException(TreeBound.MORE_THAN + TreeBound.MAX_ENTRIES + " entries");
            }
        }
    }

    /** Counts the current entry and tells whether the walk gives it, after entering a directory it does not give. */
    private boolean included() throws IOException {
        count();
        if (getDepth() >= TreeBound.MAX_LEVELS) {
            throw new TreeTooLargeException(TreeBound.MORE_THAN + TreeBound.MAX_LEVELS + " levels");
        }
        if (entryFilter.matchFilter(this) == LEFT_OUT) {
            return false;
        }
        if (entersDirectories && isSubtree()) {
            enterSubtree();
            return false;
        }
        return true;
    }
}
