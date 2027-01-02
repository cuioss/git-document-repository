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

import static de.cuioss.git.document.forms.DocumentTransitionsTest.COLLECTION;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.bytes;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.value;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.util.stream.Stream;


import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.store.DocumentCollection;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.IndexContributor;
import de.cuioss.git.document.store.StoreIndex;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.TagCatalog;
import de.cuioss.git.document.store.TagCriteria;
import de.cuioss.git.document.store.Ulid;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import org.eclipse.jgit.dircache.DirCache;
import org.eclipse.jgit.dircache.DirCacheEntry;
import org.eclipse.jgit.internal.storage.dfs.DfsRepositoryDescription;
import org.eclipse.jgit.internal.storage.dfs.InMemoryRepository;
import org.eclipse.jgit.lib.CommitBuilder;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.RefUpdate;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevWalk;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The document search of GDR-FORMS-11 over a real {@link StoreIndex} of a {@code git-testing} local remote and the
 * catalogs of {@link TestCatalogs}: one {@code find} answers every document of a kind in a state tagged
 * {@code catalogs/company/gip}, and one combines tags with a due deadline and an open stage; the matches come in key order,
 * and by earliest due instant then key for a due search, each with its library index entry; a malformed or unknown
 * criterion is {@code MALFORMED} naming its position and never its value; a stale index, a tag catalog that cannot be
 * read and a state history that cannot be read are {@code UNAVAILABLE}; one document that cannot be decoded fails the
 * whole search as {@code MALFORMED} naming its key. A document tagged through a save is searched in
 * {@link CatalogFieldCheckTest}. A document the current schema refuses stays searchable, and the documents that hold
 * personal data are found with the pointers of the fields (GDR-FORMS-21).
 * <p>
 * The schema, the workflow, the catalogs and the instants are literals, being the contract; the keys are generated
 * ULIDs.
 */
@DisplayName("Document search (GDR-FORMS-11)")
class DocumentSearchTest {

    /** The instant the documents of the tests entered {@code review}. */
    private static final Instant T = Instant.parse("2026-03-10T08:30:00Z");

    /** The schema of the item: a name field, the tag field {@code labels} and the split part {@code triage}. */
    private static final String SCHEMA = """
            {"$schema": "https://json-schema.org/draft/2020-12/schema", "type": "object",
             "properties": {"title": {"type": "string", "gdr-title": true}, "owner": {"type": "string"},
                            "labels": {"type": "array", "items": {"type": "string", "format": "gdr-tag"}},
                            "triage": {"type": "object", "gdr-split": true,
                                       "properties": {"relevant": {"type": "boolean"}}}}}
            """;

    /** {@code review} is due within 14 days; the stage {@code triage} is the part of the same name. */
    private static final String WORKFLOW = """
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

            state review
                link next save [noop] ()
                    mechanism save
                    do doc.perform
                        performed -> review
                link next close [noop] ()
                    mechanism save
                    do doc.perform
                        performed -> closed

            state closed terminal done success
            """;

    /** The deadlines and the stages of the first kind. */
    private static final String STAGES = """
            deadlines:
              - { state: review, within: P14D }
            stages:
              - { name: triage, part: triage }
            """;

    /** The schema of the second kind of the repository, without tag field and stage. */
    private static final String NOTE_SCHEMA = """
            {"$schema": "https://json-schema.org/draft/2020-12/schema", "type": "object",
             "properties": {"title": {"type": "string"}}}
            """;

    private static final String NOTE_WORKFLOW = """
            start open

            state open
                link next save [noop] ()
                    mechanism save
                    do doc.perform
                        performed -> open
                link next finish [noop] ()
                    mechanism save
                    do doc.perform
                        performed -> done

            state done terminal done success
            """;

    private static final String GIP = "catalogs/company/gip";

    private static final String ACME = "catalogs/company/acme";

    private static final String REVIEW = "review";

    @TempDir
    Path temp;

    /** A template of the title alone, so that a save needs no narrative. */
    private static DocumentTemplate template() {
        return Objects.requireNonNull(DocumentTemplate.parse("templates/plain.adoc.tpl", bytes("= {{title}}\n"))
                .value());
    }

    private static FormSchema schema() {
        return Objects.requireNonNull(FormSchema.parse("schemas/item.schema.json", bytes(SCHEMA)).value());
    }

    private static DocumentDefinition items() {
        return DocumentTransitionsTest.defined(
                new Kind("item", "register", COLLECTION, "schemas/item.schema.json", "templates/plain.adoc.tpl",
                        "workflows/approval.yaml", null),
                schema(), TestWorkflow.of(WORKFLOW, STAGES),
                template());
    }

    private static DocumentDefinition notes() {
        return DocumentTransitionsTest.defined(
                new Kind("note", "register", "annotations", "schemas/note.schema.json", "templates/plain.adoc.tpl",
                        "workflows/note.yaml", null),
                Objects.requireNonNull(FormSchema.parse("schemas/note.schema.json", bytes(NOTE_SCHEMA)).value()),
                TestWorkflow.of(NOTE_WORKFLOW),
                template());
    }

    private static DocumentKey item() {
        return new DocumentKey(DocumentTransitionsTest.collection(items().kind()), Ulid.next());
    }

    private static String directory(DocumentKey key) {
        return key.collection().name() + "/" + key.id() + "/";
    }

    /** The files of an item in a state with its tags; its stage {@code triage} completed or open. */
    private static Map<String, byte[]> files(DocumentKey key, String state, List<String> tags, boolean triaged) {
        var codec = new YamlDocumentCodec(schema());
        Map<String, @Nullable Object> data = new LinkedHashMap<>();
        data.put("title", "Item " + key.id());
        data.put("owner", "owner");
        data.put("labels", tags);
        Map<String, byte[]> files = TestWorkflow.stored(directory(key) + DocumentLayout.DOCUMENT_FILE,
                codec.encode(data), state);
        if (triaged) {
            Map<String, @Nullable Object> triage = new LinkedHashMap<>();
            triage.put("relevant", true);
            triage.put("gdr", Map.of(Stages.COMPLETION, Map.of("at", "2026-03-11T09:00:00Z", "by", "p-7f3a2c")));
            files.put(directory(key) + "parts/triage.yaml", codec.part("triage").encode(triage));
        }
        return files;
    }

