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
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;


import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.core.JGitRepositoryOperations;
import de.cuioss.git.document.core.RemotePolicy;
import de.cuioss.git.document.store.BranchHoldTest.Keys;
import de.cuioss.git.document.store.DocumentCollection.Kind;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The moves of an operation reach every writer of the clone (GDR-STORE-9, GDR-STORE-10, finding STORE-C-4), through
 * two {@link StoreWriter}s over one clone directory against a {@code git-testing} local remote: a save through one
 * writer refreshes the index and calls the listener of the other, each commit once per subscription, and an exception
 * of a listener of one writer keeps no other writer from the move.
 * <p>
 * Names, ids and contents are generated.
 */
@EnableGeneratorController
@DisplayName("The moves of an operation reach every writer of the clone")
class SeveralWritersTest {

    private static final Attestation ATTESTATION = Attestation.empty();

    @TempDir
    Path temp;

    private final TestPersonDirectory persons = new TestPersonDirectory();

    private static String word() {
        return Generators.strings("abcdefghijklmnopqrstuvwxyz", 12, 20).next();
    }

    private static <V> V value(StoreResult<V> result) {
        assertTrue(result.isOk(), () -> "accepted: " + result.detail());
        return Objects.requireNonNull(result.value(), "a success carries its value");
    }

    /** The document of a test: its key and the file it holds, on {@code main} and its working branch of the remote. */
    private record Layout(DocumentKey key, String path) {

        String target() {
            return StoreReferences.target(key);
        }
    }

    private static Layout layout(Repository remote) throws IOException {
        var key = value(DocumentKey.of(value(DocumentCollection.of("c" + word(), Kind.PER_DOCUMENT)), Ulid.next()));
        var path = key.collection().name() + "/" + key.id() + "/" + word();
        var main = BranchHoldTest.commit(remote, StoreReferences.MAIN, null, Map.of(path, word()));
        BranchHoldTest.commit(remote, StoreReferences.target(key), null, Map.of(path, word()), main);
        return new Layout(key, path);
    }

    private StoreWriter open(LocalRemote remote, Path gitDir) {
        var now = Instant.ofEpochSecond(Generators.integers(1_500_000_000, 1_900_000_000).next());
        return value(StoreWriter.open(new StoreRepository(word(), remote.uri().toString(), word(), null), gitDir,
                new TechnicalUser(word(), null, new UsernamePasswordCredentialsProvider(word(), word())),
                BranchHoldTest.configuration(null), List.of(),
                new StoreProviders(Keys.generate().writer(), persons, null),
                new JGitRepositoryOperations(RemotePolicy.localOnly()), Clock.fixed(now, ZoneOffset.UTC)));
    }

    private Caller draft(StoreWriter writer, Layout layout) {
        var author = persons.caller(word());
        value(writer.draft(author, layout.key(),
                List.of(new GitTreeEdit.Put(layout.path(), word().getBytes(StandardCharsets.UTF_8))), word()));
        return author;
    }

