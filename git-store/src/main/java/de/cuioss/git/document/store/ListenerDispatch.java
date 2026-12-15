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
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.BiConsumer;


import de.cuioss.tools.logging.CuiLogger;
import org.eclipse.jgit.errors.MissingObjectException;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevSort;
import org.eclipse.jgit.revwalk.RevWalk;
import org.jspecify.annotations.Nullable;

/**
 * The dispatch of the new commits of a branch to its subscribed {@link CommitListener}s (GDR-STORE-10), the last
 * observer of the {@link StoreEvents} of a writer, after every index.
 * <p>
 * Every subscription derives what is new from the Git state, never from the old id of an event. Its <em>start</em> is
 * fixed when it subscribes: the tip the branch has in the clone, or, for a branch the clone does not hold yet, the tip
 * of every branch of the clone. The subscription is registered before its start is read, under its own lock, so an
 * event emitted while it subscribes reaches it and waits until the start is fixed: a commit a save moved the branch to
 * after the start was read is delivered, one it moved to before is part of the start and not delivered again. Its
 * <em>delivered tips</em> are the new ids it has walked, an ancestor of a later one
 * dropped. When an event moves the branch to a new id, the dispatch walks the commits reachable from that id and from
 * neither the start nor a delivered tip, oldest first ({@code RevSort.TOPO} with {@code RevSort.REVERSE}, JGit 7.8.1),
 * and calls the listener with each. Every commit reachable from the branch that was not reachable from the start
 * therefore reaches the listener exactly once, oldest first, whatever order the events of two operations arrive in: a
 * later move dispatched first delivers the earlier commits with it, and the earlier move then finds them delivered. A
 * branch created after the subscription delivers its own commits, and the history it forked from that was not in the
 * clone when the subscription started. Neither start nor delivered tips are persisted: a new writer starts its
 * subscriptions at the tips of the clone and delivers nothing older.
 * <p>
 * The delivery of one subscription is serialised by its lock, so concurrent triggers deliver every commit once, in
 * order. A thread never waits for the lock of a subscription while it is inside a listener call: a listener that calls
 * the store on its own thread, a save included, re-enters the dispatch, and the delivery of a move it caused is queued
 * and runs once the listener returned (for its own subscription) or at once when the other subscription is free, else
 * by the thread that holds it, which drains the queue before it lets go of it. Two listeners that save onto each other's
 * branch on two threads therefore never deadlock. {@link CommitListener.Subscription#close} takes the lock, so it waits
 * for a delivery in progress and no call starts after it returned; called from within a listener of another
 * subscription it does not wait, so it cannot deadlock either, and only stops the calls not yet started.
 * <p>
 * A listener is not isolated (GDR-STORE-10): an exception it throws propagates unchanged out of the dispatch to the
 * caller of the save, finalize or fetch that triggered it, or of {@code subscribe} when the subscription drains a move
 * queued while it started. The commit stays pushed, and the listeners of the subscriptions after it are not called.
 * A dispatch within a listener call, of a save the listener makes, works like any other, except that it walks no
 * subscription whose lock the thread holds, the one of that call among them: it delivers the branches its operation
 * moved and catches the other subscriptions up, so it can call another listener, and an exception that listener throws
 * propagates out of that save and, unless the calling listener handles it, out of the calling listener's call, which
 * then counts as left by an exception, as if its listener had thrown.
 * A dispatch calls the subscriptions in ascending order of when a call of their listener was last left by an
 * exception, one never left so first and equal ones in the order of subscription, so such a subscription goes behind
 * every one whose call no exception has left since, and a listener that throws on every commit keeps no other from
 * being handed its commits. A move is queued for every subscription of its branch once every index was called, also
 * when one threw, and before any listener is called ({@link #queue}), and every dispatch, also one within a listener
 * call, drains every subscription with a queued move, not only those of the branches it moved ({@link #moved}), so a
 * subscription skipped because another listener or an {@link IndexContributor} threw receives its commits with a later
 * dispatch of the writer, whichever branch that dispatch moved: each other subscription, which goes behind it once an
 * exception left a call of its listener, and each document whose contributor newly fails, which keeps its emission from
 * reaching the dispatch, can delay that by at most one save, finalize or fetch that moves a reference: every index is called also
 * when another one throws, so the first newly failing document of each index is recorded by the same operation.
 * The indexes were called before the dispatch, but that does not mean they hold the commit: an index whose refresh a
 * contributor ended keeps its previous state until a later save, finalize or fetch refreshes it, and the document the contributor
 * threw on keeps its previous entry while its content is unchanged. Every commit of the move a listener was handed
 * when an exception left its call, the one of that call included, counts as delivered, so none is delivered again;
 * the later commits of that move stay queued, its new id put back, and are delivered, oldest first, by the next
 * delivery of the subscription, also when the next move of the branch no longer reaches them. Queuing never waits,
 * and a queued move is walked only under the lock of its subscription, so it is neither lost nor delivered twice;
 * a subscription the dispatch did not move is drained only while its lock is free ({@code tryLock}), and the thread
 * that holds it drains the queue before it lets go, so the catch-up never waits for another subscription and cannot
 * deadlock. A subscription whose listener throws inside {@code subscribe} is closed before the exception propagates,
 * since no handle reaches its caller: it stays registered for no later move, and the commits still queued are never
 * delivered. A walk that fails to read the clone delivers nothing and keeps the delivered tips; every commit of the
 * walk is parsed through {@link CommitParsing}, so a malformed fetched commit, which JGit 7.8.1 reads with an
 * unchecked exception, is such a failure ({@code CorruptObjectException}) and never reaches the caller of the
 * operation. The dispatch reads neither a committer time nor a tree.
 */
