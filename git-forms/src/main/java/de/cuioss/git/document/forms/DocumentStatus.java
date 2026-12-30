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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;


import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.workflow.model.Instance;
import de.cuioss.workflow.model.UnitRef;
import org.jspecify.annotations.Nullable;

/**
 * The status of a document or entry (GDR-FORMS-3, GDR-FORMS-5): the file {@value #FILE} in its reserved directory,
 * which holds where the document stands in the unit of its kind, and the one place the state of a document is read
 * from.
 * <p>
 * The file is the instance of the workflow engine, written as YAML within the JSON data model of ADR-0008:
 * <pre>
 * unit: default@1
 * state: review
 * </pre>
 * {@code unit} is the id of the unit with its version and {@code state} the state the document is in. A unit of
 * {@link DocumentDialect} makes no call, so the instance has no open call: the file may name them as the empty list
 * {@code calls} and holds no other key. A file is at most {@value #MAX_BYTES} bytes. The step of a save writes the
 * file ({@link TransitionStep}); no draft holds it.
 * <p>
 * A document without the file is in the initial state of the unit. A file that cannot be decoded (too large, not
 * UTF-8, not YAML of the data model, no mapping, another key, a {@code unit} that is not {@code <id>@<version>}, a
 * {@code state} that is no string, open calls) is the passed-on {@link StoreOutcome#MALFORMED}, its detail naming the
 * file and the rule. A status of another version of the unit is read through the migrations the unit declares: a
 * state the unit has stays, a state it declares a migration from moves. A status the unit has no place for, another
 * unit or a state it neither has nor migrates, is the passed-on {@link StoreOutcome#MALFORMED} with
 * {@value TransitionGuards#UNDECLARED}.
 * The file {@value DocumentLayout#DOCUMENT_FILE} holds no state: one whose reserved key is no mapping or holds
 * {@value Reserved#STATE_KEY} is the passed-on {@link StoreOutcome#MALFORMED} with {@value #NO_STATE}. No detail
 * names a state, a unit or another value (GDR-NFR-3).
 */
final class DocumentStatus {

    /** The name of the status file in the reserved directory of a document or entry. */
    static final String FILE = "status.yaml";

    /** The largest status file that is read, in bytes. */
    static final int MAX_BYTES = 4096;

    /** The rule of a status file above its bound, after its path in the detail of a refusal. */
    static final String TOO_LARGE = "too large, more than " + MAX_BYTES + " bytes";

    /** The problem of a file of a document whose reserved key is no mapping or holds a state of its own. */
    static final String NO_STATE = Reserved.KEY + ": no mapping, or it holds " + Reserved.STATE_KEY
            + ", which lies in the status";

    /**
     * What stands before the state of a status of another unit when the unit of the kind declares a state of the same
     * name: the state is not that state of the unit. No state of a unit holds the character.
     */
    static final String ELSEWHERE = "?";

    private static final String UNIT = "unit";
    private static final String STATE = "state";
    private static final String CALLS = "calls";
    private static final Set<String> KEYS = Set.of(UNIT, STATE, CALLS);

    private static final YamlReader YAML = new YamlReader();
    private static final YamlWriter WRITER = new YamlWriter();

    private DocumentStatus() {
    }

    /**
     * The path of the status file of a document or entry.
     *
     * @param documentPath the path of its {@value DocumentLayout#DOCUMENT_FILE}
     * @return the path of {@value #FILE} in the reserved directory beside that file
     */
    static String path(String documentPath) {
        return inDirectory(documentPath.substring(0, documentPath.length() - DocumentLayout.DOCUMENT_FILE.length() - 1));
    }

    /**
     * The path of the status file in the directory of a document or entry.
     *
     * @param directory the directory, without a trailing {@code /}
     * @return the path of {@value #FILE} in its reserved directory
     */
    static String inDirectory(String directory) {
        return directory + "/" + DocumentLayout.RESERVED_DIRECTORY + "/" + FILE;
    }

    /**
     * Writes an instance as the content of a status file.
     *
     * @param instance the instance, without an open call
     * @return the content
     */
    static byte[] encode(Instance instance) {
        Map<String, Object> keys = new LinkedHashMap<>();
        keys.put(UNIT, instance.unit().id() + "@" + instance.unit().version());
        keys.put(STATE, instance.state());
        return WRITER.write(keys).getBytes(StandardCharsets.UTF_8);
    }

