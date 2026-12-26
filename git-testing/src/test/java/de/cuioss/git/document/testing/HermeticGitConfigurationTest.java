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
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.git.document.testing.LocalRepositoryExtensionTest.ExtensionContextResolver;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import org.easymock.EasyMock;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.errors.GitAPIException;
import org.eclipse.jgit.lib.Config;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.storage.file.FileBasedConfig;
import org.eclipse.jgit.util.FS;
import org.eclipse.jgit.util.SystemReader;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.jupiter.api.extension.ParameterResolver;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.api.extension.TestInstanceFactoryContext;
import org.junit.jupiter.api.extension.TestInstantiationAwareExtension;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;

/**
 * The isolation from the git configuration of the host. A reader standing in for the host opens a user configuration
 * from a temporary file holding {@code http.followRedirects=false}; the extension is driven directly around it, so the
 * test controls what the host would set. The class runs isolated because the reader is global.
 */
@Isolated
@DisplayName("Hermetic git configuration")
class HermeticGitConfigurationTest {

    private static final String SECTION = "http";

    private static final String NAME = "followRedirects";

    @RegisterExtension
    static final ParameterResolver EXTENSION_CONTEXT = new ExtensionContextResolver();

    private final HermeticGitConfigurationExtension extension = new HermeticGitConfigurationExtension();

    @Test
    @DisplayName("Should hide a user setting of the host while the test runs and restore the previous reader after it")
    void shouldHideUserSettingAndRestorePreviousReader(ExtensionContext context, @TempDir Path home)
            throws Exception {
        var userConfiguration = home.resolve("gitconfig");
        Files.writeString(userConfiguration, "[" + SECTION + "]\n\t" + NAME + " = false\n");
        var original = SystemReader.getInstance();
        var host = new HostUserConfiguration(original, userConfiguration.toFile());
        SystemReader.setInstance(host);
        try {
            assertEquals("false", userSetting(), "The reader of the host opens the user setting");
            var hostRepository = LocalRepositoryExtension.createBareRepository(LocalRepository.class);
            try (hostRepository) {
                assertEquals("false", hostRepository.repository().getConfig().getString(SECTION, null, NAME),
                        "A repository opened on the host inherits the user setting");
            }

            extension.beforeEach(context);
            try {
                var hermetic = SystemReader.getInstance();
                var isolatedRepository = LocalRepositoryExtension.createBareRepository(LocalRepository.class);
                try (isolatedRepository) {
                    assertAll("inside the isolation",
                            () -> assertInstanceOf(HermeticGitConfigurationExtension.HermeticReader.class, hermetic,
                                    "The isolating reader is installed"),
                            () -> assertNull(userSetting(), "The user setting of the host is hidden"),
                            () -> assertTrue(hermetic.getUserConfig().getSections().isEmpty(),
                                    "The user configuration is empty"),
                            () -> assertTrue(hermetic.getSystemConfig().getSections().isEmpty(),
                                    "The system configuration is empty"),
                            () -> assertTrue(hermetic.getJGitConfig().getSections().isEmpty(),
                                    "The JGit configuration is empty"),
                            () -> assertNull(isolatedRepository.repository().getConfig()
                                            .getString(SECTION, null, NAME),
                                    "A repository opened inside the isolation does not see the user setting"),
                            () -> assertEquals(host.getHostname(), hermetic.getHostname(),
                                    "Every other call is delegated to the previous reader"));
                }
            } finally {
                extension.afterEach(context);
            }

            assertAll("after the isolation",
                    () -> assertSame(host, SystemReader.getInstance(), "The previous reader is restored"),
                    () -> assertEquals("false", userSetting(), "The user setting of the host is read again"));
        } finally {
            SystemReader.setInstance(original);
        }
    }

    @Test
    @DisplayName("Should keep the global ignore file of the host out, so a file of its pattern is untracked")
    void shouldKeepHostIgnoreFileOut(ExtensionContext context, @TempDir Path host) throws Exception {
        var extensionOfPattern = GitGenerators.distinctTexts().next();
        var file = GitGenerators.distinctTexts().next() + "." + extensionOfPattern;
        var ignoreFile = Files.createDirectories(host.resolve("xdg").resolve("git")).resolve("ignore");
        Files.writeString(ignoreFile, "*." + extensionOfPattern + "\n");
        var root = Files.createDirectories(host.resolve("tree"));
        Git.init().setDirectory(root.toFile()).call().close();
        Files.writeString(root.resolve(file), "content\n");
        var original = SystemReader.getInstance();
        SystemReader.setInstance(new HostIgnoreFile(original, host));
        try {
            var onHost = untracked(root);

            extension.beforeEach(context);
            Set<String> isolated;
            try {
                isolated = untracked(root);
            } finally {
                extension.afterEach(context);
            }

            assertAll("the global ignore file of the host",
                    () -> assertEquals(Set.of(), onHost, "The reader of the host reads it: the file is ignored"),
                    () -> assertEquals(Set.of(file), isolated,
                            "Inside the isolation it does not count: the file is untracked"));
        } finally {
            SystemReader.setInstance(original);
        }
    }

