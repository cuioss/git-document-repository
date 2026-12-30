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

import static java.nio.charset.StandardCharsets.US_ASCII;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Function;


import de.cuioss.git.document.core.JGitRepositoryOperations;
import de.cuioss.git.document.core.RemotePolicy;
import de.cuioss.git.document.store.Attestation;
import de.cuioss.git.document.store.Caller;
import de.cuioss.git.document.store.Membership;
import de.cuioss.git.document.store.PersonDirectory;
import de.cuioss.git.document.store.PersonEntry;
import de.cuioss.git.document.store.PersonQuery;
import de.cuioss.git.document.store.SigningKeySource;
import de.cuioss.git.document.store.StoreConfiguration;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreProviders;
import de.cuioss.git.document.store.StoreRepository;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.StoreWriter;
import de.cuioss.git.document.store.TechnicalUser;
import de.cuioss.git.document.store.Trailer;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.test.generator.Generators;
import org.easymock.EasyMock;
import org.eclipse.jgit.dircache.DirCache;
import org.eclipse.jgit.dircache.DirCacheBuilder;
import org.eclipse.jgit.dircache.DirCacheEntry;
import org.eclipse.jgit.lib.CommitBuilder;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.RefUpdate;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider;
import org.eclipse.jgit.treewalk.TreeWalk;
import org.jspecify.annotations.Nullable;

/**
 * Test helper of {@code git-directory}, not a test class: the shared configuration map of the store and the directory,
 * a commit of given files onto {@code main} of a {@code git-testing} local remote, and a {@link StoreWriter} opened over
 * that remote with a test signing key source and the providers {@link StoreProviders#select} chose, together with the
 * JGit repository of the writer's bare clone, the writer of the persons' repository with its collection declared, an
 * attestation, and the reading of the tip of {@code main}. The test doubles of {@code git-store} are not published, so the signing
 * key source and the person directory that knows nobody are repeated here.
 */
final class DirectoryFixtures {

    /** The id of the test signing key source, the value of {@code signing.key-source}. */
    static final String SIGNING_ID = "test-keys";

    /** The id of the test person directory that knows nobody. */
    static final String EMPTY_DIRECTORY_ID = "test-directory";

    /**
     * The catalog {@code communication-type} of the tests of the contacts, at {@link CatalogSnapshot#COMMUNICATION_TYPES}:
     * e-mail, phone, and the retired fax. It is a literal, being the contract the contacts are checked against.
     */
    static final String COMMUNICATION_TYPES = """
            entries:
            - id: email
              name: E-mail
              pattern: '[^@\\s]+@[^@\\s]+'
            - id: phone
              name: Phone
              pattern: '\\+?[0-9 ]+'
            - id: fax
              name: Fax
              pattern: '\\+?[0-9 ]+'
              retired: true
            """;

    /** How long {@link #awaitBriefly} gives a read of a small tip before it counts as blocked. */
    static final long BRIEF_WAIT_MILLIS = 2_000;

    /** The SSH key type of Ed25519 (RFC 8709, 4). */
    private static final String KEY_TYPE = "ssh-ed25519";

    /** The length of a raw Ed25519 public key. */
    private static final int KEY_LENGTH = 32;

    private DirectoryFixtures() {
        // static helpers only
    }

    /** A generated word of lower-case letters, fit for an alias, a name or an id. */
    static String word() {
        return Generators.strings("abcdefghijklmnopqrstuvwxyz", 12, 20).next();
    }

    /**
     * An administrator whose bound entry a test commits onto {@code main} with its other files, so the pair authors its
     * writes from the first read on: the directory resolves no pair without an entry, and seeding the entry adds no
     * commit of its own and assigns no initials, so tips and expected initials of the test stay as without it.
     *
     * @param authority the authority of the pair
     * @param subject   the subject of the pair, a generated word
     * @param pseudonym the pseudonym of the entry
     * @param name      the name of the entry, a generated word
     */
    record SeededAdministrator(String authority, String subject, String pseudonym, String name) {

        /** The confirmation date of the entry, within the period of every test's fixed today. */
        static final String CONFIRMED = "2026-11-18";

        /**
         * A new administrator of the authority with a generated subject, pseudonym and name.
         *
         * @param authority the authority of the pair
         * @return the administrator
         */
        static SeededAdministrator of(String authority) {
            return new SeededAdministrator(authority, word(), new Pseudonyms().next(), word());
        }

        /** The caller of the pair. */
        Caller caller() {
            return Caller.of(authority, subject);
        }

        /** The path of the entry file. */
        String path() {
            return PersonIndex.PERSONS + pseudonym + ".yaml";
        }

