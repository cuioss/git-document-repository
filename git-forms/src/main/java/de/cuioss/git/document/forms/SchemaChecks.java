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
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;


import de.cuioss.git.document.store.TypedLink;
import org.jspecify.annotations.Nullable;

/**
 * The checks of {@link FormSchema#parse(String, byte[])} that refuse a schema before the validator sees it: a cycle of
 * schemas applied to the same value and a chain of more than {@value InPlaceCycles#MAX_IN_PLACE_CHAIN} of them
 * ({@link InPlaceCycles}), a schema object that names another dialect than the root may ({@link #OTHER_DIALECT}), a
 * reference that leaves the file or selects no schema,
 * a reference to an object that is no schema (inside the literal value of {@code const}, {@code enum}, {@code default}
 * or {@code examples}, the value of {@code dependentRequired} or {@code $vocabulary}, or a map of named sub-schemas),
 * {@value FormSchema#SPLIT} that is not a boolean on a top-level property of type {@code object},
 * {@value FormSchema#TITLE} that is not a boolean on a top-level property of type {@code string} or that marks more
 * than one property, {@value FormSchema#PERSONAL} that is not a boolean or that marks no field, {@code required} that
 * is not an array of unique strings, and {@code required} under a keyword that decides between alternatives or
 * conditions, and a {@code pattern} or a key of {@code patternProperties} that does not compile as a regular expression
 * ({@link #checkPatterns}). The checks reach every schema of the file a validator may apply, those that only a
 * reference selects (also under a keyword the dialect does not define) included. Every reason is fixed and quotes
 * nothing of the schema; the reason of a pattern names its keyword location, never the pattern, with every key of an
 * enclosing {@code patternProperties} named {@code *}, since such a key is a pattern as well.
 * <p>
 * The chain bound is checked from every schema object of the file, so a chain that only a sub-schema deep under
 * {@code properties} or {@code items} starts is refused as well. With the nesting limit {@value DataNode#MAX_DEPTH} of
 * the data, the validator therefore meets at most a chain of {@value InPlaceCycles#MAX_IN_PLACE_CHAIN} schemas at each
 * of the levels of the data, a product bounded at parse, before any data is validated.
 */
final class SchemaChecks {

    private static final String REQUIRED = "required";
    private static final String FORMAT = "format";

    /** The prefix of the keywords and {@code format} values a schema keeps for the library. */
    static final String RESERVED_PREFIX = "gdr-";

    /** The problem of a keyword with the reserved prefix that the library does not define. */
    static final String UNKNOWN_KEYWORD = "a keyword with the prefix " + RESERVED_PREFIX
            + " that the library does not define";

    /** The problem of a {@code format} with the reserved prefix that the library does not define. */
    static final String UNKNOWN_FORMAT = FORMAT + ": a value with the prefix " + RESERVED_PREFIX
            + " that the library does not define";

    private static final String PROPERTIES = "properties";
    private static final String PATTERN = "pattern";
    private static final String PATTERN_PROPERTIES = "patternProperties";

    /** The reason of a schema that declares the reserved key as a property of the document or of a split part. */
    static final String RESERVED = DocumentLayout.RESERVED_KEY
            + ": a reserved name, no property of the document or of a split part";

    /** The reason of a schema that marks more than one property as the name field. */
    static final String SECOND_TITLE = FormSchema.TITLE + ": on more than one property";

    /**
     * The problem of {@value FormSchema#PERSONAL} where it marks no field: in a schema that only a keyword applies which
     * describes no field, or for the properties or items a schema leaves unevaluated although it leaves none.
     */
    static final String MARKS_NO_FIELD = FormSchema.PERSONAL + ": on a schema that marks no field";

    private static final String NOT_A_BOOLEAN = ": not a boolean";

    /** The problem of {@value FormSchema#CATALOGS} whose value names no catalogs; it quotes nothing of the schema. */
    static final String NO_CATALOG_NAMES = FormSchema.CATALOGS + ": not a non-empty array of unique catalog names";

