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

import java.io.IOException;
import java.lang.annotation.Annotation;
import java.nio.file.Path;
import java.util.List;
import org.eclipse.jgit.lib.ConfigConstants;
import org.eclipse.jgit.lib.RefStorageFormat;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.lib.StoredConfig;
import org.eclipse.jgit.storage.file.FileRepositoryBuilder;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.jupiter.api.extension.ExtensionContext.Namespace;
import org.junit.jupiter.api.extension.ParameterContext;
import org.junit.jupiter.api.extension.ParameterResolutionException;
import org.junit.jupiter.api.extension.ParameterResolver;
import org.junit.jupiter.api.extension.TestInstantiationAwareExtension.ExtensionContextScope;

/**
 * Resolves a test parameter annotated with {@link LocalRepository}: a new bare repository in a fresh temporary
 * directory, one per annotated parameter. The repository is closed and the directory deleted when the extension
 * context of the test closes, also when the test fails. A constructor parameter of a test class with the default
 * per-method lifecycle is resolved per test method as well. A test class with {@code Lifecycle.PER_CLASS} has one
 * instance, created once in the context of the class, so its constructor fixture lives for the whole class and is
 * cleaned up when the class has run.
 * <p>
 * The extension only resolves parameters that carry {@link LocalRepository}; the parameter type alone never selects
 * it. It is registered by the annotation and needs no {@code @ExtendWith} of its own.
 *
 * @since 0.1
 */
public final class LocalRepositoryExtension implements ParameterResolver {

    /**
     * The namespace under which the cleanup of every resolved parameter is stored; package-private so that a test
     * can read the stored cleanup back.
     */
    static final Namespace NAMESPACE = Namespace.create(LocalRepositoryExtension.class);

    /**
     * Creates the extension; JUnit Jupiter instantiates it for {@link LocalRepository}.
     */
    public LocalRepositoryExtension() {
        // stateless: every resolved parameter keeps its state in the extension context's store
    }

    /**
     * Supports a parameter exactly when it is annotated with {@link LocalRepository}.
     *
     * @param parameterContext the context of the parameter to resolve
     * @param extensionContext the context of the test
     * @return {@code true} when the parameter carries {@link LocalRepository}
     */
    @Override
    public boolean supportsParameter(ParameterContext parameterContext, ExtensionContext extensionContext) {
        return parameterContext.isAnnotated(LocalRepository.class);
    }

    /**
     * Resolves a constructor parameter in the extension context of the test method, so that a constructor fixture of
     * a test class with the default per-method lifecycle is created and cleaned up per test, not once in the class
     * context where the next test's fixture would replace its cleanup. Under {@code Lifecycle.PER_CLASS} Jupiter hands
     * the resolver the context of the test class instead (observed with junit-jupiter-api 6.1.3), so the one
     * constructor fixture lives for the class.
     *
     * @param rootContext the context of the test class
     * @return {@link ExtensionContextScope#TEST_METHOD}
     */
    @Override
    public ExtensionContextScope getTestInstantiationExtensionContextScope(ExtensionContext rootContext) {
        return ExtensionContextScope.TEST_METHOD;
    }

    /**
     * Creates a new bare repository in a fresh temporary directory and registers its cleanup in the extension
     * context's store.
     *
     * @param parameterContext the context of the parameter to resolve
     * @param extensionContext the context of the test
     * @return the new bare repository
     * @throws ParameterResolutionException when the parameter is not of type {@link Repository} or the repository
     *                                      cannot be created
     */
    @Override
    public Object resolveParameter(ParameterContext parameterContext, ExtensionContext extensionContext) {
        requireType(parameterContext, LocalRepository.class, Repository.class);
        var temporary = createBareRepository(LocalRepository.class);
        extensionContext.getStore(NAMESPACE).put(storeKey(parameterContext), temporary);
        return temporary.repository();
    }

    /**
     * Fails unless the parameter is of the type the fixture provides.
     *
     * @param parameterContext the context of the parameter to resolve
     * @param annotation       the qualifier annotation that selected the fixture
     * @param expectedType     the type the fixture provides
     * @throws ParameterResolutionException naming the annotation and the expected type when the type differs
     */
    static void requireType(ParameterContext parameterContext, Class<? extends Annotation> annotation,
            Class<?> expectedType) {
        var actualType = parameterContext.getParameter().getType();
        if (!expectedType.equals(actualType)) {
            throw new ParameterResolutionException("@" + annotation.getSimpleName() + " requires a parameter of type "
                    + expectedType.getName() + ", but " + parameterContext.getParameter().getName() + " is of type "
                    + actualType.getName());
        }
    }

    /**
     * Derives the store key of a parameter: its index, qualified by its executable so that a parameter of a lifecycle
     * method and one of the test method with the same index do not replace each other's cleanup.
     *
     * @param parameterContext the context of the resolved parameter
     * @return the key under which the parameter's cleanup is stored
     */
    static Object storeKey(ParameterContext parameterContext) {
        return List.of(parameterContext.getDeclaringExecutable(), parameterContext.getIndex());
    }

