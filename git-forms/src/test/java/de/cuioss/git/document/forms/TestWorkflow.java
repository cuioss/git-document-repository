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

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;


import de.cuioss.workflow.model.Instance;
import de.cuioss.workflow.model.UnitRef;
import org.jspecify.annotations.Nullable;

/**
 * The workflow of a kind in a test: the unit of its states and transitions and the file of its stages and deadlines,
 * with the status a fixture seeds for a document that is to stand in a state.
 *
 * @param units  the unit
 * @param stages the stages and deadlines
 */
record TestWorkflow(DocumentUnits units, StageSet stages) {

    /** The id every unit of a test has, so a seeded status names the unit of its kind. */
    static final String UNIT_ID = "default";

    /** The lines of a unit before its header clauses and its start state. */
    static final String HEAD = """
            ---
            type: document
            ---
            workflow default version 1 format 1
            scope document
            """;

    /** The path a test names its unit by; a refusal names it. */
    static final String UNIT_PATH = "workflows/w.cwf";

    /** The path a test names its stages and deadlines by; a refusal names it. */
    static final String STAGES_PATH = "workflows/w-stages.yaml";

    /**
     * The workflow of a test that is not about the review: the states of the default unit, each transition declared by
     * the unit itself, so {@code approve} finalizes without a verdict.
     */
    private static final String PLAIN = """
            start draft

            state draft
                link next save [noop] ()
                    mechanism save
                    do doc.perform
                        performed -> draft
                link next edit [noop] ()
                    mechanism intermediate-save
                    do doc.perform
                        performed -> draft
                link next submit [noop] ()
                    do doc.perform
                        performed -> review

            state review
                link next save [noop] ()
                    mechanism save
                    do doc.perform
                        performed -> review
                link next approve [noop] ()
                    do doc.perform
                        performed -> approved
                link next rework [noop] ()
                    do doc.perform
                        performed -> draft

            state approved
                finalized
                link next revise [noop] ()
                    do doc.perform
                        performed -> draft
                link next supersede [noop] ()
                    do doc.perform
                        performed -> superseded

            state superseded terminal superseded success
                finalized
            """;

    /** The workflow of a test that is not about the review, with the default deadlines. */
    static TestWorkflow defaults() {
        return new TestWorkflow(of(PLAIN).units(), StageSet.defaultStages());
    }

    /** The text of a unit of the id {@value #UNIT_ID} from its header clauses, its start state and its states. */
    static String text(String body) {
        return HEAD + body;
    }

    /** A workflow without stages and deadlines from the body of its unit ({@link #text}), asserted to be read. */
    static TestWorkflow of(String body) {
        return of(body, null);
    }

    /** A workflow from the body of its unit ({@link #text}) and its stages and deadlines, asserted to be read. */
    static TestWorkflow of(String body, @Nullable String stages) {
        var parsed = parse(body, stages);
        assertTrue(parsed.isOk(), () -> "the workflow is read: " + parsed.detail());
        return Objects.requireNonNull(parsed.value());
    }

    /** Reads a workflow from the body of its unit ({@link #text}) and its stages and deadlines, or the first refusal. */
    static FormsResult<TestWorkflow> parse(String body, @Nullable String stages) {
        var units = DocumentUnits.parse(UNIT_PATH, text(body).getBytes(StandardCharsets.UTF_8));
        if (!units.isOk()) {
            return new FormsResult<>(units.outcome(), null, units.detail());
        }
        if (stages == null) {
            return FormsResult.ok(new TestWorkflow(Objects.requireNonNull(units.value()), StageSet.none()));
        }
        var read = StageSet.parse(STAGES_PATH, stages.getBytes(StandardCharsets.UTF_8));
        if (!read.isOk()) {
            return new FormsResult<>(read.outcome(), null, read.detail());
        }
        return FormsResult.ok(new TestWorkflow(Objects.requireNonNull(units.value()),
                Objects.requireNonNull(read.value())));
    }

    /** The definition of a kind with this workflow through {@link DocumentDefinition#of}, as it answers. */
    FormsResult<DocumentDefinition> definition(Kind kind, FormSchema schema, @Nullable DocumentTemplate template) {
        return DocumentDefinition.of(kind, schema, units, stages, template);
    }

    /** The content of the status of a document in a state of a unit of the id {@value #UNIT_ID}, version 1. */
    static byte[] status(String state, String... editors) {
        return DocumentStatus.encode(new DocumentStatus.Held(
                new Instance(new UnitRef(UNIT_ID, 1), state, List.of()), List.of(editors)));
    }

    /** The path of the status of a document or entry from the path of its file. */
    static String statusPath(String documentPath) {
        return DocumentStatus.path(documentPath);
    }

    /**
     * The files of a document or entry that stands in a state: its file and its status.
     *
     * @param documentPath the path of the file of the document or entry
     * @param document     the content of that file, which names no state
     * @param state        the state, or {@code null} for a document without a status, which is in the initial state
     * @return the files by their paths, the file of the document first; the map can be added to
     */
    static Map<String, byte[]> stored(String documentPath, byte[] document, @Nullable String state) {
        Map<String, byte[]> files = new LinkedHashMap<>();
        files.put(documentPath, document);
        if (state != null) {
            files.put(statusPath(documentPath), status(state));
        }
        return files;
    }
}
