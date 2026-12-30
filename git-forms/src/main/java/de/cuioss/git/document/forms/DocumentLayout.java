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

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;


import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.Ulid;
import org.jspecify.annotations.Nullable;

/**
 * The data layout of a kind of document (GDR-FORMS-3): the paths of its files and the split of its data into parts.
 * <p>
 * In the following {@code <collection>} is the directory of the collection of the kind: its name below the path of the
 * logical alias of the kind ({@link Kind#path()}, GDR-FORMS-23), or its name alone for an alias at the root.
 * A document of a per-document kind and an entry of a numbered kind are stored alike, in the directory
 * {@code <collection>/<id>/} of its branch: the structured fields in {@value #DOCUMENT_FILE}, every part the schema marks
 * with {@value FormSchema#SPLIT} as {@value #PARTS_DIRECTORY}{@code /<property>.yaml}, every free-text fragment as
 * {@value #NARRATIVE_DIRECTORY}{@code /<name>.adoc}, every attached file as {@value #FILES_DIRECTORY}{@code /<ulid>.<ext>}
 * ({@link Attachment}) and, for a kind with a template, the generated output {@value #OUTPUT_FILE} (GDR-FORMS-4), which
 * the step of a save regenerates on every attempt, see {@code TransitionStep}. The id is the ULID of a document of a
 * per-document kind, on its working branch, and the running number of an entry of a numbered kind, on its collection
 * branch, beside the counter file {@code <collection>/}{@value #COUNTER_FILE} and, once the running numbers of the
 * repository are closed (GDR-FORMS-24), the closing record {@code <collection>/}{@value #CLOSED_FILE}. The running
 * number of a new entry is
 * allocated on its first save (GDR-FORMS-9, {@link RunningNumbers}); until then its directory is named by the ULID of its
 * draft, {@code <collection>/<ulid>/}, and the first save moves every file of it to {@code <collection>/<number>/}.
 * <p>
 * The top-level key {@value #RESERVED_KEY} of {@value #DOCUMENT_FILE} and of a part file is reserved: under it the
 * library keeps the state of the workflow, the attached files and the completion of a stage, outside the names a
 * schema declares.
 * <p>
 * Every name segment a caller supplies (an id, a fragment name) is checked: it is not empty and holds no {@code /} and
 * no leading {@code .}, which excludes {@code .} and {@code ..}; a refused segment is {@link FormsOutcome#INVALID}, its
 * detail naming the argument, never its value. The collection of the kind and every split property of the schema are
 * checked when the layout is created: each must be a name segment. A layout is immutable and may serve every thread.
 *
 * @since 0.1
 */
public final class DocumentLayout {

    /** The file of the structured fields of a document or entry. */
    public static final String DOCUMENT_FILE = "document.yaml";

    /** The directory of the split parts of a document or entry. */
    public static final String PARTS_DIRECTORY = "parts";

    /** The directory of the free-text fragments of a document or entry. */
    public static final String NARRATIVE_DIRECTORY = "narrative";

    /** The directory of the attached files of a document or entry. */
    public static final String FILES_DIRECTORY = "files";

    /** The counter file of a numbered kind. */
    public static final String COUNTER_FILE = ".counter";

    /**
     * The name of the file that closes the running numbers of a numbered kind in a repository (GDR-FORMS-24), beside
     * the counter file: it holds the counter the repository reached when its alias rolled over, and from the commit
     * that writes it on the repository allocates no further number.
     */
    public static final String CLOSED_FILE = ".closed";

    /** The generated output of a document or entry. */
    public static final String OUTPUT_FILE = "report.adoc";

    /**
     * The reserved top-level key of {@value #DOCUMENT_FILE} and of a part file, under which the library keeps what it
     * writes itself; no schema declares a property of this name.
     */
    public static final String RESERVED_KEY = "gdr";

    /**
     * The directory of a document or entry that is reserved to the library (GDR-FORMS-3), of the name of the reserved
     * key: only the library writes below it, a file below it is no content of the document, and the index reads
     * the status of the document there and no other file.
     */
    public static final String RESERVED_DIRECTORY = RESERVED_KEY;

