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
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;


import dev.harrel.jsonschema.Annotation;
import dev.harrel.jsonschema.Error;
import dev.harrel.jsonschema.JsonSchemaException;
import dev.harrel.jsonschema.MessageProvider;
import dev.harrel.jsonschema.Validator;
import dev.harrel.jsonschema.ValidatorFactory;
import org.jspecify.annotations.Nullable;

/**
 * Validates data against the JSON Schema of its kind (GDR-FORMS-2), with {@code dev.harrel:json-schema} 1.9.1 in its
 * Draft 2020-12 dialect.
 * <p>
 * {@link #validate(FormSchema, Map)} evaluates every keyword except {@code required}, so that a document with
 * mandatory fields missing can be saved; {@link #required(FormSchema, Map)} checks {@code required} alone, for a
 * transition that leaves the initial state of its workflow and for a finalize. The data is a value of the JSON data model
 * of ADR-0008 as {@link YamlReader} produces it; it reaches the validator through the library's own node type, so no
 * JSON provider is needed.
 * <p>
 * A violation names the JSON Pointer of the failing value (RFC 6901) and a message composed by this class from the
 * failing keyword and the constraint of the schema: a number or a type name, nothing else. The validator's own messages
 * are never used, because they may quote the value of the instance (GDR-NFR-3). A pointer can hold a key of the data, one
 * of a free-form map for example. In a field marked with {@value FormSchema#PERSONAL} it names declared properties and
 * positions only and ends at the object that holds such a key (GDR-FORMS-21).
 * <p>
 * A match against {@code pattern} or a key of {@code patternProperties} is bounded, in the length of the text and in
 * the reads of the whole check ({@link MatchBudget}). When one is refused, the result is {@link
 * ValidationResult.Invalid} with a violation at each such value, or at the object that holds such a property name, and
 * with no other: what the schema says about the rest rests on a match that was not decided.
 * <p>
 * The keyword {@code format} is an annotation only and never asserted: the Draft 2020-12 dialect of the library enables
 * the vocabulary {@code format-annotation}, its default evaluators hold none for {@code format}, and its
 * {@code FormatEvaluatorFactory} is not registered here.
 * <p>
 * The library's validator is prepared once per schema, by {@link FormSchema#parse(String, byte[])}, and kept by the
 * {@link FormSchema}; {@code validate} and {@code required} only read it. That one prepared validator serves every
 * thread, checked against the source of {@code dev.harrel:json-schema} 1.9.1: {@code Validator.validate} creates a new
 * {@code EvaluationContext} per call, which holds all state of one evaluation; the {@code SchemaRegistry} keeps its
 * schemas in a {@code volatile} state over {@code ConcurrentHashMap}s and is written only by
 * {@code JsonParser.parseRootSchema}, under a {@code ReentrantLock}, which runs at preparation and otherwise only for a
 * reference the registry does not hold, which {@link FormSchema#parse(String, byte[])} rules out; and the evaluators of
 * the keywords hold final fields only. This class holds no state of its own; one instance may serve every thread.
 *
 * @since 0.1
 */
public final class SchemaValidator {

    /** The message provider of the library, reduced to the message key: the library's texts are never shown. */
    private static final MessageProvider KEY_ONLY = (key, arguments) -> key;

    /**
     * The URI under which the references to the applied schemas of {@link EvaluatedLocations} are registered, one
     * definition per schema object of the file.
     */
    private static final URI APPLIED = URI.create("https://gdr.invalid/applied");

    /** The keyword whose annotations {@link #evaluate(FormSchema, Map)} returns. */
    private static final String FORMAT = "format";

    private static final String AT_LEAST = "must have at least ";
    private static final String AT_MOST = "must have at most ";

    /**
     * Validates data against a schema, the keyword {@code required} not evaluated. The reserved key
     * {@value DocumentLayout#RESERVED_KEY} at the top level of the data and of every split part is left out before the
     * schema is applied, here and in {@link #required(FormSchema, Map)} (GDR-FORMS-3): what the library keeps under it
     * is no data of the schema, so a schema that closes its properties still accepts a stored document. A
     * {@code pattern} or a key of
     * {@code patternProperties} that does not compile as a regular expression is refused by
     * {@link FormSchema#parse(String, byte[])}, so every pattern this method meets compiles and none throws here.
     *
     * @param schema the schema of the kind
     * @param data   the data of the document
     * @return {@link ValidationResult.Valid}, or {@link ValidationResult.Invalid} with every violation; for a check
     *         beyond its budget ({@link MatchBudget}) with the refused matches only, or with the one violation that
     *         names the limit of the evaluations
     * @throws NullPointerException     if an argument is {@code null}
     * @throws IllegalArgumentException if the data holds a value outside the JSON data model or is nested deeper than
     *                                  128 levels
     */
    public ValidationResult validate(FormSchema schema, Map<String, ?> data) {
        return evaluate(schema, data).validation();
    }

