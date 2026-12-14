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
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.InCoreMerger;
import de.cuioss.git.document.core.MergeResult;
import de.cuioss.git.document.core.RepositoryOperations;
import de.cuioss.git.document.core.RepositoryOperations.FetchInput;
import de.cuioss.tools.logging.CuiLogger;
import org.eclipse.jgit.errors.LargeObjectException;
import org.eclipse.jgit.lib.AnyObjectId;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectReader;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.RefUpdate;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevSort;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.revwalk.filter.RevFilter;
import org.eclipse.jgit.treewalk.TreeWalk;
import org.jspecify.annotations.Nullable;

/**
 * The hold of the branches of one bare clone before a commit outside the paths of its key (GDR-STORE-26; checked
 * against JGit 7.8.1).
 * <p>
 * Every fetch of the store writes the remote branches to the clone-only references {@link StoreReferences#FETCHED_HEADS}
 * ({@link StoreReferences#FETCH_REF_SPECS}); this class alone moves the clone's {@code refs/heads/<branch>}, the
 * reference every reader of the clone reads ({@link StoreIndex}, the {@link CommitListener}s and the components that
 * read {@link StoreWriter#repository()}), and only to a checked commit. The allowed signers are read from
 * {@code signing.allowed-signers} on every open and every fetch, never from the repository. Without that key, or with a
 * file in which no entry carries {@code paths}, nothing is checked and every branch moves to its fetched tip.
 * Otherwise, for every branch, the commits the move adds are checked with the per-commit check of
 * {@link SignatureVerification}: on {@link #open} every commit of the fetched tip, on {@link #fetch} those reachable from
 * the fetched tip and not from the branch's current tip, when that tip lies on the first-parent chain of the fetched
 * tip and the file lists the same keys as at the previous check
 * ({@link AllowedSigners#sameLines}), and every commit otherwise.
 * <p>
 * A commit whose check is {@link SignatureVerification.Reason#OUTSIDE_PATHS} is offending. Seen from a later commit, it
 * is resolved when a commit between the two, itself included, is signed with a key valid and unrestricted at its
 * committer time ({@link SignatureVerification.CommitCheck#unrestricted()}) and holds every file the offending commit
 * changed outside its paths as restored: for a commit of one parent as that parent holds it, absent where the parent
 * lacks it; for a root commit absent; for a merge of two parents as the in-core merge of the parents
 * ({@link InCoreMerger}) gives it, either parent's content for a file on which the parents conflict, and for a merge the
 * merger refuses (more than one merge base, or a failure) or of more than two parents the content of any parent. A file
 * is compared by object id and mode. Every other unverified commit is not held back; the verification lists it.
 * <p>
 * The held tip of a branch is the newest commit of the first-parent chain of its fetched tip from which no unresolved
 * offending commit is reachable; without one the branch is absent from the clone. The branch moves there by a
 * compare-and-swap expecting the tip read before the check, forced since a hold may move it back; a lost swap reads the
 * tip again and checks again, up to {@value #MOVE_ATTEMPTS} times. A branch whose fetched reference is gone is deleted
 * the same way. A branch held before its fetched tip is recorded as a {@link StoreWriter.HeldBranch} with the oldest
 * unresolved offending commit the next commit of the chain reaches, logged once as {@code GIT_STORE-115} with the
 * alias and the two commit ids, and its release as {@code GIT_STORE-11}.
 * <p>
 * The hold runs under the transport lock of the clone, which every fetch, save and finalize takes; {@link #open} runs
 * before the writer is returned. A save or finalize onto a held branch is refused by its caller with the detail
 * {@code <branch>}{@value #HELD_BEFORE}{@code <offending commit id>}.
 * <p>
 * Expected failures are results: an {@link IOException} of the clone, a malformed commit included
 * ({@link CommitParsing}), and JGit's {@link LargeObjectException} for an object too large to load are the passed-on
 * {@link GitOutcome#FAILED} naming the class of the exception, and a configured allowed-signers file that cannot be read
 * is the result of {@link AllowedSigners#from}. Every other exception propagates. Nothing this class logs or returns
 * names a key, a principal or a path (GDR-NFR-3); a detail names a reference and a commit id only.
 */
final class BranchHold {

    private static final CuiLogger LOGGER = new CuiLogger(BranchHold.class);

    /** The detail, between the branch and the offending commit id, of a save or finalize onto a held branch. */
    static final String HELD_BEFORE = ": held before ";

