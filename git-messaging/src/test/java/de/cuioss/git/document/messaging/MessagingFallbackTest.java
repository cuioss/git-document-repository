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

import static de.cuioss.git.document.messaging.MessagingFixtures.SMS;
import static de.cuioss.git.document.messaging.MessagingFixtures.TEAMS;
import static de.cuioss.git.document.messaging.MessagingFixtures.address;
import static de.cuioss.git.document.messaging.MessagingFixtures.body;
import static de.cuioss.git.document.messaging.MessagingFixtures.channel;
import static de.cuioss.git.document.messaging.MessagingFixtures.configuration;
import static de.cuioss.git.document.messaging.MessagingFixtures.contact;
import static de.cuioss.git.document.messaging.MessagingFixtures.opened;
import static de.cuioss.git.document.messaging.MessagingFixtures.sender;
import static de.cuioss.git.document.messaging.MessagingFixtures.sent;
import static de.cuioss.git.document.messaging.MessagingFixtures.word;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.stream.Stream;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitResult;
import de.cuioss.git.document.messaging.MessagingFixtures.Persons;
import de.cuioss.git.document.messaging.MessagingFixtures.TestChannel;
import de.cuioss.git.document.store.Attestation;
import de.cuioss.git.document.store.PersonEntry;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The address of a delivery, the fallback along {@code messaging.fallback} and the outcomes of both (GDR-MSG-6,
 * GDR-MSG-7), over three channels: {@code chat} for the types {@code teams} and {@code sms}, {@code mail} for
 * {@code email} and {@code inbox} for {@code internal}. Each channel is an EasyMock mock that captures what it
 * receives, so a test asserts which channel was called, with which address, and how often.
 */
@EnableGeneratorController
@EnableTestLogger(rootLevel = TestLogLevel.DEBUG)
@DisplayName("Address resolution and fallback (GDR-MSG-6, GDR-MSG-7)")
class MessagingFallbackTest {

    private static final Map<String, String> MAPPING = Map.of("teams", "chat", "sms", "chat", "email", "mail",
            "internal", "inbox");

    private final Persons persons = new Persons();
    private TestChannel chat = channel("chat");
    private TestChannel mail = channel("mail");
    private TestChannel inbox = channel("inbox");

    /** Opens the messaging over the three channels; {@code null} leaves {@code messaging.fallback} out. */
    private Messaging messaging(@Nullable List<String> fallback) {
        return opened(Messaging.open(configuration(fallback, MAPPING), persons.directory(),
                List.of(chat.channel(), mail.channel(), inbox.channel())));
    }

    private List<DeliveryReport> send(Messaging messaging, String recipient, CommunicationType... types) {
        return sent(messaging.send(sender(), Attestation.empty(), List.of(recipient), body(), types));
    }

    private static String addressOf(Delivery delivery) {
        return assertInstanceOf(Delivery.External.class, delivery).address();
    }

    @Test
    @DisplayName("GDR-MSG-6: a recipient without a contact of the requested type is reached by the fallback")
    void recipientWithoutRequestedTypeIsReachedByFallback() {
        String address = address();
        String recipient = persons.member(contact(CommunicationType.EMAIL, address));

        var reports = send(messaging(null), recipient, TEAMS);

        assertAll("delivered over email in place of teams",
                () -> assertEquals(List.of(new DeliveryReport(recipient, TEAMS, MessagingOutcome.DELIVERED_BY_FALLBACK,
                        CommunicationType.EMAIL, null)), reports, "the report names the requested and the used type"),
                () -> assertTrue(reports.getFirst().isDelivered(), "a delivery by fallback is a success"),
                () -> assertEquals(List.of(), chat.deliveries(), "the channel of the requested type is not called"),
                () -> assertEquals(1, mail.deliveries().size(), "one delivery over email"),
                () -> assertEquals(address, addressOf(mail.deliveries().getFirst()), "to the email contact"),
                () -> assertEquals(CommunicationType.EMAIL, mail.deliveries().getFirst().type(), "of the used type"),
                () -> assertEquals(List.of(), inbox.deliveries(), "the chain ended at its first delivery"));
    }

