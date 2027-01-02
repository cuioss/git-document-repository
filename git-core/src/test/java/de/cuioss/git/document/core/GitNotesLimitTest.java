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

import static de.cuioss.git.document.core.InCoreWriterTest.content;
import static de.cuioss.git.document.core.InCoreWriterTest.metadata;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicInteger;


import de.cuioss.git.document.testing.HermeticGitConfiguration;
import de.cuioss.git.document.testing.InMemory;
import de.cuioss.git.document.testing.MalformedObjects;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.eclipse.jgit.lib.AnyObjectId;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.ObjectLoader;
import org.eclipse.jgit.lib.ObjectReader;
import org.eclipse.jgit.lib.RefUpdate;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.lib.TreeFormatter;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The limit of a notes tree (GDR-CORE-9, GDR-CORE-10): {@link GitNotes#notes} reads a notes tree by its form within
 * {@link GitNotes#MAX_NOTES} notes, also one above the bound of a branch tree, and {@link GitNotes#write} refuses the
 * note that would pass the limit before the reference moves.
 * <p>
 * The trees are built from a few shared objects ({@link MalformedObjects#fanOutTree} over
 * {@link MalformedObjects#noteLeafTree}), so a tree of a million notes costs three objects. The sizes are literals,
 * being the contract.
 */
@EnableGeneratorController
@HermeticGitConfiguration
@DisplayName("GitNotes, the limit of a notes tree (GDR-CORE-9)")
class GitNotesLimitTest {

    /** The names of a full fan-out directory. */
    private static final int FULL = 256;

    private final GitNotes notes = new GitNotes(new ReferenceUpdater(new InCoreWriter()));

    /**
     * A notes tree of {@code roots * directories * leaves} notes below two levels of fan-out directories, as a commit.
     */
    private static ObjectId notesCommit(Repository repository, int roots, int directories, int leaves)
            throws IOException {
        ObjectId leaf = MalformedObjects.noteLeafTree(repository, leaves, Constants.OBJECT_ID_STRING_LENGTH - 4);
        ObjectId tree = MalformedObjects.fanOutTree(repository, roots,
                MalformedObjects.fanOutTree(repository, directories, leaf));
        return MalformedObjects.commit(repository, tree, TestCommits.name());
    }

    private static Map<ObjectId, ObjectId> read(Repository repository, ObjectReader reader, ObjectId commit)
            throws IOException {
        try (RevWalk walk = RepositoryReader.walk(repository)) {
            RevCommit parsed = RepositoryReader.parseCommit(walk, commit);
            return GitNotes.notes(reader, parsed);
        }
    }

    private static Map<ObjectId, ObjectId> read(Repository repository, ObjectId commit) throws IOException {
        try (ObjectReader reader = repository.newObjectReader()) {
            return read(repository, reader, commit);
        }
    }

    private static void setRef(Repository repository, String name, ObjectId commit) throws IOException {
        RefUpdate update = repository.updateRef(name);
        update.setNewObjectId(commit);
        update.forceUpdate();
    }

    /** A reader that counts the objects opened through it. */
    private static final class Counting extends ObjectReader.Filter {

        private final ObjectReader delegate;
        private final AtomicInteger opened = new AtomicInteger();

        Counting(ObjectReader delegate) {
            this.delegate = delegate;
        }

        @Override
        protected ObjectReader delegate() {
            return delegate;
        }

        @Override
        public ObjectLoader open(AnyObjectId objectId, int typeHint) throws IOException {
            opened.incrementAndGet();
            return super.open(objectId, typeHint);
        }
    }

    @Test
    @DisplayName("GDR-CORE-9: the notes of a tree above the bound of a branch tree are read")
    void readsAboveTheBoundOfABranchTree(@InMemory Repository repository) throws Exception {
        var commit = notesCommit(repository, 4, 201, 250);

        var read = read(repository, commit);

        try (ObjectReader reader = repository.newObjectReader(); RevWalk walk = RepositoryReader.walk(reader)) {
            var tree = RepositoryReader.parseCommit(walk, commit).getTree();
            assertAll(
                    () -> assertTrue(new TreeBound().exceededBy(reader, tree), "above the bound of a branch tree"),
                    () -> assertEquals(201_000, read.size(), "every note"),
                    () -> assertTrue(read.containsKey(ObjectId.fromString("03c8" + "0".repeat(10) + "f9" + "0".repeat(24))),
                            "the last note, by the path through its fan-out directories"));
        }
    }

    @Test
    @DisplayName("GDR-CORE-9: notes whose ids all have the same hash are read in a time that grows with their number")
    void idsOfOneHash(@InMemory Repository repository) throws Exception {
        // two levels of fan-out directories over 250 notes named in their last digits: 250,000 ids that agree in the
        // bytes JGit 8.0.0 AnyObjectId.hashCode() reads, which a hash map would compare with each other
        ObjectId leaf;
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            ObjectId note = inserter.insert(Constants.OBJ_BLOB, content().getBytes(UTF_8));
            var names = new TreeFormatter();
            for (int name = 0; name < 250; name++) {
                names.append("0".repeat(34) + HexFormat.of().toHexDigits((byte) name), FileMode.REGULAR_FILE, note);
            }
            leaf = inserter.insert(names);
            inserter.flush();
        }
        var commit = MalformedObjects.commit(repository, MalformedObjects.fanOutTree(repository, 4,
                MalformedObjects.fanOutTree(repository, 250, leaf)), TestCommits.name());

        var read = assertTimeoutPreemptively(Duration.ofSeconds(60), () -> read(repository, commit),
                "a hash map of these ids takes minutes");

        assertAll(
                () -> assertEquals(250_000, read.size(), "every note"),
                () -> assertEquals(1, read.keySet().stream().map(ObjectId::hashCode).distinct().count(),
                        "the ids share one hash"));
    }

    @Test
    @DisplayName("GDR-CORE-9: a notes tree of the most notes is read, and the note that would pass the limit is refused before the reference moves")
    void writeAboveTheLimitRefused(@InMemory Repository repository) throws Exception {
        var full = notesCommit(repository, 16, 250, 250);
        var notesRef = Constants.R_NOTES + TestCommits.name();
        setRef(repository, notesRef, full);
        var annotated = TestCommits.commit(repository, null);

        var written = notes.write(repository, notesRef, annotated.name(), content().getBytes(UTF_8), metadata(), 1);

        assertAll(
                () -> assertEquals(GitNotes.MAX_NOTES, read(repository, full).size(), "the most notes are read"),
                () -> assertEquals(GitOutcome.FAILED, written.outcome(), "one more is refused"),
                () -> assertEquals("TreeTooLargeException", written.detail(), "naming the exception"),
                () -> assertEquals(full, repository.exactRef(notesRef).getObjectId(), "the reference did not move"));
    }

    @Test
    @DisplayName("GDR-CORE-10: a note is written onto more notes than a branch tree may hold entries")
    void writesAboveTheBoundOfABranchTree(@InMemory Repository repository) throws Exception {
        var large = notesCommit(repository, 4, 201, 250);
        var notesRef = Constants.R_NOTES + TestCommits.name();
        setRef(repository, notesRef, large);
        var annotated = TestCommits.commit(repository, null);

        var written = notes.write(repository, notesRef, annotated.name(), content().getBytes(UTF_8), metadata(), 1);

        assertEquals(GitOutcome.OK, written.outcome(), "the bound of a branch tree does not apply");
        var read = read(repository, ObjectId.fromString(Objects.requireNonNull(written.value())));
        assertAll(
                () -> assertEquals(201_001, read.size(), "the notes with the new one"),
                () -> assertTrue(read.containsKey(annotated), "the new note"),
                () -> assertEquals(written.value(), repository.exactRef(notesRef).getObjectId().name(),
                        "the reference points at the new notes commit"));
    }

    @Test
    @DisplayName("GDR-CORE-10: only a blob whose path gives the 40 hex digits of an id is a note, and only a directory of two hex digits is entered")
    void formOfANotesTree(@InMemory Repository repository) throws Exception {
        String flat = "1".repeat(40);
        String lower = "a".repeat(38);
        String upper = "B".repeat(38);
        ObjectId blob;
        ObjectId root;
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            blob = inserter.insert(Constants.OBJ_BLOB, content().getBytes(UTF_8));
            var leaf = new TreeFormatter();
            leaf.append(lower, FileMode.REGULAR_FILE, blob);
            leaf.append(upper, FileMode.EXECUTABLE_FILE, blob);
            // 38 characters that are no hex digits, and 38 hex digits that name a directory
            leaf.append("g".repeat(38), FileMode.REGULAR_FILE, blob);
            ObjectId empty = inserter.insert(new TreeFormatter());
            leaf.append("c".repeat(38), FileMode.TREE, empty);
            ObjectId notesBelow = inserter.insert(leaf);
            var top = new TreeFormatter();
            top.append(flat, FileMode.REGULAR_FILE, blob);
            top.append("ab", FileMode.TREE, notesBelow);
            // not entered: a name that is no hex, one of a byte above ASCII, one of three digits
            top.append("zz", FileMode.TREE, notesBelow);
            top.append("\u00e9", FileMode.TREE, notesBelow);
            top.append("abc", FileMode.TREE, notesBelow);
            // two hex digits that name a file
            top.append("cd", FileMode.REGULAR_FILE, blob);
            root = inserter.insert(top);
            inserter.flush();
        }
        var commit = MalformedObjects.commit(repository, root, TestCommits.name());

        var read = read(repository, commit);

        assertEquals(Map.of(ObjectId.fromString(flat), blob, ObjectId.fromString("ab" + lower), blob,
                ObjectId.fromString("ab" + upper), blob), read, "the three notes, and nothing else");
    }

    @Test
    @DisplayName("GDR-CORE-9: a notes tree above the limit is refused, naming the limit and no path")
    void readAboveTheLimitRefused(@InMemory Repository repository) throws Exception {
        var above = notesCommit(repository, 17, 250, 250);

        var refused = assertThrows(TreeTooLargeException.class, () -> read(repository, above));

        assertEquals("notes tree: more than 1000000 notes", refused.getMessage());
    }

    @Test
    @DisplayName("GDR-CORE-9: a notes tree that names one subtree many times is refused after a bounded number of reads")
    void repeatedSubtreeRefusedWithinBoundedReads(@InMemory Repository repository) throws Exception {
        // 19 levels of full fan-out directories over 256 notes: 256^20 paths from 20 tree objects
        ObjectId tree = MalformedObjects.noteLeafTree(repository, FULL, 2);
        for (int level = 0; level < 19; level++) {
            tree = MalformedObjects.fanOutTree(repository, FULL, tree);
        }
        var commit = MalformedObjects.commit(repository, tree, TestCommits.name());

        try (var reader = new Counting(repository.newObjectReader())) {
            var refused = assertThrows(TreeTooLargeException.class, () -> read(repository, reader, commit));

            assertAll(
                    () -> assertEquals("notes tree: more than 1000000 notes", refused.getMessage()),
                    () -> assertTrue(reader.opened.get() <= GitNotes.MAX_NOTES + 1,
                            () -> "at most one tree for each entered directory, and the root: " + reader.opened.get()));
        }
    }

    @Test
    @DisplayName("GDR-CORE-9: a notes tree that names a subtree without a note many times is refused as well, and a directory of another name is not entered")
    void repeatedSubtreeWithoutNotesRefused(@InMemory Repository repository) throws Exception {
        // two levels of full fan-out directories over 100 files and 100 directories that are no notes
        ObjectId files = MalformedObjects.repeatingTree(repository, 100, 2);
        ObjectId tree = MalformedObjects.fanOutTree(repository, FULL, MalformedObjects.fanOutTree(repository, FULL,
                files));
        var commit = MalformedObjects.commit(repository, tree, TestCommits.name());

        try (var reader = new Counting(repository.newObjectReader())) {
            var refused = assertThrows(TreeTooLargeException.class, () -> read(repository, reader, commit));

            assertAll(
                    () -> assertEquals("notes tree: more than 1000000 entries that are no note", refused.getMessage()),
                    () -> assertTrue(reader.opened.get() <= GitNotes.MAX_NOTES + 1,
                            () -> "the directories r00 to r99 hold no note and are not read: " + reader.opened.get()));
        }
    }
}
