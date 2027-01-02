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
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.store.Caller;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.Ulid;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.MalformedObjects;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/** GDR-INBOX-8: a rotated {@code persons} repository starts with the open messages alone, one signed root commit each. */
@EnableGeneratorController
@EnableTestLogger(rootLevel = TestLogLevel.DEBUG)
@DisplayName("Rotation (GDR-INBOX-8)")
class InboxRotationTest {

    @TempDir
    Path temp;

    @Test
    @DisplayName("GDR-INBOX-8: the new repository holds each open message in one signed root commit and no done one")
    void carriesTheOpenMessages(@Remote LocalRemote old, @Remote LocalRemote rotated) throws Exception {
        var first = pseudonym();
        var second = pseudonym();
        var finished = pseudonym();
        var operator = pseudonym();
        try (var from = open(old, temp);var to = open(rotated, temp)) {
            var open = List.of(delivered(from.inbox(), first), delivered(from.inbox(), first));
            done(from.inbox(), delivered(from.inbox(), first));
            var other = delivered(from.inbox(), second);
            done(from.inbox(), delivered(from.inbox(), finished));

            var carried = from.inbox().carryOpen(caller(operator), attestation(), to.writer());
            var again = from.inbox().carryOpen(caller(operator), attestation(), to.writer());

            var root = parse(rotated.repository(), branch(first));
            assertAll(
                    () -> assertEquals(StoreResult.ok(3), carried),
                    () -> assertEquals(StoreResult.ok(0), again, "a branch of the new repository is left as it is"),
                    () -> assertEquals(Set.of(branch(first), branch(second)),
                            Set.copyOf(references(rotated.repository(), "refs/heads/")),
                            "an inbox without an open message is not carried"),
                    () -> assertEquals(Set.copyOf(open),
                            Set.copyOf(value(to.inbox().find(InboxQuery.of(first)))), "content, ids and instants stay"),
                    () -> assertEquals(List.of(other), value(to.inbox().find(InboxQuery.of(second)))),
                    () -> assertEquals(0, root.getParentCount()),
                    () -> assertNotNull(root.getRawGpgSignature()),
                    () -> assertEquals(operator, root.getAuthorIdent().getName()));
            LogAsserts.assertLogMessagePresent(TestLogLevel.INFO,
                    GitMessagingInboxLogMessages.INFO.CARRIED.format(3, 2));
        }
    }

    @Test
    @DisplayName("GDR-INBOX-8: a call that failed is repeated until every inbox is carried")
    void isRepeatable(@Remote LocalRemote old, @Remote LocalRemote rotated) {
        try (var from = open(old, temp);var to = open(rotated, temp)) {
            var recipient = pseudonym();
            var message = delivered(from.inbox(), recipient);
            to.signing().refuse(true);
            var failed = from.inbox().carryOpen(caller(pseudonym()), attestation(), to.writer());
            to.signing().refuse(false);

            var carried = from.inbox().carryOpen(caller(pseudonym()), attestation(), to.writer());

            assertAll(
                    () -> assertEquals(StoreOutcome.REFUSED, failed.outcome()),
                    () -> assertEquals(StoreResult.ok(1), carried),
                    () -> assertEquals(List.of(message), value(to.inbox().find(InboxQuery.of(recipient)))));
        }
    }

    @Test
    @DisplayName("GDR-INBOX-8: a file no send can write is not carried and stops no open message")
    void leavesBehindAFileNoSendWrites(@Remote LocalRemote old, @Remote LocalRemote rotated) throws Exception {
        var recipient = pseudonym();
        commit(old.repository(), branch(recipient), Map.of("inbox/" + recipient + "/" + Ulid.next() + ".yaml",
                fileNoSendWrites(SCRIPT, null)), START);
        try (var from = open(old, temp);var to = open(rotated, temp)) {
            var message = delivered(from.inbox(), recipient);

            var carried = from.inbox().carryOpen(caller(pseudonym()), attestation(), to.writer());

            assertAll(
                    () -> assertEquals(StoreResult.ok(1), carried),
                    () -> assertEquals(Set.of("inbox/" + recipient + "/" + message.id() + ".yaml"),
                            files(rotated.repository(), branch(recipient)).keySet()),
                    () -> assertEquals(List.of(message), value(to.inbox().find(InboxQuery.of(recipient)))));
        }
    }

