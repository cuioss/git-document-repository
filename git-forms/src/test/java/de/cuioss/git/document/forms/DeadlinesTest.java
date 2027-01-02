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

import static de.cuioss.git.document.forms.DocumentTransitionsTest.ATTESTATION;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.COLLECTION;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.NOW;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.bytes;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.directory;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.document;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.value;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.Period;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;
import java.util.stream.Stream;


import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.store.DocumentCollection;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.IndexContributor;
import de.cuioss.git.document.store.StoreIndex;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.Ulid;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.Repository;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The deadlines of a workflow (GDR-FORMS-6): the arithmetic of each rule form ({@code within} and
 * {@code review-interval} with a {@link Period} across a month end and a {@link Duration} with a time part,
 * {@code field} with a date and a date-time), the inclusive bound, the contributor that keeps only the state and the
 * named fields, and the due search of {@link DocumentIndex} over a real index of a local remote, which lists a document in
 * {@code review} with {@code within: P14D} entered at T for T plus 14 days and not one millisecond before, and whose
 * whole search ends as {@code MALFORMED} naming the key, never a value, when one document cannot be
 * decoded; under clock skew between writers the entering instant is the commit time of the commit that entered the
 * state, read in the order of the history.
 * <p>
 * The instants, rules and workflows are literals, being the contract; the keys are generated ULIDs.
 */
@DisplayName("Deadlines (GDR-FORMS-6)")
class DeadlinesTest {

    /** The instant a document entered its state in the arithmetic tests. */
    private static final Instant T = Instant.parse("2026-03-10T08:30:00Z");

    /** The field of the {@code field} rule of the test workflow. */
    private static final String REVIEW_BY = "review-by";

    /** The workflow of the tests: {@code review} due within 14 days, {@code approved} by its field and periodically. */
    private static final String WORKFLOW = """
            start draft

            state draft
                link next save [noop] ()
                    mechanism save
                    do doc.perform
                        performed -> draft
                link next edit [noop] ()
                    mechanism intermediate-save
                    do doc.perform
                        performed -> draft
                link next submit [noop] ()
                    mechanism save
                    do doc.perform
                        performed -> review

            state review
                link next save [noop] ()
                    mechanism save
                    do doc.perform
                        performed -> review
                link next rework [noop] ()
                    mechanism save
                    do doc.perform
                        performed -> draft
                link next approve [noop] ()
                    mechanism finalize
                    do doc.perform
                        performed -> approved

            state approved terminal done success
            """;

    /** The deadlines of the tests. */
    private static final String DEADLINES = """
            deadlines:
              - { state: review,   within: P14D }
              - { state: approved, field: review-by }
              - { state: approved, review-interval: P1Y }
            """;

    @TempDir
    Path temp;

    private static TestWorkflow workflow() {
        return TestWorkflow.of(WORKFLOW, DEADLINES);
    }

    private static DocumentDefinition definition() {
        return DocumentTransitionsTest.defined(DocumentTransitionsTest.perDocument(), DocumentTransitionsTest.schema(),
                workflow(), DocumentTransitionsTest.template());
    }

    private static Optional<Instant> due(Deadline.Rule rule, @Nullable Instant entered, Instant at) {
        return Deadlines.dueInstant(rule, entered, Map.of(), at);
    }

    private static Optional<Instant> dueByField(@Nullable String value) {
        Map<String, String> fields = value == null ? Map.of() : Map.of(REVIEW_BY, value);
        return Deadlines.dueInstant(new Deadline.DateField(REVIEW_BY), null, fields, T);
    }

    @Nested
    @DisplayName("arithmetic")
    class Arithmetic {

        @Test
        @DisplayName("GDR-FORMS-6: within P14D is due 14 days after entering, the bound inclusive")
        void withinPeriod() {
            var rule = new Deadline.Within(Period.ofDays(14));
            var dueAt = T.plus(Duration.ofDays(14));

            assertAll(
                    () -> assertEquals(Optional.of(dueAt), due(rule, T, dueAt), "due at T + 14 days"),
                    () -> assertEquals(Optional.of(dueAt), due(rule, T, dueAt.minusMillis(1)),
                            "the due instant does not depend on the instant asked about"));
        }

        @Test
        @DisplayName("GDR-FORMS-6: a Period with months and years is added in UTC across a month end")
        void periodAcrossMonthEnd() {
            var januaryEnd = Instant.parse("2026-01-31T10:00:00Z");
            var leapDay = Instant.parse("2028-02-29T10:00:00Z");

            assertAll(
                    () -> assertEquals(Optional.of(Instant.parse("2026-02-28T10:00:00Z")),
                            due(new Deadline.Within(Period.ofMonths(1)), januaryEnd, januaryEnd),
                            "P1M from 31 January ends on the last day of February"),
                    () -> assertEquals(Optional.of(Instant.parse("2029-02-28T10:00:00Z")),
                            due(new Deadline.Within(Period.ofYears(1)), leapDay, leapDay),
                            "P1Y from a leap day ends on 28 February"),
                    () -> assertEquals(Optional.of(Instant.parse("2027-03-31T10:00:00Z")),
                            due(new Deadline.Within(Period.parse("P1Y2M")), januaryEnd, januaryEnd),
                            "P1Y2M from 31 January ends on 31 March of the next year"));
        }

