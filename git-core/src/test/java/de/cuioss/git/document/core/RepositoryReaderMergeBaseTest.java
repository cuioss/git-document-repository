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

import static de.cuioss.git.document.core.InCoreMergerTest.annotatedTag;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;


import de.cuioss.git.document.testing.InMemory;
import de.cuioss.git.document.testing.MalformedObjects;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.eclipse.jgit.errors.CorruptObjectException;
import org.eclipse.jgit.lib.CommitBuilder;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.ObjectReader;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.lib.TreeFormatter;
import org.eclipse.jgit.revwalk.RevWalk;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/**
 * The merge base of two revisions (GDR-CORE-17) against the in-memory fixture of {@code git-testing}: the commit two
 * branches forked from, a commit with its descendant and with itself, two histories without a common commit, and the
 * criss-cross history with two merge bases, in which the newest commit time decides and, among equal commit times, the
 * lowest commit id, whatever the order of the arguments. Every history is built with explicit commit times, so the
 * order under test is the one the fixture states.
 */
@EnableGeneratorController
@DisplayName("RepositoryReader.mergeBase (GDR-CORE-17)")
class RepositoryReaderMergeBaseTest {

    private final RepositoryReader reader = new RepositoryReader();

    /** A commit time some years after the epoch, so that every later commit of a fixture has room. */
    private static int start() {
        return Generators.integers(1_000_000, Integer.MAX_VALUE / 2).next();
    }