    /**
     * Validates data against a schema as {@link #validate(FormSchema, Map)} does, in the same one evaluation of the
     * prepared validator, and returns the {@code format} annotations of that evaluation with it, for
     * {@link LinkFields}.
     * <p>
     * Checked against the source of {@code dev.harrel:json-schema} 1.9.1: the Draft 2020-12 evaluators hold none for
     * {@code format} ({@code Draft2020EvaluatorFactory}, {@code AbstractEvaluatorFactory.createDefaultEvaluatorsMap}),
     * so a string value of {@code format} gets the {@code AnnotationEvaluator} of {@code AbstractEvaluatorFactory.create},
     * which succeeds with the string as annotation; {@code EvaluationContext.validateAgainstSchema} records it as an
     * {@code Annotation} with the keyword {@code format} and the JSON Pointer of the instance
     * ({@code JsonNode.getJsonPointer}, here {@link DataNode#getJsonPointer()}), and discards every annotation of a
     * schema that fails, so an annotation of a branch of {@code anyOf} or {@code oneOf} the value does not satisfy is
     * gone, while one reached through {@code $ref} or {@code allOf} stays; {@code Validator.Result.getAnnotations}
     * returns them. Only for a valid result are the annotations complete, because a failing root discards them all.
     * Each annotation carries the location of the schema object that declares the keyword
     * ({@code Annotation.getSchemaLocation}), from which the catalogs of {@value FormSchema#CATALOGS} beside the
     * {@code format} are read.
     * As for {@link #validate(FormSchema, Map)}, every pattern of the schema compiles, refused at parse otherwise.
     *
     * @param schema the schema of the kind
     * @param data   the data of the document
     * @return the validation result and, for a {@link ValidationResult.Valid} result, the {@code format} annotations
     *         with a string value, in the order the validator reported them; none for any other result
     * @throws NullPointerException     if an argument is {@code null}
     * @throws IllegalArgumentException if the data holds a value outside the JSON data model or is nested deeper than
     *                                  128 levels
     */
    Evaluation evaluate(FormSchema schema, Map<String, ?> data) {
        Objects.requireNonNull(schema, "schema");
        Objects.requireNonNull(data, "data");
        Prepared prepared = schema.prepared();
        // the data model holds for the whole data, also for the reserved block the validator does not see
        DataNode.requireDataModel(data);
        DataNode root = DataNode.root(Reserved.without(data, schema.splitProperties()));
        MatchBudget budget = MatchBudget.forCheck();
        Validator.Result result = budget.during(() -> prepared.validator().validate(prepared.uri(), root));
        List<Violation> undecided = budget.refusals();
        if (!undecided.isEmpty()) {
            return new Evaluation(new ValidationResult.Invalid(schema.named(undecided, data)), List.of(), false);
        }
        if (result.isValid()) {
            List<FormatAnnotation> formats = new ArrayList<>();
            for (Annotation annotation : result.getAnnotations()) {
                if (FORMAT.equals(annotation.getKeyword()) && annotation.getAnnotation() instanceof String format) {
                    formats.add(new FormatAnnotation(annotation.getInstanceLocation(), format,
                            catalogs(schema, annotation.getSchemaLocation())));
                }
            }
            return new Evaluation(new ValidationResult.Valid(), List.copyOf(formats), true);
        }
        List<Violation> violations = result.getErrors().stream()
                .map(error -> violation(schema, error))
                .toList();
        return new Evaluation(new ValidationResult.Invalid(
                        violations.isEmpty() ? List.of(new Violation("", "does not match the schema"))
                                : schema.named(violations, data)),
                List.of(), true);
    }

