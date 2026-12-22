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

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;


import de.cuioss.git.document.forms.DocumentTransitions.Definition;
import de.cuioss.git.document.store.DocumentCollection;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.IndexContributor;
import de.cuioss.git.document.store.StoreIndex;
import de.cuioss.git.document.store.StoreResult;
import org.jspecify.annotations.Nullable;

/**
 * The stages of one kind of document (GDR-FORMS-5): the status of every {@link Stage} of its workflow, derived from the
 * data of a document joined with its parts and never stored apart from them.
 * <p>
 * A stage whose {@code when} does not hold for the data is {@link StageStatus#NOT_APPLICABLE}; otherwise it is
 * {@link StageStatus#COMPLETED} when its part holds {@code gdr.completion}, and {@link StageStatus#OPEN} else. A
 * predecessor is done when it is completed or does not apply. {@link #openStages(Map)} lists the open applicable stages,
 * which the transition out of the initial state and every finalize refuse with {@link FormsOutcome#STAGES_OPEN}
 * (GDR-FORMS-2); {@link #openPredecessors(Stage, Map)} lists the open predecessors of a stage, which refuse its
 * {@code complete}.
 * <p>
 * The application registers {@link #contributor()} for the collection of the kind when it opens its
 * {@link StoreIndex}; it keeps of every document only its state, the status per stage and, for a kind with a name
 * field, its name (GDR-FORMS-14), never other data. An instance
 * holds no state of its own beyond the definition and may serve every thread.
 *
 * @since 0.1
 */
public final class Stages {

    /**
     * The key that records the completion of a stage in its part, under the reserved key of the part:
     * {@code gdr.completion: {at, by}}.
     */
    public static final String COMPLETION = "completion";

    private final Definition definition;
    private final DocumentCollection collection;
    private final DocumentLayout layout;
    private final YamlDocumentCodec codec;

    /**
     * Creates the stages of a kind.
     *
     * @param definition the kind, its schema, its workflow and its template
     * @throws NullPointerException     if {@code definition} is {@code null}
     * @throws IllegalArgumentException if the collection or the layout of the kind cannot be created
     */
    public Stages(Definition definition) {
        this.definition = Objects.requireNonNull(definition, "definition");
        Kind kind = definition.kind();
        StoreResult<DocumentCollection> named = DocumentCollection.of(kind.collection(),
                kind.isNumbered() ? DocumentCollection.Kind.NUMBERED : DocumentCollection.Kind.PER_DOCUMENT);
        if (!named.isOk()) {
            throw new IllegalArgumentException("collection: " + named.detail());
        }
        this.collection = Objects.requireNonNull(named.value());
        this.layout = new DocumentLayout(kind, definition.schema());
        this.codec = new YamlDocumentCodec(definition.schema());
    }

    /**
     * The status of every stage of the workflow for the data of a document.
     *
     * @param data the data of the document joined with its parts
     * @return the status per stage name, in the order of the workflow, unmodifiable
     * @throws NullPointerException if {@code data} is {@code null}
     */
    public Map<String, StageStatus> status(Map<String, ?> data) {
        Objects.requireNonNull(data, "data");
        Map<String, StageStatus> status = new LinkedHashMap<>();
        for (Stage stage : definition.workflow().stages()) {
            status.put(stage.name(), status(stage, data));
        }
        return Collections.unmodifiableMap(status);
    }

    /**
     * The status of one stage for the data of a document.
     *
     * @param stage a stage
     * @param data  the data of the document joined with its parts
     * @return the status of the stage
     * @throws NullPointerException if an argument is {@code null}
     */
    public static StageStatus status(Stage stage, Map<String, ?> data) {
        Objects.requireNonNull(stage, "stage");
        Objects.requireNonNull(data, "data");
        Condition when = stage.when();
        if (when != null && !when.holds(data)) {
            return StageStatus.NOT_APPLICABLE;
        }
        return data.get(stage.part()) instanceof Map<?, ?> part && Reserved.has(part, COMPLETION)
                ? StageStatus.COMPLETED
                : StageStatus.OPEN;
    }

    /**
     * The open applicable stages of a document.
     *
     * @param data the data of the document joined with its parts
     * @return the names of the open stages, in the order of the workflow, unmodifiable; empty when none is open
     * @throws NullPointerException if {@code data} is {@code null}
     */
    public List<String> openStages(Map<String, ?> data) {
        return openStages(definition.workflow().stages(), data);
    }

    /** The names of the open stages among {@code stages} on the data, in the order given; shared with {@link StageChecks}. */
    static List<String> openStages(List<Stage> stages, Map<String, ?> data) {
        Objects.requireNonNull(data, "data");
        List<String> open = new ArrayList<>();
        for (Stage stage : stages) {
            if (status(stage, data) == StageStatus.OPEN) {
                open.add(stage.name());
            }
        }
        return List.copyOf(open);
    }

