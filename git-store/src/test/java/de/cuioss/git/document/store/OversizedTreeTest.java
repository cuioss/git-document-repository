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
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;


import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.core.JGitRepositoryOperations;
import de.cuioss.git.document.core.RemotePolicy;
import de.cuioss.git.document.core.TreeBound;
import de.cuioss.git.document.store.BranchHoldTest.Keys;
import de.cuioss.git.document.store.BranchHoldTest.Paths;
import de.cuioss.git.document.store.DocumentCollection.Kind;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.MalformedObjects;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.lib.TreeFormatter;
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * A branch whose tree contains itself many times stops nobody else (GDR-STORE-26): the clone keeps that branch at its
 * last commit within the bound of a tree, with and without a restricted key, and the other documents stay in the index
 * and can be saved, also after a restart and in a fresh clone.
 */
@EnableGeneratorController
@EnableTestLogger
@DisplayName("A tree above the bound holds its branch only (GDR-STORE-26)")
class OversizedTreeTest {

    private static final Attestation ATTESTATION = Attestation.empty();

    private static final String REFUSED_ON_MAIN =
            "refs/heads/main: tree above 200000 entries or 64 levels or not readable, not pushed";

    @TempDir
    Path temp;

    private final TestPersonDirectory persons = new TestPersonDirectory();

    /** Who signs the commit with the tree, and what the store checks. */
    enum Setup {

        /** No file of allowed signers. */
        WITHOUT_SIGNERS,

        /** A key is restricted, and the commit is not signed. */
        UNSIGNED,

        /** A key is restricted, and it signed the commit. */
        RESTRICTED_KEY
    }

    private static String word() {
        return Generators.strings("abcdefghijklmnopqrstuvwxyz", 8, 16).next();
    }

    private static <V> V value(StoreResult<V> result) {
        assertTrue(result.isOk(), () -> "accepted: " + result.detail());
        return Objects.requireNonNull(result.value(), "a success carries its value");
    }

    private static ObjectId repeating(Repository repository) throws IOException {
        return MalformedObjects.repeatingTree(repository, 10, 60);
    }

    private @Nullable Path signers(Setup setup, Keys keys, Paths paths) throws IOException {
        if (setup == Setup.WITHOUT_SIGNERS) {
            return null;
        }
        return Files.write(temp.resolve(word() + ".allowed"), keys.lines(paths));
    }

    private StoreWriter open(LocalRemote remote, Keys keys, @Nullable Path signers, Path gitDir) {
        return value(StoreWriter.open(new StoreRepository("audits", remote.uri().toString(), "", null), gitDir,
                new TechnicalUser(word(), null, new UsernamePasswordCredentialsProvider(word(), word())),
                BranchHoldTest.configuration(signers), List.of(), new StoreProviders(keys.writer(), persons, null),
                new JGitRepositoryOperations(RemotePolicy.localOnly()), Clock.systemUTC()));
    }

    private static DocumentKey document(DocumentCollection collection) {
        return value(DocumentKey.of(collection, Ulid.next()));
    }

    private static GitTreeEdit content(DocumentKey key) {
        return new GitTreeEdit.Put(key.collection().directory() + "/" + key.id() + "/document.yaml",
                word().getBytes(StandardCharsets.UTF_8));
    }

    /** Saves new content of a document and returns the commit. */
    private String save(StoreWriter writer, DocumentKey key) {
        var author = persons.caller("P0" + word());
        value(writer.draft(author, key, List.of(content(key)), word()));
        var saved = writer.save(author, ATTESTATION, key, Map.of(), word());
        return assertInstanceOf(SaveResult.Saved.class, saved, () -> "the save is pushed: " + saved).commitId();
    }