    /**
     * The catalogs the schema object at a schema location names with {@value FormSchema#CATALOGS} (GDR-FORMS-12): the
     * sibling of the {@code format} keyword whose annotation the validator reported from that location. The location
     * is read as {@link #constraint} reads the location of an error.
     *
     * @return the names, or none for a schema object without the keyword
     */
    private static List<String> catalogs(FormSchema schema, String schemaLocation) {
        @Nullable Object named = constraint(schema.withoutRequired(), schemaLocation, FormSchema.CATALOGS);
        List<String> catalogs = new ArrayList<>();
        if (named instanceof List<?> names) {
            names.stream().filter(String.class::isInstance).map(String.class::cast).forEach(catalogs::add);
        }
        return catalogs;
    }

    /**
     * Checks the keyword {@code required} of a schema, applying the sub-schemas as JSON Schema Draft 2020-12 applies
     * them: in the schema itself; for every property the data holds, in the sub-schema of {@code properties} that names
     * it, of every pattern of {@code patternProperties} that matches its name (not anchored, as the validator matches
     * it) and of {@code additionalProperties} when neither selects it; for every item of an array, in the entry of
     * {@code prefixItems} at its position and in {@code items} for the items after those of {@code prefixItems}; in every
     * sub-schema of {@code allOf}; in the schema of every entry of {@code dependentSchemas} whose property the data
     * holds; in every schema a {@code $ref} or {@code $dynamicRef} references within the schema file, for example
     * {@code #/$defs/contact}, and for a {@code $dynamicRef} in every schema its dynamic scope may bind it to; and in the
     * sub-schema of {@code unevaluatedProperties} and {@code unevaluatedItems} for
     * exactly the properties and items that Draft 2020-12 treats as unevaluated at its location, where an applied schema
     * evaluates only if the value satisfies it as {@link #validate(FormSchema, Map)} evaluates it. A schema applied a
     * second time to the same value is not walked again; a schema whose references apply a schema to the same value
     * without end is refused by {@link FormSchema#parse(String, byte[])}. A schema with
     * {@code required} under a keyword that decides between alternatives or conditions ({@code oneOf}, {@code anyOf},
     * {@code not}, {@code if}, {@code then}, {@code else}, {@code contains}) is refused by
     * {@link FormSchema#parse(String, byte[])}.
     *
     * @param schema the schema of the kind
     * @param data   the data of the document
     * @return {@link ValidationResult.Valid} when no mandatory field is missing, otherwise
     *         {@link ValidationResult.MandatoryFieldsMissing} with the JSON Pointers of the missing fields, or
     *         {@link ValidationResult.Invalid} when a match against a pattern was refused or the check needs more
     *         evaluations of the schema than its budget holds ({@link MatchBudget})
     * @throws NullPointerException     if an argument is {@code null}
     * @throws IllegalArgumentException if the data holds a value outside the JSON data model or is nested deeper than
     *                                  128 levels, checked before any schema is applied
     */
    public ValidationResult required(FormSchema schema, Map<String, ?> data) {
        Objects.requireNonNull(schema, "schema");
        Objects.requireNonNull(data, "data");
        DataNode.requireDataModel(data);
        MatchBudget budget = MatchBudget.forCheck();
        List<String> found = budget.during(
                () -> MandatoryFields.missing(schema, Reserved.without(data, schema.splitProperties())));
        List<Violation> undecided = budget.refusals();
        if (!undecided.isEmpty()) {
            return new ValidationResult.Invalid(schema.named(undecided, data));
        }
        List<String> missing = MatchBudget.bounded(
                () -> found.stream().map(pointer -> schema.named(pointer, data)).toList());
        return missing.isEmpty() ? new ValidationResult.Valid() : new ValidationResult.MandatoryFieldsMissing(missing);
    }

