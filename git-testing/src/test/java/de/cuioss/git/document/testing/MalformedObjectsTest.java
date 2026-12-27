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
package de.cuioss.git.document.testing;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.git.document.testing.MalformedObjects.TreeCut;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.eclipse.jgit.dircache.DirCache;
import org.eclipse.jgit.errors.DirCacheNameConflictException;
import org.eclipse.jgit.errors.IncorrectObjectTypeException;
import org.eclipse.jgit.errors.InvalidObjectIdException;
import org.eclipse.jgit.errors.LargeObjectException;
import org.eclipse.jgit.internal.storage.dfs.InMemoryRepository;
import org.eclipse.jgit.lib.CommitBuilder;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.ObjectReader;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.treewalk.TreeWalk;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * Each shape of {@link MalformedObjects} raises, on a raw JGit 8.0.0.202612020050-r read, the exception its Javadoc
 * names, so a JGit that stops failing on a shape turns this test red. Names are generated.
 */
@HermeticGitConfiguration
@EnableGeneratorController
@DisplayName("MalformedObjects: each shape fails a raw JGit read")
class MalformedObjectsTest {

    private static String word() {
        return Generators.letterStrings(3, 16).next();
    }

    private static RevCommit parse(Repository repository, ObjectId id) throws IOException {
        try (var walk = new RevWalk(repository)) {
            return walk.parseCommit(id);
        }
    }

    /** Walks the tree recursively and reads the object id of every entry. */
    private static void walkTree(Repository repository, ObjectId tree) throws IOException {
        try (var walk = new TreeWalk(repository)) {
            walk.addTree(tree);
            walk.setRecursive(true);
            while (walk.next()) {
                walk.getObjectId(0);
            }
        }
    }

    @Test
    @DisplayName("A commit whose tree line is no object id fails the commit parse with InvalidObjectIdException")
    void invalidTreeId(@InMemory Repository repository) throws Exception {
        var id = MalformedObjects.invalidTreeIdCommit(repository);

        assertThrows(InvalidObjectIdException.class, () -> parse(repository, id));
    }

    @Test
    @DisplayName("A commit whose parent line is no object id fails the commit parse with InvalidObjectIdException")
    void invalidParentId(@InMemory Repository repository) throws Exception {
        var id = MalformedObjects.invalidParentIdCommit(repository, MalformedObjects.emptyTree(repository));

        assertThrows(InvalidObjectIdException.class, () -> parse(repository, id));
    }

    @Test
    @DisplayName("A commit ending after its tree line fails the commit parse with ArrayIndexOutOfBoundsException")
    void endsAfterTreeLine(@InMemory Repository repository) throws Exception {
        var id = MalformedObjects.endsAfterTreeLineCommit(repository, MalformedObjects.emptyTree(repository));

        assertThrows(ArrayIndexOutOfBoundsException.class, () -> parse(repository, id));
    }

    @Test
    @DisplayName("A commit whose parent line names its tree fails the commit parse with ClassCastException")
    void parentIsItsTree(@InMemory Repository repository) throws Exception {
        var id = MalformedObjects.parentIsItsTreeCommit(repository, MalformedObjects.emptyTree(repository));

        assertThrows(ClassCastException.class, () -> parse(repository, id));
    }

    @Test
    @DisplayName("A commit whose tree line names a blob parses, its tree read fails with IncorrectObjectTypeException")
    void treeIsBlob(@InMemory Repository repository) throws Exception {
        var tree = parse(repository, MalformedObjects.treeIsBlobCommit(repository)).getTree();

        assertThrows(IncorrectObjectTypeException.class, () -> walkTree(repository, tree));
    }

    @ParameterizedTest(name = "cut {0}")
    @EnumSource(TreeCut.class)
    @DisplayName("A truncated tree fails a tree walk with ArrayIndexOutOfBoundsException")
    void truncatedTree(TreeCut cut, @InMemory Repository repository) throws Exception {
        var tree = MalformedObjects.truncatedTree(repository, word(), cut);

        assertThrows(ArrayIndexOutOfBoundsException.class, () -> walkTree(repository, tree));
    }

