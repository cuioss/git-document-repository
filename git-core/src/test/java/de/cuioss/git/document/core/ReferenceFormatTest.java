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
import org.eclipse.jgit.lib.Config;
import org.eclipse.jgit.lib.ConfigConstants;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.storage.file.FileBasedConfig;
import org.eclipse.jgit.storage.file.FileRepositoryBuilder;
import org.eclipse.jgit.util.FS;
import org.eclipse.jgit.util.SystemReader;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * The reference format of the repositories the operations create (GDR-CORE-1). JGit 8.0.0 {@code FileRepository}
 * takes the format of a repository it creates from the environment variable {@code GIT_DEFAULT_REF_FORMAT} or, without
 * it, from {@code init.defaultRefFormat} of the user configuration, unless its builder requests one. A reader standing
 * in for the host sets one of the two to {@code reftable}; every test first shows that a repository JGit creates
 * without a requested format follows it, so the setting it then creates against is one that takes effect. The class
 * runs isolated because the reader is global. Names are generated; the names of git's files, sections and keys are
 * git's vocabulary and kept as literals.
 */
@Isolated
@HermeticGitConfiguration
@EnableGeneratorController
@DisplayName("JGitRepositoryOperations: the reference format of a created repository")
class ReferenceFormatTest {

    /** The value of both host settings: the format the operations must not take over. */
    private static final String REFTABLE = ConfigConstants.CONFIG_REF_STORAGE_REFTABLE;

    /** The directory JGit 8.0.0 {@code FileReftableDatabase} keeps the tables of a reftable repository in. */
    private static final String REFTABLE_DIRECTORY = "reftable";

    /** The two host settings JGit 8.0.0 {@code FileRepository.defaultRefStorageFormat} reads. */
    enum HostSetting {

        /** The environment variable {@code GIT_DEFAULT_REF_FORMAT}. */
        ENVIRONMENT_VARIABLE,

        /** {@code init.defaultRefFormat} of the user configuration. */
        USER_CONFIGURATION
    }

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

    /** Installs a reader of a host with the given setting at {@code reftable}, on top of the one installed. */
    private void installHost(HostSetting setting) throws IOException {
        installHost(setting, Map.of());
    }

    /** As {@link #installHost(HostSetting)}, with further environment variables of the host. */
    private void installHost(HostSetting setting, Map<String, String> environment) throws IOException {
        Path userConfiguration = temp.resolve(TestCommits.name() + ".gitconfig");
        Files.writeString(userConfiguration, "[init]\n\tdefaultRefFormat = " + REFTABLE + "\n");
        SystemReader.setInstance(new SystemReader.Delegate(previous) {

            @Override
            public String getenv(String variable) {
                if (environment.containsKey(variable)) {
                    return environment.get(variable);
                }
                if (Constants.GIT_DEFAULT_REF_FORMAT_KEY.equals(variable)) {
                    // the variable of the machine the test runs on would decide before the user configuration
                    return setting == HostSetting.ENVIRONMENT_VARIABLE ? REFTABLE : null;
                }
                return super.getenv(variable);
            }

            @Override
            public FileBasedConfig openUserConfig(Config parent, FS fs) {
                return setting == HostSetting.USER_CONFIGURATION
                        ? new FileBasedConfig(parent, userConfiguration.toFile(), fs)
                        : super.openUserConfig(parent, fs);
            }
        });
    }

    /** Creates a bare repository as JGit does without a requested format, and returns its git directory. */
    private Path createdByJGitAlone() throws IOException {
        Path gitDir = temp.resolve(TestCommits.name() + ".git");
        try (Repository repository = new FileRepositoryBuilder().setGitDir(gitDir.toFile()).setBare().build()) {
            repository.create(true);
        }
        return gitDir;
    }

    private static boolean isReftable(Path gitDir) throws IOException {
        try (Repository repository = new FileRepositoryBuilder().setGitDir(gitDir.toFile()).setMustExist(true)
                     .build()) {
            boolean configured = REFTABLE.equals(repository.getConfig().getString(
                    ConfigConstants.CONFIG_EXTENSIONS_SECTION, null, ConfigConstants.CONFIG_KEY_REF_STORAGE));
            boolean tables = Files.isDirectory(gitDir.resolve(REFTABLE_DIRECTORY));
            assertEquals(configured, tables, "the configuration and the layout name the same format");
            return configured;
        }
    }

