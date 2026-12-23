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

import static java.nio.charset.StandardCharsets.UTF_8;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;


import de.cuioss.git.document.store.Membership;
import de.cuioss.git.document.store.PersonEntry;
import de.cuioss.git.document.store.StoreResult;
import org.jspecify.annotations.Nullable;

/**
 * The canonical form of what the person directory {@code git} writes: a person entry {@code persons/<pseudonym>.yaml}
 * and an item of {@code erasures.yaml}, together with the update of the keys an operation owns in an existing entry
 * file, which keeps every other line, and the appending of an item to {@code erasures.yaml}. Every string is a
 * double-quoted YAML scalar, escaped so that {@link DirectoryYaml} reads back exactly the value written; the
 * memberships are written in ascending order of team and role, so one entry has one form. The field names are the
 * constants of {@link PersonIndex}, which reads them, defined once: {@code subject-hash} and {@code confirmed} for a
 * bound entry only, then {@code name}, {@code memberships}, {@code contacts} (in their given order),
 * {@code initials} and {@code image} when the entry holds them, and {@code since}.
 */
final class PersonYaml {

    private static final Comparator<Membership> ORDER = Comparator.comparing(Membership::team)
            .thenComparing(Membership::role);

    /** A line that starts a top-level key of a block mapping, the key a plain name; group 1 is the name. */
    private static final Pattern TOP_LEVEL_KEY = Pattern.compile("([A-Za-z][A-Za-z0-9_-]*):(?:[ \\t]|\\r?\\n|$)");

    /**
     * A line that holds only the empty flow sequence {@code []}, with optional whitespace and a trailing comment;
     * group 1 is the comment with the whitespace before it.
     */
    // every quantifier is possessive: what follows each cannot match what it consumed, so a line that does not match
    // fails in one pass, also a comment with a long run of spaces before a stray carriage return
    private static final Pattern EMPTY_FLOW_SEQUENCE = Pattern
            .compile("[ \\t]*+\\[[ \\t]*+\\](?:([ \\t]++#[^\\r]*+)|[ \\t]*+)\\r?+");

    /** U+2028, the line separator. */
    private static final char LINE_SEPARATOR = (char) 0x2028;

    /** U+2029, the paragraph separator. */
    private static final char PARAGRAPH_SEPARATOR = (char) 0x2029;

    /** U+FEFF, the byte order mark. */
    private static final char BYTE_ORDER_MARK = (char) 0xFEFF;

    /** U+FFFE, the lower of the two non-characters U+FFFE and U+FFFF, the highest values of a {@code char}. */
    private static final char NON_CHARACTER_FFFE = (char) 0xFFFE;

    private PersonYaml() {
    }

    /**
     * Emits a person entry: {@code contacts}, {@code initials}, {@code image} and {@code tags} only when the member
     * holds them.
     *
     * @param subjectHash the subject hash of a bound entry, or {@code null} for an unbound one
     * @param confirmed   the date of the last confirmation of a bound entry, or {@code null} for an unbound one
     * @param member      the member: its name non-blank and free of unpaired surrogates, its memberships, contacts,
     *                    initials, image reference and tags; its pseudonym names the file and is not written
     * @param since       the date the entry was created
     * @return the content of the entry file, in UTF-8
     */
    static byte[] entry(@Nullable String subjectHash, @Nullable LocalDate confirmed, PersonEntry.Member member,
            LocalDate since) {
        var text = new StringBuilder();
        if (subjectHash != null && confirmed != null) {
            appendScalar(text, Key.SUBJECT_HASH, subjectHash);
            appendScalar(text, Key.CONFIRMED, confirmed.toString());
        }
        appendScalar(text, Key.NAME, member.name());
        appendMemberships(text, member.memberships(), "");
        appendContacts(text, member.contacts());
        String initials = member.initials();
        if (initials != null) {
            appendScalar(text, Key.INITIALS, initials);
        }
        appendImage(text, member.image());
        appendTags(text, member.tags());
        appendScalar(text, Key.SINCE, since.toString());
        return text.toString().getBytes(UTF_8);
    }