    /**
     * Prepares the validator of a schema, the one preparation of {@link FormSchema#parse(String, byte[])}: a validator
     * of its own, with the schema without {@code required} registered, each of its schemas marked so that every one
     * counts ({@link CountedEvaluations#marked(Map, Set)}), and one schema of references to every schema
     * object of the file, by which {@link EvaluatedLocations} applies a sub-schema without registering anything later.
     *
     * @param withoutRequired the schema without {@code required}
     * @param resources       the resources of the schema file, which give the JSON Pointer of each schema object
     * @param schemaObjects   the schema objects of the file ({@link SchemaResources#schemaObjects()})
     * @return the prepared validator, or empty when the validator refuses the schema
     */
    static Optional<Prepared> prepare(Map<String, @Nullable Object> withoutRequired, SchemaResources resources,
            List<Map<?, ?>> schemaObjects) {
        try {
            Validator validator = new ValidatorFactory()
                    .withJsonNodeFactory(DataNode.FACTORY)
                    .withMessageProvider(KEY_ONLY)
                    .withEvaluatorFactory(new CountedEvaluations())
                    .createValidator();
            Set<String> pointers = new HashSet<>();
            for (Map<?, ?> schemaObject : schemaObjects) {
                @Nullable String pointer = resources.pointerOf(schemaObject);
                if (pointer != null) {
                    pointers.add(pointer);
                }
            }
            // the errors and annotations name the places of the schema without the marks, which are the same
            DataNode.requireDataModel(withoutRequired);
            URI uri = validator.registerSchema(SchemaResources.BASE,
                    DataNode.rootOfMarked(CountedEvaluations.marked(withoutRequired, pointers)));
            Map<String, @Nullable Object> definitions = new LinkedHashMap<>();
            Map<Object, URI> applied = new IdentityHashMap<>();
            for (Map<?, ?> schemaObject : schemaObjects) {
                @Nullable String pointer = resources.pointerOf(schemaObject);
                if (pointer != null) {
                    String name = String.valueOf(definitions.size());
                    // the fragment is URL-encoded, because the validator decodes the fragment of a reference so
                    String reference = uri + "#" + URLEncoder.encode(pointer, StandardCharsets.UTF_8);
                    definitions.put(name, Map.of("$ref", reference));
                    applied.put(schemaObject, URI.create(APPLIED + "#/$defs/" + name));
                }
            }
            validator.registerSchema(APPLIED, DataNode.root(Map.of("$defs", definitions)));
            return Optional.of(new Prepared(validator, uri, Collections.unmodifiableMap(applied)));
        } catch (JsonSchemaException | IllegalArgumentException _) {
            // dev.harrel:json-schema 1.9.1 (checked against its source) refuses a schema by a JsonSchemaException:
            // InvalidSchemaException against the meta-schema, MetaSchemaResolvingException, SchemaNotFoundException,
            // VocabularyException; and by an IllegalArgumentException for an $id JsonParser rejects or a $id, $schema
            // or $ref text URI.create cannot parse. The message may quote the schema, so it is dropped; every other
            // exception propagates.
            return Optional.empty();
        }
    }

    /** The violation of an error of the library: its instance location and a message of this class. */
    private static Violation violation(FormSchema schema, Error error) {
        // a schema that is false fails by the mark of the module, which stands for no keyword of the file
        @Nullable String keyword = CountedEvaluations.APPLIED.equals(error.getKeyword()) ? null : error.getKeyword();
        @Nullable Object constraint = keyword == null ? null
                : constraint(schema.withoutRequired(), error.getSchemaLocation(), keyword);
        return new Violation(error.getInstanceLocation(), message(keyword, constraint));
    }

    /**
     * The value of the keyword in the schema at the location, or {@code null} when it cannot be found. The fragment is
     * read as a JSON Pointer from the root of the registered schema, also for a keyword inside an embedded schema
     * resource (a schema object with its own {@code $id}): {@code dev.harrel:json-schema} 1.9.1 forms every schema
     * location from the URI of the root and the full JSON Pointer from the root, because
     * {@code SchemaParsingContext.getBaseUri} returns the URI of the root resource, so no lookup per resource is needed.
     */
    private static @Nullable Object constraint(Map<String, @Nullable Object> schema, String location,
            String keyword) {
        String fragment;
        try {
            fragment = URI.create(location).getFragment();
        } catch (IllegalArgumentException _) {
            return null;
        }
        @Nullable Object node = SchemaResources.pointer(schema, fragment == null ? "" : fragment);
        return node instanceof Map<?, ?> map ? map.get(keyword) : null;
    }

    /**
     * Composes the message of a failing keyword. Only a number or a type name of the schema is quoted; nothing of the
     * instance.
     */
    static String message(@Nullable String keyword, @Nullable Object constraint) {
        if (keyword == null) {
            return "is not allowed by the schema";
        }
        String number = constraint instanceof Number ? constraint.toString() : "the limit of the schema";
        @Nullable String bound = boundMessage(keyword, number);
        return bound != null ? bound : constraintMessage(keyword, constraint);
    }

