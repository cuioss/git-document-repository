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
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;


import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.testing.DistinctTextGenerator;
import de.cuioss.git.document.testing.GitGenerators;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.TypedGenerator;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;

/**
 * GDR-DIR-2: the subject hash is the SHA-256 over the UTF-8 bytes of authority, a line feed and subject in lowercase
 * hex, and an authority that contains a line feed is refused.
 */
@EnableGeneratorController
@DisplayName("SubjectHash: GDR-DIR-2")
class SubjectHashTest {

    private static String expected(String authority, String subject) throws NoSuchAlgorithmException {
        byte[] hash = MessageDigest.getInstance("SHA-256").digest((authority + "\n" + subject).getBytes(UTF_8));
        return HexFormat.of().formatHex(hash);
    }

    @RepeatedTest(10)
    @DisplayName("GDR-DIR-2: the hash is the lowercase-hex SHA-256 of authority, a line feed and subject")
    void shouldHashAuthorityLineFeedSubject() throws NoSuchAlgorithmException {
        String authority = Generators.nonEmptyStrings().next().replace("\n", "");
        String subject = Generators.nonEmptyStrings().next();

        String hash = value(SubjectHash.of(authority, subject));

        assertAll(
                () -> assertEquals(expected(authority, subject), hash, "the SHA-256"),
                () -> assertTrue(SubjectHash.FORM.matcher(hash).matches(), "64 lowercase hex digits"));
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
    void shouldHashValidSurrogatePair() throws NoSuchAlgorithmException {
        TypedGenerator<String> texts = GitGenerators.distinctTexts();
        String authority = texts.next() + "😀";
        String subject = texts.next() + "😀";

        assertEquals(expected(authority, subject), value(SubjectHash.of(authority, subject)), "the hash");
    }

    @Test
    @DisplayName("GDR-DIR-2: a subject with a line feed is accepted")
    void shouldAcceptSubjectWithLineFeed() throws NoSuchAlgorithmException {
        TypedGenerator<String> texts = GitGenerators.distinctTexts();
        String authority = texts.next();
        String subject = texts.next() + "\n" + texts.next();

        assertEquals(expected(authority, subject), value(SubjectHash.of(authority, subject)), "the hash");
    }

    @Test
    @DisplayName("GDR-DIR-2: pairs that give one concatenation without the separator give different hashes")
    void shouldSeparatePairs() {
        TypedGenerator<String> texts = GitGenerators.distinctTexts();
        String first = texts.next();
        String second = texts.next();

        assertNotEquals(value(SubjectHash.of(first + second, "x")), value(SubjectHash.of(first, second + "x")),
                "the line feed separates authority and subject");
    }
}