    /** The detail, after the branch, of a branch whose compare-and-swap was lost on every attempt. */
    static final String NOT_MOVED = ": the held tip was not moved";

    /** The detail, after the alias, of a hold that could not read the clone. */
    private static final String HOLD = ": hold: ";

    /** The attempts of the compare-and-swap of one branch. */
    static final int MOVE_ATTEMPTS = 3;

    /** The state of a path a commit lacks. */
    private static final Entry ABSENT = new Entry(ObjectId.zeroId(), 0);

    private final ExplicitSave.Clone clone;
    private final RepositoryOperations operations;
    private final TechnicalUser user;
    private final StoreConfiguration configuration;
    private final InCoreMerger merger = new InCoreMerger();
    private final Map<String, StoreWriter.HeldBranch> holds = new ConcurrentHashMap<>();

    /**
     * The allowed signers the last completed hold checked with; {@code null} before the first one and without a
     * configured file. Read and written under the transport lock of the clone only.
     */
    private @Nullable AllowedSigners checkedWith;

    /**
     * Creates the hold of a clone.
     *
     * @param clone         the opened bare clone
     * @param operations    the repository operations of {@code git-core}, for the fetch
     * @param user          the technical user, holder of the credentials of every fetch
     * @param configuration the configuration of the store, from which {@code signing.allowed-signers} is read
     * @throws NullPointerException if an argument is {@code null}
     */
    BranchHold(ExplicitSave.Clone clone, RepositoryOperations operations, TechnicalUser user,
            StoreConfiguration configuration) {
        this.clone = Objects.requireNonNull(clone, "clone");
        this.operations = Objects.requireNonNull(operations, "operations");
        this.user = Objects.requireNonNull(user, "user");
        this.configuration = Objects.requireNonNull(configuration, "configuration");
    }

    /**
     * Holds every branch of a clone just opened, before its writer is returned: a branch without a fetched reference,
     * the branches of a clone the remote was just cloned into or of a clone written before the fetched references,
     * first gets one at its tip; then every commit of every fetched tip is checked.
     *
     * @return {@link StoreOutcome#OK}; the result of {@link AllowedSigners#from} for a configured file that cannot be
     *         read; or the passed-on {@link GitOutcome#FAILED} with {@code <alias>: hold: <class name>} for a clone
     *         that cannot be read, or with {@code <branch>}{@value #NOT_MOVED}
     */
    StoreResult<Boolean> open() {
        Repository repository = clone.repository();
        try {
            for (Ref branch : repository.getRefDatabase().getRefsByPrefix(StoreReferences.HEADS)) {
                String fetched = StoreReferences.FETCHED_HEADS
                        + branch.getName().substring(StoreReferences.HEADS.length());
                @Nullable ObjectId tip = branch.getObjectId();
                if (tip != null && repository.exactRef(fetched) == null) {
                    RefUpdate update = repository.updateRef(fetched);
                    update.setExpectedOldObjectId(ObjectId.zeroId());
                    update.setNewObjectId(tip);
                    update.disableRefLog();
                    // a branch without its fetched reference would be taken as deleted on the remote
                    if (update.update() != RefUpdate.Result.NEW) {
                        return new StoreResult<>(new StoreResult.PassedOn(GitOutcome.FAILED), null,
                                branch.getName() + NOT_MOVED);
                    }
                }
            }
        } catch (IOException e) {
            return failed(e.getClass());
        }
        return holdAll(new ArrayList<>(), true);
    }

    /**
     * Fetches the remote into the clone and holds every branch; called under the transport lock of the clone. The
     * branches are fetched into {@link StoreReferences#FETCHED_HEADS}, the Git tags and the notes mirrored, with the
     * credentials of the technical user, pruning what the remote deleted below these destinations. The updates of the
     * Git tags and the notes, and every move of a branch of the clone, are added to {@code updates}; the fetched
     * references are not. A configured allowed-signers file that cannot be read ends the fetch after it ran, with no
     * branch moved.
     *
     * @param updates the updates of the operation
     * @return {@link StoreOutcome#OK}; the passed-on outcome of the fetch; the result of {@link AllowedSigners#from};
     *         or the passed-on {@link GitOutcome#FAILED} of {@link #open}
     */
    StoreResult<Boolean> fetch(List<StoreEvents.Update> updates) {
        var fetched = operations.fetch(FetchInput.builder().root(clone.gitDir()).remote(StoreReferences.ORIGIN)
                .refSpecs(StoreReferences.FETCH_REF_SPECS).credentials(user.credentials()).prune(true).build());
        if (!fetched.isOk()) {
            return StoreResult.passOn(fetched);
        }
        StoreEvents.fetched(fetched.value(), updates);
        return holdAll(updates, false);
    }

