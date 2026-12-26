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
import java.util.List;
import java.util.Map;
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
import org.eclipse.jgit.treewalk.filter.PathFilter;
import org.jspecify.annotations.Nullable;

/**
 * The collections of a clone below the path of an alias whose content the keys of an index do not show in full
 * (GDR-STORE-31), read from the commits of the branches without a contributor. One instance answers once.
 * <p>
 * A collection the index was not opened for is one when its directory lies at the tip of {@code main} or at the tip
 * of a branch of its name, {@code refs/heads/<name>} or {@code refs/heads/<name>/...}. A collection of the index is
 * one when a branch holds a file below its directory that belongs to none of the keys: a document its contributor
 * left out, one whose branch or id the kind the index declares does not reach, or a file of no document. The kind is
 * not trusted for that: {@code main} and the branch {@code refs/heads/<name>} are read for every document of the
 * collection, whatever its kind, and a branch {@code refs/heads/<name>/<rest>} for the content it is named after, the
 * file {@code <rest>}, the file {@code <rest>.<suffix>} and the files below {@code <rest>/}. Whatever else such a
 * branch holds is the state of {@code main} it started at. A file whose first segment below the directory of the
 * collection starts with a dot, such as the counter file, belongs to no document ({@link DocumentPaths}) and is
 * passed over.
 * <p>
 * Every tree is read on the bounded walk of {@link RepositoryReader#treeWalk(Repository)}. A branch of one document
 * whose key is shown is not read, and no branch of a collection is read once the collection is found.
 */
final class UnreadCollections {

    private final Repository repository;
    private final Map<String, DocumentCollection> indexed;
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
            for (Ref branch : repository.getRefDatabase().getRefsByPrefix(StoreReferences.HEADS)) {
                @Nullable ObjectId tip = branch.getObjectId();
                if (tip != null) {
                    read(walk, branch.getName(), indexedAt.apply(branch.getName()).orElse(tip));
                }
            }
        }
        return List.copyOf(found);
    }

    private void read(RevWalk walk, String branch, ObjectId commit) throws IOException {
        if (StoreReferences.MAIN.equals(branch)) {
            readMain(RepositoryReader.parseCommit(walk, commit).getTree());
            return;
        }
        String below = branch.substring(StoreReferences.HEADS.length());
        int slash = below.indexOf('/');
        String name = slash < 0 ? below : below.substring(0, slash);
        String rest = slash < 0 ? "" : below.substring(slash + 1);
        // a name already found, one of no collection and a branch whose one document is shown need no read
        if (found.contains(name) || !isCollectionName(name) || isShown(name, rest)) {
            return;
        }
        RevTree tree = RepositoryReader.parseCommit(walk, commit).getTree();
        @Nullable DocumentCollection collection = indexed.get(name);
        boolean unread = collection == null
                ? RepositoryReader.findMode(walk.getObjectReader(), directory(name), tree)
                .filter(FileMode.TREE::equals).isPresent()
                : holdsMore(tree, collection, rest);
        if (unread) {
            found.add(name);
        }
    }

    private void readMain(RevTree tree) throws IOException {
        directoriesBelow(tree).stream().filter(name -> !indexed.containsKey(name) && isCollectionName(name))
                .forEach(found::add);
        for (DocumentCollection collection : indexed.values()) {
            if (!found.contains(collection.name()) && holdsMore(tree, collection, "")) {
                found.add(collection.name());
            }
        }
    }

    /** Whether a branch is the working branch of a document the index shows: it holds no other document. */
    private boolean isShown(String name, String rest) {
        @Nullable DocumentCollection collection = indexed.get(name);
        if (collection == null || collection.kind() != DocumentCollection.Kind.PER_DOCUMENT) {
            return false;
        }
        @Nullable DocumentKey key = DocumentKey.of(collection, rest).value();
        return key != null && shown.contains(key);
    }

    /**
     * Whether a tree holds a file of a collection that belongs to no shown key.
     *
     * @param rest what the branch of the tree is named after below the name of the collection, empty for a branch that
     *             holds every document of it
     */
    private boolean holdsMore(RevTree tree, DocumentCollection collection, String rest) throws IOException {
        String prefix = collection.directory() + "/";
        return RepositoryReader.read(tree, "tree", () -> {
            try (TreeWalk walk = RepositoryReader.treeWalk(repository)) {
                walk.addTree(tree);
                walk.setRecursive(true);
                walk.setFilter(PathFilter.create(collection.directory()));
                while (walk.next()) {
                    String file = walk.getPathString();
                    // a file at the path of the directory itself is no content of the collection
                    if (file.startsWith(prefix) && isContent(file.substring(prefix.length()), rest)
                            && DocumentPaths.key(collection, file).filter(shown::contains).isEmpty()) {
                        return true;
                    }
                }
            }
            return false;
        });
    }

    /** Whether a file below the directory of a collection is content of a branch named after {@code rest}. */
    private static boolean isContent(String file, String rest) {
        if (file.startsWith(".")) {
            return false;
        }
        return rest.isEmpty() || file.equals(rest) || file.startsWith(rest + "/") || file.startsWith(rest + ".");
    }

    private boolean isCollectionName(String name) {
        // the kind does not matter: the name and the path are checked
        return DocumentCollection.of(name, DocumentCollection.Kind.PER_DOCUMENT, path).isOk();
    }

    private String directory(String name) {
        return path.isEmpty() ? name : path + "/" + name;
    }

    /** The names of the directories directly below the path in a tree. */
    private List<String> directoriesBelow(RevTree tree) throws IOException {
        String prefix = path.isEmpty() ? "" : path + "/";
        return RepositoryReader.read(tree, "tree", () -> {
            List<String> names = new ArrayList<>();
            try (TreeWalk walk = RepositoryReader.treeWalk(repository)) {
                walk.addTree(tree);
                walk.setRecursive(false);
                if (!path.isEmpty()) {
                    walk.setFilter(PathFilter.create(path));
                }
                while (walk.next()) {
                    String entry = walk.getPathString();
                    if (!walk.isSubtree()) {
                        continue;
                    }
                    if (prefix.startsWith(entry + "/")) {
                        // a directory on the way to the path
                        walk.enterSubtree();
                    } else if (entry.startsWith(prefix)) {
                        names.add(entry.substring(prefix.length()));
                    }
                }
            }
            return names;
        });
    }
}
