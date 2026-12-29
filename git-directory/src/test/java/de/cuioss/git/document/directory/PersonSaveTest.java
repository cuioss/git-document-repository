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
package de.cuioss.git.document.directory;

import static de.cuioss.git.document.directory.DirectoryFixtures.attestation;
import static de.cuioss.git.document.directory.DirectoryFixtures.catalogs;
import static de.cuioss.git.document.directory.DirectoryFixtures.commitOnMain;
import static de.cuioss.git.document.directory.DirectoryFixtures.directory;
import static de.cuioss.git.document.directory.DirectoryFixtures.fileOnMain;
import static de.cuioss.git.document.directory.DirectoryFixtures.mainCommit;
import static de.cuioss.git.document.directory.DirectoryFixtures.openPersons;
import static de.cuioss.git.document.directory.DirectoryFixtures.tree;
import static de.cuioss.git.document.directory.DirectoryFixtures.value;
import static de.cuioss.git.document.directory.DirectoryFixtures.word;
import static de.cuioss.git.document.directory.PersonSave.path;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.store.Caller;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.Draft;
import de.cuioss.git.document.store.DraftQuery;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.testing.InMemory;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.MalformedObjects;
import de.cuioss.git.document.testing.MalformedObjects.TreeCut;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.eclipse.jgit.errors.CorruptObjectException;
import org.eclipse.jgit.errors.InvalidObjectIdException;
import org.eclipse.jgit.errors.LargeObjectException;
import org.eclipse.jgit.internal.storage.dfs.InMemoryRepository;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.ObjectReader;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.treewalk.TreeWalk;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * GDR-DIR-3, GDR-DIR-5: one save of a person entry through {@link PersonSave} against a {@code git-testing} local
 * remote: what a draft a former save left behind changes about it, and that a save changing nothing writes no draft.
 */
@EnableGeneratorController
@DisplayName("One save of a person entry")
class PersonSaveTest {

    private static final String AUTHORITY = "https://idp.example";

    @TempDir
    Path temp;

    /**
     * The caller of the saves: a pair whose bound entry every commit of a test carries, since a pair without an entry
     * authors no write.
     */
    private final DirectoryFixtures.SeededAdministrator seeded = DirectoryFixtures.SeededAdministrator.of(AUTHORITY);

    /** Commits the files and the caller's entry onto {@code main} of the remote. */
    private ObjectId commit(LocalRemote remote, Map<String, String> files) throws IOException {
        return commitOnMain(remote.repository(), seeded.with(files));
    }

    private static List<GitTreeEdit> put(String path, String content) {
        return List.of(new GitTreeEdit.Put(path, content.getBytes(StandardCharsets.UTF_8)));
    }

    /** A writer of the persons' repository with its directory, and the caller of its saves. */
    private record Persons(DirectoryFixtures.Opened opened, Caller caller) implements AutoCloseable {

        PersonSave.Result save(String entry, String content, PersonSave.Check check) {
            return PersonSave.save(opened.writer(), opened.repository(), caller, entry, attestation(),
                    put(path(entry), content), "save", null, check);
        }

        @Override
        public void close() {
            opened.close();
        }
    }

    private Persons attached(LocalRemote remote) {
        var alias = word();
        var tree = tree(directory(alias), GitPersonDirectory.PROVIDER_ID);
        var persons = value(GitPersonDirectory.from(tree, new Pseudonyms()::next, () -> {
        }));
        var opened = openPersons(remote, alias, tree, temp, persons);
        value(persons.attach(opened.writer(), opened.repository(), catalogs(opened)));
        return new Persons(opened, seeded.caller());
    }

