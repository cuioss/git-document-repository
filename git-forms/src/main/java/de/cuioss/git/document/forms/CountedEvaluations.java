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

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;


import dev.harrel.jsonschema.EvaluationContext;
import dev.harrel.jsonschema.Evaluator;
import dev.harrel.jsonschema.EvaluatorFactory;
import dev.harrel.jsonschema.JsonNode;
import dev.harrel.jsonschema.SchemaParsingContext;
import org.jspecify.annotations.Nullable;

/**
 * The evaluator factory of the validator of {@code git-forms}: every evaluator of a keyword asks the
 * {@link MatchBudget} of the running check before it evaluates, under a number of its own, and the keywords with an
 * evaluator of the module ({@link BoundedPatterns}, {@link DistinctItems}) get that one.
 * <p>
 * Checked against the source of {@code dev.harrel:json-schema} 1.9.1: {@code JsonParser.createEvaluatorFactory} asks
 * this factory before that of the dialect, for every keyword of every schema object, so every evaluator of a keyword
 * is one of this factory. {@code Schema} orders the evaluators of a schema object by {@link Evaluator#getOrder()},
 * which the counting evaluator passes on, and {@code EvaluationContext.validateAgainstSchema} reads the annotation and
 * the error from the {@link Evaluator.Result}, which is passed on unchanged, and the keyword from its own wrapper; no
 * class of the library asks for the type of an evaluator. So a check within its budget has the answers, the
 * annotations and the order it has without the count.
 * <p>
 * The evaluator of a boolean schema and of a schema object none of whose keywords has an evaluator is made by
 * {@code JsonParser} itself ({@code parseBoolean}, {@code parseEvaluators}), past every factory, and a schema that is
 * {@code false} records an error each time it is applied: {@code additionalProperties: false} one for each property.
 * So the schema is registered with a mark in each of its schemas ({@link #marked(Map, Set)}): the keyword
 * {@value #APPLIED}, whose evaluator here answers as the boolean schema does and counts as every other. Where a
 * schema object has another evaluator, the mark has none and changes nothing.
 * <p>
 * An evaluation beyond the budget is not made and fails. That ends the check early without an exception, which the
 * contract of {@link Evaluator#evaluate} excludes: an evaluator that applies sub-schemas, as that of {@code items}, has
 * each further application fail at its first keyword. What such a check answers counts for nothing; whoever runs it
 * asks {@link MatchBudget#refusals()} first.
 * <p>
 * An evaluator of a keyword of the dialect is made only where the dialect makes one, so what a vocabulary turns off
 * stays off. One instance serves the one validator it is given to, whose schemas are parsed under the lock of the
 * library.
 */
final class CountedEvaluations implements EvaluatorFactory {

    /**
     * The keyword that marks a schema in the registered copy of a schema file. It starts with the prefix of the
     * module, so no schema file holds it: {@code SchemaChecks} refuses an unknown keyword of that prefix.
     */
    static final String APPLIED = "gdr-applied";

    /** The message of an evaluation that is not made; no caller reads it, since the check has one finding then. */
    private static final String NOT_EVALUATED = "not evaluated";

    /** The message of a schema that is false; {@link SchemaValidator} composes its own from the keyword. */
    private static final String FALSE = "false";

    private static final String PROPERTY_NAMES = "propertyNames";

    private final List<EvaluatorFactory> ofModule = List.of(new BoundedPatterns(), new DistinctItems(this::next));

    /** The number of the next evaluator. */
    private int numbered;

    private int next() {
        return numbered++;
    }

    @Override
    public Optional<Evaluator> create(SchemaParsingContext ctx, String fieldName, JsonNode fieldNode) {
        if (APPLIED.equals(fieldName)) {
            return alone(ctx) ? Optional.of(new Applied(next(), !fieldNode.isBoolean() || fieldNode.asBoolean()))
                    : Optional.empty();
        }
        return ofKeyword(ctx, fieldName, fieldNode)
                .map(evaluator -> new Counted(evaluator, next(), PROPERTY_NAMES.equals(fieldName)));
    }

    /** The evaluator of a keyword, of the module or of the dialect, not yet counted. */
    private Optional<Evaluator> ofKeyword(SchemaParsingContext ctx, String fieldName, JsonNode fieldNode) {
        for (EvaluatorFactory factory : ofModule) {
            Optional<Evaluator> made = factory.create(ctx, fieldName, fieldNode);
            if (made.isPresent()) {
                return made;
            }
        }
        return ctx.getDialect().getEvaluatorFactory().create(ctx, fieldName, fieldNode);
    }

    /** Whether no other keyword of the schema object has an evaluator, so that the mark is its only one. */
    private boolean alone(SchemaParsingContext ctx) {
        return ctx.getCurrentSchemaObject().entrySet().stream()
                .noneMatch(keyword -> !APPLIED.equals(keyword.getKey())
                        && ofKeyword(ctx, keyword.getKey(), keyword.getValue()).isPresent());
    }

