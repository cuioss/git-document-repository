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
package de.cuioss.git.document.store;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Period;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Consumer;
import java.util.stream.Stream;


import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.core.RemotePolicy;
import de.cuioss.git.document.store.DocumentCollection.Kind;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.MalformedObjects;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.TypedGenerator;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import org.eclipse.jgit.dircache.DirCache;
import org.eclipse.jgit.dircache.DirCacheBuilder;
import org.eclipse.jgit.dircache.DirCacheEntry;
import org.eclipse.jgit.lib.CommitBuilder;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.RefUpdate;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider;
import org.eclipse.jgit.treewalk.TreeWalk;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The content of a logical alias below its path (GDR-STORE-30) and across the repositories it rolled over to
 * (GDR-STORE-31), against {@code git-testing} local remotes: a document lies below the path of its alias, a new
 * document lands in the repository of the day, an earlier one stays readable where it is, each is found by the alias,
 * and the retention listing names the documents per repository.
 * <p>
 * Aliases, collections, pseudonyms and contents are generated; the paths, the days and the details are the specified
 * vocabulary and kept as literals.
 */
@EnableGeneratorController
@EnableTestLogger
@DisplayName("Documents of a logical alias (GDR-STORE-30, GDR-STORE-31)")
class AliasDocumentsTest {

    /** The contributor that keeps every document. */
    private static final IndexContributor<String> IDS = document -> document.key().id();

    private static final Attestation ATTESTATION = Attestation.empty();

    private static final LocalDate ROLLOVER = LocalDate.parse("2027-01-01");

    private static final TypedGenerator<String> WORDS =
            Generators.uniqueValues(Generators.strings("abcdefghijklmnopqrstuvwxyz", 8, 16));

    @TempDir
    Path temp;

    private final TestPersonDirectory persons = new TestPersonDirectory();

    private static String word() {
        return WORDS.next();
    }

    private static <V> V value(StoreResult<V> result) {
        assertTrue(result.isOk(), () -> "accepted: " + result.detail());
        return Objects.requireNonNull(result.value(), "a success carries its value");
    }

    private static Instant at(String day) {
        return LocalDate.parse(day).atStartOfDay(ZoneOffset.UTC).toInstant();
    }

    private static String file(DocumentKey key) {
        return key.collection().directory() + "/" + key.id() + "/document.yaml";
    }

    private static Set<String> paths(Repository repository, String revision) throws IOException {
        Set<String> paths = new TreeSet<>();
        try (RevWalk commits = new RevWalk(repository); TreeWalk walk = new TreeWalk(repository)) {
            walk.addTree(commits.parseCommit(repository.resolve(revision)).getTree());
            walk.setRecursive(true);
            while (walk.next()) {
                paths.add(walk.getPathString());
            }
        }
        return paths;
    }