    @Test
    @DisplayName("Should leave the installed reader untouched when no setup stored a previous one")
    void shouldLeaveReaderUntouchedWithoutSetup(ExtensionContext context) {
        var original = SystemReader.getInstance();
        // the reader of an enclosing fixture; this extension's beforeEach never ran, as after a failed earlier callback
        var enclosing = new SystemReader.Delegate(original);
        SystemReader.setInstance(enclosing);
        try {
            extension.afterEach(context);

            assertSame(enclosing, SystemReader.getInstance(),
                    "Without a stored reader the installed one is kept, never replaced by JGit's default");
        } finally {
            SystemReader.setInstance(original);
        }
    }

    @Test
    @DisplayName("Should install the reader before the construction once, keep it for the test and restore it once")
    void shouldInstallBeforeConstructionOnceAndRestoreOnce(ExtensionContext context) {
        var original = SystemReader.getInstance();
        var host = new SystemReader.Delegate(original);
        SystemReader.setInstance(host);
        try {
            extension.preConstructTestInstance(factoryContext(), context);
            var beforeConstruction = SystemReader.getInstance();
            extension.preConstructTestInstance(factoryContext(), context);
            var enclosingConstructed = SystemReader.getInstance();
            extension.beforeEach(context);
            var beforeEach = SystemReader.getInstance();
            extension.afterEach(context);
            var afterEach = SystemReader.getInstance();
            extension.afterEach(context);

            assertAll("one isolation from the construction to the end of the test",
                    () -> assertInstanceOf(HermeticGitConfigurationExtension.HermeticReader.class, beforeConstruction,
                            "The isolating reader is installed before the instance is constructed"),
                    () -> assertSame(beforeConstruction, enclosingConstructed,
                            "A second construction in the same test, a nested instance, installs no second reader"),
                    () -> assertSame(beforeConstruction, beforeEach,
                            "beforeEach keeps the reader installed for the construction"),
                    () -> assertSame(host, afterEach, "afterEach restores the reader installed before"),
                    () -> assertSame(host, SystemReader.getInstance(), "A second afterEach restores nothing more"));
        } finally {
            SystemReader.setInstance(original);
        }
    }

    @Test
    @DisplayName("Should install nothing before a construction in the context of a class, as under PER_CLASS")
    void shouldInstallNothingForClassContext(ExtensionContext context) {
        var original = SystemReader.getInstance();
        var host = new SystemReader.Delegate(original);
        SystemReader.setInstance(host);
        try {
            var classContext = context.getParent().orElseThrow();

            extension.preConstructTestInstance(factoryContext(), classContext);

            assertAll("construction in the context of a class",
                    () -> assertTrue(classContext.getTestMethod().isEmpty(), "The context names no test method"),
                    () -> assertSame(host, SystemReader.getInstance(), "The reader installed before stays"));
        } finally {
            SystemReader.setInstance(original);
        }
    }

    @Test
    @DisplayName("Should ask for the context of the test method while an instance is constructed")
    void shouldAskForTestMethodScope(ExtensionContext context) {
        assertEquals(TestInstantiationAwareExtension.ExtensionContextScope.TEST_METHOD,
                extension.getTestInstantiationExtensionContextScope(context.getRoot()),
                "The construction receives the context that beforeEach and afterEach receive");
    }

    @Test
    @DisplayName("Should restore the stored reader when Jupiter closes the store without an afterEach")
    // deprecation: CloseableResource is the store type closed with auto-closing switched off.
    // java:S2093: the test closes the stored value in the middle of the block and asserts the state after that
    // close, so a try-with-resources would close it only after the assertions and remove what the test proves.
    @SuppressWarnings({"deprecation", "java:S2093"})
    void shouldRestoreReaderWhenStoreCloses() {
        var original = SystemReader.getInstance();
        var host = new SystemReader.Delegate(original);
        try {
            var previous = new HermeticGitConfigurationExtension.Previous(host);

            previous.close();

            assertAll("closed store value",
                    () -> assertSame(host, SystemReader.getInstance(), "The stored reader is installed again"),
                    () -> assertInstanceOf(ExtensionContext.Store.CloseableResource.class, previous,
                            "Jupiter closes it with auto-closing off"));
        } finally {
            SystemReader.setInstance(original);
        }
    }

