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

import java.util.List;
import java.util.Objects;
import java.util.Set;


import org.jspecify.annotations.Nullable;

/**
 * The entry of a pseudonym in the person directory (GDR-STORE-19): a {@link Member} with name, memberships, contacts,
 * initials and an image reference, or a {@link FormerMember} with the memberships the provider still knows.
 * <p>
 * The memberships and the contacts are copied immutably and may be empty. A name and a contact value are personal
 * data: no rendering of an entry carries them (GDR-NFR-3). A provider without contacts, initials or images answers an
 * empty contact list and {@code null} for the initials and the image.
 *
 * @since 0.1
 */
public sealed interface PersonEntry permits PersonEntry.Member, PersonEntry.FormerMember {

    /**
     * Returns the pseudonym of the entry.
     *
     * @return the pseudonym
     */
    String pseudonym();

    /**
     * Returns the memberships of the entry.
     *
     * @return the memberships, immutable and possibly empty
     */
    Set<Membership> memberships();

    /**
     * The entry of a current member: the pseudonym, the name, the memberships, the contacts, the initials and the
     * reference to the profile image.
     *
     * @param pseudonym   the pseudonym
     * @param name        the name of the person
     * @param memberships the memberships, possibly empty
     * @param contacts    the contacts in their given order, possibly empty
     * @param initials    the initials, {@code null} for an entry without them (written by hand, or a provider without
     *                    initials)
     * @param image       the reference to the profile image, {@code null} for an entry without an image
     * @since 0.1
     */
    record Member(String pseudonym, String name, Set<Membership> memberships, List<Contact> contacts,
    @Nullable String initials, @Nullable Image image) implements PersonEntry {

        /**
         * Checks the components and copies the memberships and the contacts immutably.
         *
         * @param pseudonym   the pseudonym
         * @param name        the name
         * @param memberships the memberships
         * @param contacts    the contacts
         * @param initials    the initials, or {@code null}
         * @param image       the image reference, or {@code null}
         * @throws NullPointerException if a required component, a membership or a contact is {@code null}
         */
        public Member {
            Objects.requireNonNull(pseudonym, "pseudonym");
            Objects.requireNonNull(name, "name");
            memberships = Set.copyOf(Objects.requireNonNull(memberships, "memberships"));
            contacts = List.copyOf(Objects.requireNonNull(contacts, "contacts"));
        }

        /**
         * Renders the entry without the name and without any contact value (GDR-NFR-3).
         *
         * @return the rendering
         */
        @Override
        public String toString() {
            return "Member[pseudonym=" + pseudonym + ", memberships=" + memberships + ", contacts=" + contacts
                    + ", initials=" + initials + ", image=" + image + "]";
        }
    }

    /**
     * A contact of a person: a communication type of the catalog {@code communication-type}, its value and whether
     * it is the preferred contact of its type.
     * <p>
     * The value is personal data: the rendering names the type and the preferred flag, never the value (GDR-NFR-3).
     *
     * @param type      the id of the communication type
     * @param value     the value, for instance an address or a number
     * @param preferred whether it is the preferred contact of its type
     * @since 0.1
     */
    record Contact(String type, String value, boolean preferred) {

        /**
         * Checks the components.
         *
         * @param type      the id of the communication type
         * @param value     the value
         * @param preferred whether it is preferred
         * @throws NullPointerException if the type or the value is {@code null}
         */
        public Contact {
            Objects.requireNonNull(type, "type");
            Objects.requireNonNull(value, "value");
        }

        /**
         * Renders the contact with its type and preferred flag, never its value (GDR-NFR-3).
         *
         * @return the rendering
         */
        @Override
        public String toString() {
            return "Contact[type=" + type + ", preferred=" + preferred + "]";
        }
    }

    /**
     * The reference to the profile image of a person: its format and the id of the blob that holds it. The entry
     * holds the reference only, never the bytes.
     *
     * @param format the format, for instance {@code png}, {@code jpeg} or {@code webp}
     * @param id     the id of the blob holding the image, in hexadecimal
     * @since 0.1
     */
    record Image(String format, String id) {

        /**
         * Checks the components.
         *
         * @param format the format
         * @param id     the blob id
         * @throws NullPointerException if a component is {@code null}
         */
        public Image {
            Objects.requireNonNull(format, "format");
            Objects.requireNonNull(id, "id");
        }
    }

    /**
     * The marker of a former member: the pseudonym of an erased or departed person, with the memberships the provider
     * still knows.
     *
     * @param pseudonym   the pseudonym
     * @param memberships the memberships the provider still knows, possibly none
     * @since 0.1
     */
    record FormerMember(String pseudonym, Set<Membership> memberships) implements PersonEntry {

        /**
         * Checks the components and copies the memberships immutably.
         *
         * @param pseudonym   the pseudonym
         * @param memberships the memberships
         * @throws NullPointerException if a component or a membership is {@code null}
         */
        public FormerMember {
            Objects.requireNonNull(pseudonym, "pseudonym");
            memberships = Set.copyOf(Objects.requireNonNull(memberships, "memberships"));
        }
    }
}