    private static final String YAML = ".yaml";
    private static final String ADOC = ".adoc";

    /** The argument of the id of a document or entry, named in a refusal. */
    private static final String ID = "id";

    /** The argument of the parts of a document, named in a refusal. */
    private static final String PARTS = "parts";

    private final Kind kind;
    private final FormSchema schema;

    /**
     * Creates the layout of a kind.
     *
     * @param kind   the kind of document
     * @param schema the schema of the kind, which declares the split parts
     * @throws NullPointerException     if an argument is {@code null}
     * @throws IllegalArgumentException if the collection of the kind or a split property of the schema is no name
     *                                  segment
     */
    public DocumentLayout(Kind kind, FormSchema schema) {
        this.kind = Objects.requireNonNull(kind, "kind");
        this.schema = Objects.requireNonNull(schema, "schema");
        if (!isSegment(kind.collection())) {
            throw new IllegalArgumentException("collection: not a name segment");
        }
        for (String property : schema.splitProperties()) {
            if (!isSegment(property)) {
                throw new IllegalArgumentException(FormSchema.SPLIT + ": a split property that is no name segment");
            }
        }
    }

    /**
     * The directory of a document or entry.
     *
     * @param id the ULID of the document, the running number of the entry, or the ULID of the draft of a new entry
     * @return {@link FormsOutcome#OK} with {@code <collection>/<id>}, without a trailing {@code /}, or
     *         {@link FormsOutcome#INVALID} for an id that is no name segment
     * @throws NullPointerException if {@code id} is {@code null}
     */
    public FormsResult<String> directory(String id) {
        Objects.requireNonNull(id, ID);
        if (!isSegment(id)) {
            return invalid(ID);
        }
        return FormsResult.ok(collectionDirectory() + "/" + id);
    }

    /**
     * The path of the structured fields of a document or entry.
     *
     * @param id the ULID of the document, the running number of the entry, or the ULID of the draft of a new entry
     * @return {@link FormsOutcome#OK} with {@code <collection>/<id>/document.yaml}, or {@link FormsOutcome#INVALID}
     *         for an id that is no name segment
     * @throws NullPointerException if {@code id} is {@code null}
     */
    public FormsResult<String> document(String id) {
        return inDirectory(id, DOCUMENT_FILE);
    }

    /**
     * The directory of a document or entry that is reserved to the library.
     *
     * @param id the ULID of the document, the running number of the entry, or the ULID of the draft of a new entry
     * @return {@link FormsOutcome#OK} with {@code <collection>/<id>/gdr}, without a trailing {@code /}, or
     *         {@link FormsOutcome#INVALID} for an id that is no name segment
     * @throws NullPointerException if {@code id} is {@code null}
     */
    public FormsResult<String> reserved(String id) {
        return inDirectory(id, RESERVED_DIRECTORY);
    }

    /**
     * Whether a path lies in the reserved directory of a document or entry: below it, or at its place, as a file of
     * its name does. This is the one rule of what is the library's and no content.
     *
     * @param path      a repository-relative path
     * @param directory the directory of the document or entry, without a trailing {@code /}
     * @return whether the path is {@code <directory>/gdr} or lies below it
     */
    static boolean isReserved(String path, String directory) {
        String reserved = directory + "/" + RESERVED_DIRECTORY;
        return path.equals(reserved) || path.startsWith(reserved + "/");
    }

    /**
     * The files of a directory whose change a commit records for the document: its content and its status
     * ({@link DocumentStatus}), which a transition changes.
     *
     * @param files     the entries of the files of the directory, by their paths
     * @param directory the directory of the document or entry, without a trailing {@code /}
     * @param <V>       what an entry holds of its file
     * @return the entries outside the reserved directory and that of the status, in the order of {@code files}
     */
    static <V> Map<String, V> recorded(Map<String, V> files, String directory) {
        String status = DocumentStatus.inDirectory(directory);
        Map<String, V> recorded = new LinkedHashMap<>(files);
        recorded.keySet().removeIf(path -> isReserved(path, directory) && !path.equals(status));
        return recorded;
    }

