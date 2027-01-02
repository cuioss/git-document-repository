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
package de.cuioss.git.document.core;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.stream.IntStream;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** The characters the checks name. Every code point and text is a literal: it is the contract under test. */
@DisplayName("TextChecks")
class TextChecksTest {

    @Test
    @DisplayName("exactly the embeddings, the overrides and the isolates with their ends are bidirectional formatting")
    void bidirectionalFormatting() {
        var found = IntStream.rangeClosed(Character.MIN_CODE_POINT, Character.MAX_CODE_POINT)
                .filter(TextChecks::isBidirectionalFormatting).boxed().toList();

        assertEquals(List.of(0x202A, 0x202B, 0x202C, 0x202D, 0x202E, 0x2066, 0x2067, 0x2068, 0x2069), found,
                "the nine characters");
    }

    @Test
    @DisplayName("a surrogate without its other half is found, a pair and a text without surrogates are not")
    void unpairedSurrogate() {
        assertAll(
                () -> assertTrue(TextChecks.hasUnpairedSurrogate("a\uD800"), "a high one at the end"),
                () -> assertTrue(TextChecks.hasUnpairedSurrogate("\uDFFFa"), "a low one at the start"),
                () -> assertTrue(TextChecks.hasUnpairedSurrogate("\uDC00\uD800"), "two in the wrong order"),
                () -> assertFalse(TextChecks.hasUnpairedSurrogate("a\uD83D\uDE00b"), "a pair"),
                () -> assertFalse(TextChecks.hasUnpairedSurrogate("\uD7FF\uE000"), "the neighbours of the range"),
                () -> assertFalse(TextChecks.hasUnpairedSurrogate(""), "no character"));
    }
}
