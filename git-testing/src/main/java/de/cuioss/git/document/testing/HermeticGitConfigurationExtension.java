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

import java.nio.file.Path;
import org.eclipse.jgit.lib.Config;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.storage.file.FileBasedConfig;
import org.eclipse.jgit.util.FS;
import org.eclipse.jgit.util.SystemReader;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.extension.AfterEachCallback;
import org.junit.jupiter.api.extension.BeforeEachCallback;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.jupiter.api.extension.ExtensionContext.Namespace;
import org.junit.jupiter.api.extension.TestInstanceFactoryContext;
import org.junit.jupiter.api.extension.TestInstancePreConstructCallback;

/**
 * Installs, for each test method, a JGit {@link SystemReader} that delegates to the reader installed before but opens
 * an empty user, system and JGit configuration, answers no XDG configuration directory, so the global ignore file
 * {@code git/ignore} below it is not read, and hides the environment variable {@code GIT_DEFAULT_REF_FORMAT}, and
 * restores the previous reader after the test method (checked against
 * JGit 8.0.0: {@code SystemReader.Delegate} forwards host name, environment, properties and clock calls and inherits
 * the rest, such as {@code getLocale}, from {@code SystemReader}; {@code SystemReader.setInstance} replaces the JVM-wide
 * reader). It is registered by {@link HermeticGitConfiguration}, whose documentation states its limits.
 * <p>
 * For a test class with the per-method lifecycle the reader is installed before the test instance is constructed, so a
 * constructor fixture is created inside the isolation (checked against JUnit Jupiter 6.1.3): the extension asks for a
 * test-method scoped context ({@code TestInstantiationAwareExtension.getTestInstantiationExtensionContextScope}), and
 * {@code TestMethodTestDescriptor.prepare} creates the instance with the {@code MethodExtensionContext} that
 * {@code beforeEach} and {@code afterEach} receive later. {@code ClassBasedTestDescriptor.instantiateTestClass} calls
 * {@link TestInstancePreConstructCallback} before it resolves the constructor parameters and invokes the constructor,
 * and {@code NestedClassTestDescriptor} constructs the enclosing instances first, with the same context and the
 * extensions registered for the enclosing class. Under the {@code PER_CLASS} lifecycle the callback receives the
 * context of the class and does nothing.
 *
 * @since 0.1
 */
