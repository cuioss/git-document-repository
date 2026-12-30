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

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;


import de.cuioss.git.document.core.RepositoryOperations;
import org.eclipse.jgit.lib.ObjectId;
import org.jspecify.annotations.Nullable;

/**
 * The notification seam of one {@link StoreWriter} (GDR-STORE-9): the references a save, a finalize or a fetch of the
 * writer moved, handed to every registered observer.
 * <p>
 * An event carries the commit a save pushed onto its target branch, the commit a finalize pushed onto {@code main} and
 * its version reference, and the reference updates of every fetch, each as the full reference name with its old and new id.
 * "Operation" in this class means one of those three, or an anchoring due check, which emits the updates of its own
 * fetch: writing or expiring a draft moves references too but emits nothing, so it neither refreshes a stale index nor
 * delivers a queued move. An
 * operation collects its updates while it runs and emits them once, on its own thread, after it released every lock of
 * the store ({@link RepositoryGuard}), so an observer that calls the store again cannot deadlock it and never runs
 * while the transport lock is held. An operation that moved nothing emits no update: it only tells the registered
 * observers so ({@link Observer#unchanged}), and the listener dispatch of every writer of the clone delivers no move
 * but those it could not read before ({@link ListenerDispatch#unchanged}). The listener dispatch
 * ({@link ListenerDispatch}, GDR-STORE-10) comes last: the registered observers, the indexes ({@link StoreIndex}), are
 * called first, in the order of their registration; only once they were called, also when one of them threw, are the
 * moves queued for the subscriptions ({@link Observer#queue}), so no thread, not even one already draining a
 * subscription, can hand a moved commit to a listener before the indexes were called. The one case in which the moves
 * are queued without the indexes having been called with them is an exception while the observers are marked outdated
 * ({@link Observer#invalidate}), which a {@link StoreIndex} does not throw. That does not mean a listener
 * finds every index holding the commit ({@link ListenerDispatch}). Then the listener dispatch delivers, unless an
 * exception of an observer keeps it from the moves of this emission.
 * <p>
 * The events isolate no observer, but an exception of a registered observer, for example one of an
 * {@link IndexContributor}, keeps no other registered observer from its call: every registered observer is called, also
 * when one before it threw, and only then does the exception leave. Whether the listener dispatch is called before it
 * leaves depends on what the observer says of the exception: an observer marks the call an exception leaves when the
 * failure is one it had recorded before that call ({@link Call#repeated}), as an index does for a document whose
 * contributor threw before and has not completed for it since. An unmarked exception, such as the one of a newly failing document, keeps the
 * listener dispatch from the moves of this emission; when every observer that threw marked its call, the dispatch
 * delivers before the exception leaves, so a document that keeps failing keeps no listener from its commits
 * (GDR-STORE-10). The
 * exception of the first observer that threw propagates unchanged to the caller of the operation that emitted the
 * events (GDR-STORE-10); the exception of each later observer that threw is added as suppressed to the exception of the
 * observer that threw before it, by the semantics of try-with-resources, so every one is reachable from the one that
 * propagates, unless that earlier exception was created with suppression disabled
 * ({@link Throwable#Throwable(String, Throwable, boolean, boolean)}), which drops what {@link Throwable#addSuppressed}
 * adds (Java SE 25 API). Where an observer throws the very same instance as the next observer that threw, the JDK
 * refuses that, since no exception may suppress itself ({@link Throwable#addSuppressed}): an
 * {@link IllegalArgumentException} with that instance as its cause stands for both. An exception the listener
 * dispatch throws, one of a {@link CommitListener}, ends the emission: it propagates unchanged when no observer threw,
 * and is added as suppressed to the exception of the observers when the dispatch delivered after a marked one, by the
 * same semantics and with the same exceptions to it. Since the moves are queued for the subscriptions once the
 * observers were called, by the resource of a try-with-resources around their calls ({@link Delivery}), a subscription
 * the failed emission did not reach receives them with a
 * later emission of the writer that moves a reference, whichever branch it moves, also one of an operation a listener
 * makes from within its call; each other listener whose call an exception leaves and each document whose contributor
 * newly fails can delay that by at most one such emission ({@link ListenerDispatch}). The
 * one exception is an emission run by an
 * {@link Emission} closed while the operation itself is already propagating an exception: the emission's exception is
 * then added to that exception as suppressed, by the semantics of try-with-resources, and the operation's exception
 * propagates; an operation's exception created with suppression disabled drops it. Since every registered observer is
 * told that a move may outdate it before the first one is called ({@link Observer#invalidate}), an index whose refresh
 * did not complete stays marked stale and is refreshed by the next save, finalize or fetch of the writer, also one
 * that moves nothing. The references the operation moved stay moved, since the emission runs after the operation
 * completed.
 * <p>
 * The events of two operations may reach an observer in either order, since each is emitted by its own thread once its
 * locks are free: an observer derives its state from the Git state the event points at, never from the old id of an
 * update, which a concurrent operation may already have moved past.
 * <p>
 * The events hand out the one reentrant index lock of the clone ({@link #indexLock()}, kept by the
 * {@link RepositoryGuard}): every index of every writer open on the clone serialises its refreshes and snapshots on
 * it, so no two indexes can wait for each other's lock, also when the moves of one writer reach the indexes of
 * another ({@link #handOver}). A thread
 * that holds it, a contributor that saves, finalizes or fetches, emits like every other one, and the listener dispatch
 * does not wait for a subscription on that thread ({@link Observer#attached}), so the lock of the indexes and the lock
 * of a subscription are never waited for in both orders.
 * <p>
 * An update names a reference and object ids only, never a path or a content (GDR-NFR-3); the branch of a per-key
 * collection carries its readable key, which may be a pseudonym (GDR-STORE-29).
 */
