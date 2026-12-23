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

import java.util.Optional;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * The text criterion of the searches (GDR-DIR-13, GDR-DIR-14): its bound, and the folding that makes a match ignore
 * case and diacritics. The texts are literals, being the contract of the folding.
 */
@DisplayName("SearchText: the text criterion of the person and the catalog search")
class SearchTextTest {

    @ParameterizedTest(name = "{0} folds to {1}")
    @CsvSource({
            "Zoë Müller, zoe muller",
            "RENÉE, renee",
            "Straße, strasse",
            "STRASSE, strasse",
            "STRAẞE, strasse",
            "øre åse æther, ore ase aether",
            "łódź, lodz",
            "Øre Åse Æther, ore ase aether",
            "Łódź, lodz",
            "İstanbul, istanbul",
            "ΟΔΟΣ, οδοσ",
            "οδός, οδοσ",
            "plain-text 42, plain-text 42"})
    @DisplayName("fold drops the marks, replaces the letters without a decomposition and puts the text in lower case")
    void shouldFold(String text, String folded) {
        assertEquals(folded, SearchText.fold(text));
    }

    @Test
    @DisplayName("fold strips surrounding white space and keeps the white space within")
    void shouldStripSurroundingWhiteSpace() {
        assertEquals("anna  maria", SearchText.fold("\t Anna  Maria \n"));
    }

    @Test
    @DisplayName("matches tells whether the folded value contains the folded text")
    void shouldMatchContainedText() {
        assertAll(
                () -> assertTrue(SearchText.matches("Zoë Müller", SearchText.fold("MULL")), "a part"),
                () -> assertTrue(SearchText.matches("Zoe Muller", SearchText.fold("Zoë M")), "marks in the query"),
                () -> assertTrue(SearchText.matches("Zoë Müller", SearchText.fold("zoe muller")), "the whole"),
                () -> assertFalse(SearchText.matches("Zoë Müller", SearchText.fold("mueller")),
                        "a transcription is another text"),
                () -> assertFalse(SearchText.matches("Zoë", SearchText.fold("zoe m")), "more than the value"),
                () -> assertTrue(SearchText.matches("ΟΔΟΣ", SearchText.fold("σ")), "a sigma within the query"),
                () -> assertTrue(SearchText.matches("ΟΔΟΣ", SearchText.fold("ς")), "a final sigma in the query"),
                () -> assertTrue(SearchText.matches("οδός", SearchText.fold("ΟΣ")), "a final sigma in the value"));
    }

    @Test
    @DisplayName("a blank text and one longer than 128 characters are refused by their rule, any other is taken")
    void shouldRefuseBlankAndOverLongText() {
        assertAll(
                () -> assertEquals(Optional.of("blank"), SearchText.refusal(""), "the empty text"),
                () -> assertEquals(Optional.of("blank"), SearchText.refusal(" \t\n"), "white space only"),
                () -> assertEquals(Optional.of("blank"), SearchText.refusal("\u0301"), "a combining mark only"),
                () -> assertEquals(Optional.of("blank"), SearchText.refusal(" \u0301\u0308 "),
                        "marks and white space only: the folded text is empty and would match every value"),
                () -> assertEquals(Optional.of("blank"), SearchText.refusal("\u0301 \u0301"),
                        "marks around white space: the folded text is white space"),
                () -> assertEquals(Optional.empty(), SearchText.refusal("e\u0301"), "a letter with a mark"),
                () -> assertEquals(Optional.of("longer than 128 characters"),
                        SearchText.refusal("x".repeat(SearchText.MAX_LENGTH + 1)), "129 characters"),
                () -> assertEquals(Optional.empty(), SearchText.refusal("x".repeat(SearchText.MAX_LENGTH)),
                        "128 characters"),
                () -> assertEquals(Optional.empty(), SearchText.refusal("x"), "one character"),
                () -> assertEquals(128, SearchText.MAX_LENGTH, "the bound"),
                () -> assertThrows(NullPointerException.class, () -> SearchText.refusal(null), "null"));
    }

    @Test
    @DisplayName("a text holding an unpaired surrogate is refused as no well-formed text, a surrogate pair is taken")
    void shouldRefuseUnpairedSurrogate() {
        assertAll(
                () -> assertEquals(Optional.of("no well-formed text"), SearchText.refusal("\uD800"),
                        "a high surrogate alone"),
                () -> assertEquals(Optional.of("no well-formed text"), SearchText.refusal("a\uDC00b"),
                        "a low surrogate within"),
                () -> assertEquals(Optional.of("no well-formed text"), SearchText.refusal("ab\uD83D"),
                        "a high surrogate at the end"),
                () -> assertEquals(Optional.of("longer than 128 characters"),
                        SearchText.refusal("\uD800" + "x".repeat(SearchText.MAX_LENGTH)),
                        "the length is refused before the form"),
                () -> assertEquals(Optional.empty(), SearchText.refusal("\uD83D\uDE00"), "a surrogate pair"));
    }
}
