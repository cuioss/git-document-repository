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
package de.cuioss.git.document.core;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;


import de.cuioss.git.document.testing.InMemory;
import de.cuioss.git.document.testing.MalformedObjects;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.eclipse.jgit.errors.CorruptObjectException;
import org.eclipse.jgit.errors.MissingObjectException;
import org.eclipse.jgit.lib.AnyObjectId;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.ObjectLoader;
import org.eclipse.jgit.lib.ObjectReader;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.lib.TreeFormatter;
import org.eclipse.jgit.treewalk.TreeWalk;
import org.eclipse.jgit.treewalk.filter.PathFilterGroup;
import org.eclipse.jgit.treewalk.filter.PathSuffixFilter;
import org.eclipse.jgit.treewalk.filter.TreeFilter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * The bound of a tree (GDR-CORE-9): what a tree that contains itself many times, or lies too deep, ends as in the
 * reads, the writer and the merger.
 */
@EnableGeneratorController
@DisplayName("TreeBound (GDR-CORE-9)")
class TreeBoundTest {

    /** The names in each tree of a repeating tree. */
    private static final int FANOUT = 10;

    /** Levels that give more than a million entries with {@link #FANOUT}. */
    private static final int TOO_MANY = 6;

    /** The detail of a tree above the bound. */
    private static final String TOO_LARGE = "TreeTooLargeException";

    private final RepositoryReader reader = new RepositoryReader();

    private static ObjectId repeating(Repository repository, int fanout, int levels, ObjectId... parents)
            throws IOException {
        return MalformedObjects.commit(repository, MalformedObjects.repeatingTree(repository, fanout, levels),
                TestCommits.name(), parents);
    }

    private static ObjectId emptyRoot(Repository repository) throws IOException {
        return MalformedObjects.commit(repository, MalformedObjects.emptyTree(repository), TestCommits.name());
    }

    @Test
    @DisplayName("GDR-CORE-9: a snapshot and a comparison of a tree above the bound fail and name the exception")
    void reads(@InMemory Repository repository) throws Exception {
        var root = emptyRoot(repository);
        var above = repeating(repository, FANOUT, TOO_MANY, root);

        var snapshot = reader.snapshot(repository, above.name());
        var changes = reader.changes(repository, root.name(), above.name());

        assertAll(
                () -> assertEquals(GitOutcome.FAILED, snapshot.outcome(), "the snapshot"),
                () -> assertEquals(TOO_LARGE, snapshot.detail(), "the snapshot names the exception"),
                () -> assertEquals(GitOutcome.FAILED, changes.outcome(), "the comparison"),
                () -> assertEquals(TOO_LARGE, changes.detail(), "the comparison names the exception"));
    }

    @Test
    @DisplayName("GDR-CORE-9: the history of a path beside a directory above the bound is read, since it does not enter it")
    void historyOfAPath(@InMemory Repository repository) throws Exception {
        var root = emptyRoot(repository);
        var above = MalformedObjects.commit(repository,
                directory(repository, MalformedObjects.repeatingTree(repository, FANOUT, TOO_MANY)),
                TestCommits.name(), root);

        var history = reader.history(repository, above.name(), "no-such-name", 1);

        assertEquals(GitResult.ok(List.of()), history, "no commit changed the path");
    }

    @Test
    @DisplayName("GDR-CORE-9: a file on the 64th level is read, one on the 65th is above the bound")
    void levels(@InMemory Repository repository) throws Exception {
        var within = reader.snapshot(repository, repeating(repository, 1, 64).name());
        var above = reader.snapshot(repository, repeating(repository, 1, 65).name());

        assertAll(
                () -> assertTrue(within.isOk(), () -> "the 64th level is read: " + within.detail()),
                () -> assertEquals(1, Objects.requireNonNull(within.value()).files().size(), "its one file"),
                () -> assertEquals(GitOutcome.FAILED, above.outcome(), "the 65th level"),
                () -> assertEquals(TOO_LARGE, above.detail(), "names the exception"));
    }

    @Test
    @DisplayName("GDR-CORE-4: a commit is not written onto a tree above the bound")
    void writer(@InMemory Repository repository) throws Exception {
        var parent = repeating(repository, FANOUT, TOO_MANY);

        var written = new InCoreWriter().write(repository, List.of(parent.name()), InCoreWriterTest.metadata(),
                List.of(InCoreWriterTest.put(TestCommits.name(), InCoreWriterTest.content())));

        assertAll(
                () -> assertEquals(GitOutcome.FAILED, written.outcome(), "nothing is written"),
                () -> assertEquals(TOO_LARGE, written.detail(), "the detail names the exception"));
    }

