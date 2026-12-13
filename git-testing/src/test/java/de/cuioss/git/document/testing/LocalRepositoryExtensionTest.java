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

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.DynamicTest.dynamicTest;

import java.io.File;
import java.io.IOException;
import java.lang.annotation.Annotation;
import java.lang.reflect.Executable;
import java.lang.reflect.Parameter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;
import org.eclipse.jgit.errors.ConfigInvalidException;
import org.eclipse.jgit.internal.storage.dfs.InMemoryRepository;
import org.eclipse.jgit.internal.storage.file.GC;
import org.eclipse.jgit.lib.CommitBuilder;
import org.eclipse.jgit.lib.Config;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.NullProgressMonitor;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.RefUpdate;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.lib.TreeFormatter;
import org.eclipse.jgit.storage.file.FileBasedConfig;
import org.eclipse.jgit.transport.RemoteRefUpdate;
import org.eclipse.jgit.transport.Transport;
import org.eclipse.jgit.transport.URIish;
import org.eclipse.jgit.util.FS;
import org.eclipse.jgit.util.SystemReader;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.TestInfo;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.jupiter.api.extension.ParameterContext;
import org.junit.jupiter.api.extension.ParameterResolutionException;
import org.junit.jupiter.api.extension.ParameterResolver;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.api.parallel.Isolated;

@HermeticGitConfiguration
@DisplayName("Local repository fixture")
class LocalRepositoryExtensionTest {

    /** Directories handed to the tests, asserted gone once the extension's per-test cleanup has run. */
    private static final List<Path> RECEIVED_DIRECTORIES = new CopyOnWriteArrayList<>();

    /** The Jupiter setting that the Surefire execution {@code store-autoclose-off} switches off. */
    private static final String AUTO_CLOSE_SETTING = "junit.jupiter.extensions.store.close.autocloseable.enabled";

    /** The namespace of the plain {@link AutoCloseable} the auto-close test stores. */
    private static final ExtensionContext.Namespace AUTO_CLOSE_NAMESPACE =
            ExtensionContext.Namespace.create(LocalRepositoryExtensionTest.class, "auto-close");

    @RegisterExtension
    static final ParameterResolver EXTENSION_CONTEXT = new ExtensionContextResolver();

    private final LocalRepositoryExtension extension = new LocalRepositoryExtension();

    /** Directories recorded by the running test alone; a fresh instance serves every test. */
    private final Set<Path> recordedByThisTest = ConcurrentHashMap.newKeySet();

    @AfterEach
    void fixtureTestRecordedItsDirectories(TestInfo testInfo) {
        assertEveryFixtureDirectoryRecorded(testInfo, recordedByThisTest, LocalRepository.class);
    }

    @AfterAll
    static void everyDirectoryIsDeleted() {
        assertAll("deleted directories", RECEIVED_DIRECTORIES.stream()
                .map(directory -> () -> assertFalse(Files.exists(directory),
                        "The directory of the repository is deleted after the test: " + directory)));
    }

    /**
     * Tells whether the running test consumes one of the given fixtures, through a parameter of its test method or
     * of a constructor of its test class. The annotations of all parameters are searched, regardless of their index,
     * so that the implicit outer instance of an inner class constructor does not shift them.
     *
     * @param testInfo    the running test
     * @param annotations the qualifier annotations of the fixtures
     * @return {@code true} when a parameter of the test method or of a constructor carries one of the annotations
     */
    @SafeVarargs
    static boolean consumesFixture(TestInfo testInfo, Class<? extends Annotation>... annotations) {
        return fixtureParameterCount(testInfo, annotations) > 0;
    }

    /**
     * Counts the parameters of the running test's method and of the constructors of its test class that carry one of
     * the given fixture annotations, searched as in {@link #consumesFixture(TestInfo, Class[])}.
     *
     * @param testInfo    the running test
     * @param annotations the qualifier annotations of the fixtures
     * @return how many parameters carry one of the annotations
     */
    @SafeVarargs
    static long fixtureParameterCount(TestInfo testInfo, Class<? extends Annotation>... annotations) {
        var executables = new ArrayList<Executable>();
        testInfo.getTestMethod().ifPresent(executables::add);
        testInfo.getTestClass().ifPresent(testClass -> executables.addAll(List.of(testClass.getDeclaredConstructors())));
        var wanted = List.of(annotations);
        return executables.stream()
                .flatMap(executable -> Arrays.stream(executable.getParameterAnnotations()))
                .filter(parameterAnnotations -> Arrays.stream(parameterAnnotations)
                        .anyMatch(annotation -> wanted.contains(annotation.annotationType())))
                .count();
    }

