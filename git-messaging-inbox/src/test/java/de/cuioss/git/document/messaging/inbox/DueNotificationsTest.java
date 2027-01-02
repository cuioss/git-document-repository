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
package de.cuioss.git.document.messaging.inbox;

import static de.cuioss.git.document.messaging.inbox.DocumentFixtures.*;
import static de.cuioss.git.document.messaging.inbox.InboxFixtures.*;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;


import de.cuioss.git.document.forms.Deadline;
import de.cuioss.git.document.messaging.inbox.DocumentFixtures.Searches;
import de.cuioss.git.document.messaging.inbox.DocumentFixtures.Versions;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * GDR-INBOX-7: every deadline that is not met and in the clone falls into exactly one of two adjacent windows: at its due instant, or at
 * the save that gave the document the deadline when that instant had passed already.
 */
@EnableGeneratorController
@DisplayName("Due notifications (GDR-INBOX-7)")
class DueNotificationsTest {

    private static final Duration DAY = Duration.ofDays(1);

    /** The end of the last window of a test, after every instant in it. */
    private static final Instant END = START.plus(Duration.ofDays(400));

    /** The content of a document file that is no mapping. */
    private static final String BROKEN = "- broken\n";

    @TempDir
    Path temp;

    private static Instant day(long number) {
        return START.plus(DAY.multipliedBy(number));
    }

    private static List<DueNotification> found(Searches searches, Instant since, Instant until) {
        return value(searches.due().find(DueQuery.window(since, until)));
    }

    private static List<Instant> became(Searches searches) {
        return found(searches, Instant.EPOCH, END).stream().map(DueNotification::becameDue).toList();
    }

    @Test
    @DisplayName("GDR-INBOX-7: a deadline after entering a state is reported once, in the window its due instant ends")
    void reportsAtTheDueInstant(@Remote LocalRemote remote) throws Exception {
        var note = new Versions(remote, notes()).save(START, content(DRAFT)).save(day(1), content(REVIEW))
                .save(day(2), content(REVIEW));
        try (var searches = Searches.open(remote, temp, notes())) {
            var due = day(15);

            var notification = new DueNotification(link(notes(), note.key()), note.key(), REVIEW,
                    notes().stages().deadlines().getFirst(), due, due);
            assertAll(
                    () -> assertEquals(List.of(), found(searches, START, due.minusMillis(1)), "not due yet"),
                    () -> assertEquals(List.of(notification), found(searches, due.minusMillis(1), due),
                            "the end is included"),
                    () -> assertEquals(List.of(), found(searches, due, END), "the start is excluded"),
                    () -> assertEquals(List.of(), found(searches, due, due), "an empty window"));
        }
    }

    @Test
    @DisplayName("GDR-INBOX-7: a date already past counts from the save that set it, also over many later saves")
    void reportsAPastDateWithItsSave(@Remote LocalRemote remote) throws Exception {
        var note = new Versions(remote, notes()).save(START, content(DRAFT))
                .save(day(1), content(DRAFT, "answer-by: \"2026-11-01\""));
        for (int number = 0;number < 40;number++) {
            note.save(day(2).plusSeconds(number), content(DRAFT, "answer-by: \"2026-11-01\""));
        }
        try (var searches = Searches.open(remote, temp, notes())) {
            var first = became(searches);
            note.save(day(3), content(DRAFT, "answer-by: \"2026-11-02\""));
            value(searches.writer().fetch());

            assertAll(
                    () -> assertEquals(List.of(day(1)), first, "the save that set the date, not a later one"),
                    () -> assertEquals(List.of(day(3)), became(searches), "another date is another deadline"));
        }
    }

    @Test
    @DisplayName("GDR-INBOX-7: a date in the past with an offset counts from the save, one still ahead from its instant")
    void reportsAnOffset(@Remote LocalRemote remote) throws Exception {
        new Versions(remote, notes()).save(day(1), content(DRAFT, "asked-on: \"2026-11-01\""));
        new Versions(remote, notes()).save(day(1), content(DRAFT, "asked-on: \"2026-12-20\""));
        try (var searches = Searches.open(remote, temp, notes())) {

            var found = found(searches, Instant.EPOCH, END);

            assertAll(
                    () -> assertEquals(2, found.size()),
                    () -> assertEquals(day(1), found.getFirst().becameDue()),
                    () -> assertEquals(found.getLast().due(), found.getLast().becameDue()),
                    () -> assertEquals(Deadline.FieldOffset.class, found.getLast().deadline().rule().getClass()));
        }
    }