    /** Writes an item onto its working branch on the remote, committed at an instant, and returns its key. */
    private static DocumentKey seeded(LocalRemote remote, ObjectId main, String state, List<String> tags,
            boolean triaged, Instant at) {
        var key = item();
        DeadlineBoundariesTest.commitAt(remote.repository(), StoreReferences.target(key),
                files(key, state, tags, triaged), at, main);
        return key;
    }

    private static DocumentKey seeded(LocalRemote remote, ObjectId main, String state, String... tags) {
        return seeded(remote, main, state, List.of(tags), false, T);
    }

    /** The search of the items over a fresh writer on the remote, its index and the catalogs. */
    private record Search(DocumentTransitionsTest.Fixture fixture, StoreIndex<DocumentEntry> index,
    DocumentIndex documents) implements AutoCloseable {

        StoreResult<List<DocumentIndex.Hit>> find(DocumentQuery query) {
            return documents.find(query);
        }

        List<DocumentKey> keys(DocumentQuery query) {
            return value(find(query)).stream().map(DocumentIndex.Hit::key).toList();
        }

        @Override
        public void close() {
            index.close();
            fixture.close();
        }
    }

    private Search open(LocalRemote remote, CatalogResolver catalogs) {
        return open(remote, catalogs, List.of(items()), Function.identity());
    }

    private Search open(LocalRemote remote, CatalogResolver catalogs,
            List<DocumentDefinition> definitions,
            Function<IndexContributor<DocumentEntry>, IndexContributor<DocumentEntry>> wrap) {
        var fixture = DocumentTransitionsTest.open(temp, remote, definitions.getFirst(),
                new DocumentTransitionsTest.TestSigning(Integer.MAX_VALUE));
        value(fixture.writer().fetch());
        Map<DocumentCollection, IndexContributor<DocumentEntry>> contributors = new LinkedHashMap<>();
        DocumentIndex.contributors(definitions)
                .forEach((collection, contributor) -> contributors.put(collection, wrap.apply(contributor)));
        StoreIndex<DocumentEntry> index = value(StoreIndex.open(fixture.writer(), contributors));
        return new Search(fixture, index, new DocumentIndex(definitions, index, fixture.bareClone(), catalogs));
    }

    private static List<DocumentKey> sorted(DocumentKey... keys) {
        return Stream.of(keys).sorted(Comparator.comparing((DocumentKey key) -> key.collection().name())
                .thenComparing(DocumentKey::id)).toList();
    }

    private static DocumentQuery tagged(String... tags) {
        return DocumentQuery.all().withTags(TagCriteria.allOf(tags));
    }