    /**
     * Records a commit the remote accepted onto a branch as its fetched tip, as the next fetch would write it, so a
     * later hold does not take the branch back to an older fetched tip; called under the transport lock after an
     * accepted push of a save or finalize, whose commit was built on the checked tip.
     *
     * @param branch the full name of the branch
     * @param commit the pushed commit
     * @throws IOException if the fetched reference cannot be written
     */
    void pushed(String branch, ObjectId commit) throws IOException {
        RefUpdate update = clone.repository()
                .updateRef(StoreReferences.FETCHED_HEADS + branch.substring(StoreReferences.HEADS.length()));
        update.setNewObjectId(commit);
        update.setForceUpdate(true);
        update.disableRefLog();
        RefUpdate.Result result = update.update();
        if (result == RefUpdate.Result.IO_FAILURE || result == RefUpdate.Result.LOCK_FAILURE
                || result == RefUpdate.Result.REJECTED) {
            throw new IOException("the fetched reference of a branch was not written: " + result);
        }
    }

    /**
     * Returns the hold of a branch.
     *
     * @param branch the full name of the branch
     * @return the hold, or empty when the branch is not held
     */
    Optional<StoreWriter.HeldBranch> held(String branch) {
        return Optional.ofNullable(holds.get(branch));
    }

    /**
     * Tells whether any branch of the clone is held.
     *
     * @return whether a hold is recorded
     */
    boolean anyHeld() {
        return !holds.isEmpty();
    }

    /**
     * Returns every hold, sorted by branch.
     *
     * @return the holds
     */
    List<StoreWriter.HeldBranch> heldBranches() {
        return holds.values().stream().sorted(Comparator.comparing(StoreWriter.HeldBranch::branch)).toList();
    }

    /**
     * The detail of a save or finalize onto a held branch.
     *
     * @param held the hold
     * @return {@code <branch>}{@value #HELD_BEFORE}{@code <offending commit id>}
     */
    static String refusal(StoreWriter.HeldBranch held) {
        return held.branch() + HELD_BEFORE + held.offendingCommitId();
    }

    private StoreResult<Boolean> holdAll(List<StoreEvents.Update> updates, boolean full) {
        @Nullable AllowedSigners allowed = null;
        if (configuration.signing().allowedSigners() != null) {
            var read = AllowedSigners.from(configuration);
            if (!read.isOk()) {
                return new StoreResult<>(read.outcome(), null, read.detail());
            }
            allowed = Objects.requireNonNull(read.value());
        }
        // a changed file may make an earlier commit offending or restoring: every commit is checked again
        boolean changed = allowed == null ? checkedWith != null : !allowed.sameLines(checkedWith);
        @Nullable AllowedSigners signers = allowed != null && allowed.restricted() ? allowed : null;
        Repository repository = clone.repository();
        try {
            Set<String> branches = new TreeSet<>();
            for (Ref branch : repository.getRefDatabase().getRefsByPrefix(StoreReferences.HEADS)) {
                branches.add(branch.getName());
            }
            for (Ref fetched : repository.getRefDatabase().getRefsByPrefix(StoreReferences.FETCHED_HEADS)) {
                branches.add(StoreReferences.HEADS
                        + fetched.getName().substring(StoreReferences.FETCHED_HEADS.length()));
            }
            for (String branch : branches) {
                Optional<StoreResult<Boolean>> failed = hold(branch, signers, full || changed, updates);
                if (failed.isPresent()) {
                    return failed.get();
                }
            }
            checkedWith = allowed;
            return StoreResult.ok(Boolean.TRUE);
        }
        // an unreadable clone or a malformed commit (CommitParsing), and the unchecked LargeObjectException of
        // JGit 7.8.1 ObjectLoader.getCachedBytes for an object too large to load, end the hold as a result; every
        // other exception propagates
        catch (IOException | LargeObjectException e) {
            return failed(e.getClass());
        }
    }