    /**
     * Asserts that a test consuming directory-backed fixtures recorded one distinct directory per fixture parameter,
     * counting only what the running test itself recorded, so that the recordings of another test cannot satisfy it.
     *
     * @param testInfo    the running test
     * @param recorded    the directories the running test recorded
     * @param annotations the qualifier annotations of the directory-backed fixtures
     */
    @SafeVarargs
    static void assertEveryFixtureDirectoryRecorded(TestInfo testInfo, Set<Path> recorded,
            Class<? extends Annotation>... annotations) {
        var expected = fixtureParameterCount(testInfo, annotations);
        if (expected > 0) {
            assertEquals(expected, recorded.size(),
                    "A test consuming directory-backed fixtures records one directory per fixture parameter: "
                            + testInfo.getDisplayName());
        }
    }

    /**
     * Records a directory the running test received, for the per-test guard and for the deletion check after all
     * tests.
     *
     * @param directory the received directory
     */
    private void recordDirectory(Path directory) {
        recordedByThisTest.add(directory);
        RECEIVED_DIRECTORIES.add(directory);
    }

    @Test
    @DisplayName("Should store the cleanup of the very repository it returns")
    @SuppressWarnings("deprecation") // CloseableResource is the store type closed with auto-closing switched off
    void shouldStoreCleanupOfReturnedRepository(ExtensionContext context) throws Exception {
        var declared = new ReflectedParameter(signatureParameter(2), 2);

        var resolved = extension.resolveParameter(declared, context);
        var stored = context.getStore(LocalRepositoryExtension.NAMESPACE)
                .get(LocalRepositoryExtension.storeKey(declared), LocalRepositoryExtension.TemporaryRepository.class);
        recordDirectory(stored.directory());

        assertAll("stored cleanup",
                () -> assertSame(resolved, stored.repository(), "The stored cleanup holds the returned repository"),
                () -> assertEquals(stored.directory(), ((Repository) resolved).getDirectory().toPath(),
                        "The stored cleanup deletes the directory of the returned repository"),
                () -> assertInstanceOf(AutoCloseable.class, stored, "Jupiter closes it with auto-closing on"),
                () -> assertInstanceOf(ExtensionContext.Store.CloseableResource.class, stored,
                        "Jupiter closes it with auto-closing off"));
    }

    @Test
    @DisplayName("Should provide a bare repository in an existing directory")
    void shouldProvideBareRepository(@LocalRepository Repository repository) {
        var directory = repository.getDirectory().toPath();
        recordDirectory(directory);

        assertAll("local repository",
                () -> assertTrue(repository.isBare(), "The repository is bare"),
                () -> assertTrue(Files.isDirectory(directory), "The repository lies in an existing directory"));
    }

    @Test
    @DisplayName("Should provide a distinct repository per annotated parameter")
    void shouldProvideDistinctRepositories(@LocalRepository Repository first, @LocalRepository Repository second) {
        var firstDirectory = first.getDirectory().toPath();
        var secondDirectory = second.getDirectory().toPath();
        recordDirectory(firstDirectory);
        recordDirectory(secondDirectory);

        assertAll("two local repositories",
                () -> assertNotSame(first, second, "Each parameter receives its own repository"),
                () -> assertNotEquals(firstDirectory, secondDirectory, "Each repository has its own directory"));
    }

    /**
     * A test class with the default per-method lifecycle whose constructor receives the fixture: every test gets its
     * own repository, and each one's directory is deleted after its test, asserted by
     * {@link #everyDirectoryIsDeleted()}. The repository is created inside the isolation of
     * {@link HermeticGitConfiguration} on the enclosing class, installed before the construction.
     */
    @Nested
    @DisplayName("Constructor fixture of a per-method test class")
    class ConstructorFixture {

        private final Repository repository;

        private final SystemReader readerOfConstruction;

        ConstructorFixture(@LocalRepository Repository repository) {
            this.repository = repository;
            readerOfConstruction = SystemReader.getInstance();
        }

