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
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.Period;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;


import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.core.JGitRepositoryOperations;
import de.cuioss.git.document.core.RemotePolicy;
import de.cuioss.git.document.store.DocumentCollection.Kind;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.eclipse.jgit.lib.CommitBuilder;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.RefUpdate;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.lib.TreeFormatter;
import org.eclipse.jgit.storage.file.FileRepositoryBuilder;
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The write entry points of {@link StoreWriter} take the {@link Caller} and resolve the author through the active
 * {@link PersonDirectory} (GDR-STORE-19): no public {@code draft}, {@code save} or {@code finalizeVersion} takes an
 * {@link Author} or a pseudonym, {@link Author} is not public, and a non-success of the directory is passed on by every
 * write with no reference of the clone or the remote moved.
 * <p>
 * Names, ids, pseudonyms, paths, contents and details are generated; the method names are the specified API.
 */
@EnableGeneratorController
@DisplayName("StoreWriter write signatures (GDR-STORE-19)")
class StoreWriterSignatureTest {

    /** The names of the write entry points the API specifies; {@link #writes()} does not read this set. */
    private static final Set<String> SPECIFIED_WRITES = Set.of("draft", "save", "finalizeVersion");

    @TempDir
    Path temp;

    private final TestPersonDirectory persons = new TestPersonDirectory();

    private static String word() {
        return Generators.strings("abcdefghijklmnopqrstuvwxyz", 6, 16).next();
    }

    private static String pseudonym() {
        return Generators.strings("abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789-", 8, 24).next();
    }

    private static <V> V value(StoreResult<V> result) {
        assertTrue(result.isOk(), () -> "accepted: " + result.detail());
        return Objects.requireNonNull(result.value(), "a success carries its value");
    }

    /**
     * The public write entry points of the writer, found by their signature, not by name: a public method that takes a
     * {@link DocumentKey} writes a document of the store and so resolves its author, whatever it is called. The
     * writer has no keyed read of its own: the open of a file of a document is a method of {@link Binaries}. A write
     * added later is found, and checked by the signature tests, without this class changing.
     */
    private static List<Method> writes() {
        return Arrays.stream(StoreWriter.class.getMethods())
                .filter(method -> Arrays.asList(method.getParameterTypes()).contains(DocumentKey.class))
                .toList();
    }

    /**
     * The public methods {@link Binaries}, the binary content of a writer (GDR-STORE-27), declares itself, without
     * those of {@link Object}; the reflected set is asserted not empty where it is used.
     */
    private static List<Method> binaryMethods() {
        return Arrays.stream(Binaries.class.getMethods())
                .filter(method -> method.getDeclaringClass() == Binaries.class)
                .toList();
    }

    /**
     * The one property that tells a write of {@link Binaries} from its other methods: a write takes binaries by path,
     * a {@link Map}, and puts them into a document, so it resolves its author like a draft. The other methods, the
     * uploads and the open of a file, take no {@link Map} and name no author.
     */
    private static boolean takesBinariesByPath(Method method) {
        return Arrays.asList(method.getParameterTypes()).contains(Map.class);
    }

    /** The writes of {@link Binaries}, derived by {@link #takesBinariesByPath}. */
    private static List<Method> binaryWrites() {
        return binaryMethods().stream().filter(StoreWriterSignatureTest::takesBinariesByPath).toList();
    }

    /** The methods of {@link Binaries} that write no document, derived by {@link #takesBinariesByPath}. */
    private static List<Method> binaryUnauthored() {
        return binaryMethods().stream().filter(method -> !takesBinariesByPath(method)).toList();
    }

    /** Whether two methods have the same name and the same parameter types. */
    private static boolean sameSignature(Method one, Method other) {
        return one.getName().equals(other.getName())
                && Arrays.equals(one.getParameterTypes(), other.getParameterTypes());
    }

    @Nested
    @DisplayName("Signatures")
    class Signatures {

