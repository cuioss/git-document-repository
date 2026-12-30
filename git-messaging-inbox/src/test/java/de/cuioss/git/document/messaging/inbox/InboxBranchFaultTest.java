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

import static de.cuioss.git.document.messaging.inbox.InboxFixtures.START;
import static de.cuioss.git.document.messaging.inbox.InboxFixtures.attestation;
import static de.cuioss.git.document.messaging.inbox.InboxFixtures.branch;
import static de.cuioss.git.document.messaging.inbox.InboxFixtures.bytes;
import static de.cuioss.git.document.messaging.inbox.InboxFixtures.caller;
import static de.cuioss.git.document.messaging.inbox.InboxFixtures.commit;
import static de.cuioss.git.document.messaging.inbox.InboxFixtures.delivered;
import static de.cuioss.git.document.messaging.inbox.InboxFixtures.open;
import static de.cuioss.git.document.messaging.inbox.InboxFixtures.openAt;
import static de.cuioss.git.document.messaging.inbox.InboxFixtures.pseudonym;
import static de.cuioss.git.document.messaging.inbox.InboxFixtures.value;
import static de.cuioss.git.document.messaging.inbox.InboxFixtures.word;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.StoreWriter;
import de.cuioss.git.document.store.Ulid;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A call of the inbox ends only at the fault of a branch it uses, and an inbox the clone lacks because the store could
 * not check it is told, never answered as an inbox without messages (GDR-STORE-26, GDR-INBOX-8), through {@link Inbox}
 * over a writer against a {@code git-testing} local remote.
 * <p>
 * The fault is a fetched reference whose file is no reference, which the next fetch of the store finds and an open
 * takes its branch out of the clone for; an operator repairs it by removing the file. Pseudonyms, names and contents
 * are generated; the outcomes and details are the specified vocabulary.
 */
@EnableGeneratorController
@EnableTestLogger
@DisplayName("Inbox: a fault ends the calls that use its branch, and a missing inbox is told")
class InboxBranchFaultTest {

    private static final StoreResult.Outcome FAILED = new StoreResult.PassedOn(GitOutcome.FAILED);

    @TempDir
    Path temp;

    /** Makes the fetched reference of a branch of a clone a file that is no reference. */
    private static Path damage(Path gitDir, String branch) throws IOException {
        Path file = gitDir.resolve("refs/fetched/heads").resolve(branch.substring("refs/heads/".length()));
        Files.createDirectories(file.getParent());
        Files.writeString(file, "");
        return file;
    }

    private static Path damage(StoreWriter writer, String branch) throws IOException {
        return damage(writer.repository().getDirectory().toPath(), branch);
    }

    /** A branch of a remote that is no inbox and holds one file. */
    private static String otherBranch(LocalRemote remote) throws IOException {
        String other = "refs/heads/x" + word();
        commit(remote.repository(), other, Map.of(word(), bytes(word())), START);
        return other;
    }

    private static void assertFailedNaming(String branch, StoreResult<?> result, String call) {
        assertAll(call,
                () -> assertEquals(FAILED, result.outcome(), () -> "ends at the fault: " + result),
                () -> assertTrue(String.valueOf(result.detail()).startsWith(branch + ": "),
                        () -> "naming the branch: " + result.detail()));
    }

