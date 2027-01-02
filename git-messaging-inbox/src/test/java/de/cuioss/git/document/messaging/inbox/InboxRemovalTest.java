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
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.Period;
import java.util.List;
import java.util.Map;
import java.util.Set;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.store.Caller;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.Ulid;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.util.FileUtils;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * GDR-INBOX-4 and GDR-INBOX-5: the retention removes the messages marked done long enough ago and no other file, and an
 * erasure removes every message of one person.
 */
@EnableGeneratorController
@EnableTestLogger(rootLevel = TestLogLevel.DEBUG)
@DisplayName("Retention and erasure (GDR-INBOX-4, GDR-INBOX-5)")
class InboxRemovalTest {

    @TempDir
    Path temp;

    private static Instant now(Instance instance) {
        return instance.clock().instant();
    }

    @Test
    @DisplayName("GDR-INBOX-4: a done message is removed 90 days after it was marked done, an open one never")
    void removesDoneMessagesAfterTheDefaultRetention(@Remote LocalRemote remote) throws Exception {
        var recipient = pseudonym();
        var operator = pseudonym();
        try (var instance = open(remote, temp)) {
            var inbox = instance.inbox();
            var done = delivered(inbox, recipient);
            var open = delivered(inbox, recipient);
            instance.clock().advance(Duration.ofDays(1));
            done(inbox, done);
            instance.clock().advance(Period.ofDays(90));

            var early = value(inbox.expire(caller(operator), attestation(), now(instance).minusMillis(1)));
            var removed = value(inbox.expire(caller(operator), attestation(), now(instance)));
            var tip = parse(remote.repository(), branch(recipient));
            var again = value(inbox.expire(caller(operator), attestation(), now(instance)));

            assertAll(
                    () -> assertEquals(0, early, "one millisecond before"),
                    () -> assertEquals(1, removed),
                    () -> assertEquals(0, again),
                    () -> assertEquals(tip, parse(remote.repository(), branch(recipient)), "nothing left, no commit"),
                    () -> assertEquals(Set.of(path(open)), files(remote.repository(), branch(recipient)).keySet(),
                            "the open message stays and no marker is left"),
                    () -> assertEquals(List.of(open), value(inbox.find(InboxQuery.of(recipient)))),
                    () -> assertEquals(operator, tip.getAuthorIdent().getName()),
                    () -> assertNotNull(tip.getRawGpgSignature(), "the commit is signed"),
                    () -> assertEquals("Remove expired messages", tip.getShortMessage()));
            LogAsserts.assertLogMessagePresent(TestLogLevel.INFO,
                    GitMessagingInboxLogMessages.INFO.EXPIRED.format(1));
        }
    }

    @Test
    @DisplayName("GDR-INBOX-4: a message another instance marked done after the instant of the run stays")
    void keepsAMessageDoneAfterTheRun(@Remote LocalRemote remote) {
        var recipient = pseudonym();
        try (var ahead = open(remote, temp);var instance = open(remote, temp)) {
            var message = delivered(ahead.inbox(), recipient);
            ahead.clock().advance(Period.ofDays(200));
            var done = done(ahead.inbox(), message);

            var removed = instance.inbox().expire(caller(pseudonym()), attestation(), START);

            assertAll(
                    () -> assertEquals(StoreResult.ok(0), removed),
                    () -> assertEquals(List.of(done), value(instance.inbox().find(InboxQuery.of(recipient)))));
        }
    }

    @Test
    @DisplayName("GDR-INBOX-4: messaging.inbox.retention sets the period; one beyond the calendar never ends")
    void followsTheConfiguredRetention(@Remote LocalRemote remote) {
        var recipient = pseudonym();
        try (var instance = open(remote, temp, new TestClock(),
                     Map.of("messaging", Map.of("inbox", Map.of("retention", "P7D"))));
             var endless = open(remote, temp, new TestClock(),
                     Map.of("messaging", Map.of("inbox", Map.of("retention", "P999999999Y"))))) {
            done(instance.inbox(), delivered(instance.inbox(), recipient));
            var week = START.plus(Duration.ofDays(7));

            assertAll(
                    () -> assertEquals(0, value(endless.inbox().expire(caller(pseudonym()), attestation(), week))),
                    () -> assertEquals(1, value(instance.inbox().expire(caller(pseudonym()), attestation(), week))));
        }
    }

