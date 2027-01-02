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
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.function.Supplier;


import de.cuioss.git.document.core.GitOutcome;

/**
 * The in-process coordination of one bare clone: one guard per clone and JVM ({@link #of(Path)}), shared by every
 * {@link StoreWriter} that opens the clone.
 * <p>
 * Uploads, draft writes, the draft search, saves, finalizes, a fetch, the writes of a due check of the anchoring, the
 * hold of an opening writer and the opening and the reopening of a binary content ({@code Binaries.open}) take the
 * shared side of the maintenance lock; an
 * upload without a transform holds it while it reads the stream of its caller. The expiry of drafts takes, for its deletes and
 * its garbage collection, the exclusive side, so no write runs while the expiry deletes references and objects; the
 * expiry never waits for that side, it ends with a conflict while another operation holds the lock. One
 * lock per draft reference serialises the saves of that draft, from the read of the draft and its applied-draft
 * reference to the settlement, so a save reads both only after every earlier save of the draft has settled; the lock
 * exists only while a save holds or waits for it. One
 * transport lock serialises the fetch, apply and push of a save attempt and the fetch, merge, local version reference
 * and the two pushes of a finalize attempt (GDR-STORE-6), so two operations of the clone never interleave their
 * transport and no pruning fetch deletes the local version reference of a finalize before its push. The order is
 * fixed: the shared side of the maintenance lock, then, for a save, the draft lock, then the transport lock per
 * attempt; a finalize takes no draft lock, and the expiry takes the exclusive side only, so no cycle arises. A thread that holds the shared side and asks
 * for the exclusive side, a callback re-entering the writer, is refused ({@link #exclusive}) instead of waiting for
 * itself. The locks are in-process only.
 * <p>
 * A close of the writer takes the anchoring lock to set its closed flag. A thread that holds any lock of the guard, a
 * callback running inside an operation of the clone, does not ask for it ({@link #insideCallback()}): under the shared
 * side or the transport lock it would wait for a due check that holds the anchoring lock and waits for the transport
 * lock in turn, and under the anchoring lock, which is reentrant, it would release the repository under the running
 * due check.
 * <p>
 * The transport lock also serialises the writes and pushes of the anchoring (GDR-STORE-16, GDR-STORE-17): the fetch of
 * a due check, the checkpoint commit with its local tag and the tag push, and each anchor note with the push of its
 * notes reference run in one transport section, so no pruning fetch of a concurrent save deletes a local checkpoint tag
 * or overwrites a local notes commit before its push. One anchoring lock serialises the due checks of the clone; it is
 * taken first, before the shared side of the maintenance lock and the transport lock, and a save, a finalize or a fetch
 * never takes it, so no cycle arises and a slow anchor provider holds no lock those operations need.
 * <p>
 * One reentrant index lock ({@link #indexLock()}) serialises the refreshes, retries and snapshots of the indexes of
 * every writer open on the clone. It comes last: a thread waits for it, and for the lock of a subscription of a commit
 * listener, only while it holds none of the locks above, since an operation emits after it released them and a save,
 * a finalize or a fetch from a thread that holds one is refused ({@link #insideCallback()}). A thread that holds the
 * lock of a subscription may wait for the index lock; one that holds the index lock never waits for a subscription.
 * <p>
 * A subscription of a commit listener is refused to a thread that holds one of the locks above as well
 * ({@link StoreClone#subscribe}): it would hand the listener a move queued meanwhile under that lock, and the listener
 * may ask for any other.
 * <p>
 * The guard also keeps the branches an open took out of the clone because it could not check them
 * ({@link #takenOut()}), so that every writer of the clone tells them, how often each was taken out
 * ({@link #timesTakenOut}), and the events of the writers open on it.
 * <p>
 * The guard does not close the check-then-act window between reading a draft reference and moving it: that window is
 * closed by the lock-held expected-id comparison of {@link de.cuioss.git.document.core.ReferenceUpdater}, which also
 * protects against a writer outside this process.
 */
final class RepositoryGuard {

    /**
     * The guard of every clone opened in this JVM, by the real path of its git directory; never removed. The map is
     * bounded by the number of clone paths the JVM opens, one entry per clone, which the configuration fixes at start.
     */
    private static final ConcurrentMap<Path, RepositoryGuard> GUARDS = new ConcurrentHashMap<>();

    /**
     * The detail of an exclusive request from a thread that holds the shared side of the maintenance lock: a callback
     * that re-entered the writer.
     */
    static final String REENTERED = "maintenance: re-entered from a callback that holds the shared lock";

    /**
     * The detail of an exclusive request while another thread holds the maintenance lock: an upload, a draft write, a
     * save, a finalize or another holder of the shared side, or another expiry on the exclusive side; the caller
     * retries later.
     */
    static final String BUSY = "maintenance: the lock is held by another operation, retry later";

