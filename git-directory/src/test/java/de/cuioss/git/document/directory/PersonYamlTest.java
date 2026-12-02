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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * GDR-DIR-3, GDR-DIR-5 and GDR-DIR-7: the search of {@link PersonYaml#holdsComment} for a comment the edit of an entry
 * file would drop, which tells a real comment from a {@code #} inside a quoted value.
 */
@DisplayName("PersonYaml: the comment search")
class PersonYamlTest {

    @ParameterizedTest(name = "no comment in: {0}")
    @ValueSource(strings = {
            "memberships:\n  - team: \"Team #1\"\n    role: \"C#\"\n",
            "memberships:\n  - team: 'Team #1'\n    role: 'it''s #2'\n",
            "name: \"a \\\" # b\"\n",
            "name: a#b\n",
            "{name: \"x\", memberships: [{team: \"Team #1\", role: 'C#'}], since: \"2020-01-01\"}\n",
            "memberships: [\"#1\", '#2']\n",
            "- pseudonym: \"p\"\n  memberships: []\n"
    })
    @DisplayName("A # inside a quoted value or a plain scalar is no comment")
    void shouldFindNoCommentInQuotedValue(String text) {
        assertFalse(PersonYaml.holdsComment(text), "no comment");
    }

    @ParameterizedTest(name = "a comment in: {0}")
    @ValueSource(strings = {
            "# a comment line\nname: x\n",
            "memberships:\n  # granted by the board\n  - team: t\n",
            "memberships:\n  - team: \"Team #1\" # granted\n",
            "name: 'x' # note\n",
            "name: a - 'b # c'\n",
            "name: O'Brien # note\n",
            "name: \"not closed # here\n",
            "{name: \"x\"} # kept by the operator\n"
    })
    @DisplayName("A # at the start of a line or after whitespace outside every quoted scalar is a comment")
    void shouldFindRealComment(String text) {
        assertTrue(PersonYaml.holdsComment(text), "a comment");
    }

    @ParameterizedTest(name = "a comment in: {0}")
    @ValueSource(strings = {
            "name: Ada\n  \"Lovelace # the first programmer\"\n",
            "name: Ada\n  'Lovelace # the first programmer'\n",
            "memberships: Ada\n  \"Lovelace # the first programmer\"\n",
            "name:\n  Ada\n  \"Lovelace # the first programmer\"\n",
            "name: Ada\n\n  \"Lovelace # the first programmer\"\n",
            "name: Ada\n  Augusta\n  'Lovelace # the first programmer'\n"
    })
    @DisplayName("A quote that opens a continuation line of a plain scalar is text, so a # after whitespace on it is a comment")
    void shouldFindCommentOnPlainContinuationLine(String text) {
        assertTrue(PersonYaml.holdsComment(text), "a comment");
    }

    @ParameterizedTest(name = "no comment in: {0}")
    @ValueSource(strings = {
            "name: Ada\n  Lovelace\n",
            "name: Ada\n  \"Lovelace\"\n",
            "name:\n  \"Ada # Lovelace\"\n",
            "memberships:\n  - \"Team #1\"\n",
            "memberships: [\"a\",\n  \"Team #1\"]\n",
            "name: \"x\"\nmemberships:\n  - team: \"Team #1\"\n    role: 'C#'\n"
    })
    @DisplayName("A plain multi-line scalar without a hash, or a quote where a value starts on the next line, holds no comment")
    void shouldFindNoCommentAcrossLines(String text) {
        assertFalse(PersonYaml.holdsComment(text), "no comment");
    }
}