    /**
     * Without the fetch for named branches every call below ended as the fetch of the writer did, at the fault of the
     * branch that is no inbox.
     */
    @Test
    @DisplayName("GDR-STORE-26: the fault of a branch that is no inbox ends no call of the inbox")
    void faultOfAnotherBranchEndsNoCall(@Remote LocalRemote old, @Remote LocalRemote rotated) throws Exception {
        var other = otherBranch(old);
        var otherOfTarget = otherBranch(rotated);
        var recipient = pseudonym();
        var erased = pseudonym();
        var operator = pseudonym();

        try (var from = open(old, temp); var to = open(rotated, temp)) {
            var message = delivered(from.inbox(), recipient);
            delivered(from.inbox(), erased);
            damage(from.writer(), other);
            damage(to.writer(), otherOfTarget);

            var fetched = from.writer().fetch();
            var fetchedByTarget = to.writer().fetch();
            var done = from.inbox().markDone(caller(recipient), attestation(), Ulid.next(), message.blobId());
            var carried = from.inbox().carryOpen(caller(operator), attestation(), to.writer());
            var carriedAgain = from.inbox().carryOpen(caller(operator), attestation(), to.writer());
            var expired = from.inbox().expire(caller(operator), attestation(), START);
            var removed = from.inbox().erase(caller(operator), attestation(), erased);

            assertAll(
                    () -> assertFailedNaming(other, fetched, "the control: the fetch of every branch"),
                    () -> assertFailedNaming(otherOfTarget, fetchedByTarget, "the control: that of the target"),
                    () -> assertEquals(new StoreResult<>(new StoreResult.PassedOn(GitOutcome.NOT_FOUND), null,
                            Inbox.NO_MESSAGE), done, "a message the fetched inbox does not hold is not found"),
                    () -> assertEquals(StoreResult.ok(2), carried, "the open messages are carried"),
                    () -> assertEquals(StoreResult.ok(0), carriedAgain, "and a second call finds them carried"),
                    () -> assertEquals(StoreResult.ok(0), expired, "the expiry runs"),
                    () -> assertEquals(StoreResult.ok(1), removed, "and an inbox is erased"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-26: the fault of an inbox ends every call that uses it, naming it, and no other")
    void faultOfAnInboxEndsTheCallsThatUseIt(@Remote LocalRemote old, @Remote LocalRemote rotated)
            throws Exception {
        var recipient = pseudonym();
        var untouched = pseudonym();
        var operator = pseudonym();
        var faulty = branch(recipient);

        try (var from = open(old, temp); var to = open(rotated, temp)) {
            var message = delivered(from.inbox(), recipient);
            delivered(from.inbox(), untouched);
            value(from.inbox().carryOpen(caller(operator), attestation(), to.writer()));
            var inTarget = damage(to.writer(), faulty);

            var intoFaultyTarget = from.inbox().carryOpen(caller(operator), attestation(), to.writer());
            Files.delete(inTarget);
            damage(from.writer(), faulty);
            var done = from.inbox().markDone(caller(recipient), attestation(), Ulid.next(), message.blobId());
            var carried = from.inbox().carryOpen(caller(operator), attestation(), to.writer());
            var expired = from.inbox().expire(caller(operator), attestation(), START);
            var removed = from.inbox().erase(caller(operator), attestation(), recipient);
            var removedBeside = from.inbox().erase(caller(operator), attestation(), untouched);

            assertAll(
                    () -> assertFailedNaming(faulty, intoFaultyTarget, "a carry into a target with a faulty inbox"),
                    () -> assertFailedNaming(faulty, done, "a mark of a message the inbox does not hold yet"),
                    () -> assertFailedNaming(faulty, carried, "a carry, which reads every inbox"),
                    () -> assertFailedNaming(faulty, expired, "an expiry, which reads every inbox"),
                    () -> assertFailedNaming(faulty, removed, "the erasure of that inbox"),
                    () -> assertEquals(StoreResult.ok(1), removedBeside,
                            "the erasure of another inbox, which uses its own alone"));
        }
    }

    /**
     * Without the list of the branches an open took out, the reopened instance answers the recipient as one without
     * messages: {@code find} an empty list, {@code erase} zero removed files.
     */
    @Test
    @DisplayName("GDR-STORE-26: an inbox an open took out is told by every call and returns with one fetch")
    void inboxTakenOutIsToldAndReturns(@Remote LocalRemote remote, @Remote LocalRemote rotated) throws Exception {
        var gitDir = temp.resolve(word() + ".git");
        var signing = new InboxFixtures.Signing();
        var persons = new InboxFixtures.Persons();
        var clock = new InboxFixtures.TestClock();
        var recipient = pseudonym();
        var beside = pseudonym();
        var operator = pseudonym();
        var out = branch(recipient);
        InboxMessage message;
        InboxMessage other;
        try (var first = openAt(remote, gitDir, signing, persons, clock)) {
            message = delivered(first.inbox(), recipient);
            other = delivered(first.inbox(), beside);
        }
        var damaged = damage(gitDir, out);

        try (var instance = openAt(remote, gitDir, signing, persons, clock); var to = open(rotated, temp)) {
            var takenOut = instance.writer().takenOut();
            var found = instance.inbox().find(InboxQuery.of(recipient));
            var foundBeside = instance.inbox().find(InboxQuery.of(beside));
            var done = instance.inbox().markDone(caller(recipient), attestation(), message.id(), message.blobId());
            var carried = instance.inbox().carryOpen(caller(operator), attestation(), to.writer());
            var expired = instance.inbox().expire(caller(operator), attestation(), START);
            var removed = instance.inbox().erase(caller(operator), attestation(), recipient);

            Files.delete(damaged);
            var fetched = instance.writer().fetch();

            assertAll(
                    () -> assertEquals(List.of(out), takenOut, "the open tells the inbox it took out"),
                    () -> assertEquals(StoreResult.of(StoreOutcome.UNAVAILABLE, Inbox.STALE), found,
                            "a search of its recipient is not answered as one without messages"),
                    () -> assertEquals(StoreResult.of(StoreOutcome.UNAVAILABLE, Inbox.STALE), foundBeside,
                            "nor is one of another recipient answered from an index that lacks a branch"),
                    () -> assertFailedNaming(out, done, "a mark of a message of the inbox"),
                    () -> assertFailedNaming(out, carried, "a carry, which reads every inbox"),
                    () -> assertFailedNaming(out, expired, "an expiry, which reads every inbox"),
                    () -> assertFailedNaming(out, removed, "the erasure of the inbox, which removes nothing"),
                    () -> assertTrue(fetched.isOk(), () -> "the fetch after the repair succeeds: " + fetched.detail()),
                    () -> assertEquals(List.of(), instance.writer().takenOut(), "and the inbox is no longer out"),
                    () -> assertEquals(List.of(message), value(instance.inbox().find(InboxQuery.of(recipient))),
                            "its messages are found without a new open"),
                    () -> assertEquals(List.of(other), value(instance.inbox().find(InboxQuery.of(beside))),
                            "as are those of the other recipient"));
        }
    }
}
