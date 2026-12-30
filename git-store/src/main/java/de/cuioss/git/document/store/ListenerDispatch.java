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
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;


import de.cuioss.git.document.core.ReferenceListingException;
import de.cuioss.git.document.core.RepositoryReader;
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
 * neither the start nor a delivered tip, oldest first ({@code RevSort.TOPO} with {@code RevSort.REVERSE}, JGit 8.0.0),
 * and calls the listener with each. Every commit reachable from the branch that was not reachable from the start
 * therefore reaches the listener exactly once, oldest first, whatever order the events of two operations arrive in: a
 * later move dispatched first delivers the earlier commits with it, and the earlier move then finds them delivered. A
 * branch created after the subscription delivers its own commits, and the history it forked from that was not in the
 * clone when the subscription started. Neither start nor delivered tips are persisted: a new writer starts its
 * subscriptions at the tips of the clone and delivers nothing older. An event whose new id the branch of the clone no
 * longer reaches when it arrives is not delivered while the hold of the writer holds the branch ({@link #moved}): the
 * hold may have taken the branch back before it after the operation released its locks (GDR-STORE-26), and its commits
 * reach the listener with the move that makes the branch reach them again. An unheld branch is delivered to whatever it
 * reaches, so an accepted save whose local branch could not follow it is delivered at the push. A move queued again
 * after a listener threw is checked the same way, so no commit the hold holds the branch before reaches a listener.
 * <p>
 * The delivery of one subscription is serialised by its lock, so concurrent triggers deliver every commit once, in
 * order. A thread never waits for the lock of a subscription while it is inside a listener call: a listener that calls
 * the store on its own thread, a save included, re-enters the dispatch, and the delivery of a move it caused is queued
 * and runs once the listener returned (for its own subscription) or at once when the other subscription is free, else
 * by the thread that holds it, which drains the queue before it lets go of it. Two listeners that save onto each other's
 * branch on two threads therefore never deadlock. {@link CommitListener.Subscription#close} takes the lock, so it waits
 * for a delivery in progress and no call starts after it returned; called from within a listener of another
 * subscription, a call of an index, a {@link SaveStep} or an anchor provider it does not wait, so it cannot deadlock
 * either, and only stops the calls not yet started.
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
 * being handed its commits. The order is checked again once the dispatch holds the lock of a subscription, since an
 * exception may have left a call of its listener on another thread after the dispatch took the order: only then, and
 * only while another subscription with a queued move, whose lock the dispatch did not find taken, comes before it, the
 * dispatch defers the subscription, so of two overlapping operations the second does not call a listener that just
 * threw before one that did not. A subscription whose number is still the one the dispatch took keeps its turn, so one
 * merely busy on another thread delays no other. A deferred subscription is drained once that other one is: the thread
 * of another dispatch that drains a subscription resumes every subscription another dispatch deferred, while its lock
 * is free, and the deferring thread tries again itself when the other one no longer has a queued move by the time it
 * released the lock; one its own dispatch deferred and no other resumed waits for the next save, finalize or fetch.
 * A move is queued for every subscription of its branch once every index was called, also
 * when one threw, and before any listener is called ({@link #queue}), and every dispatch, also one within a listener
 * call, drains every subscription with a queued move, not only those of the branches it moved ({@link #moved}), so a
 * subscription skipped because another listener or an {@link IndexContributor} threw receives its commits with a later
 * dispatch of the writer, whichever branch that dispatch moved: each other subscription, which goes behind it once an
 * exception left a call of its listener, and each document whose contributor newly fails, which keeps its emission from
 * reaching the dispatch, can delay that by at most one save, finalize or fetch that moves a reference: every index is called also
 * when another one throws, so the first newly failing document of each index is recorded by the same operation. A
 * document an index already holds a failure of delays nothing: an emission whose index refresh ends at such a document,
 * by a retry that throws again, reaches the dispatch before that exception leaves the emission
 * ({@link StoreEvents}), and an exception a listener throws then is kept as suppressed.
 * The indexes were called before the dispatch, but that does not mean they hold the commit: an index whose refresh a
 * contributor ended keeps its previous state until a later save, finalize or fetch refreshes it, and the document the
 * contributor threw on keeps its previous entry until its content changes or a retry completes, the contributor being
 * called for it again with every new commit of its source. Every commit of the move a listener was handed
 * when an exception left its call, the one of that call included, counts as delivered, so none is delivered again;
 * the later commits of that move stay queued, its new id put back, and are delivered, oldest first, by the next
 * delivery of the subscription, also when the next move of the branch no longer reaches them, unless the hold of the
 * writer holds the branch then and the branch no longer reaches the id: the move is dropped like any other, and since
 * the delivered tips hold every commit handed so far, the later commits reach the listener with the move that makes the
 * branch reach them again. Queuing never waits,
 * and a queued move is walked only under the lock of its subscription, so it is neither lost nor delivered twice;
 * a subscription the dispatch did not move, or one it resumes, is drained only while its lock is free
 * ({@code tryLock}), and the thread that holds it drains the queue before it lets go, or tries again after a deferral,
 * so the catch-up never waits for another subscription and cannot deadlock. A thread inside a call of an index, an
 * {@link IndexContributor} that saves, finalizes or fetches, holds the index lock of the clone, which a listener
 * may wait for with an operation of its own: on that thread a delivery and a {@code close} take the lock of a
 * subscription only while it is free, as inside a listener call, and the thread that holds it delivers the queued
 * moves. A subscription whose listener throws inside
 * {@code subscribe} is closed before the exception propagates, since no handle reaches its caller: it stays registered
 * for no later move, and the commits still queued are never delivered. A walk that fails to read the clone delivers
 * nothing, keeps the delivered tips and loses no move: its new id is queued again and walked by the next dispatch of
 * any writer of the clone, the listener is told once that it may lag ({@link CommitListener#missed},
 * {@code GIT_STORE-127}), and the walk that reads the commits calls it with the new id also when no commit is new to
 * it. Every commit of the walk is parsed through {@link RepositoryReader}, so a
 * malformed fetched commit, which JGit 8.0.0 reads with an unchecked exception, is such a failure
 * ({@code CorruptObjectException}) and never reaches the caller of the operation. A branch that returns after the
 * clone lacked it because no hold could check it ({@link StoreEvents.Update#returned()}, GDR-STORE-26) calls every
 * listener of the branch with its tip the same way, also one that was handed that commit before. The dispatch reads neither a
 * committer time nor a tree.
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

    /** Whether the hold of the writer holds a branch, by its full name (GDR-STORE-26). */
    private final Predicate<String> held;

    /**
     * Whether the current thread holds the index lock of the clone, inside a refresh or a snapshot of an index, or
     * another lock of the clone, inside a {@link SaveStep} or a call of an anchor provider. Never for a dispatch
     * without events of a writer.
     */
    private final AtomicReference<BooleanSupplier> insideIndex = new AtomicReference<>(() -> false);

    /**
     * Creates the dispatch of a clone whose branches no hold holds back: every move is delivered.
     *
     * @param alias      the alias of the repository, for the log
     * @param repository the opened clone
     * @throws NullPointerException if an argument is {@code null}
     */
    ListenerDispatch(String alias, Repository repository) {
        this(alias, repository, branch -> false);
    }

    /**
     * Creates the dispatch of a clone whose branches the hold of the writer may hold back.
     *
     * @param alias      the alias of the repository, for the log
     * @param repository the opened clone
     * @param held       whether the hold of the writer holds a branch, by its full name ({@link BranchHold#held})
     * @throws NullPointerException if an argument is {@code null}
     */
    ListenerDispatch(String alias, Repository repository, Predicate<String> held) {
        this.alias = Objects.requireNonNull(alias, "alias");
        this.repository = Objects.requireNonNull(repository, "repository");
        this.held = Objects.requireNonNull(held, "held");
    }

    @Override
    public void attached(BooleanSupplier insideIndex) {
        this.insideIndex.set(Objects.requireNonNull(insideIndex, "insideIndex"));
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
     * @throws UncheckedIOException if the clone does not answer the branch and its branches cannot be listed in full;
     *                              the listener is not registered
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
     * @throws UncheckedIOException if the branch does not exist yet and the branches of the clone cannot be listed
     *                              in full; the listener is not registered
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
                // closed under its lock: an emission that picked the subscription meanwhile delivers nothing
                subscription.closed = true;
                subscription.pending.clear();
                subscriptions.remove(subscription);
            }
            subscription.lock.unlock();
        }
        boolean drained = false;
        try {
            // its own number is its turn, so it never yields; it resumes no other subscription
            subscription.drainWhileFree(new Pass(false), subscription.lastFailure);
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
     * were called and an exception of an index cannot keep the move from the subscription's next delivery: the
     * delivery of the same emission when the index threw for a document it holds a failure of, a later one when the
     * document newly fails ({@link StoreEvents}). Queuing
     * never waits. A move to an id the branch of the clone no longer reaches when the event arrives is not queued while
     * the hold of the writer holds the branch: the event is emitted after its operation released its locks, so a later
     * hold may already have taken the branch back before the id (GDR-STORE-26); its commits reach the listener with the
     * move that makes the branch reach them again. A branch the hold does not hold is queued to whatever it reaches, so
     * the commit of an accepted save or finalize whose local branch could not follow it reaches the listener at the
     * push. A branch that cannot be read is queued as before. A queued move is checked the same way again when it is
     * walked, since a later hold may take the branch back while it waits in the queue. An id already queued for a
     * subscription is not queued twice.
     *
     * @param updates the moved references of one operation
     */
    @Override
    public void queue(List<StoreEvents.Update> updates) {
        forEachMove(updates, true, Subscription::queue);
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
     * no other from its commits for more than one operation. A move the hold of the writer keeps from the queue
     * ({@link #queue}) is not delivered either.
     *
     * @param updates the moved references of one operation
     */
    @Override
    public void moved(List<StoreEvents.Update> updates) {
        List<Subscription> movedHere = new ArrayList<>();
        // the recall of a returned branch belongs to the queuing of its emission: set here once more, it would call
        // the listener a second time when another dispatch delivered the queued move in between
        forEachMove(updates, false, (subscription, newId) -> {
            // an emission queued it already; a move handed over without queue is queued here
            subscription.queue(newId);
            if (!movedHere.contains(subscription)) {
                movedHere.add(subscription);
            }
        });
        var pass = new Pass(true);
        for (Turn turn : turns()) {
            Subscription subscription = turn.subscription();
            if (movedHere.contains(subscription)) {
                subscription.deliver(pass, turn.lastFailure());
            } else {
                subscription.catchUp(pass, turn.lastFailure());
            }
        }
    }

    /**
     * Reads again, for an operation that moved nothing, the queued moves whose commits an earlier walk could not read
     * ({@link Subscription#walk}), so a failure of the clone that has ended delays a listener by no more than the next
     * save, finalize or fetch of a writer of the clone, also one that moves no reference. A subscription without such a move is
     * left to the next operation that moves one; each is drained only while its lock is free.
     */
    @Override
    public void unchanged() {
        var pass = new Pass(true);
        for (Turn turn : turns()) {
            if (turn.subscription().unread) {
                turn.subscription().catchUp(pass, turn.lastFailure());
            }
        }
    }

    /**
     * One pass of a dispatch over the subscriptions: whether it resumes the subscriptions other dispatches deferred, and
     * the subscriptions whose lock it found taken, confined to the thread of the pass.
     */
    private static final class Pass {

        private final boolean resumes;
        private final List<Subscription> skipped = new ArrayList<>();
        private final List<Subscription> unread = new ArrayList<>();

        private Pass(boolean resumes) {
            this.resumes = resumes;
        }

        /** Records a subscription whose lock this pass found taken by another thread. */
        private void skip(Subscription subscription) {
            if (!skipped.contains(subscription)) {
                skipped.add(subscription);
            }
        }

        /** Whether this pass found the lock of a subscription taken. */
        private boolean skipped(Subscription subscription) {
            return skipped.contains(subscription);
        }

        /** Records a subscription whose queued move this pass could not read: it is left to the next dispatch. */
        private void markUnread(Subscription subscription) {
            if (!unread.contains(subscription)) {
                unread.add(subscription);
            }
        }

        /** Whether this pass could not read a queued move of a subscription. */
        private boolean unread(Subscription subscription) {
            return unread.contains(subscription);
        }
    }

    /**
     * A subscription that yielded its turn ({@link Subscription#drain}): the pass that yielded it and the number of its
     * listener that pass took.
     *
     * @param pass        the pass of the dispatch that yielded
     * @param lastFailure the number the dispatch took for the subscription in its turns
     */
    private record Deferral(Pass pass, long lastFailure) {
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

    /**
     * Calls the action with every subscription of a moved branch and the new id of the branch, unless the hold of the
     * writer holds the branch and the branch of the clone no longer reaches the new id.
     *
     * @param recalls whether a branch that returned marks its subscriptions to call the listener with its tip also
     *                when no commit of it is new ({@link Subscription#returnedAt})
     */
    private void forEachMove(List<StoreEvents.Update> updates, boolean recalls,
            BiConsumer<Subscription, ObjectId> action) {
        for (StoreEvents.Update update : updates) {
            @Nullable String newId = update.newId();
            if (newId == null || !update.ref().startsWith(StoreReferences.HEADS)) {
                continue;
            }
            forMove(update.ref(), ObjectId.fromString(newId), recalls && update.returned(), action);
        }
    }

    /**
     * Hands one move of a branch to its subscriptions, as {@link #forEachMove} says.
     *
     * @param again whether the branch returned, so the listener reads it again: a branch the clone lacked unchecked
     *              is back
     */
    private void forMove(String branch, ObjectId moved, boolean again, BiConsumer<Subscription, ObjectId> action) {
        boolean reached = false;
        for (Subscription subscription : subscriptions) {
            if (subscription.branch.equals(branch) && (reached || !held.test(branch) || reaches(branch, moved))) {
                reached = true;
                if (again) {
                    subscription.returnedAt.add(moved);
                }
                action.accept(subscription, moved);
            }
        }
    }

    /** Whether the branch of the clone reaches a commit, its tip included; {@code true} when it cannot be read. */
    private boolean reaches(String branch, ObjectId commit) {
        try (RevWalk walk = RepositoryReader.walk(repository)) {
            @Nullable Ref ref = RepositoryReader.reference(repository, branch).orElse(null);
            @Nullable ObjectId tip = ref == null ? null : ref.getObjectId();
            boolean reached = tip != null && RepositoryReader.isMergedInto(walk, RepositoryReader.parseCommit(walk, commit),
                    RepositoryReader.parseCommit(walk, tip));
            if (!reached) {
                LOGGER.debug("A move of a subscribed branch in %s the branch no longer reaches is not delivered",
                        alias);
            }
            return reached;
        } catch (IOException e) {
            LOGGER.debug("The tip of a subscribed branch in %s was not compared: %s", alias, e.getClass().getName());
            return true;
        }
    }

    /**
     * The start of a subscription: the tip of the branch, else the tip of every branch of the clone.
     *
     * @throws UncheckedIOException if the clone does not answer the branch and its branches cannot be listed in full,
     *                              as with a reference file that is no reference ({@link ReferenceListingException})
     */
    private List<ObjectId> start(String branch) {
        @Nullable ObjectId tip = tipOf(branch);
        if (tip != null) {
            return List.of(tip);
        }
        try {
            List<ObjectId> tips = new ArrayList<>();
            for (Ref other : RepositoryReader.references(repository, StoreReferences.HEADS)) {
                @Nullable ObjectId id = other.getObjectId();
                if (id != null) {
                    tips.add(id);
                }
            }
            return List.copyOf(tips);
        } catch (IOException e) {
            // an empty start would hand the listener every commit of the branch, also those the clone held before:
            // the subscription is not kept
            throw new UncheckedIOException(e);
        }
    }

    /**
     * The tip the clone answers for a branch, or {@code null} when it answers none: the branch does not exist, or its
     * reference file cannot be read, which the listing of the branches then tells.
     */
    private @Nullable ObjectId tipOf(String branch) {
        try {
            @Nullable Ref ref = RepositoryReader.reference(repository, branch).orElse(null);
            return ref == null ? null : ref.getObjectId();
        } catch (IOException e) {
            LOGGER.debug("The tip of a subscribed branch was not read: %s", e.getClass().getName());
            return null;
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
            walk.markUninteresting(RepositoryReader.parseCommit(walk, commit));
        } catch (MissingObjectException _) {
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

        /** The new ids of the moves still to walk, queued by any thread without waiting. */
        private final Queue<ObjectId> pending = new ConcurrentLinkedQueue<>();

        /** The new ids walked, none an ancestor of another; guarded by {@link #lock}. */
        private List<ObjectId> delivered = List.of();

        /**
         * Whether the next walk that reads its commits calls the listener with its new id also when no commit of it is
         * new to the subscription: set when a walk could not read its commits ({@link #walk}), so a listener that
         * marked its state outdated ({@link CommitListener#missed}) reads the branch again. Set by any thread, taken
         * by the walk under {@link #lock}.
         */
        private final AtomicBoolean recall = new AtomicBoolean();

        /**
         * The new ids of the moves with which the branch returned after the clone lacked it unchecked
         * ({@link StoreEvents.Update#returned()}): the walk of such an id calls the listener with it also when no
         * commit of it is new to the subscription, so a listener that read the branch as absent reads it again. Kept
         * by id, so the walk of another move queued before it does not take the call. Added by any thread, taken by
         * the walk under {@link #lock}.
         */
        private final Set<ObjectId> returnedAt = ConcurrentHashMap.newKeySet();

        /**
         * The queued moves whose commits a drain could not read and no later drain has read: while there is one, the
         * notice of {@link #tellUnread()} stands, also when an exception of the listener ended a drain before it
         * reached that move. Guarded by {@link #lock}.
         */
        private final Set<ObjectId> unreadMoves = new HashSet<>();

        /**
         * Whether a move is queued whose commits a walk could not read; written under {@link #lock}, read by any
         * dispatch ({@link #unchanged}).
         */
        private volatile boolean unread;

        /** Whether the listener took the notice of the unread moves queued now; read and written under the lock. */
        private boolean told;

        private volatile boolean closed;

        /**
         * Whether the current thread must not wait for the lock of a subscription: inside a listener call, whose own
         * subscription another thread may wait for, and inside a call of an index, a {@link SaveStep} or an anchor
         * provider, whose lock the listener that holds the subscription may wait for with an operation of its own.
         */
        private boolean neverWaits() {
            return inCallback() || insideIndex.get().getAsBoolean();
        }

        /**
         * The number of the last exception that left a call of its listener, drawn from {@link #failures} in a finally
         * block of the call; {@code 0} while none did. Orders the subscriptions of a dispatch ({@link #turns}).
         */
        private volatile long lastFailure;

        /**
         * The pass that yielded this subscription's turn while its queue was not empty, and the number that pass took;
         * {@code null} once a drain walks the queue. Written under {@link #lock}, read by any thread; the atomic
         * reference publishes every write to the reading threads.
         */
        private final AtomicReference<@Nullable Deferral> deferral = new AtomicReference<>();

        Subscription(String branch, CommitListener listener) {
            this.branch = branch;
            this.listener = listener;
        }

        /**
         * Delivers the queued moves of a branch the operation moved. Inside a listener call, and inside a call of an
         * index (an operation an {@link IndexContributor} makes), the thread never waits for the lock: the moves are
         * walked at once only when the lock is free, else by the thread that holds it.
         *
         * @param pass        the pass of the dispatch
         * @param lastFailure the number the dispatch took for this subscription in its turns
         */
        void deliver(Pass pass, long lastFailure) {
            if (lock.isHeldByCurrentThread()) {
                return;
            }
            if (!neverWaits()) {
                boolean drained;
                lock.lock();
                try {
                    drained = drain(pass, lastFailure);
                } finally {
                    lock.unlock();
                }
                if (!settled(drained, pass, lastFailure)) {
                    return;
                }
            }
            drainWhileFree(pass, lastFailure);
        }

        /**
         * Delivers the moves still queued from an earlier operation, whose delivery an exception skipped, while the lock
         * is free; never waits. Within a call of its own listener the thread holds the lock already, and nothing is
         * walked, so the calls of one subscription never overlap.
         *
         * @param pass        the pass of the dispatch
         * @param lastFailure the number the dispatch took for this subscription in its turns
         */
        void catchUp(Pass pass, long lastFailure) {
            if (!lock.isHeldByCurrentThread()) {
                drainWhileFree(pass, lastFailure);
            }
        }

        /**
         * Drains the queue as long as the lock is free, checking again after each release, so a move a thread queued
         * without waiting is walked by whoever holds the lock last. A lock another thread holds is recorded in the pass
         * and left to that thread, which drains the queue before it lets go. A drain that yields ({@link #drain}) ends
         * it while the subscription still comes behind another one once the lock is released: the thread that drains
         * that other one resumes it then ({@link #resumeDeferred}).
         *
         * @param pass        the pass of the dispatch
         * @param lastFailure the number the dispatch took for this subscription
         */
        private void drainWhileFree(Pass pass, long lastFailure) {
            while (!pending.isEmpty() && !pass.unread(this)) {
                if (!lock.tryLock()) {
                    pass.skip(this);
                    return;
                }
                boolean drained;
                try {
                    drained = drain(pass, lastFailure);
                } finally {
                    lock.unlock();
                }
                if (!settled(drained, pass, lastFailure)) {
                    return;
                }
            }
        }

        /**
         * Settles a drain once the lock was released: a drain that walked the queue resumes the subscriptions other
         * dispatches deferred; one that yielded is tried again when the subscription no longer comes behind another
         * one, since the drain of that one may have ended while this thread held the lock and found it taken.
         *
         * @return whether the caller drains the queue again while the lock is free
         */
        private boolean settled(boolean drained, Pass pass, long lastFailure) {
            if (drained) {
                resumeDeferred(pass);
                return true;
            }
            return !behindAnother(pass, lastFailure);
        }

        /**
         * Resumes the subscriptions another dispatch deferred ({@link #drain}) once this subscription was drained and
         * its lock released: each with a queued move whose lock the thread does not hold is drained while its lock is
         * free, against the number its deferring dispatch took, so it yields again only while another subscription
         * with a queued move still comes before it. A subscription this dispatch deferred itself is left to the next
         * save, finalize or fetch, as is every subscription when the pass resumes none.
         *
         * @param pass the pass of the current dispatch
         */
        private void resumeDeferred(Pass pass) {
            if (!pass.resumes) {
                return;
            }
            for (Subscription other : subscriptions) {
                @Nullable Deferral deferred = other.deferral.get();
                if (other != this && deferred != null && deferred.pass() != pass && !other.pending.isEmpty()
                        && !other.lock.isHeldByCurrentThread()) {
                    other.drainWhileFree(pass, deferred.lastFailure());
                }
            }
        }

        /**
         * Walks every queued move; with the lock held. A queued move is checked against the hold again when it is
         * walked, since it may wait in the queue while a later hold takes the branch back before its id
         * (GDR-STORE-26): while the hold holds the branch and the branch of the clone no longer reaches the id, the move
         * is dropped, and its commits reach the listener with the move that makes the branch reach them again. A move
         * put back after an exception left a call is checked the same way: every commit of it the listener was handed
         * is in the delivered tips, so dropping it loses nothing, and while the branch is not held it is walked whatever
         * the branch reaches, so its later commits are delivered also after a forced fetch onto another line.
         * <p>
         * The order of the calls is checked again once the lock is held ({@link #behindAnother}): a dispatch took the
         * order of its turns before it waited for this lock, and an exception may have left a call of this listener
         * meanwhile, on another thread. While the subscription then comes behind another one with a queued move, the
         * queue is left untouched and the subscription deferred: the thread of another dispatch that drains that other
         * one resumes it ({@link #resumeDeferred}), else the next save, finalize or fetch drains it, so two overlapping
         * operations do not both call a listener that threw before a listener that did not.
         *
         * @param pass        the pass of the dispatch
         * @param lastFailure the number the dispatch took for this subscription
         * @return {@code false} if the subscription yielded and walked nothing, {@code true} otherwise
         */
        private boolean drain(Pass pass, long lastFailure) {
            if (behindAnother(pass, lastFailure)) {
                deferral.set(new Deferral(pass, lastFailure));
                return false;
            }
            deferral.set(null);
            List<ObjectId> failed = new ArrayList<>();
            try {
                if (unread) {
                    // a notice the listener did not take comes before every move queued behind it
                    tellUnread();
                }
                for (ObjectId next = pending.poll(); next != null; next = pending.poll()) {
                    if (closed) {
                        pending.clear();
                        failed.clear();
                        unreadMoves.clear();
                        return true;
                    }
                    if (!walkOrDrop(next)) {
                        failed.add(next);
                        unreadMoves.add(next);
                        unread = true;
                        tellUnread();
                    }
                }
            } finally {
                // also when an exception leaves a call of the listener: a move that was not read is not lost with it
                requeue(pass, failed);
            }
            return true;
        }

        /**
         * Tells that a move of this subscription could not be read, once while a queued move is unread
         * ({@link #unreadMoves}): logs {@code GIT_STORE-127} with the alias and calls {@link CommitListener#missed}. It runs
         * before the moves queued behind are walked, so a call of {@link CommitListener#committed} for one of them
         * follows the notice and never precedes it. A notice the listener threw from is repeated by the next drain,
         * before it walks a move; a closed subscription is told nothing.
         */
        private void tellUnread() {
            if (told || closed) {
                return;
            }
            LOGGER.warn(GitStoreLogMessages.WARN.LISTENER_COMMITS_UNREAD, alias);
            tellMissed();
            // only once the listener took the notice: one that threw is repeated by the next drain
            told = true;
        }

        /**
         * Keeps the moves whose commits a drain could not read: each is queued again and waits for the next dispatch,
         * since this pass does not read it once more, while the moves queued behind it were walked, so a commit that
         * stays unreadable holds back no move of another line. Once no queued move is one a drain could not read
         * ({@link #unreadMoves}), the notice of {@link #tellUnread()} ends, so the next unread move is told again,
         * also when an exception of the listener ended the drain; a drain that such an exception ended before it
         * reached an unread move keeps the notice.
         */
        private void requeue(Pass pass, List<ObjectId> failed) {
            if (unreadMoves.isEmpty()) {
                unread = false;
                told = false;
            }
            if (!failed.isEmpty()) {
                failed.forEach(this::queue);
                pass.markUnread(this);
            }
        }

        /**
         * Whether this subscription comes behind another one now although the dispatch did not order it so: an
         * exception left a call of its listener since the dispatch took its number ({@code lastFailure}), on another
         * thread while the dispatch waited for its lock, and another subscription of this dispatch, of any branch as in
         * {@link #turns}, has a queued move and a lower number than this one has now. Only that case yields: a
         * subscription whose number is still the one its dispatch took keeps its turn, whatever another subscription
         * holds, so a subscription that is merely busy on another thread delays none. A subscription whose lock the
         * current thread holds is not counted, since no dispatch of this thread walks it, nor one whose lock this pass
         * found taken or whose queued move it could not read, which this pass cannot drain. Reads the volatile numbers and the queues only; waits for no lock.
         *
         * @param pass        the pass of the dispatch
         * @param lastFailure the number the dispatch took for this subscription
         */
        private boolean behindAnother(Pass pass, long lastFailure) {
            long own = this.lastFailure;
            if (own == lastFailure) {
                return false;
            }
            for (Subscription other : subscriptions) {
                if (other != this && other.lastFailure < own && !other.pending.isEmpty()
                        && !other.lock.isHeldByCurrentThread() && !pass.skipped(other) && !pass.unread(other)) {
                    return true;
                }
            }
            return false;
        }

        /**
         * Queues a move, of an operation or put back after an exception left a call, unless the same id is queued
         * already. Every queued move is checked against the hold when it is walked ({@link #drain}).
         */
        void queue(ObjectId newId) {
            if (!pending.contains(newId)) {
                pending.add(newId);
            }
        }

        /**
         * Walks a queued move, or drops one that is no longer a move of the branch: a later hold holds the branch
         * before it. A dropped move is neither one the notice stands for nor one a returned branch is read again
         * with; the mark of a move that is walked is taken by its walk alone ({@link #readsAgain}), so a return
         * queued during a call of the listener keeps its own.
         *
         * @return {@code false} when the commits of the move could not be read
         */
        private boolean walkOrDrop(ObjectId next) {
            if (held.test(branch) && !reaches(branch, next)) {
                read(next);
                returnedAt.remove(next);
                return true;
            }
            return walk(next);
        }

        /**
         * Takes a move out of those the notice stands for. With the last of them the notice ends at once, so a move
         * behind it in the same drain that cannot be read is told again.
         */
        private void read(ObjectId id) {
            if (unreadMoves.remove(id) && unreadMoves.isEmpty()) {
                unread = false;
                told = false;
            }
        }

        /** Whether the walk of a new id calls the listener with it also when none of its commits is new. */
        private boolean readsAgain(ObjectId newId) {
            boolean back = returnedAt.remove(newId);
            return recall.getAndSet(false) || back;
        }

        /**
         * Walks the commits up to a new id that the subscription does not have, oldest first, and calls the listener.
         * A walk that cannot read the clone loses no move (GDR-STORE-10): its drain queues the id again, for the next
         * dispatch of any writer of the clone, and tells the listener ({@link #tellUnread()}). The next walk of
         * the subscription that reads its commits then calls the listener with its new id also when no commit of it is
         * new, as the walk of a branch that returned does ({@link #returnedAt}).
         *
         * @return whether the commits were read; {@code false} when the drain is to queue the id again
         */
        private boolean walk(ObjectId newId) {
            List<ObjectId> commits;
            try {
                commits = commits(newId);
            } catch (IOException e) {
                LOGGER.debug("The new commits of a subscribed branch in %s were not read: %s", alias,
                        e.getClass().getName());
                recall.set(true);
                return false;
            }
            // read: no longer a move the notice stands for, also when a call of the listener below throws
            read(newId);
            if (readsAgain(newId) && !commits.contains(newId)) {
                // nothing of the move is new to the subscription, but the listener is to read the branch again
                commits.add(newId);
            }
            for (int index = 0; index < commits.size(); index++) {
                if (closed) {
                    return true;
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
                            queue(newId);
                        }
                    }
                }
            }
            if (!commits.isEmpty()) {
                delivered = advanced(newId);
            }
            return true;
        }

        private void call(ObjectId commit) {
            enterCallback();
            try {
                listener.committed(branch, commit.name());
            } finally {
                leaveCallback();
            }
        }

        /** Tells the listener that commits of its branch could not be read; a listener call like any other. */
        private void tellMissed() {
            enterCallback();
            boolean returned = false;
            try {
                listener.missed(branch);
                returned = true;
            } finally {
                leaveCallback();
                if (!returned) {
                    // as for a call with a commit: its subscription moves behind every one no exception left since
                    lastFailure = failures.incrementAndGet();
                }
            }
        }

        /** The commits reachable from the new id and from neither the start nor a delivered tip, oldest first. */
        private List<ObjectId> commits(ObjectId newId) throws IOException {
            List<ObjectId> commits = new ArrayList<>();
            try (RevWalk walk = RepositoryReader.walk(repository)) {
                walk.sort(RevSort.TOPO, true);
                walk.sort(RevSort.REVERSE, true);
                walk.markStart(RepositoryReader.parseCommit(walk, newId));
                for (ObjectId known : start) {
                    uninteresting(walk, known);
                }
                for (ObjectId known : delivered) {
                    uninteresting(walk, known);
                }
                for (Optional<RevCommit> commit = RepositoryReader.next(walk, newId); commit.isPresent();
                     commit = RepositoryReader.next(walk, newId)) {
                    commits.add(commit.get().copy());
                }
            }
            return commits;
        }

        /** The delivered tips after a walk up to a new id: the new id and every former tip not an ancestor of it. */
        private List<ObjectId> advanced(ObjectId newId) {
            List<ObjectId> next = new ArrayList<>();
            next.add(newId);
            try (RevWalk walk = RepositoryReader.walk(repository)) {
                for (ObjectId known : delivered) {
                    if (!RepositoryReader.isMergedInto(walk, RepositoryReader.parseCommit(walk, known),
                            RepositoryReader.parseCommit(walk, newId))) {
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
         * another subscription, and from within a call of an index, a {@link SaveStep} or an anchor provider, it
         * does not wait, and stops only the calls not yet started.
         */
        @Override
        public void close() {
            closed = true;
            boolean locked;
            if (neverWaits()) {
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
