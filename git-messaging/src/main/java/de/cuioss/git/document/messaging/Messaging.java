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
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.ServiceConfigurationError;
import java.util.ServiceLoader;
import java.util.function.Function;
import java.util.function.Supplier;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitResult;
import de.cuioss.git.document.store.Attestation;
import de.cuioss.git.document.store.Caller;
import de.cuioss.git.document.store.PersonDirectory;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.tools.logging.CuiLogger;
import org.jspecify.annotations.Nullable;

/**
 * The messaging of an application (GDR-MSG-3): one call sends one body to every recipient over every requested
 * communication type and returns one outcome per type and recipient.
 * <p>
 * A messaging is opened from the section {@code messaging} of the shared configuration, the active
 * {@link PersonDirectory} and the channels of the application ({@link #open(Map, PersonDirectory, Iterable)}), and is
 * immutable from then on. It is safe for concurrent sends when its channels and its directory are.
 * <p>
 * The module delivers each message once: it retries nothing, and a failed or unavailable channel never falls back to
 * another type (GDR-MSG-7). The application decides from the outcomes.
 *
 * @since 0.1
 */
public final class Messaging {

    private static final CuiLogger LOGGER = new CuiLogger(Messaging.class);

    /** The detail of a send without a communication type. */
    static final String NO_TYPES = "types: none";

    /** The name of the channel interface in the details of {@link #open(Map, PersonDirectory, Iterable)}. */
    private static final String SERVICE = MessageChannel.class.getSimpleName();

    private final PersonDirectory persons;
    private final LinkTemplate linkTemplate;
    private final Routes routes;

    private Messaging(PersonDirectory persons, LinkTemplate linkTemplate, Routes routes) {
        this.persons = persons;
        this.linkTemplate = linkTemplate;
        this.routes = routes;
    }

    /**
     * Opens the messaging with the channels {@link ServiceLoader} finds.
     * <p>
     * The channels are those {@code ServiceLoader.load} finds for {@link MessageChannel}, through the {@code provides}
     * directives of the modules or the {@code META-INF/services} files on the class path. They are instantiated only
     * for a configuration that is well-formed and maps a type to a channel. A {@link ServiceConfigurationError} while
     * loading a channel, the error {@link ServiceLoader} documents for a provider that cannot be found, loaded or
     * instantiated, and a {@link LinkageError} of a channel class that reaches the iterator unwrapped, are
     * {@link StoreOutcome#MALFORMED} with the detail {@code MessageChannel: a provider cannot be loaded}; every other
     * exception propagates. Otherwise the result is that of {@link #open(Map, PersonDirectory, Iterable)}.
     *
     * @param configuration the root of the configuration, nested maps keyed by segment
     * @param persons       the active person directory
     * @return {@link MessagingOutcome#OK} with the messaging, or the passed-on {@link StoreOutcome#MALFORMED}
     * @throws NullPointerException if an argument is {@code null}
     */
    public static MessagingResult<Messaging> open(Map<String, ?> configuration, PersonDirectory persons) {
        return open(configuration, persons, Messaging::loadChannels);
    }

    /**
     * Opens the messaging with explicit channels.
     * <p>
     * The section {@code messaging} is read first (GDR-MSG-4, GDR-MSG-5, GDR-MSG-6): {@code messaging.link-template} is
     * required and must give an absolute link, {@code messaging.fallback} defaults to {@code email}, then
     * {@code internal}, and {@code messaging.channels} maps the id of a communication type to the id of a channel.
     * Every channel id of the mapping must be carried by exactly one candidate; a candidate no mapping names is left
     * alone. The id of every candidate is read once per call. A success is logged as {@code GIT_MESSAGING-1}, a refusal
     * as {@code GIT_MESSAGING-100} with its detail.
     *
     * @param configuration the root of the configuration, nested maps keyed by segment
     * @param persons       the active person directory, which resolves the sender and every recipient
     * @param channels      the candidate channels
     * @return {@link MessagingOutcome#OK} with the messaging; or the passed-on {@link StoreOutcome#MALFORMED} with a
     *         detail naming the key that is missing, malformed or unknown, never its value, or naming the channel
     *         interface for a
     *         candidate whose id cannot be read ({@code MessageChannel: a provider id cannot be read}) and the mapping
     *         key whose id no candidate or more than one candidate carries
     *         ({@code MessageChannel: no provider with the id of messaging.channels.<type>})
     * @throws NullPointerException if an argument or a candidate is {@code null}; an exception a candidate throws from
     *                              {@code id()} propagates unchanged
     */
    public static MessagingResult<Messaging> open(Map<String, ?> configuration, PersonDirectory persons,
            Iterable<? extends MessageChannel> channels) {
        Objects.requireNonNull(channels, "channels");
        return open(configuration, persons, () -> {
            List<MessageChannel> candidates = new ArrayList<>();
            channels.forEach(candidate -> candidates.add(Objects.requireNonNull(candidate, "candidate")));
            return StoreResult.ok(candidates);
        });
    }

