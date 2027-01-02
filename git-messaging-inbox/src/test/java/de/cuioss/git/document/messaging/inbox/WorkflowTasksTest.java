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
import java.util.stream.Stream;


import de.cuioss.git.document.forms.DocumentIndex;
import de.cuioss.git.document.forms.DocumentQuery;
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
 * GDR-INBOX-6: a document in a state that names a role with {@code notify} is a task of every holder of the role, for as
 * long as it is in that state, and nothing is stored.
 */
@EnableGeneratorController
@DisplayName("Workflow tasks (GDR-INBOX-6)")
class WorkflowTasksTest {

    @TempDir
    Path temp;

    @Test
    @DisplayName("GDR-INBOX-6: a document is a task of every holder of the role its state names, with its typed link")
    void isATaskOfEveryHolder(@Remote LocalRemote remote) throws Exception {
        var reviewed = new Versions(remote, notes()).save(START, content(REVIEW));
        var approved = new Versions(remote, notes()).save(START, content(APPROVAL));
        new Versions(remote, notes()).save(START, content(DRAFT));
        var memo = new Versions(remote, memos()).save(START, content(DRAFT));
        new Versions(remote, memos()).save(START, content(CLOSED));
        var reviewer = pseudonym();
        var both = pseudonym();
        try (var searches = Searches.open(remote, temp, notes(), memos())) {
            searches.persons().hold(REVIEWER, reviewer, both);
            searches.persons().hold(APPROVER, both);
            var tasks = searches.tasks();

            var onReview = new WorkflowTask(link(notes(), reviewed.key()), reviewed.key(), REVIEW, REVIEWER,
                    List.of(reviewer, both));
            var onApproval = new WorkflowTask(link(notes(), approved.key()), approved.key(), APPROVAL, APPROVER,
                    List.of(both));
            var onMemo = new WorkflowTask(link(memos(), memo.key()), memo.key(), DRAFT, REVIEWER,
                    List.of(reviewer, both));
            var ofNotes = Stream.of(onReview, onApproval)
                    .sorted((left, right) -> left.key().id().compareTo(right.key().id())).toList();
            assertAll(
                    () -> assertEquals(Stream.concat(Stream.of(onMemo), ofNotes.stream()).toList(),
                            value(tasks.find(TaskQuery.all())), "by collection and id"),
                    () -> assertEquals(List.of(onMemo, onReview), value(tasks.find(TaskQuery.person(reviewer)))),
                    () -> assertEquals(List.of(onReview),
                            value(tasks.find(TaskQuery.person(reviewer).withKind("note")))),
                    () -> assertEquals(ofNotes, value(tasks.find(TaskQuery.all().withKind("note")))),
                    () -> assertEquals(List.of(), value(tasks.find(TaskQuery.person(pseudonym())))));
        }
    }

    @Test
    @DisplayName("GDR-INBOX-6: a task ends when the document leaves the state")
    void endsWithTheState(@Remote LocalRemote remote) throws Exception {
        var note = new Versions(remote, notes()).save(START, content(REVIEW));
        var reviewer = pseudonym();
        try (var searches = Searches.open(remote, temp, notes())) {
            searches.persons().hold(REVIEWER, reviewer);
            var before = value(searches.tasks().find(TaskQuery.person(reviewer)));
            note.save(START.plus(Duration.ofHours(1)), content(CLOSED));

            value(searches.writer().fetch());

            assertAll(
                    () -> assertEquals(List.of(note.key()), before.stream().map(WorkflowTask::key).toList()),
                    () -> assertEquals(List.of(), value(searches.tasks().find(TaskQuery.all()))));
        }
    }