    /** Asserts the {@code files} layout of a git directory: version 0, no extension, loose references, no tables. */
    private static void assertFilesFormat(Path gitDir, String created) throws IOException {
        try (Repository repository = new FileRepositoryBuilder().setGitDir(gitDir.toFile()).setMustExist(true)
                     .build()) {
            Config config = repository.getConfig();
            assertAll(created,
                    () -> assertNull(config.getString(ConfigConstants.CONFIG_EXTENSIONS_SECTION, null,
                            ConfigConstants.CONFIG_KEY_REF_STORAGE), "no reference storage extension is configured"),
                    () -> assertEquals(0, config.getInt(ConfigConstants.CONFIG_CORE_SECTION,
                            ConfigConstants.CONFIG_KEY_REPO_FORMAT_VERSION, -1), "the repository format version is 0"),
                    () -> assertFalse(Files.exists(gitDir.resolve(REFTABLE_DIRECTORY)), "no table directory exists"),
                    () -> assertTrue(Files.isDirectory(gitDir.resolve(Constants.R_HEADS)),
                            "refs/heads is the directory of loose references, not the blocker file of a reftable"));
        }
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(HostSetting.class)
    @DisplayName("GDR-CORE-1: init creates the files format with a host setting at reftable")
    void init(HostSetting setting) throws Exception {
        installHost(setting);
        assertTrue(isReftable(createdByJGitAlone()), "the host setting takes effect on a repository JGit creates");
        Path root = temp.resolve(TestCommits.name());
        String branch = TestCommits.name();

        var created = operations.init(root, branch);

        assertAll(
                () -> assertEquals(GitOutcome.OK, created.outcome(), "init succeeds"),
                () -> assertEquals(branch, Objects.requireNonNull(created.value()).branch(),
                        "HEAD points to the initial branch"),
                () -> assertEquals("ref: " + Constants.R_HEADS + branch + "\n",
                        Files.readString(root.resolve(Constants.DOT_GIT).resolve(Constants.HEAD)),
                        "HEAD is the symbolic reference file of the files format"),
                () -> assertFilesFormat(root.resolve(Constants.DOT_GIT), "the repository of init"));
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(HostSetting.class)
    @DisplayName("GDR-CORE-1: a config file in the git directory leaves the format of a new common directory at files")
    void commonDirectoryDecides(HostSetting setting) throws Exception {
        Path common = Files.createDirectory(temp.resolve(TestCommits.name() + ".common"));
        installHost(setting);
        assertTrue(isReftable(createdByJGitAlone()), "the host setting takes effect on a repository JGit creates");
        Path root = temp.resolve(TestCommits.name());
        Path gitDir = root.resolve(Constants.DOT_GIT);
        Files.createDirectories(gitDir);
        // the file by which a git directory names its common directory (JGit 8.0.0 FS.getCommonDir)
        Files.writeString(gitDir.resolve("commondir"), common + "\n");
        // JGit 8.0.0 FileRepository reads the configuration of the common directory, so this file decides nothing
        Files.writeString(gitDir.resolve(Constants.CONFIG), "");

        var created = operations.init(root, TestCommits.name());

        assertAll(
                () -> assertEquals(GitOutcome.OK, created.outcome(), "init succeeds"),
                () -> assertFilesFormat(common, "the common directory of the repository of init"));
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(HostSetting.class)
    @DisplayName("GDR-CORE-1: the clone is created in the files format with a host setting at reftable")
    void cloneIfMissing(HostSetting setting, @Remote LocalRemote remote) throws Exception {
        String ref = GitIdentity.branchRef(TestCommits.name());
        ObjectId commit = TestCommits.commitOn(remote.repository(), ref);
        installHost(setting);
        assertTrue(isReftable(createdByJGitAlone()), "the host setting takes effect on a repository JGit creates");
        Path gitDir = temp.resolve(TestCommits.name() + ".git");

        var cloned = operations.cloneIfMissing(
                CloneInput.builder().gitDir(gitDir).url(remote.uri().toString()).pushRefSpecs(List.of()).build());

        assertAll(
                () -> assertEquals(GitOutcome.OK, cloned.outcome(), "the clone succeeds"),
                () -> assertFilesFormat(gitDir, "the clone"),
                () -> {
                    try (Repository clone = new FileRepositoryBuilder().setGitDir(gitDir.toFile()).setMustExist(true)
                                 .build()) {
                        assertEquals(commit, Objects.requireNonNull(clone.exactRef(ref)).getObjectId(),
                                "the clone holds the mirrored branch");
                    }
                });
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(HostSetting.class)
    @DisplayName("GDR-CORE-1: the cache repository is created in the files format with a host setting at reftable")
    void initCache(HostSetting setting) throws Exception {
        installHost(setting);
        assertTrue(isReftable(createdByJGitAlone()), "the host setting takes effect on a repository JGit creates");
        Path cache = temp.resolve(TestCommits.name() + ".git");

        var created = operations.initCache(cache);

        assertAll(
                () -> assertEquals(GitOutcome.OK, created.outcome(), "the cache repository is created"),
                () -> assertFilesFormat(cache, "the cache repository"));
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(HostSetting.class)
    @DisplayName("GDR-CORE-1: an existing repository of the reftable format is opened as it is, also by init and the cache")
    void existingReftableUnchanged(HostSetting setting) throws Exception {
        installHost(setting);
        Path bare = createdByJGitAlone();
        Path root = temp.resolve(TestCommits.name());
        try (Repository repository = new FileRepositoryBuilder().setWorkTree(root.toFile()).build()) {
            repository.create(false);
        }
        Path gitDir = root.resolve(Constants.DOT_GIT);
        assertTrue(isReftable(bare) && isReftable(gitDir), "the host setting created both in the reftable format");

        var opened = operations.open(root);
        var initialised = operations.init(root, TestCommits.name());
        var cache = operations.initCache(bare);

        assertAll(
                () -> assertEquals(GitOutcome.OK, opened.outcome(), "open opens a reftable repository"),
                () -> assertEquals(GitOutcome.OK, initialised.outcome(), "init opens the repository at its root"),
                () -> assertEquals(opened.value(), initialised.value(), "init reports the facts open reports"),
                () -> assertEquals(GitOutcome.OK, cache.outcome(), "the cache opens the repository at its path"),
                () -> assertTrue(isReftable(gitDir), "the repository with a working tree keeps its format"),
                () -> assertTrue(isReftable(bare), "the bare repository keeps its format"));
    }
}
