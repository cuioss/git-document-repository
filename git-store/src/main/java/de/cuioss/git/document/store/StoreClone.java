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

import java.time.Instant;
import java.util.List;
import java.util.Objects;


import de.cuioss.tools.logging.CuiLogger;
import org.eclipse.jgit.lib.Repository;

/**
 * The opened bare clone of one {@link StoreWriter}: its alias, its repository and its notification seam, the listener
 * subscription, the closed flag and {@link #close()}, with the parts that work on it: the writes
 * ({@link CloneWrites}: drafts, listing, save, finalize, expiry), the writes that name an author over them
 * ({@link AuthoredWrites}: draft, save and finalize after the author was resolved through the active person directory)
 * and the fetch with the schedules ({@link CloneSchedules}: fetch, periodic fetch, anchoring). The writer is the public face of the store and delegates
 * every operation here; the behaviour, the locks and their order are those its documentation states.
 * {@link CloneOpening} opens the clone and builds these parts.
 * <p>
 * {@link #close()} sets the closed flag and releases the repository under the anchoring lock of the clone, which every
 * due check of the anchoring holds while it runs and under which it reads the flag ({@link AnchorEngine#dueCheck}): a
 * due check that started before the close ends before the repository is released, and one queued or called after it
 * does nothing. A close issued inside a callback that holds a lock of the clone is refused and leaves the clone open.
 */
final class StoreClone {

    private static final CuiLogger LOGGER = new CuiLogger(StoreClone.class);

    private final StoreRepository entry;
    private final List<DocumentCollection> collections;
    private final ExplicitSave.Clone clone;
    private final StoreEvents events;
    private final ListenerDispatch listeners;
    private final CloneWrites writes;
    private final AuthoredWrites authored;
    private final CloneSchedules schedules;
    private final BranchHold hold;

    /**
     * The parts that work on an opened clone.
     *
     * @param writes    the writes of the clone
     * @param authored  the writes of the clone that name an author, resolved through the active person directory
     * @param schedules the fetch and the schedules of the clone
     * @param hold      the hold of the branches of the clone (GDR-STORE-26)
     */
    record Parts(CloneWrites writes, AuthoredWrites authored, CloneSchedules schedules, BranchHold hold) {
    }

    /**
     * Holds an opened clone with the parts that work on it.
     *
     * @param entry     the entry of the registry the clone was opened for
     * @param declared  the collections the writer of the clone declares
     * @param clone     the opened bare clone with its maintenance, transport and anchoring locks and its closed flag,
     *                  shared with {@code schedules}, a save and a finalize
     * @param events    the notification seam of the clone
     * @param listeners the listener dispatch, the last observer of the events
     * @param parts     the writes, the fetch with the schedules and the hold of the clone
     * @throws NullPointerException if an argument or a part is {@code null}
     */
    StoreClone(StoreRepository entry, List<DocumentCollection> declared, ExplicitSave.Clone clone, StoreEvents events,
            ListenerDispatch listeners, Parts parts) {
        this.entry = Objects.requireNonNull(entry, "entry");
        this.collections = List.copyOf(declared);
        this.clone = Objects.requireNonNull(clone, "clone");
        this.events = Objects.requireNonNull(events, "events");
        this.listeners = Objects.requireNonNull(listeners, "listeners");
        this.writes = Objects.requireNonNull(parts.writes(), "writes");
        this.authored = Objects.requireNonNull(parts.authored(), "authored");
        this.schedules = Objects.requireNonNull(parts.schedules(), "schedules");
        this.hold = Objects.requireNonNull(parts.hold(), "hold");
    }

    /**
     * Returns the branches of the clone its hold holds (GDR-STORE-26), sorted by branch.
     *
     * @return the held branches, possibly none
     */
    List<StoreWriter.HeldBranch> heldBranches() {
        return hold.heldBranches();
    }

    /**
     * Returns the branches the last hold of the clone could not check (GDR-STORE-26), sorted by branch.
     *
     * @return the branches with a fault, possibly none
     */
    List<StoreWriter.BranchFault> branchFaults() {
        return hold.branchFaults();
    }

    /**
     * Returns the branches the clone lacks because no hold could check them (GDR-STORE-26), sorted.
     *
     * @return the full names of the branches, possibly none
     */
    List<String> takenOut() {
        return clone.guard().takenOut().stream().sorted().toList();
    }

    /**
     * Returns how often a branch was taken out of the clone (GDR-STORE-26); see {@link StoreWriter#timesTakenOut}.
     *
     * @param branch the full name of the branch
     * @return the count
     */
    long timesTakenOut(String branch) {
        return clone.guard().timesTakenOut(branch);
    }

    /**
     * Returns the entry of the registry the clone was opened for.
     *
     * @return the entry
     */
    StoreRepository entry() {
        return entry;
    }

    /**
     * Returns the collections the writer of the clone declares.
     *
     * @return the collections as passed when the writer was opened, unmodifiable
     */
    List<DocumentCollection> collections() {
        return collections;
    }