    /** Writes a commit with one generated file and the given commit time, without moving any reference. */
    private static ObjectId commitAt(Repository repository, long seconds, ObjectId... parents) throws IOException {
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            var tree = new TreeFormatter();
            tree.append(TestCommits.name(), FileMode.REGULAR_FILE, inserter.insert(Constants.OBJ_BLOB,
                    Generators.letterStrings(1, 40).next().getBytes(StandardCharsets.UTF_8)));
            var when = new PersonIdent(TestCommits.name(), TestCommits.name() + "@example.invalid",
                    Instant.ofEpochSecond(seconds), ZoneOffset.UTC);
            var commit = new CommitBuilder();
            commit.setTreeId(inserter.insert(tree));
            commit.setParentIds(parents);
            commit.setAuthor(when);
            commit.setCommitter(when);
            commit.setMessage(Generators.letterStrings(3, 30).next());
            ObjectId id = inserter.insert(commit);
            inserter.flush();
            return id;
        }
    }

    /**
     * A criss-cross history: a root, two commits on it, and two merges of those two, each with the parents in the
     * other order. The two merges have both middle commits as merge bases.
     *
     * @param left  the commit time of the first middle commit
     * @param right the commit time of the second middle commit
     */
    private static CrissCross crissCross(Repository repository, long left, long right) throws IOException {
        long root = Math.min(left, right) - 10;
        long merges = Math.max(left, right) + 10;
        ObjectId base = commitAt(repository, root);
        ObjectId first = commitAt(repository, left, base);
        ObjectId second = commitAt(repository, right, base);
        return new CrissCross(first, second, commitAt(repository, merges, first, second),
                commitAt(repository, merges, second, first));
    }

    private record CrissCross(ObjectId first, ObjectId second, ObjectId oneMerge, ObjectId otherMerge) {
    }

    private static ObjectId lower(ObjectId one, ObjectId other) {
        return one.compareTo(other) < 0 ? one : other;
    }

    private static ObjectId higher(ObjectId one, ObjectId other) {
        return one.compareTo(other) < 0 ? other : one;
    }

    @Test
    @DisplayName("GDR-CORE-17: two branches that forked have the commit they forked from, in either order, by name or id")
    void fork(@InMemory Repository repository) throws Exception {
        int time = start();
        ObjectId root = commitAt(repository, time);
        ObjectId forkPoint = commitAt(repository, time + 10, root);
        ObjectId ours = commitAt(repository, time + 30, commitAt(repository, time + 20, forkPoint));
        ObjectId theirs = commitAt(repository, time + 25, forkPoint);
        var oursBranch = TestCommits.name();
        var theirsBranch = TestCommits.name();
        TestCommits.setRef(repository, GitIdentity.branchRef(oursBranch), ours);
        TestCommits.setRef(repository, GitIdentity.branchRef(theirsBranch), theirs);
        var expected = GitResult.ok(forkPoint.name());

        assertAll(
                () -> assertEquals(expected, reader.mergeBase(repository, oursBranch, theirsBranch),
                        "by the short names of the branches"),
                () -> assertEquals(expected, reader.mergeBase(repository, theirsBranch, oursBranch),
                        "with the arguments swapped"),
                () -> assertEquals(expected, reader.mergeBase(repository, GitIdentity.branchRef(oursBranch),
                        theirs.name()), "by a full reference name and a full commit id"));
    }

    @Test
    @DisplayName("GDR-CORE-17: a commit and its descendant have the commit, a commit and itself have itself, a tag is peeled")
    void ancestorAndSame(@InMemory Repository repository) throws Exception {
        int time = start();
        ObjectId ancestor = commitAt(repository, time);
        ObjectId descendant = commitAt(repository, time + 20, commitAt(repository, time + 10, ancestor));
        var tag = TestCommits.name();
        TestCommits.setRef(repository, Constants.R_TAGS + tag, annotatedTag(repository, descendant));

        assertAll(
                () -> assertEquals(GitResult.ok(ancestor.name()),
                        reader.mergeBase(repository, ancestor.name(), descendant.name()), "the ancestor first"),
                () -> assertEquals(GitResult.ok(ancestor.name()),
                        reader.mergeBase(repository, descendant.name(), ancestor.name()), "the descendant first"),
                () -> assertEquals(GitResult.ok(descendant.name()),
                        reader.mergeBase(repository, descendant.name(), descendant.name()), "a commit and itself"),
                () -> assertEquals(GitResult.ok(ancestor.name()),
                        reader.mergeBase(repository, tag, ancestor.name()), "an annotated tag is its commit"));
    }

    @Test
    @DisplayName("GDR-CORE-17: two histories without a common commit are NO_COMMON_ANCESTOR")
    void noCommonAncestor(@InMemory Repository repository) throws Exception {
        int time = start();
        ObjectId one = commitAt(repository, time + 10, commitAt(repository, time));
        ObjectId other = commitAt(repository, time + 5);
        var expected = GitResult.<String>of(GitOutcome.NO_COMMON_ANCESTOR, "revision, other: no common ancestor");

        assertAll(
                () -> assertEquals(expected, reader.mergeBase(repository, one.name(), other.name()),
                        "two unrelated histories"),
                () -> assertEquals(expected, reader.mergeBase(repository, other.name(), one.name()),
                        "with the arguments swapped"),
                () -> {
                    try (ObjectReader objects = repository.newObjectReader()) {
                        assertEquals(List.of(), RepositoryReader.mergeBases(objects, one, other),
                                "the walk finds no merge base");
                    }
                });
    }

    @Test
    @DisplayName("GDR-CORE-17: of two merge bases the one with the newest commit time is returned, whatever the order of the arguments")
    void newestOfSeveral(@InMemory Repository repository) throws Exception {
        int time = start();
        var older = crissCross(repository, time, time + 100);
        var newer = crissCross(repository, time + 100, time);

        assertAll(
                () -> assertEquals(GitResult.ok(older.second().name()),
                        reader.mergeBase(repository, older.oneMerge().name(), older.otherMerge().name()),
                        "the second middle commit is the newer one"),
                () -> assertEquals(GitResult.ok(older.second().name()),
                        reader.mergeBase(repository, older.otherMerge().name(), older.oneMerge().name()),
                        "with the arguments swapped"),
                () -> assertEquals(GitResult.ok(newer.first().name()),
                        reader.mergeBase(repository, newer.oneMerge().name(), newer.otherMerge().name()),
                        "the first middle commit is the newer one"),
                () -> assertEquals(GitResult.ok(newer.first().name()),
                        reader.mergeBase(repository, newer.otherMerge().name(), newer.oneMerge().name()),
                        "with the arguments swapped"));
    }

    @Test
    @DisplayName("GDR-CORE-17: commit times beyond 32 bits are compared in full")
    void commitTimesBeyond32Bits(@InMemory Repository repository) throws Exception {
        // JGit 8.0.0 RevCommit.getCommitTime holds the time in an int, in which the second of these is negative
        long last = Integer.MAX_VALUE;
        var older = crissCross(repository, last, last + 1);
        var newer = crissCross(repository, last + 1, last);

        assertAll(
                () -> assertEquals(GitResult.ok(older.second().name()),
                        reader.mergeBase(repository, older.oneMerge().name(), older.otherMerge().name()),
                        "the second middle commit is the newer one"),
                () -> assertEquals(GitResult.ok(older.second().name()),
                        reader.mergeBase(repository, older.otherMerge().name(), older.oneMerge().name()),
                        "with the arguments swapped"),
                () -> assertEquals(GitResult.ok(newer.first().name()),
                        reader.mergeBase(repository, newer.oneMerge().name(), newer.otherMerge().name()),
                        "the first middle commit is the newer one"),
                () -> assertEquals(GitResult.ok(newer.first().name()),
                        reader.mergeBase(repository, newer.otherMerge().name(), newer.oneMerge().name()),
                        "with the arguments swapped"));
    }

    @Test
    @DisplayName("GDR-CORE-17: of two merge bases of one commit time the one with the lowest id is returned, in either order and on every call")
    void lowestIdAmongEqualTimes(@InMemory Repository repository) throws Exception {
        int time = start();
        var history = crissCross(repository, time, time);
        ObjectId lowest = lower(history.first(), history.second());
        ObjectId highest = higher(history.first(), history.second());
        var expected = GitResult.ok(lowest.name());

        assertAll(
                () -> assertEquals(expected,
                        reader.mergeBase(repository, history.oneMerge().name(), history.otherMerge().name()),
                        "the lowest id"),
                () -> assertEquals(expected,
                        reader.mergeBase(repository, history.otherMerge().name(), history.oneMerge().name()),
                        "with the arguments swapped"),
                () -> assertEquals(expected,
                        reader.mergeBase(repository, history.oneMerge().name(), history.otherMerge().name()),
                        "on a repeated call"),
                () -> {
                    try (ObjectReader objects = repository.newObjectReader()) {
                        assertAll(
                                () -> assertEquals(List.of(lowest, highest), RepositoryReader.mergeBases(objects,
                                        history.oneMerge(), history.otherMerge()), "every merge base, in the order"),
                                () -> assertEquals(List.of(lowest, highest), RepositoryReader.mergeBases(objects,
                                        history.otherMerge(), history.oneMerge()), "the same order when swapped"));
                    }
                });
    }

    @Test
    @DisplayName("GDR-CORE-17: every merge base is listed newest commit time first")
    void orderOfSeveral(@InMemory Repository repository) throws Exception {
        int time = start();
        var history = crissCross(repository, time, time + 100);

        try (ObjectReader objects = repository.newObjectReader()) {
            assertAll(
                    () -> assertEquals(List.of(history.second(), history.first()),
                            RepositoryReader.mergeBases(objects, history.oneMerge(), history.otherMerge()),
                            "the newer merge base first"),
                    () -> assertEquals(List.of(history.second(), history.first()),
                            RepositoryReader.mergeBases(objects, history.otherMerge(), history.oneMerge()),
                            "the same order when swapped"));
        }
    }

    /**
     * A history in which an older commit has a later commit time than its successors: {@code older}, two commits on it,
     * then {@code best}; two side commits on {@code older}, each merged with {@code best}. The two merges have
     * {@code best} as their one merge base, and both also reach {@code older} around it. JGit 8.0.0
     * {@code MergeBaseGenerator} takes commits by commit time and so visits {@code older} before the commits between it
     * and {@code best} carry the mark of an ancestor of a merge base.
     */
    private static OutOfOrder outOfOrder(Repository repository, long time) throws IOException {
        ObjectId older = commitAt(repository, time + 1000);
        ObjectId best = commitAt(repository, time + 30,
                commitAt(repository, time + 20, commitAt(repository, time + 10, older)));
        ObjectId one = commitAt(repository, time + 50, commitAt(repository, time + 40, older), best);
        ObjectId other = commitAt(repository, time + 51, commitAt(repository, time + 41, older), best);
        return new OutOfOrder(older, best, one, other);
    }

    private record OutOfOrder(ObjectId older, ObjectId best, ObjectId oneMerge, ObjectId otherMerge) {
    }

    @Test
    @DisplayName("GDR-CORE-17: an ancestor of the merge base with a later commit time is no merge base, in either order")
    void ancestorWithLaterCommitTime(@InMemory Repository repository) throws Exception {
        var history = outOfOrder(repository, start());
        var one = history.oneMerge();
        var other = history.otherMerge();

        try (ObjectReader objects = repository.newObjectReader()) {
            assertAll(
                    () -> {
                        try (RevWalk walk = RepositoryReader.walk(objects)) {
                            var older = walk.parseCommit(history.older());
                            var best = walk.parseCommit(history.best());
                            assertAll(
                                    () -> assertTrue(RepositoryReader.isMergedInto(walk, older, best),
                                            "the commit of the later time is an ancestor of the merge base"),
                                    () -> assertFalse(RepositoryReader.isMergedInto(walk, best, older),
                                            "and the merge base none of it"));
                        }
                    },
                    () -> assertEquals(List.of(history.best()), RepositoryReader.mergeBases(objects, one, other),
                            "the best merge base alone"),
                    () -> assertEquals(List.of(history.best()), RepositoryReader.mergeBases(objects, other, one),
                            "the best merge base alone, with the arguments swapped"),
                    () -> assertEquals(GitResult.ok(history.best().name()),
                            reader.mergeBase(repository, one.name(), other.name()), "the merge base"),
                    () -> assertEquals(GitResult.ok(history.best().name()),
                            reader.mergeBase(repository, other.name(), one.name()),
                            "the merge base, with the arguments swapped"));
        }
    }

    @Test
    @DisplayName("GDR-CORE-6: two commits whose merge base has an ancestor of a later commit time merge, in either order")
    void mergesAcrossAnAncestorWithLaterCommitTime(@InMemory Repository repository) throws Exception {
        var history = outOfOrder(repository, start());
        var merger = new InCoreMerger();

        assertAll(
                () -> assertInstanceOf(MergeResult.Merged.class,
                        merger.merge(repository, history.oneMerge().name(), history.otherMerge().name()),
                        "one merge base, so the merge is made"),
                () -> assertInstanceOf(MergeResult.Merged.class,
                        merger.merge(repository, history.otherMerge().name(), history.oneMerge().name()),
                        "with the arguments swapped"));
    }

    @Test
    @DisplayName("GDR-CORE-11: a revision that names nothing, is ambiguous or abbreviated is refused with its field")
    void refusedRevisions(@InMemory Repository repository) throws Exception {
        ObjectId commit = commitAt(repository, start());
        var ambiguous = TestCommits.name();
        TestCommits.setRef(repository, GitIdentity.branchRef(ambiguous), commit);
        TestCommits.setRef(repository, Constants.R_TAGS + ambiguous, commit);
        var unknown = TestCommits.name();

        var ambiguity = reader.mergeBase(repository, commit.name(), ambiguous);
        assertAll(
                () -> assertEquals(GitResult.of(GitOutcome.NOT_FOUND, "revision: not found"),
                        reader.mergeBase(repository, unknown, commit.name()), "an unknown first revision"),
                () -> assertEquals(GitResult.of(GitOutcome.NOT_FOUND, "other: not found"),
                        reader.mergeBase(repository, commit.name(), unknown), "an unknown second revision"),
                () -> assertEquals(GitResult.of(GitOutcome.NOT_FOUND, "other: abbreviated commit id"),
                        reader.mergeBase(repository, commit.name(), commit.abbreviate(12).name()),
                        "an abbreviated id"),
                () -> assertEquals(GitOutcome.AMBIGUOUS, ambiguity.outcome(), "an ambiguous second revision"),
                () -> assertTrue(Objects.requireNonNull(ambiguity.detail()).startsWith("other names "),
                        "the detail names the field of the ambiguous revision"));
    }

    @Test
    @DisplayName("GDR-CORE-17: a commit JGit cannot parse, as a revision or on the way to the merge base, is FAILED as CorruptObjectException")
    void malformedCommits(@InMemory Repository repository) throws Exception {
        int time = start();
        ObjectId good = commitAt(repository, time);
        ObjectId invalidTree = MalformedObjects.invalidTreeIdCommit(repository);
        ObjectId tree = InCoreWriterTest.parse(repository, good.name()).getTree();
        ObjectId onTheWay = commitAt(repository, time + 10, MalformedObjects.invalidParentIdCommit(repository, tree));
        var failed = GitResult.<String>of(GitOutcome.FAILED, "CorruptObjectException");

        assertAll(
                () -> assertEquals(failed, reader.mergeBase(repository, good.name(), invalidTree.name()),
                        "the second revision cannot be parsed"),
                () -> assertEquals(failed, reader.mergeBase(repository, invalidTree.name(), good.name()),
                        "the first revision cannot be parsed"),
                () -> assertEquals(failed, reader.mergeBase(repository, good.name(), onTheWay.name()),
                        "a parent of the second revision cannot be parsed"),
                () -> {
                    try (ObjectReader objects = repository.newObjectReader()) {
                        assertThrows(CorruptObjectException.class,
                                () -> RepositoryReader.mergeBases(objects, good, onTheWay),
                                "the walk converts the parse failure");
                    }
                });
    }

    @Test
    @DisplayName("null arguments are refused")
    void nullArguments(@InMemory Repository repository) throws Exception {
        ObjectId commit = commitAt(repository, start());
        String name = commit.name();

        try (ObjectReader objects = repository.newObjectReader()) {
            assertAll(Stream.<Executable>of(
                    () -> reader.mergeBase(nullValue(), name, name),
                    () -> reader.mergeBase(repository, nullValue(), name),
                    () -> reader.mergeBase(repository, name, nullValue()),
                    () -> RepositoryReader.mergeBases(objects, nullValue(), commit),
                    () -> RepositoryReader.mergeBases(objects, commit, nullValue()))
                    .<Executable>map(call -> () -> assertThrows(NullPointerException.class, call,
                            "null is rejected")));
        }
    }

    /** Passes {@code null} where the signature forbids it, to exercise the null checks. */
    @SuppressWarnings("unchecked")
    private static <T> T nullValue() {
        return (T) null;
    }
}
