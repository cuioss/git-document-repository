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

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;


import de.cuioss.git.document.forms.MatchBudget.Match;
import dev.harrel.jsonschema.EvaluationContext;
import dev.harrel.jsonschema.Evaluator;
import dev.harrel.jsonschema.EvaluatorFactory;
import dev.harrel.jsonschema.JsonNode;
import dev.harrel.jsonschema.SchemaParsingContext;

/**
 * The evaluators of the keywords {@code pattern} and {@code patternProperties}, whose matches take the
 * {@link MatchBudget} of the running check.
 * <p>
 * Checked against the source of {@code dev.harrel:json-schema} 1.9.1: {@code JsonParser.createEvaluatorFactory} asks
 * this factory before that of the dialect, which leaves a keyword this one answers empty to it; {@code
 * PatternEvaluator} and {@code PatternPropertiesEvaluator} compile with {@link Pattern#compile(String)} and search with
 * {@code find()}, on a text without a limit. {@code PropertyNamesEvaluator} hands each name as a string to the schema
 * of the keyword, with the JSON Pointer of the object, so its {@code pattern} is bounded here too.
 * <p>
 * An evaluator here is made only where the dialect makes one, so what a vocabulary turns off stays off.
 */
final class BoundedPatterns implements EvaluatorFactory {

    private static final String PATTERN = "pattern";
    private static final String PATTERN_PROPERTIES = "patternProperties";

    @Override
    public Optional<Evaluator> create(SchemaParsingContext ctx, String fieldName, JsonNode fieldNode) {
        if (!PATTERN.equals(fieldName) && !PATTERN_PROPERTIES.equals(fieldName)) {
            return Optional.empty();
        }
        return ctx.getDialect().getEvaluatorFactory().create(ctx, fieldName, fieldNode)
                .map(ofLibrary -> PATTERN.equals(fieldName)
                        ? new BoundedPattern(Pattern.compile(fieldNode.asString()))
                        : new BoundedNames(fieldNode.asObject().keySet().stream().map(Pattern::compile).toList(),
                                ofLibrary));
    }

    /** The keyword {@code pattern}: a string satisfies it when the expression matches a part of it. */
    private record BoundedPattern(Pattern pattern) implements Evaluator {

        @Override
        public Result evaluate(EvaluationContext ctx, JsonNode node) {
            if (!node.isString()) {
                return Result.success();
            }
            Match match = MatchBudget.current().value(pattern, node.asString(), node.getJsonPointer());
            // the message is composed by SchemaValidator from the keyword
            return match == Match.FOUND ? Result.success() : Result.failure(PATTERN);
        }
    }

    /**
     * The keyword {@code patternProperties}: matches every name within the budget first and only then leaves the
     * evaluation to the evaluator of the library, whose matches repeat those and read no more.
     */
    private record BoundedNames(List<Pattern> patterns, Evaluator ofLibrary) implements Evaluator {

        @Override
        public Result evaluate(EvaluationContext ctx, JsonNode node) {
            return node.isObject() && !decided(node.asObject(), node.getJsonPointer())
                    ? Result.failure(PATTERN_PROPERTIES)
                    : ofLibrary.evaluate(ctx, node);
        }

        private boolean decided(Map<String, JsonNode> properties, String pointer) {
            MatchBudget budget = MatchBudget.current();
            return properties.keySet().stream().allMatch(name -> patterns.stream()
                    .noneMatch(pattern -> budget.name(pattern, name, pointer) == Match.REFUSED));
        }

        @Override
        public int getOrder() {
            return ofLibrary.getOrder();
        }
    }
}
