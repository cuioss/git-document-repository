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

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;


import org.jspecify.annotations.Nullable;

/**
 * The unique initials of a person entry (GDR-DIR-18): a deterministic assignment of 2 to 6 letters A-Z from the name
 * of the person, the first candidate that no current member holds, and the check of a value the user chooses.
 * <p>
 * The name is split into its parts at whitespace. Each part is normalised by Unicode NFD ({@link Normalizer.Form#NFD}),
 * its marks ({@code \p{M}}) are dropped, the few letters without a decomposition the table {@link #FOLDED} names are
 * replaced by their ASCII letters, the capital sharp s {@code ẞ} among them as {@code SS}, the result is put in upper
 * case ({@link Locale#ROOT}, so the small {@code ß} becomes {@code SS} as well) and every character outside A-Z is
 * dropped; a part left without a letter is dropped as well. A name without a letter uses the letters of its pseudonym
 * after the prefix {@code p-}, as one part.
 * <p>
 * The candidates follow the order the owner set on 2026-12-18; the first one not taken wins:
 * <ol>
 * <li>the first letter of the first and of the last part; of a name of one part, its first and its last letter;</li>
 * <li>the first, the middle and the last letter of the name, the letters of all parts in their order, the middle being
 * the letter at index {@code (n - 1) / 2} of {@code n} letters;</li>
 * <li>any 2 letters, those starting with the first letter of the name first, each group in A-Z order;</li>
 * <li>the lengths 3 to 6 in turn by the same rules: the letters of the name at the indices
 * {@code k * (n - 1) / (length - 1)} for {@code k} from 0 to {@code length - 1}, the first, the last and the letters
 * spread evenly between them, which for 3 letters is the candidate of rule 2, then any letters of that length, those
 * starting with the first letter of the name first, each group in A-Z order.</li>
 * </ol>
 * A candidate that needs more letters than the name holds is skipped. The candidates of one length are generated as
 * they are asked for, so a search reads no more than it needs. Since an index holds at most
 * {@value PersonIndex#MAX_ENTRY_FILES} entries, fewer than the 17,576 combinations of 3 letters, an assignment among
 * current members never fails and never needs more than 3 letters; the lengths 4 to 6 are reached only by a set of
 * taken values larger than that, which a test can supply.
 */
final class Initials {

    /** The fewest letters of initials. */
    static final int MIN_LENGTH = 2;

    /** The most letters of initials. */
    static final int MAX_LENGTH = 6;

    /** The form of initials: 2 to 6 letters A to Z. */
    static final Pattern FORM = Pattern.compile("[A-Z]{" + MIN_LENGTH + "," + MAX_LENGTH + "}");

    /** The detail of initials outside the form; it names no value. */
    static final String MALFORMED = "initials: not " + MIN_LENGTH + " to " + MAX_LENGTH + " letters A-Z";

    /** The prefix of a pseudonym, which is no letter of it. */
    private static final String PSEUDONYM_PREFIX = "p-";

    /** The marks a decomposition by NFD leaves after a base letter. */
    private static final Pattern MARKS = Pattern.compile("\\p{M}+");

    /** The separators of the parts of a name. */
    private static final Pattern PARTS = Pattern.compile("[\\s\\p{Z}]+");

    /** Every character that is no letter A to Z. */
    private static final Pattern NOT_A_LETTER = Pattern.compile("[^A-Z]+");

    /**
     * The letters NFD does not decompose, mapped to their ASCII letters, in upper and lower case: Ł, Ø, Đ, Ð and Ħ to
     * one letter, Æ, Œ and Þ to two, the dotless ı to I, and the capital sharp s ẞ (U+1E9E) to SS, which
     * {@link String#toUpperCase(Locale)} leaves as it is, while it turns the small ß into SS.
     */
    static final Map<Character, String> FOLDED = Map.ofEntries(Map.entry('Ł', "L"), Map.entry('ł', "L"),
            Map.entry('Ø', "O"), Map.entry('ø', "O"), Map.entry('Đ', "D"), Map.entry('đ', "D"), Map.entry('Ð', "D"),
            Map.entry('ð', "D"), Map.entry('Ħ', "H"), Map.entry('ħ', "H"), Map.entry('Æ', "AE"), Map.entry('æ', "AE"),
            Map.entry('Œ', "OE"), Map.entry('œ', "OE"), Map.entry('Þ', "TH"), Map.entry('þ', "TH"),
            Map.entry('ı', "I"), Map.entry('ẞ', "SS"));