    private static MessagingResult<Messaging> open(Map<String, ?> configuration, PersonDirectory persons,
            Supplier<StoreResult<List<MessageChannel>>> candidates) {
        Objects.requireNonNull(configuration, "configuration");
        Objects.requireNonNull(persons, "persons");
        var section = MessagingConfiguration.from(configuration);
        if (!section.isOk()) {
            return refuseOpen(section);
        }
        MessagingConfiguration read = Objects.requireNonNull(section.value());
        Map<CommunicationType, MessageChannel> selected = new LinkedHashMap<>();
        if (!read.channels().isEmpty()) {
            var loaded = candidates.get();
            if (!loaded.isOk()) {
                return refuseOpen(loaded);
            }
            var mapped = select(read.channels(), Objects.requireNonNull(loaded.value()));
            if (!mapped.isOk()) {
                return refuseOpen(mapped);
            }
            selected = Objects.requireNonNull(mapped.value());
        }
        LOGGER.info(GitMessagingLogMessages.INFO.OPENED, selected.size(), read.fallback().size());
        return MessagingResult.ok(new Messaging(persons, read.linkTemplate(), new Routes(selected, read.fallback())));
    }

    /**
     * Reads the id of a candidate. A candidate comes from outside the module, so its {@code id()} may return
     * {@code null} against its contract; an exception it throws propagates.
     *
     * @param candidate the candidate
     * @param idOf      the id of a candidate
     * @return the id, or empty when {@code id()} returns {@code null}
     */
    private static Optional<String> readId(MessageChannel candidate, Function<MessageChannel, @Nullable String> idOf) {
        return Optional.ofNullable(idOf.apply(candidate));
    }

    /**
     * Picks the one candidate of every mapped channel id.
     *
     * @param mapping    the channel id of each mapped type
     * @param candidates the candidate channels
     * @return {@link StoreOutcome#OK} with the channel of each mapped type, or {@link StoreOutcome#MALFORMED} when the
     *         id of a candidate cannot be read, or when no candidate or more than one candidate carries a mapped id
     */
    private static StoreResult<Map<CommunicationType, MessageChannel>> select(Map<CommunicationType, String> mapping,
            List<MessageChannel> candidates) {
        // the id of every candidate is read once, keyed by the instance; an instance given twice is one candidate
        Map<MessageChannel, String> ids = new IdentityHashMap<>();
        for (MessageChannel candidate : candidates) {
            if (ids.containsKey(candidate)) {
                continue;
            }
            Optional<String> id = readId(candidate, MessageChannel::id);
            if (id.isEmpty()) {
                LOGGER.debug("The provider %s of %s has no id", candidate.getClass().getName(), SERVICE);
                return StoreResult.of(StoreOutcome.MALFORMED, SERVICE + ": a provider id cannot be read");
            }
            ids.put(candidate, id.get());
        }
        Map<CommunicationType, MessageChannel> selected = new LinkedHashMap<>();
        for (Map.Entry<CommunicationType, String> entry : mapping.entrySet()) {
            String key = MessagingConfiguration.KEY_CHANNELS + "." + entry.getKey().id();
            List<MessageChannel> carrying = ids.entrySet().stream()
                    .filter(candidate -> entry.getValue().equals(candidate.getValue())).map(Map.Entry::getKey)
                    .toList();
            if (carrying.isEmpty()) {
                return StoreResult.of(StoreOutcome.MALFORMED, SERVICE + ": no provider with the id of " + key);
            }
            if (carrying.size() > 1) {
                return StoreResult.of(StoreOutcome.MALFORMED,
                        SERVICE + ": more than one provider with the id of " + key);
            }
            selected.put(entry.getKey(), carrying.getFirst());
        }
        return StoreResult.ok(selected);
    }

