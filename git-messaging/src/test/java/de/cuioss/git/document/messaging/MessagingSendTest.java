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

import static de.cuioss.git.document.messaging.MessagingFixtures.TEAMS;
import static de.cuioss.git.document.messaging.MessagingFixtures.address;
import static de.cuioss.git.document.messaging.MessagingFixtures.body;
import static de.cuioss.git.document.messaging.MessagingFixtures.channel;
import static de.cuioss.git.document.messaging.MessagingFixtures.configuration;
import static de.cuioss.git.document.messaging.MessagingFixtures.contact;
import static de.cuioss.git.document.messaging.MessagingFixtures.link;
import static de.cuioss.git.document.messaging.MessagingFixtures.opened;
import static de.cuioss.git.document.messaging.MessagingFixtures.pseudonym;
import static de.cuioss.git.document.messaging.MessagingFixtures.sender;
import static de.cuioss.git.document.messaging.MessagingFixtures.sent;
import static de.cuioss.git.document.messaging.MessagingFixtures.word;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Stream;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitResult;
import de.cuioss.git.document.messaging.MessagingFixtures.Persons;
import de.cuioss.git.document.messaging.MessagingFixtures.TestChannel;
import de.cuioss.git.document.store.Attestation;
import de.cuioss.git.document.store.Caller;
import de.cuioss.git.document.store.PersonEntry;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.Trailer;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The send call (GDR-MSG-3): what a channel receives of the sender, the checks before any delivery, and the
 * resolution of every recipient through the person directory. The channels {@code mail} for {@code email} and
 * {@code inbox} for {@code internal} are EasyMock mocks that capture what they receive.
 */
@EnableGeneratorController
@EnableTestLogger(rootLevel = TestLogLevel.DEBUG)
@DisplayName("The send call and the sender (GDR-MSG-3)")
class MessagingSendTest {

    private static final Map<String, String> MAPPING = Map.of("email", "mail", "internal", "inbox");

    private final TestChannel mail = channel("mail");
    private final TestChannel inbox = channel("inbox");

    private Messaging messaging(Persons persons) {
        return opened(Messaging.open(configuration(null, MAPPING), persons.directory(),
                List.of(mail.channel(), inbox.channel())));
    }

    private void assertNothingDelivered() {
        assertAll("no channel was called",
                () -> assertEquals(List.of(), mail.deliveries(), "mail"),
                () -> assertEquals(List.of(), inbox.deliveries(), "inbox"));
    }