    /** What the index holds of a document's branch. */
    private static Set<DocumentKey> entries(StoreIndex<String> index, DocumentKey key) {
        return index.entries(StoreReferences.target(key), key.collection()).keySet();
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Setup.class)
    @DisplayName("GDR-STORE-26: beside a branch whose tree contains itself many times the others are indexed, fetched and saved, also after a restart and in a fresh clone")
    void othersGoOn(Setup setup, @Remote LocalRemote remote) throws Exception {
        var keys = Keys.generate();
        var signers = signers(setup, keys, Paths.generate());
        var collection = value(DocumentCollection.of("c" + word(), Kind.PER_DOCUMENT));
        var good = document(collection);
        var bad = document(collection);
        var later = document(collection);
        var branch = StoreReferences.target(bad);
        IndexContributor<String> contributor = document -> document.key().id();
        var gitDir = temp.resolve(word() + ".git");
        var bare = remote.repository();
        BranchHoldTest.commit(bare, StoreReferences.MAIN, keys.unrestricted(), Map.of(word(), word()));
        String before;
        ObjectId offending;

        try (var writer = open(remote, keys, signers, gitDir);
             var index = value(StoreIndex.open(writer, Map.of(collection, contributor)))) {
            save(writer, good);
            before = save(writer, bad);
            offending = BranchHoldTest.commitTree(bare, branch, setup == Setup.RESTRICTED_KEY ? keys.restricted() : null,
                    repeating(bare), ObjectId.fromString(before));

            var fetched = writer.fetch();
            var saved = save(writer, later);
            var again = save(writer, good);

            var held = List.of(new StoreWriter.HeldBranch(branch, before, offending.name()));
            assertAll(
                    () -> assertTrue(fetched.isOk(), () -> "the fetch goes on: " + fetched.detail()),
                    () -> assertEquals(held, writer.heldBranches(), "the branch is held before the commit"),
                    () -> assertFalse(index.isStale(), "every source is published"),
                    () -> assertEquals(Set.of(good), entries(index, good), "the other document stays"),
                    () -> assertEquals(Set.of(bad), entries(index, bad), "the held one as the last tree gives it"),
                    () -> assertEquals(Set.of(later), entries(index, later), "a new one is added"),
                    () -> assertEquals(ObjectId.fromString(saved), BranchHoldTest.tip(bare, StoreReferences.target(later)),
                            "the remote holds the new document"),
                    () -> assertEquals(ObjectId.fromString(again), BranchHoldTest.tip(bare, StoreReferences.target(good)),
                            "and the changed one"));
        }
        for (var dir : List.of(gitDir, temp.resolve(word() + ".git"))) {
            try (var writer = open(remote, keys, signers, dir);
                 var index = value(StoreIndex.open(writer, Map.of(collection, contributor)))) {
                goesOnAfterOpening(writer, index, new StoreWriter.HeldBranch(branch, before, offending.name()), bad,
                        later, bare);
            }
        }
    }

