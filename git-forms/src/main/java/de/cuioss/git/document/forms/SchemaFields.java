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
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;


import dev.harrel.jsonschema.JsonNode;
import org.jspecify.annotations.Nullable;

/**
 * The fields a schema marks, found from the structure of the schema and the data, without a validation
 * (GDR-FORMS-21, GDR-FORMS-11): the fields marked as personal data with {@value FormSchema#PERSONAL} and the tag
 * fields, declared with the format {@value LinkFields#TAG_FORMAT}. The data may violate the schema: a document that
 * no longer matches its schema is read like every other.
 * <p>
 * The walk descends from the root of the data and applies to every value the schemas the structure assigns to it:
 * <ul>
 * <li>to a property the entry of {@code properties} that names it, every matching entry of {@code patternProperties},
 * and {@code additionalProperties} when neither selects it; to an item its entry of {@code prefixItems} or
 * {@code items}, and {@code contains};</li>
 * <li>to the value itself every schema of {@code allOf}, {@code anyOf} and {@code oneOf}, {@code if}, {@code then} and
 * {@code else}, every schema of {@code dependentSchemas}, and the target of every reference;</li>
 * <li>{@code unevaluatedProperties} and {@code unevaluatedItems} to a property or an item that neither the schema
 * itself nor a schema it applies for certain selects, through {@code allOf} or a reference that can select one schema
 * only.</li>
 * </ul>
 * <p>
 * Where only a validation tells whether a schema applies, a branch of {@code anyOf} or {@code oneOf}, a conditional, a
 * dependent schema or {@code contains}, the schema counts as applied: a value is counted rather than left out.
 * {@code not}, {@code propertyNames}, {@code contentSchema} and {@code additionalItems} describe no field of the data
 * and are not followed, and neither is {@code unevaluatedProperties} or {@code unevaluatedItems} of
 * a schema that leaves no property or no item to it, since it, or a schema it applies for certain, has
 * {@code additionalProperties} or {@code items}, or such a schema has the same keyword; {@link SchemaChecks} refuses a
 * mark that only they reach.
 * <p>
 * A property name that is too long or too costly to match against a key of {@code patternProperties}
 * ({@link MatchBudget}) may match or not, so both count: the schema of the pattern, and those of
 * {@code additionalProperties} and {@code unevaluatedProperties} for the other names. A mark in either makes the value
 * personal data.
 * <p>
 * A location is named by a JSON Pointer that holds declared names and positions only. A key that neither {@code
 * properties} nor {@code required} of an applied schema names, one of a free-form map for example, is data of the
 * document and may itself name a person: the pointer then ends at the object that holds the key. For the same reason
 * such a key counts as a value where a mark covers it, below a marked object or under a marked schema of
 * {@code additionalProperties}, {@code patternProperties} or {@code unevaluatedProperties}: emptying its value leaves
 * the key in the file, so the field is found until the key is removed.
 */
final class SchemaFields {

    private static final String PROPERTIES = "properties";
    private static final String TYPE = "type";
    private static final String OBJECT = "object";
    private static final String PATTERN_PROPERTIES = "patternProperties";
    private static final String ADDITIONAL_PROPERTIES = "additionalProperties";
    private static final String UNEVALUATED_PROPERTIES = "unevaluatedProperties";
    private static final String PREFIX_ITEMS = "prefixItems";
    private static final String ITEMS = "items";
    private static final String CONTAINS = "contains";
    private static final String UNEVALUATED_ITEMS = "unevaluatedItems";
    private static final String ALL_OF = "allOf";

    /** The keywords whose sub-schemas count as applied to the same value; the references are added separately. */
    private static final List<String> IN_PLACE = List.of(ALL_OF, "anyOf", "oneOf", "if", "then", "else",
            "dependentSchemas");

    /** The keywords whose sub-schemas count as applied to a property or an item of the value. */
    private static final List<String> DESCENDING = List.of(PROPERTIES, PATTERN_PROPERTIES, ADDITIONAL_PROPERTIES,
            UNEVALUATED_PROPERTIES, PREFIX_ITEMS, ITEMS, CONTAINS, UNEVALUATED_ITEMS);

    private final SchemaResources resources;

    /**
     * Creates the lookup of a schema file.
     *
     * @param resources the resources of the file, against which references are resolved
     */
    SchemaFields(SchemaResources resources) {
        this.resources = resources;
    }

    /**
     * What the walk of one document finds.
     *
     * @param personal the location of every field marked as personal data that holds a value, each once, in the order
     *                 of the data
     * @param tags     the texts of the tag fields that are not marked as personal data, in the order of the data
     */
    record Found(List<String> personal, List<String> tags) {
    }

