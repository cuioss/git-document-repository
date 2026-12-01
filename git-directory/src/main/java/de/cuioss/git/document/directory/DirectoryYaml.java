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

import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;


import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import org.jspecify.annotations.Nullable;
import org.snakeyaml.engine.v2.api.LoadSettings;
import org.snakeyaml.engine.v2.events.AliasEvent;
import org.snakeyaml.engine.v2.events.CollectionEndEvent;
import org.snakeyaml.engine.v2.events.CollectionStartEvent;
import org.snakeyaml.engine.v2.events.DocumentStartEvent;
import org.snakeyaml.engine.v2.events.Event;
import org.snakeyaml.engine.v2.events.MappingStartEvent;
import org.snakeyaml.engine.v2.events.NodeEvent;
import org.snakeyaml.engine.v2.events.ScalarEvent;
import org.snakeyaml.engine.v2.exceptions.Mark;
import org.snakeyaml.engine.v2.exceptions.MarkedYamlEngineException;
import org.snakeyaml.engine.v2.exceptions.YamlEngineException;
import org.snakeyaml.engine.v2.nodes.Tag;
import org.snakeyaml.engine.v2.parser.Parser;
import org.snakeyaml.engine.v2.parser.ParserImpl;
import org.snakeyaml.engine.v2.resolver.CoreScalarResolver;
import org.snakeyaml.engine.v2.resolver.ScalarResolver;
import org.snakeyaml.engine.v2.scanner.StreamReader;

/**
 * Reads the YAML files of the directory, a list file of a catalog, an entry file or {@code erasures.yaml}, into the
 * JSON data model the {@code YamlReader} of {@code git-forms} produces: a mapping becomes a {@link LinkedHashMap} of
 * {@link String} keys in the order of the source, a sequence an {@link ArrayList}, a scalar a {@link String}, a
 * {@link Long} or {@link BigInteger}, a {@link BigDecimal}, a {@link Boolean} or {@code null}. The root must be a mapping
 * or a sequence; {@code git-forms} cannot read a root sequence through its public codec, so this module reads YAML with
 * snakeyaml-engine 3.2 directly, on its event parser and the core-schema resolver, as {@code git-forms} does.
 * <p>
 * The reader refuses, as {@link StoreOutcome#MALFORMED}, everything outside the JSON data model and every bound: content
 * that is not UTF-8, more than {@value #MAX_FILE_BYTES} bytes, an anchor, an alias, an explicit tag, a key that is not a
 * string, a duplicate key, an infinite number or not-a-number, a number written with more than
 * {@value #MAX_NUMBER_LENGTH} characters, a number whose exponent lies beyond the range of an {@code int}, more than
 * {@value #MAX_DEPTH} nested mappings and sequences, more than one document, a document without a value, a root that
 * is a scalar, and text that is not well-formed YAML. A detail names
 * the position (line and column, counted from 1) and the problem, never the content (GDR-NFR-3). The reader holds no
 * state.
 */
final class DirectoryYaml {

    /** The largest file the reader reads, in bytes (1 MiB). */
    static final int MAX_FILE_BYTES = 1_048_576;

    /** The deepest nesting of mappings and sequences, the nesting limit of the data model of {@code git-forms}. */
    static final int MAX_DEPTH = 128;

    /** The longest number text, so that no number is parsed beyond a small bound. */
    static final int MAX_NUMBER_LENGTH = 100;

    /** The plain-scalar resolution of the YAML 1.2 core schema, without the merge key. */
    private static final ScalarResolver RESOLVER = new CoreScalarResolver(false);

    private static final String UNKNOWN_POSITION = "unknown position";

    /** The problem of a number the reader cannot represent, an exponent beyond the range of an {@code int}. */
    static final String NUMBER_OUT_OF_RANGE = "a number the reader cannot represent";

    private static final LoadSettings SETTINGS = LoadSettings.builder().setUseMarks(true)
            .setCodePointLimit(MAX_FILE_BYTES).build();

    private DirectoryYaml() {
    }

