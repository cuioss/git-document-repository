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
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;


import de.cuioss.git.document.core.GitTreeEdit;
import org.jspecify.annotations.Nullable;

/**
 * The check of the attached files of a document or entry on a save (GDR-FORMS-3): the entries
 * {@value DocumentLayout#DOCUMENT_FILE} holds under {@code gdr.files} against the files the attempt holds below
 * {@value DocumentLayout#FILES_DIRECTORY}.
 * <p>
 * Every entry is a mapping of a display name, a media type and a size, keyed by the ULID of its file
 * ({@link Attachment}); every entry has its file, {@code files/<ulid>.<ext>} with the extension of its display name,
 * and every file has its entry. The check reads the names of the files only, never a content, so no attached file is
 * held in memory; the size of an entry is the length its upload declared and the store checked, and is not compared
 * again. A violation names a JSON Pointer and a rule, never a display name (GDR-NFR-3).
 */
final class AttachmentChecks {

    /** The pointer of the attached files in the data. */
    static final String POINTER = "/" + Reserved.KEY + "/" + Reserved.FILES_KEY;

    /** The message of files that are no mapping, and of an entry that is no entry of an attached file. */
    static final String NOT_AN_ENTRY = "attachment: not an entry of a name, a media type and a size by its ULID";

    /** The message of an entry whose file the attempt does not hold. */
    static final String NO_FILE = "attachment: no file of this entry";

    /** The message of a file below {@value DocumentLayout#FILES_DIRECTORY} that no entry names. */
    static final String NO_ENTRY = "attachment: a file without an entry";

    /** The message for a file below the directory of the attached files that is no regular or executable file. */
    static final String NOT_A_FILE = "attachment: not a regular file";

    private AttachmentChecks() {
    }

    /**
     * Checks the entries of the attached files against the files of an attempt.
     *
     * @param data  the data of the attempt, which hold the entries under the reserved key
     * @param files the names of the files the attempt holds below the directory of the attached files, relative to it
     * @return the violations, none when every entry has its file and every file its entry
     */
    static List<Violation> violations(Map<String, ?> data, Collection<String> files) {
        List<Violation> violations = new ArrayList<>();
        Set<String> unnamed = new LinkedHashSet<>(files);
        @Nullable Object held = Reserved.get(data, Reserved.FILES_KEY);
        if (held != null && !(held instanceof Map<?, ?>)) {
            return List.of(new Violation(POINTER, NOT_AN_ENTRY));
        }
        if (held instanceof Map<?, ?> entries) {
            for (Map.Entry<?, ?> entry : entries.entrySet()) {
                Optional<Attachment> read = Attachment.read(entry.getKey(), entry.getValue());
                if (read.isEmpty()) {
                    violations.add(new Violation(POINTER, NOT_AN_ENTRY));
                } else if (!unnamed.remove(fileName(read.get()))) {
                    violations.add(new Violation(POINTER + "/" + read.get().id(), NO_FILE));
                }
            }
        }
        if (!unnamed.isEmpty()) {
            violations.add(new Violation(POINTER, NO_ENTRY));
        }
        return violations;
    }

    /**
     * Checks the entries of the attached files against the files of an attempt and the modes of those files: a file
     * that is neither a regular nor an executable file, a symbolic link for example, cannot be opened as an attached
     * file and is a violation, whatever its entry says. No content is read.
     *
     * @param data  the data of the attempt, which hold the entries under the reserved key
     * @param files the mode per name of the files the attempt holds below the directory of the attached files,
     *              relative to it
     * @return the violations of {@link #violations(Map, Collection)}, and one with {@value #NOT_A_FILE} when a file has
     *         another mode
     */
    static List<Violation> violations(Map<String, ?> data, Map<String, GitTreeEdit.Mode> files) {
        List<Violation> violations = new ArrayList<>(violations(data, files.keySet()));
        if (files.values().stream().anyMatch(
                mode -> mode != GitTreeEdit.Mode.REGULAR_FILE && mode != GitTreeEdit.Mode.EXECUTABLE_FILE)) {
            violations.add(new Violation(POINTER, NOT_A_FILE));
        }
        return violations;
    }

    /** The name of the stored file of an attached file: its ULID, with the extension of its display name. */
    static String fileName(Attachment attachment) {
        return attachment.extension().map(extension -> attachment.id() + "." + extension).orElse(attachment.id());
    }
}