    @Test
    @DisplayName("GDR-MSG-6: the default chain ends in INTERNAL, which needs no contact")
    void defaultChainEndsInInternal() {
        String recipient = persons.member();

        var reports = send(messaging(null), recipient, TEAMS);

        assertAll("delivered to the inbox",
                () -> assertEquals(List.of(new DeliveryReport(recipient, TEAMS, MessagingOutcome.DELIVERED_BY_FALLBACK,
                        CommunicationType.INTERNAL, null)), reports, "by fallback over internal"),
                () -> assertEquals(1, inbox.deliveries().size(), "one delivery to the inbox"),
                () -> assertInstanceOf(Delivery.Internal.class, inbox.deliveries().getFirst(), "an internal one"),
                () -> assertEquals(List.of(), mail.deliveries(), "no contact of email, so that step is passed"));
    }

    @Test
    @DisplayName("GDR-MSG-6: a fallback landing on a channel the call requested is dropped and reported")
    void fallbackOntoRequestedChannelIsDropped() {
        String recipient = persons.member(contact(CommunicationType.EMAIL, address()));

        var reports = send(messaging(null), recipient, TEAMS, CommunicationType.EMAIL);

        assertAll("one delivery over email, the fallback of teams dropped",
                () -> assertEquals(List.of(
                                new DeliveryReport(recipient, TEAMS, MessagingOutcome.DROPPED, CommunicationType.EMAIL,
                                        Dispatch.DROPPED_FALLBACK),
                                new DeliveryReport(recipient, CommunicationType.EMAIL, MessagingOutcome.DELIVERED,
                                        CommunicationType.EMAIL, null)),
                        reports, "DROPPED names the type whose delivery uses the channel"),
                () -> assertEquals(1, mail.deliveries().size(), "at most one delivery per channel"),
                () -> assertEquals(List.of(), inbox.deliveries(), "the chain ends at the dropped step"),
                () -> assertEquals(List.of(), chat.deliveries(), "no contact of teams"));
    }

    @Test
    @DisplayName("GDR-MSG-6: a fallback landing on a channel whose delivery failed is dropped, the recipient not reached")
    void fallbackOntoFailedChannelIsDropped() {
        var failure = ChannelResult.failed("server: refused the message");
        mail = channel("mail", failure);
        String recipient = persons.member(contact(CommunicationType.EMAIL, address()));

        var reports = send(messaging(null), recipient, TEAMS, CommunicationType.EMAIL);

        assertAll("the report of the used type tells that nothing was delivered",
                () -> assertEquals(List.of(
                                new DeliveryReport(recipient, TEAMS, MessagingOutcome.DROPPED, CommunicationType.EMAIL,
                                        Dispatch.DROPPED_FALLBACK),
                                new DeliveryReport(recipient, CommunicationType.EMAIL, MessagingOutcome.FAILED,
                                        CommunicationType.EMAIL, failure.detail())), reports),
                () -> assertEquals(1, mail.deliveries().size(), "the channel is called once"),
                () -> assertEquals(List.of(), inbox.deliveries(), "no delivery over another channel"));
    }

    @Test
    @DisplayName("GDR-MSG-6: a fallback landing on a channel an earlier fallback reached is dropped and reported")
    void fallbackOntoChannelOfEarlierFallbackIsDropped() {
        String recipient = persons.member();

        var reports = send(messaging(List.of("internal")), recipient, TEAMS, CommunicationType.EMAIL);

        assertAll("one delivery to the inbox",
                () -> assertEquals(List.of(
                                new DeliveryReport(recipient, TEAMS, MessagingOutcome.DELIVERED_BY_FALLBACK,
                                        CommunicationType.INTERNAL, null),
                                new DeliveryReport(recipient, CommunicationType.EMAIL, MessagingOutcome.DROPPED,
                                        CommunicationType.INTERNAL, Dispatch.DROPPED_FALLBACK)),
                        reports, "the second fallback is dropped"),
                () -> assertEquals(1, inbox.deliveries().size(), "at most one delivery per channel"));
    }

