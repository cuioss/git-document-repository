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

import java.io.IOException;
import java.net.URI;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.LogRecord;


import de.cuioss.git.document.messaging.Delivery;
import de.cuioss.git.document.messaging.MessageBody;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.Membership;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.TypedLink;
import de.cuioss.git.document.store.TypedLink.DocumentLink;
import de.cuioss.git.document.store.Ulid;
import de.cuioss.git.document.testing.DistinctTextGenerator;
import de.cuioss.git.document.testing.GitGenerators;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.TypedGenerator;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.TestLoggerFactory;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * GDR-NFR-3 for {@code git-messaging-inbox}: no subject, text, fragment or link of a message appears in a commit
 * message, a result detail, a log message at any level or the rendering of a value, across the paths that write, refuse
 * and fail. Every secret comes from one {@link DistinctTextGenerator}, so it carries its marker.
 */
@EnableGeneratorController
@EnableTestLogger(rootLevel = TestLogLevel.TRACE)
@DisplayName("Inbox secrets (GDR-NFR-3)")
class InboxSecretsTest {

    private final TypedGenerator<String> secrets = GitGenerators.distinctTexts();

    /** Every text the code produced. */
    private final List<String> produced = new ArrayList<>();

    @TempDir
    Path temp;

    private MessageBody secretBody() {
        return new MessageBody(secrets.next(), secrets.next(),
                new DocumentLink("register", "note", secrets.next(),
                        List.of(new TypedLink.Part("part", secrets.next()))));
    }

    private Delivery.Internal secretDelivery(String recipient, MessageBody body) {
        var sender = pseudonym();
        return new Delivery.Internal(caller(sender), attestation(), sender, recipient, body,
                URI.create("https://app.example/" + secrets.next()));
    }

    private void collectLogs() {
        for (LogRecord logRecord : List.copyOf(TestLoggerFactory.getTestHandler().getRecords())) {
            produced.add(String.valueOf(logRecord.getMessage()));
            for (Throwable thrown = logRecord.getThrown();thrown != null;thrown = thrown.getCause()) {
                produced.add(String.valueOf(thrown.getMessage()));
            }
        }
    }

    private void collectCommits(LocalRemote remote) throws IOException {
        try (var walk = new RevWalk(remote.repository())) {
            for (String branch : references(remote.repository(), "refs/heads/")) {
                walk.markStart(walk.parseCommit(remote.repository().resolve(branch)));
            }
            for (RevCommit commit : walk) {
                produced.add(commit.getFullMessage());
            }
        }
    }

    @Test
    @DisplayName("GDR-NFR-3: no content of a message reaches a commit message, a detail, a log or a rendering")
    void keepsContentOutOfWhatItProduces(@Remote LocalRemote remote) throws Exception {
        var recipient = pseudonym();
        var body = secretBody();
        try (var instance = open(remote, temp)) {
            var inbox = instance.inbox();
            produced.add(inbox.deliver(secretDelivery(recipient, body)).toString());
            var message = value(inbox.find(InboxQuery.of(recipient))).getFirst();
            produced.add(message.toString());
            produced.add(String.valueOf(inbox.find(InboxQuery.of(recipient))));
            produced.add(String.valueOf(inbox.markDone(caller(recipient), attestation(), message.id(),
                    "0".repeat(40))));
            produced.add(String.valueOf(inbox.markDone(caller(recipient), attestation(), secrets.next(),
                    message.blobId())));
            produced.add(String.valueOf(inbox.markDone(caller(recipient), attestation(), message.id(),
                    message.blobId())));
            instance.signing().refuseNext();
            produced.add(inbox.deliver(secretDelivery(recipient, secretBody())).toString());
            produced.add(String.valueOf(inbox.erase(caller(pseudonym()), attestation(), "/" + secrets.next())));
            produced.add(String.valueOf(inbox.expire(caller(pseudonym()), attestation(),
                    START.plus(Duration.ofDays(90)))));

            collectLogs();
            collectCommits(remote);

            assertAll(
                    () -> assertEquals(body, message.body(), "the message holds the secrets"),
                    () -> assertTrue(produced.size() > 12, "the paths produced texts"),
                    () -> assertEquals(List.of(), produced.stream()
                            .filter(text -> text.contains(DistinctTextGenerator.MARKER)).toList()));
        }
    }