    /** The problem of {@value FormSchema#CATALOGS} in a schema object that declares no link field. */
    static final String CATALOGS_WITHOUT_LINK = FormSchema.CATALOGS + ": only beside the format "
            + LinkFields.LINK_FORMAT;

    /** The reason of a {@value #PATTERN} or a key of {@value #PATTERN_PROPERTIES} that does not compile. */
    static final String NOT_A_PATTERN = "not a regular expression that compiles";

    /** The keywords whose value is a literal JSON value, never a schema. */
    private static final List<String> LITERALS = List.of("const", "enum", "default", "examples");

    /**
     * The keywords whose value is an object of names to values that are no schema: to arrays of property names
     * ({@code dependentRequired}) and to booleans ({@code $vocabulary}). Among the keywords of Draft 2020-12 that
     * {@code dev.harrel:json-schema} 1.9.1 defines ({@code Keyword}), these and {@link #LITERALS} are the ones whose
     * value may be an object that is no schema; every other one holds a schema, a map or list of schemas, a string, a
     * number, a boolean or an array of strings. {@code dependencies} of Draft-07 is not evaluated under Draft 2020-12
     * and counts as a keyword the dialect does not define.
     */
    private static final List<String> VALUE_MAPS = List.of("dependentRequired", "$vocabulary");

    /** The keyword that names the dialect of a schema object. */
    static final String DIALECT_KEYWORD = "$schema";

    /** The reason of a schema object that names another dialect than Draft 2020-12; it quotes nothing of the schema. */
    static final String OTHER_DIALECT = DIALECT_KEYWORD + ": not the dialect Draft 2020-12";

    /** The reason of a schema that applies itself to the same value without end. */
    static final String IN_PLACE_CYCLE =
            "a reference cycle that returns to the same value without descending into a child value";

    /** The reason of a schema whose chain of schemas applied to the same value exceeds the bound. */
    static final String IN_PLACE_CHAIN = "a chain of schemas applied to the same value longer than "
            + InPlaceCycles.MAX_IN_PLACE_CHAIN;

    /**
     * The keywords whose sub-schemas decide between alternatives or conditions; {@code required} in them cannot be
     * deferred without changing which alternative or condition holds.
     */
    private static final Set<String> CONDITIONAL = Set.of("oneOf", "anyOf", "not", "if", "then", "else", "contains");

    /** The keywords that only hold sub-schemas for references; not part of the schema they are declared in. */
    static final Set<String> DEFINITIONS = Set.of("$defs", "definitions");

    private SchemaChecks() {
    }

    /**
     * Whether a schema object names another dialect than Draft 2020-12, by the rule of the root: the keyword is absent
     * or its value is {@value FormSchema#DIALECT}.
     * <p>
     * Checked against the source of {@code dev.harrel:json-schema} 1.9.1: {@code JsonParser.parseObject} reads
     * {@code $schema} of every object below the root. One that also holds the id keyword of the named dialect is
     * parsed, with everything below it, as an embedded schema of that dialect: {@code JsonParser.parseEvaluators} then
     * leaves out every keyword beside a {@code $ref} for a dialect up to Draft 7, and the evaluator factory of the
     * older dialect makes no evaluator for a keyword it does not know, while the checks of this module read the file
     * as Draft 2020-12. A limit, a person field or a link field declared there would be checked by nothing. An object
     * without an id is refused all the same, so no reader of the schema takes its keyword for one that holds.
     */
    private static boolean namesAnotherDialect(Map<?, ?> schemaObject) {
        return schemaObject.containsKey(DIALECT_KEYWORD) && !FormSchema.DIALECT.equals(schemaObject.get(DIALECT_KEYWORD));
    }

    /**
     * Whether an object that encloses a schema object names another dialect. The validator descends into the value of
     * every keyword, one it does not know included, so an embedded schema of another dialect can enclose a schema that
     * only a reference selects. Such an object may be a map of named sub-schemas, whose key {@code $schema} is a name:
     * only a text counts here.
     */
    private static boolean enclosesInAnotherDialect(Map<?, ?> enclosing) {
        return enclosing.get(DIALECT_KEYWORD) instanceof String dialect && !FormSchema.DIALECT.equals(dialect);
    }