        /** The content of the bound entry, without memberships, contacts, initials or image. */
        String content() {
            return "subject-hash: " + value(SubjectHash.of(authority, subject)) + "\nconfirmed: " + CONFIRMED
                    + "\nname: " + name + "\nmemberships: []\nsince: 2026-11-17\n";
        }

        /**
         * The files of a test with the entry of the administrator added.
         *
         * @param files the files of the test
         * @return a new sorted map holding them and the entry
         */
        Map<String, String> with(Map<String, String> files) {
            Map<String, String> all = new TreeMap<>(files);
            all.put(path(), content());
            return all;
        }
    }

    /**
     * A member with a pseudonym, a name and memberships and no contacts, initials or image, as an entry written without
     * them reads.
     */
    static PersonEntry.Member member(String pseudonym, String name, Set<Membership> memberships) {
        return new PersonEntry.Member(pseudonym, name, memberships, List.of(), null, null);
    }

    /**
     * The pseudonyms holding a role in a team, as one {@code find} answers them: the membership is the criterion.
     *
     * @param persons the directory
     * @param team    the team, as the entries record it
     * @param role    the role, as the entries record it
     * @return the pseudonyms of the matches in the order of the search, or its non-success
     */
    static StoreResult<List<String>> holdersOf(PersonDirectory persons, String team, String role) {
        return pseudonyms(persons.find(PersonQuery.anyMembership(Set.of(new Membership(team, role)))));
    }

    /**
     * The binding candidates of a first login, as one {@code find} answers them: the unbound entries holding at
     * least one of the memberships.
     *
     * @param persons     the directory
     * @param memberships the memberships the user entered
     * @return the matches, or the non-success of the search
     */
    static StoreResult<List<PersonEntry.Member>> unboundHolding(PersonDirectory persons,
            Set<Membership> memberships) {
        return persons.find(PersonQuery.anyMembership(memberships).withBinding(PersonQuery.Binding.UNBOUND));
    }

    /**
     * The pseudonyms of the bound entries due for their periodic confirmation, as one {@code find} answers them: the
     * criterion is the date {@link GitPersonDirectory#confirmationDueBefore()} computes from the configured interval;
     * without an interval, or with a date before the earliest one, no entry is due.
     *
     * @param persons the directory
     * @return the pseudonyms of the entries due, or the non-success of the search
     */
    static StoreResult<List<String>> dueForConfirmation(GitPersonDirectory persons) {
        Optional<LocalDate> dueBefore = persons.confirmationDueBefore();
        if (dueBefore.isEmpty()) {
            return StoreResult.ok(List.of());
        }
        return pseudonyms(persons.find(PersonQuery.confirmedBefore(dueBefore.get())));
    }

    /**
     * The pseudonyms of the matches of a search.
     *
     * @param found the result of a {@code find}
     * @return the pseudonyms in the order of the matches, or the non-success as it is
     */
    static StoreResult<List<String>> pseudonyms(StoreResult<List<PersonEntry.Member>> found) {
        if (!found.isOk()) {
            return new StoreResult<>(found.outcome(), null, found.detail());
        }
        return StoreResult.ok(Objects.requireNonNull(found.value()).stream().map(PersonEntry.Member::pseudonym)
                .toList());
    }

    /**
     * A generated e-mail contact, matching the pattern of {@code email} in {@link #COMMUNICATION_TYPES}.
     *
     * @param preferred whether the contact is the preferred one of its type
     * @return the contact
     */
    static PersonEntry.Contact email(boolean preferred) {
        return new PersonEntry.Contact("email", word() + "@" + word() + ".example", preferred);
    }

    /**
     * A generated phone contact, matching the pattern of {@code phone} in {@link #COMMUNICATION_TYPES}.
     *
     * @return the contact, not preferred
     */
    static PersonEntry.Contact phone() {
        return new PersonEntry.Contact("phone", "+49 30 " + Generators.integers(1_000_000, 9_999_999).next(), false);
    }

    /** The value of a success of the store, failing the test with the outcome and the detail otherwise. */
    static <V> V value(StoreResult<V> result) {
        assertTrue(result.isOk(), () -> "accepted: " + result.outcome() + " " + result.detail());
        return Objects.requireNonNull(result.value(), "a success carries its value");
    }

    /** The value of a success of {@code git-directory}, failing the test with the outcome and the detail otherwise. */
    static <V> V value(DirectoryResult<V> result) {
        assertTrue(result.isOk(), () -> "accepted: " + result.outcome() + " " + result.detail());
        return Objects.requireNonNull(result.value(), "a success carries its value");
    }