    @Test
    @DisplayName("GDR-CORE-4: a commit whose own tree would pass the bound is not written, one that stays within it is")
    void writtenTree(@InMemory Repository repository) throws Exception {
        var writer = new InCoreWriter();
        var full = MalformedObjects.commit(repository, flat(repository, TreeBound.MAX_ENTRIES), TestCommits.name());
        var name = TestCommits.name();
        var added = InCoreWriterTest.put(name, InCoreWriterTest.content());
        var removed = new GitTreeEdit.Delete(firstFile(repository, full));
        var tooDeep = InCoreWriterTest.put("d/".repeat(TreeBound.MAX_LEVELS) + name, InCoreWriterTest.content());

        var above = writer.write(repository, List.of(full.name()), InCoreWriterTest.metadata(), List.of(added));
        var replaced = writer.write(repository, List.of(full.name()), InCoreWriterTest.metadata(),
                List.of(added, removed));
        var deep = writer.write(repository, List.of(), InCoreWriterTest.metadata(), List.of(tooDeep));

        assertAll(
                () -> assertEquals(GitResult.of(GitOutcome.FAILED, TOO_LARGE), above, "one entry more is not written"),
                () -> assertTrue(replaced.isOk(), () -> "one for another is written: " + replaced.detail()),
                () -> assertEquals(GitResult.of(GitOutcome.FAILED, TOO_LARGE), deep, "nor is a file on the 65th level"));
    }

    private String firstFile(Repository repository, ObjectId commit) {
        return Objects.requireNonNull(reader.snapshot(repository, commit.name()).value()).files().getFirst().path();
    }

    @Test
    @DisplayName("GDR-CORE-6: a merge of two trees within the bound whose merged tree is above it is a failure that names the exception")
    void mergedTree(@InMemory Repository repository) throws Exception {
        var root = emptyRoot(repository);
        var half = MalformedObjects.repeatingTree(repository, FANOUT, 5);
        var ours = MalformedObjects.commit(repository, named(repository, "a", half), TestCommits.name(), root);
        var theirs = MalformedObjects.commit(repository, named(repository, "b", half), TestCommits.name(), root);

        var merged = new InCoreMerger().merge(repository, ours.name(), theirs.name());

        assertEquals(new MergeResult.NotMerged(GitOutcome.FAILED, TOO_LARGE), merged, "222,222 entries together");
    }

