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

import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;


import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.workflow.model.Clause;
import de.cuioss.workflow.model.Instance;
import de.cuioss.workflow.model.OutcomeClass;
import de.cuioss.workflow.model.ParameterDeclaration;
import de.cuioss.workflow.model.Token;
import de.cuioss.workflow.spi.Action;
import de.cuioss.workflow.spi.ActionResult;
import de.cuioss.workflow.spi.Arguments;
import de.cuioss.workflow.spi.Built;
import de.cuioss.workflow.spi.ClauseSpec;
import de.cuioss.workflow.spi.Dialect;
import de.cuioss.workflow.spi.Finding;
import de.cuioss.workflow.spi.Parameters;
import de.cuioss.workflow.spi.Place;
import de.cuioss.workflow.spi.Scope;
import de.cuioss.workflow.spi.Words;
import org.jspecify.annotations.Nullable;

/**
 * The dialect in which the workflow of a kind of document is written as a unit of the workflow engine (GDR-FORMS-5,
 * ADR-0019): the words, the clauses and the rules of {@link DocumentUnits}.
 * <p>
 * A unit of the dialect has the scope and the type {@value #SCOPE}. A state waits for its transitions or is
 * {@code terminal}; a transition is an act of the relation {@value #RELATION} without parameters that runs the action
 * {@value #ACTION} and routes its one outcome {@value #OUTCOME} to the state the transition enters:
 * <pre>
 * state review
 *     notify quality/reviewer
 *     link next approve [noop] ()
 *         right approve
 *         do doc.perform
 *             performed -&gt; approved
 * </pre>
 * The clauses carry what a state and a transition declare:
 * <ul>
 * <li>on a state {@value #FINALIZED} (a transition into the state finalizes), {@value #FROZEN} (a document finalized
 * into the state is never written again, GDR-FORMS-17) and {@value #NOTIFIED} with {@code <team>/<role>};</li>
 * <li>on a state that calls the review {@value #REVIEW_RIGHT} with the id of an act of the review and the right a
 * caller needs to perform it, once per act (GDR-FORMS-20);</li>
 * <li>on a transition {@value #MECHANISM} with {@code intermediate-save}, {@code save} or {@code finalize} (without
 * it a transition into a state marked {@value #FINALIZED} is on {@code finalize} and every other on {@code save}),
 * {@value #STEP_UP} with {@value #YES} or {@value #NO} (without it a transition on {@code finalize} requires
 * identity verification and every other does not) and {@value #RIGHT} with the right a caller needs to perform
 * it.</li>
 * </ul>
 * A state may call the review the library ships instead of waiting for transitions of its own (GDR-FORMS-20). The call
 * names the approvals a finalize takes, {@code 0}, {@code 1} or {@code 2}, and routes the two ends of the review; the
 * acts of the review are then the transitions of the state:
 * <pre>
 * state review
 *     review-right approve approver
 *     call document.review(approvals = 2)
 *         finalized -&gt; approved
 *         withdrawn -&gt; draft
 * </pre>
 * The transition {@value DocumentUnits#SAVE_ID} of a finalized state reopens the document (GDR-FORMS-18): it runs the
 * action {@value #REOPEN_ACTION} and routes its one outcome {@value #REOPENED} to the state editing starts in.
 * <p>
 * A right stands on a transition and never on a state, but for the acts of a review, whose unit no application writes.
 * The content of a document in a state is saved by the
 * transition {@value DocumentUnits#SAVE_ID} of that state, which stays in the state on the mechanism {@code save}, or
 * reopens a finalized one; its right is the right a caller needs to change the content there (GDR-FORMS-5).
 * A clause stands at most once at its place. A value of {@value #RIGHT} and of {@value #NOTIFIED} is written without a
 * blank, in the characters the text format of the engine takes in a clause.
 * <p>
 * An application declares clauses of its own with {@link #extendedBy(ClauseSpec...)}; the library never interprets
 * them, and {@link DocumentUnits} returns them. A clause no dialect declares is refused by the parser of the engine.
 * A dialect is immutable and may serve every thread.
 *
 * @since 0.1
 */
public final class DocumentDialect {

    /** The scope and the type of a unit of the dialect. */
    public static final String SCOPE = "document";

    /** The relation of every transition to its state. */
    public static final String RELATION = "next";

    /** The action every transition runs that does not reopen a document. */
    public static final String ACTION = "doc.perform";