    /**
     * Writes the keys an operation owns into an existing entry file, keeping every other line as written: the block of
     * each owned key, its line and the lines below it, is replaced in place, and an owned key the file lacks is inserted
     * before the next key of the canonical order the file holds, so every further key and every comment the operator
     * added stays (GDR-DIR-2); the trailing comment of the line of a single-line owned block is kept after the new
     * value. A file this cannot edit line by line, a flow mapping, an owned key written twice, a text that holds a
     * bare carriage return, a line break of YAML the edit does not split at, or an owned block of several lines that
     * holds a comment, a {@code #} outside every quoted scalar ({@link #holdsComment}), which could not be kept, for
     * example, or whose edited form would not read back as the entry with every other key unchanged,
     * is emitted anew in the canonical form of {@link #entry} only when that form loses nothing of it: the file holds no
     * comment, a {@code #} inside a quoted value being none and a text with a bare carriage return taken to hold one,
     * and no
     * key the operation does not own differs in the canonical form at any depth, a key the operator added at the top
     * level or inside an item of the memberships included. Otherwise nothing is emitted, so the caller refuses the
     * write rather than drop a key or a comment the operator added. The size of the result is not bounded here; the
     * caller checks it against {@value DirectoryYaml#MAX_FILE_BYTES}, the bound of the reading.
     * <p>
     * A file that reads as the entry already is returned as it is, byte for byte, however it is written: a value
     * written by hand in a form other than the canonical one, such as {@code initials: AB} without quotes, is not
     * rewritten, so a write that changes no value changes no byte and writes no commit. One file that reads as the
     * entry is still written: for an operation that owns the tags, a file whose key {@code tags} holds more than the
     * reading returns of it ({@link PersonIndex#storesTagsAsRead}), such as an item that is no string, so a write of
     * the tags leaves exactly the tags given.
     *
     * @param content the content of the entry file on the tip
     * @param entry   the entry the file is to hold afterwards
     * @param owned   the keys the operation writes; the others keep the value the file holds
     * @return the content of the entry file, in UTF-8: the given content when it reads as the entry already and
     *         stores the owned tags as read; or
     *         {@code null} when the file can neither be edited line by line nor be rewritten in the canonical form
     *         without dropping a further key or a comment
     */
    static byte @Nullable [] updated(byte[] content, PersonIndex.Entry entry, Set<Key> owned) {
        if (PersonIndex.parse(content, entry.member().pseudonym()).equals(Optional.of(entry))
                && (!owned.contains(Key.TAGS) || PersonIndex.storesTagsAsRead(content))) {
            return content;
        }
        byte @Nullable [] edited = editedInPlace(new String(content, UTF_8), entry, owned);
        if (edited != null && (edited.length > DirectoryYaml.MAX_FILE_BYTES
                || readsBack(content, edited, entry, owned))) {
            return edited;
        }
        byte[] canonical = entry(entry.subjectHash(), entry.confirmed(), entry.member(), entry.since());
        return canonical.length > DirectoryYaml.MAX_FILE_BYTES || canonicalKeepsAll(content, canonical, entry, owned)
                ? canonical : null;
    }

    /**
     * Tells whether the canonical form of an entry loses nothing of a file: the file holds no comment, which the
     * reading does not report, as {@link #holdsComment} finds one, so a {@code #} inside a quoted value does not count,
     * and the canonical form reads back as the entry with every key the operation does not own unchanged at any depth, a
     * key nested in an item of the memberships included.
     */
    private static boolean canonicalKeepsAll(byte[] content, byte[] canonical, PersonIndex.Entry entry,
            Set<Key> owned) {
        return !holdsComment(new String(content, UTF_8)) && readsBack(content, canonical, entry, owned);
    }

    /**
     * Tells whether a text may hold a comment: a {@code #} at the start of a line or after a space or a tab, outside
     * every double- or single-quoted scalar, with the escapes {@link #quoted} writes. A quoted scalar starts only where
     * a value starts: after the indicator {@code : }, after {@code [}, <code>{</code> or, inside them, {@code ,}, after
     * the indicator {@code - } or {@code ? } where a value starts, and at the start of the text or of a line after its
     * indentation only where the line above left a value to start, as a line ending with {@code key:} or inside a flow
     * collection after {@code [}, <code>{</code> or {@code ,} does. A quote inside a plain scalar, on its first line or
     * at the start of a continuation line, is part of it, so a {@code #} after whitespace on such a line is a comment.
     * Where a line start could be either, the scan errs on the side of a comment: a line that opens with a quote after a
     * complete value counts its {@code #} after whitespace as one, a quoted key included, as do a tag or an anchor
     * before a quote and the second quoted item of a block sequence. A quoted scalar that does not end on its line
     * counts as a comment. A state the scan cannot classify with certainty counts as a comment as well: a block scalar,
     * a {@code |} or {@code >} where a value starts, with or without a hash on its lines, a flow collection that
     * does not end in the text, and a bare carriage return ({@link #hasBareCarriageReturn}), a line break of YAML
     * after which the scan, which splits the lines at line feeds, would not see a {@code #} that starts a comment; a
     * {@code |} or {@code >} inside a plain or quoted value is text. So the search never takes a text that holds a
     * comment to hold none; a text without a comment may still be taken to hold one, which makes the caller refuse
     * rather than rewrite it. The canonical form of {@link #entry} and {@link #erasureItem}, every value a single-line
     * double-quoted scalar and an empty membership list {@code []}, is always taken to hold none.
     * <p>
     * A byte order mark U+FEFF that starts the text is skipped before the scan, so a {@code #} right after it starts a
     * comment as at the start of any line: a byte order mark may appear at the start of a document and is a
     * presentation detail of the character encoding that conveys no content
     * (<a href="https://yaml.org/spec/1.2.2/#52-character-encodings">YAML 1.2.2, 5.2 Character Encodings</a>, checked
     * on 2026-12-20).
     *
     * @param text the text, its lines separated by line feeds, a carriage return before a line feed being part of the
     *             line it ends
     * @return whether it may hold a comment
     */
    static boolean holdsComment(String text) {
        if (hasBareCarriageReturn(text)) {
            return true;
        }
        var scan = new CommentScan();
        String content = startsWithByteOrderMark(text) ? text.substring(1) : text;
        for (String line : content.split("\n", -1)) {
            if (scan.next(line) != CommentScan.NONE) {
                return true;
            }
        }
        return !scan.classified();
    }