    /** Writes a tree that holds one directory of the name. */
    private static ObjectId named(Repository repository, String name, ObjectId directory) throws IOException {
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            var tree = new TreeFormatter();
            tree.append(name, FileMode.TREE, directory);
            var id = inserter.insert(tree);
            inserter.flush();
            return id;
        }
    }

    @Test
    @DisplayName("GDR-CORE-6: a merge of trees above the bound is a failure that names the exception")
    void merger(@InMemory Repository repository) throws Exception {
        var root = emptyRoot(repository);
        var ours = repeating(repository, FANOUT, TOO_MANY, root);
        var theirs = repeating(repository, FANOUT - 1, TOO_MANY + 1, root);

        var merged = new InCoreMerger().merge(repository, ours.name(), theirs.name());

        assertEquals(new MergeResult.NotMerged(GitOutcome.FAILED, TOO_LARGE), merged, "no merge and no path");
    }

    @Test
    @DisplayName("GDR-CORE-9: a tree of exactly the bound is read, one entry more is above it, by the walk and by the measure")
    void exactBound(@InMemory Repository repository) throws Exception {
        var within = flat(repository, TreeBound.MAX_ENTRIES);
        var above = flat(repository, TreeBound.MAX_ENTRIES + 1);
        var bound = new TreeBound();

        try (var objects = repository.newObjectReader()) {
            assertAll(
                    () -> assertEquals(TreeBound.MAX_ENTRIES, visited(objects, within), "the walk visits every entry"),
                    () -> assertThrows(TreeTooLargeException.class, () -> visited(objects, above), "the walk ends"),
                    () -> assertFalse(bound.exceededBy(objects, within), "the measure of the bound"),
                    () -> assertTrue(bound.exceededBy(objects, above), "the measure of one entry more"),
                    () -> assertDoesNotThrow(() -> bound.require(objects, within), "the bound is not refused"),
                    () -> assertThrows(TreeTooLargeException.class, () -> bound.require(objects, above), "refused"));
        }
    }

    @Test
    @DisplayName("GDR-CORE-9: the measure reads each tree object once, however often the tree contains it, and remembers it")
    void measureReadsEachTreeOnce(@InMemory Repository repository) throws Exception {
        var tree = MalformedObjects.repeatingTree(repository, FANOUT, 5);
        var above = MalformedObjects.repeatingTree(repository, 99, TreeBound.MAX_LEVELS);
        var bound = new TreeBound();

        try (var counting = new CountingReader(repository.newObjectReader())) {
            var first = bound.exceededBy(counting, tree);
            int opened = counting.opened;
            var second = bound.exceededBy(counting, tree);
            int again = counting.opened - opened;
            var large = bound.exceededBy(counting, above);

            assertAll(
                    () -> assertFalse(first, "111,110 entries are within the bound"),
                    () -> assertEquals(5, opened, "five tree objects"),
                    () -> assertFalse(second, "the same answer"),
                    () -> assertEquals(0, again, "from the remembered size"),
                    () -> assertTrue(large, "99^64 entries are above the bound"),
                    () -> assertEquals(5 + TreeBound.MAX_LEVELS, counting.opened, "one read for each tree object"));
        }
    }

    @Test
    @DisplayName("GDR-CORE-9: a remembered subtree still counts with the levels above it")
    void rememberedSubtree(@InMemory Repository repository) throws Exception {
        var deep = MalformedObjects.repeatingTree(repository, 1, TreeBound.MAX_LEVELS);
        var bound = new TreeBound();

        try (var objects = repository.newObjectReader()) {
            assertAll(
                    () -> assertFalse(bound.exceededBy(objects, deep), "64 levels"),
                    () -> assertTrue(bound.exceededBy(objects, directory(repository, deep)), "one level above them"),
                    () -> assertFalse(bound.exceededBy(objects, directory(repository,
                            MalformedObjects.emptyTree(repository))), "an empty directory holds no entry"));
        }
    }

    @Test
    @DisplayName("GDR-CORE-9: a walk counts what its filter leaves out, takes the bound for each of its trees, and a path is found before the bound")
    void filteredWalk(@InMemory Repository repository) throws Exception {
        var above = MalformedObjects.repeatingTree(repository, FANOUT, TOO_MANY);
        var one = flat(repository, TreeBound.MAX_ENTRIES);
        var other = MalformedObjects.repeatingTree(repository, FANOUT, 5);

        try (var objects = repository.newObjectReader(); var left = RepositoryReader.treeWalk(objects);
             var both = RepositoryReader.treeWalk(repository)) {
            left.addTree(above);
            left.setRecursive(true);
            left.setFilter(PathSuffixFilter.create(TestCommits.name()));
            both.addTree(one);
            both.addTree(other);
            both.setRecursive(true);
            both.setFilter(TreeFilter.ANY_DIFF);
            int entries = 0;
            while (both.next()) {
                entries++;
            }
            int seen = entries;

            assertAll(
                    () -> assertThrows(TreeTooLargeException.class, left::next, "every entry is left out and counted"),
                    () -> assertEquals(TreeBound.MAX_ENTRIES + 100_000, seen, "the files of both trees"),
                    () -> assertTrue(RepositoryReader.findObjectId(objects, "r00/r00/r00/r00/r00/r00", above).isPresent(),
                            "a path is looked up in a tree above the bound"));
        }
    }

    @Test
    @DisplayName("GDR-CORE-9: a comparison counts each tree for itself, and another filter does not start the count again")
    void countPerTree(@InMemory Repository repository) throws Exception {
        var root = emptyRoot(repository);
        var tree = flat(repository, TreeBound.MAX_ENTRIES + 1);
        var above = MalformedObjects.commit(repository, tree, TestCommits.name(), root);

        var changes = reader.changes(repository, root.name(), above.name());

        try (var objects = repository.newObjectReader(); var walk = RepositoryReader.treeWalk(objects)) {
            walk.addTree(tree);
            for (int entry = 0; entry < TreeBound.MAX_ENTRIES; entry++) {
                assertTrue(walk.next(), "within the bound");
            }
            walk.setFilter(TreeFilter.ALL);

            assertAll(
                    () -> assertEquals(GitOutcome.FAILED, changes.outcome(), "compared with an empty tree"),
                    () -> assertEquals(TOO_LARGE, changes.detail(), "names the exception"),
                    () -> assertThrows(TreeTooLargeException.class, walk::next, "one entry more, with the new filter"));
        }
    }

    @Test
    @DisplayName("GDR-CORE-9: an entry whose stored mode is 0, as an absent one reads, counts as well")
    void storedModeOfZero(@InMemory Repository repository) throws Exception {
        var tree = flat(repository, TreeBound.MAX_ENTRIES + 1, FileMode.MISSING);
        var commit = MalformedObjects.commit(repository, tree, TestCommits.name());

        var snapshot = reader.snapshot(repository, commit.name());

        assertAll(
                () -> assertEquals(GitOutcome.FAILED, snapshot.outcome(), "above the bound"),
                () -> assertEquals(TOO_LARGE, snapshot.detail(), "names the exception"));
    }

    /** The settings of a walk that decide which entries it gives. */
    enum Walked {
        FLAT, RECURSIVE, POST_ORDER, CHANGED_ONLY, ONE_PATH, WITHOUT_FILTER;

        void set(TreeWalk walk) {
            walk.setRecursive(this != FLAT);
            walk.setPostOrderTraversal(this == POST_ORDER);
            switch (this) {
                case CHANGED_ONLY -> walk.setFilter(TreeFilter.ANY_DIFF);
                // ends the walk with a StopWalkException behind the path
                case ONE_PATH -> walk.setFilter(PathFilterGroup.createFromStrings("r01/r01"));
                case WITHOUT_FILTER -> walk.setFilter(null);
                default -> {
                    // the filter a walk starts with
                }
            }
        }
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Walked.class)
    @DisplayName("GDR-CORE-9: within the bound the walk gives the entries of JGit's walk, in its order")
    void givesTheEntriesOfJGit(Walked walked, @InMemory Repository repository) throws Exception {
        var trees = List.of(MalformedObjects.repeatingTree(repository, 3, 3),
                MalformedObjects.repeatingTree(repository, 4, 2));

        try (var expected = new TreeWalk(repository); var bounded = RepositoryReader.treeWalk(repository)) {
            var ofJGit = entries(expected, walked, trees);

            assertAll(
                    () -> assertFalse(ofJGit.isEmpty(), "JGit gives entries"),
                    () -> assertEquals(ofJGit, entries(bounded, walked, trees), "the same entries"),
                    () -> assertEquals(expected.isRecursive(), bounded.isRecursive(), "the recursion as set"),
                    () -> assertEquals(expected.getFilter().toString(), bounded.getFilter().toString(),
                            "the filter as set"));
        }
    }

    /** What a walk over the trees gives: the path, the level and the modes of each entry. */
    private static List<String> entries(TreeWalk walk, Walked walked, List<ObjectId> trees) throws IOException {
        walked.set(walk);
        for (var tree : trees) {
            walk.addTree(tree);
        }
        List<String> entries = new ArrayList<>();
        while (walk.next()) {
            entries.add(walk.getPathString() + " " + walk.getDepth() + " " + walk.getRawMode(0) + " "
                    + walk.getRawMode(1) + " " + walk.isPostChildren());
        }
        return entries;
    }

    @Test
    @DisplayName("GDR-CORE-9: a malformed tree and a missing one end the measure as they end a read")
    void unreadable(@InMemory Repository repository) throws Exception {
        var truncated = MalformedObjects.truncatedDirectoryTree(repository, TestCommits.name(), TestCommits.name(),
                MalformedObjects.TreeCut.IN_NAME);
        var bound = new TreeBound();

        try (var objects = repository.newObjectReader()) {
            var missing = ObjectId.fromString("1".repeat(40));
            assertAll(
                    () -> assertThrows(CorruptObjectException.class, () -> bound.exceededBy(objects, truncated),
                            "a tree that ends inside an entry"),
                    () -> assertThrows(MissingObjectException.class, () -> bound.exceededBy(objects, missing),
                            "a missing tree"));
        }
    }

    /** Writes a tree of the given number of files in its root. */
    private static ObjectId flat(Repository repository, int files) throws IOException {
        return flat(repository, files, FileMode.REGULAR_FILE);
    }

    private static ObjectId flat(Repository repository, int files, FileMode mode) throws IOException {
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            var blob = inserter.insert(Constants.OBJ_BLOB, new byte[0]);
            var tree = new TreeFormatter(files * 40);
            for (int file = 0; file < files; file++) {
                tree.append("f" + (1_000_000 + file), mode, blob);
            }
            var id = inserter.insert(tree);
            inserter.flush();
            return id;
        }
    }

    /** Writes a tree of one directory. */
    private static ObjectId directory(Repository repository, ObjectId content) throws IOException {
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            var tree = new TreeFormatter();
            tree.append(TestCommits.name(), FileMode.TREE, content);
            var id = inserter.insert(tree);
            inserter.flush();
            return id;
        }
    }

    /** The entries that are no directory, by a recursive walk. */
    private static int visited(ObjectReader reader, ObjectId tree) throws IOException {
        int entries = 0;
        try (var walk = RepositoryReader.treeWalk(reader)) {
            walk.addTree(tree);
            walk.setRecursive(true);
            while (walk.next()) {
                entries++;
            }
        }
        return entries;
    }

    /** Counts the objects a reader opens. */
    private static final class CountingReader extends ObjectReader.Filter {

        private final ObjectReader reader;
        private int opened;

        CountingReader(ObjectReader reader) {
            this.reader = reader;
        }

        @Override
        protected ObjectReader delegate() {
            return reader;
        }

        @Override
        public ObjectLoader open(AnyObjectId id, int typeHint) throws IOException {
            opened++;
            return reader.open(id, typeHint);
        }
    }
}
