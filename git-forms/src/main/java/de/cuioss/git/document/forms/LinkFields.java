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
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;


import org.jspecify.annotations.Nullable;

/**
 * The fields of data that carry a format of {@code git-forms}: the link fields (GDR-FORMS-8), every value at an instance
 * location where a schema the validator applied declares {@code "format": "gdr-link"}, the person fields
 * (GDR-FORMS-13), every value at a location declared {@code "format": "gdr-person"}, and the tag fields
 * (GDR-FORMS-10), every value at a location declared {@code "format": "gdr-tag"}, each with its JSON Pointer.
 * <p>
 * The locations are the {@code format} annotations of the one evaluation of the schema without {@code required}
 * ({@link SchemaValidator#evaluate(FormSchema, Map)}), as the prepared validator of {@code dev.harrel:json-schema} 1.9.1
 * reports them, checked against its source ({@code AbstractEvaluatorFactory.AnnotationEvaluator},
 * {@code EvaluationContext.validateAgainstSchema}, {@code Validator.Result.getAnnotations}). So a field is found exactly
 * where the validator applies the schema that declares its format: under {@code properties}, {@code items} and the
 * other keywords that descend, through a {@code $ref} or {@code $dynamicRef}, in every member of {@code allOf}, and in a
 * branch of {@code anyOf} or {@code oneOf} only when the value satisfies that branch, because the validator discards
 * the annotations of a schema that fails. The annotations are complete only for valid data, so the fields are collected
 * after a successful validation.
 * <p>
 * {@code format} applies to strings: a value at such a location that is no string is no field of the format and is left
 * out; its type is the business of the schema. A location reported twice for the same format, by two schemas applied to
 * the same value, is one field. The pointer and the value are data of the document and never logged (GDR-NFR-3).
 */
final class LinkFields {

    /** The format that marks a link field (GDR-FORMS-8). */
    static final String LINK_FORMAT = "gdr-link";

    /** The format that marks a person field, whose value is a pseudonym of the person directory (GDR-FORMS-13). */
    static final String PERSON_FORMAT = "gdr-person";

    /**
     * The format that marks a tag field, whose value is a reference {@code <catalog>:<id>} to an entry of a tag
     * catalog that applies to documents (GDR-FORMS-10).
     */
    static final String TAG_FORMAT = "gdr-tag";

    /**
     * The values of {@code format} the library defines, each with the reserved prefix: the one list of them. A value
     * with that prefix that is not in it is refused when a schema is parsed.
     */
    static final Set<String> FORMATS = Set.of(LINK_FORMAT, PERSON_FORMAT, TAG_FORMAT);

    private LinkFields() {
    }

    /**
     * Collects the fields of one format of valid data.
     *
     * @param data    the data the schema was evaluated on
     * @param formats the {@code format} annotations of that evaluation
     * @param format  the format of the fields, {@value #LINK_FORMAT} or {@value #PERSON_FORMAT}; the tag fields are
     *                collected by {@link #collectTags}
     * @return the field of every distinct location annotated with {@code format} whose value is a string, in the order
     *         of the annotations
     */
    static List<Field> collect(Map<String, ?> data, List<SchemaValidator.FormatAnnotation> formats, String format) {
        List<Field> fields = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (SchemaValidator.FormatAnnotation annotation : formats) {
            String pointer = annotation.instanceLocation();
            if (format.equals(annotation.format()) && seen.add(pointer)
                    && SchemaResources.pointer(data, pointer) instanceof String text) {
                fields.add(new Field(pointer, text));
            }
        }
        return fields;
    }

    /**
     * Collects the tag fields of valid data (GDR-FORMS-10). A schema marks a tag field with
     * {@value #TAG_FORMAT} on a string, or on an array of strings: a location annotated with the format whose value is
     * a list gives one field per string item, at the pointer of the item, so that a schema may declare the format on
     * the array or on its items. An item that is no string is left out; its type is the business of the schema.
     *
     * @param data    the data the schema was evaluated on
     * @param formats the {@code format} annotations of that evaluation
     * @return the field of every distinct tag location, in the order of the annotations and of the items
     */
    static List<Field> collectTags(Map<String, ?> data, List<SchemaValidator.FormatAnnotation> formats) {
        List<Field> fields = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (SchemaValidator.FormatAnnotation annotation : formats) {
            if (!TAG_FORMAT.equals(annotation.format())) {
                continue;
            }
            String pointer = annotation.instanceLocation();
            @Nullable Object value = SchemaResources.pointer(data, pointer);
            if (value instanceof String text && seen.add(pointer)) {
                fields.add(new Field(pointer, text));
            } else if (value instanceof List<?> items) {
                for (int index = 0; index < items.size(); index++) {
                    String item = pointer + "/" + index;
                    if (items.get(index) instanceof String text && seen.add(item)) {
                        fields.add(new Field(item, text));
                    }
                }
            }
        }
        return fields;
    }

