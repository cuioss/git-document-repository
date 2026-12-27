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
import static de.cuioss.git.document.directory.DirectoryFixtures.word;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.lang.management.ManagementFactory;
import java.util.Set;
import java.util.stream.Stream;


import com.sun.management.ThreadMXBean;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * GDR-DIR-3: the search for the subject hash in the lines of an entry file that is no YAML,
 * {@link SubjectHashText#in(byte[])}: the header of a block text behind tags and anchors, whose deeper lines are text
 * and hold no key, and the memory a line of anchors takes, which grows with its length.
 */
@EnableGeneratorController
@DisplayName("The search for the subject hash in the lines of a file: GDR-DIR-3")
class SubjectHashTextTest {

    private static final String AUTHORITY = "https://idp.example";

    private static String hash() {
        return value(SubjectHash.of(AUTHORITY, word()));
    }

    /** The values behind a key whose deeper lines are a block text, each with a description. */
    static Stream<Arguments> blockHeaders() {
        return Stream.of(
                Arguments.of("a literal text", "|"),
                Arguments.of("a folded text", ">-"),
                Arguments.of("behind a tag", "!!str |"),
                Arguments.of("behind an anchor", "&note >"),
                Arguments.of("behind a tag and an anchor with blanks between", "!!str   &note   |+"),
                Arguments.of("behind many anchors", "& ".repeat(50) + "|"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("blockHeaders")
    @DisplayName("GDR-DIR-3: the lines below the header of a block text are text, so a key in them is none")
    void shouldTakeTheLinesBelowABlockHeaderAsText(String description, String header) {
        String hash = hash();
        String file = "x-note: " + header + "\n  subject-hash: " + hash() + "\nsubject-hash: " + hash + "\nname: [";

        var found = SubjectHashText.in(file.getBytes(UTF_8));

        assertEquals(new SubjectHashText.Found(true, Set.of(hash)), found, description);
    }

    /** The values behind a key that open no block text, each with a description. */
    static Stream<Arguments> noBlockHeaders() {
        return Stream.of(
                Arguments.of("an anchor alone", "&note"),
                Arguments.of("a tag before a plain value", "!!str a"),
                Arguments.of("anchors before a plain value", "& & a |"),
                Arguments.of("a plain value that holds a bar", "a | b"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("noBlockHeaders")
    @DisplayName("GDR-DIR-3: a value that opens no block text leaves a key indented below it a key")
    void shouldFindTheKeyBelowAValueThatOpensNoText(String description, String value) {
        String below = hash();
        String hash = hash();
        String file = "x-note: " + value + "\n  subject-hash: " + below + "\nsubject-hash: " + hash + "\nname: [";

        var found = SubjectHashText.in(file.getBytes(UTF_8));

        assertEquals(new SubjectHashText.Found(true, Set.of(below, hash)), found, description);
    }

    /** What the search of a file with one line of that many anchors allocates. */
    private static long allocated(int anchors) {
        var threads = assertInstanceOf(ThreadMXBean.class, ManagementFactory.getThreadMXBean());
        assumeTrue(threads.isThreadAllocatedMemorySupported() && threads.isThreadAllocatedMemoryEnabled(),
                "the JVM measures the allocation per thread");
        String hash = hash();
        byte[] file = ("& ".repeat(anchors) + "\nsubject-hash: " + hash + "\n").getBytes(UTF_8);
        long before = threads.getCurrentThreadAllocatedBytes();
        var found = SubjectHashText.in(file);
        long after = threads.getCurrentThreadAllocatedBytes();
        assertEquals(new SubjectHashText.Found(true, Set.of(hash)), found, "the subject hash is found");
        return after - before;
    }

    @Test
    @DisplayName("GDR-DIR-3: the memory the search takes for a line of anchors grows with its length, not with its square")
    void shouldSearchALineOfAnchorsLinearInItsLength() {
        allocated(100);

        long quarter = allocated(10_000);
        long whole = allocated(40_000);

        // four times the length: four times the bytes when nothing is copied again, sixteen when the rest of the line
        // is copied for every anchor
        assertTrue(whole < 8 * quarter, () -> "10,000 anchors took " + quarter + " bytes, 40,000 took " + whole);
    }
}
