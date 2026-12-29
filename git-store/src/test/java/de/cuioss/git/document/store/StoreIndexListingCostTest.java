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
import java.util.Optional;


import de.cuioss.git.document.core.RepositoryReader;
import de.cuioss.git.document.store.DocumentCollection.Kind;
import de.cuioss.git.document.testing.MalformedObjects;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.eclipse.jgit.lib.CommitBuilder;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.RefStorageFormat;
import org.eclipse.jgit.lib.RefUpdate;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.lib.TreeFormatter;
import org.eclipse.jgit.storage.file.FileRepositoryBuilder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestReporter;
import org.junit.jupiter.api.io.TempDir;

/**
 * The cost of the checked listing of references (GDR-CORE-23) where it is asked most often: the index lists the
 * branches of its clone at every refresh. A clone with 10,000 loose references below {@code refs/heads/} is refreshed
 * several times, each after a new commit of {@code main}; the test asserts that every refresh publishes {@code main}
 * and leaves the index current, and reports the median duration of a refresh and of the listing alone as report
 * entries of JUnit. It asserts no duration: a duration depends on the machine and its load.
 */
@EnableGeneratorController
@DisplayName("StoreIndex: a refresh with 10,000 loose references (GDR-CORE-23)")
class StoreIndexListingCostTest {

    /** The loose references of the clone, beside {@code main}. */
    private static final int REFERENCES = 10_000;

    /** The refreshes that are measured. */
    private static final int ROUNDS = 9;

    @TempDir
    Path temp;

    private static String word() {
        return Generators.strings("abcdefghijklmnopqrstuvwxyz", 12, 20).next();
    }

    private static <V> V value(StoreResult<V> result) {
        assertTrue(result.isOk(), () -> "accepted: " + result.detail());
        return Objects.requireNonNull(result.value(), "a success carries its value");
    }

    /** Writes a commit with one file onto {@code main}. */
    private static ObjectId commitOnMain(Repository repository, String path, ObjectId... parents) throws IOException {
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            var tree = new TreeFormatter();
            tree.append(path, FileMode.REGULAR_FILE,
                    inserter.insert(Constants.OBJ_BLOB, word().getBytes(StandardCharsets.UTF_8)));
            var commit = new CommitBuilder();
            var ident = new PersonIdent(word(), "");
            commit.setTreeId(inserter.insert(tree));
            commit.setParentIds(parents);
            commit.setAuthor(ident);
            commit.setCommitter(ident);
            commit.setMessage(word());
            ObjectId id = inserter.insert(commit);
            inserter.flush();
            RefUpdate update = repository.updateRef(StoreReferences.MAIN);
            update.setNewObjectId(id);
            update.setForceUpdate(true);
            update.disableRefLog();
            update.update();
            return id;
        }
    }

    private static long medianMillis(List<Long> nanos) {
        return Duration.ofNanos(nanos.stream().sorted().toList().get(nanos.size() / 2)).toMillis();
    }

    @Test
    @DisplayName("GDR-CORE-23: every refresh lists 10,000 loose references and leaves the index current")
    void refreshWithManyLooseReferences(TestReporter reporter) throws Exception {
        var gitDir = temp.resolve(word() + ".git");
        var documents = value(DocumentCollection.of("c" + word(), Kind.PER_DOCUMENT));
        var events = new StoreEvents(updates -> {
            // no listeners in this test
        });
        IndexContributor<String> contributor = IndexContributor.Document::source;
        List<Long> refreshes = new ArrayList<>();
        List<Long> listings = new ArrayList<>();
        List<Long> uncheckedListings = new ArrayList<>();
        try (Repository created = new FileRepositoryBuilder().setGitDir(gitDir.toFile()).setBare()
                     .setRefStorageFormat(RefStorageFormat.FILES).build()) {
            created.create(true);
            ObjectId tip = commitOnMain(created, word());
            String directory = Constants.R_HEADS + "x" + word() + "/";
            for (int number = 0; number < REFERENCES; number++) {
                MalformedObjects.writeLooseRef(created, directory + number, tip);
            }

            try (var index = value(StoreIndex.open(word(), created, events, Map.of(documents, contributor)))) {
                for (int round = 0; round < ROUNDS; round++) {
                    ObjectId moved = commitOnMain(created, word(), tip);
                    long started = System.nanoTime();
                    events.emit(List.of(new StoreEvents.Update(StoreReferences.MAIN, tip.name(), moved.name())));
                    refreshes.add(System.nanoTime() - started);
                    tip = moved;
                    long listing = System.nanoTime();
                    int listed = RepositoryReader.references(created, Constants.R_HEADS).size();
                    listings.add(System.nanoTime() - listing);
                    long unchecked = System.nanoTime();
                    int answered = created.getRefDatabase().getRefsByPrefix(Constants.R_HEADS).size();
                    uncheckedListings.add(System.nanoTime() - unchecked);
                    var published = index.commitId(StoreReferences.MAIN);
                    var expected = Optional.of(moved.name());
                    assertAll(
                            () -> assertEquals(expected, published, "the refresh publishes main at its new commit"),
                            () -> assertFalse(index.isStale(), "and leaves the index current"),
                            () -> assertEquals(REFERENCES + 1, listed, "the listing answers every reference"),
                            () -> assertEquals(listed, answered, "as the listing of JGit alone does"));
                }
            }
        }
        Map<String, String> medians = new LinkedHashMap<>();
        medians.put("refresh-median-ms", Long.toString(medianMillis(refreshes)));
        medians.put("listing-median-ms", Long.toString(medianMillis(listings)));
        medians.put("jgit-listing-median-ms", Long.toString(medianMillis(uncheckedListings)));
        reporter.publishEntry(medians);
        // surefire keeps no report entry: the build directory holds the medians of the last run
        Files.writeString(Path.of("target", "listing-cost.txt"), medians.toString());
    }
}