final class ListenerDispatch implements StoreEvents.Observer {

    private static final CuiLogger LOGGER = new CuiLogger(ListenerDispatch.class);

    /** How deep the current thread is inside listener calls, of every dispatch; absent outside any. */
    private static final ThreadLocal<int[]> CALLBACK_DEPTH = new ThreadLocal<>();

    private final String alias;
    private final Repository repository;
    private final List<Subscription> subscriptions = new CopyOnWriteArrayList<>();

    /** The numbers of the exceptions that left calls of the listeners of this dispatch, ascending from 1. */
    private final AtomicLong failures = new AtomicLong();

    /**
     * Creates the dispatch of a clone.
     *
     * @param alias      the alias of the repository, for the log
     * @param repository the opened clone
     * @throws NullPointerException if an argument is {@code null}
     */
    ListenerDispatch(String alias, Repository repository) {
        this.alias = Objects.requireNonNull(alias, "alias");
        this.repository = Objects.requireNonNull(repository, "repository");
    }

    /**
     * Subscribes a listener to a branch, starting at the tip the branch has in the clone now, or at the tips of every
     * branch when the clone does not hold it. The subscription is registered first and its start read after, both
     * under its lock, so an event emitted meanwhile is delivered against that start once it is fixed.
     *
     * @param branch   the full name of the branch
     * @param listener the listener
     * @return the subscription
     * @throws NullPointerException if an argument is {@code null}
     */
    CommitListener.Subscription subscribe(String branch, CommitListener listener) {
        Objects.requireNonNull(branch, "branch");
        Objects.requireNonNull(listener, "listener");
        return subscribe(branch, listener, () -> {
            // no pause after the start outside the tests
        });
    }

    /**
     * Subscribes a listener like {@link #subscribe(String, CommitListener)}, with a pause point after the start was
     * read and before {@code subscribe} returns, through which a test moves the branch and emits its event in the
     * window where a subscription that registered only after reading its start would miss the commit. An exception the
     * listener throws on a move queued meanwhile propagates unchanged, after the subscription was closed, since no
     * handle reaches the caller.
     *
     * @param branch   the full name of the branch
     * @param listener the listener
     * @param pause    run after the registration and the read of the start, with the subscription's lock held
     * @return the subscription
     * @throws NullPointerException if an argument is {@code null}
     */
    CommitListener.Subscription subscribe(String branch, CommitListener listener, Runnable pause) {
        Objects.requireNonNull(branch, "branch");
        Objects.requireNonNull(listener, "listener");
        Objects.requireNonNull(pause, "pause");
        var subscription = new Subscription(branch, listener);
        // a new lock no other thread knows yet: taking it never waits
        subscription.lock.lock();
        boolean started = false;
        try {
            subscriptions.add(subscription);
            subscription.start = start(branch);
            pause.run();
            started = true;
        } finally {
            if (!started) {
                subscriptions.remove(subscription);
            }
            subscription.lock.unlock();
        }
        boolean drained = false;
        try {
            subscription.drainWhileFree();
            drained = true;
        } finally {
            if (!drained) {
                // a listener threw on a move queued while it subscribed: no handle reaches the caller, who could never
                // close the subscription, so it is closed before the exception propagates
                subscription.close();
            }
        }
        return subscription;
    }