        @Test
        @DisplayName("GDR-STORE-19: every write entry point is present and public")
        void everyWriteIsPresent() {
            var found = writes().stream().map(Method::getName).collect(Collectors.toSet());

            assertTrue(found.containsAll(SPECIFIED_WRITES), () -> "draft, save and finalizeVersion are public "
                    + "methods of the writer that take a document key, found: " + found);
        }

        @Test
        @DisplayName("GDR-STORE-19: no write takes an Author, and every write takes the Caller first")
        void everyWriteTakesTheCallerFirst() {
            var writes = writes();
            assertAll(writes.stream().map(method -> () -> assertAll(method.toString(),
                    () -> assertEquals(Caller.class, method.getParameterTypes()[0], "the caller comes first"),
                    () -> assertFalse(Arrays.asList(method.getParameterTypes()).contains(Author.class),
                            "no parameter is an Author"),
                    () -> assertNotEquals(String.class, method.getParameterTypes()[0],
                            "no pseudonym comes first"))));
        }

        @Test
        @DisplayName("GDR-STORE-27: the writer reaches its binary content through binaries(), which names no author")
        void binaryContentIsASubFacade() throws Exception {
            Method accessor = StoreWriter.class.getMethod("binaries");
            var writerMethods = Arrays.asList(StoreWriter.class.getMethods());
            var binaryMethods = binaryMethods();
            var unauthored = binaryUnauthored();

            // the derivation below must not pass on an empty reflection
            assertFalse(binaryMethods.isEmpty(), "Binaries declares public methods");
            assertFalse(unauthored.isEmpty(), "Binaries declares methods that write no document");
            assertAll(
                    () -> assertEquals(Binaries.class, accessor.getReturnType(), "binaries() returns Binaries"),
                    () -> assertEquals(0, accessor.getParameterCount(), "binaries() takes nothing"),
                    () -> assertTrue(Modifier.isPublic(Binaries.class.getModifiers()), "Binaries is public"),
                    () -> assertTrue(Modifier.isFinal(Binaries.class.getModifiers()), "Binaries is final"),
                    () -> assertEquals(0, Binaries.class.getConstructors().length,
                            "Binaries has no public constructor"),
                    () -> assertAll(binaryMethods.stream().map(binary -> () -> assertFalse(
                            writerMethods.stream().anyMatch(method -> sameSignature(method, binary)),
                            () -> "the writer has no " + binary + " of its own"))),
                    () -> assertAll(unauthored.stream().map(method -> () -> assertAll(method.toString(),
                            () -> assertFalse(Arrays.asList(method.getParameterTypes()).contains(Caller.class),
                                    "names no caller"),
                            () -> assertFalse(Arrays.asList(method.getParameterTypes()).contains(Author.class),
                                    "names no author")))));
        }

        @Test
        @DisplayName("GDR-STORE-19: a draft with binaries takes the Caller first and no Author")
        void binaryDraftsTakeTheCallerFirst() {
            var drafts = binaryWrites();

            // the derivation must not pass on an empty group
            assertFalse(drafts.isEmpty(), "Binaries declares writes that take binaries by path");
            assertAll(drafts.stream().map(method -> () -> assertAll(method.toString(),
                    () -> assertEquals(Caller.class, method.getParameterTypes()[0], "the caller comes first"),
                    () -> assertFalse(Arrays.asList(method.getParameterTypes()).contains(Author.class),
                            "no parameter is an Author"))));
        }

        @Test
        @DisplayName("GDR-STORE-19: Author is not public")
        void authorIsNotPublic() {
            assertFalse(Modifier.isPublic(Author.class.getModifiers()), "the resolved author is package-private");
        }

        @Test
        @DisplayName("GDR-STORE-19: Caller renders none of its components")
        void callerRendersNothing() {
            var caller = new Caller(word(), word(), word() + "@" + word() + ".example");

            var rendered = caller.toString();

            assertAll(
                    () -> assertFalse(rendered.contains(caller.authority()), "no authority"),
                    () -> assertFalse(rendered.contains(caller.subject()), "no subject"),
                    () -> assertFalse(rendered.contains(Objects.requireNonNull(caller.email())), "no address"));
        }
    }

    @Nested
    @DisplayName("A non-success of the directory")
    class DirectoryFailure {

