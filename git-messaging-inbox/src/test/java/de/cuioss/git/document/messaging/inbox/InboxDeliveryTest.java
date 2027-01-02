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

import java.net.URI;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;


import de.cuioss.git.document.messaging.ChannelResult;
import de.cuioss.git.document.messaging.CommunicationType;
import de.cuioss.git.document.messaging.Delivery;
import de.cuioss.git.document.messaging.MessageBody;
import de.cuioss.git.document.messaging.Messaging;
import de.cuioss.git.document.messaging.MessagingOutcome;
import de.cuioss.git.document.messaging.MessagingResult;
import de.cuioss.git.document.store.PersonDirectory;
import de.cuioss.git.document.store.PersonEntry;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.TypedLink;
import de.cuioss.git.document.store.TypedLink.DocumentLink;
import de.cuioss.git.document.store.Ulid;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.easymock.EasyMock;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * GDR-INBOX-1: a delivery of the type {@code internal} is one signed save on the branch of its recipient, and a delivery
 * that was not made is delivered by no later one.
 */
@EnableGeneratorController
@DisplayName("Inbox delivery (GDR-INBOX-1)")
class InboxDeliveryTest {

    private static final String MAIN = "refs/heads/main";

    @TempDir
    Path temp;

    @Test
    @DisplayName("GDR-INBOX-1: a delivery is one signed commit of the sender with the attestation on an empty branch")
    void savesOnTheBranchOfTheRecipient(@Remote LocalRemote remote) throws Exception {
        commit(remote.repository(), MAIN, Map.of("persons/entry.yaml", bytes(word())), START);
        var sender = pseudonym();
        var recipient = pseudonym();
        var delivery = delivery(sender, recipient, body());
        try (var instance = open(remote, temp)) {

            var result = instance.inbox().deliver(delivery);

            var message = value(instance.inbox().find(InboxQuery.of(recipient))).getFirst();
            var commit = parse(remote.repository(), branch(recipient));
            var trailer = delivery.attestation().trailers().getFirst();
            assertAll(
                    () -> assertEquals(ChannelResult.delivered(), result),
                    () -> assertEquals(Set.of(path(message)), files(remote.repository(), branch(recipient)).keySet(),
                            "the branch holds the message only, no file of main"),
                    () -> assertEquals(0, commit.getParentCount(), "the branch starts empty"),
                    () -> assertNotNull(commit.getRawGpgSignature(), "the commit is signed"),
                    () -> assertEquals(sender, commit.getAuthorIdent().getName()),
                    () -> assertTrue(commit.getFullMessage().contains("\nActor: " + sender + "\n" + trailer.key() + ": "
                            + trailer.value()), "the attestation of the sender"),
                    () -> assertEquals("Deliver a message", commit.getShortMessage()),
                    () -> assertEquals(List.of(), references(instance.writer().repository(), "refs/drafts/")));
        }
    }

    @Test
    @DisplayName("GDR-INBOX-1: the message holds what was sent, line breaks and the pairs of a nested link included")
    void keepsTheMessage(@Remote LocalRemote remote) {
        var sender = pseudonym();
        var recipient = pseudonym();
        var body = new MessageBody("Prüfung: \"ja\" # 1", "Zeile 1\r\n\tZeile 2\n\n- x: [y]\n",
                new DocumentLink("register", "note", Ulid.next(),
                        List.of(new TypedLink.Part("part", "1"), new TypedLink.Part("finding", "F_2"))));
        try (var instance = open(remote, temp)) {
            assertTrue(instance.inbox().deliver(delivery(sender, recipient, body)).isDelivered());

            var message = value(instance.inbox().find(InboxQuery.of(recipient))).getFirst();

            assertAll(
                    () -> assertEquals(body, message.body()),
                    () -> assertEquals(sender, message.sender()),
                    () -> assertEquals(recipient, message.recipient()),
                    () -> assertEquals(link(body), message.link()),
                    () -> assertEquals(START, message.received()),
                    () -> assertTrue(Ulid.isValid(message.id())),
                    () -> assertEquals(files(remote.repository(), branch(recipient)).get(path(message)),
                            message.blobId()));
        }
    }

    @Test
    @DisplayName("GDR-INBOX-1: a delivery reported as not made leaves no draft and is not delivered by a later one")
    void neverDeliversAFailedMessageLater(@Remote LocalRemote remote) throws Exception {
        var sender = pseudonym();
        var recipient = pseudonym();
        var later = body();
        try (var instance = open(remote, temp)) {
            instance.signing().refuse(true);
            var failed = instance.inbox().deliver(delivery(sender, recipient, body()));
            var drafts = references(instance.writer().repository(), "refs/drafts/");
            instance.signing().refuse(false);

            var made = instance.inbox().deliver(delivery(sender, recipient, later));

            assertAll(
                    () -> assertEquals(new MessagingResult.PassedOn(StoreOutcome.REFUSED), failed.outcome()),
                    () -> assertEquals(List.of(), drafts, "the draft is discarded"),
                    () -> assertTrue(made.isDelivered()),
                    () -> assertEquals(List.of(later), value(instance.inbox().find(InboxQuery.of(recipient))).stream()
                            .map(InboxMessage::body).toList(), "the later message alone"));
        }
    }

