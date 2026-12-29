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

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.IntSupplier;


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
 * two objects, the same keys with equal values, whatever their order, which the key writes sorted. A text and a number
 * are written as a number that stands for them in this list, the same for equal values, so no text can be taken for the
 * end of a list or for another item, and a key is no longer for a long text. A set of strings stays
 * fast also for keys chosen to share one hash value, since {@link java.util.HashMap} orders such keys by their
 * comparison; items compared as nodes would be compared with each other there. A key has a few characters for each node
 * of its item, and each node written into a key counts against the evaluations of the check.
 * <p>
 * The evaluator is made only where the dialect makes one, so what a vocabulary turns off stays off.
 */
final class DistinctItems implements EvaluatorFactory {

    private static final String UNIQUE_ITEMS = "uniqueItems";

    private final IntSupplier keywords;

    /**
     * Creates the factory.
     *
     * @param keywords gives each evaluator its number, by which the budget tells its looks at a node apart
     */
    DistinctItems(IntSupplier keywords) {
        this.keywords = keywords;
    }

    @Override
    public Optional<Evaluator> create(SchemaParsingContext ctx, String fieldName, JsonNode fieldNode) {
        if (!UNIQUE_ITEMS.equals(fieldName)) {
            return Optional.empty();
        }
        // the evaluator of the library exists for a boolean only
        return ctx.getDialect().getEvaluatorFactory().create(ctx, fieldName, fieldNode)
                .map(_ -> new Distinct(fieldNode.asBoolean(), keywords.getAsInt()));
    }

    /**
     * The keyword {@code uniqueItems}: a list satisfies {@code true} when no two of its items are equal.
     *
     * @param unique  the value of the keyword
     * @param keyword the number its looks at the nodes of a list count under
     */
    record Distinct(boolean unique, int keyword) implements Evaluator {

        @Override
        public Result evaluate(EvaluationContext ctx, JsonNode node) {
            if (!unique || !node.isArray()) {
                return Result.success();
            }
            // the message is composed by SchemaValidator from the keyword
            return distinct(node.asArray(), keyword) ? Result.success() : Result.failure(UNIQUE_ITEMS);
        }
    }

    /**
     * Whether no two items of a list are equal. Each item is looked at once and collected by its key.
     *
     * @param items   the items
     * @param keyword the number the looks at the nodes count under
     * @return whether the items are distinct; {@code false} also when the check has no evaluation left for a key,
     *         and the check then has the one finding of its budget
     */
    static boolean distinct(List<JsonNode> items, int keyword) {
        Set<String> keys = new HashSet<>();
        Map<Object, Integer> names = new HashMap<>();
        for (JsonNode item : items) {
            var key = new StringBuilder();
            if (!key(item, key, names, keyword) || !keys.add(key.toString())) {
                return false;
            }
        }
        return true;
    }

    /**
     * Writes the key of a node: one text for all nodes {@code JsonNodeUtil.equals} calls equal, and for no other.
     * Each node written is an evaluation of the running check ({@link MatchBudget#evaluation(int, JsonNode, boolean)}),
     * which counts when the node was written before: data built in memory may hold one list in many places, and its
     * key has a part for each of them. A text and a number are
     * written as their number in {@code names}, so a key grows with the nodes and not with the length of a text held
     * in many places.
     *
     * @param names   the texts and numbers of the list, each with the number that stands for it in a key
     * @param keyword the number the looks at the nodes count under
     * @return whether the key is complete: {@code false} once the check has no evaluation left
     */
    private static boolean key(JsonNode node, StringBuilder key, Map<Object, Integer> names, int keyword) {
        if (!MatchBudget.evaluation(keyword, node, false)) {
            return false;
        }
        boolean complete = true;
        switch (node.getNodeType()) {
            case NULL -> key.append('n');
            case BOOLEAN -> key.append(node.asBoolean() ? 't' : 'f');
            case STRING -> named('s', node.asString(), key, names);
            case INTEGER -> named('i', node.asInteger(), key, names);
            case NUMBER -> named('d', node.asNumber(), key, names);
            case ARRAY -> {
                key.append('[');
                complete = node.asArray().stream().allMatch(item -> key(item, key, names, keyword));
                key.append(']');
            }
            case OBJECT -> {
                key.append('{');
                complete = new TreeMap<>(node.asObject()).entrySet().stream()
                        .allMatch(entry -> key(entry.getValue(), named('s', entry.getKey(), key, names), names, keyword));
                key.append('}');
            }
        }
        return complete;
    }

    /**
     * Writes a text or a number as its type and the number that stands for it: the same number for equal values, and
     * a new one for a value not seen in this list. A text, a {@link java.math.BigInteger} and a
     * {@link java.math.BigDecimal} are never equal to each other, so one map numbers them all.
     */
    private static StringBuilder named(char type, Object value, StringBuilder key, Map<Object, Integer> names) {
        return key.append(type).append(names.computeIfAbsent(value, _ -> names.size())).append(';');
    }
}
