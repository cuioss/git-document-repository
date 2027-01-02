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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;


import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.workflow.conformance.Conformance;
import de.cuioss.workflow.conformance.Run;
import de.cuioss.workflow.model.Clause;
import de.cuioss.workflow.model.Event;
import de.cuioss.workflow.model.Instance;
import de.cuioss.workflow.model.State;
import de.cuioss.workflow.model.Unit;
import de.cuioss.workflow.runtime.Invocation;
import de.cuioss.workflow.runtime.Refusal;
import de.cuioss.workflow.spi.ClauseSpec;
import de.cuioss.workflow.spi.Finding;
import de.cuioss.workflow.spi.Place;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The dialect of the documents (GDR-FORMS-5) under the conformance kit of the workflow engine: the default unit and
 * further units are read, printed back and verified, the runtime answers a repeated call alike and offers what it
 * checks, and a dialect extended by a clause of the application reads that clause, while the standard dialect refuses
 * it and no dialect admits a transition id with the reserved prefix.
 * <p>
 * The units, the keywords of the clauses and the ids of the rules are literals, being the contract.
 */
@DisplayName("DocumentDialect, under the conformance kit (GDR-FORMS-5)")
class DocumentDialectTest {

    private static final Instant NOW = Instant.parse("2026-11-23T12:00:00Z");

    private static final Invocation<Object> INVOCATION = new Invocation<>(
            new ReviewUnit.Subject("p-reviewer", List.of("p-author"), List.of(), "0".repeat(64), false), NOW);

    /** A unit with a clause of the application on a state and one on a transition. */
    private static final String WITH_APPLICATION_CLAUSES = """
            start draft

            state draft
                x-colour grey
                link next finish [noop] ()
                    x-label Finish now
                    do doc.perform
                        performed -> done

            state done terminal done success
                finalized
            """;

    /**
     * A clause of an application: a keyword at its places, whose tokens the application alone reads.
     *
     * @param keyword the keyword
     * @param places  where the clause may stand
     */
    record Free(String keyword, Set<Place> places) implements ClauseSpec {

        @Override
        public List<Finding> check(Clause clause) {
            return List.of();
        }
    }

    private static Conformance<Object, Object> kit() {
        return Conformance.of(DocumentDialect.standard().engine());
    }

    private static DocumentDialect extended() {
        var extended = DocumentDialect.standard().extendedBy(new Free("x-colour", Set.of(Place.STATE)),
                new Free("x-label", Set.of(Place.ACT)));
        assertTrue(extended.isOk(), () -> "the dialect is extended: " + extended.detail());
        return Objects.requireNonNull(extended.value());
    }

    private static Optional<String> clause(List<Clause> clauses, String keyword) {
        return clauses.stream().filter(clause -> clause.keyword().equals(keyword)).map(DocumentDialect::text)
                .findFirst();
    }

    @Test
    @DisplayName("GDR-FORMS-5: the default unit is read, printed back as it is written, and verified")
    void defaultUnit() {
        var kit = kit();

        Unit unit = kit.printsBack("default workflow", DocumentUnits.defaultText());
        Unit review = kit.printsBack("review", ReviewUnit.text());
        kit.verifies(List.of(unit, review));

        assertAll(
                () -> assertEquals(DocumentUnits.defaultUnits().unit().ref(), unit.ref(), "the unit the library ships"),
                () -> assertEquals(DocumentDialect.SCOPE, unit.scope(), "the scope of the dialect"),
                () -> assertEquals(DocumentUnits.defaultUnits().states(),
                        unit.states().stream().map(State::id).toList(), "its states"));
    }

    /** The states of the default unit that have a transition. */
    static Stream<String> statesWithTransitions() {
        var units = DocumentUnits.defaultUnits();
        return units.states().stream().filter(state -> !units.transitions(state).isEmpty());
    }

    @ParameterizedTest(name = "in the state {0}")
    @MethodSource("statesWithTransitions")
    @DisplayName("GDR-FORMS-5: the runtime of the default unit answers a repeated call alike and offers the"
            + " transitions it checks")
    void offersWhatItChecks(String state) {
        var kit = kit();
        Unit unit = kit.reads("default workflow", DocumentUnits.defaultText());
        Run<Object, Object> run = kit.runs(kit.verifies(List.of(unit, kit.reads("review", ReviewUnit.text())))).repeating();
        var instance = DocumentUnits.defaultUnits().instanceIn(state);

        run.offersWhatAdvanceChecks(instance, INVOCATION, _ -> Map.of());

        assertEquals(DocumentUnits.defaultUnits().transitions(state).stream().map(Transition::id).toList(),
                run.offer(instance, INVOCATION).acts().stream().map(offered -> offered.act().id()).toList(),
                "the transitions out of the state, in the order of the unit");
    }

