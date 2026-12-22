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

import static de.cuioss.git.document.core.InCoreMergerTest.commit;
import static de.cuioss.git.document.core.InCoreMergerTest.executable;
import static de.cuioss.git.document.core.InCoreMergerTest.file;
import static de.cuioss.git.document.core.InCoreWriterTest.content;
import static de.cuioss.git.document.core.RepositoryReaderTest.expectedFiles;
import static de.cuioss.git.document.core.RepositoryReaderTest.snapshotFile;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;


import de.cuioss.git.document.core.InCoreMergerTest.Entry;
import de.cuioss.git.document.core.RepositoryReader.FileKind;
import de.cuioss.git.document.core.RepositoryReader.SnapshotFile;
import de.cuioss.git.document.testing.InMemory;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.eclipse.jgit.lib.CommitBuilder;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.lib.TreeFormatter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The tree listing with entry kinds and a path prefix (GDR-CORE-19) against the in-memory fixture of
 * {@code git-testing}: a symbolic link and a gitlink listed by their kind and never followed, a prefix that names one
 * entry or a directory and matches whole segments only, a prefix that selects nothing, and the refusal of a glob and of
 * a path that leaves the repository.
 */
@EnableGeneratorController
@DisplayName("RepositoryReader.snapshot: entry kinds and path prefix (GDR-CORE-19)")
class RepositoryReaderSnapshotTest {

    private final RepositoryReader reader = new RepositoryReader();

    private static List<SnapshotFile> files(GitResult<RepositoryReader.Snapshot> result) {
        assertEquals(GitOutcome.OK, result.outcome(), "the snapshot is read");
        return Objects.requireNonNull(result.value(), "the snapshot is read").files();
    }

    @Test
    @DisplayName("GDR-CORE-19: a symbolic link and a gitlink are listed by their kind with their object id, and never followed")
    void kinds(@InMemory Repository repository) throws Exception {
        ObjectId submoduleCommit = ObjectId.fromString("0123456789012345678901234567890123456789");
        var target = TestCommits.name();
        ObjectId tree;
        ObjectId regular;
        ObjectId link;
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            regular = inserter.insert(Constants.OBJ_BLOB, content().getBytes(StandardCharsets.UTF_8));
            link = inserter.insert(Constants.OBJ_BLOB, target.getBytes(StandardCharsets.UTF_8));
            var root = new TreeFormatter();
            root.append("a-file", FileMode.REGULAR_FILE, regular);
            root.append("b-executable", FileMode.EXECUTABLE_FILE, regular);
            root.append("c-link", FileMode.SYMLINK, link);
            // the commit a gitlink names is one of another repository: this one does not hold it
            root.append("d-submodule", FileMode.GITLINK, submoduleCommit);
            tree = inserter.insert(root);
            inserter.flush();
        }
        ObjectId commit = commitOf(repository, tree);

        var listed = files(reader.snapshot(repository, commit.name()));

