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
package de.cuioss.git.document.forms;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.AbstractList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The limit of the {@link YamlWriter}: it counts while it writes and stops at the first text beyond the limit. The
 * test counts the items the writer reads and measures no time; the limits and texts are the contract and kept as
 * literals.
 */
@DisplayName("The limit of the YAML writer (GDR-FORMS-3)")
class YamlWriterTest {

    private final YamlWriter writer = new YamlWriter();

    /** A list of equal items that counts how many of them are read. */
    private static final class Counting extends AbstractList<Object> {

        private final int size;
        private final Object item;
        private final AtomicInteger read;

        Counting(int size, Object item, AtomicInteger read) {
            this.size = size;
            this.item = item;
            this.read = read;
        }

        @Override
        public Object get(int index) {
            read.incrementAndGet();
            return item;
        }

        @Override
        public int size() {
            return size;
        }

        @Override
        public boolean equals(Object other) {
            return super.equals(other);
        }

        @Override
        public int hashCode() {
            return super.hashCode();
        }
    }

    @Test
    @DisplayName("GDR-FORMS-3: the writer stops at the limit and reads no item after it")
    void stopsAtTheLimit() {
        var read = new AtomicInteger();
        // each item is written as "- 1" and a line feed: four code points
        var items = new Counting(1_000_000, 1, read);

        Optional<String> written = writer.write(items, 400);

        assertAll(
                () -> assertEquals(Optional.empty(), written, "no text beyond the limit"),
                () -> assertEquals(101, read.get(), "the hundred items within the limit and the one that passes it"));
    }

    @Test
    @DisplayName("GDR-FORMS-3: a block below many blocks is written into the same text and stops at the limit")
    void nestedBlocksStopAtTheLimit() {
        var read = new AtomicInteger();
        Object nested = new Counting(1_000_000, 1, read);
        for (int level = 0; level < 100; level++) {
            nested = List.of(nested);
        }

        Optional<String> written = writer.write(nested, 4_000);

        assertAll(
                () -> assertEquals(Optional.empty(), written, "no text beyond the limit"),
                // the first item takes 101 item marks and its value, each further one 200 spaces of indentation
                () -> assertTrue(read.get() <= 20, "about nineteen items fit: read " + read.get()));
    }

    @Test
    @DisplayName("GDR-FORMS-3: a text of exactly the limit is written, and one code point less refuses it")
    void exactLimit() {
        Map<String, Object> value = new LinkedHashMap<>();
        value.put("a", List.of(Map.of("b", List.of(List.of(1, 2), "\uD83D\uDE00"))));
        String expected = """
                a:
                  - b:
                      - - 1
                        - 2
                      - "\uD83D\uDE00"
                """;
        int codePoints = expected.codePointCount(0, expected.length());

        assertAll(
                () -> assertEquals(expected, writer.write(value), "the canonical text"),
                () -> assertEquals(Optional.of(expected), writer.write(value, codePoints),
                        "code points are counted, not chars"),
                () -> assertEquals(Optional.empty(), writer.write(value, codePoints - 1), "one code point too long"));
    }

    @Test
    @DisplayName("GDR-FORMS-3: a string written with escapes counts with them, as a value and as a key")
    void escapedStringsStopAtTheLimit() {
        // a line separator is written as six code points
        String separators = "\u2028".repeat(10);
        String asValue = "a: \"" + "\\u2028".repeat(10) + "\"\n";
        String asKey = "\"" + "\\u2028".repeat(10) + "\": 1\n";

        assertAll(
                () -> assertEquals(Optional.of(asValue), writer.write(Map.of("a", separators), asValue.length()),
                        "a value of exactly the limit"),
                () -> assertEquals(Optional.empty(), writer.write(Map.of("a", separators), asValue.length() - 1),
                        "a value one code point too long"),
                () -> assertEquals(Optional.of(asKey), writer.write(Map.of(separators, 1), asKey.length()),
                        "a key of exactly the limit"),
                () -> assertEquals(Optional.empty(), writer.write(Map.of(separators, 1), asKey.length() - 1),
                        "a key one code point too long"),
                () -> assertEquals(Optional.empty(), writer.write("\u2028".repeat(2), 8),
                        "a string alone, whose second escape would pass the limit"),
                () -> assertEquals(Optional.empty(),
                        writer.write(Map.of("a", "\u2028".repeat(600_000)), 3_145_728),
                        "3,600,002 code points written out, beyond the limit of the reader"));
    }
}