    /**
     * The search of the lines of a text for a comment outside the quoted scalars, one line after the other: whether a
     * value may start and the depth of the flow collections are carried from the end of a line to the start of the
     * next, so a quote opens a quoted scalar at the start of a line only where the line above left a value to start, a
     * line ending with the indicator {@code :} or inside a flow collection after {@code [}, <code>{</code> or
     * {@code ,}. At the start of every other line, the continuation of a plain scalar among them, a quote is text, and
     * a {@code #} after whitespace on that line is a comment; where such a line could instead start a quoted key, the
     * scan errs on the side of a comment. The scan does not follow a block scalar, whose lines are content of their own,
     * nor a flow collection that does not end in the text: a {@code |} or {@code >} where a value starts, after the
     * indicator {@code :}, at the start of a line or after the indicator {@code - } or {@code ? } that opens it, marks
     * the text as not classified ({@link #classified}), as does a flow collection still open at its end, so the caller
     * takes such a text to hold a comment. A {@code |} or {@code >} inside a plain or quoted value is text.
     */
    private static final class CommentScan {

        /** The result of a line that holds no comment. */
        static final int NONE = -1;

        /** The result of a line on which a quoted scalar does not end. */
        static final int UNCLOSED = -2;

        private String line = "";
        private int index;
        private boolean valueStart = true;
        private boolean lineOpening;
        private boolean blockScalar;
        private int flowDepth;

        /**
         * Tells whether the lines scanned so far are classified with certainty: no block scalar started and every flow
         * collection ended.
         */
        boolean classified() {
            return !blockScalar && flowDepth == 0;
        }

        /**
         * Scans the next line, in the state the line above left.
         *
         * @return the index of the {@code #} that starts a comment, {@link #UNCLOSED} when a quoted scalar does not end
         *         on the line, or {@link #NONE}
         */
        int next(String text) {
            line = text;
            index = 0;
            lineOpening = true;
            while (index < line.length()) {
                char c = line.charAt(index);
                if (c == '#' && (index == 0 || isSpace(line.charAt(index - 1)))) {
                    return index;
                }
                if (valueStart && (c == '"' || c == '\'')) {
                    int end = quotedEnd(line, index);
                    if (end < 0) {
                        return UNCLOSED;
                    }
                    index = end;
                    valueStart = false;
                    lineOpening = false;
                } else {
                    take(c);
                    index++;
                }
            }
            return NONE;
        }

        /** Takes a character outside a quoted scalar: whether a value may start after it. */
        private void take(char c) {
            boolean indicator = index + 1 >= line.length() || Character.isWhitespace(line.charAt(index + 1));
            if (isSpace(c) || ((c == '-' || c == '?') && indicator)) {
                // a sequence entry or a complex key keeps the start of a value; inside a plain scalar it is text
                return;
            }
            boolean opensValue = valueStart || lineOpening;
            lineOpening = false;
            if (opensValue && (c == '|' || c == '>')) {
                // a block scalar: its lines are content the scan does not classify
                blockScalar = true;
                valueStart = false;
                return;
            }
            takeStructure(c, indicator);
        }

        /** Takes a character outside a quoted scalar that is neither whitespace nor a block scalar indicator. */
        private void takeStructure(char c, boolean indicator) {
            if (c == ':' && indicator) {
                valueStart = true;
            } else if ((c == '[' || c == '{') && valueStart) {
                flowDepth++;
            } else if (c == ',' && flowDepth > 0) {
                valueStart = true;
            } else if ((c == ']' || c == '}') && flowDepth > 0) {
                flowDepth--;
                valueStart = false;
            } else {
                valueStart = false;
            }
        }