    /**
     * Holds one branch: checks, then moves it by compare-and-swap, checking again after a lost swap.
     *
     * @return empty when the branch was moved or stays; the failure otherwise
     */
    private Optional<StoreResult<Boolean>> hold(String branch, @Nullable AllowedSigners signers, boolean full,
            List<StoreEvents.Update> updates) throws IOException {
        Repository repository = clone.repository();
        String fetchedRef = StoreReferences.FETCHED_HEADS + branch.substring(StoreReferences.HEADS.length());
        for (int attempt = 1; attempt <= MOVE_ATTEMPTS; attempt++) {
            @Nullable ObjectId current = tip(repository, branch);
            @Nullable ObjectId fetched = tip(repository, fetchedRef);
            Decision decision;
            if (fetched == null) {
                decision = new Decision(null, null);
            } else if (signers == null || !full && fetched.equals(current) && !holds.containsKey(branch)) {
                decision = new Decision(fetched, null);
            } else {
                decision = decide(fetched, full ? null : current, signers);
            }
            @Nullable ObjectId target = decision.tip();
            if (Objects.equals(current, target) || move(branch, current, target)) {
                if (!Objects.equals(current, target)) {
                    updates.add(new StoreEvents.Update(branch, current == null ? null : current.name(),
                            target == null ? null : target.name()));
                }
                record(branch, decision);
                return Optional.empty();
            }
            LOGGER.debug("A branch of %s moved during its hold, attempt %s of %s", clone.alias(), attempt,
                    MOVE_ATTEMPTS);
        }
        return Optional.of(new StoreResult<>(new StoreResult.PassedOn(GitOutcome.FAILED), null, branch + NOT_MOVED));
    }

    /** Records the hold of a branch, or its release, and logs a change. */
    private void record(String branch, Decision decision) {
        @Nullable ObjectId offending = decision.offending();
        StoreWriter.@Nullable HeldBranch before = holds.get(branch);
        if (offending == null) {
            if (before != null) {
                holds.remove(branch);
                @Nullable ObjectId tip = decision.tip();
                LOGGER.info(GitStoreLogMessages.INFO.HOLD_RELEASED, clone.alias(), before.offendingCommitId(),
                        tip == null ? "none" : tip.name());
            }
            return;
        }
        @Nullable ObjectId tip = decision.tip();
        var held = new StoreWriter.HeldBranch(branch, tip == null ? null : tip.name(), offending.name());
        holds.put(branch, held);
        if (!held.equals(before)) {
            LOGGER.warn(GitStoreLogMessages.WARN.BRANCH_HELD, clone.alias(),
                    tip == null ? "none" : tip.name(), offending.name());
        }
    }

    /**
     * Moves a branch by compare-and-swap, without a reflog: to the target, or deletes it for {@code null}.
     *
     * @return whether the swap succeeded; {@code false} when the branch was not at {@code expected}
     */
    private boolean move(String branch, @Nullable ObjectId expected, @Nullable ObjectId target) throws IOException {
        RefUpdate update = clone.repository().updateRef(branch);
        update.setExpectedOldObjectId(expected == null ? ObjectId.zeroId() : expected);
        update.setForceUpdate(true);
        update.disableRefLog();
        RefUpdate.Result result;
        if (target == null) {
            result = update.delete();
        } else {
            update.setNewObjectId(target);
            result = update.update();
        }
        return switch (result) {
            case NEW, FORCED, FAST_FORWARD, NO_CHANGE -> true;
            case IO_FAILURE -> throw new IOException("the update of a branch failed");
            default -> false;
        };
    }