    /** The letters A to Z, in their order. */
    static final String ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ";

    private Initials() {
    }

    /**
     * Tells whether a value is of the form of initials, 2 to 6 letters A to Z; the check of a value the user chooses.
     *
     * @param value the value
     * @return whether it is of the form
     */
    static boolean isValid(String value) {
        return FORM.matcher(value).matches();
    }

    /**
     * Assigns the initials of a name: the first candidate of the order of the class that the taken values do not hold.
     *
     * @param name      the name of the person, possibly without a letter
     * @param pseudonym the pseudonym of the entry, whose letters stand in for a name without one
     * @param taken     the initials current members hold, the entry's own excluded; asked with
     *                  {@link Set#contains(Object)} only
     * @return the initials, 2 to 6 letters A to Z
     * @throws IllegalStateException when the taken values hold every combination of 2 to 6 letters, which no index of
     *                               at most {@value PersonIndex#MAX_ENTRY_FILES} entries can
     */
    static String assign(String name, String pseudonym, Set<String> taken) {
        return assign(name, pseudonym, taken, ALPHABET, MAX_LENGTH);
    }

    /**
     * Assigns the initials of a name as {@link #assign(String, String, Set)} does, the combinations of rules 3 and 4
     * drawn from the given letters and the lengths ending at the given one. {@link #assign(String, String, Set)} passes
     * {@link #ALPHABET} and {@link #MAX_LENGTH}; a test passes a smaller domain to reach its exhaustion without asking
     * the hundreds of millions of combinations of the production one.
     *
     * @param name      the name of the person, possibly without a letter
     * @param pseudonym the pseudonym of the entry, whose letters stand in for a name without one
     * @param taken     the initials taken, asked with {@link Set#contains(Object)} only
     * @param alphabet  the letters the combinations of rules 3 and 4 are drawn from, in their order
     * @param longest   the most letters of a candidate, at least {@link #MIN_LENGTH}
     * @return the initials, {@link #MIN_LENGTH} to {@code longest} letters
     * @throws IllegalStateException when the taken values hold every candidate of the domain
     */
    static String assign(String name, String pseudonym, Set<String> taken, String alphabet, int longest) {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(pseudonym, PersonIndex.PSEUDONYM);
        Objects.requireNonNull(taken, "taken");
        Objects.requireNonNull(alphabet, "alphabet");
        List<String> parts = namedParts(name, pseudonym);
        String letters = String.join("", parts);
        @Nullable Character first = letters.isEmpty() ? null : letters.charAt(0);
        List<String> named = new ArrayList<>();
        partInitials(parts).ifPresent(named::add);
        spread(letters, 3).ifPresent(named::add);
        for (String candidate : named) {
            if (!taken.contains(candidate)) {
                return candidate;
            }
        }
        Optional<String> free = anyFree(MIN_LENGTH, first, taken, alphabet);
        if (free.isPresent()) {
            return free.get();
        }
        return longer(letters, first, taken, alphabet, longest).orElseThrow(() -> new IllegalStateException(
                "initials: every combination of " + MIN_LENGTH + " to " + longest + " letters is taken"));
    }

    /** The parts of a name, or for a name without a letter the letters of the pseudonym after its prefix as one. */
    private static List<String> namedParts(String name, String pseudonym) {
        List<String> parts = parts(name);
        if (!parts.isEmpty()) {
            return parts;
        }
        String letters = letters(pseudonym.startsWith(PSEUDONYM_PREFIX)
                ? pseudonym.substring(PSEUDONYM_PREFIX.length()) : pseudonym);
        return letters.isEmpty() ? List.of() : List.of(letters);
    }

