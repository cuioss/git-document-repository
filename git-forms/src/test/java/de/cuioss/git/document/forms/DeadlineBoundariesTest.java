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

import static de.cuioss.git.document.forms.DocumentTransitionsTest.data;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.directory;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.document;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.fields;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.value;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.Period;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.stream.Collectors;


import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.StoreIndex;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import org.eclipse.jgit.dircache.DirCache;
import org.eclipse.jgit.dircache.DirCacheBuilder;
import org.eclipse.jgit.dircache.DirCacheEntry;
import org.eclipse.jgit.lib.CommitBuilder;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.RefUpdate;
import org.eclipse.jgit.lib.Repository;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The deadlines of GDR-FORMS-6 at the requirement level, over a real {@link StoreIndex} of a {@code git-testing} local
 * remote: each rule form, {@code within}, {@code review-interval} and {@code field}, exactly at, one millisecond before
 * and one millisecond after its due instant; a state left and entered again later restarts {@code within}; a save that
 * keeps the state keeps the instant it was entered; a {@code review-interval} is due at its second occurrence and, asked
 * about at or near the end of the range of {@link Instant}, at its latest occurrence that exists; and
 * the due search of {@link DocumentIndex} writes nothing to the clone.
 * <p>
 * The history of each document is written onto its working branch on the remote with fixed commit times, the instants
 * the requirement is about; the workflow and the instants are literals, being the contract, the keys generated ULIDs.
 */
@DisplayName("Deadlines at their boundaries over a real index (GDR-FORMS-6)")
class DeadlineBoundariesTest {

    /** The instant the documents of the tests enter their state. */
    private static final Instant T = Instant.parse("2026-03-10T08:30:00Z");

    /** The field of the {@code field} rule. */
    private static final String REVIEW_BY = "review-by";

    /** The value of the {@code field} rule, a date due at the start of its day in UTC. */
    private static final String REVIEW_DATE = "2026-12-01";

    /** The due instant of {@link #REVIEW_DATE}. */
    private static final Instant REVIEW_DUE = Instant.parse("2026-12-01T00:00:00Z");