    /** The message of a keyword that bounds a number, a length or a count, or {@code null} for any other keyword. */
    private static @Nullable String boundMessage(String keyword, String number) {
        return switch (keyword) {
            case "minimum" -> "must be at least " + number;
            case "maximum" -> "must be at most " + number;
            case "exclusiveMinimum" -> "must be greater than " + number;
            case "exclusiveMaximum" -> "must be less than " + number;
            case "multipleOf" -> "must be a multiple of " + number;
            case "minLength" -> AT_LEAST + number + " characters";
            case "maxLength" -> AT_MOST + number + " characters";
            case "minItems" -> AT_LEAST + number + " items";
            case "maxItems" -> AT_MOST + number + " items";
            case "minProperties" -> AT_LEAST + number + " properties";
            case "maxProperties" -> AT_MOST + number + " properties";
            case "minContains" -> "must contain at least " + number + " matching items";
            case "maxContains" -> "must contain at most " + number + " matching items";
            default -> null;
        };
    }

    /** The message of a keyword that bounds nothing countable. */
    private static String constraintMessage(String keyword, @Nullable Object constraint) {
        return switch (keyword) {
            case "type" -> "must be of type " + typeNames(constraint);
            case "pattern" -> "must match the pattern of the schema";
            case "enum" -> "must be one of the values the schema lists";
            case "const" -> "must be the value the schema prescribes";
            case "uniqueItems" -> "must not contain duplicate items";
            case "additionalProperties", "unevaluatedProperties" ->
                "must not have properties the schema does not declare";
            case "additionalItems", "unevaluatedItems", "items" ->
                "must not have items the schema does not declare";
            case "dependentRequired" -> "must have the properties the schema requires together";
            case "contains" -> "must contain an item that matches the schema of contains";
            case "propertyNames" -> "must have property names that match the schema of propertyNames";
            case "not" -> "must not match the schema of not";
            case "anyOf" -> "must match at least one schema of anyOf";
            case "oneOf" -> "must match exactly one schema of oneOf";
            case "allOf" -> "must match every schema of allOf";
            case "then", "else" -> "must match the schema of " + keyword;
            case "$ref", "$dynamicRef" -> "must match the referenced schema";
            default -> "must satisfy the keyword " + keyword;
        };
    }

    /** The type names of the keyword {@code type}: one name or a list of names. */
    private static String typeNames(@Nullable Object constraint) {
        List<String> names = new ArrayList<>();
        if (constraint instanceof String name) {
            names.add(name);
        } else if (constraint instanceof List<?> list) {
            list.stream().filter(String.class::isInstance).map(String.class::cast).forEach(names::add);
        }
        return names.isEmpty() ? "the schema" : String.join(" or ", names);
    }

    /**
     * The result of one evaluation of the schema without {@code required}, with its {@code format} annotations.
     *
     * @param validation the result of {@link #validate(FormSchema, Map)}
     * @param formats    the {@code format} annotations of a valid result, in the order the validator reported them;
     *                   empty for any other result
     * @param decided    whether the check was made in full: {@code false} for one beyond its budget
     *                   ({@link MatchBudget}), whose result says only that it was not decided
     */
    record Evaluation(ValidationResult validation, List<FormatAnnotation> formats, boolean decided) {
    }

    /**
     * One {@code format} annotation: a schema that the validator applied to the value at the location declares the
     * format.
     *
     * @param instanceLocation the JSON Pointer (RFC 6901) of the value, encoded; data of the document, never logged
     * @param format           the value of the keyword {@code format}
     * @param catalogs         the catalogs the declaring schema object names with {@value FormSchema#CATALOGS}
     *                         (GDR-FORMS-12), none for a schema object without the keyword
     */
    record FormatAnnotation(String instanceLocation, String format, List<String> catalogs) {

        /** Copies the catalogs. */
        FormatAnnotation {
            catalogs = List.copyOf(catalogs);
        }

        /** An annotation of a schema object that names no catalogs. */
        FormatAnnotation(String instanceLocation, String format) {
            this(instanceLocation, format, List.of());
        }
    }

    /**
     * A validator with the schema registered under its URI, and the URI of the reference to every schema object of the
     * file, by identity. Only read after its preparation, so it may serve every thread.
     *
     * @param validator the validator of the library
     * @param uri       the URI of the schema without {@code required}
     * @param applied   the URI of the reference to each schema object of the file, compared by identity
     */
    record Prepared(Validator validator, URI uri, Map<Object, URI> applied) {

        /**
         * The URI by which the validator applies a schema object of the file.
         *
         * @param schemaObject a schema object of the file
         * @return the URI, or empty for an object that is no schema object of the file
         */
        Optional<URI> appliedUri(Map<?, ?> schemaObject) {
            return Optional.ofNullable(applied.get(schemaObject));
        }
    }
}
