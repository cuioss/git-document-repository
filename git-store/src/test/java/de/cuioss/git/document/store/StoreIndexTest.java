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
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.Period;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.SimpleFormatter;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.core.RemotePolicy;
import de.cuioss.git.document.store.DocumentCollection.Kind;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.MalformedObjects;
import de.cuioss.git.document.testing.MalformedObjects.TreeCut;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.TestLoggerFactory;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import org.eclipse.jgit.dircache.DirCache;
import org.eclipse.jgit.dircache.DirCacheBuilder;
import org.eclipse.jgit.dircache.DirCacheEntry;
import org.eclipse.jgit.errors.CorruptObjectException;
import org.eclipse.jgit.lib.CommitBuilder;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.RefUpdate;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The in-memory index against a {@code git-testing} local remote (GDR-STORE-9): the build at start from {@code main},
 * a working branch and a collection branch; the refresh after a save, a finalize and a fetch; the re-read of only the
 * changed documents after a save, counted by the contributor; the periodic fetch at {@code fetch.interval} on a test
 * executor; the snapshot of a version and of a commit, which leaves the current index unchanged; and a throwing contributor,
 * whose exception reaches the caller of the operation that refreshed the index once, holds back only the document it was
 * thrown for until that document's content changes, and ends a periodic fetch, while the opening of an index and a
 * snapshot propagate it every time.
 * With every log record captured down to trace, no path, content, id or pseudonym reaches a log record or a detail
 * (GDR-NFR-3).
 * <p>
 * Names, ids, pseudonyms, paths and contents are generated, long enough to appear nowhere by chance; the reference
 * layout and the outcomes are the specified vocabulary and kept as literals.
 */
@EnableGeneratorController
@EnableTestLogger(rootLevel = TestLogLevel.TRACE)
@DisplayName("In-memory index (GDR-STORE-9)")
class StoreIndexTest {

    /** The attempts of every save and finalize. */
    private static final int ATTEMPTS = 3;

    /** A content above the bound of a blob the index reads. */
    private static final String OVERSIZED = "x".repeat(ExplicitSave.BLOB_LIMIT + 1);

    /** The fixed attestation of every save and finalize. */
    private static final Attestation ATTESTATION = Attestation.empty();

    @TempDir
    Path temp;

    /** The person directory of the writers, which knows the pseudonym of every caller the test creates. */
    private final TestPersonDirectory persons = new TestPersonDirectory();

    private static String word() {
        return Generators.strings("abcdefghijklmnopqrstuvwxyz", 12, 20).next();
    }

    private static String pseudonym() {
        return Generators.strings("abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789", 16, 24).next();
    }

    private static String content() {
        return Generators.letterStrings(24, 40).next();
    }

    private static <V> V value(StoreResult<V> result) {
        assertTrue(result.isOk(), () -> "accepted: " + result.detail());
        return Objects.requireNonNull(result.value(), "a success carries its value");
    }

    private static DocumentCollection collection(Kind kind) {
        return value(DocumentCollection.of("c" + word(), kind));
    }

    private static StoreConfiguration configuration(Duration interval) {
        Map<String, Object> tree = new LinkedHashMap<>();
        tree.put("save", Map.of("max-attempts", ATTEMPTS));
        tree.put("drafts", Map.of("expiry", Period.ofDays(Generators.integers(1, 90).next()).toString()));
        tree.put("fetch", Map.of("interval", interval.toString()));
        tree.put("signing", Map.of("key", word()));
        return value(StoreConfiguration.from(tree, RemotePolicy.localOnly()));
    }

    /** Writes a commit holding exactly the files onto a reference, forcing the reference. */
    private static ObjectId commit(Repository repository, String ref, Map<String, String> files,
            ObjectId... parents) {
        return commit(repository, ref, files, Map.of(), parents);
    }

