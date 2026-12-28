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
import java.util.Collection;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;
import java.util.regex.Pattern;


import org.jspecify.annotations.Nullable;

/**
 * Bounds the work of one check (GDR-FORMS-2): the matches against the regular expressions of a schema, of a value
 * against {@code pattern} and of a property name against a key of {@code patternProperties}, and the evaluations of
 * the keywords of the schema ({@link #evaluation()}).
 * <p>
 * The schema's author writes the
 * expression, whoever may save a document supplies the text, and {@link java.util.regex.Matcher} knows no limit: an
 * expression without an anchor takes time that grows with the square of the length, one with nested repeats time that
 * doubles with each character, and one with a repeated group a stack that grows with the length.
 * <ul>
 * <li>A text is at most {@value #MAX_LENGTH} characters long.</li>
 * <li>The matches of one check together read at most {@link #READS} characters and {@value #READS_PER_CHARACTER} more
 * for each character of a matched text. That bounds the time: an expression that reads each character a few times never
 * comes near it, however long the document, and every other one ends. It counts reads only: an expression that repeats
 * an empty group or an assertion very often reads nothing meanwhile, and stays the business of the schema's
 * author.</li>
 * <li>A match that needs more stack than its thread has left ends there. {@link java.util.regex.Matcher} recurses for
 * each repeat of a group with alternatives, such as {@code ^(\w|[ -])+$}, to a depth the expression decides, so no
 * length alone keeps it within a stack. Such a text can pass on a thread with a larger stack.</li>
 * </ul>
 * A match outside a limit is {@link Match#REFUSED} and recorded with the JSON Pointer of the value, or of the object
 * that holds the name, from the root of the data: for a value validated alone ({@link #apart}) its caller adds the place
 * of that value. It says nothing about the text, so a check with a refusal has no other result: whoever runs the
 * check asks {@link #refusals()} first. That holds below {@code not}, {@code anyOf} and {@code if} too, where a match
 * read as failed would let the text pass.
 * <p>
 * The validator evaluates every branch of {@code allOf}, {@code anyOf} and {@code oneOf} and remembers no answer. Under
 * a recursive schema whose branches describe the same children, as the branches {@code and} and {@code or} of a tree
 * of conditions do, each level of the data therefore doubles the evaluations, and whoever may save a document decides
 * the depth. So the evaluations of the keywords in one check, those that decide what a schema leaves unevaluated
 * ({@link EvaluatedLocations}) included, are at most {@value #EVALUATIONS} and {@value #EVALUATIONS_PER_VALUE} more for
 * each value of the data ({@link #forData(Object)}). The validator keeps an annotation or an error for an evaluation
 * until the schema around it is decided, each with the path that led to it, so the bound also limits what one check
 * holds in memory: measured with {@code dev.harrel:json-schema} 1.9.1, a tree of conditions of five levels with three
 * conditions each takes about 117,000 evaluations and a chain of twelve about 110,000, which both stay within it. The
 * bound counts work and no time, so the same schema and data
 * give the same answer everywhere. A check beyond it has one finding, {@link #TOO_MANY_EVALUATIONS} at the document,
 * and no other: every evaluation after the last one allowed fails without being made.
 * <p>
 * The budget of a check is bound to the thread while the check runs ({@link #during}), since the validator hands its
 * evaluators no state of their own; the evaluation of {@code dev.harrel:json-schema} 1.9.1 runs on the thread of its
 * caller. One instance serves one check.
 */
final class MatchBudget {

    /** The most characters of a text a match reads. */
    static final int MAX_LENGTH = 4096;

    /**
     * The reads of a check beside those per character: the square of {@link #MAX_LENGTH}, so one text of that length
     * is decided under an expression that starts anew from each position.
     */
    static final long READS = (long) MAX_LENGTH * MAX_LENGTH;

    /** The reads each character of a matched text adds. */
    static final int READS_PER_CHARACTER = 32;

    /** The message of a value above {@link #MAX_LENGTH}. */
    static final String TOO_LONG = "must have at most " + MAX_LENGTH
            + " characters to be matched against the pattern of the schema";

    /** The message of an object with a property name above {@link #MAX_LENGTH}. */
    static final String NAME_TOO_LONG = "must have property names of at most " + MAX_LENGTH
            + " characters to be matched against the patterns of the schema";

    /** The message of a match that reads its text too often or needs too much stack. */
    static final String TOO_COSTLY = "takes too many steps to match against the pattern of the schema";

    /** The evaluations of keywords in a check beside those per value. */
    static final long EVALUATIONS = 1L << 17;