    @Test
    @DisplayName("GDR-FORMS-5: the runtime of the default unit moves a document along its transitions and ends in"
            + " the last state, which offers none")
    void runsTheDefaultUnit() {
        var kit = kit();
        Unit unit = kit.reads("default workflow", DocumentUnits.defaultText());
        Run<Object, Object> run = kit.runs(kit.verifies(List.of(unit, kit.reads("review", ReviewUnit.text())))).repeating();
        var draft = new Instance(unit.ref(), "draft", List.of());

        var edited = Run.resting(run.advance(draft, new Event.Act("draft", "edit", Map.of()), INVOCATION));
        var review = Run.resting(run.advance(edited, new Event.Act("draft", "submit", Map.of()), INVOCATION));
        var approved = Run.resting(run.advance(review, new Event.Act("asked", "finalize", Map.of()), INVOCATION));
        var ended = Run.ended(run.advance(approved, new Event.Act("approved", "supersede", Map.of()), INVOCATION));
        var stale = Run.refused(run.advance(review, new Event.Act("draft", "submit", Map.of()), INVOCATION));
        var unknown = Run.refused(run.advance(draft, new Event.Act("draft", "approve", Map.of()), INVOCATION));

        assertAll(
                () -> assertEquals("draft", edited.state(), "an intermediate-save keeps the state"),
                () -> assertEquals("review", DocumentUnits.documentState(review), "submitted, with the review open"),
                () -> assertEquals("asked", review.state(), "in the state of the review"),
                () -> assertEquals("approved", approved.state(), "finalized"),
                () -> assertEquals("superseded", ended.instance().state(), "the last state"),
                () -> assertEquals("superseded", ended.outcome(), "the outcome of the terminal state"),
                () -> assertEquals(Refusal.Code.STALE_STATE, stale.code(), "an event of another state is stale"),
                () -> assertEquals(Refusal.Code.UNKNOWN_ACT, unknown.code(),
                        "a transition of another state is no act of the state"),
                () -> assertEquals(List.of(), DocumentUnits.defaultUnits().offered("superseded", NOW),
                        "the terminal state offers no transition"));
    }

    @Test
    @DisplayName("GDR-FORMS-5: further units are read, printed stably and verified: one with every clause of the"
            + " dialect, the one of the application")
    void furtherUnits() throws Exception {
        var kit = kit();
        String every = TestWorkflow.text(IntegrityFixtures.withClauses(
                IntegrityFixtures.REOPENING, "approve", "mechanism finalize", "step-up no", "right approve").replace("state approved\n    finalized\n",
                "state approved\n    finalized\n    notify quality/reviewer\n"));
        String application = new String(WorkflowApplicationFileTest.applicationFile(), StandardCharsets.UTF_8);

        String printed = kit.printsStable(TestWorkflow.UNIT_PATH, every);
        Unit read = kit.reads(TestWorkflow.UNIT_PATH, printed);
        Unit ofApplication = kit.reads(WorkflowApplicationFileTest.PATH, kit.printsStable(
                WorkflowApplicationFileTest.PATH, application));
        var units = DocumentUnits.parse(TestWorkflow.UNIT_PATH, printed.getBytes(StandardCharsets.UTF_8));

        assertAll(
                () -> kit.verifies(List.of(ofApplication)),
                () -> assertTrue(units.isOk(), () -> "the printed unit is a unit of a kind: " + units.detail()),
                () -> assertEquals(DocumentUnitsTest.units(every.substring(TestWorkflow.HEAD.length())).transitions(),
                        Objects.requireNonNull(units.value()).transitions(),
                        "the printed unit declares the transitions of the written one"),
                () -> assertEquals(9, read.states().stream().mapToInt(state -> DocumentRules.acts(state).size())
                        .sum(), "the transitions the unit declares"));
    }

