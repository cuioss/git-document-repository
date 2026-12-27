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
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.lang.management.ManagementFactory;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;


import com.sun.management.ThreadMXBean;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The bounded YAML reader of {@code git-directory} ({@link DirectoryYaml}): a root sequence and a root mapping are read
 * into the JSON data model, and everything outside it is refused as {@link StoreOutcome#MALFORMED} with the position and
 * the problem, never the content.
 */
@EnableGeneratorController
@DisplayName("DirectoryYaml: the bounded YAML reader of the directory")
class DirectoryYamlTest {

    private static StoreOutcome refusal(String yaml) {
        return (StoreOutcome) DirectoryYaml.read(yaml.getBytes(UTF_8)).outcome();
    }

    @Test
    @DisplayName("a root sequence of mappings is read in order, with strings, numbers, booleans and null")
    void shouldReadRootSequence() {
        var id = word();

        var root = value(DirectoryYaml.read(("- id: " + id + "\n  count: 12\n  share: 1.5\n  retired: true\n"
                + "  note: null\n- id: other\n").getBytes(UTF_8)));

        Map<String, Object> first = new LinkedHashMap<>();
        first.put("id", id);
        first.put("count", 12L);
        first.put("share", new BigDecimal("1.5"));
        first.put("retired", Boolean.TRUE);
        first.put("note", null);
        assertEquals(List.of(first, Map.of("id", "other")), root, "the sequence with its typed values");
    }

    @Test
    @DisplayName("a root mapping is read with its keys in the order of the source")
    void shouldReadRootMapping() {
        var root = value(DirectoryYaml.read("b: '1'\na: [x, y]\n".getBytes(UTF_8)));

        assertAll(
                () -> assertEquals(Map.of("b", "1", "a", List.of("x", "y")), root, "the mapping"),
                () -> assertEquals(List.of("b", "a"), List.copyOf(((Map<?, ?>) root).keySet()), "the source order"));
    }

    /** The refused texts: a description, the text, the problem the detail names. */
    static Stream<Arguments> refusals() {
        return Stream.of(
                Arguments.of("an anchor", "- &first a\n", "an anchor"),
                Arguments.of("an alias", "- [a]\n- *first\n", "an alias"),
                Arguments.of("an explicit tag", "- !!str a\n", "an explicit tag"),
                Arguments.of("a duplicate key", "a: 1\na: 2\n", "a duplicate key"),
                Arguments.of("a key that is a number", "1: a\n", "a key that is not a string"),
                Arguments.of("a key that is a sequence", "{[a]: 1}\n", "a key that is not a string"),
                Arguments.of("not-a-number", "- .nan\n", "a number outside the JSON data model"),
                Arguments.of("a number too long", "- " + "1".repeat(DirectoryYaml.MAX_NUMBER_LENGTH + 1) + "\n",
                        "a number of more than"),
                Arguments.of("two documents", "--- [a]\n--- [b]\n", "more than one document"),
                Arguments.of("a root scalar", "a\n", "a root that is neither a mapping nor a sequence"),
                Arguments.of("no value", "", "a document without a value"),
                Arguments.of("text that is not YAML", "a: [b\n", "not well-formed YAML"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("refusals")
    @DisplayName("a text outside the JSON data model is MALFORMED with the position and the problem")
    void shouldRefuseWithPosition(String description, String yaml, String problem) {
        var result = DirectoryYaml.read(yaml.getBytes(UTF_8));

        assertAll(
                () -> assertEquals(StoreOutcome.MALFORMED, result.outcome(), description),
                () -> assertTrue(String.valueOf(result.detail()).contains(problem),
                        () -> "the problem: " + result.detail()),
                () -> assertTrue(String.valueOf(result.detail()).matches("(line \\d+, column \\d+|unknown position):.*"),
                        () -> "the position: " + result.detail()));
    }

    @Test
    @DisplayName("a nesting deeper than 128 levels is refused naming the limit")
    void shouldRefuseDeepNesting() {
        var yaml = "[".repeat(DirectoryYaml.MAX_DEPTH + 1) + "]".repeat(DirectoryYaml.MAX_DEPTH + 1);

        var result = DirectoryYaml.read(yaml.getBytes(UTF_8));

        assertAll(
                () -> assertEquals(StoreOutcome.MALFORMED, result.outcome(), "refused"),
                () -> assertTrue(String.valueOf(result.detail()).contains("deeper than 128 levels"),
                        () -> "the limit: " + result.detail()),
                () -> assertEquals(StoreOutcome.OK, refusal("[".repeat(DirectoryYaml.MAX_DEPTH)
                        + "]".repeat(DirectoryYaml.MAX_DEPTH)), "the limit itself is read"));
    }

    @Test
    @DisplayName("content that is not UTF-8 is refused, and so is content above 1 MiB, unread")
    void shouldRefuseEncodingAndSize() {
        byte[] invalid = {'-', ' ', (byte) 0xC3, (byte) 0x28, '\n'};
        byte[] large = new byte[DirectoryYaml.MAX_FILE_BYTES + 1];
        Arrays.fill(large, (byte) ' ');

        var notUtf8 = DirectoryYaml.read(invalid);
        var tooLarge = DirectoryYaml.read(large);

        assertAll(
                () -> assertEquals(StoreOutcome.MALFORMED, notUtf8.outcome(), "not UTF-8"),
                () -> assertEquals("not UTF-8", notUtf8.detail(), "the problem"),
                () -> assertEquals(StoreOutcome.MALFORMED, tooLarge.outcome(), "too large"),
                () -> assertEquals("larger than 1048576 bytes", tooLarge.detail(), "the bound"));
    }

    /** The numbers whose adjusted exponent exceeds 1000 in magnitude, with the exponent text the detail must not name. */
    static Stream<Arguments> hugeExponents() {
        return Stream.of(
                Arguments.of("1e1001", "1001"),
                Arguments.of("1e-1001", "1001"),
                Arguments.of("10e1000", "1000"),
                Arguments.of("0.0001e-997", "997"),
                Arguments.of("1e2147483647", "2147483647"),
                Arguments.of("1e2147483648", "2147483648"),
                Arguments.of("1e-2147483649", "2147483649"),
                Arguments.of("1.5e2147483649", "2147483649"),
                Arguments.of("-1.5E+9999999999", "9999999999"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("hugeExponents")
    @DisplayName("GDR-DIR-1 and GDR-NFR-3: a number whose exponent exceeds 1000 is MALFORMED with its position, never its text")
    void shouldRefuseHugeExponent(String number, String exponent) {
        var result = DirectoryYaml.read(("- id: a\n  size: " + number + "\n").getBytes(UTF_8));

        assertAll(
                () -> assertEquals(StoreOutcome.MALFORMED, result.outcome(), "refused, not thrown"),
                () -> assertEquals("line 2, column 9: " + DirectoryYaml.NUMBER_OUT_OF_RANGE, result.detail(),
                        "the position and the problem"),
                () -> assertFalse(String.valueOf(result.detail()).contains(exponent), "no content in the detail"));
    }

    @Test
    @DisplayName("GDR-DIR-1: the numbers at the bounds of the reader are still read, the first beyond them is refused")
    void shouldReadNumbersAtBounds() {
        var root = value(DirectoryYaml.read("""
                - 1e1000
                - 1e-1000
                - 1.5e1000
                - 0.001e1003
                - 0x7fffffffffffffff
                - 0o17
                - 99999999999999999999
                """.getBytes(UTF_8)));

        assertAll(
                () -> assertEquals(List.of(new BigDecimal("1e1000"), new BigDecimal("1e-1000"),
                        new BigDecimal("1.5e1000"), new BigDecimal("0.001e1003"), Long.MAX_VALUE, 15L,
                        new BigInteger("99999999999999999999")), root, "the accepted numbers and their types"),
                () -> assertEquals(StoreOutcome.MALFORMED, refusal("- 1e1001\n"), "the first exponent beyond"),
                () -> assertEquals(StoreOutcome.MALFORMED, refusal("- 1e-1001\n"), "the first negative exponent beyond"));
    }

    @ParameterizedTest(name = "GDR-DIR-1: a text with {0} is MALFORMED")
    @ValueSource(strings = {"\\U80000000\"", "\\UFFFFFFFF\"", "\\u", "\\U", "\\x"})
    @DisplayName("GDR-DIR-1: an escape whose number the YAML library cannot parse is MALFORMED, never an exception")
    void shouldRefuseEscapeThatIsNoNumber(String escape) {
        var result = DirectoryYaml.read((word() + ": \"" + word() + escape).getBytes(UTF_8));

        assertAll(
                () -> assertEquals(StoreOutcome.MALFORMED, result.outcome(), "refused, not thrown"),
                () -> assertEquals("unknown position: not well-formed YAML", result.detail(),
                        "the detail names the problem and no content"));
    }

    /** What reading one value of the length allocates: copies of what was read before show here. */
    private static long allocated(int letters) {
        var threads = assertInstanceOf(ThreadMXBean.class, ManagementFactory.getThreadMXBean());
        assumeTrue(threads.isThreadAllocatedMemorySupported() && threads.isThreadAllocatedMemoryEnabled(),
                "the JVM measures the allocation per thread");
        var letter = Generators.letterStrings(1, 1).next();
        byte[] yaml = ("a: " + letter.repeat(letters)).getBytes(UTF_8);
        long before = threads.getCurrentThreadAllocatedBytes();
        var result = DirectoryYaml.read(yaml);
        long after = threads.getCurrentThreadAllocatedBytes();
        assertEquals(Map.of("a", letter.repeat(letters)), result.value(), "the value is read");
        return after - before;
    }

    @Test
    @DisplayName("GDR-DIR-1: the memory a value without white space takes to read grows with its length, not with its square")
    void shouldReadLongValueLinearInItsLength() {
        allocated(1_000);

        long quarter = allocated(250_000);
        long whole = allocated(1_000_000);

        // four times the length: four times the bytes when nothing is copied again, sixteen when all of it is
        assertTrue(whole < 8 * quarter,
                () -> "250,000 letters took " + quarter + " bytes, 1,000,000 took " + whole);
    }

    @Test
    @DisplayName("GDR-DIR-1: a value of 3,000,000 letters is above the limit of a file and refused without being parsed")
    void shouldRefuseValueAboveTheLimitUnread() {
        var letter = Generators.letterStrings(1, 1).next();

        var result = DirectoryYaml.read(("a: " + letter.repeat(3_000_000)).getBytes(UTF_8));

        assertAll(
                () -> assertEquals(StoreOutcome.MALFORMED, result.outcome(), "refused"),
                () -> assertEquals("larger than " + DirectoryYaml.MAX_FILE_BYTES + " bytes", result.detail(),
                        "by its size, not by its content"));
    }

    @Test
    @DisplayName("a detail never names the content")
    void shouldNotNameContent() {
        var planted = word();

        var result = DirectoryYaml.read(("a: 1\na: " + planted + "\n").getBytes(UTF_8));

        assertAll(
                () -> assertEquals(StoreOutcome.MALFORMED, result.outcome(), "a duplicate key"),
                () -> assertFalse(String.valueOf(result.detail()).contains(planted), "no content in the detail"));
    }
}
