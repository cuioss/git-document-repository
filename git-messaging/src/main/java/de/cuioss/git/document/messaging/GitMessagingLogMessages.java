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

import de.cuioss.tools.logging.LogRecord;
import de.cuioss.tools.logging.LogRecordModel;

/**
 * The {@link LogRecord} holder of {@code git-messaging} (GDR-GEN-4). Identifiers carry the prefix {@value #PREFIX} and
 * follow the CUI ranges: INFO 1-99, WARN 100-199, ERROR 200-299. The catalogue is
 * {@code git-messaging/doc/LogMessages.adoc}.
 * <p>
 * No message carries anything GDR-NFR-3 and GDR-MSG-8 forbid: a message names a count, the id of a communication type,
 * the name of an outcome or the fixed detail of a refusal, never a subject, a text, an address, a pseudonym or a
 * configured value.
 *
 * @since 0.1
 */
public final class GitMessagingLogMessages {

    /** The prefix of every identifier of {@code git-messaging}. */
    public static final String PREFIX = "GIT_MESSAGING";

    private GitMessagingLogMessages() {
        // holder of constants
    }

    /**
     * Messages at level INFO.
     *
     * @since 0.1
     */
    public static final class INFO {

        /**
         * The messaging was opened: the number of communication types mapped to a channel and the number of types of
         * the fallback chain.
         */
        public static final LogRecord OPENED = LogRecordModel.builder()
                .template("Opened the messaging: %s types mapped to a channel, %s types in the fallback chain")
                .prefix(PREFIX)
                .identifier(1)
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

        /**
         * The messaging was not opened: the detail of the result, which names a key or the channel interface, never a
         * value.
         */
        public static final LogRecord OPEN_REFUSED = LogRecordModel.builder()
                .template("Refused to open the messaging: %s")
                .prefix(PREFIX)
                .identifier(100)
                .build();

        /**
         * A send was refused before any delivery: the name of the outcome and the detail of the result, which names
         * the broken rule of the body or of the call, or is the detail of the person directory for the sender.
         */
        public static final LogRecord SEND_REFUSED = LogRecordModel.builder()
                .template("Refused a send: %s, %s")
                .prefix(PREFIX)
                .identifier(101)
                .build();

        /**
         * A channel did not make a delivery: the id of the communication type the channel was called with and the
         * name of the outcome it reported. The detail of the channel is not logged.
         */
        public static final LogRecord DELIVERY_NOT_MADE = LogRecordModel.builder()
                .template("The channel of the type %s made no delivery: %s")
                .prefix(PREFIX)
                .identifier(102)
                .build();

        private WARN() {
            // holder of constants
        }
    }
}
