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
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitResult;
import de.cuioss.git.document.forms.CatalogResolver;
import de.cuioss.git.document.store.CommitListener;
import de.cuioss.git.document.store.Finder;
import de.cuioss.git.document.store.SaveStep;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.StoreWriter;
import de.cuioss.git.document.store.TagCatalog;
import de.cuioss.tools.logging.CuiLogger;
import org.eclipse.jgit.lib.Repository;
import org.jspecify.annotations.Nullable;

/**
 * The catalogs of the directory (GDR-DIR-1) as the {@link CatalogResolver} of {@code git-forms}, the resolution of a
 * catalog reference {@code catalogs/<catalog>/<id>} to its entry (GDR-DIR-4), and the catalog search (GDR-DIR-14): a
 * {@link Finder} of catalog entries over {@link CatalogQuery}.
 * <p>
 * {@link #find(CatalogQuery)} lists the entries of one catalog in the catalog's declared order, so an application can
 * offer them for picking, also restricted by the tags the entries themselves hold (GDR-DIR-15);
 * {@link #texts(String)} returns the catalog's own name and description, and
 * {@link #tagCatalogs()} the declarations of the tag catalogs of the configuration (GDR-DIR-11).
 * <p>
 * {@link #from(Map)} builds the catalogs from the section {@code directory} of the shared configuration map, unattached.
 * {@link #attach(StoreWriter, Repository)} binds them to the writer of the directory's repository and the JGit
 * repository of its bare clone: it reads the tip of {@code main} once and subscribes a {@link CommitListener} to
 * {@code main} that reads the catalogs again whenever the store delivers a new commit of {@code main}. Each read is
 * published whole as an immutable snapshot and reuses every catalog of the previous snapshot whose files are unchanged.
 * A read that fails marks the catalogs stale and is logged ({@code GIT_DIRECTORY-102}): while stale every read answers
 * {@link StoreOutcome#UNAVAILABLE} with the detail {@value #STALE} and no data of the previous snapshot is served; the
 * previous snapshot is kept only for the reuse by the next read, and the next successful read of {@code main} clears
 * the mark. A read fails as a result when the tip or a blob of it cannot be read; any other exception of a read
 * propagates unchanged, out of {@code attach} after its rollback and out of the {@link CommitListener} to the caller of
 * the fetch, save or finalize that delivered the commit; the read after a commit marks the catalogs stale before the
 * exception leaves, so the previous snapshot is never served as current. Closing the subscription {@code attach}
 * returns detaches the catalogs, so they can be attached again.
 * <p>
 * {@link #resolve(String, String)} reads only the published snapshot, in memory and without a lock, so it is fit to be
 * called inside the save step of the store, as {@link CatalogResolver} requires. Before {@code attach} every read is
 * {@link StoreOutcome#UNAVAILABLE} with the detail {@value #NOT_ATTACHED}. No detail names an id or a value of an entry,
 * and no log names a value of an entry (GDR-NFR-3): an entry file whose name is no id is logged by a fixed text and never
 * by its name, and a refused entry file whose name is an id is logged with its path, which holds that id.
 * <p>
 * {@link #saveStep()} returns the validating check of a catalog save, which refuses before the commit what the read
 * would refuse or leave out.
 *
 * @since 0.1
 */
public final class Catalogs implements CatalogResolver, Finder<CatalogEntry, CatalogQuery> {

    /**
     * The end of the detail of a writer whose alias has a path: the catalogs and the persons lie at the root of
     * their repository.
     */
    static final String WITH_PATH = ": an alias with a path";

    /** The detail of a read before {@link #attach(StoreWriter, Repository)}. */
    public static final String NOT_ATTACHED = "directory: not attached";

    /** The detail of a read after the last read of {@code main} failed. */
    public static final String STALE = "directory: stale, the last read of main failed";

    /**
     * The detail of an attach whose clone is not the repository {@link StoreWriter#repository()} returns for the
     * writer; it names no value.
     */
    static final String FOREIGN_CLONE = "directory: not the writer's clone";

    /** The detail of a search or a read of texts that names no catalog of the configuration. */
    public static final String NO_CATALOG = CatalogSnapshot.NO_CATALOG;

    /** The detail of a search in a catalog whose files are unreadable. */
    public static final String UNREADABLE = CatalogSnapshot.UNREADABLE;

    /** The position of the text criterion of a query, the prefix of the detail of its refusal. */
    static final String TEXT_POSITION = "text: ";

    private static final CuiLogger LOGGER = new CuiLogger(Catalogs.class);

    /** What a failed read is logged as. */
    private static final String WHAT = "catalogs";