    @ParameterizedTest(name = "cut {0}")
    @EnumSource(TreeCut.class)
    @DisplayName("A root tree whose directory is truncated fails a recursive tree walk with ArrayIndexOutOfBounds")
    void truncatedDirectoryTree(TreeCut cut, @InMemory Repository repository) throws Exception {
        var tree = MalformedObjects.truncatedDirectoryTree(repository, word(), word(), cut);
        var commitTree = parse(repository, MalformedObjects.commit(repository, tree, word())).getTree();

        assertThrows(ArrayIndexOutOfBoundsException.class, () -> walkTree(repository, commitTree));
    }

    @Test
    @DisplayName("A repeating tree yields fanout + fanout^2 + ... entries on its levels")
    void repeatingTree(@InMemory Repository repository) throws Exception {
        int fanout = Generators.integers(2, 6).next();
        var tree = MalformedObjects.repeatingTree(repository, fanout, 3);
        int directories = 0;
        int files = 0;

        try (var walk = new TreeWalk(repository)) {
            walk.addTree(tree);
            while (walk.next()) {
                if (walk.isSubtree()) {
                    directories++;
                    walk.enterSubtree();
                } else {
                    files++;
                }
            }
        }

        assertEquals(fanout + fanout * fanout, directories, "the directories of the two upper levels");
        assertEquals(fanout * fanout * fanout, files, "the files of the last level");
    }

    @Test
    @DisplayName("A fan-out tree names the tree below it under two hex digits, a note leaf its blobs by hex numbers")
    void notesTrees(@InMemory Repository repository) throws Exception {
        var shortLeaf = MalformedObjects.noteLeafTree(repository, 17, 2);
        var longLeaf = MalformedObjects.noteLeafTree(repository, 17, 36);
        var fanOut = MalformedObjects.fanOutTree(repository, 17, longLeaf);

        assertAll(
                () -> assertEquals(List.of("00", "01", "02", "03", "04", "05", "06", "07", "08", "09", "0a", "0b",
                        "0c", "0d", "0e", "0f", "10"), names(repository, shortLeaf, false), "a leaf of short names"),
                () -> assertEquals("0".repeat(10) + "10" + "0".repeat(24), names(repository, longLeaf, false).getLast(),
                        "a long name holds the number in its eleventh and twelfth digit"),
                () -> assertEquals(17, names(repository, longLeaf, false).size(), "the files of a leaf"),
                () -> assertEquals(names(repository, shortLeaf, false), names(repository, fanOut, true),
                        "the directories of a fan-out tree"));
    }

    /** The names of the entries of a tree, all of them directories or none. */
    private static List<String> names(Repository repository, ObjectId tree, boolean directories) throws IOException {
        List<String> names = new ArrayList<>();
        try (var walk = new TreeWalk(repository)) {
            walk.addTree(tree);
            while (walk.next()) {
                assertEquals(directories, walk.isSubtree(), "the kind of the entry");
                names.add(walk.getNameString());
            }
        }
        return names;
    }

    @Test
    @DisplayName("A tree entry of raw mode 100666 keeps it as its raw mode and reads as a regular file")
    void rawModeTree(@InMemory Repository repository) throws Exception {
        var name = word();
        ObjectId blob;
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            blob = inserter.insert(Constants.OBJ_BLOB, word().getBytes(StandardCharsets.UTF_8));
            inserter.flush();
        }
        var tree = MalformedObjects.rawModeTree(repository, name, 0100666, blob);

