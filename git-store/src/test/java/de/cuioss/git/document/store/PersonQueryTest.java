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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;


import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The query record of the person search (GDR-STORE-24): the criteria and the factories that set them, the rendering
 * without the text (GDR-NFR-3), and what the record gives a finder to refuse a malformed criterion with
 * (GDR-STORE-22). The refusals themselves are a finder's: those of the provider {@code git} are tested in
 * {@code git-directory}.
 */
@EnableGeneratorController
@DisplayName("PersonQuery (GDR-STORE-24)")
class PersonQueryTest {

    private static String word() {
        return Generators.letterStrings(8, 20).next();
    }

    private static Membership membership() {
        return new Membership(word(), word());
    }

    @Test
    @DisplayName("GDR-STORE-24: the query without a criterion restricts nothing")
    void allSetsNoCriterion() {
        var all = PersonQuery.all();

        assertAll(
                () -> assertTrue(all.anyMembership().isEmpty(), "no membership"),
                () -> assertFalse(all.includeSubTeams(), "no sub-teams"),
                () -> assertTrue(all.tags().isEmpty(), "no tag"),
                () -> assertNull(all.text(), "no text"),
                () -> assertEquals(PersonQuery.Binding.ANY, all.binding(), "bound or not"),
                () -> assertNull(all.confirmedBefore(), "no confirmation date"));
    }

    @Test
    @DisplayName("GDR-STORE-24: each factory sets its criterion and no other")
    void factoriesSetOneCriterion() {
        var criteria = TagCriteria.allOf("catalogs/company/gip");
        var memberships = Set.of(membership());
        var text = word();
        var date = LocalDate.of(2026, 1, 31);

        assertAll(
                () -> assertEquals(PersonQuery.all().withTags(criteria), PersonQuery.tags(criteria), "tags"),
                () -> assertEquals(criteria, PersonQuery.tags(criteria).tags(), "the criteria given"),
                () -> assertEquals(memberships, PersonQuery.anyMembership(memberships).anyMembership(),
                        "memberships"),
                () -> assertEquals(text, PersonQuery.text(text).text(), "text"),
                () -> assertEquals(date, PersonQuery.confirmedBefore(date).confirmedBefore(), "date"),
                () -> assertTrue(PersonQuery.text(text).tags().isEmpty(), "a text sets no tag"));
    }

    @Test
    @DisplayName("GDR-STORE-24: the criteria combine in one record")
    void combinesTheCriteria() {
        var criteria = TagCriteria.anyOf("catalogs/company/gip");
        var memberships = Set.of(membership(), membership());
        var text = word();
        var date = LocalDate.of(2026, 12, 1);

        var query = PersonQuery.tags(criteria).withAnyMembership(memberships).withSubTeams().withText(text)
                .withBinding(PersonQuery.Binding.BOUND).withConfirmedBefore(date);

        assertEquals(new PersonQuery(memberships, true, criteria, text, PersonQuery.Binding.BOUND, date), query,
                "every criterion is a component");
    }

    @Test
    @DisplayName("Should copy the memberships immutably and refuse a missing criterion")
    void copiesImmutablyAndRefusesNull() {
        Set<Membership> memberships = new HashSet<>(Set.of(membership()));
        var expected = Set.copyOf(memberships);
        var none = TagCriteria.none();
        var another = membership();

        var query = PersonQuery.anyMembership(memberships);
        memberships.add(another);
        var copied = query.anyMembership();

        assertAll(
                () -> assertEquals(expected, copied, "later changes of the source do not leak"),
                () -> assertThrows(UnsupportedOperationException.class, () -> copied.add(another), "immutable"),
                () -> assertThrows(NullPointerException.class,
                        () -> new PersonQuery(null, false, none, null, PersonQuery.Binding.ANY, null),
                        "memberships"),
                () -> assertThrows(NullPointerException.class,
                        () -> new PersonQuery(expected, false, null, null, PersonQuery.Binding.ANY, null), "tags"),
                () -> assertThrows(NullPointerException.class,
                        () -> new PersonQuery(expected, false, none, null, null, null), "binding"),
                () -> assertThrows(NullPointerException.class, () -> query.withText(null), "text"),
                () -> assertThrows(NullPointerException.class, () -> query.withConfirmedBefore(null), "date"));
    }

    @Test
    @DisplayName("GDR-NFR-3: the rendering of a query never carries its text")
    void rendersWithoutTheText() {
        var text = word();

        var rendered = PersonQuery.text(text).toString();

        assertAll(
                () -> assertFalse(rendered.contains(text), "the text may be a name"),
                () -> assertTrue(rendered.contains("text=set"), "only that a text is set"),
                () -> assertTrue(PersonQuery.all().toString().contains("text=none"), "or that none is"));
    }

    /**
     * The record checks no text and no reference, so a finder refuses a malformed one as a result with its position
     * (GDR-STORE-22): the query holds a blank text and a tag that is no reference as given, and its tag criteria give
     * the position a finder names in the detail of its refusal.
     */
    @Test
    @DisplayName("GDR-STORE-22: the query holds a malformed criterion as given and gives the position a finder refuses it at")
    void holdsAMalformedCriterionAsGiven() {
        var blank = " ";
        var noReference = word();

        var query = PersonQuery.text(blank).withTags(TagCriteria.allOf("catalogs/company/gip").andAnyOf(noReference));

        assertAll(
                () -> assertEquals(blank, query.text(), "a blank text is held, for the finder to refuse"),
                () -> assertEquals(List.of(noReference), query.tags().anyOf(),
                        "a tag that is no reference is held as given"),
                () -> assertEquals(Optional.of("anyOf[0]"),
                        query.tags().firstPosition(reference -> !TagCriteria.isReference(reference)),
                        "its position, which the detail of the refusal names, never its value"));
    }
}
