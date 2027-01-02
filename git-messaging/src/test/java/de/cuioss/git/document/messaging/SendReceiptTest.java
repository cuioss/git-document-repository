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

import static de.cuioss.git.document.messaging.MessagingFixtures.address;
import static de.cuioss.git.document.messaging.MessagingFixtures.body;
import static de.cuioss.git.document.messaging.MessagingFixtures.channel;
import static de.cuioss.git.document.messaging.MessagingFixtures.configuration;
import static de.cuioss.git.document.messaging.MessagingFixtures.contact;
import static de.cuioss.git.document.messaging.MessagingFixtures.opened;
import static de.cuioss.git.document.messaging.MessagingFixtures.pseudonym;
import static de.cuioss.git.document.messaging.MessagingFixtures.sender;
import static de.cuioss.git.document.messaging.MessagingFixtures.sent;
import static de.cuioss.git.document.messaging.MessagingFixtures.word;
import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.anyString;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.mock;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.util.List;
import java.util.Map;


import de.cuioss.git.document.messaging.MessagingFixtures.Persons;
import de.cuioss.git.document.store.Attestation;
import de.cuioss.git.document.store.PersonDirectory;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The receipt of a send (GDR-MSG-7): it holds every outcome as soon as it is known, so a caller learns what was
 * delivered also when a channel throws, and the module retries nothing.
 */
@EnableGeneratorController
@DisplayName("SendReceipt (GDR-MSG-7)")
class SendReceiptTest {

    private final Persons persons = new Persons();

    @Test
    @DisplayName("GDR-MSG-5: an exception of a channel propagates unchanged, the receipt holding the deliveries before it")
    void holdsDeliveriesBeforeChannelException() {
        var thrown = new IllegalStateException("a defect of the channel");
        MessageChannel mail = mock(MessageChannel.class);
        expect(mail.id()).andStubReturn("mail");
        expect(mail.deliver(anyObject(), anyObject())).andReturn(ChannelResult.delivered()).andThrow(thrown);
        replay(mail);
        String first = persons.member(contact(CommunicationType.EMAIL, address()));
        String second = persons.member(contact(CommunicationType.EMAIL, address()));
        String third = persons.member(contact(CommunicationType.EMAIL, address()));
        var messaging = opened(Messaging.open(configuration(null, Map.of("email", "mail")), persons.directory(),
                List.of(mail)));
        var receipt = new SendReceipt();
        var sender = sender();
        var body = body();
        var attestation = Attestation.empty();
        var recipients = List.of(first, second, third);

        var propagated = assertThrows(IllegalStateException.class,
                () -> messaging.send(sender, attestation, recipients, body, receipt, CommunicationType.EMAIL));

        assertAll("the exception and what was done before it",
                () -> assertSame(thrown, propagated, "the exception of the channel, unchanged"),
                () -> assertEquals(List.of(new DeliveryReport(first, CommunicationType.EMAIL,
                                MessagingOutcome.DELIVERED, CommunicationType.EMAIL, null)), receipt.reports(),
                        "the delivery made before the exception"));
        verify(mail);
    }

    @Test
    @DisplayName("GDR-MSG-7: an exception of the person directory propagates unchanged, the receipt holding the reports before it")
    void holdsReportsBeforeDirectoryException() {
        var thrown = new IllegalStateException("a defect of the directory");
        String first = pseudonym();
        String second = pseudonym();
        PersonDirectory directory = mock(PersonDirectory.class);
        expect(directory.pseudonym(anyString(), anyString())).andStubReturn(StoreResult.ok(pseudonym()));
        expect(directory.entry(first)).andReturn(StoreResult.ok(MessagingFixtures.member(first,
                contact(CommunicationType.EMAIL, address()))));
        expect(directory.entry(second)).andThrow(thrown);
        replay(directory);
        var messaging = opened(Messaging.open(configuration(null, Map.of("email", "mail")), directory,
                List.of(channel("mail").channel())));
        var receipt = new SendReceipt();
        var sender = sender();
        var body = body();
        var attestation = Attestation.empty();
        var recipients = List.of(first, second);

        var propagated = assertThrows(IllegalStateException.class,
                () -> messaging.send(sender, attestation, recipients, body, receipt, CommunicationType.EMAIL));

        assertAll("the exception and what was done before it",
                () -> assertSame(thrown, propagated, "the exception of the directory, unchanged"),
                () -> assertEquals(List.of(new DeliveryReport(first, CommunicationType.EMAIL,
                                MessagingOutcome.DELIVERED, CommunicationType.EMAIL, null)), receipt.reports(),
                        "the delivery to the first recipient"));
    }

