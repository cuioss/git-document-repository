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

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;


import org.eclipse.jgit.treewalk.TreeWalk;
import org.eclipse.jgit.treewalk.filter.TreeFilter;

/**
 * The document path convention of the store (GDR-STORE-2): which repository paths belong to which document or entry.
 * <p>
 * In the following {@code <collection>} is the {@linkplain DocumentCollection#directory() directory} of a collection,
 * its name below the path of its alias.
 * A path belongs to the document or entry {@code <collection>/<id>} when it is the file {@code <collection>/<id>}, a
 * file at any depth below the directory {@code <collection>/<id>/}, or the file {@code <collection>/<id>.<suffix>} with
 * a non-empty suffix, which may hold further dots but no slash. An id holds no dot, and no slash but the one of a
 * {@link DocumentCollection.Kind#PER_KEY} collection, whose id is {@code <key>/<ulid>} ({@link DocumentKey}), so the
 * first dot after the id starts the suffix. A path whose segment after the collection starts with a dot, such as
 * the counter file {@value #COUNTER} of a numbered collection, belongs to no document. Every path is repository-relative,
 * its segments separated by {@code /}.
 * <p>
 * The finalize takes the paths of one entry by {@link #belongs}; the index ({@link StoreIndex}) groups the files of a
 * tree into documents by {@link #documents} and maps the paths a commit changed to the documents it changed by
 * {@link #changed}.
 */
final class DocumentPaths {

    /** The detail of an edit of a per-key collection outside the readable key; it names no path. */
    static final String OUTSIDE_KEY = "edits: a path outside the readable key";

    /** The counter file of a numbered collection, below the collection's directory; no document. */
    static final String COUNTER = ".counter";

    private static final String COLLECTIONS = "collections";

    private DocumentPaths() {
    }

    /**
     * Returns the document or entry of a collection a path belongs to.
     *
     * @param collection the collection
     * @param path       the repository-relative path
     * @return the key of the document or entry, or empty when the path lies outside the collection's directory, belongs
     *         to no document, or names an id that does not fit the kind of the collection
     * @throws NullPointerException if an argument is {@code null}
     */
    static Optional<DocumentKey> key(DocumentCollection collection, String path) {
        Objects.requireNonNull(collection, "collection");
        Objects.requireNonNull(path, "path");
        String prefix = collection.directory() + "/";
        if (!path.startsWith(prefix)) {
            return Optional.empty();
        }
        String rest = path.substring(prefix.length());
        // the id of a per-key collection holds the readable key and a slash: the search starts behind them
        int from = collection.kind() == DocumentCollection.Kind.PER_KEY ? rest.indexOf('/') + 1 : 0;
        int slash = rest.indexOf('/', from);
        String id;
        if (slash < 0) {
            int dot = rest.indexOf('.');
            if (dot == rest.length() - 1) {
                return Optional.empty();
            }
            id = dot < 0 ? rest : rest.substring(0, dot);
        } else {
            id = rest.substring(0, slash);
            if (id.indexOf('.') >= 0 || slash == rest.length() - 1) {
                return Optional.empty();
            }
        }
        if (id.isEmpty()) {
            return Optional.empty();
        }
        var key = DocumentKey.of(collection, id);
        return key.isOk() ? Optional.ofNullable(key.value()) : Optional.empty();
    }

    /**
     * Tells whether a path belongs to a document or entry.
     *
     * @param key  the key of the document or entry
     * @param path the repository-relative path
     * @return whether the path is the document's file, lies below its directory or is its file with a suffix
     * @throws NullPointerException if an argument is {@code null}
     */
    static boolean belongs(DocumentKey key, String path) {
        Objects.requireNonNull(key, "key");
        return key(key.collection(), path).filter(key::equals).isPresent();
    }

    /**
     * Tells whether a write of a document or entry may name a path: any path but for a per-key collection, whose branch
     * holds only files kept under its readable key (GDR-STORE-29).
     *
     * @param key  the key of the document or entry
     * @param path the repository-relative path
     * @return whether the path may be written, moved or deleted
     */
    static boolean isWritable(DocumentKey key, String path) {
        return key.readableKey().map(readable -> path.startsWith(key.collection().directory() + "/" + readable + "/"))
                .orElse(true);
    }

