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
 * the store, and after the index was refreshed, or on the thread of a concurrent trigger of the same subscription that
 * was delivering already; the calls of one subscription never overlap. A listener may call the store, a save included:
 * the commits that call adds are delivered after the listener returned, and listeners that save onto each other's
 * branches never deadlock.
 * <p>
 * A listener handles its own failures and throws nothing; the store catches nothing around the call. An exception it
 * throws propagates unchanged to the caller of the save, finalize or fetch that triggered the call, or of
 * {@link StoreWriter#subscribe} when the subscription delivers while it starts: the commit stays pushed, and the
 * listeners after it are not called then. A listener left uncalled that way, because another listener or an
 * {@link IndexContributor} threw, receives the commit with the next save, finalize or fetch of the writer that moves a
 * reference, whichever branch it moves, unless a failure not seen before ends that operation too. The listeners are
 * called in ascending order of when they last threw, one that never threw first and equal ones in the order they
 * subscribed, so a listener that threw comes after the others with the next operation: a listener that keeps failing
 * does not keep another from its commits. Every commit of the move the throwing listener was handed, the one it threw on
 * included, counts as delivered and is never delivered again; the later commits of the same move stay queued and are
 * delivered by the next delivery of the subscription, with that next operation, also when the next move of the branch
 * no longer reaches them. A subscription whose listener throws inside {@link StoreWriter#subscribe} is closed before the
 * exception propagates, since no subscription reaches the caller to close it, and its queued commits are never
 * delivered. On a periodic fetch the exception reaches the caller's executor and
 * ends that schedule ({@link StoreWriter#fetchPeriodically}). The store keeps no progress of a listener: what must not
 * be lost has to be derivable from the Git state at start.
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
     * The subscription of one listener to one branch; closing it ends the calls.
     *
     * @since 0.1
     */
    interface Subscription extends AutoCloseable {

        /**
         * Unsubscribes the listener: a call in progress on another thread ends first, no call starts after this method
         * returned, and
         * closing again has no effect. Called from within a listener call of another subscription, it does not wait for
         * a call of this subscription in progress on another thread.
         */
        @Override
        void close();
    }
}