        @Test
        @DisplayName("Should create the repository inside the hermetic configuration of the test")
        void shouldCreateRepositoryInsideHermeticConfiguration() {
            assertReceivedOwnRepository();
            assertAll("construction inside the isolation",
                    () -> assertInstanceOf(HermeticGitConfigurationExtension.HermeticReader.class,
                            readerOfConstruction, "The isolating reader is installed while the fixture is created"),
                    () -> assertSame(readerOfConstruction, SystemReader.getInstance(),
                            "The test runs with the reader of the construction, not a second one"));
        }

        @Test
        @DisplayName("Should provide the first test its own repository")
        void shouldProvideFirstTestItsRepository() {
            assertReceivedOwnRepository();
        }

        @Test
        @DisplayName("Should provide the second test its own repository")
        void shouldProvideSecondTestItsRepository() {
            assertReceivedOwnRepository();
        }

        private void assertReceivedOwnRepository() {
            var directory = repository.getDirectory().toPath();
            assertFalse(RECEIVED_DIRECTORIES.contains(directory), "No other test received this repository");
            recordDirectory(directory);
            assertTrue(Files.isDirectory(directory), "The repository lies in an existing directory");
        }
    }

    @Test
    @DisplayName("Should not support a Repository parameter without the annotation")
    void shouldNotSupportUnannotatedParameter(ExtensionContext context) throws Exception {
        var unannotated = new ReflectedParameter(signatureParameter(0), 0);

        assertFalse(extension.supportsParameter(unannotated, context),
                "The parameter type alone does not select the fixture");
    }

    @Test
    @DisplayName("Should reject an annotated parameter of another type")
    void shouldRejectAnnotatedParameterOfAnotherType(ExtensionContext context) throws Exception {
        var wrongType = new ReflectedParameter(signatureParameter(1), 1);

        var thrown = assertThrows(ParameterResolutionException.class,
                () -> extension.resolveParameter(wrongType, context));
        assertAll("failure message",
                () -> assertTrue(thrown.getMessage().contains("@LocalRepository"), "The message names the annotation"),
                () -> assertTrue(thrown.getMessage().contains(Repository.class.getName()),
                        "The message names the expected type"));
    }

    /**
     * A creation that fails after the temporary directory exists: the directory is deleted again and the failure
     * names the annotation. JGit reads the user configuration and the platform through its replaceable
     * {@link SystemReader}, so a reader that fails at one of these points drives the failure; it is installed for the
     * one call only, and the class runs isolated from every other test because the reader is global. Both tests go
     * through {@link LocalRepositoryExtension#createBareRepository(Class)} itself, so they observe its wiring to
     * {@link LocalRepositoryExtension#rollBack}: without that call the directory would remain.
     */
    @Nested
    @Isolated
    @DisplayName("Failed creation of the bare repository")
    class FailedCreation {

        private static final String FAILURE_PREFIX = "@LocalRepository could not create a bare repository in ";

        @Test
        @DisplayName("Should delete the directory when the repository cannot be constructed")
        void shouldDeleteDirectoryWhenRepositoryCannotBeConstructed() {
            var thrown = createBareRepositoryWith(new UnreadableUserConfiguration(SystemReader.getInstance()));

            assertAll("failure before the repository exists",
                    () -> assertInstanceOf(IOException.class, thrown.getCause(),
                            "The checked failure of JGit is the cause"),
                    () -> assertInstanceOf(ConfigInvalidException.class, thrown.getCause().getCause(),
                            "JGit reports the unreadable user configuration"),
                    () -> assertFalse(Files.exists(failedDirectory(thrown)), "The temporary directory is deleted"));
        }

        @Test
        @DisplayName("Should delete the directory on an unchecked failure of the creation")
        void shouldDeleteDirectoryOnUncheckedFailureOfCreation() {
            var reader = new FailingPlatformQuery(SystemReader.getInstance());

            var thrown = createBareRepositoryWith(reader);

            assertAll("failure while the repository is created",
                    () -> assertInstanceOf(IllegalStateException.class, thrown.getCause(),
                            "The unchecked failure of JGit is the cause"),
                    () -> assertTrue(reader.failed, "The creation reached the failing platform query"),
                    () -> assertFalse(Files.exists(failedDirectory(thrown)),
                            "The directory, already holding the repository's files, is deleted"));
        }

