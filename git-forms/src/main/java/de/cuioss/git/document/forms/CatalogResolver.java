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

import java.util.Optional;


import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.TagCatalog;
import de.cuioss.git.document.store.TypedLink;

/**
 * Resolves the target of a {@link TypedLink.CatalogLink} (GDR-FORMS-8): tells whether a catalog holds an entry. A
 * catalog provider implements it, for example the directory of {@code git-directory}, and the application passes it
 * into {@link LinkTargets}.
 * <p>
 * A retired entry ({@code retired: true}) must resolve: it exists, so a document that links it can still be saved, and
 * {@link #resolve(String, String)} returns {@code true} for it. {@link #retired(String, String)} tells it from a
 * current entry, and {@link #tagCatalog(String)} declares the tag catalogs; both have a default, so a resolver of
 * plain links stays the one method {@code resolve}.
 * <p>
 * {@link #resolve(String, String)} is called inside the per-attempt step of a save, under the save locks of the store,
 * once per catalog link of the data and on every attempt. It must therefore return within milliseconds, read only
 * state it holds in memory, and call no remote service and no operation of the store; a slow or blocking resolver
 * holds up every save of the repository.
 * <p>
 * A resolver reports a catalog it cannot read as a result with an outcome other than {@link StoreOutcome#OK}, never by
 * an exception. Of the exceptions an implementation may throw, an {@link java.io.UncheckedIOException} for its own I/O
 * failure ends the save with the passed-on {@code GitOutcome.FAILED}, as the store ends a save whose step throws one
 * ({@link de.cuioss.git.document.store.SaveStep}); the save is not retried, and the detail names only the class of the
 * exception. Every other exception, a bug of the resolver included, propagates unchanged to the caller of the
 * {@link DocumentTransitions} operation whose save checks the link, with nothing pushed; the same holds when the link is
 * checked on the saved commit of an unchanged save or on the tip of a resumed finalize.
 *
 * @since 0.1
 */
@FunctionalInterface
public interface CatalogResolver {

    /**
     * Tells whether a catalog holds an entry.
     *
     * @param catalog the name of the catalog, of the form {@code [a-z0-9-]+}
     * @param id      the id of the entry, of the form {@code [A-Za-z0-9_-]+}; data of the document, never logged
     * @return {@link StoreOutcome#OK} with {@code true} when the catalog holds the entry, a retired entry included, and
     *         {@code false} when it does not hold it or the catalog is unknown; any other outcome when the catalog
     *         cannot be read, which refuses the save with that outcome passed on; a detail never names the id
     */
    StoreResult<Boolean> resolve(String catalog, String id);

    /**
     * Tells whether an entry is retired, for the fields that refuse a newly assigned retired entry: a tag field
     * (GDR-FORMS-10) and a link field restricted to named catalogs (GDR-FORMS-12). It is called like
     * {@link #resolve(String, String)}, inside the per-attempt step of a save, after that call answered {@code true}
     * for the same entry: once for every tag and for every link of a restricted field that resolved, whether or not
     * the document holds the value already.
     * <p>
     * The default answers {@code false} for every entry: a resolver that does not implement the method knows no
     * retired entry, and no save is refused for one.
     *
     * @param catalog the name of the catalog, of the form {@code [a-z0-9-]+}
     * @param id      the id of the entry, of the form {@code [A-Za-z0-9_-]+}; data of the document, never logged
     * @return {@link StoreOutcome#OK} with {@code true} for a retired entry and {@code false} for any other entry and
     *         for an entry or catalog the resolver does not hold; any other outcome when the catalog cannot be read,
     *         which refuses the save with that outcome passed on; a detail never names the id
     */
    default StoreResult<Boolean> retired(String catalog, String id) {
        return StoreResult.ok(false);
    }

    /**
     * Returns the declaration of a tag catalog (GDR-FORMS-10): what may carry its tags and how many of them one
     * carrier holds. A tag field and the tag criteria of the document search accept only a reference into a catalog
     * this method declares for {@link TagCatalog.Carrier#DOCUMENTS}. The declaration is configuration, so the method
     * answers without a read and whether or not the catalog can be read.
     * <p>
     * The default declares no tag catalog: with a resolver that does not implement the method every tag field and
     * every tag criterion is refused.
     *
     * @param catalog the name of a catalog
     * @return the declaration, or empty for a catalog that is no tag catalog
     */
    default Optional<TagCatalog> tagCatalog(String catalog) {
        return Optional.empty();
    }
}
