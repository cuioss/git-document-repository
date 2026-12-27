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
package de.cuioss.git.document.directory;

import de.cuioss.tools.logging.LogRecord;
import de.cuioss.tools.logging.LogRecordModel;

/**
 * The {@link LogRecord} holder of {@code git-directory} (GDR-GEN-4). Identifiers carry the prefix {@value #PREFIX} and
 * follow the CUI ranges: INFO 1-99, WARN 100-199, ERROR 200-299. The catalogue is
 * {@code git-directory/doc/LogMessages.adoc}.
 * <p>
 * No message carries anything GDR-NFR-3 forbids: a message names a repository alias, a commit id, a number, a
 * repository-relative path, a rule or a class name, never a name, a subject, an e-mail address or a configured value.
 * The path of a refused catalog entry file named like an id holds that id, since an entry file is named by its id;
 * GDR-DIR-1 therefore requires that no id is a person's name or e-mail address.
 *
 * @since 0.1
 */
public final class GitDirectoryLogMessages {

    /** The prefix of every identifier of {@code git-directory}. */
    public static final String PREFIX = "GIT_DIRECTORY";

    private GitDirectoryLogMessages() {
    }

    /**
     * Messages at level INFO.
     *
     * @since 0.1
     */
    public static final class INFO {

        /**
         * The catalogs were read from the tip of {@code main} of the directory's repository: the alias, the commit id
         * and the number of catalogs.
         */
        public static final LogRecord CATALOGS_LOADED = LogRecordModel.builder()
                .template("Loaded the catalogs of repository %s at commit %s: %s catalogs")
                .prefix(PREFIX)
                .identifier(1)
                .build();

        /**
         * The person directory {@code git} was read from the tip of {@code main} of the persons' repository: the alias,
         * the commit id, the number of entries and the number of erased pseudonyms.
         */
        public static final LogRecord PERSONS_LOADED = LogRecordModel.builder()
                .template("Loaded the person directory of repository %s at commit %s: %s entries, %s erased pseudonyms")
                .prefix(PREFIX)
                .identifier(2)
                .build();

        /**
         * A write of the person directory {@code git} was saved onto {@code main}: the operation, the alias of the
         * persons' repository, the pseudonym of the entry and the commit id; never a name, a subject or a subject hash.
         */
        public static final LogRecord PERSON_SAVED = LogRecordModel.builder()
                .template("Saved by %s in repository %s the entry of %s at commit %s")
                .prefix(PREFIX)
                .identifier(3)
                .build();

        private INFO() {
        }
    }

    /**
     * Messages at level WARN.
     *
     * @since 0.1
     */
    public static final class WARN {

        /**
         * An entry was left out of a read, a person entry, an item of {@code erasures.yaml} or a catalog entry whose
         * {@code id} or {@code name} is no string: its repository-relative path, or the fixed text
         * {@code persons/(file name is no pseudonym)} for a file whose name is no pseudonym, and the rule it violates,
         * with the position of the item for a file of several.
         */
        public static final LogRecord ENTRY_SKIPPED = LogRecordModel.builder()
                .template("Skipped the entry %s: %s")
                .prefix(PREFIX)
                .identifier(100)
                .build();

        /**
         * A file was refused as a whole: the alias, its repository-relative path and the rule it violates; also a
         * catalog of a checked save that lacks an entry of the tip, with its list file or directory as the path and a
         * rule that names no id.
         */
        public static final LogRecord FILE_REFUSED = LogRecordModel.builder()
                .template("Refused in repository %s the file %s: %s")
                .prefix(PREFIX)
                .identifier(101)
                .build();

        /**
         * A re-read failed and the directory is marked stale, so every read answers unavailable until the next
         * successful read of {@code main}: the alias, what was read and the class name or rule of the failure; also
         * logged when the local {@code main} of the person directory's clone still lacks a commit a save reported
         * saved, the rule naming that commit id.
         */
        public static final LogRecord LOAD_FAILED = LogRecordModel.builder()
                .template("Could not read in repository %s the %s, marking the directory stale: %s")
                .prefix(PREFIX)
                .identifier(102)
                .build();

        /**
         * Two entries hold the same subject hash: the two repository-relative paths; the first in path order is used.
         */
        public static final LogRecord SUBJECT_HASH_DUPLICATE = LogRecordModel.builder()
                .template("The entries %s and %s hold the same subject hash, using the first")
                .prefix(PREFIX)
                .identifier(103)
                .build();

        /**
         * An entry file that was left out does not tell whose it is: no YAML and no subject hash in its text, a mapping
         * with a confirmation date and no subject hash or with a malformed one, or a file that is too large. Its repository-relative path,
         * or the fixed text {@code persons/(file name is no pseudonym)} for a file whose name is no pseudonym. Until the
         * file is repaired, a first login of its person is taken for that of a new one.
         */
        public static final LogRecord ENTRY_OWNER_UNKNOWN = LogRecordModel.builder()
                .template("The skipped entry %s does not tell whose it is, a login of its person creates a second entry")
                .prefix(PREFIX)
                .identifier(104)
                .build();

        private WARN() {
        }
    }
}
