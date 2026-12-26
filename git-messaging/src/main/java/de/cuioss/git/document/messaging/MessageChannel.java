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

/**
 * The channel SPI (GDR-MSG-5): an application implements one channel per way it reaches a person, such as e-mail or a
 * chat tool, and {@code messaging.channels} maps each communication type to at most one of them by its {@link #id()}.
 * The local inbox is the channel of {@link CommunicationType#INTERNAL}.
 * <p>
 * A channel is found through {@link java.util.ServiceLoader}, or handed to
 * {@link Messaging#open(java.util.Map, de.cuioss.git.document.store.PersonDirectory, Iterable)} as an instance. A
 * channel a mapping names is called from every thread that sends, so it is safe for concurrent calls.
 * <p>
 * An implementation reports every failure it expects as a {@link ChannelResult}: a server that refuses the message as
 * {@link MessagingOutcome#FAILED}, one that cannot be reached as {@link MessagingOutcome#UNAVAILABLE}, the outcome of a
 * save as that outcome passed on. It throws nothing beyond the {@link NullPointerException} of a {@code null}
 * argument. The send catches nothing around a call of a channel: an exception it throws propagates unchanged to the
 * caller of the send, and the deliveries made before it are those the {@link SendReceipt} of the send holds. A channel
 * whose call can end with an exception after its delivery is made, as that of the local inbox does when a commit
 * listener of the application throws after the save, implements {@link #deliver(Delivery, DeliveryReceipt)} and records
 * the delivery in the receipt: the {@link SendReceipt} then holds it as well.
 * <p>
 * The module calls a channel once per recipient of a send and never again for the same message. A channel
 * attempts its delivery once as well: whether to send again is the caller's decision, taken from the reports.
 *
 * @since 0.1
 */
public interface MessageChannel {

    /**
     * Returns the id of the channel, the value {@code messaging.channels} names it by.
     *
     * @return the id, never blank
     */
    String id();

    /**
     * Delivers one message to one recipient.
     * <p>
     * The delivery is an {@link Delivery.Internal} one exactly when its type is {@link CommunicationType#INTERNAL}; a
     * channel mapped to other types only receives {@link Delivery.External} deliveries. The body is plain text: the
     * channel delivers it as such and never as markup.
     *
     * @param delivery the message for one recipient
     * @return {@link ChannelResult#delivered()}, or the failure as a result whose detail names no subject, text,
     *         address or name
     * @throws NullPointerException if {@code delivery} is {@code null}; any other exception of the implementation
     *                              propagates unchanged through the send, which catches none
     */
    ChannelResult deliver(Delivery delivery);

    /**
     * Delivers one message to one recipient and records in a receipt that the delivery is made, for a call that ends
     * with an exception afterwards. This is the form the send calls.
     * <p>
     * The default calls {@link #deliver(Delivery)} and records nothing, which is right for a channel that returns once
     * its delivery is made. A channel that goes on after its delivery with a step that can throw overrides this form,
     * calls {@link DeliveryReceipt#recordMade()} as soon as the message reached the recipient, and lets its
     * {@link #deliver(Delivery)} call this form with a receipt of its own.
     *
     * @param delivery the message for one recipient
     * @param receipt  the receipt of this call, confined to its thread
     * @return as {@link #deliver(Delivery)}
     * @throws NullPointerException if an argument is {@code null}; any other exception of the implementation
     *                              propagates unchanged through the send, which then records the delivery as made when
     *                              the receipt says so
     */
    default ChannelResult deliver(Delivery delivery, DeliveryReceipt receipt) {
        Objects.requireNonNull(receipt, "receipt");
        return deliver(delivery);
    }
}