    /**
     * Queues the new id of every moved branch for each subscription of that branch, once every index was called and
     * before any listener is, also when an index threw, so no thread hands the move to a listener before the indexes
     * were called and an exception of an index cannot keep the move from the subscription's next delivery. Queuing
     * never waits.
     *
     * @param updates the moved references of one operation
     */
    @Override
    public void queue(List<StoreEvents.Update> updates) {
        forEachMove(updates, (subscription, newId) -> subscription.pending.add(newId));
    }

    /**
     * Delivers the moves of one operation and catches up every other subscription. A move not queued yet by
     * {@link #queue} is queued first. Then every subscription with a queued id is drained, those no call of whose
     * listener an exception left first, in the order of subscription, then the others, the one whose call was left so
     * longest ago first: one of a branch this operation moved as a delivery does it, waiting for its lock outside a
     * listener call; any other while its lock is free, so a subscription whose delivery an exception skipped before
     * receives its commits now, whichever branch moved, and no thread waits for the lock of a subscription it did not
     * move. Within a listener call the same holds, also for the catch-up, except that no subscription whose lock the
     * thread holds is walked, so the calls of one subscription never overlap; an exception of a listener caught up there
     * leaves this operation and, unless the calling listener handles it, the call of that listener. The first exception
     * that leaves a call ends the loop, and the subscriptions after it keep their queue for the next save, finalize or fetch that moves a reference; since
     * the subscription of that call then comes after them, a subscription whose calls an exception keeps leaving keeps
     * no other from its commits for more than one operation.
     *
     * @param updates the moved references of one operation
     */
    @Override
    public void moved(List<StoreEvents.Update> updates) {
        List<Subscription> movedHere = new ArrayList<>();
        forEachMove(updates, (subscription, newId) -> {
            // an emission queued it already; a move handed over without queue is queued here
            if (!subscription.pending.contains(newId)) {
                subscription.pending.add(newId);
            }
            if (!movedHere.contains(subscription)) {
                movedHere.add(subscription);
            }
        });
        for (Turn turn : turns()) {
            Subscription subscription = turn.subscription();
            if (movedHere.contains(subscription)) {
                subscription.deliver();
            } else {
                subscription.catchUp();
            }
        }
    }

    /**
     * The subscriptions in the order this dispatch calls them: ascending by when a call of their listener was last left
     * by an exception, one never left so first, and in the order of subscription among equal ones. The numbers are read
     * once, into the turns, before sorting, so a listener throwing on another thread meanwhile cannot break the
     * comparison; the list of subscriptions itself is never reordered, so a move queued on another thread meanwhile
     * reaches every subscription.
     */
    private List<Turn> turns() {
        List<Turn> turns = new ArrayList<>();
        for (Subscription subscription : subscriptions) {
            turns.add(new Turn(subscription, subscription.lastFailure));
        }
        // List.sort is stable: equal numbers keep the order of subscription
        turns.sort(Comparator.comparingLong(Turn::lastFailure));
        return turns;
    }

    /**
     * A subscription with the number it had when a dispatch took its snapshot.
     *
     * @param subscription the subscription
     * @param lastFailure  the number of the last exception that left a call of its listener, {@code 0} for none
     */
    private record Turn(Subscription subscription, long lastFailure) {
    }

    /** Calls the action with every subscription of a moved branch and the new id of the branch. */
    private void forEachMove(List<StoreEvents.Update> updates, BiConsumer<Subscription, ObjectId> action) {
        for (StoreEvents.Update update : updates) {
            @Nullable String newId = update.newId();
            if (newId == null || !update.ref().startsWith(StoreReferences.HEADS)) {
                continue;
            }
            ObjectId moved = ObjectId.fromString(newId);
            for (Subscription subscription : subscriptions) {
                if (subscription.branch.equals(update.ref())) {
                    action.accept(subscription, moved);
                }
            }
        }
    }

