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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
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
import java.util.stream.Collectors;
import java.util.stream.Stream;


import de.cuioss.git.document.core.RepositoryReader;
import de.cuioss.git.document.core.TreeEdit;
import de.cuioss.git.document.store.Author;
import de.cuioss.git.document.store.DocumentCollection;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.IndexContributor;
import de.cuioss.git.document.store.StoreIndex;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreReferences;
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
 * named fields, and {@link Deadlines#due} over a real index of a local remote, which lists a document in
 * {@code review} with {@code within: P14D} entered at T for T plus 14 days and not one millisecond before, and whose
 * whole listing ends as the passed-on {@code MALFORMED} naming the key, never a value, when one document cannot be
 * decoded; under clock skew between writers the entering instant is the commit time of the commit that entered the
 * state, read in the order of the history, and the walk reads about twice the run of the state per due document.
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
            states: [draft, review, approved]
            transitions:
              - { name: edit,    from: draft,  to: draft,    mechanism: intermediate-save }
              - { name: submit,  from: draft,  to: review,   mechanism: save }
              - { name: rework,  from: review, to: draft,    mechanism: save }
              - { name: approve, from: review, to: approved, mechanism: release }
            deadlines:
              - { state: review,   within: P14D }
              - { state: approved, field: review-by }
              - { state: approved, review-interval: P1Y }
            """;

    @TempDir
    Path temp;

    private static Workflow workflow() {
        return Objects.requireNonNull(Workflow.parse("workflows/deadlines.yaml", bytes(WORKFLOW)).value());
    }

    private static DocumentTransitions.Definition definition() {
        return new DocumentTransitions.Definition(DocumentTransitionsTest.perDocument(), DocumentTransitionsTest.schema(),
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
                            "the due instant does not depend on the instant asked about"),
                    () -> assertTrue(dueAt.minusMillis(1).isBefore(dueAt),
                            "one millisecond before, the due instant lies after the instant, so it is not listed"));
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

        private final Deadlines deadlines = new Deadlines(definition());

        private IndexContributor.Document file(DocumentKey key, byte[] content) {
            return new IndexContributor.Document(key, StoreReferences.target(key),
                    Map.of(directory(key) + DocumentLayout.DOCUMENT_FILE, content));
        }

        private byte[] fields(Map<String, @Nullable Object> fields) {
            return new YamlDocumentCodec(DocumentTransitionsTest.schema()).encode(new LinkedHashMap<>(fields));
        }

        @Test
        @DisplayName("GDR-FORMS-6: the contributor keeps the state and the named string fields, nothing else")
        void keepsStateAndNamedFields() {
            var key = document();
            Map<String, @Nullable Object> data = new LinkedHashMap<>();
            data.put("title", "A title");
            data.put("owner", "p-owner");
            data.put("state", "approved");
            data.put(REVIEW_BY, "2026-12-01");

            var entry = deadlines.contributor().contribute(file(key, fields(data)));

            var kept = Objects.requireNonNull(entry);
            assertAll(
                    () -> assertEquals(new Deadlines.Entry("approved", Map.of(REVIEW_BY, "2026-12-01"), Set.of()), kept,
                            "the state and the field of the field rule"),
                    () -> assertFalse(kept.toString().contains("2026-12-01"), "the rendering names no value"));
        }

        @Test
        @DisplayName("GDR-FORMS-6: a document without the field, or with a non-string value, keeps no field")
        void withoutTheField() {
            var key = document();
            Map<String, @Nullable Object> withNumber = new LinkedHashMap<>();
            withNumber.put("state", "approved");
            withNumber.put(REVIEW_BY, 20261201L);

            assertAll(
                    () -> assertEquals(new Deadlines.Entry("approved", Map.of(), Set.of()),
                            deadlines.contributor().contribute(file(key, fields(Map.of("state", "approved")))),
                            "no field"),
                    () -> assertEquals(new Deadlines.Entry("approved", Map.of(), Set.of()),
                            deadlines.contributor().contribute(file(key, fields(withNumber))), "a number"));
        }

        @Test
        @DisplayName("GDR-FORMS-6: a file without state is in the initial state, an undecodable file is unreadable")
        void stateAndUnreadable() {
            var key = document();
            Map<String, @Nullable Object> numberState = new LinkedHashMap<>();
            numberState.put("state", 3L);

            assertAll(
                    () -> assertEquals(new Deadlines.Entry("draft", Map.of(), Set.of()),
                            deadlines.contributor().contribute(file(key, fields(Map.of("title", "x")))),
                            "the initial state"),
                    () -> assertEquals(Deadlines.Entry.unreadable(), deadlines.contributor().contribute(
                            file(key, "a: [".getBytes(StandardCharsets.UTF_8))), "not YAML"),
                    () -> assertEquals(Deadlines.Entry.unreadable(),
                            deadlines.contributor().contribute(file(key, fields(numberState))), "a state no string"),
                    () -> assertNull(deadlines.contributor().contribute(new IndexContributor.Document(key,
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
            var deadlines = new Deadlines(definition);
            var collection = value(DocumentCollection.of(COLLECTION, DocumentCollection.Kind.PER_DOCUMENT));
            try (var fixture = DocumentTransitionsTest.open(temp, remote, definition,
                         new DocumentTransitionsTest.TestSigning(Integer.MAX_VALUE));
                 StoreIndex<Deadlines.Entry> index = value(StoreIndex.open(fixture.writer(),
                         Map.of(collection, deadlines.contributor())))) {
                var author = Author.of("p-author");
                var edits = List.<TreeEdit>of(
                        new TreeEdit.Put(directory(key) + DocumentLayout.DOCUMENT_FILE,
                                DocumentTransitionsTest.data("First", "owner", null)),
                        new TreeEdit.Put(directory(key) + "narrative/summary.adoc", bytes("A summary.\n")));
                assertInstanceOf(DocumentTransitions.Result.Performed.class,
                        fixture.perform(author, ATTESTATION, key, "submit", edits), "submitted into review");
                var dueAt = NOW.plus(Duration.ofDays(14));
                var before = refs(fixture.bareClone());

                var atDue = deadlines.due(index, fixture.bareClone(), dueAt);
                var justBefore = deadlines.due(index, fixture.bareClone(), dueAt.minusMillis(1));

                var deadline = workflow().deadlines("review").getFirst();
                assertAll(
                        () -> assertEquals(FormsResult.ok(List.of(new Deadlines.Due(key, "review", deadline, dueAt))),
                                atDue, "listed at T + 14 days"),
                        () -> assertEquals(FormsResult.ok(List.of()), justBefore,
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
            var deadlines = new Deadlines(definition);
            var collection = key.collection();
            try (var fixture = DocumentTransitionsTest.open(temp, remote, definition,
                         new DocumentTransitionsTest.TestSigning(Integer.MAX_VALUE))) {
                value(fixture.writer().fetch());
                try (StoreIndex<Deadlines.Entry> index = value(StoreIndex.open(fixture.writer(),
                             Map.of(collection, deadlines.contributor())))) {

                    var result = deadlines.due(index, fixture.bareClone(), NOW);

                    assertAll(
                            () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.MALFORMED), result.outcome(),
                                    "passed on, no exception"),
                            () -> assertEquals("deadlines: " + key.id() + ": the file cannot be read", result.detail(),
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
                    Map.of(directory(inReview) + DocumentLayout.DOCUMENT_FILE,
                            DocumentTransitionsTest.data("First", "owner", "review")), main);
            var definition = definition();
            var deadlines = new Deadlines(definition);
            // far after 14 days from the commit: the document in review is due
            var at = Instant.now().plus(Duration.ofDays(365));
            try (var fixture = DocumentTransitionsTest.open(temp, remote, definition,
                         new DocumentTransitionsTest.TestSigning(Integer.MAX_VALUE))) {
                value(fixture.writer().fetch());
                try (StoreIndex<Deadlines.Entry> index = value(StoreIndex.open(fixture.writer(),
                             Map.of(collection, deadlines.contributor())))) {
                    var alone = deadlines.due(index, fixture.bareClone(), at);
                    DocumentTransitionsTest.commit(remote.repository(), StoreReferences.target(undecodable),
                            Map.of(directory(undecodable) + DocumentLayout.DOCUMENT_FILE,
                                    bytes("title: " + title + "\nowner: [\n")), main);
                    value(fixture.writer().fetch());

                    var result = deadlines.due(index, fixture.bareClone(), at);

                    assertAll(
                            () -> assertTrue(alone.isOk(), "the document in review alone is listed"),
                            () -> assertEquals(List.of(inReview), Objects.requireNonNull(alone.value()).stream()
                                    .map(Deadlines.Due::key).toList(), "it is due"),
                            () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.MALFORMED), result.outcome(),
                                    "the undecodable document ends the call, passed on"),
                            () -> assertNull(result.value(), "no partial list, the due document is not listed"),
                            () -> assertEquals("deadlines: " + undecodable.id() + ": the file cannot be read",
                                    result.detail(), "the key and the problem"),
                            () -> assertFalse(String.valueOf(result.detail()).contains(title),
                                    "the detail names no value of the file"));
                }
            }
        }

        @Test
        @DisplayName("GDR-FORMS-6: an earlier version whose state is no string ends the call as MALFORMED, not a later instant")
        void unreadableEarlierState(@Remote LocalRemote remote) {
            var main = DocumentTransitionsTest.seedMain(remote);
            var key = new DocumentKey(value(DocumentCollection.of(COLLECTION, DocumentCollection.Kind.PER_DOCUMENT)),
                    Ulid.next());
            var path = directory(key) + DocumentLayout.DOCUMENT_FILE;
            Map<String, @Nullable Object> numberState = new LinkedHashMap<>();
            numberState.put("title", "First");
            numberState.put("owner", "owner");
            numberState.put("state", 3L);
            var earlier = DocumentTransitionsTest.commit(remote.repository(), StoreReferences.target(key),
                    Map.of(path, new YamlDocumentCodec(DocumentTransitionsTest.schema())
                            .encode(new LinkedHashMap<>(numberState))), main);
            DocumentTransitionsTest.commit(remote.repository(), StoreReferences.target(key),
                    Map.of(path, DocumentTransitionsTest.data("First", "owner", "review")), earlier);
            var definition = definition();
            var deadlines = new Deadlines(definition);
            try (var fixture = DocumentTransitionsTest.open(temp, remote, definition,
                         new DocumentTransitionsTest.TestSigning(Integer.MAX_VALUE))) {
                value(fixture.writer().fetch());
                try (StoreIndex<Deadlines.Entry> index = value(StoreIndex.open(fixture.writer(),
                             Map.of(key.collection(), deadlines.contributor())))) {

                    // far after 14 days from either commit: an entering instant read from the newer commit is due
                    var result = deadlines.due(index, fixture.bareClone(), Instant.now().plus(Duration.ofDays(365)));

                    assertAll(
                            () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.MALFORMED), result.outcome(),
                                    "the unreadable earlier state passed on, no due instant"),
                            () -> assertNull(result.value(), "no deadline computed from the newer commits"),
                            () -> assertNotNull(result.detail(), "the non-success carries a detail"));
                }
            }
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
                        Map.of(directory(key) + DocumentLayout.DOCUMENT_FILE,
                                DocumentTransitionsTest.data(version.title(), "owner", version.state())),
                        version.at(), parent);
            }
        }

        /** The due deadlines of the remote's documents at each instant, read over a fresh writer and its index. */
        private List<FormsResult<List<Deadlines.Due>>> dueAt(LocalRemote remote, Instant... instants) {
            var definition = definition();
            var deadlines = new Deadlines(definition);
            try (var fixture = DocumentTransitionsTest.open(temp, remote, definition,
                         new DocumentTransitionsTest.TestSigning(Integer.MAX_VALUE))) {
                value(fixture.writer().fetch());
                try (StoreIndex<Deadlines.Entry> index = value(StoreIndex.open(fixture.writer(),
                             Map.of(DocumentTransitionsTest.collection(definition.kind()), deadlines.contributor())))) {
                    return Stream.of(instants).map(at -> deadlines.due(index, fixture.bareClone(), at)).toList();
                }
            }
        }

        private static Deadlines.Due review(DocumentKey key, Instant due) {
            return new Deadlines.Due(key, "review", workflow().deadlines("review").getFirst(), due);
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
                    () -> assertEquals(FormsResult.ok(List.of()), results.getFirst(),
                            "nothing due before 14 days after the skewed entering commit"),
                    () -> assertEquals(FormsResult.ok(List.of(review(enteredEarlierThanItsParent, firstDue))),
                            results.get(1), "entered at the commit time of the entering commit, before its parent"),
                    () -> assertEquals(FormsResult.ok(List.of(review(enteredEarlierThanItsParent, firstDue))),
                            results.get(2), "a later save with an earlier time moves nothing"),
                    () -> assertEquals(FormsResult.ok(List.of(review(enteredEarlierThanItsParent, firstDue),
                                    review(savedEarlierThanItsEntry, secondDue))), results.get(3),
                            "entered at the entering commit, not at the earliest commit time of the run"));
        }

        @Test
        @DisplayName("GDR-FORMS-6: the history walk reads about twice the run of the state per due document")
        void historyWalkCost(@Remote LocalRemote remote) {
            var main = DocumentTransitionsTest.seedMain(remote);
            List<Integer> runs = List.of(1, Deadlines.FIRST_PAGE, 100);
            List<DocumentKey> keys = new ArrayList<>();
            for (int run : runs) {
                var key = document();
                List<Version> versions = new ArrayList<>(List.of(new Version("draft", "a", T.minus(Duration.ofDays(1)))));
                for (int save = 0; save < run; save++) {
                    versions.add(new Version("review", "r" + save, T.plus(Duration.ofMinutes(save))));
                }
                history(remote, main, key, versions);
                keys.add(key);
            }
            var due = T.plus(Duration.ofDays(14));

            var results = dueAt(remote, due);
            List<Integer> reads = new ArrayList<>();
            for (int index = 0; index < runs.size(); index++) {
                reads.add(pagedReads(remote.repository(), keys.get(index), runs.get(index)));
            }

            /*~~(TODO: Use CuiLogger. Suppress: // cui-rewrite:disable CuiLoggerStandardsRecipe)~~>*/
            /*~~(TODO: Use CuiLogger. Suppress: // cui-rewrite:disable CuiLoggerStandardsRecipe)~~>*/
            /*~~(TODO: Use CuiLogger. Suppress: // cui-rewrite:disable CuiLoggerStandardsRecipe)~~>*/System.out.printf("L3-11 history walk per due document: runs of %s review commits read %s commits%n",
                    runs, reads);
            assertAll(
                    () -> assertEquals(FormsResult.ok(keys.stream().map(key -> review(key, due))
                                    .sorted(Comparator.comparing(found -> found.key().id())).toList()), results.getFirst(),
                            "every document entered review at its first review commit"),
                    () -> assertEquals(List.of(2, 16 + 17, 16 + 32 + 64 + 101), reads,
                            "pages of 16 that double, each read from the start, until one holds the draft before the run"));
        }

        /**
         * The commits the walk of {@link Deadlines} reads for a document whose file holds {@code review} in its last
         * {@code run} commits after one {@code draft} commit: pages of {@link RepositoryReader#history} from the tip,
         * {@value Deadlines#FIRST_PAGE} commits that double, each read from the start, until a page holds the draft
         * commit or the history ends.
         */
        private int pagedReads(Repository repository, DocumentKey key, int run) {
            var reader = new RepositoryReader();
            String path = directory(key) + DocumentLayout.DOCUMENT_FILE;
            int limit = Deadlines.FIRST_PAGE;
            int reads = 0;
            while (true) {
                var page = reader.history(repository, StoreReferences.target(key), path, limit);
                assertTrue(page.isOk(), () -> "the history is read: " + page.detail());
                int size = Objects.requireNonNull(page.value()).size();
                reads += size;
                if (size > run || size < limit) {
                    return reads;
                }
                limit *= 2;
            }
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
                states: [draft, review]
                transitions:
                  - { name: submit, from: draft, to: review, mechanism: save }
                deadlines:
                  - { state: review, within: P14D, when: { field: /triage/relevant, equals: true } }
                  - { state: review, within: P30D }
                """;

        private static FormSchema splitSchema() {
            return Objects.requireNonNull(FormSchema.parse("schemas/item.schema.json", bytes(SPLIT_SCHEMA)).value());
        }

        private static DocumentTransitions.Definition conditional() {
            return new DocumentTransitions.Definition(DocumentTransitionsTest.perDocument(), splitSchema(),
                    Objects.requireNonNull(Workflow.parse("workflows/when.yaml", bytes(WHEN_WORKFLOW)).value()),
                    DocumentTransitionsTest.template());
        }

        /** The files of a document in {@code review} whose triage part holds {@code relevant}, or no part. */
        private static Map<String, byte[]> files(DocumentKey key, @Nullable Boolean relevant) {
            Map<String, byte[]> files = new LinkedHashMap<>();
            files.put(directory(key) + DocumentLayout.DOCUMENT_FILE, DocumentTransitionsTest.data("T", "o", "review"));
            if (relevant != null) {
                Map<String, @Nullable Object> triage = new LinkedHashMap<>();
                triage.put("relevant", relevant);
                files.put(directory(key) + "triage.yaml", new YamlDocumentCodec(splitSchema()).part("triage")
                        .encode(triage));
            }
            return files;
        }

        private static Deadlines.@Nullable Entry contribute(DocumentKey key, Map<String, byte[]> files) {
            return new Deadlines(conditional()).contributor()
                    .contribute(new IndexContributor.Document(key, StoreReferences.target(key), files));
        }

        @Test
        @DisplayName("GDR-FORMS-6: the contributor keeps the positions of the deadlines whose when does not hold")
        void contributorEvaluatesWhen() {
            var key = document();
            Map<String, byte[]> undecodable = new LinkedHashMap<>(files(key, null));
            undecodable.put(directory(key) + "triage.yaml", bytes("relevant: [\n"));

            assertAll(
                    () -> assertEquals(new Deadlines.Entry("review", Map.of(), Set.of()),
                            contribute(key, files(key, true)), "the condition on the part holds"),
                    () -> assertEquals(new Deadlines.Entry("review", Map.of(), Set.of(0)),
                            contribute(key, files(key, false)), "the condition on the part does not hold"),
                    () -> assertEquals(new Deadlines.Entry("review", Map.of(), Set.of(0)),
                            contribute(key, files(key, null)), "no part, the field is missing"),
                    () -> assertEquals(Deadlines.Entry.unreadable(), contribute(key, undecodable),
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
            var deadlines = new Deadlines(definition);
            var conditionalDeadline = definition.workflow().deadlines().getFirst();
            var always = definition.workflow().deadlines().get(1);
            var in14Days = T.plus(Duration.ofDays(14));
            var in30Days = T.plus(Duration.ofDays(30));
            try (var fixture = DocumentTransitionsTest.open(temp, remote, definition,
                         new DocumentTransitionsTest.TestSigning(Integer.MAX_VALUE))) {
                value(fixture.writer().fetch());
                try (StoreIndex<Deadlines.Entry> index = value(StoreIndex.open(fixture.writer(),
                             Map.of(DocumentTransitionsTest.collection(definition.kind()), deadlines.contributor())))) {

                    var at14 = deadlines.due(index, fixture.bareClone(), in14Days);
                    var at30 = deadlines.due(index, fixture.bareClone(), in30Days);

                    var expectedAt30 = new ArrayList<>(List.of(new Deadlines.Due(relevant, "review", always, in30Days),
                            new Deadlines.Due(irrelevant, "review", always, in30Days)));
                    expectedAt30.sort(Comparator.comparing(found -> found.key().id()));
                    expectedAt30.addFirst(new Deadlines.Due(relevant, "review", conditionalDeadline, in14Days));
                    assertAll(
                            () -> assertEquals(FormsResult.ok(List.of(new Deadlines.Due(relevant, "review",
                                            conditionalDeadline, in14Days))), at14,
                                    "only the document whose condition holds has the 14-day deadline"),
                            () -> assertEquals(FormsResult.ok(expectedAt30), at30,
                                    "the deadline without when applies to both"));
                }
            }
        }
    }

    @Test
    @DisplayName("GDR-FORMS-6: the workflow lists the deadlines of one state in file order")
    void deadlinesOfAState() {
        var workflow = workflow();

        assertAll(
                () -> assertEquals(List.of(new Deadline("review", new Deadline.Within(Period.ofDays(14)), null)),
                        workflow.deadlines("review"), "review"),
                () -> assertEquals(List.of(new Deadline("approved", new Deadline.DateField(REVIEW_BY), null),
                                new Deadline("approved", new Deadline.ReviewInterval(Period.ofYears(1)), null)),
                        workflow.deadlines("approved"), "approved, in file order"),
                () -> assertEquals(List.of(), workflow.deadlines("draft"), "a state without deadline"));
    }
}
