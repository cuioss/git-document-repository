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
package de.cuioss.git.document.forms;

import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SortedMap;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitResult;
import de.cuioss.git.document.core.JGitRepositoryOperations;
import de.cuioss.git.document.core.RemotePolicy;
import de.cuioss.git.document.core.RepositoryOperations;
import de.cuioss.git.document.store.StoreReferences;
import org.jspecify.annotations.Nullable;

/**
 * A test double of the {@link RepositoryOperations} of {@code git-core}, reached through the public seam
 * {@code StoreWriter.open}: it delegates every call to the real {@link JGitRepositoryOperations} of a local-only policy
 * and fails the calls of a scripted kind with a scripted outcome, without touching the remote, as often as scripted.
 * <p>
 * The kinds are those a finalize makes and a save does not: the push of {@code main} and the push of a version
 * reference, and the fetch of one version reference a finalize makes when the remote refused it. A save pushes its
 * working or collection branch only, so a script never fails the save before the finalize. Besides failing calls, the
 * double runs an action once right before the next push of a named reference reaches the remote, as a rival writer that
 * wins the race for that reference would, and counts the pushes of every reference. A double serves the thread of one
 * test.
 */
final class ScriptedOperations implements RepositoryOperations {

    /** The kinds of calls a script fails. */
    enum Call {
        /** The push of {@code refs/heads/main}. */
        PUSH_MAIN,
        /** The push of a version reference. */
        PUSH_VERSION,
        /** The fetch of one version reference, after the remote refused the push of that reference. */
        FETCH_VERSION
    }

    private final RepositoryOperations delegate = new JGitRepositoryOperations(RemotePolicy.localOnly());
    private final Map<Call, Deque<GitOutcome>> scripted = new EnumMap<>(Call.class);
    private final Map<Call, Integer> failed = new EnumMap<>(Call.class);
    private final Map<String, Runnable> beforePush = new HashMap<>();
    private final Map<String, Integer> pushes = new HashMap<>();
    private final Set<String> lostAcknowledgments = new HashSet<>();
    private int fetches;

    /**
     * Runs an action once, right before the next push of a reference is passed to the remote.
     *
     * @param remoteRef the reference on the remote, for example a collection branch
     * @param action    the action, for example the save of a rival writer onto that reference
     * @return this double
     */
    ScriptedOperations beforePush(String remoteRef, Runnable action) {
        beforePush.put(remoteRef, action);
        return this;
    }

    /**
     * Passes the next push of a reference to the remote and answers it as {@link GitOutcome#UNREACHABLE}, as when the
     * connection ends before the acknowledgment arrives.
     *
     * @param remoteRef the reference on the remote
     * @return this double
     */
    ScriptedOperations loseAcknowledgment(String remoteRef) {
        lostAcknowledgments.add(remoteRef);
        return this;
    }

    /**
     * How many pushes of a reference the writer asked for, scripted or delegated.
     *
     * @param remoteRef the reference on the remote
     * @return the number of calls of {@link #push(PushInput)} for that reference
     */
    int pushes(String remoteRef) {
        return pushes.getOrDefault(remoteRef, 0);
    }

    /**
     * Fails the next calls of a kind.
     *
     * @param call    the kind of call
     * @param outcome the outcome each failed call returns, never {@link GitOutcome#OK}
     * @param times   how many of the next calls of that kind fail
     * @return this double
     */
    ScriptedOperations fail(Call call, GitOutcome outcome, int times) {
        Deque<GitOutcome> queue = scripted.computeIfAbsent(call, ignored -> new ArrayDeque<>());
        for (int index = 0; index < times; index++) {
            queue.add(outcome);
        }
        return this;
    }

    /**
     * How many calls of a kind the script failed.
     *
     * @param call the kind of call
     * @return the number of failed calls
     */
    int failed(Call call) {
        return failed.getOrDefault(call, 0);
    }

    /**
     * How many fetches the writer asked for, scripted or delegated.
     *
     * @return the number of calls of {@link #fetch(FetchInput)}
     */
    int fetches() {
        return fetches;
    }

    /** The scripted outcome of the next call of a kind, consumed, or {@code null} to delegate it. */
    private @Nullable GitOutcome next(Call call) {
        Deque<GitOutcome> queue = scripted.get(call);
        GitOutcome outcome = queue == null ? null : queue.poll();
        if (outcome != null) {
            failed.merge(call, 1, Integer::sum);
        }
        return outcome;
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
        fetches++;
        boolean oneVersion = input.refSpecs().size() == 1
                && input.refSpecs().getFirst().startsWith("+" + StoreReferences.GIT_TAGS);
        @Nullable GitOutcome outcome = oneVersion ? next(Call.FETCH_VERSION) : null;
        return outcome == null ? delegate.fetch(input)
                : GitResult.of(outcome, "scripted fetch of a version reference");
    }

    @Override
    public GitResult<RefUpdate> push(PushInput input) {
        pushes.merge(input.remoteRef(), 1, Integer::sum);
        @Nullable Runnable action = beforePush.remove(input.remoteRef());
        if (action != null) {
            action.run();
        }
        @Nullable GitOutcome outcome = null;
        if (StoreReferences.MAIN.equals(input.remoteRef())) {
            outcome = next(Call.PUSH_MAIN);
        } else if (input.remoteRef().startsWith(StoreReferences.GIT_TAGS)) {
            outcome = next(Call.PUSH_VERSION);
        }
        if (outcome != null) {
            return GitResult.of(outcome, "scripted push of " + input.remoteRef());
        }
        GitResult<RefUpdate> pushed = delegate.push(input);
        return lostAcknowledgments.remove(input.remoteRef())
                ? GitResult.of(GitOutcome.UNREACHABLE, "scripted lost acknowledgment of " + input.remoteRef()) : pushed;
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
