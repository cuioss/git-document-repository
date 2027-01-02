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
import static de.cuioss.git.document.core.InCoreMergerTest.commit;
import static de.cuioss.git.document.core.InCoreMergerTest.executable;
import static de.cuioss.git.document.core.InCoreMergerTest.file;
import static de.cuioss.git.document.core.InCoreMergerTest.nestedPath;
import static de.cuioss.git.document.core.InCoreMergerTest.with;
import static de.cuioss.git.document.core.InCoreWriterTest.blobId;
import static de.cuioss.git.document.core.InCoreWriterTest.content;
import static de.cuioss.git.document.core.InCoreWriterTest.parse;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.OptionalLong;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;


import de.cuioss.git.document.core.InCoreMergerTest.Entry;
import de.cuioss.git.document.core.RepositoryOperations.GitCommitInfo;
import de.cuioss.git.document.core.RepositoryReader.ChangeType;
import de.cuioss.git.document.core.RepositoryReader.FileKind;
import de.cuioss.git.document.core.RepositoryReader.PathChange;
import de.cuioss.git.document.core.RepositoryReader.SnapshotFile;
import de.cuioss.git.document.testing.InMemory;
import de.cuioss.git.document.testing.LocalRepository;
import de.cuioss.git.document.testing.MalformedObjects;
import de.cuioss.git.document.testing.MalformedObjects.TreeCut;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.eclipse.jgit.errors.CorruptObjectException;
import org.eclipse.jgit.errors.IncorrectObjectTypeException;
import org.eclipse.jgit.errors.InvalidObjectIdException;
import org.eclipse.jgit.errors.LargeObjectException;
import org.eclipse.jgit.errors.MissingObjectException;
import org.eclipse.jgit.internal.storage.dfs.InMemoryRepository;
import org.eclipse.jgit.lib.AnyObjectId;
import org.eclipse.jgit.lib.CommitBuilder;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.ObjectLoader;
import org.eclipse.jgit.lib.ObjectReader;
import org.eclipse.jgit.lib.ObjectStream;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.lib.TreeFormatter;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Reading without a working tree (GDR-CORE-9) against the in-memory fixture of {@code git-testing}: the snapshot of a
 * branch, a lightweight and an annotated tag and a full commit id, the refusal of an ambiguous, abbreviated or unknown
 * revision; the history of a path newest first, empty for a path never changed, bounded by {@code maxCount} without
 * reading ahead, with a merge that differs from one parent kept and one that equals every parent left out, and an I/O
 * failure of the walk and a malformed commit or tree in it as {@link GitOutcome#FAILED}; the
 * paths added, modified in content or mode and deleted between two commits, nested paths, identical trees and ids that
 * are no commit. The malformed commits and trees of {@link MalformedObjects} of {@code git-testing} are the one set of
 * malformed-object tests of the module: {@code snapshot}, {@code history} and {@code changes} return them as
 * {@code FAILED} with the detail {@code CorruptObjectException}, and each static member of the one reader converts them
 * into a {@link CorruptObjectException} whose cause is the JGit exception.
 */
@EnableGeneratorController
@DisplayName("RepositoryReader (GDR-CORE-9)")
class RepositoryReaderTest {

    private final RepositoryReader reader = new RepositoryReader();

    static SnapshotFile snapshotFile(String path, Entry entry) {
        FileKind kind;
        if (FileMode.EXECUTABLE_FILE.equals(entry.mode())) {
            kind = FileKind.EXECUTABLE;
        } else if (FileMode.SYMLINK.equals(entry.mode())) {
            kind = FileKind.SYMLINK;
        } else {
            kind = FileMode.GITLINK.equals(entry.mode()) ? FileKind.GITLINK : FileKind.REGULAR;
        }
        return new SnapshotFile(path, kind, blobId(entry.content()).name());
    }

    /** The entries of a fixture tree as the snapshot reports them, each with its kind, in path order. */
    static List<SnapshotFile> expectedFiles(Map<String, Entry> files) {
        return new TreeMap<>(files).entrySet().stream()
                .map(file -> snapshotFile(file.getKey(), file.getValue()))
                .toList();
    }

    private static Map<String, ChangeType> byPath(List<PathChange> changes) {
        return changes.stream().collect(Collectors.toMap(PathChange::path, PathChange::type));
    }

    @Nested
    @DisplayName("snapshot")
    class Snapshot {

        @Test
        @DisplayName("GDR-CORE-9: a branch by its short and full name yields the commit, its tree and every entry with its kind")
        void branch(@InMemory Repository repository) throws Exception {
            var files = Map.of(TestCommits.name(), file(), nestedPath(), executable(content()),
                    TestCommits.name(), new Entry(FileMode.SYMLINK, TestCommits.name()));
            var commit = commit(repository, files);
            var branch = TestCommits.name();
            TestCommits.setRef(repository, GitIdentity.branchRef(branch), commit);

            var byShortName = reader.snapshot(repository, branch);
            var byFullName = reader.snapshot(repository, GitIdentity.branchRef(branch));

            var snapshot = Objects.requireNonNull(byShortName.value(), "the snapshot is read");
            assertAll(
                    () -> assertEquals(GitOutcome.OK, byShortName.outcome(), "the branch is read"),
                    () -> assertEquals(commit.name(), snapshot.commitId(), "the commit is the branch's"),
                    () -> assertEquals(parse(repository, commit.name()).getTree().name(), snapshot.treeId(),
                            "the tree is the commit's"),
                    () -> assertEquals(expectedFiles(files), snapshot.files(),
                            "every regular and executable file and the symbolic link, each with its kind"),
                    () -> assertEquals(byShortName, byFullName, "the full name reads the same snapshot"));
        }

        @Test
        @DisplayName("GDR-CORE-9: a lightweight and an annotated tag are read as the tagged commit")
        void tags(@InMemory Repository repository) throws Exception {
            var files = Map.of(TestCommits.name(), file());
            var commit = commit(repository, files);
            var lightweight = TestCommits.name();
            var annotated = TestCommits.name();
            TestCommits.setRef(repository, Constants.R_TAGS + lightweight, commit);
            TestCommits.setRef(repository, Constants.R_TAGS + annotated, annotatedTag(repository, commit));

            assertAll(Stream.of(lightweight, annotated).<Executable>map(tag -> () -> {
                var result = reader.snapshot(repository, tag);
                var snapshot = Objects.requireNonNull(result.value(), "the tag is read");
                assertAll(
                        () -> assertEquals(commit.name(), snapshot.commitId(), "the tag is peeled to the commit"),
                        () -> assertEquals(expectedFiles(files), snapshot.files(), "the commit's files"));
            }));
        }

        @Test
        @DisplayName("GDR-CORE-9: a full commit id is read as itself")
        void fullCommitId(@InMemory Repository repository) throws Exception {
            var files = Map.of(TestCommits.name(), file(), TestCommits.name(), file());
            var commit = commit(repository, files);

            var result = reader.snapshot(repository, commit.name());

            var snapshot = Objects.requireNonNull(result.value(), "the commit is read");
            assertAll(
                    () -> assertEquals(commit.name(), snapshot.commitId(), "the commit is the one named"),
                    () -> assertEquals(expectedFiles(files), snapshot.files(), "the commit's files"));
        }

        @Test
        @DisplayName("GDR-CORE-11: an ambiguous, abbreviated, unknown or expression revision is refused")
        void refusedRevisions(@InMemory Repository repository) throws Exception {
            var commit = commit(repository, Map.of(TestCommits.name(), file()));
            var ambiguous = TestCommits.name();
            TestCommits.setRef(repository, GitIdentity.branchRef(ambiguous), commit);
            TestCommits.setRef(repository, Constants.R_TAGS + ambiguous, commit);
            var branch = TestCommits.name();
            TestCommits.setRef(repository, GitIdentity.branchRef(branch), commit);

            var ambiguity = reader.snapshot(repository, ambiguous);
            assertAll(
                    () -> assertEquals(GitOutcome.AMBIGUOUS, ambiguity.outcome(), "an ambiguous revision"),
                    () -> assertTrue(Objects.requireNonNull(ambiguity.detail()).startsWith("revision names "),
                            "the detail names the field and the candidates"),
                    () -> assertEquals(GitResult.of(GitOutcome.NOT_FOUND, "revision: abbreviated commit id"),
                            reader.snapshot(repository, commit.abbreviate(12).name()), "an abbreviated id"),
                    () -> assertEquals(GitResult.of(GitOutcome.NOT_FOUND, "revision: not found"),
                            reader.snapshot(repository, TestCommits.name()), "an unknown reference"),
                    () -> assertEquals(GitResult.of(GitOutcome.NOT_FOUND, "revision: not found"),
                            reader.snapshot(repository, ObjectId.zeroId().name()), "an unknown commit id"),
                    () -> assertEquals(GitResult.of(GitOutcome.NOT_FOUND, "revision: not found"),
                            reader.snapshot(repository, branch + "~1"), "a revision expression"));
        }

        @Test
        @DisplayName("GDR-CORE-11: the full id of an annotated tag is a pin that reaches another commit")
        void pinMismatch(@InMemory Repository repository) throws Exception {
            var commit = commit(repository, Map.of(TestCommits.name(), file()));
            var tag = annotatedTag(repository, commit);

            var result = reader.snapshot(repository, tag.name());

            assertEquals(GitResult.of(GitOutcome.IDENTITY_MISMATCH, "the pin " + tag.name() + " reached "
                    + commit.name()), result, "the pin does not hold");
        }
    }

    @Nested
    @DisplayName("history")
    class History {

        private final InCoreWriter writer = new InCoreWriter();

        /** Generates an identity at the given time. */
        private static PersonIdent person(Instant when) {
            return new PersonIdent(TestCommits.name(), TestCommits.name() + "@example.invalid", when, ZoneOffset.UTC);
        }

        /**
         * Writes four commits in a line; the first and the third change the path, the others another file. Each commit
         * is one hour after its parent, so newest first is well defined.
         *
         * @return the ids of the commits, oldest first
         */
        private List<String> fourCommits(Repository repository, String path, String other) {
            List<List<GitTreeEdit>> edits = List.of(
                    List.of(InCoreWriterTest.put(path, content()), InCoreWriterTest.put(other, content())),
                    List.of(InCoreWriterTest.put(other, content())),
                    List.of(InCoreWriterTest.put(path, content())),
                    List.of(InCoreWriterTest.put(other, content())));
            var start = Instant.ofEpochSecond(Generators.integers(0, Integer.MAX_VALUE / 2).next());
            List<String> commits = new ArrayList<>();
            for (List<GitTreeEdit> edit : edits) {
                var when = start.plusSeconds(3600L * commits.size());
                List<String> parents = commits.isEmpty() ? List.of() : List.of(commits.getLast());
                var result = writer.write(repository, parents,
                        new GitCommitMetadata(person(when), person(when), InCoreWriterTest.message(), null), edit);
                commits.add(Objects.requireNonNull(result.value(), "the fixture commit is written"));
            }
            return commits;
        }

        @Test
        @DisplayName("GDR-CORE-9: the commits that changed a path, newest first, with author, committer, times, message")
        void changedPath(@InMemory Repository fixture) throws Exception {
            var path = TestCommits.name() + "/" + TestCommits.name();
            var commits = fourCommits(fixture, path, TestCommits.name());
            var branch = TestCommits.name();
            TestCommits.setRef(fixture, GitIdentity.branchRef(branch), ObjectId.fromString(commits.getLast()));

            var result = reader.history(fixture, branch, path, 10);

            var history = Objects.requireNonNull(result.value(), "the history is read");
            var third = parse(fixture, commits.get(2));
            assertAll(
                    () -> assertEquals(GitOutcome.OK, result.outcome(), "the history is read"),
                    () -> assertEquals(List.of(commits.get(2), commits.getFirst()),
                            history.stream().map(GitCommitInfo::id).toList(),
                            "the commits that changed the path, newest first"),
                    () -> assertEquals(JGitRepositoryOperations.toInfo(third), history.getFirst(),
                            "the newest commit is described completely"),
                    () -> assertInfo(third, history.getFirst()),
                    () -> assertEquals(List.of(commits.get(2), commits.getFirst()),
                            Objects.requireNonNull(reader.history(fixture, branch,
                                    path.substring(0, path.indexOf('/')), 10).value()).stream()
                                    .map(GitCommitInfo::id).toList(),
                            "a directory changes when a path below it changes"));
        }

        @Test
        @DisplayName("GDR-CORE-9: a path never changed has an empty history, maxCount bounds the commits")
        void emptyAndBounded(@InMemory Repository fixture) {
            var path = TestCommits.name();
            var commits = fourCommits(fixture, path, TestCommits.name());
            var tip = commits.getLast();

            assertAll(
                    () -> assertEquals(GitResult.ok(List.of()), reader.history(fixture, tip, TestCommits.name(), 10),
                            "a path never changed"),
                    () -> assertEquals(List.of(commits.get(2)),
                            Objects.requireNonNull(reader.history(fixture, tip, path, 1).value()).stream()
                                    .map(GitCommitInfo::id).toList(),
                            "maxCount 1 returns the newest commit only"),
                    () -> assertEquals(1, Objects.requireNonNull(reader.history(fixture, tip, path, 0).value()).size(),
                            "maxCount below 1 counts as 1"));
        }

        @ParameterizedTest
        @ValueSource(strings = {"a\uD800", "\uDC00/b", "a/\uDC00\uD800"})
        @DisplayName("GDR-CORE-9: a path with an unpaired surrogate names no file, one with a pair does")
        void unpairedSurrogate(String path) {
            assertAll(
                    () -> assertFalse(RepositoryReader.isRepositoryPath(path), "the unpaired surrogate"),
                    () -> assertTrue(RepositoryReader.isRepositoryPath("a/\uD83D\uDE00"), "the pair"));
        }

        @Test
        @DisplayName("GDR-CORE-9: an invalid path and an unknown revision are not found")
        void notFound(@InMemory Repository fixture) {
            var commits = fourCommits(fixture, TestCommits.name(), TestCommits.name());
            var tip = commits.getLast();
            var name = TestCommits.name();

            assertAll(Stream.concat(
                    Stream.of("", " ", "/" + name, name + "/", name + "//" + name, "..", "../" + name,
                            name + "/../" + name, name + "/..", ".", "./" + name, name + "/./" + name)
                            .<Executable>map(path -> () ->
                                    assertEquals(GitResult.of(GitOutcome.NOT_FOUND, "path: not a valid path"),
                                            reader.history(fixture, tip, path, 10), "an invalid path")),
                    Stream.<Executable>of(() -> assertEquals(GitResult.of(GitOutcome.NOT_FOUND, "revision: not found"),
                            reader.history(fixture, TestCommits.name(), name, 10), "an unknown revision"))));
        }

        @Test
        @DisplayName("GDR-CORE-9: a merge that equals one parent at the path and differs from the other is a change")
        void mergeDiffersFromOneParent(@InMemory Repository fixture) throws Exception {
            var path = TestCommits.name();
            var other = path + "." + TestCommits.name();
            var start = start();
            var base = write(fixture, start, List.of(InCoreWriterTest.put(path, content()),
                    InCoreWriterTest.put(other, content())));
            var first = write(fixture, start.plusSeconds(3600),
                    List.of(InCoreWriterTest.put(path, "first-" + content())), base);
            var second = write(fixture, start.plusSeconds(7200),
                    List.of(InCoreWriterTest.put(other, "second-" + content())), base);
            var merge = commitAt(fixture, start.plusSeconds(10800), treeOf(fixture, first), first, second);

            var result = reader.history(fixture, merge.name(), path, 10);

            var history = Objects.requireNonNull(result.value(), "the history is read");
            assertAll(
                    () -> assertEquals(List.of(merge.name(), first.name(), base.name()),
                            history.stream().map(GitCommitInfo::id).toList(),
                            "the merge differs from its second parent, so it changed the path, newest first"),
                    () -> assertEquals(List.of(first.name(), second.name()), history.getFirst().parents(),
                            "the merge keeps its real parents"));
        }

        @Test
        @DisplayName("GDR-CORE-9: a merge that equals every parent at the path is no change")
        void mergeEqualsEveryParent(@InMemory Repository fixture) throws Exception {
            var path = TestCommits.name();
            var other = path + "." + TestCommits.name();
            var another = path + "-" + TestCommits.name();
            var start = start();
            var base = write(fixture, start, List.of(InCoreWriterTest.put(path, content()),
                    InCoreWriterTest.put(other, content())));
            var first = write(fixture, start.plusSeconds(3600),
                    List.of(InCoreWriterTest.put(other, "first-" + content())), base);
            var second = write(fixture, start.plusSeconds(7200),
                    List.of(InCoreWriterTest.put(another, content())), base);
            var merge = commitAt(fixture, start.plusSeconds(10800), treeOf(fixture, first), first, second);

            var result = reader.history(fixture, merge.name(), path, 10);

            assertEquals(List.of(base.name()), Objects.requireNonNull(result.value(), "the history is read").stream()
                    .map(GitCommitInfo::id).toList(), "only the root commit that added the path changed it");
        }

        @Test
        @DisplayName("GDR-CORE-9: maxCount 1 returns the newest change and reads no commit beyond it")
        void boundedWithoutReadingAhead(@InMemory Repository fixture) throws Exception {
            var path = TestCommits.name();
            var start = start();
            // the grandparent commit does not exist: JGit 8.0.0 RevWalk.iterator() fetches one commit ahead, which pops
            // the parent and parses its parents' headers, so a walk that reads ahead of the newest change fails on it
            var grandparent = ObjectId.fromString(Generators.strings("0123456789abcdef", 40, 40).next());
            var parent = commitAt(fixture, start.plusSeconds(3600), treeWith(fixture, path, "parent-"), grandparent);
            var tip = commitAt(fixture, start.plusSeconds(7200), treeWith(fixture, path, "tip-"), parent);

            var result = reader.history(fixture, tip.name(), path, 1);

            assertAll(
                    () -> assertEquals(GitOutcome.OK, result.outcome(), "the walk stops before the grandparent"),
                    () -> assertEquals(List.of(tip.name()), Objects.requireNonNull(result.value(),
                            "the history is read").stream().map(GitCommitInfo::id).toList(), "the newest change only"));
        }

        @Test
        @DisplayName("GDR-CORE-9: an I/O failure during the walk is FAILED and names the exception class only")
        void walkFailure(@InMemory Repository fixture) throws Exception {
            var path = TestCommits.name();
            var start = start();
            var broken = commitAt(fixture, start, blobId(content()));
            var tip = commitAt(fixture, start.plusSeconds(3600), treeWith(fixture, path, "tip-"), broken);

            var result = reader.history(fixture, tip.name(), path, 10);

            assertEquals(GitResult.of(GitOutcome.FAILED, MissingObjectException.class.getSimpleName()), result,
                    "the missing tree of the parent is a failure, not an exception");
        }

        @Test
        @DisplayName("GDR-CORE-9: a malformed commit or tree in the walk is FAILED as CorruptObjectException")
        void malformedObjectsInTheWalk(@InMemory Repository fixture) throws Exception {
            var path = TestCommits.name();
            // a parent whose tree line is no object id: JGit 8.0.0 RevWalk.next() parses the parents of the commit it
            // returns, which raises InvalidObjectIdException
            var broken = MalformedObjects.invalidTreeIdCommit(fixture);
            var tip = commitAt(fixture, start(), treeWith(fixture, path, "tip-"), broken);
            // a root commit whose directory tree ends inside its one entry: the tree walk of the path reads past its
            // end with ArrayIndexOutOfBoundsException
            var directory = TestCommits.name();
            var name = TestCommits.name();
            var truncated = truncatedCommit(fixture, directory, name);
            var failed = GitResult.of(GitOutcome.FAILED, "CorruptObjectException");

            assertAll(
                    () -> assertEquals(failed, reader.history(fixture, tip.name(), path, 10),
                            "a malformed parent commit is a failure, not an exception"),
                    () -> assertEquals(failed, reader.history(fixture, truncated.name(), directory + "/" + name, 10),
                            "a truncated tree is a failure, not an exception"));
        }

        @Test
        @DisplayName("GDR-CORE-9: a parent line naming an object the walk holds as a tree is FAILED as CorruptObjectException")
        void parentNamingATree(@InMemory Repository fixture) throws Exception {
            var path = TestCommits.name();
            // the parent's parent line names its own tree: JGit 8.0.0 RevWalk.next() parses the parent, whose tree line
            // the walk reads first, so RevWalk.lookupCommit finds a RevTree and casts it, raising ClassCastException
            var parent = MalformedObjects.parentIsItsTreeCommit(fixture, treeWith(fixture, path, "parent-"));
            var tip = commitAt(fixture, start(), treeWith(fixture, path, "tip-"), parent);

            assertEquals(GitResult.of(GitOutcome.FAILED, "CorruptObjectException"),
                    reader.history(fixture, tip.name(), path, 10), "a parent of another type is a failure");
        }

        @Test
        @DisplayName("GDR-CORE-9: a changing commit without author or committer, or with a committer time out of range, is FAILED")
        void unreadableIdentities(@InMemory Repository fixture) throws Exception {
            var path = TestCommits.name();
            var tree = treeWith(fixture, path, "root-");
            // JGit 8.0.0 RevCommit.getAuthorIdent and getCommitterIdent return null for a missing line, and
            // RawParseUtils.parsePersonIdent hands seconds beyond Instant.MAX to Instant.ofEpochSecond, which throws
            // DateTimeException; each commit is a root commit holding the path, so the history describes it
            var withoutAuthor = MalformedObjects.withoutAuthorCommit(fixture, tree);
            var withoutCommitter = MalformedObjects.withoutCommitterCommit(fixture, tree);
            var malformedCommitter = MalformedObjects.malformedCommitterCommit(fixture, tree);
            var outOfRange = MalformedObjects.committerOutOfRangeCommit(fixture, tree);
            var failed = GitResult.of(GitOutcome.FAILED, "CorruptObjectException");

            assertAll(
                    () -> assertEquals(failed, reader.history(fixture, withoutAuthor.name(), path, 10),
                            "a commit without an author line"),
                    () -> assertEquals(failed, reader.history(fixture, withoutCommitter.name(), path, 10),
                            "a commit without a committer line"),
                    () -> assertEquals(failed, reader.history(fixture, malformedCommitter.name(), path, 10),
                            "a commit whose committer line is no identity"),
                    () -> assertEquals(failed, reader.history(fixture, outOfRange.name(), path, 10),
                            "a committer time beyond Instant.MAX"));
        }

        @Test
        @DisplayName("GDR-CORE-9: a parent that ends within its header lines is FAILED as CorruptObjectException")
        void parentEndingInItsHeader(@InMemory Repository fixture) throws Exception {
            var path = TestCommits.name();
            var parent = MalformedObjects.endsAfterTreeLineCommit(fixture, treeWith(fixture, path, "parent-"));
            var tip = commitAt(fixture, start(), treeWith(fixture, path, "tip-"), parent);

            assertEquals(GitResult.of(GitOutcome.FAILED, "CorruptObjectException"),
                    reader.history(fixture, tip.name(), path, 10), "a parent cut off in its header is a failure");
        }

        /** A generated start time that leaves room for later commits. */
        private static Instant start() {
            return Instant.ofEpochSecond(Generators.integers(0, Integer.MAX_VALUE / 2).next());
        }

        /** Writes a commit with the edits on the parents at the given time through the {@link InCoreWriter}. */
        private ObjectId write(Repository repository, Instant when, List<GitTreeEdit> edits, ObjectId... parents) {
            var result = writer.write(repository, Stream.of(parents).map(ObjectId::name).toList(),
                    new GitCommitMetadata(person(when), person(when), InCoreWriterTest.message(), null), edits);
            return ObjectId.fromString(Objects.requireNonNull(result.value(), "the fixture commit is written"));
        }

        /** Inserts a commit of the tree and the parents at the given time; the tree need not exist. */
        private static ObjectId commitAt(Repository repository, Instant when, ObjectId tree, ObjectId... parents)
                throws IOException {
            try (ObjectInserter inserter = repository.newObjectInserter()) {
                var commit = new CommitBuilder();
                commit.setTreeId(tree);
                commit.setParentIds(parents);
                commit.setAuthor(person(when));
                commit.setCommitter(person(when));
                commit.setMessage(InCoreWriterTest.message());
                var id = inserter.insert(commit);
                inserter.flush();
                return id;
            }
        }

        private static ObjectId treeOf(Repository repository, ObjectId commit) throws IOException {
            return parse(repository, commit.name()).getTree();
        }

        /** The tree of a commit that holds only the path, with generated content starting with the prefix. */
        private static ObjectId treeWith(Repository repository, String path, String prefix) throws IOException {
            return treeOf(repository, commit(repository, Map.of(path, file(prefix + content()))));
        }

        private static void assertInfo(RevCommit commit, GitCommitInfo info) {
            assertAll(
                    () -> assertEquals(commit.name(), info.id(), "the id"),
                    () -> assertEquals(List.of(commit.getParent(0).name()), info.parents(), "the parents"),
                    () -> assertEquals(commit.getAuthorIdent().getName(), info.author().name(), "the author"),
                    () -> assertEquals(commit.getAuthorIdent().getEmailAddress(), info.author().email(),
                            "the author's e-mail address"),
                    () -> assertEquals(commit.getAuthorIdent().getWhenAsInstant(), info.authoredAt(),
                            "the author time"),
                    () -> assertEquals(commit.getCommitterIdent().getName(), info.committer().name(), "the committer"),
                    () -> assertEquals(commit.getCommitterIdent().getWhenAsInstant(), info.committedAt(),
                            "the commit time"),
                    () -> assertEquals(commit.getFullMessage(), info.message(), "the message"));
        }
    }

    @Nested
    @DisplayName("changes")
    class Changes {

        @Test
        @DisplayName("GDR-CORE-9: added, modified in content and in mode, and deleted paths, nested included")
        void changedPaths(@InMemory Repository repository) throws Exception {
            var kept = TestCommits.name();
            var modified = nestedPath();
            var modeChanged = TestCommits.name();
            var deleted = nestedPath();
            var added = nestedPath();
            var modeContent = content();
            var files = Map.of(kept, file(), modified, file(), modeChanged, file(modeContent), deleted, file());
            var from = commit(repository, files);
            var to = commit(repository, with(files, Map.of(modified, file(), modeChanged, executable(modeContent),
                    added, file()), deleted), from);

            var result = reader.changes(repository, from.name(), to.name());

            var changes = Objects.requireNonNull(result.value(), "the changes are read");
            assertAll(
                    () -> assertEquals(GitOutcome.OK, result.outcome(), "the changes are read"),
                    () -> assertEquals(Map.of(modified, ChangeType.MODIFIED, modeChanged, ChangeType.MODIFIED,
                                    deleted, ChangeType.DELETED, added, ChangeType.ADDED), byPath(changes),
                            "exactly the changed paths, a mode change as a modification"),
                    () -> assertEquals(4, changes.size(), "each path once"),
                    () -> assertEquals(Map.of(modified, ChangeType.MODIFIED, modeChanged, ChangeType.MODIFIED,
                                    deleted, ChangeType.ADDED, added, ChangeType.DELETED),
                            byPath(Objects.requireNonNull(reader.changes(repository, to.name(), from.name()).value())),
                            "the reverse comparison swaps added and deleted"));
        }

        @Test
        @DisplayName("GDR-CORE-9: a file replaced by a directory is the file deleted and the files below it added")
        void fileToDirectory(@InMemory Repository repository) throws Exception {
            var path = TestCommits.name();
            var below = path + "/" + TestCommits.name();
            var files = Map.of(path, file(), TestCommits.name(), file());
            var from = commit(repository, files);
            var to = commit(repository, with(files, Map.of(below, file()), path), from);

            var result = reader.changes(repository, from.name(), to.name());

            assertEquals(Map.of(path, ChangeType.DELETED, below, ChangeType.ADDED),
                    byPath(Objects.requireNonNull(result.value(), "the changes are read")), "deleted and added");
        }

        @Test
        @DisplayName("GDR-CORE-9: two commits with the same tree have no changes")
        void identicalTrees(@InMemory Repository repository) throws Exception {
            var files = Map.of(TestCommits.name(), file(), nestedPath(), file());
            var from = commit(repository, files);
            var to = commit(repository, files, from);

            assertAll(
                    () -> assertEquals(GitResult.ok(List.of()), reader.changes(repository, from.name(), to.name()),
                            "the same tree"),
                    () -> assertEquals(GitResult.ok(List.of()), reader.changes(repository, from.name(), from.name()),
                            "the same commit"));
        }

        @Test
        @DisplayName("GDR-CORE-9: an abbreviated, unknown, tree or tag id is not found and names the field")
        void notACommit(@InMemory Repository repository) throws Exception {
            var commit = commit(repository, Map.of(TestCommits.name(), file()));
            var id = commit.name();
            var tree = parse(repository, id).getTree().name();
            var tag = annotatedTag(repository, commit).name();
            var abbreviated = commit.abbreviate(12).name();

            assertAll(
                    () -> assertEquals(GitResult.of(GitOutcome.NOT_FOUND, "from: not a full commit id"),
                            reader.changes(repository, abbreviated, id), "an abbreviated from"),
                    () -> assertEquals(GitResult.of(GitOutcome.NOT_FOUND, "to: not a full commit id"),
                            reader.changes(repository, id, abbreviated), "an abbreviated to"),
                    () -> assertAll(Stream.of(ObjectId.zeroId().name(), tree, tag).<Executable>map(other -> () ->
                            assertAll(
                                    () -> assertEquals(GitResult.of(GitOutcome.NOT_FOUND, "from: not found"),
                                            reader.changes(repository, other, id), "from is no commit"),
                                    () -> assertEquals(GitResult.of(GitOutcome.NOT_FOUND, "to: not found"),
                                            reader.changes(repository, id, other), "to is no commit")))));
        }
    }

    /** A well-formed commit whose root tree holds one directory whose tree ends inside its one entry. */
    private static ObjectId truncatedCommit(Repository repository, String directory, String name) throws IOException {
        return MalformedObjects.commit(repository,
                MalformedObjects.truncatedDirectoryTree(repository, directory, name, TreeCut.IN_NAME), "m");
    }

    /**
     * Asserts the mode lookup of the one entry of a tree cut off: JGit 8.0.0 {@code CanonicalTreeParser} reads the
     * object id of an entry only when it is asked for, so an entry whose name and mode are whole and whose id is cut
     * off ({@link TreeCut#IN_ID}) still gives its regular-file mode, while an entry cut inside its name converts.
     */
    private static void assertModeOfACutEntry(TreeCut cut, ModeLookup lookup, String message) throws IOException {
        if (cut == TreeCut.IN_ID) {
            assertEquals(Optional.of(FileMode.REGULAR_FILE), lookup.find(), message + ": the mode is whole");
        } else {
            assertCorrupt(ArrayIndexOutOfBoundsException.class, lookup::find, message);
        }
    }

    /** A mode lookup of a path. */
    @FunctionalInterface
    private interface ModeLookup {

        Optional<FileMode> find() throws IOException;
    }

    /** As {@link #assertModeOfACutEntry}, for the raw mode: {@code 100644} of an entry cut in its id. */
    private static void assertRawModeOfACutEntry(TreeCut cut, RawModeLookup lookup, String message)
            throws IOException {
        if (cut == TreeCut.IN_ID) {
            assertEquals(OptionalInt.of(FileMode.REGULAR_FILE.getBits()), lookup.find(),
                    message + ": the mode is whole");
        } else {
            assertCorrupt(ArrayIndexOutOfBoundsException.class, lookup::find, message);
        }
    }

    /** A raw-mode lookup of a path. */
    @FunctionalInterface
    private interface RawModeLookup {

        OptionalInt find() throws IOException;
    }

    /** Asserts that a read throws CorruptObjectException whose cause is of the given class. */
    private static void assertCorrupt(Class<? extends Throwable> cause, Executable read, String message) {
        var thrown = assertThrows(CorruptObjectException.class, read, message);
        assertInstanceOf(cause, thrown.getCause(), message + ": the JGit exception is the cause");
    }

    @Nested
    @DisplayName("the entries at a set of paths")
    class Entries {

        private static ByteBuffer path(String path) {
            return ByteBuffer.wrap(path.getBytes(StandardCharsets.UTF_8));
        }

        private RepositoryReader.TreeEntries entries(Repository repository, ObjectId tree, String... paths)
                throws IOException {
            try (ObjectReader objects = repository.newObjectReader()) {
                return RepositoryReader.findEntries(objects, tree,
                        Stream.of(paths).map(Entries::path).collect(Collectors.toSet()));
            }
        }

        @Test
        @DisplayName("GDR-CORE-9: a path is the remaining bytes of its buffer, whatever precedes them")
        void pathBehindThePositionOfItsBuffer(@InMemory Repository repository) throws Exception {
            var nested = TestCommits.name() + "/" + TestCommits.name();
            var files = Map.of(nested, file());
            var tree = parse(repository, commit(repository, files).name()).getTree();
            var before = TestCommits.name();
            var positioned = path(before + nested).position(before.length());

            try (ObjectReader objects = repository.newObjectReader()) {
                var found = RepositoryReader.findEntries(objects, tree, Set.of(positioned));

                assertAll(
                        () -> assertEquals(blobId(files.get(nested).content()), found.file(path(nested)).objectId()),
                        () -> assertEquals(before.length(), positioned.position(), "the caller's buffer is unchanged"));
            }
        }

        @Test
        @DisplayName("GDR-CORE-9: files and directories are found at any depth, a path without an entry is absent")
        void filesAndDirectories(@InMemory Repository repository) throws Exception {
            var top = TestCommits.name();
            var directory = TestCommits.name();
            var nested = directory + "/" + TestCommits.name() + "/" + TestCommits.name();
            var absent = directory + "/" + TestCommits.name();
            var files = Map.of(top, executable(content()), nested, file(), TestCommits.name(), file());
            var tree = parse(repository, commit(repository, files).name()).getTree();

            var found = entries(repository, tree, top, nested, directory, absent);

            var ofTop = new RepositoryReader.PathEntry(FileMode.EXECUTABLE_FILE.getBits(),
                    blobId(files.get(top).content()));
            var ofNested = new RepositoryReader.PathEntry(FileMode.REGULAR_FILE.getBits(),
                    blobId(files.get(nested).content()));
            assertAll(
                    () -> assertEquals(Map.of(path(top), ofTop, path(nested), ofNested), found.files()),
                    () -> assertEquals(Set.of(path(directory)), found.directories().keySet()),
                    () -> assertEquals(Set.of(), found.repeated()),
                    () -> assertEquals(ofTop, found.file(path(top))),
                    () -> assertEquals(RepositoryReader.PathEntry.ABSENT, found.file(path(directory)),
                            "a directory is no file"),
                    () -> assertEquals(RepositoryReader.PathEntry.ABSENT, found.file(path(absent))));
        }

        @Test
        @DisplayName("GDR-CORE-9: of two files of one name the first is found and the name reported")
        void repeatedName(@InMemory Repository repository) throws Exception {
            var name = TestCommits.name();
            var formatter = new TreeFormatter();
            ObjectId first;
            ObjectId tree;
            try (ObjectInserter inserter = repository.newObjectInserter()) {
                first = inserter.insert(Constants.OBJ_BLOB, content().getBytes(StandardCharsets.UTF_8));
                var second = inserter.insert(Constants.OBJ_BLOB, content().getBytes(StandardCharsets.UTF_8));
                formatter.append(name, FileMode.REGULAR_FILE, first);
                formatter.append(name, FileMode.EXECUTABLE_FILE, second);
                tree = inserter.insert(formatter);
                inserter.flush();
            }

            var found = entries(repository, tree, name);

            assertAll(
                    () -> assertEquals(new RepositoryReader.PathEntry(FileMode.REGULAR_FILE.getBits(), first),
                            found.file(path(name))),
                    () -> assertEquals(Set.of(path(name)), found.repeated()));
        }

        @ParameterizedTest
        @EnumSource(TreeCut.class)
        @DisplayName("GDR-CORE-9: a tree on the way that ends inside an entry is a corrupt object with the JGit cause")
        void truncatedTree(TreeCut cut, @InMemory Repository repository) throws Exception {
            var name = TestCommits.name();
            var directory = TestCommits.name();
            var root = MalformedObjects.truncatedTree(repository, name, cut);
            var nested = MalformedObjects.truncatedDirectoryTree(repository, directory, name, cut);

            assertAll(
                    () -> assertCorrupt(ArrayIndexOutOfBoundsException.class,
                            () -> entries(repository, root, name), "the root"),
                    () -> assertCorrupt(ArrayIndexOutOfBoundsException.class,
                            () -> entries(repository, nested, directory + "/" + name), "a directory on the way"));
        }
    }

    @Nested
    @DisplayName("snapshot and changes on malformed objects")
    class MalformedReads {

        @ParameterizedTest
        @EnumSource(TreeCut.class)
        @DisplayName("GDR-CORE-9: a snapshot of a commit whose tree is cut off is FAILED as CorruptObjectException")
        void snapshotOfATruncatedTree(TreeCut cut, @InMemory Repository repository) throws Exception {
            var commit = MalformedObjects.commit(repository,
                    MalformedObjects.truncatedDirectoryTree(repository, TestCommits.name(), TestCommits.name(), cut),
                    "m");
            var branch = TestCommits.name();
            TestCommits.setRef(repository, GitIdentity.branchRef(branch), commit);

            assertAll(
                    () -> assertEquals(GitResult.of(GitOutcome.FAILED, "CorruptObjectException"),
                            reader.snapshot(repository, branch), "by the branch"),
                    () -> assertEquals(GitResult.of(GitOutcome.FAILED, "CorruptObjectException"),
                            reader.snapshot(repository, commit.name()), "by the full commit id"));
        }

        @Test
        @DisplayName("GDR-CORE-9: changes with a commit that cannot be parsed or a tree cut off are FAILED as CorruptObjectException")
        void changesOfMalformedObjects(@InMemory Repository repository) throws Exception {
            var good = commit(repository, Map.of(TestCommits.name(), file())).name();
            var invalidTree = MalformedObjects.invalidTreeIdCommit(repository).name();
            var tree = parse(repository, good).getTree();
            var endsEarly = MalformedObjects.endsAfterTreeLineCommit(repository, tree).name();
            var truncated = truncatedCommit(repository, TestCommits.name(), TestCommits.name()).name();
            var failed = GitResult.of(GitOutcome.FAILED, "CorruptObjectException");

            assertAll(
                    () -> assertEquals(failed, reader.changes(repository, good, invalidTree),
                            "a tree line that is no object id"),
                    () -> assertEquals(failed, reader.changes(repository, invalidTree, good),
                            "the older commit malformed"),
                    () -> assertEquals(failed, reader.changes(repository, good, endsEarly),
                            "a commit cut off in its header"),
                    () -> assertEquals(failed, reader.changes(repository, good, truncated), "a tree cut off"));
        }
    }

    @Nested
    @DisplayName("the one reader of objects")
    class OneReader {

        @Test
        @DisplayName("a commit, the entry at its path and the blob are read through the one reader")
        void readsAFileThroughTheOneReader(@InMemory Repository repository) throws Exception {
            var path = nestedPath();
            var content = content();
            var commitId = commit(repository, Map.of(path, file(content), TestCommits.name(), file()));
            int limit = content.getBytes(StandardCharsets.UTF_8).length;

            try (RevWalk walk = RepositoryReader.walk(repository)) {
                RevCommit commit = RepositoryReader.parseCommit(walk, commitId);
                ObjectReader objects = walk.getObjectReader();
                Optional<FileMode> mode = RepositoryReader.findMode(objects, path, commit.getTree());
                ObjectId blob = RepositoryReader.findObjectId(objects, path, commit.getTree()).orElseThrow();
                Optional<byte[]> read = RepositoryReader.readBlob(objects, blob, limit);

                assertAll(
                        () -> assertEquals(Optional.of(FileMode.REGULAR_FILE), mode, "the mode of the file"),
                        () -> assertEquals(blobId(content), blob, "the blob of the file"),
                        () -> assertArrayEquals(content.getBytes(StandardCharsets.UTF_8), read.orElseThrow(),
                                "the content, a blob of exactly the limit included"),
                        () -> assertEquals(Optional.empty(), RepositoryReader.readBlob(objects, blob, limit - 1),
                                "a blob above the limit is not read"));
            }
        }

        @Test
        @DisplayName("GDR-CORE-9: a loose blob above the limit is never opened, one within the limit is read")
        void looseBlobAboveTheLimitIsNeverOpened(@LocalRepository Repository repository) throws Exception {
            byte[] content = content().getBytes(StandardCharsets.UTF_8);
            ObjectId blob;
            try (ObjectInserter inserter = repository.newObjectInserter()) {
                // an inserter of a repository on disk writes a loose object, which JGit 8.0.0 ObjectReader.open
                // inflates whole below the stream file threshold (UnpackedObject.open)
                blob = inserter.insert(Constants.OBJ_BLOB, content);
                inserter.flush();
            }
            List<ObjectId> opened = new ArrayList<>();

            try (ObjectReader objects = recordingOpens(repository.newObjectReader(), opened)) {
                Optional<byte[]> above = RepositoryReader.readBlob(objects, blob, content.length - 1);
                List<ObjectId> openedAbove = List.copyOf(opened);
                Optional<byte[]> atTheLimit = RepositoryReader.readBlob(objects, blob, content.length);
                Optional<byte[]> within = RepositoryReader.readBlob(objects, blob, content.length + 1);

                assertAll(
                        () -> assertEquals(Optional.empty(), above, "a blob above the limit is empty"),
                        () -> assertEquals(List.of(), openedAbove, "a blob above the limit is never opened"),
                        () -> assertArrayEquals(content, atTheLimit.orElseThrow(),
                                "a blob of exactly the limit is read"),
                        () -> assertArrayEquals(content, within.orElseThrow(), "a blob within the limit is read"),
                        () -> assertEquals(List.of(blob, blob), opened,
                                "a blob within the limit is opened once per read"));
            }
        }

        @Test
        @DisplayName("GDR-CORE-16: a blob is opened as a stream after its size, above the limit never, the threshold kept")
        void openBlobStreamsAfterTheSize(@LocalRepository Repository repository) throws Exception {
            String line = content();
            // above the stream-file threshold whatever the length of the generated line
            byte[] content = line.repeat(BlobStreams.STREAM_FILE_THRESHOLD_BYTES / line.length() + 2)
                    .getBytes(StandardCharsets.UTF_8);
            ObjectId blob;
            try (ObjectInserter inserter = repository.newObjectInserter()) {
                // a loose object, which JGit 8.0.0 UnpackedObject.open streams at or above the reader's threshold
                blob = inserter.insert(Constants.OBJ_BLOB, content);
                inserter.flush();
            }
            List<ObjectId> opened = new ArrayList<>();

            try (ObjectReader plain = repository.newObjectReader();
                 ObjectReader objects = recordingOpens(repository.newObjectReader(), opened)) {
                int threshold = plain.getStreamFileThreshold();
                Optional<ObjectStream> above = RepositoryReader.openBlob(objects, blob, content.length - 1L,
                        BlobStreams.STREAM_FILE_THRESHOLD_BYTES);
                try (ObjectStream stream = RepositoryReader.openBlob(plain, blob, content.length,
                             BlobStreams.STREAM_FILE_THRESHOLD_BYTES).orElseThrow()) {
                    assertAll(
                            () -> assertEquals(Optional.empty(), above, "a blob above the limit is empty"),
                            () -> assertEquals(List.of(), opened, "a blob above the limit is never opened"),
                            () -> assertEquals(content.length, stream.getSize(), "the size of the blob"),
                            () -> assertFalse(stream instanceof ObjectStream.SmallStream,
                                    "a blob above the threshold is a stream, not held in memory"),
                            () -> assertArrayEquals(content, stream.readAllBytes(), "the content"),
                            () -> assertEquals(threshold, plain.getStreamFileThreshold(),
                                    "the threshold of the reader is restored"));
                }
            }
        }

        @Test
        @DisplayName("GDR-CORE-16: the size of a blob is found unread, empty for a missing object or a tree")
        void blobSizeFound(@InMemory Repository repository) throws Exception {
            byte[] content = content().getBytes(StandardCharsets.UTF_8);
            ObjectId blob;
            try (ObjectInserter inserter = repository.newObjectInserter()) {
                blob = inserter.insert(Constants.OBJ_BLOB, content);
                inserter.flush();
            }
            var tree = MalformedObjects.emptyTree(repository);
            // distinct from every letters-only content, so it cannot be the stored blob
            var missing = blobId(InCoreWriterTest.distinctContent());

            try (ObjectReader objects = repository.newObjectReader()) {
                int threshold = objects.getStreamFileThreshold();
                assertAll(
                        () -> assertEquals(OptionalLong.of(content.length), RepositoryReader.findBlobSize(objects, blob),
                                "the size of the blob"),
                        () -> assertEquals(OptionalLong.empty(),
                                RepositoryReader.findBlobSize(objects, missing), "a missing blob"),
                        () -> assertEquals(OptionalLong.empty(), RepositoryReader.findBlobSize(objects, tree),
                                "a tree is no blob"),
                        () -> assertEquals(threshold, objects.getStreamFileThreshold(),
                                "the threshold of the reader is restored"));
            }
        }

        @Test
        @DisplayName("GDR-CORE-16: a LargeObjectException of the open is converted, a negative bound is refused")
        void openBlobConvertsAndChecks(@InMemory Repository repository) throws Exception {
            byte[] content = content().getBytes(StandardCharsets.UTF_8);
            ObjectId blob;
            try (ObjectInserter inserter = repository.newObjectInserter()) {
                blob = inserter.insert(Constants.OBJ_BLOB, content);
                inserter.flush();
            }
            var large = new LargeObjectException(blob);

            try (ObjectReader delegate = repository.newObjectReader();
                 ObjectReader failing = new ObjectReader.Filter() {

                     @Override
                     protected ObjectReader delegate() {
                         return delegate;
                     }

                     @Override
                     public ObjectLoader open(AnyObjectId objectId, int typeHint) {
                         throw large;
                     }
                 }) {
                var converted = assertThrows(CorruptObjectException.class,
                        () -> RepositoryReader.openBlob(failing, blob, content.length, 0), "converted");
                assertAll(
                        () -> assertSame(large, converted.getCause(), "the JGit exception is the cause"),
                        () -> assertSame(large, assertThrows(CorruptObjectException.class,
                                        () -> RepositoryReader.findBlobSize(failing, blob)).getCause(),
                                "the size lookup converts it too"),
                        () -> assertThrows(IllegalArgumentException.class,
                                () -> RepositoryReader.openBlob(delegate, blob, -1, 0), "a negative limit"),
                        () -> assertThrows(IllegalArgumentException.class,
                                () -> RepositoryReader.openBlob(delegate, blob, 0, -1), "a negative threshold"));
            }
        }

        /** A reader that records the id of every object it opens and otherwise reads through the delegate. */
        private static ObjectReader recordingOpens(ObjectReader delegate, List<ObjectId> opened) {
            return new ObjectReader.Filter() {

                @Override
                protected ObjectReader delegate() {
                    return delegate;
                }

                @Override
                public ObjectLoader open(AnyObjectId objectId, int typeHint) throws IOException {
                    opened.add(objectId.copy());
                    return super.open(objectId, typeHint);
                }
            };
        }

        @Test
        @DisplayName("the two path lookups give the mode and the id of a file, a directory and a gitlink, and are empty for an absent path")
        void pathLookups(@InMemory Repository repository) throws Exception {
            var directory = TestCommits.name();
            var file = directory + "/" + TestCommits.name();
            var link = TestCommits.name();
            var linked = TestCommits.commit(repository, null);
            var blob = blobId(content());
            ObjectId below;
            ObjectId tree;
            try (ObjectInserter inserter = repository.newObjectInserter()) {
                var belowTree = new TreeFormatter();
                belowTree.append(file.substring(directory.length() + 1), FileMode.REGULAR_FILE, blob);
                below = inserter.insert(belowTree);
                var root = new TreeFormatter();
                root.append(directory, FileMode.TREE, below);
                root.append(link, FileMode.GITLINK, linked);
                tree = inserter.insert(root);
                inserter.flush();
            }
            var absent = TestCommits.name();
            var belowAFile = file + "/" + TestCommits.name();

            try (ObjectReader objects = repository.newObjectReader()) {
                assertAll(
                        () -> assertEquals(Optional.of(FileMode.REGULAR_FILE),
                                RepositoryReader.findMode(objects, file, tree), "the mode of a file"),
                        () -> assertEquals(Optional.of(blob), RepositoryReader.findObjectId(objects, file, tree),
                                "the blob of a file"),
                        () -> assertEquals(Optional.of(FileMode.TREE),
                                RepositoryReader.findMode(objects, directory, tree), "the mode of a directory"),
                        () -> assertEquals(Optional.of(below), RepositoryReader.findObjectId(objects, directory, tree),
                                "the tree of a directory"),
                        () -> assertEquals(Optional.of(FileMode.GITLINK),
                                RepositoryReader.findMode(objects, link, tree), "the mode of a gitlink"),
                        () -> assertEquals(Optional.of(linked), RepositoryReader.findObjectId(objects, link, tree),
                                "a gitlink names its commit"),
                        () -> assertEquals(Optional.empty(), RepositoryReader.findMode(objects, absent, tree),
                                "no mode for an absent path"),
                        () -> assertEquals(Optional.empty(), RepositoryReader.findObjectId(objects, absent, tree),
                                "no id for an absent path"),
                        () -> assertEquals(Optional.empty(), RepositoryReader.findMode(objects, belowAFile, tree),
                                "no mode for a path below a file"),
                        () -> assertEquals(Optional.empty(), RepositoryReader.findObjectId(objects, belowAFile, tree),
                                "no id for a path below a file"),
                        () -> assertThrows(IllegalArgumentException.class,
                                () -> RepositoryReader.findMode(objects, "", tree), "an empty path"),
                        () -> assertThrows(IllegalArgumentException.class,
                                () -> RepositoryReader.findObjectId(objects, "", tree), "an empty path"));
            }
        }

        @ParameterizedTest
        @EnumSource(TreeCut.class)
        @DisplayName("the two path lookups convert a root or directory tree cut off, and pass a blob in place of a tree on")
        void pathLookupsOnMalformedTrees(TreeCut cut, @InMemory Repository repository) throws Exception {
            var directory = TestCommits.name();
            var name = TestCommits.name();
            var cutRoot = MalformedObjects.truncatedTree(repository, name, cut);
            var cutDirectory = MalformedObjects.truncatedDirectoryTree(repository, directory, name, cut);
            var inDirectory = directory + "/" + name;
            ObjectId blobAsTree;
            try (RevWalk walk = new RevWalk(repository)) {
                blobAsTree = walk.parseCommit(MalformedObjects.treeIsBlobCommit(repository)).getTree();
            }

            try (ObjectReader objects = repository.newObjectReader()) {
                assertAll(
                        () -> assertModeOfACutEntry(cut, () -> RepositoryReader.findMode(objects, name, cutRoot),
                                "mode in a root cut off"),
                        () -> assertCorrupt(ArrayIndexOutOfBoundsException.class,
                                () -> RepositoryReader.findObjectId(objects, name, cutRoot), "id in a root cut off"),
                        () -> assertModeOfACutEntry(cut,
                                () -> RepositoryReader.findMode(objects, inDirectory, cutDirectory),
                                "mode in a directory cut off"),
                        () -> assertCorrupt(ArrayIndexOutOfBoundsException.class,
                                () -> RepositoryReader.findObjectId(objects, inDirectory, cutDirectory),
                                "id in a directory cut off"),
                        () -> assertThrows(IncorrectObjectTypeException.class,
                                () -> RepositoryReader.findMode(objects, name, blobAsTree), "mode in a blob"),
                        () -> assertThrows(IncorrectObjectTypeException.class,
                                () -> RepositoryReader.findObjectId(objects, name, blobAsTree), "id in a blob"));
            }
        }

        @Test
        @DisplayName("the raw-mode lookup keeps a mode findMode canonicalises, and is empty for an absent path")
        void rawModeLookup(@InMemory Repository repository) throws Exception {
            var name = TestCommits.name();
            var blob = blobId(content());
            var rawTree = MalformedObjects.rawModeTree(repository, name, 0100666, blob);
            ObjectId canonicalTree;
            try (ObjectInserter inserter = repository.newObjectInserter()) {
                var formatter = new TreeFormatter();
                formatter.append(name, FileMode.REGULAR_FILE, blob);
                canonicalTree = inserter.insert(formatter);
                inserter.flush();
            }
            var absent = TestCommits.name();
            var belowAFile = name + "/" + TestCommits.name();

            try (ObjectReader objects = repository.newObjectReader()) {
                assertAll(
                        () -> assertEquals(OptionalInt.of(0100666), RepositoryReader.findRawMode(objects, name, rawTree),
                                "the raw mode as the tree holds it"),
                        () -> assertEquals(Optional.of(FileMode.REGULAR_FILE),
                                RepositoryReader.findMode(objects, name, rawTree),
                                "findMode canonicalises the same entry to a regular file"),
                        () -> assertEquals(OptionalInt.of(FileMode.REGULAR_FILE.getBits()),
                                RepositoryReader.findRawMode(objects, name, canonicalTree), "the raw mode of 100644"),
                        () -> assertEquals(OptionalInt.empty(), RepositoryReader.findRawMode(objects, absent, rawTree),
                                "no mode for an absent path"),
                        () -> assertEquals(OptionalInt.empty(),
                                RepositoryReader.findRawMode(objects, belowAFile, rawTree),
                                "no mode for a path below a file"),
                        () -> assertThrows(IllegalArgumentException.class,
                                () -> RepositoryReader.findRawMode(objects, "", rawTree), "an empty path"));
            }
        }

        @ParameterizedTest
        @EnumSource(TreeCut.class)
        @DisplayName("the raw-mode lookup converts a tree cut inside a name and reads the mode of an entry cut in its id")
        void rawModeLookupOnMalformedTrees(TreeCut cut, @InMemory Repository repository) throws Exception {
            var directory = TestCommits.name();
            var name = TestCommits.name();
            var cutRoot = MalformedObjects.truncatedTree(repository, name, cut);
            var cutDirectory = MalformedObjects.truncatedDirectoryTree(repository, directory, name, cut);
            var inDirectory = directory + "/" + name;
            ObjectId blobAsTree;
            try (RevWalk walk = new RevWalk(repository)) {
                blobAsTree = walk.parseCommit(MalformedObjects.treeIsBlobCommit(repository)).getTree();
            }

            try (ObjectReader objects = repository.newObjectReader()) {
                assertAll(
                        () -> assertRawModeOfACutEntry(cut, () -> RepositoryReader.findRawMode(objects, name, cutRoot),
                                "raw mode in a root cut off"),
                        () -> assertRawModeOfACutEntry(cut,
                                () -> RepositoryReader.findRawMode(objects, inDirectory, cutDirectory),
                                "raw mode in a directory cut off"),
                        () -> assertThrows(IncorrectObjectTypeException.class,
                                () -> RepositoryReader.findRawMode(objects, name, blobAsTree), "raw mode in a blob"));
            }
        }

        @Test
        @DisplayName("the entry lookup reads the raw mode and the object id of a file, a directory and a gitlink in one")
        void entryLookup(@InMemory Repository repository) throws Exception {
            var file = "a" + TestCommits.name();
            var directory = "b" + TestCommits.name();
            var gitlink = "c" + TestCommits.name();
            var blob = blobId(content());
            var linked = blobId(content());
            ObjectId subtree;
            ObjectId tree;
            try (ObjectInserter inserter = repository.newObjectInserter()) {
                var below = new TreeFormatter();
                below.append(TestCommits.name(), FileMode.REGULAR_FILE, blob);
                subtree = inserter.insert(below);
                var formatter = new TreeFormatter();
                formatter.append(file, FileMode.REGULAR_FILE, blob);
                formatter.append(directory, FileMode.TREE, subtree);
                formatter.append(gitlink, FileMode.GITLINK, linked);
                tree = inserter.insert(formatter);
                inserter.flush();
            }
            var rawTree = MalformedObjects.rawModeTree(repository, file, 0100666, blob);

            try (ObjectReader objects = repository.newObjectReader()) {
                assertAll(
                        () -> assertEquals(Optional.of(new RepositoryReader.PathEntry(FileMode.REGULAR_FILE.getBits(),
                                blob)), RepositoryReader.findEntry(objects, file, tree), "a file"),
                        () -> assertEquals(Optional.of(new RepositoryReader.PathEntry(FileMode.TREE.getBits(),
                                subtree)), RepositoryReader.findEntry(objects, directory, tree), "a directory"),
                        () -> assertEquals(Optional.of(new RepositoryReader.PathEntry(FileMode.GITLINK.getBits(),
                                linked)), RepositoryReader.findEntry(objects, gitlink, tree), "a gitlink"),
                        () -> assertEquals(Optional.of(new RepositoryReader.PathEntry(0100666, blob)),
                                RepositoryReader.findEntry(objects, file, rawTree),
                                "the raw mode as the tree holds it, not canonicalised"),
                        () -> assertEquals(Optional.empty(),
                                RepositoryReader.findEntry(objects, "d" + TestCommits.name(), tree), "an absent path"),
                        () -> assertEquals(Optional.empty(),
                                RepositoryReader.findEntry(objects, file + "/" + TestCommits.name(), tree),
                                "a path below a file"),
                        () -> assertThrows(IllegalArgumentException.class,
                                () -> RepositoryReader.findEntry(objects, "", tree), "an empty path"),
                        () -> assertThrows(NullPointerException.class,
                                () -> new RepositoryReader.PathEntry(0, null), "no object id"));
            }
        }

        @ParameterizedTest
        @EnumSource(TreeCut.class)
        @DisplayName("the entry lookup converts every malformed tree, an entry cut in its id included, with the JGit cause")
        void entryLookupOnMalformedTrees(TreeCut cut, @InMemory Repository repository) throws Exception {
            var directory = TestCommits.name();
            var name = TestCommits.name();
            var cutRoot = MalformedObjects.truncatedTree(repository, name, cut);
            var cutDirectory = MalformedObjects.truncatedDirectoryTree(repository, directory, name, cut);
            var inDirectory = directory + "/" + name;
            ObjectId blobAsTree;
            try (RevWalk walk = new RevWalk(repository)) {
                blobAsTree = walk.parseCommit(MalformedObjects.treeIsBlobCommit(repository)).getTree();
            }

            try (ObjectReader objects = repository.newObjectReader()) {
                assertAll(
                        () -> assertCorrupt(ArrayIndexOutOfBoundsException.class,
                                () -> RepositoryReader.findEntry(objects, name, cutRoot), "entry in a root cut off"),
                        () -> assertCorrupt(ArrayIndexOutOfBoundsException.class,
                                () -> RepositoryReader.findEntry(objects, inDirectory, cutDirectory),
                                "entry in a directory cut off"),
                        () -> assertThrows(IncorrectObjectTypeException.class,
                                () -> RepositoryReader.findEntry(objects, name, blobAsTree), "entry in a blob"));
            }
        }

        @Test
        @DisplayName("each parse member converts each malformed commit into CorruptObjectException with the JGit cause")
        void parseMembersConvert(@InMemory Repository repository) throws Exception {
            var tree = MalformedObjects.emptyTree(repository);
            var shapes = Map.<ObjectId, Class<? extends Throwable>>of(
                    MalformedObjects.invalidTreeIdCommit(repository), InvalidObjectIdException.class,
                    MalformedObjects.invalidParentIdCommit(repository, tree), InvalidObjectIdException.class,
                    MalformedObjects.endsAfterTreeLineCommit(repository, tree), ArrayIndexOutOfBoundsException.class,
                    MalformedObjects.parentIsItsTreeCommit(repository, tree), ClassCastException.class);

            assertAll(shapes.entrySet().stream().<Executable>map(shape -> () -> {
                var id = shape.getKey();
                byte[] raw;
                try (ObjectReader objects = repository.newObjectReader()) {
                    raw = objects.open(id, Constants.OBJ_COMMIT).getBytes();
                }
                assertAll(
                        () -> assertCorrupt(shape.getValue(), () -> parseFresh(repository,
                                walk -> RepositoryReader.parseCommit(walk, id)), "parseCommit"),
                        () -> assertCorrupt(shape.getValue(), () -> parseFresh(repository,
                                walk -> RepositoryReader.parseAny(walk, id)), "parseAny"),
                        () -> assertCorrupt(shape.getValue(), () -> parseFresh(repository,
                                walk -> RepositoryReader.parseRaw(walk, id, raw)), "parseRaw"));
            }));
        }

        @Test
        @DisplayName("a walk over a malformed ancestor converts in isMergedInto and next")
        void walksConvert(@InMemory Repository repository) throws Exception {
            var broken = MalformedObjects.invalidTreeIdCommit(repository);
            var tip = MalformedObjects.commit(repository, MalformedObjects.emptyTree(repository), "m", broken);
            var other = TestCommits.commit(repository, null);

            assertAll(
                    () -> assertCorrupt(InvalidObjectIdException.class, () -> parseFresh(repository,
                            walk -> RepositoryReader.isMergedInto(walk, RepositoryReader.parseCommit(walk, other),
                                    RepositoryReader.parseCommit(walk, tip))), "isMergedInto"),
                    () -> assertCorrupt(InvalidObjectIdException.class, () -> parseFresh(repository, walk -> {
                        walk.markStart(RepositoryReader.parseCommit(walk, tip));
                        return RepositoryReader.next(walk, tip);
                    }), "next"));
        }

        @Test
        @DisplayName("next gives every commit of a walk and is empty at its end; isMergedInto answers for a sound history")
        void soundWalks(@InMemory Repository repository) throws Exception {
            var root = TestCommits.commit(repository, null);
            var tip = TestCommits.commit(repository, root);
            var other = TestCommits.commit(repository, null);

            try (RevWalk walk = new RevWalk(repository)) {
                walk.markStart(RepositoryReader.parseCommit(walk, tip));
                var first = RepositoryReader.next(walk, tip);
                var second = RepositoryReader.next(walk, tip);
                var end = RepositoryReader.next(walk, tip);
                assertAll(
                        () -> assertEquals(tip, first.orElseThrow(), "the tip first"),
                        () -> assertEquals(root, second.orElseThrow(), "then its parent"),
                        () -> assertEquals(Optional.empty(), end, "empty at the end"));
            }
            try (RevWalk walk = new RevWalk(repository)) {
                var tipCommit = RepositoryReader.parseCommit(walk, tip);
                assertAll(
                        () -> assertTrue(RepositoryReader.isMergedInto(walk, RepositoryReader.parseCommit(walk, root),
                                tipCommit), "an ancestor"),
                        () -> assertFalse(RepositoryReader.isMergedInto(walk,
                                RepositoryReader.parseCommit(walk, other), tipCommit), "an unrelated commit"));
            }
        }

        @Test
        @DisplayName("committer converts a missing, malformed or out-of-range committer and returns a sound one")
        void committer(@InMemory Repository repository) throws Exception {
            var tree = MalformedObjects.emptyTree(repository);
            var sound = MalformedObjects.commit(repository, tree, "m");

            try (RevWalk walk = new RevWalk(repository)) {
                var withoutCommitter = RepositoryReader.parseCommit(walk,
                        MalformedObjects.withoutCommitterCommit(repository, tree));
                var malformed = RepositoryReader.parseCommit(walk,
                        MalformedObjects.malformedCommitterCommit(repository, tree));
                var outOfRange = RepositoryReader.parseCommit(walk,
                        MalformedObjects.committerOutOfRangeCommit(repository, tree));
                var soundCommit = RepositoryReader.parseCommit(walk, sound);
                assertAll(
                        () -> assertNull(assertThrows(CorruptObjectException.class,
                                        () -> RepositoryReader.committer(withoutCommitter), "no committer line").getCause(),
                                "nothing was thrown to keep"),
                        () -> assertThrows(CorruptObjectException.class,
                                () -> RepositoryReader.committer(malformed), "a committer line that is no identity"),
                        () -> assertCorrupt(DateTimeException.class, () -> RepositoryReader.committer(outOfRange),
                                "a committer time beyond Instant.MAX"),
                        () -> assertEquals(MalformedObjects.builtAt("a").getWhenAsInstant(),
                                RepositoryReader.committer(soundCommit).getWhenAsInstant(), "a sound committer"));
            }
        }

        @Test
        @DisplayName("author converts a missing author and returns a sound one, also beside an unreadable committer")
        void author(@InMemory Repository repository) throws Exception {
            var tree = MalformedObjects.emptyTree(repository);
            var sound = MalformedObjects.commit(repository, tree, "m");

            try (RevWalk walk = new RevWalk(repository)) {
                var withoutAuthor = RepositoryReader.parseCommit(walk,
                        MalformedObjects.withoutAuthorCommit(repository, tree));
                var committerOutOfRange = RepositoryReader.parseCommit(walk,
                        MalformedObjects.committerOutOfRangeCommit(repository, tree));
                var soundCommit = RepositoryReader.parseCommit(walk, sound);
                var expected = MalformedObjects.builtAt("a");
                assertAll(
                        () -> assertNull(assertThrows(CorruptObjectException.class,
                                        () -> RepositoryReader.author(withoutAuthor), "no author line").getCause(),
                                "nothing was thrown to keep"),
                        () -> assertEquals(expected.getWhenAsInstant(),
                                RepositoryReader.author(committerOutOfRange).getWhenAsInstant(),
                                "the author line is read on its own, whatever the committer line holds"),
                        () -> assertEquals(expected.getName(), RepositoryReader.author(soundCommit).getName(),
                                "the name of a sound author"),
                        () -> assertEquals(expected.getWhenAsInstant(),
                                RepositoryReader.author(soundCommit).getWhenAsInstant(), "the time of a sound author"));
            }
        }

        @Test
        @DisplayName("a commit above the walk's load limit converts LargeObjectException")
        void largeCommit(@InMemory Repository repository) throws Exception {
            int size = MalformedObjects.WALK_LOAD_LIMIT + 1;
            var large = MalformedObjects.largeCommit(repository, MalformedObjects.emptyTree(repository), size);
            ((InMemoryRepository) repository).getObjectDatabase().getReaderOptions().setStreamFileThreshold(size);

            assertCorrupt(LargeObjectException.class,
                    () -> parseFresh(repository, walk -> RepositoryReader.parseCommit(walk, large)), "parseCommit");
        }

        @Test
        @DisplayName("a read passes other exceptions on, and a blob read refuses a missing object, a tree within the limit and a negative limit")
        void reads(@InMemory Repository repository) throws Exception {
            var tree = MalformedObjects.emptyTree(repository);
            var blob = blobId(content());
            var refused = new IllegalStateException();
            var missing = new MissingObjectException(blob, Constants.OBJ_BLOB);
            ObjectId largerTree;
            try (ObjectInserter inserter = repository.newObjectInserter()) {
                var formatter = new TreeFormatter();
                formatter.append(TestCommits.name(), FileMode.REGULAR_FILE, blob);
                largerTree = inserter.insert(formatter);
                inserter.flush();
            }

            try (ObjectReader objects = repository.newObjectReader()) {
                assertAll(
                        () -> assertSame(refused, assertThrows(IllegalStateException.class,
                                () -> RepositoryReader.read(tree, "tree", () -> {
                                    throw refused;
                                }), "another unchecked exception"), "propagates unchanged"),
                        () -> assertSame(missing, assertThrows(MissingObjectException.class,
                                () -> RepositoryReader.read(tree, "tree", () -> {
                                    throw missing;
                                }), "an IOException"), "propagates unchanged"),
                        () -> assertThrows(MissingObjectException.class,
                                () -> RepositoryReader.readBlob(objects, blob, 1), "a missing blob"),
                        () -> assertThrows(IncorrectObjectTypeException.class,
                                () -> RepositoryReader.readBlob(objects, tree, 1), "a tree is no blob"),
                        () -> assertEquals(Optional.empty(), RepositoryReader.readBlob(objects, largerTree, 0),
                                "JGit 8.0.0 getObjectSize does not check the type: a tree above the limit is empty"),
                        () -> assertThrows(IllegalArgumentException.class,
                                () -> RepositoryReader.readBlob(objects, blob, -1), "a negative limit"));
            }
        }

        /** Runs a read on a walk of its own, so no earlier parse leaves an object in its pool. */
        private static <T> T parseFresh(Repository repository, WalkRead<T> read) throws IOException {
            try (RevWalk walk = new RevWalk(repository)) {
                return read.read(walk);
            }
        }
    }

    /** A read on a walk. */
    @FunctionalInterface
    private interface WalkRead<T> {

        T read(RevWalk walk) throws IOException;
    }

    @Test
    @DisplayName("a null argument is rejected")
    void nullArguments(@InMemory Repository repository) throws Exception {
        var path = TestCommits.name();
        var commit = commit(repository, Map.of(path, file())).name();

        assertAll(Stream.<Executable>of(
                () -> reader.snapshot(nullValue(), commit),
                () -> reader.snapshot(repository, nullValue()),
                () -> reader.history(nullValue(), commit, path, 1),
                () -> reader.history(repository, nullValue(), path, 1),
                () -> reader.history(repository, commit, nullValue(), 1),
                () -> reader.changes(nullValue(), commit, commit),
                () -> reader.changes(repository, nullValue(), commit),
                () -> reader.changes(repository, commit, nullValue()))
                .<Executable>map(call -> () -> assertThrows(NullPointerException.class, call, "null is rejected")));
    }

    @Test
    @DisplayName("a snapshot rejects a null component and copies its files")
    void snapshotRecord() {
        List<SnapshotFile> files = new ArrayList<>();
        files.add(new SnapshotFile(TestCommits.name(), FileKind.REGULAR, blobId(content()).name()));
        var id = blobId(content()).name();

        var snapshot = new RepositoryReader.Snapshot(id, id, files);
        files.clear();
        var snapshotFiles = snapshot.files();
        String nullId = nullValue();
        List<SnapshotFile> noFiles = List.of();
        var changedPath = TestCommits.name();
        ChangeType nullType = nullValue();

        assertAll(
                () -> assertEquals(1, snapshot.files().size(), "a later change of the list changes nothing"),
                () -> assertThrows(UnsupportedOperationException.class, snapshotFiles::clear,
                        "the files are unmodifiable"),
                () -> assertThrows(NullPointerException.class,
                        () -> new RepositoryReader.Snapshot(nullId, id, noFiles), "a null commit id"),
                () -> assertThrows(NullPointerException.class,
                        () -> new PathChange(changedPath, nullType), "a null change type"),
                () -> assertEquals(id, snapshot.commitId(), "the commit id is kept"));
    }

    /** Passes {@code null} where the signature forbids it, to exercise the null checks. */
    @SuppressWarnings("unchecked")
    private static <T> T nullValue() {
        return (T) null;
    }
}
