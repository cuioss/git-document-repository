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

import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.anyString;
import static org.easymock.EasyMock.capture;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.getCurrentArgument;
import static org.easymock.EasyMock.mock;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitResult;
import de.cuioss.git.document.store.Caller;
import de.cuioss.git.document.store.PersonDirectory;
import de.cuioss.git.document.store.PersonEntry;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.TypedLink.DocumentLink;
import de.cuioss.git.document.store.Ulid;
import de.cuioss.test.generator.Generators;
import org.easymock.Capture;
import org.easymock.CaptureType;
import org.jspecify.annotations.Nullable;

/**
 * The fixtures of the tests of {@code git-messaging}: a person directory and channels as EasyMock mocks, a
 * configuration as the nested map an application hands in, and generated bodies, pseudonyms and addresses.
 */
final class MessagingFixtures {

    /** The authority of every sender of the tests. */
    static final String AUTHORITY = "https://idp.example";

    /** The link template of the configurations of the tests. */
    static final String TEMPLATE = "https://app.example/{alias}/{kind}/{id}";

    /** A communication type of the catalog beside the two constants. */
    static final CommunicationType TEAMS = CommunicationType.of("teams");

    /** A second communication type of the catalog. */
    static final CommunicationType SMS = CommunicationType.of("sms");

    private MessagingFixtures() {
        // static fixtures only
    }

    /** A generated word of letters. */
    static String word() {
        return Generators.letterStrings(6, 12).next();
    }

    /** A generated pseudonym. */
    static String pseudonym() {
        return "p-" + word();
    }

    /** A generated address. */
    static String address() {
        return word() + "@" + word() + ".example";
    }

    /** A sender of {@value #AUTHORITY} with a generated subject. */
    static Caller sender() {
        return Caller.of(AUTHORITY, word());
    }

    /** A document link with a generated id. */
    static DocumentLink link() {
        return new DocumentLink("register", "note", Ulid.next());
    }

    /** A body a send accepts, with a generated subject and text. */
    static MessageBody body() {
        return new MessageBody(word(), word() + "\n" + word(), link());
    }

    /** A current member with the contacts in their order. */
    static PersonEntry.Member member(String pseudonym, PersonEntry.Contact... contacts) {
        return new PersonEntry.Member(pseudonym, word(), Set.of(), List.of(contacts), null, null);
    }

    /** A contact of a type that is not preferred. */
    static PersonEntry.Contact contact(CommunicationType type, String value) {
        return new PersonEntry.Contact(type.id(), value, false);
    }

    /**
     * A configuration with {@value #TEMPLATE}.
     *
     * @param fallback the ids of {@code messaging.fallback}; {@code null} leaves the key out
     * @param channels the mapping {@code messaging.channels}
     */
    static Map<String, Object> configuration(@Nullable List<String> fallback, Map<String, String> channels) {
        Map<String, Object> section = new LinkedHashMap<>();
        section.put("link-template", TEMPLATE);
        if (fallback != null) {
            section.put("fallback", fallback);
        }
        section.put("channels", channels);
        return Map.of("messaging", section);
    }

    /** The messaging a result carries, asserted opened. */
    static Messaging opened(MessagingResult<Messaging> result) {
        assertTrue(result.isOk(), () -> "the messaging is opened: " + result.detail());
        return Objects.requireNonNull(result.value(), "a success carries the messaging");
    }

    /** The reports a result carries, asserted sent. */
    static List<DeliveryReport> sent(MessagingResult<List<DeliveryReport>> result) {
        assertTrue(result.isOk(), () -> "the send ran: " + result.detail());
        return Objects.requireNonNull(result.value(), "a success carries the reports");
    }

    /**
     * A person directory as an EasyMock mock: it resolves every pair of authority and subject to one pseudonym and
     * answers the entry of a pseudonym from a map the test fills, the passed-on {@link GitOutcome#NOT_FOUND} for every
     * other pseudonym, as the contract of {@link PersonDirectory#entry(String)} states.
     */
    static final class Persons {

        /** The answer of the directory for a pseudonym without an entry. */
        static final StoreResult<PersonEntry> NOT_FOUND = StoreResult
                .passOn(GitResult.of(GitOutcome.NOT_FOUND, "pseudonym: no entry"));

        private final Map<String, StoreResult<PersonEntry>> entries = new HashMap<>();
        private final String senderPseudonym = pseudonym();
        private final PersonDirectory directory = mock(PersonDirectory.class);

        Persons() {
            this(null);
        }

        /**
         * @param senderAnswer the answer for the pseudonym of a sender; {@code null} resolves it to
         *                     {@link #senderPseudonym()}
         */
        Persons(@Nullable StoreResult<String> senderAnswer) {
            expect(directory.pseudonym(anyString(), anyString()))
                    .andStubReturn(senderAnswer == null ? StoreResult.ok(senderPseudonym) : senderAnswer);
            expect(directory.entry(anyString()))
                    .andStubAnswer(() -> entries.getOrDefault((String) getCurrentArgument(0), NOT_FOUND));
            replay(directory);
        }

        /** Adds a current member with the contacts and returns its pseudonym. */
        String member(PersonEntry.Contact... contacts) {
            String pseudonym = pseudonym();
            entries.put(pseudonym, StoreResult.ok(MessagingFixtures.member(pseudonym, contacts)));
            return pseudonym;
        }

        /** Sets the answer of the directory for a pseudonym. */
        void answer(String pseudonym, StoreResult<PersonEntry> answer) {
            entries.put(pseudonym, answer);
        }

        String senderPseudonym() {
            return senderPseudonym;
        }

        PersonDirectory directory() {
            return directory;
        }
    }

    /**
     * A channel as an EasyMock mock that answers its id and returns one result for every delivery, capturing each.
     *
     * @param channel  the mock
     * @param captured the deliveries the channel received
     */
    record TestChannel(MessageChannel channel, Capture<Delivery> captured) {

        /** The deliveries the channel received, in their order. */
        List<Delivery> deliveries() {
            return captured.hasCaptured() ? captured.getValues() : List.of();
        }
    }

    /** A channel that makes every delivery. */
    static TestChannel channel(String id) {
        return channel(id, ChannelResult.delivered());
    }

    /** A channel that returns the result for every delivery. */
    static TestChannel channel(String id, ChannelResult result) {
        MessageChannel channel = mock(MessageChannel.class);
        Capture<Delivery> captured = Capture.newInstance(CaptureType.ALL);
        expect(channel.id()).andStubReturn(id);
        expect(channel.deliver(capture(captured), anyObject(DeliveryReceipt.class))).andStubReturn(result);
        replay(channel);
        return new TestChannel(channel, captured);
    }
}