    /**
     * The shared configuration map: the keys the store needs, and the section {@code directory} with
     * {@code persons.provider} added.
     *
     * @param directory       the section {@code directory} without {@code persons.provider}
     * @param personsProvider the id of the person directory the store selects
     * @return the configuration map
     */
    static Map<String, Object> tree(Map<String, ?> directory, String personsProvider) {
        Map<String, Object> section = new LinkedHashMap<>(directory);
        Map<String, Object> persons = new LinkedHashMap<>();
        if (section.get("persons") instanceof Map<?, ?> given) {
            given.forEach((key, value) -> persons.put((String) key, value));
        }
        persons.put("provider", personsProvider);
        section.put("persons", persons);
        Map<String, Object> tree = new LinkedHashMap<>();
        tree.put("save", Map.of("max-attempts", 3));
        tree.put("drafts", Map.of("expiry", "P30D"));
        tree.put("fetch", Map.of("interval", "PT10M"));
        tree.put("signing", Map.of("key-source", SIGNING_ID, "key", word()));
        tree.put("directory", section);
        return tree;
    }

    /**
     * The section {@code directory} with the directory's repository only.
     *
     * @param alias the alias of the directory's repository
     * @return the section
     */
    static Map<String, Object> directory(String alias) {
        Map<String, Object> section = new LinkedHashMap<>();
        section.put("repository", alias);
        return section;
    }

    /**
     * Writes a commit holding exactly the files onto {@code main} of a repository, its parent the current tip of
     * {@code main}, if any.
     *
     * @param repository the repository, the bare repository of a local remote
     * @param files      the content of every file by its repository-relative path, nested paths included
     * @return the id of the commit
     */
    static ObjectId commitOnMain(Repository repository, Map<String, String> files) throws IOException {
        Map<String, byte[]> content = new TreeMap<>();
        files.forEach((path, text) -> content.put(path, text.getBytes(UTF_8)));
        return commitBytesOnMain(repository, content);
    }

    /**
     * Writes a commit holding exactly the files, given as bytes and all regular files, onto {@code main} of a
     * repository.
     *
     * @param repository the repository
     * @param files      the content of every file by its repository-relative path
     * @return the id of the commit
     */
    static ObjectId commitBytesOnMain(Repository repository, Map<String, byte[]> files) throws IOException {
        return commitBytesOnMain(repository, files, Set.of());
    }

    /**
     * Writes a commit holding exactly the files onto {@code main} of a repository, those at the given paths as symbolic
     * links whose target is their content, every other one as a regular file.
     *
     * @param repository the repository
     * @param files      the content of every file by its repository-relative path
     * @param symlinks   the paths among {@code files} written as symbolic links
     * @return the id of the commit
     */
    static ObjectId commitOnMain(Repository repository, Map<String, String> files, Set<String> symlinks)
            throws IOException {
        Map<String, byte[]> content = new TreeMap<>();
        files.forEach((path, text) -> content.put(path, text.getBytes(UTF_8)));
        return commitBytesOnMain(repository, content, symlinks);
    }

    /**
     * Writes a commit holding exactly the files, given as bytes, onto {@code main} of a repository, those at the given
     * paths as symbolic links whose target is their content, every other one as a regular file.
     *
     * @param repository the repository
     * @param files      the content of every file by its repository-relative path
     * @param symlinks   the paths among {@code files} written as symbolic links
     * @return the id of the commit
     */
    static ObjectId commitBytesOnMain(Repository repository, Map<String, byte[]> files, Set<String> symlinks)
            throws IOException {
        return commitBytesOnMain(repository, files,
                path -> symlinks.contains(path) ? FileMode.SYMLINK : FileMode.REGULAR_FILE);
    }

    /**
     * Writes a commit holding exactly the files onto {@code main} of a repository, one of them as a submodule, whose
     * commit no repository holds.
     *
     * @param repository the repository
     * @param files      the content of every file by its repository-relative path
     * @param submodule  the path among {@code files} written as a submodule
     * @return the id of the commit
     */
    static ObjectId commitSubmoduleOnMain(Repository repository, Map<String, byte[]> files, String submodule)
            throws IOException {
        return commitBytesOnMain(repository, files,
                path -> path.equals(submodule) ? FileMode.GITLINK : FileMode.REGULAR_FILE);
    }