    /**
     * The catalogs every link field of valid data is restricted to (GDR-FORMS-12): per pointer of a location annotated
     * with {@value #LINK_FORMAT}, the names each declaring schema object lists with {@value FormSchema#CATALOGS}. A
     * location two schemas restrict holds both lists, and a link there must satisfy each.
     *
     * @param formats the {@code format} annotations of the evaluation
     * @return the restrictions by pointer; a field without a restriction has no entry
     */
    static Map<String, List<Set<String>>> restrictions(List<SchemaValidator.FormatAnnotation> formats) {
        Map<String, List<Set<String>>> restrictions = new HashMap<>();
        for (SchemaValidator.FormatAnnotation annotation : formats) {
            if (LINK_FORMAT.equals(annotation.format()) && !annotation.catalogs().isEmpty()) {
                restrictions.computeIfAbsent(annotation.instanceLocation(), _ -> new ArrayList<>())
                        .add(Set.copyOf(annotation.catalogs()));
            }
        }
        return restrictions;
    }

    /**
     * The fields whose value the tip does not hold already (GDR-FORMS-13). A field is compared by the list field it
     * stands in: its pointer with every index of a list left open, so that {@code /reviewers/0} and
     * {@code /reviewers/1} are one field, and {@code /steps/0/owner} and {@code /steps/1/owner}. A value counts as
     * held up to the number of times {@code held} names it in that field: it may stay, move or shift, and every
     * occurrence beyond that number is new. A value at the same pointer as in the tip is held first, so that the new
     * occurrence is the one reported. Outside lists a field is one pointer.
     *
     * @param fields the fields of one format of {@code data}
     * @param data   the data the fields were collected from
     * @param held   the values of the tip that count, each with its pointer: the fields of the same format of the tip,
     *               so that a value the tip holds in another kind of field is not held; for a tip the schema no longer
     *               accepts, which has no annotations, every string of the tip
     * @param tip    the data of the tip, empty when there is none
     * @return the fields whose value is newly entered, in the order of {@code fields}
     */
    static List<Field> entered(List<Field> fields, Map<String, ?> data, List<Field> held, Map<String, ?> tip) {
        Map<Held, Integer> unused = new HashMap<>();
        for (Field field : held) {
            unused.merge(new Held(openIndices(tip, field.pointer()), field.text()), 1, Integer::sum);
        }
        Set<Field> unmoved = new HashSet<>(held);
        Map<Field, Held> elsewhere = new LinkedHashMap<>();
        for (Field field : fields) {
            Held value = new Held(openIndices(data, field.pointer()), field.text());
            if (unmoved.contains(field) && unused.getOrDefault(value, 0) > 0) {
                unused.merge(value, -1, Integer::sum);
            } else {
                elsewhere.put(field, value);
            }
        }
        List<Field> entered = new ArrayList<>();
        elsewhere.forEach((field, value) -> {
            int left = unused.getOrDefault(value, 0);
            if (left > 0) {
                unused.put(value, left - 1);
            } else {
                entered.add(field);
            }
        });
        return entered;
    }

    /**
     * Every string of data as a field with its pointer: what a tip holds when the schema annotates nothing of it,
     * because it no longer validates.
     *
     * @param data the data
     * @return the strings, in the order of the members and items
     */
    static List<Field> strings(Map<String, ?> data) {
        List<Field> strings = new ArrayList<>();
        addStrings("", data, strings);
        return strings;
    }

    private static void addStrings(String pointer, @Nullable Object node, List<Field> strings) {
        switch (node) {
            case String text -> strings.add(new Field(pointer, text));
            case Map<?, ?> map -> map.forEach((name, value) -> addStrings(
                    pointer + "/" + String.valueOf(name).replace("~", "~0").replace("/", "~1"), value, strings));
            case List<?> list -> {
                for (int index = 0; index < list.size(); index++) {
                    addStrings(pointer + "/" + index, list.get(index), strings);
                }
            }
            case null, default -> {
                // null, a boolean or a number holds no string, so it adds no field
            }
        }
    }

    /** The member names along a pointer into {@code data}, with {@code null} for every index of a list. */
    private static List<@Nullable String> openIndices(Map<String, ?> data, String pointer) {
        List<@Nullable String> path = new ArrayList<>();
        @Nullable Object node = data;
        for (String segment : pointer.substring(1).split("/", -1)) {
            String name = segment.replace("~1", "/").replace("~0", "~");
            if (node instanceof List<?> list) {
                path.add(null);
                node = list.get(Integer.parseInt(name));
            } else {
                path.add(name);
                node = node instanceof Map<?, ?> map ? map.get(name) : null;
            }
        }
        return path;
    }

    /** A value the tip may hold in a list field: the path with its indices open, and the text. */
    private record Held(List<@Nullable String> path, String text) {
    }

    /**
     * A field of a format.
     *
     * @param pointer the JSON Pointer (RFC 6901) of the field, as the validator reports it
     * @param text    the value of the field: the text of a link or a tag, not yet parsed, or the pseudonym of a person
     */
    record Field(String pointer, String text) {

        /**
         * Renders the type only, never the pointer or the text, which are data of the document.
         *
         * @return the rendering
         */
        @Override
        public String toString() {
            return "LinkFields.Field";
        }
    }
}