    /**
     * The files of a directory that are content: every entry but those of the reserved directory.
     *
     * @param files     the entries of the files of the directory, by their paths
     * @param directory the directory of the document or entry, without a trailing {@code /}
     * @param <V>       what an entry holds of its file
     * @return the entries outside the reserved directory, in the order of {@code files}
     */
    static <V> Map<String, V> content(Map<String, V> files, String directory) {
        Map<String, V> content = new LinkedHashMap<>(files);
        content.keySet().removeIf(path -> isReserved(path, directory));
        return content;
    }

    /**
     * The path of a free-text fragment of a document or entry.
     *
     * @param id   the ULID of the document, the running number of the entry, or the ULID of the draft of a new entry
     * @param name the name of the fragment, without the extension
     * @return {@link FormsOutcome#OK} with {@code <collection>/<id>/narrative/<name>.adoc}, or
     *         {@link FormsOutcome#INVALID} for an argument that is no name segment
     * @throws NullPointerException if an argument is {@code null}
     */
    public FormsResult<String> narrative(String id, String name) {
        Objects.requireNonNull(name, "name");
        if (!isSegment(name)) {
            return invalid("name");
        }
        return inDirectory(id, NARRATIVE_DIRECTORY + "/" + name + ADOC);
    }

    /**
     * The path of the generated output of a document or entry.
     *
     * @param id the ULID of the document, the running number of the entry, or the ULID of the draft of a new entry
     * @return {@link FormsOutcome#OK} with {@code <collection>/<id>/report.adoc}, or {@link FormsOutcome#INVALID} for
     *         an id that is no name segment
     * @throws NullPointerException  if {@code id} is {@code null}
     * @throws IllegalStateException if the kind has no template, so no generated output
     */
    public FormsResult<String> output(String id) {
        if (!hasOutput()) {
            throw new IllegalStateException("a kind without a template has no generated output");
        }
        return inDirectory(id, OUTPUT_FILE);
    }

    /**
     * Tells whether the kind has generated output: whether it has a template.
     *
     * @return whether the kind declares a template
     */
    public boolean hasOutput() {
        return kind.template() != null;
    }

    /**
     * The path of a split part of a document or entry.
     *
     * @param id       the ULID of the document, the running number of the entry, or the ULID of the draft of a new
     *                 entry
     * @param property a property the schema marks with {@value FormSchema#SPLIT}
     * @return {@link FormsOutcome#OK} with {@code <collection>/<id>/parts/<property>.yaml}, or
     *         {@link FormsOutcome#INVALID} for an id that is no name segment or a property that is no split part
     * @throws NullPointerException if an argument is {@code null}
     */
    public FormsResult<String> part(String id, String property) {
        Objects.requireNonNull(property, "property");
        if (!schema.splitProperties().contains(property)) {
            return invalid("property");
        }
        return inDirectory(id, PARTS_DIRECTORY + "/" + property + YAML);
    }

    /**
     * The path of an attached file of a document or entry: no name a user chose appears in it.
     *
     * @param id         the ULID of the document, the running number of the entry, or the ULID of the draft of a new
     *                   entry
     * @param attachment the ULID of the attached file ({@link Attachment#id()})
     * @param extension  the extension of the file ({@link Attachment#extension()}), one to ten characters of
     *                   {@code [a-z0-9]}; {@code null} for a file without one
     * @return {@link FormsOutcome#OK} with {@code <collection>/<id>/files/<ulid>.<ext>}, or
     *         {@code <collection>/<id>/files/<ulid>} without an extension; {@link FormsOutcome#INVALID} for an id that
     *         is no name segment, an attachment that is no ULID or an extension outside its form, the detail naming the
     *         argument
     * @throws NullPointerException if {@code id} or {@code attachment} is {@code null}
     */
    public FormsResult<String> file(String id, String attachment, @Nullable String extension) {
        Objects.requireNonNull(attachment, "attachment");
        if (!Ulid.isValid(attachment)) {
            return FormsResult.of(FormsOutcome.INVALID, "attachment: not a ULID");
        }
        if (extension != null && !Attachment.isExtension(extension)) {
            return FormsResult.of(FormsOutcome.INVALID, "extension: not one to ten characters of [a-z0-9]");
        }
        return inDirectory(id, FILES_DIRECTORY + "/" + attachment + (extension == null ? "" : "." + extension));
    }

