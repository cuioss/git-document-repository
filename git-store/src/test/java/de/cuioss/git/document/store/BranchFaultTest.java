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
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.core.JGitRepositoryOperations;
import de.cuioss.git.document.core.ReferenceListingException;
import de.cuioss.git.document.core.RemotePolicy;
import de.cuioss.git.document.core.RepositoryOperations;
import de.cuioss.git.document.core.RepositoryReader;
import de.cuioss.git.document.store.BranchHoldTest.Keys;
import de.cuioss.git.document.store.BranchHoldTest.Paths;
import de.cuioss.git.document.store.DocumentCollection.Kind;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.MalformedObjects;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import org.eclipse.jgit.internal.storage.file.RefDirectory;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.RefUpdate;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * A damaged reference and a commit JGit cannot parse stop what they name and nothing else (GDR-STORE-26, GDR-STORE-2,
 * GDR-STORE-7), through {@link StoreWriter} against a {@code git-testing} local remote: a reference file of one
 * user's draft that is no reference leaves the saves, the finalizes and the index of another user alone; a branch
 * whose reference file in the clone is no reference, and one whose tip the fetch cannot parse, takes no write and is
 * named by the fetch and by {@link StoreWriter#branchFaults()}, while the other branches are fetched, held and
 * written; a draft write over a damaged draft file is refused until the file is repaired or the draft discarded; an
 * emptied {@code packed-refs} ends the expiry before it deletes or collects anything.
 * <p>
 * Names, ids, pseudonyms, paths and contents are generated; the reference layout, the outcomes and the details are
 * the specified vocabulary and kept as literals.
 */
@EnableGeneratorController
@EnableTestLogger
@DisplayName("A damaged reference stops what it names and nothing else")
class BranchFaultTest {

    private static final Attestation ATTESTATION = Attestation.empty();

    private static final StoreResult.Outcome FAILED = new StoreResult.PassedOn(GitOutcome.FAILED);

    /** The class a reference file that is no reference is named by. */
    private static final String DAMAGED = "ReferenceListingException";

    private static final String PACKED_REFS = "packed-refs";

    /** A time after every draft of a test, so that each one is due for the expiry. */
    private static final Instant LATER = Instant.ofEpochSecond(4_000_000_000L);

    @TempDir
    Path temp;

    private final TestPersonDirectory persons = new TestPersonDirectory();

    private static String word() {
        return Generators.strings("abcdefghijklmnopqrstuvwxyz", 8, 16).next();
    }

    private static <V> V value(StoreResult<V> result) {
        assertTrue(result.isOk(), () -> "accepted: " + result.detail());
        return Objects.requireNonNull(result.value(), "a success carries its value");
    }

    private static DocumentKey documentKey() {
        return value(DocumentKey.of(value(DocumentCollection.of("c" + word(), Kind.PER_DOCUMENT)), Ulid.next()));
    }

    private static List<GitTreeEdit> put(String path) {
        return List.of(new GitTreeEdit.Put(path, word().getBytes(StandardCharsets.UTF_8)));
    }

    private Caller caller() {
        return persons.caller(word() + "P0");
    }

    private StoreResult<StoreWriter> open(LocalRemote remote, Keys keys, @Nullable Path allowedSigners, Path gitDir) {
        return open(remote, keys, allowedSigners, gitDir, new JGitRepositoryOperations(RemotePolicy.localOnly()));
    }

    private StoreResult<StoreWriter> open(LocalRemote remote, Keys keys, @Nullable Path allowedSigners, Path gitDir,
            RepositoryOperations operations) {
        var now = Instant.ofEpochSecond(Generators.integers(1_500_000_000, 1_900_000_000).next());
        return StoreWriter.open(new StoreRepository(word(), remote.uri().toString(), word(), null), gitDir,
                new TechnicalUser(word(), null, new UsernamePasswordCredentialsProvider(word(), word())),
                BranchHoldTest.configuration(allowedSigners), List.of(),
                new StoreProviders(keys.writer(), persons, null), operations, Clock.fixed(now, ZoneOffset.UTC));
    }

    private StoreResult<StoreWriter> open(LocalRemote remote) {
        return open(remote, Keys.generate(), null, temp.resolve(word() + ".git"));
    }

    private static Path file(Repository repository, String reference) {
        return repository.getDirectory().toPath().resolve(reference);
    }

    private static @Nullable ObjectId tip(Repository repository, String reference) throws IOException {
        return BranchHoldTest.tip(repository, reference);
    }

    /** Whether the checked lookup answers a reference: not for one that is not there, nor for a damaged file. */
    private static boolean answers(Repository repository, String reference) throws IOException {
        try {
            return RepositoryReader.reference(repository, reference).isPresent();
        } catch (ReferenceListingException _) {
            return false;
        }
    }

    private static boolean parses(Repository repository, String commitId) {
        try (RevWalk walk = new RevWalk(repository)) {
            walk.parseCommit(ObjectId.fromString(commitId));
            return true;
        } catch (IOException _) {
            return false;
        }
    }

    private static @Nullable String parent(Repository repository, String commitId) throws IOException {
        try (RevWalk walk = new RevWalk(repository)) {
            var commit = walk.parseCommit(ObjectId.fromString(commitId));
            return commit.getParentCount() == 0 ? null : commit.getParent(0).name();
        }
    }

    @Test
    @DisplayName("GDR-STORE-2: the damaged draft file of one user stops no save, finalize or snapshot of another")
    void damagedDraftOfOneUserStopsNoOther(@Remote LocalRemote remote) throws Exception {
        BranchHoldTest.commit(remote.repository(), StoreReferences.MAIN, null, Map.of(word(), word()));
        var owner = caller();
        var other = caller();
        var damagedKey = documentKey();
        var key = documentKey();
        Map<DocumentCollection, IndexContributor<String>> contributors = new LinkedHashMap<>();
        contributors.put(key.collection(), document -> document.key().id());

        try (var writer = value(open(remote)); var index = value(StoreIndex.open(writer, contributors))) {
            value(writer.draft(owner, damagedKey, put(word()), word()));
            var draft = value(StoreReferences.draft(value(writer.pseudonym(owner)), damagedKey));
            Files.writeString(file(writer.repository(), draft), "");

            value(writer.draft(other, key, put(key.collection().name() + "/" + key.id() + "/" + word()), word()));
            var saved = writer.save(other, ATTESTATION, key, Map.of(), word());
            var version = writer.finalizeVersion(other, ATTESTATION, key);
            var snapshot = version.isOk() ? index.snapshot(value(version).commitId()) : null;

            assertAll(
                    () -> assertInstanceOf(SaveResult.Saved.class, saved, () -> "the other user saves: " + saved),
                    () -> assertTrue(version.isOk(), () -> "and finalizes: " + version.detail()),
                    () -> assertTrue(snapshot != null && snapshot.isOk(),
                            () -> "and an index answers the snapshot: " + snapshot),
                    () -> assertEquals(Map.of(key, key.id()),
                            value(Objects.requireNonNull(snapshot)).entries().get(key.collection()),
                            "with the finalized document"),
                    () -> assertEquals(List.of(), writer.branchFaults(), "a draft is no branch"));
        }
    }

    @ParameterizedTest(name = "the file below {0}")
    @ValueSource(strings = {StoreReferences.HEADS, StoreReferences.FETCHED_HEADS})
    @DisplayName("GDR-STORE-26: a branch whose reference file is no reference takes no write and stops no other branch")
    void damagedBranchFileStopsItsBranchAlone(String prefix, @Remote LocalRemote remote) throws Exception {
        var keys = Keys.generate();
        var paths = Paths.generate();
        var repository = remote.repository();
        Map<String, String> root = Map.of(paths.inside(), word(), paths.outside(), word());
        var main = BranchHoldTest.commit(repository, StoreReferences.MAIN, keys.unrestricted(), root);
        var damagedKey = documentKey();
        var damaged = StoreReferences.target(damagedKey);
        var damagedTip = BranchHoldTest.commit(repository, damaged, keys.unrestricted(), root, main);
        var held = StoreReferences.HEADS + "h" + word();
        var heldAt = BranchHoldTest.commit(repository, held, keys.unrestricted(), root, main);
        var offending = BranchHoldTest.commit(repository, held, keys.restricted(),
                BranchHoldTest.files(root, paths.outside(), word()), heldAt);
        var expectedHeld = List.of(new StoreWriter.HeldBranch(held, heldAt.name(), offending.name()));
        var signers = temp.resolve(word() + ".allowed");
        Files.writeString(signers, String.join("\n", keys.lines(paths)) + "\n");
        var gitDir = temp.resolve(word() + ".git");
        var author = caller();
        var key = documentKey();
        var fault = damaged + ": hold: " + DAMAGED;
        var expectedFaults = List.of(new StoreWriter.BranchFault(damaged, fault));
        var damagedFile = prefix + damaged.substring(StoreReferences.HEADS.length());
        var fetchedDamaged = StoreReferences.FETCHED_HEADS.equals(prefix);

        try (var writer = value(open(remote, keys, signers, gitDir))) {
            var reference = file(writer.repository(), damagedFile);
            // a branch the clone was created with is packed: the damaged file then lies above its entry
            Files.createDirectories(reference.getParent());
            Files.writeString(reference, "");

            value(writer.draft(author, key, put(InputFixture.below(key, word())), word()));
            var saved = writer.save(author, ATTESTATION, key, Map.of(), word());
            var version = writer.finalizeVersion(author, ATTESTATION, key);
            var fetched = writer.fetch();
            var faults = writer.branchFaults();
            var drafted = writer.draft(author, damagedKey, put(paths.inside()), word());
            var ontoDamaged = drafted.isOk() ? writer.save(author, ATTESTATION, damagedKey, Map.of(), word()) : null;

            assertAll(
                    () -> assertInstanceOf(SaveResult.Saved.class, saved, () -> "another branch is saved: " + saved),
                    () -> assertTrue(version.isOk(), () -> "and finalized: " + version.detail()),
                    () -> assertEquals(new StoreResult<List<String>>(FAILED, null, fault), fetched,
                            "the fetch fails naming the branch and the class of the exception"),
                    () -> assertEquals(expectedFaults, faults, "the writer names the branch that was not checked"),
                    () -> assertEquals(fetchedDamaged, drafted.isOk(),
                            () -> "a draft reads the branch of the clone, and none is written over its damaged file: "
                                    + drafted),
                    () -> assertEquals(fetchedDamaged ? new SaveResult.NotSaved(FAILED, fault) : null, ontoDamaged,
                            "the damaged branch takes no save, naming its fault"),
                    () -> assertEquals(damagedTip, tip(repository, damaged), "and the remote branch did not move"),
                    () -> assertEquals(expectedHeld, writer.heldBranches(),
                            "the branch with a commit outside the paths of its key stays held"),
                    () -> assertEquals(heldAt, tip(writer.repository(), held), "at the commit before"));
        }
        try (var reopened = value(open(remote, keys, signers, gitDir))) {
            var faults = reopened.branchFaults();
            var heldAfterOpen = reopened.heldBranches();
            var answered = answers(reopened.repository(), damaged);
            Files.writeString(file(reopened.repository(), damagedFile), damagedTip.name() + "\n");

            var repaired = reopened.fetch();

            assertAll(
                    () -> assertEquals(expectedFaults, faults, "the clone opens and names the branch"),
                    () -> assertFalse(answered, "which this open did not check and no reader is answered"),
                    () -> assertEquals(expectedHeld, heldAfterOpen, "the held branch stays held over the open"),
                    () -> assertTrue(repaired.isOk(), () -> "the fetch succeeds after the repair: " + repaired.detail()),
                    () -> assertEquals(List.of(), reopened.branchFaults(), "and no branch is left unchecked"),
                    () -> assertEquals(damagedTip, tip(reopened.repository(), damaged), "the branch is read again"));
            LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN, "GIT_STORE-126");
        }
    }

    @Test
    @DisplayName("GDR-STORE-26: a fetched reference of a branch the remote deleted that cannot be deleted is the fault of that branch")
    void lostDeletionOfAFetchedReferenceIsTheFaultOfItsBranch(@Remote LocalRemote remote) throws Exception {
        var keys = Keys.generate();
        var paths = Paths.generate();
        var repository = remote.repository();
        Map<String, String> root = Map.of(paths.inside(), word(), paths.outside(), word());
        var main = BranchHoldTest.commit(repository, StoreReferences.MAIN, keys.unrestricted(), root);
        var damaged = StoreReferences.target(documentKey());
        BranchHoldTest.commit(repository, damaged, keys.unrestricted(), root, main);
        var gone = StoreReferences.HEADS + "g" + word();
        var goneTip = BranchHoldTest.commit(repository, gone, keys.unrestricted(), root, main);
        var signers = temp.resolve(word() + ".allowed");
        Files.writeString(signers, String.join("\n", keys.lines(paths)) + "\n");
        var fetchedOf = (UnaryOperator<String>) branch -> StoreReferences.FETCHED_HEADS
                + branch.substring(StoreReferences.HEADS.length());

        try (var writer = value(open(remote, keys, signers, temp.resolve(word() + ".git")))) {
            // a damaged fetched reference makes the fetch go branch by branch, which deletes what the remote dropped
            var reference = file(writer.repository(), fetchedOf.apply(damaged));
            Files.createDirectories(reference.getParent());
            Files.writeString(reference, "");
            RefUpdate deletion = repository.updateRef(gone);
            deletion.setForceUpdate(true);
            deletion.delete();
            var lock = file(writer.repository(), fetchedOf.apply(gone) + ".lock");
            Files.createDirectories(lock.getParent());
            Files.writeString(lock, "");

            var locked = writer.fetch();
            var faults = writer.branchFaults().stream()
                    .collect(Collectors.toMap(StoreWriter.BranchFault::branch,
                            StoreWriter.BranchFault::detail));
            var kept = tip(writer.repository(), gone);
            Files.delete(lock);
            var unlocked = writer.fetch();
            var left = writer.branchFaults().stream().map(StoreWriter.BranchFault::branch).toList();

            assertAll(
                    () -> assertFalse(locked.isOk(), "the fetch ends as a failure"),
                    () -> assertEquals(gone + ": fetch: LOCK_FAILURE", faults.get(gone),
                            "the branch whose fetched reference could not be deleted has a fault"),
                    () -> assertEquals(goneTip, kept, "and its branch of the clone is not moved from the stale tip"),
                    () -> assertFalse(unlocked.isOk(), "the damaged fetched reference still ends the fetch"),
                    () -> assertEquals(List.of(damaged), left, "the deleted branch has no fault once the lock is gone"),
                    () -> assertNull(tip(writer.repository(), gone), "and is deleted in the clone"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-26: a symbolic branch the open takes out is removed itself, and the branch it names stays")
    void symbolicBranchTakenOutLeavesItsTarget(@Remote LocalRemote remote) throws Exception {
        var keys = Keys.generate();
        var paths = Paths.generate();
        Map<String, String> root = Map.of(paths.inside(), word(), paths.outside(), word());
        var main = BranchHoldTest.commit(remote.repository(), StoreReferences.MAIN, keys.unrestricted(), root);
        var signers = temp.resolve(word() + ".allowed");
        Files.writeString(signers, String.join("\n", keys.lines(paths)) + "\n");
        var gitDir = temp.resolve(word() + ".git");
        var alias = StoreReferences.HEADS + "s" + word();
        var fetchedAlias = StoreReferences.FETCHED_HEADS + alias.substring(StoreReferences.HEADS.length());

        try (var writer = value(open(remote, keys, signers, gitDir))) {
            // written by a tool outside the store: a branch of the clone that names another one
            RefUpdate link = writer.repository().getRefDatabase().newUpdate(alias, true);
            link.disableRefLog();
            link.link(StoreReferences.MAIN);
            var reference = file(writer.repository(), fetchedAlias);
            Files.createDirectories(reference.getParent());
            Files.writeString(reference, "");
        }
        try (var reopened = value(open(remote, keys, signers, gitDir))) {
            var faults = reopened.branchFaults().stream().map(StoreWriter.BranchFault::branch).toList();

            assertAll(
                    () -> assertEquals(List.of(alias), faults, "the symbolic branch could not be checked"),
                    () -> assertFalse(answers(reopened.repository(), alias), "and is taken out of the clone"),
                    () -> assertEquals(main, tip(reopened.repository(), StoreReferences.MAIN),
                            "the branch it named stays where it was"));
        }
    }

    @ParameterizedTest(name = "a commit JGit cannot parse on one branch: {0}")
    @ValueSource(booleans = {true, false})
    @DisplayName("GDR-STORE-26: a commit JGit cannot parse stops the open, the fetch and the saves of its branch alone")
    void unparsableCommitStopsItsBranchAlone(boolean unparsable, @Remote LocalRemote remote) throws Exception {
        var repository = remote.repository();
        Map<String, String> root = Map.of(word(), word());
        var first = BranchHoldTest.commit(repository, StoreReferences.MAIN, null, root);
        var branchKey = documentKey();
        var branch = StoreReferences.target(branchKey);
        ObjectId branchTip;
        RepositoryOperations operations;
        if (unparsable) {
            // the remote of a Git server: the branch is advertised, and a fetch that asks for it fails
            try (RevWalk walk = new RevWalk(repository)) {
                branchTip = MalformedObjects.parentLikeLineCommit(repository, walk.parseCommit(first).getTree());
            }
            operations = new UnparsableBranchRemote(branch, branchTip);
        } else {
            branchTip = BranchHoldTest.commit(repository, branch, null, root, first);
            operations = new JGitRepositoryOperations(RemotePolicy.localOnly());
        }
        var control = branchTip;
        var author = caller();
        var key = documentKey();
        var fetchFault = branch + ": fetch: ";

        try (var writer = value(open(remote, Keys.generate(), null, temp.resolve(word() + ".git"), operations))) {
            var faultsAfterOpen = writer.branchFaults();
            var branchAfterOpen = tip(writer.repository(), branch);
            var mainAfterOpen = tip(writer.repository(), StoreReferences.MAIN);
            var second = BranchHoldTest.commit(repository, StoreReferences.MAIN, null,
                    BranchHoldTest.files(root, word(), word()), first);

            var fetched = writer.fetch();
            var mainAfterFetch = tip(writer.repository(), StoreReferences.MAIN);
            value(writer.draft(author, key, put(InputFixture.below(key, word())), word()));
            var saved = writer.save(author, ATTESTATION, key, Map.of(), word());
            var version = writer.finalizeVersion(author, ATTESTATION, key);
            value(writer.draft(author, branchKey, put(word()), word()));
            var ontoBranch = writer.save(author, ATTESTATION, branchKey, Map.of(), word());

            assertAll(
                    () -> assertEquals(first, mainAfterOpen, "the open reads main"),
                    () -> assertEquals(second, mainAfterFetch, "the fetch moves main to its new tip"),
                    () -> assertInstanceOf(SaveResult.Saved.class, saved, () -> "another branch is saved: " + saved),
                    () -> assertTrue(version.isOk(), () -> "and finalized: " + version.detail()));
            if (unparsable) {
                assertAll(
                        () -> assertEquals(List.of(branch),
                                faultsAfterOpen.stream().map(StoreWriter.BranchFault::branch).toList(),
                                "the open names the branch it could not fetch"),
                        () -> assertTrue(faultsAfterOpen.getFirst().detail().startsWith(fetchFault)
                                && faultsAfterOpen.getFirst().detail().endsWith(UnparsableBranchRemote.FAILURE),
                                () -> "with the failure of its own fetch: " + faultsAfterOpen),
                        () -> assertNull(branchAfterOpen, "the clone holds no branch it could not check"),
                        () -> assertEquals(FAILED, fetched.outcome(), "the fetch fails"),
                        () -> assertTrue(String.valueOf(fetched.detail()).startsWith(fetchFault),
                                () -> "naming the branch: " + fetched.detail()),
                        () -> assertNull(tip(writer.repository(), branch), "and the branch is still not there"),
                        () -> assertEquals(new SaveResult.NotSaved(FAILED, faultsAfterOpen.getFirst().detail()),
                                ontoBranch, "a save onto the branch is refused with its fault"));
            } else {
                assertAll(
                        () -> assertEquals(List.of(), faultsAfterOpen, "the control opens without a fault"),
                        () -> assertEquals(control, branchAfterOpen, "with its branch"),
                        () -> assertTrue(fetched.isOk(), () -> "and fetches: " + fetched.detail()),
                        () -> assertInstanceOf(SaveResult.Saved.class, ontoBranch,
                                () -> "and its branch is saved: " + ontoBranch));
            }
        }
    }

    @Test
    @DisplayName("GDR-STORE-26: a clone created without its fetch is fetched by every open until one fetched it")
    void unfetchedCloneIsFetchedByTheNextOpen(@Remote LocalRemote remote) throws Exception {
        var first = BranchHoldTest.commit(remote.repository(), StoreReferences.MAIN, null, Map.of(word(), word()));
        var keys = Keys.generate();
        var gitDir = temp.resolve(word() + ".git");

        var ended = open(remote, keys, null, gitDir, UnparsableBranchRemote.failingEveryFetch());
        var endedAgain = open(remote, keys, null, gitDir, UnparsableBranchRemote.failingEveryFetch());

        try (var writer = value(open(remote, keys, null, gitDir))) {
            assertAll(
                    () -> assertEquals(FAILED, ended.outcome(), () -> "the open whose every fetch fails ends: " + ended),
                    () -> assertEquals(FAILED, endedAgain.outcome(),
                            () -> "and the next one opens no writer over the clone that holds nothing: " + endedAgain),
                    () -> assertEquals(first, tip(writer.repository(), StoreReferences.MAIN),
                            "an open that can fetch fills the clone"),
                    () -> assertEquals(List.of(), writer.branchFaults(), "without a fault"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-26: main whose reference file is no reference takes no finalize")
    void damagedMainRefusesEveryFinalize(@Remote LocalRemote remote) throws Exception {
        var mainTip = BranchHoldTest.commit(remote.repository(), StoreReferences.MAIN, null, Map.of(word(), word()));
        var author = caller();
        var key = documentKey();

        try (var writer = value(open(remote))) {
            value(writer.draft(author, key, put(InputFixture.below(key, word())), word()));
            var saved = writer.save(author, ATTESTATION, key, Map.of(), word());
            var main = file(writer.repository(), StoreReferences.MAIN);
            Files.createDirectories(main.getParent());
            Files.writeString(main, "");

            var refused = writer.finalizeVersion(author, ATTESTATION, key);
            Files.writeString(main, mainTip.name() + "\n");
            var version = writer.finalizeVersion(author, ATTESTATION, key);

            assertAll(
                    () -> assertInstanceOf(SaveResult.Saved.class, saved, () -> "the fixture: a saved document: " + saved),
                    () -> assertEquals(new StoreResult<>(FAILED, null, StoreReferences.MAIN + ": hold: " + DAMAGED),
                            refused, "the finalize is refused, naming main and the class of the exception"),
                    () -> assertTrue(version.isOk(), () -> "and succeeds once the id is written back: " + version));
        }
    }

    @Test
    @DisplayName("GDR-STORE-4: a record of an applied draft whose file is no reference ends the save and applies nothing again")
    void damagedAppliedRecordEndsTheSave(@Remote LocalRemote remote) throws Exception {
        BranchHoldTest.commit(remote.repository(), StoreReferences.MAIN, null, Map.of(word(), word()));
        var author = caller();
        var key = documentKey();

        try (var writer = value(open(remote))) {
            value(writer.draft(author, key, put(word()), word()));
            var draftRef = value(StoreReferences.draft(value(writer.pseudonym(author)), key));
            var applied = file(writer.repository(), StoreReferences.applied(draftRef));
            Files.createDirectories(applied.getParent());
            Files.writeString(applied, "");

            var ended = writer.save(author, ATTESTATION, key, Map.of(), word());
            var target = tip(remote.repository(), StoreReferences.target(key));
            Files.delete(applied);
            var saved = writer.save(author, ATTESTATION, key, Map.of(), word());

            assertAll(
                    () -> assertInstanceOf(SaveResult.NotSaved.class, ended,
                            () -> "the save over the damaged record ends: " + ended),
                    () -> assertEquals(FAILED, ended instanceof SaveResult.NotSaved(var outcome, _) ? outcome : null,
                            "as a failure"),
                    () -> assertNull(target, "and pushes no commit"),
                    () -> assertInstanceOf(SaveResult.Saved.class, saved,
                            () -> "without the file the draft is saved: " + saved));
        }
    }

    @Test
    @DisplayName("GDR-STORE-2: a draft write over a damaged draft file is refused until it is repaired or discarded")
    void damagedDraftFileRefusesItsWrites(@Remote LocalRemote remote) throws Exception {
        BranchHoldTest.commit(remote.repository(), StoreReferences.MAIN, null, Map.of(word(), word()));
        var author = caller();
        var key = documentKey();

        try (var writer = value(open(remote))) {
            var pseudonym = value(writer.pseudonym(author));
            var first = value(writer.draft(author, key, put(word()), word()));
            var reference = value(StoreReferences.draft(pseudonym, key));
            var file = file(writer.repository(), reference);
            Files.writeString(file, "");

            var over = writer.draft(author, key, put(word()), word());
            var anew = writer.newDraft(author, key, put(word()), word());
            var stillEmpty = Files.readString(file);
            Files.writeString(file, first + "\n");
            var second = writer.draft(author, key, put(word()), word());
            var parentOfSecond = second.isOk() ? parent(writer.repository(), value(second)) : null;
            Files.writeString(file, "");
            var discarded = writer.discardDraft(author, key);
            var found = writer.draftFinder().find(DraftQuery.of(pseudonym));
            var afterwards = writer.draft(author, key, put(word()), word());

            assertAll(
                    () -> assertEquals(FAILED, over.outcome(), () -> "a write over the damaged file is refused: " + over),
                    () -> assertEquals(reference + ": " + DAMAGED, over.detail(),
                            "naming the reference and the class of the exception"),
                    () -> assertFalse(anew.isOk(), () -> "a new draft is no way around it: " + anew),
                    () -> assertEquals("", stillEmpty, "and the file was not written"),
                    () -> assertTrue(second.isOk(), () -> "after the repair the draft is written: " + second.detail()),
                    () -> assertEquals(first, parentOfSecond, "onto the draft commit it had, with its content"),
                    () -> assertTrue(discarded.isOk(), () -> "the user gives a damaged draft up: " + discarded.detail()),
                    () -> assertEquals(List.of(), value(found), "and it is gone"),
                    () -> assertTrue(afterwards.isOk(), () -> "a new draft starts: " + afterwards.detail()));
        }
    }

    @Test
    @DisplayName("GDR-STORE-7: an emptied packed-refs ends the expiry before it deletes or collects a draft")
    void emptiedPackedRefsEndsTheExpiry(@Remote LocalRemote remote) throws Exception {
        BranchHoldTest.commit(remote.repository(), StoreReferences.MAIN, null, Map.of(word(), word()));
        var first = caller();
        var second = caller();
        var firstKey = documentKey();
        var secondKey = documentKey();

        try (var writer = value(open(remote))) {
            var clone = writer.repository();
            var firstQuery = DraftQuery.of(value(writer.pseudonym(first)));
            var secondQuery = DraftQuery.of(value(writer.pseudonym(second)));
            var firstDraft = value(writer.draft(first, firstKey, put(word()), word()));
            var secondDraft = value(writer.draft(second, secondKey, put(word()), word()));
            var references = List.of(value(StoreReferences.draft(value(writer.pseudonym(first)), firstKey)),
                    value(StoreReferences.draft(value(writer.pseudonym(second)), secondKey)));
            ((RefDirectory) clone.getRefDatabase()).pack(references);
            var packed = file(clone, PACKED_REFS);
            var content = Files.readString(packed);
            assertTrue(references.stream().noneMatch(reference -> Files.exists(file(clone, reference))),
                    "the fixture: the drafts are packed");
            Files.writeString(packed, "");

            var expired = writer.expireDrafts(LATER);
            Files.writeString(packed, content);

            assertAll(
                    () -> assertEquals(FAILED, expired.outcome(), () -> "the expiry fails: " + expired),
                    () -> assertEquals("refs/: " + DAMAGED, expired.detail(), "at its first listing"),
                    () -> assertEquals(ObjectId.fromString(firstDraft), tip(clone, references.getFirst()),
                            "the first draft is there after the file is written back"),
                    () -> assertEquals(ObjectId.fromString(secondDraft), tip(clone, references.getLast()),
                            "and the second"),
                    () -> assertTrue(parses(clone, firstDraft) && parses(clone, secondDraft),
                            "and both commits were not collected"),
                    () -> assertEquals(1, value(writer.draftFinder().find(firstQuery)).size(),
                            "the draft of the first user opens"),
                    () -> assertEquals(1, value(writer.draftFinder().find(secondQuery)).size(),
                            "and that of the second"));
        }
    }

    @Test
    @DisplayName("GDR-CORE-23: a clone without packed-refs, with one left without an entry and with a foreign file is healthy")
    void healthyClonesListWithoutAFault(@Remote LocalRemote remote) throws Exception {
        BranchHoldTest.commit(remote.repository(), StoreReferences.MAIN, null, Map.of(word(), word()));
        var author = caller();
        var key = documentKey();

        try (var writer = value(open(remote))) {
            var clone = writer.repository();
            var packed = file(clone, PACKED_REFS);
            var neverPacked = !Files.exists(packed);
            // the collection of the expiry packs the references
            var without = writer.expireDrafts(LATER);
            // every packed reference becomes a loose file and the file keeps its header alone, as JGit 8.0.0 leaves
            // it when the last packed reference is deleted (RefDirectory.delete, lines 703-760)
            var lines = Files.readAllLines(packed);
            for (String line : lines) {
                if (!line.startsWith("#") && !line.startsWith("^")) {
                    var loose = file(clone, line.substring(Constants.OBJECT_ID_STRING_LENGTH + 1));
                    Files.createDirectories(loose.getParent());
                    Files.writeString(loose, line.substring(0, Constants.OBJECT_ID_STRING_LENGTH) + "\n");
                }
            }
            Files.writeString(packed, lines.getFirst() + "\n");
            value(writer.draft(author, key, put(word()), word()));
            var emptied = writer.expireDrafts(LATER);
            Files.writeString(file(clone, "refs/.DS_Store"), word());
            Files.writeString(file(clone, "refs/heads/.DS_Store"), word());
            var foreign = writer.expireDrafts(LATER);
            var fetched = writer.fetch();

            assertAll(
                    () -> assertTrue(neverPacked, "the fixture: a new clone has no packed-refs"),
                    () -> assertTrue(without.isOk(), () -> "a clone that never had the file: " + without.detail()),
                    () -> assertTrue(lines.getFirst().startsWith("# pack-refs with:"),
                            () -> "the fixture: the file starts with its header: " + lines.getFirst()),
                    () -> assertTrue(emptied.isOk(), () -> "one whose packed references were deleted: " + emptied.detail()),
                    () -> assertTrue(foreign.isOk(), () -> "one with a file that names no reference: " + foreign.detail()),
                    () -> assertTrue(fetched.isOk(), () -> "and its fetch and hold: " + fetched.detail()),
                    () -> assertEquals(List.of(), writer.branchFaults(), "no branch has a fault"));
        }
    }
}
