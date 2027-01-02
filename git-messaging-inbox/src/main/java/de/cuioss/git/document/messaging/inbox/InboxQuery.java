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
package de.cuioss.git.document.messaging.inbox;

import java.time.Instant;
import java.util.Objects;


import org.jspecify.annotations.Nullable;

/**
 * The query record of the inbox search (GDR-INBOX-2): the messages of one recipient, restricted by their status and by
 * the time they were received. A match satisfies every criterion the record sets.
 * <p>
 * The search returns what the application asks for: whether the user in front of it may read the inbox of the recipient
 * is the application's decision.
 *
 * @param recipient      the pseudonym of the recipient
 * @param status         whether a match is open or done
 * @param receivedAfter  the instant a match was received after, the instant itself excluded; {@code null} restricts
 *                       nothing
 * @param receivedBefore the instant a match was received before, the instant itself excluded; {@code null} restricts
 *                       nothing
 * @since 0.1
 */
public record InboxQuery(String recipient, Status status, @Nullable Instant receivedAfter,
@Nullable Instant receivedBefore) {

    /**
     * Whether a message is open or done.
     *
     * @since 0.1
     */
    public enum Status {

        /** Every message matches. */
        ANY,

        /** The recipient has not marked the message done. */
        OPEN,

        /** The recipient has marked the message done. */
        DONE
    }

    /**
     * Checks that the recipient and the status are present.
     *
     * @param recipient      the pseudonym of the recipient
     * @param status         the status
     * @param receivedAfter  the lower bound, or {@code null}
     * @param receivedBefore the upper bound, or {@code null}
     * @throws NullPointerException if {@code recipient} or {@code status} is {@code null}
     */
    public InboxQuery {
        Objects.requireNonNull(recipient, "recipient");
        Objects.requireNonNull(status, "status");
    }

    /**
     * Returns the query of every message of a recipient, open and done.
     *
     * @param recipient the pseudonym of the recipient
     * @return the query
     * @throws NullPointerException if {@code recipient} is {@code null}
     */
    public static InboxQuery of(String recipient) {
        return new InboxQuery(recipient, Status.ANY, null, null);
    }

    /**
     * Returns this query with a status.
     *
     * @param restricted the status
     * @return the query
     * @throws NullPointerException if {@code restricted} is {@code null}
     */
    public InboxQuery withStatus(Status restricted) {
        return new InboxQuery(recipient, restricted, receivedAfter, receivedBefore);
    }

    /**
     * Returns this query for the messages received after an instant.
     *
     * @param instant the instant, itself excluded
     * @return the query
     * @throws NullPointerException if {@code instant} is {@code null}
     */
    public InboxQuery withReceivedAfter(Instant instant) {
        return new InboxQuery(recipient, status, Objects.requireNonNull(instant, "instant"), receivedBefore);
    }

    /**
     * Returns this query for the messages received before an instant.
     *
     * @param instant the instant, itself excluded
     * @return the query
     * @throws NullPointerException if {@code instant} is {@code null}
     */
    public InboxQuery withReceivedBefore(Instant instant) {
        return new InboxQuery(recipient, status, receivedAfter, Objects.requireNonNull(instant, "instant"));
    }

    /** Whether a message satisfies the status and the bounds. */
    boolean matches(InboxMessage message) {
        boolean ofStatus = switch (status) {
            case ANY -> true;
            case OPEN -> !message.isDone();
            case DONE -> message.isDone();
        };
        return ofStatus && (receivedAfter == null || message.received().isAfter(receivedAfter))
                && (receivedBefore == null || message.received().isBefore(receivedBefore));
    }

    /**
     * Renders the type only, never a pseudonym (GDR-NFR-3).
     *
     * @return the rendering
     */
    @Override
    public String toString() {
        return "InboxQuery";
    }
}
