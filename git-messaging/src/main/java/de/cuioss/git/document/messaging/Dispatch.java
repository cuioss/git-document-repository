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

import java.net.URI;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.store.PersonDirectory;
import de.cuioss.git.document.store.PersonEntry;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.tools.logging.CuiLogger;
import org.jspecify.annotations.Nullable;

/**
 * The deliveries of one send (GDR-MSG-3, GDR-MSG-6, GDR-MSG-7): what the send resolved once, the sender and the filled
 * link, and the delivery of the body to one recipient after the other.
 * <p>
 * A recipient is served in two passes. The first delivers every requested type the recipient can be reached over
 * directly; the second lets every requested type without a contact fall back along the chain. The channels the first
 * pass used are therefore known to every fallback, whatever the order of the requested types. A requested type whose
 * own channel serves the recipient is dropped in either pass, so two types on one channel give one delivery in
 * whichever order the call names them.
 */
final class Dispatch {

    private static final CuiLogger LOGGER = new CuiLogger(Dispatch.class);

    /** The detail of a former member among the recipients. */
    static final String FORMER_MEMBER = "recipient: a former member";

    /** The detail of a recipient the directory holds no entry for. */
    static final String NO_ENTRY = "recipient: no entry in the person directory";

    /** The detail of a directory that answers a success without a value. */
    static final String NO_ANSWER = "person directory: a success without a value";

    /** The detail of a requested type without a mapped channel. */
    static final String NO_CHANNEL = "type: no channel mapped";

    /** The detail of a recipient without a contact when the fallback is off or reaches no type. */
    static final String NO_ADDRESS = "recipient: no contact of the type, and no fallback reached one";

    /** The detail of a requested type whose own channel was already called for the recipient. */
    static final String DROPPED_REQUESTED = "type: its channel is already used for this recipient";

    /** The detail of a fallback that lands on a used channel. */
    static final String DROPPED_FALLBACK = "fallback: its channel is already used for this recipient";

    private final PersonDirectory persons;
    private final Routes routes;
    private final Sender sender;
    private final MessageBody body;
    private final URI link;
    private final SendReceipt receipt;

    /**
     * Creates the deliveries of one send.
     *
     * @param persons     the person directory
     * @param routes      the channel of each mapped type and the fallback chain
     * @param sender  the sender, as the send resolved it
     * @param body    the checked body
     * @param link    the filled link
     * @param receipt     the receipt every report is recorded in
     */
    Dispatch(PersonDirectory persons, Routes routes, Sender sender, MessageBody body, URI link, SendReceipt receipt) {
        this.persons = persons;
        this.routes = routes;
        this.sender = sender;
        this.body = body;
        this.link = link;
        this.receipt = receipt;
    }

    /**
     * Delivers the body to one recipient over the requested types.
     *
     * @param recipient the pseudonym of the recipient
     * @param requested the requested types, each once
     * @return one report per requested type, in their order
     */
    List<DeliveryReport> to(String recipient, List<CommunicationType> requested) {
        StoreResult<PersonEntry> entry = persons.entry(recipient);
        if (entry.value() instanceof PersonEntry.Member member) {
            return toMember(recipient, member, requested);
        }
        List<DeliveryReport> reports = new ArrayList<>();
        for (CommunicationType type : requested) {
            reports.add(recorded(notServed(recipient, type, entry)));
        }
        return reports;
    }

    /** The report of a recipient that is no current member, or that the directory cannot answer for. */
    private static DeliveryReport notServed(String recipient, CommunicationType type, StoreResult<PersonEntry> entry) {
        if (entry.value() instanceof PersonEntry.FormerMember) {
            return new DeliveryReport(recipient, type, MessagingOutcome.UNKNOWN_RECIPIENT, null, FORMER_MEMBER);
        }
        if (entry.isOk()) {
            return new DeliveryReport(recipient, type, new MessagingResult.PassedOn(StoreOutcome.UNAVAILABLE), null,
                    NO_ANSWER);
        }
        if (entry.outcome() == StoreOutcome.MALFORMED || entry.outcome() instanceof StoreResult.PassedOn(var git)
                && git == GitOutcome.NOT_FOUND) {
            return new DeliveryReport(recipient, type, MessagingOutcome.UNKNOWN_RECIPIENT, null, NO_ENTRY);
        }
        return new DeliveryReport(recipient, type, new MessagingResult.PassedOn(entry.outcome()), null,
                entry.detail());
    }

    private List<DeliveryReport> toMember(String recipient, PersonEntry.Member member,
            List<CommunicationType> requested) {
        // the type each channel was called with for this recipient, by the channel instance
        Map<MessageChannel, CommunicationType> used = new IdentityHashMap<>();
        @Nullable DeliveryReport[] reports = new DeliveryReport[requested.size()];
        for (int index = 0; index < reports.length; index++) {
            reports[index] = direct(recipient, member, requested.get(index), used).map(this::recorded).orElse(null);
        }
        for (int index = 0; index < reports.length; index++) {
            if (reports[index] == null) {
                reports[index] = recorded(fallBack(recipient, member, requested.get(index), used));
            }
        }
        return Arrays.stream(reports).map(Objects::requireNonNull).toList();
    }

