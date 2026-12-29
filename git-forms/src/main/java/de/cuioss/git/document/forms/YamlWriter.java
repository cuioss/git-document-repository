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

import java.io.Serial;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.IntConsumer;
import java.util.regex.Pattern;


import org.jspecify.annotations.Nullable;
import org.snakeyaml.engine.v2.nodes.Tag;
import org.snakeyaml.engine.v2.resolver.CoreScalarResolver;
import org.snakeyaml.engine.v2.resolver.ScalarResolver;

/**
 * The canonical YAML emitter of {@code git-forms} (GDR-STORE-11): equal values yield byte-identical text, and the text
 * reads back through {@link YamlReader} into a value that is written as the same text again.
 * <p>
 * The form is fixed: block style with an indentation of two spaces; a sequence item starts with {@code - } at the
 * indentation of its parent key plus two, a mapping inside it on the same line; an empty mapping is {@code {}}, an empty
 * sequence {@code []}; line feed line ends and one trailing line feed. A mapping is written in the order of its
 * entries, which the caller decides; a key whose written form is longer than 1024 code points, which no reader takes as
 * an implicit key, is written explicitly as {@code ? <key>} with its value after {@code :} on the next line. A string is plain when it starts with a letter, a digit, {@code _}, {@code /} or
 * {@code (}, holds only letters, digits, spaces and {@code _./()+-,;=~@$%&'!?}, does not end in a space and reads back
 * as a string under the YAML 1.2 core schema; every other string is double-quoted, with {@code \\}, {@code "}, line
 * breaks, tabs and every character outside the printable set of YAML escaped. {@code null}, booleans and numbers are
 * plain; a {@link BigDecimal} is written as {@link BigDecimal#toString()}.
 */
final class YamlWriter {

    /** The plain-scalar resolution of the YAML 1.2 core schema, as {@link YamlReader} reads it. */
    private static final ScalarResolver RESOLVER = new CoreScalarResolver(false);

    /** The strings written plain, if they also resolve as strings. */
    private static final Pattern PLAIN = Pattern.compile("[\\p{L}\\p{N}_/(][\\p{L}\\p{N} _./()+\\-,;=~@$%&'!?]*");

    private static final String INDENT = "  ";
    private static final String ITEM = "- ";
    private static final String EXPLICIT_KEY = "? ";

    /** The longest implicit key, in code points, that a reader must accept under YAML 1.2. */
    private static final int MAX_IMPLICIT_KEY = 1024;

    /** Told the code points of every part the writer appends to a text. */
    private final IntConsumer appended;

    /** Creates a writer. */
    YamlWriter() {
        this(_ -> {
        });
    }

    /**
     * Creates a writer that tells what it writes, so that a caller can count the work of a call.
     *
     * @param appended told the number of code points of every part appended to a text, as it is appended
     */
    YamlWriter(IntConsumer appended) {
        this.appended = Objects.requireNonNull(appended, "appended");
    }

    /**
     * Writes a value of the JSON data model.
     *
     * @param value the value; a mapping is written in the order of its entries
     * @return the canonical text, ending in a line feed
     * @throws IllegalArgumentException if the value holds anything outside the JSON data model, or a string that is not
     *                                  valid Unicode
     */
    String write(@Nullable Object value) {
        return write(value, Integer.MAX_VALUE).orElseThrow();
    }

    /**
     * Writes a value of the JSON data model as a text of at most a number of code points. The writer counts while it
     * writes and stops at the first text that would pass the limit, so a value whose text would be far longer, a list
     * below many lists for example, whose every item is indented by two spaces per level, costs no more than the
     * limit.
     *
     * @param value the value; a mapping is written in the order of its entries
     * @param limit the most code points of the text
     * @return the canonical text, ending in a line feed, or empty for a value whose text would be longer
     * @throws IllegalArgumentException if the value holds anything outside the JSON data model, or a string that is not
     *                                  valid Unicode, as far as the writer came
     */
    Optional<String> write(@Nullable Object value, int limit) {
        var text = new Text(limit, appended);
        try {
            switch (value) {
                case Map<?, ?> map when !map.isEmpty() -> mapping(text, map, 0, "");
                case List<?> list when !list.isEmpty() -> sequence(text, list, 0, "");
                case null, default -> text.append(inline(value, text.room())).append("\n");
            }
        } catch (Full _) {
            return Optional.empty();
        }
        return Optional.of(text.toString());
    }

    /**
     * Writes a block mapping.
     *
     * @param lead what the first line starts with: the indentation, or the item marks of the sequences the mapping is
     *             the first item of, which are as long
     */
    private static void mapping(Text text, Map<?, ?> map, int indent, String lead) {
        String indentation = INDENT.repeat(indent);
        String start = lead;
        for (Map.Entry<?, ?> entry : map.entrySet()) {
            if (!(entry.getKey() instanceof String key)) {
                throw new IllegalArgumentException("not of the JSON data model: a key that is not a string");
            }
            String rendered = scalar(key, text.room());
            if (rendered.codePointCount(0, rendered.length()) > MAX_IMPLICIT_KEY) {
                // a reader takes no implicit key longer than 1024 characters: the key is written explicitly
                text.append(start).append(EXPLICIT_KEY).append(rendered).append("\n").append(indentation).append(":");
            } else {
                text.append(start).append(rendered).append(":");
            }
            start = indentation;
            Object value = entry.getValue();
            switch (value) {
                case Map<?, ?> nested when !nested.isEmpty() -> {
                    text.append("\n");
                    mapping(text, nested, indent + 1, INDENT.repeat(indent + 1));
                }
                case List<?> list when !list.isEmpty() -> {
                    text.append("\n");
                    sequence(text, list, indent + 1, INDENT.repeat(indent + 1));
                }
                case null, default -> text.append(" ").append(inline(value, text.room())).append("\n");
            }
        }
    }

