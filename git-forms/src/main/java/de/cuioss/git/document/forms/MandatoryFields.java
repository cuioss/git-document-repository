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

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;


import dev.harrel.jsonschema.JsonNode;
import org.jspecify.annotations.Nullable;

/**
 * The check of the keyword {@code required} of {@link SchemaValidator#required(FormSchema, Map)}: collects the JSON
 * Pointers of the missing mandatory fields of the data, walking the schema and every schema it references within the
 * file, and applying the sub-schemas of {@code unevaluatedProperties} and {@code unevaluatedItems} to the properties and
 * items {@link EvaluatedLocations} leaves unevaluated. One instance serves one check.
 * <p>
 * A schema is walked once per value: the sub-schemas applied to a mapping or a list are kept for its place in the data,
 * whatever schema leads there. Two branches of {@code allOf} that describe the same children would otherwise each walk
 * the schema of a child again, and the walks would double with every level of the data. The missing fields and their
 * order are those of the first walk of each schema, so they do not depend on it. A schema applied to a mapping or a
 * list it was applied to at another place before, as in data built in memory that holds one list at many places, is
 * an evaluation made again and counts against those of the check ({@link MatchBudget#repeated()}), as does every
 * schema applied below it, to its empty values too; the first one is
 * free, so the walk and what it keeps grow with the schemas applied to the data, schema times data, and no faster.
 * <p>
 * The walk runs over an explicit stack, in the order a recursive walk would take: a value nested
 * {@value DataNode#MAX_DEPTH} levels deep under a chain of {@value InPlaceCycles#MAX_IN_PLACE_CHAIN} schemas applied to
 * each value reaches the product of both, which the thread stack could not hold, so the check ends in a result there.
 */
final class MandatoryFields {

    private final FormSchema schema;
    private final EvaluatedLocations evaluated;
    private final Set<String> missing = new LinkedHashSet<>();
    /**
     * The sub-schemas already applied to each mapping and list of the data, by its JSON Pointer and compared by
     * identity: one set for a value, whatever schema leads to it, so that a schema two branches apply to the same
     * value is walked once.
     */
    private final Map<String, Set<Object>> entered = new HashMap<>();
    /** The sub-schemas already applied to each mapping and list that is not empty, both compared by identity. */
    private final Map<Object, Set<Object>> applied = new IdentityHashMap<>();

    private MandatoryFields(FormSchema schema) {
        this.schema = schema;
        this.evaluated = new EvaluatedLocations(schema);
    }

    /**
     * Collects the missing mandatory fields of the data.
     *
     * @param schema the schema of the kind
     * @param data   the data of the document
     * @return the JSON Pointers of the missing fields, in the order found, each once
     */
    static List<String> missing(FormSchema schema, Map<String, ?> data) {
        var fields = new MandatoryFields(schema);
        fields.walk(new Call(schema.schema(), data, ""));
        return List.copyOf(fields.missing);
    }

    /** Applies the calls depth-first, each call's own calls before the calls after it. */
    private void walk(Call first) {
        Deque<Call> pending = new ArrayDeque<>();
        pending.push(first);
        MatchBudget budget = MatchBudget.current();
        // a check beyond its evaluations has that one finding: nothing found after it counts
        while (!pending.isEmpty() && !budget.spent()) {
            List<Call> next = collect(pending.pop());
            for (int index = next.size() - 1; index >= 0; index--) {
                pending.push(next.get(index));
            }
        }
    }

    /**
     * Collects the missing fields of a value by one of its sub-schemas, returning the sub-schemas still to apply, in
     * order.
     */
    private List<Call> collect(Call call) {
        List<Call> next = new ArrayList<>();
        @Nullable Object data = call.data();
        String pointer = call.pointer();
        // a scalar has no field: no schema is walked for it
        if (!(call.subSchema() instanceof Map<?, ?> keywords) || !(data instanceof Map<?, ?> || data instanceof List<?>)
                || !entered.computeIfAbsent(pointer, _ -> FormSchema.identitySet()).add(keywords)) {
            return next;
        }
        // a value met at a further place is walked there too, and that walk is an evaluation made again
        boolean again = call.again() || !first(keywords, data);
        if (again && !MatchBudget.repeated()) {
            return next;
        }
        if (data instanceof Map<?, ?> object) {
            collectRequired(keywords, object, pointer);
            collectProperties(keywords, object, pointer, next);
            collectDependentSchemas(keywords, object, pointer, next);
            collectUnevaluatedProperties(keywords, object, pointer, next);
        }
        if (data instanceof List<?> items) {
            collectItems(keywords, items, pointer, next);
            collectUnevaluatedItems(keywords, items, pointer, next);
        }
        if (keywords.get("allOf") instanceof List<?> all) {
            for (Object member : all) {
                next.add(new Call(member, data, pointer));
            }
        }
        for (Map<?, ?> target : schema.referencedSchemas(keywords)) {
            next.add(new Call(target, data, pointer));
        }
        return again ? next.stream().map(Call::metAgain).toList() : next;
    }

    /**
     * Whether a schema is applied to a value for the first time; an empty mapping or list has no identity that tells,
     * since the empty collections of the JDK are one object each. An empty value is met again where the value that
     * holds it is ({@link Call#again()}).
     */
    private boolean first(Map<?, ?> keywords, Object data) {
        boolean empty = data instanceof Map<?, ?> map ? map.isEmpty() : ((List<?>) data).isEmpty();
        return empty || applied.computeIfAbsent(data, _ -> FormSchema.identitySet()).add(keywords);
    }

    private static String child(String pointer, String key) {
        return pointer + "/" + JsonNode.encodeJsonPointer(key);
    }

