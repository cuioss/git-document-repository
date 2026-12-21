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

import java.io.Serial;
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
 * matches the pattern of its type whole, within {@link #MATCH_BUDGET} reads of its characters: a match that needs more
 * is refused as {@value #MATCH_TOO_COSTLY}. A type may hold several contacts, at most one of them preferred.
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

    /**
     * The detail of a value whose match against the pattern of its type reads the characters of the value more often
     * than {@link #MATCH_BUDGET} allows.
     */
    static final String MATCH_TOO_COSTLY = "value: the pattern of its type takes too many steps to match";

    /**
     * The most reads of the characters of a value one match may make: 64 times the square of
     * {@link #MAX_VALUE_LENGTH}, 6,553,600 reads.
     * <p>
     * {@code java.util.regex} has no timeout, and a catalog pattern is only compiled when the catalog is read, so a
     * pattern with nested quantifiers such as {@code (a+)+$} could backtrack for a time exponential in the length of a
     * value that does not match, while the person directory holds its write lock. The match therefore runs on a value
     * that counts its reads and ends the match once the count passes this budget. A match that reads every character
     * once from every position it starts at makes at most the square of the length; the factor of 64 leaves room for a
     * pattern that walks the value several times from each position, so every pattern of a usual communication type
     * matches or misses a value of up to {@link #MAX_VALUE_LENGTH} characters well within it. The budget is a few
     * milliseconds of reading, so the lock is held briefly for a pattern that reads the value. It counts reads only: a
     * pattern that repeats a zero-width assertion or an empty group a very large number of times reads no character
     * and is not bounded, and the catalog, which the operators of the repository write, is trusted not to hold one.
     */
    static final long MATCH_BUDGET = 64L * MAX_VALUE_LENGTH * MAX_VALUE_LENGTH;

    private static final String CONTACTS_FIELD = "contacts";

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
        Objects.requireNonNull(contacts, CONTACTS_FIELD);
        Objects.requireNonNull(kept, "kept");
        Objects.requireNonNull(snapshot, "snapshot");
        if (contacts.isEmpty()) {
            return StoreResult.ok(List.of());
        }
        Map<String, CatalogEntry> types = snapshot.entries(DirectoryConfiguration.COMMUNICATION_TYPE);
        if (types == null) {
            return StoreResult.of(StoreOutcome.MALFORMED, CONTACTS_FIELD + ": " + CatalogSnapshot.UNREADABLE);
        }
        Map<String, Pattern> patterns = new HashMap<>();
        Set<String> preferredTypes = new HashSet<>();
        // each held contact is kept by one contact of the list at most, so a second copy of it counts as new
        List<PersonEntry.Contact> unkept = new ArrayList<>(kept);
        for (int index = 0; index < contacts.size(); index++) {
            PersonEntry.Contact contact = Objects.requireNonNull(contacts.get(index), CONTACTS_FIELD);
            String rule = rule(contact, unkept, types, patterns, preferredTypes);
            if (rule != null) {
                return StoreResult.of(StoreOutcome.MALFORMED, CONTACTS_FIELD + "[" + index + "]." + rule);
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
        String match = match(patterns.computeIfAbsent(type.id(), id -> pattern(type)), value);
        if (match != null) {
            return match;
        }
        if (contact.preferred() && !preferredTypes.add(type.id())) {
            return SECOND_PREFERRED;
        }
        return null;
    }

    /**
     * Matches a value whole against the pattern of its type, within {@link #MATCH_BUDGET} reads of its characters.
     *
     * @return {@code null} when the value matches, {@link #NO_MATCH} when it does not, {@link #MATCH_TOO_COSTLY} when
     *         the match reads its characters more often than the budget allows
     */
    private static @Nullable String match(Pattern pattern, String value) {
        try {
            return pattern.matcher(new BoundedValue(value)).matches() ? null : NO_MATCH;
        } catch (MatchBudgetExceeded exceeded) {
            return MATCH_TOO_COSTLY;
        }
    }

    /**
     * A value that counts the reads of its characters a match makes and ends the match with
     * {@link MatchBudgetExceeded} once their count passes {@link #MATCH_BUDGET}. A part of it a match takes, such as a
     * group, shares the count.
     */
    private static final class BoundedValue implements CharSequence {

        private final String value;
        private final int start;
        private final int end;
        private final long[] reads;

        BoundedValue(String value) {
            this(value, 0, value.length(), new long[1]);
        }

        private BoundedValue(String value, int start, int end, long[] reads) {
            this.value = value;
            this.start = start;
            this.end = end;
            this.reads = reads;
        }

        @Override
        public int length() {
            return end - start;
        }

        @Override
        public char charAt(int index) {
            if (++reads[0] > MATCH_BUDGET) {
                throw new MatchBudgetExceeded();
            }
            Objects.checkIndex(index, length());
            return value.charAt(start + index);
        }

        @Override
        public CharSequence subSequence(int from, int to) {
            Objects.checkFromToIndex(from, to, length());
            return new BoundedValue(value, start + from, start + to, reads);
        }

        @Override
        public String toString() {
            return value.substring(start, end);
        }
    }

    /** Ends a match that read the characters of its value more often than {@link #MATCH_BUDGET} allows. */
    private static final class MatchBudgetExceeded extends RuntimeException {

        @Serial
        private static final long serialVersionUID = 1L;

        MatchBudgetExceeded() {
            // no message: the value is never named, and the position and the rule are the caller's detail
            super(null, null, false, false);
        }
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
