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
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.IntStream;
import java.util.stream.Stream;


import de.cuioss.git.document.core.InCoreMergerTest.Entry;
import de.cuioss.git.document.core.RepositoryOperations.Identity;
import de.cuioss.git.document.core.RepositoryReader.BlameLine;
import de.cuioss.git.document.core.RepositoryReader.LineRange;
import de.cuioss.git.document.testing.GitGenerators;
import de.cuioss.git.document.testing.InMemory;
import de.cuioss.git.document.testing.MalformedObjects;
import de.cuioss.git.document.testing.MalformedObjects.TreeCut;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.TypedGenerator;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.eclipse.jgit.lib.CommitBuilder;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.lib.TreeFormatter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The blame of a file (GDR-CORE-18) against the in-memory fixture of {@code git-testing}: per line its number, the
 * commit that last changed it, that commit's author and commit time, and the path the file had in it; a rename followed
 * and a copy from another file not followed; a range of lines; and the outcomes for a path that is no file, a path
 * outside the path rule, binary content, a file above the bound, a range outside the file, an unknown revision, a
 * malformed commit and an invalid configuration value of the rename detection. Each history is written with an
 * explicit author and committer per commit, so the expected lines are stated by the fixture.
 */
@EnableGeneratorController
@DisplayName("RepositoryReader.blame (GDR-CORE-18)")
class RepositoryReaderBlameTest {

    /** Lines that differ from each other, so no line of a fixture is equal to another by chance. */
    private static final TypedGenerator<String> LINES = GitGenerators.distinctTexts();

    private final RepositoryReader reader = new RepositoryReader();

    private final InCoreWriter writer = new InCoreWriter();

    /** A commit of a fixture history with what a blame reports of it. */
    private record Written(String id, Identity author, Instant committedAt) {

        BlameLine line(int number, String originalPath) {
            return new BlameLine(number, originalPath, id, author, committedAt);
        }
    }

    private static String line() {
        return LINES.next();
    }

    private static String text(String... lines) {
        return String.join("\n", lines) + "\n";
    }

    private static GitTreeEdit put(String path, String content) {
        return InCoreWriterTest.put(path, content);
    }

    /**
     * Writes a commit whose author and committer differ in name, address and time: the committer is one hour after the
     * author, and each commit of a history a day after the one before.
     */
    private Written write(Repository repository, int day, List<String> parents, GitTreeEdit... edits) {
        var authored = Instant.ofEpochSecond(1_000_000_000L + 86_400L * day);
        var committed = authored.plusSeconds(3600);
        var author = new PersonIdent(TestCommits.name(), TestCommits.name() + "@example.invalid", authored,
                ZoneOffset.ofHours(Generators.integers(-12, 14).next()));
        var committer = new PersonIdent(TestCommits.name(), TestCommits.name() + "@example.invalid", committed,
                ZoneOffset.UTC);
        var result = writer.write(repository, parents,
                new GitCommitMetadata(author, committer, InCoreWriterTest.message(), null), Arrays.asList(edits));
        return new Written(Objects.requireNonNull(result.value(), "the fixture commit is written"),
                new Identity(author.getName(), author.getEmailAddress()), committed);
    }

