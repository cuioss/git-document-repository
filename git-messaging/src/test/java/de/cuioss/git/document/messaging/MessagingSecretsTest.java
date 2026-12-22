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
import static de.cuioss.git.document.messaging.MessagingFixtures.channel;
import static de.cuioss.git.document.messaging.MessagingFixtures.configuration;
import static de.cuioss.git.document.messaging.MessagingFixtures.link;
import static de.cuioss.git.document.messaging.MessagingFixtures.opened;
import static de.cuioss.git.document.messaging.MessagingFixtures.pseudonym;
import static de.cuioss.git.document.messaging.MessagingFixtures.sent;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.logging.LogRecord;


import de.cuioss.git.document.messaging.MessagingFixtures.Persons;
import de.cuioss.git.document.store.Attestation;
import de.cuioss.git.document.store.Caller;
import de.cuioss.git.document.store.PersonEntry;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.testing.DistinctTextGenerator;
import de.cuioss.git.document.testing.GitGenerators;
import de.cuioss.test.generator.TypedGenerator;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.TestLoggerFactory;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * GDR-MSG-8 and GDR-NFR-3 for {@code git-messaging}: no subject, text or address of a message, no name of the person
 * directory and no authority or subject of the sender appears in a result detail, a log message captured at every
 * level, the message of an exception the module throws or the rendering of a value the module returns or hands to a
 * channel, across the paths that deliver, fall back, drop, fail and refuse.
 * <p>
 * Every secret comes from one {@link DistinctTextGenerator}, so every secret carries its marker, and no text the code
 * produces may carry the marker. The test also asserts that a channel receives the secrets it needs, so the absence is
 * not that of a message that was never sent.
 */
@EnableGeneratorController
@EnableTestLogger(rootLevel = TestLogLevel.TRACE)
@DisplayName("Messaging secrets: GDR-MSG-8, GDR-NFR-3")
class MessagingSecretsTest {

    private final TypedGenerator<String> secrets = GitGenerators.distinctTexts();

    /** Every text the code produced: details, renderings, and the captured log records. */
    private final List<String> produced = new ArrayList<>();

    private void rendering(@Nullable Object value) {
        produced.add(String.valueOf(value));
    }

    private void result(MessagingResult<List<DeliveryReport>> result, SendReceipt receipt) {
        rendering(result);
        rendering(result.detail());
        rendering(receipt);
        for (DeliveryReport report : receipt.reports()) {
            rendering(report);
            rendering(report.detail());
        }
    }

    private static List<String> logTexts() {
        List<String> texts = new ArrayList<>();
        for (LogRecord logRecord : List.copyOf(TestLoggerFactory.getTestHandler().getRecords())) {
            texts.add(String.valueOf(logRecord.getMessage()));
            if (logRecord.getParameters() != null) {
                for (Object parameter : logRecord.getParameters()) {
                    texts.add(String.valueOf(parameter));
                }
            }
            for (Throwable thrown = logRecord.getThrown(); thrown != null; thrown = thrown.getCause()) {
                texts.add(String.valueOf(thrown.getMessage()));
            }
        }
        return texts;
    }

