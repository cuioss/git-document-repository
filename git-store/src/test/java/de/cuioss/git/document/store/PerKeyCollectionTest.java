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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.Period;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;


import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.core.RemotePolicy;
import de.cuioss.git.document.store.DocumentCollection.Kind;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import org.eclipse.jgit.dircache.DirCache;
import org.eclipse.jgit.dircache.DirCacheBuilder;
import org.eclipse.jgit.dircache.DirCacheEntry;
import org.eclipse.jgit.lib.CommitBuilder;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.RefUpdate;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider;
import org.eclipse.jgit.treewalk.TreeWalk;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.EnumSource.Mode;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The per-key collection of GDR-STORE-29 against a {@code git-testing} local remote whose {@code main} holds files: one
 * branch per readable key that starts empty, one draft per file, no version, and the index of its branches.
 * <p>
 * Keys, ids, pseudonyms and contents are generated; the reference layout and the details are the specified vocabulary
 * and kept as literals.
 */
@EnableGeneratorController
@EnableTestLogger(rootLevel = TestLogLevel.DEBUG)
@DisplayName("Per-key collections (GDR-STORE-29)")
class PerKeyCollectionTest {

    private static final Attestation ATTESTATION = Attestation.empty();

    @TempDir
    Path temp;

    private final TestPersonDirectory persons = new TestPersonDirectory();

    private static String word() {
        return Generators.strings("abcdefghijklmnopqrstuvwxyz", 8, 16).next();
    }

    private static String readable() {
        return Generators.strings("abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789", 16, 24).next();
    }

    private static String content() {
        return Generators.letterStrings(24, 40).next();
    }

    private static <V> V value(StoreResult<V> result) {
        assertTrue(result.isOk(), () -> "accepted: " + result.detail());
        return Objects.requireNonNull(result.value(), "a success carries its value");
    }

    private static DocumentCollection perKey() {
        return value(DocumentCollection.of("c" + word(), Kind.PER_KEY));
    }

    private static DocumentKey key(DocumentCollection collection, String readableKey) {
        return value(DocumentKey.of(collection, readableKey + "/" + Ulid.next()));
    }

    private static String file(DocumentKey key) {
        return key.collection().name() + "/" + key.id() + ".yaml";
    }

    private static List<GitTreeEdit> put(DocumentKey key, String content) {
        return List.of(new GitTreeEdit.Put(file(key), content.getBytes(StandardCharsets.UTF_8)));
    }

