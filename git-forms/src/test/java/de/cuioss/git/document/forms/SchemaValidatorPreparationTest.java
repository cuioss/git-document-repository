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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;


import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * One preparation of the validator per schema (GDR-FORMS-2): {@link FormSchema#parse(String, byte[])} prepares the
 * validator of {@code dev.harrel:json-schema} once, {@link SchemaValidator#validate(FormSchema, Map)} and
 * {@link SchemaValidator#required(FormSchema, Map)} only read it, also where {@code unevaluatedProperties} holds
 * {@code required}, and the one validator serves several threads with the sequential result. The preparation is
 * observed on the schema instances of the test itself, by identity, so no count is shared with another test. A guard
 * notices a preparation inside {@code validate} or {@code required}: after the parse, the test changes the schema
 * without {@code required} the validator was prepared from, so every call that evaluates the one preparation keeps its
 * result, and only a validator prepared again from that schema would return another.
 * <p>
 * The schema is a literal, being the contract; the strings of the data are generated, the length that violates
 * {@code maxLength} follows from the constraint.
 */
@EnableGeneratorController
@DisplayName("SchemaValidator: one preparation per schema (GDR-FORMS-2)")
class SchemaValidatorPreparationTest {

    /**
     * A schema whose {@code unevaluatedProperties} holds {@code required}, so {@code required} applies sub-schemas by the
     * references the preparation registered.
     */
    private static final String SCHEMA = """
            {
              "type": "object",
              "properties": { "title": { "type": "string", "maxLength": 10 } },
              "allOf": [ { "properties": { "entry": { "type": "object" } } } ],
              "unevaluatedProperties": { "type": "object", "required": ["name"] }
            }
            """;

    private static final int CALLS = 10;
    private static final int THREADS = 4;
    private static final Duration DEADLINE = Duration.ofSeconds(30);

    private final SchemaValidator validator = new SchemaValidator();

    /** Data with a title too long, an evaluated {@code entry} and an unevaluated {@code other} that lacks its name. */
    private static Map<String, @Nullable Object> data() {
        Map<String, @Nullable Object> data = new LinkedHashMap<>();
        data.put("title", Generators.letterStrings(11, 30).next());
        data.put("entry", Map.of());
        data.put("other", Map.of());
        return data;
    }

    @Test
    @DisplayName("GDR-FORMS-2: parsing prepares once per schema, validate and required keep that preparation")
    void preparedOnce() {
        var schema = SchemaValidatorTest.schema(SCHEMA);
        var other = SchemaValidatorTest.schema(SCHEMA);
        var prepared = schema.prepared();
        var data = data();

        for (int call = 0; call < CALLS; call++) {
            validator.validate(schema, data);
            validator.required(schema, data);
        }

        assertAll(
                () -> assertNotSame(prepared, other.prepared(), "each parse prepares a validator of its own"),
                () -> assertNotSame(prepared.validator(), other.prepared().validator(),
                        "with a library validator of its own"),
                () -> assertSame(prepared, schema.prepared(),
                        "ten validate and ten required calls keep the one preparation of the schema"),
                () -> assertEquals(validator.validate(other, data), validator.validate(schema, data),
                        "and evaluate as a fresh preparation does"));
    }

    /**
     * The sub-schema at a path of the schema without {@code required} that the validator was prepared from, as the
     * mutable map the schema keeps.
     */
    @SuppressWarnings("unchecked")
    private static Map<String, @Nullable Object> preparedFrom(FormSchema schema, Object... path) {
        Object node = schema.withoutRequired();
        for (Object step : path) {
            node = step instanceof Integer index ? ((List<?>) node).get(index) : ((Map<?, ?>) node).get(step);
        }
        return (Map<String, @Nullable Object>) node;
    }

    @Test
    @DisplayName("GDR-FORMS-2: validate evaluates the preparation of the parse, a re-preparation per call is noticed")
    void validateNeverPreparesAgain() {
        var schema = SchemaValidatorTest.schema(SCHEMA);
        var data = data();
        // the guard: after the one preparation, the schema it was prepared from no longer limits the title; only a
        // validator prepared again from it would accept the long title
        preparedFrom(schema, "properties", "title").put("maxLength", Integer.MAX_VALUE);

        for (int call = 0; call < CALLS; call++) {
            var result = validator.validate(schema, data);

            var invalid = assertInstanceOf(ValidationResult.Invalid.class, result,
                    () -> "the prepared limit of the title still applies: " + result);
            assertEquals(List.of("/title"), invalid.violations().stream().map(Violation::pointer).toList(),
                    "the violation of the prepared maxLength");
        }
    }

    @Test
    @DisplayName("GDR-FORMS-2: required applies the preparation of the parse, a re-preparation per call is noticed")
    void requiredNeverPreparesAgain() {
        var schema = SchemaValidatorTest.schema(SCHEMA);
        var data = data();
        // the guard: after the one preparation, the branch of allOf it was prepared from no longer accepts the entry,
        // so only a validator prepared again from it would leave the entry unevaluated and require its name
        preparedFrom(schema, "allOf", 0, "properties", "entry").put("type", "string");

        for (int call = 0; call < CALLS; call++) {
            assertEquals(new ValidationResult.MandatoryFieldsMissing(List.of("/other/name")),
                    validator.required(schema, data), "the entry stays evaluated by the prepared branch of allOf");
        }
    }

    @Test
    @DisplayName("GDR-FORMS-2: one schema serves several threads with the sequential result")
    void concurrentUse() throws Exception {
        var schema = SchemaValidatorTest.schema(SCHEMA);
        var data = data();
        var expectedValidate = validator.validate(schema, data);
        var expectedRequired = validator.required(schema, data);
        CountDownLatch start = new CountDownLatch(1);
        List<Callable<List<ValidationResult>>> tasks = new ArrayList<>();
        for (int thread = 0; thread < THREADS; thread++) {
            tasks.add(() -> {
                start.await();
                List<ValidationResult> results = new ArrayList<>();
                for (int call = 0; call < CALLS; call++) {
                    results.add(validator.validate(schema, data));
                    results.add(validator.required(schema, data));
                }
                return results;
            });
        }
        List<ValidationResult> results = new ArrayList<>();
        ExecutorService executor = Executors.newFixedThreadPool(THREADS);
        List<Future<List<ValidationResult>>> futures = new ArrayList<>();
        try {
            for (Callable<List<ValidationResult>> task : tasks) {
                futures.add(executor.submit(task));
            }
            start.countDown();
            long deadline = System.nanoTime() + DEADLINE.toNanos();
            for (Future<List<ValidationResult>> future : futures) {
                results.addAll(future.get(Math.max(0, deadline - System.nanoTime()), TimeUnit.NANOSECONDS));
            }
        } finally {
            futures.forEach(future -> future.cancel(true));
            executor.shutdownNow();
            assertTrue(executor.awaitTermination(DEADLINE.toSeconds(), TimeUnit.SECONDS), "the threads end");
        }

        List<ValidationResult> expected = new ArrayList<>();
        for (int index = 0; index < THREADS * CALLS; index++) {
            expected.add(expectedValidate);
            expected.add(expectedRequired);
        }
        assertAll(
                () -> assertEquals(new ValidationResult.Invalid(
                                List.of(new Violation("/title", "must have at most 10 characters"))), expectedValidate,
                        "the sequential result of validate"),
                () -> assertEquals(new ValidationResult.MandatoryFieldsMissing(List.of("/other/name")),
                        expectedRequired, "the sequential result of required"),
                () -> assertEquals(expected, results, "every concurrent call agrees with the sequential result"));
    }
}