    /** {@code review} due within 14 days, {@code approved} by its field and once a year. */
    private static final String WORKFLOW = """
            start draft

            state draft
                link next edit [noop] ()
                    mechanism intermediate-save
                    do doc.perform
                        performed -> draft
                link next submit [noop] ()
                    mechanism save
                    do doc.perform
                        performed -> review

            state review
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

    private static StageSet workflow() {
        return TestWorkflow.of(WORKFLOW, DEADLINES).stages();
    }

    private static DocumentDefinition definition() {
        return DocumentTransitionsTest.defined(DocumentTransitionsTest.perDocument(),
                DocumentTransitionsTest.schema(), TestWorkflow.of(WORKFLOW, DEADLINES),
                DocumentTransitionsTest.template());
    }

    private static Deadline within() {
        return workflow().deadlines("review").getFirst();
    }

    private static Deadline field() {
        return workflow().deadlines("approved").getFirst();
    }

    private static Deadline interval() {
        return workflow().deadlines("approved").get(1);
    }

    /** One version of a document: the content of its file, the state of its status and the instant of its commit. */
    private record Version(byte[] content, @Nullable String state, Instant at) {
    }

    private static Version version(@Nullable String state, Instant at) {
        return new Version(data("Title", "owner"), state, at);
    }

    /**
     * Writes the versions of the file of a document onto its working branch of the remote, one commit per version on
     * top of {@code main}, each authored and committed at its instant.
     */
    private static void history(LocalRemote remote, DocumentKey key, Version... versions) {
        ObjectId parent = DocumentTransitionsTest.seedMain(remote);
        for (Version version : versions) {
            parent = commitAt(remote.repository(), StoreReferences.target(key),
                    TestWorkflow.stored(directory(key) + DocumentLayout.DOCUMENT_FILE, version.content(),
                            version.state()),
                    version.at(), parent);
        }
    }

    /** Writes a commit holding exactly the files onto a reference, forcing it, authored and committed at the instant. */
    static ObjectId commitAt(Repository repository, String ref, Map<String, byte[]> files, Instant at,
            ObjectId parent) {
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            DirCache index = DirCache.newInCore();
            DirCacheBuilder builder = index.builder();
            for (Map.Entry<String, byte[]> file : new TreeMap<>(files).entrySet()) {
                var entry = new DirCacheEntry(file.getKey());
                entry.setFileMode(FileMode.REGULAR_FILE);
                entry.setObjectId(inserter.insert(Constants.OBJ_BLOB, file.getValue()));
                builder.add(entry);
            }
            builder.finish();
            var ident = new PersonIdent("fixture", "", at, ZoneOffset.UTC);
            var commit = new CommitBuilder();
            commit.setTreeId(index.writeTree(inserter));
            commit.setParentIds(parent);
            commit.setAuthor(ident);
            commit.setCommitter(ident);
            commit.setMessage("fixture");
            ObjectId id = inserter.insert(commit);
            inserter.flush();
            RefUpdate update = repository.updateRef(ref);
            update.setNewObjectId(id);
            update.setForceUpdate(true);
            update.update();
            return id;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static Map<String, String> refs(Repository repository) {
        try {
            return repository.getRefDatabase().getRefs().stream()
                    .collect(Collectors.toMap(Ref::getName, ref -> String.valueOf(ref.getObjectId()),
                            (first, second) -> first, TreeMap::new));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The due deadlines of the remote's documents at each instant, read over a fresh writer and its index. */
    private List<StoreResult<List<DueSearch.Due>>> dueAt(LocalRemote remote, Instant... instants) {
        var definition = definition();
        try (var fixture = DocumentTransitionsTest.open(temp, remote, definition,
                     new DocumentTransitionsTest.TestSigning(Integer.MAX_VALUE))) {
            value(fixture.writer().fetch());
            try (StoreIndex<DocumentEntry> index = value(StoreIndex.open(fixture.writer(),
                         Map.of(DocumentTransitionsTest.collection(definition.kind()), DocumentIndex.contributor(definition))))) {
                return Arrays.stream(instants).map(at -> DueSearch.due(definition, index, fixture.bareClone(), at))
                        .toList();
            }
        }
    }

    private static StoreResult<List<DueSearch.Due>> listed(DocumentKey key, String state, Deadline deadline,
            Instant due) {
        return StoreResult.ok(List.of(new DueSearch.Due(key, state, deadline, due)));
    }

    private static StoreResult<List<DueSearch.Due>> none() {
        return StoreResult.ok(List.of());
    }

    @Test
    @DisplayName("GDR-FORMS-6: within P14D is due exactly 14 days after entering review, not 1 ms before, still 1 ms after")
    void withinAtItsBoundary(@Remote LocalRemote remote) {
        var key = document();
        history(remote, key, version("draft", T.minus(Duration.ofDays(1))), version("review", T));
        var dueAt = T.plus(Duration.ofDays(14));

        var results = dueAt(remote, dueAt, dueAt.minusMillis(1), dueAt.plusMillis(1));

        assertAll(
                () -> assertEquals(listed(key, "review", within(), dueAt), results.getFirst(), "exactly at"),
                () -> assertEquals(none(), results.get(1), "one millisecond before"),
                () -> assertEquals(listed(key, "review", within(), dueAt), results.get(2), "one millisecond after"));
    }

    @Test
    @DisplayName("GDR-FORMS-6: a review-interval P1Y is due at its first occurrence, not 1 ms before, and at its second")
    void reviewIntervalAtItsOccurrences(@Remote LocalRemote remote) {
        var key = document();
        history(remote, key, version("review", T.minus(Duration.ofDays(1))), version("approved", T));
        var first = Instant.parse("2027-03-10T08:30:00Z");
        var second = Instant.parse("2028-03-10T08:30:00Z");

        var results = dueAt(remote, first, first.minusMillis(1), first.plusMillis(1), second,
                second.minusMillis(1), second.plusMillis(1));

        assertAll(
                () -> assertEquals(listed(key, "approved", interval(), first), results.getFirst(),
                        "exactly at the first occurrence"),
                () -> assertEquals(none(), results.get(1), "one millisecond before the first occurrence"),
                () -> assertEquals(listed(key, "approved", interval(), first), results.get(2),
                        "one millisecond after the first occurrence"),
                () -> assertEquals(listed(key, "approved", interval(), second), results.get(3),
                        "exactly at the second occurrence, due at it"),
                () -> assertEquals(listed(key, "approved", interval(), first), results.get(4),
                        "one millisecond before the second occurrence, the first is the latest"),
                () -> assertEquals(listed(key, "approved", interval(), second), results.get(5),
                        "one millisecond after the second occurrence"));
    }

    @Test
    @DisplayName("GDR-FORMS-6: a review-interval P1D near the end of the range is due at its latest occurrence that exists")
    void reviewIntervalNearTheEndOfTheRange() {
        var daily = new Deadline.ReviewInterval(Period.ofDays(1));
        // a multiple of a Period is an int, so the latest occurrence that exists is entered + Integer.MAX_VALUE days
        var latest = T.plus(Duration.ofDays(Integer.MAX_VALUE));
        var beyondTheLatest = Instant.parse("+6000000-01-01T00:00:00Z");
        var occurrence = T.plus(Duration.ofDays(1_800_000_000L));

        assertAll(
                () -> assertEquals(Optional.of(latest), Deadlines.dueInstant(daily, T, Map.of(), Instant.MAX),
                        "at Instant.MAX, the latest occurrence that exists"),
                () -> assertEquals(Optional.of(latest), Deadlines.dueInstant(daily, T, Map.of(), beyondTheLatest),
                        "beyond the year 5.9 million, the latest occurrence that exists"),
                () -> assertEquals(Optional.of(occurrence), Deadlines.dueInstant(daily, T, Map.of(), occurrence),
                        "exactly at an occurrence whose bisection passes the range of int"),
                () -> assertEquals(Optional.of(occurrence.minus(Duration.ofDays(1))),
                        Deadlines.dueInstant(daily, T, Map.of(), occurrence.minusMillis(1)),
                        "one millisecond before it, the occurrence before"));
    }

    @Test
    @DisplayName("GDR-FORMS-6: at Instant.MAX a review-interval P1Y is listed at its latest occurrence over the index")
    void reviewIntervalAtInstantMax(@Remote LocalRemote remote) {
        var key = document();
        history(remote, key, version("review", T.minus(Duration.ofDays(1))), version("approved", T));
        // the latest year an OffsetDateTime holds is 999,999,999
        var latest = Instant.parse("+999999999-03-10T08:30:00Z");

        var results = dueAt(remote, Instant.MAX);

        assertEquals(listed(key, "approved", interval(), latest), results.getFirst(),
                "the due deadline is listed, not dropped");
    }

    @Test
    @DisplayName("GDR-FORMS-6: a field rule is due at the start of its date in UTC, not 1 ms before, still 1 ms after")
    void fieldAtItsBoundary(@Remote LocalRemote remote) {
        var key = document();
        Map<String, @Nullable Object> approved = new LinkedHashMap<>();
        approved.put("title", "Title");
        approved.put("owner", "owner");
        approved.put(REVIEW_BY, REVIEW_DATE);
        history(remote, key, version("review", T.minus(Duration.ofDays(1))), new Version(fields(approved), "approved", T));

        var results = dueAt(remote, REVIEW_DUE, REVIEW_DUE.minusMillis(1), REVIEW_DUE.plusMillis(1));

        assertAll(
                () -> assertEquals(listed(key, "approved", field(), REVIEW_DUE), results.getFirst(), "exactly at"),
                () -> assertEquals(none(), results.get(1), "one millisecond before"),
                () -> assertEquals(listed(key, "approved", field(), REVIEW_DUE), results.get(2),
                        "one millisecond after"));
    }

    @Test
    @DisplayName("GDR-FORMS-6: a state left and entered again later restarts within from the later entry")
    void reenteredStateRestartsWithin(@Remote LocalRemote remote) {
        var key = document();
        var reentered = T.plus(Duration.ofDays(10));
        history(remote, key, version("draft", T.minus(Duration.ofDays(1))), version("review", T),
                version("draft", T.plus(Duration.ofDays(3))), version("review", reentered));
        var firstDue = T.plus(Duration.ofDays(14));
        var dueAt = reentered.plus(Duration.ofDays(14));

        var results = dueAt(remote, firstDue, dueAt.minusMillis(1), dueAt);

        assertAll(
                () -> assertEquals(none(), results.getFirst(), "not due 14 days after the first entry"),
                () -> assertEquals(none(), results.get(1), "not due one millisecond before 14 days after re-entry"),
                () -> assertEquals(listed(key, "review", within(), dueAt), results.get(2),
                        "due 14 days after re-entry"));
    }

    @Test
    @DisplayName("GDR-FORMS-6: a self-loop save that keeps the state keeps the instant the state was entered")
    void selfLoopSaveKeepsTheEnteringInstant(@Remote LocalRemote remote) {
        var key = document();
        Map<String, @Nullable Object> changed = new LinkedHashMap<>();
        changed.put("title", "Changed");
        changed.put("owner", "owner");
        history(remote, key, version("draft", T.minus(Duration.ofDays(1))), version("review", T),
                new Version(fields(changed), "review", T.plus(Duration.ofDays(5))));
        var dueAt = T.plus(Duration.ofDays(14));

        var results = dueAt(remote, dueAt.minusMillis(1), dueAt, T.plus(Duration.ofDays(19)));

        assertAll(
                () -> assertEquals(none(), results.getFirst(), "one millisecond before 14 days after entering"),
                () -> assertEquals(listed(key, "review", within(), dueAt), results.get(1),
                        "due 14 days after entering, not after the later save"),
                () -> assertEquals(listed(key, "review", within(), dueAt), results.get(2),
                        "14 days after the later save, still due from entering"));
    }

    @Test
    @DisplayName("GDR-FORMS-6: due writes nothing to the clone, no reference moves or appears")
    void dueWritesNothing(@Remote LocalRemote remote) {
        var key = document();
        history(remote, key, version("draft", T.minus(Duration.ofDays(1))), version("review", T));
        var definition = definition();
        try (var fixture = DocumentTransitionsTest.open(temp, remote, definition,
                     new DocumentTransitionsTest.TestSigning(Integer.MAX_VALUE))) {
            value(fixture.writer().fetch());
            try (StoreIndex<DocumentEntry> index = value(StoreIndex.open(fixture.writer(),
                         Map.of(DocumentTransitionsTest.collection(definition.kind()), DocumentIndex.contributor(definition))))) {
                var before = refs(fixture.bareClone());
                var remoteBefore = refs(remote.repository());

                var due = DueSearch.due(definition, index, fixture.bareClone(), T.plus(Duration.ofDays(14)));

                assertAll(
                        () -> assertEquals(listed(key, "review", within(), T.plus(Duration.ofDays(14))), due,
                                "the deadline is listed"),
                        () -> assertEquals(before, refs(fixture.bareClone()), "the references of the clone unchanged"),
                        () -> assertEquals(remoteBefore, refs(remote.repository()), "the remote unchanged"));
            }
        }
    }
}