    /** The name of the argument that names a catalog, for the null checks. */
    private static final String CATALOG_ARGUMENT = "catalog";

    private final DirectoryConfiguration configuration;

    /** The detail of a stale mark for commits of main the store could not read; it names no commit. */
    private static final String MAIN_UNREAD = MainTip.MAIN + ": new commits were not read";

    /** The published state, holding {@code null} until attached; a read is published whole. */
    private final AtomicReference<@Nullable Published> state = new AtomicReference<>();

    /**
     * The writer of the current attachment, which tells whether the clone lacks {@code main} unchecked
     * ({@link StoreWriter#takenOut()}) and how often that happened ({@link StoreWriter#timesTakenOut(String)}); holds
     * {@code null} until attached. Read without the monitor of the instance.
     */
    private final AtomicReference<@Nullable StoreWriter> attachedWriter = new AtomicReference<>();

    /** The clone the catalogs read; {@code null} until attached. */
    private @Nullable Repository clone;

    /** The subscription of the current attachment; {@code null} until attached. */
    private @Nullable Attachment attachment;

    /**
     * Runs in {@link #attach(StoreWriter, Repository)} between the subscription and the first read; nothing outside a
     * test, which uses it to move {@code main} in that window.
     */
    private final Runnable afterSubscribe;

    /**
     * Runs in {@link #refresh()} between a failed read and the stale mark; nothing outside a test, which uses it to
     * publish a newer read in that window.
     */
    private final Runnable afterFailedRead;

    /**
     * Runs in a reader between its question whether {@code main} is out and the one how often it was; nothing outside a
     * test, which uses it to take {@code main} out and bring it back in that window.
     */
    private final Runnable beforeCount;

    private Catalogs(DirectoryConfiguration configuration, Runnable afterSubscribe, Runnable afterFailedRead,
            Runnable beforeCount) {
        this.configuration = configuration;
        this.afterSubscribe = afterSubscribe;
        this.afterFailedRead = afterFailedRead;
        this.beforeCount = beforeCount;
    }

    /** The default of every seam of a test: nothing runs in the window. */
    private static void nothingInWindow() {
        // outside a test nothing runs between the subscription and the first read, between a failed read and its stale
        // mark, or between the two questions of a reader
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
        return from(tree, Catalogs::nothingInWindow);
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
        return from(tree, afterSubscribe, Catalogs::nothingInWindow);
    }

    /**
     * Builds the catalogs from the configuration, unattached, with what runs between the subscription and the first
     * read of an attach and what runs in {@link #refresh()} between a failed read and the stale mark; the seam of a test
     * that publishes a newer read in that window.
     *
     * @param tree            the root of the configuration
     * @param afterSubscribe  what runs after the subscription and before the first read of an attach
     * @param afterFailedRead what runs after a failed read of a refresh and before the stale mark
     * @return as {@link #from(Map)}
     */
    static DirectoryResult<Catalogs> from(Map<String, ?> tree, Runnable afterSubscribe, Runnable afterFailedRead) {
        return from(tree, afterSubscribe, afterFailedRead, Catalogs::nothingInWindow);
    }

    /**
     * Builds the catalogs from the configuration, unattached, with every seam of a test, among them what runs in a
     * reader between its question whether {@code main} is out and the one how often it was.
     *
     * @param tree            the root of the configuration
     * @param afterSubscribe  what runs after the subscription and before the first read of an attach
     * @param afterFailedRead what runs after a failed read of a refresh and before the stale mark
     * @param beforeCount     what runs in a reader between its two questions
     * @return as {@link #from(Map)}
     */
    static DirectoryResult<Catalogs> from(Map<String, ?> tree, Runnable afterSubscribe, Runnable afterFailedRead,
            Runnable beforeCount) {
        Objects.requireNonNull(afterSubscribe, "afterSubscribe");
        Objects.requireNonNull(afterFailedRead, "afterFailedRead");
        Objects.requireNonNull(beforeCount, "beforeCount");
        StoreResult<DirectoryConfiguration> configuration = DirectoryConfiguration.from(tree);
        if (!configuration.isOk()) {
            return DirectoryResult.passOn(configuration);
        }
        return DirectoryResult.ok(new Catalogs(Objects.requireNonNull(configuration.value()), afterSubscribe,
                afterFailedRead, beforeCount));
    }