    @Test
    @DisplayName("GDR-INBOX-6: a document whose review is open is a task of the state that calls the review")
    void isATaskDuringAReview(@Remote LocalRemote remote) throws Exception {
        var document = new Versions(remote, reviewed()).saveInReview(START, "title: \"a\"\n");
        var reviewer = pseudonym();
        try (var searches = Searches.open(remote, temp, reviewed())) {
            searches.persons().hold(REVIEWER, reviewer);

            var tasks = value(searches.tasks().find(TaskQuery.all()));

            assertEquals(List.of(new WorkflowTask(link(reviewed(), document.key()), document.key(), REVIEW, REVIEWER,
                    List.of(reviewer))), tasks, "no state of the review");
        }
    }

    @Test
    @DisplayName("GDR-INBOX-6: an overdue deadline and an open stage create no task")
    void aDeadlineAndAStageAreNoTask(@Remote LocalRemote remote) throws Exception {
        var overdue = new Versions(remote, notes()).save(START, content(DRAFT, "answer-by: \"2026-11-01\""));
        var open = new Versions(remote, staged()).save(START, content(DRAFT));
        try (var searches = Searches.open(remote, temp, notes(), staged())) {
            searches.persons().hold(REVIEWER, pseudonym());
            var documents = new WorkflowDocuments(List.of(notes(), staged()), searches.index(),
                    searches.writer().repository());

            var tasks = value(searches.tasks().find(TaskQuery.all()));

            assertAll(
                    () -> assertEquals(List.of(overdue.key()),
                            value(searches.due().find(DueQuery.window(Instant.EPOCH, START))).stream()
                                    .map(DueNotification::key).toList()),
                    () -> assertEquals(List.of(open.key()),
                            value(documents.find(DocumentQuery.kind("staged").withOpenStages("check"))).stream()
                                    .map(DocumentIndex.Hit::key).toList()),
                    () -> assertEquals(List.of(), tasks));
        }
    }

    @Test
    @DisplayName("GDR-INBOX-6: a task whose role nobody holds is found without a person and has no holders")
    void findsTasksWithoutHolders(@Remote LocalRemote remote) throws Exception {
        new Versions(remote, notes()).save(START, content(REVIEW));
        new Versions(remote, quiet()).save(START, content(DRAFT));
        try (var searches = Searches.open(remote, temp, notes(), quiet())) {

            var tasks = value(searches.tasks().find(TaskQuery.all()));

            assertEquals(List.of(List.of()), tasks.stream().map(WorkflowTask::holders).toList());
        }
    }

    @Test
    @DisplayName("GDR-INBOX-6: a stale index is UNAVAILABLE also for a kind whose workflow names no role")
    void isUnavailableForAQuietKind(@Remote LocalRemote remote) {
        try (var searches = Searches.open(remote, temp, quiet())) {
            var fresh = searches.tasks().find(TaskQuery.all());
            searches.index().close();

            var stale = searches.tasks().find(TaskQuery.all());

            assertAll(
                    () -> assertEquals(StoreResult.ok(List.of()), fresh),
                    () -> assertEquals(StoreOutcome.UNAVAILABLE, stale.outcome()));
        }
    }

    @Test
    @DisplayName("GDR-INBOX-6: the holders a request to act on a document goes to are those of the role of its state")
    void namesTheHoldersForARequest(@Remote LocalRemote remote) {
        var approver = pseudonym();
        try (var searches = Searches.open(remote, temp, notes())) {
            searches.persons().hold(APPROVER, approver);
            var tasks = searches.tasks();

            assertAll(
                    () -> assertEquals(StoreResult.ok(List.of(approver)), tasks.holders("note", APPROVAL)),
                    () -> assertEquals(StoreResult.ok(List.of()), tasks.holders("note", REVIEW), "nobody holds it"),
                    () -> assertEquals(StoreResult.ok(List.of()), tasks.holders("note", DRAFT), "no notify"),
                    () -> assertEquals(StoreResult.of(StoreOutcome.MALFORMED, "state: no state of the kind"),
                            tasks.holders("note", word())),
                    () -> assertEquals(StoreResult.of(StoreOutcome.MALFORMED, "kind: no kind of the search"),
                            tasks.holders(word(), DRAFT)));
        }
    }