    /**
     * Finds the marked fields and the tags of a document.
     *
     * @param root the root of the schema file
     * @param data the data without the reserved block, nested at most {@value DataNode#MAX_DEPTH} levels deep, which
     *             bounds the recursion
     * @return the fields found
     */
    Found find(Map<?, ?> root, Map<String, ?> data) {
        return MatchBudget.bounded(() -> {
            Set<String> personal = new LinkedHashSet<>();
            List<String> tags = new ArrayList<>();
            visit(new Held(data, inPlace(List.of(root)), false), Location.ROOT, false, personal, tags);
            return new Found(List.copyOf(personal), List.copyOf(tags));
        });
    }

    /**
     * Looks at one value and descends into it. A marked value that holds something is named once, at the location of
     * the mark; nothing below it is named or read as a tag, since the mark covers it. A marked value under a key the
     * schema does not declare is named whatever it holds, at the object that holds the key: the key is data of the
     * document, which the mark covers too.
     */
    private void visit(Held held, Location location, boolean tagged, Set<String> personal, List<String> tags) {
        List<Map<?, ?>> applied = held.applied();
        @Nullable Object value = held.value();
        if (applied.stream().anyMatch(SchemaFields::isMarked)) {
            if (held.underUndeclaredKey() || holdsValue(value, applied, new Looks())) {
                personal.add(location.pointer());
            }
            return;
        }
        boolean tagField = applied.stream().anyMatch(SchemaFields::isTagField);
        if (value instanceof String text && (tagged || tagField)) {
            tags.add(text);
        } else if (value instanceof Map<?, ?> object) {
            object.forEach((key, below) -> {
                String name = (String) key;
                boolean declared = declares(applied, name);
                visit(new Held(below, inPlace(ofProperty(applied, name)), !declared),
                        location.property(name, declared), false, personal, tags);
            });
        } else if (value instanceof List<?> items) {
            for (int index = 0; index < items.size(); index++) {
                visit(new Held(items.get(index), inPlace(ofItem(applied, index)), false), location.item(index),
                        tagField, personal, tags);
            }
        }
    }

    /**
     * A value of the data on the walk of {@link #find}.
     *
     * @param value              the value
     * @param applied            the schemas that count as applied to it
     * @param underUndeclaredKey whether the value stands under a key that neither {@code properties} nor
     *                           {@code required} of a schema applied to its object names
     */
    private record Held(@Nullable Object value, List<Map<?, ?>> applied, boolean underUndeclaredKey) {
    }

    /**
     * Whether a marked value holds something. {@code null}, an empty text, and an object or a list that holds nothing
     * else hold no value, so a field an application cleared that way is not found again. An object holds something
     * with every key the schema does not declare, whatever the value under it: such a key is data of the document, a
     * name for example, and it stays in the file when only its value is emptied. A key that {@code properties} or
     * {@code required} of an applied schema names is a name of the schema and holds nothing by itself.
     *
     * @param value   the value
     * @param applied the schemas that count as applied to the value
     * @param seen    for the objects and lists looked at, compared by identity, the sets of schemas they were looked
     *                at with ({@link Looks}): one met again with the same schemas held nothing, since a value that holds something
     *                ends the walk, so a shared one costs one look for each such set and not one per path to it
     */
    private boolean holdsValue(@Nullable Object value, List<Map<?, ?>> applied, Looks seen) {
        return switch (value) {
            case Map<?, ?> object -> seen.first(object, applied) && holdsKey(object, applied, seen);
            case List<?> items -> seen.first(items, applied) && holdsItem(items, applied, seen);
            case null -> false;
            default -> !"".equals(value);
        };
    }

    /** Whether an object inside a marked value holds a key the schema does not declare, or a value under a key. */
    private boolean holdsKey(Map<?, ?> object, List<Map<?, ?>> applied, Looks seen) {
        for (Map.Entry<?, ?> entry : object.entrySet()) {
            String name = (String) entry.getKey();
            if (!declares(applied, name)
                    || holdsBelow(entry.getValue(), () -> inPlace(ofProperty(applied, name)), seen)) {
                return true;
            }
        }
        return false;
    }

    /** Whether a list inside a marked value holds an item that holds something. */
    private boolean holdsItem(List<?> items, List<Map<?, ?>> applied, Looks seen) {
        for (int index = 0; index < items.size(); index++) {
            int position = index;
            if (holdsBelow(items.get(index), () -> inPlace(ofItem(applied, position)), seen)) {
                return true;
            }
        }
        return false;
    }

