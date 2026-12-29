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

import java.net.URI;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;


import org.jspecify.annotations.Nullable;

/**
 * The properties and items of a value that the schemas applied to it at one location evaluate, as JSON Schema Draft
 * 2020-12 defines them for {@code unevaluatedProperties} and {@code unevaluatedItems} (Core, section 11), so that
 * {@link SchemaValidator#required(FormSchema, Map)} applies the sub-schema of these keywords to exactly the remainder.
 * <p>
 * A property is evaluated by {@code properties}, {@code patternProperties} and {@code additionalProperties} of the schema
 * itself, and by those keywords and {@code unevaluatedProperties} of every schema applied in place to the same value
 * that the value satisfies: a sub-schema of {@code allOf}, {@code anyOf} and {@code oneOf}, {@code if} and the branch
 * {@code then} or {@code else} it selects, the schema of an entry of {@code dependentSchemas} whose property the value
 * holds, and each target of a {@code $ref} or {@code $dynamicRef} ({@link FormSchema#targets(SchemaResources, Map)}),
 * those of the dynamic scope of a {@code $dynamicRef} included. An item is evaluated likewise by {@code prefixItems}
 * (the leading items), {@code items} (all), {@code contains} (each item it matches) and {@code unevaluatedItems} of an
 * applied schema. The annotations of {@code not} are never collected. Whether a value satisfies an applied schema is
 * decided by {@code dev.harrel:json-schema} 1.9.1 with the schema without {@code required}, as
 * {@link SchemaValidator#validate(FormSchema, Map)} evaluates it, through the validator the schema prepared once
 * ({@link FormSchema#prepared()}): each sub-schema is applied by the reference to it that the preparation registered,
 * so a check registers nothing and the validator stays shared.
 * <p>
 * Whether a value satisfies a sub-schema is decided once per pair of sub-schema and value, the value taken by its
 * identity and the answer kept with the matches refused in it, so the walk of the applied
 * schemas re-validates a value at most once per sub-schema; within one location the cost grows with the square of
 * the schemas applied in place, which the in-place chain of {@link InPlaceCycles#MAX_IN_PLACE_CHAIN} schemas and the
 * nesting limit of {@link DataNode#MAX_DEPTH} levels bound. That cost is accepted.
 * <p>
 * One instance serves one check and is not shared between threads. The matches of property names and those of the
 * validator take the {@link MatchBudget} of the check, whose refusals decide its result.
 */
final class EvaluatedLocations {

    private static final String PROPERTIES = "properties";
    private static final String PATTERN_PROPERTIES = "patternProperties";
    private static final String ADDITIONAL_PROPERTIES = "additionalProperties";
    private static final String UNEVALUATED_PROPERTIES = "unevaluatedProperties";
    private static final String PREFIX_ITEMS = "prefixItems";
    private static final String ITEMS = "items";
    private static final String UNEVALUATED_ITEMS = "unevaluatedItems";
    private static final String CONTAINS = "contains";
    private static final String IF = "if";

    /** The keywords whose list of sub-schemas is applied in place. */
    private static final String ALL_OF = "allOf";

    /** The keywords whose list of sub-schemas is applied in place. */
    private static final List<String> IN_PLACE_LISTS = List.of(ALL_OF, "anyOf", "oneOf");

    private final FormSchema schema;
    private final Map<Object, Map<Object, MatchBudget.Apart<Boolean>>> satisfied = new IdentityHashMap<>();
    /** Whether the schema file holds a {@code $dynamicRef}; {@code null} until it is asked. */
    private @Nullable Boolean placed;

    /**
     * Creates the evaluation of one check.
     *
     * @param schema the schema of the kind
     */
    EvaluatedLocations(FormSchema schema) {
        this.schema = schema;
    }

    /**
     * The names of the properties of an object that a schema and the schemas it applies in place evaluate, its own
     * {@code unevaluatedProperties} excepted.
     *
     * @param keywords the schema at the location of {@code unevaluatedProperties}
     * @param object   the value at that location
     * @param pointer  the JSON Pointer of the value, for a match that is refused
     * @return the evaluated names
     */
    Set<String> properties(Map<?, ?> keywords, Map<?, ?> object, String pointer) {
        Set<String> names = new HashSet<>();
        addProperties(keywords, new Located(object, pointer), names, FormSchema.identitySet(), false);
        return names;
    }