        @Test
        @DisplayName("GDR-FORMS-6: a Duration with a time part is added to the instant")
        void durationWithTimePart() {
            assertAll(
                    () -> assertEquals(Optional.of(T.plus(Duration.ofHours(36))),
                            due(new Deadline.Within(Duration.parse("PT36H")), T, T), "PT36H"),
                    () -> assertEquals(Optional.of(T.plus(Duration.ofMinutes(90))),
                            due(new Deadline.Within(Duration.parse("PT1H30M")), T, T), "PT1H30M"));
        }

        @Test
        @DisplayName("GDR-FORMS-6: review-interval is due at its latest occurrence at or before the instant")
        void reviewInterval() {
            var weekly = new Deadline.ReviewInterval(Period.ofDays(7));
            var hourly = new Deadline.ReviewInterval(Duration.ofHours(1));
            var monthly = new Deadline.ReviewInterval(Period.ofMonths(1));
            var januaryEnd = Instant.parse("2026-01-31T10:00:00Z");

            assertAll(
                    () -> assertEquals(Optional.of(T.plus(Duration.ofDays(7))), due(weekly, T, T.plus(Duration.ofDays(6))),
                            "before the first occurrence the first one, not yet due"),
                    () -> assertEquals(Optional.of(T.plus(Duration.ofDays(7))), due(weekly, T, T.plus(Duration.ofDays(7))),
                            "exactly at the first occurrence"),
                    () -> assertEquals(Optional.of(T.plus(Duration.ofDays(14))),
                            due(weekly, T, T.plus(Duration.ofDays(20))), "the second occurrence"),
                    () -> assertEquals(Optional.of(T.plus(Duration.ofDays(21))),
                            due(weekly, T, T.plus(Duration.ofDays(21))), "the third occurrence, inclusive"),
                    () -> assertEquals(Optional.of(T.plus(Duration.ofHours(5))),
                            due(hourly, T, T.plus(Duration.ofMinutes(5 * 60 + 59))), "a Duration interval"),
                    () -> assertEquals(Optional.of(Instant.parse("2026-04-30T10:00:00Z")),
                            due(monthly, januaryEnd, Instant.parse("2026-05-01T00:00:00Z")),
                            "entered + 3 * P1M from 31 January, across month ends"));
        }

        @Test
        @DisplayName("GDR-FORMS-6: within and review-interval have no deadline without an entering instant")
        void noEnteringInstant() {
            assertAll(
                    () -> assertEquals(Optional.empty(), due(new Deadline.Within(Period.ofDays(1)), null, T), "within"),
                    () -> assertEquals(Optional.empty(), due(new Deadline.ReviewInterval(Period.ofDays(1)), null, T),
                            "review-interval"));
        }

        @Test
        @DisplayName("GDR-FORMS-6: an amount beyond the range of Instant is due never")
        void beyondTheRange() {
            assertEquals(Optional.empty(), due(new Deadline.Within(Period.ofYears(999_999_999)), T, T),
                    "no exception, no deadline");
        }

        @Test
        @DisplayName("GDR-FORMS-6: field is due at an ISO date in UTC or a date-time with offset")
        void fieldForms() {
            assertAll(
                    () -> assertEquals(Optional.of(Instant.parse("2026-12-01T00:00:00Z")), dueByField("2026-12-01"),
                            "a date, at the start of its day in UTC"),
                    () -> assertEquals(Optional.of(Instant.parse("2026-12-01T08:00:00Z")),
                            dueByField("2026-12-01T09:00:00+01:00"), "a date-time with an offset"));
        }

        @Test
        @DisplayName("GDR-FORMS-6: an unreadable field value and a missing field give no deadline")
        void fieldWithoutDate() {
            assertAll(
                    () -> assertEquals(Optional.empty(), dueByField("next spring"), "not a date"),
                    () -> assertEquals(Optional.empty(), dueByField("2026-12-01T09:00:00"),
                            "a date-time without an offset"),
                    () -> assertEquals(Optional.empty(), dueByField("2026-02-30"), "no such day"),
                    () -> assertEquals(Optional.empty(), dueByField(null), "a document without the field"));
        }
    }

    @Nested
    @DisplayName("contributor")
    class Contributor {

        private final DocumentDefinition definition = definition();

        private IndexContributor.Document file(DocumentKey key, byte[] content) {
            return file(key, content, null);
        }

        /** The files the index reads of a document: its file and, for a document in a state, its status. */
        private IndexContributor.Document file(DocumentKey key, byte[] content, @Nullable String state) {
            return new IndexContributor.Document(key, StoreReferences.target(key),
                    TestWorkflow.stored(directory(key) + DocumentLayout.DOCUMENT_FILE, content, state));
        }

        private byte[] fields(Map<String, @Nullable Object> fields) {
            return new YamlDocumentCodec(DocumentTransitionsTest.schema()).encode(new LinkedHashMap<>(fields));
        }

        @Test
        @DisplayName("GDR-FORMS-3: the contributor reads the fields of a document, not its attached files")
        void readsNoAttachedFile() {
            var key = document();
            var contributor = DocumentIndex.contributor(definition);

            assertAll(
                    () -> assertFalse(contributor.reads(directory(key) + "files/" + Ulid.next()),
                            "an attached file is not read into memory"),
                    () -> assertTrue(contributor.reads(directory(key) + DocumentLayout.DOCUMENT_FILE), "the fields"));
        }