        /**
         * The index after the quoted scalar that starts at an index of a line: a backslash escapes the next character
         * of a double-quoted scalar, two single quotes stand for one in a single-quoted scalar; {@code -1} when the
         * scalar does not end on the line.
         */
        private static int quotedEnd(String text, int start) {
            char quote = text.charAt(start);
            int index = start + 1;
            while (index < text.length()) {
                char c = text.charAt(index);
                if (quote == '"' && c == '\\') {
                    index += 2;
                } else if (c == quote && quote == '\'' && index + 1 < text.length() && text.charAt(index + 1) == quote) {
                    index += 2;
                } else if (c == quote) {
                    return index + 1;
                } else {
                    index++;
                }
            }
            return -1;
        }
    }

    /**
     * The edited text, or {@code null} when the file cannot be edited line by line, a text that holds a bare carriage
     * return ({@link #hasBareCarriageReturn}) included.
     */
    private static byte @Nullable [] editedInPlace(String text, PersonIndex.Entry entry, Set<Key> owned) {
        if (hasBareCarriageReturn(text)) {
            return null;
        }
        String terminated = text.isEmpty() || text.endsWith("\n") ? text : text + "\n";
        List<Chunk> chunks = chunks(terminated);
        @Nullable Map<Key, Integer> positions = positions(chunks);
        if (positions == null || positions.isEmpty()) {
            return null;
        }
        Map<Integer, StringBuilder> inserted = insertions(positions, chunks.size(), entry, owned);
        var edited = new StringBuilder(terminated.length());
        for (int index = 0; index < chunks.size(); index++) {
            appendInserted(edited, inserted, index);
            @Nullable String chunkText = editedChunk(chunks.get(index), entry, owned);
            if (chunkText == null) {
                return null;
            }
            edited.append(chunkText);
        }
        appendInserted(edited, inserted, chunks.size());
        return edited.toString().getBytes(UTF_8);
    }

    /**
     * The text of a chunk in the edited file: the chunk itself, or for the block of an owned key the block with the
     * value the entry holds, which keeps the trailing comment of a single-line block.
     *
     * @return the text, or {@code null} when the block of an owned key spans several lines and holds a comment, as
     *         {@link #holdsComment} finds one, which could not be kept
     */
    private static @Nullable String editedChunk(Chunk chunk, PersonIndex.Entry entry, Set<Key> owned) {
        Key key = chunk.key();
        if (key == null || !owned.contains(key)) {
            return chunk.text();
        }
        String replacement = block(key, entry);
        String original = chunk.text();
        int end = original.indexOf('\n');
        if (end < original.length() - 1) {
            return holdsComment(original) ? null : replacement;
        }
        String line = original.substring(0, end);
        int comment = commentStart(line);
        if (comment < 0) {
            return replacement;
        }
        if (replacement.isEmpty()) {
            // the key is removed: its trailing comment stays on a line of its own
            return line.substring(comment) + "\n";
        }
        while (comment > 0 && isSpace(line.charAt(comment - 1))) {
            comment--;
        }
        int replacedEnd = replacement.indexOf('\n');
        return replacement.substring(0, replacedEnd) + line.substring(comment) + replacement.substring(replacedEnd);
    }

    /**
     * The index of the {@code #} that starts the comment of a key line, or {@code -1} when it holds none: the search of
     * {@link #holdsComment}, so a {@code #} inside a quoted scalar of a flow value counts as none here either, and a
     * quoted scalar that does not end on the line holds the rest of it.
     */
    private static int commentStart(String line) {
        int start = new CommentScan().next(line);
        return start == CommentScan.UNCLOSED ? -1 : start;
    }

    /**
     * Tells whether a text holds a bare carriage return: one followed by a character other than a line feed. YAML reads
     * it as a line break (YAML 1.2.2, 5.4 Line Break Characters), so a {@code #} after it may start a comment, but the
     * search of {@link #holdsComment} and the edit line by line split the lines at line feeds only. A carriage return
     * before a line feed, as in a file with CRLF line ends, and one that ends the text are not bare.
     */
    private static boolean hasBareCarriageReturn(String text) {
        int index = text.indexOf('\r');
        while (index >= 0 && index + 1 < text.length()) {
            if (text.charAt(index + 1) != '\n') {
                return true;
            }
            index = text.indexOf('\r', index + 1);
        }
        return false;
    }

    /** Tells whether a character is a space or a tab, the whitespace before a comment. */
    private static boolean isSpace(char c) {
        return c == ' ' || c == '\t';
    }

    /** The index of the chunk of every key of the entry, or {@code null} when a key is written twice. */
    private static @Nullable Map<Key, Integer> positions(List<Chunk> chunks) {
        Map<Key, Integer> positions = new EnumMap<>(Key.class);
        for (int index = 0; index < chunks.size(); index++) {
            Key key = chunks.get(index).key();
            if (key != null && positions.put(key, index) != null) {
                return null;
            }
        }
        return positions;
    }

