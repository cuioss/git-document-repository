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
import java.nio.ByteBuffer;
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
import java.util.stream.IntStream;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.InCoreMerger;
import de.cuioss.git.document.core.RepositoryOperations;
import de.cuioss.git.document.core.RepositoryOperations.FetchInput;
import de.cuioss.git.document.core.RepositoryReader;
import de.cuioss.tools.logging.CuiLogger;
import org.eclipse.jgit.errors.CorruptObjectException;
import org.eclipse.jgit.errors.MissingObjectException;
import org.eclipse.jgit.lib.AnyObjectId;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.ObjectReader;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.RefUpdate;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.merge.MergeStrategy;
import org.eclipse.jgit.merge.ThreeWayMerger;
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
 * ({@link StoreReferences#FETCH_REF_SPECS}); the clone's {@code refs/heads/<branch>}, the reference every reader of
 * the clone reads ({@link StoreIndex}, the {@link CommitListener}s and the components that read
 * {@link StoreWriter#repository()}), is moved by the store only: by this class to the held tip of a fetched
 * branch, and by a save or finalize to the commit it pushed, which it checked before the push ({@link #beforePush})
 * on top of a tip this class passed. A branch the remote
 * deleted is removed by the pruning fetch itself as well: JGit 7.8.1 {@code Transport.fetch} adds, for each requested
 * specification, the first configured one with a destination whose source equals the requested one's, here the
 * {@code remote.origin.fetch} specification {@code +refs/heads/*:refs/heads/*} of the clone, through which
 * {@code FetchProcess} writes no branch, since the requested specification matched every remote branch first, and
 * {@code FetchProcess.deleteStaleTrackingRefs} prunes by it. The hold covers branches: the Git tags, the version tags
 * among them, are fetched into the clone as the remote holds them, unchecked. The allowed signers are read from
 * {@code signing.allowed-signers} on every open and every fetch, never from the repository. Without that key, or with a
 * file in which no entry carries {@code paths}, nothing is checked and every branch moves to its fetched tip.
 * Otherwise, for every branch, the commits the move adds are checked with the per-commit check of
 * {@link SignatureVerification}: on {@link #open} every commit of the fetched tip, on {@link #fetch} those reachable from
 * the fetched tip and not from the branch's current tip, when that tip is the one this hold, or a push of this writer
 * on top of tips it checked, left the branch at (another writer of the clone may have moved it), lies on the
 * first-parent chain of the fetched tip, the file lists the same keys as at the previous check ({@link AllowedSigners#sameLines}), that check completed,
 * and none of the added commits is offending, and every commit otherwise.
 * <p>
 * A commit whose check is {@link SignatureVerification.Reason#OUTSIDE_PATHS} is offending, and so is a commit above
 * {@link ExplicitSave#BLOB_LIMIT}, whoever signed it, unless it changes no file: its signature is not verified and every
 * path it changes counts as outside ({@link SignatureVerification#holdCheck}). The walks and reference updates of the
 * hold read such a commit's header only ({@link HeaderOnlyReader}). Seen from a later commit, an offending commit
 * is resolved when a commit between the two, itself included, is signed with a key valid and unrestricted at its
 * committer time ({@link SignatureVerification.CommitCheck#unrestricted()}) and holds every file the offending commit
 * changed outside its paths as restored: for a commit of one parent as that parent holds it, absent where the parent
 * lacks it; for a root commit absent; for a merge of two parents as a three-way merge of the parents at path level
 * gives it, either parent's content for a file on which the parents conflict, which is every file both changed
 * differently, since no file content is merged; and for a merge of more than two parents, or one with more than one
 * merge base or whose trees JGit refuses to merge, as its first parent holds it. A later offending commit also takes
 * over, file by file, the states that restore the offenses still unresolved at its parents, so that putting a file back
 * to what it held before the first of them settles them all; a merge takes a state over only when every parent holds the
 * file in that state or reaches an unresolved offense on that file, so an offense carried in from an old commit does not
 * let the merge roll the file back. A file is compared by object id and mode, its path byte for byte; a commit whose
 * tree holds a restored file twice restores nothing, since a reader takes the first entry and the hold could otherwise
 * be released by the second. Every other
 * unverified commit is not held back; the verification lists it.
 * <p>
 * The held tip of a branch is the newest commit of the first-parent chain of its fetched tip from which no unresolved
 * offending commit is reachable; without one the branch is absent from the clone. The branch moves there by a
 * compare-and-swap expecting the tip read before the check, forced since a hold may move it back; a lost swap reads the
 * tip again and checks again, up to {@value #MOVE_ATTEMPTS} times. A branch whose fetched reference is gone is deleted
 * the same way, and a hold recorded for it released. A branch held before its fetched tip is recorded as a {@link StoreWriter.HeldBranch} with the oldest
 * unresolved offending commit the next commit of the chain reaches, logged once as {@code GIT_STORE-115} with the
 * alias and the two commit ids, and its release as {@code GIT_STORE-11}.
 * <p>
 * The hold runs under the transport lock of the clone, which every fetch, save and finalize takes; {@link #open} runs
 * before the writer is returned. A save or finalize onto a held branch is refused by its caller with the detail
 * {@code <branch>}{@value #HELD_BEFORE}{@code <offending commit id>}. A save or finalize also checks the commit it wrote
 * before pushing it ({@link #beforePush}): a commit whose check is {@link SignatureVerification.Reason#OUTSIDE_PATHS},
 * because the store's own key is listed with {@code paths} that do not cover it, or because it is above
 * {@link ExplicitSave#BLOB_LIMIT} while a key is restricted, is refused with the detail
 * {@code <target branch>}{@value #OUTSIDE_OWN_PATHS} and never pushed, so the store does not publish a commit the hold
 * of every other instance would hold the branch before. When the allowed signers changed since the last completed
 * hold, the commit's whole history is checked again with the new list, and a commit on a history it would hold is
 * refused with {@code <target branch>}{@value #HELD_BEFORE}{@code <offending commit id>}.
 * <p>
 * Expected failures are results: an {@link IOException} of the clone is the passed-on {@link GitOutcome#FAILED} naming the
 * class of the exception. Every commit, tree and blob the hold reads is read through {@link RepositoryReader} of
 * {@code git-core}, which converts JGit's unchecked parse failures, a tree that ends inside an entry and an object too
 * large to load included, into a {@link CorruptObjectException} with the JGit exception as its cause, so such an object
 * is that failure, naming {@code CorruptObjectException}; the hold keeps no conversion of its own. A tree too large for
 * the merger of an offending merge is the refusal {@link InCoreMerger#attempt} maps in {@code git-core}, so that merge
 * takes its first parent's state. A configured allowed-signers file that cannot be read
 * is the result of {@link AllowedSigners#from}. Every other exception propagates. Nothing this class logs or returns
 * names a key, a principal or a path (GDR-NFR-3); a detail names a reference and a commit id only.
 */
final class BranchHold {

    private static final CuiLogger LOGGER = new CuiLogger(BranchHold.class);

    /** The detail, between the branch and the offending commit id, of a save or finalize onto a held branch. */
    static final String HELD_BEFORE = ": held before ";

    /**
     * The detail, after the target branch, of a save or finalize whose commit lies outside the paths of the store's own
     * key, or is above {@link ExplicitSave#BLOB_LIMIT} while a key is restricted; the commit is not pushed.
     */
    static final String OUTSIDE_OWN_PATHS = ": outside the paths of its key or above 16 MiB, not pushed";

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
    private final Map<String, StoreWriter.HeldBranch> holds = new ConcurrentHashMap<>();

    /**
     * The allowed signers the last hold checked with, when it completed; {@code null} before the first one, after one
     * that failed, without a configured file, and after a check before a push ({@link #beforePush}) that read another
     * list, since the pushed commit was not judged with this one. Read and written under the transport lock of the clone
     * only.
     */
    private @Nullable AllowedSigners checkedWith;

    /**
     * The tip each branch of the clone was left at by this hold, or by a save or finalize of this writer after its
     * accepted push ({@link #pushed}): the commits whose history this hold checked. A fetch takes the current tip of a
     * branch as checked only when it is this one; a tip another writer of the clone moved the branch to is checked
     * again, with its history. Read and written under the transport lock of the clone only.
     */
    private final Map<String, ObjectId> checkedTips = new HashMap<>();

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
     * first gets one at its tip, and a fetched reference behind its branch, which an accepted push left unwritten, is
     * moved to the tip ({@link #fetchedRecorded}); then every commit of every fetched tip is checked. Every move of a
     * branch of the clone
     * is added to {@code updates}, which the opening hands to the other writers of the clone, whose observers read the
     * branches this hold moved.
     *
     * @param updates the updates of the open
     * @return {@link StoreOutcome#OK}; the result of {@link AllowedSigners#from} for a configured file that cannot be
     *         read; or the passed-on {@link GitOutcome#FAILED} with {@code <alias>: hold: <class name>} for a clone
     *         that cannot be read, or with {@code <branch>}{@value #NOT_MOVED}
     */
    StoreResult<Boolean> open(List<StoreEvents.Update> updates) {
        Repository repository = clone.repository();
        try {
            for (Ref branch : repository.getRefDatabase().getRefsByPrefix(StoreReferences.HEADS)) {
                String fetched = StoreReferences.FETCHED_HEADS
                        + branch.getName().substring(StoreReferences.HEADS.length());
                @Nullable ObjectId tip = branch.getObjectId();
                if (tip != null && !fetchedRecorded(fetched, tip)) {
                    return new StoreResult<>(new StoreResult.PassedOn(GitOutcome.FAILED), null,
                            branch.getName() + NOT_MOVED);
                }
            }
        }
        // as for a hold: an unreadable clone and a malformed or too large commit (RepositoryReader) end the open as a
        // result
        catch (IOException e) {
            return failed(e.getClass());
        }
        return holdAll(updates, true);
    }

    /**
     * Records the tip of a branch of a clone being opened as its fetched tip where the fetched reference lacks it: a
     * branch without a fetched reference gets one at its tip, since it would otherwise be taken as deleted on the
     * remote; a fetched reference behind the tip, an ancestor of it, is moved to the tip. The store moves a branch
     * ahead of its fetched tip only after the remote accepted the push ({@link #pushed}), so such a branch carries an
     * accepted push whose fetched reference could not be written, which the hold would otherwise take back; the hold
     * of the open then checks every commit of the tip, and the next fetch writes the reference from the remote.
     *
     * @param fetched the full name of the fetched reference
     * @param tip     the tip of the branch
     * @return whether the fetched reference holds or now records the tip, or lies elsewhere and stays; {@code false}
     *         when its update was refused
     */
    private boolean fetchedRecorded(String fetched, ObjectId tip) throws IOException {
        Repository repository = clone.repository();
        @Nullable Ref recorded = repository.exactRef(fetched);
        @Nullable ObjectId recordedTip = recorded == null ? null : recorded.getObjectId();
        if (recordedTip != null && (recordedTip.equals(tip) || !reaches(tip, recordedTip))) {
            return true;
        }
        RefUpdate update = repository.updateRef(fetched);
        update.setExpectedOldObjectId(recordedTip == null ? ObjectId.zeroId() : recordedTip);
        update.setNewObjectId(tip);
        update.disableRefLog();
        RefUpdate.Result result = update(update, false);
        return result == RefUpdate.Result.NEW || result == RefUpdate.Result.FAST_FORWARD;
    }

    /** Whether a commit is reachable from a tip, the tip itself included; read by headers only. */
    private boolean reaches(ObjectId tip, ObjectId commit) throws IOException {
        try (var headers = new HeaderOnlyReader(clone.repository()); RevWalk walk = new RevWalk(headers)) {
            walk.setRetainBody(false);
            walk.markStart(RepositoryReader.parseCommit(walk, tip));
            for (Optional<RevCommit> next = RepositoryReader.next(walk, tip); next.isPresent();
                 next = RepositoryReader.next(walk, tip)) {
                if (next.get().equals(commit)) {
                    return true;
                }
            }
            return false;
        }
    }

    /**
     * Fetches the remote into the clone and holds every branch; called under the transport lock of the clone. The
     * branches are fetched into {@link StoreReferences#FETCHED_HEADS}, the Git tags and the notes mirrored, with the
     * credentials of the technical user, pruning what the remote deleted below these destinations. The updates of the
     * Git tags and the notes, and every move of a branch of the clone, are added to {@code updates}; the fetched
     * references are not. A configured allowed-signers file that cannot be read ends the fetch after it ran, with no
     * branch moved by the hold; a branch the remote deleted is already pruned by then.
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
     * accepted push of a save or finalize, whose commit was checked before the push ({@link #beforePush}). The commit
     * counts as the checked tip of the branch when every parent of it is a tip this hold checked; otherwise the next
     * fetch checks the branch's whole history.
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
        // checked before the push; its history counts as checked only when every parent is a tip this hold checked
        boolean onChecked = true;
        try (var headers = new HeaderOnlyReader(clone.repository()); RevWalk walk = new RevWalk(headers)) {
            for (RevCommit parent : RepositoryReader.parseCommit(walk, commit).getParents()) {
                onChecked &= checkedTips.containsValue(parent);
            }
        }
        if (onChecked) {
            checkedTips.put(branch, commit.copy());
        } else {
            checkedTips.remove(branch);
        }
    }

    /**
     * Checks a commit a save or finalize wrote before it is pushed, so the store never publishes a commit its own hold
     * would hold a branch before, with the allowed signers read from {@code signing.allowed-signers}; called under the
     * transport lock. The commit itself takes the per-commit check of the hold ({@link SignatureVerification#holdCheck}).
     * When the list differs from the one the last completed hold checked with, the history the commit was built on was
     * not judged with it, so every commit of the commit's history is checked again as a hold on open checks it, and a
     * commit that history would be held before is refused too. Without that key, or with a file in which no entry carries
     * {@code paths}, nothing is refused.
     *
     * @param branch the full name of the branch the commit is pushed onto, for the detail
     * @param commit the written commit
     * @return {@link StoreOutcome#OK} with the detail of the refusal: {@code <branch>}{@value #OUTSIDE_OWN_PATHS} for a
     *         commit whose check is {@link SignatureVerification.Reason#OUTSIDE_PATHS},
     *         {@code <branch>}{@value #HELD_BEFORE}{@code <offending commit id>} for a history held under a changed
     *         list, empty for a commit that may be pushed; the result of {@link AllowedSigners#from} for a configured
     *         file that cannot be read; or the passed-on {@link GitOutcome#FAILED} with
     *         {@code <alias>: hold: <class name>} for a commit that cannot be read
     */
    StoreResult<Optional<String>> beforePush(String branch, ObjectId commit) {
        if (configuration.signing().allowedSigners() == null) {
            return StoreResult.ok(Optional.empty());
        }
        var read = AllowedSigners.from(configuration);
        if (!read.isOk()) {
            return new StoreResult<>(read.outcome(), null, read.detail());
        }
        AllowedSigners allowed = Objects.requireNonNull(read.value());
        // the commit is judged with another list than the last hold: the next hold checks every commit again
        boolean changed = !allowed.sameLines(checkedWith);
        if (changed) {
            checkedWith = null;
        }
        if (!allowed.restricted()) {
            return StoreResult.ok(Optional.empty());
        }
        try {
            try (RevWalk walk = SignatureVerification.walk(clone.repository())) {
                if (SignatureVerification.holdCheck(walk, commit, allowed).reason()
                        == SignatureVerification.Reason.OUTSIDE_PATHS) {
                    return StoreResult.ok(Optional.of(branch + OUTSIDE_OWN_PATHS));
                }
            }
            // the history below the commit was checked with another list, or not completely: judged again with this one
            @Nullable ObjectId offending = changed ? decide(commit, null, allowed).offending() : null;
            return StoreResult.ok(offending == null ? Optional.empty()
                    : Optional.of(branch + HELD_BEFORE + offending.name()));
        }
        // as for a hold: an unreadable clone and a malformed or too large commit or tree (RepositoryReader) end the
        // check as a result
        catch (IOException e) {
            return failed(e.getClass());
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
        // unset until every branch is held: after a hold that failed part way, the next one checks every commit
        checkedWith = null;
        Repository repository = clone.repository();
        try {
            // a held branch the remote deleted may have no reference left, so the holds are visited as well
            Set<String> branches = new TreeSet<>(holds.keySet());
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
        // an unreadable clone and a malformed or too large commit or tree, which every read of the hold converts into
        // a CorruptObjectException through RepositoryReader, end the hold as a result; every other exception
        // propagates
        catch (IOException e) {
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
            Decision decision = decision(branch, current, fetched, signers, full);
            if (settle(branch, current, decision, updates)) {
                return Optional.empty();
            }
            LOGGER.debug("A branch of %s moved during its hold, attempt %s of %s", clone.alias(), attempt,
                    MOVE_ATTEMPTS);
        }
        return Optional.of(new StoreResult<>(new StoreResult.PassedOn(GitOutcome.FAILED), null, branch + NOT_MOVED));
    }

    /**
     * Decides the held tip of one branch from its current and its fetched tip.
     *
     * @param branch  the full name of the branch
     * @param current the current tip of the branch; {@code null} for an absent branch
     * @param fetched the fetched tip; {@code null} when the remote deleted the branch
     * @param signers the allowed signers, at least one entry restricted; {@code null} to check nothing
     * @param full    whether every commit of the fetched tip is checked
     * @return the decision
     */
    private Decision decision(String branch, @Nullable ObjectId current, @Nullable ObjectId fetched,
            @Nullable AllowedSigners signers, boolean full) throws IOException {
        if (fetched == null) {
            return new Decision(null, null);
        }
        // the current tip counts as checked only when this hold, or a push of this writer, left the branch there
        boolean checked = !full && current != null && current.equals(checkedTips.get(branch));
        if (signers == null || checked && fetched.equals(current) && !holds.containsKey(branch)) {
            return new Decision(fetched, null);
        }
        return decide(fetched, checked ? current : null, signers);
    }

    /**
     * Moves a branch to its decided tip by compare-and-swap, adds the move to the updates and records the decision.
     *
     * @return whether the branch is at the decided tip; {@code false} when it was not at {@code current}
     */
    private boolean settle(String branch, @Nullable ObjectId current, Decision decision,
            List<StoreEvents.Update> updates) throws IOException {
        @Nullable ObjectId target = decision.tip();
        if (!Objects.equals(current, target)) {
            if (!move(branch, current, target)) {
                return false;
            }
            updates.add(new StoreEvents.Update(branch, current == null ? null : current.name(),
                    target == null ? null : target.name()));
        }
        if (target == null) {
            checkedTips.remove(branch);
        } else {
            checkedTips.put(branch, target.copy());
        }
        recordHold(branch, decision);
        return true;
    }

    /** Records the hold of a branch, or its release, and logs a change. */
    private void recordHold(String branch, Decision decision) {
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
        if (target != null) {
            update.setNewObjectId(target);
        }
        return switch (update(update, target == null)) {
            case NEW, FORCED, FAST_FORWARD, NO_CHANGE -> true;
            case IO_FAILURE -> throw new IOException("the update of a branch failed");
            default -> false;
        };
    }

    /**
     * Updates or deletes a reference of the hold. JGit 7.8.1 {@code RefUpdate} parses the old and the new commit, so
     * they are read as the walks of the hold read them.
     * <p>
     * {@code RefUpdate.updateImpl} of JGit 7.8.1 parses the commit the reference stands on ({@code safeParseOld}) and
     * the new one ({@code safeParseNew}) with {@code RevWalk.parseAny}, so a malformed commit would escape it as JGit's
     * unchecked parse failure, such as {@code InvalidObjectIdException}. Both are parsed first through the one reader
     * ({@link RepositoryReader#parseAny}) on the same walk: a malformed commit ends the hold as the
     * {@code CorruptObjectException} of every other read, and the update finds both parsed in the walk's pool, which
     * {@code RevWalk.parseAny} does not parse again. A missing object is left to the update, which treats it as JGit
     * does. The commit the reference stands on is read just before the update; one that another writer of the clone
     * puts there in between is not parsed first, and the expected old id of the update then fails the swap.
     */
    private RefUpdate.Result update(RefUpdate update, boolean delete) throws IOException {
        try (var headers = new HeaderOnlyReader(clone.repository()); RevWalk walk = new RevWalk(headers)) {
            Ref current = clone.repository().exactRef(update.getName());
            parsedFirst(walk, current == null ? null : current.getObjectId());
            parsedFirst(walk, update.getExpectedOldObjectId());
            if (!delete) {
                parsedFirst(walk, update.getNewObjectId());
            }
            return delete ? update.delete(walk) : update.update(walk);
        }
    }

    /** Parses an object of a reference update through the one reader; nothing for none or a missing object. */
    private static void parsedFirst(RevWalk walk, @Nullable ObjectId id) throws IOException {
        if (id == null || ObjectId.zeroId().equals(id)) {
            return;
        }
        try {
            RepositoryReader.parseAny(walk, id);
        } catch (MissingObjectException e) {
            // RefUpdate.safeParseOld and safeParseNew of JGit 7.8.1 read a missing object themselves
            LOGGER.debug("An object of a reference update of the hold is missing: %s", e.getClass().getSimpleName());
        }
    }

    /**
     * Decides the held tip of a branch.
     *
     * @param fetched the fetched tip
     * @param base    the current tip of the branch, whose history was checked before; {@code null} to check every
     *                commit, ignored when it does not lie on the first-parent chain of the fetched tip, and dropped when
     *                a commit after it is offending
     * @param signers the allowed signers, at least one entry restricted
     * @return the held tip and the offending commit before it, or the fetched tip without one
     */
    private Decision decide(ObjectId fetched, @Nullable ObjectId base, AllowedSigners signers) throws IOException {
        Repository repository = clone.repository();
        try (var headers = new HeaderOnlyReader(repository); RevWalk walk = new RevWalk(headers);
             RevWalk checks = SignatureVerification.walk(repository)) {
            walk.setRetainBody(false);
            List<RevCommit> chain = new ArrayList<>();
            @Nullable ObjectId kept = null;
            for (@Nullable RevCommit commit = RepositoryReader.parseCommit(walk, fetched); commit != null;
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
            walk.markStart(RepositoryReader.parseCommit(walk, fetched));
            if (kept != null) {
                walk.markUninteresting(RepositoryReader.parseCommit(walk, kept));
            }
            var states = new States(repository, walk.getObjectReader());
            for (Optional<RevCommit> next = RepositoryReader.next(walk, fetched); next.isPresent();
                 next = RepositoryReader.next(walk, fetched)) {
                RevCommit commit = next.get();
                var check = SignatureVerification.holdCheck(checks, commit, signers);
                // an offense may take over the states of one the kept history resolved: judge on the whole history, as
                // open does, before any merge is computed from the part of it walked here
                if (kept != null && check.reason() == SignatureVerification.Reason.OUTSIDE_PATHS) {
                    return decide(fetched, null, signers);
                }
                states.add(commit, check);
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
        return commit.getParentCount() == 0 ? null : RepositoryReader.parseCommit(walk, commit.getParent(0));
    }

    private static @Nullable ObjectId tip(Repository repository, String ref) throws IOException {
        Ref found = repository.exactRef(ref);
        return found == null ? null : found.getObjectId();
    }

    private <V> StoreResult<V> failed(Class<?> exception) {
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
    record Entry(ObjectId id, int mode) {
    }

    /**
     * The files an offending commit changed outside its paths, each with the states that restore it.
     *
     * @param restored the acceptable states per path, each path as the bytes its trees hold
     */
    private record Offense(Map<ByteBuffer, Set<Entry>> restored) {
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
                offenses.put(commit.copy(), takingOver(commit, offense(commit, check.outsideRawPaths()), open));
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

        /**
         * Whether a commit holds every file of an offense as restored. A file its tree holds twice restores nothing,
         * whichever entry matches: a reader takes the first (JGit 7.8.1 {@code TreeWalk.forPath}), so a second entry
         * of the restored state would release the hold while readers still get the offending content.
         */
        private boolean restores(RevCommit commit, @Nullable Offense offense) throws IOException {
            if (offense == null) {
                return false;
            }
            Set<ByteBuffer> twice = new HashSet<>();
            Map<ByteBuffer, Entry> held = entries(commit.getTree(), offense.restored().keySet(), twice);
            return twice.isEmpty() && offense.restored().entrySet().stream()
                    .allMatch(file -> file.getValue().contains(held.get(file.getKey())));
        }

        /** The states that restore each file an offending commit changed outside its paths. */
        private Offense offense(RevCommit commit, List<ByteBuffer> outside) throws IOException {
            Set<ByteBuffer> files = Set.copyOf(outside);
            RevCommit[] parents = commit.getParents();
            if (parents.length == 2) {
                return new Offense(merged(parents[0], parents[1], files));
            }
            // one parent, or the first of more than two: the signer chooses the others; a root commit has none
            Map<ByteBuffer, Entry> first = parents.length == 0 ? Map.of() : entries(parents[0].getTree(), files);
            Map<ByteBuffer, Set<Entry>> restored = new HashMap<>();
            for (ByteBuffer path : files) {
                restored.put(path, Set.of(first.getOrDefault(path, ABSENT)));
            }
            return new Offense(restored);
        }

        /**
         * An offense with the states of the offenses still unresolved at the parents of its commit taken over, file by
         * file. A state is taken over only when every parent holds the file in that state or reaches an unresolved
         * offense on it: a merge that brings an offense from an old commit would otherwise accept that commit's content
         * for a file another parent changed without offense.
         */
        private Offense takingOver(RevCommit commit, Offense own, Set<ObjectId> earlier) throws IOException {
            if (earlier.isEmpty()) {
                return own;
            }
            RevCommit[] parents = commit.getParents();
            List<Map<ByteBuffer, Entry>> held = new ArrayList<>();
            for (RevCommit parent : parents) {
                held.add(entries(parent.getTree(), own.restored().keySet()));
            }
            Map<ByteBuffer, Set<Entry>> restored = new HashMap<>();
            own.restored().forEach((path, states) -> {
                Set<Entry> accepted = new HashSet<>(states);
                for (ObjectId offending : earlier) {
                    for (Entry state : offenses.get(offending).restored().getOrDefault(path, Set.of())) {
                        if (IntStream.range(0, parents.length).allMatch(index -> reachesOffenseOn(parents[index], path)
                                || state.equals(held.get(index).get(path)))) {
                            accepted.add(state);
                        }
                    }
                }
                restored.put(path, accepted);
            });
            return new Offense(restored);
        }

        /** Whether an unresolved offense on the file is seen from a commit. */
        private boolean reachesOffenseOn(AnyObjectId commit, ByteBuffer path) {
            return unresolved(commit).stream()
                    .anyMatch(offending -> offenses.get(offending).restored().containsKey(path));
        }

        /**
         * The states that restore the files of an offending merge of two parents, file by file from the states in the
         * merge base and the two parents, all read through the walk of the hold, so that no commit is loaded beyond what
         * that walk reads. The rules are those of {@code git-core}'s {@code InCoreMerger} (JGit
         * {@code SIMPLE_TWO_WAY_IN_CORE}), which merges no file content: a file that both parents changed differently
         * conflicts and takes either parent's state, also where their lines would merge cleanly. Every file of a merge
         * with more than one merge base, or whose trees the merger refuses, takes the first parent's state.
         */
        private Map<ByteBuffer, Set<Entry>> merged(RevCommit ours, RevCommit theirs, Set<ByteBuffer> paths)
                throws IOException {
            List<ObjectId> bases = mergeBases(ours, theirs);
            boolean firstParentOnly = bases.size() > 1 || refused(bases, ours, theirs);
            // the merge base is not read for a merge that takes the first parent: its tree may be too large to load
            Map<ByteBuffer, Entry> original = firstParentOnly ? Map.of() : baseEntries(bases, paths);
            Map<ByteBuffer, Entry> left = entries(ours.getTree(), paths);
            Map<ByteBuffer, Entry> right = entries(theirs.getTree(), paths);
            Map<ByteBuffer, Set<Entry>> restored = new HashMap<>();
            for (ByteBuffer path : paths) {
                Entry before = original.getOrDefault(path, ABSENT);
                Entry first = left.get(path);
                Entry second = right.get(path);
                if (firstParentOnly) {
                    restored.put(path, Set.of(first));
                } else if (!first.equals(second) && !first.equals(before) && !second.equals(before)) {
                    restored.put(path, Set.of(first, second));
                } else {
                    restored.put(path, Set.of(threeWay(before, first, second)));
                }
            }
            return restored;
        }

        /** Whether JGit's merger refuses the trees of a merge with at most one merge base ({@link BranchHold#refused}). */
        private boolean refused(List<ObjectId> bases, RevCommit ours, RevCommit theirs) throws IOException {
            return BranchHold.refused(repository, reader, bases, ours, theirs);
        }

        /** The states of the files in the first of the merge bases; none without a merge base. */
        private Map<ByteBuffer, Entry> baseEntries(List<ObjectId> bases, Set<ByteBuffer> paths) throws IOException {
            if (bases.isEmpty()) {
                return Map.of();
            }
            try (RevWalk walk = new RevWalk(reader)) {
                return entries(RepositoryReader.parseCommit(walk, bases.getFirst()).getTree(), paths);
            }
        }

        /**
         * The state a clean three-way merge gives a file that does not conflict, from its state in the merge base,
         * {@link BranchHold#ABSENT} without one.
         */
        private Entry threeWay(Entry original, Entry left, Entry right) {
            return left.equals(right) || right.equals(original) ? left : right;
        }

        /** The merge bases of two commits, possibly none or several. */
        private List<ObjectId> mergeBases(RevCommit ours, RevCommit theirs) throws IOException {
            try (RevWalk walk = new RevWalk(reader)) {
                walk.setRevFilter(RevFilter.MERGE_BASE);
                walk.markStart(RepositoryReader.parseCommit(walk, ours));
                walk.markStart(RepositoryReader.parseCommit(walk, theirs));
                List<ObjectId> bases = new ArrayList<>();
                for (Optional<RevCommit> found = RepositoryReader.next(walk, ours); found.isPresent();
                     found = RepositoryReader.next(walk, ours)) {
                    bases.add(found.get().copy());
                }
                return bases;
            }
        }

        /** The state of each of the paths in a tree ({@link BranchHold#entries}). */
        private Map<ByteBuffer, Entry> entries(AnyObjectId tree, Set<ByteBuffer> paths) throws IOException {
            return BranchHold.entries(reader, tree, paths, new HashSet<>());
        }

        /** The state of each of the paths in a tree, the paths it holds twice added to {@code twice}. */
        private Map<ByteBuffer, Entry> entries(AnyObjectId tree, Set<ByteBuffer> paths, Set<ByteBuffer> twice)
                throws IOException {
            return BranchHold.entries(reader, tree, paths, twice);
        }
    }

    /**
     * Whether JGit's merger refuses the trees of a merge with at most one merge base, for a path or a file mode it
     * rejects, a tree with two entries of one name or a tree too large to load, by the rule of {@link InCoreMerger}
     * itself ({@link InCoreMerger#attempt}, which maps each of them in {@code git-core}). It is given the trees alone,
     * so it reads no commit beyond the merge base.
     * <p>
     * The merger reads the trees with JGit 7.8.1 {@code CanonicalTreeParser}, which reads a tree that ends inside an
     * entry past its end with an unchecked {@link ArrayIndexOutOfBoundsException}; no check of a commit reads a tree of
     * the merge base, so the whole read runs through {@link RepositoryReader#read}, which converts it into the
     * {@link CorruptObjectException} it means, named by our commit, with the JGit exception as its cause.
     *
     * @param repository the clone, whose merger and inserter the merge uses
     * @param reader     the reader of the walk of the hold, through which the merge base is parsed
     * @param bases      the merge bases of the two commits, at most one
     * @param ours       our commit, parsed
     * @param theirs     their commit, parsed
     * @return whether the merger refuses the trees
     * @throws CorruptObjectException if a commit or a tree of the merge is malformed, with the JGit exception as its
     *                                cause
     * @throws IOException            if an object cannot be read
     */
    static boolean refused(Repository repository, ObjectReader reader, List<ObjectId> bases, RevCommit ours,
            RevCommit theirs) throws IOException {
        ThreeWayMerger trees = MergeStrategy.SIMPLE_TWO_WAY_IN_CORE.newMerger(repository);
        return RepositoryReader.read(ours, "tree", () -> {
            try (RevWalk walk = new RevWalk(reader); ObjectInserter inserter = repository.newObjectInserter()) {
                ObjectId base = bases.isEmpty()
                        ? inserter.insert(Constants.OBJ_TREE, new byte[0])
                        : RepositoryReader.parseCommit(walk, bases.getFirst()).getTree();
                inserter.flush();
                trees.setBase(base);
                return InCoreMerger.attempt(trees, ours.getTree(), theirs.getTree()).refused();
            }
        });
    }

    /**
     * The state of each of the paths in a tree, {@link #ABSENT} for one it lacks, adding to {@code twice} every one of
     * the paths the tree holds more than one file entry of. The paths are compared byte for byte, so a name that is not
     * UTF-8, and an empty name, which JGit 7.8.1 {@code PathFilter.create} refuses, are found. Every path is that of a
     * file, so a directory of the name is not taken for it: a tree may hold both, and an empty one added beside a file
     * changes no file. A file the tree holds twice takes its first entry, the one a reader gets (JGit 7.8.1
     * {@code TreeWalk.forPath}).
     * <p>
     * The walk runs through {@link RepositoryReader#read}: JGit 7.8.1 {@code CanonicalTreeParser.parseEntry} reads a
     * tree that ends inside an entry past its end with an unchecked {@link ArrayIndexOutOfBoundsException}, which the one
     * reader converts into the {@link CorruptObjectException} it means, named by the tree, with the JGit exception as its
     * cause.
     *
     * @param reader the reader of the walk of the hold
     * @param tree   the tree
     * @param paths  the paths, each as the bytes a tree holds
     * @param twice  receives the paths the tree holds twice
     * @return the state of each path
     * @throws CorruptObjectException if a tree on the way is malformed, with the JGit exception as its cause
     * @throws IOException            if a tree cannot be read
     */
    static Map<ByteBuffer, Entry> entries(ObjectReader reader, AnyObjectId tree, Set<ByteBuffer> paths,
            Set<ByteBuffer> twice) throws IOException {
        return RepositoryReader.read(tree, "tree", () -> {
            Map<ByteBuffer, Entry> found = new HashMap<>();
            paths.forEach(path -> found.put(path, ABSENT));
            Set<ByteBuffer> seen = new HashSet<>();
            try (TreeWalk walk = new TreeWalk(reader)) {
                walk.addTree(tree);
                while (walk.next()) {
                    ByteBuffer path = ByteBuffer.wrap(walk.getRawPath());
                    if (!walk.isSubtree() && found.containsKey(path)) {
                        if (seen.add(path)) {
                            found.put(path, new Entry(walk.getObjectId(0), walk.getRawMode(0)));
                        } else {
                            twice.add(path);
                        }
                    }
                    if (walk.isSubtree() && leadsTo(path, paths)) {
                        walk.enterSubtree();
                    }
                }
            }
            return found;
        });
    }

    /** Whether one of the paths lies below a directory. */
    private static boolean leadsTo(ByteBuffer directory, Set<ByteBuffer> paths) {
        int length = directory.limit();
        return paths.stream().anyMatch(path -> path.limit() > length && path.get(length) == '/'
                && path.duplicate().limit(length).equals(directory));
    }
}