    /** Whether a value inside a marked one holds something; its schemas are asked for only when it is an object or a list. */
    private boolean holdsBelow(@Nullable Object value, Supplier<List<Map<?, ?>>> applied,
            Looks seen) {
        return value instanceof Map<?, ?> || value instanceof List<?> ? holdsValue(value, applied.get(), seen)
                : value != null && !"".equals(value);
    }

    /**
     * The objects and lists looked at inside one marked value, each with the sets of schemas it was looked at with.
     * A schema is told from another by identity and written as its number, so a set of schemas is found by its hash
     * and not by a comparison with every set before it.
     */
    private static final class Looks {

        private final Map<Object, Set<List<Integer>>> looked = new IdentityHashMap<>();
        private final Map<Object, Integer> numbers = new IdentityHashMap<>();

        /** Records that an object or a list is looked at with a set of schemas, and tells whether it is the first time. */
        boolean first(Object container, List<Map<?, ?>> applied) {
            List<Integer> schemas = applied.stream().map(schema -> numbers.computeIfAbsent(schema, _ -> numbers.size()))
                    .distinct().sorted().toList();
            return looked.computeIfAbsent(container, _ -> new HashSet<>()).add(schemas);
        }
    }

    /**
     * The JSON Pointer a finding names for a location of the data (GDR-NFR-3): the pointer itself, unless the location
     * is marked as personal data and the pointer holds a key no applied schema declares; then the pointer of the
     * object that holds the first such key.
     *
     * @param root    the root of the schema file
     * @param data    the data the pointer was reported for, which need not hold the location: a segment that names no
     *                position in a list there is followed as the name of a property
     * @param pointer the JSON Pointer of the location
     * @return the pointer to name
     */
    String named(Map<?, ?> root, Map<String, ?> data, String pointer) {
        List<Map<?, ?>> applied = inPlace(List.of(root));
        boolean marked = applied.stream().anyMatch(SchemaFields::isMarked);
        Location location = Location.ROOT;
        @Nullable Object node = data;
        String[] segments = pointer.isEmpty() ? new String[0] : pointer.substring(1).split("/", -1);
        for (String segment : segments) {
            List<Map<?, ?>> below;
            // a segment that is no index of the canonical form names no item: it is followed as a property name
            int index = SchemaResources.itemIndex(segment);
            if (node instanceof List<?> && index >= 0) {
                below = ofItem(applied, index);
                location = location.item(index);
            } else {
                String name = SchemaResources.decodeSegment(segment);
                below = ofProperty(applied, name);
                location = location.property(name, declares(applied, name));
            }
            node = SchemaResources.child(node, segment);
            applied = inPlace(below);
            marked |= applied.stream().anyMatch(SchemaFields::isMarked);
        }
        return marked ? location.pointer() : pointer;
    }

    /**
     * Whether a field is marked as personal data, by its own schema, one applied to it, or one of a value that holds
     * it, the root included. No data tell here whether a position on the path is a list, so a segment that may be an
     * index is followed both as an item and as a property; the first is a property only, since the data are a mapping.
     *
     * @param root the root of the schema file
     * @param path the member names and item positions from the root of the data to the field
     * @return whether a mark covers the field
     */
    boolean marksField(Map<?, ?> root, List<String> path) {
        List<Map<?, ?>> applied = inPlace(List.of(root));
        boolean mapping = true;
        for (String segment : path) {
            if (applied.stream().anyMatch(SchemaFields::isMarked)) {
                return true;
            }
            List<Map<?, ?>> below = new ArrayList<>(ofProperty(applied, segment));
            int index = SchemaResources.itemIndex(segment);
            if (index >= 0 && !mapping) {
                below.addAll(ofItem(applied, index));
            }
            mapping = false;
            applied = inPlace(below);
        }
        return applied.stream().anyMatch(SchemaFields::isMarked);
    }

