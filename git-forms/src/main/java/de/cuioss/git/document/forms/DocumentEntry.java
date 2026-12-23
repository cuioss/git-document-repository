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

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;


import org.jspecify.annotations.Nullable;

/**
 * The library index entry of a document or an entry of a numbered kind (GDR-FORMS-11): the one value the index of
 * {@code git-store} keeps per document of a kind, built by {@link DocumentIndex#contributor} from the kind's schema and
 * workflow. It carries what a list, the deadlines ({@link Deadlines}) and the document search ({@link DocumentIndex})
 * read without opening the document again: its state, its name, the status of every stage, what the deadlines of the
 * workflow need, and its tags.
 * <p>
 * The name, the values of the deadline fields and the tags are data of the document. {@link #toString()} leaves them
 * out, so an entry that reaches a log message or a detail carries none of them (GDR-NFR-3).
 *
 * @param state          the current state; {@code null} for a document that cannot be read: a file or part that
 *                       cannot be decoded, a {@code gdr.state} that is no string, or a file that records another kind
 *                       than the kind of its collection (GDR-FORMS-15)
 * @param name           the value of the name field of the kind (GDR-FORMS-14); {@code null} for a kind without a name
 *                       field, a document that holds no string there and a document that cannot be read
 * @param stages         the status per stage name, in the order of the workflow (GDR-FORMS-5)
 * @param deadlineFields the string value of every top-level field a {@code field} rule of the workflow names that the
 *                       document holds as a string (GDR-FORMS-6)
 * @param notHolding     the positions in {@link Workflow#deadlines()}, counted from 0, of the deadlines whose condition
 *                       does not hold for the document, which give it no deadline
 * @param met            the positions in {@link Workflow#deadlines()}, counted from 0, of the deadlines whose
 *                       {@code met-by} field the document holds with a value other than an empty string
 * @param tags           the values of the tag fields of the document (GDR-FORMS-10), in the order of the schema's
 *                       evaluation, as stored and not checked again; empty for a kind whose schema declares no tag
 *                       field; {@code null} when the tag fields cannot be told, because the stored data do not match
 *                       the schema, and for a document that cannot be read
 * @since 0.1
 */
public record DocumentEntry(@Nullable String state, @Nullable String name, Map<String, StageStatus> stages,
Map<String, String> deadlineFields, Set<Integer> notHolding, Set<Integer> met, @Nullable List<String> tags) {

    private static final DocumentEntry UNREADABLE = new DocumentEntry(null, null, Map.of(), Map.of(), Set.of(),
            Set.of(), null);

    /**
     * Copies the collections, the stages in their order.
     *
     * @param state          the state
     * @param name           the name
     * @param stages         the status per stage
     * @param deadlineFields the deadline fields
     * @param notHolding     the positions of the deadlines whose condition does not hold
     * @param met            the positions of the deadlines whose {@code met-by} field is set
     * @param tags           the tags
     * @throws NullPointerException if {@code stages}, {@code deadlineFields}, {@code notHolding} or {@code met}, or a
     *                              key, value, position or tag in one of the collections, is {@code null}
     */
    public DocumentEntry {
        Objects.requireNonNull(stages, "stages");
        Map<String, StageStatus> copy = new LinkedHashMap<>();
        stages.forEach((stage, status) -> copy.put(Objects.requireNonNull(stage, "stage"),
                Objects.requireNonNull(status, "status")));
        stages = Collections.unmodifiableMap(copy);
        deadlineFields = Map.copyOf(Objects.requireNonNull(deadlineFields, "deadlineFields"));
        notHolding = Set.copyOf(Objects.requireNonNull(notHolding, "notHolding"));
        met = Set.copyOf(Objects.requireNonNull(met, "met"));
        tags = tags == null ? null : List.copyOf(tags);
    }

    /**
     * The entry of a document whose file or a part of it cannot be read.
     *
     * @return the entry, without state, name, stages, deadline data and tags
     */
    public static DocumentEntry unreadable() {
        return UNREADABLE;
    }

    /**
     * Tells whether the document could be read.
     *
     * @return whether the entry holds a state
     */
    public boolean isReadable() {
        return state != null;
    }

    /**
     * Renders the state, the stages, the names of the deadline fields, the positions and the number of tags, never a
     * name, a value or a tag (GDR-NFR-3).
     *
     * @return the rendering
     */
    @Override
    public String toString() {
        List<String> held = tags;
        return "DocumentEntry[state=" + state + ", stages=" + stages + ", deadlineFields=" + deadlineFields.keySet()
                + ", notHolding=" + notHolding + ", met=" + met + ", tags="
                + (held == null ? "unknown" : String.valueOf(held.size())) + "]";
    }
}
