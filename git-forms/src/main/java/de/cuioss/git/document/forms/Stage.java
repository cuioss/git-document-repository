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

import java.util.List;
import java.util.Objects;


import org.jspecify.annotations.Nullable;

/**
 * A stage within a document (GDR-FORMS-5), as the file of the stages and deadlines of a kind declares it under
 * {@code stages} ({@link StageSet}): one tab of a process,
 * bound to one split part of the schema, completed after its predecessors and only when its condition holds.
 * <p>
 * The status of a stage is derived from the data of the document joined with its parts by {@link Stages}: a stage whose
 * {@code when} does not hold does not apply ({@link StageStatus#NOT_APPLICABLE}); otherwise it is
 * {@link StageStatus#COMPLETED} when its part holds the key {@code gdr.completion}, and {@link StageStatus#OPEN}
 * else. The operations {@code complete} and {@code reopen} of {@link DocumentTransitions} write and remove that key.
 *
 * @param name      the name of the stage, unique in its workflow; a configured name, never data; written in the
 *                  trailer {@code Stage} of the commits of its operations
 * @param part      the top-level split property of the schema whose part the stage owns
 * @param after     the names of the stages it comes after, its predecessors, in file order
 * @param when      the condition under which the stage applies, or {@code null} for a stage that always applies
 * @param narrative the names of the narrative fragments that belong to the stage, in file order
 * @param complete  what {@code complete} requires of its caller (GDR-FORMS-5, GDR-FORMS-7)
 * @param reopen    what {@code reopen} requires of its caller (GDR-FORMS-5, GDR-FORMS-7)
 * @since 0.1
 */
public record Stage(String name, String part, List<String> after, @Nullable Condition when, List<String> narrative,
Requirements complete, Requirements reopen) {

    /**
     * Checks and copies the components.
     *
     * @param name      the name
     * @param part      the part
     * @param after     the predecessors
     * @param when      the condition, or {@code null}
     * @param narrative the fragment names
     * @param complete  what {@code complete} requires
     * @param reopen    what {@code reopen} requires
     * @throws NullPointerException if a component other than {@code when}, or a name of a list, is {@code null}
     */
    public Stage {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(part, "part");
        after = List.copyOf(Objects.requireNonNull(after, "after"));
        narrative = List.copyOf(Objects.requireNonNull(narrative, "narrative"));
        Objects.requireNonNull(complete, "complete");
        Objects.requireNonNull(reopen, "reopen");
    }

    /**
     * What an operation on a stage requires of its caller, as the mapping {@code complete} or {@code reopen} of the
     * stage declares it.
     *
     * @param stepUp whether the operation requires identity verification ({@code step-up}, GDR-FORMS-7)
     * @param right  the right a caller needs for the operation ({@code right}, GDR-FORMS-5), an opaque name the
     *               library never interprets, or {@code null} for an operation open to every caller
     * @since 0.1
     */
    public record Requirements(boolean stepUp, @Nullable String right) {

        /** An operation that requires nothing: no identity verification and no right. */
        public static final Requirements NONE = new Requirements(false, null);

        /**
         * Checks the components.
         *
         * @param stepUp whether identity verification is required
         * @param right  the right, or {@code null}
         * @throws IllegalArgumentException if {@code right} is blank
         */
        public Requirements {
            if (right != null && right.isBlank()) {
                throw new IllegalArgumentException("right: blank");
            }
        }
    }
}
