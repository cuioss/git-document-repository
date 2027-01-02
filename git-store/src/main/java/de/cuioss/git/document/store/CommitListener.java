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

/**
 * An in-process listener of the new commits of one branch (GDR-STORE-10), subscribed through
 * {@link StoreWriter#subscribe(String, CommitListener)}.
 * <p>
 * The store calls the listener with each new commit of its branch, oldest first and once: every commit reachable from
 * the branch that was not reachable from its tip when the listener subscribed (from the tip of any branch, for a
 * branch that did not exist yet), after every save or finalize the store pushed onto the branch, and after every fetch
 * that moved the branch. The call happens on the thread of the save, finalize or fetch, after it released every lock of
 * the store, and after every index of the writer was called, or on the thread of a concurrent trigger of the same
 * subscription that was delivering already; the calls of one subscription never overlap. When an
 * {@link IndexContributor} threw, an index may not hold the commit when the listener is called: an index whose refresh
 * threw keeps its previous state until a later save, finalize or fetch of the writer refreshes it, and the document
 * the contributor threw on keeps its previous entry until its content changes or a retry completes: the index skips it
 * while its source stays at the commit it failed at and calls the contributor for it again, once, with every new
 * commit of that source ({@link StoreIndex}). A listener may call the store, a save included:
 * the commits that call adds to the listener's own branch are delivered to it after it returned, and listeners that
 * save onto each other's branches never deadlock. A listener cannot be subscribed from inside a {@link SaveStep} or an
 * {@link AnchorProvider} call of a due check, whose thread holds a lock of the store: {@link StoreWriter#subscribe}
 * refuses it there.
 * <p>
 * A listener handles its own failures and throws nothing; the store catches nothing around the call. An exception it
 * throws propagates unchanged to the caller of the save, finalize or fetch that triggered the call, or of
 * {@link StoreWriter#subscribe} when the subscription delivers while it starts: the commit stays pushed, and the
 * listeners after it are not called then. A listener left uncalled that way, because another listener or an
 * {@link IndexContributor} threw, receives the commit with a later save, finalize or fetch of the writer that moves a
 * reference, whichever branch it moves, also one another listener makes from within its call; each other listener
 * whose call an exception leaves and each document whose contributor newly fails can delay it by at most one such
 * operation. A document whose contributor threw before delays it no further: an operation whose index refresh ends at
 * such a document, by a retry that throws again, calls the listeners before that exception reaches its caller, and an
 * exception a listener throws then is added to it as suppressed. An operation a listener makes from within its call
 * can call other listeners, those of the branches it
 * moves and those it catches up, but no listener whose call is in progress on that thread: an exception one of them
 * throws propagates out of the operation and, unless the calling listener handles it, out of that call too, which then
 * counts as a call left by an exception, and the commit the calling listener was handed counts as delivered. The
 * listeners are called in ascending order of when a call of theirs was last left by an exception, one whose calls
 * never were first and equal ones in the order they subscribed, so such a listener goes behind every listener whose
 * call no exception has left since: a listener that keeps failing never keeps another from being handed its commits.
 * Every commit of the move the listener whose call an exception left was handed, the one of that call included, counts
 * as delivered and is never delivered again; the later commits of the same move stay queued and are delivered by the
 * next delivery of the subscription, also when the next move of the branch no longer reaches them. A subscription
 * whose listener throws inside {@link StoreWriter#subscribe} is closed before the exception propagates, since no
 * subscription reaches the caller to close it, and its queued commits are never delivered. On a periodic fetch the
 * exception reaches the caller's executor and ends that schedule ({@link StoreSchedules#fetchPeriodically}). The store
 * keeps no progress of a listener: what must not be lost has to be derivable from the Git state at start.
 * <p>
 * A listener is called with the commits of its branch whichever writer of the clone moved it: the moves of a save, a
 * finalize, a fetch, a due check and an open reach the listeners of every open writer of the clone, each commit once
 * per subscription. New commits the clone cannot read are not lost: the listener is told ({@link #missed}), and they
 * are delivered once they can be read. A branch the clone lacked because no open or fetch could check it
 * ({@link StoreWriter#takenOut()}) calls the listener with its tip when it returns, also when the listener was handed
 * that commit before.
 *
 * @since 0.1
 */
@FunctionalInterface
public interface CommitListener {

    /**
     * Called with one new commit of the subscribed branch.
     *
     * @param branch   the full name of the branch, such as {@code refs/heads/main}
     * @param commitId the full id of the new commit
     */
    void committed(String branch, String commitId);

    /**
     * Called when the new commits of the subscribed branch could not be read from the clone, as with a commit that
     * cannot be parsed or an object file that cannot be opened (GDR-STORE-10): the listener was not called with them
     * and may lag behind its branch. The move stays queued and is read again by the next save, finalize or fetch of
     * any writer of the clone; once it can be read, {@link #committed} is called with its commits, and with its tip
     * also when no commit of it is new to the listener, so a listener that marked its state as outdated here reads
     * the branch again. The method is called once for a failure that lasts, not with every attempt. A listener that
     * answers from a state it derived from the branch tells its callers that it cannot answer until
     * {@link #committed} is called again. Does nothing by default.
     *
     * @param branch the full name of the branch, such as {@code refs/heads/main}
     */
    default void missed(String branch) {
        // a listener without a state of its own has nothing to mark
    }

    /**
     * The subscription of one listener to one branch; closing it ends the calls.
     *
     * @since 0.1
     */
    interface Subscription extends AutoCloseable {

        /**
         * Unsubscribes the listener: a call in progress on another thread ends first, no call starts after this method
         * returned, and
         * closing again has no effect. Called from within a listener call of another subscription, or from within a call
         * of an index of the writer (an {@link IndexContributor}), it does not wait for a call of this subscription in
         * progress on another thread: that call ends on its own, and the method stops only the calls the thread that
         * delivers has not yet started, so one further call may start while it returns.
         */
        @Override
        void close();
    }
}