    @Test
    @DisplayName("GDR-CORE-18: each line carries its number, the commit that last changed it, its author and its commit time")
    void lines(@InMemory Repository repository) throws Exception {
        var path = TestCommits.name() + "/" + TestCommits.name();
        var first = line();
        var third = line();
        var created = write(repository, 0, List.of(), put(path, text(first, line(), third)));
        var changed = write(repository, 1, List.of(created.id()), put(path, text(first, line(), third)));
        var unrelated = write(repository, 2, List.of(changed.id()), put(TestCommits.name(), text(line())));
        var branch = TestCommits.name();
        TestCommits.setRef(repository, GitIdentity.branchRef(branch), ObjectId.fromString(unrelated.id()));
        var tag = TestCommits.name();
        TestCommits.setRef(repository, Constants.R_TAGS + tag,
                annotatedTag(repository, ObjectId.fromString(unrelated.id())));
        var expected = GitResult.ok(List.of(created.line(1, path), changed.line(2, path), created.line(3, path)));

        assertAll(
                () -> assertEquals(expected, reader.blame(repository, unrelated.id(), path, null),
                        "by the full commit id: the changed line is the second commit's, the others the first's"),
                () -> assertEquals(expected, reader.blame(repository, branch, path, null), "by a branch"),
                () -> assertEquals(expected, reader.blame(repository, tag, path, null), "by an annotated tag"),
                () -> assertEquals(GitResult.ok(List.of(created.line(1, path), created.line(2, path),
                                created.line(3, path))), reader.blame(repository, created.id(), path, null),
                        "at the first commit every line is its own"));
    }

    @Test
    @DisplayName("GDR-CORE-18: a rename is followed, and a line carries the path the file had in its commit")
    void renameFollowed(@InMemory Repository repository) {
        var before = TestCommits.name();
        var after = TestCommits.name() + "/" + TestCommits.name();
        var first = line();
        var second = line();
        var third = line();
        var fourth = line();
        var content = text(first, second, third, fourth);
        var created = write(repository, 0, List.of(), put(before, content));
        var renamed = write(repository, 1, List.of(created.id()), new GitTreeEdit.Delete(before),
                put(after, content));
        var changed = write(repository, 2, List.of(renamed.id()), put(after, text(first, second, third, line())));

        assertAll(
                () -> assertEquals(GitResult.ok(List.of(created.line(1, before), created.line(2, before),
                                created.line(3, before), created.line(4, before))),
                        reader.blame(repository, renamed.id(), after, null),
                        "the commit of the rename changed no line: every line is the first commit's, at its path"),
                () -> assertEquals(GitResult.ok(List.of(created.line(1, before), created.line(2, before),
                                created.line(3, before), changed.line(4, after))),
                        reader.blame(repository, changed.id(), after, null),
                        "a line changed after the rename carries the new path"));
    }

