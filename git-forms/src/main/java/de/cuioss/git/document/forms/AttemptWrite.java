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

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;


import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.workflow.model.Instance;
import org.jspecify.annotations.Nullable;

/**
 * What one attempt of a save reads and writes of a document or entry beside its parts and its output
 * (GDR-FORMS-3, GDR-FORMS-5): where the document stands by the status on the tip of the attempt, the status the
 * attempt writes with the persons who saved content, the records of the review it writes or deletes (GDR-FORMS-20), and
 * the content of {@value DocumentLayout#DOCUMENT_FILE} it writes.
 * <p>
 * An attempt reads the status ({@link #read}), sets the content of the file
 * ({@link #document(byte[])}) and lets the engine advance the status ({@link #advance}). The checks of a saved commit,
 * which write nothing, hold the content alone
 * ({@link #ofSaved}). An instance belongs to one attempt and is not shared.
 */
final class AttemptWrite {

    private final @Nullable DocumentUnits units;
    private final DocumentStatus.@Nullable Held held;
    private final List<GitTreeEdit> records = new ArrayList<>();
    private byte @Nullable [] document;
    private byte @Nullable [] status;

    private AttemptWrite(@Nullable DocumentUnits units, DocumentStatus.@Nullable Held held,
            byte @Nullable [] document) {
        this.units = units;
        this.held = held;
        this.document = document;
    }

    /**
     * Reads where a document or entry stands on the tip of an attempt, as {@link DocumentStatus#read}.
     *
     * @param codec        the codec of the file of the document or entry
     * @param files        reads a file of the tip by its path, empty for none
     * @param documentPath the path of {@value DocumentLayout#DOCUMENT_FILE}
     * @param definition   the definition of the kind
     * @return {@link FormsOutcome#OK} with what the attempt read, or the refusal of {@link DocumentStatus#read}
     */
    static FormsResult<AttemptWrite> read(YamlDocumentCodec codec, Function<String, Optional<byte[]>> files,
            String documentPath, DocumentDefinition definition) {
        FormsResult<DocumentStatus.Held> current = DocumentStatus.read(codec, files, documentPath, definition.kind().id(),
                definition.units());
        return current.isOk()
                ? FormsResult.ok(new AttemptWrite(definition.units(), Objects.requireNonNull(current.value()), null))
                : new FormsResult<>(current.outcome(), null, current.detail());
    }

    /**
     * The content of a saved commit, whose checks write no status.
     *
     * @param document the content of {@value DocumentLayout#DOCUMENT_FILE} of the commit
     * @return the content, without a status
     */
    static AttemptWrite ofSaved(byte[] document) {
        return new AttemptWrite(null, null, document);
    }

    /**
     * The path of the status file of a document or entry.
     *
     * @param documentPath the path of {@value DocumentLayout#DOCUMENT_FILE}
     * @return the path of its status file
     */
    static String statusPath(String documentPath) {
        return DocumentStatus.path(documentPath);
    }

    /**
     * The initial state of the unit of a kind.
     *
     * @param definition the definition of the kind
     * @return the state a document without a status is in
     */
    static String initialState(DocumentDefinition definition) {
        return definition.units().initialState();
    }

    /**
     * The state the status on the tip names.
     *
     * @return the state
     * @throws IllegalStateException for the content of a saved commit, which read no status
     */
    String state() {
        return read().state();
    }

    /**
     * The persons the status on the tip lists.
     *
     * @return their pseudonyms
     * @throws IllegalStateException for the content of a saved commit, which read no status
     */
    List<String> editors() {
        return read().editors();
    }

    /**
     * Sets the status the attempt writes: the status it read, advanced by a transition as one step of the engine
     * ({@link DocumentUnits#advance}), or as the unit sees it for a stage operation, which moves no state; with the
     * persons of the subject as its editors.
     *
     * @param transitionId the id of the transition, {@code null} for a stage operation
     * @param at           the time of the call, fixed before the first attempt
     * @param subject      what the conditions of the review read, with the editors after the attempt
     * @param statusPath   the path of the status file, named in the detail of a refusal
     * @return {@link FormsOutcome#OK} with this, the refusal of the engine as {@link DocumentUnits#advance} maps it,
     *         or the passed-on {@link StoreOutcome#MALFORMED} for a status above its bound
     * @throws IllegalStateException for the content of a saved commit, which read no status
     */
    FormsResult<AttemptWrite> advance(@Nullable String transitionId, Instant at, ReviewUnit.Subject subject,
            String statusPath) {
        Instance next = read().instance();
        if (transitionId != null) {
            FormsResult<Instance> advanced = Objects.requireNonNull(units, "units").advance(next, transitionId,
                    subject, at);
            if (!advanced.isOk()) {
                return new FormsResult<>(advanced.outcome(), null, advanced.detail());
            }
            next = Objects.requireNonNull(advanced.value());
        }
        byte[] encoded = DocumentStatus.encode(new DocumentStatus.Held(next, subject.editors()));
        if (encoded.length > DocumentStatus.MAX_BYTES) {
            return FormsResult.passOn(StoreResult.of(StoreOutcome.MALFORMED,
                    statusPath + ": " + DocumentStatus.TOO_LARGE));
        }
        status = encoded;
        return FormsResult.ok(this);
    }

    private DocumentStatus.Held read() {
        DocumentStatus.Held current = held;
        if (current == null) {
            throw new IllegalStateException("the content of a saved commit read no status");
        }
        return current;
    }

    /**
     * Adds an edit of a record of the review.
     *
     * @param edit the new record, or the deletion of one
     */
    void edit(GitTreeEdit edit) {
        records.add(edit);
    }

    /**
     * The edits of the records of the review the attempt makes.
     *
     * @return the edits, none for a call that gives no verdict and starts no editing
     */
    List<GitTreeEdit> records() {
        return List.copyOf(records);
    }

    /**
     * Sets the content of {@value DocumentLayout#DOCUMENT_FILE} the attempt writes.
     *
     * @param content the content
     * @return this
     */
    AttemptWrite document(byte[] content) {
        this.document = content;
        return this;
    }

    /**
     * The content of {@value DocumentLayout#DOCUMENT_FILE} the attempt writes.
     *
     * @return the content
     * @throws NullPointerException before {@link #document(byte[])} set it
     */
    byte[] document() {
        return Objects.requireNonNull(document, "document");
    }

    /**
     * The content of the status file the attempt writes.
     *
     * @return the content, {@code null} for the checks of a saved commit and before {@link #advance}
     */
    byte @Nullable [] status() {
        return status;
    }
}
