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
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Optional;


import de.cuioss.git.document.messaging.MessageBody;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.TypedLink;
import de.cuioss.git.document.store.TypedLink.DocumentLink;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** The file of a message, whose keys and order are a contract with every stored message (GDR-INBOX-1). */
@EnableGeneratorController
@DisplayName("The message file (GDR-INBOX-1)")
class MessageFileTest {

    private static final String ID = "01JE0000000000000000000000";

    private static final DocumentKey KEY = new DocumentKey(Inbox.COLLECTION, "p-ada/" + ID);

    private static final String FILE = """
            subject: Please review
            text: "First line\\nSecond line\\n"
            sender: p-ben
            document: register/note/01JD0000000000000000000000/section/2
            link: "https://app.example/register/note/1"
            received: "2026-12-01T08:00:00Z"
            done: "2026-12-02T08:00:00.500Z"
            """;

    @Test
    @DisplayName("GDR-INBOX-1: the format of the file")
    void isStable() {
        var message = new InboxMessage("p-ada", ID, MessageFile.blobId(bytes(FILE)), "p-ben",
                new MessageBody("Please review", "First line\nSecond line\n",
                        new DocumentLink("register", "note", "01JD0000000000000000000000",
                                List.of(new TypedLink.Part("section", "2")))),
                URI.create("https://app.example/register/note/1"), START, Instant.parse("2026-12-02T08:00:00.500Z"));

        assertAll(
                () -> assertEquals(Optional.of(message), MessageFile.decode(KEY, bytes(FILE))),
                () -> assertEquals(Optional.of(message), MessageFile.decode(KEY, MessageFile.encode(message)).map(
                        read -> new InboxMessage(read.recipient(), read.id(), message.blobId(), read.sender(),
                                read.body(), read.link(), read.received(), read.done()))),
                () -> assertEquals(FILE, new String(MessageFile.encode(message), StandardCharsets.UTF_8)),
                () -> assertEquals("inbox/p-ada/" + ID + ".yaml", MessageFile.path(KEY)));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            subject: Please review      | subject: 7
            sender: p-ben               | other: p-ben
            2026-12-01T08:00:00Z        | yesterday
            2026-12-02T08:00:00.500Z    | tomorrow
            document: register/note     | document: register:note
            /section/2                  | /section
            document: register/note/01JD0000000000000000000000/section/2 | document: 7
            document: register/note/01JD0000000000000000000000/section/2 | document: catalogs/team/payments
            document:                   | documents:
            text: "First                | text: ["First
            """, quoteCharacter = '`')
    @DisplayName("GDR-INBOX-1: a file with a key that is missing or malformed is no message")
    void refusesAMalformedFile(String text, String replacement) {
        var changed = FILE.replace(text, replacement);

        assertAll(
                () -> assertNotEquals(FILE, changed, "the test changes the file"),
                () -> assertEquals(MessageFile.Held.UNREADABLE, MessageFile.read(KEY, bytes(changed))));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            https://app.example/register/note/1 | javascript:alert(1)
            https://app.example/register/note/1 | JavaScript:alert(1)
            https://app.example/register/note/1 | javascript://%0aalert(1)
            https://app.example/register/note/1 | javascript:alert('a b')
            https://app.example/register/note/1 | data:text/html,a
            https://app.example/register/note/1 | vbscript:/a
            https://app.example/register/note/1 | ``
            https://app.example/register/note/1 | ../other
            https://app.example/register/note/1 | mailto:ada@app.example
            https://app.example/register/note/1 | https:/app.example/register/note/1
            https://app.example/register/note/1 | https://user@app.example/register/note/1
            subject: Please review              | subject: "Please\\nreview"
            https://app.example/register/note/1 | a b
            subject: Please review              | subject: " "
            sender: p-ben                       | sender: ""
            sender: p-ben                       | sender: p ben
            sender: p-ben                       | sender: "p-ben\\nx"
            """, quoteCharacter = '`')
    @DisplayName("GDR-INBOX-1: a file whose sender, subject or link no send can write is no message")
    void refusesWhatNoSendWrites(String text, String replacement) {
        var changed = FILE.replace(text, replacement);

        assertAll(
                () -> assertNotEquals(FILE, changed, "the test changes the file"),
                () -> assertEquals(MessageFile.Held.FOREIGN, MessageFile.read(KEY, bytes(changed))));
    }

    @Test
    @DisplayName("GDR-INBOX-1: a message at the bound is read back, also when every character is escaped, one above is not")
    void bindsTheLengthOfAMessage() {
        // the codec writes a control character as an escape sequence of four characters
        var text = "\u0001".repeat(MessageFile.MAX_LENGTH - 1);
        var link = URI.create("https://app.example/"
                + "a".repeat(MessageFile.MAX_LENGTH - "https://app.example/".length()));
        var fragment = new DocumentLink("register", "note", "1",
                List.of(new TypedLink.Part("p", "x".repeat(MessageFile.MAX_LENGTH - "register/note/1/p/".length()))));
        var longer = new DocumentLink("register", "note", "1",
                List.of(new TypedLink.Part("p", "x".repeat(MessageFile.MAX_LENGTH))));
        var bound = new InboxMessage("p-ada", ID, "", "p-ben", new MessageBody("a", text, fragment), link, START, START);
        var above = new InboxMessage("p-ada", ID, "", "p-ben", new MessageBody("ab", text, fragment), link, START,
                START);

        assertAll(
                () -> assertEquals(bound.body(), MessageFile.decode(KEY, MessageFile.encode(bound)).orElseThrow().body()),
                () -> assertTrue(MessageFile.isWithinBound(bound.body(), link)),
                () -> assertFalse(MessageFile.isWithinBound(above.body(), link)),
                () -> assertFalse(MessageFile.isWithinBound(new MessageBody("a", "", longer), link),
                        "a link text above the bound"),
                () -> assertFalse(MessageFile.isWithinBound(body(), URI.create("a" + link))),
                () -> assertEquals(Optional.empty(), MessageFile.decode(KEY, MessageFile.encode(above))),
                () -> assertEquals(MessageFile.Held.FOREIGN, MessageFile.read(KEY, bytes(FILE.replace("p-ben",
                        "p".repeat(MessageFile.MAX_LENGTH + 1)))), "a sender above the bound"));
    }

    @Test
    @DisplayName("GDR-INBOX-1: a subject or a text with an unpaired surrogate cannot be written")
    void knowsWhatItCannotWrite() {
        var link = document();
        assertAll(
                () -> assertTrue(MessageFile.isWritable(new MessageBody("\uD83D\uDE00", "", link)), "a pair"),
                () -> assertFalse(MessageFile.isWritable(new MessageBody("\uD83D", "", link))),
                () -> assertFalse(MessageFile.isWritable(new MessageBody("a", "\uDE00", link))));
    }
}
