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

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;


import org.jspecify.annotations.Nullable;

/**
 * An entry of a catalog (GDR-DIR-1): the common fields every entry carries, the parent of a team, and the further fields
 * of an entry of an application catalog.
 *
 * @param catalog     the name of the catalog: {@code role}, {@code team} or the name of an application catalog
 * @param id          the id of the entry, unique in its catalog, of the form {@code [A-Za-z0-9_-]+}
 * @param name        the display name
 * @param description the description, or {@code null} when the entry has none
 * @param retired     whether the entry is retired; a retired entry still resolves, so a document that links it can be
 *                    saved
 * @param parent      the reference {@code team:<id>} of the parent team of a team, or {@code null}
 * @param fields      the fields of an application entry beyond the common ones, in the order of the source, values of the
 *                    JSON data model; empty for a role and a team
 * @since 0.1
 */
public record CatalogEntry(String catalog, String id, String name, @Nullable String description, boolean retired,
@Nullable String parent, Map<String, @Nullable Object> fields) {

    /**
     * Checks the components and copies the fields into an unmodifiable map; every nested mapping and sequence is copied
     * into an unmodifiable one as well, in the order of the source, so a published entry cannot be changed at any
     * nesting level. A {@code null} value stays allowed.
     *
     * @param catalog     the catalog
     * @param id          the id
     * @param name        the display name
     * @param description the description
     * @param retired     whether the entry is retired
     * @param parent      the parent team
     * @param fields      the further fields
     * @throws NullPointerException if {@code catalog}, {@code id}, {@code name} or {@code fields} is {@code null}
     */
    public CatalogEntry {
        Objects.requireNonNull(catalog, "catalog");
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(name, "name");
        fields = unmodifiableCopy(Objects.requireNonNull(fields, "fields"));
    }

    /** Copies a mapping, its values copied by {@link #unmodifiableValue(Object)}, into an unmodifiable map in order. */
    private static <K> Map<K, @Nullable Object> unmodifiableCopy(Map<K, ? extends @Nullable Object> source) {
        Map<K, @Nullable Object> copy = new LinkedHashMap<>();
        source.forEach((key, value) -> copy.put(key, unmodifiableValue(value)));
        return Collections.unmodifiableMap(copy);
    }

    /**
     * Copies a value of the JSON data model: a mapping or a sequence into an unmodifiable one, recursively and in
     * order; a scalar and {@code null} are immutable and stay as they are.
     */
    private static @Nullable Object unmodifiableValue(@Nullable Object value) {
        if (value instanceof Map<?, ?> map) {
            return unmodifiableCopy(map);
        }
        if (value instanceof List<?> list) {
            List<@Nullable Object> copy = new ArrayList<>(list.size());
            for (Object item : list) {
                copy.add(unmodifiableValue(item));
            }
            return Collections.unmodifiableList(copy);
        }
        return value;
    }

    /**
     * Returns the reference of the entry, as a typed link names it.
     *
     * @return {@code <catalog>:<id>}
     */
    public String reference() {
        return catalog + ":" + id;
    }
}
