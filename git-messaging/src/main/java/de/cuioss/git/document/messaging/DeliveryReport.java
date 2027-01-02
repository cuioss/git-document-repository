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
package de.cuioss.git.document.messaging;

import java.util.Objects;


import org.jspecify.annotations.Nullable;

/**
 * The outcome of one requested communication type for one recipient (GDR-MSG-7): a send returns exactly one report per
 * type and recipient.
 * <p>
 * The outcome is a constant of {@link MessagingOutcome} other than {@link MessagingOutcome#OK}, or an outcome passed
 * on: that of a person directory that cannot answer for the recipient, or that of a channel. {@link #used()} names the
 * type whose channel the report is about:
 * <ul>
 * <li>{@link MessagingOutcome#DELIVERED}: the requested type;</li>
 * <li>{@link MessagingOutcome#DELIVERED_BY_FALLBACK}: the type of the fallback that delivered, never the requested
 * one;</li>
 * <li>{@link MessagingOutcome#DROPPED}: the type the channel was already called with. The report of this recipient with
 * the same used type and another outcome tells whether the recipient was reached;</li>
 * <li>a failure of a channel: the type the channel was called with, the requested one or that of a fallback;</li>
 * <li>{@code null} when no channel was called: {@link MessagingOutcome#NO_ADDRESS},
 * {@link MessagingOutcome#UNKNOWN_RECIPIENT}, {@link MessagingOutcome#NO_CHANNEL} and an outcome of the directory.</li>
 * </ul>
 * A detail names no subject, text, address or name (GDR-MSG-8). {@link #toString()} renders the types and the outcome,
 * never the recipient.
 *
 * @param recipient the pseudonym of the recipient, as the send received it
 * @param requested the requested type
 * @param outcome   the outcome of that type for that recipient
 * @param used      the type whose channel the report is about, or {@code null}
 * @param detail    the detail of a non-success; {@code null} for a delivery
 * @since 0.1
 */
public record DeliveryReport(String recipient, CommunicationType requested, MessagingResult.Outcome outcome,
@Nullable CommunicationType used, @Nullable String detail) {

    /**
     * Checks the invariants of the report.
     *
     * @param recipient the recipient
     * @param requested the requested type
     * @param outcome   the outcome
     * @param used      the used type, or {@code null}
     * @param detail    the detail, or {@code null}
     * @throws NullPointerException     if {@code recipient}, {@code requested} or {@code outcome} is {@code null}
     * @throws IllegalArgumentException if the outcome is {@link MessagingOutcome#OK}, the outcome of a call; if a
     *                                  delivery carries a detail or a non-success none; if
     *                                  {@link MessagingOutcome#DELIVERED} names another type than the requested one, or
     *                                  {@link MessagingOutcome#DELIVERED_BY_FALLBACK} none or the requested one; or if
     *                                  {@link MessagingOutcome#DROPPED} names no type
     */
    public DeliveryReport {
        Objects.requireNonNull(recipient, "recipient");
        Objects.requireNonNull(requested, "requested");
        Objects.requireNonNull(outcome, "outcome");
        if (outcome == MessagingOutcome.OK) {
            throw new IllegalArgumentException("OK is the outcome of a call, not of a delivery");
        }
        if (outcome.isSuccess() != (detail == null) || detail != null && detail.isBlank()) {
            throw new IllegalArgumentException("a delivery carries no detail, a non-success needs one: " + outcome);
        }
        boolean usesRequested = requested.equals(used);
        if (outcome == MessagingOutcome.DELIVERED && !usesRequested
                || outcome == MessagingOutcome.DELIVERED_BY_FALLBACK && (used == null || usesRequested)
                || outcome == MessagingOutcome.DROPPED && used == null) {
            throw new IllegalArgumentException("the used type does not fit the outcome: " + outcome);
        }
    }

    /**
     * Tells whether the recipient received the message for this requested type.
     *
     * @return whether the outcome is {@link MessagingOutcome#DELIVERED} or
     *         {@link MessagingOutcome#DELIVERED_BY_FALLBACK}
     */
    public boolean isDelivered() {
        return outcome.isSuccess();
    }

    /**
     * Renders the requested type, the outcome and the used type, never the recipient or the detail (GDR-MSG-8).
     *
     * @return the rendering
     */
    @Override
    public String toString() {
        return "DeliveryReport[requested=" + requested.id() + ", outcome=" + MessagingResult.name(outcome) + ", used="
                + (used == null ? null : used.id()) + "]";
    }
}