    /**
     * The blocks of the owned keys the file lacks, by the index of the chunk they go before: that of the next key of the
     * canonical order the file holds, or the end.
     */
    private static Map<Integer, StringBuilder> insertions(Map<Key, Integer> positions, int end,
            PersonIndex.Entry entry, Set<Key> owned) {
        Map<Integer, StringBuilder> inserted = new HashMap<>();
        for (Key key : Key.values()) {
            if (owned.contains(key) && !positions.containsKey(key)) {
                int anchor = Arrays.stream(Key.values()).filter(next -> next.ordinal() > key.ordinal())
                        .map(positions::get).filter(Objects::nonNull).findFirst().orElse(end);
                inserted.computeIfAbsent(anchor, at -> new StringBuilder()).append(block(key, entry));
            }
        }
        return inserted;
    }

    /** Appends the blocks inserted before the chunk of an index, if any. */
    private static void appendInserted(StringBuilder edited, Map<Integer, StringBuilder> inserted, int index) {
        StringBuilder before = inserted.get(index);
        if (before != null) {
            edited.append(before);
        }
    }

    /**
     * Tells whether an edited file reads back as the entry and holds every key that is not owned with the value the
     * original file holds, compared at every depth; the items of a sequence at the top level are compared as a set,
     * since the order of the memberships, which the canonical form sorts, carries nothing.
     */
    private static boolean readsBack(byte[] original, byte[] edited, PersonIndex.Entry entry, Set<Key> owned) {
        if (!PersonIndex.parse(edited, entry.member().pseudonym()).equals(Optional.of(entry))) {
            return false;
        }
        StoreResult<Object> before = DirectoryYaml.read(original);
        StoreResult<Object> after = DirectoryYaml.read(edited);
        if (!before.isOk() || !after.isOk() || !(before.value() instanceof Map<?, ?> kept)
                || !(after.value() instanceof Map<?, ?> written)) {
            return false;
        }
        return others(kept, owned).equals(others(written, owned));
    }

    /** The keys of a read file that are not owned, each sequence among their values as the set of its items. */
    private static Map<Object, Object> others(Map<?, ?> read, Set<Key> owned) {
        Map<Object, Object> others = new HashMap<>();
        read.forEach((key, value) -> others.put(key, value instanceof List<?> items ? new HashSet<>(items) : value));
        for (Key key : owned) {
            others.remove(key.yamlName);
        }
        return others;
    }

    /**
     * Splits a text whose last line ends with a line feed into chunks: a block of a top-level key, its line with the
     * lines below it that are indented or sequence entries, and the other lines, comments, blank lines and document
     * markers at the start of a line, each a chunk without a key. Comments and blank lines that end a block are not
     * part of it, so the replacement of a block keeps them.
     */
    private static List<Chunk> chunks(String text) {
        var chunker = new Chunker();
        for (String line : text.split("(?<=\n)")) {
            chunker.accept(line);
        }
        return chunker.finish();
    }

    /** The splitting of {@link #chunks}, one line at a time: the open block and the blank or comment lines below it. */
    private static final class Chunker {

        private final List<Chunk> chunks = new ArrayList<>();
        private final StringBuilder trailing = new StringBuilder();
        private @Nullable StringBuilder block;
        private @Nullable Key blockKey;

        /** Takes the next line, with its line feed. */
        void accept(String line) {
            StringBuilder open = block;
            if (open != null) {
                if (isBlankOrComment(line)) {
                    trailing.append(line);
                    return;
                }
                if (isBelow(line)) {
                    open.append(trailing).append(line);
                    trailing.setLength(0);
                    return;
                }
                close(open);
            }
            Matcher keyLine = TOP_LEVEL_KEY.matcher(line);
            if (keyLine.lookingAt()) {
                block = new StringBuilder(line);
                blockKey = Key.named(keyLine.group(1));
            } else {
                chunks.add(new Chunk(null, line));
            }
        }

        /** The chunks of every line taken, the open block closed. */
        List<Chunk> finish() {
            StringBuilder open = block;
            if (open != null) {
                close(open);
            }
            return chunks;
        }

        /** Adds the open block and the lines that end it as chunks. */
        private void close(StringBuilder open) {
            chunks.add(new Chunk(blockKey, open.toString()));
            if (!trailing.isEmpty()) {
                chunks.add(new Chunk(null, trailing.toString()));
                trailing.setLength(0);
            }
            block = null;
        }

        /** Tells whether a line belongs to the block above it: indented, or an entry of a sequence at the start. */
        private static boolean isBelow(String line) {
            if (line.startsWith(" ") || line.startsWith("\t")) {
                return true;
            }
            return line.startsWith("-") && (line.length() == 1 || Character.isWhitespace(line.charAt(1)));
        }

        /** Tells whether a line is blank or a comment at its start. */
        private static boolean isBlankOrComment(String line) {
            return line.isBlank() || line.startsWith("#");
        }
    }

