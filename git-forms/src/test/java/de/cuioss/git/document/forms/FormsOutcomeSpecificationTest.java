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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;


import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The {@code git-forms} table of GDR-GEN-3 in {@code doc/requirements/general.adoc} lists exactly the constants of
 * {@link FormsOutcome}, in their order: a constant added to the enum without a row, a row without a constant, a
 * renamed or a reordered one fails this test. The introduction of {@code doc/specification/git-forms.adoc} names every
 * constant of {@link FormsOutcome} as returned by the code, none excepted, lists no outcome the enum does not
 * declare, calls every requirement of
 * {@code git-forms} implemented and has no sentence that calls something planned, so the enum, the table and the
 * introduction stay in step.
 */
@DisplayName("FormsOutcome against the git-forms table of GDR-GEN-3")
class FormsOutcomeSpecificationTest {

    /** The general requirements document, relative to the reactor root. */
    private static final Path GENERAL = Path.of("doc", "requirements", "general.adoc");

    /**
     * The end of the sentence that introduces the {@code FormsOutcome} table, part of GDR-GEN-3; the sentence breaks
     * before it, so the line holding it is the last line before the table.
     */
    private static final String TABLE_INTRODUCTION = "lists exactly the constants of `FormsOutcome`";

    /** The delimiter of an AsciiDoc table. */
    private static final String TABLE_DELIMITER = "|===";

    /** The specification of {@code git-forms}, relative to the reactor root. */
    private static final Path GIT_FORMS = Path.of("doc", "specification", "git-forms.adoc");

    /** The start of the anchor line of a requirement of {@code git-forms}, which ends the introduction. */
    private static final String REQUIREMENT_ANCHOR = "[#GDR-FORMS-";

    /**
     * The outcomes GDR-FORMS-4, GDR-FORMS-5 and GDR-FORMS-7 raise, once listed as planned in the introduction,
     * {@code SAVED_NOT_RELEASED} of the release of GDR-FORMS-5 and {@code STAGES_OPEN} of the stages of GDR-FORMS-2 and
     * GDR-FORMS-5.
     */
    private static final List<String> RAISED_BY_THE_NEW_REQUIREMENTS =
            List.of("MISMATCH", "TRANSITION_REFUSED", "IDENTITY_NOT_VERIFIED", "SAVED_NOT_RELEASED", "STAGES_OPEN");

    /** The sentence of the introduction that calls every requirement of {@code git-forms} implemented. */
    private static final String EVERY_REQUIREMENT_IMPLEMENTED =
            "Every requirement below, <<GDR-FORMS-1>> to <<GDR-FORMS-9>>, is implemented.";

    /** A row whose first cell is a constant in back quotes. */
    private static final Pattern CONSTANT_ROW = Pattern.compile("^\\|`([A-Z][A-Z0-9_]*)`");

    /** The words of the introduction that open its list of the outcomes of {@link FormsOutcome}. */
    private static final String OUTCOME_LIST_START = "The code returns every outcome of `FormsOutcome`:";

    /** The words of the introduction that close that list, before the outcomes of the store it passes on. */
    private static final String OUTCOME_LIST_END = "and passes on";

    /** An upper-case name in back quotes, the form in which the introduction names an outcome. */
    private static final Pattern QUOTED_CONSTANT = Pattern.compile("`([A-Z][A-Z0-9_]*)`");

    /** Finds the reactor root from the working directory of the test, the module directory under Maven. */
    private static Path reactorRoot() {
        @Nullable Path current = Path.of("").toAbsolutePath();
        while (current != null) {
            if (Files.isRegularFile(current.resolve(GENERAL))) {
                return current;
            }
            current = current.getParent();
        }
        throw new IllegalStateException("no " + GENERAL + " above the working directory");
    }

    /**
     * Extracts the first-column constants of the table that follows the introduction.
     *
     * @param lines the lines of the document
     * @return the constants in row order
     */
    static List<String> tableConstants(List<String> lines) {
        int index = 0;
        while (index < lines.size() && !lines.get(index).contains(TABLE_INTRODUCTION)) {
            index++;
        }
        while (index < lines.size() && !TABLE_DELIMITER.equals(lines.get(index).strip())) {
            index++;
        }
        List<String> constants = new ArrayList<>();
        for (index++; index < lines.size() && !TABLE_DELIMITER.equals(lines.get(index).strip()); index++) {
            Matcher row = CONSTANT_ROW.matcher(lines.get(index));
            if (row.find()) {
                constants.add(row.group(1));
            }
        }
        return constants;
    }

