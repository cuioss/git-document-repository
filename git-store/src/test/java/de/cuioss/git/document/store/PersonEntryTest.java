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

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;


import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The entries of the person directory (GDR-STORE-19): memberships of team and role, both not blank; a member and a
 * former member with immutably copied, possibly empty memberships; a member's contacts, initials and image reference;
 * and GDR-NFR-3: the rendering of a member carries no name and no contact value.
 */
@EnableGeneratorController
@DisplayName("PersonEntry and Membership (GDR-STORE-19)")
class PersonEntryTest {

    private static String word() {
        return Generators.letterStrings(8, 20).next();
    }

    private static Membership membership() {
        return new Membership(word(), word());
    }

    private static PersonEntry.Contact contact() {
        return new PersonEntry.Contact(word(), word() + "@" + word(), Generators.booleans().next());
    }

    @Nested
    @DisplayName("Membership")
    class Memberships {

        @Test
        @DisplayName("keeps team and role")
        void keepsTeamAndRole() {
            var team = word();
            var role = word();

            var membership = new Membership(team, role);

            assertAll(
                    () -> assertEquals(team, membership.team(), "team"),
                    () -> assertEquals(role, membership.role(), "role"));
        }

        @ParameterizedTest
        @ValueSource(strings = {"", " ", "\t"})
        @DisplayName("refuses a blank team or role")
        void refusesBlank(String blank) {
            var word = word();

            assertAll(
                    () -> assertThrows(IllegalArgumentException.class, () -> new Membership(blank, word)),
                    () -> assertThrows(IllegalArgumentException.class, () -> new Membership(word, blank)));
        }

        @Test
        @DisplayName("refuses a missing team or role")
        void refusesNull() {
            var word = word();

            assertAll(
                    () -> assertThrows(NullPointerException.class, () -> new Membership(null, word)),
                    () -> assertThrows(NullPointerException.class, () -> new Membership(word, null)));
        }
    }

    @Nested
    @DisplayName("Member")
    class Members {

        @Test
        @DisplayName("copies the memberships immutably")
        void copiesMembershipsImmutably() {
            Set<Membership> memberships = new HashSet<>(Set.of(membership(), membership()));
            var expected = Set.copyOf(memberships);

            var member = new PersonEntry.Member(word(), word(), memberships, List.of(), null, null);
            memberships.add(membership());
            var copied = member.memberships();
            var another = membership();

            assertAll(
                    () -> assertEquals(expected, copied, "later changes of the source do not leak"),
                    () -> assertThrows(UnsupportedOperationException.class, () -> copied.add(another),
                            "the memberships are immutable"));
        }

        @Test
        @DisplayName("accepts no memberships")
        void acceptsNoMemberships() {
            var member = new PersonEntry.Member(word(), word(), Set.of(), List.of(), null, null);

            assertTrue(member.memberships().isEmpty(), "a member may hold no membership");
        }

        @Test
        @DisplayName("copies the contacts immutably in their given order")
        void copiesContactsImmutably() {
            List<PersonEntry.Contact> contacts = new ArrayList<>(List.of(contact(), contact(), contact()));
            var expected = List.copyOf(contacts);

            var member = new PersonEntry.Member(word(), word(), Set.of(), contacts, null, null);
            contacts.add(contact());
            var copied = member.contacts();
            var another = contact();

            assertAll(
                    () -> assertEquals(expected, copied, "the order is kept and later changes do not leak"),
                    () -> assertThrows(UnsupportedOperationException.class, () -> copied.add(another),
                            "the contacts are immutable"));
        }

        @Test
        @DisplayName("holds no contacts, initials or image for an entry without them")
        void holdsNoAttributes() {
            var member = new PersonEntry.Member(word(), word(), Set.of(membership()), List.of(), null, null);

            assertAll(
                    () -> assertTrue(member.contacts().isEmpty(), "no contacts"),
                    () -> assertNull(member.initials(), "no initials"),
                    () -> assertNull(member.image(), "no image"));
        }

        @Test
        @DisplayName("keeps the initials and the image reference")
        void keepsInitialsAndImage() {
            var image = new PersonEntry.Image("png", "0123456789abcdef0123456789abcdef01234567");

            var member = new PersonEntry.Member(word(), word(), Set.of(), List.of(), "AB", image);

            assertAll(
                    () -> assertEquals("AB", member.initials(), "initials"),
                    () -> assertEquals(image, member.image(), "image"));
        }

        @Test
        @DisplayName("GDR-STORE-24: holds the tags in their given order, copied immutably, and none by default")
        void holdsTheTags() {
            List<String> tags = new ArrayList<>(List.of("catalogs/company/gip", "catalogs/site/" + word()));
            var expected = List.copyOf(tags);
            var withoutTags = new PersonEntry.Member(word(), word(), Set.of(), List.of(), null, null);

            var member = new PersonEntry.Member(word(), word(), Set.of(), List.of(), null, null, tags);
            tags.add("catalogs/company/other");
            var copied = member.tags();
            List<String> withNull = new ArrayList<>();
            withNull.add(null);

            assertAll(
                    () -> assertEquals(expected, copied, "the order is kept and later changes do not leak"),
                    () -> assertThrows(UnsupportedOperationException.class, () -> copied.add("catalogs/company/x"),
                            "the tags are immutable"),
                    () -> assertEquals(List.of(), withoutTags.tags(), "a member without tags holds none"),
                    () -> assertEquals(expected, withoutTags.withTags(expected).tags(), "with other tags"),
                    () -> assertEquals(withoutTags.name(), withoutTags.withTags(expected).name(),
                            "everything else is kept"),
                    () -> assertThrows(NullPointerException.class, () -> withoutTags.withTags(null), "no tags"),
                    () -> assertThrows(NullPointerException.class, () -> withoutTags.withTags(withNull), "a tag"));
        }

