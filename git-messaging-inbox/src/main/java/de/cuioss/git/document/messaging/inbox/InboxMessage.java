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

import java.net.URI;
import java.time.Instant;
import java.util.Objects;


import de.cuioss.git.document.messaging.MessageBody;
import org.jspecify.annotations.Nullable;

/**
 * One message of an inbox, as the search returns it (GDR-INBOX-2).
 * <p>
 * The subject and the text are personal data. {@link #toString()} renders the id and the status only (GDR-NFR-3).
 *
 * @param recipient the pseudonym of the recipient, whose branch holds the message
 * @param id        the ULID of the message
 * @param blobId    the full blob id of the message file, which {@link Inbox#markDone} takes as the state the caller read
 * @param sender    the pseudonym of the sender
 * @param body      the subject, the plain text and the typed link of the document
 * @param link      the link to the document as it was filled when the message was sent
 * @param received  the instant the inbox took the message
 * @param done      the instant the recipient marked the message done; {@code null} for an open message
 * @since 0.1
 */
public record InboxMessage(String recipient, String id, String blobId, String sender, MessageBody body, URI link,
Instant received, @Nullable Instant done) {

    /**
     * Checks that every component but {@code done} is present.
     *
     * @param recipient the pseudonym of the recipient
     * @param id        the id
     * @param blobId    the blob id
     * @param sender    the pseudonym of the sender
     * @param body      the body
     * @param link      the link
     * @param received  the instant of the delivery
     * @param done      the instant it was marked done, or {@code null}
     * @throws NullPointerException if a component other than {@code done} is {@code null}
     */
    public InboxMessage {
        Objects.requireNonNull(recipient, "recipient");
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(blobId, "blobId");
        Objects.requireNonNull(sender, "sender");
        Objects.requireNonNull(body, "body");
        Objects.requireNonNull(link, "link");
        Objects.requireNonNull(received, "received");
    }

    /**
     * Tells whether the recipient marked the message done.
     *
     * @return whether the message is done
     */
    public boolean isDone() {
        return done != null;
    }

    /**
     * Renders the id and the status, never a pseudonym, a subject, a text or a link.
     *
     * @return the rendering
     */
    @Override
    public String toString() {
        return "InboxMessage[id=" + id + ", done=" + isDone() + "]";
    }
}
