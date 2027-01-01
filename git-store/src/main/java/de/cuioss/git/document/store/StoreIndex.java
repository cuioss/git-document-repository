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
package de.cuioss.git.document.store;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;


import de.cuioss.git.document.core.GitIdentity;
import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitResult;
import de.cuioss.git.document.core.RepositoryReader;
import de.cuioss.git.document.core.RepositoryReader.PathChange;
import de.cuioss.git.document.core.RepositoryReader.SnapshotFile;
import de.cuioss.tools.logging.CuiLogger;
import org.eclipse.jgit.errors.CorruptObjectException;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevTree;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.treewalk.TreeWalk;
import org.eclipse.jgit.treewalk.filter.PathFilter;
import org.eclipse.jgit.treewalk.filter.PathFilterGroup;
import org.jspecify.annotations.Nullable;

/**
 * The in-memory index of one repository of the store (GDR-STORE-9): the value an {@link IndexContributor} returns for
 * every document of its collection, per source reference.
 * <p>
 * The sources of the index are the branches of the clone: {@code main}, holding the finalized documents of every
 * collection that has a contributor; every working branch {@code refs/heads/<collection>/<id>} of a per-document
 * collection, holding the one document {@code <collection>/<id>}; every collection branch
 * {@code refs/heads/<collection>} of a numbered collection, holding its entries; and every branch
 * {@code refs/heads/<collection>/<key>} of a per-key collection, holding the files kept under its readable key. A
 * per-key collection has no finalized state, so {@code main} holds none of it. A document is found by the path
 * convention of {@link DocumentPaths}; the counter file of a numbered collection is no document. Every other branch,
 * and every collection without a contributor, is not indexed.
 * <p>
 * The index is built when it is opened and refreshed after every fetch, save and finalize of its {@link StoreWriter},
 * once that operation released every lock of the store. A refresh reads the tips of the source branches and keeps a
 * source whose tip did not move and that holds no failed document (below); for any other source indexed
 * before, it re-reads only the documents with a path changed between the indexed commit and the tip
 * ({@link RepositoryReader#changes}); a new source is read in full, and a source whose branch is gone is dropped. Only
 * when the changed paths cannot be read, for example because the indexed commit is no longer in the clone, the source
 * is read in full. A document whose contributor returns {@code null} is left out.
 * <p>
 * A contributor is not isolated, but its failure is held to the document it was called for. An exception it throws
 * during a refresh, from {@link IndexContributor#contribute} or from {@link IndexContributor#reads}, is not caught: it
 * ends that refresh, the previous index stays published and is marked stale, and the exception propagates unchanged
 * to the caller of the operation that refreshed the index, the save, finalize or fetch of the writer, once every other
 * index of the writer was called by that operation. When an index called before it threw as well, the exception is
 * kept as suppressed instead, and one instance thrown by both propagates as the cause of an
 * {@link IllegalArgumentException} ({@link StoreEvents}). Before it leaves, a
 * {@code finally} records the document on its source together with the content it failed with, the blob id of each of
 * its paths and whether it is a regular file, and the commit the source was read at. The next refresh, which the next save, finalize or fetch of the
 * writer runs because the index is stale, also one that moves nothing, does not call the contributor for that document
 * while its content on that source is unchanged and the source is at that commit: the document keeps the entry it had
 * on that source before, or stays out of the index when it had none, the skip is logged ({@code GIT_STORE-117}, with
 * the alias, the source and the key of the document, on every refresh that skips it), and the other documents of the
 * source are read. A refresh ends at the first document whose contributor throws, so a second failing document ends
 * the next refresh in turn and is recorded then: each failing document costs one operation, its exception reaches the
 * caller of that operation, once for the commit its source is at, and once every failing document is recorded the
 * source, {@code main} included, is published at its new tip. Skipping a recorded document is no unread source and
 * makes no later operation run the refresh again; {@link #isStale()} stays {@code true} while the record is held.
 * <p>
 * A recorded document is retried when its source moves: a refresh that reads the source at another commit than the
 * recorded one calls the contributor again, once, also when the new commit leaves every file of the document as it
 * was and no changed path names it. A contributor that completes drops the record and gives the document its entry;
 * one that throws again records the document at the new commit and ends that refresh as the first failure did: its
 * exception reaches the caller of that operation, and the document is skipped again until the source moves once more.
 * A document whose contributor keeps throwing therefore throws into one operation per commit of its source, and
 * while every operation moves that source no refresh publishes it: the index keeps the state it published last until
 * an operation leaves the source where it is. The listeners of the writer are kept from their commits by the first
 * failure of a document only (GDR-STORE-10): the operation in which a document fails for the first time calls no
 * listener, and an operation whose refresh a document ends whose contributor threw before and has not completed for
 * it since, by a retry that throws again or by a changed content that fails as well, calls the listeners before the
 * exception reaches its caller ({@link StoreEvents}). The index keeps such a document until a refresh publishes its
 * source without a record of it, so also across a refresh that drops its record for a changed content and ends
 * before it calls the contributor for it. A refresh also drops the record as soon as it reads the source at a commit
 * at which the document has other content than recorded: another path or blob id of any of its files, or no file at
 * all. It does so before it calls any contributor of that source, so also when another document of the source throws
 * in the same refresh. From then on the document is read like any other: its contributor is called whenever a refresh
 * finds it changed against the indexed commit, also when it changes back to the content it failed with. A document the
 * index skipped at its indexed commit is read whatever changed: the published source names it, so its contributor is
 * called again also when a refresh that another document ended dropped its record and the content the index skipped
 * comes back. Every document of a source whose branch is gone is no longer recorded. The limit of the rule: the document's entry stays at its
 * previous content until its content changes or a retry completes, and the same content on another source, for example
 * after it is finalized onto {@code main}, is a new document on that source, for which the contributor is called once
 * more. Since every index is called, the first newly failing document of each index of the writer is recorded by one
 * and the same operation. On a periodic fetch the exception ends the schedule
 * ({@link StoreSchedules#fetchPeriodically}).
 * <p>
 * The opening of an index and a snapshot skip no document. An exception a contributor throws while
 * {@link #open(StoreWriter, Map)} builds the index closes that index before it leaves {@code open}; its record belongs to
 * the closed index, so a new opening calls the contributor again. One thrown during {@link #snapshot(String)}
 * propagates every time, and the current index stays as it is: a snapshot neither reads nor writes the record, so it
 * never leaves a document out of a reporting index silently.
 * <p>
 * Each source is read in isolation: a source that cannot be read, for example because a blob of its tip is missing
 * from the clone, keeps the entries it was indexed with before (a new source stays out of the index), is logged
 * ({@code GIT_STORE-113}) with the alias and the class of the source ({@code main}, {@code working branch},
 * {@code collection branch} or {@code key branch}), never its reference name, and the other sources are published fresh. Every blob handed to
 * a contributor is read bounded by {@link ExplicitSave#BLOB_LIMIT}. A path the contributor reads whose content is not
 * handed over, a larger file or an entry that is no regular file, such as a symbolic link, leaves its source and a
 * snapshot readable: the contributor is told the path ({@link IndexContributor.Document#withheld()}) and decides what
 * the document is without it. A path the contributor does not read ({@link IndexContributor#reads}), such as an
 * attached binary, is not opened. Every path counts as content of its document, with its blob id and with whether it is
 * a regular file, so a symbolic link that is replaced by a file passes the document again, also when both have one
 * blob id. A source commit JGit cannot
 * parse, or a source tree that ends inside an entry, is read as a {@code CorruptObjectException} (checked against JGit
 * 8.0.0.202612020050-r) and makes its source unreadable the same way.
 * <p>
 * Refreshes are serialised by the lock of the index, the one lock of the writer's {@link StoreEvents} shared by every
 * index of that writer, and always rebuild from the tips read under that lock, so a refresh
 * started after a save and one started after a fetch can never publish out of order. The published index is an
 * immutable value swapped atomically: a reader sees either the index before or the index after a refresh, never a
 * mix. The lock of the index is taken only after the operation released the transport lock, never while it is held, and
 * {@link #snapshot(String)} and {@link #open(StoreWriter, Map)} return {@link StoreOutcome#REFUSED} without waiting
 * when the calling thread holds a lock of the clone (inside a save step or an anchor provider call), so no thread
 * waits for the lock of the index while it holds a lock of the clone, and the lock order of {@link RepositoryGuard}
 * gains no cycle, also not across two indexes of the writer. A refresh that fails to read the references of the clone
 * keeps the previous index, and one that could not read a source keeps that source's previous entries; either marks
 * the index stale, and the next save, finalize or fetch of the writer retries the refresh, also a fetch or save that moved no
 * reference, until one reads every source; the stale mark is read and set under the lock of the index, so a save, finalize or fetch
 * that follows a failing refresh never misses its retry. A retry requested from a contributor of a running refresh or
 * snapshot of any index of the writer is deferred to the next save, finalize or fetch, like one from the same index, and no two
 * indexes of a writer wait for each other's lock. A move reported from there, a contributor that fetches, is deferred
 * the same way: the running refresh publishes its own result but stays stale, and the next save, finalize or fetch of the writer, also
 * one that moves nothing, refreshes from the latest references. A snapshot calls the contributors under the same lock, so no
 * contributor of any index of the clone is called by two threads at once; the refreshes, retries and snapshots of the
 * indexes of every writer open on a clone are serialised by that one lock, the index lock of the clone, since the
 * moves of one writer reach the indexes of the others.
 * <p>
 * {@link #snapshot(String)} builds a separate index of one version or commit, for reporting, without changing the
 * current one.
 *
 * @param <E> the type of the entry values
 * @since 0.1
 */
