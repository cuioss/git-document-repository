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

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;


import org.jspecify.annotations.Nullable;

/**
 * The reserved key of a stored file (GDR-FORMS-3): the one top-level key, {@value DocumentLayout#RESERVED_KEY}, under
 * which the library keeps what it writes itself into the data of a document, outside the names a schema declares.
 * <p>
 * The value of the key is a mapping, the block. In {@value DocumentLayout#DOCUMENT_FILE} the block holds
 * {@code gdr.kind}, the id of the kind of the document (GDR-FORMS-15), and {@value #FILES_KEY}, the attached files by
 * their ULID ({@link Attachment}); in the file of a split
 * part it holds {@code gdr.completion}, the completion of the stage of that part. A schema declares no property of that name ({@link FormSchema#parse(String, byte[])} refuses one), and the
 * validator never sees the block ({@link #without}); a template and a condition see the data with it. A block that is
 * no mapping holds no key.
 */
final class Reserved {

    /** The reserved key. */
    static final String KEY = DocumentLayout.RESERVED_KEY;

    /** The key of the id of the kind in the block of {@value DocumentLayout#DOCUMENT_FILE}. */
    static final String KIND_KEY = "kind";

    /**
     * The problem of a file that records another kind than the kind of its collection; it names neither the recorded
     * kind nor the kind of the collection.
     */
    static final String OTHER_KIND = KEY + "." + KIND_KEY + ": not the kind of the collection";

    /**
     * The key of the current state: no file holds it (the state lies in the status, {@link DocumentStatus}), and the
     * data a template and a condition read carry it under the reserved key, taken from the status.
     */
    static final String STATE_KEY = "state";

    /** The key of the attached files in the block of {@value DocumentLayout#DOCUMENT_FILE}. */
    static final String FILES_KEY = "files";

    private static final String NO_MAPPING = ": no mapping";

    private Reserved() {
    }

    /**
     * Whether the block of data holds a key.
     *
     * @param data a decoded file, or a part of joined data
     * @param key  a key of the block
     * @return whether the data hold the block as a mapping with the key
     */
    static boolean has(Map<?, ?> data, String key) {
        return data.get(KEY) instanceof Map<?, ?> block && block.containsKey(key);
    }

    /**
     * The value of a key of the block.
     *
     * @param data a decoded file, or a part of joined data
     * @param key  a key of the block
     * @return the value, or {@code null} when the data hold no block, the block is no mapping or it holds no such key
     */
    static @Nullable Object get(Map<?, ?> data, String key) {
        return data.get(KEY) instanceof Map<?, ?> block ? block.get(key) : null;
    }

    /**
     * A mutable copy of the block of data.
     *
     * @param data a decoded file, or a part of joined data
     * @return the copy, empty when the data hold no block or the block is no mapping
     */
    static Map<String, @Nullable Object> block(Map<?, ?> data) {
        Map<String, @Nullable Object> copy = new LinkedHashMap<>();
        if (data.get(KEY) instanceof Map<?, ?> block) {
            block.forEach((key, value) -> copy.put((String) key, value));
        }
        return copy;
    }

    /**
     * A mutable copy of the attached files of {@value DocumentLayout#DOCUMENT_FILE} by their ULID.
     *
     * @param data the decoded file
     * @return the copy of {@value #FILES_KEY} of the block, empty when the block holds none as a mapping
     */
    static Map<String, @Nullable Object> files(Map<?, ?> data) {
        Map<String, @Nullable Object> files = new LinkedHashMap<>();
        if (get(data, FILES_KEY) instanceof Map<?, ?> held) {
            held.forEach((id, entry) -> files.put((String) id, entry));
        }
        return files;
    }

    /**
     * The problem of a file whose block, or whose attached files in it, are no mapping: {@link #block} and
     * {@link #files} read nothing of what is there. Attached files of {@code null} hold nothing and are no problem.
     *
     * @param data the decoded file
     * @return the problem, naming the key and never a value, or empty
     */
    static Optional<String> noMappingOfFiles(Map<?, ?> data) {
        if (data.containsKey(KEY) && !(data.get(KEY) instanceof Map<?, ?>)) {
            return Optional.of(KEY + NO_MAPPING);
        }
        @Nullable Object files = get(data, FILES_KEY);
        return files == null || files instanceof Map<?, ?> ? Optional.empty()
                : Optional.of(KEY + "." + FILES_KEY + NO_MAPPING);
    }

    /**
     * Sets a key of the block of data, creating the block when the data hold none; the block is replaced by a copy, so
     * the mapping the data held is not changed.
     *
     * @param data  a mutable decoded file or part
     * @param key   a key of the block
     * @param value the value
     */
    static void put(Map<String, @Nullable Object> data, String key, @Nullable Object value) {
        Map<String, @Nullable Object> block = block(data);
        block.put(key, value);
        data.put(KEY, block);
    }

    /**
     * Removes a key of the block of data, and the block with its last key; the block is replaced by a copy.
     *
     * @param data a mutable decoded file or part
     * @param key  a key of the block
     */
    static void remove(Map<String, @Nullable Object> data, String key) {
        if (!has(data, key)) {
            return;
        }
        Map<String, @Nullable Object> block = block(data);
        block.remove(key);
        if (block.isEmpty()) {
            data.remove(KEY);
        } else {
            data.put(KEY, block);
        }
    }

    /**
     * Whether the data of {@value DocumentLayout#DOCUMENT_FILE} hold no state of their own: the state of a document
     * lies in its status ({@link DocumentStatus}), never under the reserved key.
     *
     * @param data the decoded file
     * @return {@code false} when the block is no mapping or holds {@value #STATE_KEY}
     */
    static boolean holdsNoState(Map<?, ?> data) {
        if (!data.containsKey(KEY)) {
            return true;
        }
        return data.get(KEY) instanceof Map<?, ?> block && !block.containsKey(STATE_KEY);
    }

    /**
     * Whether the data of {@value DocumentLayout#DOCUMENT_FILE} record no other kind than the kind of their collection
     * (GDR-FORMS-15): they hold no {@code gdr.kind}, which the next save writes, or they hold the id of the kind.
     *
     * @param data the decoded file
     * @param kind the id of the kind of the collection
     * @return {@code false} when the block holds the key with any other value, one that is no string included
     */
    static boolean recordsNoOtherKind(Map<?, ?> data, String kind) {
        return !has(data, KIND_KEY) || kind.equals(get(data, KIND_KEY));
    }

    /**
     * The data without the block, as the validator sees them: without the reserved key at the top level and in every
     * split part.
     *
     * @param data  the data of a document joined with its parts
     * @param parts the split properties of the schema
     * @return a read-only view of the data when they hold no block, otherwise a copy without it; a part is copied only
     *         when it holds a block
     */
    static Map<String, @Nullable Object> without(Map<String, ?> data, Collection<String> parts) {
        boolean inParts = parts.stream()
                .anyMatch(part -> data.get(part) instanceof Map<?, ?> held && held.containsKey(KEY));
        if (!data.containsKey(KEY) && !inParts) {
            return Collections.unmodifiableMap(data);
        }
        Map<String, @Nullable Object> visible = new LinkedHashMap<>(data);
        visible.remove(KEY);
        for (String part : parts) {
            if (visible.get(part) instanceof Map<?, ?> held && held.containsKey(KEY)) {
                Map<Object, @Nullable Object> copy = new LinkedHashMap<>(held);
                copy.remove(KEY);
                visible.put(part, copy);
            }
        }
        return visible;
    }
}
