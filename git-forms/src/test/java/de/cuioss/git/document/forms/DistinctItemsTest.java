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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;


import dev.harrel.jsonschema.JsonNode;
import dev.harrel.jsonschema.SimpleType;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The work of the evaluator of {@code uniqueItems} ({@link DistinctItems}): it reads each item once and compares no
 * item with another, also when every item has the same hash value. The test counts the reads and the comparisons of
 * test doubles and measures no time; {@link UniqueItemsTest} holds the answers.
 */
@DisplayName("The work of uniqueItems (GDR-FORMS-2)")
class DistinctItemsTest {

    /** The number of items: comparing each with every item before it would take 1,999,000 comparisons. */
    private static final int ITEMS = 2_000;

    /** A node that counts how often it is read as a text and how often it is compared with another node. */
    private static final class Counting implements JsonNode {

        private final SimpleType type;
        private final int value;
        private final AtomicInteger reads;
        private final AtomicInteger comparisons;

        Counting(SimpleType type, int value, AtomicInteger reads, AtomicInteger comparisons) {
            this.type = type;
            this.value = value;
            this.reads = reads;
            this.comparisons = comparisons;
        }

        @Override
        public String getJsonPointer() {
            return "/" + value;
        }

        @Override
        public SimpleType getNodeType() {
            return type;
        }

        @Override
        public boolean asBoolean() {
            throw new UnsupportedOperationException();
        }

        @Override
        public String asString() {
            reads.incrementAndGet();
            return "text " + value;
        }

        @Override
        public BigInteger asInteger() {
            reads.incrementAndGet();
            return BigInteger.valueOf(value);
        }

        @Override
        public BigDecimal asNumber() {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<JsonNode> asArray() {
            throw new UnsupportedOperationException();
        }

        @Override
        public Map<String, JsonNode> asObject() {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean equals(@Nullable Object other) {
            comparisons.incrementAndGet();
            return other instanceof Counting node && node.type == type && node.value == value;
        }

        @Override
        public int hashCode() {
            // every node shares one hash value: a set of nodes would compare each with every node before it
            return 0;
        }
    }

    private static List<JsonNode> items(SimpleType type, AtomicInteger reads, AtomicInteger comparisons) {
        List<JsonNode> items = new ArrayList<>();
        for (int index = 0; index < ITEMS; index++) {
            items.add(new Counting(type, index, reads, comparisons));
        }
        return items;
    }

    @Test
    @DisplayName("GDR-FORMS-2: distinct texts are each read once and no node is compared with another")
    void distinctTextsAreReadOnce() {
        var reads = new AtomicInteger();
        var comparisons = new AtomicInteger();

        boolean distinct = DistinctItems.distinct(items(SimpleType.STRING, reads, comparisons), 0);

        assertAll(
                () -> assertTrue(distinct, "no two texts are equal"),
                () -> assertEquals(ITEMS, reads.get(), "each text is read once"),
                () -> assertEquals(0, comparisons.get(), "no node is compared with another"));
    }

    @Test
    @DisplayName("GDR-FORMS-2: distinct numbers of one hash value are each read once and compared with no other")
    void distinctItemsOfOneHashValueAreNotCompared() {
        var reads = new AtomicInteger();
        var comparisons = new AtomicInteger();

        boolean distinct = DistinctItems.distinct(items(SimpleType.INTEGER, reads, comparisons), 0);

        assertAll(
                () -> assertTrue(distinct, "no two numbers are equal"),
                () -> assertEquals(ITEMS, reads.get(), "each number is read once"),
                () -> assertEquals(0, comparisons.get(), "no node is compared with another"));
    }

    @Test
    @DisplayName("GDR-FORMS-2: an item equal to an earlier one is found after one read of each item")
    void duplicateIsFound() {
        var reads = new AtomicInteger();
        var comparisons = new AtomicInteger();
        List<JsonNode> numbers = items(SimpleType.INTEGER, reads, comparisons);
        numbers.add(new Counting(SimpleType.INTEGER, 7, reads, comparisons));

        boolean distinct = DistinctItems.distinct(numbers, 0);

        assertAll(
                () -> assertFalse(distinct, "the last number equals the eighth"),
                () -> assertEquals(ITEMS + 1, reads.get(), "each number is read once"),
                () -> assertEquals(0, comparisons.get(), "no node is compared with another"));
    }

    @Test
    @DisplayName("GDR-FORMS-2: a text is never taken for another item or for the end of a list")
    void keysDoNotMeet() {
        List<List<@Nullable Object>> distinct = List.of(
                List.of("1", 1),
                List.of("i1;", 1),
                List.of(List.of("a", "b"), List.of("as1:b")),
                List.of(List.of("a]", "b"), List.of("a", "]b")),
                List.of(List.of(List.of(1), 2), List.of(List.of(1, 2))),
                List.of(Map.of("a", "b"), Map.of("as1:b", "")),
                List.of("", List.of(), Map.of()),
                List.of(1, new BigDecimal("1.5"), "1", "1.5"),
                List.of(Map.of("a", 1), Map.of("a", "a"), List.of("a", 1)));

        assertAll(distinct.stream().map(items -> () -> assertTrue(
                DistinctItems.distinct(DataNode.root(items).asArray(), 0), "distinct: " + items)));
    }
}