public final class StoreIndex<E> implements AutoCloseable {

    private static final CuiLogger LOGGER = new CuiLogger(StoreIndex.class);

    /** The name of a collection argument in the null checks. */
    private static final String COLLECTION = "collection";

    /** The name of a source argument in the null checks. */
    private static final String SOURCE = "source";

    /**
     * The detail of a snapshot or an opening from a thread that holds a lock of the clone: a save step or an anchor
     * provider call that would otherwise wait for the lock of the index.
     */
    static final String IN_CALLBACK = "index: refused inside a callback that holds a lock of the clone";

    private final String alias;

    /** What the writer of the index was opened with; {@code null} for an index without one. */
    private final @Nullable Origin origin;
    private final Repository repository;
    private final StoreEvents events;
    private final Map<String, DocumentCollection> collections;
    private final Map<DocumentCollection, IndexContributor<? extends E>> contributors;
    /** The index lock of the clone, handed out by the events and shared by the indexes of every writer on it. */
    private final ReentrantLock lock;
    private final RepositoryReader reader = new RepositoryReader();
    private final StoreEvents.Observer observer = new StoreEvents.Observer() {

        /**
         * Refreshes after a save, finalize or fetch that moved a reference. A move reported from a contributor of a running refresh
         * or snapshot of this or any other index of the writer, which holds the shared lock already (a hold count above
         * one), is deferred like a nested retry: it does not refresh but marks the index stale and the running refresh
         * as overtaken, so that refresh publishes its own result and stays stale, and the next save, finalize or fetch of the writer
         * refreshes from the latest references, also one that moves nothing.
         */
        @Override
        public void moved(List<StoreEvents.Update> updates) {
            moved(updates, new StoreEvents.Call());
        }

        /**
         * Refreshes as {@link #moved(List)} and marks the call when the refresh was ended by a contributor that threw
         * for a document it had thrown for before ({@link #known}, {@link #endedByRecorded}): that exception reaches the caller
         * of the operation, but the listeners are called with the moves before it does (GDR-STORE-10). The exception
         * of a newly failing document leaves the call unmarked, so its operation calls no listener.
         */
        @Override
        public void moved(List<StoreEvents.Update> updates, StoreEvents.Call call) {
            lock.lock();
            try {
                if (lock.getHoldCount() > 1) {
                    movedDuringRefresh = true;
                    stale = true;
                    return;
                }
                refreshMarking(call);
            } finally {
                lock.unlock();
            }
        }

        /**
         * Marks the index stale before an emission calls its first observer, under the lock of the index, so an index
         * whose {@link #moved} does not complete its refresh is refreshed by the next save, finalize or fetch of the writer, also one
         * that moves nothing; a refresh that succeeds clears the mark. Called from a contributor of a running refresh or
         * snapshot, which holds the lock already (a hold count above one), it also marks that refresh as overtaken, like
         * {@link #moved}, so the running refresh publishes its own result but stays stale instead of clearing the mark.
         */
        @Override
        public void invalidate() {
            lock.lock();
            try {
                if (lock.getHoldCount() > 1) {
                    movedDuringRefresh = true;
                }
                stale = true;
            } finally {
                lock.unlock();
            }
        }

        /**
         * Retries a failed refresh, or one overtaken by a nested move. The stale flag is read under the lock of the index, the one lock of the writer's
         * indexes, which a running refresh holds, so a refresh that is about to mark the index stale is waited for
         * rather than read as current; the lock is reentrant, so the refresh taken under it cannot deadlock. A retry
         * requested from a contributor of a running refresh or snapshot of this or any other index of the writer,
         * which holds the shared lock already (a hold count above one), is deferred to the next save, finalize or fetch: it neither
         * refreshes nor clears the flag, so a contributor that fetches cannot recurse, and two indexes of a writer
         * never wait for each other's lock. An index that is current, and every index for such a nested call, lists
         * the branches instead and is marked stale when that fails ({@link #markStaleUnlessListed()}).
         */
        @Override
        public void unchanged() {
            lock.lock();
            try {
                // the hold count, not an own flag: only the outermost holder retries, a nested call returns
                if (stale && lock.getHoldCount() == 1) {
                    refreshQuietly();
                } else {
                    // also for a nested call, whose refresh may clear the flag when it publishes: the listing takes
                    // no lock and starts no refresh
                    markStaleUnlessListed();
                }
            } finally {
                lock.unlock();
            }
        }

        /**
         * Lists the branches for an operation that moved no reference, and marks the index stale when the listing
         * fails: a branch whose reference file is no reference may stand at a commit the index does not hold, and an
         * operation that ends at that file moves nothing (GDR-CORE-23). The next save, finalize or fetch then retries
         * the refresh. It runs also for an operation a contributor of a running refresh or snapshot makes; a refresh
         * that runs then keeps the mark.
         */
        private void markStaleUnlessListed() {
            try {
                RepositoryReader.references(repository, StoreReferences.HEADS);
            } catch (IOException e) {
                if (lock.getHoldCount() > 1) {
                    // a refresh that runs keeps the mark, as for a move a contributor reports
                    movedDuringRefresh = true;
                }
                stale = true;
                LOGGER.debug("The branches of the index of %s were not listed: %s", alias, e.getClass().getName());
            }
        }

        /**
         * Refreshes after a save, finalize or fetch of the writer; a failure keeps the previous index and marks it stale, so the
         * next save, finalize or fetch retries the refresh even when it moves no reference. The failure is marked under the lock of
         * the index, so {@code unchanged()} never reads the flag between the failed refresh and its mark. An
         * {@link IOException} of the references is logged at debug level; an exception of a contributor propagates
         * after the mark, its document recorded, so the retry skips that document while its files are unchanged and
         * its source is at the commit it failed at, and does not throw again for it before the source moves: a new
         * commit of the source calls the contributor for it again, once.
         */
        private void refreshQuietly() {
            lock.lock();
            try {
                refresh();
            } catch (IOException e) {
                stale = true;
                LOGGER.debug("The index of %s was not refreshed: %s", alias, e.getClass().getName());
            } finally {
                lock.unlock();
            }
        }

        /**
         * Refreshes for a call of an emission, with the lock of the index held. An exception is not caught: a completion
         * flag tells the {@code finally} that the refresh did not return, and the call is marked when the document that
         * ended it was a recorded one.
         */
        private void refreshMarking(StoreEvents.Call call) {
            boolean refreshed = false;
            try {
                refreshQuietly();
                refreshed = true;
            } finally {
                if (!refreshed && endedByRecorded) {
                    call.repeated();
                }
            }
        }
    };
    private final AtomicReference<Map<String, Source<E>>> current = new AtomicReference<>(Map.of());

    /**
     * The files the tree walks of this index listed ({@link #files}); the entries of a directory a walk passed over
     * without taking them are not counted.
     */
    private final AtomicLong filesListed = new AtomicLong();

