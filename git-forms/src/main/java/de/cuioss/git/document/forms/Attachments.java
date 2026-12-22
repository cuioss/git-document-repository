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

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitResult;
import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.forms.CloneReader.ReadFailure;
import de.cuioss.git.document.store.BinaryCheck;
import de.cuioss.git.document.store.BinaryContent;
import de.cuioss.git.document.store.BinaryRef;
import de.cuioss.git.document.store.Caller;
import de.cuioss.git.document.store.DocumentCollection;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.StoreWriter;
import de.cuioss.git.document.store.Ulid;
import org.jspecify.annotations.Nullable;

/**
 * The attached files of the documents or entries of one kind (GDR-FORMS-3): files of any type, stored beside the data
 * of a document as {@code <collection>/<id>/files/<ulid>.<ext>} and named in
 * {@value DocumentLayout#DOCUMENT_FILE} under the reserved key, {@code gdr.files.<ulid>} ({@link Attachment}).
 * <p>
 * {@link #attach} streams the content into the clone through the binary content of the store
 * ({@link de.cuioss.git.document.store.Binaries#upload}) and writes one draft commit of the author that puts the file
 * by its blob id and adds its entry to {@value DocumentLayout#DOCUMENT_FILE}; the next save of the author, a
 * {@link DocumentTransitions} transition, saves both and checks that every entry has its file and every file its entry.
 * {@link #detach} removes the entry and the file in one draft commit, and {@link #open} returns the content of an
 * attached file as a stream. No attached file is held in memory: the upload, the save, the finalize and the read copy
 * or stream it, and the index contributors of this module do not read it. An attached file is stored as uploaded,
 * never transformed, and never merged by content: a save takes a file whole, or reports a conflict at its path when
 * the blob id its caller expects there differs from the tip ({@link DocumentTransitions.Change#expectedBlobIds()}).
 * <p>
 * The largest attached file is {@code store.binaries.max-size} of the store (default 16 MiB), lowered by
 * {@link Kind#attachmentsMaxSize()} when the kind sets {@code attachments.max-size}; a limit of the kind above that of
 * the store changes nothing. The declared size is checked against it before a byte is read.
 * <p>
 * A draft write puts whole files and takes no lock, so the write of {@value DocumentLayout#DOCUMENT_FILE} could overtake
 * a draft write of the author it did not read, an autosave for example. The file read before the write is therefore
 * compared with what the first parent of the written draft commit holds; when they differ, the entry is applied again
 * onto the file that parent holds, at most {@value #REWRITES} times, after which the call ends as the passed-on
 * {@link GitOutcome#CONFLICT} and the caller attaches or detaches again. A later draft write of
 * {@value DocumentLayout#DOCUMENT_FILE} keeps the reserved key as it read it: a write without the entry of an attached
 * file leaves a file without an entry, which the next save refuses. A detail names a path or an argument, never a
 * display name (GDR-NFR-3). An instance is immutable and may serve every thread.
 *
 * @since 0.1
 */
public final class Attachments {

    /** The most rewrites of {@value DocumentLayout#DOCUMENT_FILE} of one call after its first draft write. */
    static final int REWRITES = 3;

    /** The argument of an attached file, named in a refusal. */
    private static final String ATTACHMENT = "attachment";

    private final StoreWriter writer;
    private final Kind kind;
    private final DocumentLayout layout;
    private final YamlDocumentCodec codec;
    private final CloneReader clone;

    /**
     * Creates the attached files of a kind.
     *
     * @param writer the write path of the repository of the kind
     * @param kind   the kind of document
     * @param schema the schema of the kind
     * @throws NullPointerException     if an argument is {@code null}
     * @throws IllegalArgumentException if the layout of the kind cannot be created ({@link DocumentLayout})
     */
    public Attachments(StoreWriter writer, Kind kind, FormSchema schema) {
        this.writer = Objects.requireNonNull(writer, "writer");
        this.kind = Objects.requireNonNull(kind, "kind");
        this.layout = new DocumentLayout(kind, Objects.requireNonNull(schema, "schema"));
        this.codec = new YamlDocumentCodec(schema);
        this.clone = new CloneReader(writer.repository());
    }

