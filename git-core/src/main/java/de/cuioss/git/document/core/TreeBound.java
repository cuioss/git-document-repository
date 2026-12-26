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
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;


import org.eclipse.jgit.lib.AnyObjectId;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectReader;
import org.eclipse.jgit.treewalk.CanonicalTreeParser;
import org.eclipse.jgit.treewalk.TreeWalk;
import org.eclipse.jgit.treewalk.filter.TreeFilter;
import org.jspecify.annotations.Nullable;

/**
 * The bound of a tree the libraries read (GDR-CORE-9): {@link #MAX_ENTRIES} entries, files and directories counted
 * together, on {@link #MAX_LEVELS} levels.
 * <p>
 * A tree may name one subtree under many names, on every level again, so a few small objects can stand for more entries
 * than any walk could visit. An entry therefore counts once for every path it lies at. A tree above the bound is a
 * {@link TreeTooLargeException}.
 * <p>
 * The bound is applied in two ways:
 * <ul>
 * <li>a walk of {@link RepositoryReader#treeWalk(ObjectReader)} counts the entries it visits and ends when it passes
 * the bound;</li>
 * <li>{@link #require(ObjectReader, AnyObjectId)} and {@link #exceededBy(ObjectReader, AnyObjectId)} measure a whole
 * tree before an API of JGit reads it, or before a reference is moved to its commit. They read each distinct tree
 * object once, however often it is named, so the cost of a tree that contains itself many times is that of its
 * objects.</li>
 * </ul>
 * A tree within the bound by its measure never ends a walk over it.
 * <p>
 * An instance remembers the size of the trees it measured, at most {@value #REMEMBERED} before it starts anew; the id
 * of a tree determines its size, so a remembered size stays right for every repository. An instance may be used by
 * several threads.
 *
 * @since 0.1
 */
public final class TreeBound {

    /** The most entries of a tree, files and directories together, each counted for every path it lies at. */
    public static final int MAX_ENTRIES = 200_000;

    /** The most levels of a tree: an entry of the root lies on the first one. */
    public static final int MAX_LEVELS = 64;

    /** The start of the message of a tree above the bound. */
    private static final String MORE_THAN = "tree: more than ";

    /** The number of measured trees an instance remembers. */
    private static final int REMEMBERED = 100_000;

    private final Map<ObjectId, Size> measured = new ConcurrentHashMap<>();

    /** Creates a bound that has measured no tree. */
    public TreeBound() {
        // starts without a measured tree
    }

    /**
     * The size of a tree within the bound.
     *
     * @param entries the entries on every level
     * @param levels  the levels that hold an entry; 0 for the empty tree
     */
    private record Size(int entries, int levels) {
    }

    /**
     * The own entries of a tree object.
     *
     * @param count    the number of entries, at most one above {@link #MAX_ENTRIES}
     * @param subtrees the id of every entry that is a directory, one for each occurrence
     */
    private record Entries(int count, List<ObjectId> subtrees) {
    }

    /** The entries one measure read, each tree object once. */
    private static final class Read {

        private int entries;
    }

    /**
     * Refuses a tree above the bound.
     *
     * @param reader the caller's reader
     * @param tree   the tree
     * @throws TreeTooLargeException                          if the tree is above the bound
     * @throws org.eclipse.jgit.errors.CorruptObjectException if JGit cannot parse a tree, with the JGit exception as
     *                                                        its cause
     * @throws IOException                                    if a tree is missing, an id names no tree or an object
     *                                                        cannot be read
     * @throws NullPointerException                           if an argument is {@code null}
     */
    public void require(ObjectReader reader, AnyObjectId tree) throws IOException {
        if (exceededBy(reader, tree)) {
            throw new TreeTooLargeException(MORE_THAN + MAX_ENTRIES + " entries or " + MAX_LEVELS + " levels");
        }
    }

    /**
     * Tells whether a tree is above the bound.
     *
     * @param reader the caller's reader
     * @param tree   the tree
     * @return {@code true} when the tree holds more than {@link #MAX_ENTRIES} entries or {@link #MAX_LEVELS} levels
     * @throws org.eclipse.jgit.errors.CorruptObjectException if JGit cannot parse a tree, with the JGit exception as
     *                                                        its cause
     * @throws IOException                                    if a tree is missing, an id names no tree or an object
     *                                                        cannot be read
     * @throws NullPointerException                           if an argument is {@code null}
     */
    public boolean exceededBy(ObjectReader reader, AnyObjectId tree) throws IOException {
        Objects.requireNonNull(reader, "reader");
        Objects.requireNonNull(tree, "tree");
        if (measured.size() >= REMEMBERED) {
            measured.clear();
        }
        return measure(reader, tree.copy(), MAX_LEVELS, new Read()) == null;
    }