    @Test
    @DisplayName("GDR-INBOX-4: a message that arrives while the retention runs stays, and one instance removes a message once")
    void runsBesideADelivery(@Remote LocalRemote remote) {
        var recipient = pseudonym();
        var arriving = body();
        var later = START.plus(Duration.ofDays(100));
        try (var instance = open(remote, temp);var other = open(remote, temp)) {
            done(instance.inbox(), delivered(instance.inbox(), recipient));
            instance.signing().beforeNext(() -> {
                assertEquals(1, value(other.inbox().expire(caller(pseudonym()), attestation(), later)));
                assertTrue(other.inbox().deliver(delivery(pseudonym(), recipient, arriving)).isDelivered());
            });

            var removed = value(instance.inbox().expire(caller(pseudonym()), attestation(), later));

            assertAll(
                    () -> assertEquals(0, removed, "the other instance removed it first"),
                    () -> assertEquals(List.of(arriving), value(instance.inbox().find(InboxQuery.of(recipient))).stream()
                            .map(InboxMessage::body).toList()));
        }
    }

    @Test
    @DisplayName("GDR-INBOX-4: an unreadable file is kept and counted, and the other messages of the inbox are removed")
    void keepsAnUnreadableFile(@Remote LocalRemote remote) throws Exception {
        var recipient = pseudonym();
        var path = "inbox/" + recipient + "/" + Ulid.next() + ".yaml";
        commit(remote.repository(), branch(recipient), Map.of(path, bytes("- " + word() + "\n")), START);
        try (var instance = open(remote, temp)) {
            assertTrue(instance.inbox().deliver(delivery(pseudonym(), recipient, body())).isDelivered());
            var delivered = files(remote.repository(), branch(recipient)).entrySet().stream()
                    .filter(file -> !file.getKey().equals(path)).findFirst().orElseThrow();
            var id = delivered.getKey().substring(delivered.getKey().lastIndexOf('/') + 1, delivered.getKey().length()
                    - ".yaml".length());
            value(instance.inbox().markDone(caller(recipient), attestation(), id, delivered.getValue()));

            var removed = instance.inbox().expire(caller(pseudonym()), attestation(), START.plus(Duration.ofDays(90)));

            assertAll(
                    () -> assertEquals(StoreResult.ok(1), removed),
                    () -> assertEquals(Set.of(path), files(remote.repository(), branch(recipient)).keySet()));
            LogAsserts.assertLogMessagePresent(TestLogLevel.WARN,
                    GitMessagingInboxLogMessages.WARN.UNREADABLE_KEPT.format(1));
        }
    }

    @Test
    @DisplayName("GDR-INBOX-4: a done file no send can write is kept and counted like an unreadable one")
    void keepsAFileNoSendWrites(@Remote LocalRemote remote) throws Exception {
        var recipient = pseudonym();
        var path = "inbox/" + recipient + "/" + Ulid.next() + ".yaml";
        commit(remote.repository(), branch(recipient), Map.of(path, fileNoSendWrites(SCRIPT, START)), START);
        try (var instance = open(remote, temp)) {
            var removed = instance.inbox().expire(caller(pseudonym()), attestation(), START.plus(Duration.ofDays(90)));

            assertAll(
                    () -> assertEquals(StoreResult.ok(0), removed),
                    () -> assertEquals(Set.of(path), files(remote.repository(), branch(recipient)).keySet()));
            LogAsserts.assertLogMessagePresent(TestLogLevel.WARN,
                    GitMessagingInboxLogMessages.WARN.UNREADABLE_KEPT.format(1));
        }
    }