    @Test
    @DisplayName("GDR-GEN-3: the git-forms table lists exactly the FormsOutcome constants, in order")
    void tableMatchesEnum() throws Exception {
        var lines = Files.readAllLines(reactorRoot().resolve(GENERAL));

        var constants = tableConstants(lines);

        assertEquals(Arrays.stream(FormsOutcome.values()).map(Enum::name).toList(), constants,
                "the git-forms table of GDR-GEN-3 and FormsOutcome name the same constants in the same order");
    }

    /**
     * The introduction of the {@code git-forms} specification: its text before the first requirement anchor, the
     * whitespace of its line breaks collapsed.
     *
     * @param lines the lines of the document
     * @return the introduction
     */
    static String introduction(List<String> lines) {
        var text = new StringBuilder();
        for (String line : lines) {
            if (line.startsWith(REQUIREMENT_ANCHOR)) {
                break;
            }
            text.append(line).append(' ');
        }
        return text.toString().replaceAll("\\s+", " ").strip();
    }

    /**
     * The outcomes an introduction does not name in back quotes.
     *
     * @param introduction the introduction
     * @param outcomes     the names of the outcomes it must name
     * @return the names it omits, in the given order
     */
    static List<String> outcomesNotNamed(String introduction, List<String> outcomes) {
        return outcomes.stream().filter(outcome -> !introduction.contains("`" + outcome + "`")).toList();
    }

    @Test
    @DisplayName("GDR-GEN-3: the introduction of git-forms names every FormsOutcome as returned, SAVED_NOT_RELEASED "
            + "included, calls every requirement implemented and calls nothing planned")
    void introductionReturnsEveryOutcome() throws Exception {
        var introduction = introduction(Files.readAllLines(reactorRoot().resolve(GIT_FORMS)));
        var everyOutcome = Arrays.stream(FormsOutcome.values()).map(Enum::name).toList();

        var plannedSentences = plannedSentences(introduction);

        assertAll(
                () -> assertEquals(List.of(), outcomesNotNamed(introduction, everyOutcome),
                        "the introduction names every outcome the code returns"),
                () -> assertTrue(introduction.contains(EVERY_REQUIREMENT_IMPLEMENTED),
                        "the introduction calls every requirement of git-forms implemented"),
                () -> assertEquals(List.of(), plannedSentences, "no sentence of the introduction calls something "
                        + "planned"));
    }

    /**
     * The sentences of an introduction that call something planned.
     *
     * @param introduction the introduction
     * @return those sentences, in order
     */
    static List<String> plannedSentences(String introduction) {
        return Arrays.stream(introduction.split("(?<=\\.) ")).filter(sentence -> sentence.contains("planned"))
                .toList();
    }

    @Test
    @DisplayName("GDR-GEN-3: the introduction of git-forms names every outcome of the newer requirements, STAGES_OPEN "
            + "included, and calls none of them planned")
    void newerOutcomesReturned() throws Exception {
        var introduction = introduction(Files.readAllLines(reactorRoot().resolve(GIT_FORMS)));

        var plannedNewer = plannedSentences(introduction).stream().filter(sentence -> RAISED_BY_THE_NEW_REQUIREMENTS
                .stream().anyMatch(sentence::contains)).toList();

        assertAll(
                () -> assertEquals(List.of(), outcomesNotNamed(introduction, RAISED_BY_THE_NEW_REQUIREMENTS),
                        "the introduction names every outcome of the newer requirements"),
                () -> assertTrue(listedOutcomes(introduction).contains("STAGES_OPEN"),
                        "STAGES_OPEN is in the list of the outcomes of FormsOutcome"),
                () -> assertEquals(List.of(), plannedNewer, "no sentence calls a newer outcome planned"));
    }

    @Test
    @DisplayName("a sentence of the introduction that calls a newer outcome planned is seen")
    void plannedOutcomeDetected() {
        var introduction = "The code returns `OK`. `SAVED_NOT_RELEASED` is planned. Rationale follows.";

        var planned = plannedSentences(introduction);

        assertAll(
                () -> assertEquals(List.of("`SAVED_NOT_RELEASED` is planned."), planned, "the planned sentence"),
                () -> assertTrue(planned.stream().anyMatch(sentence -> RAISED_BY_THE_NEW_REQUIREMENTS.stream()
                        .anyMatch(sentence::contains)), "it names a newer outcome"));
    }

