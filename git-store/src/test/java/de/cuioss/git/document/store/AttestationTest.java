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
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.stream.IntStream;


import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The syntax of an {@link Attestation} (GDR-STORE-13), one test per rule: the key form, the value on one line (also
 * without U+2028 and U+2029), no control character (also none of the bidirectional formatting characters U+202A to
 * U+202E), the count bound, the key and the value size bounds, no repeated key and no reserved key ({@code Actor},
 * {@code Transition}, {@code Stage}, {@code Identity-Verification}, {@code Source-Commit});
 * {@link Attestation#of(Trailer...)} returning {@code MALFORMED}
 * without the key or the value, {@link Attestation#empty()}, {@link Attestation#verified(Attestation)}, and an
 * attestation of the application's own type checked by the same rules when the store reads it.
 * <p>
 * Keys and values are generated where the rule holds for any of them; the bounds, the reserved keys and the details are
 * the specified vocabulary and kept as literals.
 */
@EnableGeneratorController
@DisplayName("Attestation (GDR-STORE-13)")
class AttestationTest {

    private static String key() {
        return Generators.strings("abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789-", 8, 32).next();
    }

    private static String value() {
        return Generators.strings("abcdefghijklmnopqrstuvwxyz", 8, 64).next();
    }

    private static String repeat(char character, int count) {
        return String.valueOf(character).repeat(count);
    }

    private static Trailer valid(int index) {
        return new Trailer("Key-" + index, value());
    }

    private static StoreResult<Attestation> of(Trailer... trailers) {
        return Attestation.of(trailers);
    }

    private static void assertMalformed(String detail, StoreResult<Attestation> result, Trailer... trailers) {
        assertAll(
                () -> assertEquals(StoreOutcome.MALFORMED, result.outcome(), "malformed"),
                () -> assertEquals(detail, result.detail(), "the position and the rule"),
                () -> {
                    String shown = Objects.requireNonNull(result.detail()).substring("attestation: ".length());
                    for (Trailer trailer : trailers) {
                        assertFalse(shown.contains(trailer.value()), "the detail never names a value");
                        assertFalse(!trailer.key().isEmpty() && shown.contains(trailer.key()),
                                "the detail never names a key");
                    }
                });
    }

    @Nested
    @DisplayName("Syntax rules")
    class Rules {

        @ParameterizedTest(name = "key {0}")
        @ValueSource(strings = {"", "with space", "under_score", "co:lon", "dot.ted", "umlautä", "tab\tkey"})
        @DisplayName("GDR-STORE-13: a key outside ASCII letters, digits and - is MALFORMED")
        void keyForm(String key) {
            var trailer = new Trailer(key, value());

            assertMalformed("attestation: trailer 1: key invalid", of(trailer), trailer);
        }

        @ParameterizedTest(name = "value with {0}")
        @ValueSource(strings = {"line\nbreak", "carriage\rreturn", "trailing\n"})
        @DisplayName("GDR-STORE-13: a value with a line break is MALFORMED")
        void valueOnOneLine(String value) {
            var trailer = new Trailer(key(), value);

            assertMalformed("attestation: trailer 1: value not on one line", of(trailer), trailer);
        }

        @ParameterizedTest(name = "value with {0}")
        @ValueSource(strings = {"tab\tchar", "nul\u0000char", "esc\u001Bape", "del\u007Fete", "c1\u0085char"})
        @DisplayName("GDR-STORE-13: a value with a control character is MALFORMED")
        void valueControlCharacter(String value) {
            var trailer = new Trailer(key(), value);

            assertMalformed("attestation: trailer 1: value control character", of(trailer), trailer);
        }

        @Test
        @DisplayName("GDR-STORE-13: 32 trailers are accepted, 33 are MALFORMED")
        void countBound() {
            var allowed = IntStream.rangeClosed(1, 32).mapToObj(AttestationTest::valid).toArray(Trailer[]::new);
            var tooMany = IntStream.rangeClosed(1, 33).mapToObj(AttestationTest::valid).toArray(Trailer[]::new);

            assertAll(
                    () -> assertTrue(of(allowed).isOk(), "32 trailers"),
                    () -> assertMalformed("attestation: more than 32 trailers", of(tooMany), tooMany));
        }

        @Test
        @DisplayName("GDR-STORE-13: a key of 64 characters is accepted, of 65 MALFORMED")
        void keySizeBound() {
            var longest = new Trailer(repeat('k', 64), value());
            var tooLong = new Trailer(repeat('k', 65), value());

            assertAll(
                    () -> assertTrue(of(longest).isOk(), "64 characters"),
                    () -> assertMalformed("attestation: trailer 1: key too long", of(tooLong), tooLong));
        }

        @Test
        @DisplayName("GDR-STORE-13: a value of 1024 characters is accepted, of 1025 MALFORMED")
        void valueSizeBound() {
            var longest = new Trailer(key(), repeat('v', 1024));
            var tooLong = new Trailer(key(), repeat('v', 1025));

            assertAll(
                    () -> assertTrue(of(longest).isOk(), "1024 characters"),
                    () -> assertMalformed("attestation: trailer 1: value too long", of(tooLong), tooLong));
        }

        @Test
        @DisplayName("GDR-STORE-13: a key that occurs twice, in any case, is MALFORMED at its second position")
        void duplicateKey() {
            var first = new Trailer("Example-Key", value());
            var other = new Trailer("Other-Key", value());
            var repeated = new Trailer("EXAMPLE-key", value());

            assertMalformed("attestation: trailer 3: key repeated", of(first, other, repeated), first, other,
                    repeated);
        }

        @ParameterizedTest(name = "key {0}")
        @ValueSource(strings = {"Actor", "actor", "ACTOR"})
        @DisplayName("GDR-STORE-13: the key Actor, in any case, is reserved")
        void reservedActor(String key) {
            var other = valid(1);
            var reserved = new Trailer(key, value());

            assertMalformed("attestation: trailer 2: key reserved", of(other, reserved), other);
        }

        @ParameterizedTest(name = "key {0}")
        @ValueSource(strings = {"Transition", "transition", "TRANSITION"})
        @DisplayName("GDR-STORE-13: the key Transition, in any case, is reserved")
        void reservedTransition(String key) {
            var reserved = new Trailer(key, value());
            var other = valid(2);

            assertMalformed("attestation: trailer 1: key reserved", of(reserved, other), other);
        }

        @ParameterizedTest(name = "key {0}")
        @ValueSource(strings = {"Stage", "stage", "STAGE"})
        @DisplayName("GDR-STORE-13: the key Stage, in any case, is reserved")
        void reservedStage(String key) {
            var reserved = new Trailer(key, value() + " complete");

            assertMalformed("attestation: trailer 1: key reserved", of(reserved));
        }

        @ParameterizedTest(name = "key {0}")
        @ValueSource(strings = {"Identity-Verification", "identity-verification", "IDENTITY-VERIFICATION"})
        @DisplayName("GDR-STORE-13: the key Identity-Verification, in any case, is reserved")
        void reservedIdentityVerification(String key) {
            var reserved = new Trailer(key, "performed");

            assertMalformed("attestation: trailer 1: key reserved", of(reserved));
        }

        @ParameterizedTest(name = "key {0}")
        @ValueSource(strings = {"Source-Commit", "source-commit", "SOURCE-COMMIT"})
        @DisplayName("GDR-STORE-13: the key Source-Commit, in any case, is reserved")
        void reservedSourceCommit(String key) {
            var other = valid(1);
            var reserved = new Trailer(key, repeat('a', 40));

            assertMalformed("attestation: trailer 2: key reserved", of(other, reserved), other);
        }

        @ParameterizedTest(name = "value with U+{0}")
        @ValueSource(strings = {"2028", "2029"})
        @DisplayName("GDR-STORE-13: a value with U+2028 or U+2029, a line end for a Unicode reader, is MALFORMED")
        void valueUnicodeLineSeparator(String codePoint) {
            var trailer = new Trailer(key(), value() + Character.toString(Integer.parseInt(codePoint, 16)) + value());

            assertMalformed("attestation: trailer 1: value not on one line", of(trailer), trailer);
        }

        @ParameterizedTest(name = "value with U+{0}")
        @ValueSource(strings = {"202A", "202B", "202C", "202D", "202E"})
        @DisplayName("GDR-STORE-13: a value with a bidirectional formatting character U+202A to U+202E is MALFORMED")
        void valueBidirectionalFormatting(String codePoint) {
            var trailer = new Trailer(key(), value() + Character.toString(Integer.parseInt(codePoint, 16)) + value());

            assertMalformed("attestation: trailer 1: value control character", of(trailer), trailer);
        }

        @ParameterizedTest(name = "value with U+{0}")
        @ValueSource(strings = {"2027", "202F", "200E"})
        @DisplayName("GDR-STORE-13: a value with a neighbour of the refused code points is accepted")
        void valueNeighbourAccepted(String codePoint) {
            var trailer = new Trailer(key(), value() + Character.toString(Integer.parseInt(codePoint, 16)) + value());

            assertTrue(of(trailer).isOk(), "accepted");
        }
    }

    @Nested
    @DisplayName("Factories")
    class Factories {

        @Test
        @DisplayName("GDR-STORE-13: of returns well-formed trailers as OK, copied and in their order")
        void ofCopiesInOrder() {
            var trailers = new Trailer[]{valid(1), new Trailer("Example-Key", value()), valid(3)};
            var expected = List.of(trailers);

            var attestation = Objects.requireNonNull(of(trailers).value(), "accepted");
            trailers[0] = valid(9);
            List<Trailer> returned = attestation.trailers();
            var extra = valid(4);

            assertAll(
                    () -> assertEquals(expected, returned, "the trailers in their order"),
                    () -> assertThrows(UnsupportedOperationException.class, () -> returned.add(extra),
                            "immutable"));
        }

        @Test
        @DisplayName("GDR-STORE-13: of names the first violation by its position")
        void ofNamesFirstViolation() {
            var first = valid(1);
            var invalid = new Trailer("in valid", value());
            var tooLong = new Trailer(key(), repeat('v', 1025));

            assertMalformed("attestation: trailer 2: key invalid", of(first, invalid, tooLong), first, invalid,
                    tooLong);
        }

        @Test
        @DisplayName("GDR-STORE-13: of without trailers and empty() give no trailers")
        void empty() {
            assertAll(
                    () -> assertEquals(List.of(), Attestation.empty().trailers(), "empty()"),
                    () -> assertEquals(List.of(), Objects.requireNonNull(of().value(), "accepted").trailers(),
                            "of()"));
        }

        @Test
        @DisplayName("GDR-STORE-13: of refuses a null argument or a null trailer")
        void ofRefusesNull() {
            Trailer[] none = null;
            var withNull = new Trailer[]{valid(1), null};

            assertAll(
                    () -> assertThrows(NullPointerException.class, () -> Attestation.of(none), "no array"),
                    () -> assertThrows(NullPointerException.class, () -> Attestation.of(withNull), "a null trailer"));
        }

        @Test
        @DisplayName("GDR-STORE-13: verified keeps the trailers, is idempotent and refuses null")
        void verified() {
            var attestation = Objects.requireNonNull(of(valid(1), valid(2)).value(), "accepted");

            var marked = Attestation.verified(attestation);

            assertAll(
                    () -> assertEquals(attestation.trailers(), marked.trailers(), "the same trailers"),
                    () -> assertSame(marked, Attestation.verified(marked), "marking again returns it"),
                    () -> assertThrows(NullPointerException.class, () -> Attestation.verified(null), "no null"));
        }
    }

    @Nested
    @DisplayName("An attestation of the application")
    class ApplicationType {

        /** An application's own attestation that carries a typed value and renders it as a trailer. */
        private record Typed(int level, List<Trailer> extra) implements Attestation {

            @Override
            public List<Trailer> trailers() {
                var trailers = new ArrayList<Trailer>();
                trailers.add(new Trailer("Example-Level", Integer.toString(level)));
                trailers.addAll(extra);
                return trailers;
            }
        }

        @Test
        @DisplayName("GDR-STORE-13: a well-formed attestation of the application is read as it returns its trailers")
        void wellFormed() {
            var typed = new Typed(Generators.integers(0, 9).next(), List.of(valid(1)));

            var checked = IdentityTrailers.read(typed, List.of("Example-Level"));

            assertEquals(typed.trailers(), Objects.requireNonNull(checked.value(), "accepted").trailers(),
                    "the trailers of the application");
        }

        @Test
        @DisplayName("GDR-STORE-13: an attestation of the application is checked by the same rules as of")
        void sameRules() {
            var reserved = new Trailer("Actor", value());
            var controlled = new Trailer(key(), "tab\tchar");
            var repeated = new Trailer("example-level", value());

            assertAll(
                    () -> assertEquals(StoreResult.of(StoreOutcome.MALFORMED, "attestation: trailer 2: key reserved"),
                            IdentityTrailers.read(new Typed(1, List.of(reserved)), List.of()), "reserved"),
                    () -> assertEquals(
                            StoreResult.of(StoreOutcome.MALFORMED, "attestation: trailer 2: value control character"),
                            IdentityTrailers.read(new Typed(1, List.of(controlled)), List.of()), "control character"),
                    () -> assertEquals(StoreResult.of(StoreOutcome.MALFORMED, "attestation: trailer 2: key repeated"),
                            IdentityTrailers.read(new Typed(1, List.of(repeated)), List.of()), "repeated"),
                    () -> assertEquals(StoreResult.of(StoreOutcome.MALFORMED, "attestation: trailer 2: missing"),
                            IdentityTrailers.read(new Typed(1, nullElement()), List.of()), "a null trailer"));
        }

        private static List<Trailer> nullElement() {
            var list = new ArrayList<Trailer>();
            list.add(null);
            return list;
        }
    }

    @Nested
    @DisplayName("Trailer")
    class TrailerRecord {

        @Test
        @DisplayName("GDR-NFR-3: a trailer renders its key, never its value; key and value are required")
        void trailer() {
            var key = key();
            var value = Generators.strings("abcdefghijklmnopqrstuvwxyz", 8, 16).next();
            var trailer = new Trailer(key, value);

            assertAll(
                    () -> assertFalse(trailer.toString().contains(value), "no value"),
                    () -> assertTrue(trailer.toString().contains(key), "the key"),
                    () -> assertThrows(NullPointerException.class, () -> new Trailer(null, value), "a key"),
                    () -> assertThrows(NullPointerException.class, () -> new Trailer(key, null), "a value"));
        }
    }
}