    /**
     * The path of the counter file of a numbered kind.
     *
     * @return {@code <collection>/.counter}
     * @throws IllegalStateException if the kind is per-document
     */
    public String counter() {
        if (!kind.isNumbered()) {
            throw new IllegalStateException("a per-document kind has no counter");
        }
        return collectionDirectory() + "/" + COUNTER_FILE;
    }

    /**
     * The path of the file that closes the running numbers of a numbered kind (GDR-FORMS-24).
     *
     * @return {@code <collection>/.closed}
     * @throws IllegalStateException if the kind is per-document
     */
    public String closed() {
        if (!kind.isNumbered()) {
            throw new IllegalStateException("a per-document kind has no counter");
        }
        return collectionDirectory() + "/" + CLOSED_FILE;
    }

    /**
     * Splits the data of a document into the content of {@value #DOCUMENT_FILE} and its parts: every split property the data
     * holds as an object becomes a part; every other value stays in the document.
     *
     * @param data the data of the document
     * @return the split, the document keeping the order of the data, the parts in declaration order
     * @throws NullPointerException if {@code data} is {@code null}
     */
    public Split split(Map<String, ?> data) {
        Objects.requireNonNull(data, "data");
        Map<String, @Nullable Object> document = new LinkedHashMap<>(data);
        Map<String, Map<String, @Nullable Object>> parts = new LinkedHashMap<>();
        for (String property : schema.splitProperties()) {
            if (document.get(property) instanceof Map<?, ?> part) {
                document.remove(property);
                parts.put(property, copy(part));
            }
        }
        return new Split(document, parts);
    }

    /**
     * Joins the content of {@value #DOCUMENT_FILE} and its parts back into the data of a document.
     *
     * @param document the content of {@value #DOCUMENT_FILE}
     * @param parts    the parts by property
     * @return {@link FormsOutcome#OK} with the data, the parts after the fields of the document in declaration order;
     *         the passed-on {@link StoreOutcome#MALFORMED} when the document holds a property that is also given as a
     *         part, and when the joined data are nested deeper than the nesting limit of the data model (128 levels),
     *         which a part read at that limit reaches one level below the document, the detail naming the limit
     * @throws NullPointerException     if an argument is {@code null}
     * @throws IllegalArgumentException if a part is given for a property that is no split part, or the document or a
     *                                  part holds a value outside the data model
     */
    public FormsResult<Map<String, @Nullable Object>> join(Map<String, ?> document,
            Map<String, ? extends Map<String, ?>> parts) {
        Objects.requireNonNull(document, "document");
        Objects.requireNonNull(parts, PARTS);
        for (String property : parts.keySet()) {
            if (!schema.splitProperties().contains(property)) {
                throw new IllegalArgumentException("parts: a property that is no split part");
            }
            if (document.containsKey(property)) {
                return FormsResult.passOn(StoreResult.of(StoreOutcome.MALFORMED,
                        DOCUMENT_FILE + ": holds a property that is stored as a part"));
            }
        }
        Map<String, @Nullable Object> data = new LinkedHashMap<>(document);
        for (String property : schema.splitProperties()) {
            Map<String, ?> part = parts.get(property);
            if (part != null) {
                data.put(property, copy(part));
            }
        }
        if (DataNode.nestedTooDeep(data)) {
            return FormsResult.passOn(StoreResult.of(StoreOutcome.MALFORMED,
                    DOCUMENT_FILE + ": nested deeper than " + DataNode.MAX_DEPTH + " levels, joined with its parts"));
        }
        return FormsResult.ok(data);
    }

