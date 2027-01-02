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
import static de.cuioss.git.document.forms.DocumentTransitionsTest.COLLECTION;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.bytes;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.commit;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.data;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.defined;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.directory;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.document;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.files;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.schema;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.seedMain;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.template;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.tip;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.value;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicInteger;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.forms.DocumentTransitions.Result;
import de.cuioss.git.document.forms.DocumentTransitionsTest.Fixture;
import de.cuioss.git.document.store.Caller;
import de.cuioss.git.document.store.DocumentCollection;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.Ulid;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.eclipse.jgit.lib.ObjectId;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * The attached files of a document (GDR-FORMS-3): {@link Attachments#attach} streams the content into the draft under
 * {@code files/<ulid>.<ext>} and writes the entry under {@code gdr.files} in the same draft commit,
 * {@link Attachments#detach} removes both, {@link Attachments#open} reads the content as a stream; the limit of the
 * store, which a kind lowers and never raises, is checked before a byte is read; a draft write the call overtook is
 * kept; a concurrent change of the same file is a conflict of the save.
 * <p>
 * Display names, media types and the texts of the refusals are the contract and kept as literals.
 */
@EnableGeneratorController
@DisplayName("Attachments (GDR-FORMS-3)")
class AttachmentsTest {

    private static final Caller AUTHOR = TestPersons.caller("p-author");

    private static final byte[] CONTENT = "%PDF-1.7 an offer".getBytes(StandardCharsets.UTF_8);

    private static final String PDF = "application/pdf";

    private static final FormsResult.Outcome REFUSED_BY_POLICY =
            new FormsResult.PassedOn(new StoreResult.PassedOn(GitOutcome.REFUSED_BY_POLICY));

    @TempDir
    Path temp;

    static Kind kind(@Nullable Long attachmentsMaxSize) {
        return new Kind("item", "register", COLLECTION, "schemas/item.schema.json", "templates/item.adoc.tpl",
                "workflows/approval.cwf", null, null, attachmentsMaxSize, "");
    }

    private Fixture open(LocalRemote remote, @Nullable Long kindLimit, @Nullable Long storeLimit) {
        return DocumentTransitionsTest.open(temp, remote,
                defined(kind(kindLimit), schema(), TestWorkflow.defaults(), template()), storeLimit);
    }

    private Fixture open(LocalRemote remote) {
        return open(remote, null, null);
    }

    private static Attachments attachments(Fixture fixture) {
        return new Attachments(fixture.writer(), kind(null), schema(), TestWorkflow.defaults().units(), null);
    }

    private static InputStream stream(byte[] content) {
        return new ByteArrayInputStream(content);
    }

    /** A stream that counts every read and holds nothing. */
    private static final class Unread extends InputStream {

        private final AtomicInteger reads = new AtomicInteger();

        @Override
        public int read() {
            reads.incrementAndGet();
            return -1;
        }

        int reads() {
            return reads.get();
        }
    }

    private static String draftOf(Caller caller, DocumentKey key) {
        return value(StoreReferences.draft(TestPersons.pseudonymOf(caller), key));
    }

    private static Map<String, String> drafted(Fixture fixture, Caller caller, DocumentKey key) {
        return files(fixture.bareClone(), draftOf(caller, key));
    }

    private static Map<String, @Nullable Object> decoded(@Nullable String content) {
        return value(new YamlDocumentCodec(schema()).decode(bytes(Objects.requireNonNull(content, "the file"))));
    }

    private static byte[] read(Attachments attachments, DocumentKey key, Attachment attachment, String at)
            throws IOException {
        var opened = attachments.open(key, attachment, at);
        assertTrue(opened.isOk(), () -> "opened: " + opened.outcome() + " " + opened.detail());
        try (var content = Objects.requireNonNull(opened.value())) {
            return content.stream().readAllBytes();
        }
    }

    private static Attachment attached(FormsResult<Attachment> result) {
        assertTrue(result.isOk(), () -> "attached: " + result.outcome() + " " + result.detail());
        return Objects.requireNonNull(result.value());
    }

    private static Result.Performed performed(Result result) {
        return assertInstanceOf(Result.Performed.class, result,
                () -> "performed: " + result.outcome() + " " + result.detail());
    }

    /** The edits of a complete document: its fields and the fragment the template inserts. */
    private static List<GitTreeEdit> fields(DocumentKey key, String title) {
        return List.of(new GitTreeEdit.Put(directory(key) + DocumentLayout.DOCUMENT_FILE, data(title, "owner")),
                new GitTreeEdit.Put(directory(key) + "narrative/summary.adoc", bytes(UserTexts.fragments().next())));
    }

    @Test
    @DisplayName("GDR-FORMS-3: attach writes the file by its ULID and its entry in one draft commit, and the save keeps both")
    void attachThenSave(@Remote LocalRemote remote) throws Exception {
        seedMain(remote);
        var key = document();
        var title = UserTexts.titles().next();
        try (var fixture = open(remote)) {
            var attachments = attachments(fixture);
            performed(fixture.perform(AUTHOR, ATTESTATION, key, "edit", fields(key, title)));
            ObjectId before = Objects.requireNonNull(tip(fixture.bareClone(), draftOf(AUTHOR, key)));

            var attachment = attached(attachments.attach(AUTHOR, key, "Offer 2026 (final).PDF", PDF, stream(CONTENT),
                    CONTENT.length, "Attach the offer"));

            ObjectId draftCommit = Objects.requireNonNull(tip(fixture.bareClone(), draftOf(AUTHOR, key)));
            var path = directory(key) + "files/" + attachment.id() + ".pdf";
            var inDraft = drafted(fixture, AUTHOR, key);
            var fromDraft = read(attachments, key, attachment, draftCommit.name());
            var saved = performed(fixture.perform(AUTHOR, ATTESTATION, key, "submit", List.of()));
            var onBranch = files(remote.repository(), StoreReferences.target(key));
            var document = decoded(onBranch.get(directory(key) + DocumentLayout.DOCUMENT_FILE));
            var fromBranch = read(attachments, key, attachment, StoreReferences.target(key));
            assertAll(
                    () -> assertTrue(Ulid.isValid(attachment.id()), "the id is a new ULID"),
                    () -> assertEquals(new Attachment(attachment.id(), "Offer 2026 (final).PDF", PDF, CONTENT.length),
                            attachment, "the display name, the media type and the size as given"),
                    () -> assertEquals(path, attachments.path(key, attachment),
                            "the path holds the ULID and the lower-cased extension, no name of the user"),
                    () -> assertEquals(List.of(before), DocumentTransitionsTest.parents(fixture.bareClone(),
                            draftCommit), "one draft commit for the file and its entry"),
                    () -> assertEquals(new String(CONTENT, StandardCharsets.UTF_8), inDraft.get(path),
                            "the content, byte for byte"),
                    () -> assertEquals(FormsResult.ok(List.of(attachment)), Attachment.list(decoded(
                            inDraft.get(directory(key) + DocumentLayout.DOCUMENT_FILE))), "the entry in the draft"),
                    () -> assertEquals(title, decoded(inDraft.get(directory(key) + DocumentLayout.DOCUMENT_FILE))
                            .get("title"), "the fields of the draft kept"),
                    () -> assertArrayEquals(CONTENT, fromDraft, "opened at the draft commit"),
                    () -> assertEquals(key, saved.key(), "saved"),
                    () -> assertEquals(new String(CONTENT, StandardCharsets.UTF_8), onBranch.get(path),
                            "the save keeps the file"),
                    () -> assertEquals(FormsResult.ok(List.of(attachment)), Attachment.list(document),
                            "the save keeps the entry"),
                    () -> assertEquals(Map.of("kind", "item", "files", Map.of(attachment.id(), Map.of(
                                    "name", "Offer 2026 (final).PDF", "media-type", PDF, "size",
                                    (long) CONTENT.length))), document.get("gdr"),
                            "the entry is stored under gdr.files, beside the kind"),
                    () -> assertEquals(new String(TestWorkflow.status("review", "p-author"), StandardCharsets.UTF_8),
                            onBranch.get(TestWorkflow.statusPath(directory(key) + DocumentLayout.DOCUMENT_FILE)),
                            "the state of the save lies in the status"),
                    () -> assertArrayEquals(CONTENT, fromBranch, "opened at the target branch"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-3: the stored name is the ULID with the last extension of the display name, or the ULID alone")
    void storedNames(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        try (var fixture = open(remote)) {
            var attachments = attachments(fixture);

            var archive = attached(attachments.attach(AUTHOR, key, "backup.tar.GZ", "application/gzip",
                    stream(CONTENT), CONTENT.length, "Attach"));
            var plain = attached(attachments.attach(AUTHOR, key, "scan of the letter", "image/png", stream(CONTENT),
                    CONTENT.length, "Attach"));
            var odd = attached(attachments.attach(AUTHOR, key, "../../notes.my file", "text/plain", stream(CONTENT),
                    CONTENT.length, "Attach"));

            var inDraft = drafted(fixture, AUTHOR, key);
            var document = decoded(inDraft.get(directory(key) + DocumentLayout.DOCUMENT_FILE));
            assertAll(
                    () -> assertEquals(directory(key) + "files/" + archive.id() + ".gz",
                            attachments.path(key, archive), "the last extension, lower-cased"),
                    () -> assertEquals(directory(key) + "files/" + plain.id(), attachments.path(key, plain),
                            "a name without an extension"),
                    () -> assertEquals(directory(key) + "files/" + odd.id(), attachments.path(key, odd),
                            "an extension outside [a-z0-9]{1,10} is left out, the name stays free text"),
                    () -> assertTrue(inDraft.keySet().containsAll(List.of(attachments.path(key, archive),
                            attachments.path(key, plain), attachments.path(key, odd))), "the three files"),
                    () -> assertEquals(FormsResult.ok(List.of(archive, plain, odd)), Attachment.list(document),
                            "the three entries, each attach keeping the earlier ones"),
                    () -> assertEquals(Map.of("gdr", Map.of("files", Map.of(archive.id(), archive.entry(),
                                    plain.id(), plain.entry(), odd.id(), odd.entry()))), document,
                            "a document without fields yet holds the entries only"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-3: detach removes the file and its entry in one draft commit; the file stays in the history")
    void detach(@Remote LocalRemote remote) throws Exception {
        seedMain(remote);
        var key = document();
        try (var fixture = open(remote)) {
            var attachments = attachments(fixture);
            performed(fixture.perform(AUTHOR, ATTESTATION, key, "edit", fields(key, "First")));
            var kept = attached(attachments.attach(AUTHOR, key, "kept.pdf", PDF, stream(CONTENT), CONTENT.length,
                    "Attach"));
            var removed = attached(attachments.attach(AUTHOR, key, "removed.pdf", PDF, stream(CONTENT),
                    CONTENT.length, "Attach"));
            var saved = performed(fixture.perform(AUTHOR, ATTESTATION, key, "submit", List.of()));

            var first = attachments.detach(AUTHOR, key, removed, "Remove");

            var afterFirst = drafted(fixture, AUTHOR, key);
            var second = attachments.detach(AUTHOR, key, kept, "Remove");
            var afterSecond = drafted(fixture, AUTHOR, key);
            var draftCommit = Objects.requireNonNull(tip(fixture.bareClone(), draftOf(AUTHOR, key))).name();
            performed(fixture.perform(AUTHOR, ATTESTATION, key, "rework", List.of()));
            var onBranch = files(remote.repository(), StoreReferences.target(key));
            var fromHistory = read(attachments, key, removed, saved.commitId());
            assertAll(
                    () -> assertEquals(FormsResult.ok(draftCommit), second, "the draft commit of the detach"),
                    () -> assertTrue(first.isOk(), "the first detach"),
                    () -> assertFalse(afterFirst.containsKey(attachments.path(key, removed)), "the file removed"),
                    () -> assertTrue(afterFirst.containsKey(attachments.path(key, kept)), "the other file kept"),
                    () -> assertEquals(FormsResult.ok(List.of(kept)), Attachment.list(decoded(
                            afterFirst.get(directory(key) + DocumentLayout.DOCUMENT_FILE))), "the other entry kept"),
                    () -> assertEquals(Map.of("kind", "item"), decoded(afterSecond.get(directory(key)
                            + DocumentLayout.DOCUMENT_FILE)).get("gdr"), "no files left: the kind only"),
                    () -> assertFalse(onBranch.keySet().stream().anyMatch(path -> path.contains("/files/")),
                            "the save removes the files from the tip"),
                    () -> assertArrayEquals(CONTENT, fromHistory,
                            "a removed file stays in the history of the branch that held it"),
                    () -> assertEquals(new FormsResult.PassedOn(new StoreResult.PassedOn(GitOutcome.NOT_FOUND)),
                            attachments.open(key, removed, StoreReferences.target(key)).outcome(),
                            "the tip holds it no more"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-3: a name, a media type or a size outside its form is INVALID naming the argument, nothing read")
    void refusedArguments(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        var other = new DocumentKey(value(DocumentCollection.of("others", DocumentCollection.Kind.PER_DOCUMENT)),
                Ulid.next());
        var unread = new Unread();
        var attachment = new Attachment(Ulid.next(), "a.pdf", PDF, 1);
        var name = "name: not 1 to 255 characters without a control character or an unpaired surrogate";
        try (var fixture = open(remote)) {
            var attachments = attachments(fixture);

            assertAll(
                    () -> assertEquals(FormsResult.of(FormsOutcome.INVALID, name),
                            attachments.attach(AUTHOR, key, "", PDF, unread, 1, "Attach"), "an empty name"),
                    () -> assertEquals(FormsResult.of(FormsOutcome.INVALID, name),
                            attachments.attach(AUTHOR, key, "a\nb.pdf", PDF, unread, 1, "Attach"),
                            "a control character"),
                    () -> assertEquals(FormsResult.of(FormsOutcome.INVALID, name),
                            attachments.attach(AUTHOR, key, "a".repeat(256), PDF, unread, 1, "Attach"),
                            "256 characters"),
                    () -> assertEquals(FormsResult.of(FormsOutcome.INVALID,
                                    "mediaType: not 1 to 255 characters without a control character or an unpaired surrogate"),
                            attachments.attach(AUTHOR, key, "a.pdf", "", unread, 1, "Attach"), "no media type"),
                    () -> assertEquals(FormsResult.of(FormsOutcome.INVALID, "size: negative"),
                            attachments.attach(AUTHOR, key, "a.pdf", PDF, unread, -1, "Attach"), "a negative size"),
                    () -> assertEquals(0, unread.reads(), "nothing read"),
                    () -> assertNull(tip(fixture.bareClone(), draftOf(AUTHOR, key)), "no draft"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> attachments.attach(AUTHOR, other, "a.pdf", PDF, unread, 1, "Attach"),
                            "attach to a key of another collection"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> attachments.detach(AUTHOR, other, attachment, "Remove"),
                            "detach from a key of another collection"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> attachments.open(other, attachment, StoreReferences.MAIN),
                            "open of a key of another collection"),
                    () -> assertThrows(IllegalArgumentException.class, () -> attachments.path(other, attachment),
                            "the path of a key of another collection"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-3: a kind lowers the limit of the store, checked before a byte is read")
    void kindLowersTheLimit(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        var unread = new Unread();
        try (var fixture = open(remote, 4L, null)) {
            var attachments = new Attachments(fixture.writer(), kind(4L), schema(), TestWorkflow.defaults().units(), null);

            var tooLarge = attachments.attach(AUTHOR, key, "a.pdf", PDF, unread, 5, "Attach");
            var atLimit = attachments.attach(AUTHOR, key, "a.pdf", PDF, stream(bytes("%PDF")), 4, "Attach");

            assertAll(
                    () -> assertEquals(REFUSED_BY_POLICY, tooLarge.outcome(), "one byte above the limit of the kind"),
                    () -> assertEquals("length: larger than the limit", tooLarge.detail(), "the refusal of the store"),
                    () -> assertEquals(0, unread.reads(), "nothing read"),
                    () -> assertTrue(atLimit.isOk(), "the limit of the kind itself"),
                    () -> assertEquals(1, drafted(fixture, AUTHOR, key).keySet().stream()
                            .filter(path -> path.contains("/files/")).count(), "the refused file is not in the draft"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-3: a kind never raises the limit of the store, and a kind without one has the store's")
    void kindNeverRaisesTheLimit(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        var unread = new Unread();
        try (var fixture = open(remote, 1_000L, 8L)) {
            var raising = new Attachments(fixture.writer(), kind(1_000L), schema(), TestWorkflow.defaults().units(), null);
            var unlimited = attachments(fixture);

            var aboveStore = raising.attach(AUTHOR, key, "a.pdf", PDF, unread, 9, "Attach");
            var withoutKindLimit = unlimited.attach(AUTHOR, key, "a.pdf", PDF, unread, 9, "Attach");
            var atStoreLimit = raising.attach(AUTHOR, key, "a.pdf", PDF, stream(bytes("%PDF-1.7")), 8, "Attach");
            var shorter = raising.attach(AUTHOR, key, "a.pdf", PDF, stream(bytes("%PDF")), 8, "Attach");

            assertAll(
                    () -> assertEquals(REFUSED_BY_POLICY, aboveStore.outcome(), "the larger limit of the kind"),
                    () -> assertEquals(REFUSED_BY_POLICY, withoutKindLimit.outcome(), "no limit of the kind"),
                    () -> assertEquals(0, unread.reads(), "nothing read"),
                    () -> assertTrue(atStoreLimit.isOk(), "the limit of the store itself"),
                    () -> assertEquals(REFUSED_BY_POLICY, shorter.outcome(),
                            "a content shorter than declared, passed on"),
                    () -> assertEquals(1, drafted(fixture, AUTHOR, key).keySet().stream()
                            .filter(path -> path.contains("/files/")).count(), "one file in the draft"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-3: an attached file replaced by a symbolic link is refused at the save, no content read")
    void symbolicLinkIsRefused(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        try (var fixture = open(remote)) {
            var attachments = attachments(fixture);
            performed(fixture.perform(AUTHOR, ATTESTATION, key, "edit", fields(key, "First")));
            var attachment = attached(attachments.attach(AUTHOR, key, "a.pdf", PDF, stream(CONTENT), CONTENT.length,
                    "Attach"));

            var result = fixture.perform(AUTHOR, ATTESTATION, key, "submit", List.of(new GitTreeEdit.Put(
                    attachments.path(key, attachment), bytes("elsewhere"), GitTreeEdit.Mode.SYMLINK)));

            var refused = assertInstanceOf(DocumentTransitions.Result.Refused.class, result,
                    () -> "refused: " + result.outcome() + " " + result.detail());
            assertEquals(List.of(new Violation("/gdr/files", "attachment: not a regular file")),
                    assertInstanceOf(ValidationResult.Invalid.class, refused.findings()).violations(),
                    "a file that cannot be opened as an attached file");
        }
    }

    @Test
    @DisplayName("GDR-FORMS-3: a draft write between the read and the write of an attach is kept, the entry applied onto it")
    void overtakenDraftWriteIsKept(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        var caller = TestPersons.caller("p-attaching");
        var documentPath = directory(key) + DocumentLayout.DOCUMENT_FILE;
        try (var fixture = open(remote)) {
            var attachments = attachments(fixture);
            performed(fixture.perform(caller, ATTESTATION, key, "edit", fields(key, "First")));
            // the lookups of an attach are the resolution and the draft write: before the second, after the file of the
            // document was read, the autosave of the author lands
            TestPersons.beforeLookup(caller, 1, () -> value(fixture.writer().draft(caller, key,
                    List.of(new GitTreeEdit.Put(documentPath, data("Autosaved", "owner"))), "Autosave")));

            var attachment = attached(attachments.attach(caller, key, "a.pdf", PDF, stream(CONTENT), CONTENT.length,
                    "Attach"));

            var inDraft = drafted(fixture, caller, key);
            var document = decoded(inDraft.get(documentPath));
            assertAll(
                    () -> assertEquals("Autosaved", document.get("title"), "the autosave kept"),
                    () -> assertEquals(FormsResult.ok(List.of(attachment)), Attachment.list(document),
                            "the entry applied onto the autosaved file"),
                    () -> assertTrue(inDraft.containsKey(attachments.path(key, attachment)), "the file"));
        } finally {
            TestPersons.forget(caller);
        }
    }

    @Test
    @DisplayName("GDR-FORMS-3: an attach that finds the file changed before every write ends CONFLICT and writes nothing")
    void changedBeforeEveryWrite(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        var caller = TestPersons.caller("p-attach-contended");
        var documentPath = directory(key) + DocumentLayout.DOCUMENT_FILE;
        var autosaves = new AtomicInteger();
        try (var fixture = open(remote)) {
            var attachments = attachments(fixture);
            performed(fixture.perform(caller, ATTESTATION, key, "edit", fields(key, "First")));
            Runnable[] autosave = new Runnable[1];
            autosave[0] = () -> {
                value(fixture.writer().draft(caller, key, List.of(new GitTreeEdit.Put(documentPath,
                        data("Autosave " + autosaves.incrementAndGet(), "owner"))), "Autosave"));
                TestPersons.beforeLookup(caller, 0, autosave[0]);
            };
            TestPersons.beforeLookup(caller, 1, autosave[0]);

            var result = attachments.attach(caller, key, "a.pdf", PDF, stream(CONTENT), CONTENT.length, "Attach");

            TestPersons.forget(caller);
            var inDraft = drafted(fixture, caller, key);
            assertAll(
                    () -> assertEquals(new FormsResult.PassedOn(new StoreResult.PassedOn(GitOutcome.CONFLICT)),
                            result.outcome(), "the file changed before every write of the call"),
                    () -> assertEquals(documentPath + ": changed before every write of the draft",
                            result.detail(), "the detail names the file"),
                    () -> assertEquals(1 + Attachments.RETRIES, autosaves.get(),
                            "an autosave landed before the first write and before every retry"),
                    () -> assertEquals("Autosave " + autosaves.get(), decoded(inDraft.get(documentPath)).get("title"),
                            "the draft holds the last autosave, which no write of the call replaced"),
                    () -> assertEquals(FormsResult.ok(List.of()), Attachment.list(decoded(inDraft.get(documentPath))),
                            "no entry was written"),
                    () -> assertTrue(inDraft.keySet().stream().noneMatch(
                                    path -> path.startsWith(directory(key) + DocumentLayout.FILES_DIRECTORY + "/")),
                            "and no file"));
        } finally {
            TestPersons.forget(caller);
        }
    }

    @Test
    @DisplayName("GDR-FORMS-15: a file of the document that records another kind is MALFORMED, nothing drafted")
    void otherKindRefused(@Remote LocalRemote remote) {
        var main = seedMain(remote);
        var key = document();
        var documentPath = directory(key) + DocumentLayout.DOCUMENT_FILE;
        commit(remote.repository(), StoreReferences.target(key),
                Map.of(documentPath, bytes("title: a\ngdr:\n  kind: invoice\n")), main);
        try (var fixture = open(remote)) {
            value(fixture.writer().fetch());

            var attached = attachments(fixture).attach(AUTHOR, key, "a.pdf", PDF, stream(CONTENT), CONTENT.length,
                    "Attach");

            assertAll(
                    () -> assertEquals(FormsResult.passOn(StoreResult.of(StoreOutcome.MALFORMED,
                                    documentPath + ": gdr.kind: not the kind of the collection")), attached,
                            "the path and the rule, neither the recorded kind nor the kind of the collection"),
                    () -> assertNull(tip(fixture.bareClone(), draftOf(AUTHOR, key)), "no draft written"));
        }
    }

    @ParameterizedTest
    @CsvSource({"'gdr: text', 'gdr: no mapping'", "'gdr: {files: text}', 'gdr.files: no mapping'",
            "'gdr: {files: [a]}', 'gdr.files: no mapping'"})
    @DisplayName("GDR-FORMS-3: attach and detach on a draft whose reserved block or files are no mapping are MALFORMED, the draft unchanged")
    void malformedReservedBlock(String line, String problem, @Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        var documentPath = directory(key) + DocumentLayout.DOCUMENT_FILE;
        var attachment = new Attachment(Ulid.next(), "a.pdf", PDF, 1);
        try (var fixture = open(remote)) {
            value(fixture.writer().draft(AUTHOR, key,
                    List.of(new GitTreeEdit.Put(documentPath, bytes("title: a\n" + line + "\n"))), "Autosave"));
            var before = tip(fixture.bareClone(), draftOf(AUTHOR, key));
            var attachments = attachments(fixture);

            var detached = attachments.detach(AUTHOR, key, attachment, "Remove");
            var attached = attachments.attach(AUTHOR, key, "a.pdf", PDF, stream(CONTENT), CONTENT.length, "Attach");

            var refused = FormsResult.passOn(StoreResult.of(StoreOutcome.MALFORMED, documentPath + ": " + problem));
            assertAll(
                    () -> assertEquals(refused, detached, "detach names the file and the key"),
                    () -> assertEquals(refused, attached, "attach names the file and the key"),
                    () -> assertEquals(before, tip(fixture.bareClone(), draftOf(AUTHOR, key)), "the draft unchanged"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-3: a draft whose attached files are null holds none, and a file is attached")
    void attachOntoFilesOfNull(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        var documentPath = directory(key) + DocumentLayout.DOCUMENT_FILE;
        try (var fixture = open(remote)) {
            value(fixture.writer().draft(AUTHOR, key,
                    List.of(new GitTreeEdit.Put(documentPath, bytes("title: a\ngdr: {files: null}\n"))), "Autosave"));

            var attachment = attached(attachments(fixture).attach(AUTHOR, key, "a.pdf", PDF, stream(CONTENT),
                    CONTENT.length, "Attach"));

            assertEquals(FormsResult.ok(List.of(attachment)),
                    Attachment.list(decoded(drafted(fixture, AUTHOR, key).get(documentPath))), "the one entry");
        }
    }

    @Test
    @DisplayName("GDR-FORMS-3: an undecodable file of the document, an unknown caller and a missing file are passed on")
    void passedOn(@Remote LocalRemote remote) {
        var main = seedMain(remote);
        var key = document();
        var documentPath = directory(key) + DocumentLayout.DOCUMENT_FILE;
        commit(remote.repository(), StoreReferences.target(key), Map.of(documentPath, bytes("title: [\n")), main);
        var stranger = Caller.of("another-authority", "subject");
        var unread = new Unread();
        var attachment = new Attachment(Ulid.next(), "a.pdf", PDF, 1);
        try (var fixture = open(remote)) {
            value(fixture.writer().fetch());
            var attachments = attachments(fixture);

            var undecodable = attachments.attach(AUTHOR, key, "a.pdf", PDF, stream(CONTENT), CONTENT.length, "Attach");
            var unknownAttach = attachments.attach(stranger, key, "a.pdf", PDF, unread, 1, "Attach");
            var unknownDetach = attachments.detach(stranger, key, attachment, "Remove");

            assertAll(
                    () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.MALFORMED), undecodable.outcome(),
                            "a file of the document that cannot be decoded"),
                    () -> assertTrue(Objects.requireNonNull(undecodable.detail()).startsWith(documentPath + ": "),
                            "the detail names the file"),
                    () -> assertNull(tip(fixture.bareClone(), draftOf(AUTHOR, key)), "no draft written"),
                    () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.UNAVAILABLE), unknownAttach.outcome(),
                            "the non-success of the pseudonym, attach"),
                    () -> assertEquals(0, unread.reads(), "nothing read for a caller without pseudonym"),
                    () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.UNAVAILABLE), unknownDetach.outcome(),
                            "the non-success of the pseudonym, detach"),
                    () -> assertEquals(new FormsResult.PassedOn(new StoreResult.PassedOn(GitOutcome.NOT_FOUND)),
                            attachments.open(key, attachment, StoreReferences.target(key)).outcome(),
                            "a file the revision does not hold"));
        }
    }

    /** A document in {@code draft} on its target branch with one attached text file, and the files of that commit. */
    private static Map<String, byte[]> withTextFile(DocumentKey key, Attachment attachment, String path) {
        Map<String, @Nullable Object> fields = new LinkedHashMap<>();
        fields.put("title", "First");
        fields.put("owner", "owner");
        fields.put("gdr", Map.of("files", Map.of(attachment.id(), attachment.entry())));
        Map<String, byte[]> files = new LinkedHashMap<>();
        files.put(directory(key) + DocumentLayout.DOCUMENT_FILE, new YamlDocumentCodec(schema()).encode(fields));
        files.put(directory(key) + "narrative/summary.adoc", bytes("A summary.\n"));
        files.put(path, bytes("line 1\n"));
        return files;
    }

    @Test
    @DisplayName("GDR-FORMS-3: a concurrent change of the same attached file is a conflict of the save, never a merge of its content")
    void concurrentChangeOfTheSameFileConflicts(@Remote LocalRemote remote) {
        var main = seedMain(remote);
        var conflicting = document();
        var unchecked = document();
        var attachment = new Attachment(Ulid.next(), "notes.txt", "text/plain", 7);
        var conflictingPath = directory(conflicting) + "files/" + attachment.id() + ".txt";
        var uncheckedPath = directory(unchecked) + "files/" + attachment.id() + ".txt";
        var loaded = DocumentTransitionsTest.blobId(bytes("line 1\n"));
        try (var fixture = open(remote)) {
            for (DocumentKey key : List.of(conflicting, unchecked)) {
                var path = directory(key) + "files/" + attachment.id() + ".txt";
                var seeded = withTextFile(key, attachment, path);
                var first = commit(remote.repository(), StoreReferences.target(key), seeded, main);
                value(fixture.writer().fetch());
                var mine = value(fixture.writer().binaries().upload(stream(bytes("mine 1\n")), 7));
                value(fixture.writer().binaries().draft(AUTHOR, key, List.of(), Map.of(path, mine), "Replace"));
                Map<String, byte[]> moved = new LinkedHashMap<>(seeded);
                moved.put(path, bytes("line 1\nline 2\n"));
                commit(remote.repository(), StoreReferences.target(key), moved, first);
            }
            var tipOfConflicting = tip(remote.repository(), StoreReferences.target(conflicting));

            var refused = fixture.transitions().perform(AUTHOR, ATTESTATION, conflicting, "submit",
                    new DocumentTransitions.Change(List.of(), Map.of(conflictingPath, loaded), "Transition submit"));
            var taken = fixture.perform(AUTHOR, ATTESTATION, unchecked, "submit", List.of());

            assertAll(
                    () -> assertEquals(new Result.Conflicting(List.of(conflictingPath)), refused,
                            "the file changed on both sides is a conflict under the blob id the caller loaded"),
                    () -> assertEquals(tipOfConflicting, tip(remote.repository(),
                            StoreReferences.target(conflicting)), "nothing saved"),
                    () -> assertInstanceOf(Result.Performed.class, taken, "a save without the loaded blob id"),
                    () -> assertEquals("mine 1\n", files(remote.repository(), StoreReferences.target(unchecked))
                            .get(uncheckedPath), "takes the file of the draft whole: its lines are never merged"));
        }
    }
}
