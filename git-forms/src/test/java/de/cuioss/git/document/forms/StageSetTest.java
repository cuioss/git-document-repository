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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Period;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;
import java.util.stream.Stream;


import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.TypedGenerator;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The file of the stages and deadlines of a workflow (GDR-FORMS-5, GDR-FORMS-6): the default deadlines, a file with
 * deadlines of its own, every refusal at load as the passed-on {@link StoreOutcome#MALFORMED} naming the file, the
 * key path and the rule, and the refusal of {@link DocumentDefinition#of} for a deadline whose state the unit of the
 * kind does not have. No detail carries a configured value (GDR-NFR-3).
 * <p>
 * The default deadlines and the rules are literals, being the contract; the names of states and fields are generated
 * from upper-case letters, which no fixed text of a detail contains. The stages are held in
 * {@link WorkflowStagesTest}.
 */
@EnableGeneratorController
@DisplayName("StageSet (GDR-FORMS-5, GDR-FORMS-6)")
class StageSetTest {

    private static final String PATH = TestWorkflow.STAGES_PATH;

    private static final TypedGenerator<String> NAMES =
            Generators.uniqueValues(Generators.strings("ABCDEFGHIJKLMNOPQRSTUVWXYZ", 12, 20));

    /** A run of upper-case letters as long as a generated name, which no fixed text of a detail holds. */
    private static final Pattern GENERATED = Pattern.compile("[A-Z]{12,}");

    private static String name() {
        return NAMES.next();
    }

    private static String key() {
        return name().toLowerCase(Locale.ROOT);
    }

    private static FormsResult<StageSet> parse(String text) {
        return StageSet.parse(PATH, text.getBytes(StandardCharsets.UTF_8));
    }

    private static StageSet stageSet(String text) {
        var result = parse(text);
        assertTrue(result.isOk(), () -> "the file is read: " + result.detail());
        return Objects.requireNonNull(result.value(), "a success carries the stages and deadlines");
    }

    private static FormsResult<DocumentDefinition> defined(StageSet stages) {
        return DocumentDefinition.of(DocumentTransitionsTest.perDocument(), DocumentTransitionsTest.schema(),
                TestWorkflow.defaults().units(), stages, DocumentTransitionsTest.template());
    }

    @Test
    @DisplayName("GDR-FORMS-5: the default deadlines are the two of the default workflow, unevaluated, without stages")
    void defaults() {
        var stages = StageSet.defaultStages();

        assertAll(
                () -> assertEquals(List.of(new Deadline("review", new Deadline.Within(Period.ofDays(14)), null),
                                new Deadline("approved", new Deadline.ReviewInterval(Period.ofYears(1)), null)),
                        stages.deadlines(), "the deadlines"),
                () -> assertEquals(List.of(), stages.stages(), "no stages"),
                () -> assertTrue(defined(stages).isOk(), "they name states of the default unit"));
    }

    @Test
    @DisplayName("GDR-FORMS-5: a workflow without the file has neither stages nor deadlines")
    void none() {
        var stages = StageSet.none();

        assertAll(
                () -> assertEquals(List.of(), stages.deadlines(), "no deadlines"),
                () -> assertEquals(List.of(), stages.stages(), "no stages"),
                () -> assertEquals(List.of(), stageSet("{}").deadlines(), "an empty file has no deadlines either"),
                () -> assertEquals(List.of(), stageSet("x-" + key() + ": 1\n").stages(),
                        "a key of the application at the root is passed over"));
    }

    @Test
    @DisplayName("GDR-FORMS-5: a file with deadlines of its own, every rule of a deadline")
    void ownDeadlines() {
        var open = name();
        var closed = name();
        var field = name();

        var stages = stageSet("""
                deadlines:
                  - { state: %1$s, within: PT12H }
                  - { state: %2$s, field: %3$s }
                """.formatted(open, closed, field));

        assertEquals(List.of(new Deadline(open, new Deadline.Within(Duration.ofHours(12)), null),
                        new Deadline(closed, new Deadline.DateField(field), null)), stages.deadlines(),
                "a duration with a time part and a date field");
    }

    @Test
    @DisplayName("GDR-FORMS-5: an ordinary date-based and time-based duration parse")
    void ordinaryDurations() {
        var state = name();

        var stages = stageSet("""
                deadlines:
                  - { state: %1$s, within: PT36H }
                  - { state: %1$s, review-interval: P30D }
                """.formatted(state));

        assertEquals(List.of(new Deadline(state, new Deadline.Within(Duration.ofHours(36)), null),
                        new Deadline(state, new Deadline.ReviewInterval(Period.ofDays(30)), null)), stages.deadlines(),
                "both durations");
    }

    @Test
    @DisplayName("GDR-FORMS-6: the condition when of a deadline is read in every form, and its absence is null")
    void deadlineWhen() {
        var state = name();
        var value = name();

        var stages = stageSet("""
                deadlines:
                  - { state: %1$s, within: P1D, when: { field: /triage/relevant, equals: true } }
                  - state: %1$s
                    within: P2D
                    when: { any: [ { field: /severity, in: [high, low] }, { all: [ { field: /a~1b, equals: %2$s } ] } ] }
                  - { state: %1$s, within: P3D }
                """.formatted(state, value));

        assertAll(
                () -> assertEquals(new Condition.Equals("/triage/relevant", true),
                        stages.deadlines().getFirst().when(), "a field condition"),
                () -> assertEquals(new Condition.Any(List.of(new Condition.In("/severity", List.of("high", "low")),
                                new Condition.All(List.of(new Condition.Equals("/a~1b", value))))),
                        stages.deadlines().get(1).when(), "any and all with in"),
                () -> assertNull(stages.deadlines().get(2).when(), "no when"));
    }

    static Stream<Arguments> refused() {
        String a = name();
        String b = name();
        return Stream.of(
                Arguments.of("- " + a, "line 1, column 1: a file that is not a mapping"),
                Arguments.of("deadlines: [" + a + "\n", null),
                Arguments.of(key() + ": 1", "the root: unknown key"),
                Arguments.of("states: [" + a + "]", "the root: unknown key"),
                Arguments.of("transitions: []", "the root: unknown key"),
                Arguments.of("deadlines: " + a, "deadlines: not a list"),
                Arguments.of("deadlines: [" + a + "]", "deadlines[0]: not a mapping"),
                Arguments.of("deadlines: [{ state: " + a + ", within: P1D, " + key() + ": 1 }]",
                        "deadlines[0]: unknown key"),
                Arguments.of("deadlines: [{ within: P1D }]", "deadlines[0].state: missing key"),
                Arguments.of("deadlines: [{ state: " + a + ", within: P1D, met-by: \" \" }]",
                        "deadlines[0].met-by: not a non-blank string"),
                Arguments.of("deadlines: [{ state: " + a + ", within: P1D, met-by: \"\" }]",
                        "deadlines[0].met-by: not a non-blank string"),
                Arguments.of("deadlines: [{ state: " + a + " }]",
                        "deadlines[0]: not exactly one of within, review-interval and field"),
                Arguments.of("deadlines: [{ state: " + a + ", within: P1D, field: " + b + " }]",
                        "deadlines[0]: not exactly one of within, review-interval and field"),
                Arguments.of("deadlines: [{ state: " + a + ", within: " + name() + " }]",
                        "deadlines[0].within: not a positive ISO 8601 duration"),
                Arguments.of("deadlines: [{ state: " + a + ", review-interval: P-1D }]",
                        "deadlines[0].review-interval: not a positive ISO 8601 duration"),
                Arguments.of("deadlines: [{ state: " + a + ", within: PT0S }]",
                        "deadlines[0].within: not a positive ISO 8601 duration"),
                Arguments.of("deadlines: [{ state: " + a + ", within: P306783379W }]",
                        "deadlines[0].within: not a positive ISO 8601 duration"),
                Arguments.of("deadlines: [{ state: " + a + ", within: P1W2147483647D }]",
                        "deadlines[0].within: not a positive ISO 8601 duration"),
                Arguments.of("deadlines: [{ state: " + a + ", review-interval: P306783379W }]",
                        "deadlines[0].review-interval: not a positive ISO 8601 duration"),
                Arguments.of("deadlines: [{ state: " + a + ", review-interval: P1W2147483647D }]",
                        "deadlines[0].review-interval: not a positive ISO 8601 duration"),
                Arguments.of("deadlines: [{ state: " + a + ", field: \"\" }]",
                        "deadlines[0].field: not a non-blank string"),
                Arguments.of("deadlines: [{ state: " + a + ", within: P1D, when: " + b + " }]",
                        "deadlines[0].when: not a mapping"),
                Arguments.of("deadlines: [{ state: " + a + ", within: P1D, when: { field: " + b + ", equals: 1 } }]",
                        "deadlines[0].when.field: not a JSON Pointer"),
                Arguments.of("deadlines: [{ state: " + a + ", within: P1D, when: { any: [ { field: /x, equals: ["
                        + b + "] } ] } }]", "deadlines[0].when.any[0].equals: not a scalar"),
                Arguments.of("deadlines: [{ state: " + a + ", within: P1D, when: { all: [] } }]",
                        "deadlines[0].when.all: an empty list"));
    }

    @ParameterizedTest(name = "{1}")
    @MethodSource("refused")
    @DisplayName("GDR-FORMS-5: a file the loader refuses is MALFORMED, naming the key path, never a value")
    void malformed(String text, @Nullable String problem) {
        var result = parse(text);

        assertAll(
                () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.MALFORMED), result.outcome(), "malformed"),
                () -> assertTrue(Objects.requireNonNull(result.detail()).startsWith(PATH + ": "), "the file"),
                () -> {
                    if (problem != null) {
                        assertEquals(PATH + ": " + problem, result.detail(), "the key path and the rule");
                    }
                },
                () -> assertFalse(GENERATED.matcher(Objects.requireNonNull(result.detail())).find(),
                        "no configured name in the detail"));
    }

    @Test
    @DisplayName("GDR-FORMS-5: a deadline whose state the unit of the kind does not have is MALFORMED at the definition")
    void deadlineOfAnUnknownState() {
        var unknown = stageSet("""
                deadlines:
                  - { state: review, within: P1D }
                  - { state: %s, within: P1D }
                """.formatted(name()));

        var result = defined(unknown);

        assertEquals(FormsResult.passOn(StoreResult.of(StoreOutcome.MALFORMED,
                        "deadlines[1].state: names no state of the workflow")), result,
                "refused where the file meets the unit, by the position of the deadline");
    }

    @Test
    @DisplayName("GDR-FORMS-5: a file that is not UTF-8 or too large is MALFORMED")
    void notUtf8OrTooLarge() {
        var notUtf8 = StageSet.parse(PATH, new byte[]{(byte) 0xC3, (byte) 0x28});
        var tooLarge = StageSet.parse(PATH, new byte[StageSet.MAX_FILE_BYTES + 1]);

        assertAll(
                () -> assertEquals(FormsResult.passOn(StoreResult.of(StoreOutcome.MALFORMED, PATH + ": not UTF-8")),
                        notUtf8, "not UTF-8"),
                () -> assertEquals(FormsResult.passOn(StoreResult.of(StoreOutcome.MALFORMED,
                        PATH + ": too large, more than 1048576 bytes")), tooLarge, "too large"));
    }

    @Test
    @DisplayName("GDR-GEN-3: a null argument is refused")
    void nullArguments() {
        String nullText = nullValue();
        byte[] nullContent = nullValue();

        assertAll(
                () -> assertThrows(NullPointerException.class, () -> StageSet.parse(nullText, new byte[0])),
                () -> assertThrows(NullPointerException.class, () -> StageSet.parse(PATH, nullContent)));
    }

    /** Passes {@code null} where the signature forbids it, to exercise the null checks. */
    private static <T> @Nullable T nullValue() {
        return null;
    }
}