    /**
     * Reads the content of a status file.
     *
     * @param content the content
     * @param path    the path of the file, named in the detail of a refusal
     * @return {@link FormsOutcome#OK} with the instance, or the passed-on {@link StoreOutcome#MALFORMED}
     */
    static FormsResult<Instance> decode(byte[] content, String path) {
        if (content.length > MAX_BYTES) {
            return malformed(path + ": " + TOO_LARGE);
        }
        String text = YamlReader.decodeUtf8(content);
        if (text == null) {
            return malformed(path + ": not UTF-8");
        }
        FormsResult<Map<String, @Nullable Object>> root = YAML.readMapping(text,
                "line 1, column 1: a status that is not a mapping");
        if (!root.isOk()) {
            return malformed(path + ": " + root.detail());
        }
        Map<String, @Nullable Object> keys = Objects.requireNonNull(root.value());
        if (!KEYS.containsAll(keys.keySet())) {
            return malformed(path + ": unknown key");
        }
        @Nullable UnitRef unit = keys.get(UNIT) instanceof String named ? unitRef(named) : null;
        if (unit == null) {
            return malformed(path + ": " + UNIT + ": not <id>@<version>");
        }
        if (!(keys.get(STATE) instanceof String state) || state.isBlank()) {
            return malformed(path + ": " + STATE + ": not a non-blank string");
        }
        if (keys.containsKey(CALLS) && !(keys.get(CALLS) instanceof List<?> calls && calls.isEmpty())) {
            return malformed(path + ": " + CALLS + ": a document has no open call");
        }
        return FormsResult.ok(new Instance(unit, state, List.of()));
    }

    private static @Nullable UnitRef unitRef(String text) {
        int at = text.lastIndexOf('@');
        if (at <= 0 || at == text.length() - 1) {
            return null;
        }
        String digits = text.substring(at + 1);
        // the one spelling of a version: digits without a leading zero, few enough for an int
        if (digits.length() > 9 || digits.charAt(0) == '0'
                || !digits.chars().allMatch(character -> character >= '0' && character <= '9')) {
            return null;
        }
        return new UnitRef(text.substring(0, at), Integer.parseInt(digits));
    }

    /**
     * Reads where a document or entry stands, from files of one commit or attempt.
     *
     * @param codec        the codec of the file of the document or entry
     * @param files        reads a file by its path, empty for none
     * @param documentPath the path of {@value DocumentLayout#DOCUMENT_FILE}, named in the detail of a refusal
     * @param kind         the id of the kind of the collection, which the file may record as {@code gdr.kind}
     * @param units        the unit of the kind
     * @return {@link FormsOutcome#OK} with the instance of the status, moved to the unit as it is
     *         ({@link DocumentUnits#current}), the start of the unit without a status; the passed-on
     *         {@link StoreOutcome#MALFORMED} for a file of the document that cannot be read, that records another
     *         kind than the kind of the collection (GDR-FORMS-15) or that holds a state of its own, for a status
     *         that cannot be decoded and for one the unit has no place for
     */
    static FormsResult<Instance> read(YamlDocumentCodec codec, Function<String, Optional<byte[]>> files,
            String documentPath, String kind, DocumentUnits units) {
        Optional<String> refused = refusedDocument(codec, files.apply(documentPath), kind);
        if (refused.isPresent()) {
            return malformed(documentPath + ": " + refused.get());
        }
        String statusPath = path(documentPath);
        return of(files.apply(statusPath), statusPath, units);
    }

    /** What refuses the content of the file of a document or entry as one of its kind, nothing for no file. */
    private static Optional<String> refusedDocument(YamlDocumentCodec codec, Optional<byte[]> document, String kind) {
        if (document.isEmpty()) {
            return Optional.empty();
        }
        StoreResult<Map<String, @Nullable Object>> decoded = codec.decode(document.get());
        return decoded.isOk() ? refusal(Objects.requireNonNull(decoded.value()), kind)
                : Optional.of(String.valueOf(decoded.detail()));
    }

    /**
     * What refuses the decoded file of a document or entry as one of its kind.
     *
     * @param data the decoded file
     * @param kind the id of the kind of the collection
     * @return {@value Reserved#OTHER_KIND} for a file that records another kind, {@value #NO_STATE} for one whose
     *         reserved key is no mapping or holds a state, else empty
     */
    static Optional<String> refusal(Map<String, @Nullable Object> data, String kind) {
        if (!Reserved.recordsNoOtherKind(data, kind)) {
            return Optional.of(Reserved.OTHER_KIND);
        }
        return Reserved.holdsNoState(data) ? Optional.empty() : Optional.of(NO_STATE);
    }