    /**
     * Attaches the catalogs to the writer of the directory's repository: reads the tip of {@code main} of its clone once,
     * publishes the catalogs, and subscribes to {@code main} so that every new commit of {@code main} the store delivers
     * after a fetch, save or finalize reads them again. A move of {@code main} that delivers no commit, a rewind or a
     * deletion, does not refresh, so the published catalogs stay until the next commit of {@code main}.
     * <p>
     * Closing the returned subscription ends the reads, removes the published catalogs, so that every read is
     * {@link StoreOutcome#UNAVAILABLE} with the detail {@value #NOT_ATTACHED} again, and allows a new attach. A
     * {@code clone} that is not the very repository {@link StoreWriter#repository()} returns for {@code writer} is
     * refused before anything is reserved or subscribed.
     *
     * @param writer the writer of the repository {@code directory.repository} names
     * @param clone  the JGit repository of the writer's bare clone, {@link StoreWriter#repository()} of {@code writer}
     * @return {@link DirectoryOutcome#OK} with the subscription, for the caller to close; the passed-on
     *         {@link StoreOutcome#MALFORMED} with the detail {@value #FOREIGN_CLONE} for a {@code clone} that is not
     *         the writer's own, or with the detail {@code directory.repository: another repository} or
     *         {@code directory.repository: an alias with a path} for a
     *         writer of another alias; the passed-on {@link StoreOutcome#REFUSED} with the detail
     *         {@code directory: already attached} for a second call; or the passed-on outcome of the first read, for
     *         example {@link GitOutcome#FAILED} naming the exception class of a blob that cannot be read; nothing is
     *         subscribed then, no snapshot stays published, every read is {@link StoreOutcome#UNAVAILABLE} again and a
     *         later attach is possible
     * @throws NullPointerException if an argument is {@code null}
     * @throws IllegalStateException if the call runs inside a {@link SaveStep} or an anchor provider of a writer of
     *                              the clone, where the subscription is refused ({@code StoreWriter.subscribe}), after
     *                              the same rollback
     * @throws java.io.UncheckedIOException if the clone holds no {@code main} yet and its branches cannot be listed
     *                              in full, as with a reference file that is no reference: the subscription is
     *                              refused ({@code StoreWriter.subscribe}), after the same rollback
     * @throws RuntimeException     any other unchecked exception of the first read, for example of the schema
     *                              validation of an application entry, or of a read the subscription runs before it
     *                              returns, when it delivers a commit of {@code main} queued while it started,
     *                              propagates unchanged after the same rollback: nothing stays subscribed or published
     *                              and a later attach is possible; an exception of the rollback itself is added to it
     *                              as suppressed, never in its place
     */
    public DirectoryResult<CommitListener.Subscription> attach(StoreWriter writer, Repository clone) {
        Objects.requireNonNull(writer, "writer");
        Objects.requireNonNull(clone, "clone");
        if (clone != writer.repository()) {
            return DirectoryResult.passOn(StoreResult.of(StoreOutcome.MALFORMED, FOREIGN_CLONE));
        }
        return attach(writer, clone, listener -> writer.subscribe(MainTip.MAIN, listener));
    }

    /**
     * Attaches the catalogs like {@link #attach(StoreWriter, Repository)}, subscribing through the given function; the
     * seam of a test whose subscription delivers a commit of {@code main} before it returns, as the store does with a
     * commit queued while the subscription started, which no test of this module can queue in that window.
     *
     * @param writer    the writer of the repository {@code directory.repository} names
     * @param clone     the JGit repository of the writer's bare clone
     * @param subscribe subscribes the listener to {@code main} of the writer and returns the subscription
     * @return as {@link #attach(StoreWriter, Repository)}
     */
    DirectoryResult<CommitListener.Subscription> attach(StoreWriter writer, Repository clone,
            Function<CommitListener, CommitListener.Subscription> subscribe) {
        Objects.requireNonNull(writer, "writer");
        Objects.requireNonNull(clone, "clone");
        Objects.requireNonNull(subscribe, "subscribe");
        if (!configuration.repository().equals(writer.alias())) {
            return DirectoryResult.passOn(StoreResult.of(StoreOutcome.MALFORMED,
                    DirectoryConfiguration.KEY_REPOSITORY + ": another repository"));
        }
        if (!writer.path().isEmpty()) {
            return DirectoryResult.passOn(StoreResult.of(StoreOutcome.MALFORMED,
                    DirectoryConfiguration.KEY_REPOSITORY + WITH_PATH));
        }
        synchronized (this) {
            if (this.clone != null) {
                return DirectoryResult.passOn(StoreResult.of(StoreOutcome.REFUSED, "directory: already attached"));
            }
            this.clone = clone;
            attachedWriter.set(writer);
        }
        // the rollback covers the subscription as well: it may deliver a commit of main queued while it started and
        // throw with the read of that commit, after it published a snapshot; a failed attachment, a failed result or a
        // propagating exception alike, leaves nothing reserved and no published state, and a read answers as an
        // unattached instance does
        try (var rollback = new AttachRollback()) {
            var subscription = new Attachment(subscribe.apply(new MainListener()));
            rollback.subscribed(subscription);
            synchronized (this) {
                this.attachment = subscription;
            }
            afterSubscribe.run();
            StoreResult<CatalogSnapshot> first = load();
            if (!first.isOk()) {
                return DirectoryResult.passOn(first);
            }
            rollback.attached();
            return DirectoryResult.ok(subscription);
        }
    }

