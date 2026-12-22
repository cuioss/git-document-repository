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


import de.cuioss.git.document.store.StoreResult;
import org.jspecify.annotations.Nullable;

/**
 * What a {@link MessageChannel} reports for one delivery (GDR-MSG-5): {@link MessagingOutcome#DELIVERED}, or the
 * expected failure as an outcome with its detail.
 * <p>
 * A channel reports one of four outcomes, and the record refuses every other one:
 * <ul>
 * <li>{@link MessagingOutcome#DELIVERED}: the channel took the message for the recipient;</li>
 * <li>{@link MessagingOutcome#FAILED}: the delivery failed, for example a server that refuses the message;</li>
 * <li>{@link MessagingOutcome#UNAVAILABLE}: the channel cannot be reached;</li>
 * <li>a non-success of the store passed on ({@link MessagingResult.PassedOn}): the outcome of a save a channel makes,
 * as the local inbox does.</li>
 * </ul>
 * A detail never names the subject, the text or the address of the message, nor a name (GDR-MSG-8): the send puts it
 * into the {@link DeliveryReport} unchanged.
 *
 * @param outcome the outcome
 * @param detail  the detail of a non-success; {@code null} for {@link MessagingOutcome#DELIVERED}
 * @since 0.1
 */
public record ChannelResult(MessagingResult.Outcome outcome, @Nullable String detail) {

    private static final ChannelResult DELIVERED = new ChannelResult(MessagingOutcome.DELIVERED, null);

    /**
     * Checks the invariants of the result.
     *
     * @param outcome the outcome
     * @param detail  the detail, or {@code null}
     * @throws NullPointerException     if {@code outcome} is {@code null}
     * @throws IllegalArgumentException if the outcome is none a channel reports; if a delivery carries a detail; or if
     *                                  a non-success carries no detail or a blank one
     */
    public ChannelResult {
        Objects.requireNonNull(outcome, "outcome");
        if (outcome == MessagingOutcome.DELIVERED) {
            if (detail != null) {
                throw new IllegalArgumentException("a delivery carries no detail");
            }
        } else {
            if (outcome != MessagingOutcome.FAILED && outcome != MessagingOutcome.UNAVAILABLE
                    && !(outcome instanceof MessagingResult.PassedOn)) {
                throw new IllegalArgumentException("not an outcome of a channel: " + outcome);
            }
            if (detail == null || detail.isBlank()) {
                throw new IllegalArgumentException("a non-success needs a detail: " + outcome);
            }
        }
    }

    /**
     * Returns the result of a delivery the channel made.
     *
     * @return a {@link MessagingOutcome#DELIVERED} result
     */
    public static ChannelResult delivered() {
        return DELIVERED;
    }

    /**
     * Creates the result of a failed delivery.
     *
     * @param detail the detail, already safe
     * @return a {@link MessagingOutcome#FAILED} result
     */
    public static ChannelResult failed(String detail) {
        return new ChannelResult(MessagingOutcome.FAILED, detail);
    }

    /**
     * Creates the result of a channel that cannot be reached.
     *
     * @param detail the detail, already safe
     * @return a {@link MessagingOutcome#UNAVAILABLE} result
     */
    public static ChannelResult unavailable(String detail) {
        return new ChannelResult(MessagingOutcome.UNAVAILABLE, detail);
    }

    /**
     * Passes on the non-success of a store result, keeping its outcome and its detail.
     *
     * @param result the non-success of the store
     * @return a result with the outcome {@link MessagingResult.PassedOn} of the store outcome and the store detail
     * @throws NullPointerException     if {@code result} is {@code null}
     * @throws IllegalArgumentException if the result is a success
     */
    public static ChannelResult passOn(StoreResult<?> result) {
        Objects.requireNonNull(result, "result");
        if (result.isOk()) {
            throw new IllegalArgumentException("a success is not passed on");
        }
        return new ChannelResult(new MessagingResult.PassedOn(result.outcome()), result.detail());
    }

    /**
     * Tells whether the channel made the delivery.
     *
     * @return whether the outcome is {@link MessagingOutcome#DELIVERED}
     */
    public boolean isDelivered() {
        return outcome == MessagingOutcome.DELIVERED;
    }
}
