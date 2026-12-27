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

    private void line(String line) {
        int start = 0;
        while (start < line.length() && BEFORE_KEY.indexOf(line.charAt(start)) >= 0) {
            start++;
        }
        String rest = line.substring(start);
        if (rest.isEmpty() || rest.startsWith("#") || CONFLICT_MARKERS.stream().anyMatch(rest::startsWith)) {
            return;
        }
        if (textBelow >= 0 && start > textBelow) {
            return;
        }
        int colon = colon(rest);
        String value = rest.substring(colon + 1).strip();
        // the text of an item without a key is indented against its dash
        int indentation = colon >= 0 ? start : line.length() - line.stripLeading().length();
        textBelow = opensText(value) ? indentation : -1;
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

    /**
     * Whether the deeper lines below a value belong to its text: a block text, or a quoted one that does not end on its
     * line. A key indented by mistake below any other value is a key.
     */
    private static boolean opensText(String value) {
        if (value.isEmpty()) {
            return false;
        }
        char first = value.charAt(0);
        return first == '|' || first == '>' || (isQuote(first) && value.indexOf(first, 1) < 0);
    }

    private void held(String value) {
        key = true;
        Matcher hash = HASH_OF_KEY.matcher(value);
        if (hash.lookingAt()) {
            hashes.add(hash.group(1).toLowerCase(Locale.ROOT));
        }
    }
}
