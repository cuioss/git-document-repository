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
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;


import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.core.RepositoryReader.ChangeType;
import de.cuioss.git.document.core.RepositoryReader.PathChange;
import de.cuioss.git.document.testing.InMemory;
import de.cuioss.git.document.testing.MalformedObjects;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.eclipse.jgit.dircache.DirCache;
import org.eclipse.jgit.dircache.DirCacheBuilder;
import org.eclipse.jgit.dircache.DirCacheEntry;
import org.eclipse.jgit.errors.MissingObjectException;
import org.eclipse.jgit.lib.CommitBuilder;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.lib.TreeFormatter;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevTree;
import org.eclipse.jgit.revwalk.RevWalk;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * The trees of a save (GDR-STORE-3, GDR-STORE-27): the edits built from the paths the draft changed, each added or
 * modified path a {@link GitTreeEdit.PutBlob} by the blob id and mode the draft holds, so no blob of the draft is read;
 * a gitlink among them ends the save as {@link StoreOutcome#MALFORMED}; the check whether edits leave a tip as it is,
 * the overlap check and the step's view, each of which treats a put by blob id as a put.
 * <p>
 * Names and contents are generated; the trees are written with JGit 8.0.0 into the in-memory fixture of
 * {@code git-testing}. A blob that is never inserted stands for one the save must not read: reading it would end the
 * call with a {@link MissingObjectException}.
 */
@EnableGeneratorController
@DisplayName("SaveTrees (GDR-STORE-3, GDR-STORE-27)")
class SaveTreesTest {

    private static String name(String first) {
        return first + Generators.strings("abcdefghijklmnopqrstuvwxyz", 8, 16).next();
    }

    private static byte[] content() {
        return Generators.letterStrings(16, 64).next().getBytes(StandardCharsets.UTF_8);
    }

    private static ObjectId insertBlob(Repository repository, byte[] content) throws IOException {
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            var id = inserter.insert(Constants.OBJ_BLOB, content);
            inserter.flush();
            return id;
        }
    }

    /** The id a blob of the content would have; nothing is written. */
    private static ObjectId idOf(byte[] content) {
        try (var ids = new ObjectInserter.Formatter()) {
            return ids.idFor(Constants.OBJ_BLOB, content);
        }
    }

    private static RevTree parseTree(Repository repository, ObjectId tree) throws IOException {
        try (RevWalk walk = new RevWalk(repository)) {
            return walk.parseTree(tree);
        }
    }

    /**
     * Writes a root commit of a tree with one file per entry, each a regular file, and parses it. A path with a slash
     * is a file in a subtree: the tree is built through an in-core {@link DirCache}, which writes every directory as a
     * tree of its own.
     */
    private static RevCommit commit(Repository repository, Map<String, ObjectId> files) throws IOException {
        ObjectId tree;
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            DirCache index = DirCache.newInCore();
            DirCacheBuilder builder = index.builder();
            files.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(file -> {
                var entry = new DirCacheEntry(file.getKey());
                entry.setFileMode(FileMode.REGULAR_FILE);
                entry.setObjectId(file.getValue());
                builder.add(entry);
            });
            builder.finish();
            tree = index.writeTree(inserter);
            inserter.flush();
        }
        return commitOf(repository, tree);
    }

    /**
     * Writes a root commit of a tree with one regular file at the root through a {@link TreeFormatter}, and parses
     * it. Unlike the {@link DirCacheEntry} of {@link #commit}, which JGit 8.0.0 checks with the path checker of the
     * host ({@code SystemReader.checkPath}, safe for Windows on a Windows host), the formatter checks no name, so a
     * name the host refuses can be written on every host.
     */
    private static RevCommit commitUnchecked(Repository repository, String path, ObjectId blob) throws IOException {
        ObjectId tree;
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            var formatter = new TreeFormatter();
            formatter.append(path, FileMode.REGULAR_FILE, blob);
            tree = inserter.insert(formatter);
            inserter.flush();
        }
        return commitOf(repository, tree);
    }

    /** Writes a root commit of a tree and parses it. */
    private static RevCommit commitOf(Repository repository, ObjectId tree) throws IOException {
        ObjectId commitId;
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            var commit = new CommitBuilder();
            commit.setTreeId(tree);
            var ident = new PersonIdent(name("a"), name("b") + "@example.org");
            commit.setAuthor(ident);
            commit.setCommitter(ident);
            commit.setMessage(name("m"));
            commitId = inserter.insert(commit);
            inserter.flush();
        }
        try (RevWalk walk = new RevWalk(repository)) {
            return walk.parseCommit(commitId);
        }
    }

    @Nested
    @DisplayName("edits")
    class Edits {

        @Test
        @DisplayName("every added or modified path is a put by its blob id in the mode of the draft, no blob read")
        void putsByIdKeepTheModeOfTheDraft(@InMemory Repository repository) throws Exception {
            var executable = name("a");
            var symlink = name("b");
            var regular = name("c");
            var deleted = name("d");
            ObjectId executableId = idOf(content());
            ObjectId symlinkId = idOf(content());
            ObjectId regularId = idOf(content());
            ObjectId tree;
            try (ObjectInserter inserter = repository.newObjectInserter()) {
                var formatter = new TreeFormatter();
                // the blobs are never inserted: reading one would end the edits with MissingObjectException
                formatter.append(executable, FileMode.EXECUTABLE_FILE, executableId);
                formatter.append(symlink, FileMode.SYMLINK, symlinkId);
                formatter.append(regular, FileMode.REGULAR_FILE, regularId);
                tree = inserter.insert(formatter);
                inserter.flush();
            }
            List<PathChange> changed = List.of(new PathChange(executable, ChangeType.ADDED),
                    new PathChange(symlink, ChangeType.MODIFIED), new PathChange(regular, ChangeType.ADDED),
                    new PathChange(deleted, ChangeType.DELETED));

            var result = SaveTrees.edits(repository, changed, parseTree(repository, tree));

            assertTrue(result.isOk(), () -> "accepted: " + result.detail());
            List<GitTreeEdit> edits = Objects.requireNonNull(result.value());
            assertAll(
                    () -> assertEquals(4, edits.size(), "one edit per changed path, in their order"),
                    () -> assertEquals(new GitTreeEdit.PutBlob(executable, executableId.name(),
                            GitTreeEdit.Mode.EXECUTABLE_FILE), edits.getFirst(), "stays executable, by its id"),
                    () -> assertEquals(new GitTreeEdit.PutBlob(symlink, symlinkId.name(), GitTreeEdit.Mode.SYMLINK),
                            edits.get(1), "stays a symbolic link, by its id"),
                    () -> assertEquals(new GitTreeEdit.PutBlob(regular, regularId.name(),
                            GitTreeEdit.Mode.REGULAR_FILE), edits.get(2), "stays a regular file, by its id"),
                    () -> assertEquals(new GitTreeEdit.Delete(deleted), edits.get(3), "the delete"));
        }

        @Test
        @DisplayName("a file whose raw mode is 100666 is put by id as the regular file findMode reads it as")
        void rawRegularModeIsPutAsARegularFile(@InMemory Repository repository) throws Exception {
            var path = name("a");
            ObjectId blob = insertBlob(repository, content());
            var tree = MalformedObjects.rawModeTree(repository, path, 0100666, blob);

            var result = SaveTrees.edits(repository, List.of(new PathChange(path, ChangeType.MODIFIED)),
                    parseTree(repository, tree));

            assertTrue(result.isOk(), () -> "accepted: " + result.detail());
            assertEquals(new GitTreeEdit.PutBlob(path, blob.name(), GitTreeEdit.Mode.REGULAR_FILE),
                    Objects.requireNonNull(result.value()).getFirst(), "a regular file by its id");
        }

        @Test
        @DisplayName("a gitlink ends the edits as MALFORMED")
        void gitlinkIsRefused(@InMemory Repository repository) throws Exception {
            var file = name("a");
            var gitlink = name("b");
            ObjectId tree;
            try (ObjectInserter inserter = repository.newObjectInserter()) {
                var formatter = new TreeFormatter();
                formatter.append(file, FileMode.REGULAR_FILE, idOf(content()));
                formatter.append(gitlink, FileMode.GITLINK, idOf(content()));
                tree = inserter.insert(formatter);
                inserter.flush();
            }
            List<PathChange> changed = List.of(new PathChange(file, ChangeType.ADDED),
                    new PathChange(gitlink, ChangeType.ADDED));

            var result = SaveTrees.edits(repository, changed, parseTree(repository, tree));

            assertAll(
                    () -> assertEquals(StoreOutcome.MALFORMED, result.outcome(), "the gitlink is refused"),
                    () -> assertEquals(ExplicitSave.GITLINK, result.detail(), "naming the class of the path only"));
        }
    }

    @Nested
    @DisplayName("leavesTreeAsItIs with a put by blob id")
    class LeavesTreeAsItIs {

        @Test
        @DisplayName("a put by id of the blob and mode the tip holds leaves the tree as it is")
        void sameBlobAndModeLeavesTheTree(@InMemory Repository repository) throws Exception {
            var path = name("a");
            ObjectId blob = insertBlob(repository, content());
            var tip = commit(repository, Map.of(path, blob));

            assertTrue(SaveTrees.leavesTreeAsItIs(repository, tip,
                    List.of(new GitTreeEdit.PutBlob(path, blob.name()))), "the same file by its id");
        }

        @Test
        @DisplayName("a put by id of another blob or another mode changes the tree")
        void otherBlobOrModeChangesTheTree(@InMemory Repository repository) throws Exception {
            var path = name("a");
            ObjectId blob = insertBlob(repository, content());
            var tip = commit(repository, Map.of(path, blob));
            ObjectId other = idOf(content());

            assertAll(
                    () -> assertFalse(SaveTrees.leavesTreeAsItIs(repository, tip,
                            List.of(new GitTreeEdit.PutBlob(path, other.name()))), "another blob"),
                    () -> assertFalse(SaveTrees.leavesTreeAsItIs(repository, tip,
                                    List.of(new GitTreeEdit.PutBlob(path, blob.name(), GitTreeEdit.Mode.EXECUTABLE_FILE))),
                            "another mode"));
        }

        @Test
        @DisplayName("a put by id whose path the commit writer refuses on Windows is never taken as unchanged")
        void unwritablePathIsNeverUnchanged(@InMemory Repository repository) throws Exception {
            // a name JGit 8.0.0 ObjectChecker refuses with setSafeForWindows(true): a reserved device name; the tip is
            // written without the host's path check, so the refusal is reached on every host
            var path = "aux";
            ObjectId blob = insertBlob(repository, content());
            var tip = commitUnchecked(repository, path, blob);

            assertFalse(SaveTrees.leavesTreeAsItIs(repository, tip,
                    List.of(new GitTreeEdit.PutBlob(path, blob.name()))), "the writer refuses the path");
        }
    }

    @Test
    @DisplayName("overlapping counts a put by blob id as a put")
    void putByIdOverlaps(@InMemory Repository repository) throws Exception {
        var file = name("a");
        var below = file + "/" + name("b");

        var overlapping = SaveTrees.overlapping(repository, List.of(
                new GitTreeEdit.PutBlob(file, idOf(content()).name()),
                new GitTreeEdit.PutBlob(below, idOf(content()).name())), null);

        assertEquals(List.of(file, below), overlapping, "a file and a file below it");
    }

    @Nested
    @DisplayName("the view of an attempt over a put by blob id")
    class ViewOverPutBlob {

        @Test
        @DisplayName("the content is the blob, read when asked; mode, paths, ids and modes are those of the put")
        void viewReadsThePutBlob(@InMemory Repository repository) throws Exception {
            var directory = name("d");
            var kept = directory + "/" + name("k");
            var put = directory + "/" + name("p");
            ObjectId keptBlob = insertBlob(repository, content());
            byte[] putContent = content();
            ObjectId putBlob = insertBlob(repository, putContent);
            var base = commit(repository, Map.of(kept, keptBlob));

            var view = new SaveTrees.View(repository, base,
                    List.of(new GitTreeEdit.PutBlob(put, putBlob.name(), GitTreeEdit.Mode.EXECUTABLE_FILE)));

            assertAll(
                    () -> assertArrayEquals(putContent, view.content(put).orElseThrow(), "the blob of the put"),
                    () -> assertEquals(Optional.of(GitTreeEdit.Mode.EXECUTABLE_FILE), view.mode(put), "its mode"),
                    () -> assertEquals(List.of(kept, put).stream().sorted().toList(), view.paths(directory),
                            "the base file and the put"),
                    () -> assertEquals(Map.of(kept, keptBlob.name(), put, putBlob.name()), view.blobIds(directory),
                            "the id the put carries"),
                    () -> assertEquals(Map.of(kept, GitTreeEdit.Mode.REGULAR_FILE, put,
                            GitTreeEdit.Mode.EXECUTABLE_FILE), view.modes(directory), "the mode the put carries"));
        }

        @Test
        @DisplayName("a put by id replaces a directory of the base and turns a file of the base into a directory")
        void putBlobReplacesAndNests(@InMemory Repository repository) throws Exception {
            var replacedDirectory = name("r");
            var belowReplaced = replacedDirectory + "/" + name("x");
            var formerFile = name("f");
            var belowFormerFile = formerFile + "/" + name("y");
            var base = commit(repository, Map.of(belowReplaced, insertBlob(repository, content()), formerFile,
                    insertBlob(repository, content())));

            var view = new SaveTrees.View(repository, base, List.of(
                    new GitTreeEdit.PutBlob(replacedDirectory, insertBlob(repository, content()).name()),
                    new GitTreeEdit.PutBlob(belowFormerFile, insertBlob(repository, content()).name())));

            assertAll(
                    () -> assertEquals(Optional.empty(), view.content(belowReplaced), "replaced by the file"),
                    () -> assertEquals(Optional.empty(), view.mode(belowReplaced), "no mode below the file"),
                    () -> assertEquals(Optional.empty(), view.content(formerFile), "now a directory"),
                    () -> assertEquals(Optional.empty(), view.mode(formerFile), "no mode of a directory"));
        }

        @Test
        @DisplayName("a put by id of a blob the clone does not hold surfaces as an UncheckedIOException when read")
        void missingBlobIsUnchecked(@InMemory Repository repository) {
            var path = name("a");
            var view = new SaveTrees.View(repository, null,
                    List.of(new GitTreeEdit.PutBlob(path, idOf(content()).name())));

            var thrown = assertThrows(UncheckedIOException.class, () -> view.content(path));

            assertInstanceOf(MissingObjectException.class, thrown.getCause(), "the blob is missing");
        }
    }
}
