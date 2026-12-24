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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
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
 * itself nor a schema it applies through {@code allOf} or a reference selects.</li>
 * </ul>
 * <p>
 * Where only a validation tells whether a schema applies, a branch of {@code anyOf} or {@code oneOf}, a conditional, a
 * dependent schema or {@code contains}, the schema counts as applied: a value is counted rather than left out.
 * {@code not}, {@code propertyNames}, {@code contentSchema} and {@code additionalItems} describe no field of the data
 * and are not followed; {@link SchemaChecks} refuses a mark that only they reach.
 * <p>
 * A location is named by a JSON Pointer that holds declared names and positions only. A key that no
 * {@code properties} of an applied schema names, one of a free-form map for example, is data of the document and may
 * itself name a person: the pointer then ends at the object that holds the key.
 */
final class SchemaFields {

    private static final String PROPERTIES = "properties";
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
        Set<String> personal = new LinkedHashSet<>();
        List<String> tags = new ArrayList<>();
        visit(data, inPlace(List.of(root)), Location.ROOT, false, personal, tags);
        return new Found(List.copyOf(personal), List.copyOf(tags));
    }

    /**
     * Looks at one value and descends into it. A marked value that holds something is named once, at the location of
     * the mark; nothing below it is named or read as a tag, since the mark covers it.
     */
    private void visit(@Nullable Object value, List<Map<?, ?>> applied, Location location, boolean tagged,
            Set<String> personal, List<String> tags) {
        if (applied.stream().anyMatch(SchemaFields::isMarked)) {
            if (holdsValue(value)) {
                personal.add(location.pointer());
            }
            return;
        }
        boolean tagField = applied.stream().anyMatch(SchemaFields::isTagField);
        if (value instanceof String text && (tagged || tagField)) {
            tags.add(text);
        } else if (value instanceof Map<?, ?> object) {
            object.forEach((key, held) -> {
                String name = (String) key;
                visit(held, inPlace(ofProperty(applied, name)), location.property(name, declares(applied, name)),
                        false, personal, tags);
            });
        } else if (value instanceof List<?> items) {
            for (int index = 0; index < items.size(); index++) {
                visit(items.get(index), inPlace(ofItem(applied, index)), location.item(index), tagField, personal,
                        tags);
            }
        }
    }

    /**
     * Whether a value holds something: {@code null}, an empty text, and an object or a list that holds nothing else
     * hold no value, so a field an application cleared that way is not found again.
     */
    private static boolean holdsValue(@Nullable Object value) {
        if (value instanceof Map<?, ?> object) {
            return object.values().stream().anyMatch(SchemaFields::holdsValue);
        }
        if (value instanceof List<?> items) {
            return items.stream().anyMatch(SchemaFields::holdsValue);
        }
        return value != null && !"".equals(value);
    }

    /**
     * The JSON Pointer a finding names for a location of the data (GDR-NFR-3): the pointer itself, unless the location
     * is marked as personal data and the pointer holds a key no applied schema declares; then the pointer of the
     * object that holds the first such key.
     *
     * @param root    the root of the schema file
     * @param data    the data the pointer was reported for, which need not hold the location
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
            if (node instanceof List<?>) {
                int index = Integer.parseInt(segment);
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
     * Whether a top-level property is marked as personal data, by its own schema, one applied to it, or the root.
     *
     * @param root     the root of the schema file
     * @param property the name of the property
     * @return whether the mark covers the property
     */
    boolean marksProperty(Map<?, ?> root, String property) {
        List<Map<?, ?>> applied = inPlace(List.of(root));
        return applied.stream().anyMatch(SchemaFields::isMarked)
                || inPlace(ofProperty(applied, property)).stream().anyMatch(SchemaFields::isMarked);
    }

    /**
     * The first tag field a mark covers, whatever the data are: a schema object declares the format of a tag field for
     * a value that a schema applied to it, or to a value that holds it, marks as personal data. The keys a free-form
     * map may hold are not known here, so two schemas that select a key by different patterns are not combined;
     * {@link #find} never reads a tag of a marked value, also there.
     *
     * @param root the root of the schema file
     * @return the schema object that declares the format, or empty
     */
    Optional<Map<?, ?>> markedTagField(Map<?, ?> root) {
        Deque<Place> pending = new ArrayDeque<>();
        Set<Key> seen = new HashSet<>();
        pending.add(new Place(List.of(root), false, null));
        while (!pending.isEmpty()) {
            Place place = pending.remove();
            if (!seen.add(place.key(resources))) {
                continue;
            }
            List<Map<?, ?>> applied = inPlace(place.seeds());
            boolean covered = place.covered() || applied.stream().anyMatch(SchemaFields::isMarked);
            Optional<Map<?, ?>> own = applied.stream().filter(SchemaFields::isTagField).findFirst();
            Optional<Map<?, ?>> field = own.isPresent() ? own : Optional.ofNullable(place.listField());
            if (covered && field.isPresent()) {
                return field;
            }
            propertySeeds(applied).forEach(seeds -> pending.add(new Place(seeds, covered, null)));
            itemSeeds(applied).forEach(seeds -> pending.add(new Place(seeds, covered, own.orElse(null))));
        }
        return Optional.empty();
    }

    /**
     * A mark that no field of the data can be found by: it stands in a schema that only a keyword reaches which
     * describes no field ({@code not}, {@code propertyNames}, {@code contentSchema}, {@code additionalItems}). A schema
     * nothing applies, such as an unused entry of {@code $defs}, is no such schema.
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
                boolean field = IN_PLACE.contains(keyword) || DESCENDING.contains(keyword);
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
        return closure(seeds, IN_PLACE);
    }

    /** The given schemas with those the given keywords and the references apply to the same value, each once. */
    private List<Map<?, ?>> closure(List<Map<?, ?>> seeds, List<String> keywords) {
        List<Map<?, ?>> found = new ArrayList<>();
        Set<Object> seen = FormSchema.identitySet();
        Deque<Map<?, ?>> pending = new ArrayDeque<>(seeds);
        while (!pending.isEmpty()) {
            Map<?, ?> schema = pending.remove();
            if (seen.add(schema)) {
                found.add(schema);
                keywords.forEach(keyword -> pending.addAll(FormSchema.subSchemas(keyword, schema.get(keyword))));
                pending.addAll(FormSchema.targets(resources, schema));
            }
        }
        return found;
    }

    /** Whether one of the schemas names the property in its {@code properties}. */
    private static boolean declares(List<Map<?, ?>> applied, String name) {
        return applied.stream()
                .anyMatch(schema -> schema.get(PROPERTIES) instanceof Map<?, ?> named && named.containsKey(name));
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
     * @return whether one of the two selects the property, also with a boolean schema
     */
    private static boolean addSelected(Map<?, ?> schema, String name, List<Map<?, ?>> found) {
        boolean selected = false;
        if (schema.get(PROPERTIES) instanceof Map<?, ?> named && named.containsKey(name)) {
            selected = true;
            FormSchema.addSchema(found, named.get(name));
        }
        if (schema.get(PATTERN_PROPERTIES) instanceof Map<?, ?> byPattern) {
            for (Pattern pattern : EvaluatedLocations.patterns(schema)) {
                if (pattern.matcher(name).find()) {
                    selected = true;
                    FormSchema.addSchema(found, byPattern.get(pattern.pattern()));
                }
            }
        }
        return selected;
    }

    /** Whether the schema, or one it applies through {@code allOf} or a reference, selects the property for certain. */
    private boolean evaluatesProperty(Map<?, ?> schema, String name) {
        return closure(List.of(schema), List.of(ALL_OF)).stream()
                .anyMatch(own -> own.containsKey(ADDITIONAL_PROPERTIES) || addSelected(own, name, new ArrayList<>()));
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
        return closure(List.of(schema), List.of(ALL_OF)).stream()
                .anyMatch(own -> own.containsKey(ITEMS) || index < leading(own).size());
    }

    /**
     * The schemas of every property the given ones describe: per declared name all that apply to it, per pattern and
     * for the other keys those of that keyword.
     */
    private List<List<Map<?, ?>>> propertySeeds(List<Map<?, ?>> applied) {
        Set<String> names = new LinkedHashSet<>();
        Set<Object> patterns = new LinkedHashSet<>();
        List<Map<?, ?>> others = new ArrayList<>();
        for (Map<?, ?> schema : applied) {
            if (schema.get(PROPERTIES) instanceof Map<?, ?> named) {
                named.keySet().forEach(name -> names.add((String) name));
            }
            if (schema.get(PATTERN_PROPERTIES) instanceof Map<?, ?> byPattern) {
                patterns.addAll(byPattern.keySet());
            }
            FormSchema.addSchema(others, schema.get(ADDITIONAL_PROPERTIES));
            FormSchema.addSchema(others, schema.get(UNEVALUATED_PROPERTIES));
        }
        List<List<Map<?, ?>>> seeds = new ArrayList<>();
        names.forEach(name -> seeds.add(ofProperty(applied, name)));
        for (Object pattern : patterns) {
            List<Map<?, ?>> selected = new ArrayList<>();
            applied.forEach(schema -> {
                if (schema.get(PATTERN_PROPERTIES) instanceof Map<?, ?> byPattern) {
                    FormSchema.addSchema(selected, byPattern.get(pattern));
                }
            });
            seeds.add(selected);
        }
        seeds.add(others);
        seeds.removeIf(List::isEmpty);
        return seeds;
    }

    /** The schemas of every item the given ones describe: per leading position, and for the items after them. */
    private List<List<Map<?, ?>>> itemSeeds(List<Map<?, ?>> applied) {
        int leading = applied.stream().mapToInt(schema -> leading(schema).size()).max().orElse(0);
        List<List<Map<?, ?>>> seeds = new ArrayList<>();
        for (int index = 0; index <= leading; index++) {
            seeds.add(ofItem(applied, index));
        }
        return seeds;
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
     * A place of the schema on the walk of {@link #markedTagField}.
     *
     * @param seeds     the schemas that apply to the value directly
     * @param covered   whether a value that holds this one is marked
     * @param listField for an item, the schema object that declares its list a tag field, or {@code null}
     */
    private record Place(List<Map<?, ?>> seeds, boolean covered, @Nullable Map<?, ?> listField) {

        /** What tells two places apart, by the pointers of the schemas, since equal schemas may stand twice. */
        Key key(SchemaResources resources) {
            Set<String> pointers = new HashSet<>();
            seeds.forEach(seed -> pointers.add(Objects.requireNonNull(resources.pointerOf(seed))));
            return new Key(pointers, covered, listField != null);
        }
    }

    private record Key(Set<String> seeds, boolean covered, boolean item) {
    }
}