        private static ParameterResolutionException createBareRepositoryWith(SystemReader reader) {
            var previous = SystemReader.getInstance();
            SystemReader.setInstance(reader);
            try {
                if (reader instanceof FailingPlatformQuery failing) {
                    // armed only now: installing the reader queries the platform itself
                    failing.armed = true;
                }
                return assertThrows(ParameterResolutionException.class,
                        () -> LocalRepositoryExtension.createBareRepository(LocalRepository.class));
            } finally {
                SystemReader.setInstance(previous);
            }
        }

        private static Path failedDirectory(ParameterResolutionException thrown) {
            var message = thrown.getMessage();
            assertTrue(message.startsWith(FAILURE_PREFIX), "The failure names the annotation: " + message);
            return Path.of(message.substring(FAILURE_PREFIX.length()));
        }
    }

    /**
     * A push into a local repository fixture starts no garbage collection that outlives the push. JGit 7.8.1
     * {@code ReceivePack#service} calls {@code autoGc()} after every push that carried commands, unless
     * {@code receive.autogc} is {@code false}; {@code FileRepository#autoGC} runs it in the background unless
     * {@code gc.autoDetach} is {@code false}, and {@code GC#gc} then hands the work to {@code GC}'s executor and
     * returns. That work repacks into {@code objects/pack} while the fixture may already be deleting the directory, the
     * {@code DirectoryNotEmptyException} once seen in the teardown of a test with many pushes. {@code GC#tooManyPacks}
     * starts it when the repository holds more than {@code gc.autopacklimit} (default 50) plus one packs, and every push
     * of the in-process transport adds one pack, so the 52nd push reaches the limit.
     * <p>
     * The test replaces {@code GC}'s executor, which is global, with a strict EasyMock mock that expects no task, so a
     * garbage collection started for any push fails the test instead of running; the class runs isolated for that
     * reason and restores JGit's own executor afterwards.
     */
    @Nested
    @Isolated
    @DisplayName("Garbage collection after a push")
    class GarbageCollectionAfterPush {

        /** JGit's default {@code gc.autopacklimit} plus the one pack it tolerates plus one: the first push to trigger. */
        private static final int PUSHES = 52;

        private static final String BRANCH = "refs/heads/main";

        @Test
        @DisplayName("Should start no background garbage collection when a push exceeds the pack limit")
        void shouldStartNoBackgroundGarbageCollection(@LocalRepository Repository remote,
                @LocalRepository Repository source) throws Exception {
            recordDirectory(remote.getDirectory().toPath());
            recordDirectory(source.getDirectory().toPath());
            var uri = new URIish(remote.getDirectory().toPath().toUri().toString());
            ExecutorService executor = createMock(ExecutorService.class);
            replay(executor);

            GC.setExecutor(executor);
            try {
                ObjectId tip = null;
                for (int push = 0; push < PUSHES; push++) {
                    tip = commitOnto(source, tip, push);
                    assertEquals(RemoteRefUpdate.Status.OK, push(source, uri), "push " + push + " is accepted");
                }
            } finally {
                // null restores JGit's own WorkQueue executor (JGit 7.8.1, GC#setExecutor)
                GC.setExecutor(null);
            }

            var packs = countPacks(remote);
            assertAll("pushes beyond the pack limit",
                    () -> assertEquals(PUSHES, packs, "every push added one pack, so the limit was exceeded"),
                    () -> verify(executor));
        }

        private static ObjectId commitOnto(Repository repository, @Nullable ObjectId parent, int index)
                throws IOException {
            try (ObjectInserter inserter = repository.newObjectInserter()) {
                var tree = new TreeFormatter();
                tree.append("file", FileMode.REGULAR_FILE,
                        inserter.insert(Constants.OBJ_BLOB, ("push " + index).getBytes(StandardCharsets.UTF_8)));
                var commit = new CommitBuilder();
                var ident = new PersonIdent("fixture", "fixture@example.invalid");
                commit.setTreeId(inserter.insert(tree));
                if (parent != null) {
                    commit.setParentId(parent);
                }
                commit.setAuthor(ident);
                commit.setCommitter(ident);
                commit.setMessage("push " + index);
                var id = inserter.insert(commit);
                inserter.flush();
                RefUpdate update = repository.updateRef(BRANCH);
                update.setNewObjectId(id);
                update.setForceUpdate(true);
                var result = update.update();
                assertTrue(result == RefUpdate.Result.NEW || result == RefUpdate.Result.FORCED
                        || result == RefUpdate.Result.FAST_FORWARD, () -> "the source branch is written: " + result);
                return id;
            }
        }

