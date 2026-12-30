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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.nio.file.attribute.PosixFilePermission;
import java.time.Duration;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;


import de.cuioss.git.document.testing.HermeticGitConfiguration;
import de.cuioss.git.document.testing.InMemory;
import de.cuioss.git.document.testing.LocalRepository;
import de.cuioss.git.document.testing.MalformedObjects;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.eclipse.jgit.errors.CorruptObjectException;
import org.eclipse.jgit.internal.storage.file.FileRepository;
import org.eclipse.jgit.lib.ConfigConstants;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.RefDatabase;
import org.eclipse.jgit.lib.RefUpdate;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.storage.file.FileRepositoryBuilder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The checked listing of references of GDR-CORE-23 ({@link RepositoryReader#references(Repository, String)}) against
 * the local-repository fixture: a directory that cannot be listed and a loose reference file JGit 8.0.0 does not answer
 * end it with a {@link ReferenceListingException} that names no reference, where JGit's own listing answers without
 * the reference; a lock file, a packed reference and a reference deleted or created between the two reads do not.
 * <p>
 * Every faulty case first asserts what JGit's own listing answers on a repository opened anew, so the test shows the
 * answer the checked listing replaces. The damaged files need no rights and run everywhere; the two tests that take
 * rights away give them back and are skipped where the file system or the account ignores them.
 * <p>
 * Names are generated; the reference prefixes and the damaged contents are the cases of the requirement and kept as
 * literals.
 */
@EnableGeneratorController
@HermeticGitConfiguration
@DisplayName("RepositoryReader.references (GDR-CORE-23)")
class RepositoryReaderReferencesTest {

    private static final String HEADS = Constants.R_HEADS;

    private static String word() {
        return Generators.strings("abcdefghijklmnopqrstuvwxyz", 8, 16).next();
    }

    private static ObjectId commit(Repository repository) throws IOException {
        return MalformedObjects.commit(repository, MalformedObjects.emptyTree(repository), word());
    }

    private static void set(Repository repository, String name, ObjectId id) throws IOException {
        RefUpdate update = repository.updateRef(name);
        update.setNewObjectId(id);
        update.disableRefLog();
        RefUpdate.Result result = update.forceUpdate();
        assertTrue(result == RefUpdate.Result.NEW || result == RefUpdate.Result.FORCED, () -> "set: " + result);
    }

    private static Repository reopen(Repository repository) throws IOException {
        return new FileRepositoryBuilder().setGitDir(repository.getDirectory()).setMustExist(true).build();
    }

    private static Path file(Repository repository, String name) {
        return repository.getCommonDirectory().toPath().resolve(name);
    }

    private static List<String> names(List<Ref> refs) {
        return refs.stream().map(Ref::getName).sorted().toList();
    }

    /** Asserts that the checked listing below {@code refs/heads/} and the one of every reference end with the fault. */
    private static void assertFault(Repository damaged, String... absentFromMessage) {
        var below = assertThrows(ReferenceListingException.class, () -> RepositoryReader.references(damaged, HEADS),
                "the listing below the prefix ends with the fault");
        var all = assertThrows(ReferenceListingException.class, () -> RepositoryReader.references(damaged),
                "the listing of every reference ends with the fault");
        for (String absent : absentFromMessage) {
            assertAll(
                    () -> assertFalse(below.getMessage().contains(absent), "the message names no reference"),
                    () -> assertFalse(all.getMessage().contains(absent), "the message names no reference"),
                    () -> assertNull(below.getCause(), "no cause that would name one"));
        }
    }

    static Stream<Arguments> damagedContents() {
        return Stream.of(
                Arguments.of("an empty file", ""),
                Arguments.of("a file of 10 bytes", "0123456789"),
                Arguments.of("a file of 41 bytes that is no id", "z".repeat(40) + "\n"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("damagedContents")
    @DisplayName("GDR-CORE-23: a loose reference file that is no reference ends the listing")
    void damagedFileEndsTheListing(String description, String content, @LocalRepository Repository repository)
            throws Exception {
        String branch = word();
        String kept = word();
        set(repository, HEADS + branch, commit(repository));
        set(repository, HEADS + kept, commit(repository));
        Files.writeString(file(repository, HEADS + branch), content);

        try (Repository damaged = reopen(repository)) {
            assertEquals(List.of(HEADS + kept), names(damaged.getRefDatabase().getRefsByPrefix(HEADS)),
                    "JGit alone answers without the reference of " + description);
            assertFault(damaged, branch);
        }
    }

    @Test
    @DisplayName("GDR-CORE-23: a damaged file above an entry of packed-refs ends the listing, where JGit answers the older commit")
    void damagedFileAboveAPackedEntryEndsTheListing(@LocalRepository Repository repository) throws Exception {
        String branch = word();
        ObjectId older = commit(repository);
        set(repository, HEADS + branch, older);
        Files.writeString(file(repository, "packed-refs"), "# pack-refs with: peeled fully-peeled sorted \n" + older.name() + " " + HEADS + branch + "\n");
        Files.writeString(file(repository, HEADS + branch), "");

        try (Repository damaged = reopen(repository)) {
            List<Ref> alone = damaged.getRefDatabase().getRefsByPrefix(HEADS);
            assertAll(
                    () -> assertEquals(List.of(HEADS + branch), names(alone), "JGit alone answers the reference"),
                    () -> assertEquals(Ref.Storage.PACKED, alone.getFirst().getStorage(), "from packed-refs"));
            assertFault(damaged, branch);
        }
    }

    @Test
    @DisplayName("GDR-CORE-23: a reference file that cannot be read ends the listing")
    void unreadableFileEndsTheListing(@LocalRepository Repository repository) throws Exception {
        String branch = word();
        set(repository, HEADS + branch, commit(repository));

        withoutRights(file(repository, HEADS + branch), EnumSet.noneOf(PosixFilePermission.class), () -> {
            try (Repository damaged = reopen(repository)) {
                assertEquals(List.of(), names(damaged.getRefDatabase().getRefsByPrefix(HEADS)),
                        "JGit alone answers without the reference");
                assertFault(damaged, branch);
            }
        });
    }

    @Test
    @DisplayName("GDR-CORE-23: a reference file that cannot be read ends the listing also when JGit remembers it")
    void unreadableFileJGitRemembersEndsTheListing(@LocalRepository Repository repository) throws Exception {
        String branch = word();
        set(repository, HEADS + branch, commit(repository));
        Path reference = file(repository, HEADS + branch);
        // an old file is not read again by JGit 8.0.0 while its size and time are unchanged (FileSnapshot)
        Files.setLastModifiedTime(reference, FileTime.from(Instant.now().minus(Duration.ofHours(1))));

        try (Repository remembering = reopen(repository)) {
            assertEquals(List.of(HEADS + branch), names(RepositoryReader.references(remembering, HEADS)),
                    "the reference is listed while it can be read");
            withoutRights(reference, EnumSet.noneOf(PosixFilePermission.class), () -> {
                assertEquals(List.of(HEADS + branch), names(remembering.getRefDatabase().getRefsByPrefix(HEADS)),
                        "JGit alone answers the reference from its memory");
                assertFault(remembering, branch);
            });
        }
    }

    @Test
    @DisplayName("GDR-CORE-23: a lock directory that cannot be listed is no fault")
    void unlistableLockDirectoryIsNoFault(@LocalRepository Repository repository) throws Exception {
        String branch = word();
        set(repository, HEADS + branch, commit(repository));
        Path lock = Files.createDirectories(file(repository, HEADS + word() + Constants.LOCK_SUFFIX));

        withoutRights(lock, EnumSet.noneOf(PosixFilePermission.class),
                () -> assertEquals(List.of(HEADS + branch), names(RepositoryReader.references(repository, HEADS)),
                        "the listing leaves the lock out, as JGit does"));
    }

    @Test
    @DisplayName("GDR-CORE-23: the extension reftable without the format version it needs keeps the check")
    void reftableExtensionWithoutItsFormatVersionIsChecked(@LocalRepository Repository repository)
            throws Exception {
        String branch = word();
        set(repository, HEADS + branch, commit(repository));
        // JGit 8.0.0 FileRepository reads the extension only from core.repositoryFormatVersion 1 on
        repository.getConfig().setString(ConfigConstants.CONFIG_EXTENSIONS_SECTION, null,
                ConfigConstants.CONFIG_KEY_REF_STORAGE, ConfigConstants.CONFIG_REF_STORAGE_REFTABLE);
        Files.writeString(file(repository, HEADS + branch), "");

        assertThrows(ReferenceListingException.class, () -> RepositoryReader.references(repository, HEADS),
                "the loose references of the repository are checked");
    }

    @Test
    @DisplayName("GDR-CORE-23: a directory that cannot be listed ends the listing")
    void unlistableDirectoryEndsTheListing(@LocalRepository Repository repository) throws Exception {
        String directory = word();
        String branch = word();
        set(repository, HEADS + directory + "/" + branch, commit(repository));

        withoutRights(file(repository, HEADS + directory),
                EnumSet.of(PosixFilePermission.OWNER_WRITE, PosixFilePermission.OWNER_EXECUTE), () -> {
                    try (Repository damaged = reopen(repository)) {
                        assertEquals(List.of(), names(damaged.getRefDatabase().getRefsByPrefix(HEADS)),
                                "JGit alone takes the directory for an empty one");
                        assertFault(damaged, directory, branch);
                        var inside = assertThrows(ReferenceListingException.class,
                                () -> RepositoryReader.references(damaged, HEADS + directory + "/"),
                                "the listing of the directory itself ends with the fault");
                        assertEquals(CheckedReferences.NOT_LISTED + "AccessDeniedException", inside.getMessage(),
                                "the message names the rule and the class");
                    }
                });
    }

    /** A check that runs while a place has fewer rights. */
    @FunctionalInterface
    private interface Check {
        void run() throws IOException;
    }

    private static void withoutRights(Path place, Set<PosixFilePermission> rights, Check check) throws IOException {
        assumeTrue(Files.getFileStore(place).supportsFileAttributeView("posix"),
                "the file system knows no rights of a file");
        var given = Files.getPosixFilePermissions(place);
        Files.setPosixFilePermissions(place, rights);
        try {
            assumeFalse(Files.isReadable(place), "the account reads without the right");
            check.run();
        } finally {
            Files.setPosixFilePermissions(place, given);
        }
    }

    @Test
    @DisplayName("GDR-CORE-23: a lock file, a packed reference and a symbolic reference without a target are no fault")
    void whatIsNoFault(@LocalRepository Repository repository) throws Exception {
        String loose = word();
        String packed = word();
        String locked = word();
        ObjectId id = commit(repository);
        set(repository, HEADS + loose, id);
        Files.writeString(file(repository, "packed-refs"), "# pack-refs with: peeled fully-peeled sorted \n" + id.name() + " " + HEADS + packed + "\n");
        Files.writeString(file(repository, HEADS + locked + Constants.LOCK_SUFFIX), "");
        Files.createDirectories(file(repository, HEADS + word() + Constants.LOCK_SUFFIX));
        Files.writeString(file(repository, HEADS + word()), "ref: " + HEADS + word() + "\n");
        List<String> expected = Stream.of(HEADS + loose, HEADS + packed).sorted().toList();

        try (Repository opened = reopen(repository)) {
            assertAll(
                    () -> assertEquals(expected, names(RepositoryReader.references(opened, HEADS)),
                            "the loose and the packed reference are answered"),
                    () -> assertEquals(expected, names(RepositoryReader.references(opened, Constants.R_REFS)),
                            "below refs/ as well"),
                    () -> assertEquals(names(opened.getRefDatabase().getRefs()),
                            names(RepositoryReader.references(opened)), "every reference is the answer of JGit"));
        }
    }

    /** A repository that runs a step right before each of its first reads of the reference database. */
    private static final class Interleaved extends FileRepository {

        private final Check between;
        private boolean ran;

        Interleaved(File gitDir, Check between) throws IOException {
            super(gitDir);
            this.between = between;
        }

        @Override
        public RefDatabase getRefDatabase() {
            if (!ran) {
                ran = true;
                try {
                    between.run();
                } catch (IOException e) {
                    throw new IllegalStateException(e);
                }
            }
            return super.getRefDatabase();
        }
    }

    @Test
    @DisplayName("GDR-CORE-23: a reference deleted between the two reads is no fault")
    void deletedBetweenTheReadsIsNoFault(@LocalRepository Repository repository) throws Exception {
        String gone = word();
        String kept = word();
        set(repository, HEADS + gone, commit(repository));
        set(repository, HEADS + kept, commit(repository));

        try (Repository raced = new Interleaved(repository.getDirectory(),
                     () -> Files.delete(file(repository, HEADS + gone)))) {
            assertEquals(List.of(HEADS + kept), names(RepositoryReader.references(raced, HEADS)),
                    "the listing answers the reference that is left");
        }
    }

    @Test
    @DisplayName("GDR-CORE-23: a reference that takes the place of a directory between the two reads is no fault")
    void directoryReplacedBetweenTheReadsIsNoFault(@LocalRepository Repository repository) throws Exception {
        String directory = word();
        ObjectId id = commit(repository);
        set(repository, HEADS + directory + "/" + word(), id);

        try (Repository raced = new Interleaved(repository.getDirectory(), () -> {
                 Path replaced = file(repository, HEADS + directory);
                 try (var entries = Files.list(replaced)) {
                     for (Path entry : entries.toList()) {
                         Files.delete(entry);
                     }
                 }
                 Files.delete(replaced);
                 Files.writeString(replaced, id.name() + "\n");
             })) {
            assertEquals(List.of(HEADS + directory), names(RepositoryReader.references(raced, HEADS)),
                    "the listing answers the reference that took the place of the directory");
        }
    }

    @Test
    @DisplayName("GDR-CORE-23: a reference deleted for one below its name between the two reads is no fault")
    void referenceReplacedByADirectoryBetweenTheReadsIsNoFault(@LocalRepository Repository repository)
            throws Exception {
        String branch = word();
        String child = word();
        ObjectId id = commit(repository);
        set(repository, HEADS + branch, id);

        try (Repository raced = new Interleaved(repository.getDirectory(), () -> {
                 Path replaced = file(repository, HEADS + branch);
                 Files.delete(replaced);
                 Files.createDirectory(replaced);
                 Files.writeString(replaced.resolve(child), id.name() + "\n");
             })) {
            assertEquals(List.of(HEADS + branch + "/" + child), names(RepositoryReader.references(raced, HEADS)),
                    "the listing answers the reference below the name of the deleted one");
        }
    }

    @Test
    @DisplayName("GDR-CORE-23: a reference packed between the two reads is no fault")
    void packedBetweenTheReadsIsNoFault(@LocalRepository Repository repository) throws Exception {
        String branch = word();
        ObjectId id = commit(repository);
        set(repository, HEADS + branch, id);

        try (Repository raced = new Interleaved(repository.getDirectory(), () -> {
                 Files.writeString(file(repository, "packed-refs"), "# pack-refs with: peeled fully-peeled sorted \n" + id.name() + " " + HEADS + branch + "\n");
                 Files.delete(file(repository, HEADS + branch));
             })) {
            List<Ref> answered = RepositoryReader.references(raced, HEADS);
            assertAll(
                    () -> assertEquals(List.of(HEADS + branch), names(answered), "the reference is answered"),
                    () -> assertEquals(id, answered.getFirst().getObjectId(), "with its commit"));
        }
    }

    @Test
    @DisplayName("GDR-CORE-23: a reference created between the two reads is no fault")
    void createdBetweenTheReadsIsNoFault(@LocalRepository Repository repository) throws Exception {
        String early = word();
        String late = word();
        ObjectId id = commit(repository);
        set(repository, HEADS + early, id);

        try (Repository raced = new Interleaved(repository.getDirectory(),
                     () -> Files.writeString(file(repository, HEADS + late), id.name() + "\n"))) {
            assertEquals(Stream.of(HEADS + early, HEADS + late).sorted().toList(),
                    names(RepositoryReader.references(raced, HEADS)), "both references are answered");
        }
    }

    @Test
    @DisplayName("GDR-CORE-23: a prefix without a directory, and one below a reference file, answer nothing")
    void prefixWithoutADirectory(@LocalRepository Repository repository) throws Exception {
        String branch = word();
        set(repository, HEADS + branch, commit(repository));

        try (Repository opened = reopen(repository)) {
            assertAll(
                    () -> assertEquals(List.of(), RepositoryReader.references(opened, "refs/" + word() + "/"),
                            "a missing directory holds no reference"),
                    () -> assertEquals(List.of(), RepositoryReader.references(opened, HEADS + branch + "/"),
                            "a reference file in the place of the directory holds none below it"),
                    () -> assertEquals(List.of(HEADS + branch),
                            names(RepositoryReader.references(opened, HEADS + branch.substring(0, 3))),
                            "a prefix that ends within a name answers the names that start with it"));
        }
    }

    @Test
    @DisplayName("GDR-CORE-23: a damaged file outside the prefix does not end the listing of the prefix")
    void damageOutsideThePrefix(@LocalRepository Repository repository) throws Exception {
        String branch = word();
        String tag = word();
        set(repository, HEADS + branch, commit(repository));
        set(repository, Constants.R_TAGS + tag, commit(repository));
        Files.writeString(file(repository, Constants.R_TAGS + tag), "");

        try (Repository damaged = reopen(repository)) {
            assertAll(
                    () -> assertEquals(List.of(HEADS + branch), names(RepositoryReader.references(damaged, HEADS)),
                            "the branches are listed"),
                    () -> assertThrows(ReferenceListingException.class,
                            () -> RepositoryReader.references(damaged, Constants.R_TAGS), "the tags are not"),
                    () -> assertThrows(ReferenceListingException.class, () -> RepositoryReader.references(damaged),
                            "nor every reference"));
        }
    }

    @Test
    @DisplayName("GDR-CORE-23: an in-memory repository keeps the answer of JGit")
    void inMemoryKeepsTheAnswerOfJGit(@InMemory Repository repository) throws Exception {
        String branch = word();
        set(repository, HEADS + branch, commit(repository));

        assertAll(
                () -> assertEquals(List.of(HEADS + branch), names(RepositoryReader.references(repository, HEADS))),
                () -> assertEquals(names(repository.getRefDatabase().getRefs()),
                        names(RepositoryReader.references(repository))));
    }

    @Test
    @DisplayName("GDR-CORE-23: a repository in the reftable format keeps the answer of JGit")
    void reftableKeepsTheAnswerOfJGit(@LocalRepository Repository repository) throws Exception {
        String branch = word();
        set(repository, HEADS + branch, commit(repository));
        ((FileRepository) repository).convertRefStorage("reftable", false, false);
        // an empty file below refs/: no reference file of this format, so no fault of it
        Files.writeString(file(repository, "refs/" + word()), "");

        try (Repository opened = reopen(repository)) {
            assertAll(
                    () -> assertEquals(List.of(HEADS + branch), names(RepositoryReader.references(opened, HEADS))),
                    () -> assertEquals(names(opened.getRefDatabase().getRefs()),
                            names(RepositoryReader.references(opened))));
        }
    }

    @Test
    @DisplayName("GDR-CORE-5: a forced deletion deletes a reference at a commit JGit cannot parse, one not forced refuses")
    void forcedDeletionOfAnUnparsableTip(@LocalRepository Repository repository) throws Exception {
        String branch = HEADS + word();
        ObjectId unparsable = MalformedObjects.endsAfterTreeLineCommit(repository,
                MalformedObjects.emptyTree(repository));
        MalformedObjects.writeLooseRef(repository, branch, unparsable);
        RefUpdate plain = repository.updateRef(branch, true);
        plain.setExpectedOldObjectId(unparsable);

        assertThrows(CorruptObjectException.class, () -> RepositoryReader.delete(repository, plain),
                "a deletion that is not forced reads the commit");
        assertEquals(unparsable, repository.exactRef(branch).getObjectId(), "and leaves the reference");

        var deleted = new ReferenceUpdater(new InCoreWriter()).compareAndDelete(repository, branch, unparsable.name(), 1);

        assertAll(
                () -> assertEquals(GitOutcome.OK, deleted.outcome(), () -> "deleted: " + deleted.detail()),
                () -> assertNull(repository.exactRef(branch), "the reference is gone"));
    }

    @Test
    @DisplayName("GDR-CORE-5: a compare-and-delete of a reference at a commit the repository lacks is OK")
    void forcedDeletionOfAMissingTip(@LocalRepository Repository repository) throws Exception {
        String branch = HEADS + word();
        ObjectId missing = ObjectId.fromString("1234567890".repeat(4));
        MalformedObjects.writeLooseRef(repository, branch, missing);

        var other = new ReferenceUpdater(new InCoreWriter()).compareAndDelete(repository, branch, commit(repository).name(), 1);
        var deleted = new ReferenceUpdater(new InCoreWriter()).compareAndDelete(repository, branch, missing.name(), 1);

        assertAll(
                () -> assertEquals(GitOutcome.CONFLICT, other.outcome(), "another expected id is a conflict"),
                () -> assertEquals(GitOutcome.OK, deleted.outcome(), () -> "deleted: " + deleted.detail()),
                () -> assertNull(repository.exactRef(branch), "the reference is gone"));
    }

    @Test
    @DisplayName("GDR-CORE-23: a prefix with a segment that is no part of a reference name is refused")
    void refusesAPrefixThatLeavesTheReferences(@InMemory Repository repository) {
        assertAll(
                () -> assertThrows(IllegalArgumentException.class,
                        () -> RepositoryReader.references(repository, "refs/../objects/")),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> RepositoryReader.references(repository, "refs/./heads/")));
    }

    @Test
    @DisplayName("GDR-CORE-23: the listing refuses null")
    void refusesNull(@InMemory Repository repository) {
        assertAll(
                () -> assertThrows(NullPointerException.class, () -> RepositoryReader.references(null, HEADS)),
                () -> assertThrows(NullPointerException.class, () -> RepositoryReader.references(repository, null)),
                () -> assertThrows(NullPointerException.class, () -> RepositoryReader.references(null)));
    }
}
