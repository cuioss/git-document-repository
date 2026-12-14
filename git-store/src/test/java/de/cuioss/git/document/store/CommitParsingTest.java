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

import static java.nio.charset.StandardCharsets.US_ASCII;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.time.DateTimeException;


import de.cuioss.git.document.testing.InMemory;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.eclipse.jgit.errors.CorruptObjectException;
import org.eclipse.jgit.errors.InvalidObjectIdException;
import org.eclipse.jgit.errors.MissingObjectException;
import org.eclipse.jgit.lib.CommitBuilder;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.treewalk.TreeWalk;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The conversions of {@link CommitParsing}, each on an object JGit 7.8.1 reads with an unchecked exception (checked
 * against the sources of {@code org.eclipse.jgit} 7.8.1.202611041320-r): a tree line that is no object id
 * ({@link InvalidObjectIdException}), a commit that ends after its tree line and a tree that ends inside an entry
 * ({@link ArrayIndexOutOfBoundsException}), a tree line naming an object the walk holds as a blob
 * ({@link ClassCastException}), and a committer time beyond {@link java.time.Instant#MAX} ({@link DateTimeException}).
 * Each becomes a {@link CorruptObjectException} that keeps the exception it replaces as its cause; a committer line
 * JGit cannot read has no exception to keep, and every other exception passes unchanged.
 */
@EnableGeneratorController
@DisplayName("CommitParsing")
class CommitParsingTest {

    private static String word() {
        return Generators.strings("abcdefghijklmnopqrstuvwxyz", 6, 16).next();
    }

    /** The id of an object no repository holds, a valid object id. */
    private static ObjectId unheldId() {
        return new ObjectInserter.Formatter().idFor(Constants.OBJ_BLOB, word().getBytes(US_ASCII));
    }

    private static ObjectId insert(Repository repository, int type, byte[] raw) throws IOException {
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            var id = inserter.insert(type, raw);
            inserter.flush();
            return id;
        }
    }

    @Test
    @DisplayName("A tree line that is no object id is corrupt, with the InvalidObjectIdException as its cause")
    void invalidObjectIdIsKept(@InMemory Repository repository) throws IOException {
        var id = MalformedObjects.invalidTreeIdCommit(repository);

        try (var walk = new RevWalk(repository)) {
            var thrown = assertThrows(CorruptObjectException.class, () -> CommitParsing.parseCommit(walk, id));

            assertInstanceOf(InvalidObjectIdException.class, thrown.getCause(), "the JGit exception is the cause");
        }
    }

    @Test
    @DisplayName("A commit that ends after its tree line is corrupt, with the ArrayIndexOutOfBoundsException as cause")
    void commitEndingInItsHeaderIsKept(@InMemory Repository repository) throws IOException {
        // JGit 7.8.1 RevCommit.parseCanonical reads the byte after the tree line to look for a parent line
        byte[] raw = ("tree " + unheldId().name() + "\n").getBytes(US_ASCII);
        var id = insert(repository, Constants.OBJ_COMMIT, raw);

        try (var walk = new RevWalk(repository)) {
            var thrown = assertThrows(CorruptObjectException.class, () -> CommitParsing.parse(walk, id, raw));

            assertInstanceOf(ArrayIndexOutOfBoundsException.class, thrown.getCause(),
                    "the JDK exception is the cause");
        }
    }

    @Test
    @DisplayName("A tree line naming an object the walk holds as a blob is corrupt, with the ClassCastException as cause")
    void classCastIsKept(@InMemory Repository repository) throws IOException {
        var blob = unheldId();
        byte[] raw = ("tree " + blob.name() + "\n\n").getBytes(US_ASCII);
        var id = insert(repository, Constants.OBJ_COMMIT, raw);

        try (var walk = new RevWalk(repository)) {
            // JGit 7.8.1 RevWalk.lookupTree casts the object the walk already holds unchecked
            walk.lookupBlob(blob);

            var thrown = assertThrows(CorruptObjectException.class, () -> CommitParsing.parse(walk, id, raw));

            assertInstanceOf(ClassCastException.class, thrown.getCause(), "the JDK exception is the cause");
        }
    }

    @Test
    @DisplayName("A committer time beyond Instant.MAX is corrupt, with the DateTimeException as its cause")
    void committerOutOfRangeIsKept(@InMemory Repository repository) throws IOException {
        var commit = new CommitBuilder();
        commit.setTreeId(insert(repository, Constants.OBJ_TREE, new byte[0]));
        commit.setAuthor(MalformedObjects.committedAt(word()));
        commit.setCommitter(MalformedObjects.committedAt(word()));
        commit.setMessage(word());
        byte[] raw = MalformedObjects.withCommitterOutOfRange(commit);
        var id = insert(repository, Constants.OBJ_COMMIT, raw);

        try (var walk = new RevWalk(repository)) {
            RevCommit parsed = CommitParsing.parse(walk, id, raw);

            var thrown = assertThrows(CorruptObjectException.class, () -> CommitParsing.committer(parsed));

            assertInstanceOf(DateTimeException.class, thrown.getCause(), "the JDK exception is the cause");
        }
    }

    @Test
    @DisplayName("A commit without a committer line is corrupt, with no cause, as there is no exception to keep")
    void missingCommitterHasNoCause(@InMemory Repository repository) throws IOException {
        byte[] raw = ("tree " + insert(repository, Constants.OBJ_TREE, new byte[0]).name() + "\n\n" + word())
                .getBytes(US_ASCII);
        var id = insert(repository, Constants.OBJ_COMMIT, raw);

        try (var walk = new RevWalk(repository)) {
            RevCommit parsed = CommitParsing.parse(walk, id, raw);

            var thrown = assertThrows(CorruptObjectException.class, () -> CommitParsing.committer(parsed));

            assertNull(thrown.getCause(), "no cause");
        }
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {MalformedObjects.ENDS_IN_ID, MalformedObjects.ENDS_IN_NAME})
    @DisplayName("A tree that ends inside an entry is corrupt, with the ArrayIndexOutOfBoundsException as its cause")
    void truncatedTreeIsKept(String shape, @InMemory Repository repository) throws IOException {
        var directory = word();
        var commitId = MalformedObjects.truncatedDirectoryCommit(repository, Constants.R_HEADS + word(), directory,
                word(), shape);

        try (var walk = new RevWalk(repository)) {
            var tree = CommitParsing.parseCommit(walk, commitId).getTree();

            var thrown = assertThrows(CorruptObjectException.class, () -> CommitParsing.read(tree, "tree", () -> {
                int entries = 0;
                try (var treeWalk = new TreeWalk(repository)) {
                    treeWalk.addTree(tree);
                    treeWalk.setRecursive(true);
                    while (treeWalk.next()) {
                        entries++;
                    }
                }
                return entries;
            }));

            assertInstanceOf(ArrayIndexOutOfBoundsException.class, thrown.getCause(),
                    "the JDK exception is the cause");
        }
    }

    @Test
    @DisplayName("A read that succeeds returns its result unchanged")
    void readReturnsTheResult() throws IOException {
        var result = word();

        assertSame(result, CommitParsing.read(unheldId(), "tree", () -> result));
    }

    @Test
    @DisplayName("An IOException and an unchecked exception the conversion does not name pass unchanged")
    void otherExceptionsPass() {
        var id = unheldId();
        var missing = new MissingObjectException(id, Constants.OBJ_TREE);
        var other = new IllegalStateException(word());

        assertAll(
                () -> assertSame(missing, assertThrows(MissingObjectException.class,
                        () -> CommitParsing.read(id, "tree", () -> {
                            throw missing;
                        })), "the IOException passes"),
                () -> assertSame(other, assertThrows(IllegalStateException.class,
                        () -> CommitParsing.read(id, "tree", () -> {
                            throw other;
                        })), "an unnamed unchecked exception passes"));
    }

    @Test
    @DisplayName("The converted exception names the object it was read at")
    void convertedExceptionNamesTheObject() {
        var id = unheldId();
        var cause = new ClassCastException(word());

        var corrupt = CommitParsing.corrupt(id, "commit", cause);

        assertAll(
                () -> assertSame(cause, corrupt.getCause(), "the cause"),
                () -> assertTrue(String.valueOf(corrupt.getMessage()).contains(id.name()), "the id is named"));
    }
}
