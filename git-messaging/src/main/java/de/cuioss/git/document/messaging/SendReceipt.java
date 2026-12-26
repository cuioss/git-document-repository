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

import java.util.ArrayList;
import java.util.List;

/**
 * What a send has done so far, recorded for its caller as each outcome is known (GDR-MSG-7).
 * <p>
 * A channel that throws ends the send with its exception in place of the result, so the caller would not learn which
 * deliveries were made before. A caller that needs to know creates a receipt and passes it to the form of
 * {@link Messaging#send(de.cuioss.git.document.store.Caller, de.cuioss.git.document.store.Attestation, List,
 * MessageBody, SendReceipt, CommunicationType...) send} that takes one. The send records every {@link DeliveryReport}
 * on the calling thread as soon as its outcome is known, a delivery right after its channel returned, so the receipt
 * holds them whether the send returns its result or throws. A channel that throws after its delivery is made, as an
 * inbox does when a listener of the store throws after the message is saved, records that in the
 * {@link DeliveryReceipt} of its call ({@link MessageChannel#deliver(Delivery, DeliveryReceipt)}), and the receipt
 * then holds the report of that delivery as well, {@link MessagingOutcome#DELIVERED} or
 * {@link MessagingOutcome#DELIVERED_BY_FALLBACK}. The delivery of a channel that throws without such a record has no
 * report, and whether it was made is unknown. The module retries nothing, and a send knows nothing of an
 * earlier one: a caller that sends again after an exception leaves out what the receipt reports as delivered. A
 * type it sends again can still reach a channel the receipt already reports a delivery over: by fallback, which a
 * messaging opened with an empty {@code messaging.fallback} excludes, or directly, when the type shares its channel
 * with a delivered one. A caller that must not deliver twice over one channel therefore also leaves out every type
 * whose channel the receipt reports as used.
 * <p>
 * The reports are in the order their outcomes became known, which for a recipient with a fallback differs from the
 * order of the result. Every send empties the receipt first ({@link #clear()}), before it checks its other arguments,
 * so it holds nothing of an earlier send.
 * <p>
 * A receipt is confined to the thread of its call: it is neither synchronised nor safe for concurrent sends.
 * {@link #toString()} renders the number of reports only (GDR-MSG-8).
 *
 * @since 0.1
 */
public final class SendReceipt {

    private final List<DeliveryReport> reports = new ArrayList<>();

    /**
     * Creates an empty receipt, for one send.
     */
    public SendReceipt() {
        // filled by the send it is passed to
    }

    /**
     * Returns the reports recorded so far.
     *
     * @return an immutable copy, in the order the outcomes became known; empty when the send ended before a recipient
     *         was resolved
     */
    public List<DeliveryReport> reports() {
        return List.copyOf(reports);
    }

    /**
     * Empties the receipt. Every send does so first.
     */
    public void clear() {
        reports.clear();
    }

    /**
     * Records a report.
     *
     * @param report the report
     */
    void add(DeliveryReport report) {
        reports.add(report);
    }

    /**
     * Renders the number of reports only.
     *
     * @return the rendering
     */
    @Override
    public String toString() {
        return "SendReceipt[reports=" + reports.size() + "]";
    }
}
