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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;


import de.cuioss.git.document.store.Ulid;
import org.jspecify.annotations.Nullable;

/**
 * A file attached to a document or entry (GDR-FORMS-3): what {@value DocumentLayout#DOCUMENT_FILE} holds of it under
 * the reserved key, as the entry {@code gdr.files.<id>} with the keys {@value #NAME_KEY}, {@value #MEDIA_TYPE_KEY} and
 * {@value #SIZE_KEY}.
 * <p>
 * The file itself is stored as {@code files/<id>.<ext>} ({@link DocumentLayout#file}); its path holds the ULID and the
 * extension only, never the display name, which is content like every other field. The display name is one to
 * {@value #MAX_NAME_LENGTH} characters (code points) without a control character or an unpaired surrogate, otherwise
 * free text. The extension
 * is the text after the last {@code .} of the display name, lower-cased, when it is one to ten characters of
 * {@code [a-z0-9]}; a name without such an extension gives a file without one. The media type is what the uploader
 * declared: one to {@value #MAX_NAME_LENGTH} characters without a control character or an unpaired surrogate,
 * not checked against the content.
 * {@link #toString()} renders the id and the size only, never the name (GDR-NFR-3).
 *
 * @param id        the ULID of the attached file
 * @param name      the display name
 * @param mediaType the declared media type
 * @param size      the size of the content in bytes
 * @since 0.1
 */
public record Attachment(String id, String name, String mediaType, long size) {

    /** The most characters, counted as code points, of a display name and of a media type. */
    public static final int MAX_NAME_LENGTH = 255;

    /** The key of the display name in the entry of an attached file. */
    public static final String NAME_KEY = "name";

    /** The key of the media type in the entry of an attached file. */
    public static final String MEDIA_TYPE_KEY = "media-type";

    /** The key of the size in bytes in the entry of an attached file. */
    public static final String SIZE_KEY = "size";

    /** The detail of data whose attached files cannot be listed. */
    static final String NOT_A_LIST = "gdr.files: not a mapping of attached files";

    /** The name of the argument with the media type, as a refusal names it. */
    private static final String MEDIA_TYPE = "mediaType";

    private static final String NOT_A_TEXT =
            ": not 1 to 255 characters without a control character or an unpaired surrogate";

    private static final Pattern EXTENSION = Pattern.compile("[a-z0-9]{1,10}");

    /**
     * Checks the components.
     *
     * @param id        the ULID
     * @param name      the display name
     * @param mediaType the media type
     * @param size      the size in bytes
     * @throws NullPointerException     if {@code id}, {@code name} or {@code mediaType} is {@code null}
     * @throws IllegalArgumentException if a component is outside its form; {@link #of} returns the same refusal as a
     *                                  result
     */
    public Attachment {
        Optional<String> problem = problem(Objects.requireNonNull(id, "id"), Objects.requireNonNull(name, "name"),
                Objects.requireNonNull(mediaType, MEDIA_TYPE), size);
        if (problem.isPresent()) {
            throw new IllegalArgumentException(problem.get());
        }
    }

    /**
     * Creates an attached file from values a caller supplies.
     *
     * @param id        the ULID
     * @param name      the display name
     * @param mediaType the media type
     * @param size      the size in bytes
     * @return {@link FormsOutcome#OK} with the attached file, or {@link FormsOutcome#INVALID} whose detail names the
     *         argument and the rule, never a value: {@code id: not a ULID}, {@code name: not 1 to 255 characters
     *         without a control character or an unpaired surrogate}, {@code mediaType: not 1 to 255 characters without
     *         a control character or an unpaired surrogate} or {@code size: negative}
     * @throws NullPointerException if {@code id}, {@code name} or {@code mediaType} is {@code null}
     */
    public static FormsResult<Attachment> of(String id, String name, String mediaType, long size) {
        Optional<String> problem = problem(Objects.requireNonNull(id, "id"), Objects.requireNonNull(name, "name"),
                Objects.requireNonNull(mediaType, MEDIA_TYPE), size);
        return problem.<FormsResult<Attachment>>map(detail -> FormsResult.of(FormsOutcome.INVALID, detail))
                .orElseGet(() -> FormsResult.ok(new Attachment(id, name, mediaType, size)));
    }

    /**
     * The extension of the stored file: the text after the last {@code .} of the display name, lower-cased, when it is
     * one to ten characters of {@code [a-z0-9]}.
     *
     * @return the extension without the dot, or empty for a display name without such an extension
     */
    public Optional<String> extension() {
        int dot = name.lastIndexOf('.');
        if (dot < 0) {
            return Optional.empty();
        }
        String extension = name.substring(dot + 1).toLowerCase(Locale.ROOT);
        return isExtension(extension) ? Optional.of(extension) : Optional.empty();
    }