    /**
     * Whether a document that matches the schema can hold a value at a location, by the structure of the schema
     * alone. A location is refused only where the structure rules it out: one of its segments names a property that
     * no schema applied to the holding value declares in {@code properties}, while none of them has
     * {@code patternProperties} or leaves further properties to a schema, and one that applies for certain, the root
     * or a schema reached from it through {@code properties}, {@code allOf} and a reference with one target, forbids
     * them with {@code "additionalProperties": false} or {@code "unevaluatedProperties": false}; or such a schema
     * declares the property as {@code false}; or the value that
     * would hold the segment has, by such a schema, a {@code type} that permits neither an object nor a list.
     * The walk ends, with the location counted as reachable, at the first segment that may be the position of an
     * item: nothing after it is checked. Everything else
     * counts as reachable: a schema that permits further properties, a property only a branch of {@code anyOf},
     * {@code oneOf} or a conditional declares, a segment that may be the position of an item, since no schema that
     * applies for certain declares the type {@code object} alone, and the reserved key, which no schema declares.
     *
     * @param root the root of the schema file
     * @param path the member names and item positions from the root of the data to the field
     * @return {@code false} exactly when the structure of the schema rules the location out
     */
    boolean reaches(Map<?, ?> root, List<String> path) {
        List<Map<?, ?>> applied = inPlace(List.of(root));
        List<Map<?, ?>> sure = certain(root);
        boolean mapping = true;
        for (String segment : path) {
            if (Reserved.KEY.equals(segment)) {
                return true;
            }
            if (sure.stream().anyMatch(SchemaFields::holdsNoMember)) {
                return false;
            }
            if (!mapping && SchemaResources.itemIndex(segment) >= 0
                    && sure.stream().noneMatch(SchemaFields::declaresObjectAlone)) {
                return true;
            }
            List<Object> declared = declaredAs(applied, segment);
            if (declared.isEmpty()) {
                return leavesFurther(applied) || sure.stream().noneMatch(SchemaFields::forbidsFurther);
            }
            List<Object> sureDeclared = declaredAs(sure, segment);
            if (sureDeclared.contains(Boolean.FALSE)) {
                return false;
            }
            // a boolean schema describes no value: true constrains nothing, and false in a branch rules out the branch
            List<Map<?, ?>> below = new ArrayList<>();
            declared.forEach(schema -> FormSchema.addSchema(below, schema));
            if (below.isEmpty()) {
                return true;
            }
            List<Map<?, ?>> sureBelow = new ArrayList<>();
            sureDeclared.forEach(schema -> FormSchema.addSchema(sureBelow, schema));
            applied = inPlace(below);
            sure = closure(sureBelow, this::certain);
            mapping = false;
        }
        return true;
    }

    /** Whether a schema declares the type {@code object} alone, as a text or as the only entry of a list. */
    private static boolean declaresObjectAlone(Map<?, ?> schema) {
        Object type = schema.get(TYPE);
        return OBJECT.equals(type)
                || type instanceof List<?> types && types.size() == 1 && OBJECT.equals(types.getFirst());
    }

    /** Whether the {@code type} of a schema permits neither an object nor a list, so its value holds no member. */
    private static boolean holdsNoMember(Map<?, ?> schema) {
        Object type = schema.get(TYPE);
        if (type == null) {
            return false;
        }
        List<?> types = type instanceof List<?> several ? several : List.of(type);
        return !types.isEmpty() && !types.contains(OBJECT) && !types.contains("array");
    }

    /** The entries of {@code properties} that name a property, boolean schemas included. */
    private static List<Object> declaredAs(List<Map<?, ?>> schemas, String name) {
        List<Object> declared = new ArrayList<>();
        for (Map<?, ?> schema : schemas) {
            if (schema.get(PROPERTIES) instanceof Map<?, ?> named && named.containsKey(name)) {
                declared.add(named.get(name));
            }
        }
        return declared;
    }

    /** Whether one of the schemas may accept a property no {@code properties} names. */
    private static boolean leavesFurther(List<Map<?, ?>> applied) {
        return applied.stream().anyMatch(schema -> schema.get(PATTERN_PROPERTIES) instanceof Map<?, ?> patterns
                && !patterns.isEmpty() || permitsWith(schema, ADDITIONAL_PROPERTIES)
                || permitsWith(schema, UNEVALUATED_PROPERTIES));
    }

    /** Whether a schema holds the keyword with another value than {@code false}. */
    private static boolean permitsWith(Map<?, ?> schema, String keyword) {
        return schema.containsKey(keyword) && !Boolean.FALSE.equals(schema.get(keyword));
    }

    /** Whether a schema forbids every property it does not select. */
    private static boolean forbidsFurther(Map<?, ?> schema) {
        return Boolean.FALSE.equals(schema.get(ADDITIONAL_PROPERTIES))
                || Boolean.FALSE.equals(schema.get(UNEVALUATED_PROPERTIES));
    }