    @Test
    @DisplayName("GDR-INBOX-7: a deadline whose condition starts to hold after its due instant counts from that save")
    void reportsAConditionThatStartsToHold(@Remote LocalRemote remote) throws Exception {
        new Versions(remote, notes()).save(START, content(REVIEW, "urgent: false"))
                .save(day(5), content(REVIEW, "urgent: true")).save(day(6), content(REVIEW, "urgent: true"));
        try (var searches = Searches.open(remote, temp, notes())) {
            var found = found(searches, Instant.EPOCH, day(13));

            assertAll(
                    () -> assertEquals(1, found.size()),
                    () -> assertEquals(day(2), found.getFirst().due()),
                    () -> assertEquals(day(5), found.getFirst().becameDue()));
        }
    }

    @Test
    @DisplayName("GDR-INBOX-7: a deadline that is met is not reported, one that is open again counts from that save")
    void reportsNoMetDeadline(@Remote LocalRemote remote) throws Exception {
        var asked = "asked-on: \"2026-11-01\"";
        var note = new Versions(remote, notes()).save(START, content(DRAFT, asked))
                .save(day(1), content(DRAFT, asked, "answered-on: \"2026-12-02\""));
        try (var searches = Searches.open(remote, temp, notes())) {
            var met = became(searches);
            note.save(day(2), content(DRAFT, asked));
            value(searches.writer().fetch());

            assertAll(
                    () -> assertEquals(List.of(), met),
                    () -> assertEquals(List.of(day(2)), became(searches)));
        }
    }

    @Test
    @DisplayName("GDR-INBOX-7: a review interval is reported at its latest occurrence in the window only")
    void reportsTheLatestOccurrence(@Remote LocalRemote remote) throws Exception {
        new Versions(remote, notes()).save(START, content(APPROVAL));
        try (var searches = Searches.open(remote, temp, notes())) {
            assertAll(
                    () -> assertEquals(List.of(day(30)),
                            found(searches, START, day(59)).stream().map(DueNotification::becameDue).toList()),
                    () -> assertEquals(List.of(day(60)),
                            found(searches, day(59), day(61)).stream().map(DueNotification::becameDue).toList()),
                    () -> assertEquals(List.of(day(90)),
                            found(searches, START, day(100)).stream().map(DueNotification::becameDue).toList(),
                            "three occurrences, the latest"),
                    () -> assertEquals(List.of(), found(searches, day(61), day(89))));
        }
    }

    @Test
    @DisplayName("GDR-INBOX-7: a document that left the state is not reported, one that comes back counts anew")
    void reportsTheCurrentStateOnly(@Remote LocalRemote remote) throws Exception {
        var note = new Versions(remote, notes()).save(START, content(REVIEW)).save(day(20), content(CLOSED));
        try (var searches = Searches.open(remote, temp, notes())) {
            var left = became(searches);
            note.save(day(21), content(REVIEW));
            value(searches.writer().fetch());

            assertAll(
                    () -> assertEquals(List.of(), left),
                    () -> assertEquals(List.of(day(35)), became(searches)));
        }
    }

    @Test
    @DisplayName("GDR-INBOX-7: notifications come by the instant they became due and then by document, for one kind too")
    void ordersTheNotifications(@Remote LocalRemote remote) throws Exception {
        var later = new Versions(remote, notes()).save(day(2), content(REVIEW));
        var one = new Versions(remote, notes()).save(day(1), content(REVIEW));
        var other = new Versions(remote, notes()).save(day(1), content(REVIEW));
        try (var searches = Searches.open(remote, temp, notes(), memos())) {
            var first = one.key().id().compareTo(other.key().id()) < 0 ? one : other;
            var second = first == one ? other : one;
            var window = DueQuery.window(START, END);

            assertAll(
                    () -> assertEquals(List.of(first.key(), second.key(), later.key()),
                            value(searches.due().find(window.withKind("note"))).stream().map(DueNotification::key)
                                    .toList()),
                    () -> assertEquals(List.of(), value(searches.due().find(window.withKind("memo")))));
        }
    }

    @Test
    @DisplayName("GDR-INBOX-7: a repaired document is searched again; its broken version neither ends nor dates a deadline")
    void passesOverABrokenVersion(@Remote LocalRemote remote) throws Exception {
        var past = "answer-by: \"2026-11-01\"";
        var repaired = new Versions(remote, notes()).save(START, BROKEN).save(day(1), content(DRAFT, past));
        var kept = new Versions(remote, notes()).save(day(2), content(DRAFT, past)).save(day(3), BROKEN)
                .save(day(4), content(DRAFT, past));
        try (var searches = Searches.open(remote, temp, notes())) {

            var found = found(searches, Instant.EPOCH, END);

            assertAll(
                    () -> assertEquals(List.of(day(1), day(2)),
                            found.stream().map(DueNotification::becameDue).toList()),
                    () -> assertEquals(List.of(repaired.key(), kept.key()),
                            found.stream().map(DueNotification::key).toList()));
        }
    }

