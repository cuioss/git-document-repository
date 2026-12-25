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

import static de.cuioss.git.document.directory.DirectoryFixtures.COMMUNICATION_TYPES;
import static de.cuioss.git.document.directory.DirectoryFixtures.attachedCatalogs;
import static de.cuioss.git.document.directory.DirectoryFixtures.attestation;
import static de.cuioss.git.document.directory.DirectoryFixtures.boundAdministrator;
import static de.cuioss.git.document.directory.DirectoryFixtures.catalogs;
import static de.cuioss.git.document.directory.DirectoryFixtures.commitBytesOnMain;
import static de.cuioss.git.document.directory.DirectoryFixtures.commitOnMain;
import static de.cuioss.git.document.directory.DirectoryFixtures.directory;
import static de.cuioss.git.document.directory.DirectoryFixtures.email;
import static de.cuioss.git.document.directory.DirectoryFixtures.fileOnMain;
import static de.cuioss.git.document.directory.DirectoryFixtures.loggedIn;
import static de.cuioss.git.document.directory.DirectoryFixtures.mainCommit;
import static de.cuioss.git.document.directory.DirectoryFixtures.openPersons;
import static de.cuioss.git.document.directory.DirectoryFixtures.tree;
import static de.cuioss.git.document.directory.DirectoryFixtures.value;
import static de.cuioss.git.document.directory.DirectoryFixtures.word;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.directory.ProfileImages.Sample;
import de.cuioss.git.document.store.Caller;
import de.cuioss.git.document.store.Membership;
import de.cuioss.git.document.store.PersonEntry;
import de.cuioss.git.document.store.SigningKeySource;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.treewalk.TreeWalk;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.api.io.TempDir;

/**
 * GDR-DIR-17: the profile image in the attested writes of the person directory {@code git}, through a real
 * {@code StoreWriter} of the persons' repository over a {@code git-testing} local remote: an image is stored beside the
 * entry, read through {@link GitPersonDirectory#image(String)}, replaced, also by another format, and removed; the same
 * image put again and the removal of an absent image write nothing; the image writes assign initials to an entry
 * written by hand without them, also when the image does not change; the entry holds the reference {@code {format, id}} only; a refused format, an
 * oversized file and a forged header are results with nothing written; an entry deleted and an author no longer bound
 * since the check before the save are refused on the tip of an attempt; an oversized file put on {@code main} by hand is
 * refused by the read; a save that runs a second time because a concurrent write moved {@code main} past a draft a
 * failed save left behind still saves the image; a later write of contacts or initials after a failed image save
 * keeps the stored image; both writes delete the file of a format written by hand that the entry names, never the
 * entry file; and an I/O failure of the stream is the passed-on {@code FAILED}.
 * <p>
 * Every administrator write is authored by an administrator bound to an entry ({@link
 * DirectoryFixtures#boundAdministrator}). The tests assert the image reference and the image bytes, not the whole
 * entry or entry file, so that a further attribute of an entry leaves them valid.
 */
@EnableGeneratorController
@DisplayName("The profile image in the attested writes: GDR-DIR-17")
class ProfileImageWritesTest {

    private static final String AUTHORITY = "https://idp.example";
    private static final Set<Membership> MEMBERSHIPS = Set.of(new Membership("catalogs/team/payments",
            "catalogs/role/security-champion"));

    @TempDir
    Path temp;

    /** The directory of the persons' repository of the alias, unattached. */
    private static GitPersonDirectory directoryOf(String alias) {
        return value(GitPersonDirectory.from(tree(directory(alias), GitPersonDirectory.PROVIDER_ID)));
    }

    /** Opens a clone of the persons' repository signing through the source and attaches the directory to it. */
    private DirectoryFixtures.Opened attached(LocalRemote remote, String alias, GitPersonDirectory persons,
            SigningKeySource signing) {
        var opened = openPersons(remote, alias, tree(directory(alias), GitPersonDirectory.PROVIDER_ID), temp, persons,
                signing);
        value(persons.attach(opened.writer(), opened.repository(), catalogs(opened)));
        return opened;
    }

    private DirectoryFixtures.Opened attached(LocalRemote remote, String alias, GitPersonDirectory persons) {
        return attached(remote, alias, persons, DirectoryFixtures.signing());
    }

    /** Creates the bound entry of a new pair and returns its pair. */
    private static Caller created(GitPersonDirectory persons) {
        var pair = loggedIn(persons, AUTHORITY);
        value(persons.create(pair.authority(), pair.subject(), word(), MEMBERSHIPS, List.of(), attestation()));
        return pair;
    }

    private static String pseudonymOf(GitPersonDirectory persons, Caller pair) {
        return value(persons.pseudonym(pair.authority(), pair.subject()));
    }

    private static DirectoryResult<PersonEntry.Image> saveImage(GitPersonDirectory persons, Caller author,
            String pseudonym, byte[] image) {
        return persons.saveImage(author, attestation(), pseudonym, new ByteArrayInputStream(image), image.length);
    }

