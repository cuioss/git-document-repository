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

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;


import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.TagCatalog;
import de.cuioss.git.document.store.TagCriteria;
import org.jspecify.annotations.Nullable;

/**
 * The rules of the tags of a catalog entry (GDR-DIR-15): which tags the field {@code tags} of an entry may hold and
 * which a catalog search may name. A tag is a reference {@code catalogs/<catalog>/<id>} to an entry of a tag catalog
 * (GDR-DIR-11) whose {@code applies-to} names {@code entries}, within the {@code cardinality} of that catalog.
 * <p>
 * An invalid tag makes the catalog of its entry unreadable, as other invalid catalog content does (GDR-DIR-9). The
 * rules a file can be judged by alone are those of {@link #refusal(List, Function)}: the form of each tag, its
 * catalog, a tag twice and the cardinality. Whether the tag catalog holds the id is known only once every catalog is
 * read, so {@link CatalogSnapshot} checks it after them, and leaves it unchecked while the tag catalog cannot be read.
 * A retired tag is a tag: the reading accepts it, and who edits a catalog adds none.
 * <p>
 * No refusal carries a tag: only its position and the rule it breaks.
 */
final class EntryTags {

    /** The rule of a field {@code tags} that is no sequence. */
    static final String NOT_A_SEQUENCE = "not a sequence";

    /** The rule of a tag whose catalog is no tag catalog that applies to catalog entries. */
    static final String NOT_FOR_ENTRIES = "no tag catalog that applies to entries";

    /** The rule of a field {@code tags} in an entry of a tag catalog, which holds none. */
    static final String IN_TAG_CATALOG = "an entry of a tag catalog holds no tags";

    private EntryTags() {
    }

    /**
     * Checks the items of the field {@code tags} of an entry by the rules its file decides alone.
     *
     * @param items    the items of the field, in their order
     * @param declared the declaration of a tag catalog by its name, as the configuration holds it
     * @return {@code [<index>]: <rule>} for the first item that is no reference, whose catalog is no tag catalog
     *         applying to {@code entries}, that the list holds twice, or that is a second tag of a catalog of the
     *         cardinality {@code one}; empty when every item passes
     */
    static Optional<String> refusal(List<?> items, Function<String, Optional<TagCatalog>> declared) {
        Set<String> seen = new HashSet<>();
        Set<String> oneOf = new HashSet<>();
        for (int index = 0; index < items.size(); index++) {
            @Nullable String rule = rule(items.get(index), declared, seen, oneOf);
            if (rule != null) {
                return Optional.of("[" + index + "]: " + rule);
            }
        }
        return Optional.empty();
    }

    /**
     * Returns the rule an item breaks, or {@code null}: the rule of the item itself, then that of an item the list
     * held before it, which {@code seen} and {@code oneOf} collect.
     */
    private static @Nullable String rule(@Nullable Object item, Function<String, Optional<TagCatalog>> declared,
            Set<String> seen, Set<String> oneOf) {
        if (!(item instanceof String tag) || !TagCriteria.isReference(tag)) {
            return TagReferences.NOT_A_REFERENCE;
        }
        Optional<TagCatalog> declaration = TagReferences.declaration(tag, TagCatalog.Carrier.ENTRIES, declared);
        if (declaration.isEmpty()) {
            return NOT_FOR_ENTRIES;
        }
        if (!seen.add(tag)) {
            return TagReferences.DUPLICATE;
        }
        boolean second = declaration.get().cardinality() == TagCatalog.Cardinality.ONE
                && !oneOf.add(TagReferences.catalog(tag));
        return second ? TagReferences.SECOND_OF_ONE : null;
    }

    /**
     * Checks the tag criteria of a catalog search (GDR-DIR-14).
     *
     * @param criteria the criteria
     * @param declared the declaration of a tag catalog by its name
     * @param snapshot the snapshot the search answers from
     * @param <V>      the type of the value of the search
     * @return empty for criteria the search evaluates; else {@link StoreOutcome#MALFORMED} with
     *         {@code tags.<list>[<index>]: <rule>} for a criterion that is no reference, whose catalog is no tag
     *         catalog applying to {@code entries} or that names no entry of its catalog, or
     *         {@link StoreOutcome#UNAVAILABLE} with {@code tags.<list>[<index>]: catalog: unreadable} for a criterion
     *         whose tag catalog cannot be read
     */
    static <V> Optional<StoreResult<V>> checkQuery(TagCriteria criteria,
            Function<String, Optional<TagCatalog>> declared, CatalogSnapshot snapshot) {
        return TagReferences.checkQuery(criteria, TagCatalog.Carrier.ENTRIES, declared, StoreResult.ok(snapshot),
                NOT_FOR_ENTRIES);
    }
}