    /**
     * The rollback of one {@link #attach(StoreWriter, Repository, Function)}, the resource of its try-with-resources
     * statement: on success the subscription passes to the caller and {@link #close()} does nothing; otherwise it
     * closes the subscription once made, which detaches the catalogs, or releases the reservation when no subscription
     * was made. Since it runs as the close of a resource, an exception of the rollback itself is added as suppressed to
     * an exception that propagates from the attach and never replaces it (JLS 21, 14.20.3.1); the propagating exception
     * is not caught.
     */
    private final class AttachRollback implements AutoCloseable {

        private @Nullable Attachment subscription;
        private boolean attached;

        /** Records the subscription the attach made, closed by the rollback unless the attach succeeds. */
        void subscribed(Attachment made) {
            subscription = made;
        }

        /** Marks that the attach succeeded: the subscription now belongs to the caller. */
        void attached() {
            attached = true;
        }

        @Override
        public void close() {
            @Nullable Attachment made = subscription;
            if (made == null) {
                release();
            } else if (!attached) {
                made.close();
            }
        }

        /** Releases the reservation of an attach whose subscription failed: no attachment holds the clone yet. */
        private void release() {
            synchronized (Catalogs.this) {
                clone = null;
                attachedWriter.set(null);
                state.set(null);
            }
        }
    }

    /**
     * Reads the catalogs again after a commit of {@code main}; a failed read, a result of {@link #load()}, marks the
     * catalogs stale and is logged. The read and the stale mark are one operation under the monitor of the instance, so
     * no other read publishes between them and a failed read never marks a newer snapshot stale. An unchecked exception
     * of the read is not caught: a {@code finally} that sees the read not completed marks the catalogs stale before the
     * exception propagates unchanged out of the {@link CommitListener} and, since {@code git-store} isolates no listener,
     * to the caller of the fetch, save or finalize that delivered the commit. Every later read then answers
     * {@link StoreOutcome#UNAVAILABLE} until the next commit of {@code main} reads the catalogs again. Package-private as
     * the seam of a test that reads a tip of the clone no fetch delivers.
     */
    synchronized void refresh() {
        boolean completed = false;
        try {
            StoreResult<CatalogSnapshot> read = load();
            completed = true;
            if (read.isOk()) {
                return;
            }
            afterFailedRead.run();
            if (markStale()) {
                LOGGER.warn(GitDirectoryLogMessages.WARN.LOAD_FAILED, configuration.repository(), WHAT, read.detail());
            }
        } finally {
            if (!completed) {
                // an unchecked exception of the read: the published catalogs are no longer current
                markStale();
            }
        }
    }

    /**
     * Marks the published snapshot stale, keeping it for the reuse by the next read.
     *
     * @return whether the catalogs are attached and were marked; a detached instance marks nothing
     */
    private synchronized boolean markStale() {
        if (clone == null) {
            return false;
        }
        Published current = state.get();
        if (current != null) {
            state.set(new Published(current.snapshot(), true, current.timesOut()));
        }
        return true;
    }