final class StoreEvents {

    private final List<Observer> observers = new CopyOnWriteArrayList<>();
    private final Observer listeners;
    private final ReentrantLock indexLock;
    private final BooleanSupplier insideClone;

    /** The events of every open writer of the clone, these included once their writer is open. */
    private final Supplier<List<StoreEvents>> writers;

    /** The branches the clone lacks because no hold could check them ({@link RepositoryGuard#takenOut()}). */
    private final Supplier<Set<String>> takenOut;

    /**
     * Creates the events of a writer that shares its clone with no other and whose calling thread is never taken to
     * hold a lock of the clone.
     *
     * @param listeners the observer called after every registered one: the listener dispatch of the writer
     * @throws NullPointerException if {@code listeners} is {@code null}
     */
    StoreEvents(Observer listeners) {
        this(listeners, () -> false);
    }

    /**
     * Creates the events of a writer that shares its clone with no other.
     *
     * @param listeners   the observer called after every registered one: the listener dispatch of the writer
     * @param insideClone the probe of whether the calling thread holds a lock of the clone, read from that thread's
     *                    own hold counts only, so it never waits ({@link RepositoryGuard#insideCallback()})
     * @throws NullPointerException if an argument is {@code null}
     */
    StoreEvents(Observer listeners, BooleanSupplier insideClone) {
        this(listeners, insideClone, new ReentrantLock(), List::of, Set::of);
    }

    /**
     * Creates the events of a writer of a clone.
     *
     * @param listeners the observer called after every registered one: the listener dispatch of the writer
     * @param guard     the guard of the clone: its probe of whether the calling thread holds a lock of the clone
     *                  ({@link RepositoryGuard#insideCallback()}), the one lock of the indexes of the clone, the events
     *                  of its open writers and the branches it lacks unchecked
     * @throws NullPointerException if an argument is {@code null}
     */
    StoreEvents(Observer listeners, RepositoryGuard guard) {
        this(listeners, Objects.requireNonNull(guard, "guard")::insideCallback, guard.indexLock(), guard::attached,
                guard::takenOut);
    }

    private StoreEvents(Observer listeners, BooleanSupplier insideClone, ReentrantLock indexLock,
            Supplier<List<StoreEvents>> writers, Supplier<Set<String>> takenOut) {
        this.listeners = Objects.requireNonNull(listeners, "listeners");
        this.insideClone = Objects.requireNonNull(insideClone, "insideClone");
        this.indexLock = indexLock;
        this.writers = writers;
        this.takenOut = takenOut;
        // a thread that holds a lock of the clone, a save step that closes a subscription, waits for no subscription
        // either: the listener that holds it may wait for that lock
        listeners.attached(() -> indexLock.isHeldByCurrentThread() || insideClone.getAsBoolean());
    }