    /** The evaluations of keywords each value of the data adds: a mapping, a list or a scalar. */
    static final int EVALUATIONS_PER_VALUE = 32;

    /** The message of a check that would evaluate more keywords than its budget holds. */
    static final String TOO_MANY_EVALUATIONS = "needs more evaluations of the schema than one check makes: "
            + EVALUATIONS + " and " + EVALUATIONS_PER_VALUE + " for each value of the data";

    private static final ScopedValue<MatchBudget> CURRENT = ScopedValue.newInstance();

    private final Map<String, Violation> refused = new LinkedHashMap<>();
    private long allowed = READS;
    private long used;
    /** The evaluations of keywords still allowed. */
    private long evaluations;
    private boolean spent;
    /** The refusals of the validation that runs apart, by their JSON Pointer within its value; {@code null} outside one. */
    private @Nullable Map<String, Violation> within;

    /** Creates a budget that bounds the matches and no evaluation, for a lookup that evaluates no keyword. */
    MatchBudget() {
        this(Long.MAX_VALUE);
    }

    private MatchBudget(long evaluations) {
        this.evaluations = evaluations;
    }

    /**
     * Creates the budget of a check of data: {@value #EVALUATIONS} evaluations and {@value #EVALUATIONS_PER_VALUE}
     * more for each value.
     *
     * @param data the data of the check, which has passed {@link DataNode#requireDataModel(Object)}, so it holds no
     *             cycle; a mapping or a list that several parents share is counted once, with its values
     * @return the budget
     */
    static MatchBudget forData(@Nullable Object data) {
        return new MatchBudget(EVALUATIONS + EVALUATIONS_PER_VALUE * values(data));
    }

    /** The number of values a value holds, itself included: the walk runs over an explicit stack. */
    private static long values(@Nullable Object data) {
        long count = 1;
        Set<Object> walked = FormSchema.identitySet();
        Deque<Object> pending = new ArrayDeque<>();
        if (data != null) {
            pending.push(data);
        }
        while (!pending.isEmpty()) {
            Collection<?> inside = switch (pending.pop()) {
                case Map<?, ?> map when walked.add(map) -> map.values();
                case List<?> list when walked.add(list) -> list;
                default -> List.of();
            };
            count += inside.size();
            for (Object value : inside) {
                if (value instanceof Map<?, ?> || value instanceof List<?>) {
                    pending.push(value);
                }
            }
        }
        return count;
    }

    /** The answer of a match. */
    enum Match {

        /** The expression matches a part of the text. */
        FOUND,

        /** The expression matches no part of the text. */
        NOT_FOUND,

        /** The match was outside a limit, so nothing is known. */
        REFUSED
    }

    /**
     * Runs a check whose matches take this budget.
     *
     * @param check the check
     * @param <T>   the type of its result
     * @return its result, which counts only while {@link #refusals()} is empty
     */
    <T> T during(Supplier<T> check) {
        return ScopedValue.where(CURRENT, this).call(check::get);
    }

    /**
     * Runs a lookup whose matches take the budget of the running check, or without one a budget of their own.
     *
     * @param lookup the lookup
     * @param <T>    the type of its result
     * @return its result
     */
    static <T> T bounded(Supplier<T> lookup) {
        return CURRENT.isBound() ? lookup.get() : new MatchBudget().during(lookup);
    }

    /**
     * The budget of the running check.
     *
     * @return the budget; a new one outside a check, as when the validator checks a schema against its meta-schema
     */
    static MatchBudget current() {
        return CURRENT.isBound() ? CURRENT.get() : new MatchBudget();
    }

    /**
     * Counts one evaluation of a keyword against the budget of the running check.
     *
     * @return whether the evaluation may be made: {@code false} once the check has used its evaluations, and then for
     *         every further one; always {@code true} outside a check, as when the validator checks a schema against
     *         its meta-schema
     */
    static boolean evaluation() {
        return !CURRENT.isBound() || CURRENT.get().evaluate();
    }

    private boolean evaluate() {
        if (evaluations == 0) {
            spent = true;
            return false;
        }
        evaluations--;
        return true;
    }

    /**
     * Whether the check has asked for more evaluations than its budget holds, so nothing it found counts.
     *
     * @return whether an evaluation was refused
     */
    boolean spent() {
        return spent;
    }

    /**
     * Searches a value for an expression, as the keyword {@code pattern} does.
     *
     * @param pattern the expression
     * @param value   the value
     * @param pointer the JSON Pointer of the value, for the refusal
     * @return the answer
     */
    Match value(Pattern pattern, String value, String pointer) {
        return match(pattern, value, pointer, TOO_LONG);
    }