    /** Writes a first commit holding the files onto {@code main} of a remote. */
    private static void seedMain(Repository repository, String... paths) throws IOException {
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            DirCache index = DirCache.newInCore();
            DirCacheBuilder builder = index.builder();
            for (String path : paths) {
                var entry = new DirCacheEntry(path);
                entry.setFileMode(FileMode.REGULAR_FILE);
                entry.setObjectId(inserter.insert(Constants.OBJ_BLOB, word().getBytes(StandardCharsets.UTF_8)));
                builder.add(entry);
            }
            builder.finish();
            var commit = new CommitBuilder();
            var ident = new PersonIdent(word(), "");
            commit.setTreeId(index.writeTree(inserter));
            commit.setAuthor(ident);
            commit.setCommitter(ident);
            commit.setMessage(word());
            var id = inserter.insert(commit);
            inserter.flush();
            RefUpdate update = repository.updateRef(StoreReferences.MAIN);
            update.setNewObjectId(id);
            assertEquals(RefUpdate.Result.NEW, update.update(), "the fixture reference is written");
        }
    }

    private StoreResult<StoreWriter> opening(StoreRepository entry, List<DocumentCollection> collections) {
        Map<String, Object> tree = new LinkedHashMap<>();
        tree.put("save", Map.of("max-attempts", 3));
        tree.put("drafts", Map.of("expiry", Period.ofDays(30).toString()));
        tree.put("fetch", Map.of("interval", Duration.ofMinutes(5).toString()));
        tree.put("signing", Map.of("key", word()));
        return StoreWriter.open(entry, temp.resolve(word() + ".git"),
                new TechnicalUser(word(), null, new UsernamePasswordCredentialsProvider(word(), word())),
                value(StoreConfiguration.from(tree, RemotePolicy.localOnly())), collections,
                new StoreProviders(TestKeys.ed25519().source(), persons, null), new ScriptedRepositoryOperations(),
                Clock.fixed(at("2027-03-01"), ZoneOffset.UTC));
    }

    private DocumentKey saved(StoreWriter writer, DocumentCollection collection) {
        return saved(writer, value(DocumentKey.of(collection, Ulid.next())));
    }

    private DocumentKey saved(StoreWriter writer, DocumentKey key) {
        return saved(writer, key, file(key));
    }

    /** Saves files on the branch of a document, whether they belong to it or not. */
    private DocumentKey saved(StoreWriter writer, DocumentKey key, String... files) {
        var caller = persons.caller(word());
        value(writer.draft(caller, key, Stream.of(files).<GitTreeEdit>map(file -> new GitTreeEdit.Put(file,
                word().getBytes(StandardCharsets.UTF_8))).toList(), word()));
        assertInstanceOf(SaveResult.Saved.class, writer.save(caller, ATTESTATION, key, Map.of(), word()),
                "the save is saved");
        return key;
    }

    private static StoreIndex<String> index(StoreWriter writer, DocumentCollection collection) {
        return value(StoreIndex.open(writer, Map.of(collection, IDS)));
    }

    @Nested
    @DisplayName("Below the path of an alias")
    class BelowPath {

        @Test
        @DisplayName("GDR-STORE-30: a document of an alias with a path lies below it and is indexed there")
        void liesBelowThePath(@Remote LocalRemote remote) {
            var entry = new StoreRepository(word(), remote.uri().toString(), "isms/register", word(), null, null);
            var collection = value(DocumentCollection.of(word(), Kind.PER_DOCUMENT, entry.path()));

            try (var writer = value(opening(entry, List.of(collection))); var index = index(writer, collection)) {
                var key = saved(writer, collection);
                var branch = StoreReferences.target(key);

                assertAll(
                        () -> assertEquals("isms/register", writer.path(), "the path of the writer"),
                        () -> assertEquals("isms/register/" + collection.name(), collection.directory(),
                                "the directory of the collection"),
                        () -> assertEquals("refs/heads/" + collection.name() + "/" + key.id(), branch,
                                "the branch is named after the collection, without the path"),
                        () -> assertEquals(
                                Set.of("isms/register/" + collection.name() + "/" + key.id() + "/document.yaml"),
                                paths(remote.repository(), branch), "the file lies below the path"),
                        () -> assertEquals(Map.of(key, key.id()), index.entries(branch, collection),
                                "the index holds the document"),
                        () -> assertEquals(List.of(collection), index.collections(), "the collections of the index"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-30: two aliases of one repository keep their documents apart by their paths")
        void twoAliasesOneRepository(@Remote LocalRemote remote) {
            var first = new StoreRepository(word(), remote.uri().toString(), "first", word(), null, null);
            var second = new StoreRepository(word(), remote.uri().toString(), "second", word(), null, null);
            value(RepositoryRegistry.of(List.of(first, second), RemotePolicy.localOnly()));
            var firstCollection = value(DocumentCollection.of(word(), Kind.PER_DOCUMENT, "first"));
            var secondCollection = value(DocumentCollection.of(word(), Kind.PER_DOCUMENT, "second"));

            try (var firstWriter = value(opening(first, List.of(firstCollection)));
                 var secondWriter = value(opening(second, List.of(secondCollection)));
                 var firstIndex = index(firstWriter, firstCollection);
                 var secondIndex = index(secondWriter, secondCollection)) {
                var firstKey = saved(firstWriter, firstCollection);
                var secondKey = saved(secondWriter, secondCollection);
                value(firstWriter.fetch());

                assertAll(
                        () -> assertEquals(Set.of(file(firstKey)),
                                paths(remote.repository(), StoreReferences.target(firstKey)), "below the first path"),
                        () -> assertEquals(Set.of(file(secondKey)),
                                paths(remote.repository(), StoreReferences.target(secondKey)), "below the second path"),
                        () -> assertEquals(Map.of(firstKey, firstKey.id()),
                                firstIndex.entries(StoreReferences.target(firstKey), firstCollection)),
                        () -> assertEquals(Map.of(),
                                firstIndex.entries(StoreReferences.target(secondKey), secondCollection),
                                "the index of the first alias holds no document of the second"),
                        () -> assertEquals(Map.of(secondKey, secondKey.id()),
                                secondIndex.entries(StoreReferences.target(secondKey), secondCollection)));
            }
        }

        @Test
        @DisplayName("GDR-STORE-30: a collection below another path than that of the entry is refused before a clone")
        void otherPathRefused(@Remote LocalRemote remote) {
            var entry = new StoreRepository(word(), remote.uri().toString(), "isms", word(), null, null);
            var elsewhere = value(DocumentCollection.of(word(), Kind.PER_DOCUMENT, "other"));
            var atRoot = value(DocumentCollection.of(word(), Kind.PER_DOCUMENT));

            assertAll(
                    () -> assertEquals(StoreResult.of(StoreOutcome.MALFORMED,
                                    "collections: a path other than the path of the repository"),
                            opening(entry, List.of(elsewhere))),
                    () -> assertEquals(StoreOutcome.MALFORMED, opening(entry, List.of(atRoot)).outcome(), "the root"));
        }

        @Test
        @DisplayName("GDR-STORE-30: a collection checks its path and names its directory")
        void collectionPath() {
            var name = word();

            assertAll(
                    () -> assertEquals(name, new DocumentCollection(name, Kind.NUMBERED).directory(), "at the root"),
                    () -> assertEquals("", new DocumentCollection(name, Kind.NUMBERED).path(), "the root"),
                    () -> assertEquals("a/b/" + name, new DocumentCollection(name, Kind.NUMBERED, "a/b").directory()),
                    () -> assertEquals(StoreResult.of(StoreOutcome.MALFORMED, "collection: invalid path"),
                            DocumentCollection.of(name, Kind.NUMBERED, "a//b")),
                    () -> assertEquals(StoreResult.of(StoreOutcome.MALFORMED, "collection: invalid name"),
                            DocumentCollection.of("A", Kind.NUMBERED, "a")),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new DocumentCollection(name, Kind.NUMBERED, "/a")));
        }

        @Test
        @DisplayName("GDR-STORE-30: the paths of a tree are grouped into documents below the path of their collection")
        void groupsPathsBelowThePath() {
            var collection = new DocumentCollection(word(), Kind.NUMBERED, "isms");
            var other = new DocumentCollection(word(), Kind.NUMBERED, "isms");
            var key = value(DocumentKey.of(collection, "R-001"));
            var inside = "isms/" + collection.name() + "/R-001/document.yaml";
            var atRoot = collection.name() + "/R-001/document.yaml";

            assertAll(
                    () -> assertEquals(Optional.of(key), DocumentPaths.key(collection, inside)),
                    () -> assertEquals(Optional.empty(), DocumentPaths.key(collection, atRoot), "outside the path"),
                    () -> assertTrue(DocumentPaths.belongs(key, inside)),
                    () -> assertEquals(Map.of(key, List.of(inside)),
                            DocumentPaths.documents(List.of(other, collection), List.of(inside, atRoot))),
                    () -> assertEquals(Set.of(key),
                            DocumentPaths.changed(List.of(other, collection), List.of(atRoot, inside))));
        }
    }

    @Nested
    @DisplayName("Across a rollover")
    class Rollover {

        /** What a rollover leaves: the alias, its two entries, the name of the collection and a document of each. */
        private record Rolled(AliasDocuments documents, StoreRepository start, StoreRepository next, String name,
        DocumentKey before, DocumentKey after) {
        }

        /** Rolls an alias over, saves a document before and one after the day, and hands both to the check. */
        private void rolledOver(LocalRemote earlier, LocalRemote later, Consumer<Rolled> check) {
            var alias = word();
            var start = new StoreRepository(alias, earlier.uri().toString(), "isms", word(), Period.ofYears(10), null);
            var next = new StoreRepository(alias, later.uri().toString(), "", word(), Period.ofYears(5), ROLLOVER);
            var registry = value(RepositoryRegistry.of(List.of(start, next), RemotePolicy.localOnly()));
            var name = word();
            var startCollection = value(DocumentCollection.of(name, Kind.PER_DOCUMENT, start.path()));
            var nextCollection = value(DocumentCollection.of(name, Kind.PER_DOCUMENT, next.path()));

            try (var startWriter = value(opening(start, List.of(startCollection)));
                 var nextWriter = value(opening(next, List.of(nextCollection)));
                 var startIndex = index(startWriter, startCollection);
                 var nextIndex = index(nextWriter, nextCollection)) {
                var documents = value(AliasDocuments.of(registry, alias, Map.of(start, startIndex, next, nextIndex)));
                var before = saved(startWriter, startCollection);
                var current = documents.current(at("2027-03-01"));
                var after = saved(current.equals(next) ? nextWriter : startWriter, nextCollection);

                check.accept(new Rolled(documents, start, next, name, before, after));
            }
        }

        @Test
        @DisplayName("GDR-STORE-31: a new document lands in the later repository, the earlier one stays readable, and "
                + "both are found by the alias")
        void rollsOver(@Remote LocalRemote earlier, @Remote LocalRemote later) {
            rolledOver(earlier, later, rolled -> {
                var documents = rolled.documents();
                var before = rolled.before();
                var after = rolled.after();
                var name = rolled.name();

                assertAll("the rollover",
                        () -> assertEquals(rolled.start(), documents.current(at("2026-12-31")), "before the day"),
                        () -> assertEquals(rolled.next(), documents.current(at("2027-03-01")), "from the day on"),
                        () -> assertEquals(Set.of(file(after)), paths(later.repository(), StoreReferences.target(after)),
                                "the new document lands in the later repository"),
                        () -> assertNull(earlier.repository().resolve(StoreReferences.target(after)),
                                "and not in the earlier one"),
                        () -> assertEquals(Set.of(file(before)),
                                paths(earlier.repository(), StoreReferences.target(before)),
                                "the earlier document stays readable where it is"),
                        () -> assertEquals(Optional.of(rolled.start()), documents.locate(name, before.id()),
                                "the alias resolves the earlier document"),
                        () -> assertEquals(Optional.of(rolled.next()), documents.locate(name, after.id()),
                                "and the new one"),
                        () -> assertEquals(Optional.empty(), documents.locate(name, Ulid.next()), "an unknown id"),
                        () -> assertEquals(Optional.empty(), documents.locate(word(), before.id()),
                                "an unknown collection"),
                        () -> assertEquals(Optional.empty(), documents.locate(name, "no-ulid"),
                                "an id of another form"));
            });
        }

        @Test
        @DisplayName("GDR-STORE-31: the listing names the documents per repository of the alias, with the day the next "
                + "one took over and the retention period")
        void listsPerRepository(@Remote LocalRemote earlier, @Remote LocalRemote later) {
            rolledOver(earlier, later, rolled -> {
                var documents = rolled.documents();

                var listed = value(documents.documents());

                assertAll("the listing",
                        () -> assertEquals(List.of(rolled.start(), rolled.next()), documents.repositories(),
                                "oldest first"),
                        () -> assertEquals(List.of(
                                        new AliasDocuments.RepositoryDocuments(rolled.start(), ROLLOVER,
                                                List.of(rolled.before()), List.of()),
                                        new AliasDocuments.RepositoryDocuments(rolled.next(), null,
                                                List.of(rolled.after()), List.of())),
                                listed, "the documents per repository, with the day the next one took over"),
                        () -> assertEquals(Period.ofYears(10), listed.getFirst().repository().retention(),
                                "the retention period of the earlier repository"),
                        () -> assertEquals("AliasDocuments[alias=" + rolled.start().alias() + ", repositories=2]",
                                documents.toString(), "the rendering"),
                        () -> assertEquals(rolled.start().alias(), documents.alias(), "the alias"));
            });
        }

        @Test
        @DisplayName("GDR-STORE-31: the listing names the collections of the repository that no contributor reads, "
                + "on their branches and on main")
        void namesTheCollectionsNoContributorReads(@Remote LocalRemote remote) {
            var entry = new StoreRepository(word(), remote.uri().toString(), "isms", word(), null, null);
            var registry = value(RepositoryRegistry.of(List.of(entry), RemotePolicy.localOnly()));
            var read = value(DocumentCollection.of(word(), Kind.PER_DOCUMENT, entry.path()));
            var perDocument = value(DocumentCollection.of(word(), Kind.PER_DOCUMENT, entry.path()));
            var numbered = value(DocumentCollection.of(word(), Kind.NUMBERED, entry.path()));
            var onMain = value(DocumentCollection.of(word(), Kind.MAIN, entry.path()));

            try (var writer = value(opening(entry, List.of(read, perDocument, numbered, onMain)));
                 var index = index(writer, read)) {
                var documents = value(AliasDocuments.of(registry, entry.alias(), Map.of(entry, index)));
                var key = saved(writer, read);
                var everyCollectionRead = value(documents.documents());
                saved(writer, perDocument);
                saved(writer, numbered);
                saved(writer, onMain);

                var listed = value(documents.documents());

                var unread = Stream.of(perDocument.name(), numbered.name(), onMain.name()).sorted().toList();
                assertAll(
                        () -> assertEquals(List.of(new AliasDocuments.RepositoryDocuments(entry, null, List.of(key),
                                List.of())), everyCollectionRead, "while every collection of the path is read"),
                        () -> assertEquals(List.of(new AliasDocuments.RepositoryDocuments(entry, null, List.of(key),
                                unread)), listed, "the collections below the path that no contributor reads are "
                                + "named, on their branches and on main"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-31: the listing names no collection of another alias of the same repository")
        void namesNoCollectionOfAnotherAlias(@Remote LocalRemote remote) {
            var entry = new StoreRepository(word(), remote.uri().toString(), "isms", word(), null, null);
            var other = new StoreRepository(word(), remote.uri().toString(), "other", word(), null, null);
            var registry = value(RepositoryRegistry.of(List.of(entry, other), RemotePolicy.localOnly()));
            var read = value(DocumentCollection.of(word(), Kind.PER_DOCUMENT, entry.path()));
            var elsewhere = value(DocumentCollection.of(word(), Kind.PER_DOCUMENT, other.path()));
            var elsewhereOnMain = value(DocumentCollection.of(word(), Kind.MAIN, other.path()));

            try (var writer = value(opening(entry, List.of(read)));
                 var otherWriter = value(opening(other, List.of(elsewhere, elsewhereOnMain)));
                 var index = index(writer, read)) {
                var documents = value(AliasDocuments.of(registry, entry.alias(), Map.of(entry, index)));
                var key = saved(writer, read);
                var ofTheOtherAlias = saved(otherWriter, elsewhere);
                saved(otherWriter, elsewhereOnMain);
                value(writer.fetch());

                var listed = value(documents.documents());

                assertAll(
                        () -> assertNotNull(writer.repository().exactRef(StoreReferences.target(ofTheOtherAlias)),
                                "the clone holds the branch of the other alias"),
                        () -> assertEquals(List.of(new AliasDocuments.RepositoryDocuments(entry, null, List.of(key),
                                List.of())), listed, "the collections of the other alias, on their branches and on "
                                + "main, are not named"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-31, GDR-STORE-26: the listing is REFUSED while a branch of a clone of the alias is "
                + "behind its fetched tip, as a branch held back is")
        void heldListing(@Remote LocalRemote remote) throws Exception {
            var entry = new StoreRepository(word(), remote.uri().toString(), "", word(), null, null);
            var registry = value(RepositoryRegistry.of(List.of(entry), RemotePolicy.localOnly()));
            var collection = value(DocumentCollection.of(word(), Kind.PER_DOCUMENT));

            try (var writer = value(opening(entry, List.of(collection))); var index = index(writer, collection)) {
                var documents = value(AliasDocuments.of(registry, entry.alias(), Map.of(entry, index)));
                var first = saved(writer, collection);
                var second = saved(writer, collection);
                var listed = documents.documents();
                // what a hold leaves: the fetched tip of a branch is another commit than the branch
                var update = writer.repository().updateRef(StoreReferences.fetched(StoreReferences.target(first)));
                update.setNewObjectId(Objects.requireNonNull(
                        writer.repository().exactRef(StoreReferences.target(second))).getObjectId());
                update.setForceUpdate(true);
                update.forceUpdate();

                var refused = documents.documents();

                assertAll(
                        () -> assertTrue(listed.isOk(), () -> "every branch at its fetched tip: " + listed.detail()),
                        () -> assertEquals(StoreResult.of(StoreOutcome.REFUSED,
                                "documents: a branch of the alias is behind its fetched tip"), refused),
                        () -> assertThrows(IllegalArgumentException.class,
                                () -> StoreReferences.fetched("refs/tags/v1"), "no branch"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-31: the listing is UNAVAILABLE while an index of the alias is stale")
        void staleListing(@Remote LocalRemote remote) {
            var entry = new StoreRepository(word(), remote.uri().toString(), "", word(), null, null);
            var registry = value(RepositoryRegistry.of(List.of(entry), RemotePolicy.localOnly()));
            var collection = value(DocumentCollection.of(word(), Kind.PER_DOCUMENT));

            try (var writer = value(opening(entry, List.of(collection)))) {
                var index = index(writer, collection);
                var documents = value(AliasDocuments.of(registry, entry.alias(), Map.of(entry, index)));
                var key = saved(writer, collection);
                index.close();

                assertAll(
                        () -> assertEquals(StoreResult.of(StoreOutcome.UNAVAILABLE,
                                "documents: an index of the alias is stale"), documents.documents()),
                        () -> assertEquals(Optional.of(entry), documents.locate(collection.name(), key.id()),
                                "the published values still answer where a document is"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-31: two views of an index opened for no contributor are not the same once a source "
                + "moved, so no listing answers for the commits of an earlier one")
        void viewsOfAnIndexWithoutContributors(@Remote LocalRemote remote) {
            var entry = new StoreRepository(word(), remote.uri().toString(), "", word(), null, null);
            var collection = value(DocumentCollection.of(word(), Kind.MAIN));
            try (var writer = value(opening(entry, List.of(collection)));
                 var index = value(StoreIndex.<String>open(writer, Map.of()))) {
                saved(writer, value(DocumentKey.of(collection, "one")));
                var before = index.view();
                saved(writer, value(DocumentKey.of(collection, "two")));
                var after = index.view();

                assertAll(
                        () -> assertEquals(before.sources(), after.sources(), "the same sources"),
                        () -> assertFalse(AliasDocuments.holdSame(before, after, index.collections()),
                                "at another commit"),
                        () -> assertTrue(AliasDocuments.holdSame(after, index.view(), index.collections())));
            }
        }

        @Test
        @DisplayName("GDR-STORE-31: an unknown alias and indexes that are not those of the alias are MALFORMED")
        void refusesOtherIndexes(@Remote LocalRemote earlier, @Remote LocalRemote later) {
            var alias = word();
            var start = new StoreRepository(alias, earlier.uri().toString(), "", word(), null, null);
            var next = new StoreRepository(alias, later.uri().toString(), "next", word(), null, ROLLOVER);
            var foreign = new StoreRepository(word(), later.uri().toString(), "other", word(), null, null);
            var registry = value(RepositoryRegistry.of(List.of(start, next, foreign), RemotePolicy.localOnly()));
            var collection = value(DocumentCollection.of(word(), Kind.PER_DOCUMENT));

            try (var writer = value(opening(start, List.of(collection))); var index = index(writer, collection)) {
                var unknown = AliasDocuments.of(registry, word(), Map.of(start, index));
                var missing = AliasDocuments.of(registry, alias, Map.of(start, index));
                var other = AliasDocuments.of(registry, alias, Map.of(start, index, foreign, index));

                assertAll(
                        () -> assertEquals(StoreResult.of(StoreOutcome.MALFORMED, "alias: no entry of the registry"),
                                unknown),
                        () -> assertEquals(StoreResult.of(StoreOutcome.MALFORMED,
                                "indexes: not one index for every repository of the alias"), missing),
                        () -> assertEquals(missing, other, "an index of another entry"),
                        () -> assertFalse(Objects.requireNonNull(missing.detail()).contains(alias),
                                "the detail names no alias"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-31: indexes given to the entries of each other are MALFORMED naming the position, "
                + "also when both repositories keep the alias at one path")
        void refusesSwappedIndexes(@Remote LocalRemote earlier, @Remote LocalRemote later) {
            var alias = word();
            var start = new StoreRepository(alias, earlier.uri().toString(), "", word(), null, null);
            var next = new StoreRepository(alias, later.uri().toString(), "", word(), null, ROLLOVER);
            var registry = value(RepositoryRegistry.of(List.of(start, next), RemotePolicy.localOnly()));
            var collection = value(DocumentCollection.of(word(), Kind.PER_DOCUMENT));

            try (var startWriter = value(opening(start, List.of(collection)));
                 var nextWriter = value(opening(next, List.of(collection)));
                 var startIndex = index(startWriter, collection);
                 var nextIndex = index(nextWriter, collection)) {
                var swapped = AliasDocuments.of(registry, alias, Map.of(start, nextIndex, next, startIndex));
                var own = AliasDocuments.of(registry, alias, Map.of(start, startIndex, next, nextIndex));

                assertAll(
                        () -> assertEquals(StoreResult.of(StoreOutcome.MALFORMED,
                                        "indexes[0]: an index of another repository than its entry"), swapped,
                                "no listing names the documents of one repository with the retention of the other"),
                        () -> assertTrue(own.isOk(), () -> "each index with its own entry: " + own.detail()));
            }
        }

        @Test
        @DisplayName("GDR-STORE-31: at the root of a repository the listing names the unread collections, and "
                + "neither a file nor a directory whose name is no collection name")
        void namesTheUnreadCollectionsOfTheRoot(@Remote LocalRemote remote) throws Exception {
            seedMain(remote.repository(), "README.adoc", "Upper/" + word() + ".txt");
            var entry = new StoreRepository(word(), remote.uri().toString(), "", word(), null, null);
            var registry = value(RepositoryRegistry.of(List.of(entry), RemotePolicy.localOnly()));
            var read = value(DocumentCollection.of(word(), Kind.PER_DOCUMENT));
            var perDocument = value(DocumentCollection.of(word(), Kind.PER_DOCUMENT));
            var onMain = value(DocumentCollection.of(word(), Kind.MAIN));

            try (var writer = value(opening(entry, List.of(read, perDocument, onMain)));
                 var index = index(writer, read)) {
                var documents = value(AliasDocuments.of(registry, entry.alias(), Map.of(entry, index)));
                var key = saved(writer, read);
                saved(writer, perDocument);
                saved(writer, onMain);
                value(writer.fetch());

                var listed = value(documents.documents());

                assertEquals(List.of(new AliasDocuments.RepositoryDocuments(entry, null, List.of(key),
                        Stream.of(perDocument.name(), onMain.name()).sorted().toList())), listed);
            }
        }

        @Test
        @DisplayName("GDR-STORE-31: the listing is UNAVAILABLE while the commit of a branch of the clone cannot be "
                + "read, so no collection is left out unseen")
        void unreadableBranch(@Remote LocalRemote remote) throws Exception {
            var entry = new StoreRepository(word(), remote.uri().toString(), "isms", word(), null, null);
            var registry = value(RepositoryRegistry.of(List.of(entry), RemotePolicy.localOnly()));
            var read = value(DocumentCollection.of(word(), Kind.PER_DOCUMENT, entry.path()));

            try (var writer = value(opening(entry, List.of(read))); var index = index(writer, read)) {
                var documents = value(AliasDocuments.of(registry, entry.alias(), Map.of(entry, index)));
                saved(writer, read);
                var readable = documents.documents();
                // a branch of a collection no contributor reads, at a commit whose tree is no tree
                MalformedObjects.writeLooseRef(writer.repository(), StoreReferences.HEADS + word(),
                        MalformedObjects.treeIsBlobCommit(writer.repository()));

                var listed = documents.documents();

                assertAll(
                        () -> assertTrue(readable.isOk(), () -> "listed before: " + readable.detail()),
                        () -> assertEquals(StoreOutcome.UNAVAILABLE, listed.outcome()),
                        () -> assertNull(listed.value(), "no listing"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-31: the listing is UNAVAILABLE while the reference file of a branch of the clone is no "
                + "reference, so no collection is left out unseen")
        void damagedBranchReference(@Remote LocalRemote remote) throws Exception {
            var entry = new StoreRepository(word(), remote.uri().toString(), "isms", word(), null, null);
            var registry = value(RepositoryRegistry.of(List.of(entry), RemotePolicy.localOnly()));
            var read = value(DocumentCollection.of(word(), Kind.PER_DOCUMENT, entry.path()));

            try (var writer = value(opening(entry, List.of(read))); var index = index(writer, read)) {
                var documents = value(AliasDocuments.of(registry, entry.alias(), Map.of(entry, index)));
                var branch = StoreReferences.target(saved(writer, read));
                var tip = Objects.requireNonNull(writer.repository().exactRef(branch), "the branch of the save")
                        .getObjectId();
                var file = writer.repository().getDirectory().toPath().resolve(branch);

                var readable = documents.documents();
                Files.writeString(file, "");
                var listed = documents.documents();
                Files.writeString(file, tip.name() + "\n");
                var repaired = documents.documents();

                assertAll(
                        () -> assertTrue(readable.isOk(), () -> "listed before: " + readable.detail()),
                        () -> assertEquals(StoreResult.of(StoreOutcome.UNAVAILABLE, AliasDocuments.STALE), listed,
                                "no listing while a branch of the clone may be missing from the list"),
                        () -> assertEquals(readable, repaired, "listed again after the repair"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-31: the listing names the collection of a document its contributor leaves out, on its "
                + "working branch and on main, beside the documents it shows")
        void namesTheCollectionOfADocumentLeftOut(@Remote LocalRemote remote) throws Exception {
            var entry = new StoreRepository(word(), remote.uri().toString(), "isms", word(), null, null);
            var registry = value(RepositoryRegistry.of(List.of(entry), RemotePolicy.localOnly()));
            var onBranch = value(DocumentCollection.of(word(), Kind.PER_DOCUMENT, entry.path()));
            var onMain = value(DocumentCollection.of(word(), Kind.PER_DOCUMENT, entry.path()));
            var complete = value(DocumentCollection.of(word(), Kind.PER_DOCUMENT, entry.path()));
            seedMain(remote.repository(), onMain.directory() + "/" + Ulid.next() + "/narrative/scope.adoc",
                    complete.directory() + "/" + Ulid.next() + "/document.yaml");
            Set<DocumentKey> leftOut = new HashSet<>();
            IndexContributor<String> contributor = document -> leftOut.contains(document.key())
                    || document.key().collection().equals(onMain) ? null : document.key().id();

            try (var writer = value(opening(entry, List.of(onBranch, onMain, complete)));
                 var index = value(StoreIndex.open(writer,
                         Map.of(onBranch, contributor, onMain, contributor, complete, contributor)))) {
                var documents = value(AliasDocuments.of(registry, entry.alias(), Map.of(entry, index)));
                var shown = saved(writer, onBranch);
                var before = value(documents.documents()).getFirst();
                var hidden = value(DocumentKey.of(onBranch, Ulid.next()));
                leftOut.add(hidden);
                saved(writer, hidden);

                var listed = value(documents.documents()).getFirst();

                assertAll(
                        () -> assertEquals(List.of(onMain.name()), before.unread(), "the document on main"),
                        () -> assertEquals(Stream.of(onBranch.name(), onMain.name()).sorted().toList(),
                                listed.unread(), "and the one on its working branch"),
                        () -> assertTrue(listed.documents().contains(shown), "the documents it shows are listed"),
                        () -> assertFalse(listed.documents().contains(hidden)),
                        () -> assertEquals(before.documents(), listed.documents()));
            }
        }

        /** An id a collection of the kind takes. */
        private static String idOf(Kind kind) {
            return switch (kind) {
                case PER_DOCUMENT -> Ulid.next();
                case NUMBERED, MAIN -> "R-001";
                case PER_KEY -> "p-" + word() + "/" + Ulid.next();
            };
        }

        /** Every kind indexed as every other one, but for an entry on main, which an index of a numbered one reads. */
        static Stream<Arguments> otherKinds() {
            return Stream.of(Kind.values()).flatMap(written -> Stream.of(Kind.values())
                    .filter(read -> read != written && !(written == Kind.MAIN && read == Kind.NUMBERED))
                    .map(read -> Arguments.of(written, idOf(written), read)));
        }

        @ParameterizedTest(name = "{0} indexed as {2}")
        @MethodSource("otherKinds")
        @DisplayName("GDR-STORE-31: an index opened for a collection with another kind than the writer declares is "
                + "MALFORMED naming the position; where the writer declares none the listing names the collection")
        void collectionOfAnotherKind(Kind written, String id, Kind read, @Remote LocalRemote remote) {
            var entry = new StoreRepository(word(), remote.uri().toString(), "isms", word(), null, null);
            var registry = value(RepositoryRegistry.of(List.of(entry), RemotePolicy.localOnly()));
            var collection = value(DocumentCollection.of(word(), written, entry.path()));
            var otherKind = value(DocumentCollection.of(collection.name(), read, entry.path()));

            try (var declaring = value(opening(entry, List.of(collection)));
                 var silent = value(opening(entry, List.of()));
                 var ofTheDeclaring = index(declaring, otherKind); var index = index(silent, otherKind)) {
                saved(silent, value(DocumentKey.of(collection, id)));

                var refused = AliasDocuments.of(registry, entry.alias(), Map.of(entry, ofTheDeclaring));
                var listed = value(value(AliasDocuments.of(registry, entry.alias(), Map.of(entry, index)))
                        .documents());

                assertAll(
                        () -> assertEquals(StoreResult.of(StoreOutcome.MALFORMED,
                                        "indexes[0]: a collection of another kind than the writer of its entry declares"),
                                refused),
                        () -> assertEquals(List.of(new AliasDocuments.RepositoryDocuments(entry, null, List.of(),
                                List.of(collection.name()))), listed));
            }
        }

        @Test
        @DisplayName("GDR-STORE-31: a file whose name starts with a dot below its collection, as the counter file "
                + "does, is no document, and the listing names no collection for it")
        void namesNoCollectionForItsCounter(@Remote LocalRemote remote) throws Exception {
            var entry = new StoreRepository(word(), remote.uri().toString(), "", word(), null, null);
            var registry = value(RepositoryRegistry.of(List.of(entry), RemotePolicy.localOnly()));
            var numbered = value(DocumentCollection.of(word(), Kind.NUMBERED));
            seedMain(remote.repository(), numbered.name() + "/.counter", numbered.name() + "/.closed");

            try (var writer = value(opening(entry, List.of(numbered))); var index = index(writer, numbered)) {
                var listed = value(value(AliasDocuments.of(registry, entry.alias(), Map.of(entry, index)))
                        .documents());

                assertEquals(List.of(new AliasDocuments.RepositoryDocuments(entry, null, List.of(), List.of())),
                        listed);
            }
        }

        @Test
        @DisplayName("GDR-STORE-31: the listing names the collection of a document on a branch that is not named after "
                + "it, whether the document of the branch is listed or not")
        void namesTheCollectionOfADocumentOnAnotherBranch(@Remote LocalRemote remote) throws Exception {
            var entry = new StoreRepository(word(), remote.uri().toString(), "isms", word(), null, null);
            var registry = value(RepositoryRegistry.of(List.of(entry), RemotePolicy.localOnly()));
            var alone = value(DocumentCollection.of(word(), Kind.PER_DOCUMENT, entry.path()));
            var beside = value(DocumentCollection.of(word(), Kind.PER_DOCUMENT, entry.path()));
            var elsewhere = value(DocumentCollection.of(word(), Kind.NUMBERED, entry.path()));
            var pushed = value(DocumentCollection.of(word(), Kind.PER_DOCUMENT, entry.path()));
            var unindexed = value(DocumentCollection.of(word(), Kind.PER_DOCUMENT, entry.path()));
            // a branch of no collection that main does not hold, as one pushed by hand
            seedMain(remote.repository(), pushed.directory() + "/" + Ulid.next() + "/document.yaml");
            var rename = remote.repository().renameRef(StoreReferences.MAIN, StoreReferences.HEADS + "Feature_/x");
            assertEquals(RefUpdate.Result.RENAMED, rename.rename());

            try (var writer = value(opening(entry, List.of(alone, beside, elsewhere, pushed)));
                 var index = value(StoreIndex.open(writer, Map.of(alone, IDS, beside, IDS, elsewhere, IDS, pushed,
                         IDS)))) {
                var documents = value(AliasDocuments.of(registry, entry.alias(), Map.of(entry, index)));
                var first = value(documents.documents());
                saved(writer, value(DocumentKey.of(alone, Ulid.next())), alone.directory() + "/" + Ulid.next()
                        + "/document.yaml");
                var ofAnother = value(documents.documents());
                var shown = value(DocumentKey.of(beside, Ulid.next()));
                saved(writer, shown, file(shown), beside.directory() + "/" + Ulid.next() + "/document.yaml",
                        elsewhere.directory() + "/R-001/document.yaml", unindexed.directory() + "/" + Ulid.next());

                var listed = value(documents.documents());

                assertAll(
                        () -> assertEquals(listing(entry, List.of(), pushed), first, "a branch pushed by hand"),
                        () -> assertEquals(listing(entry, List.of(), pushed, alone), ofAnother,
                                "a branch that holds only another document"),
                        () -> assertEquals(listing(entry, List.of(shown), pushed, alone, beside, elsewhere, unindexed),
                                listed, "a branch that holds others beside its own"));
            }
        }

        static Stream<Arguments> forms() {
            return Stream.of(Kind.values()).flatMap(kind -> Stream.of("", ".yaml", "/document.yaml", "/files/a.b")
                    .map(form -> Arguments.of(kind, idOf(kind), form)));
        }

        @ParameterizedTest(name = "{0} at <id>{2}")
        @MethodSource("forms")
        @DisplayName("GDR-STORE-31: a document of every kind and form is listed or its collection is named, and never "
                + "both")
        void listedOrNamed(Kind kind, String id, String form, @Remote LocalRemote remote) {
            var entry = new StoreRepository(word(), remote.uri().toString(), "isms", word(), null, null);
            var registry = value(RepositoryRegistry.of(List.of(entry), RemotePolicy.localOnly()));
            var collection = value(DocumentCollection.of(word(), kind, entry.path()));
            var key = value(DocumentKey.of(collection, id));

            try (var writer = value(opening(entry, List.of(collection)));
                 var keeping = index(writer, collection);
                 var leaving = value(StoreIndex.<String>open(writer, Map.of(collection, _ -> null)))) {
                saved(writer, key, collection.directory() + "/" + id + form);

                var shown = value(AliasDocuments.of(registry, entry.alias(), Map.of(entry, keeping))).documents();
                var leftOut = value(AliasDocuments.of(registry, entry.alias(), Map.of(entry, leaving))).documents();

                assertAll(
                        () -> assertEquals(listing(entry, List.of(key)), value(shown)),
                        () -> assertEquals(listing(entry, List.of(), collection), value(leftOut)));
            }
        }

        private List<AliasDocuments.RepositoryDocuments> listing(StoreRepository entry, List<DocumentKey> documents,
                DocumentCollection... unread) {
            return List.of(new AliasDocuments.RepositoryDocuments(entry, null, documents,
                    Stream.of(unread).map(DocumentCollection::name).sorted().toList()));
        }

        @Test
        @DisplayName("GDR-STORE-31: the listing names no collection for a file at the path of its directory, nor for a "
                + "branch of its name that holds nothing it is named after")
        void namesNoCollectionWithoutContentOfItsOwn(@Remote LocalRemote remote) throws Exception {
            var entry = new StoreRepository(word(), remote.uri().toString(), "", word(), null, null);
            var registry = value(RepositoryRegistry.of(List.of(entry), RemotePolicy.localOnly()));
            var held = value(DocumentCollection.of(word(), Kind.PER_DOCUMENT));
            var file = value(DocumentCollection.of(word(), Kind.PER_DOCUMENT));
            var shown = value(DocumentKey.of(held, Ulid.next()));
            seedMain(remote.repository(), held.name() + "/" + shown.id() + "/document.yaml", file.name());
            var update = remote.repository().updateRef(
                    StoreReferences.target(value(DocumentKey.of(held, Ulid.next()))));
            update.setNewObjectId(remote.repository().resolve(StoreReferences.MAIN));
            assertEquals(RefUpdate.Result.NEW, update.update(), "the branch starts at main and holds no more");

            try (var writer = value(opening(entry, List.of(held, file)));
                 var index = value(StoreIndex.open(writer, Map.of(held, IDS, file, IDS)))) {
                var listed = value(value(AliasDocuments.of(registry, entry.alias(), Map.of(entry, index)))
                        .documents());

                assertEquals(List.of(new AliasDocuments.RepositoryDocuments(entry, null, List.of(shown), List.of())),
                        listed);
            }
        }

        @Test
        @DisplayName("GDR-STORE-31: an index whose collections lie at another path than its entry is MALFORMED naming "
                + "the position of the entry, so no listing leaves the documents of that repository out")
        void refusesAnIndexOfAnotherPath(@Remote LocalRemote earlier, @Remote LocalRemote later) {
            var alias = word();
            var start = new StoreRepository(alias, earlier.uri().toString(), "", word(), null, null);
            var next = new StoreRepository(alias, later.uri().toString(), "isms/register", word(), null, ROLLOVER);
            var registry = value(RepositoryRegistry.of(List.of(start, next), RemotePolicy.localOnly()));
            var atRoot = value(DocumentCollection.of(word(), Kind.PER_DOCUMENT));
            var placed = value(DocumentCollection.of(atRoot.name(), Kind.PER_DOCUMENT, next.path()));

            try (var startWriter = value(opening(start, List.of(atRoot)));
                 var nextWriter = value(opening(next, List.of(placed)));
                 var startIndex = index(startWriter, atRoot);
                 // what a contributor of a collection that was not placed at the path of the later entry leaves
                 var misplaced = index(nextWriter, atRoot)) {
                saved(nextWriter, placed);

                var refused = AliasDocuments.of(registry, alias, Map.of(start, startIndex, next, misplaced));

                assertAll(
                        () -> assertEquals(StoreResult.of(StoreOutcome.MALFORMED,
                                "indexes[1]: a collection that does not lie below the path of its entry"), refused),
                        () -> assertNull(refused.value(), "no documents of the alias, so no listing"),
                        () -> assertFalse(Objects.requireNonNull(refused.detail()).contains(alias),
                                "the detail names no alias"),
                        () -> assertFalse(Objects.requireNonNull(refused.detail()).contains(next.path()),
                                "and no path"));
            }
        }
    }
}