    @Test
    @DisplayName("the introduction ends at the first requirement anchor, so a planned outcome in it is seen")
    void introductionExtraction() {
        var lines = List.of("= title", "", "`MISMATCH` belongs to the planned requirements.", "[#GDR-FORMS-1]",
                "`IDENTITY_NOT_VERIFIED` after the anchor");

        var introduction = introduction(lines);

        assertAll(
                () -> assertEquals("= title `MISMATCH` belongs to the planned requirements.", introduction,
                        "the text before the anchor"),
                () -> assertFalse(introduction.contains("IDENTITY_NOT_VERIFIED"), "nothing after the anchor"));
    }

    /**
     * The outcome names of the introduction's list of the outcomes of {@link FormsOutcome}: every upper-case name in
     * back quotes between {@link #OUTCOME_LIST_START} and {@link #OUTCOME_LIST_END}, so the outcomes of the store it
     * passes on after the list are not among them.
     *
     * @param introduction the introduction
     * @return the names in the order of the list, empty when the introduction has no such list
     */
    static List<String> listedOutcomes(String introduction) {
        int start = introduction.indexOf(OUTCOME_LIST_START);
        if (start < 0) {
            return List.of();
        }
        start += OUTCOME_LIST_START.length();
        int end = introduction.indexOf(OUTCOME_LIST_END, start);
        if (end < 0) {
            return List.of();
        }
        Matcher name = QUOTED_CONSTANT.matcher(introduction.substring(start, end));
        List<String> names = new ArrayList<>();
        while (name.find()) {
            names.add(name.group(1));
        }
        return names;
    }

    /**
     * The listed names that no outcome declares.
     *
     * @param listed   the names the introduction lists
     * @param declared the names of the declared outcomes
     * @return the listed names not declared, in the order of the list
     */
    static List<String> namesNotDeclared(List<String> listed, List<String> declared) {
        return listed.stream().filter(outcome -> !declared.contains(outcome)).toList();
    }

    @Test
    @DisplayName("GDR-GEN-3: every outcome the introduction of git-forms lists is a constant of FormsOutcome")
    void introductionListsOnlyDeclaredOutcomes() throws Exception {
        var introduction = introduction(Files.readAllLines(reactorRoot().resolve(GIT_FORMS)));
        var everyOutcome = Arrays.stream(FormsOutcome.values()).map(Enum::name).toList();

        var listed = listedOutcomes(introduction);

        assertAll(
                () -> assertFalse(listed.isEmpty(), "the introduction lists the outcomes of FormsOutcome"),
                () -> assertEquals(List.of(), namesNotDeclared(listed, everyOutcome),
                        "the introduction lists no outcome FormsOutcome does not declare"));
    }

    @Test
    @DisplayName("an introduction that lists an outcome FormsOutcome does not declare fails the declared-outcome check")
    void undeclaredOutcomeDetected() {
        var introduction = "The code returns every outcome of `FormsOutcome`: `OK`, `REMOVED` and `INVALID`, "
                + "and passes on the outcomes of the store, `MALFORMED` among them.";

        var listed = listedOutcomes(introduction);

        assertAll(
                () -> assertEquals(List.of("OK", "REMOVED", "INVALID"), listed,
                        "the list ends before the passed-on outcomes of the store"),
                () -> assertEquals(List.of("REMOVED"), namesNotDeclared(listed, List.of("OK", "INVALID")),
                        "the undeclared outcome is named"),
                () -> assertTrue(listedOutcomes("The code returns `OK`.").isEmpty(), "no list, no names"));
    }

    @Test
    @DisplayName("an introduction that omits an outcome fails the every-outcome check")
    void omittedOutcomeDetected() {
        var introduction = "The code returns `OK` and `INVALID`; `MISMATCH` alone is not quoted: MISMATCH.";

        assertEquals(List.of("IDENTITY_NOT_VERIFIED"), outcomesNotNamed(introduction, List.of("OK", "INVALID",
                "IDENTITY_NOT_VERIFIED")), "the omitted outcome is named");
    }

    @Test
    @DisplayName("the extraction reads the rows of the introduced table only, so a missing row is seen")
    void extractionDetectsDifference() {
        var lines = List.of("|`OTHER` |a row before the introduction", "the first column names the constant, and "
                + TABLE_INTRODUCTION + ":", "", "[cols=\"2,2,4\"]", TABLE_DELIMITER, "|Constant |Outcome |Raised by",
                "", "|`OK` |success |every operation", "continued cell text", "|`INVALID` |invalid |validation",
                TABLE_DELIMITER, "|`AFTER` |a row after the table");

        var constants = tableConstants(lines);

        assertAll(
                () -> assertEquals(List.of("OK", "INVALID"), constants, "the rows of the table, in order"),
                () -> assertFalse(constants.contains("OTHER"), "no row before the table"),
                () -> assertTrue(tableConstants(List.of()).isEmpty(), "no table, no constants"));
    }
}