    /**
     * Attaches a file to a document or entry in the draft of the caller.
     *
     * @param caller    the caller, whose draft receives the file and its entry
     * @param key       the document or entry; the ULID of the draft of a new entry of a numbered kind
     * @param name      the display name: 1 to 255 characters without a control character
     * @param mediaType the media type the uploader declares: 1 to 255 characters without a control character
     * @param content   the content, read up to one byte past the declared size; the caller closes it
     * @param size      the size of the content in bytes, declared before it is read
     * @param message   the message of the draft commit
     * @return {@link FormsOutcome#OK} with the attached file, whose id is a new ULID; {@link FormsOutcome#INVALID} for a
     *         name, a media type or a size outside its form, the detail naming the argument, nothing read; the
     *         passed-on {@link GitOutcome#REFUSED_BY_POLICY} of the upload for a size above the limit or a content
     *         shorter or longer than declared; the passed-on {@link StoreOutcome#MALFORMED} for a
     *         {@value DocumentLayout#DOCUMENT_FILE} of the draft that cannot be decoded; the passed-on
     *         {@link GitOutcome#CONFLICT} when the draft was written again on every rewrite; the passed-on
     *         {@link GitOutcome#FAILED} for an I/O failure while reading the clone; or the non-success of the
     *         pseudonym, the upload or the draft write passed on
     * @throws NullPointerException     if an argument is {@code null}
     * @throws IllegalArgumentException if the key is not of the collection of the kind
     */
    // the seven values are the independent inputs of one upload: who, where, the three facts of the file, its content
    // and the commit message; a holder for them would only move the parameter list
    @SuppressWarnings("java:S107")
    public FormsResult<Attachment> attach(Caller caller, DocumentKey key, String name, String mediaType,
            InputStream content, long size, String message) {
        Objects.requireNonNull(caller, "caller");
        requireCollection(key);
        Objects.requireNonNull(content, "content");
        Objects.requireNonNull(message, "message");
        FormsResult<Attachment> created = Attachment.of(Ulid.next(), name, mediaType, size);
        if (!created.isOk()) {
            return created;
        }
        Attachment attachment = Objects.requireNonNull(created.value());
        StoreResult<String> pseudonym = writer.pseudonym(caller);
        if (!pseudonym.isOk()) {
            return FormsResult.passOn(pseudonym);
        }
        @Nullable Long lowered = kind.attachmentsMaxSize();
        StoreResult<BinaryRef> uploaded = writer.binaries().upload(content, size,
                lowered == null ? Long.MAX_VALUE : lowered, BinaryCheck.none());
        if (!uploaded.isOk()) {
            return FormsResult.passOn(uploaded);
        }
        String path = path(key, attachment);
        FormsResult<String> written = rewrite(new Author(caller, Objects.requireNonNull(pseudonym.value())), key,
                document -> putEntry(document, attachment),
                new Change(List.of(), Map.of(path, Objects.requireNonNull(uploaded.value())), message));
        return written.isOk() ? FormsResult.ok(attachment) : new FormsResult<>(written.outcome(), null,
                written.detail());
    }