    @Test
    @DisplayName("GDR-MSG-8: no subject, text, address, name or subject of the sender reaches a detail, a log or a rendering")
    void keepsMessageContentOutOfDetailsLogsAndRenderings() {
        String subject = secrets.next();
        String text = secrets.next();
        String mailAddress = secrets.next();
        String chatAddress = secrets.next();
        String name = secrets.next();
        var persons = new Persons();
        var sender = new Caller(secrets.next(), secrets.next(), secrets.next()).expecting(persons.senderPseudonym());
        String reached = pseudonym();
        persons.answer(reached, StoreResult.ok(new PersonEntry.Member(reached, name, Set.of(),
                List.of(new PersonEntry.Contact("email", mailAddress, true),
                        new PersonEntry.Contact("teams", chatAddress, false)), null, null)));
        String withoutContact = persons.member();
        String former = pseudonym();
        persons.answer(former, StoreResult.ok(new PersonEntry.FormerMember(former, Set.of())));
        var mail = channel("mail");
        var chat = channel("chat", ChannelResult.failed("server: refused the message"));
        var inbox = channel("inbox");
        var messaging = opened(Messaging.open(
                configuration(null, Map.of("email", "mail", "teams", "chat", "sms", "chat", "internal", "inbox")),
                persons.directory(), List.of(mail.channel(), chat.channel(), inbox.channel())));
        var body = new MessageBody(subject, text, link());
        var receipt = new SendReceipt();

        var delivered = messaging.send(sender, Attestation.empty(), List.of(reached, former, pseudonym()), body,
                receipt, CommunicationType.EMAIL, TEAMS, MessagingFixtures.SMS, CommunicationType.of("fax"),
                CommunicationType.INTERNAL);
        result(delivered, receipt);
        var fallenBack = messaging.send(sender, Attestation.empty(), List.of(withoutContact), body, receipt,
                CommunicationType.EMAIL);
        result(fallenBack, receipt);
        var refused = messaging.send(sender, Attestation.empty(), List.of(reached),
                new MessageBody(subject + "\n" + secrets.next(), text, link()), receipt, CommunicationType.EMAIL);
        result(refused, receipt);
        var tooLarge = messaging.send(sender, Attestation.empty(), List.of(reached),
                new MessageBody(subject, text.repeat(MessageBody.MAX_BYTES / text.length() + 1), link()), receipt,
                CommunicationType.EMAIL);
        result(tooLarge, receipt);
        var withoutLink = messaging.send(sender, Attestation.empty(), List.of(reached),
                new MessageBody(subject, text, null), receipt, CommunicationType.EMAIL);
        result(withoutLink, receipt);
        URI filled = ((Delivery.External) mail.deliveries().getFirst()).link();
        String noId = secrets.next() + "/";
        rendering(assertThrows(IllegalArgumentException.class, () -> CommunicationType.of(noId)).getMessage());
        rendering(assertThrows(IllegalArgumentException.class, () -> new Delivery.External(reached, reached,
                CommunicationType.INTERNAL, mailAddress, body, filled)).getMessage());
        rendering(assertThrows(IllegalArgumentException.class, () -> new DeliveryReport(reached,
                CommunicationType.EMAIL, MessagingOutcome.FAILED, null, null)).getMessage());
        List<Delivery> received = new ArrayList<>(mail.deliveries());
        received.addAll(chat.deliveries());
        received.addAll(inbox.deliveries());
        received.forEach(this::rendering);
        rendering(body);
        produced.addAll(logTexts());

        var external = (Delivery.External) mail.deliveries().getFirst();
        assertAll("the channels received what they deliver",
                () -> assertEquals(5 + 5 + 5, sent(delivered).size(), "three recipients over five types"),
                () -> assertEquals(mailAddress, external.address(), "the address reached the mail channel"),
                () -> assertEquals(subject, external.body().subject(), "the subject reached the mail channel"),
                () -> assertEquals(text, external.body().text(), "the text reached the mail channel"),
                () -> assertEquals(1, chat.deliveries().size(), "the chat channel was called and failed"),
                () -> assertEquals(List.of(new DeliveryReport(withoutContact, CommunicationType.EMAIL,
                                MessagingOutcome.DELIVERED_BY_FALLBACK, CommunicationType.INTERNAL, null)),
                        sent(fallenBack), "a recipient without a contact is reached by the fallback"),
                () -> assertEquals(MessageBody.SUBJECT_CONTROL, refused.detail(), "the subject of two lines"),
                () -> assertEquals(MessageBody.TOO_LARGE, tooLarge.detail(), "the body above the limit"),
                () -> assertEquals(MessageBody.NO_LINK, withoutLink.detail(), "the body without a link"));
        assertTrue(produced.size() > 20, "details, renderings and log records were collected");
        assertEquals(List.of(), produced.stream().filter(each -> each.contains(DistinctTextGenerator.MARKER)).toList(),
                "no text the module produced carries a secret");
    }
}