    /**
     * The detail of a close from a thread that holds a lock of the guard: a callback that closed the writer inside the
     * operation that called it.
     */
    static final String CLOSE_IN_CALLBACK = "close: refused inside a callback that holds a lock of the clone";

    /**
     * The detail of a subscription from a thread that holds a lock of the guard: a callback that subscribed a listener
     * inside the operation that called it.
     */
    static final String SUBSCRIBE_IN_CALLBACK =
            "subscribe: refused inside a callback that holds a lock of the clone";

    /** The name of the action argument, in the message of its null check. */
    private static final String ACTION = "action";

    /** The name of the branch argument, in the message of its null check. */
    private static final String BRANCH = "branch";

    private final ReentrantReadWriteLock maintenance = new ReentrantReadWriteLock();
    private final ReentrantLock transport = new ReentrantLock();
    private final ReentrantLock anchoring = new ReentrantLock();

    /**
     * The lock of every draft reference a save currently holds or waits for, by its full name. An entry is registered
     * and released only inside one atomic map operation on its key, together with the count of its holders, and is
     * removed when the last holder releases it: the map stays bounded by the saves in flight, and a save never locks
     * an instance that is no longer in the map, so two saves of one draft always meet the same lock.
     */
    private final ConcurrentMap<String, DraftLock> drafts = new ConcurrentHashMap<>();

    /**
     * The events of every open writer of the clone, so the branch moves the hold of one writer's open makes reach the
     * observers of the others (GDR-STORE-26). An entry is added when a writer's open completed and removed by its close,
     * so the set is bounded by the open writers of the clone.
     */
    private final Set<StoreEvents> writers = ConcurrentHashMap.newKeySet();

    /**
     * The one reentrant lock of the indexes of every writer of the clone ({@link StoreIndex}): each serialises its
     * refreshes and snapshots on it. The moves of an operation reach the indexes of every writer of the clone
     * ({@link StoreEvents#emit}), so one lock for them all leaves no two indexes that could wait for each other.
     */
    private final ReentrantLock index = new ReentrantLock();

    /**
     * The branches the clone does not hold although the remote may, because no hold could check them
     * (GDR-STORE-26), by their full names: those the hold of an open took out and those whose fetch failed before
     * the clone ever held them. Written by the hold of whichever writer ran last, under the transport lock; read by
     * every reader of every writer of the clone, without a lock.
     */
    private final Set<String> takenOut = ConcurrentHashMap.newKeySet();

    /**
     * How often each branch came into {@link #takenOut} and stayed, by its full name; a branch never taken out has no
     * entry. Written under the transport lock, after the branch was added to the set and before it can leave it; read
     * without a lock. It only grows, by one entry for each branch ever taken out.
     */
    private final ConcurrentMap<String, Long> timesTakenOut = new ConcurrentHashMap<>();

    /** Whether a writer of the clone was opened in this JVM; read and set under the monitor of the guard. */
    private boolean opened;

    /**
     * The lock of one draft reference with the number of saves holding or waiting for it. The count is read and changed
     * only inside a {@link ConcurrentMap#compute} of its key, which the map runs atomically per key.
     */
    private static final class DraftLock {

        private final ReentrantLock lock = new ReentrantLock();
        private int holders;
    }

    /**
     * Returns the one guard of a clone, shared by every {@link StoreWriter} of the JVM that opens it, so the garbage
     * collection of one writer never runs while another writer of the same clone holds objects not yet referenced.
     * The key is the real path of the git directory ({@link Path#toRealPath}), else its normalised absolute path, so
     * two spellings of one directory share the guard.
     *
     * @param clone the git directory of the clone
     * @return the guard of the clone
     * @throws NullPointerException if {@code clone} is {@code null}
     */
    static RepositoryGuard of(Path clone) {
        return GUARDS.computeIfAbsent(canonical(Objects.requireNonNull(clone, "clone")), path -> new RepositoryGuard());
    }

    /**
     * Runs an action at the opening of the first writer of the clone in this JVM, and at no later opening, whether
     * the first one succeeds or not: the removal of the lock files a process that ended left ({@link LeftoverLocks}).
     * An opening that runs at the same time waits until the action has ended, so it never reads or moves a reference
     * while the action runs. The action runs before the opening takes a lock of the guard, and takes none.
     *
     * @param action the action of the first opening
     * @throws NullPointerException if {@code action} is {@code null}
     */
    synchronized void atFirstOpen(Runnable action) {
        Objects.requireNonNull(action, ACTION);
        if (!opened) {
            opened = true;
            action.run();
        }
    }

