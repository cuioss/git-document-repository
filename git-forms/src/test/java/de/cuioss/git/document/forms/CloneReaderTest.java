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
package de.cuioss.git.document.forms;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;


import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.core.TreeTooLargeException;
import de.cuioss.git.document.store.DocumentCollection;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.store.Ulid;
import de.cuioss.git.document.testing.InMemory;
import de.cuioss.git.document.testing.MalformedObjects;
import de.cuioss.git.document.testing.MalformedObjects.TreeCut;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.TypedGenerator;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.eclipse.jgit.dircache.DirCache;
import org.eclipse.jgit.dircache.DirCacheBuilder;
import org.eclipse.jgit.dircache.DirCacheEntry;
import org.eclipse.jgit.errors.CorruptObjectException;
import org.eclipse.jgit.errors.InvalidObjectIdException;
import org.eclipse.jgit.errors.LargeObjectException;
import org.eclipse.jgit.internal.storage.dfs.InMemoryRepository;
import org.eclipse.jgit.lib.CommitBuilder;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.RefUpdate;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.lib.TreeFormatter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * The read side of the bare clone of a writer for the transitions: a saved commit read as an attempt reports the mode
 * of a path as the view of the store does (GDR-STORE-3, the contract of {@code SaveStep.Attempt.mode}), a regular file,
 * an executable file and a symbolic link by their mode and a gitlink or a directory by none; the tip of a reference
 * and the version references of a key with the one of its highest version, and whether a commit is in the history of
 * another, the reads the resumption of a finalize needs (GDR-FORMS-5). Each malformed commit and tree shape of
 * {@link MalformedObjects} of {@code git-testing} that JGit 8.0.0 reads unchecked ends every read of the reader as its
 * {@link CloneReader.ReadFailure}, through the conversion of {@code RepositoryReader} of {@code git-core}.
 * <p>
 * The modes and the reference layout are the contract and kept as literals; paths and contents are generated.
 */
@EnableGeneratorController
@DisplayName("CloneReader (GDR-STORE-3, GDR-FORMS-5)")
class CloneReaderTest {

    private static final TypedGenerator<String> WORDS =
            Generators.uniqueValues(Generators.strings("abcdefghijklmnopqrstuvwxyz", 8, 16));

    private static String word() {
        return WORDS.next();
    }

    /** One tree entry of a test commit. */
    private record Entry(String path, FileMode mode, ObjectId id) {
    }