    /** The image reference the published entry of a pseudonym holds, or {@code null}. */
    private static PersonEntry.Image referenceOf(GitPersonDirectory persons, String pseudonym) {
        return assertInstanceOf(PersonEntry.Member.class, value(persons.entry(pseudonym)), "a member").image();
    }

    /** The initials the published entry of a pseudonym holds, or {@code null}. */
    private static @Nullable String initialsOf(GitPersonDirectory persons, String pseudonym) {
        return assertInstanceOf(PersonEntry.Member.class, value(persons.entry(pseudonym)), "a member").initials();
    }

    /** The bytes {@link GitPersonDirectory#image(String)} streams for a pseudonym. */
    private static byte[] read(GitPersonDirectory persons, String pseudonym) throws IOException {
        try (var content = value(persons.image(pseudonym))) {
            return content.stream().readAllBytes();
        }
    }

    /** The reference of a stripped image of a format: its format id and its blob id. */
    private static PersonEntry.Image reference(ProfileImage.Format format, byte[] stripped) {
        return new PersonEntry.Image(format.id(), new ObjectInserter.Formatter().idFor(Constants.OBJ_BLOB, stripped)
                .name());
    }

    /** The image files of a pseudonym on the tip of {@code main}, with their content. */
    private static Map<String, byte[]> imageFiles(Repository repository, String pseudonym) throws IOException {
        Map<String, byte[]> files = new HashMap<>();
        try (var walk = new TreeWalk(repository)) {
            walk.addTree(mainCommit(repository).getTree());
            walk.setRecursive(true);
            while (walk.next()) {
                String path = walk.getPathString();
                if (path.startsWith(PersonIndex.PERSONS + pseudonym + ".") && !PersonIndex.isEntryFile(path)) {
                    files.put(path, repository.open(walk.getObjectId(0)).getBytes());
                }
            }
        }
        return files;
    }

    /** The upload references the clone holds, which a consumed or never made upload leaves none of. */
    private static List<String> uploads(DirectoryFixtures.Opened opened) throws IOException {
        return opened.repository().getRefDatabase().getRefsByPrefix("refs/uploads/").stream().map(Ref::getName)
                .toList();
    }