    /**
     * Decides the held tip of a branch.
     *
     * @param fetched the fetched tip
     * @param base    the current tip of the branch, whose history was checked before; {@code null} to check every
     *                commit, and ignored when it does not lie on the first-parent chain of the fetched tip
     * @param signers the allowed signers, at least one entry restricted
     * @return the held tip and the offending commit before it, or the fetched tip without one
     */
    private Decision decide(ObjectId fetched, @Nullable ObjectId base, AllowedSigners signers) throws IOException {
        Repository repository = clone.repository();
        try (RevWalk walk = new RevWalk(repository); RevWalk checks = SignatureVerification.walk(repository)) {
            walk.setRetainBody(false);
            List<RevCommit> chain = new ArrayList<>();
            @Nullable ObjectId kept = null;
            for (@Nullable RevCommit commit = CommitParsing.parseCommit(walk, fetched); commit != null;
                    commit = firstParent(walk, commit)) {
                if (commit.equals(base)) {
                    kept = base;
                    break;
                }
                chain.add(commit);
            }
            walk.reset();
            walk.sort(RevSort.TOPO, true);
            walk.sort(RevSort.REVERSE, true);
            walk.markStart(CommitParsing.parseCommit(walk, fetched));
            if (kept != null) {
                walk.markUninteresting(CommitParsing.parseCommit(walk, kept));
            }
            var states = new States(repository, walk.getObjectReader());
            for (RevCommit commit = CommitParsing.next(walk, fetched); commit != null;
                    commit = CommitParsing.next(walk, fetched)) {
                states.add(commit, SignatureVerification.check(checks, commit, signers));
            }
            for (int index = 0; index < chain.size(); index++) {
                RevCommit candidate = chain.get(index);
                if (states.unresolved(candidate).isEmpty()) {
                    return index == 0 ? new Decision(fetched, null)
                            : new Decision(candidate.copy(), states.oldest(chain.get(index - 1)));
                }
            }
            if (chain.isEmpty()) {
                return new Decision(fetched, null);
            }
            return new Decision(kept, states.oldest(chain.getLast()));
        }
    }

    /** The first parent of a commit, parsed; {@code null} for a root commit. */
    private static @Nullable RevCommit firstParent(RevWalk walk, RevCommit commit) throws IOException {
        return commit.getParentCount() == 0 ? null : CommitParsing.parseCommit(walk, commit.getParent(0));
    }

    private static @Nullable ObjectId tip(Repository repository, String ref) throws IOException {
        Ref found = repository.exactRef(ref);
        return found == null ? null : found.getObjectId();
    }

    private StoreResult<Boolean> failed(Class<?> exception) {
        String type = exception.getSimpleName();
        LOGGER.debug("The hold of a branch of %s could not read the clone: %s", clone.alias(), type);
        return new StoreResult<>(new StoreResult.PassedOn(GitOutcome.FAILED), null, clone.alias() + HOLD + type);
    }

    /**
     * The decision on a branch.
     *
     * @param tip       the commit the branch points at; {@code null} for an absent branch
     * @param offending the oldest unresolved offending commit after it; {@code null} when the branch is not held
     */
    private record Decision(@Nullable ObjectId tip, @Nullable ObjectId offending) {
    }

    /**
     * The state of a path in a commit: the object id and the raw mode of its entry, or {@link #ABSENT}.
     *
     * @param id   the object id
     * @param mode the raw mode
     */
    private record Entry(ObjectId id, int mode) {
    }

    /**
     * The files an offending commit changed outside its paths, each with the states that restore it.
     *
     * @param restored the acceptable states per path
     */
    private record Offense(Map<String, Set<Entry>> restored) {
    }

    /**
     * The offending commits reachable from each checked commit, unresolved or resolved as seen from it, filled in the
     * topological order of the walk, parents first.
     */
    private final class States {

        private final Repository repository;
        private final ObjectReader reader;
        private final Map<ObjectId, Integer> order = new HashMap<>();
        private final Map<ObjectId, Offense> offenses = new HashMap<>();
        private final Map<ObjectId, Set<ObjectId>> unresolved = new HashMap<>();
        private final Map<ObjectId, Set<ObjectId>> resolved = new HashMap<>();

        States(Repository repository, ObjectReader reader) {
            this.repository = repository;
            this.reader = reader;
        }

        /** Adds a commit whose parents in the walk were added before. */
        void add(RevCommit commit, SignatureVerification.CommitCheck check) throws IOException {
            order.put(commit.copy(), order.size());
            Set<ObjectId> open = new HashSet<>();
            Set<ObjectId> done = new HashSet<>();
            for (RevCommit parent : commit.getParents()) {
                open.addAll(unresolved.getOrDefault(parent, Set.of()));
                done.addAll(resolved.getOrDefault(parent, Set.of()));
            }
            open.removeAll(done);
            if (check.unrestricted()) {
                for (ObjectId offending : List.copyOf(open)) {
                    if (restores(commit, offenses.get(offending))) {
                        open.remove(offending);
                        done.add(offending);
                    }
                }
            }
            if (check.reason() == SignatureVerification.Reason.OUTSIDE_PATHS) {
                offenses.put(commit.copy(), offense(commit, check.outsidePaths()));
                open.add(commit.copy());
            }
            if (!open.isEmpty()) {
                unresolved.put(commit.copy(), Set.copyOf(open));
            }
            if (!done.isEmpty()) {
                resolved.put(commit.copy(), Set.copyOf(done));
            }
        }

