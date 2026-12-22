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
import java.util.Optional;


import org.jspecify.annotations.Nullable;

/**
 * An entry of a catalog (GDR-DIR-1): the common fields every entry carries, the parent of a team, the further fields
 * of an entry of an application catalog, the texts per language (GDR-DIR-9) and the display attributes (GDR-DIR-10).
 * An entry of a tag catalog is a tag, referenced as {@link #reference()} (GDR-DIR-11).
 *
 * @param catalog     the name of the catalog: {@code role}, {@code team} or the name of an application catalog
 * @param id          the id of the entry, unique in its catalog, of the form {@code [A-Za-z0-9_-]+}
 * @param name        the display name
 * @param description the description, or {@code null} when the entry has none
 * @param retired     whether the entry is retired; a retired entry still resolves, so a document that links it can be
 *                    saved
 * @param parent      the reference {@code team:<id>} of the parent team of a team, or {@code null}
 * @param fields       the fields of an application entry beyond the common ones, in the order of the source, values of
 *                     the JSON data model; empty for a role and a team. The keys {@code names}, {@code descriptions},
 *                     {@code color} and {@code icon} are common ones and never among them
 * @param translations the name and the description per language, beside the plain ones
 * @param display      the display attributes {@code color} and {@code icon}
 * @since 0.1
 */
public record CatalogEntry(String catalog, String id, String name, @Nullable String description, boolean retired,
@Nullable String parent, Map<String, @Nullable Object> fields, Translations translations, Display display) {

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
     * @param fields       the further fields
     * @param translations the texts per language
     * @param display      the display attributes
     * @throws NullPointerException if {@code catalog}, {@code id}, {@code name}, {@code fields}, {@code translations}
     *                              or {@code display} is {@code null}
     */
    public CatalogEntry {
        Objects.requireNonNull(catalog, "catalog");
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(name, "name");
        fields = unmodifiableCopy(Objects.requireNonNull(fields, "fields"));
        Objects.requireNonNull(translations, "translations");
        Objects.requireNonNull(display, "display");
    }

    /**
     * Creates an entry without texts per language and without display attributes.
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
    public CatalogEntry(String catalog, String id, String name, @Nullable String description, boolean retired,
            @Nullable String parent, Map<String, @Nullable Object> fields) {
        this(catalog, id, name, description, retired, parent, fields, Translations.none(), Display.none());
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

    /**
     * Returns the name in a language, falling back to the plain name. The caller chooses the language; the catalogs
     * never do.
     *
     * @param language the language code, as the catalog file writes it
     * @return the name of the language, else the plain name
     * @throws NullPointerException if {@code language} is {@code null}
     */
    public String name(String language) {
        return translations.name(language).orElse(name);
    }

    /**
     * Returns the description in a language, falling back to the plain description.
     *
     * @param language the language code, as the catalog file writes it
     * @return the description of the language, else the plain description, else empty
     * @throws NullPointerException if {@code language} is {@code null}
     */
    public Optional<String> description(String language) {
        return translations.description(language).or(() -> Optional.ofNullable(description));
    }

    /**
     * The display attributes of a catalog entry (GDR-DIR-10). The catalogs check their syntax only and never
     * interpret them: they hold no image and no URL, and how an entry is displayed is the application's matter.
     *
     * @param color a color of the form {@code #rrggbb}, six hexadecimal digits, or {@code null} when the entry has none
     * @param icon  a name the application maps to its own icon set, at most 64 characters of {@code [a-z0-9-]}, or
     *              {@code null} when the entry has none
     * @since 0.1
     */
    public record Display(@Nullable String color, @Nullable String icon) {

        private static final Display NONE = new Display(null, null);

        /**
         * Returns the display attributes of an entry that carries none.
         *
         * @return the attributes, both {@code null}
         */
        public static Display none() {
            return NONE;
        }
    }
}
