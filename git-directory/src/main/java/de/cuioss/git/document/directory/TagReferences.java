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
package de.cuioss.git.document.directory;

import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;


import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.TagCatalog;
import de.cuioss.git.document.store.TagCriteria;
import de.cuioss.git.document.store.TypedLink;

/**
 * What the tags of every carrier share (GDR-DIR-11): the parts of a tag reference {@code catalogs/<catalog>/<id>}, the
 * declaration of its tag catalog for a carrier, the rules a tag breaks whatever carries it, and the check of the tag
 * criteria of a query (GDR-STORE-23). {@link PersonTags} applies them to the tags of a person, {@link EntryTags} to
 * those of a catalog entry.
 * <p>
 * No refusal carries a tag: only its position and the rule it breaks.
 */
final class TagReferences {

    /** The field that holds the tags of a carrier, and the prefix of every position. */
    static final String FIELD = "tags";

    /** The rule of a text outside the form of a reference. */
    static final String NOT_A_REFERENCE = "not of the form catalogs/<catalog>/<id>";

    /** The rule of a tag whose catalog holds no entry of its id. */
    static final String UNKNOWN = "no entry of its tag catalog";

    /** The rule of a second tag of a catalog whose cardinality is {@code one}. */
    static final String SECOND_OF_ONE = "a second tag of a catalog of the cardinality one";

    /** The rule of a tag a list names twice. */
    static final String DUPLICATE = "a duplicate";

    /** The rule of a tag whose catalog cannot be read. */
    static final String CATALOG_UNREADABLE = CatalogSnapshot.UNREADABLE;

    private TagReferences() {
    }

    /**
     * Returns the name of the catalog of a tag.
     *
     * @param tag a text
     * @return the catalog a reference names, or the empty text for a text that is no reference
     */
    static String catalog(String tag) {
        return TagCriteria.reference(tag).map(TypedLink.CatalogLink::catalog).orElse("");
    }

    /**
     * Returns the id of the entry a tag names.
     *
     * @param tag a text
     * @return the id a reference names, or the empty text for a text that is no reference
     */
    static String id(String tag) {
        return TagCriteria.reference(tag).map(TypedLink.CatalogLink::id).orElse("");
    }

    /**
     * Returns the declaration of the catalog of a tag when it is a tag catalog that applies to a carrier.
     *
     * @param tag      a text
     * @param carrier  what carries the tag
     * @param declared the declaration of a tag catalog by its name, as the configuration holds it
     * @return the declaration, or empty for a text that is no reference or whose catalog is no tag catalog applying to
     *         the carrier
     */
    static Optional<TagCatalog> declaration(String tag, TagCatalog.Carrier carrier,
            Function<String, Optional<TagCatalog>> declared) {
        if (!TagCriteria.isReference(tag)) {
            return Optional.empty();
        }
        return declared.apply(catalog(tag)).filter(declaration -> declaration.appliesTo(carrier));
    }

    /**
     * Tells whether a readable tag catalog of a snapshot holds no entry of a tag.
     *
     * @param tag      a reference
     * @param snapshot the snapshot
     * @return whether the catalog of the tag is readable there and lacks its id; {@code false} for a catalog that
     *         cannot be read, whose tags go unchecked
     */
    static boolean knownAbsent(String tag, CatalogSnapshot snapshot) {
        Map<String, CatalogEntry> entries = snapshot.entries(catalog(tag));
        return entries != null && !entries.containsKey(id(tag));
    }

    /**
     * Checks the tag criteria of a query for one carrier, so a typing error is a result and never an empty list. A
     * retired tag is a tag: a query may name it.
     *
     * @param criteria      the criteria
     * @param carrier       what carries the tags the query searches
     * @param declared      the declaration of a tag catalog by its name
     * @param current       the snapshot of the catalogs the search answers from, or why there is none
     * @param notForCarrier the rule of a reference whose catalog is no tag catalog that applies to the carrier
     * @param <V>           the type of the value of the search
     * @return empty for criteria a search evaluates; else {@link StoreOutcome#MALFORMED} with
     *         {@code tags.<list>[<index>]: <rule>} for a criterion that names no tag, or
     *         {@link StoreOutcome#UNAVAILABLE} when the catalogs are detached or stale or the catalog of a criterion
     *         cannot be read
     */
    static <V> Optional<StoreResult<V>> checkQuery(TagCriteria criteria, TagCatalog.Carrier carrier,
            Function<String, Optional<TagCatalog>> declared, StoreResult<CatalogSnapshot> current,
            String notForCarrier) {
        if (criteria.isEmpty()) {
            return Optional.empty();
        }
        Optional<String> malformed = criteria.firstPosition(tag -> !TagCriteria.isReference(tag));
        if (malformed.isPresent()) {
            return Optional.of(refused(StoreOutcome.MALFORMED, malformed.get(), NOT_A_REFERENCE));
        }
        Optional<String> foreign = criteria.firstPosition(tag -> declaration(tag, carrier, declared).isEmpty());
        if (foreign.isPresent()) {
            return Optional.of(refused(StoreOutcome.MALFORMED, foreign.get(), notForCarrier));
        }
        if (!current.isOk()) {
            return Optional.of(new StoreResult<>(current.outcome(), null, current.detail()));
        }
        CatalogSnapshot snapshot = Objects.requireNonNull(current.value());
        Optional<String> unreadable = criteria.firstPosition(tag -> snapshot.entries(catalog(tag)) == null);
        if (unreadable.isPresent()) {
            return Optional.of(refused(StoreOutcome.UNAVAILABLE, unreadable.get(), CATALOG_UNREADABLE));
        }
        return criteria.firstPosition(tag -> knownAbsent(tag, snapshot))
                .map(position -> refused(StoreOutcome.MALFORMED, position, UNKNOWN));
    }

    private static <V> StoreResult<V> refused(StoreOutcome outcome, String position, String rule) {
        return StoreResult.of(outcome, FIELD + "." + position + ": " + rule);
    }
}