        @Test
        @DisplayName("renders the number of the tags, never a tag (GDR-NFR-3)")
        void rendersNoTag() {
            var tag = "catalogs/company/" + word();

            var rendering = new PersonEntry.Member(word(), word(), Set.of(), List.of(), null, null, List.of(tag))
                    .toString();

            assertAll(
                    () -> assertFalse(rendering.contains(tag), "a tag of a person is personal data"),
                    () -> assertTrue(rendering.contains("tags=1"), "the rendering names their number"));
        }

        @Test
        @DisplayName("renders the pseudonym and the memberships, never the name (GDR-NFR-3)")
        void rendersNoName() {
            var pseudonym = word();
            var name = word();
            var membership = membership();

            var rendering = new PersonEntry.Member(pseudonym, name, Set.of(membership), List.of(), null, null)
                    .toString();

            assertAll(
                    () -> assertFalse(rendering.contains(name), "the rendering carries no name"),
                    () -> assertTrue(rendering.contains(pseudonym), "the rendering names the pseudonym"),
                    () -> assertTrue(rendering.contains(membership.team()), "the rendering names the team"));
        }

        @Test
        @DisplayName("renders the types of the contacts, never their values (GDR-NFR-3)")
        void rendersNoContactValue() {
            var contact = contact();

            var member = new PersonEntry.Member(word(), word(), Set.of(), List.of(contact), null, null);
            var rendering = member.toString();
            var contactRendering = contact.toString();

            assertAll(
                    () -> assertFalse(rendering.contains(contact.value()), "the member rendering carries no value"),
                    () -> assertFalse(contactRendering.contains(contact.value()),
                            "the contact rendering carries no value"),
                    () -> assertTrue(contactRendering.contains(contact.type()),
                            "the contact rendering names the type"));
        }

        @Test
        @DisplayName("refuses missing components")
        void refusesNull() {
            var word = word();
            Set<Membership> none = Set.of();
            List<PersonEntry.Contact> noContacts = List.of();

            assertAll(
                    () -> assertThrows(NullPointerException.class,
                            () -> new PersonEntry.Member(null, word, none, noContacts, null, null)),
                    () -> assertThrows(NullPointerException.class,
                            () -> new PersonEntry.Member(word, null, none, noContacts, null, null)),
                    () -> assertThrows(NullPointerException.class,
                            () -> new PersonEntry.Member(word, word, null, noContacts, null, null)),
                    () -> assertThrows(NullPointerException.class,
                            () -> new PersonEntry.Member(word, word, none, null, null, null)),
                    () -> assertThrows(NullPointerException.class, () -> new PersonEntry.Contact(null, word, false)),
                    () -> assertThrows(NullPointerException.class, () -> new PersonEntry.Contact(word, null, false)),
                    () -> assertThrows(NullPointerException.class, () -> new PersonEntry.Image(null, word)),
                    () -> assertThrows(NullPointerException.class, () -> new PersonEntry.Image(word, null)));
        }
    }

    @Nested
    @DisplayName("FormerMember")
    class FormerMembers {

        @Test
        @DisplayName("copies the memberships the provider still knows immutably")
        void copiesMembershipsImmutably() {
            Set<Membership> memberships = new HashSet<>(Set.of(membership()));
            var expected = Set.copyOf(memberships);

            var former = new PersonEntry.FormerMember(word(), memberships);
            memberships.add(membership());
            var copied = former.memberships();
            var another = membership();

            assertAll(
                    () -> assertEquals(expected, copied, "later changes of the source do not leak"),
                    () -> assertThrows(UnsupportedOperationException.class, () -> copied.add(another),
                            "the memberships are immutable"));
        }

        @Test
        @DisplayName("accepts no memberships")
        void acceptsNoMemberships() {
            var pseudonym = word();

            PersonEntry entry = new PersonEntry.FormerMember(pseudonym, Set.of());

            assertAll(
                    () -> assertEquals(pseudonym, entry.pseudonym(), "pseudonym"),
                    () -> assertTrue(entry.memberships().isEmpty(), "a former member may keep no membership"));
        }

        @Test
        @DisplayName("refuses missing components")
        void refusesNull() {
            var word = word();
            Set<Membership> none = Set.of();

            assertAll(
                    () -> assertThrows(NullPointerException.class, () -> new PersonEntry.FormerMember(null, none)),
                    () -> assertThrows(NullPointerException.class, () -> new PersonEntry.FormerMember(word, null)));
        }
    }
}
