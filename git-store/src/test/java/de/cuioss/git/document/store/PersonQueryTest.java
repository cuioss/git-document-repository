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
import java.util.Set;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The query record of the person search (GDR-STORE-24) and the search contract every person directory keeps
 * (GDR-STORE-22): the criteria and the factories that set them, the rendering without the text (GDR-NFR-3), and a
 * provider over another source that answers a criterion it cannot evaluate as {@link StoreOutcome#NOT_SUPPORTED}.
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
        var criteria = TagCriteria.allOf("company:gip");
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
        var criteria = TagCriteria.anyOf("company:gip");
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

    @Test
    @DisplayName("GDR-STORE-24: a provider answers a criterion it cannot evaluate as NOT_SUPPORTED, never as nobody")
    void providerAnswersNotSupported() {
        PersonDirectory directory = new TestPersonDirectory();
        Finder<PersonEntry.Member, PersonQuery> finder = directory;

        var unbound = finder.find(PersonQuery.all().withBinding(PersonQuery.Binding.UNBOUND));
        var all = finder.find(PersonQuery.all());

        assertAll(
                () -> assertEquals(StoreOutcome.NOT_SUPPORTED, unbound.outcome(), "unbound entries are unknown to it"),
                () -> assertEquals(TestPersonDirectory.NO_UNBOUND_ENTRIES, unbound.detail(), "the criterion"),
                () -> assertEquals(List.of(), all.value(), "a search it can evaluate has a result"),
                () -> assertEquals(new StoreResult.PassedOn(GitOutcome.NOT_FOUND),
                        directory.image(word()).outcome(), "a lookup stays a lookup"),
                () -> assertThrows(NullPointerException.class, () -> finder.find(null), "a missing query"));
    }

    @Test
    @DisplayName("GDR-STORE-22: a provider refuses a malformed criterion as MALFORMED naming its position, never as nobody")
    void providerRefusesMalformedCriteria() {
        Finder<PersonEntry.Member, PersonQuery> finder = new TestPersonDirectory();
        var tag = word();

        var blank = finder.find(PersonQuery.text(" "));
        var noReference = finder.find(PersonQuery.tags(TagCriteria.allOf("company:gip").andAnyOf(tag)));
        var wellFormed = finder.find(PersonQuery.text(word()).withTags(TagCriteria.allOf("company:gip")));

        assertAll(
                () -> assertEquals(StoreOutcome.MALFORMED, blank.outcome(), "a blank text"),
                () -> assertEquals("text: blank", blank.detail(), "its position"),
                () -> assertEquals(StoreOutcome.MALFORMED, noReference.outcome(), "a tag that is no reference"),
                () -> assertEquals("tags.anyOf[0]: not of the form <catalog>:<id>", noReference.detail(),
                        "its position, never its value"),
                () -> assertFalse(String.valueOf(noReference).contains(tag), "the value is in no rendering"),
                () -> assertEquals(List.of(), wellFormed.value(), "well-formed criteria have a result"));
    }
}