    /**
     * Rule 4: the lengths after {@link #MIN_LENGTH} up to the longest in turn, the spread over the name first, then any
     * letters of that length.
     *
     * @return the first candidate not taken, or empty when every one is
     */
    private static Optional<String> longer(String letters, @Nullable Character first, Set<String> taken,
            String alphabet, int longest) {
        for (int length = MIN_LENGTH + 1; length <= longest; length++) {
            Optional<String> spread = spread(letters, length);
            if (spread.isPresent() && !taken.contains(spread.get())) {
                return spread;
            }
            Optional<String> free = anyFree(length, first, taken, alphabet);
            if (free.isPresent()) {
                return free;
            }
        }
        return Optional.empty();
    }

    /** The parts of a name, each reduced to its letters A to Z, the parts without one dropped. */
    static List<String> parts(String name) {
        List<String> parts = new ArrayList<>();
        for (String part : PARTS.split(name.strip())) {
            String letters = letters(part);
            if (!letters.isEmpty()) {
                parts.add(letters);
            }
        }
        return parts;
    }

    /** The letters A to Z of a text: NFD, marks dropped, the table folded, upper case, every other character dropped. */
    static String letters(String text) {
        String decomposed = MARKS.matcher(Normalizer.normalize(text, Normalizer.Form.NFD)).replaceAll("");
        var folded = new StringBuilder(decomposed.length());
        for (int index = 0; index < decomposed.length(); index++) {
            char c = decomposed.charAt(index);
            String ascii = FOLDED.get(c);
            if (ascii != null) {
                folded.append(ascii);
            } else {
                folded.append(c);
            }
        }
        return NOT_A_LETTER.matcher(folded.toString().toUpperCase(Locale.ROOT)).replaceAll("");
    }

    /** Rule 1: the first letters of the first and the last part, or the first and last letter of a single part. */
    private static Optional<String> partInitials(List<String> parts) {
        if (parts.size() >= 2) {
            return Optional.of("" + parts.getFirst().charAt(0) + parts.getLast().charAt(0));
        }
        return parts.isEmpty() ? Optional.empty() : spread(parts.getFirst(), MIN_LENGTH);
    }

    /**
     * The letters of a text at the indices {@code k * (n - 1) / (length - 1)}: the first, the last and those spread
     * evenly between them, for 3 letters the middle at {@code (n - 1) / 2}.
     *
     * @return the candidate, or empty when the text holds fewer letters than the length
     */
    private static Optional<String> spread(String letters, int length) {
        int n = letters.length();
        if (n < length) {
            return Optional.empty();
        }
        var candidate = new StringBuilder(length);
        for (int k = 0; k < length; k++) {
            candidate.append(letters.charAt(k * (n - 1) / (length - 1)));
        }
        return Optional.of(candidate.toString());
    }

    /**
     * The first combination of a length not taken: those starting with the first letter first, then every other, each
     * group in A-Z order, generated as they are asked for.
     *
     * @param first    the first letter of the name, or {@code null} for a name and pseudonym without one
     * @param alphabet the letters of the combinations, in their order
     */
    private static Optional<String> anyFree(int length, @Nullable Character first, Set<String> taken,
            String alphabet) {
        if (first != null) {
            Optional<String> free = firstFree(String.valueOf(first), length - 1, taken, alphabet);
            if (free.isPresent()) {
                return free;
            }
        }
        for (int index = 0; index < alphabet.length(); index++) {
            char letter = alphabet.charAt(index);
            if (first == null || letter != first) {
                Optional<String> free = firstFree(String.valueOf(letter), length - 1, taken, alphabet);
                if (free.isPresent()) {
                    return free;
                }
            }
        }
        return Optional.empty();
    }

    /** The first combination in the order of the alphabet of a prefix and a number of further letters not taken. */
    private static Optional<String> firstFree(String prefix, int remaining, Set<String> taken, String alphabet) {
        if (remaining == 0) {
            return taken.contains(prefix) ? Optional.empty() : Optional.of(prefix);
        }
        for (int index = 0; index < alphabet.length(); index++) {
            Optional<String> free = firstFree(prefix + alphabet.charAt(index), remaining - 1, taken, alphabet);
            if (free.isPresent()) {
                return free;
            }
        }
        return Optional.empty();
    }
}
