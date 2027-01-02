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

import static java.nio.charset.StandardCharsets.US_ASCII;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicInteger;


import de.cuioss.git.document.testing.HermeticGitConfiguration;
import de.cuioss.git.document.testing.InMemory;
import de.cuioss.git.document.testing.MalformedObjects;
import de.cuioss.git.document.testing.MalformedObjects.TreeCut;
import de.cuioss.test.generator.Generators;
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
import org.eclipse.jgit.revwalk.RevWalk;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The read of a chain of notes commits by what each changed (GDR-CORE-10): every commit gives the notes a comparison
 * of {@link GitNotes#notes} of it and of the commit before gives, whatever the form of its tree, and only the
 * directories that differ are read.
 * <p>
 * The trees are built from their paths, so a test decides the fan-out of every note. Ids and blobs are generated; the
 * forms of a path are those of a notes tree and kept as literals.
 */
@EnableGeneratorController
@HermeticGitConfiguration
@DisplayName("NotesChain: a chain of notes commits is read by what differs (GDR-CORE-10)")
class NotesChainTest {

    private Repository repository;
    private ObjectInserter inserter;
    private Counting reader;
    private RevWalk walk;
    private NotesChain chain;
    private SortedMap<ObjectId, ObjectId> before;

    @BeforeEach
    void open(@InMemory Repository inMemory) {
        repository = inMemory;
        inserter = repository.newObjectInserter();
        reader = new Counting(repository.newObjectReader());
        walk = RepositoryReader.walk(repository);
        chain = new NotesChain(reader);
        before = new TreeMap<>();
    }

    @AfterEach
    void close() {
        walk.close();
        reader.close();
        inserter.close();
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

    private static String id() {
        return Generators.strings("0123456789abcdef", 40, 40).next();
    }

    private ObjectId blob() throws IOException {
        return inserter.insert(Constants.OBJ_BLOB, id().getBytes(US_ASCII));
    }

    /** The path of a note below the given number of fan-out directories. */
    private static String path(String id, int levels) {
        var path = new StringBuilder();
        for (int level = 0; level < levels; level++) {
            path.append(id, 2 * level, 2 * level + 2).append('/');
        }
        return path.append(id.substring(2 * levels)).toString();
    }

    /** Writes the tree of the given files, by path; two entries of a tree never share a name. */
    private ObjectId tree(Map<String, ObjectId> files) throws IOException {
        SortedMap<String, ObjectId> blobs = new TreeMap<>();
        SortedMap<String, Map<String, ObjectId>> directories = new TreeMap<>();
        files.forEach((path, blob) -> {
            int slash = path.indexOf('/');
            if (slash < 0) {
                blobs.put(path, blob);
            } else {
                directories.computeIfAbsent(path.substring(0, slash), _ -> new TreeMap<>())
                        .put(path.substring(slash + 1), blob);
            }
        });
        // the order of a tree: a directory is sorted as if its name ended with a slash
        SortedMap<String, ObjectId> entries = new TreeMap<>(blobs);
        for (var directory : directories.entrySet()) {
            entries.put(directory.getKey() + "/", tree(directory.getValue()));
        }
        var tree = new TreeFormatter();
        entries.forEach((name, object) -> tree.append(name.replace("/", ""),
                name.endsWith("/") ? FileMode.TREE : FileMode.REGULAR_FILE, object));
        return inserter.insert(tree);
    }

    /** Advances the chain to a commit of a tree, asserts the full comparison, and returns what the chain returned. */
    private SortedMap<ObjectId, ObjectId> advance(ObjectId tree, String step) throws IOException {
        inserter.flush();
        var commit = RepositoryReader.parseCommit(walk,
                MalformedObjects.commit(repository, tree, TestCommits.name()));
        SortedMap<ObjectId, ObjectId> after;
        try (ObjectReader full = repository.newObjectReader()) {
            after = GitNotes.notes(full, commit);
        }
        SortedMap<ObjectId, ObjectId> expected = new TreeMap<>(after);
        expected.entrySet().removeIf(note -> note.getValue().equals(before.get(note.getKey())));

        var changed = chain.advance(commit);

        assertAll(step,
                () -> assertEquals(expected, changed, "the notes a full comparison gives"),
                () -> assertEquals(List.copyOf(expected.keySet()), List.copyOf(changed.keySet()), "in their order"),
                () -> after.forEach((subject, note) -> assertEquals(note, chain.note(subject), "the note held")),
                () -> before.keySet().stream().filter(subject -> !after.containsKey(subject))
                        .forEach(subject -> assertNull(chain.note(subject), "a removed note")));
        before = after;
        return changed;
    }

    private SortedMap<ObjectId, ObjectId> advance(Map<String, ObjectId> files, String step) throws IOException {
        return advance(tree(files), step);
    }

    @Test
    @DisplayName("GDR-CORE-10: an added, a changed, a removed and a rewritten note, and a fan-out that was rearranged")
    void stepsOfOneChain() throws Exception {
        Map<String, ObjectId> notes = new TreeMap<>();
        for (int note = 0; note < 300; note++) {
            notes.put(id(), blob());
        }
        List<String> ids = List.copyOf(notes.keySet());
        String changed = ids.get(7);
        ObjectId original = notes.get(changed);

        assertEquals(300, advance(placed(notes, 1), "a first commit with many notes").size(), "every note is new");
        String added = id();
        notes.put(added, blob());
        assertEquals(1, advance(placed(notes, 1), "a note added").size(), "the added note");
        notes.put(changed, blob());
        assertEquals(1, advance(placed(notes, 1), "a note changed").size(), "the changed note");
        notes.remove(changed);
        assertEquals(0, advance(placed(notes, 1), "a note removed").size(), "nothing is proven");
        notes.put(changed, original);
        assertEquals(1, advance(placed(notes, 1), "the note written again").size(), "the note is new again");
        assertEquals(0, advance(placed(notes, 1), "the same tree").size(), "nothing changed");
        assertEquals(0, advance(placed(notes, 2), "a deeper fan-out").size(), "a moved note proves nothing new");
        assertEquals(0, advance(placed(notes, 0), "no fan-out").size(), "a moved note proves nothing new");
        notes.put(added, blob());
        notes.remove(ids.get(9));
        assertEquals(1, advance(placed(notes, 1), "rearranged, one changed and one removed").size(),
                "the changed note alone");
        assertEquals(0, advance(Map.of(), "every note removed").size(), "nothing is proven");
        assertEquals(notes.size(), advance(placed(notes, 1), "every note written again").size(), "all are new");
    }

    private static Map<String, ObjectId> placed(Map<String, ObjectId> notes, int levels) {
        Map<String, ObjectId> files = new TreeMap<>();
        notes.forEach((id, blob) -> files.put(path(id, levels), blob));
        return files;
    }

    /** A flat path beside a fan-out, and one fan-out in the hex digits of either case. */
    @ParameterizedTest(name = "the other path in upper case: {0}")
    @ValueSource(booleans = {false, true})
    @DisplayName("GDR-CORE-10: two paths that name one object are refused as in a full read, and the chain stays where it was")
    void twoPathsOfOneObject(boolean upperCase) throws Exception {
        String id = "ab" + Generators.strings("cdef", 38, 38).next();
        String other = upperCase ? path(id.toUpperCase(Locale.ROOT), 1) : id;
        ObjectId note = blob();
        Map<String, ObjectId> files = new TreeMap<>();
        files.put(path(id(), 1), blob());
        files.put(path(id, 1), note);

        // as the first commit of a chain
        assertTwoNotesRefused(files, other);
        advance(files, "one path");
        // as a commit that adds the second path
        assertTwoNotesRefused(files, other);

        assertEquals(note, chain.note(ObjectId.fromString(id)), "the note of the commit before");
        files.remove(path(id, 1));
        files.put(other, blob());
        assertEquals(1, advance(files, "the object moved to the other path with another blob").size(), "goes on");
    }

    private void assertTwoNotesRefused(Map<String, ObjectId> files, String other) throws IOException {
        Map<String, ObjectId> twice = new TreeMap<>(files);
        twice.put(other, blob());
        ObjectId tree = tree(twice);
        inserter.flush();
        var commit = RepositoryReader.parseCommit(walk,
                MalformedObjects.commit(repository, tree, TestCommits.name()));
        assertAll(
                () -> assertThrows(CorruptObjectException.class, () -> GitNotes.notes(reader, commit), "the full read"),
                () -> assertThrows(CorruptObjectException.class, () -> chain.advance(commit), "the chain"));
    }

    @Test
    @DisplayName("GDR-CORE-10: entries that are no note, and a name that changes between a note and a directory")
    void entriesThatAreNoNote() throws Exception {
        String id = id();
        Map<String, ObjectId> files = new TreeMap<>();
        files.put(path(id, 1), blob());
        files.put("zz/" + id.substring(2), blob());
        files.put("readme", blob());
        advance(files, "beside entries that are no note");
        files.put("zz/" + id.substring(2), blob());
        files.put("readme", blob());
        assertEquals(0, advance(files, "entries that are no note changed").size(), "no note changed");
        files.remove(path(id, 1));
        files.put(id.substring(0, 2), blob());
        assertEquals(0, advance(files, "a file in place of a directory").size(), "no note");
        files.remove(id.substring(0, 2));
        files.put(path(id, 3), blob());
        assertEquals(1, advance(files, "a directory in place of the file").size(), "the note below it");
    }

    @Test
    @DisplayName("GDR-CORE-10: a generated chain gives the full comparison at every commit")
    void generatedChain() throws Exception {
        var steps = Generators.integers(0, 9);
        var levels = Generators.integers(0, 3);
        Map<String, ObjectId> files = new TreeMap<>();
        List<String> ids = new ArrayList<>();
        for (int commit = 0; commit < 120; commit++) {
            int step = steps.next();
            if (step < 5 || ids.isEmpty()) {
                // few first digits, so directories are shared
                ids.add("0" + Generators.strings("01", 1, 1).next() + id().substring(2));
                files.put(path(ids.getLast(), levels.next()), blob());
            } else {
                String id = ids.get(Generators.integers(0, ids.size() - 1).next());
                // removed from every level first: two paths of one id are malformed (twoPathsOfOneObject)
                for (int level = 0; level <= 3; level++) {
                    files.remove(path(id, level));
                }
                if (step > 5) {
                    files.put(path(id, levels.next()), blob());
                }
            }
            advance(files, "commit " + commit);
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2})
    @DisplayName("GDR-CORE-10: the trees read grow with the commits within the depth of the tree, not with the notes")
    void readsWhatDiffers(int levels) throws Exception {
        Map<String, ObjectId> notes = new TreeMap<>();
        for (int note = 0; note < 400; note++) {
            notes.put(id(), blob());
        }
        advance(placed(notes, levels), "many notes");
        reader.opened.set(0);
        int commits = 50;
        for (int commit = 0; commit < commits; commit++) {
            notes.put(id(), blob());
            advance(placed(notes, levels), "one more");
        }

        // the root and each fan-out directory on the way to the note, of the commit and of the one before
        int most = commits * 2 * (levels + 1);
        assertTrue(reader.opened.get() <= most, () -> reader.opened.get() + " trees, at most " + most);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @DisplayName("GDR-CORE-9: a malformed directory and a missing one are refused as in a full read, and the chain stays where it was")
    void unreadableDirectory(boolean missing) throws Exception {
        String id = id();
        ObjectId note = blob();
        advance(Map.of(path(id, 1), note), "one note");
        ObjectId below = missing ? ObjectId.fromString(id())
                : MalformedObjects.truncatedTree(repository, TestCommits.name(), TreeCut.values()[0]);
        var root = new TreeFormatter();
        root.append(id.substring(0, 2), FileMode.TREE, below);
        ObjectId tree = inserter.insert(root);
        inserter.flush();
        var commit = RepositoryReader.parseCommit(walk,
                MalformedObjects.commit(repository, tree, TestCommits.name()));

        Class<? extends IOException> expected = missing ? MissingObjectException.class : CorruptObjectException.class;
        assertAll(
                () -> assertThrows(expected, () -> GitNotes.notes(reader, commit), "the full read"),
                () -> assertThrows(expected, () -> chain.advance(commit), "the chain"),
                () -> assertEquals(note, chain.note(ObjectId.fromString(id)), "the note of the commit before"));
        advance(Map.of(path(id, 2), blob()), "the chain goes on");
    }

    /**
     * JGit compares the end of the name of a directory as a slash, so {@code ab} and {@code ab/x} compare as equal
     * (JGit 8.0.0 {@code Paths.compare}). No walk enters the second one.
     */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @DisplayName("GDR-CORE-10: a directory whose name holds a slash never passes for the fan-out directory before it")
    void directoryWithASlashInItsName(boolean slashFirst) throws Exception {
        var id = ObjectId.fromString(id());
        var name = id.name().substring(0, 2);
        ObjectId below = MalformedObjects.rawModeTree(repository, id.name().substring(2),
                FileMode.REGULAR_FILE.getBits(), blob());
        var names = slashFirst ? List.of(name + "/x", name) : List.of(name, name + "/x");

        for (String directory : names) {
            var commit = RepositoryReader.parseCommit(walk, MalformedObjects.commit(repository,
                    MalformedObjects.rawModeTree(repository, directory, FileMode.TREE.getBits(), below),
                    TestCommits.name()));
            Map<ObjectId, ObjectId> full = GitNotes.notes(reader, commit);
            chain.advance(commit);

            assertEquals(full.get(id), chain.note(id), () -> "the note as a full read finds it below " + directory);
        }
    }

    @Test
    @DisplayName("GDR-CORE-9: the most notes are read, and a commit that adds one more is refused as in a full read")
    void limitOfTheNotes() throws Exception {
        ObjectId leaf = MalformedObjects.noteLeafTree(repository, 250, 36);
        ObjectId directory = MalformedObjects.fanOutTree(repository, 250, leaf);
        var full = RepositoryReader.parseCommit(walk, MalformedObjects.commit(repository,
                MalformedObjects.fanOutTree(repository, 16, directory), TestCommits.name()));
        // one note beside the sixteen directories of the first tree
        var root = new TreeFormatter();
        for (int name = 0; name < 16; name++) {
            root.append("%02x".formatted(name), FileMode.TREE, directory);
        }
        root.append("f".repeat(40), FileMode.REGULAR_FILE, blob());
        ObjectId tree = inserter.insert(root);
        inserter.flush();
        var above = RepositoryReader.parseCommit(walk,
                MalformedObjects.commit(repository, tree, TestCommits.name()));

        assertEquals(GitNotes.MAX_NOTES, chain.advance(full).size(), "the most notes");
        var refused = assertThrows(TreeTooLargeException.class, () -> chain.advance(above));

        assertEquals("notes tree: more than 1000000 notes", refused.getMessage());
    }
}