    /**
     * Instantiates every channel {@link ServiceLoader} finds.
     *
     * @return {@link StoreOutcome#OK} with the channels, possibly empty, or {@link StoreOutcome#MALFORMED} naming the
     *         channel interface when a provider cannot be loaded; the detail never names the class of the provider
     */
    private static StoreResult<List<MessageChannel>> loadChannels() {
        List<MessageChannel> loaded = new ArrayList<>();
        try {
            for (MessageChannel channel : ServiceLoader.load(MessageChannel.class)) {
                loaded.add(channel);
            }
        } catch (ServiceConfigurationError | LinkageError e) {
            // neither the error nor its message is logged: a failing provider may name a credential in either
            LOGGER.debug("Loading a provider of %s failed with %s", SERVICE, e.getClass().getName());
            return StoreResult.of(StoreOutcome.MALFORMED, SERVICE + ": a provider cannot be loaded");
        }
        return StoreResult.ok(loaded);
    }

    private static MessagingResult<Messaging> refuseOpen(StoreResult<?> refusal) {
        LOGGER.warn(GitMessagingLogMessages.WARN.OPEN_REFUSED, refusal.detail());
        return MessagingResult.passOn(refusal);
    }

    /**
     * Sends one body to every recipient over every requested type.
     * <p>
     * It is {@link #send(Caller, Attestation, List, MessageBody, SendReceipt, CommunicationType...)} with a receipt of
     * its own, which the caller does not see.
     *
     * @param sender      the sender as the application authenticated it
     * @param attestation the attestation of the send
     * @param recipients  the pseudonyms of the recipients
     * @param body        the body
     * @param types       the requested communication types, one or more
     * @return the result of the send
     * @throws NullPointerException if an argument, a recipient or a type is {@code null}
     */
    public MessagingResult<List<DeliveryReport>> send(Caller sender, Attestation attestation, List<String> recipients,
            MessageBody body, CommunicationType... types) {
        return send(sender, attestation, recipients, body, new SendReceipt(), types);
    }