    /**
     * Checks a schema file: first the dialect every schema object names, then for a cycle of schemas applied to the
     * same value and for a chain of them longer than {@value InPlaceCycles#MAX_IN_PLACE_CHAIN}, then the root and its
     * sub-schemas, then for a reference to an object that is no schema, then the schemas only a reference selects.
     *
     * @param resources the resources of the file, against which references are resolved
     * @param root      the root of the schema file
     * @param schemas   the schema objects of the file, {@link SchemaResources#schemaObjects()}
     * @return the problem, or {@code null} when there is none
     */
    static @Nullable String problem(SchemaResources resources, Map<?, ?> root, List<Map<?, ?>> schemas) {
        if (schemas.stream().anyMatch(schema -> namesAnotherDialect(schema)
                || resources.enclosing(schema).stream().anyMatch(SchemaChecks::enclosesInAnotherDialect))) {
            return OTHER_DIALECT;
        }
        switch (InPlaceCycles.find(resources, schemas)) {
            case CYCLE -> {
                return IN_PLACE_CYCLE;
            }
            case CHAIN_TOO_LONG -> {
                return IN_PLACE_CHAIN;
            }
            case NONE -> {
                // no cycle and no chain beyond the bound: the other checks follow
            }
        }
        @Nullable String problem = checkSubSchemas(resources, root, false, true);
        if (problem == null) {
            problem = checkValueTargets(resources, schemas);
        }
        List<Map<?, ?>> properties = FormSchema.subSchemas(PROPERTIES, root.get(PROPERTIES));
        Set<Object> topLevelProperties = FormSchema.identitySet();
        topLevelProperties.addAll(properties);
        for (int index = 0; problem == null && index < schemas.size(); index++) {
            Map<?, ?> schema = schemas.get(index);
            problem = checkReferenced(resources, schema, topLevelProperties.contains(schema));
        }
        if (problem == null && properties.stream()
                .filter(property -> Boolean.TRUE.equals(property.get(FormSchema.TITLE))).count() > 1) {
            problem = SECOND_TITLE;
        }
        if (problem == null && new SchemaFields(resources).holdsUnreachableMark(root)) {
            problem = MARKS_NO_FIELD;
        }
        Set<Object> schemaObjects = FormSchema.identitySet();
        schemaObjects.addAll(schemas);
        for (int index = 0; problem == null && index < schemas.size(); index++) {
            problem = checkPatterns(resources, root, schemaObjects, schemas.get(index));
        }
        return problem;
    }

    /**
     * Compiles the string value of {@value #PATTERN} and every key of {@value #PATTERN_PROPERTIES} of a schema with
     * {@link Pattern#compile(String)}, without flags, as the validator compiles them, and refuses one that does not
     * compile. Checked against the source of {@code dev.harrel:json-schema} 1.9.1: {@code PatternEvaluator} and
     * {@code PatternPropertiesEvaluator} compile with {@code java.util.regex.Pattern.compile} and no flags, and
     * {@code AbstractEvaluatorFactory.create} catches the exception of an evaluator that cannot be created and drops
     * the keyword, so the validator would not enforce a pattern that does not compile; {@code format: regex} of the
     * meta-schema is an annotation only. Refused at parse, no validation and no walk of {@code required}
     * ({@link MandatoryFields}, {@link EvaluatedLocations}) ever meets a pattern that does not compile.
     *
     * @param resources     the resources of the file, which give the JSON Pointer of the schema
     * @param root          the root of the schema file, from which that pointer is walked
     * @param schemaObjects the schema objects of the file, compared by identity
     * @param schema        the schema whose patterns are checked
     * @return the reason naming the keyword location, the JSON Pointer of the schema with the keyword in which every
     *         key of an enclosing {@value #PATTERN_PROPERTIES} is {@code *} ({@link #withoutPatternKeys}), and never a
     *         pattern; {@code null} when every pattern compiles
     */
    private static @Nullable String checkPatterns(SchemaResources resources, Map<?, ?> root, Set<Object> schemaObjects,
            Map<?, ?> schema) {
        String location = location(resources, root, schemaObjects, schema);
        if (schema.get(PATTERN) instanceof String pattern && !compiles(pattern)) {
            return location + "/" + PATTERN + ": " + NOT_A_PATTERN;
        }
        if (schema.get(PATTERN_PROPERTIES) instanceof Map<?, ?> patterns) {
            for (Object key : patterns.keySet()) {
                if (key instanceof String pattern && !compiles(pattern)) {
                    return location + "/" + PATTERN_PROPERTIES + ": a key " + NOT_A_PATTERN;
                }
            }
        }
        return null;
    }

