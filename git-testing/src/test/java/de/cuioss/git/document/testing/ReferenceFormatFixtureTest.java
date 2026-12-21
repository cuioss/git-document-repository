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
package de.cuioss.git.document.testing;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.TypedGenerator;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.lang.annotation.Annotation;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;
import org.eclipse.jgit.lib.Config;
import org.eclipse.jgit.lib.ConfigConstants;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.storage.file.FileBasedConfig;
import org.eclipse.jgit.storage.file.FileRepositoryBuilder;
import org.eclipse.jgit.util.FS;
import org.eclipse.jgit.util.SystemReader;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The reference format of the repositories the fixtures create. JGit 8.0.0 {@code FileRepository} takes the format of
 * a repository it creates from the environment variable {@code GIT_DEFAULT_REF_FORMAT} or, without it, from
 * {@code init.defaultRefFormat} of the user configuration, unless its builder requests one. A reader standing in for
 * the host sets one of the two to {@code reftable}; every test first shows that a repository JGit creates without a
 * requested format follows it. The class runs isolated because the reader is global. The names of git's files,
 * sections and keys are git's vocabulary and kept as literals.
 */
@Isolated
@EnableGeneratorController
@DisplayName("Reference format of the fixture repositories")
class ReferenceFormatFixtureTest {

    /** The value of both host settings: the format the fixtures must not take over. */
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

    /** The annotations whose fixture creates a repository on disk, each with each host setting. */
    static Stream<Arguments> fixturesAndSettings() {
        return Stream.<Class<? extends Annotation>>of(LocalRepository.class, Remote.class)
                .flatMap(fixture -> Stream.of(HostSetting.values()).map(setting -> Arguments.of(fixture, setting)));
    }

    private final TypedGenerator<String> distinctTexts = GitGenerators.distinctTexts();

    @TempDir
    Path temp;

    private SystemReader previous;

    @BeforeEach
    void rememberReader() {
        previous = SystemReader.getInstance();
    }

    @AfterEach
    void restoreReader() {
        SystemReader.setInstance(previous);
    }

    /** A reader of a host with the given setting at {@code reftable}, delegating to the reader installed before. */
    private SystemReader host(HostSetting setting) throws IOException {
        Path userConfiguration = Files.createTempFile(temp, "host", ".gitconfig");
        Files.writeString(userConfiguration, "[init]\n\tdefaultRefFormat = " + REFTABLE + "\n");
        return new SystemReader.Delegate(previous) {

            @Override
            public String getenv(String variable) {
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
        };
    }

    /** Creates a bare repository as JGit does without a requested format and reports whether it is a reftable. */
    private boolean jgitAloneCreatesReftable() throws IOException {
        Path gitDir = Files.createTempDirectory(temp, "jgit-alone");
        try (Repository repository = new FileRepositoryBuilder().setGitDir(gitDir.toFile()).setBare().build()) {
            repository.create(true);
            return isReftable(repository);
        }
    }

    private static boolean isReftable(Repository repository) {
        return REFTABLE.equals(repository.getConfig().getString(ConfigConstants.CONFIG_EXTENSIONS_SECTION, null,
                ConfigConstants.CONFIG_KEY_REF_STORAGE));
    }

    @ParameterizedTest(name = "@{0} with {1}")
    @MethodSource("fixturesAndSettings")
    @DisplayName("Should create the fixture repository in the files format with a host setting at reftable")
    void shouldCreateFilesFormat(Class<? extends Annotation> fixture, HostSetting setting) throws Exception {
        SystemReader.setInstance(host(setting));
        assertTrue(jgitAloneCreatesReftable(), "The host setting takes effect on a repository JGit creates");

        try (var temporary = LocalRepositoryExtension.createBareRepository(fixture)) {
            Repository repository = temporary.repository();
            Path gitDir = temporary.directory();

            assertAll("the repository of the fixture",
                    () -> assertFalse(isReftable(repository), "No reference storage extension is configured"),
                    () -> assertEquals(0, repository.getConfig().getInt(ConfigConstants.CONFIG_CORE_SECTION,
                            ConfigConstants.CONFIG_KEY_REPO_FORMAT_VERSION, -1), "The repository format version is 0"),
                    () -> assertFalse(Files.exists(gitDir.resolve(REFTABLE_DIRECTORY)), "No table directory exists"),
                    () -> assertTrue(Files.isDirectory(gitDir.resolve(Constants.R_HEADS)),
                            "refs/heads is the directory of loose references"));
        }
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(HostSetting.class)
    @DisplayName("Should hide both host settings from a repository JGit creates under the isolating reader")
    void shouldHideHostSettingUnderIsolation(HostSetting setting) throws Exception {
        SystemReader host = host(setting);
        SystemReader.setInstance(host);
        assertTrue(jgitAloneCreatesReftable(), "The host setting takes effect on a repository JGit creates");

        SystemReader.setInstance(new HermeticGitConfigurationExtension.HermeticReader(host));

        assertFalse(jgitAloneCreatesReftable(),
                "Inside the isolation a repository JGit creates does not follow the host setting");
    }

    @Test
    @DisplayName("Should hide GIT_DEFAULT_REF_FORMAT only, forwarding every other environment variable")
    void shouldHideTheFormatVariableOnly() {
        String otherVariable = distinctTexts.next();
        String otherValue = distinctTexts.next();
        var host = new SystemReader.Delegate(previous) {

            @Override
            public String getenv(String variable) {
                if (Constants.GIT_DEFAULT_REF_FORMAT_KEY.equals(variable)) {
                    return REFTABLE;
                }
                return otherVariable.equals(variable) ? otherValue : super.getenv(variable);
            }
        };

        var hermetic = new HermeticGitConfigurationExtension.HermeticReader(host);

        assertAll(
                () -> assertNull(hermetic.getenv(Constants.GIT_DEFAULT_REF_FORMAT_KEY),
                        "The format variable of the host is hidden"),
                () -> assertEquals(otherValue, hermetic.getenv(otherVariable),
                        "Another variable is read from the reader installed before"));
    }
}