    private static TestInstanceFactoryContext factoryContext() {
        TestInstanceFactoryContext factoryContext = EasyMock.niceMock(TestInstanceFactoryContext.class);
        EasyMock.replay(factoryContext);
        return factoryContext;
    }

    private static String userSetting() throws Exception {
        return SystemReader.getInstance().getUserConfig().getString(SECTION, null, NAME);
    }

    /**
     * A test class under the annotation: the isolating reader is installed for its {@code @BeforeEach} methods and
     * its test methods.
     */
    @Nested
    @HermeticGitConfiguration
    @DisplayName("Test class annotated with @HermeticGitConfiguration")
    class Annotated {

        private SystemReader readerBeforeEach;

        @BeforeEach
        void captureReader() {
            readerBeforeEach = SystemReader.getInstance();
        }

        @Test
        @DisplayName("Should run the test and its @BeforeEach methods with empty user, system and JGit configurations")
        void shouldRunWithEmptyConfigurations() {
            var reader = SystemReader.getInstance();

            assertAll("annotated test",
                    () -> assertInstanceOf(HermeticGitConfigurationExtension.HermeticReader.class, reader,
                            "The isolating reader is installed for the test method"),
                    () -> assertSame(reader, readerBeforeEach,
                            "The @BeforeEach method ran with the same isolating reader"),
                    () -> assertTrue(reader.getUserConfig().getSections().isEmpty(),
                            "The user configuration is empty"),
                    () -> assertTrue(reader.getSystemConfig().getSections().isEmpty(),
                            "The system configuration is empty"),
                    () -> assertTrue(reader.getJGitConfig().getSections().isEmpty(),
                            "The JGit configuration is empty"));
        }
    }

    /**
     * A test class under the annotation with the default per-method lifecycle whose constructor receives a fixture:
     * the fixture is created, and the constructor runs, inside the isolation the test method then runs in.
     */
    @Nested
    @HermeticGitConfiguration
    @DisplayName("Per-method test class with a constructor fixture under @HermeticGitConfiguration")
    class AnnotatedConstructor {

        private final SystemReader readerOfConstruction;

        private final String userSettingOfConstruction;

        AnnotatedConstructor(@LocalRepository Repository repository) {
            readerOfConstruction = SystemReader.getInstance();
            userSettingOfConstruction = repository.getConfig().getString(SECTION, null, NAME);
        }

        @Test
        @DisplayName("Should construct the instance and create its constructor fixture inside the isolation")
        void shouldConstructInsideIsolation() {
            var reader = SystemReader.getInstance();

            assertAll("construction under the annotation",
                    () -> assertInstanceOf(HermeticGitConfigurationExtension.HermeticReader.class,
                            readerOfConstruction, "The isolating reader is installed while the constructor runs"),
                    () -> assertSame(readerOfConstruction, reader,
                            "The test method runs with the reader of the construction, not a second one"),
                    () -> assertNull(userSettingOfConstruction,
                            "The constructor fixture reads no user setting of the host"));
        }
    }

    /** The untracked paths of the working tree at a root, read through a repository opened for the call. */
    private static Set<String> untracked(Path root) throws IOException, GitAPIException {
        try (Git git = Git.open(root.toFile())) {
            return git.status().call().getUntracked();
        }
    }

    /**
     * A reader standing in for a host with a global ignore file: its XDG configuration directory is {@code xdg} below
     * the given directory, and its user and system configuration are files there that do not exist, so no
     * {@code core.excludesFile} of the machine keeps JGit 8.0.0 {@code WorkingTreeIterator} from reading
     * {@code git/ignore} below that directory.
     */
    static final class HostIgnoreFile extends SystemReader.Delegate {

        private final Path host;

        HostIgnoreFile(SystemReader delegate, Path host) {
            super(delegate);
            this.host = host;
        }

        @Override
        public @Nullable String getenv(String variable) {
            return Constants.XDG_CONFIG_HOME.equals(variable) ? host.resolve("xdg").toString()
                    : super.getenv(variable);
        }

        @Override
        public FileBasedConfig openUserConfig(Config parent, FS fs) {
            return new FileBasedConfig(parent, host.resolve("user.gitconfig").toFile(), fs);
        }

        @Override
        public FileBasedConfig openSystemConfig(Config parent, FS fs) {
            return new FileBasedConfig(parent, host.resolve("system.gitconfig").toFile(), fs);
        }
    }

    /** A reader standing in for the host: its user configuration is the given file. */
    static final class HostUserConfiguration extends SystemReader.Delegate {

        private final File userConfiguration;

        HostUserConfiguration(SystemReader delegate, File userConfiguration) {
            super(delegate);
            this.userConfiguration = userConfiguration;
        }

        @Override
        public FileBasedConfig openUserConfig(Config parent, FS fs) {
            return new FileBasedConfig(parent, userConfiguration, fs);
        }
    }
}