    /**
     * A channel that records its delivery as made and then ends its call as told, as the local inbox does when a commit
     * listener of the application throws after the save.
     */
    private static final class RecordingChannel implements MessageChannel {

        private final String id;
        private final @Nullable IllegalStateException thrown;

        RecordingChannel(String id, @Nullable IllegalStateException thrown) {
            this.id = id;
            this.thrown = thrown;
        }

        @Override
        public String id() {
            return id;
        }

        @Override
        public ChannelResult deliver(Delivery delivery) {
            return deliver(delivery, new DeliveryReceipt());
        }

        @Override
        public ChannelResult deliver(Delivery delivery, DeliveryReceipt receipt) {
            receipt.recordMade();
            if (thrown != null) {
                throw thrown;
            }
            return ChannelResult.failed("the channel failed after its delivery");
        }
    }

    @Test
    @DisplayName("GDR-MSG-7: a delivery the channel recorded as made before it threw is in the receipt")
    void holdsDeliveryMadeBeforeItsChannelThrew() {
        var thrown = new IllegalStateException("a defect after the delivery");
        String first = persons.member(contact(CommunicationType.EMAIL, address()));
        String second = persons.member(contact(CommunicationType.EMAIL, address()));
        var messaging = opened(Messaging.open(configuration(null, Map.of("email", "mail")), persons.directory(),
                List.of(new RecordingChannel("mail", thrown))));
        var receipt = new SendReceipt();
        var sender = sender();
        var body = body();
        var attestation = Attestation.empty();
        var recipients = List.of(first, second);

        var propagated = assertThrows(IllegalStateException.class,
                () -> messaging.send(sender, attestation, recipients, body, receipt, CommunicationType.EMAIL));

        assertAll("the exception and the delivery made before it",
                () -> assertSame(thrown, propagated, "the exception of the channel, unchanged"),
                () -> assertEquals(List.of(new DeliveryReport(first, CommunicationType.EMAIL,
                                MessagingOutcome.DELIVERED, CommunicationType.EMAIL, null)), receipt.reports(),
                        "the first recipient has the message, the second was not reached"));
    }

    @Test
    @DisplayName("GDR-MSG-7: a fallback delivery recorded as made before its channel threw is in the receipt as one")
    void holdsFallbackDeliveryMadeBeforeItsChannelThrew() {
        var thrown = new IllegalStateException("a defect after the delivery");
        String recipient = persons.member();
        var messaging = opened(Messaging.open(configuration(null, Map.of("internal", "inbox", "teams", "chat")),
                persons.directory(), List.of(new RecordingChannel("inbox", thrown), channel("chat").channel())));
        var receipt = new SendReceipt();
        var sender = sender();
        var body = body();
        var attestation = Attestation.empty();
        var recipients = List.of(recipient);

        assertThrows(IllegalStateException.class,
                () -> messaging.send(sender, attestation, recipients, body, receipt, MessagingFixtures.TEAMS));

        assertEquals(List.of(new DeliveryReport(recipient, MessagingFixtures.TEAMS,
                MessagingOutcome.DELIVERED_BY_FALLBACK, CommunicationType.INTERNAL, null)), receipt.reports());
    }

    @Test
    @DisplayName("GDR-MSG-5: a result the channel returns stands, whatever its receipt holds")
    void resultOfTheChannelStands() {
        String recipient = persons.member(contact(CommunicationType.EMAIL, address()));
        var messaging = opened(Messaging.open(configuration(null, Map.of("email", "mail")), persons.directory(),
                List.of(new RecordingChannel("mail", null))));
        var receipt = new SendReceipt();

        var reports = sent(messaging.send(sender(), Attestation.empty(), List.of(recipient), body(), receipt,
                CommunicationType.EMAIL));

        assertAll("the failure the channel returned, once",
                () -> assertEquals(List.of(MessagingOutcome.FAILED),
                        reports.stream().map(DeliveryReport::outcome).toList()),
                () -> assertEquals(reports, receipt.reports()));
    }