        private static RemoteRefUpdate.Status push(Repository source, URIish uri) throws IOException {
            try (Transport transport = Transport.open(source, uri)) {
                var update = new RemoteRefUpdate(source, BRANCH, BRANCH, true, null, null);
                var result = transport.push(NullProgressMonitor.INSTANCE, List.of(update));
                return result.getRemoteUpdate(BRANCH).getStatus();
            }
        }

        private static long countPacks(Repository repository) throws IOException {
            try (Stream<Path> files = Files.list(repository.getDirectory().toPath().resolve("objects/pack"))) {
                return files.filter(file -> file.getFileName().toString().endsWith(".pack")).count();
            }
        }
    }

    /**
     * The closing of a repository and the deletion of its directory, observed with an EasyMock repository that expects
     * exactly one closing: the cleanup stored for a test and the rollback of a failed creation.
     */
    @Nested
    @DisplayName("Closing of a temporary repository")
    class Closing {

        @Test
        @DisplayName("Should close the repository and delete its directory when the cleanup closes")
        void shouldCloseRepositoryAndDeleteDirectory() throws Exception {
            var repository = repositoryExpectingOneClosing(null);
            var directory = directoryWithContent();

            new LocalRepositoryExtension.TemporaryRepository(repository, directory).close();

            assertAll("closed cleanup",
                    () -> verify(repository),
                    () -> assertFalse(Files.exists(directory), "The directory is deleted"));
        }

        @Test
        @DisplayName("Should delete the directory also when closing the repository fails")
        void shouldDeleteDirectoryWhenClosingFails() throws Exception {
            var closingFailure = new IllegalStateException("The repository cannot be closed");
            var repository = repositoryExpectingOneClosing(closingFailure);
            var directory = directoryWithContent();
            var cleanup = new LocalRepositoryExtension.TemporaryRepository(repository, directory);

            var thrown = assertThrows(IllegalStateException.class, cleanup::close);

            assertAll("cleanup after a failed closing",
                    () -> assertSame(closingFailure, thrown, "The failure of the closing propagates"),
                    () -> verify(repository),
                    () -> assertFalse(Files.exists(directory), "The directory is deleted nevertheless"));
        }

        @Test
        @DisplayName("Should keep the closing failure and suppress the deletion failure when both fail")
        void shouldKeepFirstFailureWhenClosingAndDeletionFail() {
            var closingFailure = new IllegalStateException("The repository cannot be closed");
            var deletionFailure = new IOException("The entries of the directory cannot be read");
            var repository = repositoryExpectingOneClosing(closingFailure);
            var fileSystem = new FailingListingFileSystem(deletionFailure);
            var cleanup = new LocalRepositoryExtension.TemporaryRepository(repository, fileSystem.directory());

            var thrown = assertThrows(IllegalStateException.class, cleanup::close,
                    "The failure of the closing, the first one, is thrown");

            assertAll("cleanup after a failed closing and a failed deletion",
                    () -> assertSame(closingFailure, thrown, "The failure of the closing propagates itself"),
                    () -> assertArrayEquals(new Throwable[]{deletionFailure}, thrown.getSuppressed(),
                            "The failure of the deletion is suppressed on it instead of replacing it"),
                    () -> verify(repository));
        }

        @Test
        @DisplayName("Should propagate the deletion failure when only the deletion fails")
        void shouldPropagateDeletionFailureWhenClosingSucceeds() {
            var deletionFailure = new IOException("The entries of the directory cannot be read");
            var repository = repositoryExpectingOneClosing(null);
            var fileSystem = new FailingListingFileSystem(deletionFailure);
            var cleanup = new LocalRepositoryExtension.TemporaryRepository(repository, fileSystem.directory());

            var thrown = assertThrows(IOException.class, cleanup::close, "The failure of the deletion is thrown");

            assertAll("cleanup after a failed deletion",
                    () -> assertSame(deletionFailure, thrown, "The failure of the deletion propagates itself"),
                    () -> assertEquals(0, thrown.getSuppressed().length, "Nothing is suppressed on it"),
                    () -> verify(repository));
        }