        @Test
        @DisplayName("GDR-FORMS-6: the contributor keeps the state and the named string fields, nothing else")
        void keepsStateAndNamedFields() {
            var key = document();
            Map<String, @Nullable Object> data = new LinkedHashMap<>();
            data.put("title", "A title");
            data.put("owner", "p-owner");
            data.put(REVIEW_BY, "2026-12-01");

            var entry = DocumentIndex.contributor(definition).contribute(file(key, fields(data), "approved"));

            var kept = Objects.requireNonNull(entry);
            assertAll(
                    () -> assertEquals(DueSearch.entry("approved", Map.of(REVIEW_BY, "2026-12-01"), Set.of()), kept,
                            "the state and the field of the field rule"),
                    () -> assertFalse(kept.toString().contains("2026-12-01"), "the rendering names no value"));
        }

        @Test
        @DisplayName("GDR-FORMS-6: a document without the field, or with a non-string value, keeps no field")
        void withoutTheField() {
            var key = document();
            Map<String, @Nullable Object> withNumber = new LinkedHashMap<>();
            withNumber.put(REVIEW_BY, 20261201L);

            assertAll(
                    () -> assertEquals(DueSearch.entry("approved", Map.of(), Set.of()),
                            DocumentIndex.contributor(definition).contribute(file(key, fields(Map.of()), "approved")),
                            "no field"),
                    () -> assertEquals(DueSearch.entry("approved", Map.of(), Set.of()),
                            DocumentIndex.contributor(definition).contribute(file(key, fields(withNumber), "approved")),
                            "a number"));
        }

        @Test
        @DisplayName("GDR-FORMS-6: a document without a status is in the initial state, an undecodable file is unreadable")
        void stateAndUnreadable() {
            var key = document();
            Map<String, @Nullable Object> ownState = new LinkedHashMap<>();
            ownState.put("gdr", Map.of("state", "approved"));
            var undecodableStatus = new IndexContributor.Document(key, StoreReferences.target(key),
                    Map.of(directory(key) + DocumentLayout.DOCUMENT_FILE, fields(Map.of("title", "x")),
                            TestWorkflow.statusPath(directory(key) + DocumentLayout.DOCUMENT_FILE), bytes("state: [\n")));

            assertAll(
                    () -> assertEquals(DueSearch.entry("draft", Map.of(), Set.of()),
                            DocumentIndex.contributor(definition).contribute(file(key, fields(Map.of("title", "x")))),
                            "the initial state"),
                    () -> assertEquals(DocumentEntry.unreadable(), DocumentIndex.contributor(definition).contribute(
                            file(key, "a: [".getBytes(StandardCharsets.UTF_8))), "not YAML"),
                    () -> assertEquals(DocumentEntry.unreadable(),
                            DocumentIndex.contributor(definition).contribute(file(key, fields(ownState))),
                            "a file that holds a state of its own"),
                    () -> assertEquals(DocumentEntry.unreadable(),
                            DocumentIndex.contributor(definition).contribute(undecodableStatus),
                            "a status that cannot be decoded"),
                    () -> assertNull(DocumentIndex.contributor(definition).contribute(new IndexContributor.Document(key,
                                    StoreReferences.target(key), Map.of(directory(key) + "narrative/a.adoc", bytes("a")))),
                            "no file of the document, left out"));
        }
    }

    @Nested
    @DisplayName("due")
    class OverTheIndex {