    @Test
    @DisplayName("GDR-INBOX-4: an inbox that cannot be saved is reported and the others are written")
    void goesOnAfterAFailure(@Remote LocalRemote remote) throws Exception {
        var later = START.plus(Duration.ofDays(100));
        try (var instance = open(remote, temp)) {
            for (int number = 0;number < 2;number++) {
                done(instance.inbox(), delivered(instance.inbox(), pseudonym()));
            }
            // the signature of the first inbox is refused, that of the second is made
            instance.signing().refuseNext();

            var partly = instance.inbox().expire(caller(pseudonym()), attestation(), later);

            var left = references(remote.repository(), "refs/heads/inbox/").stream()
                    .mapToInt(branch -> filesOf(remote.repository(), branch)).sum();
            assertAll(
                    () -> assertEquals(StoreOutcome.REFUSED, partly.outcome()),
                    () -> assertEquals(1, left, "one inbox was written"),
                    () -> assertEquals(StoreResult.ok(1),
                            instance.inbox().expire(caller(pseudonym()), attestation(), later), "a later run"));
            LogAsserts.assertLogMessagePresent(TestLogLevel.WARN,
                    GitMessagingInboxLogMessages.WARN.EXPIRY_INCOMPLETE.format("REFUSED"));
        }
    }

    @Test
    @DisplayName("GDR-INBOX-4: a run over a stale index removes what it knows and is UNAVAILABLE")
    void reportsAStaleIndex(@Remote LocalRemote remote) {
        var recipient = pseudonym();
        try (var instance = open(remote, temp)) {
            done(instance.inbox(), delivered(instance.inbox(), recipient));
            instance.inbox().close();

            var stale = instance.inbox().expire(caller(pseudonym()), attestation(), START.plus(Duration.ofDays(90)));

            assertAll(
                    () -> assertEquals(StoreResult.of(StoreOutcome.UNAVAILABLE, "inbox: the index is stale"), stale),
                    () -> assertEquals(Map.of(), files(remote.repository(), branch(recipient))));
        }
    }

    @Test
    @DisplayName("GDR-INBOX-5: an erasure removes every message of one person in one signed save and no other")
    void erasesOnePerson(@Remote LocalRemote remote) throws Exception {
        var person = pseudonym();
        var other = pseudonym();
        var operator = pseudonym();
        try (var instance = open(remote, temp);var sender = open(remote, temp)) {
            var inbox = instance.inbox();
            done(inbox, delivered(inbox, person));
            delivered(inbox, person);
            var kept = delivered(inbox, other);
            // the third message came through another instance and is not in this clone yet
            value(sender.writer().fetch());
            assertTrue(sender.inbox().deliver(delivery(pseudonym(), person, body())).isDelivered());

            var erased = inbox.erase(caller(operator), attestation(), person);

            var tip = parse(remote.repository(), branch(person));
            assertAll(
                    () -> assertEquals(StoreResult.ok(3), erased),
                    () -> assertEquals(Map.of(), files(remote.repository(), branch(person))),
                    () -> assertEquals(operator, tip.getAuthorIdent().getName()),
                    () -> assertNotNull(tip.getRawGpgSignature()),
                    () -> assertEquals("Erase an inbox", tip.getShortMessage()),
                    () -> assertEquals(List.of(), value(inbox.find(InboxQuery.of(person)))),
                    () -> assertEquals(List.of(kept), value(inbox.find(InboxQuery.of(other)))),
                    () -> assertEquals(StoreResult.ok(0), inbox.erase(caller(operator), attestation(), person),
                            "nothing left"),
                    () -> assertEquals(tip, parse(remote.repository(), branch(person)), "and no commit"));
            LogAsserts.assertLogMessagePresent(TestLogLevel.INFO, GitMessagingInboxLogMessages.INFO.ERASED.format(3));
        }
    }