    /**
     * Returns the branches the clone lacks because no hold could check them (GDR-STORE-26): an index that reads one of
     * them is stale while it is out.
     *
     * @return their full names
     */
    Set<String> takenOut() {
        return takenOut.get();
    }

    /**
     * Whether the calling thread holds a lock of the clone: inside a callback of an operation of the writer, such
     * as a save step or an anchor provider call. An index refuses its snapshot and its opening there instead of waiting for the
     * {@link #indexLock()}, so no thread waits for the index lock while it holds a lock of the clone.
     *
     * @return whether the calling thread holds a lock of the clone
     */
    boolean insideClone() {
        return insideClone.getAsBoolean();
    }

    /**
     * The one lock of the indexes of the clone, shared by every index opened on this writer and on every other writer
     * of its clone ({@link RepositoryGuard#indexLock()}): a nested call from a contributor of any of them takes it
     * reentrantly, so no lock-order cycle can form between two indexes.
     *
     * @return the lock, the same on every call
     */
    ReentrantLock indexLock() {
        return indexLock;
    }

    /**
     * An observer of the references the operations of a writer moved.
     */
    @FunctionalInterface
    interface Observer {

        /**
         * Called once per operation that moved a reference, after every lock of the store was released.
         *
         * @param updates the moved references, in the order the operation moved them, never empty
         */
        void moved(List<Update> updates);

        /**
         * Called by an emission in place of {@link #moved(List)}, with the call the observer may mark
         * ({@link Call#repeated}). By default it calls {@link #moved(List)} and marks nothing, so an exception of the
         * observer keeps the listener dispatch from the moves of that emission.
         *
         * @param updates the moved references, in the order the operation moved them, never empty
         * @param call    this call, for the observer to say what an exception that leaves it is
         */
        default void moved(List<Update> updates, Call call) {
            moved(updates);
        }

        /**
         * Called on the listener dispatch once per operation that moved a reference, after every registered observer
         * was called, also when one of them threw: the dispatch queues the moves for its subscriptions, so no thread
         * hands them to a listener before the indexes were called, and an exception of an observer cannot keep them
         * from the next delivery. The dispatch is then called with the moves ({@link #moved(List)}) unless an
         * exception of an observer keeps it from them. Does nothing by default.
         *
         * @param updates the moved references, in the order the operation moved them, never empty
         */
        default void queue(List<Update> updates) {
            // nothing to queue
        }

        /**
         * Called once on the listener dispatch when the events are created, with the probe of whether the calling
         * thread holds the {@linkplain StoreEvents#indexLock() lock of the indexes}, inside a refresh or a snapshot of
         * an index, where an {@link IndexContributor} runs, or a lock of the clone, inside a {@link SaveStep} or an
         * anchor provider call. The dispatch never waits for the lock of a subscription
         * there, since the listener that holds the subscription may wait for one of those locks. Does nothing by
         * default.
         *
         * @param insideIndex the probe, read from the calling thread's own hold count only, so it never waits
         */
        default void attached(BooleanSupplier insideIndex) {
            // no lock of its own to keep apart from the lock of the indexes
        }

        /**
         * Called on every registered observer once per operation that moved a reference, before the first observer is
         * told of the move ({@link #moved}): an observer whose state the move may outdate marks it so, and clears the
         * mark when {@link #moved} brought it up to date. An observer whose {@link #moved} threw keeps the mark, so the
         * next save, finalize or fetch, also one that moves nothing ({@link #unchanged}), brings it up to date. Does nothing by
         * default.
         */
        default void invalidate() {
            // no state the move outdates
        }

        /**
         * Called once per operation that moved no reference, for example a fetch that found the clone current, after
         * every lock of the store was released; an index retries a failed refresh here. Does nothing by default.
         */
        default void unchanged() {
            // nothing moved, nothing to observe
        }
    }

    /**
     * One call of a registered observer with the moves of an emission ({@link Observer#moved(List, Call)}): through it
     * the observer tells the emission what an exception that leaves the call is. Confined to the thread of the
     * emission.
     */
    static final class Call {

        private boolean repeated;

