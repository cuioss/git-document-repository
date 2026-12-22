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

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;


import org.jspecify.annotations.Nullable;

/**
 * The merge of the file of a document or entry that a transition writes onto the tip of an attempt (GDR-FORMS-5).
 * <p>
 * The inputs are three decoded documents: TIP, the file on the tip the attempt commits on; DRAFT, the file the draft
 * stages; and BASE, the file the draft started from. A top-level key the draft <em>changed</em> is one whose value in
 * DRAFT differs from BASE (compared deeply), one DRAFT added, or one DRAFT deleted. The result is TIP, with the value
 * of DRAFT for every key the draft changed (or without the key when DRAFT deleted it), every other key keeping its TIP
 * value. So a transition that changes only the state writes exactly TIP with the new state, and a concurrent change of
 * another writer on the tip is never undone by the draft's copy of an untouched field. Without a file on the tip the
 * result is DRAFT.
 * <p>
 * The reserved key {@value DocumentLayout#RESERVED_KEY} is never compared as a whole (GDR-FORMS-3). Its block in the
 * result is the block of TIP, an empty one without a file on the tip, with {@value Reserved#KIND_KEY} set to the id of
 * the kind (GDR-FORMS-15), {@value Reserved#STATE_KEY} set to the state the transition writes and
 * {@value Reserved#FILES_KEY} merged by the same rule per attached file: the entries of TIP, with the entry of DRAFT
 * for every ULID the draft changed against BASE, and without {@value Reserved#FILES_KEY} when no entry is left. So two
 * writers that attach different files both keep theirs, and a draft never writes another key of the block: the kind a
 * draft names is never taken.
 */
final class StateMerge {

    private StateMerge() {
    }

    /**
     * Merges the file a transition writes.
     *
     * @param tip   the file on the tip of the attempt, decoded; {@code null} when the tip holds no file
     * @param draft the file the draft stages, decoded
     * @param base  the file the draft started from, decoded; empty when there was none
     * @param kind  the id of the kind of the document or entry, which the save records
     * @param state the state the transition writes
     * @return the merged document, a new mutable map
     */
    static Map<String, @Nullable Object> merge(@Nullable Map<String, @Nullable Object> tip,
            Map<String, @Nullable Object> draft, Map<String, @Nullable Object> base, String kind, String state) {
        Map<String, @Nullable Object> held = tip == null ? draft : tip;
        Map<String, @Nullable Object> result = new LinkedHashMap<>(held);
        Map<String, @Nullable Object> files = Reserved.files(held);
        if (tip != null) {
            Set<String> keys = new LinkedHashSet<>(draft.keySet());
            keys.addAll(base.keySet());
            keys.remove(Reserved.KEY);
            takeChanged(result, draft, base, keys);
            Map<String, @Nullable Object> draftFiles = Reserved.files(draft);
            Map<String, @Nullable Object> baseFiles = Reserved.files(base);
            Set<String> ids = new LinkedHashSet<>(draftFiles.keySet());
            ids.addAll(baseFiles.keySet());
            takeChanged(files, draftFiles, baseFiles, ids);
        }
        Map<String, @Nullable Object> block = tip == null ? new LinkedHashMap<>() : Reserved.block(tip);
        block.put(Reserved.KIND_KEY, kind);
        block.put(Reserved.STATE_KEY, state);
        @Nullable Object malformed = malformedFiles(held, draft);
        if (malformed != null) {
            // kept as it is, so the check of the attached files refuses the save at the entries
            block.put(Reserved.FILES_KEY, malformed);
        } else if (files.isEmpty()) {
            block.remove(Reserved.FILES_KEY);
        } else {
            block.put(Reserved.FILES_KEY, files);
        }
        result.put(Reserved.KEY, block);
        return result;
    }

    /**
     * The entries of the attached files of the first of the given files that holds them as something else than a
     * mapping, which no merge per id can read.
     *
     * @return the value, or {@code null} when each file holds a mapping or no entries
     */
    private static @Nullable Object malformedFiles(Map<String, @Nullable Object> held,
            Map<String, @Nullable Object> draft) {
        for (Map<String, @Nullable Object> file : List.of(held, draft)) {
            @Nullable Object entries = Reserved.get(file, Reserved.FILES_KEY);
            if (entries != null && !(entries instanceof Map<?, ?>)) {
                return entries;
            }
        }
        return null;
    }

    /** Takes into the result the draft's value of every key the draft changed against the base. */
    private static void takeChanged(Map<String, @Nullable Object> result, Map<String, @Nullable Object> draft,
            Map<String, @Nullable Object> base, Set<String> keys) {
        for (String key : keys) {
            if (changed(draft, base, key)) {
                take(result, draft, key);
            }
        }
    }

    /** Whether the draft changed a key: added, deleted, or a value that differs from the base. */
    private static boolean changed(Map<String, @Nullable Object> draft, Map<String, @Nullable Object> base,
            String key) {
        boolean inDraft = draft.containsKey(key);
        if (inDraft != base.containsKey(key)) {
            return true;
        }
        return inDraft && !Objects.equals(draft.get(key), base.get(key));
    }

    /** Takes the draft's value of a key into the result, or removes the key the draft deleted. */
    private static void take(Map<String, @Nullable Object> result, Map<String, @Nullable Object> draft, String key) {
        if (draft.containsKey(key)) {
            result.put(key, draft.get(key));
        } else {
            result.remove(key);
        }
    }
}
