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

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;


import de.cuioss.git.document.store.DocumentCollection;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.IndexContributor;
import de.cuioss.git.document.store.StoreResult;
import org.jspecify.annotations.Nullable;

/**
 * The index contributor of one kind (GDR-FORMS-11): it builds the {@link DocumentEntry} of every document or entry of
 * the collection of the kind from the kind's schema and workflow.
 * <p>
 * It decodes the file of the document, joins it with its parts and keeps the state its status names
 * ({@link DocumentStatus#stated}: the initial state for a document without a status), the name the file holds in the
 * name field ({@link FormSchema#titleProperty()}) unless the
 * schema marks it as personal data, the
 * status per stage ({@link Stages#status(Stage, Map)}), the string values of the fields the {@code field}
 * rules of the workflow name, the positions of the deadlines whose {@code when} does not hold and of those whose
 * {@code met-by} field is set, the values of the tag fields, and the JSON Pointers of the fields marked as personal data
 * that hold a value (GDR-FORMS-21), never such a value or other data. A document without its file is left
 * out; a file or a part that cannot be decoded, a part whose property the file holds as well, data nested deeper than
 * {@link DocumentLayout#join} takes, a file whose reserved key is no mapping or holds a state, a status that cannot
 * be decoded, and a file that records another kind than the kind of the collection (GDR-FORMS-15) gives
 * {@link DocumentEntry#unreadable()}. The contributor reads no attached file and, of the reserved directory, the
 * status alone ({@link IndexContributor#reads(String)}), so the index holds no attached file in memory.
 * <p>
 * The tag fields and the marked fields are found from the structure of the schema and the data ({@link SchemaFields}),
 * not from a validation, so a stored document the schema no longer accepts is found by them as well. An instance holds no
 * state beyond the definition and may serve every thread.
 */
final class DocumentEntries implements IndexContributor<DocumentEntry> {

    private final DocumentDefinition definition;
    private final DocumentCollection collection;
    private final DocumentLayout layout;
    private final YamlDocumentCodec codec;
    private final Set<String> dateFields;

    /**
     * Creates the contributor of a kind.
     *
     * @param definition the kind, its schema and its workflow
     * @throws IllegalArgumentException if the collection or the layout of the kind cannot be created
     */
    DocumentEntries(DocumentDefinition definition) {
        this.definition = definition;
        this.collection = collection(definition.kind());
        this.layout = new DocumentLayout(definition.kind(), definition.schema());
        this.codec = new YamlDocumentCodec(definition.schema());
        Set<String> fields = new LinkedHashSet<>();
        for (Deadline deadline : definition.stages().deadlines()) {
            switch (deadline.rule()) {
                case Deadline.DateField(String name) -> fields.add(name);
                case Deadline.FieldOffset(String name, var _) -> fields.add(name);
                case Deadline.Within _, Deadline.ReviewInterval _ -> {
                    // due from the instant the state was entered, not from a field
                }
            }
        }
        this.dateFields = Set.copyOf(fields);
    }

    /**
     * The collection of a kind.
     *
     * @param kind the kind
     * @return its collection
     * @throws IllegalArgumentException if the collection cannot be created
     */
    static DocumentCollection collection(Kind kind) {
        StoreResult<DocumentCollection> named = DocumentCollection.of(kind.collection(),
                kind.isNumbered() ? DocumentCollection.Kind.NUMBERED : DocumentCollection.Kind.PER_DOCUMENT,
                kind.path());
        if (!named.isOk()) {
            throw new IllegalArgumentException("collection: " + named.detail());
        }
        return Objects.requireNonNull(named.value());
    }

    /** The collection of the kind of this contributor. */
    DocumentCollection collection() {
        return collection;
    }

    @Override
    public @Nullable DocumentEntry contribute(Document document) {
        DocumentKey key = document.key();
        if (!key.collection().equals(collection)) {
            return null;
        }
        FormsResult<String> path = layout.document(key.id());
        byte[] content = path.isOk() ? document.files().get(Objects.requireNonNull(path.value())) : null;
        if (content == null) {
            return null;
        }
        StoreResult<Map<String, @Nullable Object>> decoded = codec.decode(content);
        if (!decoded.isOk()) {
            return DocumentEntry.unreadable();
        }
        Map<String, @Nullable Object> data = Objects.requireNonNull(decoded.value());
        String statusPath = DocumentStatus.path(Objects.requireNonNull(path.value()));
        FormsResult<String> status = DocumentStatus.stated(Optional.ofNullable(document.files().get(statusPath)),
                statusPath, definition.units());
        if (!status.isOk() || DocumentStatus.refusal(data, definition.kind().id()).isPresent()) {
            return DocumentEntry.unreadable();
        }
        String state = Objects.requireNonNull(status.value());
        Optional<Map<String, @Nullable Object>> joined = layout.joinFiles(key.id(),
                DocumentStatus.withState(data, state), document.files(), codec);
        if (joined.isEmpty()) {
            return DocumentEntry.unreadable();
        }
        Map<String, @Nullable Object> whole = joined.get();
        SchemaFields.Found found = definition.schema().fields(whole);
        return new DocumentEntry(state, definition.schema().titleOf(data), stages(whole), keptFields(whole),
                notHolding(whole), met(whole), found.tags(), found.personal());
    }

    @Override
    public boolean reads(String path) {
        return layout.isRead(path);
    }

    /** The status of every stage of the workflow for the joined data, in the order of the workflow. */
    private Map<String, StageStatus> stages(Map<String, @Nullable Object> whole) {
        Map<String, StageStatus> status = new LinkedHashMap<>();
        for (Stage stage : definition.stages().stages()) {
            status.put(stage.name(), Stages.status(stage, whole));
        }
        return status;
    }

    /** The values of the fields the {@code field} rules name, each only when the joined data hold it as a string. */
    private Map<String, String> keptFields(Map<String, @Nullable Object> whole) {
        Map<String, String> kept = new LinkedHashMap<>();
        for (String field : dateFields) {
            if (DataField.value(whole, field) instanceof String value) {
                kept.put(field, value);
            }
        }
        return kept;
    }

    /** The positions in the workflow of the deadlines whose {@code when} does not hold for the joined data. */
    private Set<Integer> notHolding(Map<String, @Nullable Object> whole) {
        Set<Integer> positions = new LinkedHashSet<>();
        List<Deadline> deadlines = definition.stages().deadlines();
        for (int position = 0; position < deadlines.size(); position++) {
            Condition when = deadlines.get(position).when();
            if (when != null && !when.holds(whole)) {
                positions.add(position);
            }
        }
        return positions;
    }

    /**
     * The positions in the workflow of the deadlines whose {@code met-by} field the joined data hold with a value
     * other than an empty string.
     */
    private Set<Integer> met(Map<String, @Nullable Object> whole) {
        Set<Integer> positions = new LinkedHashSet<>();
        List<Deadline> deadlines = definition.stages().deadlines();
        for (int position = 0; position < deadlines.size(); position++) {
            @Nullable String field = deadlines.get(position).metBy();
            @Nullable Object value = field == null ? null : DataField.value(whole, field);
            if (value != null && !"".equals(value)) {
                positions.add(position);
            }
        }
        return positions;
    }
}
