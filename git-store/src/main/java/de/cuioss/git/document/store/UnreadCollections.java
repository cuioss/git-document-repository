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
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;


import de.cuioss.git.document.core.RepositoryReader;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevTree;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.treewalk.TreeWalk;
import org.eclipse.jgit.treewalk.filter.AndTreeFilter;
import org.eclipse.jgit.treewalk.filter.PathFilter;
import org.eclipse.jgit.treewalk.filter.TreeFilter;
import org.jspecify.annotations.Nullable;

/**
 * The collections of a clone below the path of an alias whose content the keys of an index do not show in full
 * (GDR-STORE-31), read from the commits of the branches without a contributor. One instance answers once.
 * <p>
 * Every branch is read, whatever its name, since a branch may hold more than the document it is named after. A
 * collection the index was not opened for is one when a branch holds its directory. A collection of the index is one
 * when a branch holds a file below its directory that belongs to none of the keys: a document its contributor left out,
 * one whose branch or id the kind the index declares does not reach, or a file of no document. In a collection of the
 * index, a file whose first segment below the directory starts with a dot, such as the counter file, belongs to no
 * document ({@link DocumentPaths}) and is passed over.
 * <p>
 * {@code main} is read first and in full, every other branch only where it differs from {@code main}: what both hold
 * was judged there. Every tree is read on the bounded walk of {@link RepositoryReader#treeWalk}, and a collection is
 * not entered again once it is found.
 */
final class UnreadCollections {

    private final Repository repository;
    private final Map<String, DocumentCollection> indexed;
    private final String prefix;
    private final TreeFilter belowPath;
    private final String path;
    private final Set<DocumentKey> shown;
    private final Set<String> found = new TreeSet<>();

    /**
     * Creates the comparison of one repository.
     *
     * @param repository the clone
     * @param indexed    the collections the index was opened for, by name
     * @param path       the path of the alias inside the repository, empty for the root
     * @param shown      the keys the index shows
     */
    UnreadCollections(Repository repository, Map<String, DocumentCollection> indexed, String path,
            Set<DocumentKey> shown) {
        this.repository = repository;
        this.indexed = indexed;
        this.path = path;
        this.prefix = path.isEmpty() ? "" : path + "/";
        this.belowPath = path.isEmpty() ? TreeFilter.ALL : PathFilter.create(path);
        this.shown = shown;
    }

    /**
     * Reads the branches of the clone.
     *
     * @param indexedAt the commit the index shows a branch at, empty for a branch it does not hold, which is read at
     *                  its tip
     * @return the names of the collections, sorted and distinct
     * @throws IOException if the references of the clone, the commit of a branch or one of its trees cannot be read,
     *                     one above the bound of a tree included
     */
    List<String> names(Function<String, Optional<ObjectId>> indexedAt) throws IOException {
        try (RevWalk walk = RepositoryReader.walk(repository)) {
            @Nullable Ref main = RepositoryReader.reference(repository, StoreReferences.MAIN).orElse(null);
            @Nullable RevTree mainTree = main == null ? null : tree(walk, main, indexedAt);
            if (mainTree != null) {
                read(walk, mainTree, null);
            }
            for (Ref branch : RepositoryReader.references(repository, StoreReferences.HEADS)) {
                @Nullable RevTree tree = StoreReferences.MAIN.equals(branch.getName()) ? null
                        : tree(walk, branch, indexedAt);
                if (tree != null) {
                    read(walk, tree, mainTree);
                }
            }
        }
        return List.copyOf(found);
    }

    /** The tree of a branch, or {@code null} for a reference without a commit. */
    private static @Nullable RevTree tree(RevWalk walk, Ref branch, Function<String, Optional<ObjectId>> indexedAt)
            throws IOException {
        @Nullable ObjectId commit = indexedAt.apply(branch.getName()).orElse(branch.getObjectId());
        return commit == null ? null : RepositoryReader.parseCommit(walk, commit).getTree();
    }

    /** Reads a tree, only where it differs from one that was read when that is given. */
    private void read(RevWalk commits, RevTree tree, @Nullable RevTree known) throws IOException {
        RepositoryReader.read(tree, "tree", () -> {
            try (TreeWalk walk = RepositoryReader.treeWalk(commits.getObjectReader())) {
                int position = walk.addTree(tree);
                if (known != null) {
                    walk.addTree(known);
                }
                walk.setRecursive(false);
                walk.setFilter(known == null ? belowPath : AndTreeFilter.create(belowPath, TreeFilter.ANY_DIFF));
                while (walk.next()) {
                    FileMode mode = walk.getFileMode(position);
                    // what only the known tree holds has no mode here
                    if (FileMode.TREE.equals(mode)) {
                        if (isToRead(walk.getPathString())) {
                            walk.enterSubtree();
                        }
                    } else if (!FileMode.MISSING.equals(mode)) {
                        judge(walk.getPathString());
                    }
                }
            }
            return found;
        });
    }

    /** Whether a directory is entered; one of a collection the index was not opened for is found instead. */
    private boolean isToRead(String directory) {
        if (!directory.startsWith(prefix)) {
            // a directory on the way to the path
            return true;
        }
        String below = directory.substring(prefix.length());
        if (below.isEmpty()) {
            return true;
        }
        String name = firstSegment(below);
        if (indexed.containsKey(name)) {
            return !found.contains(name);
        }
        if (isCollectionName(name)) {
            found.add(name);
        }
        return false;
    }

    /** Finds the collection of a file that belongs to no shown key. */
    private void judge(String file) {
        if (!file.startsWith(prefix)) {
            return;
        }
        String below = file.substring(prefix.length());
        String name = firstSegment(below);
        // a file at the path of the directory itself is no content of the collection
        if (name.length() == below.length() || found.contains(name) || below.charAt(name.length() + 1) == '.') {
            return;
        }
        DocumentCollection collection = Objects.requireNonNull(indexed.get(name), "only these are entered");
        if (DocumentPaths.key(collection, file).filter(shown::contains).isEmpty()) {
            found.add(name);
        }
    }

    private static String firstSegment(String below) {
        int slash = below.indexOf('/');
        return slash < 0 ? below : below.substring(0, slash);
    }

    private boolean isCollectionName(String name) {
        // the kind does not matter: the name and the path are checked
        return DocumentCollection.of(name, DocumentCollection.Kind.PER_DOCUMENT, path).isOk();
    }
}
