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
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * The text criterion of the searches of this module (GDR-DIR-13, GDR-DIR-14): its bounds and its matching. A text
 * matches a value that contains it, a prefix included, once both are folded: decomposed (NFD) with every combining mark
 * removed, the letters without a decomposition replaced as the initials replace them ({@link Initials#FOLDED}), and
 * lower-cased independent of the default locale. So {@code "muller"} matches {@code "Müller"} and {@code "LOD"}
 * matches {@code "Łódź"}.
 * <p>
 * The text of a query may be a name: no refusal carries it, only the rule it breaks.
 */
final class SearchText {

    /** The greatest length of a text criterion, in characters (UTF-16 code units). */
    static final int MAX_LENGTH = 128;

    /** The rule of a text that is empty, holds white space only or leaves nothing else once folded. */
    static final String BLANK = "blank";

    /** The rule of a text longer than {@link #MAX_LENGTH}. */
    static final String TOO_LONG = "longer than " + MAX_LENGTH + " characters";

    /**
     * The rule of a text that holds an unpaired surrogate: no stored value holds one, UTF-8 being unable to carry it,
     * so the search would answer such a text with an empty result, as if nothing matched.
     */
    static final String NO_TEXT = "no well-formed text";

    private static final Pattern MARKS = Pattern.compile("\\p{M}+");

    private SearchText() {
    }

    /**
     * Checks a text criterion.
     *
     * @param text the text as the query holds it
     * @return the rule the text breaks, or empty for a text a search accepts: {@link #BLANK} for a blank text, then
     *         {@link #TOO_LONG}, then {@link #NO_TEXT}, and last {@link #BLANK} again for a text of which nothing but
     *         white space is left once folded, as of combining marks alone, since every value, or every value with a
     *         space, would contain it
     */
    static Optional<String> refusal(String text) {
        Objects.requireNonNull(text, "text");
        if (text.isBlank()) {
            return Optional.of(BLANK);
        }
        if (text.length() > MAX_LENGTH) {
            return Optional.of(TOO_LONG);
        }
        if (PersonYaml.hasUnpairedSurrogate(text)) {
            return Optional.of(NO_TEXT);
        }
        return fold(text).isBlank() ? Optional.of(BLANK) : Optional.empty();
    }

    /**
     * Folds a text for the comparison, surrounding white space removed: normalised by Unicode NFD with its marks
     * dropped, the letters without a decomposition replaced as {@link Initials#FOLDED} names them, then put in upper
     * case and from there in lower case ({@link Locale#ROOT}), so the sharp s reads as {@code ss} whatever its case,
     * and the final sigma, which lower case writes by the position of the letter, replaced by the sigma.
     *
     * @param text the text
     * @return the folded text
     */
    static String fold(String text) {
        String decomposed = MARKS.matcher(Normalizer.normalize(text.strip(), Normalizer.Form.NFD)).replaceAll("");
        var folded = new StringBuilder(decomposed.length());
        for (int index = 0; index < decomposed.length(); index++) {
            char c = decomposed.charAt(index);
            String ascii = Initials.FOLDED.get(c);
            if (ascii != null) {
                folded.append(ascii);
            } else {
                folded.append(c);
            }
        }
        // upper case first: it writes the small sharp s as SS, which lower case alone would keep
        // lower case writes a sigma at the end of a word as the final sigma: a search compares letters, not positions
        return folded.toString().toUpperCase(Locale.ROOT).toLowerCase(Locale.ROOT).replace('\u03C2', '\u03C3');
    }

    /**
     * Tells whether a value contains a folded text.
     *
     * @param value  the value as it is stored, such as a name
     * @param folded the text of the query, folded by {@link #fold(String)}
     * @return whether the folded value contains it
     */
    static boolean matches(String value, String folded) {
        return fold(value).contains(folded);
    }
}