    @Test
    @DisplayName("GDR-INBOX-1: two instances deliver to one recipient at the same time and both messages arrive")
    void concurrentSendersBothDeliver(@Remote LocalRemote remote) {
        var recipient = pseudonym();
        var first = body();
        var second = body();
        try (var instance = open(remote, temp);var other = open(remote, temp)) {
            // the other instance delivers between the attempt and the push of this one, which then loses its lease
            instance.signing().beforeNext(() -> assertTrue(
                    other.inbox().deliver(delivery(pseudonym(), recipient, first)).isDelivered()));

            assertTrue(instance.inbox().deliver(delivery(pseudonym(), recipient, second)).isDelivered());

            assertEquals(Set.of(first, second), Set.copyOf(value(instance.inbox().find(InboxQuery.of(recipient))).stream()
                    .map(InboxMessage::body).toList()));
        }
    }

    @Test
    @DisplayName("GDR-INBOX-1: a delivery the inbox cannot take is refused and writes nothing")
    void refusesWhatItCannotTake(@Remote LocalRemote remote) {
        var body = body();
        var broken = new MessageBody(word(), "a \uD800 surrogate", document());
        var target = document();
        var tooLong = new MessageBody(word(), "",
                new DocumentLink(target.alias(), target.kind(), target.id(),
                        List.of(new TypedLink.Part("part", "x".repeat(4_000_000)))));
        try (var instance = open(remote, temp)) {
            var inbox = instance.inbox();

            var external = inbox.deliver(new Delivery.External(pseudonym(), pseudonym(), CommunicationType.EMAIL,
                    word(), body, link(body)));
            var surrogate = inbox.deliver(delivery(pseudonym(), pseudonym(), broken));
            var recipient = inbox.deliver(delivery(pseudonym(), "no/pseudonym", body));
            var size = inbox.deliver(delivery(pseudonym(), pseudonym(), tooLong));
            var sender = pseudonym();
            var script = inbox.deliver(new Delivery.Internal(caller(sender), attestation(), sender, pseudonym(), body,
                    URI.create(SCRIPT)));
            var lines = inbox.deliver(delivery(pseudonym(), pseudonym(),
                    new MessageBody(word() + "\n" + word(), word(), target)));

            var unnamed = inbox.deliver(new Delivery.Internal(caller(sender), attestation(), "no/pseudonym",
                    pseudonym(), body, link(body)));
            var longSender = inbox.deliver(new Delivery.Internal(caller(sender), attestation(), "a".repeat(65_537),
                    pseudonym(), body, link(body)));

            assertAll(
                    () -> assertEquals(ChannelResult.failed("inbox: the sender is one no send has"), unnamed),
                    () -> assertEquals(ChannelResult.failed("inbox: the sender is one no send has"), longSender),
                    () -> assertEquals(ChannelResult.failed("inbox: not an internal delivery"), external),
                    () -> assertEquals(ChannelResult.failed("inbox: the body is not valid Unicode"), surrogate),
                    () -> assertEquals(new MessagingResult.PassedOn(StoreOutcome.MALFORMED), recipient.outcome()),
                    () -> assertEquals("recipient: invalid", recipient.detail()),
                    () -> assertEquals(ChannelResult.failed("inbox: the body or its link is longer than 65536 characters"),
                            size),
                    () -> assertEquals(ChannelResult.failed("inbox: the body or its link is one no send makes"), script),
                    () -> assertEquals(ChannelResult.failed("inbox: the body or its link is one no send makes"), lines),
                    () -> assertEquals(List.of(), references(remote.repository(), "refs/heads/")));
        }
    }

    @Test
    @DisplayName("GDR-INBOX-1: the inbox is the channel messaging.channels.internal names, for a send of the application")
    void servesTheTypeInternal(@Remote LocalRemote remote) {
        var sender = pseudonym();
        var recipient = pseudonym();
        var body = body();
        PersonDirectory directory = EasyMock.mock(PersonDirectory.class);
        EasyMock.expect(directory.pseudonym(EasyMock.anyString(), EasyMock.anyString()))
                .andStubReturn(StoreResult.ok(sender));
        EasyMock.expect(directory.entry(recipient)).andStubReturn(StoreResult.ok(
                new PersonEntry.Member(recipient, word(), Set.of(), List.of(), null, null)));
        EasyMock.replay(directory);
        Map<String, Object> configuration = Map.of("messaging", Map.of(
                "link-template", "https://app.example/{alias}/{kind}/{id}",
                "channels", Map.of("internal", "inbox"),
                "inbox", Map.of("retention", "P30D")));
        try (var instance = open(remote, temp, new TestClock(), configuration)) {
            var messaging = Messaging.open(configuration, directory, List.of(instance.inbox())).value();

            var reports = assertNotNullValue(messaging).send(caller(sender), attestation(), List.of(recipient), body,
                    CommunicationType.INTERNAL).value();

            var message = value(instance.inbox().find(InboxQuery.of(recipient))).getFirst();
            assertAll(
                    () -> assertEquals(MessagingOutcome.DELIVERED, assertNotNullValue(reports).getFirst().outcome()),
                    () -> assertEquals(body, message.body()),
                    () -> assertEquals(URI.create("https://app.example/register/note/" + body.link().id()),
                            message.link()));
        }
    }

    private static <V> V assertNotNullValue(V value) {
        assertNotNull(value, "a success carries its value");
        return value;
    }
}