    /**
     * A copy of a schema file in which every schema carries the mark {@value #APPLIED}: a schema object as its last
     * keyword, with the value {@code true}, and a boolean schema as an object that holds the mark alone, with the
     * boolean as its value. Every other value is copied as it is, so each place of the file keeps its JSON Pointer.
     * <p>
     * A boolean is a schema where it stands under a keyword that holds sub-schemas ({@link FormSchema#SCHEMA_VALUES},
     * {@link FormSchema#SCHEMA_LISTS}, {@link FormSchema#SCHEMA_MAPS}) of a schema object; one elsewhere, as a value
     * of {@code const} or {@code default}, is none.
     *
     * @param schema  the schema file, as registered with the validator
     * @param schemas the JSON Pointers of its schema objects ({@link SchemaResources#schemaObjects()})
     * @return the copy
     */
    static Map<String, @Nullable Object> marked(Map<String, @Nullable Object> schema, Set<String> schemas) {
        return markedObject(schema, "", schemas);
    }

    private static Map<String, @Nullable Object> markedObject(Map<?, ?> object, String pointer, Set<String> schemas) {
        boolean isSchema = schemas.contains(pointer);
        Map<String, @Nullable Object> copy = new LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : object.entrySet()) {
            String key = (String) entry.getKey();
            String at = pointer + "/" + JsonNode.encodeJsonPointer(key);
            copy.put(key, isSchema ? markedBelow(key, entry.getValue(), at, schemas)
                    : markedValue(entry.getValue(), at, schemas));
        }
        if (isSchema) {
            copy.put(APPLIED, Boolean.TRUE);
        }
        return copy;
    }

    /** The copy of the value of a keyword of a schema object: a boolean in the place of a sub-schema is marked. */
    private static @Nullable Object markedBelow(String keyword, @Nullable Object value, String pointer,
            Set<String> schemas) {
        if (FormSchema.SCHEMA_VALUES.contains(keyword)) {
            return markedSchema(value, pointer, schemas);
        }
        if (FormSchema.SCHEMA_LISTS.contains(keyword) && value instanceof List<?> list) {
            List<@Nullable Object> copy = new ArrayList<>(list.size());
            for (int index = 0; index < list.size(); index++) {
                copy.add(markedSchema(list.get(index), pointer + "/" + index, schemas));
            }
            return copy;
        }
        if (FormSchema.SCHEMA_MAPS.contains(keyword) && value instanceof Map<?, ?> named) {
            Map<String, @Nullable Object> copy = new LinkedHashMap<>();
            for (Map.Entry<?, ?> entry : named.entrySet()) {
                String key = (String) entry.getKey();
                copy.put(key, markedSchema(entry.getValue(), pointer + "/" + JsonNode.encodeJsonPointer(key), schemas));
            }
            return copy;
        }
        return markedValue(value, pointer, schemas);
    }

    private static @Nullable Object markedSchema(@Nullable Object value, String pointer, Set<String> schemas) {
        if (value instanceof Boolean bool) {
            Map<String, @Nullable Object> marked = new LinkedHashMap<>();
            marked.put(APPLIED, bool);
            return marked;
        }
        return markedValue(value, pointer, schemas);
    }

    private static @Nullable Object markedValue(@Nullable Object value, String pointer, Set<String> schemas) {
        if (value instanceof Map<?, ?> map) {
            return markedObject(map, pointer, schemas);
        }
        if (value instanceof List<?> list) {
            List<@Nullable Object> copy = new ArrayList<>(list.size());
            for (int index = 0; index < list.size(); index++) {
                copy.add(markedValue(list.get(index), pointer + "/" + index, schemas));
            }
            return copy;
        }
        return value;
    }

    /**
     * An evaluator that asks the budget before each of its evaluations and makes none beyond it.
     *
     * @param counted the evaluator of the keyword
     * @param keyword its number
     * @param names   whether the keyword hands the names of an object to a schema, as {@code propertyNames} does
     */
    private record Counted(Evaluator counted, int keyword, boolean names) implements Evaluator {

        @Override
        public Result evaluate(EvaluationContext ctx, JsonNode node) {
            if (!MatchBudget.evaluation(keyword, node)) {
                return Result.failure(NOT_EVALUATED);
            }
            return names ? MatchBudget.names(node, () -> counted.evaluate(ctx, node)) : counted.evaluate(ctx, node);
        }

        @Override
        public int getOrder() {
            return counted.getOrder();
        }
    }

    /**
     * The evaluator of a schema that has no other one: it answers as the boolean schema, and counts.
     *
     * @param keyword   its number
     * @param satisfied the answer: {@code false} for the schema {@code false}, {@code true} for {@code true} and for a
     *                  schema object without a keyword that has an evaluator
     */
    private record Applied(int keyword, boolean satisfied) implements Evaluator {

        @Override
        public Result evaluate(EvaluationContext ctx, JsonNode node) {
            if (!MatchBudget.evaluation(keyword, node)) {
                return Result.failure(NOT_EVALUATED);
            }
            return satisfied ? Result.success() : Result.failure(FALSE);
        }
    }
}
