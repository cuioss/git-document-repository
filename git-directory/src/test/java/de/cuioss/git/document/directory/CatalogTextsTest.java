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
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The texts per language of a catalog and of an entry (GDR-DIR-9) and the display attributes of an entry (GDR-DIR-10)
 * as values: {@link Translations}, {@link CatalogTexts} and the texts, the {@link CatalogEntry.Display} and the tags
 * (GDR-DIR-15) of a {@link CatalogEntry}. The values never choose a language: a caller names it, and the plain text
 * is the fallback.
 */
@DisplayName("Texts per language and display attributes: GDR-DIR-9, GDR-DIR-10")
class CatalogTextsTest {

    private static final Translations TRANSLATIONS = new Translations(Map.of("de", "Unternehmen"),
            Map.of("de", "Das Unternehmen", "fr", "L'entreprise"));

    @Test
    @DisplayName("translations answer the text of a language as written and nothing for another one")
    void shouldAnswerTextOfLanguage() {
        assertAll(
                () -> assertEquals(Optional.of("Unternehmen"), TRANSLATIONS.name("de"), "the name"),
                () -> assertEquals(Optional.empty(), TRANSLATIONS.name("fr"), "no name in French"),
                () -> assertEquals(Optional.empty(), TRANSLATIONS.name("DE"),
                        "the language is matched as written, the catalogs choose none"),
                () -> assertEquals(Optional.of("L'entreprise"), TRANSLATIONS.description("fr"), "the description"),
                () -> assertEquals(Optional.empty(), TRANSLATIONS.description("it"), "no description in Italian"),
                () -> assertEquals(new Translations(Map.of(), Map.of()), Translations.none(), "none holds no text"),
                () -> assertSame(Translations.none(), Translations.none(), "one instance"));
    }

    @Test
    @DisplayName("translations copy their maps, keep the order and refuse null")
    void shouldCopyTheMaps() {
        Map<String, String> names = new LinkedHashMap<>();
        names.put("fr", "Entreprise");
        names.put("de", "Unternehmen");
        var translations = new Translations(names, Map.of());
        names.put("it", "Azienda");
        Map<String, String> withNullText = new HashMap<>();
        withNullText.put("de", null);
        Map<String, String> withNullLanguage = new HashMap<>();
        withNullLanguage.put(null, "Unternehmen");
        Map<String, String> none = Map.of();
        Map<String, String> held = translations.names();

        assertAll(
                () -> assertEquals(List.of("fr", "de"), List.copyOf(held.keySet()), "a copy in the given order"),
                () -> assertThrows(UnsupportedOperationException.class, () -> held.put("it", "Azienda"),
                        "which cannot be changed"),
                () -> assertThrows(NullPointerException.class, () -> new Translations(null, none), "null names"),
                () -> assertThrows(NullPointerException.class, () -> new Translations(none, null),
                        "null descriptions"),
                () -> assertThrows(NullPointerException.class, () -> new Translations(withNullText, none),
                        "a null text"),
                () -> assertThrows(NullPointerException.class, () -> new Translations(withNullLanguage, none),
                        "a null language"),
                () -> assertThrows(NullPointerException.class, () -> translations.name(null), "a null language asked"),
                () -> assertThrows(NullPointerException.class, () -> translations.description(null),
                        "a null language asked"));
    }

    @Test
    @DisplayName("the texts of a catalog fall back to the plain text, and to nothing without one")
    void shouldFallBackToThePlainTextOfTheCatalog() {
        var texts = new CatalogTexts("company", "Company", "The company", TRANSLATIONS);
        var noTexts = Translations.none();
        var without = new CatalogTexts("skill", null, null, noTexts);

        assertAll(
                () -> assertEquals(Optional.of("Unternehmen"), texts.name("de"), "the name of the language"),
                () -> assertEquals(Optional.of("Company"), texts.name("fr"), "the plain name"),
                () -> assertEquals(Optional.of("L'entreprise"), texts.description("fr"),
                        "the description of the language"),
                () -> assertEquals(Optional.of("The company"), texts.description("it"), "the plain description"),
                () -> assertEquals(Optional.empty(), without.name("de"), "no name at all"),
                () -> assertEquals(Optional.empty(), without.description("de"), "no description at all"),
                () -> assertThrows(NullPointerException.class,
                        () -> new CatalogTexts(null, null, null, noTexts), "a null catalog"),
                () -> assertThrows(NullPointerException.class, () -> new CatalogTexts("skill", null, null, null),
                        "null translations"));
    }

    @Test
    @DisplayName("the texts of an entry fall back to its plain name and description, and an entry built without them carries no translation, no display attribute and no tag")
    void shouldFallBackToThePlainTextOfTheEntry() {
        var display = new CatalogEntry.Display("#0969da", "building");
        List<String> tags = new ArrayList<>(List.of("catalogs/company/gip"));
        var entry = new CatalogEntry("team", "payments", "Payments", "Of GIP", false, null, Map.of(), TRANSLATIONS,
                display, tags);
        var plain = new CatalogEntry("company", "acme", "Acme", null, false, null, Map.of());
        Map<String, Object> noFields = Map.of();
        List<String> noTags = List.of();
        List<String> nullTag = new ArrayList<>();
        nullTag.add(null);
        tags.add("catalogs/company/acme");
        List<String> held = entry.tags();

        assertAll(
                () -> assertEquals("Unternehmen", entry.name("de"), "the name of the language"),
                () -> assertEquals("Payments", entry.name("fr"), "the plain name"),
                () -> assertEquals(Optional.of("L'entreprise"), entry.description("fr"),
                        "the description of the language"),
                () -> assertEquals(Optional.of("Of GIP"), entry.description("it"), "the plain description"),
                () -> assertEquals(display, entry.display(), "the display attributes"),
                () -> assertEquals(List.of("catalogs/company/gip"), held, "the tags, copied when the entry was built"),
                () -> assertThrows(UnsupportedOperationException.class, () -> held.add("catalogs/company/acme"),
                        "and not to be changed"),
                () -> assertEquals(List.of(), plain.tags(), "an entry built without tags holds none"),
                () -> assertEquals("Acme", plain.name("de"), "an entry without translations"),
                () -> assertEquals(Optional.empty(), plain.description("de"), "and without a description"),
                () -> assertSame(Translations.none(), plain.translations(), "carries no translation"),
                () -> assertSame(CatalogEntry.Display.none(), plain.display(), "and no display attribute"),
                () -> assertEquals(new CatalogEntry.Display(null, null), CatalogEntry.Display.none(),
                        "none holds neither color nor icon"),
                () -> assertThrows(NullPointerException.class, () -> new CatalogEntry("company", "gip", "GIP", null,
                        false, null, noFields, null, display, noTags), "null translations"),
                () -> assertThrows(NullPointerException.class, () -> new CatalogEntry("company", "gip", "GIP", null,
                        false, null, noFields, TRANSLATIONS, null, noTags), "a null display"),
                () -> assertThrows(NullPointerException.class, () -> new CatalogEntry("company", "gip", "GIP", null,
                        false, null, noFields, TRANSLATIONS, display, null), "null tags"),
                () -> assertThrows(NullPointerException.class, () -> new CatalogEntry("company", "gip", "GIP", null,
                        false, null, noFields, TRANSLATIONS, display, nullTag), "a null tag"));
    }
}
