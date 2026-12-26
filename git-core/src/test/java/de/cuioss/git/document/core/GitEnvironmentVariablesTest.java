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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;


import de.cuioss.git.document.core.RepositoryOperations.CloneInput;
import de.cuioss.git.document.testing.HermeticGitConfiguration;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.storage.file.FileRepositoryBuilder;
import org.eclipse.jgit.util.SystemReader;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;

/**
 * The Git variables of the environment that name a directory (GDR-CORE-1, GDR-CORE-3, GDR-CORE-8):
 * {@code GIT_OBJECT_DIRECTORY}, {@code GIT_COMMON_DIR} and {@code GIT_DIR}, which JGit 8.0.0
 * {@code BaseRepositoryBuilder.readEnvironment} applies to a repository whose builder reads the environment. Git
 * exports them to the hooks it runs, so a service started from one inherits them. A reader standing in for the host
 * sets one of them; {@code init}, {@code cloneIfMissing} and {@code initCache} work on the directory the call names,
 * and the repository the variable names is not changed.
 * <p>
 * The class runs isolated because the reader is global. Names are generated; the names of git's files and variables
 * are git's vocabulary.
 */
@Isolated
@HermeticGitConfiguration
@EnableGeneratorController
@DisplayName("JGitRepositoryOperations: Git variables of the environment that name a directory")
class GitEnvironmentVariablesTest {

    private static final String OBJECTS = "objects";

    @TempDir
    Path temp;

    private SystemReader previous;

    private JGitRepositoryOperations operations;

    @BeforeEach
    void createOperations() {
        previous = SystemReader.getInstance();
        operations = new JGitRepositoryOperations(RemotePolicy.localOnly());
    }

    @AfterEach
    void restoreReader() {
        SystemReader.setInstance(previous);
    }

    /** Installs a reader of a host with the given variables, on top of the one installed. */
    private void installEnvironment(Map<String, String> environment) {
        SystemReader.setInstance(new SystemReader.Delegate(previous) {

            @Override
            public String getenv(String variable) {
                return environment.containsKey(variable) ? environment.get(variable) : super.getenv(variable);
            }
        });
    }

    /** Creates another bare repository with one branch, and returns it open. */
    private Repository otherRepository() throws IOException {
        Path gitDir = temp.resolve(TestCommits.name() + ".other.git");
        Repository repository = new FileRepositoryBuilder().setGitDir(gitDir.toFile()).setBare().build();
        repository.create(true);
        return repository;
    }

    private static @Nullable ObjectId tip(Path gitDir, String ref) throws IOException {
        try (Repository repository = new FileRepositoryBuilder().setGitDir(gitDir.toFile()).setMustExist(true)
                     .build()) {
            var found = repository.exactRef(ref);
            return found == null ? null : found.getObjectId();
        }
    }

    private CloneInput cloneInput(Path gitDir, LocalRemote remote) {
        return CloneInput.builder().gitDir(gitDir).url(remote.uri().toString()).pushRefSpecs(List.of()).build();
    }

    @Test
    @DisplayName("CORE-A-9: with GIT_OBJECT_DIRECTORY set, a clone is complete at the directory the call names, and a later call opens it")
    void cloneWithObjectDirectory(@Remote LocalRemote remote) throws Exception {
        String ref = GitIdentity.branchRef(TestCommits.name());
        ObjectId commit = TestCommits.commitOn(remote.repository(), ref);
        Path elsewhere = temp.resolve(TestCommits.name() + ".objects");
        Path gitDir = temp.resolve(TestCommits.name() + ".git");
        installEnvironment(Map.of(Constants.GIT_OBJECT_DIRECTORY_KEY, elsewhere.toString()));

        var cloned = operations.cloneIfMissing(cloneInput(gitDir, remote));
        SystemReader.setInstance(previous);
        var again = operations.cloneIfMissing(cloneInput(gitDir, remote));

        assertAll(
                () -> assertEquals(GitOutcome.OK, cloned.outcome(), "the clone succeeds; detail: " + cloned.detail()),
                () -> assertTrue(Files.isDirectory(gitDir.resolve(OBJECTS)), "the clone holds its own objects"),
                () -> assertFalse(Files.exists(elsewhere), "the directory the variable names is not created"),
                () -> assertEquals(commit, tip(gitDir, ref), "the clone holds the mirrored branch"),
                () -> assertEquals(GitOutcome.OK, again.outcome(),
                        "the next call without the variable opens the clone; detail: " + again.detail()));
    }