    /**
     * Serves a requested type without the fallback.
     *
     * @return the report, or empty for a recipient without a contact of the type, which the fallback serves
     */
    private Optional<DeliveryReport> direct(String recipient, PersonEntry.Member member, CommunicationType type,
            Map<MessageChannel, CommunicationType> used) {
        Optional<MessageChannel> mapped = routes.channel(type);
        if (mapped.isEmpty()) {
            return Optional.of(new DeliveryReport(recipient, type, MessagingOutcome.NO_CHANNEL, null, NO_CHANNEL));
        }
        MessageChannel channel = mapped.get();
        CommunicationType earlier = used.get(channel);
        if (earlier != null) {
            return Optional.of(new DeliveryReport(recipient, type, MessagingOutcome.DROPPED, earlier,
                    DROPPED_REQUESTED));
        }
        Optional<Delivery> delivery = delivery(recipient, member, type);
        if (delivery.isEmpty()) {
            return Optional.empty();
        }
        used.put(channel, type);
        ChannelResult result = deliver(channel, delivery.get(),
                () -> new DeliveryReport(recipient, type, MessagingOutcome.DELIVERED, type, null));
        return Optional.of(new DeliveryReport(recipient, type, result.outcome(), type, result.detail()));
    }

    /** Serves a requested type the recipient has no contact of along the fallback chain. */
    private DeliveryReport fallBack(String recipient, PersonEntry.Member member, CommunicationType requested,
            Map<MessageChannel, CommunicationType> used) {
        // its own channel may serve the recipient by now, for a later requested type or an earlier fallback
        Optional<CommunicationType> serving = routes.channel(requested).map(used::get);
        if (serving.isPresent()) {
            return new DeliveryReport(recipient, requested, MessagingOutcome.DROPPED, serving.get(),
                    DROPPED_REQUESTED);
        }
        for (CommunicationType step : routes.fallback()) {
            Optional<MessageChannel> mapped = routes.channel(step);
            Optional<Delivery> delivery = delivery(recipient, member, step);
            if (mapped.isPresent() && delivery.isPresent()) {
                return land(recipient, requested, step, mapped.get(), delivery.get(), used);
            }
        }
        return new DeliveryReport(recipient, requested, MessagingOutcome.NO_ADDRESS, null, NO_ADDRESS);
    }

    /** Ends a fallback chain at the first type the recipient can be reached over: delivered, or dropped. */
    private DeliveryReport land(String recipient, CommunicationType requested, CommunicationType step,
            MessageChannel channel, Delivery delivery, Map<MessageChannel, CommunicationType> used) {
        CommunicationType earlier = used.get(channel);
        if (earlier != null) {
            return new DeliveryReport(recipient, requested, MessagingOutcome.DROPPED, earlier, DROPPED_FALLBACK);
        }
        used.put(channel, step);
        ChannelResult result = deliver(channel, delivery, () -> new DeliveryReport(recipient, requested,
                MessagingOutcome.DELIVERED_BY_FALLBACK, step, null));
        return new DeliveryReport(recipient, requested,
                result.isDelivered() ? MessagingOutcome.DELIVERED_BY_FALLBACK : result.outcome(), step,
                result.detail());
    }

    /**
     * Builds the delivery of a type to a member.
     *
     * @return the delivery; empty for a type other than {@code INTERNAL} the member has no contact of
     */
    private Optional<Delivery> delivery(String recipient, PersonEntry.Member member, CommunicationType type) {
        if (type.isInternal()) {
            return Optional.of(new Delivery.Internal(sender.caller(), sender.attestation(), sender.pseudonym(), recipient,
                    body, link));
        }
        return address(member, type)
                .map(address -> new Delivery.External(sender.pseudonym(), recipient, type, address, body, link));
    }

    /** The preferred contact of a type, else the first in entry order (GDR-MSG-6). */
    private static Optional<String> address(PersonEntry.Member member, CommunicationType type) {
        @Nullable String first = null;
        for (PersonEntry.Contact contact : member.contacts()) {
            if (!contact.type().equals(type.id())) {
                continue;
            }
            if (contact.preferred()) {
                return Optional.of(contact.value());
            }
            if (first == null) {
                first = contact.value();
            }
        }
        return Optional.ofNullable(first);
    }

    /**
     * Calls a channel once; an exception it throws propagates. A delivery the channel recorded as made before its call
     * ended with an exception is recorded in the receipt of the send, since no result reports it.
     *
     * @param channel  the channel
     * @param delivery the delivery
     * @param made     the report of the delivery as made
     * @return the result of the channel
     */
    private ChannelResult deliver(MessageChannel channel, Delivery delivery, Supplier<DeliveryReport> made) {
        var delivered = new DeliveryReceipt();
        boolean returned = false;
        try {
            ChannelResult result = Objects.requireNonNull(channel.deliver(delivery, delivered), "channel result");
            returned = true;
            if (!result.isDelivered()) {
                LOGGER.warn(GitMessagingLogMessages.WARN.DELIVERY_NOT_MADE, delivery.type().id(),
                        MessagingResult.name(result.outcome()));
            }
            return result;
        } finally {
            if (!returned && delivered.isMade()) {
                receipt.add(made.get());
            }
        }
    }

    private DeliveryReport recorded(DeliveryReport report) {
        receipt.add(report);
        return report;
    }
}
