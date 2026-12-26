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
package de.cuioss.git.document.messaging.inbox;

import static de.cuioss.git.document.messaging.inbox.InboxFixtures.*;
import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;


import de.cuioss.git.document.messaging.CommunicationType;
import de.cuioss.git.document.messaging.DeliveryReport;
import de.cuioss.git.document.messaging.MessageBody;
import de.cuioss.git.document.messaging.Messaging;
import de.cuioss.git.document.messaging.MessagingOutcome;
import de.cuioss.git.document.messaging.SendReceipt;
import de.cuioss.git.document.store.Attestation;
import de.cuioss.git.document.store.Caller;
import de.cuioss.git.document.store.CommitListener;
import de.cuioss.git.document.store.PersonDirectory;
import de.cuioss.git.document.store.PersonEntry;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.easymock.EasyMock;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * GDR-INBOX-1, GDR-MSG-7: a message the inbox saved has a report in the receipt of its send, also when a commit
 * listener of the application throws after the push, so sending again what the receipt leaves open delivers no message
 * twice. The sends run over a real {@link Messaging} and a real {@link Inbox}.
 */
@EnableGeneratorController
@DisplayName("Send receipt over the inbox (GDR-INBOX-1, GDR-MSG-7)")
class InboxSendReceiptTest {

    private static final Map<String, Object> CONFIGURATION = Map.of("messaging", Map.of(
            "link-template", "https://app.example/{alias}/{kind}/{id}",
            "channels", Map.of("internal", "inbox")));

    @TempDir
    Path temp;

    @Test
    @DisplayName("GDR-MSG-7: the receipt reports the message that was saved before a listener threw")
    void theReceiptReportsTheMessageThatWasSaved(@Remote LocalRemote remote) throws Exception {
        var sending = new Sending();
        try (var instance = open(remote, temp, new TestClock(), CONFIGURATION);
             var _ = instance.writer().subscribe(branch(sending.first), sending.failingOnce())) {
            var messaging = sending.messaging(instance.inbox());
            var receipt = new SendReceipt();

            var thrown = assertThrows(IllegalStateException.class, () -> messaging.send(sending.sender,
                    sending.attestation, sending.recipients, sending.body, receipt, CommunicationType.INTERNAL));

            var saved = files(remote.repository(), branch(sending.first)).size();
            assertAll(
                    () -> assertSame(sending.failure, thrown, "the exception of the listener propagates unchanged"),
                    () -> assertEquals(1, saved, "the message of the first recipient is saved"),
                    () -> assertEquals(List.of(new DeliveryReport(sending.first, CommunicationType.INTERNAL,
                                    MessagingOutcome.DELIVERED, CommunicationType.INTERNAL, null)), receipt.reports(),
                            "deliveries in the receipt against messages in the inbox of the first recipient"),
                    () -> assertEquals(List.of(), references(remote.repository(), branch(sending.second)),
                            "the send ended before the second recipient"));
        }
    }

    @Test
    @DisplayName("GDR-MSG-7: sending again what the receipt leaves open leaves one copy in each inbox")
    void sendingAgainWhatTheReceiptLeavesOpenDeliversOnce(@Remote LocalRemote remote) throws Exception {
        var sending = new Sending();
        try (var instance = open(remote, temp, new TestClock(), CONFIGURATION);
             var _ = instance.writer().subscribe(branch(sending.first), sending.failingOnce())) {
            var messaging = sending.messaging(instance.inbox());
            var receipt = new SendReceipt();
            assertThrows(IllegalStateException.class, () -> messaging.send(sending.sender, sending.attestation,
                    sending.recipients, sending.body, receipt, CommunicationType.INTERNAL));
            var delivered = receipt.reports().stream().filter(DeliveryReport::isDelivered)
                    .map(DeliveryReport::recipient).toList();
            var open = sending.recipients.stream().filter(recipient -> !delivered.contains(recipient)).toList();

            var again = messaging.send(sending.sender, sending.attestation, open, sending.body,
                    CommunicationType.INTERNAL);

            assertAll(
                    () -> assertTrue(again.isOk(), () -> "the second send: " + again),
                    () -> assertEquals(1, files(remote.repository(), branch(sending.first)).size(),
                            "copies of the message in the inbox of the first recipient"),
                    () -> assertEquals(1, files(remote.repository(), branch(sending.second)).size(),
                            "copies of the message in the inbox of the second recipient"));
        }
    }

    /** One send to two recipients, and the listener of the application that throws on the first saved message. */
    private static final class Sending {

        private final String senderPseudonym = pseudonym();
        private final String first = pseudonym();
        private final String second = pseudonym();
        private final List<String> recipients = List.of(first, second);
        private final Caller sender = caller(senderPseudonym);
        private final Attestation attestation = attestation();
        private final MessageBody body = body();
        private final IllegalStateException failure = new IllegalStateException("a defect of the listener");
        private final AtomicBoolean thrown = new AtomicBoolean();

        /** A listener that throws on the first commit it is handed and on none after it. */
        CommitListener failingOnce() {
            return (_, _) -> {
                if (thrown.compareAndSet(false, true)) {
                    throw failure;
                }
            };
        }

        /** A messaging over the inbox whose directory knows the sender and both recipients. */
        Messaging messaging(Inbox inbox) {
            PersonDirectory directory = EasyMock.mock(PersonDirectory.class);
            EasyMock.expect(directory.pseudonym(EasyMock.anyString(), EasyMock.anyString()))
                    .andStubReturn(StoreResult.ok(senderPseudonym));
            for (String recipient : recipients) {
                EasyMock.expect(directory.entry(recipient)).andStubReturn(StoreResult.ok(
                        new PersonEntry.Member(recipient, word(), Set.of(), List.of(), null, null)));
            }
            EasyMock.replay(directory);
            var opened = Messaging.open(CONFIGURATION, directory, List.of(inbox));
            assertTrue(opened.isOk(), () -> "the messaging opens: " + opened);
            return Objects.requireNonNull(opened.value());
        }
    }
}
