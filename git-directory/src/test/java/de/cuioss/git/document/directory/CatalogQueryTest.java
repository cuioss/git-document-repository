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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;


import de.cuioss.git.document.testing.GitGenerators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** The query record of the catalog search (GDR-DIR-14): its criteria as given, and a rendering without the text. */
@EnableGeneratorController
@DisplayName("CatalogQuery: the query record of the catalog search")
class CatalogQueryTest {

    @Test
    @DisplayName("of lists the current entries of a catalog, withRetired and withText add their criterion")
    void shouldHoldTheCriteria() {
        var text = GitGenerators.distinctTexts().next();
        var query = CatalogQuery.of("company");
        var widened = query.withRetired().withText(text);

        assertAll(
                () -> assertEquals(new CatalogQuery("company", false, null), query, "the catalog alone"),
                () -> assertFalse(query.includeRetired(), "without the retired entries"),
                () -> assertNull(query.text(), "and without a text"),
                () -> assertEquals(new CatalogQuery("company", true, text), widened, "both criteria added"),
                () -> assertEquals(new CatalogQuery("company", false, text), query.withText(text),
                        "the text alone"),
                () -> assertTrue(query.withText(text).withRetired().includeRetired(), "in either order"));
    }

    @Test
    @DisplayName("GDR-NFR-3: the rendering tells whether a text is set and never the text")
    void shouldRenderNoText() {
        var text = GitGenerators.distinctTexts().next();

        assertAll(
                () -> assertEquals("CatalogQuery[catalog=company, includeRetired=false, text=none]",
                        CatalogQuery.of("company").toString(), "without a text"),
                () -> assertEquals("CatalogQuery[catalog=company, includeRetired=true, text=set]",
                        CatalogQuery.of("company").withRetired().withText(text).toString(), "with a text"));
    }

    @Test
    @DisplayName("a null catalog and a null text are refused")
    void shouldRefuseNull() {
        var query = CatalogQuery.of("company");

        assertAll(
                () -> assertThrows(NullPointerException.class, () -> CatalogQuery.of(null), "a null catalog"),
                () -> assertThrows(NullPointerException.class, () -> query.withText(null), "a null text"));
    }
}