    /** The start of a subscription: the tip of the branch, else the tip of every branch of the clone. */
    private List<ObjectId> start(String branch) {
        try {
            Ref ref = repository.exactRef(branch);
            @Nullable ObjectId tip = ref == null ? null : ref.getObjectId();
            if (tip != null) {
                return List.of(tip);
            }
            List<ObjectId> tips = new ArrayList<>();
            for (Ref other : repository.getRefDatabase().getRefsByPrefix(StoreReferences.HEADS)) {
                @Nullable ObjectId id = other.getObjectId();
                if (id != null) {
                    tips.add(id);
                }
            }
            return List.copyOf(tips);
        } catch (IOException e) {
            LOGGER.debug("The start of a subscription was not read: %s", e.getClass().getName());
            return List.of();
        }
    }

    /** Whether the current thread is inside a listener call. */
    private static boolean inCallback() {
        int[] depth = CALLBACK_DEPTH.get();
        return depth != null && depth[0] > 0;
    }

    private static void enterCallback() {
        int[] depth = CALLBACK_DEPTH.get();
        if (depth == null) {
            depth = new int[1];
            CALLBACK_DEPTH.set(depth);
        }
        depth[0]++;
    }

    private static void leaveCallback() {
        int[] depth = Objects.requireNonNull(CALLBACK_DEPTH.get(), "entered before");
        depth[0]--;
        if (depth[0] == 0) {
            CALLBACK_DEPTH.remove();
        }
    }

    /** Marks a commit uninteresting; one the clone no longer holds marks nothing. */
    private static void uninteresting(RevWalk walk, ObjectId commit) throws IOException {
        try {
            walk.markUninteresting(CommitParsing.parseCommit(walk, commit));
        } catch (MissingObjectException e) {
            LOGGER.debug("A boundary commit is no longer in the clone");
        }
    }

    /** One listener on one branch, with its start and its delivered tips. */
    private final class Subscription implements CommitListener.Subscription {

        private final String branch;
        private final CommitListener listener;
        private final ReentrantLock lock = new ReentrantLock();

        /** The start, fixed once by {@link #subscribe} under {@link #lock} before any walk; guarded by it. */
        private List<ObjectId> start = List.of();

        /** The new ids still to walk, queued by any thread without waiting. */
        private final Queue<ObjectId> pending = new ConcurrentLinkedQueue<>();

        /** The new ids walked, none an ancestor of another; guarded by {@link #lock}. */
        private List<ObjectId> delivered = List.of();

        private volatile boolean closed;

        /**
         * The number of the last exception that left a call of its listener, drawn from {@link #failures} in a finally
         * block of the call; {@code 0} while none did. Orders the subscriptions of a dispatch ({@link #turns}).
         */
        private volatile long lastFailure;

        Subscription(String branch, CommitListener listener) {
            this.branch = branch;
            this.listener = listener;
        }

        /**
         * Delivers the queued moves of a branch the operation moved. Inside a listener call the thread never waits for
         * the lock: the moves are walked at once only when the lock is free, else by the thread that holds it.
         */
        void deliver() {
            if (lock.isHeldByCurrentThread()) {
                return;
            }
            if (!inCallback()) {
                lock.lock();
                try {
                    drain();
                } finally {
                    lock.unlock();
                }
            }
            drainWhileFree();
        }

        /**
         * Delivers the moves still queued from an earlier operation, whose delivery an exception skipped, while the lock
         * is free; never waits. Within a call of its own listener the thread holds the lock already, and nothing is
         * walked, so the calls of one subscription never overlap.
         */
        void catchUp() {
            if (!lock.isHeldByCurrentThread()) {
                drainWhileFree();
            }
        }

        /**
         * Drains the queue as long as the lock is free, checking again after each release, so a move a thread queued
         * without waiting is walked by whoever holds the lock last.
         */
        private void drainWhileFree() {
            while (!pending.isEmpty() && lock.tryLock()) {
                try {
                    drain();
                } finally {
                    lock.unlock();
                }
            }
        }

