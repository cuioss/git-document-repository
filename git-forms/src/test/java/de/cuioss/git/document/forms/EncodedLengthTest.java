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
package de.cuioss.git.document.forms;

import static de.cuioss.git.document.forms.DocumentTransitionsTest.ATTESTATION;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.bytes;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.commit;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.defined;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.directory;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.document;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.seedMain;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.tip;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.value;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;


import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.forms.DocumentTransitions.Result;
import de.cuioss.git.document.forms.DocumentTransitionsTest.Fixture;
import de.cuioss.git.document.forms.DocumentTransitionsTest.TestSigning;
import de.cuioss.git.document.store.Caller;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A document or a part whose canonical YAML would be longer than the reader takes (GDR-FORMS-3), against a
 * {@code git-testing} local remote: a transition, a stage operation and an attached file read what the caller wrote,
 * add the data of the library and write the file in block style, which indents every item of a nested list by two
 * spaces per level. So a small file in flow style can stand for a text beyond the limit. Each call ends as the
 * passed-on {@link StoreOutcome#MALFORMED} naming the file, with nothing written, and never with an exception.
 * <p>
 * The file is some 40,000 characters long; written in block style it would have more than four million. The limit and
 * the details are the contract and kept as literals.
 */
@DisplayName("A file whose YAML would be too long (GDR-FORMS-3)")
class EncodedLengthTest {

    private static final Caller AUTHOR = TestPersons.caller("p-author");

    private static final FormsResult.Outcome MALFORMED = new FormsResult.PassedOn(StoreOutcome.MALFORMED);

    private static final String TOO_LONG = ": the YAML would be longer than 3145728 code points";

    /** One hundred nested lists around 20,000 items: 40 KB in flow style, above 4 million characters in block style. */
    private static final String NESTED = "[".repeat(100) + "1" + ", 1".repeat(19_999) + "]".repeat(100);

    @TempDir
    Path temp;

    private static String draftOf(DocumentKey key) {
        return value(StoreReferences.draft(TestPersons.pseudonymOf(AUTHOR), key));
    }

    private static String documentPath(DocumentKey key) {
        return directory(key) + DocumentLayout.DOCUMENT_FILE;
    }

    private static String responsePath(DocumentKey key) {
        return directory(key) + "parts/response.yaml";
    }

    private Fixture documents(LocalRemote remote) {
        var fixture = DocumentTransitionsTest.open(temp, remote,
                DocumentTransitionsTest.perDocumentDefinition(TestWorkflow.defaults()),
                new TestSigning(Integer.MAX_VALUE));
        value(fixture.writer().fetch());
        return fixture;
    }

    private Fixture stages(LocalRemote remote) {
        var fixture = DocumentTransitionsTest.open(temp, remote, StageOperationsTest.definition(false),
                new TestSigning(Integer.MAX_VALUE));
        value(fixture.writer().fetch());
        return fixture;
    }

    private static void assertTooLong(String path, Result result) {
        assertAll(
                () -> assertEquals(MALFORMED, result.outcome(), "a result, the passed-on MALFORMED"),
                () -> assertEquals(Optional.of(path + TOO_LONG), result.detail(),
                        "the file and the limit, nothing of the content"));
    }

    @Test
    @DisplayName("GDR-FORMS-3: a transition with a small document whose YAML would be too long is MALFORMED, and"
            + " nothing is written")
    void transitionWithADocumentTooLongToWrite(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        try (var fixture = documents(remote)) {

            var result = fixture.perform(AUTHOR, ATTESTATION, key, "submit", List.of(new GitTreeEdit.Put(
                    documentPath(key), bytes("title: A title\nowner: owner\nextra: " + NESTED + "\n"))));

            assertAll(
                    () -> assertTooLong(documentPath(key), result),
                    () -> assertNull(tip(fixture.bareClone(), draftOf(key)), "no draft"),
                    () -> assertNull(tip(remote.repository(), StoreReferences.target(key)), "no branch"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-3: a stage operation with an edit of its part whose YAML would be too long is MALFORMED,"
            + " and nothing is written")
    void stageOperationWithAPartTooLongToWrite(@Remote LocalRemote remote) {
        var key = document();
        var seeded = StageOperationsTest.seed(remote, key, StageOperationsTest.completed(Map.of("relevant", false)),
                null, Map.of("answer", "old"));
        try (var fixture = stages(remote)) {

            var result = fixture.transitions().complete(AUTHOR, ATTESTATION, key, "response",
                    DocumentTransitions.Change.of(List.of(new GitTreeEdit.Put(responsePath(key),
                            bytes("answer: new\nextra: " + NESTED + "\n"))), "Stage operation"));

            assertAll(
                    () -> assertTooLong(responsePath(key), result),
                    () -> assertNull(tip(fixture.bareClone(), draftOf(key)), "no draft"),
                    () -> assertEquals(seeded, tip(remote.repository(), StoreReferences.target(key)),
                            "the branch as it was"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-3: a stage operation on a part of the draft whose YAML would be too long is MALFORMED,"
            + " and the draft stays as it was")
    void stageOperationOnAHeldPartTooLongToWrite(@Remote LocalRemote remote) {
        var key = document();
        var seeded = StageOperationsTest.seed(remote, key, StageOperationsTest.completed(Map.of("relevant", false)),
                null, StageOperationsTest.completed(Map.of("answer", "old")));
        try (var fixture = stages(remote)) {
            value(fixture.writer().draft(AUTHOR, key, List.of(new GitTreeEdit.Put(responsePath(key),
                    bytes("answer: held\nextra: " + NESTED + "\n"))), "A part in flow style"));
            var drafted = tip(fixture.bareClone(), draftOf(key));

            var result = fixture.transitions().reopen(AUTHOR, ATTESTATION, key, "response",
                    DocumentTransitions.Change.of(List.of(), "Stage operation"));

            assertAll(
                    () -> assertTooLong(responsePath(key), result),
                    () -> assertEquals(drafted, tip(fixture.bareClone(), draftOf(key)), "the draft as it was"),
                    () -> assertEquals(seeded, tip(remote.repository(), StoreReferences.target(key)),
                            "the branch as it was"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-3: a file attached to a small document whose YAML would be too long is MALFORMED, and"
            + " nothing is written")
    void attachedFileToADocumentTooLongToWrite(@Remote LocalRemote remote) {
        var main = seedMain(remote);
        var key = document();
        var seeded = commit(remote.repository(), StoreReferences.target(key), Map.of(documentPath(key),
                bytes("title: A title\nowner: owner\nextra: " + NESTED + "\n")), main);
        var kind = AttachmentsTest.kind(null);
        var schema = DocumentTransitionsTest.schema();
        try (var fixture = DocumentTransitionsTest.open(temp, remote, defined(kind, schema,
                     TestWorkflow.defaults(), DocumentTransitionsTest.template()), (Long) null)) {
            value(fixture.writer().fetch());
            var attachments = new Attachments(fixture.writer(), kind, schema, TestWorkflow.defaults().units(), null);
            byte[] content = bytes("an offer");

            var result = attachments.attach(AUTHOR, key, "offer.txt", "text/plain", new ByteArrayInputStream(content),
                    content.length, "Attach the offer");

            assertAll(
                    () -> assertEquals(MALFORMED, result.outcome(), "a result, the passed-on MALFORMED"),
                    () -> assertEquals(documentPath(key) + TOO_LONG, result.detail(),
                            "the file and the limit, nothing of the content"),
                    () -> assertNull(tip(fixture.bareClone(), draftOf(key)), "no draft"),
                    () -> assertEquals(seeded, tip(remote.repository(), StoreReferences.target(key)),
                            "the branch as it was"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-3: a file detached from a small document whose YAML would be too long is MALFORMED, and"
            + " nothing is written")
    void detachedFileFromADocumentTooLongToWrite(@Remote LocalRemote remote) {
        var main = seedMain(remote);
        var key = document();
        var attachment = new Attachment("01MAY15CTKHDYARFJ7PWERXRWE", "offer.txt", "text/plain", 8);
        String directory = documentPath(key).substring(0, documentPath(key).length() - "document.yaml".length());
        var seeded = commit(remote.repository(), StoreReferences.target(key), Map.of(
                documentPath(key), bytes("title: A title\nowner: owner\nextra: " + NESTED + "\ngdr:\n  files:\n    "
                + attachment.id() + ":\n      name: offer.txt\n      media-type: text/plain\n      size: 8\n"),
                directory + "files/" + attachment.id() + ".txt", bytes("an offer")), main);
        var kind = AttachmentsTest.kind(null);
        var schema = DocumentTransitionsTest.schema();
        try (var fixture = DocumentTransitionsTest.open(temp, remote, defined(kind, schema,
                     TestWorkflow.defaults(), DocumentTransitionsTest.template()), (Long) null)) {
            value(fixture.writer().fetch());
            var attachments = new Attachments(fixture.writer(), kind, schema, TestWorkflow.defaults().units(), null);

            var result = attachments.detach(AUTHOR, key, attachment, "Remove the offer");

            assertAll(
                    () -> assertEquals(MALFORMED, result.outcome(), "a result, the passed-on MALFORMED"),
                    () -> assertEquals(documentPath(key) + TOO_LONG, result.detail(),
                            "the file and the limit, nothing of the content"),
                    () -> assertNull(tip(fixture.bareClone(), draftOf(key)), "no draft"),
                    () -> assertEquals(seeded, tip(remote.repository(), StoreReferences.target(key)),
                            "the branch as it was"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-3: a save whose merge with the branch would be too long is MALFORMED, and the branch"
            + " stays as it was")
    void mergeTooLongToWrite(@Remote LocalRemote remote) {
        var main = seedMain(remote);
        var key = document();
        var first = commit(remote.repository(), StoreReferences.target(key), Map.of(documentPath(key),
                bytes("title: A title\nowner: owner\n")), main);
        try (var fixture = documents(remote)) {
            value(fixture.writer().draft(AUTHOR, key, List.of(new GitTreeEdit.Put(documentPath(key),
                    bytes("title: A title\nowner: owner\nstate: " + "b".repeat(1_600_000) + "\n"))), "A long text"));
            var onBranch = commit(remote.repository(), StoreReferences.target(key), Map.of(documentPath(key),
                    bytes("title: " + "a".repeat(1_600_000) + "\nowner: owner\n")), first);
            value(fixture.writer().fetch());

            var result = fixture.perform(AUTHOR, ATTESTATION, key, "submit", List.of());

            assertAll(
                    () -> assertTooLong(documentPath(key), result),
                    () -> assertEquals(onBranch, tip(remote.repository(), StoreReferences.target(key)),
                            "the branch as it was"),
                    () -> assertTrue(result.detail().orElseThrow().length() < 200, "the detail holds no content"));
        }
    }
}