    /**
     * Removes an attached file from a document or entry in the draft of the caller: its entry and its file, in one
     * draft commit. The file stays in the history of the branches that held it.
     *
     * @param caller     the caller, whose draft loses the file and its entry
     * @param key        the document or entry
     * @param attachment the attached file, as {@link Attachment#list(Map)} read it
     * @param message    the message of the draft commit
     * @return {@link FormsOutcome#OK} with the full id of the draft commit, or the non-successes of {@link #attach}
     *         that concern no upload
     * @throws NullPointerException     if an argument is {@code null}
     * @throws IllegalArgumentException if the key is not of the collection of the kind
     */
    public FormsResult<String> detach(Caller caller, DocumentKey key, Attachment attachment, String message) {
        Objects.requireNonNull(caller, "caller");
        requireCollection(key);
        Objects.requireNonNull(attachment, ATTACHMENT);
        Objects.requireNonNull(message, "message");
        StoreResult<String> pseudonym = writer.pseudonym(caller);
        if (!pseudonym.isOk()) {
            return FormsResult.passOn(pseudonym);
        }
        GitTreeEdit delete = new GitTreeEdit.Delete(path(key, attachment));
        return rewrite(new Author(caller, Objects.requireNonNull(pseudonym.value())), key,
                document -> removeEntry(document, attachment.id()), new Change(List.of(delete), Map.of(), message));
    }

    /**
     * Opens the content of an attached file as a stream ({@link de.cuioss.git.document.store.Binaries#open}).
     *
     * @param key        the document or entry
     * @param attachment the attached file, as {@link Attachment#list(Map)} read it
     * @param at         a full commit id, the target branch of the document or another revision the store opens a file
     *                   at
     * @return {@link FormsOutcome#OK} with the open content, which the caller closes, or the non-success of the store
     *         passed on, for example for a revision that holds no such file
     * @throws NullPointerException     if an argument is {@code null}
     * @throws IllegalArgumentException if the key is not of the collection of the kind
     */
    public FormsResult<BinaryContent> open(DocumentKey key, Attachment attachment, String at) {
        requireCollection(key);
        Objects.requireNonNull(attachment, ATTACHMENT);
        Objects.requireNonNull(at, "at");
        StoreResult<BinaryContent> opened = writer.binaries().open(key, path(key, attachment), at);
        return opened.isOk() ? FormsResult.ok(Objects.requireNonNull(opened.value())) : FormsResult.passOn(opened);
    }

    /**
     * The path of the stored file of an attached file of a document or entry.
     *
     * @param key        the document or entry
     * @param attachment the attached file
     * @return {@code <collection>/<id>/files/<ulid>.<ext>}, without the extension for a display name that has none
     * @throws NullPointerException     if an argument is {@code null}
     * @throws IllegalArgumentException if the key is not of the collection of the kind
     */
    public String path(DocumentKey key, Attachment attachment) {
        requireCollection(key);
        Objects.requireNonNull(attachment, ATTACHMENT);
        return Objects.requireNonNull(
                layout.file(key.id(), attachment.id(), attachment.extension().orElse(null)).value(),
                "a key holds a valid name segment, an attached file a ULID and an extension of its form");
    }