    /**
     * Reads the tip of {@code main} and publishes the catalogs when the tip differs from the published one or the
     * catalogs are stale; the reads of one instance never overlap.
     * <p>
     * The tip is read with {@link CatalogSnapshot#scope(DirectoryConfiguration)}, so the read walks the catalogs' files
     * only, also where the persons share the repository.
     * <p>
     * The failures of reading the tip are results: {@link MainTip#read(Repository, MainTip.Scope)} returns those of the
     * reference, the commit and the trees, a tip commit or tree JGit cannot parse included, and the blob read of
     * {@link MainTip#content(String)} fails with an {@link IOException}: {@code RepositoryReader.readBlob} of
     * {@code git-core} turns the unchecked {@code LargeObjectException} JGit 8.0.0 raises for a blob it cannot hold in
     * memory into a {@link org.eclipse.jgit.errors.CorruptObjectException}. Each becomes the passed-on
     * {@link GitOutcome#FAILED} naming the exception class. A malformed YAML file is a result as well:
     * {@code DirectoryYaml} turns every {@code YamlEngineException} of snakeyaml-engine into a refusal of its catalog.
     *
     * @throws RuntimeException any other unchecked exception, which propagates unchanged
     */
    private synchronized StoreResult<CatalogSnapshot> load() {
        Repository repository = clone;
        if (repository == null) {
            return StoreResult.of(StoreOutcome.UNAVAILABLE, NOT_ATTACHED);
        }
        // the count first, then whether main is out, then the tip: when main is taken out after the count was read, the
        // count kept with the state differs from then on; when it was out before, the state is published stale
        long timesOut = timesMainTakenOut();
        boolean lacking = lacksMain();
        StoreResult<MainTip> tip = MainTip.read(repository, CatalogSnapshot.scope(configuration));
        if (!tip.isOk()) {
            return new StoreResult<>(tip.outcome(), null, tip.detail());
        }
        MainTip read = Objects.requireNonNull(tip.value());
        Published current = state.get();
        CatalogSnapshot previous = current == null ? null : current.snapshot();
        // not when main was out since the published read: no reader is answered from a state with an older count
        if (!lacking && current != null && !current.stale() && current.timesOut() == timesOut
                && Objects.equals(current.snapshot().commitId(), read.commitId())) {
            return StoreResult.ok(current.snapshot());
        }
        CatalogSnapshot loaded;
        try {
            loaded = CatalogSnapshot.read(read, configuration, configuration.repository(), previous);
        } catch (IOException e) {
            return StoreResult.passOn(GitResult.of(GitOutcome.FAILED, WHAT + ": " + e.getClass().getSimpleName()));
        }
        state.set(new Published(loaded, lacking, timesOut));
        LOGGER.info(GitDirectoryLogMessages.INFO.CATALOGS_LOADED, configuration.repository(), loaded.commitId(),
                loaded.catalogCount());
        return StoreResult.ok(loaded);
    }

    /**
     * The result of a read of a published state that serves no data: before the attach, or while stale.
     *
     * @param current the state the read took
     * @return {@link StoreOutcome#UNAVAILABLE} with {@value #NOT_ATTACHED} or {@value #STALE}, or {@code null} when the
     *         state serves its snapshot
     */
    private <V> @Nullable StoreResult<V> unavailable(@Nullable Published current) {
        if (current == null) {
            return StoreResult.of(StoreOutcome.UNAVAILABLE, NOT_ATTACHED);
        }
        if (current.stale()) {
            return StoreResult.of(StoreOutcome.UNAVAILABLE, STALE);
        }
        // main may be out now, or have been out and returned since the state was read; the count changes while main is
        // out, so a reader that meets main as returned in the first question meets the new count in the second
        if (lacksMain()) {
            return StoreResult.of(StoreOutcome.UNAVAILABLE, STALE);
        }
        beforeCount.run();
        return timesMainTakenOut() == current.timesOut() ? null : StoreResult.of(StoreOutcome.UNAVAILABLE, STALE);
    }

    /**
     * The answer a reader gives from a published state, or that the state is no longer served: asked again after the
     * answer is computed, so a reader that was delayed while {@code main} was out, repaired and fetched does not give the
     * answer of before.
     *
     * @param current the state the answer comes from
     * @param answer  the answer
     * @return the answer, or {@link StoreOutcome#UNAVAILABLE} with {@value #STALE}
     */
    private <V> StoreResult<V> answered(@Nullable Published current, StoreResult<V> answer) {
        @Nullable StoreResult<V> meanwhile = unavailable(current);
        return meanwhile == null ? answer : meanwhile;
    }

    /** {@link #answered(Published, StoreResult)} for an answer of this module. */
    private <V> DirectoryResult<V> answered(@Nullable Published current, DirectoryResult<V> answer) {
        @Nullable StoreResult<V> meanwhile = unavailable(current);
        return meanwhile == null ? answer : DirectoryResult.passOn(meanwhile);
    }

    /**
     * Whether the clone lacks {@code main} because no hold of the store could check it (GDR-STORE-26): the open of a
     * writer of the clone took it out. A read of the clone then finds no {@code main}, as in a repository that has
     * none, so the published state is not served; the fetch that checks the branch again calls the listener with its
     * tip, which reads it.
     */
    private boolean lacksMain() {
        @Nullable StoreWriter attached = attachedWriter.get();
        return attached != null && attached.takenOut().contains(MainTip.MAIN);
    }

    /** How often {@code main} was taken out of the clone; 0 while detached, when no published state is left. */
    long timesMainTakenOut() {
        @Nullable StoreWriter attached = attachedWriter.get();
        return attached == null ? 0 : attached.timesTakenOut(MainTip.MAIN);
    }