    /**
     * Measures a tree, its subtrees first.
     *
     * @param levels the levels the tree may have where it lies
     * @param read   what this measure read so far
     * @return the size, or {@code null} for a tree above the bound
     */
    private @Nullable Size measure(ObjectReader reader, ObjectId tree, int levels, Read read) throws IOException {
        @Nullable Size known = measured.get(tree);
        if (known != null) {
            return known.levels() <= levels ? known : null;
        }
        Entries own = entries(reader, tree);
        // the entries read are a part of those the root holds, so a root of many distinct trees ends here as well
        read.entries += own.count();
        if (read.entries > MAX_ENTRIES || own.count() > 0 && levels == 0) {
            return null;
        }
        int entries = own.count();
        int below = 0;
        for (ObjectId subtree : own.subtrees()) {
            @Nullable Size size = measure(reader, subtree, levels - 1, read);
            if (size == null || entries + size.entries() > MAX_ENTRIES) {
                return null;
            }
            entries += size.entries();
            below = Math.max(below, size.levels());
        }
        Size size = new Size(entries, own.count() == 0 ? 0 : below + 1);
        measured.put(tree, size);
        return size;
    }

    /** Reads the own entries of a tree object; it stops once they alone are above the bound. */
    private static Entries entries(ObjectReader reader, ObjectId tree) throws IOException {
        return RepositoryReader.read(tree, Constants.TYPE_TREE, () -> {
            int count = 0;
            List<ObjectId> subtrees = new ArrayList<>();
            CanonicalTreeParser entry = new CanonicalTreeParser(null, reader, tree);
            while (!entry.eof() && count <= MAX_ENTRIES) {
                count++;
                // the mode test of JGit 8.0.0 TreeWalk.next, which enters no gitlink
                if (FileMode.TREE.equals(entry.getEntryRawMode())) {
                    subtrees.add(entry.getEntryObjectId());
                }
                entry.next(1);
            }
            return new Entries(count, subtrees);
        });
    }

    /**
     * Wraps the filter of a walk so that the walk ends above the bound. JGit 8.0.0 {@code TreeWalk.next} asks the
     * filter once for every entry it stands on, one the filter leaves out and a directory of a recursive walk included,
     * before it enters a directory. A walk over several trees may visit {@link #MAX_ENTRIES} entries for each of them,
     * since an entry only one of them holds is visited once.
     *
     * @param filter the filter of the walk
     * @return the counting filter, for one walk
     */
    static TreeFilter counting(TreeFilter filter) {
        return new CountingFilter(filter);
    }

    /** Counts the entries a walk visits and refuses one above the bound, then answers as the filter it wraps. */
    private static final class CountingFilter extends TreeFilter {

        private final TreeFilter filter;
        private long visited;

        CountingFilter(TreeFilter filter) {
            this.filter = filter;
        }

        @Override
        public boolean include(TreeWalk walk) throws IOException {
            return matchFilter(walk) <= 0;
        }

        @Override
        public int matchFilter(TreeWalk walk) throws IOException {
            visited++;
            if (visited > (long) MAX_ENTRIES * walk.getTreeCount()) {
                throw new TreeTooLargeException(MORE_THAN + MAX_ENTRIES + " entries");
            }
            if (walk.getDepth() >= MAX_LEVELS) {
                throw new TreeTooLargeException(MORE_THAN + MAX_LEVELS + " levels");
            }
            return filter.matchFilter(walk);
        }

        @Override
        public boolean shouldBeRecursive() {
            return filter.shouldBeRecursive();
        }

        // JGit 8.0.0 TreeFilter declares clone() abstract, without Object's contract: a filter with state copies itself
        @Override
        public TreeFilter clone() {
            return new CountingFilter(filter.clone());
        }

        @Override
        public String toString() {
            return "BOUNDED(" + filter + ")";
        }
    }
}