    /**
     * The documents whose contributor threw during a refresh: by source reference and key, the blob id of each file of
     * the document as it was handed to the contributor and the commit the source was read at. Read and written only
     * under the lock of the index, by the refresh that calls the contributors, so the check of a document and the call
     * or skip that follows are one critical section; a snapshot never touches it.
     */
    private final Map<String, Map<DocumentKey, Failure>> failures = new HashMap<>();

    /**
     * The recorded documents whose contributor completed in the refresh that runs, by source reference: their records
     * are dropped once that refresh has published their entries. A refresh that another document ends publishes
     * nothing, and one that cannot read the rest of a source keeps the source's previous entries: both leave these
     * records, so the next refresh calls the contributor again for a document no changed path names.
     * Read and written only under the lock of the index, as {@link #failures}.
     */
    private final Map<String, Set<DocumentKey>> accepted = new HashMap<>();

    /**
     * The documents whose contributor threw in a refresh and has not been read since by a refresh that published their
     * source, by source reference: a document among them whose contributor throws is no newly failing one, also when
     * a refresh dropped its record because its content changed and ended before it called the contributor for it. A
     * document enters with its record ({@link #recording}) and leaves when its source is published without a record of
     * it: its contributor completed, the document or the branch of its source is gone, or it has the content its entry
     * in the index was built from ({@link #settle}). A content the index skipped is no such content: its document is
     * held by the published source ({@link Source#held()}) and read again. So the documents of a source whose branch is gone, whose records a refresh drops
     * before it calls any contributor, stay until a refresh publishes the index without that source. Read and written
     * only under the lock of the index, as {@link #failures}.
     */
    private final Map<String, Set<DocumentKey>> known = new HashMap<>();

    /**
     * Whether the refresh that ran last was ended by a contributor that threw for a document {@link #known} held
     * before; reset when a refresh starts. Read and written only under the lock of the index.
     */
    private boolean endedByRecorded;

    /** Whether the last refresh failed, so the index may lag behind the clone until a refresh succeeds. */
    private volatile boolean stale;

    /** Whether the index was closed, so it no longer follows the clone. */
    private volatile boolean closed;

    /**
     * Whether a move was reported from a contributor while a refresh or snapshot held the lock of the index, so the
     * running refresh read references that are no longer current; reset when a refresh starts.
     */
    private volatile boolean movedDuringRefresh;

    /**
     * Whether the published index holds a document at the entry it had before its contributor threw, or leaves it out,
     * because {@link #failures} records it: set by the refresh that publishes, under the lock of the index, from the
     * records left after that publication.
     */
    private volatile boolean holdsFailedDocument;

    private StoreIndex(String alias, @Nullable Origin origin, Repository repository, StoreEvents events,
            Map<DocumentCollection, IndexContributor<? extends E>> contributors) {
        this.alias = alias;
        this.origin = origin;
        this.repository = repository;
        this.events = events;
        this.lock = events.indexLock();
        this.contributors = contributors;
        Map<String, DocumentCollection> byName = new LinkedHashMap<>();
        contributors.keySet().forEach(collection -> byName.put(collection.name(), collection));
        this.collections = byName;
    }

    /**
     * Opens the index of a writer's repository and builds it from the branches of the clone.
     *
     * @param writer       the writer whose fetches, saves and finalizes refresh the index
     * @param contributors the contributor of every indexed collection
     * @param <E>          the type of the entry values
     * @return {@link StoreOutcome#OK} with the built index; {@link StoreOutcome#MALFORMED} with the detail
     *         {@code collection <name>: declared twice} for two collections of one name; the passed-on
     *         {@link GitOutcome#FAILED} naming the class of the exception when the clone could not be read; or
     *         {@link StoreOutcome#REFUSED}, without waiting, when the calling thread holds a lock of the clone, inside a
     *         save step or an anchor provider call of the writer. An exception a contributor throws while the index is
     *         built propagates unchanged, the index being closed first
     * @throws NullPointerException if an argument, a collection or a contributor is {@code null}
     */
    public static <E> StoreResult<StoreIndex<E>> open(StoreWriter writer,
            Map<DocumentCollection, ? extends IndexContributor<? extends E>> contributors) {
        Objects.requireNonNull(writer, "writer");
        StoreClone opened = writer.binaries().storeClone();
        return open(opened.alias(), new Origin(opened.entry(), opened.collections()), opened.repository(),
                opened.events(), contributors);
    }

    /**
     * Returns how many files the tree walks of this index listed since it was opened, for the test of the growth of
     * an open with the number of documents (GDR-STORE-9). The entries of a collection directory that the walk of one
     * document passes over are not among them.
     *
     * @return the number of files the walks of the refreshes and the snapshots listed
     */
    long filesListed() {
        return filesListed.get();
    }

    /**
     * Tells whether this index reads the clone of a writer that was opened for the given entry of the registry.
     *
     * @param repository an entry of the registry
     * @return whether the index was opened over a writer of that entry
     */
    boolean isOf(StoreRepository repository) {
        return origin != null && repository.equals(origin.entry());
    }