    /**
     * Searches a property name for an expression, as the keyword {@code patternProperties} does.
     *
     * @param pattern the expression
     * @param name    the property name
     * @param pointer the JSON Pointer of the object that holds the property, for the refusal: it never names the
     *                property
     * @return the answer
     */
    Match name(Pattern pattern, String name, String pointer) {
        return match(pattern, name, pointer, NAME_TOO_LONG);
    }

    private Match match(Pattern pattern, String text, String pointer, String tooLong) {
        if (text.length() > MAX_LENGTH) {
            return refuse(pointer, tooLong);
        }
        allowed += (long) READS_PER_CHARACTER * text.length();
        try {
            return pattern.matcher(new CountedText(text, 0, text.length())).find() ? Match.FOUND : Match.NOT_FOUND;
        } catch (Exhausted | StackOverflowError _) {
            // the matcher holds no state beyond this call, so a match that ran out of stack leaves nothing behind
            return refuse(pointer, TOO_COSTLY);
        }
    }

    private Match refuse(String pointer, String message) {
        Map<String, Violation> apart = within;
        (apart == null ? refused : apart).putIfAbsent(pointer, new Violation(pointer, message));
        return Match.REFUSED;
    }

    /**
     * Runs the validation of a value inside the data, which the validator reads as a root
     * ({@link DataNode#root(Object)}): the matches take this budget, and their refusals are returned with the JSON
     * Pointers within the value instead of being recorded, since only the caller knows the place of the value. The
     * caller records them with {@link #refuseBelow(String, List)} for every place the value lies at.
     *
     * @param validation the validation, which runs on the calling thread and starts no other one apart
     * @param <T>        the type of its result
     * @return its result with the refusals, in the order of the validation
     * @throws IllegalStateException if a validation apart is running: its refusals would be recorded at a place within
     *                               the outer value
     */
    <T> Apart<T> apart(Supplier<T> validation) {
        if (within != null) {
            throw new IllegalStateException("a validation apart inside another one");
        }
        Map<String, Violation> collected = new LinkedHashMap<>();
        within = collected;
        try {
            return new Apart<>(validation.get(), List.copyOf(collected.values()));
        } finally {
            within = null;
        }
    }

    /**
     * Records the refusals of a validation that ran apart at a place of its value.
     *
     * @param base     the JSON Pointer of the value from the root of the data
     * @param refusals the refusals, with JSON Pointers within the value
     */
    void refuseBelow(String base, List<Violation> refusals) {
        for (Violation refusal : refusals) {
            String pointer = base + refusal.pointer();
            refused.putIfAbsent(pointer, new Violation(pointer, refusal.message()));
        }
    }

    /**
     * The answer of a validation that ran apart.
     *
     * @param result  the result of the validation
     * @param refused the refused matches, with JSON Pointers within the validated value
     * @param <T>     the type of the result
     */
    record Apart<T>(T result, List<Violation> refused) {
    }

    /**
     * The refused matches.
     *
     * @return one violation for each location, in the order of the check; the one violation
     *         {@link #TOO_MANY_EVALUATIONS} at the document for a check beyond its evaluations, whose matches say
     *         nothing either; empty when every match was decided and every evaluation made
     */
    List<Violation> refusals() {
        if (spent) {
            return List.of(new Violation("", TOO_MANY_EVALUATIONS));
        }
        return List.copyOf(refused.values());
    }

    /** A text that counts the reads of its characters, those of a part the match takes included. */
    private final class CountedText implements CharSequence {

        private final String text;
        private final int start;
        private final int end;

        CountedText(String text, int start, int end) {
            this.text = text;
            this.start = start;
            this.end = end;
        }

        @Override
        public int length() {
            return end - start;
        }

        @Override
        public char charAt(int index) {
            if (used >= allowed) {
                throw new Exhausted();
            }
            used++;
            Objects.checkIndex(index, length());
            return text.charAt(start + index);
        }

        @Override
        public CharSequence subSequence(int from, int to) {
            Objects.checkFromToIndex(from, to, length());
            return new CountedText(text, start + from, start + to);
        }

        @Override
        public String toString() {
            return text.substring(start, end);
        }
    }

    /** Ends a match that would read more than the budget allows. */
    private static final class Exhausted extends RuntimeException {

        private static final long serialVersionUID = 1L;

        Exhausted() {
            super(TOO_COSTLY, (@Nullable Throwable) null, false, false);
        }
    }
}
