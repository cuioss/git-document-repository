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
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;


import de.cuioss.workflow.model.Instance;
import org.jspecify.annotations.Nullable;

/**
 * What one attempt of a save reads and writes of a document or entry beside its parts and its output
 * (GDR-FORMS-3, GDR-FORMS-5): where the document stands by the status on the tip of the attempt, the status the
 * attempt writes, and the content of {@value DocumentLayout#DOCUMENT_FILE} it writes.
 * <p>
 * An attempt reads the status ({@link #read}), lets the engine advance it ({@link #advance}) and sets the content of
 * the file ({@link #document(byte[])}). The checks of a saved commit, which write nothing, hold the content alone
 * ({@link #ofSaved}). An instance belongs to one attempt and is not shared.
 */
final class AttemptWrite {

    private final @Nullable DocumentUnits units;
    private final @Nullable Instance instance;
    private byte @Nullable [] document;
    private byte @Nullable [] status;

    private AttemptWrite(@Nullable DocumentUnits units, @Nullable Instance instance, byte @Nullable [] document) {
        this.units = units;
        this.instance = instance;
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
        FormsResult<Instance> current = DocumentStatus.read(codec, files, documentPath, definition.kind().id(),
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
     * Sets the status the attempt writes: the status it read, advanced by a transition as one step of the engine
     * ({@link DocumentUnits#advance}), or as the unit sees it for a stage operation, which moves no state.
     *
     * @param transitionId the id of the transition, {@code null} for a stage operation
     * @param at           the time of the call, fixed before the first attempt
     * @return {@link FormsOutcome#OK} with this, or the refusal of the engine as {@link DocumentUnits#advance} maps it
     * @throws IllegalStateException for the content of a saved commit, which read no status
     */
    FormsResult<AttemptWrite> advance(@Nullable String transitionId, Instant at) {
        Instance current = read();
        if (transitionId == null) {
            status = DocumentStatus.encode(current);
            return FormsResult.ok(this);
        }
        FormsResult<Instance> advanced = Objects.requireNonNull(units, "units").advance(current, transitionId, at);
        if (!advanced.isOk()) {
            return new FormsResult<>(advanced.outcome(), null, advanced.detail());
        }
        status = DocumentStatus.encode(Objects.requireNonNull(advanced.value()));
        return FormsResult.ok(this);
    }

    private Instance read() {
        Instance current = instance;
        if (current == null) {
            throw new IllegalStateException("the content of a saved commit read no status");
        }
        return current;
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
