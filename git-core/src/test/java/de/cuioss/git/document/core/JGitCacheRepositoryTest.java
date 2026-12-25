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

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.stream.Stream;
import java.util.zip.DeflaterOutputStream;


import de.cuioss.git.document.core.RepositoryOperations.GitFetchCommitInput;
import de.cuioss.git.document.core.RepositoryOperations.ReadFileInput;
import de.cuioss.git.document.testing.GitGenerators;
import de.cuioss.git.document.testing.HermeticGitConfiguration;
import de.cuioss.git.document.testing.LocalRepository;
import de.cuioss.git.document.testing.MalformedObjects;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.TypedGenerator;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.eclipse.jgit.lib.CommitBuilder;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.lib.TreeFormatter;
import org.eclipse.jgit.storage.file.FileRepositoryBuilder;
import org.eclipse.jgit.transport.CredentialsProvider;
import org.eclipse.jgit.transport.URIish;
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The cache repository operations (GDR-CORE-8) against a bare source repository of the {@code git-testing} fixtures,
 * reached over {@code file://} and configured to serve a commit by its id: a bare cache is created once, the pinned
 * commit is fetched by id, and its files are read raw, an LFS pointer as the pointer; an unserved commit, a missing
 * path and a remote outside the policy end in their outcomes.
 */
@HermeticGitConfiguration
@EnableGeneratorController
@DisplayName("JGitRepositoryOperations cache repository (GDR-CORE-8)")
class JGitCacheRepositoryTest {

    /** The directory of the fixture files of a source repository. */
    static final String DATA = "data";
    /** The file name of the plain file of a source repository. */
    static final String CSV = "test.csv";
    /** The file name of the LFS pointer of a source repository. */
    static final String POINTER = "big.jsonl";
    /** The length of an abbreviated commit id: a boundary of the identity rule. */
    private static final int ABBREVIATED = 12;
    /** An HTTPS host that is never contacted: the recording transport answers for it. */
    private static final String FOREIGN_HOST = "example.invalid";

    @TempDir
    Path temp;

    /** The values asserted absent from a detail: distinct by construction, found nowhere by chance. */
    private final TypedGenerator<String> distinctTexts = GitGenerators.distinctTexts();

    private JGitRepositoryOperations operations;
    private Path source;
    private Path cache;
    private String commit;
    private String csv;
    private String pointer;

    /**
     * Generates a full commit id.
     *
     * @return 40 lower-case hexadecimal digits
     */
    static String commitId() {
        return Generators.strings("0123456789abcdef", 40, 40).next();
    }

    /**
     * Generates one line of text.
     *
     * @return generated letters ended by a line feed
     */
    static String line() {
        return Generators.letterStrings(1, 40).next() + "\n";
    }

    /**
     * Generates an LFS pointer; its three keys and their order are the wire format of the Git LFS specification, the
     * object id and the size are generated.
     *
     * @return the pointer text
     */
    static String lfsPointer() {
        return "version https://git-lfs.github.com/spec/v1\noid sha256:"
                + Generators.strings("0123456789abcdef", 64, 64).next() + "\nsize "
                + Generators.integers(1, 100_000).next() + "\n";
    }

    /**
     * Fills a source repository with one commit holding a plain file and an LFS pointer below {@value #DATA}, and
     * configures it to serve any commit by its id.
     *
     * @param repository the source repository
     * @param csv        the content of the plain file
     * @param pointer    the content of the LFS pointer
     * @return the id of the commit
     * @throws IOException if the objects or the configuration cannot be written
     */
    static String fillSource(Repository repository, String csv, String pointer) throws IOException {
        ObjectId commitId;
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            var data = new TreeFormatter();
            data.append(POINTER, FileMode.REGULAR_FILE, inserter.insert(Constants.OBJ_BLOB, pointer.getBytes(UTF_8)));
            data.append(CSV, FileMode.REGULAR_FILE, inserter.insert(Constants.OBJ_BLOB, csv.getBytes(UTF_8)));
            var root = new TreeFormatter();
            root.append(DATA, FileMode.TREE, inserter.insert(data));
            var ident = new PersonIdent(TestCommits.name(), TestCommits.name() + "@example.invalid");
            var builder = new CommitBuilder();
            builder.setTreeId(inserter.insert(root));
            builder.setAuthor(ident);
            builder.setCommitter(ident);
            builder.setMessage(Generators.letterStrings(3, 30).next());
            commitId = inserter.insert(builder);
            inserter.flush();
        }
        TestCommits.setRef(repository, GitIdentity.branchRef(TestCommits.name()), commitId);
        var config = repository.getConfig();
        // the configuration key by which a remote serves any commit by its id
        config.setBoolean("uploadpack", null, "allowAnySHA1InWant", true);
        config.save();
        return commitId.name();
    }

    @BeforeEach
    void repositories(@LocalRepository Repository sourceRepository) throws IOException {
        operations = new JGitRepositoryOperations(RemotePolicy.localOnly());
        csv = line() + line();
        pointer = lfsPointer();
        source = sourceRepository.getDirectory().toPath();
        commit = fillSource(sourceRepository, csv, pointer);
        cache = temp.resolve(TestCommits.name()).resolve(TestCommits.name() + ".git");
    }

    private String url() {
        return source.toUri().toString();
    }

    private String goneUrl() {
        return temp.resolve(TestCommits.name()).toUri().toString();
    }

    private GitResult<String> fetch(String url, String id, RemotePolicy policy) {
        return operations.fetchCommit(new GitFetchCommitInput(cache, url, id, policy, null));
    }

    private GitResult<byte[]> read(String id, String path) {
        return operations.readFile(new ReadFileInput(cache, id, path));
    }

    @Nested
    @DisplayName("initCache")
    class InitCache {

        @Test
        @DisplayName("GDR-CORE-8: creates a bare repository, and opens it again unchanged")
        void idempotent() {
            var first = operations.initCache(cache);
            var second = operations.initCache(cache);

            assertAll(
                    () -> assertEquals(GitOutcome.OK, first.outcome(), "the first initCache creates the cache"),
                    () -> assertEquals(first, second, "a second initCache returns the same result"),
                    () -> assertEquals(cache.toRealPath(), first.value(), "the result is the canonical cache path"),
                    () -> assertTrue(Files.isDirectory(cache.resolve("objects")),
                            "the bare cache holds an objects directory"),
                    () -> assertFalse(Files.exists(cache.resolve(Constants.DOT_GIT)),
                            "a bare cache holds no .git directory"));
        }

        @Test
        @DisplayName("refuses a directory that holds anything but a repository")
        void notARepository() throws Exception {
            Files.createDirectories(cache);
            Files.writeString(cache.resolve(TestCommits.name() + ".txt"), line());

            assertEquals(GitOutcome.NOT_A_REPOSITORY, operations.initCache(cache).outcome(),
                    "a directory of plain files is no cache");
        }

        @Test
        @DisplayName("refuses the git directory of a working tree, which is no bare repository")
        void workingTree() {
            var root = temp.resolve(TestCommits.name());
            assertTrue(operations.init(root, TestCommits.name()).isOk(), "the working-tree repository is created");

            assertEquals(GitOutcome.NOT_A_REPOSITORY, operations.initCache(root.resolve(Constants.DOT_GIT)).outcome(),
                    "the git directory of a working tree is no cache");
        }

        @Test
        @DisplayName("a cache that cannot be created, below a regular file, is a failure")
        void cannotCreate() throws Exception {
            var file = Files.writeString(temp.resolve(TestCommits.name()), line());

            var result = operations.initCache(file.resolve(TestCommits.name() + ".git"));

            assertEquals(GitOutcome.FAILED, result.outcome(), "a cache below a regular file cannot be made");
        }
    }

    @Nested
    @DisplayName("fetchCommit and readFile")
    class FetchAndRead {

        @BeforeEach
        void initCache() {
            assertTrue(operations.initCache(cache).isOk(), "the cache repository is initialised");
        }

        @Test
        @DisplayName("GDR-CORE-8: fetches exactly the pinned commit by its id and reads a plain file and an LFS pointer raw")
        void fetchesAndReads() throws Exception {
            var fetched = fetch(url(), commit, RemotePolicy.localOnly());

            var file = read(commit, DATA + "/" + CSV);
            var lfs = read(commit, DATA + "/" + POINTER);

            try (Repository repository = new FileRepositoryBuilder().setGitDir(cache.toFile()).setBare().build()) {
                var refs = repository.getRefDatabase().getRefs();
                assertAll(
                        () -> assertEquals(GitOutcome.OK, fetched.outcome(), "the pinned commit is fetched by its id"),
                        () -> assertEquals(commit, fetched.value(), "the fetch returns the pinned commit id"),
                        () -> assertEquals(1, refs.size(), "the cache holds exactly one reference"),
                        () -> assertEquals(JGitRepositoryOperations.PINNED_REFS + commit, refs.getFirst().getName(),
                                "the one reference pins the fetched commit"),
                        () -> assertArrayEquals(csv.getBytes(UTF_8), file.value(),
                                "the plain file is read as it is stored"),
                        () -> assertArrayEquals(pointer.getBytes(UTF_8), lfs.value(),
                                "the LFS file is read as its pointer"));
            }
        }

        @Test
        @DisplayName("GDR-CORE-8: a commit already in the cache is served without contacting the remote")
        void cachedCommit() {
            assertTrue(fetch(url(), commit, RemotePolicy.localOnly()).isOk(), "the first fetch fills the cache");

            // a gone remote: contacting it would be unreachable, so OK proves no contact
            var again = fetch(goneUrl(), commit, RemotePolicy.localOnly());

            assertAll(
                    () -> assertEquals(GitOutcome.OK, again.outcome(), "a cached commit needs no remote"),
                    () -> assertTrue(read(commit, DATA + "/" + CSV).isOk(), "the cached commit's file is readable"));
        }

        @Test
        @DisplayName("GDR-CORE-8: a commit the remote does not serve is unserved")
        void unservedCommit() {
            var fetched = fetch(url(), commitId(), RemotePolicy.localOnly());

            assertEquals(GitOutcome.UNSERVED, fetched.outcome(), "a commit the remote does not serve is unserved");
        }

        @Test
        @DisplayName("GDR-CORE-11: an abbreviated commit id is not found, nothing is fetched")
        void abbreviatedCommit() {
            var fetched = fetch(url(), commit.substring(0, ABBREVIATED), RemotePolicy.localOnly());

            assertAll(
                    () -> assertEquals(GitOutcome.NOT_FOUND, fetched.outcome(), "an abbreviated id is not found"),
                    () -> assertEquals(GitOutcome.NOT_FOUND, read(commit, DATA + "/" + CSV).outcome(),
                            "nothing was fetched into the cache"));
        }

        @Test
        @DisplayName("GDR-CORE-8: a remote that does not answer is unreachable")
        void missingRemote() {
            var fetched = fetch(goneUrl(), commit, RemotePolicy.localOnly());

            assertEquals(GitOutcome.UNREACHABLE, fetched.outcome(), "a remote that does not answer is unreachable");
        }

        @Test
        @DisplayName("GDR-CORE-8: a commit not fetched into the cache is not found to readFile")
        void readUnfetchedCommit() {
            assertEquals(GitOutcome.NOT_FOUND, read(commit, DATA + "/" + CSV).outcome(),
                    "an unfetched commit is not found to readFile");
        }

        @Test
        @DisplayName("GDR-CORE-22: a path missing at the commit, or a directory, is PATH_NOT_FOUND, apart from a missing commit")
        void missingPath() {
            assertTrue(fetch(url(), commit, RemotePolicy.localOnly()).isOk(), "the pinned commit is fetched");
            var noFile = GitResult.<byte[]>of(GitOutcome.PATH_NOT_FOUND, "path: no file at " + commit);
            var absentCommit = ObjectId.zeroId().name();

            // the extension of no fixture file, so a generated name never matches a fixture file
            assertAll(
                    () -> assertEquals(noFile, read(commit, DATA + "/" + TestCommits.name() + ".absent"),
                            "a path absent at the commit"),
                    () -> assertEquals(noFile, read(commit, DATA), "a directory is no file"),
                    () -> assertEquals(GitResult.of(GitOutcome.NOT_FOUND,
                                    "commit " + absentCommit + " is not in the repository"),
                            read(absentCommit, DATA + "/" + CSV), "a commit the repository does not hold"),
                    () -> assertEquals(GitResult.of(GitOutcome.NOT_FOUND, "path: not a valid path"),
                            read(commit, ""), "a path that is none"));
        }

        @Test
        @DisplayName("GDR-CORE-22: a symbolic link and a gitlink are no file: PATH_NOT_FOUND, the link is not followed")
        void linkAndGitlinkAreNoFile() throws Exception {
            assertTrue(operations.initCache(cache).isOk(), "the cache is created");
            var link = TestCommits.name();
            var submodule = TestCommits.name();
            var target = TestCommits.name();
            ObjectId id;
            try (Repository repository = new FileRepositoryBuilder().setGitDir(cache.toFile()).build()) {
                id = InCoreMergerTest.commit(repository, Map.of(
                        target, InCoreMergerTest.file(),
                        link, new InCoreMergerTest.Entry(FileMode.SYMLINK, target),
                        submodule, new InCoreMergerTest.Entry(FileMode.GITLINK, TestCommits.name())));
            }
            var noFile = GitResult.<byte[]>of(GitOutcome.PATH_NOT_FOUND, "path: no file at " + id.name());

            assertAll(
                    () -> assertEquals(noFile, read(id.name(), link), "a symbolic link, not the file it names"),
                    () -> assertEquals(noFile, read(id.name(), submodule), "a gitlink"),
                    () -> assertTrue(read(id.name(), target).isOk(), "the regular file beside them is read"));
        }

        @Test
        @DisplayName("a file whose object the cache lost is a failure to readFile, not a missing path")
        void lostObject() throws Exception {
            var fileName = TestCommits.name() + ".csv";
            ObjectId blob;
            ObjectId cached;
            try (Repository repository = new FileRepositoryBuilder().setGitDir(cache.toFile()).setBare().build();
                 ObjectInserter inserter = repository.newObjectInserter()) {
                blob = inserter.insert(Constants.OBJ_BLOB, csv.getBytes(UTF_8));
                var tree = new TreeFormatter();
                tree.append(fileName, FileMode.REGULAR_FILE, blob);
                var commitBuilder = new CommitBuilder();
                commitBuilder.setTreeId(inserter.insert(tree));
                var ident = new PersonIdent(TestCommits.name(), TestCommits.name() + "@example.invalid");
                commitBuilder.setAuthor(ident);
                commitBuilder.setCommitter(ident);
                commitBuilder.setMessage(Generators.letterStrings(3, 30).next());
                cached = inserter.insert(commitBuilder);
                inserter.flush();
            }
            // the loose object layout of git: a directory of the first two hex digits, a file of the rest
            Files.delete(cache.resolve("objects").resolve(blob.name().substring(0, 2))
                    .resolve(blob.name().substring(2)));

            var result = read(cached.name(), fileName);

            assertEquals(GitOutcome.FAILED, result.outcome(), "a lost object is a failure, not a missing path");
        }

        @Test
        @DisplayName("GDR-NFR-3: an invalid commit or path names its field, never the caller's value")
        void detailsCarryNoInput() {
            var mail = distinctTexts.next() + "@example.invalid";
            assertTrue(fetch(url(), commit, RemotePolicy.localOnly()).isOk(), "the pinned commit is fetched");

            var fetched = fetch(url(), mail, RemotePolicy.localOnly());
            var badCommit = read(mail, DATA + "/" + CSV);
            var missing = read(commit, DATA + "/" + mail);

            assertAll(
                    () -> assertEquals(GitOutcome.NOT_FOUND, fetched.outcome(), "no commit id to fetch"),
                    () -> assertEquals(GitOutcome.NOT_FOUND, badCommit.outcome(), "no commit id to read"),
                    () -> assertEquals(GitOutcome.PATH_NOT_FOUND, missing.outcome(), "no file at the path"),
                    () -> assertAll(Stream.of(fetched, badCommit, missing).<Executable>map(result -> () ->
                            assertFalse(Objects.requireNonNull(result.detail()).contains(mail),
                                    "the detail carries no e-mail address of the input"))));
        }

        @Test
        @DisplayName("GDR-NFR-3: the fetch is anonymous, and no part of the URL beyond its location reaches a detail")
        void anonymousFetch() {
            // distinct values: no secret can occur by chance in the host or path of the detail
            var user = distinctTexts.next();
            var password = distinctTexts.next();
            var token = distinctTexts.next();
            var marker = TestCommits.name();
            var url = "https://" + user + ":" + password + "@" + FOREIGN_HOST + "/" + marker + ".git?token=" + token
                    + "#" + token;
            var policy = RemotePolicy.httpsOrigin(URI.create("https://" + FOREIGN_HOST));
            CredentialsProvider previous = CredentialsProvider.getDefault();
            CredentialsProvider.setDefault(new UsernamePasswordCredentialsProvider(user, password));
            try (var recording = new RecordingTransportProtocol(marker)) {
                var fetched = fetch(url, commit, policy);

                var detail = Objects.requireNonNull(fetched.detail(), "the failed fetch carries a detail");
                assertAll(
                        () -> assertTrue(recording.connected(), "the transport was reached"),
                        () -> assertNull(recording.uri().orElseThrow().getUser(), "the transport sees no user"),
                        () -> assertNull(recording.uri().orElseThrow().getPass(), "the transport sees no password"),
                        () -> assertTrue(recording.credentials().isEmpty(),
                                "the process-wide credentials provider is not used"),
                        () -> assertFalse(fetched.isOk(), "the recording transport fails the fetch"),
                        () -> assertTrue(detail.contains(FOREIGN_HOST), "the detail names the host"),
                        () -> assertFalse(detail.contains(user), "the detail carries no user"),
                        () -> assertFalse(detail.contains(password), "the detail carries no password"),
                        () -> assertFalse(detail.contains(token), "the detail carries no query and no fragment"));
            } finally {
                CredentialsProvider.setDefault(previous);
            }
        }

        @Test
        @DisplayName("GDR-CORE-21: the credentials of the input, and no others, reach the transport of an https URL")
        void credentialsReachTheTransport() {
            // distinct values: no secret can occur by chance in the host or path of the detail
            var urlUser = distinctTexts.next();
            var urlPassword = distinctTexts.next();
            var user = distinctTexts.next();
            var password = distinctTexts.next();
            var marker = TestCommits.name();
            var url = "https://" + urlUser + ":" + urlPassword + "@" + FOREIGN_HOST + "/" + marker + ".git";
            var policy = RemotePolicy.httpsOrigin(URI.create("https://" + FOREIGN_HOST));
            var credentials = new UsernamePasswordCredentialsProvider(user, password);
            try (var recording = new RecordingTransportProtocol(marker)) {
                var fetched = operations.fetchCommit(new GitFetchCommitInput(cache, url, commit, policy, credentials));

                var detail = Objects.requireNonNull(fetched.detail(), "the failed fetch carries a detail");
                assertAll(
                        () -> assertTrue(recording.connected(), "the transport was reached"),
                        () -> assertSame(credentials,
                                assertInstanceOf(JGitRepositoryOperations.CallCredentials.class,
                                        recording.credentials().orElseThrow(),
                                        "the transport holds the credentials of the call").delegate(),
                                "the transport has the credentials of the input"),
                        () -> assertNull(recording.uri().orElseThrow().getUser(), "the transport sees no user"),
                        () -> assertNull(recording.uri().orElseThrow().getPass(), "the transport sees no password"),
                        () -> assertTrue(detail.contains(FOREIGN_HOST), "the detail names the host"),
                        () -> assertTrue(Stream.of(urlUser, urlPassword, user, password).noneMatch(detail::contains),
                                "the detail carries neither user information nor a credential"));
            }
        }

        @Test
        @DisplayName("GDR-CORE-21: with credentials a URL that is not https is refused before the policy is asked, and nothing is opened")
        void credentialsOverHttpsOnly() {
            var marker = TestCommits.name();
            var credentials = new UsernamePasswordCredentialsProvider(distinctTexts.next(), distinctTexts.next());
            var refused = GitResult.<String>of(GitOutcome.REFUSED_BY_POLICY, "credentials: sent over https only");
            var policies = List.of(RemotePolicy.localOnly(),
                    RemotePolicy.httpsOrigin(URI.create("https://" + FOREIGN_HOST)));
            try (var recording = new RecordingTransportProtocol(marker)) {
                assertAll(Stream.of(
                        "http://" + FOREIGN_HOST + "/" + marker + ".git",
                        "git://" + FOREIGN_HOST + "/" + marker + ".git",
                        "ssh://git@" + FOREIGN_HOST + "/" + marker + ".git",
                        "git@" + FOREIGN_HOST + ":" + marker + ".git",
                        // JGit 8.0.0 URIish parses an upper-case scheme as a local path
                        "HTTPS://" + FOREIGN_HOST + "/" + marker + ".git",
                        // the local source the anonymous fetch reads: with credentials it is not opened
                        url(),
                        source.toString())
                        .flatMap(url -> policies.stream().<Executable>map(policy -> () -> assertEquals(refused,
                                operations.fetchCommit(
                                        new GitFetchCommitInput(cache, url, commit, policy, credentials)),
                                "credentials for a URL that is not https, under " + policy))));

                assertAll(
                        () -> assertFalse(recording.connected(), "no transport was reached"),
                        () -> assertEquals(GitOutcome.NOT_FOUND, read(commit, DATA + "/" + CSV).outcome(),
                                "nothing was fetched into the cache"),
                        () -> assertTrue(fetch(url(), commit, RemotePolicy.localOnly()).isOk(),
                                "the same local source is fetched without credentials"));
            }
        }

        @Test
        @DisplayName("GDR-CORE-8: a transport whose own URL carries user information is refused before it connects")
        void userInformationOfTheTransport() throws Exception {
            var user = distinctTexts.next();
            var password = distinctTexts.next();
            var marker = TestCommits.name();
            var url = "https://" + FOREIGN_HOST + "/" + marker + ".git";
            var policy = RemotePolicy.httpsOrigin(URI.create("https://" + FOREIGN_HOST));
            var rewritten = new URIish("https://" + user + ":" + password + "@" + FOREIGN_HOST + "/" + marker + ".git");
            try (var recording = new RecordingTransportProtocol(marker, rewritten)) {
                var fetched = fetch(url, commit, policy);
                var withCredentials = operations.fetchCommit(new GitFetchCommitInput(cache, url, commit, policy,
                        new UsernamePasswordCredentialsProvider(distinctTexts.next(), distinctTexts.next())));

                var detail = Objects.requireNonNull(fetched.detail(), "the refusal carries a detail");
                assertAll(
                        () -> assertEquals(GitOutcome.REFUSED_BY_POLICY, fetched.outcome(), "the transport is refused"),
                        () -> assertTrue(detail.endsWith(": user information in the URL of the transport"),
                                "the detail of the anonymous fetch names the reason"),
                        () -> assertEquals(GitOutcome.REFUSED_BY_POLICY, withCredentials.outcome(),
                                "refused with credentials too"),
                        () -> assertTrue(Objects.requireNonNull(withCredentials.detail())
                                        .endsWith(": user information in the URL of the transport"),
                                "the detail of the fetch with credentials names the reason"),
                        () -> assertFalse(detail.contains(user) || detail.contains(password),
                                "the detail carries no user information"),
                        () -> assertFalse(recording.connected(), "no connection was attempted"));
            }
        }

        @Test
        @DisplayName("GDR-CORE-8: a cached commit whose pin is missing is fetched again: a gone remote is not OK, the remote that serves it pins it again")
        void repairsPin() throws Exception {
            assertTrue(fetch(url(), commit, RemotePolicy.localOnly()).isOk(), "the first fetch fills the cache");
            var pinned = JGitRepositoryOperations.PINNED_REFS + commit;
            try (Repository repository = new FileRepositoryBuilder().setGitDir(cache.toFile()).setBare().build()) {
                var delete = repository.updateRef(pinned);
                delete.setForceUpdate(true);
                delete.delete();
                assertNull(repository.exactRef(pinned), "the pin is gone, the object stays");
            }

            // without its pin nothing says the commit is complete, so the remote is contacted
            var gone = fetch(goneUrl(), commit, RemotePolicy.localOnly());
            var again = fetch(url(), commit, RemotePolicy.localOnly());

            try (Repository repository = new FileRepositoryBuilder().setGitDir(cache.toFile()).setBare().build()) {
                var ref = repository.exactRef(pinned);
                assertAll(
                        () -> assertEquals(GitOutcome.UNREACHABLE, gone.outcome(), "a gone remote cannot confirm it"),
                        () -> assertEquals(GitOutcome.OK, again.outcome(), "the remote that serves the commit does"),
                        () -> assertEquals(commit, Objects.requireNonNull(ref, "the pin is written again")
                                .getObjectId().name(), "the pin points at the commit"));
            }
        }

        @ParameterizedTest(name = "pin exists: {0}")
        @ValueSource(booleans = {true, false})
        @DisplayName("GDR-CORE-8: a cached commit JGit cannot parse is FAILED, with and without its pin")
        void malformedCachedCommit(boolean pinExists) throws Exception {
            String malformed;
            try (Repository repository = new FileRepositoryBuilder().setGitDir(cache.toFile()).setBare().build()) {
                ObjectId id = MalformedObjects.endsAfterTreeLineCommit(repository,
                        MalformedObjects.emptyTree(repository));
                malformed = id.name();
                if (pinExists) {
                    MalformedObjects.writeLooseRef(repository, JGitRepositoryOperations.PINNED_REFS + malformed, id);
                }
            }

            // a gone remote: the cached commit is read before any transport, so the remote is not contacted
            var fetched = fetch(goneUrl(), malformed, RemotePolicy.localOnly());

            assertAll(
                    () -> assertEquals(GitOutcome.FAILED, fetched.outcome(), "the malformed commit is a failure"),
                    () -> assertTrue(Objects.requireNonNull(fetched.detail()).endsWith("CorruptObjectException"),
                            "the detail names the exception class of the one reader"));
        }

        @Test
        @DisplayName("GDR-CORE-8: a cached commit without its pin whose parent JGit cannot parse is FAILED, not an exception")
        void malformedParentOfCachedCommit() throws Exception {
            String child;
            try (Repository repository = new FileRepositoryBuilder().setGitDir(cache.toFile()).setBare().build()) {
                ObjectId tree = MalformedObjects.emptyTree(repository);
                ObjectId parent = MalformedObjects.endsAfterTreeLineCommit(repository, tree);
                child = MalformedObjects.commit(repository, tree, TestCommits.name(), parent).name();
            }

            // without a pin the commit is fetched, and JGit walks what the cache holds of it
            var fetched = assertDoesNotThrow(() -> fetch(url(), child, RemotePolicy.localOnly()),
                    "fetchCommit returns a result");

            assertAll(
                    () -> assertEquals(GitOutcome.FAILED, fetched.outcome(), "the malformed parent is a failure"),
                    () -> assertTrue(Objects.requireNonNull(fetched.detail()).endsWith("CorruptObjectException"),
                            "the detail names the exception class of the one reader"));
        }

        @Test
        @DisplayName("GDR-CORE-8: the git directory of a working tree is refused as a cache of a fetch, nothing is written to it")
        void workingTreeIsNoCache() throws Exception {
            var root = temp.resolve(TestCommits.name());
            assertTrue(operations.init(root, TestCommits.name()).isOk(), "the working-tree repository is created");
            var gitDir = root.resolve(Constants.DOT_GIT);

            var fetched = operations.fetchCommit(
                    new GitFetchCommitInput(gitDir, url(), commit, RemotePolicy.localOnly(), null));

            try (Repository repository = new FileRepositoryBuilder().setGitDir(gitDir.toFile()).build()) {
                assertAll(
                        () -> assertEquals(GitOutcome.NOT_A_REPOSITORY, fetched.outcome(),
                                "fetchCommit refuses a working tree's git directory"),
                        () -> assertTrue(repository.getRefDatabase().getRefsByPrefix(
                                JGitRepositoryOperations.PINNED_REFS).isEmpty(), "no pin is written"),
                        () -> assertFalse(repository.getObjectDatabase().has(ObjectId.fromString(commit)),
                                "no object is fetched"));
            }
        }

        @Test
        @DisplayName("GDR-CORE-22: readFile reads the git directory of a working tree as it reads a bare one, and no root of a working tree")
        void readsTheGitDirectoryOfAWorkingTree() throws Exception {
            var root = temp.resolve(TestCommits.name());
            assertTrue(operations.init(root, TestCommits.name()).isOk(), "the working-tree repository is created");
            var gitDir = root.resolve(Constants.DOT_GIT);
            var directory = TestCommits.name();
            var path = directory + "/" + TestCommits.name();
            var file = InCoreMergerTest.file();
            ObjectId id;
            try (Repository repository = new FileRepositoryBuilder().setGitDir(gitDir.toFile()).build()) {
                assertFalse(repository.isBare(), "the repository has a working tree");
                id = InCoreMergerTest.commit(repository, Map.of(path, file));
            }

            var read = operations.readFile(new ReadFileInput(gitDir, id.name(), path));

            assertAll(
                    () -> assertEquals(GitOutcome.OK, read.outcome(), "the git directory is read"),
                    () -> assertArrayEquals(file.content().getBytes(StandardCharsets.UTF_8), read.value(),
                            "the blob as the commit holds it; the working tree holds no such file"),
                    () -> assertFalse(Files.exists(root.resolve(path)), "nothing is checked out"),
                    () -> assertEquals(GitResult.of(GitOutcome.PATH_NOT_FOUND, "path: no file at " + id.name()),
                            operations.readFile(new ReadFileInput(gitDir, id.name(), directory)),
                            "the outcomes are those of a bare repository"),
                    () -> assertEquals(GitOutcome.NOT_A_REPOSITORY,
                            operations.readFile(new ReadFileInput(root, id.name(), path)).outcome(),
                            "the root of the working tree is no git directory"));
        }

        @Test
        @DisplayName("a cache that is no repository is refused")
        void cacheIsNoRepository() throws Exception {
            var plain = Files.createDirectories(temp.resolve(TestCommits.name()));

            assertAll(
                    () -> assertEquals(GitOutcome.NOT_A_REPOSITORY, operations.fetchCommit(
                                    new GitFetchCommitInput(plain, url(), commit, RemotePolicy.localOnly(), null)).outcome(),
                            "fetchCommit refuses a cache that is no repository"),
                    () -> assertEquals(GitOutcome.NOT_A_REPOSITORY,
                            operations.readFile(new ReadFileInput(plain, commit, DATA + "/" + CSV)).outcome(),
                            "readFile refuses a cache that is no repository"));
        }
    }

    @Nested
    @DisplayName("readFile size limit")
    class SizeLimit {

        /** The limit of {@code readFile} in bytes, as the array length of a blob of that size. */
        private static final int LIMIT = Math.toIntExact(JGitRepositoryOperations.READ_FILE_LIMIT_BYTES);

        /**
         * A blob of the given size, every byte the same generated value: blobs of different sizes are distinct by
         * construction, whatever value is drawn.
         */
        private static byte[] blob(int size) {
            var content = new byte[size];
            Arrays.fill(content, Generators.bytes().next());
            return content;
        }

        @Test
        @DisplayName("GDR-CORE-8: a blob of 16 MiB and one a byte smaller are read, one a byte larger is refused")
        void boundedBySize() throws Exception {
            assertTrue(operations.initCache(cache).isOk(), "the cache repository is initialised");
            var below = blob(LIMIT - 1);
            var at = blob(LIMIT);
            var above = blob(LIMIT + 1);
            // TreeFormatter needs the entries in name order
            var names = new TreeMap<String, byte[]>();
            var belowName = TestCommits.name();
            var atName = TestCommits.name();
            var aboveName = TestCommits.name();
            names.put(belowName, below);
            names.put(atName, at);
            names.put(aboveName, above);
            String id;
            try (Repository repository = new FileRepositoryBuilder().setGitDir(cache.toFile()).setMustExist(true)
                         .build(); ObjectInserter inserter = repository.newObjectInserter()) {
                var tree = new TreeFormatter();
                for (var entry : names.entrySet()) {
                    tree.append(entry.getKey(), FileMode.REGULAR_FILE,
                            inserter.insert(Constants.OBJ_BLOB, entry.getValue()));
                }
                var ident = new PersonIdent(TestCommits.name(), TestCommits.name() + "@example.invalid");
                var builder = new CommitBuilder();
                builder.setTreeId(inserter.insert(tree));
                builder.setAuthor(ident);
                builder.setCommitter(ident);
                builder.setMessage(line());
                id = inserter.insert(builder).name();
                inserter.flush();
            }

            var readBelow = read(id, belowName);
            var readAt = read(id, atName);
            var readAbove = read(id, aboveName);

            assertAll(
                    () -> assertEquals(GitOutcome.OK, readBelow.outcome(), "a blob below the limit is read"),
                    () -> assertArrayEquals(below, readBelow.value(), "the blob below the limit is read whole"),
                    () -> assertEquals(GitOutcome.OK, readAt.outcome(), "a blob at the limit is read"),
                    () -> assertArrayEquals(at, readAt.value(), "the blob at the limit is read whole"),
                    () -> assertEquals(GitOutcome.REFUSED_BY_POLICY, readAbove.outcome(),
                            "a blob above the limit is refused"),
                    () -> assertNull(readAbove.value(), "a refused blob carries no content"),
                    () -> assertEquals("path: larger than the limit of 16 MiB", readAbove.detail(),
                            "the detail names the field and the limit, never the path"));
        }

        @Test
        @DisplayName("GDR-CORE-8: a blob above the limit is refused from its size alone, before its content is read")
        void sizeAskedBeforeOpening() throws Exception {
            assertTrue(operations.initCache(cache).isOk(), "the cache repository is initialised");
            var stub = blob(Generators.integers(1, 40).next());
            ObjectId blobId;
            try (var formatter = new ObjectInserter.Formatter()) {
                blobId = formatter.idFor(Constants.OBJ_BLOB, stub);
            }
            // a loose blob whose header announces one byte more than the limit while its content ends after the stub:
            // opening it reads the announced size into memory and fails at the end of the stream, so only a refusal
            // taken from the header before the blob is opened ends REFUSED_BY_POLICY
            var loose = cache.resolve("objects").resolve(blobId.name().substring(0, 2))
                    .resolve(blobId.name().substring(2));
            Files.createDirectories(loose.getParent());
            try (var out = new DeflaterOutputStream(Files.newOutputStream(loose))) {
                out.write((Constants.TYPE_BLOB + " " + (LIMIT + 1) + "\0").getBytes(StandardCharsets.US_ASCII));
                out.write(stub);
            }
            var name = TestCommits.name();
            String id;
            try (Repository repository = new FileRepositoryBuilder().setGitDir(cache.toFile()).setMustExist(true)
                         .build(); ObjectInserter inserter = repository.newObjectInserter()) {
                var tree = new TreeFormatter();
                tree.append(name, FileMode.REGULAR_FILE, blobId);
                var ident = new PersonIdent(TestCommits.name(), TestCommits.name() + "@example.invalid");
                var builder = new CommitBuilder();
                builder.setTreeId(inserter.insert(tree));
                builder.setAuthor(ident);
                builder.setCommitter(ident);
                builder.setMessage(line());
                id = inserter.insert(builder).name();
                inserter.flush();
            }

            var refused = read(id, name);

            assertAll(
                    () -> assertEquals(GitOutcome.REFUSED_BY_POLICY, refused.outcome(),
                            "the blob is refused by the size of its header"),
                    () -> assertEquals("path: larger than the limit of 16 MiB", refused.detail(),
                            "the refusal is the size limit, not a failed read"));
        }
    }

    /**
     * The remotes outside a policy; the URLs and their schemes are the contract of the remote-policy grammar.
     *
     * @return the name of the case, the URL and the policy
     */
    static Stream<Arguments> refusedRemotes() {
        return Stream.of(
                Arguments.of("plain http under the https policy", "http://github.com/example/alpha",
                        RemotePolicy.httpsOrigin(URI.create("https://github.com"))),
                Arguments.of("a foreign https origin", "https://gitlab.example.com/example/alpha",
                        RemotePolicy.httpsOrigin(URI.create("https://github.com"))),
                Arguments.of("a network remote under the local policy", "https://github.com/example/alpha",
                        RemotePolicy.localOnly()),
                Arguments.of("an ssh remote under the local policy", "ssh://git@github.com/example/alpha",
                        RemotePolicy.localOnly()));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("refusedRemotes")
    @DisplayName("GDR-CORE-2: a remote the policy does not admit is refused before anything is sent")
    void remoteOutsidePolicy(String name, String url, RemotePolicy policy) {
        assertTrue(operations.initCache(cache).isOk(), "the cache repository is initialised");

        var fetched = fetch(url, commit, policy);

        assertAll(
                () -> assertEquals(GitOutcome.REFUSED_BY_POLICY, fetched.outcome(),
                        "a remote outside the policy is refused"),
                () -> assertFalse(Objects.requireNonNull(fetched.detail()).contains("git@"),
                        "the detail renders no user information"),
                () -> assertEquals(GitOutcome.NOT_FOUND, read(commit, DATA + "/" + CSV).outcome(),
                        "nothing was fetched into the cache"));
    }
}
