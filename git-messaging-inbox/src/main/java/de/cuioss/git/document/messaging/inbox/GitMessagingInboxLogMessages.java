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

import de.cuioss.tools.logging.LogRecord;
import de.cuioss.tools.logging.LogRecordModel;

/**
 * The {@link LogRecord} holder of {@code git-messaging-inbox} (GDR-GEN-4). Identifiers carry the prefix {@value #PREFIX}
 * and follow the CUI ranges: INFO 1-99, WARN 100-199, ERROR 200-299. The catalogue is
 * {@code git-messaging-inbox/doc/LogMessages.adoc}.
 * <p>
 * No message carries anything GDR-NFR-3 forbids: a message names a count, a period, the name of an outcome or the fixed
 * detail of a refusal, never a subject, a text, a link, a pseudonym or the id of a message.
 *
 * @since 0.1
 */
public final class GitMessagingInboxLogMessages {

    /** The prefix of every identifier of {@code git-messaging-inbox}. */
    public static final String PREFIX = "GIT_MESSAGING_INBOX";

    private GitMessagingInboxLogMessages() {
        // holder of constants
    }

    /**
     * Messages at level INFO.
     *
     * @since 0.1
     */
    public static final class INFO {

        /** The inbox was opened: the retention of done messages in force. */
        public static final LogRecord OPENED = LogRecordModel.builder()
                .template("Opened the inbox, done messages are kept for %s")
                .prefix(PREFIX)
                .identifier(1)
                .build();

        /** A run of the retention ended: the number of messages it removed. */
        public static final LogRecord EXPIRED = LogRecordModel.builder()
                .template("Removed %s done messages after their retention")
                .prefix(PREFIX)
                .identifier(2)
                .build();

        /** The messages of one person were erased: their number. */
        public static final LogRecord ERASED = LogRecordModel.builder()
                .template("Erased the inbox of one person: %s messages removed")
                .prefix(PREFIX)
                .identifier(3)
                .build();

        /** The open messages were carried into a new repository: the number of messages and of inboxes. */
        public static final LogRecord CARRIED = LogRecordModel.builder()
                .template("Carried %s open messages of %s inboxes into the new repository")
                .prefix(PREFIX)
                .identifier(4)
                .build();

        private INFO() {
            // holder of constants
        }
    }

    /**
     * Messages at level WARN.
     *
     * @since 0.1
     */
    public static final class WARN {

        /** The inbox was not opened: the detail of the result, which names a configuration key or a class. */
        public static final LogRecord OPEN_REFUSED = LogRecordModel.builder()
                .template("Refused to open the inbox: %s")
                .prefix(PREFIX)
                .identifier(100)
                .build();

        /** The draft of a write that was not saved could not be discarded: the name of the outcome of the discard. */
        public static final LogRecord DRAFT_KEPT = LogRecordModel.builder()
                .template("Could not discard the draft of an inbox write that was not saved: %s")
                .prefix(PREFIX)
                .identifier(101)
                .build();

        /** A run of the retention could not write one inbox: the name of the outcome of its save. */
        public static final LogRecord EXPIRY_INCOMPLETE = LogRecordModel.builder()
                .template("The retention kept the expired messages of one inbox: %s")
                .prefix(PREFIX)
                .identifier(102)
                .build();

        /** A run of the retention kept files that are no message, those no send writes included: their number. */
        public static final LogRecord UNREADABLE_KEPT = LogRecordModel.builder()
                .template("The retention kept %s files that cannot be read as messages")
                .prefix(PREFIX)
                .identifier(103)
                .build();

        private WARN() {
            // holder of constants
        }
    }
}