    /**
     * The block of an owned key with the value the entry holds; empty for {@code contacts}, {@code initials} or
     * {@code image} the entry does not hold, so the key is removed.
     */
    private static String block(Key key, PersonIndex.Entry entry) {
        var text = new StringBuilder();
        PersonEntry.Member member = entry.member();
        switch (key) {
            case SUBJECT_HASH -> appendScalar(text, key, Objects.requireNonNull(entry.subjectHash()));
            case CONFIRMED -> appendScalar(text, key, Objects.requireNonNull(entry.confirmed()).toString());
            case NAME -> appendScalar(text, key, member.name());
            case MEMBERSHIPS -> appendMemberships(text, member.memberships(), "");
            case CONTACTS -> appendContacts(text, member.contacts());
            case INITIALS -> {
                String initials = member.initials();
                if (initials != null) {
                    appendScalar(text, key, initials);
                }
            }
            case IMAGE -> appendImage(text, member.image());
            case TAGS -> appendTags(text, member.tags());
            case SINCE -> appendScalar(text, key, entry.since().toString());
        }
        return text.toString();
    }

    /** Appends a top-level key with a double-quoted scalar. */
    private static void appendScalar(StringBuilder text, Key key, String value) {
        text.append(key.yamlName).append(": ").append(quoted(value)).append('\n');
    }

    /** Appends the key {@code contacts} with its sequence in the given order, nothing for no contact. */
    private static void appendContacts(StringBuilder text, List<PersonEntry.Contact> contacts) {
        if (contacts.isEmpty()) {
            return;
        }
        text.append(PersonIndex.CONTACTS).append(":\n");
        for (PersonEntry.Contact contact : contacts) {
            text.append("  - ").append(PersonIndex.TYPE).append(": ").append(quoted(contact.type())).append('\n');
            text.append("    ").append(PersonIndex.VALUE).append(": ").append(quoted(contact.value())).append('\n');
            if (contact.preferred()) {
                text.append("    ").append(PersonIndex.PREFERRED).append(": true\n");
            }
        }
    }

    /** Appends the tags as a block sequence of quoted strings; nothing for an entry without tags. */
    private static void appendTags(StringBuilder text, List<String> tags) {
        if (tags.isEmpty()) {
            return;
        }
        text.append(PersonIndex.TAGS).append(":\n");
        for (String tag : tags) {
            text.append("  - ").append(quoted(tag)).append('\n');
        }
    }

    /** Appends the key {@code image} with its format and blob id, nothing for no image. */
    private static void appendImage(StringBuilder text, PersonEntry.@Nullable Image image) {
        if (image == null) {
            return;
        }
        text.append(PersonIndex.IMAGE).append(":\n");
        text.append("  ").append(PersonIndex.FORMAT).append(": ").append(quoted(image.format())).append('\n');
        text.append("  ").append(PersonIndex.ID).append(": ").append(quoted(image.id())).append('\n');
    }

    /** The keys of an entry file, in the canonical order of {@link #entry}. */
    enum Key {

        /** {@value PersonIndex#SUBJECT_HASH}, of a bound entry. */
        SUBJECT_HASH(PersonIndex.SUBJECT_HASH),

        /** {@value PersonIndex#CONFIRMED}, of a bound entry. */
        CONFIRMED(PersonIndex.CONFIRMED),

        /** {@value PersonIndex#NAME}. */
        NAME(PersonIndex.NAME),

        /** {@value PersonIndex#MEMBERSHIPS}. */
        MEMBERSHIPS(PersonIndex.MEMBERSHIPS),

        /** {@value PersonIndex#CONTACTS}, absent for an entry without contacts. */
        CONTACTS(PersonIndex.CONTACTS),

        /** {@value PersonIndex#INITIALS}, absent for an entry without initials. */
        INITIALS(PersonIndex.INITIALS),

        /** {@value PersonIndex#IMAGE}, absent for an entry without an image. */
        IMAGE(PersonIndex.IMAGE),

        /** The tags of the person. */
        TAGS(PersonIndex.TAGS),

        /** {@value PersonIndex#SINCE}. */
        SINCE(PersonIndex.SINCE);

        private final String yamlName;

        Key(String yamlName) {
            this.yamlName = yamlName;
        }

        /** The key of a name, or {@code null} for a key the operator added. */
        static @Nullable Key named(String name) {
            return Arrays.stream(values()).filter(key -> key.yamlName.equals(name)).findFirst().orElse(null);
        }
    }

    /**
     * A chunk of an entry file.
     *
     * @param key  the key of the block, or {@code null} for a key the operator added or a line outside a block
     * @param text the lines, each with its line feed
     */
    private record Chunk(@Nullable Key key, String text) {
    }