    /** The one outcome of {@value #ACTION}, which a transition routes to the state it enters. */
    public static final String OUTCOME = "performed";

    /** The action of the transition {@value DocumentUnits#SAVE_ID} that reopens a finalized document (GDR-FORMS-18). */
    public static final String REOPEN_ACTION = "doc.reopen";

    /** The one outcome of {@value #REOPEN_ACTION}, routed to the state editing starts in. */
    public static final String REOPENED = "reopened";

    /** The clause of a state a transition into which finalizes. */
    public static final String FINALIZED = "finalized";

    /** The clause of a state in which a document is never written again. */
    public static final String FROZEN = "frozen";

    /** The clause of a state that names the holders of a role in a team a document in the state is brought to. */
    public static final String NOTIFIED = "notify";

    /** The clause of a transition that names the right a caller needs to perform it. */
    public static final String RIGHT = "right";

    /** The clause of a state that calls the review that names an act of it and the right a caller needs for the act. */
    public static final String REVIEW_RIGHT = "review-right";

    /** The clause of a transition that names its mechanism. */
    public static final String MECHANISM = "mechanism";

    /** The clause of a transition that says whether it requires identity verification. */
    public static final String STEP_UP = "step-up";

    /** The word of {@value #STEP_UP} for a transition that requires identity verification. */
    public static final String YES = "yes";

    /** The word of {@value #STEP_UP} for a transition that requires none. */
    public static final String NO = "no";

    /** The rule of a clause of the dialect whose words are not of its form. */
    public static final String CLAUSE_RULE = "document.clause";

    private static final DocumentDialect STANDARD = new DocumentDialect(standardBuilder().build().orElseThrow());

    private final Dialect<Object, Object> dialect;

    private DocumentDialect(Dialect<Object, Object> dialect) {
        this.dialect = dialect;
    }

    /**
     * The dialect of the library, without a clause of an application.
     *
     * @return the dialect
     */
    public static DocumentDialect standard() {
        return STANDARD;
    }

    /**
     * This dialect with clauses of an application, which the library reads and never interprets.
     *
     * @param clauses the clauses, each with the places it stands at and its own check
     * @return {@link FormsOutcome#OK} with the extended dialect, or the passed-on {@link StoreOutcome#MALFORMED} for
     *         clauses the engine does not take, such as a keyword of the dialect or of the text format; the detail
     *         names the rules of the engine that were broken, never a keyword
     * @throws NullPointerException if {@code clauses} or one of them is {@code null}
     */
    public FormsResult<DocumentDialect> extendedBy(ClauseSpec... clauses) {
        Objects.requireNonNull(clauses, "clauses");
        Dialect.Builder<Object, Object> builder = dialect.toBuilder();
        for (ClauseSpec clause : clauses) {
            builder.clause(Objects.requireNonNull(clause, "clause"));
        }
        return switch (builder.build()) {
            case Built.Ready<Object, Object>(Dialect<Object, Object> built) -> FormsResult.ok(
                    new DocumentDialect(built));
            case Built.Refused<Object, Object>(List<Finding> findings) -> FormsResult.passOn(StoreResult.of(
                    StoreOutcome.MALFORMED,
                    "dialect: " + String.join(", ", findings.stream().map(Finding::rule).distinct().toList())));
        };
    }

    /**
     * The dialect of the engine, for the tools of the engine that print or draw a unit.
     *
     * @return the dialect
     */
    public Dialect<Object, Object> dialect() {
        return dialect;
    }

    /** The dialect of the engine with its types, for the runtime of {@link DocumentUnits}. */
    Dialect<Object, Object> engine() {
        return dialect;
    }

    private static Dialect.Builder<Object, Object> standardBuilder() {
        return Dialect.<Object, Object>builder()
                .words(Words.builder().scope(SCOPE, Scope.Terminal.OPTIONAL, false)
                        .scope(ReviewUnit.SCOPE, Scope.Terminal.FORBIDDEN, true)
                        .unitTypes(SCOPE, ReviewUnit.SCOPE).relations(RELATION).build())
                .clause(new Mark(FINALIZED))
                .clause(new Mark(FROZEN))
                .clause(new Notified())
                .clause(new Value(RIGHT, Set.of(Place.ACT)))
                .clause(new ReviewRight())
                .clause(new OneWord(MECHANISM, Set.of(Place.ACT),
                        Arrays.stream(Mechanism.values()).map(Mechanism::fileName)
                                .collect(Collectors.toUnmodifiableSet())))
                .clause(new OneWord(STEP_UP, Set.of(Place.ACT), Set.of(YES, NO)))
                .atom(new ReviewUnit.Independent())
                .atom(new ReviewUnit.Enough())
                .action(new Perform(ACTION, OUTCOME))
                .action(new Perform(REOPEN_ACTION, REOPENED))
                .ruleSet(DocumentRules.all());
    }

