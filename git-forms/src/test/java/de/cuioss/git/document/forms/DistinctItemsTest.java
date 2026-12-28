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
 * The work of the evaluator of {@code uniqueItems} ({@link DistinctItems}): it looks at each item once and compares
 * distinct items with no other item. The test counts the reads and the comparisons of test doubles and measures no
 * time; {@link UniqueItemsTest} holds the answers.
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
            throw new UnsupportedOperationException();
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
            return value;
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
    @DisplayName("GDR-FORMS-2: distinct texts are each read once and compared as texts")
    void distinctTextsAreReadOnce() {
        var reads = new AtomicInteger();
        var comparisons = new AtomicInteger();

        boolean distinct = DistinctItems.distinct(items(SimpleType.STRING, reads, comparisons));

        assertAll(
                () -> assertTrue(distinct, "no two texts are equal"),
                () -> assertEquals(ITEMS, reads.get(), "each text is read once"),
                () -> assertEquals(0, comparisons.get(), "no node is compared with another"));
    }

    @Test
    @DisplayName("GDR-FORMS-2: distinct items that are no texts are compared with no other item")
    void distinctItemsAreNotComparedPairwise() {
        var comparisons = new AtomicInteger();

        boolean distinct = DistinctItems.distinct(items(SimpleType.OBJECT, new AtomicInteger(), comparisons));

        assertAll(
                () -> assertTrue(distinct, "no two items are equal"),
                () -> assertEquals(0, comparisons.get(), "items of different hash values meet no comparison"));
    }

    @Test
    @DisplayName("GDR-FORMS-2: an item equal to an earlier one ends the check with one comparison")
    void duplicateIsFoundByOneComparison() {
        var reads = new AtomicInteger();
        var comparisons = new AtomicInteger();
        List<JsonNode> objects = items(SimpleType.OBJECT, reads, comparisons);
        objects.add(new Counting(SimpleType.OBJECT, 7, reads, comparisons));
        List<JsonNode> texts = items(SimpleType.STRING, reads, comparisons);
        texts.add(new Counting(SimpleType.STRING, 7, reads, comparisons));

        assertAll(
                () -> assertFalse(DistinctItems.distinct(objects), "the last item equals the eighth"),
                () -> assertEquals(1, comparisons.get(), "compared with the one item of its hash value"),
                () -> assertFalse(DistinctItems.distinct(texts), "the last text equals the eighth"),
                () -> assertEquals(ITEMS + 1, reads.get(), "each text is read once"));
    }
}