    /**
     * The locations of schema objects as a reason or a result names them: the JSON Pointer of each within the file,
     * every key of an enclosing {@value #PATTERN_PROPERTIES} named {@code *}.
     *
     * @param resources the resources of the file
     * @param root      the root of the schema file
     * @param schemas   schema objects of the file
     * @return the location of each, empty for the root
     */
    static List<String> locations(SchemaResources resources, Map<?, ?> root, List<Map<?, ?>> schemas) {
        Set<Object> schemaObjects = FormSchema.identitySet();
        schemaObjects.addAll(resources.schemaObjects());
        return schemas.stream().map(schema -> location(resources, root, schemaObjects, schema)).toList();
    }

    private static String location(SchemaResources resources, Map<?, ?> root, Set<Object> schemaObjects,
            Map<?, ?> schema) {
        @Nullable String pointer = resources.pointerOf(schema);
        return pointer == null ? "" : withoutPatternKeys(root, schemaObjects, pointer);
    }

    /**
     * A JSON Pointer with every key of an enclosing {@value #PATTERN_PROPERTIES} keyword replaced by {@code *}: such a
     * key is a pattern of the schema, which a reason never names (GDR-NFR-3). The pointer is walked from the root over
     * the values of the file, so a segment counts as the keyword {@value #PATTERN_PROPERTIES} only where the object
     * that holds it is a schema object; a member that only has the name, such as a property or an entry of
     * {@code $defs} named {@value #PATTERN_PROPERTIES}, is a name like any other, and the segment after it is not
     * replaced for that.
     *
     * @param root          the root of the schema file
     * @param schemaObjects the schema objects of the file, compared by identity
     * @param pointer       a JSON Pointer of the file, {@code ""} for the root
     * @return the pointer with those segments replaced
     */
    private static String withoutPatternKeys(Map<?, ?> root, Set<Object> schemaObjects, String pointer) {
        if (pointer.isEmpty()) {
            return pointer;
        }
        StringBuilder location = new StringBuilder();
        @Nullable Object node = root;
        boolean key = false;
        for (String segment : pointer.substring(1).split("/", -1)) {
            location.append('/').append(key ? "*" : segment);
            key = schemaObjects.contains(node)
                    && PATTERN_PROPERTIES.equals(SchemaResources.decodeSegment(segment));
            node = SchemaResources.child(node, segment);
        }
        return location.toString();
    }

    /** Whether a text compiles as a regular expression of {@link Pattern}, without flags. */
    private static boolean compiles(String pattern) {
        try {
            Pattern.compile(pattern);
            return true;
        } catch (PatternSyntaxException _) {
            return false;
        }
    }

