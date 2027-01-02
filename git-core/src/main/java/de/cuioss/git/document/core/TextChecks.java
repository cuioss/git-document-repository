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

/**
 * Checks of single characters a text of a caller is held to before it is written into a commit, a name or a path.
 *
 * @since 0.1
 */
public final class TextChecks {

    /** U+202A LEFT-TO-RIGHT EMBEDDING, the first of the embeddings and overrides. */
    private static final int FIRST_EMBEDDING = 0x202A;

    /** U+202E RIGHT-TO-LEFT OVERRIDE, the last of the embeddings and overrides. */
    private static final int LAST_EMBEDDING = 0x202E;

    /** U+2066 LEFT-TO-RIGHT ISOLATE, the first of the isolates. */
    private static final int FIRST_ISOLATE = 0x2066;

    /** U+2069 POP DIRECTIONAL ISOLATE, the last of the isolates. */
    private static final int LAST_ISOLATE = 0x2069;

    private TextChecks() {
    }

    /**
     * Whether a character is an explicit bidirectional formatting character: an embedding, an override or their end
     * (U+202A to U+202E), or an isolate or its end (U+2066 to U+2069). Each can make a line show its characters in
     * another order than the one they are stored in.
     *
     * @param character the character, as a code point or a {@code char}
     * @return whether it is one of those nine characters
     */
    public static boolean isBidirectionalFormatting(int character) {
        return character >= FIRST_EMBEDDING && character <= LAST_EMBEDDING
                || character >= FIRST_ISOLATE && character <= LAST_ISOLATE;
    }

    /**
     * Whether a text holds a surrogate without its other half. Such a text has no UTF-8 form: JGit 8.0.0
     * {@code Constants.encode} writes a {@code ?} in its place, so a path with one would name another entry.
     *
     * @param text the text
     * @return whether the text holds an unpaired surrogate
     */
    static boolean hasUnpairedSurrogate(String text) {
        return text.codePoints()
                .anyMatch(codePoint -> codePoint >= Character.MIN_SURROGATE && codePoint <= Character.MAX_SURROGATE);
    }
}
