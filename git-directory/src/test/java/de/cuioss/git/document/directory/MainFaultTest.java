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
import static de.cuioss.git.document.directory.DirectoryFixtures.holdersOf;
import static de.cuioss.git.document.directory.DirectoryFixtures.loggedIn;
import static de.cuioss.git.document.directory.DirectoryFixtures.openPersonsAt;
import static de.cuioss.git.document.directory.DirectoryFixtures.signing;
import static de.cuioss.git.document.directory.DirectoryFixtures.tree;
import static de.cuioss.git.document.directory.DirectoryFixtures.value;
import static de.cuioss.git.document.directory.DirectoryFixtures.word;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.store.Caller;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.IndexContributor;
import de.cuioss.git.document.store.Membership;
import de.cuioss.git.document.store.SaveResult;
import de.cuioss.git.document.store.SaveStep;
import de.cuioss.git.document.store.SigningKeySource;
import de.cuioss.git.document.store.StoreIndex;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.TagCriteria;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.Repository;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * A {@code main} the clone lacks because the store could not check it is told by every reader of it, never read as a
 * repository without entries (GDR-STORE-26, GDR-DIR-8), through {@link GitPersonDirectory}, {@link Catalogs} and a
 * {@link StoreIndex} over a writer against a {@code git-testing} local remote; and a change of {@code main} saved
 * through a second writer of the clone reaches the directory of the first (finding STORE-C-4).
 * <p>
 * The fault is a commit in the history of {@code main} whose object the clone no longer holds, which a list of
 * signing keys with a restricted key makes the open read: the store then checks every commit of every branch. Its
 * repair puts the object back. Names, subjects and pseudonyms are generated; the outcomes and details are the
 * specified vocabulary.
 */
@EnableGeneratorController
@EnableTestLogger
@DisplayName("A main the clone lacks unchecked is told by the directory, the catalogs and an index")
class MainFaultTest {

    private static final String AUTHORITY = "https://idp.example";

    @TempDir
    Path temp;

    /** The configuration of a persons' repository whose list of signing keys holds a restricted key. */
    private Map<String, Object> configuration(String alias, SigningKeySource signing) throws IOException {
        var signers = temp.resolve(word() + ".allowed");
        Files.writeString(signers, word() + "@example.org paths=\"" + word() + "/\" "
                + value(signing().publicKey(word())) + "\n" + word() + "@example.org "
                + value(signing.publicKey(word())) + "\n");
        Map<String, Object> tree = tree(directory(alias), GitPersonDirectory.PROVIDER_ID);
        tree.put("signing", Map.of("key-source", DirectoryFixtures.SIGNING_ID, "key", word(), "allowed-signers",
                signers.toString()));
        return tree;
    }

    private static GitPersonDirectory directoryOf(Map<String, Object> tree) {
        return value(GitPersonDirectory.from(tree));
    }

    private static ObjectId main(Repository repository) throws IOException {
        Ref main = Objects.requireNonNull(repository.exactRef(MainTip.MAIN), "main");
        return main.getObjectId();
    }

    /** The file of a loose object of a clone. */
    private static Path objectFile(Path gitDir, ObjectId id) {
        return gitDir.resolve("objects").resolve(id.name().substring(0, 2)).resolve(id.name().substring(2));
    }

    /** Creates the bound entry of a new pair holding a role, through a directory, and returns the caller. */
    private static Caller bound(GitPersonDirectory persons, String name, Membership membership) {
        var caller = loggedIn(persons, AUTHORITY);
        value(persons.create(caller.authority(), caller.subject(), name, Set.of(membership), List.of(), attestation()));
        return caller;
    }

    private static IndexContributor<String> contributor() {
        return document -> document.key().id();
    }

