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

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.messaging.inbox.InboxQuery.Status;
import de.cuioss.git.document.store.StoreIndex;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.Ulid;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.MalformedObjects;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * GDR-INBOX-2: one search over a query record answers the inbox of a recipient by status and time from the index, never
 * a partial list.
 */
@EnableGeneratorController
@DisplayName("Inbox search (GDR-INBOX-2)")
class InboxQueryTest {

    private static final Duration HOUR = Duration.ofHours(1);

    @TempDir
    Path temp;

    private static List<String> ids(StoreResult<List<InboxMessage>> found) {
        return value(found).stream().map(InboxMessage::id).toList();
    }

    @Test
    @DisplayName("GDR-INBOX-2: the search answers one recipient by status and by the time received, the oldest first")
    void findsByStatusAndTime(@Remote LocalRemote remote) {
        var recipient = pseudonym();
        try (var instance = open(remote, temp)) {
            var inbox = instance.inbox();
            var first = delivered(inbox, recipient);
            instance.clock().advance(HOUR);
            var second = delivered(inbox, recipient);
            instance.clock().advance(HOUR);
            var third = delivered(inbox, recipient);
            delivered(inbox, pseudonym());
            done(inbox, second);
            var query = InboxQuery.of(recipient);

            assertAll(
                    () -> assertEquals(List.of(first.id(), second.id(), third.id()), ids(inbox.find(query))),
                    () -> assertEquals(List.of(first.id(), third.id()), ids(inbox.find(query.withStatus(Status.OPEN)))),
                    () -> assertEquals(List.of(second.id()), ids(inbox.find(query.withStatus(Status.DONE)))),
                    () -> assertEquals(List.of(second.id(), third.id()),
                            ids(inbox.find(query.withReceivedAfter(START))), "the lower bound is excluded"),
                    () -> assertEquals(List.of(first.id(), second.id()),
                            ids(inbox.find(query.withReceivedBefore(START.plus(HOUR).plus(HOUR)))),
                            "the upper bound is excluded"),
                    () -> assertEquals(List.of(), ids(inbox.find(query.withStatus(Status.DONE).withReceivedAfter(
                            START.plus(HOUR)))), "a match satisfies every criterion"),
                    () -> assertEquals(List.of(), ids(inbox.find(InboxQuery.of(pseudonym()))), "no branch"));
        }
    }

    @Test
    @DisplayName("GDR-INBOX-2: a message delivered through another instance is found after a fetch")
    void followsTheFetch(@Remote LocalRemote remote) {
        var recipient = pseudonym();
        try (var instance = open(remote, temp);var other = open(remote, temp)) {
            var message = delivered(other.inbox(), recipient);
            var before = ids(instance.inbox().find(InboxQuery.of(recipient)));

            value(instance.writer().fetch());

            assertAll(
                    () -> assertEquals(List.of(), before),
                    () -> assertEquals(List.of(message), value(instance.inbox().find(InboxQuery.of(recipient)))));
        }
    }

    @Test
    @DisplayName("GDR-INBOX-2: a stale index is UNAVAILABLE and a text that is no pseudonym MALFORMED")
    void refusesWithoutAnswer(@Remote LocalRemote remote) {
        var instance = open(remote, temp);
        try (instance) {
            assertEquals(StoreResult.of(StoreOutcome.MALFORMED, "recipient: invalid"),
                    instance.inbox().find(InboxQuery.of("../" + word())));
        }
        assertEquals(StoreResult.of(StoreOutcome.UNAVAILABLE, "inbox: the index is stale"),
                instance.inbox().find(InboxQuery.of(pseudonym())), "a closed inbox");
    }

    @Test
    @DisplayName("GDR-INBOX-2: an inbox whose reference file is no reference is UNAVAILABLE, never an inbox without"
            + " a message")
    void branchThatIsNoReference(@Remote LocalRemote remote) throws Exception {
        var recipient = pseudonym();
        try (var instance = open(remote, temp)) {
            var message = delivered(instance.inbox(), recipient);
            var clone = instance.writer().repository();
            String tip = parse(clone, branch(recipient)).name();
            Path file = clone.getDirectory().toPath().resolve(branch(recipient));
            boolean loose = Files.isRegularFile(file);
            var listed = instance.inbox().find(InboxQuery.of(recipient));
            // an empty reference file, as a crash or a full disk leaves it: JGit lists it as no reference
            Files.writeString(file, "");
            // the fetch moves no reference: the index lists the branches of the clone all the same

            var fetched = instance.writer().fetch();
            var damaged = instance.inbox().find(InboxQuery.of(recipient));
            Files.writeString(file, tip + "\n");
            var fetchedAgain = instance.writer().fetch();
            var repaired = instance.inbox().find(InboxQuery.of(recipient));

            assertAll(
                    () -> assertTrue(loose, "the branch of the inbox is a loose reference of the clone"),
                    () -> assertEquals(StoreResult.ok(List.of(message)), listed,
                            "the message while the branch is listed"),
                    () -> assertEquals(new StoreResult<List<String>>(new StoreResult.PassedOn(GitOutcome.FAILED), null,
                            branch(recipient) + ": hold: ReferenceListingException"), fetched, "the fetch names the branch and the class only"),
                    () -> assertEquals(StoreResult.of(StoreOutcome.UNAVAILABLE, "inbox: the index is stale"), damaged,
                            "no answer from branches that were not listed"),
                    () -> assertTrue(fetchedAgain.isOk(), "the fetch once the reference file holds the id again"),
                    () -> assertEquals(StoreResult.ok(List.of(message)), repaired, "the message again"));
        }
    }