    private static ObjectId commit(Repository repository, String ref, Map<String, String> files, ObjectId... parents)
            throws IOException {
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            DirCache index = DirCache.newInCore();
            DirCacheBuilder builder = index.builder();
            for (Map.Entry<String, String> file : files.entrySet()) {
                var entry = new DirCacheEntry(file.getKey());
                entry.setFileMode(FileMode.REGULAR_FILE);
                entry.setObjectId(
                        inserter.insert(Constants.OBJ_BLOB, file.getValue().getBytes(StandardCharsets.UTF_8)));
                builder.add(entry);
            }
            builder.finish();
            var commit = new CommitBuilder();
            var ident = new PersonIdent(readable(), "");
            commit.setTreeId(index.writeTree(inserter));
            commit.setParentIds(parents);
            commit.setAuthor(ident);
            commit.setCommitter(ident);
            commit.setMessage(word());
            var id = inserter.insert(commit);
            inserter.flush();
            RefUpdate update = repository.updateRef(ref);
            update.setNewObjectId(id);
            update.setForceUpdate(true);
            var result = update.update();
            assertTrue(result == RefUpdate.Result.NEW || result == RefUpdate.Result.FORCED
                    || result == RefUpdate.Result.FAST_FORWARD, () -> "the fixture reference is written: " + result);
            return id;
        }
    }

    /** Deletes the loose object of a blob. */
    private static void deleteBlob(Repository repository, String content) throws IOException {
        String id;
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            id = inserter.idFor(Constants.OBJ_BLOB, content.getBytes(StandardCharsets.UTF_8)).name();
        }
        Files.delete(repository.getDirectory().toPath().resolve("objects").resolve(id.substring(0, 2))
                .resolve(id.substring(2)));
    }

    private static RevCommit parse(Repository repository, String revision) throws IOException {
        try (RevWalk walk = new RevWalk(repository)) {
            RevCommit commit = walk.parseCommit(repository.resolve(revision));
            walk.parseBody(commit);
            return commit;
        }
    }

    private static Set<String> paths(Repository repository, String revision) throws IOException {
        Set<String> paths = new TreeSet<>();
        try (TreeWalk walk = new TreeWalk(repository)) {
            walk.addTree(parse(repository, revision).getTree());
            walk.setRecursive(true);
            while (walk.next()) {
                paths.add(walk.getPathString());
            }
        }
        return paths;
    }

    private StoreWriter open(LocalRemote remote) {
        Map<String, Object> tree = new LinkedHashMap<>();
        tree.put("save", Map.of("max-attempts", 3));
        tree.put("drafts", Map.of("expiry", Period.ofDays(30).toString()));
        tree.put("fetch", Map.of("interval", Duration.ofMinutes(5).toString()));
        tree.put("signing", Map.of("key", word()));
        return value(StoreWriter.open(new StoreRepository(word(), remote.uri().toString(), word(), null),
                temp.resolve(word() + ".git"),
                new TechnicalUser(word(), null, new UsernamePasswordCredentialsProvider(word(), word())),
                value(StoreConfiguration.from(tree, RemotePolicy.localOnly())), List.of(),
                new StoreProviders(TestKeys.ed25519().source(), persons, null), new ScriptedRepositoryOperations(),
                Clock.fixed(Instant.ofEpochSecond(Generators.integers(1_000_000_000, 2_000_000_000).next()),
                        ZoneOffset.UTC)));
    }

    private static String save(StoreWriter writer, Caller caller, DocumentKey key) {
        return assertInstanceOf(SaveResult.Saved.class,
                writer.save(caller, ATTESTATION, key, Map.of(), word()), "the save is saved").commitId();
    }

    @Nested
    @DisplayName("Keys and references")
    class Keys {

        @Test
        @DisplayName("GDR-STORE-29: a key names its branch and its own draft")
        void namesBranchAndDraft() {
            var collection = perKey();
            var readable = readable();
            var ulid = Ulid.next();
            var author = readable();

            var key = value(DocumentKey.of(collection, readable + "/" + ulid));

            var branch = "refs/heads/" + collection.name() + "/" + readable;
            assertAll(
                    () -> assertEquals(Optional.of(readable), key.readableKey()),
                    () -> assertEquals(branch, StoreReferences.target(key)),
                    () -> assertEquals(branch, value(StoreReferences.target(collection, readable))),
                    () -> assertEquals("refs/drafts/" + author + "/" + collection.name() + "/" + readable + "/" + ulid,
                            value(StoreReferences.draft(author, key))));
        }

        @ParameterizedTest
        @ValueSource(strings = {"", "/", "key", "key/", "/01ARZ3NDEKTSV4RRFFQ69G5FAV", "01ARZ3NDEKTSV4RRFFQ69G5FAV",
                "key/R-1", "k.y/01ARZ3NDEKTSV4RRFFQ69G5FAV", "../01ARZ3NDEKTSV4RRFFQ69G5FAV",
                "key/01ARZ3NDEKTSV4RRFFQ69G5FAV/x", "a/b/01ARZ3NDEKTSV4RRFFQ69G5FAV"})
        @DisplayName("GDR-STORE-29: an id that is not <key>/<ulid> is MALFORMED")
        void refusesAnotherForm(String id) {
            var collection = perKey();

            var refused = DocumentKey.of(collection, id);

            assertAll(
                    () -> assertEquals(StoreOutcome.MALFORMED, refused.outcome()),
                    () -> assertEquals("id: invalid", refused.detail()),
                    () -> assertThrows(IllegalArgumentException.class, () -> new DocumentKey(collection, id)));
        }

        @ParameterizedTest
        @EnumSource(value = Kind.class, names = "PER_KEY", mode = Mode.EXCLUDE)
        @DisplayName("GDR-STORE-29: a collection of another kind has no readable key and no branch per key")
        void otherKindsHaveNoReadableKey(Kind kind) {
            var collection = value(DocumentCollection.of("c" + word(), kind));

            var key = value(DocumentKey.of(collection, Ulid.next()));
            var branch = StoreReferences.target(collection, readable());

            assertAll(
                    () -> assertEquals(Optional.empty(), key.readableKey()),
                    () -> assertEquals(StoreOutcome.MALFORMED, branch.outcome()),
                    () -> assertEquals("collection: not kept per key", branch.detail()));
        }

        @ParameterizedTest
        @ValueSource(strings = {"", "a.b", "a/b", "..", "a b"})
        @DisplayName("GDR-STORE-29: a readable key that is no reference segment names no branch")
        void refusesInvalidReadableKey(String readableKey) {
            var branch = StoreReferences.target(perKey(), readableKey);

            assertAll(
                    () -> assertEquals(StoreOutcome.MALFORMED, branch.outcome()),
                    () -> assertEquals("key: invalid", branch.detail()));
        }

        @Test
        @DisplayName("GDR-STORE-29: a path belongs to the file its readable key and ULID name")
        void mapsPaths() {
            var collection = perKey();
            var key = key(collection, readable());
            var base = collection.name() + "/";

            assertAll(
                    () -> assertEquals(Optional.of(key), DocumentPaths.key(collection, base + key.id())),
                    () -> assertEquals(Optional.of(key), DocumentPaths.key(collection, base + key.id() + ".yaml")),
                    () -> assertEquals(Optional.of(key), DocumentPaths.key(collection, base + key.id() + "/a/b.txt")),
                    () -> assertEquals(Optional.empty(), DocumentPaths.key(collection, base + readable() + ".yaml")),
                    () -> assertEquals(Optional.empty(), DocumentPaths.key(collection, base + Ulid.next())),
                    () -> assertEquals(Optional.empty(),
                            DocumentPaths.key(collection, base + readable() + "/" + word() + ".yaml")),
                    () -> assertEquals(Optional.empty(),
                            DocumentPaths.key(collection, base + "a.b/" + Ulid.next() + ".yaml")));
        }
    }

    @Nested
    @DisplayName("Drafts and saves")
    class Saves {

        @Test
        @DisplayName("GDR-STORE-29: a branch starts empty, with a root commit, although main holds files")
        void startsEmpty(@Remote LocalRemote remote) throws Exception {
            commit(remote.repository(), StoreReferences.MAIN, Map.of(word() + ".txt", content()));
            var key = key(perKey(), readable());
            var caller = persons.caller(readable());

            try (var writer = open(remote)) {
                var draft = value(writer.draft(caller, key, put(key, content()), word()));
                var draftParents = parse(writer.repository(), draft).getParentCount();
                var saved = save(writer, caller, key);

                assertAll(
                        () -> assertEquals(0, draftParents, "the draft has no parent"),
                        () -> assertEquals(saved, parse(remote.repository(), StoreReferences.target(key)).name()),
                        () -> assertEquals(0, parse(remote.repository(), saved).getParentCount(), "a root commit"),
                        () -> assertEquals(Set.of(file(key)), paths(remote.repository(), saved)));
            }
        }

        @Test
        @DisplayName("GDR-STORE-6, GDR-STORE-29: a save whose message is the finalize subject of its own key is "
                + "MALFORMED and writes nothing")
        void refusesItsOwnFinalizeSubject(@Remote LocalRemote remote) throws Exception {
            commit(remote.repository(), StoreReferences.MAIN, Map.of(word() + ".txt", content()));
            var key = key(perKey(), readable());
            var caller = persons.caller(readable());

            try (var writer = open(remote)) {
                value(writer.draft(caller, key, put(key, content()), word()));

                var refused = writer.save(caller, ATTESTATION, key, Map.of(),
                        "Finalize " + key.collection().name() + "/" + key.id() + " v1");

                assertAll(
                        () -> assertEquals(new SaveResult.NotSaved(StoreOutcome.MALFORMED,
                                ExplicitSave.FINALIZE_SUBJECT), refused),
                        () -> assertNull(remote.repository().exactRef(StoreReferences.target(key)),
                                "no branch of the key is written"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-29: two files of one author under one key have two drafts, and a save carries one")
        void oneDraftPerFile(@Remote LocalRemote remote) throws Exception {
            var collection = perKey();
            var readable = readable();
            var first = key(collection, readable);
            var second = key(collection, readable);
            var author = readable();
            var caller = persons.caller(author);

            try (var writer = open(remote)) {
                value(writer.draft(caller, first, put(first, content()), word()));
                value(writer.draft(caller, second, put(second, content()), word()));
                var listed = value(writer.draftFinder().find(new DraftQuery(author)));
                save(writer, caller, second);
                var afterFirstSave = paths(remote.repository(), StoreReferences.target(second));
                var left = value(writer.draftFinder().find(new DraftQuery(author)));
                // the draft of the first file has no commit in common with the branch the second one created
                save(writer, caller, first);

                assertAll(
                        () -> assertEquals(new TreeSet<>(Set.of(first.id(), second.id())),
                                new TreeSet<>(listed.stream().map(Draft::id).toList()), "both drafts are listed"),
                        () -> assertEquals(Set.of(file(second)), afterFirstSave, "the save carries its own file only"),
                        () -> assertEquals(List.of(first.id()), left.stream().map(Draft::id).toList()),
                        () -> assertEquals(List.of(collection.name()), left.stream().map(Draft::collection).toList()),
                        () -> assertEquals(new TreeSet<>(Set.of(file(first), file(second))),
                                paths(remote.repository(), StoreReferences.target(first)),
                                "the later save adds its file to the branch"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-29: two instances creating one branch both save, the second on top of the first")
        void twoInstancesCreateOneBranch(@Remote LocalRemote remote) {
            var collection = perKey();
            var readable = readable();
            var first = key(collection, readable);
            var second = key(collection, readable);
            var caller = persons.caller(readable());

            try (var writer = open(remote); var other = open(remote)) {
                value(writer.draft(caller, first, put(first, content()), word()));
                value(other.draft(caller, second, put(second, content()), word()));
                var firstCommit = save(writer, caller, first);
                var secondCommit = save(other, caller, second);

                assertAll(
                        () -> assertEquals(firstCommit,
                                parse(remote.repository(), secondCommit).getParent(0).name()),
                        () -> assertEquals(new TreeSet<>(Set.of(file(first), file(second))),
                                paths(remote.repository(), StoreReferences.target(first))));
            }
        }

        @Test
        @DisplayName("GDR-STORE-29: an edit, a binary and a step outside the readable key are MALFORMED and write nothing")
        void refusesAPathOutsideTheKey(@Remote LocalRemote remote) {
            var collection = perKey();
            var readable = readable();
            var key = key(collection, readable);
            var other = key(collection, readable());
            var caller = persons.caller(readable());
            var refused = StoreResult.of(StoreOutcome.MALFORMED, "edits: a path outside the readable key");
            byte[] bytes = content().getBytes(StandardCharsets.UTF_8);

            try (var writer = open(remote)) {
                var edit = writer.draft(caller, key, put(other, content()), word());
                var deletion = writer.draft(caller, key, List.of(new GitTreeEdit.Delete(readable + ".yaml")), word());
                var upload = value(writer.binaries().upload(new ByteArrayInputStream(bytes), bytes.length));
                var binary = writer.binaries().draft(caller, key, List.of(), Map.of(file(other), upload), word());
                value(writer.draft(caller, key, put(key, content()), word()));
                var step = writer.save(caller, ATTESTATION, key, Map.of(), word(),
                        _ -> new SaveStep.Edits(put(other, content())));
                var move = writer.save(caller, ATTESTATION, key, Map.of(), word(),
                        _ -> new SaveStep.Edits(List.of(), Map.of(), Map.of(file(key), file(other))));
                var none = StoreReferences.target(key);

                assertAll(
                        () -> assertEquals(refused, edit),
                        () -> assertEquals(refused, deletion),
                        () -> assertEquals(refused, binary),
                        () -> assertEquals(SaveResult.NotSaved.of(refused), step),
                        () -> assertEquals(SaveResult.NotSaved.of(refused), move),
                        () -> assertNull(remote.repository().exactRef(none)));
            }
        }

        @Test
        @DisplayName("GDR-STORE-29: removing the last file keeps an empty branch, which takes the next file")
        void emptiedBranchTakesTheNextFile(@Remote LocalRemote remote) throws Exception {
            var collection = perKey();
            var readable = readable();
            var removed = key(collection, readable);
            var next = key(collection, readable);
            var caller = persons.caller(readable());

            try (var writer = open(remote)) {
                value(writer.draft(caller, removed, put(removed, content()), word()));
                save(writer, caller, removed);
                value(writer.draft(caller, removed, List.of(new GitTreeEdit.Delete(file(removed))), word()));
                save(writer, caller, removed);
                var emptied = paths(remote.repository(), StoreReferences.target(removed));
                value(writer.draft(caller, next, put(next, content()), word()));
                save(writer, caller, next);

                assertAll(
                        () -> assertEquals(Set.of(), emptied),
                        () -> assertEquals(Set.of(file(next)),
                                paths(remote.repository(), StoreReferences.target(next))));
            }
        }

        @Test
        @DisplayName("GDR-STORE-29: a file kept per key has no versions")
        void hasNoVersions(@Remote LocalRemote remote) {
            var key = key(perKey(), readable());
            var caller = persons.caller(readable());

            try (var writer = open(remote)) {
                value(writer.draft(caller, key, put(key, content()), word()));
                save(writer, caller, key);

                var refused = writer.finalizeVersion(caller, ATTESTATION, key);

                assertAll(
                        () -> assertEquals(StoreOutcome.MALFORMED, refused.outcome()),
                        () -> assertEquals("key: content without versions", refused.detail()));
            }
        }
    }

    @Nested
    @DisplayName("Index")
    class Index {

        /** Records the calls and returns the one content of a file. */
        private static final class Recorder implements IndexContributor<String> {

            private final List<DocumentKey> calls = Collections.synchronizedList(new ArrayList<>());

            @Override
            public String contribute(Document document) {
                calls.add(document.key());
                return new String(document.files().values().iterator().next(), StandardCharsets.UTF_8);
            }
        }

        @Test
        @DisplayName("GDR-STORE-29: the index holds the files of a branch under its own key, and none of main")
        void indexesEachBranch(@Remote LocalRemote remote) throws Exception {
            var collection = perKey();
            var readable = readable();
            var own = key(collection, readable);
            var foreign = key(collection, readable());
            var other = key(collection, readable());
            var onMain = key(collection, readable);
            var text = content();
            var otherText = content();
            var branch = value(StoreReferences.target(collection, readable));
            commit(remote.repository(), StoreReferences.MAIN, Map.of(file(onMain), content()));
            commit(remote.repository(), branch, Map.of(file(own), text, file(foreign), content()));
            commit(remote.repository(), StoreReferences.target(other), Map.of(file(other), otherText));
            var recorder = new Recorder();
            var caller = persons.caller(readable());
            var added = key(collection, readable);
            var addedText = content();

            try (var writer = open(remote); var index = value(StoreIndex.open(writer, Map.of(collection, recorder)))) {
                var opened = index.entries(branch, collection);
                recorder.calls.clear();
                value(writer.draft(caller, added, put(added, addedText), word()));
                save(writer, caller, added);

                assertAll(
                        () -> assertEquals(Map.of(own, text), opened, "without the file of another key"),
                        () -> assertEquals(Map.of(other, otherText),
                                index.entries(StoreReferences.target(other), collection)),
                        () -> assertEquals(Map.of(), index.entries(StoreReferences.MAIN, collection)),
                        () -> assertEquals(List.of(added), List.copyOf(recorder.calls), "only the new file is read"),
                        () -> assertEquals(Map.of(own, text, added, addedText), index.entries(branch, collection)),
                        () -> assertFalse(index.isStale()));
            }
        }

        @Test
        @DisplayName("GDR-STORE-29: an unreadable branch is logged by its class, never by its readable key")
        void unreadableBranchIsLoggedByClass(@Remote LocalRemote remote) throws Exception {
            var collection = perKey();
            var readable = readable();
            var key = key(collection, readable);
            var content = content();

            try (var writer = open(remote)) {
                commit(writer.repository(), StoreReferences.target(key), Map.of(file(key), content));
                deleteBlob(writer.repository(), content);
                try (var index = value(StoreIndex.open(writer, Map.of(collection, new Recorder())))) {
                    assertAll(
                            () -> assertTrue(index.isStale(), "the branch is not read"),
                            () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN, "for a key branch"),
                            () -> LogAsserts.assertNoLogMessagePresent(TestLogLevel.WARN, readable));
                }
            }
        }
    }
}