    /**
     * Groups the paths of a tree into the documents and entries of the given collections (GDR-STORE-9).
     *
     * @param collections the collections whose documents are grouped
     * @param paths       the repository-relative paths of the files of a tree
     * @return the paths of every document or entry, by key, both in the order the paths come; a path that belongs to
     *         no document of the collections is left out
     * @throws NullPointerException if an argument or one of its elements is {@code null}
     */
    static Map<DocumentKey, List<String>> documents(Collection<DocumentCollection> collections, Iterable<String> paths) {
        Objects.requireNonNull(collections, COLLECTIONS);
        Map<DocumentKey, List<String>> documents = new LinkedHashMap<>();
        for (String path : Objects.requireNonNull(paths, "paths")) {
            key(collections, path).ifPresent(key -> documents.computeIfAbsent(key, k -> new ArrayList<>()).add(path));
        }
        return documents;
    }

    /**
     * Maps changed paths to the documents and entries of the given collections they change (GDR-STORE-9).
     *
     * @param collections the collections whose documents are looked for
     * @param paths       the repository-relative changed paths
     * @return the key of every document or entry with at least one changed path, in the order the paths come
     * @throws NullPointerException if an argument or one of its elements is {@code null}
     */
    static Set<DocumentKey> changed(Collection<DocumentCollection> collections, Iterable<String> paths) {
        Objects.requireNonNull(collections, COLLECTIONS);
        Set<DocumentKey> changed = new LinkedHashSet<>();
        for (String path : Objects.requireNonNull(paths, "paths")) {
            key(collections, path).ifPresent(changed::add);
        }
        return changed;
    }

    /**
     * The filter of a tree walk that takes the paths of one document or entry and enters only the directories on the
     * way to them (JGit 8.0.0 {@code TreeWalk.setFilter}; a recursive walk asks the filter for every directory before
     * it enters it). Every layout of a document names its paths by one prefix, {@code <collection>/<id>} followed by
     * the end of the path, a slash or a dot (the class description), so the filter takes exactly the entries with
     * that prefix: the file {@code <collection>/<id>}, everything below {@code <collection>/<id>/} and the files
     * {@code <collection>/<id>.<suffix>}. It may take a path that belongs to no document, as the file
     * {@code <collection>/<id>.}; {@link #documents} leaves such a path out, as it does for a walk of the whole
     * collection, so the grouped result is the same as that of the whole collection for this document.
     */
    static final class Within extends TreeFilter {

        private final String document;

        /**
         * @param key the document or entry whose paths the walk takes
         * @throws NullPointerException if {@code key} is {@code null}
         */
        Within(DocumentKey key) {
            Objects.requireNonNull(key, "key");
            this.document = key.collection().directory() + "/" + key.id();
        }

        @Override
        public boolean include(TreeWalk walker) {
            String path = walker.getPathString();
            if (path.length() < document.length()) {
                // a directory on the way to the document
                return walker.isSubtree() && document.startsWith(path + "/");
            }
            if (!path.startsWith(document)) {
                return false;
            }
            if (path.length() == document.length() || path.charAt(document.length()) == '/') {
                return true;
            }
            // the file with a suffix; a directory of that name belongs to no document
            return path.charAt(document.length()) == '.' && !walker.isSubtree()
                    && path.indexOf('/', document.length()) < 0;
        }

        @Override
        public boolean shouldBeRecursive() {
            return true;
        }

        @Override
        public TreeFilter clone() {
            // the filter holds no state of a walk
            return this;
        }
    }

    /**
     * The key of a path among the collections: that of the first collection whose directory holds a document the
     * path belongs to. The directories of the collections of one repository do not lie in one another, since their
     * names differ and the paths of two aliases of one repository do not overlap.
     */
    private static Optional<DocumentKey> key(Collection<DocumentCollection> collections, String path) {
        Objects.requireNonNull(path, "path");
        for (DocumentCollection collection : collections) {
            Optional<DocumentKey> key = key(Objects.requireNonNull(collection, "collection"), path);
            if (key.isPresent()) {
                return key;
            }
        }
        return Optional.empty();
    }
}