    /** Writes a tree of one file and, beside it, a directory. */
    private static ObjectId beside(Repository repository, String file, String content, ObjectId directory)
            throws IOException {
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            var tree = new TreeFormatter();
            tree.append(file, FileMode.REGULAR_FILE,
                    inserter.insert(Constants.OBJ_BLOB, content.getBytes(StandardCharsets.UTF_8)));
            tree.append("z", FileMode.TREE, directory);
            var id = inserter.insert(tree);
            inserter.flush();
            return id;
        }
    }

    @ParameterizedTest(name = "{0} names on {1} levels")
    @CsvSource({"26, 4", "10, 60"})
    @DisplayName("GDR-CORE-18: a rename whose search would read a tree above the bound is not followed, and the blame ends")
    void renameBesideATreeAboveTheBound(int fanout, int levels, @InMemory Repository repository) throws Exception {
        var content = text(line(), line());
        var small = MalformedObjects.repeatingTree(repository, 1, 1);
        var large = MalformedObjects.repeatingTree(repository, fanout, levels);
        var created = MalformedObjects.commit(repository, beside(repository, "a", content, small), TestCommits.name());
        var renamed = MalformedObjects.commit(repository, beside(repository, "b", content, large), TestCommits.name(),
                created);
        var removed = MalformedObjects.commit(repository, beside(repository, "b", content, small), TestCommits.name(),
                renamed);

        var blamed = reader.blame(repository, removed.name(), "b", null);

        assertEquals(List.of(renamed.name() + " b", renamed.name() + " b"), sources(blamed),
                "each line is of the commit that brought the file to its path");
    }

    @Test
    @DisplayName("GDR-CORE-18: a rename is followed also when another commit of the history has a tree above the bound")
    void renameApartFromATreeAboveTheBound(@InMemory Repository repository) throws Exception {
        var content = text(line(), line());
        var small = MalformedObjects.repeatingTree(repository, 1, 1);
        var large = MalformedObjects.repeatingTree(repository, 10, 60);
        var created = MalformedObjects.commit(repository, beside(repository, "a", content, small), TestCommits.name());
        var renamed = MalformedObjects.commit(repository, beside(repository, "b", content, small), TestCommits.name(),
                created);
        var added = MalformedObjects.commit(repository, beside(repository, "b", content, large), TestCommits.name(),
                renamed);
        var removed = MalformedObjects.commit(repository, beside(repository, "b", content, small), TestCommits.name(),
                added);

        var blamed = reader.blame(repository, removed.name(), "b", null);

        assertEquals(List.of(created.name() + " a", created.name() + " a"), sources(blamed),
                "each line is the first commit's, at its path there");
    }

    /** The commit and the path of every line. */
    private static List<String> sources(GitResult<List<BlameLine>> blamed) {
        return Objects.requireNonNull(blamed.value(), () -> "the blame has lines: " + blamed.detail()).stream()
                .map(line -> line.commit() + " " + line.originalPath()).toList();
    }

    @Test
    @DisplayName("GDR-CORE-18: a line copied from a file that stays is the copying commit's: no copy detection")
    void copyNotFollowed(@InMemory Repository repository) {
        var source = TestCommits.name();
        var copy = TestCommits.name();
        var content = text(line(), line(), line());
        var created = write(repository, 0, List.of(), put(source, content));
        var copied = write(repository, 1, List.of(created.id()), put(copy, content));

        assertEquals(GitResult.ok(List.of(copied.line(1, copy), copied.line(2, copy), copied.line(3, copy))),
                reader.blame(repository, copied.id(), copy, null),
                "the source still exists, so the copy is a new file of the copying commit");
    }

    @Test
    @DisplayName("GDR-CORE-18: a range returns its lines only, with their numbers in the file")
    void range(@InMemory Repository repository) {
        var path = TestCommits.name();
        var first = line();
        var created = write(repository, 0, List.of(), put(path, text(first, line(), line())));
        // the last line has no line feed: it is a line all the same
        var changed = write(repository, 1, List.of(created.id()), put(path, text(first, line(), line()) + line()));
        var all = List.of(created.line(1, path), changed.line(2, path), changed.line(3, path),
                changed.line(4, path));

        assertAll(
                () -> assertEquals(GitResult.ok(all), reader.blame(repository, changed.id(), path, null),
                        "without a range every line, the one without a line feed included"),
                () -> assertEquals(GitResult.ok(all),
                        reader.blame(repository, changed.id(), path, new LineRange(1, 4)), "the whole file"),
                () -> assertEquals(GitResult.ok(all.subList(0, 1)),
                        reader.blame(repository, changed.id(), path, new LineRange(1, 1)), "the first line"),
                () -> assertEquals(GitResult.ok(all.subList(1, 3)),
                        reader.blame(repository, changed.id(), path, new LineRange(2, 3)), "two lines within"),
                () -> assertEquals(GitResult.ok(all.subList(3, 4)),
                        reader.blame(repository, changed.id(), path, new LineRange(4, 4)), "the last line"));
    }

    @Test
    @DisplayName("GDR-CORE-18: a range that does not lie within the file is RANGE_REFUSED, every range of an empty file included")
    void rangeRefused(@InMemory Repository repository) {
        var path = TestCommits.name();
        var empty = TestCommits.name();
        var commit = write(repository, 0, List.of(), put(path, text(line(), line(), line())), put(empty, "")).id();
        var refused = GitResult.<List<BlameLine>>of(GitOutcome.RANGE_REFUSED, "range: not within the file");

        assertAll(Stream.concat(
                Stream.of(new LineRange(0, 1), new LineRange(-1, 2), new LineRange(2, 1), new LineRange(1, 4),
                        new LineRange(4, 4), new LineRange(3, Integer.MAX_VALUE),
                        new LineRange(Integer.MIN_VALUE, Integer.MIN_VALUE))
                        .<Executable>map(range -> () -> assertEquals(refused,
                                reader.blame(repository, commit, path, range), "the range " + range)),
                Stream.<Executable>of(
                        () -> assertEquals(refused, reader.blame(repository, commit, empty, new LineRange(1, 1)),
                                "an empty file has no line"),
                        () -> assertEquals(GitResult.ok(List.of()), reader.blame(repository, commit, empty, null),
                                "an empty file without a range has no lines"))));
    }

    @Test
    @DisplayName("GDR-CORE-18: a path the commit holds nothing at, or a directory, a symbolic link or a gitlink, is NOT_FOUND")
    void noFile(@InMemory Repository repository) throws Exception {
        var directory = TestCommits.name();
        var link = TestCommits.name();
        var submodule = TestCommits.name();
        var commit = InCoreMergerTest.commit(repository, Map.of(
                directory + "/" + TestCommits.name(), InCoreMergerTest.file(),
                link, new Entry(FileMode.SYMLINK, TestCommits.name()),
                submodule, new Entry(FileMode.GITLINK, TestCommits.name()))).name();
        var notFound = GitResult.<List<BlameLine>>of(GitOutcome.NOT_FOUND, "path: no file at the commit");

        assertAll(
                () -> assertEquals(notFound, reader.blame(repository, commit, TestCommits.name(), null),
                        "an absent path"),
                () -> assertEquals(notFound, reader.blame(repository, commit, directory, null), "a directory"),
                () -> assertEquals(notFound, reader.blame(repository, commit, link, null), "a symbolic link"),
                () -> assertEquals(notFound, reader.blame(repository, commit, submodule, null), "a gitlink"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "/a", "a/", "a//b", "..", "../a", "a/..", "a/../b", ".", "./a", "a/./b"})
    @DisplayName("GDR-CORE-18: a path outside the path rule is refused as the history refuses it")
    void invalidPath(String path, @InMemory Repository repository) {
        var commit = write(repository, 0, List.of(), put("a", text(line()))).id();
        var refused = GitResult.of(GitOutcome.NOT_FOUND, "path: not a valid path");

        assertAll(
                () -> assertEquals(refused, reader.blame(repository, commit, path, null), "the blame"),
                () -> assertEquals(refused, reader.history(repository, commit, path, 1), "the history"));
    }

    @Test
    @DisplayName("GDR-CORE-18: a file with binary content is BINARY_FILE")
    void binary(@InMemory Repository repository) {
        var withNul = TestCommits.name();
        var withLoneCarriageReturn = TestCommits.name();
        var withCarriageReturnLineFeed = TestCommits.name();
        var commit = write(repository, 0, List.of(),
                put(withNul, line() + "\u0000" + line() + "\n"),
                put(withLoneCarriageReturn, line() + "\r" + line() + "\n"),
                put(withCarriageReturnLineFeed, line() + "\r\n" + line() + "\r\n"));
        var binary = GitResult.<List<BlameLine>>of(GitOutcome.BINARY_FILE, "path: binary content");

        assertAll(
                () -> assertEquals(binary, reader.blame(repository, commit.id(), withNul, null), "a NUL byte"),
                () -> assertEquals(binary, reader.blame(repository, commit.id(), withLoneCarriageReturn, null),
                        "a carriage return no line feed follows"),
                () -> assertEquals(binary, reader.blame(repository, commit.id(), withNul, new LineRange(9, 9)),
                        "the content is tested before the range"),
                () -> assertEquals(GitResult.ok(List.of(commit.line(1, withCarriageReturnLineFeed),
                                commit.line(2, withCarriageReturnLineFeed))),
                        reader.blame(repository, commit.id(), withCarriageReturnLineFeed, null),
                        "lines ending in carriage return and line feed are text"));
    }

    @Test
    @DisplayName("GDR-CORE-18: a file above 16 MiB is REFUSED_BY_POLICY, one of exactly 16 MiB is blamed")
    void bound(@InMemory Repository repository) {
        int limit = Math.toIntExact(JGitRepositoryOperations.READ_FILE_LIMIT_BYTES);
        var atLimit = TestCommits.name();
        var aboveLimit = TestCommits.name();
        byte[] large = new byte[limit + 1];
        Arrays.fill(large, (byte) 'a');
        large[limit - 1] = '\n';
        var commit = write(repository, 0, List.of(),
                new GitTreeEdit.Put(atLimit, Arrays.copyOf(large, limit)), new GitTreeEdit.Put(aboveLimit, large));

        assertAll(
                () -> assertEquals(GitResult.ok(List.of(commit.line(1, atLimit))),
                        reader.blame(repository, commit.id(), atLimit, null), "a file of the limit is one line"),
                () -> assertEquals(GitResult.of(GitOutcome.REFUSED_BY_POLICY, "path: larger than the limit of 16 MiB"),
                        reader.blame(repository, commit.id(), aboveLimit, null), "one byte above the limit"));
    }

    @Test
    @DisplayName("GDR-CORE-11: a revision that names nothing or is abbreviated is refused")
    void refusedRevisions(@InMemory Repository repository) {
        var path = TestCommits.name();
        var commit = write(repository, 0, List.of(), put(path, text(line()))).id();

        assertAll(
                () -> assertEquals(GitResult.of(GitOutcome.NOT_FOUND, "revision: not found"),
                        reader.blame(repository, TestCommits.name(), path, null), "an unknown reference"),
                () -> assertEquals(GitResult.of(GitOutcome.NOT_FOUND, "revision: abbreviated commit id"),
                        reader.blame(repository, commit.substring(0, 12), path, null), "an abbreviated id"));
    }

    @Test
    @DisplayName("GDR-CORE-18: a commit JGit cannot parse, or one of a line without an author or committer line, is FAILED as CorruptObjectException")
    void malformedCommits(@InMemory Repository repository) throws Exception {
        var path = TestCommits.name();
        var good = write(repository, 0, List.of(), put(path, text(line(), line())));
        var tree = InCoreWriterTest.parse(repository, good.id()).getTree();
        var failed = GitResult.<List<BlameLine>>of(GitOutcome.FAILED, "CorruptObjectException");

        assertAll(Stream.of(
                MalformedObjects.invalidTreeIdCommit(repository),
                MalformedObjects.withoutAuthorCommit(repository, tree),
                MalformedObjects.withoutCommitterCommit(repository, tree),
                MalformedObjects.malformedCommitterCommit(repository, tree),
                MalformedObjects.committerOutOfRangeCommit(repository, tree))
                .<Executable>map(commit -> () -> assertEquals(failed,
                        reader.blame(repository, commit.name(), path, null), "a malformed commit")));
    }

    @ParameterizedTest(name = "{0}, in a directory: {1}")
    @CsvSource({"IN_NAME, false", "IN_NAME, true", "IN_ID, false", "IN_ID, true"})
    @DisplayName("GDR-CORE-18: a tree that ends inside an entry, the root or a directory of the path, is FAILED as CorruptObjectException")
    void cutTree(TreeCut cut, boolean inDirectory, @InMemory Repository repository) throws Exception {
        var directory = TestCommits.name();
        var name = TestCommits.name();
        var tree = inDirectory ? MalformedObjects.truncatedDirectoryTree(repository, directory, name, cut)
                : MalformedObjects.truncatedTree(repository, name, cut);
        var commit = MalformedObjects.commit(repository, tree, TestCommits.name());

        assertEquals(GitResult.of(GitOutcome.FAILED, "CorruptObjectException"),
                reader.blame(repository, commit.name(), inDirectory ? directory + "/" + name : name, null),
                "the malformed tree");
    }

    @Test
    @DisplayName("GDR-CORE-18: an invalid diff.renames of the repository is FAILED as IllegalArgumentException")
    void invalidRenameConfiguration(@InMemory Repository repository) {
        var path = TestCommits.name();
        var commit = write(repository, 0, List.of(), put(path, text(line()))).id();
        repository.getConfig().setString("diff", null, "renames", "neither-a-boolean-nor-copy");

        assertEquals(GitResult.of(GitOutcome.FAILED, "IllegalArgumentException"),
                reader.blame(repository, commit, path, null), "JGit's DiffConfig refuses the value");
    }

    /**
     * JGit 8.0.0 {@code Candidate.loadText} asks for the attributes of the path in the commit it loads
     * ({@code LfsFactory.getAttributesForPath}), and {@code TreeWalk.getAttributes} wraps a failed read of
     * {@code .gitattributes} into the unchecked {@code JGitInternalException}.
     */
    @Test
    @DisplayName("GDR-CORE-18: a .gitattributes of the commit whose blob is missing is FAILED, no exception")
    void unreadableAttributes(@InMemory Repository repository) throws Exception {
        var path = TestCommits.name();
        ObjectId commit;
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            ObjectId missing = inserter.idFor(Constants.OBJ_BLOB, line().getBytes(StandardCharsets.UTF_8));
            var tree = new TreeFormatter();
            // git sorts the entry before a name of letters
            tree.append(Constants.DOT_GIT_ATTRIBUTES, FileMode.REGULAR_FILE, missing);
            tree.append(path, FileMode.REGULAR_FILE,
                    inserter.insert(Constants.OBJ_BLOB, text(line()).getBytes(StandardCharsets.UTF_8)));
            var builder = new CommitBuilder();
            var ident = new PersonIdent(TestCommits.name(), TestCommits.name() + "@example.invalid");
            builder.setTreeId(inserter.insert(tree));
            builder.setAuthor(ident);
            builder.setCommitter(ident);
            builder.setMessage(InCoreWriterTest.message());
            commit = inserter.insert(builder);
            inserter.flush();
        }

        var result = assertDoesNotThrow(() -> reader.blame(repository, commit.name(), path, null),
                "the blame throws nothing");

        assertEquals(GitResult.of(GitOutcome.FAILED, "JGitInternalException"), result,
                "the unreadable attributes are a failed read");
    }

    @Test
    @DisplayName("GDR-CORE-18: an executable file is blamed like a regular one, a file of many lines line by line")
    void executableAndLong(@InMemory Repository repository) {
        var path = TestCommits.name();
        int count = 300;
        var content = text(IntStream.range(0, count).mapToObj(_ -> line()).toArray(String[]::new));
        var commit = write(repository, 0, List.of(),
                new GitTreeEdit.Put(path, content.getBytes(StandardCharsets.UTF_8), GitTreeEdit.Mode.EXECUTABLE_FILE));

        var blamed = Objects.requireNonNull(reader.blame(repository, commit.id(), path, null).value());

        assertEquals(IntStream.rangeClosed(1, count).mapToObj(number -> commit.line(number, path)).toList(), blamed,
                "every line of the executable file");
    }

    @Test
    @DisplayName("null arguments are refused, a line requires its components")
    void nullArguments(@InMemory Repository repository) {
        var path = TestCommits.name();
        var commit = write(repository, 0, List.of(), put(path, text(line())));
        var identity = commit.author();
        var when = commit.committedAt();

        var id = commit.id();

        assertAll(Stream.<Executable>of(
                () -> reader.blame(nullValue(), id, path, null),
                () -> reader.blame(repository, nullValue(), path, null),
                () -> reader.blame(repository, id, nullValue(), null),
                () -> new BlameLine(1, nullValue(), id, identity, when),
                () -> new BlameLine(1, path, nullValue(), identity, when),
                () -> new BlameLine(1, path, id, nullValue(), when),
                () -> new BlameLine(1, path, id, identity, nullValue()))
                .<Executable>map(call -> () -> assertThrows(NullPointerException.class, call, "null is rejected")));
    }

    /** Passes {@code null} where the signature forbids it, to exercise the null checks. */
    @SuppressWarnings("unchecked")
    private static <T> T nullValue() {
        return (T) null;
    }
}