        private Map<String, String> refs(Repository repository) {
            try {
                return repository.getRefDatabase().getRefs().stream()
                        .collect(Collectors.toMap(Ref::getName, ref -> String.valueOf(ref.getObjectId()),
                                (first, second) -> first, TreeMap::new));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }

        @Test
        @DisplayName("GDR-FORMS-6: a document in review with within P14D entered at T is due at T + 14 days, inclusive")
        void withinOverTheIndex(@Remote LocalRemote remote) {
            DocumentTransitionsTest.seedMain(remote);
            var key = document();
            var definition = definition();
            var collection = value(DocumentCollection.of(COLLECTION, DocumentCollection.Kind.PER_DOCUMENT));
            try (var fixture = DocumentTransitionsTest.open(temp, remote, definition,
                         new DocumentTransitionsTest.TestSigning(Integer.MAX_VALUE));
                 StoreIndex<DocumentEntry> index = value(StoreIndex.open(fixture.writer(),
                         Map.of(collection, DocumentIndex.contributor(definition))))) {
                var author = TestPersons.caller("p-author");
                var edits = List.<GitTreeEdit>of(
                        new GitTreeEdit.Put(directory(key) + DocumentLayout.DOCUMENT_FILE,
                                DocumentTransitionsTest.data("First", "owner")),
                        new GitTreeEdit.Put(directory(key) + "narrative/summary.adoc", bytes("A summary.\n")));
                assertInstanceOf(DocumentTransitions.Result.Performed.class,
                        fixture.perform(author, ATTESTATION, key, "submit", edits), "submitted into review");
                var dueAt = NOW.plus(Duration.ofDays(14));
                var before = refs(fixture.bareClone());

                var atDue = DueSearch.due(definition, index, fixture.bareClone(), dueAt);
                var justBefore = DueSearch.due(definition, index, fixture.bareClone(), dueAt.minusMillis(1));

                var deadline = workflow().stages().deadlines("review").getFirst();
                assertAll(
                        () -> assertEquals(StoreResult.ok(List.of(new DueSearch.Due(key, "review", deadline, dueAt))),
                                atDue, "listed at T + 14 days"),
                        () -> assertEquals(StoreResult.ok(List.of()), justBefore,
                                "not listed one millisecond before"),
                        () -> assertEquals(before, refs(fixture.bareClone()), "nothing written to the clone"));
            }
        }

        @Test
        @DisplayName("GDR-FORMS-6: a document whose indexed file cannot be read ends the call as MALFORMED, naming the key")
        void unreadableDocument(@Remote LocalRemote remote) {
            var main = DocumentTransitionsTest.seedMain(remote);
            var key = new DocumentKey(value(DocumentCollection.of(COLLECTION, DocumentCollection.Kind.PER_DOCUMENT)),
                    Ulid.next());
            DocumentTransitionsTest.commit(remote.repository(), StoreReferences.target(key),
                    Map.of(directory(key) + DocumentLayout.DOCUMENT_FILE, bytes("a: [\n")), main);
            var definition = definition();
            var collection = key.collection();
            try (var fixture = DocumentTransitionsTest.open(temp, remote, definition,
                         new DocumentTransitionsTest.TestSigning(Integer.MAX_VALUE))) {
                value(fixture.writer().fetch());
                try (StoreIndex<DocumentEntry> index = value(StoreIndex.open(fixture.writer(),
                             Map.of(collection, DocumentIndex.contributor(definition))))) {

                    var result = DueSearch.due(definition, index, fixture.bareClone(), NOW);

                    assertAll(
                            () -> assertEquals(StoreOutcome.MALFORMED, result.outcome(),
                                    "passed on, no exception"),
                            () -> assertEquals("documents: " + COLLECTION + "/" + key.id() + ": the file cannot be read", result.detail(),
                                    "the key and the problem"));
                }
            }
        }

        @Test
        @DisplayName("GDR-FORMS-6: one undecodable document ends the whole listing as MALFORMED, naming its key, no value")
        void oneUndecodableDocumentEndsTheListing(@Remote LocalRemote remote) {
            var main = DocumentTransitionsTest.seedMain(remote);
            var collection = value(DocumentCollection.of(COLLECTION, DocumentCollection.Kind.PER_DOCUMENT));
            var inReview = new DocumentKey(collection, Ulid.next());
            var undecodable = new DocumentKey(collection, Ulid.next());
            var title = "undecodable-title-" + undecodable.id();
            DocumentTransitionsTest.commit(remote.repository(), StoreReferences.target(inReview),
                    DocumentTransitionsTest.stored(directory(inReview) + DocumentLayout.DOCUMENT_FILE, "First", "owner", "review"), main);
            var definition = definition();
            // far after 14 days from the commit: the document in review is due
            var at = Instant.now().plus(Duration.ofDays(365));
            try (var fixture = DocumentTransitionsTest.open(temp, remote, definition,
                         new DocumentTransitionsTest.TestSigning(Integer.MAX_VALUE))) {
                value(fixture.writer().fetch());
                try (StoreIndex<DocumentEntry> index = value(StoreIndex.open(fixture.writer(),
                             Map.of(collection, DocumentIndex.contributor(definition))))) {
                    var alone = DueSearch.due(definition, index, fixture.bareClone(), at);
                    DocumentTransitionsTest.commit(remote.repository(), StoreReferences.target(undecodable),
                            Map.of(directory(undecodable) + DocumentLayout.DOCUMENT_FILE,
                                    bytes("title: " + title + "\nowner: [\n")), main);
                    value(fixture.writer().fetch());

                    var result = DueSearch.due(definition, index, fixture.bareClone(), at);

                    assertAll(
                            () -> assertTrue(alone.isOk(), "the document in review alone is listed"),
                            () -> assertEquals(List.of(inReview), Objects.requireNonNull(alone.value()).stream()
                                    .map(DueSearch.Due::key).toList(), "it is due"),
                            () -> assertEquals(StoreOutcome.MALFORMED, result.outcome(),
                                    "the undecodable document ends the call, passed on"),
                            () -> assertNull(result.value(), "no partial list, the due document is not listed"),
                            () -> assertEquals("documents: " + COLLECTION + "/" + undecodable.id() + ": the file cannot be read",
                                    result.detail(), "the key and the problem"),
                            () -> assertFalse(String.valueOf(result.detail()).contains(title),
                                    "the detail names no value of the file"));
                }
            }
        }

        @Test
        @DisplayName("GDR-FORMS-6: an earlier version whose status cannot be decoded dates nothing: the state counts from the next version")
        void unreadableEarlierState(@Remote LocalRemote remote) {
            var main = DocumentTransitionsTest.seedMain(remote);
            var key = new DocumentKey(value(DocumentCollection.of(COLLECTION, DocumentCollection.Kind.PER_DOCUMENT)),
                    Ulid.next());
            var path = directory(key) + DocumentLayout.DOCUMENT_FILE;
            Map<String, byte[]> undecodable = DocumentTransitionsTest.stored(path, "First", "owner", null);
            undecodable.put(TestWorkflow.statusPath(path), bytes("state: [\n"));
            var earlier = DocumentTransitionsTest.commit(remote.repository(), StoreReferences.target(key),
                    undecodable, main);
            DocumentTransitionsTest.commit(remote.repository(), StoreReferences.target(key),
                    DocumentTransitionsTest.stored(path, "First", "owner", "review"), earlier);
            var definition = definition();
            try (var fixture = DocumentTransitionsTest.open(temp, remote, definition,
                         new DocumentTransitionsTest.TestSigning(Integer.MAX_VALUE))) {
                value(fixture.writer().fetch());
                try (StoreIndex<DocumentEntry> index = value(StoreIndex.open(fixture.writer(),
                             Map.of(key.collection(), DocumentIndex.contributor(definition))))) {

                    var result = DueSearch.due(definition, index, fixture.bareClone(), Instant.now().plus(Duration.ofDays(365)));

                    assertEquals(List.of(key), value(result).stream().map(DueSearch.Due::key).toList(),
                            "due from the commit that entered the state, over the version that cannot be read");
                }
            }
        }
    }