    /** Asserts a send refused before any delivery, logged once as GIT_MESSAGING-101 with the outcome and the detail. */
    private void assertRefused(MessagingResult.Outcome outcome, String detail,
            MessagingResult<List<DeliveryReport>> result) {
        assertAll("the send is refused",
                () -> assertEquals(outcome, result.outcome(), "the outcome"),
                () -> assertEquals(detail, result.detail(), "the detail"),
                () -> assertNull(result.value(), "no reports"));
        assertNothingDelivered();
        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                GitMessagingLogMessages.WARN.SEND_REFUSED.resolveIdentifierString());
        LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                MessagingResult.name(outcome) + ", " + detail);
    }

    private static MessagingResult.PassedOn passedOn(StoreResult.Outcome outcome) {
        return new MessagingResult.PassedOn(outcome);
    }

    @Nested
    @DisplayName("What a channel receives")
    class Deliveries {

        @Test
        @DisplayName("GDR-MSG-3: an external channel receives the sender's pseudonym and the recipient's address only")
        void externalDeliveryCarriesPseudonymsAndAddress() {
            var persons = new Persons();
            String address = address();
            String recipient = persons.member(contact(CommunicationType.EMAIL, address));
            var body = body();

            var reports = sent(messaging(persons).send(sender(), Attestation.empty(), List.of(recipient), body,
                    CommunicationType.EMAIL));

            var delivery = assertInstanceOf(Delivery.External.class, mail.deliveries().getFirst(),
                    "the delivery of a type other than INTERNAL is external");
            var link = Objects.requireNonNull(body.link());
            assertAll("the delivery",
                    () -> assertEquals(List.of(new DeliveryReport(recipient, CommunicationType.EMAIL,
                            MessagingOutcome.DELIVERED, CommunicationType.EMAIL, null)), reports, "delivered"),
                    () -> assertEquals(new Delivery.External(persons.senderPseudonym(), recipient,
                                    CommunicationType.EMAIL, address, body,
                                    URI.create("https://app.example/register/note/" + link.id())), delivery,
                            "the sender's pseudonym, the recipient, the address, the body and the filled link"),
                    () -> assertEquals(1, mail.deliveries().size(), "one delivery"));
        }

        @Test
        @DisplayName("GDR-MSG-3: a delivery of INTERNAL carries the sender's authority and subject and the attestation")
        void internalDeliveryCarriesCallerAndAttestation() {
            var persons = new Persons();
            String recipient = persons.member();
            var sender = sender();
            var attestation = Objects.requireNonNull(Attestation.of(new Trailer("Reviewed-In", word())).value());
            var body = body();

            sent(messaging(persons).send(sender, attestation, List.of(recipient), body, CommunicationType.INTERNAL));

            var delivery = assertInstanceOf(Delivery.Internal.class, inbox.deliveries().getFirst(),
                    "the delivery of INTERNAL is internal");
            assertAll("the delivery",
                    () -> assertEquals(sender.expecting(persons.senderPseudonym()), delivery.caller(),
                            "the caller, expecting the pseudonym the send resolved"),
                    () -> assertSame(attestation, delivery.attestation(), "the attestation of the send"),
                    () -> assertEquals(persons.senderPseudonym(), delivery.sender(), "the sender's pseudonym"),
                    () -> assertEquals(recipient, delivery.recipient(), "the recipient"),
                    () -> assertEquals(CommunicationType.INTERNAL, delivery.type(), "the type"),
                    () -> assertSame(body, delivery.body(), "the body"));
        }
    }

    @Nested
    @DisplayName("Checks before any delivery")
    class Refusals {

        @Test
        @DisplayName("GDR-MSG-3: a send without a type is MALFORMED")
        void noTypeIsMalformed() {
            var persons = new Persons();

            var result = messaging(persons).send(sender(), Attestation.empty(), List.of(persons.member()), body());

            assertRefused(passedOn(StoreOutcome.MALFORMED), Messaging.NO_TYPES, result);
        }

        @Test
        @DisplayName("GDR-MSG-4: a send without a document link is MALFORMED")
        void bodyWithoutLinkIsMalformed() {
            var persons = new Persons();
            var body = new MessageBody(word(), word(), null);

            var result = messaging(persons).send(sender(), Attestation.empty(), List.of(persons.member()), body,
                    CommunicationType.INTERNAL);

            assertRefused(passedOn(StoreOutcome.MALFORMED), MessageBody.NO_LINK, result);
        }

        @Test
        @DisplayName("GDR-MSG-1: a body above 64 KiB is MALFORMED")
        void largeBodyIsMalformed() {
            var persons = new Persons();
            var body = new MessageBody(word(), "x".repeat(MessageBody.MAX_BYTES), link());

            var result = messaging(persons).send(sender(), Attestation.empty(), List.of(persons.member()), body,
                    CommunicationType.INTERNAL);

            assertRefused(passedOn(StoreOutcome.MALFORMED), MessageBody.TOO_LARGE, result);
        }

        @ParameterizedTest(name = "{1}")
        @MethodSource("subjectsOfNoLine")
        @DisplayName("GDR-MSG-1: a subject that is not one line is MALFORMED")
        void subjectOfNoLineIsMalformed(String subject, String rule) {
            var persons = new Persons();
            var body = new MessageBody(subject, word(), link());

            var result = messaging(persons).send(sender(), Attestation.empty(), List.of(persons.member()), body,
                    CommunicationType.INTERNAL);

            assertRefused(passedOn(StoreOutcome.MALFORMED), rule, result);
        }

        static Stream<Arguments> subjectsOfNoLine() {
            return Stream.of(
                    Arguments.of(" ", MessageBody.SUBJECT_BLANK),
                    Arguments.of("two\nlines", MessageBody.SUBJECT_CONTROL),
                    Arguments.of("two\u2028lines", MessageBody.SUBJECT_CONTROL));
        }

        @Test
        @DisplayName("GDR-MSG-3: a sender the directory gives no pseudonym ends the send with the directory's outcome")
        void senderWithoutPseudonymEndsSend() {
            String detail = "pseudonym: no entry for the pair";
            var persons = new Persons(StoreResult.passOn(GitResult.of(GitOutcome.NOT_FOUND, detail)));

            var result = messaging(persons).send(sender(), Attestation.empty(), List.of(persons.member()), body(),
                    CommunicationType.INTERNAL);

            assertRefused(passedOn(new StoreResult.PassedOn(GitOutcome.NOT_FOUND)), detail, result);
        }

        @Test
        @DisplayName("GDR-MSG-3: a directory answering a success without a pseudonym ends the send as UNAVAILABLE")
        void senderAnswerWithoutValueEndsSend() {
            var persons = new Persons(new StoreResult<>(StoreOutcome.OK, null, null));

            var result = messaging(persons).send(sender(), Attestation.empty(), List.of(persons.member()), body(),
                    CommunicationType.INTERNAL);

            assertRefused(passedOn(StoreOutcome.UNAVAILABLE), Dispatch.NO_ANSWER, result);
        }

        @Test
        @DisplayName("GDR-MSG-3: a sender expecting another pseudonym than the directory answers is a CONFLICT")
        void senderExpectingAnotherPseudonymIsConflict() {
            var persons = new Persons();
            var sender = sender().expecting(pseudonym());

            var result = messaging(persons).send(sender, Attestation.empty(), List.of(persons.member()), body(),
                    CommunicationType.INTERNAL);

            assertRefused(passedOn(new StoreResult.PassedOn(GitOutcome.CONFLICT)), Caller.IDENTITY_CHANGED, result);
        }

        @Test
        @DisplayName("GDR-MSG-3: a sender expecting the pseudonym the directory answers sends")
        void senderExpectingItsPseudonymSends() {
            var persons = new Persons();
            var sender = sender().expecting(persons.senderPseudonym());
            String recipient = persons.member();

            var reports = sent(messaging(persons).send(sender, Attestation.empty(), List.of(recipient), body(),
                    CommunicationType.INTERNAL));

            assertEquals(List.of(new DeliveryReport(recipient, CommunicationType.INTERNAL, MessagingOutcome.DELIVERED,
                    CommunicationType.INTERNAL, null)), reports, "delivered");
        }

        @Test
        @DisplayName("a null argument, recipient or type is refused with a NullPointerException")
        void nullArgumentsAreRefused() {
            var persons = new Persons();
            var messaging = messaging(persons);
            var sender = sender();
            var attestation = Attestation.empty();
            var body = body();
            List<String> recipients = List.of(persons.member());
            List<String> withNull = new ArrayList<>();
            withNull.add(nothing());
            Caller noSender = nothing();
            Attestation noAttestation = nothing();
            List<String> noRecipients = nothing();
            MessageBody noBody = nothing();
            SendReceipt noReceipt = nothing();
            CommunicationType noType = nothing();

            assertAll("each argument",
                    () -> assertThrows(NullPointerException.class, () -> messaging.send(noSender, attestation,
                            recipients, body, TEAMS), "sender"),
                    () -> assertThrows(NullPointerException.class, () -> messaging.send(sender, noAttestation,
                            recipients, body, TEAMS), "attestation"),
                    () -> assertThrows(NullPointerException.class, () -> messaging.send(sender, attestation,
                            noRecipients, body, TEAMS), "recipients"),
                    () -> assertThrows(NullPointerException.class, () -> messaging.send(sender, attestation, withNull,
                            body, TEAMS), "a recipient"),
                    () -> assertThrows(NullPointerException.class, () -> messaging.send(sender, attestation,
                            recipients, noBody, TEAMS), "body"),
                    () -> assertThrows(NullPointerException.class, () -> messaging.send(sender, attestation,
                            recipients, body, noReceipt, TEAMS), "receipt"),
                    () -> assertThrows(NullPointerException.class, () -> messaging.send(sender, attestation,
                            recipients, body, TEAMS, noType), "a type"));
            assertNothingDelivered();
        }
    }

    @Nested
    @DisplayName("Recipients")
    class Recipients {

        static Stream<Arguments> notServed() {
            String detail = "directory: stale";
            return Stream.of(
                    Arguments.of("a former member", (Object) StoreResult.ok(
                                    (PersonEntry) new PersonEntry.FormerMember("p-former", Set.of())),
                            MessagingOutcome.UNKNOWN_RECIPIENT, Dispatch.FORMER_MEMBER),
                    Arguments.of("a pseudonym without an entry", Persons.NOT_FOUND,
                            MessagingOutcome.UNKNOWN_RECIPIENT, Dispatch.NO_ENTRY),
                    Arguments.of("a text that is no pseudonym",
                            StoreResult.<PersonEntry>of(StoreOutcome.MALFORMED, "pseudonym: not a pseudonym"),
                            MessagingOutcome.UNKNOWN_RECIPIENT, Dispatch.NO_ENTRY),
                    Arguments.of("a directory that cannot answer",
                            StoreResult.<PersonEntry>of(StoreOutcome.UNAVAILABLE, detail),
                            new MessagingResult.PassedOn(StoreOutcome.UNAVAILABLE), detail),
                    Arguments.of("a directory that passes on a Git outcome",
                            StoreResult.<PersonEntry>passOn(GitResult.of(GitOutcome.FAILED, detail)),
                            new MessagingResult.PassedOn(new StoreResult.PassedOn(GitOutcome.FAILED)), detail),
                    Arguments.of("a directory answering a success without an entry",
                            new StoreResult<PersonEntry>(StoreOutcome.OK, null, null),
                            new MessagingResult.PassedOn(StoreOutcome.UNAVAILABLE), Dispatch.NO_ANSWER));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("notServed")
        @DisplayName("GDR-MSG-3: a recipient that is no current member receives nothing over any type")
        void recipientThatIsNoMemberReceivesNothing(String name, StoreResult<PersonEntry> answer,
                MessagingResult.Outcome outcome, String detail) {
            var persons = new Persons();
            String recipient = pseudonym();
            persons.answer(recipient, answer);

            var reports = sent(messaging(persons).send(sender(), Attestation.empty(), List.of(recipient), body(),
                    CommunicationType.EMAIL, CommunicationType.INTERNAL));

            assertEquals(List.of(new DeliveryReport(recipient, CommunicationType.EMAIL, outcome, null, detail),
                            new DeliveryReport(recipient, CommunicationType.INTERNAL, outcome, null, detail)), reports,
                    () -> name + ": one report per type, none delivered");
            assertFalse(reports.getFirst().isDelivered(), "no success");
            assertNothingDelivered();
        }

        @Test
        @DisplayName("GDR-MSG-7: a send returns one report per recipient and type, in their order, each named once")
        void oneReportPerRecipientAndType() {
            var persons = new Persons();
            String known = persons.member(contact(CommunicationType.EMAIL, address()));
            String unknown = pseudonym();

            var reports = sent(messaging(persons).send(sender(), Attestation.empty(), List.of(unknown, known, unknown),
                    body(), CommunicationType.INTERNAL, CommunicationType.EMAIL, CommunicationType.INTERNAL));

            assertAll("four reports for two recipients and two types",
                    () -> assertEquals(List.of(unknown, unknown, known, known),
                            reports.stream().map(DeliveryReport::recipient).toList(), "recipients in their order"),
                    () -> assertEquals(List.of(CommunicationType.INTERNAL, CommunicationType.EMAIL,
                                    CommunicationType.INTERNAL, CommunicationType.EMAIL),
                            reports.stream().map(DeliveryReport::requested).toList(), "types in their order"),
                    () -> assertEquals(List.of(MessagingOutcome.UNKNOWN_RECIPIENT, MessagingOutcome.UNKNOWN_RECIPIENT,
                                    MessagingOutcome.DELIVERED, MessagingOutcome.DELIVERED),
                            reports.stream().map(DeliveryReport::outcome).toList(), "the outcomes"),
                    () -> assertEquals(1, inbox.deliveries().size(), "the known recipient once in the inbox"),
                    () -> assertEquals(1, mail.deliveries().size(), "and once by email"));
        }

        @Test
        @DisplayName("GDR-MSG-7: a current member named twice receives one message and is reported once")
        void servesAMemberNamedTwiceOnce() {
            var persons = new Persons();
            String known = persons.member();

            var reports = sent(messaging(persons).send(sender(), Attestation.empty(), List.of(known, known), body(),
                    CommunicationType.INTERNAL));

            assertAll("one delivery",
                    () -> assertEquals(1, inbox.deliveries().size(), "the channel is called once"),
                    () -> assertEquals(List.of(new DeliveryReport(known, CommunicationType.INTERNAL,
                            MessagingOutcome.DELIVERED, CommunicationType.INTERNAL, null)), reports));
        }

        @Test
        @DisplayName("a send to no recipient runs and reports nothing")
        void noRecipientReportsNothing() {
            var persons = new Persons();

            var reports = sent(messaging(persons).send(sender(), Attestation.empty(), List.of(), body(),
                    CommunicationType.INTERNAL));

            assertEquals(List.of(), reports, "no report");
            assertNothingDelivered();
        }
    }

    /** A {@code null} typed as a non-null value, without a cast at the call. */
    private static <T> @Nullable T nothing() {
        return null;
    }
}
