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
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.mock;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import java.util.Map;


import de.cuioss.git.document.messaging.MessagingFixtures.Persons;
import de.cuioss.git.document.store.Attestation;
import de.cuioss.test.generator.junit.EnableGeneratorController;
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
        expect(mail.deliver(anyObject())).andReturn(ChannelResult.delivered()).andThrow(thrown);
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