    /**
     * Tells whether a view of this index shows less than the clone has fetched: whether a branch of the clone is
     * behind its fetched tip ({@link StoreReferences#FETCHED_HEADS}). A branch equals its fetched tip after every
     * fetch and every accepted push, unless the store holds it back before a commit outside the paths of its key
     * (GDR-STORE-26), whichever writer of the clone holds it. A source of the view is compared at the commit the
     * view indexes it at, every other branch at its tip, so the answer belongs to the view and not to a later one.
     * While a save or a fetch is between its two reference updates the answer is {@code true} as well.
     *
     * @param view a view of this index
     * @return whether a fetched branch differs from the commit the view, or the clone, holds for it
     * @throws IOException if the references of the clone cannot be read
     */
    boolean behindFetched(View<E> view) throws IOException {
        for (Ref fetched : RepositoryReader.references(repository, StoreReferences.FETCHED_HEADS)) {
            String branch = StoreReferences.HEADS
                    + fetched.getName().substring(StoreReferences.FETCHED_HEADS.length());
            @Nullable Source<E> source = view.published.get(branch);
            @Nullable ObjectId shown;
            if (source != null) {
                shown = source.commit();
            } else {
                @Nullable Ref local = RepositoryReader.reference(repository, branch).orElse(null);
                shown = local == null ? null : local.getObjectId();
            }
            @Nullable ObjectId tip = fetched.getObjectId();
            if (tip != null && !tip.equals(shown)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Tells whether this index was opened for a collection the writer of its clone declares with another kind, by
     * which the writer keeps the documents on other branches than the index reads.
     *
     * @return whether the kinds differ; a collection the writer does not declare has none to compare with
     */
    boolean readsAnotherKind() {
        return origin != null && origin.declared().stream().anyMatch(declared -> {
            @Nullable DocumentCollection read = collections.get(declared.name());
            return read != null && read.kind() != declared.kind();
        });
    }

    /**
     * Finds the collections of the clone below a path whose content the given keys do not show in full, each source
     * of the view read at the commit the view shows it at ({@link UnreadCollections}).
     *
     * @param view  a view of this index
     * @param path  the path of the alias inside the repository, empty for the root
     * @param shown the keys the view shows
     * @return the names, sorted and distinct
     * @throws IOException if the references of the clone, the commit of a branch or one of its trees cannot be read
     */
    List<String> unreadCollections(View<E> view, String path, Set<DocumentKey> shown) throws IOException {
        return new UnreadCollections(repository, collections, path, shown)
                .names(branch -> Optional.ofNullable(view.published.get(branch)).map(Source::commit));
    }

    /**
     * Opens the index of a repository refreshed by the given events and builds it from the branches of the
     * repository; {@link #open(StoreWriter, Map)} passes those of a writer.
     *
     * @param alias        the alias of the repository, for the log
     * @param repository   the repository whose branches are indexed
     * @param events       the events that refresh the index
     * @param contributors the contributor of every indexed collection
     * @param <E>          the type of the entry values
     * @return the results of {@link #open(StoreWriter, Map)}
     * @throws NullPointerException if an argument, a collection or a contributor is {@code null}
     */
    static <E> StoreResult<StoreIndex<E>> open(String alias, Repository repository, StoreEvents events,
            Map<DocumentCollection, ? extends IndexContributor<? extends E>> contributors) {
        return open(alias, null, repository, events, contributors);
    }

    private static <E> StoreResult<StoreIndex<E>> open(String alias, @Nullable Origin origin,
            Repository repository, StoreEvents events,
            Map<DocumentCollection, ? extends IndexContributor<? extends E>> contributors) {
        Objects.requireNonNull(alias, "alias");
        Objects.requireNonNull(repository, "repository");
        Objects.requireNonNull(events, "events");
        Objects.requireNonNull(contributors, "contributors");
        Map<DocumentCollection, IndexContributor<? extends E>> copy = new LinkedHashMap<>();
        contributors.forEach((collection, contributor) -> copy.put(Objects.requireNonNull(collection, COLLECTION),
                Objects.requireNonNull(contributor, "contributor")));
        if (events.insideClone()) {
            return StoreResult.of(StoreOutcome.REFUSED, IN_CALLBACK);
        }
        var declared = StoreReferences.collections(List.copyOf(copy.keySet()));
        if (!declared.isOk()) {
            return new StoreResult<>(declared.outcome(), null, declared.detail());
        }
        var index = new StoreIndex<>(alias, origin, repository, events, copy);
        index.events.register(index.observer);
        boolean built = false;
        try {
            index.refresh();
            built = true;
        } catch (IOException e) {
            String type = e.getClass().getSimpleName();
            LOGGER.debug("The index of %s was not built: %s", index.alias, type);
            return new StoreResult<>(new StoreResult.PassedOn(GitOutcome.FAILED), null, "index: " + type);
        } finally {
            if (!built) {
                // also when a contributor threw: the index that is not returned stops observing the writer
                index.close();
            }
        }
        return StoreResult.ok(index);
    }

    /**
     * Returns the collections the index was opened for.
     *
     * @return the collections of the contributors, unmodifiable
     */
    public List<DocumentCollection> collections() {
        return List.copyOf(collections.values());
    }

    /**
     * Returns the source references the index currently holds.
     *
     * @return the full names of the indexed branches, sorted
     */
    public Set<String> sources() {
        return new TreeSet<>(current.get().keySet());
    }

    /**
     * Returns the index as it is published now: every source with its entries, held together. A refresh replaces the
     * published index as a whole, so one view never pairs the entries of a source from one refresh with those of
     * another source from the next, which two calls of {@link #sourceEntries(String, DocumentCollection)} can. A
     * finder asks {@link #isStale()} and then reads all it returns from one view.
     *
     * @return the published index; it does not change, also when the index is refreshed or closed
     * @since 0.1
     */
    public View<E> view() {
        return new View<>(current.get());
    }

    /**
     * One published index ({@link #view()}): the sources and their entries as one refresh published them.
     *
     * @param <E> the type of the entry values
     * @since 0.1
     */
    public static final class View<E> {

        private final Map<String, Source<E>> published;

        private View(Map<String, Source<E>> published) {
            this.published = published;
        }

        /**
         * Returns the source references the view holds.
         *
         * @return the full names of the sources, sorted
         */
        public Set<String> sources() {
            return new TreeSet<>(published.keySet());
        }

        /** The commit every source is indexed at, by the full name of the source. */
        Map<String, ObjectId> commits() {
            Map<String, ObjectId> commits = new HashMap<>();
            published.forEach((source, indexed) -> commits.put(source, indexed.commit()));
            return commits;
        }

        /**
         * Returns the commit a source reference is indexed at together with the entries of one collection on it.
         *
         * @param source     the full name of a source reference, such as {@code refs/heads/main}
         * @param collection the collection
         * @return the indexed commit and the entries of the collection on the source, the entries empty when the
         *         source holds no document of the collection; empty when the view does not hold the source
         * @throws NullPointerException if an argument is {@code null}
         */
        public Optional<SourceEntries<E>> sourceEntries(String source, DocumentCollection collection) {
            Objects.requireNonNull(source, SOURCE);
            Objects.requireNonNull(collection, COLLECTION);
            Source<E> found = published.get(source);
            return found == null ? Optional.empty()
                    : Optional.of(new SourceEntries<>(found.commit().name(),
                    found.entries().getOrDefault(collection, Map.of())));
        }
    }

    /**
     * Tells whether the index may differ from the branches of the clone it was last asked to read (GDR-STORE-22): the
     * question a {@link Finder} built on the index asks before it answers, so that it returns
     * {@link StoreOutcome#UNAVAILABLE} and never a list read from entries that are not current.
     * <p>
     * The index is stale when its last refresh did not publish every source at its tip: the references of the clone
     * could not be read, a source could not be read and kept its previous entries, a contributor threw, or a move was
     * reported while the refresh ran. It is stale as well while it holds a document whose contributor threw, at the
     * entry that document had before or without an entry: a later refresh skips such a document and publishes the
     * rest, so the index is complete but for that document. It is stale, too, from the report of a move until the
     * refresh that follows has published: a save, finalize or fetch marks every index of its writer before it calls the
     * first one, so a search beside such an operation can find the index stale for a moment. The answer becomes
     * {@code false} again with the first
     * refresh that reads every source and leaves no such document: after a failed refresh the next save, finalize or
     * fetch of the writer runs it, and a held document is read again when its source moves. A closed index no longer
     * follows its clone and stays stale.
     * <p>
     * The index is stale as well while the clone lacks a branch it reads because no open or fetch could check that
     * branch ({@link StoreWriter#takenOut()}, GDR-STORE-26): a branch an open took out, by whichever writer of the
     * clone, is no branch without documents, so the whole index tells that it cannot answer until the fetch that
     * checks the branch again, after which the index reads it.
     * <p>
     * The answer says nothing about commits the clone has not fetched: an index follows its clone, and a clone is as
     * current as its last fetch.
     *
     * @return whether the index is stale; read without a lock, so a refresh that runs meanwhile may change it
     */
    public boolean isStale() {
        return stale || holdsFailedDocument || closed || readsTakenOut();
    }

    /**
     * Whether the clone lacks a branch this index reads because no hold could check it ({@link StoreEvents#takenOut()}):
     * {@code main} for an index with a collection that has a finalized state, a collection branch, a working branch or
     * the branch of a readable key.
     */
    private boolean readsTakenOut() {
        for (String branch : events.takenOut()) {
            @Nullable Scope scope = scope(branch);
            if (scope != null && !scope.collections().isEmpty()) {
                return true;
            }
        }
        return false;
    }

    /**
     * Returns the commit a source reference is indexed at.
     *
     * @param source the full name of a source reference
     * @return the full id of the indexed commit, or empty when the index does not hold the source
     * @throws NullPointerException if {@code source} is {@code null}
     */
    public Optional<String> commitId(String source) {
        Objects.requireNonNull(source, SOURCE);
        Source<E> found = current.get().get(source);
        return found == null ? Optional.empty() : Optional.of(found.commit().name());
    }

    /**
     * Returns the current entries of one collection on one source reference.
     *
     * @param source     the full name of a source reference, such as {@code refs/heads/main}
     * @param collection the collection
     * @return the entry value of every indexed document of the collection on the source, by key, unmodifiable;
     *         empty when the index does not hold the source or the collection
     * @throws NullPointerException if an argument is {@code null}
     */
    public Map<DocumentKey, E> entries(String source, DocumentCollection collection) {
        Objects.requireNonNull(source, SOURCE);
        Objects.requireNonNull(collection, COLLECTION);
        Source<E> found = current.get().get(source);
        return found == null ? Map.of() : found.entries().getOrDefault(collection, Map.of());
    }

    /**
     * Returns the commit a source reference is indexed at together with the current entries of one collection on it,
     * both read from one published index. A refresh that publishes between {@link #commitId(String)} and
     * {@link #entries(String, DocumentCollection)} can pair the commit of one index with the entries of the next; this
     * accessor never does, so the entries are those read at the returned commit.
     *
     * @param source     the full name of a source reference, such as {@code refs/heads/main}
     * @param collection the collection
     * @return the indexed commit and the entries of the collection on the source, the entries empty when the source
     *         holds no document of the collection; empty when the index does not hold the source
     * @throws NullPointerException if an argument is {@code null}
     * @since 0.1
     */
    public Optional<SourceEntries<E>> sourceEntries(String source, DocumentCollection collection) {
        return view().sourceEntries(source, collection);
    }

    /**
     * The commit a source reference is indexed at and the entries of one collection on it, read from one published
     * index ({@link #sourceEntries(String, DocumentCollection)}).
     *
     * @param commitId the full id of the indexed commit
     * @param entries  the entry value of every indexed document of the collection on the source, by key, unmodifiable
     * @param <E>      the type of the entry values
     * @since 0.1
     */
    public record SourceEntries<E>(String commitId, Map<DocumentKey, E> entries) {

        /**
         * Checks the components and copies the entries.
         *
         * @param commitId the commit id
         * @param entries  the entries
         * @throws NullPointerException if a component, a key or a value is {@code null}
         */
        public SourceEntries {
            Objects.requireNonNull(commitId, "commitId");
            entries = Map.copyOf(Objects.requireNonNull(entries, "entries"));
        }
    }

    /**
     * Builds a separate index of one version or commit, as {@code main} would be indexed at it, without changing the
     * current index (GDR-STORE-9). The contributors are called for every document of the version or commit, under the
     * lock of the index, so never at the same time as by a refresh or another snapshot.
     *
     * @param versionOrCommit a version, by the full name of the Git tag that stores it or its name below
     *                        {@code refs/tags/} ({@code <collection>/<id>/v<n>}), or a full commit id; any other Git
     *                        tag, such as a checkpoint tag, is accepted the same way
     * @return {@link StoreOutcome#OK} with the snapshot; or the passed-on {@link GitOutcome#NOT_FOUND} for a version or
     *         commit the clone does not hold, {@link GitOutcome#AMBIGUOUS}, or {@link GitOutcome#FAILED} naming the
     *         class of the exception; the detail names the field {@code revision}, never the revision itself; or
     *         {@link StoreOutcome#REFUSED}, without waiting, when the calling thread holds a lock of the clone, inside a
     *         save step or an anchor provider call of the writer. An exception a contributor throws propagates
     *         unchanged and the current index stays as it is
     * @throws NullPointerException if {@code versionOrCommit} is {@code null}
     */
    public StoreResult<Snapshot<E>> snapshot(String versionOrCommit) {
        Objects.requireNonNull(versionOrCommit, "versionOrCommit");
        if (events.insideClone()) {
            return StoreResult.of(StoreOutcome.REFUSED, IN_CALLBACK);
        }
        String revision = GitIdentity.isFullCommitId(versionOrCommit)
                || versionOrCommit.startsWith(StoreReferences.GIT_TAGS)
                ? versionOrCommit : StoreReferences.GIT_TAGS + versionOrCommit;
        var snapshot = reader.snapshot(repository, revision);
        if (!snapshot.isOk()) {
            return StoreResult.passOn(snapshot);
        }
        RepositoryReader.Snapshot read = Objects.requireNonNull(snapshot.value());
        Map<String, Listed> files = new LinkedHashMap<>();
        for (SnapshotFile file : read.files()) {
            files.put(file.path(), new Listed(ObjectId.fromString(file.blobId()), file.kind().isFile()));
        }
        lock.lock();
        try {
            var scope = finalized();
            String commitId = read.commitId();
            // no failure record: a snapshot calls the contributor of every document, so it leaves none out silently
            return StoreResult.ok(new Snapshot<>(commitId, contribute(scope, files, (key, blobs) -> {
                IndexContributor<? extends E> contributor = contributor(key);
                return contributor.contribute(
                        document(key, commitId, readPaths(contributor, blobs.keySet()), blobs));
            })));
        } catch (IOException e) {
            String type = e.getClass().getSimpleName();
            LOGGER.debug("The snapshot of %s was not built: %s", alias, type);
            return new StoreResult<>(new StoreResult.PassedOn(GitOutcome.FAILED), null, "snapshot: " + type);
        } finally {
            lock.unlock();
        }
    }

    /**
     * Stops the refreshes of the index; the entries stay readable as they were, and {@link #isStale()} answers
     * {@code true} from then on.
     */
    @Override
    public void close() {
        closed = true;
        events.unregister(observer);
    }

    /**
     * Renders the alias and the number of sources only.
     *
     * @return the rendering
     */
    @Override
    public String toString() {
        return "StoreIndex[alias=" + alias + ", sources=" + current.get().size() + "]";
    }

    /** A source branch present on the clone, with the scope it is indexed by and its tip. */
    private record PresentSource(String name, Scope scope, ObjectId tip) {
    }

    /**
     * Reads the tips of the source branches under the lock of the index and publishes the index of those tips: a
     * source whose tip did not move and that holds no record is kept, any other source indexed before re-reads its
     * changed documents, or all of them when the changes cannot be read, a new one is read in full, and a gone one is
     * dropped. Each source is read in isolation: one that cannot be read keeps its previous entries, or stays out when
     * it is new, is logged by its class and marks the index stale; the others are published fresh. A document recorded
     * as failed is skipped while its files are unchanged and its source is at the recorded commit, keeping its previous
     * entry, and its contributor is called again, once, when the source is read at another commit; a record is dropped
     * when a source is read at a commit that holds other files for its document, or none ({@link #read}), when the
     * refresh that called its contributor again with success has published its index, and the records of a source
     * whose branch is gone are dropped before any contributor is called.
     * <p>
     * An exception a contributor throws is not caught: its document is recorded ({@link #contributeRecorded}), the
     * previous index stays published and is marked stale, and the exception propagates.
     *
     * @throws IOException when the references of the clone cannot be read; the previous index stays published
     */
    private void refresh() throws IOException {
        lock.lock();
        boolean published = false;
        try {
            // reset before the references are read: a move nested from here on overtakes this refresh
            movedDuringRefresh = false;
            endedByRecorded = false;
            accepted.clear();
            // read before the references: an index built while the clone lacks a branch it reads stays stale once
            // the branch returned, until the refresh that reads it, so no reader meets it as current in between
            boolean lacking = readsTakenOut();
            Map<String, Source<E>> before = current.get();
            Map<String, Source<E>> next = new HashMap<>();
            List<PresentSource> present = new ArrayList<>();
            for (Ref ref : RepositoryReader.references(repository, StoreReferences.HEADS)) {
                @Nullable Scope scope = scope(ref.getName());
                @Nullable ObjectId tip = ref.getObjectId();
                if (scope != null && tip != null) {
                    present.add(new PresentSource(ref.getName(), scope, tip));
                }
            }
            // a source whose branch is gone takes the records of its documents with it, before any contributor runs,
            // so an exception of a contributor leaves no record of a gone source behind
            Set<String> names = new HashSet<>();
            present.forEach(source -> names.add(source.name()));
            failures.keySet().retainAll(names);
            Set<String> unread = new HashSet<>();
            for (PresentSource source : present) {
                if (!refreshSource(source.name(), source.scope(), source.tip(), before, next)) {
                    unread.add(source.name());
                }
            }
            current.set(Map.copyOf(next));
            // the entries of the accepted retries are published: only now their records go
            accepted.forEach((source, keys) -> keys.forEach(key -> forget(source, key)));
            settle(unread);
            holdsFailedDocument = !failures.isEmpty();
            stale = !unread.isEmpty() || movedDuringRefresh || lacking;
            published = true;
        } finally {
            accepted.clear();
            if (!published) {
                // an IOException of the references or an exception of a contributor: the previous index stays
                // published, and the next save, finalize or fetch of the writer retries
                stale = true;
            }
            lock.unlock();
        }
    }

    /**
     * Puts one source into the next index: kept when its tip did not move, it has no record of a failed document and it
     * was published without a held one ({@link Source#held()}), else read again, so every record is compared with the
     * commit the source is published at; a source that cannot be read keeps its previous entries, or stays out when it
     * is new, is logged by its class and keeps the records of the retries its read accepted, whose entries it does not
     * publish. A document recorded as failed with its current content at the commit the source is read at is skipped and keeps its previous entry,
     * which leaves the source current; one recorded at another commit is passed to its contributor again. An
     * exception a contributor throws is not caught: its document is recorded and the exception leaves the refresh.
     *
     * @return whether the source is current in the next index; {@code false} when it could not be read
     */
    private boolean refreshSource(String ref, Scope scope, ObjectId tip, Map<String, Source<E>> before,
            Map<String, Source<E>> next) {
        @Nullable Source<E> indexed = before.get(ref);
        if (indexed != null && indexed.commit().equals(tip) && indexed.held().isEmpty() && !failures.containsKey(ref)) {
            next.put(ref, indexed);
            return true;
        }
        try {
            next.put(ref, read(ref, scope, indexed, tip));
            return true;
        } catch (IOException e) {
            LOGGER.warn(GitStoreLogMessages.WARN.INDEX_SOURCE_UNREAD, alias, sourceClass(ref), e.getClass().getName());
            // the entries of the retries this read accepted are not published: their records stay
            accepted.remove(ref);
            if (indexed != null) {
                next.put(ref, indexed);
            }
            return false;
        }
    }

    /**
     * The class of a source for the log, never its reference name: {@code main}, a collection branch, the branch of a
     * readable key or a working branch.
     */
    private String sourceClass(String ref) {
        if (StoreReferences.MAIN.equals(ref)) {
            return "main";
        }
        int slash = ref.indexOf('/', StoreReferences.HEADS.length());
        if (slash < 0) {
            return "collection branch";
        }
        @Nullable DocumentCollection collection = collections.get(ref.substring(StoreReferences.HEADS.length(), slash));
        return collection != null && collection.kind() == DocumentCollection.Kind.PER_KEY ? "key branch"
                : "working branch";
    }

    /**
     * The scope of {@code main} and of a snapshot: every indexed collection but the per-key ones, which have no
     * finalized state (GDR-STORE-29).
     */
    private Scope finalized() {
        return new Scope(collections.values().stream()
                .filter(collection -> collection.kind() != DocumentCollection.Kind.PER_KEY).toList(), null, null);
    }

    /**
     * The scope of a branch: {@code main} holds every indexed collection but the per-key ones, a collection branch of a
     * numbered collection its entries, a working branch of a per-document collection its one document, and a branch of
     * a per-key collection the files kept under its readable key; {@code null} for any other branch.
     */
    private @Nullable Scope scope(String ref) {
        if (StoreReferences.MAIN.equals(ref)) {
            return finalized();
        }
        String rest = ref.substring(StoreReferences.HEADS.length());
        int slash = rest.indexOf('/');
        @Nullable DocumentCollection collection = collections.get(slash < 0 ? rest : rest.substring(0, slash));
        if (collection == null) {
            return null;
        }
        if (slash < 0) {
            return collection.kind() == DocumentCollection.Kind.NUMBERED ? new Scope(List.of(collection), null, null)
                    : null;
        }
        String name = rest.substring(slash + 1);
        if (collection.kind() == DocumentCollection.Kind.PER_KEY) {
            return DocumentKey.isReadableKey(name) ? new Scope(List.of(collection), null, name) : null;
        }
        if (collection.kind() != DocumentCollection.Kind.PER_DOCUMENT) {
            return null;
        }
        var key = DocumentKey.of(collection, name);
        return key.isOk() ? new Scope(List.of(collection), key.value(), null) : null;
    }

    /**
     * Reads one source at a commit: only the changed documents when the source was indexed before and the changed
     * paths can be read, otherwise every document. Before any document is read or any contributor is called, every
     * record of the source whose document has, at the commit, files other than the recorded ones, or none, is dropped
     * ({@link #dropChanged}); a record that stays therefore holds the content the document has at the commit. A
     * document read in full that is recorded as failed keeps the entry it had in the indexed source, or stays out.
     */
    private Source<E> read(String source, Scope scope, @Nullable Source<E> indexed, ObjectId tip)
            throws IOException {
        RevCommit commit;
        try (RevWalk walk = RepositoryReader.walk(repository)) {
            // a malformed fetched commit is a CorruptObjectException (RepositoryReader), so its source is unread
            commit = RepositoryReader.parseCommit(walk, tip);
        }
        Map<DocumentCollection, CollectionFiles> enumerated = new HashMap<>();
        dropChanged(source, scope, commit.getTree(), enumerated);
        if (indexed != null) {
            // RepositoryReader.changes returns a tree that ends inside an entry as FAILED, so the source is read in full
            // below, whose tree walk converts the same tree into a CorruptObjectException
            GitResult<List<PathChange>> changes = reader.changes(repository, indexed.commit().name(), commit.name());
            if (changes.isOk()) {
                List<String> paths = Objects.requireNonNull(changes.value()).stream().map(PathChange::path).toList();
                var reread = reread(source, scope, indexed, commit, paths, enumerated);
                return new Source<>(commit.copy(), reread, held(source));
            }
            LOGGER.debug("The changes of a source of %s since its indexed commit were not read: %s", alias,
                    changes.outcome());
        }
        Map<String, Listed> files = files(commit.getTree(), scope);
        var entries = contribute(scope, files,
                (key, blobs) -> contributeRecorded(key, source, blobs, previous(indexed, key), commit));
        return new Source<>(commit.copy(), entries, held(source));
    }

    /**
     * The documents a read of a source has just skipped: those with a record left, except the ones whose contributor
     * completed in this refresh ({@link #accepted}). Every record of the source was compared with the commit before
     * ({@link #dropChanged}) and its document visited by the read, so each of these keeps an older entry, or none.
     */
    private Set<DocumentKey> held(String source) {
        // in the order of recording, in which a refresh retries them
        Set<DocumentKey> held = new LinkedHashSet<>(failures.getOrDefault(source, Map.of()).keySet());
        held.removeAll(accepted.getOrDefault(source, Set.of()));
        return Collections.unmodifiableSet(held);
    }

    /**
     * Drops every record of a source whose document has, in the tree of the commit being read, files other than the
     * recorded ones: another path, another blob id, or no file at all. A record is compared with the commit the source
     * is read at, not with the changed paths since the indexed commit, so a document restored to the content it had at
     * the indexed commit loses its record although no changed path names it. It runs before any contributor of the
     * source is called, so the records are dropped also when a contributor throws later in the same read.
     */
    private void dropChanged(String source, Scope scope, RevTree tree,
            Map<DocumentCollection, CollectionFiles> enumerated) throws IOException {
        @Nullable Map<DocumentKey, Failure> recorded = failures.get(source);
        if (recorded == null) {
            return;
        }
        for (Map.Entry<DocumentKey, Failure> failed : List.copyOf(recorded.entrySet())) {
            if (!failed.getValue().blobs().equals(documentFiles(enumerated, scope, tree, failed.getKey()))) {
                forget(source, failed.getKey());
            }
        }
    }

    /**
     * The files of one document in a tree, by path, from the enumeration of its collection within the scope of the
     * source; empty when it has none.
     */
    private Map<String, Listed> documentFiles(Map<DocumentCollection, CollectionFiles> enumerated, Scope scope,
            RevTree tree, DocumentKey key) throws IOException {
        CollectionFiles collectionFiles = collectionFiles(enumerated, scope, tree, key.collection());
        Map<String, Listed> files = new LinkedHashMap<>();
        for (String path : collectionFiles.documents().getOrDefault(key, List.of())) {
            files.put(path, collectionFiles.files().get(path));
        }
        return files;
    }

    /** The entry a document had in an indexed source, or {@code null} when the source or the document was not indexed. */
    private static <E> @Nullable E previous(@Nullable Source<E> indexed, DocumentKey key) {
        return indexed == null ? null : indexed.entries().getOrDefault(key.collection(), Map.of()).get(key);
    }

    /**
     * Re-reads the documents of the source with a changed path, then every document still recorded as failed on the
     * source and every one the source was published without reading ({@link Source#held()}), and keeps every other
     * entry. The files of a collection are enumerated once per collection, however many of its documents changed,
     * shared with {@link #dropChanged}, which ran before. A recorded document is visited also
     * when no changed path names it, so a new commit of the source that leaves its files as they were calls its
     * contributor again, and a refresh at the commit it failed at skips it where it is seen
     * ({@link #contributeRecorded}); a document that is gone is left out. A held document is visited also when a refresh
     * that published nothing dropped its record: its entry is not that of the content the indexed commit holds, so no
     * changed path would tell that it is still to be read.
     */
    private Map<DocumentCollection, Map<DocumentKey, E>> reread(String source, Scope scope, Source<E> indexed,
            RevCommit commit, List<String> changedPaths, Map<DocumentCollection, CollectionFiles> enumerated)
            throws IOException {
        Map<DocumentCollection, Map<DocumentKey, E>> entries = new LinkedHashMap<>();
        indexed.entries().forEach((collection, values) -> entries.put(collection, new LinkedHashMap<>(values)));
        Set<DocumentKey> visited = new LinkedHashSet<>(DocumentPaths.changed(scope.collections(), changedPaths));
        // the records dropChanged left hold the files their documents have at this commit
        visited.addAll(failures.getOrDefault(source, Map.of()).keySet());
        // no entry of the indexed source was built from the content of these at the indexed commit
        visited.addAll(indexed.held());
        for (DocumentKey key : visited) {
            if (!scope.covers(key)) {
                continue;
            }
            Map<String, Listed> files = documentFiles(enumerated, scope, commit.getTree(), key);
            Map<DocumentKey, E> values = entries.computeIfAbsent(key.collection(), _ -> new LinkedHashMap<>());
            @Nullable E value = files.isEmpty() ? null
                    : contributeRecorded(key, source, files, values.get(key), commit);
            if (value == null) {
                values.remove(key);
            } else {
                values.put(key, value);
            }
        }
        return immutable(entries);
    }

    /**
     * The files of one collection of a tree within the scope of a source, enumerated on the first request and kept
     * for the next.
     */
    private CollectionFiles collectionFiles(Map<DocumentCollection, CollectionFiles> enumerated, Scope scope,
            RevTree tree, DocumentCollection collection) throws IOException {
        CollectionFiles collectionFiles = enumerated.get(collection);
        if (collectionFiles == null) {
            collectionFiles = enumerate(scope, tree, collection);
            enumerated.put(collection, collectionFiles);
        }
        return collectionFiles;
    }

    /**
     * Enumerates the files of one collection of a tree once, those of the one document of the scope only when it
     * holds one ({@link #files}), and groups them into its documents.
     */
    private CollectionFiles enumerate(Scope scope, RevTree tree, DocumentCollection collection) throws IOException {
        @Nullable DocumentKey only = scope.only();
        Map<String, Listed> files = files(tree,
                new Scope(List.of(collection), only != null && only.collection().equals(collection) ? only : null, null));
        return new CollectionFiles(files, DocumentPaths.documents(List.of(collection), files.keySet()));
    }

    /** Takes the entry value of every document of the scope among the files from the given call. */
    private Map<DocumentCollection, Map<DocumentKey, E>> contribute(Scope scope, Map<String, Listed> files,
            DocumentCall<E> call) throws IOException {
        Map<DocumentKey, List<String>> documents = DocumentPaths.documents(scope.collections(), files.keySet());
        Map<DocumentCollection, Map<DocumentKey, E>> entries = new LinkedHashMap<>();
        for (Map.Entry<DocumentKey, List<String>> document : documents.entrySet()) {
            DocumentKey key = document.getKey();
            if (!scope.covers(key)) {
                continue;
            }
            Map<String, Listed> own = new LinkedHashMap<>();
            document.getValue().forEach(path -> own.put(path, files.get(path)));
            @Nullable E value = call.contribute(key, own);
            if (value != null) {
                entries.computeIfAbsent(key.collection(), _ -> new LinkedHashMap<>()).put(key, value);
            }
        }
        return immutable(entries);
    }

    /**
     * Calls the contributor of one document of a refresh, under the lock of the index, unless the document is recorded
     * as failed on this source with the same files and blob ids at the commit the source is read at: then the
     * contributor is not called, the skip is logged ({@code GIT_STORE-117}, with the alias, the source and the key of
     * the document) and the previous entry is returned. A document recorded at another commit of the source is called
     * again, although its files are those it failed with: a new commit of the source retries it once. A record that
     * differs from the document's files at the commit being read was dropped by {@link #dropChanged} before, so a
     * record matched here holds the files the document has at that commit. The contributor is called twice: for the
     * paths it reads ({@link IndexContributor#reads}) and, once their blobs were read, for the entry
     * ({@link IndexContributor#contribute}). Each call runs in a {@code try}/{@code finally} with a completion flag
     * ({@link #recording}): when it does not complete, the {@code finally} records the document with its blob ids and
     * the commit before the exception, which is not caught, leaves the refresh; when both complete, the record of the
     * document is dropped once the refresh has published its index ({@link #accepted}), so a content that the
     * contributor accepts clears it, and a refresh that another document ends calls the contributor again. The blobs
     * are read between the two calls and outside both, so a blob that cannot be read leaves no record: its source is
     * unread ({@code GIT_STORE-113}).
     *
     * @param previous the entry the document had on the source before, returned when it is skipped; {@code null} when
     *                 it had none
     * @param commit   the commit the source is read at
     * @return the entry value of the document, or {@code null} to leave it out
     * @throws IOException if a blob of the document cannot be read; the document is then not recorded
     */
    private @Nullable E contributeRecorded(DocumentKey key, String source, Map<String, Listed> blobs,
            @Nullable E previous, RevCommit commit) throws IOException {
        @Nullable Failure recorded = failures.getOrDefault(source, Map.of()).get(key);
        if (recorded != null && blobs.equals(recorded.blobs()) && recorded.commit().equals(commit)) {
            LOGGER.warn(GitStoreLogMessages.WARN.INDEX_DOCUMENT_SKIPPED, alias, source, key.collection().name(),
                    key.id());
            return previous;
        }
        IndexContributor<? extends E> contributor = contributor(key);
        var failure = new Failure(Map.copyOf(blobs), commit.copy());
        List<String> read = recording(source, key, failure, () -> readPaths(contributor, blobs.keySet()));
        // a blob that cannot be read is no failure of the contributor: its source is unread, the document not recorded
        IndexContributor.Document document = document(key, source, read, blobs);
        @Nullable E value = recording(source, key, failure, () -> contributor.contribute(document));
        if (recorded != null) {
            accepted.computeIfAbsent(source, _ -> new HashSet<>()).add(key);
        }
        return value;
    }

    /**
     * Runs one call of a contributor for a document of a refresh: {@link IndexContributor#reads} for its paths, or
     * {@link IndexContributor#contribute}. An exception is not caught: a completion flag tells the {@code finally} that
     * the call did not return, and the document is recorded on its source before the exception leaves the refresh,
     * together with whether its contributor threw for it before ({@link #known}, {@link #endedByRecorded}).
     *
     * @param failure the record to write when the call does not return
     * @param call    the call of the contributor
     * @param <T>     the type of the result of the call
     * @return the result of the call
     */
    private <T extends @Nullable Object> T recording(String source, DocumentKey key, Failure failure,
            Supplier<T> call) {
        boolean completed = false;
        try {
            T result = call.get();
            completed = true;
            return result;
        } finally {
            if (!completed) {
                // in the order of recording, so a refresh retries the recorded documents of a source in that order
                failures.computeIfAbsent(source, _ -> new LinkedHashMap<>()).put(key, failure);
                // a document the set held already is no newly failing one
                endedByRecorded = !known.computeIfAbsent(source, _ -> new HashSet<>()).add(key);
            }
        }
    }

    /**
     * Keeps, for every source a refresh has just published, only the failing documents the source holds a record of
     * ({@link #known}): every other one was read by that refresh without an exception, is gone, as every document of
     * a source whose branch is gone, or has the content its entry in the index was built from. A source the refresh left
     * unread keeps its documents.
     *
     * @param unread the sources the refresh did not read
     */
    private void settle(Set<String> unread) {
        known.entrySet().removeIf(source -> {
            if (unread.contains(source.getKey())) {
                return false;
            }
            source.getValue().retainAll(failures.getOrDefault(source.getKey(), Map.of()).keySet());
            return source.getValue().isEmpty();
        });
    }

    /** Drops the record of one document on a source, and the source's record once it holds no document. */
    private void forget(String source, DocumentKey key) {
        @Nullable Map<DocumentKey, Failure> recorded = failures.get(source);
        if (recorded != null) {
            recorded.remove(key);
            if (recorded.isEmpty()) {
                failures.remove(source);
            }
        }
    }

    /**
     * The record of a document whose contributor threw during a refresh.
     *
     * @param blobs  each path of the document as the tree listed it, whether or not its content was handed to the
     *               contributor
     * @param commit the commit the source was read at
     */
    private record Failure(Map<String, Listed> blobs, ObjectId commit) {
    }

    /**
     * The paths of one document its contributor reads ({@link IndexContributor#reads}), in the order of the paths. It
     * opens no blob, so an exception that leaves it is one of the contributor.
     */
    private static List<String> readPaths(IndexContributor<?> contributor, Set<String> paths) {
        List<String> read = new ArrayList<>(paths.size());
        for (String path : paths) {
            if (contributor.reads(path)) {
                read.add(path);
            }
        }
        return read;
    }

    /**
     * Reads one document at the paths its contributor reads ({@link #readPaths}), each blob bounded by
     * {@link ExplicitSave#BLOB_LIMIT}: a path that is no regular file, whose object is not opened, and a file above the
     * bound are told without their content. A file the contributor does not read is not opened.
     *
     * @throws IOException if a blob cannot be read
     */
    private IndexContributor.Document document(DocumentKey key, String source, List<String> read,
            Map<String, Listed> blobs) throws IOException {
        Map<String, byte[]> contents = new LinkedHashMap<>();
        Set<String> withheld = new LinkedHashSet<>();
        for (String path : read) {
            Listed listed = Objects.requireNonNull(blobs.get(path));
            if (!listed.regular()) {
                withheld.add(path);
                continue;
            }
            try {
                contents.put(path, ExplicitSave.readBlob(repository, listed.id()));
            } catch (ExplicitSave.BlobTooLargeException _) {
                withheld.add(path);
            }
        }
        return new IndexContributor.Document(key, source, contents, withheld);
    }

    private IndexContributor<? extends E> contributor(DocumentKey key) {
        return Objects.requireNonNull(contributors.get(key.collection()));
    }

    /**
     * The call that yields the entry value of one document: the contributor of a snapshot, or the recorded contribution
     * of a refresh.
     *
     * @param <E> the type of the entry values
     */
    @FunctionalInterface
    private interface DocumentCall<E> {

        @Nullable
        E contribute(DocumentKey key, Map<String, Listed> blobs) throws IOException;
    }

    /**
     * The entries of a tree below the directories of the collections of a scope that are no directory, by path. For
     * the scope of one document, that of a working branch, the walk enters the directories on the way to the
     * document and takes the paths of that document only ({@link DocumentPaths.Within}), so the read of a working
     * branch costs the files of its document, not those of its collection, which holds every document {@code main}
     * held when the branch was created (GDR-STORE-9).
     * <p>
     * A tree of a source branch is fetched, so it may be malformed: JGit 8.0.0 {@code CanonicalTreeParser.parseEntry}
     * raises {@link ArrayIndexOutOfBoundsException} for a tree that ends inside an entry, which means the tree is
     * corrupt; {@link RepositoryReader#read} converts it into the {@link CorruptObjectException} it is, keeping it as
     * the cause, and the source is then unread ({@code GIT_STORE-113}).
     *
     * @throws CorruptObjectException if a tree is malformed, named by the walked tree
     * @throws IOException            if a tree cannot be read
     */
    private Map<String, Listed> files(RevTree tree, Scope scope) throws IOException {
        Map<String, Listed> files = new LinkedHashMap<>();
        if (scope.collections().isEmpty()) {
            return files;
        }
        @Nullable DocumentKey only = scope.only();
        List<String> directories = new ArrayList<>(scope.collections().size());
        scope.collections().forEach(collection -> directories.add(collection.directory()));
        return RepositoryReader.read(tree, "tree", () -> {
            try (TreeWalk walk = RepositoryReader.treeWalk(repository)) {
                walk.addTree(tree);
                if (only != null) {
                    takeDocument(walk, new DocumentPaths.Within(only), files);
                    return files;
                }
                walk.setRecursive(true);
                walk.setFilter(directories.size() == 1 ? PathFilter.create(directories.getFirst())
                        : PathFilterGroup.createFromStrings(directories));
                while (walk.next()) {
                    takeFile(walk, files);
                }
            }
            return files;
        });
    }

    /**
     * Walks a tree for the paths of one document: the walk is not recursive (JGit 8.0.0 {@code TreeWalk}), it enters
     * a directory only when the document lies in or below it and passes over every other entry without reading it.
     */
    private void takeDocument(TreeWalk walk, DocumentPaths.Within document, Map<String, Listed> files)
            throws IOException {
        while (walk.next()) {
            if (!document.takes(walk.getPathString(), walk.isSubtree())) {
                continue;
            }
            if (walk.isSubtree()) {
                walk.enterSubtree();
            } else {
                takeFile(walk, files);
            }
        }
    }

    /**
     * Counts an entry a walk listed and keeps it with whether it is a regular or an executable file: any other entry is
     * told to the contributor that reads its path, and one that becomes a file is a change of its document.
     */
    private void takeFile(TreeWalk walk, Map<String, Listed> files) {
        filesListed.incrementAndGet();
        FileMode mode = walk.getFileMode(0);
        files.put(walk.getPathString(), new Listed(walk.getObjectId(0),
                FileMode.REGULAR_FILE.equals(mode) || FileMode.EXECUTABLE_FILE.equals(mode)));
    }

    private static <E> Map<DocumentCollection, Map<DocumentKey, E>> immutable(
            Map<DocumentCollection, Map<DocumentKey, E>> entries) {
        Map<DocumentCollection, Map<DocumentKey, E>> copy = new HashMap<>();
        entries.forEach((collection, values) -> {
            if (!values.isEmpty()) {
                copy.put(collection, Map.copyOf(values));
            }
        });
        return Map.copyOf(copy);
    }

    /**
     * A separate index of one version or commit (GDR-STORE-9).
     *
     * @param commitId the full id of the commit the snapshot was built from
     * @param entries  the entry values of every indexed document, by collection and key
     * @param <E>      the type of the entry values
     * @since 0.1
     */
    public record Snapshot<E>(String commitId, Map<DocumentCollection, Map<DocumentKey, E>> entries) {

        /**
         * Checks the components and copies the entries.
         *
         * @param commitId the commit id
         * @param entries  the entries
         * @throws NullPointerException if a component, a key or a value is {@code null}
         */
        public Snapshot {
            Objects.requireNonNull(commitId, "commitId");
            Map<DocumentCollection, Map<DocumentKey, E>> copy = new HashMap<>();
            Objects.requireNonNull(entries, "entries").forEach((collection, values) -> copy.put(collection,
                    Map.copyOf(values)));
            entries = Map.copyOf(copy);
        }

        /**
         * Returns the entries of one collection.
         *
         * @param collection the collection
         * @return the entry value of every document of the collection, by key, unmodifiable; empty when there is none
         * @throws NullPointerException if {@code collection} is {@code null}
         */
        public Map<DocumentKey, E> entries(DocumentCollection collection) {
            Objects.requireNonNull(collection, COLLECTION);
            return entries.getOrDefault(collection, Map.of());
        }
    }

    /**
     * The indexed state of one source reference.
     *
     * @param commit  the commit the source is indexed at
     * @param entries the entry values, by collection and key
     * @param held    the documents the source was published without reading, because their contributor had thrown for
     *                the content they have at the commit: each keeps an older entry, or none, until a refresh that reads
     *                the source calls its contributor or skips it again
     * @param <E>     the type of the entry values
     */
    private record Source<E>(ObjectId commit, Map<DocumentCollection, Map<DocumentKey, E>> entries,
    Set<DocumentKey> held) {
    }

    /**
     * What the writer an index was opened over was opened with.
     *
     * @param entry    the entry of the registry
     * @param declared the collections the writer declares
     */
    private record Origin(StoreRepository entry, List<DocumentCollection> declared) {
    }

    /**
     * One path of a document as a tree lists it.
     *
     * @param id      the id of its object
     * @param regular whether it is a regular or an executable file, whose object is its content; {@code false} for a
     *                symbolic link and a gitlink
     */
    private record Listed(ObjectId id, boolean regular) {
    }

    /**
     * The files of one collection of a tree, enumerated once.
     *
     * @param files     the entries below the collection's directory that are no directory, by path
     * @param documents the paths of every document of the collection among them, by key
     */
    private record CollectionFiles(Map<String, Listed> files, Map<DocumentKey, List<String>> documents) {
    }

    /**
     * The documents a source holds.
     *
     * @param collections the collections of the source
     * @param only        the one document of a working branch; {@code null} for every document of the collections
     * @param readableKey the readable key of a branch of a per-key collection, whose files alone it holds;
     *                    {@code null} for any other source
     */
    private record Scope(List<DocumentCollection> collections, @Nullable DocumentKey only,
    @Nullable String readableKey) {

        boolean covers(DocumentKey key) {
            if (only != null) {
                return only.equals(key);
            }
            return collections.contains(key.collection())
                    && (readableKey == null || key.readableKey().filter(readableKey::equals).isPresent());
        }
    }
}