    /**
     * Checks a schema and its sub-schemas: references within the file only and selecting a schema,
     * {@value FormSchema#SPLIT} only as a boolean on a top-level property of type {@code object},
     * {@value FormSchema#TITLE} only as a boolean on a top-level property of type {@code string}, {@code required}
     * only as an array of unique strings and never in a sub-schema of a {@linkplain #CONDITIONAL conditional keyword},
     * also not through a reference.
     */
    private static @Nullable String checkSubSchemas(SchemaResources resources, Map<?, ?> schema,
            boolean topLevelProperty, boolean root) {
        @Nullable String problem = checkOwn(resources, schema, topLevelProperty);
        if (problem != null) {
            return problem;
        }
        for (Map.Entry<?, ?> entry : schema.entrySet()) {
            Object keyword = entry.getKey();
            for (Map<?, ?> subSchema : FormSchema.subSchemas(keyword, entry.getValue())) {
                problem = checkSubSchemas(resources, subSchema, root && PROPERTIES.equals(keyword), false);
                if (problem == null) {
                    problem = checkConditional(resources, keyword, subSchema);
                }
                if (problem != null) {
                    return problem;
                }
            }
        }
        return null;
    }

    /**
     * Checks one schema object of the file as {@link #checkSubSchemas} checks a sub-schema, without descending: its
     * references, {@value FormSchema#SPLIT}, {@value FormSchema#TITLE}, its {@code required} and the {@code required}
     * of its conditional sub-schemas. A schema that only a reference selects is reached this way, also one under a
     * keyword the dialect does not define, so that neither annotation keyword can escape its check there.
     *
     * @param topLevelProperty whether the schema is the schema of a top-level property, where {@value FormSchema#SPLIT}
     *                         and {@value FormSchema#TITLE} {@code true} are allowed
     */
    private static @Nullable String checkReferenced(SchemaResources resources, Map<?, ?> schema,
            boolean topLevelProperty) {
        @Nullable String problem = checkOwn(resources, schema, topLevelProperty);
        for (String keyword : CONDITIONAL) {
            for (Map<?, ?> subSchema : FormSchema.subSchemas(keyword, schema.get(keyword))) {
                if (problem == null) {
                    problem = checkConditional(resources, keyword, subSchema);
                }
            }
        }
        return problem;
    }

    /**
     * Checks the keywords of one schema object that the library reads itself: its references, the keywords and the
     * {@code format} values with the reserved prefix, the annotation keywords and {@code required}.
     *
     * @param topLevelProperty whether the schema is the schema of a top-level property
     * @return the first problem, or {@code null} when there is none
     */
    private static @Nullable String checkOwn(SchemaResources resources, Map<?, ?> schema, boolean topLevelProperty) {
        @Nullable String problem = checkReferences(resources, schema);
        if (problem == null) {
            problem = checkPrefix(schema);
        }
        if (problem == null) {
            problem = checkMark(schema, FormSchema.SPLIT, "object", topLevelProperty);
        }
        if (problem == null) {
            problem = checkMark(schema, FormSchema.TITLE, "string", topLevelProperty);
        }
        if (problem == null && schema.containsKey(FormSchema.PERSONAL)
                && !(schema.get(FormSchema.PERSONAL) instanceof Boolean)) {
            problem = FormSchema.PERSONAL + NOT_A_BOOLEAN;
        }
        if (problem == null) {
            problem = checkCatalogs(schema);
        }
        if (problem == null) {
            problem = checkRequired(schema);
        }
        return problem;
    }

    /**
     * Checks the keyword {@value FormSchema#CATALOGS} (GDR-FORMS-12): a non-empty array of unique strings, each the
     * name of a catalog as a catalog link spells it, in a schema object whose {@code format} is
     * {@value LinkFields#LINK_FORMAT}. The validator applies the format and the restriction together only when one
     * schema object declares both, so the keyword anywhere else would restrict nothing and say nothing.
     *
     * @return the problem, or {@code null} for a schema without the keyword or with an accepted one
     */
    private static @Nullable String checkCatalogs(Map<?, ?> schema) {
        if (!schema.containsKey(FormSchema.CATALOGS)) {
            return null;
        }
        boolean names = schema.get(FormSchema.CATALOGS) instanceof List<?> list && !list.isEmpty()
                && list.stream().allMatch(name -> name instanceof String text && TypedLink.NAME.matcher(text).matches())
                && new HashSet<>(list).size() == list.size();
        if (!names) {
            return NO_CATALOG_NAMES;
        }
        return LinkFields.LINK_FORMAT.equals(schema.get(FORMAT)) ? null : CATALOGS_WITHOUT_LINK;
    }

