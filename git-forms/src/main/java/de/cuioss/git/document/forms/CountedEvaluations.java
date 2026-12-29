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
import java.util.Optional;


import dev.harrel.jsonschema.EvaluationContext;
import dev.harrel.jsonschema.Evaluator;
import dev.harrel.jsonschema.EvaluatorFactory;
import dev.harrel.jsonschema.JsonNode;
import dev.harrel.jsonschema.SchemaParsingContext;

/**
 * The evaluator factory of the validator of {@code git-forms}: every evaluator of a keyword counts against the
 * {@link MatchBudget} of the running check before it evaluates, and the keywords with an evaluator of the module
 * ({@link BoundedPatterns}, {@link DistinctItems}) get that one.
 * <p>
 * Checked against the source of {@code dev.harrel:json-schema} 1.9.1: {@code JsonParser.createEvaluatorFactory} asks
 * this factory before that of the dialect, for every keyword of every schema object, so every evaluator of a keyword
 * is one of this factory; only the evaluator of a boolean schema and of a schema object without a keyword is made by
 * {@code JsonParser} itself, and it applies no schema. {@code Schema} orders the evaluators of a schema object by
 * {@link Evaluator#getOrder()}, which the counting evaluator passes on, and {@code EvaluationContext
 * .validateAgainstSchema} reads the annotation and the error from the {@link Evaluator.Result}, which is passed on
 * unchanged, and the keyword from its own wrapper; no class of the library asks for the type of an evaluator. So a
 * check within its budget has the answers, the annotations and the order it has without the count.
 * <p>
 * An evaluation beyond the budget is not made and fails. That ends the check early without an exception, which the
 * contract of {@link Evaluator#evaluate} excludes: an evaluator that applies sub-schemas, as that of {@code items}, has
 * each further application fail at its first keyword. What such a check answers counts for nothing; whoever runs it
 * asks {@link MatchBudget#refusals()} first.
 * <p>
 * An evaluator is made only where the dialect makes one, so what a vocabulary turns off stays off.
 */
final class CountedEvaluations implements EvaluatorFactory {

    /** The message of an evaluation that is not made; no caller reads it, since the check has one finding then. */
    private static final String NOT_EVALUATED = "not evaluated";

    private final List<EvaluatorFactory> ofModule = List.of(new BoundedPatterns(), new DistinctItems());

    @Override
    public Optional<Evaluator> create(SchemaParsingContext ctx, String fieldName, JsonNode fieldNode) {
        for (EvaluatorFactory factory : ofModule) {
            Optional<Evaluator> made = factory.create(ctx, fieldName, fieldNode);
            if (made.isPresent()) {
                return made.map(Counted::new);
            }
        }
        return ctx.getDialect().getEvaluatorFactory().create(ctx, fieldName, fieldNode).map(Counted::new);
    }

    /** An evaluator that counts each of its evaluations and makes none beyond the budget. */
    private record Counted(Evaluator counted) implements Evaluator {

        @Override
        public Result evaluate(EvaluationContext ctx, JsonNode node) {
            return MatchBudget.evaluation() ? counted.evaluate(ctx, node) : Result.failure(NOT_EVALUATED);
        }

        @Override
        public int getOrder() {
            return counted.getOrder();
        }
    }
}