    /**
     * Joins the decoded content of {@value #DOCUMENT_FILE} of a document or entry with the parts among its files, as an
     * index contributor reads them: every split part the files hold is decoded with the codec of its property.
     *
     * @param id       the ULID of the document or the running number of the entry
     * @param document the decoded content of {@value #DOCUMENT_FILE}
     * @param files    the files of the document by repository-relative path
     * @param codec    the codec of the kind
     * @return the joined data; empty when a part cannot be decoded or the join is refused
     */
    Optional<Map<String, @Nullable Object>> joinFiles(String id, Map<String, @Nullable Object> document,
            Map<String, byte[]> files, YamlDocumentCodec codec) {
        Map<String, Map<String, @Nullable Object>> parts = new LinkedHashMap<>();
        for (String property : schema.splitProperties()) {
            FormsResult<String> path = part(id, property);
            byte[] content = path.isOk() ? files.get(Objects.requireNonNull(path.value())) : null;
            if (content != null) {
                StoreResult<Map<String, @Nullable Object>> decoded = codec.part(property).decode(content);
                if (!decoded.isOk()) {
                    return Optional.empty();
                }
                parts.put(property, Objects.requireNonNull(decoded.value()));
            }
        }
        FormsResult<Map<String, @Nullable Object>> joined = join(document, parts);
        return joined.isOk() ? Optional.of(Objects.requireNonNull(joined.value())) : Optional.empty();
    }

    /**
     * Whether an index contributor of the kind reads a file: every file but an attached one, which it never holds in
     * memory, and one of the reserved directory other than the status ({@link DocumentStatus}), which is no data of
     * the document
     * ({@link de.cuioss.git.document.store.IndexContributor#reads(String)}).
     *
     * @param path a repository-relative path of a document or entry
     * @return {@code false} for a file below the directory {@value #FILES_DIRECTORY} and for one in the directory
     *         {@value #RESERVED_DIRECTORY} of a document or entry of the collection of the kind, the status of the
     *         document excepted
     */
    boolean isRead(String path) {
        String prefix = collectionDirectory() + "/";
        if (!path.startsWith(prefix)) {
            return true;
        }
        int slash = path.indexOf('/', prefix.length());
        if (slash < 0) {
            return true;
        }
        String directory = path.substring(0, slash);
        return !path.startsWith(FILES_DIRECTORY + "/", slash + 1)
                && (!isReserved(path, directory) || path.equals(DocumentStatus.inDirectory(directory)));
    }

    /**
     * The directory of the collection of the kind: its name below the path of the kind.
     *
     * @return {@code <path>/<collection>}, or {@code <collection>} for a kind at the root; without a trailing {@code /}
     */
    String collectionDirectory() {
        return kind.path().isEmpty() ? kind.collection() : kind.path() + "/" + kind.collection();
    }

    private FormsResult<String> inDirectory(String id, String file) {
        FormsResult<String> directory = directory(id);
        if (!directory.isOk()) {
            return directory;
        }
        return FormsResult.ok(directory.value() + "/" + file);
    }

    /** Whether a text is a name segment: not empty, no {@code /}, no leading {@code .}. */
    private static boolean isSegment(String text) {
        return !text.isEmpty() && text.indexOf('/') < 0 && text.charAt(0) != '.';
    }

    private static <T> FormsResult<T> invalid(String argument) {
        return FormsResult.of(FormsOutcome.INVALID, argument + ": not a name segment");
    }

    private static Map<String, @Nullable Object> copy(Map<?, ?> map) {
        Map<String, @Nullable Object> copy = new LinkedHashMap<>();
        map.forEach((key, value) -> copy.put((String) key, value));
        return copy;
    }

    /**
     * The data of a document split into files.
     *
     * @param document the content of {@value #DOCUMENT_FILE}
     * @param parts    the parts by property, in declaration order
     * @since 0.1
     */
    public record Split(Map<String, @Nullable Object> document, Map<String, Map<String, @Nullable Object>> parts) {

        /**
         * Checks and keeps the components; the maps keep their order.
         *
         * @param document the content of {@value #DOCUMENT_FILE}
         * @param parts    the parts by property
         * @throws NullPointerException if an argument is {@code null}
         */
        public Split {
            Objects.requireNonNull(document, "document");
            Objects.requireNonNull(parts, PARTS);
            document = Collections.unmodifiableMap(new LinkedHashMap<>(document));
            parts = Collections.unmodifiableMap(new LinkedHashMap<>(parts));
        }
    }
}
