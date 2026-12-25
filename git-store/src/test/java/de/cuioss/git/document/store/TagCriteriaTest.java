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
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;


import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The tag criteria of a query record (GDR-STORE-23): three lists combined with "and", an empty list restricting
 * nothing, the position of a refused reference, and the form of a tag reference.
 * <p>
 * The tags are generated references; the forms {@link TagCriteria#isReference(String)} accepts and refuses are the
 * contract and therefore literals.
 */
@EnableGeneratorController
@DisplayName("TagCriteria (GDR-STORE-23)")
class TagCriteriaTest {

    private static String tag() {
        return "catalogs/" + Generators.letterStrings(3, 8).next().toLowerCase() + "/" + Generators.letterStrings(3, 8).next();
    }

    @Test
    @DisplayName("GDR-STORE-23: allOf matches a subject that holds every tag listed")
    void allOfNeedsEveryTag() {
        var first = tag();
        var second = tag();
        var criteria = TagCriteria.allOf(first, second);

        assertAll(
                () -> assertTrue(criteria.matches(Set.of(first, second, tag())), "holds both"),
                () -> assertFalse(criteria.matches(Set.of(first)), "lacks one"),
                () -> assertFalse(criteria.matches(Set.of()), "holds none"));
    }

    @Test
    @DisplayName("GDR-STORE-23: anyOf matches a subject that holds at least one tag listed")
    void anyOfNeedsOneTag() {
        var first = tag();
        var second = tag();
        var criteria = TagCriteria.anyOf(first, second);

        assertAll(
                () -> assertTrue(criteria.matches(List.of(second)), "holds one"),
                () -> assertFalse(criteria.matches(List.of(tag())), "holds another tag only"),
                () -> assertFalse(criteria.matches(List.of()), "holds none"));
    }

    @Test
    @DisplayName("GDR-STORE-23: noneOf matches a subject that holds none of the tags listed")
    void noneOfExcludesEveryTag() {
        var first = tag();
        var second = tag();
        var criteria = TagCriteria.noneOf(first, second);

        assertAll(
                () -> assertTrue(criteria.matches(List.of(tag())), "holds another tag only"),
                () -> assertTrue(criteria.matches(List.of()), "holds none"),
                () -> assertFalse(criteria.matches(List.of(second)), "holds one of them"));
    }

    @Test
    @DisplayName("GDR-STORE-23: a subject must match every non-empty list, and an empty list restricts nothing")
    void combinesTheListsWithAnd() {
        var required = tag();
        var either = tag();
        var excluded = tag();
        var criteria = TagCriteria.allOf(required).andAnyOf(either, tag()).andNoneOf(excluded);

        assertAll(
                () -> assertTrue(criteria.matches(Set.of(required, either)), "satisfies the three lists"),
                () -> assertFalse(criteria.matches(Set.of(either)), "lacks the required tag"),
                () -> assertFalse(criteria.matches(Set.of(required)), "holds none of anyOf"),
                () -> assertFalse(criteria.matches(Set.of(required, either, excluded)), "holds the excluded tag"),
                () -> assertTrue(TagCriteria.none().matches(Set.of(tag())), "no list restricts"),
                () -> assertTrue(TagCriteria.none().isEmpty(), "no criterion is set"),
                () -> assertFalse(criteria.isEmpty(), "criteria are set"),
                () -> assertFalse(TagCriteria.anyOf(either).isEmpty(), "anyOf alone is a criterion"),
                () -> assertFalse(TagCriteria.noneOf(either).isEmpty(), "noneOf alone is a criterion"));
    }

    @Test
    @DisplayName("Should add to each list without changing the criteria it starts from")
    void addsToEachList() {
        var first = tag();
        var second = tag();
        var start = TagCriteria.allOf(first);

        var extended = start.andAllOf(second);

        assertAll(
                () -> assertEquals(List.of(first, second), extended.allOf(), "both in the order given"),
                () -> assertEquals(List.of(first), start.allOf(), "the start is unchanged"),
                () -> assertEquals(List.of(first), TagCriteria.none().andAnyOf(first).anyOf(), "anyOf"),
                () -> assertEquals(List.of(first), TagCriteria.none().andNoneOf(first).noneOf(), "noneOf"),
                () -> assertSame(TagCriteria.none(), TagCriteria.none(), "one value for no criteria"));
    }

    @Test
    @DisplayName("Should copy the lists immutably and refuse a missing list or reference")
    void copiesImmutably() {
        List<String> all = new ArrayList<>(List.of(tag()));
        var expected = List.copyOf(all);
        List<String> none = List.of();
        var another = tag();

        var criteria = new TagCriteria(all, none, none);
        all.add(another);
        var copied = criteria.allOf();
        List<String> withNull = new ArrayList<>();
        withNull.add(null);

        assertAll(
                () -> assertEquals(expected, copied, "later changes of the source do not leak"),
                () -> assertThrows(UnsupportedOperationException.class, () -> copied.add(another), "immutable"),
                () -> assertThrows(NullPointerException.class, () -> new TagCriteria(null, none, none), "allOf"),
                () -> assertThrows(NullPointerException.class, () -> new TagCriteria(none, null, none), "anyOf"),
                () -> assertThrows(NullPointerException.class, () -> new TagCriteria(none, none, null), "noneOf"),
                () -> assertThrows(NullPointerException.class, () -> new TagCriteria(withNull, none, none),
                        "a reference"),
                () -> assertThrows(NullPointerException.class, () -> criteria.matches(null), "the held tags"));
    }

    @Test
    @DisplayName("GDR-STORE-22: the position of a refused reference names its list and index, never the reference")
    void namesThePositionOfARefusedReference() {
        var accepted = tag();
        var refused = "not a reference";
        var inAllOf = TagCriteria.allOf(accepted, refused);
        var inAnyOf = TagCriteria.allOf(accepted).andAnyOf(refused);
        var inNoneOf = TagCriteria.anyOf(accepted).andNoneOf(accepted, accepted, refused);
        var inTwoLists = TagCriteria.noneOf(refused).andAnyOf(accepted, refused);

        assertAll(
                () -> assertEquals(Optional.of("allOf[1]"), inAllOf.firstPosition(refused::equals), "in allOf"),
                () -> assertEquals(Optional.of("anyOf[0]"), inAnyOf.firstPosition(refused::equals), "in anyOf"),
                () -> assertEquals(Optional.of("noneOf[2]"), inNoneOf.firstPosition(refused::equals), "in noneOf"),
                () -> assertEquals(Optional.of("anyOf[1]"), inTwoLists.firstPosition(refused::equals),
                        "anyOf comes before noneOf"),
                () -> assertEquals(Optional.empty(), inAllOf.firstPosition(reference -> false), "none refused"),
                () -> assertThrows(NullPointerException.class, () -> inAllOf.firstPosition(null), "the test"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"catalogs/company/gip", "catalogs/tag-1/A_b-9", "catalogs/c/1"})
    @DisplayName("GDR-STORE-23: a reference is catalogs/<catalog>/<id>")
    void acceptsAReference(String reference) {
        assertTrue(TagCriteria.isReference(reference), "the form catalogs/<catalog>/<id>");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "company", "company:gip", "catalogs/company/", "catalogs/Company/gip",
            "catalogs/company/g ip", "catalogs/company/gip:x", "company/gip", "catalogs/company/gip/x",
            "register/company/gip", "catalogs/company/gip#x"})
    @DisplayName("GDR-STORE-23: a text outside catalogs/<catalog>/<id> is no reference")
    void refusesAnotherForm(String text) {
        assertFalse(TagCriteria.isReference(text), "outside the form");
    }

    @Test
    @DisplayName("Should refuse a missing text as a reference")
    void refusesANullReference() {
        assertThrows(NullPointerException.class, () -> TagCriteria.isReference(null));
    }
}