    /**
     * The positions of the items of an array that a schema and the schemas it applies in place evaluate, its own
     * {@code unevaluatedItems} excepted.
     *
     * @param keywords the schema at the location of {@code unevaluatedItems}
     * @param array    the value at that location
     * @param pointer  the JSON Pointer of the value, for a match that is refused
     * @return the evaluated positions, from 0
     */
    Set<Integer> items(Map<?, ?> keywords, List<?> array, String pointer) {
        Set<Integer> positions = new HashSet<>();
        addItems(keywords, new Located(array, pointer), positions, FormSchema.identitySet(), false);
        return positions;
    }

    private void addProperties(Map<?, ?> keywords, Located object, Set<String> names, Set<Object> visited,
            boolean inPlace) {
        if (!visited.add(keywords)) {
            return;
        }
        Map<?, ?> named = keywords.get(PROPERTIES) instanceof Map<?, ?> properties ? properties : Map.of();
        List<Pattern> patterns = patterns(keywords);
        MatchBudget budget = MatchBudget.current();
        boolean all = keywords.containsKey(ADDITIONAL_PROPERTIES)
                || inPlace && keywords.containsKey(UNEVALUATED_PROPERTIES);
        for (Object key : ((Map<?, ?>) Objects.requireNonNull(object.value())).keySet()) {
            if (key instanceof String name && (all || named.containsKey(name)
                    || patterns.stream()
                    .anyMatch(pattern -> budget.name(pattern, name, object.pointer())
                            == MatchBudget.Match.FOUND))) {
                names.add(name);
            }
        }
        for (Map<?, ?> applied : appliedSchemas(keywords, object)) {
            addProperties(applied, object, names, visited, true);
        }
    }

    private void addItems(Map<?, ?> keywords, Located array, Set<Integer> positions, Set<Object> visited,
            boolean inPlace) {
        if (!visited.add(keywords)) {
            return;
        }
        int leading = keywords.get(PREFIX_ITEMS) instanceof List<?> prefixItems ? prefixItems.size() : 0;
        boolean all = keywords.containsKey(ITEMS) || inPlace && keywords.containsKey(UNEVALUATED_ITEMS);
        @Nullable Object contains = keywords.get(CONTAINS);
        List<?> items = (List<?>) Objects.requireNonNull(array.value());
        for (int index = 0; index < items.size(); index++) {
            if (all || index < leading || contains != null
                    && satisfies(contains, new Located(items.get(index), array.pointer() + "/" + index))) {
                positions.add(index);
            }
        }
        for (Map<?, ?> applied : appliedSchemas(keywords, array)) {
            addItems(applied, array, positions, visited, true);
        }
    }

    /**
     * The schemas a schema applies in place to a value that the value satisfies: the sub-schemas of {@code allOf},
     * {@code anyOf} and {@code oneOf}, {@code if} and the branch it selects, the schemas of {@code dependentSchemas}
     * whose property an object holds, and the targets of the references.
     */
    private List<Map<?, ?>> appliedSchemas(Map<?, ?> keywords, Located value) {
        List<Map<?, ?>> candidates = new ArrayList<>();
        for (String keyword : IN_PLACE_LISTS) {
            if (keywords.get(keyword) instanceof List<?> members) {
                members.forEach(member -> FormSchema.addSchema(candidates, member));
            }
        }
        if (keywords.containsKey(IF)) {
            @Nullable Object condition = keywords.get(IF);
            FormSchema.addSchema(candidates, condition);
            FormSchema.addSchema(candidates, keywords.get(satisfies(condition, value) ? "then" : "else"));
        }
        if (value.value() instanceof Map<?, ?> object && keywords.get("dependentSchemas") instanceof Map<?, ?> dependent) {
            dependent.forEach((name, dependentSchema) -> {
                if (object.containsKey(name)) {
                    FormSchema.addSchema(candidates, dependentSchema);
                }
            });
        }
        candidates.addAll(schema.referencedSchemas(keywords));
        return candidates.stream().filter(candidate -> satisfies(candidate, value)).toList();
    }