    @Test
    @DisplayName("GDR-INBOX-6: a holder is a person who has logged in, so a prefilled entry is none")
    void namesNoEntryWithoutALogin(@Remote LocalRemote remote) throws Exception {
        var note = new Versions(remote, notes()).save(START, content(REVIEW));
        var loggedIn = pseudonym();
        var prefilled = pseudonym();
        try (var searches = Searches.open(remote, temp, notes())) {
            searches.persons().hold(REVIEWER, loggedIn, prefilled);
            searches.persons().prefill(prefilled);
            var tasks = searches.tasks();

            var requested = tasks.holders("note", REVIEW);
            var found = value(tasks.find(TaskQuery.all()));
            var ofPrefilled = value(tasks.find(TaskQuery.person(prefilled)));

            assertAll(
                    () -> assertEquals(StoreResult.ok(List.of(loggedIn)), requested, "the recipients of a request"),
                    () -> assertEquals(List.of(new WorkflowTask(link(notes(), note.key()), note.key(), REVIEW, REVIEWER,
                            List.of(loggedIn))), found, "the holders of the task"),
                    () -> assertEquals(List.of(), ofPrefilled, "no task of an entry nobody has logged in for"));
        }
    }

    @Test
    @DisplayName("GDR-INBOX-6: a task only prefilled entries hold has no holders, and is the person's once bound")
    void becomesATaskWithTheBinding(@Remote LocalRemote remote) throws Exception {
        var note = new Versions(remote, notes()).save(START, content(REVIEW));
        var person = pseudonym();
        try (var searches = Searches.open(remote, temp, notes())) {
            searches.persons().hold(REVIEWER, person);
            searches.persons().prefill(person);
            var tasks = searches.tasks();
            var waiting = value(tasks.find(TaskQuery.all()));
            var before = value(tasks.find(TaskQuery.person(person)));
            var requestedBefore = tasks.holders("note", REVIEW);

            searches.persons().bind(person);
            var after = value(tasks.find(TaskQuery.person(person)));
            var requestedAfter = tasks.holders("note", REVIEW);

            var task = new WorkflowTask(link(notes(), note.key()), note.key(), REVIEW, REVIEWER, List.of(person));
            assertAll(
                    () -> assertEquals(List.of(List.of()), waiting.stream().map(WorkflowTask::holders).toList(),
                            "a task without holders before the binding"),
                    () -> assertEquals(List.of(), before, "no task of the entry before the binding"),
                    () -> assertEquals(StoreResult.ok(List.of()), requestedBefore, "no recipient before the binding"),
                    () -> assertEquals(List.of(task), after, "the first search after the binding"),
                    () -> assertEquals(StoreResult.ok(List.of(person)), requestedAfter,
                            "a recipient after the binding"));
        }
    }

    @Test
    @DisplayName("GDR-INBOX-6: an unknown kind, a stale index and a directory that cannot answer give no partial list")
    void refusesWithoutAnswer(@Remote LocalRemote remote) throws Exception {
        new Versions(remote, notes()).save(START, content(REVIEW));
        try (var searches = Searches.open(remote, temp, notes())) {
            var tasks = searches.tasks();
            var unknown = tasks.find(TaskQuery.all().withKind(word()));
            searches.persons().fail();
            var directory = tasks.find(TaskQuery.all());
            var holders = tasks.holders("note", REVIEW);
            searches.index().close();

            var stale = tasks.find(TaskQuery.all());

            assertAll(
                    () -> assertEquals(StoreResult.of(StoreOutcome.MALFORMED, "kind: no kind of the search"), unknown),
                    () -> assertEquals(StoreResult.of(StoreOutcome.UNAVAILABLE, "the directory is stale"), directory),
                    () -> assertEquals(directory, holders),
                    () -> assertEquals(StoreResult.of(StoreOutcome.UNAVAILABLE, "documents: the index is stale"),
                            stale));
        }
    }
}