    /**
     * The entry of the attached file as {@value DocumentLayout#DOCUMENT_FILE} holds it under {@code gdr.files.<id>}.
     *
     * @return a new mapping with {@value #NAME_KEY}, {@value #MEDIA_TYPE_KEY} and {@value #SIZE_KEY}
     */
    public Map<String, @Nullable Object> entry() {
        Map<String, @Nullable Object> entry = new LinkedHashMap<>();
        entry.put(NAME_KEY, name);
        entry.put(MEDIA_TYPE_KEY, mediaType);
        entry.put(SIZE_KEY, size);
        return entry;
    }

    /**
     * Lists the attached files the data of a document hold under the reserved key.
     *
     * @param data the data of a document or entry, {@value DocumentLayout#DOCUMENT_FILE} alone or joined with its parts
     * @return {@link FormsOutcome#OK} with the attached files in the order of the data, none for data without them;
     *         {@link FormsOutcome#INVALID} for files that are no mapping or an entry outside its form, the detail naming
     *         the rule only, {@code gdr.files: not a mapping of attached files}
     * @throws NullPointerException if {@code data} is {@code null}
     */
    public static FormsResult<List<Attachment>> list(Map<String, ?> data) {
        Objects.requireNonNull(data, "data");
        @Nullable Object files = Reserved.get(data, Reserved.FILES_KEY);
        if (files == null) {
            return FormsResult.ok(List.of());
        }
        if (!(files instanceof Map<?, ?> entries)) {
            return FormsResult.of(FormsOutcome.INVALID, NOT_A_LIST);
        }
        List<Attachment> attachments = new ArrayList<>();
        for (Map.Entry<?, ?> entry : entries.entrySet()) {
            Optional<Attachment> read = read(entry.getKey(), entry.getValue());
            if (read.isEmpty()) {
                return FormsResult.of(FormsOutcome.INVALID, NOT_A_LIST);
            }
            attachments.add(read.get());
        }
        return FormsResult.ok(List.copyOf(attachments));
    }

    /**
     * Reads one entry of the attached files.
     *
     * @param id    the key of the entry
     * @param value the value of the entry
     * @return the attached file, or empty for a key that is no ULID or a value outside the form of an entry: a
     *         mapping of exactly the three keys with a display name, a media type and a size of their forms
     */
    static Optional<Attachment> read(@Nullable Object id, @Nullable Object value) {
        if (!(id instanceof String ulid) || !(value instanceof Map<?, ?> entry) || entry.size() != 3
                || !(entry.get(NAME_KEY) instanceof String name)
                || !(entry.get(MEDIA_TYPE_KEY) instanceof String mediaType)) {
            return Optional.empty();
        }
        @Nullable Object size = entry.get(SIZE_KEY);
        if (!(size instanceof Long) && !(size instanceof Integer)) {
            return Optional.empty();
        }
        long bytes = ((Number) size).longValue();
        return problem(ulid, name, mediaType, bytes).isPresent() ? Optional.empty()
                : Optional.of(new Attachment(ulid, name, mediaType, bytes));
    }

    /** Whether a text is an extension of a stored file: one to ten characters of {@code [a-z0-9]}. */
    static boolean isExtension(String extension) {
        return EXTENSION.matcher(extension).matches();
    }

    /** The detail of the first component outside its form, naming the argument and the rule; empty when all fit. */
    private static Optional<String> problem(String id, String name, String mediaType, long size) {
        if (!Ulid.isValid(id)) {
            return Optional.of("id: not a ULID");
        }
        if (!isText(name)) {
            return Optional.of("name" + NOT_A_TEXT);
        }
        if (!isText(mediaType)) {
            return Optional.of(MEDIA_TYPE + NOT_A_TEXT);
        }
        return size < 0 ? Optional.of("size: negative") : Optional.empty();
    }

    /**
     * Whether a text is one to {@value #MAX_NAME_LENGTH} code points without a control character or an unpaired
     * surrogate. {@link YamlDocumentCodec#encode(java.util.Map)} throws for such a surrogate.
     */
    private static boolean isText(String text) {
        return !text.isEmpty() && text.codePointCount(0, text.length()) <= MAX_NAME_LENGTH
                && text.codePoints().noneMatch(codePoint -> Character.isISOControl(codePoint)
                || Character.getType(codePoint) == Character.SURROGATE);
    }

    /**
     * Renders the id and the size only: the display name and the media type are content (GDR-NFR-3).
     *
     * @return the rendering
     */
    @Override
    public String toString() {
        return "Attachment[id=" + id + ", size=" + size + "]";
    }
}