    /**
     * Emits one item of {@code erasures.yaml}, to be appended to the file.
     *
     * @param pseudonym   the erased pseudonym
     * @param date        the date of the erasure
     * @param memberships the memberships the entry held
     * @return the item, a sequence entry of the root sequence, in UTF-8
     */
    static byte[] erasureItem(String pseudonym, LocalDate date, Set<Membership> memberships) {
        var text = new StringBuilder();
        text.append("- ").append(PersonIndex.PSEUDONYM).append(": ").append(quoted(pseudonym)).append('\n');
        text.append("  ").append(PersonIndex.DATE).append(": ").append(quoted(date.toString())).append('\n');
        appendMemberships(text, memberships, "  ");
        return text.toString().getBytes(UTF_8);
    }

    /**
     * Appends an item to the content of {@code erasures.yaml}: the earlier items are kept byte for byte, and a missing
     * line feed at the end is added before the item. A file whose only content, blank lines, comments, directives and
     * the document start marker aside, is the empty flow sequence {@code []} on a line of its own, which the reading
     * reads as no item, is appended to as an empty sequence: that line gives way to the item, its trailing comment
     * staying on a line of its own, and every other line is kept. The size of the result is not bounded here; the caller checks it against
     * {@value DirectoryYaml#MAX_FILE_BYTES}, the bound of the reading.
     *
     * @param erasures the content of {@code erasures.yaml}, or {@code null} when the tip holds none
     * @param item     the item, as {@link #erasureItem} emits it
     * @return the new content, or {@code null} when the existing content is neither a block sequence at its root nor the
     *         empty flow sequence, or the content with the item, being within that bound, would not read as one block
     *         sequence (a file ending with a document-end marker, after which the item would start a second document),
     *         so that the item cannot be appended as its next element
     */
    static byte @Nullable [] appendErasure(byte @Nullable [] erasures, byte[] item) {
        if (erasures == null) {
            return item.clone();
        }
        byte[] sequence = erasures;
        if (!isBlockSequence(sequence)) {
            byte @Nullable [] emptied = withoutEmptyFlowSequence(sequence);
            if (emptied == null) {
                return null;
            }
            sequence = emptied;
        }
        var appended = new ByteArrayOutputStream(sequence.length + item.length + 1);
        appended.writeBytes(sequence);
        if (sequence.length > 0 && sequence[sequence.length - 1] != '\n') {
            appended.write('\n');
        }
        appended.writeBytes(item);
        byte[] content = appended.toByteArray();
        if (content.length <= DirectoryYaml.MAX_FILE_BYTES && !readsAsSequence(content)) {
            return null;
        }
        return content;
    }

    /**
     * The content of a file whose only content, blank lines, comments, directives and the document start marker
     * aside, is the empty flow sequence {@code []} on a line of its own, with that line removed and its trailing
     * comment kept on a line of its own; every other line stays as written, and a byte order mark the file starts with
     * stays at its start, as {@link #holdsNoContent} skips it.
     *
     * @return the content without the empty flow sequence, or {@code null} for any other file, one that is no valid
     *         UTF-8 included: rewriting it would replace its bytes
     */
    private static byte @Nullable [] withoutEmptyFlowSequence(byte[] content) {
        @Nullable String decoded = decoded(content);
        if (decoded == null) {
            return null;
        }
        String bom = startsWithByteOrderMark(decoded) ? String.valueOf(BYTE_ORDER_MARK) : "";
        String text = decoded.substring(bom.length());
        String[] lines = text.split("\n", -1);
        int found = -1;
        for (int index = 0; index < lines.length; index++) {
            if (EMPTY_FLOW_SEQUENCE.matcher(lines[index]).matches()) {
                if (found >= 0) {
                    return null;
                }
                found = index;
            } else if (!isOutsideContent(lines[index])) {
                return null;
            }
        }
        return found < 0 ? null : (bom + withoutLine(lines, found)).getBytes(UTF_8);
    }

    /** Tells whether a text starts with the byte order mark U+FEFF. */
    private static boolean startsWithByteOrderMark(String text) {
        return !text.isEmpty() && text.charAt(0) == BYTE_ORDER_MARK;
    }

    /** The lines joined again, the line of the empty flow sequence removed and its trailing comment kept. */
    private static String withoutLine(String[] lines, int found) {
        Matcher flow = EMPTY_FLOW_SEQUENCE.matcher(lines[found]);
        @Nullable String comment = flow.matches() ? flow.group(1) : null;
        var kept = new StringBuilder();
        for (int index = 0; index < lines.length; index++) {
            String line = lines[index];
            if (index == found) {
                if (comment == null) {
                    continue;
                }
                line = comment.strip();
            }
            kept.append(line);
            if (index < lines.length - 1) {
                kept.append('\n');
            }
        }
        return kept.toString();
    }