    @Test
    @DisplayName("GDR-DIR-3: a save of the former value saves it, although a refused save left its draft and main moved on")
    void shouldSaveFormerValueOverALeftoverDraft(@Remote LocalRemote remote) throws Exception {
        String entry = new Pseudonyms().next();
        String former = "name: " + word() + "\n";
        String refused = "name: " + word() + word() + "\n";
        String other = "name: " + word() + word() + word() + "\n";
        commit(remote, Map.of(path(entry), former));

        try (var persons = attached(remote)) {
            var first = persons.save(entry, refused,
                    tip -> new PersonSave.Refuse(PersonSave.Reason.ENTRY_BOUND, null));
            commit(remote, Map.of(path(entry), other));

            var again = persons.save(entry, former, tip -> new PersonSave.Proceed(List.of()));

            assertInstanceOf(PersonSave.Refused.class, first, "the first save leaves its draft");
            var saved = assertInstanceOf(PersonSave.Saved.class, again, () -> "the save succeeds: " + again);
            assertAll(
                    () -> assertEquals(former, fileOnMain(remote.repository(), path(entry)).orElse(""),
                            "main holds the value of the save"),
                    () -> assertEquals(mainCommit(remote.repository()).getName(), saved.commitId(), "its commit"),
                    () -> assertTrue(saved.written(), "which the save wrote"));
        }
    }