        assertEquals(List.of(
                        new SnapshotFile("a-file", FileKind.REGULAR, regular.name()),
                        new SnapshotFile("b-executable", FileKind.EXECUTABLE, regular.name()),
                        new SnapshotFile("c-link", FileKind.SYMLINK, link.name()),
                        new SnapshotFile("d-submodule", FileKind.GITLINK, submoduleCommit.name())), listed,
                "every entry with its kind; the absent submodule commit is not read");
    }

    @Test
    @DisplayName("GDR-CORE-19: only a regular and an executable file are files with content of their own")
    void isFile() {
        assertAll(
                () -> assertTrue(FileKind.REGULAR.isFile(), "a regular file"),
                () -> assertTrue(FileKind.EXECUTABLE.isFile(), "an executable file"),
                () -> assertFalse(FileKind.SYMLINK.isFile(), "a symbolic link"),
                () -> assertFalse(FileKind.GITLINK.isFile(), "a gitlink"));
    }

    @Test
    @DisplayName("GDR-CORE-19: a prefix selects one entry, or every entry below a directory, by whole segments")
    void prefix(@InMemory Repository repository) throws Exception {
        var directory = "src";
        var nested = directory + "/main";
        Map<String, Entry> below = Map.of(
                directory + "/a.txt", file(),
                nested + "/b.txt", executable(content()),
                nested + "/deep/c.txt", new Entry(FileMode.SYMLINK, TestCommits.name()));
        Map<String, Entry> beside = Map.of(
                // names that start with the prefix without being below it
                "src2/d.txt", file(),
                "srcfile", file(),
                "other/src/e.txt", file());
        var all = InCoreMergerTest.with(below, beside);
        var commit = commit(repository, all).name();

        assertAll(
                () -> assertEquals(expectedFiles(all), files(reader.snapshot(repository, commit, null)),
                        "no prefix lists every entry"),
                () -> assertEquals(expectedFiles(all), files(reader.snapshot(repository, commit)),
                        "the two-argument form lists every entry"),
                () -> assertEquals(expectedFiles(below), files(reader.snapshot(repository, commit, directory)),
                        "a directory selects every entry below it, and no name that only starts like it"),
                () -> assertEquals(expectedFiles(Map.of(
                        nested + "/b.txt", all.get(nested + "/b.txt"),
                        nested + "/deep/c.txt", all.get(nested + "/deep/c.txt"))),
                        files(reader.snapshot(repository, commit, nested)), "a nested directory"),
                () -> assertEquals(List.of(snapshotFile("srcfile", all.get("srcfile"))),
                        files(reader.snapshot(repository, commit, "srcfile")), "the path of one entry"),
                () -> assertEquals(List.of(snapshotFile(nested + "/deep/c.txt", all.get(nested + "/deep/c.txt"))),
                        files(reader.snapshot(repository, commit, nested + "/deep/c.txt")),
                        "the path of one nested entry, a symbolic link listed and not followed"),
                () -> assertEquals(List.of(), files(reader.snapshot(repository, commit, "sr")),
                        "a part of a segment selects nothing"),
                () -> assertEquals(List.of(), files(reader.snapshot(repository, commit, TestCommits.name())),
                        "a prefix nothing is below gives an empty list"));
    }

    @Test
    @DisplayName("GDR-CORE-19: a snapshot with a prefix carries the commit and its root tree")
    void prefixKeepsCommitAndTree(@InMemory Repository repository) throws Exception {
        var directory = TestCommits.name();
        var commit = commit(repository, Map.of(directory + "/" + TestCommits.name(), file(),
                TestCommits.name(), file()));

        var whole = Objects.requireNonNull(reader.snapshot(repository, commit.name()).value());
        var part = Objects.requireNonNull(reader.snapshot(repository, commit.name(), directory).value());

        assertAll(
                () -> assertEquals(whole.commitId(), part.commitId(), "the commit"),
                () -> assertEquals(whole.treeId(), part.treeId(), "the root tree of the commit, not the directory's"),
                () -> assertEquals(1, part.files().size(), "the one entry below the directory"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"*", "src/*", "*.txt", "src/?.txt", "src/[ab].txt", "s[r]c", "", " ", "/src", "src/",
            "src//a.txt", "..", "../src", "src/..", "src/../other", ".", "./src", "src/./a.txt"})
    @DisplayName("GDR-CORE-19: a glob and a path outside the path rule are refused before anything is read")
    void refusedPrefix(String prefix, @InMemory Repository repository) throws Exception {
        var commit = commit(repository, Map.of("src/a.txt", file(), "other", file())).name();
        var refused = GitResult.<RepositoryReader.Snapshot>of(GitOutcome.NOT_FOUND, "pathPrefix: not a valid path");

        assertAll(
                () -> assertEquals(refused, reader.snapshot(repository, commit, prefix), "the prefix is refused"),
                () -> assertEquals(refused, reader.snapshot(repository, TestCommits.name(), prefix),
                        "before the revision is resolved"));
    }

    @Test
    @DisplayName("GDR-CORE-11: a revision that names nothing is refused with a valid prefix too")
    void refusedRevision(@InMemory Repository repository) {
        assertEquals(GitResult.of(GitOutcome.NOT_FOUND, "revision: not found"),
                reader.snapshot(repository, TestCommits.name(), TestCommits.name()), "an unknown revision");
    }

    @Test
    @DisplayName("null arguments are refused, a null prefix is none")
    void nullArguments(@InMemory Repository repository) throws Exception {
        var commit = commit(repository, Map.of(TestCommits.name(), file())).name();

        Executable noRepository = () -> reader.snapshot(nullValue(), commit, null);
        Executable noRevision = () -> reader.snapshot(repository, nullValue(), null);

        assertAll(
                () -> assertThrows(NullPointerException.class, noRepository, "a null repository is rejected"),
                () -> assertThrows(NullPointerException.class, noRevision, "a null revision is rejected"),
                () -> assertEquals(GitOutcome.OK, reader.snapshot(repository, commit, null).outcome(),
                        "a null prefix is none"));
    }

    private static ObjectId commitOf(Repository repository, ObjectId tree) throws IOException {
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            var commit = new CommitBuilder();
            commit.setTreeId(tree);
            commit.setAuthor(InCoreWriterTest.person());
            commit.setCommitter(InCoreWriterTest.person());
            commit.setMessage(InCoreWriterTest.message());
            ObjectId id = inserter.insert(commit);
            inserter.flush();
            return id;
        }
    }

    /** Passes {@code null} where the signature forbids it, to exercise the null checks. */
    @ParameterizedTest(name = "[{index}] \"{0}\" is outside the path rule")
    @ValueSource(strings = {"", " ", "/src", "src/", "/", "src//a.txt", ".", "..", "./src", "src/.", "src/./a.txt",
            "../src", "src/..", "src/../a.txt"})
    @DisplayName("isRepositoryPath: a blank path, a leading or trailing separator and an empty, '.' or '..' segment break the rule")
    void outsideThePathRule(String path) {
        assertFalse(RepositoryReader.isRepositoryPath(path), "outside the rule");
    }

    @ParameterizedTest(name = "[{index}] \"{0}\" keeps the path rule")
    @ValueSource(strings = {"a", "src/a.txt", "src/main/a.txt", ".hidden", "src/.hidden", "a..b", "...", "src/a b",
            "*", "a\\b"})
    @DisplayName("isRepositoryPath: a name, a nested path and names with dots keep the rule, which reads the text only")
    void withinThePathRule(String path) {
        assertTrue(RepositoryReader.isRepositoryPath(path), "within the rule");
    }

    @Test
    @DisplayName("isRepositoryPath refuses a missing path")
    void pathRuleRefusesNull() {
        Executable noPath = () -> RepositoryReader.isRepositoryPath(nullValue());

        assertThrows(NullPointerException.class, noPath, "a null path is rejected");
    }

    @SuppressWarnings("unchecked")
    private static <T> T nullValue() {
        return (T) null;
    }
}
