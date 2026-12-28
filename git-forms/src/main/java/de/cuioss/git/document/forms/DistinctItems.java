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
 * The evaluator here collects the items in hash sets. A text is collected as its {@link String}: a set of strings
 * stays fast also for texts chosen to share one hash value, since {@link java.util.HashMap} orders such keys by their
 * comparison. Every other item is collected as its node, by {@link DataNode#equals(Object)} and
 * {@link DataNode#hashCode()}, which agree with {@code JsonNodeUtil.equals}: two nodes are equal when they have the
 * same type and, for two numbers, the same canonical form, which the library compares through {@code asInteger} and
 * {@code asNumber}; for two lists, equal items in the same order; for two objects, the same keys with equal values,
 * whatever their order. So the answer is that of the library. Lists, objects or numbers chosen to share one hash value
 * are still compared with each other.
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
     * Whether no two items of a list are equal. Each item is looked at once and collected in a hash set.
     *
     * @param items the items
     * @return whether the items are distinct
     */
    static boolean distinct(List<JsonNode> items) {
        Set<String> texts = new HashSet<>();
        Set<JsonNode> others = new HashSet<>();
        for (JsonNode item : items) {
            boolean added = item.isString() ? texts.add(item.asString()) : others.add(item);
            if (!added) {
                return false;
            }
        }
        return true;
    }
}