        /**
         * Marks an exception that leaves this call as one of a failure the observer had recorded before the call, as
         * an index has for a document whose contributor threw in an earlier refresh: the exception reaches the caller
         * of the operation like any other, but it does not keep the listener dispatch from the moves of the emission.
         * A mark on a call that returns says nothing.
         */
        void repeated() {
            repeated = true;
        }
    }

    /**
     * One moved reference.
     *
     * @param ref      the full name of the reference
     * @param oldId    the full id the reference pointed at before; {@code null} when it was created
     * @param newId    the full id the reference points at now; {@code null} when it was deleted
     * @param returned whether the reference is a branch the clone lacked because no hold could check it and that a
     *                 hold has now checked (GDR-STORE-26): every listener of the branch is called with {@code newId},
     *                 also one that was handed that commit before, so a reader that found the branch absent reads it
     *                 again
     */
    record Update(String ref, @Nullable String oldId, @Nullable String newId, boolean returned) {

        /**
         * Checks the reference.
         *
         * @param ref      the reference
         * @param oldId    the old id
         * @param newId    the new id
         * @param returned whether the branch returned
         * @throws NullPointerException if {@code ref} is {@code null}
         */
        Update {
            Objects.requireNonNull(ref, "ref");
        }

        /**
         * The update of a reference that is no returning branch.
         *
         * @param ref   the reference
         * @param oldId the old id
         * @param newId the new id
         * @throws NullPointerException if {@code ref} is {@code null}
         */
        Update(String ref, @Nullable String oldId, @Nullable String newId) {
            this(ref, oldId, newId, false);
        }

        /**
         * The update of a reference pushed against a lease: created when the lease was the zero id.
         *
         * @param ref   the reference
         * @param lease the id the remote reference was expected at, the zero id for an absent one
         * @param newId the pushed id
         * @return the update
         */
        static Update pushed(String ref, String lease, String newId) {
            return new Update(ref, ObjectId.zeroId().name().equals(lease) ? null : lease, newId);
        }
    }

    /**
     * Registers an observer.
     *
     * @param observer the observer
     * @throws NullPointerException if {@code observer} is {@code null}
     */
    void register(Observer observer) {
        observers.add(Objects.requireNonNull(observer, "observer"));
    }

    /**
     * Removes an observer; one never registered is ignored.
     *
     * @param observer the observer
     */
    void unregister(Observer observer) {
        observers.remove(observer);
    }

    /**
     * Collects the reference updates of a fetch, leaving out every reference whose id did not change and every
     * clone-only fetched branch below {@link StoreReferences#FETCHED_HEADS}, which no reader of the clone reads: the
     * moves of the branches of the clone are added by {@link BranchHold} (GDR-STORE-26).
     *
     * @param updates the updated references of the fetch
     * @param into    the updates of the operation
     */
    static void fetched(@Nullable List<RepositoryOperations.RefUpdate> updates, List<Update> into) {
        if (updates == null) {
            return;
        }
        for (RepositoryOperations.RefUpdate update : updates) {
            if (!Objects.equals(update.oldId(), update.newId())
                    && !update.ref().startsWith(StoreReferences.FETCHED_HEADS)) {
                into.add(new Update(update.ref(), update.oldId(), update.newId()));
            }
        }
    }