    /**
     * Sends one body to every recipient over every requested type, recording every outcome in a receipt as soon as it
     * is known (GDR-MSG-3).
     * <p>
     * Before any delivery the call is checked, each refusal ending it with nothing delivered:
     * <ol>
     * <li>no type: the passed-on {@link StoreOutcome#MALFORMED}, detail {@code types: none};</li>
     * <li>a body without a document link, with a blank subject or one of more than one line, or above 64 KiB:
     * the passed-on {@link StoreOutcome#MALFORMED}, the detail naming the rule (GDR-MSG-1, GDR-MSG-4);</li>
     * <li>a sender the person directory gives no pseudonym: the directory's outcome, passed on; a sender whose
     * {@link Caller#expecting(String) expected} pseudonym differs from the directory's answer: the passed-on
     * {@link GitOutcome#CONFLICT} with the detail {@link Caller#IDENTITY_CHANGED}.</li>
     * </ol>
     * Then every recipient is resolved through the directory and served on its own; a recipient or a type named twice
     * counts once. A former member and a pseudonym the directory holds no entry for receive nothing, as
     * {@link MessagingOutcome#UNKNOWN_RECIPIENT}; a recipient the directory cannot answer for receives nothing, with the
     * directory's outcome. For a current member:
     * <ol>
     * <li>each requested type is delivered through its channel: {@link CommunicationType#INTERNAL} by pseudonym, every
     * other type to the recipient's {@code preferred} contact of that type, else the first in entry order
     * (GDR-MSG-6). A type without a mapped channel is {@link MessagingOutcome#NO_CHANNEL}; a type whose channel an
     * earlier requested type already used for this recipient is {@link MessagingOutcome#DROPPED};</li>
     * <li>each requested type the recipient has no contact of then falls back along {@code messaging.fallback}: the
     * first type of the chain that has a channel and, unless it is {@code INTERNAL}, a contact of the recipient is
     * delivered as {@link MessagingOutcome#DELIVERED_BY_FALLBACK}, or is {@link MessagingOutcome#DROPPED} when its
     * channel was already used for this recipient. The chain ends there. A chain that reaches no such type, and an
     * empty one, is {@link MessagingOutcome#NO_ADDRESS}.</li>
     * </ol>
     * A channel that reports a failure is not followed by a fallback, and nothing is retried. The attestation is not
     * read by the module: an {@link Delivery.Internal} delivery hands it to the channel of {@code INTERNAL}, whose save
     * checks it.
     *
     * @param sender      the sender as the application authenticated it
     * @param attestation the attestation of the send
     * @param recipients  the pseudonyms of the recipients, possibly none
     * @param body        the body
     * @param receipt     the receipt, emptied first and filled as the send proceeds
     * @param types       the requested communication types, one or more
     * @return {@link MessagingOutcome#OK} with one {@link DeliveryReport} per recipient and type, in the order of the
     *         recipients and, within a recipient, of the types; or the refusal of the call, nothing delivered
     * @throws NullPointerException if an argument, a recipient or a type is {@code null}; an exception of the directory
     *                              or of a channel propagates unchanged, the receipt holding what was done before
     */
    public MessagingResult<List<DeliveryReport>> send(Caller sender, Attestation attestation, List<String> recipients,
            MessageBody body, SendReceipt receipt, CommunicationType... types) {
        Objects.requireNonNull(receipt, "receipt").clear();
        Objects.requireNonNull(sender, "sender");
        Objects.requireNonNull(attestation, "attestation");
        Objects.requireNonNull(body, "body");
        var to = distinct(recipients, "recipients", "recipient");
        var requested = distinct(List.of(Objects.requireNonNull(types, "types")), "types", "type");
        if (requested.isEmpty()) {
            return refuseSend(StoreResult.of(StoreOutcome.MALFORMED, NO_TYPES));
        }
        var refusal = body.refusal();
        if (refusal.isPresent()) {
            return refuseSend(StoreResult.of(StoreOutcome.MALFORMED, refusal.get()));
        }
        StoreResult<String> resolved = persons.pseudonym(sender.authority(), sender.subject());
        String pseudonym = resolved.value();
        if (!resolved.isOk() || pseudonym == null) {
            return refuseSend(resolved.isOk() ? StoreResult.of(StoreOutcome.UNAVAILABLE, Dispatch.NO_ANSWER) : resolved);
        }
        if (sender.expectedPseudonym() != null && !pseudonym.equals(sender.expectedPseudonym())) {
            return refuseSend(StoreResult.passOn(GitResult.of(GitOutcome.CONFLICT, Caller.IDENTITY_CHANGED)));
        }
        var dispatch = new Dispatch(persons, routes, new Sender(sender.expecting(pseudonym), attestation, pseudonym),
                body, linkTemplate.fill(Objects.requireNonNull(body.link())), receipt);
        List<DeliveryReport> reports = new ArrayList<>();
        for (String recipient : to) {
            reports.addAll(dispatch.to(recipient, requested));
        }
        return MessagingResult.ok(List.copyOf(reports));
    }

    /** The elements of a list in their order, each once. */
    private static <E> List<E> distinct(List<E> elements, String list, String element) {
        var distinct = new LinkedHashSet<E>();
        for (E each : Objects.requireNonNull(elements, list)) {
            distinct.add(Objects.requireNonNull(each, element));
        }
        return List.copyOf(distinct);
    }

    private static MessagingResult<List<DeliveryReport>> refuseSend(StoreResult<?> refusal) {
        MessagingResult<List<DeliveryReport>> refused = MessagingResult.passOn(refusal);
        LOGGER.warn(GitMessagingLogMessages.WARN.SEND_REFUSED, MessagingResult.name(refused.outcome()),
                refused.detail());
        return refused;
    }
}