    @Test
    // the first check, on the clone's tip before the first run writes its draft, lets another writer commit the same
    // value on main and fetches it, so the draft is written on a tip that holds it already, the store finds the draft
    // unchanged, asks no step and the save runs a second time; that run's
    // edits change nothing on the clone, so it checks the fetched tip, where a draft is added and the check adds an
    // edit, and it writes its draft with newDraft, which keeps the added one
    @DisplayName("GDR-DIR-3: a draft another writer adds before the second run writes is kept and the save is a conflict")
    void shouldKeepADraftAddedBetweenTheTwoRuns(@Remote LocalRemote remote) throws Exception {
        String entry = new Pseudonyms().next();
        String former = "name: " + word() + "\n";
        String saved = "name: " + word() + word() + "\n";
        String concurrent = "name: " + word() + word() + word() + word() + "\n";
        commit(remote, Map.of(path(entry), former));

        try (var persons = attached(remote)) {
            var writer = persons.opened().writer();
            var key = new DocumentKey(PersonSave.PERSONS, entry);
            var checks = new AtomicInteger();
            var added = new AtomicReference<String>();
            var moved = new AtomicReference<ObjectId>();

            var again = persons.save(entry, saved, tip -> {
                int check = checks.incrementAndGet();
                if (check == 1) {
                    try {
                        moved.set(commit(remote, Map.of(path(entry), saved)));
                    } catch (IOException e) {
                        throw new UncheckedIOException(e);
                    }
                    value(writer.fetch());
                    return new PersonSave.Proceed(List.of());
                }
                added.set(value(writer.draft(persons.caller(), key, put(path(entry), concurrent), "concurrent")));
                return new PersonSave.Proceed(put("README.md", word()));
            });

            var author = value(writer.pseudonym(persons.caller()));
            var failed = assertInstanceOf(PersonSave.Failed.class, again, () -> "the save is a conflict: " + again);
            assertAll(
                    () -> assertEquals(2, checks.get(), "the second run checked the fetched tip"),
                    () -> assertEquals(new StoreResult.PassedOn(GitOutcome.CONFLICT), failed.result().outcome()),
                    () -> assertEquals(List.of(added.get()),
                            value(writer.draftFinder().find(DraftQuery.of(author))).stream().map(Draft::commitId).toList(),
                            "the added draft is kept as it was written"),
                    () -> assertEquals(moved.get(), mainCommit(remote.repository()).getId(), "main is unchanged"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-3: a save discards the draft a refused save of the same entry left, so it commits only its own edits")
    void shouldDiscardTheDraftARefusedSaveLeft(@Remote LocalRemote remote) throws Exception {
        String entry = new Pseudonyms().next();
        String other = new Pseudonyms().next();
        String former = "name: " + word() + "\n";
        String changed = "name: " + word() + word() + "\n";
        commit(remote, Map.of(path(entry), former));

        try (var persons = attached(remote)) {
            var refused = PersonSave.save(persons.opened().writer(), persons.opened().repository(), persons.caller(),
                    entry, attestation(), List.of(new GitTreeEdit.Put(path(entry), changed.getBytes(
                            StandardCharsets.UTF_8)), new GitTreeEdit.Put(path(other), former.getBytes(
                            StandardCharsets.UTF_8))), "save", null,
                    tip -> new PersonSave.Refuse(PersonSave.Reason.ENTRY_BOUND, null));

            var again = persons.save(entry, changed, tip -> new PersonSave.Proceed(List.of()));

            assertInstanceOf(PersonSave.Refused.class, refused, "the refused save leaves its draft");
            assertInstanceOf(PersonSave.Saved.class, again, () -> "the save succeeds: " + again);
            assertAll(
                    () -> assertEquals(changed, fileOnMain(remote.repository(), path(entry)).orElse(""),
                            "main holds the edit of the save"),
                    () -> assertTrue(fileOnMain(remote.repository(), path(other)).isEmpty(),
                            "and not the other file the left draft put"));
        }
    }

    @Test
    // a loose draft reference whose first 40 characters are no object id, locked by another writer: the discard the
    // first run makes before its draft cannot give the file up and fails
    @DisplayName("GDR-DIR-3: a save whose discard of the author's draft fails ends as FAILED and writes nothing")
    void shouldWriteNothingWhenTheDiscardFails(@Remote LocalRemote remote) throws Exception {
        String entry = new Pseudonyms().next();
        String former = "name: " + word() + "\n";
        String changed = "name: " + word() + word() + "\n";
        ObjectId tip = commit(remote, Map.of(path(entry), former));

        try (var persons = attached(remote)) {
            var clone = persons.opened().repository();
            String author = value(persons.opened().writer().pseudonym(persons.caller()));
            String draftRef = value(StoreReferences.draft(author, new DocumentKey(PersonSave.PERSONS, entry)));
            String garbage = "z".repeat(Constants.OBJECT_ID_STRING_LENGTH) + "\n";
            Path loose = clone.getDirectory().toPath().resolve(draftRef);
            Files.createDirectories(loose.getParent());
            Files.writeString(loose, garbage);
            Path lock = loose.resolveSibling(loose.getFileName() + ".lock");
            Files.createFile(lock);

            var result = persons.save(entry, changed, onTip -> new PersonSave.Proceed(List.of()));
            Files.delete(lock);

            var failed = assertInstanceOf(PersonSave.Failed.class, result, () -> "the save fails: " + result);
            assertAll(
                    () -> assertEquals(new StoreResult.PassedOn(GitOutcome.FAILED), failed.result().outcome(),
                            "the failure of the discard, passed on"),
                    () -> assertEquals(draftRef + ": FileAlreadyExistsException", failed.result().detail(),
                            "naming the reference and the class of the error only"),
                    () -> assertEquals(tip, mainCommit(remote.repository()).getId(), "nothing pushed"),
                    () -> assertEquals(former, fileOnMain(remote.repository(), path(entry)).orElse(""),
                            "main keeps the entry"),
                    () -> assertEquals(garbage, Files.readString(loose),
                            "and no draft is written"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-3: a save gives up the author's leftover draft whose reference file is no reference and commits its own changes")
    void shouldGiveUpADamagedLeftoverDraft(@Remote LocalRemote remote) throws Exception {
        String entry = new Pseudonyms().next();
        String changed = "name: " + word() + word() + "\n";
        commit(remote, Map.of(path(entry), "name: " + word() + "\n"));

        try (var persons = attached(remote)) {
            var clone = persons.opened().repository();
            String author = value(persons.opened().writer().pseudonym(persons.caller()));
            String draftRef = value(StoreReferences.draft(author, new DocumentKey(PersonSave.PERSONS, entry)));
            Path loose = clone.getDirectory().toPath().resolve(draftRef);
            Files.createDirectories(loose.getParent());
            Files.writeString(loose, "");

            var result = persons.save(entry, changed, onTip -> new PersonSave.Proceed(List.of()));

            assertAll(
                    () -> assertInstanceOf(PersonSave.Saved.class, result, () -> "the save succeeds: " + result),
                    () -> assertEquals(changed, fileOnMain(remote.repository(), path(entry)).orElse(""),
                            "main holds the changed entry"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-17: a put by blob id is saved with an upload made for its draft, and putting the same blob again uploads nothing and writes nothing")
    void shouldSavePutBlobAndCompareByBlobId(@Remote LocalRemote remote) throws Exception {
        String entry = new Pseudonyms().next();
        String imagePath = ProfileImage.path(entry, ProfileImage.Format.PNG);
        byte[] image = ProfileImages.Sample.PNG.build();
        String blobId = new ObjectInserter.Formatter().idFor(Constants.OBJ_BLOB, image).name();
        commit(remote, Map.of(path(entry), "name: " + word() + "\n"));

        try (var persons = attached(remote)) {
            var uploads = new AtomicInteger();
            PersonSave.Uploads upload = () -> {
                uploads.incrementAndGet();
                var uploaded = persons.opened().writer().binaries().upload(new ByteArrayInputStream(image),
                        image.length, ProfileImage.MAX_BYTES, ProfileImage.uploadCheck(ProfileImage.Format.PNG));
                return StoreResult.ok(Map.of(imagePath, value(uploaded)));
            };
            List<GitTreeEdit> edits = List.of(new GitTreeEdit.PutBlob(imagePath, blobId));

            var first = PersonSave.save(persons.opened().writer(), persons.opened().repository(), persons.caller(),
                    entry, attestation(), edits, upload, "save", null, tip -> new PersonSave.Proceed(List.of()));
            ObjectId afterFirst = mainCommit(remote.repository()).getId();
            int uploadsOfFirst = uploads.get();
            var again = PersonSave.save(persons.opened().writer(), persons.opened().repository(), persons.caller(),
                    entry, attestation(), edits, upload, "save", null, tip -> new PersonSave.Proceed(List.of()));

            var saved = assertInstanceOf(PersonSave.Saved.class, first, () -> "the put is saved: " + first);
            var unchanged = assertInstanceOf(PersonSave.Saved.class, again, () -> "the same put: " + again);
            assertAll(
                    () -> assertTrue(saved.written(), "the first save writes a commit"),
                    () -> assertEquals(1, uploadsOfFirst, "one upload for its draft"),
                    () -> assertEquals(ObjectId.fromString(blobId), blobOn(remote.repository(), imagePath),
                            "main holds the blob by its id"),
                    () -> assertFalse(unchanged.written(), "the same blob again writes nothing"),
                    () -> assertEquals(1, uploads.get(), "and uploads nothing"),
                    () -> assertEquals(afterFirst, mainCommit(remote.repository()).getId(), "no commit"));
        }
    }

    @Test
    // a symbolic link whose target is the bytes of the image has the blob id of the image, but the binaries of the store
    // read regular and executable files only, so the link must give way to an image file of the same blob
    @DisplayName("GDR-DIR-17: a put by blob id over a symbolic link of the same blob replaces it by a regular file, which then counts as unchanged")
    void shouldReplaceSymbolicLinkOfTheSameBlob(@Remote LocalRemote remote) throws Exception {
        String entry = new Pseudonyms().next();
        String imagePath = ProfileImage.path(entry, ProfileImage.Format.PNG);
        byte[] image = ProfileImages.Sample.PNG.build();
        String blobId = new ObjectInserter.Formatter().idFor(Constants.OBJ_BLOB, image).name();
        Map<String, byte[]> files = new TreeMap<>();
        seeded.with(Map.of(path(entry), "name: " + word() + "\n"))
                .forEach((file, text) -> files.put(file, text.getBytes(StandardCharsets.UTF_8)));
        files.put(imagePath, image);
        DirectoryFixtures.commitBytesOnMain(remote.repository(), files, Set.of(imagePath));

        try (var persons = attached(remote)) {
            PersonSave.Uploads upload = () -> StoreResult.ok(Map.of(imagePath, value(persons.opened().writer()
                    .binaries().upload(new ByteArrayInputStream(image), image.length, ProfileImage.MAX_BYTES,
                    ProfileImage.uploadCheck(ProfileImage.Format.PNG)))));
            List<GitTreeEdit> edits = List.of(new GitTreeEdit.PutBlob(imagePath, blobId));

            var first = PersonSave.save(persons.opened().writer(), persons.opened().repository(), persons.caller(),
                    entry, attestation(), edits, upload, "save", null, tip -> new PersonSave.Proceed(List.of()));
            ObjectId afterFirst = mainCommit(remote.repository()).getId();
            var again = PersonSave.save(persons.opened().writer(), persons.opened().repository(), persons.caller(),
                    entry, attestation(), edits, upload, "save", null, tip -> new PersonSave.Proceed(List.of()));

            var replaced = assertInstanceOf(PersonSave.Saved.class, first, () -> "the put is saved: " + first);
            var unchanged = assertInstanceOf(PersonSave.Saved.class, again, () -> "the same put: " + again);
            assertAll(
                    () -> assertTrue(replaced.written(), "the link is replaced by a commit"),
                    () -> assertEquals(FileMode.REGULAR_FILE, modeOn(remote.repository(), imagePath),
                            "main holds a regular file at the path"),
                    () -> assertEquals(ObjectId.fromString(blobId), blobOn(remote.repository(), imagePath),
                            "of the blob of the image"),
                    () -> assertFalse(unchanged.written(), "the regular image again writes nothing"),
                    () -> assertEquals(afterFirst, mainCommit(remote.repository()).getId(), "no commit"));
        }
    }

    /** The mode of a file on the tip of {@code main}, or {@link FileMode#MISSING} when it holds none there. */
    private static FileMode modeOn(Repository repository, String path) throws IOException {
        try (var walk = TreeWalk.forPath(repository, path, mainCommit(repository).getTree())) {
            return walk == null ? FileMode.MISSING : walk.getFileMode(0);
        }
    }

    /** The blob id of a file on the tip of {@code main}, or the zero id when it holds none there. */
    private static ObjectId blobOn(Repository repository, String path) throws IOException {
        try (var walk = TreeWalk.forPath(repository, path, mainCommit(repository).getTree())) {
            return walk == null ? ObjectId.zeroId() : walk.getObjectId(0);
        }
    }

    @Test
    @DisplayName("GDR-DIR-5: a save that changes nothing checks the attestation as a save does")
    void shouldCheckTheAttestationOfAnUnchangedSave(@Remote LocalRemote remote) throws Exception {
        String entry = new Pseudonyms().next();
        String held = "name: " + word() + "\n";
        ObjectId tip = commitOnMain(remote.repository(), Map.of(path(entry), held));
        var alias = word();
        var tree = tree(directory(alias), GitPersonDirectory.PROVIDER_ID);
        tree.put("commit", Map.of("required-trailers", List.of("Required-Key")));
        var directory = value(GitPersonDirectory.from(tree, new Pseudonyms()::next, () -> {
        }));
        var opened = openPersons(remote, alias, tree, temp, directory);
        value(directory.attach(opened.writer(), opened.repository(), catalogs(opened)));

        try (var persons = new Persons(opened, Caller.of(AUTHORITY, word()))) {
            var result = persons.save(entry, held, view -> new PersonSave.Proceed(List.of()));

            var failed = assertInstanceOf(PersonSave.Failed.class, result, () -> "refused: " + result);
            assertAll(
                    () -> assertEquals(StoreOutcome.MALFORMED, failed.result().outcome()),
                    () -> assertEquals(tip, mainCommit(remote.repository()).getId(), "no commit"));
        }
    }

    /**
     * Asserts that the blob id read fails as {@link UncheckedIOException} whose cause is the
     * {@link CorruptObjectException} of {@code RepositoryReader} of {@code git-core}, which keeps the exception of JGit
     * as its cause.
     */
    private static void assertMalformed(Class<? extends RuntimeException> jgitCause, Executable read, String message) {
        var failure = assertThrows(UncheckedIOException.class, read, message);
        var corrupt = assertInstanceOf(CorruptObjectException.class, failure.getCause(), message);
        assertInstanceOf(jgitCause, corrupt.getCause(), message);
    }

    /** The malformed commit shapes of {@link MalformedObjects}, each with the exception JGit 8.0.0 raises on it. */
    enum CommitShape {

        /** A tree line that is no object id. */
        INVALID_TREE_ID(InvalidObjectIdException.class),

        /** A parent line that is no object id. */
        INVALID_PARENT_ID(InvalidObjectIdException.class),

        /** A commit that ends right after its tree line. */
        ENDS_AFTER_TREE_LINE(ArrayIndexOutOfBoundsException.class),

        /** A parent line naming its own tree, which JGit 8.0.0 {@code RevWalk.lookupCommit} casts. */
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
    @DisplayName("GDR-DIR-3: the blob id of the person save fails as an I/O failure on a commit JGit cannot parse")
    void shouldFailTheBlobIdOfAMalformedCommit(CommitShape shape, @InMemory Repository repository) throws Exception {
        var broken = shape.write(repository);
        String entry = new Pseudonyms().next();

        try (ObjectReader reader = repository.newObjectReader()) {
            var objects = PersonSave.TipObjects.of(reader);

            assertMalformed(shape.raised, () -> objects.blobId(broken.name(), path(entry)), shape.name());
        }
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(TreeCut.class)
    @DisplayName("GDR-DIR-3: the blob id of the person save fails as an I/O failure on a tree cut inside its entry")
    void shouldFailTheBlobIdOfATruncatedTree(TreeCut cut, @InMemory Repository repository) throws Exception {
        String persons = PersonIndex.PERSONS.substring(0, PersonIndex.PERSONS.length() - 1);
        String entry = new Pseudonyms().next();
        var truncated = MalformedObjects.commit(repository,
                MalformedObjects.truncatedDirectoryTree(repository, persons, entry + ".yaml", cut), word());

        try (ObjectReader reader = repository.newObjectReader()) {
            var objects = PersonSave.TipObjects.of(reader);

            assertMalformed(ArrayIndexOutOfBoundsException.class,
                    () -> objects.blobId(truncated.name(), path(entry)), cut.name());
        }
    }

    @Test
    @DisplayName("GDR-DIR-5: a save that changes nothing runs its check without a draft and writes no commit")
    void shouldWriteNoDraftForAnUnchangedSave(@Remote LocalRemote remote) throws Exception {
        String entry = new Pseudonyms().next();
        String held = "name: " + word() + "\n";
        ObjectId tip = commit(remote, Map.of(path(entry), held));

        try (var persons = attached(remote)) {
            var author = value(persons.opened().writer().pseudonym(persons.caller()));
            List<Integer> draftsAtCheck = new ArrayList<>();

            var result = persons.save(entry, held, view -> {
                draftsAtCheck.add(value(persons.opened().writer().draftFinder().find(DraftQuery.of(author))).size());
                return new PersonSave.Proceed(List.of());
            });

            assertAll(
                    () -> assertEquals(new PersonSave.Saved(tip.name(), false), result, "saved with the tip"),
                    () -> assertEquals(List.of(0), draftsAtCheck, "the check ran once, with no draft written"),
                    () -> assertEquals(tip, mainCommit(remote.repository()).getId(), "no commit"));
        }
    }
}
