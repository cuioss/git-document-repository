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

/**
 * The status of a {@link Stage} of a document (GDR-FORMS-5), derived from its data by {@link Stages} and never stored
 * apart from them.
 *
 * @since 0.1
 */
public enum StageStatus {

    /** The stage does not apply: its {@code when} does not hold for the data. It counts as done for its successors. */
    NOT_APPLICABLE("not-applicable"),

    /** The stage applies and its part holds no {@value Stages#COMPLETION}. */
    OPEN("open"),

    /** The stage applies and its part holds {@value Stages#COMPLETION}, written by {@code complete}. */
    COMPLETED("completed");

    private final String spelling;

    StageStatus(String spelling) {
        this.spelling = spelling;
    }

    /**
     * The spelling of the status: {@code not-applicable}, {@code open} or {@code completed}.
     *
     * @return the spelling
     */
    public String spelling() {
        return spelling;
    }

    /**
     * Whether the status counts as done for a successor: a completed stage and one that does not apply.
     *
     * @return whether the stage is done
     */
    public boolean done() {
        return this != OPEN;
    }
}