    /** Writes a commit of the entries on the parents and returns its id, without moving a reference. */
    private static ObjectId commit(Repository repository, List<Entry> entries, ObjectId... parents)
            throws IOException {
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            DirCache index = DirCache.newInCore();
            DirCacheBuilder builder = index.builder();
            entries.stream().sorted((one, other) -> one.path().compareTo(other.path())).forEach(entry -> {
                var cached = new DirCacheEntry(entry.path());
                cached.setFileMode(entry.mode());
                cached.setObjectId(entry.id());
                builder.add(cached);
            });
            builder.finish();
            var commit = new CommitBuilder();
            var ident = new PersonIdent("test", "");
            commit.setTreeId(index.writeTree(inserter));
            commit.setParentIds(parents);
            commit.setAuthor(ident);
            commit.setCommitter(ident);
            commit.setMessage("test");
            ObjectId id = inserter.insert(commit);
            inserter.flush();
            return id;
        }
    }

    private static ObjectId blob(Repository repository, String content) throws IOException {
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            ObjectId id = inserter.insert(Constants.OBJ_BLOB, content.getBytes(StandardCharsets.UTF_8));
            inserter.flush();
            return id;
        }
    }

    /** Writes a version by hand: a commit on {@code main} with the subject of the version, and its tag. */
    private static ObjectId version(Repository repository, DocumentKey key, int number) throws IOException {
        Ref main = repository.exactRef(StoreReferences.MAIN);
        ObjectId[] parents = main == null ? new ObjectId[0] : new ObjectId[]{main.getObjectId()};
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            var commit = new CommitBuilder();
            var ident = new PersonIdent("test", "");
            commit.setTreeId(inserter.insert(new TreeFormatter()));
            commit.setParentIds(parents);
            commit.setAuthor(ident);
            commit.setCommitter(ident);
            commit.setMessage("Finalize " + key.collection().name() + "/" + key.id() + " v" + number + "\n");
            ObjectId id = inserter.insert(commit);
            inserter.flush();
            point(repository, StoreReferences.MAIN, id);
            point(repository, StoreReferences.version(key, number), id);
            return id;
        }
    }

    private static void point(Repository repository, String ref, ObjectId id) throws IOException {
        RefUpdate update = repository.updateRef(ref);
        update.setNewObjectId(id);
        update.forceUpdate();
    }

    @Test
    @DisplayName("GDR-STORE-3: a saved commit reports the mode of a regular, executable and symbolic-link file, none"
            + " for a gitlink, a directory or an absent path")
    void modeOfASavedCommit(@InMemory Repository repository) throws Exception {
        var directory = word();
        var regular = directory + "/" + word();
        var executable = directory + "/" + word();
        var link = directory + "/" + word();
        var gitlink = word();
        var commit = commit(repository, List.of(
                new Entry(regular, FileMode.REGULAR_FILE, blob(repository, word())),
                new Entry(executable, FileMode.EXECUTABLE_FILE, blob(repository, word())),
                new Entry(link, FileMode.SYMLINK, blob(repository, word())),
                new Entry(gitlink, FileMode.GITLINK, commit(repository, List.of()))));

        var attempt = new CloneReader(repository).savedCommit(commit.name());

        assertAll(
                () -> assertEquals(Optional.of(GitTreeEdit.Mode.REGULAR_FILE), attempt.mode(regular), "a regular file"),
                () -> assertEquals(Optional.of(GitTreeEdit.Mode.EXECUTABLE_FILE), attempt.mode(executable),
                        "an executable file"),
                () -> assertEquals(Optional.of(GitTreeEdit.Mode.SYMLINK), attempt.mode(link), "a symbolic link"),
                () -> assertEquals(Optional.empty(), attempt.mode(gitlink), "a gitlink has no mode"),
                () -> assertEquals(Optional.empty(), attempt.mode(directory), "a directory has no mode"),
                () -> assertEquals(Optional.empty(), attempt.mode(word()), "an absent path has no mode"));
    }

    @Test
    @DisplayName("GDR-STORE-3: a saved commit gives the blob ids of its files as tip and produced tree, no gitlink")
    void blobIdsOfASavedCommit(@InMemory Repository repository) throws Exception {
        var directory = word();
        var regular = directory + "/" + word();
        var executable = directory + "/" + word();
        var link = word();
        var gitlink = directory + "/" + word();
        var regularId = blob(repository, word());
        var executableId = blob(repository, word());
        var linkId = blob(repository, word());
        var commit = commit(repository, List.of(
                new Entry(regular, FileMode.REGULAR_FILE, regularId),
                new Entry(executable, FileMode.EXECUTABLE_FILE, executableId),
                new Entry(link, FileMode.SYMLINK, linkId),
                new Entry(gitlink, FileMode.GITLINK, commit(repository, List.of()))));

        var attempt = new CloneReader(repository).savedCommit(commit.name());

        var whole = new TreeMap<>(Map.of(regular, regularId.name(), executable, executableId.name(), link,
                linkId.name()));
        var below = new TreeMap<>(Map.of(regular, regularId.name(), executable, executableId.name()));
        assertAll(
                () -> assertEquals(whole, attempt.tipBlobIds(""), "every file of the commit, the gitlink excepted"),
                () -> assertEquals(whole, attempt.blobIds(""), "the produced tree is the commit"),
                () -> assertEquals(below, attempt.tipBlobIds(directory), "the files below the directory"),
                () -> assertEquals(below, attempt.blobIds(directory), "the same in the produced tree"),
                () -> assertEquals(List.copyOf(whole.keySet()), List.copyOf(attempt.blobIds("").keySet()),
                        "in path order"),
                () -> assertEquals(Map.of(), attempt.tipBlobIds(word()), "an absent directory has none"));
    }

    @Test
    @DisplayName("GDR-STORE-3: a saved commit gives the modes of its files as tip and produced tree, no gitlink")
    void modesOfASavedCommit(@InMemory Repository repository) throws Exception {
        var directory = word();
        var regular = directory + "/" + word();
        var link = directory + "/" + word();
        var executable = word();
        var gitlink = directory + "/" + word();
        var commit = commit(repository, List.of(
                new Entry(regular, FileMode.REGULAR_FILE, blob(repository, word())),
                new Entry(link, FileMode.SYMLINK, blob(repository, word())),
                new Entry(executable, FileMode.EXECUTABLE_FILE, blob(repository, word())),
                new Entry(gitlink, FileMode.GITLINK, commit(repository, List.of()))));

        var attempt = new CloneReader(repository).savedCommit(commit.name());

        var whole = new TreeMap<>(Map.of(regular, GitTreeEdit.Mode.REGULAR_FILE, link, GitTreeEdit.Mode.SYMLINK,
                executable, GitTreeEdit.Mode.EXECUTABLE_FILE));
        var below = new TreeMap<>(Map.of(regular, GitTreeEdit.Mode.REGULAR_FILE, link, GitTreeEdit.Mode.SYMLINK));
        assertAll(
                () -> assertEquals(whole, attempt.tipModes(""), "every file of the commit, the gitlink excepted"),
                () -> assertEquals(whole, attempt.modes(""), "the produced tree is the commit"),
                () -> assertEquals(below, attempt.tipModes(directory), "the files below the directory"),
                () -> assertEquals(below, attempt.modes(directory), "the same in the produced tree"),
                () -> assertEquals(Map.of(), attempt.tipModes(word()), "an absent directory has none"));
    }

    @Test
    @DisplayName("GDR-FORMS-5: the tip of a reference and the version references of a key, other tags ignored")
    void tipAndVersionTargets(@InMemory Repository repository) throws Exception {
        var key = new DocumentKey(new DocumentCollection(word(), DocumentCollection.Kind.PER_DOCUMENT), Ulid.next());
        var other = new DocumentKey(key.collection(), Ulid.next());
        var first = version(repository, key, 1);
        version(repository, other, 1);
        var second = version(repository, key, 2);
        point(repository, StoreReferences.target(key), second);
        point(repository, StoreReferences.versions(key) + "latest", second);

        var reader = new CloneReader(repository);

        assertAll(
                () -> assertEquals(Optional.of(second.name()), reader.tip(StoreReferences.target(key)), "the tip"),
                () -> assertEquals(Optional.empty(), reader.tip(StoreReferences.target(other)), "an absent branch"),
                () -> assertEquals(List.of(first.name(), second.name()), reader.versionTargets(key),
                        "the versions of the key only, in the order of their names"));
    }

    @Test
    @DisplayName("GDR-FORMS-5: the version reference of the highest version, by number and not by name")
    void latestVersionTarget(@InMemory Repository repository) throws Exception {
        var key = new DocumentKey(new DocumentCollection(word(), DocumentCollection.Kind.NUMBERED), "R-001");
        var other = new DocumentKey(key.collection(), "R-002");
        version(repository, key, 2);
        var tenth = version(repository, key, 10);
        version(repository, other, 11);

        var reader = new CloneReader(repository);

        assertAll(
                () -> assertEquals(Optional.of(tenth.name()), reader.latestVersionTarget(key),
                        "v10 is higher than v2, whose name sorts after it"),
                () -> assertEquals(Optional.empty(),
                        reader.latestVersionTarget(new DocumentKey(key.collection(), "R-003")),
                        "a key without a version reference"));
    }

    @Test
    @DisplayName("GDR-FORMS-5: a commit is in the history of its descendants and of itself, not of an unrelated one")
    void containsByAncestry(@InMemory Repository repository) throws Exception {
        var base = commit(repository, List.of(new Entry(word(), FileMode.REGULAR_FILE, blob(repository, word()))));
        var saved = commit(repository, List.of(new Entry(word(), FileMode.REGULAR_FILE, blob(repository, word()))),
                base);
        var unrelated = commit(repository, List.of(new Entry(word(), FileMode.REGULAR_FILE,
                blob(repository, word()))));
        var version = commit(repository, List.of(new Entry(word(), FileMode.REGULAR_FILE, blob(repository, word()))),
                unrelated, saved);

        var reader = new CloneReader(repository);

        assertAll(
                () -> assertTrue(reader.contains(version.name(), saved.name()), "the second parent"),
                () -> assertTrue(reader.contains(version.name(), base.name()), "an ancestor further back"),
                () -> assertTrue(reader.contains(saved.name(), saved.name()), "the commit itself"),
                () -> assertFalse(reader.contains(saved.name(), version.name()), "a descendant is no ancestor"),
                () -> assertFalse(reader.contains(saved.name(), unrelated.name()), "an unrelated commit"));
    }

    @Test
    @DisplayName("GDR-FORMS-22: a draft a save deleted after its tip was read still counts from where it started")
    void startOfADraftDeletedMeanwhile(@InMemory Repository repository) throws Exception {
        String branch = Constants.R_HEADS + "register";
        String draft = StoreReferences.DRAFTS + "p-author/register/R-001";
        var started = commit(repository, List.of(new Entry(word(), FileMode.REGULAR_FILE, blob(repository, word()))));
        var written = commit(repository, List.of(new Entry(word(), FileMode.REGULAR_FILE, blob(repository, word()))),
                started);
        var movedOn = commit(repository, List.of(new Entry(word(), FileMode.REGULAR_FILE, blob(repository, word()))),
                started);
        point(repository, branch, movedOn);
        point(repository, draft, written);
        var reader = new CloneReader(repository);
        String tip = reader.tip(draft).orElseThrow();
        RefUpdate removal = repository.updateRef(draft);
        removal.setForceUpdate(true);
        assertEquals(RefUpdate.Result.FORCED, removal.delete(), "the save deletes the draft");

        assertAll(
                () -> assertEquals(Optional.of(started.name()), reader.startCommit(draft, tip, branch),
                        "by the tip read before: the merge base, not the branch that moved on"),
                () -> assertEquals(Optional.of(movedOn.name()), reader.startCommit(draft, branch),
                        "by the reference: a draft that does not exist has changed nothing"));
    }

    @Test
    @DisplayName("GDR-FORMS-22: a draft a save applied after its tip was read counts from no commit past that tip")
    void startOfADraftAppliedMeanwhile(@InMemory Repository repository) throws Exception {
        String branch = Constants.R_HEADS + "register";
        String draft = StoreReferences.DRAFTS + "p-author/register/R-001";
        var started = commit(repository, List.of(new Entry(word(), FileMode.REGULAR_FILE, blob(repository, word()))));
        var written = commit(repository, List.of(new Entry(word(), FileMode.REGULAR_FILE, blob(repository, word()))),
                started);
        var applied = commit(repository, List.of(new Entry(word(), FileMode.REGULAR_FILE, blob(repository, word()))),
                written);
        var writtenAgain = commit(repository,
                List.of(new Entry(word(), FileMode.REGULAR_FILE, blob(repository, word()))), applied);
        point(repository, branch, started);
        point(repository, draft, writtenAgain);
        point(repository, StoreReferences.APPLIED + "p-author/register/R-001", applied);

        var reader = new CloneReader(repository);

        assertAll(
                () -> assertEquals(Optional.of(applied.name()), reader.startCommit(draft, branch),
                        "the draft as it is now: the commit the save applied"),
                () -> assertEquals(Optional.of(started.name()), reader.startCommit(draft, written.name(), branch),
                        "the tip read before: the merge base, not a commit that follows it"));
    }

    @Test
    @DisplayName("GDR-FORMS-5: a commit the clone does not hold is a read failure")
    void containsUnknownCommit(@InMemory Repository repository) throws Exception {
        var saved = commit(repository, List.of(new Entry(word(), FileMode.REGULAR_FILE, blob(repository, word()))));
        var unknown = ObjectId.fromString("0123456789abcdef0123456789abcdef01234567").name();
        var reader = new CloneReader(repository);

        assertAll(
                () -> assertThrows(CloneReader.ReadFailure.class, () -> reader.contains(unknown, saved.name()),
                        "an unknown tip"),
                () -> assertThrows(CloneReader.ReadFailure.class, () -> reader.contains(saved.name(), unknown),
                        "an unknown commit"));
    }

    /**
     * Asserts that a read fails as {@link CloneReader.ReadFailure} whose cause is the {@link CorruptObjectException}
     * {@code RepositoryReader} of {@code git-core} converts into, which in turn keeps the exception of JGit as its cause.
     */
    private static void assertMalformed(Class<? extends RuntimeException> jgitCause, Executable read, String message) {
        var failure = assertThrows(CloneReader.ReadFailure.class, read, message);
        var corrupt = assertInstanceOf(CorruptObjectException.class, failure.getCause(), message);
        assertInstanceOf(jgitCause, corrupt.getCause(), message);
    }

    /**
     * The commit shapes of {@link MalformedObjects} whose parse JGit 8.0.0 fails unchecked, each with the exception it
     * raises.
     */
    enum CommitShape {

        /** A tree line that is no object id. */
        INVALID_TREE_ID(InvalidObjectIdException.class),

        /** A parent line that is no object id. */
        INVALID_PARENT_ID(InvalidObjectIdException.class),

        /** A commit that ends right after its tree line. */
        ENDS_AFTER_TREE_LINE(ArrayIndexOutOfBoundsException.class),

        /**
         * A parent line naming its own tree: the parse reads the tree line first, so JGit 8.0.0
         * {@code RevWalk.lookupCommit} finds a {@code RevTree} for the parent and casts it.
         */
        PARENT_IS_ITS_TREE(ClassCastException.class),

        /** A commit above the stream threshold of the in-memory object database and the walk load limit. */
        LARGE(LargeObjectException.class);

        private final Class<? extends RuntimeException> raised;

        CommitShape(Class<? extends RuntimeException> raised) {
            this.raised = raised;
        }

        /** Writes the shape into the repository and returns its id. */
        ObjectId write(Repository repository) throws IOException {
            return switch (this) {
                case INVALID_TREE_ID -> MalformedObjects.invalidTreeIdCommit(repository);
                case INVALID_PARENT_ID -> MalformedObjects.invalidParentIdCommit(repository,
                        MalformedObjects.emptyTree(repository));
                case ENDS_AFTER_TREE_LINE -> MalformedObjects.endsAfterTreeLineCommit(repository,
                        MalformedObjects.emptyTree(repository));
                case PARENT_IS_ITS_TREE -> MalformedObjects.parentIsItsTreeCommit(repository,
                        MalformedObjects.emptyTree(repository));
                case LARGE -> large(repository);
            };
        }

        /** Writes a large commit and lets the in-memory object database stream it from its size on. */
        private static ObjectId large(Repository repository) throws IOException {
            int size = MalformedObjects.WALK_LOAD_LIMIT + Generators.integers(1, 4096).next();
            var id = MalformedObjects.largeCommit(repository, MalformedObjects.emptyTree(repository), size);
            ((InMemoryRepository) repository).getObjectDatabase().getReaderOptions().setStreamFileThreshold(size);
            return id;
        }
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(CommitShape.class)
    @DisplayName("GDR-FORMS-5: each malformed commit shape fails every commit read, the JGit exception kept as cause")
    void malformedCommitIsAReadFailure(CommitShape shape, @InMemory Repository repository) throws Exception {
        var broken = shape.write(repository);
        // a reference update parses its target, not the parents of it, so the child may stand on a branch
        var child = commit(repository, List.of(new Entry(word(), FileMode.REGULAR_FILE, blob(repository, word()))),
                broken);
        var other = commit(repository, List.of(new Entry(word(), FileMode.REGULAR_FILE, blob(repository, word()))));
        var draft = StoreReferences.DRAFTS + word() + "/" + word() + "/" + word();
        var branch = Constants.R_HEADS + word();
        point(repository, draft, child);
        point(repository, branch, other);
        var path = word();
        var reader = new CloneReader(repository);
        var attempt = reader.savedCommit(broken.name());
        var raised = shape.raised;

        assertAll(
                () -> assertMalformed(raised, () -> reader.contains(child.name(), other.name()),
                        "contains walks the parent"),
                () -> assertMalformed(raised, () -> reader.trailerValues(broken.name(), word()), "trailerValues"),
                () -> assertMalformed(raised, () -> reader.firstParent(broken.name()), "firstParent"),
                () -> assertMalformed(raised, () -> reader.readAt(broken.name(), path), "readAt"),
                () -> assertMalformed(raised, () -> reader.fileAt(broken.name(), path), "fileAt"),
                () -> assertMalformed(raised, () -> reader.startedFrom(draft, branch, path),
                        "startedFrom walks to the merge base"),
                () -> assertMalformed(raised, () -> attempt.tipContent(path), "the content of a saved commit"),
                () -> assertMalformed(raised, () -> attempt.mode(path), "the mode of a saved commit"),
                () -> assertMalformed(raised, () -> attempt.paths(""), "the paths of a saved commit"),
                () -> assertMalformed(raised, () -> attempt.tipBlobIds(""), "the blob ids of a saved commit"),
                () -> assertMalformed(raised, () -> attempt.tipModes(""), "the modes of a saved commit"));
    }

    @Test
    @DisplayName("GDR-FORMS-5: a tree that ends inside the name of an entry fails every tree read, cause kept")
    void treeCutInANameIsAReadFailure(@InMemory Repository repository) throws Exception {
        var directory = word();
        var name = word();
        var path = directory + "/" + name;
        var truncated = MalformedObjects.commit(repository,
                MalformedObjects.truncatedDirectoryTree(repository, directory, name, TreeCut.IN_NAME), word());
        var ref = Constants.R_HEADS + word();
        point(repository, ref, truncated);
        var reader = new CloneReader(repository);
        var attempt = reader.savedCommit(truncated.name());

        assertAll(
                () -> assertMalformed(ArrayIndexOutOfBoundsException.class, () -> reader.read(ref, path), "read"),
                () -> assertMalformed(ArrayIndexOutOfBoundsException.class, () -> reader.file(ref, path), "file"),
                () -> assertMalformed(ArrayIndexOutOfBoundsException.class, () -> attempt.mode(path),
                        "the mode of a saved commit"),
                () -> assertMalformed(ArrayIndexOutOfBoundsException.class, () -> attempt.paths(directory),
                        "the paths of a saved commit"),
                () -> assertMalformed(ArrayIndexOutOfBoundsException.class, () -> attempt.blobIds(directory),
                        "the blob ids of a saved commit"),
                () -> assertMalformed(ArrayIndexOutOfBoundsException.class, () -> attempt.modes(directory),
                        "the modes of a saved commit"));
    }

    @Test
    @DisplayName("GDR-FORMS-5: a tree that ends inside the object id of an entry fails every read of that id, cause"
            + " kept")
    void treeCutInAnIdIsAReadFailure(@InMemory Repository repository) throws Exception {
        var directory = word();
        var name = word();
        var path = directory + "/" + name;
        var truncated = MalformedObjects.commit(repository,
                MalformedObjects.truncatedDirectoryTree(repository, directory, name, TreeCut.IN_ID), word());
        var ref = Constants.R_HEADS + word();
        point(repository, ref, truncated);
        var reader = new CloneReader(repository);
        var attempt = reader.savedCommit(truncated.name());

        assertAll(
                () -> assertMalformed(ArrayIndexOutOfBoundsException.class, () -> reader.read(ref, path), "read"),
                () -> assertMalformed(ArrayIndexOutOfBoundsException.class, () -> reader.file(ref, path), "file"),
                () -> assertMalformed(ArrayIndexOutOfBoundsException.class, () -> attempt.blobIds(directory),
                        "the blob ids of a saved commit"));
    }

    @Test
    @DisplayName("GDR-FORMS-5: a file above 16 MiB is a read failure, one of exactly 16 MiB is read")
    void fileAboveTheBoundIsAReadFailure(@InMemory Repository repository) throws Exception {
        var atBound = word();
        var above = word();
        var commit = commit(repository, List.of(
                new Entry(atBound, FileMode.REGULAR_FILE, blob(repository, "a".repeat(OutputCheck.MAX_FILE_BYTES))),
                new Entry(above, FileMode.REGULAR_FILE, blob(repository, "a".repeat(OutputCheck.MAX_FILE_BYTES + 1)))));
        point(repository, StoreReferences.MAIN, commit);
        var reader = new CloneReader(repository);

        var failure = assertThrows(CloneReader.ReadFailure.class, () -> reader.read(StoreReferences.MAIN, above),
                "above the bound");

        assertAll(
                () -> assertEquals("too large", failure.getCause().getMessage(), "the reason"),
                () -> assertEquals(OutputCheck.MAX_FILE_BYTES,
                        reader.read(StoreReferences.MAIN, atBound).orElseThrow().length, "at the bound"));
    }

    @Test
    @DisplayName("GDR-FORMS-5: a symbolic link is read as the text it holds, never followed")
    void linkIsReadAsItsText(@InMemory Repository repository) throws Exception {
        var target = word();
        var link = word();
        var commit = commit(repository, List.of(
                new Entry(target, FileMode.REGULAR_FILE, blob(repository, word())),
                new Entry(link, FileMode.SYMLINK, blob(repository, target))));
        point(repository, StoreReferences.MAIN, commit);

        var read = new CloneReader(repository).read(StoreReferences.MAIN, link);

        assertEquals(Optional.of(target), read.map(content -> new String(content, StandardCharsets.UTF_8)),
                "the name of the target, not its content");
    }

    @Test
    @DisplayName("GDR-FORMS-5: a tree above the bound of a tree fails every read that walks it, cause kept")
    void treeAboveTheBoundIsAReadFailure(@InMemory Repository repository) throws Exception {
        // 100 names on three levels: 1,010,100 entries from four small objects, above the 200,000 of a tree
        var large = MalformedObjects.commit(repository, MalformedObjects.repeatingTree(repository, 100, 3), word());
        var reader = new CloneReader(repository);
        var attempt = reader.savedCommit(large.name());

        assertAll(
                () -> assertTooLarge(() -> attempt.paths(""), "the paths of a saved commit"),
                () -> assertTooLarge(() -> attempt.blobIds(""), "the blob ids of a saved commit"),
                () -> assertTooLarge(() -> attempt.modes(""), "the modes of a saved commit"),
                () -> assertEquals(100, attempt.blobIds("r00/r00").size(),
                        "a directory within the bound is still read"));
    }

    /** Asserts that a read fails as {@link CloneReader.ReadFailure} whose cause names the bound of a tree. */
    private static void assertTooLarge(Executable read, String message) {
        var failure = assertThrows(CloneReader.ReadFailure.class, read, message);
        var tooLarge = assertInstanceOf(TreeTooLargeException.class, failure.getCause(), message);
        assertEquals("tree: more than 200000 entries", tooLarge.getMessage(), message);
    }
}