    /**
     * Writes one draft commit that changes the entries of {@value DocumentLayout#DOCUMENT_FILE} and applies the further
     * edits, then makes sure the write overtook no draft write it had not read, applying the change again onto an
     * overtaken file.
     *
     * @param author the caller and the pseudonym the draft is named by, which every write of the call expects
     * @param key    the document or entry
     * @param entry  the change of the decoded file
     * @param change the further edits, the binaries and the message of the first draft commit
     * @return {@link FormsOutcome#OK} with the full id of the last draft commit written, or the non-success
     */
    private FormsResult<String> rewrite(Author author, DocumentKey key, Consumer<Map<String, @Nullable Object>> entry,
            Change change) {
        Caller caller = author.caller().expecting(author.pseudonym());
        String documentPath = Objects.requireNonNull(layout.document(key.id()).value(),
                "a key holds a valid name segment");
        StoreResult<String> draftRef = StoreReferences.draft(author.pseudonym(), key);
        if (!draftRef.isOk()) {
            return FormsResult.passOn(draftRef);
        }
        try {
            String draft = Objects.requireNonNull(draftRef.value());
            Optional<byte[]> expected = clone.read(clone.exists(draft) ? draft : branchOf(key), documentPath);
            FormsResult<byte[]> staged = changed(expected, documentPath, entry);
            if (!staged.isOk()) {
                return new FormsResult<>(staged.outcome(), null, staged.detail());
            }
            List<GitTreeEdit> edits = new ArrayList<>(change.edits());
            edits.add(new GitTreeEdit.Put(documentPath, Objects.requireNonNull(staged.value())));
            StoreResult<String> written = writer.binaries().draft(caller, key, edits, change.binaries(),
                    change.message());
            for (int rewrites = 0; written.isOk(); rewrites++) {
                String commitId = Objects.requireNonNull(written.value());
                Optional<byte[]> held = clone.firstParent(commitId).flatMap(parent -> clone.readAt(parent, documentPath));
                if (Arrays.equals(held.orElse(null), expected.orElse(null))) {
                    return FormsResult.ok(commitId);
                }
                if (rewrites == REWRITES) {
                    return FormsResult.passOn(StoreResult.passOn(GitResult.of(GitOutcome.CONFLICT,
                            documentPath + ": written again by every rewrite of the draft")));
                }
                // the write overtook one it had not read: the entry is applied again onto the overtaken file
                expected = Optional.of(Objects.requireNonNull(staged.value()));
                staged = changed(held, documentPath, entry);
                if (!staged.isOk()) {
                    return new FormsResult<>(staged.outcome(), null, staged.detail());
                }
                written = writer.draft(caller, key,
                        List.of(new GitTreeEdit.Put(documentPath, Objects.requireNonNull(staged.value()))),
                        change.message());
            }
            return FormsResult.passOn(written);
        } catch (ReadFailure e) {
            return FormsResult.passOn(StoreResult.passOn(GitResult.of(GitOutcome.FAILED,
                    "read: " + e.getCause().getClass().getSimpleName())));
        }
    }

    /** The content of {@value DocumentLayout#DOCUMENT_FILE} with the change of the entries applied. */
    private FormsResult<byte[]> changed(Optional<byte[]> content, String documentPath,
            Consumer<Map<String, @Nullable Object>> entry) {
        Map<String, @Nullable Object> document = new LinkedHashMap<>();
        if (content.isPresent()) {
            StoreResult<Map<String, @Nullable Object>> decoded = codec.decode(content.get());
            if (!decoded.isOk()) {
                return FormsResult.passOn(StoreResult.of(StoreOutcome.MALFORMED,
                        documentPath + ": " + decoded.detail()));
            }
            document.putAll(Objects.requireNonNull(decoded.value()));
        }
        entry.accept(document);
        return FormsResult.ok(codec.encode(document));
    }

    private static void putEntry(Map<String, @Nullable Object> document, Attachment attachment) {
        Map<String, @Nullable Object> files = Reserved.files(document);
        files.put(attachment.id(), attachment.entry());
        Reserved.put(document, Reserved.FILES_KEY, files);
    }

    private static void removeEntry(Map<String, @Nullable Object> document, String id) {
        Map<String, @Nullable Object> files = Reserved.files(document);
        files.remove(id);
        if (files.isEmpty()) {
            Reserved.remove(document, Reserved.FILES_KEY);
        } else {
            Reserved.put(document, Reserved.FILES_KEY, files);
        }
    }

    /** The branch that holds a document without a draft: its target branch when it exists, else {@code main}. */
    private String branchOf(DocumentKey key) {
        String target = StoreReferences.target(key);
        return clone.exists(target) ? target : StoreReferences.MAIN;
    }

    private void requireCollection(DocumentKey key) {
        if (!Objects.requireNonNull(key, "key").collection().name().equals(kind.collection())
                || (key.collection().kind() == DocumentCollection.Kind.NUMBERED) != kind.isNumbered()) {
            throw new IllegalArgumentException("key: not of the collection of the kind");
        }
    }

    /** The caller of a call and the pseudonym the directory answered for it. */
    private record Author(Caller caller, String pseudonym) {
    }

    /** The further edits, the binaries and the message of the first draft commit of a rewrite. */
    private record Change(List<GitTreeEdit> edits, Map<String, BinaryRef> binaries, String message) {
    }
}