    /**
     * Creates a bare repository in a fresh temporary directory, in the {@code files} reference format whatever the
     * host sets as its default. A repository and a directory created before a failure, an unchecked one included, are
     * closed and deleted again.
     *
     * @param annotation the qualifier annotation the repository is created for, named in a failure
     * @return the repository together with its directory, closed and deleted by {@link TemporaryRepository#close()}
     * @throws ParameterResolutionException when the directory or the repository cannot be created
     */
    static TemporaryRepository createBareRepository(Class<? extends Annotation> annotation) {
        Path directory;
        try {
            directory = TemporaryDirectories.create();
        } catch (IOException e) {
            throw new ParameterResolutionException(
                    "@" + annotation.getSimpleName() + " could not create a temporary directory", e);
        }
        Repository repository = null;
        try {
            // the format is requested: JGit 8.0.0 FileRepository would otherwise take it from the environment variable
            // GIT_DEFAULT_REF_FORMAT or init.defaultRefFormat of the user configuration of the host
            repository = new FileRepositoryBuilder().setGitDir(directory.toFile()).setBare()
                    .setRefStorageFormat(RefStorageFormat.FILES).build();
            repository.create(true);
            keepGarbageCollectionInForeground(repository);
            return new TemporaryRepository(repository, directory);
        }
        // framework code by the owner's decision of 2026-12-07: the extension is JUnit infrastructure, so the rollback
        // must also run for an unchecked failure of JGit
        // cui-rewrite:disable InvalidExceptionUsageRecipe
        catch (IOException | RuntimeException e) {
            var failure = new ParameterResolutionException(
                    "@" + annotation.getSimpleName() + " could not create a bare repository in " + directory, e);
            rollBack(repository, directory, failure);
            throw failure;
        }
    }

    /**
     * Configures a new repository so that no automatic garbage collection writes into its directory after the call
     * that triggered it has returned, which would race the deletion of the directory when the test ends. Checked
     * against JGit 7.8.1:
     * <ul>
     * <li>{@code ReceivePack#service} runs an automatic garbage collection after every push that carried commands,
     * unless {@code receive.autogc} is {@code false}. The repository of an in-process push is opened afresh from this
     * directory ({@code TransportLocal#openPush}), so the setting is saved to the repository's configuration file.</li>
     * <li>{@code FileRepository#autoGC}, which also serves a fetch, a merge and a rebase, hands the collection to
     * {@code GC}'s executor and returns, unless {@code gc.autoDetach} is {@code false}; then it runs in the calling
     * thread and has ended when that call returns.</li>
     * </ul>
     *
     * @param repository the new repository
     * @throws IOException if the configuration file cannot be written
     */
    private static void keepGarbageCollectionInForeground(Repository repository) throws IOException {
        StoredConfig config = repository.getConfig();
        config.setBoolean(ConfigConstants.CONFIG_RECEIVE_SECTION, null, ConfigConstants.CONFIG_KEY_AUTOGC, false);
        config.setBoolean(ConfigConstants.CONFIG_GC_SECTION, null, ConfigConstants.CONFIG_KEY_AUTODETACH, false);
        config.save();
    }

    /**
     * Closes a repository created before a failure and deletes its directory, also when closing fails. A failure to
     * close the repository or to delete the directory is added to the failure being propagated as a suppressed
     * exception, so that it neither skips the deletion nor masks that failure. Package-private so that a test can
     * drive the rollback with a repository double.
     *
     * @param repository the repository created before the failure, or {@code null} when none was constructed
     * @param directory  the directory created for the repository
     * @param failure    the failure that is propagated after the rollback
     */
    static void rollBack(@Nullable Repository repository, Path directory,
            ParameterResolutionException failure) {
        if (repository != null) {
            try {
                repository.close();
            }
            // framework code by the owner's decision of 2026-12-07: an unchecked failure of the closing must not skip
            // the deletion or replace the propagated failure
            // cui-rewrite:disable InvalidExceptionUsageRecipe
            catch (RuntimeException closingFailure) {
                failure.addSuppressed(closingFailure);
            }
        }
        try {
            TemporaryDirectories.delete(directory);
        } catch (IOException deletionFailure) {
            failure.addSuppressed(deletionFailure);
        }
    }

    /**
     * A repository in a temporary directory, stored in the extension context so that JUnit Jupiter closes it after
     * the test. It is both an {@link AutoCloseable} and an {@link ExtensionContext.Store.CloseableResource} with one
     * {@link #close()}, so Jupiter closes it exactly once whether
     * {@code junit.jupiter.extensions.store.close.autocloseable.enabled} is {@code true} or {@code false}.
     *
     * @param repository the repository handed to the test
     * @param directory  the directory of the repository, deleted on {@link #close()}
     */
    // CloseableResource is deprecated, but it is the only store type Jupiter closes while
    // junit.jupiter.extensions.store.close.autocloseable.enabled=false (junit-jupiter-engine 6.1.3,
    // AbstractExtensionContext)
    @SuppressWarnings("deprecation")
    record TemporaryRepository(Repository repository, Path directory)
            implements AutoCloseable, ExtensionContext.Store.CloseableResource {

        /**
         * Closes the repository and deletes its directory, also when closing fails. The first failure is the one
         * thrown: a failure to close the repository is kept, and a failure to delete the directory after it is added
         * to it as a suppressed exception instead of replacing it.
         *
         * @throws IOException if the directory cannot be deleted and the repository was closed
         */
        @Override
        public void close() throws IOException {
            RuntimeException closingFailure = null;
            try {
                repository.close();
            }
            // framework code by the owner's decision of 2026-12-07: an unchecked failure of the closing must not skip
            // the deletion
            // cui-rewrite:disable InvalidExceptionUsageRecipe
            catch (RuntimeException e) {
                closingFailure = e;
            }
            try {
                TemporaryDirectories.delete(directory);
            } catch (IOException deletionFailure) {
                if (closingFailure == null) {
                    throw deletionFailure;
                }
                closingFailure.addSuppressed(deletionFailure);
            }
            if (closingFailure != null) {
                throw closingFailure;
            }
        }
    }
}
