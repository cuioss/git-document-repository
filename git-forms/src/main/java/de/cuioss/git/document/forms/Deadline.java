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

import java.time.temporal.TemporalAmount;
import java.util.Objects;


import org.jspecify.annotations.Nullable;

/**
 * A deadline of a workflow per state (GDR-FORMS-6), as the file of the stages and deadlines of a kind declares it under
 * {@code deadlines} ({@link StageSet}).
 * <p>
 * A duration is an ISO 8601 duration, read as a {@link java.time.Period} ({@code P14D}, {@code P1Y}) or, when it has a
 * time part, as a {@link java.time.Duration} ({@code PT12H}). {@link Deadlines} evaluates a deadline, computed and
 * never stored, against the instant at which the document entered its current state:
 * <ul>
 * <li>{@link Within} is due at the entering instant plus the amount;</li>
 * <li>{@link ReviewInterval} is due at the latest {@code entered + k * amount}, {@code k} at least 1, that is at or
 * before the instant asked about, so it is due again at every multiple of the interval while the state lasts;</li>
 * <li>{@link DateField} is due at the value of the field it names: an ISO 8601 date ({@code 2026-12-01}),
 * due at the start of that day in UTC, or a date-time with an offset ({@code 2026-12-01T09:00:00+01:00}); a missing
 * field, a value that is no string or a string of neither form gives no deadline;</li>
 * <li>{@link FieldOffset} is due at the value of the field it names, read as for {@link DateField}, plus
 * its offset. The schema of the kind declares the field with {@code "format": "date-time"}, or with
 * {@code "format": "date"} when the offset is a {@link java.time.Period}, which counts whole days from the start of
 * that day in UTC; {@link DocumentDefinition#of} refuses every other combination.</li>
 * </ul>
 * A {@link java.time.Period} is added in UTC, as calendar months and days of an {@link java.time.OffsetDateTime} at
 * {@link java.time.ZoneOffset#UTC} (so {@code P1M} from 31 January ends on the last day of February); a
 * {@link java.time.Duration} is added to the instant. A deadline is due at an instant when its due instant is at or
 * before it: the bound is inclusive.
 * <p>
 * A deadline may carry a {@link Condition} on the data of the document joined with its parts, the key {@code when}: a
 * deadline whose condition does not hold for a document gives no deadline for it, and one whose condition holds, or
 * that has none, is evaluated by its rule.
 * <p>
 * A deadline may name a field that ends it, the key {@code met-by}: once the document holds a value in that
 * field, other than an empty string, the deadline is {@link Deadlines.Status#MET} and no longer due, whatever the
 * value is and whenever it was entered. A deadline whose rule gives no due instant for a document has no status,
 * with or without a value in that field. Without {@code met-by} a deadline is {@link Deadlines.Status#OPEN} until its
 * due instant and {@link Deadlines.Status#MISSED} from it on.
 *
 * @param state the state the deadline belongs to, a state of its workflow
 * @param rule  the rule of the deadline
 * @param when  the condition under which the deadline applies, or {@code null} for a deadline that always applies
 * @param metBy the field that ends the deadline once it is set, a top-level property or a JSON Pointer,
 *              or {@code null} for a deadline nothing ends
 * @since 0.1
 */
public record Deadline(String state, Rule rule, @Nullable Condition when, @Nullable String metBy) {

    private static final String FIELD = "field";

    /**
     * Checks the components.
     *
     * @param state the state
     * @param rule  the rule
     * @param when  the condition, or {@code null}
     * @param metBy the field that ends the deadline, or {@code null}
     * @throws NullPointerException     if {@code state} or {@code rule} is {@code null}
     * @throws IllegalArgumentException if {@code metBy} is blank, or starts with {@code /} and is no JSON Pointer
     */
    public Deadline {
        Objects.requireNonNull(state, "state");
        Objects.requireNonNull(rule, "rule");
        if (metBy != null && metBy.isBlank()) {
            throw new IllegalArgumentException("metBy: blank");
        }
        if (metBy != null) {
            DataField.require("metBy", metBy);
        }
    }

    /**
     * Creates a deadline nothing ends.
     *
     * @param state the state
     * @param rule  the rule
     * @param when  the condition, or {@code null}
     * @throws NullPointerException if {@code state} or {@code rule} is {@code null}
     */
    public Deadline(String state, Rule rule, @Nullable Condition when) {
        this(state, rule, when, null);
    }

    /**
     * The rule of a deadline: exactly one of the keys {@code within}, {@code review-interval} and {@code field}, the
     * last with or without {@code offset}.
     *
     * @since 0.1
     */
    public sealed interface Rule permits Within, ReviewInterval, DateField, FieldOffset {
    }

    /**
     * Due after entering the state: the key {@code within}.
     *
     * @param amount the positive duration after entering the state
     * @since 0.1
     */
    public record Within(TemporalAmount amount) implements Rule {

        /**
         * Checks the amount.
         *
         * @param amount the amount
         * @throws NullPointerException if {@code amount} is {@code null}
         */
        public Within {
            Objects.requireNonNull(amount, "amount");
        }
    }

    /**
     * Due periodically while in the state: the key {@code review-interval}.
     *
     * @param amount the positive interval
     * @since 0.1
     */
    public record ReviewInterval(TemporalAmount amount) implements Rule {

        /**
         * Checks the amount.
         *
         * @param amount the amount
         * @throws NullPointerException if {@code amount} is {@code null}
         */
        public ReviewInterval {
            Objects.requireNonNull(amount, "amount");
        }
    }

    /**
     * Due at the date of a data field: the key {@code field}.
     *
     * @param field the name of a top-level property, or a JSON Pointer (RFC 6901) into the document joined with its
     *              parts
     * @since 0.1
     */
    public record DateField(String field) implements Rule {

        /**
         * Checks the field.
         *
         * @param field the field
         * @throws NullPointerException     if {@code field} is {@code null}
         * @throws IllegalArgumentException if {@code field} starts with {@code /} and is no JSON Pointer
         */
        public DateField {
            DataField.require(FIELD, Objects.requireNonNull(field, FIELD));
        }
    }

    /**
     * Due an offset after the date of a data field: the keys {@code field} and {@code offset}.
     *
     * @param field  the name of a top-level property, or a JSON Pointer (RFC 6901) into the document joined with its
     *               parts
     * @param offset the positive duration added to the value of the field
     * @since 0.1
     */
    public record FieldOffset(String field, TemporalAmount offset) implements Rule {

        /**
         * Checks the components.
         *
         * @param field  the field
         * @param offset the offset
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if {@code field} starts with {@code /} and is no JSON Pointer
         */
        public FieldOffset {
            DataField.require(FIELD, Objects.requireNonNull(field, FIELD));
            Objects.requireNonNull(offset, "offset");
        }
    }
}
