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

import static de.cuioss.git.document.forms.DocumentUnitsTest.assertFinding;
import static de.cuioss.git.document.forms.IntegrityFixtures.REVIEWED;
import static de.cuioss.git.document.forms.IntegrityFixtures.REVIEWED_ONCE;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.OptionalInt;
import java.util.stream.Stream;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * How a unit calls the review the library ships (GDR-FORMS-20, ADR-0019): the transitions of the calling state, the
 * rights its clauses name, the approvals it asks, and the calls and the reopenings (GDR-FORMS-18) a unit is refused
 * for, each by the place and the rule.
 * <p>
 * The units, the ids and the rules are the contract and kept as literals.
 */
@DisplayName("The review a unit calls (GDR-FORMS-20)")
class ReviewUnitTest {

    private static final String CALL = "    call document.review(approvals = 2)\n";

    @Test
    @DisplayName("GDR-FORMS-20: the acts of the review are the transitions of the state that calls it, with the rights"
            + " its clauses name; an act without one is open")
    void transitionsOfTheReview() {
        var units = TestWorkflow.of(REVIEWED.replace(CALL,
                "    review-right approve approver\n    review-right finalize publisher\n" + CALL)).units();

        assertAll(
                () -> assertEquals(List.of(new Transition("save", "review", "review", Mechanism.SAVE, false, null),
                                new Transition("approve", "review", "review", Mechanism.SAVE, false, "approver"),
                                new Transition("changes", "review", "review", Mechanism.SAVE, false, null),
                                new Transition("finalize", "review", "approved", Mechanism.FINALIZE, true,
                                        "publisher"),
                                new Transition("withdraw", "review", "draft", Mechanism.SAVE, false, null)),
                        units.transitions("review"), "the transitions of the calling state"),
                () -> assertEquals(List.of("draft", "review", "approved"), units.states(),
                        "the state of the review is none of the document"),
                () -> assertEquals(OptionalInt.of(2), units.reviewApprovals(), "the approvals it asks"),
                () -> assertEquals(OptionalInt.empty(), TestWorkflow.of(IntegrityFixtures.WORKFLOW).units()
                        .reviewApprovals(), "a unit without a review"));
    }

    @ParameterizedTest(name = "approvals = {0}")
    @ValueSource(ints = {0, 1, 2})
    @DisplayName("GDR-FORMS-20: a review asks 0, 1 or 2 approvals")
    void approvals(int approvals) {
        var units = TestWorkflow.of(REVIEWED.replace("approvals = 2", "approvals = " + approvals)).units();

        assertEquals(OptionalInt.of(approvals), units.reviewApprovals(), "the number of the call");
    }

