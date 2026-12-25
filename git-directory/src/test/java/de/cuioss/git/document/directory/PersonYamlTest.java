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
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;


import de.cuioss.git.document.store.Membership;
import de.cuioss.git.document.store.PersonEntry;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * GDR-DIR-3, GDR-DIR-5 and GDR-DIR-7: the search of {@link PersonYaml#holdsComment} for a comment the edit of an entry
 * file would drop, which tells a real comment from a {@code #} inside a quoted value; GDR-DIR-16: the keys
 * {@code contacts}, {@code initials} and {@code image} written, read back and edited line by line.
 */
@EnableGeneratorController
@DisplayName("PersonYaml: the comment search and the keys of an entry")
class PersonYamlTest {

    private static final String PSEUDONYM = "p-00000000000000000000000001";
    private static final LocalDate NEW_DATE = LocalDate.of(2020, 6, 1);
    private static final Set<PersonYaml.Key> CONFIRMED = Set.of(PersonYaml.Key.CONFIRMED);
    /** The lines of a bound entry above its {@code confirmed}. */
    private static final String BOUND_HEAD = "subject-hash: " + "a".repeat(64) + "\n";
    /** The lines of a bound entry below its {@code confirmed}. */
    private static final String BOUND_TAIL = "name: x\nmemberships: []\nsince: 2020-01-01\n";

    @Test
    @DisplayName("A comment with a byte that is no UTF-8 is not taken for an empty content")
    void shouldNotTakeInvalidUtf8ForNoContent() {
        byte[] broken = {'#', ' ', (byte) 0xFF, '\n'};

        assertAll(
                () -> assertTrue(PersonYaml.holdsNoContent("# comment\n".getBytes(UTF_8)), "a comment"),
                () -> assertFalse(PersonYaml.holdsNoContent(broken), "the same with a broken byte"),
                () -> assertEquals(PersonIndex.Erasure.UNREADABLE, PersonIndex.erasure(broken, PSEUDONYM),
                        "the erasure check"));
    }

    @Test
    @DisplayName("Erasures with a byte that is no UTF-8 beside the empty flow sequence are not rewritten")
    void shouldNotRewriteInvalidUtf8BesideAnEmptyFlowSequence() {
        byte[] broken = {'#', ' ', (byte) 0xFF, '\n', '[', ']', '\n'};
        byte[] valid = "# gelöscht\n[]\n".getBytes(UTF_8);
        byte[] item = PersonYaml.erasureItem(PSEUDONYM, NEW_DATE, Set.of());

        assertAll(
                () -> assertTrue(new String(Objects.requireNonNull(PersonYaml.appendErasure(valid, item)), UTF_8)
                        .startsWith("# gelöscht\n- "), "a comment in UTF-8 is kept"),
                () -> assertNull(PersonYaml.appendErasure(broken, item), "a broken byte is refused"));
    }

    @Test
    @DisplayName("GDR-DIR-6: erasures starting with a byte order mark before a block sequence are appended to, the mark and the earlier items kept")
    void shouldAppendToBlockSequenceAfterByteOrderMark() {
        String earlier = """
                ﻿# erased persons
                - pseudonym: p-00000000000000000000000009
                  date: 2026-01-01
                  memberships: []
                """;
        byte[] item = PersonYaml.erasureItem(PSEUDONYM, NEW_DATE, Set.of());

        byte @Nullable [] appended = PersonYaml.appendErasure(earlier.getBytes(UTF_8), item);

        assertEquals(earlier + new String(item, UTF_8), text(appended),
                "the item follows the earlier items, which keep the byte order mark");
    }

    @Test
    @DisplayName("GDR-DIR-6: erasures starting with a byte order mark before the empty flow sequence give way to the item, the mark and the comments kept")
    void shouldAppendToEmptyFlowSequenceAfterByteOrderMark() {
        String empty = "\uFEFF# erased persons\n[] # none yet\n";
        byte[] item = PersonYaml.erasureItem(PSEUDONYM, NEW_DATE, Set.of());

        byte @Nullable [] appended = PersonYaml.appendErasure(empty.getBytes(UTF_8), item);

        assertEquals("\uFEFF# erased persons\n# none yet\n" + new String(item, UTF_8), text(appended),
                "the line of the empty sequence gives way to the item, its comment kept on a line of its own");
    }

    @ParameterizedTest(name = "no comment in: {0}")
    @ValueSource(strings = {
            "memberships:\n  - team: \"Team #1\"\n    role: \"C#\"\n",
            "memberships:\n  - team: 'Team #1'\n    role: 'it''s #2'\n",
            "name: \"a \\\" # b\"\n",
            "name: a#b\n",
            "{name: \"x\", memberships: [{team: \"Team #1\", role: 'C#'}], since: \"2020-01-01\"}\n",
            "memberships: [\"#1\", '#2']\n",
            "- pseudonym: \"p\"\n  memberships: []\n"
    })
    @DisplayName("A # inside a quoted value or a plain scalar is no comment")
    void shouldFindNoCommentInQuotedValue(String text) {
        assertFalse(PersonYaml.holdsComment(text), "no comment");
    }

    @ParameterizedTest(name = "a comment in: {0}")
    @ValueSource(strings = {
            "# a comment line\nname: x\n",
            "memberships:\n  # granted by the board\n  - team: t\n",
            "memberships:\n  - team: \"Team #1\" # granted\n",
            "name: 'x' # note\n",
            "name: a - 'b # c'\n",
            "name: O'Brien # note\n",
            "name: \"not closed # here\n",
            "{name: \"x\"} # kept by the operator\n"
    })
    @DisplayName("A # at the start of a line or after whitespace outside every quoted scalar is a comment")
    void shouldFindRealComment(String text) {
        assertTrue(PersonYaml.holdsComment(text), "a comment");
    }

    @ParameterizedTest(name = "a comment in: {0}")
    @ValueSource(strings = {
            "name: Ada\n  \"Lovelace # the first programmer\"\n",
            "name: Ada\n  'Lovelace # the first programmer'\n",
            "memberships: Ada\n  \"Lovelace # the first programmer\"\n",
            "name:\n  Ada\n  \"Lovelace # the first programmer\"\n",
            "name: Ada\n\n  \"Lovelace # the first programmer\"\n",
            "name: Ada\n  Augusta\n  'Lovelace # the first programmer'\n"
    })
    @DisplayName("A quote that opens a continuation line of a plain scalar is text, so a # after whitespace on it is a comment")
    void shouldFindCommentOnPlainContinuationLine(String text) {
        assertTrue(PersonYaml.holdsComment(text), "a comment");
    }

    @ParameterizedTest(name = "no comment in: {0}")
    @ValueSource(strings = {
            "name: Ada\n  Lovelace\n",
            "name: Ada\n  \"Lovelace\"\n",
            "name:\n  \"Ada # Lovelace\"\n",
            "memberships:\n  - \"Team #1\"\n",
            "memberships: [\"a\",\n  \"Team #1\"]\n",
            "name: \"x\"\nmemberships:\n  - team: \"Team #1\"\n    role: 'C#'\n"
    })
    @DisplayName("A plain multi-line scalar without a hash, or a quote where a value starts on the next line, holds no comment")
    void shouldFindNoCommentAcrossLines(String text) {
        assertFalse(PersonYaml.holdsComment(text), "no comment");
    }

    @ParameterizedTest(name = "a comment in: {0}")
    @ValueSource(strings = {
            "name: |\n  a: [\nmemberships:\n  - team: x, \"y # z\"\n    role: r\n",
            "memberships:\n  - team: |\n      a: [\n    role: r, \"x # y\"\n"
    })
    @DisplayName("A block scalar leaks no state into the lines below it, so a later comment is found")
    void shouldFindCommentAfterBlockScalar(String text) {
        assertTrue(PersonYaml.holdsComment(text), "a comment");
    }

    @ParameterizedTest(name = "may hold a comment: {0}")
    @ValueSource(strings = {
            "name: |\n  Ada Lovelace\n",
            "name: >-\n  Ada\n  Lovelace\n",
            "name: |2+\n  Ada\n",
            "memberships:\n  - team: >\n      x\n    role: r\n",
            "memberships:\n  - |\n    x\n",
            "memberships:\n  - a\n  - |\n    x\n"
    })
    @DisplayName("A block scalar, even without a hash, counts as a comment: the scan refuses rather than classify it")
    void shouldTakeBlockScalarAsComment(String text) {
        assertTrue(PersonYaml.holdsComment(text), "may hold a comment");
    }

    @ParameterizedTest(name = "may hold a comment: {0}")
    @ValueSource(strings = {
            "memberships: [\"a\",\n",
            "memberships: [\"a\", {team: \"b\"\n",
            "name: x\nmemberships: [\n"
    })
    @DisplayName("A flow collection that does not end in the text counts as a comment")
    void shouldTakeUnbalancedFlowAsComment(String text) {
        assertTrue(PersonYaml.holdsComment(text), "may hold a comment");
    }

    @ParameterizedTest(name = "may hold a comment: {0}")
    @ValueSource(strings = {
            "name: !!str \"a # b\"\n",
            "name: &anchor \"a # b\"\n",
            "name: x\t# note\n",
            "memberships:\n  - \"a\"\n  - \"b # c\"\n"
    })
    @DisplayName("A tag or anchor before a quote, a tab before a hash, a second quoted item of a block sequence count as a comment")
    void shouldErrOnTheSideOfComment(String text) {
        assertTrue(PersonYaml.holdsComment(text), "may hold a comment");
    }

    @ParameterizedTest(name = "no comment in: {0}")
    @ValueSource(strings = {
            "role: \"a|b\"\n",
            "role: \"a>b\"\n",
            "team: x > y\n",
            "team: x | y\n",
            "role: a|b\n",
            "memberships: []\n",
            "name: \"Ada\"\nmemberships:\n  - team: \"Team #1\"\n    role: \"C#\"\n  - team: \"Team #2\"\n    role: \"F# 'x'\"\nsince: \"2026-11-17\"\n"
    })
    @DisplayName("A | or > inside a value, and the module's own forms, hold no comment")
    void shouldNotTakeIndicatorInsideValueAsBlockScalar(String text) {
        assertFalse(PersonYaml.holdsComment(text), "no comment");
    }

    @ParameterizedTest(name = "may hold a comment: {0}")
    @ValueSource(strings = {
            "confirmed: 2020-01-01\r# verified by payroll\n",
            "name: x\r# note",
            "name: x\rnote: y\n",
            "name: x\r\r\nnote: y\r\n"
    })
    @DisplayName("A bare carriage return, a line break of YAML the scan does not split at, counts as a comment")
    void shouldTakeBareCarriageReturnAsComment(String text) {
        assertTrue(PersonYaml.holdsComment(text), "may hold a comment");
    }

    @ParameterizedTest(name = "no comment in: {0}")
    @ValueSource(strings = {
            "confirmed: \"2020-01-01\"\r\nname: \"x\"\r\n",
            "name: \"x\"\r\nmemberships: []\r",
            "name: \"a\\r# b\"\n"
    })
    @DisplayName("A carriage return before a line feed or at the end of the text, or an escaped one, is no bare carriage return")
    void shouldNotTakeCrlfAsBareCarriageReturn(String text) {
        assertFalse(PersonYaml.holdsComment(text), "no comment");
    }

    @Test
    @DisplayName("updated() refuses an entry whose comment follows a bare carriage return, and never glues it onto the value")
    void shouldRefuseUpdateAfterBareCarriageReturn() {
        byte[] content = (BOUND_HEAD + "confirmed: 2020-01-01\r# verified by payroll\n" + BOUND_TAIL).getBytes(UTF_8);

        byte @Nullable [] updated = PersonYaml.updated(content, confirmedOn(content), CONFIRMED);

        assertNull(updated, () -> "nothing is emitted: " + (updated == null ? "" : new String(updated, UTF_8)));
    }

    @Test
    @DisplayName("updated() keeps the trailing comment of an LF-terminated date line, and edits a comment-free entry in place")
    void shouldKeepTrailingCommentOnLfLine() {
        byte[] commented = (BOUND_HEAD + "confirmed: 2020-01-01 # verified by payroll\n" + BOUND_TAIL).getBytes(UTF_8);
        byte[] plain = (BOUND_HEAD + "confirmed: 2020-01-01\n" + BOUND_TAIL).getBytes(UTF_8);

        byte @Nullable [] updatedCommented = PersonYaml.updated(commented, confirmedOn(commented), CONFIRMED);
        byte @Nullable [] updatedPlain = PersonYaml.updated(plain, confirmedOn(plain), CONFIRMED);

        assertAll(
                () -> assertEquals(BOUND_HEAD + "confirmed: \"" + NEW_DATE + "\" # verified by payroll\n" + BOUND_TAIL,
                        text(updatedCommented), "the comment is kept after the new value"),
                () -> assertEquals(BOUND_HEAD + "confirmed: \"" + NEW_DATE + "\"\n" + BOUND_TAIL, text(updatedPlain),
                        "a comment-free entry is edited in place"));
    }

    @Test
    @DisplayName("updated() keeps the trailing comment of a CRLF-terminated date line and every other CRLF line")
    void shouldKeepTrailingCommentOnCrlfLine() {
        String head = BOUND_HEAD.replace("\n", "\r\n");
        String tail = BOUND_TAIL.replace("\n", "\r\n");
        byte[] content = (head + "confirmed: 2020-01-01 # verified by payroll\r\n" + tail).getBytes(UTF_8);

        byte @Nullable [] updated = PersonYaml.updated(content, confirmedOn(content), CONFIRMED);

        assertEquals(head + "confirmed: \"" + NEW_DATE + "\" # verified by payroll\r\n" + tail, text(updated),
                "the comment is kept after the new value");
    }

    /** A bound entry written as a flow mapping with a contact, after a byte order mark and the given lines. */
    private static byte[] flowEntryAfterByteOrderMark(String linesAbove) {
        return ("\uFEFF" + linesAbove + "{subject-hash: \"" + "a".repeat(64) + "\", confirmed: 2020-01-01, name: "
                + DirectoryFixtures.word() + ", memberships: [], " + PersonIndex.CONTACTS + ": [{" + PersonIndex.TYPE
                + ": email, " + PersonIndex.VALUE + ": " + DirectoryFixtures.word() + "}], since: 2020-01-01}\n")
                .getBytes(UTF_8);
    }

    @Test
    @DisplayName("A comment right after a byte order mark is a comment")
    void shouldFindCommentAfterByteOrderMark() {
        String comment = "# " + DirectoryFixtures.word() + "\n";

        assertAll(
                () -> assertTrue(PersonYaml.holdsComment("\uFEFF" + comment), "a comment after the mark"),
                () -> assertFalse(PersonYaml.holdsComment("\uFEFF" + BOUND_HEAD + BOUND_TAIL), "no comment"));
    }

    @Test
    @DisplayName("updated() refuses a flow-mapping entry with a comment after a byte order mark rather than drop the comment")
    void shouldRefuseFlowEntryWithCommentAfterByteOrderMark() {
        byte[] content = flowEntryAfterByteOrderMark("# " + DirectoryFixtures.word() + "\n");

        byte @Nullable [] updated = PersonYaml.updated(content, confirmedOn(content), CONFIRMED);

        assertNull(updated, () -> "nothing is emitted: " + text(updated));
    }

    @Test
    @DisplayName("updated() rewrites a flow-mapping entry after a byte order mark without a comment in the canonical form")
    void shouldRewriteFlowEntryWithoutCommentAfterByteOrderMark() {
        byte[] content = flowEntryAfterByteOrderMark("");
        PersonIndex.Entry confirmed = confirmedOn(content);

        byte @Nullable [] updated = PersonYaml.updated(content, confirmed, CONFIRMED);

        assertEquals(Optional.of(confirmed),
                PersonIndex.parse(Objects.requireNonNull(updated, "rewritten"), PSEUDONYM),
                () -> "the rewritten entry reads as the confirmed one: " + text(updated));
    }

    /** The entry a file holds, confirmed on {@link #NEW_DATE}. */
    private static PersonIndex.Entry confirmedOn(byte[] content) {
        PersonIndex.Entry read = PersonIndex.parse(content, PSEUDONYM).orElseThrow();
        return new PersonIndex.Entry(read.subjectHash(), NEW_DATE, read.since(), read.member());
    }

    private static String text(byte @Nullable [] content) {
        return content == null ? "(nothing emitted)" : new String(content, UTF_8);
    }

    @ParameterizedTest(name = "U+{0}")
    @ValueSource(ints = {'\\', '"', '\n', '\r', '\t', 0x00, 0x07, 0x1B, 0x1F, 0x7F, 0x80, 0x85, 0x9F, 0x2028, 0x2029,
            0xFEFF, 0xFFFE, 0xFFFF})
    @DisplayName("A name and a membership holding a character the emitter escapes read back unchanged")
    void shouldRoundTripEscapedCharacter(int codePoint) {
        String character = Character.toString(codePoint);
        String name = "Ada" + character + "Lovelace";
        var membership = new Membership("catalogs/team/a" + character + "b", "catalogs/role/c" + character + "d");
        LocalDate date = LocalDate.of(2026, 1, 1);
        byte[] emitted = PersonYaml.entry("a".repeat(64), date.plusDays(1), member(name, Set.of(membership)), date);

        var read = PersonIndex.parse(emitted, PSEUDONYM);

        assertAll(
                () -> assertTrue(read.isPresent(), () -> "the emitted entry reads: " + new String(emitted, UTF_8)),
                () -> assertEquals(name, read.orElseThrow().member().name(), "the name"),
                () -> assertEquals(Set.of(membership), read.orElseThrow().member().memberships(),
                        "the membership"));
    }

    @Test
    @DisplayName("The module's own entry and erasure item never count as holding a comment")
    void shouldNotRefuseOwnOutput() {
        LocalDate date = LocalDate.of(2026, 1, 1);
        Set<Membership> memberships = Set.of(new Membership("Team #1", "C#"),
                new Membership("a|b > c", "x [y] {z}, \"q\" # r"));
        String bound = new String(PersonYaml.entry("hash", date.plusDays(1),
                member("Ada | > [ # Lovelace", memberships), date), UTF_8);
        String unbound = new String(PersonYaml.entry(null, null, member("Ada", Set.of()), date), UTF_8);
        String erasure = new String(PersonYaml.erasureItem("p", date, memberships), UTF_8);
        String attributed = new String(PersonYaml.entry("hash", date.plusDays(1), attributed("Ada"), date), UTF_8);
        assertAll(
                () -> assertFalse(PersonYaml.holdsComment(bound), bound),
                () -> assertFalse(PersonYaml.holdsComment(unbound), unbound),
                () -> assertFalse(PersonYaml.holdsComment(erasure), erasure),
                () -> assertFalse(PersonYaml.holdsComment(attributed), attributed));
    }

    @Test
    @DisplayName("GDR-DIR-16: contacts in their order, initials and the image reference read back as written")
    void shouldRoundTripContactsInitialsAndImage() {
        LocalDate date = LocalDate.of(2026, 1, 1);
        var member = attributed("Ada");
        byte[] emitted = PersonYaml.entry("a".repeat(64), date.plusDays(1), member, date);

        var read = PersonIndex.parse(emitted, PSEUDONYM);

        assertAll(
                () -> assertTrue(read.isPresent(), () -> "the emitted entry reads: " + new String(emitted, UTF_8)),
                () -> assertEquals(member.contacts(), read.orElseThrow().member().contacts(), "the contacts in order"),
                () -> assertEquals(member.initials(), read.orElseThrow().member().initials(), "the initials"),
                () -> assertEquals(member.image(), read.orElseThrow().member().image(), "the image reference"));
    }

    @Test
    @DisplayName("GDR-DIR-16: an entry without contacts, initials and image is written without the keys and reads with none")
    void shouldReadEntryWithoutAttributes() {
        LocalDate date = LocalDate.of(2026, 1, 1);
        String emitted = new String(PersonYaml.entry("a".repeat(64), date.plusDays(1), member("Ada", Set.of()), date),
                UTF_8);

        var written = PersonIndex.parse(emitted.getBytes(UTF_8), PSEUDONYM).orElseThrow().member();
        var handWritten = PersonIndex.parse((BOUND_HEAD + "confirmed: 2020-01-01\n" + BOUND_TAIL).getBytes(UTF_8),
                PSEUDONYM).orElseThrow().member();

        assertAll(
                () -> assertFalse(emitted.contains(PersonIndex.CONTACTS), "no key contacts"),
                () -> assertFalse(emitted.contains(PersonIndex.INITIALS), "no key initials"),
                () -> assertFalse(emitted.contains(PersonIndex.IMAGE), "no key image"),
                () -> assertTrue(written.contacts().isEmpty(), "no contacts read"),
                () -> assertTrue(handWritten.contacts().isEmpty(), "a hand-written entry holds no contacts"),
                () -> assertNull(handWritten.initials(), "and no initials"),
                () -> assertNull(handWritten.image(), "and no image"));
    }

    @Test
    @DisplayName("GDR-DIR-12: a file stores its tags as read when it holds no tags or a sequence of strings, and updated() rewrites any other field for an operation that owns the tags")
    void shouldTellAStoredTagFieldTheReadingShortens() {
        String head = BOUND_HEAD + "confirmed: 2020-01-01\nname: x\nmemberships: []\n";
        String tail = "since: 2020-01-01\n";
        byte[] shortened = (head + "tags: [17, \"catalogs/skill/java\"]\n" + tail).getBytes(UTF_8);
        PersonIndex.Entry read = PersonIndex.parse(shortened, PSEUDONYM).orElseThrow();

        byte @Nullable [] byTheTagWrite = PersonYaml.updated(shortened, read, Set.of(PersonYaml.Key.TAGS));
        byte @Nullable [] byAnotherWrite = PersonYaml.updated(shortened, read, Set.of(PersonYaml.Key.CONTACTS));

        assertAll(
                () -> assertEquals(List.of("catalogs/skill/java"), read.member().tags(),
                        "the control: the reading leaves 17 out"),
                () -> assertTrue(PersonIndex.storesTagsAsRead((head + tail).getBytes(UTF_8)), "no field"),
                () -> assertTrue(PersonIndex.storesTagsAsRead((head + "tags: []\n" + tail).getBytes(UTF_8)),
                        "an empty sequence"),
                () -> assertTrue(PersonIndex.storesTagsAsRead((head + "tags: [a, 'b']\n" + tail).getBytes(UTF_8)),
                        "strings in any form"),
                () -> assertFalse(PersonIndex.storesTagsAsRead(shortened), "an item that is no string"),
                () -> assertFalse(PersonIndex.storesTagsAsRead((head + "tags: 5\n" + tail).getBytes(UTF_8)),
                        "a scalar"),
                () -> assertFalse(PersonIndex.storesTagsAsRead((head + "tags:\n" + tail).getBytes(UTF_8)),
                        "a key without a value"),
                () -> assertTrue(PersonIndex.storesTagsAsRead("- tags: 5\n".getBytes(UTF_8)),
                        "no mapping, which the reading leaves out"),
                () -> assertTrue(PersonIndex.storesTagsAsRead("tags: [\n".getBytes(UTF_8)),
                        "no YAML, which the reading leaves out"),
                () -> assertEquals(head + "tags:\n  - \"catalogs/skill/java\"\n" + tail, text(byTheTagWrite),
                        "the write of the tags leaves exactly the tags read"),
                () -> assertSame(shortened, byAnotherWrite, "a write that does not own the tags keeps the field"));
    }

    @Test
    @DisplayName("GDR-DIR-16: updated() inserts contacts, initials and image before since, keeps every comment and further key, and removes them again")
    void shouldUpdateNewKeysLineByLine() {
        String original = BOUND_HEAD + "confirmed: 2020-01-01\nname: x\nmemberships: []\n# kept by the operator\n"
                + "nickname: \"Ada\"\nsince: 2020-01-01\n";
        byte[] content = original.getBytes(UTF_8);
        PersonIndex.Entry read = PersonIndex.parse(content, PSEUDONYM).orElseThrow();
        var attributes = attributed(read.member().name());
        var with = new PersonEntry.Member(PSEUDONYM, read.member().name(), read.member().memberships(),
                attributes.contacts(), attributes.initials(), attributes.image());
        Set<PersonYaml.Key> owned = Set.of(PersonYaml.Key.CONTACTS, PersonYaml.Key.INITIALS, PersonYaml.Key.IMAGE);

        byte @Nullable [] added = PersonYaml.updated(content, new PersonIndex.Entry(read.subjectHash(),
                read.confirmed(), read.since(), with), owned);
        String addedText = text(added);
        var addedEntry = PersonIndex.parse(addedText.getBytes(UTF_8), PSEUDONYM).orElseThrow();
        byte @Nullable [] removed = PersonYaml.updated(addedText.getBytes(UTF_8), read, owned);

        assertAll(
                () -> assertTrue(addedText.startsWith(original.substring(0, original.indexOf("since:"))),
                        () -> "every line above since is kept: " + addedText),
                () -> assertTrue(addedText.endsWith("since: 2020-01-01\n"), () -> "since stays last: " + addedText),
                () -> assertEquals(with.contacts(), addedEntry.member().contacts(), "the contacts"),
                () -> assertEquals(with.initials(), addedEntry.member().initials(), "the initials"),
                () -> assertEquals(with.image(), addedEntry.member().image(), "the image"),
                () -> assertEquals(original, text(removed), "removing the keys restores the file"));
    }

    @Test
    @DisplayName("GDR-DIR-16: updated() keeps the trailing comment of the line of the initials")
    void shouldKeepCommentOfInitials() {
        String original = BOUND_HEAD + "confirmed: 2020-01-01\nname: x\nmemberships: []\n"
                + "initials: \"AB\" # chosen by the person\nsince: 2020-01-01\n";
        byte[] content = original.getBytes(UTF_8);
        PersonIndex.Entry read = PersonIndex.parse(content, PSEUDONYM).orElseThrow();
        var changed = new PersonEntry.Member(read.member().pseudonym(), read.member().name(),
                read.member().memberships(), List.of(), "CD", null);

        byte @Nullable [] updated = PersonYaml.updated(content, new PersonIndex.Entry(read.subjectHash(),
                read.confirmed(), read.since(), changed), Set.of(PersonYaml.Key.INITIALS));

        assertEquals(original.replace("\"AB\"", "\"CD\""), text(updated), "the comment is kept after the new value");
    }

    /** A member with a name and memberships and no contacts, initials or image. */
    private static PersonEntry.Member member(String name, Set<Membership> memberships) {
        return new PersonEntry.Member(PSEUDONYM, name, memberships, List.of(), null, null);
    }

    /** A member with two e-mail contacts, the second preferred, a phone, the initials and an image reference. */
    private static PersonEntry.Member attributed(String name) {
        return new PersonEntry.Member(PSEUDONYM, name, Set.of(new Membership("Team #1", "C#")), List.of(
                        new PersonEntry.Contact("email", "ada@example.org", false),
                        new PersonEntry.Contact("email", "a.lovelace@example.org", true),
                        new PersonEntry.Contact("phone", "+44 20 7946 0000", false)),
                "ADL", new PersonEntry.Image("png", "0123456789abcdef0123456789abcdef01234567"));
    }
}
