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
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.messaging.inbox.InboxQuery.Status;
import de.cuioss.git.document.store.Caller;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.Ulid;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.eclipse.jgit.revwalk.RevWalk;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * GDR-INBOX-3: the recipient alone marks a message done, in a signed and attested save, and two devices that do so at
 * the same time both succeed.
 */
@EnableGeneratorController
@DisplayName("Marking done (GDR-INBOX-3)")
class InboxDoneTest {

    @TempDir
    Path temp;

    private static StoreResult<InboxMessage> refused(GitOutcome outcome, String detail) {
        return new StoreResult<>(new StoreResult.PassedOn(outcome), null, detail);
    }

    @Test
    @DisplayName("GDR-INBOX-3: marking done is one signed commit of the recipient with the attestation")
    void marksDone(@Remote LocalRemote remote) throws Exception {
        var recipient = pseudonym();
        var attestation = attestation();
        try (var instance = open(remote, temp)) {
            var open = delivered(instance.inbox(), recipient);
            instance.clock().advance(Duration.ofMinutes(5));

            var done = value(instance.inbox().markDone(caller(recipient), attestation, open.id(), open.blobId()));

            var commit = parse(remote.repository(), branch(recipient));
            var trailer = attestation.trailers().getFirst();
            assertAll(
                    () -> assertEquals(START.plus(Duration.ofMinutes(5)), done.done()),
                    () -> assertEquals(open.body(), done.body(), "the content stays"),
                    () -> assertEquals(open.received(), done.received()),
                    () -> assertEquals(List.of(done), value(instance.inbox().find(InboxQuery.of(recipient)))),
                    () -> assertEquals(Map.of(path(done), done.blobId()), files(remote.repository(), branch(recipient))),
                    () -> assertEquals(recipient, commit.getAuthorIdent().getName()),
                    () -> assertNotNull(commit.getRawGpgSignature(), "the commit is signed"),
                    () -> assertTrue(commit.getFullMessage().contains(trailer.key() + ": " + trailer.value())),
                    () -> assertEquals("Mark a message done", commit.getShortMessage()));
        }
    }

    @Test
    @DisplayName("GDR-INBOX-3: two devices that mark one message done at the same time both succeed, the first instant stays")
    void twoDevicesBothSucceed(@Remote LocalRemote remote) {
        var recipient = pseudonym();
        try (var phone = open(remote, temp);var desk = open(remote, temp)) {
            var message = delivered(phone.inbox(), recipient);
            value(desk.writer().fetch());
            phone.clock().advance(Duration.ofMinutes(1));
            desk.clock().advance(Duration.ofMinutes(2));
            // the phone marks the message done after the desk has read its tip and before the desk pushes
            desk.signing().beforeNext(() -> done(phone.inbox(), message));

            var second = value(desk.inbox().markDone(caller(recipient), attestation(), message.id(),
                    message.blobId()));

            assertAll(
                    () -> assertEquals(START.plus(Duration.ofMinutes(1)), second.done(), "the phone was first"),
                    () -> assertEquals(List.of(second), value(desk.inbox().find(InboxQuery.of(recipient)))),
                    () -> assertEquals(2, count(remote, recipient), "the delivery and one mark"));
        }
    }

    @Test
    @DisplayName("GDR-INBOX-3: a message marked done again is OK and writes nothing, from another device after a fetch too")
    void repeatedMarkWritesNothing(@Remote LocalRemote remote) {
        var recipient = pseudonym();
        try (var phone = open(remote, temp);var desk = open(remote, temp)) {
            var message = delivered(phone.inbox(), recipient);
            var done = done(phone.inbox(), message);

            var again = value(phone.inbox().markDone(caller(recipient), attestation(), message.id(), message.blobId()));
            // the desk has not fetched the message yet
            var other = value(desk.inbox().markDone(caller(recipient), attestation(), message.id(), message.blobId()));

            assertAll(
                    () -> assertEquals(done, again),
                    () -> assertEquals(done, other),
                    () -> assertEquals(2, count(remote, recipient)));
        }
    }

    @Test
    @DisplayName("GDR-INBOX-3: only the recipient marks a message done: another person has no such message")
    void onlyTheRecipient(@Remote LocalRemote remote) {
        var recipient = pseudonym();
        try (var instance = open(remote, temp)) {
            var message = delivered(instance.inbox(), recipient);

            var foreign = instance.inbox().markDone(caller(pseudonym()), attestation(), message.id(),
                    message.blobId());
            var unknown = instance.inbox().markDone(Caller.of(AUTHORITY, word()), attestation(), message.id(),
                    message.blobId());

            assertAll(
                    () -> assertEquals(refused(GitOutcome.NOT_FOUND, "message: not in the inbox"), foreign),
                    () -> assertEquals(StoreOutcome.REFUSED, unknown.outcome(), "the answer of the directory"),
                    () -> assertEquals(List.of(message),
                            value(instance.inbox().find(InboxQuery.of(recipient).withStatus(Status.OPEN)))));
        }
    }

