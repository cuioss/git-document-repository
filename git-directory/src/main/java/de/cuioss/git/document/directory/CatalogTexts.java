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
import java.util.Optional;


import org.jspecify.annotations.Nullable;

/**
 * The texts a catalog carries of its own (GDR-DIR-9): its plain name and description and those per language. A list
 * file holds them in its root mapping, a catalog of one file per entry in the reserved file
 * {@value CatalogSnapshot#META_FILE} of its directory.
 *
 * @param catalog      the name of the catalog, the prefix of its references
 * @param name         the plain name, the fallback for every language, or {@code null} when the catalog has none
 * @param description  the plain description, or {@code null} when the catalog has none
 * @param translations the name and the description per language
 * @since 0.1
 */
public record CatalogTexts(String catalog, @Nullable String name, @Nullable String description,
Translations translations) {

    /**
     * Checks the components.
     *
     * @param catalog      the catalog
     * @param name         the plain name, or {@code null}
     * @param description  the plain description, or {@code null}
     * @param translations the texts per language
     * @throws NullPointerException if {@code catalog} or {@code translations} is {@code null}
     */
    public CatalogTexts {
        Objects.requireNonNull(catalog, "catalog");
        Objects.requireNonNull(translations, "translations");
    }

    /**
     * Returns the name in a language, falling back to the plain name.
     *
     * @param language the language code, as the catalog file writes it
     * @return the name of the language, else the plain name, else empty
     * @throws NullPointerException if {@code language} is {@code null}
     */
    public Optional<String> name(String language) {
        return translations.name(language).or(() -> Optional.ofNullable(name));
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
}