        @Test
        @DisplayName("Should close the repository and delete its directory on the rollback of a failed creation")
        void shouldCloseRepositoryAndDeleteDirectoryOnRollBack() throws Exception {
            var repository = repositoryExpectingOneClosing(null);
            var directory = directoryWithContent();
            var failure = new ParameterResolutionException("The creation failed");

            LocalRepositoryExtension.rollBack(repository, directory, failure);

            assertAll("rolled back creation",
                    () -> verify(repository),
                    () -> assertFalse(Files.exists(directory), "The directory is deleted"),
                    () -> assertEquals(0, failure.getSuppressed().length,
                            "The closing and the deletion add no suppressed failure"));
        }

        @Test
        @DisplayName("Should delete the directory and keep the propagated failure when closing fails on the rollback")
        void shouldDeleteDirectoryWhenClosingFailsOnRollBack() throws Exception {
            var closingFailure = new IllegalStateException("The repository cannot be closed");
            var repository = repositoryExpectingOneClosing(closingFailure);
            var directory = directoryWithContent();
            var failure = new ParameterResolutionException("The creation failed");

            assertDoesNotThrow(() -> LocalRepositoryExtension.rollBack(repository, directory, failure),
                    "The failure of the closing does not replace the failure being propagated");

            assertAll("rolled back creation after a failed closing",
                    () -> verify(repository),
                    () -> assertFalse(Files.exists(directory), "The directory is deleted nevertheless"),
                    () -> assertArrayEquals(new Throwable[]{closingFailure}, failure.getSuppressed(),
                            "The failure of the closing is suppressed on the propagated failure"));
        }

        private static Path directoryWithContent() throws IOException {
            var directory = TemporaryDirectories.create();
            Files.writeString(directory.resolve("HEAD"), "ref: refs/heads/main\n");
            return directory;
        }
    }

    /**
     * The setting of the second Surefire execution {@code store-autoclose-off} of {@code git-testing/pom.xml}, under
     * which the fixtures must clean up as well. A plain {@link AutoCloseable}, which Jupiter closes only with the
     * setting on, is stored in the context of a test factory; {@link #plainCloseablesFollowTheSetting()} checks after
     * the class that Jupiter closed it exactly when the setting the run received is on, so the setting is observed as
     * applied by Jupiter, not only as a string. One run cannot tell which Surefire execution it is; that the second
     * execution receives the setting was shown once by requiring the value closed in both executions, which failed in
     * {@code store-autoclose-off} alone.
     * <p>
     * The check is this nested class's own {@code @AfterAll}, not one of the outer class: it runs only when the test
     * factory of this class was selected, and after Jupiter closed the store of the factory's context, so a run that
     * selects another test alone is not failed by a value it never stored.
     */
    @Nested
    @DisplayName("Store auto-close setting of the run")
    class AutoCloseSetting {

        /** Plain {@link AutoCloseable} values stored by the test factory, checked after this class. */
        private static final List<PlainCloseable> PLAIN_CLOSEABLES = new CopyOnWriteArrayList<>();

        @AfterAll
        static void plainCloseablesFollowTheSetting() {
            assertAll("plain AutoCloseable values stored by the test factory",
                    () -> assertEquals(1, PLAIN_CLOSEABLES.size(), "The test factory stored one plain AutoCloseable"),
                    () -> assertAll(PLAIN_CLOSEABLES.stream()
                            .map(closeable -> () -> assertEquals(closeable.autoClosing(), closeable.closed().get(),
                                    "Jupiter closes a plain AutoCloseable exactly when auto-closing is on: "
                                            + closeable))));
        }

        @TestFactory
        @DisplayName("Should run with the auto-close setting the Surefire execution configures")
        Stream<DynamicTest> shouldReceiveAutoCloseSetting(ExtensionContext context) {
            var setting = context.getConfigurationParameter(AUTO_CLOSE_SETTING);
            var autoClosing = setting.map(Boolean::parseBoolean).orElse(true);
            var closeable = new PlainCloseable(autoClosing, new AtomicBoolean());
            context.getStore(AUTO_CLOSE_NAMESPACE).put(PlainCloseable.class, closeable);
            PLAIN_CLOSEABLES.add(closeable);
            var name = "auto-closing " + (autoClosing ? "on" : "off") + " (" + AUTO_CLOSE_SETTING + "="
                    + setting.orElse("unset") + ")";
            return Stream.of(dynamicTest(name, () -> assertTrue(setting.isEmpty() || "false".equals(setting.get()),
                    "The run either keeps the default or receives exactly the value false: " + setting)));
        }
    }

