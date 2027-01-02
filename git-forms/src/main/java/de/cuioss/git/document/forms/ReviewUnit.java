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

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;


import de.cuioss.git.document.forms.ReviewRecord.Verdict;
import de.cuioss.workflow.model.ArgValue;
import de.cuioss.workflow.model.Instance;
import de.cuioss.workflow.spi.Arguments;
import de.cuioss.workflow.spi.Grant;
import de.cuioss.workflow.spi.GuardAtom;
import org.jspecify.annotations.Nullable;

/**
 * The review the library ships (GDR-FORMS-20, ADR-0019): the unit {@value #ID}, which the state of a unit of a
 * document calls with the number of approvals a finalize takes, and the two conditions of its acts.
 * <p>
 * Its acts are {@code save}, which saves the content and stays in the review, {@value #APPROVE} and
 * {@value #CHANGES}, which record a verdict on a revision, {@value #FINALIZE}, which ends the review through
 * {@value #FINALIZED}, and {@value #WITHDRAW}, which ends it through {@value #WITHDRAWN}.
 */
final class ReviewUnit {

    /** The id of the unit, by which a state calls it. */
    static final String ID = "document.review";

    /** The scope and the type of the unit, which no unit of an application has. */
    static final String SCOPE = "review";

    /** The entry a call enters through. */
    static final String ENTRY = "review";

    /** The state the unit waits in. */
    static final String STATE = "asked";

    /** The input with the number of approvals. */
    static final String APPROVALS = "approvals";

    /** The exit of a finalized review. */
    static final String FINALIZED = "finalized";

    /** The exit of a withdrawn review. */
    static final String WITHDRAWN = "withdrawn";

    /** The act that records an approval. */
    static final String APPROVE = "approve";

    /** The act that records a request for changes. */
    static final String CHANGES = "changes";

    /** The act that finalizes. */
    static final String FINALIZE = "finalize";

    /** The act that leads back to editing. */
    static final String WITHDRAW = "withdraw";

    /** The path the text is named by. */
    private static final String PATH = "document review";

    private static final String TEXT = """
            ---
            type: review
            input: approvals
            input_type: int[0..2]
            exit: finalized
            exit: withdrawn
            ---
            workflow document.review version 1 format 1
            scope review
            entry review -> asked

            state asked
                link next save [noop] ()
                    mechanism save
                    do doc.perform
                        performed -> asked
                link next approve [noop] ()
                    guard predicate:review.independent
                    mechanism save
                    do doc.perform
                        performed -> asked
                link next changes [noop] ()
                    guard predicate:review.independent
                    mechanism save
                    do doc.perform
                        performed -> asked
                link next finalize [noop] ()
                    guard predicate:review.enough
                    mechanism finalize
                    do doc.perform
                        performed -> finalized
                link next withdraw [noop] ()
                    mechanism save
                    do doc.perform
                        performed -> withdrawn
            """;

    /** What a line of the text that declares an act starts with. */
    private static final String LINK = "link next ";

    /** The ids of the acts, in the order of the text. */
    static final List<String> ACTS = TEXT.lines().map(String::strip).filter(line -> line.startsWith(LINK))
            .map(line -> line.substring(LINK.length(), line.indexOf(" [", LINK.length()))).toList();

    private ReviewUnit() {
    }

    /** The path the findings of the unit name. */
    static String path() {
        return PATH;
    }

    /** The text of the unit. */
    static String text() {
        return TEXT;
    }

    /**
     * The verdict an act records.
     *
     * @param act the id of a transition
     * @return the verdict, empty for an act that records none
     */
    static Optional<Verdict> verdict(String act) {
        return switch (act) {
            case APPROVE -> Optional.of(Verdict.APPROVAL);
            case CHANGES -> Optional.of(Verdict.CHANGES);
            default -> Optional.empty();
        };
    }