        /** The unresolved offending commits seen from a commit of the walk; empty for a commit outside it. */
        Set<ObjectId> unresolved(AnyObjectId commit) {
            return unresolved.getOrDefault(commit, Set.of());
        }

        /** The oldest unresolved offending commit seen from a commit, in the order of the walk. */
        ObjectId oldest(AnyObjectId commit) {
            return unresolved(commit).stream().min(Comparator.comparing(order::get))
                    .orElseThrow(() -> new IllegalStateException("a held commit reaches no offending commit"));
        }

        /** Whether a commit holds every file of an offense as restored. */
        private boolean restores(RevCommit commit, @Nullable Offense offense) throws IOException {
            if (offense == null) {
                return false;
            }
            for (Map.Entry<String, Set<Entry>> file : offense.restored().entrySet()) {
                if (!file.getValue().contains(entry(commit.getTree(), file.getKey()))) {
                    return false;
                }
            }
            return true;
        }

        /** The states that restore each file an offending commit changed outside its paths. */
        private Offense offense(RevCommit commit, List<String> paths) throws IOException {
            RevCommit[] parents = commit.getParents();
            Map<String, Set<Entry>> restored = new HashMap<>();
            if (parents.length == 2) {
                return new Offense(merged(parents[0], parents[1], paths));
            }
            for (String path : paths) {
                Set<Entry> states = new HashSet<>();
                if (parents.length == 0) {
                    states.add(ABSENT);
                }
                for (RevCommit parent : parents) {
                    states.add(entry(parent.getTree(), path));
                }
                restored.put(path, Set.copyOf(states));
            }
            return new Offense(restored);
        }

        /**
         * The states that restore the files of an offending merge: as the in-core merge of its two parents gives them,
         * either parent's state for a conflicting file, and either parent's state for every file of a merge the
         * merger refuses.
         */
        private Map<String, Set<Entry>> merged(RevCommit ours, RevCommit theirs, List<String> paths)
                throws IOException {
            Map<String, Set<Entry>> restored = new HashMap<>();
            var merge = merger.merge(repository, ours.name(), theirs.name());
            @Nullable ObjectId base = merge instanceof MergeResult.Conflicting ? mergeBase(ours, theirs) : null;
            for (String path : paths) {
                Entry left = entry(ours.getTree(), path);
                Entry right = entry(theirs.getTree(), path);
                Set<Entry> states = switch (merge) {
                    case MergeResult.Merged(String tree) -> Set.of(entry(ObjectId.fromString(tree), path));
                    case MergeResult.Conflicting(List<String> conflicting) -> conflicting.contains(path)
                            ? Set.of(left, right)
                            : Set.of(threeWay(base, path, left, right));
                    case MergeResult.NotMerged notMerged -> Set.of(left, right);
                };
                restored.put(path, states);
            }
            return restored;
        }

        /** The state a clean three-way merge gives a file that does not conflict. */
        private Entry threeWay(@Nullable ObjectId base, String path, Entry left, Entry right) throws IOException {
            if (left.equals(right)) {
                return left;
            }
            if (base == null) {
                return left.equals(ABSENT) ? right : left;
            }
            try (RevWalk walk = new RevWalk(reader)) {
                Entry original = entry(CommitParsing.parseCommit(walk, base).getTree(), path);
                return left.equals(original) ? right : left;
            }
        }

        /** The one merge base of two commits; {@code null} for none. */
        private @Nullable ObjectId mergeBase(RevCommit ours, RevCommit theirs) throws IOException {
            try (RevWalk walk = new RevWalk(reader)) {
                walk.setRevFilter(RevFilter.MERGE_BASE);
                walk.markStart(CommitParsing.parseCommit(walk, ours));
                walk.markStart(CommitParsing.parseCommit(walk, theirs));
                @Nullable RevCommit found = CommitParsing.next(walk, ours);
                return found == null ? null : found.copy();
            }
        }

        /** The state of a path in a tree. */
        private Entry entry(AnyObjectId tree, String path) throws IOException {
            try (TreeWalk found = TreeWalk.forPath(reader, path, tree)) {
                return found == null ? ABSENT : new Entry(found.getObjectId(0), found.getRawMode(0));
            }
        }
    }
}