    /**
     * The listener of {@code main}: a commit reads the catalogs again, also the tip of a {@code main} that returned
     * after the clone lacked it, and commits the store could not read ({@link CommitListener#missed}) mark the
     * catalogs stale, since a commit of {@code main} may be among them; the store hands them over once it reads them.
     */
    private final class MainListener implements CommitListener {

        @Override
        public void committed(String branch, String commitId) {
            refresh();
        }

        @Override
        public void missed(String branch) {
            if (markStale()) {
                LOGGER.warn(GitDirectoryLogMessages.WARN.LOAD_FAILED, configuration.repository(), WHAT, MAIN_UNREAD);
            }
        }
    }

    /**
     * Returns the validating catalog check (GDR-DIR-1): the {@link SaveStep} an application passes to
     * {@link StoreWriter#save} for its catalog saves on the collection {@code MAIN} of the directory's repository, so a
     * change that would break a catalog is refused before the commit. There is no catalog write API: the application
     * writes the catalog files as a draft and saves it with this step.
     * <p>
     * On every attempt the step reads the catalogs of the tip and of the tree the draft's changes produce on it, from the
     * attempt's read-only view only, with the same rules as the read of {@code main}. It answers the refusal
     * {@link StoreOutcome#MALFORMED}, so the save ends with nothing pushed and the draft and the target kept, when the
     * produced tree holds a catalog file the read would refuse (a duplicate id, a team {@code parent} naming no team of
     * the catalog, a cycle of parents, an entry that violates its schema, a directory catalog above its bound of entry
     * files and every other rule), when the read
     * would leave out an entry ({@code GIT_DIRECTORY-100}, a team below a left-out parent included), or when an entry of
     * the tip is missing from the produced tree, since an entry is retired and never deleted. Otherwise it adds no edit.
     * <p>
     * The step needs only the configuration, so it works unattached as well. While the catalogs are attached it reuses
     * the published snapshot, stale or not, for every catalog whose files have the same blob ids, so an attempt parses
     * only the catalogs that changed. It reads the produced tree's catalogs with the log of the read of {@code main}
     * ({@code GIT_DIRECTORY-100} and {@code GIT_DIRECTORY-101}, naming the path and the rule only) and the tip's
     * quietly. A read failure of the view propagates as the {@link java.io.UncheckedIOException} the {@link SaveStep}
     * contract names.
     *
     * @return the step, one per call; it holds no state of an attempt and may be passed to any number of saves
     */
    public SaveStep saveStep() {
        return new CatalogCheck(configuration, this::snapshot);
    }

    /**
     * Returns the published snapshot, stale or not; the seam of a test that checks the reuse of a catalog.
     *
     * @return the snapshot, or {@code null} before the attach
     */
    @Nullable
    CatalogSnapshot snapshot() {
        Published current = state.get();
        return current == null ? null : current.snapshot();
    }

    /**
     * Returns the published snapshot when it serves its data: attached and not stale. Reads it in memory and without a
     * lock, so it is fit to be called inside the save step of the store, as the check of the contacts of a person entry
     * on every attempt does.
     *
     * @return {@link StoreOutcome#OK} with the snapshot; {@link StoreOutcome#UNAVAILABLE} with the detail
     *         {@value #NOT_ATTACHED} before {@link #attach(StoreWriter, Repository)}, or with the detail {@value #STALE}
     *         after a failed read
     */
    StoreResult<CatalogSnapshot> current() {
        Published current = state.get();
        StoreResult<CatalogSnapshot> unavailable = unavailable(current);
        if (unavailable != null) {
            return unavailable;
        }
        return answered(current, StoreResult.ok(Objects.requireNonNull(current).snapshot()));
    }

    /**
     * Tells whether a catalog holds an entry (GDR-DIR-1), from the published snapshot only.
     *
     * @param catalog the name of the catalog
     * @param id      the id of the entry; never logged or named in a detail
     * @return {@link StoreOutcome#OK} with {@code true} for an entry, a retired one included, and {@code false} for an
     *         unknown catalog or entry; {@link StoreOutcome#MALFORMED} for a catalog whose files are unreadable;
     *         {@link StoreOutcome#UNAVAILABLE} with the detail {@value #NOT_ATTACHED} before
     *         {@link #attach(StoreWriter, Repository)}, or with the detail {@value #STALE} after a failed read
     * @throws NullPointerException if an argument is {@code null}
     */
    @Override
    public StoreResult<Boolean> resolve(String catalog, String id) {
        Objects.requireNonNull(catalog, CATALOG_ARGUMENT);
        Objects.requireNonNull(id, "id");
        Published current = state.get();
        StoreResult<Boolean> unavailable = unavailable(current);
        if (unavailable != null) {
            return unavailable;
        }
        return answered(current, Objects.requireNonNull(current).snapshot().resolve(catalog, id));
    }

