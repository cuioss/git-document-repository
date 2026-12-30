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

import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.SortedMap;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitResult;
import de.cuioss.git.document.core.JGitRepositoryOperations;
import de.cuioss.git.document.core.RemotePolicy;
import de.cuioss.git.document.core.RepositoryOperations;
import org.eclipse.jgit.transport.CredentialsProvider;
import org.jspecify.annotations.Nullable;

/**
 * A hand-written test double of {@link RepositoryOperations}: it delegates to {@link JGitRepositoryOperations} under
 * the local-only policy, records the inputs of every clone, fetch and push, and can script the next results of fetch
 * and push, for example {@link GitOutcome#CREDENTIALS_INVALID}, {@link GitOutcome#UNREACHABLE} or
 * {@link GitOutcome#LEASE_REFUSED}, also for the push of one named remote reference only, or run an action right before
 * the next push, such as a concurrent writer moving the remote branch.
 * <p>
 * A scripted result is returned instead of calling the delegate, so nothing is sent. The double is safe for use by
 * several threads.
 */
final class ScriptedRepositoryOperations implements RepositoryOperations {

    /** The detail of every scripted result. */
    static final String SCRIPTED = "scripted";

    private final RepositoryOperations delegate = new JGitRepositoryOperations(RemotePolicy.localOnly());
    private final Deque<GitOutcome> fetchScript = new ArrayDeque<>();
    private final Deque<GitOutcome> pushScript = new ArrayDeque<>();
    private final Deque<Runnable> beforePush = new ArrayDeque<>();
    private final Map<String, Deque<GitOutcome>> pushScriptByRef = new HashMap<>();
    private final Map<String, Deque<Consumer<PushInput>>> beforePushByRef = new HashMap<>();
    private final List<CloneInput> clones = new ArrayList<>();
    private final List<FetchInput> fetches = new ArrayList<>();
    private int unchangedFetches;
    private int failedAfterRunning;
    private final Deque<GitOutcome> lostAcknowledgments = new ArrayDeque<>();
    private final List<PushInput> pushes = new ArrayList<>();

    /**
     * Scripts the result of the next fetches, one per outcome, in order.
     *
     * @param outcomes the outcomes, each a non-success
     * @return this double
     */
    synchronized ScriptedRepositoryOperations failFetch(GitOutcome... outcomes) {
        fetchScript.addAll(List.of(outcomes));
        return this;
    }

    /**
     * Scripts the next fetches to succeed without changing the clone, as a fetch that found the remote unchanged does,
     * so a test can read a reference it wrote into the clone that a mirroring fetch would overwrite.
     *
     * @param count the number of fetches
     * @return this double
     */
    synchronized ScriptedRepositoryOperations unchangedFetches(int count) {
        unchangedFetches += count;
        return this;
    }

    /**
     * Scripts the next fetches to write the clone as a fetch does and then to answer {@link GitOutcome#FAILED}, as a
     * fetch that ends after it moved references does.
     *
     * @param count the number of fetches
     * @return this double
     */
    synchronized ScriptedRepositoryOperations failFetchesAfterTheyRan(int count) {
        failedAfterRunning += count;
        return this;
    }

    /**
     * Scripts the result of the next pushes, one per outcome, in order.
     *
     * @param outcomes the outcomes, each a non-success
     * @return this double
     */
    synchronized ScriptedRepositoryOperations failPush(GitOutcome... outcomes) {
        pushScript.addAll(List.of(outcomes));
        return this;
    }

    /**
     * Scripts the result of the next pushes to one remote reference, one per outcome, in order; such a scripted result
     * is taken before one of {@link #failPush(GitOutcome...)}, and the push of every other reference is unaffected.
     *
     * @param remoteRef the full name of the remote reference, for example {@code refs/heads/main} or a version
     *                  reference
     * @param outcomes  the outcomes, each a non-success
     * @return this double
     */
    synchronized ScriptedRepositoryOperations failPushTo(String remoteRef, GitOutcome... outcomes) {
        pushScriptByRef.computeIfAbsent(remoteRef, ref -> new ArrayDeque<>()).addAll(List.of(outcomes));
        return this;
    }

    /**
     * Scripts the next push to reach the remote and to end as {@link GitOutcome#UNREACHABLE} all the same, as one whose
     * acknowledgment was lost does.
     *
     * @return this double
     */
    synchronized ScriptedRepositoryOperations loseNextAcknowledgment() {
        return loseNextAcknowledgment(GitOutcome.UNREACHABLE);
    }

    /**
     * Scripts the next push to reach the remote and to end as the given outcome all the same, as one whose
     * acknowledgment was lost does: {@link GitOutcome#UNREACHABLE}, or {@link GitOutcome#FAILED} for a transport that
     * broke after the remote took the update.
     *
     * @param outcome the outcome the push ends as, a non-success
     * @return this double
     */
    synchronized ScriptedRepositoryOperations loseNextAcknowledgment(GitOutcome outcome) {
        lostAcknowledgments.add(outcome);
        return this;
    }

    /**
     * Runs an action right before the next push reaches the delegate, once.
     *
     * @param action the action
     * @return this double
     */
    synchronized ScriptedRepositoryOperations beforeNextPush(Runnable action) {
        beforePush.add(action);
        return this;
    }