    /** The names of the keyword {@code required} of a schema that the object does not hold. */
    private void collectRequired(Map<?, ?> keywords, Map<?, ?> object, String pointer) {
        if (keywords.get("required") instanceof List<?> names) {
            for (Object name : names) {
                if (name instanceof String key && !object.containsKey(key)) {
                    missing.add(child(pointer, key));
                }
            }
        }
    }

    /**
     * The missing fields within the properties the object holds: by the sub-schema of {@code properties} that names the
     * property, of every pattern of {@code patternProperties} that matches its name, and of
     * {@code additionalProperties} when neither selects it.
     */
    private static void collectProperties(Map<?, ?> keywords, Map<?, ?> object, String pointer, List<Call> next) {
        Map<?, ?> properties = keywords.get("properties") instanceof Map<?, ?> named ? named : Map.of();
        for (Map.Entry<?, ?> property : properties.entrySet()) {
            String key = (String) property.getKey();
            if (object.containsKey(key)) {
                next.add(new Call(property.getValue(), object.get(key), child(pointer, key)));
            }
        }
        Map<?, ?> byPattern = keywords.get("patternProperties") instanceof Map<?, ?> map ? map : Map.of();
        List<Pattern> patterns = EvaluatedLocations.patterns(keywords);
        MatchBudget budget = MatchBudget.current();
        @Nullable Object additional = keywords.get("additionalProperties");
        for (Map.Entry<?, ?> property : object.entrySet()) {
            if (!(property.getKey() instanceof String key)) {
                continue;
            }
            boolean selected = properties.containsKey(key);
            for (Pattern pattern : patterns) {
                if (budget.name(pattern, key, pointer) == MatchBudget.Match.FOUND) {
                    selected = true;
                    next.add(new Call(byPattern.get(pattern.pattern()), property.getValue(), child(pointer, key)));
                }
            }
            if (!selected) {
                next.add(new Call(additional, property.getValue(), child(pointer, key)));
            }
        }
    }

    /**
     * The missing fields of the object by the schema of every entry of {@code dependentSchemas} whose property the
     * object holds; the schema applies to the object itself.
     */
    private static void collectDependentSchemas(Map<?, ?> keywords, Map<?, ?> object, String pointer,
            List<Call> next) {
        if (keywords.get("dependentSchemas") instanceof Map<?, ?> dependent) {
            for (Map.Entry<?, ?> entry : dependent.entrySet()) {
                if (object.containsKey(entry.getKey())) {
                    next.add(new Call(entry.getValue(), object, pointer));
                }
            }
        }
    }

    /**
     * The missing fields within the properties of the object that the schema leaves unevaluated, by the sub-schema of
     * {@code unevaluatedProperties}; the evaluation is computed only when that sub-schema holds {@code required}.
     */
    private void collectUnevaluatedProperties(Map<?, ?> keywords, Map<?, ?> object, String pointer, List<Call> next) {
        if (!(keywords.get("unevaluatedProperties") instanceof Map<?, ?> rest) || !schema.holdsRequired(rest)) {
            return;
        }
        Set<String> evaluatedNames = evaluated.properties(keywords, object, pointer);
        for (Map.Entry<?, ?> property : object.entrySet()) {
            if (property.getKey() instanceof String key && !evaluatedNames.contains(key)) {
                next.add(new Call(rest, property.getValue(), child(pointer, key)));
            }
        }
    }

    /**
     * The missing fields within the items of an array, by {@link FormSchema#byPosition(List, Object, int)}: the entry of
     * {@code prefixItems} for a leading item, {@code items} for every item after them.
     */
    private static void collectItems(Map<?, ?> keywords, List<?> items, String pointer, List<Call> next) {
        List<?> prefixItems = keywords.get("prefixItems") instanceof List<?> leading ? leading : List.of();
        @Nullable Object rest = keywords.get("items");
        for (int index = 0; index < items.size(); index++) {
            @Nullable Object subSchema = FormSchema.byPosition(prefixItems, rest, index);
            if (subSchema instanceof Map<?, ?>) {
                next.add(new Call(subSchema, items.get(index), pointer + "/" + index));
            }
        }
    }

    /**
     * The missing fields within the items of the array that the schema leaves unevaluated, by the sub-schema of
     * {@code unevaluatedItems}; the evaluation is computed only when that sub-schema holds {@code required}.
     */
    private void collectUnevaluatedItems(Map<?, ?> keywords, List<?> items, String pointer, List<Call> next) {
        if (!(keywords.get("unevaluatedItems") instanceof Map<?, ?> rest) || !schema.holdsRequired(rest)) {
            return;
        }
        Set<Integer> evaluatedPositions = evaluated.items(keywords, items, pointer);
        for (int index = 0; index < items.size(); index++) {
            if (!evaluatedPositions.contains(index)) {
                next.add(new Call(rest, items.get(index), pointer + "/" + index));
            }
        }
    }

    /**
     * One application of a sub-schema to a value.
     *
     * @param subSchema the sub-schema
     * @param data      the value
     * @param pointer   the JSON Pointer of the value from the root of the data, which names its place: every
     *                  application to that place shares the set of the sub-schemas applied there
     */
    /**
     * A schema to apply to a value.
     *
     * @param subSchema the schema
     * @param data      the value
     * @param pointer   the place of the value
     * @param again     whether the call comes from a schema applied to a value it was applied to before, so that this
     *                  schema was applied to this value before too
     */
    private record Call(@Nullable Object subSchema, @Nullable Object data, String pointer, boolean again) {

        Call(@Nullable Object subSchema, @Nullable Object data, String pointer) {
            this(subSchema, data, pointer, false);
        }

        Call metAgain() {
            return new Call(subSchema, data, pointer, true);
        }
    }
}
