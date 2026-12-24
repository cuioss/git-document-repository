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


import de.cuioss.git.document.forms.DocumentTransitions.Definition;
import de.cuioss.git.document.store.DocumentCollection;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.IndexContributor;
import de.cuioss.git.document.store.StoreResult;
import org.jspecify.annotations.Nullable;

/**
 * The index contributor of one kind (GDR-FORMS-11): it builds the {@link DocumentEntry} of every document or entry of
 * the collection of the kind from the kind's schema and workflow.
 * <p>
 * It decodes the file of the document, joins it with its parts and keeps the state (the initial state when the file
 * has no {@code gdr.state}), the name the file holds in the name field ({@link FormSchema#titleProperty()}), the
 * status per stage ({@link Stages#status(Stage, Map)}), the string values of the top-level fields the {@code field}
 * rules of the workflow name, the positions of the deadlines whose {@code when} does not hold and of those whose
 * {@code met-by} field is set, and the values of the tag fields, never other data. A document without its file is left
 * out; a file or a part that cannot be decoded, a file whose reserved key is no mapping or holds a state that is no
 * string, and a file that records another kind than the kind of the collection (GDR-FORMS-15) gives
 * {@link DocumentEntry#unreadable()}. The contributor reads no attached file ({@link IndexContributor#reads(String)}),
 * so the index holds none in memory.
 * <p>
 * The tag fields are the locations the schema's evaluation annotates with {@code "format": "gdr-tag"}
 * ({@link LinkFields#collectTags}). Only a kind whose schema declares that format is evaluated; stored data the schema
 * does not accept have no annotations, so the tags of such a document are unknown and its entry holds {@code null} for
 * them. An instance holds no state beyond the definition and may serve every thread.
 */
final class DocumentEntries implements IndexContributor<DocumentEntry> {

    private final Definition definition;
    private final DocumentCollection collection;
    private final DocumentLayout layout;
    private final YamlDocumentCodec codec;
    private final SchemaValidator validator = new SchemaValidator();
    private final Set<String> dateFields;

    /**
     * Creates the contributor of a kind.
     *
     * @param definition the kind, its schema and its workflow
     * @throws IllegalArgumentException if the collection or the layout of the kind cannot be created
     */
    DocumentEntries(Definition definition) {
        this.definition = definition;
        this.collection = collection(definition.kind());
        this.layout = new DocumentLayout(definition.kind(), definition.schema());
        this.codec = new YamlDocumentCodec(definition.schema());
        Set<String> fields = new LinkedHashSet<>();
        for (Deadline deadline : definition.workflow().deadlines()) {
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
                kind.isNumbered() ? DocumentCollection.Kind.NUMBERED : DocumentCollection.Kind.PER_DOCUMENT);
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
        Optional<String> state = Reserved.state(data, definition.workflow().initialState());
        if (state.isEmpty() || !Reserved.recordsNoOtherKind(data, definition.kind().id())) {
            return DocumentEntry.unreadable();
        }
        Optional<Map<String, @Nullable Object>> joined = layout.joinFiles(key.id(), data, document.files(), codec);
        if (joined.isEmpty()) {
            return DocumentEntry.unreadable();
        }
        Map<String, @Nullable Object> whole = joined.get();
        return new DocumentEntry(state.get(), definition.schema().titleOf(data), stages(whole), keptFields(data),
                notHolding(whole), met(whole), tags(whole).orElse(null));
    }

    @Override
    public boolean reads(String path) {
        return layout.isRead(path);
    }

    /** The status of every stage of the workflow for the joined data, in the order of the workflow. */
    private Map<String, StageStatus> stages(Map<String, @Nullable Object> whole) {
        Map<String, StageStatus> status = new LinkedHashMap<>();
        for (Stage stage : definition.workflow().stages()) {
            status.put(stage.name(), Stages.status(stage, whole));
        }
        return status;
    }

    /** The values of the fields the {@code field} rules name, each only when the file holds it as a string. */
    private Map<String, String> keptFields(Map<String, @Nullable Object> data) {
        Map<String, String> kept = new LinkedHashMap<>();
        for (String field : dateFields) {
            if (data.get(field) instanceof String value) {
                kept.put(field, value);
            }
        }
        return kept;
    }

    /** The positions in the workflow of the deadlines whose {@code when} does not hold for the joined data. */
    private Set<Integer> notHolding(Map<String, @Nullable Object> whole) {
        Set<Integer> positions = new LinkedHashSet<>();
        List<Deadline> deadlines = definition.workflow().deadlines();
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
        List<Deadline> deadlines = definition.workflow().deadlines();
        for (int position = 0; position < deadlines.size(); position++) {
            @Nullable String field = deadlines.get(position).metBy();
            @Nullable Object value = field == null ? null : whole.get(field);
            if (value != null && !"".equals(value)) {
                positions.add(position);
            }
        }
        return positions;
    }

    /**
     * The values of the tag fields of the joined data: none for a schema without a tag field, empty for data the
     * schema does not accept, whose tag fields no annotation tells.
     */
    private Optional<List<String>> tags(Map<String, @Nullable Object> whole) {
        if (!definition.schema().declaresTags()) {
            return Optional.of(List.of());
        }
        SchemaValidator.Evaluation evaluation = validator.evaluate(definition.schema(), whole);
        if (!(evaluation.validation() instanceof ValidationResult.Valid)) {
            return Optional.empty();
        }
        return Optional.of(
                LinkFields.collectTags(whole, evaluation.formats()).stream().map(LinkFields.Field::text).toList());
    }
}