    /**
     * Runs an action with the input of the next push to one remote reference, right before it reaches the delegate,
     * once; such an action is taken before one of {@link #beforeNextPush(Runnable)}, and the push of every other
     * reference is unaffected.
     *
     * @param remoteRef the full name of the remote reference, for example a version reference
     * @param action    the action, given the input of the push
     * @return this double
     */
    synchronized ScriptedRepositoryOperations beforePushTo(String remoteRef, Consumer<PushInput> action) {
        beforePushByRef.computeIfAbsent(remoteRef, ref -> new ArrayDeque<>()).add(action);
        return this;
    }

    /** @return the inputs of every fetch, scripted ones included, in order */
    synchronized List<FetchInput> fetches() {
        return List.copyOf(fetches);
    }

    /**
     * Waits until at least the given number of fetches were recorded, or the wait passed, on the monitor of this
     * double, which every recorded fetch notifies.
     *
     * @param count the number of fetches to wait for
     * @param wait  the longest wait
     * @return whether at least that number of fetches was recorded
     * @throws InterruptedException if the waiting thread is interrupted
     */
    synchronized boolean awaitFetches(int count, Duration wait) throws InterruptedException {
        long deadline = System.nanoTime() + wait.toNanos();
        long remaining = wait.toNanos();
        while (fetches.size() < count && remaining > 0) {
            TimeUnit.NANOSECONDS.timedWait(this, remaining);
            remaining = deadline - System.nanoTime();
        }
        return fetches.size() >= count;
    }

    /** @return the inputs of every push, scripted ones included, in order */
    synchronized List<PushInput> pushes() {
        return List.copyOf(pushes);
    }

    /** @return the credentials of every clone, fetch and push, in that order of the kinds */
    synchronized List<@Nullable CredentialsProvider> credentials() {
        List<@Nullable CredentialsProvider> all = new ArrayList<>();
        clones.forEach(input -> all.add(input.credentials()));
        fetches.forEach(input -> all.add(input.credentials()));
        pushes.forEach(input -> all.add(input.credentials()));
        return all;
    }

    @Override
    public GitResult<RepositoryInfo> open(Path root) {
        return delegate.open(root);
    }

    @Override
    public GitResult<RepositoryInfo> init(Path root, String initialBranch) {
        return delegate.init(root, initialBranch);
    }

    @Override
    public GitResult<RepositoryInfo> cloneIfMissing(CloneInput input) {
        synchronized (this) {
            clones.add(input);
        }
        return delegate.cloneIfMissing(input);
    }

    @Override
    public GitResult<List<GitCommitInfo>> log(Path root, String revision, int maxCount) {
        return delegate.log(root, revision, maxCount);
    }

    @Override
    public GitResult<SortedMap<String, String>> advertised(FetchInput input) {
        return delegate.advertised(input);
    }

    @Override
    public GitResult<List<RefUpdate>> fetch(FetchInput input) {
        GitOutcome scripted;
        boolean unchanged;
        boolean failedAfter;
        synchronized (this) {
            fetches.add(input);
            scripted = fetchScript.poll();
            unchanged = scripted == null && unchangedFetches > 0;
            if (unchanged) {
                unchangedFetches--;
            }
            failedAfter = scripted == null && !unchanged && failedAfterRunning > 0;
            if (failedAfter) {
                failedAfterRunning--;
            }
            notifyAll();
        }
        if (unchanged) {
            return GitResult.ok(List.of());
        }
        if (failedAfter) {
            delegate.fetch(input);
            return GitResult.of(GitOutcome.FAILED, SCRIPTED);
        }
        return scripted == null ? delegate.fetch(input) : GitResult.of(scripted, SCRIPTED);
    }

    @Override
    public GitResult<RefUpdate> push(PushInput input) {
        GitOutcome scripted;
        @Nullable GitOutcome lost = null;
        @Nullable Runnable action = null;
        @Nullable Consumer<PushInput> refAction = null;
        synchronized (this) {
            pushes.add(input);
            Deque<GitOutcome> byRef = pushScriptByRef.get(input.remoteRef());
            scripted = byRef == null || byRef.isEmpty() ? pushScript.poll() : byRef.poll();
            if (scripted == null) {
                Deque<Consumer<PushInput>> actions = beforePushByRef.get(input.remoteRef());
                refAction = actions == null ? null : actions.poll();
                action = refAction == null ? beforePush.poll() : null;
                lost = lostAcknowledgments.poll();
            }
        }
        if (scripted != null) {
            return GitResult.of(scripted, SCRIPTED);
        }
        if (refAction != null) {
            refAction.accept(input);
        }
        if (action != null) {
            action.run();
        }
        GitResult<RefUpdate> pushed = delegate.push(input);
        return lost != null && pushed.isOk() ? GitResult.of(lost, SCRIPTED) : pushed;
    }

    @Override
    public GitResult<Path> initCache(Path cache) {
        return delegate.initCache(cache);
    }

    @Override
    public GitResult<String> fetchCommit(GitFetchCommitInput input) {
        return delegate.fetchCommit(input);
    }

    @Override
    public GitResult<byte[]> readFile(ReadFileInput input) {
        return delegate.readFile(input);
    }
}