    /**
     * Hands the updates of one operation to every observer of this writer and then to the events of every other open
     * writer of the clone ({@link #handOver}), whose indexes and listeners read the same branches; called after every
     * lock of the store was released. The other writers are handed the moves also when an observer of this writer
     * threw: that exception propagates, with one of another writer added as suppressed. An operation that moved
     * nothing tells the observers of its own writer, then its listener dispatch and the listener dispatches of the
     * other writers, each of which delivers the moves it could not read before; an exception of a listener
     * propagates. Every
     * registered observer is first told that the move may outdate it ({@link Observer#invalidate}) and then called in
     * the order of registration, each also when one before it threw ({@link #callEach}); once they were called, also
     * when one of them threw, the listener dispatch queues the moves for its subscriptions ({@link Observer#queue}), so
     * no thread delivers them before the indexes were called, and then delivers, unless an exception keeps it from the
     * moves ({@link Delivery}): one that left a call of an observer unmarked ({@link Call#repeated}), or one thrown
     * while the observers are told that the move may outdate them, which leaves before any of them is called with the
     * move. An exception of a registered observer leaves once every registered observer was called, as
     * {@link #callEach} describes, and once the listener dispatch was, when it is called. An exception of the listener
     * dispatch ends the emission: it propagates unchanged when no observer threw, else it is added as suppressed to the
     * exception of the observers. An observer whose call with the move threw keeps the mark, so the next save, finalize
     * or fetch brings it up to date, and the moves an exception kept from the listener dispatch reach the subscriptions
     * with a later emission that moves a reference.
     *
     * @param updates the updates of the operation; when there are none, every registered observer is told that the
     *                operation moved nothing ({@link Observer#unchanged}), each also when one before it threw, and the
     *                listener dispatch is told the same, which delivers no move but those it could not read before
     */
    void emit(List<Update> updates) {
        if (updates.isEmpty()) {
            // the listener dispatch reads again the moves it could not read, once the observers were told
            // then the dispatches of the other writers of the clone, whose unread moves this operation retries too
            List<StoreEvents> beside = new ArrayList<>(writers.get());
            beside.remove(this);
            try (var _ = (Rest) () -> callEach(beside.iterator(), other -> other.listeners.unchanged())) {
                try (var _ = (Rest) listeners::unchanged) {
                    callEach(observers.iterator(), Observer::unchanged);
                }
            }
            return;
        }
        List<Update> moved = List.copyOf(updates);
        List<StoreEvents> others = new ArrayList<>(writers.get());
        others.remove(this);
        // the other writers of the clone are handed the moves once this writer's observers were, also when one threw
        try (var _ = (Rest) () -> handOver(others, moved)) {
            receive(moved);
        }
    }

    /**
     * Hands moves to the events of other writers of the clone, whose indexes and listeners read the same branches.
     * Every writer is marked outdated first, so the index of one an exception of an earlier writer's observer keeps
     * from its call is refreshed by the next operation of its writer that emits; then each is handed the moves
     * ({@link #receive}), each also when one before it threw ({@link #callEach}), so an exception of one writer's
     * observer keeps no other writer from the moves. The exception of the first writer that threw propagates
     * unchanged, with those of the later ones as suppressed.
     *
     * @param others the events of the other writers of the clone
     * @param moved  the moved references, possibly none: then nothing is handed over
     */
    static void handOver(List<StoreEvents> others, List<Update> moved) {
        if (moved.isEmpty() || others.isEmpty()) {
            return;
        }
        List<Update> copy = List.copyOf(moved);
        try (var _ = (Rest) () -> callEach(others.iterator(), other -> other.receive(copy))) {
            callEach(others.iterator(), StoreEvents::invalidate);
        }
    }

    /**
     * Hands moves to the observers of this writer alone, as {@link #emit} describes for them; called by an emission
     * of this writer and by the emission or the open of another writer of the clone ({@link #handOver}).
     *
     * @param updates the moved references, never empty
     */
    private void receive(List<Update> updates) {
        // the delivery is closed once every observer was called, also when one threw: it queues the moves and calls the
        // listener dispatch unless an exception keeps the dispatch from them
        try (var delivery = new Delivery(List.copyOf(updates))) {
            // every observer is marked outdated first, so one whose refresh does not complete is brought up to date by
            // the next save, finalize or fetch of the writer
            callEach(observers.iterator(), Observer::invalidate);
            delivery.invalidated();
            callEach(observers.iterator(), delivery::call);
        }
    }

    /**
     * The delivery of one emission's moves to the listener dispatch, closed by the try-with-resources around the calls
     * of the registered observers, so it runs once every observer was called, also when one threw. It queues the moves
     * for the subscriptions ({@link Observer#queue}), so no other thread can drain them into a listener before the
     * indexes were called and an exception of an index cannot keep them from the next delivery, and then calls the
     * listener dispatch, unless an exception keeps the dispatch from the moves: one thrown while the observers were
     * told that the move may outdate them, or one that left a call of an observer unmarked ({@link Call#repeated}). An
     * exception of the listener dispatch propagates unchanged when no observer threw; else it is added as suppressed
     * to the exception of the observers, by the semantics of try-with-resources.
     */
    private final class Delivery implements AutoCloseable {

        private final List<Update> moved;

        /** Whether an exception keeps the listener dispatch from the moves; so until every observer was invalidated. */
        private boolean withheld = true;