    /**
     * What the conditions of the review read.
     *
     * @param performer the pseudonym of the performer
     * @param editors   the persons who saved content since the last version
     * @param records   the verdicts since the last version
     * @param revision  the revision the document is at, {@code null} for a document that is not there yet
     * @param changed   whether the call saves changed content, which no approval was given on
     */
    record Subject(String performer, List<String> editors, List<ReviewRecord> records, @Nullable String revision,
    boolean changed) {

        Subject {
            editors = List.copyOf(editors);
            records = List.copyOf(records);
        }

        /** The verdicts on the revision the document is at. */
        private List<ReviewRecord> current() {
            return records.stream().filter(held -> held.revision().equals(revision)).toList();
        }

        /** Why the performer gives no verdict, empty when the performer may. */
        private Optional<Refusal> verdictRefused() {
            if (editors.contains(performer)) {
                return Optional.of(Refusal.SAVED_CONTENT);
            }
            return current().stream().anyMatch(held -> held.by().equals(performer))
                    ? Optional.of(Refusal.VERDICT_GIVEN) : Optional.empty();
        }

        /**
         * Why the revision is not finalized, empty when it may be.
         *
         * @param approvals the number of persons that must have approved it
         * @return {@link Refusal#CHANGES_REQUESTED} for a request for changes on it, whoever made it, and on any
         *         revision for a call that changes the content, whose revision is not known yet; else
         *         {@link Refusal#APPROVALS_MISSING} for fewer approvals of persons who saved nothing
         */
        Optional<Refusal> finalizeRefused(int approvals) {
            List<ReviewRecord> current = current();
            if ((changed ? records : current).stream().anyMatch(held -> held.verdict() == Verdict.CHANGES)) {
                return Optional.of(Refusal.CHANGES_REQUESTED);
            }
            Set<String> approving = changed ? Set.of() : current.stream()
                    .filter(held -> held.verdict() == Verdict.APPROVAL).map(ReviewRecord::by)
                    .collect(Collectors.toCollection(HashSet::new));
            long counted = approving.stream().filter(person -> !editors.contains(person)).count();
            return counted < approvals ? Optional.of(Refusal.APPROVALS_MISSING) : Optional.empty();
        }
    }

    /** Why an act of the review is refused. The key is the reason the engine carries. */
    enum Refusal {

        /** The performer of a verdict saved content since the last version. */
        SAVED_CONTENT("saved-content", FormsOutcome.SAME_PERSON, PossibleTransitions.Reason.SAVED_CONTENT,
            "review: the performer saved content since the last version"),

        /** The performer of a verdict has given one on the revision. */
        VERDICT_GIVEN("verdict-given", FormsOutcome.VERDICT_GIVEN, PossibleTransitions.Reason.VERDICT_GIVEN,
                "review: the performer has given a verdict on this revision"),

        /** Too few persons approved the revision. */
        APPROVALS_MISSING("approvals-missing", FormsOutcome.APPROVALS_MISSING,
                PossibleTransitions.Reason.APPROVALS_MISSING, "review: approvals of this revision are missing"),

        /** Somebody asks for changes on the revision. */
        CHANGES_REQUESTED("changes-requested", FormsOutcome.CHANGES_REQUESTED,
                PossibleTransitions.Reason.CHANGES_REQUESTED, "review: changes of this revision are requested");

        private final String key;
        private final FormsOutcome outcome;
        private final PossibleTransitions.Reason reason;
        private final String detail;

        Refusal(String key, FormsOutcome outcome, PossibleTransitions.Reason reason, String detail) {
            this.key = key;
            this.outcome = outcome;
            this.reason = reason;
            this.detail = detail;
        }

        /** The refusal with the key the engine carries, empty for a key of another rule. */
        static Optional<Refusal> of(@Nullable String key) {
            return Arrays.stream(values()).filter(refusal -> refusal.key.equals(key)).findFirst();
        }

        /** The reason a query names. */
        PossibleTransitions.Reason reason() {
            return reason;
        }

        /** The refusal as a rule of {@link TransitionGuards} returns it. */
        TransitionGuards.Refused refused() {
            return new TransitionGuards.Refused(outcome, detail);
        }

        private Grant notHeld() {
            return new Grant.NotHeld(key);
        }
    }

    /** The condition of a verdict: its performer saved nothing and gave no other verdict on the revision. */
    static final class Independent implements GuardAtom<Object> {

        @Override
        public String id() {
            return "review.independent";
        }

        @Override
        public Set<String> reasonKeys() {
            return Set.of(Refusal.SAVED_CONTENT.key, Refusal.VERDICT_GIVEN.key);
        }

        @Override
        public Grant evaluate(Object subject, Arguments args, Instance instance) {
            return subject instanceof Subject review ? grant(review.verdictRefused()) : undecided();
        }
    }

    /** The condition of the finalize: the approvals the call asks, and no request for changes. */
    static final class Enough implements GuardAtom<Object> {

        @Override
        public String id() {
            return "review.enough";
        }

        @Override
        public Set<String> reasonKeys() {
            return Set.of(Refusal.APPROVALS_MISSING.key, Refusal.CHANGES_REQUESTED.key);
        }

        @Override
        public Grant evaluate(Object subject, Arguments args, Instance instance) {
            return subject instanceof Subject review
                    && args.input(APPROVALS).orElse(null) instanceof ArgValue.IntValue(int approvals)
                    ? grant(review.finalizeRefused(approvals)) : undecided();
        }
    }

    private static Grant grant(Optional<Refusal> refusal) {
        return refusal.map(Refusal::notHeld).orElseGet(Grant.Held::new);
    }

    private static Grant undecided() {
        return new Grant.Undecided("review: nothing to read the approvals from");
    }
}
