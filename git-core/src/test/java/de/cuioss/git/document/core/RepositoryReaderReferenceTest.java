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
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;


import de.cuioss.git.document.core.GitIdentity.Resolution;
import de.cuioss.git.document.testing.HermeticGitConfiguration;
import de.cuioss.git.document.testing.InMemory;
import de.cuioss.git.document.testing.LocalRepository;
import de.cuioss.git.document.testing.MalformedObjects;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.eclipse.jgit.internal.storage.file.RefDirectory;
import org.eclipse.jgit.lib.ConfigConstants;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.RefUpdate;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.storage.file.FileRepositoryBuilder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The checked lookup of one reference of GDR-CORE-23 ({@link RepositoryReader#reference(Repository, String)}) and the
 * health of {@code packed-refs}, against the local-repository fixture: a file of the asked name that JGit 8.0.0 does
 * not answer as a reference ends the lookup with a {@link ReferenceListingException}, where JGit's own
 * {@code exactRef} answers none or the older value of {@code packed-refs}; a damaged file of another name ends
 * nothing, and {@link GitIdentity#lookup(Repository, String)} of a commit id or of another name reads none.
 * <p>
 * Every faulty case first asserts what JGit alone answers on a repository opened anew. The damaged files need no
 * rights and run everywhere; the one test that takes a right away gives it back.
 * <p>
 * Names are generated; the prefixes, the damaged contents and the lines of {@code packed-refs} are the cases of the
 * requirement and kept as literals.
 */
@EnableGeneratorController
@HermeticGitConfiguration
@DisplayName("RepositoryReader.reference and packed-refs (GDR-CORE-23)")
class RepositoryReaderReferenceTest {

    private static final String HEADS = Constants.R_HEADS;

    private static final String PACKED_REFS = "packed-refs";

    private static final String HEADER = "# pack-refs with: peeled fully-peeled sorted \n";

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

    private static ReferenceListingException assertFault(Repository damaged, String name) {
        var fault = assertThrows(ReferenceListingException.class, () -> RepositoryReader.reference(damaged, name),
                "the lookup ends with the fault");
        assertAll(
                () -> assertFalse(fault.getMessage().contains(name.substring(HEADS.length())),
                        "the message names no reference"),
                () -> assertNull(fault.getCause(), "no cause that would name one"));
        return fault;
    }

    static Stream<Arguments> damagedContents() {
        return Stream.of(
                Arguments.of("an empty file", ""),
                Arguments.of("a file of 10 bytes", "0123456789"),
                Arguments.of("a file of 41 bytes that is no id", "z".repeat(40) + "\n"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("damagedContents")
    @DisplayName("GDR-CORE-23: a file of the asked name that is no reference ends the lookup, and that of another name does not")
    void damagedFileEndsItsOwnLookup(String description, String content, @LocalRepository Repository repository)
            throws Exception {
        String branch = word();
        String kept = word();
        ObjectId tip = commit(repository);
        set(repository, HEADS + branch, commit(repository));
        set(repository, HEADS + kept, tip);
        Files.writeString(file(repository, HEADS + branch), content);

        try (Repository damaged = reopen(repository)) {
            var fault = assertFault(damaged, HEADS + branch);
            assertAll(
                    () -> assertEquals(CheckedReferences.NOT_ANSWERED, fault.getMessage(), "the message is the rule"),
                    () -> assertEquals(Optional.of(tip),
                            RepositoryReader.reference(damaged, HEADS + kept).map(Ref::getObjectId),
                            "the reference of another name is answered beside " + description),
                    () -> assertEquals(Optional.empty(), RepositoryReader.reference(damaged, HEADS + word()),
                            "a name without a file is no reference"));
        }
    }

    @Test
    @DisplayName("GDR-CORE-23: an empty file of the asked name is none to JGit alone, and the older commit above an entry of packed-refs")
    void whatJGitAloneAnswers(@LocalRepository Repository repository) throws Exception {
        String branch = word();
        String packed = word();
        ObjectId older = commit(repository);
        set(repository, HEADS + branch, commit(repository));
        set(repository, HEADS + packed, commit(repository));
        Files.writeString(file(repository, PACKED_REFS), HEADER + older.name() + " " + HEADS + packed + "\n");
        Files.writeString(file(repository, HEADS + branch), "");
        Files.writeString(file(repository, HEADS + packed), "");

        try (Repository damaged = reopen(repository)) {
            Ref alone = damaged.exactRef(HEADS + packed);
            assertAll(
                    () -> assertNull(damaged.exactRef(HEADS + branch), "JGit alone answers no reference"),
                    () -> assertEquals(older, alone.getObjectId(), "JGit alone answers the older commit"),
                    () -> assertEquals(Ref.Storage.PACKED, alone.getStorage(), "from packed-refs"));
            assertFault(damaged, HEADS + branch);
            assertFault(damaged, HEADS + packed);
        }
    }

    @Test
    @DisplayName("GDR-CORE-23: a file of the asked name that cannot be read ends the lookup, also when JGit remembers it")
    void unreadableFileEndsTheLookup(@LocalRepository Repository repository) throws Exception {
        String branch = word();
        set(repository, HEADS + branch, commit(repository));
        Path reference = file(repository, HEADS + branch);
        assumeTrue(Files.getFileStore(reference).supportsFileAttributeView("posix"),
                "the file system knows no rights of a file");
        var given = Files.getPosixFilePermissions(reference);

        try (Repository remembering = reopen(repository)) {
            assertTrue(RepositoryReader.reference(remembering, HEADS + branch).isPresent(), "answered while readable");
            Files.setPosixFilePermissions(reference, EnumSet.noneOf(PosixFilePermission.class));
            try {
                assumeFalse(Files.isReadable(reference), "the account reads without the right");
                assertFault(remembering, HEADS + branch);
                try (Repository anew = reopen(repository)) {
                    assertFault(anew, HEADS + branch);
                }
            } finally {
                Files.setPosixFilePermissions(reference, given);
            }
            assertTrue(RepositoryReader.reference(remembering, HEADS + branch).isPresent(),
                    "answered again with the right given back");
        }
    }

    @Test
    @DisplayName("GDR-CORE-23: a packed reference, a symbolic one, HEAD and a name below a reference are answered as JGit answers them")
    void whatIsNoFault(@LocalRepository Repository repository) throws Exception {
        String loose = word();
        String packed = word();
        String symbolic = word();
        ObjectId id = commit(repository);
        set(repository, HEADS + loose, id);
        Files.writeString(file(repository, PACKED_REFS), HEADER + id.name() + " " + HEADS + packed + "\n");
        Files.writeString(file(repository, HEADS + symbolic), "ref: " + HEADS + word() + "\n");
        Files.writeString(file(repository, HEADS + word() + Constants.LOCK_SUFFIX), "");

        try (Repository opened = reopen(repository)) {
            assertAll(
                    () -> assertEquals(Optional.of(id),
                            RepositoryReader.reference(opened, HEADS + loose).map(Ref::getObjectId), "the loose one"),
                    () -> assertEquals(Optional.of(Ref.Storage.PACKED),
                            RepositoryReader.reference(opened, HEADS + packed).map(Ref::getStorage), "the packed one"),
                    () -> assertTrue(RepositoryReader.reference(opened, HEADS + symbolic).orElseThrow().isSymbolic(),
                            "a symbolic reference without a target is answered by its name"),
                    () -> assertEquals(Optional.empty(),
                            RepositoryReader.reference(opened, HEADS + loose + "/" + word()),
                            "a name below a reference is none"),
                    () -> assertEquals(Optional.empty(), RepositoryReader.reference(opened, HEADS),
                            "a directory is no reference"),
                    () -> assertEquals(Optional.ofNullable(opened.exactRef(Constants.HEAD)).map(Ref::getName),
                            RepositoryReader.reference(opened, Constants.HEAD).map(Ref::getName),
                            "HEAD keeps the answer of JGit"));
        }
    }

    @Test
    @DisplayName("GDR-CORE-23: an in-memory repository and one in the reftable format keep the answer of JGit")
    void uncheckedRepositoriesKeepTheAnswerOfJGit(@InMemory Repository memory, @LocalRepository Repository repository)
            throws Exception {
        String branch = word();
        ObjectId id = commit(memory);
        set(memory, HEADS + branch, id);
        set(repository, HEADS + branch, commit(repository));
        Files.writeString(file(repository, HEADS + branch), "");
        repository.getConfig().setInt(ConfigConstants.CONFIG_CORE_SECTION, null,
                ConfigConstants.CONFIG_KEY_REPO_FORMAT_VERSION, 1);
        repository.getConfig().setString(ConfigConstants.CONFIG_EXTENSIONS_SECTION, null,
                ConfigConstants.CONFIG_KEY_REF_STORAGE, ConfigConstants.CONFIG_REF_STORAGE_REFTABLE);

        assertAll(
                () -> assertEquals(Optional.of(id),
                        RepositoryReader.reference(memory, HEADS + branch).map(Ref::getObjectId), "in memory"),
                () -> assertEquals(Optional.empty(), RepositoryReader.reference(repository, HEADS + branch),
                        "the files below refs/ of a reftable repository are not looked at"),
                () -> assertThrows(NullPointerException.class, () -> RepositoryReader.reference(null, HEADS + branch),
                        "a repository is required"),
                () -> assertThrows(NullPointerException.class, () -> RepositoryReader.reference(memory, null),
                        "a name is required"));
    }

    static Stream<Arguments> damagedPackedRefs() {
        String line = "0".repeat(39) + "1 refs/heads/packed\n";
        return Stream.of(
                Arguments.of("an emptied file", ""),
                Arguments.of("a file cut off within its header", "# pack-refs wi"),
                Arguments.of("a file cut off within a line", HEADER + line.substring(0, line.length() - 3)),
                Arguments.of("a file without its header", line));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("damagedPackedRefs")
    @DisplayName("GDR-CORE-23: a packed-refs file that is empty, cut off or without its header ends the listing and the lookup")
    void damagedPackedRefsEndsListingAndLookup(String description, String content,
            @LocalRepository Repository repository) throws Exception {
        String branch = word();
        set(repository, HEADS + branch, commit(repository));
        Files.writeString(file(repository, PACKED_REFS), content);

        try (Repository damaged = reopen(repository)) {
            var listing = assertThrows(ReferenceListingException.class,
                    () -> RepositoryReader.references(damaged, HEADS), "the listing ends at " + description);
            var all = assertThrows(ReferenceListingException.class, () -> RepositoryReader.references(damaged),
                    "the listing of every reference ends");
            var lookup = assertThrows(ReferenceListingException.class,
                    () -> RepositoryReader.reference(damaged, HEADS + branch), "the lookup ends");
            assertAll(
                    () -> assertEquals(CheckedReferences.PACKED_DAMAGED, listing.getMessage(), "the rule"),
                    () -> assertEquals(CheckedReferences.PACKED_DAMAGED, all.getMessage(), "the rule"),
                    () -> assertEquals(CheckedReferences.PACKED_DAMAGED, lookup.getMessage(), "the rule"),
                    () -> assertNull(listing.getCause(), "no cause that would name a path"));
        }
    }

    @Test
    @DisplayName("GDR-CORE-23: an emptied packed-refs takes its references out of the answer of JGit alone, and the file written back lists them")
    void emptiedPackedRefsWrittenBack(@LocalRepository Repository repository) throws Exception {
        String branch = word();
        set(repository, HEADS + branch, commit(repository));
        ((RefDirectory) repository.getRefDatabase()).pack(List.of(HEADS + branch));
        Path packed = file(repository, PACKED_REFS);
        byte[] whole = Files.readAllBytes(packed);
        assertFalse(Files.exists(file(repository, HEADS + branch)), "the reference is packed");
        Files.write(packed, new byte[0]);

        try (Repository damaged = reopen(repository)) {
            assertEquals(List.of(), names(damaged.getRefDatabase().getRefsByPrefix(HEADS)),
                    "JGit alone answers without the packed reference");
            assertThrows(ReferenceListingException.class, () -> RepositoryReader.references(damaged, HEADS),
                    "the listing ends");
            Files.write(packed, whole);
            assertEquals(List.of(HEADS + branch), names(RepositoryReader.references(damaged, HEADS)),
                    "the file written back lists the reference");
        }
    }

    @Test
    @DisplayName("GDR-CORE-23: a repository that never packed, and one whose packed references were all deleted, are healthy")
    void healthyPackedRefs(@LocalRepository Repository repository) throws Exception {
        String branch = word();
        String other = word();
        set(repository, HEADS + branch, commit(repository));
        assertFalse(Files.exists(file(repository, PACKED_REFS)), "the repository never packed a reference");
        assertEquals(List.of(HEADS + branch), names(RepositoryReader.references(repository, HEADS)),
                "no packed-refs is no fault");

        ((RefDirectory) repository.getRefDatabase()).pack(List.of(HEADS + branch));
        RefUpdate delete = repository.updateRef(HEADS + branch);
        delete.setForceUpdate(true);
        assertEquals(RefUpdate.Result.FORCED, delete.delete(), "the packed reference is deleted");
        set(repository, HEADS + other, commit(repository));

        try (Repository opened = reopen(repository)) {
            assertAll(
                    () -> assertTrue(Files.readString(file(repository, PACKED_REFS)).startsWith("# pack-refs with:"),
                            "JGit keeps the file with its header"),
                    () -> assertEquals(List.of(HEADS + other), names(RepositoryReader.references(opened, HEADS)),
                            "a packed-refs without a reference is no fault"),
                    () -> assertEquals(Optional.empty(), RepositoryReader.reference(opened, HEADS + branch),
                            "the deleted reference is none"));
        }
    }

    @Test
    @DisplayName("GDR-CORE-23: a file whose name can be no reference name, as .DS_Store, is no fault")
    void foreignFileIsNoFault(@LocalRepository Repository repository) throws Exception {
        String branch = word();
        set(repository, HEADS + branch, commit(repository));
        Files.write(file(repository, HEADS + ".DS_Store"), new byte[] {0, 0, 0, 1, 'B', 'u', 'd', '1'});
        Files.writeString(file(repository, Constants.R_REFS + ".DS_Store"), "");
        Files.writeString(file(repository, HEADS + word() + "~"), "");

        try (Repository opened = reopen(repository)) {
            assertAll(
                    () -> assertEquals(List.of(HEADS + branch), names(RepositoryReader.references(opened, HEADS)),
                            "below the prefix"),
                    () -> assertEquals(names(opened.getRefDatabase().getRefs()),
                            names(RepositoryReader.references(opened)), "every reference"));
        }
    }

    @Test
    @DisplayName("GDR-CORE-11: a lookup of a commit id and of another name reads no damaged file of another reference")
    void identityLookupReadsNoOtherReference(@LocalRepository Repository repository) throws Exception {
        String branch = word();
        String kept = word();
        ObjectId tip = commit(repository);
        set(repository, HEADS + branch, commit(repository));
        set(repository, HEADS + kept, tip);
        set(repository, Constants.R_TAGS + kept, tip);
        Files.writeString(file(repository, HEADS + branch), "");

        try (Repository damaged = reopen(repository)) {
            assertThrows(ReferenceListingException.class, () -> RepositoryReader.references(damaged),
                    "the listing of every reference ends at the damaged file");
            var byId = GitIdentity.lookup(damaged, tip.name());
            var byName = GitIdentity.lookup(damaged, kept);
            var byFullName = GitIdentity.lookup(damaged, HEADS + kept);
            var own = GitIdentity.lookup(damaged, branch);
            assertAll(
                    () -> assertEquals(GitOutcome.OK, byId.outcome(), () -> "a commit id: " + byId.detail()),
                    () -> assertEquals(Resolution.FULL_COMMIT_ID, byId.value().resolution(), "a full commit id"),
                    () -> assertEquals(Resolution.TWO_REFS, byName.value().resolution(), "a branch and a tag"),
                    () -> assertEquals(List.of(HEADS + kept, Constants.R_TAGS + kept), byName.value().candidates(),
                            "in the order of the reference database"),
                    () -> assertEquals(Resolution.REF, byFullName.value().resolution(), "a full name"),
                    () -> assertEquals(GitOutcome.FAILED, own.outcome(), "the damaged name itself is FAILED"),
                    () -> assertEquals("repository not readable: ReferenceListingException", own.detail(),
                            "naming the class alone"));
        }
    }

    @Test
    @DisplayName("GDR-CORE-23: the listing with its damaged names goes on after a file that is no reference")
    void listingNamesWhatIsDamaged(@LocalRepository Repository repository) throws Exception {
        var id = commit(repository);
        var intact = HEADS + "a" + word();
        var damaged = HEADS + "b" + word();
        var nested = HEADS + "c" + word() + "/" + word();
        set(repository, intact, id);
        set(repository, damaged, id);
        set(repository, nested, id);
        Files.writeString(file(repository, damaged), "");
        Files.writeString(file(repository, nested), "z".repeat(40) + "\n");
        Files.writeString(file(repository, HEADS + ".DS_Store"), word());

        try (Repository opened = reopen(repository)) {
            var listing = RepositoryReader.listing(opened, HEADS);

            assertAll(
                    () -> assertEquals(List.of(intact), names(listing.references()), "the references that are read"),
                    () -> assertEquals(List.of(damaged, nested), listing.damaged(),
                            "and the names whose file is no reference, sorted, without a file that names none"),
                    () -> assertThrows(ReferenceListingException.class,
                            () -> RepositoryReader.references(opened, HEADS), "where the plain listing ends"));
        }
    }

    @Test
    @DisplayName("GDR-CORE-23: only a reference file that is no reference is removed, under the lock of its reference")
    void removesOnlyAFileThatIsNoReference(@LocalRepository Repository repository) throws Exception {
        var older = commit(repository);
        var newer = commit(repository);
        var healthy = HEADS + word();
        var loose = HEADS + word();
        var packed = HEADS + word();
        var locked = HEADS + word();
        set(repository, healthy, newer);
        set(repository, loose, newer);
        set(repository, packed, older);
        set(repository, locked, newer);
        ((RefDirectory) repository.getRefDatabase()).pack(List.of(packed));
        set(repository, packed, newer);
        Files.writeString(file(repository, loose), "");
        Files.writeString(file(repository, packed), "");
        Files.writeString(file(repository, locked), "");
        Path lock = file(repository, locked + ".lock");
        Files.createFile(lock);

        try (Repository opened = reopen(repository)) {
            boolean ofHealthy = RepositoryReader.deleteDamaged(opened, healthy);
            boolean ofMissing = RepositoryReader.deleteDamaged(opened, HEADS + word());
            boolean ofLoose = RepositoryReader.deleteDamaged(opened, loose);
            boolean ofPacked = RepositoryReader.deleteDamaged(opened, packed);
            var heldLock = assertThrows(IOException.class, () -> RepositoryReader.deleteDamaged(opened, locked),
                    "a reference another writer holds the lock of is left");
            Files.delete(lock);

            assertAll(
                    () -> assertFalse(ofHealthy, "a reference that is read is not removed"),
                    () -> assertEquals(Optional.of(newer),
                            RepositoryReader.reference(opened, healthy).map(Ref::getObjectId), "and stays"),
                    () -> assertFalse(ofMissing, "a name without a file has nothing to remove"),
                    () -> assertTrue(ofLoose, "the empty file is removed"),
                    () -> assertEquals(Optional.empty(), RepositoryReader.reference(opened, loose),
                            "and the name answers no reference"),
                    () -> assertFalse(Files.exists(file(repository, loose + ".lock")), "its lock file is gone"),
                    () -> assertTrue(ofPacked, "the empty file above an entry of packed-refs is removed"),
                    () -> assertEquals(Optional.of(older),
                            RepositoryReader.reference(opened, packed).map(Ref::getObjectId),
                            "and the entry of packed-refs is answered"),
                    () -> assertInstanceOf(FileAlreadyExistsException.class, heldLock,
                            "the lock file is there"),
                    () -> assertTrue(Files.exists(file(repository, locked)), "the locked file stays"));
        }
    }
}