    @Test
    @DisplayName("GDR-INBOX-8: a file that is no message, the same repository and a closed inbox carry nothing")
    void refusesBeforeWriting(@Remote LocalRemote old, @Remote LocalRemote rotated) throws Exception {
        var recipient = pseudonym();
        var id = Ulid.next();
        commit(old.repository(), branch(recipient), Map.of("inbox/" + recipient + "/" + id + ".yaml",
                bytes(word())), START);
        try (var from = open(old, temp);var to = open(rotated, temp)) {
            delivered(from.inbox(), pseudonym());
            var stranger = Caller.of(AUTHORITY, word());

            var unreadable = from.inbox().carryOpen(caller(pseudonym()), attestation(), to.writer());
            var same = from.inbox().carryOpen(caller(pseudonym()), attestation(), from.writer());
            var unknown = to.inbox().carryOpen(stranger, attestation(), from.writer());
            from.inbox().close();
            var closed = from.inbox().carryOpen(caller(pseudonym()), attestation(), to.writer());

            assertAll(
                    () -> assertEquals(StoreResult.of(StoreOutcome.MALFORMED,
                            "inbox: " + id + ": the file cannot be read as a message"), unreadable),
                    () -> assertEquals(StoreResult.of(StoreOutcome.MALFORMED,
                            "target: the repository of this inbox"), same),
                    () -> assertEquals(StoreOutcome.REFUSED, unknown.outcome()),
                    () -> assertEquals(StoreResult.of(StoreOutcome.UNAVAILABLE, "inbox: the index is stale"), closed),
                    () -> assertEquals(List.of(), references(rotated.repository(), "refs/heads/")));
        }
    }

    @Test
    @DisplayName("GDR-INBOX-8: while the store holds an inbox back, nothing is carried")
    void refusesAHeldInbox(@Remote LocalRemote old, @Remote LocalRemote rotated) throws Exception {
        try (var other = open(old, temp);var to = open(rotated, temp)) {
            delivered(other.inbox(), pseudonym());
            try (var from = openHolding(old, temp, other.signing())) {
                delivered(from.inbox(), pseudonym());

                var refused = from.inbox().carryOpen(caller(pseudonym()), attestation(), to.writer());

                assertAll(
                        () -> assertEquals(
                                StoreResult.of(StoreOutcome.REFUSED, "inbox: the store holds a branch back"), refused),
                        () -> assertEquals(List.of(), references(rotated.repository(), "refs/heads/")));
            }
        }
    }

    /** What the application wrote to the old repository between two calls of a rotation it did not stop its writes for. */
    static Stream<Named<BiConsumer<Inbox, InboxMessage>>> writesBetweenTwoCalls() {
        return Stream.of(
                Named.of("a further message", (inbox, carried) -> delivered(inbox, carried.recipient())),
                Named.of("a message done", InboxFixtures::done),
                Named.of("an erasure", (inbox, carried) -> value(inbox.erase(caller(pseudonym()), attestation(),
                        carried.recipient()))));
    }

    @ParameterizedTest
    @MethodSource("writesBetweenTwoCalls")
    @DisplayName("GDR-INBOX-8: a rotation resumed after a write to the old repository is refused, naming no recipient")
    void refusesAResumeAfterAWrite(BiConsumer<Inbox, InboxMessage> write, @Remote LocalRemote old,
            @Remote LocalRemote rotated) throws Exception {
        try (var from = open(old, temp);var to = open(rotated, temp)) {
            var recipient = pseudonym();
            var carried = delivered(from.inbox(), recipient);
            var first = from.inbox().carryOpen(caller(pseudonym()), attestation(), to.writer());
            write.accept(from.inbox(), carried);

            var resumed = from.inbox().carryOpen(caller(pseudonym()), attestation(), to.writer());

            var kept = files(rotated.repository(), branch(recipient)).keySet();
            assertAll(
                    () -> assertEquals(StoreResult.ok(1), first),
                    () -> assertEquals(StoreResult.of(StoreOutcome.REFUSED,
                            "target: an inbox holds other messages than the open ones of this repository"), resumed),
                    () -> assertEquals(Set.of(path(carried)), kept, "the new repository is left as it is"));
        }
    }