    /**
     * Writes a block sequence. A block that is an item starts on the line of its item mark, written into the same
     * text: its first line takes the indentation and the mark as its lead.
     *
     * @param lead what the first line starts with, as for {@link #mapping}
     */
    private static void sequence(Text text, List<?> list, int indent, String lead) {
        String indentation = INDENT.repeat(indent);
        String start = lead;
        for (Object item : list) {
            String prefix = start + ITEM;
            switch (item) {
                case Map<?, ?> map when !map.isEmpty() -> mapping(text, map, indent + 1, prefix);
                case List<?> items when !items.isEmpty() -> sequence(text, items, indent + 1, prefix);
                case null, default -> text.append(prefix).append(inline(item, text.room())).append("\n");
            }
            start = indentation;
        }
    }

    /**
     * An empty container or a scalar.
     *
     * @param room the code points the text still takes
     * @throws Full if a quoted string would be longer than the room
     */
    private static String inline(@Nullable Object value, int room) {
        return switch (value) {
            case null -> "null";
            case Map<?, ?> map -> "{}";
            case List<?> list -> "[]";
            case Boolean bool -> bool.toString();
            case Long number -> number.toString();
            case Integer number -> number.toString();
            case BigInteger number -> number.toString();
            case BigDecimal number -> number.toString();
            case String string -> scalar(string, room);
            default -> throw new IllegalArgumentException("not of the JSON data model: " + value.getClass().getName());
        };
    }

    /**
     * A string, plain or double-quoted. A quoted string is longer than its text, six code points for a character
     * written as an escape, so the quoting checks the room the text has left before it adds one and builds nothing
     * longer.
     *
     * @param room the code points the text still takes
     * @throws Full if the quoted string would be longer than the room
     */
    private static String scalar(String text, int room) {
        if (PLAIN.matcher(text).matches() && !text.endsWith(" ") && Tag.STR.equals(RESOLVER.resolve(text, true))) {
            return text;
        }
        var quoted = new StringBuilder(Math.min(text.length(), room) + 2).append('"');
        // the two quotes are counted from the start, so the string is never longer than the room
        int codePoints = 2;
        int index = 0;
        while (index < text.length()) {
            // a lone surrogate is a code point of its own here, refused by escaped
            int codePoint = text.codePointAt(index);
            String written = escaped(codePoint);
            codePoints += written.codePointCount(0, written.length());
            if (codePoints > room) {
                throw new Full();
            }
            quoted.append(written);
            index += Character.charCount(codePoint);
        }
        return quoted.append('"').toString();
    }

    /** A code point as a double-quoted string holds it: itself, or its escape. */
    private static String escaped(int codePoint) {
        return switch (codePoint) {
            case '\\' -> "\\\\";
            case '"' -> "\\\"";
            case '\n' -> "\\n";
            case '\t' -> "\\t";
            case '\r' -> "\\r";
            default -> {
                if (Character.isSupplementaryCodePoint(codePoint)) {
                    yield Character.toString(codePoint);
                }
                if (codePoint >= Character.MIN_SURROGATE && codePoint <= Character.MAX_SURROGATE) {
                    throw new IllegalArgumentException(
                            "not of the JSON data model: a string that is not valid Unicode");
                }
                yield isPrintable(codePoint) ? Character.toString(codePoint)
                        : String.format(Locale.ROOT, "\\u%04X", codePoint);
            }
        };
    }

    /** The printable characters of YAML 1.2 below the supplementary planes, without the line separators. */
    private static boolean isPrintable(int character) {
        return character >= 0x20 && character <= 0x7E
                || character >= 0xA0 && character <= 0xD7FF && character != 0x2028 && character != 0x2029
                || character >= 0xE000 && character <= 0xFFFD && character != 0xFEFF;
    }

    /** The text being written, which holds at most a number of code points. */
    private static final class Text {

        private final StringBuilder written = new StringBuilder();
        private final int limit;
        private final IntConsumer appended;
        private int codePoints;

        Text(int limit, IntConsumer appended) {
            this.limit = limit;
            this.appended = appended;
        }

        /**
         * Appends a part.
         *
         * @throws Full if the text would then hold more code points than the limit; nothing is appended
         */
        Text append(String part) {
            int added = part.codePointCount(0, part.length());
            if (added > limit - codePoints) {
                throw new Full();
            }
            codePoints += added;
            written.append(part);
            appended.accept(added);
            return this;
        }

        /** The code points the text still takes. */
        int room() {
            return limit - codePoints;
        }

        @Override
        public String toString() {
            return written.toString();
        }
    }

    /** Ends the writing of a text that would be longer than its limit. */
    private static final class Full extends RuntimeException {

        @Serial
        private static final long serialVersionUID = 1L;

        Full() {
            super("the text would be longer than its limit", (@Nullable Throwable) null, false, false);
        }
    }
}