    @Test
    @DisplayName("GDR-FORMS-5: a dialect extended by clauses of the application reads them on a state and on a"
            + " transition")
    void extendedByApplicationClauses() {
        var units = DocumentUnits.parse(TestWorkflow.UNIT_PATH,
                TestWorkflow.text(WITH_APPLICATION_CLAUSES).getBytes(StandardCharsets.UTF_8), extended());

        assertTrue(units.isOk(), () -> "the unit is read: " + units.detail());
        var read = Objects.requireNonNull(units.value());
        assertAll(
                () -> assertEquals(Optional.of("grey"), clause(read.stateClauses("draft"), "x-colour"),
                        "the clause of the state"),
                () -> assertEquals(Optional.of("Finish now"), clause(read.transitionClauses("finish"), "x-label"),
                        "the clause of the transition, its words as written"),
                () -> assertEquals(Optional.of(""), clause(read.stateClauses("done"), DocumentDialect.FINALIZED),
                        "beside a clause of the dialect"),
                () -> assertEquals(List.of(), read.stateClauses(DocumentUnitsTest.name()), "no state of the unit"),
                () -> assertEquals(List.of(), read.transitionClauses(DocumentUnitsTest.name()),
                        "no transition of the unit"),
                () -> assertEquals(List.of(new Transition("finish", "draft", "done", Mechanism.FINALIZE, true,
                        null)), read.transitions(), "the transition, which the clauses leave as it is"));
    }

    @Test
    @DisplayName("GDR-FORMS-5: a clause no dialect declares is refused, and a clause out of its place")
    void unknownClauseRefused() {
        String misplaced = WITH_APPLICATION_CLAUSES.replace("        x-label Finish now\n", "")
                .replace("    x-colour grey\n", "    x-label Finish now\n");

        var standard = DocumentUnitsTest.parse(WITH_APPLICATION_CLAUSES);
        var outOfPlace = DocumentUnits.parse(TestWorkflow.UNIT_PATH,
                TestWorkflow.text(misplaced).getBytes(StandardCharsets.UTF_8), extended());

        assertAll(
                () -> DocumentUnitsTest.assertFinding(standard, WITH_APPLICATION_CLAUSES, "x-colour",
                        "dsl.structure", "the standard dialect has no clause of the application"),
                () -> DocumentUnitsTest.assertFinding(outOfPlace, misplaced, "x-label", "dsl.clause-place",
                        "a clause of a transition on a state"));
    }

    @Test
    @DisplayName("GDR-FORMS-5: a dialect is not extended by a keyword it has or by one that is no word")
    void extensionRefused() {
        var taken = DocumentDialect.standard().extendedBy(new Free(DocumentDialect.RIGHT, Set.of(Place.STATE)));
        var noWord = DocumentDialect.standard().extendedBy(new Free("X-Colour", Set.of(Place.STATE)));
        var keyword = DocumentDialect.standard().extendedBy(new Free("state", Set.of(Place.STATE)));

        assertAll(
                () -> assertRefusedDialect(taken, "a keyword of the dialect"),
                () -> assertRefusedDialect(noWord, "a keyword with upper-case letters"),
                () -> assertRefusedDialect(keyword, "a keyword of the text format"));
    }

    private static void assertRefusedDialect(FormsResult<DocumentDialect> result, String message) {
        assertEquals(new FormsResult.PassedOn(StoreOutcome.MALFORMED), result.outcome(), message + ": malformed");
        assertTrue(Objects.requireNonNull(result.detail()).matches("dialect: dialect\\.[a-z-]+(, dialect\\.[a-z-]+)*"),
                () -> message + ": the rules of the dialect and no value: " + result.detail());
    }

    @Test
    @DisplayName("GDR-FORMS-5: a transition id with the prefix gdr- is refused by the standard dialect and by an"
            + " extended one")
    void reservedPrefixRefused() {
        String reserved = WITH_APPLICATION_CLAUSES.replace("link next finish", "link next gdr-finish");
        String plain = reserved.replace("    x-colour grey\n", "").replace("        x-label Finish now\n", "");

        var standard = DocumentUnitsTest.parse(plain);
        var extended = DocumentUnits.parse(TestWorkflow.UNIT_PATH,
                TestWorkflow.text(reserved).getBytes(StandardCharsets.UTF_8), extended());

        assertAll(
                () -> DocumentUnitsTest.assertFinding(standard, plain, "link next gdr-finish",
                        "document.transition-id", "the standard dialect"),
                () -> DocumentUnitsTest.assertFinding(extended, reserved, "link next gdr-finish",
                        "document.transition-id", "an extended dialect"));
    }

    @Test
    @DisplayName("GDR-GEN-3: a null argument is refused")
    void nullArguments() {
        ClauseSpec[] nullClauses = nullValue();
        ClauseSpec nullClause = nullValue();
        var standard = DocumentDialect.standard();

        assertAll(
                () -> assertThrows(NullPointerException.class, () -> standard.extendedBy(nullClauses)),
                () -> assertThrows(NullPointerException.class, () -> standard.extendedBy(nullClause)));
    }

    /** Passes {@code null} where the signature forbids it, to exercise the null checks. */
    private static <T> @Nullable T nullValue() {
        return null;
    }
}