    static Stream<ChannelResult> failures() {
        return Stream.of(ChannelResult.failed("server: refused the message"),
                ChannelResult.unavailable("server: not reached"),
                ChannelResult.passOn(StoreResult.passOn(GitResult.of(GitOutcome.UNREACHABLE, "remote: not reached"))));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("failures")
    @DisplayName("GDR-MSG-6: a failed or unavailable channel does not fall back")
    void failedChannelDoesNotFallBack(ChannelResult failure) {
        mail = channel("mail", failure);
        String recipient = persons.member(contact(CommunicationType.EMAIL, address()));

        var reports = send(messaging(null), recipient, CommunicationType.EMAIL);

        assertAll("the failure is the outcome, nothing else is tried",
                () -> assertEquals(List.of(new DeliveryReport(recipient, CommunicationType.EMAIL, failure.outcome(),
                        CommunicationType.EMAIL, failure.detail())), reports, "the outcome and detail of the channel"),
                () -> assertEquals(1, mail.deliveries().size(), "the channel is called once and not retried"),
                () -> assertEquals(List.of(), inbox.deliveries(), "no fallback to internal"));
        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                GitMessagingLogMessages.WARN.DELIVERY_NOT_MADE.resolveIdentifierString());
        LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                "type email made no delivery: " + MessagingResult.name(failure.outcome()));
    }

    @Test
    @DisplayName("GDR-MSG-6: a fallback whose channel fails ends the chain with that failure")
    void failedFallbackChannelEndsChain() {
        var failure = ChannelResult.unavailable("server: not reached");
        mail = channel("mail", failure);
        String recipient = persons.member(contact(CommunicationType.EMAIL, address()));

        var reports = send(messaging(null), recipient, TEAMS);

        assertAll("the fallback failed and is not followed by another",
                () -> assertEquals(List.of(new DeliveryReport(recipient, TEAMS, MessagingOutcome.UNAVAILABLE,
                        CommunicationType.EMAIL, failure.detail())), reports, "the used type differs from the requested"),
                () -> assertEquals(List.of(), inbox.deliveries(), "no fallback to internal"));
    }

    @Test
    @DisplayName("GDR-MSG-6: an empty messaging.fallback turns the fallback off")
    void emptyFallbackTurnsItOff() {
        String recipient = persons.member(contact(CommunicationType.EMAIL, address()));

        var reports = send(messaging(List.of()), recipient, TEAMS);

        assertAll("no address, no delivery",
                () -> assertEquals(List.of(new DeliveryReport(recipient, TEAMS, MessagingOutcome.NO_ADDRESS, null,
                        Dispatch.NO_ADDRESS)), reports, "NO_ADDRESS without a used type"),
                () -> assertEquals(List.of(), mail.deliveries(), "email is not tried"),
                () -> assertEquals(List.of(), inbox.deliveries(), "internal is not tried"));
    }

    @Test
    @DisplayName("GDR-MSG-7: NO_ADDRESS remains when the chain ends without a delivery")
    void chainWithoutDeliveryIsNoAddress() {
        String recipient = persons.member(contact(TEAMS, address()));

        var reports = send(messaging(List.of("email", "fax", "sms")), recipient, SMS);

        assertAll("no step of the chain reaches the recipient",
                () -> assertEquals(List.of(new DeliveryReport(recipient, SMS, MessagingOutcome.NO_ADDRESS, null,
                                Dispatch.NO_ADDRESS)), reports,
                        "email has no contact, fax no channel, sms is the requested type"),
                () -> assertEquals(List.of(), chat.deliveries(), "the teams contact is no address of sms"));
    }

    @Test
    @DisplayName("GDR-MSG-6: of two requested types on one channel the first with a contact is delivered, the later dropped")
    void twoRequestedTypesOnOneChannel() {
        String teams = address();
        String recipient = persons.member(contact(SMS, word()), contact(TEAMS, teams));

        var reports = send(messaging(null), recipient, TEAMS, SMS);

        assertAll("one delivery over the shared channel",
                () -> assertEquals(List.of(
                                new DeliveryReport(recipient, TEAMS, MessagingOutcome.DELIVERED, TEAMS, null),
                                new DeliveryReport(recipient, SMS, MessagingOutcome.DROPPED, TEAMS,
                                        Dispatch.DROPPED_REQUESTED)),
                        reports, "the later type is dropped, naming the first"),
                () -> assertEquals(1, chat.deliveries().size(), "at most one delivery per channel"),
                () -> assertEquals(teams, addressOf(chat.deliveries().getFirst()), "to the contact of the first type"));
    }

    @Test
    @DisplayName("GDR-MSG-6: the later of two requested types on one channel is dropped also without a contact of it")
    void laterTypeWithoutContactOnUsedChannelIsDropped() {
        String teams = address();
        String recipient = persons.member(contact(TEAMS, teams), contact(CommunicationType.EMAIL, address()));

        var reports = send(messaging(null), recipient, TEAMS, SMS);

        assertAll("the shared channel serves the recipient, so sms does not fall back",
                () -> assertEquals(List.of(
                                new DeliveryReport(recipient, TEAMS, MessagingOutcome.DELIVERED, TEAMS, null),
                                new DeliveryReport(recipient, SMS, MessagingOutcome.DROPPED, TEAMS,
                                        Dispatch.DROPPED_REQUESTED)),
                        reports, "dropped, naming the type that uses the channel"),
                () -> assertEquals(1, chat.deliveries().size(), "one delivery over the shared channel"),
                () -> assertEquals(teams, addressOf(chat.deliveries().getFirst()), "to the teams contact"),
                () -> assertEquals(List.of(), mail.deliveries(), "the default chain would reach the e-mail contact"),
                () -> assertEquals(List.of(), inbox.deliveries(), "and no inbox delivery"));
    }

    @Test
    @DisplayName("GDR-MSG-6: a requested type without a contact leaves its channel to a later type that has one")
    void laterTypeWithContactUsesSharedChannel() {
        String sms = word();
        String recipient = persons.member(contact(SMS, sms));

        var reports = send(messaging(List.of("sms")), recipient, TEAMS, SMS);

        assertAll("sms is delivered over the shared channel, so teams is dropped",
                () -> assertEquals(List.of(
                                new DeliveryReport(recipient, TEAMS, MessagingOutcome.DROPPED, SMS,
                                        Dispatch.DROPPED_REQUESTED),
                                new DeliveryReport(recipient, SMS, MessagingOutcome.DELIVERED, SMS, null)),
                        reports, "the direct deliveries run before any fallback"),
                () -> assertEquals(1, chat.deliveries().size(), "at most one delivery per channel"),
                () -> assertEquals(sms, addressOf(chat.deliveries().getFirst()), "to the sms contact"));
    }

    @Test
    @DisplayName("GDR-MSG-6: an earlier type without a contact does not fall back once a later type uses its channel")
    void earlierTypeWithoutContactDoesNotFallBackFromUsedChannel() {
        String sms = word();
        String recipient = persons.member(contact(SMS, sms), contact(CommunicationType.EMAIL, address()));

        var reports = send(messaging(null), recipient, TEAMS, SMS);

        assertAll("one delivery over the shared channel, in whichever order the types are named",
                () -> assertEquals(List.of(
                                new DeliveryReport(recipient, TEAMS, MessagingOutcome.DROPPED, SMS,
                                        Dispatch.DROPPED_REQUESTED),
                                new DeliveryReport(recipient, SMS, MessagingOutcome.DELIVERED, SMS, null)),
                        reports, "teams is dropped, naming the type that uses its channel"),
                () -> assertEquals(sms, addressOf(chat.deliveries().getFirst()), "to the sms contact"),
                () -> assertEquals(List.of(), mail.deliveries(), "the default chain would reach the e-mail contact"),
                () -> assertEquals(List.of(), inbox.deliveries(), "and no inbox delivery"));
    }

    @Test
    @DisplayName("GDR-MSG-6: a type whose own channel an earlier fallback reached is dropped")
    void typeWhoseChannelAnEarlierFallbackReachedIsDropped() {
        String sms = word();
        String recipient = persons.member(contact(SMS, sms));

        var reports = send(messaging(List.of("sms")), recipient, CommunicationType.EMAIL, TEAMS);

        assertAll("the fallback of email reaches the chat channel, which is the own channel of teams",
                () -> assertEquals(List.of(
                                new DeliveryReport(recipient, CommunicationType.EMAIL,
                                        MessagingOutcome.DELIVERED_BY_FALLBACK, SMS, null),
                                new DeliveryReport(recipient, TEAMS, MessagingOutcome.DROPPED, SMS,
                                        Dispatch.DROPPED_REQUESTED)),
                        reports, "teams is dropped, naming the type its channel was called with"),
                () -> assertEquals(1, chat.deliveries().size(), "at most one delivery per channel"),
                () -> assertEquals(sms, addressOf(chat.deliveries().getFirst()), "to the sms contact"));
    }

    @Test
    @DisplayName("GDR-MSG-6: the address is the preferred contact of the type, else the first in entry order")
    void addressIsPreferredElseFirst() {
        String first = address();
        String preferred = address();
        String withPreferred = persons.member(contact(CommunicationType.EMAIL, first),
                new PersonEntry.Contact("email", preferred, true), contact(CommunicationType.EMAIL, address()));
        String withoutPreferred = persons.member(contact(TEAMS, address()), contact(CommunicationType.EMAIL, first),
                contact(CommunicationType.EMAIL, address()));
        var messaging = messaging(null);

        send(messaging, withPreferred, CommunicationType.EMAIL);
        send(messaging, withoutPreferred, CommunicationType.EMAIL);

        assertEquals(List.of(preferred, first), mail.deliveries().stream().map(MessagingFallbackTest::addressOf).toList(),
                "the preferred contact, then the first of the type in entry order");
    }

    @Test
    @DisplayName("GDR-MSG-5: a requested type without a mapped channel is NO_CHANNEL and does not fall back")
    void typeWithoutChannelDoesNotFallBack() {
        var fax = CommunicationType.of("fax");
        String recipient = persons.member(contact(CommunicationType.EMAIL, address()));

        var reports = send(messaging(null), recipient, fax);

        assertAll("no channel, no delivery",
                () -> assertEquals(List.of(new DeliveryReport(recipient, fax, MessagingOutcome.NO_CHANNEL, null,
                        Dispatch.NO_CHANNEL)), reports, "NO_CHANNEL"),
                () -> assertEquals(List.of(), mail.deliveries(), "no fallback to email"),
                () -> assertEquals(List.of(), inbox.deliveries(), "no fallback to internal"));
    }

    @Test
    @DisplayName("GDR-MSG-6: the limit of one delivery per channel holds per recipient, not per send")
    void everyRecipientIsServedOnItsOwn() {
        String first = persons.member(contact(CommunicationType.EMAIL, address()));
        String second = persons.member(contact(CommunicationType.EMAIL, address()));

        var reports = sent(messaging(null).send(sender(), Attestation.empty(), List.of(first, second), body(),
                CommunicationType.EMAIL, CommunicationType.INTERNAL));

        assertAll("both recipients over both types",
                () -> assertEquals(List.of(first, first, second, second),
                        reports.stream().map(DeliveryReport::recipient).toList(), "in the order of the recipients"),
                () -> assertTrue(reports.stream().allMatch(DeliveryReport::isDelivered), "every delivery is made"),
                () -> assertEquals(2, mail.deliveries().size(), "one delivery over email per recipient"),
                () -> assertEquals(2, inbox.deliveries().size(), "one delivery to the inbox per recipient"));
    }
}