    /**
     * Tells whether a content holds no document content: every line is blank, a comment, a directive or a start marker,
     * after a byte order mark if it starts with one. A content that is no valid UTF-8 holds no such lines: it is not
     * decoded with replacement characters, which would take a comment with a broken byte for empty.
     */
    static boolean holdsNoContent(byte[] content) {
        @Nullable String text = decoded(content);
        if (text == null) {
            return false;
        }
        if (startsWithByteOrderMark(text)) {
            text = text.substring(1);
        }
        return text.lines().allMatch(PersonYaml::isOutsideContent);
    }

    /** The content as text, or {@code null} when it is no valid UTF-8. */
    private static @Nullable String decoded(byte[] content) {
        try {
            return UTF_8.newDecoder().decode(ByteBuffer.wrap(content)).toString();
        } catch (CharacterCodingException e) {
            return null;
        }
    }

    /** Tells whether a line holds no content of the document: blank, a comment, a directive or the start marker. */
    private static boolean isOutsideContent(String line) {
        String trimmed = line.strip();
        return trimmed.isEmpty() || trimmed.startsWith("#") || trimmed.startsWith("%") || "---".equals(trimmed);
    }

    /** Tells whether a content reads as one YAML document whose root is a sequence. */
    private static boolean readsAsSequence(byte[] content) {
        StoreResult<Object> read = DirectoryYaml.read(content);
        return read.isOk() && read.value() instanceof List<?>;
    }

    /**
     * Tells whether a file is empty of content or holds a block sequence at its root: its first line that is neither
     * blank, nor a comment, nor a document marker starts a sequence entry with {@code -}, after a byte order mark if the
     * file starts with one, as {@link #holdsNoContent} skips it, and the file reads as a sequence.
     */
    private static boolean isBlockSequence(byte[] content) {
        String text = new String(content, UTF_8);
        if (startsWithByteOrderMark(text)) {
            text = text.substring(1);
        }
        for (String line : text.split("\n", -1)) {
            String trimmed = line.strip();
            if (isOutsideContent(line)) {
                continue;
            }
            if (!line.startsWith("-") || !(trimmed.length() == 1 || Character.isWhitespace(trimmed.charAt(1)))) {
                return false;
            }
            return readsAsSequence(content);
        }
        return true;
    }

    /** Appends the key {@code memberships} with its sequence, indented below the given prefix. */
    private static void appendMemberships(StringBuilder text, Set<Membership> memberships, String indent) {
        List<Membership> sorted = memberships.stream().sorted(ORDER).toList();
        text.append(indent).append(PersonIndex.MEMBERSHIPS).append(':');
        if (sorted.isEmpty()) {
            text.append(" []\n");
            return;
        }
        text.append('\n');
        for (Membership membership : sorted) {
            text.append(indent).append("  - ").append(PersonIndex.TEAM).append(": ").append(quoted(membership.team()))
                    .append('\n');
            text.append(indent).append("    ").append(PersonIndex.ROLE).append(": ").append(quoted(membership.role()))
                    .append('\n');
        }
    }

    /**
     * Quotes a string as a double-quoted YAML scalar: the backslash, the double quote and every character a reader
     * could fold or drop (C0 and C1 controls, DEL, the line and paragraph separators, the byte order mark and the
     * non-characters U+FFFE and U+FFFF) are escaped.
     */
    static String quoted(String value) {
        var text = new StringBuilder(value.length() + 2).append('"');
        for (int index = 0; index < value.length(); index++) {
            char c = value.charAt(index);
            switch (c) {
                case '\\' -> text.append("\\\\");
                case '"' -> text.append("\\\"");
                case '\n' -> text.append("\\n");
                case '\t' -> text.append("\\t");
                default -> {
                    if (escaped(c)) {
                        text.append(String.format("\\u%04X", (int) c));
                    } else {
                        text.append(c);
                    }
                }
            }
        }
        return text.append('"').toString();
    }

    private static boolean escaped(char c) {
        return c < 0x20 || (c >= 0x7F && c <= 0x9F) || c == LINE_SEPARATOR || c == PARAGRAPH_SEPARATOR
                || c == BYTE_ORDER_MARK || c >= NON_CHARACTER_FFFE;
    }

    /**
     * Tells whether a text holds an unpaired surrogate, which UTF-8 cannot carry, so that the written entry would not
     * read back as the text.
     *
     * @param text the text
     * @return whether it holds one
     */
    static boolean hasUnpairedSurrogate(String text) {
        int index = 0;
        while (index < text.length()) {
            char c = text.charAt(index);
            if (Character.isLowSurrogate(c)) {
                return true;
            }
            if (Character.isHighSurrogate(c)) {
                if (index + 1 >= text.length() || !Character.isLowSurrogate(text.charAt(index + 1))) {
                    return true;
                }
                index += 2;
            } else {
                index++;
            }
        }
        return false;
    }
}