    /**
     * A tag field a mark covers, whatever the data are: a schema object declares the format of a tag field for a value
     * that a schema applied to it, or to a value that holds it, marks as personal data.
     * <p>
     * The walk follows pairs of schemas that apply to the same value, one towards a mark and one towards a tag field,
     * so its cost is bounded by the pairs of schemas of the file. The keys a free-form map may hold are not known here.
     * A pattern is combined with {@code additionalProperties} and {@code unevaluatedProperties} of another schema, also
     * when that schema selects every key the pattern matches. Two patterns are combined unless the literal texts they
     * start with show that no key matches both. {@link #find} never reads a tag of a marked value.
     *
     * @param root the root of the schema file
     * @return the schema object that declares the format, or empty
     */
    Optional<Map<?, ?>> markedTagField(Map<?, ?> root) {
        Deque<Pair> pending = new ArrayDeque<>();
        Set<Key> seen = new HashSet<>();
        pending.add(new Pair(root, root, false));
        while (!pending.isEmpty()) {
            Pair pair = pending.remove().covered();
            if (seen.add(pair.key(resources))) {
                if (pair.marking() == null && (pair.item() || isTagField(pair.tag()))) {
                    return Optional.of(pair.tag());
                }
                addNext(pair, pending);
            }
        }
        return Optional.empty();
    }

    /** Adds the pairs one step reaches: another schema for the same value, or both schemas for a value below it. */
    private void addNext(Pair pair, Deque<Pair> pending) {
        @Nullable Map<?, ?> marking = pair.marking();
        Map<?, ?> tag = pair.tag();
        if (marking != null) {
            inPlaceOf(marking).forEach(next -> pending.add(new Pair(next, tag, pair.item())));
        }
        if (pair.item()) {
            return;
        }
        inPlaceOf(tag).forEach(next -> pending.add(new Pair(marking, next, false)));
        for (UnaryOperator<List<Map<?, ?>>> below : below(marking == null ? List.of(tag) : List.of(marking, tag))) {
            List<@Nullable Map<?, ?>> markings = new ArrayList<>();
            if (marking == null) {
                markings.add(null);
            } else {
                markings.addAll(below.apply(List.of(marking)));
            }
            for (Map<?, ?> tagBelow : below.apply(List.of(tag))) {
                markings.forEach(next -> pending.add(new Pair(next, tagBelow, false)));
            }
        }
        if (marking != null && isTagField(tag)) {
            for (int index = 0; index <= leadingItems(List.of(marking)); index++) {
                ofItem(List.of(marking), index).forEach(next -> pending.add(new Pair(next, tag, true)));
            }
        }
    }

    /**
     * The ways from a value to one below it that the schemas tell apart, each as the function from a schema to those it
     * applies there: every declared property, every pattern, every two patterns one key may match, the other keys,
     * every leading item and the items after.
     */
    private List<UnaryOperator<List<Map<?, ?>>>> below(List<Map<?, ?>> schemas) {
        Set<String> names = new LinkedHashSet<>();
        Set<String> matched = new LinkedHashSet<>();
        for (Map<?, ?> schema : schemas) {
            if (schema.get(PROPERTIES) instanceof Map<?, ?> named) {
                named.keySet().forEach(name -> names.add((String) name));
            }
            if (schema.get(PATTERN_PROPERTIES) instanceof Map<?, ?> byPattern) {
                byPattern.keySet().forEach(pattern -> matched.add((String) pattern));
            }
        }
        List<UnaryOperator<List<Map<?, ?>>>> ways = new ArrayList<>();
        names.forEach(name -> ways.add(applied -> ofProperty(applied, name)));
        ways.add(applied -> ofUndeclared(applied, List.of()));
        List<String> patterns = List.copyOf(matched);
        for (int index = 0; index < patterns.size(); index++) {
            String pattern = patterns.get(index);
            ways.add(applied -> ofUndeclared(applied, List.of(pattern)));
            patterns.subList(index + 1, patterns.size()).stream().filter(other -> mayMatchOneKey(pattern, other))
                    .forEach(other -> ways.add(applied -> ofUndeclared(applied, List.of(pattern, other))));
        }
        for (int index = 0; index <= leadingItems(schemas); index++) {
            int position = index;
            ways.add(applied -> ofItem(applied, position));
        }
        return ways;
    }

    /** The number of leading items the schemas, or those they apply for certain, tell apart. */
    private int leadingItems(List<Map<?, ?>> schemas) {
        return schemas.stream().flatMap(schema -> certain(schema).stream()).mapToInt(own -> leading(own).size()).max()
                .orElse(0);
    }