    /** The name of a case, the unit, the start of the line of the finding and the rule. */
    static Stream<Arguments> refused() {
        String submit = "    link next submit [noop] ()\n";
        String approvedSave = "            do doc.reopen\n                reopened -> draft\n".replace("            ",
                "        ").replace("                ", "            ");
        return Stream.of(
                Arguments.of("three approvals", REVIEWED.replace("approvals = 2", "approvals = 3"), "call ",
                        "verify.calls"),
                Arguments.of("a call without the approvals", REVIEWED.replace("(approvals = 2)", "()"), "call ",
                        "verify.calls"),
                Arguments.of("an unknown unit", REVIEWED.replace("document.review", "document.other"), "call ",
                        "verify.calls"),
                Arguments.of("an end without a route", REVIEWED.replace("        withdrawn -> draft\n", ""), "call ",
                        "verify.calls"),
                Arguments.of("a finalize into a state that is not finalized",
                        REVIEWED.replace("finalized -> approved", "finalized -> draft"), "state review",
                        "document.review"),
                Arguments.of("a withdrawal into a finalized state",
                        REVIEWED.replace("withdrawn -> draft", "withdrawn -> approved"), "state review",
                        "document.review"),
                Arguments.of("a withdrawal into the review itself",
                        REVIEWED.replace("withdrawn -> draft", "withdrawn -> review"), "state review",
                        "document.review"),
                Arguments.of("a finalized state that calls it", REVIEWED.replace(CALL, "    finalized\n" + CALL),
                        "state review", "document.review"),
                Arguments.of("a second state that calls it", REVIEWED.replace("state approved\n", """
                        state again
                            call document.review(approvals = 2)
                                finalized -> approved
                                withdrawn -> draft

                        state approved
                        """).replace("        withdrawn -> draft\n\nstate again",
                        "        withdrawn -> again\n\nstate again"), "state again", "document.review"),
                Arguments.of("a finalize past the review", REVIEWED_ONCE.replace(submit, """
                            link next publish [noop] ()
                                do doc.perform
                                    performed -> approved
                        """ + submit), "link next publish", "document.review"),
                Arguments.of("a save into a finalized state past the review", REVIEWED_ONCE.replace(submit, """
                            link next publish [noop] ()
                                mechanism save
                                do doc.perform
                                    performed -> approved
                        """ + submit), "link next publish", "document.review"),
                Arguments.of("a transition with the id of an act of the review",
                        REVIEWED.replace("link next submit", "link next approve"), "link next approve",
                        "document.transition-id"),
                Arguments.of("a right of the review on another state", REVIEWED.replace("state draft\n",
                        "state draft\n    review-right approve approver\n"), "review-right", "document.review"),
                Arguments.of("a right of an act the review has not", REVIEWED.replace(CALL,
                        "    review-right publish approver\n" + CALL), "review-right", "document.clause"),
                Arguments.of("a right of the review without a name", REVIEWED.replace(CALL,
                        "    review-right approve\n" + CALL), "review-right", "document.clause"),
                Arguments.of("two rights of one act", REVIEWED.replace(CALL,
                                "    review-right approve a\n    review-right approve b\n" + CALL), "review-right approve b",
                        "document.clause"),
                Arguments.of("a reopening by another transition", REVIEWED.replace("state approved\n    finalized\n"
                        + "    link next save", "state approved\n    finalized\n    link next revise"),
                        "link next revise", "document.save"),
                Arguments.of("a reopening of a state that is not finalized", REVIEWED.replace(submit, """
                            link next back [noop] ()
                                do doc.reopen
                                    reopened -> draft
                        """ + submit), "link next back", "document.save"),
                Arguments.of("a reopening into a finalized state", REVIEWED.replace(approvedSave,
                        approvedSave.replace("draft", "approved")), "link next save", "document.save"),
                Arguments.of("a reopening into a state without the act save", REVIEWED.replace("""
                            link next save [noop] ()
                                mechanism save
                                do doc.perform
                                    performed -> draft
                        """, ""), "link next save", "document.save"),
                Arguments.of("a save beside the reopening that stays finalized", IntegrityFixtures.REOPENING.replace(
                        "    finalized\n    link next save [noop] ()\n        do doc.reopen", """
                            finalized
                            link next keep [noop] ()
                                mechanism save
                                do doc.perform
                                    performed -> approved
                            link next save [noop] ()
                                do doc.reopen""".indent(0).stripTrailing()), "link next keep", "document.save"),
                Arguments.of("a save that leaves its state without reopening", IntegrityFixtures.WORKFLOW.replace(
                        "link next revise", "link next save"), "link next save [noop] ()\n        do doc.perform\n"
                        + "            performed -> draft\n\nstate released", "document.save"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("refused")
    @DisplayName("GDR-FORMS-18, GDR-FORMS-20: a unit with such a call or reopening is refused with the place and the rule")
    void refusedUnits(String description, String body, String place, String rule) {
        assertTrue(Arrays.stream(new String[]{REVIEWED, REVIEWED_ONCE, IntegrityFixtures.REOPENING,
                IntegrityFixtures.WORKFLOW}).noneMatch(body::equals), "the case changes the unit");
        var parsed = TestWorkflow.parse(body, null);

        assertAll(description,
                () -> assertTrue(!parsed.isOk(), "refused"),
                () -> assertTrue(Objects.requireNonNull(parsed.detail()).contains(
                                lineOf(body, place) + ":") && parsed.detail().contains(rule),
                        () -> "the place " + lineOf(body, place) + " and the rule " + rule + ": " + parsed.detail()));
    }

    /** The line of a text in the file of a unit, the last one that matches it. */
    private static int lineOf(String body, String place) {
        String text = TestWorkflow.text(body);
        int at = text.lastIndexOf(place);
        assertTrue(at >= 0, () -> "the unit holds the place: " + place);
        return (int) text.substring(0, at).lines().count() + (text.charAt(at - 1) == '\n' ? 1 : 0);
    }

    @Test
    @DisplayName("GDR-FORMS-20: an application has no unit of the scope or the id of the review")
    void unitOfAnotherScope() {
        String review = ReviewUnit.text();
        String named = TestWorkflow.text(IntegrityFixtures.WORKFLOW).replace("workflow default version",
                "workflow document.review version");

        var ofTheScope = DocumentUnits.parse(TestWorkflow.UNIT_PATH, review.getBytes(StandardCharsets.UTF_8));
        var ofTheId = DocumentUnits.parse(TestWorkflow.UNIT_PATH, named.getBytes(StandardCharsets.UTF_8));

        assertAll(
                () -> assertTrue(Objects.requireNonNull(ofTheScope.detail()).contains("document.scope"),
                        () -> "the scope: " + ofTheScope.detail()),
                () -> assertTrue(Objects.requireNonNull(ofTheId.detail()).contains("document.scope"),
                        () -> "the id: " + ofTheId.detail()));
    }

    @Test
    @DisplayName("GDR-FORMS-18: a finding of the reopening names the line of the transition")
    void findingOfTheReopening() {
        String body = REVIEWED.replace("reopened -> draft", "reopened -> approved");

        assertFinding(TestWorkflow.parse(body, null), body.replace("        mechanism save\n", ""), "", "document.save",
                "a reopening that stays finalized");
    }
}