        private StoreConfiguration configuration() {
            Map<String, Object> tree = new LinkedHashMap<>();
            tree.put("save", Map.of("max-attempts", Generators.integers(1, 10).next()));
            tree.put("drafts", Map.of("expiry", Period.ofDays(Generators.integers(1, 90).next()).toString()));
            tree.put("fetch", Map.of("interval", Duration.ofMinutes(Generators.integers(1, 60).next()).toString()));
            tree.put("signing", Map.of("key", word()));
            return value(StoreConfiguration.from(tree, RemotePolicy.localOnly()));
        }

        private StoreWriter open(LocalRemote remote, Path gitDir) {
            var storeRepository = new StoreRepository(word(), remote.uri().toString(), word(), null);
            var user = new TechnicalUser(word(), null, new UsernamePasswordCredentialsProvider(word(), word()));
            return value(StoreWriter.open(storeRepository, gitDir, user, configuration(), List.of(),
                    new StoreProviders(TestKeys.ed25519().source(), persons, null),
                    new JGitRepositoryOperations(RemotePolicy.localOnly()),
                    Clock.fixed(Instant.ofEpochSecond(Generators.integers(1_000_000_000, 2_000_000_000).next()),
                            ZoneOffset.UTC)));
        }

        private static void commitMain(Repository repository) throws IOException {
            try (ObjectInserter inserter = repository.newObjectInserter()) {
                var tree = new TreeFormatter();
                tree.append(word(), FileMode.REGULAR_FILE,
                        inserter.insert(Constants.OBJ_BLOB, word().getBytes(StandardCharsets.UTF_8)));
                var commit = new CommitBuilder();
                var ident = new PersonIdent(pseudonym(), "");
                commit.setTreeId(inserter.insert(tree));
                commit.setAuthor(ident);
                commit.setCommitter(ident);
                commit.setMessage(word());
                var id = inserter.insert(commit);
                inserter.flush();
                RefUpdate update = repository.updateRef(StoreReferences.MAIN);
                update.setNewObjectId(id);
                assertEquals(RefUpdate.Result.NEW, update.update(), "the fixture main is written");
            }
        }

        /** Every reference of a repository with the object it points at. */
        private static Map<String, String> references(Repository repository) throws IOException {
            Map<String, String> references = new TreeMap<>();
            for (Ref ref : repository.getRefDatabase().getRefs()) {
                references.put(ref.getName(), String.valueOf(ref.getObjectId()));
            }
            return references;
        }

        private static Map<String, String> cloneReferences(Path gitDir) throws IOException {
            try (Repository clone = new FileRepositoryBuilder().setGitDir(gitDir.toFile()).setMustExist(true)
                         .build()) {
                return references(clone);
            }
        }

        private static StoreResult<String> failure() {
            return StoreResult.of(Generators.fixedValues(StoreOutcome.REFUSED, StoreOutcome.UNAVAILABLE).next(),
                    word());
        }

