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
 * Whether a {@link MessageChannel} made its delivery, recorded for the send before the channel returns (GDR-MSG-5,
 * GDR-MSG-7).
 * <p>
 * A channel reports its delivery with the {@link ChannelResult} it returns. A channel whose call can end with an
 * exception after the message reached the recipient has no result to report it with: the local inbox saves the message
 * and the store then calls the index contributors and commit listeners of the application, whose exception propagates
 * in place of the result. Such a channel implements
 * {@link MessageChannel#deliver(Delivery, DeliveryReceipt) the form of deliver that takes a receipt} and calls
 * {@link #recordMade()} as soon as the delivery is made. The send reads the receipt only when the call of the channel
 * ends with an exception: it then records the delivery in its {@link SendReceipt} as made, and the exception propagates
 * unchanged. A result the channel returns stands for itself, whatever the receipt holds.
 * <p>
 * The send creates one receipt per call of a channel. A receipt is confined to the thread of that call: it is neither
 * synchronised nor safe for concurrent use. {@link #toString()} renders whether the delivery was made, nothing of the
 * message (GDR-MSG-8).
 *
 * @since 0.1
 */
public final class DeliveryReceipt {

    private boolean made;

    /**
     * Creates a receipt of a delivery not made, for one call of a channel.
     */
    public DeliveryReceipt() {
        // filled by the channel it is passed to
    }

    /**
     * Records that the delivery is made: the message reached the recipient, whatever the rest of the call does.
     */
    public void recordMade() {
        made = true;
    }

    /**
     * Tells whether the channel recorded its delivery as made.
     *
     * @return whether {@link #recordMade()} was called
     */
    public boolean isMade() {
        return made;
    }

    /**
     * Renders whether the delivery was made.
     *
     * @return the rendering
     */
    @Override
    public String toString() {
        return "DeliveryReceipt[made=" + made + "]";
    }
}