    /**
     * Adds the events of a writer whose open completed.
     *
     * @param events the events of the writer
     * @throws NullPointerException if {@code events} is {@code null}
     */
    void attach(StoreEvents events) {
        writers.add(Objects.requireNonNull(events, "events"));
    }

    /**
     * Removes the events of a writer that is closed; events never attached are ignored.
     *
     * @param events the events of the writer
     */
    void detach(StoreEvents events) {
        writers.remove(events);
    }

    /**
     * Returns the events of every open writer of the clone.
     *
     * @return a copy of the attached events, in no particular order
     */
    List<StoreEvents> attached() {
        return List.copyOf(writers);
    }

    /**
     * Returns the one lock of the indexes of every writer of the clone.
     *
     * @return the lock, the same on every call
     */
    ReentrantLock indexLock() {
        return index;
    }

    /**
     * Replaces the branches the clone lacks because no hold could check them, with what a hold found: those that
     * failed in it and, after an open without a fetch, those an earlier hold told and it could not visit; called
     * under the transport lock.
     *
     * @param branches the full names of the branches a reader must not take for absent
     * @throws NullPointerException if {@code branches} or one of them is {@code null}
     */
    void takenOut(Set<String> branches) {
        Set<String> now = Set.copyOf(branches);
        // first what ended, then what began: a branch that stays is in the set throughout
        takenOut.retainAll(now);
        for (String branch : now) {
            if (takenOut.add(branch)) {
                countTakenOut(branch);
            }
        }
    }

    /**
     * Adds a branch the hold of an open is about to take out of the clone; called under the transport lock. Once the
     * branch is out, {@link #countTakenOut} counts it; one that stays is withdrawn by {@link #keep}.
     *
     * @param branch the full name of the branch
     * @return whether the call added the branch; {@code false} for one an earlier hold told already
     */
    boolean takeOut(String branch) {
        return takenOut.add(Objects.requireNonNull(branch, BRANCH));
    }

    /**
     * Withdraws a {@link #takeOut} that added a branch the hold of an open could not take out; called under the
     * transport lock.
     *
     * @param branch the full name of the branch
     */
    void keep(String branch) {
        takenOut.remove(Objects.requireNonNull(branch, BRANCH));
    }

    /**
     * Counts that a branch was taken out; called under the transport lock, after the branch was added to
     * {@link #takenOut()} and before it can leave it.
     *
     * @param branch the full name of the branch
     */
    void countTakenOut(String branch) {
        timesTakenOut.merge(Objects.requireNonNull(branch, BRANCH), 1L, Long::sum);
    }

    /**
     * Returns how often a branch was taken out of the clone since the JVM started. A reader that keeps what it read of
     * a branch reads the count first and the branch after it, and later asks whether the branch is out before it
     * compares the count: the count changes while the branch is out, so a reader that meets the branch as returned
     * meets the new count.
     *
     * @param branch the full name of the branch
     * @return the count, 0 for a branch never taken out; it never falls
     */
    long timesTakenOut(String branch) {
        return timesTakenOut.getOrDefault(branch, 0L);
    }

    /**
     * Tells whether the clone lacks a branch because no hold could check it.
     *
     * @param branch the full name of the branch
     * @return whether a reader must not take the branch for absent
     */
    boolean takenOut(String branch) {
        return takenOut.contains(branch);
    }

    /**
     * Returns the branches the clone lacks because no hold could check them.
     *
     * @return a copy of their full names, in no particular order
     */
    Set<String> takenOut() {
        return Set.copyOf(takenOut);
    }

    private static Path canonical(Path clone) {
        try {
            return clone.toRealPath();
        } catch (IOException e) {
            return clone.toAbsolutePath().normalize();
        }
    }

    /**
     * Runs an action under the shared side of the maintenance lock: an upload, a draft write, a save or a finalize,
     * and every other operation the class description lists.
     *
     * @param action the action
     * @param <T>    the result type
     * @return the result of the action
     */
    <T> T shared(Supplier<T> action) {
        return locked(maintenance.readLock(), action);
    }