        @Test
        @DisplayName("GDR-STORE-19: a draft passes the non-success on and writes no draft")
        void draftPassesOn(@Remote LocalRemote remote) throws Exception {
            commitMain(remote.repository());
            var gitDir = temp.resolve(word() + ".git");
            var failure = failure();
            var key = value(DocumentKey.of(value(DocumentCollection.of("c" + word(), Kind.MAIN)), word()));

            try (var writer = open(remote, gitDir)) {
                var caller = persons.caller(pseudonym());
                persons.failWith(failure);
                var cloneBefore = cloneReferences(gitDir);
                var remoteBefore = references(remote.repository());

                var result = writer.draft(caller, key, List.of(new GitTreeEdit.Put(word(), new byte[]{1})), word());

                assertAll(
                        () -> assertEquals(failure, result, "the non-success of the directory"),
                        () -> assertEquals(1, persons.lookups(), "the directory is asked once"),
                        () -> assertEquals(cloneBefore, cloneReferences(gitDir), "no reference of the clone moved"),
                        () -> assertEquals(remoteBefore, references(remote.repository()),
                                "no reference of the remote moved"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-19: both save forms pass the non-success on, the draft and the remote unchanged")
        void savePassesOn(@Remote LocalRemote remote) throws Exception {
            commitMain(remote.repository());
            var gitDir = temp.resolve(word() + ".git");
            var failure = failure();
            var key = value(DocumentKey.of(value(DocumentCollection.of("c" + word(), Kind.PER_DOCUMENT)), Ulid.next()));

            try (var writer = open(remote, gitDir)) {
                var caller = persons.caller(pseudonym());
                value(writer.draft(caller, key, List.of(new GitTreeEdit.Put(word(), new byte[]{1})), word()));
                persons.failWith(failure);
                var cloneBefore = cloneReferences(gitDir);
                var remoteBefore = references(remote.repository());
                var expected = new SaveResult.NotSaved(failure.outcome(), Objects.requireNonNull(failure.detail()));

                var plain = writer.save(caller, Attestation.empty(), key, Map.of(), word());
                var stepped = writer.save(caller, Attestation.empty(), key, Map.of(), word(),
                        attempt -> new SaveStep.Edits(List.of()));

                assertAll(
                        () -> assertEquals(expected, plain, "the plain save is the non-success"),
                        () -> assertEquals(expected, stepped, "the save with a step is the non-success"),
                        () -> assertEquals(3, persons.lookups(), "the directory is asked on every write"),
                        () -> assertEquals(cloneBefore, cloneReferences(gitDir), "no reference of the clone moved"),
                        () -> assertEquals(remoteBefore, references(remote.repository()), "nothing is pushed"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-19: both finalize forms pass the non-success on, nothing written or pushed")
        void finalizePassesOn(@Remote LocalRemote remote) throws Exception {
            commitMain(remote.repository());
            var gitDir = temp.resolve(word() + ".git");
            var failure = failure();
            var key = value(DocumentKey.of(value(DocumentCollection.of("c" + word(), Kind.PER_DOCUMENT)), Ulid.next()));

            try (var writer = open(remote, gitDir)) {
                var caller = persons.caller(pseudonym());
                var draftId = value(writer.draft(caller, key, List.of(new GitTreeEdit.Put(word(), new byte[]{1})),
                        word()));
                persons.failWith(failure);
                var cloneBefore = cloneReferences(gitDir);
                var remoteBefore = references(remote.repository());
                var expected = new StoreResult<Version>(failure.outcome(), null, failure.detail());

                var unpinned = writer.finalizeVersion(caller, Attestation.empty(), key);
                var pinned = writer.finalizeVersion(caller, Attestation.empty(), key, draftId);

                assertAll(
                        () -> assertEquals(expected, unpinned, "the unpinned finalize is the non-success"),
                        () -> assertEquals(expected, pinned, "the pinned finalize is the non-success"),
                        () -> assertEquals(3, persons.lookups(), "the directory is asked on every write"),
                        () -> assertEquals(cloneBefore, cloneReferences(gitDir), "no reference of the clone moved"),
                        () -> assertEquals(remoteBefore, references(remote.repository()), "nothing is pushed"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-19: the pseudonym of a caller is the directory's answer, its non-success passed on")
        void pseudonymIsTheDirectorysAnswer(@Remote LocalRemote remote) throws Exception {
            commitMain(remote.repository());
            var pseudonym = pseudonym();
            var failure = failure();

            try (var writer = open(remote, temp.resolve(word() + ".git"))) {
                var caller = persons.caller(pseudonym);
                var resolved = writer.pseudonym(caller);
                var unknown = writer.pseudonym(Caller.of(word(), word()));
                persons.failWith(failure);
                var failed = writer.pseudonym(caller);

                assertAll(
                        () -> assertEquals(StoreResult.ok(pseudonym), resolved, "the registered pseudonym"),
                        () -> assertEquals(StoreResult.of(StoreOutcome.UNAVAILABLE, TestPersonDirectory.UNKNOWN_PAIR),
                                unknown, "an unknown pair is the directory's non-success"),
                        () -> assertEquals(failure, failed, "the scripted non-success"));
            }
        }
    }
}
