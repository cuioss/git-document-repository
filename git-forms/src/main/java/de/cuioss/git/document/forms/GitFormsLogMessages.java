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

import de.cuioss.tools.logging.LogRecord;
import de.cuioss.tools.logging.LogRecordModel;
import lombok.experimental.UtilityClass;

/**
 * The {@link LogRecord} holder of {@code git-forms} (GDR-GEN-4). Identifiers carry the prefix {@value #PREFIX} and
 * follow the CUI ranges: INFO 1-99, WARN 100-199, ERROR 200-299. The catalogue is
 * {@code git-forms/doc/LogMessages.adoc}.
 * <p>
 * No message carries anything GDR-NFR-3 forbids: a message names a number, a directory or a commit id, never a
 * configured or entered value, a token, a password, an e-mail address or a person name.
 *
 * @since 0.1
 */
@UtilityClass
public final class GitFormsLogMessages {

    /** The prefix of every identifier of {@code git-forms}. */
    public static final String PREFIX = "GIT_FORMS";

    /**
     * Messages at level INFO.
     *
     * @since 0.1
     */
    @UtilityClass
    public static final class INFO {

        /**
         * The kinds of documents were loaded: their number and the source, {@code directory <path>} for a
         * configuration directory or {@code commit <id>} for a commit of a configuration repository, never a
         * configured value.
         */
        public static final LogRecord KINDS_LOADED = LogRecordModel.builder()
                .template("Loaded %s kinds of documents from %s")
                .prefix(PREFIX)
                .identifier(1)
                .build();

        /**
         * A transition of a workflow was performed (GDR-FORMS-5): the mechanism it maps onto and the full id of the
         * commit it wrote, the draft commit, the save commit or the version commit; never the id of the transition, a
         * state, a pseudonym or an attested value.
         */
        public static final LogRecord TRANSITION_PERFORMED = LogRecordModel.builder()
                .template("Performed a transition on the mechanism %s, commit %s")
                .prefix(PREFIX)
                .identifier(2)
                .build();

        /**
         * A transition of a workflow was not performed (GDR-FORMS-5, GDR-FORMS-7): the mechanism it maps onto, or
         * {@code none} when the transition was not found, and the name of the outcome, for example
         * {@code ACCESS_DENIED} when the access check denied a right or {@code IDENTITY_NOT_VERIFIED} when the
         * identity verification refused it; never the id of the transition, a state, a right, a pseudonym, an
         * attested value or a finding.
         */
        public static final LogRecord TRANSITION_NOT_PERFORMED = LogRecordModel.builder()
                .template("Did not perform a transition on the mechanism %s: %s")
                .prefix(PREFIX)
                .identifier(3)
                .build();
    }

    /**
     * Messages at level WARN.
     *
     * @since 0.1
     */
    @UtilityClass
    public static final class WARN {

        /**
         * The author's draft was not fully restored after a stage operation that was not performed (GDR-FORMS-5), or
         * after a transition whose draft write overtook one of the author: the mechanism it maps onto and the name of
         * what the restore did, {@code FAILED} when nothing was put
         * back because the clone could not be read or the draft write failed, {@code PARTLY_RESTORED} when a later
         * draft write changed some paths; never a path, a pseudonym, a state or a value.
         */
        public static final LogRecord RESTORE_INCOMPLETE = LogRecordModel.builder()
                .template("Did not fully restore the draft of a transition on the mechanism %s: %s")
                .prefix(PREFIX)
                .identifier(100)
                .build();

        /**
         * The draft of a closing of running numbers that was not saved could not be discarded (GDR-FORMS-24): the name
         * of the outcome of the discard; never a path, a pseudonym or a value. The draft stays unused in the clone
         * until the draft expiry deletes it.
         */
        public static final LogRecord CLOSING_DRAFT_KEPT = LogRecordModel.builder()
                .template("Did not discard the draft of a closing of running numbers that was not saved: %s")
                .prefix(PREFIX)
                .identifier(101)
                .build();
    }
}
