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
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.AbstractSet;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * GDR-DIR-18: the deterministic assignment of {@link Initials} as a unit: the candidate order the owner set on
 * 2026-12-18 (the first letters of the first and the last part, then the first, middle and last letter, then any free 2
 * letters starting with the first letter of the name, then the lengths 3 to 6 by the same rules), the reduction of a
 * name by NFD to the letters A-Z, the pseudonym fallback of a name without letters, single-part names, and the form of a
 * chosen value. The taken values are literals or a set that answers {@link Set#contains(Object)} by a rule, since the
 * assignment asks nothing else of it.
 */
@DisplayName("Initials: GDR-DIR-18")
class InitialsTest {

    /** A pseudonym whose letters after {@code p-} are N, V, Z, Y, R, B, M, G, R, C, B, Q, J, E, B, in this order. */
    private static final String PSEUDONYM = "p-7NV1Z1093YRB9MGR1C8BQJEB25";

    /** A pseudonym of the valid form without a letter after its prefix. */
    private static final String PSEUDONYM_WITHOUT_LETTERS = "p-01234567890123456789012345";

    /** The letters of "Ada Lovelace": A D A L O V E L A C E, 11 letters, the middle at index 5. */
    private static final String ADA = "Ada Lovelace";

    /**
     * A set of taken initials that holds every value a rule accepts, also a value of A-Z of any length; it answers
     * {@link Set#contains(Object)} only, which is all the assignment asks.
     */
    private static Set<String> takenWhere(Predicate<String> rule) {
        return new AbstractSet<>() {
            @Override
            public boolean contains(Object value) {
                return value instanceof String text && rule.test(text);
            }

            @Override
            public Iterator<String> iterator() {
                throw new UnsupportedOperationException("the assignment only asks contains");
            }

            @Override
            public int size() {
                throw new UnsupportedOperationException("the assignment only asks contains");
            }
        };
    }

    /** Every value of A-Z shorter than the length is taken, and every listed one. */
    private static Set<String> everyShorterThan(int length, String... alsoTaken) {
        Set<String> listed = Set.of(alsoTaken);
        return takenWhere(value -> value.length() < length || listed.contains(value));
    }

    /**
     * The letters of the reduced domain: the combinations of rules 3 and 4 that start with A come first in either
     * domain, so a candidate of A's found in the reduced domain is the one the production domain gives.
     */
    private static final String REDUCED_ALPHABET = "AB";

    /**
     * Assigns on the reduced domain, the letters {@value #REDUCED_ALPHABET} up to {@link Initials#MAX_LENGTH}: the
     * spread over the name is the same as in the production domain, and every combination of a length is asked
     * among 2 letters instead of 26, so a set of taken values of every shorter length is used up in a few steps.
     */
    private static String reduced(String name, Set<String> taken) {
        return Initials.assign(name, PSEUDONYM, taken, REDUCED_ALPHABET, Initials.MAX_LENGTH);
    }

    @Nested
    @DisplayName("the candidate order")
    class CandidateOrder {

        @Test
        @DisplayName("rule 1: the first letters of the first and of the last part, the parts in between ignored")
        void shouldTakeFirstLettersOfFirstAndLastPart() {
            assertAll(
                    () -> assertEquals("AL", Initials.assign(ADA, PSEUDONYM, Set.of()), "two parts"),
                    () -> assertEquals("JB", Initials.assign("Johann Sebastian Bach", PSEUDONYM, Set.of()),
                            "three parts"),
                    () -> assertEquals("AL", Initials.assign("  ada \t lovelace  ", PSEUDONYM, Set.of()),
                            "lower case and surrounding whitespace"));
        }

        @Test
        @DisplayName("rule 2: when rule 1 is taken, the first, the middle and the last letter of all parts together")
        void shouldTakeFirstMiddleAndLastLetterNext() {
            assertAll(
                    () -> assertEquals("AVE", Initials.assign(ADA, PSEUDONYM, Set.of("AL")),
                            "index (11 - 1) / 2 = 5 of ADALOVELACE"),
                    () -> assertEquals("ZYG", Initials.assign("Zoe Young", PSEUDONYM, Set.of("ZY")),
                            "index (8 - 1) / 2 = 3 of ZOEYOUNG"));
        }

        @Test
        @DisplayName("rule 3: when rules 1 and 2 are taken, any free 2 letters, those starting with the first letter first, in A-Z order")
        void shouldTakeAnyTwoLettersStartingWithFirstLetterFirst() {
            Set<String> firstLetterRow = new HashSet<>(Set.of("ZY", "ZYG"));
            for (char second = 'A'; second <= 'Z'; second++) {
                firstLetterRow.add("Z" + second);
            }

            assertAll(
                    () -> assertEquals("ZA", Initials.assign("Zoe Young", PSEUDONYM, Set.of("ZY", "ZYG")),
                            "the first letter of the name first, not A"),
                    () -> assertEquals("ZC", Initials.assign("Zoe Young", PSEUDONYM, Set.of("ZY", "ZYG", "ZA", "ZB")),
                            "in A-Z order"),
                    () -> assertEquals("AA", Initials.assign("Zoe Young", PSEUDONYM, firstLetterRow),
                            "then every other first letter in A-Z order"),
                    () -> assertEquals("AB", Initials.assign(ADA, PSEUDONYM, Set.of("AL", "AVE", "AA")),
                            "a name starting with A takes its own row first"));
        }

        @Test
        @DisplayName("rule 4: when every 2 letters are taken, the lengths 3 to 6 in turn, each spread over the name first, then any letters of that length")
        void shouldGrowTheLengthWhenALengthIsUsedUp() {
            assertAll(
                    () -> assertEquals("AVE", Initials.assign(ADA, PSEUDONYM, everyShorterThan(3)),
                            "the 3 letters of rule 2 come before any 3 letters"),
                    () -> assertEquals("AAA", Initials.assign(ADA, PSEUDONYM, everyShorterThan(3, "AVE")),
                            "then any 3 letters, starting with the first letter"),
                    () -> assertEquals("ALEE", reduced(ADA, everyShorterThan(4)),
                            "4 letters at the indices 0, 3, 6, 10"),
                    () -> assertEquals("AAAA", reduced(ADA, everyShorterThan(4, "ALEE")),
                            "then any 4 letters"),
                    () -> assertEquals("AAVLE", reduced(ADA, everyShorterThan(5)),
                            "5 letters at the indices 0, 2, 5, 7, 10"),
                    () -> assertEquals("AAOEAE", reduced(ADA, everyShorterThan(6)),
                            "6 letters at the indices 0, 2, 4, 6, 8, 10"),
                    () -> assertEquals("AAAAAA", reduced(ADA, everyShorterThan(6, "AAOEAE")),
                            "then any 6 letters"));
        }

        @Test
        @DisplayName("rule 4 skips a spread that needs more letters than the name holds")
        void shouldSkipSpreadLongerThanTheName() {
            assertAll(
                    () -> assertEquals("AAA", Initials.assign("Al", PSEUDONYM, everyShorterThan(3)),
                            "a name of 2 letters has no 3-letter spread, so any 3 letters starting with A"),
                    () -> assertEquals("AAAA", Initials.assign("Al", PSEUDONYM, everyShorterThan(4)),
                            "nor a 4-letter spread"));
        }

        @Test
        @DisplayName("the assignment fails only when every combination of its domain is taken, which no index can hold")
        void shouldFailWhenEveryCombinationIsTaken() {
            Set<String> everything = everyShorterThan(Initials.MAX_LENGTH + 1);
            Set<String> upToFour = everyShorterThan(5);

            var thrown = assertThrows(IllegalStateException.class, () -> reduced(ADA, everything));
            var shorter = assertThrows(IllegalStateException.class,
                    () -> Initials.assign(ADA, PSEUDONYM, upToFour, REDUCED_ALPHABET, 4));

            assertAll(
                    () -> assertEquals("initials: every combination of 2 to 6 letters is taken", thrown.getMessage(),
                            "the domain of 2 to 6 letters used up"),
                    () -> assertEquals("initials: every combination of 2 to 4 letters is taken", shorter.getMessage(),
                            "the longest length bounds the search"),
                    () -> assertFalse(thrown.getMessage().contains("Ada"), "the message names no name"));
        }

        @Test
        @DisplayName("the assignment without a domain searches the letters A to Z and the lengths 2 to 6")
        void shouldSearchTheProductionDomain() {
            Set<String> allButZz = takenWhere(value -> "AVE".equals(value)
                    || (value.length() < 3 && !"ZZ".equals(value)));
            Set<String> everyTwo = everyShorterThan(3);
            Set<String> everyTwoAndAve = everyShorterThan(3, "AVE");

            assertAll(
                    () -> assertEquals("ABCDEFGHIJKLMNOPQRSTUVWXYZ", Initials.ALPHABET, "the letters A to Z"),
                    () -> assertEquals(2, Initials.MIN_LENGTH, "the fewest letters"),
                    () -> assertEquals(6, Initials.MAX_LENGTH, "the most letters"),
                    () -> assertEquals("ZZ", Initials.assign(ADA, PSEUDONYM, allButZz),
                            "every 2 letters up to ZZ are asked, so the alphabet ends at Z"),
                    () -> assertEquals(Initials.assign(ADA, PSEUDONYM, everyTwoAndAve, Initials.ALPHABET,
                                    Initials.MAX_LENGTH), Initials.assign(ADA, PSEUDONYM, everyTwoAndAve),
                            "the same candidate as the production domain passed explicitly"),
                    () -> assertEquals(Initials.assign(ADA, PSEUDONYM, everyTwo, Initials.ALPHABET,
                                    Initials.MAX_LENGTH), Initials.assign(ADA, PSEUDONYM, everyTwo),
                            "the same spread as the production domain passed explicitly"),
                    () -> assertEquals("AAOEAE", reduced(ADA, everyShorterThan(6)),
                            "the reduced domain reaches the production longest length"));
        }

        @Test
        @DisplayName("the assignment is deterministic: the same name and taken values give the same initials")
        void shouldBeDeterministic() {
            Set<String> taken = Set.of("AL", "AVE", "AA");

            assertEquals(Initials.assign(ADA, PSEUDONYM, taken), Initials.assign(ADA, PSEUDONYM, Set.copyOf(taken)));
        }
    }

    @Nested
    @DisplayName("the letters of a name")
    class LettersOfAName {

        @ParameterizedTest(name = "{0} -> {1}")
        @CsvSource({
                "Émile Zola, EZ",
                "Ångström Öhman, AO",
                "Ñuño Çelik, NC",
                "Łukasz Żółć, LZ",
                "Øystein Ðorđević, OD",
                "Ħarry Ðuro, HD",
                "Æsa Œuvre, AO",
                "Þóra Ægir, TA",
                "ıvan İlić, II"
        })
        @DisplayName("diacritics are dropped by NFD and the letters NFD keeps are folded to A-Z")
        void shouldReduceNameToLettersAToZ(String name, String expected) {
            assertEquals(expected, Initials.assign(name, PSEUDONYM, Set.of()));
        }

        @Test
        @DisplayName("a letter folded to two letters, and the upper case of ß, count as two letters of the name")
        void shouldCountExpandedLettersAsLetters() {
            assertAll(
                    () -> assertEquals("THORA", Initials.letters("Þóra"), "Þ is TH"),
                    () -> assertEquals("STRASSE", Initials.letters("Straße"), "ß is SS in upper case"),
                    () -> assertEquals("AEO", Initials.letters("Æ-ø"), "Æ is AE, the hyphen is dropped"),
                    () -> assertEquals("TA", Initials.assign("Þóra", PSEUDONYM, Set.of()),
                            "a single part: the first and the last letter of THORA"));
        }

        @Test
        @DisplayName("both the small ß and the capital ẞ (U+1E9E) fold to SS")
        void shouldFoldBothSharpSToSs() {
            assertAll(
                    () -> assertEquals("STRASSE", Initials.letters("Straße"), "the small ß, by the upper case"),
                    () -> assertEquals("STRASSE", Initials.letters("STRAẞE"), "the capital ẞ, by the folding"),
                    () -> assertEquals("SSA", Initials.letters("ẞa"), "a capital ẞ at the start of a part"),
                    () -> assertEquals("SK", Initials.assign("ẞoltan Kiss", PSEUDONYM, Set.of()),
                            "the first letter of a part written with ẞ is S"));
        }

        @Test
        @DisplayName("parts without a letter are dropped, characters outside A-Z within a part as well")
        void shouldDropPartsWithoutLetters() {
            assertAll(
                    () -> assertEquals(List.of("ADA", "LOVELACE"), Initials.parts("Ada 42 Lovelace -")),
                    () -> assertEquals("AL", Initials.assign("Ada 42 Lovelace -", PSEUDONYM, Set.of()),
                            "the last part with a letter counts"),
                    () -> assertEquals("OH", Initials.assign("O'Neil-Smith", PSEUDONYM, Set.of()),
                            "only whitespace separates parts: one part ONEILSMITH, its first and its last letter"));
        }
    }

    @Nested
    @DisplayName("names of one part and names without letters")
    class SinglePartsAndFallback {

        @Test
        @DisplayName("a name of one part takes its first and its last letter, then its first, middle and last letter")
        void shouldTakeFirstAndLastLetterOfSinglePart() {
            assertAll(
                    () -> assertEquals("PO", Initials.assign("Plato", PSEUDONYM, Set.of())),
                    () -> assertEquals("PAO", Initials.assign("Plato", PSEUDONYM, Set.of("PO")),
                            "index (5 - 1) / 2 = 2 of PLATO"),
                    () -> assertEquals("PA", Initials.assign("Plato", PSEUDONYM, Set.of("PO", "PAO")),
                            "then the row of P"));
        }

        @Test
        @DisplayName("a name of one letter has no candidate of rules 1 and 2 and takes the row of its letter")
        void shouldTakeRowOfSingleLetter() {
            assertAll(
                    () -> assertEquals("XA", Initials.assign("X", PSEUDONYM, Set.of())),
                    () -> assertEquals("XB", Initials.assign("X.", PSEUDONYM, Set.of("XA"))));
        }

        @ParameterizedTest(name = "\"{0}\"")
        @ValueSource(strings = {"李小龍", "42", "- . -", " "})
        @DisplayName("a name without a letter A-Z uses the letters of its pseudonym after p-, as one part")
        void shouldFallBackToPseudonym(String name) {
            assertAll(
                    () -> assertEquals("NB", Initials.assign(name, PSEUDONYM, Set.of()),
                            "the first and the last letter of NVZYRBMGRCBQJEB"),
                    () -> assertEquals("NGB", Initials.assign(name, PSEUDONYM, Set.of("NB")),
                            "index (15 - 1) / 2 = 7 of NVZYRBMGRCBQJEB"));
        }

        @Test
        @DisplayName("a name and a pseudonym without a letter take any free 2 letters in A-Z order")
        void shouldTakeAnyLettersWithoutLetters() {
            assertAll(
                    () -> assertEquals("AA", Initials.assign("42", PSEUDONYM_WITHOUT_LETTERS, Set.of())),
                    () -> assertEquals("AB", Initials.assign("42", PSEUDONYM_WITHOUT_LETTERS, Set.of("AA"))));
        }
    }

    @Nested
    @DisplayName("the form of a chosen value")
    class Form {

        @ParameterizedTest(name = "\"{0}\"")
        @ValueSource(strings = {"AB", "XYZ", "ABCDEF"})
        @DisplayName("2 to 6 letters A-Z are of the form")
        void shouldAcceptForm(String value) {
            assertTrue(Initials.isValid(value));
        }

        @ParameterizedTest(name = "\"{0}\"")
        @ValueSource(strings = {"", "A", "ABCDEFG", "ab", "A1", "ÉZ", "A B", "AB\n"})
        @DisplayName("fewer than 2 or more than 6 letters, lower case, a digit, a diacritic or whitespace are not")
        void shouldRefuseOutsideForm(String value) {
            assertFalse(Initials.isValid(value));
        }

        @Test
        @DisplayName("every assigned value is of the form")
        void shouldAssignOnlyValuesOfTheForm() {
            assertAll(
                    () -> assertTrue(Initials.isValid(Initials.assign(ADA, PSEUDONYM, Set.of()))),
                    () -> assertTrue(Initials.isValid(reduced(ADA, everyShorterThan(6)))),
                    () -> assertTrue(Initials.isValid(Initials.assign("李小龍", PSEUDONYM_WITHOUT_LETTERS, Set.of()))));
        }
    }
}