    /**
     * Tells whether an entry of a catalog is retired (GDR-DIR-11), from the published snapshot only: the question the
     * tag fields and the restricted link fields of {@code git-forms} ask before they accept a newly assigned entry.
     *
     * @param catalog the name of the catalog
     * @param id      the id of the entry; never logged or named in a detail
     * @return {@link StoreOutcome#OK} with {@code true} for a retired entry and {@code false} for any other entry and
     *         for an unknown catalog or entry; {@link StoreOutcome#MALFORMED} for a catalog whose files are
     *         unreadable; {@link StoreOutcome#UNAVAILABLE} with the detail {@value #NOT_ATTACHED} before
     *         {@link #attach(StoreWriter, Repository)}, or with the detail {@value #STALE} after a failed read
     * @throws NullPointerException if an argument is {@code null}
     */
    @Override
    public StoreResult<Boolean> retired(String catalog, String id) {
        Objects.requireNonNull(catalog, CATALOG_ARGUMENT);
        Objects.requireNonNull(id, "id");
        Published current = state.get();
        StoreResult<Boolean> unavailable = unavailable(current);
        if (unavailable != null) {
            return unavailable;
        }
        return answered(current, Objects.requireNonNull(current).snapshot().retired(catalog, id));
    }

    /**
     * Resolves a catalog reference to its entry (GDR-DIR-4), a retired one included, from the published snapshot only.
     *
     * @param reference the reference {@code catalogs/<catalog>/<id>}, for example {@code catalogs/role/security-champion}
     * @return {@link DirectoryOutcome#OK} with the entry; the passed-on {@link GitOutcome#NOT_FOUND} for an unknown
     *         catalog or entry; the passed-on {@link StoreOutcome#MALFORMED} for a reference outside
     *         {@code catalogs/<catalog>/<id>} or a catalog whose files are unreadable; the passed-on
     *         {@link StoreOutcome#UNAVAILABLE} with the detail {@value #NOT_ATTACHED} before
     *         {@link #attach(StoreWriter, Repository)}, or with the detail {@value #STALE} after a failed read; no
     *         detail names the reference
     * @throws NullPointerException if {@code reference} is {@code null}
     */
    public DirectoryResult<CatalogEntry> entry(String reference) {
        Objects.requireNonNull(reference, "reference");
        Published current = state.get();
        StoreResult<CatalogEntry> unavailable = unavailable(current);
        if (unavailable != null) {
            return DirectoryResult.passOn(unavailable);
        }
        return answered(current, Objects.requireNonNull(current).snapshot().entry(reference));
    }

    /**
     * Lists the entries of a catalog (GDR-DIR-14), from the published snapshot only: in the catalog's declared order,
     * the ids its {@code order} lists first and the others after them in id order, without the retired entries unless
     * the query asks for them, restricted to the entries whose plain name or one of whose names per language
     * contains the text of the query, ignoring case and diacritics, and to the entries whose own tags (GDR-DIR-15)
     * satisfy the tag criteria of the query. A tag criterion must name a tag: a reference to an entry, a retired one
     * included, of a tag catalog that applies to {@code entries}.
     *
     * @param query the query record; its text and its tags are never logged or named in a detail
     * @return {@link StoreOutcome#OK} with the matches in the declared order of the catalog, possibly none;
     *         {@link StoreOutcome#MALFORMED} with the detail {@value #NO_CATALOG} for a name that is neither a built-in
     *         catalog nor one of the configuration, with a detail naming {@code text} for a text that is blank, longer
     *         than {@value SearchText#MAX_LENGTH} characters or no well-formed text, or with
     *         {@code tags.<list>[<index>]: } and the rule for a tag criterion that is no reference, names no tag
     *         catalog applying to {@code entries} or names no entry of its catalog; {@link StoreOutcome#UNAVAILABLE}
     *         with the detail {@value #NOT_ATTACHED} before {@link #attach(StoreWriter, Repository)}, with the detail
     *         {@value #STALE} after a failed read, with {@code tags.<list>[<index>]: catalog: unreadable} for a tag
     *         criterion whose tag catalog cannot be read, or with the detail {@value #UNREADABLE} for a catalog whose
     *         files are unreadable
     * @throws NullPointerException if {@code query} is {@code null}
     */
    @Override
    public StoreResult<List<CatalogEntry>> find(CatalogQuery query) {
        Objects.requireNonNull(query, "query");
        // one refusal order: an unavailable directory, then a malformed query, then the state of the catalog
        Published current = state.get();
        StoreResult<List<CatalogEntry>> unavailable = unavailable(current);
        if (unavailable != null) {
            return unavailable;
        }
        if (!configuration.isCatalog(query.catalog())) {
            return StoreResult.of(StoreOutcome.MALFORMED, NO_CATALOG);
        }
        @Nullable String text = query.text();
        Optional<String> refusal = text == null ? Optional.empty() : SearchText.refusal(text);
        if (refusal.isPresent()) {
            return StoreResult.of(StoreOutcome.MALFORMED, TEXT_POSITION + refusal.get());
        }
        CatalogSnapshot snapshot = Objects.requireNonNull(current).snapshot();
        Optional<StoreResult<List<CatalogEntry>>> refusedTag = EntryTags.checkQuery(query.tags(),
                configuration::tagCatalog, snapshot);
        if (refusedTag.isPresent()) {
            return answered(current, refusedTag.get());
        }
        return answered(current, snapshot.listed(query.catalog(), query.includeRetired(),
                text == null ? null : SearchText.fold(text), query.tags()));
    }