    @Test
    @DisplayName("GDR-INBOX-3: a message removed or changed since it was read is a CONFLICT and is not written again")
    void neverWritesARemovedMessageAgain(@Remote LocalRemote remote) {
        var recipient = pseudonym();
        try (var phone = open(remote, temp);var desk = open(remote, temp)) {
            var message = delivered(phone.inbox(), recipient);
            value(desk.writer().fetch());
            var otherState = desk.inbox().markDone(caller(recipient), attestation(), message.id(), "0".repeat(40));
            desk.signing().beforeNext(() -> value(phone.inbox().erase(caller(pseudonym()), attestation(), recipient)));

            var removed = desk.inbox().markDone(caller(recipient), attestation(), message.id(), message.blobId());

            var conflict = refused(GitOutcome.CONFLICT, "message: changed since it was read");
            assertAll(
                    () -> assertEquals(conflict, otherState),
                    () -> assertEquals(conflict, removed),
                    () -> assertEquals(Map.of(), files(remote.repository(), branch(recipient))),
                    () -> assertEquals(List.of(), references(desk.writer().repository(), "refs/drafts/")));
        }
    }

    @Test
    @DisplayName("GDR-INBOX-3: an invalid id, an unreadable file and a refused save mark nothing")
    void refusesWithoutMarking(@Remote LocalRemote remote) throws Exception {
        var recipient = pseudonym();
        var id = Ulid.next();
        var path = "inbox/" + recipient + "/" + id + ".yaml";
        commit(remote.repository(), branch(recipient), Map.of(path, bytes("subject: " + word() + "\n")), START);
        var other = pseudonym();
        try (var instance = open(remote, temp)) {
            var message = delivered(instance.inbox(), other);
            var invalid = instance.inbox().markDone(caller(recipient), attestation(), "no-ulid", word());
            var unreadable = instance.inbox().markDone(caller(recipient), attestation(), id,
                    files(remote.repository(), branch(recipient)).get(path));
            instance.signing().refuse(true);

            var unsigned = instance.inbox().markDone(caller(other), attestation(), message.id(), message.blobId());

            assertAll(
                    () -> assertEquals(StoreResult.of(StoreOutcome.MALFORMED, "message: invalid"), invalid),
                    () -> assertEquals(StoreResult.of(StoreOutcome.MALFORMED,
                            "inbox: " + id + ": the file cannot be read as a message"), unreadable),
                    () -> assertEquals(StoreOutcome.REFUSED, unsigned.outcome()),
                    () -> assertFalse(value(instance.inbox().find(InboxQuery.of(other))).getFirst().isDone()));
        }
    }

    @Test
    @DisplayName("GDR-INBOX-3: later writes to an inbox do not carry a mark done that was refused")
    void laterWritesCarryNoRefusedMark(@Remote LocalRemote remote) {
        var recipient = pseudonym();
        try (var instance = open(remote, temp)) {
            var refused = delivered(instance.inbox(), recipient);
            instance.signing().refuseNext();
            var mark = instance.inbox().markDone(caller(recipient), attestation(), refused.id(), refused.blobId());

            var later = done(instance.inbox(), delivered(instance.inbox(), recipient));

            assertAll(
                    () -> assertFalse(mark.isOk()),
                    () -> assertEquals(Map.of(path(refused), refused.blobId(), path(later), later.blobId()),
                            files(remote.repository(), branch(recipient))));
        }
    }

    @Test
    @DisplayName("GDR-INBOX-3: a message a stale index does not hold is UNAVAILABLE, not absent")
    void isUnavailableWhileStale(@Remote LocalRemote remote) {
        var recipient = pseudonym();
        try (var phone = open(remote, temp);var desk = open(remote, temp)) {
            var message = delivered(phone.inbox(), recipient);
            desk.inbox().close();

            var stale = desk.inbox().markDone(caller(recipient), attestation(), message.id(), message.blobId());

            assertEquals(StoreResult.of(StoreOutcome.UNAVAILABLE, "inbox: the index is stale"), stale);
        }
    }

    @Test
    @DisplayName("GDR-INBOX-3: a message a stale index holds as done is UNAVAILABLE, since it may be removed")
    void doesNotAnswerDoneWhileStale(@Remote LocalRemote remote) {
        var recipient = pseudonym();
        try (var instance = open(remote, temp)) {
            var done = done(instance.inbox(), delivered(instance.inbox(), recipient));
            instance.inbox().close();

            var stale = instance.inbox().markDone(caller(recipient), attestation(), done.id(), done.blobId());

            assertEquals(StoreResult.of(StoreOutcome.UNAVAILABLE, "inbox: the index is stale"), stale);
        }
    }

    private static int count(LocalRemote remote, String recipient) throws IOException {
        int count = 0;
        try (var walk = new RevWalk(remote.repository())) {
            walk.markStart(walk.parseCommit(remote.repository().resolve(branch(recipient))));
            while (walk.next() != null) {
                count++;
            }
        }
        return count;
    }
}