    /**
     * The schemas the given ones apply to a property no {@code properties} names, known by the patterns it matches.
     *
     * @param applied  the schemas
     * @param patterns the patterns the property matches, empty for one that matches none
     */
    private List<Map<?, ?>> ofUndeclared(List<Map<?, ?>> applied, List<String> patterns) {
        List<Map<?, ?>> found = new ArrayList<>();
        for (Map<?, ?> schema : applied) {
            List<Object> selected = selectedBy(schema, patterns);
            selected.forEach(below -> FormSchema.addSchema(found, below));
            if (selected.isEmpty()) {
                FormSchema.addSchema(found, schema.get(ADDITIONAL_PROPERTIES));
            }
            if (schema.get(UNEVALUATED_PROPERTIES) instanceof Map<?, ?> rest && leavesProperties(schema)
                    && certain(schema).stream().allMatch(own -> selectedBy(own, patterns).isEmpty())) {
                found.add(rest);
            }
        }
        return found;
    }

    /** The schemas, boolean ones included, the patterns select in {@code patternProperties} of one schema. */
    private static List<Object> selectedBy(Map<?, ?> schema, List<String> patterns) {
        List<Object> selected = new ArrayList<>();
        if (schema.get(PATTERN_PROPERTIES) instanceof Map<?, ?> byPattern) {
            patterns.stream().filter(byPattern::containsKey)
                    .forEach(pattern -> selected.add(Objects.requireNonNull(byPattern.get(pattern))));
        }
        return selected;
    }

    /**
     * Whether one key may match both patterns: yes unless both start with a literal text and neither text starts with
     * the other.
     */
    private static boolean mayMatchOneKey(String pattern, String other) {
        String start = literalStart(pattern);
        String otherStart = literalStart(other);
        return start.startsWith(otherStart) || otherStart.startsWith(start);
    }

    /**
     * The text every key a pattern matches starts with: the letters, digits, {@code _} and {@code -} after a leading
     * {@code ^}, without the last one when a quantifier may leave it out. Empty for a pattern with an alternative, for
     * one with a quote, behind which a quantifier may belong to the text before it, and for one that starts otherwise.
     */
    private static String literalStart(String pattern) {
        if (!pattern.startsWith("^") || pattern.contains("|") || pattern.contains("\\Q")) {
            return "";
        }
        int end = 1;
        while (end < pattern.length() && isLiteral(pattern.charAt(end))) {
            end++;
        }
        boolean mayBeLeftOut = end > 1 && end < pattern.length() && "?*{".indexOf(pattern.charAt(end)) >= 0;
        return pattern.substring(1, mayBeLeftOut ? end - 1 : end);
    }

    private static boolean isLiteral(char character) {
        return Character.isLetterOrDigit(character) || character == '_' || character == '-';
    }

    /**
     * The marks a field of the data can be found by: the marked schema objects the root applies through keywords that
     * describe a field. A mark nothing applies, such as one in an unused entry of {@code $defs}, is none of them.
     *
     * @param root the root of the schema file
     * @return the marked schema objects
     */
    List<Map<?, ?>> marks(Map<?, ?> root) {
        Set<Object> followed = FormSchema.identitySet();
        reach(root, false, followed);
        List<Map<?, ?>> marks = new ArrayList<>();
        followed.stream().<Map<?, ?>>map(schema -> (Map<?, ?>) schema).filter(SchemaFields::isMarked)
                .forEach(marks::add);
        return marks;
    }

    /**
     * A mark that no field of the data can be found by: it stands in a schema that only a keyword reaches which
     * describes no field ({@code not}, {@code propertyNames}, {@code contentSchema}, {@code additionalItems}), or below
     * {@code unevaluatedProperties} or {@code unevaluatedItems} of a schema that leaves no property or no item to it. A
     * schema nothing applies, such as an unused entry of {@code $defs}, is no such schema.
     *
     * @param root the root of the schema file
     * @return whether the file holds such a mark
     */
    boolean holdsUnreachableMark(Map<?, ?> root) {
        Set<Object> followed = FormSchema.identitySet();
        reach(root, false, followed);
        Set<Object> applied = FormSchema.identitySet();
        reach(root, true, applied);
        return applied.stream().anyMatch(schema -> !followed.contains(schema) && isMarked((Map<?, ?>) schema));
    }

