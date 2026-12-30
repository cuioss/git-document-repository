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

import static org.eclipse.jgit.lib.ObjectReader.OBJ_ANY;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;
import java.util.stream.Stream;


import de.cuioss.git.document.store.DocumentCollection.Kind;
import de.cuioss.git.document.testing.MalformedObjects;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.eclipse.jgit.internal.storage.file.FileRepository;
import org.eclipse.jgit.lib.AnyObjectId;
import org.eclipse.jgit.lib.CommitBuilder;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.ObjectLoader;
import org.eclipse.jgit.lib.ObjectReader;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.TreeFormatter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.TestReporter;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * What the opening of an index reads of a repository whose documents each have a working branch (GDR-STORE-9): the
 * working branch of a document starts at {@code main} and holds every other document too, and the read of the branch
 * walks the files of its own document only. The test counts the tree objects and the files the opening reads, on a
 * handle of the clone that records them, for two numbers of documents, and compares them with the count a read of one
 * document per branch has: both grow with the number of documents, not with its square. The entries the index holds
 * are compared with the content the test wrote, for every layout of a document's files (GDR-STORE-2).
 * <p>
 * A test that asserts no duration measures the opening over 1,000 and 3,000 documents and reports it; it runs only
 * when the system property {@value #MEASURE} is {@code true}, since it writes several hundred megabytes. Ids and
 * contents are generated; the layouts are the specified vocabulary.
 */
@EnableGeneratorController
@DisplayName("StoreIndex: what the opening reads over documents with working branches (GDR-STORE-9)")
class StoreIndexOpenCostTest {

    /** The system property that enables the measurement. */
    static final String MEASURE = "gdr.measure.open";

    /** The smaller number of documents of the counting test; the larger one is twice this. */
    private static final int DOCUMENTS = 12;

    @TempDir
    Path temp;

    private static String word() {
        return Generators.strings("abcdefghijklmnopqrstuvwxyz", 12, 20).next();
    }

    private static <V> V value(StoreResult<V> result) {
        assertTrue(result.isOk(), () -> "accepted: " + result.detail());
        return Objects.requireNonNull(result.value(), "a success carries its value");
    }

    /** The layouts of the files of one document below the directory of its collection (GDR-STORE-2). */
    enum Layout {

        /** The file {@code <collection>/<id>}. */
        FILE(1, 0),

        /** The file {@code <collection>/<id>.<suffix>}. */
        SUFFIX(1, 0),

        /** One file below the directory {@code <collection>/<id>/}. */
        DIRECTORY(1, 1),

        /** The file {@code <collection>/<id>.<suffix>} and one file below the directory {@code <collection>/<id>/}. */
        SUFFIX_AND_DIRECTORY(2, 1);

        private final int files;
        private final int subtrees;

        Layout(int files, int subtrees) {
            this.files = files;
            this.subtrees = subtrees;
        }
    }

    /** A handle on a bare repository that counts the trees and the files its readers open. */
    private static final class CountingRepository extends FileRepository {

        private final AtomicLong trees = new AtomicLong();
        private final AtomicLong blobs = new AtomicLong();

        CountingRepository(Path gitDir) throws IOException {
            super(gitDir.toFile());
        }

        @Override
        public ObjectReader newObjectReader() {
            return counting(super.newObjectReader());
        }

        private ObjectReader counting(ObjectReader reader) {
            return new ObjectReader.Filter() {

                @Override
                protected ObjectReader delegate() {
                    return reader;
                }

                @Override
                public ObjectReader newReader() {
                    return counting(reader.newReader());
                }

                @Override
                public ObjectLoader open(AnyObjectId id) throws IOException {
                    return open(id, OBJ_ANY);
                }

                @Override
                public ObjectLoader open(AnyObjectId id, int typeHint) throws IOException {
                    ObjectLoader loader = reader.open(id, typeHint);
                    if (loader.getType() == Constants.OBJ_TREE) {
                        trees.incrementAndGet();
                    } else if (loader.getType() == Constants.OBJ_BLOB) {
                        blobs.incrementAndGet();
                    }
                    return loader;
                }
            };
        }
    }

    /** What the test wrote: the collection, the keys in the order of their ids, and the content of every source. */
    private record Written(DocumentCollection collection, List<DocumentKey> keys, Map<DocumentKey, String> main,
    Map<String, Map<DocumentKey, String>> branches) {
    }

    /** What an opening read. */
    private record Read(long trees, long blobs, long entries, long nanos) {

        /** The counts alone, which do not depend on the machine. */
        Read withoutTime() {
            return new Read(trees, blobs, entries, 0);
        }
    }

    /** The entry of a document: its files by path with their content, as the contributor is handed them. */
    private static String entry(Map<String, byte[]> files) {
        return new TreeMap<>(files).entrySet().stream()
                .map(file -> file.getKey() + "=" + new String(file.getValue(), StandardCharsets.UTF_8))
                .collect(Collectors.joining(";"));
    }

    /**
     * Appends the entries of one document to the tree of its collection and returns its expected entry. The entries
     * of the documents are appended in the order of their ids, the file with a suffix before the directory, which is
     * the order of a tree.
     */
    private static String append(ObjectInserter inserter, TreeFormatter collectionTree, Layout layout,
            DocumentKey key, String attachment, String content) throws IOException {
        String directory = key.collection().directory() + "/";
        Map<String, byte[]> files = new LinkedHashMap<>();
        byte[] bytes = content.getBytes(StandardCharsets.UTF_8);
        if (layout == Layout.FILE) {
            collectionTree.append(key.id(), FileMode.REGULAR_FILE, inserter.insert(Constants.OBJ_BLOB, bytes));
            files.put(directory + key.id(), bytes);
        }
        if (layout == Layout.SUFFIX || layout == Layout.SUFFIX_AND_DIRECTORY) {
            collectionTree.append(key.id() + ".json", FileMode.REGULAR_FILE,
                    inserter.insert(Constants.OBJ_BLOB, bytes));
            files.put(directory + key.id() + ".json", bytes);
        }
        if (layout == Layout.DIRECTORY || layout == Layout.SUFFIX_AND_DIRECTORY) {
            var documentTree = new TreeFormatter();
            documentTree.append(attachment, FileMode.REGULAR_FILE, inserter.insert(Constants.OBJ_BLOB, bytes));
            collectionTree.append(key.id(), FileMode.TREE, inserter.insert(documentTree));
            files.put(directory + key.id() + "/" + attachment, bytes);
        }
        return entry(files);
    }

    private static ObjectId commit(ObjectInserter inserter, DocumentCollection collection, TreeFormatter collectionTree,
            ObjectId... parents) throws IOException {
        var root = new TreeFormatter();
        root.append(collection.directory(), FileMode.TREE, inserter.insert(collectionTree));
        var commit = new CommitBuilder();
        var ident = new PersonIdent(word(), "");
        commit.setTreeId(inserter.insert(root));
        commit.setParentIds(parents);
        commit.setAuthor(ident);
        commit.setCommitter(ident);
        commit.setMessage(word());
        return inserter.insert(commit);
    }

    /**
     * Writes {@code main} with every document, and a working branch per document that starts at {@code main}, holds
     * every document and changes its own. The objects go into one pack.
     */
    private static Written write(FileRepository repository, Layout layout, int documents) throws IOException {
        var collection = value(DocumentCollection.of("c" + word(), Kind.PER_DOCUMENT));
        List<DocumentKey> keys = new ArrayList<>();
        for (String id : Stream.generate(Ulid::next).limit(documents).sorted().toList()) {
            keys.add(value(DocumentKey.of(collection, id)));
        }
        String attachment = word();
        Map<DocumentKey, String> contents = new LinkedHashMap<>();
        keys.forEach(key -> contents.put(key, word()));
        Map<DocumentKey, String> main = new LinkedHashMap<>();
        Map<String, Map<DocumentKey, String>> branches = new LinkedHashMap<>();
        Map<String, ObjectId> tips = new LinkedHashMap<>();
        try (ObjectInserter inserter = repository.getObjectDatabase().newPackInserter()) {
            var mainTree = new TreeFormatter();
            for (DocumentKey key : keys) {
                main.put(key, append(inserter, mainTree, layout, key, attachment, contents.get(key)));
            }
            ObjectId mainTip = commit(inserter, collection, mainTree);
            tips.put(StoreReferences.MAIN, mainTip);
            for (DocumentKey changed : keys) {
                var tree = new TreeFormatter();
                String changedContent = word();
                for (DocumentKey key : keys) {
                    String entry = append(inserter, tree, layout, key, attachment,
                            key.equals(changed) ? changedContent : contents.get(key));
                    if (key.equals(changed)) {
                        branches.put(StoreReferences.target(changed), Map.of(changed, entry));
                    }
                }
                tips.put(StoreReferences.target(changed), commit(inserter, collection, tree, mainTip));
            }
            inserter.flush();
        }
        for (Map.Entry<String, ObjectId> tip : tips.entrySet()) {
            MalformedObjects.writeLooseRef(repository, tip.getKey(), tip.getValue());
        }
        return new Written(collection, keys, main, branches);
    }

    private Path create(Layout layout, int documents, List<Written> written) throws IOException {
        var gitDir = temp.resolve(word() + ".git");
        try (FileRepository created = new FileRepository(gitDir.toFile())) {
            created.create(true);
            written.add(write(created, layout, documents));
        }
        return gitDir;
    }

    /** Opens an index over a repository and returns what the opening read, after comparing every entry. */
    private Read open(Layout layout, int documents, boolean compare) throws IOException {
        List<Written> all = new ArrayList<>();
        var gitDir = create(layout, documents, all);
        var written = all.getFirst();
        var events = new StoreEvents(updates -> {
            // no listeners in this test
        });
        IndexContributor<String> contributor = document -> entry(document.files());
        try (var repository = new CountingRepository(gitDir)) {
            long started = System.nanoTime();
            try (var index = value(StoreIndex.open(word(), repository, events,
                         Map.of(written.collection(), contributor)))) {
                var read = new Read(repository.trees.get(), repository.blobs.get(), index.entriesWalked(),
                        System.nanoTime() - started);
                assertFalse(index.isStale(), "the index is current");
                assertEquals(documents + 1, index.sources().size(), "main and every working branch are read");
                if (compare) {
                    Map<String, Map<DocumentKey, String>> held = new LinkedHashMap<>();
                    written.branches().keySet()
                            .forEach(branch -> held.put(branch, index.entries(branch, written.collection())));
                    assertAll(
                            () -> assertEquals(written.main(),
                                    index.entries(StoreReferences.MAIN, written.collection()),
                                    "main holds every document with the content written"),
                            () -> assertEquals(written.branches(), held,
                                    "every working branch holds its own document alone, with its changed content"));
                }
                return read;
            }
        }
    }

    /**
     * Without the scoped read every working branch read the files of every document, so the files walked were
     * {@code n + n * n} times the files of a document, and the assertion "the files walked" fails.
     */
    @ParameterizedTest
    @EnumSource(Layout.class)
    @DisplayName("GDR-STORE-9: the opening reads each document once per source that holds it as its own")
    void openingReadsEachDocumentOnce(Layout layout) throws Exception {
        var small = open(layout, DOCUMENTS, true);
        var large = open(layout, 2 * DOCUMENTS, true);

        assertAll(
                () -> assertEquals(expected(layout, DOCUMENTS), small.withoutTime(),
                        "the trees, files and entries read for " + DOCUMENTS + " documents"),
                () -> assertEquals(expected(layout, 2 * DOCUMENTS), large.withoutTime(),
                        "twice the documents read twice as much, not four times"));
    }

    /**
     * What an opening reads of {@code n} documents: of {@code main} the root, the collection and the directory of
     * every document that has one, and every file; of each working branch the root, the collection, the directory of
     * its own document and its files.
     */
    private static Read expected(Layout layout, int documents) {
        long trees = 2 + (long) documents * layout.subtrees + (long) documents * (2 + layout.subtrees);
        long files = 2L * documents * layout.files;
        return new Read(trees, files, files, 0);
    }

    private static long millis(long nanos) {
        return Duration.ofNanos(nanos).toMillis();
    }

    @ParameterizedTest
    @EnumSource(value = Layout.class, names = {"SUFFIX", "DIRECTORY"})
    @EnabledIfSystemProperty(named = MEASURE, matches = "true")
    @DisplayName("GDR-STORE-9: the opening over 1,000 and 3,000 documents with working branches is measured")
    void openingOverManyDocumentsIsMeasured(Layout layout, TestReporter reporter) throws Exception {
        Map<String, String> measured = new LinkedHashMap<>();
        for (int documents : List.of(1_000, 3_000)) {
            var read = open(layout, documents, false);
            measured.put(layout + "-" + documents + "-ms", Long.toString(millis(read.nanos())));
            measured.put(layout + "-" + documents + "-trees", Long.toString(read.trees()));
            measured.put(layout + "-" + documents + "-entries", Long.toString(read.entries()));
        }
        reporter.publishEntry(measured);
        // surefire keeps no report entry: the build directory holds the measurement of the last run
        Files.writeString(Path.of("target", "open-cost-" + layout + ".txt"), measured.toString());
        assertEquals(6, measured.size(), "both numbers of documents were measured");
    }
}