    /**
     * The open predecessors of a stage: those of its {@code after} that are neither completed nor not applicable.
     *
     * @param stage a stage of the workflow
     * @param data  the data of the document joined with its parts
     * @return the names of the open predecessors, in the order of the workflow, unmodifiable; empty when every
     *         predecessor is done
     * @throws NullPointerException if an argument is {@code null}
     */
    public List<String> openPredecessors(Stage stage, Map<String, ?> data) {
        return openPredecessors(definition.workflow().stages(), stage, data);
    }

    /** The names of the open predecessors of {@code stage} among {@code stages}; shared with {@link StageChecks}. */
    static List<String> openPredecessors(List<Stage> stages, Stage stage, Map<String, ?> data) {
        Objects.requireNonNull(stage, "stage");
        Objects.requireNonNull(data, "data");
        List<String> open = new ArrayList<>();
        for (Stage candidate : stages) {
            if (stage.after().contains(candidate.name()) && status(candidate, data) == StageStatus.OPEN) {
                open.add(candidate.name());
            }
        }
        return List.copyOf(open);
    }

    /**
     * The contributor to register for the collection of the kind: it decodes the file of the document, joins it with
     * its parts and keeps its state (the initial state when the file has no {@code gdr.state}), the status per
     * stage and the name the file holds in the name field of the kind ({@link FormSchema#titleProperty()},
     * GDR-FORMS-14). A document without its file is left out; a file or a part that cannot be decoded, a file whose
     * reserved key is no mapping or holds a state that is no string, and a file that records another kind than the
     * kind of the collection (GDR-FORMS-15) is kept as {@link Entry#unreadable()}. The contributor reads
     * no attached file ({@link IndexContributor#reads(String)}), so the index holds none in memory.
     *
     * @return the contributor
     */
    public IndexContributor<Entry> contributor() {
        return new IndexContributor<>() {

            @Override
            public @Nullable Entry contribute(Document document) {
                return entryOf(document);
            }

            @Override
            public boolean reads(String path) {
                return layout.isRead(path);
            }
        };
    }

    /** The entry of one document for the index, as {@link #contributor()} describes it. */
    private @Nullable Entry entryOf(IndexContributor.Document document) {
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
            return Entry.unreadable();
        }
        Map<String, @Nullable Object> data = Objects.requireNonNull(decoded.value());
        Optional<String> state = Reserved.state(data, definition.workflow().initialState());
        if (state.isEmpty() || !Reserved.recordsNoOtherKind(data, definition.kind().id())) {
            return Entry.unreadable();
        }
        @Nullable String name = definition.schema().titleOf(data);
        Optional<Map<String, @Nullable Object>> joined = layout.joinFiles(key.id(), data, document.files(), codec);
        return joined.map(values -> new Entry(state.get(), status(values), name)).orElseGet(Entry::unreadable);
    }

    /**
     * The value the index keeps for a document of the kind: its state, the status per stage and its name, nothing
     * else.
     * <p>
     * The name is data of the document, kept so that a list or a search result shows it without reading the document
     * again. {@link #toString()} leaves it out, so an entry that reaches a log message or a detail carries no name
     * (GDR-NFR-3).
     *
     * @param state  the current state, or {@code null} when a file cannot be decoded, its {@code gdr.state} is no
     *               string or it records another kind than the kind of its collection
     * @param status the status per stage name, in the order of the workflow
     * @param name   the value of the name field of the kind (GDR-FORMS-14), or {@code null} for a kind without a name
     *               field, a document that holds no string there and a document that cannot be read
     * @since 0.1
     */
    public record Entry(@Nullable String state, Map<String, StageStatus> status, @Nullable String name) {

        /**
         * Copies the status, keeping its order.
         *
         * @param state  the state
         * @param status the status per stage
         * @param name   the name
         * @throws NullPointerException if {@code status}, a name of a stage or a status is {@code null}
         */
        public Entry {
            Objects.requireNonNull(status, "status");
            Map<String, StageStatus> copy = new LinkedHashMap<>();
            status.forEach((stage, value) -> copy.put(Objects.requireNonNull(stage, "name"),
                    Objects.requireNonNull(value, "status")));
            status = Collections.unmodifiableMap(copy);
        }

        /**
         * The entry of a document whose file or a part of it cannot be read.
         *
         * @return the entry, without state and status
         */
        public static Entry unreadable() {
            return new Entry(null, Map.of(), null);
        }

        /**
         * The text form of the entry, without its name.
         *
         * @return the state and the status per stage; the name never
         */
        @Override
        public String toString() {
            return "Entry[state=" + state + ", status=" + status + "]";
        }
    }
}
