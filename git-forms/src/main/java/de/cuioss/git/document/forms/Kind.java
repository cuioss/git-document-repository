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
package de.cuioss.git.document.forms;

import java.util.Objects;


import de.cuioss.git.document.store.DocumentCollection;
import de.cuioss.git.document.store.StoreRepository;
import org.jspecify.annotations.Nullable;

/**
 * A kind of document, defined by configuration only (GDR-FORMS-1).
 * <p>
 * A kind with {@link #numbering()} is a numbered collection, one without it a per-document collection
 * (GDR-STORE-2). The schema, the template, the workflow and the stages are repository-relative references to files
 * of the configuration; the kind does not read them.
 *
 * @param id         the id of the kind, used in links ({@code <alias>/<id>/<document>}); lower-case letters, digits and
 *                   hyphens
 * @param repository the logical alias of the repository registry that holds the documents of the kind
 * @param collection the collection of the kind, which names its branches; lower-case letters, digits and hyphens
 * @param schema     the reference to the JSON Schema of the kind
 * @param template   the reference to the template, present for every per-document kind, optional for a numbered kind
 * @param workflow   the reference to the unit of the workflow, its states and transitions ({@link DocumentUnits})
 * @param stages     the reference to the file of the stages and deadlines ({@link StageSet}); {@code null} for a kind
 *                   with neither
 * @param numbering  the running numbers of a numbered kind; {@code null} for a per-document kind
 * @param attachmentsMaxSize the largest attached file of the kind in bytes ({@code attachments.max-size}), which
 *                   lowers the limit of the store, {@code store.binaries.max-size}, and never raises it; {@code null}
 *                   for a kind that keeps the limit of the store
 * @param path       the path of the alias inside its repository, below which the directory of the collection lies
 *                   (GDR-FORMS-23): segments of the form {@code [a-z0-9-]+} separated by {@code /}, or the empty text
 *                   for the root. The kind configuration takes it from the repository the alias starts with; for a
 *                   further repository of the alias, {@link #at(String)} gives the kind below that path
 * @since 0.1
 */
public record Kind(String id, String repository, String collection, String schema, @Nullable String template,
String workflow, @Nullable String stages, @Nullable Numbering numbering, @Nullable Long attachmentsMaxSize,
String path) {

    /**
     * Checks the components.
     *
     * @param id         the id
     * @param repository the repository alias
     * @param collection the collection
     * @param schema     the schema reference
     * @param template   the template reference, or {@code null}
     * @param workflow   the workflow reference
     * @param stages     the reference to the stages and deadlines, or {@code null}
     * @param numbering  the numbering, or {@code null}
     * @param attachmentsMaxSize the largest attached file in bytes, or {@code null}
     * @param path       the path of the alias
     * @throws NullPointerException     if a component other than {@code template}, {@code stages}, {@code numbering} and
     *                                  {@code attachmentsMaxSize} is {@code null}
     * @throws IllegalArgumentException if a per-document kind has no template, {@code attachmentsMaxSize} is less
     *                                  than 1, or the path is no path of a registry entry
     */
    public Kind {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(repository, "repository");
        Objects.requireNonNull(collection, "collection");
        Objects.requireNonNull(schema, "schema");
        Objects.requireNonNull(workflow, "workflow");
        if (numbering == null && template == null) {
            throw new IllegalArgumentException("a per-document kind needs a template");
        }
        if (attachmentsMaxSize != null && attachmentsMaxSize < 1) {
            throw new IllegalArgumentException("attachmentsMaxSize must be positive");
        }
        Objects.requireNonNull(path, "path");
        if (!StoreRepository.isPath(path)) {
            throw new IllegalArgumentException("path: not a path of a registry entry");
        }
    }

    /**
     * Creates a kind without stages and deadlines that keeps the limit of the store for its attached files.
     *
     * @param id         the id
     * @param repository the repository alias
     * @param collection the collection
     * @param schema     the schema reference
     * @param template   the template reference, or {@code null}
     * @param workflow   the workflow reference
     * @param numbering  the numbering, or {@code null}
     * @throws NullPointerException     if a component other than {@code template} and {@code numbering} is
     *                                  {@code null}
     * @throws IllegalArgumentException if a per-document kind has no template
     */
    public Kind(String id, String repository, String collection, String schema, @Nullable String template,
            String workflow, @Nullable Numbering numbering) {
        this(id, repository, collection, schema, template, workflow, null, numbering, null, "");
    }

    /**
     * Returns this kind below another path: the kind as a further repository of its alias holds it.
     *
     * @param path the path of the alias inside that repository ({@code StoreRepository.path()})
     * @return the kind with that path and every other component unchanged
     * @throws NullPointerException     if {@code path} is {@code null}
     * @throws IllegalArgumentException if the path is no path of a registry entry
     */
    public Kind at(String path) {
        return new Kind(id, repository, collection, schema, template, workflow, stages, numbering,
                attachmentsMaxSize, path);
    }

    /**
     * Returns this kind with a file of stages and deadlines.
     *
     * @param reference the reference to the file of the stages and deadlines ({@link StageSet})
     * @return the kind with that reference and every other component unchanged
     * @throws NullPointerException if {@code reference} is {@code null}
     */
    public Kind withStages(String reference) {
        return new Kind(id, repository, collection, schema, template, workflow,
                Objects.requireNonNull(reference, "reference"), numbering, attachmentsMaxSize, path);
    }

    /**
     * Returns the collection of the kind as the store names it: numbered for a kind with running numbers, per
     * document otherwise, below the path of the kind.
     *
     * @return the collection
     * @throws IllegalArgumentException if the collection of the kind is no name of a collection of the store
     */
    public DocumentCollection documentCollection() {
        return new DocumentCollection(collection,
                isNumbered() ? DocumentCollection.Kind.NUMBERED : DocumentCollection.Kind.PER_DOCUMENT, path);
    }

    /**
     * Tells whether the kind is a numbered collection.
     *
     * @return whether the kind has running numbers
     */
    public boolean isNumbered() {
        return numbering != null;
    }
}
