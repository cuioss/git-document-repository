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

import static de.cuioss.git.document.directory.DirectoryFixtures.value;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;


import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.testing.DistinctTextGenerator;
import de.cuioss.git.document.testing.GitGenerators;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.TypedGenerator;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * GDR-DIR-2: the subject hash is the SHA-256 over the UTF-8 bytes of authority, a line feed and subject in lowercase
 * hex, and an authority that contains a line feed is refused.
 */
@EnableGeneratorController
@DisplayName("SubjectHash: GDR-DIR-2")
class SubjectHashTest {

    /*
     * The known-answer vectors below were computed once outside the code under test, as the lowercase-hex SHA-256 of
     * the UTF-8 bytes of authority, a line feed and subject (Python hashlib), and are written here as literals.
     */

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', textBlock = """
            an issuer URL     | https://idp.example.org | user-1  | 58aceda1c12e52d1ec350553617827d42450e04f9764d3cf5b1b236f38ba66d0
            single characters | a                       | b       | 7e18f737311b2dc3b2f269dd78396b0351f14fb66efa879f768cb23181883c78
            non-ASCII letters | münchen                 | straße  | 98e342c1d525339fd324ed312395e0c2eafee47d05ac61c54377366e42676cba
            """)
    @DisplayName("GDR-DIR-2: the hash is the lowercase-hex SHA-256 of authority, a line feed and subject")
    void shouldHashAuthorityLineFeedSubject(String vector, String authority, String subject, String expected) {
        String hash = value(SubjectHash.of(authority, subject));

        assertAll(
                () -> assertEquals(expected, hash, "the known answer"),
                () -> assertTrue(SubjectHash.FORM.matcher(hash).matches(), "64 lowercase hex digits"));
    }

    @RepeatedTest(10)
    @DisplayName("GDR-DIR-2: every hash of a generated pair has the form of 64 lowercase hex digits")
    void shouldHashGeneratedPairsInTheForm() {
        String authority = Generators.nonEmptyStrings().next().replace("\n", "");
        String subject = Generators.nonEmptyStrings().next();

        String hash = value(SubjectHash.of(authority, subject));

        assertTrue(SubjectHash.FORM.matcher(hash).matches(), "64 lowercase hex digits");
    }

    @Test
    @DisplayName("GDR-DIR-2: an authority with a line feed is refused, without the value in the detail")
    void shouldRefuseAuthorityWithLineFeed() {
        TypedGenerator<String> texts = GitGenerators.distinctTexts();
        String authority = texts.next() + "\n" + texts.next();

        var result = SubjectHash.of(authority, texts.next());

        assertAll(
                () -> assertEquals(StoreOutcome.MALFORMED, result.outcome(), "the outcome"),
                () -> assertEquals(SubjectHash.AUTHORITY_WITH_LINE_FEED, result.detail(), "the detail"),
                () -> assertFalse(String.valueOf(result.detail()).contains(DistinctTextGenerator.MARKER),
                        "no value in the detail"));
    }

    @Test
    @DisplayName("GDR-DIR-2: a subject with an unpaired surrogate is refused, not hashed like a question mark")
    void shouldRefuseSubjectWithUnpairedSurrogate() {
        TypedGenerator<String> texts = GitGenerators.distinctTexts();
        String authority = texts.next();
        String prefix = texts.next();

        var high = SubjectHash.of(authority, prefix + "\uD800");
        var low = SubjectHash.of(authority, prefix + "\uDC00" + "x");
        var question = SubjectHash.of(authority, prefix + "?");

        assertAll(
                () -> assertEquals(StoreOutcome.MALFORMED, high.outcome(), "unpaired high surrogate"),
                () -> assertEquals(SubjectHash.SUBJECT_WITH_UNPAIRED_SURROGATE, high.detail(), "the detail"),
                () -> assertEquals(StoreOutcome.MALFORMED, low.outcome(), "unpaired low surrogate"),
                () -> assertFalse(String.valueOf(high.detail()).contains(DistinctTextGenerator.MARKER),
                        "no value in the detail"),
                () -> assertTrue(question.isOk(), "the question mark itself is a valid subject"));
    }

    @Test
    @DisplayName("GDR-DIR-2: an authority with an unpaired surrogate is refused, without the value in the detail")
    void shouldRefuseAuthorityWithUnpairedSurrogate() {
        TypedGenerator<String> texts = GitGenerators.distinctTexts();
        String authority = texts.next() + "\uDC00";

        var result = SubjectHash.of(authority, texts.next());

        assertAll(
                () -> assertEquals(StoreOutcome.MALFORMED, result.outcome(), "the outcome"),
                () -> assertEquals(SubjectHash.AUTHORITY_WITH_UNPAIRED_SURROGATE, result.detail(), "the detail"),
                () -> assertFalse(String.valueOf(result.detail()).contains(DistinctTextGenerator.MARKER),
                        "no value in the detail"));
    }

    @Test
    @DisplayName("GDR-DIR-2: a valid surrogate pair still hashes")
    void shouldHashValidSurrogatePair() {
        assertEquals("996b288faa8ef4a05c830db1849692db584272c0652621ccad96fbc98c51e086",
                value(SubjectHash.of("issuer😀", "subject😀")), "the known answer");
    }

    @Test
    @DisplayName("GDR-DIR-2: a subject with a line feed is accepted")
    void shouldAcceptSubjectWithLineFeed() {
        assertEquals("acaab4d3021e39bdb460b25637a4815d345642dcfd1282e00bfbc7985f182ebf",
                value(SubjectHash.of("issuer", "line\nfeed")), "the known answer");
    }

    @Test
    @DisplayName("GDR-DIR-2: pairs that give one concatenation without the separator give different hashes")
    void shouldSeparatePairs() {
        String joinedAuthority = value(SubjectHash.of("ab", "x"));
        String joinedSubject = value(SubjectHash.of("a", "bx"));

        assertAll(
                () -> assertEquals("a377a0bdbb8996854de8077511658e7717c47bd65de93c343d0e2e3645ae367d", joinedAuthority,
                        "the known answer of ab and x"),
                () -> assertEquals("b9f5e2e307cf828c07044db69ff96e9567310c414c93e340e3616406e4fb6fe3", joinedSubject,
                        "the known answer of a and bx"),
                () -> assertNotEquals(joinedAuthority, joinedSubject, "the line feed separates authority and subject"));
    }
}
