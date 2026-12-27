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

import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds whose entry file it is that does not read (GDR-DIR-3): the subject hashes it holds behind the key
 * {@value PersonIndex#SUBJECT_HASH}. A subject hash the file only mentions is none, since the pair of a hash found here
 * is refused its login: a comment, the text of a value, and a longer key that ends with the name of the key.
 * <p>
 * A file that is YAML is searched in its values at every depth, {@link #in(Object)}. Of one that is not, the lines are
 * searched, {@link #in(byte[])}: the key counts where a line starts with it, behind indentation, the signs of a sequence
 * or an explicit key and an opening brace. The search errs towards not finding: a key behind another one on its line is
 * not found, and a file no hash is found in is held by nobody and logged as such.
 */
final class SubjectHashText {

    /** The subject hash of a value: 64 hex digits of either case before a comment, a comma or a brace. */
    private static final Pattern HASH_OF_KEY = Pattern.compile(
            "[^,#{}]{0,64}?(?<!\\p{XDigit})(\\p{XDigit}{64})(?!\\p{XDigit})");

    /** The UTF-8 byte order mark, its three bytes read as ISO 8859-1. */
    private static final String BYTE_ORDER_MARK = "\u00ef\u00bb\u00bf";

    /** What may stand before the key on its line. */
    private static final String BEFORE_KEY = " \t?-{";

    /** What a text of a flow mapping or sequence may follow. */
    private static final String BEFORE_FLOW_TEXT = "{[,:";

    /** The starts of the lines an unfinished merge leaves between its sides. */
    private static final List<String> CONFLICT_MARKERS = List.of("<<<<<<<", "|||||||", "=======", ">>>>>>>");

    /** The indentation of the last key or item, when its value is a text that goes on in deeper lines; -1 otherwise. */
    private int textBelow = -1;

    private boolean key;
    private final Set<String> hashes = new HashSet<>();

    private SubjectHashText() {
    }

    /**
     * What a search found.
     *
     * @param key    whether the file holds the key {@value PersonIndex#SUBJECT_HASH}, with a subject hash or without
     * @param hashes the subject hashes behind it, in lower case: several for a file an unfinished merge left with both
     *               sides
     */
    record Found(boolean key, Set<String> hashes) {

        Found {
            hashes = Set.copyOf(hashes);
        }

        /** Hides the subject hashes (GDR-NFR-3). */
        @Override
        public String toString() {
            return "Found[key=" + key + ", hashes=" + hashes.size() + "]";
        }
    }

    /**
     * Searches the values of a file that is YAML.
     *
     * @param root the root of the file as {@link DirectoryYaml} reads it, so at most
     *             {@value DirectoryYaml#MAX_DEPTH} levels deep
     * @return what the file holds
     */
    static Found in(Object root) {
        var search = new SubjectHashText();
        search.value(root);
        return new Found(search.key, search.hashes);
    }

    private void value(Object value) {
        if (value instanceof List<?> items) {
            items.stream().filter(Objects::nonNull).forEach(this::value);
        } else if (value instanceof Map<?, ?> keys) {
            keys.forEach((name, held) -> {
                if (PersonIndex.SUBJECT_HASH.equals(name)) {
                    held(String.valueOf(held));
                } else if (held != null) {
                    value(held);
                }
            });
        }
    }

    /**
     * Searches the lines of a file that is no YAML. The bytes are read as ISO 8859-1, which maps every byte, so a file
     * that is no UTF-8 is searched as well; the key and the digits are ASCII.
     *
     * @param content the content of the file
     * @return what the file holds
     */
    static Found in(byte[] content) {
        String text = new String(content, StandardCharsets.ISO_8859_1);
        var search = new SubjectHashText();
        (text.startsWith(BYTE_ORDER_MARK) ? text.substring(BYTE_ORDER_MARK.length()) : text).lines()
                .forEach(search::line);
        return new Found(search.key, search.hashes);
    }

    /** The position of the first character of a line that is none of {@link #BEFORE_KEY}. */
    private static int start(String line) {
        int start = 0;
        while (start < line.length() && BEFORE_KEY.indexOf(line.charAt(start)) >= 0) {
            start++;
        }
        return start;
    }

    private void line(String line) {
        int start = start(line);
        String rest = line.substring(start);
        if (rest.isEmpty() || rest.startsWith("#") || CONFLICT_MARKERS.stream().anyMatch(rest::startsWith)) {
            return;
        }
        int indentation = line.length() - line.stripLeading().length();
        if (textBelow >= 0 && indentation > textBelow) {
            return;
        }
        if (isQuote(rest.charAt(0)) && closingQuote(rest, 0) < 0) {
            // a text that starts on a line of its own goes on in lines as deep as its first one
            textBelow = start == indentation ? indentation - 1 : indentation;
            return;
        }
        int colon = colon(rest);
        String value = rest.substring(colon + 1).strip();
        boolean keyOfBlock = colon >= 0 && line.substring(0, start).indexOf('{') < 0;
        int parent = keyOfBlock ? start : indentation;
        textBelow = opensBlockText(value) || opensQuotedText(value) ? parent : -1;
        if (colon >= 0 && isKey(rest.substring(0, colon).strip())) {
            held(value);
        }
    }

    /**
     * The position of the colon that ends the key of a line: one before a blank or the end of the line, or right behind
     * the quote that ends a key, as JSON writes it.
     *
     * @return the position, or -1 for a line without a key
     */
    private static int colon(String rest) {
        for (int at = rest.indexOf(':'); at >= 0; at = rest.indexOf(':', at + 1)) {
            boolean beforeBlank = at + 1 == rest.length() || Character.isWhitespace(rest.charAt(at + 1));
            if (beforeBlank || (at > 0 && isQuote(rest.charAt(at - 1)))) {
                return at;
            }
        }
        return -1;
    }

    private static boolean isQuote(char character) {
        return character == '"' || character == '\'';
    }

    private static boolean isKey(String name) {
        boolean quoted = name.length() > 1 && isQuote(name.charAt(0)) && name.charAt(0) == name.charAt(name.length() - 1);
        return PersonIndex.SUBJECT_HASH.equals(quoted ? name.substring(1, name.length() - 1) : name);
    }

    /** Whether a value is the header of a block text, behind a tag or an anchor too: the deeper lines are its text. */
    private static boolean opensBlockText(String value) {
        // the header is found by its position: a copy of the rest for every tag or anchor would take a time that
        // grows with the square of the length of a line of them
        int at = 0;
        while (at < value.length() && (value.charAt(at) == '!' || value.charAt(at) == '&')) {
            int blank = value.indexOf(' ', at);
            if (blank < 0) {
                return false;
            }
            at = afterWhitespace(value, blank);
        }
        return value.startsWith("|", at) || value.startsWith(">", at);
    }

    /** The position of the first character at or behind a position that is no white space, or the length of the text. */
    private static int afterWhitespace(String text, int from) {
        int at = from;
        while (at < text.length() && Character.isWhitespace(text.charAt(at))) {
            at++;
        }
        return at;
    }

    /**
     * Whether a quoted text starts in a value, also further in a flow mapping or sequence, and does not end on its line:
     * the deeper lines belong to it. A key indented by mistake below any other value is a key.
     */
    private static boolean opensQuotedText(String value) {
        boolean textMayStart = true;
        int at = 0;
        while (at < value.length()) {
            char character = value.charAt(at);
            if (textMayStart && isQuote(character)) {
                at = closingQuote(value, at);
                if (at < 0) {
                    return true;
                }
                textMayStart = false;
            } else if (Character.isWhitespace(character)) {
                if (value.startsWith("#", at + 1)) {
                    return false;
                }
            } else {
                textMayStart = BEFORE_FLOW_TEXT.indexOf(character) >= 0;
            }
            at++;
        }
        return false;
    }

    /**
     * The position of the quote that ends a quoted text: not one behind a backslash in double quotes, and not a doubled
     * one in single quotes.
     *
     * @param text  the text
     * @param start the position of the quote that starts it
     * @return the position, or -1 when the text does not end on the line
     */
    private static int closingQuote(String text, int start) {
        char quote = text.charAt(start);
        int at = start + 1;
        while (at < text.length()) {
            char character = text.charAt(at);
            boolean escapes = quote == '"' ? character == '\\' : character == quote && text.startsWith("'", at + 1);
            if (escapes) {
                at += 2;
            } else if (character == quote) {
                return at;
            } else {
                at++;
            }
        }
        return -1;
    }

    private void held(String value) {
        key = true;
        Matcher hash = HASH_OF_KEY.matcher(value);
        if (hash.lookingAt()) {
            hashes.add(hash.group(1).toLowerCase(Locale.ROOT));
        }
    }
}
