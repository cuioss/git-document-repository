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
package de.cuioss.git.document.store;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The declaration of a tag catalog: its name, what may carry its tags and how many of them one carrier holds. The
 * words a configuration names a carrier and a cardinality by are the contract and therefore literals.
 */
@DisplayName("TagCatalog")
class TagCatalogTest {

    private static final String NAME = "company";

    @Test
    @DisplayName("Should keep the name, the carriers and the cardinality")
    void keepsItsComponents() {
        var carriers = EnumSet.of(TagCatalog.Carrier.PERSONS, TagCatalog.Carrier.ENTRIES);

        var catalog = new TagCatalog(NAME, carriers, TagCatalog.Cardinality.ONE);
        carriers.add(TagCatalog.Carrier.DOCUMENTS);

        assertAll(
                () -> assertEquals(NAME, catalog.name(), "name"),
                () -> assertEquals(Set.of(TagCatalog.Carrier.PERSONS, TagCatalog.Carrier.ENTRIES),
                        catalog.appliesTo(), "the carriers are copied"),
                () -> assertEquals(TagCatalog.Cardinality.ONE, catalog.cardinality(), "cardinality"),
                () -> assertTrue(catalog.appliesTo(TagCatalog.Carrier.PERSONS), "applies to persons"),
                () -> assertFalse(catalog.appliesTo(TagCatalog.Carrier.DOCUMENTS), "not to documents"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "Company", "com pany", "catalogs/company/gip", "c_1"})
    @DisplayName("Should refuse a name outside [a-z0-9-]+ naming the rule only")
    void refusesANameOutsideTheForm(String name) {
        var carriers = Set.of(TagCatalog.Carrier.PERSONS);

        var refused = assertThrows(IllegalArgumentException.class,
                () -> new TagCatalog(name, carriers, TagCatalog.Cardinality.MANY));

        assertEquals("name: not of the form [a-z0-9-]+", refused.getMessage(), "the rule, never the name");
    }

    @Test
    @DisplayName("Should refuse a catalog without a carrier and a missing component")
    void refusesNoCarrierAndNull() {
        Set<TagCatalog.Carrier> none = Set.of();
        var carriers = Set.of(TagCatalog.Carrier.PERSONS);
        var catalog = new TagCatalog(NAME, carriers, TagCatalog.Cardinality.MANY);

        assertAll(
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new TagCatalog(NAME, none, TagCatalog.Cardinality.MANY), "no carrier"),
                () -> assertThrows(NullPointerException.class,
                        () -> new TagCatalog(null, carriers, TagCatalog.Cardinality.MANY), "name"),
                () -> assertThrows(NullPointerException.class,
                        () -> new TagCatalog(NAME, null, TagCatalog.Cardinality.MANY), "carriers"),
                () -> assertThrows(NullPointerException.class, () -> new TagCatalog(NAME, carriers, null),
                        "cardinality"),
                () -> assertThrows(NullPointerException.class, () -> catalog.appliesTo((TagCatalog.Carrier) null),
                        "the carrier asked for"));
    }

    @ParameterizedTest
    @EnumSource(TagCatalog.Carrier.class)
    @DisplayName("Should find every carrier by the word a configuration names it by")
    void findsACarrierByItsWord(TagCatalog.Carrier carrier) {
        assertEquals(Optional.of(carrier), TagCatalog.Carrier.of(carrier.key()), "by its own word");
    }

    @ParameterizedTest
    @EnumSource(TagCatalog.Cardinality.class)
    @DisplayName("Should find every cardinality by the word a configuration names it by")
    void findsACardinalityByItsWord(TagCatalog.Cardinality cardinality) {
        assertEquals(Optional.of(cardinality), TagCatalog.Cardinality.of(cardinality.key()), "by its own word");
    }

    @Test
    @DisplayName("Should name the carriers persons, documents and entries and the cardinalities one and many")
    void namesTheWordsOfTheConfiguration() {
        assertAll(
                () -> assertEquals("persons", TagCatalog.Carrier.PERSONS.key(), "persons"),
                () -> assertEquals("documents", TagCatalog.Carrier.DOCUMENTS.key(), "documents"),
                () -> assertEquals("entries", TagCatalog.Carrier.ENTRIES.key(), "entries"),
                () -> assertEquals("one", TagCatalog.Cardinality.ONE.key(), "one"),
                () -> assertEquals("many", TagCatalog.Cardinality.MANY.key(), "many"),
                () -> assertEquals(Optional.empty(), TagCatalog.Carrier.of("Persons"), "another word"),
                () -> assertEquals(Optional.empty(), TagCatalog.Cardinality.of("two"), "another word"),
                () -> assertThrows(NullPointerException.class, () -> TagCatalog.Carrier.of(null), "no word"),
                () -> assertThrows(NullPointerException.class, () -> TagCatalog.Cardinality.of(null), "no word"));
    }
}