    /**
     * Tells whether a value satisfies a sub-schema, as the validator evaluates the schema without {@code required}: a
     * boolean schema by its value, an object schema through the reference to it that the preparation registered, which
     * the validator resolves within the registered schema.
     * <p>
     * The validator reads the value as a root, so a match it refuses is located within the value; the place of the
     * value is added here. The answer is kept by the identity of the value with those refusals, so a value that lies
     * at several places of the data is validated once and refused at each of them.
     */
    private boolean satisfies(@Nullable Object subSchema, Located value) {
        if (subSchema instanceof Boolean bool) {
            return bool;
        }
        if (!(subSchema instanceof Map<?, ?> map)) {
            return false;
        }
        SchemaValidator.Prepared prepared = schema.prepared();
        Optional<URI> applied = prepared.appliedUri(map);
        if (applied.isEmpty()) {
            return false;
        }
        Map<Object, MatchBudget.Apart<Boolean>> byValue = satisfied.computeIfAbsent(subSchema,
                _ -> new IdentityHashMap<>());
        MatchBudget budget = MatchBudget.current();
        // IdentityHashMap admits the null value as a key
        MatchBudget.@Nullable Apart<Boolean> answer = byValue.get(value.value());
        if (answer == null) {
            answer = budget.apart(
                    () -> prepared.validator().validate(applied.get(), DataNode.root(value.value())).isValid());
            byValue.put(value.value(), answer);
            imply(map, value.value(), answer.result());
        }
        budget.refuseBelow(value.pointer(), answer.refused());
        return answer.result();
    }

    /**
     * Keeps the answers that the answer of a sub-schema for a value settles, so that no validation is made for them:
     * a value that satisfies a schema satisfies each member of its {@code allOf} and the target of its {@code $ref},
     * and a value that does not satisfy a schema holding a {@code $ref} alone does not satisfy the target. A schema
     * that includes another one through {@code allOf} and {@code $ref} is so validated once, and not once more for
     * each schema it includes. The matches refused in the validation are recorded with its own answer.
     * <p>
     * Nothing is settled for a schema file that holds a {@code $dynamicRef}: its target depends on the schema
     * resources entered before it, which differ between a schema applied within another one and applied alone.
     */
    private void imply(Map<?, ?> subSchema, @Nullable Object value, boolean holds) {
        if (placed()) {
            return;
        }
        List<Map<?, ?>> settled = new ArrayList<>();
        if (holds && subSchema.get(ALL_OF) instanceof List<?> members) {
            members.forEach(member -> FormSchema.addSchema(settled, member));
        }
        if (holds || subSchema.size() == 1) {
            settled.addAll(schema.referencedSchemas(subSchema));
        }
        for (Map<?, ?> included : settled) {
            Map<Object, MatchBudget.Apart<Boolean>> byValue = satisfied.computeIfAbsent(included,
                    _ -> new IdentityHashMap<>());
            if (!byValue.containsKey(value)) {
                byValue.put(value, new MatchBudget.Apart<>(holds, List.of()));
                imply(included, value, holds);
            }
        }
    }

    /** Whether the schema file holds a {@code $dynamicRef}, so that what a schema answers depends on its place. */
    private boolean placed() {
        @Nullable Boolean known = placed;
        if (known == null) {
            known = schema.prepared().applied().keySet().stream()
                    .anyMatch(schemaObject -> schemaObject instanceof Map<?, ?> map && map.containsKey("$dynamicRef"));
            placed = known;
        }
        return known;
    }

    /**
     * A value of the data with its place.
     *
     * @param value   the value
     * @param pointer its JSON Pointer from the root of the data
     */
    private record Located(@Nullable Object value, String pointer) {
    }

    /**
     * The patterns of {@code patternProperties}, compiled as the validator compiles them; a pattern that does not
     * compile is left out, though {@link FormSchema#parse(String, byte[])} already refuses such a schema
     * ({@code SchemaChecks}), so none reaches this method.
     */
    static List<Pattern> patterns(Map<?, ?> keywords) {
        List<Pattern> patterns = new ArrayList<>();
        if (keywords.get(PATTERN_PROPERTIES) instanceof Map<?, ?> byPattern) {
            for (Object pattern : byPattern.keySet()) {
                try {
                    patterns.add(Pattern.compile((String) pattern));
                } catch (PatternSyntaxException _) {
                    // left out; the pattern is part of the schema and is not quoted
                }
            }
        }
        return patterns;
    }
}