    @Test
    @DisplayName("GDR-INBOX-5: a person without messages is erased, a refused erasure removes nothing")
    void reportsTheErasure(@Remote LocalRemote remote) {
        var person = pseudonym();
        try (var instance = open(remote, temp)) {
            var inbox = instance.inbox();
            var kept = delivered(inbox, person);
            instance.signing().refuse(true);

            assertAll(
                    () -> assertEquals(StoreResult.ok(0), inbox.erase(caller(pseudonym()), attestation(), pseudonym())),
                    () -> assertEquals(StoreResult.of(StoreOutcome.MALFORMED, "recipient: invalid"),
                            inbox.erase(caller(pseudonym()), attestation(), "a/b")),
                    () -> assertEquals(StoreOutcome.REFUSED,
                            inbox.erase(caller(pseudonym()), attestation(), person).outcome()),
                    () -> assertEquals(List.of(kept), value(inbox.find(InboxQuery.of(person)))));
        }
    }

    @Test
    @DisplayName("GDR-INBOX-4, GDR-INBOX-5: without the remote and for a caller without an entry nothing is removed")
    void needsTheRemoteAndAnEntry(@Remote LocalRemote remote) throws Exception {
        var person = pseudonym();
        var later = START.plus(Duration.ofDays(100));
        var stranger = Caller.of(AUTHORITY, word());
        try (var instance = open(remote, temp)) {
            var inbox = instance.inbox();
            var done = done(inbox, delivered(inbox, person));
            assertAll(
                    () -> assertEquals(StoreOutcome.REFUSED, inbox.expire(stranger, attestation(), later).outcome()),
                    () -> assertEquals(StoreOutcome.REFUSED, inbox.erase(stranger, attestation(), person).outcome()));
            deleteRecursively(remote.repository().getDirectory().toPath());

            var expired = inbox.expire(caller(pseudonym()), attestation(), later);
            var erased = inbox.erase(caller(pseudonym()), attestation(), person);
            var unknown = inbox.markDone(caller(person), attestation(), Ulid.next(), done.blobId());

            var unreachable = new StoreResult.PassedOn(GitOutcome.UNREACHABLE);
            assertAll(
                    () -> assertEquals(unreachable, expired.outcome()),
                    () -> assertEquals(unreachable, erased.outcome()),
                    () -> assertEquals(unreachable, unknown.outcome(), "the fetch for a message not known yet"),
                    () -> assertEquals(List.of(done), value(inbox.find(InboxQuery.of(person))), "still answered"));
        }
    }

    @Test
    @DisplayName("GDR-INBOX-3, GDR-INBOX-4, GDR-INBOX-5: an inbox the store holds back is REFUSED, never reported as done")
    void refusesAHeldInbox(@Remote LocalRemote remote) throws Exception {
        var person = pseudonym();
        var held = StoreResult.of(StoreOutcome.REFUSED, "inbox: the store holds a branch back");
        try (var other = open(remote, temp)) {
            var done = done(other.inbox(), delivered(other.inbox(), person));
            try (var instance = openHolding(remote, temp, other.signing())) {
                var inbox = instance.inbox();

                assertAll(
                        () -> assertEquals(held, inbox.erase(caller(pseudonym()), attestation(), person)),
                        () -> assertEquals(held,
                                inbox.expire(caller(pseudonym()), attestation(), START.plus(Duration.ofDays(90)))),
                        () -> assertEquals(held,
                                inbox.markDone(caller(person), attestation(), done.id(), done.blobId())),
                        () -> assertEquals(StoreResult.ok(0),
                                inbox.erase(caller(pseudonym()), attestation(), pseudonym()), "another person"),
                        () -> assertEquals(1, filesOf(remote.repository(), branch(person))));
            }
        }
    }

    private static int filesOf(Repository repository, String branch) {
        try {
            return files(repository, branch).size();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void deleteRecursively(Path directory) throws IOException {
        FileUtils.delete(directory.toFile(), FileUtils.RECURSIVE);
    }
}
