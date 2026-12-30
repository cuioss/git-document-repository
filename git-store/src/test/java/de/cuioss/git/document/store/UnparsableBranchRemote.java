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

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.SortedMap;
import java.util.TreeMap;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitResult;
import de.cuioss.git.document.core.JGitRepositoryOperations;
import de.cuioss.git.document.core.RemotePolicy;
import de.cuioss.git.document.core.RepositoryOperations;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.transport.RefSpec;

/**
 * The real operations against a local remote, with one more branch as a Git server would serve it: a branch whose
 * tip is a commit JGit cannot parse. The in-process server of JGit 8.0.0, which serves the local remote of the
 * fixtures, parses every reference it advertises and so serves no repository that holds such a branch, and the
 * operations refuse to run another server program ({@code RefusingFS}). So the branch is no reference of the remote:
 * this double advertises it, and ends every fetch and every clone that asks for it as the operations answer the
 * failure the client of JGit ends with behind a Git server ({@link UnparsableTipBehindGitTest} shows that failure
 * against {@code git upload-pack}): {@code FAILED}, the detail ending with {@code InvalidObjectIdException}. The
 * double moves no reference then. Every call that does not ask for the branch is the real one.
 */
final class UnparsableBranchRemote implements RepositoryOperations {

    /** The end of the detail of a fetch that asked for the branch. */
    static final String FAILURE = "InvalidObjectIdException";

    private final RepositoryOperations delegate = new JGitRepositoryOperations(RemotePolicy.localOnly());

    private final String branch;

    private final ObjectId tip;

    private final boolean everyFetch;

    /**
     * @param branch the full name of the branch
     * @param tip    the commit JGit cannot parse
     */
    UnparsableBranchRemote(String branch, ObjectId tip) {
        this(branch, tip, false);
    }

    private UnparsableBranchRemote(String branch, ObjectId tip, boolean everyFetch) {
        this.branch = branch;
        this.tip = tip;
        this.everyFetch = everyFetch;
    }

    /**
     * The remote of a Git server with a Git tag at a commit JGit cannot parse: every fetch fails, whatever it asks
     * for, and the remote advertises its own branches.
     *
     * @return the double
     */
    static UnparsableBranchRemote failingEveryFetch() {
        return new UnparsableBranchRemote("", ObjectId.zeroId(), true);
    }

    private boolean asksForTheBranch(List<String> refSpecs) {
        return refSpecs.stream().map(RefSpec::new).anyMatch(spec -> !spec.isMatching() && spec.matchSource(branch));
    }

    private static <V> GitResult<V> failed() {
        return GitResult.of(GitOutcome.FAILED, "remote origin: " + FAILURE);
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
        // a clone mirrors every branch: its fetch asks for this one
        return input.unfetched() || Files.exists(input.gitDir()) ? delegate.cloneIfMissing(input) : failed();
    }

    @Override
    public GitResult<List<GitCommitInfo>> log(Path root, String revision, int maxCount) {
        return delegate.log(root, revision, maxCount);
    }

    @Override
    public GitResult<SortedMap<String, String>> advertised(FetchInput input) {
        var real = delegate.advertised(input);
        if (!real.isOk() || everyFetch || !asksForTheBranch(input.refSpecs())) {
            return real;
        }
        SortedMap<String, String> advertised = new TreeMap<>(real.value());
        advertised.put(branch, tip.name());
        return GitResult.ok(advertised);
    }

    @Override
    public GitResult<List<RefUpdate>> fetch(FetchInput input) {
        return everyFetch || asksForTheBranch(input.refSpecs()) ? failed() : delegate.fetch(input);
    }

    @Override
    public GitResult<RefUpdate> push(PushInput input) {
        return delegate.push(input);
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