    /**
     * Runs an action under the exclusive side of the maintenance lock, without waiting for it: the deletes and the
     * garbage collection of the draft expiry.
     * <p>
     * The shared side cannot be upgraded: a thread that holds it and asked for the exclusive side would wait for itself
     * forever. A request from such a thread, a {@link SaveStep} or an {@link IndexContributor} that calls back into the
     * writer under the locks of the operation that called it, is refused first, before the lock is tried: it reads the
     * calling thread's own hold count of the shared side, a fact of that thread alone, so no other thread can change it
     * between the check and the attempt.
     * <p>
     * The exclusive side is then taken by one atomic {@link java.util.concurrent.locks.Lock#tryLock()}, which never
     * queues: while an upload, a draft write, a save or a finalize holds the shared side, or another expiry holds the
     * exclusive side, the action does not run and the caller may retry later. No window lies between the test and the acquisition.
     *
     * @param action the action
     * @param <V>    the value type of the result
     * @return the result of the action; {@link StoreOutcome#REFUSED} with the detail {@value #REENTERED} when the
     *         calling thread holds the shared side of the maintenance lock; the passed-on
     *         {@link de.cuioss.git.document.core.GitOutcome#CONFLICT} with the detail {@value #BUSY} when another
     *         thread holds either side, the action not run
     * @throws NullPointerException if {@code action} is {@code null}
     */
    <V> StoreResult<V> exclusive(Supplier<StoreResult<V>> action) {
        Objects.requireNonNull(action, ACTION);
        if (maintenance.getReadHoldCount() > 0) {
            return StoreResult.of(StoreOutcome.REFUSED, REENTERED);
        }
        Lock exclusive = maintenance.writeLock();
        if (!exclusive.tryLock()) {
            return new StoreResult<>(new StoreResult.PassedOn(GitOutcome.CONFLICT), null, BUSY);
        }
        try {
            return action.get();
        } finally {
            exclusive.unlock();
        }
    }

    /**
     * Whether the calling thread holds a lock of the guard: the shared side of the maintenance lock (a save, a finalize,
     * a draft write and the callbacks they run), the transport lock (a fetch, an attempt of a save or a finalize, the
     * writes of a due check, and the callbacks run inside them) or the anchoring lock (a due check and the anchor
     * provider it calls). It reads the calling thread's own hold counts only and takes or releases no lock, so it never
     * waits.
     *
     * @return {@code true} if the calling thread holds the shared side of the maintenance lock, the transport lock or
     *         the anchoring lock
     */
    boolean insideCallback() {
        return maintenance.getReadHoldCount() > 0 || transport.isHeldByCurrentThread()
                || anchoring.isHeldByCurrentThread();
    }

    /**
     * Runs an action under the lock of one draft reference: one save of that draft, from its read to its settlement.
     *
     * @param draftRef the full name of the draft reference
     * @param action   the action
     * @param <T>      the result type
     * @return the result of the action
     * @throws NullPointerException if an argument is {@code null}
     */
    <T> T draft(String draftRef, Supplier<T> action) {
        return draft(draftRef, () -> {
            // no pause between registration and lock outside the tests
        }, action);
    }

    /**
     * Runs an action under the lock of one draft reference, with a pause point between the registration of the lock and
     * taking it, through which a test holds a save at the moment another save may release the lock.
     *
     * @param draftRef the full name of the draft reference
     * @param pause    run after the lock is registered and before it is taken
     * @param action   the action
     * @param <T>      the result type
     * @return the result of the action
     * @throws NullPointerException if an argument is {@code null}
     */
    <T> T draft(String draftRef, Runnable pause, Supplier<T> action) {
        Objects.requireNonNull(draftRef, "draftRef");
        Objects.requireNonNull(pause, "pause");
        Objects.requireNonNull(action, ACTION);
        DraftLock entry = drafts.compute(draftRef, (name, existing) -> {
            DraftLock registered = existing == null ? new DraftLock() : existing;
            registered.holders++;
            return registered;
        });
        try {
            pause.run();
            return locked(entry.lock, action);
        } finally {
            // the last holder removes the entry in the same atomic operation that counts it down
            drafts.computeIfPresent(draftRef, (name, registered) -> --registered.holders == 0 ? null : registered);
        }
    }

    /**
     * The number of draft locks currently registered, for the tests of the bound of the map.
     *
     * @return the number of draft references a save holds or waits for
     */
    int draftLocks() {
        return drafts.size();
    }

    /**
     * Runs an action under the transport lock: the fetch, apply and push of one save attempt, or the fetch, merge,
     * local version reference and pushes of one finalize attempt.
     *
     * @param action the action
     * @param <T>    the result type
     * @return the result of the action
     */
    <T> T transport(Supplier<T> action) {
        return locked(transport, action);
    }

    /**
     * Runs an action under the anchoring lock: one due check of the anchoring, so two due checks of the clone never
     * request a proof for the same subject. It is taken before the shared side of the maintenance lock and the
     * transport lock, and no save, finalize or fetch takes it.
     *
     * @param action the action
     * @param <T>    the result type
     * @return the result of the action
     */
    <T> T anchoring(Supplier<T> action) {
        return locked(anchoring, action);
    }

    private static <T> T locked(Lock lock, Supplier<T> action) {
        Objects.requireNonNull(action, ACTION);
        lock.lock();
        try {
            return action.get();
        } finally {
            lock.unlock();
        }
    }
}