    @Test
    @DisplayName("GDR-NFR-3: a tracked deadline prints its key, state, rule and status, not its due instant")
    void trackedPrintsNoValue() {
        var key = document();
        var deadline = workflow().stages().deadlines("review").getFirst();

        var printed = new Deadlines.Tracked(key, "review", deadline, T, Deadlines.Status.OPEN).toString();

        assertEquals("Tracked[key=" + key + ", state=review, rule=Within, status=OPEN]", printed,
                "the due instant may be a value of the document");
    }

    @Test
    @DisplayName("GDR-FORMS-6: statuses over an index opened without the collection of the kind is refused, never an empty list")
    void indexWithoutTheCollection(@Remote LocalRemote remote) {
        DocumentTransitionsTest.seedMain(remote);
        var definition = definition();
        try (var fixture = DocumentTransitionsTest.open(temp, remote, definition,
                     new DocumentTransitionsTest.TestSigning(Integer.MAX_VALUE));
             StoreIndex<DocumentEntry> index = value(StoreIndex.open(fixture.writer(), Map.of(
                     value(DocumentCollection.of("others", DocumentCollection.Kind.PER_DOCUMENT)),
                     DocumentIndex.contributor(definition))))) {
            var deadlines = new Deadlines(definition);
            var clone = fixture.bareClone();

            var thrown = assertThrows(IllegalArgumentException.class, () -> deadlines.statuses(index, clone, T),
                    "the index knows nothing of the kind");

            assertEquals("index: opened without a collection of the kinds", thrown.getMessage(), "the rule only");
        }
    }

    @Nested
    @DisplayName("statuses over an index that is not current")
    class NotCurrent {

        private DocumentKey inReview(LocalRemote remote) {
            var main = DocumentTransitionsTest.seedMain(remote);
            var key = new DocumentKey(value(DocumentCollection.of(COLLECTION, DocumentCollection.Kind.PER_DOCUMENT)),
                    Ulid.next());
            DocumentTransitionsTest.commit(remote.repository(), StoreReferences.target(key),
                    DocumentTransitionsTest.stored(directory(key) + DocumentLayout.DOCUMENT_FILE, "First", "owner", "review"), main);
            return key;
        }

        @Test
        @DisplayName("GDR-FORMS-6: a closed index is UNAVAILABLE: it no longer follows its clone")
        void closedIndex(@Remote LocalRemote remote) {
            var key = inReview(remote);
            var definition = definition();
            var at = Instant.now().plus(Duration.ofDays(365));
            try (var fixture = DocumentTransitionsTest.open(temp, remote, definition,
                         new DocumentTransitionsTest.TestSigning(Integer.MAX_VALUE))) {
                value(fixture.writer().fetch());
                StoreIndex<DocumentEntry> index = value(StoreIndex.open(fixture.writer(),
                        Map.of(key.collection(), DocumentIndex.contributor(definition))));
                var open = new Deadlines(definition).statuses(index, fixture.bareClone(), at);
                index.close();

                var closed = new Deadlines(definition).statuses(index, fixture.bareClone(), at);

                assertAll(
                        () -> assertEquals(List.of(key), Objects.requireNonNull(open.value()).stream()
                                .map(Deadlines.Tracked::key).toList(), "an open index answers"),
                        () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.UNAVAILABLE), closed.outcome(),
                                "a closed one may lag behind every later save"),
                        () -> assertEquals("documents: the index is stale", closed.detail(),
                                "the detail of the search"));
            }
        }