    @Test
    @DisplayName("GDR-MSG-5: the default form of deliver with a receipt calls deliver and records nothing")
    void defaultFormRecordsNothing() {
        var channel = new LoadedChannel();
        var delivery = new Delivery.External(pseudonym(), pseudonym(), CommunicationType.EMAIL, address(), body(),
                URI.create("https://app.example/" + word()));
        var receipt = new DeliveryReceipt();

        var result = channel.deliver(delivery, receipt);

        assertAll("a channel that returns once its delivery is made",
                () -> assertEquals(ChannelResult.delivered(), result),
                () -> assertFalse(receipt.isMade(), "the result reports the delivery"),
                () -> assertEquals("DeliveryReceipt[made=false]", receipt.toString()),
                () -> assertThrows(NullPointerException.class, () -> channel.deliver(delivery, null)));
    }

    @Test
    @DisplayName("GDR-MSG-8: a delivery receipt records and renders whether the delivery was made, nothing else")
    void deliveryReceiptRecordsMade() {
        var receipt = new DeliveryReceipt();

        receipt.recordMade();

        assertAll(
                () -> assertTrue(receipt.isMade()),
                () -> assertEquals("DeliveryReceipt[made=true]", receipt.toString()));
    }

    @Test
    @DisplayName("GDR-MSG-7: the receipt of a send that returns holds every report, in the order the outcomes were known")
    void holdsEveryReportInOrderOfOutcome() {
        var inbox = channel("inbox");
        String recipient = persons.member();
        var messaging = opened(Messaging.open(configuration(null, Map.of("internal", "inbox", "teams", "chat")),
                persons.directory(), List.of(inbox.channel(), channel("chat").channel())));
        var receipt = new SendReceipt();

        var reports = sent(messaging.send(sender(), Attestation.empty(), List.of(recipient), body(), receipt,
                MessagingFixtures.TEAMS, CommunicationType.INTERNAL));

        assertAll("the fallback of teams is known after the direct delivery of internal",
                () -> assertEquals(List.of(MessagingFixtures.TEAMS, CommunicationType.INTERNAL),
                        reports.stream().map(DeliveryReport::requested).toList(), "the result in the order of the types"),
                () -> assertEquals(List.of(CommunicationType.INTERNAL, MessagingFixtures.TEAMS),
                        receipt.reports().stream().map(DeliveryReport::requested).toList(),
                        "the receipt in the order of the outcomes"),
                () -> assertEquals(reports.size(), receipt.reports().size(), "as many reports"),
                () -> assertEquals("SendReceipt[reports=2]", receipt.toString(), "the rendering counts only"));
    }

    @Test
    @DisplayName("every send empties the receipt first, also one that is refused")
    void emptiedByEverySend() {
        var messaging = opened(Messaging.open(configuration(null, Map.of("internal", "inbox")), persons.directory(),
                List.of(channel("inbox").channel())));
        var receipt = new SendReceipt();
        sent(messaging.send(sender(), Attestation.empty(), List.of(persons.member(), pseudonym()), body(), receipt,
                CommunicationType.INTERNAL));
        int afterFirst = receipt.reports().size();

        messaging.send(sender(), Attestation.empty(), List.of(persons.member()), new MessageBody(word(), word(), null),
                receipt, CommunicationType.INTERNAL);

        assertAll("the second send, refused for its body, left nothing of the first",
                () -> assertEquals(2, afterFirst, "the first send recorded both recipients"),
                () -> assertEquals(List.of(), receipt.reports(), "emptied"));
    }

    @Test
    @DisplayName("the reports of a receipt are a copy")
    void reportsAreCopy() {
        var receipt = new SendReceipt();
        var report = new DeliveryReport(pseudonym(), CommunicationType.EMAIL, MessagingOutcome.NO_CHANNEL, null,
                Dispatch.NO_CHANNEL);
        receipt.add(report);
        var reports = receipt.reports();

        receipt.clear();

        assertAll("a copy",
                () -> assertEquals(List.of(report), reports, "the copy keeps the report"),
                () -> assertEquals(List.of(), receipt.reports(), "the receipt is empty"),
                () -> assertThrows(UnsupportedOperationException.class, () -> reports.add(report), "immutable"));
    }
}