    /**
     * Where a document stands by the content of its status file.
     *
     * @param status     the content of the status file, empty for none
     * @param statusPath the path of the file, named in the detail of a refusal
     * @param units      the unit of the kind
     * @return {@link FormsOutcome#OK} with the instance, the start of the unit without a status; the passed-on
     *         {@link StoreOutcome#MALFORMED} for a status that cannot be decoded and for one the unit has no place for
     */
    static FormsResult<Instance> of(Optional<byte[]> status, String statusPath, DocumentUnits units) {
        if (status.isEmpty()) {
            return FormsResult.ok(units.start());
        }
        FormsResult<Instance> decoded = decode(status.get(), statusPath);
        return decoded.isOk() ? units.current(Objects.requireNonNull(decoded.value())) : decoded;
    }

    /**
     * The state a document or entry is in, for a reader that reports it or holds it against the rules of the
     * workflow itself: as {@link #read}, but a status the unit has no place for is no refusal here. Its state is the
     * one the status names, which the unit does not declare, so the rule of the undeclared state
     * ({@link TransitionGuards#notDeclared}) answers for it.
     *
     * @param codec        the codec of the file of the document or entry
     * @param files        reads a file by its path, empty for none
     * @param documentPath the path of {@value DocumentLayout#DOCUMENT_FILE}
     * @param kind         the id of the kind of the collection
     * @param units        the unit of the kind
     * @return {@link FormsOutcome#OK} with the state; the passed-on {@link StoreOutcome#MALFORMED} for a file of the
     *         document that cannot be read as one of its kind and for a status that cannot be decoded
     */
    static FormsResult<String> state(YamlDocumentCodec codec, Function<String, Optional<byte[]>> files,
            String documentPath, String kind, DocumentUnits units) {
        Optional<String> refused = refusedDocument(codec, files.apply(documentPath), kind);
        if (refused.isPresent()) {
            return malformed(documentPath + ": " + refused.get());
        }
        String statusPath = path(documentPath);
        return stated(files.apply(statusPath), statusPath, units);
    }

    /**
     * The state the content of a status file names, see {@link #state}.
     *
     * @param status     the content of the status file, empty for none
     * @param statusPath the path of the file, named in the detail of a refusal
     * @param units      the unit of the kind
     * @return {@link FormsOutcome#OK} with the state: the initial state without a status, the state of the instance
     *         moved to the unit as it is, and for a status the unit has no place for a name the unit does not
     *         declare, the state the status names or, where the unit declares a state of that name, that name behind
     *         {@value #ELSEWHERE}; the passed-on {@link StoreOutcome#MALFORMED} for a status that cannot be decoded
     */
    static FormsResult<String> stated(Optional<byte[]> status, String statusPath, DocumentUnits units) {
        if (status.isEmpty()) {
            return FormsResult.ok(units.initialState());
        }
        FormsResult<Instance> decoded = decode(status.get(), statusPath);
        if (!decoded.isOk()) {
            return new FormsResult<>(decoded.outcome(), null, decoded.detail());
        }
        Instance instance = Objects.requireNonNull(decoded.value());
        FormsResult<Instance> current = units.current(instance);
        if (current.isOk()) {
            return FormsResult.ok(Objects.requireNonNull(current.value()).state());
        }
        return FormsResult.ok(units.states().contains(instance.state()) ? ELSEWHERE + instance.state()
                : instance.state());
    }

    /**
     * The data of a document as a template and a condition read them: with the state of the status under the
     * reserved key, where no file holds it.
     *
     * @param data  the decoded file of the document or entry
     * @param state the state of its status
     * @return a copy of the data with the state in the block of the reserved key
     */
    static Map<String, @Nullable Object> withState(Map<String, @Nullable Object> data, String state) {
        Map<String, @Nullable Object> copy = new LinkedHashMap<>(data);
        Reserved.put(copy, Reserved.STATE_KEY, state);
        return copy;
    }

    private static <T> FormsResult<T> malformed(String detail) {
        return FormsResult.passOn(StoreResult.of(StoreOutcome.MALFORMED, detail));
    }
}
