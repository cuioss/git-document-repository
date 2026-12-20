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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;


import de.cuioss.git.document.store.PersonEntry;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import org.jspecify.annotations.Nullable;

/**
 * The check of the contacts of a person entry against the catalog {@code communication-type} of a catalog snapshot
 * (GDR-DIR-16).
 * <p>
 * Every contact names a communication type of the catalog. A type that is retired may not be newly set; a contact kept
 * unchanged, the same type and value as one the entry held before, stays allowed on a type retired since, once per
 * contact held: a second copy of a held contact is a new contact and refused on a retired type. The value is
 * non-blank, holds no line break, any Unicode linebreak sequence {@code \R} of {@link Pattern} defines, and no unpaired
 * surrogate, is at most {@value #MAX_VALUE_LENGTH} characters long and
 * matches the pattern of its type whole. A type may hold several contacts, at most one of them preferred.
 * <p>
 * A refusal is {@link StoreOutcome#MALFORMED} with a detail naming the position and the rule, never a value or a type
 * (GDR-NFR-3). A catalog of communication types that cannot be read refuses all contacts, without a position.
 */
final class Contacts {

    /**
     * The most characters a contact value may hold: the total length of an e-mail address RFC 3696 gives in section 3,
     * 64 characters of local part, the {@code @} and 255 of domain. Its verified erratum 1690 keeps that total and names
     * 254 as the upper limit of an address usable in SMTP, so every usable address fits.
     */
    static final int MAX_VALUE_LENGTH = 320;

    /** The detail of a contact whose type is no entry of the catalog. */
    static final String UNKNOWN_TYPE = "type: no communication type of the catalog";

    /** The detail of a contact newly set on a retired type. */
    static final String RETIRED_TYPE = "type: a retired communication type";

    /** The detail of a blank value. */
    static final String BLANK_VALUE = "value: blank";

    /** The detail of a value holding a line break. */
    static final String LINE_BREAK = "value: holds a line break";

    /** The detail of a value holding an unpaired surrogate. */
    static final String UNPAIRED_SURROGATE = "value: holds an unpaired surrogate";

    /** The detail of a value above {@link #MAX_VALUE_LENGTH}. */
    static final String TOO_LONG = "value: longer than " + MAX_VALUE_LENGTH + " characters";

    /** The detail of a value that does not match the pattern of its type whole. */
    static final String NO_MATCH = "value: does not match the pattern of its type";

    /** The detail of a second preferred contact of one type. */
    static final String SECOND_PREFERRED = "preferred: a second preferred contact of its type";

    private static final String CONTACTS = "contacts";

    /**
     * Any Unicode linebreak sequence, {@code \R} of {@link Pattern}: a line feed, a line tabulation, a form feed, a
     * carriage return, a next line (U+0085), a line separator (U+2028) or a paragraph separator (U+2029).
     */
    private static final Pattern LINE_BREAKS = Pattern.compile("\\R");

    private Contacts() {
    }

    /**
     * Checks a contact list against the catalog {@code communication-type} of a snapshot.
     *
     * @param contacts the contacts to check
     * @param kept     the contacts the entry held before, whose types may be retired since
     * @param snapshot the snapshot of the catalogs
     * @return {@link StoreOutcome#OK} with the contacts, or {@link StoreOutcome#MALFORMED} naming the position and the
     *         rule, {@value CatalogSnapshot#UNREADABLE} for an unreadable catalog of contacts; no detail names a value
     * @throws NullPointerException if an argument is {@code null}
     */
    static StoreResult<List<PersonEntry.Contact>> check(List<PersonEntry.Contact> contacts,
            List<PersonEntry.Contact> kept, CatalogSnapshot snapshot) {
        Objects.requireNonNull(contacts, CONTACTS);
        Objects.requireNonNull(kept, "kept");
        Objects.requireNonNull(snapshot, "snapshot");
        if (contacts.isEmpty()) {
            return StoreResult.ok(List.of());
        }
        Map<String, CatalogEntry> types = snapshot.entries(DirectoryConfiguration.COMMUNICATION_TYPE);
        if (types == null) {
            return StoreResult.of(StoreOutcome.MALFORMED, CONTACTS + ": " + CatalogSnapshot.UNREADABLE);
        }
        Map<String, Pattern> patterns = new HashMap<>();
        Set<String> preferredTypes = new HashSet<>();
        // each held contact is kept by one contact of the list at most, so a second copy of it counts as new
        List<PersonEntry.Contact> unkept = new ArrayList<>(kept);
        for (int index = 0; index < contacts.size(); index++) {
            PersonEntry.Contact contact = Objects.requireNonNull(contacts.get(index), CONTACTS);
            String rule = rule(contact, unkept, types, patterns, preferredTypes);
            if (rule != null) {
                return StoreResult.of(StoreOutcome.MALFORMED, CONTACTS + "[" + index + "]." + rule);
            }
        }
        return StoreResult.ok(List.copyOf(contacts));
    }

    /** Returns the rule one contact breaks, or {@code null} when it is allowed; records a preferred type. */
    private static @Nullable String rule(PersonEntry.Contact contact,
            List<PersonEntry.Contact> kept, Map<String, CatalogEntry> types, Map<String, Pattern> patterns,
            Set<String> preferredTypes) {
        CatalogEntry type = types.get(contact.type());
        if (type == null) {
            return UNKNOWN_TYPE;
        }
        if (type.retired() && !keptUnchanged(contact, kept)) {
            return RETIRED_TYPE;
        }
        String value = contact.value();
        if (value.isBlank()) {
            return BLANK_VALUE;
        }
        if (LINE_BREAKS.matcher(value).find()) {
            return LINE_BREAK;
        }
        if (PersonYaml.hasUnpairedSurrogate(value)) {
            return UNPAIRED_SURROGATE;
        }
        if (value.length() > MAX_VALUE_LENGTH) {
            return TOO_LONG;
        }
        if (!patterns.computeIfAbsent(type.id(), id -> pattern(type)).matcher(value).matches()) {
            return NO_MATCH;
        }
        if (contact.preferred() && !preferredTypes.add(type.id())) {
            return SECOND_PREFERRED;
        }
        return null;
    }

    /** Compiles the pattern of a communication type, which the snapshot holds only when it compiles. */
    private static Pattern pattern(CatalogEntry type) {
        return Pattern.compile((String) Objects.requireNonNull(type.fields().get(CatalogSnapshot.PATTERN_KEY)));
    }

    /**
     * Tells whether the entry held a contact of the same type and value before that no earlier contact of the list
     * kept already, and takes it: each held contact is kept once, so a second copy of it is a new contact.
     */
    private static boolean keptUnchanged(PersonEntry.Contact contact, List<PersonEntry.Contact> kept) {
        for (Iterator<PersonEntry.Contact> held = kept.iterator(); held.hasNext(); ) {
            PersonEntry.Contact before = held.next();
            if (before.type().equals(contact.type()) && before.value().equals(contact.value())) {
                held.remove();
                return true;
            }
        }
        return false;
    }
}
