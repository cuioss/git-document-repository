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
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;


import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.core.RepositoryReader.ChangeType;
import de.cuioss.git.document.core.RepositoryReader.PathChange;
import de.cuioss.git.document.testing.InMemory;
import de.cuioss.git.document.testing.MalformedObjects;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.lib.TreeFormatter;
import org.eclipse.jgit.revwalk.RevTree;
import org.eclipse.jgit.revwalk.RevWalk;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The edits of a save, built from the paths the draft changed (GDR-STORE-3): each added or modified path is read from
 * the draft tree with its mode and object id, a gitlink among them ends the save as {@link StoreOutcome#MALFORMED}
 * before any blob of the draft is read, and a put keeps the mode the draft holds the path in.
 * <p>
 * Names and contents are generated; the trees are written with JGit 7.8.1 into the in-memory fixture of
 * {@code git-testing}.
 */
@EnableGeneratorController
@DisplayName("SaveTrees.edits (GDR-STORE-3)")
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

    private static RevTree parseTree(Repository repository, ObjectId tree) throws IOException {
        try (RevWalk walk = new RevWalk(repository)) {
            return walk.parseTree(tree);
        }
    }

    @Test
    @DisplayName("a put keeps the mode the draft holds each path in; a deleted path is a delete")
    void putsKeepTheModeOfTheDraft(@InMemory Repository repository) throws IOException {
        var executable = name("a");
        var symlink = name("b");
        var regular = name("c");
        var deleted = name("d");
        byte[] executableContent = content();
        byte[] symlinkContent = content();
        byte[] regularContent = content();
        ObjectId tree;
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            var formatter = new TreeFormatter();
            formatter.append(executable, FileMode.EXECUTABLE_FILE,
                    inserter.insert(Constants.OBJ_BLOB, executableContent));
            formatter.append(symlink, FileMode.SYMLINK, inserter.insert(Constants.OBJ_BLOB, symlinkContent));
            formatter.append(regular, FileMode.REGULAR_FILE, inserter.insert(Constants.OBJ_BLOB, regularContent));
            tree = inserter.insert(formatter);
            inserter.flush();
        }
        List<PathChange> changed = List.of(new PathChange(executable, ChangeType.ADDED),
                new PathChange(symlink, ChangeType.MODIFIED), new PathChange(regular, ChangeType.ADDED),
                new PathChange(deleted, ChangeType.DELETED));

        var result = SaveTrees.edits(repository, changed, parseTree(repository, tree));

        assertTrue(result.isOk(), () -> "accepted: " + result.detail());
        List<GitTreeEdit> edits = Objects.requireNonNull(result.value());
        var executablePut = assertInstanceOf(GitTreeEdit.Put.class, edits.get(0), "the executable file");
        var symlinkPut = assertInstanceOf(GitTreeEdit.Put.class, edits.get(1), "the symbolic link");
        var regularPut = assertInstanceOf(GitTreeEdit.Put.class, edits.get(2), "the regular file");
        assertAll(
                () -> assertEquals(4, edits.size(), "one edit per changed path, in their order"),
                () -> assertEquals(GitTreeEdit.Mode.EXECUTABLE_FILE, executablePut.mode(), "stays executable"),
                () -> assertArrayEquals(executableContent, executablePut.content(), "its content"),
                () -> assertEquals(GitTreeEdit.Mode.SYMLINK, symlinkPut.mode(), "stays a symbolic link"),
                () -> assertArrayEquals(symlinkContent, symlinkPut.content(), "its target"),
                () -> assertEquals(GitTreeEdit.Mode.REGULAR_FILE, regularPut.mode(), "stays a regular file"),
                () -> assertArrayEquals(regularContent, regularPut.content(), "its content"),
                () -> assertEquals(new GitTreeEdit.Delete(deleted), edits.get(3), "the delete"));
    }

    @Test
    @DisplayName("a file whose raw mode is 100666 is put as the regular file findMode reads it as")
    void rawRegularModeIsPutAsARegularFile(@InMemory Repository repository) throws IOException {
        var path = name("a");
        byte[] content = content();
        var tree = MalformedObjects.rawModeTree(repository, path, 0100666, insertBlob(repository, content));

        var result = SaveTrees.edits(repository, List.of(new PathChange(path, ChangeType.MODIFIED)),
                parseTree(repository, tree));

        assertTrue(result.isOk(), () -> "accepted: " + result.detail());
        var put = assertInstanceOf(GitTreeEdit.Put.class, Objects.requireNonNull(result.value()).getFirst(), "a put");
        assertAll(
                () -> assertEquals(GitTreeEdit.Mode.REGULAR_FILE, put.mode(), "the mode the Put received before"),
                () -> assertArrayEquals(content, put.content(), "its content"));
    }

    @Test
    @DisplayName("a gitlink ends the edits as MALFORMED before any blob of the draft is read")
    void gitlinkIsRefusedBeforeAnyBlobIsRead(@InMemory Repository repository) throws IOException {
        var file = name("a");
        var gitlink = name("b");
        ObjectId tree;
        try (ObjectInserter inserter = repository.newObjectInserter(); var ids = new ObjectInserter.Formatter()) {
            var formatter = new TreeFormatter();
            // the blob of the file is never inserted: reading it would end the edits with MissingObjectException
            formatter.append(file, FileMode.REGULAR_FILE, ids.idFor(Constants.OBJ_BLOB, content()));
            formatter.append(gitlink, FileMode.GITLINK, ids.idFor(Constants.OBJ_BLOB, content()));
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
