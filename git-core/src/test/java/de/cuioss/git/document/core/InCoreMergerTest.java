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
import static de.cuioss.git.document.core.InCoreWriterTest.parse;
import static de.cuioss.git.document.core.InCoreWriterTest.person;
import static de.cuioss.git.document.core.InCoreWriterTest.refs;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.zip.DeflaterOutputStream;


import de.cuioss.git.document.core.RepositoryReader.PathEntry;
import de.cuioss.git.document.testing.CommitGraphs;
import de.cuioss.git.document.testing.GitGenerators;
import de.cuioss.git.document.testing.HermeticGitConfiguration;
import de.cuioss.git.document.testing.InMemory;
import de.cuioss.git.document.testing.LocalRepository;
import de.cuioss.git.document.testing.MalformedObjects;
import de.cuioss.git.document.testing.MalformedObjects.TreeCut;
import de.cuioss.test.generator.TypedGenerator;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.eclipse.jgit.dircache.DirCache;
import org.eclipse.jgit.dircache.DirCacheBuilder;
import org.eclipse.jgit.dircache.DirCacheEntry;
import org.eclipse.jgit.errors.CorruptObjectException;
import org.eclipse.jgit.errors.IncorrectObjectTypeException;
import org.eclipse.jgit.internal.storage.file.FileRepository;
import org.eclipse.jgit.lib.AnyObjectId;
import org.eclipse.jgit.lib.CommitBuilder;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.ObjectLoader;
import org.eclipse.jgit.lib.ObjectReader;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.lib.TagBuilder;
import org.eclipse.jgit.lib.TreeFormatter;
import org.eclipse.jgit.merge.MergeStrategy;
import org.eclipse.jgit.merge.ThreeWayMerger;
import org.eclipse.jgit.treewalk.TreeWalk;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * In-core merge at path level (GDR-CORE-6) against the in-memory and the local-repository fixtures of
 * {@code git-testing}: one-sided changes, the same change on both sides, a deletion on one side only and nested paths
 * merge clean; a content, file-mode, delete-modify, add-add and file-directory conflict is {@link
 * MergeResult.Conflicting} with exactly the expected paths; no merge writes a commit or moves a reference; an unknown,
 * abbreviated or tag id is not found, and more than one merge base is a conflict without paths.
 */
@HermeticGitConfiguration
@EnableGeneratorController
@DisplayName("InCoreMerger (GDR-CORE-6)")
class InCoreMergerTest {

    /** The length of a loose object's file name: the object id without its two-digit directory. */
    private static final int LOOSE_NAME_LENGTH = Constants.OBJECT_ID_STRING_LENGTH - 2;

    /** The side of the first tip of a conflict fixture. */
    private static final String OURS = "ours";

    /** The side of the second tip of a conflict fixture. */
    private static final String THEIRS = "theirs";

    /** Contents that must differ from each other and from generated base contents: distinct by construction. */
    private static final TypedGenerator<String> DISTINCT_CONTENTS = GitGenerators.distinctTexts();

    private final InCoreMerger merger = new InCoreMerger();

    /** A file of a fixture tree: its mode and its content. */
    record Entry(FileMode mode, String content) {
    }

    /** A regular file with generated content. */
    static Entry file() {
        return new Entry(FileMode.REGULAR_FILE, content());
    }

    static Entry file(String content) {
        return new Entry(FileMode.REGULAR_FILE, content);
    }

    /**
     * A regular file whose content is the name of its side and a distinct value: two sides never receive the same
     * content, and never the letters-only content a base file is generated with, however the generator draws.
     */
    static Entry sideFile(String side) {
        return file(side + "-" + DISTINCT_CONTENTS.next());
    }

    static Entry executable(String content) {
        return new Entry(FileMode.EXECUTABLE_FILE, content);
    }

    /** A generated nested path of three segments. */
    static String nestedPath() {
        return TestCommits.name() + "/" + TestCommits.name() + "/" + TestCommits.name();
    }

    /** A copy of the files with the changes applied and the deleted paths removed. */
    static Map<String, Entry> with(Map<String, Entry> files, Map<String, Entry> changes, String... deleted) {
        Map<String, Entry> result = new HashMap<>(files);
        result.putAll(changes);
        for (String path : deleted) {
            result.remove(path);
        }
        return result;
    }