        @Test
        @DisplayName("GDR-FORMS-6: a stale index is UNAVAILABLE, not the list it still holds")
        void staleIndex(@Remote LocalRemote remote) {
            var key = inReview(remote);
            var definition = definition();
            var at = Instant.now().plus(Duration.ofDays(365));
            var failing = new AtomicBoolean();
            var contributor = DocumentIndex.contributor(definition);
            IndexContributor<DocumentEntry> wrapped = document -> {
                if (failing.get()) {
                    throw new IllegalStateException("contributor fixture");
                }
                return contributor.contribute(document);
            };
            try (var fixture = DocumentTransitionsTest.open(temp, remote, definition,
                         new DocumentTransitionsTest.TestSigning(Integer.MAX_VALUE))) {
                value(fixture.writer().fetch());
                try (StoreIndex<DocumentEntry> index = value(StoreIndex.open(fixture.writer(),
                             Map.of(key.collection(), wrapped)))) {
                    var current = new Deadlines(definition).statuses(index, fixture.bareClone(), at);
                    failing.set(true);
                    inReviewBeside(remote, key);
                    var writer = fixture.writer();
                    assertThrows(IllegalStateException.class, writer::fetch,
                            "the contributor throws for the new document");

                    var stale = new Deadlines(definition).statuses(index, fixture.bareClone(), at);

                    assertAll(
                            () -> assertEquals(List.of(key), Objects.requireNonNull(current.value()).stream()
                                    .map(Deadlines.Tracked::key).toList(), "a current index answers"),
                            () -> assertTrue(index.isStale(), "the refresh held a failure"),
                            () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.UNAVAILABLE), stale.outcome(),
                                    "a stale index lists no deadline, since it may lack a document"),
                            () -> assertEquals("documents: the index is stale", stale.detail(),
                                    "the detail of the search"));
                }
            }
        }

        private void inReviewBeside(LocalRemote remote, DocumentKey present) {
            var added = new DocumentKey(present.collection(), Ulid.next());
            DocumentTransitionsTest.commit(remote.repository(), StoreReferences.target(added),
                    DocumentTransitionsTest.stored(directory(added) + DocumentLayout.DOCUMENT_FILE, "Second", "owner", "review"),
                    Objects.requireNonNull(DocumentTransitionsTest.tip(remote.repository(), "refs/heads/main")));
        }
    }

    @Nested
    @DisplayName("history under clock skew")
    class ClockSkew {

        /** One version of the file of a document: its state, a title that makes each version differ, its instant. */
        private record Version(String state, String title, Instant at) {
        }

        /** Writes the versions onto the working branch of a document on the remote, on top of {@code main}. */
        private void history(LocalRemote remote, ObjectId main, DocumentKey key, List<Version> versions) {
            ObjectId parent = main;
            for (Version version : versions) {
                parent = DeadlineBoundariesTest.commitAt(remote.repository(), StoreReferences.target(key),
                        DocumentTransitionsTest.stored(directory(key) + DocumentLayout.DOCUMENT_FILE, version.title(), "owner", version.state()),
                        version.at(), parent);
            }
        }

        /** The due deadlines of the remote's documents at each instant, read over a fresh writer and its index. */
        private List<StoreResult<List<DueSearch.Due>>> dueAt(LocalRemote remote, Instant... instants) {
            return dueAt(definition(), remote, instants);
        }

        /** As {@link #dueAt(LocalRemote, Instant...)}, for the documents of a given definition. */
        private List<StoreResult<List<DueSearch.Due>>> dueAt(DocumentDefinition definition, LocalRemote remote,
                Instant... instants) {
            try (var fixture = DocumentTransitionsTest.open(temp, remote, definition,
                         new DocumentTransitionsTest.TestSigning(Integer.MAX_VALUE))) {
                value(fixture.writer().fetch());
                try (StoreIndex<DocumentEntry> index = value(StoreIndex.open(fixture.writer(),
                             Map.of(DocumentTransitionsTest.collection(definition.kind()), DocumentIndex.contributor(definition))))) {
                    return Stream.of(instants).map(at -> DueSearch.due(definition, index, fixture.bareClone(), at)).toList();
                }
            }
        }

        private static DueSearch.Due review(DocumentKey key, Instant due) {
            return new DueSearch.Due(key, "review", workflow().stages().deadlines("review").getFirst(), due);
        }

        @Test
        @DisplayName("GDR-FORMS-6: under clock skew the state is entered at the commit that entered it, not the oldest time")
        void enteringInstantUnderSkew(@Remote LocalRemote remote) {
            var main = DocumentTransitionsTest.seedMain(remote);
            var enteredEarlierThanItsParent = document();
            var savedEarlierThanItsEntry = document();
            // a writer whose clock runs 3 days behind enters review below a draft committed at T
            history(remote, main, enteredEarlierThanItsParent, List.of(new Version("draft", "a", T),
                    new Version("review", "b", T.minus(Duration.ofDays(3))),
                    new Version("review", "c", T.plus(Duration.ofDays(1)))));
            // a writer whose clock runs 2 days behind keeps review after it was entered at T
            history(remote, main, savedEarlierThanItsEntry, List.of(
                    new Version("draft", "a", T.minus(Duration.ofDays(1))), new Version("review", "b", T),
                    new Version("review", "c", T.minus(Duration.ofDays(2)))));
            var firstDue = T.plus(Duration.ofDays(11));
            var secondDue = T.plus(Duration.ofDays(14));

            var results = dueAt(remote, firstDue.minusMillis(1), firstDue, secondDue.minusMillis(1), secondDue);

            assertAll(
                    () -> assertEquals(StoreResult.ok(List.of()), results.getFirst(),
                            "nothing due before 14 days after the skewed entering commit"),
                    () -> assertEquals(StoreResult.ok(List.of(review(enteredEarlierThanItsParent, firstDue))),
                            results.get(1), "entered at the commit time of the entering commit, before its parent"),
                    () -> assertEquals(StoreResult.ok(List.of(review(enteredEarlierThanItsParent, firstDue))),
                            results.get(2), "a later save with an earlier time moves nothing"),
                    () -> assertEquals(StoreResult.ok(List.of(review(enteredEarlierThanItsParent, firstDue),
                                    review(savedEarlierThanItsEntry, secondDue))), results.get(3),
                            "entered at the entering commit, not at the earliest commit time of the run"));
        }

        @Test
        @DisplayName("GDR-FORMS-6: a save of content alone leaves the status as it is and does not date the state anew")
        void contentAloneKeepsTheEnteringInstant(@Remote LocalRemote remote) {
            var main = DocumentTransitionsTest.seedMain(remote);
            var key = document();
            history(remote, main, key, List.of(new Version("draft", "a", T.minus(Duration.ofDays(1))),
                    new Version("review", "b", T), new Version("review", "changed content", T.plus(Duration.ofDays(5)))));
            var due = T.plus(Duration.ofDays(14));

            var results = dueAt(remote, due.minusMillis(1), due, T.plus(Duration.ofDays(19)));

            assertAll(
                    () -> assertEquals(StoreResult.ok(List.of()), results.getFirst(), "not due one millisecond before"),
                    () -> assertEquals(StoreResult.ok(List.of(review(key, due))), results.get(1),
                            "due 14 days after the commit that wrote the status of review"),
                    () -> assertEquals(StoreResult.ok(List.of(review(key, due))), results.getLast(),
                            "the save of content five days later moved nothing"));
        }

        @Test
        @DisplayName("GDR-FORMS-6: a commit without the file of the document ends the run, also when the status outlived it")
        void documentRemovedBesideItsStatus(@Remote LocalRemote remote) {
            var main = DocumentTransitionsTest.seedMain(remote);
            var key = document();
            String path = directory(key) + DocumentLayout.DOCUMENT_FILE;
            String target = StoreReferences.target(key);
            Map<String, byte[]> whole = DocumentTransitionsTest.stored(path, "a", "owner", "review");
            Map<String, byte[]> statusAlone = new LinkedHashMap<>(whole);
            statusAlone.remove(path);
            var first = DeadlineBoundariesTest.commitAt(remote.repository(), target, whole,
                    T.minus(Duration.ofDays(10)), main);
            var removed = DeadlineBoundariesTest.commitAt(remote.repository(), target, statusAlone,
                    T.minus(Duration.ofDays(5)), first);
            DeadlineBoundariesTest.commitAt(remote.repository(), target, whole, T, removed);
            var due = T.plus(Duration.ofDays(14));

            var results = dueAt(remote, T.plus(Duration.ofDays(4)), due.minusMillis(1), due);

            assertAll(
                    () -> assertEquals(StoreResult.ok(List.of()), results.getFirst(),
                            "not due 14 days after the commit before the document was removed"),
                    () -> assertEquals(StoreResult.ok(List.of()), results.get(1), "not due one millisecond before"),
                    () -> assertEquals(StoreResult.ok(List.of(review(key, due))), results.getLast(),
                            "entered at the commit that wrote the document again"));
        }

        @Test
        @DisplayName("GDR-FORMS-6: a document without a status is in the initial state since the first commit of its file")
        void withoutAStatus(@Remote LocalRemote remote) {
            var draftDue = TestWorkflow.of(WORKFLOW, """
                    deadlines:
                      - { state: draft, within: P14D }
                    """);
            var definition = DocumentTransitionsTest.defined(DocumentTransitionsTest.perDocument(),
                    DocumentTransitionsTest.schema(), draftDue, DocumentTransitionsTest.template());
            var main = DocumentTransitionsTest.seedMain(remote);
            var key = document();
            String path = directory(key) + DocumentLayout.DOCUMENT_FILE;
            String target = StoreReferences.target(key);
            var first = DeadlineBoundariesTest.commitAt(remote.repository(), target,
                    DocumentTransitionsTest.stored(path, "a", "owner", null), T, main);
            DeadlineBoundariesTest.commitAt(remote.repository(), target,
                    DocumentTransitionsTest.stored(path, "changed content", "owner", null), T.plus(Duration.ofDays(5)),
                    first);
            var due = T.plus(Duration.ofDays(14));
            var expected = new DueSearch.Due(key, "draft", draftDue.stages().deadlines("draft").getFirst(), due);

            var results = dueAt(definition, remote, due.minusMillis(1), due, T.plus(Duration.ofDays(19)));

            assertAll(
                    () -> assertEquals(StoreResult.ok(List.of()), results.getFirst(), "not due one millisecond before"),
                    () -> assertEquals(StoreResult.ok(List.of(expected)), results.get(1),
                            "due 14 days after the first commit of the file, which holds no status"),
                    () -> assertEquals(StoreResult.ok(List.of(expected)), results.getLast(),
                            "the save of content five days later moved nothing"));
        }

        @Test
        @DisplayName("GDR-FORMS-6: a state held over more commits than the first pages of the walk is entered at its first")
        void enteringInstantBeyondFirstPages(@Remote LocalRemote remote) {
            var main = DocumentTransitionsTest.seedMain(remote);
            var key = document();
            List<Version> versions = new ArrayList<>(List.of(new Version("draft", "a", T.minus(Duration.ofDays(1)))));
            // more than twice the first page, so the walk doubles its limit twice before it reaches the draft commit
            for (int save = 0; save <= 2 * Deadlines.FIRST_PAGE; save++) {
                versions.add(new Version("review", "r" + save, T.plus(Duration.ofMinutes(save))));
            }
            history(remote, main, key, versions);
            var due = T.plus(Duration.ofDays(14));

            var results = dueAt(remote, due.minusMillis(1), due);

            assertAll(
                    () -> assertEquals(StoreResult.ok(List.of()), results.getFirst(), "not due one millisecond before"),
                    () -> assertEquals(StoreResult.ok(List.of(review(key, due))), results.getLast(),
                            "entered at the first review commit, not at a commit where a page of the walk ends"));
        }
    }

    @Nested
    @DisplayName("when")
    class When {

        /** The schema of the item with the split part {@code triage}. */
        private static final String SPLIT_SCHEMA = """
                {"$schema": "https://json-schema.org/draft/2020-12/schema", "type": "object",
                 "properties": {"title": {"type": "string"}, "owner": {"type": "string"}, "state": {"type": "string"},
                                "triage": {"type": "object", "gdr-split": true,
                                           "properties": {"relevant": {"type": "boolean"}}}}}
                """;

        /** {@code review} due within 14 days when the triage found the case relevant, and within 30 days always. */
        private static final String WHEN_WORKFLOW = """
                start draft

                state draft
                    link next save [noop] ()
                        mechanism save
                        do doc.perform
                            performed -> draft
                    link next submit [noop] ()
                        mechanism save
                        do doc.perform
                            performed -> review

                state review terminal done success
                """;

        /** The deadlines of {@link #WHEN_WORKFLOW}. */
        private static final String WHEN_DEADLINES = """
                deadlines:
                  - { state: review, within: P14D, when: { field: /triage/relevant, equals: true } }
                  - { state: review, within: P30D }
                """;

        private static FormSchema splitSchema() {
            return Objects.requireNonNull(FormSchema.parse("schemas/item.schema.json", bytes(SPLIT_SCHEMA)).value());
        }

        private static DocumentDefinition conditional() {
            return DocumentTransitionsTest.defined(DocumentTransitionsTest.perDocument(), splitSchema(),
                    TestWorkflow.of(WHEN_WORKFLOW, WHEN_DEADLINES),
                    DocumentTransitionsTest.template());
        }

        /** The files of a document in {@code review} whose triage part holds {@code relevant}, or no part. */
        private static Map<String, byte[]> files(DocumentKey key, @Nullable Boolean relevant) {
            Map<String, byte[]> files = DocumentTransitionsTest.stored(directory(key) + DocumentLayout.DOCUMENT_FILE,
                    "T", "o", "review");
            if (relevant != null) {
                Map<String, @Nullable Object> triage = new LinkedHashMap<>();
                triage.put("relevant", relevant);
                files.put(directory(key) + "parts/triage.yaml", new YamlDocumentCodec(splitSchema()).part("triage")
                        .encode(triage));
            }
            return files;
        }

        private static @Nullable DocumentEntry contribute(DocumentKey key, Map<String, byte[]> files) {
            return DocumentIndex.contributor(conditional())
                    .contribute(new IndexContributor.Document(key, StoreReferences.target(key), files));
        }

        @Test
        @DisplayName("GDR-FORMS-6: the contributor keeps the positions of the deadlines whose when does not hold")
        void contributorEvaluatesWhen() {
            var key = document();
            Map<String, byte[]> undecodable = new LinkedHashMap<>(files(key, null));
            undecodable.put(directory(key) + "parts/triage.yaml", bytes("relevant: [\n"));

            assertAll(
                    () -> assertEquals(DueSearch.entry("review", Map.of(), Set.of()),
                            contribute(key, files(key, true)), "the condition on the part holds"),
                    () -> assertEquals(DueSearch.entry("review", Map.of(), Set.of(0)),
                            contribute(key, files(key, false)), "the condition on the part does not hold"),
                    () -> assertEquals(DueSearch.entry("review", Map.of(), Set.of(0)),
                            contribute(key, files(key, null)), "no part, the field is missing"),
                    () -> assertEquals(DocumentEntry.unreadable(), contribute(key, undecodable),
                            "a part that cannot be decoded"));
        }

        @Test
        @DisplayName("GDR-FORMS-6: a deadline whose when does not hold is not due, one whose when holds is, over the index")
        void dueSkipsADeadlineWhoseWhenDoesNotHold(@Remote LocalRemote remote) {
            var main = DocumentTransitionsTest.seedMain(remote);
            var relevant = document();
            var irrelevant = document();
            DeadlineBoundariesTest.commitAt(remote.repository(), StoreReferences.target(relevant),
                    files(relevant, true), T, main);
            DeadlineBoundariesTest.commitAt(remote.repository(), StoreReferences.target(irrelevant),
                    files(irrelevant, false), T, main);
            var definition = conditional();
            var conditionalDeadline = definition.stages().deadlines().getFirst();
            var always = definition.stages().deadlines().get(1);
            var in14Days = T.plus(Duration.ofDays(14));
            var in30Days = T.plus(Duration.ofDays(30));
            try (var fixture = DocumentTransitionsTest.open(temp, remote, definition,
                         new DocumentTransitionsTest.TestSigning(Integer.MAX_VALUE))) {
                value(fixture.writer().fetch());
                try (StoreIndex<DocumentEntry> index = value(StoreIndex.open(fixture.writer(),
                             Map.of(DocumentTransitionsTest.collection(definition.kind()), DocumentIndex.contributor(definition))))) {

                    var at14 = DueSearch.due(definition, index, fixture.bareClone(), in14Days);
                    var at30 = DueSearch.due(definition, index, fixture.bareClone(), in30Days);

                    var expectedAt30 = new ArrayList<>(List.of(new DueSearch.Due(relevant, "review", always, in30Days),
                            new DueSearch.Due(irrelevant, "review", always, in30Days)));
                    expectedAt30.sort(Comparator.comparing(found -> found.key().id()));
                    expectedAt30.addFirst(new DueSearch.Due(relevant, "review", conditionalDeadline, in14Days));
                    assertAll(
                            () -> assertEquals(StoreResult.ok(List.of(new DueSearch.Due(relevant, "review",
                                            conditionalDeadline, in14Days))), at14,
                                    "only the document whose condition holds has the 14-day deadline"),
                            () -> assertEquals(StoreResult.ok(expectedAt30), at30,
                                    "the deadline without when applies to both"));
                }
            }
        }
    }

    @Test
    @DisplayName("GDR-FORMS-6: the workflow lists the deadlines of one state in file order")
    void deadlinesOfAState() {
        var workflow = workflow().stages();

        assertAll(
                () -> assertEquals(List.of(new Deadline("review", new Deadline.Within(Period.ofDays(14)), null)),
                        workflow.deadlines("review"), "review"),
                () -> assertEquals(List.of(new Deadline("approved", new Deadline.DateField(REVIEW_BY), null),
                                new Deadline("approved", new Deadline.ReviewInterval(Period.ofYears(1)), null)),
                        workflow.deadlines("approved"), "approved, in file order"),
                () -> assertEquals(List.of(), workflow.deadlines("draft"), "a state without deadline"));
    }
}
