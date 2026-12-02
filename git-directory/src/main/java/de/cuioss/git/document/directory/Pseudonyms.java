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

import java.security.SecureRandom;
import java.util.Objects;
import java.util.Random;
import java.util.regex.Pattern;

/**
 * The pseudonyms of the person directory {@code git} (GDR-DIR-2): {@value #PREFIX} followed by 26 characters of
 * Crockford base32 over 128 random bits from one {@link SecureRandom}, never derived from an authority or a subject.
 * <p>
 * The encoding takes 5 bits per character, most significant first, over 130 bits whose leading 2 are zero, so the first
 * character, which carries the top 3 of the 128 bits, is one of {@code 0} to {@code 7}. The alphabet holds the digits and the letters without {@code I},
 * {@code L}, {@code O} and {@code U} (Douglas Crockford, Base 32, https://www.crockford.com/base32.html). Instances are
 * safe for use by several threads, since {@link SecureRandom} is, and so is {@link Random}, which only a test passes.
 */
final class Pseudonyms {

    /** The prefix of every pseudonym. */
    static final String PREFIX = "p-";

    /** The number of base32 characters after the prefix. */
    static final int LENGTH = 26;

    /** The Crockford base32 alphabet. */
    static final String ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ";

    /** The form of a pseudonym. */
    static final Pattern FORM = Pattern.compile("p-[0-9A-HJKMNP-TV-Z]{26}");

    private static final int BITS_PER_CHARACTER = 5;
    private static final int CHARACTER_MASK = 0x1F;
    private static final int BITS_PER_LONG = 64;

    private final Random random;

    /** Creates the generator over a new {@link SecureRandom}, the source of every pseudonym in production. */
    Pseudonyms() {
        this(new SecureRandom());
    }

    /**
     * Creates the generator over a given source; the seam of a test that draws from a seeded {@link Random}. Production
     * code uses {@link #Pseudonyms()}.
     *
     * @param random the source of the 128 random bits of every pseudonym
     */
    Pseudonyms(Random random) {
        this.random = Objects.requireNonNull(random, "random");
    }

    /**
     * Returns the source the pseudonyms are drawn from; the seam of a test that checks the production source.
     *
     * @return the source
     */
    Random source() {
        return random;
    }

    /**
     * Creates a new pseudonym from 128 random bits.
     *
     * @return the pseudonym, of the form {@link #FORM}
     */
    String next() {
        return encode(random.nextLong(), random.nextLong());
    }

    /**
     * Encodes 128 bits as a pseudonym.
     *
     * @param high the most significant 64 bits
     * @param low  the least significant 64 bits
     * @return {@value #PREFIX} followed by the 26 base32 characters of the 130-bit value whose leading 2 bits are zero
     */
    static String encode(long high, long low) {
        char[] characters = new char[LENGTH];
        for (int index = 0; index < LENGTH; index++) {
            // the character at index covers the bits [125 - 5 * index, 129 - 5 * index] of the 130-bit value
            int shift = (LENGTH - 1 - index) * BITS_PER_CHARACTER;
            characters[index] = ALPHABET.charAt(bits(high, low, shift));
        }
        return PREFIX + new String(characters);
    }

    /** The 5 bits of the 128-bit value {@code high:low} from bit {@code shift} upwards; bits above 127 are zero. */
    private static int bits(long high, long low, int shift) {
        long value;
        if (shift >= BITS_PER_LONG) {
            value = high >>> (shift - BITS_PER_LONG);
        } else if (shift > BITS_PER_LONG - BITS_PER_CHARACTER) {
            value = (low >>> shift) | (high << (BITS_PER_LONG - shift));
        } else {
            value = low >>> shift;
        }
        return (int) (value & CHARACTER_MASK);
    }

    /**
     * Tells whether a text is a pseudonym of the form {@link #FORM}.
     *
     * @param text the text
     * @return whether it is {@value #PREFIX} followed by 26 characters of the Crockford base32 alphabet
     * @throws NullPointerException if {@code text} is {@code null}
     */
    static boolean isValid(String text) {
        return FORM.matcher(Objects.requireNonNull(text, "text")).matches();
    }
}
