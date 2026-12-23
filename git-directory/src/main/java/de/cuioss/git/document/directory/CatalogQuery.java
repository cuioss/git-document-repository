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

import java.util.Objects;


import de.cuioss.git.document.store.TagCriteria;
import org.jspecify.annotations.Nullable;

/**
 * The query record of the catalog search (GDR-DIR-14), the {@code Finder} {@link Catalogs} is: the catalog to list,
 * whether its retired entries count, a text its entries' names contain, and the tags its entries hold.
 * <ul>
 * <li>{@code catalog}: the name of the catalog, the prefix of its references. Every query names one.</li>
 * <li>{@code includeRetired}: an option that widens the search. Without it a retired entry is left out, so a list for
 * picking offers none.</li>
 * <li>{@code text}: the plain name of the entry or one of its names per language contains the text, a prefix
 * included, ignoring case and diacritics. It is at most {@value SearchText#MAX_LENGTH} characters long and not blank;
 * {@code null} restricts nothing.</li>
 * <li>{@code tags}: the tags the entry itself holds (GDR-DIR-15) satisfy the criteria: every tag of {@code allOf}, at
 * least one of {@code anyOf} and none of {@code noneOf}. A criterion names a tag: a reference to an entry, a retired
 * one included, of a tag catalog that applies to {@code entries}. {@link TagCriteria#none()} restricts nothing. An
 * entry of a tag catalog holds no tags.</li>
 * </ul>
 * An entry must satisfy every criterion. The record holds the criteria as given: {@link Catalogs#find(CatalogQuery)}
 * refuses a name that is no catalog, a text that is blank, over-long or no well-formed text, and a tag criterion that
 * names no tag as a result naming the position, never the value. No rendering of the record carries the text.
 *
 * @param catalog        the name of the catalog
 * @param includeRetired whether retired entries match too
 * @param text           the text a name contains, or {@code null}
 * @param tags           the tag criteria
 * @since 0.1
 */
public record CatalogQuery(String catalog, boolean includeRetired, @Nullable String text, TagCriteria tags) {

    /**
     * Checks the components.
     *
     * @param catalog        the catalog
     * @param includeRetired whether retired entries match too
     * @param text           the text, or {@code null}
     * @param tags           the tag criteria
     * @throws NullPointerException if {@code catalog} or {@code tags} is {@code null}
     */
    public CatalogQuery {
        Objects.requireNonNull(catalog, "catalog");
        Objects.requireNonNull(tags, "tags");
    }

    /**
     * Returns the query of the entries of a catalog that are not retired.
     *
     * @param catalog the name of the catalog
     * @return the query
     * @throws NullPointerException if {@code catalog} is {@code null}
     */
    public static CatalogQuery of(String catalog) {
        return new CatalogQuery(catalog, false, null, TagCriteria.none());
    }

    /**
     * Returns this query with the retired entries matching too.
     *
     * @return the query
     */
    public CatalogQuery withRetired() {
        return new CatalogQuery(catalog, true, text, tags);
    }

    /**
     * Returns this query with the text a name contains.
     *
     * @param contained the text
     * @return the query
     * @throws NullPointerException if {@code contained} is {@code null}
     */
    public CatalogQuery withText(String contained) {
        return new CatalogQuery(catalog, includeRetired, Objects.requireNonNull(contained, "text"), tags);
    }

    /**
     * Returns this query with tag criteria, which replace those it holds.
     *
     * @param criteria the tag criteria
     * @return the query
     * @throws NullPointerException if {@code criteria} is {@code null}
     */
    public CatalogQuery withTags(TagCriteria criteria) {
        return new CatalogQuery(catalog, includeRetired, text, Objects.requireNonNull(criteria, "tags"));
    }

    /**
     * Renders the criteria without the text: only whether one is set.
     *
     * @return the rendering
     */
    @Override
    public String toString() {
        return "CatalogQuery[catalog=" + catalog + ", includeRetired=" + includeRetired + ", text="
                + (text == null ? "none" : "set") + ", tags=" + tags + "]";
    }
}