    @Test
    @DisplayName("GDR-INBOX-2: an index a refresh replaced while the search asked is not known to be current")
    void answersFromACurrentIndexOnly(@Remote LocalRemote remote) {
        try (var instance = open(remote, temp);var other = open(remote, temp);
             var index = value(StoreIndex.open(instance.writer(), Map.of(Inbox.COLLECTION, _ -> word())))) {
            delivered(instance.inbox(), pseudonym());

            var known = Inbox.current(index::view, index::isStale);
            var replaced = Inbox.current(index::view, () -> {
                delivered(other.inbox(), pseudonym());
                value(instance.writer().fetch());
                return index.isStale();
            });
            var stale = Inbox.current(index::view, () -> true);
            var answers = List.of(false, true).iterator();
            var staleAfterwards = Inbox.current(index::view, answers::next);

            assertAll(
                    () -> assertEquals(1, known.orElseThrow().sources().size(), "current: the index as published"),
                    () -> assertFalse(index.isStale(), "the refresh published every branch"),
                    () -> assertEquals(Optional.empty(), replaced, "read before the refresh the answer speaks for"),
                    () -> assertEquals(Optional.empty(), stale, "a stale index"),
                    () -> assertEquals(Optional.empty(), staleAfterwards, "stale once the index is read again"));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {".yaml", ".yml", "/message.yaml"})
    @DisplayName("GDR-INBOX-2: a file that is no message fails the search of its recipient only, naming the id")
    void namesTheUnreadableMessage(String suffix, @Remote LocalRemote remote) throws Exception {
        var broken = pseudonym();
        var recipient = pseudonym();
        var id = Ulid.next();
        commit(remote.repository(), branch(broken), Map.of("inbox/" + broken + "/" + id + suffix,
                bytes("subject: " + word() + "\n")), START);
        try (var instance = open(remote, temp)) {
            var message = delivered(instance.inbox(), recipient);

            assertAll(
                    () -> assertEquals(StoreResult.of(StoreOutcome.MALFORMED,
                                    "inbox: " + id + ": the file cannot be read as a message"),
                            instance.inbox().find(InboxQuery.of(broken))),
                    () -> assertEquals(List.of(message), value(instance.inbox().find(InboxQuery.of(recipient)))));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {SCRIPT, "javascript://%0aalert(1)", "javascript:alert('a b')", "../other"})
    @DisplayName("GDR-INBOX-2: a pushed file no send can write is returned by no query and stops no other message")
    void leavesOutAFileNoSendWrites(String link, @Remote LocalRemote remote) throws Exception {
        var recipient = pseudonym();
        var id = Ulid.next();
        commit(remote.repository(), branch(recipient), Map.of("inbox/" + recipient + "/" + id + ".yaml",
                fileNoSendWrites(link, null)), START);
        try (var instance = open(remote, temp)) {
            var inbox = instance.inbox();
            var delivered = inbox.deliver(delivery(pseudonym(), recipient, body()));

            var found = inbox.find(InboxQuery.of(recipient));
            var open = inbox.find(InboxQuery.of(recipient).withStatus(InboxQuery.Status.OPEN));
            var marked = inbox.markDone(caller(recipient), attestation(), id, "0".repeat(40));

            assertAll(
                    () -> assertTrue(delivered.isDelivered()),
                    () -> assertEquals(1, value(found).size(), "the delivered message alone"),
                    () -> assertNotEquals(id, value(found).getFirst().id()),
                    () -> assertEquals(found, open),
                    () -> assertEquals(StoreResult.of(StoreOutcome.MALFORMED,
                            "inbox: " + id + ": the file cannot be read as a message"), marked));
        }
    }

    /** The index tells such a file without its content, so it is neither a missing message nor a source left unread. */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @DisplayName("GDR-INBOX-2: a message file that is a symbolic link or larger than 16 MiB fails the search of its recipient only")
    void namesTheMessageThatIsNotHandedOver(boolean link, @Remote LocalRemote remote) throws Exception {
        var repository = remote.repository();
        var broken = pseudonym();
        var recipient = pseudonym();
        var id = Ulid.next();
        try (var inserter = repository.newObjectInserter()) {
            var blob = inserter.insert(Constants.OBJ_BLOB, link ? bytes("other") : new byte[16 * 1024 * 1024 + 1]);
            inserter.flush();
            var messages = MalformedObjects.rawModeTree(repository, id + ".yaml",
                    (link ? FileMode.SYMLINK : FileMode.REGULAR_FILE).getBits(), blob);
            var directory = MalformedObjects.rawModeTree(repository, broken, FileMode.TREE.getBits(), messages);
            var root = MalformedObjects.rawModeTree(repository, "inbox", FileMode.TREE.getBits(), directory);
            MalformedObjects.writeLooseRef(repository, branch(broken),
                    MalformedObjects.commit(repository, root, "fixture"));
        }
        try (var instance = open(remote, temp)) {
            var message = delivered(instance.inbox(), recipient);

            assertAll(
                    () -> assertEquals(StoreResult.of(StoreOutcome.MALFORMED,
                                    "inbox: " + id + ": the file cannot be read as a message"),
                            instance.inbox().find(InboxQuery.of(broken))),
                    () -> assertEquals(List.of(message), value(instance.inbox().find(InboxQuery.of(recipient)))));
        }
    }
}