    /**
     * Without the list of the branches an open took out, the open takes {@code main} out and every reader answers as
     * for a repository without entries:
     * the directory {@code REFUSED} for a pair that has an entry, the catalogs an unknown catalog, the index current.
     */
    @Test
    @DisplayName("GDR-STORE-26: main with an unreadable commit in its history is told by all three and returns with one fetch")
    void unreadableCommitInTheHistoryOfMainIsToldAndRepaired(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), Map.of("README.md", word()));
        var alias = word();
        var signing = signing();
        var tree = configuration(alias, signing);
        var gitDir = temp.resolve(word() + ".git");
        var membership = new Membership(word(), word());
        Caller first;
        ObjectId older;
        ObjectId tip;
        var writing = directoryOf(tree);
        try (var opened = openPersonsAt(remote, alias, tree, gitDir, writing, signing)) {
            value(writing.attach(opened.writer(), opened.repository(), catalogs(opened)));
            // the commits a writer saves are loose objects of its clone
            first = bound(writing, word(), membership);
            older = main(opened.repository());
            bound(writing, word(), new Membership(word(), word()));
            tip = main(opened.repository());
            assertEquals(List.of(), opened.writer().takenOut(), "the healthy clone lacks no branch");
        }
        var aside = temp.resolve(word());
        assertTrue(Files.isRegularFile(objectFile(gitDir, older)), "the older commit is a loose object of the clone");
        Files.move(objectFile(gitDir, older), aside);
        var subject = first.subject();
        var expectedTip = Optional.of(tip.name());
        var persons = directoryOf(tree);

        // what a reader is answered between the return of main and the read of the returned main: a listener that is
        // called before the directory and the catalogs
        List<StoreResult.Outcome> answeredAtTheReturn = new CopyOnWriteArrayList<>();

        try (var opened = openPersonsAt(remote, alias, tree, gitDir, persons, signing)) {
            var catalogs = catalogs(opened);
            try (var _ = opened.writer().subscribe(MainTip.MAIN, (branch, commitId) -> {
                     answeredAtTheReturn.add(persons.pseudonym(AUTHORITY, subject).outcome());
                     answeredAtTheReturn.add(catalogs.resolve(word(), word()).outcome());
                 });
                 var index = value(StoreIndex.open(opened.writer(), Map.of(PersonSave.PERSONS, contributor())))) {
                value(catalogs.attach(opened.writer(), opened.repository()));
                value(persons.attach(opened.writer(), opened.repository(), catalogs));
                var out = opened.writer().takenOut();
                var pseudonymWhileOut = persons.pseudonym(AUTHORITY, subject);
                var holdersWhileOut = holdersOf(persons, membership.team(), membership.role());
                var catalogWhileOut = catalogs.resolve(word(), word());
                var staleWhileOut = index.isStale();

                Files.move(aside, objectFile(gitDir, older));
                var fetched = opened.writer().fetch();

                assertAll(
                        () -> assertEquals(List.of(MainTip.MAIN), out, "the open succeeds and tells that it took main out"),
                        () -> assertEquals(StoreResult.of(StoreOutcome.UNAVAILABLE, GitPersonDirectory.STALE),
                                pseudonymWhileOut, "the directory tells, it knows no pair as unknown"),
                        () -> assertEquals(StoreOutcome.UNAVAILABLE, holdersWhileOut.outcome(),
                                "and answers no search as one without matches"),
                        () -> assertEquals(StoreResult.of(StoreOutcome.UNAVAILABLE, Catalogs.STALE), catalogWhileOut,
                                "the catalogs tell"),
                        () -> assertTrue(staleWhileOut, "the index is stale"),
                        () -> assertTrue(fetched.isOk(), () -> "the fetch after the repair succeeds: " + fetched.detail()),
                        () -> assertEquals(List.of(), opened.writer().takenOut(), "and main is no longer out"),
                        () -> assertEquals(Set.of(StoreOutcome.UNAVAILABLE), Set.copyOf(answeredAtTheReturn),
                                "a reader asked before the returned main is read is not answered from the empty state"),
                        () -> assertTrue(persons.pseudonym(AUTHORITY, subject).isOk(),
                                "the directory answers the pair without a new open or attach"),
                        () -> assertEquals(1, value(holdersOf(persons, membership.team(), membership.role())).size(),
                                "and the holder of the role"),
                        () -> assertNotEquals(StoreOutcome.UNAVAILABLE, catalogs.resolve(word(), word()).outcome(),
                                "the catalogs answer again"),
                        () -> assertEquals(expectedTip, index.commitId(MainTip.MAIN), "the index reads main"),
                        () -> assertFalse(index.isStale(), "and is current"));
            }
        }
    }

    @Test
    @DisplayName("GDR-STORE-26: a repository whose main was never pushed answers as an empty one")
    void repositoryWithoutMainIsEmpty(@Remote LocalRemote remote) throws Exception {
        var alias = word();
        var signing = signing();
        var tree = configuration(alias, signing);
        var persons = directoryOf(tree);

        try (var opened = openPersonsAt(remote, alias, tree, temp.resolve(word() + ".git"), persons, signing)) {
            var catalogs = catalogs(opened);
            value(catalogs.attach(opened.writer(), opened.repository()));
            value(persons.attach(opened.writer(), opened.repository(), catalogs));
            try (var index = value(StoreIndex.open(opened.writer(), Map.of(PersonSave.PERSONS, contributor())))) {
                var unknown = persons.pseudonym(AUTHORITY, word());

                assertAll(
                        () -> assertEquals(List.of(), opened.writer().takenOut(), "no branch is out"),
                        () -> assertEquals(StoreResult.of(StoreOutcome.REFUSED, GitPersonDirectory.NO_BOUND_ENTRY),
                                unknown, "the directory knows nobody"),
                        () -> assertEquals(List.of(),
                                value(holdersOf(persons, word(), word())), "and finds nobody"),
                        () -> assertNotEquals(StoreOutcome.UNAVAILABLE, catalogs.resolve(word(), word()).outcome(),
                                "the catalogs answer"),
                        () -> assertEquals(Optional.empty(), index.commitId(MainTip.MAIN), "the index reads no main"),
                        () -> assertFalse(index.isStale(), "and is current"));
            }
        }
    }

    /**
     * Finding STORE-C-4: the move of a save through a second writer of the clone did not reach the directory attached
     * to the first, which went on answering the role the save took away. Without the fix the assertion "the role is
     * gone" fails.
     */
    @Test
    @DisplayName("GDR-DIR-8: a role taken away through a second writer of the clone is gone in the directory of the first")
    void roleTakenAwayThroughASecondWriterIsGone(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), Map.of("README.md", word()));
        var alias = word();
        var signing = signing();
        var tree = tree(directory(alias), GitPersonDirectory.PROVIDER_ID);
        var gitDir = temp.resolve(word() + ".git");
        var membership = new Membership(word(), word());
        var name = word();
        var firstDirectory = directoryOf(tree);
        var secondDirectory = directoryOf(tree);

        try (var first = openPersonsAt(remote, alias, tree, gitDir, firstDirectory, signing);
             var second = openPersonsAt(remote, alias, tree, gitDir, secondDirectory, signing)) {
            value(firstDirectory.attach(first.writer(), first.repository(), catalogs(first)));
            value(secondDirectory.attach(second.writer(), second.repository(), catalogs(second)));
            var holder = bound(secondDirectory, name, membership);
            var pseudonym = value(secondDirectory.pseudonym(holder.authority(), holder.subject()));
            var heldBefore = holdersOf(firstDirectory, membership.team(), membership.role());

            value(secondDirectory.saveNameAndMemberships(holder, attestation(), pseudonym, name,
                    Set.of(new Membership(word(), word()))));
            var heldAfter = holdersOf(firstDirectory, membership.team(), membership.role());

            assertAll(
                    () -> assertEquals(List.of(pseudonym), value(heldBefore),
                            "the directory of the first writer reads the entry the second saved"),
                    () -> assertTrue(StoreOutcome.UNAVAILABLE.equals(heldAfter.outcome())
                            || List.of().equals(heldAfter.value()),
                            () -> "the role is gone, or the directory tells that it cannot answer: " + heldAfter));
        }
    }

    /**
     * Finding STORE-C-4: the commit that takes a role away cannot be read when the store walks it for the directory,
     * here because a listener called before the directory moves its object aside. Without the notice of the store
     * ({@code CommitListener.missed}) the directory goes on answering the role as held.
     */
    @Test
    @DisplayName("GDR-DIR-8: while the commit that takes a role away cannot be read the directory is UNAVAILABLE, and "
            + "the next fetch delivers it")
    void roleTakenAwayByACommitThatCannotBeReadIsNotAnswered(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), Map.of("README.md", word()));
        var alias = word();
        var signing = signing();
        var tree = tree(directory(alias), GitPersonDirectory.PROVIDER_ID);
        var gitDir = temp.resolve(word() + ".git");
        var membership = new Membership(word(), word());
        var name = word();
        var firstDirectory = directoryOf(tree);
        var secondDirectory = directoryOf(tree);
        var aside = temp.resolve(word());
        var armed = new AtomicBoolean();
        var movedAside = new AtomicReference<@Nullable Path>();

        try (var first = openPersonsAt(remote, alias, tree, gitDir, firstDirectory, signing);
             var second = openPersonsAt(remote, alias, tree, gitDir, secondDirectory, signing);
             // subscribed before the directory, so it is called before it
             var _ = first.writer().subscribe(MainTip.MAIN, (branch, commitId) -> {
                 if (armed.getAndSet(false)) {
                     Path file = objectFile(gitDir, ObjectId.fromString(commitId));
                     try {
                         Files.move(file, aside);
                     } catch (IOException e) {
                         throw new UncheckedIOException(e);
                     }
                     movedAside.set(file);
                 }
             })) {
            value(firstDirectory.attach(first.writer(), first.repository(), catalogs(first)));
            value(secondDirectory.attach(second.writer(), second.repository(), catalogs(second)));
            var holder = bound(secondDirectory, name, membership);
            var pseudonym = value(secondDirectory.pseudonym(holder.authority(), holder.subject()));
            var heldBefore = holdersOf(firstDirectory, membership.team(), membership.role());
            armed.set(true);

            secondDirectory.saveNameAndMemberships(holder, attestation(), pseudonym, name,
                    Set.of(new Membership(word(), word())));
            var whileUnread = holdersOf(firstDirectory, membership.team(), membership.role());
            Files.move(aside, Objects.requireNonNull(movedAside.get(), "the commit was moved aside"));
            var fetched = first.writer().fetch();
            var afterwards = holdersOf(firstDirectory, membership.team(), membership.role());

            assertAll(
                    () -> assertEquals(List.of(pseudonym), value(heldBefore), "the role is held at first"),
                    () -> assertEquals(StoreOutcome.UNAVAILABLE, whileUnread.outcome(),
                            () -> "the directory does not answer the role as held: " + whileUnread),
                    () -> assertTrue(fetched.isOk(), () -> "the fetch after the repair: " + fetched.detail()),
                    () -> assertEquals(List.of(), value(afterwards), "and the role is gone after that fetch"));
        }
    }

    /**
     * The directory is attached while {@code main} is healthy, and the open of a second writer of the clone then
     * takes {@code main} out. Without the mark a reader sets when it is told that the state is not served, the entries
     * of before are answered as current between the return of {@code main} and its read.
     */
    @Test
    @DisplayName("GDR-STORE-26: a directory told that main is out stays UNAVAILABLE until the returned main is read")
    void attachedDirectoryStaysUnavailableUntilTheReturnedMainIsRead(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), Map.of("README.md", word()));
        var alias = word();
        var signing = signing();
        var tree = configuration(alias, signing);
        var gitDir = temp.resolve(word() + ".git");
        var persons = directoryOf(tree);
        var armed = new AtomicBoolean();
        var subject = new AtomicReference<@Nullable String>();
        List<StoreResult.Outcome> answeredAtTheReturn = new CopyOnWriteArrayList<>();
        var aside = temp.resolve(word());

        try (var first = openPersonsAt(remote, alias, tree, gitDir, persons, signing);
             // subscribed before the directory, so it is called before it
             var _ = first.writer().subscribe(MainTip.MAIN, (branch, commitId) -> {
                 if (armed.get()) {
                     answeredAtTheReturn.add(persons.pseudonym(AUTHORITY,
                             Objects.requireNonNull(subject.get())).outcome());
                 }
             })) {
            value(persons.attach(first.writer(), first.repository(), catalogs(first)));
            subject.set(bound(persons, word(), new Membership(word(), word())).subject());
            var older = main(first.repository());
            bound(persons, word(), new Membership(word(), word()));
            var whileHealthy = persons.pseudonym(AUTHORITY, Objects.requireNonNull(subject.get()));
            Files.move(objectFile(gitDir, older), aside);

            try (var second = openPersonsAt(remote, alias, tree, gitDir, directoryOf(tree), signing)) {
                var out = second.writer().takenOut();
                var whileOut = persons.pseudonym(AUTHORITY, Objects.requireNonNull(subject.get()));
                Files.move(aside, objectFile(gitDir, older));
                armed.set(true);
                var fetched = first.writer().fetch();
                var afterwards = persons.pseudonym(AUTHORITY, Objects.requireNonNull(subject.get()));

                assertAll(
                        () -> assertTrue(whileHealthy.isOk(), "the directory answers while main is healthy"),
                        () -> assertEquals(List.of(MainTip.MAIN), out, "the second open takes main out"),
                        () -> assertEquals(StoreOutcome.UNAVAILABLE, whileOut.outcome(),
                                "and the directory of the first writer tells"),
                        () -> assertTrue(fetched.isOk(), () -> "the fetch after the repair: " + fetched.detail()),
                        () -> assertEquals(List.of(StoreOutcome.UNAVAILABLE), List.copyOf(answeredAtTheReturn),
                                "a reader asked before the returned main is read is not answered the entries of"
                                        + " before"),
                        () -> assertTrue(afterwards.isOk(), "and the directory answers again after that read"));
            }
        }
    }

    /**
     * A reader is stopped where it has asked whether {@code main} is out and has not compared how often it was, before
     * and after it computes its answer, for a whole cycle: the open of a second writer takes {@code main} out, the
     * object is put back, and a fetch returns {@code main} and reads it.
     *
     * @param stoppedAt at which of its questions the reader is stopped
     */
    @ParameterizedTest
    @ValueSource(ints = {1, 2})
    @DisplayName("GDR-STORE-26: a reader stopped while main is taken out, repaired and fetched does not give the answer of before")
    void readerStoppedForAWholeCycleDoesNotAnswerFromBefore(int stoppedAt, @Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), Map.of("README.md", word()));
        var alias = word();
        var signing = signing();
        var tree = configuration(alias, signing);
        var gitDir = temp.resolve(word() + ".git");
        var aside = temp.resolve(word());
        var membership = new Membership(word(), word());
        var cycle = new Cycle();
        var persons = value(GitPersonDirectory.from(tree, new Pseudonyms()::next, () -> {
        }, Clock.systemUTC(), () -> {
        }, cycle));
        var catalogs = value(Catalogs.from(tree, () -> {
        }, () -> {
        }, cycle));

        try (var first = openPersonsAt(remote, alias, tree, gitDir, persons, signing)) {
            value(catalogs.attach(first.writer(), first.repository()));
            value(persons.attach(first.writer(), first.repository(), catalogs));
            var caller = bound(persons, word(), membership);
            var pseudonym = value(persons.pseudonym(caller.authority(), caller.subject()));
            var image = RealImages.encoded(RealImages.picture(BufferedImage.TYPE_INT_ARGB), "png");
            value(persons.saveImage(caller, attestation(), pseudonym, new ByteArrayInputStream(image), image.length));
            var older = main(first.repository());
            bound(persons, word(), new Membership(word(), word()));
            var name = word();
            Map<String, Supplier<Object>> readers = new LinkedHashMap<>();
            readers.put("pseudonym", () -> persons.pseudonym(caller.authority(), caller.subject()).outcome());
            readers.put("login", () -> persons.login(caller.authority(), caller.subject()).outcome());
            readers.put("entry", () -> persons.entry(pseudonym).outcome());
            readers.put("find", () -> holdersOf(persons, membership.team(), membership.role()).outcome());
            readers.put("image", () -> outcomeOfImage(persons, pseudonym));
            readers.put("catalogs.current", () -> catalogs.current().outcome());
            readers.put("catalogs.resolve", () -> catalogs.resolve("role", name).outcome());
            readers.put("catalogs.retired", () -> catalogs.retired("role", name).outcome());
            readers.put("catalogs.entry", () -> catalogs.entry("catalogs/role/" + name).outcome());
            readers.put("catalogs.find", () -> catalogs.find(CatalogQuery.of("role")).outcome());
            readers.put("catalogs.find, refused tag", () -> catalogs
                    .find(CatalogQuery.of("role").withTags(TagCriteria.allOf("catalogs/" + name + "/" + name))).outcome());
            readers.put("catalogs.texts", () -> catalogs.texts("role").outcome());

            Map<String, Object> answers = new LinkedHashMap<>();
            for (var reader : readers.entrySet()) {
                var before = reader.getValue().get();
                cycle.arm(stoppedAt, () -> {
                    Files.move(objectFile(gitDir, older), aside);
                    try (var second = openPersonsAt(remote, alias, tree, gitDir, directoryOf(tree), signing)) {
                        assertEquals(List.of(MainTip.MAIN), second.writer().takenOut(), "the second open takes main out");
                    }
                    Files.move(aside, objectFile(gitDir, older));
                    value(first.writer().fetch());
                    assertEquals(List.of(), first.writer().takenOut(), "main has returned");
                });

                var stopped = reader.getValue().get();

                assertTrue(cycle.ran(), () -> reader.getKey() + " was stopped for the cycle");
                assertFalse(isUnavailable(before), () -> reader.getKey() + " answers while main is healthy");
                assertEquals(before, reader.getValue().get(), () -> reader.getKey() + " answers again after the cycle");
                answers.put(reader.getKey(), stopped);
            }

            assertAll(answers.entrySet().stream().map(answer -> () -> assertTrue(isUnavailable(answer.getValue()),
                    () -> answer.getKey() + " does not answer from before the cycle: " + answer.getValue())));
        }
    }

    /** Reads the image and closes its content, so nothing of a reader stays open. */
    private static Object outcomeOfImage(GitPersonDirectory persons, String pseudonym) {
        var image = persons.image(pseudonym);
        try (var content = image.value()) {
            assertEquals(image.isOk(), content != null, "an answer without success carries no content");
            return image.outcome();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Test
    @DisplayName("GDR-STORE-10: an attach from inside a save step is refused, leaves the instance detached, and succeeds afterwards")
    void attachInsideAStepIsRefused(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), Map.of("README.md", word()));
        var alias = word();
        var signing = signing();
        var tree = configuration(alias, signing);
        var persons = directoryOf(tree);
        var late = value(Catalogs.from(tree));
        var latePersons = directoryOf(tree);

        try (var opened = openPersonsAt(remote, alias, tree, temp.resolve(word() + ".git"), persons, signing)) {
            var writer = opened.writer();
            var repository = opened.repository();
            var catalogs = catalogs(opened);
            value(persons.attach(writer, repository, catalogs));
            var caller = bound(persons, word(), new Membership(word(), word()));
            var key = new DocumentKey(PersonSave.PERSONS, value(persons.pseudonym(caller.authority(), caller.subject())));
            var saved = writer.saveFromStep(caller, attestation(), key, word(), attempt -> {
                assertThrows(IllegalStateException.class, () -> late.attach(writer, repository));
                assertThrows(IllegalStateException.class, () -> latePersons.attach(writer, repository, catalogs));
                return new SaveStep.Edits(List.of());
            });
            var detached = late.current();

            assertAll(
                    () -> assertInstanceOf(SaveResult.Saved.class, saved, () -> "the step ran: " + saved),
                    () -> assertEquals(StoreResult.of(StoreOutcome.UNAVAILABLE, Catalogs.NOT_ATTACHED), detached),
                    () -> assertEquals(DirectoryOutcome.OK, late.attach(writer, repository).outcome()),
                    () -> assertEquals(DirectoryOutcome.OK, latePersons.attach(writer, repository, catalogs).outcome()));
        }
    }

    private static boolean isUnavailable(Object outcome) {
        return StoreOutcome.UNAVAILABLE.equals(outcome)
                || new DirectoryResult.PassedOn(StoreOutcome.UNAVAILABLE).equals(outcome);
    }

    /** What a stopped reader meets: an armed action, run once at the given question of the reader. */
    private static final class Cycle implements Runnable {

        /** An action of the fixture. */
        @FunctionalInterface
        interface Action {

            void run() throws IOException;
        }

        private @Nullable Action action;
        private int questions;

        void arm(int stoppedAt, Action armed) {
            questions = stoppedAt;
            action = armed;
        }

        boolean ran() {
            return action == null;
        }

        @Override
        public void run() {
            @Nullable Action armed = action;
            if (armed == null || --questions > 0) {
                return;
            }
            action = null;
            try {
                armed.run();
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
    }

    /** Makes the fetched reference of a branch of a clone a file that is no reference. */
    private static void damage(Path gitDir, String branch) throws IOException {
        Path file = gitDir.resolve("refs/fetched/heads").resolve(branch.substring("refs/heads/".length()));
        Files.createDirectories(file.getParent());
        Files.writeString(file, "");
    }

    /**
     * A save whose edits change nothing on the tip of the clone fetches before it answers. Without the fetch for named
     * branches it ended as the fetch of the writer did, at the fault of a branch the directory never reads.
     */
    @Test
    @DisplayName("GDR-STORE-26: a save of an entry ends at a fault of main, naming it, and at no fault of another branch")
    void saveOfAnEntryEndsAtTheFaultOfMainAlone(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), Map.of("README.md", word()));
        var alias = word();
        var signing = signing();
        var tree = tree(directory(alias), GitPersonDirectory.PROVIDER_ID);
        var gitDir = temp.resolve(word() + ".git");
        var membership = new Membership(word(), word());
        var name = word();
        var other = "refs/heads/x" + word();
        var persons = directoryOf(tree);

        try (var opened = openPersonsAt(remote, alias, tree, gitDir, persons, signing)) {
            value(persons.attach(opened.writer(), opened.repository(), catalogs(opened)));
            var holder = bound(persons, name, membership);
            var pseudonym = value(persons.pseudonym(holder.authority(), holder.subject()));
            var without = persons.saveNameAndMemberships(holder, attestation(), pseudonym, name, Set.of(membership));
            damage(gitDir, other);

            var fetched = opened.writer().fetch();
            var besideTheFault = persons.saveNameAndMemberships(holder, attestation(), pseudonym, name,
                    Set.of(membership));
            damage(gitDir, MainTip.MAIN);
            var atTheFault = persons.saveNameAndMemberships(holder, attestation(), pseudonym, name,
                    Set.of(membership));

            assertAll(
                    () -> assertTrue(without.isOk(), () -> "the control without a fault: " + without.detail()),
                    () -> assertTrue(String.valueOf(fetched.detail()).startsWith(other + ": "),
                            () -> "the control: the fetch of every branch ends at the other branch: " + fetched),
                    () -> assertEquals(without, besideTheFault, "the save ends as without the fault"),
                    () -> assertFalse(atTheFault.isOk(), "a fault of main ends the save"),
                    () -> assertTrue(String.valueOf(atTheFault.detail()).startsWith(MainTip.MAIN + ": "),
                            () -> "naming main: " + atTheFault.detail()),
                    () -> assertEquals(new DirectoryResult.PassedOn(new StoreResult.PassedOn(GitOutcome.FAILED)),
                            atTheFault.outcome(), "as the passed-on failure of the fetch"));
        }
    }
}
