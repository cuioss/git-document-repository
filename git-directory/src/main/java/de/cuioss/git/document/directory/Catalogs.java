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

import java.io.IOException;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitResult;
import de.cuioss.git.document.forms.CatalogResolver;
import de.cuioss.git.document.store.CommitListener;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.StoreWriter;
import de.cuioss.tools.logging.CuiLogger;
import org.eclipse.jgit.lib.Repository;
import org.jspecify.annotations.Nullable;

/**
 * The catalogs of the directory (GDR-DIR-1) as the {@link CatalogResolver} of {@code git-forms}, and the resolution of a
 * catalog reference {@code <catalog>:<id>} to its entry (GDR-DIR-4).
 * <p>
 * {@link #from(Map)} builds the catalogs from the section {@code directory} of the shared configuration map, unattached.
 * {@link #attach(StoreWriter, Repository)} binds them to the writer of the directory's repository and the JGit
 * repository of its bare clone: it reads the tip of {@code main} once and subscribes a {@link CommitListener} to
 * {@code main} that reads the catalogs again whenever the store delivers a new commit of {@code main}. Each read is
 * published whole as an immutable snapshot; a read that fails keeps the previous snapshot and is logged
 * ({@code GIT_DIRECTORY-102}).
 * <p>
 * {@link #resolve(String, String)} reads only the published snapshot, in memory and without a lock, so it is fit to be
 * called inside the save step of the store, as {@link CatalogResolver} requires. Before {@code attach} every read is
 * {@link StoreOutcome#UNAVAILABLE} with the detail {@value #NOT_ATTACHED}. No detail names an id or a value of an entry,
 * and no log names a value of an entry (GDR-NFR-3): an entry file whose name is no id is logged by a fixed text and never
 * by its name, and a refused entry file whose name is an id is logged with its path, which holds that id.
 *
 * @since 0.1
 */
public final class Catalogs implements CatalogResolver {

    /** The detail of a read before {@link #attach(StoreWriter, Repository)}. */
    public static final String NOT_ATTACHED = "directory: not attached";

    private static final CuiLogger LOGGER = new CuiLogger(Catalogs.class);

    /** What a failed read is logged as. */
    private static final String WHAT = "catalogs";

    private final DirectoryConfiguration configuration;

    /** The published snapshot, holding {@code null} until attached; a read is published whole. */
    private final AtomicReference<@Nullable CatalogSnapshot> snapshot = new AtomicReference<>();

    /** The clone the catalogs read; {@code null} until attached. */
    private @Nullable Repository clone;

    /**
     * Runs in {@link #attach(StoreWriter, Repository)} between the subscription and the first read; nothing outside a
     * test, which uses it to move {@code main} in that window.
     */
    private final Runnable afterSubscribe;

    private Catalogs(DirectoryConfiguration configuration, Runnable afterSubscribe) {
        this.configuration = configuration;
        this.afterSubscribe = afterSubscribe;
    }

    /** The default of {@link #afterSubscribe}: nothing runs between the subscription and the first read. */
    private static void nothingAfterSubscribe() {
        // outside a test nothing runs in the window between the subscription and the first read
    }

    /**
     * Builds the catalogs from the configuration, unattached.
     *
     * @param tree the root of the configuration, nested maps keyed by segment, as handed to
     *             {@code StoreConfiguration.from}
     * @return {@link DirectoryOutcome#OK} with the catalogs, or the passed-on {@link StoreOutcome#MALFORMED} naming the
     *         key path and the rule, never a value
     * @throws NullPointerException if {@code tree} is {@code null}
     */
    public static DirectoryResult<Catalogs> from(Map<String, ?> tree) {
        return from(tree, Catalogs::nothingAfterSubscribe);
    }

