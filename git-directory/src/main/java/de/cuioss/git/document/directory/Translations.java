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

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * The texts of a catalog or of a catalog entry per language (GDR-DIR-9): a name and a description, each keyed by a
 * BCP 47 language code as the catalog file writes it. The catalogs validate the shape of the maps and never choose a
 * language: the application names the code it wants and falls back to the plain text.
 *
 * @param names        the name per language code, in the order of the source, possibly empty
 * @param descriptions the description per language code, in the order of the source, possibly empty
 * @since 0.1
 */
public record Translations(Map<String, String> names, Map<String, String> descriptions) {

    private static final String LANGUAGE = "language";

    private static final Translations NONE = new Translations(Map.of(), Map.of());

    /**
     * Copies the maps into unmodifiable ones, in their order.
     *
     * @param names        the names
     * @param descriptions the descriptions
     * @throws NullPointerException if a map, a key or a text is {@code null}
     */
    public Translations {
        names = copy(Objects.requireNonNull(names, "names"));
        descriptions = copy(Objects.requireNonNull(descriptions, "descriptions"));
    }

    private static Map<String, String> copy(Map<String, String> source) {
        Map<String, String> copy = new LinkedHashMap<>();
        source.forEach((language, text) -> copy.put(Objects.requireNonNull(language, LANGUAGE),
                Objects.requireNonNull(text, "text")));
        return Collections.unmodifiableMap(copy);
    }

    /**
     * Returns the texts of a catalog or an entry that carries none per language.
     *
     * @return the texts with two empty maps
     */
    public static Translations none() {
        return NONE;
    }

    /**
     * Returns the name in a language.
     *
     * @param language the language code, as the catalog file writes it
     * @return the name, or empty when the language has none
     * @throws NullPointerException if {@code language} is {@code null}
     */
    public Optional<String> name(String language) {
        return Optional.ofNullable(names.get(Objects.requireNonNull(language, LANGUAGE)));
    }

    /**
     * Returns the description in a language.
     *
     * @param language the language code, as the catalog file writes it
     * @return the description, or empty when the language has none
     * @throws NullPointerException if {@code language} is {@code null}
     */
    public Optional<String> description(String language) {
        return Optional.ofNullable(descriptions.get(Objects.requireNonNull(language, LANGUAGE)));
    }
}