    /**
     * A store value that is an {@link AutoCloseable} only, not a {@code CloseableResource}, so Jupiter closes it only
     * while {@code junit.jupiter.extensions.store.close.autocloseable.enabled} is on.
     *
     * @param autoClosing whether the run received auto-closing on
     * @param closed      set when Jupiter closes the value
     */
    record PlainCloseable(boolean autoClosing, AtomicBoolean closed) implements AutoCloseable {

        @Override
        public void close() {
            closed.set(true);
        }
    }

    /**
     * A repository mock in replay state that expects exactly one {@code close()} and, when given a failure, throws it
     * from that call. Only the closing is expected: any other call on the mock fails the test.
     *
     * @param closingFailure the failure the closing throws, or {@code null} for a closing that succeeds
     * @return the mock; {@code verify(mock)} states that it was closed once
     */
    static InMemoryRepository repositoryExpectingOneClosing(@Nullable RuntimeException closingFailure) {
        InMemoryRepository repository = createMock(InMemoryRepository.class);
        repository.close();
        if (closingFailure == null) {
            expectLastCall().once();
        } else {
            expectLastCall().andThrow(closingFailure).once();
        }
        replay(repository);
        return repository;
    }

    /**
     * A system reader whose user configuration cannot be loaded, so that JGit fails to construct the repository.
     */
    static final class UnreadableUserConfiguration extends SystemReader.Delegate {

        UnreadableUserConfiguration(SystemReader delegate) {
            super(delegate);
        }

        @Override
        public FileBasedConfig openUserConfig(Config parent, FS fs) {
            return new FileBasedConfig(parent, new File("unreadable-gitconfig"), fs) {

                @Override
                public void load() throws ConfigInvalidException {
                    throw new ConfigInvalidException("The user configuration is unreadable");
                }

                @Override
                public boolean isOutdated() {
                    return true;
                }
            };
        }
    }

    /**
     * A system reader whose platform query fails once armed, which JGit asks while it creates the repository's files.
     */
    static final class FailingPlatformQuery extends SystemReader.Delegate {

        volatile boolean armed;

        volatile boolean failed;

        FailingPlatformQuery(SystemReader delegate) {
            super(delegate);
        }

        @Override
        public boolean isMacOS() {
            if (armed) {
                failed = true;
                throw new IllegalStateException("The platform cannot be queried");
            }
            return super.isMacOS();
        }
    }

    /**
     * Supplies the reflected parameters for the direct calls of the extension; never invoked.
     *
     * @param unannotated a repository parameter without the annotation
     * @param wrongType   an annotated parameter of a type the fixture does not provide
     * @param declared    an annotated repository parameter, resolved directly
     */
    @SuppressWarnings("unused")
    static void signature(Repository unannotated, @LocalRepository String wrongType,
            @LocalRepository Repository declared) {
        // only the parameters are read, by reflection
    }

    static Parameter signatureParameter(int index) throws NoSuchMethodException {
        return LocalRepositoryExtensionTest.class
                .getDeclaredMethod("signature", Repository.class, String.class, Repository.class)
                .getParameters()[index];
    }

    /**
     * A parameter context over a reflected method parameter, for calling an extension directly.
     *
     * @param parameter the reflected parameter
     * @param index     its index in the declaring method
     */
    record ReflectedParameter(Parameter parameter, int index) implements ParameterContext {

        @Override
        public Parameter getParameter() {
            return parameter;
        }

        @Override
        public int getIndex() {
            return index;
        }

        @Override
        public Optional<Object> getTarget() {
            return Optional.empty();
        }
    }

    /**
     * Hands the test its own extension context, so that the direct calls of the extension run against a real one.
     */
    static final class ExtensionContextResolver implements ParameterResolver {

        @Override
        public boolean supportsParameter(ParameterContext parameterContext, ExtensionContext extensionContext) {
            return parameterContext.getParameter().getType() == ExtensionContext.class;
        }

        @Override
        public Object resolveParameter(ParameterContext parameterContext, ExtensionContext extensionContext) {
            return extensionContext;
        }
    }
}