    /**
     * Builds the catalogs from the configuration, unattached, with what runs in
     * {@link #attach(StoreWriter, Repository)} between the subscription and the first read; the seam of a test that
     * moves {@code main} in that window.
     *
     * @param tree           the root of the configuration
     * @param afterSubscribe what runs after the subscription and before the first read of an attach
     * @return as {@link #from(Map)}
     */
    static DirectoryResult<Catalogs> from(Map<String, ?> tree, Runnable afterSubscribe) {
        Objects.requireNonNull(afterSubscribe, "afterSubscribe");
        StoreResult<DirectoryConfiguration> configuration = DirectoryConfiguration.from(tree);
        if (!configuration.isOk()) {
            return DirectoryResult.passOn(configuration);
        }
        return DirectoryResult.ok(new Catalogs(Objects.requireNonNull(configuration.value()), afterSubscribe));
    }

    /**
     * Attaches the catalogs to the writer of the directory's repository: reads the tip of {@code main} of its clone once,
     * publishes the catalogs, and subscribes to {@code main} so that every new commit of {@code main} the store delivers
     * after a fetch, save or release reads them again. A move of {@code main} that delivers no commit, a rewind or a
     * deletion, does not refresh, so the published catalogs stay until the next commit of {@code main}.
     *
     * @param writer the writer of the repository {@code directory.repository} names
     * @param clone  the JGit repository of the writer's bare clone
     * @return {@link DirectoryOutcome#OK} with the subscription, for the caller to close; the passed-on
     *         {@link StoreOutcome#MALFORMED} with the detail {@code directory.repository: another repository} for a
     *         writer of another alias; the passed-on {@link StoreOutcome#REFUSED} with the detail
     *         {@code directory: already attached} for a second call; or the passed-on outcome of the first read, for
     *         example {@link GitOutcome#FAILED} naming the exception class, an unchecked failure of the first read
     *         included; nothing is subscribed then, no snapshot stays published, every read is
     *         {@link StoreOutcome#UNAVAILABLE} again and a later attach is possible
     * @throws NullPointerException if an argument is {@code null}
     */
    public DirectoryResult<CommitListener.Subscription> attach(StoreWriter writer, Repository clone) {
        Objects.requireNonNull(writer, "writer");
        Objects.requireNonNull(clone, "clone");
        if (!configuration.repository().equals(writer.alias())) {
            return DirectoryResult.passOn(StoreResult.of(StoreOutcome.MALFORMED,
                    DirectoryConfiguration.KEY_REPOSITORY + ": another repository"));
        }
        synchronized (this) {
            if (this.clone != null) {
                return DirectoryResult.passOn(StoreResult.of(StoreOutcome.REFUSED, "directory: already attached"));
            }
            this.clone = clone;
        }
        CommitListener.Subscription subscription = writer.subscribe(MainTip.MAIN, (branch, commitId) -> refresh());
        StoreResult<CatalogSnapshot> first = firstRead();
        if (!first.isOk()) {
            // a commit of main between the subscription and the failed first read may have published a snapshot: a
            // failed attachment leaves no published state, and a read answers as an unattached instance does
            rollBack(subscription);
            return DirectoryResult.passOn(first);
        }
        return DirectoryResult.ok(subscription);
    }

    /**
     * Runs what a test put between the subscription and the first read, then the first read; an unchecked failure is
     * the failed result of the read, so that {@link #attach(StoreWriter, Repository)} rolls back and never throws.
     */
    private StoreResult<CatalogSnapshot> firstRead() {
        try {
            afterSubscribe.run();
            return load();
        } catch (RuntimeException e) {
            return unexpected(e);
        }
    }

    /** Closes the subscription of a failed attachment and resets the clone and the published snapshot. */
    private void rollBack(CommitListener.Subscription subscription) {
        subscription.close();
        synchronized (this) {
            this.clone = null;
            this.snapshot.set(null);
        }
    }

    /** The failed result of an unchecked failure of a read: the class name of the failure, never its text. */
    private static StoreResult<CatalogSnapshot> unexpected(RuntimeException failure) {
        return StoreResult.passOn(GitResult.of(GitOutcome.FAILED, WHAT + ": " + failure.getClass().getSimpleName()));
    }

    /**
     * Reads the catalogs again after a commit of {@code main}; a failure, an unchecked one included, keeps the previous
     * snapshot and is logged.
     */
    private void refresh() {
        StoreResult<CatalogSnapshot> read;
        try {
            read = load();
        } catch (RuntimeException e) {
            read = unexpected(e);
        }
        if (!read.isOk()) {
            LOGGER.warn(GitDirectoryLogMessages.WARN.LOAD_FAILED, configuration.repository(), WHAT, read.detail());
        }
    }

