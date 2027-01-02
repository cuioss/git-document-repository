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

import java.nio.charset.StandardCharsets;
import java.time.DateTimeException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;


import de.cuioss.git.document.forms.ReviewRecord.Verdict;
import de.cuioss.git.document.store.SaveStep;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.Ulid;
import org.jspecify.annotations.Nullable;

/**
 * The files of the verdicts of a review (GDR-FORMS-20): one file {@code <ulid>.yaml} per verdict in the directory
 * {@value #DIRECTORY} of the reserved directory of a document or entry, so two verdicts given at the same time are two
 * files and neither replaces the other.
 * <pre>
 * by: p-4711
 * at: 2026-03-01T09:30:00Z
 * verdict: approval
 * note: Checked against the plan.
 * revision: 9f2c...
 * </pre>
 * A file the library did not write in this form is refused, its detail naming the file and the rule and never a value
 * (GDR-NFR-3): a verdict nobody can read is neither counted nor passed over.
 */
final class ReviewRecords {

    /** The name of the directory of the records in the reserved directory. */
    static final String DIRECTORY = "reviews";

    /** The longest note, in characters. */
    static final int MAX_NOTE_LENGTH = 10_000;

    /** The largest file that is read, in bytes: a note of {@value #MAX_NOTE_LENGTH} characters, escaped, fits. */
    static final int MAX_BYTES = 131_072;

    private static final String SUFFIX = ".yaml";

    private static final String BY = "by";
    private static final String AT = "at";
    private static final String VERDICT = "verdict";
    private static final String NOTE = "note";
    private static final String REVISION = "revision";
    private static final Set<String> KEYS = Set.of(BY, AT, VERDICT, NOTE, REVISION);

    private static final YamlReader YAML = new YamlReader();
    private static final YamlWriter WRITER = new YamlWriter();

    private ReviewRecords() {
    }

    /**
     * The directory of the records of a document or entry.
     *
     * @param directory the directory of the document or entry, without a trailing {@code /}
     * @return the directory of its records
     */
    static String inDirectory(String directory) {
        return directory + "/" + DocumentLayout.RESERVED_DIRECTORY + "/" + DIRECTORY;
    }

    /**
     * The path of a record.
     *
     * @param directory the directory of the document or entry
     * @param id        the ULID of the record
     * @return the path of its file
     */
    static String path(String directory, String id) {
        return inDirectory(directory) + "/" + id + SUFFIX;
    }

    /**
     * Whether a note can be recorded: it is not blank, at most {@value #MAX_NOTE_LENGTH} characters, and text that
     * UTF-8 can hold.
     *
     * @param note the note
     * @return whether a record takes it
     */
    static boolean isNote(String note) {
        return !note.isBlank() && note.length() <= MAX_NOTE_LENGTH
                && StandardCharsets.UTF_8.newEncoder().canEncode(note);
    }

    /**
     * Writes a record as the content of its file.
     *
     * @param held the record
     * @return the content
     */
    static byte[] encode(ReviewRecord held) {
        Map<String, Object> keys = new LinkedHashMap<>();
        keys.put(BY, held.by());
        keys.put(AT, held.at().toString());
        keys.put(VERDICT, held.verdict().fileName());
        @Nullable String note = held.note();
        if (note != null) {
            keys.put(NOTE, note);
        }
        keys.put(REVISION, held.revision());
        return WRITER.write(keys).getBytes(StandardCharsets.UTF_8);
    }

    /**
     * Reads the records of a document or entry from the tip of an attempt, or from a saved commit read as one.
     *
     * @param files     the files
     * @param directory the directory of the document or entry
     * @return {@link FormsOutcome#OK} with the records in the order in which they were given, or the passed-on
     *         {@link StoreOutcome#MALFORMED} for a file that is no record
     */
    static FormsResult<List<ReviewRecord>> read(SaveStep.Attempt files, String directory) {
        List<ReviewRecord> records = new ArrayList<>();
        for (String path : files.tipBlobIds(inDirectory(directory)).keySet()) {
            FormsResult<ReviewRecord> held = at(files, path, directory);
            if (!held.isOk()) {
                return new FormsResult<>(held.outcome(), null, held.detail());
            }
            records.add(Objects.requireNonNull(held.value()));
        }
        records.sort(Comparator.comparing(ReviewRecord::at).thenComparing(ReviewRecord::id));
        return FormsResult.ok(List.copyOf(records));
    }

    /**
     * Reads one record.
     *
     * @param files     the files
     * @param path      the path of a file below the directory of the records
     * @param directory the directory of the document or entry
     * @return {@link FormsOutcome#OK} with the record, or the passed-on {@link StoreOutcome#MALFORMED} for a file that
     *         is none
     */
    static FormsResult<ReviewRecord> at(SaveStep.Attempt files, String path, String directory) {
        String name = path.substring(inDirectory(directory).length() + 1);
        String id = name.endsWith(SUFFIX) ? name.substring(0, name.length() - SUFFIX.length()) : name;
        return name.endsWith(SUFFIX) && Ulid.isValid(id)
                ? decode(files.tipContent(path).orElse(new byte[0]), path, id)
                : malformed(path + ": not the name of a record");
    }

    /** Reads the content of the file of a record. */
    static FormsResult<ReviewRecord> decode(byte[] content, String path, String id) {
        if (content.length > MAX_BYTES) {
            return malformed(path + ": too large, more than " + MAX_BYTES + " bytes");
        }
        @Nullable String text = YamlReader.decodeUtf8(content);
        if (text == null) {
            return malformed(path + ": not UTF-8");
        }
        FormsResult<Map<String, @Nullable Object>> root = YAML.readMapping(text,
                "line 1, column 1: a record that is not a mapping");
        if (!root.isOk()) {
            return malformed(path + ": " + root.detail());
        }
        Map<String, @Nullable Object> keys = Objects.requireNonNull(root.value());
        if (!KEYS.containsAll(keys.keySet())) {
            return malformed(path + ": unknown key");
        }
        if (!(keys.get(BY) instanceof String by) || by.isBlank()) {
            return malformed(path + ": " + BY + ": not a non-blank string");
        }
        Optional<Instant> at = instant(keys.get(AT));
        if (at.isEmpty()) {
            return malformed(path + ": " + AT + ": not an instant");
        }
        Optional<Verdict> verdict = Arrays.stream(Verdict.values())
                .filter(each -> each.fileName().equals(keys.get(VERDICT))).findFirst();
        if (verdict.isEmpty()) {
            return malformed(path + ": " + VERDICT + ": not a verdict");
        }
        if (!(keys.get(REVISION) instanceof String revision) || !ContentRevision.isRevision(revision)) {
            return malformed(path + ": " + REVISION + ": not a revision");
        }
        @Nullable Object note = keys.get(NOTE);
        if (keys.containsKey(NOTE) && !(note instanceof String written && isNote(written))) {
            return malformed(path + ": " + NOTE + ": not a note");
        }
        return FormsResult.ok(new ReviewRecord(id, by, at.get(), verdict.get(), (String) note, revision));
    }

    private static Optional<Instant> instant(@Nullable Object value) {
        if (!(value instanceof String text)) {
            return Optional.empty();
        }
        try {
            return Optional.of(Instant.parse(text));
        } catch (DateTimeException _) {
            return Optional.empty();
        }
    }

    private static <T> FormsResult<T> malformed(String detail) {
        return FormsResult.passOn(StoreResult.of(StoreOutcome.MALFORMED, detail));
    }
}
