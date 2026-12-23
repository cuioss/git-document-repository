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


import de.cuioss.git.document.forms.DocumentTransitions.Definition;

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
 * The index keeps the status per stage of every document in its library index entry
 * ({@link DocumentEntry#stages()}, built by {@link DocumentIndex#contributor}), and the document search finds the
 * documents with an open stage ({@link DocumentQuery#withOpenStages}). An instance holds no state of its own beyond
 * the definition and may serve every thread.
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

    /**
     * Creates the stages of a kind.
     *
     * @param definition the kind, its schema, its workflow and its template
     * @throws NullPointerException if {@code definition} is {@code null}
     */
    public Stages(Definition definition) {
        this.definition = Objects.requireNonNull(definition, "definition");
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
}