public final class HermeticGitConfigurationExtension
        implements TestInstancePreConstructCallback, BeforeEachCallback, AfterEachCallback {

    /** The namespace under which the reader installed before a test is stored until it is restored. */
    private static final Namespace NAMESPACE = Namespace.create(HermeticGitConfigurationExtension.class);

    /**
     * Creates the extension; JUnit Jupiter instantiates it for {@link HermeticGitConfiguration}.
     */
    public HermeticGitConfigurationExtension() {
        // stateless: the previous reader is kept in the extension context's store
    }

    /**
     * Asks for the context of the test method while a test instance is constructed, so the reader installed for the
     * construction is the one {@link #afterEach(ExtensionContext)} restores. Under the {@code PER_CLASS} lifecycle
     * JUnit Jupiter 6.1.3 supplies the context of the class nevertheless.
     *
     * @param rootContext the root context
     * @return {@link ExtensionContextScope#TEST_METHOD}
     */
    @Override
    public ExtensionContextScope getTestInstantiationExtensionContextScope(ExtensionContext rootContext) {
        return ExtensionContextScope.TEST_METHOD;
    }

    /**
     * Installs the isolating reader before the instance of a test class with the per-method lifecycle is constructed,
     * unless it is already installed for the test method (the enclosing instance of a nested class was constructed
     * first). A context without a test method, that of a class under the {@code PER_CLASS} lifecycle, is left alone.
     *
     * @param factoryContext the class about to be constructed
     * @param context        the context of the test method, or of the class under {@code PER_CLASS}
     */
    @Override
    public void preConstructTestInstance(TestInstanceFactoryContext factoryContext, ExtensionContext context) {
        if (context.getTestMethod().isPresent()) {
            install(context);
        }
    }

    /**
     * Stores the current reader and installs the isolating one in its place, unless the reader was already installed
     * for this test method before its instance was constructed.
     *
     * @param context the context of the test method
     */
    @Override
    public void beforeEach(ExtensionContext context) {
        install(context);
    }

    /**
     * Restores the reader that was installed before the test method, provided {@link #beforeEach(ExtensionContext)}
     * or {@link #preConstructTestInstance(TestInstanceFactoryContext, ExtensionContext)} stored one; it restores it
     * once, however often the reader was requested. Jupiter calls this method also when an earlier
     * {@code BeforeEachCallback} failed and this extension's {@code beforeEach} never ran; the store then holds no
     * reader and the installed one is left as it is, because JGit 8.0.0 {@code SystemReader.setInstance(null)} would
     * install JGit's default reader and discard a reader an enclosing fixture installed.
     *
     * @param context the context of the test method
     */
    @Override
    public void afterEach(ExtensionContext context) {
        Previous previous = context.getStore(NAMESPACE).remove(context.getUniqueId(), Previous.class);
        if (previous != null) {
            previous.close();
        }
    }

    /**
     * Installs the isolating reader once per context: the reader found installed is stored under the context's unique
     * id, a key of this context alone, so a value stored for an enclosing context is never taken for it.
     */
    private static void install(ExtensionContext context) {
        var store = context.getStore(NAMESPACE);
        if (store.get(context.getUniqueId(), Previous.class) == null) {
            var previous = SystemReader.getInstance();
            store.put(context.getUniqueId(), new Previous(previous));
            SystemReader.setInstance(new HermeticReader(previous));
        }
    }

    /**
     * The reader installed before the isolation. {@link HermeticGitConfigurationExtension#afterEach(ExtensionContext)}
     * removes it from the store and restores it; when the test method ends before its {@code afterEach}, because the
     * construction of its instance failed or the test was skipped after the construction, Jupiter closes the store and
     * {@link #close()} restores it then. It is both an {@link AutoCloseable} and an
     * {@link ExtensionContext.Store.CloseableResource}, so Jupiter closes it whatever
     * {@code junit.jupiter.extensions.store.close.autocloseable.enabled} says.
     *
     * @param reader the reader to restore
     */
    // CloseableResource is deprecated, but it is the only store type Jupiter closes while
    // junit.jupiter.extensions.store.close.autocloseable.enabled=false (junit-jupiter-engine 6.1.3,
    // AbstractExtensionContext)
    @SuppressWarnings("deprecation")
    record Previous(SystemReader reader) implements AutoCloseable, ExtensionContext.Store.CloseableResource {

        /** Installs the stored reader again. */
        @Override
        public void close() {
            SystemReader.setInstance(reader);
        }
    }

    /**
     * A reader that opens an empty user, system and JGit configuration, answers no XDG configuration directory, hides
     * the environment variable {@code GIT_DEFAULT_REF_FORMAT} and delegates every other call.
     */
    static final class HermeticReader extends SystemReader.Delegate {

        HermeticReader(SystemReader delegate) {
            super(delegate);
        }

        /**
         * Hides the default reference format of the host: JGit 8.0.0 {@code FileRepository} reads
         * {@code GIT_DEFAULT_REF_FORMAT} through this method before it reads {@code init.defaultRefFormat} of the user
         * configuration, so the empty user configuration alone would not keep a repository a test creates from
         * following the host. Every other variable is read from the reader installed before.
         */
        @Override
        public @Nullable String getenv(String variable) {
            return Constants.GIT_DEFAULT_REF_FORMAT_KEY.equals(variable) ? null : super.getenv(variable);
        }

        /**
         * Answers no XDG configuration directory, so the global ignore file of the host is not read: JGit 8.0.0
         * {@code WorkingTreeIterator.RootIgnoreNode.load} reads {@code git/ignore} below this directory when
         * {@code core.excludesFile} is unset, which the empty configurations guarantee, and its
         * {@code loadRulesFromDefaultFile} skips the file for {@code null}. The other callers of JGit 8.0.0,
         * {@code SystemReader.Default.openUserConfig} and {@code openJGitConfig}, are replaced by this reader.
         */
        @Override
        public @Nullable Path getXdgConfigDirectory(FS fileSystem) {
            return null;
        }

        @Override
        public FileBasedConfig openUserConfig(Config parent, FS fs) {
            return empty(parent, fs);
        }

        @Override
        public FileBasedConfig openSystemConfig(Config parent, FS fs) {
            return empty(parent, fs);
        }

        @Override
        public FileBasedConfig openJGitConfig(Config parent, FS fs) {
            return empty(parent, fs);
        }

        /**
         * An empty configuration backed by no file, as JGit 8.0.0 opens the system configuration when
         * {@code GIT_CONFIG_NOSYSTEM} is set: loading reads nothing and it is never outdated.
         */
        private static FileBasedConfig empty(Config parent, FS fs) {
            return new FileBasedConfig(parent, null, fs) {

                @Override
                public void load() {
                    // nothing to read: the configuration stays empty
                }

                @Override
                public boolean isOutdated() {
                    return false;
                }
            };
        }
    }
}