    /**
     * The text of a clause as its line writes it: the tokens in their order, with one blank where the line has a gap.
     *
     * @param clause a clause
     * @return the text, empty for a clause without a token
     */
    static String text(Clause clause) {
        StringBuilder text = new StringBuilder();
        @Nullable Token before = null;
        for (Token token : clause.tokens()) {
            if (before != null && gap(before, token)) {
                text.append(' ');
            }
            text.append(token.text());
            before = token;
        }
        return text.toString();
    }

    /** Whether the line has a gap between two tokens that follow each other. */
    private static boolean gap(Token before, Token token) {
        return before.location().line() != token.location().line()
                || before.location().column() + before.text().length() != token.location().column();
    }

    /** Whether the tokens of a clause stand without a gap, as one value. */
    private static boolean isOneValue(Clause clause) {
        return !clause.tokens().isEmpty() && text(clause).indexOf(' ') < 0;
    }

    private static List<Finding> broken(Clause clause, String form) {
        return List.of(Finding.error(CLAUSE_RULE, clause.location(), "The clause " + clause.keyword() + " " + form));
    }

    /** A clause of a state that is its keyword alone. */
    private record Mark(String keyword) implements ClauseSpec {

        @Override
        public Set<Place> places() {
            return Set.of(Place.STATE);
        }

        @Override
        public List<Finding> check(Clause clause) {
            return clause.tokens().isEmpty() ? List.of() : broken(clause, "stands alone");
        }
    }

    /** A clause with one value that is written without a blank. */
    private record Value(String keyword, Set<Place> places) implements ClauseSpec {

        @Override
        public List<Finding> check(Clause clause) {
            return isOneValue(clause) ? List.of() : broken(clause, "takes one value without a blank");
        }
    }

    /** The clause of a state that names a team and a role, as {@code <team>/<role>}. */
    private record Notified() implements ClauseSpec {

        @Override
        public String keyword() {
            return NOTIFIED;
        }

        @Override
        public Set<Place> places() {
            return Set.of(Place.STATE);
        }

        @Override
        public List<Finding> check(Clause clause) {
            return isOneValue(clause) && DocumentUnits.isMembership(text(clause)) ? List.of()
                    : broken(clause, "takes a team and a role");
        }
    }

    /** A clause with one word, of a closed list when the list is not empty. */
    private record OneWord(String keyword, Set<Place> places, Set<String> allowed) implements ClauseSpec {

        @Override
        public List<Finding> check(Clause clause) {
            if (clause.tokens().size() != 1) {
                return broken(clause, "takes one word");
            }
            return allowed.isEmpty() || allowed.contains(clause.tokens().getFirst().text()) ? List.of()
                    : broken(clause, "takes one of its words");
        }
    }

    /** The clause of a state that names an act of the review it calls and the right of that act. */
    private record ReviewRight() implements ClauseSpec {

        @Override
        public String keyword() {
            return REVIEW_RIGHT;
        }

        @Override
        public Set<Place> places() {
            return Set.of(Place.STATE);
        }

        @Override
        public List<Finding> check(Clause clause) {
            String[] words = text(clause).split(" ", -1);
            return words.length == 2 && ReviewUnit.ACTS.contains(words[0]) ? List.of()
                    : broken(clause, "takes an act of the review and a right");
        }
    }

    /** The action of a transition: it changes nothing and has the one outcome a transition routes. */
    private record Perform(String id, String outcome) implements Action<Object, Object> {

        @Override
        public List<ParameterDeclaration> parameters() {
            return List.of();
        }

        @Override
        public Map<String, OutcomeClass> outcomes() {
            return Map.of(outcome, OutcomeClass.Core.SUCCESS);
        }

        @Override
        public ActionResult<Object> run(Object subject, Arguments args, Parameters params, Instance instance,
                Instant now) {
            return new ActionResult.Outcome<>(outcome, List.of());
        }
    }
}
