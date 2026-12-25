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

import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * A collection of documents of a repository and the way its documents are kept on branches (GDR-STORE-2).
 * <p>
 * The name is a segment of every reference of the collection, so it takes the alphabet of a repository alias,
 * {@code [a-z0-9-]+}, which contains no character git-check-ref-format(1) forbids, no dot and no slash. The names
 * {@value #MAIN_NAME} and {@value #CHECKPOINTS_NAME} are reserved: {@code refs/heads/main} is the finalized state, and
 * {@code refs/tags/checkpoints/<n>} are the checkpoints.
 *
 * <p>
 * The files of the collection lie in its {@link #directory()}: below the path of the logical alias the collection
 * belongs to (GDR-STORE-30), {@code <path>/<name>}, or {@code <name>} at the root of the repository. The path is no
 * part of a reference: two collections of one repository never share a name, whatever their paths.
 *
 * @param name the name of the collection, of the form {@code [a-z0-9-]+} and neither {@value #MAIN_NAME} nor
 *             {@value #CHECKPOINTS_NAME}
 * @param kind the way the documents of the collection are kept
 * @param path the path of the alias inside the repository ({@link StoreRepository#path()}): segments of the form
 *             {@code [a-z0-9-]+} separated by {@code /}, or the empty text for the root
 * @since 0.1
 */
public record DocumentCollection(String name, Kind kind, String path) {

    /** The reserved name of the branch of the finalized state. */
    public static final String MAIN_NAME = "main";

    /** The reserved name of the tag namespace of the checkpoints. */
    public static final String CHECKPOINTS_NAME = "checkpoints";

    private static final Set<String> RESERVED = Set.of(MAIN_NAME, CHECKPOINTS_NAME);

    /**
     * The way the documents of a collection are kept on branches.
     *
     * @since 0.1
     */
    public enum Kind {

        /**
         * One working branch per document, {@code refs/heads/<collection>/<id>}, the id being the document's ULID.
         */
        PER_DOCUMENT,

        /**
         * One collection branch, {@code refs/heads/<collection>}, holding every entry and the counter file; the id of
         * an entry is its readable number, such as {@code R-042}.
         */
        NUMBERED,

        /** Content without versions, saved onto {@code refs/heads/main} itself. */
        MAIN,

        /**
         * Content without versions on one branch per readable key, {@code refs/heads/<collection>/<key>}, such as the
         * messages of one recipient (GDR-STORE-29). The branch holds every file kept under its key and nothing else: it
         * starts empty, never at {@code main}. The id of one such file is {@code <key>/<ulid>}, so every file has its own
         * draft. The readable key is part of a reference name, which log messages and result details may name: it holds
         * nothing GDR-NFR-3 keeps out of them.
         */
        PER_KEY
    }

    /**
     * Checks the name, the kind and the path.
     *
     * @param name the name of the collection
     * @param kind the kind of the collection
     * @param path the path of the alias
     * @throws NullPointerException     if an argument is {@code null}
     * @throws IllegalArgumentException if the name lies outside {@code [a-z0-9-]+} or is reserved, or the path is no
     *                                  path of a registry entry
     */
    public DocumentCollection {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(path, "path");
        refusal(name, path).ifPresent(detail -> {
            throw new IllegalArgumentException(detail);
        });
    }

    /**
     * Creates a collection at the root of its repository.
     *
     * @param name the name of the collection
     * @param kind the kind of the collection
     * @throws NullPointerException     if an argument is {@code null}
     * @throws IllegalArgumentException if the name lies outside {@code [a-z0-9-]+} or is reserved
     */
    public DocumentCollection(String name, Kind kind) {
        this(name, kind, "");
    }

    /**
     * Creates a collection, refusing an invalid or reserved name as a result.
     *
     * @param name the name of the collection
     * @param kind the kind of the collection
     * @return {@link StoreOutcome#OK} with the collection, or {@link StoreOutcome#MALFORMED} with the detail
     *         {@code collection: invalid name} for a name outside {@code [a-z0-9-]+} or
     *         {@code collection: reserved name} for {@value #MAIN_NAME} or {@value #CHECKPOINTS_NAME}; the detail
     *         never carries the name
     * @throws NullPointerException if {@code name} or {@code kind} is {@code null}
     */
    public static StoreResult<DocumentCollection> of(String name, Kind kind) {
        return of(name, kind, "");
    }

    /**
     * Creates a collection below the path of a logical alias, refusing an invalid or reserved name and an invalid
     * path as a result.
     *
     * @param name the name of the collection
     * @param kind the kind of the collection
     * @param path the path of the alias inside the repository ({@link StoreRepository#path()})
     * @return {@link StoreOutcome#OK} with the collection, or {@link StoreOutcome#MALFORMED} with the detail
     *         {@code collection: invalid name}, {@code collection: reserved name} or {@code collection: invalid path};
     *         the detail never carries the name or the path
     * @throws NullPointerException if an argument is {@code null}
     */
    public static StoreResult<DocumentCollection> of(String name, Kind kind, String path) {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(path, "path");
        return refusal(name, path).<StoreResult<DocumentCollection>>map(detail -> StoreResult.of(
                StoreOutcome.MALFORMED, detail)).orElseGet(() -> StoreResult.ok(new DocumentCollection(name, kind,
                        path)));
    }

    /**
     * Returns the directory of the collection, below which its files lie.
     *
     * @return {@code <path>/<name>}, or {@code <name>} for a collection at the root; without a trailing {@code /}
     */
    public String directory() {
        return path.isEmpty() ? name : path + "/" + name;
    }

    /** Returns the detail refusing a name or a path, or empty for valid ones. */
    private static Optional<String> refusal(String name, String path) {
        if (!RepositoryRegistry.ALIAS.matcher(name).matches()) {
            return Optional.of("collection: invalid name");
        }
        if (RESERVED.contains(name)) {
            return Optional.of("collection: reserved name");
        }
        return StoreRepository.isPath(path) ? Optional.empty() : Optional.of("collection: invalid path");
    }
}