    @Test
    @DisplayName("GDR-INBOX-8: a resumed rotation is refused before it writes the inbox of another recipient")
    void writesNothingWhenAnInboxDiffers(@Remote LocalRemote old, @Remote LocalRemote rotated) {
        try (var from = open(old, temp);var to = open(rotated, temp)) {
            var carried = delivered(from.inbox(), pseudonym());
            var first = from.inbox().carryOpen(caller(pseudonym()), attestation(), to.writer());
            delivered(from.inbox(), carried.recipient());
            delivered(from.inbox(), pseudonym());

            var resumed = from.inbox().carryOpen(caller(pseudonym()), attestation(), to.writer());

            assertAll(
                    () -> assertEquals(StoreResult.ok(1), first),
                    () -> assertEquals(StoreResult.of(StoreOutcome.REFUSED,
                            "target: an inbox holds other messages than the open ones of this repository"), resumed),
                    () -> assertEquals(List.of(branch(carried.recipient())),
                            references(rotated.repository(), "refs/heads/"), "no inbox is written beside the differing one"));
        }
    }

    static List<Named<UnaryOperator<String>>> spellingsOfOneRemote() {
        return List.of(
                Named.of("as the first writer registered it", UnaryOperator.identity()),
                Named.of("as a path", InboxRotationTest::localPath),
                Named.of("with a trailing separator", remote -> remote + "/"),
                Named.of("in another case of its scheme", remote -> remote.replace("file:", "FILE:")));
    }

    private static String localPath(String remote) {
        return remote.startsWith("file://") ? remote.substring("file://".length()) : remote;
    }

    @ParameterizedTest
    @MethodSource("spellingsOfOneRemote")
    @DisplayName("GDR-INBOX-8: a second writer over the remote of the inbox is no target, however its remote is spelled")
    void refusesASecondWriterOverTheSameRemote(UnaryOperator<String> spelling, @Remote LocalRemote old) {
        try (var from = open(old, temp);var second = open(old, temp)) {
            var recipient = pseudonym();
            var message = delivered(from.inbox(), recipient);
            // the clone of a writer registered with another spelling of the same remote
            var spelled = spelling.apply(old.uri().toString());
            second.writer().repository().getConfig().setString("remote", "origin", "url", spelled);

            var same = from.inbox().carryOpen(caller(pseudonym()), attestation(), second.writer());

            assertAll(
                    () -> assertEquals(StoreResult.of(StoreOutcome.MALFORMED,
                            "target: the repository of this inbox"), same),
                    () -> assertEquals(Set.of(path(message)), files(old.repository(), branch(recipient)).keySet()));
        }
    }

    @Test
    @DisplayName("GDR-INBOX-8: while the store of the new repository holds an inbox back, nothing is carried")
    void refusesAHeldInboxOfTheTarget(@Remote LocalRemote old, @Remote LocalRemote rotated) throws Exception {
        try (var from = open(old, temp);var other = open(rotated, temp)) {
            delivered(other.inbox(), pseudonym());
            var recipient = pseudonym();
            delivered(from.inbox(), recipient);
            try (var to = openHolding(rotated, temp, other.signing())) {

                var refused = from.inbox().carryOpen(caller(pseudonym()), attestation(), to.writer());

                assertAll(
                        () -> assertEquals(
                                StoreResult.of(StoreOutcome.REFUSED, "target: the store holds a branch back"), refused),
                        () -> assertEquals(List.of(), references(rotated.repository(), branch(recipient))));
            }
        }
    }