    @Test
    @DisplayName("CORE-A-9: with GIT_OBJECT_DIRECTORY naming an existing directory, initCache creates the cache at its path")
    void cacheWithObjectDirectory() throws Exception {
        Path elsewhere = Files.createDirectory(temp.resolve(TestCommits.name() + ".objects"));
        Path cache = temp.resolve(TestCommits.name() + ".git");
        installEnvironment(Map.of(Constants.GIT_OBJECT_DIRECTORY_KEY, elsewhere.toString()));

        var created = operations.initCache(cache);

        assertAll(
                () -> assertEquals(GitOutcome.OK, created.outcome(), "the cache is created"),
                () -> assertTrue(Files.isDirectory(cache.resolve(OBJECTS)), "the cache holds its own objects"),
                () -> assertTrue(Files.exists(cache.resolve(Constants.CONFIG)), "the cache holds its configuration"),
                () -> {
                    try (var entries = Files.list(elsewhere)) {
                        assertEquals(List.of(), entries.toList(), "the directory the variable names is unchanged");
                    }
                });
    }

    @Test
    @DisplayName("CORE-A-9: with GIT_COMMON_DIR set, a clone does not run inside the repository the variable names")
    void cloneWithCommonDirectory(@Remote LocalRemote remote) throws Exception {
        String ref = GitIdentity.branchRef(TestCommits.name());
        ObjectId remoteCommit = TestCommits.commitOn(remote.repository(), ref);
        Path other;
        ObjectId otherCommit;
        String otherConfiguration;
        try (Repository repository = otherRepository()) {
            other = repository.getDirectory().toPath();
            otherCommit = TestCommits.commitOn(repository, ref);
            otherConfiguration = Files.readString(other.resolve(Constants.CONFIG));
        }
        Path gitDir = temp.resolve(TestCommits.name() + ".git");
        installEnvironment(Map.of(Constants.GIT_COMMON_DIR_KEY, other.toString()));

        var cloned = operations.cloneIfMissing(cloneInput(gitDir, remote));

        assertAll(
                () -> assertEquals(GitOutcome.OK, cloned.outcome(), "the clone succeeds; detail: " + cloned.detail()),
                () -> assertEquals(otherCommit, tip(other, ref), "the branch of the other repository is unchanged"),
                () -> assertEquals(otherConfiguration, Files.readString(other.resolve(Constants.CONFIG)),
                        "the configuration of the other repository is unchanged"),
                () -> assertEquals(remoteCommit, tip(gitDir, ref), "the clone holds the mirrored branch"),
                () -> assertEquals(gitDir.toRealPath(), Objects.requireNonNull(cloned.value()).commonDir(),
                        "the clone is its own common directory"));
    }

    @Test
    @DisplayName("CORE-A-9: with GIT_DIR set, init creates the repository at the root the call names")
    void initWithGitDirectory() throws Exception {
        Path other;
        try (Repository repository = otherRepository()) {
            other = repository.getDirectory().toPath();
        }
        Path root = Files.createDirectory(temp.resolve(TestCommits.name()));
        String branch = TestCommits.name();
        installEnvironment(Map.of(Constants.GIT_DIR_KEY, other.toString()));

        var created = operations.init(root, branch);

        assertAll(
                () -> assertEquals(GitOutcome.OK, created.outcome(), "init succeeds"),
                () -> assertEquals(root.resolve(Constants.DOT_GIT).toRealPath(),
                        Objects.requireNonNull(created.value()).gitDir(), "the repository lies at the root"),
                () -> assertEquals(branch, Objects.requireNonNull(created.value()).branch(),
                        "HEAD points to the initial branch"),
                () -> assertNull(tip(other, Constants.R_HEADS + branch), "the other repository is not touched"));
    }

    @Test
    @DisplayName("CORE-A-9: GIT_WORK_TREE and GIT_INDEX_FILE change nothing of a created repository either")
    void otherDirectoryVariables() throws Exception {
        Path elsewhere = Files.createDirectory(temp.resolve(TestCommits.name() + ".elsewhere"));
        Path root = temp.resolve(TestCommits.name());
        installEnvironment(Map.of(Constants.GIT_WORK_TREE_KEY, elsewhere.toString(),
                Constants.GIT_INDEX_FILE_KEY, elsewhere.resolve("index").toString()));

        var created = operations.init(root, TestCommits.name());

        var info = Objects.requireNonNull(created.value(), "init succeeds");
        try (Repository repository = new FileRepositoryBuilder().setWorkTree(root.toFile()).setMustExist(true)
                     .build()) {
            assertAll(
                    () -> assertEquals(root.toRealPath(), info.worktreeRoot(), "the working tree is the root"),
                    () -> assertEquals(root.resolve(Constants.DOT_GIT).toRealPath(), info.gitDir(),
                            "the git directory lies below the root"),
                    () -> assertEquals(root.toRealPath(), repository.getWorkTree().toPath().toRealPath(),
                            "the repository at the root has the root as its working tree"),
                    () -> {
                        try (var entries = Files.list(elsewhere)) {
                            assertEquals(List.of(), entries.toList(), "the named directory is unchanged");
                        }
                    });
        }
    }
}