    /** Collects the schemas the root applies, by every keyword or by those only that describe a field. */
    private void reach(Map<?, ?> root, boolean everyKeyword, Set<Object> reached) {
        Deque<Map<?, ?>> pending = new ArrayDeque<>();
        pending.push(root);
        while (!pending.isEmpty()) {
            Map<?, ?> schema = pending.pop();
            if (!reached.add(schema)) {
                continue;
            }
            schema.forEach((keyword, value) -> {
                boolean field = IN_PLACE.contains(keyword) || DESCENDING.contains(keyword)
                        && (!UNEVALUATED_PROPERTIES.equals(keyword) || leavesProperties(schema))
                        && (!UNEVALUATED_ITEMS.equals(keyword) || leavesItems(schema));
                if (field || everyKeyword && !SchemaChecks.DEFINITIONS.contains(keyword)) {
                    FormSchema.subSchemas(keyword, value).forEach(pending::push);
                }
            });
            FormSchema.targets(resources, schema).forEach(pending::push);
        }
    }

    /** Whether a schema object marks the value it applies to as personal data. */
    static boolean isMarked(Map<?, ?> schema) {
        return Boolean.TRUE.equals(schema.get(FormSchema.PERSONAL));
    }

    private static boolean isTagField(Map<?, ?> schema) {
        return LinkFields.TAG_FORMAT.equals(schema.get("format"));
    }

    /** The given schemas with every schema that counts as applied to the same value, each once. */
    private List<Map<?, ?>> inPlace(List<Map<?, ?>> seeds) {
        return closure(seeds, this::inPlaceOf);
    }

    /** The schemas one schema applies to the same value, directly. */
    private List<Map<?, ?>> inPlaceOf(Map<?, ?> schema) {
        List<Map<?, ?>> found = new ArrayList<>();
        IN_PLACE.forEach(keyword -> found.addAll(FormSchema.subSchemas(keyword, schema.get(keyword))));
        found.addAll(FormSchema.targets(resources, schema));
        return found;
    }

    /**
     * A schema with those it applies to the same value for certain: through {@code allOf} and through a reference that
     * can select one schema only. Which of several schemas a {@code $dynamicRef} binds to depends on the evaluation.
     */
    private List<Map<?, ?>> certain(Map<?, ?> schema) {
        return closure(List.of(schema), own -> {
            List<Map<?, ?>> found = new ArrayList<>(FormSchema.subSchemas(ALL_OF, own.get(ALL_OF)));
            for (String reference : FormSchema.REFERENCES) {
                List<Map<?, ?>> targets = resources.targets(own, reference);
                if (!targets.isEmpty() && targets.stream().allMatch(target -> target == targets.getFirst())) {
                    found.add(targets.getFirst());
                }
            }
            return found;
        });
    }

    private static List<Map<?, ?>> closure(List<Map<?, ?>> seeds, Function<Map<?, ?>, List<Map<?, ?>>> next) {
        List<Map<?, ?>> found = new ArrayList<>();
        Set<Object> seen = FormSchema.identitySet();
        Deque<Map<?, ?>> pending = new ArrayDeque<>(seeds);
        while (!pending.isEmpty()) {
            Map<?, ?> schema = pending.remove();
            if (seen.add(schema)) {
                found.add(schema);
                pending.addAll(next.apply(schema));
            }
        }
        return found;
    }

    /** Whether one of the schemas names the property, in its {@code properties} or in {@code required}. */
    private static boolean declares(List<Map<?, ?>> applied, String name) {
        return applied.stream()
                .anyMatch(schema -> schema.get(PROPERTIES) instanceof Map<?, ?> named && named.containsKey(name)
                        || schema.get(FormSchema.REQUIRED) instanceof List<?> required && required.contains(name));
    }

    /** The schemas the given ones apply to a property of the value. */
    private List<Map<?, ?>> ofProperty(List<Map<?, ?>> applied, String name) {
        List<Map<?, ?>> found = new ArrayList<>();
        for (Map<?, ?> schema : applied) {
            boolean selected = addSelected(schema, name, found);
            if (!selected) {
                FormSchema.addSchema(found, schema.get(ADDITIONAL_PROPERTIES));
            }
            if (schema.get(UNEVALUATED_PROPERTIES) instanceof Map<?, ?> rest && !evaluatesProperty(schema, name)) {
                found.add(rest);
            }
        }
        return found;
    }