    /** As {@link #commit(Repository, String, Map, ObjectId...)}, the named paths with the mode given for them. */
    private static ObjectId commit(Repository repository, String ref, Map<String, String> files,
            Map<String, FileMode> modes, ObjectId... parents) {
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            DirCache index = DirCache.newInCore();
            DirCacheBuilder builder = index.builder();
            for (Map.Entry<String, String> file : files.entrySet()) {
                var entry = new DirCacheEntry(file.getKey());
                entry.setFileMode(modes.getOrDefault(file.getKey(), FileMode.REGULAR_FILE));
                entry.setObjectId(
                        inserter.insert(Constants.OBJ_BLOB, file.getValue().getBytes(StandardCharsets.UTF_8)));
                builder.add(entry);
            }
            builder.finish();
            var commit = new CommitBuilder();
            var ident = new PersonIdent(pseudonym(), "");
            commit.setTreeId(index.writeTree(inserter));
            commit.setParentIds(parents);
            commit.setAuthor(ident);
            commit.setCommitter(ident);
            commit.setMessage(word());
            var id = inserter.insert(commit);
            inserter.flush();
            RefUpdate update = repository.updateRef(ref);
            update.setNewObjectId(id);
            update.setForceUpdate(true);
            var result = update.update();
            assertTrue(result == RefUpdate.Result.NEW || result == RefUpdate.Result.FORCED
                    || result == RefUpdate.Result.FAST_FORWARD, () -> "the fixture reference is written: " + result);
            return id;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Sets a reference to a commit the repository holds, whatever it pointed at. */
    private static void forceTo(Repository repository, String ref, ObjectId commit) {
        try {
            RefUpdate update = repository.updateRef(ref);
            update.setNewObjectId(commit);
            update.setForceUpdate(true);
            assertEquals(RefUpdate.Result.FORCED, update.update(), "the fixture reference is set back");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Deletes the loose object of a content, so that the repository lacks the blob. */
    private static void deleteBlob(Repository repository, String content) throws IOException {
        String id;
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            id = inserter.idFor(Constants.OBJ_BLOB, content.getBytes(StandardCharsets.UTF_8)).name();
        }
        Files.delete(repository.getDirectory().toPath().resolve("objects").resolve(id.substring(0, 2))
                .resolve(id.substring(2)));
    }

    private static void delete(Repository repository, String ref) throws IOException {
        RefUpdate update = repository.updateRef(ref);
        update.setForceUpdate(true);
        assertEquals(RefUpdate.Result.FORCED, update.delete(), "the fixture reference is deleted");
    }

    private static Map<String, String> merged(Map<String, String> base, Map<String, String> more) {
        Map<String, String> merged = new TreeMap<>(base);
        merged.putAll(more);
        return merged;
    }

    /** The entry value the {@link Recorder} returns for the files of a document. */
    private static String entry(Map<String, String> files) {
        return String.join("\n", new TreeMap<>(files).values());
    }

    /** The files of one document among the files of a tree. */
    private static Map<String, String> filesOf(DocumentKey key, Map<String, String> tree) {
        Map<String, String> own = new TreeMap<>();
        tree.forEach((path, text) -> {
            if (DocumentPaths.belongs(key, path)) {
                own.put(path, text);
            }
        });
        return own;
    }

    /** Every text a captured log record carries: message, parameters and the chain of its throwable. */
    private static List<String> logTexts() {
        List<String> texts = new ArrayList<>();
        for (LogRecord logRecord : List.copyOf(TestLoggerFactory.getTestHandler().getRecords())) {
            texts.add(String.valueOf(logRecord.getMessage()));
            Object[] parameters = logRecord.getParameters();
            if (parameters != null) {
                for (Object parameter : parameters) {
                    texts.add(String.valueOf(parameter));
                }
            }
            for (Throwable thrown = logRecord.getThrown(); thrown != null; thrown = thrown.getCause()) {
                texts.add(String.valueOf(thrown));
            }
        }
        return texts;
    }

    private static void assertNothingLeaks(@Nullable String detail, List<String> secrets) {
        List<String> texts = new ArrayList<>(logTexts());
        texts.add(String.valueOf(detail));
        for (String secret : secrets) {
            assertTrue(texts.stream().noneMatch(text -> text.contains(secret)),
                    () -> "a log record or the detail carries a path, a content, an id or a pseudonym");
        }
    }

    /**
     * A contributor that records every document it is called for and returns the contents of its files joined in path
     * order; it throws for a document holding a poisoned content, the exception message carrying that content.
     */
    private static final class Recorder implements IndexContributor<String> {

        private final List<DocumentKey> calls = Collections.synchronizedList(new ArrayList<>());
        private final List<String> sources = Collections.synchronizedList(new ArrayList<>());
        private volatile @Nullable String poison;
        private volatile @Nullable String unreadSuffix;
        private final List<Set<String>> handed = Collections.synchronizedList(new ArrayList<>());
        private final List<Set<String>> withheld = Collections.synchronizedList(new ArrayList<>());

        @Override
        public boolean reads(String path) {
            @Nullable String suffix = unreadSuffix;
            return suffix == null || !path.endsWith(suffix);
        }

        @Override
        public String contribute(Document document) {
            calls.add(document.key());
            sources.add(document.source());
            handed.add(Set.copyOf(document.files().keySet()));
            withheld.add(document.withheld());
            Map<String, String> files = new TreeMap<>();
            document.files().forEach((path, bytes) -> files.put(path, new String(bytes, StandardCharsets.UTF_8)));
            @Nullable String poisoned = poison;
            if (poisoned != null && files.containsValue(poisoned)) {
                throw new IllegalStateException(poisoned);
            }
            return entry(files);
        }

        List<DocumentKey> calls() {
            synchronized (calls) {
                return List.copyOf(calls);
            }
        }

        void reset() {
            calls.clear();
            sources.clear();
        }
    }

    /**
     * The repository of every test, on the remote: {@code main} with a finalized document and a finalized entry, a
     * working branch of a second document forked from {@code main}, and a collection branch with two entries and the
     * counter file.
     */
    private record Layout(DocumentCollection documents, DocumentCollection numbered, DocumentKey finalized,
    DocumentKey working, DocumentKey firstEntry, DocumentKey secondEntry, Map<String, String> main,
    Map<String, String> workingTree, Map<String, String> collectionTree, ObjectId mainTip) {

        String workingBranch() {
            return StoreReferences.target(working);
        }

        String collectionBranch() {
            return StoreReferences.target(firstEntry);
        }
    }

    private static Layout layout(Repository remote) {
        return layout(remote, collection(Kind.PER_DOCUMENT), collection(Kind.NUMBERED));
    }

    private static Layout layout(Repository remote, DocumentCollection documents, DocumentCollection numbered) {
        var finalized = value(DocumentKey.of(documents, Ulid.next()));
        var working = value(DocumentKey.of(documents, Ulid.next()));
        int number = Generators.integers(1, 9_999).next();
        var firstEntry = value(DocumentKey.of(numbered, "R-" + number));
        var secondEntry = value(DocumentKey.of(numbered, "R-" + (number + 10_000)));
        Map<String, String> main = new TreeMap<>();
        main.put(word() + ".txt", content());
        main.put(path(finalized, ".json"), content());
        main.put(path(finalized, "/" + word()), content());
        main.put(path(firstEntry, ".json"), content());
        var mainTip = commit(remote, StoreReferences.MAIN, main);
        var workingTree = merged(main, Map.of(path(working, ".json"), content()));
        commit(remote, StoreReferences.target(working), workingTree, mainTip);
        Map<String, String> collectionTree = new TreeMap<>(main);
        collectionTree.put(path(firstEntry, ".json"), content());
        collectionTree.put(path(secondEntry, ".json"), content());
        collectionTree.put(numbered.name() + "/" + DocumentPaths.COUNTER, content());
        commit(remote, StoreReferences.target(firstEntry), collectionTree, mainTip);
        return new Layout(documents, numbered, finalized, working, firstEntry, secondEntry, main, workingTree,
                collectionTree, mainTip);
    }

    private static String path(DocumentKey key, String suffix) {
        return key.collection().name() + "/" + key.id() + suffix;
    }

    /** The writer, its transport double and the index under test. */
    private record Fixture(StoreWriter writer, ScriptedRepositoryOperations operations, StoreIndex<String> index,
    Recorder recorder) implements AutoCloseable {

        Map<DocumentKey, String> entries(String source, DocumentCollection collection) {
            return index.entries(source, collection);
        }

        @Override
        public void close() {
            index.close();
            writer.close();
        }
    }

    private Fixture open(LocalRemote remote, Layout layout) {
        return open(remote, layout, Duration.ofMinutes(Generators.integers(1, 60).next()), new Recorder());
    }

    /** The writer and its index over another contributor than the recorder, which stays unused. */
    private Fixture open(LocalRemote remote, Layout layout, IndexContributor<String> contributor) {
        var opened = open(remote, layout, Duration.ofMinutes(Generators.integers(1, 60).next()), new Recorder());
        opened.index().close();
        Map<DocumentCollection, IndexContributor<String>> contributors = new LinkedHashMap<>();
        contributors.put(layout.documents(), contributor);
        contributors.put(layout.numbered(), contributor);
        return new Fixture(opened.writer(), opened.operations(), value(StoreIndex.open(opened.writer(), contributors)),
                opened.recorder());
    }

    private Fixture open(LocalRemote remote, Layout layout, Duration interval, Recorder recorder) {
        var storeRepository = new StoreRepository(word(), remote.uri().toString(), word(), null);
        var gitDir = temp.resolve(word() + ".git");
        var user = new TechnicalUser(word(), null, new UsernamePasswordCredentialsProvider(word(), word()));
        var operations = new ScriptedRepositoryOperations();
        var now = Instant.ofEpochSecond(Generators.integers(1_000_000_000, 2_000_000_000).next());
        var writer = value(StoreWriter.open(storeRepository, gitDir, user, configuration(interval), List.of(),
                new StoreProviders(TestKeys.ed25519().source(), persons, null), operations,
                Clock.fixed(now, ZoneOffset.UTC)));
        Map<DocumentCollection, IndexContributor<String>> contributors = new LinkedHashMap<>();
        contributors.put(layout.documents(), recorder);
        contributors.put(layout.numbered(), recorder);
        var index = value(StoreIndex.open(writer, contributors));
        return new Fixture(writer, operations, index, recorder);
    }

    /**
     * Writes a commit whose tree holds one file of the document at a blob id the repository lacks, onto a reference: a
     * source whose documents cannot be read.
     */
    private static ObjectId brokenCommit(Repository repository, String ref, String path, ObjectId parent) {
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            DirCache index = DirCache.newInCore();
            DirCacheBuilder builder = index.builder();
            var entry = new DirCacheEntry(path);
            entry.setFileMode(FileMode.REGULAR_FILE);
            entry.setObjectId(ObjectId.fromString(Generators.strings("0123456789abcdef", 40, 40).next()));
            builder.add(entry);
            builder.finish();
            var commit = new CommitBuilder();
            var ident = new PersonIdent(pseudonym(), "");
            commit.setTreeId(index.writeTree(inserter));
            commit.setParentIds(parent);
            commit.setAuthor(ident);
            commit.setCommitter(ident);
            commit.setMessage(word());
            var id = inserter.insert(commit);
            inserter.flush();
            RefUpdate update = repository.updateRef(ref);
            update.setNewObjectId(id);
            update.setForceUpdate(true);
            var result = update.update();
            assertTrue(result == RefUpdate.Result.NEW || result == RefUpdate.Result.FORCED
                    || result == RefUpdate.Result.FAST_FORWARD, () -> "the fixture reference is written: " + result);
            return id;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Nested
    @DisplayName("Per-source refresh (GDR-STORE-9)")
    class PerSource {

        @Test
        @DisplayName("GDR-STORE-9: an unreadable working branch keeps its entries, the other sources are fresh")
        void unreadableSourceKeepsItsEntries(@Remote LocalRemote remote) {
            var repository = remote.repository();
            var layout = layout(repository);
            var other = value(DocumentKey.of(layout.documents(), Ulid.next()));
            var otherBranch = StoreReferences.target(other);
            var otherTip = commit(repository, otherBranch,
                    merged(layout.main(), Map.of(path(other, ".json"), content())), layout.mainTip());
            var recorder = new Recorder();
            var events = new StoreEvents(updates -> {
                // no listeners in this test
            });
            Map<DocumentCollection, IndexContributor<String>> contributors = new LinkedHashMap<>();
            contributors.put(layout.documents(), recorder);
            contributors.put(layout.numbered(), recorder);
            String alias = word();

            try (var index = value(StoreIndex.open(alias, repository, events, contributors))) {
                var workingBefore = index.entries(layout.workingBranch(), layout.documents());
                var workingCommit = index.commitId(layout.workingBranch());
                boolean staleWhenBuilt = index.isStale();
                var broken = brokenCommit(repository, layout.workingBranch(), path(layout.working(), ".json"),
                        ObjectId.fromString(workingCommit.orElseThrow()));
                Map<String, String> mainNow = merged(layout.main(), Map.of(path(layout.finalized(), ".json"),
                        content()));
                var mainTip = commit(repository, StoreReferences.MAIN, mainNow, layout.mainTip());
                var otherText = content();
                var otherMoved = commit(repository, otherBranch,
                        merged(layout.main(), Map.of(path(other, ".json"), otherText)), otherTip);

                events.emit(List.of(new StoreEvents.Update(layout.workingBranch(), workingCommit.orElseThrow(),
                        broken.name())));

                assertAll(
                        () -> assertFalse(staleWhenBuilt, "an index that read every source is not stale"),
                        () -> assertTrue(index.isStale(), "GDR-STORE-22: an unread source makes the index stale"),
                        () -> assertEquals(workingBefore, index.entries(layout.workingBranch(), layout.documents()),
                                "the unreadable source keeps its previous entries"),
                        () -> assertEquals(workingCommit, index.commitId(layout.workingBranch()),
                                "at its previous commit"),
                        () -> assertEquals(Optional.of(mainTip.name()), index.commitId(StoreReferences.MAIN),
                                "main is published fresh"),
                        () -> assertEquals(entry(filesOf(layout.finalized(), mainNow)),
                                index.entries(StoreReferences.MAIN, layout.documents()).get(layout.finalized()),
                                "with its new entry"),
                        () -> assertEquals(Optional.of(otherMoved.name()), index.commitId(otherBranch),
                                "the other working branch is published fresh"),
                        () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                                GitStoreLogMessages.WARN.INDEX_SOURCE_UNREAD.resolveIdentifierString()),
                        () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN, "working branch"),
                        () -> assertNothingLeaks(null, List.of(layout.workingBranch(), layout.working().id(),
                                otherText)));
            }
        }

        @Test
        @DisplayName("GDR-STORE-9: a new source that cannot be read stays out of the index, the others are indexed")
        void unreadableNewSourceStaysOut(@Remote LocalRemote remote) {
            var repository = remote.repository();
            var layout = layout(repository);
            var other = value(DocumentKey.of(layout.documents(), Ulid.next()));
            var otherBranch = StoreReferences.target(other);
            brokenCommit(repository, otherBranch, path(other, ".json"), layout.mainTip());
            var recorder = new Recorder();
            var events = new StoreEvents(updates -> {
                // no listeners in this test
            });
            Map<DocumentCollection, IndexContributor<String>> contributors = new LinkedHashMap<>();
            contributors.put(layout.documents(), recorder);
            contributors.put(layout.numbered(), recorder);

            try (var index = value(StoreIndex.open(word(), repository, events, contributors))) {
                assertAll(
                        () -> assertFalse(index.sources().contains(otherBranch), "the unreadable source is left out"),
                        () -> assertTrue(index.sources().containsAll(Set.of(StoreReferences.MAIN,
                                layout.workingBranch(), layout.collectionBranch())), "every other source"),
                        () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                                GitStoreLogMessages.WARN.INDEX_SOURCE_UNREAD.resolveIdentifierString()));
            }
        }

        /**
         * A tree that ends inside its one entry, named as the directory of the collection so the walk's filter reaches
         * it: JGit 8.0.0 {@code CanonicalTreeParser} reads past its end ({@code ArrayIndexOutOfBoundsException}), which
         * the index converts into a {@code CorruptObjectException}, so the new source is unread instead of throwing.
         */
        @ParameterizedTest(name = "{0}")
        @EnumSource(TreeCut.class)
        @DisplayName("GDR-STORE-9: a new source whose tree ends inside an entry stays out of the index, no exception")
        void truncatedTreeNewSourceStaysOut(TreeCut shape, @Remote LocalRemote remote) throws Exception {
            var repository = remote.repository();
            var layout = layout(repository);
            var other = value(DocumentKey.of(layout.documents(), Ulid.next()));
            var otherBranch = StoreReferences.target(other);
            FixtureRefs.truncatedTreeCommit(repository, otherBranch, layout.documents().name(), word(), shape,
                    layout.mainTip());
            var recorder = new Recorder();
            var events = new StoreEvents(updates -> {
                // no listeners in this test
            });
            Map<DocumentCollection, IndexContributor<String>> contributors = new LinkedHashMap<>();
            contributors.put(layout.documents(), recorder);
            contributors.put(layout.numbered(), recorder);

            try (var index = value(assertDoesNotThrow(() -> StoreIndex.open(word(), repository, events,
                         contributors), "the open throws nothing"))) {
                assertAll(
                        () -> assertFalse(index.sources().contains(otherBranch), "the unreadable source is left out"),
                        () -> assertTrue(index.sources().contains(StoreReferences.MAIN), "main is indexed"),
                        () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                                GitStoreLogMessages.WARN.INDEX_SOURCE_UNREAD.resolveIdentifierString()),
                        () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                                CorruptObjectException.class.getName()));
            }
        }

        /**
         * A working branch moved onto a commit whose tree ends inside an entry: the changed paths are read through
         * {@code RepositoryReader.changes} of {@code git-core}, whose tree walk raises
         * {@code ArrayIndexOutOfBoundsException} there, which the index converts into a {@code CorruptObjectException},
         * so the source keeps its previous entries instead of the refresh throwing.
         */
        @ParameterizedTest(name = "{0}")
        @EnumSource(TreeCut.class)
        @DisplayName("GDR-STORE-9: a source moved onto a tree that ends inside an entry keeps its entries, no exception")
        void truncatedTreeMovedSourceKeepsItsEntries(TreeCut shape, @Remote LocalRemote remote) throws Exception {
            var repository = remote.repository();
            var layout = layout(repository);
            var recorder = new Recorder();
            var events = new StoreEvents(updates -> {
                // no listeners in this test
            });
            Map<DocumentCollection, IndexContributor<String>> contributors = new LinkedHashMap<>();
            contributors.put(layout.documents(), recorder);
            contributors.put(layout.numbered(), recorder);

            try (var index = value(StoreIndex.open(word(), repository, events, contributors))) {
                var workingBefore = index.entries(layout.workingBranch(), layout.documents());
                var workingCommit = index.commitId(layout.workingBranch()).orElseThrow();
                var truncated = FixtureRefs.truncatedTreeCommit(repository, layout.workingBranch(),
                        layout.documents().name(), word(), shape, ObjectId.fromString(workingCommit));

                assertDoesNotThrow(() -> events.emit(List.of(new StoreEvents.Update(layout.workingBranch(),
                        workingCommit, truncated.name()))), "the refresh throws nothing");

                assertAll(
                        () -> assertEquals(workingBefore, index.entries(layout.workingBranch(), layout.documents()),
                                "the unreadable source keeps its previous entries"),
                        () -> assertEquals(Optional.of(workingCommit), index.commitId(layout.workingBranch()),
                                "at its previous commit"),
                        () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                                CorruptObjectException.class.getName()));
            }
        }

        /**
         * A working branch moved onto a commit JGit 8.0.0 cannot parse, each shape of {@link MalformedObjects} with
         * the exception its parse raises: the read of the source parses the tip through {@code RepositoryReader}, which
         * converts every one of them into a {@code CorruptObjectException}, so the source keeps its previous entries
         * instead of the refresh throwing JGit's unchecked exception.
         */
        @ParameterizedTest(name = "{0}")
        @EnumSource(MalformedCommitShape.class)
        @DisplayName("GDR-STORE-9: a source moved onto a malformed commit keeps its entries, no exception")
        void malformedCommitMovedSourceKeepsItsEntries(MalformedCommitShape shape, @Remote LocalRemote remote)
                throws Exception {
            var repository = remote.repository();
            var layout = layout(repository);
            var events = new StoreEvents(updates -> {
                // no listeners in this test
            });

            try (var index = value(StoreIndex.open(word(), repository, events, contributors(layout)))) {
                var workingBefore = index.entries(layout.workingBranch(), layout.documents());
                var workingCommit = index.commitId(layout.workingBranch()).orElseThrow();
                var malformed = shape.write(repository, layout.mainTip());
                MalformedObjects.writeLooseRef(repository, layout.workingBranch(), malformed);

                assertDoesNotThrow(() -> events.emit(List.of(new StoreEvents.Update(layout.workingBranch(),
                        workingCommit, malformed.name()))), "the refresh throws nothing");

                assertAll(
                        () -> assertEquals(workingBefore, index.entries(layout.workingBranch(), layout.documents()),
                                "the unreadable source keeps its previous entries"),
                        () -> assertEquals(Optional.of(workingCommit), index.commitId(layout.workingBranch()),
                                "at its previous commit"),
                        () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                                CorruptObjectException.class.getName()));
            }
        }

        /**
         * A snapshot of a commit JGit 8.0.0 cannot parse: {@code RepositoryReader.snapshot} returns the passed-on
         * {@code FAILED} for every shape, so the snapshot is a result naming the class of the failure, never JGit's
         * unchecked exception.
         */
        @ParameterizedTest(name = "{0}")
        @EnumSource(MalformedCommitShape.class)
        @DisplayName("GDR-STORE-9: a snapshot of a malformed commit is the passed-on FAILED, no exception")
        void snapshotOfMalformedCommitFails(MalformedCommitShape shape, @Remote LocalRemote remote) throws Exception {
            var repository = remote.repository();
            var layout = layout(repository);
            var events = new StoreEvents(updates -> {
                // no listeners in this test
            });

            try (var index = value(StoreIndex.open(word(), repository, events, contributors(layout)))) {
                var malformed = shape.write(repository, layout.mainTip());

                var result = assertDoesNotThrow(() -> index.snapshot(malformed.name()), "the snapshot throws nothing");

                assertEquals(new StoreResult.PassedOn(GitOutcome.FAILED), result.outcome(),
                        "the malformed commit is the passed-on FAILED");
            }
        }

        /**
         * A snapshot of a commit whose tree ends inside an entry, named as the directory of a collection: the tree walk
         * of {@code RepositoryReader.snapshot} reads past its end, and the reader returns the passed-on {@code FAILED}.
         */
        @ParameterizedTest(name = "{0}")
        @EnumSource(TreeCut.class)
        @DisplayName("GDR-STORE-9: a snapshot of a commit whose tree ends inside an entry is the passed-on FAILED")
        void snapshotOfTruncatedTreeFails(TreeCut shape, @Remote LocalRemote remote) throws Exception {
            var repository = remote.repository();
            var layout = layout(repository);
            var events = new StoreEvents(updates -> {
                // no listeners in this test
            });

            try (var index = value(StoreIndex.open(word(), repository, events, contributors(layout)))) {
                var truncated = MalformedObjects.commit(repository,
                        MalformedObjects.truncatedTree(repository, layout.documents().name(), shape), "m",
                        layout.mainTip());

                var result = assertDoesNotThrow(() -> index.snapshot(truncated.name()), "the snapshot throws nothing");

                assertEquals(new StoreResult.PassedOn(GitOutcome.FAILED), result.outcome(),
                        "the truncated tree is the passed-on FAILED");
            }
        }

        @Test
        @DisplayName("GDR-STORE-9: a snapshot indexes the files of a document and tells a symbolic link, a gitlink and a file above 16 MiB beside them")
        void snapshotTellsWhatItDoesNotHandOver(@Remote LocalRemote remote) {
            var repository = remote.repository();
            var layout = layout(repository);
            var events = new StoreEvents(updates -> {
                // no listeners in this test
            });
            var link = path(layout.finalized(), "/" + word());
            var gitlink = path(layout.finalized(), "/" + word());
            var large = path(layout.finalized(), "/" + word());
            var tree = merged(layout.main(), Map.of(link, content(), gitlink, content(), large, OVERSIZED));
            var recorder = new Recorder();

            try (var index = direct(repository, layout, recorder, events)) {
                recorder.withheld.clear();
                var commit = commit(repository, Constants.R_HEADS + word(), tree,
                        Map.of(link, FileMode.SYMLINK, gitlink, FileMode.GITLINK), layout.mainTip());

                var snapshot = value(index.snapshot(commit.name()));

                assertAll(
                        () -> assertEquals(entry(filesOf(layout.finalized(), layout.main())),
                                snapshot.entries(layout.documents()).get(layout.finalized()),
                                "the files of the document, without the content of the three"),
                        () -> assertTrue(recorder.withheld.contains(Set.of(link, gitlink, large)),
                                () -> "the contributor is told the three paths: " + recorder.withheld.size()));
            }
        }

        @Test
        @DisplayName("GDR-STORE-22: a view is one published index and does not follow a later refresh")
        void viewIsOnePublishedIndex(@Remote LocalRemote remote) {
            var repository = remote.repository();
            var layout = layout(repository);
            var events = new StoreEvents(updates -> {
                // no listeners in this test
            });
            var absent = StoreReferences.target(value(DocumentKey.of(layout.documents(), Ulid.next())));

            try (var index = value(StoreIndex.open(word(), repository, events, contributors(layout)))) {
                var view = index.view();
                var before = index.commitId(layout.workingBranch()).orElseThrow();
                Map<String, String> movedTree = merged(layout.workingTree(), Map.of(path(layout.working(), ".json"),
                        content()));
                var moved = commit(repository, layout.workingBranch(), movedTree, ObjectId.fromString(before));
                events.emit(List.of(new StoreEvents.Update(layout.workingBranch(), before, moved.name())));

                var held = view.sourceEntries(layout.workingBranch(), layout.documents()).orElseThrow();
                var refreshed = index.view().sourceEntries(layout.workingBranch(), layout.documents()).orElseThrow();

                assertAll(
                        () -> assertEquals(index.sources(), view.sources(), "the sources of the index"),
                        () -> assertEquals(before, held.commitId(), "the view keeps the commit it was taken at"),
                        () -> assertEquals(entry(filesOf(layout.working(), layout.workingTree())),
                                held.entries().get(layout.working()), "with the entries read at it"),
                        () -> assertEquals(moved.name(), refreshed.commitId(), "a new view reads the refreshed index"),
                        () -> assertEquals(Optional.empty(), view.sourceEntries(absent, layout.documents()),
                                "empty for a source the view does not hold"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-9: sourceEntries reads the commit and the entries of a source from one published index")
        void sourceEntriesReadTogether(@Remote LocalRemote remote) {
            var repository = remote.repository();
            var layout = layout(repository);
            var recorder = new Recorder();
            var events = new StoreEvents(updates -> {
                // no listeners in this test
            });
            Map<DocumentCollection, IndexContributor<String>> contributors = new LinkedHashMap<>();
            contributors.put(layout.documents(), recorder);
            contributors.put(layout.numbered(), recorder);
            var absent = StoreReferences.target(value(DocumentKey.of(layout.documents(), Ulid.next())));

            try (var index = value(StoreIndex.open(word(), repository, events, contributors))) {
                var quiescent = index.sourceEntries(layout.workingBranch(), layout.documents()).orElseThrow();
                var before = index.commitId(layout.workingBranch()).orElseThrow();
                var entriesBefore = index.entries(layout.workingBranch(), layout.documents());
                Map<String, String> movedTree = merged(layout.workingTree(), Map.of(path(layout.working(), ".json"),
                        content()));
                var moved = commit(repository, layout.workingBranch(), movedTree, ObjectId.fromString(before));
                events.emit(List.of(new StoreEvents.Update(layout.workingBranch(), before, moved.name())));

                var refreshed = index.sourceEntries(layout.workingBranch(), layout.documents()).orElseThrow();

                assertAll(
                        () -> assertEquals(before, quiescent.commitId(),
                                "the commit of a quiescent index, as commitId returns it"),
                        () -> assertEquals(entry(filesOf(layout.working(), layout.workingTree())),
                                quiescent.entries().get(layout.working()), "the entries read at that commit"),
                        () -> assertEquals(entriesBefore, quiescent.entries(), "as entries returns them"),
                        () -> assertEquals(Optional.empty(), index.sourceEntries(absent, layout.documents()),
                                "empty for a source the index does not hold"),
                        () -> assertEquals(moved.name(), refreshed.commitId(), "the refreshed commit"),
                        () -> assertEquals(entry(filesOf(layout.working(), movedTree)),
                                refreshed.entries().get(layout.working()), "with the entries read at it"),
                        () -> assertEquals(index.entries(layout.workingBranch(), layout.documents()),
                                refreshed.entries(), "the same entries as entries returns"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-9: a new branch whose reference file is no reference marks the index stale")
        void damagedReferenceOfNewBranchMarksStale(@Remote LocalRemote remote) throws Exception {
            var repository = remote.repository();
            var layout = layout(repository);
            var other = value(DocumentKey.of(layout.documents(), Ulid.next()));
            var otherBranch = StoreReferences.target(other);
            var recorder = new Recorder();
            var events = new StoreEvents(updates -> {
                // no listeners in this test
            });
            Map<DocumentCollection, IndexContributor<String>> contributors = new LinkedHashMap<>();
            contributors.put(layout.documents(), recorder);
            contributors.put(layout.numbered(), recorder);

            try (var index = value(StoreIndex.open(word(), repository, events, contributors))) {
                boolean staleWhenBuilt = index.isStale();
                var otherTip = commit(repository, otherBranch,
                        merged(layout.main(), Map.of(path(other, ".json"), content())), layout.mainTip());
                var mainTip = commit(repository, StoreReferences.MAIN,
                        merged(layout.main(), Map.of(path(layout.finalized(), ".json"), content())),
                        layout.mainTip());
                var move = List.of(new StoreEvents.Update(StoreReferences.MAIN, layout.mainTip().name(),
                        mainTip.name()));
                Path file = repository.getDirectory().toPath().resolve(otherBranch);
                Files.writeString(file, "");

                events.emit(move);
                boolean staleWhenDamaged = index.isStale();
                var otherWhenDamaged = index.commitId(otherBranch);
                Files.writeString(file, otherTip.name() + "\n");
                events.emit(move);

                assertAll(
                        () -> assertFalse(staleWhenBuilt, "an index that read every source is not stale"),
                        () -> assertTrue(staleWhenDamaged,
                                "an index that could not list every branch does not answer as current"),
                        () -> assertEquals(Optional.empty(), otherWhenDamaged, "the branch is not indexed meanwhile"),
                        () -> assertFalse(index.isStale(), "the refresh after the repair read every source"),
                        () -> assertEquals(Optional.of(otherTip.name()), index.commitId(otherBranch),
                                "the branch is indexed at its tip"),
                        () -> assertEquals(Optional.of(mainTip.name()), index.commitId(StoreReferences.MAIN),
                                "main is published fresh"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-9: an operation that moves nothing marks a current index stale while a branch is no reference")
        void damagedReferenceMarksStaleWithoutAMove(@Remote LocalRemote remote) throws Exception {
            var repository = remote.repository();
            var layout = layout(repository);
            var recorder = new Recorder();
            var events = new StoreEvents(updates -> {
                // no listeners in this test
            });
            Map<DocumentCollection, IndexContributor<String>> contributors = new LinkedHashMap<>();
            contributors.put(layout.documents(), recorder);
            contributors.put(layout.numbered(), recorder);

            try (var index = value(StoreIndex.open(word(), repository, events, contributors))) {
                Path file = repository.getDirectory().toPath().resolve(StoreReferences.MAIN);
                boolean loose = Files.isRegularFile(file);
                events.emit(List.of());
                boolean staleWhenListed = index.isStale();
                Files.writeString(file, "");

                events.emit(List.of());
                boolean staleWhenDamaged = index.isStale();
                Files.writeString(file, layout.mainTip().name() + "\n");
                events.emit(List.of());

                assertAll(
                        () -> assertTrue(loose, "main is a loose reference of the repository"),
                        () -> assertFalse(staleWhenListed, "an operation that moved nothing leaves the index current"),
                        () -> assertTrue(staleWhenDamaged,
                                "an index whose branches cannot be listed does not answer as current"),
                        () -> assertFalse(index.isStale(), "the retry after the repair read every source"),
                        () -> assertEquals(Optional.of(layout.mainTip().name()),
                                index.commitId(StoreReferences.MAIN), "main is published at its commit"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-9: an operation a snapshot contributor makes marks the index stale while a branch is no reference")
        void damagedReferenceMarksStaleFromWithinASnapshot(@Remote LocalRemote remote) throws Exception {
            var repository = remote.repository();
            var layout = layout(repository);
            var events = new StoreEvents(updates -> {
                // no listeners in this test
            });
            Path file = repository.getDirectory().toPath().resolve(StoreReferences.MAIN);
            var nested = new AtomicBoolean();
            var damaging = new AtomicBoolean();
            IndexContributor<String> emitting = document -> {
                if (damaging.get()) {
                    // the file is damaged once the snapshot has resolved its commit
                    try {
                        Files.writeString(file, "");
                    } catch (IOException e) {
                        throw new UncheckedIOException(e);
                    }
                }
                if (nested.get()) {
                    // as a contributor whose fetch ends at the hold and moves nothing
                    events.emit(List.of());
                }
                return document.source();
            };
            Map<DocumentCollection, IndexContributor<String>> contributors = new LinkedHashMap<>();
            contributors.put(layout.documents(), emitting);
            contributors.put(layout.numbered(), emitting);

            try (var index = value(StoreIndex.open(word(), repository, events, contributors))) {
                nested.set(true);
                value(index.snapshot(layout.mainTip().name()));
                boolean staleWhenListed = index.isStale();
                damaging.set(true);

                value(index.snapshot(layout.mainTip().name()));
                boolean staleWhenDamaged = index.isStale();
                damaging.set(false);
                nested.set(false);
                Files.writeString(file, layout.mainTip().name() + "\n");
                events.emit(List.of());

                assertAll(
                        () -> assertFalse(staleWhenListed, "a nested operation that moved nothing leaves it current"),
                        () -> assertTrue(staleWhenDamaged,
                                "an index whose branches cannot be listed does not answer as current"),
                        () -> assertFalse(index.isStale(), "the retry after the repair read every source"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-9: an operation a refresh contributor makes keeps the index stale while a branch is no reference")
        void damagedReferenceMarksStaleFromWithinARefresh(@Remote LocalRemote remote) throws Exception {
            var repository = remote.repository();
            var layout = layout(repository);
            var events = new StoreEvents(updates -> {
                // no listeners in this test
            });
            Path file = repository.getDirectory().toPath().resolve(StoreReferences.MAIN);
            var damaging = new AtomicBoolean();
            var calls = new AtomicInteger();
            IndexContributor<String> emitting = document -> {
                if (damaging.get()) {
                    calls.incrementAndGet();
                    // the file is damaged once the refresh has listed the branches
                    try {
                        Files.writeString(file, "");
                    } catch (IOException e) {
                        throw new UncheckedIOException(e);
                    }
                    // as a contributor whose fetch ends at the hold and moves nothing
                    events.emit(List.of());
                }
                return document.source();
            };
            Map<DocumentCollection, IndexContributor<String>> contributors = new LinkedHashMap<>();
            contributors.put(layout.documents(), emitting);
            contributors.put(layout.numbered(), emitting);

            try (var index = value(StoreIndex.open(word(), repository, events, contributors))) {
                var mainTip = commit(repository, StoreReferences.MAIN,
                        merged(layout.main(), Map.of(path(layout.finalized(), ".json"), content())),
                        layout.mainTip());
                var move = List.of(new StoreEvents.Update(StoreReferences.MAIN, layout.mainTip().name(),
                        mainTip.name()));
                damaging.set(true);

                events.emit(move);
                boolean staleWhenDamaged = index.isStale();
                damaging.set(false);
                Files.writeString(file, mainTip.name() + "\n");
                events.emit(List.of());

                assertAll(
                        () -> assertTrue(calls.get() > 0, "the refresh called the contributor"),
                        () -> assertTrue(staleWhenDamaged,
                                "the refresh that published does not clear the mark of the failed listing"),
                        () -> assertFalse(index.isStale(), "the retry after the repair read every source"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-9: a branch whose reference file is no reference stays at its commit, not at the packed one")
        void damagedReferenceAboveAPackedEntryKeepsTheCommit(@Remote LocalRemote remote) throws Exception {
            var repository = remote.repository();
            var layout = layout(repository);
            var other = value(DocumentKey.of(layout.documents(), Ulid.next()));
            var otherBranch = StoreReferences.target(other);
            var older = commit(repository, otherBranch,
                    merged(layout.main(), Map.of(path(other, ".json"), content())), layout.mainTip());
            var packedRefs = repository.getDirectory().toPath().resolve("packed-refs");
            String header = Files.exists(packedRefs) ? "" : "# pack-refs with: peeled fully-peeled sorted \n";
            Files.writeString(packedRefs, header + older.name() + " " + otherBranch + "\n",
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            var newer = commit(repository, otherBranch,
                    merged(layout.main(), Map.of(path(other, ".json"), content())), older);
            var recorder = new Recorder();
            var events = new StoreEvents(updates -> {
                // no listeners in this test
            });
            Map<DocumentCollection, IndexContributor<String>> contributors = new LinkedHashMap<>();
            contributors.put(layout.documents(), recorder);
            contributors.put(layout.numbered(), recorder);

            try (var index = value(StoreIndex.open(word(), repository, events, contributors))) {
                boolean staleWhenBuilt = index.isStale();
                var otherWhenBuilt = index.commitId(otherBranch);
                var mainTip = commit(repository, StoreReferences.MAIN,
                        merged(layout.main(), Map.of(path(layout.finalized(), ".json"), content())),
                        layout.mainTip());
                var move = List.of(new StoreEvents.Update(StoreReferences.MAIN, layout.mainTip().name(),
                        mainTip.name()));
                Path file = repository.getDirectory().toPath().resolve(otherBranch);
                Files.writeString(file, "");

                events.emit(move);
                boolean staleWhenDamaged = index.isStale();
                var otherWhenDamaged = index.commitId(otherBranch);
                Files.writeString(file, newer.name() + "\n");
                events.emit(move);

                assertAll(
                        () -> assertFalse(staleWhenBuilt, "an index that read every source is not stale"),
                        () -> assertEquals(Optional.of(newer.name()), otherWhenBuilt,
                                "the branch is indexed at the commit of its reference file"),
                        () -> assertTrue(staleWhenDamaged,
                                "an index that could not list every branch does not answer as current"),
                        () -> assertEquals(Optional.of(newer.name()), otherWhenDamaged,
                                "the branch does not go back to the commit of packed-refs"),
                        () -> assertFalse(index.isStale(), "the refresh after the repair read every source"),
                        () -> assertEquals(Optional.of(newer.name()), index.commitId(otherBranch),
                                "the branch is still at its commit"),
                        () -> assertEquals(Optional.of(mainTip.name()), index.commitId(StoreReferences.MAIN),
                                "main is published fresh"));
            }
        }
    }

    /** Writes a draft of one file of the document and saves it. */
    private String save(StoreWriter writer, Author author, DocumentKey key, String path, String text) {
        var caller = persons.caller(author);
        value(writer.draft(caller, key, List.of(new GitTreeEdit.Put(path, text.getBytes(StandardCharsets.UTF_8))),
                word()));
        var saved = writer.save(caller, ATTESTATION, key, Map.of(), word());
        return assertInstanceOf(SaveResult.Saved.class, saved, () -> "saved: " + saved).commitId();
    }

    @Nested
    @DisplayName("Build and refresh (GDR-STORE-9)")
    class BuildAndRefresh {

        @Test
        @DisplayName("GDR-STORE-9: the index is built at start from main, the working and the collection branch")
        void buildsAtStart(@Remote LocalRemote remote) {
            var layout = layout(remote.repository());

            try (var fixture = open(remote, layout)) {
                assertAll(
                        () -> assertEquals(Set.of(StoreReferences.MAIN, layout.workingBranch(),
                                layout.collectionBranch()), fixture.index().sources(), "the three source branches"),
                        () -> assertEquals(Optional.of(layout.mainTip().name()),
                                fixture.index().commitId(StoreReferences.MAIN), "main indexed at its tip"),
                        () -> assertEquals(Map.of(layout.finalized(), entry(filesOf(layout.finalized(), layout.main()))),
                                fixture.entries(StoreReferences.MAIN, layout.documents()),
                                "main holds the finalized document, its file and its directory"),
                        () -> assertEquals(Map.of(layout.firstEntry(),
                                        entry(filesOf(layout.firstEntry(), layout.main()))),
                                fixture.entries(StoreReferences.MAIN, layout.numbered()), "the finalized entry"),
                        () -> assertEquals(Map.of(layout.working(),
                                        entry(filesOf(layout.working(), layout.workingTree()))),
                                fixture.entries(layout.workingBranch(), layout.documents()),
                                "the working branch holds its one document, not the finalized one"),
                        () -> assertEquals(Map.of(layout.firstEntry(),
                                        entry(filesOf(layout.firstEntry(), layout.collectionTree())), layout.secondEntry(),
                                        entry(filesOf(layout.secondEntry(), layout.collectionTree()))),
                                fixture.entries(layout.collectionBranch(), layout.numbered()),
                                "the collection branch holds both entries; the counter file is no document"),
                        () -> assertEquals(Map.of(), fixture.entries(layout.collectionBranch(), layout.documents()),
                                "a collection branch holds no other collection"),
                        () -> assertTrue(fixture.recorder().sources.contains(StoreReferences.MAIN),
                                "the contributor is told the source"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-9: after a save only the changed document is re-read")
        void saveReReadsOnlyTheChangedDocument(@Remote LocalRemote remote) {
            var layout = layout(remote.repository());
            var author = Author.of(pseudonym());
            var workingText = content();
            var entryText = content();

            try (var fixture = open(remote, layout)) {
                fixture.recorder().reset();
                var workingCommit = save(fixture.writer(), author, layout.working(), path(layout.working(), ".json"),
                        workingText);
                var afterWorkingSave = fixture.recorder().calls();
                fixture.recorder().reset();
                var entryCommit = save(fixture.writer(), author, layout.secondEntry(),
                        path(layout.secondEntry(), ".json"), entryText);

                assertAll(
                        () -> assertEquals(List.of(layout.working()), afterWorkingSave,
                                "the save of the document re-read that document only"),
                        () -> assertEquals(List.of(layout.secondEntry()), fixture.recorder().calls(),
                                "the save of the entry re-read that entry only"),
                        () -> assertEquals(Optional.of(workingCommit), fixture.index().commitId(layout.workingBranch()),
                                "the working branch at the save commit"),
                        () -> assertEquals(Optional.of(entryCommit), fixture.index().commitId(layout.collectionBranch()),
                                "the collection branch at the save commit"),
                        () -> assertEquals(Map.of(layout.working(), workingText),
                                fixture.entries(layout.workingBranch(), layout.documents()), "the saved document"),
                        () -> assertEquals(entryText,
                                fixture.entries(layout.collectionBranch(), layout.numbered()).get(layout.secondEntry()),
                                "the saved entry"),
                        () -> assertEquals(entry(filesOf(layout.firstEntry(), layout.collectionTree())),
                                fixture.entries(layout.collectionBranch(), layout.numbered()).get(layout.firstEntry()),
                                "the other entry is kept"),
                        () -> assertNothingLeaks(null, List.of(author.pseudonym(), workingText, entryText,
                                path(layout.working(), ".json"), path(layout.secondEntry(), ".json"))));
            }
        }

        @Test
        @DisplayName("GDR-STORE-9: after a finalize main holds the finalized document")
        void finalizeRefreshesMain(@Remote LocalRemote remote) {
            var layout = layout(remote.repository());

            try (var fixture = open(remote, layout)) {
                var version = value(fixture.writer().finalizeVersion(persons.caller(pseudonym()), ATTESTATION, layout.working()));

                assertAll(
                        () -> assertEquals(Optional.of(version.commitId()),
                                fixture.index().commitId(StoreReferences.MAIN), "main at the version commit"),
                        () -> assertEquals(Set.of(layout.finalized(), layout.working()),
                                fixture.entries(StoreReferences.MAIN, layout.documents()).keySet(),
                                "the finalized and the newly finalized document"),
                        () -> assertEquals(entry(filesOf(layout.working(), layout.workingTree())),
                                fixture.entries(StoreReferences.MAIN, layout.documents()).get(layout.working()),
                                "the value of the finalized document"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-9: after a fetch the index holds a change made outside the store and drops a gone branch")
        void fetchRefreshes(@Remote LocalRemote remote) throws Exception {
            var layout = layout(remote.repository());

            try (var fixture = open(remote, layout)) {
                var added = value(DocumentKey.of(layout.documents(), Ulid.next()));
                var addedFiles = Map.of(path(added, ".json"), content());
                var outside = commit(remote.repository(), StoreReferences.MAIN, merged(layout.main(), addedFiles),
                        layout.mainTip());
                delete(remote.repository(), layout.workingBranch());

                var moved = value(fixture.writer().fetch());

                assertAll(
                        () -> assertEquals(List.of(layout.workingBranch(), StoreReferences.MAIN).stream().sorted()
                                .toList(), moved, "the moved references, sorted"),
                        () -> assertEquals(Optional.of(outside.name()), fixture.index().commitId(StoreReferences.MAIN),
                                "main at the outside commit"),
                        () -> assertEquals(entry(addedFiles),
                                fixture.entries(StoreReferences.MAIN, layout.documents()).get(added),
                                "the document added outside the store"),
                        () -> assertFalse(fixture.index().sources().contains(layout.workingBranch()),
                                "the pruned working branch is dropped"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-9: a closed index is no longer refreshed")
        void closedIndexIsNotRefreshed(@Remote LocalRemote remote) {
            var layout = layout(remote.repository());

            try (var fixture = open(remote, layout)) {
                fixture.index().close();
                commit(remote.repository(), StoreReferences.MAIN,
                        merged(layout.main(), Map.of(word() + ".txt", content())), layout.mainTip());

                value(fixture.writer().fetch());

                assertEquals(Optional.of(layout.mainTip().name()), fixture.index().commitId(StoreReferences.MAIN),
                        "main stays at the commit it was indexed at");
            }
        }
    }

    @Nested
    @DisplayName("Periodic fetch (GDR-STORE-9)")
    class PeriodicFetch {

        /** A test executor that records the schedule and runs nothing on its own; the test runs the command. */
        private static final class RecordingExecutor extends ScheduledThreadPoolExecutor {

            private @Nullable Runnable command;
            private long initialDelay;
            private long delay;
            private @Nullable TimeUnit unit;

            RecordingExecutor() {
                super(1);
            }

            @Override
            public ScheduledFuture<?> scheduleWithFixedDelay(Runnable task, long initial, long between,
                    TimeUnit timeUnit) {
                this.command = task;
                this.initialDelay = initial;
                this.delay = between;
                this.unit = timeUnit;
                return super.schedule(() -> {
                    // never runs within the test: the test runs the recorded command itself
                }, 1, TimeUnit.DAYS);
            }

            void runOnce() {
                Objects.requireNonNull(command, "a command was scheduled").run();
            }
        }

        @Test
        @DisplayName("GDR-STORE-9: the periodic fetch runs at fetch.interval and picks up a change made outside")
        void periodicFetchPicksUpOutsideChange(@Remote LocalRemote remote) {
            var layout = layout(remote.repository());
            var interval = Duration.ofSeconds(Generators.integers(1, 3_600).next());
            var executor = new RecordingExecutor();

            try (var fixture = open(remote, layout, interval, new Recorder())) {
                var future = fixture.writer().schedules().fetchPeriodically(executor);
                var outside = commit(remote.repository(), StoreReferences.MAIN,
                        merged(layout.main(), Map.of(word() + ".txt", content())), layout.mainTip());

                executor.runOnce();
                boolean doneBefore = future.isDone();
                boolean cancelled = future.cancel();

                assertAll(
                        () -> assertNotNull(future, "the schedule"),
                        () -> assertFalse(doneBefore, "the schedule runs until it is cancelled"),
                        () -> assertTrue(cancelled, "the schedule is cancelled"),
                        () -> assertTrue(future.isDone(), "the cancelled schedule is done"),
                        () -> assertEquals(TimeUnit.NANOSECONDS, executor.unit, "in nanoseconds"),
                        () -> assertEquals(interval.toNanos(), executor.initialDelay, "first run one interval on"),
                        () -> assertEquals(interval.toNanos(), executor.delay, "then every interval"),
                        () -> assertEquals(Optional.of(outside.name()), fixture.index().commitId(StoreReferences.MAIN),
                                "the index holds the outside change"));
            } finally {
                executor.shutdownNow();
            }
        }

        @Test
        @DisplayName("GDR-STORE-9: a failed periodic fetch is logged and never ends the schedule")
        void failedPeriodicFetchIsLogged(@Remote LocalRemote remote) {
            var layout = layout(remote.repository());
            var executor = new RecordingExecutor();

            try (var fixture = open(remote, layout, Duration.ofMinutes(1), new Recorder())) {
                fixture.writer().schedules().fetchPeriodically(executor);
                fixture.operations().failFetch(GitOutcome.UNREACHABLE);

                assertDoesNotThrow(executor::runOnce, "the failure does not escape the scheduled run");
                var outside = commit(remote.repository(), StoreReferences.MAIN,
                        merged(layout.main(), Map.of(word() + ".txt", content())), layout.mainTip());
                executor.runOnce();

                assertAll(
                        () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                                GitStoreLogMessages.WARN.PERIODIC_FETCH_FAILED.resolveIdentifierString()),
                        () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                                GitOutcome.UNREACHABLE.name()),
                        () -> assertEquals(Optional.of(outside.name()), fixture.index().commitId(StoreReferences.MAIN),
                                "the next run fetches again"));
            } finally {
                executor.shutdownNow();
            }
        }
    }

    @Nested
    @DisplayName("Snapshot (GDR-STORE-9)")
    class Snapshots {

        @Test
        @DisplayName("GDR-STORE-9: a snapshot of a version or a commit leaves the current index unchanged")
        void snapshotLeavesCurrentUnchanged(@Remote LocalRemote remote) {
            var layout = layout(remote.repository());
            var author = Author.of(pseudonym());
            var later = content();

            try (var fixture = open(remote, layout)) {
                var first = value(fixture.writer().finalizeVersion(persons.caller(author), ATTESTATION, layout.working()));
                save(fixture.writer(), author, layout.working(), path(layout.working(), ".json"), later);
                var second = value(fixture.writer().finalizeVersion(persons.caller(author), ATTESTATION, layout.working()));
                var sourcesBefore = fixture.index().sources();
                var firstValue = entry(filesOf(layout.working(), layout.workingTree()));
                var shortName = first.reference().substring(StoreReferences.GIT_TAGS.length());

                var byShortName = value(fixture.index().snapshot(shortName));
                var byFullName = value(fixture.index().snapshot(first.reference()));
                var byCommit = value(fixture.index().snapshot(first.commitId()));
                var missing = fixture.index().snapshot(shortName + "0");

                assertAll(
                        () -> assertEquals(first.commitId(), byShortName.commitId(), "the version's commit"),
                        () -> assertEquals(firstValue, byShortName.entries(layout.documents()).get(layout.working()),
                                "the document as finalized in v1"),
                        () -> assertEquals(byShortName, byFullName,
                                "the full reference name builds the same snapshot"),
                        () -> assertEquals(byShortName, byCommit, "the commit builds the same snapshot"),
                        () -> assertEquals(Set.of(layout.finalized(), layout.working()),
                                byShortName.entries(layout.documents()).keySet(), "indexed as main is"),
                        () -> assertEquals(Optional.of(second.commitId()),
                                fixture.index().commitId(StoreReferences.MAIN), "the current main is unchanged"),
                        () -> assertEquals(later,
                                fixture.entries(StoreReferences.MAIN, layout.documents()).get(layout.working()),
                                "the current value is the second finalize"),
                        () -> assertEquals(sourcesBefore, fixture.index().sources(), "the current sources"),
                        () -> assertEquals(new StoreResult.PassedOn(GitOutcome.NOT_FOUND), missing.outcome(),
                                "a missing version"),
                        () -> assertNothingLeaks(missing.detail(), List.of(shortName + "0", later)));
            }
        }
    }

    @Nested
    @DisplayName("Contributor failure (GDR-STORE-9, GDR-NFR-3)")
    class ContributorFailure {

        @Test
        @DisplayName("GDR-STORE-9: a contributor throwing while the index is opened propagates; the writer goes on")
        void throwingContributorPropagatesFromOpen(@Remote LocalRemote remote) {
            var layout = layout(remote.repository());
            var recorder = new Recorder();
            String poison = Objects.requireNonNull(layout.collectionTree().get(path(layout.secondEntry(), ".json")));
            recorder.poison = poison;
            var storeRepository = new StoreRepository(word(), remote.uri().toString(), word(), null);
            var user = new TechnicalUser(word(), null, new UsernamePasswordCredentialsProvider(word(), word()));
            var now = Instant.ofEpochSecond(Generators.integers(1_000_000_000, 2_000_000_000).next());
            Map<DocumentCollection, IndexContributor<String>> contributors = new LinkedHashMap<>();
            contributors.put(layout.documents(), recorder);
            contributors.put(layout.numbered(), recorder);

            try (var writer = value(StoreWriter.open(storeRepository, temp.resolve(word() + ".git"), user,
                         configuration(Duration.ofMinutes(1)), List.of(),
                         new StoreProviders(TestKeys.ed25519().source(), persons, null),
                         new ScriptedRepositoryOperations(), Clock.fixed(now, ZoneOffset.UTC)))) {
                var failure = assertThrows(IllegalStateException.class, () -> StoreIndex.open(writer, contributors),
                        "the exception of the contributor leaves open");
                recorder.reset();
                var commit = save(writer, Author.of(pseudonym()), layout.working(), path(layout.working(), ".json"),
                        content());

                assertAll(
                        () -> assertEquals(poison, failure.getMessage(), "the contributor's own exception"),
                        () -> assertNotNull(commit, "the writer saves after the failed open"),
                        () -> assertEquals(List.of(), recorder.calls(),
                                "the index that was not returned observes the writer no longer"),
                        () -> assertNothingLeaks(null, List.of(poison, layout.secondEntry().id(),
                                path(layout.secondEntry(), ".json"))));
            }
        }

        @Test
        @DisplayName("GDR-STORE-9: a contributor throwing after a save propagates once; the document waits for new content")
        void throwingContributorPropagatesFromTheSave(@Remote LocalRemote remote) throws Exception {
            var layout = layout(remote.repository());
            var author = Author.of(pseudonym());
            var text = content();
            var changed = content();

            try (var fixture = open(remote, layout)) {
                fixture.recorder().poison = text;
                var entriesBefore = fixture.entries(layout.workingBranch(), layout.documents());
                var writer = fixture.writer();
                var key = layout.working();
                var file = path(key, ".json");
                var failure = assertThrows(IllegalStateException.class,
                        () -> save(writer, author, key, file, text),
                        "the exception of the contributor reaches the caller of the save");
                var entriesAfterFailure = fixture.entries(layout.workingBranch(), layout.documents());
                var savedTip = Objects.requireNonNull(remote.repository().exactRef(layout.workingBranch()),
                        "the save was pushed").getObjectId().name();
                fixture.recorder().reset();
                var nothingMoved = assertDoesNotThrow(writer::fetch, "the next operation does not throw again");
                var callsAfterRetry = fixture.recorder().calls();
                var entriesAfterRetry = fixture.entries(layout.workingBranch(), layout.documents());
                var commitAfterRetry = fixture.index().commitId(layout.workingBranch());
                var retried = save(writer, author, key, file, changed);

                assertAll(
                        () -> assertEquals(text, failure.getMessage(), "the contributor's own exception"),
                        () -> assertEquals(entriesBefore, entriesAfterFailure, "the previous index stays published"),
                        () -> assertEquals(List.of(), value(nothingMoved), "the save commit was pushed and mirrored"),
                        () -> assertEquals(List.of(), callsAfterRetry,
                                "the contributor is not called again for the unchanged content"),
                        () -> assertEquals(entriesBefore, entriesAfterRetry,
                                "the failing document keeps its previous entry"),
                        () -> assertEquals(Optional.of(savedTip), commitAfterRetry,
                                "the working branch is published at the save commit by the next operation"),
                        () -> assertEquals(Map.of(layout.working(), changed),
                                fixture.entries(layout.workingBranch(), layout.documents()),
                                "a changed content calls the contributor again"),
                        () -> assertEquals(Optional.of(retried), fixture.index().commitId(layout.workingBranch()),
                                "at the commit of the changed content"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-9: a contributor throwing for one new document on main holds back that document only")
        void throwingContributorHoldsBackOneNewDocumentOnMain(@Remote LocalRemote remote) {
            var layout = layout(remote.repository());
            var poison = content();
            var failing = value(DocumentKey.of(layout.documents(), Ulid.next()));
            var other = value(DocumentKey.of(layout.documents(), Ulid.next()));
            Map<String, String> otherFiles = Map.of(path(other, ".json"), content());

            try (var fixture = open(remote, layout)) {
                fixture.recorder().poison = poison;
                var outside = commit(remote.repository(), StoreReferences.MAIN,
                        merged(merged(layout.main(), otherFiles), Map.of(path(failing, ".json"), poison)),
                        layout.mainTip());
                var writer = fixture.writer();
                fixture.recorder().reset();

                var failure = assertThrows(IllegalStateException.class, writer::fetch,
                        "the exception of the contributor reaches the caller of the fetch");
                var mainAfterFailure = fixture.index().commitId(StoreReferences.MAIN);
                var nothingMoved = assertDoesNotThrow(writer::fetch, "the next operation does not throw again");
                var callsAfterRetry = fixture.recorder().calls();
                var mainAfterRetry = fixture.index().commitId(StoreReferences.MAIN);
                var entriesAfterRetry = fixture.entries(StoreReferences.MAIN, layout.documents());

                assertAll(
                        () -> assertEquals(poison, failure.getMessage(), "the contributor's own exception"),
                        () -> assertEquals(Optional.of(layout.mainTip().name()), mainAfterFailure,
                                "the previous index stays published after the failure"),
                        () -> assertEquals(List.of(), value(nothingMoved), "the next fetch moves nothing"),
                        () -> assertEquals(1, Collections.frequency(callsAfterRetry, failing),
                                "the contributor is called once for the failing content"),
                        () -> assertEquals(Optional.of(outside.name()), mainAfterRetry,
                                "main is published at its new tip by the next operation"),
                        () -> assertEquals(entry(otherFiles), entriesAfterRetry.get(other),
                                "with the other new document"),
                        () -> assertFalse(entriesAfterRetry.containsKey(failing),
                                "the failing new document stays out"));
            }
        }

        /**
         * The document {@link #throwingContributorHoldsBackOneNewDocumentOnMain} holds back, on a main that moves
         * again: the finalize of another document is a new commit of the source, which calls the contributor once
         * more; while main stays there, the document is skipped; a changed content of the document indexes it.
         */
        @Test
        @DisplayName("GDR-STORE-9: a finalize of another document retries the held-back document once; changed content indexes it")
        void finalizeOfAnotherDocumentRetriesTheHeldBackDocument(@Remote LocalRemote remote) throws Exception {
            var layout = layout(remote.repository());
            var poison = content();
            var changed = content();
            var failing = value(DocumentKey.of(layout.documents(), Ulid.next()));
            var other = value(DocumentKey.of(layout.documents(), Ulid.next()));
            Map<String, String> otherFiles = Map.of(path(other, ".json"), content());

            try (var fixture = open(remote, layout)) {
                fixture.recorder().poison = poison;
                commit(remote.repository(), StoreReferences.MAIN,
                        merged(merged(layout.main(), otherFiles), Map.of(path(failing, ".json"), poison)),
                        layout.mainTip());
                var writer = fixture.writer();
                assertThrows(IllegalStateException.class, writer::fetch, "the first refresh records the document");
                assertDoesNotThrow(writer::fetch, "the next operation publishes main without the document");
                fixture.recorder().reset();
                var caller = persons.caller(pseudonym());
                var otherDocument = layout.working();
                var retried = assertThrows(IllegalStateException.class,
                        () -> writer.finalizeVersion(caller, ATTESTATION, otherDocument),
                        "the finalize of another document moves main, which retries the failing document once");
                var callsOfFinalize = fixture.recorder().calls();
                fixture.recorder().reset();
                assertDoesNotThrow(writer::fetch, "the operation after the retry does not throw again");
                var callsAfterFinalize = fixture.recorder().calls();
                var mainAfterFinalize = fixture.index().commitId(StoreReferences.MAIN);
                var finalizedMain = remote.repository().resolve(StoreReferences.MAIN).name();
                var entriesAfterFinalize = fixture.entries(StoreReferences.MAIN, layout.documents());
                var author = Author.of(pseudonym());
                save(writer, author, failing, path(failing, ".json"), changed);
                value(writer.finalizeVersion(persons.caller(author), ATTESTATION, failing));

                assertAll(
                        () -> assertEquals(poison, retried.getMessage(), "the retry throws the contributor's exception"),
                        () -> assertEquals(1, Collections.frequency(callsOfFinalize, failing),
                                "a new commit of main retries the failing document once"),
                        () -> assertFalse(callsAfterFinalize.contains(failing),
                                "the contributor is not called again while main stays at that commit"),
                        () -> assertEquals(Optional.of(finalizedMain), mainAfterFinalize,
                                "the finalize of another document is indexed"),
                        () -> assertEquals(Set.of(layout.finalized(), other, layout.working()),
                                entriesAfterFinalize.keySet(), "main holds every document but the failing one"),
                        () -> assertEquals(changed,
                                fixture.entries(StoreReferences.MAIN, layout.documents()).get(failing),
                                "a changed content of the failing document calls the contributor again"));
            }
        }

        /**
         * A document whose contributor threw, on a source that then gets a commit leaving every file of the document
         * as it was: no changed path names the document, and its blob ids equal the record, so only the commit of the
         * source tells the refresh to call the contributor again. The contributor accepts the content now, so the
         * document is indexed with the content it failed with.
         */
        @Test
        @DisplayName("GDR-STORE-9: a new commit of the source retries a failed document whose files are unchanged")
        void newCommitOfTheSourceRetriesTheFailedDocument(@Remote LocalRemote remote) {
            var layout = layout(remote.repository());
            var poison = content();
            var failing = value(DocumentKey.of(layout.documents(), Ulid.next()));
            var failingTree = merged(layout.main(), Map.of(path(failing, ".json"), poison));

            try (var fixture = open(remote, layout)) {
                fixture.recorder().poison = poison;
                var failedAt = commit(remote.repository(), StoreReferences.MAIN, failingTree, layout.mainTip());
                var writer = fixture.writer();
                assertThrows(IllegalStateException.class, writer::fetch, "the contributor throws for the document");
                assertDoesNotThrow(writer::fetch, "the next operation skips the recorded document");
                fixture.recorder().reset();
                assertDoesNotThrow(writer::fetch, "an operation that leaves the source where it is");
                var callsWithoutMove = fixture.recorder().calls();
                var entriesWithoutMove = fixture.entries(StoreReferences.MAIN, layout.documents());
                fixture.recorder().poison = null;
                var moved = commit(remote.repository(), StoreReferences.MAIN,
                        merged(failingTree, Map.of(word() + ".txt", content())), failedAt);
                fixture.recorder().reset();

                assertDoesNotThrow(writer::fetch, "the retried contributor accepts the unchanged content");
                var callsOfRetry = fixture.recorder().calls();
                fixture.recorder().reset();
                assertDoesNotThrow(writer::fetch, "the record is gone");

                assertAll(
                        () -> assertFalse(callsWithoutMove.contains(failing),
                                "no retry while the source stays at the commit the document failed at"),
                        () -> assertFalse(entriesWithoutMove.containsKey(failing), "the failing new document stays out"),
                        () -> assertEquals(1, Collections.frequency(callsOfRetry, failing),
                                "the new commit of the source calls the contributor once, the blob ids unchanged"),
                        () -> assertEquals(poison,
                                fixture.entries(StoreReferences.MAIN, layout.documents()).get(failing),
                                "the document is indexed with the content it failed with"),
                        () -> assertEquals(Optional.of(moved.name()), fixture.index().commitId(StoreReferences.MAIN),
                                "main is published at its new tip"),
                        () -> assertFalse(fixture.recorder().calls().contains(failing),
                                "a document without a record is not called again while nothing changes"));
            }
        }

        /**
         * A contributor that throws again on the retry: the operation that mirrors the new commit of the source gets
         * the exception once, the document is recorded at that commit, and the operation after it skips the document
         * and publishes the source, as after the first failure.
         */
        @Test
        @DisplayName("GDR-STORE-9: a contributor that throws again on the retry costs one operation, as before")
        void retryThatThrowsAgainCostsOneOperation(@Remote LocalRemote remote) {
            var layout = layout(remote.repository());
            var poison = content();
            var failing = value(DocumentKey.of(layout.documents(), Ulid.next()));
            var other = value(DocumentKey.of(layout.documents(), Ulid.next()));
            var failingTree = merged(layout.main(), Map.of(path(failing, ".json"), poison));
            Map<String, String> otherFiles = Map.of(path(other, ".json"), content());

            try (var fixture = open(remote, layout)) {
                fixture.recorder().poison = poison;
                var failedAt = commit(remote.repository(), StoreReferences.MAIN, failingTree, layout.mainTip());
                var writer = fixture.writer();
                assertThrows(IllegalStateException.class, writer::fetch, "the contributor throws for the document");
                assertDoesNotThrow(writer::fetch, "the next operation skips the recorded document");
                var moved = commit(remote.repository(), StoreReferences.MAIN, merged(failingTree, otherFiles),
                        failedAt);
                fixture.recorder().reset();

                var again = assertThrows(IllegalStateException.class, writer::fetch,
                        "the retry reaches the caller of the operation that mirrored the new commit");
                var callsOfRetry = fixture.recorder().calls();
                var mainAfterRetry = fixture.index().commitId(StoreReferences.MAIN);
                fixture.recorder().reset();
                assertDoesNotThrow(writer::fetch, "the operation after the retry does not throw again");

                assertAll(
                        () -> assertEquals(poison, again.getMessage(), "the contributor's own exception"),
                        () -> assertEquals(1, Collections.frequency(callsOfRetry, failing), "one retry"),
                        () -> assertEquals(Optional.of(failedAt.name()), mainAfterRetry,
                                "the index of the failed retry stays at the commit it was published at"),
                        () -> assertFalse(fixture.recorder().calls().contains(failing),
                                "the document recorded again is skipped at the commit it failed at"),
                        () -> assertEquals(Optional.of(moved.name()), fixture.index().commitId(StoreReferences.MAIN),
                                "one operation later main is published at its new tip"),
                        () -> assertEquals(entry(otherFiles),
                                fixture.entries(StoreReferences.MAIN, layout.documents()).get(other),
                                "with the other new document"),
                        () -> assertFalse(fixture.entries(StoreReferences.MAIN, layout.documents())
                                .containsKey(failing), "the failing document stays out"));
            }
        }

        /**
         * Two documents recorded as failed on one source, which then gets a new commit: the retry of the first one the
         * refresh reaches is accepted, the retry of the other throws and ends the refresh, which publishes nothing. The
         * accepted document keeps its record until an index is published, so the next refresh calls its contributor
         * again and publishes its entry, although no changed path names it.
         */
        @Test
        @DisplayName("GDR-STORE-9: a retry accepted in a refresh that another document ends is made again and published")
        void acceptedRetryOfAnEndedRefreshIsMadeAgain(@Remote LocalRemote remote) {
            var layout = layout(remote.repository());
            var first = value(DocumentKey.of(layout.documents(), Ulid.next()));
            var second = value(DocumentKey.of(layout.documents(), Ulid.next()));
            var failing = Set.of(first, second);
            var failingTree = merged(layout.main(),
                    Map.of(path(first, ".json"), content(), path(second, ".json"), content()));
            // the number of calls for the two documents the contributor accepts before it throws for the next one
            var accepts = new AtomicInteger();
            List<DocumentKey> accepted = Collections.synchronizedList(new ArrayList<>());
            IndexContributor<String> contributor = document -> {
                if (failing.contains(document.key())) {
                    if (accepts.getAndUpdate(left -> Math.max(0, left - 1)) == 0) {
                        throw new IllegalStateException(document.key().id());
                    }
                    accepted.add(document.key());
                }
                return document.key().id();
            };

            try (var fixture = open(remote, layout, contributor)) {
                var failedAt = commit(remote.repository(), StoreReferences.MAIN, failingTree, layout.mainTip());
                var writer = fixture.writer();
                assertThrows(IllegalStateException.class, writer::fetch, "the first document is recorded");
                assertThrows(IllegalStateException.class, writer::fetch, "the second document is recorded");
                assertDoesNotThrow(writer::fetch, "both are skipped, main is published");
                var moved = commit(remote.repository(), StoreReferences.MAIN,
                        merged(failingTree, Map.of(word() + ".txt", content())), failedAt);
                accepts.set(1);

                assertThrows(IllegalStateException.class, writer::fetch,
                        "one retry is accepted, the other ends the refresh");
                var acceptedInEndedRefresh = List.copyOf(accepted);
                var mainAfterEndedRefresh = fixture.index().commitId(StoreReferences.MAIN);
                accepts.set(1);
                assertDoesNotThrow(writer::fetch, "the next operation publishes main");
                var entries = fixture.entries(StoreReferences.MAIN, layout.documents());

                assertAll(
                        () -> assertEquals(1, acceptedInEndedRefresh.size(), "one document was accepted"),
                        () -> assertEquals(Optional.of(failedAt.name()), mainAfterEndedRefresh,
                                "the ended refresh published nothing"),
                        () -> assertEquals(Optional.of(moved.name()), fixture.index().commitId(StoreReferences.MAIN),
                                "main is published at its new tip"),
                        () -> assertEquals(acceptedInEndedRefresh.getFirst().id(),
                                entries.get(acceptedInEndedRefresh.getFirst()),
                                "the accepted document is indexed, its contributor called again"),
                        () -> assertEquals(2, Collections.frequency(accepted, acceptedInEndedRefresh.getFirst()),
                                "once in the ended refresh, once in the published one"),
                        () -> assertEquals(1, entries.keySet().stream().filter(failing::contains).count(),
                                "the document recorded again at this commit stays out"));
            }
        }

        /**
         * Two documents recorded as failed on main, which then gets a new commit: the retry of the first is accepted,
         * the retry of the second meets a file above the bound of a blob, so main is unread and keeps its previous
         * entries. The accepted document keeps its record, because its entry was not published: the next refresh
         * calls its contributor again and publishes its entry, although no changed path names it.
         */
        @Test
        @DisplayName("GDR-STORE-9: a retry accepted in a refresh that leaves its source unread is made again and published")
        void acceptedRetryOfAnUnreadSourceIsMadeAgain(@Remote LocalRemote remote) throws Exception {
            var repository = remote.repository();
            var layout = layout(repository);
            List<String> ids = new ArrayList<>(List.of(Ulid.next(), Ulid.next()));
            Collections.sort(ids);
            var first = value(DocumentKey.of(layout.documents(), ids.getFirst()));
            var second = value(DocumentKey.of(layout.documents(), ids.getLast()));
            var recorder = new Recorder();
            var suffix = "/" + word() + ".bin";
            var poison = content();
            var missing = content();
            var events = new StoreEvents(updates -> {
                // no listeners
            });
            Map<String, String> failingTree = merged(layout.main(), Map.of(path(first, ".json"), poison,
                    path(second, ".json"), poison, path(second, suffix), missing));

            try (var index = direct(repository, layout, recorder, events)) {
                var before = tip(index, StoreReferences.MAIN);
                recorder.unreadSuffix = suffix;
                recorder.poison = poison;
                var failedAt = commit(repository, StoreReferences.MAIN, failingTree, before);
                var toFailed = List.of(new StoreEvents.Update(StoreReferences.MAIN, before.name(), failedAt.name()));
                assertThrows(IllegalStateException.class, () -> events.emit(toFailed), "the first is recorded");
                assertThrows(IllegalStateException.class, () -> events.emit(toFailed), "the second is recorded");
                assertDoesNotThrow(() -> events.emit(toFailed), "both are skipped, main is published");
                var moved = commit(repository, StoreReferences.MAIN,
                        merged(failingTree, Map.of(word() + ".txt", content())), failedAt);
                // the contributor accepts both documents and reads every file, also the one the clone lacks
                deleteBlob(repository, missing);
                recorder.poison = null;
                recorder.unreadSuffix = null;
                recorder.reset();

                events.emit(List.of(new StoreEvents.Update(StoreReferences.MAIN, failedAt.name(), moved.name())));
                var callsOfUnreadRefresh = recorder.calls();
                var mainOfUnreadRefresh = tip(index, StoreReferences.MAIN);
                var unreadLogged = sourceUnreadLogged();
                recorder.unreadSuffix = suffix;
                recorder.reset();
                events.emit(List.of(new StoreEvents.Update(StoreReferences.MAIN, failedAt.name(), moved.name())));
                var entries = index.entries(StoreReferences.MAIN, layout.documents());

                assertAll(
                        () -> assertEquals(List.of(first), callsOfUnreadRefresh,
                                "the first retry is accepted, the second ends at the missing blob"),
                        () -> assertTrue(unreadLogged, "main is unread in that refresh"),
                        () -> assertEquals(failedAt, mainOfUnreadRefresh, "and keeps its previous entries"),
                        () -> assertEquals(moved, tip(index, StoreReferences.MAIN), "main is published at its new tip"),
                        () -> assertEquals(List.of(first, second), recorder.calls(),
                                "the accepted document is called again, although no changed path names it"),
                        () -> assertEquals(poison, entries.get(first), "and its entry is published"),
                        () -> assertEquals(poison, entries.get(second), "as that of the second document"));
            }
        }

        /**
         * The skip of a recorded document is seen: the refresh that skips it logs one {@code GIT_STORE-117} with the
         * alias, the source and the key of the document, and no other record of that refresh names the document.
         */
        @Test
        @DisplayName("GDR-STORE-9: a refresh that skips a recorded document logs one WARN naming it")
        void skippedDocumentIsLoggedOnce(@Remote LocalRemote remote) {
            var layout = layout(remote.repository());
            var poison = content();
            var failing = value(DocumentKey.of(layout.documents(), Ulid.next()));
            String identifier = GitStoreLogMessages.WARN.INDEX_DOCUMENT_SKIPPED.resolveIdentifierString();

            try (var fixture = open(remote, layout)) {
                fixture.recorder().poison = poison;
                commit(remote.repository(), StoreReferences.MAIN,
                        merged(layout.main(), Map.of(path(failing, ".json"), poison)), layout.mainTip());
                var writer = fixture.writer();
                assertThrows(IllegalStateException.class, writer::fetch, "the contributor throws for the document");
                var skipsOfFailure = skips(identifier);
                TestLoggerFactory.getTestHandler().clearRecords();

                assertDoesNotThrow(writer::fetch, "the next operation skips the recorded document");

                var skipped = skips(identifier);
                String key = layout.documents().name() + "/" + failing.id();
                List<String> naming = namingRecords(failing.id());
                assertAll(
                        () -> assertEquals(List.of(), skipsOfFailure, "the failing refresh skips nothing"),
                        () -> assertEquals(1, skipped.size(), "one WARN for the one skipped document"),
                        () -> assertTrue(skipped.getFirst().contains(writer.alias()), "it names the alias"),
                        () -> assertTrue(skipped.getFirst().contains("source " + StoreReferences.MAIN + ","),
                                "it names the source"),
                        () -> assertTrue(skipped.getFirst().endsWith("document " + key),
                                "it names the key of the document"),
                        () -> assertEquals(skipped, naming, "no other record names the skipped document"));
            }
        }

        /**
         * The question a finder asks: the index is stale from the refresh a contributor ends, stays stale while a
         * later refresh skips the recorded document, whose entry is not current, and is current again once a retry
         * of the document completed.
         */
        @Test
        @DisplayName("GDR-STORE-22: an index is stale while it holds a document whose contributor threw")
        void staleWhileADocumentIsHeld(@Remote LocalRemote remote) {
            var layout = layout(remote.repository());
            var poison = content();
            var failing = value(DocumentKey.of(layout.documents(), Ulid.next()));

            try (var fixture = open(remote, layout)) {
                boolean built = fixture.index().isStale();
                fixture.recorder().poison = poison;
                Map<String, String> withFailing = merged(layout.main(), Map.of(path(failing, ".json"), poison));
                var failed = commit(remote.repository(), StoreReferences.MAIN, withFailing, layout.mainTip());
                var writer = fixture.writer();
                assertThrows(IllegalStateException.class, writer::fetch, "the contributor throws for the document");
                boolean afterFailure = fixture.index().isStale();
                assertDoesNotThrow(writer::fetch, "the next operation skips the recorded document");
                boolean whileSkipped = fixture.index().isStale();
                fixture.recorder().poison = null;
                commit(remote.repository(), StoreReferences.MAIN,
                        merged(withFailing, Map.of(path(layout.finalized(), ".json"), content())), failed);
                assertDoesNotThrow(writer::fetch, "the new commit of the source retries the document");
                boolean afterRetry = fixture.index().isStale();

                assertAll(
                        () -> assertFalse(built, "a built index is not stale"),
                        () -> assertTrue(afterFailure, "the refresh the contributor ended leaves it stale"),
                        () -> assertTrue(whileSkipped, "a skipped document keeps it stale: its entry is not current"),
                        () -> assertFalse(afterRetry, "the completed retry ends it"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-22: a closed index is stale and keeps its entries")
        void staleOnceClosed(@Remote LocalRemote remote) {
            var layout = layout(remote.repository());

            try (var fixture = open(remote, layout)) {
                var index = fixture.index();
                boolean open = index.isStale();
                var sources = index.sources();
                index.close();

                assertAll(
                        () -> assertFalse(open, "an open index is not stale"),
                        () -> assertTrue(index.isStale(), "a closed one no longer follows its clone"),
                        () -> assertEquals(sources, index.sources(), "its entries stay readable"));
            }
        }

        /** The formatted messages of the WARN records that carry an identifier. */
        private static List<String> skips(String identifier) {
            List<String> skips = new ArrayList<>();
            for (LogRecord logRecord : List.copyOf(TestLoggerFactory.getTestHandler().getRecords())) {
                if (Level.WARNING.equals(logRecord.getLevel()) && formatted(logRecord).contains(identifier)) {
                    skips.add(formatted(logRecord));
                }
            }
            return skips;
        }

        /** The formatted messages of the records of every level that name a text. */
        private static List<String> namingRecords(String text) {
            List<String> naming = new ArrayList<>();
            for (LogRecord logRecord : List.copyOf(TestLoggerFactory.getTestHandler().getRecords())) {
                if (formatted(logRecord).contains(text)) {
                    naming.add(formatted(logRecord));
                }
            }
            return naming;
        }

        private static String formatted(LogRecord logRecord) {
            return new SimpleFormatter().formatMessage(logRecord);
        }

        /**
         * The file selection of a contributor is a call of the contributor like {@code contribute}: an exception of
         * {@code reads} is recorded for the document with its blob ids and the commit of its source. The next refresh at
         * that commit skips the document, and so does the refresh of a save that moves another source: the contributor
         * is asked once for the content and the commit it failed at.
         */
        @Test
        @DisplayName("GDR-STORE-9: a contributor whose reads throws is recorded for its document and not asked again at that commit")
        void throwingReadsIsRecordedForItsDocument(@Remote LocalRemote remote) {
            var layout = layout(remote.repository());
            var failing = value(DocumentKey.of(layout.documents(), Ulid.next()));
            var failingPath = path(failing, ".json");
            var thrown = new IllegalStateException(content());
            List<String> asked = Collections.synchronizedList(new ArrayList<>());
            IndexContributor<String> contributor = new IndexContributor<>() {

                @Override
                public boolean reads(String path) {
                    if (path.equals(failingPath)) {
                        asked.add(path);
                        throw thrown;
                    }
                    return true;
                }

                @Override
                public String contribute(Document document) {
                    return document.key().id();
                }
            };
            String identifier = GitStoreLogMessages.WARN.INDEX_DOCUMENT_SKIPPED.resolveIdentifierString();

            try (var fixture = open(remote, layout, contributor)) {
                var outside = commit(remote.repository(), StoreReferences.MAIN,
                        merged(layout.main(), Map.of(failingPath, content())), layout.mainTip());
                var writer = fixture.writer();
                var failure = assertThrows(IllegalStateException.class, writer::fetch,
                        "the exception of reads reaches the caller of the fetch");
                TestLoggerFactory.getTestHandler().clearRecords();

                assertDoesNotThrow(writer::fetch, "the next refresh, at the same commit, does not throw again");
                var skipped = skips(identifier);
                var mainAfterSkip = fixture.index().commitId(StoreReferences.MAIN);
                var author = Author.of(pseudonym());
                var other = layout.working();
                var otherFile = path(other, ".json");
                var otherText = content();
                var saved = assertDoesNotThrow(() -> save(writer, author, other, otherFile, otherText),
                        "a save that moves another source does not throw again");

                assertAll(
                        () -> assertSame(thrown, failure, "the exception of reads passes unchanged"),
                        () -> assertEquals(1, skipped.size(), "the refresh at the same commit skips the document"),
                        () -> assertTrue(skipped.getFirst().endsWith("document " + layout.documents().name() + "/"
                                + failing.id()), "the WARN names the key of the document"),
                        () -> assertEquals(Optional.of(outside.name()), mainAfterSkip,
                                "main is published at its new tip by that refresh"),
                        () -> assertFalse(fixture.entries(StoreReferences.MAIN, layout.documents())
                                .containsKey(failing), "the failing new document stays out"),
                        () -> assertEquals(Optional.of(saved), fixture.index().commitId(layout.workingBranch()),
                                "the save of the other source is indexed"),
                        () -> assertEquals(List.of(failingPath), List.copyOf(asked),
                                "reads was called once for the content and the commit of the source"));
            }
        }

        /**
         * A new document whose contributor throws, removed again before the next refresh: no path of it changed between
         * the indexed commit and the new one, so only a lookup in the tree finds it gone. When it comes back with the
         * same content, which the contributor now accepts, it is contributed and indexed; a record kept for it would
         * leave it out as the unchanged content of a failure.
         */
        @Test
        @DisplayName("GDR-STORE-9: a failing new document removed before the next refresh drops its record")
        void failingNewDocumentRemovedBeforeTheNextRefreshDropsItsRecord(@Remote LocalRemote remote) {
            var layout = layout(remote.repository());
            var poison = content();
            var failing = value(DocumentKey.of(layout.documents(), Ulid.next()));
            Map<String, String> failingFiles = Map.of(path(failing, ".json"), poison);

            try (var fixture = open(remote, layout)) {
                fixture.recorder().poison = poison;
                var added = commit(remote.repository(), StoreReferences.MAIN, merged(layout.main(), failingFiles),
                        layout.mainTip());
                var writer = fixture.writer();

                var failure = assertThrows(IllegalStateException.class, writer::fetch,
                        "the exception of the contributor reaches the caller of the fetch");
                var removed = commit(remote.repository(), StoreReferences.MAIN, layout.main(), added);
                assertDoesNotThrow(() -> value(writer.fetch()), "the fetch of the removal does not throw");
                var mainAfterRemoval = fixture.index().commitId(StoreReferences.MAIN);
                fixture.recorder().poison = null;
                fixture.recorder().reset();
                var readded = commit(remote.repository(), StoreReferences.MAIN, merged(layout.main(), failingFiles),
                        removed);
                value(writer.fetch());

                assertAll(
                        () -> assertEquals(poison, failure.getMessage(), "the contributor's own exception"),
                        () -> assertEquals(Optional.of(removed.name()), mainAfterRemoval,
                                "main is indexed at the removal"),
                        () -> assertEquals(Optional.of(readded.name()), fixture.index().commitId(StoreReferences.MAIN),
                                "main is indexed at the re-added document"),
                        () -> assertEquals(List.of(failing), fixture.recorder().calls(),
                                "the contributor is called for the re-added document"),
                        () -> assertEquals(entry(failingFiles),
                                fixture.entries(StoreReferences.MAIN, layout.documents()).get(failing),
                                "the re-added document is indexed"));
            }
        }

        /**
         * A document whose contributor throws for a changed content, restored to its indexed content before the next
         * refresh: no path of it changed between the indexed commit and the restoring one, so only a comparison with
         * the tree read drops the record. When the failing content comes back and the contributor now accepts it, it is
         * contributed and indexed; a record kept for it would leave the entry of the restored content in place.
         */
        @Test
        @DisplayName("GDR-STORE-9: a failing document restored before the next refresh drops its record")
        void failingDocumentRestoredBeforeTheNextRefreshDropsItsRecord(@Remote LocalRemote remote) {
            var layout = layout(remote.repository());
            var poison = content();
            var failing = layout.finalized();
            Map<String, String> failingTree = merged(layout.main(), Map.of(path(failing, ".json"), poison));
            var restoredEntry = entry(filesOf(failing, layout.main()));

            try (var fixture = open(remote, layout)) {
                fixture.recorder().poison = poison;
                var changed = commit(remote.repository(), StoreReferences.MAIN, failingTree, layout.mainTip());
                var writer = fixture.writer();

                var failure = assertThrows(IllegalStateException.class, writer::fetch,
                        "the exception of the contributor reaches the caller of the fetch");
                var restored = commit(remote.repository(), StoreReferences.MAIN, layout.main(), changed);
                assertDoesNotThrow(() -> value(writer.fetch()), "the fetch of the restored content does not throw");
                var mainAfterRestore = fixture.index().commitId(StoreReferences.MAIN);
                var entryAfterRestore = fixture.entries(StoreReferences.MAIN, layout.documents()).get(failing);
                fixture.recorder().poison = null;
                fixture.recorder().reset();
                var changedAgain = commit(remote.repository(), StoreReferences.MAIN, failingTree, restored);
                value(writer.fetch());

                assertAll(
                        () -> assertEquals(poison, failure.getMessage(), "the contributor's own exception"),
                        () -> assertEquals(Optional.of(restored.name()), mainAfterRestore,
                                "main is indexed at the restored content"),
                        () -> assertEquals(restoredEntry, entryAfterRestore,
                                "with the entry of the restored content"),
                        () -> assertEquals(Optional.of(changedAgain.name()),
                                fixture.index().commitId(StoreReferences.MAIN),
                                "main is indexed at the failing content come back"),
                        () -> assertEquals(List.of(failing), fixture.recorder().calls(),
                                "the contributor is called again for the content it failed with before"),
                        () -> assertEquals(entry(filesOf(failing, failingTree)),
                                fixture.entries(StoreReferences.MAIN, layout.documents()).get(failing),
                                "the entry is that of the content come back, not of the restored one"));
            }
        }

        /**
         * The restoring refresh of {@link #failingDocumentRestoredBeforeTheNextRefreshDropsItsRecord} ends at another
         * document whose contributor throws: the record of the restored document is dropped before that contributor is
         * called, so the next refresh, which reads the failing content come back, calls the contributor for it. That
         * refresh reads {@code main} at a new commit, so the other document, unchanged, is retried as well.
         */
        @Test
        @DisplayName("GDR-STORE-9: a restored document drops its record also when another document throws first")
        void restoredDocumentDropsItsRecordWhenAnotherDocumentThrows(@Remote LocalRemote remote) {
            var layout = layout(remote.repository());
            var poison = content();
            var otherPoison = content();
            var failing = layout.finalized();
            var other = value(DocumentKey.of(layout.documents(), Ulid.next()));
            Map<String, String> otherFiles = Map.of(path(other, ".json"), otherPoison);
            Map<String, String> failingTree = merged(layout.main(), Map.of(path(failing, ".json"), poison));

            try (var fixture = open(remote, layout)) {
                fixture.recorder().poison = poison;
                var changed = commit(remote.repository(), StoreReferences.MAIN, failingTree, layout.mainTip());
                var writer = fixture.writer();

                var failure = assertThrows(IllegalStateException.class, writer::fetch,
                        "the exception of the contributor reaches the caller of the fetch");
                fixture.recorder().poison = otherPoison;
                var restored = commit(remote.repository(), StoreReferences.MAIN, merged(layout.main(), otherFiles),
                        changed);
                var otherFailure = assertThrows(IllegalStateException.class, writer::fetch,
                        "the other document's exception reaches the caller of the fetch of the restored content");
                var mainAfterOtherFailure = fixture.index().commitId(StoreReferences.MAIN);
                fixture.recorder().poison = null;
                fixture.recorder().reset();
                var changedAgain = commit(remote.repository(), StoreReferences.MAIN, merged(failingTree, otherFiles),
                        restored);
                value(writer.fetch());

                assertAll(
                        () -> assertEquals(poison, failure.getMessage(), "the contributor's own exception"),
                        () -> assertEquals(otherPoison, otherFailure.getMessage(), "the other document's exception"),
                        () -> assertEquals(Optional.of(layout.mainTip().name()), mainAfterOtherFailure,
                                "the previous index stays published after the second failure"),
                        () -> assertEquals(Optional.of(changedAgain.name()),
                                fixture.index().commitId(StoreReferences.MAIN),
                                "main is indexed at the failing content come back"),
                        () -> assertEquals(List.of(failing, other), fixture.recorder().calls(),
                                "the contributor is called for the content come back, then once for the other document"),
                        () -> assertEquals(entry(filesOf(failing, failingTree)),
                                fixture.entries(StoreReferences.MAIN, layout.documents()).get(failing),
                                "the entry is that of the content come back"),
                        () -> assertEquals(entry(otherFiles),
                                fixture.entries(StoreReferences.MAIN, layout.documents()).get(other),
                                "the other document, unchanged, is retried by the new commit of main"));
            }
        }

        /**
         * The index is published at a commit whose content of one document it skipped, keeping the older entry of that
         * document. The next commit changes the document, which drops its record, and its refresh ends at another
         * document, so nothing is published. The third commit restores the content the index skipped: no path of the
         * document changed since the published commit and no record names it, and still the published entry is not that
         * of the content, so the contributor is called again.
         */
        @Test
        @DisplayName("GDR-STORE-9: a skipped content that comes back after an ended refresh calls the contributor again")
        void skippedContentComeBackAfterAnEndedRefreshIsRetried(@Remote LocalRemote remote) {
            var layout = layout(remote.repository());
            var poison = content();
            var failing = layout.finalized();
            var other = value(DocumentKey.of(layout.documents(), Ulid.next()));
            Map<String, String> failingTree = merged(layout.main(), Map.of(path(failing, ".json"), poison));
            var olderEntry = entry(filesOf(failing, layout.main()));

            try (var fixture = open(remote, layout)) {
                fixture.recorder().poison = poison;
                var skipped = commit(remote.repository(), StoreReferences.MAIN, failingTree, layout.mainTip());
                var writer = fixture.writer();
                assertThrows(IllegalStateException.class, writer::fetch, "the first refresh records the document");
                value(writer.fetch());
                var publishedWithout = fixture.index().commitId(StoreReferences.MAIN);
                var changed = commit(remote.repository(), StoreReferences.MAIN,
                        merged(layout.main(), Map.of(path(failing, ".json"), content(), path(other, ".json"), poison)),
                        skipped);
                assertThrows(IllegalStateException.class, writer::fetch, "another document ends the next refresh");
                fixture.recorder().reset();
                var restored = commit(remote.repository(), StoreReferences.MAIN, failingTree, changed);

                var retried = assertThrows(IllegalStateException.class, writer::fetch,
                        "the contributor is called for the content come back and throws again");
                var callsOfRestore = fixture.recorder().calls();
                var staleAfterRestore = fixture.index().isStale();
                value(writer.fetch());
                var mainAfterRestore = fixture.index().commitId(StoreReferences.MAIN);
                var entryAfterRestore = fixture.entries(StoreReferences.MAIN, layout.documents()).get(failing);
                var staleWhileSkipped = fixture.index().isStale();
                fixture.recorder().poison = null;
                commit(remote.repository(), StoreReferences.MAIN,
                        merged(failingTree, Map.of(path(other, ".json"), content())), restored);
                value(writer.fetch());

                assertAll(
                        () -> assertEquals(Optional.of(skipped.name()), publishedWithout,
                                "the index is published at the commit whose content it skipped"),
                        () -> assertEquals(poison, retried.getMessage(), "the contributor's own exception"),
                        () -> assertEquals(1, Collections.frequency(callsOfRestore, failing),
                                "the contributor is called once for the content come back"),
                        () -> assertTrue(staleAfterRestore, "the ended refresh leaves the index stale"),
                        () -> assertEquals(Optional.of(restored.name()), mainAfterRestore,
                                "the next operation publishes main at the restoring commit"),
                        () -> assertEquals(olderEntry, entryAfterRestore, "with the older entry of the document"),
                        () -> assertTrue(staleWhileSkipped, "and tells that it holds a skipped document"),
                        () -> assertEquals(entry(filesOf(failing, failingTree)),
                                fixture.entries(StoreReferences.MAIN, layout.documents()).get(failing),
                                "a content the contributor accepts is indexed by a later commit"),
                        () -> assertFalse(fixture.index().isStale(), "which leaves the index current"));
            }
        }

        /**
         * As {@link #skippedContentComeBackAfterAnEndedRefreshIsRetried}, with {@code main} set back to the very commit
         * the index is published at: the tip equals the indexed commit and no record of the source is left, so only
         * what the published source itself tells about its skipped document makes the refresh read it again.
         */
        @Test
        @DisplayName("GDR-STORE-9: a source set back to the commit it was published at calls the contributor for its skipped document")
        void sourceSetBackToItsPublishedCommitRetriesItsSkippedDocument(@Remote LocalRemote remote) {
            // the sources are read in the order of their names: a collection branch read after main ends the refresh
            var layout = layout(remote.repository(), collection(Kind.PER_DOCUMENT),
                    value(DocumentCollection.of("z" + word(), Kind.NUMBERED)));
            var poison = content();
            var failing = layout.finalized();
            Map<String, String> failingTree = merged(layout.main(), Map.of(path(failing, ".json"), poison));
            Map<String, String> failingCollectionTree = merged(layout.collectionTree(),
                    Map.of(path(layout.firstEntry(), ".json"), poison));

            try (var fixture = open(remote, layout)) {
                fixture.recorder().poison = poison;
                var skipped = commit(remote.repository(), StoreReferences.MAIN, failingTree, layout.mainTip());
                var writer = fixture.writer();
                assertThrows(IllegalStateException.class, writer::fetch, "the first refresh records the document");
                value(writer.fetch());
                commit(remote.repository(), StoreReferences.MAIN,
                        merged(layout.main(), Map.of(path(failing, ".json"), content())), skipped);
                commit(remote.repository(), layout.collectionBranch(), failingCollectionTree, layout.mainTip());
                assertThrows(IllegalStateException.class, writer::fetch, "a document of another source ends the refresh");
                fixture.recorder().poison = null;
                fixture.recorder().reset();
                forceTo(remote.repository(), StoreReferences.MAIN, skipped);
                commit(remote.repository(), layout.collectionBranch(), layout.collectionTree(), layout.mainTip());
                value(writer.fetch());

                assertAll(
                        () -> assertEquals(1, Collections.frequency(fixture.recorder().calls(), failing),
                                "the contributor is called for the skipped document"),
                        () -> assertEquals(Optional.of(skipped.name()), fixture.index().commitId(StoreReferences.MAIN),
                                "main is published at the commit it was set back to"),
                        () -> assertEquals(entry(filesOf(failing, failingTree)),
                                fixture.entries(StoreReferences.MAIN, layout.documents()).get(failing),
                                "with the entry of its content"),
                        () -> assertFalse(fixture.index().isStale(), "the index is current"));
            }
        }

        /**
         * The working branch holds a document recorded as failed; the branch is deleted, and the refresh that sees it
         * gone ends at a document of {@code main} whose contributor throws. The records of the gone source are dropped
         * before that contributor is called, so the branch, created again at the failing content, is read in full and
         * its document contributed, not skipped by a record left behind.
         */
        @Test
        @DisplayName("GDR-STORE-9: a deleted source drops its records also when a contributor of another source throws")
        void deletedSourceDropsItsRecordsWhenAnotherSourceThrows(@Remote LocalRemote remote) throws Exception {
            var layout = layout(remote.repository());
            var poison = content();
            var otherPoison = content();
            var other = value(DocumentKey.of(layout.documents(), Ulid.next()));
            Map<String, String> failingTree = merged(layout.workingTree(),
                    Map.of(path(layout.working(), ".json"), poison));

            try (var fixture = open(remote, layout)) {
                var writer = fixture.writer();
                fixture.recorder().poison = poison;
                commit(remote.repository(), layout.workingBranch(), failingTree, layout.mainTip());
                var failure = assertThrows(IllegalStateException.class, writer::fetch,
                        "the exception of the working branch's contributor reaches the caller of the fetch");
                fixture.recorder().poison = otherPoison;
                delete(remote.repository(), layout.workingBranch());
                commit(remote.repository(), StoreReferences.MAIN,
                        merged(layout.main(), Map.of(path(other, ".json"), otherPoison)), layout.mainTip());
                var otherFailure = assertThrows(IllegalStateException.class, writer::fetch,
                        "the exception of main's contributor reaches the caller of the fetch that sees the branch gone");
                fixture.recorder().poison = null;
                fixture.recorder().reset();
                var again = commit(remote.repository(), layout.workingBranch(), failingTree, layout.mainTip());
                value(writer.fetch());

                assertAll(
                        () -> assertEquals(poison, failure.getMessage(), "the working branch's own exception"),
                        () -> assertEquals(otherPoison, otherFailure.getMessage(), "main's exception"),
                        () -> assertEquals(Optional.of(again.name()),
                                fixture.index().commitId(layout.workingBranch()),
                                "the branch created again is indexed at the failing content"),
                        () -> assertTrue(fixture.recorder().calls().contains(layout.working()),
                                "the contributor is called for the document of the branch created again"),
                        () -> assertEquals(entry(filesOf(layout.working(), failingTree)),
                                fixture.entries(layout.workingBranch(), layout.documents()).get(layout.working()),
                                "the document is indexed, not skipped by a record of the gone branch"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-9: a contributor throwing for a changed document on main keeps its previous entry")
        void throwingContributorKeepsThePreviousEntryOnMain(@Remote LocalRemote remote) {
            var layout = layout(remote.repository());
            var poison = content();
            var other = value(DocumentKey.of(layout.documents(), Ulid.next()));
            Map<String, String> otherFiles = Map.of(path(other, ".json"), content());
            var previous = entry(filesOf(layout.finalized(), layout.main()));

            try (var fixture = open(remote, layout)) {
                fixture.recorder().poison = poison;
                var outside = commit(remote.repository(), StoreReferences.MAIN,
                        merged(merged(layout.main(), otherFiles), Map.of(path(layout.finalized(), ".json"), poison)),
                        layout.mainTip());
                var writer = fixture.writer();
                var index = fixture.index();
                var revision = outside.name();

                var failure = assertThrows(IllegalStateException.class, writer::fetch,
                        "the exception of the contributor reaches the caller of the fetch");
                assertDoesNotThrow(writer::fetch, "the next operation does not throw again");
                var entries = fixture.entries(StoreReferences.MAIN, layout.documents());
                var snapshotFailure = assertThrows(IllegalStateException.class, () -> index.snapshot(revision),
                        "a snapshot still calls the contributor for the failing content");

                assertAll(
                        () -> assertEquals(poison, failure.getMessage(), "the contributor's own exception"),
                        () -> assertEquals(Optional.of(outside.name()), index.commitId(StoreReferences.MAIN),
                                "main is published at its new tip by the next operation"),
                        () -> assertEquals(previous, entries.get(layout.finalized()),
                                "the failing document keeps its previous entry"),
                        () -> assertEquals(entry(otherFiles), entries.get(other), "the other document is indexed"),
                        () -> assertEquals(poison, snapshotFailure.getMessage(), "the snapshot propagates"),
                        () -> assertEquals(Optional.of(outside.name()), index.commitId(StoreReferences.MAIN),
                                "the snapshot leaves the current index as it is"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-9: a contributor throwing on a snapshot propagates; the current index is unchanged")
        void throwingContributorPropagatesFromSnapshot(@Remote LocalRemote remote) {
            var layout = layout(remote.repository());

            try (var fixture = open(remote, layout)) {
                var sourcesBefore = fixture.index().sources();
                fixture.recorder().poison = layout.main().get(path(layout.finalized(), ".json"));
                var index = fixture.index();
                var mainTip = layout.mainTip().name();

                var failure = assertThrows(IllegalStateException.class,
                        () -> index.snapshot(mainTip), "the snapshot propagates");

                assertAll(
                        () -> assertEquals(fixture.recorder().poison, failure.getMessage(), "unchanged"),
                        () -> assertEquals(sourcesBefore, fixture.index().sources(), "the current sources"),
                        () -> assertEquals(Optional.of(layout.mainTip().name()),
                                fixture.index().commitId(StoreReferences.MAIN), "the current main"));
            }
        }

        /** An executor that runs every fixed-delay schedule at once and every few milliseconds. */
        private static final class FastExecutor extends ScheduledThreadPoolExecutor {

            private final AtomicReference<@Nullable ScheduledFuture<?>> scheduled = new AtomicReference<>();

            FastExecutor() {
                super(1);
            }

            @Override
            public ScheduledFuture<?> scheduleWithFixedDelay(Runnable task, long initial, long between,
                    TimeUnit timeUnit) {
                var future = super.scheduleWithFixedDelay(task, 0, 5, TimeUnit.MILLISECONDS);
                scheduled.set(future);
                return future;
            }
        }

        @Test
        @DisplayName("GDR-STORE-9: a periodic fetch whose contributor throws ends its schedule")
        void throwingContributorEndsThePeriodicFetch(@Remote LocalRemote remote) {
            var layout = layout(remote.repository());
            var text = content();
            var executor = new FastExecutor();

            try (var fixture = open(remote, layout)) {
                fixture.recorder().poison = text;
                var added = value(DocumentKey.of(layout.documents(), Ulid.next()));
                commit(remote.repository(), StoreReferences.MAIN, merged(layout.main(), Map.of(path(added, ".json"),
                        text)), layout.mainTip());

                var schedule = fixture.writer().schedules().fetchPeriodically(executor);
                var future = Objects.requireNonNull(executor.scheduled.get(), "scheduled");
                var failure = assertThrows(ExecutionException.class, () -> future.get(WAIT_SECONDS, TimeUnit.SECONDS),
                        "the run threw");

                assertAll(
                        () -> assertInstanceOf(IllegalStateException.class, failure.getCause(),
                                "the exception of the contributor reached the executor"),
                        () -> assertTrue(schedule.isDone(), "the schedule ended"),
                        () -> assertFalse(future.isCancelled(), "ended by the exception, not cancelled"));
            } finally {
                executor.shutdownNow();
            }
        }
    }

    /** The deadline of every wait for another thread. */
    private static final long WAIT_SECONDS = 10;

    /** The calls after which a re-entering contributor stops re-entering, far below the depth of the stack. */
    private static final int REENTRY_BOUND = 50;

    /** Opens an index directly over a repository and its own events, as {@link StoreIndex#open} does for a writer. */
    private static StoreIndex<String> direct(Repository repository, Layout layout, IndexContributor<String> contributor,
            StoreEvents events) {
        Map<DocumentCollection, IndexContributor<String>> contributors = new LinkedHashMap<>();
        contributors.put(layout.documents(), contributor);
        contributors.put(layout.numbered(), contributor);
        return value(StoreIndex.open(word(), repository, events, contributors));
    }

    private static ObjectId tip(StoreIndex<String> index, String source) {
        return ObjectId.fromString(index.commitId(source).orElseThrow());
    }

    /**
     * Writes a commit holding the files and, at one more path, a blob id the repository does not hold yet, onto a
     * reference.
     */
    private static ObjectId commitWithMissingBlob(Repository repository, String ref, Map<String, String> files,
            String path, ObjectId blob, ObjectId parent) throws IOException {
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            DirCache index = DirCache.newInCore();
            DirCacheBuilder builder = index.builder();
            Map<String, ObjectId> entries = new TreeMap<>();
            for (Map.Entry<String, String> file : files.entrySet()) {
                entries.put(file.getKey(),
                        inserter.insert(Constants.OBJ_BLOB, file.getValue().getBytes(StandardCharsets.UTF_8)));
            }
            entries.put(path, blob);
            entries.forEach((name, id) -> {
                var entry = new DirCacheEntry(name);
                entry.setFileMode(FileMode.REGULAR_FILE);
                entry.setObjectId(id);
                builder.add(entry);
            });
            builder.finish();
            var commit = new CommitBuilder();
            var ident = new PersonIdent(pseudonym(), "");
            commit.setTreeId(index.writeTree(inserter));
            commit.setParentIds(parent);
            commit.setAuthor(ident);
            commit.setCommitter(ident);
            commit.setMessage(word());
            var id = inserter.insert(commit);
            inserter.flush();
            RefUpdate update = repository.updateRef(ref);
            update.setNewObjectId(id);
            update.setForceUpdate(true);
            update.update();
            return id;
        }
    }

    /** A contributor that counts the threads inside it, and blocks its first call once told to. */
    private static final class Probe implements IndexContributor<String> {

        private final AtomicInteger active = new AtomicInteger();
        private final AtomicInteger maxActive = new AtomicInteger();
        private final CountDownLatch inside = new CountDownLatch(1);
        private final CountDownLatch release = new CountDownLatch(1);
        private volatile boolean blocking;

        @Override
        public String contribute(Document document) {
            int now = active.incrementAndGet();
            maxActive.accumulateAndGet(now, Math::max);
            try {
                if (blocking) {
                    blocking = false;
                    inside.countDown();
                    assertTrue(release.await(WAIT_SECONDS, TimeUnit.SECONDS), "released");
                }
                return document.key().id();
            } catch (InterruptedException _) {
                Thread.currentThread().interrupt();
                return document.key().id();
            } finally {
                active.decrementAndGet();
            }
        }
    }

    /**
     * A contributor that records every document it is called for, blocks its first call for a document of one source
     * once told to, until released (bounded), and runs an action once on its first call when given one.
     */
    private static final class Gate implements IndexContributor<String> {

        private final List<DocumentKey> calls = Collections.synchronizedList(new ArrayList<>());
        private final CountDownLatch inside = new CountDownLatch(1);
        private final CountDownLatch release = new CountDownLatch(1);
        private final AtomicReference<@Nullable String> blockOn = new AtomicReference<>();
        private final AtomicReference<@Nullable Runnable> once = new AtomicReference<>();

        @Override
        public String contribute(Document document) {
            calls.add(document.key());
            @Nullable Runnable action = once.getAndSet(null);
            if (action != null) {
                action.run();
            }
            @Nullable String source = blockOn.get();
            if (source != null && source.equals(document.source()) && blockOn.compareAndSet(source, null)) {
                inside.countDown();
                try {
                    assertTrue(release.await(WAIT_SECONDS, TimeUnit.SECONDS), "released");
                } catch (InterruptedException _) {
                    Thread.currentThread().interrupt();
                }
            }
            return document.key().id();
        }

        void blockOn(String source) {
            blockOn.set(source);
        }

        void runOnce(Runnable action) {
            once.set(action);
        }

        boolean awaitInside() throws InterruptedException {
            return inside.await(WAIT_SECONDS, TimeUnit.SECONDS);
        }

        void release() {
            release.countDown();
        }

        List<DocumentKey> calls() {
            synchronized (calls) {
                return List.copyOf(calls);
            }
        }

        void reset() {
            calls.clear();
        }
    }

    /**
     * A contributor of one of two indexes on the same events: once armed, its first call marks it inside, waits until
     * the thread of the other index is inside the other contributor, parked on a lock or ended (bounded by the one
     * deadline of the test), and then emits an operation that moved nothing, as a fetch of a current clone does.
     */
    private static final class NoMoveContributor implements IndexContributor<String> {

        private final StoreEvents events;
        private final AtomicBoolean armed;
        private final long deadlineNanos;
        private final CountDownLatch inside = new CountDownLatch(1);
        private final AtomicInteger actions = new AtomicInteger();
        private final AtomicBoolean done = new AtomicBoolean();
        private volatile @Nullable NoMoveContributor partner;
        private volatile @Nullable Thread partnerThread;

        NoMoveContributor(StoreEvents events, AtomicBoolean armed, long deadlineNanos) {
            this.events = events;
            this.armed = armed;
            this.deadlineNanos = deadlineNanos;
        }

        void partner(NoMoveContributor contributor, Thread thread) {
            partner = contributor;
            partnerThread = thread;
        }

        @Override
        public String contribute(Document document) {
            if (armed.get() && done.compareAndSet(false, true)) {
                actions.incrementAndGet();
                inside.countDown();
                try {
                    awaitPartner();
                } catch (InterruptedException _) {
                    Thread.currentThread().interrupt();
                }
                events.emit(List.of());
            }
            return document.key().id();
        }

        private void awaitPartner() throws InterruptedException {
            var other = Objects.requireNonNull(partner, "partner");
            var thread = Objects.requireNonNull(partnerThread, "partner thread");
            while (other.inside.getCount() > 0 && thread.getState() != Thread.State.WAITING
                    && thread.getState() != Thread.State.TERMINATED && System.nanoTime() < deadlineNanos) {
                thread.join(1);
            }
        }
    }

    /** Whether a captured WARN record names an unread source of the index. */
    private static boolean sourceUnreadLogged() {
        String identifier = GitStoreLogMessages.WARN.INDEX_SOURCE_UNREAD.resolveIdentifierString();
        return List.copyOf(TestLoggerFactory.getTestHandler().getRecords()).stream()
                .anyMatch(logRecord -> String.valueOf(logRecord.getMessage()).contains(identifier));
    }

    @Nested
    @DisplayName("Serialisation, retry and log (GDR-STORE-9, GDR-NFR-3)")
    class Robustness {

        /**
         * The two orders of the lock of a subscription and the lock of the indexes, run against each other: a listener,
         * which holds its subscription, fetches and so waits for the lock of the indexes; a contributor, which holds
         * the lock of the indexes, fetches a move of the listener's branch. The contributor's thread does not wait for
         * the subscription, so both operations end, and the thread that holds the subscription delivers the move the
         * contributor's fetch brought.
         */
        @Test
        @DisplayName("GDR-STORE-10: a listener that fetches and a contributor that fetches do not wait for each other")
        void listenerAndContributorThatFetchDoNotDeadlock(@Remote LocalRemote remote) throws Exception {
            var layout = layout(remote.repository());
            var target = layout.workingBranch();
            var gate = new Gate();
            var inListener = new CountDownLatch(1);
            var inContributor = new CountDownLatch(1);
            var contributorSeen = new AtomicBoolean();
            var contributingThread = new AtomicReference<@Nullable Thread>();
            List<String> handed = Collections.synchronizedList(new ArrayList<>());
            var workingTip = remote.repository().resolve(target);

            var fixture = open(remote, layout, gate);
            var writer = fixture.writer();
            Thread listening = new Thread(writer::fetch, "listening");
            Thread contributing = new Thread(writer::fetch, "contributing");
            var subscription = writer.subscribe(target, (_, commitId) -> {
                handed.add(commitId);
                if (handed.size() == 1) {
                    inListener.countDown();
                    try {
                        contributorSeen.set(inContributor.await(WAIT_SECONDS, TimeUnit.SECONDS));
                        ThreadStates.awaitParkedOrEnded(Objects.requireNonNull(contributingThread.get()),
                                WAIT_SECONDS);
                    } catch (InterruptedException _) {
                        Thread.currentThread().interrupt();
                    }
                    writer.fetch();
                }
            });
            try {
                var first = commit(remote.repository(), target,
                        merged(layout.workingTree(), Map.of(word() + ".txt", content())), workingTip);
                var second = new AtomicReference<@Nullable ObjectId>();
                listening.setDaemon(true);
                contributing.setDaemon(true);
                contributingThread.set(contributing);
                listening.start();
                boolean listenerEntered = inListener.await(WAIT_SECONDS, TimeUnit.SECONDS);
                var mainMoved = commit(remote.repository(), StoreReferences.MAIN, merged(layout.main(),
                        Map.of(path(layout.finalized(), ".json"), content())), layout.mainTip());
                gate.runOnce(() -> {
                    inContributor.countDown();
                    second.set(commit(remote.repository(), target,
                            merged(layout.workingTree(), Map.of(word() + ".txt", content())), first));
                    writer.fetch();
                });

                contributing.start();
                listening.join(TimeUnit.SECONDS.toMillis(3 * WAIT_SECONDS));
                contributing.join(TimeUnit.SECONDS.toMillis(WAIT_SECONDS));

                assertAll(
                        () -> assertTrue(listenerEntered, "the listener is inside its call, its subscription held"),
                        () -> assertTrue(contributorSeen.get(),
                                "the contributor is inside its call, the lock of the indexes held"),
                        () -> assertFalse(listening.isAlive(), "the operation whose listener fetches ends"),
                        () -> assertFalse(contributing.isAlive(), "the operation whose contributor fetches ends"),
                        () -> assertEquals(List.of(first.name(), Objects.requireNonNull(second.get()).name()),
                                List.copyOf(handed),
                                "the move the contributor's fetch brought is delivered once, after the first"),
                        () -> assertEquals(mainMoved, tip(fixture.index(), StoreReferences.MAIN),
                                "the index holds main as the contributor's operation fetched it"));
            } finally {
                // a worker that still waits holds a lock the close waits for: then the failed assertion is the result
                // of the test, and the daemon threads end with the JVM
                if (!listening.isAlive() && !contributing.isAlive()) {
                    subscription.close();
                    fixture.close();
                }
            }
        }

        /**
         * A refresh that will end stale is blocked inside the contributor on {@code main}, the last source it reads, after
         * the working branch failed to be read; an operation that moved nothing, issued on another thread meanwhile,
         * waits for that refresh under the lock of the index and then retries it, now that the missing blob is present.
         * Reading the stale flag without the lock, it would see the index current and skip the retry.
         */
        @Test
        @DisplayName("GDR-STORE-9: unchanged() during a refresh that ends stale waits for it and retries the refresh")
        void unchangedDuringFailingRefreshWaitsAndRetries(@Remote LocalRemote remote) throws Exception {
            var repository = remote.repository();
            var layout = layout(repository);
            var events = new StoreEvents(updates -> {
                // no listeners
            });
            var gate = new Gate();

            try (var index = direct(repository, layout, gate, events)) {
                var workingBefore = tip(index, layout.workingBranch());
                var mainBefore = tip(index, StoreReferences.MAIN);
                var text = content();
                ObjectId blob;
                try (var formatter = new ObjectInserter.Formatter()) {
                    blob = formatter.idFor(Constants.OBJ_BLOB, text.getBytes(StandardCharsets.UTF_8));
                }
                var path = path(layout.working(), ".json");
                Map<String, String> others = new TreeMap<>(layout.workingTree());
                others.remove(path);
                var broken = commitWithMissingBlob(repository, layout.workingBranch(), others, path, blob,
                        workingBefore);
                var mainMoved = commit(repository, StoreReferences.MAIN, merged(layout.main(),
                        Map.of(path(layout.finalized(), ".json"), content())), mainBefore);
                gate.blockOn(StoreReferences.MAIN);
                var refresh = new Thread(() -> events.emit(List.of(
                        new StoreEvents.Update(layout.workingBranch(), workingBefore.name(), broken.name()),
                        new StoreEvents.Update(StoreReferences.MAIN, mainBefore.name(), mainMoved.name()))));
                Thread retry = new Thread(() -> events.emit(List.of()));
                boolean inside;
                boolean failedFirst;
                boolean waited;
                try {
                    refresh.start();
                    inside = gate.awaitInside();
                    failedFirst = sourceUnreadLogged();
                    try (ObjectInserter inserter = repository.newObjectInserter()) {
                        inserter.insert(Constants.OBJ_BLOB, text.getBytes(StandardCharsets.UTF_8));
                        inserter.flush();
                    }
                    gate.reset();
                    retry.start();
                    ThreadStates.awaitParkedOrEnded(retry, WAIT_SECONDS);
                    waited = retry.isAlive();
                } finally {
                    gate.release();
                }
                refresh.join(TimeUnit.SECONDS.toMillis(WAIT_SECONDS));
                retry.join(TimeUnit.SECONDS.toMillis(WAIT_SECONDS));

                assertAll(
                        () -> assertTrue(inside, "the refresh is inside the contributor on main"),
                        () -> assertTrue(failedFirst, "the working branch failed before main was read"),
                        () -> assertTrue(waited, "unchanged() waits for the running refresh"),
                        () -> assertFalse(refresh.isAlive(), "the refresh ends"),
                        () -> assertFalse(retry.isAlive(), "the unchanged() call ends"),
                        () -> assertTrue(gate.calls().contains(layout.working()),
                                "the retry calls the contributor for the document of the failed source"),
                        () -> assertEquals(broken, tip(index, layout.workingBranch()),
                                "the retried refresh indexes the working branch at its new tip"),
                        () -> assertEquals(mainMoved, tip(index, StoreReferences.MAIN), "main is indexed fresh"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-9: unchanged() on a current index calls no contributor")
        void unchangedOnCurrentIndexSkipsRebuild(@Remote LocalRemote remote) {
            var repository = remote.repository();
            var layout = layout(repository);
            var events = new StoreEvents(updates -> {
                // no listeners
            });
            var gate = new Gate();

            try (var index = direct(repository, layout, gate, events)) {
                var built = gate.calls();
                gate.reset();

                events.emit(List.of());

                assertAll(
                        () -> assertFalse(built.isEmpty(), "the build called the contributor"),
                        () -> assertEquals(List.of(), gate.calls(), "unchanged() rebuilt nothing"),
                        () -> assertEquals(layout.mainTip(), tip(index, StoreReferences.MAIN), "main is unchanged"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-9: unchanged() from the contributor's own thread during a refresh does not deadlock")
        void unchangedFromContributorThreadDoesNotDeadlock(@Remote LocalRemote remote) throws Exception {
            var repository = remote.repository();
            var layout = layout(repository);
            var events = new StoreEvents(updates -> {
                // no listeners
            });
            var gate = new Gate();

            try (var index = direct(repository, layout, gate, events)) {
                var mainBefore = tip(index, StoreReferences.MAIN);
                var mainMoved = commit(repository, StoreReferences.MAIN, merged(layout.main(),
                        Map.of(path(layout.finalized(), ".json"), content())), mainBefore);
                var returned = new CountDownLatch(1);
                gate.runOnce(() -> {
                    events.emit(List.of());
                    returned.countDown();
                });
                var refresh = new Thread(() -> events.emit(List.of(
                        new StoreEvents.Update(StoreReferences.MAIN, mainBefore.name(), mainMoved.name()))));
                refresh.setDaemon(true);

                refresh.start();
                boolean reentered = returned.await(WAIT_SECONDS, TimeUnit.SECONDS);
                refresh.join(TimeUnit.SECONDS.toMillis(WAIT_SECONDS));

                assertAll(
                        () -> assertTrue(reentered, "the nested unchanged() returns"),
                        () -> assertFalse(refresh.isAlive(), "the refresh ends"),
                        () -> assertEquals(mainMoved, tip(index, StoreReferences.MAIN), "main is indexed fresh"));
            }
        }

        /**
         * A contributor that performs a no-move operation on every call, while the index is stale: without the retry
         * restricted to the outermost holder of the index lock, every nested {@code unchanged()} read the flag still
         * set and refreshed again, calling the contributor again, until the stack overflowed. The contributor stops
         * re-entering at {@value #REENTRY_BOUND} calls, so the test fails on that bound instead of overflowing.
         */
        @Test
        @DisplayName("GDR-STORE-9: a contributor re-entering unchanged() on a stale index defers the retry, no recursion")
        void reenteringContributorOnStaleIndexDoesNotRecurse(@Remote LocalRemote remote) throws Exception {
            var repository = remote.repository();
            var layout = layout(repository);
            var events = new StoreEvents(updates -> {
                // no listeners
            });
            var calls = new AtomicInteger();
            var armed = new AtomicBoolean();
            var bounded = new AtomicBoolean();
            IndexContributor<String> contributor = document -> {
                if (armed.get()) {
                    if (calls.incrementAndGet() < REENTRY_BOUND) {
                        events.emit(List.of());
                    } else {
                        bounded.set(true);
                    }
                }
                return document.key().id();
            };

            try (var index = direct(repository, layout, contributor, events)) {
                var workingBefore = tip(index, layout.workingBranch());
                var text = content();
                ObjectId blob;
                try (var formatter = new ObjectInserter.Formatter()) {
                    blob = formatter.idFor(Constants.OBJ_BLOB, text.getBytes(StandardCharsets.UTF_8));
                }
                var path = path(layout.working(), ".json");
                Map<String, String> others = new TreeMap<>(layout.workingTree());
                others.remove(path);
                var broken = commitWithMissingBlob(repository, layout.workingBranch(), others, path, blob,
                        workingBefore);
                events.emit(List.of(new StoreEvents.Update(layout.workingBranch(), workingBefore.name(),
                        broken.name())));
                var staleAfterMove = tip(index, layout.workingBranch());

                armed.set(true);
                events.emit(List.of());
                int failingRetryCalls = calls.getAndSet(0);
                var staleAfterFailingRetry = tip(index, layout.workingBranch());
                try (ObjectInserter inserter = repository.newObjectInserter()) {
                    inserter.insert(Constants.OBJ_BLOB, text.getBytes(StandardCharsets.UTF_8));
                    inserter.flush();
                }
                events.emit(List.of());
                int recoveringRetryCalls = calls.getAndSet(0);
                var recovered = tip(index, layout.workingBranch());
                events.emit(List.of());
                int currentCalls = calls.get();

                assertAll(
                        () -> assertFalse(bounded.get(), "the contributor never reached the re-entry bound"),
                        () -> assertEquals(workingBefore, staleAfterMove, "the unreadable source keeps its tip"),
                        // the missing blob fails the read of the working branch before its document reaches the
                        // contributor, and every other source is current, so the failing retry calls it for nothing
                        () -> assertEquals(0, failingRetryCalls,
                                "a retry that still fails calls the contributor for no document"),
                        () -> assertEquals(workingBefore, staleAfterFailingRetry,
                                "a retry that still fails keeps the index stale"),
                        // the recovering retry re-reads the one changed document of the working branch; its nested
                        // no-move call is deferred, so no second pass calls the contributor again
                        () -> assertEquals(1, recoveringRetryCalls,
                                "the next operation retries in one pass, the restored document read once"),
                        () -> assertEquals(broken, recovered, "the retry indexes the restored source"),
                        () -> assertEquals(0, currentCalls, "the outer refresh cleared the stale mark"));
            }
        }

        /**
         * Finding 7e7455: the refresh after a move of {@code main} has read the references, the working branch still at
         * B, when its contributor moves the working branch to C and reports the move on the same thread. Without the
         * deferral of a nested move, the nested refresh published C, the outer refresh then published its own index with
         * the working branch at B and cleared the stale mark, and the next no-move operation refreshed nothing: the
         * assertion "the next no-move operation indexes the working branch at C" failed.
         */
        @Test
        @DisplayName("GDR-STORE-9: a move reported from a contributor leaves the overtaken refresh stale, not older")
        void nestedMoveLeavesOvertakenRefreshStale(@Remote LocalRemote remote) {
            var repository = remote.repository();
            var layout = layout(repository);
            var events = new StoreEvents(updates -> {
                // no listeners
            });
            var gate = new Gate();

            try (var index = direct(repository, layout, gate, events)) {
                var workingBefore = tip(index, layout.workingBranch());
                var mainBefore = tip(index, StoreReferences.MAIN);
                var mainMoved = commit(repository, StoreReferences.MAIN, merged(layout.main(),
                        Map.of(path(layout.finalized(), ".json"), content())), mainBefore);
                AtomicReference<@Nullable ObjectId> workingMoved = new AtomicReference<>();
                gate.reset();
                gate.runOnce(() -> {
                    var moved = commit(repository, layout.workingBranch(), merged(layout.workingTree(),
                            Map.of(path(layout.working(), ".json"), content())), workingBefore);
                    workingMoved.set(moved);
                    events.emit(List.of(new StoreEvents.Update(layout.workingBranch(), workingBefore.name(),
                            moved.name())));
                });

                events.emit(List.of(new StoreEvents.Update(StoreReferences.MAIN, mainBefore.name(),
                        mainMoved.name())));
                var outerCalls = gate.calls();
                var workingAfterOuter = tip(index, layout.workingBranch());
                gate.reset();
                events.emit(List.of());

                assertAll(
                        () -> assertEquals(List.of(layout.finalized()), outerCalls,
                                "the outer refresh calls the contributor for its one changed document, no nested pass"),
                        () -> assertEquals(mainMoved, tip(index, StoreReferences.MAIN), "main is indexed fresh"),
                        () -> assertEquals(workingBefore, workingAfterOuter,
                                "the outer refresh publishes the working branch it read"),
                        () -> assertEquals(Objects.requireNonNull(workingMoved.get(), "the contributor moved"),
                                tip(index, layout.workingBranch()),
                                "the next no-move operation indexes the working branch at C"),
                        () -> assertEquals(List.of(layout.working()), gate.calls(),
                                "the retry reads the moved document"));
            }
        }

        /**
         * The invalidation of another writer's open reaches the index from a contributor of its running refresh, with
         * no {@code moved} call after it (an earlier observer threw): like a nested move it leaves the refresh stale,
         * so the next no-move operation indexes what the contributor changed, and the refresh does not clear the mark.
         */
        @Test
        @DisplayName("GDR-STORE-9: an invalidation from a contributor leaves the running refresh stale")
        void nestedInvalidationLeavesRunningRefreshStale(@Remote LocalRemote remote) {
            var repository = remote.repository();
            var layout = layout(repository);
            var events = new StoreEvents(updates -> {
                // no listeners
            });
            var gate = new Gate();

            try (var index = direct(repository, layout, gate, events)) {
                var workingBefore = tip(index, layout.workingBranch());
                var mainBefore = tip(index, StoreReferences.MAIN);
                var mainMoved = commit(repository, StoreReferences.MAIN, merged(layout.main(),
                        Map.of(path(layout.finalized(), ".json"), content())), mainBefore);
                AtomicReference<@Nullable ObjectId> workingMoved = new AtomicReference<>();
                gate.reset();
                gate.runOnce(() -> {
                    workingMoved.set(commit(repository, layout.workingBranch(), merged(layout.workingTree(),
                            Map.of(path(layout.working(), ".json"), content())), workingBefore));
                    events.invalidate();
                });

                events.emit(List.of(new StoreEvents.Update(StoreReferences.MAIN, mainBefore.name(),
                        mainMoved.name())));
                var workingAfterOuter = tip(index, layout.workingBranch());
                gate.reset();
                events.emit(List.of());

                assertAll(
                        () -> assertEquals(workingBefore, workingAfterOuter,
                                "the running refresh publishes the working branch it read"),
                        () -> assertEquals(Objects.requireNonNull(workingMoved.get(), "the contributor moved"),
                                tip(index, layout.workingBranch()),
                                "the next no-move operation indexes the working branch the contributor moved"));
            }
        }

        /**
         * The counterpart of {@link #nestedMoveLeavesOvertakenRefreshStale}: a refresh that no nested move overtook
         * publishes its result current, and the next no-move operation rebuilds nothing.
         */
        @Test
        @DisplayName("GDR-STORE-9: a refresh without a nested move stays current; the next no-move call rebuilds nothing")
        void refreshWithoutNestedMoveStaysCurrent(@Remote LocalRemote remote) {
            var repository = remote.repository();
            var layout = layout(repository);
            var events = new StoreEvents(updates -> {
                // no listeners
            });
            var gate = new Gate();

            try (var index = direct(repository, layout, gate, events)) {
                var mainBefore = tip(index, StoreReferences.MAIN);
                var mainMoved = commit(repository, StoreReferences.MAIN, merged(layout.main(),
                        Map.of(path(layout.finalized(), ".json"), content())), mainBefore);
                events.emit(List.of(new StoreEvents.Update(StoreReferences.MAIN, mainBefore.name(),
                        mainMoved.name())));
                gate.reset();

                events.emit(List.of());

                assertAll(
                        () -> assertEquals(mainMoved, tip(index, StoreReferences.MAIN), "main is indexed fresh"),
                        () -> assertEquals(List.of(), gate.calls(), "the next no-move operation rebuilt nothing"));
            }
        }

        /**
         * Finding 7e7455 through another index: the contributor of a snapshot of index A moves the working branch and
         * reports the move. Without the deferral of a nested move, index B refreshed inside A's snapshot as the nested
         * observer, so the assertion "B's contributor is not called inside A's snapshot" failed.
         */
        @Test
        @DisplayName("GDR-STORE-9: a move reported from a snapshot's contributor defers the refresh of another index")
        void nestedMoveFromSnapshotDefersOtherIndex(@Remote LocalRemote remote) {
            var repository = remote.repository();
            var layout = layout(repository);
            var events = new StoreEvents(updates -> {
                // no listeners
            });
            var gateA = new Gate();
            var gateB = new Gate();

            try (var a = direct(repository, layout, gateA, events); var b = direct(repository, layout, gateB, events)) {
                var before = tip(b, layout.workingBranch());
                AtomicReference<@Nullable ObjectId> moved = new AtomicReference<>();
                AtomicReference<@Nullable List<DocumentKey>> callsOfBDuring = new AtomicReference<>();
                gateA.reset();
                gateB.reset();
                gateA.runOnce(() -> {
                    var next = commit(repository, layout.workingBranch(), merged(layout.workingTree(),
                            Map.of(path(layout.working(), ".json"), content())), before);
                    moved.set(next);
                    events.emit(List.of(new StoreEvents.Update(layout.workingBranch(), before.name(), next.name())));
                    callsOfBDuring.set(gateB.calls());
                });

                var snapshot = a.snapshot(layout.mainTip().name());
                var staleAfterSnapshot = tip(b, layout.workingBranch());
                events.emit(List.of());
                var movedTip = Objects.requireNonNull(moved.get(), "the contributor moved");

                assertAll(
                        () -> assertTrue(snapshot.isOk(), "the snapshot of index A is built"),
                        () -> assertEquals(List.of(), callsOfBDuring.get(),
                                "B's contributor is not called inside A's snapshot"),
                        () -> assertEquals(before, staleAfterSnapshot, "B stays stale until the next operation"),
                        () -> assertEquals(movedTip, tip(b, layout.workingBranch()),
                                "the next no-move operation refreshes B to the new tip"),
                        () -> assertEquals(movedTip, tip(a, layout.workingBranch()), "and refreshes A"));
            }
        }

        /**
         * Finding c5f522: two indexes on the events of one writer, whose contributors each emit an operation that moved
         * nothing from inside a snapshot, on two threads. With one lock per index, the first thread held the lock of
         * index A and its nested {@code unchanged()} on index B waited for B's lock, which the second thread held while
         * its nested {@code unchanged()} waited for A's: neither ended, and the assertion "both threads end within the
         * deadline, so the two indexes did not wait for each other" failed. With the one lock of the writer's indexes
         * the second thread waits until the first released it, and both end.
         */
        @Test
        @DisplayName("GDR-STORE-9: two indexes of one writer whose contributors move nothing never wait for each other")
        void twoIndexesWithNoMoveContributorsDoNotDeadlock(@Remote LocalRemote remote) throws Exception {
            var repository = remote.repository();
            var layout = layout(repository);
            var events = new StoreEvents(updates -> {
                // no listeners
            });
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(WAIT_SECONDS);
            var armed = new AtomicBoolean();
            var first = new NoMoveContributor(events, armed, deadline);
            var second = new NoMoveContributor(events, armed, deadline);
            List<Throwable> failures = Collections.synchronizedList(new ArrayList<>());

            try (var a = direct(repository, layout, first, events);
                 var b = direct(repository, layout, second, events)) {
                AtomicReference<@Nullable StoreResult<StoreIndex.Snapshot<String>>> fromA = new AtomicReference<>();
                AtomicReference<@Nullable StoreResult<StoreIndex.Snapshot<String>>> fromB = new AtomicReference<>();
                var threadA = new Thread(() -> fromA.set(a.snapshot(layout.mainTip().name())), "snapshot-a");
                var threadB = new Thread(() -> fromB.set(b.snapshot(layout.mainTip().name())), "snapshot-b");
                for (Thread thread : List.of(threadA, threadB)) {
                    thread.setDaemon(true);
                    thread.setUncaughtExceptionHandler((failed, e) -> failures.add(e));
                }
                first.partner(second, threadB);
                second.partner(first, threadA);
                armed.set(true);

                threadA.start();
                threadB.start();
                TimeUnit.NANOSECONDS.timedJoin(threadA, Math.max(0, deadline - System.nanoTime()));
                TimeUnit.NANOSECONDS.timedJoin(threadB, Math.max(0, deadline - System.nanoTime()));
                boolean ended = !threadA.isAlive() && !threadB.isAlive();
                armed.set(false);

                assertAll(
                        () -> assertTrue(ended,
                                "both threads end within the deadline, so the two indexes did not wait for each other"),
                        () -> assertTrue(Objects.requireNonNull(fromA.get(), "snapshot A returned").isOk(),
                                "the snapshot of index A is built"),
                        () -> assertTrue(Objects.requireNonNull(fromB.get(), "snapshot B returned").isOk(),
                                "the snapshot of index B is built"),
                        () -> assertEquals(1, first.actions.get(), "the contributor of A emitted once"),
                        () -> assertEquals(1, second.actions.get(), "the contributor of B emitted once"),
                        () -> assertEquals(List.of(), failures, "no thread failed"),
                        () -> assertEquals(layout.mainTip(), tip(a, StoreReferences.MAIN), "index A is unchanged"),
                        () -> assertEquals(layout.mainTip(), tip(b, StoreReferences.MAIN), "index B is unchanged"));
            }
        }

        /**
         * Finding c5f522, the deferral through the other index: both indexes of one writer are stale, and the
         * contributor of index A emits an operation that moved nothing from inside a snapshot of A. The nested
         * {@code unchanged()} of index B runs under the one lock A's snapshot holds, so it defers its retry like a
         * nested call on the same index: B's contributor is not called and B stays stale until the next operation.
         * With one lock per index, B took its own free lock as the outermost holder and refreshed inside A's snapshot,
         * so the assertion "the retry of B is deferred" failed.
         */
        @Test
        @DisplayName("GDR-STORE-9: a nested no-move call through another index of the writer defers its retry")
        void nestedCallThroughOtherIndexDefersRetry(@Remote LocalRemote remote) throws Exception {
            var repository = remote.repository();
            var layout = layout(repository);
            var events = new StoreEvents(updates -> {
                // no listeners
            });
            var gateA = new Gate();
            var gateB = new Gate();

            try (var a = direct(repository, layout, gateA, events); var b = direct(repository, layout, gateB, events)) {
                var before = tip(b, layout.workingBranch());
                var text = content();
                ObjectId blob;
                try (var formatter = new ObjectInserter.Formatter()) {
                    blob = formatter.idFor(Constants.OBJ_BLOB, text.getBytes(StandardCharsets.UTF_8));
                }
                var path = path(layout.working(), ".json");
                Map<String, String> others = new TreeMap<>(layout.workingTree());
                others.remove(path);
                var broken = commitWithMissingBlob(repository, layout.workingBranch(), others, path, blob, before);
                events.emit(List.of(new StoreEvents.Update(layout.workingBranch(), before.name(), broken.name())));
                try (ObjectInserter inserter = repository.newObjectInserter()) {
                    inserter.insert(Constants.OBJ_BLOB, text.getBytes(StandardCharsets.UTF_8));
                    inserter.flush();
                }
                gateA.reset();
                gateB.reset();
                AtomicReference<@Nullable List<DocumentKey>> callsOfBDuring = new AtomicReference<>();
                AtomicReference<@Nullable ObjectId> tipOfBDuring = new AtomicReference<>();
                gateA.runOnce(() -> {
                    events.emit(List.of());
                    callsOfBDuring.set(gateB.calls());
                    tipOfBDuring.set(tip(b, layout.workingBranch()));
                });

                var snapshot = a.snapshot(layout.mainTip().name());
                var staleAfterSnapshot = tip(b, layout.workingBranch());
                events.emit(List.of());

                assertAll(
                        () -> assertTrue(snapshot.isOk(), "the snapshot of index A is built"),
                        () -> assertEquals(List.of(), callsOfBDuring.get(),
                                "the retry of B is deferred: its contributor is not called inside A's snapshot"),
                        () -> assertEquals(before, tipOfBDuring.get(), "B stays stale inside A's snapshot"),
                        () -> assertEquals(before, staleAfterSnapshot, "and after it, until the next operation"),
                        () -> assertEquals(broken, tip(b, layout.workingBranch()),
                                "the next operation retries B as the outermost holder"),
                        () -> assertEquals(broken, tip(a, layout.workingBranch()), "and retries A"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-9: a snapshot during a refresh waits; no contributor is called by two threads at once")
        void snapshotDuringRefreshWaits(@Remote LocalRemote remote) throws Exception {
            var repository = remote.repository();
            var layout = layout(repository);
            var events = new StoreEvents(updates -> {
                // no listeners
            });
            var probe = new Probe();

            try (var index = direct(repository, layout, probe, events)) {
                var before = tip(index, layout.workingBranch());
                var moved = commit(repository, layout.workingBranch(),
                        merged(layout.workingTree(), Map.of(path(layout.working(), ".json"), content())), before);
                probe.blocking = true;
                var refresh = new Thread(() -> events.emit(List.of(new StoreEvents.Update(layout.workingBranch(),
                        before.name(), moved.name()))));
                refresh.start();
                assertTrue(probe.inside.await(WAIT_SECONDS, TimeUnit.SECONDS), "the refresh is inside the contributor");
                AtomicReference<StoreResult<StoreIndex.Snapshot<String>>> snapshot = new AtomicReference<>();
                var reader = new Thread(() -> snapshot.set(index.snapshot(layout.mainTip().name())));
                reader.start();
                ThreadStates.awaitParkedOrEnded(reader, WAIT_SECONDS);
                boolean waited = reader.isAlive();

                probe.release.countDown();
                refresh.join(TimeUnit.SECONDS.toMillis(WAIT_SECONDS));
                reader.join(TimeUnit.SECONDS.toMillis(WAIT_SECONDS));

                assertAll(
                        () -> assertTrue(waited, "the snapshot waits for the refresh"),
                        () -> assertEquals(1, probe.maxActive.get(), "one thread at a time in the contributor"),
                        () -> assertTrue(snapshot.get().isOk(), "the snapshot is built afterwards"),
                        () -> assertEquals(moved, tip(index, layout.workingBranch()), "the refresh completed"));
            }
        }

        /**
         * The index opens neither the target of a link nor a file above the bound. Without the paths it tells, the
         * contributor takes the link for absent, and the large file leaves the whole source unread.
         */
        @ParameterizedTest
        @ValueSource(booleans = {false, true})
        @DisplayName("GDR-STORE-9: a symbolic link and a fetched blob above 16 MiB are told to the contributor without content; the repaired file is read")
        void pathWithoutContentIsTold(boolean link, @Remote LocalRemote remote) {
            var repository = remote.repository();
            var layout = layout(repository);
            var recorder = new Recorder();
            var beside = path(layout.working(), "/" + word());
            var text = content();
            var tree = merged(layout.workingTree(), Map.of(beside, link ? text : OVERSIZED));
            var own = layout.workingTree().get(path(layout.working(), ".json"));
            var events = new StoreEvents(updates -> {
                // no listeners
            });

            try (var index = direct(repository, layout, recorder, events)) {
                var before = tip(index, layout.workingBranch());
                var told = commit(repository, layout.workingBranch(), tree,
                        link ? Map.of(beside, FileMode.SYMLINK) : Map.of(), before);
                recorder.withheld.clear();
                events.emit(List.of(new StoreEvents.Update(layout.workingBranch(), before.name(), told.name())));
                var withheldWhileThere = List.copyOf(recorder.withheld);
                var tipWhileThere = tip(index, layout.workingBranch());
                var entryWhileThere = index.entries(layout.workingBranch(), layout.documents()).get(layout.working());
                var staleWhileThere = index.isStale();
                recorder.withheld.clear();
                // the file of the repair has the very blob of the link
                var repaired = commit(repository, layout.workingBranch(),
                        merged(layout.workingTree(), Map.of(beside, text)), told);

                events.emit(List.of(new StoreEvents.Update(layout.workingBranch(), told.name(), repaired.name())));

                assertAll(
                        () -> assertEquals(List.of(Set.of(beside)), withheldWhileThere,
                                "the contributor is told the one path"),
                        () -> assertEquals(told, tipWhileThere, "the source is read"),
                        () -> assertFalse(staleWhileThere, "and the index is current"),
                        () -> assertEquals(own, entryWhileThere, "the other file is handed over"),
                        () -> assertEquals(List.of(Set.of()), List.copyOf(recorder.withheld),
                                "the repaired document is passed again, with every file"),
                        () -> assertEquals(entry(Map.of(path(layout.working(), ".json"), own, beside, text)),
                                index.entries(layout.workingBranch(), layout.documents()).get(layout.working()),
                                "and its entry is that of both files"));
            }
        }

        /**
         * The record of a document that failed holds every path as the tree lists it, also one the contributor does not
         * read. The next commit changes the kind of such a path alone, which drops the record, and its refresh ends at
         * another document, so nothing is published. The branch then returns to the commit the document failed at: no
         * record is left to skip it, and the contributor, which accepts it by now, is called.
         */
        @Test
        @DisplayName("GDR-STORE-9: a link the contributor does not read that becomes a file drops the record of its failed document")
        void repairedLinkDropsTheRecord(@Remote LocalRemote remote) {
            var repository = remote.repository();
            var layout = layout(repository);
            var recorder = new Recorder();
            var suffix = "/" + word() + ".bin";
            recorder.unreadSuffix = suffix;
            var failing = layout.finalized();
            var beside = path(failing, suffix);
            var poison = content();
            var poisonOfOther = content();
            var other = value(DocumentKey.of(layout.documents(), Ulid.next()));
            var tree = merged(layout.main(), Map.of(path(failing, ".json"), poison, beside, content()));
            var events = new StoreEvents(updates -> {
                // no listeners
            });

            try (var index = direct(repository, layout, recorder, events)) {
                recorder.poison = poison;
                var failed = commit(repository, StoreReferences.MAIN, tree, Map.of(beside, FileMode.SYMLINK),
                        layout.mainTip());
                var toFailed = update(layout.mainTip(), failed);
                assertThrows(IllegalStateException.class, () -> events.emit(toFailed), "the document is recorded");
                recorder.poison = poisonOfOther;
                var repaired = commit(repository, StoreReferences.MAIN,
                        merged(tree, Map.of(path(other, ".json"), poisonOfOther)), failed);
                var toRepaired = update(failed, repaired);
                assertThrows(IllegalStateException.class, () -> events.emit(toRepaired),
                        "another document ends the refresh at the repaired link");
                recorder.poison = null;
                forceTo(repository, StoreReferences.MAIN, failed);
                recorder.withheld.clear();

                events.emit(update(repaired, failed));

                assertAll(
                        () -> assertEquals(Set.of(Set.of()), Set.copyOf(recorder.withheld),
                                "the document is passed again, and a path it does not read is not told"),
                        () -> assertTrue(String.valueOf(index.entries(StoreReferences.MAIN, layout.documents())
                                .get(failing)).contains(poison), "and has the entry of its content"),
                        () -> assertFalse(index.isStale(), "the index holds no record"));
            }
        }

        private static List<StoreEvents.Update> update(ObjectId before, ObjectId after) {
            return List.of(new StoreEvents.Update(StoreReferences.MAIN, before.name(), after.name()));
        }

        /**
         * A file the contributor does not read is not opened: a blob above the bound the index reads every blob with
         * leaves the source readable, the contributor is handed the other file only, and a changed blob id of the
         * unread file still passes the document again.
         */
        @Test
        @DisplayName("GDR-STORE-9: a file its contributor does not read is not opened and still counts as content")
        void unreadFileIsNotOpened(@Remote LocalRemote remote) {
            var repository = remote.repository();
            var layout = layout(repository);
            var recorder = new Recorder();
            var suffix = "/" + word() + ".bin";
            recorder.unreadSuffix = suffix;
            var read = path(layout.working(), ".json");
            var unread = path(layout.working(), suffix);
            var text = content();
            var events = new StoreEvents(updates -> {
                // no listeners
            });

            try (var index = direct(repository, layout, recorder, events)) {
                var before = tip(index, layout.workingBranch());
                var oversized = commit(repository, layout.workingBranch(), merged(layout.workingTree(),
                        Map.of(read, text, unread, "x".repeat(ExplicitSave.BLOB_LIMIT + 1))), before);
                recorder.reset();
                recorder.handed.clear();
                events.emit(List.of(new StoreEvents.Update(layout.workingBranch(), before.name(), oversized.name())));
                var handedFirst = List.copyOf(recorder.handed);
                var entryFirst = index.entries(layout.workingBranch(), layout.documents()).get(layout.working());
                var changed = commit(repository, layout.workingBranch(), merged(layout.workingTree(),
                        Map.of(read, text, unread, content())), oversized);
                recorder.reset();

                events.emit(List.of(new StoreEvents.Update(layout.workingBranch(), oversized.name(), changed.name())));

                assertAll(
                        () -> assertEquals(List.of(Set.of(read)), handedFirst,
                                "the contributor is handed the file it reads, not the other"),
                        () -> assertEquals(text, entryFirst, "the entry of the file read"),
                        () -> assertEquals(changed, tip(index, layout.workingBranch()),
                                "the source is read although a file of it is above the bound"),
                        () -> assertEquals(List.of(layout.working()), recorder.calls(),
                                "a changed unread file passes the document again"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-9: an operation that moves no reference retries a refresh that failed")
        void unchangedOperationRetriesAFailedRefresh(@Remote LocalRemote remote) throws Exception {
            var repository = remote.repository();
            var layout = layout(repository);
            var events = new StoreEvents(updates -> {
                // no listeners
            });

            try (var index = direct(repository, layout, new Recorder(), events)) {
                var before = tip(index, layout.workingBranch());
                var text = content();
                ObjectId blob;
                try (var formatter = new ObjectInserter.Formatter()) {
                    blob = formatter.idFor(Constants.OBJ_BLOB, text.getBytes(StandardCharsets.UTF_8));
                }
                var path = path(layout.working(), ".json");
                Map<String, String> others = new TreeMap<>(layout.workingTree());
                others.remove(path);
                var moved = commitWithMissingBlob(repository, layout.workingBranch(), others, path, blob, before);

                events.emit(List.of(new StoreEvents.Update(layout.workingBranch(), before.name(), moved.name())));
                var afterFailure = tip(index, layout.workingBranch());
                try (ObjectInserter inserter = repository.newObjectInserter()) {
                    inserter.insert(Constants.OBJ_BLOB, text.getBytes(StandardCharsets.UTF_8));
                    inserter.flush();
                }
                events.emit(List.of());

                assertAll(
                        () -> assertEquals(before, afterFailure, "the failed refresh keeps the previous index"),
                        () -> assertEquals(moved, tip(index, layout.workingBranch()),
                                "the operation without a moved reference retried the refresh"),
                        () -> assertEquals(text, index.entries(layout.workingBranch(), layout.documents())
                                .get(layout.working()), "the document as the clone holds it"));
            }
        }

        /**
         * The contributor of the first of two indexes throws: the emission still refreshes the second index, and the
         * next operation, which moves nothing, retries the first. Before every index was called also when one before it
         * threw, the emission ended at the first index, and the assertion "the failed emission refreshed the second
         * index" failed.
         */
        @Test
        @DisplayName("GDR-STORE-9: a failed emission refreshes every other index; the next operation retries the failed one")
        void failedEmissionRefreshesEveryOtherIndex(@Remote LocalRemote remote) {
            var repository = remote.repository();
            var layout = layout(repository);
            var events = new StoreEvents(updates -> {
                // no listeners
            });
            var throwing = new Recorder();
            var other = new Recorder();

            try (var first = direct(repository, layout, throwing, events);
                 var second = direct(repository, layout, other, events)) {
                var before = tip(second, layout.workingBranch());
                var text = content();
                var path = path(layout.working(), ".json");
                Map<String, String> files = new TreeMap<>(layout.workingTree());
                files.put(path, text);
                var moved = commit(repository, layout.workingBranch(), files, before);
                throwing.poison = text;
                List<StoreEvents.Update> update = List.of(
                        new StoreEvents.Update(layout.workingBranch(), before.name(), moved.name()));

                var failure = assertThrows(IllegalStateException.class, () -> events.emit(update),
                        "the contributor of the first index throws");
                var secondTip = tip(second, layout.workingBranch());
                var failedTip = tip(first, layout.workingBranch());
                throwing.poison = null;
                events.emit(List.of());

                assertAll(
                        () -> assertEquals(text, failure.getMessage(), "the first exception propagates unchanged"),
                        () -> assertEquals(moved, secondTip, "the failed emission refreshed the second index"),
                        () -> assertEquals(text, second.entries(layout.workingBranch(), layout.documents())
                                .get(layout.working()), "the document as the clone holds it"),
                        () -> assertEquals(before, failedTip, "the index whose contributor threw kept its tip"),
                        () -> assertEquals(moved, tip(first, layout.workingBranch()),
                                "the next operation, which moved nothing, retried the index whose contributor threw"));
            }
        }

        @Test
        @DisplayName("GDR-NFR-3: the full re-read when the indexed commit is gone logs no document id")
        void fallbackLogsNoDocumentId(@Remote LocalRemote remote) throws Exception {
            var repository = remote.repository();
            var layout = layout(repository);
            var events = new StoreEvents(updates -> {
                // no listeners
            });

            try (var index = direct(repository, layout, new Recorder(), events)) {
                var before = tip(index, layout.workingBranch());
                var text = content();
                var unrelated = commit(repository, layout.workingBranch(),
                        Map.of(path(layout.working(), ".json"), text));
                var name = before.name();
                Files.delete(repository.getDirectory().toPath().resolve("objects").resolve(name.substring(0, 2))
                        .resolve(name.substring(2)));

                events.emit(List.of(new StoreEvents.Update(layout.workingBranch(), name, unrelated.name())));

                assertAll(
                        () -> assertEquals(unrelated, tip(index, layout.workingBranch()), "read in full"),
                        () -> assertEquals(text, index.entries(layout.workingBranch(), layout.documents())
                                .get(layout.working()), "the document of the new tip"),
                        () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.DEBUG,
                                "since its indexed commit were not read"),
                        () -> assertNothingLeaks(null, List.of(layout.working().id())));
            }
        }
    }

    /** The malformed commit shapes of {@link MalformedObjects}, each with the JGit 8.0.0 exception it raises. */
    private enum MalformedCommitShape {

        /** A commit whose tree line is no object id: {@code InvalidObjectIdException}. */
        INVALID_TREE_ID("tree line that is no object id", (repository, tree) -> MalformedObjects
            .invalidTreeIdCommit(repository)),

        /** A commit whose parent line is no object id: {@code InvalidObjectIdException}. */
        INVALID_PARENT_ID("parent line that is no object id", MalformedObjects::invalidParentIdCommit),

        /** A commit that ends after its tree line: {@code ArrayIndexOutOfBoundsException}. */
        ENDS_AFTER_TREE_LINE("commit that ends after its tree line", MalformedObjects::endsAfterTreeLineCommit),

        /** A commit whose parent line names its own tree: {@code ClassCastException}. */
        PARENT_IS_ITS_TREE("parent line that names its own tree", MalformedObjects::parentIsItsTreeCommit);

        private final String description;
        private final CommitWrite write;

        MalformedCommitShape(String description, CommitWrite write) {
            this.description = description;
            this.write = write;
        }

        /** Writes the malformed commit of this shape over the tree of a commit. */
        ObjectId write(Repository repository, ObjectId base) throws IOException {
            return write.write(repository, repository.parseCommit(base).getTree().copy());
        }

        @Override
        public String toString() {
            return description;
        }
    }

    /** Writes a commit over a tree. */
    @FunctionalInterface
    private interface CommitWrite {

        ObjectId write(Repository repository, ObjectId tree) throws IOException;
    }

    /** A recording contributor for both collections of a layout. */
    private Map<DocumentCollection, IndexContributor<String>> contributors(Layout layout) {
        var recorder = new Recorder();
        Map<DocumentCollection, IndexContributor<String>> contributors = new LinkedHashMap<>();
        contributors.put(layout.documents(), recorder);
        contributors.put(layout.numbered(), recorder);
        return contributors;
    }
}