    /**
     * Finding STORE-C-4: the moves of a save went to the index and the listeners of the saving writer alone. Without
     * the fix the index of the first writer stays at the commit it read and its listener is not called.
     */
    @Test
    @DisplayName("GDR-STORE-9, GDR-STORE-10: a save through a second writer reaches index and listener of the first, once")
    void saveThroughASecondWriterReachesTheFirst(@Remote LocalRemote remote) throws Exception {
        var layout = layout(remote.repository());
        var gitDir = temp.resolve(word() + ".git");
        List<String> toFirst = new CopyOnWriteArrayList<>();
        List<String> toSecond = new CopyOnWriteArrayList<>();
        IndexContributor<String> contributor = document -> document.key().id();

        try (var first = open(remote, gitDir);
             var index = value(StoreIndex.open(first, Map.of(layout.key().collection(), contributor)));
             var _ = first.subscribe(layout.target(), (branch, commitId) -> toFirst.add(commitId));
             var second = open(remote, gitDir);
             var _ = second.subscribe(layout.target(), (branch, commitId) -> toSecond.add(commitId))) {
            var author = draft(second, layout);

            var saved = assertInstanceOf(SaveResult.Saved.class,
                    second.save(author, ATTESTATION, layout.key(), Map.of(), word()));
            var afterSave = List.copyOf(toFirst);
            value(first.fetch());
            value(second.fetch());

            assertAll(
                    () -> assertEquals(Optional.of(saved.commitId()), index.commitId(layout.target()),
                            "the index of the first writer reads the commit the second saved"),
                    () -> assertFalse(index.isStale(), "and is current"),
                    () -> assertEquals(List.of(saved.commitId()), afterSave,
                            "the listener of the first writer is called with it"),
                    () -> assertEquals(List.of(saved.commitId()), toFirst, "once, also after a fetch of each writer"),
                    () -> assertEquals(List.of(saved.commitId()), toSecond,
                            "and the listener of the saving writer once"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-10: an exception of a listener of one writer keeps no other writer from the move")
    void listenerExceptionOfOneWriterKeepsNoOtherFromTheMove(@Remote LocalRemote remote) throws Exception {
        var layout = layout(remote.repository());
        var gitDir = temp.resolve(word() + ".git");
        var failure = new IllegalStateException(word());
        List<String> toFirst = new CopyOnWriteArrayList<>();
        IndexContributor<String> contributor = document -> document.key().id();

        try (var first = open(remote, gitDir);
             var index = value(StoreIndex.open(first, Map.of(layout.key().collection(), contributor)));
             var _ = first.subscribe(layout.target(), (branch, commitId) -> toFirst.add(commitId));
             var second = open(remote, gitDir);
             var _ = second.subscribe(layout.target(), (branch, commitId) -> {
                 throw failure;
             })) {
            var author = draft(second, layout);

            var key = layout.key();
            Map<String, String> expected = Map.of();
            var message = word();

            var thrown = assertThrows(IllegalStateException.class,
                    () -> second.save(author, ATTESTATION, key, expected, message));

            var tip = Objects.requireNonNull(BranchHoldTest.tip(first.repository(), layout.target())).name();
            assertAll(
                    () -> assertSame(failure, thrown, "the exception of the listener leaves the save"),
                    () -> assertEquals(List.of(tip), toFirst, "the listener of the other writer is called all the same"),
                    () -> assertEquals(Optional.of(tip), index.commitId(layout.target()),
                            "and its index reads the saved commit"),
                    () -> assertFalse(index.isStale(), "and is current"));
        }
    }

    /** The file of a loose object of a clone. */
    private static Path objectFile(Path gitDir, String id) {
        return gitDir.resolve("objects").resolve(id.substring(0, 2)).resolve(id.substring(2));
    }

    /**
     * The commit of a save cannot be read when the store walks it for a listener of the other writer, here because a
     * listener called before it moves the object aside. The move stays queued for that listener, and an operation of
     * the saving writer that moves nothing delivers it.
     */
    @Test
    @DisplayName("GDR-STORE-10: a move a listener of one writer could not read is delivered by an operation of another"
            + " writer that moves nothing")
    void unreadMoveIsRetriedByAnotherWriter(@Remote LocalRemote remote) throws Exception {
        var layout = layout(remote.repository());
        var gitDir = temp.resolve(word() + ".git");
        var aside = temp.resolve(word());
        var armed = new AtomicBoolean();
        List<String> calls = new CopyOnWriteArrayList<>();
        CommitListener recording = new CommitListener() {

            @Override
            public void committed(String branch, String commitId) {
                calls.add(commitId);
            }

            @Override
            public void missed(String branch) {
                calls.add("missed");
            }
        };

        try (var first = open(remote, gitDir);
             // subscribed before the recording listener, so it is called before it
             var _ = first.subscribe(layout.target(), (branch, commitId) -> {
                 if (armed.getAndSet(false)) {
                     try {
                         Files.move(objectFile(gitDir, commitId), aside);
                     } catch (IOException e) {
                         throw new UncheckedIOException(e);
                     }
                 }
             });
             var _ = first.subscribe(layout.target(), recording);
             var second = open(remote, gitDir)) {
            var author = draft(second, layout);
            armed.set(true);

            var saved = assertInstanceOf(SaveResult.Saved.class,
                    second.save(author, ATTESTATION, layout.key(), Map.of(), word()));
            var whileUnread = List.copyOf(calls);
            Files.move(aside, objectFile(gitDir, saved.commitId()));
            var fetched = second.fetch();

            assertAll(
                    () -> assertEquals(List.of("missed"), whileUnread,
                            "the listener of the first writer is told that it may lag and handed nothing"),
                    () -> assertEquals(StoreResult.ok(List.of()), fetched, "the fetch of the second writer moves nothing"),
                    () -> assertEquals(List.of("missed", saved.commitId()), calls,
                            "and delivers the commit to the listener of the first"));
        }
    }
}