    /** Checks a newly opened writer beside a held document: the other one is indexed, and a further one is saved. */
    private void goesOnAfterOpening(StoreWriter writer, StoreIndex<String> index, StoreWriter.HeldBranch held,
            DocumentKey bad, DocumentKey other, Repository remote) {
        var indexed = entries(index, other);
        var saved = save(writer, other);

        assertAll(
                () -> assertEquals(List.of(held), writer.heldBranches(), "held again"),
                () -> assertFalse(index.isStale(), "every source is published"),
                () -> assertEquals(Set.of(other), indexed, "the other document is indexed at the open"),
                () -> assertEquals(Set.of(bad), entries(index, bad), "the held one before the commit"),
                () -> assertEquals(ObjectId.fromString(saved),
                        BranchHoldTest.tip(remote, StoreReferences.target(other)), "the save is pushed"));
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Setup.class)
    @DisplayName("GDR-STORE-26: a commit of an unrestricted key that brings the last tree back releases the branch, a branch without any commit within the bound is absent")
    void released(Setup setup, @Remote LocalRemote remote) throws Exception {
        var keys = Keys.generate();
        var signers = signers(setup, keys, Paths.generate());
        var signer = setup == Setup.RESTRICTED_KEY ? keys.restricted() : null;
        var bare = remote.repository();
        var branch = "refs/heads/" + word();
        var alone = "refs/heads/" + word();
        BranchHoldTest.commit(bare, StoreReferences.MAIN, keys.unrestricted(), Map.of(word(), word()));
        var files = Map.of(word(), word());
        var first = BranchHoldTest.commit(bare, branch, keys.unrestricted(), files);
        var above = BranchHoldTest.commitTree(bare, branch, signer, repeating(bare), first);
        // a small change on top: the tree stays above the bound
        var second = BranchHoldTest.commitTree(bare, branch, signer, MalformedObjects.repeatingTree(bare, 9, 7), above);
        var root = BranchHoldTest.commitTree(bare, alone, signer, repeating(bare));

        try (var writer = open(remote, keys, signers, temp.resolve(word() + ".git"))) {
            var held = Map.copyOf(byBranch(writer));
            var absent = BranchHoldTest.tip(writer.repository(), alone);
            var repaired = BranchHoldTest.commit(bare, branch, keys.unrestricted(), files, second);

            value(writer.fetch());

            assertAll(
                    () -> assertEquals(Map.of(branch, new StoreWriter.HeldBranch(branch, first.name(), above.name()),
                            alone, new StoreWriter.HeldBranch(alone, null, root.name())), held, "both are held"),
                    () -> assertNull(absent, "no commit of the branch can be read"),
                    () -> assertEquals(Set.of(alone), byBranch(writer).keySet(), "the repaired branch is released"),
                    () -> assertEquals(repaired, BranchHoldTest.tip(writer.repository(), branch), "and read on"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-26: a tree above the bound of a restricted key is restored by the whole tree before it only, by an unrestricted key only")
    void restoredByTheWholeTree(@Remote LocalRemote remote) throws Exception {
        var keys = Keys.generate();
        var signers = signers(Setup.RESTRICTED_KEY, keys, Paths.generate());
        var bare = remote.repository();
        var files = Map.of(word(), word(), word(), word());
        var first = BranchHoldTest.commit(bare, StoreReferences.MAIN, keys.unrestricted(), files);
        var above = BranchHoldTest.commitTree(bare, StoreReferences.MAIN, keys.restricted(), repeating(bare), first);
        var held = List.of(new StoreWriter.HeldBranch(StoreReferences.MAIN, first.name(), above.name()));

        try (var writer = open(remote, keys, signers, temp.resolve(word() + ".git"))) {
            var opened = writer.heldBranches();
            var bySelf = BranchHoldTest.commit(bare, StoreReferences.MAIN, keys.restricted(), files, above);
            value(writer.fetch());
            var afterOwn = writer.heldBranches();
            var other = BranchHoldTest.commit(bare, StoreReferences.MAIN, keys.unrestricted(),
                    Map.of(word(), word()), bySelf);
            value(writer.fetch());
            var afterOther = writer.heldBranches();
            var restored = BranchHoldTest.commit(bare, StoreReferences.MAIN, keys.unrestricted(), files, other);

            value(writer.fetch());

            assertAll(
                    () -> assertEquals(held, opened, "held at the open"),
                    () -> assertEquals(held, afterOwn, "the restricted key does not restore its own change"),
                    () -> assertEquals(held, afterOther, "another tree does not restore it"),
                    () -> assertEquals(List.of(), writer.heldBranches(), "the whole tree does"),
                    () -> assertEquals(restored, BranchHoldTest.tip(writer.repository(), StoreReferences.MAIN),
                            "the branch moves on"));
        }
    }

    /** Writes a tree of one file and, beside it, a directory. */
    private static ObjectId beside(Repository repository, String content, ObjectId directory) throws IOException {
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            var tree = new TreeFormatter();
            tree.append("a", FileMode.REGULAR_FILE,
                    inserter.insert(Constants.OBJ_BLOB, content.getBytes(StandardCharsets.UTF_8)));
            tree.append("z", FileMode.TREE, directory);
            var id = inserter.insert(tree);
            inserter.flush();
            return id;
        }
    }

    @Test
    @DisplayName("GDR-STORE-26: the tree a branch is held at releases it, also after a further offense on top of the tree above the bound")
    void stackedOffensesReleasedByTheHeldTree(@Remote LocalRemote remote) throws Exception {
        var keys = Keys.generate();
        var signers = signers(Setup.RESTRICTED_KEY, keys, Paths.generate());
        var bare = remote.repository();
        var tree = beside(bare, word(), MalformedObjects.repeatingTree(bare, 1, 1));
        var large = repeating(bare);
        var first = BranchHoldTest.commitTree(bare, StoreReferences.MAIN, keys.unrestricted(), tree);
        var above = BranchHoldTest.commitTree(bare, StoreReferences.MAIN, keys.restricted(),
                beside(bare, word(), large), first);
        var further = BranchHoldTest.commitTree(bare, StoreReferences.MAIN, keys.restricted(),
                beside(bare, word(), large), above);

        try (var writer = open(remote, keys, signers, temp.resolve(word() + ".git"))) {
            var opened = writer.heldBranches();
            var unsigned = BranchHoldTest.commitTree(bare, StoreReferences.MAIN, null, tree, further);
            value(writer.fetch());
            var afterUnsigned = writer.heldBranches();
            var restored = BranchHoldTest.commitTree(bare, StoreReferences.MAIN, keys.unrestricted(), tree, unsigned);

            value(writer.fetch());

            var held = List.of(new StoreWriter.HeldBranch(StoreReferences.MAIN, first.name(), above.name()));
            assertAll(
                    () -> assertEquals(held, opened, "held at the open"),
                    () -> assertEquals(held, afterUnsigned, "an unsigned commit with the tree does not release it"),
                    () -> assertEquals(List.of(), writer.heldBranches(), "one of an unrestricted key does"),
                    () -> assertEquals(restored, BranchHoldTest.tip(writer.repository(), StoreReferences.MAIN),
                            "the branch moves on"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-26: the tree a branch is held at releases it, also when a merge brought the tree above the bound")
    void mergedOffenseReleasedByTheHeldTree(@Remote LocalRemote remote) throws Exception {
        var keys = Keys.generate();
        var signers = signers(Setup.RESTRICTED_KEY, keys, Paths.generate());
        var bare = remote.repository();
        var side = "refs/heads/" + word();
        var files = Map.of(word(), word());
        var root = BranchHoldTest.commit(bare, side, keys.unrestricted(), Map.of(word(), word()));
        var main = BranchHoldTest.commit(bare, StoreReferences.MAIN, keys.unrestricted(), files, root);
        var above = BranchHoldTest.commitTree(bare, side, keys.restricted(), repeating(bare), root);
        var merge = BranchHoldTest.commit(bare, StoreReferences.MAIN, keys.unrestricted(), Map.of(word(), word()),
                main, above);

        try (var writer = open(remote, keys, signers, temp.resolve(word() + ".git"))) {
            var opened = byBranch(writer).get(StoreReferences.MAIN);
            var restored = BranchHoldTest.commit(bare, StoreReferences.MAIN, keys.unrestricted(), files, merge);

            value(writer.fetch());

            assertAll(
                    () -> assertEquals(new StoreWriter.HeldBranch(StoreReferences.MAIN, main.name(), above.name()),
                            opened, "held at the open"),
                    () -> assertEquals(Set.of(side), byBranch(writer).keySet(), "the side branch stays held"),
                    () -> assertEquals(restored, BranchHoldTest.tip(writer.repository(), StoreReferences.MAIN),
                            "the branch moves on"));
        }
    }

    private static Map<String, StoreWriter.HeldBranch> byBranch(StoreWriter writer) {
        return writer.heldBranches().stream()
                .collect(Collectors.toMap(StoreWriter.HeldBranch::branch, held -> held));
    }

    /** Writes a tree of two directories, {@code m} and {@code z}. */
    private static ObjectId directories(Repository repository, ObjectId m, ObjectId z) throws IOException {
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            var tree = new TreeFormatter();
            tree.append("m", FileMode.TREE, m);
            tree.append("z", FileMode.TREE, z);
            var id = inserter.insert(tree);
            inserter.flush();
            return id;
        }
    }

    @ParameterizedTest(name = "the tree of {0} is above the bound")
    @ValueSource(strings = {"the restricted commit", "the commit before it"})
    @DisplayName("GDR-STORE-26: a commit of a restricted key with a tree above the bound, or after one, is restored by the whole tree only, also when it changes nothing outside its paths")
    void restrictedKeyInsideItsPaths(String above, @Remote LocalRemote remote) throws Exception {
        var keys = Keys.generate();
        var signers = signers(Setup.RESTRICTED_KEY, keys, new Paths("m/", "m/" + word(), word(), word()));
        var bare = remote.repository();
        var small = MalformedObjects.repeatingTree(bare, 2, 1);
        // 111,110 entries: one is within the bound, two are above it
        var half = MalformedObjects.repeatingTree(bare, 10, 5);
        var before = directories(bare, small, half);
        var first = BranchHoldTest.commitTree(bare, StoreReferences.MAIN, keys.unrestricted(), before);
        ObjectId next;
        ObjectId last;
        if ("the restricted commit".equals(above)) {
            next = BranchHoldTest.commitTree(bare, StoreReferences.MAIN, keys.restricted(),
                    directories(bare, half, half), first);
            last = BranchHoldTest.commitTree(bare, StoreReferences.MAIN, keys.restricted(), before, next);
        } else {
            next = BranchHoldTest.commitTree(bare, StoreReferences.MAIN, null, directories(bare, small, repeating(bare)),
                    first);
            var changed = BranchHoldTest.commitTree(bare, StoreReferences.MAIN, keys.restricted(),
                    directories(bare, MalformedObjects.repeatingTree(bare, 3, 1), repeating(bare)), next);
            last = BranchHoldTest.commitTree(bare, StoreReferences.MAIN, null, before, changed);
        }

        try (var writer = open(remote, keys, signers, temp.resolve(word() + ".git"))) {
            var opened = writer.heldBranches();
            var restored = BranchHoldTest.commitTree(bare, StoreReferences.MAIN, keys.unrestricted(), before, last);

            value(writer.fetch());

            assertAll(
                    () -> assertEquals(List.of(new StoreWriter.HeldBranch(StoreReferences.MAIN, first.name(),
                            next.name())), opened, "held, although the tip has the tree the branch is held at"),
                    () -> assertEquals(List.of(), writer.heldBranches(), "released by an unrestricted key"),
                    () -> assertEquals(restored, BranchHoldTest.tip(writer.repository(), StoreReferences.MAIN),
                            "the branch moves on"));
        }
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Setup.class)
    @DisplayName("GDR-STORE-26: a branch held for a tree the clone lacks is released by the next fetch once the clone holds the tree")
    void missingTreeFound(Setup setup, @Remote LocalRemote remote) throws Exception {
        var keys = Keys.generate();
        var signers = signers(setup, keys, new Paths("m/", "m/" + word(), word(), word()));
        var signer = setup == Setup.RESTRICTED_KEY ? keys.restricted() : null;
        var bare = remote.repository();
        var branch = "refs/heads/" + word();
        var small = MalformedObjects.repeatingTree(bare, 2, 1);
        BranchHoldTest.commit(bare, StoreReferences.MAIN, keys.unrestricted(), Map.of(word(), word()));
        var first = BranchHoldTest.commitTree(bare, branch, keys.unrestricted(), directories(bare, small, small));

        try (var writer = open(remote, keys, signers, temp.resolve(word() + ".git"))) {
            var clone = writer.repository();
            // the clone holds the commit and has fetched it, so the next fetch transfers nothing
            var tree = directories(bare, MalformedObjects.repeatingTree(bare, 3, 1), small);
            var next = BranchHoldTest.commitTree(bare, branch, signer, tree, first);
            byte[] content;
            try (var reader = bare.newObjectReader()) {
                content = reader.open(next).getBytes();
            }
            BranchHoldTest.write(clone, StoreReferences.FETCHED_HEADS + branch.substring("refs/heads/".length()), null,
                    content);

            value(writer.fetch());
            var held = writer.heldBranches();
            directories(clone, MalformedObjects.repeatingTree(clone, 3, 1), small);
            value(writer.fetch());

            assertAll(
                    () -> assertEquals(List.of(new StoreWriter.HeldBranch(branch, first.name(), next.name())), held,
                            "held while the tree is missing"),
                    () -> assertEquals(List.of(), writer.heldBranches(), "released by the same writer"),
                    () -> assertEquals(next, BranchHoldTest.tip(clone, branch), "the branch moves on"));
        }
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(value = Setup.class, names = "RESTRICTED_KEY", mode = EnumSource.Mode.EXCLUDE)
    @DisplayName("GDR-STORE-26: a save and a finalize whose tree passes the bound are REFUSED and not pushed, and so is a draft on such a branch")
    void ownCommitRefused(Setup setup, @Remote LocalRemote remote) throws Exception {
        var keys = Keys.generate();
        var signers = signers(setup, keys, Paths.generate());
        var bare = remote.repository();
        var small = BranchHoldTest.commit(bare, StoreReferences.MAIN, keys.unrestricted(), Map.of(word(), word()));
        var key = onMain();
        var author = persons.caller("P0" + word());
        var document = document(value(DocumentCollection.of("d" + word(), Kind.PER_DOCUMENT)));

        try (var writer = open(remote, keys, signers, temp.resolve(word() + ".git"))) {
            value(writer.draft(author, key, List.of(content(key)), word()));
            save(writer, document);
            var main = BranchHoldTest.commitTree(bare, StoreReferences.MAIN, keys.unrestricted(),
                    flat(bare, TreeBound.MAX_ENTRIES), small);
            var drafts = references(writer.repository(), StoreReferences.DRAFTS);

            var saved = writer.save(author, ATTESTATION, key, Map.of(), word());
            var finalized = writer.finalizeVersion(author, ATTESTATION, document);
            var other = onMain();
            var drafted = writer.draft(author, other, List.of(content(other)), word());

            var notSaved = assertInstanceOf(SaveResult.NotSaved.class, saved, "nothing is pushed");
            assertAll(
                    () -> assertEquals(List.of(), writer.heldBranches(), "a tree of the bound itself is no hold"),
                    () -> assertEquals(StoreOutcome.REFUSED, notSaved.outcome(), "the save is refused"),
                    () -> assertEquals(REFUSED_ON_MAIN, notSaved.reason(), "the detail names the branch and the bound"),
                    () -> assertEquals(StoreOutcome.REFUSED, finalized.outcome(), "the finalize is refused"),
                    () -> assertEquals(REFUSED_ON_MAIN, finalized.detail(), "with the same detail"),
                    () -> assertEquals(StoreOutcome.REFUSED, drafted.outcome(), "the draft is refused"),
                    () -> assertEquals("draft: tree above 200000 entries or 64 levels, not written", drafted.detail(),
                            "the detail names the bound"),
                    () -> assertEquals(main, BranchHoldTest.tip(bare, StoreReferences.MAIN), "the remote is unchanged"),
                    () -> assertEquals(1, drafts.size(), "the draft of the refused save"),
                    () -> assertEquals(drafts, references(writer.repository(), StoreReferences.DRAFTS),
                            "the draft is kept as it was, and the refused one is not written"),
                    () -> assertEquals(Map.of(), references(writer.repository(), StoreReferences.APPLYING),
                            "the refused save records no draft as applied"));
        }
    }

    /** The references of a clone below a prefix, with the object each points at. */
    private static Map<String, ObjectId> references(Repository clone, String prefix) throws IOException {
        Map<String, ObjectId> references = new TreeMap<>();
        for (Ref ref : clone.getRefDatabase().getRefsByPrefix(prefix)) {
            references.put(ref.getName(), ref.getObjectId());
        }
        return references;
    }

    @Test
    @DisplayName("GDR-STORE-26: a draft never passes the bound, so it can always be changed further")
    void draftStaysWithinTheBound(@Remote LocalRemote remote) throws Exception {
        var keys = Keys.generate();
        var bare = remote.repository();
        // a file of the entry takes three more entries: two directories and itself
        BranchHoldTest.commitTree(bare, StoreReferences.MAIN, keys.unrestricted(),
                flat(bare, TreeBound.MAX_ENTRIES - 3));
        var key = onMain();
        var author = persons.caller("P0" + word());
        var first = content(key);
        var more = new GitTreeEdit.Put(first.path() + word(), word().getBytes(StandardCharsets.UTF_8));

        try (var writer = open(remote, keys, null, temp.resolve(word() + ".git"))) {
            value(writer.draft(author, key, List.of(first), word()));

            var above = writer.draft(author, key, List.of(more), word());
            var replaced = writer.draft(author, key, List.of(new GitTreeEdit.Delete(first.path()), more), word());

            assertAll(
                    () -> assertEquals(StoreOutcome.REFUSED, above.outcome(), "one file more is refused"),
                    () -> assertEquals("draft: tree above 200000 entries or 64 levels, not written", above.detail(),
                            "the detail names the bound"),
                    () -> assertTrue(replaced.isOk(), () -> "the draft is changed further: " + replaced.detail()));
        }
    }

    private static DocumentKey onMain() {
        return value(DocumentKey.of(value(DocumentCollection.of("c" + word(), Kind.MAIN)), "R-" + word()));
    }

    /** Writes a tree of the given number of files in its root. */
    private static ObjectId flat(Repository repository, int files) throws IOException {
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            var blob = inserter.insert(Constants.OBJ_BLOB, new byte[0]);
            var tree = new TreeFormatter(files * 40);
            for (int file = 0; file < files; file++) {
                tree.append("f" + (1_000_000 + file), FileMode.REGULAR_FILE, blob);
            }
            var id = inserter.insert(tree);
            inserter.flush();
            return id;
        }
    }
}