    /**
     * Writes a commit whose tree holds exactly the files, through JGit's in-core {@link DirCache}, without moving any
     * reference.
     */
    static ObjectId commit(Repository repository, Map<String, Entry> files, ObjectId... parents)
            throws IOException {
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            DirCache index = DirCache.newInCore();
            DirCacheBuilder builder = index.builder();
            for (var file : new TreeMap<>(files).entrySet()) {
                var entry = new DirCacheEntry(file.getKey());
                entry.setFileMode(file.getValue().mode());
                entry.setObjectId(inserter.insert(Constants.OBJ_BLOB, file.getValue().content().getBytes(UTF_8)));
                builder.add(entry);
            }
            builder.finish();
            var commit = new CommitBuilder();
            commit.setTreeId(index.writeTree(inserter));
            commit.setParentIds(parents);
            commit.setAuthor(person());
            commit.setCommitter(person());
            commit.setMessage(InCoreWriterTest.message());
            var id = inserter.insert(commit);
            inserter.flush();
            return id;
        }
    }

    /** Reads every file of a tree with its mode and content. */
    private static Map<String, Entry> files(Repository repository, String treeId) throws IOException {
        Map<String, Entry> files = new HashMap<>();
        try (TreeWalk walk = new TreeWalk(repository)) {
            walk.addTree(ObjectId.fromString(treeId));
            walk.setRecursive(true);
            while (walk.next()) {
                files.put(walk.getPathString(), new Entry(walk.getFileMode(0),
                        new String(repository.open(walk.getObjectId(0)).getBytes(), UTF_8)));
            }
        }
        return files;
    }

    private MergeResult merge(Repository repository, ObjectId ours, ObjectId theirs) {
        return merger.merge(repository, ours.name(), theirs.name());
    }

    private static ByteBuffer path(String path) {
        return ByteBuffer.wrap(path.getBytes(UTF_8));
    }

    private static PathEntry entryAt(Repository repository, ObjectId commit, String path) throws IOException {
        try (ObjectReader reader = repository.newObjectReader()) {
            return RepositoryReader.findEntry(reader, path, parse(repository, commit.name()).getTree()).orElseThrow();
        }
    }

    /** Every file of the object database, loose objects and packs. */
    private static Set<Path> objectFiles(Repository repository) throws IOException {
        Path objects = repository.getDirectory().toPath().resolve(Constants.OBJECTS);
        try (Stream<Path> files = Files.walk(objects)) {
            return files.filter(Files::isRegularFile).collect(Collectors.toSet());
        }
    }

    /** The merge of trees alone, over a reader of its own. */
    private static InCoreMerger.Attempt attempt(Repository repository, @Nullable ObjectId base, ObjectId ours,
            ObjectId theirs) throws IOException {
        try (ObjectReader reader = repository.newObjectReader()) {
            return InCoreMerger.attempt(repository, reader, base, ours, theirs);
        }
    }

    /** Merges and asserts a clean merge whose tree holds exactly the expected files. */
    private void assertMerged(Repository repository, ObjectId ours, ObjectId theirs, Map<String, Entry> expected) {
        var result = merge(repository, ours, theirs);
        var merged = assertInstanceOf(MergeResult.Merged.class, result, "the merge is clean");
        assertAll(
                () -> assertEquals(GitOutcome.OK, merged.outcome(), "a clean merge is OK"),
                () -> assertEquals(Optional.empty(), merged.detail(), "a clean merge carries no detail"),
                () -> assertTrue(repository.getObjectDatabase().has(ObjectId.fromString(merged.treeId())),
                        "the merged tree is written"),
                () -> assertEquals(expected, files(repository, merged.treeId()),
                        "the merged tree holds exactly the expected files"));
    }

    /** Merges and asserts a conflict naming exactly the expected paths. */
    private void assertConflicting(Repository repository, ObjectId ours, ObjectId theirs, List<String> expected) {
        var result = merge(repository, ours, theirs);
        var conflicting = assertInstanceOf(MergeResult.Conflicting.class, result, "the merge conflicts");
        assertAll(
                () -> assertEquals(GitOutcome.CONFLICT, conflicting.outcome(), "a conflict is CONFLICT"),
                () -> assertEquals(expected.stream().sorted().toList(), conflicting.paths(),
                        "the conflicting paths are exactly the expected ones"));
    }

    @Nested
    @DisplayName("clean merges")
    class Clean {

        @Test
        @DisplayName("GDR-CORE-6: a change on each side is taken from that side")
        void oneSidedChanges(@InMemory Repository repository) throws Exception {
            var left = TestCommits.name();
            var right = TestCommits.name();
            var files = Map.of(left, file(), right, file());
            var base = commit(repository, files);
            var oursChange = Map.of(left, file());
            var theirsChange = Map.of(right, file());
            var ours = commit(repository, with(files, oursChange), base);
            var theirs = commit(repository, with(files, theirsChange), base);

            assertMerged(repository, ours, theirs, Map.of(left, oursChange.get(left), right, theirsChange.get(right)));
        }

        @Test
        @DisplayName("GDR-CORE-6: the same change on both sides merges clean")
        void sameChangeOnBothSides(@InMemory Repository repository) throws Exception {
            var path = TestCommits.name();
            var files = Map.of(path, file(), TestCommits.name(), file());
            var base = commit(repository, files);
            var change = Map.of(path, file());
            var ours = commit(repository, with(files, change), base);
            var theirs = commit(repository, with(files, change), base);

            assertMerged(repository, ours, theirs, with(files, change));
        }

        @Test
        @DisplayName("GDR-CORE-6: a delete on one side only merges clean, the path is absent")
        void deleteOnOneSide(@InMemory Repository repository) throws Exception {
            var deleted = TestCommits.name();
            var changed = TestCommits.name();
            var files = Map.of(deleted, file(), changed, file());
            var base = commit(repository, files);
            var theirsChange = Map.of(changed, file());
            var ours = commit(repository, with(files, Map.of(), deleted), base);
            var theirs = commit(repository, with(files, theirsChange), base);

            assertMerged(repository, ours, theirs, theirsChange);
        }

        @Test
        @DisplayName("GDR-CORE-6: changes in nested directories on each side merge clean")
        void nestedPaths(@InMemory Repository repository) throws Exception {
            var directory = TestCommits.name() + "/" + TestCommits.name();
            var left = directory + "/" + TestCommits.name();
            var right = directory + "/" + TestCommits.name();
            var files = Map.of(left, file(), right, file(), nestedPath(), file());
            var base = commit(repository, files);
            var oursChange = Map.of(left, file(), nestedPath(), file());
            var theirsChange = Map.of(right, file());
            var ours = commit(repository, with(files, oursChange), base);
            var theirs = commit(repository, with(files, theirsChange), base);

            assertMerged(repository, ours, theirs, with(with(files, oursChange), theirsChange));
        }

        @Test
        @DisplayName("GDR-CORE-6: two commits without a common ancestor merge against the empty tree")
        void noCommonAncestor(@InMemory Repository repository) throws Exception {
            var oursFiles = Map.of(TestCommits.name(), file());
            var theirsFiles = Map.of(TestCommits.name(), file());
            var ours = commit(repository, oursFiles);
            var theirs = commit(repository, theirsFiles);

            assertMerged(repository, ours, theirs, with(oursFiles, theirsFiles));
        }
    }

    /**
     * What a merge gives single files, asked for a merge another tool wrote, and what neither this question nor
     * {@code merge} leaves in the object database.
     */
    @Nested
    @DisplayName("the files a merge gives, written nowhere")
    class MergedFiles {

        @Test
        @DisplayName("GDR-CORE-6: a file changed on one side is taken from it, one equal on both sides from either, a deletion included")
        void cleanFiles(@InMemory Repository repository) throws Exception {
            var changed = TestCommits.name();
            var deleted = TestCommits.name();
            var both = TestCommits.name();
            var kept = TestCommits.name();
            var absent = TestCommits.name();
            var files = Map.of(changed, file(), deleted, file(), both, sideFile("base"), kept, file());
            var base = commit(repository, files);
            var same = sideFile("same");
            var oursFiles = with(files, Map.of(changed, file(), both, same));
            var ours = commit(repository, oursFiles, base);
            var theirsFiles = with(files, Map.of(both, same));
            theirsFiles.remove(deleted);
            var theirs = commit(repository, theirsFiles, base);

            var merged = mergedFiles(repository, ours, theirs, changed, deleted, both, kept, absent);

            assertEquals(Optional.of(Map.of(
                    path(changed), Set.of(entryAt(repository, ours, changed)),
                    path(deleted), Set.of(PathEntry.ABSENT),
                    path(both), Set.of(entryAt(repository, ours, both)),
                    path(kept), Set.of(entryAt(repository, base, kept)),
                    path(absent), Set.of(PathEntry.ABSENT))), merged);
        }

        @Test
        @DisplayName("GDR-CORE-6: a file against a directory of its name conflicts, the file below the directory is clean")
        void fileAgainstDirectory(@InMemory Repository repository) throws Exception {
            var name = TestCommits.name();
            var below = name + "/" + TestCommits.name();
            var files = Map.of(TestCommits.name(), file());
            var base = commit(repository, files);
            var ours = commit(repository, with(files, Map.of(name, file())), base);
            var theirs = commit(repository, with(files, Map.of(below, file())), base);

            var merged = mergedFiles(repository, ours, theirs, name, below);
            var mirrored = mergedFiles(repository, theirs, ours, name, below);

            var expected = Optional.of(Map.of(
                    path(name), Set.of(entryAt(repository, ours, name), PathEntry.ABSENT),
                    path(below), Set.of(entryAt(repository, theirs, below))));
            assertAll(
                    () -> assertEquals(expected, merged, "the file is ours"),
                    () -> assertEquals(expected, mirrored, "the file is theirs"),
                    () -> assertConflicting(repository, ours, theirs, List.of(name)));
        }

        @Test
        @DisplayName("GDR-CORE-6: a mode-only change on both sides is clean to one mode and a conflict to two")
        void modeOnlyChangeOnBothSides(@InMemory Repository repository) throws Exception {
            var name = TestCommits.name();
            var files = Map.of(name, file(), TestCommits.name(), file());
            var base = commit(repository, files);
            var content = files.get(name).content();
            var executable = commit(repository,
                    with(files, Map.of(name, new Entry(FileMode.EXECUTABLE_FILE, content))), base);
            var alsoExecutable = commit(repository, with(files, Map.of(name,
                    new Entry(FileMode.EXECUTABLE_FILE, content), TestCommits.name(), file())), base);
            var link = commit(repository, with(files, Map.of(name, new Entry(FileMode.SYMLINK, content))), base);

            var clean = mergedFiles(repository, executable, alsoExecutable, name);
            var conflict = mergedFiles(repository, executable, link, name);

            assertAll(
                    () -> assertEquals(Optional.of(Map.of(path(name), Set.of(entryAt(repository, executable, name)))),
                            clean, "both sides changed to one mode"),
                    () -> assertEquals(Optional.of(Map.of(path(name),
                                    Set.of(entryAt(repository, executable, name), entryAt(repository, link, name)))),
                            conflict, "the sides changed to different modes"),
                    () -> assertConflicting(repository, executable, link, List.of(name)));
        }

        @Test
        @DisplayName("GDR-CORE-6: without a merge base a file of both sides conflicts and one of a single side is clean")
        void withoutMergeBase(@InMemory Repository repository) throws Exception {
            var shared = TestCommits.name();
            var single = TestCommits.name();
            var ours = commit(repository, Map.of(shared, sideFile(OURS), single, file()));
            var theirs = commit(repository, Map.of(shared, sideFile(THEIRS)));

            var merged = mergedFiles(repository, ours, theirs, shared, single);

            assertEquals(Optional.of(Map.of(
                    path(shared), Set.of(entryAt(repository, ours, shared), entryAt(repository, theirs, shared)),
                    path(single), Set.of(entryAt(repository, ours, single)))), merged);
        }

        @Test
        @DisplayName("GDR-CORE-6: more than one merge base and refused trees have no merged files")
        void noAnswer(@InMemory Repository repository) throws Exception {
            var changed = TestCommits.name();
            var files = Map.of(TestCommits.name(), file(), changed, file());
            var root = commit(repository, files);
            var left = commit(repository, with(files, Map.of(changed, file())), root);
            var right = commit(repository, with(files, Map.of(TestCommits.name(), file())), root);
            var ours = commit(repository, files, left, right);
            var theirs = commit(repository, files, right, left);
            var refused = commitOfTree(repository, treeWith(repository, root, List.of(
                    new RawEntry(TestCommits.name().getBytes(UTF_8), FileMode.fromBits(0644), blob(repository)))),
                    root);

            assertAll(
                    () -> assertEquals(Optional.empty(), mergedFiles(repository, ours, theirs, changed),
                            "two merge bases"),
                    () -> assertEquals(Optional.empty(), mergedFiles(repository, left, refused, changed),
                            "a mode the merger refuses"));
        }

        /** The merger reads the trees itself, beyond the conversion of the one reader. */
        @ParameterizedTest
        @EnumSource(TreeCut.class)
        @DisplayName("GDR-CORE-6: a merge base whose tree ends inside an entry is a corrupt object with the JGit cause")
        void truncatedMergeBase(TreeCut cut, @LocalRepository Repository repository) throws Exception {
            var name = TestCommits.name();
            var files = Map.of(name, file());
            var base = commitOfTree(repository, MalformedObjects.truncatedTree(repository, name, cut));
            var ours = commit(repository, with(files, Map.of(TestCommits.name(), file())), base);
            var theirs = commit(repository, with(files, Map.of(TestCommits.name(), file())), base);

            var thrown = assertThrows(CorruptObjectException.class,
                    () -> mergedFiles(repository, ours, theirs, name));

            assertInstanceOf(ArrayIndexOutOfBoundsException.class, thrown.getCause());
        }

        @Test
        @DisplayName("GDR-CORE-6: a tip or merge base whose tree line names a commit is refused, its tree not merged instead")
        void treeLineNamingACommit(@InMemory Repository repository) throws Exception {
            var name = TestCommits.name();
            var files = Map.of(name, file());
            var other = commit(repository, files);
            var base = commit(repository, files);
            var malformedBase = commitOfTree(repository, other);
            var malformedTip = commitOfTree(repository, other, base);
            var intactTip = commit(repository, with(files, Map.of(TestCommits.name(), file())), base);
            var ours = commit(repository, with(files, Map.of(TestCommits.name(), file())), malformedBase);
            var theirs = commit(repository, with(files, Map.of(TestCommits.name(), file())), malformedBase);

            assertAll(
                    () -> assertThrows(IncorrectObjectTypeException.class,
                            () -> mergedFiles(repository, malformedTip, intactTip, name), "ours names a commit"),
                    () -> assertThrows(IncorrectObjectTypeException.class,
                            () -> mergedFiles(repository, intactTip, malformedTip, name), "theirs names a commit"),
                    () -> assertThrows(IncorrectObjectTypeException.class,
                            () -> mergedFiles(repository, ours, theirs, name), "the merge base names a commit"));
        }

        @ParameterizedTest(name = "with a merge base: {0}")
        @ValueSource(booleans = {true, false})
        @DisplayName("GDR-CORE-6: the files of a merge are answered without an object written")
        void writesNoObject(boolean withBase, @LocalRepository Repository repository) throws Exception {
            var files = Map.of(TestCommits.name(), file());
            var oursPath = TestCommits.name() + "/" + TestCommits.name();
            var theirsPath = TestCommits.name() + "/" + TestCommits.name();
            ObjectId[] parents = withBase ? new ObjectId[]{commit(repository, files)} : new ObjectId[0];
            var ours = commit(repository, with(files, Map.of(oursPath, file())), parents);
            var theirs = commit(repository, with(files, Map.of(theirsPath, file())), parents);
            var before = objectFiles(repository);

            var merged = mergedFiles(repository, ours, theirs, oursPath, theirsPath);
            var after = objectFiles(repository);
            merger.merge(repository, ours.name(), theirs.name());

            assertAll(
                    () -> assertEquals(Optional.of(Map.of(
                            path(oursPath), Set.of(entryAt(repository, ours, oursPath)),
                            path(theirsPath), Set.of(entryAt(repository, theirs, theirsPath)))), merged),
                    () -> assertEquals(before, after, "nothing was written"),
                    () -> assertNotEquals(objectFiles(repository), before, "the merge itself writes its tree"),
                    () -> assertFalse(repository.getObjectDatabase().has(Constants.EMPTY_TREE_ID),
                            "and not the empty tree"));
        }

        @Test
        @DisplayName("GDR-CORE-6: an argument is required")
        void refusesMissingArguments(@InMemory Repository repository) throws Exception {
            var commit = parse(repository, commit(repository, Map.of(TestCommits.name(), file())).name());
            var paths = Set.<ByteBuffer>of();
            try (ObjectReader reader = repository.newObjectReader()) {
                assertAll(
                        () -> assertThrows(NullPointerException.class,
                                () -> InCoreMerger.mergedFiles(null, reader, commit, commit, paths)),
                        () -> assertThrows(NullPointerException.class,
                                () -> InCoreMerger.mergedFiles(repository, null, commit, commit, paths)),
                        () -> assertThrows(NullPointerException.class,
                                () -> InCoreMerger.mergedFiles(repository, reader, null, commit, paths)),
                        () -> assertThrows(NullPointerException.class,
                                () -> InCoreMerger.mergedFiles(repository, reader, commit, null, paths)),
                        () -> assertThrows(NullPointerException.class,
                                () -> InCoreMerger.mergedFiles(repository, reader, commit, commit, null)));
            }
        }

        private Optional<Map<ByteBuffer, Set<PathEntry>>> mergedFiles(Repository repository, ObjectId ours,
                ObjectId theirs, String... paths) throws IOException {
            var files = Arrays.stream(paths).map(InCoreMergerTest::path).collect(Collectors.toSet());
            try (ObjectReader reader = repository.newObjectReader()) {
                return InCoreMerger.mergedFiles(repository, reader, parse(repository, ours.name()),
                        parse(repository, theirs.name()), files);
            }
        }
    }

    @Nested
    @DisplayName("conflicts")
    class Conflicts {

        @Test
        @DisplayName("GDR-CORE-6: different content on both sides is a content conflict")
        void contentConflict(@InMemory Repository repository) throws Exception {
            var path = TestCommits.name();
            var files = Map.of(path, file(), TestCommits.name(), file());
            var base = commit(repository, files);
            var ours = commit(repository, with(files, Map.of(path, sideFile(OURS))), base);
            var theirs = commit(repository, with(files, Map.of(path, sideFile(THEIRS))), base);

            assertConflicting(repository, ours, theirs, List.of(path));
        }

        @Test
        @DisplayName("GDR-CORE-6: a conflict on a file whose name is whitespace only names that path")
        void whitespaceOnlyNameConflict(@InMemory Repository repository) throws Exception {
            var path = " ";
            var files = Map.of(path, file(), TestCommits.name(), file());
            var base = commit(repository, files);
            var ours = commit(repository, with(files, Map.of(path, sideFile(OURS))), base);
            var theirs = commit(repository, with(files, Map.of(path, sideFile(THEIRS))), base);

            assertConflicting(repository, ours, theirs, List.of(path));
        }

        @Test
        @DisplayName("GDR-CORE-6: the same content added as a regular and as an executable file is a mode conflict")
        void fileModeConflict(@InMemory Repository repository) throws Exception {
            var path = TestCommits.name();
            var content = content();
            var files = Map.of(TestCommits.name(), file());
            var base = commit(repository, files);
            var ours = commit(repository, with(files, Map.of(path, file(content))), base);
            var theirs = commit(repository, with(files, Map.of(path, executable(content))), base);

            assertConflicting(repository, ours, theirs, List.of(path));
        }

        @Test
        @DisplayName("GDR-CORE-6: a delete on one side and a modification on the other is a conflict")
        void deleteModifyConflict(@InMemory Repository repository) throws Exception {
            var path = TestCommits.name();
            var files = Map.of(path, file(), TestCommits.name(), file());
            var base = commit(repository, files);
            var ours = commit(repository, with(files, Map.of(), path), base);
            var theirs = commit(repository, with(files, Map.of(path, sideFile(THEIRS))), base);

            assertAll(
                    () -> assertConflicting(repository, ours, theirs, List.of(path)),
                    () -> assertConflicting(repository, theirs, ours, List.of(path)));
        }

        @Test
        @DisplayName("GDR-CORE-6: the same path added with different content on both sides is a conflict")
        void addAddConflict(@InMemory Repository repository) throws Exception {
            var path = nestedPath();
            var files = Map.of(TestCommits.name(), file());
            var base = commit(repository, files);
            var ours = commit(repository, with(files, Map.of(path, sideFile(OURS))), base);
            var theirs = commit(repository, with(files, Map.of(path, sideFile(THEIRS))), base);

            assertConflicting(repository, ours, theirs, List.of(path));
        }

        @Test
        @DisplayName("GDR-CORE-6: a path that is a file on one side and a directory on the other is a conflict")
        void fileDirectoryConflict(@InMemory Repository repository) throws Exception {
            var path = TestCommits.name();
            var files = Map.of(TestCommits.name(), file());
            var base = commit(repository, files);
            var asFile = commit(repository, with(files, Map.of(path, file())), base);
            var asDirectory = commit(repository, with(files, Map.of(path + "/" + TestCommits.name(), file())), base);

            assertAll(
                    () -> assertConflicting(repository, asFile, asDirectory, List.of(path)),
                    () -> assertConflicting(repository, asDirectory, asFile, List.of(path)));
        }

        @Test
        @DisplayName("GDR-CORE-6: conflicts in nested paths beside clean changes name exactly the conflicting paths")
        void nestedConflicts(@InMemory Repository repository) throws Exception {
            var contentConflict = nestedPath();
            var deleteConflict = nestedPath();
            var oursOnly = nestedPath();
            var theirsOnly = nestedPath();
            var files = Map.of(contentConflict, file(), deleteConflict, file(), oursOnly, file(), theirsOnly, file());
            var base = commit(repository, files);
            var ours = commit(repository,
                    with(files, Map.of(contentConflict, sideFile(OURS), oursOnly, file()), deleteConflict), base);
            var theirs = commit(repository, with(files,
                    Map.of(contentConflict, sideFile(THEIRS), deleteConflict, sideFile(THEIRS), theirsOnly, file())),
                    base);

            assertConflicting(repository, ours, theirs, List.of(contentConflict, deleteConflict));
        }
    }

    @Nested
    @DisplayName("no side effects")
    class NoSideEffects {

        @Test
        @DisplayName("GDR-CORE-6: neither a clean nor a conflicting merge writes a commit or moves a reference")
        void writesNoCommit(@LocalRepository Repository repository) throws Exception {
            var path = TestCommits.name();
            var other = TestCommits.name();
            var files = Map.of(path, file(), other, file());
            var base = commit(repository, files);
            var ours = commit(repository, with(files, Map.of(path, sideFile(OURS))), base);
            var theirs = commit(repository, with(files, Map.of(path, sideFile(THEIRS))), base);
            var clean = commit(repository, with(files, Map.of(other, file())), base);
            TestCommits.setRef(repository, GitIdentity.branchRef(TestCommits.name()), ours);
            TestCommits.setRef(repository, GitIdentity.branchRef(TestCommits.name()), theirs);
            var refsBefore = refs(repository);
            var commitsBefore = commitCount(repository);

            var conflicting = merge(repository, ours, theirs);
            var merged = merge(repository, ours, clean);

            assertAll(
                    () -> assertInstanceOf(MergeResult.Conflicting.class, conflicting, "the first merge conflicts"),
                    () -> assertInstanceOf(MergeResult.Merged.class, merged, "the second merge is clean"),
                    () -> assertEquals(commitsBefore, commitCount(repository), "no commit is written"),
                    () -> assertEquals(refsBefore, refs(repository), "no reference moved"));
        }

        /** Counts the commits among the loose objects of a repository on disk. */
        private static long commitCount(Repository repository) throws IOException {
            Path objects = repository.getDirectory().toPath().resolve("objects");
            List<ObjectId> ids;
            try (Stream<Path> paths = Files.walk(objects)) {
                ids = paths.filter(Files::isRegularFile)
                        .filter(file -> file.getFileName().toString().length() == LOOSE_NAME_LENGTH)
                        .map(file -> file.getParent().getFileName().toString() + file.getFileName())
                        .filter(ObjectId::isId)
                        .map(ObjectId::fromString)
                        .toList();
            }
            long commits = 0;
            for (ObjectId id : ids) {
                if (repository.open(id).getType() == Constants.OBJ_COMMIT) {
                    commits++;
                }
            }
            assertTrue(commits > 0, "the fixture's commits are loose objects");
            return commits;
        }
    }

    @Nested
    @DisplayName("not merged")
    class NotMerged {

        @Test
        @DisplayName("GDR-CORE-6: an unknown commit id is not found and names the field")
        void unknownCommit(@InMemory Repository repository) throws Exception {
            var commit = commit(repository, Map.of(TestCommits.name(), file()));

            assertAll(
                    () -> assertEquals(new MergeResult.NotMerged(GitOutcome.NOT_FOUND, "ours: not found"),
                            merge(repository, ObjectId.zeroId(), commit), "an unknown ours"),
                    () -> assertEquals(new MergeResult.NotMerged(GitOutcome.NOT_FOUND, "theirs: not found"),
                            merge(repository, commit, ObjectId.zeroId()), "an unknown theirs"));
        }

        @Test
        @DisplayName("GDR-CORE-11: an abbreviated commit id is no full commit id and names the field")
        void abbreviatedCommit(@InMemory Repository repository) throws Exception {
            var commit = commit(repository, Map.of(TestCommits.name(), file()));
            var abbreviated = commit.abbreviate(12).name();

            assertAll(
                    () -> assertEquals(new MergeResult.NotMerged(GitOutcome.NOT_FOUND, "ours: not a full commit id"),
                            merger.merge(repository, abbreviated, commit.name()), "an abbreviated ours"),
                    () -> assertEquals(
                            new MergeResult.NotMerged(GitOutcome.NOT_FOUND, "theirs: not a full commit id"),
                            merger.merge(repository, commit.name(), abbreviated), "an abbreviated theirs"));
        }

        @Test
        @DisplayName("GDR-CORE-6: the id of an annotated tag or a tree is no commit and is not found")
        void tagOrTree(@InMemory Repository repository) throws Exception {
            var commit = commit(repository, Map.of(TestCommits.name(), file()));
            var tree = parse(repository, commit.name()).getTree();
            var tag = annotatedTag(repository, commit);

            assertAll(Stream.of(tag, tree).<Executable>map(id -> () -> assertAll(
                    () -> assertEquals(new MergeResult.NotMerged(GitOutcome.NOT_FOUND, "ours: not found"),
                            merge(repository, id, commit), "ours is no commit"),
                    () -> assertEquals(new MergeResult.NotMerged(GitOutcome.NOT_FOUND, "theirs: not found"),
                            merge(repository, commit, id), "theirs is no commit"))));
        }

        @Test
        @DisplayName("GDR-CORE-6: a tip JGit cannot parse is FAILED as CorruptObjectException")
        void malformedTip(@InMemory Repository repository) throws Exception {
            var commit = commit(repository, Map.of(TestCommits.name(), file()));
            var tree = MalformedObjects.emptyTree(repository);
            var failed = new MergeResult.NotMerged(GitOutcome.FAILED, "CorruptObjectException");

            assertAll(Stream.of(MalformedObjects.invalidTreeIdCommit(repository),
                    MalformedObjects.endsAfterTreeLineCommit(repository, tree),
                    MalformedObjects.parentIsItsTreeCommit(repository, tree)).<Executable>map(id -> () -> assertAll(
                    () -> assertEquals(failed, merge(repository, id, commit), "ours malformed"),
                    () -> assertEquals(failed, merge(repository, commit, id), "theirs malformed"))));
        }

        @Test
        @DisplayName("GDR-CORE-6: a merge base JGit cannot parse is FAILED as CorruptObjectException")
        void malformedMergeBase(@InMemory Repository repository) throws Exception {
            var files = Map.of(TestCommits.name(), file());
            ObjectId tree = repository.parseCommit(commit(repository, files)).getTree().copy();
            var failed = new MergeResult.NotMerged(GitOutcome.FAILED, "CorruptObjectException");

            assertAll(Stream.of(MalformedObjects.endsAfterTreeLineCommit(repository, tree),
                    MalformedObjects.invalidParentIdCommit(repository, tree),
                    MalformedObjects.parentIsItsTreeCommit(repository, tree)).<Executable>map(base -> () -> {
                var ours = commit(repository, with(files, Map.of(TestCommits.name(), file())), base);
                var theirs = commit(repository, with(files, Map.of(TestCommits.name(), file())), base);
                assertEquals(failed, merge(repository, ours, theirs), "the merge base is malformed");
            }));
        }

        @Test
        @DisplayName("GDR-CORE-6: a malformed merge base that a commit-graph file answers for is FAILED all the same")
        void malformedMergeBaseInACommitGraph(@LocalRepository Repository repository) throws Exception {
            var files = Map.of(TestCommits.name(), file());
            ObjectId tree = repository.parseCommit(commit(repository, files)).getTree().copy();
            ObjectId base = MalformedObjects.endsAfterTreeLineCommit(repository, tree);
            var ours = commit(repository, with(files, Map.of(TestCommits.name(), file())), base);
            var theirs = commit(repository, with(files, Map.of(TestCommits.name(), file())), base);
            CommitGraphs.enable(repository, Map.of(base, CommitGraphs.standIn(tree)), ours, theirs);
            assertTrue(MergeStrategy.SIMPLE_TWO_WAY_IN_CORE.newMerger(repository).merge(ours, theirs),
                    "JGit alone merges on what the file answers for the merge base");

            assertEquals(new MergeResult.NotMerged(GitOutcome.FAILED, "CorruptObjectException"),
                    merge(repository, ours, theirs), "the merge base is read from its object");
        }

        @Test
        @DisplayName("GDR-CORE-6: the merge base is the one the commit objects name, not the one a commit-graph file names")
        void mergeBaseFromTheCommitObjects(@LocalRepository Repository repository) throws Exception {
            var deleted = TestCommits.name() + "-deleted";
            var files = Map.of(TestCommits.name() + "-kept", file(), deleted, file());
            var added = Map.of(TestCommits.name() + "-added", file());
            var root = commit(repository, files);
            var ours = commit(repository, with(files, Map.of(), deleted), root);
            var theirs = commit(repository, with(files, added), root);
            ObjectId theirsTree = repository.parseCommit(theirs).getTree().copy();
            // the file gives their commit no parent, so by the file the two commits have no common ancestor
            CommitGraphs.enable(repository, Map.of(theirs, CommitGraphs.standIn(theirsTree)), ours, theirs);
            ThreeWayMerger jgitAlone = MergeStrategy.SIMPLE_TWO_WAY_IN_CORE.newMerger(repository);
            assertTrue(jgitAlone.merge(ours, theirs), "JGit alone merges against the empty tree");
            assertTrue(files(repository, jgitAlone.getResultTreeId().name()).containsKey(deleted),
                    "without a merge base the file our side deleted comes back from their side");

            assertMerged(repository, ours, theirs, with(files, added, deleted));
        }

        @Test
        @DisplayName("GDR-CORE-6: a tip or merge base whose tree line names a commit is FAILED, its tree not taken instead")
        void treeLineNamesACommit(@InMemory Repository repository) throws Exception {
            var files = Map.of(TestCommits.name(), file());
            var base = commit(repository, files);
            // JGit 8.0.0 RevWalk.parseTree, which the merger parses its tips and its base with, takes a commit's tree
            var other = commit(repository, Map.of(TestCommits.name(), file()));
            var malformedTip = MalformedObjects.commit(repository, other, "tip", base);
            var intactTip = commit(repository, with(files, Map.of(TestCommits.name(), file())), base);
            var malformedBase = MalformedObjects.commit(repository, other, "base");
            var ours = commit(repository, with(files, Map.of(TestCommits.name(), file())), malformedBase);
            var theirs = commit(repository, with(files, Map.of(TestCommits.name(), file())), malformedBase);
            var failed = new MergeResult.NotMerged(GitOutcome.FAILED, "IncorrectObjectTypeException");

            assertAll(
                    () -> assertEquals(failed, merge(repository, malformedTip, intactTip), "ours names a commit"),
                    () -> assertEquals(failed, merge(repository, intactTip, malformedTip), "theirs names a commit"),
                    () -> assertEquals(failed, merge(repository, ours, theirs), "the merge base names a commit"));
        }

        @Test
        @DisplayName("GDR-CORE-6: a merger whose base cannot be set leaves no inserter and no reader open")
        void closesTheMergerWhenItsBaseCannotBeSet(@LocalRepository Repository repository) throws Exception {
            var files = Map.of(TestCommits.name(), file());
            var base = commit(repository, files);
            var ours = commit(repository, with(files, Map.of(TestCommits.name(), file())), base);
            var theirs = commit(repository, with(files, Map.of(TestCommits.name(), file())), base);
            List<String> closed = new ArrayList<>();

            MergeResult result;
            try (Repository unreadable = new UnreadableToTheMerger(repository, closed)) {
                result = merger.merge(unreadable, ours.name(), theirs.name());
            }

            assertAll(
                    () -> assertEquals(new MergeResult.NotMerged(GitOutcome.FAILED, "IOException"), result,
                            "the read of the base by JGit's merger fails"),
                    () -> assertTrue(closed.contains("inserter"), "the inserter of the merger is closed"),
                    () -> assertTrue(closed.contains("reader"), "the reader of the merger is closed"));
        }

        @Test
        @DisplayName("GDR-CORE-6: more than one merge base is a conflict without paths")
        void multipleMergeBases(@InMemory Repository repository) throws Exception {
            var files = Map.of(TestCommits.name(), file());
            var root = commit(repository, files);
            var left = commit(repository, with(files, Map.of(TestCommits.name(), file())), root);
            var right = commit(repository, with(files, Map.of(TestCommits.name(), file())), root);
            var ours = commit(repository, with(files, Map.of(TestCommits.name(), file())), left, right);
            var theirs = commit(repository, with(files, Map.of(TestCommits.name(), file())), right, left);

            var result = merge(repository, ours, theirs);

            assertAll(
                    () -> assertEquals(new MergeResult.NotMerged(GitOutcome.CONFLICT, "merge base: more than one"),
                            result, "more than one merge base is a conflict"),
                    () -> assertEquals(Optional.of("merge base: more than one"), result.detail(),
                            "the detail names the merge base, no path"));
        }

        @ParameterizedTest(name = "[{0}]")
        @MethodSource("de.cuioss.git.document.core.InCoreMergerTest#namesRefusedInATree")
        @DisplayName("GDR-CORE-6: a tip whose tree holds a path JGit refuses is a failure naming the class only")
        void refusedPathInATip(String refused, @InMemory Repository repository) throws Exception {
            var kept = TestCommits.name();
            var changed = TestCommits.name();
            var keptContent = DISTINCT_CONTENTS.next();
            var changedContent = DISTINCT_CONTENTS.next();
            var base = InCoreWriterTest.commitWithTree(repository, Map.of(kept, keptContent, changed, changedContent));
            var ours = InCoreWriterTest.commitWithTree(repository, Map.of(kept, keptContent, changed, changedContent,
                    refused, DISTINCT_CONTENTS.next()), base);
            var theirs = InCoreWriterTest.commitWithTree(repository, Map.of(kept, keptContent,
                    changed, DISTINCT_CONTENTS.next()), base);

            var result = merge(repository, ours, theirs);

            assertEquals(new MergeResult.NotMerged(GitOutcome.FAILED, "InvalidPathException"), result,
                    "the refused path is a failure, the detail naming the exception class, never the path");
        }

        /**
         * Two entries of one name in a tree taken from a tip: JGit 8.0.0 {@code DirCacheBuilder} throws an
         * {@code IllegalStateException} for two files ("Duplicate stages not allowed"), and its subclass
         * {@code DirCacheNameConflictException} for a file and a directory.
         */
        @ParameterizedTest(name = "[a file and a directory: {0}]")
        @ValueSource(booleans = {false, true})
        @DisplayName("GDR-CORE-6: a tip whose tree holds two entries of one name is a failure naming the class only")
        void twoEntriesOfOneNameInATip(boolean directory, @InMemory Repository repository) throws Exception {
            var changed = TestCommits.name();
            var files = Map.of(TestCommits.name(), file(), changed, file());
            var base = commit(repository, files);
            var ours = commit(repository, with(files, Map.of(changed, file())), base);
            var name = TestCommits.name().getBytes(UTF_8);
            var second = directory
                    ? new RawEntry(name, FileMode.TREE, rawTree(repository,
                    List.of(new RawEntry(TestCommits.name().getBytes(UTF_8), FileMode.REGULAR_FILE, blob(repository)))))
                    : new RawEntry(name, FileMode.REGULAR_FILE, blob(repository));
            var theirs = commitOfTree(repository, treeWith(repository, base,
                    List.of(new RawEntry(name, FileMode.REGULAR_FILE, blob(repository)), second)), base);

            var result = merge(repository, ours, theirs);

            assertEquals(new MergeResult.NotMerged(GitOutcome.FAILED,
                            directory ? "DirCacheNameConflictException" : "IllegalStateException"), result,
                    "the refused tree is a failure, the detail naming the exception class, never the path");
        }

        /**
         * An entry of the mode {@code 644}, which has no file type, in a tree taken from a tip: JGit 8.0.0
         * {@code DirCacheEntry.setFileMode} throws an {@code IllegalArgumentException} for it.
         */
        @Test
        @DisplayName("GDR-CORE-6: a tip whose tree holds an entry of a mode without a file type is a failure naming the class only")
        void modeWithoutATypeInATip(@InMemory Repository repository) throws Exception {
            var changed = TestCommits.name();
            var files = Map.of(TestCommits.name(), file(), changed, file());
            var base = commit(repository, files);
            var ours = commit(repository, with(files, Map.of(changed, file())), base);
            var theirs = commitOfTree(repository, treeWith(repository, base, List.of(
                    new RawEntry(TestCommits.name().getBytes(UTF_8), FileMode.fromBits(0644), blob(repository)))),
                    base);

            var result = merge(repository, ours, theirs);

            assertEquals(new MergeResult.NotMerged(GitOutcome.FAILED, "IllegalArgumentException"), result,
                    "the refused mode is a failure, the detail naming the exception class, never the path");
        }

        /**
         * {@link InCoreMerger#attempt} is the rule {@code merge} and a caller asking the same of trees share: a clean
         * merge and a refusal each read as a result, and a missing merger is refused up front.
         */
        @Test
        @DisplayName("GDR-CORE-6: attempt reads a clean merge and a refusal as results and refuses a missing merger")
        void attemptReadsRefusalsAsResults(@InMemory Repository repository) throws Exception {
            var changed = TestCommits.name();
            var files = Map.of(TestCommits.name(), file(), changed, file());
            var base = commit(repository, files);
            var ours = commit(repository, with(files, Map.of(changed, file())), base);
            var clean = commit(repository, files, base);
            var refused = commitOfTree(repository, treeWith(repository, base, List.of(
                    new RawEntry(TestCommits.name().getBytes(UTF_8), FileMode.fromBits(0644), blob(repository)))),
                    base);

            var spareMerger = MergeStrategy.SIMPLE_TWO_WAY_IN_CORE.newMerger(repository);
            var merged = InCoreMerger.attempt(MergeStrategy.SIMPLE_TWO_WAY_IN_CORE.newMerger(repository), ours, clean);
            var rejected = InCoreMerger.attempt(MergeStrategy.SIMPLE_TWO_WAY_IN_CORE.newMerger(repository), ours,
                    refused);

            assertAll(
                    () -> assertEquals(new InCoreMerger.Attempt(true, null), merged),
                    () -> assertFalse(merged.refused()),
                    () -> assertEquals(new InCoreMerger.Attempt(false, "IllegalArgumentException"), rejected,
                            "a refusal names the exception class only"),
                    () -> assertTrue(rejected.refused()),
                    () -> assertThrows(NullPointerException.class,
                            () -> InCoreMerger.attempt(spareMerger, null, ours)));
        }

        /**
         * The merge of trees alone is the merge of {@code merge} from the trees on: it creates the merger itself, over
         * the reader of the caller.
         */
        @Test
        @DisplayName("GDR-CORE-6: attempt on trees reads a clean merge, a conflict and a refusal, with and without a merge base")
        void attemptOnTrees(@InMemory Repository repository) throws Exception {
            var changed = TestCommits.name();
            var files = Map.of(TestCommits.name(), file(), changed, file());
            var baseCommit = commit(repository, files);
            var base = repository.parseCommit(baseCommit).getTree().copy();
            var ours = repository.parseCommit(commit(repository, with(files, Map.of(changed, file())), baseCommit))
                    .getTree().copy();
            var conflicting = repository
                    .parseCommit(commit(repository, with(files, Map.of(changed, file())), baseCommit)).getTree().copy();
            var refused = treeWith(repository, baseCommit, List.of(
                    new RawEntry(TestCommits.name().getBytes(UTF_8), FileMode.fromBits(0644), blob(repository))));
            var unrelated = repository.parseCommit(commit(repository, Map.of(TestCommits.name(), file()))).getTree()
                    .copy();

            var clean = attempt(repository, base, ours, base);
            var conflict = attempt(repository, base, ours, conflicting);
            var rejected = attempt(repository, base, ours, refused);
            var withoutBase = attempt(repository, null, ours, unrelated);

            assertAll(
                    () -> assertEquals(new InCoreMerger.Attempt(true, null), clean, "one side unchanged"),
                    () -> assertEquals(new InCoreMerger.Attempt(false, null), conflict, "both sides changed a file"),
                    () -> assertEquals(new InCoreMerger.Attempt(false, "IllegalArgumentException"), rejected,
                            "a refusal names the exception class only"),
                    () -> assertEquals(new InCoreMerger.Attempt(true, null), withoutBase,
                            "trees without a merge base merge against the empty tree"));
        }

        @Test
        @DisplayName("GDR-CORE-6: attempt on trees refuses an id that names a commit, its tree not taken instead")
        void attemptOnTreesRefusesWhatIsNoTree(@InMemory Repository repository) throws Exception {
            var files = Map.of(TestCommits.name(), file());
            var commit = commit(repository, files);
            var tree = repository.parseCommit(commit).getTree().copy();

            assertAll(
                    () -> assertThrows(IncorrectObjectTypeException.class,
                            () -> attempt(repository, commit, tree, tree), "the merge base"),
                    () -> assertThrows(IncorrectObjectTypeException.class,
                            () -> attempt(repository, tree, commit, tree), "ours"),
                    () -> assertThrows(IncorrectObjectTypeException.class,
                            () -> attempt(repository, tree, tree, commit), "theirs"));
        }

        @Test
        @DisplayName("GDR-CORE-6: a tip whose tree is too large to read in one piece is a failure naming the class")
        void largeTreeInATip(@LocalRepository Repository repository) throws Exception {
            var base = commit(repository, Map.of(TestCommits.name(), file()));
            var theirs = commit(repository, Map.of(TestCommits.name(), file()), base);
            var ours = commitOfTree(repository, largeLooseTree(repository), base);

            var result = merge(repository, ours, theirs);

            assertEquals(new MergeResult.NotMerged(GitOutcome.FAILED, "LargeObjectException"), result,
                    "the large tree is a failure, the detail naming the exception class only");
        }

        /**
         * JGit 8.0.0 {@code StrategySimpleTwoWayInCore} reads every tree through {@code CanonicalTreeParser.reset},
         * whose {@code getCachedBytes()} throws a {@code LargeObjectException} above the streaming threshold:
         * {@link InCoreMerger#attempt} reads it as a refusal, so a caller asking the same of trees needs no catch.
         */
        @Test
        @DisplayName("GDR-CORE-6: attempt reads a tree too large to read in one piece as a refusal naming the class")
        void attemptReadsALargeTreeAsARefusal(@LocalRepository Repository repository) throws Exception {
            var base = commit(repository, Map.of(TestCommits.name(), file()));
            var theirs = commit(repository, Map.of(TestCommits.name(), file()), base);
            var ours = commitOfTree(repository, largeLooseTree(repository), base);

            var attempt = InCoreMerger.attempt(MergeStrategy.SIMPLE_TWO_WAY_IN_CORE.newMerger(repository), ours,
                    theirs);

            assertAll(
                    () -> assertEquals(new InCoreMerger.Attempt(false, "LargeObjectException"), attempt,
                            "the large tree is a refusal naming the exception class only"),
                    () -> assertTrue(attempt.refused()));
        }

        @Test
        @DisplayName("a null argument is rejected")
        void nullArguments(@InMemory Repository repository) throws Exception {
            var commit = commit(repository, Map.of(TestCommits.name(), file())).name();

            assertAll(Stream.<Executable>of(
                    () -> merger.merge(nullValue(), commit, commit),
                    () -> merger.merge(repository, nullValue(), commit),
                    () -> merger.merge(repository, commit, nullValue()))
                    .<Executable>map(call -> () -> assertThrows(NullPointerException.class, call, "null is rejected")));
        }
    }

    /**
     * Names JGit's path check refuses on every host, which only another tool can have written into a tree: {@code .git}
     * in another case and the 8.3 short name {@code git~1} in both cases.
     *
     * @return the names
     */
    static Stream<String> namesRefusedInATree() {
        return Stream.of(".GIT", "git~1", "GIT~1");
    }

    /**
     * Writes a loose tree object whose header announces {@link Integer#MAX_VALUE} bytes, followed by a few bytes only.
     * JGit 8.0.0 {@code UnpackedObject.open} returns a loose object of a file-backed repository at or above the
     * streaming threshold as a {@code LargeObject} without reading its content, and its {@code getCachedBytes()} throws
     * a {@code LargeObjectException}; no threshold is above {@code Integer.MAX_VALUE}, so the object is large whatever
     * the process-wide {@code WindowCacheConfig} says.
     *
     * @return the id of the tree
     */
    static ObjectId largeLooseTree(Repository repository) throws IOException {
        var stub = content().getBytes(UTF_8);
        ObjectId id;
        try (var formatter = new ObjectInserter.Formatter()) {
            id = formatter.idFor(Constants.OBJ_TREE, stub);
        }
        Path loose = repository.getDirectory().toPath().resolve("objects").resolve(id.name().substring(0, 2))
                .resolve(id.name().substring(2));
        Files.createDirectories(loose.getParent());
        try (var out = new DeflaterOutputStream(Files.newOutputStream(loose))) {
            out.write((Constants.TYPE_TREE + " " + Integer.MAX_VALUE + "\0").getBytes(UTF_8));
            out.write(stub);
        }
        return id;
    }

    /**
     * A second handle on a local repository whose inserter gives a reader that cannot open an object without a type
     * hint, and records the closing of both. JGit 8.0.0 {@code ThreeWayMerger.setBase} parses the base tree with
     * {@code RevWalk.parseAny}, which opens it with {@code ObjectReader.open(AnyObjectId)} on the reader of the merger's
     * inserter; the other reads of the merge go through {@link Repository#newObjectReader()} or name a type and stay
     * intact.
     */
    private static final class UnreadableToTheMerger extends FileRepository {

        private final List<String> closed;

        UnreadableToTheMerger(Repository repository, List<String> closed) throws IOException {
            super(Objects.requireNonNull(repository.getDirectory(), "a local repository has a directory"));
            this.closed = closed;
        }

        @Override
        public ObjectInserter newObjectInserter() {
            ObjectInserter inserter = super.newObjectInserter();
            return new ObjectInserter.Filter() {

                @Override
                protected ObjectInserter delegate() {
                    return inserter;
                }

                @Override
                public ObjectReader newReader() {
                    ObjectReader reader = inserter.newReader();
                    return new ObjectReader.Filter() {

                        @Override
                        protected ObjectReader delegate() {
                            return reader;
                        }

                        @Override
                        public ObjectLoader open(AnyObjectId id) throws IOException {
                            throw new IOException("unreadable to the merger");
                        }

                        @Override
                        public void close() {
                            closed.add("reader");
                            super.close();
                        }
                    };
                }

                @Override
                public void close() {
                    closed.add("inserter");
                    super.close();
                }
            };
        }
    }

    /** One raw entry of a tree. */
    private record RawEntry(byte[] name, FileMode mode, ObjectId id) {
    }

    /** Writes a commit of the tree without moving any reference. */
    private static ObjectId commitOfTree(Repository repository, ObjectId tree, ObjectId... parents)
            throws IOException {
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            var commit = new CommitBuilder();
            commit.setTreeId(tree);
            commit.setParentIds(parents);
            commit.setAuthor(person());
            commit.setCommitter(person());
            commit.setMessage(InCoreWriterTest.message());
            var id = inserter.insert(commit);
            inserter.flush();
            return id;
        }
    }

    private static ObjectId blob(Repository repository) throws IOException {
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            var id = inserter.insert(Constants.OBJ_BLOB, content().getBytes(UTF_8));
            inserter.flush();
            return id;
        }
    }

    /** The tree of a commit's top-level entries and the added ones, written raw, so two entries of one name stay. */
    private static ObjectId treeWith(Repository repository, ObjectId commit, List<RawEntry> added)
            throws IOException {
        List<RawEntry> entries = new ArrayList<>(added);
        try (TreeWalk walk = new TreeWalk(repository)) {
            walk.addTree(parse(repository, commit.name()).getTree());
            while (walk.next()) {
                entries.add(new RawEntry(walk.getRawPath(), walk.getFileMode(0), walk.getObjectId(0)));
            }
        }
        return rawTree(repository, entries);
    }

    /** Writes a tree of the entries in Git's order, keeping two entries of one name, which TreeFormatter allows. */
    private static ObjectId rawTree(Repository repository, List<RawEntry> entries) throws IOException {
        List<RawEntry> sorted = new ArrayList<>(entries);
        sorted.sort((a, b) -> Arrays.compareUnsigned(sortName(a), sortName(b)));
        var tree = new TreeFormatter();
        for (RawEntry entry : sorted) {
            tree.append(entry.name(), entry.mode(), entry.id());
        }
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            var id = inserter.insert(tree);
            inserter.flush();
            return id;
        }
    }

    private static byte[] sortName(RawEntry entry) {
        if (!FileMode.TREE.equals(entry.mode())) {
            return entry.name();
        }
        byte[] name = Arrays.copyOf(entry.name(), entry.name().length + 1);
        name[name.length - 1] = '/';
        return name;
    }

    static ObjectId annotatedTag(Repository repository, ObjectId commit) throws IOException {
        var tag = new TagBuilder();
        tag.setObjectId(commit, Constants.OBJ_COMMIT);
        tag.setTag(TestCommits.name());
        tag.setTagger(person());
        tag.setMessage(InCoreWriterTest.message());
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            var id = inserter.insert(tag);
            inserter.flush();
            return id;
        }
    }

    /** Passes {@code null} where the signature forbids it, to exercise the null checks. */
    @SuppressWarnings("unchecked")
    private static <T> T nullValue() {
        return (T) null;
    }
}