        private Delivery(List<Update> moved) {
            this.moved = moved;
        }

        /** Every observer was told that the move may outdate it: from here on only an unmarked exception withholds. */
        private void invalidated() {
            withheld = false;
        }

        /**
         * Calls one observer with the moves. An exception is not caught: a completion flag tells the {@code finally}
         * that the call did not return, and the dispatch is withheld unless the observer marked the call.
         */
        private void call(Observer observer) {
            var call = new Call();
            boolean returned = false;
            try {
                observer.moved(moved, call);
                returned = true;
            } finally {
                if (!returned && !call.repeated) {
                    withheld = true;
                }
            }
        }

        @Override
        public void close() {
            listeners.queue(moved);
            if (!withheld) {
                listeners.moved(moved);
            }
        }
    }

    /**
     * Marks every registered observer as possibly outdated ({@link Observer#invalidate}), without handing it a move,
     * each also when one before it threw ({@link #callEach}). The open of another writer of the clone calls it on every
     * writer before the first of them is emitted to, so an index whose refresh an exception kept from completing is
     * refreshed by the next save, finalize or fetch of its writer; the listeners are not told the moves they missed,
     * they receive those commits with the next move of their branch that reaches them.
     */
    void invalidate() {
        callEach(observers.iterator(), Observer::invalidate);
    }

    /**
     * Calls every remaining observer, in order, also when one of them threw. Each call runs as the
     * body of a try-with-resources whose resource calls the observers after it when it is closed, so an exception
     * leaves only once every observer was called: the exception of the first observer that threw propagates, and the
     * exception of each later one is added as suppressed to the exception of the previous observer that threw, by the
     * semantics of try-with-resources, so each is reachable from the one that propagates; an exception created with
     * suppression disabled ({@link Throwable#Throwable(String, Throwable, boolean, boolean)}) drops what is added to
     * it, so the exceptions added to such a one are lost. Nothing is caught. When an observer throws the very same
     * instance that propagates from the observers after it, the JDK does not let an exception suppress itself
     * ({@link Throwable#addSuppressed}): an {@link IllegalArgumentException} then propagates, with that instance as
     * its cause.
     *
     * @param remaining the observers not yet called, from a snapshot iterator of the registered ones, so an observer
     *                  registered or removed meanwhile changes no call; or the events of the other writers of a clone
     * @param call      the call of one observer
     * @param <T>       what is called: an observer, or the events of a writer
     */
    private static <T> void callEach(Iterator<T> remaining, Consumer<T> call) {
        if (!remaining.hasNext()) {
            return;
        }
        T current = remaining.next();
        // an unnamed variable declared with var takes its type from the cast, a lambda having none of its own
        try (var _ = (Rest) () -> callEach(remaining, call)) {
            call.accept(current);
        }
    }

    /** The calls of the observers after the current one, run when it is closed; it throws no checked exception. */
    @FunctionalInterface
    private interface Rest extends AutoCloseable {

        @Override
        void close();
    }

    /**
     * Opens the emission of one operation, to be closed by a try-with-resources around the operation once every lock
     * of the store was released.
     *
     * @param updates the list the operation collects its updates into; read when the emission is closed
     * @return the emission, which hands {@code updates} to {@link #emit} when it is closed
     */
    Emission emission(List<Update> updates) {
        return new Emission(updates);
    }

    /**
     * The emission of one operation's updates, run when it is closed, so a try-with-resources around the operation
     * hands the updates a fetch already moved to the observers however the operation ended: by a result or by an
     * exception. When the operation throws and the emission throws as well, the emission's exception is added to the
     * operation's as suppressed, by the semantics of try-with-resources, so neither is lost unless the operation's
     * exception was created with suppression disabled, which drops it; when only the emission throws, its exception
     * propagates.
     */
    final class Emission implements AutoCloseable {

        private final List<Update> updates;
        private boolean skipped;

        private Emission(List<Update> updates) {
            this.updates = Objects.requireNonNull(updates, "updates");
        }

        /** Skips the emission, for an operation that reaches no observer; called on the thread that closes it. */
        void skip() {
            skipped = true;
        }

        /** Hands the updates to {@link #emit}, unless {@link #skip} was called. */
        @Override
        public void close() {
            if (!skipped) {
                emit(updates);
            }
        }
    }
}