    @Test
    @DisplayName("GDR-INBOX-8: an inbox of the new repository whose reference file is no reference fails the call, not"
            + " taken for an inbox that was not carried")
    void failsForAnInboxOfTheTargetThatIsNoReference(@Remote LocalRemote old, @Remote LocalRemote rotated)
            throws Exception {
        try (var from = open(old, temp);var to = open(rotated, temp)) {
            var recipient = pseudonym();
            var message = delivered(from.inbox(), recipient);
            var open = Map.of(recipient, List.of(message));
            var first = from.inbox().carryOpen(caller(pseudonym()), attestation(), to.writer());
            var clone = to.writer().repository();
            Path file = clone.getDirectory().toPath().resolve(branch(recipient));
            boolean loose = Files.isRegularFile(file);
            var listed = OpenMessages.carried(clone, open);
            // an empty reference file, as a crash or a full disk leaves it: JGit lists it as no reference
            Files.writeString(file, "");

            var compared = OpenMessages.carried(clone, open);
            var resumed = from.inbox().carryOpen(caller(pseudonym()), attestation(), to.writer());

            var kept = files(rotated.repository(), branch(recipient)).keySet();
            assertAll(
                    () -> assertTrue(loose, "the branch of the inbox is a loose reference of the clone"),
                    () -> assertEquals(StoreResult.ok(1), first),
                    () -> assertEquals(StoreResult.ok(Set.of(recipient)), listed,
                            "the carried inbox while its branch is listed"),
                    () -> assertEquals(new StoreResult<Set<String>>(new StoreResult.PassedOn(GitOutcome.FAILED), null,
                            "inbox: ReferenceListingException"), compared, "the comparison names the class only"),
                    () -> assertEquals(new StoreResult<Integer>(new StoreResult.PassedOn(GitOutcome.FAILED), null,
                                    branch(recipient) + ": hold: ReferenceListingException"), resumed,
                            "the fetch of the target ends the call"),
                    () -> assertEquals(Set.of(path(message)), kept, "the new repository is left as it is"));
        }
    }

    @Test
    @DisplayName("GDR-INBOX-8: an inbox of this repository whose reference file is no reference fails the call, its"
            + " open message not left behind")
    void failsForAnInboxThatIsNoReference(@Remote LocalRemote old, @Remote LocalRemote rotated) throws Exception {
        try (var from = open(old, temp);var to = open(rotated, temp)) {
            var recipient = pseudonym();
            var message = delivered(from.inbox(), recipient);
            var clone = from.writer().repository();
            String tip = parse(clone, branch(recipient)).name();
            Path file = clone.getDirectory().toPath().resolve(branch(recipient));
            boolean loose = Files.isRegularFile(file);
            // an empty reference file, as a crash or a full disk leaves it: JGit lists it as no reference
            Files.writeString(file, "");

            var failed = from.inbox().carryOpen(caller(pseudonym()), attestation(), to.writer());
            var written = references(rotated.repository(), "refs/heads/");
            Files.writeString(file, tip + "\n");
            var carried = from.inbox().carryOpen(caller(pseudonym()), attestation(), to.writer());

            assertAll(
                    () -> assertTrue(loose, "the branch of the inbox is a loose reference of the clone"),
                    () -> assertEquals(new StoreResult<Integer>(new StoreResult.PassedOn(GitOutcome.FAILED), null,
                                    branch(recipient) + ": hold: ReferenceListingException"), failed,
                            "the fetch of this repository ends the call"),
                    () -> assertEquals(List.of(), written, "nothing is carried without the inbox"),
                    () -> assertEquals(StoreResult.ok(1), carried,
                            "the open message is carried once the reference file holds the id again"),
                    () -> assertEquals(List.of(message), value(to.inbox().find(InboxQuery.of(recipient)))));
        }
    }

    @Test
    @DisplayName("GDR-INBOX-8: an inbox of the new repository that cannot be read is passed on, naming no recipient")
    void passesOnAnUnreadableInboxOfTheTarget(@Remote LocalRemote rotated) throws Exception {
        // a remote refuses such a tree and a fetch removes a branch the remote lacks, so the comparison reads the
        // repository itself, as it reads a damaged clone
        var clone = rotated.repository();
        var tree = MalformedObjects.truncatedTree(clone, word(), MalformedObjects.TreeCut.IN_NAME);
        MalformedObjects.writeLooseRef(clone, branch(pseudonym()), MalformedObjects.commit(clone, tree, word()));

        var failed = OpenMessages.carried(clone, Map.of());

        assertEquals(new StoreResult<Set<String>>(new StoreResult.PassedOn(GitOutcome.FAILED), null,
                "target: an inbox cannot be read"), failed);
    }
}