    /**
     * Refuses what a schema object spells with the reserved prefix {@value #RESERVED_PREFIX} and the library does not
     * define (GDR-FORMS-2): a keyword other than {@value FormSchema#SPLIT}, {@value FormSchema#TITLE},
     * {@value FormSchema#CATALOGS} and {@value FormSchema#PERSONAL}, and a {@code format} other than {@value LinkFields#LINK_FORMAT},
     * {@value LinkFields#PERSON_FORMAT} and {@value LinkFields#TAG_FORMAT}. A validator
     * ignores a keyword and a format it does not know, so a misspelt one would otherwise change nothing and say
     * nothing. Only the keywords of a schema object are looked at: a property may be named with the prefix. The
     * problem quotes nothing of the schema.
     *
     * @return the problem, or {@code null} when there is none
     */
    private static @Nullable String checkPrefix(Map<?, ?> schema) {
        for (Object keyword : schema.keySet()) {
            if (keyword instanceof String name && name.startsWith(RESERVED_PREFIX)
                    && !FormSchema.KEYWORDS.contains(name)) {
                return UNKNOWN_KEYWORD;
            }
        }
        return schema.get(FORMAT) instanceof String format && format.startsWith(RESERVED_PREFIX)
                && !LinkFields.FORMATS.contains(format) ? UNKNOWN_FORMAT : null;
    }

    private static @Nullable String checkConditional(SchemaResources resources, Object keyword, Map<?, ?> subSchema) {
        if (CONDITIONAL.contains(keyword) && holdsRequired(resources, subSchema, FormSchema.identitySet())) {
            return REQUIRED + ": not allowed under " + keyword + ", where it cannot be deferred";
        }
        return null;
    }

    /**
     * Tells whether a schema holds the keyword {@code required}: itself, in a sub-schema or in a schema it references
     * within the file. The definitions of a schema count only where they are referenced.
     * <p>
     * The walk runs over an explicit stack, not the thread stack: a chain of sub-schemas and references is as long as
     * the file makes it, for example 55,000 flat {@code $defs} each reaching the next through
     * {@code properties} and {@code $ref}, and each schema is looked at once, so the walk is linear in the schemas of
     * the file and ends in an answer, never in a {@link StackOverflowError}.
     *
     * @param visited the schemas already looked at, compared by identity, so that a reference cycle ends
     */
    static boolean holdsRequired(SchemaResources resources, Map<?, ?> schema, Set<Object> visited) {
        Deque<Map<?, ?>> pending = new ArrayDeque<>();
        pending.push(schema);
        while (!pending.isEmpty()) {
            Map<?, ?> current = pending.pop();
            if (!visited.add(current)) {
                continue;
            }
            if (current.containsKey(REQUIRED)) {
                return true;
            }
            for (Map.Entry<?, ?> entry : current.entrySet()) {
                if (!DEFINITIONS.contains(entry.getKey())) {
                    FormSchema.subSchemas(entry.getKey(), entry.getValue()).forEach(pending::push);
                }
            }
            FormSchema.targets(resources, current).forEach(pending::push);
        }
        return false;
    }

    /**
     * Refuses a reference that selects no resource of the file, one whose fragment holds a {@code +}
     * ({@link SchemaResources#fragmentHoldsPlus(String)}), and one whose fragment selects no object or boolean schema
     * within it, such as {@code #/$defs/missing} or a pointer to a string.
     */
    private static @Nullable String checkReferences(SchemaResources resources, Map<?, ?> schema) {
        for (String reference : FormSchema.REFERENCES) {
            if (!(schema.get(reference) instanceof String target)) {
                continue;
            }
            if (!resources.withinFile(schema, target)) {
                return reference + ": a reference outside the schema file";
            }
            if (SchemaResources.fragmentHoldsPlus(target)) {
                return reference + ": a fragment with a plus sign, which the validator decodes as a space";
            }
            @Nullable Object selected = resources.resolve(schema, target);
            if (!(selected instanceof Map<?, ?>) && !(selected instanceof Boolean)) {
                return reference + ": a reference that selects no schema of the file";
            }
        }
        return null;
    }

