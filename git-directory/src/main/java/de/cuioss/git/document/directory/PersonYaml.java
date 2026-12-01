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
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;


import de.cuioss.git.document.store.Membership;
import de.cuioss.git.document.store.StoreResult;
import org.jspecify.annotations.Nullable;

/**
 * The canonical form of what the person directory {@code git} writes: a person entry {@code persons/<pseudonym>.yaml}
 * and an item of {@code erasures.yaml}, together with the update of {@code confirmed} in an entry file and the
 * appending of an item to {@code erasures.yaml}. Every string is a double-quoted YAML scalar, escaped so that
 * {@link DirectoryYaml} reads back exactly the value written; the memberships are written in ascending order of team and
 * role, so one entry has one form. The keys are those {@link PersonIndex} reads: {@code subject-hash} and
 * {@code confirmed} for a bound entry only, then {@code name}, {@code memberships} and {@code since}.
 */
final class PersonYaml {

    private static final Comparator<Membership> ORDER = Comparator.comparing(Membership::team)
            .thenComparing(Membership::role);

    /** A top-level line {@code confirmed:} of an entry file, without its line feed. */
    private static final Pattern CONFIRMED_LINE = Pattern.compile("(?m)^confirmed:[^\\r\\n]*");

    private PersonYaml() {
    }

    /**
     * Emits a person entry.
     *
     * @param subjectHash the subject hash of a bound entry, or {@code null} for an unbound one
     * @param confirmed   the date of the last confirmation of a bound entry, or {@code null} for an unbound one
     * @param name        the name of the person, non-blank and free of unpaired surrogates
     * @param memberships the memberships
     * @param since       the date the entry was created
     * @return the content of the entry file, in UTF-8
     */
    static byte[] entry(@Nullable String subjectHash, @Nullable LocalDate confirmed, String name,
            Set<Membership> memberships, LocalDate since) {
        var text = new StringBuilder();
        if (subjectHash != null && confirmed != null) {
            text.append("subject-hash: ").append(quoted(subjectHash)).append('\n');
            text.append("confirmed: ").append(quoted(confirmed.toString())).append('\n');
        }
        text.append("name: ").append(quoted(name)).append('\n');
        appendMemberships(text, memberships, "");
        text.append("since: ").append(quoted(since.toString())).append('\n');
        return text.toString().getBytes(UTF_8);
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
        text.append("- pseudonym: ").append(quoted(pseudonym)).append('\n');
        text.append("  date: ").append(quoted(date.toString())).append('\n');
        appendMemberships(text, memberships, "  ");
        return text.toString().getBytes(UTF_8);
    }

    /**
     * Sets {@code confirmed} of a bound entry (GDR-DIR-5): the one top-level line {@code confirmed:} of the file is
     * replaced, so every further key the operator added stays as written; a file without exactly one such line, a flow
     * mapping for example, is emitted anew in the canonical form of {@link #entry}.
     *
     * @param content the content of the entry file, read as the bound entry {@code entry}
     * @param entry   the entry the content holds, bound
     * @param today   the date of the confirmation
     * @return the content of the entry file with {@code confirmed} today, in UTF-8
     */
    static byte[] confirmed(byte[] content, PersonIndex.Entry entry, LocalDate today) {
        String text = new String(content, UTF_8);
        if (CONFIRMED_LINE.matcher(text).results().count() == 1) {
            return CONFIRMED_LINE.matcher(text)
                    .replaceFirst(Matcher.quoteReplacement("confirmed: " + quoted(today.toString())))
                    .getBytes(UTF_8);
        }
        return entry(entry.subjectHash(), today, entry.member().name(), entry.member().memberships(), entry.since());
    }

    /**
     * Appends an item to the content of {@code erasures.yaml}: the earlier items are kept byte for byte, and a missing
     * line feed at the end is added before the item. The size of the result is not bounded here; the caller checks it
     * against {@value DirectoryYaml#MAX_FILE_BYTES}, the bound of the reading.
     *
     * @param erasures the content of {@code erasures.yaml}, or {@code null} when the tip holds none
     * @param item     the item, as {@link #erasureItem} emits it
     * @return the new content, or {@code null} when the existing content is not a block sequence at its root, so that
     *         the item cannot be appended as its next element
     */
    static byte @Nullable [] appendErasure(byte @Nullable [] erasures, byte[] item) {
        if (erasures == null) {
            return item.clone();
        }
        if (!isBlockSequence(erasures)) {
            return null;
        }
        var appended = new ByteArrayOutputStream(erasures.length + item.length + 1);
        appended.writeBytes(erasures);
        if (erasures.length > 0 && erasures[erasures.length - 1] != '\n') {
            appended.write('\n');
        }
        appended.writeBytes(item);
        return appended.toByteArray();
    }

    /**
     * Tells whether a file is empty of content or holds a block sequence at its root: its first line that is neither
     * blank, nor a comment, nor a document marker starts a sequence entry with {@code -}, and the file reads as a
     * sequence.
     */
    private static boolean isBlockSequence(byte[] content) {
        String text = new String(content, UTF_8);
        for (String line : text.split("\n", -1)) {
            String trimmed = line.strip();
            if (trimmed.isEmpty() || trimmed.startsWith("#") || trimmed.startsWith("%") || "---".equals(trimmed)) {
                continue;
            }
            if (!line.startsWith("-") || !(trimmed.length() == 1 || Character.isWhitespace(trimmed.charAt(1)))) {
                return false;
            }
            StoreResult<Object> read = DirectoryYaml.read(content);
            return read.isOk() && read.value() instanceof List<?>;
        }
        return true;
    }

    /** Appends the key {@code memberships} with its sequence, indented below the given prefix. */
    private static void appendMemberships(StringBuilder text, Set<Membership> memberships, String indent) {
        List<Membership> sorted = memberships.stream().sorted(ORDER).toList();
        if (sorted.isEmpty()) {
            text.append(indent).append("memberships: []\n");
            return;
        }
        text.append(indent).append("memberships:\n");
        for (Membership membership : sorted) {
            text.append(indent).append("  - team: ").append(quoted(membership.team())).append('\n');
            text.append(indent).append("    role: ").append(quoted(membership.role())).append('\n');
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
        return c < 0x20 || (c >= 0x7F && c <= 0x9F) || c == ' ' || c == ' ' || c == '﻿'
                || c == '￾' || c == '￿';
    }

    /**
     * Tells whether a text holds an unpaired surrogate, which UTF-8 cannot carry, so that the written entry would not
     * read back as the text.
     *
     * @param text the text
     * @return whether it holds one
     */
    static boolean hasUnpairedSurrogate(String text) {
        for (int index = 0; index < text.length(); index++) {
            char c = text.charAt(index);
            if (Character.isHighSurrogate(c)) {
                if (index + 1 >= text.length() || !Character.isLowSurrogate(text.charAt(index + 1))) {
                    return true;
                }
                index++;
            } else if (Character.isLowSurrogate(c)) {
                return true;
            }
        }
        return false;
    }
}
