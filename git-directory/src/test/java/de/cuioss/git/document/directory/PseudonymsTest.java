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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.security.SecureRandom;
import java.util.HashSet;
import java.util.Random;
import java.util.Set;
import java.util.regex.Pattern;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * GDR-DIR-2: a new pseudonym is {@code p-} followed by 26 characters of Crockford base32 over 128 random bits.
 */
@DisplayName("Pseudonyms: GDR-DIR-2")
class PseudonymsTest {

    /** The form of GDR-DIR-2, written out independently of the class under test. */
    private static final Pattern FORM = Pattern.compile("p-[0-9A-HJKMNP-TV-Z]{26}");

    private static final int COUNT = 1000;

    /** The seed of the fixed-seed source the source check must reject. */
    private static final long FIXED_SEED = 42L;

    @Test
    @DisplayName("GDR-DIR-2: every generated pseudonym matches the form and 1000 of them are distinct")
    void shouldGenerateDistinctPseudonymsOfTheForm() {
        var pseudonyms = new Pseudonyms();
        Set<String> generated = new HashSet<>();

        for (int index = 0; index < COUNT; index++) {
            String pseudonym = pseudonyms.next();
            assertTrue(FORM.matcher(pseudonym).matches(), () -> "the form: " + pseudonym);
            assertTrue(Pseudonyms.isValid(pseudonym), () -> "valid: " + pseudonym);
            generated.add(pseudonym);
        }

        assertEquals(COUNT, generated.size(), "distinct");
    }

    @Test
    @DisplayName("GDR-DIR-2: the production generator draws from a SecureRandom")
    void shouldDrawFromSecureRandom() {
        assertDoesNotThrow(() -> assertDrawsFromSecureRandom(new Pseudonyms()), "the production source");
    }

    @Test
    @DisplayName("GDR-DIR-2: the source check fails for a generator over a fixed-seed Random")
    void shouldDetectFixedSeedRandom() {
        var pseudonyms = new Pseudonyms(new Random(FIXED_SEED));

        assertAll(
                () -> assertThrows(AssertionError.class, () -> assertDrawsFromSecureRandom(pseudonyms),
                        "a fixed-seed Random is no SecureRandom"),
                () -> assertTrue(Pseudonyms.isValid(pseudonyms.next()), "the seam still yields the form"));
    }

    /** Asserts that a generator draws its pseudonyms from a {@link SecureRandom}. */
    private static void assertDrawsFromSecureRandom(Pseudonyms pseudonyms) {
        assertInstanceOf(SecureRandom.class, pseudonyms.source(), "the source of the pseudonyms");
    }

    @Test
    @DisplayName("GDR-DIR-2: the encoder maps known 128-bit values to their Crockford encoding")
    void shouldEncodeKnownValues() {
        assertAll(
                () -> assertEquals("p-00000000000000000000000000", Pseudonyms.encode(0L, 0L), "zero"),
                () -> assertEquals("p-00000000000000000000000001", Pseudonyms.encode(0L, 1L), "one"),
                () -> assertEquals("p-0000000000000000000000000Z", Pseudonyms.encode(0L, 31L), "31"),
                () -> assertEquals("p-00000000000000000000000010", Pseudonyms.encode(0L, 32L), "32"),
                () -> assertEquals("p-7ZZZZZZZZZZZZZZZZZZZZZZZZZ", Pseudonyms.encode(-1L, -1L), "all bits set"),
                () -> assertEquals(reference(0x0123456789ABCDEFL, 0xFEDCBA9876543210L),
                        Pseudonyms.encode(0x0123456789ABCDEFL, 0xFEDCBA9876543210L), "a mixed value"),
                () -> assertEquals(reference(0L, 1L << 60), Pseudonyms.encode(0L, 1L << 60),
                        "a bit at the boundary of the two longs"),
                () -> assertEquals(reference(1L, 0L), Pseudonyms.encode(1L, 0L), "the lowest bit of the high long"));
    }

    /** The Crockford encoding of an unsigned 128-bit value, computed through {@link BigInteger}. */
    private static String reference(long high, long low) {
        BigInteger value = new BigInteger(1, ByteBuffer.allocate(16).putLong(high).putLong(low).array());
        StringBuilder characters = new StringBuilder();
        for (int index = 0; index < Pseudonyms.LENGTH; index++) {
            characters.insert(0, Pseudonyms.ALPHABET.charAt(value.intValue() & 0x1F));
            value = value.shiftRight(5);
        }
        return "p-" + characters;
    }

    @ParameterizedTest
    @ValueSource(strings = {"p-0000000000000000000000000", "p-000000000000000000000000000", "p-0000000000000000000000000I",
            "p-0000000000000000000000000L", "p-0000000000000000000000000O", "p-0000000000000000000000000U",
            "p-0000000000000000000000000a", "q-00000000000000000000000000", "00000000000000000000000000", ""})
    @DisplayName("GDR-DIR-2: a text outside the form is no pseudonym")
    void shouldRejectTextOutsideTheForm(String text) {
        assertFalse(Pseudonyms.isValid(text), "not a pseudonym");
    }
}