    /** Writes a commit holding exactly the files, each with the mode of its path, onto {@code main} of a repository. */
    private static ObjectId commitBytesOnMain(Repository repository, Map<String, byte[]> files,
            Function<String, FileMode> modes) throws IOException {
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            DirCache index = DirCache.newInCore();
            DirCacheBuilder builder = index.builder();
            for (Map.Entry<String, byte[]> file : new TreeMap<>(files).entrySet()) {
                var entry = new DirCacheEntry(file.getKey());
                entry.setFileMode(modes.apply(file.getKey()));
                entry.setObjectId(inserter.insert(Constants.OBJ_BLOB, file.getValue()));
                builder.add(entry);
            }
            builder.finish();
            var commit = new CommitBuilder();
            var ident = new PersonIdent(word(), "");
            commit.setTreeId(index.writeTree(inserter));
            @Nullable Ref main = repository.exactRef(MainTip.MAIN);
            if (main != null) {
                commit.setParentId(main.getObjectId());
            }
            commit.setAuthor(ident);
            commit.setCommitter(ident);
            commit.setMessage(word());
            var id = inserter.insert(commit);
            inserter.flush();
            RefUpdate update = repository.updateRef(MainTip.MAIN);
            update.setNewObjectId(id);
            update.setForceUpdate(true);
            var result = update.update();
            assertTrue(result == RefUpdate.Result.NEW || result == RefUpdate.Result.FORCED
                    || result == RefUpdate.Result.FAST_FORWARD, () -> "the fixture reference is written: " + result);
            return id;
        }
    }

    /**
     * Reads every file of the tip of {@code main} of a repository.
     *
     * @param repository the repository, the bare repository of a local remote
     * @return a new sorted map of the content of every file by its repository-relative path
     */
    static Map<String, byte[]> filesOnMain(Repository repository) throws IOException {
        Map<String, byte[]> files = new TreeMap<>();
        try (var walk = new TreeWalk(repository)) {
            walk.addTree(mainCommit(repository).getTree());
            walk.setRecursive(true);
            while (walk.next()) {
                files.put(walk.getPathString(), repository.open(walk.getObjectId(0)).getBytes());
            }
        }
        return files;
    }

    /**
     * A hook that moves {@code main} of a repository by one commit holding every file of its tip as an edit changes
     * them, and records that commit: run from {@link #hookedSigning(AtomicReference)}, it changes {@code main} between
     * the check a write makes before its save and the next attempt of that save, so the step of that attempt reads the
     * changed tip.
     *
     * @param repository the repository, the bare repository of a local remote
     * @param edit       the change of the files of the tip, which it may add to, replace or remove
     * @param written    receives the id of the commit the hook writes
     * @return the hook
     */
    static Runnable changingMain(Repository repository, Consumer<Map<String, byte[]>> edit,
            AtomicReference<ObjectId> written) {
        return () -> {
            try {
                Map<String, byte[]> files = filesOnMain(repository);
                edit.accept(files);
                written.set(commitBytesOnMain(repository, files));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        };
    }

    /**
     * The content of an entry file without its binding: the lines of the keys {@code subject-hash} and
     * {@code confirmed} removed, every other line kept, as an entry of a prefilled person reads.
     *
     * @param entry the content of a bound entry file
     * @return the content of the unbound entry
     */
    static byte[] unbound(byte[] entry) {
        return withoutKeys(entry, PersonIndex.SUBJECT_HASH, PersonIndex.CONFIRMED);
    }

    /**
     * Moves {@code main} of a repository by one commit whose entry files of the pseudonyms hold no line of the key
     * {@code initials}, every other file and line kept, as entries written by hand without initials read.
     *
     * @param repository the repository, the bare repository of a local remote
     * @param pseudonyms the pseudonyms whose entry files lose their initials
     */
    static void withoutInitialsOnMain(Repository repository, String... pseudonyms) {
        changingMain(repository, files -> {
            for (String pseudonym : pseudonyms) {
                files.computeIfPresent(PersonSave.path(pseudonym),
                        (path, entry) -> withoutKeys(entry, PersonIndex.INITIALS));
            }
        }, new AtomicReference<>()).run();
    }

    /** The content of an entry file without the lines of the given keys, every other line kept. */
    private static byte[] withoutKeys(byte[] entry, String... keys) {
        return new String(entry, UTF_8).lines()
                .filter(line -> Arrays.stream(keys).noneMatch(key -> line.startsWith(key + ":")))
                .map(line -> line + "\n").reduce("", String::concat).getBytes(UTF_8);
    }

    /**
     * Writes a commit onto {@code main} of a repository whose one file names a blob the repository does not hold, so
     * that reading the file fails.
     *
     * @param repository the repository whose {@code main} moves
     * @param path       the repository-relative path of the file whose blob is missing
     */
    static void commitMissingBlobOnMain(Repository repository, String path) throws IOException {
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            DirCache tree = DirCache.newInCore();
            DirCacheBuilder builder = tree.builder();
            var entry = new DirCacheEntry(path);
            entry.setFileMode(FileMode.REGULAR_FILE);
            entry.setObjectId(ObjectId.fromString("0123456789abcdef0123456789abcdef01234567"));
            builder.add(entry);
            builder.finish();
            var commit = new CommitBuilder();
            var ident = new PersonIdent(word(), "");
            commit.setTreeId(tree.writeTree(inserter));
            commit.setParentId(repository.exactRef(MainTip.MAIN).getObjectId());
            commit.setAuthor(ident);
            commit.setCommitter(ident);
            commit.setMessage(word());
            var id = inserter.insert(commit);
            inserter.flush();
            RefUpdate update = repository.updateRef(MainTip.MAIN);
            update.setNewObjectId(id);
            update.setForceUpdate(true);
            var result = update.update();
            assertTrue(result == RefUpdate.Result.FORCED || result == RefUpdate.Result.FAST_FORWARD,
                    () -> "the unreadable tip is written: " + result);
        }
    }

    /**
     * Moves {@code main} of a repository back to an earlier commit, a rewind no commit is added by.
     *
     * @param repository the repository, the bare repository of a local remote
     * @param commit     the earlier commit {@code main} is set to
     */
    static void rewindMain(Repository repository, ObjectId commit) throws IOException {
        RefUpdate update = repository.updateRef(MainTip.MAIN);
        update.setNewObjectId(commit);
        update.setForceUpdate(true);
        var result = update.update();
        assertSame(RefUpdate.Result.FORCED, result, () -> "main is rewound: " + result);
    }

    /**
     * Waits a short while for a task, {@value #BRIEF_WAIT_MILLIS} milliseconds, as long as a read of a small tip takes;
     * a task that is still blocked then goes on waiting for the caller, which is the case a test of a pending read pins.
     *
     * @param task the task, a read on another thread
     */
    static void awaitBriefly(Future<?> task) {
        try {
            task.get(BRIEF_WAIT_MILLIS, TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            // the task waits for the read that is pending
        } catch (ExecutionException e) {
            throw new IllegalStateException(e.getCause());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    /**
     * Deletes {@code main} of a repository.
     *
     * @param repository the repository, the bare repository of a local remote
     */
    static void deleteMain(Repository repository) throws IOException {
        RefUpdate update = repository.updateRef(MainTip.MAIN);
        update.setForceUpdate(true);
        var result = update.delete();
        assertSame(RefUpdate.Result.FORCED, result, () -> "main is deleted: " + result);
    }

    /**
     * The opened writer of a repository and the JGit repository of its bare clone, the very instance
     * {@link StoreWriter#repository()} returns, which the writer owns and closes.
     *
     * @param writer     the writer
     * @param repository the repository of the writer's bare clone
     */
    record Opened(StoreWriter writer, Repository repository) implements AutoCloseable {

        @Override
        public void close() {
            writer.close();
        }
    }

    /**
     * Opens a writer over a local remote under an alias, with the providers selected among the test signing key source
     * and the given person directories.
     *
     * @param remote      the local remote
     * @param alias       the alias of the repository
     * @param tree        the shared configuration map
     * @param temp        a temporary directory for the bare clone
     * @param directories the candidate person directories
     * @return the writer and the repository of its clone
     */
    static Opened open(LocalRemote remote, String alias, Map<String, Object> tree, Path temp,
            List<? extends PersonDirectory> directories) {
        StoreConfiguration configuration = value(StoreConfiguration.from(tree, RemotePolicy.localOnly()));
        StoreProviders providers = value(StoreProviders.select(configuration, List.of(signing()), List.of(),
                directories));
        var storeRepository = new StoreRepository(alias, remote.uri().toString(), word(), null);
        var user = new TechnicalUser(word(), null, new UsernamePasswordCredentialsProvider(word(), word()));
        Path gitDir = temp.resolve(alias + "-" + word() + ".git");
        var writer = value(StoreWriter.open(storeRepository, gitDir, user, configuration, List.of(), providers,
                new JGitRepositoryOperations(RemotePolicy.localOnly()), Clock.systemUTC()));
        return new Opened(writer, writer.repository());
    }

    /**
     * Opens the writer of the persons' repository over a local remote: the collection {@value PersonSave#COLLECTION}
     * of kind {@code MAIN} declared, the given person directory the only candidate. A second call over the same remote
     * opens a second clone of it, as a second instance of the application does.
     *
     * @param remote  the local remote
     * @param alias   the alias of the persons' repository
     * @param tree    the shared configuration map, whose {@code directory.persons.provider} is {@code git}
     * @param temp    a temporary directory for the bare clone
     * @param persons the person directory to select
     * @return the writer and the repository of its clone
     */
    static Opened openPersons(LocalRemote remote, String alias, Map<String, Object> tree, Path temp,
            PersonDirectory persons) {
        return openPersons(remote, alias, tree, temp, persons, signing());
    }

    /**
     * Opens the writer of the persons' repository over a local remote as {@link #openPersons(LocalRemote, String, Map,
     * Path, PersonDirectory)} does, signing through the given source, whose id must be {@value #SIGNING_ID}.
     *
     * @param remote  the local remote
     * @param alias   the alias of the persons' repository
     * @param tree    the shared configuration map, whose {@code directory.persons.provider} is {@code git}
     * @param temp    a temporary directory for the bare clone
     * @param persons the person directory to select
     * @param signing the signing key source of the writer
     * @return the writer and the repository of its clone
     */
    static Opened openPersons(LocalRemote remote, String alias, Map<String, Object> tree, Path temp,
            PersonDirectory persons, SigningKeySource signing) {
        return openPersonsAt(remote, alias, tree, temp.resolve(alias + "-" + word() + ".git"), persons, signing);
    }

    /**
     * Opens the writer of the persons' repository over a local remote as {@link #openPersons(LocalRemote, String, Map,
     * Path, PersonDirectory, SigningKeySource)} does, with the bare clone at the given directory: a second call with
     * the same directory opens the clone again, or a second writer over it while the first is open.
     *
     * @param remote  the local remote
     * @param alias   the alias of the persons' repository
     * @param tree    the shared configuration map, whose {@code directory.persons.provider} is {@code git}
     * @param gitDir  the directory of the bare clone
     * @param persons the person directory to select
     * @param signing the signing key source of the writer
     * @return the writer and the repository of its clone
     */
    static Opened openPersonsAt(LocalRemote remote, String alias, Map<String, Object> tree, Path gitDir,
            PersonDirectory persons, SigningKeySource signing) {
        StoreConfiguration configuration = value(StoreConfiguration.from(tree, RemotePolicy.localOnly()));
        StoreProviders providers = value(StoreProviders.select(configuration, List.of(signing), List.of(),
                List.of(persons)));
        var storeRepository = new StoreRepository(alias, remote.uri().toString(), word(), null);
        var user = new TechnicalUser(word(), null, new UsernamePasswordCredentialsProvider(word(), word()));
        var writer = value(StoreWriter.open(storeRepository, gitDir, user, configuration,
                List.of(PersonSave.PERSONS), providers, new JGitRepositoryOperations(RemotePolicy.localOnly()),
                Clock.systemUTC()));
        return new Opened(writer, writer.repository());
    }

    /**
     * An attestation of one trailer whose key and value are generated words, so that it names no person.
     *
     * @return the attestation
     */
    static Attestation attestation() {
        return value(Attestation.of(new Trailer("Login-" + word(), word())));
    }

    /**
     * Starts the first login of a new pair without an entry, so that the directory holds a pseudonym for it in memory:
     * the unbound state a {@link GitPersonDirectory#create} or a {@link GitPersonDirectory#bind} completes. The pair
     * authors no write of its own, since the directory resolves no pseudonym for a pair without an entry; a test that
     * needs an author of writes takes {@link #boundAdministrator(GitPersonDirectory, String)}.
     *
     * @param persons   the attached directory
     * @param authority the authority of the pair
     * @return the caller of the pair, whose subject is a generated word
     */
    static Caller loggedIn(GitPersonDirectory persons, String authority) {
        var caller = Caller.of(authority, word());
        var login = persons.login(caller.authority(), caller.subject());
        assertEquals(DirectoryOutcome.ENTRY_REQUIRED, login.outcome(),
                () -> "the first login of a pair without an entry: " + login.detail());
        return caller;
    }

    /**
     * Makes an administrator bound to an entry: starts the first login of a new pair and completes it with
     * {@link GitPersonDirectory#create}, without contacts, so that the pair's pseudonym names a bound entry. The create
     * moves {@code main}, so a test that captures the tip captures it after this call.
     *
     * @param persons   the attached directory
     * @param authority the authority of the pair
     * @return the caller of the pair, whose subject is a generated word
     */
    static Caller boundAdministrator(GitPersonDirectory persons, String authority) {
        return boundAdministrator(persons, authority, word());
    }

    /**
     * Makes an administrator bound to an entry of the given name, as {@link #boundAdministrator(GitPersonDirectory,
     * String)} does; a test that expects the initials other entries are assigned names the administrator with
     * {@link #wordStartingOtherThan(String...)}, so the administrator's own initials, which begin with the first letter
     * of its name, never take the expected ones.
     *
     * @param persons   the attached directory
     * @param authority the authority of the pair
     * @param name      the name of the administrator's entry
     * @return the caller of the pair, whose subject is a generated word
     */
    static Caller boundAdministrator(GitPersonDirectory persons, String authority, String name) {
        var caller = loggedIn(persons, authority);
        value(persons.create(caller.authority(), caller.subject(), name, Set.of(new Membership(word(), word())),
                List.of(), attestation()));
        return caller;
    }

    /**
     * A generated word whose first letter is that of none of the given words, so the initials of an entry of that name
     * never equal those assigned to an entry of one of the given names when no other entry holds them.
     *
     * @param others the names to keep apart from, generated words of lower-case letters
     * @return the word
     */
    static String wordStartingOtherThan(String... others) {
        String candidate = word();
        while (startsLikeAny(candidate, others)) {
            candidate = word();
        }
        return candidate;
    }

    private static boolean startsLikeAny(String candidate, String... others) {
        return Arrays.stream(others).anyMatch(other -> other.charAt(0) == candidate.charAt(0));
    }

    /**
     * The catalogs of the repository a writer was opened under, built from a configuration whose
     * {@code directory.repository} is the writer's alias and left unattached: what an attach of the person directory
     * takes when its writes set no contacts, which never read the catalogs.
     *
     * @param opened the writer of the persons' repository
     * @return the unattached catalogs
     */
    static Catalogs catalogs(Opened opened) {
        return value(Catalogs.from(tree(directory(opened.writer().alias()), GitPersonDirectory.PROVIDER_ID)));
    }

    /**
     * The catalogs of the repository a writer was opened under, attached to that writer, so that the persons and the
     * catalogs share one repository and the communication types are read from the tip of its {@code main}; the
     * subscription ends with the writer.
     *
     * @param opened the writer of the persons' repository, whose alias is {@code directory.repository}
     * @return the attached catalogs
     */
    static Catalogs attachedCatalogs(Opened opened) {
        var catalogs = catalogs(opened);
        value(catalogs.attach(opened.writer(), opened.repository()));
        return catalogs;
    }

    /**
     * Reads the commit {@code main} points at in a repository.
     *
     * @param repository the repository, the bare repository of a local remote
     * @return the commit
     */
    static RevCommit mainCommit(Repository repository) throws IOException {
        try (var walk = new RevWalk(repository)) {
            return walk.parseCommit(repository.exactRef(MainTip.MAIN).getObjectId());
        }
    }

    /**
     * Reads a file of the tip of {@code main} of a repository.
     *
     * @param repository the repository, the bare repository of a local remote
     * @param path       the repository-relative path
     * @return the content in UTF-8, or empty when the tip holds no file there
     */
    static Optional<String> fileOnMain(Repository repository, String path) throws IOException {
        RevCommit commit = mainCommit(repository);
        try (var walk = TreeWalk.forPath(repository, path, commit.getTree())) {
            if (walk == null) {
                return Optional.empty();
            }
            return Optional.of(new String(repository.open(walk.getObjectId(0)).getBytes(), UTF_8));
        }
    }

    /**
     * Opens a writer over a local remote with the person directory that knows nobody as the only candidate.
     *
     * @param remote the local remote
     * @param alias  the alias of the repository
     * @param tree   the shared configuration map, whose {@code directory.persons.provider} is
     *               {@value #EMPTY_DIRECTORY_ID}
     * @param temp   a temporary directory for the bare clone
     * @return the writer and the repository of its clone
     */
    static Opened open(LocalRemote remote, String alias, Map<String, Object> tree, Path temp) {
        return open(remote, alias, tree, temp, List.of(emptyDirectory()));
    }

    /**
     * Creates a signing key source over a newly generated Ed25519 key pair; it accepts any key reference.
     *
     * @return the source
     */
    static SigningKeySource signing() {
        try {
            return new Ed25519Source(KeyPairGenerator.getInstance("Ed25519").generateKeyPair());
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("every Java platform from Java 15 on provides Ed25519", e);
        }
    }

    /**
     * Creates a signing key source over a newly generated Ed25519 key pair that runs a hook, once, before it signs: the
     * store signs a save commit inside the attempt, after the attempt read its base and ran its step and before the
     * push, so the hook runs in that window.
     *
     * @param hook the hook, replaced by one that does nothing once it ran
     * @return the source
     */
    static SigningKeySource hookedSigning(AtomicReference<Runnable> hook) {
        return new HookedSigning(signing(), hook);
    }

    /**
     * Creates a person directory that knows nobody, with the id {@value #EMPTY_DIRECTORY_ID}: an EasyMock mock in replay
     * state whose scripted answers are an unavailable pseudonym, a former member without memberships for any pseudonym,
     * and no match of any search.
     *
     * @return the directory
     */
    static PersonDirectory emptyDirectory() {
        PersonDirectory directory = EasyMock.mock(PersonDirectory.class);
        EasyMock.expect(directory.id()).andStubReturn(EMPTY_DIRECTORY_ID);
        EasyMock.expect(directory.pseudonym(EasyMock.anyString(), EasyMock.anyString()))
                .andStubReturn(StoreResult.of(StoreOutcome.UNAVAILABLE, "the test directory assigns no pseudonym"));
        EasyMock.expect(directory.entry(EasyMock.anyString())).andStubAnswer(
                () -> StoreResult.ok(new PersonEntry.FormerMember((String) EasyMock.getCurrentArgument(0), Set.of())));
        EasyMock.expect(directory.find(EasyMock.anyObject(PersonQuery.class)))
                .andStubReturn(StoreResult.ok(List.of()));
        EasyMock.replay(directory);
        return directory;
    }

    /**
     * A signing key source over one Ed25519 key pair. It stays written by hand: it is a real implementation that signs
     * with a JDK key pair, whose signatures the signature verification of {@code git-store} checks, not a scripted
     * answer.
     */
    private static final class Ed25519Source implements SigningKeySource {

        private final KeyPair keys;
        private final String publicKeyLine;

        Ed25519Source(KeyPair keys) {
            this.keys = keys;
            byte[] encoded = keys.getPublic().getEncoded();
            // the X.509 SubjectPublicKeyInfo of an Ed25519 key ends with the 32 key bytes (RFC 8410, 4)
            byte[] raw = Arrays.copyOfRange(encoded, encoded.length - KEY_LENGTH, encoded.length);
            var blob = new ByteArrayOutputStream();
            writeString(blob, KEY_TYPE.getBytes(US_ASCII));
            writeString(blob, raw);
            this.publicKeyLine = KEY_TYPE + " " + Base64.getEncoder().encodeToString(blob.toByteArray()) + " test";
        }

        private static void writeString(ByteArrayOutputStream out, byte[] value) {
            out.writeBytes(ByteBuffer.allocate(Integer.BYTES).putInt(value.length).array());
            out.writeBytes(value);
        }

        @Override
        public String id() {
            return SIGNING_ID;
        }

        @Override
        public StoreResult<byte[]> sign(String keyReference, byte[] data) {
            try {
                var signature = Signature.getInstance("Ed25519");
                signature.initSign(keys.getPrivate());
                signature.update(data);
                return StoreResult.ok(signature.sign());
            } catch (GeneralSecurityException e) {
                return StoreResult.of(StoreOutcome.REFUSED, "the test source cannot sign");
            }
        }

        @Override
        public StoreResult<String> publicKey(String keyReference) {
            return StoreResult.ok(publicKeyLine);
        }
    }

    /**
     * A signing key source that runs a hook, once, before it signs, and signs through another source. It stays written
     * by hand: it delegates every call to a real source and adds a one-time side effect, which a mock would have to
     * re-implement as that delegation.
     */
    private static final class HookedSigning implements SigningKeySource {

        private final SigningKeySource signing;
        private final AtomicReference<Runnable> hook;

        HookedSigning(SigningKeySource signing, AtomicReference<Runnable> hook) {
            this.signing = signing;
            this.hook = hook;
        }

        @Override
        public String id() {
            return signing.id();
        }

        @Override
        public StoreResult<byte[]> sign(String keyReference, byte[] data) {
            hook.getAndSet(() -> {
            }).run();
            return signing.sign(keyReference, data);
        }

        @Override
        public StoreResult<String> publicKey(String keyReference) {
            return signing.publicKey(keyReference);
        }
    }

    /**
     * Creates a signing key source over a newly generated Ed25519 key pair that refuses one signature when told to: a
     * save whose signature is refused fails after its draft is written, so it leaves that draft behind.
     *
     * @param refuseNext set to refuse the next signature; cleared by that refusal
     * @return the source
     */
    static SigningKeySource refusingSigning(AtomicBoolean refuseNext) {
        return new RefusingSigning(signing(), refuseNext);
    }

    /**
     * A signing key source that refuses one signature when told to and signs through a real source otherwise. It stays
     * written by hand: it delegates to a real source, whose signatures the store checks, and adds a one-time refusal,
     * which an EasyMock mock would have to re-implement as that delegation.
     */
    private static final class RefusingSigning implements SigningKeySource {

        private final SigningKeySource signing;
        private final AtomicBoolean refuseNext;

        RefusingSigning(SigningKeySource signing, AtomicBoolean refuseNext) {
            this.signing = signing;
            this.refuseNext = refuseNext;
        }

        @Override
        public String id() {
            return signing.id();
        }

        @Override
        public StoreResult<byte[]> sign(String keyReference, byte[] data) {
            if (refuseNext.getAndSet(false)) {
                return StoreResult.of(StoreOutcome.REFUSED, "the test source refuses this signature");
            }
            return signing.sign(keyReference, data);
        }

        @Override
        public StoreResult<String> publicKey(String keyReference) {
            return signing.publicKey(keyReference);
        }
    }
}