    /**
     * Reads the tip of {@code main} and publishes the catalogs when the tip differs from the published one; the reads of
     * one instance never overlap.
     */
    private synchronized StoreResult<CatalogSnapshot> load() {
        Repository repository = clone;
        if (repository == null) {
            return StoreResult.of(StoreOutcome.UNAVAILABLE, NOT_ATTACHED);
        }
        StoreResult<MainTip> tip = MainTip.read(repository);
        if (!tip.isOk()) {
            return new StoreResult<>(tip.outcome(), null, tip.detail());
        }
        MainTip read = Objects.requireNonNull(tip.value());
        CatalogSnapshot current = snapshot.get();
        if (current != null && Objects.equals(current.commitId(), read.commitId())) {
            return StoreResult.ok(current);
        }
        CatalogSnapshot loaded;
        try {
            loaded = CatalogSnapshot.read(read, configuration, configuration.repository());
        } catch (IOException e) {
            return StoreResult.passOn(GitResult.of(GitOutcome.FAILED, WHAT + ": " + e.getClass().getSimpleName()));
        }
        snapshot.set(loaded);
        LOGGER.info(GitDirectoryLogMessages.INFO.CATALOGS_LOADED, configuration.repository(), loaded.commitId(),
                loaded.catalogCount());
        return StoreResult.ok(loaded);
    }

    /**
     * Tells whether a catalog holds an entry (GDR-DIR-1), from the published snapshot only.
     *
     * @param catalog the name of the catalog
     * @param id      the id of the entry; never logged or named in a detail
     * @return {@link StoreOutcome#OK} with {@code true} for an entry, a retired one included, and {@code false} for an
     *         unknown catalog or entry; {@link StoreOutcome#MALFORMED} for a catalog whose files are unreadable;
     *         {@link StoreOutcome#UNAVAILABLE} with the detail {@value #NOT_ATTACHED} before
     *         {@link #attach(StoreWriter, Repository)}
     * @throws NullPointerException if an argument is {@code null}
     */
    @Override
    public StoreResult<Boolean> resolve(String catalog, String id) {
        Objects.requireNonNull(catalog, "catalog");
        Objects.requireNonNull(id, "id");
        CatalogSnapshot current = snapshot.get();
        if (current == null) {
            return StoreResult.of(StoreOutcome.UNAVAILABLE, NOT_ATTACHED);
        }
        return current.resolve(catalog, id);
    }

    /**
     * Resolves a catalog reference to its entry (GDR-DIR-4), a retired one included, from the published snapshot only.
     *
     * @param reference the reference {@code <catalog>:<id>}, for example {@code role:security-champion}
     * @return {@link DirectoryOutcome#OK} with the entry; the passed-on {@link GitOutcome#NOT_FOUND} for an unknown
     *         catalog or entry; the passed-on {@link StoreOutcome#MALFORMED} for a reference outside
     *         {@code <catalog>:<id>} or a catalog whose files are unreadable; the passed-on
     *         {@link StoreOutcome#UNAVAILABLE} with the detail {@value #NOT_ATTACHED} before
     *         {@link #attach(StoreWriter, Repository)}; no detail names the reference
     * @throws NullPointerException if {@code reference} is {@code null}
     */
    public DirectoryResult<CatalogEntry> entry(String reference) {
        Objects.requireNonNull(reference, "reference");
        CatalogSnapshot current = snapshot.get();
        if (current == null) {
            return DirectoryResult.passOn(StoreResult.of(StoreOutcome.UNAVAILABLE, NOT_ATTACHED));
        }
        return current.entry(reference);
    }

    /**
     * Renders the alias of the directory's repository and the published snapshot, never an entry.
     *
     * @return the rendering
     */
    @Override
    public String toString() {
        return "Catalogs[repository=" + configuration.repository() + ", snapshot=" + snapshot.get() + "]";
    }
}