    @Test
    @DisplayName("GDR-INBOX-7: a broken version within a state neither ends nor dates a deadline counted from entering it")
    void passesOverABrokenVersionOfTheState(@Remote LocalRemote remote) throws Exception {
        new Versions(remote, notes()).save(START, content(REVIEW)).save(day(1), BROKEN).save(day(2), content(REVIEW));
        try (var searches = Searches.open(remote, temp, notes())) {

            assertEquals(List.of(day(14)), became(searches), "14 days after the document entered the state");
        }
    }

    @Test
    @DisplayName("GDR-INBOX-7: a deadline on a field inside a part is reported, and ends with a field inside the part")
    void reportsAFieldInsideAPart(@Remote LocalRemote remote) throws Exception {
        var asked = "check: { asked-on: \"2026-12-20\" }";
        var note = new Versions(remote, parted()).save(START, content(DRAFT, asked));
        try (var searches = Searches.open(remote, temp, parted())) {
            var found = found(searches, Instant.EPOCH, END);
            note.save(day(1), content(DRAFT, "check: { asked-on: \"2026-12-20\", answered-on: \"2026-12-21\" }"));
            value(searches.writer().fetch());

            assertAll(
                    () -> assertEquals(List.of(Instant.parse("2026-12-27T00:00:00Z")),
                            found.stream().map(DueNotification::becameDue).toList(), "seven days after the field"),
                    () -> assertEquals(List.of(), became(searches), "met by the field of the part"));
        }
    }

    @Test
    @DisplayName("GDR-INBOX-7: a document on main and one of a numbered kind are dated from the branch they lie on")
    void coversMainAndANumberedKind(@Remote LocalRemote remote) throws Exception {
        var past = "answer-by: \"2026-11-01\"";
        var finalized = Versions.onMain(remote, notes()).save(START, content(DRAFT)).save(day(1), content(DRAFT, past))
                .save(day(2), content(DRAFT, past));
        var numbered = new Versions(remote, risks()).save(START, content(DRAFT)).save(day(3), content(DRAFT, past))
                .save(day(4), content(DRAFT, past));
        try (var searches = Searches.open(remote, temp, notes(), risks())) {

            var found = found(searches, Instant.EPOCH, END);

            assertAll(
                    () -> assertEquals(List.of(finalized.key(), numbered.key()),
                            found.stream().map(DueNotification::key).toList()),
                    () -> assertEquals(List.of(day(1), day(3)),
                            found.stream().map(DueNotification::becameDue).toList(), "the save that set the date"));
        }
    }

    @Test
    @DisplayName("GDR-INBOX-7: a match saved between the read of the index and the search gives no list")
    void refusesAMatchSavedMeanwhile(@Remote LocalRemote remote) throws Exception {
        var note = new Versions(remote, notes()).save(START, content(DRAFT, "answer-by: \"2026-11-01\""));
        try (var searches = Searches.open(remote, temp, notes())) {
            var window = DueQuery.window(Instant.EPOCH, END);
            var before = searches.index().view();
            note.save(day(1), content(DRAFT, "answer-by: \"2026-11-02\""));
            value(searches.writer().fetch());

            var moved = searches.due().find(window, before);

            assertAll(
                    () -> assertEquals(StoreResult.of(StoreOutcome.UNAVAILABLE, DueNotifications.MOVED), moved),
                    () -> assertEquals(1, value(searches.due().find(window, searches.index().view())).size(),
                            "the next search answers"));
        }
    }

    @Test
    @DisplayName("GDR-INBOX-7: an inverted window, an unknown kind, a broken document and a stale index give no list")
    void refusesWithoutAnswer(@Remote LocalRemote remote) throws Exception {
        try (var searches = Searches.open(remote, temp, notes())) {
            var due = searches.due();
            var inverted = due.find(DueQuery.window(START, START.minusMillis(1)));
            var unknown = due.find(DueQuery.window(START, END).withKind(word()));
            var note = new Versions(remote, notes()).save(START, BROKEN);
            value(searches.writer().fetch());
            var broken = due.find(DueQuery.window(START, END));
            searches.index().close();

            var stale = due.find(DueQuery.window(START, END));

            assertAll(
                    () -> assertEquals(StoreResult.of(StoreOutcome.MALFORMED, "since: after until"), inverted),
                    () -> assertEquals(StoreResult.of(StoreOutcome.MALFORMED, "kind: no kind of the search"), unknown),
                    () -> assertEquals(StoreResult.of(StoreOutcome.MALFORMED, "documents: notes/" + note.key().id()
                            + ": the file cannot be read"), broken),
                    () -> assertEquals(StoreResult.of(StoreOutcome.UNAVAILABLE, "documents: the index is stale"),
                            stale));
        }
    }
}