    /**
     * Refuses a reference that may select an object that is no schema in the file as written: an object inside the
     * value of {@code const}, {@code enum}, {@code default} or {@code examples} ({@link #LITERALS}), the value of
     * {@code dependentRequired} or {@code $vocabulary} or an object inside it ({@link #VALUE_MAPS}), or the map of a
     * keyword of {@link FormSchema#SCHEMA_MAPS} itself, whose values are schemas but which is none. Each target of
     * {@link SchemaResources#targets(Map, String)} counts, those of the dynamic scope of a {@code $dynamicRef} included.
     * The target would become a schema object, from which {@code required} is removed for
     * {@link SchemaValidator#validate(FormSchema, Map)}, so validation would read a literal, the names a property
     * requires, a vocabulary or the sub-schemas of a keyword other than as written. Refusing it keeps each as written;
     * a reference to the schema that holds the keyword stays valid. Every array and string such a reference could
     * select instead is already refused as no schema by {@link #checkReferences}.
     */
    private static @Nullable String checkValueTargets(SchemaResources resources, List<Map<?, ?>> schemas) {
        Set<Object> literals = valueObjects(schemas, LITERALS);
        Set<Object> keywordValues = valueObjects(schemas, VALUE_MAPS);
        schemas.forEach(schema -> addSchemaMaps(keywordValues, schema));
        for (Map<?, ?> schema : schemas) {
            @Nullable String refused = valueTargetReason(resources, schema, literals, keywordValues);
            if (refused != null) {
                return refused;
            }
        }
        return null;
    }

    /** Adds the map of each keyword of {@link FormSchema#SCHEMA_MAPS} that the schema holds. */
    private static void addSchemaMaps(Set<Object> keywordValues, Map<?, ?> schema) {
        for (String keyword : FormSchema.SCHEMA_MAPS) {
            if (schema.get(keyword) instanceof Map<?, ?> named) {
                keywordValues.add(named);
            }
        }
    }

    /** The reason to refuse a reference of the schema that selects a literal or a keyword value, or {@code null}. */
    private static @Nullable String valueTargetReason(SchemaResources resources, Map<?, ?> schema,
            Set<Object> literals, Set<Object> keywordValues) {
        for (String reference : FormSchema.REFERENCES) {
            for (Map<?, ?> target : resources.targets(schema, reference)) {
                if (literals.contains(target)) {
                    return reference + ": a reference into the value of const, enum, default or examples";
                }
                if (keywordValues.contains(target)) {
                    return reference + ": a reference into the value of dependentRequired or $vocabulary, "
                            + "or to a map of named sub-schemas";
                }
            }
        }
        return null;
    }

    /**
     * Every object within the value of one of the keywords of a schema, compared by identity; walked with an explicit
     * stack.
     */
    private static Set<Object> valueObjects(List<Map<?, ?>> schemas, List<String> keywords) {
        Set<Object> found = FormSchema.identitySet();
        Deque<Object> pending = new ArrayDeque<>();
        for (Map<?, ?> schema : schemas) {
            keywords.forEach(keyword -> pushContainer(pending, schema.get(keyword)));
        }
        while (!pending.isEmpty()) {
            Object value = pending.pop();
            if (value instanceof Map<?, ?> map && found.add(map)) {
                map.values().forEach(child -> pushContainer(pending, child));
            } else if (value instanceof List<?> list) {
                list.forEach(child -> pushContainer(pending, child));
            }
        }
        return found;
    }

    /** Pushes a value that is an object or an array; a scalar and {@code null} hold no object. */
    private static void pushContainer(Deque<Object> pending, @Nullable Object value) {
        if (value instanceof Map<?, ?> map) {
            pending.push(map);
        } else if (value instanceof List<?> list) {
            pending.push(list);
        }
    }