    /**
     * Returns the own texts of a catalog (GDR-DIR-9), from the published snapshot only: its plain name and description
     * and those per language. The catalogs never choose a language.
     *
     * @param catalog the name of the catalog
     * @return {@link DirectoryOutcome#OK} with the texts, each absent for a catalog that carries none; the passed-on
     *         {@link GitOutcome#NOT_FOUND} for a name that is no catalog; the passed-on {@link StoreOutcome#MALFORMED}
     *         for a catalog whose files are unreadable; the passed-on {@link StoreOutcome#UNAVAILABLE} with the detail
     *         {@value #NOT_ATTACHED} before {@link #attach(StoreWriter, Repository)}, or with the detail
     *         {@value #STALE} after a failed read
     * @throws NullPointerException if {@code catalog} is {@code null}
     */
    public DirectoryResult<CatalogTexts> texts(String catalog) {
        Objects.requireNonNull(catalog, CATALOG_ARGUMENT);
        Published current = state.get();
        StoreResult<CatalogTexts> unavailable = unavailable(current);
        if (unavailable != null) {
            return DirectoryResult.passOn(unavailable);
        }
        return answered(current, Objects.requireNonNull(current).snapshot().texts(catalog));
    }

    /**
     * Returns the declarations of the tag catalogs (GDR-DIR-11): the application catalogs whose configuration holds a
     * mapping {@code tag}. They come from the configuration and not from the repository, so they are answered also
     * before {@link #attach(StoreWriter, Repository)} and while the catalogs are stale.
     *
     * @return the declarations, in the order of the configuration, possibly none
     */
    public List<TagCatalog> tagCatalogs() {
        return configuration.tagCatalogs();
    }

    /**
     * Returns the declaration of a tag catalog.
     *
     * @param catalog the name of a catalog
     * @return the declaration, or empty for a catalog that is no tag catalog
     * @throws NullPointerException if {@code catalog} is {@code null}
     */
    @Override
    public Optional<TagCatalog> tagCatalog(String catalog) {
        return configuration.tagCatalog(Objects.requireNonNull(catalog, CATALOG_ARGUMENT));
    }

    /**
     * Renders the alias of the directory's repository and the published snapshot, never an entry.
     *
     * @return the rendering
     */
    @Override
    public String toString() {
        Published current = state.get();
        return "Catalogs[repository=" + configuration.repository() + ", snapshot="
                + (current == null ? null : current.snapshot()) + ", stale=" + (current != null && current.stale())
                + "]";
    }

    /**
     * A published snapshot, whether the last read failed since, and how often {@code main} had been taken out of the clone
     * when the read began.
     */
    private record Published(CatalogSnapshot snapshot, boolean stale, long timesOut) {
    }

    /** The subscription of one attachment: closing it closes the store's subscription and detaches the catalogs. */
    private final class Attachment implements CommitListener.Subscription {

        private final CommitListener.Subscription subscription;

        Attachment(CommitListener.Subscription subscription) {
            this.subscription = subscription;
        }

        @Override
        public void close() {
            subscription.close();
            detach();
        }

        /** Resets the clone and the published state when this attachment is still the current one. */
        private void detach() {
            synchronized (Catalogs.this) {
                if (attachment == this) {
                    attachment = null;
                    clone = null;
                    attachedWriter.set(null);
                    state.set(null);
                }
            }
        }
    }
}