    /**
     * Returns the path of the alias inside the repository of the clone.
     *
     * @return the path, the empty text for the root
     */
    String path() {
        return clone.path();
    }

    /**
     * Returns the alias of the repository of the clone.
     *
     * @return the alias
     */
    String alias() {
        return clone.alias();
    }

    /**
     * Returns the opened clone.
     *
     * @return the repository of the clone
     */
    Repository repository() {
        return clone.repository();
    }

    /**
     * Returns the notification seam of the clone.
     *
     * @return the events
     */
    StoreEvents events() {
        return events;
    }

    /**
     * Expires the drafts of the clone; see {@link StoreWriter#expireDrafts}.
     *
     * @param now the current time
     * @return the result of the expiry
     */
    StoreResult<ExpiryReport> expireDrafts(Instant now) {
        return writes.expiry().expire(now);
    }

    /**
     * Returns the writes of the clone.
     *
     * @return drafts, listing, save, finalize and expiry
     */
    CloneWrites writes() {
        return writes;
    }

    /**
     * Returns the writes of the clone that name an author: draft, save and finalize, each resolving the author through
     * the active person directory first (GDR-STORE-19).
     *
     * @return the author-resolving writes
     */
    AuthoredWrites authored() {
        return authored;
    }

    /**
     * Returns the fetch and the schedules of the clone.
     *
     * @return fetch, periodic fetch and anchoring
     */
    CloneSchedules schedules() {
        return schedules;
    }

    /**
     * Subscribes a listener to a branch, by its full name or its name below {@code refs/heads/}; see
     * {@link StoreWriter#subscribe}. A thread that holds a lock of the guard is refused before the listener is
     * registered, since the subscription may call it before it returns.
     *
     * @throws IllegalStateException with the detail {@value RepositoryGuard#SUBSCRIBE_IN_CALLBACK} for a thread that
     *                               holds a lock of the guard ({@link RepositoryGuard#insideCallback()})
     */
    CommitListener.Subscription subscribe(String branch, CommitListener listener) {
        if (clone.guard().insideCallback()) {
            throw new IllegalStateException(RepositoryGuard.SUBSCRIBE_IN_CALLBACK);
        }
        String full = branch.startsWith(StoreReferences.HEADS) ? branch : StoreReferences.HEADS + branch;
        return listeners.subscribe(full, listener);
    }

    /**
     * Sets the closed flag and releases the opened clone, both under the anchoring lock of the clone, so no due check
     * runs on a released repository and none runs after the close; a second call releases nothing.
     * <p>
     * A close from a thread that holds a lock of the guard ({@link RepositoryGuard#insideCallback()}), a callback
     * inside an operation of the clone, is refused before the anchoring lock is requested, so it never waits: the
     * closed flag is not set, the repository is not released, and {@link GitStoreLogMessages.WARN#CLOSE_REFUSED} is
     * logged with the detail {@value RepositoryGuard#CLOSE_IN_CALLBACK}. A close after the callback returned closes the
     * clone.
     * <p>
     * The events of an operation are emitted after every lock of the clone was released ({@link StoreEvents}), so that
     * a listener can call the writer, {@code close()} included; the close does not wait for that delivery. A close on
     * another thread between the end of an operation and the delivery of its events therefore releases the repository
     * first, and the index and listener reads of that delivery may fail on it: the {@link java.io.IOException} of such
     * a read is caught by the index, which keeps its previous entries and is marked stale, and by the listener
     * dispatch, which delivers nothing, each logged at debug level; any other exception of such a read propagates to
     * the caller of the operation. This is the chosen mechanism; the alternative, to
     * hold the repository open until the delivery ends, would let a close wait for a listener.
     * <p>
     * The close waits for no save, finalize, draft write or draft expiry: it takes neither side of the maintenance lock
     * nor the transport lock. A save or finalize that sleeps in the pause between two attempts after a lost lease
     * ({@link LeasePause}, bounded as GDR-STORE-3 states) reads the closed flag when the pause ends and, when the clone
     * was closed meanwhile, ends as the passed-on {@link de.cuioss.git.document.core.GitOutcome#REJECTED} with the
     * detail {@code <reference>}{@value ExplicitSave#RETRY_CLOSED}, without a further attempt on the released
     * repository. A close between that read and the next attempt, or while an attempt runs, is the close-versus-operation
     * window GDR-STORE-6 states: the operation may then fail on the released repository.
     * <p>
     * The close catches nothing: an exception of the repository's release propagates unchanged to its caller.
     */
    void close() {
        RepositoryGuard guard = clone.guard();
        if (guard.insideCallback()) {
            LOGGER.warn(GitStoreLogMessages.WARN.CLOSE_REFUSED, alias(), RepositoryGuard.CLOSE_IN_CALLBACK);
            return;
        }
        // the opens of other writers of the clone no longer reach the observers of this one
        guard.detach(events);
        guard.anchoring(() -> {
            if (!clone.closed().getAndSet(true)) {
                clone.repository().close();
            }
            return Boolean.TRUE;
        });
    }
}
