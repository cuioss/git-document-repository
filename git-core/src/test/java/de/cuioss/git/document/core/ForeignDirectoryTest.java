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
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.UserPrincipal;
import java.time.Duration;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;


import de.cuioss.git.document.core.JGitRepositoryOperations.ForeignDirectories;
import de.cuioss.git.document.core.RepositoryOperations.CloneInput;
import de.cuioss.git.document.core.RepositoryOperations.GitFetchCommitInput;
import de.cuioss.git.document.testing.HermeticGitConfiguration;
import de.cuioss.git.document.testing.LocalRepository;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Repository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * An existing clone or cache directory of another account, or one others may write to (GDR-CORE-3, GDR-CORE-8,
 * SEC-A-2). The directory of another account needs no second account of the host: the operations are given owners that
 * answer another principal than the one of the process. The source repository of the {@code git-testing} fixtures is
 * reached over {@code file://}.
 */
@HermeticGitConfiguration
@EnableGeneratorController
@DisplayName("JGitRepositoryOperations: a clone or cache directory of another account")
class ForeignDirectoryTest {

    private static final Duration DEADLINE = Duration.ofMinutes(5);

    /** A configuration JGit 8.0.0 cannot parse: reading it ends an operation as FAILED. */
    private static final String UNREADABLE_CONFIGURATION = "[core\n";

    /** How a directory breaks the rule. */
    enum Breach {

        /** The group may write to it. */
        GROUP_WRITE(OwnDirectory.WRITABLE_BY_OTHERS),

        /** Everybody may write to it. */
        OTHERS_WRITE(OwnDirectory.WRITABLE_BY_OTHERS),

        /** It belongs to another account. */
        OTHER_ACCOUNT(OwnDirectory.OTHER_ACCOUNT);

        private final String rule;

        Breach(String rule) {
            this.rule = rule;
        }
    }

    @TempDir
    Path temp;

    private Repository source;
    private ObjectId commit;
    private Path gitDir;
    private Path cache;

    @BeforeEach
    void repositories(@LocalRepository Repository sourceRepository) throws IOException {
        source = sourceRepository;
        commit = TestCommits.commitOn(source, GitIdentity.branchRef(TestCommits.name()));
        gitDir = temp.resolve(TestCommits.name() + ".git");
        cache = temp.resolve(TestCommits.name() + ".git");
        var own = operations(ForeignDirectories.REFUSED, Breach.GROUP_WRITE);
        assertAll(
                () -> assertTrue(own.cloneIfMissing(cloneInput()).isOk(), "the clone is created"),
                () -> assertTrue(own.initCache(cache).isOk(), "the cache repository is initialised"));
    }

    private static UserPrincipal anotherAccount() {
        String name = TestCommits.name();
        return () -> name;
    }

    /** The operations a test opens the directories with: the owners answer another account for that breach. */
    private static JGitRepositoryOperations operations(ForeignDirectories foreign, Breach breach) {
        OwnDirectory.Owners owners = breach == Breach.OTHER_ACCOUNT ? _ -> anotherAccount()
                : OwnDirectory.FILE_SYSTEM;
        return new JGitRepositoryOperations(RemotePolicy.localOnly(), foreign, owners, DEADLINE, DEADLINE);
    }

    private String url() {
        return source.getDirectory().toURI().toString();
    }

    private CloneInput cloneInput() {
        return CloneInput.builder().gitDir(gitDir).url(url()).pushRefSpecs(List.of()).build();
    }

    private GitFetchCommitInput fetchCommitInput() {
        return GitFetchCommitInput.builder().cache(cache).url(url()).commit(commit.name())
                .policy(RemotePolicy.localOnly()).build();
    }

    /** Makes a directory break the rule; another account is given by the owners of the operations. */
    private static void breach(Path directory, Breach breach) throws IOException {
        Set<PosixFilePermission> permissions = EnumSet.copyOf(Files.getPosixFilePermissions(directory));
        switch (breach) {
            case GROUP_WRITE -> permissions.add(PosixFilePermission.GROUP_WRITE);
            case OTHERS_WRITE -> permissions.add(PosixFilePermission.OTHERS_WRITE);
            case OTHER_ACCOUNT -> {
                // the permissions stay
            }
        }
        Files.setPosixFilePermissions(directory, permissions);
    }

    private static <V> GitResult<V> refused(Path directory, Breach breach) {
        return GitResult.of(GitOutcome.REFUSED_BY_POLICY, directory + breach.rule);
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Breach.class)
    @DisplayName("SEC-A-2: an existing clone that breaks the rule is REFUSED_BY_POLICY before its configuration is read, and OK when allowed")
    void existingClone(Breach breach) throws Exception {
        breach(gitDir, breach);

        var allowed = operations(ForeignDirectories.ALLOWED, breach).cloneIfMissing(cloneInput());
        Files.writeString(gitDir.resolve("config"), UNREADABLE_CONFIGURATION);
        var refused = operations(ForeignDirectories.REFUSED, breach).cloneIfMissing(cloneInput());
        var read = operations(ForeignDirectories.ALLOWED, breach).cloneIfMissing(cloneInput());

        assertAll(
                () -> assertEquals(GitOutcome.OK, allowed.outcome(), "allowed: " + allowed.detail()),
                () -> assertEquals(refused(gitDir, breach), refused,
                        "refused, naming the path and the rule and no account"),
                () -> assertEquals(GitOutcome.FAILED, read.outcome(),
                        "the configuration is unreadable: the refusal came before it was read"));
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Breach.class)
    @DisplayName("SEC-A-2: a directory that breaks the rule and holds no repository is REFUSED_BY_POLICY before anything in it is read")
    void existingDirectoryThatIsNoRepository(Breach breach) throws Exception {
        Path directory = Files.createDirectory(temp.resolve(TestCommits.name()));
        Files.writeString(directory.resolve(TestCommits.name()), TestCommits.name());
        breach(directory, breach);
        var input = CloneInput.builder().gitDir(directory).url(url()).pushRefSpecs(List.of()).build();

        var refused = operations(ForeignDirectories.REFUSED, breach).cloneIfMissing(input);
        var allowed = operations(ForeignDirectories.ALLOWED, breach).cloneIfMissing(input);

        assertAll(
                () -> assertEquals(refused(directory, breach), refused, "refused before it is told what it holds"),
                () -> assertEquals(GitOutcome.NOT_A_REPOSITORY, allowed.outcome(),
                        "allowed, it is no repository: " + allowed.detail()));
    }

    @Test
    @DisplayName("SEC-A-2: a directory of another account that cannot be listed is REFUSED_BY_POLICY, not FAILED for its listing")
    void unlistableDirectoryOfAnotherAccount() throws Exception {
        Path directory = Files.createDirectory(temp.resolve(TestCommits.name()));
        Files.writeString(directory.resolve(TestCommits.name()), TestCommits.name());
        Set<PosixFilePermission> before = Files.getPosixFilePermissions(directory);
        Files.setPosixFilePermissions(directory, EnumSet.noneOf(PosixFilePermission.class));
        var input = CloneInput.builder().gitDir(directory).url(url()).pushRefSpecs(List.of()).build();
        try {
            assumeFalse(Files.isReadable(directory), "an account that reads every directory cannot show this");

            var refused = operations(ForeignDirectories.REFUSED, Breach.OTHER_ACCOUNT).cloneIfMissing(input);

            assertEquals(refused(directory, Breach.OTHER_ACCOUNT), refused, "refused before it is listed");
        } finally {
            Files.setPosixFilePermissions(directory, before);
        }
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Breach.class)
    @DisplayName("SEC-A-2: an existing cache that breaks the rule is REFUSED_BY_POLICY for initCache and fetchCommit, and OK when allowed")
    void existingCache(Breach breach) throws Exception {
        breach(cache, breach);
        var allowing = operations(ForeignDirectories.ALLOWED, breach);
        var refusing = operations(ForeignDirectories.REFUSED, breach);

        var allowedCache = allowing.initCache(cache);
        var allowedCommit = allowing.fetchCommit(fetchCommitInput());
        Files.writeString(cache.resolve("config"), UNREADABLE_CONFIGURATION);
        var refusedCache = refusing.initCache(cache);
        var refusedCommit = refusing.fetchCommit(fetchCommitInput());
        var readCache = allowing.initCache(cache);
        var readCommit = allowing.fetchCommit(fetchCommitInput());

        assertAll(
                () -> assertEquals(GitResult.ok(cache.toRealPath()), allowedCache, "initCache, allowed"),
                () -> assertEquals(GitResult.ok(commit.name()), allowedCommit, "fetchCommit, allowed"),
                () -> assertEquals(refused(cache, breach), refusedCache, "initCache, refused"),
                () -> assertEquals(refused(cache, breach), refusedCommit, "fetchCommit, refused"),
                () -> assertEquals(GitOutcome.FAILED, readCache.outcome(),
                        "initCache: the refusal came before the configuration was read"),
                () -> assertEquals(GitOutcome.FAILED, readCommit.outcome(),
                        "fetchCommit: the refusal came before the configuration was read"));
    }

    @Test
    @DisplayName("SEC-A-2: the directories the operations create keep the rule, so they are opened again")
    void createdDirectoriesKeepTheRule() {
        var operations = operations(ForeignDirectories.REFUSED, Breach.GROUP_WRITE);
        Path created = temp.resolve(TestCommits.name()).resolve(TestCommits.name() + ".git");

        var first = operations.initCache(created);
        var second = operations.initCache(created);
        var clone = operations.cloneIfMissing(cloneInput());
        var commitResult = operations.fetchCommit(fetchCommitInput());

        assertAll(
                () -> assertEquals(GitResult.ok(created.toRealPath()), first, "the cache is created"),
                () -> assertEquals(first, second, "and opened again"),
                () -> assertEquals(Optional.empty(), OwnDirectory.brokenRule(created, OwnDirectory.FILE_SYSTEM),
                        "the created cache keeps the rule"),
                () -> assertEquals(Optional.empty(), OwnDirectory.brokenRule(gitDir, OwnDirectory.FILE_SYSTEM),
                        "the created clone keeps the rule"),
                () -> assertEquals(GitOutcome.OK, clone.outcome(), "the clone is opened again: " + clone.detail()),
                () -> assertEquals(GitResult.ok(commit.name()), commitResult, "the cache is fetched into"));
    }

    @Test
    @DisplayName("SEC-A-2: an empty directory others may write to is no place for a cache, and one that is missing or empty and kept to its owner is")
    void emptyDirectoryOfTheCache() throws Exception {
        var operations = operations(ForeignDirectories.REFUSED, Breach.OTHERS_WRITE);
        Path open = Files.createDirectory(temp.resolve(TestCommits.name()));
        breach(open, Breach.OTHERS_WRITE);
        Path kept = temp.resolve(TestCommits.name());
        boolean made = OwnDirectory.create(kept);

        var refused = operations.initCache(open);
        var created = operations.initCache(kept);

        try (var entries = Files.list(open)) {
            List<Path> left = entries.toList();
            assertAll(
                    () -> assertEquals(refused(open, Breach.OTHERS_WRITE), refused, "refused"),
                    () -> assertEquals(List.of(), left, "nothing is created in the refused directory"),
                    () -> assertTrue(made, "the other directory is created for its owner"),
                    () -> assertEquals(GitResult.ok(kept.toRealPath()), created, "the cache is created in it"));
        }
    }

    @Test
    @DisplayName("SEC-A-2: a process whose account has no name to compare is refused every existing directory")
    void accountWithoutAName() throws Exception {
        String previous = System.getProperty("user.name");
        System.setProperty("user.name", "no-account-" + TestCommits.name());
        try {
            var rule = OwnDirectory.brokenRule(cache, OwnDirectory.FILE_SYSTEM);

            assertEquals(Optional.of(OwnDirectory.UNKNOWN_ACCOUNT), rule);
        } finally {
            System.setProperty("user.name", previous);
        }
    }

    @Test
    @DisplayName("SEC-A-2: a directory the operations create is its owner's alone from the start, and an existing one is not created")
    void createdForItsOwner() throws Exception {
        Path directory = temp.resolve(TestCommits.name()).resolve(TestCommits.name());
        var expected = EnumSet.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE,
                PosixFilePermission.OWNER_EXECUTE);

        boolean first = OwnDirectory.create(directory);
        boolean second = OwnDirectory.create(directory);
        Path cacheOfTheCall = temp.resolve(TestCommits.name());
        var created = operations(ForeignDirectories.REFUSED, Breach.GROUP_WRITE).initCache(cacheOfTheCall);

        assertAll(
                () -> assertTrue(first, "created with its parent"),
                () -> assertFalse(second, "what exists is not created again"),
                () -> assertEquals(expected, Files.getPosixFilePermissions(directory),
                        "group and others have no permission"),
                () -> assertTrue(created.isOk(), "the cache is created: " + created.detail()),
                () -> assertEquals(expected, Files.getPosixFilePermissions(cacheOfTheCall),
                        "the directory of a created cache is its owner's alone"));
    }
}