    @Test
    @DisplayName("GDR-NFR-3: no content of a message reaches a commit message, a detail or a log through a rotation")
    void keepsContentOutOfARotation(@Remote LocalRemote old, @Remote LocalRemote rotated) throws Exception {
        var recipient = pseudonym();
        var body = secretBody();
        try (var from = open(old, temp);var to = open(rotated, temp)) {
            assertTrue(from.inbox().deliver(secretDelivery(recipient, body)).isDelivered());
            to.signing().refuseNext();
            var refused = from.inbox().carryOpen(caller(pseudonym()), attestation(), to.writer());
            var carried = from.inbox().carryOpen(caller(pseudonym()), attestation(), to.writer());
            // the old inbox holds a message the new one misses
            assertTrue(from.inbox().deliver(secretDelivery(recipient, secretBody())).isDelivered());
            var differs = from.inbox().carryOpen(caller(pseudonym()), attestation(), to.writer());
            produced.addAll(List.of(String.valueOf(refused), String.valueOf(carried), String.valueOf(differs)));
            collectLogs();
            collectCommits(rotated);

            assertAll(
                    () -> assertEquals(StoreOutcome.REFUSED, refused.outcome()),
                    () -> assertEquals(StoreResult.ok(1), carried),
                    () -> assertEquals(StoreResult.of(StoreOutcome.REFUSED, Inbox.TARGET_DIFFERS), differs),
                    () -> assertEquals(List.of(body), value(to.inbox().find(InboxQuery.of(recipient))).stream()
                            .map(InboxMessage::body).toList(), "the new repository holds the secrets"),
                    () -> assertTrue(produced.stream().anyMatch(text -> text.startsWith("Carry the open messages")),
                            "the commit is read"),
                    () -> assertEquals(List.of(), produced.stream()
                            .filter(text -> text.contains(DistinctTextGenerator.MARKER)).toList()));
        }
    }

    @Test
    @DisplayName("GDR-NFR-3: a query and a task render no pseudonym")
    void rendersNoPseudonym() {
        var person = pseudonym();
        var query = InboxQuery.of(person);
        var tasks = TaskQuery.person(person);
        var task = new WorkflowTask(document(), new DocumentKey(Inbox.COLLECTION, person + "/" + Ulid.next()), word(),
                new Membership(word(), word()), List.of(person));

        assertAll(
                () -> assertEquals(person, query.recipient(), "the query holds the pseudonym"),
                () -> assertFalse(query.toString().contains(person)),
                () -> assertFalse(tasks.toString().contains(person)),
                () -> assertFalse(task.toString().contains(person)));
    }

    @Test
    @DisplayName("A draft that cannot be discarded is logged with the outcome alone, and no later delivery carries it")
    void logsADraftItCannotDiscard(@Remote LocalRemote remote) {
        var recipient = pseudonym();
        try (var instance = open(remote, temp)) {
            instance.signing().beforeNext(() -> {
                instance.signing().refuse(true);
                instance.persons().forget(true);
            });

            var sender = pseudonym();
            var result = instance.inbox().deliver(delivery(sender, recipient, body()));
            instance.signing().refuse(false);
            instance.persons().forget(false);
            var later = body();
            var delivered = instance.inbox().deliver(delivery(sender, recipient, later));

            assertFalse(result.isDelivered());
            assertTrue(delivered.isDelivered());
            assertEquals(List.of(later),
                    value(instance.inbox().find(InboxQuery.of(recipient))).stream().map(InboxMessage::body).toList());
            LogAsserts.assertLogMessagePresent(TestLogLevel.WARN,
                    GitMessagingInboxLogMessages.WARN.DRAFT_KEPT.format(StoreOutcome.REFUSED.name()));
        }
    }
}