    @Test
    // the signing key source runs in the window after the first attempt ran its step and before its push and moves
    // main, so the push is refused and the second attempt runs the step on the changed tip
    @DisplayName("GDR-DIR-17: saveImage refuses on the tip of an attempt an entry deleted and an author no longer bound since the check before the save, and writes nothing")
    void shouldRefuseSaveImageOnTheTipOfAnAttempt(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), Map.of("README.md", word()));
        var alias = word();
        var persons = directoryOf(alias);
        AtomicReference<Runnable> beforeSign = new AtomicReference<>(() -> {
        });
        AtomicReference<ObjectId> moved = new AtomicReference<>();
        byte[] jpeg = Sample.JPEG.build();

        try (var opened = attached(remote, alias, persons, DirectoryFixtures.hookedSigning(beforeSign))) {
            var administrator = boundAdministrator(persons, AUTHORITY);
            String administratorPath = PersonSave.path(pseudonymOf(persons, administrator));
            String deleted = pseudonymOf(persons, created(persons));
            String kept = pseudonymOf(persons, created(persons));

            beforeSign.set(DirectoryFixtures.changingMain(remote.repository(),
                    files -> files.remove(PersonSave.path(deleted)), moved));
            var ofDeleted = saveImage(persons, administrator, deleted, jpeg);
            ObjectId afterDeleted = mainCommit(remote.repository()).getId();
            ObjectId deletedMove = moved.get();
            beforeSign.set(DirectoryFixtures.changingMain(remote.repository(),
                    files -> files.remove(administratorPath), moved));
            var byUnboundAuthor = saveImage(persons, administrator, kept, jpeg);
            ObjectId afterAuthor = mainCommit(remote.repository()).getId();

            assertAll(
                    () -> assertEquals(new DirectoryResult.PassedOn(new StoreResult.PassedOn(GitOutcome.NOT_FOUND)),
                            ofDeleted.outcome(), () -> "the entry is deleted meanwhile: " + ofDeleted.detail()),
                    () -> assertEquals(GitPersonDirectory.NO_ENTRY, ofDeleted.detail(), "the detail"),
                    () -> assertEquals(deletedMove, afterDeleted, "nothing pushed after the move"),
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.REFUSED), byUnboundAuthor.outcome(),
                            () -> "the author's entry is deleted meanwhile: " + byUnboundAuthor.detail()),
                    () -> assertEquals(GitPersonDirectory.AUTHOR_NOT_BOUND_DETAIL, byUnboundAuthor.detail(),
                            "the detail"),
                    () -> assertEquals(moved.get(), afterAuthor, "nothing pushed after the move"),
                    () -> assertEquals(Map.of(), imageFiles(remote.repository(), deleted), "no image of the deleted"),
                    () -> assertEquals(Map.of(), imageFiles(remote.repository(), kept), "no image of the kept"),
                    () -> assertNull(referenceOf(persons, kept), "the kept entry references no image"),
                    () -> assertEquals(List.of(), uploads(opened), "no upload is left behind"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-17: an image is stored beside the entry, read, replaced by another format and removed by the pair")
    void shouldStoreReadReplaceAndRemove(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), Map.of("README.md", word()));
        var alias = word();
        var persons = directoryOf(alias);
        byte[] png = Sample.PNG.build(ProfileImages.dimension(), ProfileImages.dimension(), ProfileImages.data(), true);
        byte[] strippedPng = value(ProfileImage.check(png)).content();
        byte[] jpeg = Sample.JPEG.build();

        try (var opened = attached(remote, alias, persons)) {
            var pair = created(persons);
            String pseudonym = pseudonymOf(persons, pair);

            var stored = value(saveImage(persons, pair, pseudonym, png));
            var storedFiles = imageFiles(remote.repository(), pseudonym);
            byte[] readBack = read(persons, pseudonym);
            String author = mainCommit(remote.repository()).getAuthorIdent().getName();
            var replaced = value(saveImage(persons, pair, pseudonym, jpeg));
            var replacedFiles = imageFiles(remote.repository(), pseudonym);
            byte[] readReplaced = read(persons, pseudonym);
            String removed = value(persons.removeImage(pair, attestation(), pseudonym));
            var afterRemoval = persons.image(pseudonym);

            String pngPath = ProfileImage.path(pseudonym, ProfileImage.Format.PNG);
            String jpegPath = ProfileImage.path(pseudonym, ProfileImage.Format.JPEG);
            assertAll(
                    () -> assertEquals(reference(ProfileImage.Format.PNG, strippedPng), stored, "the reference"),
                    () -> assertEquals(Set.of(pngPath), storedFiles.keySet(), "one file beside the entry"),
                    () -> assertArrayEquals(strippedPng, storedFiles.get(pngPath), "holding the stripped image"),
                    () -> assertArrayEquals(strippedPng, readBack, "read through image(pseudonym)"),
                    () -> assertEquals(pseudonym, author, "the pair authors the save"),
                    () -> assertEquals(reference(ProfileImage.Format.JPEG, jpeg), replaced, "the new reference"),
                    () -> assertEquals(Set.of(jpegPath), replacedFiles.keySet(), "the file of the former format goes"),
                    () -> assertArrayEquals(jpeg, readReplaced, "the replaced image is read"),
                    () -> assertEquals(pseudonym, removed, "removed"),
                    () -> assertNull(referenceOf(persons, pseudonym), "the entry references no image"),
                    () -> assertEquals(Map.of(), imageFiles(remote.repository(), pseudonym), "no image file"),
                    () -> assertEquals(new StoreResult.PassedOn(GitOutcome.NOT_FOUND), afterRemoval.outcome(),
                            "nothing to read"),
                    () -> assertEquals(GitPersonDirectory.NO_IMAGE, afterRemoval.detail(), "the detail"),
                    () -> assertEquals(List.of(), uploads(opened), "every upload is consumed"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-17: the same image put again, also with other metadata, writes no commit and leaves no upload")
    void shouldWriteNothingForTheSameImage(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), Map.of("README.md", word()));
        var alias = word();
        var persons = directoryOf(alias);
        int width = ProfileImages.dimension();
        int height = ProfileImages.dimension();
        byte[] data = ProfileImages.data();
        byte[] withMetadata = Sample.WEBP_EXTENDED.build(width, height, data, true);
        byte[] withoutMetadata = Sample.WEBP_EXTENDED.build(width, height, data, false);

        try (var opened = attached(remote, alias, persons)) {
            var pair = created(persons);
            String pseudonym = pseudonymOf(persons, pair);
            var stored = value(saveImage(persons, pair, pseudonym, withMetadata));
            ObjectId tip = mainCommit(remote.repository()).getId();

            var again = value(saveImage(persons, pair, pseudonym, withoutMetadata));

            assertAll(
                    () -> assertEquals(stored, again, "the same reference"),
                    () -> assertEquals(tip, mainCommit(remote.repository()).getId(), "no commit"),
                    () -> assertEquals(List.of(), uploads(opened), "no upload is left behind"),
                    () -> assertArrayEquals(withoutMetadata, read(persons, pseudonym), "the image is kept"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-17: the entry holds only the reference {format, id}, never a byte of the image")
    void shouldHoldOnlyTheReference(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), Map.of("README.md", word()));
        var alias = word();
        var persons = directoryOf(alias);
        // image data larger than any entry file, so the size of the file tells whether it holds them
        byte[] image = Sample.WEBP_LOSSLESS.build(ProfileImages.dimension(), ProfileImages.dimension(),
                ProfileImages.data(4096), false);

        try (var ignored = attached(remote, alias, persons)) {
            var pair = created(persons);
            String pseudonym = pseudonymOf(persons, pair);

            var stored = value(saveImage(persons, pair, pseudonym, image));
            String entryFile = fileOnMain(remote.repository(), PersonSave.path(pseudonym)).orElse("");

            assertAll(
                    () -> assertEquals(stored, referenceOf(persons, pseudonym), "the published entry"),
                    () -> assertTrue(entryFile.contains(stored.id()), () -> "the entry file names the id: " + entryFile),
                    () -> assertTrue(entryFile.contains(ProfileImage.Format.WEBP.id()), "and the format"),
                    () -> assertFalse(entryFile.contains(new String(image, UTF_8)), "no byte of the image"),
                    () -> assertTrue(entryFile.length() < image.length, "the file is smaller than the image"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-17: a bound administrator saves the image of a bound and of an unbound entry; an author naming no bound entry is REFUSED")
    void shouldWriteAsBoundAdministrator(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), Map.of("README.md", word()));
        var alias = word();
        var persons = directoryOf(alias);
        byte[] image = Sample.PNG.build();

        try (var ignored = attached(remote, alias, persons)) {
            var administrator = boundAdministrator(persons, AUTHORITY);
            String administratorPseudonym = pseudonymOf(persons, administrator);
            String bound = pseudonymOf(persons, created(persons));
            String unbound = value(persons.saveUnbound(administrator, attestation(), word(), MEMBERSHIPS, List.of()));
            var withoutEntry = loggedIn(persons, AUTHORITY);

            var ofBound = value(saveImage(persons, administrator, bound, image));
            String author = mainCommit(remote.repository()).getAuthorIdent().getName();
            var ofUnbound = value(saveImage(persons, administrator, unbound, image));
            ObjectId tip = mainCommit(remote.repository()).getId();
            var refused = saveImage(persons, withoutEntry, bound, Sample.JPEG.build());

            assertAll(
                    () -> assertEquals(ofBound, referenceOf(persons, bound), "the bound entry"),
                    () -> assertEquals(administratorPseudonym, author, "authored by the administrator"),
                    () -> assertEquals(ofUnbound, referenceOf(persons, unbound), "the unbound entry"),
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.REFUSED), refused.outcome(),
                            "an author without an entry"),
                    () -> assertEquals(GitPersonDirectory.NO_BOUND_ENTRY, refused.detail(),
                            "refused by the resolution of the author, which answers no pair without an entry"),
                    () -> assertEquals(tip, mainCommit(remote.repository()).getId(), "nothing pushed"),
                    () -> assertEquals(ofBound, referenceOf(persons, bound), "the image is kept"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-17: a refused format, an oversized file, a forged header and a stream of another length are MALFORMED, nothing uploaded or written")
    void shouldRefuseImagesAsResults(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), Map.of("README.md", word()));
        var alias = word();
        var persons = directoryOf(alias);
        byte[] svg = ("<svg xmlns=\"http://www.w3.org/2000/svg\"><title>" + word() + "</title></svg>").getBytes(UTF_8);
        byte[] oversized = new byte[ProfileImage.MAX_BYTES + 1];
        byte[] forged = Sample.PNG.build();
        // the length of IHDR, which must be 13
        forged[11] = 12;
        byte[] image = Sample.JPEG.build();

        try (var opened = attached(remote, alias, persons)) {
            var pair = created(persons);
            String pseudonym = pseudonymOf(persons, pair);
            ObjectId tip = mainCommit(remote.repository()).getId();

            Map<String, DirectoryResult<PersonEntry.Image>> results = Map.of(
                    ProfileImage.NOT_AN_IMAGE, saveImage(persons, pair, pseudonym, svg),
                    ProfileImage.TOO_LARGE, saveImage(persons, pair, pseudonym, oversized),
                    ProfileImage.UNREADABLE, saveImage(persons, pair, pseudonym, forged),
                    GitPersonDirectory.IMAGE_STREAM_SHORT, persons.saveImage(pair, attestation(), pseudonym,
                            new ByteArrayInputStream(image), image.length + 1L),
                    GitPersonDirectory.IMAGE_STREAM_LONG, persons.saveImage(pair, attestation(), pseudonym,
                            new ByteArrayInputStream(image), image.length - 1L),
                    GitPersonDirectory.IMAGE_LENGTH_NEGATIVE, persons.saveImage(pair, attestation(), pseudonym,
                            new ByteArrayInputStream(image), -1));

            List<Executable> checks = new ArrayList<>();
            results.forEach((detail, result) -> checks.add(() -> assertAll(detail,
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.MALFORMED), result.outcome()),
                    () -> assertEquals(detail, result.detail()))));
            checks.add(() -> assertEquals(tip, mainCommit(remote.repository()).getId(), "nothing pushed"));
            checks.add(() -> assertNull(referenceOf(persons, pseudonym), "no reference"));
            checks.add(() -> assertEquals(List.of(), uploads(opened), "nothing uploaded"));
            assertAll(checks);
        }
    }

    @Test
    @DisplayName("GDR-DIR-17: the read answers NOT_FOUND without an entry or an image, MALFORMED for a non-pseudonym and for a file replaced by hand")
    void shouldAnswerTheReadAsResults(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), Map.of("README.md", word()));
        var alias = word();
        var persons = directoryOf(alias);
        byte[] image = Sample.PNG.build();

        try (var opened = attached(remote, alias, persons)) {
            var pair = created(persons);
            String pseudonym = pseudonymOf(persons, pair);
            var withoutImage = persons.image(pseudonym);
            var withoutEntry = persons.image(new Pseudonyms().next());
            var notAPseudonym = persons.image(word());
            value(saveImage(persons, pair, pseudonym, image));
            Map<String, byte[]> files = new HashMap<>();
            files.put(PersonSave.path(pseudonym), fileOnMain(remote.repository(), PersonSave.path(pseudonym))
                    .orElseThrow().getBytes(UTF_8));
            files.put(ProfileImage.path(pseudonym, ProfileImage.Format.PNG), Sample.PNG.build());
            commitBytesOnMain(remote.repository(), files);
            value(opened.writer().fetch());

            var replacedByHand = persons.image(pseudonym);

            var notFound = new StoreResult.PassedOn(GitOutcome.NOT_FOUND);
            assertAll(
                    () -> assertEquals(notFound, withoutImage.outcome(), "an entry without an image"),
                    () -> assertEquals(GitPersonDirectory.NO_IMAGE, withoutImage.detail(), "its detail"),
                    () -> assertEquals(notFound, withoutEntry.outcome(), "a pseudonym without an entry"),
                    () -> assertEquals(GitPersonDirectory.NO_ENTRY, withoutEntry.detail(), "its detail"),
                    () -> assertEquals(StoreOutcome.MALFORMED, notAPseudonym.outcome(), "not a pseudonym"),
                    () -> assertEquals(StoreOutcome.MALFORMED, replacedByHand.outcome(), "a file replaced by hand"),
                    () -> assertEquals(GitPersonDirectory.IMAGE_MISMATCH, replacedByHand.detail(), "its detail"));
        }
    }

    @Test
    // a failed save leaves its draft with another image; another instance then removes the image on main, so the
    // clone still holds the image the third save puts: that save discards the left draft and changes nothing on the
    // clone's tip, and the store, finding its draft without changes, runs no step, so the save runs a second time on
    // the fetched tip with an upload of its own
    @DisplayName("GDR-DIR-17: a save that runs a second time, after a concurrent write moved main past a draft a failed save left, saves the image")
    void shouldSaveTheImageWhenTheSaveRunsASecondTime(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), Map.of("README.md", word()));
        var alias = word();
        var one = directoryOf(alias);
        var two = directoryOf(alias);
        var refuseNext = new AtomicBoolean();
        byte[] image = Sample.PNG.build();
        byte[] other = Sample.JPEG.build();

        try (var first = attached(remote, alias, one, DirectoryFixtures.refusingSigning(refuseNext));
             var second = attached(remote, alias, two)) {
            var pair = created(one);
            String pseudonym = pseudonymOf(one, pair);
            var stored = value(saveImage(one, pair, pseudonym, image));
            refuseNext.set(true);
            var failed = saveImage(one, pair, pseudonym, other);
            value(second.writer().fetch());
            value(two.removeImage(pair, attestation(), pseudonym));

            var again = saveImage(one, pair, pseudonym, image);

            assertAll(
                    () -> assertFalse(failed.isOk(), "the failed save leaves its draft"),
                    () -> assertEquals(DirectoryOutcome.OK, again.outcome(), () -> "saved: " + again.detail()),
                    () -> assertEquals(stored, again.value(), "the reference of the image"),
                    () -> assertEquals(Set.of(ProfileImage.path(pseudonym, ProfileImage.Format.PNG)),
                            imageFiles(remote.repository(), pseudonym).keySet(), "main holds the image file"),
                    () -> assertEquals(stored, referenceOf(one, pseudonym), "and the reference"),
                    () -> assertArrayEquals(image, read(one, pseudonym), "the image is read"),
                    () -> assertEquals(List.of(), uploads(first), "every upload is consumed"));
        }
    }

    @Test
    // a save whose signature is refused fails after its draft is written, so the draft that puts the JPEG and deletes
    // the PNG stays; a later write of the same entry by the same pair must commit only what it changes itself
    @DisplayName("GDR-DIR-17: a write of contacts or initials after a failed image save keeps the stored image and its reference and adds no file")
    void shouldKeepTheImageForAWriteAfterAFailedImageSave(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), Map.of(CatalogSnapshot.COMMUNICATION_TYPES, COMMUNICATION_TYPES));
        var alias = word();
        var persons = directoryOf(alias);
        var refuseNext = new AtomicBoolean();
        byte[] png = Sample.PNG.build();
        List<PersonEntry.Contact> contacts = List.of(email(true));

        try (var opened = openPersons(remote, alias, tree(directory(alias), GitPersonDirectory.PROVIDER_ID), temp,
                     persons, DirectoryFixtures.refusingSigning(refuseNext))) {
            value(persons.attach(opened.writer(), opened.repository(), attachedCatalogs(opened)));
            var pair = created(persons);
            String pseudonym = pseudonymOf(persons, pair);
            var stored = value(saveImage(persons, pair, pseudonym, png));
            String pngPath = ProfileImage.path(pseudonym, ProfileImage.Format.PNG);

            refuseNext.set(true);
            var failedBeforeContacts = saveImage(persons, pair, pseudonym, Sample.JPEG.build());
            value(persons.saveContacts(pair, attestation(), pseudonym, contacts));
            var filesAfterContacts = imageFiles(remote.repository(), pseudonym);
            var referenceAfterContacts = referenceOf(persons, pseudonym);
            byte[] readAfterContacts = read(persons, pseudonym);

            refuseNext.set(true);
            var failedBeforeInitials = saveImage(persons, pair, pseudonym, Sample.WEBP_LOSSY.build());
            value(persons.saveInitials(pair, attestation(), pseudonym, "QZX"));
            var filesAfterInitials = imageFiles(remote.repository(), pseudonym);
            var after = assertInstanceOf(PersonEntry.Member.class, value(persons.entry(pseudonym)), "a member");

            assertAll(
                    () -> assertFalse(failedBeforeContacts.isOk(), "the first failed save leaves its draft"),
                    () -> assertFalse(failedBeforeInitials.isOk(), "the second failed save leaves its draft"),
                    () -> assertEquals(Set.of(pngPath), filesAfterContacts.keySet(),
                            "after saveContacts main holds the stored image file only"),
                    () -> assertArrayEquals(png, filesAfterContacts.get(pngPath), "with its bytes"),
                    () -> assertEquals(stored, referenceAfterContacts, "and the entry references it"),
                    () -> assertArrayEquals(png, readAfterContacts, "the image is read"),
                    () -> assertEquals(Set.of(pngPath), filesAfterInitials.keySet(),
                            "after saveInitials main holds the stored image file only"),
                    () -> assertArrayEquals(png, filesAfterInitials.get(pngPath), "with its bytes"),
                    () -> assertEquals(stored, after.image(), "and the entry references it"),
                    () -> assertEquals(contacts, after.contacts(), "saveContacts wrote the contacts"),
                    () -> assertEquals("QZX", after.initials(), "saveInitials wrote the initials"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-17: removeImage of a bound entry without an image writes no commit")
    void shouldWriteNothingWhenRemovingAnAbsentImage(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), Map.of("README.md", word()));
        var alias = word();
        var persons = directoryOf(alias);

        try (var opened = attached(remote, alias, persons)) {
            var pair = created(persons);
            String pseudonym = pseudonymOf(persons, pair);
            var before = value(persons.entry(pseudonym));
            ObjectId tip = mainCommit(remote.repository()).getId();

            var removed = persons.removeImage(pair, attestation(), pseudonym);

            assertAll(
                    () -> assertEquals(DirectoryOutcome.OK, removed.outcome(), () -> "answered: " + removed.detail()),
                    () -> assertEquals(tip, mainCommit(remote.repository()).getId(), "no commit"),
                    () -> assertEquals(before, value(persons.entry(pseudonym)), "the entry is unchanged"),
                    () -> assertEquals(Map.of(), imageFiles(remote.repository(), pseudonym), "no image file"),
                    () -> assertEquals(List.of(), uploads(opened), "no upload"));
        }
    }

    /**
     * Moves {@code main} by one commit in which a manual edit names the image of the entry of a pseudonym by another
     * format: the entry file names that format instead of the stored one, and the image file is moved to that
     * extension, or removed when the extension names the entry file itself.
     */
    private static void handWrittenFormat(Repository repository, String pseudonym, ProfileImage.Format stored,
            String format) {
        DirectoryFixtures.changingMain(repository, files -> {
            String entryPath = PersonSave.path(pseudonym);
            String entry = new String(files.get(entryPath), UTF_8);
            // every string of an entry file is double-quoted, and a generated name is longer than a format
            String quoted = "\"" + stored.id() + "\"";
            assertTrue(entry.contains(quoted), "the entry file names the stored format");
            files.put(entryPath, entry.replace(quoted, "\"" + format + "\"").getBytes(UTF_8));
            byte[] image = files.remove(ProfileImage.path(pseudonym, stored));
            String moved = PersonIndex.PERSONS + pseudonym + "." + format;
            if (!moved.equals(entryPath)) {
                files.put(moved, image);
            }
        }, new AtomicReference<>()).run();
    }

    @Test
    // a manual edit names the image of each entry by the format jpg, which the reading accepts and the module never
    // writes, and moves the image file to that extension
    @DisplayName("GDR-DIR-17: saveImage and removeImage delete the image file of a format written by hand that the entry names")
    void shouldDeleteTheImageFileOfAHandWrittenFormat(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), Map.of("README.md", word()));
        var alias = word();
        var persons = directoryOf(alias);
        byte[] png = Sample.PNG.build();
        byte[] webp = Sample.WEBP_LOSSY.build();

        try (var opened = attached(remote, alias, persons)) {
            var replacing = created(persons);
            String replaced = pseudonymOf(persons, replacing);
            var removing = created(persons);
            String removed = pseudonymOf(persons, removing);
            value(saveImage(persons, replacing, replaced, png));
            value(saveImage(persons, removing, removed, png));
            handWrittenFormat(remote.repository(), replaced, ProfileImage.Format.PNG, "jpg");
            handWrittenFormat(remote.repository(), removed, ProfileImage.Format.PNG, "jpg");
            value(opened.writer().fetch());
            var formatsBefore = List.of(referenceOf(persons, replaced).format(), referenceOf(persons, removed).format());
            var filesBefore = imageFiles(remote.repository(), removed).keySet();

            var saved = value(saveImage(persons, replacing, replaced, webp));
            var removal = persons.removeImage(removing, attestation(), removed);

            assertAll(
                    () -> assertEquals(List.of("jpg", "jpg"), formatsBefore, "the entries read with the format jpg"),
                    () -> assertEquals(Set.of(PersonIndex.PERSONS + removed + ".jpg"), filesBefore,
                            "the image file has that extension"),
                    () -> assertEquals(reference(ProfileImage.Format.WEBP, webp), saved, "the new image is stored"),
                    () -> assertEquals(Set.of(ProfileImage.path(replaced, ProfileImage.Format.WEBP)),
                            imageFiles(remote.repository(), replaced).keySet(),
                            "saveImage deletes the file of the format the entry named"),
                    () -> assertEquals(DirectoryOutcome.OK, removal.outcome(), () -> "removed: " + removal.detail()),
                    () -> assertNull(referenceOf(persons, removed), "the entry references no image"),
                    () -> assertEquals(Map.of(), imageFiles(remote.repository(), removed),
                            "removeImage deletes the file of the format the entry named"),
                    () -> assertEquals(List.of(), uploads(opened), "every upload is consumed"));
        }
    }

    @Test
    // a manual edit names the image of each entry by the format yaml, whose file would be the entry file itself
    @DisplayName("GDR-DIR-17: an image format written by hand that names the entry file never deletes the entry")
    void shouldNeverDeleteTheEntryFileForAHandWrittenFormat(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), Map.of("README.md", word()));
        var alias = word();
        var persons = directoryOf(alias);
        byte[] png = Sample.PNG.build();
        byte[] jpeg = Sample.JPEG.build();

        try (var opened = attached(remote, alias, persons)) {
            var replacing = created(persons);
            String replaced = pseudonymOf(persons, replacing);
            var removing = created(persons);
            String removed = pseudonymOf(persons, removing);
            value(saveImage(persons, replacing, replaced, png));
            value(saveImage(persons, removing, removed, png));
            handWrittenFormat(remote.repository(), replaced, ProfileImage.Format.PNG, "yaml");
            handWrittenFormat(remote.repository(), removed, ProfileImage.Format.PNG, "yaml");
            value(opened.writer().fetch());
            var formatsBefore = List.of(referenceOf(persons, replaced).format(), referenceOf(persons, removed).format());

            var saved = saveImage(persons, replacing, replaced, jpeg);
            var removal = persons.removeImage(removing, attestation(), removed);

            assertAll(
                    () -> assertEquals(List.of("yaml", "yaml"), formatsBefore, "the entries read with the format yaml"),
                    () -> assertEquals(DirectoryOutcome.OK, saved.outcome(), () -> "saved: " + saved.detail()),
                    () -> assertTrue(fileOnMain(remote.repository(), PersonSave.path(replaced)).isPresent(),
                            "saveImage keeps the entry file"),
                    () -> assertEquals(reference(ProfileImage.Format.JPEG, jpeg), referenceOf(persons, replaced),
                            "and the entry references the new image"),
                    () -> assertEquals(DirectoryOutcome.OK, removal.outcome(), () -> "removed: " + removal.detail()),
                    () -> assertTrue(fileOnMain(remote.repository(), PersonSave.path(removed)).isPresent(),
                            "removeImage keeps the entry file"),
                    () -> assertNull(referenceOf(persons, removed), "and the entry references no image"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-17: an I/O failure of the image stream is the passed-on FAILED naming the class only, nothing uploaded or written")
    void shouldAnswerAFailingStreamAsFailed(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), Map.of("README.md", word()));
        var alias = word();
        var persons = directoryOf(alias);
        String secret = word();
        var failing = new InputStream() {

            @Override
            public int read() throws IOException {
                throw new IOException(secret);
            }

            @Override
            public int read(byte[] buffer, int offset, int length) throws IOException {
                throw new IOException(secret);
            }
        };

        try (var opened = attached(remote, alias, persons)) {
            var pair = created(persons);
            String pseudonym = pseudonymOf(persons, pair);
            ObjectId tip = mainCommit(remote.repository()).getId();

            var result = persons.saveImage(pair, attestation(), pseudonym, failing, Sample.PNG.build().length);

            assertAll(
                    () -> assertEquals(new DirectoryResult.PassedOn(new StoreResult.PassedOn(GitOutcome.FAILED)),
                            result.outcome(), () -> "failed: " + result.detail()),
                    () -> assertEquals("image: " + IOException.class.getSimpleName(), result.detail(),
                            "the detail names the class of the exception only"),
                    () -> assertEquals(tip, mainCommit(remote.repository()).getId(), "nothing pushed"),
                    () -> assertNull(referenceOf(persons, pseudonym), "no reference"),
                    () -> assertEquals(List.of(), uploads(opened), "nothing uploaded"));
        }
    }

    @Test
    // the entries are created through the directory and their initials then removed on main by hand, so each write
    // meets a bound entry without initials; for the save of the same image and the removal of an absent image only the
    // initials the step adds make the commit
    @DisplayName("GDR-DIR-17, GDR-DIR-18: saveImage and removeImage assign initials to a hand-written entry without them, also when the image does not change")
    void shouldAssignInitialsThroughTheImageWrites(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), Map.of("README.md", word()));
        var alias = word();
        var persons = directoryOf(alias);
        byte[] png = Sample.PNG.build();
        byte[] jpeg = Sample.JPEG.build();

        try (var opened = attached(remote, alias, persons)) {
            var newPair = created(persons);
            String newImage = pseudonymOf(persons, newPair);
            var samePair = created(persons);
            String sameImage = pseudonymOf(persons, samePair);
            var removePair = created(persons);
            String noImage = pseudonymOf(persons, removePair);
            var stored = value(saveImage(persons, samePair, sameImage, png));
            DirectoryFixtures.withoutInitialsOnMain(remote.repository(), newImage, sameImage, noImage);
            value(opened.writer().fetch());
            var beforeWrites = Arrays.asList(initialsOf(persons, newImage), initialsOf(persons, sameImage),
                    initialsOf(persons, noImage));

            var saved = value(saveImage(persons, newPair, newImage, jpeg));
            ObjectId beforeSame = mainCommit(remote.repository()).getId();
            var again = value(saveImage(persons, samePair, sameImage, png));
            ObjectId afterSame = mainCommit(remote.repository()).getId();
            var removed = persons.removeImage(removePair, attestation(), noImage);
            ObjectId afterRemoval = mainCommit(remote.repository()).getId();

            assertAll(
                    () -> assertEquals(Arrays.asList(null, null, null), beforeWrites,
                            "the entries read without initials"),
                    () -> assertEquals(saved, referenceOf(persons, newImage), "the new image is stored"),
                    () -> assertNotNull(initialsOf(persons, newImage), "and initials assigned"),
                    () -> assertEquals(stored, again, "the same image keeps its reference"),
                    () -> assertNotEquals(beforeSame, afterSame, "the initials make a commit"),
                    () -> assertNotNull(initialsOf(persons, sameImage), "initials assigned with the same image"),
                    () -> assertEquals(DirectoryOutcome.OK, removed.outcome(), () -> "removed: " + removed.detail()),
                    () -> assertNotEquals(afterSame, afterRemoval, "the initials make a commit"),
                    () -> assertNotNull(initialsOf(persons, noImage), "initials assigned without an image"),
                    () -> assertNull(referenceOf(persons, noImage), "and still no image"),
                    () -> assertEquals(List.of(), uploads(opened), "every upload is consumed"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-17: an image file on main above 256 KiB is refused by the read, REFUSED_BY_POLICY")
    void shouldRefuseAnOversizedImageFileOnRead(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), Map.of("README.md", word()));
        var alias = word();
        var persons = directoryOf(alias);

        try (var opened = attached(remote, alias, persons)) {
            var pair = created(persons);
            String pseudonym = pseudonymOf(persons, pair);
            value(saveImage(persons, pair, pseudonym, Sample.PNG.build()));
            Map<String, byte[]> files = new HashMap<>();
            files.put(PersonSave.path(pseudonym), fileOnMain(remote.repository(), PersonSave.path(pseudonym))
                    .orElseThrow().getBytes(UTF_8));
            files.put(ProfileImage.path(pseudonym, ProfileImage.Format.PNG), new byte[ProfileImage.MAX_BYTES + 1]);
            commitBytesOnMain(remote.repository(), files);
            value(opened.writer().fetch());

            var oversized = persons.image(pseudonym);

            assertAll(
                    () -> assertEquals(new StoreResult.PassedOn(GitOutcome.REFUSED_BY_POLICY), oversized.outcome(),
                            "a file above the limit is not served"),
                    () -> assertEquals(GitPersonDirectory.IMAGE_FILE_TOO_LARGE, oversized.detail(), "its detail"));
        }
    }
}