    /**
     * Reads the one YAML document of a file.
     *
     * @param content the content of the file
     * @return {@link StoreOutcome#OK} with the root, a {@link Map} or a {@link List}, or {@link StoreOutcome#MALFORMED}
     *         whose detail names the position and the problem
     * @throws NullPointerException if {@code content} is {@code null}
     */
    static StoreResult<Object> read(byte[] content) {
        Objects.requireNonNull(content, "content");
        if (content.length > MAX_FILE_BYTES) {
            return malformed("larger than " + MAX_FILE_BYTES + " bytes");
        }
        String text;
        try {
            text = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(content)).toString();
        } catch (CharacterCodingException e) {
            return malformed("not UTF-8");
        }
        try {
            Object root = build(new ParserImpl(SETTINGS, new StreamReader(SETTINGS, text)));
            if (!(root instanceof Map<?, ?>) && !(root instanceof List<?>)) {
                return malformed("line 1, column 1: a root that is neither a mapping nor a sequence");
            }
            return StoreResult.ok(root);
        } catch (Refusal refusal) {
            return malformed(Objects.requireNonNull(refusal.getMessage()));
        } catch (MarkedYamlEngineException e) {
            return malformed(position(e.getProblemMark().or(e::getContextMark)) + ": not well-formed YAML");
        } catch (YamlEngineException e) {
            return malformed(UNKNOWN_POSITION + ": not well-formed YAML");
        }
    }

    /** Builds the value of the one document of the event stream. */
    private static Object build(Parser events) {
        Deque<Container> open = new ArrayDeque<>();
        List<@Nullable Object> roots = new ArrayList<>(1);
        int documents = 0;
        while (events.hasNext()) {
            switch (events.next()) {
                case DocumentStartEvent start -> {
                    documents++;
                    if (documents > 1) {
                        throw new Refusal(start, "more than one document");
                    }
                }
                case AliasEvent alias -> throw new Refusal(alias, "an alias");
                case NodeEvent node -> node(open, roots, node);
                case CollectionEndEvent end -> {
                    Container closed = open.pop();
                    add(open, roots, closed.value(), closed.start());
                }
                default -> {
                    // the start and end of the stream and the end of a document carry no value
                }
            }
        }
        if (roots.isEmpty() || roots.getFirst() == null) {
            throw new Refusal("line 1, column 1: a document without a value");
        }
        return Objects.requireNonNull(roots.getFirst());
    }

    /** Reads a scalar into the innermost container, or opens a mapping or a sequence. */
    private static void node(Deque<Container> open, List<@Nullable Object> roots, NodeEvent node) {
        if (node.getAnchor().isPresent()) {
            throw new Refusal(node, "an anchor");
        }
        Optional<String> tag = node instanceof ScalarEvent scalar ? scalar.getTag()
                : ((CollectionStartEvent) node).getTag();
        if (tag.isPresent()) {
            throw new Refusal(node, "an explicit tag");
        }
        if (node instanceof ScalarEvent scalar) {
            add(open, roots, scalar(scalar), scalar);
            return;
        }
        if (open.peek() instanceof MappingContainer mapping && mapping.expectsKey()) {
            throw new Refusal(node, "a key that is not a string");
        }
        if (open.size() == MAX_DEPTH) {
            throw new Refusal(node, "a nesting deeper than " + MAX_DEPTH + " levels");
        }
        open.push(node instanceof MappingStartEvent ? new MappingContainer(node) : new SequenceContainer(node));
    }

    /** Adds a value to the innermost open container, or keeps it as the value of the document. */
    private static void add(Deque<Container> open, List<@Nullable Object> roots, @Nullable Object value,
            Event event) {
        Container innermost = open.peek();
        if (innermost == null) {
            roots.add(value);
        } else {
            innermost.add(value, event);
        }
    }

    /** Converts a scalar into the JSON data model. */
    private static @Nullable Object scalar(ScalarEvent event) {
        String text = event.getValue();
        if (!event.isPlain()) {
            if (text.codePoints().anyMatch(point -> point >= Character.MIN_SURROGATE
                    && point <= Character.MAX_SURROGATE)) {
                throw new Refusal(event, "a string that is not valid Unicode");
            }
            return text;
        }
        Tag tag = RESOLVER.resolve(text, Boolean.TRUE);
        if (Tag.NULL.equals(tag)) {
            return null;
        }
        if (Tag.BOOL.equals(tag)) {
            return Boolean.valueOf(text.toLowerCase(Locale.ROOT));
        }
        if (Tag.INT.equals(tag) || Tag.FLOAT.equals(tag)) {
            if (text.length() > MAX_NUMBER_LENGTH) {
                throw new Refusal(event, "a number of more than " + MAX_NUMBER_LENGTH + " characters");
            }
            return Tag.INT.equals(tag) ? integer(text, event) : decimal(text, event);
        }
        return text;
    }

    /**
     * Converts an integer of the core schema: decimal, octal with {@code 0o} or hexadecimal with {@code 0x}; a text
     * {@link BigInteger} cannot parse is refused at the position of the scalar, never with the text.
     */
    private static Object integer(String text, ScalarEvent event) {
        BigInteger value;
        try {
            if (text.startsWith("0o")) {
                value = new BigInteger(text.substring(2), 8);
            } else if (text.startsWith("0x")) {
                value = new BigInteger(text.substring(2), 16);
            } else {
                value = new BigInteger(text);
            }
        } catch (NumberFormatException e) {
            throw new Refusal(event, NUMBER_OUT_OF_RANGE);
        }
        return value.bitLength() < Long.SIZE ? (Object) value.longValueExact() : value;
    }

    /**
     * Converts a float of the core schema; an infinity and not-a-number are refused, and so is a number
     * {@link BigDecimal} cannot represent, an exponent beyond the range of an {@code int} for example, at the position
     * of the scalar and never with the text.
     */
    private static BigDecimal decimal(String text, ScalarEvent event) {
        String lower = text.toLowerCase(Locale.ROOT);
        if (lower.contains("inf") || lower.contains("nan")) {
            throw new Refusal(event, "a number outside the JSON data model");
        }
        BigDecimal value;
        try {
            value = new BigDecimal(text);
        } catch (NumberFormatException e) {
            throw new Refusal(event, NUMBER_OUT_OF_RANGE);
        }
        // an exponent just beyond the int range, 1e2147483648 for example, still parses, to a scale that cannot be
        // negated, so that arithmetic on the value fails later; it is refused as well
        if (value.scale() == Integer.MIN_VALUE) {
            throw new Refusal(event, NUMBER_OUT_OF_RANGE);
        }
        return value;
    }

    /** Renders the position of a mark, counted from 1. */
    private static String position(Optional<Mark> mark) {
        return mark.map(found -> "line " + (found.getLine() + 1) + ", column " + (found.getColumn() + 1))
                .orElse(UNKNOWN_POSITION);
    }

    private static <V> StoreResult<V> malformed(String detail) {
        return StoreResult.of(StoreOutcome.MALFORMED, detail);
    }

    /** A refusal of the reader, carrying the detail: the position and the problem, never the content. */
    private static final class Refusal extends RuntimeException {

        private static final long serialVersionUID = 1L;

        Refusal(Event event, String problem) {
            this(position(event.getStartMark()) + ": " + problem);
        }

        Refusal(String detail) {
            super(detail, null, false, false);
        }
    }

    /** An open mapping or sequence. */
    private interface Container {

        void add(@Nullable Object value, Event event);

        Object value();

        Event start();
    }

    /** An open mapping: keys and values alternate, each key a string and not a duplicate. */
    private static final class MappingContainer implements Container {

        private final Event start;
        private final Map<String, @Nullable Object> entries = new LinkedHashMap<>();
        private @Nullable String key;

        MappingContainer(Event start) {
            this.start = start;
        }

        boolean expectsKey() {
            return key == null;
        }

        @Override
        public void add(@Nullable Object value, Event event) {
            String pending = key;
            if (pending == null) {
                if (!(value instanceof String text)) {
                    throw new Refusal(event, "a key that is not a string");
                }
                if (entries.containsKey(text)) {
                    throw new Refusal(event, "a duplicate key");
                }
                key = text;
            } else {
                entries.put(pending, value);
                key = null;
            }
        }

        @Override
        public Object value() {
            return entries;
        }

        @Override
        public Event start() {
            return start;
        }
    }

    /** An open sequence. */
    private static final class SequenceContainer implements Container {

        private final Event start;
        private final List<@Nullable Object> items = new ArrayList<>();

        SequenceContainer(Event start) {
            this.start = start;
        }

        @Override
        public void add(@Nullable Object value, Event event) {
            items.add(value);
        }

        @Override
        public Object value() {
            return items;
        }

        @Override
        public Event start() {
            return start;
        }
    }
}
