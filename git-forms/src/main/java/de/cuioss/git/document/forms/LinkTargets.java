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

import java.util.Map;
import java.util.Objects;
import java.util.Optional;


import de.cuioss.git.document.store.AliasDocuments;
import de.cuioss.git.document.store.StoreIndex;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.TypedLink;
import org.jspecify.annotations.Nullable;

/**
 * The resolution of the targets of typed links (GDR-FORMS-8), which the application passes into
 * {@link DocumentTransitions}: the kinds of documents, the {@link StoreIndex} of every repository a link may name,
 * brought together per logical alias ({@link AliasDocuments}), and the {@link CatalogResolver} of the catalogs.
 * <p>
 * A {@link TypedLink.DocumentLink} exists when the configuration has a kind of its {@code kind}, the alias of the link is
 * the alias of that kind, and an index of that alias holds the id of the link in the collection of the kind: on
 * the working branch of a document, the collection branch of an entry, or {@code main}. A link with further pairs after its document exists exactly when the document exists, and the pairs are never
 * looked at. A document of an alias that rolled over is looked for in every repository of the alias (GDR-STORE-31). The
 * index holds a document only when a contributor is registered for its collection and returns a value for it
 * (GDR-STORE-9), so the application registers one for every collection a link may name. A
 * {@link TypedLink.CatalogLink} exists when the {@link CatalogResolver} says so, a retired entry included.
 * <p>
 * The resolution reads only the published values of the indexes ({@link AliasDocuments#locate(String, String)}),
 * no snapshot and no {@code open}, so it runs inside the per-attempt step of a save without the {@code REFUSED} a callback
 * that holds a lock of the clone receives, and it waits for no lock. An index reflects the branches of its clone at its
 * last refresh: a document created by another writer becomes a target once a fetch of this writer refreshed the index.
 * An instance holds no state of its own and may serve every thread, as far as its resolver does.
 *
 * @since 0.1
 */
public final class LinkTargets {

    /** The detail of a document link to an alias whose indexes the application did not pass. */
    static final String NO_INDEX = "link: no index for the alias of the kind";

    private final KindConfiguration kinds;
    private final Map<String, AliasDocuments> aliases;
    private final CatalogResolver catalogs;

    /**
     * Creates the resolution of link targets.
     *
     * @param kinds    the kinds of documents, which give the alias and the collection of each kind
     * @param aliases  the documents of every logical alias a document link may name, by the alias: the index of
     *                 every repository the alias names ({@link AliasDocuments})
     * @param catalogs the resolver of the catalog links
     * @throws NullPointerException     if an argument, an alias or its documents is {@code null}
     * @throws IllegalArgumentException if documents are passed under another alias than their own
     */
    public LinkTargets(KindConfiguration kinds, Map<String, AliasDocuments> aliases, CatalogResolver catalogs) {
        this.kinds = Objects.requireNonNull(kinds, "kinds");
        this.aliases = Map.copyOf(Objects.requireNonNull(aliases, "aliases"));
        if (!this.aliases.entrySet().stream().allMatch(entry -> entry.getKey().equals(entry.getValue().alias()))) {
            throw new IllegalArgumentException("aliases: documents of another alias");
        }
        this.catalogs = Objects.requireNonNull(catalogs, "catalogs");
    }

    /**
     * Tells whether the target of a link exists.
     *
     * @param link the link
     * @return {@link FormsOutcome#OK} with whether the target exists; for a document link to a kind whose repository
     *         has no index the passed-on {@link StoreOutcome#MALFORMED} with the detail {@value #NO_INDEX}; for a catalog
     *         link the non-success of the {@link CatalogResolver} passed on
     * @throws NullPointerException if {@code link} is {@code null}
     */
    public FormsResult<Boolean> exists(TypedLink link) {
        Objects.requireNonNull(link, "link");
        return switch (link) {
            case TypedLink.DocumentLink document -> documentExists(document);
            case TypedLink.CatalogLink entry -> catalogEntryExists(entry);
        };
    }

    /** The resolver of the catalogs, which the checks of the tag fields and the restricted link fields ask. */
    CatalogResolver catalogs() {
        return catalogs;
    }

    private FormsResult<Boolean> documentExists(TypedLink.DocumentLink link) {
        Optional<Kind> found = kinds.find(link.kind());
        if (found.isEmpty() || !found.get().repository().equals(link.alias())) {
            return FormsResult.ok(false);
        }
        @Nullable AliasDocuments documents = aliases.get(link.alias());
        if (documents == null) {
            return FormsResult.passOn(StoreResult.of(StoreOutcome.MALFORMED, NO_INDEX));
        }
        return FormsResult.ok(documents.locate(found.get().collection(), link.id()).isPresent());
    }

    private FormsResult<Boolean> catalogEntryExists(TypedLink.CatalogLink link) {
        StoreResult<Boolean> resolved = catalogs.resolve(link.catalog(), link.id());
        if (!resolved.isOk()) {
            return FormsResult.passOn(resolved);
        }
        return FormsResult.ok(Boolean.TRUE.equals(resolved.value()));
    }
}