        try (var walk = TreeWalk.forPath(repository, name, tree)) {
            assertNotNull(walk, "the entry is found");
            assertEquals(0100666, walk.getRawMode(0), "the raw mode as written");
            assertEquals(FileMode.REGULAR_FILE, walk.getFileMode(0), "the canonical mode");
            assertEquals(blob, walk.getObjectId(0), "the object the entry names");
        }
    }

    @Test
    @DisplayName("A tree with two files of one name is walked, and DirCache.read fails with IllegalStateException")
    void twoFilesOfOneName(@InMemory Repository repository) throws Exception {
        var name = word();
        var tree = MalformedObjects.twoFilesOfOneNameTree(repository, name);

        assertEquals(List.of(name, name), names(repository, tree, false), "a walk reads both entries");
        try (ObjectReader reader = repository.newObjectReader()) {
            var failure = assertThrows(IllegalStateException.class, () -> DirCache.read(reader, tree));
            assertAll(
                    () -> assertEquals(IllegalStateException.class, failure.getClass(), "the class itself"),
                    () -> assertTrue(failure.getMessage().contains(name), "the message holds the name"));
        }
    }

    @Test
    @DisplayName("A tree with a file and a directory of one name fails DirCache.read with DirCacheNameConflictException")
    void fileAndDirectoryOfOneName(@InMemory Repository repository) throws Exception {
        var name = word();
        var below = word();
        var tree = MalformedObjects.fileAndDirectoryOfOneNameTree(repository, name, below);

        assertDoesNotThrow(() -> walkTree(repository, tree), "a walk reads the tree");
        try (ObjectReader reader = repository.newObjectReader()) {
            var failure = assertThrows(DirCacheNameConflictException.class, () -> DirCache.read(reader, tree));
            assertAll(
                    () -> assertInstanceOf(IllegalStateException.class, failure, "a subclass"),
                    () -> assertTrue(failure.getMessage().contains(name + "/" + below),
                            "the message holds the paths"));
        }
    }

    @Test
    @DisplayName("A commit without an author line parses and has no author identity")
    void withoutAuthor(@InMemory Repository repository) throws Exception {
        var commit = parse(repository, MalformedObjects.withoutAuthorCommit(repository,
                MalformedObjects.emptyTree(repository)));

        assertNull(commit.getAuthorIdent(), "no author line, no author identity");
        assertNotNull(commit.getCommitterIdent(), "the committer line is well formed");
    }

    @Test
    @DisplayName("A commit without a committer line parses with commit time 0 and has no committer identity")
    void withoutCommitter(@InMemory Repository repository) throws Exception {
        var commit = parse(repository, MalformedObjects.withoutCommitterCommit(repository,
                MalformedObjects.emptyTree(repository)));

        assertNull(commit.getCommitterIdent(), "no committer line, no committer identity");
        assertEquals(0, commit.getCommitTime(), "no committer line, commit time 0");
        assertNotNull(commit.getAuthorIdent(), "the author line is well formed");
    }

    @Test
    @DisplayName("A commit whose committer line has no e-mail address parses and has no committer identity")
    void malformedCommitter(@InMemory Repository repository) throws Exception {
        var commit = parse(repository, MalformedObjects.malformedCommitterCommit(repository,
                MalformedObjects.emptyTree(repository)));

        assertNull(commit.getCommitterIdent(), "a committer line that is no identity");
        assertEquals(0, commit.getCommitTime(), "a committer line that is no identity, commit time 0");
        assertNotNull(commit.getAuthorIdent(), "the author line is well formed");
    }

    @Test
    @DisplayName("A commit whose committer seconds lie beyond Instant.MAX parses, its committer fails with DateTimeException")
    void committerOutOfRange(@InMemory Repository repository) throws Exception {
        var commit = parse(repository, MalformedObjects.committerOutOfRangeCommit(repository,
                MalformedObjects.emptyTree(repository)));

        assertThrows(DateTimeException.class, commit::getCommitterIdent);
    }

    @Test
    @DisplayName("A built commit with its committer time replaced parses, its committer fails with DateTimeException")
    void withCommitterOutOfRange(@InMemory Repository repository) throws Exception {
        var builder = new CommitBuilder();
        builder.setTreeId(MalformedObjects.emptyTree(repository));
        builder.setAuthor(MalformedObjects.builtAt(word()));
        builder.setCommitter(MalformedObjects.builtAt(word()));
        builder.setMessage(word());
        ObjectId id;
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            id = inserter.insert(Constants.OBJ_COMMIT, MalformedObjects.withCommitterOutOfRange(builder));
            inserter.flush();
        }
        var commit = parse(repository, id);

        assertThrows(DateTimeException.class, commit::getCommitterIdent);
    }

    @Test
    @DisplayName("A built commit at another committer time is refused")
    void withCommitterOutOfRangeRefusesAnotherTime(@InMemory Repository repository) throws Exception {
        var builder = new CommitBuilder();
        var other = new PersonIdent(word(), "", Instant.ofEpochSecond(1_000_000_000), ZoneOffset.UTC);
        builder.setTreeId(MalformedObjects.emptyTree(repository));
        builder.setAuthor(other);
        builder.setCommitter(other);
        builder.setMessage(word());

        assertThrows(IllegalArgumentException.class, () -> MalformedObjects.withCommitterOutOfRange(builder));
    }

    private static int largeSize() {
        return MalformedObjects.WALK_LOAD_LIMIT + Generators.integers(1, 4096).next();
    }

    @Test
    @DisplayName("A large commit streamed by its reader fails the commit parse with LargeObjectException")
    void largeCommit(@LocalRepository Repository repository) throws Exception {
        int size = largeSize();
        var id = MalformedObjects.largeCommit(repository, MalformedObjects.emptyTree(repository), size);

        assertDoesNotThrow(() -> parse(repository, id), "below the default threshold the commit is loaded");
        try (ObjectReader reader = repository.newObjectReader()) {
            reader.setStreamFileThreshold(size);
            try (var walk = new RevWalk(reader)) {
                assertThrows(LargeObjectException.class, () -> walk.parseCommit(id));
            }
        }
    }

    @Test
    @DisplayName("A large commit streamed by an in-memory object database fails the commit parse")
    void largeCommitInMemory(@InMemory Repository repository) throws Exception {
        int size = largeSize();
        var id = MalformedObjects.largeCommit(repository, MalformedObjects.emptyTree(repository), size);

        assertDoesNotThrow(() -> parse(repository, id), "below the default threshold the commit is loaded");
        ((InMemoryRepository) repository).getObjectDatabase().getReaderOptions().setStreamFileThreshold(size);
        assertThrows(LargeObjectException.class, () -> parse(repository, id));
    }

    @Test
    @DisplayName("A loose reference names a commit no reference update accepts")
    void writeLooseRef(@LocalRepository Repository repository) throws Exception {
        var id = MalformedObjects.invalidTreeIdCommit(repository);
        String ref = Constants.R_HEADS + word();

        MalformedObjects.writeLooseRef(repository, ref, id);

        var written = repository.exactRef(ref);
        assertNotNull(written, "the reference is written");
        assertEquals(id, written.getObjectId(), "the reference names the commit");
    }

    @Test
    @DisplayName("A loose reference cannot be written into a repository without a git directory")
    void writeLooseRefRefusesInMemory(@InMemory Repository repository) throws Exception {
        var id = MalformedObjects.invalidTreeIdCommit(repository);
        String ref = Constants.R_HEADS + word();

        assertThrows(IllegalArgumentException.class, () -> MalformedObjects.writeLooseRef(repository, ref, id));
    }

    @Test
    @DisplayName("A well-formed commit on malformed parents is written without a parse")
    void commitOnMalformedParent(@InMemory Repository repository) throws Exception {
        var tree = MalformedObjects.emptyTree(repository);
        var parent = MalformedObjects.invalidTreeIdCommit(repository);
        String message = word();

        var id = MalformedObjects.commit(repository, tree, message, parent);

        try (var walk = new RevWalk(repository)) {
            var commit = walk.parseCommit(id);
            assertEquals(tree, commit.getTree().getId(), "the commit holds the tree");
            assertEquals(parent, commit.getParent(0).getId(), "the commit names the malformed parent");
            assertTrue(commit.getFullMessage().startsWith(message), "the commit carries the message");
        }
    }
}