    /**
     * Adds the schemas {@code properties} and {@code patternProperties} of one schema select for a property.
     *
     * @return whether one of the two selects the property for certain, also with a boolean schema
     */
    private static boolean addSelected(Map<?, ?> schema, String name, List<Map<?, ?>> found) {
        MatchBudget budget = MatchBudget.current();
        boolean selected = false;
        if (schema.get(PROPERTIES) instanceof Map<?, ?> named && named.containsKey(name)) {
            selected = true;
            FormSchema.addSchema(found, named.get(name));
        }
        if (schema.get(PATTERN_PROPERTIES) instanceof Map<?, ?> byPattern) {
            for (Pattern pattern : EvaluatedLocations.patterns(schema)) {
                // a match outside the budget decides nothing: the schema counts as applied, and so do those for the
                // names nothing selects
                MatchBudget.Match match = budget.name(pattern, name, "");
                selected |= match == MatchBudget.Match.FOUND;
                if (match != MatchBudget.Match.NOT_FOUND) {
                    FormSchema.addSchema(found, byPattern.get(pattern.pattern()));
                }
            }
        }
        return selected;
    }

    /** Whether the schema, or one it applies through {@code allOf} or a reference, selects the property for certain. */
    private boolean evaluatesProperty(Map<?, ?> schema, String name) {
        return !leavesProperties(schema)
                || certain(schema).stream().anyMatch(own -> addSelected(own, name, new ArrayList<>()));
    }

    /** The schemas the given ones apply to an item of the value. */
    private List<Map<?, ?>> ofItem(List<Map<?, ?>> applied, int index) {
        List<Map<?, ?>> found = new ArrayList<>();
        for (Map<?, ?> schema : applied) {
            FormSchema.addSchema(found, FormSchema.byPosition(leading(schema), schema.get(ITEMS), index));
            FormSchema.addSchema(found, schema.get(CONTAINS));
            if (schema.get(UNEVALUATED_ITEMS) instanceof Map<?, ?> rest && !evaluatesItem(schema, index)) {
                found.add(rest);
            }
        }
        return found;
    }

    private static List<?> leading(Map<?, ?> schema) {
        return schema.get(PREFIX_ITEMS) instanceof List<?> prefixItems ? prefixItems : List.of();
    }

    /** Whether the schema, or one it applies through {@code allOf} or a reference, selects the item for certain. */
    private boolean evaluatesItem(Map<?, ?> schema, int index) {
        return !leavesItems(schema) || certain(schema).stream().anyMatch(own -> index < leading(own).size());
    }

    /** Whether a schema leaves properties to its {@code unevaluatedProperties}. */
    private boolean leavesProperties(Map<?, ?> schema) {
        return leaves(schema, ADDITIONAL_PROPERTIES, UNEVALUATED_PROPERTIES);
    }

    /** Whether a schema leaves items to its {@code unevaluatedItems}. */
    private boolean leavesItems(Map<?, ?> schema) {
        return leaves(schema, ITEMS, UNEVALUATED_ITEMS);
    }

    /** Whether neither the schema nor one it applies for certain takes every value that is left. */
    private boolean leaves(Map<?, ?> schema, String rest, String unevaluated) {
        return certain(schema).stream()
                .noneMatch(own -> own.containsKey(rest) || own != schema && own.containsKey(unevaluated));
    }

    /**
     * A location of the data as a finding names it.
     *
     * @param pointer the JSON Pointer to name
     * @param closed  whether an undeclared key ended the pointer, so nothing below adds to it
     */
    private record Location(String pointer, boolean closed) {

        private static final Location ROOT = new Location("", false);

        Location property(String name, boolean declared) {
            if (closed) {
                return this;
            }
            return declared ? new Location(pointer + "/" + JsonNode.encodeJsonPointer(name), false)
                    : new Location(pointer, true);
        }

        Location item(int index) {
            return closed ? this : new Location(pointer + "/" + index, false);
        }
    }

    /**
     * Two schemas that apply to the same value, on the walk of {@link #markedTagField}.
     *
     * @param marking the schema followed towards a mark, or {@code null} once a mark covers the value
     * @param tag     the schema followed towards a tag field; for an item, the one that declares its list a tag field
     * @param item    whether the value is an item of the list {@code tag} declares a tag field
     */
    private record Pair(@Nullable Map<?, ?> marking, Map<?, ?> tag, boolean item) {

        /** The pair itself, or without the schema towards a mark when that schema is the mark. */
        Pair covered() {
            return marking != null && isMarked(marking) ? new Pair(null, tag, item) : this;
        }

        /** What tells two pairs apart, by the pointers of the schemas, since equal schemas may stand twice. */
        Key key(SchemaResources resources) {
            return new Key(marking == null ? null : resources.pointerOf(marking), marking == null,
                    resources.pointerOf(tag), item);
        }
    }

    private record Key(@Nullable String marking, boolean covered, @Nullable String tag, boolean item) {
    }
}