        /** Walks every queued new id; with the lock held. */
        private void drain() {
            for (ObjectId next = pending.poll(); next != null; next = pending.poll()) {
                if (closed) {
                    pending.clear();
                    return;
                }
                walk(next);
            }
        }

        /** Walks the commits up to a new id that the subscription does not have, oldest first, and calls the listener. */
        private void walk(ObjectId newId) {
            List<ObjectId> commits;
            try {
                commits = commits(newId);
            } catch (IOException e) {
                LOGGER.debug("The new commits of a subscribed branch in %s were not read: %s", alias,
                        e.getClass().getName());
                return;
            }
            for (int index = 0; index < commits.size(); index++) {
                if (closed) {
                    return;
                }
                boolean returned = false;
                try {
                    call(commits.get(index));
                    returned = true;
                } finally {
                    if (!returned) {
                        // an exception left the call, thrown by the listener or by one a save within the call
                        // reached: its subscription moves behind every one whose call no exception left since
                        lastFailure = failures.incrementAndGet();
                        // every commit of this move it was handed, the one that threw included,
                        // counts as delivered, also one that is no ancestor of the one that threw (a parent of a merge
                        // on another line); the later ones of this move stay queued, their new id put back for the
                        // next delivery of the subscription, which walks it against the advanced delivered tips. The
                        // exception ends this drain, so the id put back is not walked again by it
                        for (ObjectId handed : commits.subList(0, index + 1)) {
                            delivered = advanced(handed);
                        }
                        if (index < commits.size() - 1) {
                            pending.add(newId);
                        }
                    }
                }
            }
            if (!commits.isEmpty()) {
                delivered = advanced(newId);
            }
        }

        private void call(ObjectId commit) {
            enterCallback();
            try {
                listener.committed(branch, commit.name());
            } finally {
                leaveCallback();
            }
        }

        /** The commits reachable from the new id and from neither the start nor a delivered tip, oldest first. */
        private List<ObjectId> commits(ObjectId newId) throws IOException {
            List<ObjectId> commits = new ArrayList<>();
            try (RevWalk walk = new RevWalk(repository)) {
                walk.sort(RevSort.TOPO, true);
                walk.sort(RevSort.REVERSE, true);
                walk.markStart(CommitParsing.parseCommit(walk, newId));
                for (ObjectId known : start) {
                    uninteresting(walk, known);
                }
                for (ObjectId known : delivered) {
                    uninteresting(walk, known);
                }
                for (RevCommit commit = CommitParsing.next(walk, newId); commit != null;
                     commit = CommitParsing.next(walk, newId)) {
                    commits.add(commit.copy());
                }
            }
            return commits;
        }

        /** The delivered tips after a walk up to a new id: the new id and every former tip not an ancestor of it. */
        private List<ObjectId> advanced(ObjectId newId) {
            List<ObjectId> next = new ArrayList<>();
            next.add(newId);
            try (RevWalk walk = new RevWalk(repository)) {
                for (ObjectId known : delivered) {
                    if (!CommitParsing.isMergedInto(walk, CommitParsing.parseCommit(walk, known),
                            CommitParsing.parseCommit(walk, newId))) {
                        next.add(known);
                    }
                }
            } catch (IOException e) {
                LOGGER.debug("The delivered tips of a subscribed branch in %s were not compared: %s", alias,
                        e.getClass().getName());
                delivered.stream().filter(known -> !next.contains(known)).forEach(next::add);
            }
            return List.copyOf(next);
        }

        /**
         * Unsubscribes. Marks the subscription closed, so a delivery in progress starts no further call, then takes the
         * lock, so the call in progress ends first and no call starts afterwards; from within a listener call of
         * another subscription it does not wait, and stops only the calls not yet started.
         */
        @Override
        public void close() {
            closed = true;
            boolean locked;
            if (inCallback()) {
                locked = lock.tryLock();
            } else {
                lock.lock();
                locked = true;
            }
            try {
                subscriptions.remove(this);
                pending.clear();
            } finally {
                if (locked) {
                    lock.unlock();
                }
            }
        }
    }
}