    @Test
    @DisplayName("GDR-FORMS-11: one find answers every document of a kind in a state tagged catalogs/company/gip, in key order")
    void kindStateAndTag(@Remote LocalRemote remote) {
        var main = DocumentTransitionsTest.seedMain(remote);
        var first = seeded(remote, main, REVIEW, GIP);
        var second = seeded(remote, main, REVIEW, GIP, "catalogs/priority/high");
        seeded(remote, main, REVIEW, ACME);
        seeded(remote, main, "draft", GIP);
        seeded(remote, main, REVIEW);
        try (var search = open(remote, new TestCatalogs())) {

            var found = search.find(DocumentQuery.kind("item").withState(REVIEW).withTags(TagCriteria.allOf(GIP)));

            var hits = value(found);
            var expected = sorted(first, second);
            assertAll(
                    () -> assertEquals(expected, hits.stream().map(DocumentIndex.Hit::key).toList(),
                            "the two documents in review tagged catalogs/company/gip, by key"),
                    () -> assertEquals(List.of(REVIEW, REVIEW), hits.stream().map(hit -> hit.entry().state()).toList(),
                            "each match carries its entry: the state"),
                    () -> assertEquals(expected.stream().map(key -> "Item " + key.id()).toList(),
                            hits.stream().map(hit -> hit.entry().name()).toList(), "the name"),
                    () -> assertTrue(hits.stream().allMatch(hit -> Objects.requireNonNull(hit.entry().tags())
                            .contains(GIP)), "the tags"),
                    () -> assertTrue(hits.stream().allMatch(hit -> hit.due().isEmpty()),
                            "no due deadlines without the criterion"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-11: one find combines tags with a due deadline and an open stage")
    void tagsDueDeadlineAndOpenStage(@Remote LocalRemote remote) {
        var main = DocumentTransitionsTest.seedMain(remote);
        // the document that is due last is created first, so the order by due instant is not the key order
        var later = seeded(remote, main, REVIEW, List.of(GIP), false, T.plus(Duration.ofDays(10)));
        var dueAndOpen = seeded(remote, main, REVIEW, List.of(GIP), false, T);
        var triaged = seeded(remote, main, REVIEW, List.of(GIP), true, T);
        seeded(remote, main, REVIEW, List.of(ACME), false, T);
        seeded(remote, main, "closed", List.of(GIP), false, T);
        var in14Days = T.plus(Duration.ofDays(14));
        var in30Days = T.plus(Duration.ofDays(30));
        var deadline = items().stages().deadlines().getFirst();
        try (var search = open(remote, new TestCatalogs())) {

            var combined = value(search.find(tagged(GIP).withDueAtOrBefore(in14Days).withOpenStages("triage")));
            var before = search.keys(tagged(GIP).withDueAtOrBefore(in14Days.minusMillis(1)).withOpenStages("triage"));
            var open = search.keys(tagged(GIP).withState(REVIEW).withOpenStages("triage"));
            var due = value(search.find(tagged(GIP).withDueAtOrBefore(in30Days)));

            List<DocumentKey> byDue = new ArrayList<>(sorted(dueAndOpen, triaged));
            byDue.add(later);
            assertAll(
                    () -> assertEquals(List.of(dueAndOpen), combined.stream().map(DocumentIndex.Hit::key).toList(),
                            "tagged, due and its stage open: one document"),
                    () -> assertEquals(List.of(new DocumentIndex.Due(deadline, in14Days)),
                            combined.getFirst().due(), "the match names its due deadline and the due instant"),
                    () -> assertEquals(StageStatus.OPEN, combined.getFirst().entry().stages().get("triage"),
                            "and carries the status of its stages"),
                    () -> assertEquals(List.of(), before, "not due one millisecond before"),
                    () -> assertEquals(sorted(dueAndOpen, later), open, "the open stage alone, in key order"),
                    () -> assertEquals(later, sorted(later, dueAndOpen, triaged).getFirst(),
                            "the key of the document due last is the first in key order"),
                    () -> assertEquals(byDue, due.stream().map(DocumentIndex.Hit::key).toList(),
                            "a due search is ordered by the earliest due instant, then by key"),
                    () -> assertEquals(in14Days.plus(Duration.ofDays(10)), due.getLast().due().getFirst().due(),
                            "the later one is due ten days later"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-11: anyOf and noneOf select by the tags of a document, no criterion selects every document")
    void anyAndNone(@Remote LocalRemote remote) {
        var main = DocumentTransitionsTest.seedMain(remote);
        var gip = seeded(remote, main, REVIEW, GIP);
        var acme = seeded(remote, main, REVIEW, ACME);
        var both = seeded(remote, main, "draft", GIP, ACME);
        var untagged = seeded(remote, main, "draft");
        try (var search = open(remote, new TestCatalogs())) {

            var any = search.keys(DocumentQuery.all().withTags(TagCriteria.anyOf(GIP, ACME)));
            var none = search.keys(DocumentQuery.all().withTags(TagCriteria.noneOf(GIP)));
            var all = search.keys(DocumentQuery.all());
            var allOf = search.keys(tagged(GIP, ACME));

            assertAll(
                    () -> assertEquals(sorted(gip, acme, both), any, "one of the tags"),
                    () -> assertEquals(sorted(acme, untagged), none, "not the tag"),
                    () -> assertEquals(sorted(gip, acme, both, untagged), all, "every document"),
                    () -> assertEquals(List.of(both), allOf, "every tag"));
        }
    }

    static Stream<Arguments> refusedCriteria() {
        return Stream.of(
                Arguments.of("a kind the search was not built for", DocumentQuery.kind("invoice"),
                        DocumentIndex.UNKNOWN_KIND, "invoice"),
                Arguments.of("a state no searched kind has", DocumentQuery.all().withState("archived"),
                        DocumentIndex.UNKNOWN_STATE, "archived"),
                Arguments.of("a stage no searched kind declares", DocumentQuery.all().withOpenStages("signoff"),
                        DocumentIndex.UNKNOWN_STAGE, "signoff"),
                Arguments.of("a tag that is no reference", tagged(GIP, "urgent!"),
                        "tags.allOf[1]: " + DocumentIndex.NOT_A_REFERENCE, "urgent!"),
                Arguments.of("a tag of a catalog that does not apply to documents",
                        DocumentQuery.all().withTags(TagCriteria.anyOf("catalogs/skill/java")),
                        "tags.anyOf[0]: " + DocumentIndex.NOT_FOR_DOCUMENTS, "catalogs/skill/java"),
                Arguments.of("an entry of a catalog that is no tag catalog",
                        DocumentQuery.all().withTags(TagCriteria.noneOf("catalogs/team/payments")),
                        "tags.noneOf[0]: " + DocumentIndex.NOT_FOR_DOCUMENTS, "catalogs/team/payments"),
                Arguments.of("an unknown tag", DocumentQuery.all().withTags(TagCriteria.allOf(GIP).andAnyOf(ACME,
                        "catalogs/company/nobody")), "tags.anyOf[1]: " + DocumentIndex.UNKNOWN_TAG, "catalogs/company/nobody"));
    }

    @ParameterizedTest(name = "GDR-FORMS-11: {0} is MALFORMED naming its position, never an empty list")
    @MethodSource("refusedCriteria")
    void criterionRefused(String what, DocumentQuery query, String detail, String value, @Remote LocalRemote remote) {
        var main = DocumentTransitionsTest.seedMain(remote);
        seeded(remote, main, REVIEW, GIP);
        try (var search = open(remote, new TestCatalogs())) {

            var result = search.find(query);

            assertAll(
                    () -> assertEquals(StoreOutcome.MALFORMED, result.outcome(), what + ": a result, no exception"),
                    () -> assertNull(result.value(), "no list"),
                    () -> assertEquals(detail, result.detail(), "the position and the rule"),
                    () -> assertFalse(String.valueOf(result.detail()).contains(value), "never the value"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-11: a tag catalog that cannot be read is UNAVAILABLE, never an empty list")
    void unreadableCatalog(@Remote LocalRemote remote) {
        var main = DocumentTransitionsTest.seedMain(remote);
        seeded(remote, main, REVIEW, GIP);
        var catalogs = new TestCatalogs();
        try (var search = open(remote, catalogs)) {
            catalogs.fail(StoreOutcome.MALFORMED);

            var result = search.find(tagged(GIP));

            assertAll(
                    () -> assertEquals(StoreOutcome.UNAVAILABLE, result.outcome(), "the source of the answer is gone"),
                    () -> assertEquals("tags.allOf[0]: " + DocumentIndex.CATALOG_UNREADABLE, result.detail(),
                            "the position and the rule"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-11: a tag of a query is resolved once, so one answer decides both of its rules")
    void tagResolvedOnce(@Remote LocalRemote remote) {
        var main = DocumentTransitionsTest.seedMain(remote);
        var present = seeded(remote, main, REVIEW, GIP);
        var calls = new AtomicInteger();
        var catalogs = new TestCatalogs() {
            @Override
            public StoreResult<Boolean> resolve(String catalog, String id) {
                // a catalog that cannot be read from the second resolution on
                return calls.incrementAndGet() > 1 ? StoreResult.of(StoreOutcome.UNAVAILABLE, "catalogs: unreadable")
                        : super.resolve(catalog, id);
            }
        };
        try (var search = open(remote, catalogs)) {

            var found = search.keys(tagged(GIP));

            assertAll(
                    () -> assertEquals(List.of(present), found, "the one answer says the tag is known"),
                    () -> assertEquals(1, calls.get(), "one resolution, read by both rules"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-11: a closed index is UNAVAILABLE: it no longer follows its clone")
    void closedIndex(@Remote LocalRemote remote) {
        var main = DocumentTransitionsTest.seedMain(remote);
        var present = seeded(remote, main, REVIEW, GIP);
        try (var search = open(remote, new TestCatalogs())) {
            var open = search.keys(DocumentQuery.all());
            search.index().close();

            var closed = search.find(DocumentQuery.all());

            assertAll(
                    () -> assertEquals(List.of(present), open, "an open index answers"),
                    () -> assertEquals(StoreResult.of(StoreOutcome.UNAVAILABLE, DocumentIndex.STALE), closed,
                            "a closed one may lag behind every later save"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-11: a stale index is UNAVAILABLE, and answers again once it is current")
    void staleIndex(@Remote LocalRemote remote) {
        var main = DocumentTransitionsTest.seedMain(remote);
        var present = seeded(remote, main, REVIEW, GIP);
        var failing = new AtomicBoolean();
        Function<IndexContributor<DocumentEntry>, IndexContributor<DocumentEntry>> wrap = contributor -> document -> {
            if (failing.get()) {
                throw new IllegalStateException("contributor fixture");
            }
            return contributor.contribute(document);
        };
        try (var search = open(remote, new TestCatalogs(), List.of(items()), wrap)) {
            var current = search.keys(DocumentQuery.all());
            failing.set(true);
            var added = seeded(remote, main, REVIEW, GIP);
            var writer = search.fixture().writer();
            assertThrows(IllegalStateException.class, writer::fetch, "the contributor throws for the new document");

            var stale = search.find(DocumentQuery.all());
            failing.set(false);
            DeadlineBoundariesTest.commitAt(remote.repository(), StoreReferences.target(added),
                    files(added, "closed", List.of(GIP), false), T.plusSeconds(60),
                    Objects.requireNonNull(DocumentTransitionsTest.tip(remote.repository(),
                            StoreReferences.target(added))));
            value(writer.fetch());
            var again = search.keys(DocumentQuery.all());

            assertAll(
                    () -> assertEquals(List.of(present), current, "a current index answers"),
                    () -> assertEquals(StoreResult.of(StoreOutcome.UNAVAILABLE, DocumentIndex.STALE), stale,
                            "a stale index answers nothing, not the list it still holds"),
                    () -> assertEquals(sorted(present, added), again, "current again"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-11: one document that cannot be decoded fails the whole search as MALFORMED, naming its key")
    void undecodableDocument(@Remote LocalRemote remote) {
        var main = DocumentTransitionsTest.seedMain(remote);
        seeded(remote, main, REVIEW, GIP);
        var undecodable = item();
        var title = "undecodable-title-" + undecodable.id();
        DocumentTransitionsTest.commit(remote.repository(), StoreReferences.target(undecodable),
                Map.of(directory(undecodable) + DocumentLayout.DOCUMENT_FILE,
                        bytes("title: " + title + "\nowner: [\n")), main);
        try (var search = open(remote, new TestCatalogs())) {

            var result = search.find(DocumentQuery.kind("item").withState(REVIEW));

            assertAll(
                    () -> assertEquals(StoreOutcome.MALFORMED, result.outcome(), "a result, no exception"),
                    () -> assertNull(result.value(), "no partial list, though the other document matches"),
                    () -> assertEquals("documents: " + COLLECTION + "/" + undecodable.id() + ": "
                            + DocumentIndex.UNDECODABLE, result.detail(), "the key and the problem"),
                    () -> assertFalse(String.valueOf(result.detail()).contains(title), "no value of the file"));
        }
    }

    /** Commits the files onto a reference as {@code commitAt} does, the one path with the given mode. */
    private static ObjectId commitWithMode(Repository repository, String ref, Map<String, byte[]> files, String path,
            FileMode mode, ObjectId parent) throws IOException {
        var regular = DeadlineBoundariesTest.commitAt(repository, ref, files, T, parent);
        try (ObjectInserter inserter = repository.newObjectInserter(); RevWalk walk = new RevWalk(repository)) {
            DirCache index = DirCache.newInCore();
            var builder = index.builder();
            builder.addTree(new byte[0], DirCacheEntry.STAGE_0, walk.getObjectReader(),
                    walk.parseCommit(regular).getTree());
            builder.finish();
            Objects.requireNonNull(index.getEntry(path), "the path is a file of the commit").setFileMode(mode);
            var ident = new PersonIdent("fixture", "", T, ZoneOffset.UTC);
            var commit = new CommitBuilder();
            commit.setTreeId(index.writeTree(inserter));
            commit.setParentId(parent);
            commit.setAuthor(ident);
            commit.setCommitter(ident);
            commit.setMessage("fixture");
            ObjectId id = inserter.insert(commit);
            inserter.flush();
            RefUpdate update = repository.updateRef(ref);
            update.setNewObjectId(id);
            update.setForceUpdate(true);
            assertNotEquals(RefUpdate.Result.LOCK_FAILURE, update.update(), "the fixture reference is written");
            return id;
        }
    }

    @Test
    @DisplayName("GDR-FORMS-11: a document whose document.yaml is a symbolic link cannot be read, and is found once repaired")
    void linkedDocumentFile(@Remote LocalRemote remote) throws Exception {
        var main = DocumentTransitionsTest.seedMain(remote);
        var key = item();
        var ref = StoreReferences.target(key);
        var whole = files(key, REVIEW, List.of(GIP), false);
        var tip = commitWithMode(remote.repository(), ref, whole, directory(key) + DocumentLayout.DOCUMENT_FILE,
                FileMode.SYMLINK, main);
        try (var search = open(remote, new TestCatalogs())) {
            var whileLinked = search.find(DocumentQuery.kind("item"));
            DeadlineBoundariesTest.commitAt(remote.repository(), ref, whole, T, tip);

            value(search.fixture().writer().fetch());

            var repaired = search.keys(DocumentQuery.kind("item"));
            assertAll(
                    () -> assertEquals(StoreResult.of(StoreOutcome.MALFORMED, "documents: " + COLLECTION + "/" + key.id()
                            + ": " + DocumentIndex.UNDECODABLE), whileLinked, "there, and not readable"),
                    () -> assertEquals(List.of(key), repaired, "the repaired document is found"));
        }
    }

    /**
     * Without the paths the index tells, a status that is a symbolic link reads as no status, so the document is
     * answered in the initial state, and one above 16 MiB leaves its whole branch unread. The link and the file that
     * repairs it have one blob id.
     */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @DisplayName("GDR-FORMS-11: a document whose status is a symbolic link or larger than 16 MiB cannot be read, and has its state once repaired")
    void statusThatIsNotHandedOver(boolean link, @Remote LocalRemote remote) throws Exception {
        var main = DocumentTransitionsTest.seedMain(remote);
        var key = item();
        var ref = StoreReferences.target(key);
        var status = DocumentStatus.path(directory(key) + DocumentLayout.DOCUMENT_FILE);
        var whole = files(key, REVIEW, List.of(GIP), false);
        Map<String, byte[]> broken = new LinkedHashMap<>(whole);
        if (!link) {
            broken.put(status, new byte[16 * 1024 * 1024 + 1]);
        }
        var tip = commitWithMode(remote.repository(), ref, broken, status,
                link ? FileMode.SYMLINK : FileMode.REGULAR_FILE, main);
        try (var search = open(remote, new TestCatalogs())) {
            var whileBroken = search.find(DocumentQuery.kind("item"));
            var initial = search.find(DocumentQuery.kind("item").withState("draft"));
            DeadlineBoundariesTest.commitAt(remote.repository(), ref, whole, T, tip);

            value(search.fixture().writer().fetch());

            var repaired = value(search.find(DocumentQuery.kind("item")));
            var detail = "documents: " + COLLECTION + "/" + key.id() + ": " + DocumentIndex.UNDECODABLE;
            assertAll(
                    () -> assertEquals(StoreResult.of(StoreOutcome.MALFORMED, detail), whileBroken,
                            "the document is there and cannot be read"),
                    () -> assertEquals(StoreResult.of(StoreOutcome.MALFORMED, detail), initial,
                            "and is not answered in the initial state"),
                    () -> assertEquals(List.of(key), repaired.stream().map(DocumentIndex.Hit::key).toList(),
                            "the repaired document is found"),
                    () -> assertEquals(REVIEW, repaired.getFirst().entry().state(), "with its state"));
        }
    }

    /** A file the entry of a document is not built from fails no search, whatever the index tells of it. */
    @ParameterizedTest
    @ValueSource(strings = {"README", "narrative/summary.adoc", "report.adoc"})
    @DisplayName("GDR-FORMS-11: a symbolic link beside the files of its data leaves a document found with its state")
    void linkBesideTheData(String beside, @Remote LocalRemote remote) throws Exception {
        var main = DocumentTransitionsTest.seedMain(remote);
        var key = item();
        var path = directory(key) + beside;
        Map<String, byte[]> files = new LinkedHashMap<>(files(key, REVIEW, List.of(GIP), false));
        files.put(path, bytes(DocumentLayout.DOCUMENT_FILE));
        commitWithMode(remote.repository(), StoreReferences.target(key), files, path, FileMode.SYMLINK, main);

        try (var search = open(remote, new TestCatalogs())) {
            var found = value(search.find(DocumentQuery.kind("item")));

            assertEquals(List.of(REVIEW), found.stream().map(hit -> hit.entry().state()).toList());
        }
    }

    /**
     * The schema of the item with fields marked as personal data (GDR-FORMS-21): the name field, the field
     * {@code name} of every item of {@code people}, behind a reference, and the values of the free-form map
     * {@code phones}. It allows no other property, and {@code status} is an enumeration.
     */
    private static final String MARKED_SCHEMA = """
            {"$schema": "https://json-schema.org/draft/2020-12/schema", "type": "object",
             "additionalProperties": false,
             "properties": {"title": {"type": "string", "gdr-title": true, "gdr-personal": true},
                            "status": {"enum": ["new", "known"]},
                            "labels": {"type": "array", "items": {"type": "string", "format": "gdr-tag"}},
                            "people": {"type": "array", "items": {"$ref": "#/$defs/person"}},
                            "phones": {"type": "object",
                                       "additionalProperties": {"type": "string", "gdr-personal": true}}},
             "$defs": {"person": {"type": "object",
                                  "properties": {"name": {"type": "string", "gdr-personal": true},
                                                 "team": {"type": "string"}}}}}
            """;

    private static DocumentDefinition markedItems() {
        return DocumentTransitionsTest.defined(
                new Kind("item", "register", COLLECTION, "schemas/item.schema.json", "templates/plain.adoc.tpl",
                        "workflows/note.yaml", null),
                Objects.requireNonNull(FormSchema.parse("schemas/item.schema.json", bytes(MARKED_SCHEMA)).value()),
                TestWorkflow.of(NOTE_WORKFLOW),
                template());
    }

    /** Writes the text of a document onto its working branch on the remote and returns its key. */
    private static DocumentKey written(LocalRemote remote, ObjectId main, String document) {
        var key = item();
        DocumentTransitionsTest.commit(remote.repository(), StoreReferences.target(key),
                Map.of(directory(key) + DocumentLayout.DOCUMENT_FILE, bytes(document)), main);
        return key;
    }

    static Stream<Arguments> noLongerMatching() {
        return Stream.of(
                Arguments.of("a value the enumeration no longer holds", "status: retired\n"),
                Arguments.of("a property the schema no longer allows", "reference: R-1\n"),
                Arguments.of("a value of another type", "phones: none\n"));
    }

    @ParameterizedTest(name = "GDR-FORMS-11, GDR-FORMS-21: a document with {0} is found by its tag and its marked field")
    @MethodSource("noLongerMatching")
    void documentThatNoLongerMatchesItsSchema(String what, String line, @Remote LocalRemote remote) {
        var main = DocumentTransitionsTest.seedMain(remote);
        var valid = written(remote, main, "labels: [catalogs/company/gip]\nstatus: new\n");
        var mismatched = written(remote, main, line + "labels: [catalogs/company/acme]\npeople:\n  - name: Someone\n");
        try (var search = open(remote, new TestCatalogs(), List.of(markedItems()), Function.identity())) {

            var byItsTag = search.keys(tagged(ACME));
            var byAnotherTag = search.keys(tagged(GIP));
            var byMark = search.keys(DocumentQuery.all().withPersonalData());

            assertAll(what,
                    () -> assertFalse(new SchemaValidator().validate(markedItems().schema(),
                            value(new YamlDocumentCodec(markedItems().schema()).decode(bytes(line))))
                            instanceof ValidationResult.Valid, "the schema refuses the data"),
                    () -> assertEquals(List.of(mismatched), byItsTag, "found by the tag it holds"),
                    () -> assertEquals(List.of(valid), byAnotherTag, "ends no search it does not match"),
                    () -> assertEquals(List.of(mismatched), byMark, "found by the field that holds personal data"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-21: the search answers the documents that hold a value in a marked field, each with the"
            + " pointers of those fields, and combines with the other criteria")
    void personalData(@Remote LocalRemote remote) {
        var main = DocumentTransitionsTest.seedMain(remote);
        var named = written(remote, main, "title: A person\nlabels: [catalogs/company/gip]\n");
        var listed = written(remote, main,
                "people:\n  - team: audit\n  - name: Someone\n  - name: ''\nphones:\n  Someone Else: '1'\n");
        written(remote, main, "labels: [catalogs/company/gip]\npeople:\n  - team: audit\n");
        written(remote, main, "title: ''\npeople: []\nphones: {}\n");
        try (var search = open(remote, new TestCatalogs(), List.of(markedItems()), Function.identity())) {

            var hits = value(search.find(DocumentQuery.all().withPersonalData()));
            var tagged = search.keys(tagged(GIP).withPersonalData());
            var inState = search.keys(DocumentQuery.kind("item").withState("done").withPersonalData());

            Map<DocumentKey, List<String>> fields = new LinkedHashMap<>();
            hits.forEach(hit -> fields.put(hit.key(), hit.entry().personalFields()));
            assertAll(
                    () -> assertEquals(Map.of(named, List.of("/title"), listed, List.of("/people/1/name", "/phones")),
                            fields, "the marked fields with a value; a key of the free-form map is not named"),
                    () -> assertEquals(List.of(named), tagged, "together with a tag"),
                    () -> assertEquals(List.of(), inState, "together with a state"),
                    () -> assertTrue(hits.stream().allMatch(hit -> hit.entry().name() == null),
                            "a marked name is in no entry"),
                    () -> assertFalse(hits.toString().contains("/people"), "the text form names no field"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-21: an application clears the found fields with an ordinary save; the search answers the"
            + " document no more, its output is regenerated, and the history keeps the earlier value")
    void clearedField(@Remote LocalRemote remote) {
        var key = written(remote, DocumentTransitionsTest.seedMain(remote),
                "title: A person\nstatus: known\nphones:\n  Home: '1'\n");
        var target = StoreReferences.target(key);
        var before = Objects.requireNonNull(DocumentTransitionsTest.tip(remote.repository(), target));
        try (var search = open(remote, new TestCatalogs(), List.of(markedItems()), Function.identity())) {
            var found = value(search.find(DocumentQuery.all().withPersonalData())).getFirst();

            var cleared = bytes("status: known\n");
            var saved = search.fixture().perform(TestPersons.caller("p-author"), DocumentTransitionsTest.ATTESTATION,
                    key, "finish", List.of(new GitTreeEdit.Put(directory(key) + DocumentLayout.DOCUMENT_FILE, cleared)));

            var after = search.keys(DocumentQuery.all().withPersonalData());
            var files = DocumentTransitionsTest.files(remote.repository(), target);
            assertAll(
                    () -> assertEquals(List.of("/title", "/phones"), found.entry().personalFields(), "found"),
                    () -> assertEquals(FormsOutcome.OK, saved.outcome(), () -> "saved: " + saved.detail()),
                    () -> assertEquals(List.of(), after, "no document holds a marked value any more"),
                    () -> assertTrue(files.values().stream().noneMatch(text -> text.contains("A person")),
                            "neither the data nor the generated output"),
                    () -> assertTrue(new String(new CloneReader(search.fixture().bareClone()).readAt(before.name(),
                            directory(key) + DocumentLayout.DOCUMENT_FILE).orElseThrow(), StandardCharsets.UTF_8)
                            .contains("A person"), "the earlier commit keeps the value"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-21: a save that empties the value of a key the schema does not declare leaves the key,"
            + " so the search answers the document until the key is removed, and never names the key")
    void emptiedValueOfAnUndeclaredKey(@Remote LocalRemote remote) {
        var key = written(remote, DocumentTransitionsTest.seedMain(remote),
                "status: known\nphones:\n  Jane Example: '1'\n");
        var path = directory(key) + DocumentLayout.DOCUMENT_FILE;
        var author = TestPersons.caller("p-author");
        try (var search = open(remote, new TestCatalogs(), List.of(markedItems()), Function.identity())) {

            var emptied = search.fixture().perform(author, DocumentTransitionsTest.ATTESTATION, key, "finish",
                    List.of(new GitTreeEdit.Put(path, bytes("status: known\nphones:\n  Jane Example: ''\n"))));
            var afterEmptying = value(search.find(DocumentQuery.all().withPersonalData()));

            assertAll(
                    () -> assertEquals(FormsOutcome.OK, emptied.outcome(), () -> "saved: " + emptied.detail()),
                    () -> assertEquals(List.of(key), afterEmptying.stream().map(DocumentIndex.Hit::key).toList(),
                            "the document still holds the name, as a key"),
                    () -> assertEquals(List.of("/phones"), afterEmptying.getFirst().entry().personalFields(),
                            "the object that holds the key"),
                    () -> assertFalse(afterEmptying.toString().contains("Jane"), "the key is never named"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-21: over kinds that mark nothing the search is MALFORMED, since an empty list would say that"
            + " no document holds personal data")
    void personalDataNowhereMarked(@Remote LocalRemote remote) {
        var main = DocumentTransitionsTest.seedMain(remote);
        var marked = written(remote, main, "title: A person\n");
        try (var search = open(remote, new TestCatalogs(), List.of(markedItems(), notes()), Function.identity())) {

            var ofTheUnmarkedKind = search.find(DocumentQuery.kind("note").withPersonalData());
            var ofBoth = search.keys(DocumentQuery.all().withPersonalData());

            assertAll(
                    () -> assertEquals(StoreResult.of(StoreOutcome.MALFORMED, DocumentIndex.NOTHING_MARKED),
                            ofTheUnmarkedKind, "refused, naming the criterion"),
                    () -> assertEquals(List.of(marked), ofBoth, "a kind that marks a field is searched"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-21: a document that cannot be decoded fails the search for personal data, naming its key")
    void personalDataWithUndecodableDocument(@Remote LocalRemote remote) {
        var main = DocumentTransitionsTest.seedMain(remote);
        written(remote, main, "title: A person\n");
        var undecodable = written(remote, main, "title: [\n");
        try (var search = open(remote, new TestCatalogs(), List.of(markedItems()), Function.identity())) {

            var result = search.find(DocumentQuery.all().withPersonalData());

            assertEquals(StoreResult.of(StoreOutcome.MALFORMED, "documents: " + COLLECTION + "/" + undecodable.id()
                    + ": " + DocumentIndex.UNDECODABLE), result, "no document is left out silently");
        }
    }

    @Test
    @DisplayName("GDR-FORMS-11: a state history that cannot be read is UNAVAILABLE, never the Git outcome")
    void unreadableHistory(@Remote LocalRemote remote) {
        var main = DocumentTransitionsTest.seedMain(remote);
        var key = seeded(remote, main, REVIEW, GIP);
        var at = T.plus(Duration.ofDays(14));
        try (var search = open(remote, new TestCatalogs());
             Repository empty = new InMemoryRepository(new DfsRepositoryDescription("empty"))) {
            var elsewhere = new DocumentIndex(List.of(items()), search.index(), empty, new TestCatalogs());

            var result = elsewhere.find(DocumentQuery.all().withDueAtOrBefore(at));
            var readable = search.keys(DocumentQuery.all().withDueAtOrBefore(at));

            assertAll(
                    () -> assertEquals(StoreResult.of(StoreOutcome.UNAVAILABLE, "documents: " + COLLECTION + "/"
                                    + key.id() + ": " + DocumentIndex.HISTORY_UNREADABLE), result,
                            "the clone does not hold the indexed commit"),
                    () -> assertEquals(List.of(key), readable, "over the clone of the index it is due"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-11: an earlier version that cannot be decoded neither ends nor dates the run of the state")
    void undecodableEarlierVersion(@Remote LocalRemote remote) {
        var main = DocumentTransitionsTest.seedMain(remote);
        var within = item();
        var before = item();
        var last = commitAll(remote, within, main, files(within, REVIEW, List.of(GIP), false), broken(within),
                files(within, REVIEW, List.of(GIP), false));
        commitAll(remote, before, main, broken(before), files(before, REVIEW, List.of(GIP), false));
        var firstDue = T.plus(Duration.ofDays(14));
        try (var search = open(remote, new TestCatalogs())) {

            var due = value(search.find(DocumentQuery.all().withDueAtOrBefore(firstDue.plus(Duration.ofDays(2)))));
            DeadlineBoundariesTest.commitAt(remote.repository(), StoreReferences.target(within), broken(within),
                    T.plus(Duration.ofDays(3)), last);
            value(search.fixture().writer().fetch());
            var current = search.find(DocumentQuery.all().withDueAtOrBefore(firstDue));

            assertAll(
                    () -> assertEquals(List.of(within, before), due.stream().map(DocumentIndex.Hit::key).toList(),
                            "both are due, by the instant each entered the state"),
                    () -> assertEquals(List.of(firstDue, firstDue.plus(Duration.ofDays(1))),
                            due.stream().map(hit -> hit.due().getFirst().due()).toList(),
                            "from the first version in the state, which a broken one before it does not date"),
                    () -> assertEquals(StoreResult.of(StoreOutcome.MALFORMED, "documents: " + COLLECTION + "/"
                                    + within.id() + ": " + DocumentIndex.UNDECODABLE), current,
                            "a current file that cannot be decoded fails the search"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-11: an index a refresh replaced while the search asked is not known to be current")
    void refreshWhileAsking(@Remote LocalRemote remote) {
        var main = DocumentTransitionsTest.seedMain(remote);
        var key = seeded(remote, main, REVIEW, GIP);
        var added = item();
        var collections = Set.of(key.collection());
        try (var search = open(remote, new TestCatalogs())) {
            var index = search.index();

            var known = DocumentIndex.current(index::view, index::isStale, collections);
            var replaced = DocumentIndex.current(index::view, () -> {
                commitAll(remote, added, main, files(added, REVIEW, List.of(GIP), false));
                value(search.fixture().writer().fetch());
                return index.isStale();
            }, collections);
            var stale = DocumentIndex.current(index::view, () -> true, collections);
            var answers = List.of(false, true).iterator();
            var staleAfterwards = DocumentIndex.current(index::view, answers::next, collections);

            assertAll(
                    () -> assertEquals(Set.of(StoreReferences.MAIN, StoreReferences.target(key)),
                            known.orElseThrow().sources(), "current: the index as published"),
                    () -> assertFalse(index.isStale(), "the refresh published every source"),
                    () -> assertEquals(Optional.empty(), replaced, "read before the refresh the answer speaks for"),
                    () -> assertEquals(Optional.empty(), stale, "a stale index"),
                    () -> assertEquals(Optional.empty(), staleAfterwards, "stale once the index is read again"));
        }
    }

    private static Map<String, byte[]> broken(DocumentKey key) {
        String document = directory(key) + DocumentLayout.DOCUMENT_FILE;
        return Map.of(document, bytes("title: a\n"), TestWorkflow.statusPath(document), bytes("state: [\n"));
    }

    /** Commits the versions of a document onto its working branch, the first at {@link #T} and one a day after. */
    @SafeVarargs
    private static ObjectId commitAll(LocalRemote remote, DocumentKey key, ObjectId main,
            Map<String, byte[]>... versions) {
        ObjectId tip = main;
        for (int day = 0; day < versions.length; day++) {
            tip = DeadlineBoundariesTest.commitAt(remote.repository(), StoreReferences.target(key), versions[day],
                    T.plus(Duration.ofDays(day)), tip);
        }
        return tip;
    }

    @Test
    @DisplayName("GDR-FORMS-11: a refresh that leaves a document behind during a search does not reach its answer")
    void refreshDuringTheSearch(@Remote LocalRemote remote) {
        var main = DocumentTransitionsTest.seedMain(remote);
        var first = item();
        var second = item();
        var firstTip = commitAll(remote, first, main, files(first, REVIEW, List.of(GIP), false));
        var secondTip = commitAll(remote, second, main, files(second, REVIEW, List.of(GIP), false));
        var during = new AtomicReference<Runnable>(() -> {
            // nothing happens during the resolution yet
        });
        var known = new TestCatalogs();
        var catalogs = new CatalogResolver() {

            @Override
            public StoreResult<Boolean> resolve(String catalog, String id) {
                during.getAndSet(() -> {
                    // the branches move once
                }).run();
                return known.resolve(catalog, id);
            }

            @Override
            public Optional<TagCatalog> tagCatalog(String catalog) {
                return known.tagCatalog(catalog);
            }
        };
        var failing = new AtomicBoolean();
        Function<IndexContributor<DocumentEntry>, IndexContributor<DocumentEntry>> wrap = contributor -> document -> {
            if (failing.get() && document.key().equals(second)) {
                throw new IllegalStateException("the contributor fails for the document");
            }
            return contributor.contribute(document);
        };
        try (var search = open(remote, catalogs, List.of(items()), wrap)) {
            during.set(() -> {
                DeadlineBoundariesTest.commitAt(remote.repository(), StoreReferences.target(first),
                        files(first, "closed", List.of(ACME), false), T.plusSeconds(60), firstTip);
                // a document whose contributor fails keeps its previous entry, and the index is stale
                DeadlineBoundariesTest.commitAt(remote.repository(), StoreReferences.target(second),
                        files(second, "closed", List.of(ACME), false), T.plusSeconds(60), secondTip);
                failing.set(true);
                var writer = search.fixture().writer();
                assertThrows(IllegalStateException.class, writer::fetch, "the refresh ends at the document");
            });

            var found = search.find(tagged(GIP));
            var after = search.find(tagged(GIP));

            assertAll(
                    () -> assertTrue(search.index().isStale(), "the refresh left a document behind"),
                    () -> assertEquals(sorted(first, second), value(found).stream().map(DocumentIndex.Hit::key).toList(),
                            "the index that was current when the search asked, not one source new and one old"),
                    () -> assertEquals(StoreResult.of(StoreOutcome.UNAVAILABLE, DocumentIndex.STALE), after,
                            "the next search finds the index stale"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-11: the search covers the kinds of one repository, in key order, or the one a query names")
    void severalKinds(@Remote LocalRemote remote) {
        var main = DocumentTransitionsTest.seedMain(remote);
        var item = seeded(remote, main, REVIEW, GIP);
        var note = new DocumentKey(DocumentTransitionsTest.collection(notes().kind()), Ulid.next());
        DocumentTransitionsTest.commit(remote.repository(), StoreReferences.target(note),
                Map.of(directory(note) + DocumentLayout.DOCUMENT_FILE, bytes("title: A note\n")), main);
        try (var search = open(remote, new TestCatalogs(), List.of(items(), notes()), Function.identity())) {

            var all = search.keys(DocumentQuery.all());
            var notes = value(search.find(DocumentQuery.kind("note").withState("open")));
            var done = search.keys(DocumentQuery.all().withState("done"));
            var tagged = search.keys(tagged(GIP));
            var staged = search.keys(DocumentQuery.all().withOpenStages("triage"));

            assertAll(
                    () -> assertEquals(List.of(note, item), all, "by the name of the collection, then by the id"),
                    () -> assertEquals(List.of(note), notes.stream().map(DocumentIndex.Hit::key).toList(),
                            "the kind a query names, in its initial state"),
                    () -> assertEquals(List.of(), done, "a state one searched kind has is a criterion, no refusal"),
                    () -> assertEquals(List.of(item), tagged, "a kind without tag field holds no tag"),
                    () -> assertEquals(List.of(item), staged, "a kind without the stage has it not open"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-11: a search refuses kinds it cannot tell apart and a query that is null")
    void construction(@Remote LocalRemote remote) {
        DocumentTransitionsTest.seedMain(remote);
        var elsewhere = DocumentTransitionsTest.defined(new Kind("memo", "archive", "memos",
                        "schemas/note.schema.json", "templates/plain.adoc.tpl", "workflows/note.yaml", null), notes().schema(),
                TestWorkflow.of(NOTE_WORKFLOW), template());
        var sameCollection = DocumentTransitionsTest.defined(new Kind("memo", "register", "annotations",
                        "schemas/note.schema.json", "templates/plain.adoc.tpl", "workflows/note.yaml", null), notes().schema(),
                TestWorkflow.of(NOTE_WORKFLOW), template());
        var catalogs = new TestCatalogs();
        try (var search = open(remote, catalogs)) {
            var index = search.index();
            var clone = search.fixture().bareClone();
            List<DocumentDefinition> none = List.of();
            var twice = List.of(items(), items());
            var twoRepositories = List.of(items(), elsewhere);
            var oneCollection = List.of(notes(), sameCollection);
            var documents = search.documents();
            var notIndexed = List.of(items(), notes());

            assertAll(
                    () -> assertEquals("index: opened without a collection of the kinds",
                            assertThrows(IllegalArgumentException.class,
                                    () -> new DocumentIndex(notIndexed, index, clone, catalogs),
                                    "an index without the collection of one kind").getMessage(), "the rule only"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new DocumentIndex(none, index, clone, catalogs), "no kind"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new DocumentIndex(twice, index, clone, catalogs), "one kind twice"),
                    () -> assertEquals("definitions: kinds of more than one repository",
                            assertThrows(IllegalArgumentException.class,
                                    () -> new DocumentIndex(twoRepositories, index, clone, catalogs),
                                    "two repositories").getMessage(), "refused for the repositories"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> DocumentIndex.contributors(oneCollection), "two kinds of one collection"),
                    () -> assertThrows(NullPointerException.class, () -> documents.find(null), "a null query"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-11, GDR-NFR-3: the text form of a query, an entry and a match carries no value")
    void textFormsCarryNoValue() {
        var key = item();
        var query = DocumentQuery.kind("item").withState(REVIEW).withTags(TagCriteria.allOf(GIP))
                .withOpenStages("triage").withDueAtOrBefore(T);
        var entry = new DocumentEntry(REVIEW, "A name", Map.of("triage", StageStatus.OPEN), Map.of("due-by",
                "2026-12-01"), Set.of(), Set.of(), List.of(GIP), List.of());
        var hit = new DocumentIndex.Hit(key, entry, List.of(new DocumentIndex.Due(
                new Deadline(REVIEW, new Deadline.DateField("due-by"), null, null), T)));

        assertAll(
                () -> assertEquals("DocumentQuery", query.toString(), "the query names its record only"),
                () -> assertEquals(Set.of("triage"), query.openStages(), "and holds its criteria"),
                () -> assertFalse(entry.toString().contains(GIP), "no tag"),
                () -> assertFalse(entry.toString().contains("A name"), "no name"),
                () -> assertFalse(entry.toString().contains("2026-12-01"), "no field value"),
                () -> assertFalse(hit.toString().contains(GIP), "a match renders its entry, so no tag either"),
                () -> assertFalse(hit.toString().contains(T.toString()),
                        "nor a due instant, which may be the value of a field"),
                () -> assertTrue(hit.toString().contains("Due[rule=DateField]"), "a due deadline names its rule"),
                () -> assertTrue(entry.isReadable(), "an entry with a state is readable"),
                () -> assertFalse(DocumentEntry.unreadable().isReadable(), "one that cannot be read is not"),
                () -> assertNull(DocumentEntry.unreadable().tags(), "and tells no tags"));
    }
}