    /**
     * Refuses a schema that declares the reserved key {@value DocumentLayout#RESERVED_KEY} as a property of the
     * document or of a split part (GDR-FORMS-3): the library keeps the state of the workflow, the attached files and
     * the completion of a stage under that key, and the validator never sees it. A property counts where the root or
     * the schema of a split property names it in {@code properties} or {@code required}, itself or through a schema
     * it references or lists in {@code allOf}.
     *
     * @param resources the resources of the file, against which references are resolved
     * @param root      the root of the schema file
     * @return the reason, or {@code null} when the schema leaves the reserved key alone
     */
    static @Nullable String checkReserved(SchemaResources resources, Map<?, ?> root) {
        if (declaresReserved(resources, root, FormSchema.identitySet())) {
            return RESERVED;
        }
        if (root.get(PROPERTIES) instanceof Map<?, ?> properties) {
            for (Object property : properties.values()) {
                if (property instanceof Map<?, ?> part && Boolean.TRUE.equals(part.get(FormSchema.SPLIT))
                        && declaresReserved(resources, part, FormSchema.identitySet())) {
                    return RESERVED;
                }
            }
        }
        return null;
    }

    /**
     * Whether a schema names the reserved key, itself or in a schema it applies to the same value: a referenced one,
     * or a sub-schema of a keyword of {@link InPlaceCycles#IN_PLACE}, whichever branch the data would take. A schema
     * of a property is a schema of another value and is not followed.
     */
    private static boolean declaresReserved(SchemaResources resources, Map<?, ?> schema, Set<Object> visited) {
        Deque<Map<?, ?>> pending = new ArrayDeque<>();
        pending.push(schema);
        while (!pending.isEmpty()) {
            Map<?, ?> current = pending.pop();
            if (!visited.add(current)) {
                continue;
            }
            if (current.get(PROPERTIES) instanceof Map<?, ?> properties
                    && properties.containsKey(DocumentLayout.RESERVED_KEY)) {
                return true;
            }
            if (current.get(REQUIRED) instanceof List<?> names && names.contains(DocumentLayout.RESERVED_KEY)) {
                return true;
            }
            FormSchema.targets(resources, current).forEach(pending::push);
            for (String keyword : InPlaceCycles.IN_PLACE) {
                FormSchema.subSchemas(keyword, current.get(keyword)).forEach(pending::push);
            }
        }
        return false;
    }

    /**
     * Checks an annotation keyword of the library, {@value FormSchema#SPLIT} or {@value FormSchema#TITLE}: its value
     * is a boolean, and it is {@code true} only on a top-level property of the type the keyword marks. The reason
     * quotes nothing of the schema.
     *
     * @param schema           a schema object of the file
     * @param keyword          the annotation keyword
     * @param type             the {@code type} of a property the keyword may mark
     * @param topLevelProperty whether the schema is the schema of a top-level property
     * @return the reason, or {@code null} for a schema without the keyword or with an accepted one
     */
    private static @Nullable String checkMark(Map<?, ?> schema, String keyword, String type,
            boolean topLevelProperty) {
        if (!schema.containsKey(keyword)) {
            return null;
        }
        @Nullable Object mark = schema.get(keyword);
        if (!(mark instanceof Boolean)) {
            return keyword + NOT_A_BOOLEAN;
        }
        if (Boolean.TRUE.equals(mark) && !(topLevelProperty && type.equals(schema.get("type")))) {
            return keyword + ": only on a top-level property of type " + type;
        }
        return null;
    }

    /**
     * Checks the keyword {@code required}, which the validator never sees, because validation evaluates the schema
     * without it: it must be an array of unique strings. The reason quotes nothing of the schema.
     */
    private static @Nullable String checkRequired(Map<?, ?> schema) {
        if (!schema.containsKey(REQUIRED)) {
            return null;
        }
        if (schema.get(REQUIRED) instanceof List<?> names && names.stream().allMatch(String.class::isInstance)
                && new HashSet<>(names).size() == names.size()) {
            return null;
        }
        return REQUIRED + ": not an array of unique strings";
    }
}
