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

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;


import dev.harrel.jsonschema.EvaluationContext;
import dev.harrel.jsonschema.Evaluator;
import dev.harrel.jsonschema.EvaluatorFactory;
import dev.harrel.jsonschema.JsonNode;
import dev.harrel.jsonschema.SchemaParsingContext;

/**
 * The evaluator of the keyword {@code uniqueItems}, which looks at each item once (GDR-FORMS-2).
 * <p>
 * Checked against the source of {@code dev.harrel:json-schema} 1.9.1: {@code UniqueItemsEvaluator} collects the items
 * in a hash set only for the node classes of the library ({@code JsonNode.canUseNativeEquals}); for every other class,
 * {@link DataNode} among them, it compares each item with every item before it through {@code JsonNodeUtil.equals}, so
 * a list of distinct items costs comparisons that grow with the square of its length, whatever {@code maxItems} says
 * beside it, since the validator evaluates every keyword.
 * <p>
 * The evaluator here writes each item as a text, its key, and collects the keys in a hash set. Two items have the same
 * key exactly when {@code JsonNodeUtil.equals} calls them equal: the same type and, for two integers, the same
 * {@code asInteger}; for two other numbers, the same {@code asNumber}, whose text tells the unscaled value and the
 * scale as {@link java.math.BigDecimal#equals(Object)} compares them; for two lists, equal items in the same order; for
 * two objects, the same keys with equal values, whatever their order, which the key writes sorted. A text is written
 * with its length before it, so no text can be taken for the end of a list or for another item. A set of strings stays
 * fast also for keys chosen to share one hash value, since {@link java.util.HashMap} orders such keys by their
 * comparison; items compared as nodes would be compared with each other there. The keys together are about as long as
 * the items, and each node written into a key counts against the evaluations of the check.
 * <p>
 * The evaluator is made only where the dialect makes one, so what a vocabulary turns off stays off.
 */
final class DistinctItems implements EvaluatorFactory {

    private static final String UNIQUE_ITEMS = "uniqueItems";

    @Override
    public Optional<Evaluator> create(SchemaParsingContext ctx, String fieldName, JsonNode fieldNode) {
        if (!UNIQUE_ITEMS.equals(fieldName)) {
            return Optional.empty();
        }
        // the evaluator of the library exists for a boolean only
        return ctx.getDialect().getEvaluatorFactory().create(ctx, fieldName, fieldNode)
                .map(_ -> new Distinct(fieldNode.asBoolean()));
    }

    /**
     * The keyword {@code uniqueItems}: a list satisfies {@code true} when no two of its items are equal.
     *
     * @param unique the value of the keyword
     */
    record Distinct(boolean unique) implements Evaluator {

        @Override
        public Result evaluate(EvaluationContext ctx, JsonNode node) {
            if (!unique || !node.isArray()) {
                return Result.success();
            }
            // the message is composed by SchemaValidator from the keyword
            return distinct(node.asArray()) ? Result.success() : Result.failure(UNIQUE_ITEMS);
        }
    }

    /**
     * Whether no two items of a list are equal. Each item is looked at once and collected by its key.
     *
     * @param items the items
     * @return whether the items are distinct; {@code false} also when the check has no evaluation left for a key,
     *         and the check then has the one finding of its budget
     */
    static boolean distinct(List<JsonNode> items) {
        Set<String> keys = new HashSet<>();
        for (JsonNode item : items) {
            var key = new StringBuilder();
            if (!key(item, key) || !keys.add(key.toString())) {
                return false;
            }
        }
        return true;
    }

    /**
     * Writes the key of a node: one text for all nodes {@code JsonNodeUtil.equals} calls equal, and for no other.
     * Each node written counts as an evaluation of the running check ({@link MatchBudget#evaluation()}): data built
     * in memory may hold one list in many places, and its key is as long as all of them together.
     *
     * @return whether the key is complete: {@code false} once the check has no evaluation left
     */
    private static boolean key(JsonNode node, StringBuilder key) {
        if (!MatchBudget.evaluation()) {
            return false;
        }
        return switch (node.getNodeType()) {
            case NULL -> written(key.append('n'));
            case BOOLEAN -> written(key.append(node.asBoolean() ? 't' : 'f'));
            case STRING -> written(text(node.asString(), key));
            case INTEGER -> written(key.append('i').append(node.asInteger()).append(';'));
            case NUMBER -> written(key.append('d').append(node.asNumber()).append(';'));
            case ARRAY -> {
                key.append('[');
                boolean complete = node.asArray().stream().allMatch(item -> key(item, key));
                key.append(']');
                yield complete;
            }
            case OBJECT -> {
                key.append('{');
                boolean complete = new TreeMap<>(node.asObject()).entrySet().stream()
                        .allMatch(entry -> key(entry.getValue(), text(entry.getKey(), key)));
                key.append('}');
                yield complete;
            }
        };
    }

    /** Tells that a part of a key is written. */
    private static boolean written(StringBuilder key) {
        return !key.isEmpty();
    }

    /** Writes a text with its length before it, so its content cannot end it. */
    private static StringBuilder text(String text, StringBuilder key) {
        return key.append('s').append(text.length()).append(':').append(text);
    }
}
