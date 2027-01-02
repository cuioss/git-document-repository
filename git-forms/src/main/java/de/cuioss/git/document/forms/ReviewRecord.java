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


import org.jspecify.annotations.Nullable;

/**
 * One verdict a person gave on one revision of a document or entry (GDR-FORMS-20): a file of its reserved directory,
 * written by the acts {@code approve} and {@code changes} of the review the library ships.
 * <p>
 * The record is a file of a pushed branch, so whoever may push can forge it; {@link VerifyFourEyes} holds it against
 * the commits. The note is text of a person and appears in no log line, no detail and no commit message (GDR-NFR-3).
 *
 * @param id       the ULID of the record, the name of its file
 * @param by       the pseudonym of the person
 * @param at       the instant of the call
 * @param verdict  the verdict
 * @param note     what the person wrote, or {@code null}
 * @param revision the revision the verdict was given on ({@link DocumentRevision#revision()})
 * @since 0.1
 */
public record ReviewRecord(String id, String by, Instant at, Verdict verdict, @Nullable String note,
String revision) {

    /**
     * Checks the components.
     *
     * @param id       the ULID of the record
     * @param by       the pseudonym
     * @param at       the instant
     * @param verdict  the verdict
     * @param note     the note, or {@code null}
     * @param revision the revision
     * @throws NullPointerException if a component other than {@code note} is {@code null}
     */
    public ReviewRecord {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(by, "by");
        Objects.requireNonNull(at, "at");
        Objects.requireNonNull(verdict, "verdict");
        Objects.requireNonNull(revision, "revision");
    }

    /**
     * What a person said about a revision. The set is closed.
     *
     * @since 0.1
     */
    public enum Verdict {

        /** The revision may be finalized, as far as this person is concerned. */
        APPROVAL("approval"),

        /** The revision is not to be finalized: its content is to change. */
        CHANGES("changes");

        private final String fileName;

        Verdict(String fileName) {
            this.fileName = fileName;
        }

        /**
         * The word of the verdict in the file of a record.
         *
         * @return the word
         */
        public String fileName() {
            return fileName;
        }
    }
}
