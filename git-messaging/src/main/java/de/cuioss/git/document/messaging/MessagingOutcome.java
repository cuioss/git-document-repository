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

/**
 * The closed list of outcomes of {@code git-messaging} (GDR-GEN-3, GDR-MSG-7).
 * <p>
 * An operation of {@code git-messaging} reports either one of these constants or a non-success outcome of the store it
 * passes on ({@link MessagingResult.PassedOn}); an expected non-success is never signalled by an exception. {@link #OK}
 * is the success of a call, {@link #DELIVERED} and {@link #DELIVERED_BY_FALLBACK} are the successes of one delivery;
 * every other constant says that a delivery was not made. The list carries no domain term.
 *
 * @since 0.1
 */
public enum MessagingOutcome implements MessagingResult.Outcome {

    /**
     * Success of a call: the messaging was opened, or a send ran. It says nothing about a single delivery, each of which
     * has its own outcome in a {@link DeliveryReport}.
     */
    OK,

    /** Delivered: the channel of the requested type made the delivery. */
    DELIVERED,

    /**
     * Delivered by fallback: the recipient has no contact of the requested type, and the channel of a type of
     * {@code messaging.fallback} made the delivery (GDR-MSG-6). The report names the requested and the used type.
     */
    DELIVERED_BY_FALLBACK,

    /**
     * No address: the recipient has no contact of the requested type, and the fallback is off or its chain ended
     * without a delivery (GDR-MSG-6).
     */
    NO_ADDRESS,

    /**
     * Unknown recipient: a former member, or a pseudonym the person directory holds no entry for (GDR-MSG-3). The
     * recipient receives nothing over any type.
     */
    UNKNOWN_RECIPIENT,

    /** No channel: {@code messaging.channels} maps the requested type to no channel (GDR-MSG-5). It does not fall back. */
    NO_CHANNEL,

    /**
     * Dropped: the delivery was left out because its channel was already called for this recipient in this send. That
     * is a fallback that lands there, or the later of two requested types on one channel (GDR-MSG-6). The report names
     * the type the channel was called with. Another report of this recipient names the same used type with another
     * outcome, which tells whether the recipient was reached.
     */
    DROPPED,

    /** Failed: the channel reports that the delivery failed. It does not fall back and is not retried. */
    FAILED,

    /** Unavailable: the channel cannot be reached. It does not fall back and is not retried. */
    UNAVAILABLE;

    /**
     * Tells whether this outcome is a success: {@link #OK}, {@link #DELIVERED} or {@link #DELIVERED_BY_FALLBACK}.
     *
     * @return whether the call ran or the delivery was made
     */
    @Override
    public boolean isSuccess() {
        return this == OK || this == DELIVERED || this == DELIVERED_BY_FALLBACK;
    }
}
