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
import de.cuioss.git.document.store.Binaries;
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
 * A draft write puts whole files and takes no lock, so the write of {@value DocumentLayout#DOCUMENT_FILE} must not
 * replace a draft write of the author it did not read, an autosave for example. The draft commit is therefore
 * written only onto the file that was read ({@link Binaries#draft(Caller, DocumentKey, List, Map, Map, String)}, with
 * the blob id of that file expected): when the file changed meanwhile, nothing is written, the file is read again and
 * the entry applied onto it, at most {@value #RETRIES} times, after which the call ends as the passed-on
 * {@link GitOutcome#CONFLICT} with the draft as its last writer left it, and the caller attaches or detaches again. A later draft write of
 * {@value DocumentLayout#DOCUMENT_FILE} keeps the reserved key as it read it: a write without the entry of an attached
 * file leaves a file without an entry, which the next save refuses.
 * <p>
 * {@link #attach} and {@link #detach} change the content of a document in its current state, so they need the right
 * of the transition {@code save} of that state ({@link DocumentUnits#save}, GDR-FORMS-5): the current state is read as
 * {@link DocumentTransitions} reads it, from the file on the target branch of the key (else {@code main}; a missing
 * file is the initial state), and the {@link AccessCheck} of the application is asked for that right, after the
 * pseudonym of the caller was resolved and before anything is uploaded or written. {@link AccessResult#DENIED} is
 * {@link FormsOutcome#ACCESS_DENIED}, {@link AccessResult#UNAVAILABLE} the passed-on {@link StoreOutcome#UNAVAILABLE};
 * a transition {@code save} without a right stays open to every caller, and a state that offers no such transition
 * takes no attached file and loses none: {@link FormsOutcome#TRANSITION_REFUSED}. Every call reads the state: a document or entry whose
 * state the workflow does not declare takes no attached file and loses none, the passed-on
 * {@link StoreOutcome#MALFORMED} with {@value TransitionGuards#UNDECLARED}. The state is read once, before the draft
 * is written; the save of a transition checks it again on every attempt. A document or entry whose state is marked
 * {@code frozen: true} takes no
 * attached file and loses none (GDR-FORMS-17): both calls end {@link FormsOutcome#DOCUMENT_FROZEN} before the right
 * is asked and before anything is uploaded or written. {@link #open} asks nothing: it reads. A detail names a path or an argument, never a
 * display name (GDR-NFR-3). An instance is immutable and may serve every thread.
 *
 * @since 0.1
 */
public final class Attachments {

    /** The most retries of the draft write of one call, after a first write that found the file changed. */
    static final int RETRIES = 3;

    /** The argument of an attached file, named in a refusal. */
    private static final String ATTACHMENT = "attachment";

    private static final String VALID_KEY = "a key holds a valid name segment";

    private final StoreWriter writer;
    private final Kind kind;
    private final DocumentLayout layout;
    private final YamlDocumentCodec codec;
    private final CloneReader clone;
    private final DocumentUnits workflow;
    private final AccessGate gate;

    /**
     * Creates the attached files of a kind.
     *
     * @param writer   the write path of the repository of the kind
     * @param kind     the kind of document
     * @param schema   the schema of the kind
     * @param workflow the unit of the kind, whose transitions {@code save} declare the right {@link #attach} and
     *                 {@link #detach} need (GDR-FORMS-5)
     * @param access   the check of that right, decided by the application; {@code null} only for a workflow none of
     *                 whose transitions {@code save} declares a right
     * @throws NullPointerException     if an argument other than {@code access} is {@code null}
     * @throws IllegalArgumentException if the layout of the kind cannot be created ({@link DocumentLayout}), or if
     *                                  the transition {@code save} of a state declares a right and no access check
     *                                  was passed; the detail names the state
     */
    public Attachments(StoreWriter writer, Kind kind, FormSchema schema, DocumentUnits workflow,
            @Nullable AccessCheck access) {
        this.writer = Objects.requireNonNull(writer, "writer");
        this.kind = Objects.requireNonNull(kind, "kind");
        this.layout = new DocumentLayout(kind, Objects.requireNonNull(schema, "schema"));
        this.codec = new YamlDocumentCodec(schema);
        this.clone = new CloneReader(writer.repository());
        this.workflow = Objects.requireNonNull(workflow, "workflow");
        Optional<String> declaring = workflow.states().stream()
                .filter(state -> workflow.save(state).map(Transition::right).isPresent()).findFirst();
        if (access == null && declaring.isPresent()) {
            throw new IllegalArgumentException("access: the transition save of the state " + declaring.get()
                    + " declares a right and no access check was passed");
        }
        this.gate = new AccessGate(access);
    }

    /**
     * Attaches a file to a document or entry in the draft of the caller.
     *
     * @param caller    the caller, whose draft receives the file and its entry
     * @param key       the document or entry; the ULID of the draft of a new entry of a numbered kind
     * @param name      the display name: 1 to 255 characters without a control character or an unpaired
     *                  surrogate
     * @param mediaType the media type the uploader declares: 1 to 255 characters without a control character or an
     *                  unpaired surrogate
     * @param content   the content, read up to one byte past the declared size; the caller closes it
     * @param size      the size of the content in bytes, declared before it is read
     * @param message   the message of the draft commit
     * @return {@link FormsOutcome#OK} with the attached file, whose id is a new ULID; {@link FormsOutcome#INVALID} for a
     *         name, a media type or a size outside its form, the detail naming the argument, nothing read;
     *         {@link FormsOutcome#DOCUMENT_FROZEN} for a document or entry in a frozen state;
     *         {@link FormsOutcome#TRANSITION_REFUSED} for a state that offers no transition {@code save};
     *         {@link FormsOutcome#ACCESS_DENIED} when the access check denied the right of that transition, the
     *         passed-on {@link StoreOutcome#UNAVAILABLE} when it could not decide and the passed-on
     *         {@link GitOutcome#FAILED} when it returned no result, nothing read or written; the
     *         passed-on {@link GitOutcome#REFUSED_BY_POLICY} of the upload for a size above the limit or a content
     *         shorter or longer than declared; the passed-on {@link StoreOutcome#MALFORMED} for a
     *         {@value DocumentLayout#DOCUMENT_FILE} of the draft whose {@code gdr} or {@code gdr.files} is no mapping,
     *         the draft left as it is; the same for one that cannot be decoded, and for a draft that changes a
     *         file outside the directory of the document or entry (GDR-FORMS-22), nothing read or written; the passed-on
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
        String author = Objects.requireNonNull(pseudonym.value());
        Optional<FormsResult<Boolean>> denied = denied(author, key).or(() -> foreignDraft(author, key));
        if (denied.isPresent()) {
            return new FormsResult<>(denied.get().outcome(), null, denied.get().detail());
        }
        @Nullable Long lowered = kind.attachmentsMaxSize();
        StoreResult<BinaryRef> uploaded = writer.binaries().upload(content, size,
                lowered == null ? Long.MAX_VALUE : lowered, BinaryCheck.none());
        if (!uploaded.isOk()) {
            return FormsResult.passOn(uploaded);
        }
        String path = path(key, attachment);
        FormsResult<String> written = rewrite(new Author(caller, author), key,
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
     *         that concern no upload, those of the access check included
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
        String author = Objects.requireNonNull(pseudonym.value());
        Optional<FormsResult<Boolean>> denied = denied(author, key).or(() -> foreignDraft(author, key));
        if (denied.isPresent()) {
            return new FormsResult<>(denied.get().outcome(), null, denied.get().detail());
        }
        GitTreeEdit delete = new GitTreeEdit.Delete(path(key, attachment));
        return rewrite(new Author(caller, author), key,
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
     * Refuses a change of the attached files of a document or entry in a state the workflow does not declare, as one
     * whose status names a state the unit of the kind does not have, in a frozen state (GDR-FORMS-17) and in a state
     * that offers no transition {@code save}, and asks for the right of the transition {@code save} of its current
     * state (GDR-FORMS-5), which such a change needs.
     *
     * @param pseudonym the pseudonym of the caller
     * @param key       the document or entry
     * @return empty when the workflow declares the state, the state is not frozen and its transition {@code save}
     *         declares no right or the check granted it; otherwise the non-success that ends the call: the passed-on
     *         {@link StoreOutcome#MALFORMED} for a state the workflow does not declare, with a detail that names no
     *         state, {@link FormsOutcome#DOCUMENT_FROZEN}, {@link FormsOutcome#TRANSITION_REFUSED} for a state
     *         without the transition, {@link FormsOutcome#ACCESS_DENIED}, the non-success of the check,
     *         the passed-on {@link StoreOutcome#MALFORMED} for a file whose state cannot be read, or the passed-on
     *         {@link GitOutcome#FAILED} for an I/O failure while reading the clone
     */
    private Optional<FormsResult<Boolean>> denied(String pseudonym, DocumentKey key) {
        String documentPath = Objects.requireNonNull(layout.document(key.id()).value(), VALID_KEY);
        FormsResult<String> state;
        try {
            String branch = branchOf(key);
            state = DocumentStatus.state(codec, path -> clone.read(branch, path), documentPath, kind.id(), workflow);
        } catch (ReadFailure e) {
            return Optional.of(readFailed(e));
        }
        if (!state.isOk()) {
            return Optional.of(new FormsResult<>(state.outcome(), null, state.detail()));
        }
        String current = Objects.requireNonNull(state.value());
        if (!workflow.states().contains(current)) {
            return Optional.of(FormsResult.passOn(StoreResult.of(StoreOutcome.MALFORMED, TransitionGuards.UNDECLARED)));
        }
        if (workflow.isFrozen(current)) {
            return Optional.of(FormsResult.of(FormsOutcome.DOCUMENT_FROZEN, TransitionGuards.FROZEN));
        }
        Optional<Transition> save = workflow.save(current);
        if (save.isEmpty()) {
            return Optional.of(FormsResult.of(FormsOutcome.TRANSITION_REFUSED, DocumentTransitions.NO_SAVE));
        }
        return gate.refusal(pseudonym, key, null, save.get().right());
    }

    /**
     * Writes one draft commit that changes the entries of {@value DocumentLayout#DOCUMENT_FILE} and applies the further
     * edits, only onto the file it read: a write that finds the file changed writes nothing and is made again on the
     * file read anew.
     *
     * @param author the caller and the pseudonym the draft is named by, which every write of the call expects
     * @param key    the document or entry
     * @param entry  the change of the decoded file
     * @param change the further edits, the binaries and the message of the draft commit
     * @return {@link FormsOutcome#OK} with the full id of the draft commit written, or the non-success; the passed-on
     *         {@link GitOutcome#CONFLICT} when the file changed before the first write and every retry
     */
    private FormsResult<String> rewrite(Author author, DocumentKey key, Consumer<Map<String, @Nullable Object>> entry,
            Change change) {
        Caller caller = author.caller().expecting(author.pseudonym());
        String documentPath = Objects.requireNonNull(layout.document(key.id()).value(), VALID_KEY);
        StoreResult<String> draftRef = StoreReferences.draft(author.pseudonym(), key);
        if (!draftRef.isOk()) {
            return FormsResult.passOn(draftRef);
        }
        String draft = Objects.requireNonNull(draftRef.value());
        try {
            for (int retries = 0; retries <= RETRIES; retries++) {
                Optional<byte[]> read = clone.read(clone.exists(draft) ? draft : branchOf(key), documentPath);
                FormsResult<byte[]> staged = changed(read, documentPath, entry);
                if (!staged.isOk()) {
                    return new FormsResult<>(staged.outcome(), null, staged.detail());
                }
                List<GitTreeEdit> edits = new ArrayList<>(change.edits());
                edits.add(new GitTreeEdit.Put(documentPath, Objects.requireNonNull(staged.value())));
                StoreResult<String> written = writer.binaries().draft(caller, key, edits, change.binaries(),
                        Map.of(documentPath, CloneReader.blobId(read)), change.message());
                if (written.isOk()) {
                    return FormsResult.ok(Objects.requireNonNull(written.value()));
                }
                if (!Binaries.CHANGED_SINCE_READ.equals(written.detail())) {
                    return FormsResult.passOn(written);
                }
                // a draft write of the author landed after the read: nothing was written, the file is read again
            }
            return FormsResult.passOn(StoreResult.passOn(GitResult.of(GitOutcome.CONFLICT,
                    documentPath + ": changed before every write of the draft")));
        } catch (ReadFailure e) {
            return readFailed(e);
        }
    }

    /** The result of an I/O failure while reading the clone. */
    private static <T> FormsResult<T> readFailed(ReadFailure failure) {
        return TransitionGuards.readFailed(failure).result();
    }

    /**
     * Refuses a change onto a draft that changes a file outside the directory of the document or entry (GDR-FORMS-22),
     * with nothing read from the upload and nothing written.
     *
     * @param pseudonym the pseudonym of the caller
     * @param key       the document or entry
     * @return the refusal ({@link OwnFiles#draft}), the passed-on {@link GitOutcome#FAILED} for an I/O failure while
     *         reading the clone, or empty
     */
    private Optional<FormsResult<Boolean>> foreignDraft(String pseudonym, DocumentKey key) {
        String directory = Objects.requireNonNull(layout.directory(key.id()).value(), VALID_KEY);
        try {
            return OwnFiles.draft(clone, StoreReferences.draft(pseudonym, key), branchOf(key), directory)
                    .map(TransitionGuards.Refused::result);
        } catch (ReadFailure e) {
            return Optional.of(readFailed(e));
        }
    }

    /**
     * The content of {@value DocumentLayout#DOCUMENT_FILE} with the change of the entries applied. A reserved
     * block, or attached files in it, that are no mapping are refused: the change would replace what they hold.
     */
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
            if (!Reserved.recordsNoOtherKind(document, kind.id())) {
                return FormsResult.passOn(StoreResult.of(StoreOutcome.MALFORMED,
                        documentPath + ": " + Reserved.OTHER_KIND));
            }
            Optional<String> noMapping = Reserved.noMappingOfFiles(document);
            if (noMapping.isPresent()) {
                return FormsResult.passOn(StoreResult.of(StoreOutcome.MALFORMED,
                        documentPath + ": " + noMapping.get()));
            }
        }
        entry.accept(document);
        return codec.encode(document, documentPath);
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
                || (key.collection().kind() == DocumentCollection.Kind.NUMBERED) != kind.isNumbered()
                || !key.collection().path().equals(kind.path())) {
            throw new IllegalArgumentException("key: not of the collection of the kind");
        }
    }

    /** The caller of a call and the pseudonym the directory answered for it. */
    private record Author(Caller caller, String pseudonym) {
    }

    /** The further edits, the binaries and the message of the draft commit of a rewrite. */
    private record Change(List<GitTreeEdit> edits, Map<String, BinaryRef> binaries, String message) {
    }
}
